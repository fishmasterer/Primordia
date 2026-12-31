package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.vehicle.FleetRules;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.civ.vehicle.VehicleStages;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * The vehicle a Workshop is building: its design, the town and builder, and the game tick it is done. What goes up on the pad is only
 * drawn, from the design and the stage it is at, which is all that players' games are told.
 */
public class VehicleWorkshopBlockEntity extends BlockEntity {
    @Nullable private VehicleDesign building;
    /** The town it is for, or at a Field Workshop the player whose own it will be; and who had it built. */
    @Nullable private UUID town, builder;
    /** The saved design it is, and the lost vehicle it is to be again. */
    @Nullable private UUID saved, again;
    private long doneAt;
    /** The money the build took, and the player whose purse it was from, or null for the town's fund. */
    private int paid;
    @Nullable private UUID payer;
    /** Begun before Workshops had pads: it is set down as they were then. */
    private boolean padless;
    /** The town whose builders make the pad level, until they are done. */
    @Nullable private UUID clearing;
    /** The stage of the build ({@link VehicleStages}), 0 for none, and whether its builder was told that the pad is taken. */
    private int stage;
    private boolean told;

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
        paid = 0;
        payer = null;
        padless = told = false;
        stage = VehicleStages.FRAME;
        show();
    }

    /** The stage the build is at, or 0. */
    public int stage() {
        return building == null ? 0 : Math.max(VehicleStages.FRAME, stage);
    }

    /** Whether the town's builders are still at work on the pad. */
    public boolean clearing() {
        return clearing != null;
    }

    /** Sets the builders of the player's town to work on the pad, if it is on their land. */
    void clearFor(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        if (Pads.survey(level, Pads.of(level, getBlockPos())).water()) return;
        Vehicles.buildsHere(p, level, getBlockPos()).ifPresent(t -> clearing = t.id());
        setChanged();
    }

    private void show() {
        setChanged();
        if (level != null) level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 2);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        if (building != null) tag.putString("Building", building.encode());
        tag.putInt("Stage", stage()); // always something in it: an empty tag is not read
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Notes which saved design is being built, and which lost vehicle it is to be again, if it is one. */
    void of(@Nullable UUID saved, @Nullable UUID again) {
        this.saved = saved;
        this.again = again;
        setChanged();
    }

    /** Notes the money it took, and from whose purse, or null for the town's fund. */
    void paid(int money, @Nullable UUID purse) {
        paid = money;
        payer = purse;
        setChanged();
    }

    /** Gives back the money of a build that comes to nothing, to whoever paid it. */
    void refund(net.minecraft.server.MinecraftServer server) {
        if (building == null || paid <= 0) return;
        if (payer != null) dev.primordia.neoforge.money.Money.earn(server, payer, paid, dev.primordia.core.money.MoneyRules.SOLD);
        else if (town != null) dev.primordia.neoforge.money.Money.earnFund(server, town, paid, dev.primordia.core.money.MoneyRules.SOLD);
        paid = 0;
    }

    /** Finishes the build now (tests and ops). */
    public void finishNow(long now) {
        if (building != null) doneAt = now;
    }

    /** What a build that comes to nothing gives back: all that it cost, or for a town the least it can have cost. */
    java.util.List<net.minecraft.world.item.ItemStack> unbuilt() {
        if (building == null) return java.util.List.of();
        boolean own = getBlockState().is(Vehicles.FIELD_WORKSHOP.get());
        var out = Vehicles.stacks(FleetRules.cost(building, own ? java.util.Set.of() : java.util.Set.of(FleetRules.purpose(building))));
        building = null;
        return out;
    }

    void serverTick(ServerLevel level) {
        if (clearing != null && level.getGameTime() % 5 == 0) clear(level);
        if (building == null || level.getGameTime() % 10 != 0) return;
        if (level.getGameTime() < doneAt) {
            int now = VehicleStages.at(doneAt - level.getGameTime(), VehicleRules.stats(building).buildTicks());
            if (now == stage) return;
            stage = now;
            show();
            level.playSound(null, getBlockPos(), PrimordiaSounds.VEHICLE_REFIT.get(), SoundSource.BLOCKS, 0.6f, 0.9f + 0.1f * now);
            return;
        }
        if (!padless) {
            // Never set down anywhere else: it waits until the pad is free.
            Optional<MutableComponent> no = Pads.blocked(level, getBlockPos(), null);
            if (no.isPresent()) {
                ServerPlayer p = builder == null ? null : level.getServer().getPlayerList().getPlayer(builder);
                if (!told && p != null) Notify.news(p, Notify.Tone.NOTE, "civ.vehicles.pad.waits", building.name(), no.get());
                told = true;
                return;
            }
        }
        VehicleDesign d = building;
        UUID t = town, b = builder, s = saved, a = again;
        building = null;
        town = builder = saved = again = null;
        stage = 0;
        show();
        Vehicles.finish(level, getBlockPos(), d, t, b, s, a, !padless);
    }

    private void clear(ServerLevel level) {
        Optional<Town> t = TownSavedData.get(level.getServer()).get(clearing);
        if (t.isPresent() && Pads.clearNext(level, Pads.of(level, getBlockPos()), t.get())) return;
        clearing = null;
        setChanged();
        Vehicles.cleared(level, getBlockPos());
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (clearing != null) tag.putUUID("Clearing", clearing);
        if (building == null) return;
        tag.putString("Building", building.encode());
        if (town != null) tag.putUUID("Town", town);
        if (builder != null) tag.putUUID("Builder", builder);
        tag.putLong("DoneAt", doneAt);
        if (!padless) tag.putBoolean("Pad", true);
        if (saved != null) tag.putUUID("Saved", saved);
        if (again != null) tag.putUUID("Again", again);
        if (paid > 0) tag.putInt("Paid", paid); // one begun before vehicles cost money has none, and gives none back
        if (payer != null) tag.putUUID("Payer", payer);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        building = VehicleDesign.decode(tag.getString("Building")).orElse(null);
        town = tag.hasUUID("Town") ? tag.getUUID("Town") : null;
        builder = tag.hasUUID("Builder") ? tag.getUUID("Builder") : null;
        doneAt = tag.getLong("DoneAt");
        padless = building != null && !tag.getBoolean("Pad");
        clearing = tag.hasUUID("Clearing") ? tag.getUUID("Clearing") : null;
        stage = tag.getInt("Stage");
        saved = tag.hasUUID("Saved") ? tag.getUUID("Saved") : null;
        again = tag.hasUUID("Again") ? tag.getUUID("Again") : null;
        paid = tag.getInt("Paid");
        payer = tag.hasUUID("Payer") ? tag.getUUID("Payer") : null;
    }
}
