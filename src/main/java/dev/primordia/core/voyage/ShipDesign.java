package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A ship design: a name, a hull, and what sits in its drive, tank and bay slots and on its two tool mounts. Immutable.
 * Saved on the owner's {@link ShipRecord} and on the ship's body as one line ({@link #encode}); the same line is the
 * share code players paste to each other, as vehicle designs are.
 */
public record ShipDesign(String name, Hull hull, ShipPart drive, ShipPart tank, ShipPart bay, List<ShipPart> tools) {
    public static final int MAX_NAME = 24;
    public static final int MAX_CODE = 200;

    public ShipDesign {
        name = cleanName(name, hull);
        drive = drive == null ? ShipPart.STAR_DRIVE : drive;
        tank = tank == null ? ShipPart.TANK : tank;
        bay = bay == null ? ShipPart.HOLD : bay;
        tools = List.copyOf(tools);
    }

    /** The hull as the pad first makes it: the standard part in every slot and nothing on the mounts. */
    public static ShipDesign starter(Hull h) {
        return new ShipDesign(h.title, h, ShipPart.STAR_DRIVE, ShipPart.TANK, ShipPart.HOLD, List.of());
    }

    /** Every part fitted, slots first. */
    public List<ShipPart> parts() {
        List<ShipPart> out = new ArrayList<>(List.of(drive, tank, bay));
        out.addAll(tools);
        return out;
    }

    public boolean has(ShipPart p) {
        return parts().contains(p);
    }

    /** The tool on mount {@code i}, or null. */
    public ShipPart tool(int i) {
        return i < tools.size() ? tools.get(i) : null;
    }

    public ShipDesign withName(String n) { return new ShipDesign(n, hull, drive, tank, bay, tools); }

    /** A new hull keeps every part; a name still the old hull's becomes the new one's. */
    public ShipDesign withHull(Hull h) {
        return new ShipDesign(name.equals(hull.title) ? h.title : name, h, drive, tank, bay, tools);
    }

    /** This design with {@code p} in its own slot. Tools go on the first free mount. */
    public ShipDesign with(ShipPart p) {
        return switch (p.slot) {
            case DRIVE -> new ShipDesign(name, hull, p, tank, bay, tools);
            case TANK -> new ShipDesign(name, hull, drive, p, bay, tools);
            case BAY -> new ShipDesign(name, hull, drive, tank, p, tools);
            case TOOL -> withTool(tools.size(), p);
        };
    }

    /** This design with tool mount {@code i} holding {@code p} (null empties it). */
    public ShipDesign withTool(int i, ShipPart p) {
        List<ShipPart> next = new ArrayList<>(tools);
        if (i < next.size()) {
            if (p == null) next.remove(i);
            else next.set(i, p);
        } else if (p != null) next.add(p);
        return new ShipDesign(name, hull, drive, tank, bay, next);
    }

    /** One line: {@code s1|name|hull|drive|tank|bay|tool,tool}. */
    public String encode() {
        StringBuilder ts = new StringBuilder();
        for (ShipPart t : tools) ts.append(ts.isEmpty() ? "" : ",").append(t.id);
        return "s1|" + name + "|" + hull.id + "|" + drive.id + "|" + tank.id + "|" + bay.id + "|" + ts;
    }

    /** Reads a line from {@link #encode}. A part in the wrong slot, or an unknown one, is refused. */
    public static Optional<ShipDesign> decode(String s) {
        if (s == null) return Optional.empty();
        s = s.strip();
        if (s.length() > MAX_CODE) return Optional.empty();
        String[] f = s.split("\\|", -1);
        if (f.length != 7 || !f[0].equals("s1")) return Optional.empty();
        Optional<Hull> h = Hull.byId(f[2]);
        Optional<ShipPart> d = slot(f[3], ShipPart.Slot.DRIVE), t = slot(f[4], ShipPart.Slot.TANK), b = slot(f[5], ShipPart.Slot.BAY);
        if (h.isEmpty() || d.isEmpty() || t.isEmpty() || b.isEmpty()) return Optional.empty();
        List<ShipPart> tools = new ArrayList<>();
        if (!f[6].isEmpty()) for (String id : f[6].split(",", -1)) {
            Optional<ShipPart> tool = slot(id, ShipPart.Slot.TOOL);
            if (tool.isEmpty()) return Optional.empty();
            tools.add(tool.get());
        }
        if (tools.size() > ShipPart.TOOL_MOUNTS) return Optional.empty();
        return Optional.of(new ShipDesign(f[1], h.get(), d.get(), t.get(), b.get(), tools));
    }

    private static Optional<ShipPart> slot(String id, ShipPart.Slot s) {
        return ShipPart.byId(id).filter(p -> p.slot == s);
    }

    /** Printable, no separators, at most {@link #MAX_NAME} characters; blank becomes the hull's name. */
    public static String cleanName(String n, Hull h) {
        String fallback = h == null ? "Ship" : h.title;
        if (n == null) return fallback;
        StringBuilder b = new StringBuilder();
        for (char ch : n.toCharArray()) if (ch >= ' ' && ch != '|' && ch != 127 && ch != '§') b.append(ch);
        String t = b.toString().trim();
        if (t.length() > MAX_NAME) t = t.substring(0, MAX_NAME).trim();
        return t.isEmpty() ? fallback : t;
    }
}
