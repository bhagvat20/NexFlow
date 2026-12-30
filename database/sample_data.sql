-- =====================================================================
-- NexFlow Sample Reference Seed Data (MySQL 8.0)
-- Note: When running Spring Boot with the default profile, DataInitializer.java
-- automatically seeds this full dataset (including properly BCrypt-hashed passwords,
-- workflow versions, parallel DAG steps, historical executions, retries, logs,
-- audit entries, and notifications) idempotently on first boot.
--
-- Default Demo Credentials (password: NexFlow@123):
--   superadmin@nexflow.io  -> SUPER_ADMIN
--   admin@nexflow.io       -> ADMIN
--   manager@nexflow.io     -> WORKFLOW_MANAGER
--   operator@nexflow.io    -> OPERATOR
-- =====================================================================

USE nexflow;

INSERT IGNORE INTO roles (name, description) VALUES
('SUPER_ADMIN', 'Platform-wide super administrator across all organizations'),
('ADMIN', 'Organization administrator managing workflows, users, and policies'),
('WORKFLOW_MANAGER', 'Monitors executions, retries failed tasks, views analytics'),
('OPERATOR', 'Executes assigned manual workflow tasks and updates status');

INSERT IGNORE INTO organizations (name, slug, description, active, settings_json) VALUES
('Acme Global Commerce', 'acme-commerce', 'Primary global e-commerce and order fulfillment tenant.', TRUE, '{"timezone":"UTC","defaultRetryAttempts":3,"alertOnFailure":true}'),
('Vertex FinOps', 'vertex-finops', 'Secondary financial operations tenant demonstrating strict org isolation.', TRUE, '{"timezone":"UTC","defaultRetryAttempts":4,"alertOnFailure":true}');

INSERT IGNORE INTO retry_policies (organization_id, name, description, max_attempts, initial_delay_ms, backoff_multiplier, max_delay_ms, retryable_errors) VALUES
(NULL, 'Fast Transient (3x / 1s / 2x)', 'Best for idempotent internal microservices and fast RPC calls.', 3, 1000, 2.0, 15000, 'TRANSIENT_SERVICE_ERROR,TIMEOUT'),
(1, 'Resilient Payment (4x / 2s / 2.5x)', 'Exponential backoff policy tuned for external payment gateways.', 4, 2000, 2.5, 45000, 'GATEWAY_TIMEOUT,RATE_LIMITED,STOCK_LOCK_CONFLICT'),
(NULL, 'Strict No-Retry (1x)', 'Fails fast for non-retryable compliance or irreversible operations.', 1, 1000, 1.0, 1000, '');
