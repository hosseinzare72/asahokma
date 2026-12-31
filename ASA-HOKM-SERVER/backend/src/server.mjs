/**
 * ASA HOKM — Backend (Phase 1, server-authoritative).
 *
 * The server owns the full game state and validates every move with the shared
 * rules engine. Clients only ever receive their own publicStateFor(seat):
 * other hands and the shuffle seed are never sent.
 *
 * Storage: JSON-file repository behind a small interface (load/save). The
 * production target (PostgreSQL + Redis, see deployment/docker-compose.yml)
 * swaps this repository without changing the API/socket surface.
 *
 * Fairness: for every hand the server generates a fresh random seed, publishes
 * SHA-256(seed) as a commitment BEFORE dealing, and reveals the seed after the
 * hand ends so anyone can recompute the shuffle and verify the deal.
 */
import express from "express";
import cors from "cors";
import jwt from "jsonwebtoken";
import { createServer } from "node:http";
import { Server as SocketServer } from "socket.io";
import { randomBytes, scryptSync, timingSafeEqual, createHash } from "node:crypto";
import { readFileSync, writeFileSync, existsSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { HokmGame, parseCard, SUIT_BY_ID } from "../../shared-engine/engine.js";
import { chooseCard, chooseTrump } from "../../shared-engine/ai.js";

const __dirname = dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || 4310);
const JWT_SECRET = process.env.JWT_SECRET || "dev-only-change-me-in-production";
if (!process.env.JWT_SECRET) console.warn("[WARN] JWT_SECRET not set — using development default. NEVER deploy like this.");
const STORE_PATH = process.env.STORE_PATH || join(__dirname, "..", "data", "store.json");
const GRACE_MS = Number(process.env.ROOM_GRACE_MS || 45000);
const AI_DELAY_MS = Number(process.env.AI_DELAY_MS || 650);

/* ---------------- store (swap for PostgreSQL in production) ---------------- */
function defaultStore() {
  return {
    users: [], // {id, username, displayName, passHash, salt, role, rating, stats, coins, banned, createdAt, notifications[]}
    refreshTokens: {}, // sha256(token) -> {userId, expiresAt}
    results: [], // finished matches {id, at, winnerTeam, scores, seats:[userId|null], ratingDeltas}
    audit: [], // admin actions
    friends: [], // {id, fromId, toId, status: pending|accepted|rejected, at}
    messages: [], // private PMs {id, fromId, toId, text, at}
    groups: [], // {id, name, description, ownerId, members[], messages[]}
    reports: [], // {id, reporterId, targetUserId, reason, status, at}
    tournaments: [
      { id: "t-nowruz", name: "جام نوروزی آسا", format: "single_elimination", capacity: 32, registered: [], startsAt: null, status: "registration" },
      { id: "t-weekly", name: "لیگ هفتگی آسا", format: "league", capacity: 64, registered: [], startsAt: null, status: "registration" },
    ],
  };
}
let store = defaultStore();
if (existsSync(STORE_PATH)) {
  try { store = { ...defaultStore(), ...JSON.parse(readFileSync(STORE_PATH, "utf8")) }; }
  catch (e) { console.error("Store load failed, starting fresh:", e.message); }
}
mkdirSync(dirname(STORE_PATH), { recursive: true });
let saveTimer = null;
function persist() {
  clearTimeout(saveTimer);
  saveTimer = setTimeout(() => { try { writeFileSync(STORE_PATH, JSON.stringify(store, null, 1)); } catch (e) { console.error("persist failed", e); } }, 150);
}
const sha256 = (s) => createHash("sha256").update(String(s)).digest("hex");
function hashPassword(pw, salt = randomBytes(16).toString("hex")) {
  return { salt, hash: scryptSync(pw, salt, 64).toString("hex") };
}
function verifyPassword(pw, user) {
  const { hash } = hashPassword(pw, user.salt);
  return timingSafeEqual(Buffer.from(hash, "hex"), Buffer.from(user.passHash, "hex"));
}
function audit(actorId, action, meta = {}) {
  store.audit.push({ at: new Date().toISOString(), actorId, action, meta });
  if (store.audit.length > 2000) store.audit = store.audit.slice(-2000);
  persist();
}

/* optional seeded admin (env-driven, never hardcode credentials) */
if (process.env.SEED_ADMIN_USER) {
  const name = process.env.SEED_ADMIN_USER;
  if (!store.users.some((u) => u.username === name)) {
    const { salt, hash } = hashPassword(process.env.SEED_ADMIN_PASSWORD || randomBytes(18).toString("hex"));
    store.users.push({ id: "u_admin", username: name, displayName: "مدیر آسا حکم", salt, passHash: hash, role: "super_admin", rating: 1500, coins: 0, banned: false, stats: { played: 0, won: 0 }, notifications: [], createdAt: new Date().toISOString() });
    console.log(`Seeded admin user: ${name}`);
    persist();
  }
}

/* ---------------- auth ---------------- */
const signAccess = (user) => jwt.sign({ sub: user.id, username: user.username, role: user.role }, JWT_SECRET, { expiresIn: "2h" });
function issueRefresh(user) {
  const token = randomBytes(32).toString("hex");
  store.refreshTokens[sha256(token)] = { userId: user.id, expiresAt: Date.now() + 30 * 864e5 };
  persist();
  return token;
}
function authRequired(req, res, next) {
  const h = req.headers.authorization || "";
  const token = h.startsWith("Bearer ") ? h.slice(7) : null;
  if (!token) return res.status(401).json({ error: "UNAUTHORIZED", message: "توکن ورود لازم است" });
  try {
    const payload = jwt.verify(token, JWT_SECRET);
    req.user = store.users.find((u) => u.id === payload.sub);
    if (!req.user) return res.status(401).json({ error: "UNAUTHORIZED" });
    if (req.user.banned) return res.status(403).json({ error: "BANNED", message: "حساب مسدود شده است" });
    next();
  } catch { return res.status(401).json({ error: "TOKEN_INVALID" }); }
}
function adminRequired(req, res, next) {
  authRequired(req, res, () => {
    if (!["super_admin", "admin", "moderator"].includes(req.user.role)) return res.status(403).json({ error: "FORBIDDEN" });
    next();
  });
}
/* simple per-IP rate limit for auth endpoints */
const rateHits = new Map();
function rateLimit(req, res, next) {
  const key = req.ip + ":" + req.path;
  const now = Date.now();
  const arr = (rateHits.get(key) || []).filter((t) => now - t < 60000);
  arr.push(now); rateHits.set(key, arr);
  if (arr.length > 30) return res.status(429).json({ error: "RATE_LIMITED", message: "درخواست‌های شما بیش از حد مجاز است؛ کمی صبر کنید" });
  next();
}

/* ---------------- leagues ---------------- */
const LEAGUES = [
  { key: "bronze", fa: "برنز", min: 0 }, { key: "silver", fa: "نقره", min: 1200 },
  { key: "gold", fa: "طلا", min: 1400 }, { key: "platinum", fa: "پلاتینیوم", min: 1600 },
  { key: "diamond", fa: "الماس", min: 1800 }, { key: "master", fa: "استاد", min: 2000 },
  { key: "grandmaster", fa: "گرانداستاد", min: 2200 }, { key: "royal", fa: "رویال", min: 2400 },
  { key: "legend", fa: "اسطوره", min: 2600 }, { key: "immortal", fa: "جاودانه", min: 2850 },
];
const leagueOf = (rating) => [...LEAGUES].reverse().find((l) => rating >= l.min) || LEAGUES[0];
const publicUser = (u) => ({
  id: u.id, username: u.username, displayName: u.displayName, rating: u.rating,
  league: leagueOf(u.rating), coins: u.coins || 0,
  stats: u.stats || { played: 0, won: 0 }, createdAt: u.createdAt,
});

/* ---------------- app ---------------- */
const app = express();
app.use(cors({ origin: process.env.CORS_ORIGIN ? process.env.CORS_ORIGIN.split(",") : true }));
app.use(express.json({ limit: "64kb" }));

app.get("/health", (req, res) => res.json({ status: "ok", product: "ASA HOKM", version: "1.0.0", users: store.users.length, liveRooms: rooms.size, uptimeSec: Math.round(process.uptime()) }));
app.get("/play", (req, res) => res.type("html").send(readFileSync(join(__dirname, "..", "..", "playable-web", "ASA-HOKM-playable.html"), "utf8")));
app.get("/admin", (req, res) => res.type("html").send(readFileSync(join(__dirname, "..", "..", "admin-panel", "index.html"), "utf8")));

app.post("/api/v1/auth/register", rateLimit, (req, res) => {
  const { username, password, displayName } = req.body || {};
  if (!/^[a-zA-Z0-9_]{3,24}$/.test(username || "")) return res.status(400).json({ error: "BAD_USERNAME", message: "نام کاربری باید ۳ تا ۲۴ حرف/عدد/زیرخط باشد" });
  if (!password || password.length < 6) return res.status(400).json({ error: "WEAK_PASSWORD", message: "رمز عبور حداقل ۶ کاراکتر باشد" });
  if (store.users.some((u) => u.username.toLowerCase() === username.toLowerCase())) return res.status(409).json({ error: "USERNAME_TAKEN" });
  const { salt, hash } = hashPassword(password);
  const user = { id: "u_" + randomBytes(8).toString("hex"), username, displayName: (displayName || username).slice(0, 40), salt, passHash: hash, role: "player", rating: 1500, coins: 100, banned: false, stats: { played: 0, won: 0 }, notifications: [], createdAt: new Date().toISOString() };
  store.users.push(user); persist();
  res.status(201).json({ accessToken: signAccess(user), refreshToken: issueRefresh(user), user: publicUser(user) });
});
app.post("/api/v1/auth/login", rateLimit, (req, res) => {
  const { username, password } = req.body || {};
  const user = store.users.find((u) => u.username.toLowerCase() === String(username || "").toLowerCase());
  if (!user || !verifyPassword(password || "", user)) return res.status(401).json({ error: "BAD_CREDENTIALS", message: "نام کاربری یا رمز نادرست است" });
  if (user.banned) return res.status(403).json({ error: "BANNED" });
  res.json({ accessToken: signAccess(user), refreshToken: issueRefresh(user), user: publicUser(user) });
});
app.post("/api/v1/auth/refresh", rateLimit, (req, res) => {
  const { refreshToken } = req.body || {};
  const rec = store.refreshTokens[sha256(refreshToken || "")];
  if (!rec || rec.expiresAt < Date.now()) return res.status(401).json({ error: "REFRESH_INVALID" });
  delete store.refreshTokens[sha256(refreshToken)];
  const user = store.users.find((u) => u.id === rec.userId);
  if (!user) return res.status(401).json({ error: "REFRESH_INVALID" });
  res.json({ accessToken: signAccess(user), refreshToken: issueRefresh(user), user: publicUser(user) });
});
app.post("/api/v1/auth/logout", authRequired, (req, res) => {
  const { refreshToken } = req.body || {};
  if (refreshToken) delete store.refreshTokens[sha256(refreshToken)];
  persist(); res.json({ ok: true });
});
/* guest login: creates a real account with a generated password (upgradeable later) */
app.post("/api/v1/auth/guest", rateLimit, (req, res) => {
  const username = "guest_" + randomBytes(4).toString("hex");
  const password = randomBytes(12).toString("hex");
  const { salt, hash } = hashPassword(password);
  const user = { id: "u_" + randomBytes(8).toString("hex"), username, displayName: "مهمان", salt, passHash: hash, role: "player", rating: 1500, coins: 50, banned: false, stats: { played: 0, won: 0 }, notifications: [], createdAt: new Date().toISOString() };
  store.users.push(user); persist();
  res.status(201).json({ accessToken: signAccess(user), refreshToken: issueRefresh(user), user: publicUser(user), guestPassword: password });
});

app.get("/api/v1/profile", authRequired, (req, res) => res.json({ user: publicUser(req.user) }));
app.patch("/api/v1/profile", authRequired, (req, res) => {
  const { displayName } = req.body || {};
  if (displayName) req.user.displayName = String(displayName).slice(0, 40);
  persist(); res.json({ user: publicUser(req.user) });
});
app.get("/api/v1/leaderboards", (req, res) => {
  const list = [...store.users].filter((u) => u.role === "player").sort((a, b) => b.rating - a.rating).slice(0, 50).map(publicUser);
  res.json({ leaderboard: list });
});
app.get("/api/v1/leagues", (req, res) => res.json({ leagues: LEAGUES }));
app.get("/api/v1/tournaments", (req, res) => res.json({ tournaments: store.tournaments }));
app.post("/api/v1/tournaments/:id/register", authRequired, (req, res) => {
  const t = store.tournaments.find((x) => x.id === req.params.id);
  if (!t) return res.status(404).json({ error: "NOT_FOUND" });
  if (!t.registered.includes(req.user.id)) {
    if (t.registered.length >= t.capacity) return res.status(409).json({ error: "FULL", message: "ظرفیت تورنمنت تکمیل است" });
    t.registered.push(req.user.id); persist();
  }
  res.json({ tournament: t });
});
app.get("/api/v1/game/history", authRequired, (req, res) => {
  res.json({ history: store.results.filter((r) => r.seats.includes(req.user.id)).slice(-50) });
});
app.get("/api/v1/notifications", authRequired, (req, res) => res.json({ notifications: req.user.notifications || [] }));

/* ---------------- social: users search ---------------- */
app.get("/api/v1/users/search", authRequired, (req, res) => {
  const q = String(req.query.q || "").trim().toLowerCase();
  if (q.length < 2) return res.json({ users: [] });
  const users = store.users
    .filter((u) => u.id !== req.user.id && !u.banned)
    .filter((u) => u.username.toLowerCase().includes(q) || String(u.displayName || "").toLowerCase().includes(q))
    .slice(0, 20)
    .map(publicUser);
  res.json({ users });
});

/* ---------------- social: friends ---------------- */
function friendRecord(me) {
  store.friends = store.friends || [];
  const out = { friends: [], incoming: [], outgoing: [] };
  for (const f of store.friends) {
    if (f.status !== "accepted") continue;
    const otherId = f.fromId === me.id ? f.toId : f.fromId;
    const u = store.users.find((x) => x.id === otherId);
    if (!u) continue;
    out.friends.push({ id: f.id, user: publicUser(u), online: onlineUsers.has(u.id) });
  }
  for (const f of store.friends) {
    if (f.status === "pending" && f.toId === me.id) {
      const from = store.users.find((x) => x.id === f.fromId);
      if (from) out.incoming.push({ id: f.id, fromId: f.fromId, fromUser: publicUser(from), at: f.at });
    } else if (f.status === "pending" && f.fromId === me.id) {
      const to = store.users.find((x) => x.id === f.toId);
      if (to) out.outgoing.push({ id: f.id, toId: f.toId, toUser: publicUser(to), at: f.at });
    }
  }
  return out;
}
const isFriend = (a, b) => (store.friends || []).some((f) => f.status === "accepted" && ((f.fromId === a && f.toId === b) || (f.fromId === b && f.toId === a)));

app.get("/api/v1/friends", authRequired, (req, res) => res.json(friendRecord(req.user)));

app.post("/api/v1/friends/request", authRequired, (req, res) => {
  const toId = String(req.body?.toUserId || "");
  const target = store.users.find((u) => u.id === toId);
  if (!target) return res.status(404).json({ error: "USER_NOT_FOUND", message: "کاربر پیدا نشد" });
  if (target.id === req.user.id) return res.status(400).json({ error: "BAD_TARGET", message: "نمی‌توانید به خودتان درخواست دوستی بدهید" });
  store.friends = store.friends || [];
  if (isFriend(req.user.id, target.id)) return res.json({ ok: true, already: "friend" });
  const existing = store.friends.find((f) => f.status === "pending" && ((f.fromId === req.user.id && f.toId === target.id) || (f.fromId === target.id && f.toId === req.user.id)));
  if (existing) return res.json({ ok: true, already: "pending" });
  store.friends.push({ id: "fr_" + randomBytes(6).toString("hex"), fromId: req.user.id, toId: target.id, status: "pending", at: new Date().toISOString() });
  persist();
  notify(target.id, `درخواست دوستی از ${req.user.displayName} 🤝`);
  res.status(201).json({ ok: true });
});

app.post("/api/v1/friends/request/:id/respond", authRequired, (req, res) => {
  const accept = !!(req.body?.accept);
  const f = (store.friends || []).find((x) => x.id === req.params.id);
  if (!f || f.toId !== req.user.id || f.status !== "pending") return res.status(404).json({ error: "REQUEST_NOT_FOUND" });
  f.status = accept ? "accepted" : "rejected";
  persist();
  if (accept) notify(f.fromId, `${req.user.displayName} درخواست دوستی شما را پذیرفت 🎉`);
  res.json({ ok: true, accepted: accept });
});

app.post("/api/v1/friends/invite", authRequired, (req, res) => {
  const toId = String(req.body?.toUserId || "");
  const target = store.users.find((u) => u.id === toId);
  if (!target) return res.status(404).json({ error: "USER_NOT_FOUND" });
  // Create (or reuse) a private waiting room and notify the friend with its code.
  let room = [...rooms.values()].find((r) => r.status === "waiting" && seatOf(r, req.user.id) === 0 && r.seats.some((s) => !s.userId && !s.isAI));
  if (!room) room = makeRoom(req.user, { fillAI: false });
  notify(target.id, `دعوت بازی از ${req.user.displayName} 🎴 — کد اتاق: ${room.code}`);
  io.to(`user:${target.id}`).emit("room:invited", { room: roomSummary(room), from: publicUser(req.user) });
  res.json({ room: roomSummary(room), seat: seatOf(room, req.user.id) });
});

function notify(userId, text) {
  const u = store.users.find((x) => x.id === userId);
  if (!u) return;
  u.notifications = u.notifications || [];
  u.notifications.push({ at: new Date().toISOString(), text });
  if (u.notifications.length > 100) u.notifications = u.notifications.slice(-100);
  persist();
}

/* ---------------- social: private messages ---------------- */
function privateMessages(a, b) {
  store.messages = store.messages || [];
  const pair = (m) => (m.fromId === a && m.toId === b) || (m.fromId === b && m.toId === a);
  return store.messages.filter(pair).sort((x, y) => x.at < y.at ? -1 : 1).slice(-100);
}
app.get("/api/v1/messages/:userId", authRequired, (req, res) => {
  const other = store.users.find((u) => u.id === req.params.userId);
  if (!other) return res.status(404).json({ error: "USER_NOT_FOUND" });
  res.json({ messages: privateMessages(req.user.id, other.id).map((m) => ({ ...m, mine: m.fromId === req.user.id })) });
});
app.post("/api/v1/messages/:userId", authRequired, rateLimit, (req, res) => {
  const other = store.users.find((u) => u.id === req.params.userId);
  if (!other) return res.status(404).json({ error: "USER_NOT_FOUND" });
  const text = String(req.body?.text || "").slice(0, 500).trim();
  if (!text) return res.status(400).json({ error: "EMPTY_MESSAGE" });
  store.messages = store.messages || [];
  const msg = { id: "m_" + randomBytes(6).toString("hex"), fromId: req.user.id, toId: other.id, text, at: new Date().toISOString() };
  store.messages.push(msg);
  if (store.messages.length > 5000) store.messages = store.messages.slice(-5000);
  persist();
  io.to(`user:${other.id}`).emit("pm:message", { ...msg, fromUser: publicUser(req.user) });
  res.status(201).json({ message: msg });
});

/* ---------------- social: groups ---------------- */
app.get("/api/v1/groups", authRequired, (req, res) => {
  store.groups = store.groups || [];
  res.json({ groups: store.groups.map((g) => ({
    id: g.id, name: g.name, description: g.description || "",
    memberCount: g.members.length, isMember: g.members.includes(req.user.id),
  })) });
});
app.post("/api/v1/groups", authRequired, (req, res) => {
  const name = String(req.body?.name || "").trim().slice(0, 60);
  const description = String(req.body?.description || "").trim().slice(0, 200);
  if (!name) return res.status(400).json({ error: "BAD_NAME", message: "نام گروه را وارد کنید" });
  store.groups = store.groups || [];
  const g = { id: "g_" + randomBytes(6).toString("hex"), name, description, ownerId: req.user.id, members: [req.user.id], messages: [], createdAt: new Date().toISOString() };
  store.groups.push(g); persist();
  res.status(201).json({ group: { id: g.id, name: g.name, description, memberCount: 1, isMember: true } });
});
app.post("/api/v1/groups/:id/join", authRequired, (req, res) => {
  const g = (store.groups || []).find((x) => x.id === req.params.id);
  if (!g) return res.status(404).json({ error: "NOT_FOUND" });
  if (!g.members.includes(req.user.id)) { g.members.push(req.user.id); persist(); }
  res.json({ ok: true, group: { id: g.id, name: g.name, memberCount: g.members.length, isMember: true } });
});
app.post("/api/v1/groups/:id/leave", authRequired, (req, res) => {
  const g = (store.groups || []).find((x) => x.id === req.params.id);
  if (!g) return res.status(404).json({ error: "NOT_FOUND" });
  g.members = g.members.filter((m) => m !== req.user.id);
  if (g.members.length === 0) store.groups = store.groups.filter((x) => x.id !== g.id);
  persist();
  res.json({ ok: true });
});
app.get("/api/v1/groups/:id/messages", authRequired, (req, res) => {
  const g = (store.groups || []).find((x) => x.id === req.params.id);
  if (!g) return res.status(404).json({ error: "NOT_FOUND" });
  if (!g.members.includes(req.user.id)) return res.status(403).json({ error: "NOT_MEMBER" });
  res.json({ messages: (g.messages || []).slice(-100).map((m) => ({ ...m, mine: m.userId === req.user.id })) });
});
app.post("/api/v1/groups/:id/messages", authRequired, rateLimit, (req, res) => {
  const g = (store.groups || []).find((x) => x.id === req.params.id);
  if (!g) return res.status(404).json({ error: "NOT_FOUND" });
  if (!g.members.includes(req.user.id)) return res.status(403).json({ error: "NOT_MEMBER" });
  const text = String(req.body?.text || "").slice(0, 500).trim();
  if (!text) return res.status(400).json({ error: "EMPTY_MESSAGE" });
  g.messages = g.messages || [];
  const msg = { id: "gm_" + randomBytes(6).toString("hex"), userId: req.user.id, senderName: req.user.displayName, text, at: new Date().toISOString() };
  g.messages.push(msg);
  if (g.messages.length > 500) g.messages = g.messages.slice(-500);
  persist();
  for (const memberId of g.members) {
    if (memberId !== req.user.id) io.to(`user:${memberId}`).emit("group:message", { groupId: g.id, ...msg });
  }
  res.status(201).json({ message: msg });
});
app.post("/api/v1/groups/:id/table", authRequired, (req, res) => {
  const g = (store.groups || []).find((x) => x.id === req.params.id);
  if (!g) return res.status(404).json({ error: "NOT_FOUND" });
  if (!g.members.includes(req.user.id)) return res.status(403).json({ error: "NOT_MEMBER" });
  const room = makeRoom(req.user, { fillAI: false });
  for (const memberId of g.members) {
    if (memberId === req.user.id) continue;
    notify(memberId, `میز خصوصی گروه «${g.name}» ساخته شد — کد اتاق: ${room.code}`);
    io.to(`user:${memberId}`).emit("room:invited", { room: roomSummary(room), from: publicUser(req.user) });
  }
  res.json({ room: roomSummary(room), seat: seatOf(room, req.user.id) });
});

/* ---------------- reports ---------------- */
app.post("/api/v1/reports", authRequired, rateLimit, (req, res) => {
  const reason = String(req.body?.reason || "").trim().slice(0, 1000);
  if (!reason) return res.status(400).json({ error: "EMPTY_REPORT" });
  store.reports = store.reports || [];
  const rep = { id: "rp_" + randomBytes(6).toString("hex"), reporterId: req.user.id, targetUserId: req.body?.targetUserId || null, reason, status: "open", at: new Date().toISOString() };
  store.reports.push(rep); persist();
  audit(req.user.id, "report_filed", { target: rep.targetUserId });
  res.status(201).json({ ok: true, report: { id: rep.id } });
});

/* admin */
app.get("/api/v1/admin/stats", adminRequired, (req, res) => {
  res.json({
    users: store.users.length, onlineUsers: onlineUsers.size, liveRooms: rooms.size,
    finishedMatches: store.results.length,
    rooms: [...rooms.values()].map((r) => ({ code: r.code, status: r.status, seats: r.seats.map((s) => s.userId || "AI") })),
  });
});
app.get("/api/v1/admin/users", adminRequired, (req, res) => res.json({ users: store.users.map((u) => ({ ...publicUser(u), role: u.role, banned: u.banned })) }));
app.post("/api/v1/admin/users/:id/ban", adminRequired, (req, res) => setBan(req, res, true));
app.post("/api/v1/admin/users/:id/unban", adminRequired, (req, res) => setBan(req, res, false));
function setBan(req, res, banned) {
  const u = store.users.find((x) => x.id === req.params.id);
  if (!u) return res.status(404).json({ error: "NOT_FOUND" });
  u.banned = banned; persist();
  audit(req.user.id, banned ? "user_ban" : "user_unban", { target: u.id });
  res.json({ ok: true, user: publicUser(u), banned });
}
app.get("/api/v1/admin/audit", adminRequired, (req, res) => res.json({ audit: store.audit.slice(-200) }));

/* ---------------- rooms & matches ---------------- */
const rooms = new Map(); // code -> room
const onlineUsers = new Set();
const quickQueue = [];
const roomCode = () => { const a = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; let s = ""; for (let i = 0; i < 6; i++) s += a[Math.floor(Math.random() * a.length)]; return s; };

function makeRoom(hostUser, opts = {}) {
  let code = roomCode();
  while (rooms.has(code)) code = roomCode();
  const room = {
    code, hostId: hostUser.id, status: "waiting",
    fillAI: opts.fillAI !== false, aiLevel: Number(opts.aiLevel ?? 2),
    targetScore: Number(opts.targetScore ?? 7),
    seats: [
      { seat: 0, userId: hostUser.id, name: hostUser.displayName, isAI: false, tempAI: false, connected: true },
      { seat: 1, userId: null, name: "جای خالی", isAI: false },
      { seat: 2, userId: null, name: "جای خالی", isAI: false },
      { seat: 3, userId: null, name: "جای خالی", isAI: false },
    ],
    game: null, seeds: {}, commitments: {}, moveCache: new Map(),
    graceTimers: {}, aiTimer: null, createdAt: Date.now(),
  };
  rooms.set(code, room);
  return room;
}
const roomSummary = (r) => ({
  code: r.code, status: r.status, hostId: r.hostId, fillAI: r.fillAI, aiLevel: r.aiLevel, targetScore: r.targetScore,
  seats: r.seats.map((s) => ({ seat: s.seat, userId: s.userId, name: s.name, isAI: s.isAI, connected: !!s.connected })),
});
function seatOf(room, userId) { return room.seats.findIndex((s) => s.userId === userId); }

app.post("/api/v1/rooms", authRequired, (req, res) => {
  const room = makeRoom(req.user, req.body || {});
  res.status(201).json({ room: roomSummary(room) });
});
app.post("/api/v1/rooms/join", authRequired, (req, res) => {
  const room = rooms.get(String(req.body?.code || "").toUpperCase());
  if (!room) return res.status(404).json({ error: "ROOM_NOT_FOUND" });
  const existing = seatOf(room, req.user.id);
  if (existing >= 0) return res.json({ room: roomSummary(room), seat: existing });
  const free = room.seats.findIndex((s) => !s.userId && !s.isAI);
  if (free < 0) return res.status(409).json({ error: "ROOM_FULL" });
  room.seats[free] = { seat: free, userId: req.user.id, name: req.user.displayName, isAI: false, tempAI: false, connected: true };
  broadcastRoom(room, "room:player_joined", { seat: free, userId: req.user.id, name: req.user.displayName, room: roomSummary(room) });
  res.json({ room: roomSummary(room), seat: free });
});
app.post("/api/v1/rooms/quick", authRequired, (req, res) => {
  if (!quickQueue.includes(req.user.id)) quickQueue.push(req.user.id);
  // match with any waiting room that has humans and a free seat first
  for (const room of rooms.values()) {
    if (room.status === "waiting" && seatOf(room, req.user.id) < 0 && room.seats.some((s) => !s.userId && !s.isAI)) {
      quickQueue.splice(quickQueue.indexOf(req.user.id), 1);
      const free = room.seats.findIndex((s) => !s.userId);
      room.seats[free] = { seat: free, userId: req.user.id, name: req.user.displayName, isAI: false, tempAI: false, connected: true };
      broadcastRoom(room, "room:player_joined", { seat: free, userId: req.user.id, room: roomSummary(room) });
      return res.json({ room: roomSummary(room), seat: free, matched: "room" });
    }
  }
  if (quickQueue.length >= 4) {
    // Peek before splicing so no one is ever silently dropped from the queue.
    const candidates = quickQueue.slice(0, 4).map((id) => store.users.find((u) => u.id === id));
    if (candidates.every(Boolean)) {
      quickQueue.splice(0, 4);
      const four = candidates;
      const room = makeRoom(four[0], req.body || {});
      four.forEach((u, i) => { room.seats[i] = { seat: i, userId: u.id, name: u.displayName, isAI: false, tempAI: false, connected: true }; });
      four.forEach((u) => io.to(`user:${u.id}`).emit("room:matched", { room: roomSummary(room) }));
      return res.json({ room: roomSummary(room), seat: 0, matched: "quick" });
    }
  }
  res.json({ queued: true, position: quickQueue.indexOf(req.user.id) + 1, message: "در صف بازی سریع قرار گرفتید؛ با پرشدن ظرفیت، میز ساخته می‌شود" });
});
app.get("/api/v1/rooms/:code", authRequired, (req, res) => {
  const room = rooms.get(req.params.code.toUpperCase());
  if (!room) return res.status(404).json({ error: "ROOM_NOT_FOUND" });
  if (seatOf(room, req.user.id) < 0) return res.status(403).json({ error: "NOT_IN_ROOM" });
  res.json({ room: roomSummary(room) });
});
app.post("/api/v1/rooms/:code/leave", authRequired, (req, res) => {
  const room = rooms.get(req.params.code.toUpperCase());
  if (!room) return res.status(404).json({ error: "ROOM_NOT_FOUND" });
  const seat = seatOf(room, req.user.id);
  if (seat >= 0) {
    const midMatch = room.status === "playing" || room.status === "between_hands";
    if (midMatch) {
      // A leaving player mid-match must NOT freeze the game for the others:
      // the seat is taken over by an AI until a human joins that seat again.
      room.seats[seat] = { seat, userId: null, name: `هوش مصنوعی ${AI_LEVEL_TEXT(room.aiLevel)}`, isAI: true, aiLevel: room.aiLevel, connected: true };
      broadcastRoom(room, "room:player_left", { seat, userId: req.user.id, takenOverByAI: true });
    } else {
      room.seats[seat] = { seat, userId: null, name: "جای خالی", isAI: false };
      broadcastRoom(room, "room:player_left", { seat, userId: req.user.id });
    }
    const humansLeft = room.seats.some((s) => s.userId);
    if (!humansLeft) {
      // Last human gone: tear the table down (no results for an abandoned match).
      clearTimeout(room.aiTimer);
      for (const t of Object.values(room.graceTimers)) clearTimeout(t);
      rooms.delete(room.code);
    } else {
      // The host torch must always pass to a remaining human — otherwise
      // nobody could start the next hand and the match would freeze.
      if (room.hostId === req.user.id) room.hostId = room.seats.find((s) => s.userId)?.userId;
      if (midMatch) driveAI(room);
    }
  }
  res.json({ ok: true });
});
app.post("/api/v1/rooms/:code/start", authRequired, (req, res) => {
  const room = rooms.get(req.params.code.toUpperCase());
  if (!room) return res.status(404).json({ error: "ROOM_NOT_FOUND" });
  if (room.hostId !== req.user.id) return res.status(403).json({ error: "ONLY_HOST", message: "فقط میزبان می‌تواند بازی را شروع کند" });
  const err = startMatch(room);
  if (err) return res.status(409).json({ error: err });
  res.json({ room: roomSummary(room) });
});

function registerSeed(room, handNo, seed) {
  room.seeds[handNo] = seed;
  room.commitments[handNo] = sha256(`${seed}:${room.code}:${handNo}`);
}
const newSeed = () => randomBytes(16).toString("hex");
function startMatch(room) {
  if (room.seats.some((s) => !s.userId) && !room.fillAI) return "SEATS_EMPTY";
  // fill empty seats with AI if allowed
  room.seats.forEach((s, i) => {
    if (!s.userId) room.seats[i] = { seat: i, userId: null, name: `هوش مصنوعی ${AI_LEVEL_TEXT(room.aiLevel)}`, isAI: true, aiLevel: room.aiLevel, connected: true };
  });
  const players = room.seats.map((s) => ({ id: s.userId || `ai-${s.seat}`, name: s.name, isAI: s.isAI, aiLevel: s.aiLevel ?? room.aiLevel }));
  room.game = new HokmGame({ players, rules: { targetScore: room.targetScore }, matchId: `room-${room.code}` });
  const seed = newSeed();
  room.game.startMatch(seed);
  registerSeed(room, 1, seed);
  room.status = "playing";
  room.moveCache.clear();
  broadcastRoom(room, "game:started", { code: room.code, commitment: room.commitments[1], handNumber: 1, trumpSuit: null });
  emitStates(room);
  driveAI(room);
  return null;
}
const AI_LEVEL_TEXT = (l) => ["مبتدی", "معمولی", "حرفه‌ای", "استاد", "نخبه"][l] || "حرفه‌ای";

function emitStates(room) {
  if (!room.game) return;
  room.seats.forEach((s, seat) => {
    const pub = room.game.publicStateFor(seat);
    const payload = sanitizePublic(pub, room);
    if (s.userId) io.to(`user:${s.userId}`).emit("game:state", payload);
  });
  broadcastRoom(room, "game:score", { scores: room.game.state.scores, tricks: room.game.tricksWon(), handNumber: room.game.state.handNumber, trumpSuit: room.game.state.trumpSuit, hakemIndex: room.game.state.hakemIndex });
}
function sanitizePublic(pub, room) {
  // publicStateFor already strips other hands + seed; also drop server-internal leftovers.
  const { seed, handSeed, undealt, ...rest } = pub;
  return { ...rest, handSeed: undefined, roomCode: room.code, commitment: room.commitments[pub.handNumber] || null };
}
function broadcastRoom(room, event, payload) { room.lastActiveAt = Date.now(); io.to(`room:${room.code}`).emit(event, payload); }

function actForSeat(room, seat) {
  const s = room.seats[seat];
  return s.isAI || s.tempAI;
}
function driveAI(room) {
  clearTimeout(room.aiTimer);
  if (!room.game || room.status !== "playing") return;
  room.aiTimer = setTimeout(() => {
    try {
      const st = room.game.state;
      if (st.phase === "trump_selection" && actForSeat(room, st.hakemIndex)) {
        const h = st.hakemIndex;
        const suit = chooseTrump(room.game.publicStateFor(h), h, room.seats[h].aiLevel ?? room.aiLevel, Math.random);
        room.game.selectTrump(h, suit);
        broadcastRoom(room, "game:trump_selected", { seat: h, suit, fa: SUIT_BY_ID[suit].fa });
        emitStates(room);
      } else if (st.phase === "playing" && actForSeat(room, st.currentPlayer)) {
        const seat = st.currentPlayer;
        const card = chooseCard(room.game.publicStateFor(seat), seat, room.seats[seat].aiLevel ?? room.aiLevel, Math.random);
        room.game.playCard(seat, card);
        broadcastRoom(room, "game:card_played", { seat, cardId: card });
        afterAction(room);
        emitStates(room);
      }
      if (room.game && room.status === "playing") driveAI(room);
    } catch (e) { console.error("[AI drive]", e); }
  }, AI_DELAY_MS);
}
function afterAction(room) {
  const st = room.game.state;
  if (st.phase === "hand_complete" || st.phase === "match_complete") {
    const hn = st.handNumber;
    broadcastRoom(room, "game:hand_finished", { handNumber: hn, result: st.lastHandResult, revealedSeed: room.seeds[hn], commitment: room.commitments[hn] });
    room.status = st.phase === "match_complete" ? "finished" : "between_hands";
    if (st.phase === "match_complete") finalizeMatch(room);
  }
}
function finalizeMatch(room) {
  const st = room.game.state;
  const ratings = room.seats.map((s) => (s.userId ? store.users.find((u) => u.id === s.userId)?.rating || 1500 : 1500));
  const teamRating = [0, 1].map((t) => (ratings[t] + ratings[t + 2]) / 2);
  const deltas = room.seats.map((s, seat) => {
    if (!s.userId) return 0;
    const team = seat % 2, opp = 1 - team;
    const expected = 1 / (1 + Math.pow(10, (teamRating[opp] - teamRating[team]) / 400));
    const actual = st.winnerTeam === team ? 1 : 0;
    return Math.round(24 * (actual - expected));
  });
  room.seats.forEach((s, seat) => {
    if (!s.userId) return;
    const u = store.users.find((x) => x.id === s.userId);
    if (!u) return;
    u.rating = Math.max(100, u.rating + deltas[seat]);
    u.stats = u.stats || { played: 0, won: 0 };
    u.stats.played++; if (st.winnerTeam === seat % 2) u.stats.won++;
    u.coins = (u.coins || 0) + (st.winnerTeam === seat % 2 ? 30 : 10);
    u.notifications = u.notifications || [];
    u.notifications.push({ at: new Date().toISOString(), text: `مسابقه تمام شد: نتیجه ${st.scores[0]}-${st.scores[1]}، تغییر امتیاز ${deltas[seat] > 0 ? "+" : ""}${deltas[seat]}` });
  });
  store.results.push({ id: "r_" + randomBytes(6).toString("hex"), at: new Date().toISOString(), code: room.code, winnerTeam: st.winnerTeam, scores: st.scores, seats: room.seats.map((s) => s.userId), deltas });
  persist();
  broadcastRoom(room, "game:finished", { winnerTeam: st.winnerTeam, scores: st.scores, seeds: room.seeds, commitments: room.commitments, deltas });
}

/* ---------------- socket layer ---------------- */
const httpServer = createServer(app);
const io = new SocketServer(httpServer, { cors: { origin: process.env.CORS_ORIGIN ? process.env.CORS_ORIGIN.split(",") : true } });

io.use((socket, next) => {
  try {
    const token = socket.handshake.auth?.token || socket.handshake.query?.token;
    const payload = jwt.verify(token, JWT_SECRET);
    const user = store.users.find((u) => u.id === payload.sub);
    if (!user || user.banned) return next(new Error("UNAUTHORIZED"));
    socket.user = user;
    onlineUsers.add(user.id);
    next();
  } catch { next(new Error("UNAUTHORIZED")); }
});

io.on("connection", (socket) => {
  const userId = socket.user.id;
  socket.join(`user:${userId}`);
  socket.on("room:join_room", ({ code } = {}) => {
    const room = rooms.get(String(code || "").toUpperCase());
    if (!room) return socket.emit("error:room", { code: "ROOM_NOT_FOUND" });
    const seat = seatOf(room, userId);
    if (seat < 0) return socket.emit("error:room", { code: "NOT_IN_ROOM" });
    socket.join(`room:${room.code}`);
    room.lastActiveAt = Date.now();
    const s = room.seats[seat];
    const wasTempAI = s.tempAI;
    s.connected = true; s.tempAI = false;
    clearTimeout(room.graceTimers[seat]);
    if (wasTempAI) broadcastRoom(room, "player:reconnected", { seat, userId });
    socket.emit("room:joined", { room: roomSummary(room), seat });
    if (room.game) {
      // Replay start info for late joiners/reconnects so the fairness commitment is never missed.
      socket.emit("game:started", { code: room.code, commitment: room.commitments[room.game.state.handNumber] || null, handNumber: room.game.state.handNumber, trumpSuit: room.game.state.trumpSuit });
      socket.emit("game:state", sanitizePublic(room.game.publicStateFor(seat), room));
    }
    if (wasTempAI) driveAI(room);
  });

  const guardMove = (room, moveId) => {
    if (!moveId) return false;
    if (room.moveCache.has(moveId)) return true;
    room.moveCache.set(moveId, Date.now());
    if (room.moveCache.size > 500) room.moveCache.delete(room.moveCache.keys().next().value);
    return false;
  };

  socket.on("game:select_trump", ({ code, suit, moveId } = {}) => {
    const room = rooms.get(String(code || "").toUpperCase());
    if (!room?.game) return socket.emit("game:error", { moveId, code: "NO_GAME" });
    const seat = seatOf(room, userId);
    if (seat < 0) return socket.emit("game:error", { moveId, code: "NOT_IN_ROOM" });
    if (guardMove(room, moveId)) return socket.emit("game:ack", { moveId, duplicate: true });
    try {
      room.game.selectTrump(seat, suit);
      broadcastRoom(room, "game:trump_selected", { seat, suit, fa: SUIT_BY_ID[suit]?.fa });
      emitStates(room);
      socket.emit("game:ack", { moveId, ok: true });
      driveAI(room);
    } catch (e) { socket.emit("game:error", { moveId, code: e.code || "ILLEGAL", message: e.message }); }
  });

  socket.on("game:play_card", ({ code, cardId, moveId } = {}) => {
    const room = rooms.get(String(code || "").toUpperCase());
    if (!room?.game) return socket.emit("game:error", { moveId, code: "NO_GAME" });
    const seat = seatOf(room, userId);
    if (seat < 0) return socket.emit("game:error", { moveId, code: "NOT_IN_ROOM" });
    if (room.seats[seat].tempAI) return socket.emit("game:error", { moveId, code: "TEMP_AI_ACTIVE" });
    if (guardMove(room, moveId)) return socket.emit("game:ack", { moveId, duplicate: true });
    try {
      room.game.playCard(seat, cardId);
      broadcastRoom(room, "game:card_played", { seat, cardId });
      afterAction(room);
      emitStates(room);
      socket.emit("game:ack", { moveId, ok: true });
      driveAI(room);
    } catch (e) { socket.emit("game:error", { moveId, code: e.code || "ILLEGAL", message: e.message }); }
  });

  socket.on("game:next_hand", ({ code, moveId } = {}) => {
    const room = rooms.get(String(code || "").toUpperCase());
    if (!room?.game) return socket.emit("game:error", { moveId, code: "NO_GAME" });
    if (room.hostId !== userId) return socket.emit("game:error", { moveId, code: "ONLY_HOST" });
    try {
      const nextNo = room.game.state.handNumber + 1;
      const seed = newSeed();
      room.game.nextHand(seed);
      registerSeed(room, nextNo, seed);
      room.status = "playing";
      emitStates(room);
      socket.emit("game:ack", { moveId, ok: true });
      driveAI(room);
    } catch (e) { socket.emit("game:error", { moveId, code: e.code || "ILLEGAL", message: e.message }); }
  });

  const lastChat = new Map();
  socket.on("chat:message", ({ code, text } = {}) => {
    const room = rooms.get(String(code || "").toUpperCase());
    if (!room) return;
    const seat = seatOf(room, userId);
    if (seat < 0) return;
    const now = Date.now();
    if (now - (lastChat.get(socket.id) || 0) < 500) return;
    lastChat.set(socket.id, now);
    const msg = { seat, userId, name: socket.user.displayName, text: String(text || "").slice(0, 300), at: new Date().toISOString() };
    broadcastRoom(room, "chat:message", msg);
  });

  socket.on("disconnect", () => {
    // keep presence if another socket for same user lives
    const stillOnline = [...io.sockets.sockets.values()].some((s) => s.user?.id === userId && s.id !== socket.id);
    if (!stillOnline) onlineUsers.delete(userId);
    for (const room of rooms.values()) {
      const seat = seatOf(room, userId);
      if (seat < 0) continue;
      room.seats[seat].connected = false;
      broadcastRoom(room, "player:disconnected", { seat, userId, graceMs: GRACE_MS });
      clearTimeout(room.graceTimers[seat]);
      room.graceTimers[seat] = setTimeout(() => {
        const s = room.seats[seat];
        if (s.userId === userId && !s.connected && room.status === "playing") {
          s.tempAI = true; s.aiLevel = s.aiLevel ?? room.aiLevel;
          broadcastRoom(room, "player:temp_ai", { seat, userId });
          driveAI(room);
        }
      }, GRACE_MS);
    }
  });
});

httpServer.listen(PORT, () => {
  console.log(`ASA HOKM backend listening on :${PORT} (health: /health, admin: /admin, play: /play)`);
});

/* ---------------- housekeeping ---------------- */
// Sweep stale rooms so the process does not accumulate dead tables forever:
//  - finished rooms are dropped 1h after the match ended,
//  - waiting rooms with no connected human are dropped after 6h.
setInterval(() => {
  const now = Date.now();
  for (const room of rooms.values()) {
    const idleMs = now - (room.lastActiveAt || room.createdAt);
    const anyConnectedHuman = room.seats.some((s) => s.userId && s.connected);
    if (room.status === "finished" && idleMs > 3600e3) rooms.delete(room.code);
    else if (room.status === "waiting" && !anyConnectedHuman && idleMs > 6 * 3600e3) rooms.delete(room.code);
  }
}, 300e3).unref();
