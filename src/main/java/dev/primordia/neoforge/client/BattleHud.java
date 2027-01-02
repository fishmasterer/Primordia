package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.FieldFeed;
import dev.primordia.core.field.FieldNews;
import dev.primordia.core.field.FieldTally;
import dev.primordia.core.field.GroupMood;
import dev.primordia.core.field.PennantRows;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.client.moment.ArrivalMoment;
import dev.primordia.neoforge.client.ui.FaceStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.FieldBlowPayload;
import dev.primordia.neoforge.network.FieldFeedPayload;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldNewsPayload;
import dev.primordia.neoforge.network.FieldOrderPayload;
import dev.primordia.neoforge.network.FieldSidesPayload;
import dev.primordia.neoforge.network.FieldTallyPayload;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The screen of a battle (docs/battlefields.md, "The battle screen"): one thin bar of who still stands, a pennant over every group, a line of
 * words when something changes, your own health, and a curve on the side a blow comes from. Nothing is drawn for a single troop, so
 * it costs the same with a hundred a side. The orders are {@link BattleOrdersClient}'s.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class BattleHud {
    private BattleHud() {}

    /** What of Minecraft's own is put away; the hotbar goes in {@link BattleOrdersClient#hotbar}, whose cards take its place, once the horn has sounded. */
    private static final Set<ResourceLocation> AWAY = Set.of(VanillaGuiLayers.BOSS_OVERLAY, VanillaGuiLayers.PLAYER_HEALTH, VanillaGuiLayers.ARMOR_LEVEL,
            VanillaGuiLayers.FOOD_LEVEL, VanillaGuiLayers.VEHICLE_HEALTH, VanillaGuiLayers.EXPERIENCE_BAR, VanillaGuiLayers.EXPERIENCE_LEVEL);
    /** Milliseconds a pennant takes to where its group is said to be, a little over the time between two words of it, and to come or go. */
    private static final double GLIDE = 550, FADE = 350;
    /** Blocks a pennant's foot hangs over its group's backs. */
    private static final double OVER = 1.2;
    /** A pennant with its line, in fine pixels, and a gap. */
    private static final double WIDE = 11, HIGH = 21;
    /** Ticks a curve is still seen after its blow. */
    private static final int AFTER = 4;

    @Nullable private static FieldGroupsPayload told;
    private static long toldAt;
    /** The server tells of a siege's troops once a second; after so long without a word it is over. */
    private static final int SILENT = 3000;
    /** How high a pennant hangs over troops nobody told the height of. */
    private static final double TALL = 2.2;
    @Nullable private static FaceStills.Who ours, theirs;
    /** How high the two bodies stand. */
    private static double oursHigh, theirsHigh;
    private static final FieldNews news = new FieldNews();
    private static final FieldFeed feed = new FieldFeed();
    private static final Map<Integer, Pennant> pennants = new HashMap<>();
    private static final List<Blow> blows = new ArrayList<>();
    private static double share = -1;
    private static long drawnAt;
    /** What the server had to say last, over the news of the groups, and since when. */
    @Nullable private static Component word;
    private static long wordAt;
    private static final int WORD = 3000;
    /** How it ended, and since when. */
    @Nullable private static FieldTally tally;
    private static long tallyAt;
    /** Ticks the orders key is held to go home, how long it has been, and whether it was let go since the end: whoever still holds it was giving an order. */
    private static final int HOME = 20;
    private static int leaving;
    private static boolean mayLeave;
    /** Whether the look across the field has begun. */
    private static boolean looked;

    /** Nanoseconds spent drawing, and in how many frames, while pictures are taken. */
    private static long spent, frames;

    /** Milliseconds a frame of it took since this was last asked. */
    static String cost() {
        String ms = String.format(Locale.ROOT, "%.3f", spent / 1e6 / Math.max(1, frames));
        spent = frames = 0;
        return ms;
    }

    private record Blow(int from, long lands, boolean step) {}

    /** A group's pennant, which glides after it and fades in and out. */
    private static final class Pennant {
        final boolean ours;
        final Troop.Group sort;
        Vec3 from, to;
        long since;
        double left, alpha;
        /** How far others push it up now, so that it slides and doesn't jump. */
        double up;
        GroupMood mood = GroupMood.STEADY;
        boolean here;

        Pennant(boolean ours, Troop.Group sort, Vec3 at) {
            this.ours = ours;
            this.sort = sort;
            from = to = at;
        }

        Vec3 at(long now) {
            return from.lerp(to, Mth.clamp((now - since) / GLIDE, 0, 1));
        }

        void go(Vec3 next, long now) {
            Vec3 at = at(now);
            from = alpha <= 0 || at.distanceToSqr(next) > 256 ? next : at;
            to = next;
            since = now;
        }
    }

    // ---- what the server tells ----------------------------------------------------------------------------------

    static void accept(FieldSidesPayload msg) {
        BattleDefences.accept(msg);
        var a = card(msg.ours());
        var b = card(msg.theirs());
        ours = new FaceStills.Who(a.genome(), a.rig(), a.body());
        theirs = new FaceStills.Who(b.genome(), b.rig(), b.body());
        oursHigh = a.rig().top();
        theirsHigh = b.rig().top();
    }

    private static TroopLooks.Look card(FieldSidesPayload.Side s) {
        return TroopLooks.card(s.body(), Troop.byId(s.troop()).orElse(null), s.colour());
    }

    static void accept(FieldGroupsPayload msg) {
        told = msg;
        long now = Util.getMillis();
        toldAt = now;
        pennants.values().forEach(p -> p.here = false);
        for (int i = 0; i < msg.groups().size(); i++) {
            var r = msg.groups().get(i);
            if (r.count() > 0) mark(-1 - i, true, r.sort(), FieldMapView.place(r), r.y() + (ours == null ? TALL : oursHigh), r.count() / (double) Math.max(1, r.came()), r.mood(), now);
        }
        for (var f : msg.foes())
            if (f.now()) mark(f.id(), false, f.sort(), FieldMapView.place(f), f.y() + theirsHigh, f.count() / (double) Math.max(1, f.came()), f.mood(), now);
        for (var f : msg.friends()) mark(f.id(), true, f.sort(), FieldMapView.place(f), f.y() + (ours == null ? TALL : oursHigh), f.count() / (double) Math.max(1, f.came()), f.mood(), now);
    }

    private static void mark(int id, boolean own, Troop.Group sort, double[] at, double y, double left, GroupMood mood, long now) {
        Vec3 to = new Vec3(at[0], y + OVER, at[1]);
        Pennant p = pennants.computeIfAbsent(id, k -> new Pennant(own, sort, to));
        p.go(to, now);
        p.left = left;
        p.mood = mood;
        p.here = true;
        if (!own || id < 0) news.told(id, own, sort, mood, now); // a friend's are theirs to hear of
    }

    static void accept(FieldBlowPayload msg) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        blows.removeIf(b -> b.from == msg.from());
        blows.add(new Blow(msg.from(), level.getGameTime() + Mth.clamp(msg.in(), 0, 60), msg.step()));
    }

    static void accept(FieldNewsPayload msg) {
        word = Component.literal(switch (msg.what()) {
            case OURS_BREAKS -> Tidepool.tr("battle.news.breaks.ours");
            case THEIRS_BREAKS -> Tidepool.tr("battle.news.breaks.theirs");
            case FELLED -> {
                String who = Tidepool.tr("battle.felled." + msg.sort().name().toLowerCase(Locale.ROOT));
                yield msg.all() > 1 ? Tidepool.tr("battle.felled.again", who, msg.all()) : who;
            }
        });
        wordAt = Util.getMillis();
    }

    static void accept(FieldFeedPayload msg) {
        feed.told(msg.by().orElse(null), msg.fell(), Util.getMillis());
    }

    static void accept(FieldTallyPayload msg) {
        tally = msg.tally();
        tallyAt = Util.getMillis();
        word = null;
        leaving = 0;
        mayLeave = false;
    }

    /** Whether the armies still form up, so that the horn can be sounded. */
    static boolean forming() {
        return (on() || siege()) && told.horn() > 0;
    }

    /** Whether the horn waits for the player's word, and not for a friend's. */
    static boolean sounds() {
        return forming() && told.says();
    }

    /** Whether the battle is over, and the orders key means going home. */
    static boolean decided() {
        return on() && tally != null;
    }

    /** The orders key held, once it is over. It comes before {@link PlayerFormClient}, to which a press would mean something else. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void leave(ClientTickEvent.Pre e) {
        if (!decided()) return;
        while (PlayerFormClient.ORDERS.consumeClick()) { }
        if (!PlayerFormClient.ORDERS.isDown() || Minecraft.getInstance().screen != null) {
            leaving = 0;
            mayLeave = true;
        } else if (mayLeave && ++leaving == HOME) PacketDistributor.sendToServer(FieldOrderPayload.of(FieldCommand.Say.RETREAT, FieldCommand.ALL));
    }

    /** Whether this screen is up: on a battlefield where the player leads an army. */
    static boolean on() {
        var level = Minecraft.getInstance().level;
        return told != null && ours != null && level != null && FieldLevel.is(level.dimension());
    }

    /** Whether the player's troops storm a city now: the orders, the pennants and the horn are as in a battle, and the rest of the screen is the world's own. */
    static boolean siege() {
        var level = Minecraft.getInstance().level;
        return told != null && !told.groups().isEmpty() && level != null && !FieldLevel.is(level.dimension()) && Util.getMillis() - toldAt < SILENT;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        var level = Minecraft.getInstance().level;
        if (level != null && FieldLevel.is(level.dimension())) {
            blows.removeIf(b -> level.getGameTime() > b.lands + AFTER);
            Minecraft mc = Minecraft.getInstance();
            if (!looked && forming() && FieldMapView.known() && mc.screen == null && mc.player != null) {
                looked = true;
                ArrivalMoment.play(FieldMapView.world(1, 1, 2)[0]);
            }
            return;
        }
        if (told == null && ours == null || siege()) return;
        told = null;
        ours = theirs = null;
        share = -1;
        word = null;
        tally = null;
        looked = false;
        news.clear();
        feed.clear();
        pennants.clear();
        blows.clear();
    }

    // ---- drawing --------------------------------------------------------------------------------------------------

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Layers {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.CROSSHAIR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "battle"), BattleHud::draw);
        }
    }

    @SubscribeEvent
    public static void putAway(RenderGuiLayerEvent.Pre e) {
        if (AWAY.contains(e.getName()) && on() || (e.getName().equals(VanillaGuiLayers.CHAT) || e.getName().equals(VanillaGuiLayers.OVERLAY_MESSAGE) || e.getName().equals(VanillaGuiLayers.HOTBAR)) && Minecraft.getInstance().screen instanceof BattleWheelScreen) e.setCanceled(true);
    }

    private static void draw(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (!on() && !siege() || mc.options.hideGui || mc.player == null) return;
        long now = Util.getMillis(), began = System.nanoTime();
        double passed = Math.min(250, now - drawnAt);
        drawnAt = now;
        if (!on()) {
            try (Fine f = Fine.open(g)) {
                BattleOrdersClient.shade(f);
                if (!(mc.screen instanceof BattleWheelScreen)) pennants(f, now, passed);
                if (told.horn() > 0 && mc.screen == null) {
                    f.say(Component.literal(Tidepool.tr("battle.news.horn", told.horn())), f.w / 2, f.h / 2 - 48, Fine.NEWS, 0.5);
                    keys(f, f.w / 2, f.h / 2 - 38, Tidepool.tr("battle.horn.how"), false, Tidepool.tr("battle.key.b"));
                }
            }
            return;
        }
        try (Fine f = Fine.open(g)) {
            BattleOrdersClient.shade(f);
            if (!(mc.screen instanceof BattleWheelScreen)) pennants(f, now, passed); // they would lie behind it
            blows(f, mc, dt.getGameTimeDeltaPartialTick(false));
            tally(f, now);
            top(f, now, passed);
            if (!BattleOrdersClient.showsOrders() && mc.screen == null) feed(f, now);
            if (!BattleOrdersClient.overHealth(f)) you(f, mc);
            if (forming()) BattleDefences.draw(f, mc);
        }
        if (BattleOrdersClient.pictures) {
            spent += System.nanoTime() - began;
            frames++;
        }
    }

    private static boolean small(Fine f) {
        return f.w < 400;
    }

    private static void top(Fine f, long now, double passed) {
        int wide = small(f) ? 88 : 128;
        double c = f.w / 2, y = 11, is = told.ours() + told.theirs() == 0 ? 0.5 : told.ours() / (double) (told.ours() + told.theirs());
        share = share < 0 ? is : share + (is - share) * (1 - Math.exp(-passed / 180));
        f.bar(9, c - wide / 2.0 - 0.5, y, wide, Fine.US, share, Fine.THEM);
        f.sprite("pin", c - wide / 2.0 + wide * share - 2.75, y - 1.5, 11, 19);
        double left = c - wide / 2.0 - Fine.MEDAL - 1, right = c + wide / 2.0 - 1;
        f.medal(ours, left, y - 6.5, false);
        f.medal(theirs, right, y - 6.5, true);
        f.say(Tidepool.title(String.valueOf(told.ours())), left - 3, y - 1, Fine.US_TEXT, 1);
        f.say(Tidepool.title(String.valueOf(told.theirs())), right + Fine.MEDAL + 5, y - 1, Fine.THEM_TEXT, 0);
        if (told.waits() > 0) f.say(Component.literal(Tidepool.tr("battle.waits", told.waits())), left - 9 - Tidepool.font().width(Tidepool.title(String.valueOf(told.ours()))), y - 1, QUIET, 1);
        if (told.horn() > 0) {
            f.say(Component.literal(Tidepool.tr("battle.news.horn", told.horn())), c, y + 11, Fine.NEWS, 0.5);
            if (Minecraft.getInstance().screen instanceof BattleWheelScreen) return; // it has that place, and the horn with it
            if (told.says()) keys(f, c, y + 21, Tidepool.tr("battle.horn.how"), false, Tidepool.tr("battle.key.b"));
            else f.say(Component.literal(Tidepool.tr("battle.horn.friend")), c, y + 22, QUIET, 0.5);
            return;
        }
        if (tally != null) {
            f.say(Component.literal(Tidepool.tr("battle.end." + tally.end().name().toLowerCase(Locale.ROOT))), c, y + 11, Fine.NEWS, 0.5);
            keys(f, c, y + 21, Tidepool.tr("battle.end.leave"), leaving > 0);
            if (leaving > 0) f.bar(3, c - 24, y + 34, 48, Fine.GOLD, leaving / (double) HOME);
            return;
        }
        long said = now - wordAt;
        if (word != null && said < WORD) {
            f.alpha(Math.min(said / 150.0, (WORD - said) / 400.0));
            f.say(word, c, y + 11, Fine.NEWS, 0.5);
            f.alpha(1);
            return;
        }
        news.now(now).ifPresent(line -> {
            long age = news.age(now);
            f.alpha(Math.min(age / 150.0, (FieldNews.STAYS - age) / 400.0));
            f.say(Component.literal(words(line)), c, y + 11, Fine.NEWS, 0.5);
            f.alpha(1);
        });
    }

    /** Who fell lately, at the right edge under the bar's height: the map has that corner while orders are given. */
    private static void feed(Fine f, long now) {
        List<FieldFeed.Line> lines = feed.now(now);
        double right = f.w - 6, y = small(f) ? 46 : 60;
        for (FieldFeed.Line l : lines.subList(small(f) ? Math.max(0, lines.size() - 3) : 0, lines.size())) {
            String by = l.by == null ? "" : who(l.by, 0), does = Tidepool.tr(l.by != null ? "battle.feed.felled" : l.fell.named() ? "battle.feed.down" : l.count() > 1 ? "battle.feed.fell.many" : "battle.feed.fell.one"),
                    fell = who(l.fell, l.count());
            // "Rook felled 3 Runners", or with nobody known to have done it "3 Runners fell".
            String[] says = l.by != null ? new String[]{by, does, fell} : new String[]{fell, does};
            int[] inks = l.by != null ? new int[]{ink(l.by), QUIET, ink(l.fell)} : new int[]{ink(l.fell), l.fell.named() ? DEAD : QUIET};
            int wide = -4;
            for (String s : says) wide += Tidepool.font().width(s) + 4;
            f.alpha(Math.min(1, (FieldFeed.STAYS - l.age(now)) / 800.0));
            f.fade(right - wide - 30, y - 2, wide + 36, 12, 0x90100E10, false);
            double x = right - wide;
            for (int i = 0; i < says.length; i++) {
                f.say(Component.literal(says[i]), x, y, inks[i], 0);
                x += Tidepool.font().width(says[i]) + 4;
            }
            y += 13;
        }
        f.alpha(1);
    }

    private static int ink(FieldFeed.Who w) {
        return w.ours() ? w.named() ? Fine.NEWS : Fine.US_TEXT : Fine.THEM_TEXT;
    }

    /** A name, "Your Line", or so many of a sort ({@code count} over 0): "a Runner", "3 Runners". */
    private static String who(FieldFeed.Who w, int count) {
        String sort = w.sort().name().toLowerCase(Locale.ROOT);
        return w.named() ? Tidepool.fit(Tidepool.font(), w.name(), 80) : count == 0 ? Tidepool.tr("battle.whose." + (w.ours() ? "ours." : "theirs.") + sort)
                : count == 1 ? Tidepool.tr("battle.feed.one." + sort) : Tidepool.tr("battle.feed.many." + sort, count);
    }

    /** The orders key, any that is pressed with it held, and what that does, side by side round a middle. */
    private static void keys(Fine f, double middle, double y, String says, boolean on, String... with) {
        List<String> all = new ArrayList<>(List.of(PlayerFormClient.ORDERS.getTranslatedKeyMessage().getString()));
        all.addAll(List.of(with));
        double x = Math.round(middle - (all.stream().mapToInt(k -> Fine.keyWide(k) + 3).sum() + 1 + Tidepool.font().width(says)) / 2.0);
        for (String k : all) x += f.key(k, x, y, on) + 3;
        f.say(Component.literal(says), x + 1, y + 1, QUIET, 0);
    }

    /** How high a row of the tally is, and how wide a column. */
    private static final double ROW = 16, COLUMN = 30;

    /** What became of each sort of troop, at the left, where it leaves the field to look at. */
    private static void tally(Fine f, long now) {
        if (tally == null) return;
        double seen = Math.min(1, (now - tallyAt) / 600.0), x = 8, y = 50;
        boolean ran = tally.rows().stream().anyMatch(r -> r.ran() > 0);
        List<String> heads = ran ? List.of("stand", "hurt", "dead", "ran") : List.of("stand", "hurt", "dead");
        double first = x + 13 + 4 + tally.rows().stream().mapToInt(r -> Tidepool.font().width(sort(r.sort()))).max().orElse(0) + COLUMN / 2;
        f.alpha(seen);
        f.shade(0, 0, 230, f.h, 0x780E0806, false);
        for (int i = 0; i < heads.size(); i++) f.say(Component.literal(Tidepool.tr("battle.tally." + heads.get(i))), first + i * COLUMN, y, QUIET, 0.5);
        y += 13;
        for (FieldTally.Row r : tally.rows()) {
            f.sprite(pennant(true, r.sort(), GroupMood.STEADY), x, y - 4, 19, 31);
            f.say(Component.literal(sort(r.sort())), x + 13, y, PLAIN, 0);
            number(f, r.stand(), first, y, Fine.US_TEXT);
            number(f, r.hurt(), first + COLUMN, y, Fine.NEWS);
            number(f, r.dead(), first + 2 * COLUMN, y, DEAD);
            number(f, r.ran(), first + 3 * COLUMN, y, PLAIN);
            if (r.ready() > 0) f.say(Component.literal(Tidepool.tr("battle.tally.ready", r.ready())), first + (heads.size() - 0.5) * COLUMN + 3, y, Fine.NEWS, 0);
            y += ROW;
        }
        if (tally.felled() > 0) f.say(Component.literal(Tidepool.tr("battle.tally.felled", tally.felled())), x + 1, y, Fine.NEWS, 0);
        f.alpha(1);
    }

    private static final int PLAIN = 0xFFF2ECDD, QUIET = 0xFFC9C2B2, DEAD = 0xFFFF9C86;

    /** None is left out, so that the dead stand out. */
    private static void number(Fine f, int n, double x, double y, int colour) {
        if (n > 0) f.say(Component.literal(String.valueOf(n)), x, y, colour, 0.5);
    }

    private static String sort(Troop.Group sort) {
        return Tidepool.tr("battle.group." + sort.name().toLowerCase(Locale.ROOT));
    }

    /** "Their Throwers waver". */
    private static String words(FieldNews.Line line) {
        String sort = line.sort().name().toLowerCase(Locale.ROOT);
        String many = line.sort() == Troop.Group.LINE || line.sort() == Troop.Group.SHOCK ? "one" : "many";
        return Tidepool.tr("battle.news." + (line.better() ? "holds" : line.mood().name().toLowerCase(Locale.ROOT)) + "." + many,
                Tidepool.tr("battle.whose." + (line.ours() ? "ours." : "theirs.") + sort));
    }

    private static void pennants(Fine f, long now, double passed) {
        pennants.values().removeIf(p -> !p.here && p.alpha <= 0);
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        List<Pennant> seen = new ArrayList<>();
        List<PennantRows.Mark> marks = new ArrayList<>();
        double bar = (small(f) ? 88 : 128) / 2.0 + 45;
        for (Pennant p : pennants.values()) {
            p.alpha = Mth.clamp(p.alpha + (p.here ? passed : -passed) / FADE, 0, 1);
            Vec3 off = p.at(now).subtract(camera);
            double[] at = HelmClient.project(f.g, off);
            if (at == null) continue;
            double x = at[0] / f.unit, y = at[1] / f.unit, least = Math.abs(x - f.w / 2) < bar ? 54 : 23;
            if (x < 7 || x > f.w - 7 || y > f.h - 4 || y < least - 40) continue;
            seen.add(p);
            marks.add(new PennantRows.Mark(x, Math.max(y, least), off.length()));
        }
        double[] feet = PennantRows.lay(marks, WIDE, HIGH);
        // The furthest first, so that the nearest lies on top while they slide past each other.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < feet.length; i++) order.add(i);
        order.sort((a, b) -> Double.compare(marks.get(b).far(), marks.get(a).far()));
        for (int i : order) {
            Pennant p = seen.get(i);
            p.up += (marks.get(i).y() - feet[i] - p.up) * (1 - Math.exp(-passed / 120));
            pennant(f, p, marks.get(i).x(), marks.get(i).y() - p.up);
        }
        f.alpha(1);
    }

    private static void pennant(Fine f, Pennant p, double x, double y) {
        f.alpha(p.alpha);
        f.sprite(pennant(p.ours, p.sort, p.mood), x - 4.75, y - 18, 19, 31);
        f.bar(3, x - 5, y - 3, 9, p.ours ? Fine.US : Fine.THEM, p.left);
    }

    /** The face of the player's own side, or null before it is told. */
    @Nullable
    static FaceStills.Who face() {
        return ours;
    }

    /** The sprite of a group's pennant, 19 by 31 dots. */
    static String pennant(boolean ours, Troop.Group sort, GroupMood mood) {
        return "pennant_" + (ours ? Fine.US : Fine.THEM) + "_" + sort.name().toLowerCase(Locale.ROOT) + (mood == GroupMood.RUNNING ? "_running" : mood == GroupMood.WAVERING ? "_waver" : "");
    }

    /** Whether somebody on the field wears the player's side's colour. */
    static boolean ours(dev.primordia.neoforge.entity.CreatureEntity c) {
        var look = TroopLooks.of(c);
        return ours != null && look != null && look.body().side() == ours.body().side();
    }

    /** White on the side to guard, red and broken on the side to step away from. */
    private static void blows(Fine f, Minecraft mc, float partial) {
        for (Blow b : blows) {
            Entity by = mc.level.getEntity(b.from);
            if (by == null || !by.isAlive()) continue;
            Vec3 way = by.getPosition(partial).subtract(mc.player.getPosition(partial));
            float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
            int turn = Math.floorMod(Math.round(Mth.wrapDegrees(yaw - mc.player.getViewYRot(partial)) / 45) + 2, 8); // 0 is the left, 2 straight ahead
            f.alpha(1 - (mc.level.getGameTime() + partial - b.lands) / AFTER);
            f.sprite((b.step ? "step_" : "guard_") + turn, f.w / 2 - 20.5, f.h / 2 - 20.5, 80, 82);
        }
        f.alpha(1);
    }

    private static void you(Fine f, Minecraft mc) {
        double y = f.h - 24;
        f.bar(9, 22, y + 6, 54, Fine.YOU, HudAnim.of("battle:you", mc.player.getHealth() / Math.max(1, mc.player.getMaxHealth())).shown());
        f.medal(ClientForms.self().map(s -> FaceStills.Who.of(s.genome)).orElse(ours), 6, y, false); // one with no body yet leads as one of their troops
    }
}
