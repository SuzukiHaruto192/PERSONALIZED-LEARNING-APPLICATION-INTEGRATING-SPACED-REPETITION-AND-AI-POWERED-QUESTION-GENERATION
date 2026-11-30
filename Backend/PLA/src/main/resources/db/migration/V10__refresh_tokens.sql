-- V10: refresh token có xoay vòng (rotation) theo "family".
-- - Chỉ lưu hash của token (SHA-256 hex), không lưu token gốc.
-- - Mỗi lần đăng nhập tạo 1 family_id mới; mỗi lần refresh sinh token mới cùng family, token cũ được đánh dấu
--   revoked_at + replaced_by (id token mới). Dùng lại token đã xoay ngoài thời gian grace → thu hồi cả family.
-- - family_expires_at là trần tuyệt đối của cả family: refresh không kéo dài quá mốc này, buộc đăng nhập lại.
-- - Xoá user → xoá luôn refresh token của user đó.

CREATE TABLE refresh_tokens (
    id                BIGSERIAL PRIMARY KEY,
    user_id           BIGINT       NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash        VARCHAR(64)  NOT NULL UNIQUE,
    family_id         UUID         NOT NULL,
    family_expires_at TIMESTAMPTZ  NOT NULL,
    expires_at        TIMESTAMPTZ  NOT NULL,
    revoked_at        TIMESTAMPTZ,
    replaced_by       BIGINT       REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    user_agent        VARCHAR(512),
    CONSTRAINT chk_refresh_tokens_expiry CHECK (expires_at <= family_expires_at)
);

CREATE INDEX idx_refresh_tokens_user ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_expires ON refresh_tokens (expires_at);
