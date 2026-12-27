package dev.primordia.neoforge.tidepool;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.core.tidepool.TidePoolRules;
import net.minecraft.core.GlobalPos;

import java.util.Optional;

/**
 * A player's Tide Pool progress, kept on the player as a data attachment (it survives death).
 *
 * @param growth how much they have grown (see {@link TidePoolRules#step})
 * @param food   what they have eaten, which sets their land diet
 * @param pool   the water spot by their Nest they hatched into and respawn in
 * @param parent for a new generation ({@link dev.primordia.core.tidepool.NewGeneration}), the land body it was laid
 *               by and grows back into; empty for a first sea start
 * @param moisture how wet it is, 0 to {@link TidePoolRules#MOISTURE_MAX} (saved, so logging out doesn't refill it)
 * @param ashore   ticks a full-grown Spawnling has spent asking to crawl ashore (not saved)
 * @param offers   growth steps whose choice of a part is still open ({@link PartOffers}), a bit for each. A save without it has none
 */
public record SpawnlingData(int growth, FoodLog food, Optional<GlobalPos> pool, Optional<Genome> parent, int moisture, int ashore, int offers) {
    public static final SpawnlingData NONE = new SpawnlingData(0, FoodLog.EMPTY, Optional.empty(), Optional.empty(), TidePoolRules.MOISTURE_MAX, 0, 0);

    private static final Codec<FoodLog> FOOD = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("plant", 0).forGetter(FoodLog::plant),
            Codec.INT.optionalFieldOf("meat", 0).forGetter(FoodLog::meat)
    ).apply(i, FoodLog::new));

    private static final Codec<SpawnlingData> CURRENT_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("growth", 0).forGetter(SpawnlingData::growth),
            FOOD.optionalFieldOf("food", FoodLog.EMPTY).forGetter(SpawnlingData::food),
            GlobalPos.CODEC.optionalFieldOf("pool").forGetter(SpawnlingData::pool),
            GenomeCodecs.GENOME.optionalFieldOf("parent").forGetter(SpawnlingData::parent),
            Codec.INT.optionalFieldOf("moisture", TidePoolRules.MOISTURE_MAX).forGetter(SpawnlingData::moisture),
            Codec.INT.optionalFieldOf("offers", 0).forGetter(SpawnlingData::offers)
    ).apply(i, (g, f, p, parent, m, o) -> new SpawnlingData(g, f, p, parent, m, 0, o)));

    /** The {@code primordia:tide_pool} attachment, versioned like the other player data. */
    public static final Codec<SpawnlingData> CODEC = dev.primordia.neoforge.save.Versioned.codec(CURRENT_CODEC, dev.primordia.neoforge.save.SaveFormats.TIDE_POOL);

    /** Whether this Spawnling is a new generation of a land creature (it grows back into {@link #parent}). */
    public boolean newGeneration() {
        return parent.isPresent();
    }

    public int step() {
        return TidePoolRules.step(growth);
    }

    public SpawnlingData withGrowth(int g) {
        return new SpawnlingData(Math.max(0, g), food, pool, parent, moisture, ashore, offers);
    }

    public SpawnlingData withFood(FoodLog f) {
        return new SpawnlingData(growth, f, pool, parent, moisture, ashore, offers);
    }

    public SpawnlingData withPool(Optional<GlobalPos> p) {
        return new SpawnlingData(growth, food, p, parent, moisture, ashore, offers);
    }

    public SpawnlingData withParent(Optional<Genome> p) {
        return new SpawnlingData(growth, food, pool, p, moisture, ashore, offers);
    }

    public SpawnlingData withMoisture(int m) {
        return new SpawnlingData(growth, food, pool, parent, Math.max(0, Math.min(TidePoolRules.MOISTURE_MAX, m)), ashore, offers);
    }

    public SpawnlingData withAshore(int a) {
        return new SpawnlingData(growth, food, pool, parent, moisture, a, offers);
    }

    public SpawnlingData withOffers(int o) {
        return new SpawnlingData(growth, food, pool, parent, moisture, ashore, o);
    }
}
