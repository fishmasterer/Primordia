package dev.primordia.core.voyage;

import dev.primordia.core.civ.vehicle.VehiclePartSpec;
import dev.primordia.core.civ.vehicle.VehicleParts;
import dev.primordia.core.voyage.ship.Land;
import dev.primordia.core.voyage.ship.Maker;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.ModuleSkin;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.ShipAnim;
import dev.primordia.core.voyage.ship.ShipAnim.Motion;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Side;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;

/**
 * A ship's model, put together from its modules (Sky's pick, 17 Dec: option B, a white hull with trim in your species
 * colour, drawn the way a Cobblemon model sits next to vanilla). Boxes in pixels, 16 to a block. Each module's faces have
 * their own place on one texture ({@link ModuleSkin}); tools from the belt are drawn on their mounts from the parts texture
 * ({@code textures/entity/ship/parts.png}, painted by {@code tools/ship-preview/paint.py} from {@link #partFaces}).
 * Trim faces are painted grey and tinted with the owner's species colour when drawn.
 *
 * <p>Rig space as the vehicles': +z forward, +y up, x to the right, the origin on the ground under the middle.
 */
public final class ShipMesh {
    private ShipMesh() {}

    /** What a box is made of: how it is painted, and whether it is tinted or lit. */
    public enum Mat {
        /** White plates with seams and rivets. */ HULL,
        /** Grey trim, tinted with the species colour. */ TRIM,
        /** Dark ribbed engine casing and legs. */ ENGINE,
        /** The canopy. */ GLASS,
        /** Engine ports, drawn full bright. */ GLOW,
        /** The Star Core, drawn full bright. */ CORE,
        /** What an engine burns: see-through, full bright, and fading to nothing at its far end. Never there on a still ship. */ FLAME,
        /** Boards, as they are: a vehicle's frame, floors and wheels. */ WOOD,
        /** Sails, bags and awnings, tinted as the trim is. */ CLOTH;

        public boolean lit() { return this == GLOW || this == CORE || this == FLAME; }
    }

    /** What a box does when the ship leaves the ground or comes down: nothing, folds up as landing gear, or closes as a ramp. */
    /** {@code GUN} is a gun's barrel: it turns after its pilot's eye and jumps back as it fires. */
    public enum Moves { STILL, GEAR, RAMP, GUN }

    /** How far up a folded box is drawn, in pixels: gear goes into the cell above, a ramp up against its door. */
    public static float folded(Moves m) {
        return switch (m) {
            case STILL, GUN -> 0;
            case GEAR -> ShipLayout.HIGH * 0.75f;
            case RAMP -> ShipLayout.HIGH * 0.3f;
        };
    }

    /** Whether a box folds or closes as its file says, on its own hinges, instead of only rising out of the way. */
    public static boolean hinged(Box b) {
        return b.moves() != Moves.STILL && b.moves() != Moves.GUN && b.anims().stream().anyMatch(a -> a.on() == ShipAnim.On.GEAR || a.on() == ShipAnim.On.RAMP);
    }

    /**
     * A box, in pixels (a module's file has it in sixteenths of its cell).
     *
     * @param metal what a ship's module is made of, or null for what isn't one: its plates and trim are painted plain on the
     *              texture and take their colour as they are drawn, from this or from the ship's coat
     */
    public record Box(float x0, float y0, float z0, float x1, float y1, float z1, Mat mat, Moves moves, List<ShipAnim.Anim> anims, Maker.Skin metal) {
        public Box(float x0, float y0, float z0, float x1, float y1, float z1, Mat mat) {
            this(x0, y0, z0, x1, y1, z1, mat, Moves.STILL, List.of(), null);
        }

        public Box(float x0, float y0, float z0, float x1, float y1, float z1, Mat mat, Moves moves, List<ShipAnim.Anim> anims) {
            this(x0, y0, z0, x1, y1, z1, mat, moves, anims, null);
        }

        /** The same box made of this. */
        public Box of(Maker.Skin metal) {
            return new Box(x0, y0, z0, x1, y1, z1, mat, moves, anims, metal);
        }

        /** The colour it is drawn in, of its own or in a coat; a coat below nought is none. */
        public int tone(int coat) {
            if (coat >= 0 || metal == null) return coat < 0 ? 0xFFFFFF : coat;
            return mat == Mat.HULL ? metal.hull() : mat == Mat.TRIM ? metal.trim() : 0xFFFFFF;
        }

        /** Whether it is always where it stands still, and there. */
        public boolean stays() {
            return moves == Moves.STILL && mat != Mat.FLAME && anims.stream().allMatch(a -> a.does().light());
        }

        /** A belt tool's or a vehicle part's box at the size it is drawn. */
        public Box scaled() {
            return scaled(ShipLayout.SCALE, ShipLayout.SCALE);
        }

        /** A module's box at the size it is drawn on a ship. */
        public Box inCell() {
            return scaled(ShipLayout.WIDE / 16f, ShipLayout.HIGH / 16f);
        }

        private Box scaled(float k, float up) {
            return new Box(x0 * k, y0 * up, z0 * k, x1 * k, y1 * up, z1 * k, mat, moves, anims.stream().map(a -> a.scaled(k, up)).toList(), metal);
        }
    }

    /**
     * One face of a box: its four corners in pixels, in texture order (top-left, top-right, bottom-right,
     * bottom-left), its size in texels, where it sits on the texture, what its box does on a ship, and how much light reaches
     * each corner past the rest of the ship, 1 for all of it, or null for a face that nothing shades.
     */
    public record Face(Box box, char side, float[][] corners, int w, int h, int u, int v, int cell, List<Motion> motions, float[] open) {
        public Face(Box box, char side, float[][] corners, int w, int h, int u, int v, int cell, List<Motion> motions) {
            this(box, side, corners, w, h, u, v, cell, motions, null);
        }

        Face open(float[] light) {
            return new Face(box, side, corners, w, h, u, v, cell, motions, light);
        }

        /** A face of no one module, painted as the ship is, that never moves. */
        public Face(Box box, char side, float[][] corners, int w, int h, int u, int v) {
            this(box, side, corners, w, h, u, v, -1, List.of());
        }

        /** A face of a module's cell that never moves. */
        public Face(Box box, char side, float[][] corners, int w, int h, int u, int v, int cell) {
            this(box, side, corners, w, h, u, v, cell, List.of());
        }

        /** A face of no one module, moving as its box says. */
        public Face(Box box, char side, float[][] corners, int w, int h, int u, int v, List<Motion> motions) {
            this(box, side, corners, w, h, u, v, -1, motions);
        }
    }

    /** A small jet that turns, lifts or stops the ship: where it is and which way it blows, in blocks of rig space. */
    public record Jet(float[] at, float[] way) {}

    /**
     * The cell a module's faces carry ({@link Face#cell}), so a section painted its own way can be found as it is drawn.
     * Never negative: cells run from -1 to 9.
     */
    public static int cellKey(int x, int y, int z) {
        return ((y + 1) * 16 + z + 1) * 16 + x + 1;
    }

    /** The textures are this wide. */
    public static final int ATLAS_W = 512;

    // ---- a ship from its modules -------------------------------------------------------------------------------

    /** Half length and half width in blocks, and the height from the ground to the top. */
    public record Frame(double hl, double hw, double high) {}

    /**
     * A ship ready to draw.
     *
     * @param faces  the modules, on {@link ModuleSkin}'s texture
     * @param tools  the belt's tools on their mounts, on the parts texture
     * @param seats  where each seat is, in blocks of rig space, the pilot's first
     * @param origin where the corner of cell 0, 0, 0 sits, in pixels of rig space
     * @param jets   see {@link #jets}
     * @param ramps  its bay doors' ramps, which the faces have as they lie on flat ground
     */
    public record Model(List<Face> faces, List<Face> tools, Frame frame, double[][] seats, float[] origin, List<Jet> jets, List<ShipRamp> ramps) {}

    private record Key(ShipLayout layout, int version) {}

    /** The ships drawn lately; a ship's model never changes, so any thread may use one. */
    private static final Map<Key, Model> MODELS = new LinkedHashMap<>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Model> e) {
            return size() > 64;
        }
    };

    /** A layout's model, worked out once for each layout. Names and paint don't change it. */
    public static Model model(ShipLayout l) {
        Key k = new Key(l.unpainted(), Modules.version());
        synchronized (MODELS) {
            Model m = MODELS.get(k);
            if (m == null) MODELS.put(k, m = build(l));
            return m;
        }
    }

    private static Model build(ShipLayout l) {
        ModuleSkin skin = ModuleSkin.current();
        List<Face> faces = new ArrayList<>(), tools = new ArrayList<>();
        for (Placed p : l.modules()) for (Face f : skin.faces(p.id())) faces.add(placed(f, p));
        mounted(l).forEach((p, on) -> {
            for (int i = 0; i < on.size() && !built(p); i++) for (Face f : onMount(on.get(i), p, i)) tools.add(fires(placed(f, p), on.get(i), p));
        });
        float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
        // Not by a ramp, which lies out of its door when the ship is down.
        for (List<Face> some : List.of(faces, tools)) for (Face f : some) if (f.box().moves() != Moves.RAMP) for (float[] c : f.corners()) for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], c[k]);
            hi[k] = Math.max(hi[k], c[k]);
        }
        if (faces.isEmpty()) {
            lo = new float[]{0, 0, 0};
            hi = new float[]{5 * ShipLayout.WIDE, ShipLayout.HIGH, 7 * ShipLayout.WIDE};
        }
        // Measured by the modules alone, so that how they join never moves a seat or a hit box.
        float[] origin = {-(lo[0] + hi[0]) / 2, -lo[1], -(lo[2] + hi[2]) / 2};
        List<List<Face>> set = apart(moved(joined(l, skin, List.of()), origin), moved(tools, origin));
        faces = set.get(0);
        List<ShipRamp> ramps = l.vehicle() ? List.of() : ShipRamp.of(faces);
        return new Model(flat(faces, ramps), set.get(1),
                new Frame((hi[2] - lo[2]) / 32.0, (hi[0] - lo[0]) / 32.0, (hi[1] - lo[1]) / 16.0), seats(l, origin), origin, jets(l, origin), ramps);
    }

    /** How far a tool jumps back as it fires, in pixels. */
    private static final float RECOIL = 2.2f;

    /** How far a gun on a hardpoint follows its pilot's eye, in degrees either way: across, and up and down. */
    static final float GIMBAL = 25, GIMBAL_TILT = 15;

    /**
     * A tool jumps back as it fires and turns after its pilot's eye: a turret under a tool mount all the way round and from a
     * little above level to well below, a gun on a hardpoint or under a cockpit a little either way. Looks only: it works from
     * its {@link #muzzle} where it points.
     */
    private static Face fires(Face f, ShipPart tool, Placed on) {
        boolean turret = on.variant().map(v -> v.kind() == ModuleKind.TOOL_MOUNT).orElse(false);
        float[] pivot = turret ? in(on, 8, 9, 8) : in(on, 8, 7, 6);
        // A mount turned a quarter faces a quarter round, so a turret first turns back to the ship's nose.
        float facing = 90f * on.turn(), wide = turret ? 180 : GIMBAL, tilt = turret ? 60 : GIMBAL_TILT, up = turret ? 20 : GIMBAL_TILT;
        float[] across = {-wide / 180f, wide / 180f}, down = {-up / 90f, tilt / 90f};
        List<Motion> m = new ArrayList<>(f.motions()); // its own glow
        m.addAll(List.of(
                new Motion(ShipAnim.Does.SLIDE, ShipAnim.On.FIRE, 0, RECOIL, new float[3], way(on, new float[]{0, 0, -1}, true), tool),
                new Motion(ShipAnim.Does.SWING, ShipAnim.On.TILT, -up, tilt, pivot, way(on, new float[]{1, 0, 0}, false), tool, down, false),
                new Motion(ShipAnim.Does.SWING, ShipAnim.On.AIM, wide - (turret ? facing : 0), -wide - (turret ? facing : 0), pivot, new float[]{0, 1, 0}, tool, across, false)));
        return new Face(f.box(), f.side(), f.corners(), f.w(), f.h(), f.u(), f.v(), f.cell(), m);
    }

    /**
     * Where a ship's small jets are: two on each side, one near the nose and one near the tail, two under it, and one either side
     * of the nose that blows ahead. In that order: right front, right back, left front, left back, under front, under back, nose.
     */
    private static List<Jet> jets(ShipLayout l, float[] origin) {
        List<float[]> hull = new ArrayList<>();
        for (Placed p : l.modules()) for (Shown b : shown(l, p)) if (b.stays() && b.mat() != Mat.GLASS && b.box()[3] - b.box()[0] > 3 && b.box()[4] - b.box()[1] > 3 && b.box()[5] - b.box()[2] > 3) hull.add(b.box());
        if (hull.isEmpty()) return List.of();
        double lo = hull.stream().mapToDouble(b -> b[2]).min().orElseThrow(), hi = hull.stream().mapToDouble(b -> b[5]).max().orElseThrow();
        List<Jet> out = new ArrayList<>();
        for (int side : new int[]{1, -1, 0}) for (boolean front : new boolean[]{true, false}) {
            int along = side == 0 ? 1 : 0;
            boolean up = side == 1;
            // The one furthest out in that third of the ship.
            double from = front ? hi - (hi - lo) * 0.38 : lo, to = front ? hi : lo + (hi - lo) * 0.38;
            float[] b = hull.stream().filter(h -> (h[2] + h[5]) / 2 >= from && (h[2] + h[5]) / 2 <= to)
                    .max(Comparator.comparingDouble(h -> up ? h[along + 3] : -h[along])).orElse(null);
            if (b == null) b = hull.stream().max(Comparator.comparingDouble(h -> up ? h[along + 3] : -h[along])).orElseThrow();
            float[] at = {(b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2}, way = new float[3];
            at[along] = up ? b[along + 3] : b[along];
            way[along] = up ? 1 : -1;
            out.add(jet(at, way, origin));
        }
        float[] nose = hull.stream().max(Comparator.comparingDouble(h -> h[5])).orElseThrow();
        for (float x : new float[]{nose[0] + 1.5f, nose[3] - 1.5f}) out.add(jet(new float[]{x, nose[1] + 1.5f, nose[5]}, new float[]{0, 0, 1}, origin));
        return List.copyOf(out);
    }

    private static Jet jet(float[] at, float[] way, float[] origin) {
        return new Jet(new float[]{(at[0] + origin[0]) / 16, (at[1] + origin[1]) / 16, (at[2] + origin[2]) / 16}, way);
    }

    /** One box of a module as it stands on its ship: which it is on the skin, and its corners in pixels from the grid's corner. */
    private record Shown(Placed of, int at, Mat mat, boolean stays, boolean ramp, float[] box) {}

    /** What sits on a ship's hull and has no inside: it rests on what it is fitted to, however high that fills its own cell. */
    private static final java.util.Set<ModuleKind> RESTS = java.util.EnumSet.of(ModuleKind.HARDPOINT, ModuleKind.SHIELD, ModuleKind.FITTING);

    /**
     * How far a module is drawn from its cell, in pixels: few parts fill theirs, so a gun, a shield or a small fitting that is
     * joined to one other part moves in against it, down onto a low roof or in against a flank. Nothing for any other.
     */
    static float[] rest(ShipLayout l, Placed p) {
        float[] none = new float[3];
        if (l.vehicle() || p.variant().filter(v -> RESTS.contains(v.kind())).isEmpty()) return none;
        List<ShipLayout.Touch> on = l.touching(p).stream().filter(t -> t.joined(p)).toList();
        if (on.isEmpty() || on.stream().anyMatch(t -> t.side() != on.get(0).side() || !t.other().equals(on.get(0).other()))) return none;
        Side s = on.get(0).side();
        int along = s.x != 0 ? 0 : s.y != 0 ? 1 : 2, a = (along + 1) % 3, b = (along + 2) % 3;
        boolean up = s.x + s.y + s.z > 0;
        float widest = 0, by = 0;
        for (Shown f : unmoved(l, p)) for (Shown t : unmoved(l, on.get(0).other())) {
            if (!f.stays() || !t.stays() || t.ramp()) continue;
            float[] x = f.box(), y = t.box();
            float wide = Math.min(x[a + 3], y[a + 3]) - Math.max(x[a], y[a]), high = Math.min(x[b + 3], y[b + 3]) - Math.max(x[b], y[b]);
            float gap = up ? y[along] - x[along + 3] : x[along] - y[along + 3];
            if (wide < 2 || high < 2 || gap < -TOUCH) continue;
            // The nearest large faces, not a far floor that something stands in front of.
            float worth = wide * high / (1 + gap * gap / 16);
            if (worth <= widest) continue;
            widest = worth;
            by = gap;
        }
        if (by > 0) none[along] = up ? by : -by;
        return none;
    }

    /** The boxes a module shows with what is beside it on its ship, where they are drawn. */
    private static List<Shown> shown(ShipLayout l, Placed p) {
        float[] by = rest(l, p);
        List<Shown> all = unmoved(l, p);
        if (by[0] == 0 && by[1] == 0 && by[2] == 0) return all;
        return all.stream().map(b -> new Shown(b.of(), b.at(), b.mat(), b.stays(), b.ramp(), new float[]{b.box()[0] + by[0], b.box()[1] + by[1], b.box()[2] + by[2],
                b.box()[3] + by[0], b.box()[4] + by[1], b.box()[5] + by[2]})).toList();
    }

    /** The same as they stand in its own cell. */
    private static List<Shown> unmoved(ShipLayout l, Placed p) {
        ModuleVariant v = p.variant().orElse(null);
        if (v == null) return List.of();
        Map<Side, Optional<ModuleKind>> beside = new java.util.EnumMap<>(Side.class);
        boolean alone = true;
        List<ShipLayout.Touch> touching = l.touching(p);
        for (Side s : Side.values()) {
            Side way = s.placed(p.turn(), p.flip());
            List<ShipLayout.Touch> on = touching.stream().filter(t -> t.side() == way).toList();
            if (on.isEmpty()) beside.put(s, Optional.empty());
            // Of several against one side of a big module, one that joins is enough.
            else for (ShipLayout.Touch t : on) if (t.joined(p) && !beside.containsKey(s)) {
                alone = false;
                t.other().variant().ifPresent(o -> beside.put(s, Optional.of(o.kind())));
            }
        }
        java.util.Set<Integer> hidden = new java.util.HashSet<>();
        List<Shown> out = new ArrayList<>(), more = new ArrayList<>();
        int at = v.boxes().size();
        for (ModuleVariant.Joint j : Modules.joints(p.id())) {
            if (!alone && j.unless().stream().noneMatch(s -> beside.getOrDefault(s, Optional.empty()).isPresent()) && j.sides().stream().anyMatch(s -> beside.containsKey(s) && j.fits(beside.get(s).orElse(null)))) {
                hidden.addAll(j.hide());
                for (int i = 0; i < j.boxes().size(); i++) more.add(shown(p, at + i, j.boxes().get(i)));
            }
            at += j.boxes().size();
        }
        for (int i = 0; i < v.boxes().size(); i++) if (!hidden.contains(i)) out.add(shown(p, i, v.boxes().get(i)));
        out.addAll(more);
        return out;
    }

    private static Shown shown(Placed p, int at, Box small) {
        Box b = small.inCell();
        float[] one = spot(p, b.x0(), b.y0(), b.z0()), two = spot(p, b.x1(), b.y1(), b.z1()), box = new float[6];
        for (int k = 0; k < 3; k++) {
            box[k] = Math.min(one[k], two[k]);
            box[k + 3] = Math.max(one[k], two[k]);
        }
        return new Shown(p, at, b.mat(), b.stays(), b.moves() == Moves.RAMP, box);
    }

    /**
     * Every face of a ship's modules as they look side by side, with what closes the gaps between them, without those nobody can see.
     *
     * @param out those that are there but aren't drawn
     */
    private static List<Face> joined(ShipLayout l, ModuleSkin skin, List<Placed> out) {
        List<Shown> all = new ArrayList<>();
        for (Placed p : l.modules()) if (!out.contains(p)) all.addAll(shown(l, p));
        List<Box> necks = necks(l, out);
        List<float[]> walls = new ArrayList<>();
        for (Shown b : all) if (b.stays() && b.mat() != Mat.GLASS) walls.add(b.box());
        for (Box b : necks) walls.add(new float[]{b.x0(), b.y0(), b.z0(), b.x1(), b.y1(), b.z1()});
        List<Face> faces = new ArrayList<>();
        Map<Placed, float[]> rests = new java.util.HashMap<>();
        for (Shown b : all) for (Face f : skin.box(b.of().id(), b.at())) {
            Face at = placed(f, b.of());
            ShipPart tool = f.box().moves() == Moves.GUN ? b.of().variant().filter(ModuleVariant::fired).map(v -> v.gun().tool()).orElse(null) : null;
            if (tool != null) at = fires(at, tool, b.of());
            at = moved(at, rests.computeIfAbsent(b.of(), p -> rest(l, p)));
            if (!b.stays() || !covered(at, walls)) faces.add(at);
        }
        for (Box b : necks) for (Face f : neck(b, skin.neck(b.mat()))) if (!covered(f, walls)) faces.add(f);
        return l.vehicle() ? faces : shaded(faces, walls);
    }

    /** Faces nearer than this in depth, in pixels, flicker through each other, and how far the one behind is set back for it. */
    private static final float FLUSH = 0.05f, BACK = 0.06f;

    /** A face as it lies in its plane: how far out that is, and from where to where it goes along the other two. */
    private record Flat(Face face, boolean tool, int along, float out, float at, float a0, float a1, float b0, float b1) {
        static Flat of(Face f, boolean tool) {
            float[] lo = f.corners()[0].clone(), hi = lo.clone();
            for (float[] c : f.corners()) for (int k = 0; k < 3; k++) {
                lo[k] = Math.min(lo[k], c[k]);
                hi[k] = Math.max(hi[k], c[k]);
            }
            int along = f.side() == 'e' || f.side() == 'w' ? 0 : f.side() == 'u' || f.side() == 'd' ? 1 : 2, a = (along + 1) % 3, b = (along + 2) % 3;
            return new Flat(f, tool, along, f.side() == 'e' || f.side() == 'u' || f.side() == 's' ? 1 : -1, lo[along], lo[a], hi[a], lo[b], hi[b]);
        }

        float size() {
            return (a1 - a0) * (b1 - b0);
        }

        boolean shares(Flat o) {
            return Math.min(a1, o.a1) - Math.max(a0, o.a0) > 0.01f && Math.min(b1, o.b1) - Math.max(b0, o.b0) > 0.01f;
        }
    }

    /**
     * Who stays in front where faces share a plane: one made to stand a hair out from the rest, then a part before what joins it to
     * the next, a lamp before plates, then the larger. The rest only keeps it the same whatever order a ship was built in.
     */
    private static final Comparator<Flat> FRONT = Comparator.comparingInt((Flat f) -> -Math.round(f.out * f.at * 100))
            .thenComparing(f -> f.face.cell() < 0).thenComparing(f -> !f.face.box().mat().lit()).thenComparing(f -> -f.size())
            .thenComparing(Flat::at).thenComparing(Flat::a0).thenComparing(Flat::b0).thenComparing(Flat::a1)
            .thenComparing(f -> f.face.box().mat()).thenComparing(f -> f.face.v()).thenComparing(f -> f.face.u());

    /**
     * The same faces with none in the plane of another that looks the same way and shares some of it: neither would be in front, and
     * they would flicker through each other. One is set back by a hair, too little to see. Parts meet in too many ways for
     * their files to keep clear of it.
     *
     * @return the hull's, then its tools'
     */
    private static List<List<Face>> apart(List<Face> faces, List<Face> tools) {
        List<List<Face>> out = List.of(new ArrayList<>(faces.size()), new ArrayList<>(tools.size()));
        List<Flat> all = new ArrayList<>(faces.size() + tools.size());
        for (int i = 0; i < 2; i++) for (Face f : i == 0 ? faces : tools) {
            // A flame is see-through, and a ramp lies out of its door.
            if (f.box().mat() == Mat.FLAME || f.box().moves() == Moves.RAMP) out.get(i).add(f);
            else all.add(Flat.of(f, i == 1));
        }
        all.sort(FRONT);
        Map<Long, List<Flat>> planes = new java.util.HashMap<>();
        for (Flat f : all) {
            float at = f.at;
            for (Flat o = flush(planes, f, at); o != null; o = flush(planes, f, at)) at = f.out > 0 ? Math.min(at, o.at) - BACK : Math.max(at, o.at) + BACK;
            float[] by = new float[3];
            by[f.along] = at - f.at;
            Face set = moved(f.face, by, false);
            out.get(f.tool ? 1 : 0).add(set);
            planes.computeIfAbsent(plane(f, at, 0), k -> new ArrayList<>()).add(new Flat(set, f.tool, f.along, f.out, at, f.a0, f.a1, f.b0, f.b1));
        }
        return out;
    }

    private static long plane(Flat f, float at, int next) {
        return ((long) Math.floor(at / FLUSH) + next) * 128 + f.face.side();
    }

    /** A face already in its place that this one would flicker with if it lay there, or null. */
    private static Flat flush(Map<Long, List<Flat>> planes, Flat f, float at) {
        for (int next = -1; next <= 1; next++) for (Flat o : planes.getOrDefault(plane(f, at, next), List.of())) if (Math.abs(o.at - at) < FLUSH && o.shares(f)) return o;
        return null;
    }

    /** The grid that light is worked out on, in pixels, and how many steps of it a hull shades what is near. */
    private static final int LIGHT = 4, REACH = 5;

    /**
     * The same faces with less light on those that stand in a corner, a gap or under something, as the game shades blocks: a
     * ship is drawn as one thing that moves, so the game doesn't.
     */
    private static List<Face> shaded(List<Face> faces, List<float[]> walls) {
        if (walls.isEmpty()) return faces;
        int[] lo = new int[3], n = new int[3];
        for (int k = 0; k < 3; k++) {
            int at = k;
            lo[k] = (int) Math.floor(walls.stream().mapToDouble(w -> w[at]).min().orElse(0) / LIGHT);
            n[k] = (int) Math.ceil(walls.stream().mapToDouble(w -> w[at + 3]).max().orElse(0) / LIGHT) - lo[k];
        }
        java.util.BitSet full = new java.util.BitSet(n[0] * n[1] * n[2]);
        for (float[] w : walls) {
            int[] a = new int[3], b = new int[3];
            for (int k = 0; k < 3; k++) {
                a[k] = Math.max(0, Math.round(w[k] / LIGHT) - lo[k]);
                b[k] = Math.min(n[k], Math.round(w[k + 3] / LIGHT) - lo[k]);
            }
            for (int x = a[0]; x < b[0]; x++) for (int y = a[1]; y < b[1]; y++) if (b[2] > a[2]) full.set((x * n[1] + y) * n[2] + a[2], (x * n[1] + y) * n[2] + b[2]);
        }
        List<Face> out = new ArrayList<>(faces.size());
        for (Face f : faces) out.add(f.box().mat().lit() ? f : f.open(light(f, full, lo, n)));
        return out;
    }

    /**
     * How much light reaches each corner of a face: how far one sees outward and aslant from there before the ship is in the
     * way. Only where the corner is and which way it faces count, so that faces side by side shade into each other.
     */
    private static float[] light(Face f, java.util.BitSet full, int[] lo, int[] n) {
        int along = f.side() == 'e' || f.side() == 'w' ? 0 : f.side() == 'u' || f.side() == 'd' ? 1 : 2, a = (along + 1) % 3, b = (along + 2) % 3;
        int out = f.side() == 'e' || f.side() == 'u' || f.side() == 's' ? 1 : -1;
        float[] open = new float[4];
        int[] p = new int[3];
        for (int s = 0; s < 4; s++) {
            float[] c = f.corners()[s];
            int seen = 0;
            for (double i : ASLANT) for (double j : ASLANT) {
                int step = 0;
                for (; step < REACH; step++) {
                    p[along] = (int) Math.floor(c[along] / LIGHT + out * (0.5 + step)) - lo[along];
                    p[a] = (int) Math.floor(c[a] / LIGHT + i * (0.6 + step)) - lo[a];
                    p[b] = (int) Math.floor(c[b] / LIGHT + j * (0.6 + step)) - lo[b];
                    if (p[0] >= 0 && p[1] >= 0 && p[2] >= 0 && p[0] < n[0] && p[1] < n[1] && p[2] < n[2] && full.get((p[0] * n[1] + p[1]) * n[2] + p[2])) break;
                }
                seen += step;
            }
            open[s] = 0.55f + 0.45f * Math.min(1, 1.15f * seen / (REACH * ASLANT.length * ASLANT.length));
        }
        return open;
    }

    private static final double[] ASLANT = {-1.2, -0.4, 0.4, 1.2};

    /** A ship's faces with every ramp opening onto flat ground as high as the ship stands. */
    private static List<Face> flat(List<Face> faces, List<ShipRamp> ramps) {
        return laid(faces, ramps, ramps.stream().map(ShipRamp::flat).toList());
    }

    private static List<Face> laid(List<Face> faces, List<ShipRamp> ramps, List<ShipRamp.Lie> lies) {
        if (ramps.isEmpty()) return faces;
        List<Face> out = new ArrayList<>(faces.size());
        for (Face f : faces) if (!ShipRamp.has(f)) out.add(f);
        for (int i = 0; i < ramps.size(); i++) out.addAll(ramps.get(i).laid(lies.get(i)));
        return List.copyOf(out);
    }

    /** The same ship with its ramps opening onto the ground there is: how each lies, in their order. */
    public static Model laid(Model m, List<ShipRamp.Lie> lies) {
        return new Model(laid(m.faces(), m.ramps(), lies), m.tools(), m.frame(), m.seats(), m.origin(), m.jets(), m.ramps());
    }

    /** Whether another box lies right against all of a face, or all round it. */
    private static boolean covered(Face f, List<float[]> walls) {
        float[] lo = f.corners()[0].clone(), hi = lo.clone();
        for (float[] c : f.corners()) for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], c[k]);
            hi[k] = Math.max(hi[k], c[k]);
        }
        int along = f.side() == 'e' || f.side() == 'w' ? 0 : f.side() == 'u' || f.side() == 'd' ? 1 : 2, a = (along + 1) % 3, b = (along + 2) % 3;
        boolean up = f.side() == 'e' || f.side() == 'u' || f.side() == 's';
        float at = lo[along], e = 0.01f;
        for (float[] w : walls) {
            if (w[a] > lo[a] + e || w[a + 3] < hi[a] - e || w[b] > lo[b] + e || w[b + 3] < hi[b] - e) continue;
            // It starts at the face or behind it, and goes on past it.
            if (up ? w[along] <= at + e && w[along + 3] > at + e : w[along + 3] >= at - e && w[along] < at - e) return true;
            // Or it ends in the same plane and is the larger: the two would flicker.
            if (Math.abs(w[up ? along + 3 : along] - at) <= e && (w[a + 3] - w[a]) * (w[b + 3] - w[b]) > (hi[a] - lo[a]) * (hi[b] - lo[b]) + e) return true;
        }
        return false;
    }

    /** Two modules nearer than this, in pixels, touch. */
    private static final float TOUCH = 0.5f;

    /**
     * What closes the gaps between modules that are joined: a module seldom fills its cell, so its neighbour would hang in the
     * air. Each is a dark box from one to the other, as wide as both are where they face each other; between plates that all
     * but meet it is more plates, flush with both. In pixels from the grid's corner. Looks only: nothing else counts them.
     */
    static List<Box> necks(ShipLayout l) {
        return necks(l, List.of());
    }

    private static List<Box> necks(ShipLayout l, List<Placed> not) {
        List<Box> out = new ArrayList<>();
        record Pair(Side side, Placed other) {}
        for (Placed p : l.modules()) for (Pair n : l.touching(p).stream().filter(t -> t.joined(p)).map(t -> new Pair(t.side(), t.other())).distinct().toList()) {
            Side s = n.side();
            Placed q = n.other();
            if (s != Side.RIGHT && s != Side.UP && s != Side.FRONT || not.contains(p) || not.contains(q)) continue;
            // A vehicle's parts meet as they are, but for what stands on a low body: with nothing under it, it shows as soon as it tips.
            if (l.vehicle() && (s != Side.UP || !body(p) || soft(q))) continue;
            int along = s.x != 0 ? 0 : s.y != 0 ? 1 : 2, a = (along + 1) % 3, b = (along + 2) % 3;
            Box plates = l.vehicle() ? null : plates(l, p, q, along, a, b);
            if (plates != null) {
                out.add(plates);
                continue;
            }
            List<float[]> from = solid(l, p), to = solid(l, q);
            if (from.isEmpty() || to.isEmpty()) continue;
            float[] best = null;
            double most = 0;
            boolean touch = false;
            for (float[] f : from) for (float[] t : to) {
                float a0 = Math.max(f[a], t[a]), a1 = Math.min(f[a + 3], t[a + 3]), b0 = Math.max(f[b], t[b]), b1 = Math.min(f[b + 3], t[b + 3]), gap = t[along] - f[along + 3];
                if (a1 - a0 < 2 || b1 - b0 < 2) continue;
                touch |= gap <= TOUCH;
                // Between the nearest large faces, not between two far walls that something else stands in front of.
                double worth = (a1 - a0) * (b1 - b0) / (1 + Math.max(0, gap) * gap);
                if (gap <= TOUCH || worth <= most) continue;
                most = worth;
                best = new float[6];
                best[along] = f[along + 3];
                best[along + 3] = t[along];
                best[a] = a0;
                best[a + 3] = a1;
                best[b] = b0;
                best[b + 3] = b1;
            }
            if (touch) continue;
            if (best == null && l.vehicle()) continue;
            if (best == null) best = slanted(from, to, along, a, b);
            // A little into both, and a little in from their edges, so no two faces lie in one plane.
            best[along] -= 1;
            best[along + 3] += 1;
            for (int k : new int[]{a, b}) {
                float in = Math.min(1, (best[k + 3] - best[k]) / 4);
                best[k] += in;
                best[k + 3] -= in;
            }
            out.add(new Box(best[0], best[1], best[2], best[3], best[4], best[5], Mat.ENGINE));
        }
        return out;
    }

    private static boolean body(Placed p) {
        return VehicleParts.spec(p).map(v -> v.group() == VehiclePartSpec.Group.BODY).orElse(false);
    }

    /** One of cloth, such as a balloon, hangs or floats by itself. */
    private static boolean soft(Placed p) {
        return VehicleParts.spec(p).map(VehiclePartSpec::soft).orElse(false);
    }

    /** The widest gap, in pixels, that plates run on over. */
    private static final float SEAM = 3 * ShipLayout.SCALE;

    /** What makes one hull of two modules whose plates face each other over a seam, or null. */
    private static Box plates(ShipLayout l, Placed p, Placed q, int along, int a, int b) {
        float[] best = null;
        float most = 0;
        for (Shown f : shown(l, p)) for (Shown t : shown(l, q)) {
            if (f.mat() != Mat.HULL || t.mat() != Mat.HULL || !f.stays() || !t.stays()) continue;
            float[] x = f.box(), y = t.box(), n = new float[6];
            n[along] = x[along + 3];
            n[along + 3] = y[along];
            float gap = n[along + 3] - n[along], size = 1;
            for (int k : new int[]{a, b}) {
                n[k] = Math.max(x[k], y[k]);
                n[k + 3] = Math.min(x[k + 3], y[k + 3]);
                size *= Math.max(0, n[k + 3] - n[k]);
            }
            if (gap <= 0.01f || gap > SEAM || size <= most) continue;
            most = size;
            best = n;
        }
        // Only where that is most of a wall: a wing's root has its own dark neck.
        return most < ShipLayout.side(a) * ShipLayout.side(b) / 4f ? null : new Box(best[0], best[1], best[2], best[3], best[4], best[5], Mat.HULL).of(ModuleSkin.metal(p.id()));
    }

    /** Whether two placed modules touch, on their own or by a neck between them. */
    public static boolean meet(ShipLayout l, Placed p, Placed q) {
        List<float[]> of = new ArrayList<>(solid(l, q));
        List<float[]> all = new ArrayList<>(solid(l, p));
        for (float[] f : all) for (float[] t : of) if (touches(f, t)) return true;
        for (Box b : necks(l)) {
            float[] n = {b.x0(), b.y0(), b.z0(), b.x1(), b.y1(), b.z1()};
            if (all.stream().anyMatch(f -> touches(f, n)) && of.stream().anyMatch(t -> touches(t, n))) return true;
        }
        return false;
    }

    /** Whether two placed modules touch with nothing between them. */
    public static boolean rests(ShipLayout l, Placed p, Placed q) {
        List<float[]> of = solid(l, q);
        return solid(l, p).stream().anyMatch(f -> of.stream().anyMatch(t -> touches(f, t)));
    }

    private static boolean touches(float[] f, float[] t) {
        for (int k = 0; k < 3; k++) if (f[k] > t[k + 3] + TOUCH || t[k] > f[k + 3] + TOUCH) return false;
        return true;
    }

    /** For two that don't face each other anywhere: a bar from the outermost of one to the outermost of the other, wide enough to meet both. */
    private static float[] slanted(List<float[]> from, List<float[]> to, int along, int a, int b) {
        float[] f = from.stream().max(Comparator.comparingDouble(x -> x[along + 3])).orElseThrow(), t = to.stream().min(Comparator.comparingDouble(x -> x[along])).orElseThrow();
        float[] out = new float[6];
        out[along] = Math.min(f[along + 3], t[along] - 1);
        out[along + 3] = Math.max(t[along], f[along + 3] + 1);
        for (int k : new int[]{a, b}) {
            out[k] = Math.min(Math.max(f[k], t[k]), Math.min(f[k + 3], t[k + 3])) - 2;
            out[k + 3] = Math.max(Math.max(f[k], t[k]), Math.min(f[k + 3], t[k + 3])) + 2;
        }
        return out;
    }

    /** A placed module's boxes that stay where they are, low and high corners, in pixels from the grid's corner. */
    private static List<float[]> solid(ShipLayout l, Placed p) {
        return shown(l, p).stream().filter(b -> b.mat() != Mat.FLAME && !b.ramp()).map(Shown::box).toList();
    }

    /** A neck's faces, each cut from the patch for its side. */
    private static List<Face> neck(Box box, List<Face> patch) {
        List<Face> out = new ArrayList<>(6), laid = layout(List.of(box));
        for (int i = 0; i < 6; i++) {
            Face f = laid.get(i), from = patch.get(i);
            out.add(new Face(f.box(), f.side(), f.corners(), Math.min(f.w(), from.w()), Math.min(f.h(), from.h()), from.u(), from.v(), f.cell()));
        }
        return out;
    }

    /** A spot in a module's cell, once the module is flipped, turned and put in its place, in pixels from the grid's corner. */
    private static float[] spot(Placed p, float x, float y, float z) {
        float half = ShipLayout.WIDE / 2f, dx = (p.flip() ? ShipLayout.WIDE - x : x) - half, dz = z - half;
        for (int i = 0; i < p.turn(); i++) {
            float was = dx;
            dx = dz;
            dz = -was;
        }
        return new float[]{p.x() * ShipLayout.WIDE + half + dx, p.y() * ShipLayout.HIGH + y, p.z() * ShipLayout.WIDE + half + dz};
    }

    /** The same for a spot counted in sixteenths of the cell. */
    private static float[] in(Placed p, float x, float y, float z) {
        return spot(p, x * ShipLayout.WIDE / 16, y * ShipLayout.HIGH / 16, z * ShipLayout.WIDE / 16);
    }

    /** A placed module's boxes in cells of the build space, each as its low and high corners: what a click on it hits. */
    public static List<float[]> cells(Placed p) {
        List<float[]> out = new ArrayList<>();
        p.variant().ifPresent(v -> {
            for (Box small : v.boxes()) {
                Box b = small.inCell();
                float[] a = spot(p, b.x0(), b.y0(), b.z0()), c = spot(p, b.x1(), b.y1(), b.z1()), box = new float[6];
                for (int k = 0; k < 3; k++) {
                    box[k] = Math.min(a[k], c[k]) / ShipLayout.side(k);
                    box[k + 3] = Math.max(a[k], c[k]) / ShipLayout.side(k);
                }
                out.add(box);
            }
        });
        return out;
    }

    private static final String SIDES = "nesw";

    private static Face placed(Face f, Placed p) {
        float[][] c = new float[4][];
        for (int k = 0; k < 4; k++) c[k] = spot(p, f.corners()[k][0], f.corners()[k][1], f.corners()[k][2]);
        char side = f.side();
        if (p.flip()) side = side == 'e' ? 'w' : side == 'w' ? 'e' : side;
        int at = SIDES.indexOf(side);
        // A turn to the right takes the front (s) to the right (e), and that to the back (n).
        if (at >= 0) side = SIDES.charAt(Math.floorMod(at - p.turn(), 4));
        return new Face(f.box(), side, c, f.w(), f.h(), f.u(), f.v(), cellKey(p.x(), p.y(), p.z()), f.box().anims().stream().map(a -> {
            boolean turns = a.does() == ShipAnim.Does.SPIN || a.does() == ShipAnim.Does.SWING;
            // What turns goes the same way round on both sides of a ship: a vane swings with the ship, not with its mirror image.
            // Unless it is sided: a door hinged at its edge, or a flap that drops on one wing as it rises on the other.
            float[] w = a.sided() && p.flip() ? new float[]{-a.way()[0], -a.way()[1], -a.way()[2]} : a.way();
            // A turret turned a quarter faces a quarter round, so what looks after the pilot's eye first turns back to the ship's nose.
            float back = a.on() == ShipAnim.On.AIM && a.does() == ShipAnim.Does.SWING ? 90f * p.turn() : 0;
            return new Motion(a.does(), a.on(), a.from() - back, a.to() - back, spot(p, a.at()[0], a.at()[1], a.at()[2]), way(p, w, !turns), a.on() == ShipAnim.On.FIRE ? p.variant().filter(v -> v.gun() != null).map(v -> v.gun().tool()).orElse(null) : null, a.span(), a.ease());
        }).toList());
    }

    /** A way in a module's cell, as it lies on its ship. */
    private static float[] way(Placed p, float[] w, boolean flips) {
        float dx = p.flip() && flips ? -w[0] : w[0], dz = w[2];
        for (int i = 0; i < p.turn(); i++) {
            float was = dx;
            dx = dz;
            dz = -was;
        }
        return new float[]{dx, w[1], dz};
    }

    private static List<Face> moved(List<Face> faces, float[] by) {
        List<Face> out = new ArrayList<>(faces.size());
        for (Face f : faces) out.add(moved(f, by));
        return List.copyOf(out);
    }

    private static Face moved(Face f, float[] by) {
        return moved(f, by, true);
    }

    /** @param all with what it turns about and slides along, as when its whole module moves */
    private static Face moved(Face f, float[] by, boolean all) {
        if (by[0] == 0 && by[1] == 0 && by[2] == 0) return f;
        float[][] c = new float[4][];
        for (int k = 0; k < 4; k++) c[k] = new float[]{f.corners()[k][0] + by[0], f.corners()[k][1] + by[1], f.corners()[k][2] + by[2]};
        return new Face(f.box(), f.side(), c, f.w(), f.h(), f.u(), f.v(), f.cell(), all ? f.motions().stream().map(m -> m.moved(by)).toList() : f.motions(), f.open());
    }

    /**
     * Which tools show where: weapons on hardpoints and other tools on tool mounts first, then on whatever mount is left, and
     * the last two under the cockpit, whose belt slots they use. The Ward shield is a module already.
     */
    static Map<Placed, List<ShipPart>> mounted(ShipLayout l) {
        List<ShipPart> left = new ArrayList<>(l.belt());
        left.remove(ShipPart.WARD_SHIELD);
        Map<Placed, List<ShipPart>> out = new LinkedHashMap<>();
        // A weapon that is a module is where that module is.
        for (ShipPart t : List.copyOf(left)) for (Placed p : l.guns(t)) {
            out.put(p, List.of(t));
            left.remove(t);
        }
        List<Placed> guns = new ArrayList<>(l.of(ModuleKind.HARDPOINT).stream().filter(p -> !ShipMesh.turret(p) && !built(p)).toList()), mounts = new ArrayList<>(l.of(ModuleKind.TOOL_MOUNT));
        // The World breaker takes a hardpoint before any gun does: it fires from nothing else.
        if (!guns.isEmpty() && left.remove(ShipPart.WORLD_BREAKER)) out.put(guns.remove(0), List.of(ShipPart.WORLD_BREAKER));
        for (boolean weapon : new boolean[]{true, false}) {
            List<Placed> free = weapon ? guns : mounts;
            for (ShipPart t : List.copyOf(left)) if (BeltRules.tool(t).weapon() == weapon && !free.isEmpty() && left.remove(t)) out.put(free.remove(0), List.of(t));
        }
        guns.addAll(mounts);
        while (!left.isEmpty() && !guns.isEmpty()) out.put(guns.remove(0), List.of(left.remove(0)));
        if (!left.isEmpty()) l.of(ModuleKind.COCKPIT).stream().findFirst().ifPresent(c -> out.put(c, left.subList(0, Math.min(2, left.size()))));
        return out;
    }

    /** Whether a module is a weapon already, drawn as its file says: no belt tool's own picture goes on it. */
    private static boolean built(Placed p) {
        return p.variant().map(v -> v.gun() != null).orElse(false);
    }

    /** Whether a module is a turret: it fires by itself and carries no belt tool. */
    public static boolean turret(Placed p) {
        return p.variant().map(v -> v.gives().turret() > 0).orElse(false);
    }

    /** Whether a belt tool sits on a hardpoint. */
    public static boolean onHardpoint(ShipLayout l, ShipPart tool) {
        return mounted(l).entrySet().stream().anyMatch(e -> e.getValue().contains(tool) && e.getKey().variant().filter(v -> v.kind() == ModuleKind.HARDPOINT).isPresent());
    }

    /** Where a tool works from, in blocks of rig space: the front of its hardpoint, or under its mount. The first gun's, of a pair. */
    public static double[] muzzle(ShipLayout l, ShipPart tool) {
        return muzzles(l, tool).get(0);
    }

    /** Everywhere a tool works from: one place, or two for a pair of guns. */
    public static List<double[]> muzzles(ShipLayout l, ShipPart tool) {
        List<double[]> out = new ArrayList<>();
        float[] o = model(l).origin();
        for (Map.Entry<Placed, List<ShipPart>> e : mounted(l).entrySet()) {
            if (!e.getValue().contains(tool)) continue;
            boolean gun = e.getKey().variant().map(v -> v.kind() == ModuleKind.HARDPOINT).orElse(false);
            float[] s = in(e.getKey(), 8, gun ? 7 : 2, gun ? 15 : 8), by = rest(l, e.getKey());
            out.add(new double[]{(s[0] + by[0] + o[0]) / 16.0, (s[1] + by[1] + o[1]) / 16.0, (s[2] + by[2] + o[2]) / 16.0});
        }
        if (out.isEmpty()) out.add(new double[]{0, 0.6, 0});
        return out;
    }

    /** The middle of a module's cell on a ship (of the one its work is done in, {@link Placed#heart}), in blocks from its foot, whether the ship has the module or not. */
    public static double[] middle(ShipLayout l, Placed p) {
        float[] o = model(l).origin(), s = in(p.heart(), 8, 8, 8);
        return new double[]{(s[0] + o[0]) / 16.0, (s[1] + o[1]) / 16.0, (s[2] + o[2]) / 16.0};
    }

    /** The middle of a gun or a shield where it is drawn, against what it is fitted to ({@link #rest}). */
    public static double[] seated(ShipLayout l, Placed p) {
        double[] m = middle(l, p);
        float[] by = rest(l, p);
        return new double[]{m[0] + by[0] / 16.0, m[1] + by[1] / 16.0, m[2] + by[2] / 16.0};
    }

    /** Where a ship's docking collar opens, in blocks from its foot: the middle of that face, and then a point a cell farther out. Empty without one. */
    public static java.util.Optional<double[][]> collar(ShipLayout l) {
        return opening(l, ModuleKind.COLLAR);
    }

    /** The same of the first module of a kind that opens to one side. */
    public static java.util.Optional<double[][]> opening(ShipLayout l, ModuleKind kind) {
        return l.of(kind).stream().filter(p -> p.open().isPresent()).findFirst().map(p -> {
            var s = p.open().get();
            double[] in = middle(l, p), out = middle(l, p.to(p.x() + s.x, p.y() + s.y, p.z() + s.z, p.turn(), p.flip()));
            return new double[][]{{(in[0] + out[0]) / 2, (in[1] + out[1]) / 2, (in[2] + out[2]) / 2}, out};
        });
    }

    /** A tool's faces in its mount's cell: out of the front of a hardpoint, under a tool mount, or under a cockpit's side. */
    private static List<Face> onMount(ShipPart tool, Placed mount, int nth) {
        List<Face> own = partFaces(tool).stream().filter(f -> f.box().x0() + f.box().x1() >= 0).toList(); // one of a pair
        float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
        for (Face f : own) for (float[] c : f.corners()) for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], c[k]);
            hi[k] = Math.max(hi[k], c[k]);
        }
        ModuleKind kind = mount.variant().map(ModuleVariant::kind).orElse(ModuleKind.STRUCTURE);
        float k = ShipLayout.WIDE / 16f, up = ShipLayout.HIGH / 16f, mx = -(lo[0] + hi[0]) / 2, mz = -(lo[2] + hi[2]) / 2;
        return moved(own, switch (kind) {
            case HARDPOINT -> new float[]{mx + 8 * k, 7 * up - (lo[1] + hi[1]) / 2, 6 * k - lo[2]};
            case TOOL_MOUNT -> new float[]{mx + 8 * k, 9 * up - hi[1], mz + 8 * k};
            default -> new float[]{mx + (nth == 0 ? 3.5f : 12.5f) * k, 2 * up - hi[1], mz + 8 * k};
        });
    }

    /** Where people sit: the cockpit's seats, the pilot's in front, then the cabins' from the front of the ship back, and the engine station's last. */
    private static double[][] seats(ShipLayout l, float[] origin) {
        return seated(l, origin).stream().map(Seat::at).toArray(double[][]::new);
    }

    private record Seat(Placed room, double[] at) {}

    /** The module a seat is in, or empty on a ship with nowhere to sit. */
    public static Optional<Placed> room(ShipLayout l, int seat) {
        List<Seat> all = seated(l, model(l).origin());
        return seat < 0 || seat >= all.size() ? Optional.empty() : Optional.ofNullable(all.get(seat).room());
    }

    /** How high over the floor of their module everyone aboard has their eyes, whatever the size of the body, in blocks. */
    private static final double EYE_UP = 1.32;
    /** How far before the eyes the near edge of a dash is, in blocks. */
    private static final double DASH_AHEAD = 0.51;

    /** Whether whoever sits in a module has a dash before them: at the helm and at the engine station. */
    public static boolean dash(Placed p) {
        return p.variant().map(v -> v.kind() == ModuleKind.COCKPIT || v.kind() == ModuleKind.STATION).orElse(false);
    }

    /** The low corner of the cell a module's seats are in, in blocks of rig space. */
    public static double[] corner(ShipLayout l, Placed p) {
        float[] o = model(l).origin();
        Placed h = p.heart();
        return new double[]{h.x() * ShipLayout.ACROSS + o[0] / 16, h.y() * ShipLayout.UP + o[1] / 16, h.z() * ShipLayout.ACROSS + o[2] / 16};
    }

    /** How far along its cell the near edge of a dash is, in blocks: a little before the pilot's seat. */
    public static double dashAlong() {
        return ShipLayout.ACROSS * PILOT / 16 - 0.1 + DASH_AHEAD;
    }

    /**
     * Where the eyes of whoever is in a seat are, in blocks of rig space. Everyone in a cockpit looks out over the middle of its
     * dash, the crew a little to their own side of it: the gunner has to see what they shoot at.
     */
    public static double[] eye(ShipLayout l, int seat) {
        List<Seat> all = seated(l, model(l).origin());
        Seat s = all.get(Math.max(0, Math.min(seat, all.size() - 1)));
        double[] at = s.at();
        if (s.room() == null) return new double[]{at[0], at[1] + 0.7, at[2]};
        double[] c = corner(l, s.room());
        if (!dash(s.room())) return new double[]{at[0], c[1] + EYE_UP, at[2]};
        double middle = c[0] + ShipLayout.ACROSS / 2;
        return new double[]{middle + (at[0] - middle) * 0.4, c[1] + EYE_UP, c[2] + dashAlong() - DASH_AHEAD};
    }

    /**
     * Whether someone in one seat is in the way of someone who looks out from another: they share a module, where the view stands
     * at the glass, or the one sits further forward.
     */
    public static boolean inTheWay(ShipLayout l, int seat, int viewer) {
        List<Seat> all = seated(l, model(l).origin());
        Seat a = all.get(Math.max(0, Math.min(seat, all.size() - 1))), b = all.get(Math.max(0, Math.min(viewer, all.size() - 1)));
        return a.room() == b.room() || a.at()[2] > b.at()[2] + 0.1;
    }

    /** A ship's model with one module left out, for someone who sits in it. Everything else stands and looks as it did, and shows what the module hid. Not kept. */
    public static Model without(ShipLayout l, Placed out) {
        return without(l, List.of(out));
    }

    /** The modules that are one open room with this one: those of its kind that are joined to it, and itself. */
    public static List<Placed> oneRoom(ShipLayout l, Placed of) {
        List<Placed> out = new ArrayList<>(List.of(of));
        ModuleKind kind = of.variant().map(ModuleVariant::kind).orElse(null);
        for (int i = 0; i < out.size(); i++) for (ShipLayout.Touch t : l.touching(out.get(i))) {
            Placed q = t.other();
            if (!out.contains(q) && t.joined(out.get(i)) && q.variant().map(ModuleVariant::kind).orElse(null) == kind) out.add(q);
        }
        return out;
    }

    /** As above, without several. */
    public static Model without(ShipLayout l, List<Placed> out) {
        Model whole = model(l);
        List<Face> tools = new ArrayList<>();
        mounted(l).forEach((p, on) -> {
            for (int i = 0; i < on.size() && !built(p) && !out.contains(p); i++) for (Face f : onMount(on.get(i), p, i)) tools.add(fires(placed(f, p), on.get(i), p));
        });
        List<List<Face>> set = apart(moved(joined(l, ModuleSkin.current(), out), whole.origin()), moved(tools, whole.origin()));
        List<Face> faces = set.get(0);
        List<ShipRamp> ramps = l.vehicle() ? List.of() : ShipRamp.of(faces);
        return new Model(flat(faces, ramps), set.get(1), whole.frame(), whole.seats(), whole.origin(), whole.jets(), ramps);
    }

    /**
     * What someone inside sees of the ship round the windows of the rooms they are in: painted posts, a brow and a ledge
     * just outside the glass, and a nose ahead of the helm. The hull itself lies behind the walls. In pixels from the ship's
     * foot, as a model's faces are, so it is drawn with one. Never seen from outside.
     */
    public static List<Face> windows(ShipLayout l, List<Placed> room) {
        if (room.isEmpty()) return List.of();
        ModuleSkin skin = ModuleSkin.current();
        Rooms.Shell shell = Rooms.of(l);
        Land.Frame frame = Land.Frame.of(room.get(0), middle(l, room.get(0)));
        List<Face> out = new ArrayList<>();
        for (Placed of : room) for (ShipLayout.Cell p : of.cells()) for (Side s : new Side[]{Side.LEFT, Side.RIGHT, Side.FRONT, Side.BACK}) {
            // The wall on that side of the cell, a block thick, and how far along it the glass goes.
            int x = (p.x() - Rooms.CELL_X) * Rooms.ACROSS, y = p.y() * Rooms.UP, z = (p.z() - Rooms.CELL_Z) * Rooms.ACROSS;
            int wx = s.x > 0 ? x + Rooms.ACROSS : x, wz = s.z > 0 ? z + Rooms.ACROSS : z, first = 9, last = -1;
            for (int a = 1; a < Rooms.ACROSS; a++) if (shell.at(s.x != 0 ? wx : x + a, y + 1, s.x != 0 ? z + a : wz) == Rooms.Piece.WINDOW) {
                first = Math.min(first, a);
                last = Math.max(last, a);
            }
            if (last < 0) continue;
            double a0 = first, a1 = last + 1, top = Rooms.UP;
            boolean nose = last - first > 1;
            List<double[]> plates = new ArrayList<>(List.of(
                    new double[]{a0 - 0.5, a0 + POST, 0.4, top + 0.5, 0, 1}, new double[]{a1 - POST, a1 + 0.5, 0.4, top + 0.5, 0, 1},
                    new double[]{a0 - 0.5, a1 + 0.5, top - POST, top + 0.5, 0, 0.7}, new double[]{a0 - 0.5, a1 + 0.5, 0.4, 1 + POST, 0, 1}));
            List<double[]> stripes = new ArrayList<>(List.of(new double[]{a0 - 0.5, a1 + 0.5, 0.4, 1 + POST * 1.4, 1, 1.25}));
            if (nose) for (int i = 0; i < 4; i++) {
                double in = 0.35 * i, high = 1 + POST - 0.08 * i;
                plates.add(new double[]{a0 + in, a1 - in, 0.2, high, 1.2 + i, 2.2 + i});
                stripes.add(new double[]{(a0 + a1) / 2 - 0.3, (a0 + a1) / 2 + 0.3, 0.2, high + 0.06, 1.2 + i, 2.2 + i});
            }
            for (List<double[]> some : List.of(plates, stripes)) for (double[] b : some) {
                // From along, up and outward to where it is in the rooms, and from there to where that is on the hull.
                double o0 = (s.x + s.z > 0 ? 1 + b[4] : -b[5]), o1 = (s.x + s.z > 0 ? 1 + b[5] : -b[4]);
                double[] lo = s.x != 0 ? frame.at(wx + o0, y + b[2], z + b[0]) : frame.at(x + b[0], y + b[2], wz + o0);
                double[] hi = s.x != 0 ? frame.at(wx + o1, y + b[3], z + b[1]) : frame.at(x + b[1], y + b[3], wz + o1);
                out.addAll(neck(new Box((float) lo[0] * 16, (float) lo[1] * 16, (float) lo[2] * 16, (float) hi[0] * 16, (float) hi[1] * 16, (float) hi[2] * 16,
                        some == plates ? Mat.HULL : Mat.TRIM).of(ModuleSkin.metal(null)), skin.plate(some == stripes)));
            }
        }
        return List.copyOf(out);
    }

    /** How far the painted frame of a window stands into the view, in blocks of the room. */
    private static final double POST = 0.22;

    /** How far back in a cockpit's cell the pilot sits, in sixteenths from its back. */
    public static final float PILOT = 8;

    private static List<Seat> seated(ShipLayout l, float[] origin) {
        List<Placed> rooms = new ArrayList<>(l.modules().stream().filter(p -> p.variant().map(v -> v.gives().seats() > 0).orElse(false)).toList());
        rooms.sort(Comparator.comparing((Placed p) -> p.variant().orElseThrow().kind() == ModuleKind.STATION)
                .thenComparing(p -> p.variant().orElseThrow().kind() != ModuleKind.COCKPIT)
                .thenComparing(p -> -p.z()).thenComparing(Placed::y).thenComparing(Placed::x));
        List<Seat> out = new ArrayList<>();
        for (Placed p : rooms) {
            ModuleVariant v = p.variant().orElseThrow();
            int n = v.gives().seats(), first = v.kind() == ModuleKind.COCKPIT ? 1 : 0;
            for (int i = 0; i < n; i++) {
                // One in front in a cockpit; then side by side in pairs, the last of an odd number in the middle.
                int k = i - first, row = k < 0 ? 0 : k / 2;
                boolean alone = k < 0 || k % 2 == 0 && i == n - 1;
                // The pilot sits well back under the glass, not in the nose, so all of them is inside it.
                float[] s = in(p.heart(), alone ? 8 : k % 2 == 0 ? 4 : 12, 5, k < 0 ? PILOT : (first == 1 ? 2.5f : 8) - row * 6);
                out.add(new Seat(p, new double[]{(s[0] + origin[0]) / 16.0, (s[1] + origin[1]) / 16.0, (s[2] + origin[2]) / 16.0}));
            }
        }
        if (out.isEmpty()) out.add(new Seat(null, new double[]{0, 0.85, 0}));
        // Past the most a ship seats, the passengers' go and the station's stays.
        while (out.size() > dev.primordia.core.voyage.ship.ShipStats.MAX_SEATS) out.remove(out.size() - (l.of(ModuleKind.STATION).isEmpty() ? 1 : 2));
        return out;
    }

    // ---- faces and the texture layout ------------------------------------------------------------------------

    /**
     * Every face of every box, with its place on a texture. Faces are laid out in rows across {@link #ATLAS_W} texels, in
     * box order, so the painter and the renderer always agree. Faces a texel thin or less still get a texel.
     */
    public static List<Face> layout(List<Box> boxes) {
        List<Face> out = new ArrayList<>();
        int u = 0, v = 0, row = 0;
        for (Box b : boxes) {
            float x0 = b.x0(), y0 = b.y0(), z0 = b.z0(), x1 = b.x1(), y1 = b.y1(), z1 = b.z1();
            float W = x1 - x0, H = y1 - y0, L = z1 - z0;
            Object[][] sides = {
                    {'u', new float[][]{{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}}, W, L},
                    {'d', new float[][]{{x0, y0, z1}, {x1, y0, z1}, {x1, y0, z0}, {x0, y0, z0}}, W, L},
                    {'s', new float[][]{{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}}, W, H},
                    {'n', new float[][]{{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}}, W, H},
                    {'e', new float[][]{{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}}, L, H},
                    {'w', new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}}, L, H}};
            for (Object[] s : sides) {
                int w = Math.max(1, Math.round((Float) s[2])), hh = Math.max(1, Math.round((Float) s[3]));
                if (u + w > ATLAS_W) {
                    u = 0;
                    v += row;
                    row = 0;
                }
                out.add(new Face(b, (Character) s[0], (float[][]) s[1], w, hh, u, v));
                u += w;
                row = Math.max(row, hh);
            }
        }
        return out;
    }

    /** The height of a texture that holds these faces: a power of two. */
    public static int atlasHeight(List<Face> faces) {
        int bottom = 1;
        for (Face f : faces) bottom = Math.max(bottom, f.v() + f.h());
        return Integer.highestOneBit(Math.max(1, bottom - 1)) << 1;
    }

    // ---- parts ------------------------------------------------------------------------------------------------

    private static void raw(List<Box> out, float x0, float y0, float z0, float x1, float y1, float z1, Mat m) {
        out.add(new Box(x0, y0, z0, x1, y1, z1, m));
    }

    private static void rawPair(List<Box> out, float x0, float y0, float z0, float x1, float y1, float z1, Mat m) {
        raw(out, x0, y0, z0, x1, y1, z1, m);
        raw(out, -x1, y0, z0, -x0, y1, z1, m);
    }

    /**
     * A ship part's own boxes, drawn small on the belt, in the How-to and on the mount a tool sits on. A pair is one thing on
     * either side of the ship. The standard parts have no shape.
     */
    public static List<Box> partShape(ShipPart p) {
        List<Box> b = new ArrayList<>();
        switch (p) {
            case SPRINT_DRIVE -> {
                raw(b, -3, 6, -6, 3, 11, 0, Mat.ENGINE);
                raw(b, -2, 7, -7, 2, 10, -6, Mat.GLOW);
            }
            case FAR_DRIVE -> {
                raw(b, -4, 5, -5, 4, 12, 0, Mat.ENGINE);
                raw(b, -5, 7, -3, 5, 10, -1, Mat.TRIM);
                raw(b, -3, 6, -6, 3, 11, -5, Mat.GLOW);
            }
            case DEEP_DRIVE -> {
                raw(b, -5, 4, -8, 5, 13, 0, Mat.ENGINE);
                raw(b, -6, 6, -3, 6, 11, -1, Mat.TRIM);
                raw(b, -6, 6, -7, 6, 11, -5, Mat.TRIM);
                raw(b, -4, 5, -9, 4, 12, -8, Mat.GLOW);
                raw(b, -1, 13, -5, 1, 15, -3, Mat.CORE);
            }
            case RIFT_DRIVE, HEART_DRIVE -> {
                raw(b, -5, 4, -9, 5, 13, 0, Mat.ENGINE);
                for (int z = -8; z <= -2; z += 3) raw(b, -6, 5, z, 6, 12, z + 1, Mat.TRIM);
                raw(b, -4, 5, -10, 4, 12, -9, Mat.GLOW);
                raw(b, -1, 13, -7, 1, p == ShipPart.HEART_DRIVE ? 16 : 14, -2, Mat.CORE);
            }
            case LONG_TANK -> {
                rawPair(b, 2, 3, -6, 5, 6, 6, Mat.TRIM);
                rawPair(b, 2.5f, 3.5f, 6, 4.5f, 5.5f, 8, Mat.ENGINE);
            }
            case DEEP_HOLD -> {
                raw(b, -6, 0, -10, 6, 2, 2, Mat.HULL);
                raw(b, -6.05f, 0.5f, -9, 6.05f, 1.5f, 1, Mat.TRIM);
            }
            case CABIN -> rawPair(b, 0, 9, -5, 1.5f, 12, 7, Mat.GLASS);
            case PLATING -> {
                rawPair(b, 0, 4, -12, 1, 8, 9, Mat.ENGINE);
                rawPair(b, 1, 5, -10, 1.05f, 7, 7, Mat.TRIM);
            }
            case AFTERBURNER -> {
                rawPair(b, 1, 10, -16, 4, 13, -7, Mat.ENGINE);
                rawPair(b, 1.5f, 10.5f, -17, 3.5f, 12.5f, -16, Mat.GLOW);
            }
            case FUEL_SCOOP -> {
                raw(b, -3, 2, -10, 3, 5, -2, Mat.ENGINE);
                raw(b, -2, 2.5f, -2, 2, 4.5f, -1.5f, Mat.GLOW);
            }
            case CARGO_MAGNET -> {
                raw(b, -3, 0.5f, 2.5f, 3, 2, 6.5f, Mat.ENGINE);
                raw(b, -2, 0, 3.5f, 2, 0.5f, 5.5f, Mat.GLOW);
            }
            case FLOODLIGHT -> {
                raw(b, -1.5f, 0, -6, 1.5f, 2, -3, Mat.ENGINE);
                raw(b, -1, 0.5f, -3, 1, 1.5f, -2.5f, Mat.GLOW);
            }
            case PULSE_CANNON -> {
                rawPair(b, 0, 6, -2, 2, 8, 10, Mat.ENGINE);
                rawPair(b, 0.5f, 6.5f, 10, 1.5f, 7.5f, 11, Mat.GLOW);
                rawPair(b, 0, 5.5f, 2, 2.5f, 8.5f, 4, Mat.TRIM);
            }
            case WARD_SHIELD -> {
                raw(b, -0.5f, 0, -12, 0.5f, 4, -4, Mat.TRIM);
                raw(b, -1, 3, -10, 1, 4.5f, -6, Mat.GLOW);
            }
            case SURVEY_SCANNER -> {
                raw(b, -2.5f, 0.5f, -4, 2.5f, 1.5f, 1, Mat.ENGINE);
                raw(b, -1.5f, 0, -3, 1.5f, 0.5f, 0, Mat.GLASS);
            }
            case WORMHOLE_KEY -> {
                raw(b, -5, 4, -7, 5, 6, -4, Mat.TRIM);
                raw(b, -5, 11, -7, 5, 13, -4, Mat.TRIM);
                rawPair(b, 3, 6, -7, 5, 11, -4, Mat.TRIM);
                raw(b, -3, 6, -6, 3, 11, -5, Mat.CORE);
                raw(b, -3, 6, -4, 3, 11, 0, Mat.ENGINE);
            }
            case BEAM -> {
                raw(b, -1.5f, 5, -6, 1.5f, 8, 1, Mat.ENGINE);
                raw(b, -1, 5.5f, 1, 1, 7.5f, 3, Mat.CORE);
            }
            case SEEKER -> {
                rawPair(b, 1, 1, -7, 3, 3, 1, Mat.HULL);
                rawPair(b, 1.5f, 1.5f, 1, 2.5f, 2.5f, 2, Mat.CORE);
            }
            case GROUND_BOMB -> {
                raw(b, -2, 0, -9, 2, 2, -5, Mat.ENGINE);
                raw(b, -1, -0.5f, -8, 1, 0, -6, Mat.CORE);
            }
            case LIFT_BEAM -> {
                raw(b, -3, 0.5f, -1.5f, 3, 1.5f, 2, Mat.TRIM);
                raw(b, -2, 0, -1, 2, 0.5f, 1.5f, Mat.GLOW);
            }
            case CLOUD_SEEDER -> {
                raw(b, -2.5f, 1, -4, 2.5f, 3, 3, Mat.HULL);
                rawPair(b, 0.5f, 0, -3, 2, 1, -1.5f, Mat.GLASS);
                rawPair(b, 0.5f, 0, 0.5f, 2, 1, 2, Mat.GLASS);
            }
            case VAPORISER -> {
                raw(b, -2, 1, -3, 2, 3, 3, Mat.ENGINE);
                raw(b, -3, 0, -2, 3, 1, 2, Mat.TRIM);
                raw(b, -1.5f, -0.5f, -1.5f, 1.5f, 0, 1.5f, Mat.CORE);
            }
            case EMBER_STRIKE -> {
                raw(b, -1.5f, 0.5f, -5, 1.5f, 3, 2, Mat.ENGINE);
                raw(b, -2, 0, 2, 2, 3.5f, 4, Mat.TRIM);
                raw(b, -1, 1, 4, 1, 2.5f, 5, Mat.CORE);
            }
            case FROST_COMET -> {
                raw(b, -2, 2, -4, 2, 3, 4, Mat.TRIM);
                raw(b, -1.5f, -0.5f, -2, 1.5f, 2, 2, Mat.GLASS);
                raw(b, -1, 0, 2, 1, 1.5f, 3.5f, Mat.GLOW);
            }
            case RAIN_BRINGER -> {
                raw(b, -2.5f, 1.5f, -2.5f, 2.5f, 3.5f, 2.5f, Mat.GLASS);
                raw(b, -3, 1, -3, 3, 1.5f, 3, Mat.TRIM);
                rawPair(b, 0.75f, 0, -2, 1.75f, 1, -1, Mat.GLOW);
                rawPair(b, 0.75f, 0, 1, 1.75f, 1, 2, Mat.GLOW);
            }
            case DRY_WIND -> {
                raw(b, -2, 0.5f, -4, 2, 3.5f, 1, Mat.ENGINE);
                raw(b, -2.5f, 0, 1, 2.5f, 4, 3.5f, Mat.TRIM);
                raw(b, -1.5f, 1, 3.5f, 1.5f, 3, 4, Mat.CORE);
            }
            case KINDLING -> {
                raw(b, -2, 1.5f, -2, 2, 3, 2, Mat.TRIM);
                raw(b, -1.5f, 0, -1.5f, 1.5f, 1.5f, 1.5f, Mat.CORE);
                raw(b, -0.75f, -1, -0.75f, 0.75f, 0, 0.75f, Mat.GLOW);
            }
            case SHAPER -> {
                raw(b, -1.5f, 2, -2, 1.5f, 3.5f, 2, Mat.ENGINE);
                raw(b, -1, 0.5f, -1, 1, 2, 1, Mat.HULL);
                raw(b, -3.5f, -0.5f, -3, 3.5f, 0.5f, 3, Mat.TRIM);
            }
            case PARTICLE_BEAM -> {
                raw(b, -2, 4.5f, -8, 2, 8.5f, 0, Mat.HULL);
                raw(b, -1, 5.5f, 0, 1, 7.5f, 4, Mat.TRIM);
                raw(b, -0.5f, 6, 4, 0.5f, 7, 5, Mat.GLOW);
                rawPair(b, 2, 5.5f, -6, 3, 7.5f, -2, Mat.CORE);
            }
            case STATIC_LANCE -> {
                raw(b, -1, 1, -7, 1, 3, 1, Mat.TRIM);
                raw(b, -0.5f, 1.5f, 1, 0.5f, 2.5f, 3, Mat.GLOW);
                rawPair(b, 1, 1.5f, -6, 2, 2.5f, -4, Mat.CORE);
            }
            case SMALL_CHEER_RAY, CHEER_RAY, GRAND_CHEER_RAY -> { // a horn, wider the more it does
                float w = p == ShipPart.SMALL_CHEER_RAY ? 1.5f : p == ShipPart.CHEER_RAY ? 2.25f : 3;
                raw(b, -1, 1, -1, 1, 3, 3, Mat.HULL);
                raw(b, -w, 0.5f, -3, w, 3.5f, -1, Mat.TRIM);
                raw(b, -w + 0.5f, 1, -3.4f, w - 0.5f, 3, -3, Mat.GLOW);
            }
            case FIREWORKS -> {
                raw(b, -2.5f, 1, -2, 2.5f, 2, 2, Mat.HULL);
                rawPair(b, 0.25f, 2, -1.5f, 2, 4, 0, Mat.TRIM);
                rawPair(b, 0.25f, 2, 0.25f, 2, 4, 1.75f, Mat.TRIM);
            }
            case CROP_CIRCLER -> {
                raw(b, -0.75f, 1, -0.75f, 0.75f, 3, 0.75f, Mat.HULL);
                raw(b, -3, 0.5f, -3, 3, 1, 3, Mat.TRIM);
                raw(b, -1.5f, 0, -1.5f, 1.5f, 0.5f, 1.5f, Mat.GLOW);
            }
            case MIND_WIPE, WORLD_WIPE -> {
                float w = p == ShipPart.MIND_WIPE ? 1.5f : 2.5f;
                raw(b, -w, 1, -2, w, 3, 2, Mat.HULL);
                raw(b, -w + 0.5f, 0, -1.5f, w - 0.5f, 1, 1.5f, Mat.GLASS);
                raw(b, -0.5f, 3, -0.5f, 0.5f, 4, 0.5f, Mat.CORE);
            }
            case ENLARGER -> {
                raw(b, -1.5f, 1, -2, 1.5f, 3, 3, Mat.HULL);
                raw(b, -1, 1.25f, -4, 1, 2.75f, -2, Mat.GLASS);
                raw(b, -2, 1.5f, 0, 2, 2.5f, 1, Mat.GLOW);
            }
            case SPECIES_ENDER -> {
                raw(b, -2, 1, -2, 2, 3.5f, 3, Mat.ENGINE);
                raw(b, -0.75f, 1.5f, -5, 0.75f, 2.75f, -2, Mat.TRIM);
                raw(b, -0.5f, 1.75f, -5.4f, 0.5f, 2.5f, -5, Mat.CORE);
            }
            case WORLD_BREAKER -> {
                raw(b, -2, 0.5f, -1, 2, 3.5f, 4, Mat.HULL);
                raw(b, -1.5f, 1, -4, -0.75f, 3, -1, Mat.TRIM);
                raw(b, 0.75f, 1, -4, 1.5f, 3, -1, Mat.TRIM);
                raw(b, -0.6f, 1.4f, -5.5f, 0.6f, 2.6f, -1, Mat.CORE);
                raw(b, -2.4f, 1.5f, 0.5f, 2.4f, 2.5f, 1.5f, Mat.GLOW);
            }
            case SPECIES_SHAPER, SPECIES_MAKER -> {
                raw(b, -2, 0.5f, -2, 2, 1.5f, 2, Mat.HULL);
                raw(b, -1.5f, 1.5f, -1.5f, 1.5f, 4, 1.5f, Mat.GLASS);
                raw(b, -2, 4, -2, 2, 4.5f, 2, Mat.TRIM);
                if (p == ShipPart.SPECIES_MAKER) raw(b, -0.5f, 4.5f, -0.5f, 0.5f, 5.5f, 0.5f, Mat.CORE);
                else raw(b, -0.5f, 2, -3.5f, 0.5f, 3, -1.5f, Mat.GLOW);
            }
            case REPAIR_PACK -> {
                raw(b, -2, 0, -2.5f, 2, 3, 2.5f, Mat.HULL);
                raw(b, -2.2f, 1.2f, -0.5f, 2.2f, 1.9f, 0.5f, Mat.TRIM);
                raw(b, -0.5f, 3, -1.5f, 0.5f, 3.4f, 1.5f, Mat.TRIM);
                raw(b, -1.5f, 3, -0.5f, 1.5f, 3.4f, 0.5f, Mat.TRIM);
            }
            case RIVER_LINE -> {
                raw(b, -2, 1.5f, -4, 2, 3, 3, Mat.HULL);
                raw(b, -0.5f, -0.5f, -3.5f, 0.5f, 1.5f, 2.5f, Mat.TRIM);
                rawPair(b, 1, 0.5f, -3, 2, 1.5f, 2, Mat.GLASS);
            }
            case TINTER -> {
                raw(b, -1.5f, 1.5f, -2, 1.5f, 3.5f, 3, Mat.HULL);
                raw(b, -3, 0, -3, 3, 1.5f, -2, Mat.TRIM);
                rawPair(b, 1.5f, 1.5f, 0, 3, 3, 2, Mat.GLOW);
            }
            default -> { }
        }
        return b;
    }

    /** Every part's faces on the parts texture, laid out once in part order so the painter and the renderer agree. */
    private static final java.util.Map<ShipPart, List<Face>> PART_FACES = new java.util.EnumMap<>(ShipPart.class);
    private static final int PARTS_H;

    static {
        List<Box> all = new ArrayList<>();
        java.util.Map<ShipPart, int[]> span = new java.util.EnumMap<>(ShipPart.class);
        for (ShipPart p : ShipPart.values()) {
            List<Box> shape = partShape(p);
            span.put(p, new int[]{all.size() * 6, (all.size() + shape.size()) * 6});
            for (Box x : shape) all.add(x.scaled());
        }
        List<Face> faces = layout(all);
        PARTS_H = atlasHeight(faces);
        span.forEach((p, s) -> PART_FACES.put(p, List.copyOf(faces.subList(s[0], s[1]))));
    }

    /** How big a texture that faces lie on is, in texels. */
    public record Sheet(int w, int h) {}

    /** The parts texture's size. */
    public static Sheet partsSheet() {
        return new Sheet(ATLAS_W, partsHeight());
    }

    /** The parts texture's height; its width is {@link #ATLAS_W}. */
    public static int partsHeight() {
        return PARTS_H;
    }

    /** A part's faces where its shape was measured, for the painter. */
    public static List<Face> partFaces(ShipPart p) {
        return PART_FACES.get(p);
    }
}
