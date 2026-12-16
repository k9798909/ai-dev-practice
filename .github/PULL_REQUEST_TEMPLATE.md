## 對應文件
- **Feature Spec / Change Spec**：`specs/...`（若無請說明原因）
- **相關 ADR**：`docs/project/adr/...`（若涉及架構決策）

## 改動摘要
- 

## 自我驗證與測試證據
> 請附上實際執行指令與結果摘要（嚴禁跳過測試或以 `@ts-ignore` / `@SuppressWarnings` 規避檢查）。

- [ ] 後端：`.\mvnw.cmd test`（或 `./mvnw test`）
- [ ] 前端：`npm run type-check`、`npm run lint`、`npm run test:unit -- --run`、`npm run build`
- [ ] 文件同步：`docs/project/ARCHITECTURE.md`、`docs/project/PROGRESS.md`（若適用）

```text
（貼上關鍵測試與驗證輸出）
```

## 人類審查重點（Gate 3）
- 權限與資料歸屬檢查（防 IDOR）：
- 資料庫變更 / Migration / 交易邊界風險：
- 其他需確認項目：
