package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Judgement;
import dev.primordia.core.tribe.RhythmRules.Pattern;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.goods.Goods;
import dev.primordia.neoforge.network.RhythmCallPayload;
import dev.primordia.neoforge.network.RhythmResultPayload;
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

    /** Whether a song is under way: the keys play it and the HUD shows. */
    public static boolean active() {
        return call != null && Minecraft.getInstance().level != null;
    }

    static void call(RhythmCallPayload msg) {
        call = msg;
        pattern = msg.pattern();
        marks = new Judgement[3][pattern.steps()];
        hits = strays = 0;
        sent = false;
        handled = msg.start() - 1;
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
    private static void tick(Minecraft mc) {
        long now = mc.level.getGameTime();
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
        for (int k = 0; k < pattern.steps() && rel > answer + k * st + RhythmRules.good(st); k++)
            for (Instrument i : pattern.at(k)) {
                if (marks[i.ordinal()][k] != null) continue;
                if (carried(i)) { // the band had it: a hit, though no streak
                    marks[i.ordinal()][k] = Judgement.GOOD;
                    hits++;
                    continue;
                }
                marks[i.ordinal()][k] = Judgement.MISS;
                streak = 0;
                show(Judgement.MISS, i.ordinal(), t);
            }
        if (rel > end && !sent) {
            sent = true;
            PacketDistributor.sendToServer(new RhythmResultPayload(call.start(), hits, strays));
        }
    }

    /** A key for instrument {@code lane} went down, at {@code now} (game ticks, with the frame's fraction). */
    static void press(int lane, double now) {
        Instrument inst = Instrument.values()[lane];
        pressedAt[lane] = now;
        double rel = now - call.start();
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
            play(Songs.soundOf(inst), 1.0f, 0.4f);
            show(Judgement.MISS, lane, now);
            return;
        }
        marks[lane][best] = j;
        hits++;
        streak++;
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
            RhythmClient.tick(mc);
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
                ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "exposure"));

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

    // ---- drawing (the Tribe kit: carved wood and hide, 1 px dark outline, beads only in the title) -----------------

    private static final int OUT = 0xFF0B1316, WOOD = 0xFF4A3020, WOOD_L = 0xFF704C32, WOOD_D = 0xFF2E1D13, LANE = 0xFF221610,
            LANE2 = 0xFF2A1C14, HIDE = 0xFFF2E2C0, HIDE_D = 0xFFD2BE96, RED = 0xFFB0402C, RED_D = 0xFF78281C, TEAL = 0xFF3AAAA0,
            GOLD = 0xFFE8C460, GOLD_L = 0xFFFFF0A0, PLUM = 0xFF7A4886, PLUM_L = 0xFFB084BE, PLUM_D = 0xFF341F34, MISS = 0xFFC0503C,
            BAND = 0xFF8CC878;
    private static final int[] COLOUR = {0xFFDE743E, 0xFF6EC478, 0xFFECDEBA}, COLOUR_L = {0xFFFAB478, 0xFFBEF0B4, 0xFFFFFFF0};
    private static final int W = 230, LANE_H = 18;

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
    private static void shape(GuiGraphics g, int cx, int cy, int lane, int colour, boolean hollow) {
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
        String s = PlayerFormClient.ABILITY[i].getTranslatedKeyMessage().getString();
        return s.length() <= 2 ? s.toUpperCase(java.util.Locale.ROOT) : s.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }

    private static ItemStack icon(int lane) {
        return new ItemStack(switch (lane) {
            case 0 -> Goods.HIDE_DRUM.get();
            case 1 -> Goods.REED_FLUTE.get();
            default -> Goods.TUSK_HORN.get();
        });
    }

    /** A small chip in the top strip: a hide label on wood. */
    private static int chip(GuiGraphics g, Font font, int x, int y, Component text, int colour) {
        int w = font.width(text) + 8;
        frame(g, x, y, w, 12, WOOD, WOOD_L, WOOD_D);
        g.drawString(font, text, x + 4, y + 2, colour, true);
        return x + w + 3;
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
        double now = mc.level.getGameTime() + delta.getGameTimeDeltaPartialTick(false);
        double rel = now - call.start(), px = px();
        int st = call.stepTicks(), chief = chief(), answer = answer(), end = length();
        boolean lesson = call.lesson() > 0, practice = call.mode() == RhythmCallPayload.PRACTICE, duel = call.mode() == RhythmCallPayload.DUEL,
                set = duel || call.mode() == RhythmCallPayload.SET, yours = rel >= answer - 2;
        int sw = g.guiWidth(), sh = g.guiHeight();

        // ---- the top strip: the title band and the chips, where the boss bar would be
        int top = Math.max(3, Hud.bossBottom() + 2);
        Component title = lesson ? Component.translatable("primordia.ui.rhythm.title_lessons")
                : practice ? Component.translatable("primordia.ui.rhythm.title_practice")
                : set ? Component.translatable(duel ? "primordia.ui.rhythm.title_duel" : "primordia.ui.rhythm.title_set", call.title())
                : Component.translatable("primordia.ui.rhythm.title", call.title());
        int tw = font.width(title) + 30, tx = sw / 2 - tw / 2;
        frame(g, tx, top, tw, 13, RED, 0xFFCE6046, RED_D);
        for (int i = 0; i < 3; i++) {
            g.fill(tx + 5 + i * 3, top + 5, tx + 7 + i * 3, top + 7, i == 1 ? RED_D : TEAL);
            g.fill(tx + tw - 13 + i * 3, top + 5, tx + tw - 11 + i * 3, top + 7, i == 1 ? RED_D : TEAL);
        }
        g.drawString(font, title, tx + 15, top + 3, 0xFFFFF0D2, true);
        java.util.List<Component> chips = new java.util.ArrayList<>();
        if (lesson) {
            chips.add(Component.translatable("primordia.ui.rhythm.lesson", call.lesson(), RhythmRules.LESSONS.size()));
            chips.add(Component.translatable("primordia.ui.rhythm.slow"));
            chips.add(Component.translatable("primordia.ui.rhythm.cant_fail"));
        } else if (practice) {
            chips.add(Component.translatable("primordia.ui.rhythm.song", pattern.name()));
            chips.add(Component.translatable("primordia.ui.rhythm.call", call.call(), call.calls()));
        } else if (set) {
            chips.add(Component.translatable("primordia.ui.rhythm.call", call.call(), call.calls()));
            chips.add(Component.translatable("primordia.ui.rhythm.stars", call.nights(), call.needed()));
            chips.add(Component.translatable("primordia.ui.rhythm.temper", call.temper()).withStyle(s -> s.withColor(temper(call.temper()))));
        } else {
            chips.add(Component.translatable("primordia.ui.rhythm.nights", call.nights(), call.needed()));
            chips.add(Component.translatable("primordia.ui.rhythm.call", call.call(), call.calls()));
            chips.add(Component.translatable("primordia.ui.rhythm.slips", Math.max(0, call.slipsAllowed() - call.slips())));
            if (call.band() > 0) chips.add(Component.translatable("primordia.ui.rhythm.band", call.band()));
        }
        int cw = 0;
        for (Component c : chips) cw += font.width(c) + 11;
        int cx = sw / 2 - (cw - 3) / 2;
        for (Component c : chips) cx = chip(g, font, cx, top + 15, c, HIDE);
        Hud.takeTop(top + 27); // the goal lines and a waiting hail go under the chips

        // ---- the song log, just above the hearts, food, air and stamina
        int bars = Math.max(mc.gui.leftHeight, mc.gui.rightHeight);
        if (!RhythmRules.fitsOverBars(sh, bars, top)) {
            barsAway = true;
            bars = 0;
        }
        int x0 = sw / 2 - W / 2, bottom = RhythmRules.songBottom(sh, bars), lanesTop = bottom - 3 * LANE_H, ribbon = lanesTop - 9, header = ribbon - 12;
        frame(g, x0 - 3, header - 2, W + 6, bottom - header + 5, WOOD, WOOD_L, WOOD_D);
        // Header: whose turn, and the streak.
        Component turn = rel < 0 ? Component.translatable("primordia.ui.rhythm.wait")
                : yours ? Component.translatable("primordia.ui.rhythm.your_turn")
                : Component.translatable(duel ? "primordia.ui.rhythm.performer_turn" : set ? "primordia.ui.rhythm.city_turn" : "primordia.ui.rhythm.chief_turn");
        int turnW = font.width(turn) + 8;
        g.fill(x0, header, x0 + turnW, header + 11, OUT);
        g.fill(x0 + 1, header + 1, x0 + turnW - 1, header + 10, yours && rel >= 0 ? GOLD : PLUM);
        g.drawString(font, turn, x0 + 4, header + 2, yours && rel >= 0 ? 0xFF281C14 : 0xFFFFF0D2, false);
        Component streakText = Component.translatable("primordia.ui.rhythm.streak", streak);
        g.drawString(font, streakText, x0 + W - font.width(streakText) - 2, header + 2, streak > 0 ? GOLD : HIDE_D, true);
        RhythmRules.Level level = RhythmRules.Level.ofStep(st);
        if (level != RhythmRules.Level.EASY) {
            boolean fierce = level == RhythmRules.Level.FIERCE;
            Component how = Component.translatable(fierce ? "primordia.ui.rhythm.fierce" : "primordia.ui.rhythm.hard");
            g.drawString(font, how, x0 + W - font.width(streakText) - font.width(how) - 10, header + 2, fierce ? 0xFFFF7A5C : HIDE, true);
        }

        int ringX = x0 + 46, right = x0 + W - 2;
        // The ribbon: CHIEF and YOU bars scrolling with the notes.
        g.enableScissor(ringX - 6, ribbon, right, bottom);
        g.fill(ringX - 6, ribbon, right, ribbon + 8, OUT);
        drawSegment(g, font, ringX, ribbon, rel, chief, answer, PLUM, PLUM_L, Component.translatable(set ? "primordia.ui.rhythm.city" : "primordia.ui.rhythm.chief"));
        drawSegment(g, font, ringX, ribbon, rel, answer, end, GOLD, GOLD_L, Component.translatable("primordia.ui.rhythm.you"));
        g.disableScissor();

        for (int lane = 0; lane < 3; lane++) {
            int y = lanesTop + lane * LANE_H, cy = y + LANE_H / 2;
            boolean used = pattern.uses().contains(Instrument.values()[lane]) || !lesson;
            g.fill(x0, y, right, y + LANE_H - 1, OUT);
            g.fill(x0 + 1, y + 1, right - 1, y + LANE_H - 2, lane % 2 == 0 ? LANE : LANE2);
            g.renderItem(icon(lane), x0 + 2, y + 1);
            boolean lit = now - pressedAt[lane] < 3;
            keycap(g, font, x0 + 20, y + 3, keyName(lane), lit);
            if (!used) {
                g.fill(x0 + 33, y + 1, right - 1, y + LANE_H - 2, 0xFF3A2A1E);
                Component later = Component.translatable("primordia.ui.rhythm.joins_later", Instrument.values()[lane].title);
                g.drawString(font, later, ringX + 12, y + 5, 0xFF9A8268, false);
                continue;
            }
            // Beat lines: every two steps, on the same scroll as the notes.
            g.enableScissor(ringX - 6, y + 1, right - 1, y + LANE_H - 2);
            for (int b = 0; b * st * 2 <= end; b++) {
                int bx = (int) Math.round(ringX + (b * st * 2 - rel) * px);
                if (bx > ringX - 6 && bx < right) g.fill(bx, y + 2, bx + 1, y + LANE_H - 3, b % (level == RhythmRules.Level.EASY ? 4 : 2) == 0 ? WOOD_L : WOOD_D);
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
            int jw = font.width(j) * 2 + 8, jx = x0 - 3, jy = header - 26;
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

    private static void drawSegment(GuiGraphics g, Font font, int ringX, int y, double rel, int from, int to, int fill, int light, Component label) {
        int a = (int) Math.round(ringX + (from - rel) * px()), b = (int) Math.round(ringX + (to - rel) * px());
        if (b < ringX - 6) return;
        g.fill(a + 1, y + 1, b - 1, y + 7, fill);
        g.fill(a + 1, y + 1, b - 1, y + 2, light);
        int lx = Math.max(a + 3, ringX - 4);
        if (lx + font.width(label) < b) {
            g.pose().pushPose();
            g.pose().translate(lx, y + 1, 0);
            g.pose().scale(0.75f, 0.75f, 1f);
            g.drawString(font, label, 0, 0, fill == GOLD ? 0xFF281C14 : 0xFFFFF0D2, false);
            g.pose().popPose();
        }
    }
}
