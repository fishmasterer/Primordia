package dev.primordia.core;

import dev.primordia.core.civ.BuildingLevels;
import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.CityDress;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownForms;
import dev.primordia.core.civ.rival.CityRuins;
import dev.primordia.core.work.Blueprint;

import java.util.List;

/**
 * Dumps cities and town buildings as blocks for the offline preview (tools/town-preview/render.py): a header
 * {@code # name}, then {@code x y z block} a line. A city is dumped whole, just wrecked and half rebuilt.
 */
public final class TownPreviewExport {
    public static void main(String[] a) {
        for (CityKit.Look look : List.of(CityKit.Look.MERCHANT, CityKit.Look.MARTIAL, CityKit.Look.DEVOUT)) {
            String palette = TownForms.palette(look, "oak");
            CitySize size = CitySize.TOWN;
            List<String> pieces = CityDress.whole(palette);
            CityBuilder.Plan whole = CityDress.plan(pieces, size, 5);
            List<Integer> all = CityRuins.buildings(pieces, size);
            String n = "city-" + look.name().toLowerCase();
            city(n + "-1-whole", whole);
            city(n + "-2-wrecked", CityRuins.ruined(whole, all, 5));
            city(n + "-3-rebuilding", CityRuins.ruined(whole, all.subList(all.size() / 2, all.size()), 5));
            for (int storeys : new int[]{2, 3})
                house("house-" + look.name().toLowerCase() + "-" + storeys, new TownForms.Form(TownBuilding.HOUSE, palette, false, 1, storeys).blueprint());
        }
        for (TownBuilding k : List.of(TownBuilding.MARKET, TownBuilding.TEMPLE, TownBuilding.WORKS, TownBuilding.PLAYHOUSE))
            house("ward-" + k.id, new TownForms.Form(k, "oak", true, 0, TownForms.STOREYS).blueprint());
        house("house-level-3", BuildingLevels.dress(new TownForms.Form(TownBuilding.HOUSE, "oak", false, 0, 2).blueprint(), 3));
    }

    private static void city(String name, CityBuilder.Plan p) {
        System.out.println("# " + name);
        for (int x = -p.half; x <= p.half; x++) for (int z = -p.half; z <= p.half; z++) for (int y = -2; y < 40; y++) put(x, y, z, p.get(x, y, z));
    }

    private static void house(String name, Blueprint bp) {
        System.out.println("# " + name);
        bp.cells().forEach(c -> put(c.x(), c.y(), c.z(), c.block()));
    }

    private static void put(int x, int y, int z, String block) {
        if (block != null && !Blueprint.blockId(block).equals(Blueprint.AIR)) System.out.println(x + " " + y + " " + z + " " + (block.contains(":") ? block : "minecraft:" + block));
    }
}
