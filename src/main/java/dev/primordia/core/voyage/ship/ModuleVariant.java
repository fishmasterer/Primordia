package dev.primordia.core.voyage.ship;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipPart;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One module a ship can be built from, read from a data file. A variant that was a ship part before modules keeps that
 * part's id, so the game's other rules find it by the {@code ShipPart} they always asked for.
 *
 * @param shipClass the least class of ship that takes it; for a reactor, the class it makes its ship
 * @param power     what it wants when it runs at full
 * @param cost      items by id, carried to the pad
 * @param unlock    the find that makes it available, or "" for one every pad has; with several, all are needed: {@code corsair+rank9}
 * @param limit     the most of it a ship may have, 0 for any number
 * @param joins     the faces another module can snap onto
 * @param open      the face that must stay clear (an engine's back, a hardpoint's front, the way out of a bay door), or null
 * @param boxes     its look, in sixteenths of its own cell
 * @param maker     whose line it belongs to ({@link Makers}), or ""
 * @param base      the module it is that maker's version of, or ""
 * @param joints    how it looks beside other modules
 * @param room      for a cabin, the room it is ({@link RoomKind}), or null for a plain cabin
 * @param line      the line it is one mark of ({@link Lines}), or "" for a module on its own
 * @param skin      the metal it comes in when it isn't the plain one or its maker's, or null
 * @param size      how many cells it fills, its first cell at its left, bottom and back; its boxes go over all of them
 * @param gun       for a hardpoint that is a weapon of its own, which and how good, or null
 * @param inside   whose rooms it has inside, or null to be fitted out as the ship's cockpit is
 * @param fit     what stands in its rooms and where, or empty for what any module of its kind has
 */
public record ModuleVariant(ModuleKind kind, String name, String description, ShipClass shipClass, int mass, int power, Gives gives,
                            Map<String, Integer> cost, String unlock, int limit, Set<Side> joins, Side open, List<ShipMesh.Box> boxes, String maker, String base,
                            List<Joint> joints, RoomKind room, String line, Maker.Skin skin, Gun gun, Size size, Inside inside, List<Fit> fit) {
    public ModuleVariant {
        cost = Collections.unmodifiableMap(new LinkedHashMap<>(cost));
        joins = Collections.unmodifiableSet(EnumSet.copyOf(joins));
        boxes = List.copyOf(boxes);
        joints = List.copyOf(joints);
    }

    /**
     * How many cells a module fills: across, up and along, as its file has it.
     *
     * @param heart its {@code "heart"}, across, up and along: which cell its work is done in, or empty for the middle of its open side
     */
    public record Size(int wide, int high, int length, List<Integer> heart) {
        public static final Size ONE = new Size(1, 1, 1, List.of());
        /** The most cells a side. */
        public static final int MOST = 7;

        public int cells() {
            return wide * high * length;
        }
    }

    /**
     * The cell its work is done in, counted from its first: where the helm of a wide cockpit is, or the way out of a long bay
     * door. As its file says, or in the middle of the side that is open, or the first cell with none.
     */
    int[] heart() {
        if (!size.heart.isEmpty()) return size.heart.stream().mapToInt(Integer::intValue).toArray();
        if (open == null || size.cells() == 1) return new int[3];
        return new int[]{open.x > 0 ? size.wide - 1 : open.x < 0 ? 0 : (size.wide - 1) / 2, open.y > 0 ? size.high - 1 : 0,
                open.z > 0 ? size.length - 1 : open.z < 0 ? 0 : (size.length - 1) / 2};
    }

    /**
     * A weapon built into its hardpoint: it puts {@code tool} on the belt with these numbers in place of the tool's own, or
     * fires by itself where the module {@code gives} a turret.
     *
     * @param numbers energy and damage are each turret's own on a turret
     */
    public record Gun(ShipPart tool, BeltRules.Tool numbers) {}

    /** Whether it is a weapon the crew fires from the belt. */
    public boolean fired() {
        return gun != null && gives.turret() == 0;
    }

    /** The finds it takes to have it, none for one every pad has. */
    public List<String> needs() {
        return unlock.isEmpty() ? List.of() : List.of(unlock.split("\\+"));
    }

    /** The find of a module held back for now. Nobody is ever given it, so only ships that have the module already keep it. */
    public static final String WITHHELD = "withheld";

    /** Whether it is held back: no list shows it, and no pad builds it. */
    public boolean withheld() {
        return needs().contains(WITHHELD);
    }

    /** The first of {@link #needs} that isn't among these finds, or "" when it is open. */
    public String missing(Set<String> found) {
        return needs().stream().filter(n -> !found.contains(n)).findFirst().orElse("");
    }

    /**
     * A change to a module's look for what is beside it. Looks only: what it weighs, does and is hit by never changes, and a
     * module that nothing is joined to is drawn as its {@code boxes} alone.
     *
     * @param sides one of these sides, as the module's file has them, must have {@code with} there
     * @param with  {@code open} for an empty cell, {@code joined} for any module joined on, {@code room} for one with an inside, or
     *              the id of a {@link ModuleKind}
     * @param hide  the boxes left out, by their place in {@code boxes}
     * @param boxes the ones put on
     * @param unless with any module joined on one of these sides, it isn't so: a gun that stands on something doesn't also hang
     */
    public record Joint(Set<Side> sides, String with, Set<Integer> hide, List<ShipMesh.Box> boxes, Set<Side> unless) {
        public Joint {
            sides = Collections.unmodifiableSet(EnumSet.copyOf(sides));
            unless = Set.copyOf(unless);
            hide = Set.copyOf(hide);
            boxes = List.copyOf(boxes);
        }

        /** Whether it holds with {@code beside} joined on, or with null for an empty cell. */
        public boolean fits(ModuleKind beside) {
            return switch (with) {
                case "open" -> beside == null;
                case "joined" -> beside != null;
                case "room" -> beside != null && beside.room();
                default -> beside != null && beside.id().equals(with);
            };
        }
    }

    /**
     * What a module adds to its ship ({@link ShipStats#of} says how each is used).
     *
     * @param thrust speed pushed, before mass is taken off
     * @param turn   degrees a second on top of what mass allows
     * @param cargo  item slots
     * @param pens   slots only creatures use
     * @param energy whole units held
     * @param make   power made
     * @param ring   a drive's level
     * @param belt   tool belt slots
     * @param carry  mass this gear holds up
     * @param shield the share of a hit it takes off while up, in hundredths
     * @param turret how many turrets it is, which fire by themselves
     * @param mend   a reactor's: how fast knocked-out pips come back, in hundredths of the plain pace, or 0 for the plain one
     * @param throwing a drive's: the mass it carries its whole range, or 0 for {@link ShipStats#THROW}
     * @param spool  a drive's: how long it charges, in hundredths of the plain time, or 0 for the plain one
     * @param refill a shield's: how fast its pool refills, in hundredths of the plain pace, or 0 for the plain one
     * @param stations a cockpit's: how many of the crew can work a system, or 0 for no limit
     * @param found  how often Corsairs find the ship, in hundredths of the plain chance, or 0 for the plain one
     * @param em     how long a pip knocked out by an EM weapon stays out, in hundredths, or 0 for the plain time
     * @param lock   how long a missile takes to lock onto the ship, in hundredths, or 0 for the plain time
     * @param aim    how long the ship's own missiles take to lock on, in hundredths, or 0 for the plain time
     * @param fits   for a cockpit, how tall a body it holds, in tenths of a block, or 0 for what one of its size does ({@link CockpitFit})
     */
    public record Gives(int thrust, int turn, int seats, int cargo, int pens, int hull, int energy, int make, int ring, int belt,
                        int carry, int shield, int turret, int mend, int throwing, int spool, int refill, int stations, int found, int em, int lock, int aim, int fits) {
        public static final List<String> KEYS = List.of("thrust", "turn", "seats", "cargo", "pens", "hull", "energy", "make", "ring", "belt", "carry", "shield", "turret", "mend", "throw", "spool", "refill", "stations", "found", "em", "lock", "aim", "fits");

        /** The numbers in {@link #KEYS} order. */
        public int[] values() {
            return new int[]{thrust, turn, seats, cargo, pens, hull, energy, make, ring, belt, carry, shield, turret, mend, throwing, spool, refill, stations, found, em, lock, aim, fits};
        }
    }

    // ---- reading a file ---------------------------------------------------------------------------------------

    /** Reads a module file. Anything wrong throws {@link IllegalArgumentException} with what and where. */
    public static ModuleVariant read(JsonElement json) {
        try {
            JsonObject o = json.getAsJsonObject();
            ModuleKind kind = ModuleKind.byId(text(o, "kind", "")).orElseThrow(() -> bad("unknown kind \"" + text(o, "kind", "") + "\""));
            String cls = text(o, "class", "A");
            ShipClass shipClass = (cls.length() == 1 ? ShipClass.byLetter(cls.charAt(0)) : java.util.Optional.<ShipClass>empty())
                    .orElseThrow(() -> bad("class must be A, B or C"));
            int mass = number(o, "mass", -1);
            if (mass < 0) throw bad("needs a mass of 0 or more");
            JsonObject g = o.has("gives") ? o.getAsJsonObject("gives") : new JsonObject();
            for (String k : g.keySet()) if (!Gives.KEYS.contains(k)) throw bad("\"gives\" has no \"" + k + "\"");
            int[] n = Gives.KEYS.stream().mapToInt(k -> number(g, k, 0)).toArray();
            Map<String, Integer> cost = new LinkedHashMap<>();
            if (o.has("cost")) for (var e : o.getAsJsonObject("cost").entrySet()) {
                if (e.getValue().getAsInt() <= 0) throw bad("cost of " + e.getKey() + " must be over 0");
                cost.put(e.getKey(), e.getValue().getAsInt());
            }
            Set<Side> joins = EnumSet.noneOf(Side.class);
            for (JsonElement s : o.getAsJsonArray("join")) joins.add(side(s.getAsString()));
            if (joins.isEmpty()) throw bad("joins on no side");
            if (o.has("gives") && o.getAsJsonObject("gives").has("stations") && kind != ModuleKind.COCKPIT) throw bad("only a cockpit has \"stations\"");
            List<ShipMesh.Box> boxes = new ArrayList<>();
            for (JsonElement b : o.getAsJsonArray("boxes")) boxes.add(box(b.getAsJsonArray()));
            if (boxes.isEmpty()) throw bad("has no boxes");
            if (o.has("maker") != o.has("base")) throw bad("a maker's module needs both \"maker\" and \"base\"");
            RoomKind room = null;
            if (o.has("room")) {
                if (kind != ModuleKind.CABIN) throw bad("only a cabin can be a room");
                room = RoomKind.byId(text(o, "room", "")).orElseThrow(() -> bad("unknown room \"" + text(o, "room", "") + "\""));
                if (shipClass.compareTo(room.least) < 0) throw bad("a " + room.title + " goes in class " + room.least + " ships or bigger");
            }
            return new ModuleVariant(kind, text(o, "name", kind.title), text(o, "description", ""), shipClass, mass, number(o, "power", 0),
                    new Gives(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8], n[9], n[10], n[11], n[12], n[13], n[14], n[15], n[16], n[17], n[18], n[19], n[20], n[21], n[22]), cost, text(o, "unlock", ""),
                    number(o, "limit", 0), joins, o.has("open") ? side(o.get("open").getAsString()) : null, boxes,
                    text(o, "maker", ""), text(o, "base", ""), joints(o, boxes.size()), room,
                    text(o, "line", ""), o.has("skin") ? Maker.skin(o.getAsJsonObject("skin")) : null, gun(o, kind), size(o),
                    o.has("inside") ? Inside.byId(text(o, "inside", "")).orElseThrow(() -> bad("unknown inside \"" + text(o, "inside", "") + "\"")) : null, Fit.read(o, kind, size(o)));
        } catch (IllegalStateException | ClassCastException | NullPointerException | UnsupportedOperationException | IndexOutOfBoundsException e) {
            throw bad("a field is missing or of the wrong sort: " + e.getMessage());
        }
    }

    private static Size size(JsonObject o) {
        if (!o.has("size")) return Size.ONE;
        var a = o.getAsJsonArray("size");
        if (a.size() != 3) throw bad("size is cells across, up and along");
        for (JsonElement e : a) if (e.getAsInt() < 1 || e.getAsInt() > Size.MOST) throw bad("size must be 1 to " + Size.MOST + " cells a side");
        List<Integer> heart = new ArrayList<>();
        if (o.has("heart")) {
            for (JsonElement e : o.getAsJsonArray("heart")) heart.add(e.getAsInt());
            if (heart.size() != 3) throw bad("heart is a cell: across, up and along");
            for (int i = 0; i < 3; i++) if (heart.get(i) < 0 || heart.get(i) >= a.get(i).getAsInt()) throw bad("its heart must be one of its cells");
        }
        return new Size(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), List.copyOf(heart));
    }

    private static Gun gun(JsonObject o, ModuleKind kind) {
        if (!o.has("gun")) return null;
        if (kind != ModuleKind.HARDPOINT) throw bad("only a hardpoint can be a gun");
        JsonObject g = o.getAsJsonObject("gun");
        String id = text(g, "tool", "");
        ShipPart tool = ShipPart.byId(id).filter(t -> t.slot == ShipPart.Slot.BELT && t != ShipPart.GROUND_BOMB && BeltRules.tool(t).weapon()).orElseThrow(() -> bad("a gun can't be a \"" + id + "\""));
        BeltRules.Tool plain = BeltRules.tool(tool);
        int energy = number(g, "energy", plain.energy()), cooldown = number(g, "cooldown", plain.cooldown());
        double range = g.has("range") ? g.get("range").getAsDouble() : plain.range();
        float damage = g.has("damage") ? g.get("damage").getAsFloat() : plain.damage();
        if (energy < 1 || cooldown < Combat.HURT_TICKS || damage < 0 || range < 1 || range > Combat.FARTHEST) throw bad("a gun needs energy, a cooldown of " + Combat.HURT_TICKS + " or more, and a range up to " + (int) Combat.FARTHEST);
        return new Gun(tool, new BeltRules.Tool(true, plain.held(), energy, cooldown, range, damage));
    }

    private static List<Joint> joints(JsonObject o, int own) {
        List<Joint> out = new ArrayList<>();
        if (o.has("joints")) for (JsonElement e : o.getAsJsonArray("joints")) {
            JsonObject j = e.getAsJsonObject();
            Set<Side> sides = EnumSet.noneOf(Side.class);
            for (JsonElement s : j.getAsJsonArray("side")) sides.add(side(s.getAsString()));
            Set<Side> unless = EnumSet.noneOf(Side.class);
            if (j.has("unless")) for (JsonElement s : j.getAsJsonArray("unless")) unless.add(side(s.getAsString()));
            String with = text(j, "with", "joined");
            if (sides.isEmpty()) throw bad("a joint names no side");
            if (!Set.of("open", "joined", "room").contains(with) && ModuleKind.byId(with).isEmpty()) throw bad("a joint is with \"open\", \"joined\", \"room\" or a kind, not \"" + with + "\"");
            Set<Integer> hide = new java.util.HashSet<>();
            if (j.has("hide")) for (JsonElement h : j.getAsJsonArray("hide")) hide.add(h.getAsInt());
            if (hide.stream().anyMatch(h -> h < 0 || h >= own)) throw bad("a joint hides a box that isn't there");
            List<ShipMesh.Box> boxes = new ArrayList<>();
            if (j.has("boxes")) for (JsonElement b : j.getAsJsonArray("boxes")) boxes.add(box(b.getAsJsonArray()));
            out.add(new Joint(sides, with, hide, boxes, unless));
        }
        return out;
    }

    private static ShipMesh.Box box(JsonArray b) {
        float[] c = new float[6];
        for (int i = 0; i < 6; i++) c[i] = b.get(i).getAsFloat();
        if (c[0] >= c[3] || c[1] >= c[4] || c[2] >= c[5]) throw bad("a box is inside out");
        String m = b.get(6).getAsString(), how = "";
        List<ShipAnim.Anim> anims = new ArrayList<>();
        for (int i = 7; i < b.size(); i++) {
            if (b.get(i).isJsonObject()) anims.add(anim(b.get(i).getAsJsonObject(), c));
            else how = b.get(i).getAsString();
        }
        String fold = how;
        ShipMesh.Moves moves = java.util.Arrays.stream(ShipMesh.Moves.values()).filter(v -> fold.isEmpty() ? v == ShipMesh.Moves.STILL
                : v != ShipMesh.Moves.STILL && v.name().toLowerCase(Locale.ROOT).equals(fold)).findFirst().orElseThrow(() -> bad("a box moves as \"gear\", \"ramp\" or \"gun\", not \"" + fold + "\""));
        for (ShipMesh.Mat mat : ShipMesh.Mat.values())
            if (mat.name().toLowerCase(Locale.ROOT).equals(m)) return new ShipMesh.Box(c[0], c[1], c[2], c[3], c[4], c[5], mat, moves, List.copyOf(anims));
        throw bad("unknown material \"" + m + "\"");
    }

    /**
     * What a box does: {@code {"do": "swing", "on": "turn", "axis": "y", "at": [8, 8, 0], "to": 25}}, and if it waits for others,
     * {@code "span": [0.2, 0.8], "ease": true}. {@code "sided": true} turns it the other way on the other side of a ship.
     */
    private static ShipAnim.Anim anim(JsonObject o, float[] c) {
        ShipAnim.Does does = named(ShipAnim.Does.values(), text(o, "do", ""), "a box can't");
        ShipAnim.On on = named(ShipAnim.On.values(), text(o, "on", ""), "a box moves on no");
        String axis = text(o, "axis", "z");
        boolean back = axis.startsWith("-");
        int k = "xyz".indexOf(back ? axis.substring(1) : axis);
        if (k < 0 || axis.length() != (back ? 2 : 1)) throw bad("an axis is x, y or z, not \"" + axis + "\"");
        if (!o.has("to")) throw bad("what a box does needs a \"to\"");
        float[] at = {(c[0] + c[3]) / 2, (c[1] + c[4]) / 2, (c[2] + c[5]) / 2}, way = new float[3];
        way[k] = back ? -1 : 1;
        if (does == ShipAnim.Does.STRETCH) at[k] = back ? c[k + 3] : c[k];
        if (o.has("at")) for (int i = 0; i < 3; i++) at[i] = o.getAsJsonArray("at").get(i).getAsFloat();
        float[] span = ShipAnim.Anim.WHOLE;
        if (o.has("span")) {
            span = new float[]{o.getAsJsonArray("span").get(0).getAsFloat(), o.getAsJsonArray("span").get(1).getAsFloat()};
            if (span[0] >= span[1]) throw bad("a span runs from less to more");
        }
        return new ShipAnim.Anim(does, on, o.has("from") ? o.get("from").getAsFloat() : 0, o.get("to").getAsFloat(), at, way, span,
                o.has("ease") && o.get("ease").getAsBoolean(), o.has("sided") && o.get("sided").getAsBoolean());
    }

    private static <T extends Enum<T>> T named(T[] all, String name, String why) {
        return java.util.Arrays.stream(all).filter(v -> v.name().toLowerCase(Locale.ROOT).equals(name)).findFirst().orElseThrow(() -> bad(why + " \"" + name + "\""));
    }

    private static Side side(String id) {
        return Side.byId(id).orElseThrow(() -> bad("unknown side \"" + id + "\""));
    }

    private static String text(JsonObject o, String key, String or) {
        return o.has(key) ? o.get(key).getAsString() : or;
    }

    private static int number(JsonObject o, String key, int or) {
        return o.has(key) ? o.get(key).getAsInt() : or;
    }

    private static IllegalArgumentException bad(String why) {
        return new IllegalArgumentException(why);
    }
}
