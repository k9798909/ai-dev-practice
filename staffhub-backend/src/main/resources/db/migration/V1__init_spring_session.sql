-- V1：收編 Spring Session JDBC 官方 PostgreSQL 資料表與索引（對應 ADR-002 與 ADR-004）
-- 注意：此兩張表由 Spring Session JDBC 框架直接管理，業務程式碼禁止手寫 SQL 讀寫。

CREATE TABLE spring_session (
    primary_id CHAR(36) NOT NULL,
    session_id CHAR(36) NOT NULL,
    creation_time BIGINT NOT NULL,
    last_access_time BIGINT NOT NULL,
    max_inactive_interval INT NOT NULL,
    expiry_time BIGINT NOT NULL,
    principal_name VARCHAR(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);

CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

COMMENT ON TABLE spring_session IS 'Spring Session JDBC 使用者 Session 主表（由框架管理，禁止業務 SQL 直接讀寫）';
COMMENT ON COLUMN spring_session.primary_id IS 'Spring Session 內部主鍵（UUID 字串）';
COMMENT ON COLUMN spring_session.session_id IS '對應瀏覽器 STAFFHUB_SESSION Cookie 之 Session 識別碼';
COMMENT ON COLUMN spring_session.creation_time IS 'Session 建立時間戳（epoch 毫秒）';
COMMENT ON COLUMN spring_session.last_access_time IS 'Session 最後存取時間戳（epoch 毫秒，供滑動逾時續期使用）';
COMMENT ON COLUMN spring_session.max_inactive_interval IS '最大閒置逾時秒數（預設 1800 秒）';
COMMENT ON COLUMN spring_session.expiry_time IS 'Session 到期時間戳（epoch 毫秒，供背景清理使用）';
COMMENT ON COLUMN spring_session.principal_name IS '登入帳號名稱（供依帳號批次踢除活躍 Session 使用）';

CREATE TABLE spring_session_attributes (
    session_primary_id CHAR(36) NOT NULL,
    attribute_name VARCHAR(200) NOT NULL,
    attribute_bytes BYTEA NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES spring_session (primary_id) ON DELETE CASCADE
);

COMMENT ON TABLE spring_session_attributes IS 'Spring Session JDBC 屬性序列化儲存表（官方結構採 ON DELETE CASCADE）';
COMMENT ON COLUMN spring_session_attributes.session_primary_id IS '關聯 spring_session.primary_id 之內部主鍵';
COMMENT ON COLUMN spring_session_attributes.attribute_name IS 'Session 屬性鍵名（如 SPRING_SECURITY_CONTEXT）';
COMMENT ON COLUMN spring_session_attributes.attribute_bytes IS '序列化後的屬性位元組資料';
