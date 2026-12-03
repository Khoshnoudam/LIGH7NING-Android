import { setTimeout as delay } from 'node:timers/promises';
import { pathToFileURL } from 'node:url';
import { configFromEnv, createEntitlements } from './redeem.mjs';

const validId = (id) => Number.isSafeInteger(id) && id > 0;
const money = new Intl.NumberFormat('fa-IR');
const toman = (amount) => money.format(amount) + ' تومان';
const buttons = (...rows) => ({ reply_markup: { inline_keyboard: rows } });
const button = (text, callback_data) => ({ text, callback_data });
const validCallback = /^(approve|reject):([a-f0-9-]{36})$/;
const MAX_RECEIPT_BYTES = 10 * 1024 * 1024;

class TelegramError extends Error {
  constructor(code) {
    super('Telegram request rejected');
    this.code = code;
  }
}

function telegramClient(token) {
  return async (method, body, signal) => {
    const timeout = AbortSignal.timeout(method === 'getUpdates' ? 22_000 : 10_000);
    const response = await fetch('https://api.telegram.org/bot' + token + '/' + method, {
      method: 'POST', redirect: 'error', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
      signal: signal ? AbortSignal.any([timeout, signal]) : timeout,
    });
    const reply = await response.json();
    if (!response.ok || reply.ok !== true) throw new TelegramError(reply.error_code ?? response.status);
    return reply.result;
  };
}

function receiptFrom(message) {
  const document = message.document;
  const photo = message.photo?.at(-1);
  const file = photo ?? document;
  if (!file || (file.file_size ?? 0) > MAX_RECEIPT_BYTES ||
      (!photo && !['application/pdf', 'image/jpeg', 'image/png'].includes(document?.mime_type))) return null;
  return { media: photo ? 'photo' : 'document', fileId: file.file_id, uniqueId: file.file_unique_id };
}

function planName(planId) {
  return 'اشتراک ۳۰روزهٔ ' + money.format(Number(planId.split('_')[1])) + ' دستگاه';
}

export function createTelegramShop({ shop, api, card, cardholder }) {
  const digits = typeof card === 'string' ? card.replace(/[۰-۹٠-٩]/g, (digit) => String('۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩'.indexOf(digit) % 10))
    .replace(/[ -]/g, '') : '';
  if (!/^\d{16}$/.test(digits) || typeof cardholder !== 'string' || !cardholder.trim() ||
      cardholder.length > 80 || /[\r\n]/.test(cardholder)) throw new Error('Configure the recipient card and cardholder');
  const cardText = digits.match(/.{4}/g).join('-');
  const statusLabel = {
    awaiting: 'منتظر فیش واریز',
    review: 'در انتظار بررسی مدیر',
    approved: 'تأیید شده و در صف تحویل',
    delivered: 'کد تحویل داده شد',
    canceled: 'لغو شده',
    revoked: 'اشتراک ابطال شده',
  };
  const receiptLabel = {
    submitted: 'فیش ثبت شد. پس از بررسی و تأیید مدیر، کد در همین چت می‌رسد.',
    'in-review': 'فیش این سفارش در صف بررسی است.',
    'no-order': 'اول پلن را از منوی خرید انتخاب کن.',
    duplicate: 'این تصویر قبلاً ثبت شده. اگر لازم است فیش دیگری بفرست یا با مدیر تماس بگیر.',
    invalid: 'عکس فیش یا فایل PDF تا ۱۰ مگابایت بفرست.',
  };
  const send = (chat_id, text, extra = {}) => api('sendMessage', { chat_id, text, ...extra });
  const answer = (callback_query_id, text) => api('answerCallbackQuery', { callback_query_id, text });
  const menu = () => buttons(
    ...shop.plans.map((plan) => [button(planName(plan.id) + ' · ' + toman(plan.toman), 'plan:' + plan.id)]),
    [button('وضعیت سفارش', 'status')],
  );
  const orderSummary = (order) => [planName(order.plan_id), toman(order.toman), 'شمارهٔ سفارش ' + order.id].join('\n');

  async function showStatus(buyer) {
    const order = shop.latest(buyer);
    await send(buyer, order ? orderSummary(order) + '\n' + statusLabel[order.state] : 'سفارشی ثبت نشده است.', menu());
  }

  async function choose(buyer, id) {
    const order = shop.selectPlan(buyer, id);
    if (!order) return send(buyer, 'این پلن در دسترس نیست.', menu());
    if (order.state === 'review') return send(buyer, 'سفارش قبلی هنوز در حال بررسی است.\n' + orderSummary(order));
    return send(buyer, [
      'اطلاعات سفارش فعلی', orderSummary(order), 'شمارهٔ کارت مقصد', cardText, 'به نام ' + cardholder,
      'مبلغ سفارش را واریز کن و تصویر فیش را همین‌جا بفرست.',
    ].join('\n'), buttons([{ text: 'کپی شمارهٔ کارت', copy_text: { text: digits } }, button('لغو سفارش', 'cancel')]));
  }

  async function callback(data, buyer, id) {
    const review = validCallback.exec(data);
    if (review) {
      const result = shop.review(buyer, review[2], review[1]);
      await answer(id, {
        approved: 'تأیید شد. کد در صف ارسال به مشتری قرار گرفت.',
        rejected: 'رد شد. مشتری می‌تواند فیش جدید بفرستد.',
        closed: 'این فیش قبلاً بررسی شده یا در دسترس نیست.',
        forbidden: 'این دکمه مخصوص مدیر است.',
      }[result]);
      return;
    }
    await answer(id);
    if (data.startsWith('plan:')) return choose(buyer, data.slice(5));
    if (data === 'status') return showStatus(buyer);
    if (data === 'cancel') {
      return send(buyer, shop.cancel(buyer) ? 'سفارش لغو شد.' : 'سفارشی که در انتظار فیش باشد پیدا نشد.', menu());
    }
  }

  async function handleUpdate(update) {
    const clicked = update.callback_query;
    if (clicked) {
      const chat = clicked.message?.chat;
      if (chat?.type === 'private' && validId(chat.id) && clicked.from?.id === chat.id && typeof clicked.data === 'string') {
        await callback(clicked.data, chat.id, clicked.id);
      }
      return;
    }
    const message = update.message;
    const chat = message?.chat;
    if (chat?.type !== 'private' || !validId(chat.id) || message.from?.id !== chat.id) return;
    const buyer = chat.id;
    if (message.photo || message.document) {
      const receipt = receiptFrom(message);
      await send(buyer, receiptLabel[receipt ? shop.attachReceipt(buyer, receipt) : 'invalid']);
      return;
    }
    const command = typeof message.text === 'string' ? message.text.trim().split(/\s+/, 1)[0] : '';
    if (command === '/status') return showStatus(buyer);
    if (command === '/cancel') {
      return send(buyer, shop.cancel(buyer) ? 'سفارش لغو شد.' : 'سفارشی که در انتظار فیش باشد پیدا نشد.', menu());
    }
    if (command === '/start' || command === '/help') {
      await send(buyer, 'به فروشگاه LIGH7NING خوش آمدی. پلن را انتخاب کن یا وضعیت سفارشت را ببین.', menu());
    }
  }

  async function flush() {
    for (const receipt of shop.receipts()) {
      try {
        if (receipt.decision === 'reject') {
          await send(receipt.buyer_id, 'فیش تأیید نشد. شمارهٔ سفارش ' + receipt.orderId + '\nمی‌توانی فیش تازه بفرستی.');
        } else {
          await api(receipt.media === 'photo' ? 'sendPhoto' : 'sendDocument', {
            chat_id: shop.reviewer, [receipt.media]: receipt.fileId,
            caption: orderSummary({ id: receipt.orderId, plan_id: receipt.plan_id, toman: receipt.toman }) +
              '\nپس از بررسی واریز در حساب بانکی، تصمیم را ثبت کن.',
            ...buttons([button('واریز تأیید شد', 'approve:' + receipt.id), button('رد فیش', 'reject:' + receipt.id)]),
          });
        }
        shop.receiptSent(receipt.id);
      } catch {
        shop.deferReceipt(receipt.id);
      }
    }
    for (const order of shop.deliveries()) {
      try {
        const code = shop.deliveryCode(order);
        await send(order.buyer_id, [
          'واریز تأیید شد. کد اشتراک LIGH7NING', code, 'سفارش ' + order.id,
          'کد را در بخش Redeem Code برنامه وارد کن. اعتبار ۳۰روزه از اولین فعال‌سازی شروع می‌شود.',
        ].join('\n'), buttons([{ text: 'کپی کد', copy_text: { text: code } }]));
        shop.delivered(order.id);
      } catch {
        shop.deferDelivery(order.id);
      }
    }
  }
  return { handleUpdate, flush };
}

async function main(env) {
  process.umask(0o077);
  const token = env.LIGH7NING_TELEGRAM_TOKEN ?? '';
  if (!/^\d+:[A-Za-z0-9_-]{20,100}$/.test(token) || !env.LIGH7NING_DB_PATH) {
    throw new Error('Configure the Telegram token and shared database');
  }
  const reviewId = env.LIGH7NING_SHOP_REVIEWER_ID;
  const prices = JSON.parse(env.LIGH7NING_SHOP_PRICES ?? '{}');
  if (!prices || typeof prices !== 'object' || Array.isArray(prices)) throw new Error('Configure the shop price object');
  const service = createEntitlements({ database: env.LIGH7NING_DB_PATH, config: configFromEnv(env) });
  const stop = new AbortController();
  process.once('SIGINT', () => stop.abort());
  process.once('SIGTERM', () => stop.abort());
  try {
    const shop = service.openManualShop({ prices, reviewer: Number(reviewId) });
    const api = telegramClient(token);
    const bot = createTelegramShop({
      shop, api, card: env.LIGH7NING_SHOP_CARD ?? '', cardholder: env.LIGH7NING_SHOP_CARDHOLDER,
    });
    console.log('LIGH7NING manual shop started');
    while (!stop.signal.aborted) {
      try {
        await bot.flush();
        const updates = await api('getUpdates', {
          offset: shop.offset(), timeout: 10, limit: 20, allowed_updates: ['message', 'callback_query'],
        }, stop.signal);
        for (const update of updates) {
          try {
            await bot.handleUpdate(update);
          } catch (error) {
            // A deleted callback or blocked chat must not stall later updates.
            if (!(error instanceof TelegramError) || ![400, 403].includes(error.code)) throw error;
          }
          shop.acknowledge(update.update_id);
        }
      } catch {
        if (stop.signal.aborted) break;
        console.error('Could not process Telegram updates. Retrying.');
        await delay(3000, undefined, { signal: stop.signal }).catch(() => {});
      }
    }
  } finally {
    service.close();
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    await main(process.env);
  } catch {
    console.error('Could not start the shop. Check its server-side configuration and database.');
    process.exitCode = 1;
  }
}
