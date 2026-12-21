-- V7：建立動態選單樹資料表 sys_menus 與預置 10 筆預設導覽選單（對應 Spec-006、DATABASE.md 與 ADR-004）
-- 遵循無物理外鍵規範：parent_id 邏輯關聯 sys_menus.id，created_by / updated_by 邏輯關聯 users.id，所有欄位均補齊中文註解。

CREATE TABLE sys_menus (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    parent_id BIGINT,
    code VARCHAR(64) NOT NULL,
    title VARCHAR(64) NOT NULL,
    menu_type VARCHAR(16) NOT NULL,
    path VARCHAR(160),
    icon_key VARCHAR(64),
    required_any_permissions VARCHAR(255),
    sort_order INTEGER NOT NULL DEFAULT 0,
    visible BOOLEAN NOT NULL DEFAULT TRUE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    version INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_sys_menus PRIMARY KEY (id),
    CONSTRAINT uk_sys_menus_code UNIQUE (code),
    CONSTRAINT chk_sys_menus_type CHECK (menu_type IN ('DIR', 'MENU'))
);

CREATE INDEX idx_sys_menus_parent_id ON sys_menus (parent_id);
CREATE INDEX idx_sys_menus_enabled_sort ON sys_menus (enabled, visible, sort_order, id);

COMMENT ON TABLE sys_menus IS '系統動態選單樹主表（採權限碼綁定方案，由後端過濾並自動裁剪空目錄）';
COMMENT ON COLUMN sys_menus.id IS '選單節點技術主鍵 ID';
COMMENT ON COLUMN sys_menus.parent_id IS '上層目錄節點 ID（邏輯關聯 sys_menus.id，頂層為 NULL）';
COMMENT ON COLUMN sys_menus.code IS '全系統唯一選單代碼（如 home、hr-group、admin-menus）';
COMMENT ON COLUMN sys_menus.title IS '側邊欄與麵包屑繁體中文顯示名稱';
COMMENT ON COLUMN sys_menus.menu_type IS '節點類型：DIR（目錄群組）或 MENU（站內頁面）';
COMMENT ON COLUMN sys_menus.path IS '站內路由路徑（DIR 必為 NULL；MENU 必填且須為 / 開頭）';
COMMENT ON COLUMN sys_menus.icon_key IS '前端白名單圖示鍵名（如 HomeFilled、Setting、Menu）';
COMMENT ON COLUMN sys_menus.required_any_permissions IS '可見所需權限碼（逗號分隔，具備任一即可見；NULL 或空字串代表所有已登入者皆可見）';
COMMENT ON COLUMN sys_menus.sort_order IS '同層排序值（由小到大）';
COMMENT ON COLUMN sys_menus.visible IS '是否顯示於側邊欄（FALSE 為隱藏但仍可保留資料）';
COMMENT ON COLUMN sys_menus.enabled IS '是否啟用（FALSE 時不回傳至使用者選單 API）';
COMMENT ON COLUMN sys_menus.is_system IS '是否為系統核心入口（TRUE 禁止刪除；admin-menus 另禁止停用或隱藏以防鎖死）';
COMMENT ON COLUMN sys_menus.version IS '樂觀鎖版本號（每次更新或狀態切換自動遞增）';
COMMENT ON COLUMN sys_menus.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN sys_menus.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN sys_menus.created_by IS '建立者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';
COMMENT ON COLUMN sys_menus.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';

-- =============================================================================
-- 第一批：頂層選單與目錄群組
-- =============================================================================
INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
VALUES
    (NULL, 'home', '總覽首頁', 'MENU', '/', 'HomeFilled', NULL, 10, TRUE, TRUE, FALSE),
    (NULL, 'departments', '組織架構', 'MENU', '/departments', 'OfficeBuilding', NULL, 20, TRUE, TRUE, FALSE),
    (NULL, 'hr-group', '人事管理', 'DIR', NULL, 'User', NULL, 30, TRUE, TRUE, FALSE),
    (NULL, 'system-group', '系統管理', 'DIR', NULL, 'Setting', NULL, 40, TRUE, TRUE, TRUE)
ON CONFLICT (code) DO NOTHING;

-- =============================================================================
-- 第二批：人事管理與系統管理子選單
-- =============================================================================
INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'employees', '員工管理', 'MENU', '/employees', 'User', 'employee:read,employee:dept', 10, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'hr-group'
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'profile', '個人資料', 'MENU', '/profile', 'UserFilled', NULL, 20, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'hr-group'
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'admin-users', '帳號管理', 'MENU', '/admin/users', 'Key', 'system:admin', 10, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'system-group'
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'admin-roles', '角色與權限', 'MENU', '/admin/roles', 'Setting', 'system:admin', 20, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'system-group'
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'admin-params', '參數維護', 'MENU', '/admin/params', 'Operation', 'system:admin', 30, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'system-group'
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'admin-menus', '選單管理', 'MENU', '/admin/menus', 'Menu', 'system:admin', 40, TRUE, TRUE, TRUE
FROM sys_menus WHERE code = 'system-group'
ON CONFLICT (code) DO NOTHING;
