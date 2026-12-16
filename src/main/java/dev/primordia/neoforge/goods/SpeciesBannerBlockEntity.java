package dev.primordia.neoforge.goods;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** The banner's keeper, species name and the two colours the client tints the cloth with. */
public class SpeciesBannerBlockEntity extends BlockEntity {
    /** Tribe teal and bone, for a banner placed by someone with no creature yet. */
    public static final int DEFAULT_BASE = 0x36B3A4, DEFAULT_ACCENT = 0xE2505E;

    private final Keepers keepers = new Keepers();
    private String species = "";
    private int base = DEFAULT_BASE, accent = DEFAULT_ACCENT;

    public SpeciesBannerBlockEntity(BlockPos pos, BlockState state) {
        super(Goods.SPECIES_BANNER_ENTITY.get(), pos, state);
    }

    public Keepers keepers() { return keepers; }
    public int base() { return base; }
    public int accent() { return accent; }
    public String species() { return species; }

    /** Takes the placer's species name and creature colours. */
    public void raise(Player p) {
        keepers.set(p);
        dev.primordia.neoforge.form.Forms.genome(p).ifPresent(g -> {
            base = g.paint().base() & 0xFFFFFF;
            accent = g.paint().accent() & 0xFFFFFF;
        });
        if (p instanceof ServerPlayer sp) species = sp.getData(dev.primordia.neoforge.Primordia.FORM).speciesId()
                .flatMap(id -> dev.primordia.neoforge.species.SpeciesRegistry.get(sp.server).find(id))
                .map(dev.primordia.core.species.Species::name).orElse("");
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    public String describe() {
        return species.isEmpty() ? "Banner of " + keepers.name() + "." : "Banner of the " + species + ", raised by " + keepers.name() + ".";
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        keepers.save(tag);
        tag.putString("Species", species);
        tag.putInt("Base", base);
        tag.putInt("Accent", accent);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        keepers.load(tag);
        species = tag.getString("Species");
        if (tag.contains("Base")) base = tag.getInt("Base");
        if (tag.contains("Accent")) accent = tag.getInt("Accent");
        if (level != null && level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL_IMMEDIATE);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
