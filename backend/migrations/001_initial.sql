CREATE TABLE installations (
  id TEXT PRIMARY KEY, public_key TEXT NOT NULL, created_at INTEGER NOT NULL
) STRICT;
CREATE TABLE challenges (
  digest TEXT PRIMARY KEY, installation_id TEXT NOT NULL, expires_at INTEGER NOT NULL
) STRICT;
CREATE INDEX challenges_expiry_idx ON challenges(expires_at);
CREATE TABLE sessions (
  digest TEXT PRIMARY KEY, installation_id TEXT NOT NULL REFERENCES installations(id), expires_at INTEGER NOT NULL
) STRICT;
CREATE INDEX sessions_expiry_idx ON sessions(expires_at);
CREATE TABLE request_nonces (
  installation_id TEXT NOT NULL, nonce TEXT NOT NULL, expires_at INTEGER NOT NULL,
  PRIMARY KEY (installation_id, nonce)
) STRICT;
CREATE INDEX request_nonces_expiry_idx ON request_nonces(expires_at);
CREATE TABLE redeem_codes (
  id TEXT PRIMARY KEY, pepper_version TEXT NOT NULL, digest TEXT NOT NULL,
  plan_id TEXT NOT NULL, duration_seconds INTEGER NOT NULL, capacity INTEGER NOT NULL,
  trial INTEGER NOT NULL CHECK (trial IN (0, 1)), redeem_until INTEGER, order_ref TEXT UNIQUE,
  created_at INTEGER NOT NULL, activated_at INTEGER, expires_at INTEGER, revoked_at INTEGER,
  UNIQUE (pepper_version, digest)
) STRICT;
CREATE TABLE registered_devices (
  code_id TEXT NOT NULL REFERENCES redeem_codes(id), installation_id TEXT NOT NULL REFERENCES installations(id),
  activated_at INTEGER NOT NULL, last_active_at INTEGER NOT NULL,
  PRIMARY KEY (code_id, installation_id)
) STRICT;
CREATE INDEX device_entitlements_idx ON registered_devices(installation_id, code_id);
CREATE TABLE trial_claims (
  installation_id TEXT PRIMARY KEY REFERENCES installations(id), code_id TEXT NOT NULL REFERENCES redeem_codes(id)
) STRICT;
CREATE TABLE idempotency (
  actor TEXT NOT NULL, operation TEXT NOT NULL, key TEXT NOT NULL, request_digest TEXT NOT NULL,
  code_id TEXT REFERENCES redeem_codes(id), encrypted_reply TEXT, replay_until INTEGER, expires_at INTEGER,
  PRIMARY KEY (actor, operation, key)
) STRICT;
CREATE INDEX replay_expiry_idx ON idempotency(replay_until) WHERE replay_until IS NOT NULL;
CREATE INDEX idempotency_expiry_idx ON idempotency(expires_at) WHERE expires_at IS NOT NULL;
CREATE TABLE audit (
  id INTEGER PRIMARY KEY, recorded_at INTEGER NOT NULL, actor TEXT NOT NULL,
  operation TEXT NOT NULL, code_id TEXT NOT NULL REFERENCES redeem_codes(id)
) STRICT;
CREATE TABLE rate_limits (
  scope TEXT NOT NULL, window INTEGER NOT NULL, count INTEGER NOT NULL,
  PRIMARY KEY (scope, window)
) STRICT;
CREATE INDEX window_idx ON rate_limits(window);
