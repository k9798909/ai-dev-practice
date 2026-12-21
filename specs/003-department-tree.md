# Spec-003：組織部門樹（純組織單位 CRUD）

- **狀態**：已完成並合併至 `master`（Living Spec，已對齊 `V5` RBAC 職責分離與 `Spec-004` 停用防呆連動）
- **對應分支**：`feat/003-department-tree`（已合併）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）
建立 StaffHub 企業階層式組織架構（**公司 `COMPANY` → 處 `DIVISION` → 組 `TEAM`**）的完整前後端垂直切片：
- 身為 **已登入員工（任何角色）**，我想要查看全公司目前運作中的組織部門樹與各單位基本資訊，以便了解公司架構。
- 身為 **具備 `department:manage` 權限的管理者**，我想要查看包含已停用單位在內的完整組織樹，並新增公司／處／組、編輯單位名稱／代碼／同層上層歸屬，以及安全地停用或重新啟用組織單位，以便維護公司組織異動。

---

## 二、明確不做的範圍（Non-Goals）
- **不做多主管指派（`department_managers`）**：該關聯表依賴 `employees.id`，延後至 `Spec-004` 建立 `employees` 後再另行實作；本規格 `V3` Migration **僅建立 `departments` 單表**。
- **不做員工歸屬檢查與人數統計**：待 `Spec-004` 員工主檔就位後，再於停用部門時補上「不得有在職員工」防呆與部門人數顯示。
- **不做物理刪除（Hard Delete）**：一律採業務狀態 `ACTIVE` / `INACTIVE` 管理。
- **不允許建立後修改 `unit_type`**：避免層級變更造成既有子樹全面違法。
- **不做自訂拖曳排序（`sort_order`）**：同層節點預設依 `code ASC, id ASC` 穩定排序。
- **不導入外部 Redis 快取**：保留查詢入口抽象邊界即可，本階段直接單次查表交由純 Java `DepartmentTreeResolver` 組樹。

---

## 三、角色權限矩陣（必填）

> **授權鐵律**：後端 `@PreAuthorize` 一律檢查功能權限碼（`PermissionCodes.DEPARTMENT_READ` / `PermissionCodes.DEPARTMENT_MANAGE`），**嚴禁寫死角色名稱**；現行 `V5` 字典中：`department:read` 為 `HR_STAFF`、`HR_MANAGER`；`department:manage` 僅 `HR_MANAGER`（`IT_ADMIN` 不具備部門異動權限）。

| 動作 / 端點 | 一般已登入者 | 具 `department:read` 或 `department:manage` | 具 `department:manage` | 備註 / 防越權規則 |
| :--- | :---: | :---: | :---: | :--- |
| `GET /api/departments/tree`（查詢組織樹） | ✅（僅回 `ACTIVE`） | ✅（可選 `includeInactive=true`） | ✅（可選 `includeInactive=true`） | 無 `department:read`/`department:manage` 時強制過濾僅回 `ACTIVE` 節點，防資訊外洩 |
| `GET /api/departments/{id}`（查詢單一單位） | ✅（僅限 `ACTIVE`） | ✅（含 `INACTIVE`） | ✅（含 `INACTIVE`） | 無權限者查詢 `INACTIVE` 單位一律回 `"01"` 查無資料，不洩漏停用單位存在 |
| `POST /api/departments`（新增組織單位） | ❌ (403) | ❌ (403) | ✅ | `@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).DEPARTMENT_MANAGE)")` |
| `PUT /api/departments/{id}`（編輯組織單位） | ❌ (403) | ❌ (403) | ✅ | 同上，必帶 `version` 樂觀鎖 |
| `PATCH /api/departments/{id}/status`（停用／啟用） | ❌ (403) | ❌ (403) | ✅ | 同上，必帶 `version` 樂觀鎖；另須通過 `Spec-004` 無在職員工與無指派主管檢查 |

---

## 四、業務規則與狀態機

### 4.1 嚴格三層階層規則（`COMPANY` → `DIVISION` → `TEAM`）
1. **`COMPANY`（公司）**：`parentId` 必須為 `null`（允許系統存在多間公司，不鎖死單一筆）。
2. **`DIVISION`（處）**：`parentId` 必須非空，且指向一個狀態為 `ACTIVE` 的 `COMPANY`。
3. **`TEAM`（組）**：`parentId` 必須非空，且指向一個狀態為 `ACTIVE` 的 `DIVISION`。
4. **任何違反層級配對者**（例如 `TEAM` 直接掛在 `COMPANY` 下、`TEAM` 底下再建子單位、`COMPANY` 指定 `parentId`），一律回傳業務錯誤（`HTTP 200` + `status = "03"`）。

### 4.2 欄位格式與唯一性規則
- **`code`（組織代碼）**：必填、長度 2～32 字元、僅允許大寫英文字母、數字、`-`、`_`（正則 `^[A-Z0-9][A-Z0-9_-]{1,31}$`）；後端接收時先 `trim()` 並轉大寫再驗證；全表唯一（含已停用單位），重複時回 `"03"`。
- **`name`（組織名稱）**：必填、`trim()` 後長度 1～100 字元。
- **`unitType`（組織層級）**：新增時必填（`COMPANY` / `DIVISION` / `TEAM`）；**編輯時不接受修改**（Request DTO 不含 `unitType`）。

### 4.3 編輯與同層搬移規則
- 編輯允許修改 `code`、`name` 與 `parentId`（`COMPANY` 之 `parentId` 恆為 `null`）。
- 若 `parentId` 有異動：
  1. 目標父節點必須存在且狀態為 `ACTIVE`。
  2. 目標父節點之 `unitType` 必須符合三層階層規則（`DIVISION` 只能搬到 `COMPANY`、`TEAM` 只能搬到 `DIVISION`）。
  3. 透過純 Java `DepartmentTreeResolver` 檢查防環：不得指向自身或自身的任何子孫節點（實務上受嚴格三層保護，但仍由 `DepartmentTreeResolver` 作為領域防線把關）。
- **樂觀鎖（`version`）**：更新語句強制 `WHERE id = #{id} AND version = #{version}` 並遞增 `version = version + 1`；若影響筆數為 `0` 且該單位存在，回傳 `"03"`（訊息提示「資料已被其他人修改，請重新整理後再試」）。

### 4.4 狀態機（`ACTIVE` ↔ `INACTIVE`）
- **合法狀態轉換**：`ACTIVE → INACTIVE`（停用）、`INACTIVE → ACTIVE`（重新啟用）。
- **停用規則（`ACTIVE → INACTIVE`）**：
  - 若目標單位底下存在任何狀態為 `ACTIVE` 的子單位，**禁止停用**（回 `"03"`，提示「請先停用所有下層運作中的單位」）。
  - 若目標單位尚有 `ACTIVE` / `ON_LEAVE` 員工或 `department_managers` 主管指派，**禁止停用**（回 `"03"`，見 [Spec-004](004-employees.md)）。
  - 若該單位已是 `INACTIVE`，回 `"03"`（或冪等處理；本規格採明確回 `"03"` 提示「該單位目前已為停用狀態」）。
- **重新啟用規則（`INACTIVE → ACTIVE`）**：
  - 若該單位有 `parentId`，其直屬上層單位必須為 `ACTIVE`，否則**禁止單獨啟用**（回 `"03"`，提示「請先啟用上層組織單位」）。
  - 若該單位已是 `ACTIVE`，回 `"03"` 提示「該單位目前已為啟用狀態」。
- **停用中單位限制**：不可對 `INACTIVE` 單位新增子單位，亦不可將其他單位搬移至 `INACTIVE` 單位底下。

---

## 五、驗收標準（Acceptance Criteria）
- [x] **AC-1（正常查詢與組樹）**：已登入使用者呼叫 `GET /api/departments/tree`，可取得依 `COMPANY → DIVISION → TEAM` 巢狀組裝且依 `code ASC, id ASC` 排序的組織樹；具 `department:manage` 者傳 `includeInactive=true` 可看到已停用節點。
- [x] **AC-2（新增與編輯正常流程）**：具 `department:manage` 者可依序建立 `COMPANY` → `DIVISION` → `TEAM`，並可編輯名稱、代碼與同層搬移 `parentId`，操作完成後 `version` 遞增且 `created_by` / `updated_by` 正確寫入操作者 `users.id`。
- [x] **AC-3（業務規則拒絕 `"03"`）**：
  - 違反三層階層（如 `TEAM` 掛在 `COMPANY` 下、`TEAM` 下再建子單位、`COMPANY` 帶 `parentId`）→ 回 `"03"`。
  - `code` 重複（含大小寫正規化後與既有重複）→ 回 `"03"`。
  - 停用仍有 `ACTIVE` 子單位之部門 → 回 `"03"`。
  - 上層為 `INACTIVE` 時單獨啟用下層單位，或於 `INACTIVE` 單位下新增子單位 → 回 `"03"`。
  - 編輯／啟停帶入過期 `version`（樂觀鎖衝突）→ 回 `"03"`。
- [x] **AC-4（欄位驗證失敗 `"02"`）**：缺必填欄位、名稱超長、`code` 含非法字元 → 回 `HTTP 200`、`status = "02"` 且 `errors` 陣列含對應欄位錯誤明細。
- [x] **AC-5（未登入 401 與越權 403）**：
  - 未登入存取任一 `/api/departments/**` 端點 → `HTTP 401`。
  - 無 `department:manage` 權限者（如 `EMPLOYEE`、`MANAGER`）呼叫新增／編輯／啟停 → `HTTP 403`。
  - 無 `department:manage` 權限者呼叫 `GET /api/departments/tree?includeInactive=true` 僅取得 `ACTIVE` 節點，呼叫 `GET /api/departments/{inactiveId}` 回 `"01"`。
- [x] **AC-6（前端互動與設計系統對齊）**：
  - 所有已登入者皆可從 `AppLayout` 側邊欄進入 `/departments`（組織架構頁），採左右主從式佈局（左 `ElTree` ＋ 關鍵字過濾、右詳情卡與操作區），於淺色／深色雙主題皆正常顯示。
  - 無 `department:manage` 者僅見唯讀組織樹與詳情，隱藏所有新增／編輯／啟停按鈕與「顯示已停用單位」開關（透過 `PermissionGuard`）。
  - 具 `department:manage` 者可透過共用 `ElDialog` 新增／編輯，並透過 `useConfirmAction` 二次確認停用／啟用，操作後自動刷新樹與詳情。
- [x] **AC-7（開發種子資料與測試回歸）**：
  - `dev` Profile 啟動時 `DevDataSeeder` 冪等寫入範例組織樹（總公司 `HQ` → 人資處 `HR-DIV`〔招募組 `HR-REC`、薪酬組 `HR-COMP`〕、研發處 `RD-DIV`〔後端組 `RD-BE`、前端組 `RD-FE`〕）。
  - `DepartmentTreeResolver` 具備純 Java 毫秒級單元測試（涵蓋正常組樹、排序、孤兒節點防護、防環檢核與子孫判定）。
  - 後端整合測試（真實 `staffhub_test` PostgreSQL ＋ MockMvc）與前端單元測試全綠，Spotless / lint / type-check / build 全數通過。

---

## 六、設計與契約摘要（實作藍圖）

### 6.1 資料庫與 Flyway Migration（`V3__init_departments.sql`）
- **僅建立 `departments` 單表**（對齊 [DATABASE.md](../docs/project/DATABASE.md#L115-L127) 與 `ADR-004`）：
  - 欄位：`id`（`BIGINT GENERATED ALWAYS AS IDENTITY PK`）、`code`（`VARCHAR(32) NOT NULL UNIQUE`）、`name`（`VARCHAR(100) NOT NULL`）、`unit_type`（`VARCHAR(32) NOT NULL CHECK IN ('COMPANY','DIVISION','TEAM')`）、`parent_id`（`BIGINT NULL`）、`status`（`VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' CHECK IN ('ACTIVE','INACTIVE')`）、`version`（`BIGINT NOT NULL DEFAULT 0`）、標準 4 稽核欄（`created_at`、`updated_at`、`created_by`、`updated_by`）。
  - 索引：`uk_departments_code`（UNIQUE）、`idx_departments_parent_id`（邏輯關聯 `departments.id`）、`idx_departments_status`（狀態過濾）。
  - 同步確認 [DATABASE.md](../docs/project/DATABASE.md) 第四節標註 `department_managers` 延後至 `Spec-004`（或後續 Migration）。

### 6.2 後端模組分層（`com.staffhub.department`）
依 [ARCHITECTURE.md](../docs/project/ARCHITECTURE.md#L19-L28) Package-by-Feature 慣例：
- `controller/DepartmentController.java`：REST 入口，授權註解使用 `PermissionCodes.DEPARTMENT_MANAGE`。
- `service/DepartmentService.java`：交易邊界與業務規則驗證（查詢入口獨立封裝，方便日後接快取）。
- `service/DepartmentTreeResolver.java`：純 Java 領域工具（不依賴 Spring / DB），負責：
  - `buildTree(List<Department> flatList)`：單次組樹並以 `visited` 集合防環、穩定排序（`code ASC, id ASC`）。
  - `isDescendantOrSelf(List<Department> flatList, Long sourceId, Long targetParentId)`：搬移時防環檢核。
  - `validateHierarchy(DepartmentUnitType childType, DepartmentUnitType parentType)`：三層階層規則檢核。
- `mapper/DepartmentMapper.java` ＋ `resources/mapper/DepartmentMapper.xml`：手寫原生 SQL（查詢全部／依狀態查詢、依 ID / Code 查詢、統計 ACTIVE 子節點數、新增、樂觀鎖更新、樂觀鎖更新狀態）。
- `entity/Department.java`、`enums/DepartmentUnitType.java`、`enums/DepartmentStatus.java`。
- `dto/`：`CreateDepartmentRequest`、`UpdateDepartmentRequest`、`UpdateDepartmentStatusRequest`、`DepartmentResponse`、`DepartmentTreeNodeResponse`（皆採 Java `record`）。
- `seed/DevDepartmentDataSeeder.java`（或擴充既有 `DevDataSeeder`）：`@Profile("dev")`，冪等寫入範例組織樹。

### 6.3 REST API 契約（統一包裹於 `ApiResponse<T>`）

| Method & Path | Query / Body | Response `data` |
| :--- | :--- | :--- |
| `GET /api/departments/tree` | `?includeInactive=false`（選填，預設 `false`） | `List<DepartmentTreeNodeResponse>` |
| `GET /api/departments/{id}` | Path `id` | `DepartmentResponse` |
| `POST /api/departments` | `{ code, name, unitType, parentId }` | `DepartmentResponse` |
| `PUT /api/departments/{id}` | `{ code, name, parentId, version }` | `DepartmentResponse` |
| `PATCH /api/departments/{id}/status` | `{ status, version }` | `DepartmentResponse` |

**`DepartmentResponse` 欄位**：
`id`, `code`, `name`, `unitType`, `parentId`, `parentName`, `status`, `version`, `createdAt`, `updatedAt`

**`DepartmentTreeNodeResponse` 欄位**：
`id`, `code`, `name`, `unitType`, `parentId`, `status`, `version`, `createdAt`, `updatedAt`, `children: List<DepartmentTreeNodeResponse>`

### 6.4 前端實作規劃（`staffhub-frontend/`）
- **API 模組**：`src/api/departments.ts`（走共用 `apiClient`，封裝 `getDepartmentTree`、`getDepartmentById`、`createDepartment`、`updateDepartment`、`updateDepartmentStatus`）。
- **型別定義**：`src/api/departments.ts` 或 `src/api/types.ts` 定義 `DepartmentUnitType`、`DepartmentStatus`、`DepartmentNode`、`DepartmentDetail` 與表單 Payload。
- **路由與側邊欄**：
  - `src/router/index.ts`：於 `AppLayout` 子路由新增 `/departments`（`name: 'departments'`，`meta: { requiresAuth: true, title: '組織架構 - StaffHub' }`）。
  - `src/components/layout/AppLayout.vue`：啟用「組織架構」選單（`to: '/departments'`、移除 `comingSoon: true` 與 `requiredAnyPermissions`，讓所有已登入角色皆可存取）。
- **頁面與元件**：
  - `src/views/departments/DepartmentListView.vue`：使用 `PageContainer`，左右雙欄主從佈局（左 `ElTree` ＋ 關鍵字過濾 ＋ `PermissionGuard` 顯示停用開關／新增公司鈕；右詳情卡 ＋ `StatusTag` ＋ `PermissionGuard` 操作鈕）。
  - `src/views/departments/DepartmentFormDialog.vue`：共用新增／編輯彈窗，使用 `useFormAction` 自動對接後端 `"02"` 欄位錯誤；新增下層時自動帶入對應 `unitType` 與 `parentId`；編輯時鎖定 `unitType`，並依層級篩選可選的合法 `ACTIVE` 上層單位下拉選單（排除自身與子孫）。
  - 停用／啟用按鈕一律透過 `useConfirmAction` 彈出二次確認。

---

## 七、變更紀錄
- **2026-12**：對齊 `V5` RBAC 職責分離（區分 `department:read` 與 `department:manage`，移除舊 `ADMIN`/`HR` 描述）並補註 `Spec-004` 停用部門防呆連動。
