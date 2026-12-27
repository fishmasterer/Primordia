package dev.primordia.core;

import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroBook;
import dev.primordia.core.civ.hero.HeroGift;
import dev.primordia.core.civ.hero.HeroPerk;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.hero.HeroSkill;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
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
}
