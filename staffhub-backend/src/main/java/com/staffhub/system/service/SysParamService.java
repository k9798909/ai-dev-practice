package com.staffhub.system.service;

import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.system.dto.AdminSysParamQueryRequest;
import com.staffhub.system.dto.CreateSysParamRequest;
import com.staffhub.system.dto.ParamOptionResponse;
import com.staffhub.system.dto.SysParamResponse;
import com.staffhub.system.dto.UpdateSysParamRequest;
import com.staffhub.system.dto.UpdateSysParamStatusRequest;
import com.staffhub.system.entity.SysParamRecord;
import com.staffhub.system.mapper.SysParamMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 系統參數與字典維護業務服務（對應 Spec-005）。
 *
 * <p>核心保護規則：
 * <ul>
 *   <li>透過 API 新增之參數強制 {@code is_system = FALSE}。</li>
 *   <li>{@code is_system = TRUE} 之核心參數僅允許修改 {@code param_label}、{@code sort_order}、{@code description}，
 *       禁止更改 {@code group_code}／{@code param_key}、停用或刪除。</li>
 *   <li>更新與啟停切換強制比對樂觀鎖 {@code version}，版本不符一律拋出 {@link BusinessException}（{@code "03"}）。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class SysParamService {

    private static final String OPTIMISTIC_LOCK_CONFLICT_MESSAGE = "資料已被其他使用者修改，請重新整理後再試";

    private final SysParamMapper sysParamMapper;
    private final AuditLogService auditLogService;

    /**
     * 依多個群組代碼查詢啟用中之字典選項（供前端下拉與標籤快取共用）。
     *
     * @param rawGroups 原始群組代碼清單（可包含逗號分隔字串或空白）
     * @return 依群組代碼分組之啟用選項 Map（無符合資料之群組回傳空清單）
     */
    @Transactional(readOnly = true)
    public Map<String, List<ParamOptionResponse>> getOptionsByGroups(List<String> rawGroups) {
        if (rawGroups == null || rawGroups.isEmpty()) {
            return Map.of();
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String item : rawGroups) {
            if (item == null || item.isBlank()) {
                continue;
            }
            for (String token : item.split(",")) {
                String trimmed = token.trim();
                if (!trimmed.isEmpty()) {
                    normalized.add(trimmed);
                }
            }
        }
        if (normalized.isEmpty()) {
            return Map.of();
        }

        Map<String, List<ParamOptionResponse>> result = new LinkedHashMap<>();
        for (String group : normalized) {
            result.put(group, new ArrayList<>());
        }
        List<SysParamRecord> records = sysParamMapper.findEnabledByGroupCodes(List.copyOf(normalized));
        for (SysParamRecord record : records) {
            result.computeIfAbsent(record.getGroupCode(), key -> new ArrayList<>())
                    .add(new ParamOptionResponse(
                            record.getParamKey(),
                            record.getParamLabel(),
                            record.getSortOrder() == null ? 0 : record.getSortOrder()));
        }
        return result;
    }

    /**
     * 分頁查詢全系統參數（含已停用與系統保護項目，供管理頁使用）。
     *
     * @param query 查詢與分頁條件
     * @return 分頁系統參數清單
     */
    @Transactional(readOnly = true)
    public PageResponse<SysParamResponse> listAdminParams(AdminSysParamQueryRequest query) {
        int page = query.resolvedPage();
        int size = query.resolvedSize();
        int offset = (page - 1) * size;

        String groupCode = normalizeBlankToNull(query.groupCode());
        String keyword = normalizeBlankToNull(query.keyword());

        long total = sysParamMapper.countAdminList(groupCode, keyword, query.enabled());
        if (total == 0L) {
            return PageResponse.empty(page, size);
        }
        List<SysParamResponse> items = sysParamMapper
                .findAdminList(groupCode, keyword, query.enabled(), offset, size)
                .stream()
                .map(SysParamResponse::from)
                .toList();
        return PageResponse.of(items, page, size, total);
    }

    /**
     * 查詢全系統目前所有不重複的 {@code group_code} 清單。
     *
     * @return 群組代碼升冪清單
     */
    @Transactional(readOnly = true)
    public List<String> listGroupCodes() {
        return sysParamMapper.findAllGroupCodes();
    }

    /**
     * 新增自訂系統參數（後端強制 {@code is_system = FALSE}、{@code enabled = TRUE}）。
     *
     * @param request    新增請求 DTO
     * @param operatorId 操作者帳號 ID
     * @return 新增後之參數回應 DTO
     */
    @Transactional
    public SysParamResponse createParam(CreateSysParamRequest request, Long operatorId) {
        String groupCode = request.groupCode().trim();
        String paramKey = request.paramKey().trim();
        String paramLabel = request.paramLabel().trim();
        String description = normalizeBlankToNull(request.description());
        int sortOrder = request.sortOrder() == null ? 0 : request.sortOrder();

        if (sysParamMapper.findByGroupAndKey(groupCode, paramKey).isPresent()) {
            throw new BusinessException("同群組下已存在相同的參數鍵值：" + groupCode + " / " + paramKey);
        }

        SysParamRecord record = SysParamRecord.builder()
                .groupCode(groupCode)
                .paramKey(paramKey)
                .paramLabel(paramLabel)
                .sortOrder(sortOrder)
                .enabled(Boolean.TRUE)
                .isSystem(Boolean.FALSE)
                .description(description)
                .version(0)
                .createdBy(operatorId)
                .updatedBy(operatorId)
                .build();
        try {
            sysParamMapper.insert(record);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("同群組下已存在相同的參數鍵值：" + groupCode + " / " + paramKey);
        }

        SysParamRecord saved = sysParamMapper
                .findById(record.getId())
                .orElseThrow(() -> new BusinessException("新增系統參數後讀取失敗"));
        auditLogService.record(
                AuditModule.SYS_PARAM,
                AuditAction.CREATE,
                "SYS_PARAM",
                saved.getId(),
                saved.getGroupCode() + ":" + saved.getParamKey(),
                null,
                snapshotParam(saved),
                operatorId);
        return SysParamResponse.from(saved);
    }

    /**
     * 編輯系統參數（含樂觀鎖與 {@code is_system} 防改鍵值保護）。
     *
     * @param id         參數主鍵 ID
     * @param request    編輯請求 DTO
     * @param operatorId 操作者帳號 ID
     * @return 更新後之參數回應 DTO
     */
    @Transactional
    public SysParamResponse updateParam(Long id, UpdateSysParamRequest request, Long operatorId) {
        SysParamRecord existing = sysParamMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此系統參數"));

        String targetGroup = request.groupCode().trim();
        String targetKey = request.paramKey().trim();
        String targetLabel = request.paramLabel().trim();
        String targetDescription = normalizeBlankToNull(request.description());
        int targetSortOrder = request.sortOrder() == null ? 0 : request.sortOrder();

        if (Boolean.TRUE.equals(existing.getIsSystem())
                && (!existing.getGroupCode().equals(targetGroup) || !existing.getParamKey().equals(targetKey))) {
            throw new BusinessException("系統核心參數不可修改群組代碼或參數鍵值");
        }

        boolean keyChanged = !existing.getGroupCode().equals(targetGroup)
                || !existing.getParamKey().equals(targetKey);
        if (keyChanged) {
            Optional<SysParamRecord> duplicate = sysParamMapper.findByGroupAndKey(targetGroup, targetKey);
            if (duplicate.isPresent() && !duplicate.get().getId().equals(id)) {
                throw new BusinessException("同群組下已存在相同的參數鍵值：" + targetGroup + " / " + targetKey);
            }
        }

        SysParamRecord toUpdate = SysParamRecord.builder()
                .id(id)
                .groupCode(targetGroup)
                .paramKey(targetKey)
                .paramLabel(targetLabel)
                .sortOrder(targetSortOrder)
                .description(targetDescription)
                .version(request.version())
                .updatedBy(operatorId)
                .build();

        int updated;
        try {
            updated = sysParamMapper.updateWithVersion(toUpdate);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("同群組下已存在相同的參數鍵值：" + targetGroup + " / " + targetKey);
        }
        if (updated == 0) {
            throw new BusinessException(OPTIMISTIC_LOCK_CONFLICT_MESSAGE);
        }

        SysParamRecord saved = sysParamMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此系統參數"));
        auditLogService.record(
                AuditModule.SYS_PARAM,
                AuditAction.UPDATE,
                "SYS_PARAM",
                saved.getId(),
                saved.getGroupCode() + ":" + saved.getParamKey(),
                snapshotParam(existing),
                snapshotParam(saved),
                operatorId);
        return SysParamResponse.from(saved);
    }

    /**
     * 切換系統參數啟用狀態（{@code is_system = TRUE} 禁止停用，且須符合樂觀鎖 {@code version}）。
     *
     * @param id         參數主鍵 ID
     * @param request    啟停請求 DTO
     * @param operatorId 操作者帳號 ID
     * @return 更新後之參數回應 DTO
     */
    @Transactional
    public SysParamResponse updateStatus(Long id, UpdateSysParamStatusRequest request, Long operatorId) {
        SysParamRecord existing = sysParamMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此系統參數"));

        boolean targetEnabled = Boolean.TRUE.equals(request.enabled());
        if (Boolean.TRUE.equals(existing.getIsSystem()) && !targetEnabled) {
            throw new BusinessException("系統核心參數禁止停用");
        }

        int updated = sysParamMapper.updateStatusWithVersion(id, targetEnabled, request.version(), operatorId);
        if (updated == 0) {
            throw new BusinessException(OPTIMISTIC_LOCK_CONFLICT_MESSAGE);
        }

        SysParamRecord saved = sysParamMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此系統參數"));
        auditLogService.record(
                AuditModule.SYS_PARAM,
                AuditAction.STATUS_CHANGE,
                "SYS_PARAM",
                saved.getId(),
                saved.getGroupCode() + ":" + saved.getParamKey(),
                snapshotParam(existing),
                snapshotParam(saved),
                operatorId);
        return SysParamResponse.from(saved);
    }

    /**
     * 刪除自訂系統參數（{@code is_system = TRUE} 禁止刪除）。
     *
     * @param id 參數主鍵 ID
     */
    @Transactional
    public void deleteParam(Long id) {
        SysParamRecord existing = sysParamMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此系統參數"));

        if (Boolean.TRUE.equals(existing.getIsSystem())) {
            throw new BusinessException("系統核心參數禁止刪除");
        }

        int deleted = sysParamMapper.deleteNonSystemById(id);
        if (deleted == 0) {
            throw new BusinessException("無法刪除此參數，請重新整理後再試");
        }
        auditLogService.record(
                AuditModule.SYS_PARAM,
                AuditAction.DELETE,
                "SYS_PARAM",
                existing.getId(),
                existing.getGroupCode() + ":" + existing.getParamKey(),
                snapshotParam(existing),
                null);
    }

    private static Map<String, Object> snapshotParam(SysParamRecord record) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("groupCode", record.getGroupCode());
        map.put("paramKey", record.getParamKey());
        map.put("paramLabel", record.getParamLabel());
        map.put("sortOrder", record.getSortOrder());
        map.put("enabled", record.getEnabled());
        map.put("isSystem", record.getIsSystem());
        map.put("description", record.getDescription());
        return map;
    }

    private static String normalizeBlankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
