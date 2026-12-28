package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownGoods;
import dev.primordia.core.civ.sheet.SheetRow;
import dev.primordia.core.civ.sheet.SheetRow.Cause;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.civ.SheetTags;
import dev.primordia.neoforge.civ.SheetTags.Shown;
import dev.primordia.neoforge.civ.TownGoodsMap;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the town's stores hold (docs/town-sheet.md, "Goods"), in the town itself: food hangs over the Granary, materials over the Town Chest with a pile
 * beside it, and the fund over the Works. A click on one says why it moves, what the Town Chest takes for it, and has a button to get more.
 */
public final class TownGoodsScreen extends PlaceScreen {
    private static final String FOOD = "food", MATERIALS = "materials", MONEY = "money";
    private static final List<String> ALL = List.of(FOOD, MATERIALS, MONEY);
    /** How wide an item on the Town Chest's row is with the space after it, and the bar of what it took in today. */
    private static final int ITEM = 18, BAR = 60;
    /** Materials to a block of the pile beside the Town Chest, and the most blocks it has. */
    private static final int A_BLOCK = 24, PILE = 6;
    private static final List<Block> PILED = List.of(Blocks.OAK_LOG, Blocks.COBBLESTONE, Blocks.OAK_LOG, Blocks.STONE_BRICKS, Blocks.OAK_LOG, Blocks.BRICKS);

    /** The good asked for by the button that opens the page, or "". */
    private static String asked = "";

    private TownSheets.Show data;
    private String picked;
    @Nullable private TownLook look;
    /** Over which spot each number hangs. */
    private final Map<String, Vec3> sites = new HashMap<>();
    /** Where the blocks of the pile lie. */
    private List<BlockPos> pile = List.of();

    private TownGoodsScreen(TownSheets.Show data) {
        super(Component.literal(TownTabs.pageLabel(HallDoors.GOODS)));
        this.data = data;
        picked = ALL.contains(asked) ? asked : neediest();
    }

    /** Opens the page on a good. */
    static void go(String good) {
        asked = good;
        TownTabs.go(HallDoors.GOODS);
    }

    /** From the server: opens the page, or brings the open one up to date. */
    static void open(TownSheets.Show msg) {
        Minecraft mc = Minecraft.getInstance();
        TownTabs.at(msg.hall().orElseThrow().pos());
        if (mc.screen instanceof TownGoodsScreen s) {
            s.data = msg;
            s.look = null;
            s.rebuildWidgets();
        } else mc.setScreen(new TownGoodsScreen(msg));
        asked = "";
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("goods." + key, args); }

    // ---- the numbers -------------------------------------------------------------------------------------------------

    private OpenTownHallPayload hall() { return data.hall().orElseThrow(); }

    private CompoundTag sheet() { return data.sheet(); }

    private OpenTownHallPayload.Good good(String id) {
        return hall().goods().stream().filter(g -> g.id().equals(id)).findFirst().orElse(new OpenTownHallPayload.Good(id, 0, 0, 0));
    }

    private Optional<Shown> food() { return SheetTags.rows(sheet()).stream().filter(r -> r.row().kind() == SheetRow.Kind.FOOD).findFirst(); }

    /** What moves a good at the next dawn. Nothing does for materials, which only come in through the chest. */
    private List<Cause> causes(String id) {
        return switch (id) {
            case FOOD -> food().map(r -> r.row().causes()).orElse(List.of());
            case MONEY -> SheetTags.causes(sheet(), "Money");
            default -> List.of();
        };
    }

    /** By how much the next dawn moves it; for materials, what came in today. */
    private double change(String id) {
        return switch (id) {
            case FOOD -> food().map(r -> r.row().change()).orElse(0.0);
            case MONEY -> causes(MONEY).stream().mapToDouble(Cause::n).sum();
            default -> good(MATERIALS).today();
        };
    }

    /** What the page opens on: food that runs out, then a fund that shrinks, then materials. */
    private String neediest() {
        return change(FOOD) < 0 && food().map(Shown::subN).orElse(0) < 3 ? FOOD : change(MONEY) < 0 ? MONEY : MATERIALS;
    }

    private static String number(long n) { return Tidepool.number((int) Math.min(n, Integer.MAX_VALUE)); }

    /** How much there is, and what that is good for. */
    private String worth(String id) {
        long n = good(id).amount();
        if (id.equals(MONEY)) return Tidepool.money((int) Math.min(n, Integer.MAX_VALUE));
        if (id.equals(FOOD)) {
            int days = food().map(Shown::subN).orElse(0);
            return days < 1 ? tr("food.none", number(n)) : tr("food.days", number(n), days);
        }
        long houses = n / TownBuilding.HOUSE.materials;
        return houses == 0 ? tr("materials.short", number(n), TownBuilding.HOUSE.materials) : houses == 1 ? tr("materials.house", number(n)) : tr("materials.houses", number(n), number(houses));
    }

    /** An item the Town Chest takes for a good, and what one is worth. */
    private record Takes(ItemStack what, int worth) {}

    /** The best first. What only counts by several is left to the chest's own page. */
    private static List<Takes> takes(String id) {
        List<Item> all = switch (id) {
            case FOOD -> TownChestScreen.FOOD_ITEMS;
            case MONEY -> TownChestScreen.TREASURE_ITEMS;
            default -> TownChestScreen.MATERIAL_ITEMS;
        };
        List<Takes> out = new ArrayList<>();
        for (Item i : all) {
            ItemStack s = new ItemStack(i);
            int worth = id.equals(FOOD) ? TownGoodsMap.foodValue(s) : TownGoodsMap.of(s).filter(v -> v.per() == 1).map(TownGoods.Value::amount).orElse(0);
            if (worth > 0) out.add(new Takes(s, worth));
        }
        out.sort(Comparator.comparingInt((Takes t) -> t.worth()).reversed());
        return out;
    }

    // ---- the town ----------------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return hall().pos(); }

    @Override
    Set<UUID> people() { return Set.of(); }

    /** Where a good's place in town is, if it has one and this game can see it. */
    private Optional<BlockPos> site(String id) {
        CompoundTag all = sheet().getCompound("Goods");
        return all.contains(id) ? Optional.of(BlockPos.of(all.getLong(id))).filter(CampView::here) : Optional.empty();
    }

    @Override
    void gather() {
        if (look == null) {
            look = TownLook.find(foot(), ALL.stream().flatMap(k -> site(k).stream()).toList());
            sites.clear();
            for (String k : ALL) sites.put(k, site(k).map(p -> k.equals(MATERIALS) ? p.getCenter().add(0, 1.2, 0) : TownLook.over(p)).orElseGet(() -> switch (k) {
                case MONEY -> TownLook.over(place()); // the Hall keeps the fund
                case FOOD -> CampView.floor(CampShots.spot(foot(), look.dir(), -2, -8)).add(0, 2, 0);
                default -> CampView.floor(CampShots.spot(foot(), look.dir(), 5, 0)).add(0, 2, 0);
            }));
            pile = pile();
        }
        CampView.to(look.shot());
        cast(new ArrayList<>(), new ArrayList<>(), new HashSet<>(), look.shot().eye());
        CampView.ghost(List.of());
        CampView.more(this::piled);
    }

    /** Free ground to both sides of the Town Chest as the viewer sees it, for as many blocks as the store is worth: two on the ground to a side, then one on top. */
    private List<BlockPos> pile() {
        Optional<BlockPos> chest = site(MATERIALS);
        long n = good(MATERIALS).amount();
        if (chest.isEmpty() || n <= 0) return List.of();
        int most = (int) Math.min(PILE, 1 + n / A_BLOCK);
        double[] dir = look.dir();
        // To the viewer's right, along whichever axis lies nearer to it.
        int x = Math.abs(dir[1]) >= Math.abs(dir[0]) ? (int) Math.signum(dir[1]) : 0, z = x == 0 ? -(int) Math.signum(dir[0]) : 0;
        List<BlockPos> out = new ArrayList<>();
        for (int[] at : new int[][]{{-2, 0}, {2, 0}, {-3, 0}, {3, 0}, {-2, 1}, {2, 1}}) {
            BlockPos p = chest.get().offset(x * at[0], at[1], z * at[0]);
            boolean held = at[1] == 0 ? minecraft.level.getBlockState(p.below()).isCollisionShapeFullBlock(minecraft.level, p.below()) : out.contains(p.below());
            if (out.size() < most && held && minecraft.level.getBlockState(p).canBeReplaced() && minecraft.level.getFluidState(p).isEmpty()) out.add(p);
        }
        return out;
    }

    private void piled(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (minecraft == null || minecraft.level == null) return;
        for (int i = 0; i < pile.size(); i++) {
            BlockPos p = pile.get(i);
            block(pose, buffers, LevelRenderer.getLightColor(minecraft.level, p), PILED.get(i).defaultBlockState(), p.getX() - cam.x, p.getY() - cam.y, p.getZ() - cam.z, 1, 1, 1);
        }
    }

    /** The pile goes with the page. */
    @Override
    public void removed() {
        CampView.more(null);
        super.removed();
    }

    // ---- what can be chosen ------------------------------------------------------------------------------------------

    @Override
    int tiles() { return 0; }

    @Override
    Theme theme() { return Theme.CIV; }

    @Override
    List<String> ids() { return ALL; }

    @Override
    String chosen() { return picked; }

    @Override
    void press(String id) {
        if (id.equals(picked)) return;
        picked = id;
        rebuildWidgets();
    }

    @Override
    void step(int by) { press(ALL.get(Math.floorMod(ALL.indexOf(picked) + by, ALL.size()))); }

    // ---- the lines at the bottom -------------------------------------------------------------------------------------

    /** A few words with a number after them in its own colour, and where they go, from the first line about what is chosen. */
    private record Bit(String text, String number, int colour, double x, double y) {}

    private final List<Bit> bits = new ArrayList<>();
    private List<Takes> takes = List.of();
    /** How far down each part is, and where the bar begins. */
    private double wordsAt, textAt, itemsAt, barAt, barX;

    @Override
    double wordsY() { return wordsAt; }

    @Override
    double factsY() { return textAt; }

    private String taken() {
        var g = good(picked);
        return g.cap() > 0 && g.today() >= g.cap() ? tr("full", number(g.today())) : tr("taken", number(g.today()), number(g.cap()));
    }

    private int itemWide(Takes t) { return ITEM + font.width("+" + t.worth()) + 9; }

    @Override
    void buttons() {
        List<FinePress> acts = new ArrayList<>();
        if (picked.equals(MONEY)) acts.add(FinePress.plaque(tr("payments"), () -> MoneyScreen.askFund(this)));
        acts.add(FinePress.gold(tr("go." + picked), () -> {
            if (!picked.equals(MONEY)) TownLifeScreen.start(picked.equals(FOOD) ? Roles.GATHERER : JobCatalogue.MINER);
            TownTabs.go(picked.equals(MONEY) ? HallDoors.PLANNER : HallDoors.JOBS);
        }));
        double wide = acts.stream().mapToInt(b -> b.wide() + 9).sum(), all = w - 2 * EDGE;

        // The Town Chest's row: what it takes, and the bar after it, or over it where the window is narrow.
        boolean chest = site(MATERIALS).isPresent();
        double label = font.width(tr("chest")) + 9, bar = chest ? BAR + 7 + font.width(taken()) : font.width(tr("no_chest"));
        takes = takes(picked);
        while (takes.size() > 1 && label + takes.stream().mapToInt(this::itemWide).sum() > all) takes = takes.subList(0, takes.size() - 1);
        double items = label + takes.stream().mapToInt(this::itemWide).sum();
        boolean one = items + 5 + bar <= all;
        double row = one ? items + 5 + bar : items;

        // Why it moves, in as many lines as that takes.
        double[] end = why(all);
        // The buttons are at the end of the chest's row, or of the lines over it, or have a row of their own.
        boolean low = row + 12 + wide <= all, beside = !low && Math.max(end[0], font.width(tr(picked)) + 8 + font.width(worth(picked))) + 12 + wide <= all;
        double bottom = h - 11 - (low || beside ? 0 : 19);
        itemsAt = bottom - 16;
        barAt = one ? itemsAt + 4 : itemsAt - 14;
        barX = EDGE + (one ? items + 5 : 0);
        textAt = (one ? itemsAt : barAt) - 6 - end[1] - 12;
        wordsAt = textAt - 21;
        double x = w - EDGE, y = low ? itemsAt : beside ? textAt + 4 : bottom + 4;
        for (FinePress b : acts.reversed()) {
            x -= addRenderableWidget(b).wide();
            b.at(x, y);
            x -= 9;
        }
        FinePress back = addRenderableWidget(FinePress.word(Tidepool.tr("town.back"), () -> TownTabs.go(HallDoors.OVERVIEW)));
        back.at(w - EDGE - back.wide(), wordsY());
        List<FinePress> pages = new ArrayList<>();
        for (String page : TownTabs.LIFE) pages.add(FinePress.word(TownTabs.pageLabel(page), () -> { if (!page.equals(HallDoors.GOODS)) TownTabs.go(page); }).on(() -> page.equals(HallDoors.GOODS)));
        words(pages, w - EDGE - back.wide() - 13);
    }

    /** Lays out why the chosen good moves. Returns how wide and how high that is. */
    private double[] why(double all) {
        List<Bit> say = new ArrayList<>();
        for (Cause c : causes(picked)) say.add(new Bit(TownSheetScreen.words(c), c.n() == 0 ? "" : TownSheetScreen.signed(c.n()), c.n() > 0 ? GOOD : BAD, 0, 0));
        if (picked.equals(MATERIALS)) for (String s : List.of("materials.for", "materials.miners")) say.add(new Bit(tr(s), "", SOFT, 0, 0));
        if (say.isEmpty() && picked.equals(MONEY)) say.add(new Bit(tr("money.still"), "", SOFT, 0, 0));
        bits.clear();
        double x = 0, y = 0, most = 0;
        for (Bit b : say) {
            double wide = font.width(b.text()) + (b.number().isEmpty() ? 0 : 5 + font.width(b.number()));
            if (x > 0 && x + wide > all) {
                x = 0;
                y += 11;
            }
            bits.add(new Bit(b.text(), b.number(), b.colour(), x, y));
            most = Math.max(most, x + wide);
            x += wide + 12;
        }
        return new double[]{most, bits.isEmpty() ? 0 : y + 11};
    }

    // ---- drawing -----------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        line(f, tr("town", hall().name(), hall().citizens()), EDGE, head(f, TownTabs.pageLabel(HallDoors.GOODS)), headRoom(), WHITE);
        for (String id : ALL) {
            Vec3 at = sites.get(id);
            double[] on = at == null ? null : on(at);
            if (on == null) continue;
            double n = change(id);
            String line = tr(id) + " " + number(good(id).amount()), under = id.equals(MATERIALS) ? tr("today", "+" + number(good(id).today())) : Tidepool.tr("sheet.at_dawn", TownSheetScreen.signed(n));
            double half = Math.max(font.width(line), font.width(under)) / 2.0 + 6;
            // One whose place is out of the picture stays at its edge, and all keep off the words at the top.
            tagAt(Math.clamp(on[0] * w, EDGE + half, w - EDGE - half), Math.clamp(on[1] * h, 62, Math.max(62, low() - 8)), line, WHITE, under, n < -0.05 ? BAD : n > 0.05 ? GOOD : SOFT, picked.equals(id), id);
            if (site(id).isPresent()) thing(at.add(0, id.equals(MATERIALS) ? -1.2 : -3, 0), id.equals(MATERIALS) ? 1.6 : 5, id);
        }
        f.say(Component.literal(tr(picked)), EDGE, textAt, GOLD, 0);
        double from = EDGE + font.width(tr(picked)) + 8;
        line(f, worth(picked), from, textAt, w - EDGE - from, WHITE);
        for (Bit b : bits) {
            f.say(Component.literal(b.text()), EDGE + b.x(), textAt + 12 + b.y(), SOFT, 0);
            if (!b.number().isEmpty()) f.say(Component.literal(b.number()), EDGE + b.x() + font.width(b.text()) + 5, textAt + 12 + b.y(), b.colour(), 0);
        }
        chest(f);
    }

    /** Chooses a good as a click would, for pictures. */
    static void show(String good) { if (Minecraft.getInstance().screen instanceof TownGoodsScreen s) s.press(good); }

    /** What the Town Chest takes for the chosen good, and how much of it today. */
    private void chest(Fine f) {
        f.say(Component.literal(tr("chest")), EDGE, itemsAt + 4, WHITE, 0);
        double x = EDGE + font.width(tr("chest")) + 9;
        for (Takes t : takes) {
            item(f, t.what(), x - 2.5, itemsAt - 2.5);
            f.say(Component.literal("+" + t.worth()), x + ITEM, itemsAt + 4, GOOD, 0);
            if (mx >= x && mx < x + itemWide(t) - 4 && my >= itemsAt && my < itemsAt + 16) tip = List.of(t.what().getHoverName().getString(), TownChestScreen.worth(t.what()).getString());
            x += itemWide(t);
        }
        if (site(MATERIALS).isEmpty()) {
            line(f, tr("no_chest"), barX, barAt, w - EDGE - barX, BAD);
            return;
        }
        var g = good(picked);
        boolean full = g.cap() > 0 && g.today() >= g.cap();
        f.bar(4, barX, barAt + 2, BAR, full ? Fine.GOLD : Fine.US, g.cap() <= 0 ? 0 : Math.min(1, g.today() / (double) g.cap()));
        f.say(Component.literal(taken()), barX + BAR + 7, barAt, full ? GOLD : SOFT, 0);
        if (mx >= barX && mx < barX + BAR + 7 + font.width(taken()) && my >= barAt - 2 && my < barAt + 11) tip = List.of(tr(picked.equals(FOOD) ? "taken.tip.food" : "taken.tip").split("\\|"));
    }
}
