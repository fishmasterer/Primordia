package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.PostRules;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.RangedWrapper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Loading posts (docs/vehicles.md, "Loading posts"): each moves a stack every half second between the chests that touch it and the hold of a
 * vehicle that stands by it. What each does is kept with the vehicles ({@link VehicleSavedData#posts}), so that a crew far away can be sent to one.
 */
public final class LoadingPosts {
    private LoadingPosts() {}

    /**
     * One post.
     *
     * @param owner who put it there: it serves the vehicles they may use, wherever they are
     * @param fills whether it fills holds from its chests; else it empties holds into them
     * @param only  the items it moves, or none for all
     * @param name  what it was called on an anvil, or empty
     */
    record Post(UUID owner, boolean fills, Set<Item> only, String name) {
        Post {
            only = java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(only));
        }

        boolean takes(ItemStack s) {
            return !s.isEmpty() && (only.isEmpty() || only.contains(s.getItem()));
        }

        CompoundTag save(GlobalPos at) {
            CompoundTag t = VehicleSavedData.pos(at);
            t.putUUID("Owner", owner);
            t.putBoolean("Fills", fills);
            t.putString("Name", name);
            ListTag l = new ListTag();
            for (Item i : only) l.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(i).toString()));
            t.put("Only", l);
            return t;
        }

        static Optional<Post> load(CompoundTag t) {
            if (!t.hasUUID("Owner")) return Optional.empty();
            Set<Item> only = new java.util.LinkedHashSet<>();
            for (Tag i : t.getList("Only", Tag.TAG_STRING)) {
                ResourceLocation id = ResourceLocation.tryParse(i.getAsString());
                if (id != null) BuiltInRegistries.ITEM.getOptional(id).ifPresent(only::add);
            }
            return Optional.of(new Post(t.getUUID("Owner"), t.getBoolean("Fills"), only, t.getString("Name")));
        }

        /** What it is called: its name, else what it moves. */
        MutableComponent title() {
            if (!name.isEmpty()) return Component.literal(name);
            if (only.isEmpty()) return Notify.text("civ.posts.anything");
            MutableComponent out = Component.empty();
            int n = 0;
            for (Item i : only) {
                if (n == PostRules.NAMED) return Notify.text("civ.posts.more", out, only.size() - n);
                if (n++ > 0) out.append(", ");
                out.append(i.getDescription());
            }
            return out;
        }
    }

    /** Where vehicles by a post stood when they were last looked at, and when something was last moved to or from each. */
    private static final ServerScoped<Map<UUID, Vec3>> stood = ServerScoped.of(HashMap::new); // memory-only: a vehicle is looked at anew
    private static final ServerScoped<Map<UUID, Long>> moved = ServerScoped.of(HashMap::new); // memory-only: a crew waits a little longer after a restart

    // ---- by hand ----------------------------------------------------------------------------------------------

    private static GlobalPos at(ServerLevel level, BlockPos pos) {
        return GlobalPos.of(level.dimension(), pos.immutable());
    }

    static void placed(ServerPlayer p, ServerLevel level, BlockPos pos, ItemStack stack) {
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        String called = name == null ? "" : name.getString();
        VehicleSavedData.get(p.server).putPost(at(level, pos), new Post(p.getUUID(), false, Set.of(), called.substring(0, Math.min(called.length(), PostRules.NAME))));
        Notify.bar(p, Notify.text("civ.posts.empties", Notify.text("civ.posts.anything")));
    }

    /** Sets a post down for a player, as by hand (test tools). */
    public static void put(ServerPlayer p, ServerLevel level, BlockPos pos, boolean fills) {
        level.setBlockAndUpdate(pos, Vehicles.LOADING_POST.get().defaultBlockState().setValue(LoadingPostBlock.FILLS, fills));
        VehicleSavedData.get(p.server).putPost(at(level, pos), new Post(p.getUUID(), fills, Set.of(), ""));
    }

    /** A post used by hand: with nothing it turns from the one to the other, with an item that joins or leaves what it moves, and sneaking it moves everything again. */
    static void used(ServerPlayer p, BlockPos pos, ItemStack with) {
        ServerLevel level = p.serverLevel();
        if (!Claims.may(p, level.dimension(), pos, ClaimAction.OPEN_CONTAINERS)) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.posts.not_yours");
            return;
        }
        VehicleSavedData data = VehicleSavedData.get(p.server);
        Post was = data.post(at(level, pos)).orElseGet(() -> new Post(p.getUUID(), false, Set.of(), ""));
        Set<Item> only = new java.util.LinkedHashSet<>(was.only());
        boolean fills = was.fills();
        if (p.isSecondaryUseActive()) only.clear();
        else if (with.isEmpty()) fills = !fills;
        else if (!only.remove(with.getItem())) {
            if (only.size() >= PostRules.ITEMS) {
                Notify.bar(p, Notify.Tone.HINT, "civ.posts.full", PostRules.ITEMS);
                return;
            }
            only.add(with.getItem());
        }
        Post now = new Post(was.owner(), fills, only, was.name());
        data.putPost(at(level, pos), now);
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof LoadingPostBlock) level.setBlockAndUpdate(pos, s.setValue(LoadingPostBlock.FILLS, fills));
        level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.4f, fills ? 1.2f : 0.9f);
        // Its name says nothing of what it moves.
        Notify.bar(p, Notify.text(fills ? "civ.posts.fills" : "civ.posts.empties", new Post(now.owner(), fills, only, "").title()));
    }

    // ---- moving things ----------------------------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (server.overworld().getGameTime() % PostRules.EVERY != 0) return;
        VehicleSavedData data = VehicleSavedData.get(server);
        if (data.posts().isEmpty()) return;
        Map<UUID, Vec3> now = new HashMap<>();
        List<GlobalPos> gone = new ArrayList<>();
        data.posts().forEach((at, post) -> {
            ServerLevel level = server.getLevel(at.dimension());
            if (level == null || !level.isLoaded(at.pos())) return;
            if (!(level.getBlockState(at.pos()).getBlock() instanceof LoadingPostBlock)) gone.add(at);
            else serve(level, at.pos(), post, now);
        });
        gone.forEach(at -> data.putPost(at, null));
        stood.get().clear();
        stood.get().putAll(now);
        moved.get().keySet().retainAll(now.keySet());
    }

    /** Moves one stack to or from the first vehicle by a post that has something to move. */
    private static void serve(ServerLevel level, BlockPos at, Post post, Map<UUID, Vec3> now) {
        List<IItemHandler> chests = null;
        for (VehicleEntity v : level.getEntitiesOfClass(VehicleEntity.class, new AABB(at).inflate(PostRules.REACH), v -> served(level, at, post, v))) {
            now.put(v.getUUID(), v.position());
            Vec3 was = stood.get().get(v.getUUID());
            if (was == null || was.distanceToSqr(v.position()) > 0.04) continue; // it drives by, or has only just stopped
            if (chests == null) chests = chests(level, at);
            if (post.fills() ? fill(level, v, post, chests) : empty(v, post, chests)) {
                moved.get().put(v.getUUID(), level.getGameTime());
                if (level.getGameTime() % (2 * PostRules.EVERY) == 0) level.playSound(null, at, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.2f, post.fills() ? 1.1f : 0.8f);
                return;
            }
        }
    }

    /** Whether a post serves this vehicle: it is in reach and whoever put the post there may open its hold. */
    private static boolean served(ServerLevel level, BlockPos at, Post post, VehicleEntity v) {
        return v.isAlive() && v.holdSlots() > 0 && !v.trial() && v.sortie() == null && !v.knockedOut() && !v.refitting() && !v.aloft()
                && v.getBoundingBox().distanceToSqr(at.getCenter()) <= PostRules.REACH * PostRules.REACH
                && (v.keeper() == null || Owners.uses(level.getServer(), post.owner(), v.keeper()));
    }

    private static boolean empty(VehicleEntity v, Post post, List<IItemHandler> chests) {
        for (int i = 0; i < v.hold().getContainerSize(); i++) {
            ItemStack s = v.hold().getItem(i);
            if (!post.takes(s)) continue;
            ItemStack left = s.copy();
            for (IItemHandler c : chests) left = ItemHandlerHelper.insertItemStacked(c, left, false);
            if (left.getCount() == s.getCount()) continue;
            v.hold().setItem(i, left);
            return true;
        }
        return false;
    }

    private static boolean fill(ServerLevel level, VehicleEntity v, Post post, List<IItemHandler> chests) {
        IItemHandler hold = new RangedWrapper(new InvWrapper(v.hold()), 0, v.holdSlots()); // the container is as large as any hold
        List<Post> empties = by(level, v).stream().filter(x -> !x.fills()).toList(); // what one takes out here, another doesn't put in
        for (IItemHandler c : chests)
            for (int i = 0; i < c.getSlots(); i++) {
                ItemStack s = c.getStackInSlot(i);
                if (!post.takes(s) || empties.stream().anyMatch(x -> x.takes(s))) continue;
                ItemStack out = c.extractItem(i, s.getMaxStackSize(), true);
                int fits = out.getCount() - ItemHandlerHelper.insertItemStacked(hold, out, true).getCount();
                if (fits <= 0) continue;
                ItemStack left = ItemHandlerHelper.insertItemStacked(hold, c.extractItem(i, fits, false), false);
                if (!left.isEmpty()) ItemHandlerHelper.insertItemStacked(c, left, false);
                return true;
            }
        return false;
    }

    /** The chests that touch a post, on the same land as it. */
    private static List<IItemHandler> chests(ServerLevel level, BlockPos post) {
        var land = Claims.ownerAt(level.getServer(), level.dimension(), post);
        List<IItemHandler> out = new ArrayList<>();
        Set<BlockPos> halves = new HashSet<>(); // of double chests, which either half opens whole
        for (Direction d : Direction.values()) {
            BlockPos at = post.relative(d);
            if (halves.contains(at) || !level.isLoaded(at) || !Claims.ownerAt(level.getServer(), level.dimension(), at).equals(land)) continue;
            BlockState s = level.getBlockState(at);
            if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) halves.add(at.relative(ChestBlock.getConnectedDirection(s)));
            IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, at, null);
            if (h != null && h.getSlots() >= PostRules.CHEST) out.add(h);
        }
        return out;
    }

    // ---- for crews --------------------------------------------------------------------------------------------

    /** The posts that serve a vehicle where it stands. */
    private static List<Post> by(ServerLevel level, VehicleEntity v) {
        List<Post> out = new ArrayList<>();
        VehicleSavedData.get(level.getServer()).posts().forEach((at, post) -> {
            if (at.dimension().equals(level.dimension()) && at.pos().closerToCenterThan(v.position(), PostRules.REACH + 4) && served(level, at.pos(), post, v)) out.add(post);
        });
        return out;
    }

    static boolean reaches(ServerLevel level, VehicleEntity v, BlockPos at) {
        return VehicleSavedData.get(level.getServer()).post(GlobalPos.of(level.dimension(), at)).filter(p -> served(level, at, p, v)).isPresent();
    }

    /** Notes that a vehicle has come to a post, for {@link #waits}. */
    static void came(ServerLevel level, VehicleEntity v) {
        moved.get().put(v.getUUID(), level.getGameTime());
    }

    /** What a crew by a post waits for. */
    enum Wait { NOTHING, LOAD, ROOM }

    static Wait waits(ServerLevel level, VehicleEntity v) {
        boolean empty = v.hold().isEmpty(), room = false, fills = false;
        for (int i = 0; i < v.holdSlots(); i++) room |= v.hold().getItem(i).isEmpty();
        for (Post p : by(level, v)) {
            if (!p.fills()) for (int i = 0; i < v.hold().getContainerSize(); i++) if (p.takes(v.hold().getItem(i))) return Wait.ROOM;
            fills |= p.fills();
        }
        long quiet = level.getGameTime() - moved.get().getOrDefault(v.getUUID(), level.getGameTime());
        return fills && PostRules.waits(empty, room, quiet) ? Wait.LOAD : Wait.NOTHING;
    }

    /** The posts of one kind that serve a town's vehicles in this world. */
    static Map<BlockPos, Post> of(ServerLevel level, UUID keeper, boolean fills) {
        Map<BlockPos, Post> out = new HashMap<>();
        VehicleSavedData.get(level.getServer()).posts().forEach((at, post) -> {
            if (post.fills() == fills && at.dimension().equals(level.dimension()) && Owners.uses(level.getServer(), post.owner(), keeper)) out.put(at.pos(), post);
        });
        return out;
    }

    /** Where a vehicle can stand by a post, the nearest to where it is; null if there is no room for it. */
    @Nullable
    static Vec3 berth(ServerLevel level, VehicleEntity v, BlockPos post, boolean sea) {
        Vec3 best = null;
        for (double r = PostRules.NEAR; r <= PostRules.FAR; r++)
            for (int i = 0; i < 16; i++) {
                double x = post.getX() + 0.5 + r * Math.cos(i * Math.PI / 8), z = post.getZ() + 0.5 + r * Math.sin(i * Math.PI / 8);
                if (best != null && v.position().distanceToSqr(best) <= v.distanceToSqr(x, v.getY(), z)) continue;
                level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
                for (int dy : PostRules.LEVELS) {
                    Vec3 at = new Vec3(x, post.getY() + dy, z);
                    AABB box = v.getBoundingBox().move(at.subtract(v.position())).move(0, 0.01, 0);
                    boolean water = level.getFluidState(BlockPos.containing(at).below()).is(FluidTags.WATER);
                    if (sea != water || !level.noCollision(v, box) || !sea && level.noCollision(v, box.move(0, -0.6, 0))) continue;
                    best = at;
                    break;
                }
            }
        return best;
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** The post here, as "fills wheat, stone" or "empties"; empty if there is none. */
    public static String forTestsAt(ServerLevel level, BlockPos at) {
        return VehicleSavedData.get(level.getServer()).post(at(level, at)).map(p -> ((p.fills() ? "fills" : "empties")
                + p.only().stream().map(i -> " " + BuiltInRegistries.ITEM.getKey(i).getPath()).collect(java.util.stream.Collectors.joining()))).orElse("");
    }
}
