-- Spec-008: 帳號安全基線（強制改密、最後改密時間、登入失敗計數與暫時鎖定）
ALTER TABLE users
    ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN password_changed_at TIMESTAMP NULL,
    ADD COLUMN failed_login_count INT NOT NULL DEFAULT 0,
    ADD COLUMN locked_until TIMESTAMP NULL;

COMMENT ON COLUMN users.must_change_password IS '下次登入是否必須先修改密碼（開通／重設密碼後設為 TRUE）';
COMMENT ON COLUMN users.password_changed_at IS '最後一次修改密碼時間（Asia/Taipei）';
COMMENT ON COLUMN users.failed_login_count IS '連續登入密碼錯誤次數（成功登入／解鎖／重設密碼後歸零）';
COMMENT ON COLUMN users.locked_until IS '自動暫時鎖定截止時間（到期自動恢復，不覆寫 users.status）';
