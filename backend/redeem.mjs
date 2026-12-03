import {
  createCipheriv, createDecipheriv, createHash, createHmac, createPublicKey,
  randomBytes, randomInt, randomUUID, timingSafeEqual, verify,
} from 'node:crypto';
import { readFileSync } from 'node:fs';
import { DatabaseSync } from 'node:sqlite';
import { createManualShop } from './manual-shop.mjs';

const MINUTE = 60_000;
const SESSION_TTL = 24 * 60 * MINUTE;
const CODE_ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789';
const UUID = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/;
const REQUEST_KEY = /^[a-zA-Z0-9._:-]{8,128}$/;
const BASE64 = /^[A-Za-z0-9+/]+={0,2}$/;
const OPAQUE = /^[A-Za-z0-9_-]{43}$/;
const paidPlans = Array.from({ length: 5 }, (_, index) => {
  const maxDevices = index + 1;
  const device = maxDevices === 1 ? 'device' : 'devices';
  return { id: `monthly_${maxDevices}_${device}`, durationSeconds: 2_592_000, maxDevices, trial: false };
});

class ApiError extends Error {
  constructor(http, status) {
    super(status);
    this.http = http;
    this.status = status;
  }
}

const sha = (input, encoding = 'hex') => createHash('sha256').update(input).digest(encoding);
const keyedDigest = (key, purpose, value) => createHmac('sha256', key).update(purpose + '\0').update(value).digest('hex');
const secret = () => randomBytes(32).toString('base64url');
const response = (status, fields = {}, http = 200) => ({ http, body: { status, ...fields } });
const present = (code) => code.match(/.{4}/g).join('-');

export function normalizeCode(input) {
  if (typeof input !== 'string' || input.length > 80) return null;
  const text = input.replace(/^[ \t\r\n]+|[ \t\r\n]+$/g, '');
  if (!/^(?:[A-Za-z0-9]{16}|[A-Za-z0-9]{4}(?:[ \t\r\n]*-[ \t\r\n]*[A-Za-z0-9]{4}){3}|[A-Za-z0-9]{4}(?:[ \t\r\n]+[A-Za-z0-9]{4}){3})$/.test(text)) return null;
  return text.replace(/[ \t\r\n-]/g, '').toUpperCase();
}

function decodeSecret(value) {
  if (typeof value !== 'string' || !BASE64.test(value)) throw new Error('Invalid secret configuration');
  const bytes = Buffer.from(value, 'base64');
  if (bytes.length !== 32 || bytes.toString('base64') !== value) throw new Error('Secrets must be 32 random base64 bytes');
  return bytes;
}

export function configFromEnv(env) {
  const configuredPeppers = JSON.parse(env.LIGH7NING_CODE_PEPPERS ?? '{}');
  const peppers = new Map(Object.entries(configuredPeppers).map(([version, value]) => {
    if (!/^[\w-]{1,24}$/.test(version)) throw new Error('Invalid pepper version');
    return [version, decodeSecret(value)];
  }));
  const activePepper = env.LIGH7NING_ACTIVE_PEPPER;
  if (!peppers.has(activePepper) || peppers.size > 8) throw new Error('Configure 1–8 peppers including the active version');
  const replayKey = decodeSecret(env.LIGH7NING_ISSUE_REPLAY_KEY);
  const tokens = new Map([
    ['issuer', env.LIGH7NING_ADMIN_ISSUER_TOKEN],
    ['revoker', env.LIGH7NING_ADMIN_REVOKER_TOKEN],
    ['bot-issuer', env.LIGH7NING_BOT_ISSUER_TOKEN],
  ].filter(([, value]) => value !== undefined).map(([role, value]) => {
    if (!/^[A-Za-z0-9_-]{43,128}$/.test(value)) throw new Error('Use random admin tokens of at least 32 bytes');
    return [role, sha(value)];
  }));
  if (!tokens.has('issuer') || !tokens.has('revoker') || new Set(tokens.values()).size !== tokens.size) {
    throw new Error('Separate issuer, revoker and optional bot credentials are required');
  }
  const trialSeconds = Number(env.LIGH7NING_TRIAL_SECONDS ?? 3600);
  if (!Number.isSafeInteger(trialSeconds) || trialSeconds < 60 || trialSeconds > 86_400) throw new Error('Invalid trial duration');
  return { peppers, activePepper, replayKey, tokens, trialSeconds };
}

function openDatabase(path) {
  const db = new DatabaseSync(path);
  db.exec('PRAGMA foreign_keys=ON; PRAGMA busy_timeout=5000; PRAGMA journal_mode=WAL; PRAGMA synchronous=FULL');
  db.exec('BEGIN IMMEDIATE');
  try {
    const { user_version: version } = db.prepare('PRAGMA user_version').get();
    if (version === 0) {
      db.exec(readFileSync(new URL('./migrations/001_initial.sql', import.meta.url), 'utf-8'));
    } else if (version !== 1 && version !== 2) throw new Error('Unsupported database version');
    if (version < 2) {
      db.exec(readFileSync(new URL('./migrations/002_manual_shop.sql', import.meta.url), 'utf-8'));
      db.exec('PRAGMA user_version=2');
    }
    db.exec('COMMIT');
  } catch (error) {
    db.exec('ROLLBACK');
    db.close();
    throw error;
  }
  return db;
}

function proofKey(encoded) {
  if (typeof encoded !== 'string' || encoded.length > 160 || !BASE64.test(encoded)) return null;
  try {
    const key = createPublicKey({ key: Buffer.from(encoded, 'base64'), type: 'spki', format: 'der' });
    return key.asymmetricKeyType === 'ec' && key.asymmetricKeyDetails.namedCurve === 'prime256v1' &&
      key.export({ type: 'spki', format: 'der' }).toString('base64') === encoded ? key : null;
  } catch {
    return null;
  }
}

function hasProof(request, key) {
  const { method, path, raw, headers, requestKey, nonce } = request;
  const signature = headers['x-request-signature'];
  if (!key || typeof signature !== 'string' || signature.length > 104 || !BASE64.test(signature)) return false;
  const message = [method, path, nonce, sha(raw, 'base64'), requestKey].join('\n');
  return verify('sha256', Buffer.from(message), key, Buffer.from(signature, 'base64'));
}

function parseDeadline(value, now) {
  if (value === undefined || value === null) return null;
  if (typeof value !== 'string' || !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{3})?Z$/.test(value)) {
    throw new ApiError(422, 'INVALID_REDEEM_UNTIL');
  }
  const milliseconds = Date.parse(value);
  const formatted = value.includes('.') ? value : value.replace('Z', '.000Z');
  if (!Number.isFinite(milliseconds) || milliseconds <= now || new Date(milliseconds).toISOString() !== formatted) {
    throw new ApiError(422, 'INVALID_REDEEM_UNTIL');
  }
  return milliseconds;
}

function planMetadata(row) {
  const trial = Boolean(row.trial);
  const maxDevices = row.capacity;
  return {
    id: row.plan_id, name: trial ? 'Free Trial' : `30 days · ${maxDevices} ${maxDevices === 1 ? 'device' : 'devices'}`,
    description: trial ? 'Free Trial' : 'No traffic volume cap', durationSeconds: row.duration_seconds,
    maxDevices, trial, isAvailable: true, features: [],
  };
}

export function createEntitlements({ database, config, clock = Date.now }) {
  const db = openDatabase(database);
  for (const { pepper_version: version } of db.prepare('SELECT DISTINCT pepper_version FROM redeem_codes').all()) {
    if (!config.peppers.has(version)) {
      db.close();
      throw new Error('A stored code uses a missing pepper version');
    }
  }
  const plans = [...paidPlans, { id: 'free_trial', durationSeconds: config.trialSeconds, maxDevices: 1, trial: true }];
  const query = (sql, ...args) => db.prepare(sql).get(...args);
  const all = (sql, ...args) => db.prepare(sql).all(...args);
  const run = (sql, ...args) => db.prepare(sql).run(...args);
  let lastCleanup = -Infinity;

  function transaction(operation) {
    db.exec('BEGIN IMMEDIATE');
    try {
      const result = operation();
      db.exec('COMMIT');
      return result;
    } catch (error) {
      db.exec('ROLLBACK');
      throw error;
    }
  }

  function cleanup(now) {
    if (now - lastCleanup < MINUTE) return;
    transaction(() => {
      for (const table of ['challenges', 'sessions', 'request_nonces']) run(`DELETE FROM ${table} WHERE expires_at <= ?`, now);
      run('DELETE FROM rate_limits WHERE window < ?', Math.floor(now / MINUTE) - 1);
      run('DELETE FROM idempotency WHERE expires_at <= ?', now);
      run('UPDATE idempotency SET encrypted_reply=NULL, replay_until=NULL WHERE replay_until <= ?', now);
    });
    lastCleanup = now;
  }

  function rate(scope, limit, now) {
    const row = query(`INSERT INTO rate_limits VALUES (?, ?, 1) ON CONFLICT(scope, window)
      DO UPDATE SET count=min(count + 1, ?) RETURNING count`, scope, Math.floor(now / MINUTE), limit + 1);
    if (row.count > limit) throw new ApiError(429, 'RATE_LIMITED');
  }

  function bindRequest(request, actor, operation, digest) {
    const row = query('SELECT * FROM idempotency WHERE actor=? AND operation=? AND key=?', actor, operation, request.requestKey);
    if (row && row.request_digest !== digest) throw new ApiError(409, 'IDEMPOTENCY_CONFLICT');
    return row;
  }

  function findCode(normalized) {
    if (!normalized) return null;
    for (const [version, pepper] of config.peppers) {
      const row = query('SELECT * FROM redeem_codes WHERE pepper_version=? AND digest=?', version, keyedDigest(pepper, 'code', normalized));
      if (row) return row;
    }
    return null;
  }

  function encryptCode(code, actor, key) {
    const iv = randomBytes(12);
    const cipher = createCipheriv('aes-256-gcm', config.replayKey, iv);
    cipher.setAAD(Buffer.from(`${actor}\n${key}`));
    const ciphertext = Buffer.concat([cipher.update(code, 'ascii'), cipher.final()]);
    return Buffer.concat([iv, cipher.getAuthTag(), ciphertext]).toString('base64');
  }

  function decryptCode(encrypted, actor, key) {
    const bytes = Buffer.from(encrypted, 'base64');
    const cipher = createDecipheriv('aes-256-gcm', config.replayKey, bytes.subarray(0, 12));
    cipher.setAAD(Buffer.from(`${actor}\n${key}`));
    cipher.setAuthTag(bytes.subarray(12, 28));
    return Buffer.concat([cipher.update(bytes.subarray(28)), cipher.final()]).toString('ascii');
  }

  function adminRole(request, operation) {
    const match = /^Bearer ([A-Za-z0-9_-]{43,128})$/.exec(request.headers.authorization ?? '');
    const digest = Buffer.from(sha(match?.[1] ?? ''), 'hex');
    let actor;
    for (const [role, expected] of config.tokens) {
      if (timingSafeEqual(digest, Buffer.from(expected, 'hex'))) actor = role;
    }
    if (!actor) throw new ApiError(401, 'AUTH_REQUIRED');
    const permitted = operation === 'revoke' ? actor === 'revoker'
      : actor === 'issuer' || (actor === 'bot-issuer' && operation === 'issue');
    if (!permitted) throw new ApiError(403, 'FORBIDDEN');
    return actor;
  }

  function admin(request, operation, now) {
    const actor = adminRole(request, operation);
    rate(`admin:${actor}`, 60, now);
    if (!REQUEST_KEY.test(request.requestKey)) throw new ApiError(422, 'IDEMPOTENCY_KEY_REQUIRED');
    const { body } = request;
    return transaction(() => {
      const requestDigest = keyedDigest(config.replayKey, 'admin-request', request.raw);
      const previous = bindRequest(request, actor, operation, requestDigest);
      if (operation === 'revoke') {
        if (!UUID.test(body.code_id ?? '') || typeof body.reason !== 'string' || !body.reason.trim() || body.reason.length > 120) {
          throw new ApiError(422, 'INVALID_REQUEST');
        }
        if (!query('SELECT id FROM redeem_codes WHERE id=?', body.code_id)) throw new ApiError(404, 'CODE_NOT_FOUND');
        if (!previous) {
          const changed = run('UPDATE redeem_codes SET revoked_at=? WHERE id=? AND revoked_at IS NULL', now, body.code_id);
          if (changed.changes) {
            run('INSERT INTO audit(recorded_at,actor,operation,code_id) VALUES (?,?,?,?)', now, actor, operation, body.code_id);
            run(`UPDATE manual_shop_orders SET state='revoked',encrypted_code=NULL,delivery_after=NULL
              WHERE code_id=?`, body.code_id);
          }
          run('INSERT INTO idempotency(actor,operation,key,request_digest,code_id) VALUES(?,?,?,?,?)',
            actor, operation, request.requestKey, requestDigest, body.code_id);
        }
        return response('REVOKED', { code_id: body.code_id });
      }
      if (previous) {
        const row = query('SELECT * FROM redeem_codes WHERE id=?', previous.code_id);
        const original = row.revoked_at === null && previous.encrypted_reply && previous.replay_until > now
          ? decryptCode(previous.encrypted_reply, actor, request.requestKey) : null;
        return issueReply(row, original, 200);
      }
      const plan = plans.find(({ id }) => id === body.plan_id);
      if (!plan) throw new ApiError(422, 'PLAN_MISMATCH');
      const until = parseDeadline(body.redeem_until, now);
      const order = body.order_ref ?? null;
      if ((order !== null && (typeof order !== 'string' || !/^[A-Za-z0-9._:-]{1,120}$/.test(order))) ||
          (order === null && actor === 'bot-issuer')) throw new ApiError(422, 'INVALID_ORDER_REFERENCE');
      if (order && query('SELECT id FROM redeem_codes WHERE order_ref=?', order)) throw new ApiError(409, 'ORDER_ALREADY_REGISTERED');

      const supplied = operation === 'register' ? normalizeCode(body.code) : null;
      if (operation === 'register' && !supplied) throw new ApiError(422, 'INVALID_CODE');
      if (supplied && findCode(supplied)) throw new ApiError(409, 'ALREADY_REGISTERED');
      const { id, code } = insertCode(plan, supplied, until, order, now);
      const generated = operation === 'issue' ? code : null;
      run(`INSERT INTO idempotency(actor,operation,key,request_digest,code_id,encrypted_reply,replay_until)
        VALUES(?,?,?,?,?,?,?)`, actor, operation, request.requestKey, requestDigest, id,
        generated ? encryptCode(generated, actor, request.requestKey) : null, generated ? now + 5 * MINUTE : null);
      run('INSERT INTO audit(recorded_at,actor,operation,code_id) VALUES (?,?,?,?)', now, actor, operation, id);
      return issueReply(query('SELECT * FROM redeem_codes WHERE id=?', id), generated, 201);
    });
  }

  function insertCode(plan, supplied, until, order, now) {
    let code = supplied;
    if (code === null) {
      do {
        code = Array.from({ length: 16 }, () => CODE_ALPHABET[randomInt(CODE_ALPHABET.length)]).join('');
      } while (findCode(code));
    }
    const id = randomUUID();
    const pepper = config.peppers.get(config.activePepper);
    run(`INSERT INTO redeem_codes(id,pepper_version,digest,plan_id,duration_seconds,capacity,trial,redeem_until,order_ref,created_at)
      VALUES (?,?,?,?,?,?,?,?,?,?)`,
    id, config.activePepper, keyedDigest(pepper, 'code', code), plan.id, plan.durationSeconds, plan.maxDevices, Number(plan.trial), until, order, now);
    return { id, code: present(code) };
  }

  function issueReply(row, code, http) {
    return response(row.revoked_at === null ? 'REGISTERED' : 'REVOKED', {
      code_id: row.id, plan_id: row.plan_id, redeem_until: row.redeem_until === null ? null : new Date(row.redeem_until).toISOString(),
      ...(code ? { code } : {}),
    }, http);
  }

  function consumeNonce(request, now) {
    const result = run('INSERT OR IGNORE INTO request_nonces VALUES (?, ?, ?)', request.installation, request.nonce, now + SESSION_TTL);
    if (!result.changes) throw new ApiError(401, 'AUTH_REQUIRED');
  }

  function bootstrap(request, step, now) {
    const { body, installation } = request;
    if (body.installationId !== installation) throw new ApiError(401, 'AUTH_REQUIRED');
    rate(`bootstrap:${installation}`, 20, now);
    return transaction(() => {
      const pinned = query('SELECT public_key FROM installations WHERE id=?', installation)?.public_key;
      if (step === 'challenge') {
        if (pinned && !hasProof(request, proofKey(pinned))) throw new ApiError(401, 'AUTH_REQUIRED');
        if (pinned) consumeNonce(request, now);
        const challenge = secret();
        run('INSERT INTO challenges VALUES (?, ?, ?)', sha(challenge), installation, now + 2 * MINUTE);
        return response('CHALLENGE', { challenge });
      }
      if (!OPAQUE.test(body.challenge ?? '') || (pinned && pinned !== body.publicKey) ||
          !hasProof(request, proofKey(body.publicKey))) throw new ApiError(401, 'AUTH_REQUIRED');
      const result = run('DELETE FROM challenges WHERE digest=? AND installation_id=? AND expires_at>?', sha(body.challenge), installation, now);
      if (!result.changes) throw new ApiError(401, 'AUTH_REQUIRED');
      consumeNonce(request, now);
      if (!pinned) run('INSERT INTO installations VALUES (?, ?, ?)', installation, body.publicKey, now);
      const token = secret();
      run('INSERT INTO sessions VALUES (?, ?, ?)', sha(token), installation, now + SESSION_TTL);
      return response('SESSION', { token });
    });
  }

  function authenticate(request, now) {
    const token = /^Bearer ([A-Za-z0-9_-]{43})$/.exec(request.headers.authorization ?? '')?.[1];
    const row = token && query(`SELECT i.public_key FROM sessions s JOIN installations i ON i.id=s.installation_id
      WHERE s.digest=? AND s.installation_id=? AND s.expires_at>?`, sha(token), request.installation, now);
    if (!row || !hasProof(request, proofKey(row.public_key))) throw new ApiError(401, 'AUTH_REQUIRED');
    consumeNonce(request, now);
  }

  function eligibility(row, installation, wantsTrial, planId, now) {
    if (!row) return { status: 'INVALID_CODE' };
    if (Boolean(row.trial) !== wantsTrial || (planId != null && row.plan_id !== planId)) return { status: 'PLAN_MISMATCH' };
    if (row.revoked_at !== null) return { status: 'REVOKED_CODE' };
    const membership = query('SELECT * FROM registered_devices WHERE code_id=? AND installation_id=?', row.id, installation);
    if ((row.expires_at !== null && row.expires_at <= now) ||
        (!membership && row.redeem_until !== null && row.redeem_until <= now)) return { status: 'EXPIRED_CODE' };
    if (row.trial && !membership && query('SELECT 1 AS used FROM trial_claims WHERE installation_id=?', installation)) {
      return { status: 'TRIAL_ALREADY_USED' };
    }
    const { count } = query('SELECT COUNT(*) AS count FROM registered_devices WHERE code_id=?', row.id);
    if (!membership && count >= row.capacity) {
      return { status: row.capacity === 1 ? 'ACTIVE_ON_ANOTHER_DEVICE' : 'DEVICE_LIMIT_REACHED' };
    }
    return { status: 'VALID', membership, remaining: row.capacity - count };
  }

  function grant(row, installation, now) {
    if (!row) return {
      status: 'NO_SUBSCRIPTION', activatedAt: 0, expiresAt: 0, leaseUntil: 0, deviceAuthorized: false, devices: [],
    };
    const suffix = row.trial ? 'FREE_TRIAL' : 'SUBSCRIPTION';
    const canUse = row.revoked_at === null && row.expires_at > now;
    const devices = all(`SELECT installation_id, activated_at, last_active_at FROM registered_devices
      WHERE code_id=? ORDER BY activated_at, installation_id`, row.id)
      .map((device, index) => ({
        id: device.installation_id, name: `Android ${index + 1}`, platform: 'Android',
        activatedAt: device.activated_at, lastActiveAt: device.last_active_at,
        current: installation === device.installation_id, authorized: canUse,
      }));
    return {
      status: row.revoked_at !== null ? 'DEVICE_REVOKED' : `${canUse ? 'ACTIVE' : 'EXPIRED'}_${suffix}`,
      plan: planMetadata(row), activatedAt: row.activated_at, expiresAt: row.expires_at,
      leaseUntil: canUse ? Math.min(now + 5 * MINUTE, row.expires_at) : 0,
      deviceAuthorized: canUse && devices.some((device) => device.current), devices,
    };
  }

  function status(request, now) {
    const row = query(`SELECT c.* FROM redeem_codes c JOIN registered_devices d ON c.id=d.code_id
      WHERE d.installation_id=? ORDER BY (c.revoked_at IS NULL AND c.expires_at>?) DESC,
      c.trial ASC, c.expires_at DESC, c.id LIMIT 1`, request.installation, now);
    if (row && row.revoked_at === null && row.expires_at > now) run(`UPDATE registered_devices SET last_active_at=?
      WHERE code_id=? AND installation_id=? AND last_active_at<=?`, now, row.id, request.installation, now - MINUTE);
    const access = grant(row, request.installation, now);
    return response(access.status, { grant: access, serverTime: now });
  }

  function redeem(request, action, wantsTrial, now) {
    const { body, installation } = request;
    if (body.expected_type !== undefined && !['paid', 'trial'].includes(body.expected_type)) {
      return response('PLAN_MISMATCH');
    }
    if (wantsTrial && body.expected_type === 'paid') return response('PLAN_MISMATCH');
    return transaction(() => {
      const code = normalizeCode(body.code);
      const row = findCode(code);
      const planId = body.planId ?? body.plan_id ?? null;
      const operation = 'activate';
      if (action === operation) {
        if (!REQUEST_KEY.test(request.requestKey)) throw new ApiError(422, 'IDEMPOTENCY_KEY_REQUIRED');
        const payload = JSON.stringify([request.path, code, planId, body.expected_type ?? null]);
        const digest = keyedDigest(config.replayKey, 'activation-request', payload);
        if (!bindRequest(request, installation, operation, digest)) {
          run('INSERT INTO idempotency(actor,operation,key,request_digest,code_id,expires_at) VALUES(?,?,?,?,?,?)',
            installation, operation, request.requestKey, digest, row?.id ?? null, now + 2 * SESSION_TTL);
        }
      }
      const result = eligibility(row, installation, wantsTrial || body.expected_type === 'trial', planId, now);
      if (action === 'validate' || result.status !== 'VALID') {
        const eligible = result.status === 'VALID';
        return response(result.status, {
          eligible, eligibleForActivation: eligible, ...(eligible ? {
            plan: planMetadata(row), remainingDeviceSlots: result.remaining,
          } : {}),
        });
      }
      if (!result.membership) {
        if (row.activated_at === null) run('UPDATE redeem_codes SET activated_at=?, expires_at=? WHERE id=?',
          now, now + row.duration_seconds * 1000, row.id);
        if (row.trial) run('INSERT INTO trial_claims VALUES (?, ?)', installation, row.id);
        run('INSERT INTO registered_devices VALUES (?, ?, ?, ?)', row.id, installation, now, now);
        run('INSERT INTO audit(recorded_at,actor,operation,code_id) VALUES (?,?,?,?)', now, installation, operation, row.id);
      } else {
        run('UPDATE registered_devices SET last_active_at=? WHERE code_id=? AND installation_id=?', now, row.id, installation);
      }
      const access = grant(query('SELECT * FROM redeem_codes WHERE id=?', row.id), installation, now);
      return response('ACTIVATED', {
        grant: access, serverTime: now, subscription_id: row.id, plan_id: row.plan_id,
        activated_at: access.activatedAt, expires_at: access.expiresAt, max_registered_devices: row.capacity,
        registered_devices: access.devices.length, server_time: now,
      });
    });
  }

  function handle(request) {
    const now = clock();
    try {
      cleanup(now);
      rate(`peer:${request.peer}`, 360, now);
      const operation = /^\/v1\/admin\/redeem\/(issue|register|revoke)$/.exec(request.path)?.[1];
      if (operation && request.method === 'POST') return admin(request, operation, now);
      const step = /^\/v1\/installations\/(challenge|session)$/.exec(request.path)?.[1];
      const action = /^\/v1\/(redeem|trial)\/(validate|activate)$/.exec(request.path);
      const isStatus = request.method === 'GET' && request.path === '/v1/subscription/status';
      if (!isStatus && !(request.method === 'POST' && (step || action))) return response('NOT_FOUND', {}, 404);
      const { installation, nonce } = request;
      if (!UUID.test(installation) || !UUID.test(nonce)) throw new ApiError(401, 'AUTH_REQUIRED');
      if (step) return bootstrap(request, step, now);
      authenticate(request, now);
      rate(`device:${installation}`, 60, now);
      return isStatus ? transaction(() => status(request, now)) : redeem(request, action[2], action[1] === 'trial', now);
    } catch (error) {
      if (error instanceof ApiError) return response(error.status, {}, error.http);
      throw error;
    }
  }
  return {
    handle, close: () => db.close(),
    openManualShop({ prices, reviewer }) {
      // Only the local bot process gets this interface. The HTTP API gains no issue route.
      return createManualShop({
        query, all, run, transaction, clock, prices, reviewer, paidPlans,
        issue(plan, orderId, actor, now) {
          const issued = insertCode(plan, null, null, 'telegram-shop:' + orderId, now);
          run('INSERT INTO audit(recorded_at,actor,operation,code_id) VALUES (?,?,?,?)',
            now, 'telegram-reviewer:' + actor, 'issue', issued.id);
          return { id: issued.id, encrypted: encryptCode(issued.code, 'manual-shop', orderId) };
        },
        readCode: (encrypted, orderId) => decryptCode(encrypted, 'manual-shop', orderId),
      });
    },
  };
}
