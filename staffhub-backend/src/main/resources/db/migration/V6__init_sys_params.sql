-- V6：建立系統參數字典表 sys_params 與預置基礎字典（對應 Spec-005、DATABASE.md 與 ADR-004）
-- 遵循無物理外鍵規範：稽核欄 created_by / updated_by 採 BIGINT 邏輯關聯 users.id，所有欄位均補齊中文註解。

CREATE TABLE sys_params (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    group_code VARCHAR(64) NOT NULL,
    param_key VARCHAR(64) NOT NULL,
    param_label VARCHAR(120) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    is_system BOOLEAN NOT NULL DEFAULT FALSE,
    description VARCHAR(255),
    version INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_sys_params PRIMARY KEY (id),
    CONSTRAINT uk_sys_params_group_key UNIQUE (group_code, param_key)
);

CREATE INDEX idx_sys_params_group_enabled_sort ON sys_params (group_code, enabled, sort_order, id);

COMMENT ON TABLE sys_params IS '系統參數與業務字典主表（核心系統鍵值標記 is_system = TRUE 防止誤刪或改鍵）';
COMMENT ON COLUMN sys_params.id IS '參數技術主鍵 ID';
COMMENT ON COLUMN sys_params.group_code IS '參數群組代碼（小寫英數、底線或連字號，如 employee_status）';
COMMENT ON COLUMN sys_params.param_key IS '群組內唯一參數鍵值（如 ACTIVE、ON_LEAVE）';
COMMENT ON COLUMN sys_params.param_label IS '繁體中文顯示名稱';
COMMENT ON COLUMN sys_params.sort_order IS '同群組內排序值（由小到大）';
COMMENT ON COLUMN sys_params.enabled IS '是否啟用（停用項目不回傳至前端公開下拉字典 API）';
COMMENT ON COLUMN sys_params.is_system IS '是否為系統保護核心參數（TRUE 僅允許調整顯示名稱、排序與說明）';
COMMENT ON COLUMN sys_params.description IS '參數用途或業務說明';
COMMENT ON COLUMN sys_params.version IS '樂觀鎖版本號（每次更新或啟停切換自動遞增）';
COMMENT ON COLUMN sys_params.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN sys_params.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN sys_params.created_by IS '建立者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';
COMMENT ON COLUMN sys_params.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';

-- =============================================================================
-- 預置系統核心基礎字典（is_system = TRUE，僅供顯示名稱與排序調整，禁止刪除／停用／改鍵）
-- =============================================================================
INSERT INTO sys_params (group_code, param_key, param_label, sort_order, enabled, is_system, description)
VALUES
    -- 帳號狀態（user_status）
    ('user_status', 'ACTIVE', '啟用中', 10, TRUE, TRUE, '帳號正常可用'),
    ('user_status', 'DISABLED', '已停用', 20, TRUE, TRUE, '帳號已停用，禁止登入'),
    ('user_status', 'LOCKED', '已鎖定', 30, TRUE, TRUE, '帳號已鎖定，禁止登入'),
    -- 員工在職狀態（employee_status）
    ('employee_status', 'ACTIVE', '在職', 10, TRUE, TRUE, '目前在職中'),
    ('employee_status', 'ON_LEAVE', '留職停薪', 20, TRUE, TRUE, '留職停薪中'),
    ('employee_status', 'RESIGNED', '離職', 30, TRUE, TRUE, '已離職'),
    -- 組織部門層級（department_level）
    ('department_level', 'COMPANY', '公司', 10, TRUE, TRUE, '最頂層公司節點'),
    ('department_level', 'DIVISION', '處', 20, TRUE, TRUE, '第二層處級單位'),
    ('department_level', 'TEAM', '組', 30, TRUE, TRUE, '第三層組級單位'),
    -- 組織部門狀態（department_status）
    ('department_status', 'ACTIVE', '啟用', 10, TRUE, TRUE, '組織單位正常運作中'),
    ('department_status', 'DISABLED', '停用', 20, TRUE, TRUE, '組織單位已停用')
ON CONFLICT (group_code, param_key) DO NOTHING;
