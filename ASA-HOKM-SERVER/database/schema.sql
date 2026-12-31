-- ASA HOKM — PostgreSQL schema v1 (production target)
-- Phase-1 runtime uses a JSON repository behind the same conceptual model
-- (see backend/src/server.mjs). This file is the migration-ready DDL:
-- run it on PostgreSQL 14+ before switching the repository implementation.
-- All money/rating mutations must be transactional (row locks / SERIALIZABLE
-- where needed) and recorded in wallet_transactions / audit_logs.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE users (
  id            TEXT PRIMARY KEY,
  username      TEXT NOT NULL UNIQUE,
  display_name  TEXT NOT NULL,
  pass_hash     TEXT NOT NULL,
  salt          TEXT NOT NULL,
  role          TEXT NOT NULL DEFAULT 'player'
                CHECK (role IN ('player','support','moderator','tournament_manager','admin','super_admin')),
  rating        INTEGER NOT NULL DEFAULT 1500,
  banned        BOOLEAN NOT NULL DEFAULT FALSE,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE user_profiles (
  user_id     TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  avatar_id   TEXT DEFAULT 'default', frame_id TEXT DEFAULT 'default',
  card_back_id TEXT DEFAULT 'royal_default', table_id TEXT DEFAULT 'royal_default',
  bio         TEXT DEFAULT '', country TEXT
);
CREATE TABLE user_settings (
  user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  sound BOOLEAN DEFAULT TRUE, music BOOLEAN DEFAULT TRUE,
  notifications BOOLEAN DEFAULT TRUE, timer_seconds INTEGER DEFAULT 30,
  language TEXT DEFAULT 'fa', data JSONB DEFAULT '{}'::jsonb
);
CREATE TABLE sessions (
  id TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  refresh_hash TEXT NOT NULL, expires_at TIMESTAMPTZ NOT NULL, created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE friends (
  user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  friend_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  PRIMARY KEY (user_id, friend_id), CHECK (user_id < friend_id)
);
CREATE TABLE friend_requests (
  id TEXT PRIMARY KEY, from_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  to_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','accepted','rejected')),
  created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE blocked_users (
  user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  blocked_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  PRIMARY KEY (user_id, blocked_id)
);
CREATE TABLE groups (
  id TEXT PRIMARY KEY, name TEXT NOT NULL, description TEXT DEFAULT '',
  icon TEXT DEFAULT 'default', owner_id TEXT NOT NULL REFERENCES users(id),
  level INTEGER NOT NULL DEFAULT 1, xp INTEGER NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE group_members (
  group_id TEXT REFERENCES groups(id) ON DELETE CASCADE,
  user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  role TEXT NOT NULL DEFAULT 'member' CHECK (role IN ('member','vice','admin','owner')),
  joined_at TIMESTAMPTZ DEFAULT now(), PRIMARY KEY (group_id, user_id)
);
CREATE TABLE group_messages (
  id BIGSERIAL PRIMARY KEY, group_id TEXT REFERENCES groups(id) ON DELETE CASCADE,
  user_id TEXT REFERENCES users(id), body TEXT NOT NULL, created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE private_messages (
  id BIGSERIAL PRIMARY KEY, from_id TEXT REFERENCES users(id), to_id TEXT REFERENCES users(id),
  body TEXT NOT NULL, read_at TIMESTAMPTZ, created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE game_rooms (
  code TEXT PRIMARY KEY, host_id TEXT REFERENCES users(id),
  status TEXT NOT NULL DEFAULT 'waiting', fill_ai BOOLEAN DEFAULT TRUE,
  ai_level INTEGER DEFAULT 2, target_score INTEGER DEFAULT 7,
  rules JSONB DEFAULT '{}'::jsonb, created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE game_players (
  room_code TEXT REFERENCES game_rooms(code) ON DELETE CASCADE,
  seat INTEGER NOT NULL CHECK (seat BETWEEN 0 AND 3),
  user_id TEXT REFERENCES users(id), is_ai BOOLEAN DEFAULT FALSE, ai_level INTEGER,
  PRIMARY KEY (room_code, seat)
);
CREATE TABLE games (
  id TEXT PRIMARY KEY, room_code TEXT REFERENCES game_rooms(code),
  seed_commitment TEXT NOT NULL, seed_reveal TEXT,
  winner_team INTEGER CHECK (winner_team IN (0,1)),
  score_a INTEGER, score_b INTEGER, rules JSONB DEFAULT '{}'::jsonb,
  started_at TIMESTAMPTZ DEFAULT now(), finished_at TIMESTAMPTZ
);
CREATE TABLE game_moves (
  id BIGSERIAL PRIMARY KEY, game_id TEXT REFERENCES games(id) ON DELETE CASCADE,
  hand_number INTEGER NOT NULL, seat INTEGER NOT NULL, card_id TEXT NOT NULL,
  move_id TEXT NOT NULL, played_at TIMESTAMPTZ DEFAULT now(),
  UNIQUE (game_id, move_id)
);
CREATE TABLE game_results (
  game_id TEXT PRIMARY KEY REFERENCES games(id) ON DELETE CASCADE,
  winner_team INTEGER NOT NULL, score_a INTEGER NOT NULL, score_b INTEGER NOT NULL,
  deltas JSONB DEFAULT '{}'::jsonb, finished_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE game_statistics (
  user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  played INTEGER DEFAULT 0, won INTEGER DEFAULT 0, lost INTEGER DEFAULT 0,
  kutes INTEGER DEFAULT 0, tricks_won INTEGER DEFAULT 0, updated_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE rankings (
  period TEXT NOT NULL, scope TEXT NOT NULL, user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  rating INTEGER NOT NULL, rank INTEGER NOT NULL, updated_at TIMESTAMPTZ DEFAULT now(),
  PRIMARY KEY (period, scope, user_id)
);
CREATE TABLE leagues (
  key TEXT PRIMARY KEY, name_fa TEXT NOT NULL, min_rating INTEGER NOT NULL UNIQUE
);
CREATE TABLE league_seasons (
  id TEXT PRIMARY KEY, name TEXT NOT NULL, starts_at TIMESTAMPTZ, ends_at TIMESTAMPTZ, active BOOLEAN DEFAULT FALSE
);
CREATE TABLE tournaments (
  id TEXT PRIMARY KEY, name TEXT NOT NULL, format TEXT NOT NULL,
  capacity INTEGER NOT NULL, status TEXT NOT NULL DEFAULT 'registration',
  rules JSONB DEFAULT '{}'::jsonb, starts_at TIMESTAMPTZ, created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE tournament_players (
  tournament_id TEXT REFERENCES tournaments(id) ON DELETE CASCADE,
  user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  seed INTEGER, eliminated BOOLEAN DEFAULT FALSE, PRIMARY KEY (tournament_id, user_id)
);
CREATE TABLE tournament_matches (
  id TEXT PRIMARY KEY, tournament_id TEXT REFERENCES tournaments(id) ON DELETE CASCADE,
  round TEXT NOT NULL, player_a TEXT REFERENCES users(id), player_b TEXT REFERENCES users(id),
  winner_id TEXT REFERENCES users(id), scheduled_at TIMESTAMPTZ, game_id TEXT REFERENCES games(id)
);
CREATE TABLE achievements (
  id TEXT PRIMARY KEY, title_fa TEXT NOT NULL, description_fa TEXT, icon TEXT
);
CREATE TABLE user_achievements (
  user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  achievement_id TEXT REFERENCES achievements(id) ON DELETE CASCADE,
  earned_at TIMESTAMPTZ DEFAULT now(), PRIMARY KEY (user_id, achievement_id)
);
CREATE TABLE missions (
  id TEXT PRIMARY KEY, title_fa TEXT NOT NULL, kind TEXT NOT NULL DEFAULT 'daily',
  reward_coins INTEGER NOT NULL DEFAULT 0, condition JSONB DEFAULT '{}'::jsonb
);
CREATE TABLE user_missions (
  user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  mission_id TEXT REFERENCES missions(id) ON DELETE CASCADE,
  progress INTEGER DEFAULT 0, claimed BOOLEAN DEFAULT FALSE,
  period_key TEXT NOT NULL DEFAULT '', PRIMARY KEY (user_id, mission_id, period_key)
);
CREATE TABLE virtual_wallets (
  user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  currency TEXT NOT NULL DEFAULT 'ASA_COIN', balance INTEGER NOT NULL DEFAULT 0 CHECK (balance >= 0),
  updated_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE wallet_transactions (
  id BIGSERIAL PRIMARY KEY, user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  amount INTEGER NOT NULL, balance_after INTEGER NOT NULL, reason TEXT NOT NULL,
  reference TEXT, created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE inventory (
  user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  item_id TEXT NOT NULL, acquired_at TIMESTAMPTZ DEFAULT now(), PRIMARY KEY (user_id, item_id)
);
CREATE TABLE notifications (
  id BIGSERIAL PRIMARY KEY, user_id TEXT REFERENCES users(id) ON DELETE CASCADE,
  body TEXT NOT NULL, kind TEXT DEFAULT 'info', read_at TIMESTAMPTZ, created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE reports (
  id TEXT PRIMARY KEY, reporter_id TEXT REFERENCES users(id), target_user_id TEXT REFERENCES users(id),
  reason TEXT NOT NULL, status TEXT DEFAULT 'open', created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE moderation_actions (
  id BIGSERIAL PRIMARY KEY, admin_id TEXT REFERENCES users(id), target_user_id TEXT REFERENCES users(id),
  action TEXT NOT NULL, reason TEXT, created_at TIMESTAMPTZ DEFAULT now()
);
CREATE TABLE audit_logs (
  id BIGSERIAL PRIMARY KEY, actor_id TEXT, action TEXT NOT NULL, meta JSONB DEFAULT '{}'::jsonb,
  created_at TIMESTAMPTZ DEFAULT now()
);

CREATE INDEX idx_games_room ON games(room_code);
CREATE INDEX idx_moves_game ON game_moves(game_id, hand_number);
CREATE INDEX idx_notifications_user ON notifications(user_id, created_at DESC);
CREATE INDEX idx_rankings_period ON rankings(period, scope, rank);
CREATE INDEX idx_group_messages ON group_messages(group_id, created_at DESC);

-- League thresholds (seed, mirrors backend LEAGUES)
INSERT INTO leagues (key, name_fa, min_rating) VALUES
 ('bronze','برنز',0),('silver','نقره',1200),('gold','طلا',1400),('platinum','پلاتینیوم',1600),
 ('diamond','الماس',1800),('master','استاد',2000),('grandmaster','گرانداستاد',2200),
 ('royal','رویال',2400),('legend','اسطوره',2600),('immortal','جاودانه',2850)
ON CONFLICT (key) DO NOTHING;
