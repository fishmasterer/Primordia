package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.BodyNeeds;
import dev.primordia.core.people.People;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.Tags;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a rival city's people are like ({@link People}, docs/peoples.md), worked out from their species' body and never saved. Its market goes by it
 * ({@link BodyNeeds}, docs/city-prices.md), and so does when a party of theirs sees far ({@link #eyes}).
 */
public final class CityPeople {
    private CityPeople() {}

    /** Empty if the city's species is not on record. */
    public static Optional<People> of(MinecraftServer server, RivalCity c) {
        return SpeciesRegistry.get(server).find(c.species()).map(s -> People.of(s.body(), PartDataLoader.INSTANCE, c.dwelling()));
    }

    /** When its people are awake. Empty for nobody in particular. */
    public static Optional<dev.primordia.core.wild.spawn.Niche.Rhythm> waking(MinecraftServer server, RivalCity c) {
        return PLAIN.get().contains(c.id()) ? Optional.empty() : of(server, c).map(People::waking);
    }

    /** Its people as its garrison's courage goes by them. Empty for nobody in particular. */
    public static Optional<People> holds(MinecraftServer server, RivalCity c) {
        return PLAIN.get().contains(c.id()) ? Optional.empty() : of(server, c);
    }

    private record Needs(UUID species, Dwelling home, int x, int z, long day, BodyNeeds needs) {}

    private static final ServerScoped<Map<UUID, Needs>> NEEDS = ServerScoped.of(HashMap::new); // memory-only: worked out again from each city's species and land, once a day

    private static final ServerScoped<java.util.Set<UUID>> PLAIN = ServerScoped.of(java.util.HashSet::new); // memory-only: cities that a game test wants to be nobody's in particular

    /** For game tests whose sums must not hang on which species a city got. */
    public static void forTestsPlain(UUID city) { PLAIN.get().add(city); }

    /** Whether a game test asked for that. */
    static boolean plain(UUID city) { return PLAIN.get().contains(city); }

    /** What its people use and make of the goods of its market. */
    public static BodyNeeds needs(MinecraftServer server, RivalCity c) {
        if (PLAIN.get().contains(c.id())) return BodyNeeds.ANYBODY;
        long today = WorldClock.day(server);
        Needs k = NEEDS.get().get(c.id());
        if (k == null || k.day() != today || !k.species().equals(c.species()) || k.home() != c.dwelling() || k.x() != c.x() || k.z() != c.z())
            NEEDS.get().put(c.id(), k = new Needs(c.species(), c.dwelling(), c.x(), c.z(), today, SpeciesRegistry.get(server).find(c.species())
                    .map(s -> BodyNeeds.of(s.body(), PartDataLoader.INSTANCE, c.dwelling(), cold(server, c))).orElse(BodyNeeds.ANYBODY)));
        return k.needs();
    }

    private static boolean cold(MinecraftServer server, RivalCity c) {
        return c.dwelling().buildable() && RivalCities.level(server, c.dim()).map(l -> cold(l.getBiome(new BlockPos(c.x(), 64, c.z())))).orElse(false);
    }

    /** Whether people without a coat are cold there. */
    static boolean cold(Holder<Biome> b) {
        return b.is(Tags.Biomes.IS_COLD_OVERWORLD);
    }

    // ---- how far their parties see (docs/scouting.md) ---------------------------------------------------------------

    private record Kind(UUID species, Dwelling home) {}
    private record Known(Genome body, People people) {}
    private static final ServerScoped<Map<Kind, Known>> KNOWN = ServerScoped.of(HashMap::new); // memory-only: asked for each party at every step, and worked out again after a restart

    /** The species of who walks in a party: its city's, but robbers are a tribe's or outcasts. */
    public static UUID species(MinecraftServer server, Roamer r) {
        Optional<UUID> city = r.band() ? Optional.empty() : RivalCityData.get(server).get(r.city()).map(RivalCity::species);
        return city.orElseGet(() -> r.roster().stacks().isEmpty() ? new UUID(0, 0) : r.roster().stacks().getFirst().species());
    }

    /** How far a party sees now, as a share of what one of a people of the day does ({@link ScoutRules#rival}). */
    public static double eyes(MinecraftServer server, Roamer r) {
        return eyes(server, species(server, r), RivalCityData.get(server).get(r.city()).map(RivalCity::dwelling).orElse(Dwelling.LAND));
    }

    /** The same for a city's raiders. */
    public static double eyes(MinecraftServer server, RivalCity c) {
        return eyes(server, c.species(), c.dwelling());
    }

    private static double eyes(MinecraftServer server, UUID species, Dwelling home) {
        Genome body = SpeciesRegistry.get(server).find(species).map(s -> s.body()).orElse(null);
        if (body == null) return 1;
        Kind kind = new Kind(species, home);
        Known k = KNOWN.get().get(kind);
        if (k == null || k.body != body) KNOWN.get().put(kind, k = new Known(body, People.of(body, PartDataLoader.INSTANCE, home)));
        return ScoutRules.rival(k.people.waking(), WorldClock.dayTime(server), WorldClock.isNight(server));
    }

    /** What a good counts for as a gift to its people, of what it is worth ({@link dev.primordia.core.people.GiftFood}). */
    static double gift(MinecraftServer server, RivalCity c, String item) {
        return CityChain.counts(server, c.id()) ? SpeciesRegistry.get(server).find(c.species()).map(s -> dev.primordia.core.people.GiftFood.counts(item, People.Body.of(s.body(), PartDataLoader.INSTANCE).diet(),
                People.of(s.body(), PartDataLoader.INSTANCE, c.dwelling()).taste())).orElse(1.0) : 1;
    }

    /** The favourite food of its people, if the town knows the city well enough to have heard. */
    static Optional<String> favourite(MinecraftServer server, RivalCity c, dev.primordia.core.civ.Town t) {
        int relation = RivalCities.relation(server, c, t);
        long online = dev.primordia.neoforge.civ.TownSavedData.get(server).onlineDays(t.id());
        boolean known = RivalCityData.get(server).existing(c.id(), t.id()).filter(s -> dev.primordia.core.civ.rival.CitySheet.known(s, relation, online)).isPresent();
        return known && CityChain.counts(server, c.id()) ? of(server, c).map(p -> p.taste().food()) : Optional.empty();
    }

    /**
     * For the Atlas and the city sheet of a town that has met the city: how its people live, what they respect and when they are awake. What they
     * like goes with it only if the town knows the city ({@code known}, CitySheet.known). Empty if there is nothing to tell.
     */
    static CompoundTag tag(MinecraftServer server, RivalCity c, dev.primordia.core.civ.Town t, boolean known) {
        CompoundTag tag = tag(server, c, known);
        dev.primordia.core.people.Chain.Link link = CityChain.link(server, c, t);
        if (!tag.isEmpty() && link != dev.primordia.core.people.Chain.Link.NONE) tag.putString("Chain", link.id());
        return tag;
    }

    private static CompoundTag tag(MinecraftServer server, RivalCity c, boolean known) {
        CompoundTag tag = new CompoundTag();
        of(server, c).ifPresent(p -> {
            tag.putString("Way", p.way().id());
            tag.putString("Contest", p.way().contest.id());
            tag.putString("Class", dev.primordia.neoforge.contest.Trials.bodyClass(server, c).id());
            tag.putString("Waking", p.waking().id());
            if (!known) return;
            ListTag likes = new ListTag();
            p.taste().likes().forEach(d -> likes.add(StringTag.valueOf(d.name())));
            tag.put("Likes", likes);
            tag.putString("Dislikes", p.taste().dislike().name());
            tag.putString("Food", p.taste().food());
        });
        return tag;
    }
}
