-- V10：建立操作稽核日誌欄位變更明細表 audit_log_details（一欄一列，支援欄位中文標籤快照與依欄位索引查詢）
-- 遵循無物理外鍵、嚴格 Append-only 與完整中文欄位註解規範（對應 ADR-004）。

CREATE TABLE audit_log_details (
    id BIGINT GENERATED ALWAYS AS IDENTITY,
    audit_log_id BIGINT NOT NULL,
    field_name VARCHAR(64) NOT NULL,
    field_label VARCHAR(100) NOT NULL,
    before_value TEXT,
    after_value TEXT,
    CONSTRAINT pk_audit_log_details PRIMARY KEY (id)
);

CREATE INDEX idx_audit_log_details_audit_log_id ON audit_log_details (audit_log_id, id);
CREATE INDEX idx_audit_log_details_field_name ON audit_log_details (field_name, audit_log_id DESC);

COMMENT ON TABLE audit_log_details IS '操作稽核日誌欄位變更明細表（一欄一列，嚴格 Append-only，配合 @AuditField 白名單反射寫入）';
COMMENT ON COLUMN audit_log_details.id IS '稽核明細技術主鍵 ID';
COMMENT ON COLUMN audit_log_details.audit_log_id IS '所屬稽核日誌 ID（邏輯關聯 audit_logs.id，無物理外鍵）';
COMMENT ON COLUMN audit_log_details.field_name IS '變更欄位英文鍵名（如 jobTitle、status、roles）';
COMMENT ON COLUMN audit_log_details.field_label IS '變更欄位中文顯示名稱快照（如 職稱、狀態、角色）';
COMMENT ON COLUMN audit_log_details.before_value IS '變更前脫敏字串化值（新增時為 NULL）';
COMMENT ON COLUMN audit_log_details.after_value IS '變更後脫敏字串化值（刪除時為 NULL）';
