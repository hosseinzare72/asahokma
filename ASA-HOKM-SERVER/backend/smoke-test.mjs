/**
 * ASA HOKM — backend smoke test (no external test framework).
 * Boots nothing itself: point it at an already-running server.
 * Usage: node smoke-test.mjs [baseUrl]   (default http://127.0.0.1:4310)
 */
const BASE = process.argv[2] || "http://127.0.0.1:4310";
let pass = 0, fail = 0;
const t = (name, cond, extra) => { if (cond) { pass++; console.log("  ✔", name); } else { fail++; console.error("  ✘", name, extra ?? ""); } };

async function api(path, body, token, method = "POST") {
  const r = await fetch(BASE + path, {
    method,
    headers: { "Content-Type": "application/json", ...(token ? { Authorization: "Bearer " + token } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  return { code: r.status, json: await r.json().catch(() => null) };
}

const uniq = Date.now().toString(36);
console.log(`Smoke test against ${BASE}\n`);

/* health */
{
  const h = await api("/health", null, null, "GET");
  t("GET /health ok", h.code === 200 && h.json?.status === "ok", h);
}

/* auth */
const uname = "smoke_" + uniq;
let token, refresh, userId;
{
  const reg = await api("/api/v1/auth/register", { username: uname, password: "secret123", displayName: "اسموک" });
  t("register 201 + token", reg.code === 201 && !!reg.json?.accessToken, reg);
  token = reg.json?.accessToken; refresh = reg.json?.refreshToken; userId = reg.json?.user?.id;
  const dup = await api("/api/v1/auth/register", { username: uname, password: "secret123" });
  t("duplicate username rejected 409", dup.code === 409, dup);
  const bad = await api("/api/v1/auth/login", { username: uname, password: "wrong!!!" });
  t("bad password rejected 401", bad.code === 401, bad);
  const ok = await api("/api/v1/auth/login", { username: uname, password: "secret123" });
  t("login 200", ok.code === 200 && !!ok.json?.accessToken, ok);
}
/* token refresh */
{
  const r = await api("/api/v1/auth/refresh", { refreshToken: refresh });
  t("refresh token works", r.code === 200 && !!r.json?.accessToken, r);
  token = r.json?.accessToken ?? token;
}
/* profile */
{
  const p = await api("/api/v1/profile", null, token, "GET");
  t("profile readable", p.code === 200 && p.json?.user?.username === uname, p);
  const patch = await api("/api/v1/profile", { displayName: "اسموک ۲" }, token, "PATCH");
  t("profile patchable", patch.code === 200 && patch.json?.user?.displayName === "اسموک ۲", patch);
}
/* social endpoints used by the Android client */
{
  const u2 = await api("/api/v1/auth/register", { username: "smokeb_" + uniq, password: "secret123", displayName: "بازیکن دوم" });
  const t2 = u2.json?.accessToken, id2 = u2.json?.user?.id;
  const search = await api(`/api/v1/users/search?q=${encodeURIComponent("بازیکن")}`, null, token, "GET");
  t("user search finds users", search.code === 200 && (search.json?.users?.length ?? 0) >= 1, search);
  const fr = await api("/api/v1/friends/request", { toUserId: id2 }, token);
  t("friend request 201", fr.code === 201, fr);
  const inbox = await api("/api/v1/friends", null, t2, "GET");
  const reqId = inbox.json?.incoming?.[0]?.id;
  t("incoming request visible", inbox.code === 200 && !!reqId, inbox);
  const acc = await api(`/api/v1/friends/request/${reqId}/respond`, { accept: true }, t2);
  t("friend accept ok", acc.code === 200, acc);
  const list = await api("/api/v1/friends", null, token, "GET");
  t("friend listed after accept", (list.json?.friends?.some((f) => f.user?.id === id2)) ?? false, list);
  const inv = await api("/api/v1/friends/invite", { toUserId: id2 }, token);
  t("friend invite creates room", inv.code === 200 && !!inv.json?.room?.code, inv);
  const pm = await api(`/api/v1/messages/${id2}`, { text: "سلام!" }, token);
  t("PM send 201", pm.code === 201, pm);
  const pmList = await api(`/api/v1/messages/${userId}`, null, t2, "GET");
  t("PM history readable", pmList.code === 200 && (pmList.json?.messages?.length ?? 0) >= 1, pmList);
  const rep = await api("/api/v1/reports", { reason: "تست گزارش" }, token);
  t("report accepted 201", rep.code === 201, rep);
}
/* groups */
{
  const gc = await api("/api/v1/groups", { name: "گروه اسموک", description: "تست" }, token);
  t("group create 201", gc.code === 201, gc);
  const gid = gc.json?.group?.id;
  const gl = await api("/api/v1/groups", null, token, "GET");
  t("group listed", gl.code === 200 && (gl.json?.groups?.length ?? 0) >= 1, gl);
  const gm = await api(`/api/v1/groups/${gid}/messages`, { text: "سلام گروه" }, token);
  t("group message 201", gm.code === 201, gm);
  const gml = await api(`/api/v1/groups/${gid}/messages`, null, token, "GET");
  t("group history readable", gml.code === 200 && (gml.json?.messages?.length ?? 0) >= 1, gml);
  const leave = await api(`/api/v1/groups/${gid}/leave`, {}, token);
  t("group leave ok", leave.code === 200, leave);
}
/* rooms */
{
  const room = await api("/api/v1/rooms", { fillAI: true, aiLevel: 2, targetScore: 3 }, token);
  t("room create 201", room.code === 201 && !!room.json?.room?.code, room);
  const code = room.json?.room?.code;
  const start = await api(`/api/v1/rooms/${code}/start`, {}, token);
  t("match start 200", start.code === 200, start);
  const badLeave = await api(`/api/v1/rooms/${code}/leave`, {}, null);
  t("leave without token 401", badLeave.code === 401, badLeave);
}
/* leaderboards & tournaments */
{
  const lb = await api("/api/v1/leaderboards", null, null, "GET");
  t("leaderboard public", lb.code === 200 && Array.isArray(lb.json?.leaderboard), lb);
  const lg = await api("/api/v1/leagues", null, null, "GET");
  t("leagues listed", lg.code === 200 && (lg.json?.leagues?.length ?? 0) === 10, lg);
  const tr = await api("/api/v1/tournaments", null, null, "GET");
  t("tournaments listed", tr.code === 200 && (tr.json?.tournaments?.length ?? 0) >= 2, tr);
  const reg = await api("/api/v1/tournaments/t-weekly/register", {}, token);
  t("tournament register ok", reg.code === 200, reg);
}
/* unauthorized guards */
{
  const noAuth = await api("/api/v1/profile", null, null, "GET");
  t("profile without token 401", noAuth.code === 401, noAuth);
  const badToken = await api("/api/v1/profile", null, "not-a-jwt", "GET");
  t("invalid token 401", badToken.code === 401, badToken);
}

console.log(`\nSmoke: ${pass} passed, ${fail} failed`);
process.exit(fail ? 1 : 0);
