-- V5：RBAC 角色重構與職責分離（對應 Spec-006、PRD.md、DATABASE.md 與 ADR-004）
-- 不修改既有 V2 Migration，改以新增 V5 執行角色更名、新增 HR_MANAGER 與拆分細粒度權限碼。

-- =============================================================================
-- 1. 角色更名與新增（保留既有 id 與 user_roles 關聯，避免既有帳號掉權限）
-- =============================================================================
UPDATE roles
SET code = 'IT_ADMIN',
    name = '資訊系統管理員',
    description = '資訊系統管理員，專責系統帳號開通、啟停、重設密碼與 RBAC 角色權限管理',
    updated_at = CURRENT_TIMESTAMP
WHERE code = 'ADMIN';

UPDATE roles
SET code = 'HR_STAFF',
    name = '人資專員',
    description = '人資專員，具備全公司組織架構查詢與員工主檔查詢、維護權限',
    updated_at = CURRENT_TIMESTAMP
WHERE code = 'HR';

INSERT INTO roles (code, name, description)
VALUES ('HR_MANAGER', '人資主管', '人資主管，具備全公司員工主檔管理、組織部門架構與主管指派管理權限')
ON CONFLICT (code) DO NOTHING;

-- =============================================================================
-- 2. 權限碼拆分（新增 employee:read、employee:write、department:read，移除舊 employee:manage）
-- =============================================================================
INSERT INTO permissions (code, name, module)
VALUES ('employee:read', '全公司員工主檔查詢', 'employee'),
       ('employee:write', '全公司員工主檔維護', 'employee'),
       ('department:read', '組織部門架構查詢', 'department')
ON CONFLICT (code) DO NOTHING;

DELETE FROM role_permissions
WHERE permission_id IN (SELECT id FROM permissions WHERE code = 'employee:manage');

DELETE FROM permissions
WHERE code = 'employee:manage';

-- =============================================================================
-- 3. 重建 5 角色 × 7 權限碼綁定矩陣（落實職責分離 SoD 與最小權限原則）
-- =============================================================================
DELETE FROM role_permissions
WHERE role_id IN (SELECT id FROM roles WHERE code IN ('EMPLOYEE', 'MANAGER', 'HR_STAFF', 'HR_MANAGER', 'IT_ADMIN'));

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
INNER JOIN permissions p
    ON (r.code = 'EMPLOYEE' AND p.code IN ('employee:self'))
    OR (r.code = 'MANAGER' AND p.code IN ('employee:self', 'employee:dept'))
    OR (r.code = 'HR_STAFF' AND p.code IN ('employee:self', 'employee:read', 'employee:write', 'department:read'))
    OR (r.code = 'HR_MANAGER' AND p.code IN (
        'employee:self', 'employee:read', 'employee:write', 'department:read', 'department:manage'
    ))
    OR (r.code = 'IT_ADMIN' AND p.code IN ('employee:self', 'system:admin'));

-- =============================================================================
-- 4. 更新資料字典欄位註解
-- =============================================================================
COMMENT ON COLUMN roles.code IS '角色代碼（如 EMPLOYEE、MANAGER、HR_STAFF、HR_MANAGER、IT_ADMIN）';
COMMENT ON COLUMN permissions.code IS '功能權限碼（精簡功能導向命名，如 employee:self、employee:read、employee:write）';
