-- FR-IAM-04 (Multi-role & scope) + SQ-15 (DEPARTMENT_MANAGER role)
INSERT INTO roles (code, name, status)
VALUES ('DEPARTMENT_MANAGER', 'Trưởng Bộ Phận', 'ACTIVE')
ON CONFLICT (code) WHERE is_deleted = FALSE DO UPDATE
SET name = EXCLUDED.name, status = EXCLUDED.status;

CREATE TABLE IF NOT EXISTS staff_role_scopes (
    id SERIAL PRIMARY KEY,
    staff_id INT NOT NULL REFERENCES staffs(id) ON DELETE CASCADE,
    role_id SMALLINT NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    scope_type VARCHAR(20) NOT NULL DEFAULT 'PROPERTY',
    scope_entity_id INT NULL,
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_staff_role_scope UNIQUE (staff_id, role_id, scope_type, scope_entity_id)
);

CREATE INDEX IF NOT EXISTS idx_staff_role_scopes_staff_id ON staff_role_scopes(staff_id);
