package dev.primordia.neoforge.civ.field;

import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.WarTalk;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A player speaks to a lord's party on the road, and may fight it (docs/roaming-parties.md, "Speaking to a lord"). Anyone hears what they are about.
 * A ruler speaks for their side about war and peace, with the words their chief has at the bell ({@link WarTalk}). In a war the party can be fought,
 * as a rival city's army is ({@link Meetings}): on a battlefield, or where they stand if they are few. The party itself is {@link Roamers}'.
 */
public final class LordMeetings {
    private LordMeetings() {}

    private static final String ABOUT = "lord:about", BACK = "lord:back", FIGHT = "lord:fight" + CityTalkPayload.CLOSES, SEND = "lord:send" + CityTalkPayload.CLOSES, YIELD = "lord:yield" + CityTalkPayload.CLOSES;
    /** How long a party waits for the next word, and at the most for a fight to end, in ticks. */
    static final int WAITS = 30 * 20, FIGHTS = 20 * 60 * 20;
    /** For how long at the most a talk keeps a party from its road, so that nobody talks a lord out of a siege. After it the party listens as it goes, until {@link MeetingRules#PARTED} has passed. */
    static final int KEEPS = 90 * 20;
    /** From how far a lord still hears a player. */
    static final double HEARS = 24;

    /** A player and a party who speak, or fight. */
    private static final class Met {
        final UUID party;
        final int speaker;
        boolean fighting, formed, fought;
        /** The lords who stand with it in the fight. */
        List<UUID> beside = List.of();

        Met(UUID party, int speaker) {
            this.party = party;
            this.speaker = speaker;
        }
    }

    private static final ServerScoped<Map<UUID, Long>> kept = ServerScoped.of(HashMap::new); // memory-only: since when each party has been kept from its road by talk; a restart lets it be kept anew
    private static final ServerScoped<Map<UUID, Met>> met = ServerScoped.of(HashMap::new); // memory-only: a talk ends with the server, and a fight's fallen are written down as they fall

    static void register() {
        WorldClock.every(SmallFight.LOOK, LordMeetings::tick);
    }

    /** Whether a player is fighting a lord's party. */
    static boolean fights(UUID player) {
        Met m = met.get().get(player);
        return m != null && m.fighting;
    }

    // ---- the talk -----------------------------------------------------------------------------------------------------

    /** A player turns to a lord's bearer. False if nobody can speak for the party. */
    public static boolean open(ServerPlayer p, Roamer r, CreatureEntity bearer) {
        if (!r.lord() || Meetings.busy(p.getUUID())) return false;
        RivalCity c = RivalCityData.get(p.server).get(r.city()).orElse(null);
        if (c == null) return false;
        met.get().put(p.getUUID(), new Met(r.id(), bearer.getId()));
        page(p, r, c, bearer.getId(), Notify.text("civ.lord_talk.said." + stance(p, c), RivalCities.townOf(p.server, p.getUUID()).map(Town::name).orElse("")));
        return true;
    }

    /** Where a player stands with a lord: at war, at peace, or of no town at all. */
    private static String stance(ServerPlayer p, RivalCity c) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        return t == null ? "stranger" : atWar(p.server, c, t) ? c.trait() == RivalTrait.MARTIAL ? "war_martial" : "war" : "peace";
    }

    private static boolean atWar(MinecraftServer server, RivalCity c, Town t) {
        return TownSides.enabled() && TownSides.war(server, c, t).isPresent();
    }

    /** Whether this lord speaks for their side: the lord of its seat does. */
    private static boolean speaksForSide(MinecraftServer server, RivalCity c) {
        return Civilizations.isSeat(server, c.id());
    }

    private static void page(ServerPlayer p, Roamer r, RivalCity c, int speaker, Component said) {
        MinecraftServer server = p.server;
        listen(server, r.id());
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        notes.add(Notify.text("civ.lord_talk.with", Roamers.number(server, r)));
        acts.add(new CityTalkPayload.Action(ABOUT, Notify.text("civ.lord_talk.act.about").getString(), Notify.text("civ.lord_talk.act.about.hint").getString(), true));
        boolean war = t != null && atWar(server, c, t);
        if (war) {
            Party own = Meetings.ready(p).orElse(null);
            FieldForce foes = foes(server, r).orElse(null);
            List<Roamer> beside = Roamers.beside(server, r);
            double us = own == null ? 0 : Meetings.ours(p, own), them = strength(server, r);
            int here = own == null ? 0 : Armies.number(server, own), there = Roamers.number(server, r) + beside.stream().mapToInt(o -> Roamers.number(server, o)).sum();
            if (!beside.isEmpty()) notes.add(Notify.text("civ.lord_talk.beside", beside.size()));
            boolean inTown = dev.primordia.neoforge.civ.war.TownRaids.lordAt(t.id(), r.id());
            if (own != null) {
                notes.add(Notify.text("civ.meeting.numbers", here, there));
                notes.add(Notify.text(us >= them * 1.5 ? "civ.meeting.stronger" : them >= us * 1.5 ? "civ.meeting.weaker" : "civ.meeting.even"));
                notes.add(MeetingRules.battlefield(here, there) ? Notify.text("civ.meeting.field") : Notify.text("civ.meeting.here", MeetingRules.STEP_OUT));
            }
            boolean can = own != null && foes != null && !inTown, yields = can && MeetingRules.yields(us, them, c.trait() == RivalTrait.MARTIAL);
            acts.add(act(FIGHT, "fight", can, can ? "" : inTown ? "_town" : foes == null ? "_none" : "_no"));
            FieldForce ours = can ? ours(p, foes) : null;
            acts.add(new CityTalkPayload.Action(SEND, Notify.text("civ.meeting.act.send").getString(), ours != null ? SentTroops.hint(p, ours, foes).getString() : Notify.text("civ.lord_talk.act.fight.hint" + (inTown ? "_town" : foes == null ? "_none" : "_no")).getString(), ours != null));
            acts.add(act(YIELD, "yield", yields, yields ? "" : own == null ? "_none" : "_no"));
        }
        if (t != null && speaksForSide(server, c)) {
            acts.addAll(WarTalk.peace(p, c, t));
            WarTalk.war(p, c, t).ifPresent(acts::add);
        } else if (war) notes.add(Notify.text("civ.lord_talk.not_ruler", Civilizations.label(server, c)));
        Net.send(p, new CityTalkPayload(speaker, c.id().toString(), Roamers.who(server, r), said, notes, acts));
    }

    /** The party stands still for the next word, unless talk has kept it long enough already. */
    private static void listen(MinecraftServer server, UUID party) {
        long now = WorldClock.now(server);
        kept.get().values().removeIf(since -> now - since > KEEPS + MeetingRules.PARTED);
        long since = kept.get().computeIfAbsent(party, id -> now);
        Roamers.hold(party, now - since >= KEEPS ? 0 : Math.min(now + WAITS, since + KEEPS));
    }

    private static CityTalkPayload.Action act(String id, String key, boolean enabled, String hint) {
        return new CityTalkPayload.Action(id, Notify.text("civ.lord_talk.act." + key).getString(), Notify.text("civ.lord_talk.act." + key + ".hint" + hint).getString(), enabled);
    }

    /** A button of the talk. False when it is somebody else's talk. */
    public static boolean act(ServerPlayer p, int entity, String action) {
        Met m = met.get().get(p.getUUID());
        if (m == null || m.speaker != entity) return false;
        MinecraftServer server = p.server;
        Roamer r = Roamers.get(server, m.party).orElse(null);
        RivalCity c = r == null ? null : RivalCityData.get(server).get(r.city()).orElse(null);
        CreatureEntity bearer = Roamers.bearer(m.party).orElse(null);
        if (m.fighting) return true;
        if (c == null || bearer == null || bearer.distanceTo(p) > HEARS) { // they have gone on
            end(p.getUUID(), m);
            return true;
        }
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        if (t != null && WarTalk.is(action)) {
            if (!speaksForSide(server, c)) return true;
            WarTalk.Answer a = WarTalk.act(p, c, t, action).orElse(null);
            if (a == null) page(p, r, c, entity, Notify.text("civ.lord_talk.said.refused"));
            else if (a.more().isEmpty()) page(p, r, c, entity, Component.literal(a.said()));
            else {
                listen(server, r.id());
                List<CityTalkPayload.Action> more = new ArrayList<>(a.more());
                more.add(new CityTalkPayload.Action(BACK, Notify.text("civ.lord_talk.act.back").getString(), "", true));
                Net.send(p, new CityTalkPayload(entity, c.id().toString(), Roamers.who(server, r), Component.literal(a.said()), List.of(Component.literal(a.note())), more));
            }
            return true;
        }
        switch (action) {
            case ABOUT -> page(p, r, c, entity, Notify.text("civ.lord_talk.said.about", Roamers.doing(server, r)));
            case BACK -> page(p, r, c, entity, Notify.text("civ.lord_talk.said.back"));
            case FIGHT -> {
                if (t != null && atWar(server, c, t) && !dev.primordia.neoforge.civ.war.TownRaids.lordAt(t.id(), r.id())) start(p, r, c, m);
            }
            case SEND -> {
                if (t == null || !atWar(server, c, t) || dev.primordia.neoforge.civ.war.TownRaids.lordAt(t.id(), r.id())) return true;
                FieldForce foes = Meetings.ready(p).flatMap(own -> foes(server, r)).orElse(null), ours = foes == null ? null : ours(p, foes);
                if (ours == null) return true;
                m.fighting = true; // the party's ledger finds whose fight it was by this
                m.beside = Roamers.beside(server, r).stream().map(Roamer::id).toList();
                SentTroops.fight(p, ours, foes);
                end(p.getUUID(), m);
            }
            case YIELD -> {
                Party own = Meetings.ready(p).orElse(null);
                if (t == null || own == null || !atWar(server, c, t) || !MeetingRules.yields(Meetings.ours(p, own), strength(server, r), c.trait() == RivalTrait.MARTIAL)) return true;
                Notify.news(p, Notify.Tone.NEWS, "civ.lord_talk.yielded", Roamers.who(server, r));
                met.get().remove(p.getUUID());
                for (Roamer o : with(server, r)) Roamers.sentHome(server, o.id());
            }
            default -> {}
        }
        return true;
    }

    private static void end(UUID player, Met m) {
        met.get().remove(player);
        if (met.get().values().stream().anyMatch(o -> o.party.equals(m.party))) return;
        Roamers.hold(m.party, 0);
        for (UUID o : m.beside) Roamers.hold(o, 0);
    }

    // ---- the fight ----------------------------------------------------------------------------------------------------

    private static void start(ServerPlayer p, Roamer r, RivalCity c, Met m) {
        MinecraftServer server = p.server;
        Party party = Meetings.ready(p).orElse(null);
        FieldForce foes = party == null ? null : foes(server, r).orElse(null);
        FieldForce own = foes == null ? null : ours(p, foes);
        if (own == null) return;
        m.fighting = true;
        m.beside = Roamers.beside(server, r).stream().map(Roamer::id).toList();
        Roamers.hold(r.id(), WorldClock.now(server) + FIGHTS);
        for (UUID o : m.beside) Roamers.hold(o, WorldClock.now(server) + FIGHTS);
        if (MeetingRules.battlefield(own.count(), foes.count()) && Fields.fight(p, null, own, foes) == Fields.Answer.COMING) {
            Notify.bar(p, Notify.Tone.HINT, Fields.Answer.COMING.key());
            return;
        }
        m.formed = m.fought = true; // they fight once
        here(p, party, r, own, foes);
    }

    @Nullable
    private static FieldForce ours(ServerPlayer p, FieldForce foes) {
        return FieldForce.of(p, foes.body(), RivalCities.townOf(p.server, p.getUUID()).map(t -> Garrisons.colour(p.server, t)).orElse(0x3F6FD8)).orElse(null);
    }

    /** They fight where they stand. */
    private static void here(ServerPlayer p, Party party, Roamer r, FieldForce own, FieldForce foes) {
        Vec3 ours = Armies.bearer(party.id()).map(CreatureEntity::position).filter(v -> v.distanceTo(p.position()) < MeetingRules.CALL).orElse(p.position());
        Vec3 theirs = Roamers.bearer(r.id()).map(CreatureEntity::position).orElseGet(() -> Meetings.ground(p.serverLevel(), r.x(), r.z()));
        Meetings.fight(p.getUUID(), new SmallFight(p, own, ours, foes, theirs));
        Notify.bar(p, Notify.Tone.DANGER, "civ.meeting.step_out");
        p.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.BATTLE_HORN_OURS.get(), SoundSource.NEUTRAL, 1, 1);
    }

    private static void tick(MinecraftServer server) {
        for (var e : List.copyOf(met.get().entrySet())) {
            Met m = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (m.fighting) fighting(server, e.getKey(), m, p);
            else if (p == null || Roamers.bearer(m.party).filter(b -> b.level() == p.level() && b.distanceTo(p) <= HEARS).isEmpty()) end(e.getKey(), m);
        }
    }

    /** One look at a fight that is on: where it got to, and whether it is over. */
    private static void fighting(MinecraftServer server, UUID player, Met m, @Nullable ServerPlayer p) {
        if (Meetings.fightsHere(player)) return;
        Fields.Phase phase = p == null ? null : Fields.phase(p).orElse(null);
        if (phase != null) {
            m.formed |= phase == Fields.Phase.FORMING || phase == Fields.Phase.FOUGHT;
            m.fought |= phase == Fields.Phase.FOUGHT;
            return;
        }
        if (!m.formed && p != null) { // the battlefield could not be made: they fight it out where they are
            Party own = Meetings.ready(p).orElse(null);
            Roamer r = own == null ? null : Roamers.get(server, m.party).orElse(null);
            FieldForce foes = r == null ? null : foes(server, r).orElse(null);
            FieldForce ours = foes == null ? null : ours(p, foes);
            m.formed = m.fought = true;
            if (ours != null) {
                here(p, own, r, ours, foes);
                return;
            }
        }
        end(player, m); // over: who won is written down by the party's own ledger
    }

    // ---- the lord's party as a side -----------------------------------------------------------------------------------

    /** What a party and the lords beside it are worth in a fight, counted as a player's army is ({@link Meetings#strength}). */
    static double strength(MinecraftServer server, Roamer r) {
        long today = WorldClock.day(server);
        double worth = Meetings.worth(body(server, r).orElse(null)), sum = 0;
        for (Roamer o : with(server, r)) sum += o.roster().stacks().stream().mapToDouble(s -> s.fit(today) * s.rank().strength()).sum();
        return sum * worth;
    }

    private static List<Roamer> with(MinecraftServer server, Roamer r) {
        List<Roamer> all = new ArrayList<>(List.of(r));
        all.addAll(Roamers.beside(server, r));
        return all;
    }

    private static Optional<Genome> body(MinecraftServer server, Roamer r) {
        return RivalCityData.get(server).get(r.city()).flatMap(c -> SpeciesRegistry.get(server).find(c.species())).map(s -> s.body());
    }

    /** A lord's party as a side of a battle: every one of its troops who can fight, and those of the lords who stand beside it. They all fight in the look of the one spoken to. */
    static Optional<FieldForce> foes(MinecraftServer server, Roamer r) {
        RivalCity c = RivalCityData.get(server).get(r.city()).orElse(null);
        Genome body = body(server, r).orElse(null);
        if (c == null || body == null) return Optional.empty();
        long today = WorldClock.day(server);
        Map<UUID, Squad> squads = new HashMap<>();
        Map<UUID, UUID> of = new HashMap<>();
        Map<UUID, Integer> had = new java.util.LinkedHashMap<>();
        List<FieldForce.Unit> units = new ArrayList<>();
        for (Roamer o : with(server, r)) {
            had.put(o.id(), o.roster().size());
            for (Squad q : o.roster().stacks()) {
                int fit = q.fit(today);
                Troop troop = q.troop().or(() -> FieldForce.best(Troop.Group.LINE, q.rank().tier())).orElse(null);
                if (troop == null || fit <= 0) continue;
                squads.put(q.id(), q.troop().isPresent() ? q : new Squad(q.id(), q.rank(), Optional.of(troop), q.size(), q.hurt(), q.species(), q.home(), q.xp(), q.unpaid()));
                of.put(q.id(), o.id());
                units.add(new FieldForce.Unit(troop, fit, fit >= FieldForce.CAPTAINED, q.id()));
            }
        }
        int colour = Civilizations.colour(server, c);
        return units.isEmpty() ? Optional.empty() : Optional.of(new FieldForce(body, colour, Plan.Nature.city(Math.min(5, c.level())), units, new Lord(r.id(), c.id(), body, colour, squads, of, had)));
    }

    /**
     * Where a lord's party is written down, and those of the lords beside it.
     *
     * @param of  whose each squad is
     * @param had how many each party was when the fight began, the one spoken to first
     */
    private record Lord(UUID party, UUID city, Genome body, int colour, Map<UUID, Squad> squads, Map<UUID, UUID> of, Map<UUID, Integer> had) implements FieldLedger {
        @Override
        public Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit) {
            Squad s = squads.get(unit.squad());
            return s == null ? Optional.empty() : Armies.fighter(level, party, s, body, colour);
        }

        @Override
        public boolean healer(MinecraftServer server) {
            return false;
        }

        @Override
        public void fell(MinecraftServer server, FieldForce.Unit unit, boolean killed) {
            UUID whose = of.get(unit.squad());
            if (whose != null) Roamers.fell(server, whose, unit.squad(), killed);
        }

        @Override
        public Optional<Squad> squad(UUID squad) {
            return Optional.ofNullable(squads.get(squad)).map(s -> new Squad(s.id(), s.rank(), s.troop(), s.size(), s.hurt(), body.id(), s.home(), s.xp(), s.unpaid()));
        }

        @Override
        public String goods(MinecraftServer server) {
            return RivalCityData.get(server).get(city).map(RivalCity::speciality).orElse("");
        }

        @Override
        public String from(MinecraftServer server) {
            return Roamers.get(server, party).map(r -> Roamers.who(server, r).getString()).or(() -> RivalCityData.get(server).get(city).map(RivalCity::name)).orElse("");
        }

        @Override
        public Optional<Squad> captured(MinecraftServer server, UUID squad, int n) {
            Squad s = squads.get(squad);
            UUID whose = of.get(squad);
            if (s == null || whose == null || Roamers.get(server, whose).isEmpty()) return Optional.empty();
            Roamers.captured(server, whose, squad, n);
            Garrisons.look(server, body);
            return Optional.of(new Squad(UUID.randomUUID(), s.rank(), s.troop(), n, List.of(), body.id(), new Claimant(Claimant.CITY, city), 0, 0));
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {}

        /** The fight is over. Whoever of theirs is gone for good counts for the war, and each beaten lord goes home, into hiding, or falls. */
        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride) {
            UUID player = met.get().entrySet().stream().filter(e -> e.getValue().party.equals(party) && e.getValue().fighting).map(Map.Entry::getKey).findFirst().orElse(null);
            Town t = player == null ? null : RivalCities.townOf(server, player).orElse(null);
            ServerPlayer p = player == null ? null : server.getPlayerList().getPlayer(player);
            for (var e : had.entrySet()) {
                Roamer r = Roamers.get(server, e.getKey()).orElse(null);
                if (r == null) continue;
                if (t != null) RealmWars.count(server, r.city(), t.id(), Math.max(0, e.getValue() - r.roster().size()), 0, 0);
                if (how != Armies.Outcome.LOST) {
                    Roamers.hold(r.id(), 0);
                    continue;
                }
                Component who = Roamers.who(server, r);
                Leaders.Fate fate = Roamers.beaten(server, r.id(), e.getValue(), Component.literal(t == null ? "" : t.name()));
                if (p != null) Notify.news(p, Notify.Tone.NEWS, "civ.lord_talk.beaten." + (fate == Leaders.Fate.FELL ? "fell" : fate == Leaders.Fate.DOWN ? "down" : Roamers.get(server, r.id()).isPresent() ? "home" : "broken"), who);
            }
        }
    }

    // ---- for tests ----------------------------------------------------------------------------------------------------

    public static Optional<Integer> forTestsSpeaker(ServerPlayer p) {
        return Optional.ofNullable(met.get().get(p.getUUID())).map(m -> m.speaker);
    }

    public static Optional<FieldForce> forTestsFoes(MinecraftServer server, UUID party) {
        return Roamers.get(server, party).flatMap(r -> foes(server, r));
    }
}
