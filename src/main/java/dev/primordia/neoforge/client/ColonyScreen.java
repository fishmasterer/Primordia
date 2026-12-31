package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.ValueSlider;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.voyage.CargoLink;
import dev.primordia.core.voyage.PlanetTint;
import dev.primordia.core.voyage.PostRules;
import dev.primordia.core.voyage.Sanctuary;
import dev.primordia.core.voyage.Climate;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.voyage.ColonyMood;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.Spice;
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
 * A colony's screen, opened at its Outpost block. One tab is the colony: its plots, its mood, the spice in its store
 * and where the route sells it. One is its cargo link to another colony or home. One is the soldiers posted there and those of the garrison who could be. One is the planet, shared by every team: its air, heat and water, and the rows of life
 * that hold its level. A Living planet has two more: the colours of its sky and
 * water, and whether it is the town's sanctuary and what lives there. Every button sends one act; the server checks it and sends the screen again.
 */
public class ColonyScreen extends Screen implements Busy {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 360, H = 226, TAB_W = 62, TAB_H = 18, CELL = 15, CELL_W = 21, CELLS = 7;
    private static final int GOOD = 0xFF8FE08A, WARN = 0xFFF2C14E, BAD = 0xFFFF8A6A;

    private CompoundTag data;
    private static final int COLONY = 0, PLANET = 1, COLOURS = 2, SANCTUARY = 3, CARGO = 4, SOLDIERS = 5, VEHICLES = 6;
    private static final String[] TABS = {"voyage.colony.tab_colony", "voyage.colony.tab_planet", "voyage.colony.tab_colours", "voyage.colony.tab_sanctuary", "voyage.colony.tab_cargo", "voyage.colony.tab_soldiers", "voyage.colony.tab_vehicles"};

    private int tab;
    /** Whether the button that gives the sanctuary up was pressed once. */
    private boolean sure;
    /** The colours on the sliders, not yet chosen; null until the tab is opened. */
    private PlanetTint tint;

    public ColonyScreen(CompoundTag data) {
        super(Component.literal(Tidepool.tr("voyage.colony.title")));
        this.data = data;
    }

    public static void open(CompoundTag screen) {
        if (Minecraft.getInstance().screen instanceof ColonyScreen open) {
            open.data = screen;
            open.rebuildWidgets();
        } else Minecraft.getInstance().setScreen(new ColonyScreen(screen));
    }

    /** The Works that was pressed once to turn it into a House: the second press does it. */
    private String swapping = "";

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private TerraRules.Stage stage() {
        return TerraRules.Stage.of(data.getInt("Level"));
    }

    private void send(String act, String arg) {
        PacketDistributor.sendToServer(new ColonyDesk.Act(BlockPos.of(data.getLong("Pos")), act, arg));
    }

    /** The posts the route can sell to, after "nowhere". */
    private ListTag posts() {
        return data.getList("Posts", Tag.TAG_COMPOUND);
    }

    private int sellingTo() {
        for (int i = 0; i < posts().size(); i++) if (posts().getCompound(i).getString("Planet").equals(data.getString("Sells"))) return i;
        return -1;
    }

    /** Moves the route on to the next post, round past "nowhere". */
    private void nextPost(int step) {
        int n = posts().size() + 1, at = Math.floorMod(sellingTo() + 1 + step, n) - 1;
        send("sell", at < 0 ? "" : posts().getCompound(at).getString("Planet"));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int y = f.bottom() - 28;
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.colony.home")), b -> { send("home", ""); onClose(); })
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
            return;
        }
        if (tab == VEHICLES) {
            vehicles(f);
            return;
        }
        if (tab == SOLDIERS) {
            soldiers(f);
            return;
        }
        int dna = training().nextColonistDna();
        var train = TidepoolButton.tide(Component.literal(dna < 0 ? Tidepool.tr("voyage.colony.train_done") : Tidepool.tr("voyage.colony.train", Tidepool.number(dna))), b -> send("train", ""))
                .bounds(f.x() + TRAIN_X, y, TRAIN_W, Tidepool.BUTTON_H).theme(T).build();
        train.active = dna >= 0 && ClientState.dna() >= dna;
        addRenderableWidget(train);
        if (!data.contains("Spice")) return;
        int rx = f.x() + 178, rw = f.right() - 12 - rx;
        var take = TidepoolButton.tide(Component.literal(Tidepool.tr("voyage.colony.collect")), b -> send("collect", "")).bounds(f.right() - 12 - 98, y, 98, Tidepool.BUTTON_H).theme(T).primary().build();
        take.active = data.getInt("Stored") > 0;
        addRenderableWidget(take);
        int sy = f.y() + 160;
        addRenderableWidget(TidepoolButton.tide(Component.literal("<"), b -> nextPost(-1)).bounds(rx, sy, 18, Tidepool.BUTTON_H).theme(T).build());
        addRenderableWidget(TidepoolButton.tide(Component.literal(">"), b -> nextPost(1)).bounds(rx + rw - 18, sy, 18, Tidepool.BUTTON_H).theme(T).build());
    }

    /** Where the button for the colonists' training stands in the bottom row, between Home and Collect. */
    private static final int TRAIN_X = 90, TRAIN_W = 156;

    /** The town's colonist training, as the server told it. */
    private dev.primordia.core.tribe.TribeUpgrades.State training() {
        return new dev.primordia.core.tribe.TribeUpgrades.State(data.getInt("Training"));
    }

    /** What the next tier does, or what the last one did. */
    private List<String> trainTip() {
        var s = training();
        var next = s.nextColonistDna() < 0 ? s : s.trainColonists();
        return List.of(Tidepool.tr("voyage.colony.train_tip", next.colonistTier(), dev.primordia.core.tribe.TribeUpgrades.COLONIST_TRAINING_DNA.length, Math.round(next.colonistBonus() * 100)),
                Tidepool.tr(next.colonistTier() >= dev.primordia.core.tribe.TribeUpgrades.COLONISTS_HOLD ? "voyage.colony.train_tip.hold" : "voyage.colony.train_tip.fight"),
                Tidepool.tr("voyage.colony.train_tip.dna", Tidepool.number(ClientState.dna())));
    }

    /** The tabs there are: the last two only where the server offers them. */
    private List<Integer> tabs() {
        List<Integer> out = new java.util.ArrayList<>(List.of(COLONY, CARGO, SOLDIERS, VEHICLES, PLANET));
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

    private List<String> cargo(GuiGraphics g, Tidepool.Rect f) {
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
        if (!from.isEmpty()) g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.colony.cargo_from", String.join(", ", from)), w), x, y, T.muted(), false);
        return List.of();
    }

    // ---- the soldiers -----------------------------------------------------------------------------------------

    private static final int MEN_Y = 62, MEN_H = 18, MEN_ROWS = 5, MEN_W = 162;
    /** How far each list is turned down: those here, those at home. */
    private final int[] down = new int[2];

    /** Those here and on their way, or those at home. */
    private List<CompoundTag> men(boolean home) {
        List<CompoundTag> out = new java.util.ArrayList<>();
        CompoundTag s = data.getCompound("Soldiers");
        for (String of : home ? List.of("Garrison") : List.of("Here", "Coming")) for (Tag t : s.getList(of, Tag.TAG_COMPOUND)) {
            CompoundTag row = ((CompoundTag) t).copy();
            row.putBoolean("Coming", of.equals("Coming"));
            out.add(row);
        }
        return out;
    }

    private int menX(Tidepool.Rect f, boolean home) {
        return home ? f.right() - 12 - MEN_W : f.x() + 12;
    }

    private int count(boolean here) {
        int n = 0;
        for (CompoundTag t : men(!here)) n += t.getInt("N");
        return n;
    }

    /** Two small buttons on each row: one of them, or all. */
    private void soldiers(Tidepool.Rect f) {
        CompoundTag s = data.getCompound("Soldiers");
        for (boolean home : new boolean[]{false, true}) {
            List<CompoundTag> men = men(home);
            int side = home ? 1 : 0, x = menX(f, home) + MEN_W;
            down[side] = Math.max(0, Math.min(down[side], men.size() - MEN_ROWS));
            for (int i = 0; i < Math.min(MEN_ROWS, men.size()); i++) {
                CompoundTag m = men.get(i + down[side]);
                String who = m.getUUID("Id") + ":";
                int y = f.y() + MEN_Y + i * MEN_H, n = m.getInt("N");
                String tip = home ? "voyage.colony.soldiers_send_tip" : m.getBoolean("Coming") ? "voyage.colony.soldiers_stay_tip" : "voyage.colony.soldiers_recall_tip";
                for (boolean all : new boolean[]{false, true}) {
                    var b = TidepoolButton.tide(Component.literal(Tidepool.tr(all ? "voyage.colony.soldiers_all" : "voyage.colony.soldiers_one")), x2 -> send(home ? "post" : "recall", who + (all ? n : 1)))
                            .bounds(all ? x - 26 : x - 46, y + 1, all ? 26 : 18, MEN_H - 3).theme(T).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(Tidepool.tr(tip)))).build();
                    b.active = s.getBoolean("May") && (!home || count(true) < PostRules.MOST);
                    addRenderableWidget(b);
                }
            }
        }
    }

    private List<String> soldiers(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        CompoundTag s = data.getCompound("Soldiers");
        List<String> tip = List.of();
        int here = count(true), y = f.y() + MEN_Y;
        for (boolean home : new boolean[]{false, true}) {
            int x = menX(f, home), side = home ? 1 : 0;
            List<CompoundTag> men = men(home);
            g.drawString(font, home ? Tidepool.tr("voyage.colony.soldiers_garrison", count(false)) : Tidepool.tr("voyage.colony.soldiers_here", here, PostRules.MOST), x, y - 13, T.head(), false);
            if (men.size() > MEN_ROWS) Tidepool.right(g, font, (down[side] + 1) + "-" + (down[side] + MEN_ROWS) + " / " + men.size(), x + MEN_W, y - 13, T.muted(), false);
            if (men.isEmpty()) line(g, Tidepool.tr(home ? "voyage.colony.soldiers_home_none" : "voyage.colony.soldiers_none"), x, y + 3, MEN_W, T.muted());
            for (int i = 0; i < Math.min(MEN_ROWS, men.size()); i++) {
                CompoundTag m = men.get(i + down[side]);
                int ry = y + i * MEN_H, hurt = m.getInt("Hurt");
                T.card(g, x, ry, MEN_W, MEN_H - 1);
                String name = Tidepool.tr("troop." + m.getString("Troop"));
                g.drawString(font, Tidepool.fit(font, m.getInt("N") + " " + name, MEN_W - 54), x + 4, ry + 5, m.getBoolean("Coming") ? T.muted() : hurt > 0 ? WARN : T.text(), false);
                if (over(mx, my, x, ry, MEN_W - 48, MEN_H - 1)) {
                    tip = new java.util.ArrayList<>(List.of(Tidepool.tr("voyage.colony.soldiers_stack", name, Tidepool.tr("army.tier." + m.getInt("Tier")))));
                    if (hurt > 0) tip.add(Tidepool.tr("voyage.colony.soldiers_hurt", hurt, m.getInt("N")));
                    if (m.getBoolean("Coming")) tip.add(Tidepool.tr("voyage.colony.soldiers_coming"));
                }
            }
        }
        int x = f.x() + 12, w = f.w() - 24;
        y += MEN_ROWS * MEN_H + 4;
        if (!s.getBoolean("May")) y = line(g, Tidepool.tr("voyage.colony.soldiers_may"), x, y, w, WARN);
        if (here > 0) {
            int eats = s.getInt("Eats"), grows = s.getInt("Grows"), short_ = Math.max(0, eats - grows);
            y = line(g, Tidepool.tr("voyage.colony.soldiers_food", s.getInt("Food"), s.getInt("Room"), eats, grows), x, y, w, T.text());
            if (s.getInt("Hungry") > 0) y = line(g, Tidepool.tr("voyage.colony.soldiers_hungry"), x, y, w, BAD);
            else if (short_ > s.getInt("Food")) y = line(g, Tidepool.tr("voyage.colony.soldiers_spice", (short_ + PostRules.SPICE_FEEDS - 1) / PostRules.SPICE_FEEDS), x, y, w, WARN);
            if (s.getInt("Turrets") > 0) y = line(g, Tidepool.tr("voyage.colony.soldiers_worth", s.getInt("Turrets")), x, y, w, GOOD);
        }
        if (s.getInt("Leaving") > 0) Tidepool.right(g, font, Tidepool.tr("voyage.colony.soldiers_leaving", s.getInt("Leaving")), f.right() - 12, f.bottom() - 22, T.muted(), false);
        return tip;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (tab != SOLDIERS && tab != VEHICLES) return super.mouseScrolled(mx, my, dx, dy);
        (tab == SOLDIERS ? down : cars)[mx < frame().cx() ? 0 : 1] -= (int) Math.signum(dy);
        rebuildWidgets();
        return true;
    }

    // ---- the vehicles -----------------------------------------------------------------------------------------

    private final int[] cars = new int[2];

    private ListTag cars(boolean designs) {
        return data.getCompound("Vehicles").getList(designs ? "Designs" : "Here", Tag.TAG_COMPOUND);
    }

    private static boolean affords(CompoundTag design) {
        for (Tag t : design.getList("Cost", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getInt("Have") < ((CompoundTag) t).getInt("N")) return false;
        return true;
    }

    /** A button on each row: what a hauler is sent for, or to build a design. */
    private void vehicles(Tidepool.Rect f) {
        CompoundTag v = data.getCompound("Vehicles");
        for (boolean designs : new boolean[]{false, true}) {
            ListTag all = cars(designs);
            int side = designs ? 1 : 0;
            cars[side] = Math.max(0, Math.min(cars[side], all.size() - MEN_ROWS));
            for (int i = 0; i < Math.min(MEN_ROWS, all.size()); i++) {
                CompoundTag c = all.getCompound(i + cars[side]);
                if (!designs && c.getInt("Brings") == 0) continue;
                String id = c.getUUID("Id").toString(), says = designs ? "voyage.colony.vehicles_build" : c.getString("Job").equals("MINERALS") ? "voyage.colony.vehicles_minerals" : "voyage.colony.vehicles_spice";
                var b = TidepoolButton.tide(Component.literal(Tidepool.tr(says)), x -> send(designs ? "build" : "haul", id))
                        .bounds(menX(f, designs) + MEN_W - 54, f.y() + MEN_Y + i * MEN_H + 1, 54, MEN_H - 3).theme(T).build();
                b.active = !designs || v.getBoolean("May") && v.getBoolean("Works") && v.getString("Building").isEmpty() && affords(c);
                addRenderableWidget(b);
            }
        }
    }

    private List<String> vehicles(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        CompoundTag v = data.getCompound("Vehicles");
        List<String> tip = List.of();
        int y = f.y() + MEN_Y;
        for (boolean designs : new boolean[]{false, true}) {
            int x = menX(f, designs), side = designs ? 1 : 0;
            ListTag all = cars(designs);
            g.drawString(font, Tidepool.tr(designs ? "voyage.colony.vehicles_designs" : "voyage.colony.vehicles_here"), x, y - 13, T.head(), false);
            if (all.size() > MEN_ROWS) Tidepool.right(g, font, (cars[side] + 1) + "-" + (cars[side] + MEN_ROWS) + " / " + all.size(), x + MEN_W, y - 13, T.muted(), false);
            if (all.isEmpty()) line(g, Tidepool.tr(designs ? "voyage.colony.vehicles_no_designs" : "voyage.colony.vehicles_none"), x, y + 3, MEN_W, T.muted());
            for (int i = 0; i < Math.min(MEN_ROWS, all.size()); i++) {
                CompoundTag c = all.getCompound(i + cars[side]);
                int ry = y + i * MEN_H;
                T.card(g, x, ry, MEN_W, MEN_H - 1);
                g.drawString(font, Tidepool.fit(font, c.getString("Name"), MEN_W - 62), x + 4, ry + 5, designs && !affords(c) ? T.muted() : T.text(), false);
                if (!over(mx, my, x, ry, MEN_W - (designs ? 0 : 56), MEN_H - 1)) continue;
                tip = new java.util.ArrayList<>(List.of(c.getString("Name"), c.getInt("Brings") == 0 ? Tidepool.tr("voyage.colony.vehicles_no_hold") : Tidepool.tr("voyage.colony.vehicles_brings", c.getInt("Brings"))));
                if (designs) {
                    for (Tag t : c.getList("Cost", Tag.TAG_COMPOUND)) {
                        CompoundTag n = (CompoundTag) t;
                        tip.add(Tidepool.tr("voyage.colony.vehicles_item", n.getString("Item"), n.getInt("Have"), n.getInt("N")));
                    }
                    tip.add(Tidepool.tr("voyage.colony.vehicles_price", Tidepool.number(c.getInt("Price")), Tidepool.tr("money.name")));
                }
            }
        }
        int x = f.x() + 12, w = f.w() - 24;
        y += MEN_ROWS * MEN_H + 4;
        if (!v.getBoolean("Works")) y = line(g, Tidepool.tr("voyage.colony.vehicles_works"), x, y, w, WARN);
        else if (!v.getString("Building").isEmpty()) y = line(g, Tidepool.tr("voyage.colony.vehicles_building", v.getString("Building")), x, y, w, GOOD);
        else y = line(g, Tidepool.tr("voyage.colony.vehicles_pays"), x, y, w, T.muted());
        if (!cars(false).isEmpty()) {
            y = line(g, Tidepool.tr("voyage.colony.vehicles_haul", v.getInt("Spice"), v.getInt("Minerals")), x, y, w, T.text());
            y = line(g, Tidepool.tr("voyage.colony.vehicles_vents", v.getInt("Vents")), x, y, w, T.muted());
            y = line(g, Tidepool.tr("voyage.colony.vehicles_most", v.getInt("SpiceMost")), x, y, w, T.muted());
            if (v.getInt("Defends") > 0) line(g, Tidepool.tr("voyage.colony.vehicles_defend", v.getInt("Defends")), x, y, w, T.text());
        }
        return tip;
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
        String works = tab == COLONY && button == 0 ? swapAt(mx, my) : "";
        if (!works.isEmpty()) {
            Tidepool.click();
            if (works.equals(swapping)) send("swap", works);
            swapping = works.equals(swapping) ? "" : works;
            return true;
        }
        swapping = "";
        if (overGovernor(mx, my) && choosesGovernor()) {
            Tidepool.click();
            HeroPickScreen.askGovernor(data.getCompound("Governor").getUUID("Place"));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    /** Turns to a tab. Also for {@link DevShots}. */
    void show(boolean planet) {
        turn(planet ? PLANET : COLONY);
    }

    /** Turns to the cargo link's tab, for {@link DevShots}. */
    void showCargo() {
        turn(CARGO);
    }

    /** Turns to the soldiers' tab, for {@link DevShots}. */
    void showSoldiers() {
        turn(SOLDIERS);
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
            case CARGO -> cargo(g, f);
            case SOLDIERS -> soldiers(g, f, mouseX, mouseY);
            case VEHICLES -> vehicles(g, f, mouseX, mouseY);
            case PLANET -> planet(g, f, mouseX, mouseY);
            default -> colony(g, f, mouseX, mouseY);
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

    // ---- the colony -------------------------------------------------------------------------------------------

    /** Whether this player may choose who governs here, and has a hero to choose. */
    private boolean choosesGovernor() {
        CompoundTag g = data.getCompound("Governor");
        return g.getBoolean("May") && g.getBoolean("Heroes");
    }

    /** The line with the governor's name, the last under the plots. */
    private boolean overGovernor(double mx, double my) {
        Tidepool.Rect f = frame();
        return tab == COLONY && over((int) mx, (int) my, f.x() + 12, f.y() + 46 + CELL * CELLS + 8 + 23, 156, 11);
    }

    /** The finished Works under the mouse that may become a House for nothing, by its plot; empty for none. */
    private String swapAt(double mx, double my) {
        if (data.getInt("Swaps") <= 0) return "";
        Tidepool.Rect f = frame();
        int gx = f.x() + 12 + (156 - CELL_W * CELLS) / 2 + 1, gy = f.y() + 50;
        for (CityPlan.Plot p : CityPlan.plots(ColonyRules.RINGS)) {
            CompoundTag b = built(p);
            if (b != null && b.getBoolean("Done") && b.getString("Kind").equals("workshop")
                    && over((int) mx, (int) my, gx + cell(p.minX()) * CELL_W, gy + cell(p.minZ()) * CELL, CELL_W - 2, CELL - 2)) return p.minX() + "," + p.minZ();
        }
        return "";
    }

    /** The plots drawn as they lie, north at the top, with the Outpost block in the middle. */
    private List<String> colony(GuiGraphics g, Tidepool.Rect f, int mx, int my) {
        List<String> tip = List.of();
        int x = f.x() + 12, y = f.y() + 46, side = CELL * CELLS + 8;
        T.card(g, x, y, 156, side + 34);
        int gx = x + (156 - CELL_W * CELLS) / 2 + 1, gy = y + 4;
        for (CityPlan.Plot p : CityPlan.plots(ColonyRules.RINGS)) {
            int cx = gx + cell(p.minX()) * CELL_W, cy = gy + cell(p.minZ()) * CELL;
            CompoundTag b = built(p);
            boolean done = b != null && b.getBoolean("Done");
            g.fill(cx, cy, cx + CELL_W - 2, cy + CELL - 2, 0x50101C2C);
            if (b != null) {
                g.fill(cx + 1, cy + 1, cx + CELL_W - 3, cy + CELL - 3, (done ? 0xFF000000 : 0x60000000) | colour(b.getString("Kind")));
                Tidepool.centred(g, font, Tidepool.tr("voyage.colony.short." + b.getString("Kind")), cx + CELL_W / 2 - 1, cy + 3, 0xFF12263E, false);
            }
            if (over(mx, my, cx, cy, CELL_W - 2, CELL - 2))
                tip = b == null ? List.of(Tidepool.tr("voyage.colony.empty_plot")) : List.of(Tidepool.tr("voyage.colony.kind." + b.getString("Kind")),
                        Tidepool.tr(done ? "voyage.colony.does." + b.getString("Kind") : "voyage.colony.building"));
        }
        String works = swapAt(mx, my);
        if (!works.isEmpty()) tip = List.of(tip.get(0), tip.get(1), works.equals(swapping) ? Tidepool.tr("voyage.colony.swap_sure") : Tidepool.tr("voyage.colony.swap", data.getInt("Swaps")));
        g.fill(gx + 3 * CELL_W + 6, gy + 3 * CELL + 3, gx + 4 * CELL_W - 8, gy + 4 * CELL - 5, 0xFFF2C14E);
        int ty = y + side + 2;
        double mood = data.getDouble("Mood");
        g.drawString(font, Tidepool.tr("voyage.colony.mood", Math.round(mood)), x + 8, ty, mood < MoodValue.RESTLESS_FROM.get() ? BAD : ColonyMood.unhappy(mood) ? WARN : GOOD, false);
        Tidepool.right(g, font, Tidepool.tr("voyage.colony.kin", data.getInt("Kin")), x + 148, ty, T.muted(), false);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("voyage.colony.lots", data.getInt("Lots"), data.getInt("Waiting"), data.getInt("Store")), 142), x + 8, ty + 11, T.text(), false);
        CompoundTag rules = data.getCompound("Governor");
        String who = rules.getString("Name");
        if (!who.isEmpty() || choosesGovernor())
            g.drawString(font, Tidepool.fit(font, who.isEmpty() ? Tidepool.tr("voyage.colony.governor_none") : Tidepool.tr("voyage.colony.governor", who), 142), x + 8, ty + 22,
                    choosesGovernor() && overGovernor(mx, my) ? T.head() : who.isEmpty() ? T.muted() : T.text(), false);
        if (overGovernor(mx, my)) tip = List.of(who.isEmpty() ? Tidepool.tr("voyage.colony.governor_tip") : Tidepool.tr("voyage.colony.governor_gives", rules.getInt("Loyalty"), rules.getInt("Income")),
                Tidepool.tr(choosesGovernor() ? "voyage.colony.governor_choose" : "voyage.colony.governor_who"));
        if (over(mx, my, x, ty - 2, 156, 11)) tip = moodTip();
        if (over(mx, my, x, ty + 9, 156, 12)) {
            String carries = Tidepool.tr("voyage.colony.route_tip", data.getInt("Carries"));
            tip = data.contains("Mineral") ? List.of(carries, Tidepool.tr("voyage.colony.mineral_tip", ColonyRules.MINERAL, Component.translatable(data.getString("Mineral")).getString())) : List.of(carries);
        }

        if (over(mx, my, f.x() + TRAIN_X, f.bottom() - 28, TRAIN_W, Tidepool.BUTTON_H)) tip = trainTip();

        int rx = f.x() + 178, rw = f.right() - 12 - rx, ry = f.y() + 48;
        if (!data.getBoolean("Awake")) {
            ry = line(g, Tidepool.tr("voyage.colony.asleep", stage().colonies), rx, ry, rw, BAD) + 3;
        }
        Spice spice = Spice.byId(data.getString("Spice")).orElse(null);
        if (spice == null) {
            line(g, Tidepool.tr("voyage.colony.no_spice"), rx, ry, rw, T.muted());
            return tip;
        }
        g.fill(rx, ry, rx + 8, ry + 8, 0xFF12263E);
        g.fill(rx + 1, ry + 1, rx + 7, ry + 7, 0xFF000000 | spice.colour);
        g.drawString(font, HailScreen.spiceName(spice), rx + 12, ry, T.head(), false);
        Tidepool.right(g, font, data.getInt("Stored") + " / " + data.getInt("Room"), rx + rw, ry, T.text(), false);
        ry += 12;
        T.bar(g, rx, ry, rw, data.getInt("Stored") / (double) Math.max(1, data.getInt("Room")), 0xFF000000 | spice.colour);
        ry += 12;
        ry = line(g, Tidepool.tr(data.getBoolean("SecondAtStar") ? "voyage.colony.a_dawn_half" : "voyage.colony.a_dawn", data.getInt("ADawn")), rx, ry, rw, T.text()) + 2;
        if (data.getInt("Unrest") > 0) ry = line(g, Tidepool.tr("voyage.colony.unrest", data.getInt("Unrest"), dev.primordia.core.voyage.fight.StarWar.UNREST_SOLDIERS), rx, ry, rw, WARN) + 2;
        int[] vent = data.getIntArray("Vent");
        if (vent.length == 3 && ry < f.y() + 128) ry = line(g, data.getInt("Fed") > 0 ? Tidepool.tr("voyage.colony.fed", data.getInt("Fed"))
                : Tidepool.tr("voyage.colony.vent", vent[2], vent[0], vent[1]), rx, ry, rw, data.getInt("Fed") > 0 ? GOOD : T.muted());
        if (data.contains("FallsTo") && ry <= f.y() + 118)
            line(g, Tidepool.tr(data.getInt("Swaps") > 0 ? "voyage.colony.falls_swap" : "voyage.colony.falls", data.getInt("FallsTo")), rx, ry + 2, rw, WARN);
        g.drawString(font, Tidepool.tr("voyage.colony.route"), rx, f.y() + 148, T.muted(), false);
        int at = sellingTo(), by = f.y() + 160;
        // A post that no longer buys this spice pays nothing: the spice waits in the store until the route is moved.
        boolean stalled = at >= 0 && posts().getCompound(at).getInt("Pays") == 0;
        String to = at < 0 ? Tidepool.tr("voyage.colony.keep") : stalled ? Tidepool.tr("voyage.colony.sells_none", posts().getCompound(at).getString("Name"))
                : Tidepool.tr("voyage.colony.sells", posts().getCompound(at).getString("Name"), Tidepool.number(posts().getCompound(at).getInt("Pays")));
        Tidepool.centred(g, font, Tidepool.fit(font, to, rw - 42), rx + rw / 2, by + 6, at < 0 ? T.text() : stalled ? BAD : GOOD, false);
        if (over(mx, my, rx + 20, by, rw - 40, 20)) tip = List.of(Tidepool.tr("voyage.colony.sell_tip"), Tidepool.tr("voyage.colony.sell_tip2"));
        return tip;
    }

    /** What the mood is, where it is heading, and each thing that makes it. */
    private List<String> moodTip() {
        double mood = data.getDouble("Mood");
        long now = Math.round(mood), heads = Math.round(data.getDouble("MoodHeads"));
        List<String> out = new java.util.ArrayList<>();
        out.add(Tidepool.tr("voyage.colony.mood_now", Tidepool.tr("town.mood.band." + TownMood.band(mood).id()), now)
                + (heads == now ? "" : " " + Tidepool.tr("voyage.colony.mood_heads", heads)));
        for (Tag t : data.getList("MoodRows", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            int value = r.getInt("Value");
            out.add(Tidepool.tr("voyage.colony.mood_row", Tidepool.tr("voyage.colony.mood_cause." + r.getString("Source")), (value > 0 ? "+" : "") + value,
                    Tidepool.tr("voyage.colony.mood_from." + r.getString("Source"), r.getInt("Have"), r.getInt("Need"))));
        }
        out.add(Tidepool.tr("voyage.colony.mood_does", Math.round(100 * ColonyMood.work(mood))));
        return out;
    }

    /** Where a plot's north-west corner puts it on the drawing's seven by seven. */
    private static int cell(int min) {
        return min < -20 ? 0 : min < -10 ? 1 : min < 0 ? 2 : min < 10 ? 4 : min < 20 ? 5 : 6;
    }

    private CompoundTag built(CityPlan.Plot p) {
        for (Tag t : data.getList("Plots", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            if (b.getInt("X") == p.minX() && b.getInt("Z") == p.minZ()) return b;
        }
        return null;
    }

    private static int colour(String kind) {
        return switch (kind) {
            case "house" -> 0xE0B878;
            case "workshop" -> 0xE8855A;
            case "temple" -> 0xB79CEB;
            case "watchtower" -> 0x9AA8BD;
            case "market" -> 0x8FE08A;
            default -> 0x6EC5E9;
        };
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
        Tidepool.right(g, font, Tidepool.tr("voyage.colony.colonies", data.getInt("Colonies"), stage().colonies, stage().buildings), x + w, y, T.text(), false);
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
        line(g, advice(), x, y, w, data.getBoolean("Slipping") ? BAD : T.text());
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
    private String advice() {
        int level = data.getInt("Level"), climate = data.getInt("ClimateLevel"), rows = Math.max(data.getInt("Filled"), data.getInt("Rooted"));
        if (data.getBoolean("Slipping")) return Tidepool.tr("voyage.colony.say.slipping", TerraRules.Stage.of(rows + 1).title);
        int resting = data.getInt("Resting");
        if (resting > 0 && climate <= rows) return Tidepool.tr("voyage.colony.say.resting", TerraRules.Stage.of(resting).title);
        if (climate > rows) return Tidepool.tr("voyage.colony.say.fill", TerraRules.Stage.of(rows + 1).title, Math.max(0, Climate.GRACE - data.getInt("Unfilled")));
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
