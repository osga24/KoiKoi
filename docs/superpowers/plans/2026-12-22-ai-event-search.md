# 一句話找活動 實作計畫

**目標**：首頁關鍵字找不到時，登入者可以用一句話找到活動。
**設計**：[2026-12-22-ai-event-search-design.md](../specs/2026-12-22-ai-event-search-design.md)
**執行方式**：在同一個 session 依序完成，每個任務都跑完測試才往下。

## 共通限制

- `core` 不相依框架；時間一律由 `Clock` 或參數傳入。
- 每人每天 30 次、最多等 8 秒、最多送 50 場、說明取前 80 字。
- 實際的 Ollama 位址只放 `.env`。

## 任務 1：core

- [ ] `search/EventQuery`：`static EventQuery parse(String text, LocalDate today)`、`boolean matches(Event)`、`boolean hasTopic()`
- [ ] `search/EventMatcher`：`boolean available()`、`List<String> match(String topic, List<Event> candidates)`
- [ ] `service/EventFinder`：`List<Event> find(User user, String text)`
- [ ] 測試：`EventQueryTest`、`EventFinderTest`；驗證 `./gradlew :core:test`

## 任務 2：server

- [ ] `ai/TextModel`：`boolean enabled()`、`JsonNode json(String prompt, Map<String, Object> schema, Duration timeout)`；`Gemini`、`Ollama` 實作
- [ ] `ai/AiEventMatcher`；`CoreConfig` 註冊 `EventFinder`
- [ ] `POST /api/events/search`；`GET /api/manage/ai` 改為 `{ text, image }`
- [ ] 測試：新的 `EventSearchTest`（假 Ollama），更新 `AiTest`、`ApiTest`；驗證 `./gradlew :server:test`

## 任務 3：web

- [ ] `explore.tsx`：找不到且已登入時顯示「尋找中」，再換成結果
- [ ] `manage.tsx`：文字與圖片按鈕分開顯示
- [ ] 驗證 `pnpm test`、`pnpm build`、瀏覽器實際操作

## 任務 4：文件與實機

- [ ] `docs/spec.md`、`docs/api.md`、`README.md`、`CLAUDE.md`、`.env.example`
- [ ] 用真的 Ollama 跑 10 句，至少 8 句正確且都在 8 秒內

## 容易出錯的輸入（各有測試）

- 今天就是週日時說「這週末」：今天要算在內。
- 12 月底說「下週」、12 月說「下個月」：要跨年。
- 「不需要時數」：不能變成只找有時數的。
- 「有機農業」：不能因為去掉虛詞而變成「機農業」。
- AI 回傳沒送出去的編號或重複編號：丟掉。
