package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Judgement;
import dev.primordia.core.tribe.RhythmRules.Pattern;
import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.goods.Goods;
import dev.primordia.neoforge.network.RhythmCallPayload;
import dev.primordia.neoforge.network.RhythmResultPayload;
import dev.primordia.neoforge.network.SongPayloads;
import dev.primordia.neoforge.rhythm.Songs;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * The rhythm game on the client ({@link RhythmRules}): a small HUD above the hearts and the other bars, however many
 * rows there are, not a screen, so the world, the rival chief and the player's hearts stay in view (design approved
 * 25 Dec 2026, rhythm-music-ui/v3). Where there is no room for both, the bars are hidden until the song ends. Each
 * call counts in, plays the chief's bar, then judges the player's bar on the Z, X and C keys (the ability keys, which
 * are quiet while a song plays), and sends the result to the server. Notes scroll right to left into a drum-skin ring
 * per instrument; a ribbon above marks whose bar is coming.
 */
public final class RhythmClient {
    private RhythmClient() {}

    // ---- state ------------------------------------------------------------------------------------------------------

    private static RhythmCallPayload call;
    private static Pattern pattern;
    /** The judgement of each instrument's note on each step of the player's bar; null while unjudged. */
    private static Judgement[][] marks = new Judgement[3][0];
    private static int hits, strays, streak;
    private static long handled = Long.MIN_VALUE;
    private static boolean sent;
    /** The last judgement shown, when, and on which lane (for the ring's flash). */
    private static Judgement pop;
    private static double popAt = -100;
    private static int popLane = -1;
    private static final double[] pressedAt = {-100, -100, -100};
    /** The bars leave the song no room, so they are hidden until it ends. */
    private static boolean barsAway;

    /** What happened in the player's bar of a match, in order. */
    private static final java.util.List<SongMatchRules.Beat> beats = new java.util.ArrayList<>();
    /** A match keeps its own clock: when its call began by {@link System#nanoTime}, as the game's is set right by the server now and then. */
    private static long began;

    /** Whether a song (or the match's timing test) is under way: the keys play it and the HUD shows. */
    public static boolean active() {
        return (call != null || SongClient.testing()) && Minecraft.getInstance().level != null;
    }

    private static boolean match() { return call != null && call.mode() == RhythmCallPayload.MATCH; }

    /** The time in the song, in ticks: a match's own clock, or {@code game}. */
    private static double clock(double game) {
        return match() ? call.start() + (System.nanoTime() - began) / 50e6 : game;
    }

    /** How many ticks late the player's taps are, which is taken off before they are judged. Only a match knows. */
    private static double late() { return match() ? SongClient.delay() / 50.0 : 0; }

    static void call(RhythmCallPayload msg) {
        call = msg;
        pattern = msg.pattern();
        marks = new Judgement[3][pattern.steps()];
        hits = strays = 0;
        sent = false;
        handled = msg.start() - 1;
        beats.clear();
        if (match()) began = System.nanoTime() + (msg.start() - Minecraft.getInstance().level.getGameTime()) * 50_000_000L;
    }

    static void end(int outcome) {
        call = null;
        pop = null;
        barsAway = false;
    }

    private static int chief() { return RhythmRules.chiefStart(call.stepTicks()); }

    private static int answer() { return RhythmRules.answerStart(pattern, call.stepTicks()); }

    private static int length() { return RhythmRules.callLength(pattern, call.stepTicks()); }

    private static boolean carried(Instrument i) {
        return call.band() > 0 && (call.carried() & (1 << i.ordinal())) != 0;
    }

    // ---- sound ------------------------------------------------------------------------------------------------------

    private static void play(SoundEvent s, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    private static void note(int step, Instrument i, float volume) {
        play(Songs.soundOf(i), pattern.pitch(step, i), pattern.volume(step, i) * volume);
    }

    // ---- the clock --------------------------------------------------------------------------------------------------

    /** Every tick of the song: the count-in, the chief's notes, the band's notes, misses, and the result. */
    private static void tick(Minecraft mc, long now) {
        // Catch up any ticks skipped (a slow frame), but only sound the latest few.
        for (long t = Math.max(handled + 1, now - 3); t <= now; t++) step(t);
        handled = Math.max(handled, now);
    }

    private static void step(long t) {
        int rel = (int) (t - call.start()), st = call.stepTicks();
        if (rel < 0) return;
        int chief = chief(), answer = answer(), end = length();
        if (rel < chief && rel % (st * 2) == 0) play(SoundEvents.NOTE_BLOCK_HAT.value(), 1.0f, rel == 0 ? 0.5f : 0.3f);
        if (rel >= chief && rel < answer && (rel - chief) % st == 0) for (Instrument i : pattern.at((rel - chief) / st)) note((rel - chief) / st, i, 1.0f);
        if (rel >= answer && rel < end && (rel - answer) % st == 0) {
            int k = (rel - answer) / st;
            // Kin with an instrument's stand play its notes along with the player (counted below if the player misses).
            for (Instrument i : pattern.at(k)) if (marks[i.ordinal()][k] == null && carried(i)) note(k, i, 0.5f);
        }
        for (int k = 0; k < pattern.steps() && rel > answer + k * st + RhythmRules.good(st) + late(); k++)
            for (Instrument i : pattern.at(k)) {
                if (marks[i.ordinal()][k] != null) continue;
                if (carried(i)) { // the band had it: a hit, though no streak
                    marks[i.ordinal()][k] = Judgement.GOOD;
                    hits++;
                    continue;
                }
                marks[i.ordinal()][k] = Judgement.MISS;
                streak = 0;
                if (match()) {
                    beats.add(SongMatchRules.Beat.missed(SongMatchRules.noteAt(pattern, k, i)));
                    SongClient.judged(Judgement.MISS);
                }
                show(Judgement.MISS, i.ordinal(), t);
            }
        if (rel > end + late() && !sent) {
            sent = true;
            if (match()) {
                PacketDistributor.sendToServer(new SongPayloads.Played(call.start(), java.util.List.copyOf(beats)));
                return;
            }
            PacketDistributor.sendToServer(new RhythmResultPayload(call.start(), hits, strays));
        }
    }

    /** A key for instrument {@code lane} went down, at {@code now} (game ticks, with the frame's fraction). */
    static void press(int lane, double now) {
        Instrument inst = Instrument.values()[lane];
        if (call == null) {
            SongClient.tap(lane);
            return;
        }
        now = clock(now);
        pressedAt[lane] = now;
        double rel = now - call.start() - late();
        int answer = answer(), st = call.stepTicks();
        if (rel < answer - RhythmRules.good(st) || rel > length() + RhythmRules.good(st) || sent) {
            play(Songs.soundOf(inst), 1.0f, 0.5f); // playing along with the chief, or between calls: just music
            return;
        }
        int best = -1;
        double bestOff = Double.MAX_VALUE;
        for (int k = 0; k < pattern.steps(); k++) {
            if (!pattern.has(k, inst) || marks[lane][k] != null) continue;
            double off = rel - (answer + k * st);
            if (Math.abs(off) < Math.abs(bestOff)) { best = k; bestOff = off; }
        }
        Judgement j = best < 0 ? Judgement.MISS : RhythmRules.judge(bestOff, st);
        if (j == Judgement.MISS) {
            strays++;
            streak = 0;
            if (match()) {
                beats.add(SongMatchRules.Beat.STRAY);
                SongClient.stray();
            }
            play(Songs.soundOf(inst), 1.0f, 0.4f);
            show(Judgement.MISS, lane, now);
            return;
        }
        marks[lane][best] = j;
        hits++;
        streak++;
        if (match()) {
            beats.add(new SongMatchRules.Beat(SongMatchRules.noteAt(pattern, best, inst), (int) Math.round(bestOff * 50)));
            SongClient.judged(j);
        }
        note(best, inst, 1.0f);
        show(j, lane, now);
    }

    private static void show(Judgement j, int lane, double at) {
        pop = j;
        popAt = at;
        popLane = lane;
    }

    // ---- events -----------------------------------------------------------------------------------------------------

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            if (call == null) return;
            if (mc.level == null || mc.player == null) { call = null; return; }
            if (!match()) RhythmClient.tick(mc, mc.level.getGameTime());
        }

        /** A match is played by the frame, so that its notes sound when they should and not at the next tick. */
        @SubscribeEvent
        public static void frame(net.neoforged.neoforge.client.event.RenderFrameEvent.Pre e) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            if (match()) RhythmClient.tick(mc, (long) Math.floor(clock(0)));
            SongClient.frame();
        }

        @SubscribeEvent
        public static void key(InputEvent.Key e) {
            Minecraft mc = Minecraft.getInstance();
            if (!active() || mc.screen != null || e.getAction() != GLFW.GLFW_PRESS) return;
            for (int i = 0; i < 3; i++)
                if (PlayerFormClient.ABILITY[i].matches(e.getKey(), e.getScanCode()))
                    press(i, mc.level.getGameTime() + mc.getTimer().getGameTimeDeltaPartialTick(false));
        }

        @SubscribeEvent
        public static void mouse(InputEvent.MouseButton.Pre e) {
            Minecraft mc = Minecraft.getInstance();
            if (!active() || mc.screen != null || e.getAction() != GLFW.GLFW_PRESS) return;
            for (int i = 0; i < 3; i++)
                if (PlayerFormClient.ABILITY[i].matchesMouse(e.getButton()))
                    press(i, mc.level.getGameTime() + mc.getTimer().getGameTimeDeltaPartialTick(false));
        }

        private static final java.util.Set<ResourceLocation> BARS = java.util.Set.of(VanillaGuiLayers.PLAYER_HEALTH, VanillaGuiLayers.ARMOR_LEVEL, VanillaGuiLayers.FOOD_LEVEL,
                VanillaGuiLayers.VEHICLE_HEALTH, VanillaGuiLayers.AIR_LEVEL, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "stamina"),
                ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "exposure"), BodyHud.LAYER);

        /** The action bar and item names would sit under the song: they wait until it ends. So do the bars where there is no room. */
        @SubscribeEvent
        public static void hideUnder(RenderGuiLayerEvent.Pre e) {
            if (active() && (barsAway && BARS.contains(e.getName()) || e.getName().equals(VanillaGuiLayers.OVERLAY_MESSAGE) || e.getName().equals(VanillaGuiLayers.SELECTED_ITEM_NAME)))
                e.setCanceled(true);
        }

        @SubscribeEvent
        public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut e) {
            call = null;
            barsAway = false;
            SongClient.reset();
        }
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            // After every bar, so that it knows how high they reach, and over them.
            e.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "rhythm"), RhythmClient::draw);
        }
    }

    // ---- drawing (glass and plain words, so that the camp stays in view) -----------------

    private static final int OUT = 0xFF0B1316, LANE = 0xFF221610, HIDE = 0xFFF2E2C0, HIDE_D = 0xFFD2BE96, RED = 0xFFB0402C, RED_D = 0xFF78281C,
            GOLD = 0xFFE8C460, GOLD_L = 0xFFFFF0A0, PLUM_L = 0xFFB084BE, MISS = 0xFFC0503C,
            BAND = 0xFF8CC878;
    private static final int[] COLOUR = {0xFFDE743E, 0xFF6EC478, 0xFFECDEBA}, COLOUR_L = {0xFFFAB478, 0xFFBEF0B4, 0xFFFFFFF0};
    private static final int W = 230, LANE_H = 14, FACT_GAP = 12;
    /** The lanes are dark glass, so that the players show through; the beat lines are faint on it. */
    private static final int GLASS = 0x90140D09, BEAT = 0x30FFF0D2, BEAT_L = 0x70FFF0D2;

    /** Pixels a note travels per tick: at the ritual's speed a two-second bar is 80 px. Quicker songs scroll faster, so steps stay 11 px apart. */
    private static double px() {
        return Math.max(2.0, 11.0 / call.stepTicks());
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int fill, int light, int dark) {
        g.fill(x, y, x + w, y + h, OUT);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, light);
        g.fill(x + 1, y + 1, x + 2, y + h - 1, light);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, dark);
        g.fill(x + w - 2, y + 1, x + w - 1, y + h - 1, dark);
    }

    /** A note: the drum a disc, the flute a diamond, the horn a square; hollow for the chief's bar. */
    static void shape(GuiGraphics g, int cx, int cy, int lane, int colour, boolean hollow) {
        int r = 4;
        for (int dy = -r; dy <= r; dy++) {
            int half = switch (lane) {
                case 0 -> (int) Math.round(Math.sqrt(r * r + 0.5 - dy * dy));
                case 1 -> r - Math.abs(dy);
                default -> r - 1;
            };
            if (lane == 2 && Math.abs(dy) == r) continue;
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, OUT);
            if (half >= 1 && Math.abs(dy) < r - (lane == 2 ? 1 : 0))
                g.fill(cx - half + 1, cy + dy, cx + half, cy + dy + 1, hollow && Math.abs(dy) < r - 2 && half > 2 ? LANE : colour);
        }
    }

    private static void keycap(GuiGraphics g, Font font, int x, int y, String key, boolean lit) {
        g.fill(x, y, x + 11, y + 12, OUT);
        g.fill(x + 1, y + 1, x + 10, y + 11, lit ? 0xFF9A8F80 : 0xFF5A5A60);
        g.fill(x + 1, y + 1, x + 10, y + 9, lit ? 0xFFF2E2C0 : 0xFF96969E);
        g.drawString(font, key, x + 6 - font.width(key) / 2, y + 1, lit ? 0xFF281C14 : 0xFFFFFFFF, false);
    }

    private static String keyName(int i) {
        return PadKeys.cap(PlayerFormClient.ABILITY[i]).toUpperCase(java.util.Locale.ROOT);
    }

    private static ItemStack icon(int lane) {
        return new ItemStack(switch (lane) {
            case 0 -> Goods.HIDE_DRUM.get();
            case 1 -> Goods.REED_FLUTE.get();
            default -> Goods.TUSK_HORN.get();
        });
    }

    /** A crowd's temper as a colour: calm, stirred, and close to driving the player off. */
    private static int temper(int n) {
        var t = dev.primordia.core.civ.vehicle.FleetTuning.now().sets();
        return (n >= t.warns() ? 0xFFFF7A5C : n >= t.shows() ? GOLD : HIDE) & 0xFFFFFF;
    }

    private static void draw(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.options.hideGui) return;
        Font font = mc.font;
        if (call == null) {
            SongClient.drawTest(g, font);
            return;
        }
        double now = clock(mc.level.getGameTime() + delta.getGameTimeDeltaPartialTick(false));
        double rel = now - call.start(), px = px();
        int st = call.stepTicks(), chief = chief(), answer = answer(), end = length();
        boolean lesson = call.lesson() > 0, practice = call.mode() == RhythmCallPayload.PRACTICE, duel = call.mode() == RhythmCallPayload.DUEL,
                set = duel || call.mode() == RhythmCallPayload.SET, yours = rel >= answer - 2;
        int sw = g.guiWidth(), sh = g.guiHeight();

        // ---- the top: whose song, and one line of how it stands. No plates: the players behind it are the thing to look at
        int top = Math.max(4, Hud.bossBottom() + 2);
        if (match()) SongClient.drawScores(g, font, top);
        else {
        Component title = lesson ? Component.translatable("primordia.ui.rhythm.title_lessons")
                : practice ? Component.translatable("primordia.ui.rhythm.title_practice")
                : set ? Component.translatable(duel ? "primordia.ui.rhythm.title_duel" : "primordia.ui.rhythm.title_set", call.title())
                : Component.translatable("primordia.ui.rhythm.title", call.title());
        g.drawString(font, title, sw / 2 - font.width(title) / 2, top, GOLD, true);
        java.util.List<Component> facts = new java.util.ArrayList<>();
        if (lesson) {
            facts.add(Component.translatable("primordia.ui.rhythm.lesson", call.lesson(), RhythmRules.LESSONS.size()));
            facts.add(Component.translatable("primordia.ui.rhythm.slow"));
            facts.add(Component.translatable("primordia.ui.rhythm.cant_fail"));
        } else if (practice) {
            facts.add(Component.translatable("primordia.ui.rhythm.song", pattern.name()));
            facts.add(Component.translatable("primordia.ui.rhythm.call", call.call(), call.calls()));
        } else if (set) {
            facts.add(Component.translatable("primordia.ui.rhythm.call", call.call(), call.calls()));
            facts.add(Component.translatable("primordia.ui.rhythm.stars", call.nights(), call.needed()));
            facts.add(Component.translatable("primordia.ui.rhythm.temper", call.temper()).withStyle(s -> s.withColor(temper(call.temper()))));
        } else {
            facts.add(Component.translatable("primordia.ui.rhythm.nights", call.nights(), call.needed()));
            facts.add(Component.translatable("primordia.ui.rhythm.call", call.call(), call.calls()));
            facts.add(Component.translatable("primordia.ui.rhythm.slips", Math.max(0, call.slipsAllowed() - call.slips())));
            if (call.band() > 0) facts.add(Component.translatable("primordia.ui.rhythm.band", call.band()));
        }
        int cw = -FACT_GAP;
        for (Component c : facts) cw += font.width(c) + FACT_GAP;
        int cx = sw / 2 - cw / 2;
        for (Component c : facts) {
            g.drawString(font, c, cx, top + 11, HIDE, true);
            cx += font.width(c) + FACT_GAP;
        }
        }
        Hud.takeTop(top + 21); // a waiting hail goes under it

        // ---- the song, just above the hearts, food, air and stamina: thin lanes the world shows through
        int bars = Math.max(mc.gui.leftHeight, mc.gui.rightHeight);
        if (!RhythmRules.fitsOverBars(sh, bars, top)) {
            barsAway = true;
            bars = 0;
        }
        int x0 = sw / 2 - W / 2, bottom = RhythmRules.songBottom(sh, bars), lanesTop = bottom - 3 * LANE_H, header = lanesTop - 11;
        // Over the lanes: whose turn, and the streak.
        Component turn = rel < 0 ? Component.translatable("primordia.ui.rhythm.wait")
                : yours ? Component.translatable("primordia.ui.rhythm.your_turn")
                : Component.translatable(match() ? "primordia.ui.rhythm.totem_turn" : duel ? "primordia.ui.rhythm.performer_turn" : set ? "primordia.ui.rhythm.city_turn" : "primordia.ui.rhythm.chief_turn");
        g.drawString(font, turn, x0 + 1, header, yours && rel >= 0 ? GOLD : PLUM_L, true);
        Component streakText = Component.translatable("primordia.ui.rhythm.streak", streak);
        if (streak > 1) g.drawString(font, streakText, x0 + W - font.width(streakText) - 2, header, GOLD, true);
        RhythmRules.Level level = RhythmRules.Level.ofStep(st);
        if (level != RhythmRules.Level.EASY) {
            boolean fierce = level == RhythmRules.Level.FIERCE;
            Component how = Component.translatable(fierce ? "primordia.ui.rhythm.fierce" : "primordia.ui.rhythm.hard");
            g.drawString(font, how, x0 + W - font.width(streakText) - font.width(how) - 10, header, fierce ? 0xFFFF7A5C : HIDE, true);
        }

        int ringX = x0 + 46, right = x0 + W - 2;
        for (int lane = 0; lane < 3; lane++) {
            int y = lanesTop + lane * LANE_H, cy = y + LANE_H / 2;
            boolean used = pattern.uses().contains(Instrument.values()[lane]) || !lesson;
            g.fill(x0, y, right, y + LANE_H - 1, GLASS);
            g.pose().pushPose();
            g.pose().translate(x0 + 3, y + 0.5, 0);
            g.pose().scale(0.75f, 0.75f, 0.75f);
            g.renderItem(icon(lane), 0, 0);
            g.pose().popPose();
            boolean lit = now - pressedAt[lane] < 3;
            keycap(g, font, x0 + 20, y + 1, keyName(lane), lit);
            if (!used) {
                                Component later = Component.translatable("primordia.ui.rhythm.joins_later", Instrument.values()[lane].title);
                g.drawString(font, later, ringX + 12, y + 3, 0xFFB8A080, false);
                continue;
            }
            // Beat lines: every two steps, on the same scroll as the notes.
            g.enableScissor(ringX - 6, y + 1, right - 1, y + LANE_H - 2);
            for (int b = 0; b * st * 2 <= end; b++) {
                int bx = (int) Math.round(ringX + (b * st * 2 - rel) * px);
                if (bx > ringX - 6 && bx < right) g.fill(bx, y + 1, bx + 1, y + LANE_H - 2, b % (level == RhythmRules.Level.EASY ? 4 : 2) == 0 ? BEAT_L : BEAT);
            }
            // The ring: a drum skin the notes land on; it flashes gold on a hit.
            boolean flash = popLane == lane && pop != null && pop != Judgement.MISS && now - popAt < 4;
            int ring = flash ? GOLD_L : yours ? GOLD : PLUM_L;
            g.fill(ringX - 6, cy - 6, ringX + 7, cy + 7, OUT);
            g.fill(ringX - 5, cy - 5, ringX + 6, cy + 6, ring);
            g.fill(ringX - 3, cy - 3, ringX + 4, cy + 4, flash ? GOLD : LANE);
            // Notes: the chief's bar hollow, the player's solid; judged ones leave the lane.
            for (int k = 0; k < pattern.steps(); k++) {
                if (!pattern.has(k, Instrument.values()[lane])) continue;
                double chiefT = chief + k * st, yourT = answer + k * st;
                int xc = (int) Math.round(ringX + (chiefT - rel) * px);
                if (xc >= ringX - 2 && xc < right + 6) shape(g, xc, cy, lane, PLUM_L, true);
                int xy = (int) Math.round(ringX + (yourT - rel) * px);
                Judgement m = marks[lane][k];
                if (m == null && xy < right + 6) shape(g, xy, cy, lane, carried(Instrument.values()[lane]) ? BAND : COLOUR[lane], false);
                else if (m == Judgement.MISS && xy > ringX - 30 && xy < right + 6) shape(g, Math.max(ringX + 8, xy), cy, lane, MISS, false);
            }
            g.disableScissor();
        }

        // The judgement, popping above the log's left end.
        if (pop != null && now - popAt < 12) {
            String key = switch (pop) {
                case PERFECT -> "primordia.ui.rhythm.perfect";
                case GOOD -> "primordia.ui.rhythm.good";
                case MISS -> "primordia.ui.rhythm.miss";
            };
            Component j = Component.translatable(key);
            int jw = font.width(j) * 2 + 8, jx = x0 - 3, jy = header - 24;
            frame(g, jx, jy, jw, 21, pop == Judgement.MISS ? RED_D : 0xFF281C14, pop == Judgement.MISS ? RED : GOLD, OUT);
            g.pose().pushPose();
            g.pose().translate(jx + 4, jy + 3, 0);
            g.pose().scale(2f, 2f, 1f);
            g.drawString(font, j, 0, 0, pop == Judgement.MISS ? 0xFFFFD0C0 : pop == Judgement.PERFECT ? GOLD_L : GOLD, true);
            g.pose().popPose();
        }

        // The first lesson's tip card, off to the left of the log.
        if (call.lesson() == 1) {
            int cw2 = 118, cxl = x0 - cw2 - 8, cyt = bottom - 46;
            if (cxl > 2) {
                frame(g, cxl, cyt, cw2, 46, HIDE, 0xFFFFF5DC, HIDE_D);
                keycap(g, font, cxl + 5, cyt + 5, keyName(0), true);
                g.drawWordWrap(font, Component.translatable("primordia.ui.rhythm.tip", keyName(0)), cxl + 20, cyt + 5, cw2 - 24, 0xFF281C14);
                g.drawWordWrap(font, Component.translatable("primordia.ui.rhythm.tip_listen"), cxl + 5, cyt + 28, cw2 - 10, 0xFF5A4030);
            }
        }
    }
}
