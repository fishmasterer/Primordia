package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.people.BodyNeeds;
import dev.primordia.core.people.People;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.neoforge.clock.WorldClock;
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
 * ({@link BodyNeeds}, docs/city-prices.md).
 */
public final class CityPeople {
    private CityPeople() {}

    /** Empty if the city's species is not on record. */
    public static Optional<People> of(MinecraftServer server, RivalCity c) {
        return SpeciesRegistry.get(server).find(c.species()).map(s -> People.of(s.body(), PartDataLoader.INSTANCE, c.dwelling()));
    }

    private record Known(UUID species, Dwelling home, int x, int z, long day, BodyNeeds needs) {}

    private static final ServerScoped<Map<UUID, Known>> NEEDS = ServerScoped.of(HashMap::new); // memory-only: worked out again from each city's species and land, once a day

    private static final ServerScoped<java.util.Set<UUID>> PLAIN = ServerScoped.of(java.util.HashSet::new); // memory-only: cities that a game test wants to be nobody's in particular

    /** For game tests whose sums must not hang on which species a city got. */
    public static void forTestsPlain(UUID city) { PLAIN.get().add(city); }

    /** Whether a game test asked for that. */
    static boolean plain(UUID city) { return PLAIN.get().contains(city); }

    /** What its people use and make of the goods of its market. */
    public static BodyNeeds needs(MinecraftServer server, RivalCity c) {
        if (PLAIN.get().contains(c.id())) return BodyNeeds.ANYBODY;
        long today = WorldClock.day(server);
        Known k = NEEDS.get().get(c.id());
        if (k == null || k.day() != today || !k.species().equals(c.species()) || k.home() != c.dwelling() || k.x() != c.x() || k.z() != c.z())
            NEEDS.get().put(c.id(), k = new Known(c.species(), c.dwelling(), c.x(), c.z(), today, SpeciesRegistry.get(server).find(c.species())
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

    /**
     * For the Atlas and the city sheet of a town that has met the city: how its people live, what they respect and when they are awake. What they
     * like goes with it only if the town knows the city ({@code known}, CitySheet.known). Empty if there is nothing to tell.
     */
    static CompoundTag tag(MinecraftServer server, RivalCity c, boolean known) {
        CompoundTag tag = new CompoundTag();
        of(server, c).ifPresent(p -> {
            tag.putString("Way", p.way().id());
            tag.putString("Contest", p.way().contest.id());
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
