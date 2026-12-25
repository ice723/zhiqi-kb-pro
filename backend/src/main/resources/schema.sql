CREATE TABLE IF NOT EXISTS tenant (
    id VARCHAR(64) PRIMARY KEY,
    name VARCHAR(128) NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_user (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(128) NOT NULL,
    display_name VARCHAR(64) NOT NULL,
    role_code VARCHAR(32) NOT NULL,
    UNIQUE KEY uk_tenant_username (tenant_id, username)
);
CREATE TABLE IF NOT EXISTS kb_info (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    description VARCHAR(512),
    created_by VARCHAR(64) NOT NULL,
    deleted TINYINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS kb_acl (
    kb_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    perm VARCHAR(16) NOT NULL,
    PRIMARY KEY (kb_id, user_id)
);

CREATE TABLE IF NOT EXISTS kb_document (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    kb_id VARCHAR(64) NOT NULL,
    filename VARCHAR(255) NOT NULL,
    content_md5 VARCHAR(64) NOT NULL,
    object_key VARCHAR(512) NOT NULL,
    status VARCHAR(32) NOT NULL,
    error_message VARCHAR(1024),
    chunk_count INT NOT NULL DEFAULT 0,
    deleted TINYINT NOT NULL DEFAULT 0,
    created_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_kb_md5 (kb_id, content_md5, deleted)
);

CREATE TABLE IF NOT EXISTS ingest_task (
    id VARCHAR(64) PRIMARY KEY,
    doc_id VARCHAR(64) NOT NULL,
    tenant_id VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    last_error VARCHAR(1024),
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS chat_session (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64) NOT NULL,
    kb_id VARCHAR(64) NOT NULL,
    title VARCHAR(128),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS chat_message (
    id VARCHAR(64) PRIMARY KEY,
    session_id VARCHAR(64) NOT NULL,
    role VARCHAR(16) NOT NULL,
    content TEXT NOT NULL,
    citations_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS delete_compensation (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    doc_id VARCHAR(64) NOT NULL,
    object_key VARCHAR(512) NOT NULL,
    vector_done TINYINT NOT NULL DEFAULT 0,
    object_done TINYINT NOT NULL DEFAULT 0,
    attempts INT NOT NULL DEFAULT 0,
    last_error VARCHAR(1024),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS admission_profile (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    platform_name VARCHAR(128) NOT NULL,
    overview TEXT,
    highlights TEXT,
    contact_hint VARCHAR(512),
    source_note VARCHAR(512),
    source_url VARCHAR(512)
);

CREATE TABLE IF NOT EXISTS admission_major (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    name VARCHAR(128) NOT NULL,
    college VARCHAR(128),
    duration VARCHAR(32),
    category VARCHAR(64),
    intro TEXT,
    subject_requirement VARCHAR(255),
    tuition INT,
    hot TINYINT NOT NULL DEFAULT 0,
    source_note VARCHAR(512),
    source_url VARCHAR(512),
    deleted TINYINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS admission_plan (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    year INT NOT NULL,
    province VARCHAR(32) NOT NULL,
    subject_type VARCHAR(32) NOT NULL,
    batch_name VARCHAR(64),
    major_name VARCHAR(128) NOT NULL,
    plan_count INT,
    duration VARCHAR(32),
    tuition INT,
    subject_requirement VARCHAR(255),
    source_note VARCHAR(512),
    source_url VARCHAR(512),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS admission_score (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    year INT NOT NULL,
    province VARCHAR(32) NOT NULL,
    subject_type VARCHAR(32) NOT NULL,
    batch_name VARCHAR(64),
    major_name VARCHAR(128) NOT NULL,
    control_line DECIMAL(8,2),
    max_score DECIMAL(8,2),
    min_score DECIMAL(8,2),
    min_rank INT,
    avg_score DECIMAL(8,2),
    source_note VARCHAR(512),
    source_url VARCHAR(512),
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS admission_notice (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    category VARCHAR(64),
    summary VARCHAR(512),
    content TEXT,
    published_at DATE,
    source_note VARCHAR(512),
    source_url VARCHAR(512),
    deleted TINYINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS admission_faq (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    category VARCHAR(64),
    question VARCHAR(512) NOT NULL,
    answer TEXT NOT NULL,
    sort_no INT NOT NULL DEFAULT 0,
    deleted TINYINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS admission_message (
    id VARCHAR(64) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL,
    user_id VARCHAR(64),
    guest_id VARCHAR(64),
    contact_name VARCHAR(64),
    contact_phone VARCHAR(32),
    title VARCHAR(255) NOT NULL,
    content TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    reply_content TEXT,
    replied_by VARCHAR(64),
    replied_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
