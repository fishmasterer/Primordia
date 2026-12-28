package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownGround;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The citizens make the town look like one ({@link TownDress}): every 5 seconds a few blocks of the Hall on the ground
 * kept for it, a few columns of the square's paving and the avenues' kerbs, and one lamp, tree or stall. It is all free,
 * goes up by itself, and only ever stands on open or natural ground or on what the citizens put there before: a player's
 * own blocks stay, and a Hall whose ground isn't clear waits. When the town grows or picks another palette, the same
 * pass turns the old Hall, paving and lamps into the new ones.
 */
public final class TownDressLayer {
    private TownDressLayer() {}

    /** With nothing left to do, a town is looked over again after this many ticks. */
    static final int REST = 1200;
    /** Passes {@link #finish} makes at most: one puts up a single ornament. */
    private static final int FINISH_PASSES = 200;

    /** What a town's last pass was for, when to look again, and why the Hall can't go up, and what of that its leader has heard. */
    private static final class Pass {
        String key = "";
        long rest;
        String told = "";
        Optional<HallGround.Blocked> blocked = Optional.empty();
        /** How much of the Hall stands, in hundredths, while the citizens are at it; -1 when they aren't. */
        int rising = -1;
        /** The leader has heard that this Hall is going up. */
        boolean toldRising;
    }

    /** A Hall that stands but for this many hundredths is being mended, not built: no news. */
    private static final int MENDING = 90;

    private static final ServerScoped<Map<UUID, Pass>> PASSES = ServerScoped.of(() -> new HashMap<>()); // memory-only: when each town is next looked over

    /**
     * The Hall of a palette and size.
     *
     * @param earlier  what the smaller Halls and the other looks' put at each spot, which this one may take
     * @param outgrown blocks of those where this one has nothing
     * @param crown    what this size has over the one before, by which a standing Hall is known
     */
    record Hall(CityBuilder.Plan plan, List<TownWall.Spot> spots, Map<Long, Set<String>> earlier, List<TownWall.Spot> outgrown, List<TownWall.Spot> crown) {}

    /** The ornaments of a palette and size, what else may stand at their spots, and every other look's. */
    record Ornaments(List<TownDress.Ornament> now, Map<Long, Set<String>> earlier, List<TownDress.Ornament> others) {}

    private static final ServerScoped<Map<String, Hall>> HALLS = ServerScoped.of(() -> new HashMap<>()); // memory-only: worked out from the palette
    private static final ServerScoped<Map<String, Ornaments>> ORNAMENTS = ServerScoped.of(() -> new HashMap<>()); // memory-only: worked out from the palette

    /** The Hall of a stage ({@link TownDress#stage}) with a street of {@code tier} through it. */
    static Hall hallOf(String palette, List<String> looks, int stage, int tier) {
        return HALLS.get().computeIfAbsent(palette + "/" + stage + "/" + tier + "/" + looks, key -> {
            CityBuilder.Plan now = TownDress.hall(TownWall.kit(palette), stage, tier);
            Map<Long, Set<String>> earlier = new HashMap<>();
            Map<Long, TownWall.Spot> outgrown = new java.util.LinkedHashMap<>();
            for (int s = 1; s <= stage; s++) {
                for (String look : looks) TownDress.hall(TownWall.kit(look), s, tier).forEach((x, y, z, b) -> {
                    if (TownWall.isAir(b)) return;
                    earlier.computeIfAbsent(CityBuilder.Plan.keyOf(x, y, z), k -> new HashSet<>()).add(TownWall.id(b));
                    if (now.get(x, y, z) == null) outgrown.putIfAbsent(CityBuilder.Plan.keyOf(x, y, z), new TownWall.Spot(x, y, z, b));
                });
            }
            List<TownWall.Spot> spots = TownDress.hallSpots(now), crown = new ArrayList<>();
            CityBuilder.Plan smaller = stage == 1 ? null : TownDress.hall(TownWall.kit(palette), stage - 1, tier);
            for (TownWall.Spot s : spots)
                if (s.y() > 0 && !TownWall.isAir(s.block()) && (smaller == null || smaller.get(s.x(), s.y(), s.z()) == null)) crown.add(s);
            return new Hall(now, spots, earlier, List.copyOf(outgrown.values()), crown);
        });
    }

    static Ornaments ornamentsOf(String palette, List<String> looks, CitySize size, int townLevel) {
        return ORNAMENTS.get().computeIfAbsent(palette + "/" + size + "/" + townLevel + "/" + looks, key -> {
            List<TownDress.Ornament> others = new ArrayList<>();
            Map<Long, Set<String>> earlier = new HashMap<>();
            for (String look : looks) for (TownDress.Ornament o : TownDress.ornaments(TownWall.kit(look), size, townLevel)) {
                others.add(o);
                for (TownWall.Spot s : o.spots()) earlier.computeIfAbsent(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z()), k -> new HashSet<>()).add(TownWall.id(s.block()));
            }
            return new Ornaments(TownDress.ornaments(TownWall.kit(palette), size, townLevel), earlier, others);
        });
    }

    static void lay(MinecraftServer server) {
        if (!TownRefits.on()) return;
        for (Town t : TownSavedData.get(server).all()) {
            ServerLevel level = Towns.levelOf(server, t);
            if (level == null || !level.hasChunkAt(Towns.hallOf(t))) continue;
            Pass pass = PASSES.get().computeIfAbsent(t.id(), k -> new Pass());
            String key = TownBuildings.palette(server, t, level, Towns.hallOf(t)) + "/" + Towns.size(server, t) + "/" + t.level() + "/" + t.hall();
            long now = level.getGameTime();
            if (key.equals(pass.key) && now < pass.rest) continue;
            pass.key = key;
            if (layFor(server, t, TownDress.HALL_PER_PASS) == 0) pass.rest = now + REST;
        }
    }

    /** One pass for one town: up to {@code budget} blocks of the Hall, its share of paving, and an ornament. Returns the blocks changed. */
    public static int layFor(MinecraftServer server, Town town, int budget) {
        return layFor(server, town, budget, TownDress.PAVING_PER_PASS);
    }

    private static int layFor(MinecraftServer server, Town town, int budget, int paving) {
        if (Towns.sizeState(server, town).citizens() == 0) return 0;
        ServerLevel level = Towns.levelOf(server, town);
        BlockPos hall = Towns.hallOf(town);
        if (level == null || !level.hasChunkAt(hall)) return 0;
        String palette = TownBuildings.palette(server, town, level, hall);
        List<String> looks = looks(level, town, hall);
        CitySize size = Towns.size(server, town);
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        int done = raiseHall(server, level, town, hall, palette, looks, size, land, budget);
        done += pave(server, level, town, hall, palette, looks, size, land, paving);
        done += ornament(server, level, town, hall, palette, looks, size, land);
        done += honour(server, level, town, hall, land);
        return done;
    }

    /** The palettes the town could have stood in before: every look in its biome, and in the style of its land. */
    static List<String> looks(ServerLevel level, Town town, BlockPos hall) {
        List<String> out = new ArrayList<>();
        Set<String> lands = new java.util.TreeSet<>(List.of(TownBuildings.landAt(level, hall), TownSavedData.get(level.getServer()).dress(town.id()).land()));
        lands.remove("");
        for (String land : lands) for (CityKit.Look l : CityKit.Look.values()) out.add(dev.primordia.core.civ.TownForms.paletteOn(land, l, null));
        for (CityKit.Look l : CityKit.Look.values()) out.add(TownBuildings.palette(level, hall, l));
        return out;
    }

    static boolean ours(MinecraftServer server, ServerLevel level, BlockPos at, Claimant land) {
        return level.hasChunkAt(at) && Claims.ownerAt(server, level.dimension(), at).filter(land::equals).isPresent();
    }

    private static boolean known(Set<String> ids, String have) {
        if (ids == null) return false;
        for (String id : ids) if (TownWall.sameButColour(id, have)) return true;
        return false;
    }

    private static boolean street(String id) {
        if (TownStreets.tierOf(id) >= 0) return true;
        for (int t = 0; t <= 2; t++) if (id.equals(TownStreets.slab(t)) || id.equals(TownStreets.deck(t)) || id.equals(TownStreets.fill(t))) return true;
        return false;
    }

    // ---- the Hall -------------------------------------------------------------------------------------------------

    /** The size of Hall to build: the town's, or the bigger one that already stands if the town has shrunk since. */
    static Hall standing(ServerLevel level, BlockPos hall, String palette, List<String> looks, int stage, int tier) {
        for (int i = TownDress.STAGES; i > stage; i--) {
            Hall big = hallOf(palette, looks, i, 2); // it had its street paved when it went up
            if (share(level, hall, big) >= 0.5) return big;
        }
        return hallOf(palette, looks, stage, tier);
    }

    /** How much of what a Hall has over the size before it stands, in any look. */
    private static double share(ServerLevel level, BlockPos hall, Hall h) {
        int up = 0;
        for (TownWall.Spot s : h.crown())
            if (known(h.earlier().get(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z())), TownWallLayer.id(level.getBlockState(at(hall, s))))) up++;
        return h.crown().isEmpty() ? 0 : up / (double) h.crown().size();
    }

    static BlockPos at(BlockPos hall, TownWall.Spot s) {
        return new BlockPos(hall.getX() + s.x(), hall.getY() - 1 + s.y(), hall.getZ() + s.z());
    }

    /** Keeps why the Hall can't go up, for the Town page, and tells the leader when it is something new. Returns the blocks changed. */
    private static int blocked(MinecraftServer server, Town town, Pass pass, Optional<HallGround.Blocked> why) {
        pass.blocked = why;
        if (why.isEmpty()) {
            pass.told = "";
            return 0;
        }
        HallGround.Blocked b = why.get();
        ServerPlayer leader = server.getPlayerList().getPlayer(town.leader());
        String key = b.why() + b.what() + b.at();
        if (leader != null && !pass.told.equals(key)) {
            pass.told = key;
            Notify.event(leader, "town", "civ.town_dress.hall_" + b.why().id, town.name(), b.what(), b.at().getX(), b.at().getY(), b.at().getZ());
        }
        return b.why() == HallGround.Why.MOVING ? 1 : 0;
    }

    /** Why a town's Hall can't go up, as its citizens last found it; empty when it stands or they are at it. */
    static Optional<HallGround.Blocked> blocked(UUID town) {
        Pass pass = PASSES.get().get(town);
        return pass == null ? Optional.empty() : pass.blocked;
    }

    /** How much of a town's Hall stands, in hundredths, while its citizens are building it; empty when they aren't. */
    static Optional<Integer> rising(UUID town) {
        Pass pass = PASSES.get().get(town);
        return pass == null || pass.rising < 0 ? Optional.empty() : Optional.of(pass.rising);
    }

    /** Whether any of a town's Hall is up, so its ground stays as it is. */
    static boolean hallBegun(MinecraftServer server, ServerLevel level, Town town) {
        BlockPos hall = Towns.hallOf(town);
        return share(level, hall, hallOf(TownBuildings.palette(server, town, level, hall), looks(level, town, hall), 1, 0)) >= 0.02;
    }

    /** Whether the Hall of the town's size stands, but for a few blocks. */
    public static boolean hallStands(MinecraftServer server, Town town) {
        ServerLevel level = Towns.levelOf(server, town);
        BlockPos hall = Towns.hallOf(town);
        CitySize size = Towns.size(server, town);
        return level != null && share(level, hall, hallOf(TownBuildings.palette(server, town, level, hall), looks(level, town, hall), TownDress.stage(size, town.level()), TownStreets.tier(size, town.level()))) > 0.95;
    }

    /** Keeps how far the Hall is for the Town page, and tells the leader where it goes up when it starts and once it stands. */
    private static void progress(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, Pass pass, Hall h, boolean working) {
        if (!working) {
            if (pass.toldRising) tell(server, town, "civ.town_dress.hall_stands");
            pass.rising = -1;
            pass.toldRising = false;
            return;
        }
        int all = 0, up = 0;
        for (TownWall.Spot s : h.spots()) {
            if (TownWall.isAir(s.block())) continue;
            all++;
            if (Building.matches(level, at(hall, s), s.block())) up++;
        }
        pass.rising = all == 0 ? -1 : up * 100 / all;
        if (pass.toldRising || pass.rising >= MENDING) return;
        pass.toldRising = true;
        tell(server, town, "civ.town_dress.hall_rising");
    }

    private static void tell(MinecraftServer server, Town town, String key) {
        ServerPlayer leader = server.getPlayerList().getPlayer(town.leader());
        if (leader != null) Notify.event(leader, "town", key, town.name());
    }

    /**
     * Puts up a town's Hall, square, streets and lamps now, for the Test menu's towns. A camp hut the citizens move off
     * the Hall's ground is raised again at once, as they move only one at a time.
     */
    public static void finish(MinecraftServer server, Town town) {
        ServerLevel level = Towns.levelOf(server, town);
        if (level == null) return;
        PASSES.get().computeIfAbsent(town.id(), k -> new Pass()).toldRising = true; // only that it stands
        TownGroundLayer.finish(server, town);
        for (int i = 0; i < FINISH_PASSES; i++) {
            int done = layFor(server, town, Integer.MAX_VALUE, Integer.MAX_VALUE) + TownStreetLayer.layFor(server, town, Integer.MAX_VALUE);
            if (blocked(town.id()).filter(b -> b.why() == HallGround.Why.MOVING).isPresent())
                for (WorkOrder o : List.copyOf(WorkData.get(server).board().open(Owner.settlement(town.id())))) Building.finishNow(level, o);
            if (done == 0) return;
        }
    }

    private static int raiseHall(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, String palette, List<String> looks, CitySize size,
                                 Claimant land, int budget) {
        for (int x : new int[] {CityGrid.HALL_X0 - 1, CityGrid.HALL_X1 + 1})
            for (int z : new int[] {CityGrid.HALL_Z0 - 1, CityGrid.HALL_Z1 + 1}) if (!level.hasChunkAt(hall.offset(x, 0, z))) return 0;
        Pass pass = PASSES.get().computeIfAbsent(town.id(), k -> new Pass());
        Optional<HallGround.Blocked> off = HallGround.unclaimed(server, level, town, hall, land);
        if (off.isPresent()) return blocked(server, town, pass, off);
        if (!TownGroundLayer.ready(server, town, -CityGrid.HALL_Z0) && !hallBegun(server, level, town)) return 0; // the square is levelled first
        Hall h = standing(level, hall, palette, looks, TownDress.stage(size, town.level()), TownStreets.tier(size, town.level()));
        int done = 0;
        if (share(level, hall, hallOf(palette, looks, 1, 0)) < 0.02) {
            Optional<HallGround.Blocked> why = HallGround.blocked(server, level, town, hall, h);
            if (why.isPresent()) return blocked(server, town, pass, why);
            clearTrees(level, hall);
        }
        blocked(server, town, pass, Optional.empty());
        CityKit kit = TownWall.kit(palette);
        for (TownWall.Spot s : h.outgrown()) {
            BlockPos at = at(hall, s);
            if (!known(h.earlier().get(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z())), TownWallLayer.id(level.getBlockState(at)))) continue;
            if (TownRefits.holdsSomething(level, at)) continue;
            level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        }
        // A dip under the Hall gets a stone base, as the wall's towers have, on the ground or down to where it is too deep.
        for (int x = CityGrid.HALL_X0; x <= CityGrid.HALL_X1; x++)
            for (int z = CityGrid.HALL_Z0; z <= CityGrid.HALL_Z1; z++)
                for (int y = -1; y >= -TownDress.MAX_DIP && done < budget; y--) {
                    BlockPos at = hall.offset(x, y - 1, z);
                    BlockState have = level.getBlockState(at);
                    if (!have.canBeReplaced() && !have.is(BlockTags.LEAVES)) break;
                    if (put(level, at, kit.stone().at(x, y, z))) done++;
                }
        boolean working = done >= budget; // the base under a dip can take whole passes
        for (TownWall.Spot s : h.spots()) {
            if (done >= budget) break;
            BlockPos at = at(hall, s);
            if (Building.matches(level, at, s.block())) continue;
            if (!may(level, at, s, h.earlier())) continue;
            if (put(level, at, s.block())) {
                done++;
                working = true;
            }
        }
        if (working) TownGroundLayer.show(level, town.id(), hall.offset((int) (level.getGameTime() / 100 % 7) * 2 - 6, 0, CityGrid.HALL_Z1 + 1), dev.primordia.core.anim.Activity.HAMMER);
        progress(server, level, town, hall, pass, h, working);
        // The Hall Desk, once the ground floor stands (Town Hall design, step 4).
        if (HallDesk.set(server, level, town, hall, share(level, hall, hallOf(palette, looks, 1, 0)))) done++;
        // A rise standing over the finished floor, beside what the plan fills or empties itself.
        for (int x = CityGrid.HALL_X0; x <= CityGrid.HALL_X1; x++)
            for (int z = CityGrid.HALL_Z0; z <= CityGrid.HALL_Z1; z++)
                for (int y = 1; y <= TownDress.MAX_RISE && done < budget; y++) {
                    if (h.plan().get(x, y, z) != null) continue;
                    BlockPos at = hall.offset(x, y - 1, z);
                    if (!level.getBlockState(at).isAir() && TownStreets.natural(TownWallLayer.id(level.getBlockState(at))) && put(level, at, Blueprint.AIR)) done++;
                }
        return done;
    }

    /** Whether the Hall may take a block: open or natural ground, its own turned wrong, an earlier Hall's, or the street through it. */
    static boolean may(ServerLevel level, BlockPos at, TownWall.Spot s, Map<Long, Set<String>> earlier) {
        BlockState have = level.getBlockState(at);
        if (have.isAir() || have.canBeReplaced() || TribeHuts.clearable(have)) return true;
        String id = TownWallLayer.id(have);
        if (TownStreets.natural(id) || TownDress.inPassage(s.x(), s.z()) && street(id)) return true;
        return (id.equals(TownWall.id(s.block())) || known(earlier.get(CityBuilder.Plan.keyOf(s.x(), s.y(), s.z())), id)) && !TownRefits.holdsSomething(level, at);
    }

    /** Whether a log or leaves belong to a tree that grew there, not to something a player built. */
    static boolean tree(ServerLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        if (s.is(BlockTags.LEAVES)) return true;
        if (!Building.treePart(s)) return false;
        for (BlockPos up = at; up.getY() < at.getY() + Building.CLEAR_ABOVE; up = up.above()) {
            for (BlockPos n : BlockPos.betweenClosed(up.offset(-1, 0, -1), up.offset(1, 1, 1))) {
                BlockState leaf = level.getBlockState(n);
                if (leaf.is(BlockTags.LEAVES) && !(leaf.hasProperty(LeavesBlock.PERSISTENT) && leaf.getValue(LeavesBlock.PERSISTENT))) return true;
            }
            if (!level.getBlockState(up).is(BlockTags.LOGS)) return false;
        }
        return false;
    }

    private static void clearTrees(ServerLevel level, BlockPos hall) {
        List<BlockPos> gone = new ArrayList<>();
        for (int x = CityGrid.HALL_X0 - 1; x <= CityGrid.HALL_X1 + 1; x++)
            for (int z = CityGrid.HALL_Z0 - 1; z <= CityGrid.HALL_Z1 + 1; z++)
                for (int y = 0; y <= Building.CLEAR_ABOVE; y++) {
                    BlockPos at = hall.offset(x, y, z);
                    if (level.isLoaded(at) && tree(level, at)) gone.add(at);
                }
        for (BlockPos at : gone) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Sets one block, joined to its neighbours. Not into someone standing there: that one waits. */
    private static boolean put(ServerLevel level, BlockPos at, String block) {
        if (TownWall.isAir(block)) return level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        Optional<BlockState> want = Building.stateOf(block);
        if (want.isEmpty()) return false;
        if (!want.get().getCollisionShape(level, at).isEmpty() && !level.getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) return false;
        BlockState joined = Block.updateFromNeighbourShapes(want.get(), level, at);
        return level.setBlock(at, joined.isAir() ? want.get() : joined, Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
    }

    // ---- the square and the kerbs -----------------------------------------------------------------------------------

    private static int pave(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, String palette, List<String> looks, CitySize size, Claimant land, int budget) {
        CityKit kit = TownWall.kit(palette);
        List<CityKit> others = looks.stream().map(TownWall::kit).toList();
        int done = 0;
        for (int[] c : TownDress.squareCells()) {
            if (done >= budget) return done;
            if (!TownGroundLayer.ready(server, town, TownGround.out(c[0], c[1]))) continue;
            BlockPos at = top(server, level, hall, c, land);
            if (at == null) continue;
            String have = TownWallLayer.id(level.getBlockState(at)), want = kit.townSquare(c[0], c[1]);
            if (have.equals(TownWall.id(want))) continue;
            if (!TownStreets.replaces(have, 2) && others.stream().noneMatch(o -> have.equals(TownWall.id(o.townSquare(c[0], c[1]))))) continue;
            if (put(level, at, want)) {
                done++;
                TownGroundLayer.show(level, town.id(), at.above(), dev.primordia.core.anim.Activity.PAVE);
            }
        }
        for (int[] c : TownDress.kerbCells(size, town.level())) {
            if (done >= budget) return done;
            if (!TownGroundLayer.ready(server, town, TownGround.out(c[0], c[1]))) continue;
            BlockPos at = top(server, level, hall, c, land);
            if (at == null) continue;
            String have = TownWallLayer.id(level.getBlockState(at)), want = kit.townKerb();
            if (have.equals(TownWall.id(want))) continue;
            if (!have.equals(TownStreets.block(2)) && others.stream().noneMatch(o -> have.equals(TownWall.id(o.townKerb())))) continue;
            if (put(level, at, want)) {
                done++;
                TownGroundLayer.show(level, town.id(), at.above(), dev.primordia.core.anim.Activity.PAVE);
            }
        }
        return done;
    }

    /** The ground at the top of a column, with only plants, leaves and the citizens' slabs over it; null where it isn't theirs to pave. */
    private static BlockPos top(MinecraftServer server, ServerLevel level, BlockPos hall, int[] c, Claimant land) {
        BlockPos column = hall.offset(c[0], 0, c[1]);
        if (!ours(server, level, column, land)) return null;
        Optional<TownStreetLayer.Column> col = TownStreetLayer.survey(level, column.getX(), column.getZ(), hall.getY());
        return col.isEmpty() || col.get().water() || col.get().trunk() ? null : column.atY(col.get().top());
    }

    // ---- lamps, trees and the stall -----------------------------------------------------------------------------------

    /** Puts up the first ornament that isn't there and has room, whole; or takes down one of another look. Returns the blocks changed. */
    private static int ornament(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, String palette, List<String> looks, CitySize size, Claimant land) {
        Ornaments all = ornamentsOf(palette, looks, size, town.level());
        Set<Long> kept = new HashSet<>();
        for (TownDress.Ornament o : all.now()) kept.add(TownWall.key(o.x(), o.z()));
        for (TownDress.Ornament o : all.others()) {
            if (kept.contains(TownWall.key(o.x(), o.z()))) continue; // the new one takes its place
            Optional<BlockPos> base = base(server, level, hall, o, land);
            if (base.isPresent()) return takeDown(level, base.get(), o, Set.of());
        }
        for (TownDress.Ornament o : all.now()) {
            BlockPos column = hall.offset(o.x(), 0, o.z());
            if (!TownGroundLayer.ready(server, town, TownGround.out(o.x(), o.z()) + 2)) continue;
            if (!ours(server, level, column, land) || !level.hasChunksAt(column.offset(-4, 0, -4), column.offset(4, 0, 4)) || base(server, level, hall, o, land).isPresent()) continue;
            // One of another look standing in its place shows the ground under it; else it is the top of the column.
            BlockPos ground = null;
            TownDress.Ornament old = null;
            for (TownDress.Ornament x : all.others()) if (x.x() == o.x() && x.z() == o.z() && old == null) {
                ground = base(server, level, hall, x, land).orElse(null);
                if (ground != null) old = x;
            }
            if (ground == null) {
                ground = top(server, level, hall, new int[] {o.x(), o.z()}, land);
                if (ground == null || Math.abs(ground.getY() - hall.getY() + 1) > TownDress.ORNAMENT_REACH) continue;
            }
            if (!room(level, ground, o, old)) continue;
            int done = old == null ? 0 : takeDown(level, ground, old, Set.of());
            Set<CityPlan.Plot> taken = new HashSet<>();
            for (var b : TownSavedData.get(server).buildings(town.id())) taken.addAll(b.plots());
            for (TownWall.Spot s : o.spots()) {
                BlockPos at = spot(ground, o, s);
                if (TownDress.Ornament.leaf(s) && (!level.getBlockState(at).canBeReplaced()
                        || CityPlan.plotAt(s.x(), s.z(), CitySize.GREAT_CITY.rings).filter(taken::contains).isPresent())) continue;
                if (put(level, at, s.block())) done++;
            }
            if (done > 0) return done;
        }
        return 0;
    }

    /** The ornament of the town's that stands over a column, with the y of the ground it stands on. */
    private static Optional<Map.Entry<TownDress.Ornament, BlockPos>> over(MinecraftServer server, ServerLevel level, Town town, int dx, int dz) {
        BlockPos hall = Towns.hallOf(town);
        Ornaments all = ornamentsOf(TownBuildings.palette(server, town, level, hall), looks(level, town, hall), Towns.size(server, town), town.level());
        Claimant land = new Claimant(Claimant.SETTLEMENT, town.id());
        for (List<TownDress.Ornament> of : List.of(all.now(), all.others())) for (TownDress.Ornament o : of) {
            if (Math.abs(o.x() - dx) > 4 || Math.abs(o.z() - dz) > 4 || o.spots().stream().noneMatch(s -> s.x() == dx && s.z() == dz && !TownDress.Ornament.leaf(s))) continue;
            Optional<BlockPos> base = base(server, level, hall, o, land);
            if (base.isPresent()) return Optional.of(Map.entry(o, base.get()));
        }
        return Optional.empty();
    }

    /** The y of the ground of a column whose top solid block is at {@code y}: under a lamp, tree or stall of the town's, if one stands there. */
    static int under(MinecraftServer server, ServerLevel level, Town town, int dx, int dz, int y) {
        CityGrid.Part part = CityGrid.partAt(dx, dz);
        if (part != CityGrid.Part.SQUARE && part != CityGrid.Part.VERGE) return y;
        if (level.getBlockState(Towns.hallOf(town).offset(dx, 0, dz).atY(y)).isSolidRender(level, Towns.hallOf(town).offset(dx, 0, dz).atY(y))) return y;
        return over(server, level, town, dx, dz).map(e -> e.getValue().getY()).orElse(y);
    }

    /** Takes down the lamp, tree or stall over a column, as its ground is about to change; it is put up again after. */
    static void takeUp(MinecraftServer server, ServerLevel level, Town town, int dx, int dz, int y) {
        if (!level.getBlockState(Towns.hallOf(town).offset(dx, 0, dz).atY(y + 1)).isAir()) over(server, level, town, dx, dz).ifPresent(e -> takeDown(level, e.getValue(), e.getKey(), Set.of()));
    }

    // ---- the Totem's step --------------------------------------------------------------------------------------------

    /** How far a step round the Totem reaches. */
    private static final int STEP = 2;

    /** What a spot of the Totem's step is made of: a low step of stone with a lantern on each corner. */
    private static List<String> honour(int dx, int dz) {
        if (dx == 0 && dz == 0) return List.of();
        return Math.abs(dx) == STEP && Math.abs(dz) == STEP ? List.of("minecraft:stone_bricks", "minecraft:lantern[hanging=false]") : List.of("minecraft:stone_brick_slab[type=bottom]");
    }

    /** The Totem of a town whose citizens level it, if it stands in the square. */
    private static Optional<BlockPos> honoured(MinecraftServer server, Town town, BlockPos hall) {
        if (!TownGroundLayer.levels(server, town)) return Optional.empty();
        return TribeSavedData.get(server).get(town.id()).filter(t -> t.totem().dim().equals(town.hall().dim())).map(t -> new BlockPos(t.totem().x(), t.totem().y(), t.totem().z()))
                .filter(t -> TownGround.out(t.getX() - hall.getX(), t.getZ() - hall.getZ()) <= CityGrid.SQUARE - STEP);
    }

    /** Lays the step round the Totem once the square is level. Whatever stands there stays, and that spot is left open. Returns the blocks changed. */
    private static int honour(MinecraftServer server, ServerLevel level, Town town, BlockPos hall, Claimant land) {
        Optional<BlockPos> totem = honoured(server, town, hall).filter(t -> TownGroundLayer.ready(server, town, CityGrid.SQUARE));
        if (totem.isEmpty()) return 0;
        int done = 0;
        for (int dx = -STEP; dx <= STEP; dx++) for (int dz = -STEP; dz <= STEP; dz++) {
            BlockPos at = totem.get().offset(dx, 0, dz);
            if (!ours(server, level, at, land) || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) continue;
            for (String b : honour(dx, dz)) {
                if (level.getBlockState(at).isAir()) {
                    if (!put(level, at, b)) break;
                    done++;
                } else if (!Building.matches(level, at, b)) break;
                at = at.above();
            }
        }
        return done;
    }

    private static BlockPos spot(BlockPos ground, TownDress.Ornament o, TownWall.Spot s) {
        return ground.offset(s.x() - o.x(), s.y(), s.z() - o.z());
    }

    /** The ground an ornament stands on, if all of it but its leaves is there. */
    private static Optional<BlockPos> base(MinecraftServer server, ServerLevel level, BlockPos hall, TownDress.Ornament o, Claimant land) {
        TownWall.Spot foot = foot(o);
        BlockPos column = hall.offset(foot.x(), 0, foot.z());
        if (!ours(server, level, column, land)) return Optional.empty();
        int g = hall.getY() - 1;
        for (int y = g - TownDress.ORNAMENT_REACH; y <= g + TownDress.ORNAMENT_REACH; y++) {
            BlockPos ground = hall.offset(o.x(), 0, o.z()).atY(y);
            if (!same(level, spot(ground, o, foot), foot)) continue;
            boolean whole = true;
            for (TownWall.Spot s : o.spots()) if (!TownDress.Ornament.leaf(s) && !same(level, spot(ground, o, s), s)) { whole = false; break; }
            if (whole) return Optional.of(ground);
        }
        return Optional.empty();
    }

    private static TownWall.Spot foot(TownDress.Ornament o) {
        for (TownWall.Spot s : o.spots()) if (!TownDress.Ornament.leaf(s)) return s;
        return o.spots().get(0);
    }

    private static boolean same(ServerLevel level, BlockPos at, TownWall.Spot s) {
        return TownWallLayer.id(level.getBlockState(at)).equals(TownWall.id(s.block()));
    }

    /** Whether an ornament has room and something solid to stand on, not counting the one it replaces. */
    private static boolean room(ServerLevel level, BlockPos ground, TownDress.Ornament o, TownDress.Ornament old) {
        Set<BlockPos> going = new HashSet<>();
        if (old != null) for (TownWall.Spot s : old.spots()) if (same(level, spot(ground, old, s), s)) going.add(spot(ground, old, s));
        for (TownWall.Spot s : o.spots()) {
            if (TownDress.Ornament.leaf(s)) continue;
            BlockPos at = spot(ground, o, s);
            BlockState have = level.getBlockState(at);
            if (!going.contains(at) && (!have.canBeReplaced() || !have.getFluidState().isEmpty())) return false;
            if (s.y() != 1) continue;
            BlockState under = level.getBlockState(at.below());
            if (!under.isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP) || under.is(BlockTags.LEAVES)) return false;
        }
        return true;
    }

    private static int takeDown(ServerLevel level, BlockPos ground, TownDress.Ornament o, Set<Long> keep) {
        int done = 0;
        for (int i = o.spots().size() - 1; i >= 0; i--) {
            TownWall.Spot s = o.spots().get(i);
            BlockPos at = spot(ground, o, s);
            if (!same(level, at, s) || TownRefits.holdsSomething(level, at)) continue;
            if (put(level, at, Blueprint.AIR)) done++;
        }
        return done;
    }

    // ---- no free blocks and no free mood -----------------------------------------------------------------------------

    /**
     * Whether a block is part of what citizens put up for free round any town here (its Hall, wall, paving and
     * ornaments). Breaking one drops nothing: they put it back, so a drop would be an endless supply.
     */
    public static boolean dressing(ServerLevel level, BlockPos pos, BlockState state) {
        for (Town t : TownSavedData.get(level.getServer()).all()) {
            BlockPos hall = Towns.hallOf(t);
            if (!near(level, t, hall, pos)) continue;
            if (dressing(level, t, hall, pos, state)) return true;
            int x = pos.getX() - hall.getX(), z = pos.getZ() - hall.getZ(), y = pos.getY() - hall.getY() + 1;
            if (TownWallLayer.work(level.getServer(), level, t, Towns.size(level.getServer(), t)).filter(w -> w.has(x, y, z, TownWallLayer.id(state))).isPresent()) return true;
        }
        return false;
    }

    private static boolean near(ServerLevel level, Town t, BlockPos hall, BlockPos pos) {
        return t.hall().dim().equals(level.dimension().location().toString()) && level.hasChunkAt(hall)
                && Math.max(Math.abs(pos.getX() - hall.getX()), Math.abs(pos.getZ() - hall.getZ())) <= TownWall.farthest(Towns.size(level.getServer(), t)) && Math.abs(pos.getY() - hall.getY()) <= TownWall.REACH + 24;
    }

    /** Whether a block is part of one town's Hall, paving or ornaments: they please nobody by themselves ({@link Moods}). */
    static boolean dressing(ServerLevel level, Town t, BlockPos hall, BlockPos pos, BlockState state) {
        if (!TownRefits.on()) return false;
        int x = pos.getX() - hall.getX(), z = pos.getZ() - hall.getZ(), y = pos.getY() - hall.getY() + 1;
        String id = TownWallLayer.id(state), palette = TownBuildings.palette(level.getServer(), t, level, hall);
        List<String> looks = looks(level, t, hall);
        if (TownDress.onHall(x, z)) {
            Hall h = hallOf(palette, looks, TownDress.STAGES, 2);
            String want = h.plan().get(x, y, z);
            return want != null && TownWall.sameButColour(TownWall.id(want), id) || known(h.earlier().get(CityBuilder.Plan.keyOf(x, y, z)), id);
        }
        if (TownGroundLayer.holds(level.getServer(), level, t, pos, id)) return true;
        Optional<BlockPos> totem = honoured(level.getServer(), t, hall).filter(o -> TownGround.out(pos.getX() - o.getX(), pos.getZ() - o.getZ()) <= STEP);
        if (totem.isPresent()) {
            List<String> step = honour(pos.getX() - totem.get().getX(), pos.getZ() - totem.get().getZ());
            int up = pos.getY() - totem.get().getY();
            if (up >= 0 && up < step.size() && id.equals(TownWall.id(step.get(up)))) return true;
        }
        CityKit kit = TownWall.kit(palette);
        if (Math.max(Math.abs(x), Math.abs(z)) <= CityGrid.SQUARE && id.equals(TownWall.id(kit.townSquare(x, z)))) return true;
        if (id.equals(TownWall.id(kit.townKerb()))) for (int[] c : TownDress.kerbCells(Towns.size(level.getServer(), t), t.level())) if (c[0] == x && c[1] == z) return true;
        Ornaments all = ornamentsOf(palette, looks, Towns.size(level.getServer(), t), t.level());
        for (TownDress.Ornament o : all.now()) {
            if (Math.abs(o.x() - x) > 4 || Math.abs(o.z() - z) > 4) continue;
            for (TownWall.Spot s : o.spots()) {
                if (s.x() != x || s.z() != z || !TownWall.id(s.block()).equals(id)) continue;
                BlockPos ground = hall.offset(o.x(), 0, o.z()).atY(pos.getY() - s.y());
                TownWall.Spot foot = foot(o);
                if (foot.equals(s) || same(level, spot(ground, o, foot), foot)) return true;
            }
        }
        return false;
    }
}
