package dev.primordia.neoforge.voyage;

import com.mojang.logging.LogUtils;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.Moves;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What players put in a ship's rooms goes along when the ship is refitted ({@link Moves}): a room that moves takes its furniture with
 * it, turned as it is turned, and what has no place any more is packed in a crate ({@link Crates}). Everything is taken up before the
 * new rooms are drawn and put down after, in one tick, so no block is ever in two places.
 */
final class Furniture {
    private Furniture() {}

    /** No drops and no neighbours told: half a bed must not fall apart before its other half is there. */
    private static final int QUIET = Interiors.QUIET | Block.UPDATE_SUPPRESS_DROPS;

    /** How often what was put down looks at what is beside it. A row of things leaning on each other comes off one at a time at worst. */
    private static final int PASSES = 64;

    /** A block taken up, as it stands in a room that is not turned, with what it holds. */
    record Piece(Rooms.Spot at, BlockState state, CompoundTag holds) {}

    /** A frame, a painting or an armour stand, by where its feet or its middle were. */
    record Thing(double x, double y, double z, CompoundTag saved) {}

    /** What was in one room. Places are as in the room's own file. */
    static final class Pack {
        final String part, kind;
        final List<Piece> blocks = new ArrayList<>();
        final List<Thing> things = new ArrayList<>();
        /** What lay on the ship's own tables. */
        final Map<Rooms.Spot, ItemStack> laid = new LinkedHashMap<>();
        /** What the Larder held. */
        final List<ItemStack> items = new ArrayList<>();
        /** What this game can't read, by its list: from a mod that is not there now. It is kept as it is, for when that is back. */
        private final Map<String, List<CompoundTag>> unread = new java.util.TreeMap<>();

        Pack(String part, String kind) {
            this.part = part;
            this.kind = kind;
        }

        boolean empty() {
            return size() == 0;
        }

        int size() {
            return blocks.size() + things.size() + laid.size() + items.size() + unread.values().stream().mapToInt(List::size).sum();
        }

        /** The room's name, for its crate. */
        Component name() {
            String title = kind.startsWith("room/") ? RoomKind.byId(kind.substring(5)).map(k -> k.title).orElse(null) : ModuleKind.byId(kind).map(k -> k.title).orElse(null);
            return title == null ? Component.translatable("primordia.ui.voyage.crate.room") : Component.literal(title);
        }

        CompoundTag write(HolderLookup.Provider reg) {
            CompoundTag t = new CompoundTag();
            t.putString("Part", part);
            t.putString("Kind", kind);
            ListTag bs = new ListTag(), ts = new ListTag(), ls = new ListTag(), is = new ListTag();
            for (Piece p : blocks) {
                CompoundTag b = spot(p.at);
                b.put("State", NbtUtils.writeBlockState(p.state));
                if (p.holds != null) b.put("Holds", p.holds.copy());
                bs.add(b);
            }
            for (Thing x : things) {
                CompoundTag b = new CompoundTag();
                b.putDouble("X", x.x);
                b.putDouble("Y", x.y);
                b.putDouble("Z", x.z);
                b.put("Saved", x.saved.copy());
                ts.add(b);
            }
            laid.forEach((s, i) -> {
                CompoundTag b = spot(s);
                b.put("Item", i.save(reg));
                ls.add(b);
            });
            for (ItemStack i : items) is.add(i.save(reg));
            t.put("Blocks", bs);
            t.put("Things", ts);
            t.put("Laid", ls);
            t.put("Items", is);
            unread.forEach((list, all) -> all.forEach(x -> t.getList(list, Tag.TAG_COMPOUND).add(x.copy())));
            return t;
        }

        static Pack read(CompoundTag t, HolderLookup.Provider reg) {
            Pack k = new Pack(t.getString("Part"), t.getString("Kind"));
            var known = reg.lookupOrThrow(Registries.BLOCK);
            for (Tag x : t.getList("Blocks", Tag.TAG_COMPOUND)) {
                CompoundTag b = (CompoundTag) x;
                BlockState s = NbtUtils.readBlockState(known, b.getCompound("State"));
                if (s.isAir()) k.unread("Blocks", b);
                else k.blocks.add(new Piece(spot(b), s, b.contains("Holds") ? b.getCompound("Holds") : null));
            }
            for (Tag x : t.getList("Things", Tag.TAG_COMPOUND)) {
                CompoundTag b = (CompoundTag) x;
                k.things.add(new Thing(b.getDouble("X"), b.getDouble("Y"), b.getDouble("Z"), b.getCompound("Saved")));
            }
            for (Tag x : t.getList("Laid", Tag.TAG_COMPOUND)) ItemStack.parse(reg, ((CompoundTag) x).getCompound("Item")).ifPresentOrElse(i -> k.laid.put(spot((CompoundTag) x), i), () -> k.unread("Laid", (CompoundTag) x));
            for (Tag x : t.getList("Items", Tag.TAG_COMPOUND)) ItemStack.parse(reg, x).ifPresentOrElse(k.items::add, () -> k.unread("Items", (CompoundTag) x));
            return k;
        }

        private void unread(String list, CompoundTag x) {
            unread.computeIfAbsent(list, l -> new ArrayList<>()).add(x.copy());
        }

        private static CompoundTag spot(Rooms.Spot s) {
            CompoundTag b = new CompoundTag();
            b.putInt("X", s.x());
            b.putInt("Y", s.y());
            b.putInt("Z", s.z());
            return b;
        }

        private static Rooms.Spot spot(CompoundTag b) {
            return new Rooms.Spot(b.getInt("X"), b.getInt("Y"), b.getInt("Z"));
        }
    }

    /** Something alive, or that rolls or lies about: it is not packed, only brought along. */
    private record Along(Entity who, Placed to, double[] at, float yaw) {}

    /** All that was taken up for a refit, by the room it goes to; the rooms that are gone; and the rooms that are new. */
    static final class Taken {
        private final Map<Placed, Pack> to = new LinkedHashMap<>();
        private final List<Pack> gone = new ArrayList<>();
        /** Crates that stood where nothing can any more. */
        private final List<CompoundTag> crates = new ArrayList<>();
        private final List<Along> along = new ArrayList<>();
        private final Set<Placed> fresh = new java.util.LinkedHashSet<>();
        /** How the lamps were set, by a place under each in the new rooms. */
        final Map<Rooms.Spot, dev.primordia.core.voyage.ship.Lamps> lamps = new LinkedHashMap<>();

        boolean anything() {
            return !to.isEmpty() || !gone.isEmpty() || !crates.isEmpty() || !along.isEmpty();
        }
    }

    // ---- taking up ---------------------------------------------------------------------------------------------

    /** Takes up everything of the players' in a plot that can't be left where it stands as the ship goes from one design to another. */
    static Taken take(ServerLevel level, int plot, ShipLayout from, ShipLayout to, Rooms.Shell was, Rooms.Shell now, RoomStore store) {
        Taken out = new Taken();
        Map<Placed, Placed> moves = Moves.of(from, to);
        out.fresh.addAll(Rooms.walked(to, false));
        out.fresh.removeAll(moves.values());
        Set<Placed> stay = new java.util.HashSet<>();
        moves.forEach((a, b) -> {
            if (Moves.stays(a, b)) stay.add(a);
        });
        Map<Rooms.Spot, Placed> owners = Moves.owners(from, was, moves);
        Map<Placed, Pack> packs = new HashMap<>();
        java.util.function.Function<Placed, Pack> pack = p -> packs.computeIfAbsent(p, k -> new Pack(k.id(), Moves.kind(k.id()).orElse("")));
        Rooms.Corner c = Rooms.corner(plot);

        for (Rooms.Spot s : was.all(Rooms.Piece.LIGHT)) {
            Rooms.Spot under = new Rooms.Spot(s.x(), s.y() - 1, s.z());
            Placed p = moves.get(owners.get(under));
            if (p != null) level.getBlockState(Interiors.place(plot, s)).getOptionalValue(Interiors.LampBlock.LAMPS).filter(l -> l != dev.primordia.core.voyage.ship.Lamps.ROOM)
                    .ifPresent(l -> out.lamps.put(Moves.placed(p, Moves.local(owners.get(under), under)), l));
        }

        // Things first: a frame must not fall as its wall goes.
        for (Entity e : level.getEntities((Entity) null, Interiors.bounds(plot), e -> !(e instanceof Player) && !(e instanceof Perch) && !e.isPassenger())) {
            BlockPos on = e instanceof HangingEntity h ? h.getPos() : e.blockPosition();
            Placed p = owners.get(new Rooms.Spot(on.getX() - c.x(), on.getY() - c.y(), on.getZ() - c.z()));
            if (p == null || stay.contains(p)) continue; // the sweep looks after it
            // A frame is where its block is, for it stands out from the wall by a part of one.
            double[] at = e instanceof HangingEntity ? Moves.local(p, on.getX() - c.x(), on.getY() - c.y(), on.getZ() - c.z())
                    : Moves.local(p, e.getX() - c.x() - 0.5, e.getY() - c.y(), e.getZ() - c.z() - 0.5);
            if (e instanceof HangingEntity || e instanceof ArmorStand) {
                straighten(e, p);
                CompoundTag saved = new CompoundTag();
                if (!e.save(saved)) continue;
                pack.apply(p).things.add(new Thing(at[0], at[1], at[2], saved));
                e.discard();
            } else if (moves.containsKey(p)) out.along.add(new Along(e, moves.get(p), at, turned(e.getYRot(), p, true)));
        }

        was.pieces().forEach((s, piece) -> {
            Placed p = owners.get(s);
            if (p == null) return;
            BlockPos at = Interiors.place(plot, s);
            boolean kept = stay.contains(p) && now.at(s.x(), s.y(), s.z()) == piece;
            if (kept) return;
            if (piece == Rooms.Piece.TABLE || piece == Rooms.Piece.COUNTER || piece == Rooms.Piece.PLANTER) {
                if (level.getBlockEntity(at) instanceof Tops.TopEntity top && !top.item().isEmpty()) pack.apply(p).laid.put(Moves.local(p, s), top.take());
            } else if (piece == Rooms.Piece.FREE) {
                BlockState there = level.getBlockState(at);
                if (there.isAir() || Interiors.isShell(there)) return;
                BlockEntity be = level.getBlockEntity(at);
                if (be instanceof Crates.CrateEntity crate && (moves.get(p) == null || stay.contains(p))) out.crates.add(crate.take()); // never a crate in a crate
                else pack.apply(p).blocks.add(new Piece(Moves.local(p, s), straight(there, p), be == null ? null : be.saveWithFullMetadata(level.registryAccess())));
                level.removeBlockEntity(at); // so that going, it drops nothing
                level.setBlock(at, Blocks.AIR.defaultBlockState(), QUIET);
            }
        });

        // A Larder that goes leaves its food in the Galley's crate.
        if (was.pieces().containsValue(Rooms.Piece.LARDER) && !now.pieces().containsValue(Rooms.Piece.LARDER) && store.larder().stream().anyMatch(i -> !i.isEmpty())) {
            Placed galley = was.all(Rooms.Piece.LARDER).stream().map(owners::get).filter(java.util.Objects::nonNull).findFirst().orElse(null);
            if (galley != null) for (int i = 0; i < store.larder().size(); i++) {
                if (store.larder().get(i).isEmpty()) continue;
                pack.apply(galley).items.add(store.larder().get(i));
                store.larder().set(i, ItemStack.EMPTY);
            }
        }
        packs.forEach((p, k) -> {
            if (k.empty()) return;
            // What a room that stays has no more place for isn't laid anywhere else in it.
            if (moves.get(p) == null || stay.contains(p)) out.gone.add(k);
            else out.to.put(moves.get(p), k);
        });
        return out;
    }

    // ---- putting down ------------------------------------------------------------------------------------------

    /**
     * Puts down what was taken up, now that the new rooms are drawn. A crate from before goes into a new room of its kind by itself.
     *
     * @return what there was no crate or no floor for, as items
     */
    static List<ItemStack> put(ServerLevel level, int plot, ShipLayout ship, Rooms.Shell now, Taken t, RoomStore store) {
        List<ItemStack> loose = new ArrayList<>();
        t.to.forEach((p, k) -> restore(level, plot, now, p, k, store));
        Rooms.Corner c = Rooms.corner(plot);
        for (Along a : t.along) {
            if (a.who.isRemoved()) continue;
            double[] at = Moves.placed(a.to, a.at[0], a.at[1], a.at[2]);
            a.who.moveTo(c.x() + at[0] + 0.5, c.y() + at[1], c.z() + at[2] + 0.5, turned(a.yaw, a.to, false), a.who.getXRot()); // the sweep has what is in a wall now
        }
        List<Pack> left = new ArrayList<>(t.gone);
        left.addAll(t.to.values());
        List<CompoundTag> crates = new ArrayList<>(t.crates);
        for (Pack k : left) k.blocks.removeIf(x -> { // a crate that came along and found no place stands on its own, not in another
            if (!x.state.is(Crates.CRATE.get()) || x.holds == null) return false;
            crates.add(x.holds.getCompound("Room"));
            return true;
        });
        for (Pack k : left) if (!k.empty()) crates.add(k.write(level.registryAccess()));
        for (CompoundTag crate : crates) if (!Crates.stand(level, plot, now, crate)) loose.addAll(spill(level, Interiors.place(plot, spotOf(now)), Pack.read(crate, level.registryAccess())));
        for (Placed p : t.fresh) for (Crates.CrateEntity e : Crates.in(level, plot, now)) {
            Pack k = e.pack();
            if (k == null || !Moves.kind(p.id()).map(k.kind::equals).orElse(false)) continue;
            restore(level, plot, now, p, k, store);
            e.set(k);
            break;
        }
        return loose;
    }

    private static Rooms.Spot spotOf(Rooms.Shell shell) {
        return new Rooms.Spot((int) Math.floor(shell.entry().x()), (int) Math.floor(shell.entry().y()), (int) Math.floor(shell.entry().z()));
    }

    /** Puts what is in a pack where it was, in this room. What has no place there stays in the pack. */
    static void restore(ServerLevel level, int plot, Rooms.Shell now, Placed p, Pack k, RoomStore store) {
        var reg = level.registryAccess();
        Map<BlockPos, Piece> set = new LinkedHashMap<>();
        List<Piece> order = new ArrayList<>(k.blocks);
        order.sort(java.util.Comparator.comparingInt(x -> x.state.getBlock() instanceof CarvedPumpkinBlock ? 0 : 1)); // put on last, it would make a golem of a statue
        for (Piece x : order) {
            Rooms.Spot s = Moves.placed(p, x.at);
            BlockPos at = Interiors.place(plot, s);
            if (now.at(s.x(), s.y(), s.z()) != Rooms.Piece.FREE || !level.getBlockState(at).isAir()) continue;
            BlockState as = laid(x.state, p);
            // Never on top of someone: that stays packed.
            if (!as.getCollisionShape(level, at).isEmpty() && !level.getEntitiesOfClass(Player.class, new AABB(at), y -> !y.isSpectator()).isEmpty()) continue;
            level.setBlock(at, as, QUIET);
            BlockEntity be = level.getBlockEntity(at);
            if (be != null && x.holds != null) be.loadWithComponents(x.holds, reg);
            set.put(at, x);
            k.blocks.remove(x);
        }
        // Then each sees what is beside it. One that can't stand there goes back in the pack, and whatever leaned on it after it.
        boolean again = true;
        for (int pass = 0; again && pass < PASSES; pass++) {
            again = false;
            for (var e : List.copyOf(set.entrySet())) {
                BlockState is = level.getBlockState(e.getKey()), as = Block.updateFromNeighbourShapes(is, level, e.getKey());
                if (as == is) continue;
                again = true;
                if (as.isAir() || !as.is(is.getBlock())) {
                    level.removeBlockEntity(e.getKey());
                    level.setBlock(e.getKey(), Blocks.AIR.defaultBlockState(), QUIET);
                    set.remove(e.getKey());
                    k.blocks.add(e.getValue());
                } else level.setBlock(e.getKey(), as, QUIET);
            }
        }
        for (BlockPos at : set.keySet()) if (level.getBlockEntity(at) instanceof BlockEntity be) be.setChanged();

        for (Thing x : List.copyOf(k.things)) {
            double[] to = Moves.placed(p, x.x, x.y, x.z);
            if (now.at((int) Math.round(to[0]), (int) Math.floor(to[1] + 0.01), (int) Math.round(to[2])) != Rooms.Piece.FREE) continue;
            Rooms.Corner c = Rooms.corner(plot);
            CompoundTag saved = x.saved.copy();
            boolean hangs = saved.contains("TileX");
            if (hangs) {
                saved.putInt("TileX", c.x() + (int) Math.round(to[0]));
                saved.putInt("TileY", c.y() + (int) Math.round(to[1]));
                saved.putInt("TileZ", c.z() + (int) Math.round(to[2]));
            }
            ListTag pos = new ListTag();
            for (double v : new double[]{c.x() + to[0] + 0.5, c.y() + to[1], c.z() + to[2] + 0.5}) pos.add(net.minecraft.nbt.DoubleTag.valueOf(v));
            saved.put("Pos", pos);
            Optional<Entity> made = EntityType.create(saved, level);
            if (made.isEmpty()) continue;
            Entity e = made.get();
            turn(e, e.mirror(Moves.flip(p) ? Mirror.FRONT_BACK : Mirror.NONE));
            float yaw = e.rotate(turn(Moves.turn(p)));
            if (e instanceof HangingEntity h) {
                h.load(h.saveWithoutId(new CompoundTag())); // which is when it takes the size it has on the wall it faces from now
                if (!hangs(h, Moves.flip(p))) continue;
            } else e.moveTo(c.x() + to[0] + 0.5, c.y() + to[1], c.z() + to[2] + 0.5, yaw, e.getXRot());
            if (level.addFreshEntity(e)) k.things.remove(x);
        }

        for (var e : List.copyOf(k.laid.entrySet())) {
            Rooms.Spot to = Moves.placed(p, e.getKey()), s = dev.primordia.core.voyage.ship.GrowBeds.bed(now, to).map(b -> b.at()).orElse(to); // a bed turned about is held by its other block
            if (!(level.getBlockEntity(Interiors.place(plot, s)) instanceof Tops.TopEntity top) || !top.item().isEmpty() || !top.takes(e.getValue())) continue;
            top.put(e.getValue());
            k.laid.remove(e.getKey());
        }
        if (now.pieces().containsValue(Rooms.Piece.LARDER)) for (int i = 0; i < store.larder().size() && !k.items.isEmpty(); i++)
            if (store.larder().get(i).isEmpty()) store.larder().set(i, k.items.removeFirst());
        Voyage.Data.get(level.getServer()).setDirty();
    }

    /** Whether it can hang here. The middle of a wide painting is to one side, so flipped, it may have to go one along. */
    private static boolean hangs(HangingEntity h, boolean flipped) {
        BlockPos at = h.getPos();
        if (h.survives()) return true;
        if (flipped && h.getDirection().getAxis().isHorizontal()) for (var side : List.of(h.getDirection().getClockWise(), h.getDirection().getCounterClockWise())) {
            BlockPos next = at.relative(side);
            h.setPos(next.getX(), next.getY(), next.getZ());
            if (h.survives()) return true;
        }
        return false;
    }

    /** Everything in a pack as items, as if each had been broken by hand, with what it held. {@code at} is an open place to do that in. */
    static List<ItemStack> spill(ServerLevel level, BlockPos at, Pack k) {
        List<ItemStack> out = new ArrayList<>(k.items);
        out.addAll(k.laid.values());
        BlockState was = level.getBlockState(at);
        CompoundTag held = level.getBlockEntity(at) == null ? null : level.getBlockEntity(at).saveWithFullMetadata(level.registryAccess());
        for (Piece x : k.blocks) {
            level.removeBlockEntity(at);
            level.setBlock(at, x.state, QUIET);
            BlockEntity be = level.getBlockEntity(at);
            if (be != null && x.holds != null) be.loadWithComponents(x.holds, level.registryAccess());
            Interiors.pack(level, at, out);
        }
        level.removeBlockEntity(at);
        level.setBlock(at, was, QUIET);
        if (held != null && level.getBlockEntity(at) != null) level.getBlockEntity(at).loadWithComponents(held, level.registryAccess());
        for (Thing x : k.things) EntityType.create(x.saved, level).ifPresentOrElse(e -> out.addAll(things(level, at, e)), () -> LogUtils.getLogger().warn("A thing in a ship's crate is of no known kind: {}", x.saved.getString("id")));
        return out;
    }

    /** What a frame, a painting or an armour stand comes to in items. */
    private static List<ItemStack> things(ServerLevel level, BlockPos at, Entity e) {
        List<ItemStack> out = new ArrayList<>();
        if (e instanceof net.minecraft.world.entity.decoration.ItemFrame f) {
            out.add(f.getItem());
            out.add(new ItemStack(f instanceof net.minecraft.world.entity.decoration.GlowItemFrame ? net.minecraft.world.item.Items.GLOW_ITEM_FRAME : net.minecraft.world.item.Items.ITEM_FRAME));
        } else if (e instanceof ArmorStand a) {
            for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) out.add(a.getItemBySlot(slot));
            out.add(new ItemStack(net.minecraft.world.item.Items.ARMOR_STAND));
        } else out.add(e.getPickResult() == null ? new ItemStack(net.minecraft.world.item.Items.PAINTING) : e.getPickResult());
        out.removeIf(ItemStack::isEmpty);
        return out;
    }

    // ---- which way things look -----------------------------------------------------------------------------------

    private static Rotation turn(int right) {
        return switch (Math.floorMod(right, 4)) { // to the right as a ship has it, from its front at +z to its right at +x
            case 1 -> Rotation.COUNTERCLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.CLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** A block as it would stand if its room were not turned or flipped. */
    private static BlockState straight(BlockState s, Placed p) {
        return s.rotate(turn(-Moves.turn(p))).mirror(Moves.flip(p) ? Mirror.FRONT_BACK : Mirror.NONE);
    }

    /** Such a block as it stands in this room. */
    private static BlockState laid(BlockState s, Placed p) {
        return s.mirror(Moves.flip(p) ? Mirror.FRONT_BACK : Mirror.NONE).rotate(turn(Moves.turn(p)));
    }

    /** The same for something that hangs or stands. */
    private static void straighten(Entity e, Placed p) {
        turn(e, e.rotate(turn(-Moves.turn(p))));
        turn(e, e.mirror(Moves.flip(p) ? Mirror.FRONT_BACK : Mirror.NONE));
    }

    /** What hangs has turned already, with its wall. */
    private static void turn(Entity e, float yaw) {
        if (!(e instanceof HangingEntity)) e.setYRot(yaw);
    }

    /** Which way someone looks, from a room to its file or back. */
    private static float turned(float yaw, Placed p, boolean straight) {
        float by = 90 * Moves.turn(p); // to the ship's right is against the game's yaw
        if (straight) return Moves.flip(p) ? -(yaw + by) : yaw + by;
        return (Moves.flip(p) ? -yaw : yaw) - by;
    }
}
