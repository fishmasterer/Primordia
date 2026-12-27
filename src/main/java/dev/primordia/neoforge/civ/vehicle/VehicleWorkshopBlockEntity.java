package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/** The vehicle a Workshop is building: its design, the town and builder, and the game tick it is done. */
public class VehicleWorkshopBlockEntity extends BlockEntity {
    @Nullable private VehicleDesign building;
    @Nullable private UUID town, builder;
    /** The saved design it is, and the lost vehicle it is to be again. */
    @Nullable private UUID saved, again;
    private long doneAt;

    public VehicleWorkshopBlockEntity(BlockPos pos, BlockState state) {
        super(Vehicles.WORKSHOP_ENTITY.get(), pos, state);
    }

    public Optional<VehicleDesign> building() {
        return Optional.ofNullable(building);
    }

    /** Ticks left on the current build, 0 if idle. */
    public long remaining(long now) {
        return building == null ? 0 : Math.max(0, doneAt - now);
    }

    void start(VehicleDesign d, UUID town, UUID builder, long doneAt) {
        this.building = d;
        this.town = town;
        this.builder = builder;
        this.doneAt = doneAt;
        saved = again = null;
        setChanged();
    }

    /** Notes which saved design is being built, and which lost vehicle it is to be again, if it is one. */
    void of(@Nullable UUID saved, @Nullable UUID again) {
        this.saved = saved;
        this.again = again;
        setChanged();
    }

    /** Finishes the build now (tests and ops). */
    public void finishNow(long now) {
        if (building != null) doneAt = now;
    }

    void serverTick(ServerLevel level) {
        if (building == null || level.getGameTime() < doneAt || level.getGameTime() % 10 != 0) return;
        VehicleDesign d = building;
        UUID t = town, b = builder, s = saved, a = again;
        building = null;
        town = builder = saved = again = null;
        setChanged();
        Vehicles.finish(level, getBlockPos(), d, t, b, s, a);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (building == null) return;
        tag.putString("Building", building.encode());
        if (town != null) tag.putUUID("Town", town);
        if (builder != null) tag.putUUID("Builder", builder);
        tag.putLong("DoneAt", doneAt);
        if (saved != null) tag.putUUID("Saved", saved);
        if (again != null) tag.putUUID("Again", again);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        building = VehicleDesign.decode(tag.getString("Building")).orElse(null);
        town = tag.hasUUID("Town") ? tag.getUUID("Town") : null;
        builder = tag.hasUUID("Builder") ? tag.getUUID("Builder") : null;
        doneAt = tag.getLong("DoneAt");
        saved = tag.hasUUID("Saved") ? tag.getUUID("Saved") : null;
        again = tag.hasUUID("Again") ? tag.getUUID("Again") : null;
    }
}
