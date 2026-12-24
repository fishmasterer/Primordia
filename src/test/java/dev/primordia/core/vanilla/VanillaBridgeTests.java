package dev.primordia.core.vanilla;

import dev.primordia.core.civ.war.GuardGear;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.companion.CreatureTactics;
import dev.primordia.core.companion.EarthThrow;
import dev.primordia.core.companion.FireRule;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.companion.Strain;

import java.util.List;

/** The pure rules of the vanilla bridges borrowed from other mods (docs/vanilla-bridges.md). */
public final class VanillaBridgeTests {
    private VanillaBridgeTests() {}

    private static int passed, failed;

    public static void main(String[] args) {
        wayLines();
        guardGear();
        earthThrow();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    private static void guardGear() {
        check(GuardGear.armour(2, 6) == 8, "iron helmet and chestplate count in full");
        check(GuardGear.armour(3, 8) == 8, "diamond counts no more than iron");
        check(GuardGear.armour(1, 3) == 4, "leather counts as it is");
        check(GuardGear.armourBonus(0, 8) == 8, "a soft body gets all of the armour");
        check(GuardGear.armourBonus(4, 8) == 6, "a hard body gets the bigger part in full and half the smaller");
        check(GuardGear.armourBonus(12, 8) == 4, "a body harder than the armour gets half of it");
        check(GuardGear.swordBonus(false) == 1 && GuardGear.swordBonus(true) == 2, "swords add 1, or 2 from iron up");
    }

    private static void earthThrow() {
        check(EarthThrow.live(java.util.Set.of(EarthThrow.ABILITY)), "claws alone throw earth");
        check(!EarthThrow.live(java.util.Set.of(EarthThrow.ABILITY, Abilities.SPIT_GLAND)), "a shooting part comes first");
        check(!EarthThrow.live(java.util.Set.of()), "no claws, no throw");
        check(ActiveAbility.SPIT.availableWith(java.util.Set.of(EarthThrow.ABILITY)), "the Spit key works for claws");
        check(ActiveAbility.SPIT.on(java.util.Set.of(EarthThrow.ABILITY)).displayName.equals("Earth throw"), "and is named for the throw");
        check(EarthThrow.RULE.shots() == 3 && EarthThrow.RULE.coolTicks() == 220 && EarthThrow.RULE.reach() == 14, "3 to overheat, 220 to cool, 14 blocks");
        check(EarthThrow.RULE.damage() < FireRule.of(Shot.ACID).damage() + 0.11, "no harder than an acid lob's hit");
        check(EarthThrow.canThrow(true, false, false) && !EarthThrow.canThrow(false, false, false)
                && !EarthThrow.canThrow(true, true, false) && !EarthThrow.canThrow(true, false, true), "solid ground only");
        var s = Strain.COLD;
        for (int i = 0; i < 3; i++) s = s.shot(EarthThrow.RULE, 0, 1);
        check(s.overheated(), "three throws overheat it");
        check(CreatureTactics.class != null && Shot.of(java.util.Set.of(EarthThrow.ABILITY)).isEmpty(), "creatures never see it as a shot");
    }

    private static void wayLines() {
        check(WayLines.point(0, -10).equals("N"), "north is -z");
        check(WayLines.point(10, 0).equals("E"), "east is +x");
        check(WayLines.point(10, 10).equals("SE"), "south-east");
        check(WayLines.point(-10, -10).equals("NW"), "north-west");
        var nest = new WayLines.Place("Nest", 120, 0, true);
        check(WayLines.line(nest, 0, 0).equals("Nest 120 E"), "a line reads name, distance, point: " + WayLines.line(nest, 0, 0));
        check(WayLines.line(nest, 118, 2).equals("Nest here"), "a place beside the sign is here");
        var longName = new WayLines.Place("Thundering Hooves", 0, -3000, false);
        String l = WayLines.line(longName, 0, 0);
        check(l.length() <= WayLines.WIDTH && l.endsWith(" 3000 N"), "a long name is cut to fit: " + l);
        var met = List.of(new WayLines.Place("Far", 900, 0, false), new WayLines.Place("Near", 50, 0, false),
                new WayLines.Place("Mid", 300, 0, false), new WayLines.Place("Edge", 1200, 0, false));
        var own = List.of(new WayLines.Place("Totem", 2000, 0, true), new WayLines.Place("Nest", 600, 0, true));
        var all = new java.util.ArrayList<WayLines.Place>(met);
        all.addAll(own);
        var picked = WayLines.pick(all, 0, 0);
        check(picked.size() == WayLines.LINES, "four lines at most");
        check(picked.get(0).name().equals("Nest") && picked.get(1).name().equals("Totem"), "your own places first, nearest first");
        check(picked.get(2).name().equals("Near") && picked.get(3).name().equals("Mid"), "then the nearest places met");
    }
}
