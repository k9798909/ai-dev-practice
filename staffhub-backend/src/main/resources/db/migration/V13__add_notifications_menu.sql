-- V13：新增「站內通知」左側選單樹入口（對應 Spec-011，全員可見）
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
VALUES (
    NULL,
    'notifications',
    '站內通知',
    'MENU',
    '/notifications',
    'Bell',
    NULL,
    90,
    TRUE,
    TRUE,
    FALSE
)
ON CONFLICT (code) DO NOTHING;
