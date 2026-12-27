package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.civ.rival.WeaponOrders;
import dev.primordia.core.civ.rival.WorkshopRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.client.editor.WeaponDrawing;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.MarketPayload;
import dev.primordia.neoforge.network.MarketTradePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A rival city's market (approved drawing {@code civ-screens/trade}): what is on sale on the left, what you have at hand on the
 * right, and an arrow on each good that puts crates in the trade. Nothing changes hands until Trade. The good picked is shown
 * under both lists, with its price now and after the trade, and the best price you have seen for it elsewhere.
 */
public class MarketScreen extends Screen {
    private static final Theme T = Theme.CIV;
    private static final int ROWS = 5, ROW = 20, TEXT = 0xFF2E261A, MUTED = 0xFF6E604A, NAVY = 0xFF2D4A7A, RULE = 0xFF9C8A66, BRASS = 0xFFE9C46A,
            CREAM = 0xFFF3E2C2, GOOD = 0xFF2F7A45, BAD = 0xFFB0362B, TEAL = 0xFF1F8A7C, INK = 0xFF2A2216;
    private static final int[] STEPS = {1, 4, 16};

    private MarketPayload market;
    /** Crates in the trade: above 0 bought, below 0 sold. */
    private final Map<String, Integer> deal = new LinkedHashMap<>();
    /** Your weapons in the trade. The city takes them and has none to sell. */
    private final Set<UUID> arms = new LinkedHashSet<>();
    private final WeaponDrawing art = new WeaponDrawing();
    private final int[] scroll = new int[2];
    private String picked = "";
    /** Whether the good was picked from your own list, so its price is what the city pays. */
    private boolean pickedMine;
    /** Whether the left side shows what the city has ordered in place of what it sells. */
    private boolean ordering;
    private int step;
    private TidepoolButton trade, stepButton;

    private int x, y, w, h, cw;
    private boolean compact;

    public MarketScreen(MarketPayload market) {
        super(Component.literal(Tidepool.tr("market.title", market.city())));
        this.market = market;
    }

    /** Opens the market, or shows how it stands after a trade. */
    public static void open(MarketPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof MarketScreen s && s.market.entity() == msg.entity()) {
            s.market = msg;
            s.deal.clear();
            s.arms.clear();
            s.refresh();
        } else mc.setScreen(new MarketScreen(msg));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Math.min(400, width - 4);
        h = Math.min(230, height - 4);
        x = (width - w) / 2;
        y = (height - h) / 2;
        cw = (w - 24) / 2;
        compact = w < 380;
        int by = y + h - 28, bx = right(), bw = compact ? 41 : 46;
        trade = button(Tidepool.tr("market.trade"), b -> send(), bx - bw, by, bw).primary();
        button(Tidepool.tr("market.cancel"), b -> onClose(), bx - bw * 2 - 2, by, bw);
        button(Tidepool.tr("market.reset"), b -> { deal.clear(); arms.clear(); refresh(); }, bx - bw * 3 - 4, by, bw);
        stepButton = button("", b -> { step = (step + 1) % STEPS.length; refresh(); }, bx - bw * 3 - 28, by, 22);
        refresh();
    }

    private TidepoolButton button(String text, net.minecraft.client.gui.components.Button.OnPress press, int bx, int by, int bw) {
        return addRenderableWidget(TidepoolButton.of(Component.literal(text), press, bx, by, bw, 18).theme(T));
    }

    private int left(boolean mine) { return mine ? x + w - 9 - cw : x + 9; }

    private int right() { return x + w - 9; }

    private int top() { return y + 22; }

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

    /** The arrow of an order: puts your weapon for it in the trade, or takes it back. */
    private void move(WeaponOrders.Order o) {
        Weapon in = filling(o), w = in == null ? fitting(o) : in;
        if (w != null && in == null) arms.add(w.id());
        else if (w != null) arms.remove(w.id());
        pick(o);
        refresh();
    }

    private void pick(WeaponOrders.Order o) {
        picked = key(o);
        pickedMine = false;
    }

    private static String key(WeaponOrders.Order o) { return "order:" + o.round(); }

    private WeaponOrders.Order order(String id) {
        return market.orders().stream().filter(o -> key(o).equals(id)).findFirst().orElse(null);
    }

    /** How many rows a list has: the goods, then the weapons, or on the left the orders. */
    private int size(boolean mine) { return ordering && !mine ? market.orders().size() : list(mine).size() + weapons(mine).size(); }

    private void move(Weapon w, boolean mine) {
        if (mine) arms.add(w.id());
        else arms.remove(w.id());
        pick(w);
        refresh();
    }

    private void pick(Weapon w) {
        picked = w.id().toString();
        pickedMine = !arms.contains(w.id());
    }

    private Weapon weapon(String id) {
        return ClientWeapons.book().weapons().stream().filter(w -> w.wearer().isEmpty() && w.id().toString().equals(id)).findFirst().orElse(null);
    }

    /** Puts crates in the trade, from the city to you or, from your list, the other way. */
    private void move(MarketPayload.Row r, boolean mine) {
        int n = inDeal(r) + (mine ? -STEPS[step] : STEPS[step]);
        // Taking back what you put in stops at nothing, so a big step never turns a sale into a purchase.
        if (inDeal(r) != 0 && Integer.signum(n) == -Integer.signum(inDeal(r))) n = 0;
        n = Math.max(-r.mine(), Math.min(good(r).whole(), n));
        if (n == 0) deal.remove(r.item());
        else deal.put(r.item(), n);
        pick(r, mine);
        refresh();
    }

    private void pick(MarketPayload.Row r, boolean mine) {
        picked = r.item();
        pickedMine = mine;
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

    private void refresh() {
        if (trade == null) return;
        trade.active = !nothing() && trouble().isEmpty();
        stepButton.setMessage(Component.literal("+" + STEPS[step]));
        for (int side = 0; side < 2; side++) scroll[side] = Math.max(0, Math.min(scroll[side], size(side == 1) - ROWS));
        if (ordering) {
            if (order(picked) == null && weapon(picked) == null && !market.orders().isEmpty()) pick(market.orders().get(0));
            if (order(picked) != null) return;
        }
        if (row(picked) != null || weapon(picked) != null) return;
        for (boolean mine : new boolean[]{false, true}) if (row(picked) == null && !list(mine).isEmpty()) pick(list(mine).get(0), mine);
        if (row(picked) == null && !weapons(true).isEmpty()) pick(weapons(true).get(0));
    }

    private MarketPayload.Row row(String item) {
        for (MarketPayload.Row r : market.rows()) if (r.item().equals(item)) return r;
        return null;
    }

    private boolean nothing() { return deal.isEmpty() && weapons(false).isEmpty(); }

    private void send() {
        if (nothing() || !trouble().isEmpty()) return;
        PacketDistributor.sendToServer(new MarketTradePayload(market.entity(), new LinkedHashMap<>(deal), weapons(false).stream().map(Weapon::id).collect(java.util.stream.Collectors.toSet()), gets(), costs()));
    }

    // ---- input ------------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        int tab = tabAt(mx, my);
        if (tab >= 0) {
            Tidepool.click();
            show(tab == 1);
            return true;
        }
        for (boolean mine : new boolean[]{false, true}) {
            int i = rowAt(mx, my, mine);
            List<MarketPayload.Row> rows = list(mine);
            if (i < 0 || i >= size(mine)) continue;
            Tidepool.click();
            boolean arrow = mx >= left(mine) + cw - 18;
            if (ordering && !mine) {
                if (arrow) move(market.orders().get(i));
                else pick(market.orders().get(i));
                return true;
            }
            if (i >= rows.size()) {
                Weapon w = weapons(mine).get(i - rows.size());
                if (arrow) move(w, mine);
                else pick(w);
            } else if (arrow) move(rows.get(i), mine);
            else pick(rows.get(i), mine);
            return true;
        }
        return false;
    }

    /** What the left side shows: 0 for what is on sale, 1 for the orders. */
    private void show(boolean orders) {
        ordering = orders;
        scroll[0] = 0;
        if (orders || order(picked) != null) picked = "";
        refresh();
    }

    private String tabName(int tab) { return tab == 0 ? Tidepool.tr("market.on_sale") : Tidepool.tr("market.orders", market.orders().size()); }

    /** Where the heading of the left side's second half starts. */
    private int secondTab() { return left(false) + font.width(Tidepool.title(tabName(0))) + 10; }

    /** The heading of the left side under the pointer, 0 or 1, or -1. */
    private int tabAt(double mx, double my) {
        if (my < top() - 1 || my >= top() + 12 || mx < left(false)) return -1;
        return mx < secondTab() - 5 ? 0 : mx < secondTab() + font.width(Tidepool.title(tabName(1))) + 3 ? 1 : -1;
    }

    /** Which good of a list is under the pointer, or -1. */
    private int rowAt(double mx, double my, boolean mine) {
        int lx = left(mine), ly = top() + 36;
        if (mx < lx || mx >= lx + cw || my < ly || my >= ly + ROWS * ROW) return -1;
        return (int) (my - ly) / ROW + scroll[mine ? 1 : 0];
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int side = mx >= left(true) ? 1 : 0;
        scroll[side] = Math.max(0, Math.min(size(side == 1) - ROWS, scroll[side] - (int) Math.signum(dy)));
        return true;
    }

    @Override
    public void removed() { art.close(); }

    @Override
    public boolean isPauseScreen() { return false; }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        T.panel(g, x, y, w, h);
        T.titlePlate(g, font, getTitle().getString(), x + w / 2, y + 2);
        art.frame(g, body());
        side(g, false, mx, my);
        side(g, true, mx, my);
        detail(g);
        foot(g);
        for (var r : renderables) r.render(g, mx, my, pt);
        String why = trouble();
        if (!why.isEmpty() && trade.isMouseOver(mx, my) || !why.isEmpty() && mx >= trade.getX() && mx < trade.getX() + trade.getWidth() && my >= trade.getY() && my < trade.getY() + 18)
            T.tooltip(g, font, List.of(why), mx, my, width, height);
        else if (mx >= left(true) && mx < left(true) + (compact ? cw : 92) && my >= top() + 13 && my < top() + 34) T.tooltip(g, font, rankLines(), mx, my, width, height);
        else if (stepButton.isHovered()) T.tooltip(g, font, List.of(Tidepool.tr("market.step", STEPS[step])), mx, my, width, height);
    }

    /** The keeper's cut at a rank, in words. The market's own is already this player's. */
    private String cut(int rank) {
        return String.format(java.util.Locale.ROOT, "%.1f%%", 100 * TradeRank.cut(market.markUp() * (1 + TradeRank.SKILL * rank()), rank));
    }

    private int rank() { return TradeRank.rank(market.profit()); }

    /** What your trade rank does for you, and what the next one takes. */
    private List<String> rankLines() {
        List<String> out = new ArrayList<>(List.of(Tidepool.tr("market.rank", rank())));
        for (int r = 1; r <= Math.min(rank(), TradeRank.NEWS); r++) out.add("+ " + Tidepool.tr("market.rank." + r));
        if (rank() >= TradeRank.BEST) out.add("+ " + Tidepool.tr("market.rank." + TradeRank.BEST));
        if (rank() > 0) out.add("+ " + Tidepool.tr("market.rank.each", cut(rank()), WorkshopRules.most(rank())));
        int next = TradeRank.next(rank());
        if (next > 0) {
            out.add(Tidepool.tr("market.rank.next", Tidepool.number(market.profit()), Tidepool.number(next), rank() + 1));
            if (rank() < TradeRank.NEWS || rank() + 1 == TradeRank.BEST) out.add(Tidepool.tr("market.rank." + (rank() + 1)));
            out.add(Tidepool.tr("market.rank.each", cut(rank() + 1), WorkshopRules.most(rank() + 1)));
        }
        return out;
    }

    private void side(GuiGraphics g, boolean mine, int mx, int my) {
        int lx = left(mine), ly = top();
        List<MarketPayload.Row> rows = list(mine);
        List<Weapon> weapons = weapons(mine);
        int from = scroll[mine ? 1 : 0], all = size(mine);
        String shown = all > ROWS ? (from + 1) + "-" + Math.min(all, from + ROWS) + " / " + all : mine ? "" : Tidepool.tr("market.each");
        if (mine) heading(g, Tidepool.tr("market.yours"), shown, lx, ly);
        else tabs(g, shown, lx, ly, tabAt(mx, my));

        Genome face = null;
        Minecraft mc = Minecraft.getInstance();
        if (mine) face = ClientForms.self().map(f -> f.genome).orElse(null);
        else if (mc.level != null && mc.level.getEntity(market.entity()) instanceof CreatureEntity c) face = c.genome().orElse(null);
        int gain = gets() - costs();
        boolean brokeKeeper = gain - sale().ordered() > market.keeper(), full = crates(false) - crates(true) > market.free();
        String spends = Tidepool.tr("market.spends", Tidepool.number(Math.max(0, market.keeper())));
        String route = Tidepool.tr(market.deliveries() < 0 ? "market.no_route" : market.deliveries() == 0 ? "market.route_full" : "market.route_left", market.deliveries());
        String room = Tidepool.tr("market.room", Math.max(0, market.free() - crates(false) + crates(true)));
        hero(g, lx, ly + 13, compact ? cw : 92, face, mine ? mc.getUser().getName() : Tidepool.tr("market.keeper"), mine ? compact ? room : rank() == 0 ? market.town() : Tidepool.tr("market.rank", rank()) : compact ? spends : market.city());
        if (!compact) {
            int tx = lx + 98, tw = cw - 98;
            if (mine) {
                say(g, room, tx, ly + 15, full ? BAD : MUTED, tw);
                say(g, route, tx, ly + 25, MUTED, tw);
            } else say(g, spends, tx, ly + 20, brokeKeeper ? BAD : MUTED, tw);
        }

        if (all == 0) {
            int ty = ly + 44;
            for (var line : font.split(Component.literal(Tidepool.tr(mine ? "market.none_yours" : ordering ? "market.none_ordered" : "market.none_on_sale")), cw - 12)) {
                g.drawString(font, line, lx + 6, ty, MUTED, false);
                ty += 10;
            }
        }
        for (int i = from; i < Math.min(all, from + ROWS); i++) {
            int ry = ly + 36 + (i - from) * ROW;
            if (ordering && !mine) order(g, market.orders().get(i), lx, ry, mx, my);
            else if (i < rows.size()) good(g, rows.get(i), mine, lx, ry, mx, my);
            else weapon(g, weapons.get(i - rows.size()), mine, lx, ry, mx, my);
        }
    }

    private Genome body() {
        return WeaponDrawing.holder(ClientForms.self().map(f -> f.genome).stream());
    }

    private void weapon(GuiGraphics g, Weapon w, boolean mine, int lx, int ry, int mx, int my) {
        if (w.id().toString().equals(picked)) T.cardSelected(g, lx, ry, cw, 18);
        else T.card(g, lx, ry, cw, 18);
        if (!mine) box(g, lx, ry, cw, 18, TEAL);
        well(g, lx + 2, ry + 1, 18, 16);
        g.flush(); // the picture is drawn at once, and the well under it has to be there
        art.whole(g, body(), w.design(), lx + 11, ry + 9, 15);
        int ax = lx + cw - 15, px = lx + cw - 19;
        T.button(g, ax, ry + 3, 12, 12, mx >= ax - 3 && mx < lx + cw && my >= ry && my < ry + 18 ? 1 : 0, false);
        arrow(g, mine ? LEFT : RIGHT, ax + 3, ry + 6, TEXT);
        String price = Tidepool.number(price(w));
        Tidepool.right(g, font, price, px, ry + 6, ordered(w) ? GOOD : mine ? TEXT : MUTED, false);
        say(g, WeaponDrawing.title(w), lx + 23, ry + 6, NAVY, px - font.width(price) - 4 - lx - 23);
    }

    private void order(GuiGraphics g, WeaponOrders.Order o, int lx, int ry, int mx, int my) {
        Weapon in = filling(o);
        if (key(o).equals(picked)) T.cardSelected(g, lx, ry, cw, 18);
        else T.card(g, lx, ry, cw, 18);
        if (in != null) box(g, lx, ry, cw, 18, TEAL);
        well(g, lx + 2, ry + 1, 18, 16);
        g.flush();
        art.whole(g, body(), in == null ? o.likely() : in.design(), lx + 11, ry + 9, 15);
        int ax = lx + cw - 15, px = lx + cw - 19;
        Weapon mine = in == null ? fitting(o) : in;
        if (mine != null) {
            T.button(g, ax, ry + 3, 12, 12, mx >= ax - 3 && mx < lx + cw && my >= ry && my < ry + 18 ? 1 : 0, false);
            arrow(g, in == null ? LEFT : RIGHT, ax + 3, ry + 6, TEXT);
        }
        String price = Tidepool.number(pays(o, mine));
        Tidepool.right(g, font, price, px, ry + 6, mine != null ? GOOD : MUTED, false);
        say(g, WeaponDrawing.title(o.likely()), lx + 23, ry + 6, NAVY, px - font.width(price) - 4 - lx - 23);
    }

    /** What an order pays for your weapon, or for a likely one while you have none. */
    private static int pays(WeaponOrders.Order o, Weapon w) {
        return w == null ? o.pays(o.likely(), dev.primordia.core.weapon.Quality.PLAIN) : o.pays(w.design(), w.quality());
    }

    /** The order picked: what fits it, how long it stays open, and whether you have or can make one. */
    private void detail(GuiGraphics g, WeaponOrders.Order o, int lx, int dy, int dw) {
        well(g, lx + 4, dy + 5, 24, 24);
        g.flush();
        art.whole(g, body(), o.likely(), lx + 16, dy + 17, 22);
        Weapon in = filling(o), w = in == null ? fitting(o) : in;
        int gx = lx + dw * 54 / 100, room = gx - lx - 36;
        say(g, WeaponDrawing.title(o.likely()), lx + 32, dy + 5, NAVY, room);
        say(g, Tidepool.tr("market.order.fits", Tidepool.tr("shape.family." + o.blade().family.id())), lx + 32, dy + 14, MUTED, room);
        say(g, Tidepool.tr(w == null ? "market.order.about" : "market.order.pays", Tidepool.number(pays(o, w))), lx + 32, dy + 23, TEXT, room);
        say(g, o.days() <= 1 ? Tidepool.tr("market.order.last_day") : Tidepool.tr("market.order.days", o.days()), gx, dy + 5, o.days() <= 1 ? BAD : MUTED, lx + dw - 4 - gx);
        var lines = font.split(Component.literal(Tidepool.tr("market.order." + yours(o, in, w))), lx + dw - 4 - gx);
        for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), gx, dy + 14 + i * 9, w != null ? GOOD : TEXT, false);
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

    /** The weapon picked, next to what you fight with now. */
    private void detail(GuiGraphics g, Weapon w, int lx, int dy, int dw) {
        well(g, lx + 4, dy + 5, 24, 24);
        g.flush();
        art.whole(g, body(), w.design(), lx + 16, dy + 17, 22);
        int gx = lx + dw - (compact ? 128 : 186), each = (lx + dw - 4 - gx) / 3;
        var name = font.split(Component.literal(WeaponDrawing.title(w)), gx - lx - 36);
        for (int i = 0; i < Math.min(2, name.size()); i++) g.drawString(font, name.get(i), lx + 32, dy + 5 + i * 9, NAVY, false);
        say(g, Tidepool.tr(ordered(w) ? "market.weapon.ordered" : "market.weapon.pays", Tidepool.number(price(w))), lx + 32, dy + 23, TEXT, gx - lx - 34);
        Genome own = ClientForms.self().map(f -> f.genome).orElse(null);
        if (own == null) return;
        WeaponCompare to = WeaponCompare.of(own, w.design(), w.quality());
        say(g, to.than(), gx, dy + 5, MUTED, lx + dw - 4 - gx);
        for (int i = 0; i < to.lines().size(); i++) compare(g, to.lines().get(i), gx + each * i, dy + 14, each);
    }

    private void compare(GuiGraphics g, WeaponCompare.Line l, int tx, int ty, int room) {
        String a = String.format(java.util.Locale.ROOT, "%.1f", l.was()), b = String.format(java.util.Locale.ROOT, "%.1f", l.is());
        say(g, Tidepool.tr("won." + l.key()), tx, ty, MUTED, room - 3);
        boolean same = a.equals(b);
        g.drawString(font, a, tx, ty + 9, TEXT, false);
        if (same) return;
        int at = tx + font.width(a) + 2;
        arrow(g, RIGHT, at, ty + 10, TEXT);
        g.drawString(font, b, at + 8, ty + 9, l.better() ? GOOD : BAD, false);
    }

    private void good(GuiGraphics g, MarketPayload.Row r, boolean mine, int lx, int ry, int mx, int my) {
        CityGoods.Good c = good(r);
        int n = inDeal(r), added = mine ? n : -n; // crates of it coming to this side
        if (r.item().equals(picked) && mine == pickedMine) T.cardSelected(g, lx, ry, cw, 18);
        else T.card(g, lx, ry, cw, 18);
        if (added > 0) box(g, lx, ry, cw, 18, TEAL);
        well(g, lx + 2, ry + 1, 18, 16);
        g.renderItem(stack(r.item()), lx + 3, ry + 1);

        int ax = lx + cw - 15;
        T.button(g, ax, ry + 3, 12, 12, mx >= ax - 3 && mx < lx + cw && my >= ry && my < ry + 18 ? 1 : 0, false);
        arrow(g, mine ? LEFT : RIGHT, ax + 3, ry + 6, TEXT);

        int price = mine ? c.pays(Math.max(0, -n)) : c.asks(Math.max(0, n));
        double ratio = c.ratioAt(-n);
        int mood = ratio < CHEAP ? -1 : ratio > DEAR ? 1 : 0, px = lx + cw - 19;
        if (added <= 0 && mood != 0) arrow(g, mood < 0 ? DOWN : UP, px - 5, ry + 7, (mood > 0) == mine ? GOOD : TEXT);
        Tidepool.right(g, font, Tidepool.number(price), mood != 0 && added <= 0 ? px - 8 : px, ry + 6, added > 0 ? MUTED : mood != 0 && (mood > 0) == mine ? GOOD : TEXT, false);
        String count = added > 0 ? "+" + added : Integer.toString(mine ? r.mine() + n : c.whole() - n);
        Tidepool.right(g, font, count, px - 38, ry + 6, added > 0 ? TEAL : TEXT, false);
        say(g, name(r.item()), lx + 23, ry + 6, NAVY, px - 38 - font.width(count) - 3 - lx - 23);
    }

    private static final double CHEAP = 0.85, DEAR = 1.25;

    /** The good picked: its usual price, its price now and after the trade, and where it sells best of what you have seen. */
    private void detail(GuiGraphics g) {
        MarketPayload.Row r = row(picked);
        int lx = x + 9, dy = top() + 137, dw = right() - lx;
        T.card(g, lx, dy, dw, 34);
        Weapon w = weapon(picked);
        if (w != null) detail(g, w, lx, dy, dw);
        WeaponOrders.Order o = order(picked);
        if (o != null) detail(g, o, lx, dy, dw);
        if (r == null) return;
        CityGoods.Good c = good(r);
        int n = inDeal(r);
        well(g, lx + 4, dy + 5, 24, 24);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(lx + 4, dy + 5, 0);
        pose.scale(1.5f, 1.5f, 1);
        g.renderItem(stack(r.item()), 0, 0);
        pose.popPose();

        int gx = lx + (compact ? 98 : 104), gw = compact ? 62 : 84;
        say(g, name(r.item()), lx + 32, dy + 5, NAVY, gx - lx - 36);
        if (r.tomorrow() < 0) say(g, Tidepool.tr("market.usually", Tidepool.number(r.usual())), lx + 32, dy + 14, MUTED, gx - lx - 34);
        else {
            CityGoods.Good then = new CityGoods.Good(r.item(), r.tomorrow(), r.tomorrowSupply(), r.need(), r.usual(), market.markUp());
            say(g, Tidepool.tr(compact ? "market.tomorrow_short" : "market.tomorrow", Tidepool.number(pickedMine ? then.pays(0) : then.asks(0))), lx + 32, dy + 14, MUTED, gx - lx - 34);
        }
        int now = pickedMine ? c.pays(0) : c.asks(0), after = pickedMine ? c.pays(-n) : c.asks(n);
        double ratio = c.ratioAt(0);
        int colour = pickedMine ? ratio > DEAR ? GOOD : TEXT : ratio < CHEAP ? GOOD : TEXT;
        change(g, compact || n != 0 && now > 999 ? "" : Tidepool.tr("market.now") + " ", now, after, lx + 32, dy + 23, colour);

        say(g, Tidepool.tr("market.low"), gx, dy + 5, MUTED, gw / 2);
        Tidepool.right(g, font, Tidepool.tr("market.high"), gx + gw, dy + 5, MUTED, false);
        g.fill(gx, dy + 17, gx + gw, dy + 24, INK);
        int a = at(CHEAP, gx, gw), b = at(DEAR, gx, gw);
        g.fill(gx + 1, dy + 18, a, dy + 23, 0xFF5FA77A);
        g.fill(a, dy + 18, b, dy + 23, 0xFFD8C48F);
        g.fill(b, dy + 18, gx + gw - 1, dy + 23, 0xFFC9745F);
        if (n != 0) {
            int m = at(c.ratioAt(-n), gx, gw);
            g.fill(m, dy + 15, m + 1, dy + 26, NAVY);
        }
        int m = at(ratio, gx, gw);
        g.fill(m - 1, dy + 14, m + 2, dy + 27, NAVY);
        g.fill(m, dy + 15, m + 1, dy + 26, CREAM);

        int bx = gx + gw + 12, bw = lx + dw - bx - 4;
        say(g, Tidepool.tr("market.where"), bx, dy + 5, MUTED, bw);
        if (r.place().isEmpty()) {
            say(g, Tidepool.tr("market.nowhere"), bx, dy + 14, TEXT, bw);
            say(g, Tidepool.tr("market.nowhere_more"), bx, dy + 23, MUTED, bw);
        } else {
            say(g, Tidepool.tr(compact ? "market.place_short" : "market.place", r.place(), Tidepool.number(r.pays())), bx, dy + 14, r.pays() > (pickedMine ? c.pays(-n) : c.asks(n)) ? GOOD : TEXT, bw);
            String seen = r.daysAgo() == 0 ? Tidepool.tr("market.seen_today") : r.daysAgo() == 1 ? Tidepool.tr("market.seen_yesterday") : Tidepool.tr("market.seen_days", r.daysAgo());
            String far = Tidepool.tr("market.blocks", Tidepool.number(r.blocks()));
            say(g, compact ? far : far + " " + seen, bx, dy + 23, TEXT, bw);
        }
    }

    /** Where a price stands on the bar from the lowest to the highest, each doubling as wide as the next. */
    private static int at(double ratio, int gx, int gw) {
        double least = CityGoods.ratio(0, 1), most = CityGoods.ratio(1, 0);
        double f = Math.log(Math.max(least, Math.min(most, ratio)) / least) / Math.log(most / least);
        return gx + 1 + (int) Math.round((gw - 3) * f);
    }

    private void foot(GuiGraphics g) {
        int lx = x + 9, bot = y + h, end = stepButton.getX() - 2, room = end - lx;
        g.fill(lx, bot - 35, right(), bot - 34, RULE);
        int sells = crates(true) + weapons(false).size(), buys = crates(false), gets = gets(), costs = costs(), after = market.purse() + gets - costs;
        if (compact) {
            int half = room / 2;
            stat(g, lx, bot - 31, half, gets >= costs ? Tidepool.tr("market.you_get") : Tidepool.tr("market.you_pay"), Tidepool.number(Math.abs(gets - costs)), gets > costs ? GOOD : TEXT);
            stat(g, lx + half, bot - 31, room - half, Tidepool.tr("market.purse"), Tidepool.number(after), after < 0 ? BAD : TEXT);
            return;
        }
        int third = room * 10 / 33;
        stat(g, lx, bot - 31, third, Tidepool.tr("market.you_sell"), sells == 0 ? "0" : Tidepool.tr("market.for", sells, Tidepool.number(gets)), TEXT);
        stat(g, lx + third, bot - 31, third, Tidepool.tr("market.you_buy"), buys == 0 ? "0" : Tidepool.tr("market.for", buys, Tidepool.number(costs)), TEXT);
        stat(g, lx + third * 2, bot - 31, room - third * 2, Tidepool.tr("market.purse"), "", TEXT);
        change(g, "", market.purse(), after, lx + third * 2 + 5, bot - 18, after < 0 ? BAD : after > market.purse() ? GOOD : TEXT);
    }

    // ---- pieces -----------------------------------------------------------------------------------------------------

    private void heading(GuiGraphics g, String s, String side, int hx, int hy) {
        Component t = Tidepool.title(s);
        g.drawString(font, t, hx, hy, NAVY, false);
        int tw = font.width(t), rw = side.isEmpty() ? 0 : font.width(side) + 5;
        g.fill(hx + tw + 5, hy + 4, hx + cw - rw, hy + 5, RULE);
        if (rw > 0) Tidepool.right(g, font, side, hx + cw, hy + 1, MUTED, false);
    }

    /** The left side's two headings, the one that is shown in navy. */
    private void tabs(GuiGraphics g, String side, int hx, int hy, int over) {
        int[] at = {hx, secondTab()};
        int end = 0;
        for (int i = 0; i < 2; i++) {
            Component t = Tidepool.title(tabName(i));
            boolean on = ordering == (i == 1);
            g.drawString(font, t, at[i], hy, on || over == i ? NAVY : MUTED, false);
            end = at[i] + font.width(t);
            if (on) g.fill(at[i], hy + 10, end, hy + 11, NAVY);
        }
        int rw = side.isEmpty() ? 0 : font.width(side) + 5;
        if (end + 10 + rw > hx + cw) rw = 0;
        g.fill(end + 5, hy + 4, hx + cw - rw, hy + 5, RULE);
        if (rw > 0) Tidepool.right(g, font, side, hx + cw, hy + 1, MUTED, false);
    }

    private void hero(GuiGraphics g, int hx, int hy, int hw, Genome face, String name, String role) {
        g.fill(hx, hy, hx + hw, hy + 21, BRASS);
        g.fill(hx + 1, hy + 1, hx + hw - 1, hy + 20, NAVY);
        g.fill(hx + 2, hy + 2, hx + 19, hy + 19, CREAM);
        if (face != null) CreaturePortrait.draw(g, face, hx + 2, hy + 2, hx + 19, hy + 19, CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, face.hashCode(), false, false));
        say(g, name, hx + 22, hy + 3, 0xFFFFE7A3, hw - 24);
        say(g, role, hx + 22, hy + 12, 0xFFD5DDEA, hw - 24);
    }

    private void stat(GuiGraphics g, int sx, int sy, int sw, String label, String value, int colour) {
        T.card(g, sx, sy, sw - 2, 24);
        say(g, label, sx + 5, sy + 3, MUTED, sw - 9);
        say(g, value, sx + 5, sy + 13, colour, sw - 9);
    }

    /** A number and what it will be: "42 → 48", or the one number if it stays. */
    private void change(GuiGraphics g, String before, int now, int after, int tx, int ty, int colour) {
        String s = before + Tidepool.number(now);
        g.drawString(font, s, tx, ty, colour, false);
        if (now == after) return;
        tx += font.width(s) + 2;
        arrow(g, RIGHT, tx, ty + 1, colour);
        g.drawString(font, Tidepool.number(after), tx + 8, ty, colour, false);
    }

    private void say(GuiGraphics g, String s, int tx, int ty, int colour, int room) {
        g.drawString(font, font.width(s) <= room ? s : Tidepool.fit(font, s, room), tx, ty, colour, false);
    }

    private static void box(GuiGraphics g, int bx, int by, int bw, int bh, int colour) {
        g.renderOutline(bx, by, bw, bh, colour);
    }

    private static void well(GuiGraphics g, int bx, int by, int bw, int bh) {
        g.fill(bx, by, bx + bw, by + bh, 0xFFE4D3AE);
        box(g, bx, by, bw, bh, 0xFFC9B48A);
    }

    /** The body face has no arrows, so they are drawn. */
    private static final String[] RIGHT = {"..#..", "...#.", "#####", "...#.", "..#.."}, LEFT = {"..#..", ".#...", "#####", ".#...", "..#.."},
            UP = {"..#..", ".###.", "#####"}, DOWN = {"#####", ".###.", "..#.."};

    private static void arrow(GuiGraphics g, String[] shape, int ax, int ay, int colour) {
        for (int j = 0; j < shape.length; j++)
            for (int i = 0; i < shape[j].length(); i++) if (shape[j].charAt(i) == '#') g.fill(ax + i, ay + j, ax + i + 1, ay + j + 1, colour);
    }

    private static ItemStack stack(String item) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)));
    }

    private static String name(String item) {
        return stack(item).getHoverName().getString();
    }

    /** Puts the first goods of each list in the trade (screenshots). */
    void forShots() {
        show(false);
        for (boolean mine : new boolean[]{true, false}) list(mine).stream().filter(r -> inDeal(r) == 0).findFirst().ifPresent(r -> { for (int i = 0; i < 2; i++) move(r, mine); });
        List<Weapon> mine = weapons(true);
        if (mine.isEmpty()) return;
        scroll[1] = 99;
        move(mine.get(0), true);
    }

    /** The orders, with the first of them filled if you have a weapon for it (screenshots). */
    void forShotsOrders() {
        show(true);
        market.orders().stream().filter(o -> fitting(o) != null).findFirst().ifPresent(this::move);
    }
}
