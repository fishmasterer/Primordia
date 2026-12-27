package dev.primordia.core;

import dev.primordia.core.civ.hero.CaptainRules;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroBook;
import dev.primordia.core.civ.hero.HeroGift;
import dev.primordia.core.civ.hero.HeroPerk;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.hero.HeroSkill;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.PartyWits;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.UnseenFight;
import dev.primordia.core.claim.Claimant;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static dev.primordia.core.CivTests.check;

/** Heroes: what they learn, choose and give ({@link HeroRules}). Run by {@link CivTests}. */
final class HeroTests {
    private HeroTests() {}

    private static final UUID PLAYER = new UUID(7, 1);

    static void run() {
        learning();
        choices();
        howMany();
        caps();
        book();
        mending();
        forHire();
        duties();
        captains();
        wits();
    }

    private static Hero hero(int n) {
        return Hero.named(new UUID(8, n), PLAYER, Hero.Kind.COMPANION, "Pip");
    }

    private static Hero at(int level, HeroSkill... skills) {
        Hero h = hero(1);
        for (HeroSkill s : skills) h = h.withPoints(s, HeroRules.pointsFor(level));
        return h;
    }

    /** One with every skill at the top, who took whichever of each two adds most to something. */
    private static Hero best(HeroGift g) {
        Hero h = at(HeroRules.TOP, HeroSkill.values());
        for (HeroPerk p : HeroPerk.values()) if (p.gives == g) h = HeroRules.choose(h, p).orElse(h);
        return h;
    }

    private static void learning() {
        check("a hero starts at 0", hero(1).level(HeroSkill.LEADING) == 0);
        boolean exact = true;
        for (int l = 1; l <= HeroRules.TOP; l++) exact &= HeroRules.level(HeroRules.pointsFor(l)) == l && HeroRules.level(HeroRules.pointsFor(l) - 1) == l - 1;
        check("each level begins at its points", exact);
        check("nothing goes past the top", at(100, HeroSkill.FIGHTING).withPoints(HeroSkill.FIGHTING, 1 << 30).points(HeroSkill.FIGHTING) == HeroRules.MOST_POINTS);
        check("50 takes about 12 steady days and 100 about 50", (HeroRules.pointsFor(50) + HeroRules.DAY - 1) / HeroRules.DAY == 13 && HeroRules.pointsFor(100) / HeroRules.DAY == 50);
        check("a day teaches so much and no more", HeroRules.learns(1_000, 0) == 1_000 && HeroRules.learns(1_000, 1_000) == 500 && HeroRules.learns(1_000, 1_500) == 0);
        check("halfway to the next level", Math.abs(HeroRules.progress(HeroRules.pointsFor(10) + (HeroRules.pointsFor(11) - HeroRules.pointsFor(10)) / 2) - 0.5) < 0.02 && HeroRules.progress(HeroRules.MOST_POINTS) == 1);
        check("a bigger party teaches more, up to 16", HeroRules.led(0) == 0 && HeroRules.led(8) == 500 && HeroRules.led(16) == 1_000 && HeroRules.led(64) == 1_000);
    }

    private static void choices() {
        boolean two = true;
        Set<String> ids = new HashSet<>();
        for (HeroSkill s : HeroSkill.values()) for (int l : HeroRules.CHOICES) two &= HeroPerk.pair(s, l).size() == 2;
        for (HeroPerk p : HeroPerk.values()) ids.add(p.id());
        check("each skill offers two perks at 50 and two at 100", two && HeroPerk.values().length == 24 && ids.size() == 24);
        check("nothing to choose at 49", HeroRules.open(at(49, HeroSkill.LEADING)).isEmpty() && HeroRules.choose(at(49, HeroSkill.LEADING), HeroPerk.MORE_TENTS).isEmpty());
        Hero h = HeroRules.choose(at(50, HeroSkill.LEADING), HeroPerk.MORE_TENTS).orElseThrow();
        check("one of the two at 50, for good", h.perks().equals(Set.of(HeroPerk.MORE_TENTS)) && HeroRules.open(h).isEmpty() && HeroRules.choose(h, HeroPerk.DRILLMASTER).isEmpty());
        check("not another skill's", HeroRules.choose(at(50, HeroSkill.LEADING), HeroPerk.HAGGLER).isEmpty());
        check("the choice at 50 waits at 100", HeroRules.open(at(100, HeroSkill.LEADING)).size() == 2);
    }

    private static void howMany() {
        List<Hero> own = new ArrayList<>();
        check("one kin and three companions", HeroRules.room(own, Hero.Kind.KIN, 0) == 1 && HeroRules.room(own, Hero.Kind.COMPANION, 0) == 3);
        for (int i = 0; i < 4; i++) own.add(hero(i));
        check("never less than none, and kin are counted apart", HeroRules.room(own, Hero.Kind.COMPANION, 0) == 0 && HeroRules.room(own, Hero.Kind.KIN, 0) == 1);
        check("a name makes room for one more of each", HeroRules.room(own, Hero.Kind.COMPANION, 1) == 0 && HeroRules.most(Hero.Kind.COMPANION, 1) == 4 && HeroRules.most(Hero.Kind.KIN, 1) == 2);
    }

    /** What the best hero there can be gives stays under what keeps the game even. */
    private static void caps() {
        check("their own blows: 40 in a hundred at most", Math.abs(HeroRules.damage(best(HeroGift.DAMAGE), false) - 0.40) < 1e-9);
        check("and 20 against another player's side in peace", HeroRules.damage(best(HeroGift.DAMAGE), true) == 0.20);
        check("recruits: a quarter off at most", HeroRules.gives(best(HeroGift.HIRE), HeroGift.HIRE) == 0.25);
        check("pace: 15 in a hundred at most", HeroRules.gives(best(HeroGift.PACE), HeroGift.PACE) == 0.15);
        check("troops: ten for Leading and up to twelve for perks", HeroRules.troops(RosterRules.party(0, false), List.of(best(HeroGift.TROOPS))) == RosterRules.party(0, false) + 22);
        check("a party never has more than 64", HeroRules.troops(60, List.of(best(HeroGift.TROOPS))) == 64 && HeroRules.troops(64, List.of(best(HeroGift.TROOPS))) == 64);
        Hero one = at(100, HeroSkill.LEADING), other = at(50, HeroSkill.LEADING);
        check("only the best counts, never the sum", HeroRules.best(List.of(one, other, one), HeroGift.TROOPS) == 10 && HeroRules.best(List.of(), HeroGift.TROOPS) == 0);
        check("a governor's gifts are for the place, never the party", HeroRules.best(List.of(best(HeroGift.LOYALTY)), HeroGift.LOYALTY) == 0 && HeroRules.gives(best(HeroGift.LOYALTY), HeroGift.LOYALTY) == 5);
    }

    private static void book() {
        HeroBook b = HeroBook.EMPTY.with(hero(1)).with(hero(2));
        check("in the order they came", b.of(PLAYER).stream().map(Hero::id).toList().equals(List.of(new UUID(8, 1), new UUID(8, 2))) && b.of(new UUID(7, 2)).isEmpty());
        check("the same hero again changes nothing", b.with(hero(1)) == b && b.without(new UUID(8, 9)) == b);
        HeroBook named = b.change(new UUID(8, 1), h -> h.called("Asha"));
        check("a change keeps its place", named.of(PLAYER).getFirst().name().equals("Asha") && named.heroes().size() == 2);
        check("begun once", b.began(PLAYER).begun().contains(PLAYER) && b.began(PLAYER).began(PLAYER).equals(b.began(PLAYER)));
    }

    private static void forHire() {
        boolean two = true, same = true;
        int least = Integer.MAX_VALUE, most = 0;
        for (long i = 0; i < 500; i++) {
            var knows = HeroRules.wanderer(i * 7919);
            two &= knows.size() == 2 && knows.values().stream().allMatch(n -> HeroRules.level(n) >= 10 && HeroRules.level(n) < HeroRules.CHOICES.getFirst());
            same &= knows.equals(HeroRules.wanderer(i * 7919));
            least = Math.min(least, HeroRules.price(knows));
            most = Math.max(most, HeroRules.price(knows));
        }
        check("whoever is for hire knows two skills and no talent, the same each time one looks", two && same);
        check("the better they are the more they ask: " + least + " to " + most, least >= 350 && most <= 475 && least < most);
        check("another comes each week", HeroRules.time(6) == 0 && HeroRules.time(7) == 1);
        check("more is paid for goods, but not for what was bought there that day", HeroRules.bonus(1_000, 0, 0.15) == 150 && HeroRules.bonus(1_000, 1_000, 0.15) == 0 && HeroRules.bonus(1_000, 600, 0.10) == 40);
        Hero h = hero(1).learnt(HeroSkill.LEADING, 400, 3).learnt(HeroSkill.LEADING, 300, 3);
        check("what a day taught is counted for that day only", h.points(HeroSkill.LEADING) == 700 && h.today().of(HeroSkill.LEADING, 3) == 700 && h.today().of(HeroSkill.LEADING, 4) == 0);
    }

    private static void mending() {
        Squad s = Squad.levies(new UUID(9, 1), 20, new UUID(9, 2), new Claimant(Claimant.SETTLEMENT, new UUID(9, 3))).withHurt(java.util.Collections.nCopies(12, 10L));
        int plain = RosterRules.mended(s, 1, false).fit(1), helped = RosterRules.mended(s, 1, false, 0.5).fit(1);
        check("a hero who heals mends more of the hurt: " + plain + " and " + helped, plain > 8 && helped > plain && helped <= 20);
    }

    private static void duties() {
        List<Duty> all = List.of(Duty.FOLLOW, Duty.guard(-30_000, 12), Duty.of(Duty.Kind.PATROL, new UUID(3, 4)), Duty.of(Duty.Kind.ESCORT, new UUID(-5, 6)), Duty.of(Duty.Kind.GOVERN, new UUID(1, 2)));
        check("a duty is asked for as it is, in 64 letters", all.stream().allMatch(d -> Duty.asked(d.asked()).equals(java.util.Optional.of(d)) && d.asked().length() <= 64));
        check("nonsense asks for nothing", java.util.stream.Stream.of("", "guard", "guard:1", "guard:a,b", "patrol:x", "lead", "guard:99999999999,1").allMatch(x -> Duty.asked(x).isEmpty()));
        check("who governs leads no party", !Duty.Kind.GOVERN.leads() && !Duty.Kind.NONE.leads() && Duty.Kind.GUARD.leads());
        HeroBook b = HeroBook.EMPTY.with(hero(1)).change(new UUID(8, 1), h -> h.on(Duty.FOLLOW));
        check("a hero keeps a duty through all else that changes", b.of(PLAYER).getFirst().learnt(HeroSkill.LEADING, 10, 1).called("Asha").duty().equals(Duty.FOLLOW));
    }

    private static PartyWits.Other other(double x, double strength, double pace, boolean comes) {
        return new PartyWits.Other(java.util.UUID.randomUUID(), x, 0, strength, pace, comes);
    }

    private static PartyWits.Act wits(PartyWits.Other own, List<PartyWits.Other> friends, boolean runs, PartyWits.Other... foes) {
        return PartyWits.decide(own, friends, friends, List.of(foes), own.x(), own.z(), CaptainRules.KEEPS, runs, false);
    }

    /** What a captain makes of armies near them, as Bannerlord's lords do. */
    private static void wits() {
        var own = other(0, 100, 4.3, false);
        var none = List.<PartyWits.Other>of();
        check("nobody near, nothing to do", wits(own, none, true).what() == PartyWits.What.CARRY_ON);
        check("a weaker one who comes here is met", wits(own, none, true, other(100, 60, 4.3, true)).what() == PartyWits.What.ATTACK);
        check("one as fast who goes elsewhere is let go", wits(own, none, true, other(100, 60, 4.3, false)).what() == PartyWits.What.CARRY_ON);
        check("a slower one is run down", wits(own, none, true, other(100, 60, 3.2, false)).what() == PartyWits.What.ATTACK);
        check("one close by is fought whatever its pace", wits(own, none, true, other(20, 60, 6, false)).what() == PartyWits.What.ATTACK);
        check("nobody goes further than they keep", wits(own, none, true, other(CaptainRules.KEEPS + 1, 60, 1, true)).what() == PartyWits.What.CARRY_ON);
        check("equals pass each other by", wits(own, none, true, other(40, 98, 4.3, true)).what() == PartyWits.What.CARRY_ON);
        check("a stronger one far off is none of theirs", wits(own, none, true, other(90, 300, 4.3, true)).what() == PartyWits.What.CARRY_ON);
        check("a stronger one close by is run from", wits(own, none, true, other(40, 200, 4.3, false)).what() == PartyWits.What.FLEE);
        check("unless they go with somebody", wits(own, none, false, other(40, 200, 4.3, false)).what() == PartyWits.What.CARRY_ON);
        check("two who are weaker each, but not together", wits(own, none, true, other(20, 80, 4.3, true), other(30, 80, 4.3, true)).what() == PartyWits.What.FLEE);
        check("a friend beside them tips it", wits(own, List.of(other(-10, 150, 4.3, false)), true, other(20, 200, 4.3, true)).what() == PartyWits.What.ATTACK);
        check("one too far to help doesn't", wits(own, List.of(other(-90, 150, 4.3, false)), true, other(20, 200, 4.3, true)).what() == PartyWits.What.FLEE);
        check("strength fades with the way", PartyWits.beside(PartyWits.TOGETHER) == 1 && PartyWits.beside(PartyWits.SEES) == 0 && Math.abs(PartyWits.beside(48) - 0.5) < 1e-9);

        var foe = other(40, 200, 4.3, false);
        double[] home = PartyWits.away(own, List.of(foe), List.of(new double[] {-200, 0}, new double[] {100, 0})), wild = PartyWits.away(own, List.of(foe), List.of(new double[] {100, 0}));
        check("they run home, not past the foe", home[0] == -200 && home[1] == 0);
        check("and with nowhere safe, straight away from it", wild[0] < -PartyWits.SEES + 1 && Math.abs(wild[1]) < 1e-6);
        check("an army is coming to what lies on its way, not to what is behind it", PartyWits.passes(0, 0, 1000, 0, 500, 40) && !PartyWits.passes(0, 0, 1000, 0, 500, 60) && !PartyWits.passes(0, 0, 1000, 0, -100, 0));
        check("a third hurt or half gone is worn, and home until nearly all are well", PartyWits.worn(12, 8, 12) && !PartyWits.worn(12, 9, 12) && PartyWits.worn(5, 5, 11) && !PartyWits.worn(6, 6, 12) && PartyWits.mending(9, 8) && !PartyWits.mending(10, 9));
        check("a garrison keeps half its places filled", PartyWits.spares(20, 24) == 8 && PartyWits.spares(12, 24) == 0 && PartyWits.spares(13, 25) == 0);
        var lost = UnseenFight.of(300, 100, 30, 10, 0.5);
        check("an easy win is cheap: " + lost.own(), lost.won() && lost.own() <= 3 && lost.turned().own() == lost.foes() && !lost.turned().won());
    }

    private static void captains() {
        check("a better fighter fights as a better troop", HeroRules.tier(0) == 1 && HeroRules.tier(24) == 1 && HeroRules.tier(50) == 3 && HeroRules.tier(100) == 5);
        check("they start no fight between equals", !UnseenFight.dares(100, 100) && UnseenFight.dares(111, 100));
        var even = UnseenFight.of(100, 100, 20, 20, 0.5);
        check("equals: luck decides, and it costs both", even.won() && even.own() == 12 && even.foes() == 12 && !UnseenFight.of(100, 100, 20, 20, 0.4).won());
        var easy = UnseenFight.of(300, 60, 30, 6, 0);
        check("a far stronger one loses few: " + easy.own(), easy.won() && easy.own() <= 4 && easy.foes() == 4);
        boolean sane = true;
        for (int own = 0; own <= 64; own += 4) for (int foes = 0; foes <= 64; foes += 4) for (double luck = 0; luck <= 1; luck += 0.25) {
            var f = UnseenFight.of(own * 7, foes * 9, own, foes, luck);
            sane &= f.own() >= 0 && f.own() <= own && f.foes() >= 0 && f.foes() <= foes;
        }
        check("nobody falls who isn't there", sane);
        check("whoever dares wins but for bad luck, and never against twice as many", UnseenFight.of(110, 100, 9, 9, 0.5).won() && !UnseenFight.of(100, 200, 9, 18, 1).won());
        check("morale is a tenth either way", Math.abs(UnseenFight.strength(100, RosterRules.MORALE) - 100) < 1e-9 && UnseenFight.strength(100, 0) >= 90 - 1e-9 && UnseenFight.strength(100, 100) <= 110 + 1e-9);
        boolean on = true;
        double before = CaptainRules.along(500, 4, 0);
        for (long t = 20; t < 20_000; t += 20) {
            double at = CaptainRules.along(500, 4, t);
            on &= at >= 0 && at <= 500 && Math.abs(at - before) <= 4;
            before = at;
        }
        check("a patrol walks to and fro and never jumps", on && CaptainRules.along(0, 4, 77) == 0);

        Squad s = Squad.levies(new UUID(9, 1), 12, new UUID(9, 2), new Claimant(Claimant.SETTLEMENT, new UUID(9, 3))).withHurt(java.util.Collections.nCopies(6, RosterRules.ROAD));
        PartyDraft d = PartyDraft.road(Roster.NONE.with(s), Roster.NONE, Captives.NONE).with(new PartyDraft.Step(PartyDraft.What.MOVE, true, s.species(), PartyDraft.kind(s), "", 12), 1);
        Squad there = d.other().stacks().getFirst();
        check("handed to a captain on the road, wounds heal no sooner", d.party().isEmpty() && there.size() == 12 && there.fit(1) == s.fit(1) && there.fit(3) == s.fit(3));
    }
}
