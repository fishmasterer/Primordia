package dev.primordia.neoforge.nether;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.wild.NetherRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;

/**
 * The Nether apex (Nether integration step 2): one lair inside a giant bone ribcage in a soul sand valley, found
 * with a Nether fossil's map the way the Overworld lairs are. Defeat or calm it for Soul Howl. It is optional and
 * never part of the Creature stage's goal, so its progress is kept apart ({@code Goals.nether}).
 */
public final class NetherApex {
    private NetherApex() {}

    public static final String SOUL_HOWL = "primordia:soul_howl";

    /** Whether this creature is the Nether apex. */
    public static boolean is(CreatureEntity c) {
        return c.isApex() && c.genome().map(g -> g.id().equals(ApexDesigns.idOf(ApexDesigns.SOUL_SAND))).orElse(false);
    }

    /** From level 3, the first fossil dug in the Nether holds the map to the soul sand valley lair. */
    public static void maybeLairMap(ServerPlayer player, ServerLevel level) {
        var d = Evolution.get(player);
        var lair = d.goals().nether();
        if (lair.has() || lair.dealt() || d.level() < StageGoals.LAIR_MAP_LEVEL || level.dimension() != Level.NETHER) return;
        var found = level.findClosestBiome3d(b -> b.is(Biomes.SOUL_SAND_VALLEY), player.blockPosition(), 2400, 32, 16);
        if (found == null) {
            player.displayClientMessage(Notify.text("nether.nether_apex.fossil_shows_lair_map"), true);
            return;
        }
        BlockPos at = found.getFirst();
        Evolution.set(player, d.withGoals(d.goals().withNether(lair.at(at.getX(), at.getZ()))));
        ItemStack map = net.minecraft.world.item.MapItem.create(level, at.getX(), at.getZ(), (byte) 2, true, true);
        net.minecraft.world.level.saveddata.maps.MapItemSavedData.addTargetDecoration(map, at, "+",
                net.minecraft.world.level.saveddata.maps.MapDecorationTypes.RED_X);
        map.set(net.minecraft.core.component.DataComponents.ITEM_NAME, Notify.text("nether.nether_apex.soul_lair_map"));
        if (!player.getInventory().add(map)) player.drop(map, false);
        Notify.event(player, "creature", "nether.nether_apex.inside_fossil_map_lair");
    }

    /** Close to your Nether lair with its apex still to deal with: find a cavern floor, build the ribcage, wake it. */
    public static void lairTick(ServerPlayer player) {
        var lair = Evolution.get(player).goals().nether();
        if (!lair.has() || lair.dealt() || player.serverLevel().dimension() != Level.NETHER) return;
        double dx = lair.x() + 0.5 - player.getX(), dz = lair.z() + 0.5 - player.getZ();
        if (dx * dx + dz * dz > StageGoals.LAIR_WAKE_RANGE * StageGoals.LAIR_WAKE_RANGE) return;
        ServerLevel level = player.serverLevel();
        var here = level.getEntitiesOfClass(CreatureEntity.class,
                new AABB(new BlockPos(lair.x(), player.getBlockY(), lair.z())).inflate(StageGoals.LAIR_WAKE_RANGE, 64, StageGoals.LAIR_WAKE_RANGE),
                NetherApex::is);
        if (!here.isEmpty() && here.stream().allMatch(a -> a.bossUnstick().lair() != null)) return;
        // The ribcage already standing here, or a new one. The first ones had no way out for the apex.
        BlockPos centre = ribcageNear(level, lair.x(), lair.z());
        if (centre != null) openRibcage(level, centre);
        else {
            centre = floor(level, lair.x(), lair.z(), player.getBlockY());
            if (centre == null) return; // no room yet; try again as they come closer
            if (here.isEmpty()) buildRibcage(level, centre);
        }
        for (CreatureEntity a : here) if (a.bossUnstick().lair() == null) a.bossUnstick().setLair(centre);
        if (!here.isEmpty()) return;
        CreatureEntity apex = Primordia.CREATURE.get().create(level);
        if (apex == null) return;
        apex.setGenome(ApexDesigns.load(level, ApexDesigns.SOUL_SAND));
        apex.setHeatproof(true);
        apex.moveTo(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        apex.setRank(StageGoals.Rank.APEX);
        LairSites.settle(level, apex, centre, centre, centre, NetherRules.LAIR_RADIUS);
        level.addFreshEntity(apex);
        Notify.alert(player, "nether.nether_apex.howl_rolls_across_valley");
    }

    /**
     * A level cavern floor near ({@code x}, {@code z}) under the bedrock roof: the standing spot on solid ground (not
     * lava) with {@link NetherRules#LAIR_HEADROOM} blocks of air above, and the ground across the lair within a block
     * of it. Searched outward from the mark, at heights nearest {@code nearY}, taking the first with ground to walk out
     * onto rather than a wall or a ravine at the door. Null if there's none level enough.
     */
    @Nullable
    public static BlockPos floor(ServerLevel level, int x, int z, int nearY) {
        int r = NetherRules.LAIR_RADIUS;
        BlockPos first = null;
        for (int ring = 0; ring <= NetherRules.LAIR_SEARCH; ring += 4) {
            for (int ox = -ring; ox <= ring; ox += 4) for (int oz = -ring; oz <= ring; oz += 4) {
                if (Math.max(Math.abs(ox), Math.abs(oz)) != ring) continue;
                for (int dy = 0; dy <= 40; dy++) {
                    for (int sign : new int[]{-1, 1}) {
                        int y = nearY + dy * sign;
                        if (y <= level.getMinBuildHeight() + 5 || y >= 120) continue;
                        BlockPos at = new BlockPos(x + ox, y, z + oz);
                        if (standable(level, at, NetherRules.LAIR_HEADROOM) && level(level, at, r)) {
                            if (Math.max(wayOut(level, at, 1), wayOut(level, at, -1)) >= 0.8) return at;
                            if (first == null) first = at;
                        }
                    }
                }
            }
        }
        return first;
    }

    private static boolean standable(ServerLevel level, BlockPos at, int headroom) {
        BlockState below = level.getBlockState(at.below());
        if (!below.isSolid() || !below.getFluidState().isEmpty()) return false;
        for (int up = 0; up < headroom; up++) {
            BlockPos p = at.above(up);
            if (!level.getBlockState(p).canBeReplaced() || !level.getFluidState(p).isEmpty()) return false;
        }
        return true;
    }

    /** Most of the floor across the lair within a block of the centre's height, with no lava on it. */
    private static boolean level(ServerLevel level, BlockPos centre, int r) {
        int good = 0, all = 0;
        for (int x = -r; x <= r; x += 2) for (int z = -r; z <= r; z += 2) {
            if (x * x + z * z > r * r) continue;
            all++;
            for (int dy = -1; dy <= 1; dy++) {
                if (standable(level, centre.offset(x, dy, z), 3)) { good++; break; }
            }
        }
        return good * 10 >= all * 8;
    }

    /** How much of the ground just outside the lair on this side (z, 1 or -1) can be walked out onto, 0 to 1. */
    private static double wayOut(ServerLevel level, BlockPos centre, int side) {
        int r = NetherRules.LAIR_RADIUS, good = 0, all = 0;
        for (int x = -4; x <= 4; x += 2) for (int out = r; out <= r + 8; out += 2) {
            all++;
            for (int dy = 2; dy >= -2; dy--) if (standable(level, centre.offset(x, dy, out * side), 4)) { good++; break; }
        }
        return good / (double) all;
    }

    private static int openSide(ServerLevel level, BlockPos centre) {
        return wayOut(level, centre, 1) >= wayOut(level, centre, -1) ? 1 : -1;
    }

    /** The middle of a ribcage already standing near the mark, known by its spine, or null. */
    @Nullable
    public static BlockPos ribcageNear(ServerLevel level, int x, int z) {
        int r = NetherRules.LAIR_RADIUS, top = NetherRules.ribHeight(0, 0, r);
        for (int ring = 0; ring <= NetherRules.LAIR_SEARCH; ring += 4)
            for (int ox = -ring; ox <= ring; ox += 4) for (int oz = -ring; oz <= ring; oz += 4) {
                if (Math.max(Math.abs(ox), Math.abs(oz)) != ring) continue;
                for (int y = level.getMinBuildHeight() + 5; y < 120; y++) {
                    BlockPos at = new BlockPos(x + ox, y, z + oz);
                    if (!level.getBlockState(at.above(top)).is(Blocks.BONE_BLOCK)) continue;
                    int bones = 0;
                    for (int along = -r + 1; along <= r - 1; along++)
                        if (level.getBlockState(at.offset(along, NetherRules.ribHeight(along, 0, r), 0)).is(Blocks.BONE_BLOCK)) bones++;
                    if (bones >= 2 * r - 4) return at;
                }
            }
        return null;
    }

    /** Snaps off the ribs along one side of a ribcage that is whole on both. */
    public static void openRibcage(ServerLevel level, BlockPos centre) {
        if (snapped(level, centre, 1, false) == 0 || snapped(level, centre, -1, false) == 0) return;
        snapped(level, centre, openSide(level, centre), true);
    }

    /** Counts the rib blocks in the way out on this side, and takes them away if {@code remove}. */
    private static int snapped(ServerLevel level, BlockPos centre, int side, boolean remove) {
        int r = NetherRules.LAIR_RADIUS, n = 0;
        for (int along = -r + 1; along <= r - 1; along += 2) for (int across = -r; across <= r; across++) {
            int h = NetherRules.ribHeight(along, across, r);
            for (int up = Math.max(0, h - 1); up <= h; up++) {
                BlockPos p = centre.offset(along, up, across);
                if (NetherRules.ribStands(across, up, side) || !level.getBlockState(p).is(Blocks.BONE_BLOCK)) continue;
                n++;
                if (remove) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        return n;
    }

    /**
     * Soul soil underfoot (never soul sand, so nobody is slowed) and bone ribs arching over the floor. The ribs along
     * one side are snapped off short, which leaves the apex its way out.
     */
    public static void buildRibcage(ServerLevel level, BlockPos centre) {
        int r = NetherRules.LAIR_RADIUS, side = openSide(level, centre);
        BlockState bone = Blocks.BONE_BLOCK.defaultBlockState();
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (x * x + z * z > (r + 0.5) * (r + 0.5)) continue;
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos ground = centre.offset(x, dy - 1, z);
                if (level.getBlockState(ground).isSolid() && level.getBlockState(ground.above()).canBeReplaced()) {
                    if (level.getBlockState(ground).is(Blocks.SOUL_SAND) || level.getRandom().nextInt(3) == 0)
                        level.setBlock(ground, Blocks.SOUL_SOIL.defaultBlockState(), 3);
                    break;
                }
            }
        }
        // Ribs every other block along the spine (x), arching across (z); the spine runs along their tops.
        for (int along = -r + 1; along <= r - 1; along += 2) {
            for (int across = -r; across <= r; across++) {
                int h = NetherRules.ribHeight(along, across, r);
                if (h < 0) continue;
                for (int up = Math.max(0, h - 1); up <= h; up++)
                    if (NetherRules.ribStands(across, up, side)) place(level, centre.offset(along, up, across), bone);
            }
        }
        for (int along = -r + 1; along <= r - 1; along++) {
            int top = NetherRules.ribHeight(along, 0, r);
            if (top > 0) place(level, centre.offset(along, top, 0), bone.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
                    net.minecraft.core.Direction.Axis.X));
        }
        for (int dy = 1; dy >= -1; dy--) { // at the back, between two ribs
            BlockPos fire = centre.offset(1, dy, -side * (r - 2));
            if (!standable(level, fire, 1)) continue;
            level.setBlock(fire, Blocks.SOUL_CAMPFIRE.defaultBlockState(), 3);
            break;
        }
    }

    private static void place(ServerLevel level, BlockPos p, BlockState s) {
        if (level.getBlockState(p).canBeReplaced() && level.getFluidState(p).isEmpty()) level.setBlock(p, s, 3);
    }

    /** Defeated or calmed the first time: DNA and a Soul Howl sample. Never counts toward the stage goal. */
    public static void dealt(ServerPlayer player, CreatureEntity apex, String how) {
        var d = Evolution.get(player);
        var lair = d.goals().nether();
        if (lair.dealt()) {
            player.displayClientMessage(Notify.text("nether.nether_apex.have_already_dealt_with"), true);
            return;
        }
        Evolution.set(player, d.withGoals(d.goals().withNether(lair.withDealt())));
        var move = dev.primordia.core.tribe.ApexMove.of(dev.primordia.neoforge.network.ApexMovesPayload.NETHER, how.equals(dev.primordia.neoforge.progress.Goals.CALMED));
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("primordia.ui.grant.learnt", dev.primordia.neoforge.apexmove.ApexPowers.name(move)), true);
        Progression.giveDna(player, NetherRules.APEX_DNA, how + " " + apex.getName().getString());
        dev.primordia.neoforge.progress.Samples.give(player, SOUL_HOWL, apex); // already owned, it refines to the next tier
        player.serverLevel().playSound(null, apex.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
        Notify.event(player, "creature", "nether.nether_apex.nether_apex_leaves_howl", how);
    }
}
