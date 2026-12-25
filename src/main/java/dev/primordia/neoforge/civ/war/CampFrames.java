package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What stands on a siege camp's plot while something is built there: four poles that grow as the work goes on, a deck
 * once they are half up, and a rack when what it held is ready to be carried off. Shown with block displays: no block is
 * placed, and one that a crash left in the save is refused when its chunk loads.
 */
final class CampFrames {
    private CampFrames() {}

    static final String TAG = "primordia_camp_frame";
    /** Steps a frame grows in, and the one a finished rack shows. */
    static final int STEPS = 6, RACK = STEPS + 1;

    private record Frame(int step, List<Display.BlockDisplay> parts) {}

    private static final ServerScoped<Map<UUID, Map<Integer, Frame>>> frames = ServerScoped.of(HashMap::new); // memory-only: what the camps show, set up again as they work

    static void register() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && !e.getLevel().isClientSide && e.getEntity() instanceof Display.BlockDisplay d && d.getTags().contains(TAG)) e.setCanceled(true);
        });
    }

    /** Shows a plot's work at {@code step} (0 to {@link #STEPS}, or {@link #RACK}), if it doesn't already. */
    static void show(ServerLevel level, UUID city, int plot, BlockPos at, int step) {
        Map<Integer, Frame> mine = frames.get().computeIfAbsent(city, k -> new HashMap<>());
        Frame was = mine.get(plot);
        if (was != null && was.step == step && was.parts.stream().noneMatch(net.minecraft.world.entity.Entity::isRemoved)) return;
        clear(city, plot);
        List<Display.BlockDisplay> parts = new ArrayList<>();
        Vec3 mid = Vec3.atBottomCenterOf(at);
        double high = step == RACK ? 1.2 : 0.4 + 1.8 * step / STEPS;
        BlockState pole = Blocks.STRIPPED_OAK_LOG.defaultBlockState(), deck = Blocks.OAK_PLANKS.defaultBlockState();
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) add(level, parts, mid.add(x * 0.9, high / 2, z * 0.9), pole, new Vec3(0.18, high, 0.18));
        if (step == RACK) add(level, parts, mid.add(0, 1.1, 0), Blocks.LADDER.defaultBlockState(), new Vec3(1.6, 1, 1));
        else if (step * 2 >= STEPS) add(level, parts, mid.add(0, high * 0.6, 0), deck, new Vec3(1.9, 0.12, 1.9));
        mine.put(plot, new Frame(step, parts));
    }

    private static void add(ServerLevel level, List<Display.BlockDisplay> parts, Vec3 at, BlockState block, Vec3 scale) {
        Display.BlockDisplay d = Vehicles.missile(level, at, block, scale, null);
        if (d == null) return;
        d.addTag(TAG);
        parts.add(d);
    }

    static void clear(UUID city, int plot) {
        Map<Integer, Frame> mine = frames.get().get(city);
        Frame was = mine == null ? null : mine.remove(plot);
        if (was != null) was.parts.forEach(net.minecraft.world.entity.Entity::discard);
    }

    static void clear(UUID city) {
        Map<Integer, Frame> mine = frames.get().remove(city);
        if (mine != null) for (Frame f : mine.values()) f.parts.forEach(net.minecraft.world.entity.Entity::discard);
    }

    /** What a plot shows now, or -1. */
    static int step(UUID city, int plot) {
        Map<Integer, Frame> mine = frames.get().get(city);
        return mine == null || !mine.containsKey(plot) ? -1 : mine.get(plot).step;
    }
}
