-- V14：新增「請假月報」左側選單樹入口（對應 Spec-012，僅 leave:read 可見）
INSERT INTO sys_menus (
    parent_id,
    code,
    title,
    menu_type,
    path,
    icon_key,
    required_any_permissions,
    sort_order,
    visible,
    enabled,
    is_system
)
SELECT id,
       'hr-leave-monthly-report',
       '請假月報',
       'MENU',
       '/hr/leaves/monthly-report',
       'List',
       'leave:read',
       40,
       TRUE,
       TRUE,
       FALSE
FROM sys_menus
WHERE code = 'leave-group'
ON CONFLICT (code) DO NOTHING;
