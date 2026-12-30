package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules.Judgement;
import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.core.tribe.SongMatchRules.Score;
import dev.primordia.core.tribe.SongMatchRules.Tune;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.SongPayloads;
import dev.primordia.neoforge.rhythm.Songs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The song match on the client ({@link SongMatchRules}): the scores at the top, for the two and whoever watches, and the timing
 * test. The notes are {@link RhythmClient}'s, the screens {@link SongScreens}'.
 *
 * <p>The timing test is a song of its own on the same keys, because what it measures is all of the way from a note to a tap: on
 * a phone the picture and the sound come late and the tap goes back late. A computer and a phone each keep their own.
 */
public final class SongClient {
    private SongClient() {}

    static final int YOU = 0xFF5CCFC4, THEM = 0xFFC98BEA, YOU_BAR = 0xFF2F9C95, THEM_BAR = 0xFF8A38BA;

    // ---- the server's word --------------------------------------------------------------------------------------

    /** The match being agreed on, or null. */
    @Nullable static SongPayloads.Table table;
    @Nullable private static SongPayloads.Scores scores;
    private static long scoresAt;
    /** The player's own score as it is while they play, before the server has counted the call. */
    private static Score mine = Score.NONE;

    public static void ask(SongPayloads.Ask msg) { Minecraft.getInstance().setScreen(new SongScreens.Choose(msg)); }

    public static void table(SongPayloads.Table msg) {
        table = msg;
        if (testing()) return; // it opens again after the test
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SongScreens.Agree s) s.told();
        else mc.setScreen(new SongScreens.Agree());
    }

    public static void shut() {
        table = null;
        testAt = 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SongScreens.Agree) mc.setScreen(null);
    }

    public static void scores(SongPayloads.Scores msg) {
        scores = msg.call() == 0 ? null : msg;
        scoresAt = System.nanoTime();
        mine = msg.as();
    }

    public static void over(SongPayloads.Over msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.isAlive()) mc.setScreen(new SongScreens.Results(msg));
    }

    static void reset() {
        table = null;
        scores = null;
        testAt = 0;
    }

    // ---- the score ----------------------------------------------------------------------------------------------

    static void judged(Judgement j) { mine = mine.with(j); }

    static void stray() { mine = mine.stray(); }

    static String tr(String key, Object... args) { return Tidepool.tr("song." + key, args); }

    static String tune(int n) { return tr("tune." + Tune.of(n).name().toLowerCase(Locale.ROOT)); }

    /** Both names and scores with one bar between them, gold where they meet. */
    static void drawScores(GuiGraphics g, Font font, int top) {
        if (scores == null) return;
        int cx = g.guiWidth() / 2, bw = Math.min(150, g.guiWidth() / 3), x0 = cx - bw / 2, x1 = cx + bw / 2;
        Score a = scores.you() ? mine : scores.as(), b = scores.bs();
        int room = x0 - 14;
        Tidepool.right(g, font, scores.you() ? tr("you") : Tidepool.fit(font, scores.a(), room), x0 - 8, top, YOU, true);
        g.drawString(font, Tidepool.fit(font, scores.b(), room), x1 + 8, top, THEM, true);
        var as = Tidepool.title(Tidepool.number(a.points()));
        g.drawString(font, as, x0 - 8 - font.width(as), top + 11, 0xFFF7EDD6, true);
        g.drawString(font, Tidepool.title(Tidepool.number(b.points())), x1 + 8, top + 11, 0xFFF7EDD6, true);
        // Drawn from the last call both have finished, so that the one whose call is counted first isn't shown ahead.
        double sum = scores.as().points() + scores.bs().points(), share = sum == 0 ? 0.5 : Math.clamp(scores.as().points() / sum, 0.06, 0.94);
        int mid = x0 + (int) Math.round(bw * share);
        g.fill(x0 - 1, top + 2, x1 + 1, top + 9, 0xFF0B1316);
        g.fill(x0, top + 3, mid, top + 8, YOU_BAR);
        g.fill(mid, top + 3, x1, top + 8, THEM_BAR);
        g.fill(mid, top + 1, mid + 1, top + 10, 0xFFFFF0A0);
        Tidepool.centred(g, font, tr("call", scores.call(), scores.calls(), tune(scores.tune())), cx, top + 13, 0xFFCDBF9F, true);
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        /** Whoever watches a match sees the scores too. The two have them with their song. */
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "song_scores"), (g, delta) -> {
                Minecraft mc = Minecraft.getInstance();
                if (scores == null || mc.options.hideGui || RhythmClient.active()) return;
                if (System.nanoTime() - scoresAt > 25_000_000_000L) { scores = null; return; } // walked away from it
                int top = Math.max(4, Hud.bossBottom() + 2);
                drawScores(g, mc.font, top);
                Hud.takeTop(top + 24);
            });
        }
    }

    // ---- the timing ---------------------------------------------------------------------------------------------

    private static net.neoforged.neoforge.common.ModConfigSpec.IntValue kept() {
        return PhoneBridge.connected() ? PrimordiaClientConfig.SONG_DELAY_PHONE : PrimordiaClientConfig.SONG_DELAY;
    }

    /** Whether the way this player plays now has been tested. */
    static boolean timed() { return PrimordiaConfig.get(kept()) != PrimordiaClientConfig.SONG_DELAY_UNSET; }

    /** How many milliseconds late their taps are; 0 if never tested. */
    static int delay() { return timed() ? PrimordiaConfig.get(kept()) : 0; }

    /** When the test's first beat is, by {@link System#nanoTime}; 0 while there is no test. */
    private static long testAt;
    private static int sounded;
    private static final List<Integer> taps = new ArrayList<>();
    @Nullable private static SongMatchRules.Delay found;

    static boolean testing() { return testAt != 0; }

    static void test() {
        Minecraft.getInstance().setScreen(null);
        testAt = System.nanoTime() + 1_500_000_000L;
        sounded = 0;
        taps.clear();
        found = null;
    }

    private static int ms() { return (int) ((System.nanoTime() - testAt) / 1_000_000); }

    static void tap(int lane) {
        if (lane != Instrument.DRUM.ordinal() || found != null) return;
        taps.add(ms());
    }

    private static final int TEST_MS = SongMatchRules.TEST_BEATS * SongMatchRules.TEST_BEAT_MS, SHOWN_MS = 2500;

    static void frame() {
        if (!testing()) return;
        int now = ms();
        if (sounded < SongMatchRules.TEST_BEATS && now >= sounded * SongMatchRules.TEST_BEAT_MS) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Songs.soundOf(Instrument.DRUM), sounded % 4 == 0 ? 0.7f : 0.85f, 0.9f));
            sounded++;
        }
        if (found == null && now >= TEST_MS) {
            found = SongMatchRules.delay(taps);
            if (found.good()) {
                kept().set(found.ms());
                kept().save();
            }
        }
        if (now < TEST_MS + SHOWN_MS) return;
        testAt = 0;
        if (table != null) Minecraft.getInstance().setScreen(new SongScreens.Agree());
    }

    static void drawTest(GuiGraphics g, Font font) {
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, now = ms();
        g.fillGradient(0, 0, w, 44, 0xB0120B08, 0x00120B08);
        g.fillGradient(0, h - 96, w, h, 0x00120B08, 0xD8120B08);
        g.drawString(font, Tidepool.title(tr("timing")), 8, 7, 0xFFF7EDD6, true);
        g.drawString(font, tr("timing.how"), 8, 20, 0xFFCDBF9F, true);
        // The beats come to the ring from the right, as a song's notes do.
        int half = Math.min(110, cx - 6), y = h - 74, ring = cx - half + 14;
        g.fill(cx - half, y, cx + half, y + 26, 0xA0160F0B);
        g.fill(ring - 7, y + 6, ring + 8, y + 21, 0xFF0B1316);
        g.fill(ring - 6, y + 7, ring + 7, y + 20, 0xFFE8C460);
        g.fill(ring - 4, y + 9, ring + 5, y + 18, 0xFF221610);
        g.enableScissor(ring - 7, y, cx + half - 2, y + 26);
        for (int i = 0; i < SongMatchRules.TEST_BEATS; i++) {
            int x = ring + (i * SongMatchRules.TEST_BEAT_MS - now) / 20;
            if (x > ring - 12 && x < cx + half + 6) RhythmClient.shape(g, x, y + 13, 0, i < SongMatchRules.TEST_FREE ? 0xFFB084BE : 0xFFDE743E, i < SongMatchRules.TEST_FREE);
        }
        g.disableScissor();
        String say = found == null ? tr("timing.beat", Math.clamp(now / SongMatchRules.TEST_BEAT_MS + 1, 1, SongMatchRules.TEST_BEATS), SongMatchRules.TEST_BEATS)
                : !found.good() ? tr("timing.again") : found.ms() > 20 ? tr("timing.late", String.format(Locale.ROOT, "%.2f", found.ms() / 1000.0)) : tr("timing.fine");
        Tidepool.centred(g, font, Tidepool.fit(font, say, w - 12), cx, h - 36, found == null ? 0xFFF7EDD6 : found.good() ? 0xFF8FD6A0 : 0xFFF0A08A, true);
    }
}
