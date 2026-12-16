package dev.primordia.neoforge.civ;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * The Town Hall's block entity: who placed it (the only one who may found here) and, once founded, the town's id. The
 * town itself lives in {@link TownSavedData}, so breaking the Hall never loses it.
 */
public class TownHallBlockEntity extends BlockEntity {
    @Nullable private UUID placer;
    @Nullable private UUID town;

    public TownHallBlockEntity(BlockPos pos, BlockState state) {
        super(Primordia.TOWN_HALL_ENTITY.get(), pos, state);
    }

    public Optional<UUID> placer() { return Optional.ofNullable(placer); }

    public Optional<UUID> town() { return Optional.ofNullable(town); }

    public void setPlacer(UUID p) {
        placer = p;
        setChanged();
    }

    public void setTown(@Nullable UUID t) {
        town = t;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (placer != null) tag.putUUID("Placer", placer);
        if (town != null) tag.putUUID("Town", town);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        placer = tag.hasUUID("Placer") ? tag.getUUID("Placer") : null;
        town = tag.hasUUID("Town") ? tag.getUUID("Town") : null;
    }
}
