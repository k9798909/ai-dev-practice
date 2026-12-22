package com.staffhub.system.controller;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.system.dto.ParamOptionResponse;
import com.staffhub.system.service.SysParamService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 已登入通用系統參數字典查詢控制器（對應 Spec-005）。
 *
 * <p>所有已登入員工皆可呼叫，僅回傳 {@code enabled = true} 的非機密下拉字典項目；未登入回傳 {@code HTTP 401}。
 */
@Tag(name = "系統參數字典", description = "已登入通用下拉字典查詢")
@RestController
@RequestMapping("/api/params")
@RequiredArgsConstructor
public class SysParamController {

    private final SysParamService sysParamService;

    /**
     * 批次查詢指定群組代碼之啟用中字典項目（如 {@code /api/params?groups=employee_status,department_level}）。
     *
     * @param groups 群組代碼清單（支援逗號分隔）
     * @return 依群組代碼分組之選項 Map
     */
    @GetMapping
    public ApiResponse<Map<String, List<ParamOptionResponse>>> getOptions(
            @RequestParam(name = "groups", required = false) List<String> groups) {
        return ApiResponse.ok(sysParamService.getOptionsByGroups(groups));
    }
}
