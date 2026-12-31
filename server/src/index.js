import { proven } from "./mojang.js";
import { merge, parse } from "./report.js";
import { summarize } from "./summary.js";

const DAY = 86_400_000, KEEP = 21 * DAY;
const EMPTY = JSON.stringify({ v: 1, at: 0, players: 0, minutes: 0, board: [], parts: [], sources: {} });
const reply = (body, status = 200) => new Response(body, { status, headers: { "content-type": "application/json", "cache-control": "max-age=120" } });
const refuse = (status, why) => reply(JSON.stringify({ error: why }), status);

// The whole list as one text, made when someone changes theirs: then reading it costs one row, however many there are.
const LOOKS = "INSERT INTO summary SELECT 2, ?, COUNT(*), json_group_object(player, look) FROM looks WHERE true ON CONFLICT (id) DO UPDATE SET at = excluded.at, rows = excluded.rows, json = excluded.json";

const latest = async (db) => (await db.prepare("SELECT json FROM summary WHERE id = 1").first("json")) ?? EMPTY;

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (request.method === "GET" && path === "/v1/stats") return reply(await latest(env.DB));
    if (request.method === "GET" && path === "/v1/looks") return reply(`{"v":1,"looks":${(await env.DB.prepare("SELECT json FROM summary WHERE id = 2").first("json")) ?? "{}"}}`);
    if (!["POST /v1/report", "DELETE /v1/report", "POST /v1/name", "DELETE /v1/name", "POST /v1/looks"].includes(`${request.method} ${path}`)) return refuse(404, "not found");

    // The address is only used to count requests in the last minute. It isn't stored.
    const { success } = await env.LIMIT.limit({ key: request.headers.get("cf-connecting-ip") ?? "" });
    if (!success) return refuse(429, "too many reports");
    if (Number(request.headers.get("content-length") ?? 0) > 8192) return refuse(413, "too long");
    const text = await request.text();
    if (text.length > 8192) return refuse(413, "too long");
    let body;
    try { body = JSON.parse(text); } catch { return refuse(400, "not JSON"); }

    if (path === "/v1/looks") {
      if (!/^[0-9a-f]{32}$/.test(body?.id)) return refuse(400, "no id");
      if (body.look !== "" && !/^[a-z_]{1,20}(\/[a-z_]{1,20}){2}$/.test(body.look)) return refuse(400, "no look");
      const who = await proven(body, env.KEYS);
      if (!who) return refuse(400, "not proven");
      await (body.look === "" ? env.DB.prepare("DELETE FROM looks WHERE player = ?").bind(who.account)
        : env.DB.prepare("INSERT INTO looks VALUES (?, ?, ?) ON CONFLICT DO UPDATE SET look = excluded.look, updated = excluded.updated").bind(who.account, body.look, Date.now())).run();
      await env.DB.prepare(LOOKS).bind(Date.now()).run();
      return reply("{}");
    }
    if (request.method === "DELETE" || path === "/v1/name") {
      if (!/^[0-9a-f]{32}$/.test(body?.id)) return refuse(400, "no id");
      if (request.method === "POST") {
        const who = await proven(body, env.KEYS);
        if (!who) return refuse(400, "not proven");
        await env.DB.prepare("INSERT INTO names VALUES (?, ?, ?) ON CONFLICT DO UPDATE SET name = excluded.name, updated = excluded.updated").bind(body.id, who.name, Date.now()).run();
        return reply("{}");
      }
      let { meta: { changes } } = await env.DB.prepare("DELETE FROM names WHERE player = ?").bind(body.id).run();
      if (path === "/v1/report") changes += (await env.DB.prepare("DELETE FROM runs WHERE player = ?").bind(body.id).run()).meta.changes;
      // What was taken back shouldn't wait for its turn: the next hour's summary leaves it out.
      if (changes) await env.DB.prepare("UPDATE summary SET at = 0 WHERE id = 1").run();
      return reply("{}");
    }

    const r = parse(body);
    if (!r) return refuse(400, "not a plausible report");
    const key = [r.id, r.build, r.lvl, r.mine, r.prestige];
    const old = await env.DB.prepare("SELECT src FROM runs WHERE player = ? AND build = ? AND lvl = ? AND mine = ? AND prestige = ?").bind(...key).first("src");
    await env.DB.prepare(`INSERT INTO runs VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO UPDATE SET
        secs = secs + excluded.secs, blocks = blocks + excluded.blocks, xp = xp + excluded.xp, shards = shards + excluded.shards, gems = gems + excluded.gems,
        src = excluded.src, updated = excluded.updated`)
      .bind(...key, r.secs, r.blocks, r.xp, r.shards, r.gems, JSON.stringify(merge(JSON.parse(old ?? "{}"), r.src)), Date.now()).run();
    return reply(await latest(env.DB));
  },

  async scheduled(event, env) {
    const now = event.scheduledTime, daily = new Date(now).getUTCHours() === 0;
    // ponytail: a summary reads about 100 rows for each stored one, and the free plan allows 5 million a day. So the more is stored, the longer
    // it waits, which keeps summaries to about 2 million a day: hourly up to 800 rows, daily from 20,000. Keep totals per build if that gets too stale.
    const last = await env.DB.prepare("SELECT at, rows FROM summary WHERE id = 1").first();
    if (!daily && last && now - last.at < last.rows * 4_320) return;
    if (daily) {
      await env.DB.prepare("DELETE FROM runs WHERE updated < ?").bind(now - KEEP).run();
      await env.DB.prepare("DELETE FROM names WHERE updated < ? AND player NOT IN (SELECT player FROM runs)").bind(now - KEEP).run();
      await env.DB.prepare("DELETE FROM looks WHERE updated < ?").bind(now - KEEP).run();
      await env.DB.prepare(LOOKS).bind(now).run();
    }
    const all = async (sql, ...args) => (await env.DB.prepare(sql).bind(...args).all()).results;
    const s = await summarize(all, now, now - KEEP);
    await env.DB.prepare("INSERT INTO summary VALUES (1, ?, ?, ?) ON CONFLICT (id) DO UPDATE SET at = excluded.at, rows = excluded.rows, json = excluded.json").bind(now, s.rows, s.json).run();
  },
};
