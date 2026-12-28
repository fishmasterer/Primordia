package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.FoodWeb;
import dev.primordia.core.voyage.ship.GrowBeds;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.space.Globes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The Greenhouse ({@link RoomKind#GREENHOUSE}): one plant from the hold, put in a bed, becomes {@link GrowBeds#HARVEST} after a day
 * and waits there until it is picked, back into the hold. What grows and since when is saved with the bed's block, and nothing runs
 * meanwhile: how far it is follows from the world's clock. A refit that moves the bed takes the plant along and its day starts again.
 */
public final class Beds {
    private Beds() {}

    /** What grows in a bed besides the flowers, bushes, crops and saplings that make a world live. */
    public static final TagKey<Item> CROPS = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_bed_crops"));
    public static final Interiors.Word<GrowBeds.Half> HALF = new Interiors.Word<>("half", GrowBeds.Half.class, GrowBeds.Half.values());
    /** How near a player stays to the bed they plant or pick. */
    private static final double REACH = 7;
    /** The most kinds of plant and the most worlds the screen shows. */
    private static final int KINDS = 32, WORLDS = 6;

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BedEntity>> BED = Voyage.BLOCK_ENTITIES.register("ship_planter",
            () -> BlockEntityType.Builder.of(BedEntity::new, Interiors.PLANTER.get()).build(null));

    static void register() {
        // Loads this class, so the block entity is registered with the rest.
    }

    /** What grows in one bed: one plant while it grows, and all of them once they are ripe. */
    public static final class BedEntity extends Tops.TopEntity {
        private long planted;

        BedEntity(BlockPos at, BlockState s) {
            super(BED.get(), at, s);
        }

        public double grown() {
            return item().getCount() > 1 || level == null ? 1 : GrowBeds.grown(planted, level.getGameTime());
        }

        public boolean ripe() {
            return !item().isEmpty() && grown() >= 1;
        }

        @Override
        boolean takes(ItemStack st) {
            return size(st).isPresent();
        }

        @Override
        void put(ItemStack st) {
            planted = level == null ? 0 : level.getGameTime();
            super.put(st);
        }

        /** Takes the plant back, or all of them if they are ripe. */
        @Override
        ItemStack take() {
            int n = ripe() ? GrowBeds.HARVEST : 1;
            ItemStack was = super.take();
            return was.isEmpty() ? was : was.copyWithCount(n);
        }

        /** Goes on growing in another bed, as far along as it is. */
        void moveTo(BedEntity to) {
            to.put(item(), planted);
            super.take();
        }

        private void put(ItemStack st, long since) {
            planted = since;
            super.put(st);
        }

        void ripen() {
            planted -= GrowBeds.DAY;
            super.put(item());
        }

        @Override
        protected void saveAdditional(CompoundTag t, HolderLookup.Provider reg) {
            super.saveAdditional(t, reg);
            t.putLong("Planted", planted);
        }

        @Override
        protected void loadAdditional(CompoundTag t, HolderLookup.Provider reg) {
            super.loadAdditional(t, reg);
            planted = t.getLong("Planted");
        }
    }

    /** A block of a bed. Use opens the screen; with a plant in hand it goes straight into an empty bed. */
    static final class BedBlock extends Interiors.FurnitureBlock implements net.minecraft.world.level.block.EntityBlock {
        BedBlock(Properties props) {
            super(Rooms.Piece.PLANTER, props, 0, 0, 0, 16, 10.5, 14.5);
            registerDefaultState(defaultBlockState().setValue(HALF, GrowBeds.Half.WHOLE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(Interiors.PanelBlock.FACING, HALF);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos at, BlockState s) {
            return new BedEntity(at, s);
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack held, BlockState s, Level level, BlockPos at, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!Interiors.is(level) || size(held).isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!(player instanceof ServerPlayer p)) return ItemInteractionResult.SUCCESS;
            BedEntity bed = entity(p, at).orElse(null);
            if (bed == null || !bed.item().isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (ready(p) == null) return ItemInteractionResult.CONSUME;
            bed.put(new ItemStack(held.getItem()));
            held.consume(1, p);
            planted(p, bed);
            return ItemInteractionResult.CONSUME;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos at, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p && Interiors.is(level)) open(p, at);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /**
     * Beds that an update of the game moved: a bed with something in it that is one no longer gives that to an empty one in the same
     * room. The rooms are drawn already but for the old beds, which still stand. What finds no bed is taken up with the block.
     */
    static void rehouse(ServerLevel level, int plot, Rooms.Shell now) {
        for (Rooms.Spot s : now.kinds().entrySet().stream().filter(e -> e.getValue() == RoomKind.GREENHOUSE).map(Map.Entry::getKey).toList()) {
            List<BedEntity> free = new ArrayList<>(), left = new ArrayList<>();
            for (int x = 1; x < Rooms.ACROSS; x++) for (int z = 1; z < Rooms.ACROSS; z++) {
                Rooms.Spot at = new Rooms.Spot(s.x() + x, s.y() + 1, s.z() + z);
                if (!(level.getBlockEntity(Interiors.place(plot, at)) instanceof BedEntity e)) continue;
                boolean holds = GrowBeds.bed(now, at).map(b -> b.at().equals(at)).orElse(false);
                if (holds && e.item().isEmpty()) free.add(e);
                else if (!holds && !e.item().isEmpty()) left.add(e);
            }
            for (BedEntity e : left) if (!free.isEmpty()) e.moveTo(free.removeFirst());
        }
    }

    // ---- what grows --------------------------------------------------------------------------------------------------------

    /** How large a plant is that a bed takes, or empty for what doesn't grow there. A crop no world asks for is small. */
    private static Optional<FoodWeb.Size> size(ItemStack st) {
        if (st.isEmpty()) return Optional.empty();
        return plant(st).map(FoodWeb.Plant::size).or(() -> st.is(CROPS) ? Optional.of(FoodWeb.Size.SMALL) : Optional.empty());
    }

    /** What an item grows into that counts for a living world. A tree counts by its wood too, but only its sapling is planted. */
    private static Optional<FoodWeb.Plant> plant(ItemStack st) {
        if (!(st.getItem() instanceof BlockItem b)) return Optional.empty();
        BlockState s = b.getBlock().defaultBlockState();
        return Climates.plant(s).filter(p -> p.size() != FoodWeb.Size.TREE || s.is(BlockTags.SAPLINGS));
    }

    // ---- planting and picking ---------------------------------------------------------------------------------------------

    /** The ship whose beds a player may use, or null, having told them why not. */
    private static ShipEntity ready(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        if (plot == 0 || !p.isAlive() || p.isSpectator()) return null;
        ShipEntity ship = Boarding.hostile(plot) ? null : Interiors.body(p.server, plot).orElse(null);
        String no = Boarding.hostile(plot) ? "voyage.board.not_ours" : ship == null ? "voyage.inside.no_answer" : !ship.stats().has(RoomKind.GREENHOUSE) ? "voyage.inside.room_cut"
                : !Hangars.mayHold(p, ship) ? "voyage.grow.not_yours" : null;
        if (no == null) return ship;
        Notify.bar(p, Notify.Tone.NOTE, no);
        return null;
    }

    private static Optional<GrowBeds.Bed> bed(ServerPlayer p, BlockPos at) {
        int plot = Interiors.plotOf(p);
        if (plot == 0 || Rooms.plotAt(at.getX(), at.getZ()) != plot) return Optional.empty();
        Rooms.Corner c = Rooms.corner(plot);
        return GrowBeds.bed(Interiors.shellOf(p.server, plot), new Rooms.Spot(at.getX() - c.x(), at.getY() - c.y(), at.getZ() - c.z()));
    }

    /** What the bed holds that a block is of, for somebody near it. */
    private static Optional<BedEntity> entity(ServerPlayer p, BlockPos at) {
        if (!at.closerToCenterThan(p.position(), REACH)) return Optional.empty();
        return bed(p, at).map(b -> p.level().getBlockEntity(Interiors.place(Interiors.plotOf(p), b.at()))).filter(e -> e instanceof BedEntity).map(e -> (BedEntity) e);
    }

    private static void planted(ServerPlayer p, BedEntity bed) {
        p.level().playSound(null, bed.getBlockPos(), SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 1, 1);
    }

    static void open(ServerPlayer p, BlockPos at) {
        ShipEntity ship = ready(p);
        if (ship != null) tell(p, ship, at, true);
    }

    /** The nearest bed. */
    static void open(ServerPlayer p) {
        int plot = Interiors.plotOf(p);
        Interiors.shellOf(p.server, plot).all(Rooms.Piece.PLANTER).stream().map(s -> Interiors.place(plot, s)).min(java.util.Comparator.comparingDouble(b -> b.distToCenterSqr(p.position())))
                .ifPresent(at -> open(p, at));
    }

    /** Puts one plant of a kind from the hold in a bed, or with no kind picks what is ripe in it. The screen hears how things stand either way. */
    static void act(ServerPlayer p, BlockPos at, String kind) {
        if (!Interiors.is(p.level())) return;
        ShipEntity ship = ready(p);
        BedEntity bed = ship == null ? null : entity(p, at).orElse(null);
        if (bed == null) return;
        if (kind.isEmpty()) {
            if (bed.ripe()) pick(p, ship, bed);
        } else if (bed.item().isEmpty()) {
            SimpleContainer bay = ship.bay();
            for (int i = 0; i < bay.getContainerSize(); i++) {
                ItemStack st = bay.getItem(i);
                if (size(st).isEmpty() || !id(st).equals(kind)) continue;
                bed.put(new ItemStack(st.getItem()));
                bay.removeItem(i, 1);
                planted(p, bed);
                break;
            }
        }
        tell(p, ship, at, false);
    }

    private static void pick(ServerPlayer p, ShipEntity ship, BedEntity bed) {
        ItemStack all = bed.take();
        int n = all.getCount();
        var name = all.getHoverName();
        ItemStack left = Cargo.put(ship, all);
        // What the hold has no room for goes to whoever picked it.
        if (!left.isEmpty() && !p.getInventory().add(left)) p.drop(left, false);
        p.level().playSound(null, bed.getBlockPos(), SoundEvents.CROP_BREAK, SoundSource.BLOCKS, 1, 1);
        Notify.bar(p, Notify.Tone.NOTE, left.isEmpty() ? "voyage.grow.picked" : "voyage.grow.picked_full", n, name);
    }

    private static String id(ItemStack st) {
        return BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
    }

    // ---- the screen -------------------------------------------------------------------------------------------------------

    static CompoundTag tell(ServerPlayer p, ShipEntity ship, BlockPos at, boolean opens) {
        int plot = Interiors.plotOf(p);
        CompoundTag t = new CompoundTag();
        GrowBeds.Bed used = bed(p, at).orElse(null);
        if (used == null) return t;
        ListTag beds = new ListTag();
        for (GrowBeds.Bed b : GrowBeds.row(Interiors.shellOf(p.server, plot), used)) {
            if (!(p.level().getBlockEntity(Interiors.place(plot, b.at())) instanceof BedEntity e)) continue;
            CompoundTag x = new CompoundTag();
            x.putLong("At", e.getBlockPos().asLong());
            x.putByte("Wall", (byte) b.wall().ordinal());
            x.putBoolean("Shifted", b.shifted());
            if (!e.item().isEmpty()) {
                x.putString("Item", id(e.item()));
                x.putDouble("Grown", e.grown());
            }
            if (b.at().equals(used.at())) t.putInt("Used", beds.size());
            beds.add(x);
        }
        t.put("Beds", beds);
        t.put("Hold", hold(ship));
        t.put("Worlds", worlds(p, opens));
        if (opens) Interiors.table(p, Rooms.Piece.PLANTER).ifPresent(x -> t.put("Table", x));
        t.putBoolean("Open", opens);
        Net.send(p, new VoyagePayloads.Grow(t));
        return t;
    }

    /** What is in the hold that grows, each kind once. */
    private static ListTag hold(ShipEntity ship) {
        Map<Item, Integer> n = new LinkedHashMap<>();
        for (int i = 0; i < ship.bay().getContainerSize(); i++) {
            ItemStack st = ship.bay().getItem(i);
            if (size(st).isPresent()) n.merge(st.getItem(), st.getCount(), Integer::sum);
        }
        ListTag out = new ListTag();
        n.entrySet().stream().limit(KINDS).forEach(e -> {
            ItemStack st = new ItemStack(e.getKey());
            CompoundTag x = new CompoundTag();
            x.putString("Item", id(st));
            x.putInt("N", e.getValue());
            plant(st).ifPresent(plant -> {
                x.putString("Species", plant.species());
                x.putInt("Size", plant.size().ordinal());
            });
            out.add(x);
        });
        return out;
    }

    /** The worlds with a colony of the player's town that want for a plant, with what grows there already. */
    private static ListTag worlds(ServerPlayer p, boolean faces) {
        ListTag out = new ListTag();
        Set<String> all = new LinkedHashSet<>();
        Voyage.Data.get(p.server).allOutposts().forEach(o -> all.add(o.planet()));
        for (String planet : all) {
            if (out.size() == WORLDS) break;
            if (!Climates.settlers(p.server, planet).contains(p.getUUID())) continue;
            Climates.World w = Climates.world(p.server, planet);
            Map<FoodWeb.Size, Set<String>> grows = new EnumMap<>(FoodWeb.Size.class);
            w.lands.values().forEach(c -> c.plants().forEach((size, list) -> list.stream().filter(x -> x.n() >= FoodWeb.GROWING).forEach(x -> grows.computeIfAbsent(size, k -> new LinkedHashSet<>()).add(x.species()))));
            // Of each size it wants one more kind than the levels it has plants for, up to one for each row.
            List<Integer> wants = new ArrayList<>();
            int least = java.util.Arrays.stream(FoodWeb.Size.values()).mapToInt(s -> grows.getOrDefault(s, Set.of()).size()).min().orElse(0);
            for (FoodWeb.Size s : FoodWeb.Size.values()) if (least < FoodWeb.ROWS && grows.getOrDefault(s, Set.of()).size() == least) wants.add(s.ordinal());
            if (wants.isEmpty()) continue;
            CompoundTag x = new CompoundTag();
            x.putString("Id", planet);
            x.putString("Name", Climates.name(planet));
            x.putIntArray("Wants", wants);
            ListTag species = new ListTag();
            grows.values().stream().flatMap(Set::stream).sorted().forEach(id -> species.add(StringTag.valueOf(id)));
            x.put("Grows", species);
            if (faces) x.put("Face", Globes.face(p.server, planet, p));
            out.add(x);
        }
        return out;
    }

    // ---- for tests --------------------------------------------------------------------------------------------------------

    public static void forTestsAct(ServerPlayer p, BlockPos at, String kind) {
        act(p, at, kind);
    }

    public static CompoundTag forTestsTell(ServerPlayer p, ShipEntity ship, BlockPos at) {
        return tell(p, ship, at, false);
    }

    /** Stands before the beds of the ship they are in and plants these, from the left, none where one is empty. The first is ripe. */
    public static void forTestsFill(ServerPlayer p, String... kinds) {
        int plot = Interiors.plotOf(p);
        Rooms.Shell shell = Interiors.shellOf(p.server, plot);
        List<GrowBeds.Bed> row = GrowBeds.row(shell, GrowBeds.bed(shell, shell.all(Rooms.Piece.PLANTER).getFirst()).orElseThrow());
        GrowBeds.Bed middle = row.get(row.size() / 2);
        BlockPos at = Interiors.place(plot, middle.at());
        p.teleportTo(at.getX() + 0.5 - middle.wall().x * 3, at.getY(), at.getZ() + 0.5 - middle.wall().z * 3);
        p.setYRot(RoomView.way(middle.wall()).toYRot());
        for (int i = 0; i < Math.min(kinds.length, row.size()); i++) {
            if (kinds[i].isEmpty() || !(p.level().getBlockEntity(Interiors.place(plot, row.get(i).at())) instanceof BedEntity bed)) continue;
            act(p, bed.getBlockPos(), kinds[i]);
            if (i == 0) bed.ripen();
        }
    }

    /** As if a day had passed for what grows in a bed. */
    public static void forTestsDay(BedEntity bed) {
        bed.ripen();
    }
}
