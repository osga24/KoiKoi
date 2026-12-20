-- 活動頁橫幅（1200×630，也當分享預覽圖），沒有橫幅時自動封面的顏色（NULL 用單位代表色）與版型
ALTER TABLE events
    ADD COLUMN banner_id text REFERENCES images,
    ADD COLUMN cover_color text,
    ADD COLUMN cover_layout text NOT NULL DEFAULT 'SPLIT';
