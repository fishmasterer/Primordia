package dev.primordia.core.people;

import dev.primordia.core.people.Pillagers.Sees;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.MobParts;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.social.Reputation.Band;
import dev.primordia.core.wild.FoodChain;

/** Minecraft's pillagers as a people: who of them counts, where a body starts, what moves standing, and their captain's fight (docs/pillagers.md). */
public final class PillagersTests {
    private PillagersTests() {}

    private static int passed, failed;

    public static void main(String[] args) {
        people();
        starts();
        standing();
        villagersFriends();
        gifts();
        fight();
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

    private static void people() {
        check(Pillagers.PEOPLE.way() == WayOfLife.PACK && Pillagers.PEOPLE.way().contest == Contest.FIGHT, "a hunting pack, which respects a fight");
        check(Chain.prey(Pillagers.BODY, 1, Villagers.BODY) && !Chain.prey(Villagers.BODY, 3, Pillagers.BODY), "villagers are their prey, and never the other way");
        for (String id : new String[]{"pillager", "vindicator", "evoker", "illusioner", "ravager"}) check(Pillagers.isOne("minecraft:" + id, false), id + " is of theirs, in company or not");
        check(Pillagers.isOne("minecraft:witch", true) && !Pillagers.isOne("minecraft:witch", false), "a witch only in their company");
        for (String id : new String[]{"minecraft:vex", "minecraft:zombie", "minecraft:villager", "minecraft:wither", "other:pillager"}) check(!Pillagers.isOne(id, true), id + " is not");
        check("primordia:ravager_horns".equals(MobParts.allied(MobParts.PILLAGER)) && "primordia:arm_grasper".equals(MobParts.allied(MobParts.VILLAGER)), "each teaches a part of its own");
        check(MobParts.of("minecraft:ravager").contains("primordia:ravager_horns"), "and ravagers still do as well");
    }

    private static void starts() {
        for (Diet d : Diet.values()) for (double health = 8; health <= 60; health++) {
            Sees s = Pillagers.sees(d, health);
            check((s == Sees.PREY) == FoodChain.takesOn(24, 1, health), "the food chain's own answer for " + d + " of " + health);
            Band b = Pillagers.band(Pillagers.standing(s, 0), false);
            check(b == (s == Sees.PREY ? Band.HOSTILE : Band.WARY), "prey starts Hostile and the rest Wary, never better: " + d + " of " + health);
        }
        check(Pillagers.sees(Diet.CARNIVORE, 36) == Sees.PREY && Pillagers.sees(Diet.CARNIVORE, 36.1) == Sees.RIVAL, "a meat-eater of more than 36 health is a rival");
        check(Pillagers.sees(Diet.HERBIVORE, 50) == Sees.BIG && Pillagers.sees(Diet.OMNIVORE, 50) == Sees.BIG && Pillagers.sees(Diet.NONE, 50) == Sees.BIG, "anybody else is only big");
        check(FoodChain.takesOn(24, 2, 60), "two hunters would take on the biggest body there is, which is why they count for one");
    }

    private static void standing() {
        for (Sees s : Sees.values()) for (int earned = -60; earned <= 170; earned += 7) for (int by : new int[]{-30, -3, 3, 25}) {
            int before = Pillagers.standing(s, earned), after = Pillagers.standing(s, Pillagers.earn(s, earned, by));
            check(after == Reputation.clamp(before + by), s + " with " + earned + " moves by " + by);
        }
        check(Pillagers.standing(Sees.RIVAL, 25) > Pillagers.standing(Sees.PREY, 25), "what was earned stays when the body changes, and the body counts as well");
        check(Pillagers.KILL_CAPTAIN < Pillagers.KILL && Pillagers.KILL < Pillagers.HIT && Pillagers.HIT < 0, "a captain's death costs the most");
        check(Pillagers.band(Pillagers.standing(Sees.BIG, Pillagers.HIT), false) == Band.WARY && Pillagers.band(Pillagers.standing(Sees.BIG, 2 * Pillagers.HIT), false) == Band.HOSTILE, "a big body that hunts nobody is two fights from Hostile");
        check(Pillagers.band(Pillagers.standing(Sees.RIVAL, Pillagers.KILL_CAPTAIN), false) == Band.HOSTILE, "a captain's death makes them Hostile to a rival");
        check(Pillagers.faded(-30, 0) == -30 && Pillagers.faded(-30, 2) == -20 && Pillagers.faded(-30, 100) == 0 && Pillagers.faded(-30, -4) == -30, "bad standing mends by the day, to where the body starts");
        check(Pillagers.faded(40, 100) == 40, "and good standing is kept");
    }

    private static void villagersFriends() {
        for (int s = -100; s <= 100; s++) {
            Band own = Pillagers.band(s, false), capped = Pillagers.band(s, true);
            check(own == Reputation.band(s), "the mod's own bands at " + s);
            check(capped == (own == Band.HOSTILE ? Band.HOSTILE : Band.WARY), "a friend of villagers is Wary at best at " + s);
        }
    }

    private static void gifts() {
        check(Pillagers.takesGift(0) && Pillagers.takesGift(3) && !Pillagers.takesGift(4), "four a day");
        check(Pillagers.GIFT > 0 && Pillagers.GIFT * Pillagers.GIFTS_A_DAY < Pillagers.WIN, "and a day of them is worth less than a fight won");
    }

    private static void fight() {
        for (Band b : Band.values()) check(Pillagers.offers(b) == (b == Band.WARY || b == Band.NEUTRAL), "whom a captain fights: " + b);
        for (int s = -49; s < 30; s++) {
            Band was = Reputation.band(s), is = Reputation.band(s + Pillagers.won(s));
            check(is.ordinal() == was.ordinal() + 1, "one band up from " + s + ", not none and not two: " + is);
        }
        check(Pillagers.won(80) == 0, "there is nothing above Allied");
        check(Pillagers.lands(100, 24, 24) == 18 && Pillagers.lands(5, 24, 24) == 5 && Pillagers.lands(5, 8, 24) == 2 && Pillagers.lands(5, 3, 24) == 0, "no blow goes below a quarter");
        check(Pillagers.beaten(6, 24) && !Pillagers.beaten(6.1, 24) && Pillagers.beaten(10, 40), "a quarter is beaten");
        for (double max = 8; max <= 60; max++) check(!Pillagers.beaten(Pillagers.FIT * max, max), "who may begin hasn't lost yet");
    }
}
