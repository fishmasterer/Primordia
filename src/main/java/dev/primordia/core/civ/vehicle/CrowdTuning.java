package dev.primordia.core.civ.vehicle;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.RivalTrait;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * How a city's Mood takes preachers: the {@code crowd} of the {@code bars} section of {@code data/primordia/civ_tuning.json}. Spore ties
 * its crowds to a city's happiness too, but nobody knows by how much, so every number is ours.
 *
 * @param wins    how many times as many are won over, by the lit pips of its Mood ({@link TownMood#lit}) from 0 up
 * @param hostile the share of the listeners who turn on the preachers, by the same
 * @param damage  the part of its hull each vehicle loses in a minute, times that share. The balance has 48 of a hull of 250: a part of it, so that a
 *                small cart isn't lost to its first crowd
 * @param most    how many of a town's vehicles count at one city
 * @param ways    what a city's trait adds to its Mood, in points of 100. Its line on the city's sheet shows it
 */
public record CrowdTuning(List<Double> wins, List<Double> hostile, double damage, int most, Map<RivalTrait, Integer> ways) {
    public static final CrowdTuning USUAL = new CrowdTuning(List.of(2.0, 1.6, 1.25, 1.0, 0.5, 0.2), List.of(0.0, 0.0, 0.05, 0.15, 0.4, 0.7), 0.2, 4,
            Map.of(RivalTrait.MARTIAL, -15, RivalTrait.DEVOUT, 40, RivalTrait.MERCHANT, 20, RivalTrait.BUILDER, 20, RivalTrait.HERMIT, 20));

    public CrowdTuning {
        wins = List.copyOf(wins);
        hostile = List.copyOf(hostile);
        ways = Map.copyOf(ways);
        if (wins.size() != TownMood.PIPS + 1 || hostile.size() != TownMood.PIPS + 1) throw new IllegalArgumentException("one number for each pip of Mood, and one for none");
        for (double w : wins) if (!(w >= 0)) throw new IllegalArgumentException("nobody is won below 0");
        for (double h : hostile) if (!(h >= 0) || h > 1) throw new IllegalArgumentException("a share is from 0 to 1");
        if (!(damage >= 0) || most < 1) throw new IllegalArgumentException("damage is no less than 0 and at least one vehicle counts");
    }

    /** Reads it from a file, what it leaves out from {@code u}. */
    public static CrowdTuning read(JsonObject o, CrowdTuning u) {
        Map<RivalTrait, Integer> ways = new java.util.EnumMap<>(RivalTrait.class);
        ways.putAll(u.ways);
        if (o.has("ways")) for (RivalTrait t : RivalTrait.values()) {
            String key = t.name().toLowerCase(java.util.Locale.ROOT);
            if (o.getAsJsonObject("ways").has(key)) ways.put(t, o.getAsJsonObject("ways").get(key).getAsInt());
        }
        return new CrowdTuning(list(o, "wins", u.wins), list(o, "hostile", u.hostile), o.has("damage") ? o.get("damage").getAsDouble() : u.damage,
                o.has("vehicles_most") ? o.get("vehicles_most").getAsInt() : u.most, ways);
    }

    private static List<Double> list(JsonObject o, String key, List<Double> usual) {
        if (!o.has(key)) return usual;
        List<Double> out = new ArrayList<>();
        JsonArray a = o.getAsJsonArray(key);
        for (int i = 0; i < a.size(); i++) out.add(a.get(i).getAsDouble());
        return out;
    }
}
