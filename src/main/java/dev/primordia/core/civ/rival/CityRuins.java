package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CitySize;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * A city taken by force is wrecked, as in Spore: every house and ward falls, and only the Hall, the streets and the wall
 * are left. Its people then put up one building a day ({@link CityDress}'s pieces), in the look of whoever holds it. Until
 * they are done it pays less and houses fewer.
 */
public final class CityRuins {
    private CityRuins() {}

    /** The least a wrecked city pays, as a share of its usual day: its Hall still stands. Ours. */
    public static final double LEAST_PAY = 0.25;
    /** The highest a ruined wall stands, in blocks. */
    private static final int STUMP = 3;

    /** The pieces of a city that force can bring down: its built lots and wards, never the Hall, the streets or the wall. */
    public static List<Integer> buildings(List<String> pieces, CitySize size) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < CityDress.HALL; i++) if (CityDress.built(dev.primordia.core.civ.TownForms.look(pieces.get(i)), size, i)) out.add(i);
        return out;
    }

    /** The first {@code n} buildings still standing, from a start that differs by city. */
    public static List<Integer> fall(List<Integer> buildings, List<Integer> ruined, int n, int seed) {
        List<Integer> standing = new ArrayList<>(buildings);
        standing.removeAll(ruined);
        java.util.Collections.shuffle(standing, new java.util.Random(seed));
        return List.copyOf(standing.subList(0, Math.min(Math.max(0, n), standing.size())));
    }

    /** Ruins after more fall. */
    public static List<Integer> plus(List<Integer> ruined, List<Integer> more) {
        Set<Integer> all = new TreeSet<>(ruined);
        all.addAll(more);
        return List.copyOf(all);
    }

    /** What still lies in ruins after some days of rebuilding, in the order it is done. */
    public static List<Integer> after(List<Integer> ruined, long days) {
        return days <= 0 ? ruined : ruined.subList((int) Math.min(ruined.size(), days), ruined.size());
    }

    /** The share of a city's buildings that stand, 0 to 1. */
    public static double standing(int buildings, int ruined) {
        return buildings <= 0 ? 1 : Math.max(0, Math.min(1, 1 - ruined / (double) buildings));
    }

    /** What a city pays with that share of it standing. */
    public static double pay(double standing) {
        return Math.max(LEAST_PAY, Math.min(1, standing));
    }

    /** The plan with these pieces in ruins: their ground, and broken walls a few blocks high. */
    public static CityBuilder.Plan ruined(CityBuilder.Plan plan, List<Integer> ruins, int seed) {
        if (ruins.isEmpty()) return plan;
        Set<Integer> down = Set.copyOf(ruins);
        CityBuilder.Plan out = new CityBuilder.Plan(plan.half);
        plan.forEach((x, y, z, b) -> {
            if (y <= 0 || !down.contains(CityDress.pieceAt(x, z)) || stands(plan, x, y, z, seed)) out.set(x, y, z, b);
        });
        return out;
    }

    /** Whether a block is part of a broken wall: solid, low, and with solid wall under it all the way down. */
    private static boolean stands(CityBuilder.Plan plan, int x, int y, int z, int seed) {
        int h = seed * 31 + x * 73471 + z * 91283;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        if (y > Math.floorMod(h, STUMP + 1)) return false;
        for (int yy = 1; yy <= y; yy++) if (!wall(plan.get(x, yy, z))) return false;
        return true;
    }

    private static final List<String> WALLS = List.of("planks", "bricks", "stone", "log", "wood", "terracotta", "concrete", "deepslate", "andesite", "diorite", "granite", "tuff", "mud", "basalt", "sandstone");

    private static boolean wall(String block) {
        if (block == null) return false;
        int cut = block.indexOf('[');
        String id = cut < 0 ? block : block.substring(0, cut);
        for (String s : new String[]{"_slab", "_stairs", "_wall", "_button", "_pressure_plate", "lodestone", "grindstone", "glowstone", "redstone", "stonecutter"}) if (id.endsWith(s)) return false;
        for (String s : WALLS) if (id.endsWith(s)) return true;
        return false;
    }
}
