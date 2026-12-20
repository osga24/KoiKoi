-- 使用者自訂 ID：公開個人檔案的網址可以用它代替隨機編號。存小寫，NULL 表示沒設定
ALTER TABLE users ADD COLUMN handle text UNIQUE;
