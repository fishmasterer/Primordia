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
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.TroopTypes;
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
            if (!s.auto()) c.putBoolean("ByHand", true);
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

    /** A town's squad as it was saved, with what it can't be read without: who it is, and where its people are from. It keeps its rank, its members and all it has learnt. */
    private static CompoundTag mended(CompoundTag town, CompoundTag squad) {
        UUID of = town.hasUUID("Town") ? town.getUUID("Town") : new UUID(0, 0);
        CompoundTag c = squad.copy();
        if (!c.hasUUID("Id")) c.putUUID("Id", UUID.nameUUIDFromBytes((of + "#" + c.getString("Barracks")).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        if (!c.hasUUID("Species")) c.putUUID("Species", of);
        if (Claimant.parse(c.getString("Home")).isEmpty()) c.putString("Home", new Claimant(Claimant.SETTLEMENT, of).key());
        return c;
    }

    public static Garrison read(CompoundTag t) {
        List<TownSquad> squads = new ArrayList<>();
        for (Tag x : t.getList("Squads", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            Map<UUID, Long> members = new LinkedHashMap<>();
            for (Tag y : c.getList("Members", Tag.TAG_COMPOUND))
                if (((CompoundTag) y).hasUUID("Id")) members.put(((CompoundTag) y).getUUID("Id"), ((CompoundTag) y).getLong("Back"));
            SquadNbt.read(mended(t, c)).ifPresent(s -> squads.add(new TownSquad(s, c.getString("Barracks"), members, !c.getBoolean("ByHand"))));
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
    /** What each squad has learnt in the fight its town is in, by town. */
    private static final ServerScoped<Map<UUID, Map<UUID, Double>>> LEARNT = ServerScoped.of(HashMap::new); // memory-only: a town's raid is settled before the world closes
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

    /** Those an order to a town's troops of a group reaches: the members of its squads and their leaders. */
    static Set<UUID> ordered(MinecraftServer server, UUID town, Troop.Group group) {
        Set<UUID> out = new HashSet<>();
        Map<String, UUID> leaders = Crews.of(server, town).leaders();
        for (TownSquad s : of(server, town).squads()) {
            if (s.squad().troop().filter(x -> x.role().group() == group).isEmpty()) continue;
            out.addAll(s.members().keySet());
            UUID leader = leaders.get(CrewShares.squad(s.id()));
            if (leader != null) out.add(leader);
        }
        return out;
    }

    /** Whether it goes down and never dies in a fight for its town: squad members, their leaders and the militia. */
    static boolean spared(MinecraftServer server, UUID town, UUID who) {
        return !of(server, town).gone().contains(who) && (squadOf(server, town, who).isPresent() || militia(town, who) || leads(server, town, who));
    }

    /**
     * The marks one of a town's own wears ({@link dev.primordia.core.anim.SquadMarks}): a troop its squad's, whose first fit member
     * carries the banner. A family's members look plain at home too, so that being called up only adds the cloth. A troop of the
     * player's own species is dressed like any other; at home that species keeps its design. 0 for a
     * companion, and for anyone of the player's own species outside a squad.
     */
    static int marks(MinecraftServer server, Town t, Tribe tribe, TribeMember m, CreatureEntity c, int colour) {
        if (!m.kin()) return 0;
        Optional<TownSquad> in = squadOf(server, t.id(), m.id()).filter(s -> s.fit(m.id(), day(server, t.id())));
        Optional<Troop> troop = in.flatMap(s -> s.squad().troop());
        if (troop.isEmpty()) return own(tribe, c.genome().orElse(null)) ? 0 : dev.primordia.core.anim.SquadMarks.PLAIN;
        return dev.primordia.core.anim.SquadMarks.of(colour, in.get().fit(day(server, t.id())).stream().findFirst().filter(m.id()::equals).isPresent(), troop.get());
    }

    /** Whether a body is the player's own species. */
    private static boolean own(Tribe tribe, dev.primordia.core.genome.Genome body) {
        return body == null || tribe.copy().body() != null && tribe.copy().body().id().equals(body.id());
    }

    // ---- whose body suits what --------------------------------------------------------------------------------------

    /** What each body is good for, by its design. */
    private static final ServerScoped<Map<dev.primordia.core.genome.Genome, Map<String, TroopTypes.Fit>>> FITS = ServerScoped.of(java.util.WeakHashMap::new); // memory-only: worked out from the design again

    /** @param land {@link #land} of the town it serves */
    static TroopTypes.Fit fit(dev.primordia.core.genome.Genome body, String land) {
        return FITS.get().computeIfAbsent(body, g -> new HashMap<>()).computeIfAbsent(land, l -> TroopTypes.of(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE, l));
    }

    /** The land each town stands in. */
    private static final ServerScoped<Map<UUID, String>> LANDS = ServerScoped.of(HashMap::new); // memory-only: read from the world again

    /** What a town's land is called in the list of troops, whose people grow that land's parts; "" where the list has none for it. */
    static String land(MinecraftServer server, Town t) {
        String known = LANDS.get().get(t.id());
        if (known != null) return known;
        ServerLevel level = Tribes.level(server, t.id()).orElse(null);
        if (level == null) return "";
        String land = land(level, t.hall().x(), t.hall().y(), t.hall().z());
        LANDS.get().put(t.id(), land);
        return land;
    }

    /** The same for any place in a world. */
    static String land(ServerLevel level, int x, int y, int z) {
        // As the world was made, so that no chunk has to be loaded for it.
        var biome = level.getUncachedNoiseBiome(x >> 2, y >> 2, z >> 2);
        return biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_DESERT) ? "desert" : biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_SWAMP) ? "swamp"
                : biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_SNOWY) ? "snow" : biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_PLAINS) ? "plains"
                : biome.is(net.minecraft.tags.BiomeTags.IS_FOREST) ? "forest" : biome.is(net.minecraft.tags.BiomeTags.IS_BADLANDS) ? "badlands"
                : biome.is(net.minecraft.tags.BiomeTags.IS_SAVANNA) ? "savanna" : biome.is(net.minecraft.tags.BiomeTags.IS_JUNGLE) ? "jungle" : biome.is(net.minecraft.tags.BiomeTags.IS_BEACH) ? "coast"
                : biome.is(net.minecraft.tags.BiomeTags.IS_HILL) || biome.is(net.minecraft.tags.BiomeTags.IS_MOUNTAIN) || biome.is(net.neoforged.neoforge.common.Tags.Biomes.IS_WINDSWEPT) ? "hills" : "";
    }

    private static String land(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).get(town).map(t -> land(server, t)).orElse("");
    }

    /** A citizen's body: as it stands, or its people's own when it isn't there to see. Empty for a family's member who is away. */
    static Optional<dev.primordia.core.genome.Genome> body(MinecraftServer server, Tribe tribe, TribeMember m) {
        Optional<dev.primordia.core.genome.Genome> here = Tribes.level(server, tribe.id()).map(l -> l.getEntity(m.id()))
                .flatMap(e -> e instanceof CreatureEntity c ? c.genome() : Optional.empty());
        if (here.isEmpty()) here = Armies.body(server, m.id());
        return here.isPresent() || m.family() ? here : Optional.ofNullable(tribe.copy().body());
    }

    /** One who could be called up: a citizen of a family that came of its own will or has settled, grown, in no squad and pinned to no job. */
    record Willing(TribeMember who, dev.primordia.core.genome.Genome body, TroopTypes.Fit fit) {}

    /** Everyone who could be called up: guards first, then whoever has nothing to do. */
    static List<Willing> willing(MinecraftServer server, Tribe tribe) {
        Set<UUID> pinned = TribeWorkData.get(server).of(tribe).pins().keySet();
        Optional<ServerLevel> level = Tribes.level(server, tribe.id());
        List<Willing> out = new ArrayList<>();
        String land = land(server, tribe.id());
        for (TribeMember m : tribe.members()) {
            if (!m.kin() || dev.primordia.neoforge.civ.Households.unwilling(server, tribe.id(), m) || pinned.contains(m.id()) || squadOf(server, tribe.id(), m.id()).isPresent()
                    || level.isPresent() && level.get().getEntity(m.id()) instanceof CreatureEntity c && c.isBaby()) continue;
            body(server, tribe, m).ifPresent(b -> out.add(new Willing(m, b, fit(b, land))));
        }
        out.sort(Comparator.comparingInt(w -> w.who().role().equals(Roles.GUARD) ? 0 : w.who().role().equals(Roles.IDLE) ? 1 : 2));
        return out;
    }

    /** Those who can serve as a troop, the best bodies first. */
    private static List<Willing> best(List<Willing> all, Troop troop) {
        return all.stream().filter(w -> w.fit().serves(troop)).sorted(Comparator.comparingInt(w -> -w.fit().quality(troop))).toList();
    }

    /** The troop most of these start as, or nothing if there is nobody. */
    private static Optional<Troop> commonest(List<Willing> all) {
        return TroopTypes.commonest(all.stream().map(Willing::fit).toList());
    }

    /** The colour a town flies. */
    public static int colour(MinecraftServer server, Town t) {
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
        List<Squad> squads = Armies.atHome(server, t.id()).stream().map(TownSquad::squad).toList(); // whoever marches defends nothing here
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
        boolean seen = seen(server, t);
        // Old guards become squads by their bodies, so not before their town is loaded.
        if (first && !seen && tribe.members().stream().anyMatch(m -> m.role().equals(Roles.GUARD) && body(server, tribe, m).isEmpty())) return;
        Garrison g = of(server, t.id());
        Set<UUID> here = new LinkedHashSet<>();
        for (TribeMember m : tribe.members()) here.add(m.id());
        List<TownSquad> squads = new ArrayList<>();
        List<String> all = barracks(server, t.id(), false);
        Set<UUID> misfits = new HashSet<>();
        for (TownSquad s : g.squads()) {
            if (!all.contains(s.barracks()) && Armies.away(server, s.id()).isEmpty()) { // one that marches stands down when it is home
                release(server, t, s, "gone");
                continue;
            }
            List<UUID> left = s.members().keySet().stream().filter(id -> !here.contains(id)).toList();
            TownSquad was = left.isEmpty() ? s : s.without(left), now = seen ? worked(server, t, tribe, was) : was;
            was.members().keySet().stream().filter(id -> !now.members().containsKey(id)).forEach(misfits::add);
            squads.add(now);
        }
        Set<UUID> serving = new HashSet<>();
        for (TownSquad s : squads) serving.addAll(s.members().keySet());
        List<UUID> guards = new ArrayList<>();
        for (TribeMember m : tribe.members()) if (m.kin() && m.role().equals(Roles.GUARD) && !serving.contains(m.id()) && !dev.primordia.neoforge.civ.Households.unwilling(server, t.id(), m)) guards.add(m.id());
        Set<UUID> veteran = new HashSet<>(first ? guards : g.veteran());
        veteran.addAll(misfits);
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

    /** Whether the creatures round a town's Hall are loaded. */
    private static boolean seen(MinecraftServer server, Town t) {
        return Tribes.level(server, t.id()).filter(l -> l.areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(new BlockPos(t.hall().x(), t.hall().y(), t.hall().z())))).isPresent();
    }

    /** A squad with members whose troop nobody knows, as when the list of troops no longer has it: what their bodies make them, at the rank they have. Those who don't suit that leave it. */
    private static TownSquad worked(MinecraftServer server, Town t, Tribe tribe, TownSquad s) {
        if (s.squad().troop().isPresent() || s.members().isEmpty()) return s;
        String land = land(server, t);
        List<Willing> bodies = new ArrayList<>();
        for (UUID id : s.members().keySet()) tribe.find(id).ifPresent(m -> body(server, tribe, m).ifPresent(b -> bodies.add(new Willing(m, b, fit(b, land)))));
        Troop troop = commonest(bodies).orElse(null);
        if (troop == null) return s;
        List<TroopTypes.Fit> fits = bodies.stream().map(Willing::fit).toList();
        while (troop.tier() < s.squad().rank().tier() && !troop.next().isEmpty()) troop = suits(troop, fits);
        Troop as = troop;
        return s.with(s.squad().withTroop(as)).without(bodies.stream().filter(w -> !w.fit().serves(as)).map(w -> w.who().id()).toList());
    }

    /** A Barracks' new squad, of the troops most of them start as: the town's guards who serve in none, those from before there were squads first and as Guards. */
    private static TownSquad raise(MinecraftServer server, Town t, Tribe tribe, String plot, List<UUID> guards, Set<UUID> veteran, int most) {
        List<UUID> old = guards.stream().filter(veteran::contains).toList();
        List<UUID> who = old.isEmpty() ? guards : old;
        List<Willing> bodies = new ArrayList<>();
        String land = land(server, t);
        for (TribeMember m : tribe.members()) if (who.contains(m.id())) body(server, tribe, m).ifPresent(b -> bodies.add(new Willing(m, b, fit(b, land))));
        Optional<Troop> first = commonest(bodies);
        if (first.isPresent()) who = best(bodies, first.get()).stream().map(w -> w.who().id()).toList();
        UUID id = UUID.randomUUID(), species = OwnershipData.get(server).settlement(t.id()).map(s -> s.species()).orElse(t.id());
        Squad levies = Squad.levies(id, 0, species, new Claimant(Claimant.SETTLEMENT, t.id()));
        Squad s = old.isEmpty() ? levies : new Squad(id, Squad.Rank.GUARD, Optional.empty(), 0, List.of(), species, levies.home(), 0, 0);
        if (first.isPresent()) s = s.withTroop(old.isEmpty() ? first.get() : trained(first.get(), bodies.stream().map(Willing::fit).toList()));
        return TownSquad.of(s, plot, who.subList(0, Math.max(0, Math.min(who.size(), most))));
    }

    /** What those who already serve as Guards are, of a line that begins so: its next troop that suits the most of them. */
    private static Troop trained(Troop first, List<TroopTypes.Fit> bodies) {
        if (first.tier() > 1) return first; // born to it
        return suits(first, bodies);
    }

    /** The next troop of a line that suits the most of them; the last is its own. */
    private static Troop suits(Troop of, List<TroopTypes.Fit> bodies) {
        return of.next().stream().max(Comparator.comparingLong(t -> bodies.stream().filter(f -> f.serves(t)).count())).orElse(of);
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
            Squad drilled = Armies.away(server, s.id()).isPresent() ? now : SquadRules.drilled(now, s.healed(day).squad().fit(day), drillADay(server, t, tribe.get(), s));
            tellReady(server, t, s.squad(), drilled);
            squads.add(s.with(drilled).healed(day));
        }
        Data.get(server).put(t.id(), new Garrison(squads, empty, g.veteran(), g.gone()));
        refill(server, t, tribe.get());
        if (unpaid > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.unpaid", t.name(), unpaid);
        TribeSavedData.get(server).get(t.id()).ifPresent(tr -> TribeRoles.recheck(server, tr));
    }

    static int drillADay(MinecraftServer server, Town t, Tribe tribe, TownSquad s) {
        int level = level(server, t.id(), s.barracks());
        UUID leader = Crews.leaders(server, tribe).get(CrewShares.squad(s.id()));
        boolean good = leader != null && Tribes.level(server, t.id()).map(l -> l.getEntity(leader) instanceof CreatureEntity c && !c.isDowned()
                && NestRoles.pips(Roles.GUARD, TribeRoles.skills(c).getOrDefault(Roles.GUARD, 0.0)) >= NestRoles.MAX_PIPS).orElse(false);
        return SquadRules.drillADay(level, good);
    }

    /** Citizens fill the empty places of every squad that is left to itself: those whose body suits it, and at a price once it wears better parts. */
    private static void refill(MinecraftServer server, Town t, Tribe tribe) {
        Garrison g = of(server, t.id());
        int room = SquadRules.most(tribe.population()) - g.size();
        if (room <= 0) return;
        List<Willing> willing = willing(server, tribe);
        List<TownSquad> squads = new ArrayList<>();
        for (TownSquad s : g.squads()) {
            if (s.auto() && Armies.away(server, s.id()).isEmpty()) {
                int before = s.members().size();
                s = join(server, t, tribe, s, willing, SquadRules.joins(s.squad(), room, 1), null);
                room -= s.members().size() - before;
            }
            squads.add(s);
        }
        Data.get(server).put(t.id(), g.withSquads(squads));
    }

    /**
     * Up to {@code n} of these join a squad, and are taken off the list. A squad that is nothing yet becomes what most of them start as. Stops when the
     * town can't pay for the next one's parts.
     *
     * @param species only those of this one, or null for anybody
     */
    private static TownSquad join(MinecraftServer server, Town t, Tribe tribe, TownSquad s, List<Willing> willing, int n, UUID species) {
        List<Willing> from = species == null ? willing : willing.stream().filter(w -> w.body().id().equals(species)).toList();
        if (n <= 0 || from.isEmpty() || s.squad().troop().isEmpty() && !s.members().isEmpty()) return s;
        Troop troop = s.squad().troop().or(() -> commonest(from)).orElse(null);
        if (troop == null) return s;
        if (s.squad().troop().isEmpty()) s = s.with(s.squad().withTroop(troop));
        for (Willing w : best(from, troop)) {
            if (n-- <= 0) break;
            if (!pay(server, t, newcomer(tribe, troop, w.body()))) break;
            s = s.join(w.who().id());
            willing.remove(w);
        }
        return s;
    }

    /** What a newcomer's parts cost a town, on the money scale. */
    private static int newcomer(Tribe tribe, Troop as, dev.primordia.core.genome.Genome body) {
        return wears(tribe, as, body) ? 0 : CivTuning.money(SquadRules.newcomerCost(Squad.Rank.at(as.tier())));
    }

    /** Whether one of the player's own species was made with parts as good as a troop's already. */
    private static boolean wears(Tribe tribe, Troop as, dev.primordia.core.genome.Genome body) {
        return own(tribe, body) && body != null && TroopTypes.found(as, body.parts().stream().map(p -> p.partId()).toList(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
    }

    private static boolean pay(MinecraftServer server, Town t, int n) {
        return n <= 0 || Money.charge(server, t.id(), n, MoneyRules.WAGES);
    }

    /** A troop's name, by its id. */
    private static Component name(String troop) {
        return Component.translatable("primordia.ui.troop." + troop);
    }

    private static void tellReady(MinecraftServer server, Town t, Squad was, Squad now) {
        if (!SquadRules.ready(was) && SquadRules.ready(now))
            Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.ready", t.name(), name(now.troop().orElseThrow().id()));
    }

    // ---- fights -----------------------------------------------------------------------------------------------------

    /** It has fallen for good this fight: it lies there until the fight is over. */
    static void fell(UUID town, UUID who) {
        FALLEN.get().computeIfAbsent(town, k -> new LinkedHashSet<>()).add(who);
    }

    /** One of a town's squads struck a foe of this tier in its fight, for this share of its whole health. */
    static void struck(MinecraftServer server, UUID town, UUID who, int tier, double share, boolean felled) {
        squadOf(server, town, who).ifPresent(s -> learnt(town, s.id(), SquadRules.lesson(s.squad().rank().tier(), tier, share, felled)));
    }

    private static void learnt(UUID town, UUID squad, double xp) {
        LEARNT.get().computeIfAbsent(town, k -> new HashMap<>()).merge(squad, xp, Double::sum);
    }

    /** A town's fight is over, won or lost: the squads have learnt from every blow they struck, and the fallen are hurt or, if it was lost, some are gone. */
    static void fought(MinecraftServer server, Town t, boolean won, int raiders) {
        Set<UUID> fell = FALLEN.get().remove(t.id());
        // Raiders are worth half a Guard each, as in a raid nobody sees.
        settle(server, t, fell == null ? Set.of() : fell, won, SquadRules.worth(defence(server, t).strength(), raiders / 2.0));
    }

    /** The same for a raid nobody was home to see: who fell comes from how strong the town is. Returns whether it held. */
    static boolean unseen(MinecraftServer server, Town t, int raiders) {
        Defence d = defence(server, t);
        boolean won = SquadRules.holdsUnseen(d.strength(), raiders);
        fallen(server, t, d.strength(), raiders).forEach(id -> fell(t.id(), id));
        return won;
    }

    /** What the town could send out: the members of its squads at home who are fit, and what they are worth in Guards. */
    public record Party(int fit, double strength) {}

    public static Party party(MinecraftServer server, Town t) {
        List<Squad> squads = Armies.atHome(server, t.id()).stream().map(TownSquad::squad).toList(); // whoever marches with a player isn't here to be sent
        long day = day(server, t.id());
        return new Party(SquadRules.fit(squads, day), SquadRules.strength(squads, day));
    }

    /** Its squads go out against foes of this strength, in Guards, where nobody sees them: they learn, and some are hurt or, if they are beaten, lost. */
    public static void raid(MinecraftServer server, Town t, double foes) {
        Party p = party(server, t);
        List<UUID> fell = fallen(server, t, p.strength(), (int) Math.round(foes * 2)); // two raiders to a Guard, as in a raid on the town
        settle(server, t, fell, p.strength() >= foes, SquadRules.worth(p.strength(), foes));
    }

    /** What the grown ones of a people start as in this town's squads. */
    public static Optional<Component> startsAs(MinecraftServer server, Town t, dev.primordia.core.genome.Genome body) {
        return fit(body, land(server, t)).first().map(x -> name(x.id()));
    }

    /** Has the squads learn from a fight nobody sees, by their share of {@code strength}, and picks who falls in it. */
    private static List<UUID> fallen(MinecraftServer server, Town t, double strength, int raiders) {
        List<UUID> fit = new ArrayList<>();
        long day = day(server, t.id());
        for (TownSquad s : Armies.atHome(server, t.id())) {
            fit.addAll(s.fit(day));
            if (strength > 0) learnt(t.id(), s.id(), SquadRules.lessonUnseen(s.squad().rank().tier(), strength, raiders) * SquadRules.strength(s.squad(), day) / strength);
        }
        int n = SquadRules.fallenUnseen(strength, raiders, fit.size());
        Collections.shuffle(fit, new Random(server.overworld().getRandom().nextLong()));
        return List.copyOf(fit.subList(0, n));
    }

    private static void settle(MinecraftServer server, Town t, Collection<UUID> fell, boolean won, double worth) {
        Map<UUID, Double> learnt = LEARNT.get().getOrDefault(t.id(), Map.of());
        LEARNT.get().remove(t.id());
        Garrison g = of(server, t.id());
        long day = day(server, t.id());
        boolean healer = TribeSavedData.get(server).get(t.id()).map(tr -> !TribeCombatRules.healers(tr).isEmpty()).orElse(false);
        List<UUID> members = new ArrayList<>(fell.stream().filter(id -> squadOf(server, t.id(), id).isPresent()).toList());
        Collections.shuffle(members, new Random(server.overworld().getRandom().nextLong()));
        List<UUID> gone = members.subList(0, SquadRules.lost(members.size(), won));
        List<TownSquad> squads = new ArrayList<>();
        for (TownSquad s : g.squads()) {
            Squad after = SquadRules.learnt(s.squad(), learnt.getOrDefault(s.id(), 0.0) * worth);
            tellReady(server, t, s.squad(), after);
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

    /** One who marched fell: gone, or hurt until its wound is healed. */
    static void fellAway(MinecraftServer server, UUID town, UUID who, boolean killed, boolean healer) {
        long back = SquadRules.back(day(server, town), healer);
        swap(server, town, s -> killed ? s.without(List.of(who)) : s.hurt(List.of(who), back));
    }

    /** What a squad that marches has learnt. */
    static void learntAway(MinecraftServer server, UUID town, UUID squad, double xp) {
        TownSavedData.get(server).get(town).ifPresent(t -> swap(server, town, s -> {
            if (!s.id().equals(squad)) return s;
            Squad after = SquadRules.learnt(s.squad(), xp);
            tellReady(server, t, s.squad(), after);
            return s.with(after);
        }));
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
        int colour = colour(server, t);
        for (TribeMember m : tribe.members()) if (level.getEntity(m.id()) instanceof CreatureEntity c) c.setSquadMarks(marks(server, t, tribe, m, c, colour));
        boolean alarm = GuardPosts.alarmed(server, t.id());
        if (!alarm && (FALLEN.get().containsKey(t.id()) || LEARNT.get().containsKey(t.id()))) { // a skirmish or a rival tribe's raid: nobody is lost, and they learn a little
            Set<UUID> fell = FALLEN.get().remove(t.id());
            settle(server, t, fell == null ? Set.of() : fell, true, SquadTuning.now().weakFoe());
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

    /** What may be decided about a squad that is out. */
    private static final Set<String> AWAY = Set.of("auto", "home", "march");

    /**
     * What the Army pages ask for, as {@code what|squad|more}. The leader and stewards may.
     * <ul>
     *   <li>{@code raise|troop|plot}: a new squad in an empty Barracks, of whoever there is if it names no first troop
     *   <li>{@code line|squad|troop}: a squad with nobody in it takes another line
     *   <li>{@code add|squad|species}: calls up the best of a species; {@code remove|squad|}: one goes home
     *   <li>{@code fill|squad|}: calls up whoever suits it best until it is full; {@code fill|role|}: for every squad of a role
     *   <li>{@code auto|squad|1}: whether it fills by itself at dawn
     *   <li>{@code upgrade|squad|troop}: makes the whole squad one of the troops it can become
     *   <li>{@code stand_down|squad|}
     *   <li>{@code march|squad|}: it sets out with the player ({@link Armies}); {@code home|squad|}: it goes home
     * </ul>
     */
    public static boolean act(ServerPlayer p, UUID town, String text) {
        String[] a = text.split("\\|", -1);
        MinecraftServer server = p.server;
        Optional<Town> t = TownSavedData.get(server).get(town);
        Optional<Tribe> tribe = TribeSavedData.get(server).get(town);
        if (a.length != 3 || t.isEmpty() || tribe.isEmpty() || !dev.primordia.neoforge.civ.Roles.check(p, t.get(), TownRoles.Act.WAR_BANNER)) return false;
        Garrison g = of(server, town);
        Optional<TownSquad> s = g.squads().stream().filter(x -> x.id().toString().equals(a[1])).findFirst();
        Optional<Troop> to = Troop.byId(a[2]);
        if (s.isPresent() && !AWAY.contains(a[0]) && Armies.away(server, s.get().id()).isPresent()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.army.out");
            return false;
        }
        boolean done = switch (a[0]) {
            case "raise" -> {
                if (!g.empty().contains(a[2])) yield false;
                Data.get(server).put(town, g.withEmpty(a[2], false));
                keep(server, t.get(), tribe.get());
                Troop.byId(a[1]).filter(Troop::first).ifPresent(k -> swap(server, town, x -> x.barracks().equals(a[2]) && x.members().isEmpty() ? x.with(x.squad().withTroop(k)) : x));
                yield true;
            }
            case "line" -> {
                if (s.isEmpty() || to.filter(Troop::first).isEmpty() || !s.get().members().isEmpty()) yield false;
                swap(server, town, x -> x.id().equals(s.get().id()) ? x.with(x.squad().withTroop(to.get())) : x);
                yield true;
            }
            case "add" -> s.isPresent() && call(p, t.get(), tribe.get(), List.of(s.get()), 1, uuid(a[2]));
            case "fill" -> call(p, t.get(), tribe.get(), s.map(List::of).orElseGet(() -> g.squads().stream().filter(x -> a[1].isEmpty() || x.squad().troop().filter(k -> k.role().id().equals(a[1])).isPresent()).toList()),
                    SquadTuning.now().size(), null);
            case "remove" -> {
                if (s.isEmpty() || s.get().members().isEmpty() || busy(p, town)) yield false;
                UUID who = List.copyOf(s.get().members().keySet()).get(s.get().members().size() - 1);
                Money.charge(server, town, CivTuning.money(SquadRules.wage(s.get().squad()) / s.get().members().size()), MoneyRules.WAGES); // paid for its last day
                // It would only be called up again at dawn, so a squad someone thins out is theirs to fill.
                swap(server, town, x -> x.id().equals(s.get().id()) ? x.without(List.of(who)).withAuto(false) : x);
                Tribes.level(server, town).map(l -> l.getEntity(who)).ifPresent(e -> { if (e instanceof CreatureEntity c) GuardPosts.disarm(c); });
                yield true;
            }
            case "auto" -> {
                if (s.isEmpty() && !a[1].isEmpty()) yield false;
                swap(server, town, x -> s.isEmpty() || x.id().equals(s.get().id()) ? x.withAuto(a[2].equals("1")) : x);
                yield true;
            }
            case "upgrade" -> s.isPresent() && to.isPresent() && !busy(p, town) && upgrade(p, t.get(), tribe.get(), s.get(), to.get());
            case "stand_down" -> {
                if (s.isEmpty() || busy(p, town)) yield false;
                release(server, t.get(), s.get(), "stood_down");
                Data.get(server).put(town, g.withSquads(g.squads().stream().filter(x -> !x.id().equals(s.get().id())).toList()).withEmpty(s.get().barracks(), true));
                yield true;
            }
            case "march" -> {
                if (s.isEmpty() || busy(p, town)) yield false;
                Optional<String> no = Armies.march(p, t.get(), s.get());
                no.ifPresent(why -> Notify.bar(p, Notify.Tone.NOTE, "civ.army." + why, dev.primordia.core.civ.war.PartyRules.MOST));
                yield no.isEmpty();
            }
            case "home" -> {
                Optional<dev.primordia.core.civ.war.Party> army = s.flatMap(x -> Armies.away(server, x.id()));
                army.ifPresent(x -> Armies.sendHome(server, x, List.of(s.get().id())));
                yield army.isPresent();
            }
            default -> false;
        };
        if (done) TribeRoles.recheck(server, tribe.get());
        return done;
    }

    private static void swap(MinecraftServer server, UUID town, UnaryOperator<TownSquad> f) {
        Data.get(server).put(town, of(server, town).each(f));
    }

    private static UUID uuid(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return new UUID(0, 0);
        }
    }

    /** Whether the town is fighting, when squads can't change. Says so. */
    private static boolean busy(ServerPlayer p, UUID town) {
        if (!GuardPosts.alarmed(p.server, town)) return false;
        Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.not_now");
        return true;
    }

    /** Calls up to {@code n} citizens into each of these squads. Says why when nobody came. */
    private static boolean call(ServerPlayer p, Town t, Tribe tribe, List<TownSquad> to, int n, UUID species) {
        if (busy(p, t.id())) return false;
        MinecraftServer server = p.server;
        // Newcomers' better parts are paid from the town's fund, which a Marshal has no say over.
        if (to.stream().anyMatch(s -> s.squad().rank() != Squad.Rank.LEVY) && !dev.primordia.neoforge.civ.Roles.check(p, t, TownRoles.Act.FUND)) return false;
        int room = SquadRules.most(tribe.population()) - of(server, t.id()).size();
        List<Willing> willing = willing(server, tribe);
        if (room <= 0) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.most", SquadRules.most(tribe.population()));
            return false;
        }
        int came = 0;
        boolean suits = false;
        for (TownSquad s : to) {
            if (Armies.away(server, s.id()).isPresent()) continue;
            int places = Math.min(Math.min(n, room - came), SquadTuning.now().size() - s.members().size());
            suits |= places > 0 && willing.stream().anyMatch(w -> (species == null || w.body().id().equals(species)) && s.squad().troop().map(w.fit()::serves).orElse(w.fit().first().isPresent()));
            TownSquad now = join(server, t, tribe, s, willing, places, species);
            came += now.members().size() - s.members().size();
            swap(server, t.id(), x -> x.id().equals(s.id()) ? now : x);
        }
        if (came == 0) Notify.bar(p, Notify.Tone.NOTE, suits ? "civ.garrison.poor" : "civ.garrison.nobody");
        return came > 0;
    }

    /**
     * What stops a squad from becoming {@code to}, the first to be told first: {@code learn}, {@code body} for a member whose body can't
     * be one or isn't there to see, {@code part} and {@code barracks}. Money is asked for last.
     */
    private static List<String> stops(ServerPlayer p, Tribe tribe, TownSquad s, Troop to) {
        List<String> out = new ArrayList<>();
        if (!SquadRules.ready(s.squad())) out.add("learn");
        String land = land(p.server, tribe.id());
        if (bodies(p.server, tribe, s).filter(b -> fit(b, land).serves(to)).count() < s.members().size()) out.add("body");
        if (!TroopTypes.found(to, dev.primordia.neoforge.data.Evolution.get(p).unlockedParts(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE)) out.add("part");
        if (level(p.server, tribe.id(), s.barracks()) < SquadRules.barracksFor(Squad.Rank.at(to.tier()))) out.add("barracks");
        return out;
    }

    /** The bodies of a squad's members, but for a family's who are away. */
    private static java.util.stream.Stream<dev.primordia.core.genome.Genome> bodies(MinecraftServer server, Tribe tribe, TownSquad s) {
        return s.members().keySet().stream().flatMap(id -> tribe.find(id).flatMap(m -> body(server, tribe, m)).stream());
    }

    private static int level(MinecraftServer server, UUID town, String barracks) {
        return TownSavedData.get(server).buildings(town).stream()
                .filter(b -> b.kind() == TownBuilding.BARRACKS && b.done() && b.plot().key().equals(barracks)).mapToInt(TownBuilding.Placed::level).max().orElse(1);
    }

    /** What becoming {@code to} costs a town, on the money scale: nothing for those who were made with parts that good. */
    private static int price(MinecraftServer server, Tribe tribe, TownSquad s, Troop to) {
        int have = (int) bodies(server, tribe, s).filter(b -> wears(tribe, to, b)).count();
        return CivTuning.money((s.members().size() - have) * SquadRules.cost(Squad.Rank.at(to.tier())));
    }

    private static boolean upgrade(ServerPlayer p, Town t, Tribe tribe, TownSquad s, Troop to) {
        Troop was = s.squad().troop().orElse(null);
        if (was == null || !was.next().contains(to)) return false;
        if (price(p.server, tribe, s, to) > 0 && !dev.primordia.neoforge.civ.Roles.check(p, t, TownRoles.Act.FUND)) return false;
        String stops = stops(p, tribe, s, to).stream().findFirst().orElse("");
        if (stops.isEmpty() && !pay(p.server, t, price(p.server, tribe, s, to))) stops = "poor";
        if (!stops.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.garrison." + (stops.equals("poor") ? stops : "needs_" + stops));
            return false;
        }
        swap(p.server, t.id(), x -> x.id().equals(s.id()) ? x.with(SquadRules.upgraded(x.squad(), to)) : x);
        Notify.eventAll(p.server, RivalCities.members(p.server, t), "town", "civ.garrison.upgraded", t.name(), name(was.id()), name(to.id()));
        return true;
    }

    /** What the Army pages show {@code p}. */
    public static TownArmyPayload view(ServerPlayer p, Tribe tribe) {
        MinecraftServer server = p.server;
        Optional<Town> t = TownSavedData.get(server).get(tribe.id());
        if (t.isEmpty()) return TownArmyPayload.NONE;
        Garrison g = of(server, tribe.id());
        long day = day(server, tribe.id());
        SquadTuning n = SquadTuning.now();
        Map<String, UUID> leaders = Crews.leaders(server, tribe);
        List<TownArmyPayload.Squad> squads = new ArrayList<>();
        Map<UUID, dev.primordia.core.genome.Genome> bodies = new LinkedHashMap<>();
        int wages = 0;
        for (TownSquad ts : g.squads()) {
            Squad s = ts.squad();
            int wage = CivTuning.money(SquadRules.wage(s)), hurt = s.size() - s.fit(day);
            wages += wage;
            long back = s.hurt().stream().filter(b -> b > day).min(Long::compare).orElse(day) - day;
            List<TownArmyPayload.Next> next = s.troop().map(Troop::next).orElse(List.of()).stream().map(to -> new TownArmyPayload.Next(to.id(), price(server, tribe, ts, to), stops(p, tribe, ts, to))).toList();
            UUID body = bodies(server, tribe, ts).findFirst().map(b -> {
                bodies.putIfAbsent(b.id(), b);
                return b.id();
            }).orElse(s.id());
            squads.add(new TownArmyPayload.Squad(s.id(), body, s.rank().ordinal(), s.troop().map(Troop::id).orElse(""), s.size(), hurt, (int) back, s.xp(),
                    SquadRules.needs(s.rank()), s.unpaid(), wage, ts.auto(), next, Optional.ofNullable(leaders.get(CrewShares.squad(s.id()))), Armies.away(server, s.id()).map(x -> x.state().ordinal() + 1).orElse(0)));
        }
        Map<UUID, TownArmyPayload.Species> species = new LinkedHashMap<>();
        List<Willing> willing = willing(server, tribe);
        for (Willing w : willing) species.merge(w.body().id(), new TownArmyPayload.Species(w.body().id(), w.who().id(), w.body().name(), w.fit().lines().stream().map(Troop::id).toList(), w.fit().quality(), 1), (x, y) -> x.more());
        List<TownArmyPayload.Species> able = new ArrayList<>(species.values());
        able.sort(Comparator.comparingInt((TownArmyPayload.Species x) -> -x.count()).thenComparing(TownArmyPayload.Species::name));
        List<TownArmyPayload.Species> shown = able.size() > TownArmyPayload.MOST_SPECIES ? able.subList(0, TownArmyPayload.MOST_SPECIES) : able;
        for (Willing w : willing) if (shown.stream().anyMatch(x -> x.id().equals(w.body().id()))) bodies.putIfAbsent(w.body().id(), w.body());
        Defence d = defence(server, t.get());
        int food = (int) Math.round((double) dev.primordia.core.tribe.TribeRules.upkeep(tribe.population()) * g.size() / Math.max(1, tribe.population()));
        return new TownArmyPayload(squads, shown, g.empty().stream().sorted().toList(),
                barracks(server, tribe.id(), true).size(), g.size(), tribe.population(), SquadRules.most(tribe.population()), wages, food, d.guards(), d.militia(), colour(server, t.get()), List.copyOf(bodies.values()));
    }

    /** What the Hall's "Needs you" list says of the garrison: squads without pay, and squads that are ready to be upgraded. */
    public static int unpaid(MinecraftServer server, UUID town) {
        return (int) of(server, town).squads().stream().filter(s -> s.squad().unpaid() > 0).count();
    }

    public static int ready(MinecraftServer server, UUID town) {
        return (int) of(server, town).squads().stream().filter(s -> SquadRules.ready(s.squad())).count();
    }

    public static void forget(MinecraftServer server, UUID town) {
        Armies.forgetTown(server, town);
        Data d = Data.get(server);
        if (d.towns.remove(town) != null) d.setDirty();
        INDEX.get().remove(town);
        FALLEN.get().remove(town);
        LEARNT.get().remove(town);
        MILITIA.get().remove(town);
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** Tests: says which land a town is in, whatever biome the test's floor was built in ("" for the common troops). */
    public static void forTestsLand(UUID town, String land) {
        LANDS.get().put(town, land);
    }

    public static void forTestsPut(MinecraftServer server, UUID town, Garrison g) {
        Data.get(server).put(town, g);
    }

    public static void forTestsFell(UUID town, UUID who) {
        fell(town, who);
    }

    public static void forTestsStruck(MinecraftServer server, UUID town, UUID who, int tier) {
        struck(server, town, who, tier, 1, true);
    }

    public static void forTestsFought(MinecraftServer server, Town t, boolean won) {
        fought(server, t, won, 100);
    }
}
