package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.ShipBody;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import javax.annotation.Nullable;

/**
 * One of the boxes a ship is hit and clicked by ({@link ShipBody}), as the Ender Dragon's. Every ship has as many as the
 * biggest needs, because the game counts them once, when the ship joins the world; those a ship has no use for are empty.
 */
public final class ShipHitBox extends PartEntity<ShipEntity> {
    private static final EntityDimensions NONE = EntityDimensions.fixed(0, 0);

    private EntityDimensions size = NONE;
    private Vec3 at = Vec3.ZERO;

    ShipHitBox(ShipEntity ship) {
        super(ship);
        refreshDimensions();
    }

    /** Which part of the ship this is now, or null for none. */
    void fit(@Nullable ShipBody.Part p) {
        size = p == null ? NONE : EntityDimensions.fixed(p.width(), p.high());
        at = p == null ? Vec3.ZERO : new Vec3(p.x(), p.y(), p.z());
        refreshDimensions();
    }

    /** Puts it where the ship has it now. */
    void follow() {
        Vec3 to = getParent().position().add(at.yRot(-getParent().getYRot() * net.minecraft.util.Mth.DEG_TO_RAD));
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        setPos(to);
    }

    public boolean used() {
        return size != NONE;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return size == null ? NONE : size;
    }

    @Override
    public boolean isPickable() {
        return used() && getParent().isAlive();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return used() && getParent().hurt(source, amount);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        return getParent().interact(player, hand);
    }

    /** A click on the bay door goes inside instead of to a seat. */
    @Override
    public InteractionResult interactAt(Player player, Vec3 at, InteractionHand hand) {
        return getParent().onDoor(player, position().add(at)) ? getParent().useDoor(player) : InteractionResult.PASS;
    }

    /** The crew's own arrows and crosshair pass through the ship they sit in. */
    @Override
    public Entity getRootVehicle() {
        return getParent().getRootVehicle();
    }

    @Override
    public boolean is(Entity e) {
        return this == e || getParent() == e;
    }

    @Nullable
    @Override
    public ItemStack getPickResult() {
        return getParent().getPickResult();
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
