-- 活動回饋問卷（選用）：題目整份存成 JSON，有人填寫後就不能改；刪除問卷時回覆一起刪除
CREATE TABLE surveys (
    event_id    text PRIMARY KEY REFERENCES events,
    questions   text NOT NULL,
    updated_by  text NOT NULL REFERENCES users,
    updated_at  timestamptz NOT NULL
);

-- 每人每份問卷一筆；answers 是依題目順序的 JSON 陣列
CREATE TABLE survey_responses (
    event_id      text NOT NULL REFERENCES surveys ON DELETE CASCADE,
    user_id       text NOT NULL REFERENCES users,
    answers       text NOT NULL,
    submitted_at  timestamptz NOT NULL,
    PRIMARY KEY (event_id, user_id)
);
