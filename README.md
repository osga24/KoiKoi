<p align="center">
  <img src="assets/icon.png" alt="KoiKoi" width="160">
</p>

<h1 align="center">KoiKoi（來來/鯉聚）</h1>

<p align="center">活動入口：看到活動 → 報名 → 現場報到 → 留下參與紀錄</p>

一個校內活動報名網站，學生用學校信箱登入，就能瀏覽、報名活動，到現場出示報到碼完成報到；主辦單位在同一個地方發布活動、掃碼報到、匯出名單。服務以 PWA 提供，手機 加入主畫面後就像一般 App，也能收到活動異動通知。

## 功能

**參加者**

- 依分類瀏覽、搜尋活動，查看單位公告
- 一鍵報名；私人活動輸入邀請碼後報名
- 每 15 秒更新一次的動態報到碼，截圖無法代簽
- 依學期整理的參與紀錄，可下載 CSV
- 自訂頭貼與自我介紹，可選擇公開個人檔案
- 活動時間、地點變更或取消時收到推播

**主辦單位**

- 建立活動：橫幅、封面樣式、Markdown 說明，可用 AI 產生說明與圖片草稿
- 用手機相機掃描報到碼，或手動報到
- 即時掌握報名與報到人數，名單匯出 CSV
- 以單位名義發布公告

**管理員**

- 管理單位與指派主辦者，可用 CSV 批次匯入

## 技術架構

| | |
|---|---|
| 前端 | React 19、Vite、React Router（PWA） |
| 後端 | Java 25、Spring Boot 4.2、Spring Security |
| 資料庫 | PostgreSQL、Flyway |
| 封面服務 | Node.js，即時產生活動封面與分享預覽圖 |
| 通知 | Web Push（VAPID） |

```
core/     業務規則與權限（純 Java，不相依框架）
server/   Spring Boot：JSON API、資料庫、寄信、推播
web/      React PWA 與封面服務
docs/     規格書、API 合約
```

相依方向只有一個：`web →（HTTP）→ server → core`。

## 本機開發

需要 Docker、Node 24 以上與 pnpm。

```sh
cd web && pnpm install && cd ..
make dev
```

開啟 http://localhost:5173，用示範管理員 `koikoi.admin@yuntech.edu.tw` 登入。開發模式不寄信，驗證碼會印在後端 log。

## 部署

用 Docker Compose 一次啟動資料庫、後端、封面服務與 Caddy（自動申請 HTTPS 憑證，相機與推播都需要 HTTPS）。主機只需要 Docker；網域的 DNS 先指到主機，並開放 80、443 埠。

```sh
git clone https://github.com/osga24/KoiKoi.git && cd KoiKoi/deploy
cp .env.example .env
docker run --rm node:26-slim npx -y web-push generate-vapid-keys   # 推播金鑰，填進 .env
# 編輯 .env：網域、資料庫密碼、初始管理員信箱、推播金鑰
docker compose up -d --build
```

- 更新：`git pull && docker compose up -d --build`（資料庫結構由 Flyway 自動升級）
- 備份：`docker compose exec postgres pg_dump -U koikoi koikoi > koikoi-$(date +%F).sql`
- 沒設定 SMTP 時，驗證碼印在後端 log：`docker compose logs -f server`
- 設定 `KOIKOI_OLLAMA_URL`（自架）或 `KOIKOI_GEMINI_API_KEY` 後才會啟用 AI 找活動與活動草稿（Ollama 優先）；產生圖片要設定 `KOIKOI_OPENAI_API_KEY` 或 `KOIKOI_GEMINI_API_KEY`（OpenAI 優先）

Caddy 依路徑分流（[`deploy/Caddyfile`](deploy/Caddyfile)）：

| 路徑 | 服務 |
|---|---|
| `/api/` | Spring Boot（:8080） |
| `/covers/`、`/events/<活動編號>`、`/users/<ID>` | 封面服務 `node web/cover.ts`（:8081） |
| 其他 | `web/dist` 靜態檔，找不到時回 `index.html` |

## 文件

- [規格書](docs/spec.md)
- [API 合約](docs/api.md)
