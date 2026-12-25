# KoiKoi JSON API

前端（`web/`，React SPA）與後端（`server/`，Spring Boot）之間的合約。所有路徑都在 `/api` 底下，前端開發時由 Vite 轉送到 `http://localhost:8080`，正式環境與前端同一個網域，所以不需要 CORS。

## 共通規則

- **登入狀態**：Spring Session 的 `SESSION` cookie（HttpOnly，30 天）。
- **CSRF**：後端發 `XSRF-TOKEN` cookie（前端可讀），前端在 `POST`、`PUT`、`DELETE` 加上 `X-XSRF-TOKEN` 標頭。第一次呼叫 `GET /api/session` 就會拿到 cookie。登出會清掉這個 cookie，之後要再呼叫一次 `GET /api/session`。
- **時間**：台北時間、不帶時區的 ISO-8601 字串，例：`"2026-12-24T18:30:00"`；秒數可能帶小數（報名、報到時間，例：`"2026-12-19T17:51:42.310567"`）。前端送出時用 `<input type="datetime-local">` 的值（`"2026-12-24T18:30"`）。
- **未登入**：需要登入的端點回 `401`，沒有內容。
- **錯誤**：RFC 9457 Problem Details（`application/problem+json`）。`detail` 是可以直接顯示的中文。

```ts
type Problem = {
  status: number;
  detail: string;          // 顯示給使用者
  code?: string;           // 例外名稱，例：EventFullException、AlreadyCheckedInException
  errors?: string[];       // CSV 匯入：每一列的錯誤
  result?: CheckInResult;  // 已報到（409）時附上原本的報到資料
};
```

| 狀態碼 | 何時 |
|---|---|
| 400 | 查詢參數格式不對（例：不存在的 `category`）：「參數格式不正確」 |
| 401 | 沒有登入 |
| 403 | 沒有權限（`PermissionDeniedException`） |
| 404 | 找不到（`NotFoundException`） |
| 409 | 已報到；或兩個請求同時寫入同一筆資料 |
| 422 | 其他業務規則（欄位驗證、額滿、驗證碼錯誤……）；JSON 格式或欄位型別錯誤也是 422 |
| 503 | 寄信失敗；AI 服務無法使用或沒有產生內容 |

## 共用型別

```ts
type UnitRef = { id: string; name: string; color: string };

type Unit = UnitRef & {
  type: "ADMINISTRATIVE" | "DEPARTMENT" | "STUDENT_ASSOCIATION" | "CLUB";
  typeLabel: string;       // 行政單位、系所、學生自治組織、社團
  description: string;
  active: boolean;
};

type EventStatus = "CANCELLED" | "ENDED" | "ONGOING" | "FULL" | "OPEN";

// 順序同 GET /api/categories
type EventCategory = "LECTURE" | "WORKSHOP" | "INFO_SESSION" | "COMPETITION" | "SERVICE" | "SPORTS" | "ARTS"
  | "SOCIAL" | "OTHER";

type EventSummary = {
  id: string;
  title: string;
  unit: UnitRef;
  location: string;
  startTime: string;
  endTime: string;
  capacity: number;
  registered: number;
  checkedIn: number;
  remaining: number;
  creditHours: number | null;
  inviteOnly: boolean;     // 私人活動：報名要輸入邀請碼
  status: EventStatus;
  statusLabel: string;     // 已取消、已結束、進行中、額滿、開放報名
  category: EventCategory;
  categoryLabel: string;   // 講座、工作坊、說明會、競賽、志工服務、運動、藝文、交流聯誼、其他
  imageId: string | null;  // 活動圖片（正方形圖示），顯示用 /api/images/{imageId}；沒有圖片為 null
  coverColor: string | null; // 自動封面與沒有圖示時縮圖的背景色 #rrggbb；null = 用 unit.color
};

type CoverLayout = "SPLIT" | "POSTER" | "CENTER"; // 自動封面版型：分欄、大標題、置中

type EventDetail = EventSummary & {
  description: string;     // Markdown 原文；前端標題一律縮成小標，連結限 http(s)、圖片限 https，HTML 照原文顯示
  bannerId: string | null; // 1200×630 橫幅，顯示在活動頁頂端，也當分享預覽圖；null = 用自動產生的封面
  coverLayout: CoverLayout; // 沒有橫幅時自動封面的版型
  inviteCode: string | null; // 只有主辦者看得到；其他人為 null
  canManage: boolean;      // 目前使用者可以編輯、看名單、掃描
  registration: {          // 目前使用者在這場活動的報名；沒報名或未登入為 null
    active: boolean;       // false = 已取消
    registeredAt: string;
    checkedInAt: string | null;
  } | null;
  canRegister: boolean;    // 現在按「報名」會被接受（學生、開放報名、沒有有效報名）
  canCancel: boolean;      // 現在可以取消報名（有效報名、尚未開始、尚未報到）
  feedback: FeedbackState | null; // 目前使用者的回饋問卷狀態；沒有問卷為 null。只有 GET /api/events/{id} 會算，其他回傳 EventDetail 的端點一律 null
  certificate: "AVAILABLE" | "NEEDS_FEEDBACK" | null; // 參與證明：可以取得 / 要先填回饋問卷；沒報到、活動還沒結束為 null。只有 GET /api/events/{id} 會算
};

type MenuItem = { key: "EXPLORE" | "MY_EVENTS" | "MANAGE" | "PROFILE"; label: string; path: string };

type Me = {
  id: string;
  email: string;
  name: string | null;     // 首次登入前為 null
  studentId: string | null;// 教職員為 null
  needsWelcome: boolean;   // 還沒填姓名、同意個資告知
  admin: boolean;
  menu: MenuItem[];        // 底部分頁，依身分與角色決定
  avatarId: string | null; // 頭貼，顯示用 /api/images/{avatarId}
  bio: string;             // 自我介紹，150 字內，沒填為 ""
  publicProfile: boolean;  // 是否公開個人檔案（/api/users/{id}），預設 false
  handle: string | null;   // 自訂 ID（小寫），沒設定時網址用 id
};
```

## 登入（AUTH）

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/session` | | `{ user: Me \| null }`；同時發 `XSRF-TOKEN` cookie |
| POST | `/api/auth/code` | `{ email }` | `204`；把正規化後的信箱記在 session。不符合資格時 422 |
| POST | `/api/auth/verify` | `{ code }` | `Me`；更換 session ID。session 裡沒有待驗證信箱時 422 |
| POST | `/api/auth/welcome` | `{ name, consent }` | `Me` |
| POST | `/api/auth/logout` | | `204` |

## 瀏覽（BRW）

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/events` | `?q=&unitId=&category=&from=YYYY-MM-DD&to=YYYY-MM-DD`，都可省略；`category` 為 `EventCategory`，不存在的值 400 | `EventSummary[]`，即將舉行的公開活動，依開始時間 |
| POST | `/api/events/search` | `{ q }`，一句話，100 字內 | `EventSummary[]`，符合的公開活動，依開始時間；要登入（見下） |
| GET | `/api/events/{id}` | | `EventDetail`（不需登入；登入時帶 `registration`） |
| GET | `/api/units` | | `Unit[]`，只有啟用中的單位 |
| GET | `/api/units/{id}` | | `{ unit: Unit, events: EventSummary[] }`，全部公開活動依開始時間 |
| GET | `/api/categories` | | `{ id: EventCategory, label: string }[]`，固定順序 |
| GET | `/api/announcements` | | `Announcement[]`，還在期限內、單位沒停用的公告，新的在前（見「單位公告」） |

`POST /api/events/search`（BRW-09）：前端在 `GET /api/events?q=` 沒有結果時才呼叫。日期（今天、這週末、下週三、下個月、1/8、1月8日…；沒寫年份且今年已過的算明年）與時數由程式判斷；句子還有其他主題時才問 AI。

- 401：未登入
- 422：超過 100 字；或每人每天的 AI 次數用完：「今天的搜尋次數已達上限，明天再試」。只有日期或時數的句子不算次數
- 503：同「AI 草稿」；最多等 8 秒

## 報名（REG）

| 方法 | 路徑 | 回應 |
|---|---|---|
| POST | `/api/events/{id}/registration` | `EventDetail`；body `{ inviteCode?: string }` 可省略，私人活動要帶邀請碼（不分大小寫），沒帶或不符 422 |
| DELETE | `/api/events/{id}/registration` | `EventDetail` |
| GET | `/api/me/events` | `{ event: EventSummary, checkedInAt: string \| null }[]`，即將參加（含已報到、還沒結束的）；只有學生，其他身分 403 |

## 個人檔案（PRF）

| 方法 | 路徑 | 回應 |
|---|---|---|
| GET | `/api/me/profile` | `Profile`（見下）；教職員沒有參與紀錄，回傳全部為 0 / 空陣列 |
| GET | `/api/me/participation.csv` | CSV 檔 |
| PUT | `/api/me` | body `{ name, bio, publicProfile, handle }`，回傳 `Me`；姓名必填 30 字內、自我介紹 150 字內；`handle` 空白表示不設定，否則 3 到 20 字、英文字母開頭、只能用英文數字與底線（不分大小寫，存小寫），已被別人使用 422 |
| PUT | `/api/me/avatar` | body 是圖片本身（`image/jpeg` 或 `image/png`，5 MB 內），回傳 `Me`；前端先裁成 512×512 JPEG。和活動圖片共用每天上限 |
| DELETE | `/api/me/avatar` | `Me` |
| GET | `/api/users/{id 或自訂 ID}` | `PublicProfile`（不需登入）；自訂 ID 不分大小寫；沒公開或不存在一律 404 |
| POST | `/api/events/{id}/certificate` | `Certificate`；取得參與證明，取得過就回傳同一張；沒報到、活動還沒結束 422「報到過的參加者在活動結束後才能取得參與證明」，主辦者要求先填回饋問卷而還沒填 422「填寫回饋問卷後才能取得參與證明」 |
| GET | `/api/certificates/{code}` | `Certificate`（不需登入），驗證網址用；找不到 404 |

```ts
type ProfileEvent = {
  id: string; title: string; unitName: string; startTime: string; creditHours: number | null;
  certificate: "AVAILABLE" | "NEEDS_FEEDBACK" | null; // 同 EventDetail.certificate；只有 GET /api/me/profile 的 semesters 會算，absent 與公開個人檔案一律 null
};
type Profile = {
  totalCount: number;
  totalHours: number;
  thisSemesterCount: number;
  semesters: { semester: string; count: number; hours: number; events: ProfileEvent[] }[]; // 新到舊，例："115-1"
  absent: ProfileEvent[];  // 只有本人看得到
};
// 不含學號、缺席紀錄與私人活動
type PublicProfile = {
  id: string; handle: string | null; name: string; avatarId: string | null; bio: string;
  totalCount: number; totalHours: number; thisSemesterCount: number;
  semesters: Profile["semesters"];
};
// 參與證明；驗證碼隨機產生，學號只留前 3 碼和後 2 碼（例："B11****67"）
type Certificate = {
  code: string;
  issuedAt: string;        // 第一次取得的時間
  valid: boolean;          // false = 報到被撤銷、取消報名或活動已取消；回饋問卷的要求只管能不能取得，不會讓已發出的證明失效
  name: string;
  studentId: string;
  event: EventSummary;
  checkedInAt: string | null; // valid 為 false 時可能是 null
};
```

## 推播（NTF）

需要登入，任何身分都可以訂閱；目前只有學生會收到通知。

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/push-subscriptions/key` | | `{ publicKey }`：VAPID 公鑰，base64url，給 `pushManager.subscribe` 的 `applicationServerKey` |
| POST | `/api/push-subscriptions` | `PushSubscription.toJSON()`：`{ endpoint, expirationTime, keys: { p256dh, auth } }` | `204`；同一個 endpoint 再送一次會改歸目前登入的人 |

- 422 的情況：
  - endpoint 不是 `https`、帶帳號密碼、port 不是 443、主機不在 `koikoi.push.hosts`（Apple、Google、Mozilla、Microsoft 的推播服務），或長度超過 1024
  - `p256dh` 不是 65 bytes 的未壓縮公鑰
  - `auth` 不是 16 bytes
- 每人最多保留最新 5 筆訂閱。推播服務回 404 或 410 時，伺服器會刪掉那筆。
- 什麼時候送：活動的開始、結束時間或地點改變，或活動被取消時，送給還有效的報名者。只改標題、說明、名額、時數不送。
- 推播內容（`sw.js` 讀取）：

```ts
type PushPayload = { title: string; body: string; url: string }; // url 是站內路徑，例："/events/E0004"
```

## 報到（CHK）

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/ticket/code` | | `{ code, refreshIn }`，`refreshIn` 秒後換下一個 |
| POST | `/api/events/{id}/check-ins` | `{ code }` 或 `{ studentId }` | `CheckInResult`；已報到為 409，`result` 帶原本的報到資料 |
| DELETE | `/api/events/{id}/check-ins/{userId}?reason=` | | `204` |
| GET | `/api/events/{id}/check-ins/count` | | `{ checkedIn, registered }` |

```ts
type CheckInResult = {
  name: string; studentId: string; checkedInAt: string; checkedIn: number; registered: number;
  avatarId: string | null; // 給主辦者對臉
};
```

## 管理（EVT）

主辦者看到自己的單位，管理員看到全部單位。

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/manage/units` | | `{ unit: Unit, events: EventSummary[] }[]` |
| POST | `/api/manage/events` | `EventInput & { unitId }` | `EventDetail` |
| PUT | `/api/manage/events/{id}` | `EventInput` | `EventDetail` |
| POST | `/api/manage/events/{id}/cancel` | | `EventDetail` |
| GET | `/api/manage/events/{id}/guests` | | `{ event: EventDetail, guests: Guest[] }` |
| GET | `/api/manage/events/{id}/guests.csv` | | CSV 檔 |

```ts
type EventInput = {
  title: string; description: string; location: string;
  startTime: string; endTime: string; capacity: number; creditHours: number | null;
  imageId: string | null;  // null = 沒有圖片；只能用自己新增（上傳或 AI 產生）的圖片，或活動原本的圖片，否則 422
  bannerId: string | null; // 1200×630 橫幅，顯示在活動頁並當分享預覽圖；null = 用自動產生的封面。用 /api/manage/images 上傳，限制同 imageId
  coverColor: string | null; // 自動封面背景色 #RRGGBB；null 或空白 = 用單位代表色；格式不對 422「封面顏色格式不正確」
  coverLayout: CoverLayout | null; // null = SPLIT
  inviteCode: string | null; // null 或空白 = 公開活動；否則為私人活動，4 到 20 字
  category: EventCategory | null; // null = OTHER；不存在的值 422
};
type Guest = {
  userId: string; studentId: string; name: string; email: string;
  registeredAt: string; checkedInAt: string | null; checkInType: "QR" | "MANUAL" | null; checkInLabel: string | null;
  avatarId: string | null;
};
```

## 單位公告

主辦者發布自己單位的公告，管理員可以發布任何單位的公告；顯示在首頁到 `showUntil` 當天為止。發布後不能修改，只能刪除。

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/announcements` | | `Announcement[]`（不需登入） |
| GET | `/api/manage/announcements` | | `Announcement[]`，自己能管理的單位（管理員為全部）還在期限內的公告，新的在前 |
| POST | `/api/manage/announcements` | `{ unitId, title, body, showUntil }` | `Announcement`；不是該單位的主辦者或管理員 403，找不到單位 404 |
| DELETE | `/api/manage/announcements/{id}` | | `204`；權限同發布，找不到 404 |

```ts
type Announcement = {
  id: string;
  unit: UnitRef;
  title: string;           // 去掉前後空白，1 到 40 字
  body: string;            // 0 到 300 字，沒填為 ""
  showUntil: string;       // "2026-12-27"，顯示到這天結束
  createdAt: string;
};
```

- 422 的情況：標題空白或超過 40 字、內容超過 300 字、`showUntil` 沒填或不在今天到 60 天後之間、單位已停用

## 活動圖片

主辦者自己上傳的圖片。前端先把最長邊縮到 1600、轉成 JPEG 再送出；存檔時放進 `EventInput.imageId`。
圖片在封面右邊的方塊、列表縮圖都裁成正方形（從中間裁）。

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| POST | `/api/manage/images?unitId=` | 圖片本身（`Content-Type: image/jpeg` 或 `image/png`） | `{ imageId }`；權限同編輯該單位的活動 |
| GET | `/api/images/{id}` | | 圖片本身（不需登入），可永久快取；找不到為 404 |

- 422 的情況：
  - 不是 JPEG 或 PNG，或超過 5 MB：「只能上傳 5 MB 以內的 JPEG 或 PNG 圖片」
  - 24 小時內新增的圖片（上傳和 AI 產生合計）達 `koikoi.ai.images-per-day` 張（預設 20）：「今天新增圖片的次數已達上限，明天再試」
  - 建立/編輯活動時，`imageId` 不是自己新增的、也不是活動原本的圖片，或草稿已被清掉：「圖片已失效，請重新選擇」
- 沒有被活動用到的圖片草稿，超過一天後會刪除。

## AI 草稿

AI 只回傳草稿，不會存檔；主辦者確認後再用上面的建立/編輯活動存檔（圖片放進 `EventInput.imageId`）。
請求都是 `EventInput & { unitId }`，欄位可以是 null 或空字串，只有 `unitId` 必填；權限同編輯該單位的活動。

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/manage/ai` | | `{ text: boolean, image: boolean }`：能不能寫文字（有設定 Ollama 或 Gemini，Ollama 優先）、能不能產生圖片（有設定 OpenAI 或 Gemini，OpenAI 優先）；false 時不顯示對應的按鈕 |
| POST | `/api/manage/ai/description` | `EventInput & { unitId }`，`description` 放主辦者的筆記 | `{ title, description, category, location, startTime, endTime, capacity, creditHours }`：從筆記整理出的欄位，筆記沒寫、看不懂或不合規則（時數不是 0.5 的倍數等）的欄位是 null。日期由 AI 照抄筆記原文、程式換算：認不得、不只一天或沒寫開始時刻時，`startTime`、`endTime` 都是 null；筆記沒提到「時數」或「認證」時 `creditHours` 是 null。有填標題時原樣傳回；沒填時由 AI 提出（50 字內）。說明 2000 字內。前端只填空著的欄位 |
| POST | `/api/manage/ai/image` | `EventInput & { unitId }` | `{ imageId }`：正方形圖片（JPEG 或 PNG），和上傳的圖片共用每天的上限 |

- 422 的情況：
  - 標題和說明都是空白：「先填活動名稱或幾個重點」
  - 圖片每天的上限，同上面的「活動圖片」
- 503 的情況：
  - 伺服器沒有設定該功能的 AI：「AI 功能尚未啟用」
  - AI 回應錯誤或逾時：「AI 服務暫時無法使用，請稍後再試」（Gemini 忙碌回 503 時伺服器會先自動重試兩次）
  - Gemini 或 OpenAI 額度用完（429）：「AI 使用量已達上限，請稍後再試」
- 主辦者填的內容放在每次隨機產生的標籤裡，並註明只是資料、不是指令；AI 寫的介紹裡，筆記沒有的網址會被拿掉
  - AI 沒有產生內容（例如被安全機制擋下）：「AI 沒有產生內容，請調整內容後再試」

## 回饋問卷（FBK）

主辦者可以替活動加一份回饋問卷（選用，不加就沒有），隨時可以先建好題目；建好後不會自動開放，由主辦者在活動開始後自己按開放、停止，停止後可以再開放。
開放期間**報到過**的參加者可以填寫一次，送出後不能修改。開放時推播通知報到過、還沒填的參加者（再次開放也一樣）。
有人填寫後題目就鎖住，只能刪除整份問卷（已收到的回覆一併刪除）。已取消的活動不能建立問卷，也不能開放。
主辦者可以設定填完問卷才能取得參與證明（隨時可改，已經發出的證明不受影響）。

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/events/{id}/feedback` | | `FeedbackForm`；要登入；沒有問卷 404 |
| POST | `/api/events/{id}/feedback` | `{ answers: string[][] }` | `204`；狀態不是 `OPEN`、必填沒答、答案不合格式都是 422 |
| GET | `/api/me/feedback` | | `EventSummary[]`，自己可以填寫（`OPEN`）的活動，最近結束的在前；不是學生回 `[]` |
| GET | `/api/manage/events/{id}/feedback` | | `FeedbackReport`；權限同名單 |
| PUT | `/api/manage/events/{id}/feedback` | `{ questions: Question[] }` | `FeedbackReport`；建立或整份取代，開放狀態不變；權限同編輯活動；已有人填寫 422「已經有人填寫，不能修改題目」 |
| POST | `/api/manage/events/{id}/feedback/open` | | `FeedbackReport`；開放填寫並推播通知；權限同編輯活動；活動還沒開始、已取消、已經開放中都是 422 |
| POST | `/api/manage/events/{id}/feedback/close` | | `FeedbackReport`；停止填寫；權限同編輯活動；沒有開放中 422 |
| PUT | `/api/manage/events/{id}/feedback/certificate` | `{ required: boolean }` | `FeedbackReport`；設定填完問卷才能取得參與證明；權限同編輯活動 |
| DELETE | `/api/manage/events/{id}/feedback` | | `204`；權限同編輯活動 |
| GET | `/api/manage/events/{id}/feedback.csv` | | CSV 檔：報名名單的欄位（同 `guests.csv`）加上「填答時間」和每題一欄；多選以「、」連接；沒填的人留空；權限同名單 |

```ts
type QuestionType = "TEXT" | "SINGLE" | "MULTI" | "RATING"; // 文字、單選、多選、1 到 5 分

type Question = {
  type: QuestionType;
  title: string;           // 去掉前後空白，1 到 100 字
  required: boolean;
  options: string[];       // SINGLE、MULTI：2 到 10 個，各 1 到 50 字、不可重複；TEXT、RATING 為 []（送了也會清掉）
};                         // 一份問卷 1 到 20 題

type FeedbackState =
  | "NOT_YET"              // 主辦者還沒開放
  | "OPEN"                 // 可以填寫
  | "ANSWERED"             // 已填寫
  | "CLOSED"               // 主辦者已停止（或開放後活動被取消）
  | "NOT_ELIGIBLE";        // 沒有報到（或不是學生）

type FeedbackForm = {
  event: EventSummary;
  questions: Question[];
  state: FeedbackState;
  stateLabel: string;      // 例：「已停止填寫」，可直接顯示
};

type QuestionResult = {
  answered: number;        // 這題有作答的人數
  counts: number[];        // SINGLE、MULTI：每個選項被選的次數，順序同 options；RATING：長度 5，1 到 5 分各幾人；TEXT：[]
  average: number | null;  // RATING 的平均（小數兩位）；其他題型或沒人作答為 null
  texts: string[];         // TEXT 的回答，依填寫時間先後；其他題型 []
};

type FeedbackReport = {
  event: EventDetail;
  survey: {                // null = 還沒有問卷
    questions: Question[];
    locked: boolean;       // 已有人填寫，不能改題目
    openedAt: string | null; // 最近一次開放的時間；null = 還沒開放過
    closedAt: string | null; // 停止的時間；開放中或還沒開放過為 null
    requiredForCertificate: boolean; // 填完問卷才能取得參與證明
  } | null;
  responses: number;       // 已填寫人數
  eligible: number;        // 報到人數，也就是可以填寫的人數
  results: QuestionResult[]; // 順序同 questions；沒有問卷為 []
};
```

- `answers[i]` 是第 i 題的回答，沒作答給 `[]`：TEXT `["文字"]`（1000 字內，空白視為沒作答）、SINGLE `["選項原文"]`、MULTI 選項陣列（重複的會去掉，依選項順序存）、RATING `["1"]` 到 `["5"]`
- `answers` 長度要等於題數；必填題沒答、選項不在清單內、分數不在 1 到 5 都是 422
- 422 的 `detail`：狀態不是 `OPEN` 時為對應的說明（例：「已經填寫過了」「報到過的參加者才能填寫」「活動結束後才能填寫」「填寫期限已過」）

## 管理員（ADM）

| 方法 | 路徑 | 請求 | 回應 |
|---|---|---|---|
| GET | `/api/admin/units` | | `Unit[]`，含停用 |
| POST | `/api/admin/units` | `UnitInput` | `Unit` |
| PUT | `/api/admin/units/{id}` | `UnitInput` | `Unit` |
| PUT | `/api/admin/units/{id}/active` | `{ active }` | `Unit` |
| GET | `/api/admin/units/{id}/members` | | `{ email: string; grantedAt: string }[]` |
| POST | `/api/admin/units/{id}/members` | `{ email }` | `204` |
| DELETE | `/api/admin/units/{id}/members/{email}` | | `204` |
| POST | `/api/admin/units/import` | `multipart/form-data`，欄位 `file` | `{ added: number }`；有錯時 422 帶 `errors` |

```ts
type UnitInput = { name: string; type: Unit["type"]; description: string; color: string }; // color: #RRGGBB
```
