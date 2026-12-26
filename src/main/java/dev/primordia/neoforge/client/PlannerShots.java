package dev.primordia.neoforge.client;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.neoforge.civ.Planner;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.List;
import java.util.UUID;

/** {@code -Pshots=planner}: the planner of a made-up town, at the smallest size a screen has to fit: from the title screen, so no world is needed. */
final class PlannerShots {
    private PlannerShots() {}

    /** A picture, how the screen is set for it, and where the pointer is on the frame. */
    private record Shot(String name, Runnable set, int px, int py) {}

    private static CompoundTag need(String key, int have, int need) {
        CompoundTag c = new CompoundTag();
        c.putString("Key", key);
        c.putInt("Have", have);
        c.putInt("Need", need);
        return c;
    }

    private static CompoundTag town(int rings) {
        ListTag stand = new ListTag();
        TownBuilding[] mix = {TownBuilding.HOUSE, TownBuilding.MARKET, TownBuilding.HOUSE, TownBuilding.PLAYHOUSE, TownBuilding.WORKS, TownBuilding.HOUSE, TownBuilding.GARDEN,
                TownBuilding.WORKSHOP, TownBuilding.HOUSE, TownBuilding.TEMPLE, TownBuilding.STATUE, TownBuilding.BARRACKS, TownBuilding.GRANARY, TownBuilding.WATCHTOWER, TownBuilding.FOUNTAIN};
        int i = 0, n = 0;
        for (CityPlan.Plot p : CityPlan.plots(rings)) {
            if (i++ % 3 == 1) continue;
            TownBuilding kind = mix[n++ % mix.length];
            CompoundTag c = Planner.building(new TownBuilding.Placed(kind, p, new UUID(1, n), true).atLevel(1 + n % 5 / 3), -1, false, n % 7 == 0 ? -1 : 0);
            c.putString("Raise", "30 materials, 8 Iron Ingots");
            c.putString("Gives", "half as much again");
            if (n % 2 == 0) c.putString("RaiseNo", "Your town reaches the iron age at level 4");
            c.putIntArray("Back", new int[]{20, 150});
            stand.add(c);
        }
        CompoundTag own = new CompoundTag();
        own.putString("Id", "");
        own.putString("Name", "Lookmere");
        own.putInt("Rings", rings);
        own.put("Buildings", stand);
        ListTag needs = new ListTag();
        needs.addAll(List.of(need("homes", 38, 44), need("jobs", 10, 9), need("fun", 2, 4), need("decorations", 9, 8), need("food", 3, 5), need("guards", 4, 4)));
        own.put("Needs", needs);
        ListTag draft = new ListTag();
        TownBuilding[] next = {TownBuilding.HOUSE, TownBuilding.HOUSE, TownBuilding.WORKS, TownBuilding.HOUSE, TownBuilding.GARDEN, TownBuilding.PLAYHOUSE, TownBuilding.MARKET, TownBuilding.HOUSE};
        i = n = 0;
        for (CityPlan.Plot p : CityPlan.plots(Math.min(rings + 1, CityPlan.MAX_RINGS))) if (p.ex() < rings && p.ez() < rings ? i++ % 3 == 1 && n < next.length : n < next.length && p.ex() == p.ez())
            draft.add(Planner.building(new TownBuilding.Placed(next[n++], p, new UUID(2, n), true), -1, false, 0));
        own.put("Draft", draft);
        ListTag wards = new ListTag();
        i = 0;
        for (CityPlan.Plot p : CityPlan.plots(rings)) if (dev.primordia.core.civ.WardPlan.key(p).filter(p::equals).isPresent() && i++ % 4 != 3) {
            CompoundTag c = new CompoundTag();
            c.putString("For", dev.primordia.core.civ.WardPlan.Purpose.values()[(i * 5 + i / 6) % 6].id);
            c.putBoolean("Fill", i % 3 != 0);
            c.putString("Q", p.quarter().name());
            c.putInt("X", p.ex());
            c.putInt("Z", p.ez());
            wards.add(c);
        }
        own.put("Wards", wards);
        own.putInt("Reserve", 100);
        own.putInt("Citizens", 40);
        own.putInt("Fund", 2000);
        ListTag places = new ListTag();
        places.add(own);
        CompoundTag held = own.copy();
        held.putString("Id", "held");
        held.putString("Name", "Saltmarch");
        places.add(held);
        CompoundTag out = new CompoundTag();
        out.putBoolean("May", true);
        out.putLong("Materials", 412);
        out.putLong("Money", 2350);
        out.putBoolean("Anthem", true);
        out.put("Places", places);
        return out;
    }

    private static List<Shot> shots() {
        return List.of(
                new Shot("planner-1-town", () -> open(4).show(0, null), 127, 77),
                new Shot("planner-2-house", () -> open(4).show(0, TownBuilding.HOUSE), 149, 77),
                new Shot("planner-3-market", () -> open(4).show(0, TownBuilding.MARKET), 66, 97),
                new Shot("planner-4-building", () -> open(4).showBuilding(TownBuilding.MARKET), 5, 5),
                new Shot("planner-5-list", () -> open(3).show(0, TownBuilding.WORKSHOP), 240, 100),
                new Shot("planner-7-draft", () -> open(4).showDraft(null), 5, 5),
                new Shot("planner-8-draft-next", () -> open(2).showDraft(TownBuilding.WORKS), 60, 40),
                new Shot("planner-9-wards", () -> open(4).showWards(null, new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, 0, 2)), 5, 5),
                new Shot("planner-9b-wards-paint", () -> open(4).showWards(dev.primordia.core.civ.WardPlan.Purpose.CRAFT, new CityPlan.Plot(CityPlan.Quarter.SOUTH_EAST, 0, 2)), 40, 170),
                new Shot("planner-6-village", () -> open(dev.primordia.core.civ.CitySize.VILLAGE.rings).show(0, TownBuilding.HOUSE), 5, 5));
    }

    private static PlannerScreen open(int rings) {
        PlannerScreen s = new PlannerScreen(town(Math.min(rings, CityPlan.MAX_RINGS)));
        Minecraft.getInstance().setScreen(s);
        return s;
    }

    /** Runs the scene; true once it is over. */
    static boolean run(Minecraft mc, int t) {
        if (t == 20) mc.getWindow().setWindowed(1280, 720);
        if (t == 30) { // once the window is that large, or the scale isn't taken
            mc.options.guiScale().set(3); // 427 by 240, the smallest a screen has to fit
            mc.resizeDisplay();
        }
        List<Shot> all = shots();
        int n = (t - 40) / 15;
        if (t < 40) return false;
        if (n >= all.size()) return true;
        Shot s = all.get(n);
        if ((t - 40) % 15 == 0) s.set().run();
        if ((t - 40) % 15 == 3 && mc.screen instanceof PlannerScreen p) p.pointer = new int[]{s.px(), s.py()};
        if ((t - 40) % 15 == 12) DevShots.shot(mc, s.name());
        return false;
    }
}
