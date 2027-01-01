package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.FaceStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.core.text.ChatRows;
import dev.primordia.core.anim.Eased;

import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.Order;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.Toasts;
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
 *   <li>over the hotbar, a DNA strand that lights up toward the next level, and left of it your face, level and DNA;</li>
 *   <li>right of the hotbar, the stance and the abilities (or displays) you have, each with its key;</li>
 *   <li>a diet glyph beside the hunger bar;</li>
 *   <li>down the right edge, the stage's goal and the next chore;</li>
 *   <li>top centre while a wild creature makes up its mind about you, the two of you ({@link Befriending}).</li>
 * </ul>
 * Pack and Impress state come from the server (HudStatePayload); the rest is known on the client.
 */
public final class Hud {
    private Hud() {}

    /** A pack creature's signature move is charged. */
    static final int MOVE_READY = 0xFFFFD24A;
    static final int ROSTER_X = 4, ROSTER_Y = 6, GOALS_W = 200;

    /** Bottom of the vanilla boss bars this frame, so what hangs from the top sits under them. */
    private static int bossBottom;

    /** Where the boss bars end this frame, so cards at the top of the screen sit under them. */
    public static int bossBottom() { return bossBottom; }

    /** Something else hangs from the top of the screen down to {@code bottom} this frame: the rest goes under it. */
    static void takeTop(int bottom) { bossBottom = Math.max(bossBottom, bottom); }

    /** Bottom of the goal lines down the right edge this frame, or 0 when none are drawn. */
    private static int goalsBottom;

    /** Where a card at the top of the screen starts: under the boss bars. */
    public static int cardTop() { return Math.max(3, Math.max(bossBottom, Toasts.dangerBottom()) + 2); }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void frameStart(RenderGuiEvent.Pre e) {
            bossBottom = goalsBottom = 0;
            lineTop = Integer.MAX_VALUE;
            packShown = false;
        }

        /** The creature HUD draws its DNA bar where the XP bar was. */
        @SubscribeEvent
        public static void hideXp(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre e) {
            if ((e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.EXPERIENCE_BAR)
                    || e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.EXPERIENCE_LEVEL))
                    && hidesXpBar(Minecraft.getInstance())) e.setCanceled(true);
            // The name of a new friend stands where the last lines of chat do, for a few seconds. They are still in the chat's history.
            if (e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CHAT) && Befriending.naming()) e.setCanceled(true);
            // A Spawnling never runs out of air: its moisture has that place (HazardHud).
            if (e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.AIR_LEVEL) && Minecraft.getInstance().player != null
                    && dev.primordia.neoforge.stage.Stages.isSpawnling(Minecraft.getInstance().player)) e.setCanceled(true);
            // A new level has the place of the action bar's line for its few seconds.
            if (e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.OVERLAY_MESSAGE) && (Toasts.levelShows() || longLine(e.getGuiGraphics(), Minecraft.getInstance(), e.getPartialTick().getGameTimeDeltaPartialTick(false)))) e.setCanceled(true);
        }

        @SubscribeEvent
        public static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress e) {
            int own = BossBars.draw(e);
            bossBottom = Math.max(bossBottom, own >= 0 ? own : e.getY() + e.getIncrement());
        }
    }

    /** Where the action bar's words begin this frame: what hangs over the hotbar stays above them. */
    private static int lineTop = Integer.MAX_VALUE;

    /** Where a line of words over the hotbar goes that would be at {@code y}: higher while the action bar has something to say there. */
    static int overLine(int y) { return Math.min(y, lineTop - 13); }

    /** The widest the action bar's line may be before it is told in several. */
    private static final int LINE_MOST = 300;

    /** The lines of chat that show now, as Minecraft places them ({@code ChatComponent.render}). None while the chat is open. */
    public static ChatRows chatRows() {
        Minecraft mc = Minecraft.getInstance();
        var chat = mc.gui.getChat();
        if (chat.isChatFocused() || Befriending.naming() || mc.options.chatVisibility().get() == net.minecraft.world.entity.player.ChatVisiblity.HIDDEN) return ChatRows.NONE;
        double scale = chat.getScale();
        int[] rights = new int[Math.min(chat.trimmedMessages.size(), chat.getLinesPerPage())];
        for (int i = 0; i < rights.length; i++) {
            var line = chat.trimmedMessages.get(i);
            if (mc.gui.getGuiTicks() - line.addedTime() < 200) rights[i] = (int) Math.ceil((mc.font.width(line.content()) + 8) * scale);
        }
        return new ChatRows(mc.getWindow().getGuiScaledHeight() - 40, (int) (9 * (mc.options.chatLineSpacing().get() + 1)) * scale, rights);
    }

    /**
     * Draws the action bar's line where Minecraft's own place won't do: in several when it is too long for the screen, over the lines of
     * chat it would cross, and left of the pop-ups it would run under. False when nothing is in its way: Minecraft draws it.
     */
    private static boolean longLine(GuiGraphics g, Minecraft mc, float partial) {
        var gui = mc.gui;
        if (gui.overlayMessageString == null || gui.overlayMessageTime <= 0) return false;
        int most = Math.min(LINE_MOST, g.guiWidth() - 24), middle = g.guiWidth() / 2, wide = Math.min(most, mc.font.width(gui.overlayMessageString));
        int own = g.guiHeight() - Math.max(Math.max(gui.leftHeight, gui.rightHeight) + 9, 68) + 5;
        ChatRows chat = chatRows();
        int low = chat.clear(own, middle - wide / 2.0);
        var lines = mc.font.split(gui.overlayMessageString, most);
        if (Toasts.sideBottom() > low - lines.size() * 10 && Toasts.sideLeft() - 8 < middle + wide / 2) {
            most = Math.clamp(Toasts.sideLeft() - 20, 100, most);
            lines = mc.font.split(gui.overlayMessageString, most);
            wide = Math.min(most, wide);
            middle = Math.min(middle, Toasts.sideLeft() - 10 - wide / 2);
            low = chat.clear(own, middle - wide / 2.0);
        }
        lineTop = low - 9 - (lines.size() - 1) * 10;
        if (lines.size() == 1 && low == own && middle == g.guiWidth() / 2) return false;
        float left = gui.overlayMessageTime - partial;
        int alpha = Math.min(255, (int) (left * 255 / 20));
        if (alpha <= 8) return true;
        int ink = gui.animateOverlayMessageColor ? net.minecraft.util.Mth.hsvToArgb(left / 50, 0.7f, 0.6f, alpha) : alpha << 24 | 0xFFFFFF;
        int y = lineTop;
        for (var line : lines) {
            g.drawString(mc.font, line, middle - mc.font.width(line) / 2, y, ink, true);
            y += 10;
        }
        return true;
    }

    static void render(GuiGraphics g, Minecraft mc) {
        if (mc.player == null || mc.player.isSpectator()) return;
        if (PoolView.breath()) return; // the first look at land is only that
        if (KitSpotClient.on()) return; // choosing where a colony goes, neither is this
        Font font = Tidepool.font();
        int w = g.guiWidth(), h = g.guiHeight();
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(mc.player)) {
            // A Spawnling has no pack, abilities or goals yet: just its growth and DNA, and its diet.
            if (Touch.on()) bossBottom = CompassHud.render(g, font, mc, bossBottom);
            TidePoolHud.render(g, promptShown < 0 && !Toasts.levelShows());
            prompt(g, font, mc, w, h);
            return;
        }
        if (BattleHud.on()) { // the battle's own screen has the rest; the powers show only while one of them is still coming back
            if (cooling(mc)) strip(g, mc);
            prompt(g, font, mc, w, h);
            return;
        }
        if (ClientState.hud.impressId() < 0) bossBottom = CompassHud.render(g, font, mc, bossBottom); // what hangs from the top hangs under the strip
        calling(g, font, mc, w);
        boolean whole = Turns.wholeWidth(w); // a card has the middle and, on a small screen, the sides
        int under = whole ? 0 : roster(g, font, mc);
        if (!whole) try (Fine f = Fine.open(g)) {
            if (CivCorner.row(f, cornerFree(f, mc), under / f.unit + (packShown ? 0 : 3))) under += (int) Math.ceil((PACK_STEP + 2) * f.unit);
        }
        if (!whole && !RhythmClient.active()) tribe(g, font, mc, under); // a song has the top of the screen to itself
        dnaBar(g, mc);
        strip(g, mc);
        diet(g, mc, w, h);
        Befriending.render(g, font, mc, w, h, bossBottom);
        watchInstincts();
        if (!whole) goals(g, w, h);
        prompt(g, font, mc, w, h);
    }

    // ---- an empire is calling (Talks) ------------------------------------------------------------------------

    /** A call that waits: who it is, in their colour, and how to answer. It never opens by itself. The goals, the banner and the cards go under it. */
    static void calling(GuiGraphics g, Font font, Minecraft mc, int w) {
        var callers = ShipClient.callers();
        if (callers.isEmpty() || mc.screen != null || !Turns.may(dev.primordia.core.moment.Turn.CALL)) return;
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
    private static long promptShown = -1, promptSeen;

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
        if (promptShown < 0 || mc.level == null || Toasts.levelShows()) return;
        long time = mc.level.getGameTime();
        if (Turns.has(dev.primordia.core.moment.Turn.FOUNDING)) promptShown += Math.max(0, time - Math.max(promptSeen, promptShown)); // the card reaches down here on a small screen
        promptSeen = time;
        if (Turns.has(dev.primordia.core.moment.Turn.FOUNDING)) return;
        long age = time - promptShown;
        int life = dev.primordia.core.journal.InstinctPrompts.SHOW_TICKS;
        if (age < 0 || age >= life) { promptShown = -1; return; }
        float alpha = Math.min(1f, Math.min(age, life - age) / 8f);
        if (alpha <= 0.05f) return;
        Font body = Tidepool.font();
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        try (Fine f = Fine.open(g)) {
            f.alpha(alpha);
            // Each key in it is drawn as a key; the colon that parted it from the words in the old plain line goes.
            java.util.List<Component> bits = new java.util.ArrayList<>();
            for (Component c : promptText.toFlatList()) bits.add(c);
            double wide = 0;
            for (int pass = 0; pass < 2; pass++) {
                double x = f.w / 2 - wide / 2, y = overLine(h - 86) / f.unit;
                boolean after = false;
                for (Component c : bits) {
                    if (c.getContents() instanceof net.minecraft.network.chat.contents.KeybindContents) {
                        String k = c.getString();
                        if (pass == 1) f.key(k, x, y - 1.5, false);
                        x += Fine.keyWide(k) + 4;
                        after = true;
                        continue;
                    }
                    String s = c.getString();
                    if (after) s = s.replaceFirst("^:?\\s+", "");
                    after = false;
                    if (pass == 1) f.say(Component.literal(s), x, y, Fine.NEWS, 0);
                    x += body.width(s) + (s.endsWith(" ") ? 1 : 0);
                }
                if (pass == 0) wide = x - f.w / 2;
            }
        }
        g.pose().popPose();
    }

    /** On a battlefield the battle is the goal, and chores wait. */
    private static boolean battling() {
        var level = Minecraft.getInstance().level;
        return level != null && dev.primordia.neoforge.civ.field.FieldLevel.is(level.dimension());
    }

    /** Before hatching: only the goals, a Nest before dark and the next step to it, with what is left of the day between them. */
    static void renderUnhatched(GuiGraphics g, Minecraft mc) {
        if (mc.player.isSpectator()) return;
        if (Touch.on() && !battling()) bossBottom = CompassHud.render(g, Tidepool.font(), mc, bossBottom);
        var list = ClientState.hud.goals();
        if (list.isEmpty() || battling() || covered(mc)) return;
        boolean home = mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
        goalsAside(g, ClientState.hud.stage(), list.get(0), home ? dev.primordia.core.moment.Watch.dayLeft(mc.level.getDayTime()) : 0);
    }

    /** The creature HUD replaces the vanilla XP bar with its DNA strand, and a Spawnling's with its growth. */
    static boolean hidesXpBar(Minecraft mc) {
        return mc.player != null && ClientForms.self().isPresent();
    }

    // ---- pack roster ---------------------------------------------------------------------------------------

    /** Fine pixels from one member of the pack to the next, and how long their bars are. */
    private static final int PACK_STEP = 24, PACK_BAR = 34;
    private static boolean packShown;

    /** How far right your companions reach this frame, in {@link Fine} pixels; 0 with none on the screen. */
    public static double packRight(Fine f) {
        if (!packShown) return 0;
        int most = PACK_BAR + 14;
        for (var m : ClientState.hud.pack()) most = Math.max(most, 5 + Tidepool.font().width(Tidepool.fit(Tidepool.font(), m.name(), 70)));
        return 6 + 16 + most;
    }

    /**
     * The pack down the left edge in the thin style: a face in its ring, the name, one health line and the order it follows. Far members
     * are faint, and one that has fainted pulses and counts down. A free place shows nothing.
     */
    static int roster(GuiGraphics g, Font font, Minecraft mc) {
        var pack = ClientState.hud.pack();
        if (pack.isEmpty()) return ROSTER_Y;
        packShown = true;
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
        if (entity instanceof CreatureEntity c && c.genome().isPresent()) f.medal(FaceStills.Who.of(TroopLooks.of(c).face()), x, y, false);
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

    /** The DNA level last drawn, to spot a level-up (-1 before the first draw). */
    private static int shownLevel = -1;

    /**
     * The DNA strand in the XP bar's place: it lights up toward the next level and winds on a little as it fills. What was just gained shines before it
     * settles, and a new level lights the whole strand once. Left of the hotbar are your own face, your level and the DNA you can spend.
     */
    static void dnaBar(GuiGraphics g, Minecraft mc) {
        int lv = ClientState.shownLevel();
        double frac = ClientState.levelProgress();
        if (shownLevel >= 0 && lv > shownLevel) { // a new level: the strand starts again from dark, with a glow
            HudAnim.reset("dna");
            HudAnim.of("dna", frac).flash(net.minecraft.Util.getMillis());
        }
        shownLevel = lv;
        Eased dna = HudAnim.of("dna", frac);
        g.pose().pushPose();
        g.pose().translate(0, 0, 200); // over the hotbar layer's depth
        try (Fine f = Fine.open(g)) {
            double left = f.w / 2 - 91 / f.unit, y = f.h - 26.25 / f.unit - 3.75; // its middle between the hearts and the hotbar
            int all = (int) Math.round(182 / f.unit * 2), lit = share(all, dna.shown()), trail = share(all, dna.trail()), turn = (int) Math.round(dna.shown() * 120);
            f.strand("on", left, y, 0, lit, turn);
            f.strand("off", left, y, lit, all, turn);
            if (trail > lit) {
                f.alpha(0.8);
                f.strand("glow", left, y, lit, trail, turn);
            }
            double glow = HudAnim.glow(dna);
            if (glow > 0) {
                f.alpha(glow);
                f.strand("glow", left, y, 0, all, turn);
            }
            f.alpha(1);
            for (double x : new double[]{left - 0.5, left + all / 2.0}) f.box(x, y + 1.5, 0.5, 4.5, 0xFF140D0B); // its ends

            CivCorner.corner(f, cornerFree(f, mc));
            you(f, mc, Tidepool.tr("hud.level", lv), String.valueOf(lv), 0xFFFFFAEA);
        }
        g.pose().popPose();
    }

    /** Where your own face stands, left of the hotbar; or would, when your whole body isn't over it ({@link BodyHud}) with its face. */
    private static double youLeft(Fine f, Minecraft mc) {
        boolean offhandLeft = !mc.player.getOffhandItem().isEmpty() && mc.player.getMainArm() == HumanoidArm.RIGHT;
        return f.w / 2 - 91 / f.unit - (offhandLeft ? 29 / f.unit : 0) - (BodyHud.on() ? 4 : 8 + Fine.MEDAL);
    }

    /** How far right the bottom left corner is free: up to the DNA and the level's bare number. */
    private static double cornerFree(Fine f, Minecraft mc) {
        Font font = Tidepool.font();
        return youLeft(f, mc) - 4 - Math.max(font.width(Tidepool.number(ClientState.dna())) + 9, font.width(String.valueOf(ClientState.shownLevel())));
    }

    /** Left of the hotbar: your own face, with your level or size over the DNA you can spend. {@code brief} is for where the words don't fit. */
    static void you(Fine f, Minecraft mc, String words, String brief, int colour) {
        double x = youLeft(f, mc), taken = CivCorner.right(cornerFree(f, mc));
        if (!BodyHud.on()) ClientForms.self().ifPresent(s -> f.medal(FaceStills.Who.of(s.genome), x, f.h - 21, false));
        String count = Tidepool.number(ClientState.dna());
        f.say(Component.literal(Tidepool.font().width(words) > x - 6 - taken ? brief : words), x - 4, f.h - 23, colour, 1); // half a splitscreen has no room for words
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        double at = x - 4 - Tidepool.font().width(count) - 9, hop = PoolJoys.hop(partial);
        f.say(Component.literal(count), x - 4, f.h - 12 - hop, 0xFF9FF5E4, 1);
        f.icon("dna", at, f.h - 11.5 - hop);
        PoolJoys.flying(f, at, f.h - 11.5, partial);
    }

    private static int share(int all, double of) {
        return (int) Math.round(all * Math.clamp(of, 0, 1));
    }

    /** Whether a screen lies over the HUD: any but the chat, which leaves the top free. */
    public static boolean covered(Minecraft mc) {
        return mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen);
    }

    // ---- goal line -----------------------------------------------------------------------------------------

    /**
     * The goals down the right edge: the stage's own with a thin line of how far it is, pinned so the point of it all stays in view, then the
     * next chore. They step aside for a befriending, a ship's key hints, the recap of a stage, a performance and any open screen.
     * The other goals and the daily instincts are in the journal; a finished instinct shows here for a moment.
     */
    static void goals(GuiGraphics g, int w, int h) {
        if (battling() || covered(Minecraft.getInstance()) || RhythmClient.active()) return;
        var list = ClientState.hud.goals();
        if (ClientState.hud.impressId() < 0 && !ShipPowerClient.showsKeys() && !RecapCard.showing() && Toasts.dangerBottom() == 0) {
            if (!Turns.spaceGoalsWait()) goalsAside(g, ClientState.hud.stage(), list.isEmpty() ? null : list.get(0));
            waiting(g);
        }
    }

    /** From one picture of the news that waits to the next, the most of them, and how long a new one is only its pop-up. */
    private static final int WAIT_STEP = 22, WAIT_MOST = 3;
    private static final long WAIT_AFTER = 4500;

    /** Wars, sieges, losses and offers you haven't read, each a small picture down the right edge under the goals, and the key that opens them. */
    private static void waiting(GuiGraphics g) {
        long now = net.minecraft.Util.getMillis();
        var all = ClientNews.waiting().stream().filter(n -> now - n.at() > WAIT_AFTER).toList();
        if (all.isEmpty()) return;
        try (Fine f = Fine.open(g)) {
            double right = f.w - 6, y = Math.max(goalsBottom, asideTop()) / f.unit + 4;
            int most = f.h < 260 ? WAIT_MOST - 1 : WAIT_MOST;
            for (var n : all.subList(Math.max(0, all.size() - most), all.size())) {
                double x = right - Fine.MEDAL - 1;
                f.alpha(Math.min(1, (now - n.at() - WAIT_AFTER) / 400.0));
                f.box(x + 3.5, y + 3.5, 11, 11, n.kind().bad ? 0xB45C2C26 : 0x78140D0B);
                f.icon(n.kind().icon, x + 5.5, y + 5.5);
                if (n.kind().bad) f.sprite("ring_them", x, y - 2.5, 38, 45);
                else f.sprite("ring_us", x, y, 38, 40);
                y += WAIT_STEP;
            }
            f.alpha(1);
            String cap = key(PlayerFormClient.JOURNAL);
            double words = right;
            if (!cap.isEmpty()) {
                f.key(cap, right - Fine.keyWide(cap) - 1, y, false);
                words -= Fine.keyWide(cap) + 5;
            }
            f.say(Component.literal(Tidepool.tr("hud.to_read", all.size())), words, y + 1.5, 0xFFD5DDD3, 1);
            goalsBottom = (int) Math.ceil((y + 14) * f.unit);
        }
    }

    /** Where the pop-ups down the right edge start: under the goals. */
    public static int popUpTop() { return Math.max(goalsBottom, asideTop()); }

    /** Where the right edge is free: under Minecraft's own effect icons and the toasts, which hang in that corner too. */
    private static int asideTop() {
        Minecraft mc = Minecraft.getInstance();
        int y = 6;
        for (var effect : mc.player.getActiveEffects()) // one row for the good, one for the bad
            if (effect.showIcon()) y = Math.max(y, effect.getEffect().value().isBeneficial() ? 30 : 56);
        return Math.max(y, mc.getToasts().occupiedSlots.length() * 32 + 4);
    }

    private static void goalsAside(GuiGraphics g, @org.jetbrains.annotations.Nullable HudStatePayload.Goal stage, @org.jetbrains.annotations.Nullable HudStatePayload.Goal next) {
        goalsAside(g, stage, next, 0);
    }

    /** @param day what is left of the day, 1 to 0, as a thin line under the stage's goal; 0 for none */
    private static void goalsAside(GuiGraphics g, @org.jetbrains.annotations.Nullable HudStatePayload.Goal stage, @org.jetbrains.annotations.Nullable HudStatePayload.Goal next, double day) {
        int w = g.guiWidth(), y = asideTop(), room = Math.min(GOALS_W, w - 2 * ROSTER_X - TRIBE_W - 14);
        if (bossBottom > 0) { // beside what hangs from the top, or under it where the screen is too narrow for both
            if (w / 2 - 110 >= 110) room = Math.min(room, w / 2 - 110);
            else y = Math.max(y, bossBottom + 4);
        }
        try (Fine f = Fine.open(g)) {
            double at = y / f.unit;
            int wide = (int) (room / f.unit);
            if (stage != null && !stage.text().isEmpty()) {
                at = goal(f, stage, at, wide, 0xFFFFFAEA);
                if (stage.need() > 0) {
                    f.bar(3, f.w - 6 - 80, at, 80, Fine.GOLD, counted(stage).shown());
                    at += 7;
                } else if (day > 0) {
                    f.bar(3, f.w - 6 - 80, at, 80, Fine.GOLD, day);
                    at += 7;
                }
            }
            if (next != null) {
                if (next.need() > 0) counted(next);
                at = goal(f, next, at, wide, 0xFFD5DDD3);
            }
            goalsBottom = (int) Math.ceil(at * f.unit);
        }
    }

    /** One goal in up to two lines ending at the edge, its count in gold after the last; returns where the next thing goes. */
    private static double goal(Fine f, HudStatePayload.Goal goal, double y, int room, int colour) {
        Font font = Tidepool.font();
        boolean told = goal.need() <= 0 || goal.text().contains("(" + goal.have() + "/" + goal.need() + ")"); // some goals have their count in their words
        String count = told ? "" : Tidepool.tr("of", Tidepool.number(Math.min(goal.have(), goal.need())), Tidepool.number(goal.need()));
        int tail = told ? 0 : font.width(count) + 5;
        String[] lines = wrap2(font, goal.text(), room - tail);
        double right = f.w - 6;
        boolean two = !lines[1].isEmpty();
        if (two) {
            f.say(Component.literal(lines[0]), right, y, colour, 1);
            y += 10;
        }
        if (!told) f.say(Component.literal(count), right, y, 0xFFFFE7A3, 1);
        f.say(Component.literal(lines[two ? 1 : 0]), right - tail, y, colour, 1);
        return y + 12;
    }

    /** One animated count per goal. */
    private static Eased counted(HudStatePayload.Goal goal) {
        return HudAnim.of("goal:" + goal.text(), Math.min(1, goal.have() / (double) goal.need()));
    }

    // ---- a finished instinct -------------------------------------------------------------------------------

    private static java.util.Set<String> instinctsDone;

    /** Watches today's instincts and says so in a pop-up when one completes. */
    static void watchInstincts() {
        java.util.Set<String> done = new java.util.HashSet<>();
        for (var i : ClientState.hud.today()) if (i.need() > 0 && i.have() >= i.need()) done.add(i.text());
        if (instinctsDone != null) for (String t : done) if (!instinctsDone.contains(t))
            Toasts.say("instinct_done", Component.translatable("primordia.ui.hud.instinct_done"), Component.literal(t), net.minecraft.world.item.ItemStack.EMPTY);
        instinctsDone = done;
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
        if (Toasts.dangerBottom() > y && Toasts.dangerLeft() < x + headW) y = Toasts.dangerBottom() + 2; // a danger reaches this far on a narrow screen
        String order = t.order().equals("work") ? "" : Tidepool.tr("hud.order." + t.order());
        if (!t.goods().isEmpty()) { // a town's stores are in the corner at the bottom (CivCorner), and here is only what passes
            try (Fine f = Fine.open(g)) {
                double at = y / f.unit + 3;
                for (String line : new String[]{t.raid(), order}) if (!line.isEmpty()) {
                    f.say(Component.literal(line), 6, at, line.equals(order) ? Fine.NEWS : Fine.THEM_TEXT, 0);
                    at += 12;
                }
            }
            return;
        }
        // A tribe's strip is laced hide; a raid lays the ember rim over the header.
        Tidepool.hudPanel(g, "camp", x, y, headW, 13);
        if (!t.raid().isEmpty()) Tidepool.hudAlert(g, x, y, headW, 13);
        Tidepool.icon(g, "heart_social", x + 4, y + 2);
        g.drawString(font, Tidepool.tr("hud.tribe", t.population(), t.cap()), x + 15, y + 3, Tidepool.SAND, false);
        int days = t.food() / Math.max(1, dev.primordia.core.tribe.TribeRules.upkeep(t.population())); // what it means, not the count
        String food = days == 0 ? Tidepool.tr("hud.tribe_food_none") : days == 1 ? Tidepool.tr("hud.tribe_food_one") : Tidepool.tr("hud.tribe_food", days);
        Tidepool.right(g, font, food, x + headW - 3, y + 3, t.starving() ? Tidepool.BAD_LIGHT : Tidepool.TEXT, false);
        Tidepool.icon(g, "food", x + headW - 3 - font.width(food) - 11, y + 2);
        if (!order.isEmpty()) // the Bone Whistle's order, shown only when it isn't plain work
            Tidepool.right(g, font, order, x + headW - 3 - font.width(food) - 16, y + 3, Tidepool.COMBAT, false);
        y += 15;
        if (!t.raid().isEmpty()) {
            int w = font.width(t.raid()) + 8;
            Tidepool.hudPanel(g, "camp", x, y, w, 13);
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
                CreaturePortrait.draw(g, TroopLooks.of(c).face(), mx + 4, y + 4, mx + 20, y + 20, CreaturePortrait.FRONT, 10, false,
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

    // ---- stance and ability strip --------------------------------------------------------------------------

    /** Whether any ability isn't ready yet. */
    private static boolean cooling(Minecraft mc) {
        long now = mc.level.getGameTime();
        Set<String> has = PlayerFormClient.selfAbilities();
        for (int i = 0; i < PlayerFormClient.ABILITY.length; i++) {
            ActiveAbility a = ActiveAbility.slot(i, has).orElse(null);
            if (a != null && a.availableWith(has) && a.cooldownLeft(PlayerFormClient.lastUsed[i], now) > 0) return true;
        }
        return now < PlayerFormClient.heavyUsed + PlayerFormClient.heavyTicks || ShotClient.on();
    }

    /** What stands right of the hotbar: a picture with its key, how much of its wait is left (0 to 1) and the seconds, and its pips (-1 for none).
     *  {@code says} is what it is called, for a phone's button; {@code name} the same while the HUD teaches it, else nothing. */
    record Power(String glyph, KeyMapping of, double left, int seconds, boolean usable, boolean lit, int pips, String name, String says) {
        String key() { return Hud.key(of); }
    }

    /** Fine pixels from one of them to the next, at most and at least, and from one row of them to the one above. */
    private static final double POWER_STEP = 25, POWER_LEAST = 22.5, POWER_ROW = 33;

    /**
     * The stance in a round ring, then a thin square for each ability you have (one your body lacks isn't there), or for each display in the
     * social stance. Where they don't fit beside the hotbar they stand closer, then in a second row above.
     */
    static void strip(GuiGraphics g, Minecraft mc) {
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        boolean social = ClientState.socialStance;
        strip(g, mc, social ? displays(mc, now) : abilities(now), social ? "stance_social" : "stance_combat");
    }

    /** {@code stance}: the picture in the ring before them, or null for no ring. */
    static void strip(GuiGraphics g, Minecraft mc, java.util.List<Power> all, @org.jetbrains.annotations.Nullable String stance) {
        if (PhoneBridge.connected()) return; // its own buttons stand there, and tell the same (PhoneButtons)
        long now = mc.level.getGameTime();
        int ring = stance == null ? 0 : 1;
        boolean aside = !mc.player.getOffhandItem().isEmpty() && mc.player.getMainArm() == HumanoidArm.LEFT || mc.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR;
        try (Fine f = Fine.open(g)) {
            double left = Math.round(f.w / 2 + (91 + 7 + (aside ? 23 : 0)) / f.unit), room = f.w - 3 - left, top = f.h - 29;
            int n = all.size() + ring, row = Math.max(2, (int) Math.floor((room + 3) / POWER_LEAST));
            double step = Math.min(POWER_STEP, Math.max(POWER_LEAST, (room + 3) / Math.min(n, row)));
            if (ring > 0) {
                f.sprite("ring_us", left, top + 1, 38, 40);
                f.box(left + 2.5, top + 3.5, 12, 12, 0x78140D0B);
                Tidepool.glyph(g, stance, (int) left + 1, (int) Math.round(top) + 2);
                cap(f, key(PlayerFormClient.STANCE), left + 8.5, top + 16);
            }
            for (int i = 0; i < all.size(); i++) power(f, all.get(i), left + (i + ring) % row * step, top - (i + ring) / row * POWER_ROW, now);
        }
    }

    private static void power(Fine f, Power p, double x, double y, long now) {
        int px = (int) Math.round(x), py = (int) Math.round(y);
        f.box(px + 1, py + 1, Fine.FRAME - 2, Fine.FRAME - 2, 0x78140D0B);
        f.alpha(p.usable ? 1 : 0.4);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        Tidepool.glyph(f.g, p.glyph, px + 2, py + 2);
        if (p.left > 0) Tidepool.sweep(f.g, px + 1, py + 1, Fine.FRAME - 2, Math.min(1, p.left), 0xBE140D0B);
        f.alpha(p.usable ? 1 : 0.6);
        f.frame(p.lit ? "on" : "", px, py);
        if (p.lit) { // the one asked for beats softly
            f.alpha(0.5 + 0.5 * Math.sin(now * 0.4));
            f.frame("hot", px, py);
        }
        f.alpha(1);
        if (p.seconds > 0) f.say(Component.literal(String.valueOf(p.seconds)), px + Fine.FRAME / 2.0 + 0.5, py + 6, 0xFFFFE7A3, 0.5);
        if (p.pips >= 0) f.pips(p.pips, SocialRules.MAX_POWER, Fine.GOLD, px + (Fine.FRAME - SocialRules.MAX_POWER * 5) / 2.0 + 0.5, py - 5);
        cap(f, p.key(), px + Fine.FRAME / 2.0, py + 17);
        if (!p.name.isEmpty()) f.say(Component.literal(p.name), Math.min(px + Fine.FRAME / 2.0, f.w - 3 - Tidepool.font().width(p.name) / 2.0), py - (p.pips >= 0 ? 16 : 11), 0xFFFFFAEA, 0.5);
    }

    /** A key with its middle at x; nothing for one with no name to show. */
    private static void cap(Fine f, String key, double x, double y) {
        if (!key.isEmpty()) f.key(key, x - Fine.keyWide(key) / 2.0 - 0.5, y, false);
    }

    static java.util.List<Power> displays(Minecraft mc, long now) {
        var out = new java.util.ArrayList<Power>();
        var form = ClientForms.self().orElse(null);
        if (form == null) return out;
        var powers = SocialRules.powers(form.genome, PartDataLoader.INSTANCE);
        Display wished = wishedDisplay(mc).orElse(null); // the wish names its key (onboarding step 2)
        for (Display d : Display.values()) {
            int power = powers.get(d);
            long left = Math.max(0, SocialRules.DISPLAY_COOLDOWN_TICKS - (now - PlayerFormClient.lastDisplay[d.ordinal()]));
            out.add(new Power("display_" + d.name().toLowerCase(java.util.Locale.ROOT), PlayerFormClient.ABILITY[d.ordinal()], left / (double) SocialRules.DISPLAY_COOLDOWN_TICKS, 0,
                    power > 0, d == wished, power > 0 ? power : -1, KeyLearning.showing(4 + d.ordinal(), now) ? d.displayName : "", d.displayName));
        }
        return out;
    }

    static java.util.List<Power> abilities(long now) {
        var out = new java.util.ArrayList<Power>();
        Set<String> has = PlayerFormClient.selfAbilities();
        for (int i = 0; i < PlayerFormClient.ABILITY.length; i++) {
            ActiveAbility a = ActiveAbility.slot(i, has).orElse(null);
            if (a == null || !a.availableWith(has)) continue;
            boolean runsHot = i == ShotClient.KEY && ShotClient.mine() != null; // a shot heats up instead
            int left = runsHot ? ShotClient.strain.left(now) : a.cooldownLeft(PlayerFormClient.lastUsed[i], now);
            out.add(new Power(StatusScreen.glyph(i, has), PlayerFormClient.ABILITY[i], left / (double) Math.max(1, runsHot ? ShotClient.strain.coolTicks() : a.cooldownTicks), (left + 19) / 20,
                    true, i == ShotClient.KEY && ShotClient.on(), -1, KeyLearning.showing(i, now) ? a.displayName : "", a.displayName));
        }
        var self = ClientForms.self().orElse(null);
        if (self != null && PlayerFormClient.hasHeavy(self.genome)) { // the Heavy key (plan C3), only for a body with a heavy part move
            int wait = PlayerFormClient.heavyTicks, left = (int) Math.max(0, PlayerFormClient.heavyUsed + wait - now);
            out.add(new Power("ability_heavy", PlayerFormClient.HEAVY, left / (double) wait, (left + 19) / 20, true, false, -1, "", ""));
        }
        var move = ApexMoveClient.ready();
        if (move != null && ApexMoveClient.mine.unlocked()) {
            int left = ApexMoveClient.restLeft(now);
            out.add(new Power(ApexMoveClient.glyph(move), PlayerFormClient.APEX_MOVE, Math.min(1, left / (double) move.rests()), (left + 19) / 20, true, ApexMoveClient.mine.busy(), -1, "", ApexMoveClient.name(move)));
        }
        var power = MobPowerClient.ready();
        if (power != null) {
            int left = MobPowerClient.restLeft(now);
            out.add(new Power(MobPowerClient.glyph(power), PlayerFormClient.MOB_POWER, Math.min(1, left / (double) power.rests), (left + 19) / 20, true, MobPowerClient.mine.busy(), -1, "", MobPowerClient.name(power)));
        }
        if (ClientState.style() != StageGoals.Style.NONE) out.add(new Power("ability_style", PlayerFormClient.STYLE_ABILITY, 0, 0, true, false, -1, "", ""));
        return out;
    }

    /** The display the creature you are impressing wishes for, if its wish is a display (not food). */
    static java.util.Optional<Display> wishedDisplay(Minecraft mc) {
        HudStatePayload hud = ClientState.hud;
        if (hud.impressId() < 0 || mc.level == null) return java.util.Optional.empty();
        if (!(mc.level.getEntity(hud.impressId()) instanceof CreatureEntity c)) return java.util.Optional.empty();
        return dev.primordia.neoforge.social.ImpressEncounter.displayOf(c.wishIcon());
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
        if (mc.gameMode == null || !mc.gameMode.canHurtPlayer() || BodyHud.on()) return; // the belly shows what it is filled with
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

    private static String key(KeyMapping k) {
        return PadKeys.cap(k);
    }
}
