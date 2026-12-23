package dev.primordia.neoforge.worldgen;

import dev.primordia.core.galaxy.HiddenHome;
import dev.primordia.core.galaxy.PlanetRecipe;
import dev.primordia.core.galaxy.PlanetSites;
import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.terrain.Dressing;
import dev.primordia.core.terrain.Dressing.Shape;
import dev.primordia.core.terrain.Dressing.Thing;
import dev.primordia.core.terrain.DressingField;
import dev.primordia.core.terrain.Rise;
import dev.primordia.core.terrain.ThingShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.loot.LootTable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dresses one chunk of a rolled planet (docs/generated-planets.md): its ground's blocks, its lakes, and its rocks and
 * plants.
 *
 * <p>It writes inside its own chunk only, since a pruned chunk is made again beside neighbours that are not
 * (docs/runtime-planets.md). A tree over a chunk's edge is therefore built by both chunks, each its own part. Both
 * must agree on where the tree stands, so that is worked out from the planet's generator and never read from blocks.
 */
final class PlanetDresser {
    private final WorldGenLevel level;
    private final ChunkGenerator generator;
    private final RandomState random;
    private final TerrainScriptFunction ground;
    private final DressingField dress;
    /** Null in a world that was not rolled. */
    private final PlanetRecipe recipe;
    private final List<Site> sites;
    private final int chunkX, chunkZ, x0, z0;
    private final Map<String, BlockState> states = new HashMap<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** The ground's top block in each column, before anything stands on it. */
    private final int[] tops = new int[256];
    /** The land that hangs over this chunk's land. */
    private final List<Rise> rises;

    PlanetDresser(WorldGenLevel level, ChunkGenerator generator, RandomState random, TerrainScriptFunction ground, int chunkX, int chunkZ) {
        this.level = level;
        this.generator = generator;
        this.random = random;
        this.ground = ground;
        this.dress = ground.dress().orElseThrow();
        this.recipe = level.getLevel() instanceof PlanetLevel made ? made.recipe() : null;
        this.sites = recipe == null ? List.of() : recipe.sites();
        this.rises = recipe == null ? List.of() : Rise.in(recipe.depth().rises(), chunkX, chunkZ);
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.x0 = chunkX << 4;
        this.z0 = chunkZ << 4;
    }

    void dress() {
        ground();
        tracks();
        for (int cx = chunkX - 1; cx <= chunkX + 1; cx++) for (int cz = chunkZ - 1; cz <= chunkZ + 1; cz++) {
            boolean own = cx == chunkX && cz == chunkZ;
            dress.things(cx, cz, ground, (thing, x, z, size, seed) -> {
                if (onSite(x, z, thing.shape() == Shape.COVER ? 0 : 3)) return;
                if (thing.shape() != Shape.COVER) stand(thing, x, z, size, seed);
                else if (own) sprout(thing, x, z);
            });
        }
        for (Site site : sites) raise(site);
        if (recipe != null && HiddenHome.is(recipe)) camp();
    }

    /** The hidden home's campsite, the part of it in this chunk. */
    private void camp() {
        int cx = HiddenHome.CAMP_X, cz = HiddenHome.CAMP_Z;
        if (cx + 8 < x0 || cx - 8 > x0 + 15 || cz + 8 < z0 || cz - 8 > z0 + 15) return;
        int foot = Math.max(HiddenHome.SEA + 1, generator.getBaseHeight(cx, cz, Heightmap.Types.OCEAN_FLOOR_WG, level, random));
        HiddenHome.camp((dx, dy, dz, part) -> {
            int x = cx + dx, y = foot + dy, z = cz + dz;
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) return;
            BlockState block = switch (part) {
                case GROUND -> Blocks.GRASS_BLOCK.defaultBlockState();
                case CANVAS -> Blocks.WHITE_WOOL.defaultBlockState();
                case POLE -> Blocks.OAK_FENCE.defaultBlockState();
                case FIRE -> Blocks.CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false);
                case SEAT -> Blocks.STRIPPED_OAK_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X);
                case JUKEBOX -> Blocks.JUKEBOX.defaultBlockState();
                case SIGN -> Blocks.OAK_SIGN.defaultBlockState();
                case AIR -> Blocks.AIR.defaultBlockState();
            };
            level.setBlock(pos.set(x, y, z), block, Block.UPDATE_CLIENTS);
            if (part == HiddenHome.Part.GROUND)
                for (int down = 1; down <= DEEPEST && level.getBlockState(pos.set(x, y - down, z)).canBeReplaced(); down++) level.setBlock(pos, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (part == HiddenHome.Part.SIGN && level.getBlockEntity(pos.set(x, y, z)) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
                var text = sign.getFrontText();
                for (int i = 0; i < 4; i++) text = text.setMessage(i, net.minecraft.network.chat.Component.translatable("primordia.ui.home.sign." + (i + 1)));
                // Read in, not set: setting it would tell a level that isn't there yet.
                var tag = new net.minecraft.nbt.CompoundTag();
                tag.put("front_text", net.minecraft.world.level.block.entity.SignText.DIRECT_CODEC.encodeStart(level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), text).getOrThrow());
                sign.loadCustomOnly(tag, level.registryAccess());
            }
        });
    }

    /** The prints of the giant that walks this planet: what lies under the ground shows where it has trodden. */
    private void tracks() {
        if (recipe == null) return;
        for (int[] p : dev.primordia.core.wild.GiantLoop.tracks(recipe, chunkX, chunkZ)) {
            int top = tops[(p[0] & 15) << 4 | p[1] & 15];
            BlockState there = level.getBlockState(pos.set(p[0], top, p[1]));
            if (there.isAir() || !there.getFluidState().isEmpty() || there.is(Blocks.BEDROCK) || !level.getFluidState(pos.set(p[0], top + 1, p[1])).isEmpty()) continue;
            DressingField.Surface s = dress.surface(p[0], p[1], top + 1, 0);
            String under = s.under().isEmpty() || s.under().equals(Dressing.BANDS) || s.under().equals(s.top()) ? recipe.palette().rock() : s.under();
            level.setBlock(pos.set(p[0], top, p[1]), state(under), Block.UPDATE_CLIENTS);
        }
    }

    /** Whether a spot is within a site, or {@code more} blocks of one. */
    private boolean onSite(int x, int z, int more) {
        if (recipe != null && HiddenHome.is(recipe) && Math.hypot(HiddenHome.CAMP_X - x, HiddenHome.CAMP_Z - z) <= 7 + more) return true;
        for (Site s : sites) if (s.covers(x, z, more)) return true;
        return false;
    }

    /** Builds the part of a site that lies in this chunk. */
    private void raise(Site site) {
        int reach = site.kind().radius + 2;
        if (site.x() + reach < x0 || site.x() - reach > x0 + 15 || site.z() + reach < z0 || site.z() - reach > z0 + 15) return;
        int foot = generator.getBaseHeight(site.x(), site.z(), Heightmap.Types.OCEAN_FLOOR_WG, level, random);
        PlanetSites.Blocks with = PlanetSites.builders(recipe);
        SiteShapes.build(site, (dx, dy, dz, role) -> {
            int x = site.x() + dx, y = foot + dy, z = site.z() + dz;
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15 || y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return;
            if (level.getBlockState(pos.set(x, y, z)).is(Blocks.BEDROCK)) return;
            BlockState block = switch (role) {
                case WALL, FOOTING -> state(with.wall());
                case TRIM -> state(with.trim());
                case LIGHT -> state(with.light());
                case BONE -> Blocks.BONE_BLOCK.defaultBlockState();
                case HULL -> Blocks.WHITE_CONCRETE.defaultBlockState();
                case BAND -> Blocks.CYAN_CONCRETE.defaultBlockState();
                case GLASS -> Blocks.TINTED_GLASS.defaultBlockState();
                case AIR -> Blocks.AIR.defaultBlockState();
                case STEP -> state(with.stairs()).setValue(StairBlock.FACING, facing(site.turn()));
                case CHEST -> Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing(site.turn()))
                        .setValue(ChestBlock.WATERLOGGED, site.kind() == Site.Kind.DOCK || site.kind() == Site.Kind.SHELL || site.kind() == Site.Kind.VENTS);
                case ICE -> hot() ? Blocks.ORANGE_STAINED_GLASS.defaultBlockState() : Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
                case SOIL -> Blocks.MOSS_BLOCK.defaultBlockState();
                case PLANT -> plant(site);
                case FLUID -> hot() ? Blocks.LAVA.defaultBlockState() : Blocks.WATER.defaultBlockState();
                case SEA -> Blocks.WATER.defaultBlockState();
                case VENT -> Blocks.SOUL_SAND.defaultBlockState();
                case BUBBLES -> Blocks.BUBBLE_COLUMN.defaultBlockState().setValue(net.minecraft.world.level.block.BubbleColumnBlock.DRAG_DOWN, false);
                case ORE -> state(dev.primordia.core.galaxy.PlanetOres.of(recipe).getLast().block());
                case WOOD -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
                case POST -> Blocks.DARK_OAK_FENCE.defaultBlockState();
                case METAL -> Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState();
                case ROD -> Blocks.END_ROD.defaultBlockState();
                case FILL -> state(recipe.palette().rock());
                case USE -> dev.primordia.neoforge.voyage.Finds.block(site.kind());
            };
            if (role == SiteShapes.Role.FILL && !level.getBlockState(pos).canBeReplaced()) return; // the ground already lines it
            if (role == SiteShapes.Role.BUBBLES && y >= recipe.seaLevel()) return; // up to the top of the sea
            level.setBlock(pos, block, Block.UPDATE_CLIENTS);
            if (role != SiteShapes.Role.FOOTING) return;
            for (int down = 1; down <= DEEPEST; down++) {
                if (!level.getBlockState(pos.set(x, y - down, z)).canBeReplaced()) return;
                level.setBlock(pos, block, Block.UPDATE_CLIENTS);
            }
        });
    }

    /** Whether the planet is hot enough for amber instead of ice, and magma instead of water. */
    private boolean hot() {
        return recipe.hazards().contains(dev.primordia.core.voyage.Hazard.HEAT.id) || recipe.fluid().equals("minecraft:lava");
    }

    /** A garden's strange plant, grown. */
    private BlockState plant(Site site) {
        BlockState s = state(dev.primordia.core.voyage.FindRules.gardenPlant(site.seed(), recipe.script().groundBlocks())[0]);
        return s.hasProperty(net.minecraft.world.level.block.SweetBerryBushBlock.AGE) ? s.setValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE, 3) : s;
    }

    /** How far down a footing goes to find the ground. */
    private static final int DEEPEST = 12;

    /** Which way east lies once a site is turned. */
    private static Direction facing(int turn) {
        return switch (turn) {
            case 0 -> Direction.EAST;
            case 1 -> Direction.SOUTH;
            case 2 -> Direction.WEST;
            default -> Direction.NORTH;
        };
    }

    /** What lies in the chest of a kind of site. */
    static ResourceKey<LootTable> loot(Site.Kind kind) {
        return ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "chests/site_" + kind.id()));
    }

    private BlockState state(String id) {
        return states.computeIfAbsent(id, i -> {
            BlockState s = StampPaintFeature.block(i);
            // Leaves nobody grew: they must not wither for want of a log.
            return s.hasProperty(LeavesBlock.PERSISTENT) ? s.setValue(LeavesBlock.PERSISTENT, true) : s;
        });
    }

    private void ground() {
        // The ground's height every second block, from three blocks outside the chunk: how steep each spot is, and how
        // far down a cliff at it shows.
        double[][] h = new double[11][11];
        for (int i = 0; i < 11; i++) for (int j = 0; j < 11; j++) h[i][j] = ground.height(x0 + i * 2 - 3, z0 + j * 2 - 3);
        for (int dx = 0; dx < 16; dx++) for (int dz = 0; dz < 16; dz++) {
            int x = x0 + dx, z = z0 + dz, i = (dx + 3) / 2, j = (dz + 3) / 2;
            int top = tops[dx << 4 | dz] = mendPad(x, z, rises.isEmpty() ? level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1 : under(x, z, dx << 4 | dz));
            if (top > level.getMinBuildHeight() && (rises.isEmpty() || !dressed[dx << 4 | dz])) {
                double slope = Math.hypot(h[i + 1][j] - h[i - 1][j], h[i][j + 1] - h[i][j - 1]) / 4, low = h[i][j];
                for (int a = i - 1; a <= i + 1; a++) for (int b = j - 1; b <= j + 1; b++) low = Math.min(low, h[a][b]);
                paint(x, z, top, dress.surface(x, z, top + 1, slope), (int) low - 1);
            }
            StampPaintFeature.fill(level, ground.field().fill(x, z), ground::plainGround, x, z);
        }
    }

    /**
     * Dresses the rise over a column, if there is one, as the ground beneath it is dressed, and gives back the top of
     * that ground: the column's own top where nothing hangs over it. Where a stem or a foot stands it is the rise's.
     */
    private int under(int x, int z, int column) {
        int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, foot = Integer.MAX_VALUE;
        Rise over = rise(x, top, z);
        overs[column] = NONE;
        dressed[column] = false;
        if (over == null) return top;
        for (int y = top; y >= over.foot(); y--) if (over.solid(x, y, z)) foot = y;
        // As over the land: the bed of a sea is no ground for an isle's top.
        int lie = Math.max((int) ground.height(x, z), recipe.seaLevel() + 3);
        paint(x, z, top, dress.surface(x, z, lie, 0), foot);
        overs[column] = over.ground() ? top : NONE;
        int y = Math.min(foot, top) - 1;
        // Down through the open air to the land; a stem has none under it.
        if (!level.getBlockState(pos.set(x, y, z)).canBeReplaced()) {
            dressed[column] = true;
            return top;
        }
        while (y > level.getMinBuildHeight() + 1 && level.getBlockState(pos.set(x, y, z)).canBeReplaced()) y--;
        return y;
    }

    /** The rise a block is part of, if any. */
    private Rise rise(int x, int y, int z) {
        for (Rise r : rises) if (r.solid(x, y, z)) return r;
        return null;
    }

    private static final int NONE = Integer.MIN_VALUE;
    /** The top of the isle or table over each column. */
    private final int[] overs = new int[256];
    /** The columns a stem or a foot stands in, which are dressed already from top to bottom. */
    private final boolean[] dressed = new boolean[256];

    /** Closes a cave or a ravine that has opened under a landing pad. Gives back the ground's top block. */
    private int mendPad(int x, int z, int top) {
        for (var pad : ground.script().pads()) {
            int dx = x - pad.x(), dz = z - pad.z(), keep = pad.radius() + 2;
            if (dx * dx + dz * dz > keep * keep) continue;
            int level = (int) Math.floor(ground.height(x, z)) - 1;
            for (int y = top + 1; y <= level; y++) this.level.setBlock(pos.set(x, y, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            return Math.max(top, level);
        }
        return top;
    }

    /**
     * Down from the surface: the top blocks, three of what lies under them, then the planet's bands of rock for as far
     * as a cliff here is open to the air. Air, fluids and bedrock are passed over.
     */
    private void paint(int x, int z, int top, DressingField.Surface s, int cliffFoot) {
        int under = s.under().isEmpty() ? 0 : 3, laid = 0;
        for (int y = top; y > level.getMinBuildHeight() && (laid < s.depth() + under && y > top - s.depth() - under - 8 || y >= cliffFoot); y--) {
            BlockState there = level.getBlockState(pos.set(x, y, z));
            if (there.isAir() || !there.getFluidState().isEmpty() || there.is(Blocks.BEDROCK)) continue;
            String block = laid < s.depth() ? s.top() : laid < s.depth() + under && y > top - s.depth() - under - 8 ? s.under() : Dressing.BANDS;
            if (block.equals(Dressing.BANDS)) block = dress.band(s.region(), x, y, z);
            if (!block.isEmpty()) level.setBlock(pos, state(block), Block.UPDATE_CLIENTS);
            laid++;
        }
    }

    /** Builds the part of a rock or a plant that lies in this chunk. */
    private void stand(Thing thing, int footX, int footZ, int size, long seed) {
        int reach = Thing.REACH;
        if (footX + reach < x0 || footX - reach > x0 + 15 || footZ + reach < z0 || footZ - reach > z0 + 15) return;
        int foot = generator.getBaseHeight(footX, footZ, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
        for (Rise r : recipe == null ? List.<Rise>of() : recipe.depth().rises()) if (r.covers(footX, footZ) && r.solid(footX, foot - 1, footZ) && (thing.wet() || !r.ground())) return;
        // A cave has opened under it.
        if (foot < ground.height(footX, footZ) - 6) return;
        BlockState body = state(thing.body()), accent = thing.accent().isEmpty() ? body : state(thing.accent());
        ThingShapes.build(thing.shape(), size, seed, (dx, dy, dz, tip) -> {
            int x = footX + dx, y = foot + dy, z = footZ + dz;
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15 || y <= level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return;
            if (level.getBlockState(pos.set(x, y, z)).canBeReplaced()) level.setBlock(pos, tip ? accent : body, Block.UPDATE_CLIENTS);
        });
    }

    /** Sets one small plant, where such a plant can live. */
    private void sprout(Thing thing, int x, int z) {
        BlockState plant = state(thing.body());
        int column = (x & 15) << 4 | z & 15;
        pos.set(x, (rises.isEmpty() || overs[column] == NONE ? tops[column] : overs[column]) + 1, z);
        if (!level.getBlockState(pos).isAir() || !plant.canSurvive(level, pos)) return;
        if (!plant.hasProperty(net.minecraft.world.level.block.DoublePlantBlock.HALF)) {
            level.setBlock(pos, plant, Block.UPDATE_CLIENTS);
        } else if (level.getBlockState(pos.above()).isAir()) {
            net.minecraft.world.level.block.DoublePlantBlock.placeAt(level, plant, pos.immutable(), Block.UPDATE_CLIENTS);
        }
    }
}
