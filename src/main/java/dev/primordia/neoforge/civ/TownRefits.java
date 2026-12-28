package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.LookTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.TownLevel;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Blueprints;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Buildings that change while they stand: into the town's new palette once its leader picks one, up to a third storey
 * for a House, or to level 2 or 3. Each is a new work order for the new form on the same spot, which the citizens build block by block, and
 * the building goes on counting. Nothing changes unasked: a town whose leader never picks a palette keeps every order it
 * has. Only the old form's own blocks make way; a player's block or a chest with something in it stays.
 */
public final class TownRefits {
    private TownRefits() {}

    /** Buildings of one town changing to its palette at the same time. */
    static final int AT_ONCE = 2;

    public static boolean on() {
        return PrimordiaConfig.get(PrimordiaConfig.TOWN_LOOKS);
    }

    /** Every 5 seconds: towns whose leader changed the palette have their next building changed. */
    static void tick(MinecraftServer server) {
        if (!on()) return;
        TownSavedData data = TownSavedData.get(server);
        for (Town t : data.all()) {
            if (data.dress(t.id()).redress()) redress(server, t);
            else regrow(server, t);
        }
    }

    /** One pass now (tests). */
    public static void forTestsTick(MinecraftServer server) {
        tick(server);
    }

    /** {@link #start} (tests). */
    public static boolean forTestsStart(MinecraftServer server, Town t, TownBuilding.Placed b, String to) {
        return start(server, t, b, to);
    }

    static void redress(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        ServerLevel level = Towns.levelOf(server, t);
        BlockPos hall = Towns.hallOf(t);
        if (level == null || !level.hasChunkAt(hall)) return;
        String palette = TownBuildings.palette(server, t, level, hall);
        int busy = 0;
        boolean left = false;
        for (TownBuilding.Placed b : data.buildings(t.id())) if (b.refitting()) busy++;
        for (TownBuilding.Placed b : data.buildings(t.id())) {
            Optional<TownForms.Form> stands = formOf(server, b);
            if (stands.isEmpty() || stands.get().palette().equals(palette)) continue;
            left = true;
            if (busy >= AT_ONCE) break;
            if (start(server, t, b, BuildingLevels.id(stands.get().in(palette).id(), b.level(), b.plot()))) busy++;
        }
        if (!left && busy == 0) data.setDress(t.id(), data.colour(t.id()), data.dress(t.id()).land(), false);
    }

    /**
     * Has the citizens rebuild, for nothing, what was raised before raised buildings had a look of their own: a few at a
     * time, as for a new palette. A building in a plan the town drew itself stays as it is.
     */
    private static void regrow(MinecraftServer server, Town t) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null || !level.hasChunkAt(Towns.hallOf(t))) return;
        List<TownBuilding.Placed> all = TownSavedData.get(server).buildings(t.id());
        int busy = (int) all.stream().filter(TownBuilding.Placed::refitting).count();
        for (TownBuilding.Placed b : all) {
            if (busy >= AT_ONCE) return;
            if (b.level() < 2 || !b.done() || b.refitting()) continue;
            String stands = WorkData.get(server).board().get(b.order()).map(WorkOrder::blueprint).orElse("");
            if (BuildingLevels.plain(stands) && start(server, t, b, BuildingLevels.id(stands, b.level(), b.plot()))) busy++;
        }
    }

    /** The form a building stands in, or is being built in; empty for kinds with a blueprint of their own. */
    static Optional<TownForms.Form> formOf(MinecraftServer server, TownBuilding.Placed b) {
        return WorkData.get(server).board().get(b.order()).flatMap(o -> TownForms.parse(BuildingLevels.baseOf(o.blueprint())));
    }

    /** Has the citizens turn a finished building into the blueprint {@code to}. Not while it is damaged, changing already or out of sight. */
    static boolean start(MinecraftServer server, Town t, TownBuilding.Placed b, String to) {
        WorkOrder was = WorkData.get(server).board().get(b.order()).orElse(null);
        if (was == null || !b.done() || b.refitting() || was.status() != WorkOrder.Status.DONE) return false;
        ServerLevel level = TribeHuts.levelOf(server, was);
        Optional<Blueprint> old = Blueprints.get(was.blueprint()), next = Blueprints.get(to);
        if (level == null || old.isEmpty() || next.isEmpty()) return false;
        for (Blueprint bp : java.util.List.of(old.get(), next.get()))
            for (Blueprint.Placement p : Building.steps(bp, was.turns())) if (!level.isLoaded(Building.posOf(was, p))) return false;
        WorkOrder o = new WorkOrder(UUID.randomUUID(), was.owner(), to, was.dimension(), was.x(), was.y(), was.z(), was.turns(), true);
        if (WorkData.get(server).board().add(o, 3).isPresent()) return false;
        clearOld(level, was, old.get(), next.get());
        was.retire();
        WorkData.get(server).setDirty();
        TownSavedData.get(server).replaceBuilding(t.id(), was.id(), b.refit(o.id(), was.blueprint()));
        return true;
    }

    /**
     * What has to go before the builders start: old blocks where the new form has nothing, and the ones builders never
     * break (beds, doors, chests, banners). Nothing drops, and a chest with something in it is left.
     */
    private static void clearOld(ServerLevel level, WorkOrder was, Blueprint old, Blueprint next) {
        Map<Long, String> coming = blocks(next, was.turns());
        var steps = new java.util.ArrayList<>(Building.steps(old, was.turns()));
        steps.sort(java.util.Comparator.comparingInt((Blueprint.Placement p) -> -p.y()));
        for (Blueprint.Placement p : steps) {
            if (p.isAir()) continue;
            BlockPos at = Building.posOf(was, p);
            BlockState have = level.getBlockState(at);
            if (!TownWallLayer.id(have).equals(TownWall.id(p.block()))) continue; // a player's, or gone
            String now = coming.get(key(p.x(), p.y(), p.z()));
            if (now != null && TownWall.id(now).equals(TownWall.id(p.block()))) continue;
            boolean stubborn = level.getBlockEntity(at) != null || have.getBlock() instanceof BedBlock || have.getBlock() instanceof DoorBlock;
            if (now != null && !TownWall.id(now).equals(Blueprint.AIR) && !stubborn) continue; // the builders swap it
            if (holdsSomething(level, at)) continue;
            Building.remove(level, at);
        }
    }

    /** Whether a block is a chest, barrel or the like with something in it. */
    static boolean holdsSomething(ServerLevel level, BlockPos at) {
        return level.getBlockEntity(at) instanceof Container c && !c.isEmpty();
    }

    /** A blueprint's blocks by offset, turned, for {@link #mayClear}. */
    private static final ServerScoped<Map<String, Map<Long, String>>> BLOCKS = ServerScoped.of(() -> new HashMap<>()); // memory-only: worked out from the blueprints

    private static Map<Long, String> blocks(Blueprint bp, int turns) {
        Map<Long, String> out = new HashMap<>();
        for (Blueprint.Placement p : Building.steps(bp, turns)) out.put(key(p.x(), p.y(), p.z()), p.block());
        return out;
    }

    private static long key(int x, int y, int z) {
        return BlockPos.asLong(x, y, z);
    }

    private static String stood(String blueprint, int turns, BlockPos off) {
        return BLOCKS.get().computeIfAbsent(blueprint + "@" + turns, k -> Blueprints.get(blueprint).map(bp -> blocks(bp, turns)).orElse(Map.of()))
                .get(key(off.getX(), off.getY(), off.getZ()));
    }

    /** What {@code order} is rebuilding, if it is a change to a standing building. */
    public static Optional<String> from(MinecraftServer server, WorkOrder order) {
        return TownSavedData.get(server).refitFrom(order.id());
    }

    /** Whether a builder changing a building may take the block at {@code pos}: natural ground, the old form's own, or the new form's turned wrong. */
    public static boolean mayClear(ServerLevel level, WorkOrder o, String from, BlockPos pos, String want) {
        BlockState have = level.getBlockState(pos);
        if (TribeHuts.clearable(have)) return true;
        String id = TownWallLayer.id(have);
        return id.equals(TownWall.id(want)) || wasThere(o, from, pos, id);
    }

    /** Whether the form a building is changed from has this block at {@code pos}. */
    public static boolean wasThere(WorkOrder o, String from, BlockPos pos, String id) {
        String stood = stood(from, o.turns(), pos.offset(-o.x(), -o.y(), -o.z()));
        return stood != null && TownWall.id(stood).equals(id);
    }

    // ---- raising a building -----------------------------------------------------------------------------------

    /** What a leader was just asked: to raise which building, and how. */
    private record Asked(UUID order, String to, long at) {}
    private static final ServerScoped<Map<UUID, Asked>> ASKED = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: which building each leader was just asked about

    /**
     * Use of the Town Blueprint on a standing building of the kind it is set to: the first use says what raising it takes
     * and gives, the second pays and has the citizens do it. In a city a House is offered its third storey first; then,
     * as for every kind, levels 2 and 3 ({@link BuildingLevels}). Returns whether there was such a building.
     */
    public static boolean raiseClick(ServerPlayer p, ServerLevel level, BlockPos ground, TownBuilding kind) {
        boolean levels = PrimordiaConfig.get(PrimordiaConfig.BUILDING_LEVELS) && BuildingLevels.has(kind), storeys = on() && kind == TownBuilding.HOUSE;
        if (!levels && !storeys) return false;
        var at = TownBuildings.buildingAt(p, level, ground);
        if (at.isEmpty() || at.get().getValue().kind() != kind || !at.get().getValue().done()) return false;
        Town town = at.get().getKey();
        TownBuilding.Placed b = at.get().getValue();
        if (b.refitting()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.town_refits.busy", kind.displayName);
            return true;
        }
        Optional<TownForms.Form> form = formOf(p.server, b); // a House from before town forms has none, and keeps its height
        boolean low = storeys && form.map(TownForms.Form::mayRise).orElse(false);
        if (low && Towns.size(p.server, town).atLeast(CitySize.CITY)) {
            int cost = LookTuning.now().raiseHouse();
            if (asked(p, b, "storey")) raise(p, town, b, form.get());
            else Notify.bar(p, Notify.Tone.NEWS, "civ.town_refits.ask", cost);
            return true;
        }
        Optional<BuildingLevels.Cost> next = levels ? BuildingLevels.next(kind, b.level()) : Optional.empty();
        if (next.isEmpty()) {
            if (low) Notify.bar(p, Notify.Tone.NOTE, "civ.town_refits.city_only");
            else if (!levels) Notify.bar(p, Notify.Tone.NOTE, "civ.town_refits.tall");
            else Notify.bar(p, Notify.Tone.NOTE, "civ.town_refits.highest", kind.displayName);
            return true;
        }
        BuildingLevels.Cost cost = next.get();
        if (town.level() < cost.town()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.town_refits.town_level", kind.displayName, cost.level(), cost.town());
            return true;
        }
        if (asked(p, b, "level " + cost.level())) improve(p, town, b, cost);
        else Notify.bar(p, Notify.Tone.NEWS, "civ.town_refits.level_ask", kind.displayName, cost.level(), price(cost), BuildingLevels.gives(kind, cost.level()));
        return true;
    }

    /**
     * The next raise a building could have, for the planner: its price and what it gives, and why it can't be had yet
     * (empty when it can). Empty for a building with nothing left to raise.
     */
    record Raise(String price, String gives, Optional<Component> no) {}

    static Optional<Raise> nextRaise(MinecraftServer server, Town town, TownBuilding.Placed b) {
        if (!b.done() || b.refitting()) return Optional.empty();
        if (storey(server, town, b).isPresent())
            return Optional.of(new Raise(LookTuning.now().raiseHouse() + " materials", "A third storey", Optional.empty()));
        if (!PrimordiaConfig.get(PrimordiaConfig.BUILDING_LEVELS)) return Optional.empty();
        return BuildingLevels.next(b.kind(), b.level()).map(c -> new Raise(price(c), BuildingLevels.gives(b.kind(), c.level()),
                town.level() >= c.town() ? Optional.empty() : Optional.of(Notify.text("civ.town_refits.town_level", b.kind().displayName, c.level(), c.town()))));
    }

    /** The form of a House that can have its third storey now. */
    private static Optional<TownForms.Form> storey(MinecraftServer server, Town town, TownBuilding.Placed b) {
        if (!on() || b.kind() != TownBuilding.HOUSE || Towns.size(server, town).ordinal() < CitySize.CITY.ordinal()) return Optional.empty();
        return formOf(server, b).filter(TownForms.Form::mayRise);
    }

    /** Raises a building without asking twice (the planner has shown the price); returns what to tell the player. */
    static Component raiseNow(ServerPlayer p, Town town, TownBuilding.Placed b) {
        Optional<TownForms.Form> form = storey(p.server, town, b);
        if (form.isPresent()) {
            int cost = LookTuning.now().raiseHouse();
            if (TownSavedData.get(p.server).ledger(town.id()).amount(Resource.MATERIALS) < cost) return Notify.text("civ.town_refits.short", cost);
            return raise(p, town, b, form.get()) ? Notify.text("civ.town_refits.raising") : Notify.text("civ.town_refits.not_now", b.kind().displayName);
        }
        Optional<BuildingLevels.Cost> next = PrimordiaConfig.get(PrimordiaConfig.BUILDING_LEVELS) ? BuildingLevels.next(b.kind(), b.level()) : Optional.empty();
        if (next.isEmpty()) return Notify.text("civ.town_refits.highest", b.kind().displayName);
        BuildingLevels.Cost c = next.get();
        if (town.level() < c.town()) return Notify.text("civ.town_refits.town_level", b.kind().displayName, c.level(), c.town());
        if (!TownStores.affords(p, town.id(), c.materials(), c.money()) || Towns.countItem(p, c.item()) < c.items()) return Notify.text("civ.town_refits.level_short", c.level(), price(c));
        return improve(p, town, b, c) ? Notify.text("civ.town_refits.improving", b.kind().displayName, c.level()) : Notify.text("civ.town_refits.not_now", b.kind().displayName);
    }

    /** Whether the player was asked just this within the last few seconds; if not, they are now. */
    private static boolean asked(ServerPlayer p, TownBuilding.Placed b, String to) {
        Asked asked = ASKED.get().remove(p.getUUID());
        long now = p.level().getGameTime();
        if (asked != null && asked.order().equals(b.order()) && asked.to().equals(to) && now - asked.at() <= TownBuildings.CONFIRM_TICKS) return true;
        ASKED.get().put(p.getUUID(), new Asked(b.order(), to, now));
        return false;
    }

    /** "30 materials, 8 iron ingots", for a building's next level. */
    static String price(BuildingLevels.Cost c) {
        List<String> parts = new ArrayList<>();
        if (c.materials() > 0) parts.add(c.materials() + " materials");
        if (c.money() > 0) parts.add(dev.primordia.neoforge.money.Money.text(c.money()).getString());
        if (c.items() > 0) parts.add(c.items() + " " + TownLevel.itemName(c.item()));
        return parts.isEmpty() ? "nothing" : String.join(", ", parts);
    }

    /** Pays for a building's next level, iron or diamonds from the player's own pack, and sets the citizens to it. */
    private static boolean improve(ServerPlayer p, Town town, TownBuilding.Placed b, BuildingLevels.Cost cost) {
        TownSavedData data = TownSavedData.get(p.server);
        if (!TownStores.affords(p, town.id(), cost.materials(), cost.money()) || Towns.countItem(p, cost.item()) < cost.items()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.town_refits.level_short", cost.level(), price(cost));
            return false;
        }
        String stands = WorkData.get(p.server).board().get(b.order()).map(WorkOrder::blueprint).orElse("");
        if (!start(p.server, town, b, BuildingLevels.id(stands, cost.level(), b.plot()))) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.town_refits.not_now", b.kind().displayName);
            return false;
        }
        if (cost.items() > 0) p.getInventory().clearOrCountMatchingItems(Towns.matcher(cost.item()), cost.items(), p.inventoryMenu.getCraftSlots());
        TownStores.spend(p, town.id(), cost.materials(), cost.money(), dev.primordia.core.money.MoneyRules.BUILDING);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, "civ.town_refits.improving", b.kind().displayName, cost.level());
        return true;
    }

    /** Tells the town's leader that a building has reached its new level. */
    static void raised(MinecraftServer server, Town t, TownBuilding.Placed b, int level) {
        ServerPlayer leader = server.getPlayerList().getPlayer(t.leader());
        if (leader != null) Notify.event(leader, "town", "civ.town_refits.improved", t.name(), b.kind().displayName, level, BuildingLevels.gives(b.kind(), level));
    }

    static boolean raise(ServerPlayer p, Town town, TownBuilding.Placed b, TownForms.Form form) {
        TownSavedData data = TownSavedData.get(p.server);
        var ledger = data.ledger(town.id());
        int cost = LookTuning.now().raiseHouse();
        if (ledger.amount(Resource.MATERIALS) < cost) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.town_refits.short", cost);
            return false;
        }
        if (!start(p.server, town, b, BuildingLevels.id(form.raised().id(), b.level(), b.plot()))) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.town_refits.not_now", b.kind().displayName);
            return false;
        }
        data.putLedger(town.id(), ledger.spend(Map.of(Resource.MATERIALS, (long) cost)));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, "civ.town_refits.raising");
        return true;
    }
}
