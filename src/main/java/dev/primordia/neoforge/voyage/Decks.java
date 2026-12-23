package dev.primordia.neoforge.voyage;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.voyage.ship.DeckRules;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The landing deck round a town's Launch Pad ({@link DeckRules}). Building and refitting there need one that is whole and
 * clear; calling a ship back, mending a ship and landing never do. Nothing here ever breaks a block: what is in the way is
 * shown to the player ({@link VoyagePayloads.DeckView}), and theirs to move. Plates hang in the air where the ground falls away.
 */
public final class Decks {
    private Decks() {}

    public static final DeferredBlock<PlateBlock> PLATE = Voyage.BLOCKS.register("deck_plate", () -> new PlateBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).strength(1.5f, 1200f).sound(SoundType.COPPER).noOcclusion().lightLevel(s -> s.getValue(PlateBlock.PAINT).glow)));
    public static final DeferredItem<BlockItem> PLATE_ITEM = Voyage.ITEMS.register("deck_plate", () -> new BlockItem(PLATE.get(), new Item.Properties()));

    /** Loads the class, so that its block is registered with the rest. */
    static void register() {}

    /** A plate as high as the pad, so a ship's gear and a walker's feet meet no step on the deck. */
    public static class PlateBlock extends HorizontalDirectionalBlock {
        public static final MapCodec<PlateBlock> CODEC = simpleCodec(PlateBlock::new);
        public static final EnumProperty<Paint> PAINT = EnumProperty.create("paint", Paint.class);

        /** {@link DeckRules.Look} as a block state. */
        public enum Paint implements StringRepresentable {
            PLAIN(0), LINE(0), BEND(0), EDGE(9), CORNER(9), RAMP(0);

            final int glow;

            Paint(int glow) {
                this.glow = glow;
            }

            @Override
            public String getSerializedName() {
                return name().toLowerCase(java.util.Locale.ROOT);
            }
        }

        public PlateBlock(Properties props) {
            super(props);
            registerDefaultState(stateDefinition.any().setValue(PAINT, Paint.PLAIN).setValue(FACING, Direction.NORTH));
        }

        @Override
        protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(PAINT, FACING);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return Voyage.LaunchPadBlock.SHAPE;
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
            super.setPlacedBy(level, pos, state, by, stack);
            if (level instanceof ServerLevel sl) padNear(sl, pos).ifPresent(pad -> paint(sl, pad, by == null ? 2 : side(pad, by)));
        }
    }

    // ---- how a deck stands ------------------------------------------------------------------------------------

    /**
     * Everything between a deck and a ship of a class.
     *
     * @param missing where a plate can be laid
     * @param blocked blocks in the way, on the deck or over it
     * @param away    places that aren't the town's land
     */
    record Look(List<BlockPos> missing, List<BlockPos> blocked, List<BlockPos> away) {
        DeckRules.State state() {
            return new DeckRules.State(missing.size(), blocked.size(), away.size());
        }
    }

    /** Whether ships are built here over a deck: at a Launch Pad. An outpost's Workshop needs none. */
    static boolean needed(Level level, BlockPos pad) {
        return level.getBlockState(pad).is(Voyage.LAUNCH_PAD.get());
    }

    /** As below for a design: one that stands out over its deck wants clear air there too, on anybody's land. */
    static Look look(ServerLevel level, BlockPos pad, UUID town, ShipClass c, boolean far) {
        Look out = look(level, pad, town, c);
        if (!far) return out;
        int reach = DeckRules.reach(c), high = DeckRules.clear(c);
        for (BlockPos b : BlockPos.betweenClosed(pad.offset(-DeckRules.FAR, 1, -DeckRules.FAR), pad.offset(DeckRules.FAR, high, DeckRules.FAR))) {
            if (Math.max(Math.abs(b.getX() - pad.getX()), Math.abs(b.getZ() - pad.getZ())) <= reach) continue;
            if (!level.getBlockState(b).getCollisionShape(level, b).isEmpty()) out.blocked.add(b.immutable());
        }
        return out;
    }

    static Look look(ServerLevel level, BlockPos pad, UUID town, ShipClass c) {
        Look out = new Look(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        int reach = DeckRules.reach(c), high = DeckRules.clear(c);
        for (BlockPos b : BlockPos.betweenClosed(pad.offset(-reach, 0, -reach), pad.offset(reach, 0, reach))) {
            BlockPos at = b.immutable();
            if (!at.equals(pad) && !ours(level, at, town)) {
                out.away.add(at);
                continue;
            }
            BlockState s = level.getBlockState(at);
            if (!at.equals(pad) && !s.is(PLATE.get())) (s.canBeReplaced() && !s.getFluidState().isSource() ? out.missing : out.blocked).add(at);
            for (int up = 1; up <= high; up++) {
                BlockPos over = at.above(up);
                if (!level.getBlockState(over).getCollisionShape(level, over).isEmpty()) out.blocked.add(over);
            }
        }
        return out;
    }

    private static boolean ours(ServerLevel level, BlockPos at, UUID town) {
        return Claims.ownerAt(level.getServer(), level.dimension(), at).map(c -> c.id().equals(town)).orElse(false);
    }

    /**
     * Whether a ship of this class can't be built at this pad for want of a deck. The player is told why and shown where.
     */
    static boolean refused(ServerPlayer p, BlockPos pad, ShipClass c) {
        return refused(p, pad, c, false);
    }

    static boolean refused(ServerPlayer p, BlockPos pad, dev.primordia.core.voyage.ship.ShipLayout l) {
        return refused(p, pad, l.shipClass(), DeckRules.far(l));
    }

    private static boolean refused(ServerPlayer p, BlockPos pad, ShipClass c, boolean far) {
        if (!needed(p.level(), pad)) return false;
        UUID town = Voyage.Data.get(p.server).townOfPad(Voyage.dim(p.level()), pad).orElse(null);
        if (town == null) return false;
        Look l = look(p.serverLevel(), pad, town, c, far);
        if (l.state().ready()) return false;
        say(p, c, l.state(), far);
        show(p, pad, l);
        return true;
    }

    private static void say(ServerPlayer p, ShipClass c, DeckRules.State s, boolean far) {
        String key = s.away() > 0 ? "voyage.deck.away" : s.blocked() > 0 ? "voyage.deck.blocked" : "voyage.deck.missing";
        int side = far && s.away() == 0 && s.blocked() > 0 ? 2 * DeckRules.FAR + 1 : DeckRules.side(c);
        Notify.chat(p, Notify.Tone.NOTE, key, c.name(), side, side, s.away() > 0 ? s.away() : s.blocked() > 0 ? s.blocked() : s.missing());
    }

    private static void show(ServerPlayer p, BlockPos pad, Look l) {
        List<BlockPos> wrong = new ArrayList<>(l.blocked);
        wrong.addAll(l.away);
        Net.send(p, new VoyagePayloads.DeckView(pad, l.missing, wrong.size() > VoyagePayloads.DeckView.MOST ? List.copyOf(wrong.subList(0, VoyagePayloads.DeckView.MOST)) : wrong));
    }

    /** For the Shipyard: how the deck stands for each class, and how many plates can be laid now. Empty where none is needed. */
    static CompoundTag write(ServerPlayer p, BlockPos pad) {
        CompoundTag out = new CompoundTag();
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<UUID> town = d.townOfPad(Voyage.dim(p.level()), pad);
        if (town.isEmpty() || !needed(p.level(), pad)) return out;
        for (ShipClass c : ShipClass.values()) {
            DeckRules.State s = look(p.serverLevel(), pad, town.get(), c).state();
            out.putIntArray(c.name(), new int[]{s.missing(), s.blocked(), s.away()});
        }
        DeckRules.State far = look(p.serverLevel(), pad, town.get(), ShipClass.C, true).state();
        out.putIntArray("Far", new int[]{far.missing(), far.blocked(), far.away()});
        out.putInt("Plates", p.getAbilities().instabuild ? DeckRules.plates(ShipClass.C) : left(d, town.get()) + DryDock.count(p.serverLevel(), pad, p, PLATE_ID));
        return out;
    }

    // ---- laying it --------------------------------------------------------------------------------------------

    private static final String PLATE_ID = "primordia:deck_plate";

    /** How many plates a town may still lay for nothing. */
    private static int left(Voyage.Data d, UUID town) {
        return Math.max(0, DeckRules.FREE - d.plates.getOrDefault(town, 0));
    }

    /** The first deck, for nothing, wherever there is room for it: as a pad is placed, and at a pad from before there were decks. */
    static void gift(ServerPlayer p, ServerLevel level, BlockPos pad) {
        Voyage.Data d = Voyage.Data.get(p.server);
        Optional<UUID> town = d.townOfPad(Voyage.dim(level), pad);
        if (town.isEmpty() || !needed(level, pad) || left(d, town.get()) == 0) return;
        int laid = lay(p, level, pad, town.get(), ShipClass.A, true);
        if (laid == 0) return;
        Notify.chat(p, Notify.Tone.NEWS, "voyage.deck.first", laid);
        p.awardRecipesByKey(List.of(net.minecraft.resources.ResourceLocation.parse(PLATE_ID)));
    }

    /** The Shipyard's Lay: puts down every plate it can of the deck for a class, from chests by the pad and the player. */
    static void lay(ServerPlayer p, BlockPos pad, ShipClass c) {
        ServerLevel level = p.serverLevel();
        Optional<UUID> town = Voyage.Data.get(p.server).townOfPad(Voyage.dim(level), pad);
        if (town.isEmpty() || !needed(level, pad)) return;
        int laid = lay(p, level, pad, town.get(), c, false);
        if (laid > 0) Notify.bar(p, Notify.Tone.NEWS, "voyage.deck.laid", laid);
    }

    /** Shows a player what a deck for this class still wants, out in the world, and with {@code far} what stands in the way of a ship that reaches out over it. */
    static void show(ServerPlayer p, BlockPos pad, ShipClass c, boolean far) {
        Voyage.Data.get(p.server).townOfPad(Voyage.dim(p.level()), pad).filter(t -> needed(p.level(), pad))
                .ifPresent(t -> show(p, pad, look(p.serverLevel(), pad, t, c, far)));
    }

    private static int lay(ServerPlayer p, ServerLevel level, BlockPos pad, UUID town, ShipClass c, boolean onlyFree) {
        Voyage.Data d = Voyage.Data.get(p.server);
        List<BlockPos> to = look(level, pad, town, c).missing;
        to.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(pad)));
        boolean creative = p.getAbilities().instabuild && !onlyFree;
        int free = creative ? 0 : Math.min(left(d, town), to.size()), paid = creative ? to.size() : 0;
        if (!creative && !onlyFree && to.size() > free) paid = DryDock.take(level, pad, p, Map.of(PLATE_ID, to.size() - free)).getOrDefault(PLATE_ID, 0);
        int laid = free + paid;
        if (laid == 0) return 0;
        if (free > 0) {
            d.plates.merge(town, free, Integer::sum);
            d.setDirty();
        }
        for (BlockPos at : to.subList(0, laid)) level.setBlockAndUpdate(at, PLATE.get().defaultBlockState());
        paint(level, pad, side(pad, p));
        // Whoever stands where a plate went now stands on it.
        double top = pad.getY() + Voyage.LaunchPadBlock.SHAPE.max(Direction.Axis.Y);
        int reach = DeckRules.reach(c);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pad).inflate(reach, 0, reach), e -> e.getY() < top && !e.isPassenger()))
            e.teleportTo(e.getX(), top, e.getZ());
        level.playSound(null, pad, dev.primordia.neoforge.sound.PrimordiaSounds.CLANG.get(), SoundSource.BLOCKS, 0.7f, 0.9f);
        return laid;
    }

    /** The side of a pad someone stands on, in quarter turns clockwise from north. */
    private static int side(BlockPos pad, LivingEntity e) {
        double dx = e.getX() - pad.getX() - 0.5, dz = e.getZ() - pad.getZ() - 0.5;
        return Math.abs(dz) >= Math.abs(dx) ? dz < 0 ? 0 : 2 : dx > 0 ? 1 : 3;
    }

    /** The pad whose deck a plate here would be part of. */
    private static Optional<BlockPos> padNear(ServerLevel level, BlockPos at) {
        String dim = Voyage.dim(level);
        return Voyage.Data.get(level.getServer()).pads.values().stream().filter(s -> s.dim().equals(dim) && s.pos().getY() == at.getY()
                && DeckRules.around(at.getX() - s.pos().getX(), at.getZ() - s.pos().getZ()) != null).map(Voyage.Site::pos).findFirst();
    }

    /** Paints the plates round a pad as one deck, as big as the plates that are there reach. Its way on stays where it was. */
    private static void paint(ServerLevel level, BlockPos pad, int ramp) {
        List<BlockPos> plates = new ArrayList<>();
        ShipClass c = ShipClass.A;
        int most = DeckRules.reach(ShipClass.C);
        // A plate nearer another town's pad is part of that deck, not this one.
        String dim = Voyage.dim(level);
        List<BlockPos> others = Voyage.Data.get(level.getServer()).pads.values().stream().filter(o -> o.dim().equals(dim) && !o.pos().equals(pad)
                && o.pos().getY() == pad.getY() && o.pos().distManhattan(pad) <= 4 * most).map(Voyage.Site::pos).toList();
        for (BlockPos b : BlockPos.betweenClosed(pad.offset(-most, 0, -most), pad.offset(most, 0, most))) {
            if (!level.isLoaded(b) || nearer(b, pad, others)) continue;
            BlockState s = level.getBlockState(b);
            if (!s.is(PLATE.get())) continue;
            plates.add(b.immutable());
            ShipClass needs = DeckRules.around(b.getX() - pad.getX(), b.getZ() - pad.getZ());
            if (needs.compareTo(c) > 0) c = needs;
            if (s.getValue(PlateBlock.PAINT) == PlateBlock.Paint.RAMP) ramp = turns(s.getValue(PlateBlock.FACING));
        }
        for (BlockPos b : plates) {
            DeckRules.Paint to = DeckRules.paint(c, b.getX() - pad.getX(), b.getZ() - pad.getZ(), ramp);
            BlockState s = PLATE.get().defaultBlockState().setValue(PlateBlock.PAINT, PlateBlock.Paint.valueOf(to.look().name()))
                    .setValue(PlateBlock.FACING, Direction.from2DDataValue(to.turn() + 2));
            if (level.getBlockState(b) != s) level.setBlock(b, s, Block.UPDATE_CLIENTS);
        }
    }

    /** Whether a spot is nearer one of some other pads than this one, counted as a deck reaches: the farther of across and along. */
    private static boolean nearer(BlockPos b, BlockPos pad, List<BlockPos> others) {
        int own = Math.max(Math.abs(b.getX() - pad.getX()), Math.abs(b.getZ() - pad.getZ()));
        return others.stream().anyMatch(o -> Math.max(Math.abs(b.getX() - o.getX()), Math.abs(b.getZ() - o.getZ())) < own);
    }

    private static int turns(Direction d) {
        return Math.floorMod(d.get2DDataValue() - 2, 4);
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Lays a whole deck at a pad, for nothing. */
    public static void forTestsLay(ServerLevel level, BlockPos pad, ShipClass c) {
        int reach = DeckRules.reach(c);
        for (BlockPos b : BlockPos.betweenClosed(pad.offset(-reach, 0, -reach), pad.offset(reach, 0, reach)))
            if (!b.equals(pad)) level.setBlockAndUpdate(b, PLATE.get().defaultBlockState());
        paint(level, pad, 2);
    }

    /** As below for a ship that reaches out over the biggest deck. */
    public static DeckRules.State forTestsFar(ServerPlayer p, BlockPos pad) {
        return look(p.serverLevel(), pad, Voyage.Data.get(p.server).townOfPad(Voyage.dim(p.level()), pad).orElseThrow(), ShipClass.C, true).state();
    }

    public static DeckRules.State forTestsState(ServerPlayer p, BlockPos pad, ShipClass c) {
        return look(p.serverLevel(), pad, Voyage.Data.get(p.server).townOfPad(Voyage.dim(p.level()), pad).orElseThrow(), c).state();
    }

    public static void forTestsPress(ServerPlayer p, BlockPos pad, ShipClass c) {
        lay(p, pad, c);
    }
}
