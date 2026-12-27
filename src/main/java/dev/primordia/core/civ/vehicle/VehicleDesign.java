package dev.primordia.core.civ.vehicle;

import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Side;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A vehicle design. One from the vehicle editor is its {@link Frame}: parts on a grid, which say all there is to know
 * about it. Its chassis, fitted parts and looks are then worked out from those, for the rules that ask in the old terms.
 * One from before the editor has no frame, and is a chassis with parts fitted to its mounts; it stays as it was built.
 * Immutable. Saved in a player's garage and on a town's shelf, on the Workshop while it builds and on the vehicle itself, as one line
 * ({@link #encode}); the same line is the share code players paste to each other.
 *
 * @param frame the parts it was built from, or null for a design from before the vehicle editor
 */
public record VehicleDesign(String name, VehiclePart chassis, List<Fitted> fitted, VehicleLooks looks, Frame frame) {
    public static final int MAX_NAME = 24;
    /** What a design from the vehicle editor starts with; its layout's own code follows. */
    private static final String FRAMED = "v3|";
    /** The longest code {@link #decode} reads, so a pasted wall of text is refused cheaply. */
    public static final int MAX_CODE = VehicleTuning.MOST_CODE + FRAMED.length();
    private static final int MAX_OLD_CODE = 400;

    /** The parts of a vehicle from the editor, and what they come to. */
    public record Frame(ShipLayout layout, FrameStats stats) {}

    /** A part on a mount. */
    public record Fitted(VehiclePart part, Mount mount) {}

    public VehicleDesign {
        name = cleanName(name);
        fitted = List.copyOf(fitted);
        looks = looks == null ? VehicleLooks.DEFAULT : looks;
    }

    /** A design from before the vehicle editor: a chassis and what is fitted to it. */
    public VehicleDesign(String name, VehiclePart chassis, List<Fitted> fitted, VehicleLooks looks) {
        this(name, chassis, fitted, looks, null);
    }

    /** A design from the vehicle editor. */
    public static VehicleDesign framed(ShipLayout l) {
        ShipLayout named = l.withName(cleanName(l.name()));
        FrameStats s = FrameStats.of(named);
        boolean sea = s.domain() == VehiclePart.Domain.SEA;
        VehiclePart chassis = sea ? s.heavy() ? VehiclePart.BARGE : VehiclePart.SKIFF : s.heavy() ? VehiclePart.WAGON : VehiclePart.CART;
        VehicleLooks looks = new VehicleLooks(named.hullPaint() >= 0 ? named.hullPaint() : VehicleLooks.DEFAULT.paint(),
                named.trimPaint() >= 0 ? named.trimPaint() : VehicleLooks.DEFAULT.accent(), false, List.of());
        return new VehicleDesign(named.name(), chassis, roles(named), looks, new Frame(named, s));
    }

    /**
     * The parts of the old rules that a layout's parts answer to. What there is one of on a vehicle however many pieces it is
     * made of (its wheels, legs and oars) counts once, and plates once for each side they shield.
     */
    private static List<Fitted> roles(ShipLayout l) {
        List<Fitted> out = new ArrayList<>();
        for (ShipLayout.Placed p : l.modules()) {
            VehiclePart is = VehicleParts.spec(p).flatMap(s -> VehiclePart.byId(s.is())).filter(x -> !x.chassis()).orElse(null);
            if (is == null) continue;
            if (is.plating()) {
                Mount m = p.open().map(way -> way.x != 0 ? Mount.SIDES : way == Side.FRONT ? Mount.FRONT : null).orElse(null);
                if (m != null && FrameStats.armour(l, m) < 1) once(out, new Fitted(is, m));
            } else {
                Fitted f = new Fitted(is, is.mounts().isEmpty() ? Mount.DECK : is.mounts().get(0));
                if (is == VehiclePart.CARGO_CRATE) out.add(f);
                else once(out, f);
            }
        }
        return out;
    }

    private static void once(List<Fitted> out, Fitted f) {
        if (!out.contains(f)) out.add(f);
    }

    /** This design as a layout for the vehicle editor: its own, or an old one made over into parts. */
    public ShipLayout layout() {
        return frame != null ? frame.layout() : LegacyVehicles.convert(this);
    }

    /** A design from bare parts, each on the first of its mounts with room (as {@link #withParts}). */
    public static VehicleDesign of(String name, VehiclePart chassis, List<VehiclePart> parts, VehicleLooks looks) {
        return new VehicleDesign(name, chassis, autoMount(chassis, parts), looks);
    }

    /** The starter design the Workshop shows first: a cart on wheels with a crate. */
    public static VehicleDesign starter(VehicleLooks looks) {
        return of("Cart", VehiclePart.CART, List.of(VehiclePart.WHEELS, VehiclePart.CARGO_CRATE), looks);
    }

    /** The parts, in fitted order. */
    public List<VehiclePart> parts() {
        List<VehiclePart> out = new ArrayList<>(fitted.size());
        for (Fitted f : fitted) out.add(f.part());
        return out;
    }

    /** The parts on one mount, in fitted order. */
    public List<VehiclePart> on(Mount m) {
        List<VehiclePart> out = new ArrayList<>();
        for (Fitted f : fitted) if (f.mount() == m) out.add(f.part());
        return out;
    }

    /** The mount a part sits on (its first copy), if fitted. */
    public Optional<Mount> mountOf(VehiclePart p) {
        for (Fitted f : fitted) if (f.part() == p) return Optional.of(f.mount());
        return Optional.empty();
    }

    public boolean has(VehiclePart p) {
        for (Fitted f : fitted) if (f.part() == p) return true;
        return false;
    }

    public boolean hasOn(VehiclePart p, Mount m) {
        for (Fitted f : fitted) if (f.part() == p && f.mount() == m) return true;
        return false;
    }

    public int count(VehiclePart p) {
        int n = 0;
        for (Fitted f : fitted) if (f.part() == p) n++;
        return n;
    }

    public VehicleDesign withName(String n) { return frame != null ? framed(frame.layout().withName(cleanName(n))) : new VehicleDesign(n, chassis, fitted, looks); }

    public VehicleDesign withLooks(VehicleLooks l) { return new VehicleDesign(name, chassis, fitted, l); }

    public VehicleDesign withFitted(List<Fitted> f) { return new VehicleDesign(name, chassis, f, looks); }

    /** Bare parts, each put on the first of its mounts with room left. */
    public VehicleDesign withParts(List<VehiclePart> p) { return new VehicleDesign(name, chassis, autoMount(chassis, p), looks); }

    /** This design with mount {@code m}'s place {@code index} holding {@code p} (null empties it). */
    public VehicleDesign withMount(Mount m, int index, VehiclePart p) {
        List<Fitted> next = new ArrayList<>();
        int seen = 0;
        boolean placed = false;
        for (Fitted f : fitted) {
            if (f.mount() == m && seen++ == index) {
                if (p != null) next.add(new Fitted(p, m));
                placed = true;
            } else next.add(f);
        }
        if (!placed && p != null) next.add(new Fitted(p, m));
        return withFitted(next);
    }

    static List<Fitted> autoMount(VehiclePart chassis, List<VehiclePart> parts) {
        List<Fitted> out = new ArrayList<>();
        for (VehiclePart p : parts) {
            Mount chosen = null;
            for (Mount m : p.mounts()) {
                long used = out.stream().filter(f -> f.mount() == m).count();
                if (used < m.room(chassis)) {
                    chosen = m;
                    break;
                }
            }
            if (chosen == null) chosen = p.mounts().isEmpty() ? Mount.DECK : p.mounts().get(0);
            out.add(new Fitted(p, chosen));
        }
        return out;
    }

    /**
     * A new chassis, keeping the parts that still fit (same domain, a mount with room, within the slots), in order.
     * Switching land to sea swaps the motion part for the other domain's first one.
     */
    public VehicleDesign withChassis(VehiclePart c) {
        if (!c.chassis()) throw new IllegalArgumentException(c + " is not a chassis");
        List<VehiclePart> kept = new ArrayList<>();
        for (VehiclePart p : parts()) if (p.domain.fits(c.domain) && kept.size() < VehicleRules.slots(c)) kept.add(p);
        boolean motion = kept.stream().anyMatch(p -> p.kind == VehiclePart.Kind.MOTION);
        if (!motion) {
            VehiclePart m = c.domain == VehiclePart.Domain.SEA ? VehiclePart.OARS : VehiclePart.WHEELS;
            if (kept.size() >= VehicleRules.slots(c)) kept.remove(kept.size() - 1);
            kept.add(0, m);
        }
        return new VehicleDesign(name, c, autoMount(c, kept), looks);
    }

    /** One line: {@code v3|} and the layout's code, or for an old design {@code v2|name|chassis|part@mount,...|paint|accent|crest|trim@anchor,...}. */
    public String encode() {
        if (frame != null) return FRAMED + frame.layout().encode();
        StringBuilder ps = new StringBuilder();
        for (Fitted f : fitted) ps.append(ps.isEmpty() ? "" : ",").append(f.part().id).append('@').append(f.mount().id);
        StringBuilder ts = new StringBuilder();
        for (VehicleLooks.Placed t : looks.trims()) ts.append(ts.isEmpty() ? "" : ",").append(t.trim().id).append('@').append(t.anchor().id);
        return "v2|" + name + "|" + chassis.id + "|" + ps + "|" + Integer.toHexString(looks.paint()) + "|"
                + Integer.toHexString(looks.accent()) + "|" + (looks.crest() ? 1 : 0) + "|" + ts;
    }

    /** Reads a line from {@link #encode}, whichever it is, or an older {@code v1} line (one trim, mounts chosen for it). */
    public static Optional<VehicleDesign> decode(String s) {
        if (s == null) return Optional.empty();
        s = s.strip();
        if (s.length() > MAX_CODE) return Optional.empty();
        if (s.startsWith(FRAMED)) return ShipLayout.decode(s.substring(FRAMED.length())).filter(ShipLayout::vehicle)
                .filter(l -> l.modules().size() <= VehicleTuning.MOST_PARTS).map(VehicleDesign::framed); // counted before its parts are added up, which a crafted code would make slow
        if (s.length() > MAX_OLD_CODE) return Optional.empty();
        String[] f = s.split("\\|", -1);
        if (f.length != 8 || !(f[0].equals("v1") || f[0].equals("v2"))) return Optional.empty();
        boolean v1 = f[0].equals("v1");
        try {
            Optional<VehiclePart> c = VehiclePart.byId(f[2]).filter(VehiclePart::chassis);
            if (c.isEmpty()) return Optional.empty();
            List<VehiclePart> bare = new ArrayList<>();
            List<Fitted> fitted = new ArrayList<>();
            if (!f[3].isEmpty()) for (String item : f[3].split(",")) {
                String[] pm = item.split("@", -1);
                if (pm.length != (v1 ? 1 : 2)) return Optional.empty();
                Optional<VehiclePart> p = VehiclePart.byId(pm[0]);
                if (p.isEmpty() || p.get().chassis()) return Optional.empty();
                if (v1) bare.add(p.get());
                else {
                    Optional<Mount> m = Mount.byId(pm[1]);
                    if (m.isEmpty()) return Optional.empty();
                    fitted.add(new Fitted(p.get(), m.get()));
                }
            }
            if (fitted.size() + bare.size() > 4) return Optional.empty(); // no chassis has more slots
            int paint = Integer.parseInt(f[4], 16), accent = Integer.parseInt(f[5], 16);
            boolean crest = f[6].equals("1");
            VehicleLooks looks;
            if (v1) looks = new VehicleLooks(paint, accent, crest, VehicleLooks.Trim.byId(f[7]));
            else {
                List<VehicleLooks.Placed> trims = new ArrayList<>();
                if (!f[7].isEmpty()) for (String item : f[7].split(",")) {
                    String[] ta = item.split("@", -1);
                    if (ta.length != 2) return Optional.empty();
                    Optional<VehicleLooks.Anchor> a = VehicleLooks.Anchor.byId(ta[1]);
                    if (a.isEmpty()) return Optional.empty();
                    trims.add(new VehicleLooks.Placed(VehicleLooks.Trim.byId(ta[0]), a.get()));
                }
                looks = new VehicleLooks(paint, accent, crest, trims);
            }
            return Optional.of(v1 ? of(f[1], c.get(), bare, looks) : new VehicleDesign(f[1], c.get(), fitted, looks));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Printable, no separators, at most {@link #MAX_NAME} characters; blank becomes "Vehicle". */
    public static String cleanName(String n) {
        if (n == null) return "Vehicle";
        StringBuilder b = new StringBuilder();
        for (char ch : n.toCharArray()) if (ch >= ' ' && ch != '|' && ch != 127 && ch != '§') b.append(ch);
        String t = b.toString().trim();
        if (t.length() > MAX_NAME) t = t.substring(0, MAX_NAME).trim();
        return t.isEmpty() ? "Vehicle" : t;
    }
}
