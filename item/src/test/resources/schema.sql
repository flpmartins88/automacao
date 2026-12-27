CREATE TABLE IF NOT EXISTS item (
    id    BIGINT       AUTO_INCREMENT PRIMARY KEY,
    code  VARCHAR(50)  NOT NULL,
    name  VARCHAR(200) NOT NULL,
    price BIGINT       NOT NULL
);

CREATE TABLE IF NOT EXISTS outbox_event (
    id              BIGINT        AUTO_INCREMENT PRIMARY KEY,
    aggregate_id    BIGINT        NOT NULL,
    event_type      VARCHAR(20)   NOT NULL,
    topic           VARCHAR(100)  NOT NULL,
    payload         TEXT          NOT NULL,
    status          VARCHAR(20)   NOT NULL,
    attempts        INT           NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    locked_until    TIMESTAMP     NULL,
    last_error      VARCHAR(500)  NULL,
    created_at      TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at         TIMESTAMP     NULL
);

CREATE INDEX IF NOT EXISTS idx_outbox_poll ON outbox_event (status, next_attempt_at, id);
CREATE INDEX IF NOT EXISTS idx_outbox_aggregate ON outbox_event (aggregate_id, status, id);
CREATE INDEX IF NOT EXISTS idx_outbox_cleanup ON outbox_event (status, sent_at);
