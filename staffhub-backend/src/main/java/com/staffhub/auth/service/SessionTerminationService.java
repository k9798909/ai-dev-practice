package com.staffhub.auth.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Map;

/**
 * 強制終止使用者全部活躍 Session 的共用安全服務（遵循 ADR-002）。
 *
 * <p>統一透過 Spring Session {@link FindByIndexNameSessionRepository} 依 {@code principalName} 查詢並刪除，
 * 嚴禁直接手寫 SQL 操作 {@code SPRING_SESSION} 資料表，保留日後無痛切換 Redis 儲存之彈性。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionTerminationService {

    private final FindByIndexNameSessionRepository<? extends Session> sessionRepository;

    /**
     * 依登入帳號立即刪除該帳號於所有裝置與節點上的活躍 Session。
     *
     * @param username 目標登入帳號名稱（空白時直接略過並回傳 {@code 0}）
     * @return 實際清除的 Session 筆數
     */
    public int invalidateAllSessions(String username) {
        if (StringUtils.isBlank(username)) {
            return 0;
        }
        String normalizedUsername = username.trim().toLowerCase(Locale.ROOT);
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(normalizedUsername);
        for (String sessionId : sessions.keySet()) {
            sessionRepository.deleteById(sessionId);
        }
        log.info("Terminated {} active session(s) for username={}", sessions.size(), normalizedUsername);
        return sessions.size();
    }

    /**
     * 依登入帳號清除該帳號於其他裝置的活躍 Session，保留指定之目前 Session。
     *
     * @param username         目標登入帳號名稱（空白時直接略過並回傳 {@code 0}）
     * @param currentSessionId 要保留的目前 Session ID（可為 {@code null}）
     * @return 實際清除的 Session 筆數
     */
    public int invalidateOtherSessions(String username, String currentSessionId) {
        if (StringUtils.isBlank(username)) {
            return 0;
        }
        String normalizedUsername = username.trim().toLowerCase(Locale.ROOT);
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(normalizedUsername);
        int revoked = 0;
        for (String sessionId : sessions.keySet()) {
            if (currentSessionId != null && currentSessionId.equals(sessionId)) {
                continue;
            }
            sessionRepository.deleteById(sessionId);
            revoked++;
        }
        log.info("Terminated {} other session(s) for username={}", revoked, normalizedUsername);
        return revoked;
    }
}
