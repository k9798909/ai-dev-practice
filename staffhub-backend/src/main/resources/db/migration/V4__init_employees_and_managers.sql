-- V4：建立員工主檔 employees 與組織單位多主管關聯表 department_managers（對應 Spec-004、DATABASE.md 與 ADR-004）
-- 遵循無物理外鍵規範：所有邏輯關聯鍵 *_id 均建立索引並於欄位註解標明參照目標，應用層交易內驗證父紀錄存在。

-- =============================================================================
-- 1. employees（員工基本資料與在職狀態）
-- =============================================================================
CREATE TABLE employees (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    employee_no VARCHAR(32) NOT NULL,
    user_id BIGINT,
    department_id BIGINT NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(120) NOT NULL,
    phone VARCHAR(32),
    job_title VARCHAR(64) NOT NULL,
    employment_status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    hire_date DATE NOT NULL,
    resign_date DATE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_employees PRIMARY KEY (id),
    CONSTRAINT uk_employees_employee_no UNIQUE (employee_no),
    CONSTRAINT uk_employees_user_id UNIQUE (user_id),
    CONSTRAINT uk_employees_email UNIQUE (email),
    CONSTRAINT chk_employees_employment_status CHECK (employment_status IN ('ACTIVE', 'ON_LEAVE', 'RESIGNED')),
    CONSTRAINT chk_employees_resign_date CHECK (resign_date IS NULL OR resign_date >= hire_date)
);

CREATE INDEX idx_employees_user_id ON employees (user_id);
CREATE INDEX idx_employees_department_id ON employees (department_id);
CREATE INDEX idx_employees_employment_status ON employees (employment_status);

COMMENT ON TABLE employees IS '員工基本資料與在職狀態主表（與 users 採 1:1 邏輯關聯，以 employment_status 取代物理刪除）';
COMMENT ON COLUMN employees.id IS '員工技術主鍵 ID';
COMMENT ON COLUMN employees.employee_no IS '對外業務員工編號（全表唯一，大寫英數、連字號與底線，如 EMP-20261220-0001）';
COMMENT ON COLUMN employees.user_id IS '綁定登入帳號 ID（邏輯關聯 users.id，1:1 唯一；允許為 NULL 以便先建檔再開通帳號）';
COMMENT ON COLUMN employees.department_id IS '所屬組織單位 ID（邏輯關聯 departments.id，員工目前歸屬之公司／處／組）';
COMMENT ON COLUMN employees.full_name IS '員工姓名';
COMMENT ON COLUMN employees.email IS '公司電子信箱（全表唯一，小寫正規化儲存）';
COMMENT ON COLUMN employees.phone IS '聯絡電話或分機';
COMMENT ON COLUMN employees.job_title IS '職稱顯示名稱（如老闆、副老闆、處長、組長、組員；僅供顯示，不決定系統權限）';
COMMENT ON COLUMN employees.employment_status IS '在職狀態：ACTIVE 在職、ON_LEAVE 留職停薪、RESIGNED 離職';
COMMENT ON COLUMN employees.hire_date IS '到職日期';
COMMENT ON COLUMN employees.resign_date IS '離職日期（在職或留職停薪時為 NULL，離職時須大於或等於到職日期）';
COMMENT ON COLUMN employees.version IS '樂觀鎖版本號（防止多人同時編輯員工主檔造成靜默覆蓋）';
COMMENT ON COLUMN employees.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN employees.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN employees.created_by IS '建立者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';
COMMENT ON COLUMN employees.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';

-- =============================================================================
-- 2. department_managers（組織單位多主管關聯表）
-- =============================================================================
CREATE TABLE department_managers (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    department_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    manager_type VARCHAR(32) NOT NULL DEFAULT 'PRIMARY',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_department_managers PRIMARY KEY (id),
    CONSTRAINT uk_department_managers_dept_emp UNIQUE (department_id, employee_id),
    CONSTRAINT chk_department_managers_type CHECK (manager_type IN ('PRIMARY', 'DEPUTY'))
);

CREATE INDEX idx_department_managers_department_id ON department_managers (department_id);
CREATE INDEX idx_department_managers_employee_id ON department_managers (employee_id);

COMMENT ON TABLE department_managers IS '組織單位多主管關聯表（支援同單位多位正／副主管及跨單位兼任，取代單一 manager_id）';
COMMENT ON COLUMN department_managers.id IS '關聯紀錄主鍵 ID';
COMMENT ON COLUMN department_managers.department_id IS '管轄組織單位 ID（邏輯關聯 departments.id）';
COMMENT ON COLUMN department_managers.employee_id IS '擔任主管之員工 ID（邏輯關聯 employees.id）';
COMMENT ON COLUMN department_managers.manager_type IS '主管性質：PRIMARY 正主管、DEPUTY 副主管';
COMMENT ON COLUMN department_managers.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN department_managers.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN department_managers.created_by IS '建立者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';
COMMENT ON COLUMN department_managers.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';
