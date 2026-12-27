package dev.primordia.neoforge.nest;

import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.nest.NestDawn;
import dev.primordia.core.nest.NestNeeds;
import dev.primordia.core.nest.NestWork;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dawn at every owned Nest (Nest system design, step 4), loaded or not: pay for the part of the day nobody was near, the
 * morning's meals, Haulers at outposts carrying their goods home, and one line to the owner about what came in. It reads
 * and writes the {@link NestLedger} only, so no chunk is ever loaded for it. What residents bring in while you are near is
 * real work ({@link NestGoals}) and is only counted here.
 */
public final class NestDawnPay {
    private NestDawnPay() {}

    /** At most this many kinds of goods are named for one Nest in the dawn line. */
    private static final int NAMED = 3;

    public static void register() {
        dev.primordia.neoforge.clock.WorldClock.every(40, NestDawnPay::pass);
    }

    /** Looks for Nests where a new day has dawned. */
    public static void pass(MinecraftServer server) {
        NestLedger ledger = NestLedger.get(server);
        Map<UUID, List<GlobalPos>> dawned = new LinkedHashMap<>();
        for (var e : ledger.nests().entrySet()) {
            ServerLevel level = server.getLevel(e.getKey().dimension());
            if (level == null) continue;
            if (e.getValue().form().equals("camp") ? campDawn(server, level, e.getKey()) : dawn(server, level, e.getKey(), e.getValue())) dawned.computeIfAbsent(e.getValue().owner(), k -> new ArrayList<>()).add(e.getKey());
        }
        dawned.forEach((owner, nests) -> settle(server, server.getPlayerList().getPlayer(owner), nests));
    }

    /** One Nest's dawn. True if a day was paid for. */
    private static boolean dawn(MinecraftServer server, ServerLevel level, GlobalPos at, NestLedger.Entry entry) {
        NestYard yard = NestLedger.yard(server, at);
        long day = NestWork.mealDay(level.getDayTime());
        if (yard.mealDay == day) return false;
        boolean first = yard.mealDay == NestYard.NO_MEAL_YET || day < yard.mealDay;
        long days = first ? 0 : Math.min(NestDawn.CATCH_UP, day - yard.mealDay);
        yard.mealDay = day;
        NestBlockEntity here = level.isLoaded(at.pos()) && level.getBlockEntity(at.pos()) instanceof NestBlockEntity n ? n : null;
        List<Resident> living = here != null ? List.copyOf(here.residents().values()) : entry.living();
        int food = here != null ? here.food() : entry.food(), before = food;
        if (first) yard.unfed.clear();
        boolean raidable = NestCare.raidable(server, at, entry.owner());
        for (int d = 0; d < days; d++) {
            Map<String, Integer> made = NestDawn.made(workers(yard, living), yard.land, d == 0 ? NestDawn.share(yard.watched) : 1, NestNeeds.speed(yard.thriving));
            int scout = NestScouts.pips(yard, living);
            for (Resident r : living) if (!r.working().isEmpty() && !yard.unfed.contains(r.id()) && r.body().isPresent())
                yard.served.computeIfAbsent(r.id(), k -> new java.util.HashMap<>()).merge(r.working(), 1, Integer::sum);
            if (scout > 0 && d == days - 1) {
                if (here != null) NestScouts.lookRound(level, here);
                NestScouts.dawn(yard, at);
            }
            for (var g : made.entrySet()) food = putAway(yard, food, g.getKey(), g.getValue());
            // On another planet its Builders also find a little of the spice there. It is never food, so it goes in the store.
            dev.primordia.neoforge.voyage.PlanetNests.spice(level, entry.owner(), dev.primordia.neoforge.voyage.PlanetNests.builderPips(workers(yard, living)))
                    .ifPresent(g -> putAway(yard, NestBlockEntity.FOOD_CAPACITY, g.getKey(), g.getValue()));
            NestNeeds.Look look = NestCare.look(server, yard, living, food, entry.owner(), raidable);
            if (look.guards() > 0) yard.guardNights++;
            yard.thriving = look.thrives();
            if (yard.thriving) yard.thrived++;
            // A Thriving Nest's residents moult one item each into the store (Palworld audit, idea 3). Never food.
            Moults.dawn(level, yard, living, day, yard.thriving, (id, n) -> putAway(yard, NestBlockEntity.FOOD_CAPACITY, id, n));
            // Yesterday's work is paid for: now the new day's meal.
            yard.unfed.clear();
            for (Resident r : living) {
                if (r.working().isEmpty()) continue;
                if (food >= NestWork.MEAL) food -= NestWork.MEAL;
                else yard.unfed.add(r.id());
            }
        }
        yard.watched = 0;
        if (food != before) {
            if (here != null) here.setFood(food);
            else NestLedger.owe(server, at, food);
        }
        NestLedger.get(server).setDirty();
        return days > 0;
    }

    /** Dawn at a camp: its tribe has its own day and meals, so only its Scout's lead is the Nest's. True on a new day. */
    private static boolean campDawn(MinecraftServer server, ServerLevel level, GlobalPos at) {
        NestYard yard = NestLedger.yard(server, at);
        long day = NestWork.mealDay(level.getDayTime());
        if (yard.mealDay == day) return false;
        boolean first = yard.mealDay == NestYard.NO_MEAL_YET || day < yard.mealDay;
        yard.mealDay = day;
        if (first) return false;
        if (NestScouts.campPips(server, at) > 0) {
            if (level.isLoaded(at.pos()) && level.getBlockEntity(at.pos()) instanceof NestBlockEntity here) NestScouts.lookRound(level, here);
            NestScouts.dawn(yard, at);
        }
        return true;
    }

    /** The residents that were fed and have a role, with their pips at it. */
    public static List<NestDawn.Worker> workers(NestYard yard, List<Resident> living) {
        List<NestDawn.Worker> out = new ArrayList<>();
        for (Resident r : living) {
            if (r.working().isEmpty() || yard.unfed.contains(r.id()) || r.body().isEmpty()) continue;
            var rating = NestJobs.ratings(r.body(), yard.days(r)).get(r.working());
            if (rating != null && rating.pips() > 0) out.add(new NestDawn.Worker(r.working(), rating.pips(), yard.dim.contains(r.id()) ? dev.primordia.core.nest.NestPlace.IN_THE_DARK : 1));
        }
        return out;
    }

    /** Puts goods away: food into the food store while it has room, the rest into the item store. Returns the food now. */
    private static int putAway(NestYard yard, int food, String id, int n) {
        ItemStack s = new ItemStack(item(id));
        int each = NestJobs.foodValue(s), left = n;
        while (each > 0 && left > 0 && food < NestBlockEntity.FOOD_CAPACITY) {
            int took = Math.min(each, NestBlockEntity.FOOD_CAPACITY - food);
            food += took;
            left--;
            yard.bring(NestYard.FOOD, took);
        }
        while (left > 0) {
            ItemStack stack = new ItemStack(s.getItem(), Math.min(left, s.getMaxStackSize()));
            int tried = stack.getCount(), kept = tried - HopperBlockEntity.addItem(null, yard.store(), stack, null).getCount();
            yard.bring(id, kept);
            if (kept < tried) break; // no more room: they stop there
            left -= tried;
        }
        return food;
    }

    private static Item item(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
    }

    // ---- outposts and the dawn line ------------------------------------------------------------------------------

    /** After an owner's Nests are paid: outposts' Haulers carry home, then the tally becomes "this morning" and the owner hears. */
    private static void settle(MinecraftServer server, ServerPlayer p, List<GlobalPos> nests) {
        GlobalPos home = p == null || p.getData(Primordia.HOME).isEmpty() ? null : p.getData(Primordia.HOME).get(0);
        if (!nests.isEmpty()) {
            var ledger = NestLedger.get(server).nests();
            java.util.UUID owner = ledger.get(nests.get(0)).owner();
            for (GlobalPos at : nests) goodsTo(server, owner, at, home).ifPresent(to -> carryHome(server, at, to));
        }
        List<Component> parts = new ArrayList<>();
        List<GlobalPos> order = new ArrayList<>(nests);
        order.sort(java.util.Comparator.comparing(at -> !at.equals(home)));
        for (GlobalPos at : order) {
            NestYard yard = NestLedger.yard(server, at);
            yard.morning.clear();
            yard.morning.putAll(yard.brought);
            yard.brought.clear();
            yard.raidMorning = yard.raid;
            yard.raid = "";
            if (!yard.morning.isEmpty()) parts.add(line(server, at, at.equals(home), yard.morning));
            if (yard.newLead && yard.lead.isPresent()) parts.add(NestScouts.line(at, yard.lead.get()));
            yard.newLead = false;
        }
        if (p == null || parts.isEmpty()) return;
        MutableComponent all = Component.empty();
        for (int i = 0; i < parts.size(); i++) all.append(i == 0 ? "" : " ").append(parts.get(i));
        Notify.news(p, all);
    }

    /**
     * Where the goods of the Nest at {@code from} go: the owner's camp in that world, whose stores and town they are then
     * for, else the home Nest. Nowhere from either of those.
     */
    static java.util.Optional<GlobalPos> goodsTo(MinecraftServer server, UUID owner, GlobalPos from, @org.jetbrains.annotations.Nullable GlobalPos home) {
        var nests = NestLedger.get(server).nests();
        var camp = nests.entrySet().stream().filter(e -> e.getValue().owner().equals(owner) && e.getValue().form().equals("camp") && e.getKey().dimension().equals(from.dimension()))
                .map(Map.Entry::getKey).min(java.util.Comparator.comparingDouble(g -> g.pos().distSqr(from.pos())));
        if (nests.get(from) == null || nests.get(from).form().equals("camp")) return java.util.Optional.empty();
        if (camp.isPresent()) return camp;
        return java.util.Optional.ofNullable(home).filter(h -> !h.equals(from) && nests.containsKey(h));
    }

    /** An outpost's fed Haulers carry goods to the home Nest or camp in the same world, as much as they can and it has room for. */
    static int carryHome(MinecraftServer server, GlobalPos from, GlobalPos home) {
        NestLedger.Entry entry = NestLedger.get(server).nests().get(from);
        if (entry == null || !from.dimension().equals(home.dimension())) return 0;
        NestYard out = NestLedger.yard(server, from), in = NestLedger.yard(server, home);
        int can = NestDawn.hauled(workers(out, entry.living())), carried = 0;
        for (int i = 0; i < out.store().getContainerSize() && carried < can; i++) {
            ItemStack s = out.store().getItem(i);
            if (s.isEmpty()) continue;
            ItemStack load = s.copyWithCount(Math.min(s.getCount(), can - carried));
            int tried = load.getCount(), kept = tried - HopperBlockEntity.addItem(null, in.store(), load, null).getCount();
            if (kept == 0) continue;
            String id = NestYard.id(s);
            s.shrink(kept);
            if (s.isEmpty()) out.store().setItem(i, ItemStack.EMPTY);
            carried += kept;
            in.bring(id, kept);
            // Told once, where it ended up.
            out.brought.computeIfPresent(id, (k, n) -> n > kept ? n - kept : null);
        }
        return carried;
    }

    /** Whether a fed Hauler lives at the outpost, so its goods go home. */
    static boolean goesHome(MinecraftServer server, GlobalPos at, NestLedger.Entry entry) {
        return NestDawn.hauled(workers(NestLedger.yard(server, at), entry.living())) > 0;
    }

    /** "Home Nest: 6 food, 12 Oak Log." */
    private static Component line(MinecraftServer server, GlobalPos at, boolean home, Map<String, Integer> goods) {
        Component name = home ? Component.translatable("primordia.ui.nest.is_home") : name(NestLedger.get(server).nests().get(at));
        MutableComponent list = Component.empty();
        List<Map.Entry<String, Integer>> top = goods.entrySet().stream()
                .sorted(java.util.Comparator.<Map.Entry<String, Integer>>comparingInt(e -> e.getKey().equals(NestYard.FOOD) ? 0 : 1).thenComparingInt(e -> -e.getValue())).toList();
        for (int i = 0; i < Math.min(NAMED, top.size()); i++) {
            var e = top.get(i);
            if (i > 0) list.append(", ");
            list.append(e.getKey().equals(NestYard.FOOD) ? Notify.text("nest.dawn.food", e.getValue())
                    : Notify.text("nest.dawn.goods", e.getValue(), Component.translatable(item(e.getKey()).getDescriptionId())));
        }
        if (top.size() > NAMED) list.append(", ").append(Notify.text("nest.dawn.more"));
        return Notify.text("nest.dawn.line", name, list);
    }

    private static Component name(NestLedger.Entry e) {
        ResourceLocation biome = e == null ? null : ResourceLocation.tryParse(e.biome());
        if (biome == null || e.biome().isEmpty()) return Component.translatable("primordia.ui.nest.title_none");
        return Component.translatable("primordia.ui.nest.nests.name", Component.translatable(biome.toLanguageKey("biome")));
    }

    /** While a Nest is loaded its residents do the work themselves: that much of the day isn't paid again at dawn. */
    public static void watched(ServerLevel level, NestYard yard, int ticks) {
        DayRoutine.Part part = DayRoutine.part(level.getDayTime());
        if (part == DayRoutine.Part.MORNING || part == DayRoutine.Part.AFTERNOON) yard.watched += ticks;
    }
}
