package dev.primordia.neoforge.util;

import net.minecraft.world.entity.player.Player;

/** Plain-words directions to a spot: "(120, 64, -40), 85 blocks north-east". */
public final class Where {
    private Where() {}

    private static final String[] DIRS = {"south", "south-west", "west", "north-west", "north", "north-east", "east", "south-east"};

    /** Coordinates (no height while it isn't known), plus distance and compass direction when the spot is 8 or more blocks off in the player's world. */
    public static String describe(Player p, String dim, int x, int y, int z) {
        String at = dev.primordia.core.text.Coords.of(x, y, z);
        if (!p.level().dimension().location().toString().equals(dim)) return at;
        double dx = x + 0.5 - p.getX(), dz = z + 0.5 - p.getZ();
        int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        if (dist < 8) return at;
        return at + ", " + dist + " blocks " + compass(dx, dz);
    }

    /** The compass word for a step of {@code dx}, {@code dz} (Minecraft: +z is south, +x is east). */
    public static String compass(double dx, double dz) {
        double deg = Math.toDegrees(Math.atan2(-dx, dz)); // 0 = south, 90 = west
        return DIRS[Math.floorMod(Math.round(deg / 45.0), 8)];
    }
}
