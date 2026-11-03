# 排班回報 0.0.1

本機原型：員工共用填報頁、經理登入查詢、優先員工標記、自動排班草案，以及兩種 Excel `.xlsx` 匯出。應用程式與 MySQL 都由 Docker Compose 管理；資料放在名為 `mysql-data` 的 Docker volume。員工刪除某個尚未送出的日期時，其他日期已輸入的狀態和時段會保留。

員工可逐日設定職位（外場／內場／內外場）、可上早班／晚班（含打烊）時段，以及早班／晚班無法上班。選擇「內外場」表示兩種職務都能排，排班草案會先處理固定職務可用人力較少的班位，再安排彈性人力。經理可列出某區間填報的員工並標記整位員工為優先；標記保存在資料庫，直到經理取消。

經理頁保留「下載 Excel（.xlsx）」匯出原始可排時段；另可自動產生排班草案並下載獨立的 Excel，缺額會標示，選配打烊班在有合適人力時安排。排班草案會先安排優先員工。同一員工可在同一天的早班與晚班分別排內場或外場，但同一班別不能同時跨排內外場，也不能排到時間重疊的班次；員工可用時間必須完整涵蓋班次才會被安排。

原始回報 Excel 第一張「班表檢視」採日期橫向、員工縱向的月曆矩陣，分早班／晚班區塊並以淡黃色標示週末；第二張「填報明細」保留逐日、多時段的完整回報和無法上班紀錄。自動排班 Excel 則依參考版面分成「內場」「外場」矩陣工作表，另有「人力缺額」工作表，可在 Excel 編輯員工欄做最後調整。

要重新產生一組隨機測試回報，可在 PowerShell 執行 `.\scripts\seed-demo-data.ps1`；預設建立 20 位示範員工於 2026/11/1–11/15 的隨機可排時段與休假。產生後在經理頁選同一日期區間，按「列出員工」及「自動產生班表」。

## 程式碼資料夾

```text
src/main/java/tw/roster/app/
├── config/       安全與 Spring 設定
├── controller/   員工提交、經理查詢／下載的 HTTP 入口
├── domain/       排班日期、時段與狀態等資料模型
├── dto/          網頁與 API 使用的請求／回應格式
├── export/       Excel 活頁簿產生器
├── repository/   MySQL 資料存取
└── service/      排班資料儲存與查詢規則

src/main/resources/
├── db/migration/ Flyway SQL 資料表版本
└── static/       員工填報頁與經理管理頁
```

## 啟動

1. 啟動 Docker Desktop，等待 Docker Engine 就緒。
2. 在此資料夾複製 `.env.example` 為 `.env`，並修改三組密碼。`.env` 不要提交或分享。
3. 在此資料夾執行：

   ```powershell
   docker compose up --build
   ```

4. 員工填報頁：<http://localhost:8080/>
5. 經理管理頁：<http://localhost:8080/manager.html>。瀏覽器會要求輸入 `.env` 設定的經理帳密。

目前電腦若已安裝另一個 MySQL，容器版使用本機 `3307` 連接埠（容器內仍為 `3306`），兩套資料庫可並存。Spring Boot 容器透過 Compose 服務名稱 `mysql:3306` 連線，不連到 Windows 上既有的 MySQL。

## 本機網路測試

同一個 Wi-Fi 的其他裝置可用這台電腦的區域網路 IP 加上 `:8080` 開啟員工頁。此版本尚未加入員工登入，適合在可信任的本機環境驗證流程；先不要直接轉發到公開網際網路。

## 資料與清除

MySQL 結構由 `src/main/resources/db/migration` 的 Flyway migration 建立。停掉容器可執行 `docker compose down`，資料 volume 會保留。不要使用 `docker compose down -v`，除非確定要刪除這個測試資料庫。
