import { randomUUID } from 'node:crypto';

export function createManualShop({ query, all, run, transaction, clock, prices, reviewer, paidPlans, issue, readCode }) {
  if (!Number.isSafeInteger(reviewer) || reviewer <= 0) throw new Error('Configure the Telegram reviewer ID');
  const activePlans = paidPlans.filter((plan) => Object.hasOwn(prices, plan.id));
  if (!activePlans.length || activePlans.length !== Object.keys(prices).length ||
      activePlans.some(({ id }) => !Number.isSafeInteger(prices[id]) || prices[id] <= 0)) {
    throw new Error('Configure positive integer toman prices for at least one paid plan');
  }

  const planList = activePlans.map((plan) => ({ id: plan.id, maxDevices: plan.maxDevices, toman: prices[plan.id] }));
  const open = (buyerId) => query(`SELECT id, plan_id, toman, state FROM manual_shop_orders
    WHERE buyer_id=? AND state IN ('awaiting', 'review')`, buyerId);

  function selectPlan(buyerId, planId) {
    const plan = planList.find(({ id }) => id === planId);
    if (!plan) return null;
    return transaction(() => {
      const existing = open(buyerId);
      if (existing) return existing;
      const order = { id: randomUUID(), plan_id: planId, toman: plan.toman, state: 'awaiting' };
      run('INSERT INTO manual_shop_orders(id,buyer_id,plan_id,toman,created_at,state) VALUES (?,?,?,?,?,?)',
        order.id, buyerId, order.plan_id, order.toman, clock(), order.state);
      return order;
    });
  }

  function attachReceipt(buyerId, { media, fileId, uniqueId }) {
    if (!['photo', 'document'].includes(media) || typeof fileId !== 'string' || !fileId || fileId.length > 512 ||
        typeof uniqueId !== 'string' || !uniqueId || uniqueId.length > 128) return 'invalid';
    return transaction(() => {
      const order = open(buyerId);
      if (!order) return 'no-order';
      if (order.state === 'review') return 'in-review';
      if (query('SELECT id FROM manual_shop_receipts WHERE telegram_unique_id=?', uniqueId)) return 'duplicate';
      run(`INSERT INTO manual_shop_receipts(id,order_id,telegram_unique_id,telegram_file_id,media,notify_after)
        VALUES (?,?,?,?,?,?)`, randomUUID(), order.id, uniqueId, fileId, media, clock());
      run("UPDATE manual_shop_orders SET state='review' WHERE id=?", order.id);
      return 'submitted';
    });
  }

  function review(actor, receiptId, decision) {
    if (actor !== reviewer || !['approve', 'reject'].includes(decision)) return 'forbidden';
    return transaction(() => {
      const receipt = query(`SELECT r.id, o.id AS order_id, o.plan_id FROM manual_shop_receipts r
        JOIN manual_shop_orders o ON o.id=r.order_id WHERE r.id=? AND r.decision IS NULL AND o.state='review'`, receiptId);
      if (!receipt) return 'closed';
      const now = clock();
      if (decision === 'approve') {
        const plan = paidPlans.find(({ id }) => id === receipt.plan_id);
        const issued = issue(plan, receipt.order_id, actor, now);
        run(`UPDATE manual_shop_orders SET state='approved',code_id=?,encrypted_code=?,delivery_after=? WHERE id=?`,
          issued.id, issued.encrypted, now, receipt.order_id);
      } else {
        run("UPDATE manual_shop_orders SET state='awaiting' WHERE id=?", receipt.order_id);
      }
      run(`UPDATE manual_shop_receipts SET decision=?,reviewer_id=?,reviewed_at=?,telegram_file_id=NULL,notify_after=? WHERE id=?`,
        decision, actor, now, decision === 'reject' ? now : null, receipt.id);
      return decision === 'approve' ? 'approved' : 'rejected';
    });
  }

  return {
    reviewer, plans: planList, selectPlan, attachReceipt, review,
    cancel: (buyerId) => run("UPDATE manual_shop_orders SET state='canceled' WHERE buyer_id=? AND state='awaiting'", buyerId).changes > 0,
    latest: (buyerId) => query(`SELECT id, plan_id, toman, state FROM manual_shop_orders WHERE buyer_id=?
      ORDER BY created_at DESC, rowid DESC LIMIT 1`, buyerId),
    receipts: () => all(`SELECT r.id, r.telegram_file_id AS fileId, r.media, r.decision, o.id AS orderId, o.buyer_id, o.plan_id, o.toman
      FROM manual_shop_receipts r JOIN manual_shop_orders o ON o.id=r.order_id
      WHERE r.notify_after <= ? ORDER BY r.notify_after LIMIT 20`, clock()),
    receiptSent: (id) => run('UPDATE manual_shop_receipts SET notify_after=NULL WHERE id=?', id),
    deferReceipt: (id) => run('UPDATE manual_shop_receipts SET notify_after=? WHERE id=? AND notify_after IS NOT NULL', clock() + 60_000, id),
    deliveries: () => all(`SELECT id, buyer_id, encrypted_code FROM manual_shop_orders
      WHERE state='approved' AND delivery_after <= ? ORDER BY delivery_after LIMIT 20`, clock()),
    deliveryCode: (row) => readCode(row.encrypted_code, row.id),
    delivered: (id) => run(`UPDATE manual_shop_orders SET state='delivered',encrypted_code=NULL,delivery_after=NULL
      WHERE id=? AND state='approved'`, id),
    deferDelivery: (id) => run("UPDATE manual_shop_orders SET delivery_after=? WHERE id=? AND state='approved'", clock() + 60_000, id),
    offset: () => query('SELECT offset FROM manual_shop_polling WHERE singleton=1')?.offset ?? 0,
    acknowledge: (id) => run(`INSERT INTO manual_shop_polling VALUES (1, ?)
      ON CONFLICT(singleton) DO UPDATE SET offset=max(offset,excluded.offset)`, id + 1),
  };
}
