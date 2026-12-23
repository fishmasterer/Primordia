package dev.primordia.neoforge.progress;

import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.progress.UnlockRule;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** Where the Space stage's weapon parts come from: ships that fought back and were shot down, and hulks stripped. */
public final class SpaceParts {
    private SpaceParts() {}

    /** Set by tests in place of {@link WeaponRules#SHIP_CHANCE}, or null. */
    @org.jetbrains.annotations.Nullable public static Double forTestsChance;

    /** {@code p} shot down a ship that had fired: sometimes it teaches a part. */
    public static boolean fromShip(ServerPlayer p) {
        double chance = forTestsChance != null ? forTestsChance : WeaponRules.SHIP_CHANCE;
        return p.getRandom().nextDouble() < chance && teach(p);
    }

    /** Teaches a weapon part {@code p} lacks, or refines one; false once there is nothing left to learn. */
    public static boolean teach(ServerPlayer p) {
        var have = Evolution.get(p).unlockedParts();
        List<String> left = PartDataLoader.INSTANCE.all().values().stream().filter(d -> d.unlock().type() == UnlockRule.Type.SPACE)
                .map(PartDefinition::id).filter(id -> PartTiers.worthFinding(id, have, PartDataLoader.INSTANCE)).sorted().toList();
        if (left.isEmpty()) return false;
        // New parts come before better ones, so nobody waits long for their first that stuns.
        List<String> fresh = left.stream().filter(id -> !have.contains(id)).toList();
        List<String> from = fresh.isEmpty() ? left : fresh;
        Samples.give(p, from.get(p.getRandom().nextInt(from.size())), null);
        return true;
    }
}
