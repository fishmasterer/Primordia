package dev.primordia.neoforge.tribe;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.civ.TownWall;
import dev.primordia.core.tribe.CampDress;
import dev.primordia.core.tribe.CampLevel;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.voyage.Sculpt;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.PlacedGround;
import dev.primordia.neoforge.civ.TownGroundLayer;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import dev.primordia.neoforge.voyage.Sculpting;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The kin level their camp ({@link CampLevel}): first the gaps under a finished hut are filled, then the ground round the
 * Totem, the fire and the huts is cut and filled, the middle first. Whatever a player built stays, by the checks a town's
 * crew makes ({@link Sculpting.Crew}, {@link PlacedGround}), and so do trees, water and the way down into a mine. Each part is levelled once: holes dug there
 * later are left alone. When the tribe becomes a town its citizens go on with {@link TownGroundLayer}.
 *
 * <p>A new camp does this by itself. The chief of one that stood before is told once, and says yes at the Totem.
 *
 * <p>Kin with nothing else to do dig where they can be seen ({@link TownCrewGoal}). With none to spare for a minute of
 * daylight the work goes on without them.
 */
public final class CampLeveller {
    private CampLeveller() {}

    /** What a camp's chief said; TOLD is one who knows it can be done and hasn't answered. */
    static final int UNASKED = 0, YES = 1, NO = 2, TOLD = 3;
    private static final int PASS = 100, STROKE = 10, BLOCKS_PER_STROKE = 2, ALONE_PER_PASS = 15, ALONE_AFTER = 1200;
    /** How far round where one stands its shovel reaches. */
    private static final int ARM = 2;
    /** Looks at a column somebody stands on before it is left. */
    private static final int PATIENCE = 12;
    /** A camp with fewer uneven columns than this isn't worth asking about. */
    private static final int WORTH_ASKING = 12;
    private static final int LOOK = 20;
    /** How often columns somebody stood on are tried again at the end. */
    private static final int AGAIN = 3;
    /** This many columns of somebody's building round a new Totem, and the chief is asked first. */
    private static final int LIVED_IN = 8;

    /** Memory of a camp's work. */
    private static final class Work {
        List<int[]> left = List.of();
        final Map<Long, Integer> waits = new HashMap<>();
        final Set<Long> never = new HashSet<>();
        final Map<UUID, Hand> hands = new HashMap<>();
        /** The feet of each hut to fill under, by the name of its part, told apart once from what was dug under it. */
        final Map<Long, Set<BlockPos>> feet = new HashMap<>();
        boolean looked, dug;
        /** Times the columns somebody stood on were taken up again. */
        int again;
        long lastHand = -1, askAt;
    }

    /** @param dx the middle of what one digs, from the Totem */
    private record Hand(int dx, int dz, long at) {}

    private static final ServerScoped<Map<UUID, Work>> WORK = ServerScoped.of(HashMap::new); // memory-only: worked out again from the ground
    private static final ServerScoped<Set<UUID>> TESTED = ServerScoped.of(HashSet::new); // memory-only: camps a game test has levelled

    static void register() {
        WorldClock.every(PASS, server -> {
            WORK.get().keySet().removeIf(id -> TribeSavedData.get(server).get(id).isEmpty());
            for (Tribe t : TribeSavedData.get(server).all()) pass(server, t);
        });
        WorldClock.every(STROKE, CampLeveller::strokes);
    }

    private static Work work(Tribe t) {
        return WORK.get().computeIfAbsent(t.id(), k -> new Work());
    }

    // ---- the chief's word ---------------------------------------------------------------------------------------------

    /** Whether this camp may be levelled at all: under the sky, on dry land, and not a town. */
    private static boolean on(MinecraftServer server, ServerLevel level, Tribe t) {
        BlockPos totem = Tribes.totemPos(t);
        return (SharedTestWorld.is(server) ? TESTED.get().contains(t.id()) : PrimordiaConfig.get(PrimordiaConfig.CAMP_LOOK))
                && ground(level.getBlockState(new BlockPos(totem.getX(), base(level, totem), totem.getZ()))) && !TribeUpgradeData.hasTown(server, t.id()) && !CampGround.covered(level, totem) && !CampGround.wet(level, totem);
    }

    /** The y of the ground under a Totem, or under the Nest it stands on. */
    private static int base(ServerLevel level, BlockPos pole) {
        return pole.getY() - (level.getBlockEntity(pole.below()) instanceof NestBlockEntity ? 2 : 1);
    }

    private static boolean ground(BlockState s) {
        return s.getBlock() instanceof CampBlocks.Trodden || Sculpting.ground(s) && !s.is(BlockTags.LOGS);
    }

    /** A tribe is founded, or settles at a new place: its kin level the camp by themselves, or ask first where somebody has built already. */
    static void founded(ServerLevel level, TotemBlockEntity totem) {
        int built = 0, r = CampLevel.LEVEL + CampLevel.EASE;
        BlockPos pole = totem.getBlockPos();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            int x = pole.getX() + dx, z = pole.getZ() + dz, y = Sculpting.ground(level, x, z);
            if (y == Sculpt.NONE || Math.abs(dx) <= 1 && Math.abs(dz) <= 1) continue; // the Totem and its Nest
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            if (!ground(s) && !s.is(BlockTags.LOGS)) built++;
        }
        if (built < LIVED_IN) begin(totem);
    }

    /** From now on the kin level this camp. */
    static void begin(TotemBlockEntity totem) {
        totem.camp.level = YES;
        totem.camp.levelled.clear();
        totem.tribe().ifPresent(WORK.get()::remove); // what was worked out may be about another place
        totem.setChanged();
    }

    /** Whether the chief may still say yes. */
    static boolean asks(MinecraftServer server, Tribe t, TotemBlockEntity totem) {
        return totem.camp.level != YES && totem.getLevel() instanceof ServerLevel level && on(server, level, t);
    }

    static void answer(ServerPlayer p, Tribe t, TotemBlockEntity totem, boolean yes) {
        if (!asks(p.server, t, totem)) return;
        if (yes) {
            begin(totem);
            Notify.event(p, "tribe", "tribe.camp_level.starts", t.name());
        } else {
            totem.camp.level = NO;
            totem.setChanged();
        }
    }

    // ---- the ground ---------------------------------------------------------------------------------------------------

    private enum Dug { DONE, MOVED, OCCUPIED, NEVER }

    /** A finished hut: its level ground, and the cells of its lowest layer. */
    private record Hut(CampLevel.Pad pad, int y, Set<BlockPos> foot) {}

    /** One camp's ground, for one pass over it. Columns are blocks from the Totem. */
    private static final class Site {
        final ServerLevel level;
        final Tribe tribe;
        final TotemBlockEntity totem;
        final BlockPos pole;
        /** The y of the ground under the Totem, or under the Nest it stands on. */
        final int base;
        final CampLevel.Plan plan;
        final List<Hut> huts = new ArrayList<>();
        /** Parts of the plan that wait for their hut to be finished. */
        final Set<Long> later = new HashSet<>();
        private final Set<Long> built;

        Site(MinecraftServer server, ServerLevel level, Tribe t, TotemBlockEntity totem) {
            this.level = level;
            this.tribe = t;
            this.totem = totem;
            pole = Tribes.totemPos(t);
            base = base(level, pole);
            BlockPos fire = TribeLife.hearth(level, t);
            int fx = fire.getX() - pole.getX(), fz = fire.getZ() - pole.getZ();
            CampLevel.Pad hearth = fx == 0 && fz == 0 ? null : new CampLevel.Pad(fx, fz, fx, fz, fire.getY() - 1 - base, fx, fz);
            List<CampLevel.Pad> pads = new ArrayList<>();
            List<Integer> rising = new ArrayList<>();
            var board = WorkData.get(server).board();
            for (HutPlan h : TribeRoles.work(server, t).huts()) {
                Optional<WorkOrder> o = board.get(h.order()).filter(w -> !HutRooms.isRoom(w) && w.dimension().equals(t.totem().dim()));
                Optional<CampDress.Hut> at = o.flatMap(w -> CampLand.hut(w, h.kind(), pole));
                if (at.isEmpty()) continue;
                CampDress.Hut c = at.get();
                CampLevel.Pad pad = new CampLevel.Pad(c.x0(), c.z0(), c.x1(), c.z1(), o.get().y() - 1 - base, c.doorX(), c.doorZ());
                if (Math.hypot(pad.x0(), pad.z0()) > 2 * LOOK + 24) continue; // not in the camp
                pads.add(pad);
                if (!h.done()) rising.add(pads.size());
                else {
                    Set<BlockPos> foot = new HashSet<>();
                    for (BlockPos b : TribeHuts.hutBlocks(o.get())) if (b.getY() == o.get().y()) foot.add(b.immutable());
                    huts.add(new Hut(pad, o.get().y(), foot));
                }
            }
            plan = new CampLevel.Plan(hearth, pads);
            List<Long> keys = plan.keys(); // the circle's, then each hut's
            for (int i : rising) later.add(keys.get(i));
            built = PlacedGround.columns(server, level, t.id(), pole);
        }

        Sculpting.Crew crew(int dx, int dz, int reach) {
            return Sculpting.Crew.ofCamp(level, tribe.id(), pole.getX() + dx, pole.getZ() + dz, reach);
        }

        boolean isDone(long key) {
            return totem.camp.levelled.contains(key) || later.contains(key);
        }

        /** The y of a column's top block of ground, under what the camp put on it; NONE where something else stands. */
        private int top(int dx, int dz) {
            int x = pole.getX() + dx, z = pole.getZ() + dz, y = Sculpting.ground(level, x, z);
            if (y == Sculpt.NONE) return y;
            BlockPos at = new BlockPos(x, y, z);
            while (CampBlocks.isThing(level.getBlockState(at))) at = at.below();
            BlockState s = level.getBlockState(at);
            return ground(s) ? at.getY() : Sculpt.NONE;
        }

        boolean wants(int dx, int dz) {
            if (built.contains(TownWall.key(dx, dz))) return false;
            int now = top(dx, dz);
            if (now == Sculpt.NONE) return false;
            int to = base + plan.at(dx, dz, now - base);
            return to != now && Math.abs(to - now) <= CampLevel.DEEPEST && !wet(dx, dz, now, to);
        }

        /** Whether water stands on a column, or would run out if the column were cut. */
        private boolean wet(int dx, int dz, int now, int to) {
            BlockPos at = new BlockPos(pole.getX() + dx, now, pole.getZ() + dz);
            if (!level.getFluidState(at.above()).isEmpty()) return true;
            int sea = Sculpting.seaTop(level, at.getX(), at.getZ());
            if (to < now && sea != Sculpt.NONE && to < sea) return true; // the sea would come in
            for (int y = to + 1; y <= now; y++) for (Direction d : Direction.Plane.HORIZONTAL) if (!level.getFluidState(at.atY(y).relative(d)).isEmpty()) return true;
            return false;
        }

        /** The columns of every way down into a cave or a mine: where it opens, and the steps cut from there up to the light. */
        Set<Long> waysDown(List<int[]> cells) {
            Set<Long> out = new HashSet<>();
            ArrayDeque<int[]> next = new ArrayDeque<>();
            for (int[] c : cells) {
                int y = top(c[0], c[1]);
                if (y != Sculpt.NONE && y < base + plan.at(c[0], c[1], y - base) && opens(c[0], c[1], y) && out.add(TownWall.key(c[0], c[1]))) next.add(c);
            }
            while (!next.isEmpty()) {
                int[] c = next.remove();
                int y = top(c[0], c[1]);
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    int x = c[0] + d.getStepX(), z = c[1] + d.getStepZ(), there = top(x, z);
                    if (there != Sculpt.NONE && Math.abs(there - y) <= 1 && walls(x, z, there) >= 2 && out.add(TownWall.key(x, z))) next.add(new int[] {x, z});
                }
            }
            return out;
        }

        /** Whether one could walk from a column in under the ground beside it. */
        private boolean opens(int dx, int dz, int y) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos in = new BlockPos(pole.getX() + dx + d.getStepX(), y + 1, pole.getZ() + dz + d.getStepZ());
                if (Sculpting.ground(level, in.getX(), in.getZ()) > y + 2 && !level.getBlockState(in).blocksMotion() && !level.getBlockState(in.above()).blocksMotion()) return true;
            }
            return false;
        }

        private int walls(int dx, int dz, int y) {
            int n = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) if (Sculpting.ground(level, pole.getX() + dx + d.getStepX(), pole.getZ() + dz + d.getStepZ()) > y) n++;
            return n;
        }

        /** Moves one block of a column toward where it should be. */
        Dug dig(Sculpting.Crew crew, int dx, int dz) {
            if (!wants(dx, dz)) return Dug.DONE;
            int now = top(dx, dz), to = base + plan.at(dx, dz, now - base);
            BlockPos at = new BlockPos(pole.getX() + dx, now, pole.getZ() + dz);
            BlockPos on = at.above();
            // What the camp itself laid gives way, and is laid again once the ground is as it will stay.
            if (totem.camp.placed.contains(on.asLong())) CampLand.takeAway(level, totem, on.asLong());
            BlockState s = level.getBlockState(at);
            if (s.getBlock() instanceof CampBlocks.Trodden) level.setBlock(at, s.getValue(CampBlocks.Trodden.SOIL).was.defaultBlockState(), Block.UPDATE_CLIENTS);
            return crew.shape(at.getX(), at.getZ(), now + Integer.signum(to - now)).map(CampLeveller::no).orElse(Dug.MOVED);
        }

        /** The lowest open block of the gap between a hut's foot and the ground, or empty without one, or with something in it. */
        private Optional<BlockPos> gap(BlockPos foot) {
            if (level.getBlockState(foot).isAir()) return Optional.empty();
            BlockPos at = foot.below();
            for (int i = 0; i <= CampLevel.DEEPEST; i++, at = at.below()) {
                BlockState s = level.getBlockState(at);
                if (!s.isAir() && !s.canBeReplaced()) return i == 0 || !Sculpting.ground(s) && !(s.getBlock() instanceof CampBlocks.Trodden) ? Optional.empty() : Optional.of(at.above());
                if (!s.getFluidState().isEmpty()) return Optional.empty();
            }
            return Optional.empty();
        }

        /** The feet of a hut the land falls away under. A cellar has no way out sideways, and one with a stair is wider than any gap a hut is set over. */
        private Set<BlockPos> hanging(Hut h) {
            Set<BlockPos> open = new HashSet<>(), out = new HashSet<>();
            for (BlockPos f : h.foot()) if (gap(f).isPresent()) open.add(f);
            if (open.size() * 2 > h.foot().size()) return out;
            ArrayDeque<BlockPos> next = new ArrayDeque<>();
            for (BlockPos f : open) if (Direction.Plane.HORIZONTAL.stream().map(f::relative)
                    .anyMatch(n -> !h.pad().covers(n.getX() - pole.getX(), n.getZ() - pole.getZ()) && !level.getBlockState(n.below()).blocksMotion())) next.add(f);
            while (!next.isEmpty()) {
                BlockPos f = next.remove();
                if (out.add(f)) for (Direction d : Direction.Plane.HORIZONTAL) if (open.contains(f.relative(d))) next.add(f.relative(d));
            }
            return out;
        }

        /** The gaps under huts not seen to yet: from the Totem, the column and, at the end, the hut's place in the list. */
        List<int[]> gaps(Work w) {
            List<int[]> out = new ArrayList<>();
            List<Long> keys = plan.keys();
            for (int i = 0; i < huts.size(); i++) {
                Hut h = huts.get(i);
                long key = keys.get(1 + plan.huts().indexOf(h.pad()));
                if (isDone(key)) continue;
                for (BlockPos f : w.feet.computeIfAbsent(key, k -> hanging(h))) if (gap(f).isPresent()) out.add(new int[] {f.getX() - pole.getX(), f.getZ() - pole.getZ(), i});
            }
            return out;
        }

        Dug fill(Sculpting.Crew crew, int[] c) {
            Optional<BlockPos> at = c[2] >= huts.size() ? Optional.empty() : gap(pole.offset(c[0], huts.get(c[2]).y() - pole.getY(), c[1]));
            if (at.isEmpty()) return Dug.DONE;
            BlockPos p = at.get(), under = p.below();
            BlockState s = level.getBlockState(under);
            if (s.getBlock() instanceof CampBlocks.Trodden || s.is(Blocks.GRASS_BLOCK)) level.setBlock(under, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            return crew.fill(p.getX(), p.getY(), p.getZ()).map(CampLeveller::no).orElse(Dug.MOVED);
        }

        /** Where one stands to work on a column: beside it, or before the hut for the ground under it. */
        int[] from(int[] c) {
            if (c.length < 3 || c[2] >= huts.size()) return c;
            CampLevel.Pad p = huts.get(c[2]).pad();
            return new int[] {p.doorX(), p.doorZ()};
        }

        boolean open(int[] c) {
            return c.length < 3 ? wants(c[0], c[1]) : c[2] < huts.size() && gap(pole.offset(c[0], huts.get(c[2]).y() - pole.getY(), c[1])).isPresent();
        }
    }

    private static Dug no(Sculpt.Refusal why) {
        return why == Sculpt.Refusal.OCCUPIED ? Dug.OCCUPIED : Dug.NEVER;
    }

    // ---- the work -----------------------------------------------------------------------------------------------------

    /** The camp's ground, where its chief is on and it is loaded. */
    private static Optional<Site> site(MinecraftServer server, Tribe t) {
        ServerLevel level = CampLand.here(server, t);
        if (level == null || !(level.getBlockEntity(Tribes.totemPos(t)) instanceof TotemBlockEntity totem) || !on(server, level, t)) return Optional.empty();
        return Optional.of(new Site(server, level, t, totem));
    }

    /** Looks at what is left to do, and does some of it if nobody has for a while. */
    private static void pass(MinecraftServer server, Tribe t) {
        ServerLevel level = CampLand.here(server, t);
        if (level == null || !(level.getBlockEntity(Tribes.totemPos(t)) instanceof TotemBlockEntity totem)) return;
        Work w = work(t);
        if (totem.camp.level != YES) {
            w.left = List.of();
            if (totem.camp.level == UNASKED && level.getGameTime() >= w.askAt) {
                w.askAt = level.getGameTime() + 1200;
                site(server, t).ifPresent(s -> offer(server, s));
            }
            return;
        }
        Optional<Site> s = site(server, t);
        if (s.isEmpty() || !look(server, s.get(), w)) {
            w.left = List.of();
            return;
        }
        long now = level.getGameTime();
        if (w.lastHand < 0) w.lastHand = now;
        if (now - w.lastHand > ALONE_AFTER && !WorldClock.isNight(server)) dig(s.get(), w, w.left, 0, 0, LOOK * 2, ALONE_PER_PASS);
    }

    /** Tells the chief of a camp that stood before this, once, if its ground is uneven. */
    private static void offer(MinecraftServer server, Site s) {
        ServerPlayer chief = server.getPlayerList().getPlayer(s.tribe.chief());
        if (chief == null || s.plan.cells(k -> false).stream().filter(c -> s.wants(c[0], c[1])).limit(WORTH_ASKING).count() < WORTH_ASKING) return;
        s.totem.camp.level = TOLD;
        s.totem.setChanged();
        Notify.event(chief, "tribe", "tribe.camp_level.offer", s.tribe.name());
    }

    /** Works out what is left. False with nothing to do, or while some of the land isn't loaded. */
    private static boolean look(MinecraftServer server, Site s, Work w) {
        List<int[]> cells = s.plan.cells(s::isDone);
        if (cells.isEmpty()) return false;
        for (int[] c : cells) if (!s.level.hasChunkAt(s.pole.offset(c[0], 0, c[1]))) return false;
        if (!w.looked) {
            w.looked = true;
            if (s.totem.camp.levelled.isEmpty()) {
                PlacedGround.look(server, s.level, s.tribe.id(), s.pole, LOOK, CampLevel.DEEPEST, (x, z) -> s.plan.huts().stream().anyMatch(p -> p.covers(x, z)));
                s.built.addAll(PlacedGround.columns(server, s.level, s.tribe.id(), s.pole));
            }
        }
        w.never.addAll(s.waysDown(cells));
        List<int[]> left = new ArrayList<>();
        for (int[] c : s.gaps(w)) if (goesOn(w, c)) left.add(c);
        if (left.isEmpty()) for (int[] c : cells) if (goesOn(w, c) && s.wants(c[0], c[1])) left.add(c); // a gap is filled before the ground round it closes it
        w.left = left;
        if (!left.isEmpty()) return true;
        if (!w.waits.isEmpty() && w.again++ < AGAIN) {
            w.waits.clear(); // whoever stood there may have gone
            return look(server, s, w);
        }
        w.again = 0;
        w.feet.clear();
        List<Long> keys = s.plan.keys();
        s.totem.camp.levelled.removeIf(k -> !keys.contains(k));
        for (long k : keys) if (!s.later.contains(k)) s.totem.camp.levelled.add(k);
        s.totem.setChanged();
        w.waits.clear();
        w.never.clear();
        ServerPlayer chief = server.getPlayerList().getPlayer(s.tribe.chief());
        if (w.dug && chief != null) Notify.event(chief, "tribe", "tribe.camp_level.done", s.tribe.name());
        w.dug = false;
        return false;
    }

    private static boolean goesOn(Work w, int[] c) {
        long k = TownWall.key(c[0], c[1]);
        return !w.never.contains(k) && w.waits.getOrDefault(k, 0) < PATIENCE;
    }

    private static void dig(Site site, Work w, List<int[]> columns, int dx, int dz, int reach, int budget) {
        Sculpting.Crew crew = site.crew(dx, dz, reach);
        int[] i = {0}, last = {-1};
        crew.run(() -> i[0] < columns.size() && i[0] < budget, () -> {
            int[] c = columns.get(i[0]++);
            long k = TownWall.key(c[0], c[1]);
            switch (c.length < 3 ? site.dig(crew, c[0], c[1]) : site.fill(crew, c)) {
                case MOVED -> {
                    last[0] = i[0] - 1;
                    w.dug = true;
                    return 1;
                }
                case OCCUPIED -> w.waits.merge(k, 1, Integer::sum);
                case NEVER -> w.never.add(k);
                case DONE -> {}
            }
            return 0;
        });
        if (last[0] < 0) return;
        int[] c = columns.get(last[0]);
        BlockPos at = site.pole.offset(c[0], 0, c[1]).atY(site.base);
        site.level.playSound(null, at, Blocks.DIRT.defaultBlockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.7f, 0.8f);
    }

    /** Every half second each of the kin at work moves a few blocks round where it stands. */
    private static void strokes(MinecraftServer server) {
        for (Map.Entry<UUID, Work> e : List.copyOf(WORK.get().entrySet())) {
            Work w = e.getValue();
            if (w.hands.isEmpty()) continue;
            Optional<Site> s = TribeSavedData.get(server).get(e.getKey()).flatMap(t -> site(server, t));
            if (s.isEmpty()) {
                w.hands.clear();
                continue;
            }
            Site site = s.get();
            long now = site.level.getGameTime();
            w.hands.values().removeIf(h -> now - h.at() > 2 * STROKE);
            if (w.hands.isEmpty()) continue;
            w.lastHand = now;
            for (Hand h : List.copyOf(w.hands.values())) {
                List<int[]> near = new ArrayList<>();
                for (int[] c : w.left) if (reaches(site.from(c), h) && goesOn(w, c) && site.open(c)) near.add(c);
                if (near.isEmpty()) {
                    if (w.left.stream().noneMatch(c -> goesOn(w, c) && site.open(c))) look(server, site, w);
                    continue;
                }
                Collections.shuffle(near, new Random(now + h.dx() * 31L + h.dz()));
                dig(site, w, near, h.dx(), h.dz(), LOOK, BLOCKS_PER_STROKE);
            }
        }
    }

    private static boolean reaches(int[] c, Hand h) {
        return Math.max(Math.abs(c[0] - h.dx()), Math.abs(c[1] - h.dz())) <= ARM;
    }

    // ---- what others ask ----------------------------------------------------------------------------------------------

    /** Whether the kin have still to dig at a column, so that nothing is set down there yet. */
    static boolean digsAt(UUID tribe, int dx, int dz) {
        Work w = WORK.get().get(tribe);
        return w != null && w.left.stream().anyMatch(c -> c[0] == dx && c[1] == dz && goesOn(w, c));
    }

    /** Ground near for one of the kin to dig, the middle of the camp first and away from where others dig. */
    static Optional<TownGroundLayer.Job> job(MinecraftServer server, Tribe t, UUID who, BlockPos from) {
        Work w = WORK.get().get(t.id());
        if (w == null || w.left.isEmpty()) return Optional.empty();
        Optional<Site> s = site(server, t);
        if (s.isEmpty()) return Optional.empty();
        BlockPos pole = s.get().pole;
        int[] best = null;
        double near = Double.MAX_VALUE;
        for (int[] c : w.left) {
            int[] at = s.get().from(c);
            if (!goesOn(w, c) || w.hands.entrySet().stream().anyMatch(h -> !h.getKey().equals(who) && reaches(at, h.getValue()))) continue;
            double d = Math.hypot(pole.getX() + at[0] - from.getX(), pole.getZ() + at[1] - from.getZ()) + 2 * Math.hypot(at[0], at[1]);
            if (d < near && s.get().open(c)) {
                near = d;
                best = at;
            }
        }
        if (best == null) return Optional.empty();
        BlockPos at = pole.offset(best[0], 0, best[1]);
        return Optional.of(new TownGroundLayer.Job(at.atY(TownGroundLayer.land(s.get().level, at.getX(), at.getZ()) + 1), Activity.PAVE, true));
    }

    /** One of the kin stands by {@code at} with its shovel: the ground round it is dug while it keeps saying so. */
    static void digs(Tribe t, UUID who, BlockPos at, long now) {
        Work w = WORK.get().get(t.id());
        if (w != null) w.hands.put(who, new Hand(at.getX() - t.totem().x(), at.getZ() - t.totem().z(), now));
    }

    // ---- tests --------------------------------------------------------------------------------------------------------

    /** Has a camp levelled as a new one is, or treated as one that stood before, on a server where this is off. */
    public static void forTestsStart(ServerLevel level, Tribe t, boolean yes) {
        TESTED.get().add(t.id());
        WORK.get().remove(t.id());
        if (!(level.getBlockEntity(Tribes.totemPos(t)) instanceof TotemBlockEntity totem)) return;
        begin(totem);
        if (!yes) totem.camp.level = UNASKED;
        pass(level.getServer(), t);
    }

    /** All of it now. Returns whether the camp is done. */
    public static boolean forTestsFinish(MinecraftServer server, Tribe t) {
        for (int i = 0; i < 400; i++) {
            Optional<Site> s = site(server, t).filter(x -> x.totem.camp.level == YES);
            if (s.isEmpty()) return false;
            Work w = work(t);
            if (!look(server, s.get(), w)) return s.get().plan.cells(s.get()::isDone).isEmpty();
            Sculpting.Crew crew = s.get().crew(0, 0, 2 * LOOK);
            for (int[] c : w.left) {
                Dug got = Dug.MOVED;
                for (int n = 0; n <= CampLevel.DEEPEST && got == Dug.MOVED; n++) got = c.length < 3 ? s.get().dig(crew, c[0], c[1]) : s.get().fill(crew, c);
                if (got != Dug.DONE && got != Dug.MOVED) w.never.add(TownWall.key(c[0], c[1]));
            }
        }
        return false;
    }

    /** Whether the kin level this camp, or have. */
    public static boolean forTestsAgreed(TotemBlockEntity totem) {
        return totem.camp.level == YES;
    }

    public static boolean forTestsAsks(MinecraftServer server, Tribe t, TotemBlockEntity totem) {
        return asks(server, t, totem);
    }

    public static void forTestsAnswer(ServerPlayer p, Tribe t, TotemBlockEntity totem, boolean yes) {
        answer(p, t, totem, yes);
    }

    /** For the Test menu: bumps and holes round the Totem, and the camp not asked yet. Returns how many columns changed. */
    public static int roughen(MinecraftServer server, Tribe t) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null || !(level.getBlockEntity(Tribes.totemPos(t)) instanceof TotemBlockEntity totem)) return 0;
        TESTED.get().add(t.id()); // no matter outside the game tests
        begin(totem);
        totem.camp.level = UNASKED;
        Optional<Site> s = site(server, t);
        if (s.isEmpty()) return 0;
        Sculpting.Crew crew = s.get().crew(0, 0, LOOK);
        int made = 0;
        for (int[] at : new int[][] {{-5, -4, 2}, {5, -5, -2}, {6, 4, 3}, {-6, 4, -2}, {1, 8, 2}, {-9, 0, 3}, {0, -8, -2}})
            for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                int x = at[0] + dx, z = at[1] + dz, by = at[2] - Integer.signum(at[2]) * (Math.max(Math.abs(dx), Math.abs(dz)) == 2 ? 1 : 0), y = s.get().top(x, z);
                if (y != Sculpt.NONE && crew.shape(t.totem().x() + x, t.totem().z() + z, y + by).isEmpty()) made++;
            }
        return made;
    }
}
