package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.ValueSlider;
import dev.primordia.core.voyage.CargoLink;
import dev.primordia.core.voyage.PlanetTint;
import dev.primordia.core.voyage.Sanctuary;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.voyage.ColonyDesk;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * The pages behind a colony ({@link ColonySceneScreen}). One is its cargo link to another colony or home. The soldiers posted there and its vehicles have pages of their own ({@link ColonySoldiersScreen}, {@link ColonyVehiclesScreen}). One is the planet, shared by every team: its air, heat and water, and the rows of life
 * that hold its level. A Living planet has two more: the colours of its sky and
 * water, and whether it is the town's sanctuary and what lives there. Every button sends one act; the server checks it and sends the screen again.
 */
public class ColonyScreen extends Screen implements Busy {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 360, H = 226, TAB_W = 62, TAB_H = 18, CELL = 15, CELL_W = 21, CELLS = 7;
    private static final int GOOD = 0xFF8FE08A, WARN = 0xFFF2C14E, BAD = 0xFFFF8A6A;

    private CompoundTag data;
    static final int PLANET = 0, COLOURS = 1, SANCTUARY = 2, CARGO = 3;
    private static final String[] TABS = {"voyage.colony.tab_planet", "voyage.colony.tab_colours", "voyage.colony.tab_sanctuary", "voyage.colony.tab_cargo"};

    private int tab;
    /** Whether the button that gives the sanctuary up was pressed once. */
    private boolean sure;
    /** The colours on the sliders, not yet chosen; null until the tab is opened. */
    private PlanetTint tint;

    ColonyScreen(CompoundTag data, int tab) {
        super(Component.literal(Tidepool.tr("voyage.colony.title")));
        this.data = data;
        this.tab = tab;
    }

    /** From the server: opens the colony itself or what it could build, or brings the open page up to date. */
    public static void open(CompoundTag screen) {
        Minecraft mc = Minecraft.getInstance();
        if (screen.contains("Choices")) {
            if (mc.screen instanceof ColonyBuildScreen open) open.told(screen);
            else mc.setScreen(new ColonyBuildScreen(screen));
        } else if (ColonyPlaceScreen.take(screen)) return;
        else if (mc.screen instanceof ColonySceneScreen open) open.told(screen);
        else if (mc.screen instanceof ColonyScreen open) {
            open.data = screen;
            open.rebuildWidgets();
        } else mc.setScreen(new ColonySceneScreen(screen));
    }

    /** Back to the colony itself. */
    @Override
    public void onClose() { minecraft.setScreen(new ColonySceneScreen(data)); }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private TerraRules.Stage stage() {
        return TerraRules.Stage.of(data.getInt("Level"));
    }

    private void send(String act, String arg) {
        PacketDistributor.sendToServer(new ColonyDesk.Act(BlockPos.of(data.getLong("Pos")), act, arg));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int y = f.bottom() - 28;
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("colony_place.back")), b -> onClose())
                .bounds(f.x() + 12, y, 74, Tidepool.BUTTON_H).theme(T).build());
        if (!tabs().contains(tab)) tab = PLANET;
        if (tab == COLOURS) {
            colours(f, y);
            return;
        }
        if (tab == SANCTUARY) {
            sanctuary(f, y);
            return;
        }
        if (tab == PLANET) {
            var turret = TidepoolButton.tide(Component.literal(data.getInt("Turret") == 0 ? Tidepool.tr("voyage.colony.turret_up")
                    : Tidepool.tr("voyage.colony.turret", data.getInt("Turret"), Tidepool.tr("money.name"))), b -> send("turret", ""))
                    .bounds(f.right() - 12 - 170, y, 170, Tidepool.BUTTON_H).theme(T).build();
            turret.active = data.getInt("Turret") > 0;
            addRenderableWidget(turret);
            return;
        }
        if (tab == CARGO) {
            addRenderableWidget(TidepoolButton.tide(Component.literal("<"), b -> nextPlace(-1)).bounds(f.x() + 12, f.y() + LINK_Y, 18, Tidepool.BUTTON_H).theme(T).build());
            addRenderableWidget(TidepoolButton.tide(Component.literal(">"), b -> nextPlace(1)).bounds(f.right() - 12 - 18, f.y() + LINK_Y, 18, Tidepool.BUTTON_H).theme(T).build());
            boolean from = data.getCompound("Cargo").getBoolean("FromHome");
            addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr(from ? "voyage.colony.from_home_stop" : "voyage.colony.from_home")), b -> send("from_home", from ? "" : "on"))
                    .bounds(f.right() - 12 - 170, y, 170, Tidepool.BUTTON_H).theme(T).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                            Tidepool.tr("voyage.colony.from_home_tip", ColonyRules.HOME_CHESTS, data.getCompound("Cargo").getInt("HomeHold"))))).build());
            return;
        }
    }

    /** The tabs there are: the last two only where the server offers them. */
    private List<Integer> tabs() {
        List<Integer> out = new java.util.ArrayList<>(List.of(CARGO, PLANET));
        if (data.contains("Tint")) out.add(COLOURS);
        if (data.contains("Sanctuary")) out.add(SANCTUARY);
        return out;
    }

    /** Three sliders for the sky, the water and how strong both are, and a button that shows them to everyone there. */
    private void colours(Tidepool.Rect f, int buttons) {
        if (data.getString("TintNo").equals("SHARED")) return;
        if (tint == null) {
            int[] t = data.getIntArray("Tint");
            tint = t.length == 3 && t[2] > 0 ? new PlanetTint(t[0], t[1], t[2]) : PlanetTint.NONE;
        }
        int x = f.x() + 40, w = f.w() - 80, y = f.y() + 82;
        java.util.function.DoubleFunction<String> degrees = v -> String.valueOf(Math.round(v)), percent = v -> Math.round(v) + "%";
        addRenderableWidget(new ValueSlider(x, y, w, 16, Tidepool.tr("voyage.colony.tint_sky"), 0, 359, tint.sky(), degrees, v -> tint = new PlanetTint((int) Math.round(v), tint.water(), tint.strength())));
        addRenderableWidget(new ValueSlider(x, y + 26, w, 16, Tidepool.tr("voyage.colony.tint_water"), 0, 359, tint.water(), degrees, v -> tint = new PlanetTint(tint.sky(), (int) Math.round(v), tint.strength())));
        addRenderableWidget(new ValueSlider(x, y + 52, w, 16, Tidepool.tr("voyage.colony.tint_strength"), 0, 100, tint.strength(), percent, v -> tint = new PlanetTint(tint.sky(), tint.water(), (int) Math.round(v))).resetTo(0));
        var use = TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.colony.tint_use")), b -> send("tint", tint.encode()))
                .bounds(f.right() - 12 - 110, buttons, 110, Tidepool.BUTTON_H).theme(T).primary().build();
        use.active = data.getString("TintNo").isEmpty();
        addRenderableWidget(use);
    }

    private List<String> colours(GuiGraphics g, Tidepool.Rect f) {
        String no = data.getString("TintNo");
        if (no.equals("SHARED")) {
            line(g, Tidepool.tr("voyage.colony.tint_shared"), f.x() + 12, f.y() + 50, f.w() - 24, T.text());
            return List.of();
        }
        line(g, Tidepool.tr(no.isEmpty() ? "voyage.colony.tint_about" : "voyage.colony.tint_today"), f.x() + 12, f.y() + 50, f.w() - 24, T.text());
        int y = f.y() + 82;
        for (int i = 0; i < 2 && tint != null; i++) {
            g.fill(f.x() + 18, y + i * 26, f.x() + 34, y + i * 26 + 16, 0xFF12263E);
            g.fill(f.x() + 19, y + i * 26 + 1, f.x() + 33, y + i * 26 + 15, 0xFF000000 | PlanetTint.swatch(i == 0 ? tint.sky() : tint.water()));
        }
        return List.of();
    }

    // ---- cargo ------------------------------------------------------------------------------------------------

    private static final int LINK_Y = 104;

    /** Where the link can go: nowhere, home, then the town's other colonies. */
    private List<String> places() {
        List<String> out = new java.util.ArrayList<>(List.of("", CargoLink.HOME));
        for (Tag t : data.getCompound("Cargo").getList("Places", Tag.TAG_COMPOUND)) out.add(((CompoundTag) t).getString("Key"));
        return out;
    }

    private void nextPlace(int step) {
        List<String> all = places();
        send("link", all.get(Math.floorMod(Math.max(0, all.indexOf(data.getCompound("Cargo").getString("To"))) + step, all.size())));
    }

    private List<String> cargo(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        CompoundTag c = data.getCompound("Cargo");
        int x = f.x() + 12, w = f.w() - 24;
        line(g, Tidepool.tr("voyage.colony.cargo_about", ColonyRules.HOME_CHESTS), x, f.y() + 48, w, T.text());
        g.drawString(font, Tidepool.tr("voyage.colony.cargo_to"), x, f.y() + LINK_Y - 12, T.muted(), false);
        int at = places().indexOf(c.getString("To"));
        String to = at <= 0 ? Tidepool.tr("voyage.colony.cargo_nowhere") : at == 1 ? Tidepool.tr("voyage.colony.cargo_pad")
                : c.getList("Places", Tag.TAG_COMPOUND).getCompound(at - 2).getString("Name");
        Tidepool.centred(g, font, Tidepool.fit(font, to, w - 48), f.cx(), f.y() + LINK_Y + 6, at <= 0 ? T.text() : GOOD, false);
        int y = f.y() + LINK_Y + 28;
        y = line(g, Tidepool.tr("voyage.colony.cargo_packed", c.getInt("Packed"), c.getInt("Hold")), x, y, w, T.text()) + 1;
        y = line(g, Tidepool.tr("voyage.colony.cargo_carries", data.getInt("Carries"), CargoLink.LOAD), x, y, w, T.text()) + 1;
        if (c.getInt("Arrived") > 0) y = line(g, Tidepool.tr("voyage.colony.cargo_arrived", c.getInt("Arrived")), x, y, w, WARN) + 1;
        List<String> from = new java.util.ArrayList<>();
        for (Tag t : c.getList("From", Tag.TAG_STRING)) from.add(t.getAsString());
        if (!from.isEmpty()) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.colony.cargo_from", String.join(", ", from)), w), x, y, T.muted(), false);
            y += 11;
        }
        if (c.getBoolean("FromHome")) y = line(g, Tidepool.tr("voyage.colony.from_home_packed", c.getInt("HomePacked"), c.getInt("HomeHold")), x, y, w, GOOD) + 1;
        String made = Tidepool.tr("voyage.colony.kin", data.getInt("Kin")) + ", " + Tidepool.tr("voyage.colony.lots", data.getInt("Lots"), data.getInt("Waiting"), data.getInt("Store"));
        g.drawString(font, Tidepool.fit(font, made, w), x, y, T.muted(), false);
        if (data.contains("Mineral")) g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.colony.mineral_tip", ColonyRules.MINERAL, Component.translatable(data.getString("Mineral")).getString()), w), x, y + 11, T.muted(), false);
        return over(mx, my, x + 20, f.y() + LINK_Y, w - 40, Tidepool.BUTTON_H) ? worlds(c) : List.of();
    }

    /** What the worlds a link can join are good for and lack: this one's, then the others'. */
    private static List<String> worlds(CompoundTag cargo) {
        List<String> out = new java.util.ArrayList<>();
        List<CompoundTag> all = new java.util.ArrayList<>(List.of(cargo));
        for (Tag t : cargo.getList("Places", Tag.TAG_COMPOUND)) all.add((CompoundTag) t);
        for (CompoundTag t : all) if (!t.getString("World").isEmpty())
            out.add((t == cargo ? Tidepool.tr("voyage.colony.world_here") : t.getString("Name")) + ": " + Tidepool.tr("voyage.colony.world." + t.getString("World")));
        return out;
    }

    // ---- the sanctuary ----------------------------------------------------------------------------------------

    private static final int KIND_ROWS = 10, KIND_H = 11;

    /** One button: make this planet the sanctuary, or give it up, which asks once more. */
    private void sanctuary(Tidepool.Rect f, int buttons) {
        CompoundTag s = data.getCompound("Sanctuary");
        boolean here = s.getBoolean("Here");
        String label = Tidepool.tr(!here ? "voyage.sanctuary.declare" : sure ? "voyage.sanctuary.sure" : "voyage.sanctuary.end");
        var b = TidepoolButton.tide(Component.literal(label), x -> {
            if (here && !sure) {
                sure = true;
                rebuildWidgets();
                return;
            }
            sure = false;
            send(here ? "sanctuary_end" : "sanctuary", "");
        }).bounds(f.right() - 12 - 140, buttons, 140, Tidepool.BUTTON_H).theme(T);
        var made = here ? b.build() : b.primary().build();
        made.active = here ? s.getBoolean("Lead") : s.getString("No").isEmpty();
        addRenderableWidget(made);
    }

    private List<String> sanctuary(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        CompoundTag s = data.getCompound("Sanctuary");
        int x = f.x() + 12, w = f.w() - 24, y = f.y() + 48;
        if (!s.getBoolean("Here")) {
            y = line(g, Tidepool.tr("voyage.sanctuary.about"), x, y, w, T.text()) + 6;
            y = line(g, Tidepool.tr("voyage.sanctuary.gives", Sanctuary.MILESTONES.get(0), Sanctuary.MILESTONES.get(1), Sanctuary.MILESTONES.get(2)), x, y, w, T.text()) + 6;
            if (!s.getString("No").isEmpty()) line(g, Tidepool.tr("voyage.sanctuary.no." + s.getString("No"), s.getString("At")), x, y, w, WARN);
            return List.of();
        }
        ListTag kinds = s.getList("Kinds", Tag.TAG_COMPOUND);
        int n = kinds.size();
        int counted = s.getInt("Counted");
        boolean all = Sanctuary.tier(counted) == Sanctuary.MILESTONES.size();
        g.drawString(font, Tidepool.tr(all ? "voyage.sanctuary.count_all" : "voyage.sanctuary.count", counted, Sanctuary.next(counted)), x, y, T.head(), false);
        int pays = s.getInt("Pays");
        g.drawString(font, pays > 0 ? Tidepool.tr("voyage.sanctuary.pays", Tidepool.number(pays), Tidepool.tr("money.name")) : Tidepool.tr("voyage.sanctuary.pays_none"), x, y + 12, pays > 0 ? GOOD : T.muted(), false);
        y += 27;
        T.card(g, x, y, w, KIND_ROWS * KIND_H + 6);
        if (n == 0) {
            line(g, Tidepool.tr("voyage.sanctuary.empty"), x + 6, y + 5, w - 12, T.muted());
            return List.of();
        }
        List<String> tip = List.of();
        int half = w / 2, room = KIND_ROWS * 2;
        for (int i = 0; i < Math.min(n, room); i++) {
            int kx = x + 6 + i / KIND_ROWS * half, ky = y + 4 + i % KIND_ROWS * KIND_H;
            if (i == room - 1 && n > room) {
                g.drawString(font, Tidepool.tr("voyage.sanctuary.more", n - room + 1), kx, ky, T.muted(), false);
                break;
            }
            CompoundTag k = kinds.getCompound(i);
            g.drawString(font, Tidepool.fit(font, k.getString("Name"), half - 40), kx, ky, T.text(), false);
            Tidepool.right(g, font, String.valueOf(k.getInt("N")), kx + half - 14, ky, k.getInt("N") > 1 ? T.text() : T.muted(), false);
            if (over(mx, my, kx, ky - 1, half - 10, KIND_H)) tip = List.of(k.getString("Name"),
                    k.getString("From").isEmpty() ? Tidepool.tr("voyage.sanctuary.from_home", k.getInt("N")) : Tidepool.tr("voyage.sanctuary.from", k.getInt("N"), k.getString("From")),
                    Tidepool.tr("voyage.sanctuary.counts", Math.min(Sanctuary.FROM_ONE_WORLD, k.getInt("Of")), k.getInt("Of")));
        }
        return tip;
    }

    private Tidepool.Rect tab(int i) {
        Tidepool.Rect f = frame();
        // Each as wide as its word, with what is left of the row shared out between them.
        List<Integer> tabs = tabs();
        int words = 0, before = 0;
        for (int k = 0; k < tabs.size(); k++) {
            int w = Tidepool.font().width(Tidepool.tr(TABS[tabs.get(k)]));
            words += w;
            if (k < i) before += w;
        }
        int spare = Math.min(TAB_W - 30, Math.max(4, (f.w() - 24 - words - 2 * (tabs.size() - 1)) / tabs.size()));
        return new Tidepool.Rect(f.x() + 12 + before + i * (spare + 2), f.y() + 24, Tidepool.font().width(Tidepool.tr(TABS[tabs.get(i)])) + spare, TAB_H);
    }

    @Override
    public void busy(Places to) {
        for (int i = 0; i < tabs().size(); i++) to.gui(tab(i));
        to.gui(frame());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        List<Integer> tabs = tabs();
        for (int i = 0; i < tabs.size(); i++) {
            Tidepool.Rect r = tab(i);
            if (mx >= r.x() && mx < r.right() && my >= r.y() && my < r.bottom()) {
                turn(tabs.get(i));
                Tidepool.click();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    /** Turns to the cargo link's tab, for {@link DevShots}. */
    void showCargo() {
        turn(CARGO);
    }

    /** Where the link's name is, as shares of the window: what the worlds it joins are good for shows there ({@link LastLooks}). */
    double[] devLink() {
        Tidepool.Rect f = frame();
        return new double[]{f.cx() / (double) width, (f.y() + LINK_Y + Tidepool.BUTTON_H / 2.0) / height};
    }

    /** Turns to the sanctuary's tab, for {@link DevShots}. */
    void showSanctuary() {
        turn(SANCTUARY);
    }

    private void turn(int to) {
        tab = to;
        sure = false;
        rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("voyage.colony.title_at", data.getString("Planet")), f.cx(), f.y() + 4);
        List<Integer> tabs = tabs();
        for (int i = 0; i < tabs.size(); i++) {
            Tidepool.Rect r = tab(i);
            boolean on = tab == tabs.get(i);
            T.tab(g, r.x(), r.y(), r.w(), r.h(), on);
            Tidepool.centred(g, font, Tidepool.tr(TABS[tabs.get(i)]), r.cx(), r.y() + 5, on ? T.text() : T.muted(), false);
        }
        // Many tabs leave no room for it; the Planet tab shows the level anyway.
        String level = Tidepool.tr("voyage.colony.level", data.getInt("Level"), stage().title);
        if (tab(tabs.size() - 1).right() + 6 + font.width(level) <= f.right() - 12) Tidepool.right(g, font, level, f.right() - 12, f.y() + 29, T.head(), false);
        List<String> tip = switch (tab) {
            case COLOURS -> colours(g, f);
            case SANCTUARY -> sanctuary(g, f, mouseX, mouseY);
            case CARGO -> cargo(g, f, mouseX, mouseY);
            default -> planet(g, f, mouseX, mouseY);
        };
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        if (!tip.isEmpty()) T.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    private static boolean over(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int line(GuiGraphics g, String s, int x, int y, int w, int colour) {
        for (var l : font.split(Component.literal(s), w)) {
            g.drawString(font, l, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    // ---- the planet -------------------------------------------------------------------------------------------

    private List<String> planet(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        List<String> tip = List.of();
        int x = f.x() + 12, w = f.w() - 24, y = f.y() + 48;
        int[] gauges = data.getIntArray("Gauges");
        for (int i = 0; i < 3 && gauges.length == 3; i++) {
            int gw = (w - 16) / 3, gx = x + i * (gw + 8);
            g.drawString(font, Tidepool.tr(i == 0 ? "voyage.colony.air" : i == 1 ? "voyage.colony.heat" : "voyage.colony.water"), gx, y, T.text(), false);
            Tidepool.right(g, font, Tidepool.tr("voyage.colony.gauge", gauges[i]), gx + gw, y, T.muted(), false);
            gauge(g, gx, y + 11, gw, gauges[i]);
            if (over(mx, my, gx, y, gw, 22)) tip = List.of(Tidepool.tr("voyage.colony.gauge_tip"), Tidepool.tr(i == 2 ? "voyage.colony.gauge_tip3" : "voyage.colony.gauge_tip2"),
                    Tidepool.tr(gauges[i] < Climate.BEST ? i == 0 ? "voyage.colony.want_pump" : i == 1 ? "voyage.colony.want_heater" : "voyage.colony.want_water_pump"
                            : gauges[i] > Climate.BEST ? i == 0 ? "voyage.colony.want_vent" : i == 1 ? "voyage.colony.want_cooler" : "voyage.colony.want_drain" : "voyage.colony.want_none"));
        }
        y += 27;
        g.drawString(font, Tidepool.tr("voyage.colony.devices", data.getInt("Working"), Climate.MAX_DEVICES), x, y, T.text(), false);
        Tidepool.right(g, font, Tidepool.tr(data.getBoolean("HomeStar") ? "voyage.colony.colonies_home" : "voyage.colony.colonies", data.getInt("Colonies"), stage().colonies, stage().buildings), x + w, y, T.text(), false);
        y += 13;

        // The food web: a row for each level, a place in it for each kind of life.
        int head = 52, pw = (w - head) / FoodWeb.Row.PLACES;
        String[] kinds = {"small", "bush", "tree", "grazer", "grazer", "hunter"};
        for (int c = 0; c < kinds.length; c++) Tidepool.centred(g, font, Tidepool.tr("voyage.colony.place." + kinds[c]), x + head + c * pw + pw / 2, y, T.muted(), false);
        y += 11;
        ListTag rows = data.getList("Rows", Tag.TAG_COMPOUND);
        int filled = data.getInt("Filled"), rooted = data.getInt("Rooted");
        for (int r = 0; r < rows.size(); r++) {
            CompoundTag row = rows.getCompound(r);
            ListTag names = row.getList("Names", Tag.TAG_STRING);
            boolean full = r < Math.max(filled, rooted);
            T.card(g, x, y, w, 20);
            g.drawString(font, TerraRules.Stage.of(r + 1).title, x + 5, y + 6, full ? GOOD : T.muted(), false);
            for (int c = 0; c < names.size(); c++) {
                String name = names.getString(c);
                boolean kin = row.getInt("Helper") == c;
                String shown = kin ? Tidepool.tr("voyage.colony.your_kin") : name.isEmpty() ? "-" : name;
                int cx = x + head + c * pw;
                Tidepool.centred(g, font, Tidepool.fit(font, shown, pw - 3), cx + pw / 2, y + 6, kin || !name.isEmpty() ? T.text() : T.muted(), false);
                if (over(mx, my, cx, y, pw, 20)) tip = !name.isEmpty() && !kin ? List.of(name)
                        : List.of(Tidepool.tr(c < 3 ? "voyage.colony.needs_plant" : "voyage.colony.needs_herd", c < 3 ? FoodWeb.GROWING : FoodWeb.HERD));
            }
            y += 22;
        }
        y += 1;
        line(g, advice(data), x, y, w, data.getBoolean("Slipping") ? BAD : T.text());
        // Beside the button: what the sea and the fighting are doing to the place.
        String word = data.getBoolean("Flooded") ? Tidepool.tr("voyage.colony.flooded") : marked();
        if (!word.isEmpty()) line(g, word, f.x() + 94, f.bottom() - 27, f.right() - 12 - f.x() - 94, data.getBoolean("Flooded") ? BAD : WARN);
        return tip;
    }

    /** What fighting here did to the gauges at the last dawn, or "". */
    private String marked() {
        int[] by = data.getIntArray("Marked");
        List<String> said = new java.util.ArrayList<>();
        if (by.length == 3) {
            if (by[1] != 0) said.add(Tidepool.tr(by[1] > 0 ? "voyage.colony.marked_warmer" : "voyage.colony.marked_colder", Math.abs(by[1])));
            if (by[0] != 0) said.add(Tidepool.tr(by[0] > 0 ? "voyage.colony.marked_thicker" : "voyage.colony.marked_thinner", Math.abs(by[0])));
            if (by[2] != 0) said.add(Tidepool.tr(by[2] > 0 ? "voyage.colony.marked_wetter" : "voyage.colony.marked_drier", Math.abs(by[2])));
        }
        return said.isEmpty() ? "" : Tidepool.tr("voyage.colony.marked", String.join(", ", said));
    }

    /** The one thing to do next. */
    static String advice(CompoundTag data) {
        int level = data.getInt("Level"), climate = data.getInt("ClimateLevel"), rows = Math.max(data.getInt("Filled"), data.getInt("Rooted"));
        if (data.getBoolean("Slipping")) return Tidepool.tr("voyage.colony.say.slipping", TerraRules.Stage.of(rows + 1).title);
        int resting = data.getInt("Resting");
        if (resting > 0 && climate <= rows) return Tidepool.tr("voyage.colony.say.resting", TerraRules.Stage.of(resting).title);
        if (climate > rows && data.getBoolean("Steady")) return Tidepool.tr("voyage.colony.say.steady", TerraRules.Stage.of(rows + 1).title);
        if (climate > rows) return Tidepool.tr("voyage.colony.say.fill", TerraRules.Stage.of(rows + 1).title, Math.max(0, Climate.GRACE - data.getInt("Unfilled")));
        if (level == 3 && data.getBoolean("Steady")) return Tidepool.tr("voyage.colony.say.living_steady");
        if (level == 3) return Tidepool.tr(data.getInt("Filled") >= FoodWeb.ROWS ? "voyage.colony.say.living_well" : "voyage.colony.say.living");
        if (data.getInt("Working") == 0) return Tidepool.tr("voyage.colony.say.devices");
        return Tidepool.tr("voyage.colony.say.wait", TerraRules.Stage.of(climate + 1).title);
    }

    /** A gauge with the bands for each level marked: the nearer the middle, the better. */
    private void gauge(GuiGraphics g, int x, int y, int w, int value) {
        g.fill(x, y, x + w, y + 8, 0xFF0B1719);
        int[] within = {30, 20, 10};
        int[] shade = {0xFF2D5A54, 0xFF3F8A6A, 0xFF7BD389};
        for (int i = 0; i < 3; i++) g.fill(x + w * (50 - within[i]) / 100, y + 1, x + w * (50 + within[i]) / 100, y + 7, shade[i]);
        int at = x + Math.round((w - 3) * value / 100f);
        g.fill(at - 1, y - 2, at + 4, y + 10, 0xFF12263E);
        g.fill(at, y - 1, at + 3, y + 9, WARN);
    }
}
