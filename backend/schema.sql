-- ParkPing D1 SQLite Schema
-- 100% free-tier friendly with indexed lookups and hashed secrets only.

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS owners (
  id TEXT PRIMARY KEY,
  display_name TEXT NOT NULL,
  token_hash TEXT NOT NULL UNIQUE,
  recovery_code_hash TEXT NOT NULL,
  fcm_token TEXT,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS stickers (
  id TEXT PRIMARY KEY,
  owner_id TEXT NOT NULL,
  display_name TEXT NOT NULL,
  plate_text TEXT NOT NULL DEFAULT '',
  show_plate INTEGER NOT NULL DEFAULT 1,
  vehicle_type TEXT NOT NULL DEFAULT 'SEDAN'
    CHECK (vehicle_type IN ('SEDAN', 'SUV', 'HATCHBACK', 'BIKE', 'EV', 'VAN', 'OTHER')),
  note TEXT NOT NULL DEFAULT '',
  community_label TEXT NOT NULL DEFAULT '',
  phone_e164 TEXT NOT NULL DEFAULT '',
  whatsapp_e164 TEXT NOT NULL DEFAULT '',
  emergency_phone_e164 TEXT NOT NULL DEFAULT '',
  owner_display_name TEXT NOT NULL DEFAULT '',
  contact_mode TEXT NOT NULL DEFAULT 'ASK_FIRST'
    CHECK (contact_mode IN ('PRIVATE', 'ASK_FIRST', 'DIRECT')),
  share_settings_json TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE', 'PAUSED', 'REVOKED')),
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (owner_id) REFERENCES owners(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS sessions (
  id TEXT PRIMARY KEY,
  sticker_id TEXT NOT NULL,
  owner_id TEXT NOT NULL,
  token_hash TEXT NOT NULL,
  alert_type TEXT NOT NULL
    CHECK (alert_type IN ('CALLBACK_REQUEST', 'MESSAGE', 'CALL_ACCESS_REQUEST')),
  reason TEXT NOT NULL,
  urgency TEXT NOT NULL DEFAULT 'NORMAL'
    CHECK (urgency IN ('NORMAL', 'URGENT')),
  scanner_name TEXT NOT NULL DEFAULT '',
  callback_phone TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'OPEN'
    CHECK (status IN ('OPEN', 'CLOSED', 'BLOCKED')),
  call_request_state TEXT NOT NULL DEFAULT 'NONE'
    CHECK (call_request_state IN ('NONE', 'PENDING', 'APPROVED', 'DENIED')),
  grant_expires_at INTEGER,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (sticker_id) REFERENCES stickers(id) ON DELETE CASCADE,
  FOREIGN KEY (owner_id) REFERENCES owners(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS messages (
  id TEXT PRIMARY KEY,
  session_id TEXT NOT NULL,
  sender TEXT NOT NULL
    CHECK (sender IN ('SCANNER', 'OWNER', 'SYSTEM')),
  text TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  FOREIGN KEY (session_id) REFERENCES sessions(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS rate_limits (
  bucket_key TEXT PRIMARY KEY,
  window_start INTEGER NOT NULL,
  count INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_stickers_owner_id ON stickers(owner_id);
CREATE INDEX IF NOT EXISTS idx_sessions_owner_updated ON sessions(owner_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_sessions_sticker_id ON sessions(sticker_id);
CREATE INDEX IF NOT EXISTS idx_messages_session_created ON messages(session_id, created_at ASC);
CREATE INDEX IF NOT EXISTS idx_rate_limits_window_start ON rate_limits(window_start);
