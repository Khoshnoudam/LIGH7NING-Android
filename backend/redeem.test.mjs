import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { createHash, generateKeyPairSync, randomBytes, randomUUID, sign } from 'node:crypto';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { request } from 'node:https';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';
import { DatabaseSync } from 'node:sqlite';
import { configFromEnv, createEntitlements, normalizeCode } from './redeem.mjs';
import { createApiServer } from './server.mjs';

const folder = mkdtempSync(join(tmpdir(), 'ligh7ning-api-'));
const database = join(folder, 'entitlements.db');
const keyPath = join(folder, 'test.key');
const certPath = join(folder, 'test.pem');
const issuer = randomBytes(32).toString('base64url');
const revoker = randomBytes(32).toString('base64url');
const bot = randomBytes(32).toString('base64url');
const originalPepper = randomBytes(32).toString('base64');
const env = {
  LIGH7NING_CODE_PEPPERS: JSON.stringify({ v1: originalPepper }),
  LIGH7NING_ACTIVE_PEPPER: 'v1',
  LIGH7NING_ISSUE_REPLAY_KEY: randomBytes(32).toString('base64'),
  LIGH7NING_ADMIN_ISSUER_TOKEN: issuer,
  LIGH7NING_ADMIN_REVOKER_TOKEN: revoker,
  LIGH7NING_BOT_ISSUER_TOKEN: bot,
};
let currentEnv = env;
let now = Date.now();
let server;
let service;
let cert;
let port;

async function start(instanceEnv = env) {
  currentEnv = instanceEnv;
  service = createEntitlements({ database, config: configFromEnv(instanceEnv), clock: () => now });
  server = createApiServer({
    tls: { key: readFileSync(keyPath), cert }, service,
    onFailure: () => { assert.fail('Unhandled API error'); },
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  port = server.address().port;
}

async function stop() {
  await new Promise((resolve) => server.close(resolve));
  service.close();
  server = null;
}

before(async () => {
  const openssl = spawnSync('openssl', ['req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '1',
    '-subj', '/CN=127.0.0.1', '-addext', 'subjectAltName=IP:127.0.0.1', '-keyout', keyPath, '-out', certPath]);
  assert.equal(openssl.status, 0, 'Could not create isolated TLS certificate');
  cert = readFileSync(certPath);
  await start();
});
after(async () => {
  if (server) await stop();
  rmSync(folder, { recursive: true, force: true });
});

function exchange(path, { method = 'POST', body = {}, device, token = device?.token, key, nonce = randomUUID(), badProof = false } = {}) {
  const raw = Buffer.from(method === 'POST' ? JSON.stringify(body) : '');
  const headers = method === 'POST' ? { 'Content-Type': 'application/json', 'Content-Length': raw.length } : {};
  if (token) headers.Authorization = 'Bearer ' + token;
  if (key) headers['Idempotency-Key'] = key;
  if (device) {
    const digest = createHash('sha256').update(raw).digest('base64');
    const proof = [method, path, nonce, digest, key ?? ''].join('\n');
    headers['X-Installation-Id'] = device.id;
    headers['X-Request-Nonce'] = nonce;
    headers['X-Request-Signature'] = sign('sha256', Buffer.from(badProof ? proof + '!' : proof), device.privateKey).toString('base64');
  }
  return new Promise((resolve, reject) => {
    const req = request({ hostname: '127.0.0.1', port, ca: cert, path, method, headers, timeout: 5000 }, (res) => {
      let data = '';
      res.setEncoding('utf8');
      res.on('data', (chunk) => { data += chunk; });
      res.on('end', () => resolve({ http: res.statusCode, ...JSON.parse(data) }));
      res.on('error', reject);
    });
    req.on('error', reject);
    req.on('timeout', () => req.destroy(new Error('Request timed out')));
    req.end(raw);
  });
}

function identity(id = randomUUID()) {
  const { privateKey, publicKey } = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
  return { id, privateKey, publicKey: publicKey.export({ type: 'spki', format: 'der' }).toString('base64') };
}

async function enroll(device = identity()) {
  const challenge = await exchange('/v1/installations/challenge', { device, body: { installationId: device.id } });
  assert.equal(challenge.status, 'CHALLENGE');
  const session = await exchange('/v1/installations/session', {
    device, body: { installationId: device.id, publicKey: device.publicKey, challenge: challenge.challenge },
  });
  assert.equal(session.status, 'SESSION');
  return { ...device, token: session.token };
}

const planId = (capacity) => `monthly_${capacity}_${capacity === 1 ? 'device' : 'devices'}`;
const admin = (name, body, { actor = issuer, key = randomUUID() } = {}) =>
  exchange('/v1/admin/redeem/' + name, { body, token: actor, key });
const issue = (plan, extra, options) => admin('issue', { plan_id: plan, ...extra }, options);
const state = (device, opts) => exchange('/v1/subscription/status', { device, method: 'GET', ...opts });
const redeem = (device, operation, code, { type = 'redeem', key = operation === 'activate' ? randomUUID() : undefined, expectedType } = {}) =>
  exchange(`/v1/${type}/${operation}`, { device, body: { code, expected_type: expectedType }, key });

test('installations must prove key possession, replayed requests and stolen tokens fail', async () => {
  const dev = identity();
  const challenge = await exchange('/v1/installations/challenge', { device: dev, body: { installationId: dev.id } });
  const registration = { device: dev, body: { installationId: dev.id, publicKey: dev.publicKey, challenge: challenge.challenge } };
  assert.equal((await exchange('/v1/installations/session', { ...registration, badProof: true })).http, 401);
  assert.equal((await exchange('/v1/installations/session', registration)).status, 'SESSION');
  assert.equal((await exchange('/v1/installations/session', registration)).http, 401);
  const device = await enroll(dev);
  const nonce = randomUUID();
  assert.equal((await state(device, { nonce })).status, 'NO_SUBSCRIPTION');
  assert.equal((await state(device, { nonce })).http, 401);
  assert.equal((await state(identity(device.id), { token: device.token })).http, 401);
  assert.equal((await state(identity(), { token: device.token })).http, 401);
});

test('privileged issue, registration and revocation use separate roles and durable idempotency', async () => {
  const key = randomUUID();
  const plan = planId(2);
  const result = await issue(plan, { order_ref: 'test-order' }, { key });
  assert.equal(result.http, 201);
  assert.ok(normalizeCode(result.code));
  assert.equal((await issue(plan, { order_ref: 'test-order' }, { key })).code_id, result.code_id);
  assert.ok((await issue(plan, { order_ref: 'test-order' }, { key })).code === result.code, 'Encrypted replay differs');
  assert.equal((await issue(planId(3), { order_ref: 'test-order' }, { key })).status, 'IDEMPOTENCY_CONFLICT');
  assert.equal((await issue(plan, { order_ref: 'test-order' })).status, 'ORDER_ALREADY_REGISTERED');
  assert.equal((await issue(plan, {}, { actor: revoker })).http, 403);
  assert.equal((await issue(plan, {}, { actor: '' })).http, 401);
  assert.equal((await issue(plan, {}, { actor: bot })).status, 'INVALID_ORDER_REFERENCE');
  assert.equal((await issue(plan, { order_ref: 'test-bot-order' }, { actor: bot })).http, 201);
  assert.equal((await admin('register', { plan_id: plan, code: result.code }, { actor: bot })).http, 403);
  assert.equal((await admin('register', { plan_id: plan, code: result.code })).status, 'ALREADY_REGISTERED');

  const external = randomBytes(8).toString('hex').toUpperCase();
  assert.equal((await admin('register', { plan_id: plan, code: external })).http, 201);
  assert.equal((await admin('register', { plan_id: plan, code: external })).status, 'ALREADY_REGISTERED');
  assert.equal((await admin('register', { plan_id: plan, code: external + 'X' })).status, 'INVALID_CODE');
  assert.equal((await admin('revoke', { code_id: result.code_id, reason: 'validation' })).http, 403);
  now += 300_001;
  const replay = await issue(plan, { order_ref: 'test-order' }, { key });
  assert.equal(replay.code_id, result.code_id);
  assert.ok(!Object.hasOwn(replay, 'code'));
  const db = new DatabaseSync(database, { readOnly: true });
  assert.equal(db.prepare('SELECT COUNT(*) as total FROM audit WHERE code_id=?').get(result.code_id).total, 1);
  assert.ok(!readFileSync(database + '-wal').includes(Buffer.from(result.code)));
  assert.ok(!readFileSync(database + '-wal').includes(Buffer.from(normalizeCode(result.code))));
  db.close();
});

for (const count of [1, 2, 3, 4, 5]) {
  test(`paid ${count}-device plan: new issuance, no reservation, shared expiry and concurrent final slot`, async () => {
    now += 61_000;
    const devices = await Promise.all(Array.from({ length: count + 1 }, () => enroll()));
    // These installations already exist before the new code is issued.
    const prior = await state(devices[0]);
    assert.equal(prior.status, 'NO_SUBSCRIPTION');
    const issued = await issue(planId(count));
    const validation = await redeem(devices[0], 'validate', issued.code);
    assert.equal(validation.status, 'VALID');
    assert.equal(validation.remainingDeviceSlots, count);
    assert.equal((await state(devices[0])).status, 'NO_SUBSCRIPTION');
    const firstAt = now;
    for (let index = 0; index < count - 1; index++) {
      const activated = await redeem(devices[index], 'activate', issued.code);
      assert.equal(activated.status, 'ACTIVATED');
      assert.equal(activated.grant.expiresAt, firstAt + 2_592_000_000);
      now += 1000;
    }
    const lastKey = randomUUID();
    const candidates = devices.slice(-2);
    const race = await Promise.all(candidates.map((device) => redeem(device, 'activate', issued.code, { key: lastKey })));
    const winner = race.findIndex((result) => result.status === 'ACTIVATED');
    assert.ok(winner >= 0);
    assert.equal(race[1 - winner].status, count === 1 ? 'ACTIVE_ON_ANOTHER_DEVICE' : 'DEVICE_LIMIT_REACHED');
    const activation = race[winner];
    assert.equal(activation.grant.devices.length, count);
    assert.equal(activation.grant.expiresAt, firstAt + 2_592_000_000);
    assert.equal(activation.grant.deviceAuthorized, true);
    assert.ok(activation.grant.leaseUntil <= now + 300_000);
    const restored = await redeem(candidates[winner], 'activate', issued.code, { key: lastKey });
    assert.equal(restored.grant.expiresAt, activation.grant.expiresAt);
    assert.equal(restored.registered_devices, count);
    assert.equal((await redeem(candidates[winner], 'activate', randomBytes(8).toString('hex'), { key: lastKey })).http, 409);
    const revoked = { code_id: issued.code_id, reason: 'validation' };
    const revokeOptions = { actor: revoker, key: randomUUID() };
    assert.equal((await admin('revoke', revoked, revokeOptions)).status, 'REVOKED');
    assert.equal((await admin('revoke', revoked, revokeOptions)).status, 'REVOKED');
    assert.equal((await state(candidates[winner])).status, 'DEVICE_REVOKED');
    assert.equal((await redeem(candidates[winner], 'activate', issued.code, { key: lastKey })).status, 'REVOKED_CODE');
  });
}

test('trial is separate, expires after an hour and after use cannot be reused for a second trial', async () => {
  const device = await enroll();
  const code = (await issue('free_trial')).code;
  const paid = (await issue(planId(1))).code;
  assert.equal((await redeem(device, 'validate', code)).status, 'PLAN_MISMATCH');
  assert.equal((await redeem(device, 'validate', paid, { type: 'trial' })).status, 'PLAN_MISMATCH');
  const trial = await redeem(device, 'activate', code, { type: 'trial' });
  assert.equal(trial.grant.status, 'ACTIVE_FREE_TRIAL');
  assert.equal(trial.grant.expiresAt, now + 3_600_000);
  assert.equal((await redeem(device, 'activate', code, { expectedType: 'trial' })).status, 'ACTIVATED');
  now += 3_600_000;
  assert.equal((await state(device)).status, 'EXPIRED_FREE_TRIAL');
  assert.equal((await redeem(device, 'activate', code, { type: 'trial' })).status, 'EXPIRED_CODE');
  const next = (await issue('free_trial')).code;
  assert.equal((await redeem(device, 'activate', next, { type: 'trial' })).status, 'TRIAL_ALREADY_USED');
});

test('redeem deadline is distinct from subscription, Unicode lookalikes and overlength never match', async () => {
  const first = await enroll();
  const second = await enroll();
  const code = (await issue(planId(2), { redeem_until: new Date(now + 2000).toISOString() })).code;
  const canonical = normalizeCode(code);
  assert.equal((await redeem(first, 'validate', ' ' + code.toLowerCase() + ' ')).status, 'VALID');
  for (const input of [canonical + 'A', '０' + canonical.slice(1), code + ' ' + code, code.replace('-', '–'), canonical + '\v']) {
    assert.equal((await redeem(first, 'validate', input)).status, 'INVALID_CODE');
  }
  assert.equal((await redeem(first, 'activate', code)).status, 'ACTIVATED');
  now += 2000;
  assert.equal((await redeem(second, 'activate', code)).status, 'EXPIRED_CODE');
  assert.equal((await redeem(first, 'activate', code)).status, 'ACTIVATED');
  now += 2_592_000_000;
  const renewedSession = await enroll(first);
  assert.equal((await state(renewedSession)).status, 'EXPIRED_SUBSCRIPTION');
});

test('rate limits requests and migration/restart retains entitlements and rotated-pepper recognition', async () => {
  const device = await enroll();
  const code = (await issue(planId(1))).code;
  for (let index = 0; index < 60; index++) assert.equal((await state(device)).http, 200);
  assert.equal((await state(device)).http, 429);
  now += 61_000;
  assert.equal((await redeem(device, 'activate', code)).status, 'ACTIVATED');
  await stop();
  await start({
    ...env, LIGH7NING_ACTIVE_PEPPER: 'v2',
    LIGH7NING_CODE_PEPPERS: JSON.stringify({ v1: originalPepper, v2: randomBytes(32).toString('base64') }),
  });
  assert.equal((await redeem(device, 'validate', code)).status, 'VALID');
  assert.equal((await state(device)).status, 'ACTIVE_SUBSCRIPTION');
  const newCode = (await issue(planId(2))).code;
  assert.equal((await redeem(device, 'validate', newCode)).status, 'VALID');
});

test('the manual Telegram checkout requires reviewer approval and delivers one real code after retry', async () => {
  const { createTelegramShop } = await import('./telegram-shop.mjs');
  const reviewer = 3051;
  const buyer = 3052;
  const shopConfig = { prices: { [planId(2)]: 310_000 }, reviewer };
  let shop = service.openManualShop(shopConfig);
  const calls = [];
  let failDelivery = true;
  const isCodeDelivery = (data) => data.chat_id === buyer && data.text?.startsWith('واریز تأیید شد.');
  const makeBot = () => createTelegramShop({
    shop, card: '۰۰۰۰-۰۰۰۰-۰۰۰۰-۰۰۰۰', cardholder: 'Test only',
    api: async (method, data) => {
      calls.push({ method, data });
      if (failDelivery && isCodeDelivery(data)) {
        failDelivery = false;
        throw new Error('simulated connection interruption');
      }
    },
  });
  let bot = makeBot();
  const click = (actor, data, type = 'private') => bot.handleUpdate({
    callback_query: { id: 'test-callback', from: { id: actor }, message: { chat: { id: actor, type } }, data },
  });
  const photo = { file_id: 'telegram-fixture', file_unique_id: randomUUID(), file_size: 2010 };
  const sendReceipt = (actor, blob, type = 'private') => bot.handleUpdate({
    message: { from: { id: actor }, chat: { id: actor, type }, photo: [blob] },
  });

  await click(buyer, 'plan:' + planId(2), 'group');
  assert.equal(shop.latest(buyer), undefined);
  await click(buyer, 'plan:' + planId(2));
  const order = shop.latest(buyer);
  assert.equal(order.toman, 310_000);
  assert.equal(calls.at(-1).data.chat_id, buyer);
  assert.match(calls.at(-1).data.text, /0000-0000-0000-0000/);
  await sendReceipt(buyer, photo, 'group');
  assert.equal(shop.latest(buyer).state, 'awaiting');
  await sendReceipt(buyer, photo);
  assert.equal(shop.latest(buyer).state, 'review');
  assert.deepEqual(shop.deliveries(), []);

  await bot.flush();
  const reviewMessage = calls.find(({ method }) => method === 'sendPhoto').data;
  assert.equal(reviewMessage.chat_id, reviewer);
  const [[approve]] = reviewMessage.reply_markup.inline_keyboard;
  await click(buyer, approve.callback_data);
  assert.equal(shop.latest(buyer).state, 'review');

  await click(reviewer, approve.callback_data);
  await click(reviewer, approve.callback_data);
  assert.equal(shop.latest(buyer).state, 'approved');
  const db = new DatabaseSync(database, { readOnly: true });
  try {
    const findOrderCode = () => db.prepare('SELECT id FROM redeem_codes WHERE order_ref=?').all('telegram-shop:' + order.id);
    assert.equal(findOrderCode().length, 1);
    await bot.flush();
    assert.equal(shop.latest(buyer).state, 'approved');
    assert.deepEqual(shop.deliveries(), []);
    await stop();
    await start(currentEnv);
    shop = service.openManualShop(shopConfig);
    bot = makeBot();
    now += 61_000;
    await bot.flush();
    assert.equal(shop.latest(buyer).state, 'delivered');
    const deliveries = calls.filter(({ data }) => isCodeDelivery(data));
    assert.equal(deliveries.length, 2);
    const code = deliveries[1].data.reply_markup.inline_keyboard[0][0].copy_text.text;
    assert.ok(code === deliveries[0].data.reply_markup.inline_keyboard[0][0].copy_text.text, 'Retry changed the issued code');
    assert.ok(normalizeCode(code));
    const stored = db.prepare('SELECT encrypted_code FROM manual_shop_orders WHERE id=?').get(order.id);
    assert.equal(stored.encrypted_code, null);
    const owner = await enroll();
    assert.equal((await redeem(owner, 'validate', code)).status, 'VALID');
    const activated = await redeem(owner, 'activate', code);
    assert.equal(activated.status, 'ACTIVATED');
    assert.equal(activated.grant.plan.maxDevices, 2);
    assert.equal(activated.grant.expiresAt - activated.grant.activatedAt, 2_592_000_000);
    const revoked = await admin('revoke', { code_id: findOrderCode()[0].id, reason: 'test' }, { actor: revoker });
    assert.equal(revoked.status, 'REVOKED');
    assert.equal(shop.latest(buyer).state, 'revoked');
  } finally {
    db.close();
  }
});

test('a rejected receipt cannot approve a replacement or be reused on another order', () => {
  const reviewer = 98_001;
  const shop = service.openManualShop({ prices: { [planId(1)]: 100 }, reviewer });
  const first = shop.selectPlan(98_002, planId(1));
  const second = shop.selectPlan(98_003, planId(1));
  assert.notEqual(first.id, second.id);
  const receipt = { media: 'photo', fileId: 'sample', uniqueId: randomUUID() };
  assert.equal(shop.attachReceipt(98_002, receipt), 'submitted');
  const original = shop.receipts().find(({ orderId }) => orderId === first.id);
  assert.equal(shop.review(reviewer, original.id, 'reject'), 'rejected');
  assert.equal(shop.receipts().find(({ id }) => id === original.id).decision, 'reject');
  assert.equal(shop.attachReceipt(98_003, receipt), 'duplicate');
  assert.equal(shop.attachReceipt(98_002, { ...receipt, uniqueId: randomUUID() }), 'submitted');
  assert.equal(shop.review(reviewer, original.id, 'approve'), 'closed');
  assert.equal(shop.latest(98_002).state, 'review');
});


test('upgrading a version-one database preserves its existing redeem records', () => {
  const legacy = join(folder, 'legacy.db');
  const old = new DatabaseSync(legacy);
  old.exec(readFileSync(new URL('./migrations/001_initial.sql', import.meta.url), 'utf-8'));
  old.exec('PRAGMA user_version=1');
  old.prepare(`INSERT INTO redeem_codes(id,pepper_version,digest,plan_id,duration_seconds,capacity,trial,created_at)
    VALUES (?, ?, ?, ?, ?, ?, ?, ?)`).run('version-one-record', 'v1', 'test-digest', planId(1), 2_592_000, 1, 0, now);
  old.close();
  const upgraded = createEntitlements({ database: legacy, config: configFromEnv(env) });
  const reader = new DatabaseSync(legacy, { readOnly: true });
  try {
    assert.equal(reader.prepare('PRAGMA user_version').get().user_version, 2);
    assert.equal(reader.prepare('SELECT id FROM redeem_codes').get().id, 'version-one-record');
    assert.deepEqual(upgraded.openManualShop({ prices: { [planId(1)]: 100 }, reviewer: 1 }).deliveries(), []);
  } finally {
    reader.close();
    upgraded.close();
  }
});
