package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A ship design from before modules, which old saves and share codes still hold; {@link dev.primordia.core.voyage.ship.ShipLayout#from}
 * turns one into modules, and the three starter ships are written as these. A name, a hull, what sits in its drive, tank and bay slots and on its two
 * mounts, and the tools on its belt in order. Immutable.
 */
public record ShipDesign(String name, Hull hull, ShipPart drive, ShipPart tank, ShipPart bay, List<ShipPart> tools,
                         List<ShipPart> belt, int hullPaint, int trimPaint) {
    /** A paint left alone: white plates, and trim in the owner's species colour. */
    public static final int STOCK = -1;

    public static final int MAX_NAME = 24;
    public static final int MAX_CODE = 320;

    public ShipDesign {
        name = cleanName(name, hull);
        drive = drive == null ? ShipPart.STAR_DRIVE : drive;
        tank = tank == null ? ShipPart.TANK : tank;
        bay = bay == null ? ShipPart.HOLD : bay;
        tools = List.copyOf(tools);
        belt = List.copyOf(belt);
        hullPaint = hullPaint < 0 ? STOCK : hullPaint & 0xFFFFFF;
        trimPaint = trimPaint < 0 ? STOCK : trimPaint & 0xFFFFFF;
    }

    public ShipDesign(String name, Hull hull, ShipPart drive, ShipPart tank, ShipPart bay, List<ShipPart> tools) {
        this(name, hull, drive, tank, bay, tools, List.of(), STOCK, STOCK);
    }

    /** This design with its plates and trim painted; {@link #STOCK} leaves one as it comes. */
    public ShipDesign withPaint(int hullRgb, int trimRgb) {
        return new ShipDesign(name, hull, drive, tank, bay, tools, belt, hullRgb, trimRgb);
    }

    public boolean painted() {
        return hullPaint != STOCK || trimPaint != STOCK;
    }

    /** The same ship with nothing painted: what its parts and cost are judged by. */
    public ShipDesign unpainted() {
        return withPaint(STOCK, STOCK);
    }

    /** The hull as the pad first makes it: the standard part in every slot and nothing on the mounts. */
    public static ShipDesign starter(Hull h) {
        return new ShipDesign(h.title, h, ShipPart.STAR_DRIVE, ShipPart.TANK, ShipPart.HOLD, List.of());
    }

    /** Every part fitted, slots first. */
    public List<ShipPart> parts() {
        List<ShipPart> out = new ArrayList<>(List.of(drive, tank, bay));
        out.addAll(tools);
        out.addAll(belt);
        return out;
    }

    public boolean has(ShipPart p) {
        return parts().contains(p);
    }

    /** The tool in belt slot {@code i}, or null. */
    public ShipPart onBelt(int i) {
        return i >= 0 && i < belt.size() ? belt.get(i) : null;
    }

    /** The fitting on mount {@code i}, or null. */
    public ShipPart tool(int i) {
        return i < tools.size() ? tools.get(i) : null;
    }

    public ShipDesign withName(String n) { return new ShipDesign(n, hull, drive, tank, bay, tools, belt, hullPaint, trimPaint); }

    /** A new hull keeps every part; a name still the old hull's becomes the new one's. */
    public ShipDesign withHull(Hull h) {
        return new ShipDesign(name.equals(hull.title) ? h.title : name, h, drive, tank, bay, tools, belt, hullPaint, trimPaint);
    }

    /** This design with {@code p} in its own slot. Fittings go on the first free mount, tools on the end of the belt. */
    public ShipDesign with(ShipPart p) {
        return switch (p.slot) {
            case DRIVE -> new ShipDesign(name, hull, p, tank, bay, tools, belt, hullPaint, trimPaint);
            case TANK -> new ShipDesign(name, hull, drive, p, bay, tools, belt, hullPaint, trimPaint);
            case BAY -> new ShipDesign(name, hull, drive, tank, p, tools, belt, hullPaint, trimPaint);
            case TOOL -> withTool(tools.size(), p);
            case BELT -> withBelt(belt.size(), p);
        };
    }

    /** This design with belt slot {@code i} holding {@code p} (null empties it, and the rest move up). */
    public ShipDesign withBelt(int i, ShipPart p) {
        List<ShipPart> next = new ArrayList<>(belt);
        if (i < next.size()) {
            if (p == null) next.remove(i);
            else next.set(i, p);
        } else if (p != null) next.add(p);
        return new ShipDesign(name, hull, drive, tank, bay, tools, next, hullPaint, trimPaint);
    }

    /** This design with tool mount {@code i} holding {@code p} (null empties it). */
    public ShipDesign withTool(int i, ShipPart p) {
        List<ShipPart> next = new ArrayList<>(tools);
        if (i < next.size()) {
            if (p == null) next.remove(i);
            else next.set(i, p);
        } else if (p != null) next.add(p);
        return new ShipDesign(name, hull, drive, tank, bay, next, belt, hullPaint, trimPaint);
    }

    /**
     * One line: {@code s1|name|hull|drive|tank|bay|fitting,fitting}, or {@code s2|...|hull paint,trim paint} when painted.
     * A ship with tools on its belt is {@code s3|...|fittings|belt|hull paint,trim paint}.
     */
    public String encode() {
        String line = name + "|" + hull.id + "|" + drive.id + "|" + tank.id + "|" + bay.id + "|" + ids(tools);
        String paint = hex(hullPaint) + "," + hex(trimPaint);
        if (!belt.isEmpty()) return "s3|" + line + "|" + ids(belt) + "|" + paint;
        return painted() ? "s2|" + line + "|" + paint : "s1|" + line;
    }

    private static String ids(List<ShipPart> parts) {
        return String.join(",", parts.stream().map(p -> p.id).toList());
    }

    /** Reads a line from {@link #encode}. A part in the wrong slot, or an unknown one, is refused. Tools that an older
     * line has on a mount (the Pulse cannon, Ward shield and Survey scanner) move to the belt. */
    public static Optional<ShipDesign> decode(String s) {
        if (s == null) return Optional.empty();
        s = s.strip();
        if (s.length() > MAX_CODE) return Optional.empty();
        String[] f = s.split("\\|", -1);
        boolean belted = f.length == 9 && f[0].equals("s3");
        boolean painted = belted || f.length == 8 && f[0].equals("s2");
        if (!painted && (f.length != 7 || !f[0].equals("s1"))) return Optional.empty();
        Optional<Hull> h = Hull.byId(f[2]);
        Optional<ShipPart> d = slot(f[3], ShipPart.Slot.DRIVE), t = slot(f[4], ShipPart.Slot.TANK), b = slot(f[5], ShipPart.Slot.BAY);
        if (h.isEmpty() || d.isEmpty() || t.isEmpty() || b.isEmpty()) return Optional.empty();
        List<ShipPart> tools = new ArrayList<>(), belt = new ArrayList<>();
        if (!f[6].isEmpty()) for (String id : f[6].split(",", -1)) {
            Optional<ShipPart> p = ShipPart.byId(id);
            if (p.isPresent() && p.get().slot == ShipPart.Slot.TOOL) tools.add(p.get());
            else if (!belted && p.isPresent() && p.get().slot == ShipPart.Slot.BELT) belt.add(p.get());
            else return Optional.empty();
        }
        if (tools.size() + (belted ? 0 : belt.size()) > ShipPart.TOOL_MOUNTS) return Optional.empty();
        if (belted && !f[7].isEmpty()) for (String id : f[7].split(",", -1)) {
            Optional<ShipPart> p = slot(id, ShipPart.Slot.BELT);
            if (p.isEmpty()) return Optional.empty();
            belt.add(p.get());
        }
        if (belt.size() > BeltRules.MAX_SLOTS) return Optional.empty();
        int hullPaint = STOCK, trimPaint = STOCK;
        if (painted) {
            String[] c = f[f.length - 1].split(",", -1);
            if (c.length != 2) return Optional.empty();
            Optional<Integer> hp = unhex(c[0]), tp = unhex(c[1]);
            if (hp.isEmpty() || tp.isEmpty()) return Optional.empty();
            hullPaint = hp.get();
            trimPaint = tp.get();
        }
        return Optional.of(new ShipDesign(f[1], h.get(), d.get(), t.get(), b.get(), tools, belt, hullPaint, trimPaint));
    }

    private static String hex(int paint) {
        return paint < 0 ? "-" : String.format(java.util.Locale.ROOT, "%06x", paint);
    }

    /** Reads a colour of six hex digits, or "-" for {@link #STOCK}. */
    public static Optional<Integer> unhex(String s) {
        if (s.equals("-")) return Optional.of(STOCK);
        if (s.length() != 6) return Optional.empty();
        try {
            return Optional.of(Integer.parseInt(s, 16));
        } catch (NumberFormatException bad) {
            return Optional.empty();
        }
    }

    /** What sits in a slot ({@code mount} picks the mount or belt slot), or null for an empty one. */
    public ShipPart in(ShipPart.Slot slot, int mount) {
        return switch (slot) {
            case DRIVE -> drive;
            case TANK -> tank;
            case BAY -> bay;
            case TOOL -> tool(mount);
            case BELT -> onBelt(mount);
        };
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
