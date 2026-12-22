package com.staffhub.audit.service;

import com.staffhub.audit.converter.AuditLogConverter;
import com.staffhub.audit.dto.AuditFieldChange;
import com.staffhub.audit.dto.AuditLogDetailResponse;
import com.staffhub.audit.dto.AuditLogListItemResponse;
import com.staffhub.audit.dto.AuditLogQueryRequest;
import com.staffhub.audit.entity.AuditLogDetailRecord;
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
import org.apache.commons.lang3.StringUtils;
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
import java.util.Map;

/**
 * 操作稽核日誌核心服務（對應 Spec-007 與 V10 {@code audit_log_details} 明細表）。
 *
 * <p>寫入採 {@link Propagation#REQUIRED} 加入業務交易：業務成功則稽核主紀錄與欄位明細一併寫入，
 * 業務拋例外回滾則同步回滾，絕不產生「假成功」紀錄。
 * 所有快照在寫入前皆強制經由 {@link AuditDataSanitizer} 脫敏。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private static final String SYSTEM_ACTOR_USERNAME = "system";

    private final AuditLogMapper auditLogMapper;
    private final AuditLogConverter auditLogConverter;
    private final JsonMapper jsonMapper;

    /**
     * 在當前業務交易中寫入一筆已脫敏的操作稽核紀錄（自動從安全上下文與請求上下文補齊操作者與 IP）。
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
     * 在當前業務交易中寫入一筆已脫敏的操作稽核紀錄，並同步展開 {@code audit_log_details} 欄位變更明細。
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
        String traceId = StringUtils.defaultIfBlank(TraceIdContext.current(), TraceIdContext.generate());

        Map<String, String> whitelistLabels = AuditFieldLabelResolver.extractAnnotatedFields(beforeData, afterData);
        Object beforeSanitized = sanitizeObject(beforeData);
        Object afterSanitized = sanitizeObject(afterData);

        AuditLogRecord record = AuditLogRecord.builder()
                .traceId(traceId)
                .actorUserId(actor.userId())
                .actorUsername(actor.username())
                .module(module.name())
                .action(action.name())
                .targetType(targetType)
                .targetId(targetId == null ? "" : String.valueOf(targetId))
                .targetLabel(truncateLabel(targetLabel))
                .beforeData(serializeObject(beforeSanitized))
                .afterData(serializeObject(afterSanitized))
                .ipAddress(resolveClientIp())
                .build();

        auditLogMapper.insert(record);

        List<AuditFieldChange> changes =
                AuditDiffResolver.resolveChangedFields(beforeSanitized, afterSanitized, whitelistLabels);
        if (!changes.isEmpty() && record.getId() != null) {
            List<AuditLogDetailRecord> details = changes.stream()
                    .map(change -> AuditLogDetailRecord.builder()
                            .auditLogId(record.getId())
                            .fieldName(truncateFieldName(change.field()))
                            .fieldLabel(truncateFieldLabel(change.label()))
                            .beforeValue(stringifyDetailValue(change.before()))
                            .afterValue(stringifyDetailValue(change.after()))
                            .build())
                    .toList();
            auditLogMapper.insertDetails(details);
        }
    }

    /**
     * 分頁查詢稽核日誌摘要清單（排序固定為 {@code created_at DESC, id DESC}）。
     */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogListItemResponse> listLogs(AuditLogQueryRequest query) {
        int page = query.resolvedPage();
        int size = query.resolvedSize();
        int offset = (page - 1) * size;

        String module = StringUtils.trimToNull(query.module());
        String action = StringUtils.trimToNull(query.action());
        String targetType = StringUtils.trimToNull(query.targetType());
        String targetId = StringUtils.trimToNull(query.targetId());
        String actorUsername = StringUtils.trimToNull(query.actorUsername());
        String traceId = StringUtils.trimToNull(query.traceId());
        String fieldName = StringUtils.trimToNull(query.fieldName());

        long total = auditLogMapper.countByFilter(
                module, action, targetType, targetId, actorUsername, traceId, fieldName, query.from(), query.to());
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
                        fieldName,
                        query.from(),
                        query.to(),
                        size,
                        offset)
                .stream()
                .map(auditLogConverter::toListItem)
                .toList();
        return PageResponse.of(items, page, size, total);
    }

    /**
     * 查詢單筆稽核日誌詳情，優先讀取 {@code audit_log_details} 明細表（含中文標籤快照）；
     * 若為舊版無明細列紀錄，自動回退比對 JSONB 快照並套用欄位中文對照。
     */
    @Transactional(readOnly = true)
    public AuditLogDetailResponse getLogById(Long id) {
        AuditLogRecord record = auditLogMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此稽核日誌紀錄"));

        Object beforeObj = AuditDataSanitizer.sanitize(deserializeJson(record.getBeforeData()));
        Object afterObj = AuditDataSanitizer.sanitize(deserializeJson(record.getAfterData()));

        List<AuditLogDetailRecord> detailRecords = auditLogMapper.findDetailsByAuditLogId(id);
        List<AuditFieldChange> changedFields;
        if (!detailRecords.isEmpty()) {
            changedFields = detailRecords.stream()
                    .map(d -> new AuditFieldChange(d.getFieldName(), d.getFieldLabel(), d.getBeforeValue(), d.getAfterValue()))
                    .toList();
        } else {
            changedFields = AuditDiffResolver.resolveChangedFields(beforeObj, afterObj);
        }

        return new AuditLogDetailResponse(
                record.getId(),
                record.getTraceId(),
                record.getActorUserId(),
                record.getActorUsername(),
                record.getModule(),
                AuditModule.labelOf(record.getModule()),
                record.getAction(),
                AuditAction.labelOf(record.getAction()),
                record.getTargetType(),
                record.getTargetId(),
                record.getTargetLabel(),
                record.getIpAddress(),
                record.getCreatedAt(),
                beforeObj,
                afterObj,
                changedFields);
    }

    private Object sanitizeObject(Object raw) {
        if (raw == null) {
            return null;
        }
        Object tree = jsonMapper.convertValue(raw, Object.class);
        return AuditDataSanitizer.sanitize(tree);
    }

    private String serializeObject(Object sanitized) {
        if (sanitized == null) {
            return null;
        }
        return jsonMapper.writeValueAsString(sanitized);
    }

    private String stringifyDetailValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String str) {
            return str;
        }
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        return jsonMapper.writeValueAsString(value);
    }

    private Object deserializeJson(String json) {
        if (StringUtils.isBlank(json)) {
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
            return StringUtils.trimToNull(remoteAddr);
        }
        return null;
    }

    private static String truncateLabel(String label) {
        if (label == null) {
            return null;
        }
        return label.length() <= 160 ? label : label.substring(0, 160);
    }

    private static String truncateFieldName(String fieldName) {
        if (fieldName == null) {
            return "";
        }
        return fieldName.length() <= 64 ? fieldName : fieldName.substring(0, 64);
    }

    private static String truncateFieldLabel(String fieldLabel) {
        if (fieldLabel == null) {
            return "";
        }
        return fieldLabel.length() <= 100 ? fieldLabel : fieldLabel.substring(0, 100);
    }

    private record ActorSnapshot(Long userId, String username) {
    }
}
