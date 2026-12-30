package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.ChiefFace;
import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.war.YardSearch;
import dev.primordia.core.tribe.CampShots;
import dev.primordia.core.tribe.SwapShots;
import dev.primordia.core.tribe.TribeMarket;
import dev.primordia.core.tribe.TribeMarket.Face;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.TribeSwapPayload;
import dev.primordia.neoforge.network.TribeTradePayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Swapping goods with a rival tribe's chief (docs/tribe-market.md): two mats on the ground with a crate on them for each good
 * ({@link SwapShots}), and the chief between them, whose face says what it makes of the swap as it is laid out ({@link ChiefFace}). There is no
 * number for what a crate is worth. Nothing changes hands until Trade, and what the chief turns down costs nothing.
 */
public class TribeTradeScreen extends TroopYardScreen {
    private static final String CHIEF = "chief", YOU = "you", TRADER = "trader", THEIRS = "t:", MINE = "m:", PAGE = "page:";
    private static final int LINE_H = 12;

    private TribeTradePayload market;
    private TribeMarket.Stock stock;
    /** Crates laid down, by item: of the player's and of the tribe's. */
    private final Map<String, Integer> yours = new LinkedHashMap<>(), theirs = new LinkedHashMap<>();
    /** What is chosen: a good on one of the mats. */
    private String picked = "";
    /** The first of the player's crates that is shown. */
    private int first;
    private final BlockPos feet;
    /** What the chief thought before and thinks now, and since when. */
    private Face was = Face.WAITING, is = Face.WAITING;
    private long since = Util.getMillis();

    public TribeTradeScreen(TribeTradePayload market) {
        super(Component.literal(Tidepool.tr("tribe_trade.title", market.tribe())));
        take(market);
        feet = Minecraft.getInstance().player.blockPosition();
    }

    /** Lays the mats out, or shows how they are after a swap. */
    public static void open(TribeTradePayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof TribeTradeScreen s && s.market.entity() == msg.entity()) {
            s.take(msg);
            s.reset();
        } else mc.setScreen(new TribeTradeScreen(msg));
    }

    private void take(TribeTradePayload msg) {
        market = msg;
        Map<String, CityGoods.Held> goods = new HashMap<>();
        for (TribeTradePayload.Row r : msg.rows()) goods.put(r.item(), new CityGoods.Held(r.stock(), r.supply()));
        stock = new TribeMarket.Stock(goods, 0);
    }

    @Override
    Theme theme() { return Theme.TRIBE; }

    // ---- the swap ---------------------------------------------------------------------------------------------------

    private Map<String, Integer> laid(boolean mine) { return mine ? yours : theirs; }

    private static boolean mine(String id) { return id.startsWith(MINE); }

    private int inSwap(String id) { return laid(mine(id)).getOrDefault(id.substring(2), 0); }

    /** Crates there are of it on that side, laid down or not. */
    private int most(String id) {
        String item = id.substring(2);
        return mine(id) ? market.rows().stream().filter(r -> r.item().equals(item)).mapToInt(TribeTradePayload.Row::mine).findFirst().orElse(0) : TribeMarket.good(stock, item).whole();
    }

    /** What lies on a mat. What a tribe sells itself it has no use for from the player. */
    private List<String> side(boolean mine) {
        if (!mine) return market.has().stream().map(g -> THEIRS + g).toList();
        List<String> out = new ArrayList<>();
        for (TribeTradePayload.Row r : market.rows()) if (r.mine() > 0 && !market.has().contains(r.item())) out.add(MINE + r.item());
        // What it wants most first, by how it stood when the mats were laid out, so that nothing moves under the pointer.
        out.sort(java.util.Comparator.comparingDouble((String id) -> -TribeMarket.good(stock, id.substring(2)).ratioAt(0)));
        return out;
    }

    private Face face() { return TribeMarket.face(stock, yours, theirs); }

    private int room() { return market.room() + sum(yours) - sum(theirs); }

    private static int sum(Map<String, Integer> of) { return of.values().stream().mapToInt(Integer::intValue).sum(); }

    private boolean nothing() { return yours.isEmpty() && theirs.isEmpty(); }

    private void send() {
        if (face().trades() && room() >= 0) PacketDistributor.sendToServer(new TribeSwapPayload(market.entity(), new LinkedHashMap<>(yours), new LinkedHashMap<>(theirs)));
    }

    private void reset() {
        yours.clear();
        theirs.clear();
        changed();
    }

    private void move(String id, int by) {
        int n = Math.clamp(inSwap(id) + by, 0, most(id));
        if (n == 0) laid(mine(id)).remove(id.substring(2));
        else laid(mine(id)).put(id.substring(2), n);
        changed();
    }

    private void changed() {
        Face now = face();
        if (now != is) {
            was = is;
            is = now;
            since = Util.getMillis();
        }
        rebuildWidgets();
    }

    private double thinks() { return (Util.getMillis() - since) / 1000.0; }

    // ---- what is chosen ---------------------------------------------------------------------------------------------

    @Override
    List<String> ids() {
        List<String> out = new ArrayList<>(side(false));
        out.addAll(side(true));
        return out;
    }

    @Override
    String chosen() { return picked; }

    /** A second click on a crate lays one more of them down. */
    @Override
    void press(String id) {
        if (id.startsWith(PAGE)) {
            List<String> all = side(true);
            picked = all.get(Math.clamp(first + (id.endsWith("+") ? 1 : -1) * fits(), 0, all.size() - 1));
            rebuildWidgets();
        } else if (!id.equals(picked)) {
            picked = id;
            rebuildWidgets();
        } else move(id, 1);
    }

    @Override
    void step(int by) {
        List<String> all = ids();
        if (all.isEmpty()) return;
        picked = all.get(Math.floorMod(all.indexOf(picked) + by, all.size()));
        rebuildWidgets();
    }

    /** Something is always chosen, and it is in sight. */
    private void settle() {
        List<String> all = ids(), side = side(true);
        if (!all.contains(picked)) picked = all.isEmpty() ? "" : all.getFirst();
        int at = side.indexOf(picked);
        if (at >= 0 && (at < first || at >= first + fits())) first = at / fits() * fits();
        first = Math.clamp(first, 0, Math.max(0, side.size() - fits()));
    }

    // ---- the mats ---------------------------------------------------------------------------------------------------

    @Override
    BlockPos place() { return feet; }

    @Override
    Set<UUID> people() { return Set.of(); }

    @Override
    int fits() { return SwapShots.fits(w); }

    /** How much higher than the plain view the others are. */
    private static final double[] LIFTS = {0, 2, 4.5};

    @Nullable private Entity chief, trader;

    @Override
    void gather() {
        double aspect = (double) width / Math.max(1, height);
        int fits = fits();
        if (yard == null) yard = MusterYard.find(null, SwapShots.half(fits), aspect, new YardSearch.Views() {
            @Override
            public int count() { return LIFTS.length; }

            @Override
            public CampShots.Shot at(double[] middle, double[] dir, int view) { return SwapShots.shot(middle, dir, fits, aspect, LIFTS[view]); }

            @Override
            public double cost(int view) { return 0.02 * LIFTS[view]; }
        });
        CampShots.Shot shot = SwapShots.shot(yard.middle(), yard.dir(), fits, aspect, LIFTS[yard.view()]);
        CampView.to(shot);
        List<CampView.Stands> cast = new ArrayList<>();
        List<Standing> now = new ArrayList<>();
        Set<Integer> out = new HashSet<>(others()); // whoever walks about there would stand in the mats, or be there twice
        if (chief == null) chief = minecraft.level.getEntity(market.entity());
        if (trader == null) trader = minecraft.level.getEntity(market.trader());
        if (chief instanceof CreatureEntity c && c.genome().isPresent()) {
            stand(cast, now, CHIEF, c, floor(at(SwapShots.chief(fits))), shot.eye(), scale(c, SwapShots.CHIEF));
            cast.set(cast.size() - 1, cast.getLast().showing(() -> new CampView.Shows(ChiefFace.pose(was, is, thinks()), ChiefFace.eyes(is), (float) ChiefFace.turned(was, is, thinks()))));
            out.add(c.getId());
        }
        double[] middle = at(new double[]{0, SwapShots.between(fits)});
        CreatureEntity you = made("tribe_trade:you", ClientForms.self().map(f -> f.genome).orElse(null));
        if (you != null) stand(cast, now, YOU, you, floor(at(SwapShots.player(fits))), middle, scale(you, SwapShots.PLAYER));
        if (trader instanceof CreatureEntity c && c.genome().isPresent()) {
            stand(cast, now, TRADER, c, floor(at(SwapShots.trader(fits))), shot.eye(), scale(c, SwapShots.TRADER));
            out.add(c.getId());
        }
        cast(cast, now, out, shot.eye());
        CampView.ghost(List.of());
        CampView.more(this::mats);
    }

    private static float scale(CreatureEntity c, double most) { return whole(c) * (float) Math.min(1, most / tall(c)); }

    private double[] at(double[] spot) { return CampShots.spot(yard.middle(), yard.dir(), spot[0], spot[1]); }

    /** Over the foot of the crate {@code i} of those that are shown. */
    private Vec3 crate(boolean mine, int i, double up) {
        double[] at = at(SwapShots.crate(mine, i, fits()));
        return new Vec3(at[0], at[1] + up, at[2]);
    }

    private void mats(PoseStack pose, Vec3 cam, MultiBufferSource.BufferSource buffers) {
        if (yard == null || minecraft == null || minecraft.level == null) return;
        double[] m = yard.middle(), dir = yard.dir();
        int light = LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(m[0], m[1] + 1.2, m[2])), n = fits();
        pose.pushPose();
        pose.translate(m[0] - cam.x, m[1] - cam.y, m[2] - cam.z);
        pose.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(dir[0], dir[1])))); // from here on x is to the right and z to the viewer
        mat(pose, buffers, light, SwapShots.from(false, n), SwapShots.THEIRS, Blocks.RED_WOOL, Blocks.PURPLE_WOOL);
        mat(pose, buffers, light, SwapShots.from(true, n), n, Blocks.BROWN_WOOL, Blocks.CYAN_WOOL);
        BlockState barrel = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
        for (boolean mine : new boolean[]{false, true}) {
            List<String> all = side(mine);
            for (int i = mine ? first : 0; i < Math.min(all.size(), mine ? first + n : SwapShots.THEIRS); i++) {
                String id = all.get(i);
                double x = SwapShots.crate(mine, i - (mine ? first : 0), n)[1], size = SwapShots.CRATE * (id.equals(picked) ? 1.08 : 1);
                if (most(id) == 0) continue; // sold out: its place on the mat is bare
                block(pose, buffers, light, barrel, x - size / 2, 0.06, -size / 2, size, size, size);
                good(pose, buffers, light, stack(id.substring(2)), x, 0.06 + size);
            }
        }
        pose.popPose();
    }

    /** A woven mat: a field with a border, a stripe along it and fringes at its long sides. */
    private void mat(PoseStack pose, MultiBufferSource buffers, int light, double x, int crates, Block field, Block edge) {
        double wide = crates * SwapShots.APART, d = SwapShots.DEEP;
        for (int i = 0; i < crates; i++) {
            double at = x + i * SwapShots.APART, a = SwapShots.APART, l = i == 0 ? 0.15 : 0, r = i == crates - 1 ? 0.15 : 0;
            block(pose, buffers, light, edge.defaultBlockState(), at, 0.005, -d / 2, a, 0.04, d);
            block(pose, buffers, light, field.defaultBlockState(), at + l, 0.01, -d / 2 + 0.15, a - l - r, 0.045, d - 0.3);
            block(pose, buffers, light, edge.defaultBlockState(), at + 2 * l, 0.01, -0.05, a - 2 * l - 2 * r, 0.05, 0.1);
        }
        for (double k = 0.1; k < wide - 0.05; k += 0.2) for (int s = -1; s <= 1; s += 2)
            block(pose, buffers, light, Blocks.WHITE_WOOL.defaultBlockState(), x + k - 0.03, 0.005, s < 0 ? -d / 2 - 0.12 : d / 2, 0.06, 0.02, 0.12);
    }

    @Override
    public void removed() { CampView.more(null); }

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
        less = more = null;
        count = "";
        FinePress trade = FinePress.gold(Tidepool.tr("tribe_trade.trade"), this::send);
        trade.active = face().trades() && room() >= 0;
        List<FinePress> end = new ArrayList<>();
        int number = 0;
        if (!picked.isEmpty()) {
            String id = picked;
            int n = inSwap(id);
            count = Tidepool.tr(n == 1 ? "tribe_trade.count.one" : "tribe_trade.count", n);
            number = Math.max(font.width(count), font.width(Tidepool.tr("tribe_trade.count", 88)));
            less = FinePress.word("-", () -> move(id, -1));
            less.active = n > 0;
            more = FinePress.word("+", () -> move(id, 1));
            more.active = n < most(id);
            end.addAll(List.of(less, more));
        }
        FinePress back = FinePress.word(Tidepool.tr("market.reset"), this::reset);
        back.active = !nothing();
        end.addAll(List.of(back, FinePress.word(Tidepool.tr("talk.leave"), this::onClose)));
        double wide = trade.wide() + end.stream().mapToInt(FinePress::wide).sum() + 14 * end.size() + (number == 0 ? 0 : number + 10);
        beside = w - 2 * EDGE - wide - 16 >= 240;
        says = says(beside ? w - 2 * EDGE - wide - 16 : w - 2 * EDGE);

        double x = w - EDGE - trade.wide();
        addRenderableWidget(trade).at(x, h - 26);
        for (int i = end.size() - 1; i >= 0; i--) {
            FinePress b = end.get(i);
            x -= 14 + b.wide();
            addRenderableWidget(b).at(x, h - 23);
            if (b == more) {
                x -= 10 + number;
                countX = x + number / 2.0 + 5;
            }
        }
    }

    /** Held down, the - and the + go on. */
    @Override
    public void tick() {
        super.tick();
        FinePress on = !minecraft.mouseHandler.isLeftPressed() || picked.isEmpty() ? null : over(less) ? less : over(more) ? more : null;
        held = on == null ? 0 : held + 1;
        if (held > 6 && on.active) move(picked, on == less ? -1 : 1);
    }

    private boolean over(@Nullable FinePress b) { return b != null && mx >= b.left() - 3 && mx < b.left() + b.wide() + 3 && my >= b.top() - 3 && my < b.top() + 11; }

    // ---- what is said about it --------------------------------------------------------------------------------------

    private List<Says> says(double room) {
        List<Says> out = new ArrayList<>();
        if (room() < 0) say(out, Tidepool.tr("market.no_room"), BAD, room);
        if (!picked.isEmpty()) {
            boolean mine = mine(picked);
            say(out, name(picked.substring(2)) + ". \u201C" + TribeMarket.word(stock, picked.substring(2)).says + "\u201D " + Tidepool.tr(mine ? "tribe_trade.yours" : "tribe_trade.here", most(picked)), WHITE, room);
            say(out, Tidepool.tr(mine ? "tribe_trade.cheaper" : "tribe_trade.dearer"), SOFT, room);
        }
        if (side(true).isEmpty()) say(out, Tidepool.tr("tribe_trade.none_yours"), SOFT, room);
        return out;
    }

    private void say(List<Says> out, String text, int colour, double room) {
        for (var q : font.getSplitter().splitLines(text, (int) Math.max(60, room), Style.EMPTY)) out.add(new Says(q.getString().strip(), colour));
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    @Override
    void draw(Fine f, float pt, @Nullable String hot) {
        title(f, getTitle().getString(), false);
        say(f, Tidepool.tr("tribe_trade.each"), EDGE, titleY() + 15, false, SOFT, List::of);
        int room = room();
        title(f, Tidepool.tr("market.room", Math.max(0, room)), true);
        for (int i = 0; i < says.size(); i++) f.say(Component.literal(says.get(i).text()), EDGE, factsY() + i * LINE_H, says.get(i).colour(), 0);
        if (!count.isEmpty()) f.say(Component.literal(count), countX, h - 23, inSwap(picked) > 0 ? GOLD : WHITE, 0.5);
        for (Standing s : standing) if (s.id().equals(CHIEF) && is != Face.WAITING)
            tag(s.feet().add(0, s.tall() + 0.3, 0), "\u201C" + Tidepool.tr("tribe_trade.says." + is.name().toLowerCase(java.util.Locale.ROOT)) + "\u201D", is.trades() ? GOOD : is == Face.FAR ? BAD : WHITE, "", 0, false, "");
        crates(false, hot);
        crates(true, hot);
    }

    /** What the crates of a mat hold: a name where there is room for it, how many are laid down in gold, and whether that is dear here. */
    private void crates(boolean mine, @Nullable String hot) {
        List<String> all = side(mine);
        int from = mine ? first : 0, to = Math.min(all.size(), from + (mine ? fits() : SwapShots.THEIRS));
        for (int i = from; i < to; i++) {
            String id = all.get(i), item = id.substring(2);
            int n = inSwap(id);
            Vec3 top = crate(mine, i - from, SwapShots.CRATE), middle = crate(mine, i - from, SwapShots.CRATE / 2);
            double apart = CampView.perBlock(middle) * h * SwapShots.APART - 3;
            thing(middle.add(0, 0.1, 0), SwapShots.CRATE * 1.5, id);
            var band = CityGoods.band(TribeMarket.good(stock, item).ratioAt(mine ? n : -n));
            int mood = Integer.signum(band.ordinal() - dev.primordia.core.civ.rival.PriceBand.FAIR.ordinal());
            boolean gone = most(id) == 0;
            String word = Tidepool.tr(gone ? "tribe_trade.gone" : "tribe_trade." + (mood < 0 ? "low" : mood > 0 ? "high" : "fair"));
            String name = name(item) + (n > 0 ? " " + n : "");
            boolean full = id.equals(picked) || id.equals(hot) || Math.max(font.width(name), font.width(word)) + 8 <= apart;
            tag(top.add(0, 0.5, 0), full ? name : n > 0 ? String.valueOf(n) : word, n > 0 ? GOLD : WHITE, full || n > 0 ? word : "", gone || mood == 0 ? SOFT : mood > 0 == mine ? GOOD : BAD, id.equals(picked), id);
        }
        if (!mine) return;
        // There are more of them than there is room for: the way to those is at the ends of the mat.
        if (from > 0) more(0, Tidepool.tr("market.more_before", from), PAGE + "-");
        if (to < all.size()) more(fits() - 1, Tidepool.tr("market.more_after", all.size() - to), PAGE + "+");
    }

    private void more(int i, String text, String id) {
        double[] at = at(new double[]{SwapShots.DEEP / 2 + 0.3, SwapShots.crate(true, i, fits())[1]});
        tag(new Vec3(at[0], at[1] + 0.2, at[2]), text, SOFT, "", 0, false, id);
    }

    private static ItemStack stack(String item) { return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item))); }

    private static String name(String item) { return stack(item).getHoverName().getString(); }
}
