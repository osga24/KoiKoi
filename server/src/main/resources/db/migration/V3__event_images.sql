-- AI 產生的活動圖片。還沒被活動用到的草稿，一天後在下次產生圖片時刪除
CREATE TABLE images (
    id            text PRIMARY KEY,
    created_by    text NOT NULL REFERENCES users,
    created_at    timestamptz NOT NULL,
    content_type  text NOT NULL,
    content       bytea NOT NULL
);
CREATE INDEX images_created_by_created_at_idx ON images (created_by, created_at);

ALTER TABLE events ADD COLUMN image_id text REFERENCES images;
