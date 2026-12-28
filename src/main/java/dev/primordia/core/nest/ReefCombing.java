package dev.primordia.core.nest;

import java.util.List;
import java.util.Optional;

/** What a Reef Nest's Haulers find on the sea floor when nothing lies about: small things the sea washed in. Pure. */
public final class ReefCombing {
    private ReefCombing() {}

    /** All as likely as each other, and nothing that is hard to come by on land. */
    public static final List<String> FINDS = List.of("minecraft:stick", "minecraft:kelp", "minecraft:bone", "minecraft:clay_ball", "minecraft:string");
    /** How often a spot has something. */
    public static final double CHANCE = 0.25;
    /** How far the next spot may be, blocks to each side. */
    public static final int STEP = 10;
    /** Ticks a skill-1 Hauler looks over one spot, before the day's speed-up. */
    public static final int LOOK_TICKS = 100;
    /** Ticks a Healer spends on one packmate. */
    public static final int CLEAN_TICKS = 100;

    /** What a spot has for two rolls from 0 to 1, or empty for nothing. */
    public static Optional<String> find(double luck, double which) {
        return luck < CHANCE ? Optional.of(FINDS.get(Math.min(FINDS.size() - 1, (int) (which * FINDS.size())))) : Optional.empty();
    }
}
