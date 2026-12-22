-- V11：建立請假單資料表 leave_requests、新增請假權限碼、字典參數與選單種子（對應 Spec-010 與 ADR-004）
-- 遵循無物理外鍵規範：employee_id / department_id / reviewer_employee_id / created_by / updated_by 皆為邏輯關聯並建必要索引。

CREATE TABLE leave_requests (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    request_no VARCHAR(32) NOT NULL,
    employee_id BIGINT NOT NULL,
    department_id BIGINT NOT NULL,
    leave_type VARCHAR(32) NOT NULL,
    start_date DATE NOT NULL,
    start_period VARCHAR(8) NOT NULL DEFAULT 'FULL',
    end_date DATE NOT NULL,
    end_period VARCHAR(8) NOT NULL DEFAULT 'FULL',
    total_days DECIMAL(5,1) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    reviewer_employee_id BIGINT,
    reviewed_at TIMESTAMP,
    review_comment VARCHAR(500),
    version INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_leave_requests PRIMARY KEY (id),
    CONSTRAINT uk_leave_requests_request_no UNIQUE (request_no),
    CONSTRAINT chk_leave_requests_start_period CHECK (start_period IN ('FULL', 'AM', 'PM')),
    CONSTRAINT chk_leave_requests_end_period CHECK (end_period IN ('FULL', 'AM', 'PM')),
    CONSTRAINT chk_leave_requests_date_range CHECK (end_date >= start_date),
    CONSTRAINT chk_leave_requests_total_days CHECK (total_days > 0),
    CONSTRAINT chk_leave_requests_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'))
);

CREATE INDEX idx_leave_requests_employee_status_date ON leave_requests (employee_id, status, start_date, end_date);
CREATE INDEX idx_leave_requests_dept_status_created ON leave_requests (department_id, status, created_at DESC);
CREATE INDEX idx_leave_requests_status_created ON leave_requests (status, created_at DESC);

COMMENT ON TABLE leave_requests IS '請假單主表（MVP 單階主管簽核，採 DATE + FULL/AM/PM 0.5 天粒度與樂觀鎖）';
COMMENT ON COLUMN leave_requests.id IS '請假單技術主鍵 ID';
COMMENT ON COLUMN leave_requests.request_no IS '業務單號（唯一，格式如 LV-YYYYMMDD-0001）';
COMMENT ON COLUMN leave_requests.employee_id IS '申請人員工 ID（邏輯關聯 employees.id）';
COMMENT ON COLUMN leave_requests.department_id IS '送出當下之所屬部門快照 ID（邏輯關聯 departments.id）';
COMMENT ON COLUMN leave_requests.leave_type IS '假別代碼（對應 sys_params.group_code = ''leave_type''）';
COMMENT ON COLUMN leave_requests.start_date IS '請假起始日期';
COMMENT ON COLUMN leave_requests.start_period IS '起始時段（FULL/AM/PM）';
COMMENT ON COLUMN leave_requests.end_date IS '請假結束日期';
COMMENT ON COLUMN leave_requests.end_period IS '結束時段（FULL/AM/PM）';
COMMENT ON COLUMN leave_requests.total_days IS '請假總天數（自動排除週六與週日，最小 0.5 天，未含國定假日）';
COMMENT ON COLUMN leave_requests.reason IS '請假事由';
COMMENT ON COLUMN leave_requests.status IS '簽核狀態：PENDING（待審核）、APPROVED（已核准）、REJECTED（已退回）、CANCELLED（已撤回）';
COMMENT ON COLUMN leave_requests.reviewer_employee_id IS '簽核主管員工 ID（邏輯關聯 employees.id）';
COMMENT ON COLUMN leave_requests.reviewed_at IS '簽核完成時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN leave_requests.review_comment IS '簽核意見（退回時必填）';
COMMENT ON COLUMN leave_requests.version IS '樂觀鎖版本號（狀態變更必帶 version 防止併發競態）';
COMMENT ON COLUMN leave_requests.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN leave_requests.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN leave_requests.created_by IS '建立者帳號 ID（邏輯關聯 users.id）';
COMMENT ON COLUMN leave_requests.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id）';

-- =============================================================================
-- 新增請假模組權限碼：leave:self / leave:approve / leave:read
-- =============================================================================
INSERT INTO permissions (code, name, module)
VALUES
    ('leave:self', '請假自助（申請／查詢本人／撤回）', 'leave'),
    ('leave:approve', '請假簽核（主管管轄子樹審核）', 'leave'),
    ('leave:read', '請假查詢（人資全公司唯讀）', 'leave')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code IN ('EMPLOYEE', 'MANAGER', 'HR_STAFF', 'HR_MANAGER', 'IT_ADMIN')
  AND p.code = 'leave:self'
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code = 'MANAGER' AND p.code = 'leave:approve'
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.code IN ('HR_STAFF', 'HR_MANAGER') AND p.code = 'leave:read'
ON CONFLICT (role_id, permission_id) DO NOTHING;

-- =============================================================================
-- 新增系統字典參數：假別（leave_type）與假單狀態（leave_status）
-- =============================================================================
INSERT INTO sys_params (group_code, param_key, param_label, sort_order, enabled, is_system, description)
VALUES
    ('leave_type', 'ANNUAL', '特休', 10, TRUE, FALSE, '特別休假'),
    ('leave_type', 'SICK', '病假', 20, TRUE, FALSE, '普通傷病假'),
    ('leave_type', 'PERSONAL', '事假', 30, TRUE, FALSE, '個人事假'),
    ('leave_type', 'COMPENSATORY', '補休', 40, TRUE, FALSE, '加班補休'),
    ('leave_type', 'OTHER', '其他', 50, TRUE, FALSE, '其他假別'),
    ('leave_status', 'PENDING', '待審核', 10, TRUE, TRUE, '已送出，等待主管簽核'),
    ('leave_status', 'APPROVED', '已核准', 20, TRUE, TRUE, '主管已核准'),
    ('leave_status', 'REJECTED', '已退回', 30, TRUE, TRUE, '主管已退回'),
    ('leave_status', 'CANCELLED', '已撤回', 40, TRUE, TRUE, '申請人已主動撤回')
ON CONFLICT (group_code, param_key) DO NOTHING;

-- =============================================================================
-- 新增側邊欄選單種子：請假管理群組與三張頁面
-- =============================================================================
INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
VALUES
    (NULL, 'leave-group', '請假管理', 'DIR', NULL, 'Calendar', NULL, 25, TRUE, TRUE, FALSE)
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'my-leaves', '我的請假單', 'MENU', '/leaves', 'Calendar', 'leave:self', 10, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'leave-group'
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'leave-approvals', '請假簽核', 'MENU', '/leaves/approvals', 'Checked', 'leave:approve', 20, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'leave-group'
ON CONFLICT (code) DO NOTHING;

INSERT INTO sys_menus (parent_id, code, title, menu_type, path, icon_key, required_any_permissions, sort_order, visible, enabled, is_system)
SELECT id, 'hr-leaves', '假單查詢', 'MENU', '/hr/leaves', 'Document', 'leave:read', 30, TRUE, TRUE, FALSE
FROM sys_menus WHERE code = 'leave-group'
ON CONFLICT (code) DO NOTHING;
