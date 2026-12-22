-- V8：建立操作稽核日誌資料表 audit_logs、新增 audit:read 權限碼與 admin-audit-logs 選單種子（對應 Spec-007 與 ADR-004）
-- 遵循無物理外鍵、Append-only 與完整中文欄位註解規範。

CREATE TABLE audit_logs (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    trace_id VARCHAR(64) NOT NULL,
    actor_user_id BIGINT,
    actor_username VARCHAR(64) NOT NULL,
    module VARCHAR(32) NOT NULL,
    action VARCHAR(32) NOT NULL,
    target_type VARCHAR(64) NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    target_label VARCHAR(160),
    before_data JSONB,
    after_data JSONB,
    ip_address VARCHAR(64),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_audit_logs PRIMARY KEY (id)
);

CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at DESC, id DESC);
CREATE INDEX idx_audit_logs_trace_id ON audit_logs (trace_id);
CREATE INDEX idx_audit_logs_module_target ON audit_logs (module, target_type, target_id);
CREATE INDEX idx_audit_logs_actor_user_id ON audit_logs (actor_user_id);

COMMENT ON TABLE audit_logs IS '系統操作稽核日誌表（嚴格 Append-only，僅記錄關鍵異動操作，不記錄純讀取請求）';
COMMENT ON COLUMN audit_logs.id IS '稽核日誌技術主鍵 ID';
COMMENT ON COLUMN audit_logs.trace_id IS '請求追蹤碼（與 HTTP X-Trace-Id 與後端 Log MDC traceId 一致）';
COMMENT ON COLUMN audit_logs.actor_user_id IS '操作者帳號 ID（邏輯關聯 users.id，未來匿名登入失敗等情境可為 NULL）';
COMMENT ON COLUMN audit_logs.actor_username IS '操作者帳號快照名稱（避免帳號改名影響歷史稽核真實性）';
COMMENT ON COLUMN audit_logs.module IS '業務模組代碼（如 ADMIN_USER、ADMIN_ROLE、DEPARTMENT、EMPLOYEE、SYS_PARAM、MENU）';
COMMENT ON COLUMN audit_logs.action IS '操作動作代碼（如 CREATE、UPDATE、STATUS_CHANGE、UPDATE_ROLES、UPDATE_PERMISSIONS、RESET_PASSWORD、DELETE）';
COMMENT ON COLUMN audit_logs.target_type IS '目標實體類型（如 USER、ROLE、DEPARTMENT、DEPARTMENT_MANAGER、EMPLOYEE、SYS_PARAM、MENU）';
COMMENT ON COLUMN audit_logs.target_id IS '目標實體識別碼（字串化儲存以相容複合鍵或非數值識別碼）';
COMMENT ON COLUMN audit_logs.target_label IS '目標顯示名稱快照（如帳號名、部門名、員工姓名或參數鍵值）';
COMMENT ON COLUMN audit_logs.before_data IS '變更前資料快照 JSONB（經集中脫敏處理，嚴禁含密碼或 Token）';
COMMENT ON COLUMN audit_logs.after_data IS '變更後資料快照 JSONB（經集中脫敏處理，嚴禁含密碼或 Token）';
COMMENT ON COLUMN audit_logs.ip_address IS '請求來源 IP 位址';
COMMENT ON COLUMN audit_logs.created_at IS '稽核紀錄建立時間（台灣時間 Asia/Taipei）';

-- =============================================================================
-- 新增獨立權限碼 audit:read 並預設授予 IT_ADMIN（與 system:admin 解耦）
-- =============================================================================
INSERT INTO permissions (code, name, module)
VALUES ('audit:read', '操作稽核日誌查詢', 'system')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code = 'IT_ADMIN' AND p.code = 'audit:read'
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- =============================================================================
-- 新增側邊欄選單種子：系統管理 -> 稽核日誌
-- =============================================================================
INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'admin-audit-logs', '稽核日誌', 'MENU', '/admin/audit-logs', 'Document', 'audit:read', 50, TRUE, TRUE, TRUE
FROM sys_menus WHERE code = 'system-group'
ON CONFLICT (code) DO NOTHING;
