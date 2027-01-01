package dev.primordia.neoforge.remains;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

import java.util.Optional;

/**
 * What a look meets of Remains. Its box goes round the whole body as it lies, so that the game asks about it; whether the look
 * then touches the body itself is {@link #clip} (HeadHitMixin). The Remains' own box is only what they rest on the ground with.
 */
public final class RemainsTouch extends PartEntity<RemainsEntity> {
    RemainsTouch(RemainsEntity body) { super(body); }

    /** Puts it where the body is now. */
    void follow() {
        RemainsEntity r = getParent();
        xo = xOld = getX();
        yo = yOld = getY();
        zo = zOld = getZ();
        setPos(r.position());
    }

    @Override
    protected AABB makeBoundingBox() {
        RemainsEntity r = getParent();
        return r == null ? super.makeBoundingBox() : r.seenBox();
    }

    /** Where a look first meets the body. */
    public Optional<Vec3> clip(Vec3 from, Vec3 to) { return getParent().meets(from, to); }

    @Override
    public boolean isPickable() { return getParent().isAlive(); }

    @Override
    public boolean isAttackable() { return false; }

    /** Shots fly on through the dead. */
    @Override
    public boolean canBeHitByProjectile() { return false; }

    @Override
    public InteractionResult interactAt(Player player, Vec3 at, InteractionHand hand) { return getParent().interactAt(player, at, hand); }

    @Override
    public boolean is(Entity e) { return this == e || getParent() == e; }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
