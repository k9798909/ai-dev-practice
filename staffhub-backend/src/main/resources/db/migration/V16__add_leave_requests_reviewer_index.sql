-- V16：補齊 leave_requests.reviewer_employee_id 索引（遵循 ADR-004 邏輯關聯鍵必建索引規範）

CREATE INDEX IF NOT EXISTS idx_leave_requests_reviewer_employee_id
    ON leave_requests (reviewer_employee_id);

COMMENT ON INDEX idx_leave_requests_reviewer_employee_id IS '簽核主管員工 ID 索引（加速主管歷史簽核紀錄查詢與稽核）';
