-- 活動分類（首頁篩選用），既有活動歸到「其他」
ALTER TABLE events
    ADD COLUMN category text NOT NULL DEFAULT 'OTHER' CHECK (category IN ('LECTURE', 'WORKSHOP', 'INFO_SESSION',
        'COMPETITION', 'SERVICE', 'SPORTS', 'ARTS', 'SOCIAL', 'OTHER'));

-- 單位公告：顯示在首頁到 show_until 當天為止，刪除就是真的刪掉
CREATE SEQUENCE announcement_id_seq;

CREATE TABLE announcements (
    id          text PRIMARY KEY,
    unit_id     text NOT NULL REFERENCES units,
    title       text NOT NULL,
    body        text NOT NULL DEFAULT '',
    show_until  date NOT NULL,
    created_by  text NOT NULL REFERENCES users,
    created_at  timestamptz NOT NULL
);
CREATE INDEX announcements_show_until_idx ON announcements (show_until);
