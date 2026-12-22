package com.staffhub.audit.service;

import com.staffhub.audit.dto.AuditFieldChange;
import com.staffhub.audit.dto.AuditLogDetailResponse;
import com.staffhub.audit.dto.AuditLogListItemResponse;
import com.staffhub.audit.dto.AuditLogQueryRequest;
import com.staffhub.audit.entity.AuditLogRecord;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.mapper.AuditLogMapper;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.common.web.TraceIdContext;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/**
 * 操作稽核日誌核心服務（對應 Spec-007）。
 *
 * <p>寫入採 {@link Propagation#REQUIRED} 加入業務交易：業務成功則稽核紀錄一併寫入，
 * 業務拋例外回滾則稽核紀錄同步回滾，絕不產生「假成功」紀錄。
 * 所有快照在寫入前皆強制經由 {@link AuditDataSanitizer} 脫敏。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final String SYSTEM_ACTOR_USERNAME = "system";

    private final AuditLogMapper auditLogMapper;
    private final JsonMapper jsonMapper;

    /**
     * 在當前業務交易中寫入一筆已脫敏的操作稽核紀錄（自動從安全上下文與請求上下文補齊操作者與 IP）。
     *
     * @param module      業務模組代碼
     * @param action      操作動作代碼
     * @param targetType  目標實體類型
     * @param targetId    目標實體識別碼
     * @param targetLabel 目標顯示名稱快照
     * @param beforeData  變更前快照（可為 {@code null}）
     * @param afterData   變更後快照（可為 {@code null}）
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(
            AuditModule module,
            AuditAction action,
            String targetType,
            Object targetId,
            String targetLabel,
            Object beforeData,
            Object afterData) {
        record(module, action, targetType, targetId, targetLabel, beforeData, afterData, null);
    }

    /**
     * 在當前業務交易中寫入一筆已脫敏的操作稽核紀錄（允許呼叫端顯式指定操作者帳號 ID）。
     *
     * @param module         業務模組代碼
     * @param action         操作動作代碼
     * @param targetType     目標實體類型
     * @param targetId       目標實體識別碼
     * @param targetLabel    目標顯示名稱快照
     * @param beforeData     變更前快照（可為 {@code null}）
     * @param afterData      變更後快照（可為 {@code null}）
     * @param explicitUserId 呼叫端顯式傳入的操作者帳號 ID（可為 {@code null}）
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(
            AuditModule module,
            AuditAction action,
            String targetType,
            Object targetId,
            String targetLabel,
            Object beforeData,
            Object afterData,
            Long explicitUserId) {
        ActorSnapshot actor = resolveActor(explicitUserId);
        String traceId = TraceIdContext.current();
        if (traceId == null || traceId.isBlank()) {
            traceId = TraceIdContext.generate();
        }

        AuditLogRecord record = AuditLogRecord.builder()
                .traceId(traceId)
                .actorUserId(actor.userId())
                .actorUsername(actor.username())
                .module(module.name())
                .action(action.name())
                .targetType(targetType)
                .targetId(targetId == null ? "" : String.valueOf(targetId))
                .targetLabel(truncateLabel(targetLabel))
                .beforeData(serializeSanitized(beforeData))
                .afterData(serializeSanitized(afterData))
                .ipAddress(resolveClientIp())
                .build();

        auditLogMapper.insert(record);
    }

    /**
     * 分頁查詢稽核日誌摘要清單（排序固定為 {@code created_at DESC, id DESC}）。
     *
     * @param query 查詢與分頁條件
     * @return 分頁摘要清單 DTO
     */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogListItemResponse> listLogs(AuditLogQueryRequest query) {
        int page = query.resolvedPage();
        int size = query.resolvedSize();
        int offset = (page - 1) * size;

        String module = normalizeBlank(query.module());
        String action = normalizeBlank(query.action());
        String targetType = normalizeBlank(query.targetType());
        String targetId = normalizeBlank(query.targetId());
        String actorUsername = normalizeBlank(query.actorUsername());
        String traceId = normalizeBlank(query.traceId());

        long total = auditLogMapper.countByFilter(
                module, action, targetType, targetId, actorUsername, traceId, query.from(), query.to());
        if (total == 0L) {
            return PageResponse.empty(page, size);
        }

        List<AuditLogListItemResponse> items = auditLogMapper
                .findPageByFilter(
                        module,
                        action,
                        targetType,
                        targetId,
                        actorUsername,
                        traceId,
                        query.from(),
                        query.to(),
                        size,
                        offset)
                .stream()
                .map(AuditLogService::toListItem)
                .toList();
        return PageResponse.of(items, page, size, total);
    }

    /**
     * 查詢單筆稽核日誌詳情，回傳已脫敏之變更前後快照與扁平差異清單。
     *
     * @param id 稽核日誌主鍵 ID
     * @return 詳情回應 DTO
     * @throws ResourceNotFoundException 查無該筆紀錄時拋出
     */
    @Transactional(readOnly = true)
    public AuditLogDetailResponse getLogById(Long id) {
        AuditLogRecord record = auditLogMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此稽核日誌紀錄"));

        Object beforeObj = AuditDataSanitizer.sanitize(deserializeJson(record.getBeforeData()));
        Object afterObj = AuditDataSanitizer.sanitize(deserializeJson(record.getAfterData()));
        List<AuditFieldChange> changedFields = AuditDiffResolver.resolveChangedFields(beforeObj, afterObj);

        return new AuditLogDetailResponse(
                record.getId(),
                record.getTraceId(),
                record.getActorUserId(),
                record.getActorUsername(),
                record.getModule(),
                record.getAction(),
                record.getTargetType(),
                record.getTargetId(),
                record.getTargetLabel(),
                record.getIpAddress(),
                record.getCreatedAt(),
                beforeObj,
                afterObj,
                changedFields);
    }

    private String serializeSanitized(Object raw) {
        if (raw == null) {
            return null;
        }
        Object tree = convertToGenericTree(raw);
        Object sanitized = AuditDataSanitizer.sanitize(tree);
        return jsonMapper.writeValueAsString(sanitized);
    }

    private Object convertToGenericTree(Object raw) {
        return jsonMapper.convertValue(raw, Object.class);
    }

    private Object deserializeJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return jsonMapper.readValue(json, Object.class);
        } catch (Exception ex) {
            log.warn("Failed to deserialize audit snapshot JSON: {}", ex.getMessage());
            return null;
        }
    }

    private ActorSnapshot resolveActor(Long explicitUserId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            Long userId = explicitUserId != null ? explicitUserId : principal.getUserId();
            return new ActorSnapshot(userId, principal.getUsername());
        }
        return new ActorSnapshot(explicitUserId, SYSTEM_ACTOR_USERNAME);
    }

    private String resolveClientIp() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            HttpServletRequest request = servletAttributes.getRequest();
            String remoteAddr = request.getRemoteAddr();
            return remoteAddr == null || remoteAddr.isBlank() ? null : remoteAddr;
        }
        return null;
    }

    private static AuditLogListItemResponse toListItem(AuditLogRecord record) {
        return new AuditLogListItemResponse(
                record.getId(),
                record.getTraceId(),
                record.getActorUserId(),
                record.getActorUsername(),
                record.getModule(),
                record.getAction(),
                record.getTargetType(),
                record.getTargetId(),
                record.getTargetLabel(),
                record.getIpAddress(),
                record.getCreatedAt());
    }

    private static String normalizeBlank(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String truncateLabel(String label) {
        if (label == null) {
            return null;
        }
        return label.length() <= 160 ? label : label.substring(0, 160);
    }

    private record ActorSnapshot(Long userId, String username) {
    }
}
