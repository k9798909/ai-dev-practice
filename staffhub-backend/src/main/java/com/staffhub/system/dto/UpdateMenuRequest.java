package com.staffhub.system.dto;

import com.staffhub.system.enums.MenuType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 編輯動態選單節點請求 DTO（含樂觀鎖版本號，對應 {@code PUT /api/admin/menus/{id}}）。
 */
public record UpdateMenuRequest(
        Long parentId,
        @NotBlank(message = "選單代碼不可為空")
        @Pattern(regexp = "^[a-z0-9][a-z0-9_-]{1,63}$", message = "選單代碼僅允許小寫英數字、底線與連字號（長度 2～64）")
        String code,
        @NotBlank(message = "選單標題不可為空")
        @Size(max = 64, message = "選單標題不可超過 64 字元")
        String title,
        @NotNull(message = "請選擇節點類型")
        MenuType menuType,
        @Size(max = 160, message = "路由路徑不可超過 160 字元")
        String path,
        @Size(max = 64, message = "圖示鍵名不可超過 64 字元")
        String iconKey,
        @Size(max = 255, message = "權限碼不可超過 255 字元")
        String requiredAnyPermissions,
        @Min(value = 0, message = "排序值不可小於 0")
        @Max(value = 9999, message = "排序值不可大於 9999")
        Integer sortOrder,
        @NotNull(message = "請指定顯示狀態")
        Boolean visible,
        @NotNull(message = "請指定啟用狀態")
        Boolean enabled,
        @NotNull(message = "缺少樂觀鎖版本號")
        Integer version) {}
