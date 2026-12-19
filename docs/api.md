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
| 401 | 沒有登入 |
| 403 | 沒有權限（`PermissionDeniedException`） |
| 404 | 找不到（`NotFoundException`） |
| 409 | 已報到；或兩個請求同時寫入同一筆資料 |
| 422 | 其他業務規則（欄位驗證、額滿、驗證碼錯誤……）；JSON 格式或欄位型別錯誤也是 422 |
| 503 | 寄信失敗 |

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
  status: EventStatus;
  statusLabel: string;     // 已取消、已結束、進行中、額滿、開放報名
};

type EventDetail = EventSummary & {
  description: string;
  canManage: boolean;      // 目前使用者可以編輯、看名單、掃描
  registration: {          // 目前使用者在這場活動的報名；沒報名或未登入為 null
    active: boolean;       // false = 已取消
    registeredAt: string;
    checkedInAt: string | null;
  } | null;
  canRegister: boolean;    // 現在按「報名」會被接受（學生、開放報名、沒有有效報名）
  canCancel: boolean;      // 現在可以取消報名（有效報名、尚未開始、尚未報到）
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
| GET | `/api/events` | `?q=&unitId=&from=YYYY-MM-DD&to=YYYY-MM-DD`，都可省略 | `EventSummary[]`，即將舉行，依開始時間 |
| GET | `/api/events/{id}` | | `EventDetail`（不需登入；登入時帶 `registration`） |
| GET | `/api/units` | | `Unit[]`，只有啟用中的單位 |
| GET | `/api/units/{id}` | | `{ unit: Unit, events: EventSummary[] }`，全部活動依開始時間 |

## 報名（REG）

| 方法 | 路徑 | 回應 |
|---|---|---|
| POST | `/api/events/{id}/registration` | `EventDetail` |
| DELETE | `/api/events/{id}/registration` | `EventDetail` |
| GET | `/api/me/events` | `{ event: EventSummary, checkedInAt: string \| null }[]`，即將參加（含已報到、還沒結束的）；只有學生，其他身分 403 |

## 個人檔案（PRF）

| 方法 | 路徑 | 回應 |
|---|---|---|
| GET | `/api/me/profile` | `Profile`（見下）；教職員沒有參與紀錄，回傳全部為 0 / 空陣列 |
| GET | `/api/me/participation.csv` | CSV 檔 |

```ts
type ProfileEvent = { id: string; title: string; unitName: string; startTime: string; creditHours: number | null };
type Profile = {
  totalCount: number;
  totalHours: number;
  thisSemesterCount: number;
  semesters: { semester: string; count: number; hours: number; events: ProfileEvent[] }[]; // 新到舊，例："115-1"
  absent: ProfileEvent[];  // 只有本人看得到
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
type CheckInResult = { name: string; studentId: string; checkedInAt: string; checkedIn: number; registered: number };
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
};
type Guest = {
  userId: string; studentId: string; name: string; email: string;
  registeredAt: string; checkedInAt: string | null; checkInType: "QR" | "MANUAL" | null; checkInLabel: string | null;
};
```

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
