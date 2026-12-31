package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.neoforge.claim.Claims;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Blocks of dirt, stone and the like that a player built with on a settlement's land, which can't be told from the ground by
 * looking at them. Citizens who level a town leave their columns alone ({@link TownGroundLayer}). What was built before this
 * was kept is looked for once, before the first shovel: walls and pillars, stone that doesn't lie there by itself, and the
 * stone bricks the citizens would hold a rise with.
 */
public final class PlacedGround {
    private PlacedGround() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlacedGround::onPlace);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, PlacedGround::onBreak);
    }

    private static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && e.getLevel() instanceof ServerLevel level) placed(p.server, level, e.getPos(), e.getPlacedBlock());
    }

    private static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !matters(e.getState())) return;
        long at = e.getPos().asLong();
        Claims.ownerAt(level.getServer(), level.dimension(), e.getPos()).filter(c -> c.kind().equals(Claimant.SETTLEMENT))
                .ifPresent(c -> TownGroundLayer.Data.get(level.getServer()).update(s -> {
                    if (!s.placedIn(c.id()).contains(at)) return s;
                    Set<Long> left = new HashSet<>(s.placedIn(c.id()));
                    left.remove(at);
                    return s.withPlaced(c.id(), left);
                }));
    }

    static void placed(MinecraftServer server, ServerLevel level, BlockPos pos, BlockState s) {
        if (matters(s)) Claims.ownerAt(server, level.dimension(), pos).filter(c -> c.kind().equals(Claimant.SETTLEMENT)).ifPresent(c -> add(server, c.id(), Set.of(pos.asLong())));
    }

    private static void add(MinecraftServer server, UUID settlement, Set<Long> more) {
        if (more.isEmpty()) return;
        TownGroundLayer.Data.get(server).update(s -> {
            Set<Long> all = new HashSet<>(s.placedIn(settlement));
            return all.addAll(more) ? s.withPlaced(settlement, all) : s;
        });
    }

    /** Whether a block could be taken for ground, or for what the citizens hold a rise with. */
    private static boolean matters(BlockState s) {
        String id = TownWallLayer.id(s);
        return id.equals(TownGroundLayer.FACE) || TownStreets.natural(id) || dev.primordia.neoforge.voyage.Sculpting.ground(s);
    }

    /** The columns ({@link TownWall#key}, from the Hall) a player built up with something that looks like ground. */
    public static Set<Long> columns(MinecraftServer server, ServerLevel level, UUID settlement, BlockPos hall) {
        Set<Long> out = new HashSet<>();
        for (long l : TownGroundLayer.Data.get(server).get().placedIn(settlement)) {
            BlockPos at = BlockPos.of(l);
            if (level.isLoaded(at) && matters(level.getBlockState(at))) out.add(TownWall.key(at.getX() - hall.getX(), at.getZ() - hall.getZ()));
        }
        return out;
    }

    static boolean is(MinecraftServer server, UUID settlement, BlockPos pos) {
        return TownGroundLayer.Data.get(server).get().placedIn(settlement).contains(pos.asLong());
    }

    /** Looks for what was built before players' blocks were kept. {@code skip} is true of columns (from the Hall) with something of the town's on them. */
    public static void look(MinecraftServer server, ServerLevel level, UUID settlement, BlockPos hall, int reach, int deep, BiPredicate<Integer, Integer> skip) {
        int side = 2 * reach + 1;
        int[][] land = new int[side][side];
        for (int x = 0; x < side; x++) for (int z = 0; z < side; z++) land[x][z] = TownGroundLayer.land(level, hall.getX() + x - reach, hall.getZ() + z - reach);
        Set<Long> found = new HashSet<>();
        for (int x = 2; x < side - 2; x++) for (int z = 2; z < side - 2; z++) {
            int y = land[x][z];
            if (y == Sculpt.NONE || skip.test(x - reach, z - reach)) continue;
            BlockPos top = new BlockPos(hall.getX() + x - reach, y, hall.getZ() + z - reach);
            for (int d = 0; d <= deep; d++) if (level.getBlockState(top.below(d)).is(Blocks.STONE_BRICKS)) found.add(top.below(d).asLong());
            BlockState s = level.getBlockState(top);
            if (matters(s) && (thin(y, land[x - 2][z], land[x - 1][z], land[x + 1][z], land[x + 2][z])
                    || thin(y, land[x][z - 2], land[x][z - 1], land[x][z + 1], land[x][z + 2]) || foreign(level, top, s))) found.add(top.asLong());
        }
        add(server, settlement, found);
    }

    /** Whether a column stands up like a wall: one thick and two high, or two thick and three high, along a line through it. */
    private static boolean thin(int y, int l2, int l1, int r1, int r2) {
        return y - l1 >= 2 && y - r1 >= 2 || y - l1 >= 3 && r1 == y && y - r2 >= 3 || y - r1 >= 3 && l1 == y && y - l2 >= 3;
    }

    /** Stone on top of the ground in a land that has none of its kind. Other planets keep account of their own ground. */
    private static boolean foreign(ServerLevel level, BlockPos at, BlockState s) {
        if (level.dimension() != Level.OVERWORLD) return false;
        if (s.is(Blocks.SMOOTH_SANDSTONE) || s.is(Blocks.PACKED_MUD)) return true;
        Holder<Biome> land = level.getBiome(at);
        if (land.is(BiomeTags.IS_BADLANDS)) return false;
        if (s.is(BlockTags.TERRACOTTA)) return true;
        return (s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE)) && !land.is(Biomes.DESERT) && !land.is(BiomeTags.IS_BEACH) && !land.is(BiomeTags.IS_OCEAN) && !land.is(BiomeTags.IS_RIVER);
    }
}
