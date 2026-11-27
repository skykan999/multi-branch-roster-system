# 排班回報系統 0.0.2（多店連鎖餐飲排班與管理平台）

針對多店連鎖餐飲業（現階段支援 7 家以上分店）打造之「員工可排班時間回報、自動排班與多店管理系統」。採用 **單一系統多店租戶架構（Single-System Multi-Tenant Architecture）**，一套服務即可讓總部管理員（`ADMIN`）、分店經理（`MANAGER`）與分店員工（`EMPLOYEE`）依權限隔離使用，並支援跨店人力支援調度與防撞班檢核。

## 核心技術棧

| 分類 | 技術 / 套件 | 說明 |
| :--- | :--- | :--- |
| **後端語言與框架** | Java 21 LTS、Spring Boot 3.5 | Spring Web MVC、Spring Data JPA、Spring Security、Bean Validation |
| **資料庫與遷移** | MySQL 8.4、Flyway (`V1`～`V13`) | 增量資料庫遷移腳本管理，確保多環境 Schema 一致 |
| **安全認證與防護** | Spring Security + BCrypt | Session 驗證、三層角色隔離、Double Submit Cookie CSRF 防護、登入限流、Service 層防 IDOR 越權 |
| **報表與第三方整合** | Apache POI 6.0、Java `HttpClient` + Jackson | 多格式 Excel 報表匯出、LINE Messaging API / Webhook 群組推播、台灣國定假日開放資料匯入 |
| **前端介面** | HTML5 / CSS3 / Vanilla JS | 原生免建置、Fetch API、RWD 與深淺色模式 |
| **容器化與測試** | Docker Compose、JUnit 5 / Mockito、Node.js `vm` | 38 項後端測試 + 5 項前端測試 |

## 系統亮點

- **自動排班引擎（`RosterScheduleService`）**：依各分店自訂班位需求與國定假日／店休日設定，先安排優先員工，再依「最少候選班位優先 ＋ 工時平衡」指派一般員工，並支援跨午夜（`00:00`）時段計算。
- **跨店支援與防撞班檢核（`PublishedScheduleService`）**：儲存草案或正式發布時自動比對其他分店班表，攔截同員工同日重疊時段；並於 `schedule_audit_log` 留下異動稽核紀錄。
- **效能與例外處理**：Repository 全面採用 `@EntityGraph` 消除 ORM N+1 查詢；`HqOverviewService` 改採批次 SQL 避免多店迴圈查詢瓶頸；`ApiExceptionHandler` 統一回傳 RESTful JSON 錯誤格式（HTTP 400 / 409）。
- **專業 Excel 匯出**：正式班表、直式 A4 每日管理檢查總表、會計工時對帳報表（彙總＋每日明細雙工作表）。

## 專案結構

```text
src/main/java/tw/roster/app/
├── config/       Spring Security（CSRF / BCrypt / 角色權限）與初始化設定
├── controller/   REST API 入口（Auth / Availability / Manager / Operations / Webhook）與統一例外處理
├── domain/       JPA 實體模型（分店、帳號、排班、班表、稽核紀錄、請假換班、特殊日期、打卡）
├── dto/          請求／回應資料傳輸物件
├── export/       Apache POI Excel 報表產生器
├── repository/   Spring Data JPA Repository（搭配 @EntityGraph 預載關聯）
└── service/      核心排班演算法、防撞班、跨店權限檢核、LINE 推播、登入限流等業務邏輯

src/main/resources/
├── db/migration/ Flyway SQL 遷移腳本（V1～V13）
└── static/       登入、註冊、員工填報頁與分店經理管理頁
```

## 快速啟動（Docker Compose）

1. 啟動 Docker Desktop。
2. 複製 `.env.example` 為 `.env`，並設定資料庫密碼與管理員帳密（`.env` 已列入 `.gitignore`，請勿提交至版控）。
3. 在本目錄執行：
   ```powershell
   docker compose up --build
   ```
4. 服務啟動後：
   - 員工填報頁：<http://localhost:8081/>
   - 管理後台：<http://localhost:8081/manager.html>
   - 容器內 MySQL 對應本機 `127.0.0.1:3308`（時區設定為 `Asia/Taipei`）。

## 自動化測試

- **後端測試（JUnit 5 + Mockito，共 38 項）**：
  ```powershell
  mvn test
  ```
- **前端邏輯測試（Node.js `vm`，共 5 項）**：
  ```powershell
  node scripts/test-date-text.cjs
  node scripts/test-role-checkboxes.cjs
  node scripts/test-bulk-times.cjs
  node scripts/test-manager-matrix.cjs
  node scripts/test-schedule-matrix.cjs
  ```
