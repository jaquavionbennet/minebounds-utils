/** An enchant is shown once this many players have it. */
export const MIN_PLAYERS = 2;
const MIN_SECS = 300, SHOWN = 150, TOP = 20;

const mean = (c) => `SUM(${c} * s) / SUM(s) ${c}`;
const rank = (c, by) => `ROW_NUMBER() OVER (PARTITION BY ${by} ORDER BY ${c}) n${c}`;
const median = (c) => `AVG(CASE WHEN n${c} IN ((n + 1) / 2, (n + 2) / 2) THEN ${c} END) ${c}`;

/**
 * Where someone mines and how high their enchants are matter more than which enchants they have. So each rate is also
 * divided by the average of everyone at the same mine and level bracket: 1.2 is 20% more than the others there.
 * The middle player counts, not the average one, and the average leaves out what's over 5 times the middle, so a few
 * made-up results can't move much.
 */
const RATES = `
  r AS (SELECT player, build, lvl, mine, SUM(secs) s, SUM(xp) * 60 / SUM(secs) x, SUM(shards) * 60 / SUM(secs) h, SUM(gems) * 60 / SUM(secs) g
        FROM runs WHERE updated > ?1 GROUP BY player, build, lvl, mine HAVING s >= 60),
  w AS (SELECT *, COUNT(*) OVER (PARTITION BY lvl, mine) n, ${["x", "h", "g"].map((c) => rank(c, "lvl, mine"))} FROM r),
  m AS (SELECT lvl, mine, ${["x", "h", "g"].map((c) => median(c).replace(/.$/, "m" + c))} FROM w GROUP BY lvl, mine),
  b AS (SELECT lvl, mine, ${["x", "h", "g"].map((c) => `AVG(MIN(${c}, m${c} * 5)) a${c}`)} FROM r JOIN m USING (lvl, mine) GROUP BY lvl, mine),
  q AS (SELECT r.*, CASE WHEN ax > 0 THEN x / ax ELSE 1 END rx, CASE WHEN ah > 0 THEN h / ah ELSE 1 END rh, CASE WHEN ag > 0 THEN g / ag ELSE 1 END rg
        FROM r JOIN b USING (lvl, mine))`;

/**
 * Each player's best result in each level bracket, for XP, shards and gems: the top of each. A result over 10 times the middle
 * of at least 3 players at the same mine and level is made up or a mistake.
 * ponytail: with fewer players there's nothing to compare with, so a made-up result shows. Delete its rows by hand if that happens.
 */
export const BOARD = `WITH ${RATES},
  l AS (SELECT q.* FROM q JOIN m USING (lvl, mine) JOIN (SELECT lvl, mine, COUNT(DISTINCT player) c FROM r GROUP BY lvl, mine) USING (lvl, mine)
        WHERE s >= ${MIN_SECS} AND (c < 3 OR (x <= mx * 10 AND h <= mh * 10 AND (mg = 0 OR g <= mg * 10)))),
  d AS (SELECT *, ${["x", "h", "g"].map((c) => `ROW_NUMBER() OVER (PARTITION BY player, lvl ORDER BY ${c} DESC) d${c}`)} FROM l),
  t AS (SELECT *, ${["x", "h", "g"].map((c) => `ROW_NUMBER() OVER (PARTITION BY lvl, d${c} = 1 ORDER BY ${c} DESC) t${c}`)} FROM d)
  SELECT player, name, build, lvl, mine, s / 60 minutes, x, h, g FROM t LEFT JOIN names USING (player)
  WHERE ${["x", "h", "g"].map((c) => `(d${c} = 1 AND t${c} <= ${TOP})`).join(" OR ")} ORDER BY lvl DESC, x DESC LIMIT 300`;

export const PARTS = `WITH ${RATES},
  p AS (SELECT value part, player, SUM(s) s, ${["rx", "rh", "rg"].map(mean)} FROM q, json_each(q.build) GROUP BY value, player HAVING SUM(s) >= ${MIN_SECS}),
  o AS (SELECT *, COUNT(*) OVER (PARTITION BY part) n, ${["rx", "rh", "rg"].map((c) => rank(c, "part"))} FROM p)
  SELECT part, n players, SUM(s) / 60 minutes, ${["rx", "rh", "rg"].map(median)} FROM o GROUP BY part HAVING n >= ?2 ORDER BY players DESC LIMIT ${SHOWN}`;

export const SOURCES = `SELECT key source, SUM(value) amount, COUNT(DISTINCT player) players FROM runs, json_each(runs.src) WHERE updated > ?1 GROUP BY key HAVING players >= ?2 ORDER BY amount DESC LIMIT 60`;

export const TOTALS = `SELECT COUNT(*) rows, COUNT(DISTINCT player) players, COALESCE(SUM(secs), 0) / 60 minutes FROM runs WHERE updated > ?1`;

const short = (n) => (n == null ? 0 : Number(n.toPrecision(4)));

/** The id itself is secret: whoever has it can delete the player's results. */
const tag = async (id) => [...new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode("tag" + id)))].slice(0, 4).map((b) => b.toString(16).padStart(2, "0")).join("");

/** `all(sql, ...args)` runs a query and resolves to its rows. */
export async function summarize(all, now, since, minPlayers = MIN_PLAYERS) {
  const [[totals], board, parts, sources] = await Promise.all([all(TOTALS, since), all(BOARD, since), all(PARTS, since, minPlayers), all(SOURCES, since, minPlayers)]);
  return {
    rows: totals.rows,
    json: JSON.stringify({
      v: 1, at: now, players: totals.players, minutes: short(totals.minutes),
      board: await Promise.all(board.map(async (b) => ({ tag: await tag(b.player), name: b.name ?? undefined, parts: JSON.parse(b.build), lvl: b.lvl, mine: b.mine, minutes: short(b.minutes), rate: [short(b.x), short(b.h), short(b.g)] }))),
      parts: parts.map((p) => ({ name: p.part, players: p.players, minutes: short(p.minutes), index: [short(p.rx), short(p.rh), short(p.rg)] })),
      sources: Object.fromEntries(sources.map((s) => [s.source, short(s.amount)])),
    }),
  };
}
