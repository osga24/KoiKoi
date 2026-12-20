-- 個人檔案：頭貼、自我介紹、是否公開（預設不公開）
ALTER TABLE users
    ADD COLUMN avatar_id text REFERENCES images,
    ADD COLUMN bio text NOT NULL DEFAULT '',
    ADD COLUMN public_profile boolean NOT NULL DEFAULT false;
