-- V3：建立組織部門樹核心表 departments（對應 Spec-003、DATABASE.md 與 ADR-004）
-- 遵循無物理外鍵規範：邏輯關聯鍵 parent_id 建立索引並於欄位註解標明參照目標。
-- department_managers 關聯表因依賴 employees.id，延後至 Spec-004 後另行建立。

-- =============================================================================
-- 1. departments（企業階層組織單位：公司 → 處 → 組）
-- =============================================================================
CREATE TABLE departments (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(100) NOT NULL,
    unit_type VARCHAR(32) NOT NULL,
    parent_id BIGINT,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by BIGINT,
    updated_by BIGINT,
    CONSTRAINT pk_departments PRIMARY KEY (id),
    CONSTRAINT uk_departments_code UNIQUE (code),
    CONSTRAINT chk_departments_unit_type CHECK (unit_type IN ('COMPANY', 'DIVISION', 'TEAM')),
    CONSTRAINT chk_departments_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX idx_departments_parent_id ON departments (parent_id);
CREATE INDEX idx_departments_status ON departments (status);

COMMENT ON TABLE departments IS '企業階層組織單位主表（公司 COMPANY → 處 DIVISION → 組 TEAM，僅以 parent_id 為唯一階層真相）';
COMMENT ON COLUMN departments.id IS '組織單位技術主鍵 ID';
COMMENT ON COLUMN departments.code IS '組織代碼（全表唯一，大寫英數、連字號與底線，如 HQ、HR-DIV、HR-REC）';
COMMENT ON COLUMN departments.name IS '組織單位名稱（如總公司、人資處、招募組）';
COMMENT ON COLUMN departments.unit_type IS '組織層級：COMPANY 公司、DIVISION 處、TEAM 組（建立後不可變更）';
COMMENT ON COLUMN departments.parent_id IS '上層組織單位 ID（邏輯關聯 departments.id；COMPANY 為 NULL，DIVISION 指 COMPANY，TEAM 指 DIVISION）';
COMMENT ON COLUMN departments.status IS '組織狀態：ACTIVE 運作中、INACTIVE 停用／裁撤（取代物理刪除）';
COMMENT ON COLUMN departments.version IS '樂觀鎖版本號（防止多人同時調整組織資料造成靜默覆蓋）';
COMMENT ON COLUMN departments.created_at IS '資料建立時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN departments.updated_at IS '最後修改時間（台灣時間 Asia/Taipei）';
COMMENT ON COLUMN departments.created_by IS '建立者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';
COMMENT ON COLUMN departments.updated_by IS '最後修改者帳號 ID（邏輯關聯 users.id，系統初始化可為 NULL）';
