package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A vehicle design: a name, a chassis, the parts in its slots and its looks. Immutable. Saved in the team's
 * blueprint book, on the Workshop while it builds and on the vehicle itself, as one line ({@link #encode}).
 */
public record VehicleDesign(String name, VehiclePart chassis, List<VehiclePart> parts, VehicleLooks looks) {
    public static final int MAX_NAME = 24;

    public VehicleDesign {
        name = cleanName(name);
        parts = List.copyOf(parts);
        looks = looks == null ? VehicleLooks.DEFAULT : looks;
    }

    /** The starter design the Workshop shows first: a cart on wheels with a crate. */
    public static VehicleDesign starter(VehicleLooks looks) {
        return new VehicleDesign("Cart", VehiclePart.CART, List.of(VehiclePart.WHEELS, VehiclePart.CARGO_CRATE), looks);
    }

    public boolean has(VehiclePart p) {
        return parts.contains(p);
    }

    public int count(VehiclePart p) {
        int n = 0;
        for (VehiclePart q : parts) if (q == p) n++;
        return n;
    }

    public VehicleDesign withName(String n) { return new VehicleDesign(n, chassis, parts, looks); }

    public VehicleDesign withLooks(VehicleLooks l) { return new VehicleDesign(name, chassis, parts, l); }

    public VehicleDesign withParts(List<VehiclePart> p) { return new VehicleDesign(name, chassis, p, looks); }

    /**
     * A new chassis, keeping the parts that still fit (same domain, within the slots), in order. Switching land to
     * sea swaps the motion part for the other domain's first one.
     */
    public VehicleDesign withChassis(VehiclePart c) {
        if (!c.chassis()) throw new IllegalArgumentException(c + " is not a chassis");
        List<VehiclePart> kept = new ArrayList<>();
        for (VehiclePart p : parts) if (p.domain.fits(c.domain) && kept.size() < VehicleRules.slots(c)) kept.add(p);
        boolean motion = kept.stream().anyMatch(p -> p.kind == VehiclePart.Kind.MOTION);
        if (!motion) {
            VehiclePart m = c.domain == VehiclePart.Domain.SEA ? VehiclePart.OARS : VehiclePart.WHEELS;
            if (kept.size() >= VehicleRules.slots(c)) kept.remove(kept.size() - 1);
            kept.add(0, m);
        }
        return new VehicleDesign(name, c, kept, looks);
    }

    /** One line: {@code v1|name|chassis|part,part|paint|accent|crest|trim}. */
    public String encode() {
        StringBuilder ps = new StringBuilder();
        for (VehiclePart p : parts) ps.append(ps.isEmpty() ? "" : ",").append(p.id);
        return "v1|" + name + "|" + chassis.id + "|" + ps + "|" + Integer.toHexString(looks.paint()) + "|"
                + Integer.toHexString(looks.accent()) + "|" + (looks.crest() ? 1 : 0) + "|" + looks.trim().id;
    }

    public static Optional<VehicleDesign> decode(String s) {
        if (s == null) return Optional.empty();
        String[] f = s.split("\\|", -1);
        if (f.length != 8 || !f[0].equals("v1")) return Optional.empty();
        try {
            Optional<VehiclePart> c = VehiclePart.byId(f[2]).filter(VehiclePart::chassis);
            if (c.isEmpty()) return Optional.empty();
            List<VehiclePart> parts = new ArrayList<>();
            if (!f[3].isEmpty()) for (String id : f[3].split(",")) {
                Optional<VehiclePart> p = VehiclePart.byId(id);
                if (p.isEmpty() || p.get().chassis()) return Optional.empty();
                parts.add(p.get());
            }
            var looks = new VehicleLooks(Integer.parseInt(f[4], 16), Integer.parseInt(f[5], 16), f[6].equals("1"),
                    VehicleLooks.Trim.byId(f[7]));
            return Optional.of(new VehicleDesign(f[1], c.get(), parts, looks));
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
