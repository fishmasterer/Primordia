package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.rival.CityPlans;
import dev.primordia.neoforge.civ.Planner;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TownHallActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The planner: the plots of the town, or of a city it holds, drawn as they lie with north at the top. Pick a building on the
 * right and each plot tells what it would earn and how its people would take it; click a plot to have it built. The bottom row
 * leads to the vehicles, the anthem and the town's look. The server checks everything and sends the screen again.
 */
public class PlannerScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 226, CELL = 16, CELLS = 9, GAP = 4;
    private static final int GOOD = 0xFF3E8E4E, BAD = 0xFFB03A3A;

    private CompoundTag data;
    private int at;
    /** What the next click builds; null clears a ward or just looks. */
    private TownBuilding pick;
    /** The buttons that pick a building, each with the picture that stands for it on the plots. */
    private final Map<AbstractWidget, TownBuilding> marks = new LinkedHashMap<>();

    public PlannerScreen(CompoundTag data) {
        super(Component.literal(Tidepool.tr("planner.title")));
        take(data);
    }

    public static void open(CompoundTag screen) {
        if (Minecraft.getInstance().screen instanceof PlannerScreen open) {
            open.take(screen);
            open.rebuildWidgets();
        } else Minecraft.getInstance().setScreen(new PlannerScreen(screen));
    }

    private void take(CompoundTag screen) {
        data = screen;
        at = 0;
        for (int i = 0; i < places().size(); i++) if (places().getCompound(i).getString("Id").equals(data.getString("Place"))) at = i;
        if (pick != null && !kinds().contains(pick)) pick = null;
    }

    /** Turns to a place and picks a building, for {@link DevShots}. */
    void show(int place, TownBuilding kind) {
        at = Math.min(place, places().size() - 1);
        pick = kind;
        rebuildWidgets();
    }

    private ListTag places() {
        return data.getList("Places", Tag.TAG_COMPOUND);
    }

    private CompoundTag place() {
        return places().getCompound(at);
    }

    private boolean town() {
        return place().getString("Id").isEmpty();
    }

    private List<TownBuilding> kinds() {
        return town() ? List.of(TownBuilding.values()) : CityPlans.BUILDS;
    }

    private BlockPos pos() {
        return BlockPos.of(data.getLong("Pos"));
    }

    private void send(String act, String arg) {
        PacketDistributor.sendToServer(new Planner.Act(pos(), place().getString("Id"), act, arg));
    }

    private void hall(int action) {
        PacketDistributor.sendToServer(new TownHallActionPayload(pos(), action, ""));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int gridX() { return frame().x() + 16; }

    private int gridY() { return frame().y() + 46; }

    private int rightX() { return gridX() + CELL * CELLS + 12; }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        marks.clear();
        Tidepool.Rect f = frame();
        int gw = CELL * CELLS, by = f.bottom() - 28;
        if (places().size() > 1) {
            addRenderableWidget(TidepoolButton.of("<", b -> turn(-1), gridX() - 4, f.y() + 23, 18).theme(T));
            addRenderableWidget(TidepoolButton.of(">", b -> turn(1), gridX() + gw - 14, f.y() + 23, 18).theme(T));
        }
        int rx = rightX(), rw = f.right() - 12 - rx, half = (rw - GAP) / 2;
        boolean may = data.getBoolean("May");
        if (!town() && place().getBoolean("Village")) {
            bottom(f, by);
            return;
        }
        List<TownBuilding> kinds = kinds();
        int step = town() ? 13 : 21, ky = f.y() + 24;
        for (int i = 0; i < kinds.size(); i++) {
            TownBuilding k = kinds.get(i);
            var b = TidepoolButton.tide(Component.literal(k.displayName), x -> { pick = pick == k ? null : k; rebuildWidgets(); })
                    .bounds(rx + i % 2 * (half + GAP), ky + i / 2 * step, half, town() ? 12 : Tidepool.BUTTON_H).theme(T);
            var made = pick == k ? b.primary().build() : b.build();
            made.active = may;
            addRenderableWidget(made);
            marks.put(made, k);
        }
        if (!town() && !place().getString("Focus").isEmpty()) {
            int gy = ky + 2 * step + 2;
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("planner.focus", place().getString("Focus")), b -> send("focus", ""), rx, gy, half).theme(T));
            var g = TidepoolButton.of(Tidepool.tr(place().getBoolean("Builds") ? "planner.governor_on" : "planner.governor_off"), b -> send("governor", ""), rx + half + GAP, gy, half).theme(T);
            g.active = may;
            addRenderableWidget(g);
        }
        bottom(f, by);
    }

    private void bottom(Tidepool.Rect f, int y) {
        int x = f.x() + 12, w = (f.w() - 24 - 4 * GAP) / 5;
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("planner.hall"), b -> hall(TownHallActionPayload.HALL), x, y, w).theme(T));
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("planner.vehicles"), b -> send("vehicles", ""), x + (w + GAP), y, w).theme(T));
        if (data.getBoolean("Anthem"))
            addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.anthem"), b -> hall(TownHallActionPayload.ANTHEM), x + 2 * (w + GAP), y, w).theme(T));
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("planner.look"), b -> { TownHallScreen.onLooks = true; hall(TownHallActionPayload.HALL); }, x + 3 * (w + GAP), y, w).theme(T));
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("town.take_blueprint"), b -> hall(TownHallActionPayload.BLUEPRINT), x + 4 * (w + GAP), y, w).theme(T));
    }

    private void turn(int by) {
        at = Math.floorMod(at + by, places().size());
        data.remove("Say");
        if (pick != null && !kinds().contains(pick)) pick = null;
        rebuildWidgets();
    }

    // ---- the plots ------------------------------------------------------------------------------------------------------

    private record Built(TownBuilding.Placed at, int ward, boolean placed, int days) {}

    private List<Built> built() {
        List<Built> out = new ArrayList<>();
        for (Tag t : place().getList("Buildings", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            TownBuilding kind = TownBuilding.byId(b.getString("Kind")).orElse(null);
            if (kind == null) continue;
            CityPlan.Plot plot = new CityPlan.Plot(CityPlan.Quarter.valueOf(b.getString("Q")), b.getInt("X"), b.getInt("Z"));
            out.add(new Built(new TownBuilding.Placed(kind, plot, new UUID(0, out.size()), b.getInt("Days") == 0, b.getBoolean("Wide")).atLevel(b.getInt("Level")),
                    b.getInt("Ward"), b.getBoolean("Placed"), b.getInt("Days")));
        }
        return out;
    }

    /** A plot's column or row on the nine by nine, the square's in the middle. */
    private static int cell(boolean plus, int band) {
        return plus ? 5 + band : 3 - band;
    }

    private static int col(CityPlan.Plot p) {
        return cell(p.quarter() == CityPlan.Quarter.NORTH_EAST || p.quarter() == CityPlan.Quarter.SOUTH_EAST, p.ex());
    }

    private static int row(CityPlan.Plot p) {
        return cell(p.quarter() == CityPlan.Quarter.SOUTH_EAST || p.quarter() == CityPlan.Quarter.SOUTH_WEST, p.ez());
    }

    private CityPlan.Plot under(double mx, double my) {
        for (CityPlan.Plot p : CityPlan.plots(place().getInt("Rings"))) {
            int x = gridX() + col(p) * CELL, y = gridY() + row(p) * CELL;
            if (mx >= x && mx < x + CELL && my >= y && my < y + CELL) return p;
        }
        return null;
    }

    private static Built on(List<Built> all, CityPlan.Plot p) {
        for (Built b : all) if (b.at().plots().contains(p)) return b;
        return null;
    }

    /** A city's ward by one of its plots, or -1. */
    private static int ward(CityPlan.Plot p) {
        if (p.ward().isEmpty()) return -1;
        for (int i = 0; i < CityPlans.WARDS; i++) if (CityPlans.plot(i).equals(p.ward().get().get(0))) return i;
        return -1;
    }

    /** The plots the picked building would take here: a whole ward where it is free, else the one. */
    private List<CityPlan.Plot> takes(List<Built> all, CityPlan.Plot p) {
        if (!town()) return p.ward().orElse(List.of());
        boolean ward = pick != null && TownForms.wardSized(pick) && p.ward().isPresent()
                && p.ward().get().stream().allMatch(q -> q.ring() < place().getInt("Rings") && on(all, q) == null);
        return ward ? p.ward().get() : List.of(p);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        CityPlan.Plot p = under(mx, my);
        if (p == null || !data.getBoolean("May")) return super.mouseClicked(mx, my, button);
        int ward = town() ? -1 : ward(p);
        if (town()) {
            if (pick == null || button != 0 || on(built(), p) != null) return true;
            send("place", pick.id + " " + p.quarter().name() + " " + p.ex() + " " + p.ez());
        } else {
            if (ward < 0 || place().getBoolean("Village")) return true;
            if (button == 1) send("clear", String.valueOf(ward));
            else if (pick != null) send("place", pick.id + " " + ward);
            else return true;
        }
        Tidepool.click();
        return true;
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
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        renderBackground(g, mx, my, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("planner.title"), f.cx(), f.y() + 4);
        int gw = CELL * CELLS;
        Tidepool.centred(g, font, Tidepool.fit(font, place().getString("Name"), gw - 34), gridX() + gw / 2, f.y() + 29, T.head(), false);
        List<String> tip = plots(g, mx, my);
        facts(g, f);
        for (var r : renderables) r.render(g, mx, my, partialTick);
        marks.forEach((b, k) -> picture(g, k, b.getX() + 9, b.getY() + b.getHeight() / 2, 12, false));
        if (!tip.isEmpty()) T.tooltip(g, font, tip, mx, my, width, height);
    }

    private List<String> plots(GuiGraphics g, int mx, int my) {
        int gx = gridX(), gy = gridY();
        T.card(g, gx - 4, gy - 3, CELL * CELLS + 8, CELL * CELLS + 5);
        List<Built> all = built();
        CityPlan.Plot over = under(mx, my);
        boolean village = place().getBoolean("Village");
        for (CityPlan.Plot p : CityPlan.plots(place().getInt("Rings"))) {
            if (village && p.ring() > 1) continue;
            g.fill(gx + col(p) * CELL + 1, gy + row(p) * CELL + 1, gx + (col(p) + 1) * CELL - 1, gy + (row(p) + 1) * CELL - 1, 0x30402A10);
        }
        g.fill(gx + 4 * CELL + 2, gy + 4 * CELL + 2, gx + 5 * CELL - 2, gy + 5 * CELL - 2, 0xFFE0B030);
        int[] ruins = place().getIntArray("Ruins");
        for (Built b : all) {
            boolean ruined = b.ward() >= 0 && java.util.Arrays.stream(ruins).anyMatch(i -> i == b.ward());
            int[] r = box(b.at().plots());
            int x0 = gx + r[0] * CELL + 1, y0 = gy + r[1] * CELL + 1, x1 = gx + (r[2] + 1) * CELL - 1, y1 = gy + (r[3] + 1) * CELL - 1;
            if (b.placed()) g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, T.head());
            g.fill(x0, y0, x1, y1, ruined ? 0xFF6B6257 : (b.days() == 0 ? 0xFF000000 : 0x80000000) | colour(b.at().kind()));
            picture(g, b.at().kind(), (x0 + x1) / 2, (y0 + y1) / 2, r[2] > r[0] ? 22 : 13, ruined || b.days() != 0);
        }
        if (over == null || village && over.ring() > 1) return List.of();
        List<String> tip = new ArrayList<>();
        Built here = on(all, over);
        if (here != null) {
            tip.add(here.at().kind().displayName + (here.at().level() > 1 ? " " + here.at().level() : ""));
            if (here.ward() >= 0 && java.util.Arrays.stream(ruins).anyMatch(i -> i == here.ward())) tip.add(Tidepool.tr("planner.ruined"));
            else if (here.days() > 0) tip.add(Tidepool.tr("planner.days", here.days()));
            else if (here.days() < 0) tip.add(Tidepool.tr("planner.builders"));
            else links(tip, all, here.at().plots(), here.at().kind(), here.at().level());
            if (here.placed() && data.getBoolean("May")) tip.add(Tidepool.tr(here.days() > 0 ? "planner.call_off" : "planner.clear"));
        } else tip.add(Tidepool.tr("planner.empty"));
        boolean free = town() ? here == null : over.ward().isPresent();
        if (pick != null && free) {
            List<CityPlan.Plot> takes = takes(all, over);
            int[] r = box(takes);
            g.renderOutline(gx + r[0] * CELL, gy + r[1] * CELL, (r[2] - r[0] + 1) * CELL, (r[3] - r[1] + 1) * CELL, T.head());
            tip.add(Tidepool.tr("planner.would", pick.displayName));
            links(tip, all, takes, pick, 1);
        } else if (pick != null && !town()) tip.add(Tidepool.tr("planner.square"));
        return tip;
    }

    /** What a building does here by what stands beside it: a line for each link. */
    private void links(List<String> tip, List<Built> all, List<CityPlan.Plot> plots, TownBuilding kind, int level) {
        List<TownBuilding.Placed> others = all.stream().map(Built::at).filter(TownBuilding.Placed::done).filter(b -> b.plots().stream().noneMatch(plots::contains)).toList();
        List<TownEffects.Link> links = TownEffects.links(others, plots, kind, level, place().getInt("Rings"));
        if (links.isEmpty()) tip.add(Tidepool.tr("planner.no_links"));
        for (TownEffects.Link l : links) {
            List<String> does = new ArrayList<>();
            if (l.credits() != 0) does.add(Tidepool.tr("planner.link_money", Tidepool.number((int) Math.round(l.credits())), Tidepool.tr("money.name")));
            if (l.cheer() != 0) does.add(Tidepool.tr("planner.link_mood", (l.cheer() > 0 ? "+" : "") + l.cheer()));
            if (!does.isEmpty()) tip.add((l.cheer() < 0 ? "- " : "+ ") + l.text() + ": " + String.join(", ", does));
        }
    }

    private static int[] box(List<CityPlan.Plot> plots) {
        int[] r = {CELLS, CELLS, 0, 0};
        for (CityPlan.Plot p : plots) {
            r[0] = Math.min(r[0], col(p));
            r[1] = Math.min(r[1], row(p));
            r[2] = Math.max(r[2], col(p));
            r[3] = Math.max(r[3], row(p));
        }
        return r;
    }

    private void facts(GuiGraphics g, Tidepool.Rect f) {
        int x = rightX(), w = f.right() - 12 - x, bottom = f.bottom() - 34;
        CompoundTag c = place();
        int y = town() ? f.y() + 24 + 8 * 13 + 4 : f.y() + 24 + 3 * 21 + 6;
        if (!town() && c.getBoolean("Village")) y = f.y() + 26;
        T.card(g, x, y, w, bottom - y);
        x += 5;
        y += 4;
        w -= 10;
        if (data.contains("Say")) {
            Component say = Component.Serializer.fromJson(data.getString("Say"), Minecraft.getInstance().getConnection().registryAccess());
            if (say != null) y = line(g, say.getString(), x, y, w, T.head(), bottom) + 2;
        }
        if (!town()) {
            y = line(g, Tidepool.tr("planner.city", c.getString("Size"), c.getInt("Level"), c.getInt("Citizens"), c.getInt("Loyalty")), x, y, w, T.cardText(), bottom);
            y = line(g, Tidepool.tr("planner.makes", Tidepool.number(c.getInt("Makes")), Tidepool.tr("money.name")), x, y, w, T.cardText(), bottom);
            int mood = c.getInt("Mood");
            if (mood != 0) y = line(g, Tidepool.tr("planner.mood", (mood > 0 ? "+" : "") + mood), x, y, w, mood > 0 ? GOOD : BAD, bottom);
        }
        if (!town() && c.getBoolean("Village")) {
            line(g, Tidepool.tr("planner.village"), x, y + 2, w, T.cardMuted(), bottom);
            return;
        }
        y = line(g, Tidepool.tr("planner.stock", data.getLong("Materials"), Tidepool.number((int) data.getLong("Money"))), x, y, w, T.cardText(), bottom);
        if (pick != null) {
            y = line(g, pick.displayName + ": " + Tidepool.tr("town.cost_line", pick.materials, Tidepool.number(pick.money())), x, y, w,
                    data.getLong("Materials") >= pick.materials && data.getLong("Money") >= pick.money() ? GOOD : BAD, bottom);
            line(g, town() ? pick.effect : Tidepool.tr("planner.does." + pick.id, c.getInt("MostWorks")), x, y, w, T.cardMuted(), bottom);
        } else line(g, Tidepool.tr(town() ? "planner.help_town" : "planner.help_city"), x, y, w, T.cardMuted(), bottom);
    }

    private int line(GuiGraphics g, String s, int x, int y, int w, int colour, int bottom) {
        for (var l : font.split(Component.literal(s), w)) {
            if (y + 9 > bottom) return y;
            g.drawString(font, l, x, y, colour, false);
            y += 10;
        }
        return y;
    }

    /** A building's picture, {@code size} pixels wide around a middle; faint over one that is not standing. */
    private static void picture(GuiGraphics g, TownBuilding kind, int cx, int cy, int size, boolean faint) {
        g.pose().pushPose();
        g.pose().translate(cx - size / 2f, cy - size / 2f, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        g.renderItem(new ItemStack(item(kind)), 0, 0);
        if (faint) {
            g.pose().translate(0, 0, 200); // over the item, which is drawn above the screen
            g.fill(0, 0, 16, 16, 0x906B6257);
        }
        g.pose().popPose();
    }

    private static Item item(TownBuilding kind) {
        return switch (kind) {
            case HOUSE -> Items.RED_BED;
            case GRANARY -> Items.HAY_BLOCK;
            case WATCHTOWER -> Items.SPYGLASS;
            case MARKET -> Items.EMERALD;
            case BARRACKS -> Items.IRON_SWORD;
            case WORKSHOP -> Items.CRAFTING_TABLE;
            case TEMPLE -> Items.BELL;
            case PLAYHOUSE -> Items.JUKEBOX;
            case WORKS -> Items.BLAST_FURNACE;
            case FOUNTAIN -> Items.WATER_BUCKET;
            case STATUE -> Items.ARMOR_STAND;
            case GARDEN -> Items.POPPY;
            case BONE_ARCH -> Items.BONE_BLOCK;
            case SHAPER -> Items.IRON_SHOVEL;
            case SPIRE -> Items.WHITE_BANNER;
        };
    }

    private static int colour(TownBuilding kind) {
        return switch (kind) {
            case HOUSE -> 0xE0B878;
            case WORKS -> 0xE8855A;
            case PLAYHOUSE -> 0xE58FB8;
            case BARRACKS, WATCHTOWER -> 0x9AA8BD;
            case MARKET -> 0x8FD08A;
            case TEMPLE, SPIRE -> 0xB79CEB;
            case GRANARY -> 0xE6D36A;
            case WORKSHOP, SHAPER -> 0xC99A6E;
            default -> 0x8CC7D8;
        };
    }
}
