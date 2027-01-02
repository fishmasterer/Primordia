package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.Leader;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.contest.TrialRules.Answer;
import dev.primordia.core.contest.TrialTuning;
import dev.primordia.core.contest.TrialTuning.Key;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.people.Contest;
import dev.primordia.core.people.People;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.Clans;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.civ.war.WonOver;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.contest.Champions;
import dev.primordia.neoforge.contest.ColosseumFights;
import dev.primordia.neoforge.contest.Trials;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** A lord met on the road is challenged at their people's contest ({@link TrialRules#answers}, docs/roaming-parties.md): whether they can be, what they say, and what comes of it. */
public final class LordDuels {
    private LordDuels() {}

    /**
     * What challenging a lord would come to.
     *
     * @param answer what they say
     * @param no     why it can't be asked at all now, whatever they would say
     */
    public record Offer(Leader lord, RivalCity city, Contest how, Genome body, Answer answer, Optional<String> no) {
        public boolean open() { return no.isEmpty() && answer.yes(); }
    }

    /** What it would be to challenge a lord's party now. Empty for one whose people respect no contest, for a band, and for a player without a town. */
    public static Optional<Offer> offer(ServerPlayer p, Roamer r) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        RivalCity c = t != null && r.lord() && !Roamers.leaderless(server, r) ? Clans.home(server, r.city()).orElse(null) : null;
        Leader l = c == null ? null : Leaders.of(server, r.city()).orElse(null);
        People people = l == null ? null : CityPeople.of(server, c).orElse(null);
        Genome body = people == null ? null : SpeciesRegistry.get(server).find(c.species()).map(s -> s.body()).orElse(null);
        Contest how = people == null ? Contest.NONE : TrialRules.held(people.way().contest);
        if (body == null || how == Contest.NONE) return Optional.empty();
        long day = WorldClock.day(server), last = WonOver.challenged(server, l.id());
        Answer a = TrialRules.answers(Champions.is(server, p.getUUID(), people.way()), last < 0 ? -1 : Math.max(0, day - last), RivalCities.relation(server, c, t), l.trait() == RivalTrait.MARTIAL);
        return Optional.of(new Offer(l, c, how, body, a, WonOver.taken(server, r) || siege(p, r, t) ? Optional.of("busy") : LordMeetings.duels(r.id()) ? Optional.of("now") : Optional.empty()));
    }

    /** Whether the player or the lord has anything to do with a siege here: nothing of one is settled like this. */
    private static boolean siege(ServerPlayer p, Roamer r, Town t) { return TownRaids.lordAt(t.id(), r.id()) || Sieges.assaults(p) || Roamers.faces(p.server, r.id()).isPresent() || sieged(p); }

    private static boolean sieged(ServerPlayer p) {
        for (RivalCity c : dev.primordia.neoforge.civ.rival.RivalCityData.get(p.server).places())
            if (c.dim().equals(p.level().dimension().location().toString()) && c.distanceTo(p.getBlockX(), p.getBlockZ()) <= c.reach() + AROUND
                    && (Sieges.on(p.server, c.id()).isPresent() || dev.primordia.neoforge.civ.war.LordSieges.on(p.server, c.id()).isPresent())) return true;
        return false;
    }

    /** Blocks round a place under siege in which nobody is challenged. */
    private static final int AROUND = 64;

    /** What the page of the challenge says under the lord's own words. */
    static List<Component> notes(Offer o) {
        TrialTuning is = TrialTuning.now();
        List<Component> out = new ArrayList<>();
        out.add(Notify.text("civ.lord_talk.duel.how", Trials.name(o.how), Trials.tests(o.how)));
        out.add(Notify.text("civ.lord_talk.duel.says." + o.answer.id(), o.lord.name(), (int) is.of(Key.LORD_RESTS)));
        out.add(Notify.text("civ.lord_talk.duel.win", (int) is.of(Key.LORD_PEACE), (int) is.of(Key.LORD_WON)));
        out.add(Notify.text("civ.lord_talk.duel.lose", (int) -is.of(Key.LORD_LOST)));
        return out;
    }

    /** It is asked. Returns why not, or nothing if they are on their way; {@code done} is told once how it came out. */
    static String begin(ServerPlayer p, Roamer r, Offer o, Consumer<ColosseumFights.Outcome> done) {
        MinecraftServer server = p.server;
        UUID player = p.getUUID();
        Fighter foe = new Fighter(o.lord.name(), o.city.name(), o.city.species(), TrialRules.LORD);
        return ColosseumFights.duel(p, new ColosseumFights.Duel(foe, o.body, o.city.id(), o.how, () -> WonOver.challenge(server, o.lord.id()), how -> {
            RivalCities.townOf(server, player).ifPresent(t -> settled(server, server.getPlayerList().getPlayer(player), player, t, o, how));
            done.accept(how);
        }));
    }

    private static void settled(MinecraftServer server, ServerPlayer p, UUID player, Town t, Offer o, ColosseumFights.Outcome how) {
        TrialTuning is = TrialTuning.now();
        int won = (int) is.of(Key.LORD_WON), lost = (int) is.of(Key.LORD_LOST), peace = (int) is.of(Key.LORD_PEACE);
        switch (how) {
            case WON -> {
                WonOver.peace(server, o.lord.id(), t.id(), WorldClock.day(server) + peace);
                RivalCities.addRelation(server, o.city.id(), t.id(), won, "you beat " + o.lord.name() + " at their own contest");
                if (p == null) return;
                Notify.news(p, Notify.Tone.NEWS, "civ.lord_talk.duel.won", o.lord.name(), peace, o.city.name(), won);
                if (!Champions.beat(p, o.city, t, o.lord.id())) return;
                int liked = Influence.gain(server, t, o.city, (int) is.of(Key.LORD_INFLUENCE), LoyaltySource.CHAMPIONSHIP, Influence.renown(server, t).total());
                if (liked > 0) Notify.news(p, Notify.Tone.NEWS, "contest.city.liked", o.city.name(), liked);
            }
            case LOST -> {
                RivalCities.addRelation(server, o.city.id(), t.id(), lost, "you lost to " + o.lord.name() + " at their contest");
                if (p != null) Notify.news(p, Notify.Tone.NOTE, "civ.lord_talk.duel.lost", o.lord.name(), o.city.name(), -lost);
            }
            case NEVER -> {
                if (p != null) Notify.news(p, Notify.Tone.NOTE, "civ.lord_talk.duel.never");
            }
        }
    }
}
