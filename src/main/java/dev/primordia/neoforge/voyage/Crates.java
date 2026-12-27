package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.ship.Moves;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.List;

/**
 * The crate a room's furniture is in once a refit took the room away. It stands in the ship's rooms, never in a pocket, so it can't be
 * lost or doubled. Use puts everything back in a room of the same kind; a new one takes it by itself as it is built. Broken, it gives
 * everything as items.
 */
public final class Crates {
    private Crates() {}

    public static final DeferredBlock<CrateBlock> CRATE = Voyage.BLOCKS.register("ship_crate",
            () -> new CrateBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5f, 3600000f).sound(SoundType.WOOD).noLootTable().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CrateEntity>> ENTITY = Voyage.BLOCK_ENTITIES.register("ship_crate",
            () -> BlockEntityType.Builder.of(CrateEntity::new, CRATE.get()).build(null));

    static void register() {
        // Loads this class, so the block is registered with the rest.
    }

    /** What a crate holds. Only the server knows: clients are told nothing of it. */
    public static final class CrateEntity extends BlockEntity {
        private CompoundTag holds = new CompoundTag();

        CrateEntity(BlockPos at, BlockState s) {
            super(ENTITY.get(), at, s);
        }

        /** What is in it, read afresh; null for nothing. {@link #set} keeps what was changed. */
        Furniture.Pack pack() {
            return holds.isEmpty() || level == null ? null : Furniture.Pack.read(holds, level.registryAccess());
        }

        /** Keeps this, or goes if that is nothing. */
        void set(Furniture.Pack k) {
            holds = k.empty() ? new CompoundTag() : k.write(level.registryAccess());
            setChanged();
            if (k.empty()) level.setBlock(worldPosition, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }

        /** Takes all of it, leaving nothing to drop. */
        CompoundTag take() {
            CompoundTag was = holds;
            holds = new CompoundTag();
            setChanged();
            return was;
        }

        @Override
        protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
            super.saveAdditional(t, reg);
            t.put("Room", holds);
        }

        @Override
        protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
            super.loadAdditional(t, reg);
            holds = t.getCompound("Room").copy();
        }
    }

    public static final class CrateBlock extends Block implements EntityBlock {
        CrateBlock(Properties props) {
            super(props);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos at, BlockState s) {
            return new CrateEntity(at, s);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos at, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && Interiors.is(level) && Interiors.mayTouch(p, at) && level.getBlockEntity(at) instanceof CrateEntity e) unpack(p, e);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected void onRemove(BlockState s, Level level, BlockPos at, BlockState to, boolean moved) {
            Furniture.Pack k = !s.is(to.getBlock()) && level instanceof ServerLevel && level.getBlockEntity(at) instanceof CrateEntity e && e.pack() instanceof Furniture.Pack x ? x : null;
            if (k != null) ((CrateEntity) level.getBlockEntity(at)).take();
            super.onRemove(s, level, at, to, moved);
            if (k != null) for (var i : Furniture.spill((ServerLevel) level, at, k)) popResource(level, at, i);
        }
    }

    /** Puts a crate's things in a room of its kind, the nearest first. */
    private static void unpack(ServerPlayer p, CrateEntity e) {
        ServerLevel level = p.serverLevel();
        int plot = Interiors.plotOf(p);
        Furniture.Pack k = e.pack();
        if (k == null) {
            level.removeBlock(e.getBlockPos(), false);
            return;
        }
        Rooms.Shell now = Interiors.shellOf(level.getServer(), plot);
        ShipLayout ship = Interiors.design(level.getServer(), plot);
        Rooms.Corner c = Rooms.corner(plot);
        int had = k.size();
        List<ShipLayout.Placed> rooms = new ArrayList<>(Rooms.walked(ship, false));
        rooms.removeIf(r -> !Moves.kind(r.id()).map(k.kind::equals).orElse(false));
        rooms.sort(java.util.Comparator.comparingDouble(r -> {
            double[] mid = Moves.placed(r, 2.5, 1, 2.5);
            return e.getBlockPos().distToCenterSqr(c.x() + mid[0], c.y() + mid[1], c.z() + mid[2]);
        }));
        for (ShipLayout.Placed r : rooms) if (!k.empty()) Furniture.restore(level, plot, now, r, k, Voyage.Data.get(level.getServer()).rooms(plot));
        if (k.size() == had) {
            Notify.bar(p, Notify.Tone.NOTE, rooms.isEmpty() ? "voyage.inside.crate.no_room" : "voyage.inside.crate.full", k.name());
            return;
        }
        e.set(k);
        level.playSound(null, p.blockPosition(), SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.7f, 0.9f);
        if (k.empty()) Notify.bar(p, Notify.Tone.NEWS, "voyage.inside.crate.back", k.name());
        else Notify.bar(p, Notify.Tone.NOTE, "voyage.inside.crate.some", k.size(), k.name());
    }

    /** Stands a crate with this in it in the ship's rooms, near the door. False if there is no floor for it. */
    static boolean stand(ServerLevel level, int plot, Rooms.Shell now, CompoundTag holds) {
        for (Rooms.Spot s : Moves.nooks(now)) {
            BlockPos at = Interiors.place(plot, s);
            if (!level.getBlockState(at).isAir() || !level.getEntitiesOfClass(Player.class, new net.minecraft.world.phys.AABB(at)).isEmpty()) continue;
            level.setBlock(at, CRATE.get().defaultBlockState(), Interiors.QUIET);
            if (!(level.getBlockEntity(at) instanceof CrateEntity e)) return false;
            e.holds = holds;
            e.setChanged();
            return true;
        }
        return false;
    }

    /** What all the crates in a ship's rooms would give if they were broken. They keep it. */
    public static List<net.minecraft.world.item.ItemStack> forTestsHeld(net.minecraft.server.MinecraftServer server, int plot) {
        List<net.minecraft.world.item.ItemStack> out = new ArrayList<>();
        ServerLevel level = Interiors.level(server);
        for (CrateEntity e : in(level, plot, Interiors.shellOf(server, plot))) out.addAll(Furniture.spill(level, e.getBlockPos(), e.pack()));
        return out;
    }

    /** Where they stand. */
    public static List<BlockPos> forTestsWhere(net.minecraft.server.MinecraftServer server, int plot) {
        return in(Interiors.level(server), plot, Interiors.shellOf(server, plot)).stream().map(BlockEntity::getBlockPos).toList();
    }

    /** Every crate in a ship's rooms. */
    static List<CrateEntity> in(ServerLevel level, int plot, Rooms.Shell now) {
        List<CrateEntity> out = new ArrayList<>();
        for (Rooms.Spot s : now.all(Rooms.Piece.FREE)) if (level.getBlockState(Interiors.place(plot, s)).is(CRATE.get()) && level.getBlockEntity(Interiors.place(plot, s)) instanceof CrateEntity e) out.add(e);
        return out;
    }
}
