package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.StallShots;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.civ.rival.WeaponOrders;
import dev.primordia.core.civ.rival.WorkshopRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.civ.war.YardSearch;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.client.editor.WeaponDrawing;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.MarketPayload;
import dev.primordia.neoforge.network.MarketTradePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A city's market (docs/city-prices.md): open ground with the keeper's counter at the left and the player's cart at the right
 * ({@link StallShots}), and a crate on them for each good. What is in the trade lies in the cart in gold. The words turn to the weapons the
 * player could sell, and to those the city has ordered. Nothing changes hands until Trade.
 */
public class MarketScreen extends TroopYardScreen {
    private static final String KEEPER = "keeper", YOU = "you", STALL = "s:", CART = "c:", ARMS = "w:", ORDER = "o:", PAGE = "page:";
    private static final int LINE_H = 12;
    private static final double CHEAP = 0.85, DEAR = 1.25;

    /** What lies on the tables. */
    private enum Tab { GOODS, WEAPONS, ORDERS }

    private MarketPayload market;
    /** Crates in the trade: above 0 bought, below 0 sold. */
    private final Map<String, Integer> deal = new LinkedHashMap<>();
    /** Your weapons in the trade. The city takes them and has none to sell. */
    private final Set<UUID> arms = new LinkedHashSet<>();
    private final WeaponDrawing art = new WeaponDrawing();
    private Tab tab = Tab.GOODS;
    /** What is chosen: a good on the counter or in the cart, a weapon or an order. */
    private String picked = "";
    /** The first crate shown of each side. */
    private final int[] first = new int[2];
    private final BlockPos feet;

    public MarketScreen(MarketPayload market) {
        super(Component.literal(Tidepool.tr("market.title", market.city())));
        this.market = market;
        feet = Minecraft.getInstance().player.blockPosition();
    }

    /** Opens the market, or shows how it stands after a trade. */
    public static void open(MarketPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MarketScreen s && s.market.entity() == msg.entity()) {
            s.market = msg;
            s.deal.clear();
            s.arms.clear();
            s.rebuildWidgets();
        } else mc.setScreen(new MarketScreen(msg));
    }

    // ---- the trade --------------------------------------------------------------------------------------------------

    private CityGoods.Good good(MarketPayload.Row r) {
        return new CityGoods.Good(r.item(), r.stock(), r.supply(), r.need(), r.usual(), market.markUp());
    }

    private int inDeal(MarketPayload.Row r) { return deal.getOrDefault(r.item(), 0); }

    /** The goods in a list: all there is of them on that side, with the trade as it stands. */
    private List<MarketPayload.Row> list(boolean mine) {
        List<MarketPayload.Row> out = new ArrayList<>();
        for (MarketPayload.Row r : market.rows()) if (mine ? r.mine() > 0 || inDeal(r) > 0 : good(r).whole() > 0 || inDeal(r) < 0) out.add(r);
        // The best deals first, by the prices the market opened with, so that no row moves under the pointer.
        java.util.Comparator<MarketPayload.Row> cheap = java.util.Comparator.comparingDouble(r -> good(r).ratioAt(0));
        out.sort(mine ? cheap.reversed() : cheap);
        return out;
    }

    /** Weapons nobody wears, dearest first: yours, or those of them in the trade. */
    private List<Weapon> weapons(boolean mine) {
        return ClientWeapons.book().weapons().stream().filter(w -> w.wearer().isEmpty() && arms.contains(w.id()) != mine)
                .sorted(java.util.Comparator.<Weapon>comparingInt(w -> -WeaponOrders.sell(market.orders(), List.of(w)).total()).thenComparing(Weapon::id)).toList();
    }

    private WeaponOrders.Sale sale() { return WeaponOrders.sell(market.orders(), weapons(false)); }

    /** What a weapon brings in the trade as it stands, or would add to it. */
    private int price(Weapon w) {
        if (arms.contains(w.id())) return sale().prices().get(w.id());
        List<Weapon> with = new ArrayList<>(weapons(false));
        with.add(w);
        return WeaponOrders.sell(market.orders(), with).total() - sale().total();
    }

    /** Whether an order takes this weapon, in the trade or if it were added to it. */
    private boolean ordered(Weapon w) {
        List<Weapon> with = new ArrayList<>(weapons(false));
        if (!arms.contains(w.id())) with.add(w);
        return WeaponOrders.sell(market.orders(), with).filled().containsKey(w.id());
    }

    /** The weapon in the trade that fills an order, or null. */
    private Weapon filling(WeaponOrders.Order o) {
        var filled = sale().filled();
        return weapons(false).stream().filter(w -> Integer.valueOf(o.round()).equals(filled.get(w.id()))).findFirst().orElse(null);
    }

    /** The weapon of yours that an order would take and pay the most for, or null. */
    private Weapon fitting(WeaponOrders.Order o) {
        return weapons(true).stream().filter(w -> o.fits(w.design(), w.quality())).max(java.util.Comparator.comparingInt(w -> o.pays(w.design(), w.quality()))).orElse(null);
    }

    private int crates(boolean sold) {
        return deal.values().stream().mapToInt(n -> Math.max(0, sold ? -n : n)).sum();
    }

    private int gets() {
        int sum = 0;
        for (MarketPayload.Row r : market.rows()) if (inDeal(r) < 0) sum += good(r).paysFor(-inDeal(r));
        return sum + sale().total();
    }

    private int costs() {
        int sum = 0;
        for (MarketPayload.Row r : market.rows()) if (inDeal(r) > 0) sum += good(r).asksFor(inDeal(r));
        return sum;
    }

    /** Why the trade can't be made, or "". */
    private String trouble() {
        int gain = gets() - costs();
        return gain - sale().ordered() > market.keeper() ? Tidepool.tr("market.keeper_short") : -gain > market.purse() ? Tidepool.tr("market.you_short")
                : crates(false) - crates(true) > market.free() ? Tidepool.tr("market.no_room") : "";
    }

    private boolean nothing() { return deal.isEmpty() && weapons(false).isEmpty(); }

    private void send() {
        if (nothing() || !trouble().isEmpty()) return;
        PacketDistributor.sendToServer(new MarketTradePayload(market.entity(), new LinkedHashMap<>(deal), weapons(false).stream().map(Weapon::id).collect(java.util.stream.Collectors.toSet()), gets(), costs()));
    }

    private void reset() {
        deal.clear();
        arms.clear();
        rebuildWidgets();
    }

    /** Which way more crates of a good go: 1 to the player, -1 to the city. A good in neither pile goes away from the side it was chosen on. */
    private int way(MarketPayload.Row r) { return inDeal(r) != 0 ? Integer.signum(inDeal(r)) : picked.startsWith(CART) ? -1 : 1; }

    private int most(MarketPayload.Row r, int way) { return way > 0 ? good(r).whole() : r.mine(); }

    private void put(MarketPayload.Row r, int n) {
        if (n == 0) deal.remove(r.item());
        else deal.put(r.item(), n);
    }

    private void move(MarketPayload.Row r, int by) {
        int way = way(r);
        put(r, way * Math.clamp(Math.abs(inDeal(r)) + by, 0, most(r, way)));
        rebuildWidgets();
    }

    /** As many as there are, or as can be paid for and carried. */
    private void all(MarketPayload.Row r) {
        int way = way(r), low = Math.abs(inDeal(r)), high = most(r, way);
        while (low < high) {
            int n = (low + high + 1) / 2;
            put(r, way * n);
            if (trouble().isEmpty()) low = n;
            else high = n - 1;
        }
        put(r, way * low);
        rebuildWidgets();
    }

    private void move(Weapon w) {
        if (!arms.remove(w.id())) arms.add(w.id());
        rebuildWidgets();
    }

    /** Puts your weapon for an order in the trade, or takes it back. */
    private void move(WeaponOrders.Order o) {
        Weapon in = filling(o), w = in == null ? fitting(o) : in;
        if (w != null) move(w);
    }

    // ---- what is chosen ---------------------------------------------------------------------------------------------

    private static String id(WeaponOrders.Order o) { return ORDER + o.round(); }

    private static String id(Weapon w) { return ARMS + w.id(); }

    /** What lies on a side's table, by id. */
    private List<String> side(boolean cart) {
        return switch (tab) {
            case GOODS -> list(cart).stream().map(r -> (cart ? CART : STALL) + r.item()).toList();
            case WEAPONS -> weapons(cart).stream().map(MarketScreen::id).toList();
            case ORDERS -> cart ? weapons(true).stream().map(MarketScreen::id).toList() : market.orders().stream().map(MarketScreen::id).toList();
        };
    }

    @Nullable
    private MarketPayload.Row row() {
        return !picked.startsWith(STALL) && !picked.startsWith(CART) ? null : row(picked);
    }

    @Nullable
    private MarketPayload.Row row(String id) {
        return market.rows().stream().filter(r -> r.item().equals(id.substring(2))).findFirst().orElse(null);
    }

    @Nullable
    private Weapon weapon(String id) {
        return !id.startsWith(ARMS) ? null : ClientWeapons.book().weapons().stream().filter(w -> w.wearer().isEmpty() && id(w).equals(id)).findFirst().orElse(null);
    }

    @Nullable
    private WeaponOrders.Order order(String id) { return market.orders().stream().filter(o -> id(o).equals(id)).findFirst().orElse(null); }

    @Override
    List<String> ids() {
        List<String> out = new ArrayList<>(side(false));
        out.addAll(side(true));
        return out;
    }

    @Override
    String chosen() { return picked; }

    /** A second click on a crate puts one more in the trade, and on a weapon or an order the weapon. */
    @Override
    void press(String id) {
        if (id.startsWith(PAGE)) {
            int side = id.charAt(PAGE.length()) - '0';
            first[side] += (id.endsWith("+") ? 1 : -1) * fits();
            picked = side(side == 1).get(Math.clamp(first[side], 0, side(side == 1).size() - 1));
            rebuildWidgets();
        } else if (!id.equals(picked)) {
            picked = id;
            rebuildWidgets();
        } else if (row() != null) move(row(), 1);
        else if (weapon(id) != null) move(weapon(id));
        else if (order(id) != null) move(order(id));
    }

    @Override
    void step(int by) {
        List<String> all = ids();
        if (all.isEmpty()) return;
        picked = all.get(Math.floorMod(all.indexOf(picked) + by, all.size()));
        rebuildWidgets();
    }

    private void show(Tab t) {
        tab = t;
        picked = "";
        first[0] = first[1] = 0;
        rebuildWidgets();
    }

    /** Something is always chosen, as long as there is anything, and it is in sight. */
    private void settle() {
        List<String> all = ids();
        if (!all.contains(picked)) {
            String other = picked.startsWith(STALL) ? CART + picked.substring(2) : picked.startsWith(CART) ? STALL + picked.substring(2) : "";
            picked = all.contains(other) ? other : all.isEmpty() ? "" : all.getFirst();
        }
        for (int i = 0; i < 2; i++) {
            List<String> side = side(i == 1);
            int at = side.indexOf(picked);
            if (at >= 0 && (at < first[i] || at >= first[i] + fits())) first[i] = at / fits() * fits();
            first[i] = Math.clamp(first[i], 0, Math.max(0, side.size() - fits()));
        }
    }

    // ---- the counter and the cart -----------------------------------------------------------------------------------

    @Override
    BlockPos place() { return feet; }

    @Override
    Set<UUID> people() { return Set.of(); }

    @Override
    int fits() { return StallShots.fits(w); }

    /** How much higher than the plain view the others are. */
    private static final double[] LIFTS = {0, 2, 4.5};

    @Nullable private Entity keeper;

    @Override
    void gather() {
        double aspect = (double) width / Math.max(1, height), half = StallShots.half(fits());
        if (yard == null) {
            int fits = fits();
            yard = MusterYard.find(null, half, aspect, new YardSearch.Views() {
                @Override
                public int count() { return LIFTS.length; }

                @Override
                public CampShots.Shot at(double[] middle, double[] dir, int view) { return StallShots.shot(middle, dir, fits, aspect, LIFTS[view]); }

                @Override
                public double cost(int view) { return 0.02 * LIFTS[view]; }
            });
        }
        CampShots.Shot shot = StallShots.shot(yard.middle(), yard.dir(), fits(), aspect, LIFTS[yard.view()]);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>();
        if (keeper == null) keeper = minecraft.level.getEntity(market.entity());
        if (keeper instanceof CreatureEntity c && c.genome().isPresent()) stand(cast, now, KEEPER, c, floor(at(StallShots.keeper())), shot.eye(), whole(c) * (float) Math.min(1, StallShots.KEEPER / tall(c)));
        CreatureEntity you = made("market:you", ClientForms.self().map(f -> f.genome).orElse(null));
        if (you != null) {
            double[] at = StallShots.player(fits());
            stand(cast, now, YOU, you, floor(at(at)), at(new double[]{0, at[1] - 0.6}), whole(you) * (float) Math.min(1, StallShots.PLAYER / tall(you)));
        }
        // Whoever walks about there would stand in the counter, and the keeper would be there twice.
        Vec3 middle = new Vec3(yard.middle()[0], yard.middle()[1], yard.middle()[2]);
        for (Entity e : minecraft.level.entitiesForRendering()) if (e instanceof CreatureEntity && (e == keeper || e.position().closerThan(middle, half + 2))) out.add(e.getId());
        cast(cast, now, out, shot.eye());
        CampView.ghost(List.of());
        CampView.more(this::tables);
    }

    private double[] at(double[] spot) { return CampShots.spot(yard.middle(), yard.dir(), spot[0], spot[1]); }

    /** Over the foot of the crate {@code i} of those that are shown. */
    private Vec3 crate(boolean cart, int i, double up) {
        double[] c = StallShots.crate(cart, i, fits()), at = at(c);
        return new Vec3(at[0], at[1] + c[2] + up, at[2]);
    }

    private void tables(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (yard == null || minecraft == null || minecraft.level == null) return;
        double[] m = yard.middle(), dir = yard.dir();
        int light = LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(m[0], m[1] + 1.2, m[2])), n = fits();
        double wide = n * StallShots.APART, deep = StallShots.DEEP, left = StallShots.from(false, n), right = StallShots.from(true, n);
        pose.pushPose();
        pose.translate(m[0] - cam.x, m[1] - cam.y, m[2] - cam.z);
        pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(dir[0], dir[1])))); // from here on x is to the right and z to the viewer
        BlockState dark = Blocks.DARK_OAK_PLANKS.defaultBlockState(), log = Blocks.DARK_OAK_LOG.defaultBlockState();
        for (int i = 0; i < n; i++) {
            double x = left + i * StallShots.APART, y = right + i * StallShots.APART, a = StallShots.APART;
            block(pose, buffers, light, Blocks.SPRUCE_PLANKS.defaultBlockState(), x, 0, -deep / 2 + 0.06, a, StallShots.COUNTER - 0.14, deep - 0.12);
            block(pose, buffers, light, Blocks.OAK_PLANKS.defaultBlockState(), x, StallShots.COUNTER - 0.14, -deep / 2, a, 0.14, deep);
            for (int k = 0; k < 2; k++) // the awning at the back
                block(pose, buffers, light, ((2 * i + k) % 2 == 0 ? Blocks.RED_WOOL : Blocks.YELLOW_WOOL).defaultBlockState(), x + k * a / 2, 2.3, -1.9, a / 2, 0.2, 0.9);
            block(pose, buffers, light, dark, y, StallShots.CART - 0.16, -deep / 2, a, 0.16, deep);
            block(pose, buffers, light, log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), y, StallShots.CART, -deep / 2 - 0.1, a, 0.26, 0.1);
            block(pose, buffers, light, log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), y, StallShots.CART - 0.2, deep / 2, a, 0.28, 0.1);
        }
        for (double x : new double[]{left + 0.05, left + wide - 0.2}) block(pose, buffers, light, Blocks.SPRUCE_LOG.defaultBlockState(), x, 0, -1.55, 0.15, 2.3, 0.15);
        for (double x : new double[]{right + 0.35, right + wide - 1.15}) for (double z : new double[]{deep / 2 + 0.1, -deep / 2 - 0.25}) {
            block(pose, buffers, light, log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z), x, 0, z, 0.8, 0.8, 0.15);
            block(pose, buffers, light, Blocks.IRON_BLOCK.defaultBlockState(), x + 0.31, 0.31, z + 0.03, 0.18, 0.18, 0.16);
        }
        BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
        for (int side = 0; side < 2; side++) {
            List<String> all = side(side == 1);
            for (int i = 0; i < Math.min(n, all.size() - first[side]); i++) {
                String id = all.get(first[side] + i);
                double[] c = StallShots.crate(side == 1, i, n);
                double size = StallShots.CRATE * (id.equals(picked) ? 1.08 : 1);
                block(pose, buffers, light, barrel, c[1] - size / 2, c[2], -size / 2, size, size, size);
                if (id.startsWith(STALL) || id.startsWith(CART)) good(pose, buffers, light, stack(id.substring(2)), c[1], c[2] + size);
            }
        }
        pose.popPose();
    }

    /** What a crate holds, on top of it. */
    private void good(PoseStack pose, MultiBufferSource buffers, int light, ItemStack what, double x, double y) {
        boolean block = what.getItem() instanceof BlockItem && minecraft.getItemRenderer().getModel(what, minecraft.level, null, 0).isGui3d();
        pose.pushPose();
        pose.translate(x, y + (block ? 0.2 : 0.14), 0);
        if (block) pose.scale(0.8f, 0.8f, 0.8f);
        else { // it leans back a little, with its front to the viewer
            pose.mulPose(Axis.XP.rotationDegrees(-35));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.scale(0.55f, 0.55f, 0.55f);
        }
        minecraft.getItemRenderer().renderStatic(what, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, pose, buffers, minecraft.level, 0);
        pose.popPose();
    }

    @Override
    public void removed() {
        art.close();
        CampView.more(null);
    }

    // ---- the buttons ------------------------------------------------------------------------------------------------

    /** What the lines at the bottom say, and whether the buttons are beside them or under them. */
    private record Says(String text, int colour) {}

    private List<Says> says = List.of();
    private boolean beside = true;
    @Nullable private FinePress less, more;
    /** How long the mouse has been held on one of them. */
    private int held;
    private String count = "";
    private double countX;

    @Override
    double factsY() { return h - (beside ? 13 + LINE_H * Math.max(2, says.size()) : 34 + LINE_H * says.size()); }

    @Override
    double wordsY() { return factsY() - 17; }

    @Override
    double textY() { return factsY(); }

    @Override
    void buttons() {
        settle();
        MarketPayload.Row r = row();
        Weapon weapon = weapon(picked);
        WeaponOrders.Order o = order(picked);
        less = more = null;
        count = "";
        int gain = gets() - costs();
        FinePress trade = FinePress.gold(nothing() ? Tidepool.tr("market.trade") : gain == 0 ? Tidepool.tr("market.trade.even") : Tidepool.tr(gain > 0 ? "market.trade.get" : "market.trade.pay", Tidepool.number(Math.abs(gain))), this::send);
        trade.active = !nothing() && trouble().isEmpty();
        List<FinePress> end = new ArrayList<>();
        int number = 0;
        if (r != null) {
            int n = inDeal(r);
            count = Tidepool.tr(n == 0 ? "market.count.none" : n > 0 ? "market.count.buy" : "market.count.sell", Math.abs(n));
            number = Math.max(font.width(count), font.width(Tidepool.tr("market.count.sell", 88)));
            less = FinePress.word("-", () -> move(r, -1));
            less.active = n != 0;
            more = FinePress.word("+", () -> move(r, 1));
            more.active = Math.abs(n) < most(r, way(r));
            FinePress all = FinePress.word(Tidepool.tr("market.all"), () -> all(r));
            all.active = more.active;
            end.addAll(List.of(less, more, all));
        } else if (weapon != null) end.add(FinePress.plaque(Tidepool.tr(arms.contains(weapon.id()) ? "market.take_back" : "market.put_in"), () -> move(weapon)));
        else if (o != null && (filling(o) != null || fitting(o) != null)) end.add(FinePress.plaque(Tidepool.tr(filling(o) != null ? "market.take_back" : "market.put_in"), () -> move(o)));
        double wide = trade.wide() + end.stream().mapToInt(FinePress::wide).sum() + 14 * end.size() + (number == 0 ? 0 : number + 10);
        beside = w - 2 * EDGE - wide - 16 >= 260;
        says = says(beside ? w - 2 * EDGE - wide - 16 : w - 2 * EDGE);

        double x = w - EDGE - trade.wide();
        addRenderableWidget(trade).at(x, h - 26);
        for (int i = end.size() - 1; i >= 0; i--) {
            FinePress b = end.get(i);
            x -= 14 + b.wide();
            addRenderableWidget(b).at(x, h - (b.bone() ? 26 : 23));
            if (b == more) {
                x -= 10 + number;
                countX = x + number / 2.0 + 5;
            }
        }

        x = w - EDGE;
        FinePress back = FinePress.word(Tidepool.tr("market.reset"), this::reset);
        back.active = !nothing();
        for (FinePress b : List.of(FinePress.word(Tidepool.tr("talk.leave"), this::onClose), back)) {
            x -= addRenderableWidget(b).wide();
            b.at(x, wordsY());
            x -= 13;
        }
        words(List.of(FinePress.word(Tidepool.tr("market.goods"), () -> show(Tab.GOODS)).on(() -> tab == Tab.GOODS), FinePress.word(Tidepool.tr("market.weapons"), () -> show(Tab.WEAPONS)).on(() -> tab == Tab.WEAPONS),
                FinePress.word(Tidepool.tr("market.orders", market.orders().size()), () -> show(Tab.ORDERS)).on(() -> tab == Tab.ORDERS)), x);
    }

    /** Held down, the - and the + go on, and faster after a while. */
    @Override
    public void tick() {
        super.tick();
        MarketPayload.Row r = row();
        FinePress on = !minecraft.mouseHandler.isLeftPressed() || r == null ? null : over(less) ? less : over(more) ? more : null;
        held = on == null ? 0 : held + 1;
        if (held > 6 && on.active) move(r, (on == less ? -1 : 1) * (held > 30 ? 5 : 1));
    }

    private boolean over(@Nullable FinePress b) { return b != null && mx >= b.left() - 3 && mx < b.left() + b.wide() + 3 && my >= b.top() - 3 && my < b.top() + 11; }

    // ---- what is said about it --------------------------------------------------------------------------------------

    private List<Says> says(double room) {
        List<Says> out = new ArrayList<>();
        String why = trouble();
        if (!why.isEmpty()) say(out, why, BAD, room);
        MarketPayload.Row r = row();
        Weapon weapon = weapon(picked);
        WeaponOrders.Order o = order(picked);
        if (r != null) about(out, r, room);
        else if (weapon != null) about(out, weapon, room);
        else if (o != null) about(out, o, room);
        if (tab == Tab.GOODS && list(false).isEmpty()) say(out, Tidepool.tr("market.none_on_sale"), SOFT, room);
        if (tab == Tab.GOODS && list(true).isEmpty()) say(out, Tidepool.tr("market.none_yours"), SOFT, room);
        if (tab == Tab.WEAPONS && ids().isEmpty()) say(out, Tidepool.tr("market.none_weapons"), SOFT, room);
        if (tab == Tab.ORDERS && market.orders().isEmpty()) say(out, Tidepool.tr("market.none_ordered"), SOFT, room);
        return out;
    }

    private void say(List<Says> out, String text, int colour, double room) {
        for (var q : font.getSplitter().splitLines(text, (int) Math.max(60, room), Style.EMPTY)) out.add(new Says(q.getString().strip(), colour));
    }

    private void about(List<Says> out, MarketPayload.Row r, double room) {
        CityGoods.Good c = good(r);
        int n = inDeal(r);
        boolean sells = way(r) < 0;
        int now = sells ? c.pays(0) : c.asks(0), after = sells ? c.pays(Math.max(0, -n)) : c.asks(Math.max(0, n));
        String text = name(r.item()) + ". " + Tidepool.tr(sells ? "market.fact.yours" : "market.fact.here", Tidepool.number(sells ? r.mine() + n : c.whole() - n)) + " "
                + (n == 0 || now == after ? Tidepool.tr("market.fact.now", Tidepool.number(now), Tidepool.number(r.usual())) : Tidepool.tr("market.fact.after", Tidepool.number(now), Tidepool.number(after), Tidepool.number(r.usual())));
        if (r.tomorrow() >= 0) {
            CityGoods.Good then = new CityGoods.Good(r.item(), r.tomorrow(), r.tomorrowSupply(), r.need(), r.usual(), market.markUp());
            text += " " + Tidepool.tr("market.fact.tomorrow", Tidepool.number(sells ? then.pays(0) : then.asks(0)));
        }
        say(out, text, WHITE, room);
        if (!beside && !trouble().isEmpty()) return; // a small window has no room for all of it
        if (r.place().isEmpty()) say(out, Tidepool.tr("market.fact.nowhere"), SOFT, room);
        else {
            String seen = r.daysAgo() == 0 ? Tidepool.tr("market.seen_today") : r.daysAgo() == 1 ? Tidepool.tr("market.seen_yesterday") : Tidepool.tr("market.seen_days", r.daysAgo());
            say(out, Tidepool.tr("market.fact.place", r.place(), Tidepool.number(r.pays()), Tidepool.number(r.blocks())) + " " + seen, r.pays() > after ? GOOD : SOFT, room);
        }
    }

    /** A weapon, next to what you fight with now. */
    private void about(List<Says> out, Weapon weapon, double room) {
        say(out, WeaponDrawing.title(weapon) + ". " + Tidepool.tr(ordered(weapon) ? "market.weapon.ordered" : "market.weapon.pays", Tidepool.number(price(weapon))) + ".", WHITE, room);
        Genome own = ClientForms.self().map(f -> f.genome).orElse(null);
        if (own == null) return;
        WeaponCompare to = WeaponCompare.of(own, weapon.design(), weapon.quality());
        List<String> all = new ArrayList<>();
        for (WeaponCompare.Line l : to.lines()) {
            String was = String.format(java.util.Locale.ROOT, "%.1f", l.was()), is = String.format(java.util.Locale.ROOT, "%.1f", l.is());
            all.add(was.equals(is) ? Tidepool.tr("won." + l.key()) + " " + is : Tidepool.tr("market.weapon.line", Tidepool.tr("won." + l.key()), is, was));
        }
        say(out, to.than() + ": " + String.join(", ", all) + ".", SOFT, room);
    }

    /** An order: what fits it, how long it stays open, and whether you have or can make one. */
    private void about(List<Says> out, WeaponOrders.Order o, double room) {
        Weapon in = filling(o), have = in == null ? fitting(o) : in;
        say(out, WeaponDrawing.title(o.likely()) + ". " + Tidepool.tr("market.order.fits", Tidepool.tr("shape.family." + o.blade().family.id())) + ". "
                + Tidepool.tr(have == null ? "market.order.about" : "market.order.pays", Tidepool.number(pays(o, have))) + ".", WHITE, room);
        say(out, Tidepool.tr("market.order." + yours(o, in, have)) + " " + (o.days() <= 1 ? Tidepool.tr("market.order.last_day") : Tidepool.tr("market.order.days", o.days())) + ".", have != null ? GOOD : SOFT, room);
    }

    /** How you stand with an order, for the words that say so. */
    private String yours(WeaponOrders.Order o, Weapon in, Weapon w) {
        if (in != null) return "in_trade";
        if (w != null) return "have";
        var book = ClientWeapons.book();
        if (book.weapons().stream().anyMatch(x -> x.wearer().isPresent() && o.fits(x.design(), x.quality()))) return "worn";
        if (book.weapons().stream().anyMatch(x -> x.design().blade() == o.blade())) return "poor";
        return book.knows(o.blade()) ? "can_make" : "unknown";
    }

    /** What an order pays for your weapon, or for a likely one while you have none. */
    private static int pays(WeaponOrders.Order o, Weapon w) {
        return w == null ? o.pays(o.likely(), dev.primordia.core.weapon.Quality.PLAIN) : o.pays(w.design(), w.quality());
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    private Genome body() { return WeaponDrawing.holder(ClientForms.self().map(f -> f.genome).stream()); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        art.frame(g, body());
        super.render(g, mouseX, mouseY, pt);
    }

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, getTitle().getString(), false);
        double y = titleY() + 15;
        say(f, Tidepool.tr("market.each"), EDGE, y, false, SOFT, List::of);
        say(f, Tidepool.tr("market.rank", market.trading()), EDGE, y + LINE, false, SOFT, this::rankLines);
        int after = market.purse() + gets() - costs(), room = market.free() - crates(false) + crates(true);
        title(f, Tidepool.tr("market.purse", Tidepool.number(market.purse())), true);
        if (after != market.purse()) {
            say(f, Tidepool.tr("market.after", Tidepool.number(after)), w - EDGE, y, true, after > market.purse() ? GOOD : after < 0 ? BAD : SOFT, List::of);
            y += LINE;
        }
        say(f, Tidepool.tr("market.room", Math.max(0, room)), w - EDGE, y, true, room < 0 ? BAD : SOFT, () -> List.of(Tidepool.tr("market.room.why"), Tidepool.tr(market.deliveries() < 0 ? "market.no_route" : market.deliveries() == 0 ? "market.route_full" : "market.route_left", market.deliveries())));

        for (int i = 0; i < says.size(); i++) f.say(Component.literal(says.get(i).text()), EDGE, factsY() + i * LINE_H, says.get(i).colour(), 0);
        if (!count.isEmpty()) f.say(Component.literal(count), countX, h - 23, inTrade() ? GOLD : WHITE, 0.5);

        int left = market.keeper() - (gets() - costs() - sale().ordered());
        for (Standing s : standing) if (s.id().equals(KEEPER))
            tag(s.feet().add(0, s.tall() + 0.25, 0), Tidepool.tr("market.keeper"), WHITE, Tidepool.tr("market.spends", Tidepool.number(Math.max(0, left))), left < 0 ? BAD : SOFT, false, "");
        for (int side = 0; side < 2; side++) crates(f, side == 1, hot);
    }

    private boolean inTrade() { return row() != null && inDeal(row()) != 0; }

    /** What the crates of a side hold: a name where there is room for it, and always the price. */
    private void crates(Fine f, boolean cart, @Nullable String hot) {
        List<String> all = side(cart);
        int from = first[cart ? 1 : 0], to = Math.min(all.size(), from + fits());
        for (int i = from; i < to; i++) {
            String id = all.get(i);
            Vec3 top = crate(cart, i - from, StallShots.CRATE), middle = crate(cart, i - from, StallShots.CRATE / 2);
            double apart = CampView.perBlock(middle) * h * StallShots.APART - 3;
            boolean full = id.equals(picked) || id.equals(hot);
            Label l = label(id, cart);
            String name = l.name() + (l.more().isEmpty() ? "" : " " + l.more());
            thing(middle.add(0, 0.12, 0), StallShots.CRATE * 1.5, id);
            Design drawn = l.drawn();
            double[] at = drawn == null ? null : on(top.add(0, 0.16, 0));
            if (at != null) {
                f.g.flush();
                art.whole(f.g, body(), drawn, (int) Math.round(at[0] * w), (int) Math.round(at[1] * h), (int) Math.clamp(CampView.perBlock(top) * h * 0.62, 12, 64));
            }
            Vec3 over = top.add(0, drawn == null ? 0.46 : 0.52, 0);
            if (full || font.width(name) + 8 <= apart) tag(over, name, l.gold() ? GOLD : WHITE, l.under(), l.colour(), id.equals(picked), id);
            else if (!l.more().isEmpty()) tag(over, l.more(), GOLD, l.price(), l.colour(), false, id);
            else tag(over, l.price(), l.colour(), "", 0, false, id);
        }
        // There are more of them than there is room for: the way to those is at the ends of the table.
        double[] start = StallShots.crate(cart, 0, fits()), end = StallShots.crate(cart, fits() - 1, fits());
        String page = PAGE + (cart ? 1 : 0);
        if (from > 0) more(start, Tidepool.tr("market.more_before", from), page + "-");
        if (to < all.size()) more(end, Tidepool.tr("market.more_after", all.size() - to), page + "+");
    }

    private void more(double[] spot, String text, String id) {
        double[] at = at(new double[]{StallShots.DEEP / 2 + 0.2, spot[1]});
        tag(new Vec3(at[0], at[1] + 0.3, at[2]), text, SOFT, "", 0, false, id);
    }

    /** What is written over a crate: {@code more} is how many of it are in the trade, {@code drawn} the weapon that lies there. */
    private record Label(String name, String more, String price, String under, int colour, boolean gold, @Nullable Design drawn) {}

    private Label label(String id, boolean cart) {
        MarketPayload.Row r = id.startsWith(STALL) || id.startsWith(CART) ? row(id) : null;
        if (r != null) {
            CityGoods.Good c = good(r);
            int n = inDeal(r);
            boolean traded = cart && n != 0;
            if (traded) {
                String sum = Tidepool.number(n > 0 ? c.asksFor(n) : c.paysFor(-n));
                return new Label(name(r.item()), (n > 0 ? "+" : "-") + Math.abs(n), sum, sum, SOFT, true, null);
            }
            String price = Tidepool.number(cart ? c.pays(0) : c.asks(Math.max(0, n)));
            double ratio = c.ratioAt(-n);
            int mood = ratio < CHEAP ? -1 : ratio > DEAR ? 1 : 0;
            return new Label(name(r.item()), "", price, mood == 0 ? price : Tidepool.tr(mood < 0 ? "market.is_low" : "market.is_high", price), mood == 0 ? SOFT : (mood > 0) == cart ? GOOD : BAD, false, null);
        }
        Weapon weapon = weapon(id);
        if (weapon != null) {
            String price = Tidepool.number(price(weapon));
            return new Label(WeaponDrawing.title(weapon), "", price, price, ordered(weapon) ? GOOD : SOFT, arms.contains(weapon.id()), weapon.design());
        }
        WeaponOrders.Order o = order(id);
        if (o == null) return new Label("", "", "", "", SOFT, false, null);
        Weapon in = filling(o), have = in == null ? fitting(o) : in;
        String price = Tidepool.number(pays(o, have));
        return new Label(WeaponDrawing.title(o.likely()), "", price, price, have != null ? GOOD : SOFT, in != null, in == null ? o.likely() : in.design());
    }

    /** The keeper's cut, in words: the market's own is already this player's, and with more Trading it is less. */
    private String cut(double trading) {
        double now = market.trading();
        return String.format(java.util.Locale.ROOT, "%.1f%%", 100 * TradeRank.cut(market.markUp() * (1 + TradeRank.SKILL * now), Math.max(now, trading)));
    }

    private int rank() { return TradeRank.of(market.trading()); }

    /** What your Trading does for you, and what the next one takes. */
    private List<String> rankLines() {
        List<String> out = new ArrayList<>(List.of(Tidepool.tr("market.rank", market.trading())));
        for (int r = 1; r <= Math.min(rank(), TradeRank.NEWS); r++) out.add("+ " + Tidepool.tr("market.rank." + r));
        if (rank() >= TradeRank.BEST) out.add("+ " + Tidepool.tr("market.rank." + TradeRank.BEST));
        if (rank() > 0) out.add("+ " + Tidepool.tr("market.rank.each", cut(0), WorkshopRules.most(rank())));
        if (rank() < TradeRank.BEST) {
            out.add(Tidepool.tr("market.rank.next", TradeRank.STEP * (rank() + 1)));
            if (rank() < TradeRank.NEWS || rank() + 1 == TradeRank.BEST) out.add(Tidepool.tr("market.rank." + (rank() + 1)));
            out.add(Tidepool.tr("market.rank.each", cut(TradeRank.STEP * (rank() + 1)), WorkshopRules.most(rank() + 1)));
        }
        return out;
    }

    private static ItemStack stack(String item) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)));
    }

    private static String name(String item) {
        return stack(item).getHoverName().getString();
    }

    /** Puts the first goods of each side in the trade (screenshots). */
    void forShots() {
        show(Tab.GOODS);
        for (boolean cart : new boolean[]{true, false}) list(cart).stream().filter(r -> inDeal(r) == 0).findFirst().ifPresent(r -> {
            picked = (cart ? CART : STALL) + r.item();
            move(r, 2);
        });
        weapons(true).stream().findFirst().ifPresent(this::move);
    }

    /** The orders, with the first of them filled if you have a weapon for it (screenshots). */
    void forShotsOrders() {
        show(Tab.ORDERS);
        market.orders().stream().filter(o -> fitting(o) != null).findFirst().ifPresent(this::move);
    }
}
