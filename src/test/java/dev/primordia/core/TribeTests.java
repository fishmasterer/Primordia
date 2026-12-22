package dev.primordia.core;

import dev.primordia.core.claim.ChunkRef;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.progress.StageGoals.Style;
import dev.primordia.core.tribe.ChiefCopy;
import dev.primordia.core.tribe.Founding;
import dev.primordia.core.tribe.Founding.Refusal;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;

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
        combat();
        party();
        nights();
        ritual();
        System.out.println("Tribe tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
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
                        && dev.primordia.core.tribe.TribeRivalryRules.cardNote(30, false, false, false, false, false).equals("Friends at 70"));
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
        return new Founding.Site(done, leads, false, nest, c -> Optional.ofNullable(held.get(c)), friends::contains, homes::contains);
    }

    static void founding() {
        Map<ChunkRef, Claimant> none = new HashMap<>();
        check("ok when every rule is met", Founding.placeRefusal(site(true, false, true, none, Set.of(), Set.of()), DIM, 8, 8).isEmpty());
        check("needs the creature stage done", Founding.placeRefusal(site(false, false, true, none, Set.of(), Set.of()), DIM, 8, 8).equals(Optional.of(Refusal.GATE)));
        check("one tribe per player", Founding.placeRefusal(site(true, true, true, none, Set.of(), Set.of()), DIM, 8, 8).equals(Optional.of(Refusal.HAS_TRIBE)));
        check("needs a Nest near", Founding.placeRefusal(site(true, false, false, none, Set.of(), Set.of()), DIM, 8, 8).equals(Optional.of(Refusal.NO_NEST)));
        check("no Totem in the Nether", Founding.placeRefusal(site(true, false, true, none, Set.of(), Set.of()), "minecraft:the_nether", 8, 8)
                .equals(Optional.of(Refusal.NETHER)));
        check("no Totem on another planet", Founding.placeRefusal(site(true, false, true, none, Set.of(), Set.of()), "primordia:planet_1", 8, 8)
                .equals(Optional.of(Refusal.OTHER_WORLD)));
        check("one tribe per team", Founding.placeRefusal(new Founding.Site(true, false, true, true, c -> Optional.empty(), c -> false, c -> false), DIM, 8, 8)
                .equals(Optional.of(Refusal.TEAM_HAS_TRIBE)));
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
        check("full tribe refuses a paid hatch", t.paidHatchRefusal(100, 12, false).equals(Optional.of(Tribe.HatchRefusal.FULL)));
        Tribe early = fresh(300);
        check("paid hatches wait for the free ones", early.paidHatchRefusal(100, 12, false).equals(Optional.of(Tribe.HatchRefusal.FREE_PENDING)));
        Tribe roomy = withDens(t, 1);
        check("no food, no hatch", roomy.paidHatchRefusal(100, 12, false).equals(Optional.of(Tribe.HatchRefusal.NO_FOOD)));
        roomy = roomy.storeFood(40).tribe();
        check("no DNA, no hatch", roomy.paidHatchRefusal(24, 12, false).equals(Optional.of(Tribe.HatchRefusal.NO_DNA)));
        check("food and DNA, hatch", roomy.paidHatchRefusal(25, 12, false).isEmpty());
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
        check("mostly raids is Aggressive", dev.primordia.core.tribe.TribeCard.decide(w).orElseThrow() == dev.primordia.core.tribe.TribeCard.AGGRESSIVE);
        w.put(dev.primordia.core.tribe.RivalTribe.Route.RAID, 1);
        w.put(dev.primordia.core.tribe.RivalTribe.Route.TRADE, 1);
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
                "the Mossback Tribe, about 230 blocks north-east", "", 0, 0, "", "", ""));
        check("no route yet: the two ways " + unpicked, unpicked.get(0).text().equals("Win the Mossback Tribe, about 230 blocks north-east: play music at their Totem, or conquer it"));
        var noFlute = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "", 0, 0, "", "", "", "Reed Flute"));
        check("an instrument they want comes first " + noFlute, noFlute.get(0).text().equals("Craft a Reed Flute: the Mossback Tribe want to hear it"));
        var trading = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "trade", 2, 10, "berries",
                "Larder", "+300 food store, unlocks Traders"));
        check("trade: build the Larder first " + trading, trading.get(0).text().equals("Build a Larder: +300 food store, unlocks Traders"));
        check("trade: today's ask and deliveries " + trading, trading.get(1).text().equals("Trade with the Mossback Tribe: bring loads of berries, or hand them to your Trader")
                && trading.get(1).have() == 2 && trading.get(1).need() == 10);
        var trials = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "trials", 1, 3, "", "", ""));
        check("music line " + trials, trials.get(0).text().equals("Befriend the Mossback Tribe: play for them at their Totem") && trials.get(0).have() == 1);
        var raid = with.apply(new dev.primordia.core.progress.FoundingGoals.RivalStep("the Mossback Tribe", "x", "raid", 1, 2, "", "", ""));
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

    static void combat() {
        var none = dev.primordia.core.tribe.TribeUpgrades.State.NONE;
        check("untrained kin have 75%", Math.abs(dev.primordia.core.tribe.TribeCombatRules.kinShareDelta(none) + 0.25) < 1e-9);
        check("fully trained kin have 120%", Math.abs(dev.primordia.core.tribe.TribeCombatRules.kinShareDelta(none.trainKin().trainKin().trainKin()) - 0.20) < 1e-9);
        check("a skilled hunter with a spear hits 40% harder",
                Math.abs(dev.primordia.core.tribe.TribeCombatRules.attackDelta("hunter", 1.5, true) - 0.40) < 1e-9);
        check("an unskilled guard hits 25% softer", Math.abs(dev.primordia.core.tribe.TribeCombatRules.attackDelta("guard", 0.5, false) + 0.25) < 1e-9);
        check("gatherers get no fighting bonus", dev.primordia.core.tribe.TribeCombatRules.attackDelta("gatherer", 1.5, true) == 0);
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
}
