package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Optional;

/**
 * Running a town with Minecraft's own things, beside the Hall's screen (feel audit, finding 2). A cake set down in the
 * town's square, on its land, by someone who may build for it, throws the street party the Mood page's button does,
 * at the same price and with the same waits ({@link Moods#party}). The cake stays where it was put either way.
 * The Hall's own uses (paper, the next level's item) are in {@link TownHallBlock}.
 */
public final class TownTokens {
    private TownTokens() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level) || !e.getPlacedBlock().is(Blocks.CAKE)) return;
            cake(p, level, e.getPos());
        });
    }

    /** A cake put down at {@code at}: the party, if it is in the square of a town the player may build for. Returns whether one began. */
    public static boolean cake(ServerPlayer p, ServerLevel level, BlockPos at) {
        Optional<Town> town = Roles.townFor(p, TownRoles.Act.BUILD);
        if (town.isEmpty() || !level.dimension().location().toString().equals(town.get().hall().dim())) return false;
        BlockPos hall = Towns.hallOf(town.get());
        double r = MoodValue.PARTY_RADIUS.get();
        if (hall.distSqr(at) > r * r) return false;
        if (Claims.ownerAt(p.server, level.dimension(), at).filter(new Claimant(Claimant.SETTLEMENT, town.get().id())::equals).isEmpty()) return false;
        return Moods.party(p, town.get());
    }
}
