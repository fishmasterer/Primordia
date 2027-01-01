package dev.primordia.neoforge.client;

import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.tidepool.TidePoolLife;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.client.editor.PartThumbs;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.HudAnim;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.tidepool.PartOffers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The Spawnling's screen, in the thin style ({@link Fine}) and in the places the Creature stage has: one bar of growth over the
 * hotbar with its face, step and DNA to the left, its water powers to the right, and what it is on the way to eating by the
 * food. Moisture has the place of Minecraft's air bubbles ({@link HazardHud}), as a Spawnling never runs out of air.
 */
public final class TidePoolHud {
    private TidePoolHud() {}

    private static final int X = 6;

    /** {@code free}: nothing else has the line over the hotbar now, so the hints may stand there. */
    static void render(GuiGraphics g, boolean free) {
        var mc = Minecraft.getInstance();
        var s = ClientState.spawnling;
        int step = TidePoolRules.step(s.growth());
        boolean full = step >= TidePoolRules.STEPS;
        offer(g, s.offer());
        g.pose().pushPose();
        g.pose().translate(0, 0, 200); // over the hotbar layer's depth
        try (Fine f = Fine.open(g)) {
            growth(f, mc, step, full);
            if (free) hints(f, mc, full);
            MateMark.render(f, mc, mc.getTimer().getGameTimeDeltaPartialTick(false));
        }
        g.pose().popPose();
        if (mc.gameMode != null && mc.gameMode.canHurtPlayer() && !BodyHud.on()) Tidepool.icon(g, switch (new FoodLog(s.plant(), s.meat()).diet()) {
            case HERBIVORE -> "diet_plant";
            case CARNIVORE -> "diet_meat";
            default -> "diet_omni";
        }, g.guiWidth() / 2 + 91 + 2, g.guiHeight() - 39);
        var powers = powers(mc);
        if (!powers.isEmpty()) Hud.strip(g, mc, powers, null);
    }

    /** What to do next, in the middle over the hotbar: with DNA enough the key that calls a mate, and at full size the way out. */
    private static void hints(Fine f, Minecraft mc, boolean full) {
        if (mc.gui.overlayMessageTime > 0) return; // the action bar's line is there now
        double y = f.h - 86 / f.unit;
        if (ClientState.dna() >= TidePoolRules.MATE_CALL_DNA) {
            String key = PadKeys.cap(PlayerFormClient.STANCE);
            Component words = Component.literal(Tidepool.tr("hud.call_mate"));
            double x = Math.round(f.w / 2 - (Fine.keyWide(key) + 4 + Tidepool.font().width(words)) / 2.0);
            f.key(key, x, y - 1.5, false);
            f.say(words, x + Fine.keyWide(key) + 4, y, Fine.NEWS, 0);
            y -= 13;
        }
        if (full && mc.player.isInWater()) f.say(Component.literal(Tidepool.tr("hud.crawl")), f.w / 2, y, Fine.NEWS, 0.5);
    }

    /** Whether the card with two parts to choose from is open at the right edge, and where its upper edge is in fine pixels. */
    public static boolean choosing() { return pictures != null && !Touch.on(); }

    public static double cardTop(Fine f) { return f.h / 2 - 40; }

    /** Pictures of the two parts on the card; made when a card opens and let go when it closes. */
    /** How many parts there are to choose from now. */
    static int offered() { return SwimParts.offerAt(ClientState.spawnling.offer()).size(); }

    private static PartThumbs pictures;
    private static final int CARD = 126, ROW = 27;

    /**
     * The choice a growth step brings (PartOffers): both parts at the right edge, each with its picture, its key, its name and
     * what it does, until one of the two keys is pressed.
     */
    private static void offer(GuiGraphics g, int step) {
        var parts = SwimParts.offerAt(step);
        var self = ClientForms.self().orElse(null);
        if (parts.isEmpty() || self == null) {
            if (pictures != null) pictures.close();
            pictures = null;
            return;
        }
        if (pictures == null) pictures = new PartThumbs();
        pictures.frame(g, self.genome);
        if (Touch.on()) {
            tiles(g, parts, self.genome, step);
            return;
        }
        try (Fine f = Fine.open(g)) {
            double x = f.w - CARD - X, y = cardTop(f);
            f.say(Component.literal(Tidepool.tr("hud.offer")), x, y, Fine.NEWS, 0);
            y += 13;
            for (int i = 0; i < parts.size(); i++, y += ROW) {
                String id = parts.get(i), name = id.substring(id.indexOf(':') + 1);
                f.frame("", x, y);
                var def = PartDataLoader.INSTANCE.get(id).orElse(null);
                if (def != null) pictures.draw(g, def, self.genome, (int) Math.round(x + Fine.FRAME / 2.0), (int) Math.round(y + Fine.FRAME / 2.0), Fine.FRAME - 5);
                double tx = x + Fine.FRAME + 5;
                int key = f.key(PadKeys.named(PlayerFormClient.ABILITY[PartOffers.FIRST_KEY + i]), tx, y - 1, false);
                int room = (int) (f.w - X - tx);
                f.say(Component.literal(Tidepool.fit(Tidepool.font(), Progression.prettyPart(id), room - key - 4)), tx + key + 4, y + 1, 0xFFFFFFFF, 0);
                f.say(Component.literal(Tidepool.fit(Tidepool.font(), Tidepool.tr("hud.offer." + name), room)), tx, y + 12, 0xFFA8D8D0, 0);
            }
        }
    }

    /** Fine pixels: one part's tile on a phone, and the gap between two. */
    private static final int TILE = 122, TILE_H = 78, BETWEEN = 8, PICTURE = 46;
    /** Where the tiles were drawn last, as fractions of the picture, and when. */
    private static double[][] tiles = {};
    private static long tilesAt, takenAt;
    private static int tilesStep, takenStep;
    /** The tile a finger is on, or -1. */
    static int touched = -1;

    /** On a phone the choice is made by touching the part: two large tiles in the upper middle, clear of both thumbs. */
    private static void tiles(GuiGraphics g, java.util.List<String> parts, dev.primordia.core.genome.Genome body, int step) {
        try (Fine f = Fine.open(g)) {
            int n = parts.size();
            double x = Math.round(f.w / 2 - (n * TILE + (n - 1) * BETWEEN) / 2.0), y = Math.max(Math.round(Hud.cardTop() / f.unit) + 14, Math.ceil(f.h * 0.165)); // under the page's sign of a weak connection
            f.say(Component.literal(Tidepool.tr("hud.offer")), f.w / 2, y - 11, Fine.NEWS, 0.5);
            double[][] now = new double[n][];
            boolean gone = taken(step);
            f.alpha(gone ? 0.5 : 1);
            for (int i = 0; i < n; i++, x += TILE + BETWEEN) {
                String id = parts.get(i), name = id.substring(id.indexOf(':') + 1);
                boolean on = touched == i || gone;
                f.box(x + 1, y + 1, TILE - 2, TILE_H - 2, on ? 0xD0304A44 : 0xB0140D0B);
                var def = PartDataLoader.INSTANCE.get(id).orElse(null);
                if (def != null) pictures.draw(g, def, body, (int) Math.round(x + TILE / 2.0), (int) Math.round(y + 4 + PICTURE / 2.0), PICTURE);
                f.frame(on ? "hot" : "", x, y, TILE, TILE_H);
                f.say(Component.literal(Tidepool.fit(Tidepool.font(), Progression.prettyPart(id), TILE - 8)), x + TILE / 2.0, y + PICTURE + 7, 0xFFFFFFFF, 0.5);
                f.say(Component.literal(Tidepool.fit(Tidepool.font(), Tidepool.tr("hud.offer." + name), TILE - 8)), x + TILE / 2.0, y + PICTURE + 18, 0xFFA8D8D0, 0.5);
                now[i] = new double[] {x / f.w, y / f.h, TILE / f.w, TILE_H / f.h};
            }
            tiles = now;
            tilesAt = net.minecraft.Util.getMillis();
            tilesStep = step;
        }
    }

    /** The tiles to touch now, as fractions of the picture: none while they aren't on the screen. */
    static double[][] tiles() {
        return offered() == 0 || net.minecraft.Util.getMillis() - tilesAt > 1000 ? new double[0][] : tiles;
    }

    /** Fine pixels: the lower edge of the tiles while they are there, for the news at the right to stay under, or 0. */
    public static double tilesBottom(Fine f) {
        return offered() == 0 || tiles.length == 0 || net.minecraft.Util.getMillis() - tilesAt > 1000 ? 0 : (tiles[0][1] + tiles[0][3]) * f.h;
    }

    /** Which tile is at a place on the picture, or -1. */
    static int tileAt(double x, double y) {
        double[][] now = tiles();
        for (int i = 0; i < now.length; i++) if (x >= now[i][0] && y >= now[i][1] && x <= now[i][0] + now[i][2] && y <= now[i][1] + now[i][3]) return i;
        return -1;
    }

    /** The part of that tile is chosen. The server gives it; until it has, a second touch must not choose from the next pair. */
    static void take(int i) {
        if (taken(tilesStep)) return;
        takenStep = tilesStep;
        takenAt = net.minecraft.Util.getMillis();
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.UseAbilityPayload(PartOffers.FIRST_KEY + i));
    }

    private static boolean taken(int step) { return step == takenStep && net.minecraft.Util.getMillis() - takenAt < 2000; }

    /** One bar over the hotbar in five parts, one for each step, gold at full size; your face, the step and your DNA stand left of it. */
    private static void growth(Fine f, Minecraft mc, int step, boolean full) {
        double left = f.w / 2 - 91 / f.unit, y = f.h - 26.25 / f.unit - 3.25;
        int wide = (int) Math.round(182 / f.unit), n = TidePoolRules.STEPS;
        double share = full ? 1 : (step + TidePoolRules.stepProgress(ClientState.spawnling.growth())) / n;
        f.bar(9, left - 0.5, y, wide, full ? Fine.GOLD : Fine.YOU, HudAnim.of("pool:growth", share).shown());
        for (int i = 1; i < n; i++) f.box(left + Math.round(wide * 2.0 * i / n) / 2.0, y + 1, 0.5, 4, 0xD2140D0B);
        Hud.you(f, mc, Tidepool.tr(full ? "hud.grown" : "hud.growth", step, n), step + "/" + n, full ? Fine.NEWS : 0xFFFFFAEA);
    }

    /** When this client last used each water power (game time), by power ordinal; the server has the final say. */
    static final long[] waterUsed = {-100000, -100000};

    /** A Spawnling pressed ability key {@code i}: start the strip's recharge if the power is there and ready. */
    static void pressed(int i) {
        var mc = Minecraft.getInstance();
        var power = TidePoolLife.Power.onKey(i);
        var self = ClientForms.self().orElse(null);
        if (mc.level == null || power == null || self == null || !TidePoolLife.powers(self.genome).contains(power)) return;
        long now = mc.level.getGameTime();
        if (TidePoolLife.rechargeLeft(power, waterUsed[power.ordinal()], now) == 0 && mc.player != null && mc.player.isInWater()) waterUsed[power.ordinal()] = now;
    }

    /** Its zap and its ink, if it has them, right of the hotbar where a land body's abilities are. */
    static java.util.List<Hud.Power> powers(Minecraft mc) {
        var out = new java.util.ArrayList<Hud.Power>();
        var self = ClientForms.self().orElse(null);
        if (self == null || mc.level == null) return out;
        long now = mc.level.getGameTime();
        for (var p : TidePoolLife.powers(self.genome)) {
            int left = TidePoolLife.rechargeLeft(p, waterUsed[p.ordinal()], now);
            out.add(new Hud.Power(p == TidePoolLife.Power.INK ? "ability_acid" : "ability_sparks", PlayerFormClient.ABILITY[p.key], (double) left / p.recharge, (left + 19) / 20, true, false, -1, "", Tidepool.tr("phone." + p.name().toLowerCase(java.util.Locale.ROOT))));
        }
        return out;
    }
}
