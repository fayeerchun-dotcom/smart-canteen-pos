PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;

CREATE TABLE IF NOT EXISTS STALL (
  stall_id      INTEGER PRIMARY KEY AUTOINCREMENT,
  stall_name    TEXT    NOT NULL UNIQUE,
  receipt_style TEXT    NOT NULL DEFAULT 'STANDARD'
                CHECK (receipt_style IN ('STANDARD','NOODLE','STIRFRY')),
  header_text   TEXT    NOT NULL,
  is_active     INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0,1))
);

CREATE TABLE IF NOT EXISTS PRODUCT (
  product_id   TEXT PRIMARY KEY CHECK (product_id GLOB 'P[0-9][0-9][0-9][0-9]'),
  stall_id     INTEGER NOT NULL REFERENCES STALL(stall_id),
  product_name TEXT    NOT NULL CHECK (length(product_name) BETWEEN 1 AND 30),
  pricing_mode TEXT    NOT NULL CHECK (pricing_mode IN ('PORTION','WEIGHT')),
  unit_price   NUMERIC NOT NULL CHECK (unit_price > 0 AND unit_price <= 999.99),
  min_quantity NUMERIC NOT NULL DEFAULT 0.5,
  status       TEXT    NOT NULL DEFAULT 'ON_SALE'
               CHECK (status IN ('ON_SALE','OFF_SALE')),
  updated_at   TEXT    NOT NULL,
  UNIQUE (stall_id, product_name)
);
CREATE INDEX IF NOT EXISTS idx_product_stall ON PRODUCT(stall_id, status);

CREATE TABLE IF NOT EXISTS PRICE_RULE (
  rule_id        INTEGER PRIMARY KEY AUTOINCREMENT,
  stall_id       INTEGER NOT NULL REFERENCES STALL(stall_id),
  product_id     TEXT REFERENCES PRODUCT(product_id),
  rule_type      TEXT NOT NULL CHECK (rule_type IN ('DISCOUNT','TEMP_PRICE')),
  rule_value     NUMERIC NOT NULL CHECK (rule_value > 0),
  start_time     TEXT NOT NULL,
  end_time       TEXT NOT NULL,
  effective_date TEXT NOT NULL,
  expire_date    TEXT NOT NULL,
  enabled        INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  CHECK (end_time > start_time),
  CHECK (expire_date >= effective_date),
  CHECK (rule_type <> 'TEMP_PRICE' OR product_id IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_rule_stall ON PRICE_RULE(stall_id, enabled);

CREATE TABLE IF NOT EXISTS SYS_USER (
  user_id       INTEGER PRIMARY KEY AUTOINCREMENT,
  username      TEXT NOT NULL UNIQUE CHECK (length(username) BETWEEN 4 AND 20),
  password_hash TEXT NOT NULL,
  salt          TEXT NOT NULL,
  role          TEXT NOT NULL CHECK (role IN ('CASHIER','ADMIN','SYSADMIN')),
  stall_id      INTEGER REFERENCES STALL(stall_id),
  is_active     INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0,1))
);

CREATE TABLE IF NOT EXISTS STUDENT_ACCOUNT (
  student_id      TEXT PRIMARY KEY
                  CHECK (length(student_id) = 13 AND student_id GLOB '[0-9]*'),
  student_name    TEXT NOT NULL,
  payment_open_id TEXT UNIQUE,
  bind_status     TEXT NOT NULL CHECK (bind_status IN ('BOUND','UNBOUND','FROZEN')),
  bind_time       TEXT,
  cached_at       TEXT NOT NULL,
  CHECK (bind_status <> 'BOUND' OR payment_open_id IS NOT NULL)
);

CREATE TABLE IF NOT EXISTS SALE (
  sale_id      TEXT PRIMARY KEY,
  stall_id     INTEGER NOT NULL REFERENCES STALL(stall_id),
  cashier_id   INTEGER NOT NULL REFERENCES SYS_USER(user_id),
  sale_time    TEXT NOT NULL,
  total_amount NUMERIC NOT NULL CHECK (total_amount >= 0 AND total_amount <= 9999.99),
  item_count   INTEGER NOT NULL CHECK (item_count >= 0),
  status       TEXT NOT NULL CHECK (status IN ('IN_PROGRESS','PENDING_PAYMENT','PAYING',
                                               'PAID','PAID_OFFLINE','SYNCED','CANCELLED')),
  cancel_reason TEXT
);
CREATE INDEX IF NOT EXISTS idx_sale_time   ON SALE(sale_time);
CREATE INDEX IF NOT EXISTS idx_sale_status ON SALE(status);

CREATE TABLE IF NOT EXISTS SALE_LINE_ITEM (
  line_id                INTEGER PRIMARY KEY AUTOINCREMENT,
  sale_id                TEXT NOT NULL REFERENCES SALE(sale_id) ON DELETE CASCADE,
  line_no                INTEGER NOT NULL,
  product_id             TEXT NOT NULL REFERENCES PRODUCT(product_id),
  product_name_snapshot  TEXT NOT NULL,
  pricing_mode_snapshot  TEXT NOT NULL CHECK (pricing_mode_snapshot IN ('PORTION','WEIGHT')),
  unit_price_snapshot    NUMERIC NOT NULL CHECK (unit_price_snapshot > 0),
  quantity               NUMERIC NOT NULL CHECK (quantity > 0),
  applied_rule_id        INTEGER REFERENCES PRICE_RULE(rule_id),
  effective_unit_price   NUMERIC NOT NULL CHECK (effective_unit_price > 0),
  subtotal               NUMERIC NOT NULL CHECK (subtotal >= 0),
  manual_weight          INTEGER NOT NULL DEFAULT 0 CHECK (manual_weight IN (0,1)),
  UNIQUE (sale_id, line_no)
);

CREATE TABLE IF NOT EXISTS PAYMENT (
  payment_id       TEXT PRIMARY KEY,
  sale_id          TEXT NOT NULL REFERENCES SALE(sale_id),
  student_id       TEXT NOT NULL REFERENCES STUDENT_ACCOUNT(student_id),
  channel          TEXT NOT NULL CHECK (channel IN ('WECHAT','ALIPAY')),
  amount           NUMERIC NOT NULL CHECK (amount > 0),
  status           TEXT NOT NULL CHECK (status IN ('INIT','REQUESTING','SUCCESS','FAILED',
                                                   'OFFLINE_ACCEPTED','SYNCING','UPLOADED',
                                                   'SYNC_FAILED')),
  third_party_txn_no TEXT UNIQUE,
  request_time     TEXT NOT NULL,
  finish_time      TEXT,
  error_code       TEXT,
  error_msg        TEXT,
  CHECK (status <> 'SUCCESS' OR third_party_txn_no IS NOT NULL)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_payment_active ON PAYMENT(sale_id)
  WHERE status IN ('SUCCESS','OFFLINE_ACCEPTED','SYNCING','UPLOADED','SYNC_FAILED');
CREATE INDEX IF NOT EXISTS idx_payment_sale ON PAYMENT(sale_id);

CREATE TABLE IF NOT EXISTS OFFLINE_TRANSACTION (
  cache_id     INTEGER PRIMARY KEY AUTOINCREMENT,
  sale_id      TEXT NOT NULL UNIQUE REFERENCES SALE(sale_id),
  payment_id   TEXT NOT NULL REFERENCES PAYMENT(payment_id),
  payload_json TEXT NOT NULL CHECK (length(payload_json) <= 65536),
  sync_status  TEXT NOT NULL DEFAULT 'PENDING'
               CHECK (sync_status IN ('PENDING','SYNCING','SYNCED','FAILED')),
  retry_count  INTEGER NOT NULL DEFAULT 0 CHECK (retry_count BETWEEN 0 AND 10),
  next_retry_at TEXT,
  created_at   TEXT NOT NULL,
  synced_at    TEXT,
  last_error   TEXT
);
CREATE INDEX IF NOT EXISTS idx_offline_status ON OFFLINE_TRANSACTION(sync_status, next_retry_at);

CREATE TABLE IF NOT EXISTS RECEIPT (
  receipt_id   INTEGER PRIMARY KEY AUTOINCREMENT,
  sale_id      TEXT NOT NULL REFERENCES SALE(sale_id),
  template_type TEXT NOT NULL CHECK (template_type IN ('STANDARD','NOODLE','STIRFRY')),
  content      TEXT NOT NULL,
  print_status TEXT NOT NULL CHECK (print_status IN ('SUCCESS','FAILED')),
  print_count  INTEGER NOT NULL DEFAULT 1 CHECK (print_count >= 1),
  printed_at   TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_receipt_sale ON RECEIPT(sale_id);
