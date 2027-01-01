package dev.primordia.core.civ.vehicle;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * What one part of the vehicle editor does: the {@code "vehicle"} object of its file. Its look, weight, cost and joins are
 * read as a ship module's are ({@code ModuleVariant}); {@link FrameStats} adds the parts of a vehicle up.
 *
 * @param group  the list it stands in, which is also what it is for
 * @param is     the part of the game's older rules it answers to ({@link VehiclePart#id}), or ""
 * @param kin    the sort it is one of, or "": a vehicle has at most the part's limit of all of a sort together
 * @param hull   hull it adds
 * @param seats  riders it seats
 * @param cargo  cargo it holds
 * @param deck   whether it is a floor to stand on
 * @param floats weight it keeps afloat
 * @param carry  weight it holds up on land
 * @param top    for what moves a vehicle, the most speed it gives, in blocks a second
 * @param rough  for wheels, the share of their speed they keep on rough ground
 * @param rail   whether it runs on rails, and only crawls anywhere else
 * @param bore   whether it digs a tunnel ahead of the vehicle
 * @param work   the work it does in the world, or null
 * @param comfort what it does for those aboard, or null
 * @param step   whether it steps up a block and goes the same on any ground
 * @param wing   weight it lifts as a wing
 * @param bag    weight it lifts as a gas bag, once a burner heats it
 * @param burner whether it heats gas bags
 * @param turn   degrees a second it adds in the air
 * @param pull   weight it pulls, on top of what the crew do
 * @param driven whether it needs an engine
 * @param row    whether rowing it takes a seat
 * @param sail   speed it adds on open sea
 * @param power  its share of the Power bar, in tenths
 * @param voice  loyalty a day it brings where the vehicle is parked, on top of a mast's
 * @param armour the hundredths of a hit it takes off on the side it faces, or 0
 * @param climb  how high a bank it gets a vehicle up, in blocks: 1 for anything that rolls, more for what is big or long
 * @param bed    whether cargo can stand on it
 * @param onBed  whether it has to stand on one
 * @param ways   how it may be turned
 * @param soft   whether it is left out of the vehicle's size in the world
 * @param on     the vehicles that take it
 */
public record VehiclePartSpec(Group group, String is, String kin, int hull, int seats, int cargo, boolean deck, int floats, int carry, int top, double rough,
                              boolean rail, boolean bore, Work work, Comfort comfort, boolean step, int wing, int bag, boolean burner, int turn, int pull, boolean driven, boolean row, int sail, int power,
                              int voice, int armour, int climb, boolean bed, boolean onBed, Ways ways, boolean soft, Set<VehiclePart.Domain> on) {
    private static final Set<String> KEYS = Set.of("group", "is", "kin", "hull", "seats", "cargo", "deck", "float", "carry", "top", "rough", "rail", "bore", "work", "comfort", "step", "wing", "bag", "burner",
            "turn", "pull", "driven", "row", "sail", "power", "voice", "armour", "climb", "bed", "on_bed", "ways", "soft", "on");

    /** The editor's lists of parts, in order. */
    public enum Group {
        BODY("Body"), SEATS("Seats"), WHEELS("Wheels and legs"), BOAT("Boat"), AIR("Air"), ENGINES("Engines"), FIGHT("Fight"), TRADE("Trade"), SWAY("Sway"),
        HARVEST("Harvest"), ARMOUR("Armour"), LIGHTS("Lights"), LOOKS("Looks");

        public final String title;

        Group(String title) {
            this.title = title;
        }

        /** Whether its parts are a job, of which an air vehicle carries one. */
        public boolean purpose() {
            return this == FIGHT || this == TRADE || this == SWAY || this == HARVEST;
        }
    }

    /** How a part may be turned. A part on the left side of a vehicle is flipped and not turned, so it is still the right way round. */
    public enum Ways {
        ANY, /** Forwards or backwards. */ ALONG, /** Forwards only. */ AHEAD;

        public boolean allows(int turn) {
            return this == ANY || (this == ALONG ? turn % 2 == 0 : turn == 0);
        }
    }

    /** Whether it is what moves a vehicle, or helps to. */
    public boolean moves() {
        return top > 0;
    }

    /** Whether it is a harness: whoever takes it walks ahead and pulls. */
    public boolean harness() {
        return seats > 0 && pull > 0;
    }

    /** Reads the object. Anything wrong throws {@link IllegalArgumentException} with what and where. */
    static VehiclePartSpec read(JsonObject o) {
        for (String k : o.keySet()) if (!KEYS.contains(k)) throw new IllegalArgumentException("\"vehicle\" has no \"" + k + "\"");
        Set<VehiclePart.Domain> on = EnumSet.noneOf(VehiclePart.Domain.class);
        if (o.has("on")) for (JsonElement e : o.getAsJsonArray("on")) on.add(named(VehiclePart.Domain.values(), e.getAsString(), "a vehicle"));
        on.remove(VehiclePart.Domain.ANY);
        if (on.isEmpty()) on = EnumSet.of(VehiclePart.Domain.LAND, VehiclePart.Domain.SEA, VehiclePart.Domain.AIR);
        for (String k : KEYS) if (o.has(k) && o.get(k).isJsonPrimitive() && o.getAsJsonPrimitive(k).isNumber() && o.get(k).getAsDouble() < 0) throw new IllegalArgumentException("\"" + k + "\" must be 0 or more");
        int armour = number(o, "armour");
        if (armour >= 100) throw new IllegalArgumentException("armour is hundredths of a hit, under 100");
        return new VehiclePartSpec(named(Group.values(), o.has("group") ? o.get("group").getAsString() : "", "a group"), o.has("is") ? o.get("is").getAsString() : "", o.has("kin") ? o.get("kin").getAsString() : "",
                number(o, "hull"), number(o, "seats"), number(o, "cargo"), flag(o, "deck"), number(o, "float"), number(o, "carry"), number(o, "top"),
                o.has("rough") ? o.get("rough").getAsDouble() : 1, flag(o, "rail"), flag(o, "bore"), o.has("work") ? named(Work.values(), o.get("work").getAsString(), "a work") : null,
                o.has("comfort") ? named(Comfort.values(), o.get("comfort").getAsString(), "a comfort") : null, flag(o, "step"), number(o, "wing"), number(o, "bag"), flag(o, "burner"), number(o, "turn"), number(o, "pull"),
                flag(o, "driven"), flag(o, "row"), number(o, "sail"), number(o, "power"), number(o, "voice"), armour, Math.max(1, number(o, "climb")), flag(o, "bed"), flag(o, "on_bed"),
                o.has("ways") ? named(Ways.values(), o.get("ways").getAsString(), "a way") : Ways.ANY, flag(o, "soft"), Set.copyOf(on));
    }

    private static int number(JsonObject o, String k) {
        return o.has(k) ? o.get(k).getAsInt() : 0;
    }

    private static boolean flag(JsonObject o, String k) {
        return o.has(k) && o.get(k).getAsBoolean();
    }

    private static <T extends Enum<T>> T named(T[] all, String id, String what) {
        for (T t : all) if (t.name().toLowerCase(Locale.ROOT).equals(id)) return t;
        throw new IllegalArgumentException("\"" + id + "\" is not " + what);
    }
}
