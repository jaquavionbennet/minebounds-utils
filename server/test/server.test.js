import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import worker from "../src/index.js";

/** The parts of Cloudflare's database and rate limiter the server uses, over a real SQLite. */
function environment(limit = Infinity) {
  const db = new DatabaseSync(":memory:");
  db.exec(readFileSync(new URL("../schema.sql", import.meta.url), "utf8"));
  const numbered = (sql, args) => (/\?\d/.test(sql) ? [Object.fromEntries(args.map((a, i) => ["?" + (i + 1), a]).filter(([k]) => sql.includes(k)))] : args);
  const prepare = (sql, args = []) => ({
    bind: (...a) => prepare(sql, a),
    first: async (column) => db.prepare(sql).get(...numbered(sql, args))?.[column] ?? null,
    all: async () => ({ results: db.prepare(sql).all(...numbered(sql, args)) }),
    run: async () => db.prepare(sql).run(...numbered(sql, args)),
  });
  return { DB: { prepare }, LIMIT: { limit: async () => ({ success: limit-- > 0 }) }, db };
}
const send = (env, body, method = "POST") => worker.fetch(new Request("https://x/v1/report", { method, body: typeof body === "string" ? body : JSON.stringify(body) }), env);
const id = (n) => n.toString(16).padStart(32, "0");
const report = (n, enchants, more = {}) => ({ v: 1, id: id(n), pick: "Scrap Pickaxe", enchants, mine: "G", prestige: 1, secs: 300, blocks: 400, xp: 1000, shards: 500, gems: 2000, src: { "xp:Blocks": 900, "xp:Scholar": 100, "gems:Selling": 2000 }, ...more });
const summary = async (env) => {
  await worker.scheduled({ scheduledTime: Date.now() }, env);
  return (await worker.fetch(new Request("https://x/v1/stats"), env)).json();
};

test("totals add up per player, and the answer is the latest summary", async () => {
  const env = environment();
  assert.equal((await (await send(env, report(1, { Blast: 12, Arc: 14 }))).json()).players, 0);
  await send(env, report(1, { Arc: 15, Blast: 13 })); // Same build and bracket, in another order.
  const rows = env.db.prepare("SELECT * FROM runs").all();
  assert.equal(rows.length, 1);
  assert.deepEqual([rows[0].secs, rows[0].xp, rows[0].lvl, rows[0].build, JSON.parse(rows[0].src)["xp:Scholar"]], [600, 2000, 10, '["Scrap Pickaxe","Arc","Blast"]', 200]);
});

test("builds are compared with others at the same mine and level", async () => {
  const env = environment();
  // Blast gives 20% more XP everywhere. But its players are in the poor mine, so plain rates say the opposite.
  for (let n = 0; n < 6; n++) {
    await send(env, report(n, { Blast: 10 }, { mine: n < 5 ? "A" : "Z", xp: n < 5 ? 120 : 1200 }));
    await send(env, report(10 + n, { Arc: 10 }, { mine: n < 1 ? "A" : "Z", xp: n < 1 ? 100 : 1000 }));
  }
  await send(env, report(99, { Arc: 10 }, { xp: 1e12, mine: "Z" })); // Made up. The middle player decides.
  const s = await summary(env);
  const build = (name) => s.builds.find((b) => b.parts.includes(name));
  assert.equal(build("Blast").players, 6);
  assert.ok(build("Blast").rate[0] < build("Arc").rate[0]);
  assert.equal(s.parts.find((p) => p.name === "Scrap Pickaxe").players, 13);
  assert.equal(s.sources["xp:Scholar"], 1300);

  const index = (name) => s.parts.find((p) => p.name === name).index[0];
  assert.ok(index("Blast") > index("Arc") && index("Arc") > 0.3, JSON.stringify(s.parts));
});

test("one player alone is not shown, and can delete everything", async () => {
  const env = environment();
  await send(env, report(1, { Arc: 5 }));
  let s = await summary(env);
  assert.deepEqual([s.players, s.builds, s.parts, s.sources], [1, [], [], {}]);
  assert.equal((await send(env, { id: id(1) }, "DELETE")).status, 200);
  assert.equal((await summary(env)).players, 0);
});

test("what the mod sends is accepted", async () => {
  const sent = JSON.parse(readFileSync(new URL("../../tools/selftest/data/report.json", import.meta.url), "utf8"));
  assert.equal((await send(environment(), { ...sent, id: id(1) })).status, 200);
});

test("bad reports are refused", async () => {
  const env = environment(), ok = report(1, { Arc: 5 });
  const bad = [{ ...ok, id: "x" }, { ...ok, secs: 5 }, { ...ok, secs: 1e9 }, { ...ok, xp: -1 }, { ...ok, xp: "5" }, { ...ok, xp: null }, { ...ok, mine: "GG" }, { ...ok, pick: "<b>" },
    { ...ok, enchants: {} }, { ...ok, enchants: { "Arc\n": 5 } }, { ...ok, enchants: { Arc: 5.5 } }, { ...ok, pets: "x" }, { ...ok, src: { "a:b": 1 } }, { ...ok, v: 2 }, [], null, "{", "x".repeat(9000)];
  for (const b of bad) assert.ok([400, 413].includes((await send(env, b)).status), JSON.stringify(b)?.slice(0, 80));
  assert.equal(env.db.prepare("SELECT COUNT(*) n FROM runs").get().n, 0);
  assert.equal((await worker.fetch(new Request("https://x/"), env)).status, 404);
  assert.equal((await send(environment(0), ok)).status, 429);
});
