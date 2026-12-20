package mbutils.modules;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import mbutils.MbUtils;
import mbutils.Module;
import mbutils.Modules;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Signer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.player.ProfileKeyPair;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * What the player's pickaxe brings in while they're mining, and how builds compare across everyone who shares their results.
 * The HUD lists each gain as a line like "+10 XP". Lines with a name, like "Specimen Case | +4 XP Earned", only say
 * which part of that came from where, and count up for as long as they're shown.
 */
public final class BuildStats extends Module {
    static final String SERVER = System.getProperty("mbutils.stats", "https://mbutils-stats.lying4fun.workers.dev");
    static final List<String> UNITS = List.of("xp", "shards", "gems");
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("mbutils-stats.json");
    /** Mining means the last block was broken at most this long ago. */
    private static final int ACTIVE_TICKS = 100;
    private static final int REPORT_SECS = 300, MIN_SECS = 60;
    /** Icons between the HUD's texts. */
    private static final String ICONS = "[\\uE000-\\uF8FF\\x{F0000}-\\x{10FFFF}]+";
    private static final Pattern GAIN = Pattern.compile("^(?:([^|+]+?) \\|.*?)?\\+([\\d,.]+)([KMB]?) (XP|Shard|Gem)s?( Stored)?.*"),
            SOLD = Pattern.compile("^[^A-Za-z]*Sold [\\d,]+ items? for [^\\d]*([\\d,]+)"), ENCHANT = Pattern.compile("^([A-Z][A-Za-z' ]+) (\\d+|[IVXLC]+)$"), TIMES = Pattern.compile("([\\d.]+)x");
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘꞯʀꜱᴛᴜᴠᴡxʏᴢ";

    /** Chosen by the player, and kept. The id is random and secret: it's what deletes their results. */
    static final class Settings {
        boolean share, told, showName;
        String id = newId();
    }

    /** The pickaxe's build, and where it was used. */
    record Build(String pick, Map<String, Integer> enchants, List<String> boosters, char mine, int prestige) {
        int bracket() {
            return (int) enchants.values().stream().mapToInt(i -> i).average().orElse(0) / 10 * 10;
        }

        /** As the server lists them. */
        List<String> parts() {
            return Stream.of(Stream.of(pick), enchants.keySet().stream(), boosters.stream().map(b -> "Booster: " + b)).flatMap(s -> s).toList();
        }

        /** Levels may go up within a report, as long as they stay in the same bracket. */
        boolean same(Build o) {
            return o != null && parts().equals(o.parts()) && bracket() == o.bracket() && mine == o.mine && prestige == o.prestige;
        }
    }

    static final class Run {
        Build build;
        double secs;
        int blocks;
        final double[] gains = new double[3];
        /** By unit and name, like "xp:Specimen Case". What has no name came straight from mining. */
        final Map<String, Double> sources = new TreeMap<>();

        double perMinute(int unit) {
            return secs < 10 ? 0 : gains[unit] * 60 / secs;
        }

        void add(Run o) {
            for (int i = 0; i < 3; i++) gains[i] += o.gains[i];
            o.sources.forEach((k, n) -> sources.merge(k, n, Double::sum));
        }
    }

    /** What everyone's results come to, as the server sends it. */
    static final class Shared {
        static final class Entry {
            List<String> parts;
            String name, tag, mine;
            int lvl, players;
            double minutes;
            double[] rate, index;
        }

        long at;
        int players;
        double minutes;
        List<Entry> board = List.of(), parts = List.of();
        Map<String, Double> sources = Map.of();
    }

    static Settings settings = new Settings();
    static Shared shared;
    static String status = SERVER.isEmpty() ? "The shared results aren't online yet." : "";
    /** Since the build, mine or level bracket last changed. Shown to the player. */
    static Run current = new Run();

    /** Not sent yet. */
    private Run run = new Run();
    private final ArrayDeque<Run> queue = new ArrayDeque<>();
    private boolean sending;
    private static long askedAt;
    private long nextSend;

    /** Like "Shards 1.5x", from the last look at the boosters menu: nothing else shows them. */
    private static List<String> boosters = List.of();
    private static long boostersUntil;

    private int tick, lastBreak = -ACTIVE_TICKS;
    private BlockPos aim;
    private Map<String, List<Double>> lines = Map.of();
    private Map<String, Double> named = Map.of();
    /** The XP bar. */
    private String percent = "";
    /** Units whose gains have been seen without a name: their named lines are a part of those. */
    private final boolean[] plain = {true, true, false};
    private long gemsShown = -1;
    private double unexplained;

    public BuildStats() {
        super("Build stats", "A leaderboard of the best builds by XP, shards and gems, from everyone who shares their results. Sharing is off until you turn it on.", false);
        key = InputConstants.getKey("key.keyboard.k");
        try {
            if (Files.exists(FILE)) settings = new Gson().fromJson(Files.readString(FILE), Settings.class);
            if (settings == null || settings.id == null) settings = new Settings();
        } catch (IOException | RuntimeException e) {
            MbUtils.LOG.error("Could not read {}", FILE, e);
        }
        MbUtils.listen(PlayerInteractEvent.LeftClickBlock.class, e -> {
            if (Modules.get(name) != this || e.getEntity() != mc.player || mc.level.getBlockState(e.getPos()).isAir()) return;
            countBreak(); // In turbo the next click can come in the same tick.
            aim = e.getPos().immutable();
        });
    }

    @Override
    public void onPress() {
        refresh();
        mc.gui.setScreen(new BuildStatsScreen());
    }

    @Override
    public void onTick() {
        tick++;
        if (!settings.told && !SERVER.isEmpty() && tick > 200) {
            settings.told = true;
            save();
            Modules.say("Press " + key.getDisplayName().getString() + " to see the leaderboard of builds, and to choose whether to share your results.");
        }
        countBreak();
        readGains(tick - lastBreak < ACTIVE_TICKS);
        if (tick % 20 == 0) watchGems();
        if (run.secs >= REPORT_SECS || run.secs >= MIN_SECS && tick - lastBreak > 20 * 60) finish();
        if (!queue.isEmpty() && !sending && System.currentTimeMillis() > nextSend) send(queue.peek());
    }

    @Override
    public void onMenu(AbstractContainerScreen<?> screen, String title) {
        readBoosters(screen.getMenu().slots.stream().map(Slot::getItem).toList());
    }

    private static void readBoosters(List<ItemStack> items) {
        List<String> found = new ArrayList<>();
        boolean menu = false;
        for (ItemStack s : items) {
            var lore = s.get(DataComponents.LORE);
            String name = normal(s.getHoverName().getString());
            if (lore == null || !List.of("Sell Bonus", "Shards Bonus", "Experience Bonus").contains(name)) continue;
            for (Component line : lore.lines()) {
                Matcher m = TIMES.matcher(line.getString());
                if (!normal(line.getString()).startsWith("Effective") || !m.find()) continue;
                menu = true;
                if (Double.parseDouble(m.group(1)) > 1) found.add(name.replace("Bonus", "") + m.group(1) + "x");
            }
        }
        if (!menu) return;
        boosters = found.stream().sorted().toList();
        // ponytail: how long a booster has left isn't read, as none has been seen running yet. Read it from the menu once one has.
        boostersUntil = System.currentTimeMillis() + 30 * 60_000;
    }

    @Override
    public void onChat(String text) {
        Matcher m = SOLD.matcher(text);
        // Blocks are sold after mining them, so this belongs to the last build used.
        if (m.find()) gain(2, "Selling", Double.parseDouble(m.group(1).replace(",", "")), true);
    }

    private void countBreak() {
        if (aim == null || !mc.level.getBlockState(aim).isAir()) return;
        aim = null;
        Build b = read(mc.player.getMainHandItem());
        if (b == null) return;
        if (!b.same(run.build)) {
            Run old = run;
            if (old.secs >= MIN_SECS) finish();
            run = new Run();
            if (old.secs < MIN_SECS) run.add(old); // Too short to say anything, but a sale may be waiting in it.
        }
        if (!b.same(current.build)) current = new Run();
        int since = tick - lastBreak;
        for (Run r : List.of(run, current)) {
            r.build = b;
            r.blocks++;
            if (since < ACTIVE_TICKS) r.secs += since / 20.0;
        }
        lastBreak = tick;
    }

    /** The build in the player's hand, or null if that's not a pickaxe with enchants or the player isn't at a mine. */
    private static Build read(ItemStack pick) {
        Character mine = Modules.get("Mine integrity") instanceof MineIntegrity m ? m.letterHere() : null;
        if (mine == null) return null;
        Map<String, Integer> enchants = enchants(pick);
        String name = pick.getHoverName().getString().replaceAll(ICONS, "").replaceAll("[^A-Za-z0-9' .+%-]", "").strip();
        return enchants.isEmpty() || !name.contains("Pickaxe") ? null : new Build(name, enchants, System.currentTimeMillis() < boostersUntil ? boosters : List.of(), mine, prestige());
    }

    /** The equipped enchants and their levels, as a pickaxe lists them. */
    static Map<String, Integer> enchants(ItemStack pick) {
        Map<String, Integer> enchants = new TreeMap<>();
        var lore = pick.get(DataComponents.LORE);
        if (lore != null) for (Component line : lore.lines()) {
            Matcher m = ENCHANT.matcher(line.getString().replaceAll(ICONS, "").strip());
            if (m.matches()) enchants.put(m.group(1), level(m.group(2)));
        }
        return enchants;
    }

    static int level(String shown) {
        if (Character.isDigit(shown.charAt(0))) return Integer.parseInt(shown);
        int sum = 0, last = 0;
        for (int i = shown.length() - 1; i >= 0; i--) {
            int n = new int[] {1, 5, 10, 50, 100}["IVXLC".indexOf(shown.charAt(i))];
            sum += n < last ? -n : n;
            last = n;
        }
        return sum;
    }

    /** The number in "1-I" at the bottom right: the prestige, before the rank's letter. */
    static int prestige() {
        for (BossEvent bar : bars()) {
            List<String> texts = texts(bar);
            for (int i = 1; i < texts.size() - 1; i++)
                if (texts.get(i).equals("-") && texts.get(i + 1).matches("[A-Z]") && texts.get(i - 1).matches("\\d{1,3}")) return Integer.parseInt(texts.get(i - 1));
            for (String t : texts) if (t.matches("\\d{1,3}-[A-Z]")) return Integer.parseInt(t.substring(0, t.indexOf('-')));
        }
        return 0;
    }

    private void readGains(boolean mining) {
        Map<String, List<Double>> now = new HashMap<>();
        Map<String, Double> nowNamed = new HashMap<>();
        String nowPercent = percent;
        for (BossEvent bar : bars()) {
            for (String text : texts(bar)) {
                if (text.matches("[\\d.]+%")) nowPercent = text;
                Matcher m = GAIN.matcher(text);
                if (!m.matches() || m.group(5) != null) continue; // What's stored is earned later.
                double n = Double.parseDouble(m.group(2).replace(",", "")) * Math.pow(1000, " KMB".indexOf(m.group(3).isEmpty() ? " " : m.group(3)));
                int unit = List.of("XP", "Shard", "Gem").indexOf(m.group(4));
                if (m.group(1) == null) now.computeIfAbsent("" + unit, k -> new ArrayList<>()).add(n);
                else nowNamed.put(unit + normal(m.group(1)), n);
            }
        }
        boolean moved = !nowPercent.equals(percent) && !percent.isEmpty();
        now.forEach((unit, list) -> {
            plain[unit.charAt(0) - '0'] = true;
            List<Double> added = added(lines.getOrDefault(unit, List.of()), list);
            // When a line goes and the same one comes in at once, only the XP bar shows it.
            if (added.isEmpty() && moved && unit.equals("0")) added = List.of(list.getLast());
            for (double n : added) if (mining) gain(unit.charAt(0) - '0', null, n, true);
        });
        percent = nowPercent;
        nowNamed.forEach((k, n) -> {
            double before = named.getOrDefault(k, 0.0);
            if (mining && n != before) gain(k.charAt(0) - '0', k.substring(1), n > before ? n - before : n, !plain[k.charAt(0) - '0']);
        });
        lines = now;
        named = nowNamed;
    }

    /** New lines come in at the end, and the oldest go first. */
    static List<Double> added(List<Double> before, List<Double> now) {
        for (int gone = 0; ; gone++) {
            int kept = before.size() - gone;
            if (kept <= now.size() && before.subList(gone, before.size()).equals(now.subList(0, kept))) return now.subList(kept, now.size());
        }
    }

    private void gain(int unit, String source, double n, boolean counts) {
        for (Run r : List.of(run, current)) {
            if (counts) r.gains[unit] += n;
            if (source != null) r.sources.merge(UNITS.get(unit) + ":" + source, n, Double::sum);
        }
        if (unit == 2 && counts) unexplained -= n;
    }

    /** Gems that arrive without a sale or a line on the HUD: quests, treasure, trades. They're listed, but aren't the pickaxe's work. */
    private void watchGems() {
        long now = AutoUpgrade.balance(0);
        if (now < 0) return;
        if (gemsShown >= 0 && now > gemsShown) unexplained += now - gemsShown;
        gemsShown = now;
        // Balances are rounded, and a sale's message can come before or after the gems.
        double slack = Math.max(50, now * 0.02);
        if (tick % 200 == 0) {
            if (unexplained > slack) for (Run r : List.of(run, current)) r.sources.merge("gems:Other", unexplained, Double::sum);
            unexplained = Math.max(unexplained > slack ? 0 : unexplained, -slack);
        }
    }

    /** "ꜱᴄʜᴏʟᴀʀ" is Scholar. */
    static String normal(String name) {
        StringBuilder plain = new StringBuilder();
        for (char c : name.strip().toCharArray()) {
            int i = SMALL.indexOf(c);
            char letter = i >= 0 ? (char) ('a' + i) : c;
            boolean first = plain.isEmpty() || plain.charAt(plain.length() - 1) == ' ';
            if (letter < 128 && (Character.isLetter(letter) || letter == ' ' || letter == '\'')) plain.append(first ? Character.toUpperCase(letter) : letter);
        }
        return plain.toString();
    }

    static List<String> texts(BossEvent bar) {
        List<String> r = new ArrayList<>();
        // There's a hair space between a number and its unit.
        for (String s : bar.getName().getString().split(ICONS)) if (!s.isBlank()) r.add(s.replaceAll("[\\s\\u2000-\\u200A\\u00A0]+", " ").strip());
        return r;
    }

    @SuppressWarnings("unchecked")
    static Iterable<? extends BossEvent> bars() {
        try {
            var f = BossHealthOverlay.class.getDeclaredField("events");
            f.setAccessible(true);
            return ((Map<?, ? extends BossEvent>) f.get(mc.gui.hud.getBossOverlay())).values();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Closes the current report. Only kept if the player shares their results. */
    private void finish() {
        if (settings.share && !SERVER.isEmpty() && queue.size() < 50) queue.add(run);
        Run next = new Run();
        next.build = run.build;
        run = next;
    }

    static String json(Run r) {
        JsonObject o = new JsonObject(), enchants = new JsonObject(), sources = new JsonObject();
        o.addProperty("v", 1);
        o.addProperty("id", settings.id);
        o.addProperty("pick", r.build.pick);
        r.build.enchants.forEach(enchants::addProperty);
        o.add("enchants", enchants);
        o.add("boosters", new Gson().toJsonTree(r.build.boosters));
        o.addProperty("mine", "" + r.build.mine);
        o.addProperty("prestige", r.build.prestige);
        o.addProperty("secs", Math.min(900, r.secs));
        o.addProperty("blocks", r.blocks);
        for (int i = 0; i < 3; i++) {
            String unit = UNITS.get(i);
            o.addProperty(unit, r.gains[i]);
            double rest = r.gains[i] - r.sources.entrySet().stream().filter(e -> e.getKey().startsWith(unit) && !e.getKey().equals("gems:Other")).mapToDouble(Map.Entry::getValue).sum();
            if (rest >= 1) sources.addProperty(unit + ":Mining", rest);
        }
        r.sources.forEach(sources::addProperty);
        o.add("src", sources);
        return new Gson().toJson(o);
    }

    private void send(Run r) {
        sending = true;
        request("/v1/report", "POST", json(r)).whenCompleteAsync((answer, error) -> {
            sending = false;
            // Three a minute at most. After a failure, wait for the server to recover.
            nextSend = System.currentTimeMillis() + (error == null ? 20_000 : 120_000);
            if (error == null || error.getCause() instanceof Refused) queue.poll();
            show(answer, error);
        }, mc);
    }

    /** Asks for the latest results, at most every two minutes. */
    static void refresh() {
        long now = System.currentTimeMillis();
        if (SERVER.isEmpty() || now - askedAt < 120_000) return;
        askedAt = now;
        request("/v1/stats", "GET", null).whenCompleteAsync(BuildStats::show, mc);
    }

    private static void show(String answer, Throwable error) {
        try {
            if (error != null) throw error;
            shared = new Gson().fromJson(answer, Shared.class);
            status = "";
        } catch (Throwable e) {
            status = "Can't reach the shared results right now.";
            MbUtils.LOG.warn("Build stats: {}", e.toString());
        }
    }

    /** Turning it off also deletes what was sent. A new id, so nothing links what comes later to it. */
    static void share(boolean on) {
        settings.share = on;
        if (!on) {
            settings.showName = false;
            if (Modules.get("Build stats") instanceof BuildStats s) s.queue.clear();
            JsonObject who = new JsonObject();
            who.addProperty("id", settings.id);
            if (!SERVER.isEmpty()) request("/v1/report", "DELETE", who.toString()).whenCompleteAsync((answer, error) -> {
                if (error != null) {
                    MbUtils.LOG.warn("Build stats: could not delete", error);
                    Modules.say("Sharing is off, but your earlier results couldn't be deleted. Turn it on and off again later.");
                    return;
                }
                settings.id = newId();
                save();
            }, mc);
        }
        save();
    }

    /** The name is only sent here, with proof that it's the player's. */
    static void showName(boolean on) {
        settings.showName = on;
        save();
        String id = settings.id;
        CompletableFuture<String> body;
        if (on) body = mc.getProfileKeyPairManager().prepareKeyPair().thenApplyAsync(keys -> proof(id, keys.orElseThrow()));
        else {
            JsonObject who = new JsonObject();
            who.addProperty("id", id);
            body = CompletableFuture.completedFuture(who.toString());
        }
        body.thenCompose(b -> request("/v1/name", on ? "POST" : "DELETE", b)).whenCompleteAsync((answer, error) -> {
            if (error == null) return;
            MbUtils.LOG.warn("Build stats: could not change the name: {}", error.toString());
            settings.showName = !on;
            save();
            Modules.say(on ? "Your name couldn't be added to the leaderboard. Try again later." : "Your name couldn't be taken off the leaderboard. Try again later.");
        }, mc);
    }

    /** Two things Mojang signed, the profile and the key used for chat, and a signature only this account's game can make. The private key stays here. */
    static String proof(String id, ProfileKeyPair keys) {
        var profile = mc.services().sessionService().fetchProfile(mc.getUser().getProfileId(), true).profile().properties().get("textures").iterator().next();
        var key = keys.publicKey().data();
        var base64 = Base64.getEncoder();
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("profile", profile.value());
        o.addProperty("profileSig", profile.signature());
        o.addProperty("key", base64.encodeToString(key.key().getEncoded()));
        o.addProperty("expires", key.expiresAt().toEpochMilli());
        o.addProperty("keySig", base64.encodeToString(key.keySignature()));
        o.addProperty("sig", base64.encodeToString(Signer.from(keys.privateKey(), "SHA256withRSA").sign(("mbutils" + id).getBytes(StandardCharsets.UTF_8))));
        return new Gson().toJson(o);
    }

    /** What the leaderboard calls the player: part of a hash of the id. */
    static String tag() {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(("tag" + settings.id).getBytes(StandardCharsets.UTF_8))).substring(0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Refused extends IOException {
        Refused(String why) {
            super(why);
        }
    }

    static CompletableFuture<String> request(String path, String method, String body) {
        HttpRequest r = HttpRequest.newBuilder(URI.create(SERVER + path)).timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json").header("User-Agent", "mbutils")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build();
        return Http.CLIENT.sendAsync(r, HttpResponse.BodyHandlers.ofString()).thenApply(a -> {
            if (a.statusCode() == 400 || a.statusCode() == 413) throw new java.util.concurrent.CompletionException(new Refused(a.body()));
            if (a.statusCode() != 200) throw new java.util.concurrent.CompletionException(new IOException("status " + a.statusCode()));
            return a.body();
        });
    }

    /** Only started once something is sent. */
    private static final class Http {
        static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    static String newId() {
        byte[] id = new byte[16];
        new SecureRandom().nextBytes(id);
        return HexFormat.of().formatHex(id);
    }

    private static void save() {
        try {
            Files.writeString(FILE, new Gson().toJson(settings));
        } catch (IOException e) {
            MbUtils.LOG.error("Could not save {}", FILE, e);
        }
    }
}
