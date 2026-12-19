package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A vehicle design: a name, a chassis, the parts fitted to its mounts and its looks. Immutable. Saved in the team's
 * blueprint book, on the Workshop while it builds and on the vehicle itself, as one line ({@link #encode}); the same
 * line is the share code players paste to each other.
 */
public record VehicleDesign(String name, VehiclePart chassis, List<Fitted> fitted, VehicleLooks looks) {
    public static final int MAX_NAME = 24;
    /** The longest code {@link #decode} reads, so a pasted wall of text is refused cheaply. */
    public static final int MAX_CODE = 400;

    /** A part on a mount. */
    public record Fitted(VehiclePart part, Mount mount) {}

    public VehicleDesign {
        name = cleanName(name);
        fitted = List.copyOf(fitted);
        looks = looks == null ? VehicleLooks.DEFAULT : looks;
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

    public VehicleDesign withName(String n) { return new VehicleDesign(n, chassis, fitted, looks); }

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
        for (VehiclePart p : parts())
            if (p.domain.fits(c.domain) && kept.size() < VehicleRules.slots(c) && p.mounts().stream().anyMatch(m -> m.room(c) > 0)) kept.add(p);
        boolean motion = kept.stream().anyMatch(p -> p.kind == VehiclePart.Kind.MOTION);
        if (!motion && c.domain != VehiclePart.Domain.AIR) { // an airship's lift bag is part of its chassis
            VehiclePart m = c.domain == VehiclePart.Domain.SEA ? VehiclePart.OARS : VehiclePart.WHEELS;
            if (kept.size() >= VehicleRules.slots(c)) kept.remove(kept.size() - 1);
            kept.add(0, m);
        }
        return new VehicleDesign(name, c, autoMount(c, kept), looks);
    }

    /** One line: {@code v2|name|chassis|part@mount,...|paint|accent|crest|trim@anchor,...}. */
    public String encode() {
        StringBuilder ps = new StringBuilder();
        for (Fitted f : fitted) ps.append(ps.isEmpty() ? "" : ",").append(f.part().id).append('@').append(f.mount().id);
        StringBuilder ts = new StringBuilder();
        for (VehicleLooks.Placed t : looks.trims()) ts.append(ts.isEmpty() ? "" : ",").append(t.trim().id).append('@').append(t.anchor().id);
        return "v2|" + name + "|" + chassis.id + "|" + ps + "|" + Integer.toHexString(looks.paint()) + "|"
                + Integer.toHexString(looks.accent()) + "|" + (looks.crest() ? 1 : 0) + "|" + ts;
    }

    /** Reads a line from {@link #encode}, or an older {@code v1} line (one trim, mounts chosen for it). */
    public static Optional<VehicleDesign> decode(String s) {
        if (s == null) return Optional.empty();
        s = s.strip();
        if (s.length() > MAX_CODE) return Optional.empty();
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
