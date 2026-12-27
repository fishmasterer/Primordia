package dev.primordia.neoforge.breeding;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.breeding.BreedingRules;
import dev.primordia.core.companion.Order;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.UUID;

/** An incubating egg: what will hatch, who will raise it, and how far along it is. */
public class EggBlockEntity extends BlockEntity {
    /** Blocks within this range of the egg can keep it warm. */
    public static final int WARM_RANGE = 2;

    @Nullable private EggData data;
    @Nullable private UUID keeper;

    @Nullable public UUID keeper() { return keeper; }
    private int progress;
    private boolean warm;

    public EggBlockEntity(BlockPos pos, BlockState state) {
        super(Primordia.EGG_ENTITY.get(), pos, state);
    }

    @Nullable public EggData data() { return data; }

    public int progress() { return progress; }

    public boolean warm() { return warm; }

    /** Called when the egg is set down: the player who set it down raises the hatchling. */
    public void start(EggData data, @Nullable Player keeper) {
        this.data = data;
        this.keeper = keeper == null ? null : keeper.getUUID();
        this.progress = 0;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Test hook: jump the incubation forward. */
    public void advance(int ticks) {
        progress += ticks;
        setChanged();
    }

    public static ItemStack stackFor(EggData data) {
        ItemStack stack = new ItemStack(Primordia.CREATURE_EGG_ITEM.get());
        stack.set(Primordia.EGG_DATA.get(), data);
        return stack;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, EggBlockEntity egg) {
        if (egg.data == null || !(level instanceof ServerLevel server)) return;
        if (level.getGameTime() % 40 == 0) {
            egg.warm = isWarm(level, pos) || dev.primordia.neoforge.nest.NestCare.healerWarms(server, pos, egg.keeper);
            if (egg.warm) server.sendParticles(ParticleTypes.SMALL_FLAME, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 1, 0.15, 0.1, 0.15, 0);
        }
        egg.progress += BreedingRules.incubationStep(egg.warm);
        if (egg.progress % 20 == 0) egg.setChanged();

        int crack = Math.min(2, egg.progress * 3 / BreedingRules.INCUBATION_TICKS);
        if (crack != state.getValue(EggBlock.HATCH)) {
            level.setBlock(pos, state.setValue(EggBlock.HATCH, crack), 2);
            level.playSound(null, pos, PrimordiaSounds.EGG_CRACK.get(), SoundSource.BLOCKS, 0.7f, 0.9f + level.random.nextFloat() * 0.2f);
        }
        if (egg.progress >= BreedingRules.INCUBATION_TICKS) egg.hatch(server, pos);
    }

    /** On moss (like a sniffer egg), or next to a Nest, a lit campfire, fire, lava or magma. */
    public static boolean isWarm(Level level, BlockPos pos) {
        if (level.getBlockState(pos.below()).is(Blocks.MOSS_BLOCK)) return true;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-WARM_RANGE, -1, -WARM_RANGE), pos.offset(WARM_RANGE, 1, WARM_RANGE))) {
            BlockState s = level.getBlockState(p);
            if (s.is(Primordia.NEST.get()) || s.is(BlockTags.FIRE) || s.is(Blocks.LAVA) || s.is(Blocks.MAGMA_BLOCK)
                    || (s.getBlock() instanceof CampfireBlock && CampfireBlock.isLitCampfire(s))) return true;
        }
        return false;
    }

    /** Removes the egg and hatches a young creature bonded to whoever set the egg down. */
    @Nullable
    public CreatureEntity hatch(ServerLevel level, BlockPos pos) {
        if (data == null) return null;
        EggData d = data;
        data = null; // the block's drops are empty from here on
        level.removeBlock(pos, false);
        level.playSound(null, pos, PrimordiaSounds.EGG_HATCH_BIG.get(), SoundSource.BLOCKS, 1.0f, 1.0f);
        level.sendParticles(dev.primordia.neoforge.Motes.SHELL.type(), pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 14, 0.2, 0.2, 0.2, 0.08);

        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.random.nextFloat() * 360f, 0);
        c.setGenome(d.genome());
        c.setDwelling(dev.primordia.core.dwell.Dwelling.byId(d.born()));
        c.hatchYoung(BreedingRules.GROWTH_TICKS);
        c.setPersistenceRequired();
        ServerPlayer owner = keeper == null ? null : level.getServer().getPlayerList().getPlayer(keeper);
        if (owner != null) {
            c.tame(owner);
        } else if (keeper != null) {
            c.setTame(true, true);
            c.setOwnerUUID(keeper);
        }
        c.setOrder(Order.FOLLOW);
        level.addFreshEntity(c);
        dev.primordia.neoforge.nest.NestCare.hatched(level, pos, keeper);

        if (owner != null) {
            for (PartPlacement p : d.genome().parts())
                if (!dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(p.partId()).map(dev.primordia.core.voyage.SurveyRules::apexOnly).orElse(false))
                    Progression.unlockPart(owner, p.partId());
            Notify.event(owner, "pack", java.util.Optional.of(d.genome()), "breeding.egg_block_entity.hatchling_has_hatched_fragile", d.genome().name());
            if (CreatureEntity.packSize(owner) > CreatureEntity.packLimit(owner)) {
                if (Nests.hasRoom(owner)) {
                    Nests.sendHome(owner, c);
                } else {
                    c.setOrder(Order.STAY);
                    Notify.bar(owner, Notify.Tone.NOTE, "breeding.egg_block_entity.pack_full_so_waits");
                }
            }
        }
        return c;
    }

    // ---- saving and syncing ------------------------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (data != null) EggData.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), data)
                .result().ifPresent(t -> tag.put("Egg", t));
        if (keeper != null) tag.putUUID("Keeper", keeper);
        tag.putInt("Progress", progress);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        data = tag.contains("Egg") ? EggData.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get("Egg"))
                .result().orElse(null) : null;
        keeper = tag.hasUUID("Keeper") ? tag.getUUID("Keeper") : null;
        progress = tag.getInt("Progress");
    }

    /** Clients get the whole egg: they need its colours to tint the shell. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
