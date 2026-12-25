# KoiKoi（來來/鯉聚）規格書

| 項目 | 內容 |
|---|---|
| 版本 | v0.6 草案 |
| 日期 | 2026-12-19 |
| 定位 | 正式專案；第一個里程碑（M1）同時作為 115-1 物件導向程式語言期末作業 |
| 課程專案名稱 | Campus Event Management System |
| 目標平台 | iOS 為主的 PWA；Android 與桌面瀏覽器次之 |
| M1 期限 | 2026-12-31 12:00（課程繳交） |

---

## 1. 產品概述

### 1.1 定位

> 雲科的活動入口：看到活動 → 報名 → 現場報到 → 留下參與紀錄。

報名本身 Google 表單已經做得到。本平台的價值在報名之後：**防代簽的現場報到**，以及**可信的個人參與紀錄**。

### 1.2 名稱

**KoiKoi（來來/鯉聚）**

- 日文「こいこい」是花牌術語，字面意思是「來吧、來吧」，招呼同學快來參加活動
- 英文 Koi 是錦鯉；中文諧音「快快」「聚聚」
- 錦鯉總是成群在池中悠游（雲科校園水池也有魚群），象徵好運與活力。發起一場活動、喊一聲 KoiKoi，大家就聚過來

### 1.3 要解決的問題

| 環節 | 現況 | 問題 |
|---|---|---|
| 得知活動 | FB/IG、LINE 群、公佈欄、學校信箱公告 | 散在各處，常常錯過 |
| 報名 | Google 表單 | 額滿要手動關閉，名單要自己整理 |
| 現場 | 紙本簽到表 | 代簽、事後要手動打成 Excel |
| 事後 | 參與證明、時數 | 要找主辦單位一個一個開 |
| 換屆 | 帳號、表單跟著幹部個人走 | 每年交接都斷一次 |

### 1.4 範圍

**包含**：學校信箱登入、單位與主辦者指派、活動管理、報名、動態 QR 報到、個人參與紀錄、PWA（含推播）。

**不包含**：原生 app、付費活動、多校、Discord / LINE / Minecraft 整合（列入第 17 章未來規劃）。

### 1.5 設計原則

1. **核心與介面分離**：規則全部寫在不相依框架的 `core` 模組；網站只是呼叫它的介面層。
2. **iOS 優先**：每個功能都先在 iPhone 的主畫面 app 模式下驗證。
3. **介面自己說話**：元素精簡，不放引導用說明文字，用版面和狀態表達（例：額滿時報名按鈕直接變成「額滿」）。
4. **個資最小化**：只收集必要資料，預設不公開。

---

## 2. 使用者與權限

### 2.1 身分（由信箱決定，不會改變）

| 身分 | 判定 | 可登入 |
|---|---|---|
| 學生 Student | 信箱帳號符合學號格式 `^[A-Za-z]\d{8}$` | 一律可以 |
| 教職員 / 單位帳號 Staff | 其他 `@yuntech.edu.tw` 信箱（例：課指組公務信箱） | 只有被指派為管理員或主辦者時可以 |

- 網域完全相符，不接受子網域；大小寫不分；學號一律轉成大寫
- 其他網域一律拒絕

### 2.2 權限角色（由管理員指派，會變動）

| 角色 | 範圍 | 指派方式 |
|---|---|---|
| 系統管理員 Admin | 全系統 | 初始名單由環境變數 `KOIKOI_ADMIN_EMAILS` 設定；之後由管理員在後台指派 |
| 主辦者 Organizer | 單一單位 | 管理員在後台把信箱加入某單位 |

- 一個人可以同時是多個單位的主辦者
- 指派以**信箱**為準，可以在對方第一次登入前先指派
- 學生被指派為社團主辦者後仍可報名活動（包含自己單位的活動），但不能替自己報到（5.4、5.6）
- 換屆時，管理員移除舊幹部、加入新幹部，單位的活動與紀錄不受影響

### 2.3 權限表

| 功能 | 訪客 | 學生 | 主辦者（本單位） | 管理員 |
|---|:-:|:-:|:-:|:-:|
| 瀏覽活動、單位頁 | ✓ | ✓ | ✓ | ✓ |
| 報名、取消報名、出示報到碼 | | ✓ | 限學生身分 | 限學生身分 |
| 個人參與紀錄 | | ✓ | 限學生身分 | 限學生身分 |
| 建立、編輯、取消活動 | | | ✓ | ✓ |
| 掃描報到、手動報到 | | | ✓ | ✓ |
| 查看、匯出報名名單 | | | ✓ | ✓ |
| 發布、刪除單位公告 | | | ✓ | ✓ |
| 建立、停用單位 | | | | ✓ |
| 指派主辦者與管理員 | | | | ✓ |
| 停用帳號、下架活動、查看稽核紀錄 | | | | ✓ |

能不能報名只看身分（2.1），與角色無關。管理員可以管理所有單位的活動。

所有權限檢查都在 `core` 進行，不只靠畫面隱藏按鈕。

---

## 3. 單位

- 類型：行政單位（例：課外活動指導組）、系所、學生自治組織、社團
- 欄位：名稱、類型、簡介、代表色
- 只有管理員能建立、編輯、停用單位
- 每個單位有公開的單位頁，列出即將舉行與過去的活動
- 活動屬於單位而不是個人；同單位的所有主辦者都能管理該單位的活動
- 停用的單位不能再建立活動，既有活動與紀錄保留

---

## 4. 功能需求

里程碑：**M1** 課程繳交版（2026-12-31）；**M2** 正式上線（2027 年 2 月開學前）；**M3** 之後。

### 4.1 登入與帳號（AUTH）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| AUTH-01 | 輸入學校信箱，寄出 6 碼英數驗證碼 | M1 |
| AUTH-02 | 依 2.1 判定能否登入，不符合時不寄信並顯示原因 | M1 |
| AUTH-03 | 輸入驗證碼登入；首次登入填姓名並同意個資告知 | M1 |
| AUTH-04 | 登出 | M1 |
| AUTH-05 | 開發模式：驗證碼印在 server log，不寄信 | M1 |
| AUTH-06 | 登入狀態保持 30 天（每次使用重新計算，session 存在資料庫），PWA 不用常常重新登入 | M1 |
| AUTH-07 | 登出所有裝置 | M2 |
| AUTH-08 | 刪除帳號、下載個人資料 | M2 |

### 4.2 管理員後台（ADM）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| ADM-01 | 建立、編輯、停用單位 | M1 |
| ADM-02 | 指派、移除單位主辦者（輸入信箱） | M1 |
| ADM-03 | 指派、移除管理員 | M2 |
| ADM-04 | 停用使用者帳號 | M2 |
| ADM-05 | 下架活動 | M2 |
| ADM-06 | 查看稽核紀錄 | M2 |
| ADM-07 | 以 CSV 批次匯入單位與主辦者（9.2） | M1 |
| ADM-08 | 匯出活動與出席統計 CSV | M2 |

### 4.3 活動管理（EVT）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| EVT-01 | 建立活動：單位、標題、說明、開始時間、結束時間、地點、名額、認證時數（選填） | M1 |
| EVT-02 | 編輯活動 | M1 |
| EVT-03 | 取消活動（保留紀錄） | M1 |
| EVT-04 | 單位活動管理列表：報名人數、報到人數 | M1 |
| EVT-05 | 報名名單（含報到狀態）與匯出 CSV | M1 |
| EVT-06 | 封面圖片：沒有橫幅時依活動資料自動產生，用於活動頁與分享預覽；主辦者可選版型（分欄、大標題、置中）與顏色，編輯時即時預覽 | M2 |
| EVT-07 | 候補名單與自動遞補 | M2 |
| EVT-08 | 發訊息給所有報名者 | M2 |
| EVT-09 | 報名自訂問題（例：葷素）、需核准的活動 | M3 |
| EVT-10 | AI 依主辦者寫的說明補齊活動欄位（名稱、分類、地點、時間、名額、時數）、改寫介紹並產生圖片：日期由程式換算，不確定的欄位留空；只填空著的欄位，可還原，主辦者確認後才存檔；圖片每人每天有上限 | M1 |
| EVT-11 | 主辦者上傳圖片：橫幅（1200×630，取代自動封面）與圖示（正方形，放在自動封面與列表縮圖），上傳前可拖曳縮放裁切、之後可重新調整；和 AI 圖片共用每天的上限 | M1 |
| EVT-12 | 私人活動：主辦者設定邀請碼，活動不出現在首頁、搜尋與單位頁，只能從連結進入；報名要輸入邀請碼（不分大小寫），每人每場猜錯 10 次就不能再試，邀請碼只有主辦者看得到 | M1 |
| EVT-13 | 活動分類：建立、編輯時選一個分類（講座、工作坊、說明會、競賽、志工服務、運動、藝文、交流聯誼、其他），沒選為「其他」 | M1 |
| EVT-14 | 單位公告：主辦者與管理員以單位名義發布、刪除公告（標題 40 字內、內容 300 字內），顯示到指定日期當天為止，最多 60 天；停用的單位不能發布，既有公告也不再顯示 | M1 |

### 4.4 瀏覽（BRW）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| BRW-01 | 首頁：即將舉行的公開活動，依開始時間排序 | M1 |
| BRW-02 | 活動頁：狀態、剩餘名額、主辦單位、報名按鈕 | M1 |
| BRW-03 | 單位頁：單位的公開活動 | M1 |
| BRW-04 | 關鍵字搜尋、依日期與單位篩選 | M1 |
| BRW-05 | 追蹤單位，有新活動時通知 | M2 |
| BRW-06 | 分享活動：活動頁與主辦者的管理頁有「分享」，手機叫出系統分享選單、其他瀏覽器複製連結；連結貼到 LINE 等 App 會顯示封面、標題、時間與地點 | M1 |
| BRW-07 | 依活動分類篩選，可以和關鍵字一起用 | M1 |
| BRW-08 | 首頁顯示還在期限內的單位公告，新的在前 | M1 |
| BRW-09 | 用一句話找活動（例：「這週末可以拿時數的活動」「想學樂器」）：關鍵字找不到且已登入時才使用；日期與時數由程式判斷，主題由 AI 從公開活動挑選，只送活動資料、不送使用者資料；每人每天有上限，AI 無法使用時當成找不到 | M1 |

### 4.5 報名（REG）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| REG-01 | 報名、取消報名、額滿拒絕 | M1 |
| REG-02 | 我的活動：即將參加的活動與報到碼入口 | M1 |
| REG-03 | 單一活動加入行事曆（.ics） | M2 |
| REG-04 | 個人行事曆訂閱網址，報名的活動自動出現在手機行事曆 | M2 |

### 4.6 報到（CHK）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| CHK-01 | 學生出示動態報到碼（QR code 每 15 秒更換；M1 由伺服器產生，需要網路） | M1 |
| CHK-02 | 報到碼改由手機上的金鑰產生，並綁定單一裝置（5.3） | M2 |
| CHK-03 | 主辦者用手機相機連續掃描報到 | M1 |
| CHK-04 | 手動報到（學生手機沒電時，以學號搜尋；活動結束後 7 天內可補登） | M1 |
| CHK-05 | 主辦者撤銷誤報到 | M1 |
| CHK-06 | 沒有網路時仍可出示報到碼 | M2 |

### 4.7 個人檔案（PRF）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| PRF-01 | 參與紀錄：已報到的活動，依學期分組，顯示場次與認證時數合計 | M1 |
| PRF-02 | 缺席紀錄（只有本人看得到） | M1 |
| PRF-03 | 公開個人檔案（預設關閉） | M1 |
| PRF-04 | 參與證明，附驗證網址供他人查核 | M1 |
| PRF-05 | 匯出我的參與紀錄 CSV | M1 |
| PRF-06 | 自訂頭貼、姓名、自我介紹與 ID（公開檔案網址用自訂 ID，沒設定就用隨機編號），分享時有預覽圖 | M1 |

### 4.8 通知（NTF）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| NTF-01 | 推播通知（Web Push） | M1 |
| NTF-02 | 報名確認、取消確認 | M2 |
| NTF-03 | 活動前 1 天、1 小時提醒 | M2 |
| NTF-04 | 活動時間、地點變更與取消通知 | M1 |
| NTF-05 | 候補遞補通知 | M2 |
| NTF-06 | 依使用者設定選擇推播或 email；推播失敗改寄 email | M2 |

### 4.9 PWA（APP）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| APP-01 | Web App Manifest、圖示、主畫面全螢幕模式 | M1 |
| APP-02 | 加入主畫面教學（見 7.2） | M1 |
| APP-03 | Service Worker：離線殼層、報到碼離線可用 | M2 |

### 4.10 回饋問卷（FBK）

| 編號 | 需求 | 里程碑 |
|---|---|:-:|
| FBK-01 | 主辦者可替活動加一份回饋問卷（選用），題型有文字、單選、多選、1 到 5 分，可設必填 | M1 |
| FBK-02 | 主辦者可事先建好問卷，活動開始後自行開放、停止填寫；開放時推播通知報到過、還沒填的參加者 | M1 |
| FBK-03 | 開放期間報到過的參加者填寫一次；活動頁與「我的活動」列出待填問卷 | M1 |
| FBK-04 | 統計報表：填寫率、每題的分布與平均、文字回答 | M1 |
| FBK-05 | 匯出 CSV：報名名單加上每個人的回答 | M1 |
| FBK-06 | 主辦者可設定填完問卷才能取得參與證明 | M1 |

---

## 5. 報到設計

### 5.1 目標

主辦者掃學生的 QR code，不是學生掃主辦者的，這樣人一定要在現場。QR code 每 15 秒更換（rolling code），舊的截圖很快就失效。

| 威脅 | 對策 |
|---|---|
| 傳舊截圖或固定不變的報到碼 | 一個報到碼最多 30 秒內有效（5.2） |
| 同一個報到碼重複使用 | 成功使用過的時段不能再用（5.4） |
| 把產生報到碼的金鑰複製到別支手機 | M1 金鑰只在伺服器；M2 改用手機上不可匯出的私鑰（5.3） |
| 主辦者替自己報到 | 掃描與手動報到都拒絕操作者本人（5.4、5.6） |
| 本人配合，即時把畫面傳給現場的朋友 | 技術上無法完全防止；掃描結果顯示姓名與學號，重要活動由主辦者核對學生證 |

### 5.2 M1：伺服器產生報到碼

- 每位學生有一個隨機 `ticketId`（128 bit），不含學號，QR code 被看到也不會洩漏身分
- 每 15 秒一個時段 `step`。伺服器以只有自己持有的金鑰計算 `HMAC-SHA256(ticketId‖step)`，取前 16 bytes 作為驗證碼
- QR code 內容：`KOI1.{ticketId}.{step}.{mac}`
- 報到碼頁每 15 秒向伺服器取一次新碼，所以出示時需要網路
- 伺服器只接受目前時段與前一個時段：一個碼從產生到失效最多 30 秒
- 時段一律以伺服器時間計算，不受手機時鐘影響

### 5.3 M2：手機上的金鑰（離線可用）

1. 學生在主畫面 app 中按「在這支手機使用報到碼」，並重新輸入一次信箱驗證碼
2. 手機以 Web Crypto 產生 ECDSA P-256 金鑰對，私鑰設為不可匯出（non-extractable）並存在 IndexedDB，只把公鑰上傳伺服器
3. 伺服器產生新的 `ticketId`，舊的立即作廢
4. QR code 內容改為 `KOI2.{ticketId}.{step}.{signature}`，簽章對象為 `ticketId‖step`，伺服器用公鑰驗證
5. 手機以上次連線時記錄的伺服器時間差計算 `step`；伺服器接受前後各一個時段，容許離線時的時鐘誤差
6. 只能在主畫面 app 中綁定：Safari 與主畫面 app 的儲存空間分開，而且 Safari 的網站資料可能在一段時間未造訪後被清除
7. 換手機寫入稽核紀錄；24 小時內換過手機的學生，掃描結果會標示「最近更換裝置」

### 5.4 掃描驗證

主辦者的掃描頁把 QR code 內容和活動編號送到伺服器，依序檢查：

| 順序 | 檢查 | 失敗時顯示 |
|:-:|---|---|
| 1 | 掃描者對此活動有報到權限 | 無權限 |
| 2 | `Event.isCheckInOpen(now)`：活動未取消，且在報到時間內（開始前 60 分鐘至結束） | 不在報到時間 |
| 3 | `ticketId` 存在且未作廢 | 無效的報到碼 |
| 4 | 報到碼持有人不是掃描者本人 | 不能替自己報到 |
| 5 | 此學生有報名此活動，且未取消 | 未報名此活動 |
| 6 | 尚未報到。若已報到，直接顯示「已報到」與報到時間，不再檢查碼 | 已報到 |
| 7 | 驗證碼正確、在有效時段內，且時段大於這張票上次成功使用的時段 | 報到碼已過期 |

全部通過才記錄報到：時間、掃描者、方式（QR），並把這張票的 `lastUsedStep` 更新為該時段。

### 5.5 掃描畫面

- 主辦者按「開始掃描」才開啟相機；這一下同時解鎖提示音，因為 iOS 的網頁音效必須由使用者點擊觸發
- 連續掃描；同一個 `ticketId` 30 秒內重複掃到，只顯示上一次的結果
- 結果以全螢幕顏色、圖示和文字同時表達，不能只靠顏色。iOS 的提示音會被靜音開關關掉，網頁也無法震動，所以畫面是主要訊號
- 成功時顯示姓名與學號
- 畫面顯示目前報到人數 / 報名人數
- 掃描需要網路；離線時直接顯示無法報到（離線掃描列入 M3 評估）

### 5.6 手動報到與撤銷

- 手動報到：以學號或姓名搜尋報名者，記錄方式為「手動」與操作者
- 撤銷報到：需填原因
- 兩者都可在活動開始前 60 分鐘到結束後 7 天內進行，讓手機沒電的學生事後補登
- 不能替自己手動報到或撤銷
- 全部寫入稽核紀錄

### 5.7 iOS 注意事項

- 報到碼頁面固定黑字白底（深色模式也一樣），QR code 盡量放大，因為網頁無法調整螢幕亮度
- 報到碼頁與掃描頁使用 Screen Wake Lock，避免螢幕自動關閉（先偵測是否支援）
- Safari 不支援 `BarcodeDetector`，掃描改用 `getUserMedia` 搭配 JavaScript QR 解碼函式庫
- 相機只能在 HTTPS 頁面使用；用 `http://` 加區網 IP 開啟時，iPhone 拿不到相機（見 15.1 的 M1 測試環境）
- iOS 可能在每次開啟時重新詢問相機權限，需實機確認

---

## 6. 個人檔案

### 6.1 內容

| 區塊 | 內容 | 誰看得到 |
|---|---|---|
| 基本資料 | 頭貼、姓名、自我介紹（150 字內） | 本人；頭貼與姓名給報名活動的主辦者（報到時對臉）；公開檔案開啟時所有人 |
| 學號 | | 本人與報名活動的主辦者 |
| 統計 | 累計參加場次、累計認證時數、本學期場次 | 本人；公開檔案開啟時所有人 |
| 參與紀錄 | 已報到的活動，依學期分組：活動名稱、單位、日期、認證時數 | 本人；公開檔案開啟時所有人 |
| 即將參加 | 已報名、尚未開始的活動 | 本人 |
| 缺席 | 有報名、活動已結束、沒有報到 | 本人 |

- 公開檔案在 `/users/{自訂 ID 或編號}`，只顯示頭貼、姓名、自我介紹、統計與參與紀錄，不顯示學號、即將參加與缺席；私人活動不列入（統計也不算）
- 頭貼由瀏覽器裁成 512×512 JPEG 再上傳，和活動圖片共用每天上限；換掉的舊圖一天後清掉
- 認證時數由主辦者在活動上設定；沒設定的活動只計場次

### 6.2 學期計算

依活動開始日期：

- 8 月至隔年 1 月 → 上學期，學年度 = 8 月所在年份 − 1911
- 2 月至 7 月 → 下學期，學年度 = 該年份 − 1912

例：2026-10-15 → 115-1；2027-01-10 → 115-1；2027-03-01 → 115-2。實際學期起訖以學校行事曆為準（待確認）。

---

## 7. PWA 與 iOS

### 7.1 支援範圍

- 主要：iOS 16.4 以上的 Safari 與主畫面 app（16.4 是 iOS 網頁推播的最低版本），以最新版 iOS 實機測試
- 次要：Android Chrome、桌面瀏覽器
- 全站 HTTPS（Service Worker、相機、推播、Web Crypto 都需要）

### 7.2 安裝

- iOS 沒有讓網頁觸發安裝的 API，只能由使用者在分享選單中「加入主畫面」
- 教學頁 `/install`：依裝置先顯示 iPhone/iPad 或 Android 的步驟，偵測到的瀏覽器（Safari、iOS 的 Chrome、Android 的 Chrome、三星網際網路）排第一；Android 的 Chrome 可以直接按「安裝 KoiKoi」；在 LINE 等 App 的內建瀏覽器中，先請使用者改用瀏覽器開啟
- 入口：已報名的活動頁在還收不到推播時顯示「加入主畫面才收得到通知」，個人檔案頁也有「加入主畫面」
- 已在主畫面模式中（`display-mode: standalone`）不顯示入口

### 7.3 登入

- **Safari 與主畫面 app 的儲存空間是分開的**，安裝後要在 app 內重新登入一次
- 因此登入用 6 位數驗證碼，而不是登入連結：信裡的連結會在 Safari 開啟，登入狀態不會回到 app
- 驗證碼使用單一輸入框：`type="text" inputmode="numeric" autocomplete="one-time-code"`，不拆成 6 格
- iOS 17 起可從「郵件」App 自動帶入驗證碼，需實機確認在主畫面模式下是否有效

### 7.4 推播

- iOS 只有加入主畫面後才能收推播
- 只在使用者主動操作時詢問權限：已報名的活動頁有「活動異動時通知我」，不在第一次開啟時詢問
- M1 只通知活動的時間、地點變更與取消；只改標題、說明、名額不通知
- 登出時取消這台裝置的訂閱，換人登入不會收到前一位的通知
- 推播失敗或未授權時，改寄 email（M2）

### 7.5 畫面

- `viewport-fit=cover` 並以 `env(safe-area-inset-*)` 避開瀏海與底部橫條
- 主畫面模式下使用底部分頁列，分頁依身分與角色決定（見 11.3）
- 跨頁轉場動畫：`@view-transition`（Safari 18.2 以上），不支援的瀏覽器直接換頁；尊重 `prefers-reduced-motion`
- 支援深色模式
- 文字輸入框字級至少 16px，避免 iOS 自動放大

---

## 8. 系統架構

### 8.1 架構圖

```
 iPhone (PWA) ---HTTPS---> server (Spring Boot) ---> core (pure Java) ---> Storage
 web (React SPA)             - api (JSON)                                  PostgreSQL
   - routes (pages)          - security                                    (CSV import/export)
   - ticket (rolling QR)     - mail ---------------> Email provider
   - scanner                 - push ---------------> Web Push service (Apple / Google)
   - sw.js (push)
```

- 前後端分離：`web/` 是靜態的 React SPA，只透過 `/api` 的 JSON 跟 `server` 溝通（合約見 `docs/api.md`）；正式環境放在同一個網域，不需要 CORS
- `core` 不相依 Spring，所有外部功能透過介面呼叫

### 8.2 模組與目錄

```
koikoi/
├── core/src/main/java/koikoi/core/
│   ├── user/          User、Student、Staff、Role、AdminRole、OrganizerRole
│   ├── unit/          Unit
│   ├── event/         Event、Registration、Registerable、EventStatus
│   ├── checkin/       Ticket、RollingCode、CheckInMethod、RollingQrCheckIn、ManualCheckIn
│   ├── profile/       Semester、ParticipationSummary
│   ├── search/        EventQuery、EventMatcher
│   ├── auth/          OtpStore、IdentityResolver、MailSender
│   ├── notify/        Notification、NotificationChannel
│   ├── audit/         AuditLog
│   ├── repository/    Repository、TransactionRunner（介面）
│   ├── csv/           CsvImporter、CsvExporter 與各實作
│   ├── service/
│   └── exception/
├── server/src/main/java/koikoi/server/
│   ├── api/  security/  mail/  config/  push/
│   ├── ai/            TextModel、ImageModel、Ollama、Gemini、OpenAi、AiEventMatcher
│   ├── persistence/   JdbcRepository 與各實作、SpringTransactionRunner
│   └── resources/
│       ├── db/migration/   Flyway 資料庫結構
│       ├── db/seed/        示範資料（只在開發模式載入）
├── web/                React SPA（Vite）
│   ├── src/routes/     各頁面（探索、登入、我的活動、報到碼、管理、掃描、管理員）
│   ├── src/api.ts      呼叫 /api 與型別
│   └── public/         manifest.webmanifest、圖示、sw.js
├── compose.yaml       開發用 PostgreSQL
└── .env.example
```

### 8.3 技術選型

| 項目 | 選擇 | 理由 |
|---|---|---|
| 語言 | Java 25（LTS） | 目前最新 LTS |
| 建置 | Gradle 多模組 | 分開 `core` 與 `server` |
| 框架 | Spring Boot 4.2 | 4.0 的支援期到 2026-12-31 為止 |
| 頁面 | React 19 + Vite + React Router（SPA） | 前後端分離；輸出靜態檔，適合 PWA；不需要另外跑 Node 伺服器（所以不用 Next.js）；跨頁轉場用 View Transitions |
| 安全 | Spring Security（session、CSRF） | |
| 資料庫 | PostgreSQL（最新主要版本）；Flyway 管理結構；Spring `JdbcClient` 存取；Spring Session JDBC 保存登入狀態 | 正式專案需要交易、約束與備份；SQL 寫明，不用 ORM |
| CSV | Apache Commons CSV 搭配 `BufferedReader` / `PrintWriter` | 只用於匯入匯出，處理逗號、換行、引號跳脫 |
| 開發環境 | Docker Compose；Spring Boot 啟動時自動帶起 PostgreSQL | 一個指令就能跑 |
| 寄信 | Spring Boot Mail；M2 改用交易型寄信服務（設定 SPF / DKIM） | 個人 Gmail 每日寄送量有限，且容易被當成垃圾信 |
| 推播 | `com.interaso:webpush`（VAPID、aes128gcm），只依賴 kotlin-stdlib，加密用 JDK 內建 | `nl.martijndwars:web-push` 還綁著 2021 年的 BouncyCastle 1.70 |
| QR code | 現成的 JavaScript 產生與解碼函式庫 | Safari 沒有 `BarcodeDetector` |
| AI 文字 | 自架 Ollama（`qwen3.5:9b`）或 Gemini Interactions API（store: false），由設定決定；以 JDK `HttpClient` 呼叫 | 請求很少，不值得多一個 SDK 依賴；自架時資料不離開自己的主機 |
| AI 圖片 | OpenAI Images API（`gpt-image-2.5-flare`，低畫質）或 Gemini Interactions API，有 OpenAI 金鑰時用 OpenAI | Ollama 上的模型不能產生圖片；OpenAI 低畫質一張約 US$0.006，比 Gemini 便宜 |
| 測試 | JUnit；`core` 時間相關邏輯注入 `java.time.Clock`；資料庫測試用 Testcontainers | |

---

## 9. 資料設計

所有資料存在 PostgreSQL，結構以 Flyway migration 管理。CSV 只用於匯入與匯出（9.2）。

### 9.1 資料表

| 資料表 | 主要欄位 | 約束與備註 |
|---|---|---|
| `users` | id、email、name、identity（`STUDENT` / `STAFF`）、student_id、status（`ACTIVE` / `SUSPENDED`）、profile_public、consent_at、created_at | email 唯一 |
| `admins` | email、granted_by、granted_at | 加上環境變數的初始名單 |
| `units` | id、name、type、description、color、active、created_at | name 唯一 |
| `unit_members` | unit_id、email、granted_by、granted_at | (unit_id, email) 唯一；以信箱指派，可早於首次登入 |
| `events` | id、unit_id、title、description、location、start_time、end_time、capacity、credit_hours、image_id、banner_id、cover_color、cover_layout、category、cancelled、created_by、created_at、updated_at | capacity ≥ 1；end_time > start_time；image_id、banner_id 參照 `images`，可為 null；cover_color 為 null 時用單位代表色；cover_layout 為 SPLIT、POSTER 或 CENTER，預設 SPLIT；category 為分類代碼，預設 OTHER |
| `announcements` | id、unit_id、title、body、show_until（date）、created_by、created_at | 單位公告；刪除時直接刪掉，紀錄在 `audit_log` |
| `images` | id、created_by、created_at、content_type、content（bytea） | 活動圖片（主辦者上傳或 AI 產生）；沒有活動用到的草稿超過一天刪除 |
| `registrations` | event_id、user_id、status（`REGISTERED` / `CANCELLED`）、registered_at、cancelled_at、checked_in_at、check_in_type（`QR` / `MANUAL`）、checked_in_by、certificate_code、certificate_issued_at | (event_id, user_id) 唯一；certificate_code 是參與證明的隨機驗證碼，第一次取得時產生，唯一 |
| `surveys` | event_id、questions（JSON 文字）、opened_at、closed_at、required_for_certificate、updated_by、updated_at | 每場活動最多一份；有人填寫後不能改題目；opened_at 為 null 表示還沒開放；required_for_certificate 為 true 時填完問卷才能取得參與證明 |
| `survey_responses` | event_id、user_id、answers（JSON 文字，依題目順序）、submitted_at | (event_id, user_id) 唯一；刪除問卷時一併刪除 |
| `tickets` | ticket_id、user_id、last_used_step；M2 加上 public_key、bound_at、revoked_at | 每人最多一張有效票 |
| `audit_log` | time、actor、action、target、detail | 應用程式只新增，不提供修改與刪除 |

- 登入狀態由 Spring Session JDBC 存在資料庫，server 重啟不會登出
- 驗證碼存在記憶體，不進資料庫（M1、M2 都是單一主機）
- 時間欄位用 `timestamptz`；`core` 以 `Asia/Taipei` 的 `LocalDateTime` 計算與顯示
- 開發模式第一次啟動時載入 `db/seed/` 的示範資料

### 9.2 CSV 匯入匯出

| 功能 | 方向 | 使用者 | 欄位 | 里程碑 |
|---|---|---|---|:-:|
| 單位與主辦者 | 匯入 | 管理員 | 單位名稱、單位類型、主辦者信箱 | M1 |
| 報名名單 | 匯出 | 主辦者 | 學號、姓名、Email、報名時間、報到時間、報到方式 | M1 |
| 我的參與紀錄 | 匯出 | 學生 | 學期、活動、單位、日期、認證時數 | M1 |
| 回饋問卷 | 匯出 | 主辦者 | 報名名單的欄位、填答時間、每題一欄（題目前加題號） | M1 |
| 活動與出席統計 | 匯出 | 管理員 | 單位、活動、日期、名額、報名數、報到數 | M2 |

**匯入**

- 編碼：有 UTF-8 BOM 或能以 UTF-8 正確解碼就用 UTF-8，否則以 Big5（MS950）讀取。台灣的 Windows Excel 另存「CSV」時預設是 Big5
- 第一列必須是欄位名稱；欄位順序不拘，名稱要對
- 先檢查全部資料列，有任何錯誤就整份不匯入，列出「第幾列、哪個欄位、原因」；全部正確才在同一個交易內寫入
- 單位已存在就沿用，主辦者已在該單位就略過，所以同一份檔案重複匯入結果相同
- 單檔上限 1 MB、5,000 列
- 匯入寫入稽核紀錄

**匯出**

- 檔案開頭加 UTF-8 BOM，Excel 開啟中文不會亂碼
- 以 `=`、`+`、`-`、`@` 開頭的欄位前加 `'`，防止試算表公式注入
- 寫完檢查 `PrintWriter.checkError()`，失敗時回報錯誤，不回傳不完整的檔案
- 匯出報名名單、回饋問卷與出席統計時寫入稽核紀錄

---

## 10. 業務規則

### 10.1 驗證碼

- 6 碼英數（大寫字母與數字，去掉易混淆的 0/O、1/I/L，不分大小寫），有效 5 分鐘，只存雜湊值
- 最多輸錯 5 次；同一信箱 60 秒內不能重寄，每小時最多 5 次
- M2 再加上同一 IP 的寬鬆上限：校園與行動網路常有很多人共用同一個對外 IP；放在反向代理後面時要正確讀取轉送的來源 IP
- 重新寄送後舊碼立即失效

### 10.2 活動

| 欄位 | 規則 |
|---|---|
| 標題 | 必填，50 字以內 |
| 說明 | 選填，2000 字以內；支援 Markdown：標題一律縮成同一級小標，連結限 http(s)、圖片限 https，表格與程式碼過寬時自己左右捲動；HTML 照原文顯示 |
| 地點 | 必填 |
| 開始時間 | 必填，建立與編輯時都須晚於現在 |
| 結束時間 | 必填，晚於開始時間 |
| 名額 | 必填，至少 1；編輯時不可小於目前報名人數 |
| 認證時數 | 選填，0.5 小時為單位，最多 24 |

- 只有尚未開始的活動可以編輯或取消
- 活動編號為 `E` 加 16 個隨機字元（Crockford base32，80 bits），使用者編號同樣格式、開頭為 `U`；看不出建立順序，私人活動與公開個人檔案的網址無法用猜的。示範資料的 `E0001`、`U0001` 等固定編號只在開發模式載入

### 10.3 活動狀態（計算而得，由上而下判定）

| 狀態 | 條件 | 可報名 | 可取消報名 | 可報到 |
|---|---|:-:|:-:|:-:|
| 已取消 | 主辦者取消 | | | |
| 已結束 | 現在 ≥ 結束時間 | | | |
| 進行中 | 開始時間 ≤ 現在 < 結束時間 | | | ✓ |
| 額滿 | 報名人數 ≥ 名額 | | ✓ | 開始前 60 分鐘起 |
| 開放報名 | 其他 | ✓ | ✓ | 開始前 60 分鐘起 |

### 10.4 報名與報到

- 只有學生身分能報名
- 同一學生在同一活動只有一筆紀錄；取消後可再報名
- 已報到後不能取消報名
- 報名者在個人紀錄中的狀態：即將參加 → 已報到 / 缺席（活動結束仍未報到）/ 已取消 / 活動已取消

### 10.5 帳號

- 姓名可以修改，修改寫入稽核紀錄；掃描報到時以學號為準
- 角色在每次請求時重新讀取，管理員移除角色後立即生效，不用等對方重新登入

---

## 11. 類別設計

### 11.1 類別圖：身分、角色與活動

```mermaid
classDiagram
    class User {
        <<abstract>>
        #String id
        #String email
        #String name
        #List~Role~ roles
        +canRegister() boolean
        +can(Action a, Unit u) boolean
        +getMenu() List~MenuItem~
    }
    class Student {
        -String studentId
        +registerEvent(Event e, LocalDateTime now) Registration
        +cancelEvent(Event e, LocalDateTime now)
    }
    class Staff
    User <|-- Student
    User <|-- Staff

    class Role {
        <<abstract>>
        +permits(Action a, Unit u) boolean
    }
    class AdminRole
    class OrganizerRole {
        -Unit unit
    }
    Role <|-- AdminRole
    Role <|-- OrganizerRole
    User "1" o-- "*" Role

    class Unit {
        -String id
        -String name
        -UnitType type
        -boolean active
    }
    OrganizerRole --> Unit

    class Registerable {
        <<interface>>
        +register(Student s, LocalDateTime now) Registration
        +cancel(Student s, LocalDateTime now)
        +isFull() boolean
        +remainingSeats() int
    }
    class Event {
        -String id
        -Unit unit
        -String title
        -LocalDateTime startTime
        -LocalDateTime endTime
        -int capacity
        -BigDecimal creditHours
        -boolean cancelled
        -List~Registration~ registrations
        +statusAt(LocalDateTime now) EventStatus
        +isCheckInOpen(LocalDateTime now) boolean
    }
    Registerable <|.. Event
    Event --> Unit
    class Registration {
        -Event event
        -Student student
        -RegistrationStatus status
        -LocalDateTime checkedInAt
        -CheckInType checkInType
        -User checkedInBy
        +checkIn(User by, CheckInType t, LocalDateTime now)
        +undoCheckIn(User by, String reason)
    }
    Event "1" o-- "*" Registration
    Student "1" -- "*" Registration

    class Ticket {
        -String ticketId
        -Student owner
        -long lastUsedStep
        +markUsed(long step)
    }
    Student "1" -- "0..1" Ticket
    class RollingCode {
        +codeFor(Ticket t, long step) String
        +verify(Ticket t, long step, String code, Instant now) boolean
    }

    class CheckInMethod {
        <<interface>>
        +resolve(CheckInRequest req, Event e) Registration
    }
    CheckInMethod <|.. RollingQrCheckIn
    CheckInMethod <|.. ManualCheckIn
    RollingQrCheckIn --> RollingCode
```

### 11.2 類別圖：儲存與外部介面

```mermaid
classDiagram
    class Repository {
        <<interface>>
        +findById(K id) Optional~T~
        +save(T item)
        +delete(K id)
    }
    class JdbcRepository {
        <<abstract>>
        #table() String
        #mapRow(ResultSet rs) T
        #toParams(T item) Map
    }
    Repository <|.. JdbcRepository
    JdbcRepository <|-- JdbcUserRepository
    JdbcRepository <|-- JdbcUnitRepository
    JdbcRepository <|-- JdbcEventRepository
    JdbcRepository <|-- JdbcRegistrationRepository
    JdbcRepository <|-- JdbcTicketRepository

    class TransactionRunner {
        <<interface>>
        +inTransaction(Supplier work) T
    }
    TransactionRunner <|.. SpringTransactionRunner

    class CsvImporter {
        <<abstract>>
        #header() String[]
        #parse(CSVRecord row) T
        +read(InputStream in) ImportResult
    }
    class CsvExporter {
        <<abstract>>
        #header() String[]
        #toRow(T item) List~String~
        +write(List~T~ items, OutputStream out)
    }
    CsvImporter <|-- UnitMemberImporter
    CsvExporter <|-- ParticipantExporter
    CsvExporter <|-- ParticipationExporter

    class AuditLog {
        +append(User actor, String action, String target, String detail)
    }

    class MailSender {
        <<interface>>
        +send(String to, String subject, String body)
    }
    MailSender <|.. SmtpMailSender
    MailSender <|.. LogMailSender

    class IdentityResolver {
        +resolve(String email) Optional~Identity~
    }

    class NotificationChannel {
        <<interface>>
        +send(List~User~ recipients, Notification n)
    }
    NotificationChannel <|.. WebPushChannel
    NotificationChannel <|.. EmailChannel

    class EventFinder {
        +find(User user, String text) List~Event~
    }
    class EventQuery {
        +parse(String text, LocalDate today)$ EventQuery
        +matches(Event e) boolean
    }
    class EventMatcher {
        <<interface>>
        +available() boolean
        +match(String topic, List~Event~ candidates) List~String~
    }
    class TextModel {
        <<interface>>
        +enabled() boolean
        +json(String prompt, Map schema, Duration timeout) JsonNode
    }
    class ImageModel {
        <<interface>>
        +enabled() boolean
        +image(String prompt) Image
    }
    EventFinder ..> EventQuery
    EventFinder --> EventMatcher
    EventMatcher <|.. AiEventMatcher
    AiEventMatcher --> TextModel
    TextModel <|.. Ollama
    TextModel <|.. Gemini
    ImageModel <|.. Gemini
    ImageModel <|.. OpenAi
```

- `Repository`、`TransactionRunner`、`CsvImporter`、`CsvExporter` 在 `core`；`JdbcRepository` 系列與 `SpringTransactionRunner` 在 `server`
- `NotificationChannel` 非同步送出、不丟例外，活動在交易 commit 後才通知；`WebPushChannel` 屬於 M1，`EmailChannel` 屬於 M2

### 11.3 OOP 重點

| 設計 | 說明 |
|---|---|
| 身分用繼承 | `Student`、`Staff` 繼承 `User`。身分由信箱決定、不會變，適合用類別表達；`Student.canRegister()` 回傳 `true`，`Staff` 回傳 `false` |
| 權限用 Role Object | 主辦者、管理員會隨換屆改變，不適合做成子類別。`User` 持有多個 `Role`，`User.can(action, unit)` 詢問每個角色的 `permits()`：`AdminRole` 全部允許，`OrganizerRole` 只允許自己的單位。題目建議的 `Organizer` 對應到 `OrganizerRole` |
| `getMenu()` 多型 | 選單由身分加上角色組成：學生有「探索、我的活動、個人檔案」；有主辦者或管理員角色再加「管理」；管理員的後台入口放在個人檔案頁。頁面只負責畫出來，對應題目的 `displayMenu()` |
| `Registerable` | `Event` 實作報名、取消與額滿檢查 |
| `CheckInMethod` | 報到方式的策略介面：`RollingQrCheckIn` 透過 `RollingCode` 驗證動態碼（M2 換成公鑰驗章，介面不變），`ManualCheckIn` 以學號查詢。之後要加刷學生證，只需新增一個實作 |
| `EventMatcher` 與 `TextModel` | 兩層介面分開「找活動需要什麼」和「用哪一家 AI」：`core` 的 `EventFinder` 只認得 `EventMatcher`；`server` 的 `AiEventMatcher` 再透過 `TextModel` 使用 `Ollama` 或 `Gemini`，換模型不用改業務規則。產生圖片另外透過 `ImageModel` 使用 `OpenAi` 或 `Gemini`，文字和圖片可以交給不同家 |
| Template Method | `CsvImporter` / `CsvExporter` 固定編碼判斷、逐列驗證、跳脫與寫檔流程，子類別只定義欄位；`JdbcRepository` 同理 |
| Repository | `core` 只依賴 `Repository` 與 `TransactionRunner` 介面，不認得資料庫；單元測試可以用記憶體版實作 |

### 11.4 交易與並行

- Service 透過 `TransactionRunner` 執行交易，`core` 不需要知道 Spring
- 報名：在交易中以 `SELECT ... FOR UPDATE` 鎖住該活動，計算有效報名數後才新增，確保不超額；`registrations` 的唯一約束防止重複報名
- 報到：`UPDATE ... WHERE checked_in_at IS NULL`，兩台手機同時掃到同一個人只會成功一次
- 報到碼重用：`UPDATE tickets SET last_used_step = ? WHERE ticket_id = ? AND last_used_step < ?`，更新筆數為 0 就視為已用過
- 報名時才把 `Event` 與它的報名紀錄一起載入；列表頁只查統計數字

### 11.5 例外

```
KoiKoiException                    訊息為可直接顯示的中文
├── ValidationException
├── NotFoundException
├── PermissionDeniedException
├── RegistrationException
│   ├── EventFullException
│   ├── EventClosedException
│   ├── AlreadyRegisteredException
│   └── NotRegisteredException
├── CheckInException
│   ├── InvalidTicketException
│   ├── TicketExpiredException
│   ├── CheckInClosedException
│   └── AlreadyCheckedInException
├── AuthException
│   ├── EmailNotAllowedException
│   ├── InvalidOtpException
│   └── OtpRateLimitException
├── CsvImportException             附上每一列的錯誤
├── DeliveryException
└── DataAccessException
```

---

## 12. 介面規格

### 12.1 底部分頁（主畫面模式）

| 分頁 | 誰看得到 | 內容 |
|---|---|---|
| 探索 | 所有人 | 即將舉行的活動、搜尋、單位 |
| 我的活動 | 學生 | 即將參加的活動，點進去出示報到碼 |
| 管理 | 主辦者、管理員 | 我負責的單位與活動（管理員為全部單位）、掃描報到 |
| 個人檔案 | 登入者 | 參與紀錄、設定；管理員的後台入口也在這裡 |

### 12.2 頁面

| 路徑 | 內容 | 權限 |
|---|---|---|
| `/` | 探索 | 所有人 |
| `/events/{id}` | 活動頁 | 所有人 |
| `/units/{id}` | 單位頁 | 所有人 |
| `/users/{自訂 ID 或編號}` | 公開個人檔案（本人開啟時） | 所有人 |
| `/login`、`/login/verify` | 登入 | 訪客 |
| `/welcome` | 首次登入：姓名、個資告知 | 登入者 |
| `/me/events` | 我的活動 | 學生 |
| `/me/ticket` | 我的報到碼 | 學生 |
| `/me/profile` | 個人檔案 | 登入者 |
| `/me/profile/edit` | 編輯頭貼、姓名、自我介紹、是否公開 | 登入者 |
| `/manage` | 管理主控台，模組欄常駐（活動、報到、公告、單位），預設進「活動」 | 主辦者、管理員 |
| `/manage/events` | 我負責的活動，可依單位篩選 | 主辦者、管理員 |
| `/manage/check-in` | 進行中與今天的活動，可報到的直接開掃描 | 主辦者、管理員 |
| `/manage/events/new`、`/manage/events/{id}/edit` | 建立、編輯活動 | 主辦者、管理員 |
| `/manage/events/{id}` | 名單、手動報到、匯出 | 主辦者、管理員 |
| `/manage/events/{id}/scan` | 掃描報到 | 主辦者、管理員 |
| `/manage/units`、`/manage/units/{id}` | 單位與主辦者指派 | 管理員 |

### 12.3 JSON API

M1 的完整合約（請求、回應、錯誤格式）在 `docs/api.md`。M2 再加：

| 方法 | 路徑 | 用途 |
|---|---|---|
| POST | `/api/tickets` | 綁定裝置並上傳公鑰（M2） |

---

## 13. 非功能需求

| 項目 | 要求 |
|---|---|
| 安全 | 全站 HTTPS；session cookie 設 `HttpOnly`、`Secure`、`SameSite=Lax`；CSRF 防護；登入成功更換 session ID；所有權限在 `core` 檢查 |
| 個資 | 依個人資料保護法，首次登入顯示告知事項（蒐集目的、資料類別、利用期間與方式、當事人權利）並記錄同意時間；主辦者只能看到自己單位活動的報名者；匯出名單寫入稽核紀錄；M2 提供刪除帳號與下載個人資料 |
| 稽核 | 指派角色、換手機、手動報到、撤銷報到、匯出名單、修改姓名、停用帳號都寫入 `audit_log` |
| 效能 | 熱門活動開放報名時，單一主機需承受每分鐘數百次報名；以資料庫交易與列鎖保證不超額（11.4） |
| 可用性 | M2 每日備份資料庫，並實際演練一次還原 |
| 無障礙 | 目標 WCAG 2.2 AA；報到結果不只靠顏色；觸控目標至少 44×44 px |
| 機密 | 一律從環境變數讀取；`.env` 不進 git |

---

## 14. 部署（M2）

- 一台主機或容器：Spring Boot + PostgreSQL，前面加反向代理處理 HTTPS
- 需要固定網域與 HTTPS 憑證（PWA 的必要條件）
- 寄信使用交易型寄信服務，並以自有網域設定 SPF、DKIM、DMARC；上線前實測能否送達學校信箱

---

## 15. 里程碑

### 15.1 M1 課程繳交版（12/19 – 12/31）

| 日期 | 內容 |
|---|---|
| 12/19 – 12/21 | `core`：身分、角色、單位、活動、報名、動態報到碼、單元測試；Flyway 資料庫結構 |
| 12/22 – 12/24 | 網站：登入、探索、活動頁、報名、管理員指派、主辦者建立活動；準備 iPhone 可用的 HTTPS 測試網址 |
| 12/25 – 12/27 | 報到碼、掃描報到、手動報到、個人檔案、CSV 匯入匯出、PWA 安裝 |
| 12/28 – 12/30 | iPhone 實機測試、UML、簡報、3 分鐘操作影片 |
| 12/31 上午 | 打包繳交 |

**M1 測試環境**：iPhone 的相機只能在 HTTPS 頁面使用，M1 需要一個 HTTPS 網址（例：HTTPS 通道服務，或部署到一台有憑證的主機）。

**給助教的執行方式**：安裝 Docker 後執行 `./gradlew :server:bootRun`，Spring Boot 會自動以 Docker Compose 啟動 PostgreSQL 並載入示範資料，之後在電腦瀏覽器即可使用全部功能。驗證碼印在 log，README 列出示範用的管理員、主辦者與學生信箱，不需要 email 或 iPhone。

時間不夠時的刪減順序（先砍前面的）：APP-02 安裝引導 → PRF-05 匯出參與紀錄 → BRW-04 搜尋篩選 → BRW-03 單位頁 → ADM-01 改用 ADM-07 匯入建立單位 → CHK-05 撤銷報到 → CHK-04 手動報到。動態報到碼、掃描報到、個人參與紀錄、管理員指派、名單匯出、單位與主辦者匯入不刪。

### 15.2 M2 正式上線（2027 年 1 – 2 月）

第 4 章所有標為 M2 的項目，加上部署、每日備份與交易型寄信。開學前先與課指組及 2 – 3 個社團試辦。

### 15.3 M3（115-2 學期中）

第 4 章標為 M3 的項目（報名自訂問題、需核准的活動），加上主辦者數據統計、離線掃描評估。

---

## 16. 課程需求對照（M1）

### 16.1 題目功能

| 題目要求 | 對應 |
|---|---|
| 建立、編輯活動 | EVT-01、EVT-02 |
| 刪除活動（選做） | EVT-03，以取消保留紀錄 |
| 依時間排序、查看詳細 | BRW-01、BRW-02 |
| 報名、額滿拒絕、取消報名 | REG-01 |
| 查詢個人報名紀錄 | REG-02、PRF-01 |
| 學號 / 員工編號登入 | 學號信箱；單位帳號以學校信箱取代員工編號 |
| 檔案儲存 | 資料存 PostgreSQL；檔案讀寫由 CSV 匯入匯出負責（9.2） |
| 進階：圖形介面 | PWA |
| 進階：帳號驗證 | 信箱驗證碼 |
| 進階：搜尋 | BRW-04 |
| 進階：匯出 CSV | EVT-05、PRF-05 |
| 進階：活動狀態 | 10.3 |

### 16.2 評分項目

| 評分項目 | 比重 | 對應 |
|---|:-:|---|
| OOP 設計 | 30% | 第 11 章：繼承、Role Object、介面、策略、樣板方法 |
| 功能實現 | 30% | 第 4 章所有 M1 項目 |
| 使用者介面 | 15% | iOS PWA、報到掃描 |
| 資料儲存與讀取 | 15% | PostgreSQL 交易與約束；CSV 匯入匯出使用 `BufferedReader` / `PrintWriter`，含編碼判斷、逐列驗證與錯誤回報 |
| 程式風格與註解 | 10% | Javadoc、`core` 與介面分離、單元測試 |

### 16.3 繳交內容

- 簡報：封面、功能架構圖、系統架構圖（8.1）、UML 類別圖（11.1、11.2）、開發心得
- 操作影片（3 分鐘內），建議腳本：管理員指派課指組帳號 → 課指組建立活動 → 學生在 iPhone 報名 → 現場出示動態報到碼 → 主辦者掃描成功 → 示範截圖過期無法報到 → 學生個人檔案出現這場活動
- 原始碼壓縮檔（不含 `.env`）

---

## 17. 未來整合

以下不在本版範圍，架構已預留：

- **Discord / LINE**：新增 `NotificationChannel` 實作
- **刷學生證報到**：新增 `CheckInMethod` 實作
- **Minecraft**：另行討論

---

## 18. 待確認事項

1. **學生信箱格式**：目前假設 `學號@yuntech.edu.tw`，學號為 1 個英文字母加 8 位數字。
2. **學期起訖**：6.2 的推算規則是否符合學校行事曆。
3. **iOS 實機確認**：郵件驗證碼自動帶入、相機權限是否每次詢問、Wake Lock 在主畫面模式是否有效、M2 的私鑰存在 IndexedDB 是否能長期保存。
