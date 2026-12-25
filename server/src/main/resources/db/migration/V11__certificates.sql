-- 參與證明（PRF-04）：每筆報名最多一張，驗證碼隨機產生；主辦者可要求先填回饋問卷才發
ALTER TABLE registrations
    ADD COLUMN certificate_code text UNIQUE,
    ADD COLUMN certificate_issued_at timestamptz;

ALTER TABLE surveys
    ADD COLUMN required_for_certificate boolean NOT NULL DEFAULT false;
