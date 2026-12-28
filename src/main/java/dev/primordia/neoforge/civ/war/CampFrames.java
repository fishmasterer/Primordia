package dev.primordia.neoforge.civ.war;

import dev.primordia.neoforge.civ.vehicle.Vehicles;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.core.civ.war.CampModels;
import dev.primordia.core.civ.war.CampWork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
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

import javax.annotation.Nullable;

/**
 * What stands on a siege camp's plot while something is built there: the engine itself, piece by piece ({@link CampModels}), or for a
 * vehicle of the town's own design four poles that grow and a deck once they are half up. Ladders that are made lean on a rack, which is
 * bare once they are carried off. Shown with block displays: no block is placed, and one that a crash left in the save is refused when its
 * chunk loads.
 */
final class CampFrames {
    private CampFrames() {}

    static final String TAG = "primordia_camp_frame";
    /** Steps a frame grows in, the one a finished rack shows, and that rack with its ladders taken. */
    static final int STEPS = 6, RACK = STEPS + 1, BARE = RACK + 1;

    private record Frame(int step, List<Display.BlockDisplay> parts) {}

    private static final ServerScoped<Map<UUID, Map<Integer, Frame>>> frames = ServerScoped.of(HashMap::new); // memory-only: what the camps show, set up again as they work

    static void register() {
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && !e.getLevel().isClientSide && e.getEntity() instanceof Display.BlockDisplay d && d.getTags().contains(TAG)) e.setCanceled(true);
        });
    }

    /**
     * Shows a plot's work at {@code step} (0 to {@link #STEPS}, {@link #RACK} or {@link #BARE}), if it doesn't already.
     *
     * @param work what is built, or null for a vehicle of the town's own design
     * @param dir  the way to the gate, which its front looks
     */
    static void show(ServerLevel level, UUID city, int plot, BlockPos at, int step, @Nullable CampWork work, double[] dir) {
        Map<Integer, Frame> mine = frames.get().computeIfAbsent(city, k -> new HashMap<>());
        Frame was = mine.get(plot);
        if (was != null && was.step == step && was.parts.stream().noneMatch(net.minecraft.world.entity.Entity::isRemoved)) return;
        clear(city, plot);
        List<Display.BlockDisplay> parts = new ArrayList<>();
        Vec3 mid = Vec3.atBottomCenterOf(at);
        List<CampModels.Part> all = work == null ? List.of() : CampModels.of(work);
        if (!all.isEmpty()) {
            int n = step == RACK ? all.size() : step == BARE ? CampModels.RACK : Math.max(1, all.size() * (step + 1) / (STEPS + 2));
            for (CampModels.Part p : all.subList(0, n)) add(parts, part(level, mid, dir[0], dir[1], p));
        } else {
            double high = 0.4 + 1.8 * Math.min(step, STEPS) / STEPS;
            BlockState pole = Blocks.STRIPPED_OAK_LOG.defaultBlockState(), deck = Blocks.OAK_PLANKS.defaultBlockState();
            for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) add(parts, tagged(Vehicles.missile(level, mid.add(x * 0.9, high / 2, z * 0.9), pole, new Vec3(0.18, high, 0.18), null)));
            if (step * 2 >= STEPS) add(parts, tagged(Vehicles.missile(level, mid.add(0, high * 0.6, 0), deck, new Vec3(1.9, 0.12, 1.9), null)));
        }
        mine.put(plot, new Frame(step, parts));
    }

    /** One piece of an engine that stands at {@code mid} and whose front looks along {@code x}, {@code z}. */
    @Nullable
    static Display.BlockDisplay part(ServerLevel level, Vec3 mid, double x, double z, CampModels.Part p) {
        Vec3 at = mid.add(x * p.ahead() - z * p.aside(), p.up(), z * p.ahead() + x * p.aside());
        return tagged(Vehicles.missile(level, at, BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(p.block())).defaultBlockState(),
                new Vec3(p.width(), p.height(), p.length()), new Vec3(x, p.tilt(), z)));
    }

    @Nullable
    private static Display.BlockDisplay tagged(@Nullable Display.BlockDisplay d) {
        if (d != null) d.addTag(TAG);
        return d;
    }

    private static void add(List<Display.BlockDisplay> parts, @Nullable Display.BlockDisplay d) {
        if (d != null) parts.add(d);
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
