-- Web Push 訂閱（NTF-01）。endpoint 是推播服務發的網址，本身就是憑證
CREATE TABLE push_subscriptions (
    endpoint    text PRIMARY KEY,
    user_id     text NOT NULL REFERENCES users ON DELETE CASCADE,
    p256dh      text NOT NULL,
    auth        text NOT NULL,
    created_at  timestamptz NOT NULL
);
CREATE INDEX push_subscriptions_user_id_idx ON push_subscriptions (user_id);
