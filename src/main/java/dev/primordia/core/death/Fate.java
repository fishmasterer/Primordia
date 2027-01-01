package dev.primordia.core.death;

/** What a body fell to, as its last scene says it. {@link #id} is the end of its lang key. */
public enum Fate {
    SLAIN, FALL, DROWNED, BURNED, LAVA, FROZEN, STARVED, POISONED, WITHERED, BLAST, CRUSHED, PIERCED, DRIED, LIGHTNING, VOID, OTHER;

    public final String id = name().toLowerCase(java.util.Locale.ROOT);

    /** By the name Minecraft gives the damage ({@code DamageSource.getMsgId}). Whoever dealt it comes first, unless it was a blast. */
    public static Fate of(String damage, boolean somebody) {
        Fate f = switch (damage == null ? "" : damage) {
            case "fall", "flyIntoWall" -> FALL;
            case "drown" -> DROWNED;
            case "inFire", "onFire", "campfire", "hotFloor", "fireball", "unattributedFireball" -> BURNED;
            case "lava" -> LAVA;
            case "freeze" -> FROZEN;
            case "starve" -> STARVED;
            case "magic", "indirectMagic" -> POISONED;
            case "wither", "witherSkull" -> WITHERED;
            case "explosion", "explosion.player", "badRespawnPoint", "fireworks" -> BLAST;
            case "inWall", "cramming", "anvil", "fallingBlock" -> CRUSHED;
            case "cactus", "sweetBerryBush", "stalagmite", "fallingStalactite", "thorns" -> PIERCED;
            case "dryout" -> DRIED;
            case "lightningBolt" -> LIGHTNING;
            case "outOfWorld", "outsideBorder", "genericKill" -> VOID;
            default -> OTHER;
        };
        return somebody && f != BLAST && f != VOID ? SLAIN : f;
    }

    /** Whether nothing of the body is left to look at: it sank, or fell out of the world. */
    public boolean leavesNothing() { return this == LAVA || this == VOID; }
}
