/** Turns a report from the mod into the values that get stored, or null if anything about it isn't plausible. Nothing a client sends is trusted. */
export function parse(r) {
  if (!r || typeof r !== "object" || r.v !== 1 || !/^[0-9a-f]{32}$/.test(r.id)) return null;
  const amount = (n, max) => (typeof n === "number" && Number.isFinite(n) && n >= 0 && n <= max ? n : NaN);
  const name = (s) => typeof s === "string" && /^[A-Za-z][A-Za-z0-9' .+%-]{0,31}$/.test(s);

  const secs = amount(r.secs, 900), blocks = amount(r.blocks, 900 * 2000);
  const xp = amount(r.xp, 1e12), shards = amount(r.shards, 1e12), gems = amount(r.gems, 1e15), prestige = amount(r.prestige, 1000);
  if ([secs, blocks, xp, shards, gems, prestige].some(Number.isNaN) || secs < 10 || !Number.isInteger(prestige)) return null;
  if (!/^[A-Z]$/.test(r.mine) || !name(r.pick)) return null;

  const enchants = Object.entries(r.enchants ?? {}), pets = r.pets ?? [], boosters = r.boosters ?? [];
  if (enchants.length < 1 || enchants.length > 12 || !enchants.every(([n, l]) => name(n) && Number.isInteger(l) && l >= 1 && l <= 1000)) return null;
  if (!Array.isArray(pets) || !Array.isArray(boosters) || pets.length > 6 || boosters.length > 6 || ![...pets, ...boosters].every(name)) return null;

  const src = Object.entries(r.src ?? {});
  if (src.length > 40 || !src.every(([k, n]) => /^(xp|shards|gems):[A-Za-z][A-Za-z' ]{0,31}$/.test(k) && !Number.isNaN(amount(n, 1e15)))) return null;

  const parts = [r.pick, ...enchants.map(([n]) => n).sort(), ...[...pets].sort().map((p) => "Pet: " + p), ...[...boosters].sort().map((b) => "Booster: " + b)];
  const average = enchants.reduce((sum, [, l]) => sum + l, 0) / enchants.length;
  return { id: r.id, build: JSON.stringify([...new Set(parts)]), lvl: Math.floor(average / 10) * 10, mine: r.mine, prestige, secs, blocks, xp, shards, gems, src: Object.fromEntries(src) };
}

export function merge(old, more) {
  const sum = { ...old };
  for (const [k, n] of Object.entries(more)) sum[k] = (sum[k] ?? 0) + n;
  return sum;
}
