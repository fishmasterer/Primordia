package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.rival.CityGoods;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMarket;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.rival.MarketDesk;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.TribeTradePayload;
import dev.primordia.neoforge.network.TribeSwapPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Swapping goods with a rival tribe (docs/tribe-market.md; the sums are {@link TribeMarket}'s). The chief of the player's tribe goes to the
 * rival's chief, with what they carry themselves, what their Traders have on their backs and what fits in their companions' saddlebags.
 * What the rival holds is kept with the rival ({@link RivalTribe.Trade#stock}). A swap warms nobody and counts for no way of winning.
 */
public final class TribeTrade {
    private TribeTrade() {}

    /** How near a Trader or a companion has to stand for its load to count, in blocks. */
    static final int NEAR = 48;

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getHand() == InteractionHand.MAIN_HAND && e.getTarget() instanceof CreatureEntity c && c.isAlive()
                    && load(p, c, e.getItemStack())) {
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.SUCCESS);
            }
        });
    }

    // ---- what a tribe has --------------------------------------------------------------------------------------------

    /** Whether this tribe swaps goods at all: one of the land, that answers to nobody else. Those of the Nether barter at their Totem, and those below at their stones. */
    public static boolean swaps(MinecraftServer server, RivalTribe r) {
        return !r.isFree() && !r.nether() && r.dwelling() == Dwelling.LAND && Rivals.levelOf(server, r.camp().dim()) != null && Villages.city(server, r.id()).isEmpty();
    }

    /** What the land round its camp gives, as a city there would have it. */
    private static List<String> local(MinecraftServer server, RivalTribe r) {
        ServerLevel level = Rivals.levelOf(server, r.camp().dim());
        return RivalCities.local(level.getBiome(new BlockPos(r.camp().x(), r.placed() ? r.camp().y() : level.getSeaLevel(), r.camp().z())));
    }

    public static List<String> has(MinecraftServer server, RivalTribe r) { return TribeMarket.has(r.kind(), r.seed(), local(server, r)); }

    public static List<String> wants(MinecraftServer server, RivalTribe r) { return TribeMarket.wants(r.kind(), r.seed(), local(server, r), WorldClock.day(server)); }

    /** What it holds now. */
    public static TribeMarket.Stock stock(MinecraftServer server, RivalTribe r) {
        List<String> has = has(server, r), wants = wants(server, r);
        long day = WorldClock.day(server);
        return r.trade().stock().map(s -> TribeMarket.on(s, has, wants, day)).orElseGet(() -> TribeMarket.fresh(has, wants, day));
    }

    /** "oak log, wheat and coal": what it is short of now, or nothing for a tribe that doesn't swap. */
    static String shortOf(MinecraftServer server, RivalTribe r) {
        if (!swaps(server, r)) return "";
        List<String> names = wants(server, r).stream().map(g -> RivalCityWorld.itemName(g).toLowerCase(java.util.Locale.ROOT)).toList();
        return names.size() < 2 ? String.join("", names) : String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    /** Why its chief won't trade with this player, or empty. */
    static Optional<net.minecraft.network.chat.Component> refusal(ServerPlayer p, RivalTribe r) {
        if (!Rivals.mayDeal(p, r)) return Optional.of(Rivals.whyNoDeal(p, r));
        if (!r.won() && RivalRules.raids(Rivals.meter(p.server, r))) return Optional.of(Notify.text("tribe.trade.hostile"));
        return Optional.empty();
    }

    // ---- what the player has -----------------------------------------------------------------------------------------

    /** Somewhere goods lie: so many slots of it, and never more than {@code most} items. */
    private record Load(Container of, int slots, int most) {
        int items() {
            int n = 0;
            for (int i = 0; i < slots; i++) n += of.getItem(i).getCount();
            return n;
        }

        int room() {
            int empty = 0;
            for (int i = 0; i < slots; i++) if (of.getItem(i).isEmpty()) empty++;
            return Math.max(0, Math.min(empty * Item.DEFAULT_MAX_STACK_SIZE, most - items())) / TribeMarket.CRATE;
        }
    }

    /** The player's Traders and saddled companions near by, then their own pockets: goods leave and arrive in that order. */
    private static List<Load> loads(ServerPlayer p) {
        List<Load> out = new ArrayList<>(), bags = new ArrayList<>();
        Optional<Tribe> t = Tribes.ledBy(p);
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(NEAR), c -> c.isAlive() && !c.isDowned())) {
            boolean mine = p.getUUID().equals(c.getOwnerUUID()), trades = t.isPresent() && trades(t.get(), c);
            // Another's load can be given away, as one's who was a Trader when it was loaded, but only a Trader takes on more.
            if (trades || !c.pouch.isEmpty() && (mine || t.isPresent() && t.get().has(c.getUUID()))) out.add(back(c, trades));
            if (c.wearsBags() && mine) bags.add(new Load(c.bags, Math.min(c.bagSlots(), c.bags.getContainerSize()), Integer.MAX_VALUE));
        }
        out.addAll(bags);
        out.add(new Load(p.getInventory(), p.getInventory().items.size(), Integer.MAX_VALUE));
        return out;
    }

    /** A Trader out with the chief and a load on its back keeps its job, whatever the tribe has need of at home. */
    static boolean onTheWay(CreatureEntity c) { return !c.pouch.isEmpty() && TribeGoals.follows(c); }

    private static Load back(CreatureEntity c, boolean trades) { return new Load(c.pouch, c.pouch.getContainerSize(), trades ? TribeMarket.CARRIES * TribeMarket.CRATE : 0); }

    private static boolean trades(Tribe t, CreatureEntity c) {
        return t.has(c.getUUID()) && TribeRoles.roleOf(t, c.getUUID()).equals(Roles.TRADER);
    }

    private static int count(List<Load> loads, Item item) {
        int n = 0;
        for (Load l : loads) for (int i = 0; i < l.slots; i++) if (MarketDesk.plain(l.of.getItem(i), item)) n += l.of.getItem(i).getCount();
        return n;
    }

    /** Takes up to {@code n} from there; returns how many it couldn't. */
    private static int take(Load l, Item item, int n) {
        for (int i = 0; i < l.slots && n > 0; i++) {
            ItemStack s = l.of.getItem(i);
            if (!MarketDesk.plain(s, item)) continue;
            int by = Math.min(n, s.getCount());
            l.of.setItem(i, s.copyWithCount(s.getCount() - by));
            n -= by;
        }
        return n;
    }

    /** Puts up to {@code n} there; returns how many didn't fit. */
    private static int put(Load l, Item item, int n) {
        int left = Math.min(n, l.most - l.items()), kept = n - Math.max(0, left);
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < l.slots && left > 0; i++) {
            ItemStack s = l.of.getItem(i);
            if (pass == 0 ? !MarketDesk.plain(s, item) : !s.isEmpty()) continue;
            int by = Math.min(left, new ItemStack(item).getMaxStackSize() - s.getCount());
            if (by <= 0) continue;
            l.of.setItem(i, new ItemStack(item, s.getCount() + by));
            left -= by;
        }
        return kept + Math.max(0, left);
    }

    /** The same loads to try a swap on. */
    private static Load copy(Load l) {
        var c = new net.minecraft.world.SimpleContainer(l.slots);
        for (int i = 0; i < l.slots; i++) c.setItem(i, l.of.getItem(i).copy());
        return new Load(c, l.slots, l.most);
    }

    // ---- the swap ----------------------------------------------------------------------------------------------------

    /** Shows the two mats, or says why not. */
    static void open(ServerPlayer p, Entity chief, RivalTribe r) {
        Optional<net.minecraft.network.chat.Component> no = swaps(p.server, r) ? refusal(p, r) : Optional.of(Notify.text("tribe.trade.hostile"));
        if (no.isPresent()) p.displayClientMessage(no.get(), true);
        else Net.send(p, look(p, chief.getId(), r));
    }

    static TribeTradePayload look(ServerPlayer p, int chief, RivalTribe r) {
        TribeMarket.Stock s = stock(p.server, r);
        List<String> has = has(p.server, r);
        List<Load> loads = loads(p);
        List<TribeTradePayload.Row> rows = new ArrayList<>();
        for (String g : TribeMarket.GOODS) {
            CityGoods.Held h = s.goods().getOrDefault(g, new CityGoods.Held(0, 0));
            rows.add(new TribeTradePayload.Row(g, h.stock(), h.supply(), count(loads, MarketDesk.item(g)) / TribeMarket.CRATE));
        }
        int trader = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(NEAR), c -> c.isAlive() && !c.isDowned()
                && Tribes.ledBy(p).filter(t -> trades(t, c)).isPresent()).stream().min(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(p))).map(Entity::getId).orElse(-1);
        return new TribeTradePayload(chief, trader, r.name(), loads.stream().mapToInt(Load::room).sum(), has, rows);
    }

    /** A swap as the player sent it: everything is worked out again here, and either all of it happens or none. */
    public static void swap(ServerPlayer p, TribeSwapPayload msg) {
        Entity e = p.serverLevel().getEntity(msg.entity());
        if (e == null || !e.isAlive() || e.distanceTo(p) > CityTalk.REACH || !RivalCamps.isChief(e)) return;
        Optional<RivalTribe> r = RivalCamps.rivalOf(e).flatMap(id -> RivalSavedData.get(p.server).get(id));
        if (r.isEmpty()) return;
        if (swap(p, r.get(), msg.yours(), msg.theirs()) && e instanceof CreatureEntity c) c.celebrate();
        open(p, e, RivalSavedData.get(p.server).get(r.get().id()).orElse(r.get()));
    }

    static boolean swap(ServerPlayer p, RivalTribe r, Map<String, Integer> yours, Map<String, Integer> theirs) {
        if (!swaps(p.server, r)) return false;
        Optional<net.minecraft.network.chat.Component> no = refusal(p, r);
        if (no.isPresent()) {
            p.displayClientMessage(no.get(), true);
            return false;
        }
        TribeMarket.Stock s = stock(p.server, r);
        List<Load> loads = loads(p);
        for (var x : yours.entrySet()) // counted before it is priced: a price is worked out crate by crate
            if (!TribeMarket.GOODS.contains(x.getKey()) || (long) x.getValue() * TribeMarket.CRATE > count(loads, MarketDesk.item(x.getKey()))) return refuse(p, "moved");
        for (var x : theirs.entrySet()) if (x.getValue() > TribeMarket.good(s, x.getKey()).whole()) return refuse(p, "moved");
        if (!TribeMarket.may(s, has(p.server, r), yours, theirs)) return refuse(p, "moved");
        // Tried on copies first: what is given makes room for what is got.
        List<Load> after = loads.stream().map(TribeTrade::copy).toList();
        for (var x : yours.entrySet()) {
            int n = x.getValue() * TribeMarket.CRATE;
            for (Load l : after) n = take(l, MarketDesk.item(x.getKey()), n);
        }
        for (var x : theirs.entrySet()) {
            int n = x.getValue() * TribeMarket.CRATE;
            for (Load l : after) n = put(l, MarketDesk.item(x.getKey()), n);
            if (n > 0) return refuse(p, "room");
        }
        for (int i = 0; i < loads.size(); i++) {
            Load to = loads.get(i), from = after.get(i);
            for (int k = 0; k < to.slots; k++) if (!ItemStack.matches(to.of.getItem(k), from.of.getItem(k))) to.of.setItem(k, from.of.getItem(k));
            to.of.setChanged();
        }
        RivalSavedData.get(p.server).put(r.traded(TribeMarket.swapped(s, yours, theirs)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRADE_DEAL.get(), SoundSource.NEUTRAL, 1, 1);
        Notify.news(p, Notify.Tone.HINT, "tribe.trade.done", r.name(), crates(yours), crates(theirs));
        return true;
    }

    private static int crates(Map<String, Integer> of) { return of.values().stream().mapToInt(Integer::intValue).sum(); }

    private static boolean refuse(ServerPlayer p, String why) {
        Notify.bar(p, Notify.Tone.NOTE, "tribe.trade." + why);
        return false;
    }

    // ---- loading a Trader ----------------------------------------------------------------------------------------------

    /**
     * The chief clicks one of their Traders: with goods in hand, whole crates of them out of the chief's pockets go on its back, and it comes
     * along; with an empty hand it gives back what it carries and goes home. Returns whether the click was for this.
     */
    public static boolean load(ServerPlayer p, CreatureEntity trader, ItemStack held) {
        Optional<Tribe> t = Tribes.ledBy(p);
        if (t.isEmpty() || !t.get().has(trader.getUUID()) || trader.isDowned() || p.isShiftKeyDown()) return false;
        String name = trader.getDisplayName().getString();
        if (held.isEmpty()) {
            // One whose job changed on the way gives its load back too.
            if (trader.pouch.isEmpty() || !trades(t.get(), trader) && !TribeGoals.follows(trader)) return false;
            for (int i = 0; i < trader.pouch.getContainerSize(); i++) {
                ItemStack s = trader.pouch.getItem(i).copy();
                p.getInventory().add(s); // leaves in it what didn't fit
                trader.pouch.setItem(i, s);
            }
            boolean all = trader.pouch.isEmpty();
            if (all && TribeGoals.follows(trader)) TribeGoals.toggleFollow(p, trader);
            Notify.bar(p, Notify.Tone.NOTE, all ? "tribe.trade.gave_back" : "tribe.trade.gave_back_some", name);
            return true;
        }
        if (!trades(t.get(), trader)) return false;
        Load back = back(trader, true);
        String id = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
        if (!TribeMarket.GOODS.contains(id) || !held.getComponentsPatch().isEmpty()) return false;
        Load pockets = new Load(p.getInventory(), p.getInventory().items.size(), Integer.MAX_VALUE);
        int have = count(List.of(pockets), held.getItem()) / TribeMarket.CRATE, room = back.room(), n = Math.min(have, room);
        String what = RivalCityWorld.itemName(id).toLowerCase(java.util.Locale.ROOT);
        if (n == 0) {
            Notify.bar(p, Notify.Tone.NOTE, have == 0 ? "tribe.trade.needs_crate" : "tribe.trade.trader_full", name, TribeMarket.CRATE, what);
            return true;
        }
        Item item = held.getItem();
        take(pockets, item, n * TribeMarket.CRATE);
        p.getInventory().setChanged();
        put(back, item, n * TribeMarket.CRATE);
        if (!TribeGoals.follows(trader)) TribeGoals.toggleFollow(p, trader);
        trader.celebrate();
        p.serverLevel().playSound(null, trader.blockPosition(), PrimordiaSounds.TRIBE_AGREE.get(), SoundSource.NEUTRAL, 0.8f, 1.1f);
        Notify.bar(p, Notify.Tone.NOTE, "tribe.trade.loaded", name, back.items() / TribeMarket.CRATE, TribeMarket.CARRIES);
        return true;
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    public static boolean forTestsSwap(ServerPlayer p, RivalTribe r, Map<String, Integer> yours, Map<String, Integer> theirs) { return swap(p, r, yours, theirs); }

    public static TribeTradePayload forTestsLook(ServerPlayer p, RivalTribe r) { return look(p, -1, r); }

    public static Optional<net.minecraft.network.chat.Component> forTestsRefusal(ServerPlayer p, RivalTribe r) { return refusal(p, r); }
}
