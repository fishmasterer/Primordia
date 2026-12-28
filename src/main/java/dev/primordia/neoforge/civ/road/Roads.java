package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.road.RoadRules;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.core.civ.road.ShapeRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TradeRoutes;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Roads (roads design, build steps 1 to 3). The first ride from your town's land to a city with an open route is kept
 * as the route's line, and the ground under it is surveyed as you go. Each dawn the town's Earthworks citizens pave a
 * stretch of it from the stockpile ({@link RoadRules}); the blocks go down when that land is next loaded
 * ({@link RoadLayer}). A wide crossing or a steep rise stops them at a marker, which the town can pay to bridge or cut.
 */
public final class Roads {
    private Roads() {}

    /** The server's setting: off, nobody paves and no road, camp or outpost block is placed or mended. */
    public static boolean enabled() {
        return dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.ROADS);
    }

    static void register() {
        WorldClock.everyPlayer(20, Roads::flagStep);
        WorldClock.every(RoadLayer.SLICE, RoadLayer::pass);
        WorldClock.every(100, RoadLayer::crews);
        WorldClock.every(5, RoadLayer::pave);
        WorldClock.every(20, RoadCaravans::tick);
        WorldClock.every(100, Outposts::pass);
        Shaping.register();
        Outposts.register();
        RoadCaravans.register();
        // A crew shown at a road head is never kept: one saved with its chunk is gone when the chunk comes back.
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && (RoadLayer.isCrew(e.getEntity()) || RoadCaravans.isCaravan(e.getEntity()) || Outposts.isGuard(e.getEntity()))) e.setCanceled(true);
        });
    }

    // ---- saved state --------------------------------------------------------------------------------------------

    /** One road: who builds it (a town), where it goes (a city), its line and how far it is paved. */
    public static final class Road {
        final UUID builder, target;
        RouteLine line;
        /** Surveyed ground by column key: y * 2, plus 1 for water. */
        final Map<Long, Integer> survey = new HashMap<>();
        int progress, laid;
        final Set<Integer> paid = new HashSet<>();
        final Set<Integer> named = new HashSet<>();
        final Set<Integer> staked = new HashSet<>();
        int told = -1;
        long camp = Long.MIN_VALUE, marker = Long.MIN_VALUE;
        boolean finished;
        long repairDay = -1;
        /** Columns planned as they were before bridges came down to the ground (0.39.1), or -1 until that has been worked out. */
        int asBuilt;
        /** In place of a height: this column has nothing to be taken down, and is only laid again. */
        static final int AS_IT_IS = Integer.MIN_VALUE;
        /** Laid columns still to be done again: a narrow bridge or tunnel, or one that ended in the air. How high their old deck is. */
        final java.util.TreeMap<Integer, Integer> hanging = new java.util.TreeMap<>();
        /** Stretches laid before 0.39.1, whose blocks aren't booked as the crew's yet ({@link CrewWork}). */
        final java.util.TreeSet<Integer> unbooked = new java.util.TreeSet<>();
        /** A dirt path to a tribe, narrower than a road. */
        boolean path;
        /** Drawn by a civilization ({@link RealmRoads}): nobody rode it, so it is no way before it is paved. */
        boolean drawn;
        /** Stretches of {@link RoadLayer#LOOK_SPAN} columns left out, as somebody has built there: by their number from the start. */
        final Set<Integer> left = new HashSet<>();
        /** The stretch last looked at and found free (memory-only). */
        transient int free = -1;
        transient List<RouteLine.Point> cols;
        transient RoadRules.Plan plan;
        private transient Map<Long, Integer> index;
        private transient int[] box;
        private transient RouteLine trodden;
        private transient int troddenTo;
        /** The day each stretch was last looked over for holes, by its first column (memory-only). */
        final transient Map<Integer, Long> repaired = new HashMap<>();

        Road(UUID builder, UUID target, RouteLine line) {
            this.builder = builder;
            this.target = target;
            this.line = line;
        }

        public RouteLine line() {
            return line;
        }

        public int progress() {
            return progress;
        }

        public int laid() {
            return laid;
        }

        public boolean finished() {
            return finished;
        }

        public boolean path() {
            return path;
        }

        /** As much of its line as is paved, for those who travel by it: all of a line that a player rode, as it was a way before. */
        RouteLine trodden() {
            if (!drawn || finished) return line;
            if (trodden == null || troddenTo != progress) {
                List<RouteLine.Point> p = line.points();
                int n = 0, columns = 0;
                while (n < p.size() && columns <= progress) {
                    if (n + 1 < p.size()) columns += Math.max(Math.abs(p.get(n + 1).x() - p.get(n).x()), Math.abs(p.get(n + 1).z() - p.get(n).z()));
                    n++;
                }
                trodden = new RouteLine(p.subList(0, n));
                troddenTo = progress;
            }
            return trodden;
        }

        /** The box round its line: west, north, east, south. */
        private int[] box() {
            if (box == null) {
                box = new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
                for (RouteLine.Point p : line.points()) {
                    box[0] = Math.min(box[0], p.x());
                    box[1] = Math.min(box[1], p.z());
                    box[2] = Math.max(box[2], p.x());
                    box[3] = Math.max(box[3], p.z());
                }
            }
            return box;
        }

        /** How far a spot lies outside the box round the road; 0 within it. A road is never nearer than this. */
        double outside(double x, double z) {
            int[] b = box();
            return line.points().isEmpty() ? Double.MAX_VALUE : Math.hypot(Math.max(0, Math.max(b[0] - x, x - b[2])), Math.max(0, Math.max(b[1] - z, z - b[3])));
        }

        public List<RouteLine.Point> columns() {
            if (cols == null) cols = line.columns();
            return cols;
        }

        public int length() {
            return columns().size();
        }

        /** Where a column lies along the road, or past its end when it isn't on it. */
        int at(long key) {
            if (outside((int) (key >> 32), (int) key) > 0) return Integer.MAX_VALUE;
            if (index == null) {
                index = new HashMap<>();
                List<RouteLine.Point> c = columns();
                for (int i = 0; i < c.size(); i++) index.putIfAbsent(c.get(i).key(), i);
            }
            return index.getOrDefault(key, Integer.MAX_VALUE);
        }

        public RoadRules.Ground ground(int i) {
            Integer v = survey.get(columns().get(i).key());
            return v == null ? null : new RoadRules.Ground(Math.floorDiv(v, 2), (v & 1) == 1);
        }

        public RoadRules.Plan plan() {
            if (asBuilt < 0) findHanging();
            if (plan == null) plan = RoadRules.plan(length(), this::ground, paid, asBuilt);
            return plan;
        }

        /** A road from before 0.39.1 keeps its line and heights, but its bridges are done again wide, and down to the ground. */
        private void findHanging() {
            asBuilt = RoadRules.hanging(length(), this::ground, paid, laid);
            named.clear(); // their signs go up beside the wide road
            List<RoadRules.Cell> old = RoadRules.plan(length(), this::ground, paid, length()).cells();
            for (int i = 0; i < Math.min(laid, old.size()); i++) {
                if (old.get(i).deck() || i >= asBuilt) hanging.put(i, old.get(i).y());
                else if (dev.primordia.core.civ.road.BridgeShape.half(columns(), old, i) > RoadRules.HALF_WIDTH) hanging.put(i, AS_IT_IS);
            }
        }

        void unbookAll() {
            for (int from = 0; from < laid; from += RoadLayer.REPAIR_SPAN) unbooked.add(from);
        }

        void changed() {
            plan = null;
        }

        void relined(RouteLine l) {
            line = l;
            cols = null;
            plan = null;
            index = null;
            box = null;
            trodden = null;
            free = -1;
            repaired.clear();
        }

        String key() {
            return builder + " " + target;
        }
    }

    public static final class Data extends SavedData {
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<String, Road> roads = new LinkedHashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "primordia_roads");
        }

        public Optional<Road> get(UUID builder, UUID target) {
            return Optional.ofNullable(roads.get(builder + " " + target));
        }

        public List<Road> of(UUID builder) {
            List<Road> out = new ArrayList<>();
            for (Road r : roads.values()) if (r.builder.equals(builder)) out.add(r);
            return out;
        }

        /** The same without a copy, for whoever only looks. */
        java.util.Collection<Road> every() {
            return java.util.Collections.unmodifiableCollection(roads.values());
        }

        public List<Road> all() {
            return List.copyOf(roads.values());
        }

        Road put(UUID builder, UUID target, RouteLine line) {
            Road r = new Road(builder, target, line);
            roads.put(r.key(), r);
            setDirty();
            return r;
        }

        public void forgetTown(UUID town) {
            if (roads.values().removeIf(r -> r.builder.equals(town) || r.target.equals(town))) setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag list = new ListTag();
            for (Road r : roads.values()) {
                CompoundTag e = new CompoundTag();
                e.putUUID("Builder", r.builder);
                e.putUUID("Target", r.target);
                long[] pts = new long[r.line.points().size()];
                for (int i = 0; i < pts.length; i++) pts[i] = r.line.points().get(i).key();
                e.put("Line", new LongArrayTag(pts));
                long[] keys = new long[r.survey.size()];
                int[] vals = new int[r.survey.size()];
                int k = 0;
                for (var s : r.survey.entrySet()) { keys[k] = s.getKey(); vals[k++] = s.getValue(); }
                e.put("SurveyAt", new LongArrayTag(keys));
                e.putIntArray("SurveyY", vals);
                e.putInt("Progress", r.progress);
                e.putInt("Laid", r.laid);
                e.putIntArray("Paid", r.paid.stream().mapToInt(Integer::intValue).toArray());
                e.putIntArray("Named", r.named.stream().mapToInt(Integer::intValue).toArray());
                e.putIntArray("Staked", r.staked.stream().mapToInt(Integer::intValue).toArray());
                e.putInt("Told", r.told);
                e.putLong("Camp", r.camp);
                e.putLong("Marker", r.marker);
                e.putBoolean("Finished", r.finished);
                e.putLong("RepairDay", r.repairDay);
                if (r.asBuilt < 0) r.plan(); // an old road's bridges are looked at before they are written
                e.putInt("AsBuilt", r.asBuilt);
                e.putIntArray("HangingAt", r.hanging.keySet().stream().mapToInt(Integer::intValue).toArray());
                e.putIntArray("HangingY", r.hanging.values().stream().mapToInt(Integer::intValue).toArray());
                e.putIntArray("Unbooked", r.unbooked.stream().mapToInt(Integer::intValue).toArray());
                if (r.path) e.putBoolean("Path", true);
                if (r.drawn) e.putBoolean("Drawn", true);
                if (!r.left.isEmpty()) e.putIntArray("Left", r.left.stream().mapToInt(Integer::intValue).toArray());
                list.add(e);
            }
            tag.put("Roads", list);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.ROADS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.ROADS);
            Data d = new Data();
            for (Tag t : tag.getList("Roads", Tag.TAG_COMPOUND)) {
                CompoundTag e = (CompoundTag) t;
                List<RouteLine.Point> pts = new ArrayList<>();
                for (long k : e.getLongArray("Line")) pts.add(new RouteLine.Point((int) (k >> 32), (int) k));
                Road r = new Road(e.getUUID("Builder"), e.getUUID("Target"), new RouteLine(pts));
                long[] keys = e.getLongArray("SurveyAt");
                int[] vals = e.getIntArray("SurveyY");
                for (int i = 0; i < Math.min(keys.length, vals.length); i++) r.survey.put(keys[i], vals[i]);
                r.progress = e.getInt("Progress");
                r.laid = e.getInt("Laid");
                for (int i : e.getIntArray("Paid")) r.paid.add(i);
                for (int i : e.getIntArray("Named")) r.named.add(i);
                for (int i : e.getIntArray("Staked")) r.staked.add(i);
                r.told = e.getInt("Told");
                r.camp = e.getLong("Camp");
                r.marker = e.getLong("Marker");
                r.finished = e.getBoolean("Finished");
                r.repairDay = e.getLong("RepairDay");
                r.asBuilt = e.contains("AsBuilt") ? e.getInt("AsBuilt") : -1;
                int[] hangs = e.getIntArray("HangingAt"), high = e.getIntArray("HangingY");
                for (int i = 0; i < Math.min(hangs.length, high.length); i++) r.hanging.put(hangs[i], high[i]);
                if (e.contains("Unbooked")) for (int i : e.getIntArray("Unbooked")) r.unbooked.add(i);
                else r.unbookAll();
                r.path = e.getBoolean("Path");
                r.drawn = e.getBoolean("Drawn");
                for (int i : e.getIntArray("Left")) r.left.add(i);
                d.roads.put(r.key(), r);
            }
            return d;
        }
    }

    // ---- reading the ground -------------------------------------------------------------------------------------

    static boolean ours(BlockState s) {
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
        for (int t = 0; t <= 2; t++) if (dev.primordia.core.civ.TownStreets.slab(t).equals(id) || dev.primordia.core.civ.road.BridgeShape.step(t).equals(id)) return true;
        return s.is(RoadBlocks.SURVEY_STAKE.get());
    }

    /** The ground at a loaded column: down from the top through air, plants, leaves, a tree's trunk and our slabs. */
    public static Optional<RoadRules.Ground> ground(ServerLevel level, int x, int z) {
        BlockPos probe = new BlockPos(x, 0, z);
        if (!level.isLoaded(probe)) return Optional.empty();
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        boolean canopy = false;
        for (int y = top; y > Math.max(level.getMinBuildHeight(), top - 64); y--) {
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            if (s.isAir() || ours(s)) continue;
            if (s.is(BlockTags.LEAVES)) { canopy = true; continue; }
            if (s.is(BlockTags.LOGS) && canopy) continue;
            if (s.canBeReplaced() && s.getFluidState().isEmpty()) continue;
            return Optional.of(new RoadRules.Ground(y, s.is(Blocks.WATER) || !s.getFluidState().isEmpty()));
        }
        return Optional.empty();
    }

    static int code(RoadRules.Ground g) {
        return g.y() * 2 + (g.water() ? 1 : 0);
    }

    /** Surveys a column into {@code into}; returns whether it was loaded. */
    static boolean survey(ServerLevel level, RouteLine.Point c, Map<Long, Integer> into) {
        Optional<RoadRules.Ground> g = ground(level, c.x(), c.z());
        g.ifPresent(v -> into.put(c.key(), code(v)));
        return g.isPresent();
    }

    // ---- recording the first ride -------------------------------------------------------------------------------

    /** A ride or a Survey Flag walk in progress: the points so far and the ground under them. */
    record Walk(String dim, List<RouteLine.Point> points, Map<Long, Integer> survey) {
        Walk(ServerPlayer p) {
            this(Roads.dim(p), new ArrayList<>(), new HashMap<>());
        }

        /** Whether the walker has gone on over the ground: not to another world, nor there at once (a Signal Post, a pearl home). */
        boolean unbroken(ServerPlayer p) {
            return dim.equals(Roads.dim(p)) && (points.isEmpty()
                    || points.get(points.size() - 1).dist(new RouteLine.Point(p.getRootVehicle().getBlockX(), p.getRootVehicle().getBlockZ())) <= LEAP);
        }
    }

    /** Further than this from the last point a second ago is no ride. */
    static final int LEAP = 80;

    static String dim(ServerPlayer p) {
        return p.level().dimension().location().toString();
    }

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Walk>> walks = dev.primordia.neoforge.util.ServerScoped.perPlayer(HashMap::new); // memory-only: a ride in progress

    /** The rider is on their own land: a new ride starts when they leave it. */
    public static void rideHome(ServerPlayer p) {
        Walk w = walks.get().get(p.getUUID());
        if (w == null || !w.points().isEmpty() || !w.dim().equals(dim(p))) walks.get().put(p.getUUID(), new Walk(p));
    }

    /** Once a second off their land: a point is kept every 16 blocks, with the ground of the stretch since the last. */
    public static void rideStep(ServerPlayer p) {
        Walk w = walks.get().get(p.getUUID());
        if (w == null) return; // it didn't set out from home over the ground
        if (!w.unbroken(p)) {
            walks.get().remove(p.getUUID());
            return;
        }
        if (w.points().size() > 4000) return; // a ride round the world isn't a road
        step(p, w, false);
    }

    static void step(ServerPlayer p, Walk w, boolean last) {
        int x = p.getRootVehicle().getBlockX(), z = p.getRootVehicle().getBlockZ();
        List<RouteLine.Point> before = w.points();
        List<RouteLine.Point> after = last ? RouteLine.finish(before, x, z) : RouteLine.extend(before, x, z);
        if (after == before) return;
        RouteLine.Point to = after.get(after.size() - 1);
        if (before.isEmpty()) survey(p.serverLevel(), to, w.survey());
        else for (RouteLine.Point c : RouteLine.segment(before.get(before.size() - 1), to)) survey(p.serverLevel(), c, w.survey());
        w.points().clear();
        w.points().addAll(after);
    }

    /** A rider reached a city's land with its route open: the first good ride becomes the road's line. */
    public static void arrived(ServerPlayer p, Town town, UUID city, String cityName) {
        Walk w = walks.get().remove(p.getUUID());
        if (w == null || !w.unbroken(p) || !w.dim().equals(town.hall().dim())) return;
        step(p, w, true);
        Data d = Data.get(p.server);
        Optional<Road> had = d.get(town.id(), city);
        RouteLine line = new RouteLine(w.points());
        if (!line.usable()) return;
        // A shorter way takes over while nothing is paved yet.
        if (had.isPresent() && had.get().line.usable() && (had.get().progress > 0 || line.length() > had.get().line.length() * 0.9)) return;
        RouteLine.Point from = w.points().get(0), to = w.points().get(w.points().size() - 1);
        if (!RoadRules.direct(line.length(), from.dist(to))) {
            Notify.chat(p, Notify.Tone.HINT, "civ.roads.line_roundabout", cityName);
            return;
        }
        d.roads.remove(city + " " + town.id()); // a partner city's half follows the new line from its next dawn
        Road r = d.put(town.id(), city, line);
        r.survey.putAll(w.survey());
        d.setDirty();
        tell(p.server, town, Notify.text("civ.roads.line_kept", cityName, r.length(), RoadRules.days(r.length(), RoadRules.MAX_CREW)));
    }

    /** Puts a road's line straight in, surveying what is loaded (tests and the rival roads). */
    public static Road lay(MinecraftServer server, ServerLevel level, UUID builder, UUID target, RouteLine line) {
        Data d = Data.get(server);
        Road r = d.put(builder, target, line);
        for (RouteLine.Point c : r.columns()) survey(level, c, r.survey);
        d.setDirty();
        return r;
    }

    // ---- the Survey Flag ----------------------------------------------------------------------------------------

    /** A flag walk: the road it moves, the point it started from, and the walk so far. */
    record Flag(String road, RouteLine.Point from, Walk walk) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Flag>> flags = dev.primordia.neoforge.util.ServerScoped.perPlayer(HashMap::new); // memory-only: a flag walk in progress
    /** The flag must be used this close to a point of the line. */
    static final int FLAG_REACH = 10;

    static void flagStep(ServerPlayer p) {
        Flag f = flags.get().get(p.getUUID());
        if (f == null) return;
        if (!p.getMainHandItem().is(RoadBlocks.SURVEY_FLAG.get()) && !p.getOffhandItem().is(RoadBlocks.SURVEY_FLAG.get())) return;
        if (!f.walk().unbroken(p)) {
            flags.get().remove(p.getUUID());
            Notify.bar(p, Notify.Tone.NOTE, "civ.roads.flag_broken");
            return;
        }
        step(p, f.walk(), false);
    }

    /** The nearest point of one of the player's town's roads, within reach: the road and the point's index. */
    static Optional<Map.Entry<Road, Integer>> nearestPoint(ServerPlayer p, Town t) {
        if (!t.hall().dim().equals(dim(p))) return Optional.empty();
        Road best = null;
        int bi = -1;
        double bd = FLAG_REACH;
        for (Road r : Data.get(p.server).of(t.id())) {
            int i = r.line.nearestPoint(p.getBlockX(), p.getBlockZ());
            if (i < 0) continue;
            double dd = r.line.points().get(i).dist(new RouteLine.Point(p.getBlockX(), p.getBlockZ()));
            if (dd <= bd) { bd = dd; best = r; bi = i; }
        }
        return best == null ? Optional.empty() : Optional.of(Map.entry(best, bi));
    }

    static void flagUsed(ServerPlayer p) {
        Optional<Town> t = RivalCities.townOf(p.server, p.getUUID());
        if (t.isEmpty()) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.roads.flag_no_town");
            return;
        }
        Optional<Map.Entry<Road, Integer>> near = nearestPoint(p, t.get());
        Flag f = flags.get().get(p.getUUID());
        if (f == null) {
            if (near.isEmpty()) {
                Notify.bar(p, Notify.Tone.NOTE, "civ.roads.flag_find_stake", FLAG_REACH);
                return;
            }
            RouteLine.Point at = near.get().getKey().line.points().get(near.get().getValue());
            Walk w = new Walk(dim(p), new ArrayList<>(List.of(at)), new HashMap<>());
            flags.get().put(p.getUUID(), new Flag(near.get().getKey().key(), at, w));
            p.serverLevel().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
            Notify.chat(p, Notify.Tone.HINT, "civ.roads.flag_started");
            return;
        }
        Road r = Data.get(p.server).roads.get(f.road());
        int from = r == null ? -1 : r.line.points().indexOf(f.from());
        if (from < 0) { // the road, or that stretch of it, was moved meanwhile
            flags.get().remove(p.getUUID());
            Notify.bar(p, Notify.Tone.NOTE, "civ.roads.flag_broken");
            return;
        }
        if (near.isEmpty() || near.get().getKey() != r || near.get().getValue() == from) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.roads.flag_end_stake", FLAG_REACH);
            return;
        }
        flags.get().remove(p.getUUID());
        int to = near.get().getValue();
        RouteLine.Point end = r.line.points().get(to);
        List<RouteLine.Point> walked = new ArrayList<>(f.walk().points());
        for (RouteLine.Point c : RouteLine.segment(walked.get(walked.size() - 1), end)) survey(p.serverLevel(), c, f.walk().survey());
        walked.remove(0);
        reline(r, r.line.splice(from, to, walked), f.walk().survey(), Math.min(from, to));
        Data.get(p.server).roads.remove(r.target + " " + r.builder); // a partner city's half follows the new line from its next dawn
        Data.get(p.server).setDirty();
        p.serverLevel().playSound(null, p.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.PLANS_DRAWN.get(), SoundSource.PLAYERS, 1, 1);
        Notify.chat(p, Notify.Tone.NEWS, "civ.roads.flag_done", r.length());
    }

    /** A road takes a new line from point {@code from} on: what was paved before that point stays paved. */
    static void reline(Road r, RouteLine l, Map<Long, Integer> survey, int from) {
        RouteLine.Point start = r.line.points().get(from);
        r.plan(); // an old road's bridges are looked at before its books change
        r.survey.putAll(survey);
        r.relined(l);
        int idx = r.columns().indexOf(start);
        int keep = idx < 0 ? 0 : idx;
        r.progress = Math.min(r.progress, keep);
        r.laid = Math.min(r.laid, keep);
        r.asBuilt = Math.min(r.asBuilt, keep);
        r.hanging.keySet().removeIf(i -> i >= keep);
        r.changed();
        r.paid.removeIf(i -> i >= keep);
        r.staked.removeIf(i -> i >= keep);
        r.named.removeIf(i -> i >= keep);
        r.told = -1;
        r.finished = false;
    }

    /** Half the width of a laid road with its rails, posts and stakes. */
    private static final int KERB = dev.primordia.core.civ.road.BridgeShape.DECK + 2;

    /**
     * Whether a road this town laid, or what stands beside it, is on this column of its land. Others' roads pass over a
     * town's land without a block laid, though their books count it.
     */
    static boolean onRoad(MinecraftServer server, UUID town, int x, int z) {
        for (Road r : Data.get(server).of(town))
            for (int dx = -KERB; dx <= KERB; dx++) for (int dz = -KERB; dz <= KERB; dz++)
                if (r.at(new RouteLine.Point(x + dx, z + dz).key()) < r.laid) return true;
        return false;
    }

    // ---- the crew's dawn ----------------------------------------------------------------------------------------

    /** Citizens holding the Earthworks job, up to {@link RoadRules#MAX_CREW}. */
    public static int crew(MinecraftServer server, UUID town) {
        if (forTestsCrew >= 0) return forTestsCrew;
        return TribeSavedData.get(server).get(town).map(t -> (int) Math.min(RoadRules.MAX_CREW,
                t.members().stream().filter(m -> Roles.EARTHWORKS.equals(m.role())).count())).orElse(0);
    }

    /**
     * At dawn the crew paves on: one road a day, the first in the town's list with work left, as far as the plan and
     * the stockpile allow. A stop the crew has reached is told to the town once.
     */
    public static void dawn(MinecraftServer server, Town town) {
        // A crew works, and spends the stockpile, only on a day somebody of the town is there for.
        if (!online(server, town)) return;
        int crew = crew(server, town.id());
        boolean shaping = Shaping.dawn(server, town, crew); // a Shaper's Hall order comes before the roads
        if (!enabled()) return;
        Data d = Data.get(server);
        for (Road r : d.of(town.id())) {
            r.repairDay = -1; // holes are looked at again today
            if (crew == 0 || shaping || r.finished || !TradeRoutes.isOpen(server, r.target, town.id())) continue;
            RoadRules.Plan plan = r.plan();
            if (r.progress < plan.reach()) {
                var ledger = TownSavedData.get(server).ledger(town.id());
                RoadRules.Day day = RoadRules.day(r.progress, crew, ledger.amount(Resource.MATERIALS), plan);
                if (day.progress() > r.progress) {
                    TownSavedData.get(server).putLedger(town.id(), ledger.spend(Map.of(Resource.MATERIALS, (long) day.spent())));
                    r.progress = day.progress();
                    d.setDirty();
                    tellStop(server, town, r);
                    break;
                }
            }
            tellStop(server, town, r);
        }
        d.setDirty();
    }

    /** The crew has come up against a project: the town hears where, once. */
    static void tellStop(MinecraftServer server, Town town, Road r) {
        RoadRules.Plan plan = r.plan();
        if (plan.stop().isEmpty() || !plan.stop().get().project() || r.progress < plan.reach() || r.told == plan.reach()) return;
        r.told = plan.reach();
        RoadRules.Stop s = plan.stop().get();
        RouteLine.Point at = r.columns().get(s.index());
        Optional<Integer> price = price(server, town, s);
        tell(server, town, price.isEmpty()
                ? Notify.text("civ.roads.stopped_tunnel", name(server, r.target), at.x(), at.z())
                : Notify.text("civ.roads.stopped_project", name(server, r.target), RoadRules.obstacle(s), at.x(), at.z(), String.valueOf(price.get())));
    }

    /** What a town pays to answer a stop; a tunnel only once its Shaper's Hall stands. Empty: it needs another line. */
    static Optional<Integer> price(MinecraftServer server, Town town, RoadRules.Stop s) {
        if (s.kind() != RoadRules.StopKind.TUNNEL) return RoadRules.price(s, tier(server, town));
        return Shaping.hasHall(server, town.id()) ? ShapeRules.tunnelPrice(s.length()) : Optional.empty();
    }

    public static void tellTown(MinecraftServer server, Town town, Component text) {
        tell(server, town, text);
    }

    static void tell(MinecraftServer server, Town town, Component text) {
        for (UUID m : RivalCities.members(server, town)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) Notify.event(p, "town", text);
        }
    }

    static String name(MinecraftServer server, UUID city) {
        return RivalCityData.get(server).get(city).map(RivalCity::name)
                .orElseGet(() -> TownSavedData.get(server).get(city).map(Town::name).orElse("the city"));
    }

    /** The surface a road's builder lays: its town's, or a rival city's by its size. */
    static int tier(MinecraftServer server, Road r) {
        if (r.path) return 0;
        Optional<Town> t = TownSavedData.get(server).get(r.builder);
        if (t.isPresent()) return tier(server, t.get());
        return RivalCityData.get(server).get(r.builder).map(c -> dev.primordia.core.civ.TownStreets.tier(c.size())).orElse(0);
    }

    /**
     * Whether another road has paved this column: a road sharing it (a merged rival road, a partner's half) takes it as
     * done. Not on the road's own town land, which others' crews pass over without paving.
     */
    static boolean laidByAnother(MinecraftServer server, ServerLevel level, Road self, RouteLine.Point c) {
        for (Road r : Data.get(server).roads.values())
            if (r != self && r.at(c.key()) < r.laid) {
                var owner = dev.primordia.neoforge.claim.Claims.ownerAt(server, level.dimension(), new BlockPos(c.x(), 0, c.z()));
                if (owner.isEmpty() || !owner.get().id().equals(self.builder) || r.builder.equals(self.builder)) return true;
            }
        return false;
    }

    /** Whether anyone of the town is on. */
    static boolean online(MinecraftServer server, Town town) {
        return RivalCities.members(server, town).stream().anyMatch(m -> server.getPlayerList().getPlayer(m) != null);
    }

    static int tier(MinecraftServer server, Town town) {
        return dev.primordia.core.civ.TownStreets.tier(dev.primordia.neoforge.civ.Towns.size(server, town));
    }

    // ---- what the rest of the game reads ------------------------------------------------------------------------

    /** The road's line from a town to a city, once a ride has made one. */
    public static Optional<RouteLine> line(MinecraftServer server, UUID town, UUID city) {
        return Data.get(server).get(town, city).map(r -> r.line).filter(RouteLine::usable);
    }

    /** Whether the crew has paved the whole road: the route counts as a Road without a grading ride. */
    public static boolean paved(MinecraftServer server, UUID town, UUID city) {
        return Data.get(server).get(town, city).map(r -> r.finished).orElse(false);
    }

    /** The town ledger's line about its roads, or empty when it has none. */
    public static Optional<String> ledgerLine(MinecraftServer server, Town town) {
        List<String> parts = new ArrayList<>();
        for (Road r : Data.get(server).of(town.id())) {
            if (!r.line.usable()) continue;
            String to = name(server, r.target);
            if (r.finished) { parts.add("the road to " + to + " is paved"); continue; }
            RoadRules.Plan plan = r.plan();
            if (plan.stop().isPresent() && plan.stop().get().project() && r.progress >= plan.reach()) {
                RouteLine.Point at = r.columns().get(plan.stop().get().index());
                parts.add("the road to " + to + " waits at " + RoadRules.obstacle(plan.stop().get()) + " near " + at.x() + ", " + at.z());
            } else parts.add("the road to " + to + ": " + r.laid + " of " + r.length() + " blocks paved");
        }
        if (parts.isEmpty()) return Optional.empty();
        String s = String.join("; ", parts);
        return Optional.of(Character.toUpperCase(s.charAt(0)) + s.substring(1) + (crew(server, town.id()) == 0 ? ". Hang a shovel on a job board for an Earthworks crew." : "."));
    }

    /** The town's roads for the Atlas: a point every 8 columns, how many are paved, red roads and where the crew waits. */
    public static List<dev.primordia.neoforge.network.OpenAtlasPayload.Road> atlas(MinecraftServer server, Town town) {
        List<dev.primordia.neoforge.network.OpenAtlasPayload.Road> out = new ArrayList<>();
        var robbery = dev.primordia.neoforge.civ.rival.Robbery.Data.get(server);
        for (Road r : Data.get(server).of(town.id())) {
            if (!r.line.usable()) continue;
            List<Integer> xs = new ArrayList<>(), zs = new ArrayList<>();
            List<RouteLine.Point> cols = r.columns();
            int paved = 0;
            for (int i = 0; i < cols.size(); i += 8) {
                xs.add(cols.get(i).x());
                zs.add(cols.get(i).z());
                if (i < r.laid) paved = xs.size();
            }
            xs.add(cols.get(cols.size() - 1).x());
            zs.add(cols.get(cols.size() - 1).z());
            if (r.finished) paved = xs.size();
            RoadRules.Plan plan = r.plan();
            boolean stopped = plan.stop().isPresent() && plan.stop().get().project() && r.progress >= plan.reach();
            RouteLine.Point at = stopped ? cols.get(plan.stop().get().index()) : cols.get(0);
            out.add(new dev.primordia.neoforge.network.OpenAtlasPayload.Road(name(server, r.target), xs, zs, paved,
                    robbery.red(town.id(), r.target), stopped, at.x(), at.z()));
        }
        return out;
    }

    /** A stake was used: which road it marks and how far that road has got. */
    static void describeAt(ServerPlayer p, BlockPos pos) {
        for (Road r : Data.get(p.server).all()) {
            for (int i : r.staked) {
                if (i >= r.length()) continue;
                RouteLine.Point s = RouteLine.side(r.columns(), i, RoadLayer.STAKE_SIDE);
                if (s.x() == pos.getX() && s.z() == pos.getZ()) {
                    Notify.bar(p, Notify.Tone.NOTE, "civ.roads.stake_says", name(p.server, r.target), i, r.length(), r.laid);
                    return;
                }
            }
        }
        Notify.bar(p, Notify.Tone.NOTE, "civ.roads.stake_unknown");
    }

    /** The road whose current stop's marker stands at {@code pos}. */
    static Optional<Road> markerRoad(MinecraftServer server, BlockPos pos) {
        for (Road r : Data.get(server).all()) if (r.marker == pos.asLong()) return Optional.of(r);
        return Optional.empty();
    }

    /** A marker was used: the choices, or (sneaking) paying for the project. */
    static void markerUsed(ServerPlayer p, BlockPos pos, boolean pay) {
        Optional<Road> found = markerRoad(p.server, pos);
        Optional<Town> town = found.flatMap(r -> TownSavedData.get(p.server).get(r.builder));
        if (found.isEmpty() || town.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.roads.marker_stale");
            return;
        }
        Road r = found.get();
        RoadRules.Plan plan = r.plan();
        if (plan.stop().isEmpty() || !plan.stop().get().project() || r.progress < plan.reach()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.roads.marker_stale");
            return;
        }
        RoadRules.Stop s = plan.stop().get();
        String to = name(p.server, r.target);
        Optional<Integer> price = price(p.server, town.get(), s);
        if (price.isEmpty()) {
            if (s.length() > ShapeRules.MAX_TUNNEL) Notify.chat(p, Notify.Tone.HINT, "civ.roads.marker_tunnel_long", to, s.length(), ShapeRules.MAX_TUNNEL);
            else Notify.chat(p, Notify.Tone.HINT, "civ.roads.marker_tunnel", to);
            return;
        }
        boolean member = RivalCities.townOf(p.server, p.getUUID()).map(t -> t.id().equals(r.builder)).orElse(false);
        if (!pay || !member) {
            Notify.chat(p, Notify.Tone.HINT, switch (s.kind()) {
                        case BRIDGE_SITE -> "civ.roads.marker_bridge";
                        case TUNNEL -> "civ.roads.marker_tunnel_paid";
                        default -> "civ.roads.marker_cutting";
                    },
                    to, RoadRules.obstacle(s), price.get());
            return;
        }
        var ledger = TownSavedData.get(p.server).ledger(r.builder);
        if (ledger.amount(Resource.MATERIALS) < price.get()) {
            Notify.chat(p, Notify.Tone.DANGER, "civ.roads.marker_poor", price.get(), ledger.amount(Resource.MATERIALS));
            return;
        }
        TownSavedData.get(p.server).putLedger(r.builder, ledger.spend(Map.of(Resource.MATERIALS, (long) (int) price.get())));
        r.paid.add(s.index());
        r.changed();
        // The marker goes with the payment, so a held or second click can't pay for the next stop along the road.
        r.marker = Long.MIN_VALUE;
        p.serverLevel().removeBlock(pos, false);
        Data.get(p.server).setDirty();
        p.serverLevel().playSound(null, pos, dev.primordia.neoforge.sound.PrimordiaSounds.TRADE_DEAL.get(), SoundSource.BLOCKS, 1, 1);
        Notify.chat(p, Notify.Tone.NEWS, "civ.roads.marker_paid", price.get(), to);
    }

    /** Tests set the Earthworks crew directly (-1: count the town's citizens). */
    public static int forTestsCrew = -1;

    /** Where a road's marker stands (tests). */
    public static Optional<BlockPos> forTestsMarker(Road r) {
        return r.marker == Long.MIN_VALUE ? Optional.empty() : Optional.of(BlockPos.of(r.marker));
    }

    /** Sneak-uses a marker (tests). */
    public static void forTestsMarkerUsed(ServerPlayer p, BlockPos pos) {
        markerUsed(p, pos, true);
    }

    /** Pays for a road's current stop without the marker (tests). */
    public static boolean forTestsPay(MinecraftServer server, UUID town, UUID city) {
        Optional<Road> r = Data.get(server).get(town, city);
        if (r.isEmpty() || r.get().plan().stop().isEmpty()) return false;
        r.get().paid.add(r.get().plan().stop().get().index());
        r.get().changed();
        return true;
    }
}
