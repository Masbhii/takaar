-- Takar schema (PostgreSQL 14+; tested on 16). Flyway migration V1 runs this file verbatim.
-- Principle: current stock lives on items.quantity (fast reads, row-level lock for writes);
-- the truth and the audit trail live in stock_movements (append-only, enforced by trigger).
-- Invariant (tested): items.quantity = SUM(stock_movements.delta) for every item, and never < 0.

CREATE TABLE users (
    id            bigserial PRIMARY KEY,
    username      text        NOT NULL UNIQUE CHECK (username ~ '^[a-z0-9._-]{3,32}$'),
    password_hash text        NOT NULL,
    role          text        NOT NULL CHECK (role IN ('ADMIN', 'STAFF', 'VIEWER')),
    enabled       boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE items (
    id            bigserial PRIMARY KEY,
    sku           text        NOT NULL UNIQUE CHECK (sku ~ '^[A-Z0-9][A-Z0-9._-]{1,31}$'),
    name          text        NOT NULL CHECK (char_length(name) BETWEEN 1 AND 200),
    unit          text        NOT NULL DEFAULT 'pcs' CHECK (char_length(unit) BETWEEN 1 AND 16),
    quantity      integer     NOT NULL DEFAULT 0 CHECK (quantity >= 0),
    reorder_level integer     NOT NULL DEFAULT 0 CHECK (reorder_level >= 0),
    active        boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX items_low_stock_idx ON items (quantity, reorder_level) WHERE active;
CREATE INDEX items_name_idx ON items (lower(name) text_pattern_ops);

CREATE TABLE stock_movements (
    id              bigserial PRIMARY KEY,
    item_id         bigint      NOT NULL REFERENCES items (id),
    type            text        NOT NULL CHECK (type IN ('IN', 'OUT', 'ADJUSTMENT', 'OPNAME_ADJUSTMENT')),
    delta           integer     NOT NULL CHECK (delta <> 0),
    balance_after   integer     NOT NULL CHECK (balance_after >= 0),
    reason          text        NOT NULL DEFAULT '' CHECK (char_length(reason) <= 500),
    reference       text        NOT NULL DEFAULT '' CHECK (char_length(reference) <= 100),
    actor           text        NOT NULL,
    idempotency_key text        UNIQUE CHECK (idempotency_key IS NULL OR char_length(idempotency_key) BETWEEN 8 AND 100),
    request_hash    char(64),
    created_at      timestamptz NOT NULL DEFAULT now(),
    CHECK ((type = 'IN' AND delta > 0) OR (type = 'OUT' AND delta < 0) OR type IN ('ADJUSTMENT', 'OPNAME_ADJUSTMENT'))
);
CREATE INDEX movements_item_idx ON stock_movements (item_id, id DESC);
CREATE INDEX movements_created_idx ON stock_movements (created_at DESC, id DESC);

CREATE FUNCTION forbid_ledger_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'stock_movements is append-only (% not allowed)', TG_OP USING ERRCODE = 'restrict_violation';
END $$;
CREATE TRIGGER stock_movements_no_update BEFORE UPDATE OR DELETE ON stock_movements
    FOR EACH ROW EXECUTE FUNCTION forbid_ledger_change();
CREATE TRIGGER stock_movements_no_truncate BEFORE TRUNCATE ON stock_movements
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_ledger_change();

-- Master-data audit trail (who changed an item's name/unit/reorder level/active flag, and what changed).
CREATE TABLE item_audit (
    id         bigserial PRIMARY KEY,
    item_id    bigint      NOT NULL REFERENCES items (id),
    action     text        NOT NULL CHECK (action IN ('CREATE', 'UPDATE', 'DEACTIVATE', 'REACTIVATE')),
    actor      text        NOT NULL,
    changes    jsonb       NOT NULL DEFAULT '{}',
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX item_audit_item_idx ON item_audit (item_id, id DESC);

-- Low-stock alerts: one OPEN alert per item at a time (opened when stock crosses down through the reorder level).
CREATE TABLE low_stock_events (
    id              bigserial PRIMARY KEY,
    item_id         bigint      NOT NULL REFERENCES items (id),
    movement_id     bigint      NOT NULL REFERENCES stock_movements (id),
    quantity        integer     NOT NULL,
    reorder_level   integer     NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now(),
    acknowledged_at timestamptz,
    acknowledged_by text
);
CREATE UNIQUE INDEX low_stock_one_open_idx ON low_stock_events (item_id) WHERE acknowledged_at IS NULL;

CREATE TABLE opname_sessions (
    id           bigserial PRIMARY KEY,
    name         text        NOT NULL CHECK (char_length(name) BETWEEN 1 AND 120),
    status       text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'COMPLETED', 'CANCELLED')),
    created_by   text        NOT NULL,
    created_at   timestamptz NOT NULL DEFAULT now(),
    completed_by text,
    completed_at timestamptz
);
-- At most one OPEN session at a time keeps the count process simple and unambiguous.
CREATE UNIQUE INDEX opname_one_open_idx ON opname_sessions ((true)) WHERE status = 'OPEN';

CREATE TABLE opname_lines (
    session_id        bigint      NOT NULL REFERENCES opname_sessions (id),
    item_id           bigint      NOT NULL REFERENCES items (id),
    system_qty        integer     NOT NULL CHECK (system_qty >= 0),   -- balance observed when the count was entered
    counted_qty       integer     NOT NULL CHECK (counted_qty >= 0),
    counted_by        text        NOT NULL,
    counted_at        timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (session_id, item_id)
);
