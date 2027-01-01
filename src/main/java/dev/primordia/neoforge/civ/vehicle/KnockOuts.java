package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.war.EngineRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.PlayerSieges;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * A town's vehicle beaten in a siege or a raid is knocked out, not lost (boss fight design, "Vehicle sieges"): it lies
 * where it fell, is towed home when the fighting there is over, and is mended at a Vehicle Workshop for a quarter of
 * its cost. Anywhere else a beaten vehicle is a wreck.
 */
public final class KnockOuts {
    private KnockOuts() {}

    /** Whether a vehicle beaten here is only knocked out: its town is in a siege, a raid or a siege between towns here. */
    static boolean spared(ServerLevel level, VehicleEntity v) {
        return v.sortie() != null || v.town() != null && in(level.getServer(), level, v.town(), v.position(), false);
    }

    /** Whether a vehicle is in the middle of a fight of its town's, or of the town its owner lives in. */
    static boolean fighting(ServerLevel level, VehicleEntity v) {
        return embattled(level, v, true);
    }

    /** Whether a siege or a raid of its town, or of the town its owner lives in, is on where it is; with {@code now}, one that is being fought. */
    static boolean embattled(ServerLevel level, VehicleEntity v, boolean now) {
        UUID side = v.keeper() == null ? null : Owners.side(level.getServer(), v.keeper());
        return side != null && in(level.getServer(), level, side, v.position(), now);
    }

    private static boolean in(MinecraftServer server, ServerLevel level, UUID town, Vec3 at, boolean fighting) {
        return Sieges.around(server, town, level, at, fighting) || TownRaids.around(server, town, level, at) || PlayerSieges.around(server, town, level, at);
    }

    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Set<UUID>> AT_HOME = dev.primordia.neoforge.util.ServerScoped.of(java.util.HashSet::new); // memory-only: after a restart mending one costs what it does elsewhere

    /** Whether a vehicle stands on its own town's land. */
    private static boolean onOwnLand(ServerLevel level, VehicleEntity v) {
        return v.town() != null && dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), v.blockPosition()).filter(o -> Owners.land(level.getServer(), v.town(), o)).isPresent();
    }

    /** The War Banner fell with a vehicle knocked out at the city's wall: it is lost there, and half its parts lie on the ground for its town to fetch. */
    public static void lost(ServerLevel level, VehicleEntity v) {
        Vehicles.wrecked(level, v, level.damageSources().generic());
        v.discard();
    }

    static void knockOut(ServerLevel level, VehicleEntity v) {
        if (onOwnLand(level, v)) AT_HOME.get().add(v.getUUID());
        v.setHealth(1);
        dev.primordia.neoforge.civ.war.Machines.thrown(level, v);
        if (!v.aloft()) { // from the air they ride it down
            Riders.escape(level, v);
            v.ejectPassengers();
        }
        v.setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE, null);
        v.setDeltaMovement(Vec3.ZERO);
        v.setKnockedOut(true);
        level.playSound(null, v.blockPosition(), PrimordiaSounds.VEHICLE_WRECK.get(), SoundSource.NEUTRAL, 1f, 0.9f);
        level.sendParticles(ParticleTypes.CLOUD, v.getX(), v.getY() + 0.5, v.getZ(), 20, 0.8, 0.4, 0.8, 0.02);
        tell(level.getServer(), v, "civ.vehicles.knocked_out");
    }

    /** Whoever climbed on it has wrecked its wheels: it is knocked out wherever it stands. */
    public static void boarded(ServerLevel level, VehicleEntity v) {
        if (!v.knockedOut() && !v.isInvulnerable()) knockOut(level, v);
    }

    /** One second of lying there: smoke, and the tow home once nobody fights here any more. */
    static void lying(ServerLevel level, VehicleEntity v) {
        if (!v.aloft() && v.isVehicle()) v.ejectPassengers();
        level.sendParticles(ParticleTypes.SMOKE, v.getX(), v.getY() + 0.8, v.getZ(), 4, 0.4, 0.2, 0.4, 0.01);
        // One beaten as it defended its own town is up again after the fight, and mends there for nothing.
        if (AT_HOME.get().contains(v.getUUID()) && level.getGameTime() - v.knockedAt() >= EngineRules.TOW_AFTER && !in(level.getServer(), level, v.town(), v.position(), true)) {
            AT_HOME.get().remove(v.getUUID());
            v.setKnockedOut(false);
            tell(level.getServer(), v, "civ.vehicles.up_again");
            return;
        }
        if (v.town() == null || level.getGameTime() - v.knockedAt() < EngineRules.TOW_AFTER || v.aloft() || atHome(level, v)
                || in(level.getServer(), level, v.town(), v.position(), true)) return;
        tow(level, v);
    }

    /** Where it belongs: the Workshop it was built at, or its town's Hall. */
    static Optional<GlobalPos> home(MinecraftServer server, VehicleEntity v) {
        if (v.home().isPresent()) return v.home();
        return (v.town() == null ? Optional.<Town>empty() : TownSavedData.get(server).get(v.town())).map(Town::hall).map(h -> GlobalPos.of(
                ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(h.dim())), new BlockPos(h.x(), h.y(), h.z())));
    }

    private static boolean atHome(ServerLevel level, VehicleEntity v) {
        return home(level.getServer(), v).map(h -> h.dimension().equals(level.dimension())
                && h.pos().closerToCenterThan(v.position(), VehicleRules.REFIT_RANGE)).orElse(true);
    }

    static void tow(ServerLevel level, VehicleEntity v) {
        tow(level, v, "civ.vehicles.towed_home");
    }

    /** Takes a vehicle back to where it belongs, on to its pad or beside that if it is taken, and tells its town so in these words. */
    static void tow(ServerLevel level, VehicleEntity v, String says) {
        GlobalPos home = home(level.getServer(), v).orElse(null);
        ServerLevel to = home == null ? null : level.getServer().getLevel(home.dimension());
        if (to == null) return;
        to.getChunk(home.pos());
        if (Pads.park(to, home.pos(), v)) {
            tell(level.getServer(), v, says);
            return;
        }
        int x, z;
        if (to.getBlockState(home.pos()).getBlock() instanceof VehicleWorkshopBlock) { // to either side of the pad
            var c = Pads.beside(Pads.of(to, home.pos()), v);
            x = c.x();
            z = c.z();
        } else { // round the Hall, each vehicle on its own side of it
            double a = Math.floorMod(v.getUUID().hashCode(), 8) * Math.PI / 4;
            x = home.pos().getX() + (int) Math.round(Math.cos(a) * 4);
            z = home.pos().getZ() + (int) Math.round(Math.sin(a) * 4);
        }
        to.getChunk(x >> 4, z >> 4);
        int y = to.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (Math.abs(y - home.pos().getY()) > 4) { // a roof or a pit: beside the Workshop itself instead
            x = home.pos().getX();
            z = home.pos().getZ();
            y = home.pos().getY() + 1;
        }
        tell(level.getServer(), v, says);
        Pads.move(to, v, new Vec3(x + 0.5, y, z + 0.5));
    }

    /** Using a knocked-out vehicle: near a Vehicle Workshop it is winched on to the pad, and a quarter of its cost starts the mending; else it says so. */
    public static boolean repair(ServerPlayer p, VehicleEntity v) {
        ServerLevel level = p.serverLevel();
        Map<String, Integer> cost = EngineRules.repairCost(v.design());
        StringJoiner needs = new StringJoiner(", ");
        cost.forEach((k, n) -> needs.add(n + " " + Vehicles.itemWords(k)));
        Optional<BlockPos> workshop = BlockPos.findClosestMatch(v.blockPosition(), VehicleRules.REFIT_RANGE, VehicleRules.REFIT_RANGE,
                b -> level.isLoaded(b) && level.getBlockState(b).is(Vehicles.WORKSHOP.get()));
        if (workshop.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.knocked_out_mend_at_workshop", VehicleRules.REFIT_RANGE);
            return false;
        }
        boolean busy = level.getBlockEntity(workshop.get()) instanceof VehicleWorkshopBlockEntity be && be.building().isPresent();
        var blocked = busy ? Optional.of(Notify.text("civ.vehicles.pad.building")) : Pads.blocked(level, workshop.get(), v);
        if (blocked.isPresent()) {
            Notify.bar(p, Notify.Tone.HINT, "civ.vehicles.pad.not_mended", blocked.get());
            return false;
        }
        if (Pads.pay(p, workshop.get(), v.town() == null ? new UUID(0, 0) : v.town(), cost).isPresent()) {
            Notify.bar(p, Notify.Tone.HINT, "civ.vehicles.mending_takes", needs.toString());
            return false;
        }
        Pads.park(level, workshop.get(), v);
        v.setHome(workshop.get());
        int ticks = EngineRules.vehicleRepairTicks(v.design());
        v.startRefit(v.design(), level.getGameTime() + ticks);
        Notify.bar(p, Notify.Tone.NEWS, "civ.vehicles.mending", v.design().name(), ticks / 20);
        level.playSound(null, workshop.get(), PrimordiaSounds.VEHICLE_REFIT.get(), SoundSource.BLOCKS, 1f, 1f);
        return true;
    }

    private static void tell(MinecraftServer server, VehicleEntity v, String key) {
        if (v.keeper() != null) Notify.chatAll(server, Owners.people(server, v.keeper()), Notify.Tone.NEWS, key, v.design().name());
    }

    /**
     * One second of a damaged vehicle on its town's land, in a city the town holds or by its own Workshop: it mends, as Spore's do in
     * their city, once it hasn't been struck for a while and while nobody fights there.
     */
    static void mend(ServerLevel level, VehicleEntity v, Optional<Claimant> land) {
        if (v.keeper() == null || v.getHealth() >= v.getMaxHealth() || !PrimordiaConfig.get(PrimordiaConfig.VEHICLE_MENDING)
                || level.getGameTime() - v.struckAt() < EngineRules.MEND_AFTER * 20L) return;
        MinecraftServer server = level.getServer();
        boolean ours = land.filter(o -> Owners.land(server, v.keeper(), o)
                || v.town() != null && Claimant.CITY.equals(o.kind()) && RivalCities.holder(server, o.id()).filter(v.town()::equals).isPresent()).isPresent();
        if (!ours && !atHome(level, v) || fighting(level, v)) return;
        v.setHealth(EngineRules.mended(v.getHealth(), v.getMaxHealth()));
        if (v.getHealth() >= v.getMaxHealth()) level.playSound(null, v.blockPosition(), PrimordiaSounds.VEHICLE_REFIT.get(), SoundSource.NEUTRAL, 0.6f, 1.2f);
        else if (Ticks.every(v, 100)) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 0.8, v.getZ(), 3, 0.7, 0.4, 0.7, 0);
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static void forTestsKnockOut(VehicleEntity v) {
        v.setKnockedOut(true);
    }

    public static void forTestsMend(ServerLevel level, VehicleEntity v) {
        mend(level, v, dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), v.blockPosition()));
    }

    public static void forTestsTow(ServerLevel level, VehicleEntity v) {
        tow(level, v);
    }
}
