/** A build or enchant is shown once this many players have it. */
export const MIN_PLAYERS = 2;
const MIN_SECS = 300, SHOWN = 150;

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

export const BUILDS = `WITH ${RATES},
  p AS (SELECT build, lvl, player, SUM(s) s, ${["x", "h", "g", "rx", "rh", "rg"].map(mean)} FROM q GROUP BY build, lvl, player HAVING SUM(s) >= ${MIN_SECS}),
  o AS (SELECT *, COUNT(*) OVER (PARTITION BY build, lvl) n, ${["x", "h", "g", "rx", "rh", "rg"].map((c) => rank(c, "build, lvl"))} FROM p)
  SELECT build, lvl, n players, SUM(s) / 60 minutes, ${["x", "h", "g", "rx", "rh", "rg"].map(median)} FROM o GROUP BY build, lvl HAVING n >= ?2 ORDER BY players DESC, minutes DESC LIMIT ${SHOWN}`;

export const PARTS = `WITH ${RATES},
  p AS (SELECT value part, player, SUM(s) s, ${["rx", "rh", "rg"].map(mean)} FROM q, json_each(q.build) GROUP BY value, player HAVING SUM(s) >= ${MIN_SECS}),
  o AS (SELECT *, COUNT(*) OVER (PARTITION BY part) n, ${["rx", "rh", "rg"].map((c) => rank(c, "part"))} FROM p)
  SELECT part, n players, SUM(s) / 60 minutes, ${["rx", "rh", "rg"].map(median)} FROM o GROUP BY part HAVING n >= ?2 ORDER BY players DESC LIMIT ${SHOWN}`;

export const SOURCES = `SELECT key source, SUM(value) amount, COUNT(DISTINCT player) players FROM runs, json_each(runs.src) WHERE updated > ?1 GROUP BY key HAVING players >= ?2 ORDER BY amount DESC LIMIT 60`;

export const TOTALS = `SELECT COUNT(*) rows, COUNT(DISTINCT player) players, COALESCE(SUM(secs), 0) / 60 minutes FROM runs WHERE updated > ?1`;

const short = (n) => (n == null ? 0 : Number(n.toPrecision(4)));

/** `all(sql, ...args)` runs a query and resolves to its rows. */
export async function summarize(all, now, since, minPlayers = MIN_PLAYERS) {
  const [[totals], builds, parts, sources] = await Promise.all([all(TOTALS, since), all(BUILDS, since, minPlayers), all(PARTS, since, minPlayers), all(SOURCES, since, minPlayers)]);
  const rates = (o) => ({ players: o.players, minutes: short(o.minutes), ...("x" in o ? { rate: [short(o.x), short(o.h), short(o.g)] } : {}), index: [short(o.rx), short(o.rh), short(o.rg)] });
  return {
    rows: totals.rows,
    json: JSON.stringify({
      v: 1, at: now, players: totals.players, minutes: short(totals.minutes),
      builds: builds.map((b) => ({ parts: JSON.parse(b.build), lvl: b.lvl, ...rates(b) })),
      parts: parts.map((p) => ({ name: p.part, ...rates(p) })),
      sources: Object.fromEntries(sources.map((s) => [s.source, short(s.amount)])),
    }),
  };
}
