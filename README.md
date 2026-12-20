<p align="center">
  <img src="assets/icon.png" alt="KoiKoi" width="160">
</p>

<h1 align="center">KoiKoi（來來/鯉聚）</h1>

<p align="center">雲科的活動入口：看到活動 → 報名 → 現場報到 → 留下參與紀錄</p>

- 規格書：[docs/spec.md](docs/spec.md)
- 前後端 API 合約：[docs/api.md](docs/api.md)

## 執行

需要 JDK 25、Docker、Node 24 以上與 pnpm（沒有 JDK 25 時 Gradle 會自動下載）。開兩個終端機：

```sh
./gradlew :server:bootRun   # 後端 :8080，自動以 Docker Compose 啟動 PostgreSQL 並載入示範資料
cd web && pnpm install && pnpm dev   # 前端 http://localhost:5173，/api 轉給 :8080
```

活動封面圖由另一個小服務即時產生（活動頁、列表縮圖與分享預覽），要看到圖就再開一個終端機：`cd web && pnpm cover`（:8081，`/covers` 由 Vite 轉過去）。沒開時頁面照常運作，只是沒有圖。開發伺服器也會替活動頁加上分享預覽，`pnpm tunnel` 的網址貼到 LINE 就看得到。

沒裝 JDK 也可以：在根目錄執行 `make dev`，一次開後端、前端與封面服務，Ctrl+C 全部停止。後端在 Docker 裡用 JDK 25 執行，會讀 `.env` 裡有填值的設定（例如 SMTP），資料庫是 Compose 專案 `koikoi` 的 PostgreSQL。`make tunnel` 用 Cloudflare 具名通道 `koikoi` 把前端開到 https://koi.ga24.me，要先在建立通道的帳號下執行過 `cloudflared tunnel login`。

用 iPhone 測試（相機需要 HTTPS）：`pnpm dev:lan`，手機開 `https://<電腦的區網 IP>:5173`，略過自簽憑證警告。

```sh
./gradlew test              # 單元測試與資料庫測試（Testcontainers）
cd web && pnpm build        # 型別檢查並輸出靜態檔到 web/dist
cd web && pnpm test         # 封面服務的測試
```

正式環境由反向代理分流：`/api/` 給 Spring Boot（:8080），`/covers/` 和 `/events/<活動編號>` 給 `pnpm cover`（:8081，後者回傳加上分享預覽標籤的 `web/dist/index.html`），其他路徑提供 `web/dist` 的靜態檔、找不到時回 `index.html`。分享預覽的圖片網址取自 `KOIKOI_PUBLIC_URL`，沒設定時用反向代理帶來的 `X-Forwarded-Host`，見 `.env.example`。

推播（活動時間、地點變更與取消）只在 HTTPS 而且加入主畫面後才收得到，iPhone 要用有正式憑證的網址測試，`pnpm dev:lan` 的自簽憑證不行。沒設定金鑰時用暫時金鑰，重啟後要重新開啟通知；正式環境用 `npx web-push generate-vapid-keys` 產生，設定方式見 `.env.example`。

新增或編輯活動時可以讓 Gemini 撰寫說明、產生圖片，內容只會填進表單，主辦者確認後才會存檔。要用這個功能，先在 Google AI Studio 建立金鑰，設定到 `KOIKOI_GEMINI_API_KEY`；沒設定時不會出現 AI 按鈕。產生圖片要付費，每張約 US$0.034。主辦者也可以上傳自己的圖片，不需要金鑰；圖片會裁成正方形，放在活動封面的右半邊和列表縮圖。

開發模式不寄信，驗證碼印在 server log。示範資料只在第一次啟動時載入，時間以當下為準；想重來就 `docker compose down -v`。

| 示範帳號 | 身分 |
|---|---|
| `koikoi.admin@yuntech.edu.tw` | 系統管理員 |
| `koikoi.osa@yuntech.edu.tw` | 課外活動指導組主辦者 |
| `z11300001@yuntech.edu.tw` | 學生，也是吉他社主辦者 |
| `z11300002@yuntech.edu.tw` ~ `z11300004@yuntech.edu.tw` | 學生 |

## 專案結構

```
.
├── core/                         純 Java，不相依 Spring：所有業務規則與權限檢查
│   └── src/main/java/koikoi/core/
│       ├── user/                 User、Student、Staff、Role（AdminRole、OrganizerRole）
│       ├── unit/                 Unit、UnitMember
│       ├── event/                Event、Registration、Registerable、EventStatus
│       ├── checkin/              Ticket、RollingCode、CheckInMethod（RollingQrCheckIn、ManualCheckIn）
│       ├── profile/              Semester、ParticipationSummary
│       ├── auth/                 OtpStore、IdentityResolver、MailSender
│       ├── notify/               Notification、NotificationChannel
│       ├── audit/                AuditLog（介面）
│       ├── repository/           Repository、TransactionRunner 與各資料介面
│       ├── csv/                  CsvImporter、CsvExporter 與各實作
│       ├── service/              AuthService、UnitService、EventService、CheckInService
│       └── exception/            KoiKoiException 與子類別
├── server/                       Spring Boot：把 core 接上網頁、資料庫與寄信
│   └── src/main/
│       ├── java/koikoi/server/
│       │   ├── config/           core 服務的組裝、設定值
│       │   ├── security/         Spring Security、目前使用者
│       │   ├── api/              JSON API（合約見 docs/api.md）
│       │   ├── persistence/      JdbcRepository 與各實作、SpringTransactionRunner
│       │   └── mail/             SMTP 寄信
│       └── resources/
│           ├── db/migration/     Flyway 資料庫結構
│           └── db/seed/          示範資料（只在開發模式載入）
├── web/                          React SPA（Vite、React Router）
│   ├── src/routes/               各頁面：探索、登入、我的活動、報到碼、管理、掃描、管理員
│   ├── src/api.ts                呼叫 /api 與型別
│   ├── src/push.tsx              開啟通知、登出時取消訂閱
│   ├── src/styles/               設計 tokens 與樣式
│   └── public/                   manifest、圖示、sw.js（顯示推播）
├── docs/                         規格書、API 合約
├── compose.yaml                  開發用 PostgreSQL
└── .env.example                  正式環境設定範例
```

相依方向只有一個：`web →（HTTP）→ server → core`。`core` 只認得 `repository/` 裡的介面，資料庫實作在 `server/persistence/`，單元測試用記憶體版實作。
