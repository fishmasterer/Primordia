package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.CaptiveRules;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.skill.Learning;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Selling captives to a city (docs/captives.md): the Party screen with the city on its other side. What it pays comes out of its market keeper's purse and goes to the town's fund. */
public final class Ransoms {
    private Ransoms() {}

    /** Further than this from whoever they spoke to, and nobody buys. */
    private static final double REACH = 16;

    private record Visit(UUID city, int speaker) {}

    private static final ServerScoped<Map<UUID, Visit>> VISITS = ServerScoped.perPlayer(HashMap::new); // memory-only: a screen that is open

    /** Whether a player has captives with them that they could sell. */
    public static boolean has(ServerPlayer p) {
        return Armies.with(p).filter(x -> !x.captives().isEmpty()).isPresent();
    }

    public static void open(ServerPlayer p, RivalCity c, Entity speaker) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        if (t == null || !has(p)) return;
        VISITS.get().put(p.getUUID(), new Visit(c.id(), speaker.getId()));
        PartyOrders.openRansom(p, t);
    }

    /** The screen is opened for something else. */
    static void leave(ServerPlayer p) {
        VISITS.get().remove(p.getUUID());
    }

    /** The city that buys from a player who still stands by whoever they spoke to there. */
    static Optional<RivalCity> buyer(ServerPlayer p) {
        Visit v = VISITS.get().get(p.getUUID());
        if (v == null) return Optional.empty();
        Entity e = p.level().getEntity(v.speaker());
        if (e == null || !e.isAlive() || e.distanceTo(p) > REACH) {
            leave(p);
            return Optional.empty();
        }
        return RivalCityData.get(p.server).get(v.city());
    }

    /** How many hundredths more a city pays a player for captives, by the talents of the best there. */
    public static int more(ServerPlayer p) { return (int) Math.round(100 * PartySkills.gift(p, Boon.RANSOM)); }

    /** What a city pays for some captives, on the money scale. */
    static int price(ServerPlayer p, Captives sold) {
        int more = more(p);
        int all = 0;
        for (Squad s : sold.all().stacks()) all += s.size() * CaptiveRules.ransom(s, more);
        return all;
    }

    static void pay(ServerPlayer p, Town t, RivalCity c, Captives sold) {
        if (sold.isEmpty()) return;
        int n = price(p, sold);
        PartySkills.together(p.server, p.getUUID(), Skill.LOOTING, sold.size() * (double) SkillRules.CAPTIVE);
        CityTroops.back(p.server, c.id(), sold.all().stacks());
        Markets.pay(p.server, c, -n);
        Money.earnFund(p.server, t.id(), n, MoneyRules.RANSOM);
        Notify.bar(p, Notify.Tone.NEWS, "civ.ransom.sold", sold.size(), Money.text(n));
    }
}
