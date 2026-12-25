-- Cloudflare D1：评论 + 浏览量。wrangler d1 execute yunshangyi --file=schema.sql
CREATE TABLE IF NOT EXISTS comments (
  id        TEXT PRIMARY KEY,
  page      TEXT NOT NULL,
  name      TEXT NOT NULL,
  email     TEXT,
  content   TEXT NOT NULL,
  createdAt INTEGER NOT NULL,
  pinned    INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_comments_page ON comments(page, createdAt DESC);

CREATE TABLE IF NOT EXISTS views (
  page  TEXT PRIMARY KEY,
  views INTEGER NOT NULL DEFAULT 0
);
