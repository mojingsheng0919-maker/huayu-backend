-- 后端 B 自有表。A/C 的账号、作品、审核等表由各自迁移创建，跨模块引用不建外键。
-- 时间均存 UTC；业务统计日界线在应用层按 Asia/Shanghai 计算。

CREATE TABLE species (
    id                  VARCHAR(40)   NOT NULL,
    name                VARCHAR(100)  NOT NULL,
    slug                VARCHAR(160)  NOT NULL,
    status              VARCHAR(16)   NOT NULL,
    version             BIGINT        NOT NULL,
    draft_json          JSON          NOT NULL,
    published_snapshot  JSON          NULL,
    published_version   BIGINT        NULL,
    published_at        DATETIME(6)   NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    created_by          VARCHAR(40)   NOT NULL,
    updated_by          VARCHAR(40)   NOT NULL,
    published_by        VARCHAR(40)   NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_species_slug (slug),
    KEY idx_species_status_id (status, id),
    KEY idx_species_published_at (published_at, id),
    CONSTRAINT ck_species_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'TAKEDOWN')),
    CONSTRAINT ck_species_published CHECK (
        (status = 'PUBLISHED' AND published_snapshot IS NOT NULL AND published_version IS NOT NULL AND published_at IS NOT NULL)
        OR status <> 'PUBLISHED'
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE species_alias (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    species_id          VARCHAR(40)   NOT NULL,
    alias_name          VARCHAR(160)  NOT NULL,
    normalized_name     VARCHAR(160)  NOT NULL,
    position            INT           NOT NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_species_alias (species_id, normalized_name),
    KEY idx_species_alias_normalized (normalized_name),
    CONSTRAINT fk_species_alias_species FOREIGN KEY (species_id) REFERENCES species (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE species_image (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    species_id          VARCHAR(40)   NOT NULL,
    media_id            VARCHAR(40)   NOT NULL,
    position            INT           NOT NULL,
    alt_text            VARCHAR(255)  NOT NULL DEFAULT '',
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_species_image_position (species_id, position),
    UNIQUE KEY uk_species_image_media (species_id, media_id),
    KEY idx_species_image_media (media_id),
    CONSTRAINT fk_species_image_species FOREIGN KEY (species_id) REFERENCES species (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE tutorial (
    id                  VARCHAR(40)   NOT NULL,
    title               VARCHAR(160)  NOT NULL,
    species_id          VARCHAR(40)   NOT NULL,
    status              VARCHAR(16)   NOT NULL,
    version             BIGINT        NOT NULL,
    draft_json          JSON          NOT NULL,
    published_snapshot  JSON          NULL,
    published_version   BIGINT        NULL,
    published_at        DATETIME(6)   NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    created_by          VARCHAR(40)   NOT NULL,
    updated_by          VARCHAR(40)   NOT NULL,
    published_by        VARCHAR(40)   NULL,
    PRIMARY KEY (id),
    KEY idx_tutorial_species_status_published (species_id, status, published_at, id),
    KEY idx_tutorial_status_published (status, published_at, id),
    CONSTRAINT ck_tutorial_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'TAKEDOWN')),
    CONSTRAINT ck_tutorial_published CHECK (
        (status = 'PUBLISHED' AND published_snapshot IS NOT NULL AND published_version IS NOT NULL AND published_at IS NOT NULL)
        OR status <> 'PUBLISHED'
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE material (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    tutorial_id         VARCHAR(40)   NOT NULL,
    position            INT           NOT NULL,
    name                VARCHAR(160)  NOT NULL,
    amount              VARCHAR(120)  NOT NULL,
    note                VARCHAR(500)  NULL,
    substitute          VARCHAR(500)  NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_material_position (tutorial_id, position),
    KEY idx_material_tutorial_name (tutorial_id, name),
    CONSTRAINT fk_material_tutorial FOREIGN KEY (tutorial_id) REFERENCES tutorial (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE tutorial_step (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    tutorial_id         VARCHAR(40)   NOT NULL,
    step_id             VARCHAR(80)   NOT NULL,
    position            INT           NOT NULL,
    step_text           TEXT          NOT NULL,
    media_id            VARCHAR(40)   NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_tutorial_step_id (tutorial_id, step_id),
    UNIQUE KEY uk_tutorial_step_position (tutorial_id, position),
    CONSTRAINT fk_tutorial_step_tutorial FOREIGN KEY (tutorial_id) REFERENCES tutorial (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE media_asset (
    id                  VARCHAR(40)   NOT NULL,
    owner_id            VARCHAR(40)   NOT NULL,
    purpose             VARCHAR(16)   NOT NULL,
    declared_mime       VARCHAR(40)   NOT NULL,
    declared_bytes      BIGINT        NOT NULL,
    declared_sha256     CHAR(64)      NOT NULL,
    quarantine_key      VARCHAR(255)  NOT NULL,
    immutable_key       VARCHAR(255)  NULL,
    provider_version_id VARCHAR(255)  NULL,
    preview_key         VARCHAR(255)  NULL,
    staged_public_key   VARCHAR(255)  NULL,
    public_key          VARCHAR(255)  NULL,
    actual_mime         VARCHAR(40)   NULL,
    actual_bytes        BIGINT        NULL,
    actual_sha256       CHAR(64)      NULL,
    width               INT           NULL,
    height              INT           NULL,
    state               VARCHAR(24)   NOT NULL,
    reject_reason       VARCHAR(500)  NULL,
    upload_expires_at   DATETIME(6)   NOT NULL,
    confirmed_at        DATETIME(6)   NULL,
    processed_at        DATETIME(6)   NULL,
    released_at         DATETIME(6)   NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_media_quarantine_key (quarantine_key),
    UNIQUE KEY uk_media_immutable_key (immutable_key),
    UNIQUE KEY uk_media_public_key (public_key),
    KEY idx_media_owner_state (owner_id, state),
    KEY idx_media_state_updated (state, updated_at),
    CONSTRAINT ck_media_purpose CHECK (purpose IN ('WORK', 'SPECIES', 'TEMPLATE')),
    CONSTRAINT ck_media_state CHECK (state IN ('UPLOAD_PENDING', 'PROCESSING', 'READY', 'REJECTED', 'CLEANUP')),
    CONSTRAINT ck_media_declared_bytes CHECK (declared_bytes BETWEEN 1 AND 10485760)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE asset_binding (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    asset_id            VARCHAR(40)   NOT NULL,
    target_type         VARCHAR(16)   NOT NULL,
    target_id           VARCHAR(40)   NOT NULL,
    target_version      BIGINT        NOT NULL,
    bound_by            VARCHAR(40)   NOT NULL,
    active_public       TINYINT(1)    NOT NULL DEFAULT 0,
    released_at         DATETIME(6)   NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_binding_asset_target (asset_id, target_type, target_id, target_version),
    KEY idx_binding_target_version (target_type, target_id, target_version),
    KEY idx_binding_asset_public (asset_id, active_public),
    CONSTRAINT fk_binding_asset FOREIGN KEY (asset_id) REFERENCES media_asset (id),
    CONSTRAINT ck_binding_target CHECK (target_type IN ('WORK', 'SPECIES', 'TEMPLATE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE media_job (
    id                  VARCHAR(40)   NOT NULL,
    job_type            VARCHAR(24)   NOT NULL,
    dedup_key           VARCHAR(255)  NOT NULL,
    media_id            VARCHAR(40)   NULL,
    target_type         VARCHAR(16)   NULL,
    target_id           VARCHAR(40)   NULL,
    target_version      BIGINT        NULL,
    payload_json        JSON          NULL,
    state               VARCHAR(16)   NOT NULL,
    attempts            INT           NOT NULL DEFAULT 0,
    next_attempt_at     DATETIME(6)   NOT NULL,
    lease_until         DATETIME(6)   NULL,
    last_error          VARCHAR(500)  NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_media_job_dedup (dedup_key),
    KEY idx_media_job_claim (state, next_attempt_at, lease_until),
    CONSTRAINT ck_media_job_type CHECK (job_type IN ('PROCESS', 'RELEASE', 'CLEANUP')),
    CONSTRAINT ck_media_job_state CHECK (state IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'DEAD'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE consumer_receipt (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    consumer            VARCHAR(80)   NOT NULL,
    event_id            VARCHAR(100)  NOT NULL,
    event_type          VARCHAR(40)   NOT NULL,
    target_type         VARCHAR(24)   NOT NULL,
    target_id           VARCHAR(40)   NOT NULL,
    target_version      BIGINT        NOT NULL,
    occurred_at         DATETIME(6)   NOT NULL,
    trace_id            VARCHAR(64)   NOT NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    UNIQUE KEY uk_consumer_event (consumer, event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE content_idempotency (
    actor_id            VARCHAR(40)   NOT NULL,
    operation           VARCHAR(32)   NOT NULL,
    idem_key            VARCHAR(128)  NOT NULL,
    request_hash        CHAR(64)      NOT NULL,
    state               VARCHAR(16)   NOT NULL,
    resource_id         VARCHAR(40)   NOT NULL,
    resource_version    BIGINT        NOT NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    expires_at          DATETIME(6)   NOT NULL,
    PRIMARY KEY (actor_id, operation, idem_key),
    KEY idx_content_idem_expiry (expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE visit_daily (
    visit_date          DATE          NOT NULL,
    uv                  INT           NOT NULL,
    source              VARCHAR(80)   NOT NULL,
    created_at          DATETIME(6)   NOT NULL,
    updated_at          DATETIME(6)   NOT NULL,
    version             BIGINT        NOT NULL DEFAULT 1,
    PRIMARY KEY (visit_date),
    CONSTRAINT ck_visit_daily_uv CHECK (uv >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE content_audit_log (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    actor_id            VARCHAR(40)   NOT NULL,
    action              VARCHAR(40)   NOT NULL,
    target_type         VARCHAR(16)   NOT NULL,
    target_id           VARCHAR(40)   NOT NULL,
    target_version      BIGINT        NULL,
    reason              VARCHAR(500)  NULL,
    before_json         JSON          NULL,
    after_json          JSON          NULL,
    trace_id            VARCHAR(64)   NOT NULL,
    created_at          DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    KEY idx_content_audit_target (target_type, target_id, created_at),
    KEY idx_content_audit_actor (actor_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
