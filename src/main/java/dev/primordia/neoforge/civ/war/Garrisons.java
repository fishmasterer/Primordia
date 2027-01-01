package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.folk.FirstSoldiers;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.sheet.SheetRules;
import dev.primordia.core.civ.sheet.StandingWork;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.civ.war.TroopTypes;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.nest.NestRoles;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownSheets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.tribe.JobBodyData;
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

import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.data.GenomeCodecs;
import java.util.Objects;
import net.minecraft.nbt.NbtOps;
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
 * The troops who guard a player's town (docs/squads.md): a {@link Roster} of stacks who live in its Barracks, paid at dawn and
 * hurt in fights. The rules are {@link SquadRules} and {@link RosterRules}. None of them is a citizen. Those who stand in the town
 * are creatures made for it by {@link Muster}, which are never saved. Here too is the militia, citizens who take up arms while
 * the alarm lasts.
 */
public final class Garrisons {
    private Garrisons() {}

    // ---- what is saved ----------------------------------------------------------------------------------------------

    /**
     * One town's garrison.
     *
     * @param gone   citizens who became troops, whose creature wasn't there to see; it goes when it is next loaded
     * @param hungry dawns in a row the town's store had too little for them
     * @param jail   the captives in its Barracks, who are none of its troops
     */
    public record Garrison(Roster roster, Set<UUID> gone, int hungry, double spirit, Captives jail) {
        static final Garrison NONE = new Garrison(Roster.NONE, Set.of(), 0, 0, Captives.NONE);

        public Garrison {
            gone = Set.copyOf(gone);
        }

        public Garrison with(Roster r) {
            return new Garrison(r, gone, hungry, spirit, jail);
        }

        Garrison withGone(Set<UUID> g) {
            return new Garrison(roster, g, hungry, spirit, jail);
        }

        Garrison with(Captives c) {
            return new Garrison(roster, gone, hungry, spirit, c);
        }

        Garrison withSpirit(double n) {
            return new Garrison(roster, gone, hungry, n, jail);
        }
    }

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_garrisons";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        private final Map<UUID, Garrison> towns = new LinkedHashMap<>();
        /** The body of each species some troops are of, in a garrison or on the march. */
        private final Map<UUID, Genome> looks = new LinkedHashMap<>();
        /** The towns as a world from before 0.41 kept them, until {@link OldSquads} has read them. */
        ListTag old = new ListTag();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        void put(UUID town, Garrison g) {
            if (!g.equals(towns.put(town, g))) setDirty();
        }

        void look(Genome body) {
            if (!body.equals(looks.put(body.id(), body))) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag l = new ListTag();
            towns.forEach((town, g) -> l.add(write(town, g)));
            tag.put("Towns", l);
            ListTag b = new ListTag();
            looks.values().forEach(g -> GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, g).result().ifPresent(b::add));
            tag.put("Looks", b);
            if (!old.isEmpty()) tag.put("OldTowns", old);
            return Versioned.stamp(tag, SaveFormats.GARRISONS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider registries) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.GARRISONS);
            Data d = new Data();
            for (Tag x : tag.getList("Towns", Tag.TAG_COMPOUND)) {
                CompoundTag t = (CompoundTag) x;
                if (t.hasUUID("Town")) d.towns.put(t.getUUID("Town"), read(t));
            }
            for (Tag x : tag.getList("Looks", Tag.TAG_COMPOUND)) GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, x).result().ifPresent(g -> d.looks.put(g.id(), g));
            d.old = tag.getList("OldTowns", Tag.TAG_COMPOUND);
            return d;
        }
    }

    public static CompoundTag write(UUID town, Garrison g) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Town", town);
        t.put("Stacks", SquadNbt.writeAll(g.roster().stacks()));
        t.put("Gone", ids(g.gone()));
        t.putInt("Hungry", g.hungry());
        SquadNbt.writeSpirit(t, g.spirit());
        SquadNbt.writeCaptives(t, g.jail());
        return t;
    }

    public static Garrison read(CompoundTag t) {
        return new Garrison(roster(t, "Stacks", t.hasUUID("Town") ? t.getUUID("Town") : new UUID(0, 0)), ids(t, "Gone"), Math.max(0, t.getInt("Hungry")), t.getDouble("Spirit"), SquadNbt.readCaptives(t));
    }

    /** The stacks in a tag. One that has lost who it is or where from is of this town, and keeps its rank, its size and all it has learnt. */
    static Roster roster(CompoundTag t, String key, UUID town) {
        List<Squad> stacks = new ArrayList<>();
        ListTag l = t.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) SquadNbt.read(mended(town, i, l.getCompound(i))).ifPresent(stacks::add);
        return new Roster(stacks);
    }

    static CompoundTag mended(UUID town, int nth, CompoundTag stack) {
        CompoundTag c = stack.copy();
        if (!c.hasUUID("Id")) c.putUUID("Id", UUID.nameUUIDFromBytes((town + "#" + nth).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        if (!c.hasUUID("Species")) c.putUUID("Species", town);
        if (Claimant.parse(c.getString("Home")).isEmpty()) c.putString("Home", new Claimant(Claimant.SETTLEMENT, town).key());
        return c;
    }

    private static ListTag ids(Set<UUID> ids) {
        ListTag l = new ListTag();
        ids.stream().sorted().forEach(id -> l.add(NbtUtils.createUUID(id)));
        return l;
    }

    static Set<UUID> ids(CompoundTag t, String key) {
        Set<UUID> out = new HashSet<>();
        for (Tag x : t.getList(key, Tag.TAG_INT_ARRAY)) if (((net.minecraft.nbt.IntArrayTag) x).size() == 4) out.add(UUIDUtil.uuidFromIntArray(((net.minecraft.nbt.IntArrayTag) x).getAsIntArray()));
        return out;
    }

    // ---- looking it up ----------------------------------------------------------------------------------------------

    /** What each stack has learnt in the fight its town is in, by town. */
    private static final ServerScoped<Map<UUID, Map<UUID, Double>>> LEARNT = ServerScoped.of(HashMap::new); // memory-only: a town's raid is settled before the world closes
    /** Each town's citizens under arms while its alarm lasts. */
    private static final ServerScoped<Map<UUID, Set<UUID>>> MILITIA = ServerScoped.of(HashMap::new); // memory-only: they lay down their arms at a restart

    public static Garrison of(MinecraftServer server, UUID town) {
        return Data.get(server).towns.getOrDefault(town, Garrison.NONE);
    }

    /** The stack this creature stands in the town for. Empty for any citizen. */
    public static Optional<Squad> stackOf(MinecraftServer server, UUID town, UUID who) {
        return Muster.stack(town, who).flatMap(s -> of(server, town).roster().stack(s));
    }

    /** The body troops of a species have, under the species' id. A city's own troops never joined anybody's roster, so only the world's species know theirs. A town's own people wear the body its leader shaped for fighters. */
    public static Optional<Genome> look(MinecraftServer server, Squad s) {
        return shaped(server, s).or(() -> Optional.ofNullable(Data.get(server).looks.get(s.species())))
                .or(() -> s.home().kind().equals(Claimant.SETTLEMENT) ? TribeSavedData.get(server).get(s.home().id()).map(t -> t.copy().body()) : Optional.empty())
                .or(() -> dev.primordia.neoforge.species.SpeciesRegistry.get(server).find(s.species()).map(x -> x.body()))
                .map(b -> b.withId(s.species()));
    }

    /** The fighter body of the town a stack is from, if it is of that town's own line. */
    private static Optional<Genome> shaped(MinecraftServer server, Squad s) {
        if (!s.home().kind().equals(Claimant.SETTLEMENT)) return Optional.empty();
        return TribeSavedData.get(server).get(s.home().id()).map(t -> t.copy().body()).filter(b -> b.id().equals(s.species()))
                .flatMap(chief -> JobBodyData.of(server, s.home().id()).design(JobBodies.Plan.FIGHTER).map(d -> JobBodyData.of(server, s.home().id()).body(Optional.of(JobBodies.Plan.FIGHTER), chief)));
    }

    /** Troops of this body are about to join somebody's roster. */
    public static void look(MinecraftServer server, Genome body) {
        Data.get(server).look(body);
    }

    public static long day(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    /** Everyone who would stand guard in a town: its garrison's troops who can fight, and the citizens who guard. */
    public static int guards(MinecraftServer server, UUID town) {
        return of(server, town).roster().fit(day(server, town)) + (int) TribeSavedData.get(server).get(town).stream().flatMap(t -> t.members().stream()).filter(m -> m.role().equals(Roles.GUARD)).count();
    }

    /** The troops who were citizens of this town once, at home, on the march and at its colonies. They still count for how big it is. */
    public static int ownTroops(MinecraftServer server, UUID town) {
        Claimant home = new Claimant(Claimant.SETTLEMENT, town);
        return java.util.stream.Stream.concat(of(server, town).roster().stacks().stream(), java.util.stream.Stream.concat(Armies.all(server).stream().filter(p -> p.town().equals(town)).flatMap(p -> p.roster().stacks().stream()), ColonyPosts.stacks(server, town)))
                .filter(s -> s.home().equals(home)).mapToInt(Squad::size).sum();
    }

    /** The most troops a town's garrison may have: the free guard stands at the Hall, all others need a Barracks. */
    public static int most(MinecraftServer server, UUID town) {
        return SquadTuning.now().freeGuard() + RosterRules.garrison(barracks(server, town));
    }

    /** How many more of its own citizens a town's Houses can send to its garrison. Those who came from elsewhere don't count. */
    public static int raises(MinecraftServer server, UUID town) {
        return Math.max(0, RosterRules.raises(TownSavedData.get(server).buildings(town).stream().filter(b -> b.kind() == TownBuilding.HOUSE && b.done()).map(TownBuilding.Placed::level).toList()) - ownTroops(server, town));
    }

    /** The most captives its Jails hold, none before one of its Barracks is raised. */
    public static int jail(MinecraftServer server, UUID town) {
        return CaptiveRules.jail(barracks(server, town));
    }

    /** How many more captives the town can hold. */
    public static int jailRoom(MinecraftServer server, UUID town) {
        return Math.max(0, jail(server, town) - of(server, town).jail().size());
    }

    private static List<Integer> barracks(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).buildings(town).stream().filter(b -> b.kind() == TownBuilding.BARRACKS && b.done()).map(TownBuilding.Placed::level).toList();
    }

    public static int room(MinecraftServer server, UUID town) {
        return RosterRules.room(of(server, town).roster(), most(server, town));
    }

    /** The level of a town's best Barracks, 0 without one. */
    static int level(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).buildings(town).stream().filter(b -> b.kind() == TownBuilding.BARRACKS && b.done()).mapToInt(TownBuilding.Placed::level).max().orElse(0);
    }

    public static boolean militia(UUID town, UUID who) {
        return MILITIA.get().getOrDefault(town, Set.of()).contains(who);
    }

    /** What the leader of a town's garrison is kept under among the leaders of its crews. */
    public static String group(UUID town) {
        return CrewShares.squad(town);
    }

    /** The companion who drills a town's garrison. */
    public static Optional<UUID> leader(MinecraftServer server, UUID town) {
        return Optional.ofNullable(Crews.of(server, town).leaders().get(group(town)));
    }

    static boolean leads(MinecraftServer server, UUID town, UUID who) {
        return leader(server, town).filter(who::equals).isPresent();
    }

    /** Whether it goes down and never dies in a fight for its town: the garrison's troops, their leader and the militia. */
    static boolean spared(MinecraftServer server, UUID town, UUID who) {
        return Muster.stack(town, who).isPresent() || militia(town, who) || leads(server, town, who);
    }

    /** The marks a citizen wears ({@link dev.primordia.core.anim.SquadMarks}): none of a troop's. The player's own species keeps its design, and so does a companion. */
    static int marks(Tribe tribe, TribeMember m, CreatureEntity c) {
        return !m.kin() || own(tribe, c.genome().orElse(null)) ? 0 : dev.primordia.core.anim.SquadMarks.PLAIN;
    }

    /** Whether a body is the player's own species. */
    private static boolean own(Tribe tribe, Genome body) {
        return body == null || tribe.copy().body() != null && tribe.copy().body().id().equals(body.id());
    }

    // ---- whose body suits what --------------------------------------------------------------------------------------

    /** What each body is good for, by its design. */
    private static final ServerScoped<Map<Genome, Map<String, TroopTypes.Fit>>> FITS = ServerScoped.of(java.util.WeakHashMap::new); // memory-only: worked out from the design again

    /** @param land {@link #land} of the town it serves */
    static TroopTypes.Fit fit(Genome body, String land) {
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

    /** What the bodies of a stack can be: as people of the land their troop is from. */
    static Optional<TroopTypes.Fit> fit(MinecraftServer server, UUID town, Squad s) {
        String land = s.troop().filter(t -> !t.lands().isEmpty()).map(t -> t.lands().contains(land(server, town)) ? land(server, town) : t.lands().iterator().next()).orElseGet(() -> land(server, town));
        return look(server, s).map(b -> fit(b, land));
    }

    /** A citizen's body: as it stands, or its people's own when it isn't there to see. */
    static Optional<Genome> body(MinecraftServer server, Tribe tribe, TribeMember m) {
        Optional<Genome> here = Tribes.level(server, tribe.id()).map(l -> l.getEntity(m.id())).flatMap(e -> e instanceof CreatureEntity c ? c.genome() : Optional.empty());
        return here.isPresent() ? here : dev.primordia.neoforge.civ.Townsfolk.body(server, tribe, m);
    }

    /** One who could be called up: a grown citizen, pinned to no job. */
    record Willing(TribeMember who, Genome body, TroopTypes.Fit fit) {}

    /** Everyone who could be called up: those who came by themselves before those hatched at the Totem, and whoever guards or has nothing to do first. */
    static List<Willing> willing(MinecraftServer server, Tribe tribe) {
        Set<UUID> pinned = TribeWorkData.get(server).of(tribe).pins().keySet();
        Optional<ServerLevel> level = Tribes.level(server, tribe.id());
        List<Willing> out = new ArrayList<>();
        String land = land(server, tribe.id());
        for (TribeMember m : tribe.members()) {
            if (!m.kin() || pinned.contains(m.id()) || level.isPresent() && level.get().getEntity(m.id()) instanceof CreatureEntity c && c.isBaby()) continue;
            body(server, tribe, m).map(b -> new Willing(m, b, fit(b, land))).filter(w -> w.fit().first().isPresent()).ifPresent(out::add);
        }
        out.sort(Comparator.comparing((Willing w) -> !w.who().newcomer()).thenComparingInt(w -> w.who().role().equals(Roles.GUARD) ? 0 : w.who().role().equals(Roles.IDLE) ? 1 : 2));
        return out;
    }

    /** The colour a town flies. */
    public static int colour(MinecraftServer server, Town t) {
        return net.minecraft.world.item.DyeColor.byName(dev.primordia.neoforge.civ.TownLooks.now(server, t).colour(), net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
    }

    // ---- strength ---------------------------------------------------------------------------------------------------

    /** What would meet a raid now: guards who can fight, militia, and what both are worth in Guards. */
    public record Defence(int guards, int militia, double strength) {}

    public static Defence defence(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        if (tribe == null) return new Defence(0, 0, 0);
        Roster r = of(server, t.id()).roster();
        long day = day(server, t.id());
        int alone = (int) tribe.members().stream().filter(m -> m.role().equals(Roles.GUARD)).count(), militia = militia(server, t, tribe);
        return new Defence(r.fit(day) + alone, militia, r.strength(day) + alone + SquadRules.militiaStrength(militia));
    }

    /** How many citizens would arm: never more than there are who don't guard already. A town's Order is its mood. */
    private static int militia(MinecraftServer server, Town t, Tribe tribe) {
        int free = (int) tribe.members().stream().filter(m -> m.kin() && !m.role().equals(Roles.GUARD)).count();
        return SheetRules.militia(tribe.population(), free, Moods.of(server, t.id()).mood(), TownSheets.gives(server, t, StandingWork.DRILL));
    }

    // ---- a new day --------------------------------------------------------------------------------------------------

    /** Dawn of a town's online day: food for the garrison and every party of the town, wages where a town pays any, wounds and drill. */
    public static void dawn(MinecraftServer server, Town t) {
        Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
        if (tribe.isEmpty()) return;
        long day = day(server, t.id());
        Garrison g = of(server, t.id());
        int drill = level(server, t.id()) == 0 ? 0 : SquadRules.drillADay(level(server, t.id()), goodLeader(server, t.id()));
        int[] unpaid = {0}, left = {0};
        int eats = RosterRules.eatsHome(g.roster().size(), g.jail().size(), Armies.out(server, t.id())), hungry = eats == 0 || Tribes.takeFood(server, t.id(), eats) == eats ? 0 : g.hungry() + 1;
        Random luck = new Random(server.overworld().getRandom().nextLong());
        Roster fed = hungry >= RosterRules.ILL_AFTER ? RosterRules.starved(g.roster(), RosterRules.STARVED_HOME, day + 1) : hungry > 0 ? g.roster() : g.roster().each(s -> SquadRules.healed(s, day));
        Roster paid = RosterRules.beds(fed, day, luck).each(was -> {
            Squad s = pay(server, t, was, 1, unpaid), drilled = SquadRules.drilled(s, s.fit(day), drill);
            tellReady(server, t, was, drilled);
            return drilled;
        });
        double spirit = RosterRules.dawn(g.spirit(), RosterRules.unpaid(g.roster()), RosterRules.unpaid(paid));
        Roster now = stays(paid, spirit, luck);
        left[0] += paid.size() - now.size();
        Captives jail = Captured.dawn(server, g.jail(), jail(server, t.id()), 0, RivalCities.members(server, t));
        Data.get(server).put(t.id(), new Garrison(now, g.gone(), hungry, spirit, jail));
        payHeld(server, t);
        dev.primordia.neoforge.civ.hero.Heroes.townDawn(server, t.id());
        dev.primordia.neoforge.civ.hero.Heroes.payDawn(server, t);
        Armies.dawn(server, t, (p, s) -> pay(server, t, s, 1 - PartySkills.gift(server, p, Boon.WAGES), unpaid));
        if (left[0] > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.left", t.name(), left[0]);
        else if (hungry > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", hungry >= RosterRules.ILL_AFTER ? "civ.garrison.hungry" : hungry >= RosterRules.STAYS_AFTER ? "civ.garrison.hungry_stay" : "civ.garrison.hungry_slow", t.name(), now.size());
        else if (unpaid[0] > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.unpaid", t.name(), unpaid[0]);
        if (unpaid[0] > 0) dev.primordia.neoforge.civ.rival.TownNames.did(server, t.id(), dev.primordia.core.civ.rival.TownName.Deed.UNPAID);
        if (hungry > 0) dev.primordia.neoforge.civ.rival.TownNames.did(server, t.id(), dev.primordia.core.civ.rival.TownName.Deed.HUNGRY);
        Payroll.dawn(server, t, unpaid[0] == 0);
        prune(server);
        DawnRaids.dawn(server, t);
    }

    /** Those of a garrison who are still there after a dawn: some leave when morale is very low, and more when any of them weren't paid. */
    static Roster stays(Roster r, double spirit, Random luck) {
        Roster stay = RosterRules.disheartened(r, RosterRules.sum(RosterRules.reasons(r, r.size(), 0, spirit)), luck);
        return RosterRules.unpaid(r) == 0 ? stay : RosterRules.gone(stay, RosterRules.UNPAID_GARRISON);
    }

    /** The town's fund pays the garrisons of the cities it holds too. */
    public static void payHeld(MinecraftServer server, Town t) {
        HeldCities.dawn(server, t, (s, went) -> pay(server, t, s, 1, went));
    }

    /** A stack after {@code share} of its wage was asked of the town's fund: paid, or a day longer without. */
    private static Squad pay(MinecraftServer server, Town t, Squad s, double share, int[] unpaid) {
        if (Money.charge(server, t.id(), CivTuning.money(share * SquadRules.due(s)), MoneyRules.WAGES)) return SquadRules.paid(s);
        unpaid[0] += s.size();
        return SquadRules.unpaid(s);
    }

    /** Forgets the bodies of species nobody has troops of any more. */
    private static void prune(MinecraftServer server) {
        Data d = Data.get(server);
        Set<UUID> used = new HashSet<>();
        d.towns.values().forEach(g -> java.util.stream.Stream.of(g.roster(), g.jail().all()).forEach(r -> r.stacks().forEach(s -> used.add(s.species()))));
        Armies.all(server).forEach(p -> java.util.stream.Stream.of(p.roster(), p.captives().all()).forEach(r -> r.stacks().forEach(s -> used.add(s.species()))));
        ColonyPosts.stacks(server).forEach(s -> used.add(s.species()));
        if (d.looks.keySet().retainAll(used)) d.setDirty();
    }

    private static boolean goodLeader(MinecraftServer server, UUID town) {
        return leader(server, town).flatMap(who -> Tribes.level(server, town).map(l -> l.getEntity(who) instanceof CreatureEntity c && !c.isDowned()
                && NestRoles.pips(Roles.GUARD, TribeRoles.skills(c).getOrDefault(Roles.GUARD, 0.0)) >= NestRoles.MAX_PIPS)).orElse(false);
    }

    /** A troop's name, by its id. */
    static Component name(String troop) {
        return Component.translatable("primordia.ui.troop." + troop);
    }

    static void tellReady(MinecraftServer server, Town t, Squad was, Squad now) {
        if (!SquadRules.ready(was) && SquadRules.ready(now))
            Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.ready", t.name(), name(now.troop().orElseThrow().id()));
    }

    // ---- fights -----------------------------------------------------------------------------------------------------

    /** One of a town's troops struck a foe of this tier in its fight, for this share of its whole health. */
    static void struck(MinecraftServer server, UUID town, UUID who, int tier, double share, boolean felled) {
        stackOf(server, town, who).ifPresent(s -> learnt(town, s.id(), SquadRules.lesson(s.rank().tier(), tier, share, felled)));
    }

    private static void learnt(UUID town, UUID stack, double xp) {
        LEARNT.get().computeIfAbsent(town, k -> new HashMap<>()).merge(stack, xp, Double::sum);
    }

    /** A town's fight is over, won or lost: its troops have learnt from every blow they struck, and the fallen are dead or hurt. */
    static void fought(MinecraftServer server, Town t, boolean won, int raiders, boolean seen) {
        // Raiders are worth half a Guard each, as in a raid nobody sees.
        double ours = defence(server, t).strength(), theirs = raiders / 2.0;
        settle(server, t, SquadRules.worth(ours, theirs), seen, won ? pride(server, t, ours, theirs) : RosterRules.LOST);
    }

    /** The same for a raid nobody was home to see: who fell comes from how strong the town is. Returns whether it held. */
    static boolean unseen(MinecraftServer server, Town t, int raiders) {
        Defence d = defence(server, t);
        boolean won = SquadRules.holdsUnseen(d.strength(), raiders);
        unseen(server, t, d.strength(), raiders);
        return won;
    }

    /** Has the garrison learn from a fight nobody sees, each stack by its share of {@code strength}, and picks who falls in it. */
    private static void unseen(MinecraftServer server, Town t, double strength, int raiders) {
        long day = day(server, t.id());
        List<UUID> fit = new ArrayList<>();
        for (Squad s : of(server, t.id()).roster().stacks()) {
            fit.addAll(Collections.nCopies(s.fit(day), s.id()));
            if (strength > 0) learnt(t.id(), s.id(), SquadRules.lessonUnseen(s.rank().tier(), strength, raiders) * SquadRules.strength(s, day) / strength);
        }
        Collections.shuffle(fit, new Random(server.overworld().getRandom().nextLong()));
        for (UUID stack : fit.subList(0, SquadRules.fallenUnseen(strength, raiders, fit.size()))) Muster.fell(t.id(), UUID.randomUUID(), stack);
    }

    /** What a town's garrison could go out with: the strength of those at home who can fight, in Guards. */
    public static double strength(MinecraftServer server, UUID town) {
        return SquadRules.strength(of(server, town).roster().stacks(), day(server, town));
    }

    /** The garrison goes out against foes of this strength, in Guards, where nobody sees it: it learns, and some are hurt or lost. */
    static void raid(MinecraftServer server, Town t, double foes) {
        double ours = strength(server, t.id());
        unseen(server, t, ours, (int) Math.round(foes * 2)); // two raiders to a Guard, as in a raid on the town
        settle(server, t, SquadRules.worth(ours, foes), false, ours >= foes ? pride(server, t, ours, foes) : RosterRules.LOST);
    }

    /** What a win over foes of this strength adds to a garrison's morale. Its troops count by their tier; what is there besides, and the foes, are told only in Guards. */
    private static double pride(MinecraftServer server, Town t, double ours, double theirs) {
        long day = day(server, t.id());
        List<Squad> stacks = of(server, t.id()).roster().stacks();
        double troops = stacks.stream().mapToDouble(s -> s.fit(day) * SquadRules.power(s.rank().tier())).sum(), guard = SquadRules.power(2);
        return RosterRules.won(troops + Math.max(0, ours - SquadRules.strength(stacks, day)) * guard, theirs * guard, RosterRules.AT_A_PLACE);
    }

    private static void settle(MinecraftServer server, Town t, double worth, boolean seen, double pride) {
        Map<UUID, Double> learnt = Objects.requireNonNullElse(LEARNT.get().remove(t.id()), Map.of());
        Map<UUID, Integer> fell = Muster.settle(server, t.id());
        Garrison g = of(server, t.id());
        long day = day(server, t.id());
        List<Squad> stacks = g.roster().stacks();
        List<Integer> down = stacks.stream().map(s -> Math.min(s.fit(day), fell.getOrDefault(s.id(), 0))).toList();
        List<Integer> gone = RosterRules.dead(down, stacks.stream().map(s -> s.rank().tier()).toList(), seen, new Random(server.overworld().getRandom().nextLong()));
        List<Squad> after = new ArrayList<>();
        for (int i = 0; i < stacks.size(); i++) {
            Squad s = stacks.get(i), now = RosterRules.resting(SquadRules.after(SquadRules.learnt(s, learnt.getOrDefault(s.id(), 0.0) * worth), down.get(i), gone.get(i), day, false), day);
            tellReady(server, t, s, now);
            after.add(now);
        }
        Data.get(server).put(t.id(), g.with(RosterRules.beds(new Roster(after), day, new Random(server.overworld().getRandom().nextLong()))).withSpirit(RosterRules.spirit(g.spirit(), pride)));
        int all = down.stream().mapToInt(Integer::intValue).sum(), dead = gone.stream().mapToInt(Integer::intValue).sum();
        if (all > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", dead == 0 ? "civ.garrison.hurt" : "civ.garrison.lost", t.name(), all - dead, dead);
    }

    /** Takes the creatures of those who are citizens no longer out of the world, now or when they are next loaded. */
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

    /** Every guard sweep: settles a skirmish, and calls out the militia or sends it home. */
    static void tick(ServerLevel level, Town t, Tribe tribe) {
        MinecraftServer server = level.getServer();
        bury(server, t.id());
        for (TribeMember m : tribe.members()) if (level.getEntity(m.id()) instanceof CreatureEntity c) c.setSquadMarks(marks(tribe, m, c));
        boolean alarm = GuardPosts.alarmed(server, t.id());
        Muster.count(t.id());
        if (!alarm && (Muster.anyFell(t.id()) || LEARNT.get().containsKey(t.id()))) settle(server, t, SquadTuning.now().weakFoe(), true, 0); // a skirmish or a rival tribe's raid: they learn a little
        Muster.keep(level, t, alarm);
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

    static void jail(MinecraftServer server, UUID town, UnaryOperator<Captives> f) {
        Garrison g = of(server, town);
        Data.get(server).put(town, g.with(f.apply(g.jail())));
    }

    static void change(MinecraftServer server, UUID town, UnaryOperator<Roster> f) {
        Garrison g = of(server, town);
        Data.get(server).put(town, g.with(f.apply(g.roster())));
    }

    /** Whether the town is fighting, when its garrison can't change. Says so. */
    static boolean busy(ServerPlayer p, UUID town) {
        if (!GuardPosts.alarmed(p.server, town)) return false;
        Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.not_now");
        return true;
    }

    /** One of a town's citizens joins its garrison as a foot soldier, for good: of a species, or the first who would. */
    static boolean call(ServerPlayer p, Town t, UUID species) {
        MinecraftServer server = p.server;
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        if (tribe == null || busy(p, t.id())) return false;
        if (RosterRules.room(of(server, t.id()).roster(), most(server, t.id())) == 0) {
            Notify.bar(p, Notify.Tone.NOTE, level(server, t.id()) == 0 ? "civ.garrison.no_barracks" : "civ.garrison.full", most(server, t.id()));
            return false;
        }
        if (raises(server, t.id()) == 0) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.houses", SquadTuning.now().perHouse());
            return false;
        }
        if (Recruits.callsLeft(server, t.id(), citizens(tribe)) == 0) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.tomorrow", RosterRules.calls(citizens(tribe)));
            return false;
        }
        Willing w = willing(server, tribe).stream().filter(x -> species == null || x.body().id().equals(species)).findFirst().orElse(null);
        if (w == null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.garrison.nobody");
            return false;
        }
        look(server, w.body());
        Garrison g = of(server, t.id());
        Set<UUID> gone = new HashSet<>(g.gone());
        gone.add(w.who().id());
        Troop troop = w.fit().first().orElseThrow();
        Squad one = Squad.levies(UUID.randomUUID(), 1, w.body().id(), new Claimant(Claimant.SETTLEMENT, t.id())).withTroop(troop);
        Data.get(server).put(t.id(), g.with(g.roster().with(one)).withGone(gone));
        Tribes.lost(server, w.who().id());
        bury(server, t.id());
        Recruits.called(server, t.id());
        return true;
    }

    /**
     * The day a town is founded its tribe's fighters become its first soldiers ({@link FirstSoldiers}). They keep the body their chief shaped for
     * fighters, and what they learnt in the tribe is enough for each to become a better troop. How many.
     */
    public static int founded(MinecraftServer server, Town t) {
        Tribe tribe = TribeSavedData.get(server).get(t.id()).orElse(null);
        if (tribe == null || tribe.copy().body() == null) return 0;
        Claimant home = new Claimant(Claimant.SETTLEMENT, t.id());
        Genome chief = tribe.copy().body();
        Genome body = JobBodyData.of(server, t.id()).body(Optional.of(JobBodies.Plan.FIGHTER), chief);
        Troop troop = fit(body, land(server, t)).first().orElse(null);
        if (troop == null) return 0;
        ServerLevel level = Tribes.level(server, t.id()).orElse(null);
        List<TribeMember> who = FirstSoldiers.pick(tribe.members(), RosterRules.room(of(server, t.id()).roster(), SquadTuning.now().freeGuard()), m ->
                dev.primordia.neoforge.civ.hero.Heroes.get(server, m.id()).isEmpty() && !(level != null && level.getEntity(m.id()) instanceof CreatureEntity c && (c.isBaby() || c.isDowned())));
        if (who.isEmpty()) return 0;
        look(server, chief);
        Squad first = Squad.levies(UUID.randomUUID(), who.size(), chief.id(), home).withTroop(troop);
        Garrison g = of(server, t.id());
        Set<UUID> gone = new HashSet<>(g.gone());
        who.forEach(m -> gone.add(m.id()));
        Data.get(server).put(t.id(), g.with(g.roster().with(first.withXp(who.size() * first.rank().lesson()))).withGone(gone));
        who.forEach(m -> Tribes.lost(server, m.id()));
        bury(server, t.id());
        return who.size();
    }

    private static int citizens(Tribe tribe) {
        return (int) tribe.members().stream().filter(TribeMember::kin).count();
    }

    /** How many citizens would join the garrison today if they were asked. */
    static int callable(MinecraftServer server, Tribe tribe) {
        return Math.min(raises(server, tribe.id()), Math.min(willing(server, tribe).size(), Recruits.callsLeft(server, tribe.id(), citizens(tribe))));
    }

    /**
     * What stops a stack from becoming {@code to}, the first to be told first: {@code learn}, {@code body} where theirs can't
     * be one, {@code part} and {@code barracks}. Money is asked for last.
     */
    static List<String> stops(ServerPlayer p, UUID town, Squad s, Troop to) {
        List<String> out = new ArrayList<>();
        if (!SquadRules.ready(s)) out.add("learn");
        if (fit(p.server, town, s).filter(f -> f.serves(to)).isEmpty()) out.add("body");
        if (!TroopTypes.found(to, dev.primordia.neoforge.data.Evolution.get(p).unlockedParts(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE)) out.add("part");
        if (level(p.server, town) < SquadRules.barracksFor(Squad.Rank.at(to.tier()))) out.add("barracks");
        return out;
    }

    public static List<String> forTestsStops(ServerPlayer p, UUID town, Squad s, Troop to) { return stops(p, town, s, to); }

    /** What it costs a town to make one of a stack a better troop, on the money scale: nothing for the player's own species, if it was made with parts that good. */
    public static int price(MinecraftServer server, UUID town, Squad s, Troop to) {
        Genome body = look(server, s).orElse(null);
        boolean wears = body != null && TribeSavedData.get(server).get(town).filter(t -> own(t, body)).isPresent()
                && TroopTypes.found(to, body.parts().stream().map(x -> x.partId()).toList(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        return wears ? 0 : CivTuning.money(SquadRules.cost(Squad.Rank.at(to.tier())));
    }

    /** What the Hall's "Needs you" list says of the garrison: troops without pay, and stacks some of whom can be raised. */
    public static int unpaid(MinecraftServer server, UUID town) {
        return of(server, town).roster().stacks().stream().filter(s -> s.unpaid() > 0).mapToInt(Squad::size).sum();
    }

    public static int ready(MinecraftServer server, UUID town) {
        return (int) of(server, town).roster().stacks().stream().filter(SquadRules::ready).count();
    }

    public static void forget(MinecraftServer server, UUID town) {
        Armies.forgetTown(server, town);
        ColonyPosts.forget(server, town);
        dev.primordia.neoforge.voyage.GloamRaids.forget(server, town);
        Payroll.forget(town);
        Muster.forget(server, town);
        Data d = Data.get(server);
        if (d.towns.remove(town) != null) d.setDirty();
        LEARNT.get().remove(town);
        MILITIA.get().remove(town);
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** Tests: says which land a town is in, whatever biome the test's floor was built in ("" for the common troops). */
    public static void forTestsLand(UUID town, String land) {
        LANDS.get().put(town, land);
    }

    /** For the Test menu: a garrison of a dozen of the town's own species, some of them ready for an upgrade. */
    public static void forTestsFill(MinecraftServer server, Town t) {
        Genome body = TribeSavedData.get(server).get(t.id()).map(x -> x.copy().body()).orElse(null);
        Troop first = body == null ? null : fit(body, land(server, t)).first().orElse(null);
        if (first == null) return;
        look(server, body);
        Claimant home = new Claimant(Claimant.SETTLEMENT, t.id());
        Roster r = new Roster(List.of(Squad.levies(UUID.randomUUID(), 8, body.id(), home).withTroop(first).withXp(4 * Squad.Rank.LEVY.lesson())));
        for (Troop next : first.next()) r = r.with(Squad.levies(UUID.randomUUID(), 2, body.id(), home).withTroop(next));
        forTestsPut(server, t.id(), r);
    }

    /** For the Test menu: so many of the town's own species as the player's party, whatever it was before. */
    public static void forTestsParty(ServerPlayer p, Town t, int n) {
        Genome own = TribeSavedData.get(p.server).get(t.id()).map(x -> x.copy().body()).orElseThrow();
        Troop first = fit(own, land(p.server, t)).first().orElseThrow();
        look(p.server, own);
        Armies.put(p, t, new Roster(List.of(Squad.levies(UUID.randomUUID(), n, own.id(), new Claimant(Claimant.SETTLEMENT, t.id())).withTroop(first))), Captives.NONE, false);
    }

    /** For the Test menu: a party beside the player with so many who climb and as many who ram. */
    public static void forTestsSiege(ServerPlayer p, Town t, int n) {
        Genome own = TribeSavedData.get(p.server).get(t.id()).map(x -> x.copy().body()).orElseThrow();
        List<Squad> both = new ArrayList<>();
        for (String part : List.of("primordia:arm_claw", "primordia:horns_ram")) {
            List<dev.primordia.core.genome.PartPlacement> parts = new ArrayList<>(own.parts());
            parts.add(new dev.primordia.core.genome.PartPlacement(part, 0.9, 60, dev.primordia.core.anim.Vec3.ZERO, 1, true));
            Genome kind = own.withParts(parts).withId(UUID.randomUUID());
            look(p.server, kind);
            both.add(Squad.levies(UUID.randomUUID(), n, kind.id(), new Claimant(Claimant.SETTLEMENT, t.id())).withTroop(fit(kind, land(p.server, t)).first().orElseThrow()));
        }
        Armies.put(p, t, new Roster(both), Captives.NONE, false);
    }

    /** For the Test menu: a party of sixteen beside the player with six captives from a city, and four more in the Jail. */
    public static void forTestsCaptives(ServerPlayer p, Town t, dev.primordia.core.civ.rival.RivalCity from) {
        forTestsFill(p.server, t);
        forTestsParty(p, t, 16);
        Genome foe = RivalArmies.body(p.server, from).orElseThrow();
        look(p.server, foe);
        Troop theirs = fit(foe, "").first().orElseThrow();
        java.util.function.IntFunction<Captives> taken = n -> Captives.NONE.with(Squad.levies(UUID.randomUUID(), n, foe.id(), new Claimant(Claimant.CITY, from.id())).withTroop(theirs));
        Armies.of(p).ifPresent(a -> Armies.forTestsPut(p.server, a.with(taken.apply(6))));
        jail(p.server, t.id(), j -> taken.apply(4));
    }

    /** The garrisons' file read again as it would be after a restart. */
    public static boolean forTestsReads(MinecraftServer server) {
        Data d = Data.get(server);
        return Data.load(d.save(new CompoundTag(), server.registryAccess()), server.registryAccess()).towns.equals(d.towns);
    }

    public static void forTestsPut(MinecraftServer server, UUID town, Roster r) {
        change(server, town, x -> r);
    }

    public static List<CreatureEntity> forTestsStanding(UUID town) {
        return List.copyOf(Muster.standing(town).keySet());
    }

    public static void forTestsFell(UUID town, UUID stack, int n) {
        for (int i = 0; i < n; i++) Muster.fell(town, UUID.randomUUID(), stack);
    }

    public static void forTestsStruck(MinecraftServer server, UUID town, UUID who, int tier) {
        struck(server, town, who, tier, 1, true);
    }

    public static void forTestsFought(MinecraftServer server, Town t) {
        fought(server, t, false, 100, true);
    }
}
