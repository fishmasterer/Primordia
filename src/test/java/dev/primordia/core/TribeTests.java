package dev.primordia.core;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals.Style;
import dev.primordia.core.tribe.BodyMorph;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.core.tribe.ChiefPower;
import dev.primordia.core.tribe.Founding;
import dev.primordia.core.tribe.Founding.Refusal;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.core.tribe.JobPile;
import dev.primordia.core.tribe.TrainingRefund;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.KinBlows;
import dev.primordia.core.tribe.TribeRules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Dependency-free checks for the Tribe stage rules (core.tribe). Run with {@code ./gradlew tribeTests}. */
public final class TribeTests {
    private static int passed, failed;
    private static final String DIM = "minecraft:overworld";

    public static void main(String[] args) {
        kinDress();
        givenNames();
        kinTalent();
        populationAndFood();
        playerTribeRivalry();
        claimSize();
        founding();
        freeKinThenPaid();
        upkeepAndHunger();
        chiefCopy();
        cardsAndFoodValue();
        foundingSteps();
        chiefPowers();
        apexMoves();
        combat();
        jobBodies();
        party();
        nights();
        ritual();
        tools();
        campTools();
        tribeExtras();
        campShots();
        swapShots();
        System.out.println("Tribe tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    /** The Tribe extras: pinned fishing spots, the Smoke Rack, named weapons and Auto's fishers. */
    static void tribeExtras() {
        var g = dev.primordia.core.tribe.TribeGear.NONE;
        var a = new dev.primordia.core.tribe.TribeGear.Spot(DIM, 1, 60, 1);
        var b = new dev.primordia.core.tribe.TribeGear.Spot(DIM, 20, 60, 1);
        var c = new dev.primordia.core.tribe.TribeGear.Spot(DIM, 40, 60, 1);
        var d = new dev.primordia.core.tribe.TribeGear.Spot(DIM, 60, 60, 1);
        var three = g.togglePin(a).togglePin(b).togglePin(c);
        check("extras: the chief pins up to three spots", three.pins().size() == dev.primordia.core.tribe.FishingRules.PINS
                && three.togglePin(d) == three);
        check("extras: pinning the same pond again (from another bank) unpins it",
                three.togglePin(new dev.primordia.core.tribe.TribeGear.Spot(DIM, 6, 60, 7)).pins().equals(java.util.List.of(b, c)));
        check("extras: a pond in another world is another spot",
                !dev.primordia.core.tribe.FishingRules.sameSpot(a, new dev.primordia.core.tribe.TribeGear.Spot("minecraft:the_nether", 1, 60, 1)));

        var sm = dev.primordia.core.tribe.SmokeRules.smoke(50, 25);
        check("extras: the rack keeps what a full store turns away, up to its cap", sm.stock() == dev.primordia.core.tribe.SmokeRules.CAP && sm.lost() == 15);
        check("extras: smoking nothing keeps nothing", dev.primordia.core.tribe.SmokeRules.smoke(10, 0).stock() == 10);
        var cov = dev.primordia.core.tribe.SmokeRules.cover(10, 30, 40);
        check("extras: a short meal is topped up, each smoked point going twice as far", cov.eaten() == 10 && cov.meal() == 20);
        check("extras: an odd shortfall rounds up", dev.primordia.core.tribe.SmokeRules.cover(0, 5, 40).eaten() == 3);
        check("extras: a full meal leaves the rack alone", dev.primordia.core.tribe.SmokeRules.cover(30, 30, 40).eaten() == 0);
        check("extras: an empty rack gives nothing", dev.primordia.core.tribe.SmokeRules.cover(0, 30, 0).meal() == 0);
        check("extras: a small rack gives what it has", dev.primordia.core.tribe.SmokeRules.cover(0, 30, 4).meal() == 8);
        check("extras: the gear never holds more than the cap", g.withSmoked(500).smoked() == dev.primordia.core.tribe.SmokeRules.CAP && g.withSmoked(-3).smoked() == 0);
        check("extras: the Smoke Rack is a small hut with one look", dev.primordia.core.tribe.HutKind.SMOKE_RACK.small()
                && dev.primordia.core.tribe.HutKind.SMOKE_RACK.styles().size() == 1 && !dev.primordia.core.tribe.HutKind.SMOKE_RACK.rack()
                && dev.primordia.core.tribe.HutKind.SMOKE_RACK.instrument().isEmpty());

        java.util.UUID hunter = new java.util.UUID(7, 9);
        var h = g;
        for (int i = 0; i < dev.primordia.core.tribe.NamedWeapons.HUNTS - 1; i++) h = h.hunted(hunter);
        check("extras: nine hunts, no name yet", !dev.primordia.core.tribe.NamedWeapons.named(h.huntsOf(hunter)));
        h = h.hunted(hunter);
        check("extras: the tenth names the weapon", dev.primordia.core.tribe.NamedWeapons.named(h.huntsOf(hunter)));
        check("extras: a weapon's name never changes", dev.primordia.core.tribe.NamedWeapons.name(hunter).equals(dev.primordia.core.tribe.NamedWeapons.name(new java.util.UUID(7, 9)))
                && !dev.primordia.core.tribe.NamedWeapons.name(hunter).isBlank());
        java.util.Set<String> names = new java.util.HashSet<>();
        for (int i = 0; i < 50; i++) names.add(dev.primordia.core.tribe.NamedWeapons.name(java.util.UUID.randomUUID()));
        check("extras: weapons get many different names", names.size() > 20);
        check("extras: a hunter who left is forgotten", h.keepHunts(java.util.Set.of()).hunts().isEmpty() && h.keepHunts(java.util.Set.of(hunter)) == h);

        check("extras: no water, no fisher", dev.primordia.core.tribe.FishingRules.autoFishers(6, 10, 0) == 0);
        check("extras: a fisher a spot, one per five members", dev.primordia.core.tribe.FishingRules.autoFishers(6, 10, 4) == 2
                && dev.primordia.core.tribe.FishingRules.autoFishers(6, 10, 1) == 1 && dev.primordia.core.tribe.FishingRules.autoFishers(3, 4, 3) == 0);
        check("extras: one food hand always stays on gathering or hunting", dev.primordia.core.tribe.FishingRules.autoFishers(1, 20, 4) == 0
                && dev.primordia.core.tribe.FishingRules.autoFishers(2, 20, 4) == 1);
        var u = new dev.primordia.core.tribe.RoleAssignment.Unlocks(Diet.HERBIVORE, java.util.Map.of("watch_post", 1, "larder", 1, dev.primordia.core.job.JobDef.TOWN, 1));
        var wet = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(10, 4, 0, false, Diet.HERBIVORE, 2), u, java.util.Map.of(), java.util.Set.of());
        var dry = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(10, 4, 0, false, Diet.HERBIVORE, 0), u, java.util.Map.of(), java.util.Set.of());
        check("extras: Auto sets fishers with water in reach, from the gatherers", wet.get(dev.primordia.core.job.JobCatalogue.FISHER) == 2
                && dry.get(dev.primordia.core.job.JobCatalogue.FISHER) == 0
                && wet.get(dev.primordia.core.sim.Roles.GATHERER) == dry.get(dev.primordia.core.sim.Roles.GATHERER) - 2
                && wet.values().stream().mapToInt(Integer::intValue).sum() == 10);
        var noTown = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(10, 4, 0, false, Diet.HERBIVORE, 2),
                new dev.primordia.core.tribe.RoleAssignment.Unlocks(Diet.HERBIVORE, 1, 1), java.util.Map.of(), java.util.Set.of());
        check("extras: a tribe without a town has no fisher: its gatherers fish", noTown.getOrDefault(dev.primordia.core.job.JobCatalogue.FISHER, 0) == 0);
        var lockedF = dev.primordia.core.job.AutoCounts.targets(new dev.primordia.core.job.AutoCounts.Needs(10, 4, 0, false, Diet.HERBIVORE, 2), u,
                java.util.Map.of(dev.primordia.core.job.JobCatalogue.FISHER, 0), java.util.Set.of(dev.primordia.core.job.JobCatalogue.FISHER));
        check("extras: a Fisher count the chief set by hand is kept", lockedF.get(dev.primordia.core.job.JobCatalogue.FISHER) == 0);
    }

    /** Brief T-b: instrument stands, fishing spots, the firepit and the food pile. */
    static void campTools() {
        var drum = dev.primordia.core.tribe.MusicRules.Instrument.DRUM;
        var flute = dev.primordia.core.tribe.MusicRules.Instrument.FLUTE;
        var horn = dev.primordia.core.tribe.MusicRules.Instrument.HORN;
        for (var i : dev.primordia.core.tribe.MusicRules.Instrument.values())
            check("camp: each instrument has its own stand, and back: " + i,
                    dev.primordia.core.tribe.HutKind.standOf(i).instrument().orElseThrow() == i && !dev.primordia.core.tribe.HutKind.standOf(i).rack());
        check("camp: a stand is one of a kind with one look", dev.primordia.core.tribe.HutKind.STAND_HORN.limit() == 1
                && dev.primordia.core.tribe.HutKind.STAND_HORN.styles().size() == 1 && dev.primordia.core.tribe.HutKind.LARDER.instrument().isEmpty());
        // Performance scoring with one, two and three stands: a big rival calls all three, so one stand answers about a third.
        List<dev.primordia.core.tribe.MusicRules.Instrument> wanted = dev.primordia.core.tribe.MusicRules.wanted(12);
        double one = 0, two = 0, three = 0;
        int runs = 300;
        for (long seed = 0; seed < runs; seed++) {
            var calls = dev.primordia.core.tribe.MusicRules.calls(wanted, seed, 0);
            one += dev.primordia.core.tribe.MusicRules.bandShare(calls, Set.of(drum));
            two += dev.primordia.core.tribe.MusicRules.bandShare(calls, Set.of(drum, flute));
            three += dev.primordia.core.tribe.MusicRules.bandShare(calls, Set.of(drum, flute, horn));
        }
        one /= runs; two /= runs; three /= runs;
        check("camp: one stand answers about a third of a big rival's calls: " + one, one > 0.25 && one < 0.42);
        check("camp: two stands about two thirds: " + two, two > 0.58 && two < 0.75);
        check("camp: three stands answer every call", three == 1.0);
        check("camp: the band answers only with kin there and the stand", dev.primordia.core.tribe.MusicRules.bandAnswers(1, Set.of(horn), horn)
                && !dev.primordia.core.tribe.MusicRules.bandAnswers(0, Set.of(horn), horn) && !dev.primordia.core.tribe.MusicRules.bandAnswers(2, Set.of(horn), drum));
        check("camp: a stand at home counts as bringing its instrument", dev.primordia.core.tribe.MusicRules.missing(wanted,
                dev.primordia.core.tribe.MusicRules.brought(List.of(drum), Set.of(flute, horn))).isEmpty());
        // A favourite fills the open calls more often, and never one the rival doesn't want.
        int favCalls = 0, plainCalls = 0;
        for (long seed = 0; seed < runs; seed++) {
            favCalls += (int) dev.primordia.core.tribe.MusicRules.calls(wanted, seed, 0, Optional.of(horn)).stream().filter(horn::equals).count();
            plainCalls += (int) dev.primordia.core.tribe.MusicRules.calls(wanted, seed, 0).stream().filter(horn::equals).count();
        }
        check("camp: a rival calls its favourite more: " + favCalls + " against " + plainCalls, favCalls > plainCalls);
        check("camp: a small rival never calls a favourite it doesn't want", dev.primordia.core.tribe.MusicRules.calls(
                dev.primordia.core.tribe.MusicRules.wanted(5), 7, 0, Optional.of(horn)).stream().allMatch(drum::equals));
        check("camp: personality sets the favourite: meat-eaters the horn, plant-eaters the flute, mouthless none",
                dev.primordia.core.tribe.RivalPersonality.of(Diet.CARNIVORE, 1).favourite().orElseThrow() == horn
                        && dev.primordia.core.tribe.RivalPersonality.of(Diet.HERBIVORE, 1).favourite().orElseThrow() == flute
                        && dev.primordia.core.tribe.RivalPersonality.of(Diet.NONE, 1).favourite().isEmpty());

        // Fishing spots: a day's catch, shared, refilled at dawn.
        var fresh = dev.primordia.core.tribe.FishingRules.Catch.FRESH;
        var took = fresh.take(5, 10);
        check("camp: a fresh spot gives what is asked", took.food() == 10 && took.after().left(5) == dev.primordia.core.tribe.FishingRules.DAY_CATCH - 10);
        var drained = took.after().take(5, 100);
        check("camp: a spot gives no more than its day's catch", drained.food() == dev.primordia.core.tribe.FishingRules.DAY_CATCH - 10
                && drained.after().left(5) == 0 && drained.after().take(5, 3).food() == 0);
        check("camp: the catch refills the next day", drained.after().left(6) == dev.primordia.core.tribe.FishingRules.DAY_CATCH
                && drained.after().take(6, 3).food() == 3);
        check("camp: one pond is one spot from either bank", dev.primordia.core.tribe.FishingRules.Spot.at(DIM, 1, 1)
                .equals(dev.primordia.core.tribe.FishingRules.Spot.at(DIM, 6, 7)) && !dev.primordia.core.tribe.FishingRules.Spot.at(DIM, -1, 1)
                .equals(dev.primordia.core.tribe.FishingRules.Spot.at(DIM, 1, 1)));
        check("camp: a better fisher brings more per catch", dev.primordia.core.tribe.FishingRules.perCatch(1.5) > dev.primordia.core.tribe.FishingRules.perCatch(1.0)
                && dev.primordia.core.tribe.FishingRules.perCatch(0.1) == 1);
        check("camp: the Fisher is a town's job, whose tool the Larder stocks",
                dev.primordia.core.job.JobCatalogue.builtin(dev.primordia.core.job.JobCatalogue.FISHER).map(d -> d.tribe() && d.unlock().equals("town")).orElse(false)
                        && dev.primordia.core.tribe.HutKind.stocking(dev.primordia.core.job.JobCatalogue.FISHER).orElseThrow() == dev.primordia.core.tribe.HutKind.LARDER
                        && dev.primordia.core.tribe.HutKind.toolOf(dev.primordia.core.job.JobCatalogue.FISHER).equals("tribe_fishing_spear"));

        // The firepit and the food pile.
        var g = dev.primordia.core.tribe.TribeGear.NONE;
        check("camp: a firepit never fed is out", !g.lit(3));
        check("camp: fed at dusk, it burns that night and through the next day's dawn meal", g.withFueled(3).lit(3) && g.withFueled(3).lit(4) && !g.withFueled(3).lit(5));
        check("camp: a lit firepit's dawn meal heals a quarter more", TribeRules.mealHeal(2, true) == 2.5f && TribeRules.mealHeal(2, false) == 2f);
        check("camp: the pile shows tenths of the store, at least one block while any food is kept",
                TribeRules.pileBlocks(0, 300) == 0 && TribeRules.pileBlocks(1, 300) == 1 && TribeRules.pileBlocks(150, 300) == 5
                        && TribeRules.pileBlocks(300, 300) == TribeRules.PILE_BLOCKS && TribeRules.pileBlocks(999, 300) == TribeRules.PILE_BLOCKS);
        check("camp: stands add to Show", TribeRules.standingShow(3, 0, 0, false) == 3 * TribeRules.SHOW_PER_TOOL);
    }

    /** Tribe plan, step 6: what only one weapon does, guards in a line, healers who carry, and hung designs. */
    static void kinBlows() {
        var club = dev.primordia.core.tribe.Weapon.CLUB;
        var axe = dev.primordia.core.tribe.Weapon.AXE;
        var spear = dev.primordia.core.tribe.Weapon.SPEAR;
        var d = KinBlows.Dazed.NONE;
        java.util.List<Long> stuns = new java.util.ArrayList<>();
        for (long t = 1000; t <= 1300; t += 20) { // a blow a second
            d = d.hit(t);
            if (d.stunnedAt() == t) stuns.add(t);
        }
        check("blows: the club's third hit stuns, then not again for six seconds", stuns.equals(java.util.List.of(1040L, 1160L, 1280L)));
        check("blows: hits long apart never add up to a stun", KinBlows.Dazed.NONE.hit(0).hit(300).hit(600).stunnedAt() < 0);
        check("blows: a stun is a second, 0.4 s for a chief or an alpha", KinBlows.stunTicks(false) == 20 && KinBlows.stunTicks(true) == 8);
        check("blows: an axe passes 3 armour", KinBlows.pierced(0) == 0 && KinBlows.pierced(2) == 1 && Math.abs(KinBlows.pierced(12) - 0.25) < 1e-9);
        check("blows: a swing goes on only in front", KinBlows.inFront(0, 1, 1, 1) && KinBlows.inFront(0, 1, 1, 0) && !KinBlows.inFront(0, 1, 1, -0.5));
        check("blows: a spear meets a charge, not a walk, once in eight seconds",
                KinBlows.braces(0.25, 1000, 0) && !KinBlows.braces(0.1, 1000, 0) && !KinBlows.braces(0.25, 1000, 900) && KinBlows.braces(0.25, 1060, 900));
        check("blows: a guard in the line takes 40% less from the front only", Math.abs(KinBlows.shielded(10, true) - 6) < 1e-6 && KinBlows.shielded(10, false) == 10);
        check("blows: the line is centred, two blocks apart", KinBlows.lineOffset(0, 1) == 0 && KinBlows.lineOffset(0, 3) == -2
                && KinBlows.lineOffset(1, 3) == 0 && KinBlows.lineOffset(2, 3) == 2 && KinBlows.lineOffset(0, 2) == -1);
        check("blows: the fallen stand after 20 s at 40% in a Mender's Hut, 45 s at 20% without",
                KinBlows.restTicks(true) == 400 && KinBlows.standsWith(true) == 0.4f && KinBlows.restTicks(false) == 900 && KinBlows.standsWith(false) == 0.2f);
        java.util.Set<dev.primordia.core.tribe.Weapon> kinds = new java.util.HashSet<>();
        double most = 0;
        for (var blade : dev.primordia.core.weapon.Piece.of(dev.primordia.core.weapon.Piece.Family.CLAW, dev.primordia.core.weapon.Piece.Slot.BLADE)) { // only claws are hung
            var design = design(blade);
            if (design == null) continue;
            kinds.add(KinBlows.kindOf(design));
            double by = KinBlows.designAttack(java.util.Optional.of(design));
            most = Math.max(most, by);
            check("blows: a design never adds more than a tenth: " + blade, by >= 0 && by <= KinBlows.DESIGN_MOST);
            var g = dev.primordia.core.tribe.TribeGear.NONE.withDesign(design);
            check("blows: it hangs in its own kind's place: " + blade, g.design(KinBlows.kindOf(design)).orElseThrow().equals(design) && g.designs().size() == 1);
        }
        check("blows: blades make all three kinds, and some design helps", kinds.equals(java.util.EnumSet.allOf(dev.primordia.core.tribe.Weapon.class)) && most > 0);
        check("blows: no design, nothing added", KinBlows.designAttack(java.util.Optional.empty()) == 0
                && dev.primordia.core.tribe.TribeCombatRules.attackDelta("guard", 1.2, java.util.Optional.of(axe), java.util.Optional.empty())
                        == dev.primordia.core.tribe.TribeCombatRules.attackDelta("guard", 1.2, java.util.Optional.of(axe)));
        check("blows: only the club, axe and spear exist", dev.primordia.core.tribe.Weapon.values().length == 3 && club.chop == 2 && spear.chop == 1);
    }

    /** A plain design with this piece as its blade, or null if it isn't one. */
    private static dev.primordia.core.weapon.Design design(dev.primordia.core.weapon.Piece blade) {
        return blade.slot == dev.primordia.core.weapon.Piece.Slot.BLADE ? dev.primordia.core.weapon.Design.FIRST.with(blade) : null;
    }

    /** Brief T-a: the three weapons, who takes which, the staff, Show and its three uses. */
    static void tools() {
        var W = dev.primordia.core.tribe.Weapon.class;
        dev.primordia.core.tribe.Weapon club = dev.primordia.core.tribe.Weapon.CLUB, axe = dev.primordia.core.tribe.Weapon.AXE,
                spear = dev.primordia.core.tribe.Weapon.SPEAR;
        check("tools: the axe hits hardest up close, the spear least, and only the spear is thrown",
                axe.attack == 0.20 && club.attack == 0.10 && spear.attack == 0.05 && club.reach == 0 && axe.reach == 0 && spear.reach == 10);
        check("tools: each weapon has its own rack, and back", java.util.Arrays.stream(W.getEnumConstants())
                .allMatch(w -> dev.primordia.core.tribe.Weapon.ofRack(w.rack()).orElseThrow() == w && w.rack().rack()));
        check("tools: a rack is one of a kind and costs food like a hut", dev.primordia.core.tribe.HutKind.RACK_AXE.limit() == 1
                && dev.primordia.core.tribe.HutKind.RACK_AXE.food() > 0 && !dev.primordia.core.tribe.HutKind.WATCH_POST.rack());
        check("tools: a weapon shows as its own item, never the hunter's job spear", spear.tool().equals("tribe_war_spear")
                && dev.primordia.core.tribe.Weapon.ofTool("tribe_spear").isEmpty()
                && dev.primordia.core.tribe.Weapon.ofTool("tribe_axe").orElseThrow() == axe && dev.primordia.core.tribe.Weapon.ofTool("tribe_shield").isEmpty());
        check("tools: the club fells a rival's Totem in half the blows", dev.primordia.core.tribe.TribeCombatRules.blowsToFell(java.util.Optional.of(club)) * 2
                == dev.primordia.core.tribe.TribeCombatRules.blowsToFell(java.util.Optional.of(axe))
                && dev.primordia.core.tribe.TribeCombatRules.blowsToFell(java.util.Optional.empty()) == 0);
        check("tools: a spear is thrown only between 3.5 and 10 blocks",
                dev.primordia.core.tribe.TribeCombatRules.throwsAt(java.util.Optional.of(spear), 6)
                        && !dev.primordia.core.tribe.TribeCombatRules.throwsAt(java.util.Optional.of(spear), 2)
                        && !dev.primordia.core.tribe.TribeCombatRules.throwsAt(java.util.Optional.of(spear), 11)
                        && !dev.primordia.core.tribe.TribeCombatRules.throwsAt(java.util.Optional.of(club), 6));

        // Who takes which weapon.
        var g = dev.primordia.core.tribe.TribeGear.NONE;
        var none = java.util.EnumSet.noneOf(W);
        var all = java.util.EnumSet.allOf(W);
        check("tools: no weapons, bare hands", g.weaponFor("hunter", none).isEmpty() && g.sounded(null).weaponFor("gatherer", none).isEmpty());
        check("tools: hunters take spears and guards axes until the chief says otherwise",
                g.weaponFor("hunter", all).orElseThrow() == spear && g.weaponFor("guard", all).orElseThrow() == axe);
        check("tools: a gatherer takes none outside an alarm", g.weaponFor("gatherer", all).isEmpty());
        var clubs = g.withPick("hunter", club);
        check("tools: a job takes what the chief picked, and the other job is left alone",
                clubs.weaponFor("hunter", all).orElseThrow() == club && clubs.weaponFor("guard", all).orElseThrow() == axe);
        check("tools: without the picked one, the hardest hitter it has", clubs.weaponFor("hunter", java.util.EnumSet.of(spear, axe)).orElseThrow() == axe
                && g.weaponFor("guard", java.util.EnumSet.of(club, spear)).orElseThrow() == club);
        check("tools: back to the usual pick leaves no entry", clubs.withPick("hunter", spear).equals(g));
        var alarm = clubs.sounded(dev.primordia.core.tribe.TribeOrder.FOLLOW);
        check("tools: under the alarm everyone takes a weapon", alarm.toArms() && alarm.weaponFor("gatherer", all).isPresent()
                && alarm.weaponFor("hunter", all).orElseThrow() == club);
        check("tools: the alarm remembers the order to go back to, once", alarm.before() == dev.primordia.core.tribe.TribeOrder.FOLLOW
                && alarm.sounded(dev.primordia.core.tribe.TribeOrder.HOLD).before() == dev.primordia.core.tribe.TribeOrder.FOLLOW
                && !alarm.stoodDown().toArms());
        check("tools: drums are kept once each", g.withDrum(new dev.primordia.core.tribe.TribeGear.Spot(DIM, 1, 2, 3))
                .withDrum(new dev.primordia.core.tribe.TribeGear.Spot(DIM, 1, 2, 3)).drums().size() == 1);
        UUID rival = UUID.randomUUID();
        check("tools: one demand a day per rival", g.mayDemand(rival, 4) && !g.withDemand(rival, 4).mayDemand(rival, 4)
                && g.withDemand(rival, 4).mayDemand(rival, 5) && g.withDemand(rival, 4).mayDemand(UUID.randomUUID(), 4));

        // TribeWork: weapons owned, and the free spear of an old tribe.
        var w = new dev.primordia.core.tribe.TribeWork(UUID.randomUUID(), java.util.Map.of(), dev.primordia.core.tribe.TribeOrder.WORK, java.util.List.of());
        check("tools: a new tribe owns no weapon", w.weapons().isEmpty());
        check("tools: a finished old rack does the Armoury's work, a staked one not",
                w.withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.RACK_AXE, UUID.randomUUID(), true))
                        .withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.RACK_CLUB, UUID.randomUUID(), false))
                        .weapons().equals(all)
                        && w.withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.RACK_CLUB, UUID.randomUUID(), false)).weapons().isEmpty());
        check("tools: a finished Armoury holds all three, one being raised none", w.withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.ARMOURY, UUID.randomUUID(), true)).weapons().equals(all)
                && w.withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.ARMOURY, UUID.randomUUID(), false)).weapons().isEmpty());
        check("tools: a Drum Circle has a place for each instrument, and so has an old stand",
                w.withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.DRUM_CIRCLE, UUID.randomUUID(), true)).stands().size() == 3
                        && w.withHut(new dev.primordia.core.tribe.HutPlan(dev.primordia.core.tribe.HutKind.STAND_HORN, UUID.randomUUID(), true)).stands().size() == 3);
        check("tools: the Huts tab offers six huts and none of the old racks and stands", dev.primordia.core.tribe.HutKind.PLANNED.size() == 6
                && dev.primordia.core.tribe.HutKind.SMOKE_RACK.old() && dev.primordia.core.tribe.HutKind.LARDER.effect().contains("smokes") && !dev.primordia.core.tribe.HutKind.LARDER.effectAtSea().contains("smokes")
                && dev.primordia.core.tribe.HutKind.PLANNED.stream().noneMatch(k -> k.rack() || k.instrument().isPresent() || k.old())
                && dev.primordia.core.tribe.HutKind.RACK_CLUB.old() && dev.primordia.core.tribe.HutKind.STAND_DRUM.old());
        kinBlows();
        check("tools: an old tribe's free spear counts as a spear rack", w.withGear(g.withFreeSpear(true)).weapons().equals(java.util.EnumSet.of(spear)));
        check("tools: changes to work keep the gear", w.withGear(g.withStaff(true)).withAuto(true).withTarget("hunter", 2).gear().staff());

        // The staff.
        check("tools: under the staff a blow does a tenth less", Math.abs(dev.primordia.core.tribe.TribeRules.staffedDamage(11f) - 10f) < 1e-4);

        // Show and its three uses.
        check("tools: Show adds tools, half a point a member, outfit points and the staff",
                Math.abs(dev.primordia.core.tribe.TribeRules.standingShow(3, 10, 4, true) - (3 + 5 + 4 + 2)) < 1e-9);
        check("tools: Show never goes below nothing or past a full outfit",
                dev.primordia.core.tribe.TribeRules.standingShow(-1, -1, -3, false) == 0
                        && dev.primordia.core.tribe.TribeRules.standingShow(0, 0, 99, false) == dev.primordia.core.tribe.OutfitRules.MAX_POINTS);
        double small = dev.primordia.core.tribe.TribeRules.rivalShow(5, 6), big = dev.primordia.core.tribe.TribeRules.rivalShow(12, 12);
        check("tools: a rival's Show counts its members, instruments and chief", Math.abs(small - (1 + 2.5 + 2)) < 1e-9 && big > small);
        check("tools: a weaker rival yields only to half again its Show", dev.primordia.core.tribe.TribeRules.yieldsToDemand(small * 1.5, small)
                && !dev.primordia.core.tribe.TribeRules.yieldsToDemand(small * 1.4, small));
        dev.primordia.core.tribe.RivalTribe r = dev.primordia.core.tribe.RivalTribe.appear(UUID.randomUUID(), UUID.randomUUID(), 0, "Ashfoot", 7, UUID.randomUUID(), Diet.OMNIVORE, 0,
                new Tribe.Totem(DIM, 0, 64, 0), 6);
        dev.primordia.core.tribe.RivalTribe paid = r.gather(50).paid(dev.primordia.core.tribe.TribeRules.TRIBUTE_FOOD);
        check("tools: tribute comes out of the rival's store, never below empty", paid.food() == r.food() + 50 - 30 && r.paid(10_000).food() == 0);
    }

    static Tribe fresh(int food) {
        return Tribe.found(UUID.randomUUID(), UUID.randomUUID(), "Mossback Tribe", new Tribe.Totem(DIM, 8, 64, 8),
                new ChiefCopy(null, Diet.OMNIVORE, Set.of(), Style.KINDRED), food, 0, 0);
    }

    static void playerTribeRivalry() {
        check("rivalry: the loser gives a tenth of its food", dev.primordia.core.tribe.TribeRivalryRules.foodGiven(95) == 9
                && dev.primordia.core.tribe.TribeRivalryRules.foodGiven(0) == 0);
        check("rivalry: the Totem card names the next step, a challenge first",
                dev.primordia.core.tribe.TribeRivalryRules.cardNote(80, true, true, false, true, false).startsWith("Challenged you")
                        && dev.primordia.core.tribe.TribeRivalryRules.cardNote(80, true, false, false, false, false).equals("Friends")
                        && dev.primordia.core.tribe.TribeRivalryRules.cardNote(40, false, true, false, false, false).startsWith("Offers friendship")
                        && dev.primordia.core.tribe.TribeRivalryRules.cardNote(75, false, false, false, false, false).startsWith("Can be friends")
                        && dev.primordia.core.tribe.TribeRivalryRules.cardNote(30, false, false, false, false, false).equals("Friends at 70")
                        && !dev.primordia.core.tribe.TribeRivalryRules.cardNote(80, false, true, false, true, false).contains("/tribe")
                        // The card's buttons stand in for the commands: answer a challenge first, friendship only once it can be had.
                        && dev.primordia.core.tribe.TribeRivalryRules.cardActs(80, false, false, true, true).equals(java.util.List.of("accept", "decline"))
                        && dev.primordia.core.tribe.TribeRivalryRules.cardActs(75, false, false, false, false).equals(java.util.List.of("friend", "challenge"))
                        && dev.primordia.core.tribe.TribeRivalryRules.cardActs(40, false, false, false, false).equals(java.util.List.of("challenge"))
                        && dev.primordia.core.tribe.TribeRivalryRules.cardActs(90, true, false, false, true).isEmpty());
        check("rivalry: friends at 70, once met", dev.primordia.core.tribe.TribeRivalryRules.friendRefusal(true, false, 70).isEmpty()
                && dev.primordia.core.tribe.TribeRivalryRules.friendRefusal(true, false, 69).isPresent()
                && dev.primordia.core.tribe.TribeRivalryRules.friendRefusal(false, false, 90).isPresent()
                && dev.primordia.core.tribe.TribeRivalryRules.friendRefusal(true, true, 90).isPresent());
        check("rivalry: challenge at their Totem, one at a time", dev.primordia.core.tribe.TribeRivalryRules.challengeRefusal(true, 32, false).isEmpty()
                && dev.primordia.core.tribe.TribeRivalryRules.challengeRefusal(true, 33, false).isPresent()
                && dev.primordia.core.tribe.TribeRivalryRules.challengeRefusal(true, 5, true).isPresent()
                && dev.primordia.core.tribe.TribeRivalryRules.challengeRefusal(false, 5, false).isPresent());
    }

    static void populationAndFood() {
        check("cap is 6 with no Den", TribeRules.populationCap(0) == 6);
        check("cap is 10 with one Den", TribeRules.populationCap(1) == 10);
        check("cap is 14 with two Dens", TribeRules.populationCap(2) == 14);
        check("a third Den adds nothing", TribeRules.populationCap(3) == 14);
        check("server max wins", TribeRules.populationCap(2, 8) == 8);
        check("food cap 300, 600 with a Larder", TribeRules.foodCap(0) == 300 && TribeRules.foodCap(1) == 600 && TribeRules.foodCap(2) == 600);
        check("companions leave room for 4 kin", TribeRules.companionsAtFounding(6) == 2 && TribeRules.companionsAtFounding(3) == 0);
        Tribe t = fresh(250);
        var s = t.storeFood(100);
        check("store stops at the cap", s.tribe().food() == 300 && s.accepted() == 50);
        check("founding food is capped too", fresh(999).food() == 300);
        check("taking food stops at 0", t.takeFood(100).food() == 150 && t.takeFood(999).food() == 0 && t.takeFood(-5).food() == 250);
        check("hearthbound hatches cheaper", TribeRules.hatchFood(true) == 32 && TribeRules.hatchFood(false) == 40);
        Tribe big = withDens(fresh(0), 2);
        for (int i = 0; i < 14; i++) big = big.join(UUID.randomUUID(), TribeMember.Kind.KIN, TribeRules.MAX_MEMBERS);
        check("two Dens make room for 14", big.population() == 14 && big.reachedTownSize());
        Tribe lost = big.leave(big.members().get(0).id());
        check("the 14 latches after a member is lost", lost.population() == 13 && lost.peak() == 14 && lost.reachedTownSize());
        check("a rebuilt record keeps a raised peak", withDens(lost, 2).peak() == 13 && withDens(lost, 2).withPeak(14).peak() == 14
                && lost.withPeak(3) == lost);
        check("milestones: none below 8", TribeRules.milestonesDue(0, 7).isEmpty());
        check("milestones: 8 pays 100", TribeRules.milestonesDue(0, 8).equals(List.of(new TribeRules.Milestone(8, 100))));
        check("milestones: 14 pays 150 once 8 is paid", TribeRules.milestonesDue(8, 14).equals(List.of(new TribeRules.Milestone(14, 150))));
        check("milestones: both at once, and never twice", TribeRules.milestonesDue(0, 14).size() == 2 && TribeRules.milestonesDue(14, 14).isEmpty());
    }

    static void claimSize() {
        check("3x3 chunks at first", TribeRules.claimChunks(DIM, 8, 8, TribeRules.claimRadius(0)).size() == 9);
        check("still 3x3 after one hut", TribeRules.claimRadius(1) == 1);
        check("5x5 from the second hut", TribeRules.claimChunks(DIM, 8, 8, TribeRules.claimRadius(2)).size() == 25);
        check("centred on the Totem's chunk", TribeRules.claimChunks(DIM, -1, 40, 1).contains(new ChunkRef(DIM, -1, 2)));
    }

    static Founding.Site site(boolean done, boolean leads, boolean nest, Map<ChunkRef, Claimant> held, Set<Claimant> friends,
                              Set<ChunkRef> homes) {
        return new Founding.Site(done, leads, nest, false, c -> Optional.ofNullable(held.get(c)), friends::contains, homes::contains);
    }

    static void founding() {
        Map<ChunkRef, Claimant> none = new HashMap<>();
        check("ok when every rule is met", Founding.placeRefusal(site(true, false, true, none, Set.of(), Set.of()), DIM, 8, 8).isEmpty());
        check("needs the creature stage done", Founding.placeRefusal(site(false, false, true, none, Set.of(), Set.of()), DIM, 8, 8).equals(Optional.of(Refusal.GATE)));
        check("one tribe per player", Founding.placeRefusal(site(true, true, true, none, Set.of(), Set.of()), DIM, 8, 8).equals(Optional.of(Refusal.HAS_TRIBE)));
        check("needs a Nest near", Founding.placeRefusal(site(true, false, false, none, Set.of(), Set.of()), DIM, 8, 8).equals(Optional.of(Refusal.NO_NEST)));
        check("not at an early village's gates", Founding.placeRefusal(new Founding.Site(true, false, true, true, c -> Optional.empty(), c -> false, c -> false), DIM, 8, 8)
                .equals(Optional.of(Refusal.NEAR_CITY)));
        check("no Totem on the seabed for a body that can't breathe there", Founding.placeRefusal(new Founding.Site(true, false, true, true, false, c -> Optional.empty(), c -> false, c -> false), DIM, 8, 8)
                .equals(Optional.of(Refusal.SEABED)));
        check("no Totem in the Nether", Founding.placeRefusal(site(true, false, true, none, Set.of(), Set.of()), "minecraft:the_nether", 8, 8)
                .equals(Optional.of(Refusal.NETHER)));
        check("no Totem on another planet", Founding.placeRefusal(site(true, false, true, none, Set.of(), Set.of()), "primordia:planet_1", 8, 8)
                .equals(Optional.of(Refusal.OTHER_WORLD)));
        check("a teammate's tribe is no refusal: each player may found their own",
                java.util.Arrays.stream(Refusal.values()).noneMatch(r -> r.name().startsWith("TEAM")));
        Claimant stranger = Claimant.player(UUID.randomUUID()), mate = Claimant.player(UUID.randomUUID());
        Map<ChunkRef, Claimant> edge = Map.of(new ChunkRef(DIM, 2, 2), stranger);
        check("overlap is checked at the grown 5x5 size",
                Founding.placeRefusal(site(true, false, true, edge, Set.of(), Set.of()), DIM, 8, 8).equals(Optional.of(Refusal.CLAIM_TAKEN)));
        check("land past 5x5 doesn't count", Founding.placeRefusal(site(true, false, true, Map.of(new ChunkRef(DIM, 3, 0), stranger),
                Set.of(), Set.of()), DIM, 8, 8).isEmpty());
        check("teammates' claims may overlap", Founding.placeRefusal(site(true, false, true, Map.of(new ChunkRef(DIM, 0, 0), mate),
                Set.of(mate), Set.of()), DIM, 8, 8).isEmpty());
        check("can't cover a stranger's Nest or pool", Founding.placeRefusal(site(true, false, true, none, Set.of(),
                Set.of(new ChunkRef(DIM, -2, 1))), DIM, 8, 8).equals(Optional.of(Refusal.COVERS_HOME)));
        var ok = site(true, false, true, none, Set.of(), Set.of());
        check("founding needs 300 DNA", Founding.foundRefusal(ok, DIM, 8, 8, 299).equals(Optional.of(Refusal.NO_DNA))
                && Founding.foundRefusal(ok, DIM, 8, 8, 300).isEmpty());
        check("founding rechecks the rest first", Founding.foundRefusal(site(true, true, true, none, Set.of(), Set.of()), DIM, 8, 8, 0)
                .equals(Optional.of(Refusal.HAS_TRIBE)));
    }

    static void freeKinThenPaid() {
        Tribe t = fresh(0);
        for (int i = 0; i < 2; i++) t = t.join(UUID.randomUUID(), TribeMember.Kind.COMPANION, 12);
        check("not due before 2,000 ticks", !t.freeHatchDue(1_999, 12) && t.freeHatchDue(2_000, 12));
        long now = 2_000;
        int hatched = 0;
        for (int i = 0; i < 10 && t.freeHatchDue(now, 12); i++) {
            Tribe before = t;
            t = t.hatchFree(UUID.randomUUID(), now, 12);
            check("one at a time", !t.freeHatchDue(now, 12) || before == t);
            now += TribeRules.FREE_HATCH_TICKS;
            hatched++;
        }
        check("4 free kin with 2 companions fill the cap of 6", hatched == 4 && t.kinCount() == 4 && t.population() == 6);
        check("free hatches stop at 4", !t.freeHatchDue(now + 100_000, 12));
        check("full tribe refuses a paid hatch", t.paidHatchRefusal(12, false).equals(Optional.of(Tribe.HatchRefusal.FULL)));
        Tribe early = fresh(300);
        check("paid hatches wait for the free ones", early.paidHatchRefusal(12, false).equals(Optional.of(Tribe.HatchRefusal.FREE_PENDING)));
        Tribe roomy = withDens(t, 1);
        check("no food, no hatch", roomy.paidHatchRefusal(12, false).equals(Optional.of(Tribe.HatchRefusal.NO_FOOD)));
        roomy = roomy.storeFood(40).tribe();
        check("food, hatch", roomy.paidHatchRefusal(12, false).isEmpty());
        Tribe paid = roomy.hatchPaid(UUID.randomUUID(), 12, false);
        check("a paid hatch takes 40 food", paid.food() == 0 && paid.population() == 7);
        check("join ignores a member already in", paid.join(paid.members().get(0).id(), TribeMember.Kind.KIN, 12) == paid);
    }

    static Tribe withDens(Tribe t, int dens) {
        return new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), t.food(), t.members(), dens, t.larders(), t.finishedHuts(),
                t.freeHatched(), t.nextFreeHatch(), t.starvingDays(), t.foundedDay(), t.joinCounter());
    }

    static void upkeepAndHunger() {
        Tribe t = fresh(0);
        UUID companion = UUID.randomUUID(), oldKin = UUID.randomUUID(), newKin = UUID.randomUUID();
        t = t.join(companion, TribeMember.Kind.COMPANION, 12).join(oldKin, TribeMember.Kind.KIN, 12).join(newKin, TribeMember.Kind.KIN, 12);
        t = t.storeFood(20).tribe();
        var fed = t.dusk();
        check("each member eats 6 at dusk", fed.eaten() == 18 && fed.tribe().food() == 2 && fed.left().isEmpty());
        var hungry = fed.tribe().dusk();
        check("a short day empties the store", hungry.tribe().food() == 0 && hungry.tribe().starvingDays() == 1 && hungry.left().isEmpty());
        check("starving at 0", hungry.tribe().starving());
        var second = hungry.tribe().dusk();
        check("after 2 days the newest kin leaves", second.left().equals(Optional.of(newKin)) && second.tribe().population() == 2);
        var third = second.tribe().dusk();
        check("the count starts again", third.left().isEmpty());
        var fourth = third.tribe().dusk();
        check("then the next kin", fourth.left().equals(Optional.of(oldKin)));
        Tribe onlyPets = fourth.tribe();
        for (int i = 0; i < 4; i++) onlyPets = onlyPets.dusk().tribe();
        check("companions are never lost to hunger", onlyPets.has(companion));
        check("a fed tribe stops counting", onlyPets.storeFood(100).tribe().dusk().tribe().starvingDays() == 0);
    }

    static void chiefCopy() {
        ChiefCopy c = new ChiefCopy(null, Diet.HERBIVORE, Set.of("a"), Style.NONE);
        check("no style counts as Adaptive", c.effectiveStyle() == Style.ADAPTIVE);
        check("a body edit keeps the style", c.withBody(null, Diet.CARNIVORE, Set.of()).style() == Style.NONE
                && c.withBody(null, Diet.CARNIVORE, Set.of()).diet() == Diet.CARNIVORE);
        Tribe t = fresh(0);
        Tribe other = fresh(0);
        Tribe edited = t.withCopy(t.copy().withBody(null, Diet.CARNIVORE, Set.of()));
        check("one tribe's edit leaves another's copy", other.copy().diet() == Diet.OMNIVORE && edited.copy().diet() == Diet.CARNIVORE);
    }

    static void cardsAndFoodValue() {
        java.util.Map<dev.primordia.core.tribe.RivalTribe.Route, Integer> w = new java.util.EnumMap<>(dev.primordia.core.tribe.RivalTribe.Route.class);
        check("no wins, no card", dev.primordia.core.tribe.TribeCard.decide(w).isEmpty());
        w.put(dev.primordia.core.tribe.RivalTribe.Route.RAID, 2);
        w.put(dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 1);
        check("two to one is a mix, and so Industrious", dev.primordia.core.tribe.TribeCard.decide(w).orElseThrow() == dev.primordia.core.tribe.TribeCard.INDUSTRIOUS);
        w.put(dev.primordia.core.tribe.RivalTribe.Route.RAID, 3);
        w.put(dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 2);
        check("three to two is Industrious, and so is two to three", dev.primordia.core.tribe.TribeCard.decide(w).orElseThrow() == dev.primordia.core.tribe.TribeCard.INDUSTRIOUS
                && dev.primordia.core.tribe.TribeCard.decide(java.util.Map.of(dev.primordia.core.tribe.RivalTribe.Route.RAID, 2, dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 3)).orElseThrow() == dev.primordia.core.tribe.TribeCard.INDUSTRIOUS);
        check("four to one is Welcoming", dev.primordia.core.tribe.TribeCard.decide(java.util.Map.of(dev.primordia.core.tribe.RivalTribe.Route.RAID, 1, dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 4)).orElseThrow() == dev.primordia.core.tribe.TribeCard.FRIENDLY);
        check("old wins by trade still count", dev.primordia.core.tribe.TribeCard.decide(java.util.Map.of(dev.primordia.core.tribe.RivalTribe.Route.TRADE, 4, dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 1)).orElseThrow() == dev.primordia.core.tribe.TribeCard.INDUSTRIOUS);
        w.put(dev.primordia.core.tribe.RivalTribe.Route.RAID, 4);
        w.put(dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 1);
        check("mostly raids is Aggressive", dev.primordia.core.tribe.TribeCard.decide(w).orElseThrow() == dev.primordia.core.tribe.TribeCard.AGGRESSIVE);
        w.put(dev.primordia.core.tribe.RivalTribe.Route.RAID, 1);
        check("an even split is Industrious", dev.primordia.core.tribe.TribeCard.decide(w).orElseThrow() == dev.primordia.core.tribe.TribeCard.INDUSTRIOUS);
        w.clear();
        w.put(dev.primordia.core.tribe.RivalTribe.Route.TRIALS, 3);
        check("all trials is Friendly", dev.primordia.core.tribe.TribeCard.decide(w).orElseThrow() == dev.primordia.core.tribe.TribeCard.FRIENDLY);

        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        var h = dev.primordia.core.tribe.TribeCard.Held.NONE;
        check("nothing held pays DNA", h.paysWinDna(dev.primordia.core.tribe.RivalTribe.Route.RAID) && !h.mayUse(0));
        h = h.award(dev.primordia.core.tribe.TribeCard.AGGRESSIVE, first);
        check("awarded once per tribe", h.awarded(first) && !h.awarded(second));
        check("an earned card's route pays no DNA again", !h.paysWinDna(dev.primordia.core.tribe.RivalTribe.Route.RAID)
                && h.paysWinDna(dev.primordia.core.tribe.RivalTribe.Route.TRADE));
        check("ability once a day", h.mayUse(3) && !h.used(3).mayUse(3) && h.used(3).mayUse(4));
        h = h.award(dev.primordia.core.tribe.TribeCard.FRIENDLY, second);
        check("a new tribe's card is active, both kept", h.active().orElseThrow() == dev.primordia.core.tribe.TribeCard.FRIENDLY
                && h.earned().size() == 2 && h.awarded(second));

        check("steak 10, bread 6", TribeRules.foodValue(8, 12.8f, false) == 10 && TribeRules.foodValue(5, 6f, false) == 6);
        check("rotten flesh is worth 1", TribeRules.foodValue(4, 0.8f, true) == 1);
        check("not food is 0", TribeRules.foodValue(0, 0, false) == 0);
    }

    static void kinTalent() {
        var jobs = dev.primordia.core.tribe.RoleSkills.TALENTS;
        java.util.Map<String, Double> body = new java.util.LinkedHashMap<>();
        for (String j : jobs) body.put(j, 1.0);
        java.util.Set<String> gifts = new java.util.HashSet<>();
        boolean apart = true, bounded = true;
        for (int i = 0; i < 200; i++) {
            java.util.UUID id = new java.util.UUID(i * 7919L, i);
            String gift = dev.primordia.core.tribe.KinTalent.gift(id, jobs), flaw = dev.primordia.core.tribe.KinTalent.flaw(id, jobs);
            gifts.add(gift);
            apart &= jobs.contains(gift) && jobs.contains(flaw) && !gift.equals(flaw);
            var own = dev.primordia.core.tribe.KinTalent.apply(body, id, jobs, java.util.Map.of());
            bounded &= Math.abs(own.get(gift) - 1.15) < 1e-9 && Math.abs(own.get(flaw) - 0.90) < 1e-9
                    && own.values().stream().filter(v -> v == 1.0).count() == jobs.size() - 2;
        }
        check("every member has a gift and a different flaw", apart);
        check("a gift is +0.15, a flaw -0.10, the rest the body's", bounded);
        check("gifts spread over the jobs: " + gifts, gifts.size() == jobs.size());
        java.util.UUID one = new java.util.UUID(1, 2);
        check("a talent never changes", dev.primordia.core.tribe.KinTalent.gift(one, jobs).equals(dev.primordia.core.tribe.KinTalent.gift(one, jobs)));
        check("practice grows to +0.20 over five days", dev.primordia.core.tribe.KinTalent.practice(0) == 0
                && Math.abs(dev.primordia.core.tribe.KinTalent.practice(60_000) - 0.10) < 1e-9
                && dev.primordia.core.tribe.KinTalent.practice(10_000_000) == 0.20);
        check("practice has ranks", dev.primordia.core.tribe.KinTalent.rank(0).isEmpty() && dev.primordia.core.tribe.KinTalent.rank(60_000).equals("practised")
                && dev.primordia.core.tribe.KinTalent.rank(120_000).equals("veteran"));
        java.util.Map<String, Double> strong = new java.util.LinkedHashMap<>();
        for (String j : jobs) strong.put(j, 1.45);
        var capped = dev.primordia.core.tribe.KinTalent.apply(strong, one, jobs, java.util.Map.of(dev.primordia.core.tribe.KinTalent.gift(one, jobs), 120_000L));
        check("skills stay within 0.5 to 1.5", capped.values().stream().allMatch(v -> v >= 0.5 && v <= 1.5));
    }

    static void givenNames() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        java.util.List<String> taken = new java.util.ArrayList<>();
        for (int i = 0; i < 200; i++) {
            String n = dev.primordia.core.species.GivenNames.pick("Hobkin", i, taken);
            check("a given name is a capitalised word: " + n, !n.isBlank() && Character.isUpperCase(n.charAt(0)) && n.length() <= 24);
            taken.add(n);
            seen.add(n.toLowerCase());
        }
        check("200 members of one tribe never share a name", seen.size() == 200);
        check("the same seed gives the same name", dev.primordia.core.species.GivenNames.pick("Hobkin", 7, java.util.List.of())
                .equals(dev.primordia.core.species.GivenNames.pick("Hobkin", 7, java.util.List.of())));
        java.util.Set<String> a = new java.util.HashSet<>(), b = new java.util.HashSet<>();
        for (int i = 0; i < 60; i++) {
            a.add(dev.primordia.core.species.GivenNames.pick("Hobkin", i, java.util.List.of()).substring(0, 1));
            b.add(dev.primordia.core.species.GivenNames.pick("Zirithster", i, java.util.List.of()).substring(0, 1));
        }
        check("species differ in their sounds: " + a + " " + b, !a.equals(b));
        boolean clean = true;
        for (String species : new String[] {"Hobkin", "Zirithster", "Skyosaurus", "Murlop", "Shitake", "Fenra", "Dikdik", "Kokling"})
            for (int i = 0; i < 3000; i++) clean &= !dev.primordia.core.species.GivenNames.blocked(dev.primordia.core.species.GivenNames.pick(species, i, java.util.List.of()));
        check("no name holds a blocked sound", clean);
        check("the blocklist catches a rude word", dev.primordia.core.species.GivenNames.blocked("Shitar") && !dev.primordia.core.species.GivenNames.blocked("Miro"));
        check("one species has thousands of names", dev.primordia.core.species.GivenNames.perSpecies() == 3000);
    }

    static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    /** The tracker walks a finished creature to a founded tribe, one visible step at a time. */
    static void foundingSteps() {
        var none = new dev.primordia.core.progress.FoundingGoals.Prep(true, 0, 0, 0, false, false, false, 500, 0);
        var g = dev.primordia.core.progress.FoundingGoals.goals(none);
        check("nothing gathered: the materials first " + g, g.size() == 3 && g.get(0).text().contains("stripped logs") && g.get(0).need() == 3);
        var gathered = new dev.primordia.core.progress.FoundingGoals.Prep(true, 3, 2, 2, true, false, false, 500, 0);
        check("all gathered: craft", dev.primordia.core.progress.FoundingGoals.goals(gathered).get(0).text().equals("Craft a Totem"));
        var holding = new dev.primordia.core.progress.FoundingGoals.Prep(true, 0, 0, 0, false, true, false, 500, 0);
        check("holding a Totem: place it", dev.primordia.core.progress.FoundingGoals.goals(holding).get(0).text().startsWith("Place the Totem"));
        var placed = new dev.primordia.core.progress.FoundingGoals.Prep(true, 0, 0, 0, false, false, true, 120, 2);
        var gp = dev.primordia.core.progress.FoundingGoals.goals(placed);
        check("placed: use it, save DNA, last edit " + gp, gp.get(0).text().startsWith("Use your Totem") && gp.get(1).need() == TribeRules.FOUNDING_DNA
                && gp.get(2).text().startsWith("Last changes"));
        var noNest = new dev.primordia.core.progress.FoundingGoals.Prep(false, 3, 2, 2, true, false, false, 500, 0);
        check("no Nest: that first", dev.primordia.core.progress.FoundingGoals.goals(noNest).get(0).text().startsWith("Place a Nest"));
        var fresh = new dev.primordia.core.progress.FoundingGoals.TribeState(1, 3, 10, 18, false, true);
        var tg = dev.primordia.core.progress.FoundingGoals.tribeGoals(fresh);
        check("new tribe: kin hatching, then a hunt as food runs out today " + tg, tg.get(0).need() == TribeRules.FREE_KIN
                && tg.get(1).text().startsWith("Lead a hunt") && tg.get(1).need() == 18);
        var fed = dev.primordia.core.progress.FoundingGoals.tribeGoals(new dev.primordia.core.progress.FoundingGoals.TribeState(1, 3, 20, 18, false, true));
        check("a day's food in store: no food nag " + fed, fed.stream().noneMatch(x -> x.text().contains("food")));
        var hungry = new dev.primordia.core.progress.FoundingGoals.TribeState(4, 6, 0, 36, true, false);
        check("starving comes first", dev.primordia.core.progress.FoundingGoals.tribeGoals(hungry).get(0).text().startsWith("Feed the Totem"));
        var full = new dev.primordia.core.progress.FoundingGoals.TribeState(4, 6, 200, 36, false, false, 6, 0, 6, 0, 3, "the Mossback Tribe, about 230 blocks north-east");
        var fg = dev.primordia.core.progress.FoundingGoals.tribeGoals(full);
        check("full at 6: build a Den, then the scouted rival, then grow " + fg, fg.get(0).text().startsWith("Build a Den")
                && fg.get(1).text().equals("Win the Mossback Tribe, about 230 blocks north-east") && fg.get(2).need() == TribeRules.TOWN_MEMBERS);
        var mid = new dev.primordia.core.progress.FoundingGoals.TribeState(8, 9, 200, 54, false, false, 10, 1, 9, 1, 3, "the Mossback Tribe, about 230 blocks north-east");
        var mg = dev.primordia.core.progress.FoundingGoals.tribeGoals(mid);
        check("past 8: rivals and 14 members " + mg, mg.size() == 2 && mg.get(0).have() == 1 && mg.get(0).need() == 3
                && mg.get(1).need() == TribeRules.TOWN_MEMBERS);
        var latched = new dev.primordia.core.progress.FoundingGoals.TribeState(10, 13, 200, 78, false, false, 14, 2, 14, 2, 3, "the Mossback Tribe, about 230 blocks north-east");
        var lg = dev.primordia.core.progress.FoundingGoals.tribeGoals(latched);
        check("14 latched: only the last rival is left " + lg, lg.size() == 1 && lg.get(0).text().startsWith("Win the Mossback"));
        var ready = new dev.primordia.core.progress.FoundingGoals.TribeState(10, 13, 200, 78, false, false, 14, 2, 14, 3, 3, "");
        var waiting = new dev.primordia.core.progress.FoundingGoals.TribeState(4, 6, 200, 36, false, false, 10, 1, 6, 1, 3, "");
        var wg = dev.primordia.core.progress.FoundingGoals.tribeGoals(waiting);
        check("no rival scouted: grow to 14 " + wg, wg.size() == 1 && wg.get(0).need() == TribeRules.TOWN_MEMBERS);
        var noHut = new dev.primordia.core.progress.FoundingGoals.TribeState(4, 6, 200, 36, false, false, 6, 0, 6, 0, 0, "", 0, null);
        check("no hut yet: plan the first", dev.primordia.core.progress.FoundingGoals.tribeGoals(noHut).get(0).text().startsWith("Plan your first hut"));
        var stuck = new dev.primordia.core.progress.FoundingGoals.TribeState(4, 6, 200, 36, false, false, 6, 0, 6, 0, 0, "", 1,
                new dev.primordia.core.progress.FoundingGoals.Site("Larder", 12, 60, "minecraft:oak_planks"));
        var sg = dev.primordia.core.progress.FoundingGoals.tribeGoals(stuck).get(0);
        check("builder waiting: put the block in the stores " + sg, sg.text().equals("Put oak planks in the Totem's stores for the Larder")
                && sg.have() == 12 && sg.need() == 60);
        var going = new dev.primordia.core.progress.FoundingGoals.TribeState(4, 6, 200, 36, false, false, 6, 0, 6, 0, 0, "", 1,
                new dev.primordia.core.progress.FoundingGoals.Site("Larder", 30, 60, ""));
        check("builder busy: no nag", dev.primordia.core.progress.FoundingGoals.tribeGoals(going).stream().noneMatch(x -> x.text().contains("Larder")));
        check("every role says what it does", !dev.primordia.core.sim.Roles.describe(dev.primordia.core.sim.Roles.BUILDER).isEmpty()
                && dev.primordia.core.sim.Roles.describe(dev.primordia.core.sim.Roles.GATHERER).contains("Totem"));
        check("free kin grow up within two minutes", TribeRules.FREE_KIN_GROWTH_TICKS <= 2_400);
        check("all done: ready to found a town", dev.primordia.core.progress.FoundingGoals.tribeGoals(ready).get(0).text().equals("Ready to found a town"));
        // Step 1 of the Tribe goals plan: the town pinned with progress, and rivals as concrete steps.
        var stage = dev.primordia.core.progress.FoundingGoals.stageGoal(1, 3, 9);
        check("pinned town goal " + stage, stage.text().equals("Goal: win 3 rival tribes, by music or by force (1/3)") && stage.have() == 10 && stage.need() == 17);
        check("the pinned goal shows the tribe's leaning", dev.primordia.core.progress.FoundingGoals.stageGoal(1, 3, 9, "Welcoming").text().endsWith("(1/3) · leaning Welcoming"));
        check("rivals won: the pinned goal turns to members", dev.primordia.core.progress.FoundingGoals.stageGoal(3, 3, 9).text().equals("Goal: settle 14 members at your camp to found a town (9/14)"));
        check("pinned goal caps at the target", dev.primordia.core.progress.FoundingGoals.stageGoal(5, 3, 20).have() == 17);
        java.util.function.Function<dev.primordia.core.progress.FoundingGoals.RivalStep, java.util.List<dev.primordia.core.progress.CreatureGoals.Goal>> with =
                r -> dev.primordia.core.progress.FoundingGoals.tribeGoals(new dev.primordia.core.progress.FoundingGoals.TribeState(
                        8, 9, 200, 54, false, false, 14, 1, 9, 0, 3, r.words(), 1, null, r));
        var unpicked = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe",
                "the Mossback Tribe, about 230 blocks north-east", "", 0, 0, "", ""));
        check("no route yet: the two ways " + unpicked, unpicked.get(0).text().equals("Win the Mossback Tribe, about 230 blocks north-east: play for them at their Totem, or conquer it"));
        var noFlute = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "", 0, 0, "", "", "Reed Flute", ""));
        check("an instrument they want comes first " + noFlute, noFlute.get(0).text().equals("Craft a Reed Flute: the Mossback Tribe want to hear it"));
        var trading = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "trials", 2, 10, "Drum Circle", "a place to play"));
        check("build the Drum Circle first " + trading, trading.get(0).text().equals("Build a Drum Circle: a place to play"));
        check("the one meter, by name " + trading, trading.get(1).text().equals("Win over the Mossback Tribe: play for them at their Totem")
                && trading.get(1).have() == 2 && trading.get(1).need() == 10);
        var trials = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "trials", 30, 90, "", "", "", "bring them 32 berries in one day"));
        check("what it wants, and how far it has warmed " + trials, trials.get(0).text().equals("Win over the Mossback Tribe: bring them 32 berries in one day") && trials.get(0).have() == 30);
        var wants = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "the Mossback Tribe, 90 blocks east", "", 0, 0, "", "", "", "bring them 32 berries in one day"));
        check("before it warms " + wants, wants.get(0).text().equals("Win the Mossback Tribe, 90 blocks east: bring them 32 berries in one day, or conquer it"));
        var joins = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "trials", 90, 90, "", "", "", "sing"));
        check("at 90 it offers " + joins, joins.get(0).text().equals("The Mossback Tribe offer to join: use their Totem with an empty hand"));
        var raid = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "raid", 1, 2, "", ""));
        check("raid line " + raid, raid.get(0).text().equals("Conquer the Mossback Tribe: break their Totem, beat their chief"));
    }

    static void party() {
        var k = dev.primordia.core.tribe.PartyRules.Kind.GATHER;
        check("party line", dev.primordia.core.tribe.PartyRules.announce(3, k).equals("3 members: gather here")
                && dev.primordia.core.tribe.PartyRules.announce(1, dev.primordia.core.tribe.PartyRules.Kind.ATTACK).equals("1 member: attack"));
        check("gathering lasts longest", dev.primordia.core.tribe.PartyRules.ticks(k) > dev.primordia.core.tribe.PartyRules.ticks(dev.primordia.core.tribe.PartyRules.Kind.STEAL));
    }

    static void nights() {
        check("small tribes are left alone", dev.primordia.core.tribe.NightRules.prowlers(2, 0, 0) == 0);
        check("a lucky night is quiet", dev.primordia.core.tribe.NightRules.prowlers(10, 0, 99) == 0);
        check("ten members draw three", dev.primordia.core.tribe.NightRules.prowlers(10, 0, 0) == 3);
        check("each fire keeps one off", dev.primordia.core.tribe.NightRules.prowlers(10, 2, 0) == 1);
        check("enough fires hold them all", dev.primordia.core.tribe.NightRules.firesHeld(10, 3, 0)
                && !dev.primordia.core.tribe.NightRules.firesHeld(10, 3, 99));
        check("never more than the cap", dev.primordia.core.tribe.NightRules.prowlers(40, 0, 0) == dev.primordia.core.tribe.NightRules.MAX_PROWLERS);
        check("tracker asks for fires until there are enough", dev.primordia.core.tribe.NightRules.fireGoal(6, 0).startsWith("Light 2 campfires")
                && dev.primordia.core.tribe.NightRules.fireGoal(6, 2) == null && dev.primordia.core.tribe.NightRules.fireGoal(2, 0) == null);
    }

    static void ritual() {
        check("a feast is two food a member", dev.primordia.core.tribe.RitualRules.feast(6) == 12);
        check("once a day, with food", dev.primordia.core.tribe.RitualRules.canHold(5, 4, 12, 6) && !dev.primordia.core.tribe.RitualRules.canHold(5, 5, 99, 6)
                && !dev.primordia.core.tribe.RitualRules.canHold(5, 4, 11, 6));
        check("the ritual keeps a prowler off", dev.primordia.core.tribe.RitualRules.warded(3, true) == 2
                && dev.primordia.core.tribe.RitualRules.warded(3, false) == 3 && dev.primordia.core.tribe.RitualRules.warded(0, true) == 0);
        check("the tracker asks only during the gathering", dev.primordia.core.tribe.RitualRules.goal(false, true) != null
                && dev.primordia.core.tribe.RitualRules.goal(true, true) == null && dev.primordia.core.tribe.RitualRules.goal(false, false) == null);
    }

    /** The apexes' own moves (ApexMove): one for each way an apex can end, one ready at a time. */
    private static void apexMoves() {
        for (ApexMove m : ApexMove.values()) {
            check("a move of a land that has an apex: " + m, m.land.equals("NETHER") || java.util.Arrays.stream(dev.primordia.core.crown.Crown.Land.values()).anyMatch(l -> l.name().equals(m.land)));
            check("each land has one of each kind: " + m, ApexMove.of(m.land, m.helpful) == m && ApexMove.of(m.land, !m.helpful) != null && ApexMove.of(m.land, !m.helpful) != m);
        }
        for (var l : dev.primordia.core.crown.Crown.Land.values()) check("every land's apex teaches both ways: " + l, ApexMove.of(l.name(), true) != null && ApexMove.of(l.name(), false) != null);
        check("a land nobody knows teaches none", ApexMove.of("MOON", true) == null);
        var all = ApexMove.earned(Set.of("SWAMP", "MOON"), Set.of("COAST"));
        check("those won, by how each ended", all.equals(List.of(ApexMove.LONG_TONGUE, ApexMove.SHELL)));
        check("the one chosen is ready, else the first", ApexMove.ready(all, "COAST") == ApexMove.SHELL && ApexMove.ready(all, "") == ApexMove.LONG_TONGUE
                && ApexMove.ready(all, "HILLS") == ApexMove.LONG_TONGUE && ApexMove.ready(List.of(), "COAST") == null);
        check("a fighting move rests less than a helpful one, and half as long again as one in an arena", ApexMove.ROLL.rests() < ApexMove.SLATES.rests() && ApexMove.ROLL.rests(true) == ApexMove.SLATES.rests() * 3 / 2);
        check("steers the short way round, and no faster than it may", Math.abs(ApexMove.steer(170, -170, 5) - 175) < 1e-9 && Math.abs(ApexMove.steer(10, 12, 5) - 12) < 1e-9 && Math.abs(ApexMove.steer(0, -90, 7) + 7) < 1e-9);
        check("a furrow meets what is in its way as it gets there", ApexMove.ripped(0, 0, 5.5, 0.4, 5, 6) && !ApexMove.ripped(0, 0, 5.5, 0.4, 2, 3) && !ApexMove.ripped(0, 3, 5.5, 0.4, 5, 6) && ApexMove.ripped(90, -5.5, 0, 0.4, 5, 6));
        check("and throws it to the side it stands on", ApexMove.aside(0, 1, 5) == 1 && ApexMove.aside(0, -1, 5) == -1);
        check("a fighting move is worth several plain blows, never less than its least, and an apex takes only that",
                ApexMove.blow(ApexMove.FURROW_DAMAGE, ApexMove.FURROW_TIMES, 12, false) == 48 && ApexMove.blow(ApexMove.FURROW_DAMAGE, ApexMove.FURROW_TIMES, 1, false) == ApexMove.FURROW_DAMAGE
                        && ApexMove.blow(ApexMove.FURROW_DAMAGE, ApexMove.FURROW_TIMES, 12, true) == ApexMove.FURROW_DAMAGE);
        check("Sting is the heaviest of them, and heavier still on the great", ApexMove.STING_TIMES >= 1.5 * ApexMove.DROP_TIMES && ApexMove.STING_GREAT_TIMES > ApexMove.STING_TIMES);
        check("fighting moves come back sooner than they did, and in an arena as slowly as before",
                ApexMove.FURROW.rests(false) == ApexMove.FIGHTING_WAIT && ApexMove.FIGHTING_WAIT <= 45 * 20 && ApexMove.FURROW.rests(true) == 90 * 20 && ApexMove.RAM.rests(true) == ApexMove.HELPFUL_WAIT);
        check("a swing takes what is in front, by its nearest side", ApexMove.swept(0, 0, 5, 0.4, 0.3, 5, 170) && !ApexMove.swept(0, 0, 6, 0.4, 0.3, 5, 170) && !ApexMove.swept(0, 0, -3, 0.4, 0.3, 5, 170)
                && ApexMove.swept(90, -4, 0, 0.4, 0.3, 5, 20) && ApexMove.swept(0, 0.2, -0.2, 0.4, 0.3, 5, 10));
        boolean gentle = true;
        for (double rise : new double[] {-6, 0.5, 3, 9}) for (double on = 1; on < 20; on++) gentle &= Math.abs(ApexMove.snowTop(0.5, rise, on / 20) - ApexMove.snowTop(0.5, rise, (on - 1) / 20)) <= 1;
        check("a ramp climbs by half blocks, from where they stand to where it goes", gentle && ApexMove.snowTop(0, 4, 0) == 0 && ApexMove.snowTop(0.5, 4, 1) == 9);
        check("to the right is more", Math.abs(ApexMove.bearing(0, -1, 0) - 90) < 1e-9 && Math.abs(ApexMove.bearing(170, 0, -1) - 10) < 1e-9);
        check("the same ore in another stone", ApexMove.ore("minecraft:deepslate_iron_ore").equals(ApexMove.ore("minecraft:iron_ore")) && !ApexMove.ore("minecraft:gold_ore").equals(ApexMove.ore("minecraft:iron_ore")));
    }

    /** The chief's two powers (ChiefPower): one from the Tide Pool diet, one from the Creature path, once a day each. */
    private static void chiefPowers() {
        var none = Optional.<dev.primordia.core.lineage.LineageRules.Mark>empty();
        check("a Tide Pool mark gives its power whatever the body eats now",
                ChiefPower.diet(Optional.of(dev.primordia.core.lineage.LineageRules.Mark.GRAZER), Diet.CARNIVORE) == ChiefPower.RIPENING_RAIN
                && ChiefPower.diet(Optional.of(dev.primordia.core.lineage.LineageRules.Mark.FORAGER), Diet.CARNIVORE) == ChiefPower.SEAS_BOUNTY
                && ChiefPower.diet(Optional.of(dev.primordia.core.lineage.LineageRules.Mark.STALKER), Diet.HERBIVORE) == ChiefPower.PIT_SNARE);
        for (var mark : List.of(none, Optional.of(dev.primordia.core.lineage.LineageRules.Mark.LANDBORN)))
            check("hatched on land or unmarked: by the body", ChiefPower.diet(mark, Diet.HERBIVORE) == ChiefPower.RIPENING_RAIN
                    && ChiefPower.diet(mark, Diet.CARNIVORE) == ChiefPower.PIT_SNARE && ChiefPower.diet(mark, Diet.OMNIVORE) == ChiefPower.SEAS_BOUNTY
                    && ChiefPower.diet(mark, Diet.NONE) == ChiefPower.SEAS_BOUNTY);
        check("a power for each path, and none is Adaptive", ChiefPower.path(Style.KINDRED) == ChiefPower.SKY_BLOSSOMS
                && ChiefPower.path(Style.HUNTER) == ChiefPower.EMBER_POTS && ChiefPower.path(Style.ADAPTIVE) == ChiefPower.WILD_KIN
                && ChiefPower.path(Style.NONE) == ChiefPower.WILD_KIN);
        var used = ChiefPower.Used.NEVER.used(ChiefPower.Kind.DIET, 4);
        check("each once a day, one apart from the other", ChiefPower.Used.NEVER.mayUse(ChiefPower.Kind.DIET, 0)
                && !used.mayUse(ChiefPower.Kind.DIET, 4) && used.mayUse(ChiefPower.Kind.PATH, 4) && used.mayUse(ChiefPower.Kind.DIET, 5));
        check("three days of Ember Pots fell a rival's Totem", 3 * ChiefPower.EMBER_TOTEM == dev.primordia.core.tribe.TribeCombatRules.CHOP_HP);
        try {
            String lang = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
            for (ChiefPower p : ChiefPower.values())
                check(p.id() + " has its words and icon", lang.contains("\"primordia.ui.chief_power." + p.id() + "\"") && lang.contains("\"primordia.ui.chief_power." + p.id() + ".effect\"")
                        && lang.contains("\"primordia.msg.tribe.chief_powers." + p.id() + "\"") && ChiefPower.byId(p.id()).orElseThrow() == p
                        && java.nio.file.Files.exists(java.nio.file.Path.of("src/main/resources/assets/primordia/textures/gui/sprites/tidepool/wheel_" + p.id() + ".png")));
        } catch (java.io.IOException e) {
            check("lang readable", false);
        }
    }

    /** Where the Totem's screen looks from, and where people stand in it. */
    /** The two mats at the sizes of window there are, a phone's among them: all of it in the picture, and the crates apart in their order. */
    static void swapShots() {
        double[] middle = {0.5, 64, 0.5}, dir = {0, 1};
        for (int[] window : new int[][]{{320, 180}, {427, 240}, {480, 216}, {640, 360}, {960, 540}, {860, 360}}) for (double lift : new double[]{0, 2, 4.5}) {
            double aspect = (double) window[0] / window[1];
            int fits = dev.primordia.core.tribe.SwapShots.fits(window[0]);
            var shot = dev.primordia.core.tribe.SwapShots.shot(middle, dir, fits, aspect, lift);
            String at = window[0] + "x" + window[1] + " from " + lift + " higher: ";
            double last = -1;
            for (int i = 0; i < dev.primordia.core.tribe.SwapShots.THEIRS + fits; i++) {
                boolean mine = i >= dev.primordia.core.tribe.SwapShots.THEIRS;
                double[] c = dev.primordia.core.tribe.SwapShots.crate(mine, mine ? i - dev.primordia.core.tribe.SwapShots.THEIRS : i, fits);
                double[] spot = dev.primordia.core.tribe.CampShots.spot(middle, dir, c[0], c[1]), on = dev.primordia.core.tribe.CampShots.seen(shot, spot, aspect);
                check("swap: " + at + "crate " + i + " is in the picture, over the words, right of the one before " + java.util.Arrays.toString(on),
                        on[0] > last + 20.0 / window[0] && on[0] < 0.99 && on[1] > 0.2 && on[1] < 0.85);
                last = on[0];
            }
            for (double[] who : new double[][]{dev.primordia.core.tribe.SwapShots.chief(fits), dev.primordia.core.tribe.SwapShots.player(fits), dev.primordia.core.tribe.SwapShots.trader(fits)}) {
                double[] head = dev.primordia.core.tribe.CampShots.spot(middle, dir, who[0], who[1]);
                head[1] += dev.primordia.core.tribe.SwapShots.PLAYER;
                double[] on = dev.primordia.core.tribe.CampShots.seen(shot, head, aspect);
                check("swap: " + at + "everybody's head is in the picture " + java.util.Arrays.toString(on), on[0] > 0 && on[0] < 1 && on[1] > 0 && on[1] < 1);
            }
        }
    }

    static void campShots() {
        double[] totem = {0.5, 64, 0.5}, fire = {0.5, 64, 4.5}, dir = dev.primordia.core.tribe.CampShots.dir(0.5, 0.5, 0.5, 4.5, 90);
        check("camp view: it looks from the fire's side", Math.abs(dir[0]) < 1e-9 && Math.abs(dir[1] - 1) < 1e-9);
        double[] alone = dev.primordia.core.tribe.CampShots.dir(0, 0, 0, 0, 180); // looking north at the Totem, so standing south of it
        check("camp view: with no fire, from where the player stands", Math.abs(alone[0]) < 1e-9 && Math.abs(alone[1] - 1) < 1e-9);
        double[] quarter = dev.primordia.core.tribe.CampShots.turned(dir, 2);
        check("camp view: two eighths are a quarter turn", Math.abs(quarter[0] + 1) < 1e-9 && Math.abs(quarter[1]) < 1e-9);
        for (var page : dev.primordia.core.tribe.CampShots.Page.values()) for (double size : new double[]{0.5, 1.5, 4}) {
            var s = dev.primordia.core.tribe.CampShots.shot(page, totem, fire, dir, size, 12);
            check("camp view: " + page + " stands on the viewer's side, over the ground", s.eye()[2] > s.at()[2] && s.eye()[1] > 64.5 && s.eye()[1] > s.at()[1]);
        }
        var low = dev.primordia.core.tribe.CampShots.shot(dev.primordia.core.tribe.CampShots.Page.KIN, totem, fire, dir, 1, 9);
        var high = dev.primordia.core.tribe.CampShots.lifted(low, 2.6);
        check("camp view: a lifted view looks at the same place from higher up", Math.abs(high.eye()[1] - low.eye()[1] - 2.6) < 1e-9 && high.at() == low.at() && high.eye()[2] == low.eye()[2]);
        check("camp view: the plain view is first, the furthest from it last", dev.primordia.core.tribe.CampShots.trouble(0, 0, 0) == 0
                && dev.primordia.core.tribe.CampShots.trouble(-1, 0, 0) < dev.primordia.core.tribe.CampShots.trouble(4, 4.2, 7) && dev.primordia.core.tribe.CampShots.trouble(4, 4.2, 7) < 1);
        var rows = dev.primordia.core.tribe.CampShots.rows(fire, dir, 10, 1.2);
        check("camp view: ten kin stand in rows of six and four, behind the fire", rows.size() == 10 && rows.stream().allMatch(r -> r[2] < fire[2]) && rows.get(9)[2] < rows.get(0)[2]);
        double least = Double.MAX_VALUE;
        for (int i = 0; i < 10; i++) for (int j = 0; j < i; j++) least = Math.min(least, Math.hypot(rows.get(i)[0] - rows.get(j)[0], rows.get(i)[2] - rows.get(j)[2]));
        check("camp view: nobody stands in another", least > 1.2);
        check("camp view: no more stand there than two rows hold", dev.primordia.core.tribe.CampShots.rows(fire, dir, 40, 1).size() == 12);
        var chiefs = dev.primordia.core.tribe.CampShots.round(fire, dir, java.util.List.of(100, -100, 0));
        double[] far = chiefs.stream().mapToDouble(c -> Math.hypot(c[0] - fire[0], c[2] - fire[2])).toArray();
        check("camp view: the warmer a chief's people, the nearer your fire", far[0] < far[2] && far[2] < far[1]);
        check("camp view: a chief behind the fire looks at it", Math.abs(dev.primordia.core.tribe.CampShots.facing(new double[]{0, 0, 0}, new double[]{0, 0, 5})) < 1e-9);
        // Everybody is wholly in the picture and clear of the words, on level ground and on a slope, in any window.
        double[] cold = {0, 64, 0};
        for (double size : new double[]{0.8, 1.6, 3}) for (double slope : new double[]{0, 0.5, -0.5}) for (double aspect : new double[]{1.33, 1.54, 2.4}) for (int turn : new int[]{0, 3, 6}) {
            double[] way = dev.primordia.core.tribe.CampShots.turned(dir, turn);
            var ring = dev.primordia.core.tribe.CampShots.round(cold, way, java.util.List.of(-90, -60, -60, -95, 40), dev.primordia.core.tribe.CampShots.spread(size));
            List<double[]> all = new ArrayList<>();
            for (double[] q : ring) for (double x : new double[]{-size / 2, size / 2}) for (double z : new double[]{-size / 2, size / 2}) for (double y : new double[]{0, size})
                all.add(new double[]{q[0] + x, 64 + slope * q[0] + y, q[2] + z});
            for (List<double[]> who : List.of(all, all.subList(32, 40))) for (double down : new double[]{10, 26, 52}) {
                var whole = dev.primordia.core.tribe.CampShots.whole(who, way, down, 55, aspect, 0.12, 0.2);
                double[] most = {1, 1, 0, 0};
                for (double[] q : who) {
                    double[] on = dev.primordia.core.tribe.CampShots.seen(whole, q, aspect);
                    if (on == null) on = new double[]{-9, 9};
                    most = new double[]{Math.min(most[0], on[0]), Math.min(most[1], on[1]), Math.max(most[2], on[0]), Math.max(most[3], on[1])};
                }
                check("rivals: all of them are in the picture, " + java.util.Arrays.toString(most), most[0] > 0 && most[2] < 1 && most[1] > 0.119 && most[3] < 0.801);
                check("rivals: and as near as that allows", most[2] - most[0] > 0.9 || most[3] - most[1] > 0.6 || who.size() == 8);
            }
        }
        double[] eye = {0, 66, 10}, seen = {0, 65, 0};
        check("camp view: a big body right before the viewer, or off to the side, is in the way", dev.primordia.core.tribe.CampShots.inTheWay(eye, seen, 50, new double[]{0, 65, 6}, 1.5)
                && dev.primordia.core.tribe.CampShots.inTheWay(eye, seen, 50, new double[]{2.5, 65, 7}, 1.5) && dev.primordia.core.tribe.CampShots.inTheWay(eye, seen, 50, new double[]{0, 66, 10.5}, 0.5));
        check("camp view: what is looked at isn't, nor what is small, behind it or behind the viewer", !dev.primordia.core.tribe.CampShots.inTheWay(eye, seen, 50, new double[]{0.5, 65, 0.5}, 4)
                && !dev.primordia.core.tribe.CampShots.inTheWay(eye, seen, 50, new double[]{0, 65, 5}, 0.4) && !dev.primordia.core.tribe.CampShots.inTheWay(eye, seen, 50, new double[]{0, 65, -6}, 2)
                && !dev.primordia.core.tribe.CampShots.inTheWay(eye, seen, 50, new double[]{0, 66, 14}, 2));
        // Pointing at the ground, dragging it, and a fire's smoke.
        var from = new dev.primordia.core.tribe.CampShots.Shot(new double[]{0, 20, 15}, new double[]{0, 0, 0}, 55);
        double[] mid = dev.primordia.core.tribe.CampShots.ray(from, 0.5, 0.5, 1.6), right = dev.primordia.core.tribe.CampShots.ray(from, 0.9, 0.5, 1.6), upper = dev.primordia.core.tribe.CampShots.ray(from, 0.5, 0.1, 1.6);
        check("pointing: the middle of the screen is what is looked at", Math.abs(mid[0]) < 1e-9 && Math.abs(mid[1] + 0.8) < 1e-9 && Math.abs(mid[2] + 0.6) < 1e-9);
        check("pointing: right is right and up is further off", right[0] > 0.2 && upper[1] > mid[1] && Math.abs(upper[0]) < 1e-9 && Math.abs(Math.sqrt(right[0] * right[0] + right[1] * right[1] + right[2] * right[2]) - 1) < 1e-9);
        double[] by = dev.primordia.core.tribe.CampShots.dragged(from, 0.3, 0.4, 0.7, 0.6, 1.6);
        var gone = new dev.primordia.core.tribe.CampShots.Shot(new double[]{by[0], 20, 15 + by[1]}, new double[]{by[0], 0, by[1]}, 55);
        double[] a0 = dev.primordia.core.tribe.CampShots.ray(from, 0.3, 0.4, 1.6), b0 = dev.primordia.core.tribe.CampShots.ray(gone, 0.7, 0.6, 1.6);
        check("dragging: the ground that was taken hold of stays under the mouse", Math.abs(a0[0] / -a0[1] * 20 - (by[0] + b0[0] / -b0[1] * 20)) < 1e-6 && Math.abs(15 + a0[2] / -a0[1] * 20 - (15 + by[1] + b0[2] / -b0[1] * 20)) < 1e-6);
        double[] at = {0, 65, 0}, kinEye = {0, 66, 6};
        check("smoke: a fire between a kin and the viewer is in the way, one behind or beside them isn't", dev.primordia.core.tribe.CampShots.smoke(kinEye, at, new double[]{0.3, 65, 3}) == 1
                && dev.primordia.core.tribe.CampShots.smoke(kinEye, at, new double[]{0, 65, -3}) == 0 && dev.primordia.core.tribe.CampShots.smoke(kinEye, at, new double[]{4, 65, 3}) == 0);
        // A town: people in the street with the House behind them, and the crews from above.
        for (double size : new double[]{0.5, 1.5, 3}) {
            var street = dev.primordia.core.tribe.CampShots.street(fire, dir, size);
            check("town view: everybody in the street stands before the viewer", dev.primordia.core.tribe.CampShots.rows(fire, dir, 12, size).stream().allMatch(q -> q[2] < street.eye()[2] - 4));
            check("town view: it looks at the House's front, a little down", street.at()[2] < fire[2] && street.eye()[1] > street.at()[1]);
        }
        var near = dev.primordia.core.tribe.CampShots.over(totem, dir, 12);
        var wide = dev.primordia.core.tribe.CampShots.over(totem, dir, 25);
        check("town view: the further its Houses lie, the higher the view", wide.eye()[1] > near.eye()[1] && near.eye()[1] > totem[1] + 10);
        check("town view: a huge town isn't looked at from the clouds", dev.primordia.core.tribe.CampShots.over(totem, dir, 200).eye()[1] < totem[1] + 32);
        // Founding: everybody in the picture, nobody in another or in the Totem, and the name's beam over it all.
        for (boolean after : new boolean[]{false, true}) {
            var view = dev.primordia.core.tribe.CampShots.found(totem, dir, after);
            List<double[]> all = new ArrayList<>(dev.primordia.core.tribe.CampShots.joiners(totem, dir, 20, 1, after));
            check("founding: no more join in the picture than it holds", all.size() == dev.primordia.core.tribe.CampShots.JOINERS);
            all.add(dev.primordia.core.tribe.CampShots.chief(totem, dir, after));
            check("founding: you stand at the left, those who join at the right", all.get(all.size() - 1)[0] < totem[0] - 2 && all.subList(0, all.size() - 1).stream().allMatch(q -> q[0] > totem[0] + 2));
            all.addAll(dev.primordia.core.tribe.CampShots.eggs(totem, dir, 4, after));
            all.add(totem);
            double close = Double.MAX_VALUE;
            for (int i = 0; i < all.size(); i++) for (int j = 0; j < i; j++) close = Math.min(close, Math.hypot(all.get(i)[0] - all.get(j)[0], all.get(i)[2] - all.get(j)[2]));
            check("founding: nobody stands in another, " + close, close > 0.6);
            check("founding: all of them are before the viewer", all.stream().allMatch(q -> q[2] < view.eye()[2] - 4));
        }
        check("the name's beam: a short name leaves it at its least", dev.primordia.core.tribe.NameBeam.wide(20) == dev.primordia.core.tribe.NameBeam.LEAST && dev.primordia.core.tribe.NameBeam.dot(20) == 0.8);
        for (double text : new double[]{0, 40, 70, 90, 150, 260})
            check("the name's beam: a name of " + text + " dots fits it", text * dev.primordia.core.tribe.NameBeam.dot(text) <= dev.primordia.core.tribe.NameBeam.wide(text) - 8);
        check("the name's beam: it lies on the heads won", dev.primordia.core.tribe.NameBeam.foot(3) == dev.primordia.core.tribe.NameBeam.foot(2) + 16 && dev.primordia.core.tribe.NameBeam.foot(0) < 32);
        check("the name's beam: small heads lift it by their own height", dev.primordia.core.tribe.NameBeam.footOverSmall(5) == 16 + 30 && dev.primordia.core.tribe.NameBeam.footOverSmall(1) == 16 + 18);
        for (String pole : List.of("totem_upper_carved", "totem_upper_carved_raid")) {
            String model;
            try { model = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/models/block/" + pole + ".json")).replaceAll("\\s", ""); }
            catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
            check("the carved pole reaches the head that stands on it: " + pole, model.contains("\"from\":[2,14,2],\"to\":[14,16,14]"));
        }
    }

    /** Bodies for jobs (docs/job-bodies.md). */
    static void jobBodies() {
        var F = JobBodies.Plan.FIGHTER;
        var W = JobBodies.Plan.WORKER;
        check("hunters and guards are fighters, the rest workers, the idle neither", JobBodies.Plan.of("hunter").equals(Optional.of(F)) && JobBodies.Plan.of("guard").equals(Optional.of(F))
                && JobBodies.Plan.of("gatherer").equals(Optional.of(W)) && JobBodies.Plan.of("idle").isEmpty() && JobBodies.Plan.of("").isEmpty());
        UUID id = new UUID(4, 4);
        var chief = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(id);
        var design = dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(new UUID(5, 5));
        var bodies = JobBodies.NONE.with(F, design);
        check("without a design the chief's body is the job's", bodies.body(Optional.of(W), chief) == chief && bodies.body(Optional.empty(), chief) == chief && JobBodies.NONE.draft(F, chief).dnaSpent() == 0);
        check("a design is of the tribe's line", JobBodies.alike(bodies.body(Optional.of(F), chief), design) && bodies.body(Optional.of(F), chief).id().equals(chief.id()));
        dev.primordia.core.part.PartLookup none = x -> Optional.empty();
        check("a body changes a step at a time over a day", BodyMorph.step(0) == 0 && BodyMorph.step(BodyMorph.DAY / 2) == BodyMorph.STEPS / 2 && BodyMorph.step(BodyMorph.DAY * 9) == BodyMorph.STEPS);
        check("and ends as the design", JobBodies.alike(BodyMorph.at(chief, design, BodyMorph.STEPS, none), design) && JobBodies.alike(BodyMorph.at(chief, design, 0, none), chief));
        check("all of the old training comes back", TrainingRefund.dna(0, Map.of()) == 0 && TrainingRefund.dna(2, Map.of("hunter", 2, "builder", 1)) == 640
                && TrainingRefund.dna(5, Map.of("guard", 3)) == 2450 + 480 && TrainingRefund.dna(99, Map.of("guard", 99)) == 2930);
        check("what a job brings in fills up with skill", JobPile.count(true, 0.5) == 1 && JobPile.count(true, 1) == 3 && JobPile.count(true, 1.5) == 5 && JobPile.count(false, 1.5) == 0);
        check("the pile grows with every job", JobPile.pile(W, j -> 1).isEmpty() && JobPile.pile(W, j -> 3).size() == 8 && JobPile.pile(W, j -> 5).size() == JobPile.PILE && JobPile.pile(F, j -> j.equals("guard") ? 2 : 0).size() == 1);
    }

    static void combat() {
        var spear = java.util.Optional.of(dev.primordia.core.tribe.Weapon.SPEAR);
        check("a skilled hunter with a spear in the hand hits 30% harder",
                Math.abs(dev.primordia.core.tribe.TribeCombatRules.attackDelta("hunter", 1.5, spear) - 0.30) < 1e-9);
        check("an unskilled guard hits 25% softer", Math.abs(dev.primordia.core.tribe.TribeCombatRules.attackDelta("guard", 0.5, java.util.Optional.empty()) + 0.25) < 1e-9);
        check("gatherers get no skill bonus, only a weapon's",
                dev.primordia.core.tribe.TribeCombatRules.attackDelta("gatherer", 1.5, java.util.Optional.empty()) == 0
                        && Math.abs(dev.primordia.core.tribe.TribeCombatRules.attackDelta("gatherer", 1.5, spear) - 0.05) < 1e-9);
        check("the shield gives guards armour only", dev.primordia.core.tribe.TribeCombatRules.armour("guard", true) == 4
                && dev.primordia.core.tribe.TribeCombatRules.armour("guard", false) == 0 && dev.primordia.core.tribe.TribeCombatRules.armour("hunter", true) == 0);
        Tribe t = fresh(0);
        UUID guard = UUID.randomUUID(), comp = UUID.randomUUID(), older = UUID.randomUUID(), younger = UUID.randomUUID();
        t = t.join(guard, TribeMember.Kind.KIN, 14).join(comp, TribeMember.Kind.COMPANION, 14).join(older, TribeMember.Kind.KIN, 14)
                .join(younger, TribeMember.Kind.KIN, 14).withRole(guard, "guard").withRole(older, "gatherer").withRole(younger, "builder");
        check("a Den alone gives no healer now", dev.primordia.core.tribe.TribeCombatRules.healers(withDens(t, 1)).isEmpty());
        check("the healers are the members in the Healer job",
                dev.primordia.core.tribe.TribeCombatRules.healers(t.withRole(younger, "healer")).equals(java.util.List.of(younger)));
    }

    /** What kin wear: it survives the network, stands out on any hide, grows with practice, and every piece of it has its art. */
    static void kinDress() {
        boolean same = true, seen = true;
        for (var j : dev.primordia.core.look.Dress.Job.values())
            if (j.compareTo(dev.primordia.core.look.Dress.Job.LORD) < 0) for (int skill = 0; skill <= 3; skill++) {
                var d = dev.primordia.core.look.Dress.unpack(dev.primordia.core.look.Dress.pack(j, skill, skill == 2, 0xF9801D), 0x5E7C16);
                same &= j == dev.primordia.core.look.Dress.Job.NONE ? !d.on() : d.job() == j && d.skill() == skill && d.war() == (skill == 2) && Math.abs((d.cloth() >> 16) - 0xF9) < 8;
            }
        check("a dress is the same after the network", same);
        for (int hide : new int[]{0xFFFFFF, 0x000000, 0x5E7C16, 0xB02E26, 0xF9D02A, 0x808080, 0x3C44AA})
            for (int tribe : new int[]{hide, 0x808080, 0x169C9C}) seen &= apart(hide, dev.primordia.core.look.Dress.of(dev.primordia.core.look.Dress.Job.HUNTER, 1, false, tribe, hide).paint()) > 90;
        check("paint shows on any hide", seen);
        long day = 24_000;
        check("marks of skill come with practice", dev.primordia.core.tribe.KinTalent.marks(0) == 0 && dev.primordia.core.tribe.KinTalent.marks(day) == 1
                && dev.primordia.core.tribe.KinTalent.marks(3 * day) == 2 && dev.primordia.core.tribe.KinTalent.marks(5 * day) == 3);
        check("the page says how long until the next mark", dev.primordia.core.tribe.KinTalent.daysToMark(0, 0) == 1 && dev.primordia.core.tribe.KinTalent.daysToMark(day, 1) == 2
                && dev.primordia.core.tribe.KinTalent.daysToMark(3 * day, 2) == 2 && dev.primordia.core.tribe.KinTalent.daysToMark(5 * day, 3) == 0);
        kinCloseUp();
        kinStories();
        kinFaces();
        cloaks();
        check("a job nobody sewed clothes for is dressed plainly", dev.primordia.core.look.Dress.Job.of("musician") == dev.primordia.core.look.Dress.Job.PLAIN);
        String bare = "";
        var parts = dev.primordia.core.look.TroopParts.with(RealParts.PARTS);
        for (String id : dev.primordia.core.look.KinWear.ids()) if (parts.get(id).isEmpty()) bare += id + " ";
        check("every worn piece is a part" + (bare.isEmpty() ? "" : ": not " + bare), bare.isEmpty());
        var g = RealParts.species(51, 4, 0);
        var look = dev.primordia.core.look.KinWear.dressed(g, dev.primordia.core.look.Dress.of(dev.primordia.core.look.Dress.Job.GUARD, 3, true, 0x169C9C, g.paint().base()));
        check("dressing leaves the body's own parts first, and the genome alone", look.genome().parts().subList(0, g.parts().size()).equals(g.parts()) && look.genome().parts().size() > g.parts().size());
    }

    /** A lord's cloak on every kind of body: whole, off the ground, no higher than the back, and simpler and still far away. */
    private static void cloaks() {
        var parts = dev.primordia.core.look.TroopParts.with(RealParts.PARTS);
        String off = "";
        for (int row = 0; row < 5; row++) for (int i = 0; i < 2; i++) {
            var g = dev.primordia.core.look.TroopLook.lord(RealParts.species(3 + i, row, i), RealParts.PARTS);
            var on = dev.primordia.core.look.KinWear.dressed(g, dev.primordia.core.look.Dress.of(dev.primordia.core.look.Dress.Job.RULER, 0, false, 0x3C6FB5, g.paint().base()));
            var rig = new dev.primordia.core.anim.CreatureRig(on.genome(), parts);
            var look = dev.primordia.core.look.CreatureLook.build(on.genome(), parts, rig, RealParts.art(), on.body());
            var rest = new dev.primordia.core.anim.CreatureRig.Motion(0, 0, 0, 0);
            var walk = new dev.primordia.core.anim.CreatureRig.Motion(0.3, 5, 0, 1);
            var stands = rig.pose(rest, dev.primordia.core.anim.CreatureRig.FLAT);
            var body = look.mesh(parts, rig, stands, rest, 0, dev.primordia.core.look.FaceInput.NONE).boxes();
            var cloak = dev.primordia.core.anim.Cloak.cut(stands, body.subList(0, look.bodyBoxes()), body, 1.2);
            double top = body.stream().flatMapToDouble(b -> java.util.stream.IntStream.range(0, 8).mapToDouble(k -> b.corner(k).y())).max().orElse(0);
            var pose = rig.pose(walk, dev.primordia.core.anim.CreatureRig.FLAT);
            var near = cloak.cloth(pose, walk, 1.2, false);
            var far = cloak.cloth(pose, walk, 1.2, true);
            boolean fine = near.size() == 108 && far.size() == 22 && far.stream().map(b -> List.of(b.corners())).toList().equals(cloak.cloth(pose, new dev.primordia.core.anim.CreatureRig.Motion(0.3, 9, 0, 1), 1.2, true).stream().map(b -> List.of(b.corners())).toList());
            for (var all : List.of(near, far)) for (var b : all) for (var at : b.corners()) fine &= at.y() > -0.05 && at.y() < top + 0.3; // NaN is neither
            // Closed: only the neck and the hem, the ends of the cloth, are edges that no two pieces share.
            var edges = new java.util.HashMap<java.util.Set<dev.primordia.core.anim.Vec3>, Integer>();
            for (var b : near) for (int k = 0; k < 4; k++) edges.merge(java.util.Set.of(b.corners()[k], b.corners()[(k + 1) % 4]), 1, Integer::sum);
            // 8 along the neck, the two front edges of the hanging strips, and the hem: 20 ends and the sides of the lowest pieces, which end unevenly.
            fine &= edges.values().stream().filter(n -> n == 1).count() == 8 + 2 * 3 + 20 + 2 * 19 && edges.values().stream().allMatch(n -> n <= 2);
            if (!fine) off += row + ":" + i + " ";
        }
        check("a cloak fits every body" + (off.isEmpty() ? "" : ": not " + off), off.isEmpty());
        var d = dev.primordia.core.look.Dress.unpack(dev.primordia.core.look.Dress.pack(dev.primordia.core.look.Dress.Job.RULER, 0, false, 0xFFFFFF), 0);
        check("a ruler's dress comes over the network whole", d.job() == dev.primordia.core.look.Dress.Job.RULER && d.noble() && d.cloth() == 0xFFFFFF);
        var looks = new java.util.HashSet<Integer>();
        boolean whole = true, kept = true;
        for (long who = 0; who < 200; who++) {
            int look = dev.primordia.core.look.Dress.leader(who), heir = dev.primordia.core.look.Dress.heir(who + 1000, who);
            looks.add(look);
            var is = dev.primordia.core.look.Dress.unpack(dev.primordia.core.look.Dress.pack(dev.primordia.core.look.Dress.Job.LORD, 0x3C6FB5, look), 0);
            whole &= is.face() == look && is.job() == dev.primordia.core.look.Dress.Job.LORD && is.skill() == 0 && !is.war() && is.cloth() == 0x396BB5;
            int of = look - 1, own = heir - 1;
            kept &= heir > 0 && of / 7 % 4 == own / 7 % 4 && of / 112 % 4 == own / 112 % 4;
        }
        check("lords look different: " + looks.size() + " of 200", looks.size() > 180);
        check("who a lord is comes over the network whole", whole);
        check("an heir has the hide and the back of who came before, and is no copy", kept && dev.primordia.core.look.Dress.heir(5, 4) != dev.primordia.core.look.Dress.leader(4));
        boolean regents = dev.primordia.core.look.KinWear.REGENTS.equals(java.util.Arrays.stream(dev.primordia.core.voyage.headquarters.HqKind.values()).map(k -> k.trait).toList());
        for (int k = 0; k < 8; k++) for (int hide : new int[]{0x202020, 0xF0F0F0, 0x9A3FB0}) {
            int cloth = dev.primordia.core.look.Dress.regentCloth(k, hide);
            var is = dev.primordia.core.look.Dress.unpack(dev.primordia.core.look.Dress.regent(k, cloth, 77L * k + 5), hide);
            regents &= is.job() == dev.primordia.core.look.Dress.Job.REGENT && is.noble() && is.skill() == k && is.face() > 0 && apart(is.cloth(), hide) > 40
                    && java.nio.file.Files.isDirectory(java.nio.file.Path.of("src/main/resources/assets/primordia/parts/kin_ruler_" + dev.primordia.core.look.KinWear.REGENTS.get(k)));
        }
        check("who leads an empire is dressed as its kind", regents);
        check("a cloak hides what is carried", dev.primordia.core.look.KinWear.wears(dev.primordia.core.look.Dress.Job.RULER, "tribe_chief_staff"));
    }

    private static int apart(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255));
    }

    /** The view of one kin has it whole, to the right of the middle, at any size. */
    private static void kinCloseUp() {
        boolean right = true, whole = true;
        for (double size : new double[]{0.7, 1.2, 2, 4}) for (int turn = 0; turn < 8; turn++) {
            double[] feet = {5, 64, -3}, dir = dev.primordia.core.tribe.CampShots.turned(new double[]{0, 1}, turn);
            var s = dev.primordia.core.tribe.CampShots.close(feet, dir, size);
            double dx = feet[0] - s.eye()[0], dz = feet[2] - s.eye()[2], out = -(dx * dir[0] + dz * dir[1]), side = dx * dir[1] - dz * dir[0];
            double wide = Math.tan(Math.toRadians(s.fov() / 2)) * out * 16 / 9;
            right &= side > 0 && side < wide * 0.6;
            whole &= size < 2 * Math.tan(Math.toRadians(s.fov() / 2)) * out;
        }
        check("one kin stands right of the words", right);
        check("and is seen whole", whole);
    }

    /** A story holds three deeds: the greatest, in the order they were done. */
    private static void kinStories() {
        var hatched = new dev.primordia.core.tribe.KinStory.Deed(dev.primordia.core.tribe.KinStory.Kind.valueOf("HATCHED"), "", 1);
        var chief = new dev.primordia.core.tribe.KinStory.Deed(dev.primordia.core.tribe.KinStory.Kind.valueOf("BEAT_CHIEF"), "Ashra", 4);
        var raider = new dev.primordia.core.tribe.KinStory.Deed(dev.primordia.core.tribe.KinStory.Kind.valueOf("BEAT_RAIDER"), "Ashra", 5);
        var other = new dev.primordia.core.tribe.KinStory.Deed(dev.primordia.core.tribe.KinStory.Kind.valueOf("BEAT_RAIDER"), "Orun", 6);
        var thief = new dev.primordia.core.tribe.KinStory.Deed(dev.primordia.core.tribe.KinStory.Kind.valueOf("CAUGHT_THIEF"), "Orun", 7);
        var story = dev.primordia.core.tribe.KinStory.NONE.with(hatched).with(chief).with(raider);
        check("the first three deeds are told in order", story.deeds().equals(java.util.List.of(hatched, chief, raider)));
        check("a greater deed takes the place of the least", story.with(other).deeds().equals(java.util.List.of(chief, raider, other)));
        check("a lesser deed doesn't push out a greater", story.with(other).with(thief).equals(story.with(other)));
        check("the same deed isn't told twice", story.with(new dev.primordia.core.tribe.KinStory.Deed(raider.kind(), "Ashra", 9)) == story);
        var id = new java.util.UUID(3, 4);
        var book = dev.primordia.core.tribe.KinStory.Book.EMPTY.add(id, chief);
        check("a story is found by its creature and can be forgotten", book.of(id).deeds().size() == 1 && book.of(new java.util.UUID(3, 5)).deeds().isEmpty()
                && book.without(id).stories().isEmpty() && book.add(id, chief) == book);
    }

    /** Kin of one body have faces of their own, which never change, and are all close to one size. */
    private static void kinFaces() {
        var faces = new java.util.HashSet<Integer>();
        boolean near = true, same = true;
        var plain = dev.primordia.core.look.Dress.of(dev.primordia.core.look.Dress.Job.PLAIN, 0, false, 0x169C9C, 0x5E7C16);
        for (int i = 0; i < 40; i++) {
            var id = new java.util.UUID(i * 7919L, i * 104729L);
            int f = dev.primordia.core.look.Dress.face(id);
            faces.add(f);
            same &= f == dev.primordia.core.look.Dress.face(id);
            double size = plain.with(f).size();
            near &= size >= 0.9 && size <= 1.1;
        }
        check("forty kin have many faces: " + faces.size(), faces.size() >= 30);
        check("a face never changes", same);
        check("nobody is much larger or smaller for it", near);
    }
}
