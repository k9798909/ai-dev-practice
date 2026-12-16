# 全 AI 開發學習與實戰紀錄（AI Dev Practice）

這是一個以 **「全 AI 開發（AI-Native Development）」** 為核心的學習與實戰專案，分成兩大部分：

1. **📚 學習筆記（通用方法論）**：記錄我從零梳理 AI 協作角色、Context 分層記憶、自我驗證閉環、環境與 Git 架構、資料庫與資安規範的完整思考。
   👉 前往閱讀：[全 AI 開發學習筆記總目錄](./docs/learning-notes/README.md)
2. **💻 實戰專案 — StaffHub（進行中）**：實際套用筆記裡建立的 Context 骨架（`AGENTS.md`、`.agents/`、`docs/project/`、`specs/`）與工作流程，從頭打造企業內部員工系統（Spring Boot 4 + JDK 25 + MyBatis + PostgreSQL + Vue 3 TS）。
   👉 查看進度：[開發進度與交接紀錄](./docs/project/PROGRESS.md)

---

## 專案結構總覽

```text
.
├── AGENTS.md                 # 【L0】給 AI 看的入口地圖與檔案索引
├── .agents/
│   ├── rules/                # 【L0】常駐紅線（協作、Git、工程與資安底線）
│   └── skills/               # 【L3】可重用任務 SOP（隨實戰逐步累積）
├── .github/                  # PR 範本（後續加入 CI Workflow）
├── docker/                   # Docker 初始化腳本（PostgreSQL 開發／測試雙庫）
├── docker-compose.yml        # 本機 PostgreSQL 17 開發與測試容器
├── docs/
│   ├── learning-notes/       # 01～08 全 AI 開發學習筆記（獨立可分享）
│   └── project/              # 【L1 / L3】實戰系統藍圖（PRD、架構、ADR、進度）
├── specs/                    # 【L2】實戰系統功能規格書（Spec-Driven）
├── staffhub-backend/         # StaffHub 後端（Spring Boot 4.1 + JDK 25 + MyBatis + PostgreSQL）
└── staffhub-frontend/        # StaffHub 前端（Vue 3 + TypeScript + Vite + Pinia + Vitest）
```
