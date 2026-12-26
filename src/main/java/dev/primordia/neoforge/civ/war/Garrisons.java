package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.TownSquad;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.TownArmyPayload;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * A player town's squads (docs/squads.md): one for each finished Barracks, filled from the town's families, paid at dawn and
 * hurt in fights. The rules are {@link SquadRules}, shared with rival cities. A member is a citizen whose job is held at
 * Guard; {@link GuardPosts} puts it on a post and gives it its squad's kind and rank. Here too is the militia, citizens who
 * take up arms while the alarm lasts.
 */
public final class Garrisons {
    private Garrisons() {}

    // ---- what is saved ----------------------------------------------------------------------------------------------

    /**
     * One town's garrison.
     *
     * @param empty   Barracks whose squad stood down, by plot: they stay empty until someone raises a new one
     * @param veteran guards from before there were squads who found no place in one: a new Barracks takes them as Guards
     * @param gone    members lost for good whose creature wasn't there to see; it goes when it is next loaded
     */
    public record Garrison(List<TownSquad> squads, Set<String> empty, Set<UUID> veteran, Set<UUID> gone) {
        static final Garrison NONE = new Garrison(List.of(), Set.of(), Set.of(), Set.of());

        public Garrison {
            squads = List.copyOf(squads);
            empty = Set.copyOf(empty);
            veteran = Set.copyOf(veteran);
            gone = Set.copyOf(gone);
        }

        Garrison withSquads(List<TownSquad> s) {
            return new Garrison(s, empty, veteran, gone);
        }

        Garrison withEmpty(String plot, boolean is) {
            Set<String> e = new HashSet<>(empty);
            if (is) e.add(plot);
            else e.remove(plot);
            return new Garrison(squads, e, veteran, gone);
        }

        Garrison withVeteran(Set<UUID> v) {
            return new Garrison(squads, empty, v, gone);
        }

        Garrison withGone(Set<UUID> g) {
            return new Garrison(squads, empty, veteran, g);
        }

        Garrison each(UnaryOperator<TownSquad> f) {
            return withSquads(squads.stream().map(f).toList());
        }

        public List<Squad> plain() {
            return squads.stream().map(TownSquad::squad).toList();
        }

        public Optional<TownSquad> squad(UUID id) {
            return squads.stream().filter(s -> s.id().equals(id)).findFirst();
        }

        int size() {
            return squads.stream().mapToInt(s -> s.members().size()).sum();
        }
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_garrisons";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        private final Map<UUID, Garrison> towns = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        void put(UUID town, Garrison g) {
            if (!g.equals(towns.put(town, g))) {
                setDirty();
                INDEX.get().remove(town);
            }
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            towns.forEach((town, g) -> l.add(write(town, g)));
            tag.put("Towns", l);
            return Versioned.stamp(tag, SaveFormats.GARRISONS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.GARRISONS);
            Data d = new Data();
            for (Tag x : tag.getList("Towns", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                if (t.hasUUID("Town")) d.towns.put(t.getUUID("Town"), read(t));
            }
            return d;
        }
    }

    public static CompoundTag write(UUID town, Garrison g) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Town", town);
        ListTag squads = new ListTag();
        for (TownSquad s : g.squads()) {
            CompoundTag c = SquadNbt.write(s.squad());
            c.putString("Barracks", s.barracks());
            ListTag members = new ListTag();
            s.members().forEach((id, back) -> {
                CompoundTag m = new CompoundTag();
                m.putUUID("Id", id);
                if (back > 0) m.putLong("Back", back);
                members.add(m);
            });
            c.put("Members", members);
            squads.add(c);
        }
        t.put("Squads", squads);
        ListTag empty = new ListTag();
        g.empty().stream().sorted().forEach(p -> empty.add(StringTag.valueOf(p)));
        t.put("Empty", empty);
        t.put("Veteran", ids(g.veteran()));
        t.put("Gone", ids(g.gone()));
        return t;
    }

    public static Garrison read(CompoundTag t) {
        List<TownSquad> squads = new ArrayList<>();
        for (Tag x : t.getList("Squads", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Map<UUID, Long> members = new LinkedHashMap<>();
            for (Tag y : c.getList("Members", Tag.TAG_COMPOUND))
                if (((CompoundTag) y).hasUUID("Id")) members.put(((CompoundTag) y).getUUID("Id"), ((CompoundTag) y).getLong("Back"));
            SquadNbt.read(c).ifPresent(s -> squads.add(new TownSquad(s, c.getString("Barracks"), members)));
        }
        Set<String> empty = new HashSet<>();
        for (Tag x : t.getList("Empty", Tag.TAG_STRING)) empty.add(x.getAsString());
        return new Garrison(squads, empty, ids(t, "Veteran"), ids(t, "Gone"));
    }

    private static ListTag ids(Set<UUID> ids) {
        ListTag l = new ListTag();
        ids.stream().sorted().forEach(id -> l.add(NbtUtils.createUUID(id)));
        return l;
    }

    private static Set<UUID> ids(CompoundTag t, String key) {
        Set<UUID> out = new HashSet<>();
        for (Tag x : t.getList(key, Tag.TAG_INT_ARRAY)) out.add(UUIDUtil.uuidFromIntArray(((net.minecraft.nbt.IntArrayTag) x).getAsIntArray()));
        return out;
    }

    // ---- looking it up ----------------------------------------------------------------------------------------------

    /** Every member of a town and its squad. */
    private static final ServerScoped<Map<UUID, Map<UUID, TownSquad>>> INDEX = ServerScoped.of(HashMap::new); // memory-only: read from the squads again when they change
    /** Those who fell in the fight a town is in, and won't get up before it ends. */
    private static final ServerScoped<Map<UUID, Set<UUID>>> FALLEN = ServerScoped.of(HashMap::new); // memory-only: a town's raid is settled before the world closes
    /** Each town's citizens under arms while its alarm lasts. */
    private static final ServerScoped<Map<UUID, Set<UUID>>> MILITIA = ServerScoped.of(HashMap::new); // memory-only: they lay down their arms at a restart

    public static Garrison of(MinecraftServer server, UUID town) {
        return Data.get(server).towns.getOrDefault(town, Garrison.NONE);
    }

    /** The squad this citizen of a town serves in. */
    public static Optional<TownSquad> squadOf(MinecraftServer server, UUID town, UUID who) {
        return Optional.ofNullable(INDEX.get().computeIfAbsent(town, k -> {
            Map<UUID, TownSquad> m = new HashMap<>();
            for (TownSquad s : of(server, town).squads()) for (UUID id : s.members().keySet()) m.put(id, s);
            return m;
        }).get(who));
    }

    static long day(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    /** Whether a member of this town is out with a wound and does nothing. */
    public static boolean hurt(MinecraftServer server, UUID town, UUID who) {
        return squadOf(server, town, who).map(s -> !s.fit(who, day(server, town))).orElse(false);
    }

    public static boolean militia(UUID town, UUID who) {
        return MILITIA.get().getOrDefault(town, Set.of()).contains(who);
    }

    /** Whether this citizen lies where it fell until the fight is over. */
    static boolean fallen(UUID town, UUID who) {
        return FALLEN.get().getOrDefault(town, Set.of()).contains(who);
    }

    /** Whether it leads one of the town's squads. */
    static boolean leads(MinecraftServer server, UUID town, UUID who) {
        for (var e : Crews.of(server, town).leaders().entrySet()) if (e.getValue().equals(who)) return e.getKey().startsWith(CrewShares.SQUAD);
        return false;
    }

    /** Those an order to the squad with this number reaches, counted from 1: its members and its leader. */
    static Set<UUID> ordered(MinecraftServer server, UUID town, int number) {
        List<TownSquad> squads = of(server, town).squads();
        if (number < 1 || number > squads.size()) return Set.of();
        TownSquad s = squads.get(number - 1);
        Set<UUID> out = new HashSet<>(s.members().keySet());
        UUID leader = Crews.of(server, town).leaders().get(CrewShares.squad(s.id()));
        if (leader != null) out.add(leader);
        return out;
    }

    /** Whether it goes down and never dies in a fight for its town: squad members, their leaders and the militia. */
    static boolean spared(MinecraftServer server, UUID town, UUID who) {
        return !of(server, town).gone().contains(who) && (squadOf(server, town, who).isPresent() || militia(town, who) || leads(server, town, who));
    }

    /** The marks a member wears ({@link dev.primordia.core.anim.SquadMarks}): its first fit member carries the squad's banner. 0 for a guard in no squad. */
    static int marks(MinecraftServer server, Town t, UUID who, int colour) {
        return squadOf(server, t.id(), who).map(s -> dev.primordia.core.anim.SquadMarks.of(colour,
                s.fit(day(server, t.id())).stream().findFirst().filter(who::equals).isPresent(), s.squad().rank() == Squad.Rank.VETERAN)).orElse(0);
    }

    /** The colour a town flies. */
    static int colour(MinecraftServer server, Town t) {
        return net.minecraft.world.item.DyeColor.byName(dev.primordia.neoforge.civ.TownLooks.now(server, t).colour(), net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
    }

    /** The jobs of a town's citizens as {@code pins} has them, with everyone in a squad at Guard. */
    public static Map<UUID, String> pins(MinecraftServer server, UUID town, Map<UUID, String> pins) {
        Garrison g = of(server, town);
        if (g.size() == 0) return pins;
        Map<UUID, String> out = new HashMap<>(pins);
        for (TownSquad s : g.squads()) for (UUID id : s.members().keySet()) out.put(id, Roles.GUARD);
        return out;
    }

    // ---- strength ---------------------------------------------------------------------------------------------------

    /** What would meet a raid now: guards who can fight, militia, and what both are worth in Guards. */
    public record Defence(int guards, int militia, double strength) {}

    public static Defence defence(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        if (tribe == null) return new Defence(0, 0, 0);
        List<Squad> squads = of(server, t.id()).plain();
        long day = day(server, t.id());
        int alone = (int) tribe.members().stream().filter(m -> m.role().equals(Roles.GUARD) && squadOf(server, t.id(), m.id()).isEmpty()).count();
        int militia = militia(server, t, tribe);
        return new Defence(SquadRules.fit(squads, day) + alone, militia,
                SquadRules.strength(squads, day) + alone + SquadRules.militiaStrength(militia));
    }

    /** How many citizens would arm: never more than there are who don't guard already. A town's Order is its mood. */
    private static int militia(MinecraftServer server, Town t, Tribe tribe) {
        int free = (int) tribe.members().stream().filter(m -> m.kin() && !m.role().equals(Roles.GUARD) && squadOf(server, t.id(), m.id()).isEmpty()).count();
        return Math.min(free, SquadRules.militia(tribe.population(), (int) Math.round(Moods.of(server, t.id()).mood())));
    }

    // ---- keeping the squads -----------------------------------------------------------------------------------------

    /** The plots of a town's Barracks: every one that stands or is being raised, or only those finished. */
    static List<String> barracks(MinecraftServer server, UUID town, boolean finished) {
        return TownSavedData.get(server).buildings(town).stream()
                .filter(b -> b.kind() == TownBuilding.BARRACKS && (b.done() || !finished)).map(b -> b.plot().key()).distinct().toList();
    }

    /**
     * Brings a town's squads in line with its citizens and its Barracks: whoever died or left is off the list, a squad whose
     * Barracks is gone stands down, and a new Barracks gets a squad. In a town seen for the first time, as in every world
     * from before there were squads, the guards it has become squads of Guards.
     */
    static void keep(MinecraftServer server, Town t, Tribe tribe) {
        Data data = Data.get(server);
        boolean first = !data.towns.containsKey(t.id());
        Garrison g = of(server, t.id());
        Set<UUID> here = new LinkedHashSet<>();
        for (TribeMember m : tribe.members()) here.add(m.id());
        List<TownSquad> squads = new ArrayList<>();
        List<String> all = barracks(server, t.id(), false);
        for (TownSquad s : g.squads()) {
            if (!all.contains(s.barracks())) {
                release(server, t, s, "gone");
                continue;
            }
            List<UUID> left = s.members().keySet().stream().filter(id -> !here.contains(id)).toList();
            squads.add(left.isEmpty() ? s : s.without(left));
        }
        Set<UUID> serving = new HashSet<>();
        for (TownSquad s : squads) serving.addAll(s.members().keySet());
        List<UUID> guards = new ArrayList<>();
        for (TribeMember m : tribe.members()) if (m.kin() && m.role().equals(Roles.GUARD) && !serving.contains(m.id())) guards.add(m.id());
        Set<UUID> veteran = new HashSet<>(first ? guards : g.veteran());
        veteran.retainAll(here);
        for (String plot : barracks(server, t.id(), true)) {
            if (g.empty().contains(plot) || squads.stream().anyMatch(s -> s.barracks().equals(plot))) continue;
            TownSquad s = raise(server, t, tribe, plot, guards, veteran, first ? Integer.MAX_VALUE : SquadRules.most(tribe.population()) - serving.size());
            guards.removeAll(s.members().keySet());
            serving.addAll(s.members().keySet());
            veteran.removeAll(s.members().keySet());
            squads.add(s);
        }
        Set<String> empty = new HashSet<>(g.empty());
        empty.retainAll(all);
        data.put(t.id(), new Garrison(squads, empty, veteran, g.gone()));
    }

    /** A Barracks' new squad: the town's guards who serve in none, those from before there were squads first and as Guards. */
    private static TownSquad raise(MinecraftServer server, Town t, Tribe tribe, String plot, List<UUID> guards, Set<UUID> veteran, int most) {
        List<UUID> old = guards.stream().filter(veteran::contains).toList();
        List<UUID> who = old.isEmpty() ? guards : old;
        UUID id = UUID.randomUUID(), species = OwnershipData.get(server).settlement(t.id()).map(s -> s.species()).orElse(t.id());
        Squad levies = Squad.levies(id, 0, species, new Claimant(Claimant.SETTLEMENT, t.id()));
        Squad s = old.isEmpty() ? levies : new Squad(id, Squad.Rank.GUARD, Optional.empty(), 0, List.of(), species, levies.home(), 0, 0, 0);
        return TownSquad.of(s, plot, who.subList(0, Math.max(0, Math.min(who.size(), most))));
    }

    /** A squad's members go back to being citizens. Whoever keeps the list takes it off. */
    private static void release(MinecraftServer server, Town t, TownSquad s, String why) {
        Crews.leader(server, t.id(), CrewShares.squad(s.id()), null);
        Tribes.level(server, t.id()).ifPresent(level -> {
            for (UUID id : s.members().keySet()) if (level.getEntity(id) instanceof CreatureEntity c) GuardPosts.disarm(c);
        });
        Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison." + why, t.name());
    }

    // ---- a new day --------------------------------------------------------------------------------------------------

    /** Dawn of a town's online day: wages, wounds, drill and one new member for each squad with room. */
    public static void dawn(MinecraftServer server, Town t) {
        Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
        if (tribe.isEmpty()) return;
        keep(server, t, tribe.get());
        Garrison g = of(server, t.id());
        if (g.squads().isEmpty()) return;
        long day = day(server, t.id());
        List<TownSquad> squads = new ArrayList<>();
        Set<String> empty = new HashSet<>(g.empty());
        int unpaid = 0;
        for (TownSquad s : g.squads()) {
            boolean paid = Money.charge(server, t.id(), CivTuning.money(SquadRules.wage(s.squad())), MoneyRules.WAGES);
            Squad now = paid ? SquadRules.paid(s.squad()) : SquadRules.unpaid(s.squad());
            if (!paid) unpaid++;
            if (SquadRules.standsDown(now)) {
                release(server, t, s, "unpaid_out");
                empty.add(s.barracks());
                continue;
            }
            // Only the members who can stand drill, so a squad with nobody fit learns nothing.
            Squad drilled = s.healed(day).squad().fit(day) == 0 ? now : SquadRules.drilled(now, drillADay(server, t, tribe.get(), s));
            tellRank(server, t, now, drilled);
            squads.add(s.with(drilled).healed(day));
        }
        Data.get(server).put(t.id(), new Garrison(squads, empty, g.veteran(), g.gone()));
        refill(server, t, tribe.get());
        if (unpaid > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.unpaid", t.name(), unpaid);
        TribeSavedData.get(server).get(t.id()).ifPresent(tr -> TribeRoles.recheck(server, tr));
    }

    static int drillADay(MinecraftServer server, Town t, Tribe tribe, TownSquad s) {
        int level = TownSavedData.get(server).buildings(t.id()).stream()
                .filter(b -> b.kind() == TownBuilding.BARRACKS && b.done() && b.plot().key().equals(s.barracks())).mapToInt(TownBuilding.Placed::level).max().orElse(1);
        UUID leader = Crews.leaders(server, tribe).get(CrewShares.squad(s.id()));
        boolean good = leader != null && Tribes.level(server, t.id()).map(l -> l.getEntity(leader) instanceof CreatureEntity c && !c.isDowned()
                && NestRoles.pips(Roles.GUARD, TribeRoles.skills(c).getOrDefault(Roles.GUARD, 0.0)) >= NestRoles.MAX_PIPS).orElse(false);
        return SquadRules.drillADay(level, good);
    }

    /** Families fill the empty places: whoever has nothing to do first, never one the player pinned to a job. */
    private static void refill(MinecraftServer server, Town t, Tribe tribe) {
        Garrison g = of(server, t.id());
        int room = SquadRules.most(tribe.population()) - g.size();
        if (room <= 0) return;
        Set<UUID> pinned = TribeWorkData.get(server).of(tribe).pins().keySet();
        Optional<ServerLevel> level = Tribes.level(server, t.id());
        List<TribeMember> willing = new ArrayList<>(tribe.members().stream().filter(m -> m.kin() && !pinned.contains(m.id()) && squadOf(server, t.id(), m.id()).isEmpty()
                && !(level.isPresent() && level.get().getEntity(m.id()) instanceof CreatureEntity c && c.isBaby())).toList());
        willing.sort(Comparator.comparingInt(m -> m.role().equals(Roles.GUARD) ? 0 : m.role().equals(Roles.IDLE) ? 1 : 2));
        List<TownSquad> squads = new ArrayList<>();
        int next = 0;
        for (TownSquad s : g.squads()) {
            int joins = SquadRules.joins(s.squad(), Math.min(room, willing.size() - next), 1);
            for (int i = 0; i < joins; i++) s = s.join(willing.get(next++).id());
            room -= joins;
            squads.add(s);
        }
        Data.get(server).put(t.id(), g.withSquads(squads));
    }

    private static void tellRank(MinecraftServer server, Town t, Squad was, Squad now) {
        if (was.rank() != now.rank())
            Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.rank_" + now.rank().name().toLowerCase(java.util.Locale.ROOT), t.name());
    }

    // ---- fights -----------------------------------------------------------------------------------------------------

    /** It has fallen for good this fight: it lies there until the fight is over. */
    static void fell(UUID town, UUID who) {
        FALLEN.get().computeIfAbsent(town, k -> new LinkedHashSet<>()).add(who);
    }

    /** A town's fight is over, won or lost: the squads learn from it, and the fallen are hurt or, if it was lost, some are gone. */
    static void fought(MinecraftServer server, Town t, boolean won) {
        Set<UUID> fell = FALLEN.get().remove(t.id());
        settle(server, t, fell == null ? Set.of() : fell, won, won);
    }

    /** The same for a raid nobody was home to see: who fell comes from how strong the town is. Returns whether it held. */
    static boolean unseen(MinecraftServer server, Town t, int raiders) {
        Defence d = defence(server, t);
        boolean won = SquadRules.holdsUnseen(d.strength(), raiders);
        List<UUID> fit = new ArrayList<>();
        for (TownSquad s : of(server, t.id()).squads()) fit.addAll(s.fit(day(server, t.id())));
        int n = SquadRules.fallenUnseen(d.strength(), raiders, fit.size());
        Collections.shuffle(fit, new Random(server.overworld().getRandom().nextLong()));
        for (UUID id : fit.subList(0, n)) fell(t.id(), id);
        return won;
    }

    private static void settle(MinecraftServer server, Town t, Collection<UUID> fell, boolean won, boolean counts) {
        Garrison g = of(server, t.id());
        long day = day(server, t.id());
        boolean healer = TribeSavedData.get(server).get(t.id()).map(tr -> !TribeCombatRules.healers(tr).isEmpty()).orElse(false);
        List<UUID> members = new ArrayList<>(fell.stream().filter(id -> squadOf(server, t.id(), id).isPresent()).toList());
        Collections.shuffle(members, new Random(server.overworld().getRandom().nextLong()));
        List<UUID> gone = members.subList(0, SquadRules.lost(members.size(), won));
        List<TownSquad> squads = new ArrayList<>();
        for (TownSquad s : g.squads()) {
            Squad after = counts && s.squad().fit(day) > 0 ? SquadRules.won(s.squad()) : s.squad();
            tellRank(server, t, s.squad(), after);
            squads.add(s.with(after).without(gone).hurt(fell, SquadRules.back(day, healer)));
        }
        Set<UUID> lost = new HashSet<>(g.gone());
        lost.addAll(gone);
        Data.get(server).put(t.id(), g.withSquads(squads).withGone(lost));
        for (UUID id : gone) Tribes.lost(server, id);
        bury(server, t.id());
        Tribes.level(server, t.id()).ifPresent(level -> {
            for (UUID id : fell) if (level.getEntity(id) instanceof CreatureEntity c && c.isDowned()) c.getUp((float) GuardRules.RECOVER_HEALTH);
        });
        int hurt = members.size() - gone.size();
        if (!members.isEmpty()) Notify.eventAll(server, RivalCities.members(server, t), "town",
                gone.isEmpty() ? "civ.garrison.hurt" : "civ.garrison.lost", t.name(), hurt, gone.size());
    }

    /** Takes the creatures of those lost for good out of the world, now or when they are next loaded. */
    private static void bury(MinecraftServer server, UUID town) {
        Garrison g = of(server, town);
        if (g.gone().isEmpty()) return;
        Set<UUID> left = new HashSet<>(g.gone());
        Tribes.level(server, town).ifPresent(level -> left.removeIf(id -> {
            if (!(level.getEntity(id) instanceof CreatureEntity c)) return false;
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, c.getX(), c.getY() + 0.5, c.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
            c.discard();
            return true;
        }));
        Data.get(server).put(town, g.withGone(left));
    }

    // ---- while the alarm lasts --------------------------------------------------------------------------------------

    /** Every guard sweep: keeps the squads, and calls out the militia or sends it home. */
    static void tick(ServerLevel level, Town t, Tribe tribe) {
        MinecraftServer server = level.getServer();
        keep(server, t, tribe);
        bury(server, t.id());
        boolean alarm = GuardPosts.alarmed(server, t.id());
        if (!alarm && FALLEN.get().containsKey(t.id())) { // a skirmish or a rival tribe's raid: nobody is lost, nobody learns
            Set<UUID> fell = FALLEN.get().remove(t.id());
            settle(server, t, fell, true, false);
        }
        Set<UUID> armed = MILITIA.get().get(t.id());
        if (alarm && armed == null) {
            BlockPos hall = TownRaids.hall(t);
            List<CreatureEntity> near = new ArrayList<>();
            for (TribeMember m : tribe.members())
                if (m.kin() && !m.role().equals(Roles.GUARD) && level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && !c.isBaby() && !c.isDowned()) near.add(c);
            near.sort(Comparator.comparingDouble(c -> c.blockPosition().distSqr(hall)));
            Set<UUID> who = new LinkedHashSet<>();
            for (CreatureEntity c : near.subList(0, Math.min(near.size(), militia(server, t, tribe)))) who.add(c.getUUID());
            MILITIA.get().put(t.id(), who);
            if (!who.isEmpty()) {
                TribeRoles.recheck(server, tribe);
                Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.garrison.militia", t.name(), who.size());
            }
        } else if (!alarm && armed != null) {
            MILITIA.get().remove(t.id());
            for (UUID id : armed) if (level.getEntity(id) instanceof CreatureEntity c) {
                if (c.isDowned()) c.getUp((float) GuardRules.RECOVER_HEALTH);
                GuardPosts.disarm(c);
            }
            if (!armed.isEmpty()) TribeRoles.recheck(server, tribe);
        }
    }

    // ---- what the player decides ------------------------------------------------------------------------------------

    /** The Army page: {@code kind|squad|WARDEN}, {@code stand_down|squad|} or {@code raise||plot}. The leader and stewards may. */
    public static boolean act(ServerPlayer p, UUID town, String text) {
        String[] a = text.split("\\|", -1);
        MinecraftServer server = p.server;
        Optional<Town> t = TownSavedData.get(server).get(town);
        Optional<Tribe> tribe = TribeSavedData.get(server).get(town);
        if (a.length != 3 || t.isEmpty() || tribe.isEmpty() || !dev.primordia.neoforge.civ.Roles.check(p, t.get(), TownRoles.Act.WAR_BANNER)) return false;
        Garrison g = of(server, town);
        if (a[0].equals("raise")) {
            if (!g.empty().contains(a[2])) return false;
            Data.get(server).put(town, g.withEmpty(a[2], false));
            keep(server, t.get(), tribe.get());
        } else {
            Optional<TownSquad> s = g.squads().stream().filter(x -> x.id().toString().equals(a[1])).findFirst();
            if (s.isEmpty()) return false;
            if (a[0].equals("kind")) {
                Optional<GuardRules.Kit> kit = java.util.Arrays.stream(GuardRules.Kit.values()).filter(k -> k.name().equals(a[2])).findFirst();
                if (kit.isEmpty() || !s.get().squad().wantsKind()) return false;
                Data.get(server).put(town, g.each(x -> x.id().equals(s.get().id()) ? x.with(x.squad().withKind(kit.get())) : x));
            } else if (a[0].equals("stand_down")) {
                if (GuardPosts.alarmed(server, town)) {
                    Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.not_now");
                    return false;
                }
                release(server, t.get(), s.get(), "stood_down");
                Data.get(server).put(town, g.withSquads(g.squads().stream().filter(x -> !x.id().equals(s.get().id())).toList()).withEmpty(s.get().barracks(), true));
            } else return false;
        }
        TribeRoles.recheck(server, tribe.get());
        return true;
    }

    /** The Army page. */
    public static TownArmyPayload view(MinecraftServer server, Tribe tribe) {
        Optional<Town> t = TownSavedData.get(server).get(tribe.id());
        if (t.isEmpty()) return TownArmyPayload.NONE;
        Garrison g = of(server, tribe.id());
        long day = day(server, tribe.id());
        SquadTuning n = SquadTuning.now();
        Map<String, UUID> leaders = Crews.leaders(server, tribe);
        List<TownArmyPayload.Squad> squads = new ArrayList<>();
        int wages = 0;
        for (TownSquad ts : g.squads()) {
            Squad s = ts.squad();
            int wage = CivTuning.money(SquadRules.wage(s)), hurt = s.size() - s.fit(day);
            wages += wage;
            long back = s.hurt().stream().filter(b -> b > day).min(Long::compare).orElse(day) - day;
            squads.add(new TownArmyPayload.Squad(s.id(), s.rank().ordinal(), s.kind().map(Enum::name).orElse(""), s.size(), hurt, (int) back, s.wins(),
                    s.rank() == Squad.Rank.LEVY ? s.drill() : s.wins(), s.rank() == Squad.Rank.LEVY ? n.drillDays() : s.rank() == Squad.Rank.GUARD ? n.winsToVeteran() : 0,
                    s.unpaid(), wage, Optional.ofNullable(leaders.get(CrewShares.squad(s.id())))));
        }
        Defence d = defence(server, t.get());
        int food = (int) Math.round((double) dev.primordia.core.tribe.TribeRules.upkeep(tribe.population()) * g.size() / Math.max(1, tribe.population()));
        return new TownArmyPayload(squads, g.empty().stream().sorted().toList(), barracks(server, tribe.id(), true).size(), g.size(), tribe.population(),
                SquadRules.most(tribe.population()), wages, food, d.guards(), d.militia());
    }

    /** What the Hall's "Needs you" list says of the garrison: squads without pay, and squads whose kind nobody has picked. */
    public static int unpaid(MinecraftServer server, UUID town) {
        return (int) of(server, town).squads().stream().filter(s -> s.squad().unpaid() > 0).count();
    }

    public static int wantKind(MinecraftServer server, UUID town) {
        return (int) of(server, town).squads().stream().filter(s -> s.squad().wantsKind()).count();
    }

    public static void forget(MinecraftServer server, UUID town) {
        Data d = Data.get(server);
        if (d.towns.remove(town) != null) d.setDirty();
        INDEX.get().remove(town);
        FALLEN.get().remove(town);
        MILITIA.get().remove(town);
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsPut(MinecraftServer server, UUID town, Garrison g) {
        Data.get(server).put(town, g);
    }

    public static void forTestsFell(UUID town, UUID who) {
        fell(town, who);
    }

    public static void forTestsFought(MinecraftServer server, Town t, boolean won) {
        fought(server, t, won);
    }
}
