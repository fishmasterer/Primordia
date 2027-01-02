package dev.primordia.core;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.BossHide;
import dev.primordia.core.companion.BossHide.Body;
import dev.primordia.core.companion.ArenaRules;
import dev.primordia.core.companion.BossMoves;
import dev.primordia.core.companion.BossPhases;
import dev.primordia.core.companion.BossPhases.Plan;
import dev.primordia.core.companion.BossPhases.Signature;
import dev.primordia.core.companion.BossReach;
import dev.primordia.core.companion.HealerRules;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.HitKind;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.ThreatRules;
import dev.primordia.core.anim.Ebb;
import dev.primordia.core.anim.Eased;
import dev.primordia.core.companion.StuckLadder;
import dev.primordia.core.companion.StuckLadder.Step;
import dev.primordia.core.anim.LabelSpot;
import dev.primordia.core.anim.LookFocus;
import dev.primordia.core.anim.Settle;
import dev.primordia.core.text.Narration;
import dev.primordia.core.companion.StatusBoard;
import dev.primordia.core.companion.StatusBoard.Reason;
import dev.primordia.core.sim.Cadence;
import dev.primordia.core.text.Keeps;
import dev.primordia.core.text.ChatRows;
import dev.primordia.core.text.Notice;
import dev.primordia.core.text.PopUps;
import dev.primordia.core.text.TitleFit;
import dev.primordia.core.text.Wrap;
import dev.primordia.core.voice.Crowd;

import java.util.ArrayList;
import java.util.List;

/**
 * Dependency-free checks for the shared systems every creature and HUD bar goes through: the tick cadence, the stuck
 * ladder, the eased HUD values, the status board, crowd voices, the look card's focus and tooltip wrapping. Run with {@code ./gradlew foundationSystemsTests}.
 */
public final class FoundationSystemsTests {
    private static int passed, failed;

    /** Large words across the middle: as Minecraft has them, in several lines, and over the chat of a phone. */
    private static void largeWordsStayOnTheScreen() {
        java.util.function.IntFunction<java.util.function.IntUnaryOperator> text = all -> wide -> (all + all / 10 + wide - 1) / wide; // some of a line is lost at its end
        TitleFit own = TitleFit.of(360, 616, 60, text.apply(120), 5, 360);
        check("words that fit stay where Minecraft has them", own.big() == 4 && own.small() == 2 && own.lines() == 1 && own.y() == 140 && own.subY() == 190);
        TitleFit planet = TitleFit.of(360, 420, 24, text.apply(400), 5, 270);
        check("a planet's long line goes on in another and stays on the screen: " + planet, planet.lines() > 1 && planet.wide() * planet.small() <= 420 && planet.bottom() <= 270);
        TitleFit flight = TitleFit.of(240, 262, 60, text.apply(205), 5, 130);
        check("at phone size they end over the chat: " + flight, flight.bottom() <= 130 && flight.y() >= 5 && 60 * flight.big() <= 262);
        TitleFit tight = TitleFit.of(240, 262, 60, text.apply(400), 40, 110);
        check("with little room they are smaller: " + tight, tight.big() < 4 && tight.bottom() <= 110 && tight.y() >= 40);
        check("a title alone needs no room under it", TitleFit.of(240, 500, 60, w -> 0, 5, 130).bottom() <= 130);
    }

    public static void main(String[] args) {
        cadenceRunsOncePerPeriod();
        cadenceSpreadsAHerd();
        ladderClimbsInOrder();
        ladderResetsOnProgress();
        ladderCatchesCircling();
        ladderRestsAfterGivingUp();
        ladderStartsFreshOnANewGoal();
        easedSnapsFirstThenEases();
        easedLossHoldsATrail();
        easedGainLeadsWithATrail();
        easedFlashFades();
        ebbFadesAwayInsteadOfDropping();
        statusShowsTheMostUrgent();
        statusRoundTrips();
        crowdCapsNearbyCalls();
        largeWordsStayOnTheScreen();
        lookFocusDwellsAndLingers();
        wrapBreaksAtSpaces();
        toastsStayLongEnoughToRead();
        aMessageHasAHeadline();
        popUpsNeverCrowdTheScreen();
        newsThatWaitsHasWords();
        easedGlidesThroughASteadyRun();
        easedLoneGainStillEases();
        pulseRisesHoldsAndRests();
        settleGrowsAtOnceShrinksLate();
        narrationSkipsRepeatsAndBursts();
        ladderTrustsADetourAlongThePath();
        stuckBossTriesThenGoesHome();
        ribcageHasADoor();
        threatAddsUpAndFades();
        threatPicksAndSwitches();
        bossPicksItsMoveInOrder();
        bossHideTurnsHitsAway();
        bossAnswersPerchesAndLeashes();
        bossAnswersHealersAndTurtles();
        bossFightsInPhases();
        System.out.println("Foundation systems tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- cadence -----------------------------------------------------------------------------------------

    static void cadenceRunsOncePerPeriod() {
        for (int seed : new int[]{0, 1, 7, 123456, -5, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            int hits = 0;
            for (long t = 0; t < 200; t++) if (Cadence.due(t, seed, 20)) hits++;
            check("seed " + seed + " runs 10 times in 200 ticks at every 20", hits == 10);
            boolean sameTick = true;
            for (long t = 0; t < 40; t++) sameTick &= Cadence.due(t, seed, 20) == Cadence.due(t + 20, seed, 20);
            check("seed " + seed + " keeps its own tick", sameTick);
        }
        check("every 1 is every tick", Cadence.due(5, 3, 1) && Cadence.due(6, 3, 0));
        boolean untilOk = true;
        for (long t = 0; t < 60; t++) {
            int u = Cadence.untilDue(t, 42, 20);
            untilOk &= u >= 0 && u < 20 && Cadence.due(t + u, 42, 20);
        }
        check("untilDue names the next due tick", untilOk);
    }

    static void cadenceSpreadsAHerd() {
        // Twelve creatures with neighbouring ids, all spawned on the same tick: the old tick % 20 put all twelve on
        // one tick. Spread, no tick should carry more than a few.
        int[] perTick = new int[20];
        for (int id = 1000; id < 1012; id++) {
            for (long t = 0; t < 20; t++) if (Cadence.due(t, id, 20)) perTick[(int) t]++;
        }
        int max = 0;
        for (int n : perTick) max = Math.max(max, n);
        check("a herd of 12 spreads to at most 3 per tick (was 12), got " + max, max <= 3);
    }

    // ---- stuck bosses ------------------------------------------------------------------------------------

    static void stuckBossTriesThenGoesHome() {
        var b = new dev.primordia.core.companion.BossStuck();
        int tries = 0, home = 0;
        for (int i = 1; i <= dev.primordia.core.companion.BossStuck.HOME_AT + 1; i++) {
            var step = b.check(false, 10);
            if (step == dev.primordia.core.companion.BossStuck.Step.FREE_ITSELF) tries++;
            if (step == dev.primordia.core.companion.BossStuck.Step.GO_HOME) home = i;
        }
        check("a stuck boss tries to get free (" + tries + "), then goes home after 20 s (check " + home + ")",
                tries >= 8 && home == dev.primordia.core.companion.BossStuck.HOME_AT + 1);
        b.reset();
        boolean quiet = true;
        for (int i = 0; i < 200; i++) quiet &= b.check(i % 5 == 0, 10) == dev.primordia.core.companion.BossStuck.Step.NONE;
        b.reset(); // a new target
        for (int i = 0; i < 30; i++) quiet &= b.check(false, 60 - i * 1.5) == dev.primordia.core.companion.BossStuck.Step.NONE;
        check("one that lands blows or closes in is left alone", quiet);
        check("stone and iron bars give way, obsidian and bedrock don't", dev.primordia.core.companion.BossStuck.breaks(1.5f)
                && dev.primordia.core.companion.BossStuck.breaks(5) && !dev.primordia.core.companion.BossStuck.breaks(50)
                && !dev.primordia.core.companion.BossStuck.breaks(-1));
    }

    static void ribcageHasADoor() {
        int r = dev.primordia.core.wild.NetherRules.LAIR_RADIUS;
        boolean open = true, back = true;
        for (int side : new int[]{-1, 1}) for (int across = 1; across <= r; across++) for (int up = 0; up < dev.primordia.core.wild.NetherRules.LAIR_DOOR; up++) {
            open &= !dev.primordia.core.wild.NetherRules.ribStands(across * side, up, side);
            back &= dev.primordia.core.wild.NetherRules.ribStands(-across * side, up, side);
        }
        check("the Nether lair's ribs are broken off along one side only", open && back);
    }

    // ---- the boss's brain --------------------------------------------------------------------------------

    static void threatAddsUpAndFades() {
        var s = new ThreatRules.Score(100);
        s.did(80, 100);
        check("a score stands for ten seconds, then halves, and halves again", s.at(299) == 80 && s.at(300) == 40 && s.at(500) == 20);
        s.did(10, 310);
        check("doing something starts the ten seconds again", s.at(509) == 50 && s.at(510) == 25);
        var owner = new ThreatRules.Score(0);
        for (int t = 0; t <= 190; t += 10) owner.shared(1, t);
        check("a creature's blows count for its owner but don't keep the owner's score up", owner.at(199) == 20 && owner.at(200) == 10);
        owner.shared(1, 250);
        check("and the halving keeps its own time", owner.at(399) == 11 && owner.at(400) == 5.5);
        var m = new ThreatRules.Score(0);
        check("a meal counts a tenth of its health, once in six seconds", m.meal(300, 0) && m.at(0) == 30 && !m.meal(300, 119) && m.at(119) == 30 && m.meal(300, 120));
        check("distance: full to 6 blocks, half from 16", ThreatRules.distanceFactor(6) == 1 && ThreatRules.distanceFactor(11) == 0.75
                && ThreatRules.distanceFactor(16) == 0.5 && ThreatRules.distanceFactor(50) == 0.5);
        check("shares the pain after two heavy moves, with a partner on half the score",
                ThreatRules.sharesPain(2, 100, 50) && !ThreatRules.sharesPain(1, 100, 90) && !ThreatRules.sharesPain(2, 100, 49));
    }

    private static ThreatRules.Fighter<String> foe(String who, double score, double distance) { return new ThreatRules.Fighter<>(who, score, distance); }

    static void threatPicksAndSwitches() {
        var close = List.of(foe("a", 100, 3), foe("b", 129, 3));
        check("the highest score is picked first", "b".equals(ThreatRules.pick(close, null, w -> true)));
        check("29% more doesn't turn it", "a".equals(ThreatRules.pick(close, "a", w -> true)));
        check("31% more does", "b".equals(ThreatRules.pick(List.of(foe("a", 100, 3), foe("b", 131, 3)), "a", w -> true)));
        check("someone far off counts half", "a".equals(ThreatRules.pick(List.of(foe("a", 100, 3), foe("b", 200, 20)), "a", w -> true)));
        check("someone it can't reach is passed over", "a".equals(ThreatRules.pick(List.of(foe("a", 1, 3), foe("b", 500, 3)), "a", w -> w.equals("a"))));
        check("and let go of", "a".equals(ThreatRules.pick(List.of(foe("a", 1, 3), foe("b", 500, 3)), "b", w -> w.equals("a"))));
        check("reaching nobody, it keeps to the one it has", "a".equals(ThreatRules.pick(List.of(foe("a", 1, 3), foe("b", 500, 3)), "a", w -> false)));
        check("a target who left the fight is replaced", "a".equals(ThreatRules.pick(List.of(foe("a", 1, 3)), "gone", w -> true)));
        check("no fighters, no target", ThreatRules.pick(List.<ThreatRules.Fighter<String>>of(), "a", w -> true) == null);
    }

    private static BossMoves.Fight fight(List<Kind> moves, double shooter, int crowd, boolean inReach, boolean behind, double distance, Kind last) {
        return new BossMoves.Fight(moves, shooter, crowd, inReach, MoveRules.Zone.FRONT, behind, distance, last, false, false, false);
    }

    static void bossHideTurnsHitsAway() {
        var none = new MoveRules.Sides(false, false);
        var both = new MoveRules.Sides(true, true);
        var F = MoveRules.Zone.FRONT; var S = MoveRules.Zone.SIDE; var R = MoveRules.Zone.REAR;
        check("armour takes 30%, the rest as ever", BossHide.blow(HitKind.GUARDED) == 0.3 && BossHide.blow(HitKind.PLAIN) == 1
                && BossHide.blow(HitKind.SOFT) == 1.25 && BossHide.blow(HitKind.OPEN) == 1.5);
        check("shots: none, half, all, half as much again", BossHide.shot(Body.PARTS, HitKind.GUARDED, false) == 0 && BossHide.shot(Body.PARTS, HitKind.PLAIN, false) == 0.5
                && BossHide.shot(Body.PARTS, HitKind.SOFT, false) == 1 && BossHide.shot(Body.PARTS, HitKind.OPEN, false) == 1.5);
        check("armour fills no stagger bar, a shot half as fast as a bite", BossHide.stagger(10, HitKind.GUARDED, false) == 0
                && BossHide.stagger(10, HitKind.PLAIN, false) == 10 && BossHide.stagger(10, HitKind.PLAIN, true) == 5 && BossHide.stagger(10, HitKind.OPEN, true) == 10);
        check("any body is open all round when spent", java.util.Arrays.stream(Body.values()).allMatch(b -> BossHide.hit(b, both, F, true, false, false) == HitKind.OPEN));
        check("a giant is armoured all round until it slams its tail", BossHide.hit(Body.GIANT, none, F, false, false, false) == HitKind.GUARDED
                && BossHide.hit(Body.GIANT, none, R, false, false, false) == HitKind.GUARDED && BossHide.hit(Body.GIANT, none, R, false, true, false) == HitKind.SOFT);
        check("the Ravager's flanks are plain, not soft", BossHide.hit(Body.RAVAGER, both, S, false, false, false) == HitKind.PLAIN
                && BossHide.hit(Body.RAVAGER, both, R, false, false, false) == HitKind.GUARDED && BossHide.hit(Body.PARTS, both, S, false, false, false) == HitKind.SOFT);
        check("the Colossus is soft from behind only as it rears up", BossHide.hit(Body.COLOSSUS, none, R, false, false, false) == HitKind.PLAIN
                && BossHide.hit(Body.COLOSSUS, none, R, false, false, true) == HitKind.SOFT && BossHide.hit(Body.COLOSSUS, none, F, false, false, true) == HitKind.GUARDED);
        check("its fur stops three quarters of a shot", BossHide.shot(Body.COLOSSUS, HitKind.PLAIN, false) == 0.25);
        check("the Ribwalker has no armour, and shots do all they can while it glides", BossHide.hit(Body.RIBWALKER, both, F, false, false, false) == HitKind.PLAIN
                && BossHide.shot(Body.RIBWALKER, HitKind.PLAIN, true) == 1 && BossHide.shot(Body.RIBWALKER, HitKind.PLAIN, false) == 0.5);
        check("only it is knocked out of the air", BossHide.dropsFrom(Body.RIBWALKER, true) && !BossHide.dropsFrom(Body.RIBWALKER, false) && !BossHide.dropsFrom(Body.PARTS, true));
        check("a giant rests 2 seconds after a stomp", BossHide.rest(Body.GIANT, Kind.STOMP) == 40 && BossHide.rest(Body.PARTS, Kind.STOMP) == Kind.STOMP.weight.recovery
                && BossHide.rest(Body.GIANT, Kind.SNAP) == Kind.SNAP.weight.recovery);
        check("an opening is owed after 12 seconds", BossHide.owesOpening(240) && !BossHide.owesOpening(239));
        var swipes = List.of(Kind.SNAP, Kind.ROAR, Kind.DOUBLE_SWIPE, Kind.CRUNCH);
        var owes = new BossMoves.Fight(swipes, -1, 1, true, F, false, 2, null, true, false, false);
        check("then a heavy move comes first", BossMoves.next(fight(swipes, -1, 1, true, false, 2, null), k -> true).move() == Kind.ROAR
                && BossMoves.next(owes, k -> true).move() == Kind.CRUNCH);
        check("a shove if its own are recharging", BossMoves.next(owes, k -> k != Kind.CRUNCH).move() == Kind.SHOVE);
        check("which rests long enough to be the opening", BossHide.opens(Kind.SHOVE) && BossHide.rest(Body.PARTS, Kind.SHOVE) == 24);
        check("unless it has none ready", BossMoves.next(owes, k -> k == Kind.ROAR).move() == Kind.ROAR);
    }

    static void bossFightsInPhases() {
        check("a giant has two phases", BossPhases.phase(Plan.GIANT, 0.51) == 1 && BossPhases.phase(Plan.GIANT, 0.5) == 2 && BossPhases.phase(Plan.GIANT, 0.01) == 2);
        check("an apex three", BossPhases.phase(Plan.APEX, 0.67) == 1 && BossPhases.phase(Plan.APEX, 0.66) == 2 && BossPhases.phase(Plan.APEX, 0.34) == 2
                && BossPhases.phase(Plan.APEX, 0.33) == 3);
        check("an alpha one", BossPhases.phase(Plan.ALPHA, 0.01) == 1 && BossPhases.phase(Plan.PLAIN, 0.01) == 1);
        check("its roar warns for a second and a half, relaxed or not", MoveRules.duration(Kind.FURY, MoveRules.Phase.TELL, MoveRules.Tempo.BOSS, false) == 30
                && MoveRules.duration(Kind.FURY, MoveRules.Phase.TELL, MoveRules.Tempo.BOSS, true) == 38);
        check("and is red and harmless", BossPhases.red(Kind.FURY) && MoveRules.shape(Kind.FURY).damage() == 0);
        check("only an apex chains, from its second phase", BossPhases.chains(Plan.APEX, 2) && !BossPhases.chains(Plan.APEX, 1) && !BossPhases.chains(Plan.GIANT, 2));
        check("rests: longer by half after a chain, a quarter shorter at the end", BossPhases.rest(Plan.APEX, 2, 24, true) == 36 && BossPhases.rest(Plan.APEX, 2, 24, false) == 24
                && BossPhases.rest(Plan.APEX, 3, 24, true) == 27 && BossPhases.rest(Plan.APEX, 3, 24, false) == BossPhases.SHORTEST_OPENING_TICKS
                && BossPhases.rest(Plan.GIANT, 2, 40, false) == 40);
        var all = List.of(Kind.SNAP, Kind.CRUNCH, Kind.STOMP, Kind.CHARGE, Kind.GORE_SWEEP);
        boolean fair = true;
        for (Kind first : all) for (boolean near : new boolean[] {true, false}) {
            var c = BossMoves.chain(fight(all, -1, 3, near, false, near ? 2 : 8, first), first, k -> true);
            fair &= c == null || c.move() != first && !(BossPhases.red(first) && BossPhases.red(c.move()));
        }
        check("a chain is two different moves with one red at most", fair);
        check("and there is none with nothing else ready", BossMoves.chain(fight(all, -1, 1, true, false, 2, Kind.SNAP), Kind.SNAP, k -> false) == null);
        check("a signature starts in reach, or from where its first move carries", Signature.HEAVIEST.starts(all, true, 2) && !Signature.HEAVIEST.starts(all, false, 5)
                && Signature.CHARGES.starts(all, false, 14) && !Signature.CHARGES.starts(all, false, 15));
        check("other apexes make their heaviest move twice", Signature.HEAVIEST.moves(all).equals(List.of(Kind.CRUNCH, Kind.CRUNCH))
                && Signature.HEAVIEST.moves(List.of(Kind.SNAP, Kind.DOUBLE_SWIPE)).equals(List.of(Kind.CHARGE, Kind.CHARGE)));
        // The Ravager's own moves.
        var body = List.of(Kind.SNAP, Kind.ROAR, Kind.STOMP, Kind.GORE_SWEEP, Kind.CHARGE, Kind.TAIL_SLAM);
        var ravager = ApexMoves.moves(Signature.CHARGES, body);
        check("the Ravager ploughs, whirls and kicks up dust instead of stomping", ravager.containsAll(List.of(Kind.FURROW, Kind.WHIRL, Kind.DUST_KICK, Kind.GORE_SWEEP, Kind.TAIL_SLAM))
                && !ravager.contains(Kind.STOMP) && java.util.Arrays.stream(Signature.values()).filter(s -> s == Signature.HEAVIEST).allMatch(s -> ApexMoves.moves(s, body).equals(body)));
        var arms = List.of(Kind.SNAP, Kind.POUNCE, Kind.ROAR, Kind.STOMP, Kind.GORE_SWEEP, Kind.DOUBLE_SWIPE, Kind.QUILL_FAN, Kind.TAIL_SLAM);
        var stalker = ApexMoves.moves(Signature.AMBUSH, arms);
        var colossus = ApexMoves.moves(Signature.WHITEOUT, arms);
        check("the Stalker drops, snares, rakes and pounces, and never charges, roars or stomps", stalker.containsAll(List.of(Kind.DROP, Kind.SNARE, Kind.RAKE, Kind.POUNCE, Kind.QUILL_FAN))
                && java.util.Collections.disjoint(stalker, List.of(Kind.STOMP, Kind.ROAR, Kind.TAIL_SLAM, Kind.DOUBLE_SWIPE, Kind.CHARGE)) && !ApexMoves.charges(Signature.AMBUSH));
        check("the Colossus slams, throws ice and hugs instead", colossus.containsAll(List.of(Kind.AVALANCHE, Kind.BOULDER, Kind.HUG, Kind.DOUBLE_SWIPE))
                && java.util.Collections.disjoint(colossus, List.of(Kind.STOMP, Kind.ROAR, Kind.TAIL_SLAM, Kind.GORE_SWEEP, Kind.CHARGE)) && !ApexMoves.charges(Signature.WHITEOUT));
        check("no two of the three share more than a bite", java.util.Collections.disjoint(ravager, List.of(Kind.DROP, Kind.SNARE, Kind.RAKE, Kind.AVALANCHE, Kind.BOULDER, Kind.HUG)));
        check("from afar the Stalker drops and the Colossus throws", BossMoves.next(fight(stalker, -1, 1, false, false, 8, null), k -> true).move() == Kind.DROP
                && BossMoves.next(fight(colossus, -1, 1, false, false, 8, null), k -> true).move() == Kind.BOULDER);
        check("surrounded, one sweeps its tail and the other slams", BossMoves.next(fight(stalker, -1, 3, true, false, 2, null), k -> true).move() == Kind.SNARE
                && BossMoves.next(fight(colossus, -1, 3, true, false, 2, null), k -> true).move() == Kind.AVALANCHE);
        check("someone shooting the Colossus gets ice back", BossMoves.answer(colossus, 15, k -> true) == Kind.BOULDER);
        check("the snare and the snow go under a jump and the ice can be parried", dev.primordia.core.companion.EvadeRules.hopClears(Kind.SNARE) && dev.primordia.core.companion.EvadeRules.hopClears(Kind.AVALANCHE)
                && !MoveRules.hits(Kind.AVALANCHE, 0, 0, 4, 0.6, 1, 0.3, false) && !MoveRules.hits(Kind.SNARE, 0, 0, 2, 0.6, 1, 0.3, false) && !BossPhases.red(Kind.BOULDER));
        check("no strike of theirs outlasts the longest a strike may take", java.util.Arrays.stream(Kind.values()).allMatch(k -> ApexMoves.lasts(k) + 4 < ApexMoves.strikeLimit(k) && (k == Kind.UPHEAVAL || ApexMoves.strikeLimit(k) == MoveRules.LEAP_TIMEOUT_TICKS)));
        check("a walk clears the spot it drops on", (ApexMoves.DROP_FALLS - ApexMoves.DROP_AIMED + 4) * 0.215 > MoveRules.shape(Kind.DROP).reach());
        check("the blizzard blows through both slams", ApexMoves.BLIZZARD_TICKS >= 2 * (MoveRules.duration(Kind.AVALANCHE, MoveRules.Phase.TELL, MoveRules.Tempo.BOSS, true) + ApexMoves.lasts(Kind.AVALANCHE)));
        var ribwalker = ApexMoves.moves(Signature.DEATH_GLIDE, arms);
        check("the Ribwalker reaps, calls up hands and shrouds itself", ribwalker.containsAll(List.of(Kind.REAP, Kind.GRASP, Kind.SHROUD, Kind.POUNCE, Kind.ROAR)) && !ribwalker.contains(Kind.DOUBLE_SWIPE));
        check("shot at, it shrouds itself, and then sends hands", BossMoves.answer(ribwalker, 15, k -> true) == Kind.SHROUD && BossMoves.answer(ribwalker, 15, k -> k != Kind.SHROUD && k != Kind.QUILL_FAN) == Kind.GRASP);
        check("the reap cuts at its tip and passes over anyone close", MoveRules.hits(Kind.REAP, 0, 0, 3.5, 0, 0.8, 0.3, true) && !MoveRules.hits(Kind.REAP, 0, 0, 1.6, 0, 0.8, 0.3, true));
        check("walking on leaves a hand behind", ApexMoves.HAND_RISES_TICKS * 0.215 > ApexMoves.GRASP_RADIUS + 0.3);
        // The four of the planets that walk or swim.
        var warden = ApexMoves.moves(Signature.LIGHTS_OUT, arms);
        var undertow = ApexMoves.moves(Signature.PULL_BITE, List.of(Kind.SNAP, Kind.CHARGE));
        var cinder = ApexMoves.moves(Signature.ERUPTION, List.of(Kind.SNAP, Kind.CRUNCH));
        var rime = ApexMoves.moves(Signature.HERD_MEMORY, List.of(Kind.SNAP, Kind.STOMP, Kind.GORE_SWEEP, Kind.ROAR));
        check("each planet's apex has three attacks of its own", warden.containsAll(List.of(Kind.STILTS, Kind.LANTERN, Kind.DUST_STEP)) && undertow.equals(List.of(Kind.DEATH_ROLL, Kind.TAIL_WAVE, Kind.SNAP, Kind.CHARGE))
                && cinder.equals(List.of(Kind.SHELL_DROP, Kind.LAVA_TRAIL, Kind.EMBERS, Kind.SNAP, Kind.CRUNCH)) && rime.equals(List.of(Kind.HEAVY_STOMP, Kind.PLOUGH, Kind.BLAST, Kind.SNAP)));
        check("of those only Undertow charges, and that is its surge", ApexMoves.charges(Signature.PULL_BITE) && !ApexMoves.charges(Signature.LIGHTS_OUT) && !ApexMoves.charges(Signature.ERUPTION) && !ApexMoves.charges(Signature.HERD_MEMORY));
        check("each has something for a target ten blocks off", BossMoves.next(fight(warden, -1, 1, false, false, 10, null), k -> true).move() == Kind.DUST_STEP && BossMoves.next(fight(undertow, -1, 1, false, false, 10, null), k -> true).move() == Kind.CHARGE
                && BossMoves.next(fight(cinder, -1, 1, false, false, 10, null), k -> true).move() == Kind.EMBERS && BossMoves.next(fight(rime, -1, 1, false, false, 9, null), k -> true).move() == Kind.PLOUGH);
        check("each clears a crowd in its own way", BossMoves.next(fight(cinder, -1, 3, true, false, 2, null), k -> true).move() == Kind.SHELL_DROP && BossMoves.next(fight(rime, -1, 3, true, false, 2, null), k -> true).move() == Kind.HEAVY_STOMP
                && BossMoves.next(fight(undertow, -1, 3, true, false, 2, null), k -> true).move() == Kind.TAIL_WAVE);
        var elder = ApexMoves.moves(Signature.OLD_TIDE, List.of(Kind.SNAP, Kind.CHARGE, Kind.CRUNCH));
        check("the Tidecrown Elder draws in, dives, rings and surges", elder.equals(List.of(Kind.RIPTIDE, Kind.CROWN_DIVE, Kind.TIDE_RING, Kind.SNAP, Kind.CHARGE, Kind.CRUNCH)) && ApexMoves.charges(Signature.OLD_TIDE)
                && BossMoves.next(fight(elder, -1, 3, true, false, 2, null), k -> true).move() == Kind.TIDE_RING);
        check("it ends as the Old One does: a pull, a sweep and a surge", Signature.OLD_TIDE.moves(elder).equals(List.of(Kind.PULL, Kind.TAIL_WAVE, Kind.CHARGE)));
        int bars = 0, shut = 0;
        for (int x = -ArenaRules.RADIUS; x <= ArenaRules.RADIUS; x++) for (int z = -ArenaRules.RADIUS; z <= ArenaRules.RADIUS; z++) {
            if (!ArenaRules.reefBar(x, z)) continue;
            bars++;
            if (Math.hypot(x, z) > ArenaRules.RADIUS - 3 || Math.hypot(x, z) < 6 || !ArenaRules.reefBar(z, -x)) shut++;
        }
        check("its reef has four sandbars, alike, clear of the middle and of the ring", bars == 4 * 9 && shut == 0);
        var bellow = ApexMoves.moves(Signature.NIGHTFALL, List.of(Kind.SNAP, Kind.STOMP, Kind.CRUNCH));
        check("the Nightbellow rakes, brings the roof down and charges", bellow.containsAll(List.of(Kind.RAKE, Kind.EMBERS)) && !bellow.contains(Kind.SNUFF) && ApexMoves.charges(Signature.NIGHTFALL)
                && BossMoves.next(fight(bellow, -1, 1, false, false, 12, null), k -> true).move() == Kind.EMBERS);
        check("its signature starts in the dark", Signature.NIGHTFALL.moves(bellow).equals(List.of(Kind.SNUFF, Kind.CHARGE, Kind.EMBERS)));
        int cracked = 0;
        boolean steps = true, clear = true;
        for (int x = -ArenaRules.RADIUS; x <= ArenaRules.RADIUS; x++) for (int z = -ArenaRules.RADIUS; z <= ArenaRules.RADIUS; z++) {
            int deep = ArenaRules.crack(x, z);
            if (Math.hypot(x, z) <= ArenaRules.RADIUS) clear &= ArenaRules.hall(x, z) >= ArenaRules.HALL_LOW && ArenaRules.hall(x, z) <= ArenaRules.HALL_HIGH;
            if (deep == 0) continue;
            cracked++;
            clear &= !ArenaRules.pillar(x, z) && Math.hypot(x, z) >= 4;
            steps &= Math.abs(deep - ArenaRules.crack(x + 1, z)) <= 1 && Math.abs(deep - ArenaRules.crack(x - 1, z)) <= 1;
        }
        check("its hall is high enough all over, and the crack is clear of the middle and of the pillars", clear && cracked == 20);
        check("the crack steps up at both ends", steps);
        check("a giant that goes under closes in from afar and not from beside them", BossMoves.next(fight(List.of(Kind.UPHEAVAL, Kind.STOMP), -1, 1, false, false, 12, null), k -> true).move() == Kind.UPHEAVAL
                && BossMoves.next(fight(List.of(Kind.UPHEAVAL), -1, 1, false, false, 2, null), k -> true) == null);
        double walk = 0.215;
        check("a walk clears where a giant comes up", dev.primordia.core.companion.ApexMoves.HEAVE_WAITS * walk > MoveRules.shape(Kind.UPHEAVAL).reach());
        check("a walk clears a lit spot, a rock and the step", ApexMoves.STILT_LIT_TICKS * walk > ApexMoves.STILT_RADIUS + 0.3 && ApexMoves.EMBER_FALLS_TICKS * walk > ApexMoves.EMBER_RADIUS + 0.3
                && ApexMoves.STEP_TICKS * walk > MoveRules.shape(Kind.DUST_STEP).reach() + 1);
        check("the next leg is chosen after the last has landed", ApexMoves.STILT_LIT_TICKS < ApexMoves.STILT_GAP_TICKS);
        check("the dark lasts through both rounds of legs", ApexMoves.DARK_TICKS >= 2 * (MoveRules.duration(Kind.STILTS, MoveRules.Phase.TELL, MoveRules.Tempo.BOSS, true) + ApexMoves.lasts(Kind.STILTS)));
        boolean gaps = true;
        for (int i = 1; i < 3; i++) gaps &= ApexMoves.ERUPT_RINGS[i] - ApexMoves.ERUPT_RINGS[i - 1] - 2 * ApexMoves.ERUPT_HALF_WIDTH >= 1.6 && ApexMoves.HERD_LANES[i] - ApexMoves.HERD_LANES[i - 1] - 2 * ApexMoves.HERD_HALF_WIDTH >= 1.6;
        check("there is room for a player between two rings of fire and between two lanes", gaps);
        check("its rings can't be jumped but the heavy stomp can, early", !dev.primordia.core.companion.EvadeRules.hopClears(Kind.ERUPT) && dev.primordia.core.companion.EvadeRules.hopClears(Kind.HEAVY_STOMP) && dev.primordia.core.companion.EvadeRules.hopClears(Kind.SHELL_DROP));
        // The last three of the planets.
        var gloam = ApexMoves.moves(Signature.FALSE_LIGHTS, List.of(Kind.SNAP));
        var highwing = ApexMoves.moves(Signature.STORMCIRCLE, List.of(Kind.SNAP, Kind.CHARGE));
        var keeper = ApexMoves.moves(Signature.REFORGED, List.of(Kind.SNAP, Kind.CRUNCH, Kind.STOMP, Kind.DOUBLE_SWIPE));
        check("Gloamjaw, Highwing and the Keeper have attacks of their own too", gloam.equals(List.of(Kind.HOOD, Kind.SPORES, Kind.LURE, Kind.SNAP)) && highwing.equals(List.of(Kind.FEATHERS, Kind.GALE, Kind.SNAP, Kind.CHARGE))
                && keeper.equals(List.of(Kind.HAMMERS, Kind.FORGE_LINE, Kind.QUENCH, Kind.SNAP)) && ApexMoves.charges(Signature.STORMCIRCLE) && !ApexMoves.charges(Signature.FALSE_LIGHTS) && !ApexMoves.charges(Signature.REFORGED));
        check("the Keeper ends with a move each of three others", Signature.REFORGED.moves(keeper).stream().skip(1).noneMatch(keeper::contains) && cinder.contains(Kind.EMBERS) && warden.contains(Kind.STILTS) && rime.contains(Kind.HEAVY_STOMP));
        check("from ten blocks off they lure, dive and send fire", BossMoves.next(fight(gloam, -1, 1, false, false, 10, null), k -> true).move() == Kind.LURE && BossMoves.next(fight(highwing, -1, 1, false, false, 10, null), k -> true).move() == Kind.CHARGE
                && BossMoves.next(fight(keeper, -1, 1, false, false, 10, null), k -> true).move() == Kind.FORGE_LINE);
        check("a crowd is blown away, or steamed", BossMoves.next(fight(highwing, -1, 3, true, false, 2, null), k -> true).move() == Kind.GALE && BossMoves.next(fight(keeper, -1, 3, true, false, 2, null), k -> true).move() == Kind.QUENCH);
        check("someone shooting gets caps or fire back", BossMoves.answer(gloam, 13, k -> true) == Kind.SPORES && BossMoves.answer(keeper, 12, k -> true) == Kind.FORGE_LINE && BossMoves.answer(keeper, 16, k -> true) == Kind.CHARGE);
        check("a step aside clears the hood's strike and not its reach", MoveRules.hits(Kind.HOOD, 0, 0, 5.5, 0, 0.8, 0.3, true) && !MoveRules.hits(Kind.HOOD, 0, 1.7, 3, 0, 0.8, 0.3, true));
        check("the caps leave a way out", ApexMoves.CAP_ARMS_TICKS * walk > ApexMoves.CAP_TREAD + 0.6 && ApexMoves.CAP_SCATTER * 0.6 * 2 * Math.sin(Math.PI / (ApexMoves.CAPS - 1)) > 2 * ApexMoves.CAP_TREAD + 0.6);
        check("no two blows, gusts or cuts come while the last still protects", Math.min(ApexMoves.LAST_BEAT_TICKS, Math.min(ApexMoves.GUST_GAP_TICKS, ApexMoves.FEATHER_STICKS_TICKS)) > 10 && ApexMoves.LAST_BEAT_TICKS > MoveRules.AIM_LOCK_HEAVY);
        check("the bend shows in time to walk off it", ApexMoves.CRACK_SHOWS / ApexMoves.CRACK_SPEED * walk > ApexMoves.CRACK_HALF_WIDTH + 0.3);
        // The first of the other Overworld lands.
        var tyrant = ApexMoves.moves(Signature.SINKHOLE, List.of(Kind.SNAP, Kind.ROAR, Kind.STOMP, Kind.GORE_SWEEP, Kind.CHARGE, Kind.TAIL_SLAM));
        check("the Dunesting Tyrant stings, clamps, swims and cuts a wave of sand, and doesn't charge", tyrant.equals(List.of(Kind.STING, Kind.CLAMP, Kind.SAND_SWIM, Kind.SAND_SCYTHE, Kind.SNAP, Kind.GORE_SWEEP, Kind.TAIL_SLAM)) && !ApexMoves.charges(Signature.SINKHOLE));
        check("from ten blocks off it swims up, and shooters get the same", BossMoves.next(fight(tyrant, -1, 1, false, false, 10, null), k -> true).move() == Kind.SAND_SWIM && BossMoves.answer(tyrant, 10, k -> true) == Kind.SAND_SWIM);
        check("there is time to walk out from under the sting once it stops following", ApexMoves.STING_LOCKS * walk > ApexMoves.STING_RADIUS + 0.3 && ApexMoves.STING_LOCKS < ApexMoves.STING_HANGS);
        check("its sting and its jaws reach past arm's length, and its wave of sand much further", ApexMoves.STING_REACH >= 4 && MoveRules.shape(Kind.CLAMP).reach() >= 3 && ApexMoves.SCYTHE_REACH > ApexMoves.STING_REACH + 6);
        check("from seven blocks off with its swim spent it cuts a wave of sand, which can be braced", BossMoves.next(fight(tyrant, -1, 1, false, false, 7, Kind.SAND_SWIM), k -> true).move() == Kind.SAND_SCYTHE && !BossPhases.red(Kind.SAND_SCYTHE) && ApexMoves.lasts(Kind.SAND_SCYTHE) + 4 < MoveRules.LEAP_TIMEOUT_TICKS);
        check("its second snap comes after the first has stopped protecting", ApexMoves.CLAMP_GAP_TICKS > 10 && ApexMoves.CLAMP_GAP_TICKS > MoveRules.AIM_LOCK_HEAVY);
        var inside = dev.primordia.core.companion.CloseFight.out(0.5, 1, 0, 0, 0, 1.5, 1.2, 0.3);
        check("whoever stands inside its body is moved out sideways, and further the deeper in", inside != null && inside[0] == 1 && Math.abs(inside[1]) < 1e-9 && Math.abs(inside[2] - 1) < 1e-9
                && dev.primordia.core.companion.CloseFight.out(0, 3.5, 0, 0, 0, 1.5, 1.2, 0.3) == null && dev.primordia.core.companion.CloseFight.out(0, 2.5, 0, 0, 0, 1.5, 1.2, 0.3)[1] == 1
                && dev.primordia.core.companion.CloseFight.out(0, -2.5, 0, 0, 90, 1.5, 1.2, 0.3) == null && dev.primordia.core.companion.CloseFight.PUSH_MOST > ApexMoves.CLAMP_LUNGE);
        check("only the Tyrant is tried so far: a parry fills a quarter of its bar and a sidestep through a blow a tenth", dev.primordia.core.companion.CloseFight.on("dune") && !dev.primordia.core.companion.CloseFight.on("ravager") && !dev.primordia.core.companion.CloseFight.on(null)
                && dev.primordia.core.companion.CloseFight.parryStagger("dune") == 0.25 && dev.primordia.core.companion.CloseFight.parryStagger(null) == EvadeRules.PARRY_STAGGER
                && dev.primordia.core.companion.CloseFight.sidestepStagger("dune") == 0.10 && dev.primordia.core.companion.CloseFight.sidestepStagger("ravager") == 0);
        check("nobody waits for ever for it to come up", ApexMoves.lasts(Kind.SAND_SWIM) + 4 < MoveRules.LEAP_TIMEOUT_TICKS && ApexMoves.lasts(Kind.SINKHOLE) + 4 < MoveRules.LEAP_TIMEOUT_TICKS);
        check("running, one can outpace the sliding sand", ApexMoves.SINK_PULL / (1 - 0.546) / ApexMoves.SINK_EVERY_TICKS < 0.2);
        var hart = ApexMoves.moves(Signature.OLD_GROWTH, List.of(Kind.SNAP, Kind.ROAR, Kind.CHARGE));
        check("the Rootcrown Hart tosses, sends roots and drops leaves", hart.equals(List.of(Kind.TOSS, Kind.ROOT_ROWS, Kind.LEAF_FALL, Kind.SNAP)) && !ApexMoves.charges(Signature.OLD_GROWTH));
        check("from eight blocks off it sends roots, and a crowd gets the leaves", BossMoves.next(fight(hart, -1, 1, false, false, 8, null), k -> true).move() == Kind.ROOT_ROWS && BossMoves.next(fight(hart, -1, 3, true, false, 2, null), k -> true).move() == Kind.LEAF_FALL);
        check("its strikes end in time", ApexMoves.lasts(Kind.ROOT_ROWS) + 4 < MoveRules.LEAP_TIMEOUT_TICKS && ApexMoves.lasts(Kind.LEAF_FALL) + 4 < MoveRules.LEAP_TIMEOUT_TICKS);
        check("from the edge of a gap to the middle of the next is a walk between two rows at worst, and rows can be stood between", ApexMoves.ROW_WARNS * walk > ApexMoves.ROW_GAP / 2 + 0.3 && ApexMoves.ROW_APART - 2 * ApexMoves.ROW_HALF_WIDE >= 1.2);
        check("left alone, its saplings give back no more than an eighth of its health", ApexMoves.SAPLINGS * ApexMoves.SAPLING_HEALS * ApexMoves.SAPLING_TICKS / ApexMoves.SAPLING_HEALS_EVERY <= 0.125);
        var mire = ApexMoves.moves(Signature.DEEP_CROAK, List.of(Kind.SNAP, Kind.STOMP, Kind.CHARGE));
        check("the Miremother has its tongue, its leap and its bubbles", mire.equals(List.of(Kind.TONGUE, Kind.FLOP, Kind.BUBBLES, Kind.SNAP)) && !ApexMoves.charges(Signature.DEEP_CROAK));
        check("from afar it leaps, and beyond that it blows bubbles", BossMoves.next(fight(mire, -1, 1, false, false, 8, null), k -> true).move() == Kind.FLOP && BossMoves.next(fight(mire, -1, 1, false, false, 13, null), k -> true).move() == Kind.BUBBLES);
        check("its strikes end in time", java.util.stream.Stream.of(Kind.TONGUE, Kind.FLOP, Kind.CROAK).allMatch(k -> ApexMoves.lasts(k) + 4 < MoveRules.LEAP_TIMEOUT_TICKS));
        check("its shadow can be walked out of, and its bubbles outwalked", (ApexMoves.FLOP_TICKS - 8) * walk > ApexMoves.FLOP_RADIUS + 1 && ApexMoves.BUBBLE_SPEED < walk);
        check("its tongue draws in from its full reach in time", ApexMoves.TONGUE_REACH / ApexMoves.TONGUE_PULL < ApexMoves.TONGUE_TICKS);
        check("each croak reaches further than the last", ApexMoves.croakReach(0) < ApexMoves.croakReach(1) && ApexMoves.croakReach(ApexMoves.CROAKS - 1) == ApexMoves.CROAK_REACH);
        var reap = ApexMoves.moves(Signature.HARVEST, List.of(Kind.DOUBLE_SWIPE, Kind.SNAP, Kind.CHARGE));
        check("Goldenreap mows, hops and snaps", reap.equals(List.of(Kind.MOW, Kind.HUSK, Kind.SCYTHE, Kind.SNAP)) && !ApexMoves.charges(Signature.HARVEST));
        check("from afar it hops over", BossMoves.next(fight(reap, -1, 1, false, false, 7, null), k -> true).move() == Kind.HUSK);
        check("its strikes end in time", java.util.stream.Stream.of(Kind.MOW, Kind.HUSK, Kind.STILLNESS).allMatch(k -> ApexMoves.lasts(k) + 4 < MoveRules.LEAP_TIMEOUT_TICKS));
        check("while the chaff hangs there is time to walk clear, and between two cuts to step to the other side", ApexMoves.CHAFF_TICKS * walk > MoveRules.shape(Kind.HUSK).reach() && ApexMoves.CUT_EVERY_TICKS * walk > 2);
        var sun = ApexMoves.moves(Signature.HIGH_NOON, List.of(Kind.DOUBLE_SWIPE, Kind.SNAP, Kind.POUNCE));
        check("the Sunmane Sovereign swats, leaps and burns the grass", sun.equals(List.of(Kind.SWAT, Kind.PRIDE, Kind.GRASS_FIRE, Kind.SNAP)) && !ApexMoves.charges(Signature.HIGH_NOON));
        check("from afar it leaps, and with that spent it rings them with fire", BossMoves.next(fight(sun, -1, 1, false, false, 8, null), k -> true).move() == Kind.PRIDE && BossMoves.next(fight(sun, -1, 1, false, false, 8, Kind.PRIDE), k -> true).move() == Kind.GRASS_FIRE);
        check("its strikes end in time", java.util.stream.Stream.of(Kind.SWAT, Kind.PRIDE, Kind.GRASS_FIRE).allMatch(k -> ApexMoves.lasts(k) + 4 < MoveRules.LEAP_TIMEOUT_TICKS));
        check("whoever is furthest from the rest is alone", ApexMoves.alone(new double[][]{{0, 0}, {1, 0}, {9, 0}, {0, 6}}) == 2);
        check("a pack that stays together has nobody alone, and neither has one on their own", ApexMoves.alone(new double[][]{{0, 0}, {2, 0}, {4, 0}}) == -1 && ApexMoves.alone(new double[][]{{5, 5}}) == -1);
        check("the mark of its leap can be walked off", ApexMoves.PRIDE_TICKS * walk > ApexMoves.PRIDE_RADIUS + 0.3);
        check("its fire leaves a way out of the ring", ApexMoves.FIRE_SPEED * ApexMoves.FIRE_TICKS < 0.9 * 2 * Math.PI * ApexMoves.FIRE_MIN);
        var wreck = ApexMoves.moves(Signature.ABANDON_SHIP, List.of(Kind.PIN, Kind.SNAP, Kind.STOMP, Kind.CHARGE));
        check("the Wreckback has its anchor, its door and its barrels", wreck.equals(List.of(Kind.ANCHOR, Kind.DOOR_SHUT, Kind.BROADSIDE, Kind.PIN, Kind.SNAP)) && !ApexMoves.charges(Signature.ABANDON_SHIP));
        check("from afar it rolls its barrels", BossMoves.next(fight(wreck, -1, 1, false, false, 10, null), k -> true).move() == Kind.BROADSIDE);
        check("all it does ends in time", java.util.stream.Stream.of(Kind.ANCHOR, Kind.DOOR_SHUT, Kind.ABANDON, Kind.SCUTTLE, Kind.HOMEWARD).allMatch(k -> ApexMoves.lasts(k) + 4 < MoveRules.LEAP_TIMEOUT_TICKS));
        check("whoever walks round its door gets past it", Math.toDegrees(walk / 3.5) > ApexMoves.DOOR_TURNS);
        check("its anchor passes over whoever steps inside", ApexMoves.ANCHOR_INSIDE < ApexMoves.ANCHOR_REACH);
        check("there is a way between two of its barrels", 2 * 5 * Math.sin(Math.toRadians(ApexMoves.BARREL_FAN / 2)) > 2 * ApexMoves.BARREL_RADIUS + 0.6);
        check("only between it and its shell is anybody in its way", ApexMoves.inTheWay(0, 2, 0, 6, 1) && ApexMoves.inTheWay(1, 1.5, 0, 6, 1) && !ApexMoves.inTheWay(2, 2, 0, 6, 1) && !ApexMoves.inTheWay(0, -2, 0, 6, 1) && !ApexMoves.inTheWay(0, 5, 0, 6, 1) && !ApexMoves.inTheWay(0, 1, 0, 0, 1));
        check("it gets home unless somebody stops it", ApexMoves.HOME_SPEED * ApexMoves.HOME_TICKS > ApexMoves.ABANDON_LEAPS);
        var scree = ApexMoves.moves(Signature.LANDSLIDE, List.of(Kind.DOUBLE_SWIPE, Kind.CRUNCH, Kind.STOMP, Kind.CHARGE));
        check("the Screeback scatters, digs and rolls", scree.equals(List.of(Kind.SLATES, Kind.DIG, Kind.ROLL_UP, Kind.CRUNCH)) && !ApexMoves.charges(Signature.LANDSLIDE));
        check("from afar it rolls up", BossMoves.next(fight(scree, -1, 1, false, false, 10, null), k -> true).move() == Kind.ROLL_UP);
        check("all it does ends in time", java.util.stream.Stream.of(Kind.SLATES, Kind.DIG, Kind.ROLL_UP, Kind.LANDSLIDE).allMatch(k -> ApexMoves.lasts(k) + 4 < MoveRules.LEAP_TIMEOUT_TICKS));
        check("its claws can be turned aside, its roll and its landslide not", !BossPhases.red(Kind.DIG) && !BossPhases.red(Kind.SLATES) && BossPhases.red(Kind.ROLL_UP) && BossPhases.red(Kind.LANDSLIDE));
        check("the cracks stay open longer than it is stunned", ApexMoves.GAPS_TICKS > ApexMoves.CRACK_STUN_TICKS);
        check("surrounded, it whirls", BossMoves.next(fight(ravager, -1, 3, true, false, 2, null), k -> true).move() == Kind.WHIRL);
        check("from a distance it kicks up dust, and the charge comes out of it", BossMoves.next(fight(ravager, -1, 1, false, false, 8, null), k -> true).move() == Kind.DUST_KICK
                && BossMoves.next(fight(ravager, -1, 1, false, false, 8, Kind.DUST_KICK), k -> true).move() == Kind.CHARGE);
        check("the cloud hangs through that charge's wind-up", ApexMoves.DUST_TICKS >= Kind.DUST_KICK.weight.recovery + BossMoves.REST_TICKS + MoveRules.duration(Kind.CHARGE, MoveRules.Phase.TELL, MoveRules.Tempo.BOSS, false));
        check("with its charge spent it ploughs, but not further than the furrow runs", BossMoves.next(fight(ravager, -1, 1, false, false, 8, null), k -> k == Kind.FURROW).move() == Kind.FURROW
                && BossMoves.next(fight(ravager, -1, 1, false, false, 11, null), k -> k == Kind.FURROW) == null);
        check("a step aside clears the furrow", MoveRules.hits(Kind.FURROW, 0, 0.5, 8, 0, 1.6, 0.3, true) && !MoveRules.hits(Kind.FURROW, 0, 1.5, 8, 0, 1.6, 0.3, true)
                && !MoveRules.hits(Kind.FURROW, 0, 0, -3, 0, 1.6, 0.3, true));
        check("the whirl reaches all round, can be braced, and the dust harms nobody", MoveRules.hits(Kind.WHIRL, 0, 0, -3, 0, 1.6, 0.3, true) && MoveRules.hits(Kind.WHIRL, 0, 0, 3, 0, 1.6, 0.3, true)
                && !BossPhases.red(Kind.WHIRL) && BossPhases.red(Kind.FURROW) && MoveRules.shape(Kind.DUST_KICK).damage() == 0);
        boolean beside = true;
        for (int side = 0; side < ApexMoves.SIDES; side++) for (int[] b : ApexMoves.rubble(side)) beside &= (b[0] < 0 || b[0] > 1 || b[2] < 0 || b[2] > 1) && b[1] >= 0 && b[1] < 2;
        check("rubble lies beside the pillar, two high", beside);
        check("every apex has a side its parts don't armour, or a hide of its own", everyApexHasAnOpenSide());
        check("Highwing is never up for more than 4 seconds, relaxed or not", MoveRules.duration(Kind.CHARGE, MoveRules.Phase.TELL, MoveRules.Tempo.BOSS, true)
                + dev.primordia.core.companion.WaterAndAir.DIVE_MAX_TICKS <= dev.primordia.core.companion.WaterAndAir.AIR_MAX_TICKS);
        check("the pull is red, harmless, and stepped out of by the pack", BossPhases.red(Kind.PULL) && MoveRules.shape(Kind.PULL).damage() == 0 && MoveRules.wide(Kind.PULL));
        check("each player after the first makes it 80% tougher", BossPhases.toughness(0) == 0 && BossPhases.toughness(1) == 0
                && Math.abs(BossPhases.toughness(3) - 1.6) < 1e-9);
        check("a real part is a few good blows, not one", BossPhases.COUNTS >= 0.03 && BossPhases.COUNTS <= 0.1);
    }

    private static boolean solid(String[] rows, int x, int z) {
        int row = z + rows.length / 2, col = x + rows[0].length() / 2;
        return row >= 0 && row < rows.length && col >= 0 && col < rows[0].length() && rows[row].charAt(col) == '#';
    }

    /** Whether someone in the middle of this floor, which goes this many blocks down, is on a column. */
    private static boolean column(int deep, String... rows) {
        return BossReach.column((x, y, z) -> y <= -deep || solid(rows, x, z));
    }

    static void bossAnswersPerchesAndLeashes() {
        check("its hide closes after 3 seconds with no way", BossReach.closed(60) && !BossReach.closed(59));
        check("a flier within its leap is in reach", BossReach.reachesFlier(12) && !BossReach.reachesFlier(12.1));
        check("giants quake, and apexes with stout legs", BossReach.quakes(true, false, false) && BossReach.quakes(false, true, true)
                && !BossReach.quakes(false, true, false) && !BossReach.quakes(false, false, true));
        check("a post is a column, and two by two", column(3, ".....", ".....", "..#..", ".....", ".....") && column(3, ".....", ".....", "..##.", "..##.", "....."));
        check("three wide isn't, nor a wall", !column(3, ".....", ".....", ".###.", ".....", ".....") && !column(3, "..#..", "..#..", "..#..", "..#..", "..#.."));
        check("nor a single block on the ground", !column(1, ".....", ".....", "..#..", ".....", "....."));
        check("an alpha turns back past 32 blocks", BossReach.tooFar(32.5) && !BossReach.tooFar(32));
        var stomper = List.of(Kind.SNAP, Kind.STOMP, Kind.CHARGE);
        var perched = new BossMoves.Fight(stomper, 12, 4, false, MoveRules.Zone.FRONT, false, 6, Kind.QUAKE, false, true, false);
        var c = BossMoves.next(perched, k -> true);
        check("someone on a column comes first, even twice running", c.why() == BossMoves.Why.PERCH && c.move() == Kind.QUAKE);
        check("but not while the quake recharges", BossMoves.next(perched, k -> k != Kind.QUAKE).move() != Kind.QUAKE);
        check("a giant's head stays down after a quake too", BossHide.rest(Body.GIANT, Kind.QUAKE) == 40);
    }

    private static boolean everyApexHasAnOpenSide() {
        var data = java.nio.file.Path.of("src/main/resources/data/primordia");
        try (var designs = java.nio.file.Files.list(data.resolve("apex"))) {
            for (var design : designs.toList()) {
                if (List.of("badlands.json", "snowy.json", "soul_sand.json").contains(design.getFileName().toString())) continue; // BossHide.Body
                boolean front = false, rear = false;
                var parts = java.util.regex.Pattern.compile("primordia:([a-z_]+)").matcher(java.nio.file.Files.readString(design));
                while (parts.find()) {
                    var part = data.resolve("parts/" + parts.group(1) + ".json");
                    if (!java.nio.file.Files.exists(part)) continue; // its pattern, not a part
                    String json = java.nio.file.Files.readString(part).replace(" ", "");
                    front |= json.contains("\"guard\":\"front\"");
                    rear |= json.contains("\"guard\":\"rear\"");
                }
                if (front && rear) return false;
            }
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    static void bossAnswersHealersAndTurtles() {
        var heals = HealerRules.heals();
        check("two heals in 10 seconds mark a healer", !heals.add(100) && heals.add(300));
        check("and the count starts again", !heals.add(340));
        check("one splash on three friends is one heal", !HealerRules.heals().add(0) && !heals.add(345) && !heals.add(369) && heals.add(370));
        check("two further apart don't", !heals.add(1000) && !heals.add(1201));
        check("a count goes stale", !heals.over(1401) && heals.over(1402));
        var braced = HealerRules.braced();
        check("a fan of quills is one braced hit, two in 6 seconds are enough", !braced.add(0) && !braced.add(4) && braced.add(120));
        var moves = List.of(Kind.SNAP, Kind.CRUNCH, Kind.POUNCE);
        check("it leaps at a healer, or charges, or bites one beside it", BossMoves.closeIn(moves, false, 6, k -> true) == Kind.POUNCE
                && BossMoves.closeIn(moves, false, 6, k -> k != Kind.POUNCE) == Kind.CHARGE && BossMoves.closeIn(moves, true, 2, k -> true) == Kind.CRUNCH);
        var turtle = new BossMoves.Fight(moves, 12, 4, true, MoveRules.Zone.FRONT, false, 2, null, false, false, true);
        var jawless = new BossMoves.Fight(List.of(Kind.SNAP), -1, 1, true, MoveRules.Zone.FRONT, false, 2, null, false, false, true);
        check("a raised guard is crunched, or shoved without the jaws", BossMoves.next(turtle, k -> true).move() == Kind.BREAK_CRUNCH
                && BossMoves.next(jawless, k -> true).move() == Kind.SHOVE);
        for (Kind k : List.of(Kind.BREAK_CRUNCH, Kind.SHOVE)) {
            var out = EvadeRules.meet(k, true, true, EvadeRules.Build.PLAIN, 80, false);
            check(k + " can't be parried and takes all the stamina", out.result() == EvadeRules.Result.BROKEN && out.cost() == 80);
        }
    }

    static void bossPicksItsMoveInOrder() {
        var all = List.of(Kind.SNAP, Kind.SPIT, Kind.ROAR, Kind.CHARGE, Kind.CRUNCH, Kind.STOMP, Kind.TAIL_SLAM);
        var plain = List.of(Kind.SNAP, Kind.CRUNCH);
        var c = BossMoves.next(fight(all, 12, 4, true, false, 2, null), k -> true);
        check("a shooter comes before a crowd, answered with a shot", c.why() == BossMoves.Why.SHOOTER && c.move() == Kind.SPIT);
        check("with no shot, or too far for one, by a charge", BossMoves.next(fight(plain, 12, 0, true, false, 2, null), k -> true).move() == Kind.CHARGE
                && BossMoves.next(fight(all, 30, 0, true, false, 2, null), k -> true).move() == Kind.CHARGE);
        var quills = List.of(Kind.SNAP, Kind.QUILL_FAN);
        check("any kind of shot answers, or a charge while it recharges", BossMoves.next(fight(quills, 12, 0, true, false, 2, null), k -> true).move() == Kind.QUILL_FAN
                && BossMoves.next(fight(quills, 12, 0, true, false, 2, null), k -> k != Kind.QUILL_FAN).move() == Kind.CHARGE);
        c = BossMoves.next(fight(all, -1, 3, true, false, 2, null), k -> true);
        check("three foes close by are a crowd: an area move", c.why() == BossMoves.Why.CROWD && c.move() == Kind.STOMP);
        check("two aren't", BossMoves.next(fight(all, -1, 2, true, false, 2, null), k -> k != Kind.ROAR).why() == BossMoves.Why.TARGET);
        c = BossMoves.next(fight(plain, -1, 5, true, false, 2, null), k -> true);
        check("a body with no area move fights its target", c.why() == BossMoves.Why.TARGET && c.move() == Kind.CRUNCH);
        check("someone behind gets the tail", BossMoves.next(fight(all, -1, 1, true, true, 2, null), k -> true).move() == Kind.TAIL_SLAM);
        check("from afar it charges, or spits while that recharges", BossMoves.next(fight(all, -1, 1, false, false, 8, null), k -> true).move() == Kind.CHARGE
                && BossMoves.next(fight(all, -1, 1, false, false, 8, null), k -> k != Kind.CHARGE).move() == Kind.SPIT);
        check("too far for anything, it comes closer", BossMoves.next(fight(all, -1, 1, false, false, 30, null), k -> true) == null);
        boolean repeats = false;
        Kind last = null;
        for (int i = 0; i < 200; i++) {
            boolean near = i % 7 > 2;
            var n = BossMoves.next(fight(all, -1, i % 4, near, i % 5 == 0, near ? 2 : 8, last), k -> true);
            if (n == null) continue;
            repeats |= n.move() == last;
            last = n.move();
        }
        check("never the same move twice running", !repeats);
        check("but a plain snap fills in while the rest recharges", BossMoves.next(fight(plain, -1, 1, true, false, 2, Kind.SNAP), k -> k == Kind.SNAP).move() == Kind.SNAP);
        check("and a body that can only spit from afar may spit again",
                BossMoves.next(fight(List.of(Kind.SNAP, Kind.SPIT), -1, 1, false, false, 8, Kind.SPIT), k -> true).move() == Kind.SPIT);
    }

    // ---- stuck ladder ------------------------------------------------------------------------------------

    static List<Step> run(StuckLadder l, long goal, double distance, boolean moved, int checks) {
        List<Step> out = new ArrayList<>();
        for (int i = 0; i < checks; i++) {
            Step s = l.check(goal, distance, moved);
            if (s != Step.NONE) out.add(s);
        }
        return out;
    }

    static void ladderClimbsInOrder() {
        StuckLadder l = new StuckLadder();
        List<Step> steps = run(l, 99, 20, false, StuckLadder.GIVE_UP_AT);
        check("climbs skip, pit, hop, repath, hop, teleport, give up: " + steps, steps.equals(List.of(
                Step.SKIP_NODE, Step.PIT_CHECK, Step.HOP_ASIDE, Step.REPATH, Step.HOP_ASIDE, Step.TELEPORT, Step.GIVE_UP)));
        StuckLadder m = new StuckLadder();
        run(m, 99, 20, false, StuckLadder.HOP_AT);
        boolean first = m.hopLeft();
        run(m, 99, 20, false, StuckLadder.HOP_AGAIN_AT - StuckLadder.HOP_AT);
        check("the two hops go to opposite sides", first != m.hopLeft());
        check("no goal, no steps", run(new StuckLadder(), 0, 0, false, 50).isEmpty());
    }

    static void ladderResetsOnProgress() {
        StuckLadder l = new StuckLadder();
        run(l, 7, 30, false, StuckLadder.HOP_AT);
        check("stalled to the hop", l.stalls() == StuckLadder.HOP_AT);
        l.check(7, 29, true);
        check("moving closer resets the ladder", l.stalls() == 0);
        List<Step> again = run(l, 7, 29, false, StuckLadder.SKIP_AT);
        check("and it starts from the bottom: " + again, again.equals(List.of(Step.SKIP_NODE)));
        l.escaped();
        check("escaping resets it too", l.stalls() == 0);
    }

    static void ladderCatchesCircling() {
        StuckLadder l = new StuckLadder();
        // Moving every check but never getting closer: counts as progress at first, as stuck after CIRCLING_CHECKS.
        List<Step> early = run(l, 5, 12, true, StuckLadder.CIRCLING_CHECKS - 1);
        check("pacing is fine for a while", early.isEmpty());
        List<Step> late = run(l, 5, 12, true, StuckLadder.SKIP_AT + 1);
        check("pacing without getting closer climbs the ladder: " + late, late.contains(Step.SKIP_NODE));
        StuckLadder m = new StuckLadder();
        boolean quiet = true;
        for (int i = 0; i < 200; i++) quiet &= m.check(5, 200 - i, true) == Step.NONE;
        check("walking steadily closer never trips it", quiet);
    }

    static void ladderRestsAfterGivingUp() {
        StuckLadder l = new StuckLadder();
        run(l, 3, 40, false, StuckLadder.GIVE_UP_AT);
        check("resting after giving up", l.resting());
        check("quiet while resting", run(l, 3, 40, false, StuckLadder.REST_CHECKS).isEmpty());
        List<Step> after = run(l, 3, 40, false, StuckLadder.SKIP_AT);
        check("then tries again from the bottom: " + after, after.equals(List.of(Step.SKIP_NODE)));
    }

    static void ladderStartsFreshOnANewGoal() {
        StuckLadder l = new StuckLadder();
        run(l, 3, 40, false, StuckLadder.GIVE_UP_AT);
        List<Step> fresh = run(l, 4, 40, false, StuckLadder.SKIP_AT);
        check("a new goal ends the rest and starts at the bottom: " + fresh, fresh.equals(List.of(Step.SKIP_NODE)) && !l.resting());
    }

    // ---- eased HUD values --------------------------------------------------------------------------------

    static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    static void easedSnapsFirstThenEases() {
        Eased e = new Eased().update(0.4, 0);
        check("the first value snaps", near(e.shown(), 0.4) && !e.moving());
        e.update(0.4, 1000);
        check("no change, no movement", near(e.shown(), 0.4));
        e.update(0.8, 1016);
        check("one frame later it is on its way, not there", e.shown() > 0.4 && e.shown() < 0.8);
        for (long t = 1032; t <= 2000; t += 16) e.update(0.8, t);
        check("within a second it arrives", near(e.shown(), 0.8) && !e.moving());
        Eased lag = new Eased().update(0, 0);
        lag.update(1, 60_000); // a long pause (a menu, a lag spike) moves at most a quarter second's worth
        check("a long gap doesn't jump to the end", lag.shown() < 1);
    }

    static void easedLossHoldsATrail() {
        Eased e = new Eased().update(1.0, 0);
        e.update(0.3, 100);
        check("a loss drops the bar at once", near(e.shown(), 0.3));
        check("and leaves a trail where it was", near(e.trail(), 1.0));
        e.update(0.3, 100 + Eased.HOLD_MS - 20);
        check("the trail holds", near(e.trail(), 1.0));
        for (long t = 100 + Eased.HOLD_MS; t < 3000; t += 16) e.update(0.3, t);
        check("then drains to the bar", near(e.trail(), 0.3) && !e.moving());
    }

    static void easedGainLeadsWithATrail() {
        Eased e = new Eased().update(0.2, 0);
        e.update(0.9, 16);
        check("a gain shows its trail at the new value", near(e.trail(), 0.9));
        check("while the bar fills up toward it", e.shown() > 0.2 && e.shown() < 0.9);
        for (long t = 32; t < 2000; t += 16) e.update(0.9, t);
        check("bar and trail meet", near(e.shown(), 0.9) && near(e.trail(), 0.9));
    }

    static void ebbFadesAwayInsteadOfDropping() {
        Ebb e = new Ebb();
        check("it comes on as told", near(e.update(1, 1000), 1));
        double before = 1, most = 0;
        for (long t = 1016; t <= 1160; t += 16) {
            double now = e.update(0, t);
            most = Math.max(most, before - now);
            before = now;
        }
        check("no frame drops far", most < 0.08);
        check("a moment later it is still there", before > 0.4 && before < 0.7);
        check("it comes back from where it was, with no dip", e.update(0.9, 1192) == 0.9);
        for (long t = 1208; t <= 4000; t += 16) e.update(0, t);
        check("and in the end it is gone", e.update(0, 4016) == 0);
    }

    static void easedFlashFades() {
        Eased e = new Eased().update(1, 0);
        check("no glow before a flash", e.glow(0) == 0);
        e.flash(1000);
        check("full glow at the flash", near(e.glow(1000), 1));
        check("half way through", near(e.glow(1000 + Eased.FLASH_MS / 2), 0.5));
        check("gone after", e.glow(1000 + Eased.FLASH_MS) == 0);
    }

    // ---- status board --------------------------------------------------------------------------------------

    static void statusShowsTheMostUrgent() {
        StatusBoard b = new StatusBoard();
        check("empty shows nothing", b.top().isNone());
        check("hungry shows", b.set(Reason.HUNGRY) && b.top().reason() == Reason.HUNGRY);
        check("blocking beats pending", b.set(Reason.CANT_REACH) && b.top().reason() == Reason.CANT_REACH);
        check("ties go to the earlier reason", b.set(Reason.NEEDS_ITEM, "minecraft:oak_planks") && b.top().reason() == Reason.NEEDS_ITEM);
        check("detail kept", b.top().detail().equals("minecraft:oak_planks"));
        check("clearing a hidden-behind reason changes nothing shown", !b.clear(Reason.HUNGRY));
        check("setting it again changes nothing shown", !b.set(Reason.HUNGRY));
        b.clear(Reason.NEEDS_ITEM);
        b.clear(Reason.CANT_REACH);
        check("falls back to the pending one", b.top().reason() == Reason.HUNGRY);
        check("lang key", Reason.CANT_REACH.key().equals("primordia.status.cant_reach"));
    }

    static void statusRoundTrips() {
        var e = new StatusBoard.Entry(Reason.NEEDS_ITEM, "minecraft:oak_planks");
        check("encode/decode with detail", StatusBoard.Entry.decode(e.encode()).equals(e));
        var h = new StatusBoard.Entry(Reason.HUNGRY, "");
        check("encode/decode without detail", StatusBoard.Entry.decode(h.encode()).equals(h));
        check("none encodes empty", StatusBoard.Entry.NONE.encode().isEmpty() && StatusBoard.Entry.decode("").isNone());
        check("unknown reason from a newer version shows nothing", StatusBoard.Entry.decode("DANCING|x").isNone());
    }

    // ---- crowd voices --------------------------------------------------------------------------------------

    static void crowdCapsNearbyCalls() {
        Crowd c = new Crowd();
        int allowed = 0;
        for (int i = 0; i < 10; i++) if (c.allow("overworld", i, 64, 0, 100)) allowed++;
        check("only " + Crowd.MAX_NEARBY + " of a packed herd call at once", allowed == Crowd.MAX_NEARBY);
        check("a creature far away still calls", c.allow("overworld", 100, 64, 0, 100));
        check("so does one in another dimension", c.allow("nether", 0, 64, 0, 100));
        check("the herd calls again after the window", c.allow("overworld", 0, 64, 0, 100 + Crowd.WINDOW_TICKS));
        check("old calls are forgotten", c.remembered() == 1);
    }

    // ---- look focus ----------------------------------------------------------------------------------------

    static void lookFocusDwellsAndLingers() {
        LookFocus f = new LookFocus();
        f.update(7, 0);
        check("a glance shows nothing", f.shown() == LookFocus.NOTHING);
        f.update(7, LookFocus.DWELL_MS);
        check("a held look shows the card", f.shown() == 7 && f.alpha(LookFocus.DWELL_MS) == 0);
        long in = LookFocus.DWELL_MS + LookFocus.FADE_MS;
        f.update(7, in);
        check("faded in", f.alpha(in) == 1);
        f.update(LookFocus.NOTHING, in + 10);
        check("lingers after looking away", f.shown() == 7 && f.alpha(in + 10 + LookFocus.LINGER_MS / 2) == 1);
        f.update(7, in + 20);
        check("looking back keeps it", f.alpha(in + 20 + LookFocus.LINGER_MS * 2) == 1);
        f.update(9, in + 30);
        f.update(9, in + 30 + LookFocus.DWELL_MS);
        check("moving to another creature swaps with no fade", f.shown() == 9 && f.alpha(in + 30 + LookFocus.DWELL_MS) == 1);
        long gone = in + 1000;
        f.update(LookFocus.NOTHING, gone);
        f.update(LookFocus.NOTHING, gone + LookFocus.LINGER_MS + LookFocus.FADE_MS);
        check("gone after linger and fade", f.shown() == LookFocus.NOTHING);

        // A boss whose bar is up is told of once.
        var once = new dev.primordia.core.anim.FirstLook();
        var boss = new java.util.UUID(1, 2);
        long at = 0;
        check("a boss's label shows as they meet", once.look(boss, at) == 1);
        for (; at <= 2000; at += 20) once.look(boss, at);
        check("it can be read, and looking away keeps the rest of it", once.look(boss, at) == 1 && once.look(boss, at + 60_000) == 1);
        for (at += 60_000; at <= 64_200; at += 20) once.look(boss, at);
        check("then it goes, and stays gone at the next look", once.look(boss, at) == 0 && once.look(boss, at + 600_000) == 0);
        check("another boss is told of in its turn", once.look(new java.util.UUID(1, 3), at) == 1);

        // Where the label stands: over the head, whole on the screen, and never on the crosshair.
        double w = 480, h = 270, top = 3;
        LabelSpot over = LabelSpot.over(200, 100, 80, 32, w, h, top);
        check("the label ends where the head begins", over.x() == 200 && over.y() == 68);
        check("a head over the top of the screen leaves it under what hangs there", LabelSpot.over(200, -50, 80, 32, w, h, 20).y() == 20);
        check("a head at the edge keeps the label whole", LabelSpot.over(-30, 100, 80, 32, w, h, top).x() == 44 && LabelSpot.over(900, 100, 80, 32, w, h, top).x() == 436);
        check("a small creature underfoot leaves the crosshair free", LabelSpot.over(240, 200, 80, 32, w, h, top).y() + 32 == h / 2 - LabelSpot.CROSSHAIR);
        LabelSpot behind = LabelSpot.over(Double.NaN, Double.NaN, 80, 32, w, h, top);
        check("one behind the camera has it at the top middle", behind.x() == w / 2 && behind.y() == top);
        check("the lines beside it stay on the screen", LabelSpot.beside(300, 100, w) == 300 && LabelSpot.beside(470, 100, w) == 376);
        check("they start under the label and end over the hotbar", LabelSpot.besideTop(90, 60, h) == 105 && LabelSpot.besideTop(130, 60, h) == 130 && LabelSpot.besideTop(20, 180, h) == 34);
    }

    // ---- tooltip wrapping ----------------------------------------------------------------------------------

    static void wrapBreaksAtSpaces() {
        List<String> l = Wrap.lines("Right-click a block to place the plan where you look", 20);
        boolean fits = true;
        for (String s : l) fits &= s.length() <= 20;
        check("lines fit", fits && l.size() == 3);
        check("words kept whole", String.join(" ", l).equals("Right-click a block to place the plan where you look"));
        check("a long word gets its own line", Wrap.lines("a supercalifragilistic b", 10).size() == 3);
        check("short text is one line", Wrap.lines("Hungry", 42).equals(List.of("Hungry")));
    }

    static void toastsStayLongEnoughToRead() {
        check("a short find stays the minimum", Notice.showMs(10, Notice.Rank.FIND) == Notice.MIN_MS);
        check("a line of news is quicker", Notice.showMs(17, Notice.Rank.NEWS) == Notice.NEWS_MS);
        check("a long toast stays longer", Notice.showMs(150, Notice.Rank.FIND) > Notice.MIN_MS + 4000);
        check("no toast stays forever", Notice.showMs(5000, Notice.Rank.FIND) == Notice.MAX_MS);
        check("danger stays longer", Notice.showMs(10, Notice.Rank.DANGER) > Notice.showMs(10, Notice.Rank.FIND));
        check("ranks from groups", Notice.rank("town", false) == Notice.Rank.NEWS && Notice.rank("civ.toast.city_won", false) == Notice.Rank.FIND
                && Notice.rank("part_found", false) == Notice.Rank.FIND && Notice.rank("part_found", true) == Notice.Rank.DANGER && Notice.rank("alert.raid", false) == Notice.Rank.DANGER);
        check("a level has its own place", Notice.rank("evolution_level", false) == Notice.Rank.LEVEL && Notice.rank("alert.raid", true) == Notice.Rank.DANGER);
    }

    static void aMessageHasAHeadline() {
        check("its first sentence", java.util.Arrays.equals(Notice.headline("Raiders burn a hut. Drive them off!"), new String[]{"Raiders burn a hut", "Drive them off!"}));
        check("a short one is all headline", java.util.Arrays.equals(Notice.headline("Something huge stirs in the lair..."), new String[]{"Something huge stirs in the lair...", ""}));
        check("a long one has none", Notice.headline("x".repeat(80)).length == 2 && Notice.headline("x".repeat(80))[0].isEmpty());
    }

    /** Each message that waits at the edge of the screen is one the game has, so that renaming one can't quietly lose it. */
    static void newsThatWaitsHasWords() {
        String words;
        try {
            words = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        for (String key : Keeps.KEYS.keySet()) check(key + " is a message", words.contains('"' + Keeps.PREFIX + key + '"'));
        check("a war waits", Keeps.of("primordia.msg.civ.town_war.declared").orElseThrow() == Keeps.Kind.WAR);
        check("other news doesn't", Keeps.of("primordia.msg.civ.heroes.none").isEmpty() && Keeps.of("civ.town_war.declared").isEmpty());
    }

    static void popUpsNeverCrowdTheScreen() {
        PopUps<String> ups = new PopUps<>();
        for (int i = 0; i < 5; i++) ups.add("news" + i, Notice.Rank.NEWS, "n" + i, 4000);
        check("three show and two are counted", ups.side().size() == 3 && ups.more() == 2);
        ups.add("part", Notice.Rank.FIND, "club", 6000);
        check("a find takes the place of news", ups.side().stream().filter(PopUps.Item::stays).count() == 3 && ups.side().stream().anyMatch(i -> i.what.equals("club")) && ups.more() == 3);
        check("one of a kind takes its place", !ups.add("part", Notice.Rank.FIND, "horn", 6000) && ups.side().stream().anyMatch(i -> i.what.equals("horn") && i.count == 2));
        for (int t = 0; t < 100; t++) ups.pass(100, true, true);
        check("what is covered waits", ups.side().stream().filter(PopUps.Item::stays).count() == 3);
        for (int t = 0; t < 60; t++) ups.pass(100, false, false);
        check("news goes before the find", ups.side().size() == 1);
        for (int t = 0; t < 30; t++) ups.pass(100, false, false);
        check("then all of them", ups.side().isEmpty() && ups.more() == 0);
        ups.add("a", Notice.Rank.DANGER, "first", 9000);
        ups.add("b", Notice.Rank.DANGER, "second", 9000);
        for (int t = 0; t < 57; t++) ups.pass(100, true, false);
        check("a second danger has its turn soon, and over anything", ups.danger().what.equals("second"));
        PopUps<String> tall = new PopUps<>();
        tall.add("won", Notice.Rank.FIND, "won", 6000);
        tall.add("body", Notice.Rank.FIND, "body", 6000);
        tall.side().stream().filter(i -> i.what.equals("body")).forEach(i -> i.waits = true);
        for (int t = 0; t < 100; t++) tall.pass(100, false, false);
        check("one without room waits for it with all its time", tall.side().size() == 1 && tall.side().iterator().next().age == 0 && tall.side().iterator().next().stays());
        tall.side().iterator().next().waits = false;
        for (int t = 0; t < 100; t++) tall.pass(100, false, false);
        check("then it has its turn", tall.side().isEmpty());
        // A window of 427 by 240 with two messages of two lines: the line of the action bar begins at 63 and would end at 177.
        ChatRows chat = new ChatRows(200, 9, new int[]{290, 310, 290, 310});
        check("a line keeps above the chat it would cross", chat.clear(177, 63) == 161);
        check("and in its place where the chat is short", new ChatRows(200, 9, new int[]{290, 310}).clear(177, 63) == 177 && ChatRows.NONE.clear(177, 63) == 177);
        check("or doesn't reach it", new ChatRows(200, 9, new int[]{40, 40, 40, 40, 40}).clear(177, 63) == 177);
        check("lines that have faded are not in its way", new ChatRows(200, 9, new int[]{290, 310, 0, 0}).clear(177, 63) == 177);
    }

    // ---- round 2: runs, pulse, settle, narration ------------------------------------------------------------

    static void easedGlidesThroughASteadyRun() {
        Eased e = new Eased().update(0, 0);
        double target = 0;
        for (long t = 1000; t <= 3000; t += 16) { // a server update of +0.1 every second, frames every 16 ms
            if (t % 1000 < 16) target += 0.1;
            e.update(target, t);
        }
        check("a steady run is timed", e.inRun());
        Eased f = new Eased().update(0, 0);
        target = 0;
        double atHalf = -1, before = 0;
        for (long t = 1000; t <= 4000; t += 16) {
            if (t % 1000 < 16) { before = target; target += 0.1; }
            f.update(target, t);
            if (t >= 3500 && atHalf < 0) atHalf = f.shown();
        }
        check("half way between updates the bar is still moving (" + atHalf + ")", atHalf > before + 0.02 && atHalf < before + 0.1 - 0.02);
    }

    static void easedLoneGainStillEases() {
        Eased e = new Eased().update(0, 0);
        e.update(0.5, 10_000);
        check("a lone gain is not a run", !e.inRun());
        for (long t = 10_016; t < 11_000; t += 16) e.update(0.5, t);
        check("and arrives", near(e.shown(), 0.5));
        e.update(0.3, 11_000);
        check("a loss ends any run", !e.inRun() && near(e.shown(), 0.3));
    }

    static void pulseRisesHoldsAndRests() {
        check("starts at nothing", Eased.pulse(0) == 0);
        check("full at the middle", Eased.pulse(Eased.PULSE_MS / 2) == 1);
        check("rests near the ends", Eased.pulse(Eased.PULSE_MS / 16) == 0);
        check("repeats", Eased.pulse(Eased.PULSE_MS / 2) == Eased.pulse(Eased.PULSE_MS * 3 / 2));
        boolean inRange = true;
        for (long t = 0; t < 3200; t += 7) inRange &= Eased.pulse(t) >= 0 && Eased.pulse(t) <= 1;
        check("always 0 to 1", inRange);
    }

    static void settleGrowsAtOnceShrinksLate() {
        Settle s = new Settle();
        check("first size is taken", s.size(40, 0) == 40);
        check("grows at once", s.size(50, 10) == 50);
        check("doesn't shrink at once", s.size(40, 20) == 50);
        check("still not before the wait", s.size(40, 20 + Settle.SHRINK_AFTER_MS - 1) == 50);
        check("shrinks once the smaller size held", s.size(40, 20 + Settle.SHRINK_AFTER_MS) == 40);
        s.size(30, 1000);
        check("a flicker back up resets the wait", s.size(40, 1100) == 40 && s.size(30, 1200) == 40 && s.size(30, 1200 + Settle.SHRINK_AFTER_MS - 1) == 40);
    }

    static void narrationSkipsRepeatsAndBursts() {
        Narration n = new Narration();
        check("first is read", n.shouldSay("Wild boar", 0));
        check("the same words are not read again", !n.shouldSay("Wild boar", 5000));
        check("new words too soon are skipped", !n.shouldSay("Tribe kin", 100));
        check("new words after the gap are read", n.shouldSay("Tribe kin", 100 + Narration.MIN_GAP_MS));
        check("blank is never read", !n.shouldSay(" ", 99_999));
    }

    static void ladderTrustsADetourAlongThePath() {
        StuckLadder l = new StuckLadder();
        boolean calm = true;
        // A long detour: walking and reaching new nodes, but no closer to the goal for a minute.
        for (int i = 0; i < 120; i++) calm &= l.check(42, 50, true, true) == Step.NONE;
        check("walking along a winding path is never stuck", calm);
        StuckLadder m = new StuckLadder();
        Step last = Step.NONE;
        for (int i = 0; i < StuckLadder.CIRCLING_CHECKS + StuckLadder.TELEPORT_AT + 1; i++) {
            Step s = m.check(42, 50, true, false);
            if (s != Step.NONE) last = s;
        }
        check("moving without new nodes or getting closer still counts as circling", last != Step.NONE);
    }

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }
}
