package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.Rooms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * Where someone sits on a Ship Bench: unseen, there for as long as they sit, and never saved. It goes once they get up or the bench
 * is no longer there.
 */
public final class Perch extends Entity {
    /** How high the pad of a bench is. */
    private static final double PAD = 7 / 16.0;

    public static final DeferredHolder<EntityType<?>, EntityType<Perch>> PERCH = Voyage.ENTITIES.register("ship_perch",
            () -> EntityType.Builder.<Perch>of(Perch::new, MobCategory.MISC).sized(0.1f, 0.1f).clientTrackingRange(4).updateInterval(20).fireImmune().noSave().noSummon().build("ship_perch"));

    public Perch(EntityType<? extends Perch> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    static void register() {
        // Loads this class, so the entity is registered with the rest.
    }

    /** Sits a player down on the bench here, looking away from the wall. False if someone has it, or they already sit. */
    static boolean sit(ServerPlayer p, BlockPos at, Direction away) {
        ServerLevel level = p.serverLevel();
        if (p.isPassenger() || p.isSpectator() || !level.getEntitiesOfClass(Perch.class, new AABB(at)).isEmpty()) return false;
        Perch s = new Perch(PERCH.get(), level);
        s.moveTo(at.getX() + 0.5 + away.getStepX() * 0.05, at.getY() + PAD, at.getZ() + 0.5 + away.getStepZ() * 0.05, away.toYRot(), 0);
        level.addFreshEntity(s);
        if (p.startRiding(s, true)) return true;
        s.discard();
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && (getPassengers().isEmpty() || Interiors.pieceAt(level().getServer(), blockPosition()) != Rooms.Piece.COUCH)) {
            ejectPassengers();
            discard();
        }
    }

    /** They get up onto the floor before the bench, or onto the bench if something stands there. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity who) {
        Direction away = Direction.fromYRot(getYRot());
        BlockPos before = blockPosition().relative(away);
        Vec3 floor = Vec3.atBottomCenterOf(before);
        return level().noCollision(who, who.getDimensions(who.getPose()).makeBoundingBox(floor)) ? floor : new Vec3(getX(), getY(), getZ());
    }

    @Override
    protected boolean canAddPassenger(Entity e) {
        return getPassengers().isEmpty();
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {}
}
