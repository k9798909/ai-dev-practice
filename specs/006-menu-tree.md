# Spec-006：動態選單樹（MenuTree，權限碼驅動）

- **狀態**：已實作（`feat/006-menu-tree`，待開 PR 合併 `master`）
- **對應分支**：`feat/006-menu-tree`
- **風險分級**：**Tier 1（標準）**（選單隱藏屬 UX 層，真正 API 安全邊界仍由後端 `@PreAuthorize` 把關；管理端需嚴格檢查 `system:admin`）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）

取代目前 [AppLayout.vue](../staffhub-frontend/src/components/layout/AppLayout.vue) 硬編碼的扁平 `NAV_ITEMS` 陣列，改由資料庫 `sys_menus` 維護樹狀導覽結構，並採**方案一：綁定既有 RBAC 權限碼（`required_any_permissions`）**自動過濾：
- 身為 **已登入員工（任何角色）**，我想要側邊欄選單與麵包屑由後端依我的權限動態回傳並支援多層目錄展開（如「人事管理」、「系統管理」），且看不到無權限的項目與空目錄。
- 身為 **系統管理員（`system:admin`）**，我想要在後台維護選單樹（新增／編輯目錄或頁面節點、調整父節點、排序、圖示、可見與啟停狀態、設定所需權限碼），調整後立即生效，不必改前端程式碼與重新部署。

## 二、明確不做的範圍（Non-Goals）

- **不做 `role_menus` 角色勾選關聯表**：已拍板採**權限碼綁定方案**（`required_any_permissions`），修改角色權限時選單自動連動，避免權限與選單雙重維護不同步。
- **不做前端動態 `import()` 路由元件載入**：Vue Router 維持靜態路由表（保有 TS 型別安全與打包可預測性）；MenuTree 僅負責側邊欄樹狀結構、名稱、圖示、排序、顯示與連結路徑。
- **不做外部超連結 / iframe 內嵌頁面**（避免開放重導向與安全風險；`path` 僅接受 `/` 開頭之站內路徑）。
- **不將選單隱藏視為安全防護**：前端選單與路由隱藏僅供 UX，所有受保護 API 仍強制由後端 `@PreAuthorize` 攔截。

## 三、角色權限矩陣（必填）

| 動作 / 端點 | 未登入 | 一般已登入者 | `IT_ADMIN`（`system:admin`） | 說明 |
| :--- | :---: | :---: | :---: | :--- |
| `GET /api/auth/menus` | ❌ (401) | ✅ | ✅ | 依登入者權限碼過濾並組樹回傳（僅 `enabled = true` 且 `visible = true`，自動裁剪空目錄） |
| `GET /api/admin/menus` | ❌ (401) | ❌ (403) | ✅ | 回傳完整選單樹（含停用與隱藏項目） |
| `POST /api/admin/menus` | ❌ (401) | ❌ (403) | ✅ | 新增目錄（`DIR`）或頁面（`MENU`）節點 |
| `PUT /api/admin/menus/{id}` | ❌ (401) | ❌ (403) | ✅ | 編輯節點（必帶 `version`；含防環檢查，不可將父節點設為自己或子孫） |
| `PATCH /api/admin/menus/{id}/status` | ❌ (401) | ❌ (403) | ✅ | 切換啟停或顯示狀態（必帶 `version`；保護 `is_system` 核心入口防鎖死） |
| `DELETE /api/admin/menus/{id}` | ❌ (401) | ❌ (403) | ✅ | 刪除節點（若尚有子節點或 `is_system = true` 則拒絕） |

## 四、業務規則

1. **節點類型（`menu_type`）**：
   - `DIR`（目錄）：`path` 必須為 `null`；僅作為群組展開／收合使用。
   - `MENU`（頁面）：`path` 必填且須為 `/` 開頭之站內路徑（不可含 `://` 或 `..`）。
2. **權限碼過濾規則（方案一）**：
   - `required_any_permissions` 為 `null` 或空字串 → 所有已登入者皆可見。
   - 有填值（逗號分隔之權限碼，例如 `employee:read,employee:dept`）→ 登入者只要具備**任一**權限碼即可見。
   - 新增或編輯時，所有填入的權限碼必須存在於 `permissions` 資料表，否則回 `"03"`。
   - **自動裁剪空目錄**：組樹完成後，任何底下沒有任何可見子節點的 `DIR` 目錄節點自動移除，避免側邊欄出現點開卻空無一物的目錄。
3. **樹狀完整性與防環**：
   - `parent_id` 若非 `null`，必須指向存在且 `menu_type = 'DIR'` 的節點。
   - 更新 `parent_id` 時必須執行防環檢查（不可設為自己或自身子孫節點），違反回 `"03"`。
   - 刪除前若仍存在子節點（不論是否啟用），拒絕刪除並回 `"03"`。
4. **防鎖死保護（`is_system = true`）**：
   - 預置之關鍵管理選單（如「系統管理」與「選單管理」）標記 `is_system = true`，不可刪除；「選單管理」不可停用或設為隱藏，避免管理員把自己鎖在管理介面外。
5. **前端圖示白名單**：
   - `icon_key` 僅存字串（如 `HomeFilled`、`OfficeBuilding`、`Key`、`Setting`、`Operation`、`Menu`、`User`、`UserFilled`）。
   - 前端建立集中 `MENU_ICON_MAP` 白名單對照表轉 Element Plus Icon 元件，未匹配時 fallback 預設圖示。
6. **樂觀鎖與即時同步**：
   - 編輯與狀態切換必帶 `version`，版本不符回 `"03"`。
   - 管理員在 `/admin/menus` 儲存成功後，前端立即重刷 `menus` store，側邊欄無須重整頁面即更新。

## 五、預設初始選單樹（`V7` 種子）

| code | parent | title | menu_type | path | icon_key | required_any_permissions | sort_order |
| :--- | :--- | :--- | :---: | :--- | :--- | :--- | :---: |
| `home` | `null` | 總覽首頁 | `MENU` | `/` | `HomeFilled` | `null` | 10 |
| `departments` | `null` | 組織架構 | `MENU` | `/departments` | `OfficeBuilding` | `null` | 20 |
| `hr-group` | `null` | 人事管理 | `DIR` | `null` | `User` | `null` | 30 |
| `employees` | `hr-group` | 員工管理 | `MENU` | `/employees` | `User` | `employee:read,employee:dept` | 10 |
| `profile` | `hr-group` | 個人資料 | `MENU` | `/profile` | `UserFilled` | `null` | 20 |
| `system-group` | `null` | 系統管理 | `DIR` | `null` | `Setting` | `null` | 40 |
| `admin-users` | `system-group` | 帳號管理 | `MENU` | `/admin/users` | `Key` | `system:admin` | 10 |
| `admin-roles` | `system-group` | 角色與權限 | `MENU` | `/admin/roles` | `Setting` | `system:admin` | 20 |
| `admin-params` | `system-group` | 參數維護 | `MENU` | `/admin/params` | `Operation` | `system:admin` | 30 |
| `admin-menus` | `system-group` | 選單管理 | `MENU` | `/admin/menus` | `Menu` | `system:admin` | 40 |

## 六、驗收標準（Acceptance Criteria）

- [x] **AC-1（Flyway V7 建表與種子）**：`V7__init_sys_menus.sql` 成功建立 `sys_menus` 並寫入上述 10 筆預設樹狀選單。
- [x] **AC-2（權限碼過濾與自動裁剪空目錄）**：
  - `EMPLOYEE` 呼叫 `GET /api/auth/menus`：可見「總覽首頁」、「組織架構」、「人事管理 → 個人資料」，**看不到**「員工管理」與整個「系統管理」目錄。
  - `MANAGER` / `HR_STAFF` / `HR_MANAGER`：可見「人事管理 → 員工管理」與「個人資料」，**看不到**「系統管理」。
  - `IT_ADMIN`：可見「系統管理」下 4 個管理頁，**看不到**「員工管理」（符合 `Spec-006` 職責分離）。
- [x] **AC-3（樹狀管理 CRUD 與防呆）**：`IT_ADMIN` 可新增／編輯／排序／啟停／刪除自訂節點；防環檢查（不可設自己或子孫為父節點）、存在子節點禁刪、無效權限碼拒絕、無效 `path` 拒絕、樂觀鎖 `version` 皆驗證通過。
- [x] **AC-4（權限把關）**：未登入呼叫 `/api/auth/menus` 或 `/api/admin/menus/**` 回 `HTTP 401`；非 `system:admin` 呼叫 `/api/admin/menus/**` 回 `HTTP 403`。
- [x] **AC-5（`is_system` 防鎖死）**：無法刪除 `is_system = true` 選單，且無法停用／隱藏 `admin-menus`。
- [x] **AC-6（前端整合）**：`AppLayout.vue` 移除硬編碼 `NAV_ITEMS`，改由 `GET /api/auth/menus` 渲染多層樹狀側邊欄（支援展開／收合與側邊欄折疊模式）；新增 `/admin/menus` 管理頁；前後端驗證全綠。

## 七、設計與契約摘要（實作藍圖）

### 7.1 資料表：`V7__init_sys_menus.sql`
遵循 `ADR-004`（無物理 FK、必備稽核欄、`COMMENT ON TABLE/COLUMN`）：
- `sys_menus`：
  - `id BIGSERIAL PRIMARY KEY`
  - `parent_id BIGINT NULL`
  - `code VARCHAR(64) NOT NULL`（`UNIQUE`）
  - `title VARCHAR(64) NOT NULL`
  - `menu_type VARCHAR(16) NOT NULL`（`CHECK (menu_type IN ('DIR', 'MENU'))`）
  - `path VARCHAR(160)`
  - `icon_key VARCHAR(64)`
  - `required_any_permissions VARCHAR(255)`
  - `sort_order INTEGER NOT NULL DEFAULT 0`
  - `visible BOOLEAN NOT NULL DEFAULT TRUE`
  - `enabled BOOLEAN NOT NULL DEFAULT TRUE`
  - `is_system BOOLEAN NOT NULL DEFAULT FALSE`
  - `version INTEGER NOT NULL DEFAULT 0`
  - `created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `created_by VARCHAR(64)`
  - `updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `updated_by VARCHAR(64)`
- 索引：`uk_sys_menus_code`、`idx_sys_menus_parent_id`、`idx_sys_menus_enabled_sort`

### 7.2 API 契約（`ApiResponse<T>`）
- `GET /api/auth/menus` → `List<MenuTreeNodeResponse>`（`{ id, code, title, menuType, path, iconKey, sortOrder, children }`）
- `GET /api/admin/menus` → `List<AdminMenuTreeNodeResponse>`（含 `parentId`, `requiredAnyPermissions`, `visible`, `enabled`, `isSystem`, `version`, `children`）
- `POST /api/admin/menus` → `AdminMenuTreeNodeResponse`
- `PUT /api/admin/menus/{id}` → `AdminMenuTreeNodeResponse`
- `PATCH /api/admin/menus/{id}/status` → `AdminMenuTreeNodeResponse`（Body：`enabled?, visible?, version`）
- `DELETE /api/admin/menus/{id}` → `null`

### 7.3 後端與前端模組建議
- **後端**：`com.staffhub.system`（與 `Spec-005` 同模組）新增 `MenuController`、`AdminMenuController`、`MenuService`、`MenuTreeResolver`（純 Java 組樹、權限過濾、空目錄裁剪、BFS 防環）、`MenuMapper` ＋ XML、DTOs。
- **前端**：
  - `src/constants/menuIcons.ts`（Element Plus Icon 白名單 Map）
  - `src/api/menus.ts` ＋ `src/stores/menu.ts`（登入後載入、登出清空、管理頁修改後即時重刷）
  - 重構 `src/components/layout/AppLayout.vue`：以樹狀 `el-menu` 渲染 `menuStore.tree`，麵包屑依目前 `route.path` 從樹狀路徑推導
  - 新增 `/admin/menus` → `src/views/admin/MenuListView.vue` ＋ `MenuFormDialog.vue`
