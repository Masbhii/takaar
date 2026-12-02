-- Master data for dynamic SKU prefixes (auto-generated numeric suffix) and reusable units.

CREATE TABLE sku_prefixes (
    id          bigserial PRIMARY KEY,
    code        text        NOT NULL UNIQUE CHECK (code ~ '^[A-Z]{2,10}$'),
    name        text        NOT NULL CHECK (char_length(name) BETWEEN 1 AND 100),
    next_number integer     NOT NULL DEFAULT 1 CHECK (next_number >= 1),
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE units (
    id          bigserial PRIMARY KEY,
    code        text        NOT NULL CHECK (char_length(code) BETWEEN 1 AND 16 AND code = btrim(code)),
    name        text        NOT NULL CHECK (char_length(name) BETWEEN 1 AND 64),
    active      boolean     NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX units_code_lower_idx ON units (lower(code));

-- Default reusable units matching the initial catalog.
INSERT INTO units (code, name) VALUES
    ('pcs', 'Pieces'),
    ('box', 'Box'),
    ('pack', 'Pack'),
    ('roll', 'Roll'),
    ('pair', 'Pair');
