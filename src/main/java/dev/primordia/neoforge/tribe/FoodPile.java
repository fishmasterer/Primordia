package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The Larder's food pile (brief T4, Spore's food pile): the tribe's stored food shown as stacked blocks at the Larder,
 * one for each tenth of the store ({@link TribeRules#pileBlocks}), so the tribe, visitors and raiders can see how rich
 * a camp is. It is the store made visible, not extra goods: the blocks are display entities nobody can pick up, and
 * the pile shrinks when food leaves the store (a raid takes from it visibly, {@link #show}).
 */
public final class FoodPile {
    private FoodPile() {}

    /** Every pile block carries this tag, and the tribe's own one. */
    public static final String TAG = "primordia_food_pile";
    static final int TICK = 100;
    /** What the pile is stacked from, slot by slot: bales, barrels and crops. */
    private static final BlockState[] LOOK = {Blocks.HAY_BLOCK.defaultBlockState(), Blocks.BARREL.defaultBlockState(),
            Blocks.MELON.defaultBlockState(), Blocks.HAY_BLOCK.defaultBlockState(), Blocks.PUMPKIN.defaultBlockState(),
            Blocks.BARREL.defaultBlockState(), Blocks.HAY_BLOCK.defaultBlockState(), Blocks.DRIED_KELP_BLOCK.defaultBlockState(),
            Blocks.HAY_BLOCK.defaultBlockState(), Blocks.MELON.defaultBlockState()};
    private static final float SIZE = 0.5f;

    static void register() {
        WorldClock.every(TICK, FoodPile::tick);
    }

    static String tagOf(Tribe t) {
        return TAG + "_" + t.id();
    }

    static void tick(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) {
            ServerLevel level = Tribes.levelOf(server, t);
            if (level != null && level.isLoaded(Tribes.totemPos(t))) show(server, level, t);
        }
        if (server.getTickCount() % ORPHAN_TICKS < TICK) orphans(server);
    }

    /** How often loaded worlds are swept for pile blocks whose tribe is gone. */
    static final int ORPHAN_TICKS = 1200;

    /**
     * Takes away pile blocks whose tribe no longer exists (disbanded, conquered, or gone while its chunk was unloaded):
     * the blocks are saved with their chunk, so this sweeps every loaded world now and then.
     */
    static void orphans(MinecraftServer server) {
        java.util.Set<String> live = new java.util.HashSet<>();
        for (Tribe t : TribeSavedData.get(server).all()) live.add(tagOf(t));
        for (ServerLevel level : server.getAllLevels()) {
            List<Display.BlockDisplay> gone = new java.util.ArrayList<>();
            for (var e : level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Display.BlockDisplay.class),
                    d -> d.getTags().contains(TAG) && d.getTags().stream().noneMatch(live::contains))) gone.add(e);
            gone.forEach(Display.BlockDisplay::discard);
        }
    }

    /** Takes the tribe's pile away at once (the tribe is disbanded). */
    public static void clear(ServerLevel level, Tribe t) {
        blocks(level, t).forEach(Display.BlockDisplay::discard);
    }

    /** For tests: sweeps for pile blocks of tribes that are gone. */
    public static void forTestsOrphans(MinecraftServer server) {
        orphans(server);
    }

    /** The pile's blocks now standing for this tribe. */
    public static List<Display.BlockDisplay> blocks(ServerLevel level, Tribe t) {
        int r = t.claimRadius() * 16 + 16;
        String tag = tagOf(t);
        return level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(Tribes.totemPos(t)).inflate(r, 32, r),
                e -> e.getTags().contains(tag));
    }

    /** Brings the pile in line with the store: one block per tenth, at the Larder; none without one. */
    public static void show(MinecraftServer server, ServerLevel level, Tribe t) {
        List<HutLife.Place> larders = HutLife.huts(level, t, HutKind.LARDER);
        showAt(level, t, larders.isEmpty() ? null : larders.get(0).floor(), Tribes.foodCap(server, t));
    }

    /** The pile for a store of {@code cap} at this Larder floor ({@code null}: no Larder, no pile). */
    public static void showAt(ServerLevel level, Tribe t, BlockPos floor, int cap) {
        int want = floor == null ? 0 : TribeRules.pileBlocks(t.food(), cap);
        List<Display.BlockDisplay> have = blocks(level, t);
        // Rebuilt when the count changes or the Larder's floor moved (a Larder rebuilt elsewhere).
        if (have.size() == want && (want == 0 || have.stream().anyMatch(d -> d.position().distanceToSqr(slot(floor, 0)) < 0.01))) return;
        have.forEach(Display.BlockDisplay::discard);
        for (int i = 0; i < want; i++) spawn(level, t, floor, i);
    }

    /** Slot {@code i} of the pile: six blocks on the ground in two rows of three, four on top. */
    static Vec3 slot(BlockPos floor, int i) {
        int layer = i < 6 ? 0 : 1, k = layer == 0 ? i : i - 6;
        double x = (k % 3) * SIZE - SIZE + (layer == 0 ? 0 : SIZE / 2), z = (k / 3) * SIZE - SIZE / 2;
        return new Vec3(floor.getX() + 0.5 + x, floor.getY() + layer * SIZE, floor.getZ() + 0.5 + z);
    }

    static void spawn(ServerLevel level, Tribe t, BlockPos floor, int i) {
        Display.BlockDisplay d = EntityType.BLOCK_DISPLAY.create(level);
        if (d == null) return;
        net.minecraft.nbt.CompoundTag tag = d.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        tag.put("block_state", net.minecraft.nbt.NbtUtils.writeBlockState(LOOK[i % LOOK.length]));
        net.minecraft.nbt.CompoundTag tr = new net.minecraft.nbt.CompoundTag();
        tr.put("translation", floats(-SIZE / 2, 0, -SIZE / 2));
        tr.put("scale", floats(SIZE, SIZE, SIZE));
        tr.put("left_rotation", floats(0, 0, 0, 1));
        tr.put("right_rotation", floats(0, 0, 0, 1));
        tag.put("transformation", tr);
        tag.putFloat("shadow_radius", 0.3f);
        d.load(tag);
        Vec3 at = slot(floor, i);
        d.moveTo(at.x, at.y, at.z);
        d.addTag(TAG);
        d.addTag(tagOf(t));
        level.addFreshEntity(d);
    }

    private static net.minecraft.nbt.ListTag floats(float... v) {
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        for (float f : v) l.add(net.minecraft.nbt.FloatTag.valueOf(f));
        return l;
    }
}
