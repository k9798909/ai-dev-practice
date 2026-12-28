-- V15：建立假別額度主表 leave_balances 與異動流水表 leave_balance_logs、新增 leave:manage 權限碼與選單種子（對應 Spec-013 與 ADR-004）
-- 遵循無物理外鍵規範：所有 *_id 皆為邏輯關聯並建必要索引。

CREATE TABLE leave_balances (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    employee_id BIGINT NOT NULL,
    year INTEGER NOT NULL,
    leave_type VARCHAR(32) NOT NULL,
    entitled_days DECIMAL(5,1) NOT NULL DEFAULT 0,
    pending_days DECIMAL(5,1) NOT NULL DEFAULT 0,
    used_days DECIMAL(5,1) NOT NULL DEFAULT 0,
    version INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_leave_balances PRIMARY KEY (id),
    CONSTRAINT uk_leave_balances_emp_year_type UNIQUE (employee_id, year, leave_type),
    CONSTRAINT chk_leave_balances_year CHECK (year >= 2000 AND year <= 2100),
    CONSTRAINT chk_leave_balances_entitled_nonneg CHECK (entitled_days >= 0),
    CONSTRAINT chk_leave_balances_pending_nonneg CHECK (pending_days >= 0),
    CONSTRAINT chk_leave_balances_used_nonneg CHECK (used_days >= 0)
);

CREATE INDEX idx_leave_balances_year_type ON leave_balances (year, leave_type);
CREATE INDEX idx_leave_balances_employee_year ON leave_balances (employee_id, year);

COMMENT ON TABLE leave_balances IS '員工年度假別額度主表（僅對已建立紀錄之假別進行餘額檢核與扣減；剩餘天數即時計算）';
COMMENT ON COLUMN leave_balances.employee_id IS '員工 ID（邏輯關聯 employees.id）';
COMMENT ON COLUMN leave_balances.year IS '額度年度（西元年，例如 2026）';
COMMENT ON COLUMN leave_balances.leave_type IS '假別代碼（對應 sys_params.group_code = ''leave_type''）';
COMMENT ON COLUMN leave_balances.entitled_days IS '年度核給總天數（0.5 天粒度）';
COMMENT ON COLUMN leave_balances.pending_days IS '待審核（PENDING）預佔天數';
COMMENT ON COLUMN leave_balances.used_days IS '已核准（APPROVED）實扣天數';
COMMENT ON COLUMN leave_balances.version IS '樂觀鎖版本號';

CREATE TABLE leave_balance_logs (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    balance_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    year INTEGER NOT NULL,
    leave_type VARCHAR(32) NOT NULL,
    change_type VARCHAR(16) NOT NULL,
    delta_days DECIMAL(5,1) NOT NULL,
    entitled_after DECIMAL(5,1) NOT NULL,
    pending_after DECIMAL(5,1) NOT NULL,
    used_after DECIMAL(5,1) NOT NULL,
    ref_leave_request_id BIGINT,
    reason VARCHAR(300) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    CONSTRAINT pk_leave_balance_logs PRIMARY KEY (id),
    CONSTRAINT chk_leave_balance_logs_change_type CHECK (change_type IN ('GRANT', 'ADJUST', 'RESERVE', 'COMMIT', 'RELEASE'))
);

CREATE INDEX idx_leave_balance_logs_balance_created ON leave_balance_logs (balance_id, created_at DESC, id DESC);
CREATE INDEX idx_leave_balance_logs_emp_year ON leave_balance_logs (employee_id, year, created_at DESC, id DESC);
CREATE INDEX idx_leave_balance_logs_ref_req ON leave_balance_logs (ref_leave_request_id);

COMMENT ON TABLE leave_balance_logs IS '假別額度異動流水表（Append-only，嚴禁修改或刪除）';
COMMENT ON COLUMN leave_balance_logs.change_type IS '異動類型：GRANT（開帳核給）、ADJUST（人資調整）、RESERVE（送單預佔）、COMMIT（核准實扣）、RELEASE（撤回／退回釋放）';
COMMENT ON COLUMN leave_balance_logs.delta_days IS '本次異動天數（正數增加可用或預佔／實扣，依 change_type 語意解讀）';
COMMENT ON COLUMN leave_balance_logs.ref_leave_request_id IS '關聯請假單 ID（邏輯關聯 leave_requests.id；人資手動調整時為 NULL）';

-- =============================================================================
-- 新增權限碼：leave:manage（授予 HR_STAFF 與 HR_MANAGER）
-- =============================================================================
INSERT INTO permissions (code, name, module)
VALUES
    ('leave:manage', '假別額度維護（核給／調整／批次初始化）', 'leave')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code IN ('HR_STAFF', 'HR_MANAGER')
  AND p.code = 'leave:manage'
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- =============================================================================
-- 新增側邊欄選單種子：我的額度、假別額度管理
-- =============================================================================
INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'my-leave-balances', '我的額度', 'MENU', '/leaves/balances', 'List', 'leave:self', 15, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'leave-group'
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'hr-leave-balances', '假別額度管理', 'MENU', '/hr/leave-balances', 'Setting', 'leave:read,leave:manage', 50, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'leave-group'
ON CONFLICT (code) DO NOTHING;
