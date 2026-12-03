CREATE TABLE manual_shop_orders (
  id TEXT PRIMARY KEY, buyer_id INTEGER NOT NULL, plan_id TEXT NOT NULL,
  toman INTEGER NOT NULL CHECK (toman > 0), created_at INTEGER NOT NULL,
  state TEXT NOT NULL CHECK (state IN ('awaiting', 'review', 'approved', 'delivered', 'canceled', 'revoked')),
  code_id TEXT UNIQUE REFERENCES redeem_codes(id), encrypted_code TEXT, delivery_after INTEGER,
  CHECK ((state IN ('approved', 'delivered', 'revoked')) = (code_id IS NOT NULL)),
  CHECK (
    (state = 'approved' AND encrypted_code IS NOT NULL AND delivery_after IS NOT NULL) OR
    (state <> 'approved' AND encrypted_code IS NULL AND delivery_after IS NULL)
  )
) STRICT;
CREATE UNIQUE INDEX manual_shop_one_open_order ON manual_shop_orders(buyer_id)
  WHERE state IN ('awaiting', 'review');
CREATE INDEX manual_shop_buyer_history ON manual_shop_orders(buyer_id, created_at DESC);
CREATE INDEX manual_shop_delivery ON manual_shop_orders(delivery_after) WHERE state = 'approved';

CREATE TABLE manual_shop_receipts (
  id TEXT PRIMARY KEY, order_id TEXT NOT NULL REFERENCES manual_shop_orders(id),
  telegram_unique_id TEXT NOT NULL UNIQUE, telegram_file_id TEXT,
  media TEXT NOT NULL CHECK (media IN ('photo', 'document')),
  notify_after INTEGER, reviewed_at INTEGER, reviewer_id INTEGER,
  decision TEXT CHECK (decision IN ('approve', 'reject')),
  CHECK (
    (decision IS NULL AND reviewed_at IS NULL AND reviewer_id IS NULL AND telegram_file_id IS NOT NULL) OR
    (decision IS NOT NULL AND reviewed_at IS NOT NULL AND reviewer_id IS NOT NULL AND telegram_file_id IS NULL)
  )
) STRICT;
CREATE UNIQUE INDEX manual_shop_one_pending_receipt ON manual_shop_receipts(order_id) WHERE decision IS NULL;
CREATE INDEX manual_shop_receipt_notifications ON manual_shop_receipts(notify_after) WHERE notify_after IS NOT NULL;

CREATE TABLE manual_shop_polling (
  singleton INTEGER PRIMARY KEY CHECK (singleton = 1),
  offset INTEGER NOT NULL CHECK (offset >= 0)
) STRICT;
