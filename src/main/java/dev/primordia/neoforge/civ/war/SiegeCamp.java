package dev.primordia.neoforge.civ.war;

import dev.primordia.api.event.VehicleEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.BlockadeRules;
import dev.primordia.core.civ.war.CampGround;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.core.civ.war.ForceDoor;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.MachineRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.SiegeBodies;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownStores;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.VehicleSavedData;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The siege camp: the ground round a War Banner until the assault. It has four plots, each for one engine: a
 * siege tower or a catapult the leader or a steward orders there ({@link CampWork}), a war vehicle the crews
 * assemble from the town's blueprints for the materials a Vehicle Workshop takes and in a few minutes, or one the party brought.
 * Using the banner shows all of it, and sounds the assault. In a war between towns the camp is the old one: three
 * places, blueprints only, and only by day.
 */
public final class SiegeCamp {
    private SiegeCamp() {}

    /** How near the banner you must be to give the camp work, and how far from it a finished vehicle stands. */
    static final double REACH = 8;
    private static final int BESIDE = 9;

    /**
     * What a plot holds: work the camp was ordered to do, or a blueprint ({@code work} null) being assembled; whose order,
     * when it is done (the world clock), and whether materials were paid for it. {@code design} is null for ladders from an old save, and
     * {@code ready} says that they were made.
     */
    record Build(@Nullable CampWork work, @Nullable VehicleDesign design, UUID by, long done, boolean paid, int plot, boolean ready) {
        String name() {
            return design == null ? CampWork.LADDERS.title : design.name();
        }

        /** Ticks the whole of it takes. */
        int whole() {
            return work != null ? work.ticks() : VehicleRules.campTicks(design);
        }

        /** Whether a camp makes it no more: who climbs and who rams needs nothing built. */
        boolean old() {
            return work != null && work.old();
        }

        Build with(long at) {
            return new Build(work, design, by, at, paid, plot, ready);
        }
    }

    // ---- saved with the siege ----------------------------------------------------------------------------------

    static ListTag save(List<Build> builds) {
        ListTag l = new ListTag();
        for (Build b : builds) {
            CompoundTag t = new CompoundTag();
            if (b.design() != null) t.putString("Design", b.design().encode());
            if (b.work() != null) t.putString("Work", b.work().id);
            t.putInt("Plot", b.plot());
            if (b.ready()) t.putBoolean("Ready", true);
            t.putUUID("By", b.by());
            t.putLong("Done", b.done());
            t.putBoolean("Paid", b.paid());
            l.add(t);
        }
        return l;
    }

    static List<Build> load(ListTag l) {
        List<Build> out = new ArrayList<>();
        for (Tag x : l) {
            CompoundTag t = (CompoundTag) x;
            if (!t.hasUUID("By")) continue;
            CampWork work = CampWork.of(t.getString("Work")).orElse(null);
            VehicleDesign d = VehicleDesign.decode(t.getString("Design")).orElse(null);
            if (d == null && work != CampWork.LADDERS) continue;
            out.add(new Build(work, d, t.getUUID("By"), t.getLong("Done"), t.getBoolean("Paid"), Math.floorMod(t.getInt("Plot"), AssaultRules.PLOTS), t.getBoolean("Ready")));
        }
        return out;
    }

    // ---- giving work -------------------------------------------------------------------------------------------

    /** Whether a blueprint is something a camp assembles: a land vehicle built for war. */
    public static boolean assembles(VehicleDesign d) {
        return d.chassis().domain == VehiclePart.Domain.LAND && VehicleRules.warVehicle(d) && VehicleRules.valid(d);
    }

    static Optional<Sieges.Siege> at(ServerPlayer p, BlockPos banner) {
        String dim = p.level().dimension().location().toString();
        return Sieges.Data.get(p.server).all().stream().filter(s -> s.dim.equals(dim) && s.banner.equals(banner)).findFirst();
    }

    /** The plot asked for if nothing is on it, or the first nothing is built on and no vehicle stands on, or the first with no work on it. */
    private static int plot(ServerLevel level, Sieges.Siege s, int want) {
        int places = Sieges.places(level.getServer(), s), free = 0;
        if (want >= 0 && want < places && open(level, s, want)) return want;
        boolean found = false;
        for (int i = 0; i < places; i++) {
            int at = i;
            if (s.builds.stream().anyMatch(b -> b.plot() == at)) continue;
            if (!parked(level, spot(level, s, i))) return i;
            if (!found) free = i;
            found = true;
        }
        return free;
    }

    private static boolean open(ServerLevel level, Sieges.Siege s, int i) {
        return s.builds.stream().noneMatch(b -> b.plot() == i) && !parked(level, spot(level, s, i));
    }

    private static boolean parked(ServerLevel level, BlockPos at) {
        return !level.getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(at).inflate(2)).isEmpty();
    }

    /** Pays back what the camp was making or had at the wall that nobody uses any more, and frees its plots. */
    private static void settle(ServerLevel level, Sieges.Siege s) {
        List<Build> old = s.builds.stream().filter(Build::old).toList();
        if (old.isEmpty() && s.owed <= 0) return;
        for (Build b : old) if (b.paid() && !b.ready()) payBack(level, s, b);
        s.builds.removeAll(old);
        if (s.owed > 0) TownStores.add(level.getServer(), s.town, dev.primordia.core.sim.Resource.MATERIALS, s.owed, "");
        s.owed = 0;
        Sieges.Data.get(level.getServer()).setDirty();
        dev.primordia.neoforge.civ.TownSavedData.get(level.getServer()).get(s.town).ifPresent(t -> Sieges.tell(level.getServer(), t, Notify.text("civ.siege_camp.paid_back")));
    }

    /** The materials of what a plot holds: wood of the town's goes back to its stockpile, and the rest lies by the banner. */
    private static void payBack(ServerLevel level, Sieges.Siege s, Build b) {
        if (b.work() == null) drop(level, s.banner, b.design());
        else {
            TownStores.add(level.getServer(), s.town, dev.primordia.core.sim.Resource.MATERIALS, b.work().materials(), "");
            drop(level, s.banner, b.work().items());
        }
    }

    /** What the fit troops of the town's parties in the camp do by their bodies. */
    static SiegeBodies bodies(ServerLevel level, Sieges.Siege s) {
        return Limbs.of(level.getServer(), Armies.all(level.getServer()).stream().filter(a -> a.town().equals(s.town) && Armies.within(a, s.dim, s.banner.getX(), s.banner.getZ(), SiegeTuning.now().campRange())).toList());
    }

    /** Whether a vehicle only rams, which does nothing to a city's gate. */
    static boolean onlyRams(VehicleDesign d) {
        return d.has(VehiclePart.RAM) && !d.has(VehiclePart.SIEGE_TOWER) && !d.has(VehiclePart.CATAPULT) && !d.has(VehiclePart.BOLT_THROWER);
    }

    /** War vehicles of the town's by the banner join its party, as far as there are places for them. */
    private static void enlist(ServerLevel level, Sieges.Siege s) {
        for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(s.banner).inflate(SiegeTuning.now().campRange()),
                v -> s.town.equals(v.town()) && !v.knockedOut() && VehicleRules.warVehicle(v.design()))) Sieges.inParty(level, v);
    }

    /** How many vehicles the camp has to attack with. */
    static int ready(ServerLevel level, Sieges.Siege s) {
        enlist(level, s);
        Sieges.party(level, s);
        int n = 0;
        for (UUID id : s.party) if (level.getEntity(id) instanceof VehicleEntity v && !v.knockedOut() && !onlyRams(v.design())) n++;
        return n;
    }

    /** Opens the camp's screen for a member of the besieging town, by day. Returns whether it did. */
    static boolean open(ServerPlayer p, BlockPos banner) {
        Optional<Sieges.Siege> s = at(p, banner);
        if (s.isEmpty() || s.get().fighting() || RivalCities.townOf(p.server, p.getUUID()).filter(t -> t.id().equals(s.get().town)).isEmpty()) return false;
        PacketDistributor.sendToPlayer(p, view(p, s.get()));
        return true;
    }

    static Open view(ServerPlayer p, Sieges.Siege s) {
        RivalCity c = RivalCityData.get(p.server).get(s.city).orElseThrow();
        boolean storm = Storm.on(p.server, s);
        if (storm) enlist(p.serverLevel(), s);
        Sieges.party(p.serverLevel(), s);
        List<Plot> plots = new ArrayList<>();
        int firing = storm ? Blockade.catapults(p.serverLevel(), s) : 0;
        for (UUID id : s.party) if (p.serverLevel().getEntity(id) instanceof VehicleEntity v) plots.add(new Plot(v.design().name(), v.design().encode(), 0, 0, firing > 0 && !v.knockedOut() && v.stats().catapult(), v.blockPosition()));
        double pace = storm ? pace(p.serverLevel(), s) : 1;
        double before = storm ? AssaultRules.wait(0, s.camp) : 0;
        for (Build b : s.builds) {
            double left = Math.max(0, b.done() - WorldClock.now(p.server)) / pace;
            plots.add(new Plot(b.name(), b.design() == null ? "" : b.design().encode(), left <= 0 ? 0 : (int) Math.round(before + left), (int) Math.round(b.whole() / pace), false, spot(p.serverLevel(), s, b.plot())));
            if (storm) before += left; // one after another
        }
        var places = CityEngines.places(s, c, Sieges.Geo.of(p.server, c));
        int out = (int) places.stream().filter(x -> s.engine(x.key()).out()).count();
        List<String> book = java.util.stream.Stream.concat(VehicleSavedData.get(p.server).garage(p.getUUID()).stream(), VehicleSavedData.get(p.server).shelf(s.town).stream())
                .limit(VehicleRules.GARAGE_SIZE + VehicleRules.SHELF_SIZE).flatMap(e -> e.design().stream()).filter(SiegeCamp::assembles).map(VehicleDesign::encode).distinct().toList();
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        String wait = !storm ? "" : t == null || !Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER) ? "rank"
                : Storm.refusal(p.serverLevel(), s).isPresent() ? "wait" : "";
        int stock = (int) Math.min(Integer.MAX_VALUE, dev.primordia.neoforge.civ.TownSavedData.get(p.server).ledger(s.town).amount(dev.primordia.core.sim.Resource.MATERIALS));
        return new Open(s.banner, c.name(), holder(p.server, s, c), plots, places.size() - out, places.size(), book, storm, stock, wait, Math.max(s.gathers, AssaultRules.wait(0, storm && bodies(p.serverLevel(), s).ready(), s.camp)), (int) Math.round(100 * pace), state(p, s, c), ground(p, s, c));
    }

    private static Ground ground(ServerPlayer p, Sieges.Siege s, RivalCity c) {
        ServerLevel level = p.serverLevel();
        List<BlockPos> plots = new ArrayList<>();
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < Sieges.places(p.server, s); i++) {
            plots.add(spot(level, s, i));
            if (open(level, s, i)) free.add(i);
        }
        return new Ground(gate(level, s, c), plots, free, Armies.seen(p));
    }

    /** The foot of the gate the camp lies before, or the edge of the square of a city without walls. */
    private static BlockPos gate(ServerLevel level, Sieges.Siege s, RivalCity c) {
        Sieges.Geo g = Sieges.Geo.of(level.getServer(), c);
        return BlockPos.containing(g.face(Blockade.gate(s, g), 0));
    }

    /** Who holds a besieged city: a town, or the city its civilization is ruled from; "" for one that answers to nobody. */
    private static String holder(MinecraftServer server, Sieges.Siege s, RivalCity c) {
        if (RivalCities.heldByAnother(server, s.city, s.town))
            return RivalCities.holder(server, s.city).flatMap(id -> dev.primordia.neoforge.civ.TownSavedData.get(server).get(id)).map(Town::name).orElse("");
        UUID seat = dev.primordia.neoforge.civ.rival.Civilizations.seat(server, s.city);
        return seat.equals(s.city) ? "" : RivalCityData.get(server).get(seat).map(RivalCity::name).orElse("");
    }

    private static State state(ServerPlayer p, Sieges.Siege s, RivalCity c) {
        ServerLevel level = p.serverLevel();
        Sieges.Geo g = Sieges.Geo.of(p.server, c);
        long today = WorldClock.day(p.server);
        int inside = c.guards(today);
        double besiegers = Blockade.besiegers(level, s);
        Party party = Armies.with(p).orElse(null);
        int troops = party == null ? 0 : party.roster().size(), held = party == null ? 0 : party.captives().size();
        var sent = Storm.on(p.server, s) ? SentStorm.forecast(p, s, c) : Optional.<dev.primordia.core.civ.war.LordSiegeRules.Forecast>empty();
        ForceDoor door = new ForceDoor(party == null ? 0 : party.roster().fit(Garrisons.day(p.server, s.town)), machines(level, s, x -> true), Defences.ofCity(p.server, s.city), dev.primordia.neoforge.civ.rival.RivalCityWorld.wall(p.server, c));
        SiegeBodies can = Limbs.of(p.server, party == null ? List.of() : List.of(party));
        return new State((int) Math.max(1, today - s.declaredDay + 1), g.walled(), s.walls >= 1 ? 0 : Math.max(1, share(1 - s.walls)), share(1 - s.gates[Blockade.gate(s, g).ordinal()]), s.food, s.holds,
                inside, GuardRules.militia(inside), BlockadeRules.outlook(besiegers, CityTroops.strength(p.server, c)), Blockade.comesOut(level, s, c),
                troops, party == null ? 0 : Armies.most(p, s.town), party == null ? 0 : troops - party.roster().fit(Garrisons.day(p.server, s.town)), party == null ? 0 : Armies.days(p.server, party, party.food()),
                party == null ? 0 : RosterRules.morale(Armies.morale(p.server, party)),
                sent.map(dev.primordia.core.civ.war.LordSiegeRules.Forecast::outlook).orElse(State.NOBODY), sent.map(dev.primordia.core.civ.war.LordSiegeRules.Forecast::fall).orElse(0),
                door.lines(), can.climb(), can.ram(), can.neither(), can.breaks(g.wall() == dev.primordia.core.civ.rival.RivalCityLayout.Wall.STONE), party == null ? List.of() : kinds(p.server, party), s.larder.ordinal(), s.tunnel, Blockade.night(p.server, c));
    }

    /** What each species of a party's fit troops does, the most of them first. */
    private static List<Kind> kinds(MinecraftServer server, Party party) {
        Map<UUID, Integer> many = new java.util.LinkedHashMap<>();
        Map<UUID, dev.primordia.core.civ.war.Squad> one = new java.util.HashMap<>();
        for (Armies.Unit u : Armies.units(server, party)) if (u.fit() > 0) {
            many.merge(u.squad().species(), u.fit(), Integer::sum);
            one.putIfAbsent(u.squad().species(), u.squad());
        }
        return many.entrySet().stream().sorted(java.util.Comparator.comparingInt((Map.Entry<UUID, Integer> e) -> -e.getValue())).limit(Kind.MOST).map(e -> {
            Limbs l = Limbs.of(server, one.get(e.getKey()));
            String name = dev.primordia.neoforge.species.SpeciesRegistry.get(server).find(e.getKey()).map(x -> x.name()).or(() -> Garrisons.look(server, one.get(e.getKey())).map(g -> g.name())).orElse("?");
            boolean over = l.climb() == 0 && Armies.units(server, party).stream().anyMatch(u -> u.fit() > 0 && u.squad().species().equals(e.getKey()) && Crossers.how(u.squad()) != null);
            return new Kind(name, e.getValue(), over ? 1 : l.climb(), l.ram(), l.heavy() && !over);
        }).toList();
    }

    /** How many war vehicles the camp has, those still being built among them, of the sort asked for. */
    private static int machines(ServerLevel level, Sieges.Siege s, java.util.function.Predicate<VehicleDesign> sort) {
        java.util.stream.Stream<VehicleDesign> there = s.party.stream().map(level::getEntity).filter(VehicleEntity.class::isInstance).map(VehicleEntity.class::cast).filter(v -> !v.knockedOut()).map(VehicleEntity::design);
        return (int) java.util.stream.Stream.concat(there, s.builds.stream().flatMap(b -> b.design() != null ? java.util.stream.Stream.of(b.design()) : b.work() == null ? java.util.stream.Stream.empty() : b.work().design(VehicleLooks.DEFAULT).stream())).filter(MachineRules::machine).filter(sort).count();
    }

    private static int share(double of) {
        return (int) Math.round(100 * Math.max(0, Math.min(1, of)));
    }

    /** The leader or a steward calls the siege off: the banner comes down, and they have it back. Returns why not, if not. */
    static Optional<net.minecraft.network.chat.Component> lift(ServerPlayer p, BlockPos banner) {
        Sieges.Siege s = at(p, banner).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (s == null || t == null || !t.id().equals(s.town)) return Optional.of(Notify.text("civ.siege_camp.not_yours"));
        if (s.fighting()) return Optional.of(Notify.text("civ.siege_camp.assault_on"));
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER)) return Optional.of(Notify.text("civ.siege_camp.lift_rank", t.name()));
        ServerLevel level = p.serverLevel();
        if (level.getBlockState(banner).is(Sieges.WAR_BANNER.get())) {
            level.removeBlock(banner, false); // its removal ends the siege
            Block.popResource(level, banner, new ItemStack(Sieges.WAR_BANNER_ITEM.get()));
        } else Sieges.endAndClear(p.server, level, s);
        return Optional.empty();
    }

    /** Pays for a blueprint and sets the crews to it, or says why not. */
    static Optional<net.minecraft.network.chat.Component> start(ServerPlayer p, BlockPos banner, VehicleDesign d, boolean byDay, int plot) {
        Optional<Sieges.Siege> found = at(p, banner);
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        if (found.isEmpty() || town.isEmpty() || !town.get().id().equals(found.get().town)) return Optional.of(Notify.text("civ.siege_camp.not_yours"));
        Sieges.Siege s = found.get();
        boolean storm = Storm.on(p.server, s);
        if (s.fighting() && storm) return Optional.of(Notify.text("civ.siege_camp.assault_on"));
        if (!byDay && !storm || s.fighting()) return Optional.of(Notify.text("civ.siege_camp.by_day"));
        Optional<String> no = Vehicles.refusal(p);
        if (no.isPresent()) return Optional.of(net.minecraft.network.chat.Component.literal(no.get()));
        if (!assembles(d)) return Optional.of(Notify.text("civ.siege_camp.not_for_war"));
        if (storm && onlyRams(d)) return Optional.of(Notify.text("civ.siege_camp.ram_no_use"));
        Optional<net.minecraft.network.chat.Component> room = room(p, s, d);
        if (room.isPresent()) return room;
        boolean free = p.getAbilities().instabuild;
        if (!free) {
            Map<String, Integer> cost = VehicleRules.cost(d);
            Optional<net.minecraft.network.chat.Component> lacks = lacks(p, cost);
            if (lacks.isPresent()) return lacks;
            for (var e : cost.entrySet()) Vehicles.take(p, e.getKey(), e.getValue());
        }
        add(p, s, null, d, VehicleRules.campTicks(d), !free, plot);
        return Optional.empty();
    }

    private static void add(ServerPlayer p, Sieges.Siege s, @Nullable CampWork work, @Nullable VehicleDesign d, int ticks, boolean paid, int plot) {
        s.builds.add(new Build(work, d, p.getUUID(), WorldClock.now(p.server) + ticks, paid, plot(p.serverLevel(), s, plot), false));
        Sieges.Data.get(p.server).setDirty();
        if (d != null) Vehicles.keep(p, d);
        p.level().playSound(null, s.banner, PrimordiaSounds.WORKSHOP_DESIGN.get(), SoundSource.BLOCKS, 1f, 1f);
    }

    /** Why the camp or the town has no room for one more, if it hasn't. */
    private static Optional<net.minecraft.network.chat.Component> room(ServerPlayer p, Sieges.Siege s, VehicleDesign d) {
        int places = Sieges.places(p.server, s);
        if (Sieges.party(p.serverLevel(), s) >= places) return Optional.of(Notify.text("civ.sieges.party_full", places));
        if (Vehicles.unpaidToday(p.server, s.town)) return Optional.of(Notify.text("civ.siege_camp.upkeep_short"));
        return Vehicles.full(p.server, s.town, d).map(x -> x);
    }

    private static Optional<net.minecraft.network.chat.Component> lacks(ServerPlayer p, Map<String, Integer> items) {
        for (var e : items.entrySet()) if (Vehicles.count(p, e.getKey()) < e.getValue())
            return Optional.of(Notify.text("civ.siege_camp.not_enough", Vehicles.itemWords(e.getKey()), Vehicles.count(p, e.getKey()), e.getValue()));
        return Optional.empty();
    }

    /**
     * The leader or a steward orders an engine for a plot: its wood from the town's stockpile, the rest from
     * their own hands. Returns why not, if not.
     */
    static Optional<net.minecraft.network.chat.Component> order(ServerPlayer p, BlockPos banner, CampWork w, int plot) {
        Sieges.Siege s = at(p, banner).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (s == null || t == null || !t.id().equals(s.town)) return Optional.of(Notify.text("civ.siege_camp.not_yours"));
        if (!Storm.on(p.server, s)) return Optional.of(Notify.text("civ.storm.at_dusk"));
        if (s.fighting()) return Optional.of(Notify.text("civ.siege_camp.assault_on"));
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER)) return Optional.of(Notify.text("civ.storm.rank", t.name()));
        VehicleDesign d = CampWork.offered().contains(w) ? w.design(Vehicles.speciesLooks(p)).orElse(null) : null;
        if (d == null) return Optional.of(Notify.text("civ.siege_camp.ram_no_use"));
        Optional<String> no = Vehicles.refusal(p);
        if (no.isPresent()) return Optional.of(net.minecraft.network.chat.Component.literal(no.get()));
        Optional<net.minecraft.network.chat.Component> room = room(p, s, d);
        if (room.isPresent()) return room;
        boolean free = p.getAbilities().instabuild;
        if (!free) {
            Optional<net.minecraft.network.chat.Component> lacks = lacks(p, w.items());
            if (lacks.isPresent()) return lacks;
            if (!TownStores.spend(p, t.id(), w.materials(), 0, "")) return Optional.of(Notify.text("civ.siege_camp.stock_short", w.materials(),
                    dev.primordia.neoforge.civ.TownSavedData.get(p.server).ledger(t.id()).amount(dev.primordia.core.sim.Resource.MATERIALS)));
            for (var e : w.items().entrySet()) Vehicles.take(p, e.getKey(), e.getValue());
        }
        add(p, s, w, d, w.ticks(), !free, plot);
        return Optional.empty();
    }

    // ---- the work ----------------------------------------------------------------------------------------------

    /**
     * One second of the camp: hammering, and each vehicle set down beside the banner when it is done. What was ordered
     * here goes on only while a member of the town is in the camp's range.
     */
    static void tick(ServerLevel level, Sieges.Siege s) {
        settle(level, s);
        if (s.builds.isEmpty()) return;
        boolean storm = Storm.on(level.getServer(), s), loaded = level.isLoaded(s.banner), manned = loaded && (storm ? kept(level, s) : manned(level, s));
        long now = WorldClock.now(level.getServer());
        // As in Bannerlord: first the camp itself, then one thing after another, and the faster the more hands there are.
        Build turn = !storm || !manned || AssaultRules.wait(0, s.camp) > 0 ? null : s.builds.isEmpty() ? null : s.builds.getFirst();
        if (storm) for (Build b : List.copyOf(s.builds)) put(level, s, b.with(b.done() + Sieges.SECOND - (b == turn ? Math.round(Sieges.SECOND * pace(level, s)) : 0)));
        if (!storm && !manned) for (Build b : List.copyOf(s.builds)) if (b.work() != null) put(level, s, b.with(b.done() + Sieges.SECOND));
        if (!loaded) return;
        for (Build b : List.copyOf(s.builds)) {
            if (now >= b.done()) {
                finish(level, s, b);
                continue;
            }
            BlockPos at = spot(level, s, b.plot());
            if (storm) frame(level, s, b, at, (int) (CampFrames.STEPS * AssaultRules.built(b.done(), now, b.whole())));
            if ((storm ? turn == null || b.plot() != turn.plot() : b.work() != null && !manned)) continue;
            level.sendParticles(ParticleTypes.CRIT, at.getX() + 0.5, at.getY() + 0.8, at.getZ() + 0.5, 5, 0.7, 0.4, 0.7, 0.05);
            if (now / Sieges.SECOND % 3 == 0) level.playSound(null, at, PrimordiaSounds.VEHICLE_REFIT.get(), SoundSource.BLOCKS, 0.4f, 1f);
        }
    }

    /** A member of the town is near enough for the camp to work. */
    private static boolean manned(ServerLevel level, Sieges.Siege s) {
        Town t = dev.primordia.neoforge.civ.TownSavedData.get(level.getServer()).get(s.town).orElse(null);
        if (t == null) return false;
        List<UUID> members = RivalCities.members(level.getServer(), t);
        return level.players().stream().anyMatch(p -> members.contains(p.getUUID()) && p.isAlive() && !p.isSpectator()
                && p.position().distanceTo(s.banner.getCenter()) <= SiegeTuning.now().campRange());
    }

    /** Whether a player is in the camp's range. */
    static boolean inCamp(Sieges.Siege s, ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && s.dim.equals(p.level().dimension().location().toString()) && p.position().distanceTo(s.banner.getCenter()) <= SiegeTuning.now().campRange();
    }

    /** Somebody keeps the siege up: a member of the town in the camp, or a party of the town's that was left there. */
    static boolean kept(ServerLevel level, Sieges.Siege s) {
        return level.isLoaded(s.banner) && manned(level, s) || Armies.all(level.getServer()).stream().anyMatch(a -> a.town().equals(s.town)
                && Armies.number(level.getServer(), a) > 0 && Armies.within(a, s.dim, s.banner.getX(), s.banner.getZ(), SiegeTuning.now().campRange()));
    }

    /** The players of the besiegers' town who are in its camp. */
    static List<ServerPlayer> besiegers(ServerLevel level, Sieges.Siege s) {
        return level.players().stream().filter(p -> inCamp(s, p) && RivalCities.townOf(p.server, p.getUUID()).filter(t -> t.id().equals(s.town)).isPresent()).toList();
    }

    /** How fast the camp works: by the besiegers' troops there who are fit, and its players. */
    static double pace(ServerLevel level, Sieges.Siege s) {
        MinecraftServer server = level.getServer();
        int troops = Armies.all(server).stream().filter(a -> a.town().equals(s.town) && Armies.within(a, s.dim, s.banner.getX(), s.banner.getZ(), SiegeTuning.now().campRange()))
                .flatMap(a -> Armies.units(server, a).stream()).mapToInt(Armies.Unit::fit).sum();
        List<ServerPlayer> here = besiegers(level, s);
        return AssaultRules.pace(troops + here.size()) * (1 + here.stream().mapToDouble(p -> SkillRules.engines(PartySkills.best(p, Skill.BUILDING)) + PartySkills.gift(p, Boon.ENGINES)).max().orElse(0));
    }

    /** Puts a plot's work in the place of what it was. */
    private static void put(ServerLevel level, Sieges.Siege s, Build b) {
        s.builds.replaceAll(x -> x.plot() == b.plot() ? b : x);
        Sieges.Data.get(level.getServer()).setDirty();
    }

    /** What the camp is building nearest an engine of the city's, in its range. */
    static Optional<Build> target(ServerLevel level, Sieges.Siege s, net.minecraft.world.phys.Vec3 from, double range) {
        if (s.builds.isEmpty() || !level.isLoaded(s.banner) || Sieges.flat(s.banner.getCenter(), from) > range + BESIDE + 1) return Optional.empty();
        java.util.function.ToDoubleFunction<Build> far = b -> Sieges.flat(net.minecraft.world.phys.Vec3.atBottomCenterOf(spot(level, s, b.plot())), from);
        return s.builds.stream().filter(b -> far.applyAsDouble(b) <= range).min(java.util.Comparator.comparingDouble(far));
    }

    /** A bolt or a stone comes down on what a plot is building: some of the work is lost. */
    static void struck(ServerLevel level, Sieges.Siege s, int plot) {
        Build b = s.builds.stream().filter(x -> x.plot() == plot).findFirst().orElse(null);
        if (b == null) return;
        put(level, s, b.with(AssaultRules.struck(b.done(), WorldClock.now(level.getServer()), b.whole())));
        BlockPos at = spot(level, s, plot);
        level.playSound(null, at, PrimordiaSounds.RAM_HIT.get(), SoundSource.HOSTILE, 1.2f, 1.3f);
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()),
                at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 30, 0.7, 0.5, 0.7, 0.1);
        for (ServerPlayer p : level.players()) if (RivalCities.townOf(p.server, p.getUUID()).filter(t -> t.id().equals(s.town)).isPresent()
                && p.position().distanceTo(s.banner.getCenter()) <= SiegeTuning.now().campRange()) Notify.bar(p, Notify.Tone.DANGER, "civ.siege_camp.struck", b.name());
    }

    /** The ground of the {@code i}th plot: they lie in a row before the banner, on the side of the gate ({@link CampGround}). */
    static BlockPos spot(ServerLevel level, Sieges.Siege s, int i) {
        double[] banner = middle(s.banner), dir = RivalCityData.get(level.getServer()).get(s.city).map(c -> CampGround.dir(banner, middle(gate(level, s, c)))).orElse(new double[]{0, 1});
        double[] at = CampGround.plot(banner, dir, i, Sieges.places(level.getServer(), s));
        return CityGuards.ground(level, new net.minecraft.world.phys.Vec3(at[0], 0, at[2]));
    }

    /** The plot a vehicle goes back to: the nearest on which no other stands. */
    static net.minecraft.world.phys.Vec3 plotFor(ServerLevel level, Sieges.Siege s, VehicleEntity v) {
        net.minecraft.world.phys.Vec3 best = null;
        for (int i = 0; i < Sieges.places(level.getServer(), s); i++) {
            BlockPos at = spot(level, s, i);
            if (level.getEntitiesOfClass(VehicleEntity.class, new net.minecraft.world.phys.AABB(at).inflate(2), x -> x != v).isEmpty()) {
                var mid = net.minecraft.world.phys.Vec3.atBottomCenterOf(at);
                if (best == null || Sieges.flat(mid, v.position()) < Sieges.flat(best, v.position())) best = mid;
            }
        }
        return best == null ? net.minecraft.world.phys.Vec3.atBottomCenterOf(s.banner) : best;
    }

    /** One second in the camp: a vehicle of the party that stands on a plot, and isn't knocked out, is mended there. */
    static void mend(ServerLevel level, Sieges.Siege s) {
        for (UUID id : s.party) {
            if (!(level.getEntity(id) instanceof VehicleEntity v) || v.knockedOut() || v.getHealth() >= v.getMaxHealth()) continue;
            for (int i = 0; i < Sieges.places(level.getServer(), s); i++)
                if (Sieges.flat(net.minecraft.world.phys.Vec3.atBottomCenterOf(spot(level, s, i)), v.position()) <= ON_PLOT) {
                    v.setHealth(Math.min(v.getMaxHealth(), v.getHealth() + v.getMaxHealth() / dev.primordia.core.civ.war.MachineTuning.now().plotMends()));
                    break;
                }
        }
    }

    /** How near its middle a vehicle stands on a plot. */
    private static final double ON_PLOT = 6;

    private static void frame(ServerLevel level, Sieges.Siege s, Build b, BlockPos at, int step) {
        double[] dir = RivalCityData.get(level.getServer()).get(s.city).map(c -> CampGround.dir(middle(s.banner), middle(gate(level, s, c)))).orElse(new double[]{0, 1});
        CampFrames.show(level, s.city, b.plot(), at, step, b.work(), new double[]{-dir[0], -dir[1]}); // that way is from the gate to the camp
    }

    private static double[] middle(BlockPos p) {
        return new double[]{p.getX() + 0.5, p.getY(), p.getZ() + 0.5};
    }

    private static void finish(ServerLevel level, Sieges.Siege s, Build b) {
        PartySkills.together(level.getServer(), b.by(), Skill.BUILDING, SkillRules.ENGINE);
        CampFrames.clear(s.city, b.plot());
        BlockPos at = spot(level, s, b.plot());
        for (int k = 0, places = Sieges.places(level.getServer(), s); k < places; k++) {
            int i = (b.plot() + k) % places;
            BlockPos here = spot(level, s, i);
            if (!parked(level, here) && (k == 0 || s.builds.stream().noneMatch(x -> x.plot() == i))) {
                at = here;
                break;
            }
        }
        RivalCity c = RivalCityData.get(level.getServer()).get(s.city).orElse(null);
        float yaw = c == null ? 0 : dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(c.x() - at.getX(), c.z() - at.getZ());
        VehicleEntity v = Vehicles.spawn(level, at, b.design(), s.town, yaw);
        s.builds.remove(b);
        Sieges.Data.get(level.getServer()).setDirty();
        if (v == null) {
            if (b.paid()) payBack(level, s, b);
            return;
        }
        s.party.add(v.getUUID());
        VehicleSavedData.get(level.getServer()).addVehicle(s.town, v.getUUID(), b.design().name(), VehicleSavedData.get(level.getServer()).designOf(b.by(), s.town, b.design()));
        v.setPlate(dev.primordia.neoforge.civ.vehicle.VehiclePlate.made(WorldClock.day(level.getServer())));
        done(level, s, b, at, b.name());
        NeoForge.EVENT_BUS.post(new VehicleEvent.Built(v, s.town));
    }

    private static void done(ServerLevel level, Sieges.Siege s, Build b, BlockPos at, String what) {
        level.playSound(null, at, PrimordiaSounds.VEHICLE_BUILT.get(), SoundSource.BLOCKS, 0.7f, 1.2f);
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(b.by());
        if (p != null) Notify.toast(p, "civ.toast.vehicle_ready", Notify.text("civ.siege_camp.ready", what));
    }

    /** The siege is over: what was half assembled is left by the banner as its materials, and wood from the stockpile goes back there. */
    static void abandon(MinecraftServer server, Sieges.Siege s) {
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (level != null) for (Build b : s.builds) if (b.paid() && !b.ready()) payBack(level, s, b);
        s.builds.clear();
        CampFrames.clear(s.city);
    }

    private static void drop(ServerLevel level, BlockPos at, VehicleDesign d) {
        drop(level, at, VehicleRules.cost(d));
    }

    private static void drop(ServerLevel level, BlockPos at, Map<String, Integer> items) {
        items.forEach((key, n) -> {
            var item = Vehicles.representative(key);
            if (item == Items.AIR) return;
            for (int left = n; left > 0; left -= item.getDefaultMaxStackSize())
                Block.popResource(level, at, new ItemStack(item, Math.min(left, item.getDefaultMaxStackSize())));
        });
    }

    // ---- the wire ----------------------------------------------------------------------------------------------

    static void register(IEventBus modBus) {
        CampFrames.register();
        modBus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("7");
            r.playToClient(Open.TYPE, Open.STREAM_CODEC, (msg, ctx) -> dev.primordia.neoforge.client.VehicleClient.open(msg));
            r.playToServer(Assemble.TYPE, Assemble.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p) assemble(p, msg);
            }));
            r.playToServer(Order.TYPE, Order.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p && near(p, msg.banner())) CampWork.of(msg.work()).ifPresent(w -> answer(p, msg.banner(), order(p, msg.banner(), w, msg.plot())));
            }));
            r.playToServer(Sound.TYPE, Sound.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p && near(p, msg.banner())) answer(p, msg.banner(), Storm.sound(p, msg.banner()));
            }));
            r.playToServer(Send.TYPE, Send.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p && near(p, msg.banner())) answer(p, msg.banner(), SentStorm.send(p, msg.banner()));
            }));
            r.playToServer(Lift.TYPE, Lift.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
                if (ctx.player() instanceof ServerPlayer p && near(p, msg.banner())) answer(p, msg.banner(), lift(p, msg.banner()));
            }));
        });
    }

    private static boolean near(ServerPlayer p, BlockPos banner) {
        return p.distanceToSqr(banner.getCenter()) <= REACH * REACH;
    }

    /** Says why an order was refused, and shows the camp as it stands now. */
    private static void answer(ServerPlayer p, BlockPos banner, Optional<? extends net.minecraft.network.chat.Component> why) {
        why.ifPresent(w -> Notify.bar(p, w.copy().withStyle(net.minecraft.ChatFormatting.RED)));
        open(p, banner);
    }

    private static void assemble(ServerPlayer p, Assemble msg) {
        if (!near(p, msg.banner())) return;
        Optional<VehicleDesign> d = VehicleDesign.decode(msg.design());
        if (d.isEmpty()) return;
        var why = start(p, msg.banner(), d.get(), !WorldClock.isNight(p.server), msg.plot());
        answer(p, msg.banner(), why);
    }

    private static final StreamCodec<ByteBuf, String> LINE = ByteBufCodecs.stringUtf8(VehicleDesign.MAX_CODE);
    private static final StreamCodec<ByteBuf, List<String>> LINES = LINE.apply(ByteBufCodecs.list(VehicleRules.GARAGE_SIZE + VehicleRules.SHELF_SIZE));

    /**
     * One plot of the camp. {@code design} is the vehicle's blueprint; {@code left} the ticks until it is made and
     * {@code whole} all it takes, both 0 for a vehicle that stands there; {@code firing}: a catapult at work on the walls; {@code at}: where it is.
     */
    public record Plot(String name, String design, int left, int whole, boolean firing, BlockPos at) {
        static final StreamCodec<ByteBuf, Plot> STREAM_CODEC = StreamCodec.composite(LINE, Plot::name, LINE, Plot::design, ByteBufCodecs.VAR_INT, Plot::left,
                ByteBufCodecs.VAR_INT, Plot::whole, ByteBufCodecs.BOOL, Plot::firing, BlockPos.STREAM_CODEC, Plot::at, Plot::new);
    }

    /**
     * How the camp lies in the world, for the screen that looks at it: the foot of the gate it is before, the ground of each plot and the
     * numbers of those that are free, and who of the player's party stands in the world.
     */
    public record Ground(BlockPos gate, List<BlockPos> plots, List<Integer> free, List<UUID> party) {
        static final StreamCodec<ByteBuf, Ground> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Ground::gate, BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(16)), Ground::plots,
                ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), Ground::free, net.minecraft.core.UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(32)), Ground::party, Ground::new);
    }

    /** One species in the party: how many of it are fit, how well it climbs and rams, 0 for not at all, and whether it is heavy. */
    public record Kind(String name, int many, int climb, int ram, boolean heavy) {
        /** The most that are named. */
        static final int MOST = 8;
        static final StreamCodec<ByteBuf, Kind> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Kind::name, ByteBufCodecs.VAR_INT, Kind::many, ByteBufCodecs.VAR_INT, Kind::climb, ByteBufCodecs.VAR_INT, Kind::ram,
                ByteBufCodecs.BOOL, Kind::heavy, Kind::new);
    }

    private static final StreamCodec<ByteBuf, List<Kind>> KINDS = Kind.STREAM_CODEC.apply(ByteBufCodecs.list(Kind.MOST));

    /**
     * How a siege stands. {@code walls} and {@code gate} are out of 100: what is left of the walls and of the gate before the
     * camp. {@code food} is for how many days the city has some, of {@code holds}. {@code outlook}: how a storm looks
     * ({@link BlockadeRules#outlook}). {@code sally}: whether the garrison would come out against the camp as it stands. Then the player's own
     * party: its troops, how many it may have (0 without a party), the hurt, days of food and morale. {@code sent}: how it looks
     * if they storm without the player, as {@code outlook} or {@link #NOBODY}, and {@code fall}: about how many of them would fall.
     * {@code force}: how the party and the camp's machines stand against its Defenders ({@link ForceDoor#lines}). Then how many of the party's fit troops climb, ram and do
     * neither, the seconds their charges would take to break the gate, 0 for too few, and what each species does. {@code eats}: what the city lives on
     * ({@link dev.primordia.core.civ.war.Larder}), {@code tunnel} whether its tunnel is still open, and {@code night} whether its people are awake at night.
     */
    public record State(int day, boolean walled, int walls, int gate, int food, int holds, int inside, int militia, int outlook, boolean sally,
                        int troops, int most, int hurt, int pack, int morale, int sent, int fall,
                        List<String> force, int climb, int ram, int neither, int breaks, List<Kind> kinds, int eats, boolean tunnel, boolean night) {
        /** There is nobody to send. */
        public static final int NOBODY = 5;
        static final StreamCodec<ByteBuf, State> STREAM_CODEC = StreamCodec.of((buf, m) -> {
            buf.writeBoolean(m.walled);
            buf.writeBoolean(m.sally);
            buf.writeBoolean(m.tunnel);
            buf.writeBoolean(m.night);
            LINES.encode(buf, m.force);
            KINDS.encode(buf, m.kinds);
            for (int i : new int[]{m.day, m.walls, m.gate, m.food, m.holds, m.inside, m.militia, m.outlook, m.troops, m.most, m.hurt, m.pack, m.morale, m.sent, m.fall, m.climb, m.ram, m.neither, m.breaks, m.eats}) ByteBufCodecs.VAR_INT.encode(buf, i);
        }, buf -> {
            boolean walled = buf.readBoolean(), sally = buf.readBoolean(), tunnel = buf.readBoolean(), night = buf.readBoolean();
            List<String> force = LINES.decode(buf);
            List<Kind> kinds = KINDS.decode(buf);
            int[] n = new int[20];
            for (int i = 0; i < n.length; i++) n[i] = ByteBufCodecs.VAR_INT.decode(buf);
            return new State(n[0], walled, n[1], n[2], n[3], n[4], n[5], n[6], n[7], sally, n[8], n[9], n[10], n[11], n[12], n[13], n[14], force, n[15], n[16], n[17], n[18], kinds, n[19], tunnel, night);
        });
    }

    /**
     * Server to client: the camp at a banner. {@code holder} is who holds the city, or "" for one that answers to nobody; {@code plots}
     * are the vehicles there and then what is being made; then the city's engines still standing out of all, and the blueprints.
     * {@code storm}: the town orders engines and sounds the assault here; then the materials in its stockpile, why it can't
     * attack yet ({@code "rank"}: only the leader or a steward may, {@code "wait"}: nothing is ready) or an empty line, and
     * the ticks until it may go on foot, and {@code pace}: how fast the camp works, out of 100 for nine hands.
     */
    public record Open(BlockPos banner, String city, String holder, List<Plot> plots, int engines, int allEngines,
                       List<String> book, boolean storm, int stock, String refusal, int onFoot, int pace, State state, Ground ground) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "open_siege_camp"));
        private static final StreamCodec<ByteBuf, List<Plot>> PLOTS = Plot.STREAM_CODEC.apply(ByteBufCodecs.list(64));
        public static final StreamCodec<ByteBuf, Open> STREAM_CODEC = StreamCodec.of((buf, m) -> {
            BlockPos.STREAM_CODEC.encode(buf, m.banner());
            LINE.encode(buf, m.city());
            LINE.encode(buf, m.holder());
            PLOTS.encode(buf, m.plots());
            ByteBufCodecs.VAR_INT.encode(buf, m.engines());
            ByteBufCodecs.VAR_INT.encode(buf, m.allEngines());
            LINES.encode(buf, m.book());
            buf.writeBoolean(m.storm());
            ByteBufCodecs.VAR_INT.encode(buf, m.stock());
            LINE.encode(buf, m.refusal());
            ByteBufCodecs.VAR_INT.encode(buf, m.onFoot());
            ByteBufCodecs.VAR_INT.encode(buf, m.pace());
            State.STREAM_CODEC.encode(buf, m.state());
            Ground.STREAM_CODEC.encode(buf, m.ground());
        }, buf -> new Open(BlockPos.STREAM_CODEC.decode(buf), LINE.decode(buf), LINE.decode(buf), PLOTS.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), LINES.decode(buf),
                buf.readBoolean(), ByteBufCodecs.VAR_INT.decode(buf), LINE.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), State.STREAM_CODEC.decode(buf), Ground.STREAM_CODEC.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: assemble this blueprint at the banner, on that plot if it is free. The server checks everything again. */
    public record Assemble(BlockPos banner, String design, int plot) implements CustomPacketPayload {
        public static final Type<Assemble> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "siege_camp_assemble"));
        public static final StreamCodec<ByteBuf, Assemble> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Assemble::banner, LINE, Assemble::design, ByteBufCodecs.VAR_INT, Assemble::plot, Assemble::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: build this ({@link CampWork#id}) on that plot, or on another if something is there. The server checks everything again. */
    public record Order(BlockPos banner, String work, int plot) implements CustomPacketPayload {
        public static final Type<Order> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "siege_camp_order"));
        public static final StreamCodec<ByteBuf, Order> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Order::banner, LINE, Order::work, ByteBufCodecs.VAR_INT, Order::plot, Order::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: sound the assault. The server checks everything again. */
    public record Sound(BlockPos banner) implements CustomPacketPayload {
        public static final Type<Sound> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "siege_camp_sound"));
        public static final StreamCodec<ByteBuf, Sound> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Sound::banner, Sound::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: send the player's party in without them. The server checks everything again. */
    public record Send(BlockPos banner) implements CustomPacketPayload {
        public static final Type<Send> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "siege_camp_send"));
        public static final StreamCodec<ByteBuf, Send> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Send::banner, Send::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client to server: call the siege off. The server checks everything again. */
    public record Lift(BlockPos banner) implements CustomPacketPayload {
        public static final Type<Lift> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "siege_camp_lift"));
        public static final StreamCodec<ByteBuf, Lift> STREAM_CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Lift::banner, Lift::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static boolean forTestsOrder(ServerPlayer p, BlockPos banner, CampWork w) {
        return order(p, banner, w, 0).isEmpty();
    }

    /** As if {@code ticks} of the work on every plot had been done. */
    public static void forTestsWork(MinecraftServer server, UUID city, int ticks) {
        Sieges.on(server, city).ifPresent(s -> s.builds.replaceAll(b -> b.with(b.done() - ticks)));
    }

    /** One of the city's shots comes down on a plot. */
    public static void forTestsStruck(ServerLevel level, UUID city, int plot) {
        Sieges.on(level.getServer(), city).ifPresent(s -> struck(level, s, plot));
    }

    /** What stands on a plot in the world: 0 to 6 as the frame grows, -1 for nothing. */
    public static int forTestsFrame(UUID city, int plot) {
        return CampFrames.step(city, plot);
    }

    /** Starts a build as if by day. Returns whether the camp took it. */
    public static boolean forTestsStart(ServerPlayer p, BlockPos banner, VehicleDesign d, boolean byDay) {
        return start(p, banner, d, byDay, 0).isEmpty();
    }

    /** Finishes everything the camp is assembling. */
    public static void forTestsFinish(ServerLevel level, UUID city) {
        Sieges.on(level.getServer(), city).ifPresent(s -> {
            for (Build b : List.copyOf(s.builds)) finish(level, s, b);
        });
    }

    public static int forTestsBuilds(MinecraftServer server, UUID city) {
        return Sieges.on(server, city).map(s -> s.builds.size()).orElse(0);
    }

    /** Whether the siege was called off by {@code p}. */
    public static boolean forTestsLift(ServerPlayer p, BlockPos banner) {
        return lift(p, banner).isEmpty();
    }

    /** The ticks nine troops would still need for the {@code i}th of the works on the camp's plots. */
    public static int forTestsLeft(ServerPlayer p, BlockPos banner, int i) {
        return (int) (at(p, banner).orElseThrow().builds.get(i).done() - WorldClock.now(p.server));
    }

    public static Open forTestsView(ServerPlayer p, BlockPos banner) {
        return view(p, at(p, banner).orElseThrow());
    }
}
