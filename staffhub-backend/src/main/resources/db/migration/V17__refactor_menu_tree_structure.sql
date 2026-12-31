-- V17：重構側邊欄選單樹結構，明確區分「表單中心（自助＋簽核）」與「人事管理（HR 查詢／額度／月報）」
-- 遵循無物理外鍵與樂觀鎖版本遞增規範，並保留既有點位代碼與權限碼以維持路由與既有權限相容。

-- =============================================================================
-- 1. 將原 leave-group（請假管理）調整為 forms-group（表單中心），為第二張表單預留結構
-- =============================================================================
UPDATE sys_menus
SET code = 'forms-group',
    title = '表單中心',
    icon_key = 'Document',
    sort_order = 25,
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE code = 'leave-group'
  AND NOT EXISTS (SELECT 1 FROM sys_menus WHERE code = 'forms-group');

-- =============================================================================
-- 2. 收斂表單中心子選單排序（員工自助與主管簽核）
-- =============================================================================
UPDATE sys_menus
SET parent_id = (SELECT id FROM sys_menus WHERE code = 'forms-group'),
    sort_order = CASE code
        WHEN 'my-leaves' THEN 10
        WHEN 'my-leave-balances' THEN 20
        WHEN 'leave-approvals' THEN 30
        ELSE sort_order
    END,
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE code IN ('my-leaves', 'my-leave-balances', 'leave-approvals')
  AND EXISTS (SELECT 1 FROM sys_menus WHERE code = 'forms-group');

-- =============================================================================
-- 3. 將 HR 請假管理功能（假單查詢、假別額度管理、請假月報）移入 hr-group（人事管理）
-- =============================================================================
UPDATE sys_menus
SET parent_id = (SELECT id FROM sys_menus WHERE code = 'hr-group'),
    sort_order = CASE code
        WHEN 'hr-leaves' THEN 30
        WHEN 'hr-leave-balances' THEN 40
        WHEN 'hr-leave-monthly-report' THEN 50
        ELSE sort_order
    END,
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE code IN ('hr-leaves', 'hr-leave-balances', 'hr-leave-monthly-report')
  AND EXISTS (SELECT 1 FROM sys_menus WHERE code = 'hr-group');
