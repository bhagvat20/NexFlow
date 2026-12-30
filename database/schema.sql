-- =====================================================================
-- NexFlow - Enterprise Workflow Orchestration & Recovery Engine
-- MySQL 8.0+ Normalized Relational Schema
-- =====================================================================

CREATE DATABASE IF NOT EXISTS nexflow
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE nexflow;

-- 1. Organizations (Multi-tenant boundary)
CREATE TABLE organizations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    slug VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(500),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    settings_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB;

-- 2. Roles
CREATE TABLE roles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(255)
) ENGINE=InnoDB;

-- 3. Users
CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    organization_id BIGINT NOT NULL,
    email VARCHAR(180) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    job_title VARCHAR(120),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    last_login_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_users_org FOREIGN KEY (organization_id) REFERENCES organizations(id),
    INDEX idx_users_org (organization_id),
    INDEX idx_users_email (email)
) ENGINE=InnoDB;

-- 4. User Roles (M:N)
CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_ur_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_ur_role FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 5. Refresh Tokens (hashed opaque tokens for rotation & revocation)
CREATE TABLE refresh_tokens (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_rt_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_rt_user (user_id),
    INDEX idx_rt_hash (token_hash)
) ENGINE=InnoDB;

-- 6. Retry Policies
CREATE TABLE retry_policies (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    organization_id BIGINT NULL,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(400),
    max_attempts INT NOT NULL DEFAULT 3,
    initial_delay_ms BIGINT NOT NULL DEFAULT 1000,
    backoff_multiplier DOUBLE NOT NULL DEFAULT 2.0,
    max_delay_ms BIGINT NOT NULL DEFAULT 60000,
    retryable_errors VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_rp_org FOREIGN KEY (organization_id) REFERENCES organizations(id),
    INDEX idx_rp_org (organization_id)
) ENGINE=InnoDB;

-- 7. Workflows
CREATE TABLE workflows (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    organization_id BIGINT NOT NULL,
    code VARCHAR(80) NOT NULL,
    name VARCHAR(160) NOT NULL,
    description VARCHAR(1000),
    category VARCHAR(80) DEFAULT 'GENERAL',
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    current_version_number INT NOT NULL DEFAULT 1,
    schedule_cron VARCHAR(100),
    schedule_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    last_scheduled_at TIMESTAMP NULL,
    default_retry_policy_id BIGINT NULL,
    created_by_user_id BIGINT NULL,
    updated_by_user_id BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_wf_org FOREIGN KEY (organization_id) REFERENCES organizations(id),
    CONSTRAINT fk_wf_rp FOREIGN KEY (default_retry_policy_id) REFERENCES retry_policies(id),
    CONSTRAINT fk_wf_creator FOREIGN KEY (created_by_user_id) REFERENCES users(id),
    CONSTRAINT fk_wf_updater FOREIGN KEY (updated_by_user_id) REFERENCES users(id),
    UNIQUE KEY uk_wf_org_code (organization_id, code),
    INDEX idx_wf_status (status),
    INDEX idx_wf_org_status (organization_id, status)
) ENGINE=InnoDB;

-- 8. Workflow Versions (Immutable published snapshots)
CREATE TABLE workflow_versions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    workflow_id BIGINT NOT NULL,
    version_number INT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    change_note VARCHAR(500),
    definition_checksum VARCHAR(64),
    created_by_user_id BIGINT NULL,
    published_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_wv_wf FOREIGN KEY (workflow_id) REFERENCES workflows(id) ON DELETE CASCADE,
    CONSTRAINT fk_wv_creator FOREIGN KEY (created_by_user_id) REFERENCES users(id),
    UNIQUE KEY uk_wv_wf_num (workflow_id, version_number),
    INDEX idx_wv_status (status)
) ENGINE=InnoDB;

-- 9. Workflow Steps (DAG Nodes)
CREATE TABLE workflow_steps (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    workflow_version_id BIGINT NOT NULL,
    step_code VARCHAR(80) NOT NULL,
    name VARCHAR(160) NOT NULL,
    description VARCHAR(500),
    step_order INT NOT NULL DEFAULT 1,
    step_type VARCHAR(30) NOT NULL DEFAULT 'AUTOMATIC',
    handler_key VARCHAR(80),
    compensation_action VARCHAR(80),
    timeout_seconds INT NOT NULL DEFAULT 60,
    assigned_role VARCHAR(50),
    assigned_user_id BIGINT NULL,
    retry_policy_id BIGINT NULL,
    config_json TEXT,
    CONSTRAINT fk_ws_wv FOREIGN KEY (workflow_version_id) REFERENCES workflow_versions(id) ON DELETE CASCADE,
    CONSTRAINT fk_ws_user FOREIGN KEY (assigned_user_id) REFERENCES users(id),
    CONSTRAINT fk_ws_rp FOREIGN KEY (retry_policy_id) REFERENCES retry_policies(id),
    UNIQUE KEY uk_ws_wv_code (workflow_version_id, step_code),
    INDEX idx_ws_wv_order (workflow_version_id, step_order)
) ENGINE=InnoDB;

-- 10. Step Dependencies (DAG Directed Edges)
CREATE TABLE step_dependencies (
    step_id BIGINT NOT NULL,
    depends_on_step_id BIGINT NOT NULL,
    PRIMARY KEY (step_id, depends_on_step_id),
    CONSTRAINT fk_sd_step FOREIGN KEY (step_id) REFERENCES workflow_steps(id) ON DELETE CASCADE,
    CONSTRAINT fk_sd_dep FOREIGN KEY (depends_on_step_id) REFERENCES workflow_steps(id) ON DELETE CASCADE
) ENGINE=InnoDB;

-- 11. Workflow Executions
CREATE TABLE workflow_executions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    execution_key VARCHAR(64) NOT NULL UNIQUE,
    workflow_id BIGINT NOT NULL,
    workflow_version_id BIGINT NOT NULL,
    organization_id BIGINT NOT NULL,
    triggered_by_user_id BIGINT NULL,
    trigger_type VARCHAR(30) NOT NULL DEFAULT 'MANUAL',
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    idempotency_key VARCHAR(150),
    context_json TEXT,
    error_summary VARCHAR(1000),
    started_at TIMESTAMP NULL,
    completed_at TIMESTAMP NULL,
    duration_ms BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_we_wf FOREIGN KEY (workflow_id) REFERENCES workflows(id),
    CONSTRAINT fk_we_wv FOREIGN KEY (workflow_version_id) REFERENCES workflow_versions(id),
    CONSTRAINT fk_we_org FOREIGN KEY (organization_id) REFERENCES organizations(id),
    CONSTRAINT fk_we_user FOREIGN KEY (triggered_by_user_id) REFERENCES users(id),
    UNIQUE KEY uk_we_org_idem (organization_id, idempotency_key),
    INDEX idx_we_org_status (organization_id, status),
    INDEX idx_we_wf (workflow_id),
    INDEX idx_we_created (created_at)
) ENGINE=InnoDB;

-- 12. Task Executions
CREATE TABLE task_executions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    execution_id BIGINT NOT NULL,
    step_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    idempotency_key VARCHAR(200) NOT NULL UNIQUE,
    attempt_count INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 3,
    next_retry_at TIMESTAMP NULL,
    assigned_user_id BIGINT NULL,
    input_json TEXT,
    output_json TEXT,
    error_message VARCHAR(1000),
    failure_type VARCHAR(80),
    compensated BOOLEAN NOT NULL DEFAULT FALSE,
    compensation_output VARCHAR(1000),
    started_at TIMESTAMP NULL,
    completed_at TIMESTAMP NULL,
    duration_ms BIGINT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_te_exec FOREIGN KEY (execution_id) REFERENCES workflow_executions(id) ON DELETE CASCADE,
    CONSTRAINT fk_te_step FOREIGN KEY (step_id) REFERENCES workflow_steps(id),
    CONSTRAINT fk_te_user FOREIGN KEY (assigned_user_id) REFERENCES users(id),
    UNIQUE KEY uk_te_exec_step (execution_id, step_id),
    INDEX idx_te_status (status),
    INDEX idx_te_next_retry (status, next_retry_at),
    INDEX idx_te_assigned (assigned_user_id, status)
) ENGINE=InnoDB;

-- 13. Retry Attempts History
CREATE TABLE retry_attempts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_execution_id BIGINT NOT NULL,
    attempt_number INT NOT NULL,
    status VARCHAR(30) NOT NULL,
    trigger_source VARCHAR(30) NOT NULL DEFAULT 'AUTO_BACKOFF',
    delay_applied_ms BIGINT NOT NULL DEFAULT 0,
    error_message VARCHAR(1000),
    triggered_by_user_id BIGINT NULL,
    executed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_ra_te FOREIGN KEY (task_execution_id) REFERENCES task_executions(id) ON DELETE CASCADE,
    CONSTRAINT fk_ra_user FOREIGN KEY (triggered_by_user_id) REFERENCES users(id),
    INDEX idx_ra_te (task_execution_id)
) ENGINE=InnoDB;

-- 14. Task & Execution Logs
CREATE TABLE task_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    execution_id BIGINT NOT NULL,
    task_execution_id BIGINT NULL,
    level VARCHAR(20) NOT NULL DEFAULT 'INFO',
    category VARCHAR(40) NOT NULL DEFAULT 'ENGINE',
    message VARCHAR(1200) NOT NULL,
    metadata_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_tl_exec FOREIGN KEY (execution_id) REFERENCES workflow_executions(id) ON DELETE CASCADE,
    CONSTRAINT fk_tl_te FOREIGN KEY (task_execution_id) REFERENCES task_executions(id) ON DELETE CASCADE,
    INDEX idx_tl_exec (execution_id),
    INDEX idx_tl_te (task_execution_id),
    INDEX idx_tl_level (level)
) ENGINE=InnoDB;

-- 15. Audit Logs
CREATE TABLE audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    organization_id BIGINT NULL,
    actor_user_id BIGINT NULL,
    actor_email VARCHAR(180),
    action VARCHAR(80) NOT NULL,
    entity_type VARCHAR(80) NOT NULL,
    entity_id VARCHAR(80),
    summary VARCHAR(600) NOT NULL,
    before_json TEXT,
    after_json TEXT,
    ip_address VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_al_org FOREIGN KEY (organization_id) REFERENCES organizations(id),
    INDEX idx_al_org_created (organization_id, created_at),
    INDEX idx_al_entity (entity_type, entity_id),
    INDEX idx_al_action (action)
) ENGINE=InnoDB;

-- 16. Notifications
CREATE TABLE notifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    organization_id BIGINT NOT NULL,
    recipient_user_id BIGINT NOT NULL,
    severity VARCHAR(20) NOT NULL DEFAULT 'INFO',
    type VARCHAR(50) NOT NULL,
    title VARCHAR(200) NOT NULL,
    message VARCHAR(600) NOT NULL,
    link_path VARCHAR(255),
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_n_org FOREIGN KEY (organization_id) REFERENCES organizations(id),
    CONSTRAINT fk_n_user FOREIGN KEY (recipient_user_id) REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_n_recipient_read (recipient_user_id, is_read, created_at)
) ENGINE=InnoDB;
