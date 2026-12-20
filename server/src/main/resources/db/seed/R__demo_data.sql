-- 開發模式的示範資料（application-dev.properties 才會載入）。重複執行不會覆蓋既有資料。
-- 編號帶前導零（U0001），序號產生的編號（U1）不會撞到。
-- 時間以第一次載入時為準；想要新的示範時間，清掉開發資料庫（docker compose down -v）再啟動。
-- 初始管理員 koikoi.admin 由 koikoi.admin-emails 設定，不在 admins 資料表。

INSERT INTO users (id, email, name, identity, student_id, consent_at, created_at) VALUES
    ('U0001', 'koikoi.admin@yuntech.edu.tw', '系統管理員',     'STAFF',   NULL,        now() - interval '30 days', now() - interval '30 days'),
    ('U0002', 'koikoi.osa@yuntech.edu.tw',   '課外活動指導組', 'STAFF',   NULL,        now() - interval '30 days', now() - interval '30 days'),
    ('U0003', 'z11300001@yuntech.edu.tw',    '林冠宇',         'STUDENT', 'Z11300001', now() - interval '30 days', now() - interval '30 days'),
    ('U0004', 'z11300002@yuntech.edu.tw',    '陳怡君',         'STUDENT', 'Z11300002', now() - interval '30 days', now() - interval '30 days'),
    ('U0005', 'z11300003@yuntech.edu.tw',    '張家豪',         'STUDENT', 'Z11300003', now() - interval '30 days', now() - interval '30 days'),
    ('U0006', 'z11300004@yuntech.edu.tw',    '黃詩涵',         'STUDENT', 'Z11300004', now() - interval '30 days', now() - interval '30 days')
ON CONFLICT DO NOTHING;

INSERT INTO units (id, name, type, description, color, created_at) VALUES
    ('G0001', '課外活動指導組', 'ADMINISTRATIVE',      '學務處課外活動指導組，負責社團輔導與全校性學生活動。', '#d9480f', now() - interval '30 days'),
    ('G0002', '資訊管理系',     'DEPARTMENT',          '資訊管理系系辦公室。',                                 '#1971c2', now() - interval '30 days'),
    ('G0003', '學生會',         'STUDENT_ASSOCIATION', '代表全體學生，反映校園生活與權益意見。',               '#7048e8', now() - interval '30 days'),
    ('G0004', '吉他社',         'CLUB',                '從零開始學吉他，每週二、四晚上社課。',                 '#2f9e44', now() - interval '30 days')
ON CONFLICT DO NOTHING;

INSERT INTO unit_members (unit_id, email, granted_by, granted_at) VALUES
    ('G0001', 'koikoi.osa@yuntech.edu.tw', 'U0001', now() - interval '30 days'),
    ('G0004', 'z11300001@yuntech.edu.tw',  'U0001', now() - interval '30 days')
ON CONFLICT DO NOTHING;

-- E0001 在載入後 30 分鐘開始，一啟動就在報到時間內；E0004 只剩 1 個名額；E0006 已結束
INSERT INTO events (id, unit_id, title, description, location, start_time, end_time, capacity, credit_hours,
                    created_by, created_at, updated_at) VALUES
    ('E0001', 'G0001', 'CPR 與 AED 急救訓練',
     '由校護示範並分組實際操作，完成後發給研習證明。請穿著方便活動的服裝。', '活動中心 2F 第一會議室',
     now() + interval '30 minutes', now() + interval '150 minutes', 40, 2.0,
     'U0002', now() - interval '20 days', now() - interval '20 days'),
    ('E0002', 'G0002', '資安講座：從 CTF 看網路攻防',
     '邀請業界資安工程師分享攻防實務與職涯經驗，不需要相關背景。', '管理學院 MA101 國際會議廳',
     date_trunc('day', now(), 'Asia/Taipei') + interval '2 days 13 hours 30 minutes',
     date_trunc('day', now(), 'Asia/Taipei') + interval '2 days 15 hours 30 minutes', 120, 2.0,
     'U0001', now() - interval '20 days', now() - interval '20 days'),
    ('E0003', 'G0004', '吉他社期初社員大會',
     '介紹本學期社課與成果發表會，現場有迎新小點心。', '活動中心 B1 社團教室',
     date_trunc('day', now(), 'Asia/Taipei') + interval '3 days 19 hours',
     date_trunc('day', now(), 'Asia/Taipei') + interval '3 days 21 hours', 60, NULL,
     'U0003', now() - interval '20 days', now() - interval '20 days'),
    ('E0004', 'G0004', '指彈吉他入門體驗課',
     '社團提供練習用吉他，名額有限，報名後請準時出席。', '活動中心 B1 社團教室',
     date_trunc('day', now(), 'Asia/Taipei') + interval '5 days 18 hours 30 minutes',
     date_trunc('day', now(), 'Asia/Taipei') + interval '5 days 20 hours 30 minutes', 4, NULL,
     'U0003', now() - interval '20 days', now() - interval '20 days'),
    ('E0005', 'G0003', '校園餐廳滿意度座談會',
     '與總務處一起討論餐廳的價格、衛生與營業時間，歡迎帶著建議來。', '行政大樓 3F 第二會議室',
     date_trunc('day', now(), 'Asia/Taipei') + interval '7 days 12 hours 10 minutes',
     date_trunc('day', now(), 'Asia/Taipei') + interval '7 days 13 hours 20 minutes', 50, 1.0,
     'U0001', now() - interval '20 days', now() - interval '20 days'),
    ('E0006', 'G0001', '社團幹部領導力研習',
     '溝通協調、活動企劃與經費核銷實務，社團幹部優先參加。', '活動中心 2F 第一會議室',
     date_trunc('day', now(), 'Asia/Taipei') - interval '10 days' + interval '9 hours',
     date_trunc('day', now(), 'Asia/Taipei') - interval '10 days' + interval '12 hours', 50, 3.0,
     'U0002', now() - interval '20 days', now() - interval '20 days')
ON CONFLICT DO NOTHING;

-- E0007 是私人活動，不出現在列表，報名要輸入邀請碼 CPR2026
INSERT INTO events (id, unit_id, title, description, location, start_time, end_time, capacity, credit_hours,
                    invite_code, created_by, created_at, updated_at) VALUES
    ('E0007', 'G0001', '急救志工隊內部複訓',
     '只開放急救志工隊隊員，邀請碼請向隊長索取。', '活動中心 2F 第一會議室',
     date_trunc('day', now(), 'Asia/Taipei') + interval '4 days 18 hours',
     date_trunc('day', now(), 'Asia/Taipei') + interval '4 days 20 hours', 20, 2.0,
     'CPR2026', 'U0002', now() - interval '5 days', now() - interval '5 days')
ON CONFLICT DO NOTHING;

-- E0006：Z11300002 已報到、Z11300003 缺席、Z11300004 取消報名
INSERT INTO registrations (event_id, user_id, status, registered_at, cancelled_at,
                           checked_in_at, check_in_type, checked_in_by) VALUES
    ('E0001', 'U0004', 'REGISTERED', now() - interval '2 days', NULL, NULL, NULL, NULL),
    ('E0001', 'U0005', 'REGISTERED', now() - interval '2 days', NULL, NULL, NULL, NULL),
    ('E0001', 'U0006', 'REGISTERED', now() - interval '1 day',  NULL, NULL, NULL, NULL),
    ('E0002', 'U0004', 'REGISTERED', now() - interval '3 days', NULL, NULL, NULL, NULL),
    ('E0004', 'U0004', 'REGISTERED', now() - interval '3 days', NULL, NULL, NULL, NULL),
    ('E0004', 'U0005', 'REGISTERED', now() - interval '2 days', NULL, NULL, NULL, NULL),
    ('E0004', 'U0006', 'REGISTERED', now() - interval '1 day',  NULL, NULL, NULL, NULL),
    ('E0006', 'U0004', 'REGISTERED', now() - interval '15 days', NULL,
     date_trunc('day', now(), 'Asia/Taipei') - interval '10 days' + interval '8 hours 50 minutes', 'QR', 'U0002'),
    ('E0006', 'U0005', 'REGISTERED', now() - interval '15 days', NULL, NULL, NULL, NULL),
    ('E0006', 'U0006', 'CANCELLED',  now() - interval '15 days', now() - interval '12 days', NULL, NULL, NULL)
ON CONFLICT DO NOTHING;

-- 活動分類：已經載入過的開發資料庫也補上；只改還是預設「其他」的，不蓋掉手動改過的分類
UPDATE events SET category = demo.category
FROM (VALUES ('E0001', 'WORKSHOP'), ('E0002', 'LECTURE'), ('E0003', 'SOCIAL'), ('E0004', 'ARTS'),
             ('E0006', 'WORKSHOP'), ('E0007', 'SERVICE')) AS demo (id, category)
WHERE events.id = demo.id AND events.category = 'OTHER';

INSERT INTO announcements (id, unit_id, title, body, show_until, created_by, created_at) VALUES
    ('A0001', 'G0001', '社團期末成果資料繳交提醒',
     '請各社團在期末考前把本學期的活動成果與經費核銷資料交到課外活動指導組，逾期會影響社團評鑑。',
     (now() AT TIME ZONE 'Asia/Taipei')::date + 21, 'U0002', now() - interval '2 days'),
    ('A0002', 'G0003', '學餐意見調查開放填寫',
     '校園餐廳滿意度座談會前，請先填寫學生會的意見調查，結果會在座談會上報告。',
     (now() AT TIME ZONE 'Asia/Taipei')::date + 7, 'U0001', now() - interval '1 day'),
    ('A0003', 'G0004', '期末成果發表會徵求表演者',
     '想上台的社員請在社課時向幹部登記，獨奏、合奏都歡迎。',
     (now() AT TIME ZONE 'Asia/Taipei')::date + 30, 'U0003', now() - interval '3 hours')
ON CONFLICT DO NOTHING;
