package dev.primordia.neoforge.tidepool;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.tidepool.FoodLog;
import dev.primordia.core.tidepool.TidePoolRules;
import net.minecraft.core.GlobalPos;

import java.util.Optional;

/**
 * A player's Tide Pool progress, kept on the player as a data attachment (it survives death).
 *
 * @param growth how much they have grown (see {@link TidePoolRules#step})
 * @param food   what they have eaten, which sets their land diet
 * @param pool   the water spot by their Nest they hatched into and respawn in
 * @param dry    ticks spent out of water in a row (not saved)
 */
public record SpawnlingData(int growth, FoodLog food, Optional<GlobalPos> pool, int dry) {
    public static final SpawnlingData NONE = new SpawnlingData(0, FoodLog.EMPTY, Optional.empty(), 0);

    private static final Codec<FoodLog> FOOD = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("plant", 0).forGetter(FoodLog::plant),
            Codec.INT.optionalFieldOf("meat", 0).forGetter(FoodLog::meat)
    ).apply(i, FoodLog::new));

    public static final Codec<SpawnlingData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("growth", 0).forGetter(SpawnlingData::growth),
            FOOD.optionalFieldOf("food", FoodLog.EMPTY).forGetter(SpawnlingData::food),
            GlobalPos.CODEC.optionalFieldOf("pool").forGetter(SpawnlingData::pool)
    ).apply(i, (g, f, p) -> new SpawnlingData(g, f, p, 0)));

    public int step() {
        return TidePoolRules.step(growth);
    }

    public SpawnlingData withGrowth(int g) {
        return new SpawnlingData(Math.max(0, g), food, pool, dry);
    }

    public SpawnlingData withFood(FoodLog f) {
        return new SpawnlingData(growth, f, pool, dry);
    }

    public SpawnlingData withPool(Optional<GlobalPos> p) {
        return new SpawnlingData(growth, food, p, dry);
    }

    public SpawnlingData withDry(int d) {
        return new SpawnlingData(growth, food, pool, d);
    }
}
