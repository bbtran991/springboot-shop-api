
CREATE TABLE idempotency_records (

    customer_id INTEGER NOT NULL,

    idempotency_key VARCHAR(128) NOT NULL,

    request_hash VARCHAR(64) NOT NULL,

    response_body TEXT,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    completed_at TIMESTAMPTZ,

    CONSTRAINT pk_idempotency_records
        PRIMARY KEY (customer_id, idempotency_key),

    CONSTRAINT chk_idempotency_customer
        CHECK (customer_id > 0),

    CONSTRAINT chk_idempotency_key
        CHECK (LENGTH(idempotency_key) > 0),

    CONSTRAINT chk_idempotency_hash
        CHECK (LENGTH(request_hash) = 64),

    CONSTRAINT chk_idempotency_completion
        CHECK (
            (response_body IS NULL
                AND completed_at IS NULL)
            OR
            (response_body IS NOT NULL
                AND completed_at IS NOT NULL)
        )
);
