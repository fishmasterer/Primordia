package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CompanionRecall;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * What comes along when a tribe's Totem is raised somewhere else: its land, a fire, and the members left at the old camp.
 * The huts are {@link TribeHuts#leftBehind}'s. Nothing here is saved.
 */
public final class TribeMove {
    private TribeMove() {}

    /** A member farther than this from the Totem, in a chunk nobody is near, was left behind: work never takes one so far. */
    static final int LEFT = 2 * dev.primordia.core.tribe.TribeWorkRules.WORK_RANGE;
    /** Members left behind are looked for at most this often, in ticks. */
    static final int LOOK_EVERY = 600;

    /** The tribe's land lies round {@code pos} from now on, and no longer where its Totem stood. A town's lies round its Hall. */
    static void land(ServerPlayer p, Tribe t, BlockPos pos) {
        Claimant land = new Claimant(Claimant.SETTLEMENT, t.id());
        String dim = p.serverLevel().dimension().location().toString();
        Optional<Town> town = TownSavedData.get(p.server).get(t.id());
        BlockPos middle = town.map(Towns::hallOf).orElse(pos);
        // A town that still has the ground of its Hall has its land, and what it claimed beyond.
        if (town.isPresent() && TotemBlock.inLand(p.serverLevel(), t, middle)) return;
        int radius = town.map(x -> TownRules.claimRadius(Towns.size(p.server, x))).orElse(t.claimRadius());
        Claims.releaseAll(p.server, land);
        for (ChunkRef c : TribeRules.claimChunks(dim, middle.getX(), middle.getZ(), radius)) Claims.claim(p.server, c, land, 0, p.getUUID());
    }

    /** Whether a town's Totem may stand here: near enough its Hall to be on the town's own ground. A tribe with no town may go where it likes. */
    static boolean byHall(ServerPlayer p, Tribe t, BlockPos pos) {
        Optional<Town> town = TownSavedData.get(p.server).get(t.id());
        if (town.isEmpty()) return true;
        BlockPos hall = Towns.hallOf(town.get());
        return town.get().hall().dim().equals(p.serverLevel().dimension().location().toString())
                && Math.max(Math.abs((hall.getX() >> 4) - (pos.getX() >> 4)), Math.abs((hall.getZ() >> 4) - (pos.getZ() >> 4))) <= TownRules.CLAIM_RADIUS;
    }

    /** The tribe has its Totem at a new place: a fire is lit there, its members come, and the chief hears of the huts that wait. */
    static void settle(ServerPlayer p, ServerLevel level, Tribe t) {
        BlockPos totem = Tribes.totemPos(t);
        if (TownSavedData.get(p.server).get(t.id()).isEmpty()) Firepit.first(level, t, p.getZ() < totem.getZ() + 0.5 ? Direction.NORTH : Direction.SOUTH);
        HutLife.refresh();
        for (TribeMember m : t.members())
            for (ServerLevel l : p.server.getAllLevels())
                if (l.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && !TribeGoals.away(c) && !c.isPassenger()
                        && (l == level ? c.distanceToSqr(totem.getCenter()) > TribeGoals.HOME_CATCH_UP * TribeGoals.HOME_CATCH_UP : l.dimension().location().toString().equals(t.totem().dim())))
                    CompanionRecall.bring(c, level, totem);
        fetch(p, t);
        long huts = TribeRoles.work(p.server, t).huts().stream().filter(h -> TribeHuts.leftBehind(p.server, t, h)).count();
        if (huts > 0) Notify.news(p, Notify.Tone.HINT, "tribe.tribe_move.huts_wait", huts);
    }

    /**
     * Sends for the members in chunks nobody is near, far from the Totem on its own world. A town's people have errands,
     * posts and garrisons far off, so only a tribe's are sent for. Returns how many.
     */
    public static int fetch(ServerPlayer p, Tribe t) {
        if (TownSavedData.get(p.server).get(t.id()).isPresent()) return 0;
        ServerLevel level = Tribes.levelOf(p.server, t);
        if (level == null) return 0;
        BlockPos totem = Tribes.totemPos(t);
        var roster = OwnershipData.get(p.server).roster();
        int n = 0;
        for (TribeMember m : t.members()) {
            if (level.getEntity(m.id()) != null) continue;
            var e = roster.get(m.id()).orElse(null);
            if (e == null || !e.dimension().equals(t.totem().dim()) || totem.distToCenterSqr(e.x(), totem.getY(), e.z()) <= (double) LEFT * LEFT) continue;
            CompanionRecall.send(p, e, GlobalPos.of(level.dimension(), totem));
            n++;
        }
        return n;
    }

    /** The chief looks in at the Totem: members left at an old camp are sent for, as in a world where it moved before they came along. */
    static void look(ServerPlayer p, Tribe t) {
        if (t.chief().equals(p.getUUID()) && dev.primordia.neoforge.clock.WorldClock.tryCooldown(p.server, "tribe_left_behind", p.getUUID(), LOOK_EVERY)) fetch(p, t);
    }
}
