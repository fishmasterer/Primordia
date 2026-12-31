package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.galaxy.deep.Backdrop;
import dev.primordia.core.voyage.fight.PeaceLayout;
import dev.primordia.core.voyage.Deals;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.GloamPeace;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * War or peace with the Gloam, hailed from anywhere ({@link GloamPeace}): your ship and your allies' before theirs, with their red sun behind.
 * Under them the same four facts for war and for peace, good ones green and bad ones red, so that neither looks like the right answer, then
 * what peace costs and the buttons. A narrow window has the same with shorter words.
 */
public class WarPeaceScreen extends Screen implements Busy {
    private static final int EDGE = PeaceLayout.EDGE, WHITE = PlaceScreen.WHITE, SOFT = PlaceScreen.SOFT, GOLD = PlaceScreen.GOLD, GOOD = PlaceScreen.GOOD, BAD = PlaceScreen.BAD;
    private static final int ROW = 12, SAID = 0xFFFF9FB0, FRIEND = 0xFF7FE3D4;

    /** The galaxy map this was opened over, or null. */
    @Nullable private final GalaxyMapScreen map;
    /** The whole hail, when they were hailed at a star or a post of theirs: what else can be done with them there. */
    @Nullable private CompoundTag hail;
    private CompoundTag data;
    /** What they say now, by its key. */
    private String said;
    /** Whether the button that ends the peace was pressed once. */
    private boolean sure;
    private double w, h;
    /** Where the buttons begin, in fine pixels. */
    private double until;

    private record Ship(ShipLayout design, int colour) {}

    private List<Ship> ours = List.of(), theirs = List.of();
    private Optional<ShipLayout> mine = Optional.empty();

    public WarPeaceScreen(CompoundTag data, @Nullable CompoundTag hail, @Nullable GalaxyMapScreen map) {
        super(Component.literal(Tidepool.tr("voyage.peace.title")));
        this.map = map;
        this.hail = hail;
        read(data);
        said = peace() ? "peace" : "war";
    }

    /** Opens the hail, or shows what came of a button. */
    static void open(CompoundTag msg) {
        Minecraft mc = Minecraft.getInstance();
        CompoundTag gloam = msg.getCompound("Gloam"), hail = msg.contains("Planet") ? msg : null;
        if (mc.screen instanceof WarPeaceScreen s) s.refresh(gloam);
        else mc.setScreen(new WarPeaceScreen(gloam, hail, mc.screen instanceof GalaxyMapScreen m ? m : mc.screen instanceof HailScreen h ? h.map() : null));
    }

    private void refresh(CompoundTag next) {
        boolean was = peace();
        int price = data.getInt("Price");
        read(next);
        if (was != peace()) said = peace() ? "made" : "ended";
        else if (!was && data.getInt("Price") < price) said = "gift";
        sure = false;
        rebuildWidgets();
    }

    private void read(CompoundTag next) {
        data = next;
        ours = ships("Ours");
        theirs = ships("Theirs");
        mine = data.contains("Mine") ? ShipLayout.decode(data.getString("Mine")) : Optional.empty();
    }

    private List<Ship> ships(String key) {
        List<Ship> out = new ArrayList<>();
        for (Tag t : data.getList(key, Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) t;
            ShipLayout.decode(s.getString("Design")).ifPresent(l -> out.add(new Ship(l, 0xFF000000 | s.getInt("Colour"))));
        }
        return out;
    }

    private boolean peace() { return data.getBoolean("Peace"); }

    /** A window too narrow for the long words. */
    private boolean narrow() { return PeaceLayout.narrow(w); }

    private static String tr(String key, Object... args) { return Tidepool.tr("voyage.peace." + key, args); }

    /** The short words for a narrow window. */
    private String fit(String key, Object... args) { return tr(narrow() ? key + ".short" : key, args); }

    private void send(String act) { PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(GloamPeace.PLACE, act, "")); }

    // ---- where things are -------------------------------------------------------------------------------------

    private int lines() { return narrow() ? 3 : 2; }

    private double lineY() { return h - 10 - lines() * ROW; }

    private double tableY() { return lineY() - (narrow() ? 12 : 20) - 5 * ROW; }

    @Override
    protected void init() {
        font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        double x = w - EDGE, y = tableY() + 2;
        FinePress leave = addRenderableWidget(FinePress.word(tr("leave"), this::onClose).colour(WHITE));
        leave.at(x -= leave.wide(), y);
        if (hail != null) {
            FinePress talk = addRenderableWidget(FinePress.word(tr("talk"), () -> minecraft.setScreen(new HailScreen(hail, map))));
            talk.at(x - 14 - talk.wide(), y);
        }
        boolean today = data.getBoolean("Today"), lead = data.getBoolean("Lead"), paid = data.getInt("Reach") >= data.getInt("Price");
        FinePress go = peace() ? FinePress.gold(tr(sure ? "end_sure" : "end"), () -> {
            if (sure) send("war");
            else {
                sure = true;
                rebuildWidgets();
            }
        }) : FinePress.gold(tr("make"), () -> send("peace"));
        go.active = !today && lead && (peace() || paid);
        String why = today ? tr("today") : !lead ? tr("lead") : !peace() && !paid ? tr("no_money", Tidepool.money(data.getInt("Price"))) : "";
        if (!why.isEmpty()) go.setTooltip(Tooltip.create(Component.literal(why)));
        double by = h - 10 - 19;
        x = w - EDGE - go.wide();
        addRenderableWidget(go).at(x, by);
        FinePress stay = addRenderableWidget(FinePress.word(tr(peace() ? "keep" : "stay"), this::onClose).colour(WHITE));
        stay.at(x -= stay.wide() + PeaceLayout.GAP, by + 3);
        if (!peace() && data.getBoolean("Cheaper")) {
            FinePress give = FinePress.word(tr("give"), () -> send("gift"));
            give.active = !data.getString("Spare").isEmpty();
            give.setTooltip(Tooltip.create(Component.literal(give.active ? tr("give.tip", HailScreen.spiceName(dev.primordia.core.voyage.Spice.byId(data.getString("Spare")).orElseThrow()), Tidepool.number(Deals.GLOAM_LOT)) : tr("give.none"))));
            // In a narrow window it stands over the others, so the lines keep their room.
            addRenderableWidget(give);
            if (narrow()) give.at(w - EDGE - give.wide(), by - 13);
            else give.at(x -= give.wide() + PeaceLayout.GAP, by + 3);
        }
        until = x - 8;
    }

    @Override
    public void onClose() {
        if (map == null) {
            super.onClose();
            return;
        }
        minecraft.setScreen(map); // back over the galaxy, which asks for what has changed
        PacketDistributor.sendToServer(new VoyagePayloads.AskChart(0));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (super.keyPressed(key, scan, mods)) return true;
        if (!minecraft.options.keyInventory.matches(key, scan)) return false;
        onClose();
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void busy(Places to) {
        to.fine(0, 0, w, 44);
        to.fine(0, tableY() - 4, w, h - tableY() + 4);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Paint.make();
        try (Fine f = Fine.open(g)) {
            scene(f);
            words(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partial);
    }

    private void scene(Fine f) {
        double wide = Math.max(w, h);
        Paint.SKY.draw(f, w / 2, h / 2, wide, 0xFF8A7478);
        f.shade(0, 0, w, h, 0x70300408, true);
        double sun = h * 0.13;
        Paint.HALO.draw(f, w * 0.68, h * 0.29, sun * 5.2, 0xFFFFFFFF);
        Paint.SUN.draw(f, w * 0.68, h * 0.29, sun * 2, 0xFFFFFFFF);
        Paint.WORLD.draw(f, w * 0.18, h * 0.83, h * 0.66, 0xFFFFFFFF);
        // Those further off first; each later one lies over all of the earlier.
        double[][] friends = {{0.085, 0.36, 0.17, 104}, {0.305, 0.31, 0.135, 112}}, guards = {{0.574, 0.31, 0.12, -112}, {0.895, 0.34, 0.14, -100}};
        if (!peace()) for (int i = 0; i < Math.min(2, ours.size()); i++) ship(f, ours.get(i), friends[i], i);
        if (!peace()) for (int i = 0; i < Math.min(2, theirs.size() - 1); i++) ship(f, theirs.get(i + 1), guards[i], i + 3);
        mine.ifPresent(m -> ship(f, new Ship(m, ShipClient.speciesPaint(minecraft.player)), new double[]{0.25, 0.53, 0.25, 110}, 6));
        if (!theirs.isEmpty()) ship(f, theirs.get(0), new double[]{0.726, 0.49, 0.25, -110}, 7);
    }

    /** A ship at a share of the window across and down, so much of its width long, its nose so many degrees round; it rides a little up and down. */
    private void ship(Fine f, Ship s, double[] at, int n) {
        double ride = Math.sin(Util.getMillis() / 1700.0 + n * 1.9) * h * 0.006;
        ShipPreview.fly(f.g, s.design, at[0] * w, at[1] * h + ride, (float) (at[2] * w), (float) at[3], 17, (float) Math.sin(Util.getMillis() / 2300.0 + n) * 2, s.colour);
        f.g.flush();
        RenderSystem.clear(256, Minecraft.ON_OSX); // its depth, so that nothing drawn later is hidden behind it
        RenderSystem.enableBlend();
    }

    private void words(Fine f) {
        f.g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
        f.shade(0, tableY() - 30, w, h - tableY() + 30, 0xD8120B08, true);
        // The top: who they are, and the money.
        f.say(Tidepool.title(tr("title")), EDGE, 9, WHITE, 0);
        f.say(Component.literal(tr("who")), EDGE, 24, SOFT, 0);
        f.say(Component.literal(tr(peace() ? "now.peace" : "now.war")), EDGE, 36, peace() ? GOOD : BAD, 0);
        f.say(Tidepool.title(narrow() ? Tidepool.number(data.getInt("Money")) : Tidepool.money(data.getInt("Money"))), w - EDGE, 9, WHITE, 1);
        f.say(Component.literal(tr(data.getBoolean("Fund") ? "fund" : "purse")), w - EDGE, 24, SOFT, 1);
        // What they say.
        String line = "\"" + tr("say." + said) + "\"";
        double wide = font.width(line) + 10, mid = narrow() ? w / 2 : w * 0.65, top = narrow() ? 48 : h * 0.13;
        double x = Math.clamp(mid - wide / 2, EDGE, Math.max(EDGE, w - EDGE - wide));
        f.box(x, top, wide, 14, 0xA0160F0B);
        f.say(Component.literal(line), x + wide / 2, top + 3, SAID, 0.5);
        if (!peace() && !ours.isEmpty() && !narrow()) {
            double tag = font.width(tr("allies.tag")) + 8;
            f.box(w * 0.196 - tag / 2, h * 0.255 - 6, tag, 12, 0x96160F0B);
            f.say(Component.literal(tr("allies.tag")), w * 0.196, h * 0.255 - 4, FRIEND, 0.5);
        }
        table(f);
        lines(f);
    }

    private void table(Fine f) {
        int allies = data.getInt("Allies");
        double y = tableY(), war = PeaceLayout.war(w), calm = PeaceLayout.peace(w);
        f.box(EDGE - 4, y - 2, PeaceLayout.end(w) - EDGE + 4, 5 * ROW + 4, 0x90120B08);
        f.say(Component.literal(tr("war")), war, y, GOLD, 0);
        f.say(Component.literal(tr("peace")), calm, y, GOLD, 0);
        f.rule(peace() ? calm : war, y + 9, font.width(tr(peace() ? "peace" : "war"))); // the one you are in
        row(f, 1, "allies", allies == 0 ? fit("allies.none") : allies == 1 ? fit("allies.one") : fit("allies.war", allies), allies == 0 ? SOFT : GOOD, fit(allies == 0 ? "allies.nobody" : "allies.peace"), BAD, war, calm);
        row(f, 2, "stop", fit("stop.war", data.getInt("Wait")), BAD, fit("stop.peace"), GOOD, war, calm);
        row(f, 3, "tank", fit("tank.war"), BAD, fit("tank.peace"), GOOD, war, calm);
        row(f, 4, "others", fit("others.war"), GOOD, fit("others.peace", data.getInt("Cost")), BAD, war, calm);
    }

    private void row(Fine f, int n, String name, String war, int warColour, String calm, int calmColour, double warX, double calmX) {
        double y = tableY() + n * ROW;
        f.say(Component.literal(fit(name)), EDGE, y, SOFT, 0);
        f.say(Component.literal(war), warX, y, warColour, 0);
        f.say(Component.literal(calm), calmX, y, calmColour, 0);
    }

    private void lines(Fine f) {
        double y = lineY();
        List<String> said = new ArrayList<>();
        int colour = WHITE;
        if (peace()) {
            said.add(tr("line.peace"));
            said.add(tr(data.getBoolean("Today") ? "today" : "line.end"));
        } else {
            String head = tr("peace");
            f.say(Component.literal(head), EDGE, y, GOLD, 0);
            boolean paid = data.getInt("Reach") >= data.getInt("Price"), cheaper = data.getBoolean("Cheaper");
            String costs = narrow() || !cheaper ? tr("costs.short", Tidepool.number(data.getInt("Price"))) : tr("costs", Tidepool.number(data.getInt("Price")), Tidepool.number(Deals.GLOAM_LOT), Tidepool.number(Deals.GLOAM_LEAST));
            f.say(Component.literal(costs), EDGE + font.width(head) + 7, y, paid ? WHITE : BAD, 0);
            y += ROW;
            colour = SOFT;
            said.add(data.getBoolean("Today") ? tr("today") : narrow() && cheaper ? tr("cheaper.short") : tr("line.any_day"));
        }
        // As many lines as there is room for under one another.
        double last = h - 10;
        for (String s : said) {
            for (var part : font.getSplitter().splitLines(s, (int) Math.max(60, until - EDGE), net.minecraft.network.chat.Style.EMPTY)) {
                if (y + ROW > last + 1) return;
                f.say(Component.literal(part.getString().strip()), EDGE, y, colour, 0);
                y += ROW;
            }
            colour = SOFT;
        }
    }

    // ---- the painted things -----------------------------------------------------------------------------------

    /** Square pictures in the game's own dots, painted once: the dark, their sun with its light, and the world below. */
    private enum Paint {
        SKY(Backdrop.SIDE), HALO(64), SUN(48), WORLD(112);

        private final int side;
        @Nullable private ResourceLocation at;

        Paint(int side) { this.side = side; }

        private static boolean made;

        static void make() {
            if (made) return;
            made = true;
            int[] sky = Backdrop.face(3, 0);
            for (Paint p : values()) {
                DynamicTexture t = new DynamicTexture(p.side, p.side, false);
                NativeImage image = t.getPixels();
                for (int y = 0; y < p.side; y++) for (int x = 0; x < p.side; x++) {
                    int c = p == SKY ? sky[y * p.side + x] : p.dot((x + 0.5) / p.side * 2 - 1, (y + 0.5) / p.side * 2 - 1);
                    image.setPixelRGBA(x, y, c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255); // its own order: blue first
                }
                t.upload();
                p.at = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "war_peace/" + p.name().toLowerCase(java.util.Locale.ROOT));
                Minecraft.getInstance().getTextureManager().register(p.at, t);
            }
        }

        /** The colour of a dot, from -1 to 1 each way. */
        private int dot(double x, double y) {
            double r = Math.sqrt(x * x + y * y);
            if (this == HALO) {
                double k = Math.max(0, 1 - r);
                return (int) (Math.floor(k * k * 9) / 9 * 190) << 24 | 0xE8482C; // in steps, as the rest of the game's light is
            }
            if (r > 1) return 0;
            double z = Math.sqrt(1 - r * r);
            int i = (int) Math.floor((Math.atan2(x, z) + Math.PI) / Math.PI * 14), j = (int) (Math.acos(-y) / Math.PI * 14);
            boolean patch = SpaceDraw.patch(this == SUN ? 71 : 29, i, j);
            if (this == SUN) return 0xFF000000 | SpaceDraw.shade(patch ? 0xFFB066 : 0xFF6A38, 0.72 + 0.28 * z);
            // Lit by the sun, which is up and to the right.
            double light = Math.clamp(0.16 + 0.75 * (x * 0.62 - y * 0.55 + z * 0.12), 0.12, 0.8);
            return 0xFF000000 | SpaceDraw.shade(patch ? 0x7A5C6E : 0x3A3A66, Math.floor(light * 8) / 8 + 0.06);
        }

        /** Draws it so wide round a middle, in fine pixels. */
        void draw(Fine f, double cx, double cy, double wide, int tint) {
            var g = f.g;
            g.pose().pushPose();
            g.pose().translate(cx - wide / 2, cy - wide / 2, 0);
            g.pose().scale((float) (wide / side), (float) (wide / side), 1);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            g.setColor((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, 1);
            g.blit(java.util.Objects.requireNonNull(at), 0, 0, 0, 0, side, side, side, side);
            g.setColor(1, 1, 1, 1);
            g.pose().popPose();
        }
    }
}
