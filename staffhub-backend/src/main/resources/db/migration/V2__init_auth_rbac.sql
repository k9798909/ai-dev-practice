-- V2：建立認證帳號與 RBAC 權限資料表及初始角色權限字典（對應 Spec-002、DATABASE.md 與 ADR-004）
-- 遵循無物理外鍵規範：所有邏輯關聯鍵 *_id 皆建立索引並於欄位註解標明參照目標。

-- =============================================================================
-- 1. users（系統登入帳號）
-- =============================================================================
CREATE TABLE users (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    last_login_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'DISABLED', 'LOCKED'))
);

COMMENT ON TABLE users IS '系統登入帳號主表（與人事個資 employees 分離，避免外洩 password_hash）';
COMMENT ON COLUMN users.id IS '帳號技術主鍵 ID';
COMMENT ON COLUMN users.username IS '登入帳號（全系統唯一）';
COMMENT ON COLUMN users.password_hash IS 'BCrypt 密碼雜湊值（嚴禁明文、嚴禁暴露於 DTO 或日誌）';
COMMENT ON COLUMN users.status IS '帳號狀態：ACTIVE 啟用、DISABLED 停用、LOCKED 鎖定';
COMMENT ON COLUMN users.last_login_at IS '最後成功登入時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN users.version IS '樂觀鎖版本號';
COMMENT ON COLUMN users.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN users.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN users.created_by IS '建立者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';
COMMENT ON COLUMN users.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';

-- =============================================================================
-- 2. roles（系統角色定義）
-- =============================================================================
CREATE TABLE roles (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_roles PRIMARY KEY (id),
    CONSTRAINT uk_roles_code UNIQUE (code)
);

COMMENT ON TABLE roles IS '系統角色定義表（打包一組細粒度功能權限碼）';
COMMENT ON COLUMN roles.id IS '角色技術主鍵 ID';
COMMENT ON COLUMN roles.code IS '角色代碼（如 EMPLOYEE、MANAGER、HR、ADMIN）';
COMMENT ON COLUMN roles.name IS '角色繁體中文顯示名稱';
COMMENT ON COLUMN roles.description IS '角色職責與使用說明';
COMMENT ON COLUMN roles.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN roles.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN roles.created_by IS '建立者帳號 ID（邏輯關聯 users.id）';
COMMENT ON COLUMN roles.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id）';

-- =============================================================================
-- 3. permissions（細粒度功能權限碼）
-- =============================================================================
CREATE TABLE permissions (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(64) NOT NULL,
    module VARCHAR(32) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_permissions PRIMARY KEY (id),
    CONSTRAINT uk_permissions_code UNIQUE (code)
);

CREATE INDEX idx_permissions_module ON permissions (module);

COMMENT ON TABLE permissions IS '細粒度功能權限碼字典表（供後端 @PreAuthorize 權限檢查使用）';
COMMENT ON COLUMN permissions.id IS '權限技術主鍵 ID';
COMMENT ON COLUMN permissions.code IS '功能權限碼（精簡功能導向命名，如 employee:self、employee:manage）';
COMMENT ON COLUMN permissions.name IS '權限繁體中文名稱';
COMMENT ON COLUMN permissions.module IS '所屬業務模組（如 auth、department、employee）';
COMMENT ON COLUMN permissions.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN permissions.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN permissions.created_by IS '建立者帳號 ID（邏輯關聯 users.id）';
COMMENT ON COLUMN permissions.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id）';

-- =============================================================================
-- 4. user_roles（帳號 ↔ 角色關聯表，無物理外鍵）
-- =============================================================================
CREATE TABLE user_roles (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    CONSTRAINT pk_user_roles PRIMARY KEY (id),
    CONSTRAINT uk_user_roles_user_role UNIQUE (user_id, role_id)
);

CREATE INDEX idx_user_roles_user_id ON user_roles (user_id);
CREATE INDEX idx_user_roles_role_id ON user_roles (role_id);

COMMENT ON TABLE user_roles IS '帳號與角色多對多關聯表（無物理外鍵，由應用層交易檢核父紀錄存在）';
COMMENT ON COLUMN user_roles.id IS '關聯技術主鍵 ID';
COMMENT ON COLUMN user_roles.user_id IS '邏輯關聯 users.id（帳號 ID）';
COMMENT ON COLUMN user_roles.role_id IS '邏輯關聯 roles.id（角色 ID）';
COMMENT ON COLUMN user_roles.created_at IS '角色指派時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN user_roles.created_by IS '指派操作者帳號 ID（邏輯關聯 users.id）';

-- =============================================================================
-- 5. role_permissions（角色 ↔ 權限關聯表，無物理外鍵）
-- =============================================================================
CREATE TABLE role_permissions (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    CONSTRAINT pk_role_permissions PRIMARY KEY (id),
    CONSTRAINT uk_role_permissions_role_permission UNIQUE (role_id, permission_id)
);

CREATE INDEX idx_role_permissions_role_id ON role_permissions (role_id);
CREATE INDEX idx_role_permissions_permission_id ON role_permissions (permission_id);

COMMENT ON TABLE role_permissions IS '角色與權限多對多關聯表（無物理外鍵，由應用層交易檢核父紀錄存在）';
COMMENT ON COLUMN role_permissions.id IS '關聯技術主鍵 ID';
COMMENT ON COLUMN role_permissions.role_id IS '邏輯關聯 roles.id（角色 ID）';
COMMENT ON COLUMN role_permissions.permission_id IS '邏輯關聯 permissions.id（權限 ID）';
COMMENT ON COLUMN role_permissions.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN role_permissions.created_by IS '操作者帳號 ID（邏輯關聯 users.id）';

-- =============================================================================
-- 6. 初始系統角色、精簡功能權限碼與綁定字典（嚴禁寫入測試登入帳號）
-- =============================================================================
INSERT INTO roles (code, name, description)
VALUES ('EMPLOYEE', '一般員工', '一般內部員工，具備個人基本資料與在職狀態自助查詢權限'),
       ('MANAGER', '各級主管', '各級組織主管，具備個人自助與管轄組織子樹員工檢視權限'),
       ('HR', '人資專員', '人資專員，具備全公司員工主檔與組織部門管理權限'),
       ('ADMIN', '系統管理員', '系統管理員，具備全系統功能權限與帳號角色管理權限');

INSERT INTO permissions (code, name, module)
VALUES ('employee:self', '員工自助查詢', 'employee'),
       ('employee:dept', '主管檢視管轄員工', 'employee'),
       ('employee:manage', '全公司員工主檔管理', 'employee'),
       ('department:manage', '組織部門與主管管理', 'department'),
       ('system:admin', '系統帳號與權限管理', 'auth');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
INNER JOIN permissions p
    ON (r.code = 'EMPLOYEE' AND p.code IN ('employee:self'))
    OR (r.code = 'MANAGER' AND p.code IN ('employee:self', 'employee:dept'))
    OR (r.code = 'HR' AND p.code IN ('employee:self', 'employee:manage', 'department:manage'))
    OR (r.code = 'ADMIN' AND p.code IN (
        'employee:self', 'employee:dept', 'employee:manage', 'department:manage', 'system:admin'
    ));
