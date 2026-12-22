-- V12：建立站內通知資料表 notifications（對應 Spec-011 與 ADR-006）
-- 遵循無物理外鍵規範（ADR-004）：recipient_user_id 為邏輯關聯並建索引；全系統統一 TIMESTAMP（Asia/Taipei）。

CREATE TABLE notifications (
    id                BIGINT GENERATED ALWAYS AS IDENTITY,
    recipient_user_id BIGINT       NOT NULL,
    category          VARCHAR(32)  NOT NULL,
    level             VARCHAR(16)  NOT NULL,
    title             VARCHAR(120) NOT NULL,
    content           VARCHAR(500) NOT NULL,
    target_route      VARCHAR(255),
    source_type       VARCHAR(64),
    source_id         BIGINT,
    read_at           TIMESTAMP,
    resolved_at       TIMESTAMP,
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT chk_notifications_category CHECK (category IN ('LEAVE', 'SYSTEM')),
    CONSTRAINT chk_notifications_level CHECK (level IN ('ACTION', 'INFO'))
);

-- 頂欄未讀數、登入摘要與個人分頁列表查詢
CREATE INDEX idx_notifications_recipient_unread_created
    ON notifications (recipient_user_id, read_at, created_at DESC);

-- 依來源單據自動結案（resolveBySource）
CREATE INDEX idx_notifications_source_unresolved
    ON notifications (source_type, source_id)
    WHERE resolved_at IS NULL AND level = 'ACTION';

COMMENT ON TABLE notifications IS '站內通知主表（DB 持久化作為唯一事實來源，搭配 AFTER_COMMIT SSE 即時推播）';
COMMENT ON COLUMN notifications.id IS '通知技術主鍵 ID';
COMMENT ON COLUMN notifications.recipient_user_id IS '接收者帳號 ID（邏輯關聯 users.id）';
COMMENT ON COLUMN notifications.category IS '通知模組分類：LEAVE（請假）、SYSTEM（系統保留）';
COMMENT ON COLUMN notifications.level IS '通知層級：ACTION（需處理待辦）、INFO（一般結果通知）';
COMMENT ON COLUMN notifications.title IS '通知標題';
COMMENT ON COLUMN notifications.content IS '通知內文摘要';
COMMENT ON COLUMN notifications.target_route IS '前端點擊跳轉路由（如 /leaves/approvals、/leaves/{id}）';
COMMENT ON COLUMN notifications.source_type IS '來源單據類型（如 LEAVE_REQUEST）';
COMMENT ON COLUMN notifications.source_id IS '來源單據 ID（供 resolveBySource 自動結案）';
COMMENT ON COLUMN notifications.read_at IS '已讀時間（台灣時間 Asia/Taipei，NULL 表示未讀）';
COMMENT ON COLUMN notifications.resolved_at IS '待辦結案時間（台灣時間 Asia/Taipei，ACTION 來源離開待辦時自動填入）';
COMMENT ON COLUMN notifications.created_at IS '通知建立時間（台灣時間 Asia/Taipei）';
