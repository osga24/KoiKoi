-- KoiKoi 資料庫結構（規格書第 9 章）。時間一律 timestamptz，應用程式以 Asia/Taipei 計算。

CREATE SEQUENCE user_id_seq;
CREATE SEQUENCE unit_id_seq;
CREATE SEQUENCE event_id_seq;

CREATE TABLE users (
    id          text PRIMARY KEY,
    email       text NOT NULL UNIQUE,
    name        text,
    identity    text NOT NULL CHECK (identity IN ('STUDENT', 'STAFF')),
    student_id  text UNIQUE,
    consent_at  timestamptz,
    created_at  timestamptz NOT NULL,
    CHECK ((identity = 'STUDENT') = (student_id IS NOT NULL))
);

-- 環境變數 KOIKOI_ADMIN_EMAILS 的初始名單不在這裡
CREATE TABLE admins (
    email       text PRIMARY KEY,
    granted_by  text NOT NULL,
    granted_at  timestamptz NOT NULL
);

CREATE TABLE units (
    id          text PRIMARY KEY,
    name        text NOT NULL UNIQUE,
    type        text NOT NULL CHECK (type IN ('ADMINISTRATIVE', 'DEPARTMENT', 'STUDENT_ASSOCIATION', 'CLUB')),
    description text NOT NULL DEFAULT '',
    color       text NOT NULL,
    active      boolean NOT NULL DEFAULT true,
    created_at  timestamptz NOT NULL
);

-- 以信箱指派，可早於對方第一次登入
CREATE TABLE unit_members (
    unit_id     text NOT NULL REFERENCES units,
    email       text NOT NULL,
    granted_by  text NOT NULL,
    granted_at  timestamptz NOT NULL,
    PRIMARY KEY (unit_id, email)
);
CREATE INDEX unit_members_email_idx ON unit_members (email);

CREATE TABLE events (
    id           text PRIMARY KEY,
    unit_id      text NOT NULL REFERENCES units,
    title        text NOT NULL,
    description  text NOT NULL DEFAULT '',
    location     text NOT NULL,
    start_time   timestamptz NOT NULL,
    end_time     timestamptz NOT NULL,
    capacity     integer NOT NULL CHECK (capacity >= 1),
    credit_hours numeric(3, 1) CHECK (credit_hours > 0 AND credit_hours <= 24),
    cancelled    boolean NOT NULL DEFAULT false,
    created_by   text NOT NULL REFERENCES users,
    created_at   timestamptz NOT NULL,
    updated_at   timestamptz NOT NULL,
    CHECK (end_time > start_time)
);
CREATE INDEX events_start_time_idx ON events (start_time);
CREATE INDEX events_unit_id_idx ON events (unit_id);

CREATE TABLE registrations (
    event_id      text NOT NULL REFERENCES events,
    user_id       text NOT NULL REFERENCES users,
    status        text NOT NULL CHECK (status IN ('REGISTERED', 'CANCELLED')),
    registered_at timestamptz NOT NULL,
    cancelled_at  timestamptz,
    checked_in_at timestamptz,
    check_in_type text CHECK (check_in_type IN ('QR', 'MANUAL')),
    checked_in_by text REFERENCES users,
    PRIMARY KEY (event_id, user_id),
    CHECK ((checked_in_at IS NULL) = (check_in_type IS NULL))
);
CREATE INDEX registrations_user_id_idx ON registrations (user_id);

-- 每人最多一張有效票
CREATE TABLE tickets (
    ticket_id      text PRIMARY KEY,
    user_id        text NOT NULL UNIQUE REFERENCES users,
    last_used_step bigint NOT NULL DEFAULT 0
);

-- 應用程式只新增，不提供修改與刪除
CREATE TABLE audit_log (
    id      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    time    timestamptz NOT NULL,
    actor   text NOT NULL,
    action  text NOT NULL,
    target  text NOT NULL,
    detail  text NOT NULL DEFAULT ''
);

-- Spring Session JDBC（spring-session-jdbc 4.2 的 schema-postgresql.sql）
CREATE TABLE SPRING_SESSION (
    PRIMARY_ID CHAR(36) NOT NULL,
    SESSION_ID CHAR(36) NOT NULL,
    CREATION_TIME BIGINT NOT NULL,
    LAST_ACCESS_TIME BIGINT NOT NULL,
    MAX_INACTIVE_INTERVAL INT NOT NULL,
    EXPIRY_TIME BIGINT NOT NULL,
    PRINCIPAL_NAME VARCHAR(100),
    CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID)
);
CREATE UNIQUE INDEX SPRING_SESSION_IX1 ON SPRING_SESSION (SESSION_ID);
CREATE INDEX SPRING_SESSION_IX2 ON SPRING_SESSION (EXPIRY_TIME);
CREATE INDEX SPRING_SESSION_IX3 ON SPRING_SESSION (PRINCIPAL_NAME);

CREATE TABLE SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36) NOT NULL,
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES BYTEA NOT NULL,
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK FOREIGN KEY (SESSION_PRIMARY_ID)
        REFERENCES SPRING_SESSION (PRIMARY_ID) ON DELETE CASCADE
);
