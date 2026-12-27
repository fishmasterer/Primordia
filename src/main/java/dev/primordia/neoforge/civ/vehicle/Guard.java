package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.vehicle.WreckRules;
import dev.primordia.core.claim.Claimant;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.Heightmap;
import dev.primordia.core.claim.Relation;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownWallLayer;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * What keeps a town's vehicle, or a player's own, whole (docs/vehicles.md, "Who may do what"): who may hurt it, a mallet that mends it where it is, and the
 * tow home of one that is left in another town's way.
 */
final class Guard {
    private Guard() {}

    /** Blocks within which an owner is with their vehicle, and how far one is taken off somebody's land. */
    private static final double VISITS = 48;
    private static final int OFF_LAND = 160;

    /** The player behind a blow: themselves, or whose creature it is. */
    @Nullable
    private static UUID player(@Nullable Entity by) {
        if (by instanceof ServerPlayer p) return p.getUUID();
        return by instanceof OwnableEntity o ? o.getOwnerUUID() : null;
    }

    /** Whether a blow on somebody's vehicle counts for nothing. A player whose blow does is told why. */
    static boolean keeps(ServerLevel level, VehicleEntity v, DamageSource source) {
        if (v.keeper() == null || v.sortie() != null) return false;
        MinecraftServer server = level.getServer();
        UUID side = Owners.side(server, v.keeper()); // null for the own of a player with no town, whom nobody is at war with
        UUID player = player(source.getEntity()), theirs = player == null ? null : RivalCities.townOf(server, player).map(Town::id).orElse(null);
        WreckRules.Striker by = player != null ? Owners.owns(server, player, v.keeper()) ? WreckRules.Striker.OWN : WreckRules.Striker.PLAYER
                : source.getEntity() instanceof LivingEntity ? WreckRules.Striker.CREATURE : WreckRules.Striker.NOBODY;
        boolean war = switch (by) {
            case PLAYER -> theirs != null && side != null && !theirs.equals(side) && TownWars.between(server, theirs, side).isPresent();
            case NOBODY -> TownWars.switchOn() && TownWars.wars(server).stream().anyMatch(w -> w.attacker().equals(side) || w.defender().equals(side));
            default -> false;
        };
        boolean home = Claims.ownerAt(server, level.dimension(), v.blockPosition()).filter(land -> Owners.land(server, v.keeper(), land)).isPresent();
        if (WreckRules.hurts(by, KnockOuts.embattled(level, v, false), war, home, v.getPassengers().isEmpty())) return false;
        if (by == WreckRules.Striker.PLAYER && source.getEntity() instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, war ? "civ.vehicles.guard.home" : v.owner() != null ? "civ.vehicles.own.guard" : "civ.vehicles.guard.theirs");
        return true;
    }

    // ---- mending in the field ---------------------------------------------------------------------------------

    /** A mallet used on a vehicle: a tenth of its hull mended for some of what it is made of, or, on a whole one, its plate read. */
    static void mallet(ServerPlayer p, VehicleEntity v, InteractionHand hand) {
        ServerLevel level = p.serverLevel();
        String name = v.design().name();
        if (v.getHealth() >= v.getMaxHealth()) {
            String made = v.plate().built() > 0 ? Notify.text("civ.vehicles.plate.built", name, v.plate().built()).getString() : Notify.text("civ.vehicles.plate.old", name).getString();
            Notify.bar(p, Notify.Tone.NEWS, "civ.vehicles.plate.reads", made, v.plate().words());
            return;
        }
        if (KnockOuts.fighting(level, v)) {
            Notify.bar(p, Notify.Tone.HINT, "civ.vehicles.mallet.fight");
            return;
        }
        var held = p.getItemInHand(hand);
        if (p.getCooldowns().isOnCooldown(held.getItem())) return;
        var cost = WreckRules.mend(v.design());
        if (!p.getAbilities().instabuild) {
            if (Vehicles.count(p, cost.getKey()) < cost.getValue()) {
                Notify.bar(p, Notify.Tone.HINT, "civ.vehicles.mallet.takes", cost.getValue(), Vehicles.itemWords(cost.getKey()));
                return;
            }
            Vehicles.take(p, cost.getKey(), cost.getValue());
            held.hurtAndBreak(1, p, LivingEntity.getSlotForHand(hand));
        }
        v.setHealth(Math.min(v.getMaxHealth(), v.getHealth() + (float) (v.getMaxHealth() * WreckRules.MENDS)));
        p.getCooldowns().addCooldown(held.getItem(), WreckRules.MEND_EVERY * 20);
        level.playSound(null, v.blockPosition(), PrimordiaSounds.VEHICLE_REFIT.get(), SoundSource.NEUTRAL, 0.6f, 1.1f);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 0.8, v.getZ(), 5, 0.7, 0.4, 0.7, 0);
        Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.mallet.mended", name, Math.round(100 * v.getHealth() / v.getMaxHealth()));
    }

    // ---- in another town's way --------------------------------------------------------------------------------

    /**
     * One second of a vehicle on this land: one that stands empty on another town's pad or in its gate for long enough is towed home, and so is a
     * player's own anywhere on somebody else's land while its owner isn't by. Nobody can break it, so nobody has to live with it.
     */
    static void inTheWay(ServerLevel level, VehicleEntity v, Optional<Claimant> land) {
        UUID other = land.filter(o -> v.keeper() != null && Claimant.SETTLEMENT.equals(o.kind()) && !Owners.land(level.getServer(), v.keeper(), o)).map(Claimant::id).orElse(null);
        boolean left = v.owner() != null && land.filter(o -> foreign(level.getServer(), v.owner(), o)).isPresent() && !by(level, v);
        if (other == null && !left || !v.getPassengers().isEmpty() || v.trip() != null || v.refitting() || KnockOuts.fighting(level, v)) {
            v.inTheWay = 0;
            return;
        }
        // The place is looked at when it stops there and again before it goes.
        if (v.inTheWay == 0 || v.inTheWay >= WreckRules.IN_THE_WAY) {
            if (v.wentLately() > 0.05 || !left && !blocks(level, v, other)) {
                v.inTheWay = 0;
                return;
            }
            if (v.inTheWay >= WreckRules.IN_THE_WAY) {
                v.inTheWay = 0;
                if (v.owner() == null || Owners.free(level.getServer(), v.owner(), v.home().orElse(null))) KnockOuts.tow(level, v, "civ.vehicles.guard.towed");
                else offLand(level, v);
                return;
            }
        }
        v.inTheWay++;
    }

    /** Whether land is some other player's, team's or town's, on which this one is a stranger. */
    private static boolean foreign(MinecraftServer server, UUID owner, Claimant land) {
        if (!Claimant.PLAYER.equals(land.kind()) && !Claimant.TEAM.equals(land.kind()) && !Claimant.SETTLEMENT.equals(land.kind())) return false;
        Relation r = Claims.relation(server, owner, land);
        return r != Relation.MEMBER && r != Relation.ALLY;
    }

    private static boolean by(ServerLevel level, VehicleEntity v) {
        return level.getPlayerByUUID(v.owner()) instanceof ServerPlayer p && p.distanceToSqr(v) < VISITS * VISITS;
    }

    /** Takes a vehicle with no home to go to off somebody's land, to the nearest ground that isn't a stranger's. */
    private static void offLand(ServerLevel level, VehicleEntity v) {
        for (int r = 16; r <= OFF_LAND; r += 16)
            for (int i = 0; i < 8; i++) {
                int x = v.getBlockX() + (int) Math.round(r * Math.cos(i * Math.PI / 4)), z = v.getBlockZ() + (int) Math.round(r * Math.sin(i * Math.PI / 4));
                level.getChunk(x >> 4, z >> 4);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos at = new BlockPos(x, y, z);
                if (y <= level.getMinBuildHeight() || Claims.ownerAt(level.getServer(), level.dimension(), at).filter(o -> foreign(level.getServer(), v.owner(), o)).isPresent()
                        || !level.getFluidState(at.below()).isEmpty() && v.design().chassis().domain != dev.primordia.core.civ.vehicle.VehiclePart.Domain.SEA) continue;
                Pads.move(level, v, new Vec3(x + 0.5, y, z + 0.5));
                Owners.tell(level.getServer(), v.owner(), "civ.vehicles.own.moved", v.design().name(), x, z);
                return;
            }
    }

    private static boolean blocks(ServerLevel level, VehicleEntity v, @Nullable UUID other) {
        if (other == null) return false;
        int far = dev.primordia.core.civ.vehicle.VehiclePad.LONG + 1;
        boolean pad = BlockPos.findClosestMatch(v.blockPosition(), far, 3, b -> level.isLoaded(b) && level.getBlockState(b).is(Vehicles.WORKSHOP.get())
                && Pads.of(level, b).holds(v.getX(), v.getY(), v.getZ())).isPresent();
        return pad || TownSavedData.get(level.getServer()).get(other).filter(t -> TownWallLayer.inGate(level.getServer(), level, t, v.getBoundingBox())).isPresent();
    }
}
