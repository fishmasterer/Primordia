package dev.primordia.neoforge.tribe;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * The Totem's lower half. Holds who placed it (the only one who may found here) and, once founded, the tribe id. The
 * tribe itself lives in {@link TribeSavedData}, so breaking the Totem never loses it.
 */
public class TotemBlockEntity extends BlockEntity {
    @Nullable private UUID placer;
    @Nullable private UUID tribe;

    public TotemBlockEntity(BlockPos pos, BlockState state) {
        super(Primordia.TOTEM_ENTITY.get(), pos, state);
    }

    public Optional<UUID> placer() { return Optional.ofNullable(placer); }

    public Optional<UUID> tribe() { return Optional.ofNullable(tribe); }

    public void setPlacer(UUID p) {
        placer = p;
        setChanged();
    }

    public void setTribe(@Nullable UUID t) {
        tribe = t;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (placer != null) tag.putUUID("Placer", placer);
        if (tribe != null) tag.putUUID("Tribe", tribe);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        placer = tag.hasUUID("Placer") ? tag.getUUID("Placer") : null;
        tribe = tag.hasUUID("Tribe") ? tag.getUUID("Tribe") : null;
    }
}
