package dev.primordia.neoforge.tribe;

import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.HutRoom;
import dev.primordia.core.tribe.HutRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Rooms dug or built by hand that serve as huts ({@link HutRoom}). The chief sets a hut's marker block down in a room of
 * the tribe's land (block tags {@code primordia:hut_room/<kind>}) and it is that hut at once: its price is the hut's, or
 * a packed-up hut's stake the chief carries. Sneaking while setting it down keeps it plain furniture.
 *
 * <p>The room is never changed: builders don't mend it and raiders can't burn it. When its marker is gone it stops being
 * the hut and the chief gets the hut's stake back, to use in another room or to have it built.
 */
public final class HutRooms {
    private HutRooms() {}

    /** How high over the floor a roof is looked for. */
    static final int ROOF = 8;

    public static TagKey<Block> marker(HutKind k) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hut_room/" + k.id()));
    }

    static Optional<HutKind> kindOf(BlockState s) {
        for (HutKind k : HutKind.values()) if (HutRoom.may(k) && s.is(marker(k))) return Optional.of(k);
        return Optional.empty();
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || p.isShiftKeyDown() || !(e.getLevel() instanceof ServerLevel level)) return;
            if (kindOf(e.getPlacedBlock()).isEmpty()) return;
            BlockPos at = e.getPos().immutable();
            p.server.execute(() -> count(p, level, at)); // once the block, and a bed's other half, are in the world
        });
    }

    static boolean isRoom(WorkOrder o) {
        return HutRoom.isRoom(o.blueprint());
    }

    // ---- the room -------------------------------------------------------------------------------------------------

    /** The floor spots of the room round {@code marker} that have a roof over them; doors end it. */
    static List<BlockPos> floors(ServerLevel level, BlockPos marker) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : CampGround.room(level, marker, HutRoom.RADIUS).spots()) if (roofed(level, p)) out.add(p);
        return out;
    }

    private static boolean roofed(ServerLevel level, BlockPos p) {
        for (int y = 2; y <= ROOF; y++) {
            BlockState s = level.getBlockState(p.above(y));
            if (!s.is(BlockTags.LEAVES) && !s.getCollisionShape(level, p.above(y)).isEmpty()) return true;
        }
        return false;
    }

    /** The spot nearest the middle of the room, or the marker's own for a room that has none left. */
    static BlockPos floor(ServerLevel level, BlockPos marker) {
        List<BlockPos> room = floors(level, marker);
        double x = 0, y = 0, z = 0;
        for (BlockPos p : room) { x += p.getX(); y += p.getY(); z += p.getZ(); }
        BlockPos best = marker;
        double bestD = Double.MAX_VALUE;
        for (BlockPos p : room) {
            double dx = p.getX() - x / room.size(), dy = p.getY() - y / room.size(), dz = p.getZ() - z / room.size();
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestD) { bestD = d; best = p; }
        }
        return best;
    }

    /** How a room is used ({@link HutLife}): the beds beside its floor, its middle, and its marker as the lookout's place. */
    static Optional<HutLife.Place> place(ServerLevel level, WorkOrder o) {
        BlockPos marker = new BlockPos(o.x(), o.y(), o.z());
        if (!level.isLoaded(marker)) return Optional.empty();
        java.util.TreeSet<BlockPos> beds = new java.util.TreeSet<>(java.util.Comparator.comparingLong(BlockPos::asLong));
        if (HutLife.isBed(level.getBlockState(marker))) beds.add(marker);
        for (BlockPos p : floors(level, marker))
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 0, 1)))
                if ((q.getX() == p.getX() || q.getZ() == p.getZ()) && HutLife.isBed(level.getBlockState(q))) beds.add(q.immutable());
        return Optional.of(new HutLife.Place(marker, floor(level, marker), marker.above(), 0.5, List.copyOf(beds), 1));
    }

    // ---- counting -------------------------------------------------------------------------------------------------

    /**
     * Makes the room round the marker at {@code at} the hut it stands for, if it passes; else tells the chief what it
     * lacks. A marker outside the tribe's land or in the open, one that furnishes a hut that stands already, and one for a
     * hut the tribe can't have more of are plain blocks: nothing is said. Returns whether it counts now.
     */
    public static boolean count(ServerPlayer p, ServerLevel level, BlockPos at) {
        Optional<HutKind> kind = kindOf(level.getBlockState(at));
        Optional<Tribe> led = Tribes.ledBy(p);
        if (kind.isEmpty() || led.isEmpty() || !TribeHuts.mayPlan(p, led.get())) return false;
        HutKind k = kind.get();
        Tribe t = led.get();
        UUID id = t.id();
        // A town counts hand-built buildings by its own rules (HandBuilts).
        if (!level.dimension().location().toString().equals(t.totem().dim()) || !TribeHuts.inClaim(p.server, t, level, at)
                || TownSavedData.get(p.server).get(id).isPresent()) return false;
        TribeWorkData data = TribeWorkData.get(p.server);
        TribeWork w = data.of(t);
        if (HutRules.count(TribeHuts.here(p.server, t), k) >= k.limit()) return false;
        List<BlockPos> room = floors(level, at);
        if (room.isEmpty()) return false;
        Optional<HutPlan> there = standing(level, w, at, room);
        if (there.isPresent()) {
            if (there.get().kind() != k) Notify.bar(p, Notify.Tone.NOTE, "tribe.hut_rooms.taken", there.get().kind().title());
            return false;
        }
        ItemStack paid = paidStake(p, id, k);
        Optional<HutPlan> left = paid.isEmpty() ? TribeHuts.waiting(p.server, t, k) : Optional.empty();
        int price = paid.isEmpty() && left.isEmpty() ? TribeHuts.food(p.server, id, k) : 0;
        CampGround.Reach camp = CampGround.look(level, Tribes.totemPos(t), HutRules.FAR_DOOR);
        Optional<HutRoom.Missing> no = HutRoom.missing(k, room.size(), room.stream().anyMatch(camp::has), t.food(), price);
        if (no.isPresent()) {
            Object number = no.get() == HutRoom.Missing.NO_FOOD ? price : HutRoom.least(k);
            Notify.bar(p, Notify.Tone.NOTE, "tribe.hut_rooms.missing." + no.get().name().toLowerCase(java.util.Locale.ROOT), k.title(), number);
            return false;
        }
        WorkOrder o = new WorkOrder(UUID.randomUUID(), Owner.settlement(id), HutRoom.id(k), level.dimension().location().toString(),
                at.getX(), at.getY(), at.getZ(), 0, true, 1, WorkOrder.Status.DONE, "", 1);
        WorkData.get(p.server).board().restore(o); // done already: no builder is ever sent to it
        WorkData.get(p.server).setDirty();
        boolean moved = !paid.isEmpty() || left.filter(h -> h.done() || h.repairing()).isPresent();
        if (left.isPresent()) w = data.of(TribeHuts.letGo(p.server, t, left.get()));
        else if (moved) paid.shrink(1);
        else TribeSavedData.get(p.server).put(t.spendFood(price));
        HutPlan plan = new HutPlan(k, o.id(), false, moved);
        data.put(w.withHut(plan));
        level.playSound(null, at, PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.news(p, Notify.Tone.NEWS, moved ? "tribe.hut_rooms.moved" : "tribe.hut_rooms.counted", k.title(), price);
        TribeHuts.finish(p.server, TribeSavedData.get(p.server).get(id).orElse(t), plan);
        HutLife.refresh();
        return true;
    }

    /** The hut the marker would stand in: a built one with the spot inside its walls, or a room whose marker is in this one. */
    private static Optional<HutPlan> standing(ServerLevel level, TribeWork w, BlockPos at, List<BlockPos> room) {
        var board = WorkData.get(level.getServer()).board();
        for (HutPlan h : w.huts()) {
            Optional<WorkOrder> o = board.get(h.order());
            if (o.isEmpty() || !o.get().dimension().equals(level.dimension().location().toString())) continue;
            if (isRoom(o.get())) {
                BlockPos other = new BlockPos(o.get().x(), o.get().y(), o.get().z());
                if (room.stream().anyMatch(p -> p.distManhattan(other) <= 1)) return Optional.of(h);
                continue;
            }
            List<BlockPos> blocks = TribeHuts.hutBlocks(o.get());
            if (blocks.isEmpty()) continue;
            var box = net.minecraft.world.level.levelgen.structure.BoundingBox.encapsulatingPositions(blocks);
            if (box.isPresent() && box.get().isInside(at)) return Optional.of(h);
        }
        return Optional.empty();
    }

    /** The stake of a packed-up hut of this kind the chief carries, or an empty stack. */
    private static ItemStack paidStake(ServerPlayer p, UUID tribe, HutKind k) {
        for (ItemStack s : p.getInventory().items) {
            TribeHuts.Stake stake = s.get(TribeHuts.STAKE.get());
            if (stake != null && stake.paid() && stake.tribe().equals(tribe) && stake.kind().filter(k::equals).isPresent()) return s;
        }
        return ItemStack.EMPTY;
    }

    /** A room whose marker was taken away is no hut any more. It waits for the chief, who gets its stake. */
    static void check(ServerLevel level, Tribe t, HutPlan h, WorkOrder o) {
        BlockPos at = new BlockPos(o.x(), o.y(), o.z());
        if (!level.isLoaded(at) || level.getBlockState(at).is(marker(h.kind()))) return;
        ServerPlayer chief = level.getServer().getPlayerList().getPlayer(t.chief());
        if (chief != null) TribeHuts.packUp(chief, t.id(), h.order());
    }
}
