-- 回饋問卷改由主辦者自己開放、停止；opened_at 為 null 表示還沒開放過
ALTER TABLE surveys
    ADD COLUMN opened_at timestamptz,
    ADD COLUMN closed_at timestamptz;
