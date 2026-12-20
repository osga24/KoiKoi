-- 私人活動：有邀請碼的活動不出現在列表，報名要輸入邀請碼。NULL 表示公開
ALTER TABLE events ADD COLUMN invite_code text;
