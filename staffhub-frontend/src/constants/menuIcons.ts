import {
  Bell,
  Calendar,
  Checked,
  Document,
  Folder,
  HomeFilled,
  Key,
  List,
  Menu,
  OfficeBuilding,
  Operation,
  Setting,
  User,
  UserFilled,
} from '@element-plus/icons-vue'
import type { Component } from 'vue'

/**
 * 動態選單圖示白名單對照表（對應 Spec-006，避免後端字串動態載入未知元件）。
 */
export const MENU_ICON_MAP: Readonly<Record<string, Component>> = {
  HomeFilled,
  OfficeBuilding,
  Key,
  Setting,
  Operation,
  Menu,
  User,
  UserFilled,
  List,
  Folder,
  Document,
  Calendar,
  Checked,
  Bell,
}

/**
 * 供管理介面下拉選取的圖示鍵名清單。
 */
export const MENU_ICON_OPTIONS: readonly { key: string; label: string }[] = [
  { key: 'HomeFilled', label: '首頁 (HomeFilled)' },
  { key: 'OfficeBuilding', label: '建築 (OfficeBuilding)' },
  { key: 'User', label: '人員 (User)' },
  { key: 'UserFilled', label: '個人 (UserFilled)' },
  { key: 'Key', label: '鑰匙 (Key)' },
  { key: 'Setting', label: '設定 (Setting)' },
  { key: 'Operation', label: '參數 (Operation)' },
  { key: 'Menu', label: '選單 (Menu)' },
  { key: 'List', label: '列表 (List)' },
  { key: 'Folder', label: '資料夾 (Folder)' },
  { key: 'Document', label: '文件 (Document)' },
  { key: 'Calendar', label: '行事曆 (Calendar)' },
  { key: 'Checked', label: '簽核 (Checked)' },
  { key: 'Bell', label: '通知 (Bell)' },
]

/**
 * 依後端回傳之 {@code iconKey} 解析對應 Element Plus 圖示元件；未匹配時 fallback 預設圖示。
 */
export function resolveMenuIcon(iconKey: string | null | undefined, isDirectory = false): Component {
  if (iconKey && iconKey in MENU_ICON_MAP) {
    return MENU_ICON_MAP[iconKey]!
  }
  return isDirectory ? Folder : Document
}
