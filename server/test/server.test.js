import assert from "node:assert/strict";
import { generateKeyPairSync, sign } from "node:crypto";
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
    first: async (column) => { const row = db.prepare(sql).get(...numbered(sql, args)); return (column ? row?.[column] : row) ?? null; },
    all: async () => ({ results: db.prepare(sql).all(...numbered(sql, args)) }),
    run: async () => ({ meta: db.prepare(sql).run(...numbered(sql, args)) }),
  });
  return { DB: { prepare }, LIMIT: { limit: async () => ({ success: limit-- > 0 }) }, db };
}
const send = (env, body, method = "POST") => worker.fetch(new Request("https://x/v1/report", { method, body: typeof body === "string" ? body : JSON.stringify(body) }), env);
const id = (n) => n.toString(16).padStart(32, "0");
const report = (n, enchants, more = {}) => ({ v: 1, id: id(n), pick: "Scrap Pickaxe", enchants, mine: "G", prestige: 1, secs: 300, blocks: 400, xp: 1000, shards: 500, gems: 2000, src: { "xp:Blocks": 900, "xp:Scholar": 100, "gems:Selling": 2000 }, ...more });
let clock = Date.now();
const summary = async (env) => {
  await worker.scheduled({ scheduledTime: (clock += 3_600_000) }, env); // The next hour's run.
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
  assert.equal(s.board[0].parts[1], "Blast"); // The best at the rich mine, and the made-up one is left out.
  assert.equal(Math.max(...s.board.map((b) => b.rate[0])), 240);
  assert.equal(s.parts.find((p) => p.name === "Scrap Pickaxe").players, 13);
  assert.equal(s.sources["xp:Scholar"], 1300);

  const index = (name) => s.parts.find((p) => p.name === name).index[0];
  assert.ok(index("Blast") > index("Arc") && index("Arc") > 0.3, JSON.stringify(s.parts));
});

test("one player alone is on the board, and can delete everything", async () => {
  const env = environment();
  await send(env, report(1, { Arc: 5 }));
  let s = await summary(env);
  assert.deepEqual([s.players, s.board.length, s.parts, s.sources], [1, 1, [], {}]);
  assert.ok(!JSON.stringify(s).includes(id(1)));
  assert.equal((await send(env, { id: id(1) }, "DELETE")).status, 200);
  assert.equal((await summary(env)).players, 0);
});

test("the board has each player's best result per level, for each kind of gain", async () => {
  const env = environment();
  for (let n = 0; n < 30; n++) await send(env, report(n, { Arc: 10 }, { xp: 1000 + n, shards: 1000 - n, gems: 0 }));
  await send(env, report(29, { Blast: 10 }, { xp: 5000, shards: 1 })); // A better build of the same player.
  await send(env, report(28, { Blast: 10 }, { xp: 9000, secs: 100 })); // Too short.
  const { board } = await summary(env), top = (u) => [...board].sort((a, b) => b.rate[u] - a.rate[u]);
  assert.deepEqual([top(0)[0].rate[0], top(0)[0].parts[1], top(0)[1].rate[0]], [1000, "Blast", 205.6]);
  assert.equal(top(1)[0].rate[1], 200);
  assert.equal(top(1)[0].mine, "G");
});

test("names are only shown once proven, and can be taken back", async () => {
  const pair = () => generateKeyPairSync("rsa", { modulusLength: 2048 });
  const mojang = pair(), steve = pair(), alex = pair();
  const der = (k) => k.publicKey.export({ type: "spki", format: "der" }), by = (k, hash, data) => sign(hash, Buffer.from(data), k.privateKey).toString("base64");
  const expires = Date.now() + 1e6;
  const proof = (n, uuid, name, key, signer = key) => {
    const profile = Buffer.from(JSON.stringify({ profileId: uuid, profileName: name })).toString("base64"), head = Buffer.alloc(24);
    head.write(uuid, "hex");
    head.writeBigInt64BE(BigInt(expires), 16);
    return { id: id(n), profile, profileSig: by(mojang, "sha1", profile), key: der(key).toString("base64"), expires, keySig: by(mojang, "sha1", Buffer.concat([head, der(key)])), sig: by(signer, "sha256", "mbutils" + id(n)) };
  };
  const env = environment(), k = der(mojang).toString("base64");
  env.KEYS = { profiles: [k], players: [k] };
  const name = async (body, method = "POST") => (await worker.fetch(new Request("https://x/v1/name", { method, body: JSON.stringify(body) }), env)).status;
  const shown = async () => (await summary(env)).board[0].name;
  await send(env, report(1, { Arc: 5 }));

  const uuid = "a".repeat(32), ok = proof(1, uuid, "Steve", steve), other = proof(1, "b".repeat(32), "Alex", alex);
  const forged = [{ id: id(1) }, { ...ok, id: id(2) }, { ...ok, profile: other.profile }, { ...ok, profile: other.profile, profileSig: other.profileSig }, { ...ok, expires: expires + 1 },
    { ...ok, keySig: ok.profileSig }, proof(1, uuid, "Steve", steve, alex), { ...ok, key: other.key, sig: other.sig }];
  for (const [i, f] of forged.entries()) assert.equal(await name(f), 400, "forgery " + i);
  assert.equal(await shown(), undefined);
  assert.equal(await name(ok), 200);
  assert.equal(await shown(), "Steve");
  assert.equal(await name({ id: id(1) }, "DELETE"), 200);
  assert.equal(await shown(), undefined);
  await name(ok);
  await send(env, { id: id(1) }, "DELETE");
  assert.equal(env.db.prepare("SELECT COUNT(*) n FROM names").get().n, 0);

  // Pickaxe looks need the same proof, and are stored by account: a new id each time changes nothing.
  const look = async (body) => (await worker.fetch(new Request("https://x/v1/looks", { method: "POST", body: JSON.stringify(body) }), env)).status;
  const looks = async () => (await (await worker.fetch(new Request("https://x/v1/looks"), env)).json()).looks;
  assert.deepEqual(await looks(), {});
  for (const [i, f] of forged.entries()) assert.equal(await look({ ...f, look: "haki/none/red" }), 400, "forged look " + i);
  for (const bad of [undefined, null, 5, "haki", "a/b/c/d", 'a"/b/c', "a/b/" + "c".repeat(30)]) assert.equal(await look({ ...ok, look: bad }), 400);
  assert.equal(await look({ ...ok, look: "gold/none/red" }), 200);
  assert.equal(await look({ ...proof(3, uuid, "Steve", steve), look: "haki/lightning/black_red" }), 200);
  assert.equal(await look({ ...other, look: "frost/stars/blue" }), 200);
  assert.deepEqual(await looks(), { [uuid]: "haki/lightning/black_red", ["b".repeat(32)]: "frost/stars/blue" });
  assert.equal(await look({ ...ok, look: "" }), 200);
  assert.deepEqual(Object.keys(await looks()), ["b".repeat(32)]);
  await worker.scheduled({ scheduledTime: new Date("2100-01-01T00:00:00Z").getTime() }, env);
  assert.deepEqual(await looks(), {});
});

test("the more is stored, the less often it's summed up, but what's deleted goes at the next hour", async () => {
  const env = environment(), noon = Date.UTC(2030, 0, 1, 12), hour = 3_600_000;
  const run = async (at) => {
    await worker.scheduled({ scheduledTime: at }, env);
    return env.db.prepare("SELECT at FROM summary WHERE id = 1").get().at;
  };
  await send(env, report(1, { Arc: 5 }));
  env.db.prepare("UPDATE runs SET updated = ?").run(noon);
  assert.equal(await run(noon), noon);
  assert.equal(await run(noon + hour), noon + hour); // Little is stored: every hour.
  env.db.prepare("UPDATE summary SET rows = 10000").run(); // As if it were a lot: every 12 hours.
  assert.equal(await run(noon + 2 * hour), noon + hour);
  await send(env, { id: id(2) }, "DELETE"); // Nothing of theirs was stored, so nothing changes.
  assert.equal(await run(noon + 3 * hour), noon + hour);
  await send(env, { id: id(1) }, "DELETE");
  assert.equal(await run(noon + 4 * hour), noon + 4 * hour);
  env.db.prepare("UPDATE summary SET rows = 1000000").run();
  assert.equal(await run(noon + 12 * hour), noon + 12 * hour); // At midnight, whatever is stored.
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
