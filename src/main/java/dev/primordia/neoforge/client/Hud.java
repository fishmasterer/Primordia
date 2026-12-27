package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.FaceStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.HudAnim;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.Order;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HudStatePayload;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.Set;

/**
 * The Tidepool HUD while you are a creature, laid out so it never covers hearts, hunger or the hotbar:
 * <ul>
 *   <li>top left, the pack: a face, name, order and health per member, and a revive countdown when downed;</li>
 *   <li>left of the hotbar, the level badge (its ring fills toward the next level) and your DNA;</li>
 *   <li>right of the hotbar, the stance medallion and the ability (or display) slots with clockwise cooldowns;</li>
 *   <li>a diet glyph beside the hunger bar;</li>
 *   <li>top centre during an Impress, the rapport banner: what the creature wants, its rapport and the misses.</li>
 * </ul>
 * Pack and Impress state come from the server (HudStatePayload); the rest is known on the client.
 */
public final class Hud {
    private Hud() {}

    /** A pack creature's signature move is charged. */
    static final int MOVE_READY = 0xFFFFD24A;
    static final int ROSTER_X = 4, ROSTER_Y = 6, GOALS_W = 118;

    /** Bottom of the vanilla boss bars this frame, so the rapport banner sits under them. */
    private static int bossBottom;

    /** Where the boss bars end this frame, so cards at the top of the screen sit under them. */
    static int bossBottom() { return bossBottom; }

    /** Something else hangs from the top of the screen down to {@code bottom} this frame: the rest goes under it. */
    static void takeTop(int bottom) { bossBottom = Math.max(bossBottom, bottom); }

    /** Bottom of the goal lines this frame, or 0 when none are drawn. */
    private static int goalsBottom;

    /** Where a card at the top of the screen starts: under the boss bars and the goal lines. */
    static int cardTop() { return Math.max(3, Math.max(bossBottom, goalsBottom) + 2); }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void frameStart(RenderGuiEvent.Pre e) {
            bossBottom = goalsBottom = 0;
        }

        /** The creature HUD draws its DNA bar where the XP bar was. */
        @SubscribeEvent
        public static void hideXp(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre e) {
            if ((e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.EXPERIENCE_BAR)
                    || e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.EXPERIENCE_LEVEL))
                    && hidesXpBar(Minecraft.getInstance())) e.setCanceled(true);
        }

        @SubscribeEvent
        public static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress e) {
            bossBottom = Math.max(bossBottom, e.getY() + e.getIncrement());
        }
    }

    static void render(GuiGraphics g, Minecraft mc) {
        if (mc.player == null || mc.player.isSpectator()) return;
        if (PoolView.breath()) return; // the first look at land is only that
        Font font = Tidepool.font();
        int w = g.guiWidth(), h = g.guiHeight();
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player)) {
            // A Spawnling has no pack, abilities or goals yet: just its growth and DNA, and its diet.
            TidePoolHud.render(g);
            diet(g, mc, w, h);
            prompt(g, font, mc, w, h);
            return;
        }
        if (BattleHud.on()) { // the battle's own screen has the rest; the powers show only while one of them is still coming back
            if (cooling(mc)) strip(g, font, mc, w, h);
            prompt(g, font, mc, w, h);
            return;
        }
        bossBottom = CompassHud.render(g, font, mc, bossBottom); // what hangs from the top hangs under the strip
        calling(g, font, mc, w);
        // 0.15.1, after Spore's creature HUD: every piece has its own shape (round portraits, one long bar,
        // a plain text line, square ability slots), so they no longer all look like the same stone plate.
        int under = roster(g, font, mc);
        if (!RhythmClient.active()) tribe(g, font, mc, under); // a song has the top of the screen to itself
        dnaBar(g, font, w, h);
        strip(g, font, mc, w, h);
        diet(g, mc, w, h);
        rapport(g, font, mc, w);
        goals(g, font, w, h);
        prompt(g, font, mc, w, h);
    }

    // ---- an empire is calling (Talks) ------------------------------------------------------------------------

    /** A call that waits: who it is, in their colour, and how to answer. It never opens by itself. The goals, the banner and the cards go under it. */
    static void calling(GuiGraphics g, Font font, Minecraft mc, int w) {
        var callers = ShipClient.callers();
        if (callers.isEmpty() || mc.screen != null) return;
        var c = callers.get(0);
        String key = DeepClient.MAP.getTranslatedKeyMessage().getString();
        String text = Tidepool.tr(DeepClient.atHelm() ? "voyage.talk.calling_helm" : "voyage.talk.calling", c.name(), key)
                + (callers.size() > 1 ? " " + Tidepool.tr("voyage.talk.calling_more", callers.size() - 1) : "");
        int tw = font.width(text) + 22, x = w / 2 - tw / 2, y = Math.max(bossBottom(), 2) + 2;
        Tidepool.hudPanel(g, x, y, tw, 16);
        boolean lit = (net.minecraft.Util.getMillis() / 400) % 2 == 0;
        g.fill(x + 6, y + 5, x + 12, y + 11, lit ? 0xFF000000 | c.colour() : 0xFF000000 | Tidepool.darken(c.colour()));
        g.drawString(font, text, x + 16, y + 4, Tidepool.GILT, true);
        takeTop(y + 16);
    }

    // ---- instinct prompt (onboarding step 3) ----------------------------------------------------------------

    private static String promptId = "";
    private static net.minecraft.network.chat.Component promptText = net.minecraft.network.chat.Component.empty();
    private static long promptShown = -1;

    /** A prompt from the server, or (empty text) the prompt {@code id} coming down because it was done. */
    static void prompt(String id, net.minecraft.network.chat.Component text) {
        Minecraft mc = Minecraft.getInstance();
        if (text.getString().isEmpty()) {
            if (id.equals(promptId)) promptShown = -1;
            return;
        }
        boolean on;
        try { on = dev.primordia.neoforge.PrimordiaClientConfig.INSTINCT_PROMPTS.get(); } catch (RuntimeException e) { on = true; }
        if (!on || mc.level == null) return;
        promptId = id;
        promptText = text;
        promptShown = mc.level.getGameTime();
        if (mc.player != null) mc.player.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.INSTINCT_CHIME.get(),
                net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    /** The one fixed spot above the hotbar, over the action-bar line, fading in and out. */
    private static void prompt(GuiGraphics g, Font font, Minecraft mc, int w, int h) {
        if (promptShown < 0 || mc.level == null) return;
        long age = mc.level.getGameTime() - promptShown;
        int life = dev.primordia.core.journal.InstinctPrompts.SHOW_TICKS;
        if (age < 0 || age >= life) { promptShown = -1; return; }
        float alpha = Math.min(1f, Math.min(age, life - age) / 8f);
        if (alpha <= 0.05f) return;
        int tw = font.width(promptText), y = h - 86;
        int a = (int) (alpha * 200) << 24;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(w / 2 - tw / 2 - 6, y - 3, w / 2 + tw / 2 + 6, y + 11, a | 0x070D10);
        g.drawString(font, promptText, w / 2 - tw / 2, y, ((int) (alpha * 255) << 24) | (Tidepool.GILT & 0xFFFFFF), true);
        g.pose().popPose();
    }

    /** On a battlefield the battle is the goal, and chores wait. */
    private static boolean battling() {
        var level = Minecraft.getInstance().level;
        return level != null && dev.primordia.neoforge.civ.field.FieldLevel.is(level.dimension());
    }

    /** Before hatching (0.17.2): only the goal line, so a new player knows to craft and place a Nest. */
    static void renderUnhatched(GuiGraphics g, Minecraft mc) {
        if (mc.player.isSpectator()) return;
        var list = ClientState.hud.goals();
        if (!list.isEmpty() && !battling()) goalLine(g, Tidepool.font(), g.guiWidth(), list.get(0));
    }

    /** The creature HUD replaces the vanilla XP bar with its DNA bar (a Spawnling keeps the vanilla one). */
    static boolean hidesXpBar(Minecraft mc) {
        return mc.player != null && ClientForms.self().isPresent() && !dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player);
    }

    // ---- pack roster ---------------------------------------------------------------------------------------

    /** Fine pixels from one member of the pack to the next, and how long their bars are. */
    private static final int PACK_STEP = 24, PACK_BAR = 34;

    /**
     * The pack down the left edge in the thin style: a face in its ring, the name, one health line and the order it follows. Far members
     * are faint, and one that has fainted pulses and counts down. A free place shows nothing.
     */
    static int roster(GuiGraphics g, Font font, Minecraft mc) {
        var pack = ClientState.hud.pack();
        if (pack.isEmpty()) return ROSTER_Y;
        try (Fine f = Fine.open(g)) {
            // A pack too tall for a small window stands closer, over its own bars but never over each other's faces.
            double step = Math.min(PACK_STEP, Math.max(Fine.MEDAL + 2, (f.h * 0.6 - 8) / pack.size()));
            for (int i = 0; i < pack.size(); i++) member(f, mc, pack.get(i), 6, 7 + i * step);
            return (int) Math.ceil((7 + pack.size() * step) * f.unit); // the tribe strip goes below
        }
    }

    private static void member(Fine f, Minecraft mc, HudStatePayload.Member m, double x, double y) {
        boolean down = m.downed();
        double alpha = down ? 0.65 + 0.35 * Math.abs(Math.sin(System.currentTimeMillis() / 250.0)) : m.near() ? 1 : 0.55, hp = down ? 0 : m.health() / Math.max(1f, m.maxHealth());
        boolean hurt = hp < 0.3;
        f.alpha(alpha);
        f.bar(6, x + 16, y + 10, PACK_BAR, hurt ? Fine.THEM : Fine.YOU, HudAnim.of("hp:" + m.entityId(), hp).shown());
        var entity = mc.level == null ? null : mc.level.getEntity(m.entityId());
        if (entity instanceof CreatureEntity c && c.genome().isPresent()) f.medal(FaceStills.Who.of(TroopLooks.of(c).genome()), x, y, false);
        else {
            f.sprite("ring_us", x, y, 38, 40);
            f.icon("parts", x + 6, y + 6);
        }
        f.say(Component.literal(Tidepool.fit(Tidepool.font(), m.name(), 70)), x + 21, y + 1, hurt ? Fine.THEM_TEXT : 0xFFFFFAEA, 0);
        double at = x + 16 + PACK_BAR + 5;
        if (down) {
            f.say(Component.literal(Tidepool.tr("seconds", m.downedSeconds())), at, y + 9, Fine.THEM_TEXT, 0);
            return;
        }
        f.icon("order_" + Order.values()[Math.max(0, Math.min(Order.values().length - 1, m.order()))].name().toLowerCase(java.util.Locale.ROOT), at, y + 9);
        at += 9;
        var skill = dev.primordia.core.companion.FieldSkills.Skill.of(m.skill());
        if (!skill.none()) { // its field skill, underlined in gold when strong
            f.icon("role_" + skill.role(), at, y + 9);
            if (skill.strong()) f.box(at, y + 16.5, 6.5, 1, MOVE_READY);
            at += 9;
        }
        if (m.moveReady()) { // its signature move is charged
            f.pips(1, 1, Fine.GOLD, at, y + 10.5);
            at += 6;
        }
        if (m.want() >= 0) { // it wants to be cared for
            f.alpha(alpha * (0.55 + 0.45 * Math.abs(Math.sin(System.currentTimeMillis() / 300.0))));
            f.icon("heart_social", at, y + 9);
        }
    }

    // ---- DNA bar -------------------------------------------------------------------------------------------

    /**
     * Spore's long DNA bar along the bottom, filling toward the next level, in the XP bar's place, with the level
     * badge and spendable DNA beside the hotbar (no plate behind them).
     */
    /** The DNA level last drawn, to spot a level-up (-1 before the first draw). */
    private static int shownLevel = -1;

    static void dnaBar(GuiGraphics g, Font font, int w, int h) {
        int lv = DnaRewards.level(ClientState.lifetimeDna());
        int next = DnaRewards.nextLevelDna(lv);
        double frac = DnaRewards.milestoneProgress(ClientState.lifetimeDna());
        int x = w / 2 - 91, y = h - 29, bw = 182;
        g.pose().pushPose();
        g.pose().translate(0, 0, 200); // over the hotbar layer's depth
        g.fill(x, y, x + bw, y + 5, 0xFF070D10);
        g.fill(x + 1, y + 1, x + bw - 1, y + 4, 0xFF1D3236);
        if (shownLevel >= 0 && lv > shownLevel) { // a new level: the bar starts again from empty, with a glow
            HudAnim.reset("dna");
            HudAnim.of("dna", frac).flash(net.minecraft.Util.getMillis());
        }
        shownLevel = lv;
        var dna = HudAnim.of("dna", frac);
        HudAnim.fill(g, x + 1, y + 2, bw - 2, 2, dna, Tidepool.DNA);
        int fw = HudAnim.px(bw - 2, dna.shown());
        if (fw > 0) g.fill(x + 1, y + 1, x + 1 + fw, y + 2, Tidepool.DNA_LIGHT);
        for (int i = 1; i < 4; i++) g.fill(x + bw * i / 4, y, x + bw * i / 4 + 1, y + 5, 0xFF070D10);
        g.pose().popPose();
        int bx = x - 8 - 64, by = h - 24;
        boolean offhandLeft = !Minecraft.getInstance().player.getOffhandItem().isEmpty()
                && Minecraft.getInstance().player.getMainArm() == HumanoidArm.RIGHT;
        if (offhandLeft) bx -= 29;
        Tidepool.levelBadge(g, font, bx, by, lv, -1); // the long bar shows the progress; one bar for one thing
        Tidepool.icon(g, "dna", bx + 28, by + 8);
        Tidepool.glowText(g, font, Tidepool.number(ClientState.dna()), bx + 39, by + 9, Tidepool.DNA_LIGHT, Tidepool.DNA_GLOW);
    }

    /** Whether a screen lies over the HUD: any but the chat, which leaves the top free. */
    static boolean covered(Minecraft mc) {
        return mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen);
    }

    // ---- goal line -----------------------------------------------------------------------------------------

    /**
     * Spore's mission line: the next goal as one line of text at the top centre, with a pip per step (or a slim bar
     * for big counts), and no box. It steps aside while a befriending encounter or a ship's key
     * hints hold the top of the screen, for the recap card of a stage change, and behind an open screen. The other goals and the daily instincts are in the journal; a finished instinct
     * shows a short pop-up.
     */
    static void goals(GuiGraphics g, Font font, int w, int h) {
        if (battling() || covered(Minecraft.getInstance()) || RhythmClient.active()) return;
        var list = ClientState.hud.goals();
        if (ClientState.hud.impressId() < 0 && !ShipPowerClient.showsKeys() && !RecapCard.showing()) {
            int y = Math.max(6, bossBottom + 4);
            // The stage's own goal (the Tribe's town) is pinned above the next chore, so the point of it all stays in view.
            HudStatePayload.Goal stage = ClientState.hud.stage();
            if (ClientState.tribe.shown()) { // the tribe's strip has the left, so the goals take the right, clear of it and of the raid warning
                goalsAside(g, font, w, stage, list.isEmpty() ? null : list.get(0));
                instinctPopup(g, font, w, Math.max(goalsBottom + 6, h / 5));
                return;
            }
            if (stage != null && !stage.text().isEmpty()) y = goalsBottom = stageLine(g, font, w, y, stage);
            if (!list.isEmpty()) goalLine(g, font, w, y, list.get(0));
        }
        instinctPopup(g, font, w, Math.max(30, h / 5));
    }

    /** The goals down the right edge, as short lines ending there: the stage's own with its slim bar, then the next chore with its count. */
    private static void goalsAside(GuiGraphics g, Font font, int w, HudStatePayload.Goal stage, HudStatePayload.Goal next) {
        int right = w - 6, room = Math.min(200, w - 2 * ROSTER_X - TRIBE_W - 14), y = 6;
        for (var effect : Minecraft.getInstance().player.getActiveEffects()) // the game's own effect icons hang in this corner: one row for the good, one for the bad
            if (effect.showIcon()) y = Math.max(y, effect.getEffect().value().isBeneficial() ? 30 : 56);
        if (stage != null && !stage.text().isEmpty()) {
            y = aside(g, font, stage.text(), right, y, room, 0xFFB8C4C0);
            if (stage.need() > 0) {
                Tidepool.bar(g, right - 80, y, 80, Math.min(1, stage.have() / (double) stage.need()), Tidepool.GILT);
                y += 9;
            }
        }
        if (next != null) {
            String count = next.need() > 0 ? "  " + Tidepool.number(Math.min(next.have(), next.need())) + "/" + Tidepool.number(next.need()) : "";
            y = aside(g, font, next.text() + count, right, y, room, Tidepool.GILT);
        }
        goalsBottom = y;
    }

    /** One goal in up to two lines that end at {@code right}; returns where the next thing goes. */
    private static int aside(GuiGraphics g, Font font, String text, int right, int y, int room, int colour) {
        for (String line : wrap2(font, text, room)) {
            if (line.isEmpty()) continue;
            Tidepool.right(g, font, line, right, y, colour, true);
            y += 10;
        }
        return y + 1;
    }

    /** The pinned stage line: dim text with a slim bar under it; returns where the chore line goes. */
    static int stageLine(GuiGraphics g, Font font, int w, int y, HudStatePayload.Goal stage) {
        // Two lines when it is long, never cut short (playtest 0.25.8: "how to know what the goal says?").
        String[] text = wrap2(font, stage.text(), Math.min(240, w - 160));
        Tidepool.centred(g, font, text[0], w / 2, y, 0xFFB8C4C0, true);
        if (!text[1].isEmpty()) Tidepool.centred(g, font, text[1], w / 2, y += 10, 0xFFB8C4C0, true);
        if (stage.need() > 0) {
            int bw = 120, x0 = w / 2 - bw / 2;
            Tidepool.bar(g, x0, y + 11, bw, Math.min(1, stage.have() / (double) stage.need()), Tidepool.GILT);
        }
        return y + 20;
    }

    static void goalLine(GuiGraphics g, Font font, int w, HudStatePayload.Goal goal) {
        goalLine(g, font, w, Math.max(6, bossBottom + 4), goal);
    }

    static void goalLine(GuiGraphics g, Font font, int w, int y, HudStatePayload.Goal goal) {
        String[] text = wrap2(font, goal.text(), Math.min(240, w - 160));
        Tidepool.centred(g, font, text[0], w / 2, y, Tidepool.GILT, true);
        if (!text[1].isEmpty()) Tidepool.centred(g, font, text[1], w / 2, y += 10, Tidepool.GILT, true);
        int n = goal.need(), py = y + 12;
        goalsBottom = n <= 0 ? py - 2 : py + 8;
        if (n <= 0) return;
        // One animated count per goal: pips light one after another, and finishing the goal glows.
        var count = HudAnim.of("goal:" + goal.text(), Math.min(goal.have(), n) / (double) n);
        if (goal.have() >= n && count.target() >= 1 && count.shown() < 1 && count.glow(net.minecraft.Util.getMillis()) == 0)
            count.flash(net.minecraft.Util.getMillis());
        if (n <= 10) {
            int pw = 9, x0 = w / 2 - (n * pw - 2) / 2;
            for (int i = 0; i < n; i++) {
                int px = x0 + i * pw;
                boolean on = i < Math.round(count.shown() * n);
                g.fill(px + 1, py, px + 6, py + 7, 0xFF070D10);
                g.fill(px, py + 1, px + 7, py + 6, 0xFF070D10);
                g.fill(px + 1, py + 1, px + 6, py + 6, on ? Tidepool.DNA : 0xFF24363A);
                if (on) g.fill(px + 2, py + 2, px + 4, py + 3, Tidepool.DNA_LIGHT);
            }
        } else {
            int bw = 80, x0 = w / 2 - bw / 2;
            Tidepool.bar(g, x0, py + 1, bw, count.shown(), Tidepool.DNA);
            HudAnim.glowOver(g, x0 + 1, py + 2, HudAnim.px(bw - 2, count.shown()), 3, count);
            String num = Tidepool.number(Math.min(goal.have(), n)) + " / " + Tidepool.number(n);
            g.drawString(font, num, x0 + bw + 4, py, Tidepool.DNA_LIGHT, true);
        }
    }

    // ---- instinct pop-up -----------------------------------------------------------------------------------

    private static java.util.Set<String> instinctsDone;
    private static String popupText;
    private static long popupUntil;

    /** Watches today's instincts and shows "Instinct done" for a few seconds when one completes. */
    static void instinctPopup(GuiGraphics g, Font font, int w, int y) {
        java.util.Set<String> done = new java.util.HashSet<>();
        for (var i : ClientState.hud.today()) if (i.need() > 0 && i.have() >= i.need()) done.add(i.text());
        if (instinctsDone != null) {
            for (String t : done) if (!instinctsDone.contains(t)) { popupText = t; popupUntil = System.currentTimeMillis() + 4500; }
        }
        instinctsDone = done;
        long left = popupUntil - System.currentTimeMillis();
        if (popupText == null || left <= 0) return;
        float alpha = Math.min(1f, left / 600f);
        int a = (int) (alpha * 0x8C) << 24, ta = Math.max(4, (int) (alpha * 255)) << 24;
        int x = w - GOALS_W - 4, textW = GOALS_W - 8;
        g.fill(x, y, x + GOALS_W, y + 22, a | 0x0B1214);
        g.fill(x, y, x + 1, y + 22, ta | (Tidepool.GOOD & 0xFFFFFF));
        g.pose().pushPose();
        g.pose().translate(x + 4, y + 3, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, Tidepool.tr("hud.instinct_done"), 0, 0, ta | (Tidepool.GOOD & 0xFFFFFF), false);
        g.pose().popPose();
        g.drawString(font, Tidepool.fit(font, popupText, textW), x + 4, y + 11, ta | (Tidepool.TEXT & 0xFFFFFF), true);
    }

    /** Up to two lines at word breaks; the second ends in "..." if the text is longer still. */
    static String[] wrap2(Font font, String s, int width) {
        if (font.width(s) <= width) return new String[]{s, ""};
        String[] words = s.split(" ");
        StringBuilder first = new StringBuilder();
        int i = 0;
        while (i < words.length && font.width(first + (first.isEmpty() ? "" : " ") + words[i]) <= width) {
            if (!first.isEmpty()) first.append(' ');
            first.append(words[i++]);
        }
        if (first.isEmpty()) return new String[]{Tidepool.fit(font, s, width), ""};
        String rest = String.join(" ", java.util.Arrays.copyOfRange(words, i, words.length));
        return new String[]{first.toString(), Tidepool.fit(font, rest, width)};
    }

    // ---- tribe strip ---------------------------------------------------------------------------------------

    /** How wide the tribe's strip is: six members. */
    private static final int TRIBE_W = 6 * 26;

    /**
     * The tribe under the pack roster: a header with the tribe's size and food (a town's food, materials and credits), then up to 6 nearest members as small
     * medallions with a health line. Kept to the top left like the roster, clear of vanilla's hearts, hunger and hotbar.
     */
    static void tribe(GuiGraphics g, Font font, Minecraft mc, int y) {
        var t = ClientState.tribe;
        if (!t.shown()) return;
        int x = ROSTER_X, headW = TRIBE_W;
        // A town's strip is timber and iron, a tribe's laced hide; a raid lays the ember rim over the header.
        boolean town = !t.goods().isEmpty(), raid = !t.raid().isEmpty();
        String skin = town ? "town" : "camp", order = t.order().equals("work") ? "" : Tidepool.tr("hud.order." + t.order());
        Tidepool.hudPanel(g, skin, x, y, headW, 13);
        if (raid) Tidepool.hudAlert(g, x, y, headW, 13);
        if (town) {
            // A town shows the three things it holds and spends, and nothing else: the rest is at the Hall.
            store(g, font, x, y, "food", t.food(), t.starving());
            for (var good : t.goods()) {
                if (good.id().equals("materials")) store(g, font, x + headW / 3, y, "materials", good.amount(), false);
                else if (good.id().equals("money")) store(g, font, x + headW * 2 / 3, y, "coin", good.amount(), false);
            }
            if (!order.isEmpty()) { // an order that isn't plain work has a plate of its own
                y += 15;
                Tidepool.hudPanel(g, skin, x, y, font.width(order) + 8, 13);
                g.drawString(font, order, x + 4, y + 3, Tidepool.COMBAT, false);
            }
        } else {
            Tidepool.icon(g, "heart_social", x + 4, y + 2);
            g.drawString(font, Tidepool.tr("hud.tribe", t.population(), t.cap()), x + 15, y + 3, Tidepool.SAND, false);
            int days = t.food() / Math.max(1, dev.primordia.core.tribe.TribeRules.upkeep(t.population())); // what it means, not the count
            String food = days == 0 ? Tidepool.tr("hud.tribe_food_none") : days == 1 ? Tidepool.tr("hud.tribe_food_one") : Tidepool.tr("hud.tribe_food", days);
            Tidepool.right(g, font, food, x + headW - 3, y + 3, t.starving() ? Tidepool.BAD_LIGHT : Tidepool.TEXT, false);
            Tidepool.icon(g, "food", x + headW - 3 - font.width(food) - 11, y + 2);
            if (!order.isEmpty()) // the Bone Whistle's order, shown only when it isn't plain work
                Tidepool.right(g, font, order, x + headW - 3 - font.width(food) - 16, y + 3, Tidepool.COMBAT, false);
        }
        y += 15;
        if (!t.raid().isEmpty()) {
            int w = font.width(t.raid()) + 8;
            Tidepool.hudPanel(g, skin, x, y, w, 13);
            Tidepool.hudAlert(g, x, y, w, 13);
            g.drawString(font, t.raid(), x + 4, y + 3, Tidepool.BAD_LIGHT, false);
            y += 15;
        }
        int mx = x;
        for (var m : t.members()) {
            Tidepool.medallion(g, mx, y, m.downed());
            var entity = mc.level == null ? null : mc.level.getEntity(m.entityId());
            if (m.downed()) Tidepool.icon(g, "downed", mx + 8, y + 8);
            else if (entity instanceof CreatureEntity c && c.genome().isPresent())
                CreaturePortrait.draw(g, TroopLooks.of(c).genome(), mx + 4, y + 4, mx + 20, y + 20, CreaturePortrait.FRONT, 10, false,
                        new FaceInput(0, 0, c.getId(), false, false));
            else Tidepool.glyph(g, "pack", mx + 4, y + 4);
            Tidepool.medallionRim(g, mx, y, m.downed());
            double hp = m.health() / Math.max(1f, m.maxHealth());
            g.fill(mx + 3, y + 25, mx + 21, y + 27, 0xA0070D10);
            g.fill(mx + 3, y + 25, mx + 3 + (int) Math.round(18 * hp), y + 26, hp < 0.3 ? Tidepool.BAD : Tidepool.HEALTH);
            if (!m.kin()) g.fill(mx + 18, y + 2, mx + 22, y + 6, 0xFF3C8D93); // companion bead
            mx += 26;
        }
    }

    /** One of a town's three stores on its strip: its icon and how much there is. */
    private static void store(GuiGraphics g, Font font, int x, int y, String icon, long amount, boolean out) {
        Tidepool.icon(g, icon, x + 4, y + 2);
        g.drawString(font, Tidepool.brief(amount), x + 15, y + 3, out ? Tidepool.BAD_LIGHT : Tidepool.TEXT, false);
    }

    // ---- DNA and level -------------------------------------------------------------------------------------

    static void dna(GuiGraphics g, Font font, Minecraft mc, int w, int h) {
        int hx = w / 2 - 91;
        int x = hx - 8 - 86, y = h - 24;
        boolean offhandLeft = !mc.player.getOffhandItem().isEmpty() && mc.player.getMainArm() == HumanoidArm.RIGHT;
        if (offhandLeft) x -= 29;
        int lv = DnaRewards.level(ClientState.lifetimeDna());
        int next = DnaRewards.nextLevelDna(lv);
        double frac = DnaRewards.milestoneProgress(ClientState.lifetimeDna());
        Tidepool.hudPanel(g, x + 14, y + 3, 72, 16);
        Tidepool.levelBadge(g, font, x, y, lv, frac);
        Tidepool.icon(g, "dna", x + 27, y + 6);
        Tidepool.glowText(g, font, Tidepool.number(ClientState.dna()), x + 38, y + 7, Tidepool.DNA_LIGHT, Tidepool.DNA_GLOW);
        // The badge's ring already shows progress to the next level, so no second gauge under the number.
    }

    // ---- stance and ability strip --------------------------------------------------------------------------

    /** Whether any ability isn't ready yet. */
    private static boolean cooling(Minecraft mc) {
        long now = mc.level.getGameTime();
        Set<String> has = PlayerFormClient.selfAbilities();
        for (int i = 0; i < PlayerFormClient.ABILITY.length; i++) {
            ActiveAbility a = ActiveAbility.slot(i, has).orElse(null);
            if (a != null && a.availableWith(has) && a.cooldownLeft(PlayerFormClient.lastUsed[i], now) > 0) return true;
        }
        return now < PlayerFormClient.heavyUsed + dev.primordia.core.companion.HeavyMoves.COOLDOWN_TICKS || ShotClient.on();
    }

    static void strip(GuiGraphics g, Font font, Minecraft mc, int w, int h) {
        int x = w / 2 + 91 + 6, y = h - 23;
        boolean offhandRight = !mc.player.getOffhandItem().isEmpty() && mc.player.getMainArm() == HumanoidArm.LEFT;
        if (offhandRight || mc.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR) x += 23;
        boolean social = ClientState.socialStance;
        int tint = social ? Tidepool.SOCIAL : Tidepool.COMBAT;
        Tidepool.medallion(g, x, y - 1, false);
        Tidepool.glyph(g, social ? "stance_social" : "stance_combat", x + 4, y + 3);
        Tidepool.medallionRim(g, x, y - 1, false);
        drawKey(g, font, key(PlayerFormClient.STANCE), x + 23, y + 14, Tidepool.TEXT);
        x += 27;
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        if (social) {
            var form = ClientForms.self().orElse(null);
            if (form == null) return;
            var powers = SocialRules.powers(form.genome, PartDataLoader.INSTANCE);
            KeyMapping[] keys = PlayerFormClient.ABILITY;
            Display wished = wishedDisplay(mc).orElse(null);
            for (Display d : Display.values()) {
                int power = powers.get(d);
                long left = Math.max(0, SocialRules.DISPLAY_COOLDOWN_TICKS - (now - PlayerFormClient.lastDisplay[d.ordinal()]));
                // The wish names its key (onboarding step 2): the slot it asks for pulses while it waits.
                if (d == wished) pulse(g, x, y, now);
                Tidepool.slot(g, font, x, y, "display_" + d.name().toLowerCase(java.util.Locale.ROOT), key(keys[d.ordinal()]),
                        left / (double) SocialRules.DISPLAY_COOLDOWN_TICKS, power > 0, tint);
                if (KeyLearning.showing(4 + d.ordinal(), now)) slotName(g, font, d.displayName, x, y);
                if (power > 0) {
                    for (int p = 0; p < SocialRules.MAX_POWER; p++) {
                        int px = x + 2 + p * 6;
                        g.fill(px, y - 4, px + 4, y - 1, Tidepool.INK);
                        g.fill(px + 1, y - 3, px + 3, y - 2, p < power ? Tidepool.SOCIAL : Tidepool.TRACK);
                    }
                }
                x += 22;
            }
            return;
        }
        Set<String> abilities = PlayerFormClient.selfAbilities();
        for (int i = 0; i < PlayerFormClient.ABILITY.length; i++) {
            ActiveAbility a = ActiveAbility.slot(i, abilities).orElse(null);
            if (a == null) continue;
            // The Spit slot only shows once you have something to spit with, so the bar stays at three for most.
            if (i == ActiveAbility.SPIT.key && !a.availableWith(abilities)) continue;
            boolean usable = a.availableWith(abilities);
            boolean runsHot = usable && i == ShotClient.KEY && ShotClient.mine() != null; // a shot heats up instead
            int left = runsHot ? ShotClient.strain.left(now) : usable ? a.cooldownLeft(PlayerFormClient.lastUsed[i], now) : 0;
            Tidepool.slot(g, font, x, y, StatusScreen.glyph(i, abilities), key(PlayerFormClient.ABILITY[i]),
                    left / (double) Math.max(1, runsHot ? ShotClient.strain.coolTicks() : a.cooldownTicks), usable, tint);
            if (i == ShotClient.KEY && ShotClient.on()) g.renderOutline(x - 2, y - 2, 26, 26, Tidepool.GILT); // ranged mode
            if (KeyLearning.showing(i, now)) slotName(g, font, a.displayName, x, y);
            if (left > 0) {
                String s = String.valueOf((left + 19) / 20);
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.drawString(font, s, x + 11 - font.width(s) / 2, y + 7, Tidepool.GILT, true);
                g.pose().popPose();
            }
            x += 22;
        }
        var self = ClientForms.self().orElse(null);
        if (self != null && PlayerFormClient.hasHeavy(self.genome)) { // the Heavy key (plan C3), only for a body with a heavy part move
            int left = (int) Math.max(0, PlayerFormClient.heavyUsed + dev.primordia.core.companion.HeavyMoves.COOLDOWN_TICKS - now);
            Tidepool.slot(g, font, x, y, "ability_heavy", key(PlayerFormClient.HEAVY),
                    left / (double) dev.primordia.core.companion.HeavyMoves.COOLDOWN_TICKS, true, tint);
            if (left > 0) {
                String s = String.valueOf((left + 19) / 20);
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.drawString(font, s, x + 11 - font.width(s) / 2, y + 7, Tidepool.GILT, true);
                g.pose().popPose();
            }
            x += 22;
        }
        if (ClientState.style() != StageGoals.Style.NONE) {
            Tidepool.slot(g, font, x, y, "ability_style", key(PlayerFormClient.STYLE_ABILITY), 0, true, Tidepool.SAND);
        }
    }

    /** The display the creature you are impressing wishes for, if its wish is a display (not food). */
    static java.util.Optional<Display> wishedDisplay(Minecraft mc) {
        HudStatePayload hud = ClientState.hud;
        if (hud.impressId() < 0 || mc.level == null) return java.util.Optional.empty();
        if (!(mc.level.getEntity(hud.impressId()) instanceof CreatureEntity c)) return java.util.Optional.empty();
        return dev.primordia.neoforge.social.ImpressEncounter.displayOf(c.wishIcon());
    }

    /** A soft beating ring round a 22x22 slot. */
    private static void pulse(GuiGraphics g, int x, int y, long now) {
        float beat = 0.5f + 0.5f * (float) Math.sin(now * 0.4);
        int a = (int) (90 + 140 * beat);
        int colour = (a << 24) | (Tidepool.SOCIAL & 0xFFFFFF);
        g.fill(x - 3, y - 3, x + 25, y - 1, colour);
        g.fill(x - 3, y + 23, x + 25, y + 25, colour);
        g.fill(x - 3, y - 1, x - 1, y + 23, colour);
        g.fill(x + 23, y - 1, x + 25, y + 23, colour);
    }

    /** A slot's name over it, for its first presses. */
    private static void slotName(GuiGraphics g, Font font, String name, int x, int y) {
        int cx = x + 11, w = font.width(name);
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        g.fill(cx - w / 2 - 2, y - 15, cx + w / 2 + 2, y - 5, 0xB0070D10);
        g.drawString(font, name, cx - w / 2, y - 14, Tidepool.TEXT, true);
        g.pose().popPose();
    }

    private static void drawKey(GuiGraphics g, Font font, String k, int right, int y, int colour) {
        if (k.length() > 2) k = k.substring(0, 1);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.drawString(font, k, right - font.width(k), y, colour, true);
        g.pose().popPose();
    }

    // ---- diet beside the hunger bar ------------------------------------------------------------------------

    static void diet(GuiGraphics g, Minecraft mc, int w, int h) {
        if (mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return;
        var form = ClientForms.self().orElse(null);
        if (form == null) return;
        String icon = switch (Diet.of(form.genome, PartDataLoader.INSTANCE)) {
            case HERBIVORE -> "diet_plant";
            case CARNIVORE -> "diet_meat";
            case OMNIVORE -> "diet_omni";
            case NONE -> null;
        };
        if (icon != null) Tidepool.icon(g, icon, w / 2 + 91 + 2, h - 39);
    }

    // ---- Impress rapport banner ----------------------------------------------------------------------------

    static void rapport(GuiGraphics g, Font font, Minecraft mc, int w) {
        HudStatePayload hud = ClientState.hud;
        if (hud.impressId() < 0 || mc.level == null) return;
        if (!(mc.level.getEntity(hud.impressId()) instanceof CreatureEntity c)) return;
        int bw = 200, x = w / 2 - bw / 2, y = Math.max(3, bossBottom + 2);
        Tidepool.banner(g, x, y, bw, 30);
        String title = Tidepool.fit(font, c.getName().getString(), bw - 90);
        Tidepool.glowText(g, font, title, w / 2 - font.width(title) / 2 + 6, y + 5, Tidepool.GILT, Tidepool.GILT_SHADOW);
        int rapport = Math.max(0, c.rapport() >= 0 ? c.rapport() : hud.rapport());
        var bar = HudAnim.of("rapport:" + hud.impressId(), rapport / (double) SocialRules.RAPPORT_GOAL);
        Tidepool.gauge(g, x + 40, y + 17, bw - 88, bar, Tidepool.RAPPORT, 10);
        // Holding the food it wants: pulse what giving it would add.
        var wanted = c.wishIcon();
        if (!wanted.isEmpty() && dev.primordia.neoforge.social.ImpressEncounter.displayOf(wanted).isEmpty()
                && (net.minecraft.world.item.ItemStack.isSameItem(mc.player.getMainHandItem(), wanted)
                    || net.minecraft.world.item.ItemStack.isSameItem(mc.player.getOffhandItem(), wanted)))
            HudAnim.preview(g, x + 44, y + 17, bw - 96, bar, SocialRules.FOOD_WISHED / (double) SocialRules.RAPPORT_GOAL, 0xFFFFFF);
        for (int m = 0; m < SocialRules.MAX_MISSES; m++) {
            Tidepool.icon(g, m < hud.misses() ? "miss" : "miss_empty", x + bw - 46 + m * 9, y + 16);
        }
        // What it wants, in a medallion on the left.
        Tidepool.medallion(g, x + 14, y + 2, false);
        var wish = c.wishIcon();
        if (!wish.isEmpty()) g.renderItem(wish, x + 18, y + 6);
        Tidepool.medallionRim(g, x + 14, y + 2, false);
        dev.primordia.neoforge.social.ImpressEncounter.displayOf(wish).ifPresent(d ->
                drawKey(g, font, key(PlayerFormClient.ABILITY[d.ordinal()]), x + 38, y + 18, Tidepool.TEXT));
    }

    private static String key(KeyMapping k) {
        return PadKeys.cap(k);
    }
}
