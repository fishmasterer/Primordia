package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.vehicle.Mount;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.war.HarbourRules;
import dev.primordia.core.civ.war.HarbourRules.Harbour;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SortieRules;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The harbour of a besieged city on the water ({@link HarbourRules}): its chain, its patrol skiffs and landing at its docks. */
public final class Harbours {
    private Harbours() {}

    public static final DeferredHolder<EntityType<?>, EntityType<HarbourChainEntity>> CHAIN = CityEngines.ENTITIES.register("harbour_chain",
            () -> EntityType.Builder.<HarbourChainEntity>of(HarbourChainEntity::new, MobCategory.MISC)
                    .sized(1.0f, 1.0f).clientTrackingRange(8).updateInterval(20).fireImmune().noSave().build("harbour_chain"));

    static void register() {} // loads the class, so its entity is registered with the engines'

    // ---- the lie of the land -----------------------------------------------------------------------------------

    /** Looks once at the water round the city, when all of it is loaded. What it finds holds for the whole siege. */
    static void look(ServerLevel level, Sieges.Siege s, Sieges.Geo g) {
        if (s.surveyed || !g.walled() || g.oneGate()) return; // a castle has no harbour, and a big city bars its quay
        int half = g.ring() + HarbourRules.REACH + HarbourRules.DEEP;
        if (!dev.primordia.neoforge.civ.rival.RivalCityWorld.loaded(level, g.x(), g.z(), half)) return;
        s.surveyed = true;
        s.harbour = HarbourRules.find((gate, out, along) -> {
            BlockPos at = cell(g, gate, out, along);
            return level.getFluidState(CityGuards.ground(level, Vec3.atCenterOf(at)).below()).is(FluidTags.WATER);
        }).orElse(null);
        Sieges.Data.get(level.getServer()).setDirty();
    }

    /** The column {@code out} from a gate and {@code along} its wall. */
    static BlockPos cell(Sieges.Geo g, SiegeRules.Gate gate, int out, int along) {
        int[] o = gate.face(g.ring(), out);
        return new BlockPos(g.x() + o[0] + (gate.dx == 0 ? along : 0), g.y(), g.z() + o[1] + (gate.dz == 0 ? along : 0));
    }

    // ---- the chain ---------------------------------------------------------------------------------------------

    /** Keeps the chain up while the harbour's gate is shut, and takes it away once it is open. */
    static void chain(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n) {
        if (s.harbour == null || s.open(s.harbour.gate())) {
            if (!n.chain.isEmpty()) {
                BlockPos mid = s.harbour == null ? g.hall() : cell(g, s.harbour.gate(), s.harbour.quay() + HarbourRules.CHAIN_OUT, 0);
                level.playSound(null, mid.getX(), g.y(), mid.getZ(), net.minecraft.sounds.SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 3, 0.6f);
            }
            drop(level, n);
            return;
        }
        if (!n.chain.isEmpty()) return;
        Harbour h = s.harbour;
        for (int a = -HarbourRules.CHAIN_HALF; a <= HarbourRules.CHAIN_HALF; a++) {
            BlockPos at = CityGuards.ground(level, Vec3.atCenterOf(cell(g, h.gate(), h.quay() + HarbourRules.CHAIN_OUT, a)));
            if (!level.getFluidState(at.below()).is(FluidTags.WATER)) continue; // it ends where the shore does
            HarbourChainEntity e = CHAIN.get().create(level);
            if (e == null) continue;
            e.moveTo(at.getX() + 0.5, at.getY() - 0.6, at.getZ() + 0.5, h.gate().dx == 0 ? 0 : 90, 0);
            level.addFreshEntity(e);
            n.chain.add(e.getUUID());
        }
    }

    static void drop(ServerLevel level, Sieges.Night n) {
        for (UUID id : n.chain) if (level.getEntity(id) instanceof HarbourChainEntity e) e.discard();
        n.chain.clear();
    }

    /** The harbour gate of a city whose chain a boat lies against, if it is still up. */
    public static Optional<BlockPos> chainTouched(ServerLevel level, RivalCity c, AABB box) {
        Sieges.Siege s = Sieges.on(level.getServer(), c.id()).orElse(null);
        if (s == null || !s.fighting() || s.harbour == null || s.open(s.harbour.gate())) return Optional.empty();
        Sieges.Geo g = Sieges.Geo.of(level.getServer(), c);
        double cx = g.x() + 0.5, cz = g.z() + 0.5;
        return s.harbour.atChain(box.minX - cx, box.minZ - cz, box.maxX - cx, box.maxZ - cz, g.ring(), dev.primordia.core.civ.vehicle.SiegeHooks.RAM_REACH)
                ? Optional.of(BlockPos.containing(g.face(s.harbour.gate(), 1))) : Optional.empty();
    }

    // ---- the patrol --------------------------------------------------------------------------------------------

    private static VehicleDesign skiff() {
        return new VehicleDesign("Patrol skiff", VehiclePart.SKIFF, List.of(new VehicleDesign.Fitted(VehiclePart.OARS, Mount.SIDES),
                new VehicleDesign.Fitted(VehiclePart.IRON_PLATING, Mount.FRONT)), VehicleLooks.DEFAULT);
    }

    /** One second of the patrol: once a night it rows out against the besiegers' boats, and runs into them. */
    static void patrol(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, long now) {
        Harbour h = s.harbour;
        if (h == null || n.patrolDone && n.patrol.isEmpty()) return;
        List<VehicleEntity> boats = new ArrayList<>();
        for (Entity e : level.getEntities(Vehicles.VEHICLE.get(), g.area().inflate(HarbourRules.WATERS), v -> t.id().equals(v.town()) && !v.knockedOut()
                && v.design().chassis().domain == VehiclePart.Domain.SEA && h.waters(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5, g.ring()))) boats.add((VehicleEntity) e);
        if (!n.patrolDone) {
            if (!boats.isEmpty()) send(level, s, c, t, g, n);
            return;
        }
        for (UUID id : n.patrol.keySet()) {
            if (!(level.getEntity(id) instanceof VehicleEntity skiff)) continue;
            for (var e : List.copyOf(skiff.getPassengers())) if (e instanceof CreatureEntity x && x.isDowned()) x.stopRiding();
            Optional<VehicleEntity> foe = boats.stream().min(Comparator.comparingDouble(v -> v.distanceToSqr(skiff)));
            if (skiff.knockedOut() || skiff.getPassengers().isEmpty() || foe.isEmpty()) {
                skiff.driveAt(null);
                continue;
            }
            skiff.driveAt(foe.get().position());
            if (now < n.patrol.get(id) || !skiff.getBoundingBox().inflate(SortieRules.STRIKE_REACH).intersects(foe.get().getBoundingBox())) continue;
            n.patrol.put(id, now + SortieRules.STRIKE_TICKS);
            foe.get().hurt(level.damageSources().mobAttack((LivingEntity) skiff.getPassengers().get(0)), (float) HarbourRules.STRIKE);
            level.playSound(null, foe.get().blockPosition(), PrimordiaSounds.RAM_HIT.get(), SoundSource.HOSTILE, 1f, 1.3f);
        }
    }

    private static void send(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n) {
        List<CreatureEntity> crew = CityGuards.spare(level, n, HarbourRules.SKIFFS);
        if (crew.isEmpty()) return;
        Harbour h = s.harbour;
        for (int i = 0; i < crew.size(); i++) {
            BlockPos at = CityGuards.ground(level, Vec3.atCenterOf(cell(g, h.gate(), h.quay() + 1, i == 0 ? -3 : 3)));
            VehicleEntity skiff = Vehicles.spawn(level, at, skiff(), null, dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(h.gate().dx, h.gate().dz));
            if (skiff == null) continue;
            skiff.sendOut(s.city);
            n.patrol.put(skiff.getUUID(), 0L);
            crew.get(i).teleportTo(skiff.getX(), skiff.getY(), skiff.getZ());
            crew.get(i).startRiding(skiff, true);
        }
        if (n.patrol.isEmpty()) return;
        n.patrolDone = true;
        Sieges.tell(level.getServer(), t, Notify.text("civ.sieges.patrol", c.name()).withStyle(ChatFormatting.RED));
    }

    /** The night is over: the skiffs and the chain go. */
    static void end(ServerLevel level, Sieges.Night n) {
        standAside(level, n);
        drop(level, n);
    }

    /** The patrol skiffs go back in; the chain stays. */
    static void standAside(ServerLevel level, Sieges.Night n) {
        for (UUID id : n.patrol.keySet()) if (level.getEntity(id) instanceof VehicleEntity v) {
            v.ejectPassengers();
            v.discard();
        }
        n.patrol.clear();
    }

    // ---- landing -----------------------------------------------------------------------------------------------

    /**
     * Where someone getting off a barge at the docks steps ashore, if it is a besieger's at the harbour. When a player
     * gets off, the companions aboard follow.
     */
    public static Optional<Vec3> landing(ServerLevel level, VehicleEntity v, LivingEntity who) {
        if (v.design().chassis() != VehiclePart.BARGE || v.knockedOut()) return Optional.empty();
        for (Sieges.Siege s : Sieges.Data.get(level.getServer()).all()) {
            if (s.harbour == null || !s.town.equals(v.town()) || !Sieges.ground(level.getServer(), s, v)) continue;
            RivalCity c = RivalCityData.get(level.getServer()).get(s.city).orElse(null);
            if (c == null) continue;
            Sieges.Geo g = Sieges.Geo.of(level.getServer(), c);
            if (!s.harbour.lands(v.getX() - g.x() - 0.5, v.getZ() - g.z() - 0.5, g.ring()) || !Sieges.inParty(level, v)) return Optional.empty();
            if (who instanceof Player) level.getServer().execute(() -> {
                for (Entity e : List.copyOf(v.getPassengers())) if (!(e instanceof Player)) e.stopRiding();
            });
            int side = Math.floorMod(who.getId(), 2 * HarbourRules.LANE - 1) - HarbourRules.LANE + 1;
            return Optional.of(Vec3.atBottomCenterOf(CityGuards.ground(level, Vec3.atCenterOf(cell(g, s.harbour.gate(), s.harbour.docks(), side)))));
        }
        return Optional.empty();
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static Optional<Harbour> forTestsHarbour(ServerLevel level, UUID city) {
        return Sieges.on(level.getServer(), city).map(s -> s.harbour);
    }

    public static int forTestsChain(ServerLevel level, UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null ? 0 : (int) n.chain.stream().filter(id -> level.getEntity(id) != null).count();
    }

    public static List<VehicleEntity> forTestsPatrol(ServerLevel level, UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null ? List.of() : n.patrol.keySet().stream().map(level::getEntity).filter(e -> e instanceof VehicleEntity).map(e -> (VehicleEntity) e).toList();
    }
}
