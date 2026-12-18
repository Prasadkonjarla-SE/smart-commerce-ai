-- =============================================================================
-- V1__init_commerce_schema.sql
-- SmartCommerce AI: core relational schema + pgvector tables.
--
-- Ownership (target microservice boundaries, see CLAUDE.md):
--   user-service    : roles, users, user_roles
--   product-service : products
--   order-service   : orders, order_items, payments, shipments, incidents, approval_audit
--   ai-service      : product_embeddings, policy_chunks, processed_kafka_events
--                     (ai-service never mutates orders/payments/shipments/incidents)
--
-- Embedding dimension is 768 (matches Gemini text-embedding-004). The mock
-- EmbeddingProvider (AI_PROVIDER=mock, the default) must emit 768-dim vectors too.
-- Embedding columns are nullable: the ai-service backfills them at runtime.
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Shared trigger function: keep updated_at current on UPDATE.
CREATE OR REPLACE FUNCTION set_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- -----------------------------------------------------------------------------
-- user-service
-- -----------------------------------------------------------------------------
CREATE TABLE roles (
    id          SMALLINT     PRIMARY KEY,
    name        VARCHAR(32)  NOT NULL UNIQUE,
    description VARCHAR(255),
    CONSTRAINT chk_roles_name CHECK (name IN ('CUSTOMER', 'SUPPORT_AGENT', 'ADMIN'))
);

CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    email         VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,           -- BCrypt; never store or log plaintext
    full_name     VARCHAR(150) NOT NULL,
    phone         VARCHAR(20),
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    last_login_at TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version       BIGINT       NOT NULL DEFAULT 0
);
-- Case-insensitive uniqueness for login.
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));
CREATE TRIGGER trg_users_updated_at BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE user_roles (
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id     SMALLINT    NOT NULL REFERENCES roles (id),
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, role_id)
);
CREATE INDEX ix_user_roles_role ON user_roles (role_id);

-- -----------------------------------------------------------------------------
-- product-service
-- Column names stay compatible with the existing JPA entity
-- (com.smartcommerce.backend.entity.Product).
-- -----------------------------------------------------------------------------
CREATE TABLE products (
    id             UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    sku            VARCHAR(64)   UNIQUE,
    name           VARCHAR(255)  NOT NULL,
    description    TEXT          NOT NULL,
    category       VARCHAR(100)  NOT NULL,
    brand          VARCHAR(100),
    price          NUMERIC(12,2) NOT NULL,
    currency       CHAR(3)       NOT NULL DEFAULT 'INR',
    stock_quantity INTEGER       NOT NULL DEFAULT 0,
    image_url      VARCHAR(512),
    active         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_products_price_nonneg CHECK (price >= 0),
    CONSTRAINT chk_products_stock_nonneg CHECK (stock_quantity >= 0)
);
-- Indexes for the SQL side of hybrid search (category/price filters + keyword).
CREATE INDEX ix_products_category_price ON products (category, price) WHERE active;
CREATE INDEX ix_products_name_lower     ON products (lower(name));
CREATE INDEX ix_products_fts ON products
    USING GIN (to_tsvector('english', name || ' ' || description));
CREATE TRIGGER trg_products_updated_at BEFORE UPDATE ON products
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- -----------------------------------------------------------------------------
-- order-service
-- -----------------------------------------------------------------------------
CREATE TABLE orders (
    id               UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_number     VARCHAR(32)   NOT NULL UNIQUE,
    user_id          UUID          NOT NULL REFERENCES users (id),
    status           VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    total_amount     NUMERIC(12,2) NOT NULL,
    currency         CHAR(3)       NOT NULL DEFAULT 'INR',
    shipping_address TEXT          NOT NULL,
    placed_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version          BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT chk_orders_status CHECK (status IN
        ('PENDING', 'PAID', 'SHIPPED', 'DELIVERED', 'CANCELLED', 'REFUNDED', 'PARTIALLY_REFUNDED')),
    CONSTRAINT chk_orders_total_nonneg CHECK (total_amount >= 0)
);
CREATE INDEX ix_orders_user_placed ON orders (user_id, placed_at DESC);
CREATE INDEX ix_orders_status      ON orders (status);
CREATE TRIGGER trg_orders_updated_at BEFORE UPDATE ON orders
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE order_items (
    id           UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id     UUID          NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    product_id   UUID          NOT NULL REFERENCES products (id),
    product_name VARCHAR(255)  NOT NULL,          -- snapshot at purchase time
    unit_price   NUMERIC(12,2) NOT NULL,          -- snapshot at purchase time
    quantity     INTEGER       NOT NULL,
    line_total   NUMERIC(12,2) GENERATED ALWAYS AS (unit_price * quantity) STORED,
    CONSTRAINT chk_order_items_qty   CHECK (quantity > 0),
    CONSTRAINT chk_order_items_price CHECK (unit_price >= 0)
);
CREATE INDEX ix_order_items_order   ON order_items (order_id);
CREATE INDEX ix_order_items_product ON order_items (product_id);

CREATE TABLE payments (
    id                 UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id           UUID          NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    amount             NUMERIC(12,2) NOT NULL,
    refunded_amount    NUMERIC(12,2) NOT NULL DEFAULT 0,
    currency           CHAR(3)       NOT NULL DEFAULT 'INR',
    method             VARCHAR(20)   NOT NULL,
    status             VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    provider_reference VARCHAR(100),               -- gateway txn ref; no card data stored
    paid_at            TIMESTAMPTZ,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_payments_method CHECK (method IN ('CARD', 'UPI', 'NETBANKING', 'WALLET', 'COD')),
    CONSTRAINT chk_payments_status CHECK (status IN
        ('PENDING', 'CAPTURED', 'FAILED', 'REFUNDED', 'PARTIALLY_REFUNDED')),
    CONSTRAINT chk_payments_amounts CHECK (amount >= 0 AND refunded_amount >= 0 AND refunded_amount <= amount)
);
CREATE INDEX ix_payments_order ON payments (order_id);
CREATE TRIGGER trg_payments_updated_at BEFORE UPDATE ON payments
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE shipments (
    id                 UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id           UUID        NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    carrier            VARCHAR(50) NOT NULL,
    tracking_number    VARCHAR(64),
    status             VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    shipped_at         TIMESTAMPTZ,
    estimated_delivery DATE,
    delivered_at       TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_shipments_status CHECK (status IN
        ('PENDING', 'IN_TRANSIT', 'DELAYED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'LOST', 'RETURNED'))
);
CREATE INDEX ix_shipments_order ON shipments (order_id);
CREATE UNIQUE INDEX ux_shipments_tracking ON shipments (carrier, tracking_number)
    WHERE tracking_number IS NOT NULL;
CREATE TRIGGER trg_shipments_updated_at BEFORE UPDATE ON shipments
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Incidents are written only by order-service. Triage output from ai-service is
-- returned over REST and persisted here by order-service (ai-service never writes).
CREATE TABLE incidents (
    id                      UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id                UUID          NOT NULL REFERENCES orders (id),
    reported_by             UUID          NOT NULL REFERENCES users (id),
    category                VARCHAR(30)   NOT NULL,
    description             TEXT          NOT NULL,
    status                  VARCHAR(20)   NOT NULL DEFAULT 'OPEN',
    severity                VARCHAR(10),                       -- set by triage
    proposed_action         VARCHAR(20),                       -- set by triage
    requires_human_approval BOOLEAN       NOT NULL DEFAULT FALSE,
    triage_summary          TEXT,
    draft_resolution        TEXT,
    triage_confidence       NUMERIC(4,3),
    triage_provider         VARCHAR(20),                       -- mock | gemini | fallback
    triaged_at              TIMESTAMPTZ,
    resolved_at             TIMESTAMPTZ,
    correlation_id          VARCHAR(64),                       -- X-Request-Id at creation
    created_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version                 BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT chk_incidents_category CHECK (category IN
        ('DAMAGED_ITEM', 'MISSING_ITEM', 'WRONG_ITEM', 'LATE_DELIVERY', 'PAYMENT_ISSUE', 'OTHER')),
    CONSTRAINT chk_incidents_status CHECK (status IN
        ('OPEN', 'TRIAGED', 'PENDING_APPROVAL', 'APPROVED', 'REJECTED', 'RESOLVED')),
    CONSTRAINT chk_incidents_severity CHECK (severity IS NULL OR severity IN
        ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT chk_incidents_action CHECK (proposed_action IS NULL OR proposed_action IN
        ('REFUND', 'REPLACEMENT', 'CANCELLATION', 'INFORMATION_ONLY', 'ESCALATE')),
    CONSTRAINT chk_incidents_confidence CHECK (triage_confidence IS NULL OR triage_confidence BETWEEN 0 AND 1),
    -- Guardrail: refunds, replacements and cancellations ALWAYS require human approval.
    CONSTRAINT chk_incidents_hitl CHECK (
        proposed_action IS NULL
        OR proposed_action NOT IN ('REFUND', 'REPLACEMENT', 'CANCELLATION')
        OR requires_human_approval = TRUE)
);
CREATE INDEX ix_incidents_status_created ON incidents (status, created_at DESC);
CREATE INDEX ix_incidents_order          ON incidents (order_id);
CREATE INDEX ix_incidents_reported_by    ON incidents (reported_by);
CREATE TRIGGER trg_incidents_updated_at BEFORE UPDATE ON incidents
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Append-only record of every human approval/rejection decision.
CREATE TABLE approval_audit (
    id             UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    incident_id    UUID        NOT NULL REFERENCES incidents (id),
    order_id       UUID        NOT NULL REFERENCES orders (id),
    action         VARCHAR(20) NOT NULL,
    decision       VARCHAR(10) NOT NULL,
    actor_user_id  UUID        NOT NULL REFERENCES users (id),
    actor_role     VARCHAR(32) NOT NULL,
    reason         TEXT,
    correlation_id VARCHAR(64),
    decided_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_approval_action   CHECK (action IN ('REFUND', 'REPLACEMENT', 'CANCELLATION')),
    CONSTRAINT chk_approval_decision CHECK (decision IN ('APPROVED', 'REJECTED')),
    -- Only SUPPORT_AGENT or ADMIN may decide (defense in depth with Spring Security).
    CONSTRAINT chk_approval_actor_role CHECK (actor_role IN ('SUPPORT_AGENT', 'ADMIN'))
);
CREATE INDEX ix_approval_audit_incident ON approval_audit (incident_id, decided_at DESC);
CREATE INDEX ix_approval_audit_actor    ON approval_audit (actor_user_id);

CREATE OR REPLACE FUNCTION forbid_approval_audit_mutation()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'approval_audit is append-only (% not allowed)', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_approval_audit_append_only
    BEFORE UPDATE OR DELETE ON approval_audit
    FOR EACH ROW EXECUTE FUNCTION forbid_approval_audit_mutation();

-- -----------------------------------------------------------------------------
-- ai-service (pgvector + Kafka idempotency)
-- -----------------------------------------------------------------------------
-- Column set is a superset of what python-ai-service/app/main.py creates, so its
-- CREATE TABLE IF NOT EXISTS / upsert keep working.
CREATE TABLE product_embeddings (
    product_id      UUID          PRIMARY KEY REFERENCES products (id) ON DELETE CASCADE,
    product_name    VARCHAR(255)  NOT NULL,
    category        VARCHAR(100)  NOT NULL,
    price           NUMERIC(12,2) NOT NULL,
    embedding       vector(768),
    embedding_model VARCHAR(64),                  -- e.g. mock-hash-768, text-embedding-004
    content_hash    VARCHAR(64),                  -- skip re-embedding unchanged products
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_product_embeddings_hnsw ON product_embeddings
    USING hnsw (embedding vector_cosine_ops);
CREATE INDEX ix_product_embeddings_category ON product_embeddings (category);

-- Policy RAG corpus used by incident triage.
CREATE TABLE policy_chunks (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    policy_code     VARCHAR(50)  NOT NULL,         -- e.g. REFUND_POLICY
    title           VARCHAR(200) NOT NULL,
    chunk_index     INTEGER      NOT NULL,
    content         TEXT         NOT NULL,
    applies_to      VARCHAR(30)[] NOT NULL DEFAULT '{}',   -- incident categories
    metadata        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    embedding       vector(768),
    embedding_model VARCHAR(64),
    content_hash    VARCHAR(64),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ux_policy_chunks_code_idx UNIQUE (policy_code, chunk_index)
);
CREATE INDEX ix_policy_chunks_hnsw ON policy_chunks
    USING hnsw (embedding vector_cosine_ops);
CREATE INDEX ix_policy_chunks_applies_to ON policy_chunks USING GIN (applies_to);
CREATE TRIGGER trg_policy_chunks_updated_at BEFORE UPDATE ON policy_chunks
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Idempotent Kafka consumption: insert (consumer_group, event_id) ... ON CONFLICT DO NOTHING
-- inside the same transaction as the side effect; a 0-row insert means "already processed".
CREATE TABLE processed_kafka_events (
    consumer_group  VARCHAR(100) NOT NULL,
    event_id        VARCHAR(100) NOT NULL,
    topic           VARCHAR(150) NOT NULL,
    partition_id    INTEGER      NOT NULL,
    record_offset   BIGINT       NOT NULL,
    event_type      VARCHAR(100),
    status          VARCHAR(20)  NOT NULL DEFAULT 'PROCESSED',
    correlation_id  VARCHAR(64),
    processed_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer_group, event_id),
    CONSTRAINT chk_processed_status CHECK (status IN ('PROCESSED', 'SKIPPED', 'DLQ'))
);
CREATE INDEX ix_processed_kafka_events_topic_time ON processed_kafka_events (topic, processed_at DESC);
