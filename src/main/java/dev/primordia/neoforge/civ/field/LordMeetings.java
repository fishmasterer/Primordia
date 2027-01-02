package dev.primordia.neoforge.civ.field;

import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.contest.TrialTuning;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Greetings;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.WarTalk;
import dev.primordia.neoforge.civ.war.Clans;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.RealmWars;
import dev.primordia.neoforge.civ.war.Ransoms;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.contest.ColosseumFights;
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

    private static final String ABOUT = "lord:about", BACK = "lord:back", FIGHT = "lord:fight" + CityTalkPayload.CLOSES, SEND = "lord:send" + CityTalkPayload.CLOSES, YIELD = "lord:yield" + CityTalkPayload.CLOSES,
            PART = "lord:part" + CityTalkPayload.CLOSES, PASSAGE = "lord:passage" + CityTalkPayload.CLOSES, BARGAIN = "lord:bargain", RANSOM = "lord:ransom", WIN = "lord:win", WIN_YES = "lord:win:yes" + CityTalkPayload.CLOSES, DUEL = "lord:duel", DUEL_YES = "lord:duel:yes" + CityTalkPayload.CLOSES,
            GIVE_UP = "lord:give_up" + CityTalkPayload.CLOSES, BRIBE = "lord:bribe";
    /** How long a party waits for the next word, and at the most for a fight to end, in ticks. */
    static final int WAITS = 30 * 20, FIGHTS = 20 * 60 * 20;
    /** For how long at the most a talk keeps a party from its road, so that nobody talks a lord out of a siege. After it the party listens as it goes, until {@link MeetingRules#PARTED} has passed. */
    static final int KEEPS = 90 * 20;
    /** From how far a lord still hears a player. */
    static final double HEARS = 24;

    /** A player and a party who speak, or fight. */
    private static final class Met {
        final UUID party;
        /** The entity that speaks for the party: another one after the player was away. */
        int speaker;
        /** The player is away to meet the lord at their contest ({@link LordDuels}); and when they came out of it, for the talk to go on once they are back, or 0. */
        boolean duel;
        long back;
        boolean fighting, formed, fought;
        /** The lord came after the player: they attack if no answer comes, and turning away is not for the asking. */
        boolean caught;
        /** When the lord called out. */
        long since;
        /** The player fights with nobody beside them. */
        boolean alone;
        /** The lords who stand with it in the fight. */
        List<UUID> beside = List.of();
        /** The lord the player fights beside against this party, with those beside him, and the share of that side's strength that was the player's as it began. */
        @Nullable UUID ally;
        List<UUID> allies = List.of();
        /** The towns that took that lord's side, each with the share of the side's strength that was theirs as they came, and those that took this party's. */
        final Map<UUID, Double> with = new HashMap<>(), against = new HashMap<>();
        /** Whom the party was a danger to when the fight began: they thank whoever wins it. */
        List<dev.primordia.core.civ.rival.Thanks.Saved> saves = List.of();

        Met(UUID party, int speaker) {
            this.party = party;
            this.speaker = speaker;
        }
    }

    private static final ServerScoped<Map<UUID, Long>> kept = ServerScoped.of(HashMap::new); // memory-only: since when each party has been kept from its road by talk; a restart lets it be kept anew
    private record Pair(UUID player, UUID other) {}

    private static final ServerScoped<Map<Pair, Long>> parted = ServerScoped.of(HashMap::new); // memory-only: until when a party, or a side that was paid, leaves a player alone; a restart forgets it
    private static final ServerScoped<Map<Pair, Long>> asked = ServerScoped.of(HashMap::new); // memory-only: until when robbers who said no to a player hear no more of it; a restart lets them be asked again
    private static final ServerScoped<Map<Pair, Long>> bribed = ServerScoped.of(HashMap::new); // memory-only: until when a player who took robbers' money leaves them be; a restart forgets the bargain
    private static final ServerScoped<Map<UUID, Met>> met = ServerScoped.of(HashMap::new); // memory-only: a talk ends with the server, and a fight's fallen are written down as they fall

    static void register() {
        WorldClock.every(SmallFight.LOOK, LordMeetings::tick);
    }

    // ---- taking a side between two lords (docs/joining-battles.md) ------------------------------------------------------

    private static final String JOIN = "lord:join" + CityTalkPayload.CLOSES;
    /** What a city thinks better of a town whose army fought beside its lord and won, at the least and the most, by how much of the side's strength was the town's; half of it when they lost together. And what the other lord's city thinks worse. */
    static final int THANKS_LEAST = 3, THANKS_MOST = 8, GRUDGE = 3;

    /** Whether a lord's party is in a battle that players have a part in, on either side: lords settle nothing among themselves meanwhile. */
    public static boolean inBattle(UUID party) {
        for (Met m : met.get().values()) if (m.fighting && (m.party.equals(party) || m.beside.contains(party) || party.equals(m.ally) || m.allies.contains(party))) return true;
        return false;
    }

    /** Whether a town is at war with a city's side, in a war that goes on. */
    private static boolean fights(MinecraftServer server, RivalCity c, Town t) {
        return TownSides.enabled() && TownSides.war(server, c, t).filter(w -> RealmWars.goes(server, w)).isPresent();
    }

    /** The lord a player may fight beside and the one against, of two who are about to fight: their town is at war with exactly one of them. Null if they may not, or can't now. */
    @Nullable
    private static Roamer[] sides(ServerPlayer p, Roamer a, Roamer b) {
        MinecraftServer server = p.server;
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.JOIN_BATTLES) || !p.isAlive() || p.isSpectator()) return null;
        if (!p.level().dimension().location().toString().equals(a.dim()) || a.from(p.getX(), p.getZ()) > RideIn.NEAR || Meetings.busy(p.getUUID()) || Fields.phase(p).isPresent()) return null;
        Met m = met.get().get(p.getUUID());
        if (m != null && (m.fighting || m.caught) || Meetings.ready(p).isEmpty()) return null;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        RivalCity ca = Clans.home(server, a.city()).orElse(null), cb = Clans.home(server, b.city()).orElse(null);
        if (t == null || ca == null || cb == null) return null;
        boolean wa = fights(server, ca, t), wb = fights(server, cb, t);
        return wa == wb ? null : wa ? new Roamer[]{b, a} : new Roamer[]{a, b};
    }

    /** Two lords at war are about to fight. Every player near who may take a side is told so; true if there is one, and the lords then wait ({@code Roamers.waits}). */
    public static boolean offer(MinecraftServer server, Roamer a, Roamer b) {
        boolean any = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Roamer[] s = sides(p, a, b);
            if (s == null || foes(server, a).isEmpty() || foes(server, b).isEmpty()) continue;
            any = true;
            told(p, s);
        }
        return any;
    }

    /** A player asks to take a side in the nearest battle between lords that waits for them ({@code /town join}). */
    public static boolean join(ServerPlayer p) {
        MinecraftServer server = p.server;
        Roamer[] best = null;
        for (Roamers.Facing f : Roamers.facing(server)) {
            Roamer a = Roamers.get(server, f.a()).orElse(null), b = Roamers.get(server, f.b()).orElse(null);
            Roamer[] s = a == null || b == null ? null : sides(p, a, b);
            if (s != null && (best == null || s[0].from(p.getX(), p.getZ()) < best[0].from(p.getX(), p.getZ()))) best = s;
        }
        if (best == null && rides(p)) return true;
        if (best == null || !join(p, best[0], best[1])) {
            if (best == null) Notify.bar(p, Notify.Tone.NOTE, "civ.join.none");
            return false;
        }
        return true;
    }

    /**
     * A battle between two lords that a player has already taken a side in, and that has not begun: another may come to it until the horn,
     * on the side their own town's wars put them. So players of two towns can meet on opposite sides.
     */
    private static boolean rides(ServerPlayer p) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        for (var e : List.copyOf(met.get().entrySet())) {
            Met m = e.getValue();
            if (t == null || !m.fighting || m.ally == null || Fields.open(e.getKey()).isEmpty() || Fields.been(e.getKey(), p.getUUID())) continue;
            Roamer ally = Roamers.get(server, m.ally).orElse(null), enemy = Roamers.get(server, m.party).orElse(null);
            Roamer[] s = ally == null || enemy == null ? null : sides(p, ally, enemy);
            if (s == null) continue;
            boolean beside = s[0].id().equals(ally.id());
            double mine = Meetings.ready(p).map(a -> Meetings.ours(p, a)).orElse(0.0), theirs = strength(server, s[0]);
            if (!Fields.ride(p, e.getKey(), beside)) continue;
            (beside ? m.with : m.against).merge(t.id(), mine + theirs <= 0 ? 0 : mine / (mine + theirs), Math::max);
            Notify.bar(p, Notify.Tone.HINT, Fields.Answer.COMING.key());
            Notify.chat(p, Notify.Tone.HINT, "civ.join.joined", Roamers.who(server, s[0]));
            return true;
        }
        return false;
    }

    /** Tells the players near, other than the one who began it, that a battle between two lords is forming and which side is theirs to take. */
    private static void call(ServerPlayer host, Roamer ally, Roamer enemy) {
        for (ServerPlayer p : host.server.getPlayerList().getPlayers()) {
            Roamer[] s = p == host || RideIn.friends(p, host.getUUID()) ? null : sides(p, ally, enemy); // their own town's are asked to ride in
            if (s != null) told(p, s);
        }
    }

    private static void told(ServerPlayer p, Roamer[] s) {
        MinecraftServer server = p.server;
        Notify.news(p, Notify.Tone.NEWS, "civ.join.offer", Roamers.who(server, s[0]), Roamers.who(server, s[1]), Roamers.number(server, s[0]), Roamers.number(server, s[1]));
        p.sendSystemMessage(Notify.text("civ.join.click", Roamers.who(server, s[0]), Roamers.WAITS / 20).withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(net.minecraft.ChatFormatting.AQUA)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/town join"))
                .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Notify.text("civ.join.click.hover")))));
    }

    /** The player's army and a lord's party fight another lord's on a battlefield, as one side. False, and they are told, if there is no room for it. */
    private static boolean join(ServerPlayer p, Roamer ally, Roamer enemy) {
        MinecraftServer server = p.server;
        FieldForce foes = foes(server, enemy).orElse(null), friends = foes(server, ally).orElse(null);
        FieldForce mine = foes == null || friends == null ? null : ours(p, foes);
        if (mine == null) return false;
        FieldForce own = mine.with(friends);
        if (!MeetingRules.battlefield(own.count(), foes.count()) || Fields.fight(p, null, own, foes, true) != Fields.Answer.COMING) {
            Notify.chat(p, Notify.Tone.NOTE, "civ.join.no_room");
            return false;
        }
        Met was = met.get().get(p.getUUID());
        if (was != null) end(server, p.getUUID(), was); // a talk with either of them is over
        Met m = new Met(enemy.id(), Roamers.bearer(enemy.id()).map(CreatureEntity::getId).orElse(-1));
        begins(server, m, enemy);
        m.beside = Roamers.beside(server, enemy).stream().map(Roamer::id).toList();
        m.ally = ally.id();
        m.allies = Roamers.beside(server, ally).stream().map(Roamer::id).toList();
        RivalCities.townOf(server, p.getUUID()).ifPresent(t -> dev.primordia.neoforge.civ.war.WonOver.attacked(server, enemy, t.id()));
        RivalCities.townOf(server, p.getUUID()).ifPresent(t -> m.with.put(t.id(), own.strength() <= 0 ? 0 : mine.strength() / own.strength()));
        met.get().put(p.getUUID(), m);
        long until = WorldClock.now(server) + FIGHTS;
        for (UUID id : java.util.stream.Stream.of(List.of(enemy.id(), ally.id()), m.beside, m.allies).flatMap(List::stream).toList()) Roamers.hold(id, until);
        Roamers.joined(server, ally.id(), enemy.id());
        Notify.bar(p, Notify.Tone.HINT, Fields.Answer.COMING.key());
        Notify.chat(p, Notify.Tone.HINT, "civ.join.joined", Roamers.who(server, ally));
        RideIn.invite(p, Roamers.who(server, enemy));
        call(p, ally, enemy);
        return true;
    }

    /** The city of the lord on the other side of a battle that players joined, for a party in it: they count each other's fallen for their own war. */
    @Nullable
    private static UUID against(MinecraftServer server, UUID party) {
        for (Met m : met.get().values()) if (m.fighting && m.ally != null && (m.party.equals(party) || m.ally.equals(party)))
            return Roamers.get(server, m.party.equals(party) ? m.ally : m.party).map(Roamer::city).orElse(null);
        return null;
    }

    /** Whether somebody is away to meet this party's lord at their contest. */
    static boolean duels(UUID party) { return met.get().values().stream().anyMatch(m -> m.duel && m.party.equals(party)); }

    /** Whether a player is fighting a lord's party. */
    public static boolean fights(UUID player) {
        Met m = met.get().get(player);
        return m != null && m.fighting;
    }

    // ---- the talk -----------------------------------------------------------------------------------------------------

    /** A player turns to a lord's bearer. False if nobody can speak for the party. */
    public static boolean open(ServerPlayer p, Roamer r, CreatureEntity bearer) {
        if (r.band()) {
            if (Meetings.busy(p.getUUID())) return false;
            met.get().put(p.getUUID(), new Met(r.id(), bearer.getId()));
            band(p, r, bearer.getId(), Notify.text("civ.band_talk.said." + (r.deserters() ? "deserters_" : "") + (Meetings.ready(p).isPresent() ? "army" : "alone")));
            return true;
        }
        if (r.caravan()) {
            // A player's own caravan, or another's, is nobody's to stop here.
            if (Meetings.busy(p.getUUID()) || dev.primordia.neoforge.civ.rival.Caravans.trade(p.server, r.id()).owner().isPresent()) return false;
            met.get().put(p.getUUID(), new Met(r.id(), bearer.getId()));
            caravan(p, r, bearer.getId(), Notify.text(atWar(p, r) ? "civ.caravan_talk.said.war" : "civ.caravan_talk.said.peace"));
            return true;
        }
        if (!r.lord() || Roamers.leaderless(p.server, r) || Meetings.busy(p.getUUID()) || met.get().containsKey(p.getUUID()) && met.get().get(p.getUUID()).caught) return false;
        RivalCity c = Clans.home(p.server, r.city()).orElse(null);
        if (c == null) return false;
        met.get().put(p.getUUID(), new Met(r.id(), bearer.getId()));
        if (Greetings.first(p, c, Greetings.lord(r.city()), bearer, Roamers.who(p.server, r))) listen(p.server, r.id());
        else begin(p, r, c, bearer.getId(), Optional.empty());
        return true;
    }

    /** The talk begins, with what came of a greeting before it. */
    private static void begin(ServerPlayer p, Roamer r, RivalCity c, int speaker, Optional<Component> greeted) {
        Optional<Town> town = RivalCities.townOf(p.server, p.getUUID());
        page(p, r, c, speaker, dev.primordia.neoforge.civ.rival.TownNames.said(Notify.text("civ.lord_talk.said." + stance(p, c), town.map(Town::name).orElse("")),
                town.flatMap(t -> dev.primordia.neoforge.civ.rival.TownNames.lord(p.server, c, t))), greeted);
    }

    /** The city whose lord a player is speaking to now through this bearer, for a screen the talk opened. */
    public static Optional<RivalCity> speaks(ServerPlayer p, net.minecraft.world.entity.Entity e) {
        Met m = met.get().get(p.getUUID());
        if (m == null || m.fighting || m.speaker != e.getId() || e.distanceTo(p) > HEARS) return Optional.empty();
        return Roamers.get(p.server, m.party).flatMap(r -> Clans.home(p.server, r.city()));
    }

    /** The lord's page again, opening with what they say to something done on another screen. */
    public static void answered(ServerPlayer p, net.minecraft.world.entity.Entity e, String said) {
        Met m = met.get().get(p.getUUID());
        Roamer r = m == null || m.speaker != e.getId() ? null : Roamers.get(p.server, m.party).orElse(null);
        RivalCity c = r == null ? null : Clans.home(p.server, r.city()).orElse(null);
        if (c != null) page(p, r, c, m.speaker, Component.literal(said));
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
        page(p, r, c, speaker, said, Optional.empty());
    }

    private static void page(ServerPlayer p, Roamer r, RivalCity c, int speaker, Component said, Optional<Component> greeted) {
        MinecraftServer server = p.server;
        Met m = met.get().get(p.getUUID());
        boolean caught = m != null && m.caught;
        if (!caught) listen(server, r.id());
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        greeted.ifPresent(notes::add);
        notes.add(Notify.text("civ.lord_talk.with", Roamers.number(server, r)));
        if (!caught) acts.add(new CityTalkPayload.Action(ABOUT, Notify.text("civ.lord_talk.act.about").getString(), Notify.text("civ.lord_talk.act.about.hint").getString(), true));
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
            if (can) friends(p, here, there, notes, acts);
            FieldForce ours = can ? ours(p, foes) : null;
            if (ours != null && MeetingRules.battlefield(here, there)) notes.addAll(Outlook.notes(p, ours, foes));
            acts.add(new CityTalkPayload.Action(SEND, Notify.text("civ.meeting.act.send").getString(), ours != null ? SentTroops.hint(p, ours, foes).getString() : Notify.text("civ.lord_talk.act.fight.hint" + (inTown ? "_town" : foes == null ? "_none" : "_no")).getString(), ours != null));
            if (!caught) acts.add(act(YIELD, "yield", yields, yields ? "" : own == null ? "_none" : "_no"));
            else {
                int price = MeetingRules.passage(us, them, dev.primordia.neoforge.money.Money.balance(p));
                boolean has = dev.primordia.neoforge.money.Money.balance(p) >= price, faster = own != null && away(p, own, r, c);
                acts.add(new CityTalkPayload.Action(PASSAGE, Notify.text("civ.lord_talk.act.passage", dev.primordia.neoforge.money.Money.number(price)).getString(),
                        Notify.text("civ.lord_talk.act.passage.hint" + (has ? "" : "_no"), Civilizations.label(server, c)).getString(), has));
                acts.add(act(PART, "part", faster, faster ? "" : "_no"));
                notes.add(Notify.text("civ.meeting.answer", MeetingRules.ANSWER / 20));
            }
        }
        Roamer faced = war || t == null ? null : Roamers.faces(server, r.id()).flatMap(id -> Roamers.get(server, id)).orElse(null);
        if (faced != null) { // about to fight an enemy of the town's: the town's army may fight beside them
            Roamer[] s = sides(p, r, faced);
            notes.add(Notify.text("civ.join.note", Roamers.who(server, faced), Roamers.number(server, faced)));
            acts.add(act(JOIN, "join", s != null, s != null ? "" : "_no"));
        }
        LordDuels.offer(p, r).ifPresent(o -> acts.add(new CityTalkPayload.Action(DUEL, Notify.text("civ.lord_talk.act.duel", dev.primordia.neoforge.contest.Trials.name(o.how())).getString(),
                Notify.text(o.no().map(n -> "civ.lord_talk.duel.no." + n).orElse("civ.lord_talk.duel.says." + o.answer().id()), o.lord().name(), (int) TrialTuning.now().of(TrialTuning.Key.LORD_RESTS)).getString(), o.no().isEmpty())));
        if (t != null && !caught) {
            if (Ransoms.has(p)) acts.add(act(RANSOM, "ransom", true, ""));
            if (!war && dev.primordia.neoforge.civ.rival.Bargains.open(p, c, t)) acts.add(act(BARGAIN, "bargain", true, ""));
            // One who rules is never asked to leave what is theirs.
            if (!speaksForSide(server, c)) dev.primordia.neoforge.civ.war.WonOver.offer(p, r, t).ifPresent(o -> acts.add(new CityTalkPayload.Action(WIN, Notify.text("civ.lord_talk.act.win").getString(),
                    o.no().orElseGet(() -> Notify.text("civ.lord_talk.act.win.hint", o.lord().name(), dev.primordia.neoforge.money.Money.number(o.price()))).getString(), o.no().isEmpty())));
        }
        if (t != null && speaksForSide(server, c)) {
            acts.addAll(WarTalk.peace(p, c, t));
            WarTalk.oath(p, c, t).ifPresent(acts::add);
            WarTalk.war(p, c, t).ifPresent(acts::add);
        } else if (war) notes.add(Notify.text("civ.lord_talk.not_ruler", Civilizations.label(server, c)));
        if (acts.size() > CityTalkPayload.MAX_ACTIONS && acts.getFirst().id().equals(ABOUT)) acts.removeFirst(); // small talk makes room
        if (acts.size() > CityTalkPayload.MAX_ACTIONS) acts.removeIf(a -> a.id().equals(DUEL));
        Net.send(p, new CityTalkPayload(speaker, c.id().toString(), Roamers.who(server, r), said, notes, acts));
    }

    /** Friends near could ride into this fight: a talk says so, and offers to go without them. */
    private static void friends(ServerPlayer p, int here, int there, List<Component> notes, List<CityTalkPayload.Action> acts) {
        if (!RideIn.offered(p, here, there)) return;
        notes.add(RideIn.note(p));
        acts.add(RideIn.own(Meetings.OWN));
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
        RivalCity c = r == null ? null : Clans.home(server, r.city()).orElse(null);
        CreatureEntity bearer = Roamers.bearer(m.party).orElse(null);
        if (m.fighting || m.duel) return true;
        if (r != null && (r.band() || r.caravan())) {
            if (bearer == null || bearer.distanceTo(p) > (m.caught ? MeetingRules.AWAY : HEARS)) end(server, p.getUUID(), m);
            else if (r.band()) bandAct(p, r, m, action);
            else caravanAct(p, r, m, action);
            return true;
        }
        if (c == null || bearer == null || bearer.distanceTo(p) > (m.caught ? MeetingRules.AWAY : HEARS)) { // they have gone on
            end(server, p.getUUID(), m);
            return true;
        }
        if (!m.caught && Greetings.is(action)) {
            begin(p, r, c, entity, Greetings.answer(p, c, Greetings.lord(r.city()), bearer, action));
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
            case JOIN -> {
                Roamer faced = Roamers.faces(server, r.id()).flatMap(id -> Roamers.get(server, id)).orElse(null);
                Roamer[] s = faced == null ? null : sides(p, r, faced);
                if (s != null && s[0].id().equals(r.id())) join(p, r, faced);
            }
            case DUEL -> {
                LordDuels.Offer o = LordDuels.offer(p, r).filter(x -> x.no().isEmpty()).orElse(null);
                if (o == null) return true;
                if (!m.caught) listen(server, r.id());
                Net.send(p, new CityTalkPayload(entity, c.id().toString(), Roamers.who(server, r), Notify.text("civ.lord_talk.said.duel." + (o.answer().yes() ? "yes" : "no")), LordDuels.notes(o), List.of(
                        new CityTalkPayload.Action(DUEL_YES, Notify.text("civ.lord_talk.act.duel_yes").getString(), Notify.text("civ.lord_talk.duel.says." + o.answer().id(), o.lord().name(), (int) TrialTuning.now().of(TrialTuning.Key.LORD_RESTS)).getString(), o.open()),
                        new CityTalkPayload.Action(BACK, Notify.text("civ.lord_talk.act.back").getString(), "", true))));
            }
            case DUEL_YES -> {
                LordDuels.Offer o = LordDuels.offer(p, r).filter(LordDuels.Offer::open).orElse(null);
                if (o == null) return true;
                String no = LordDuels.begin(p, r, o, how -> came(server, p.getUUID(), m, how));
                if (no.isEmpty()) {
                    m.duel = true;
                    Roamers.hold(r.id(), WorldClock.now(server) + FIGHTS);
                } else {
                    Notify.bar(p, Notify.Tone.NOTE, "contest.no." + no);
                    page(p, r, c, entity, Notify.text("civ.lord_talk.said.back"));
                }
            }
            case ABOUT -> page(p, r, c, entity, Notify.text("civ.lord_talk.said.about", Roamers.doing(server, r)));
            case BACK -> page(p, r, c, entity, Notify.text("civ.lord_talk.said.back"));
            case FIGHT, Meetings.OWN -> {
                if (t != null && atWar(server, c, t) && !dev.primordia.neoforge.civ.war.TownRaids.lordAt(t.id(), r.id())) start(p, r, c, m, action.equals(Meetings.OWN));
            }
            case SEND -> {
                if (t == null || !atWar(server, c, t) || dev.primordia.neoforge.civ.war.TownRaids.lordAt(t.id(), r.id())) return true;
                FieldForce foes = Meetings.ready(p).flatMap(own -> foes(server, r)).orElse(null), ours = foes == null ? null : ours(p, foes);
                if (ours == null) return true;
                begins(server, m, r); // the party's ledger finds whose fight it was by this
                m.beside = Roamers.beside(server, r).stream().map(Roamer::id).toList();
                SentTroops.fight(p, ours, foes);
                end(server, p.getUUID(), m);
            }
            case BARGAIN -> {
                if (t != null && !m.caught && !atWar(server, c, t) && dev.primordia.neoforge.civ.rival.Bargains.open(p, c, t)) {
                    listen(server, r.id());
                    dev.primordia.neoforge.civ.rival.Bargains.show(p, c, t, bearer);
                }
            }
            case WIN -> {
                var o = t == null || m.caught || speaksForSide(server, c) ? null : dev.primordia.neoforge.civ.war.WonOver.offer(p, r, t).filter(x -> x.no().isEmpty()).orElse(null);
                if (o == null) return true;
                listen(server, r.id());
                List<Component> notes = new ArrayList<>();
                notes.add(Notify.text("civ.lord_talk.win.odds." + dev.primordia.core.civ.roam.WinOverRules.odds(o.chance())));
                if (o.beaten()) notes.add(Notify.text("civ.lord_talk.win.beaten", (int) TrialTuning.now().of(TrialTuning.Key.LORD_LIKES)));
                notes.add(Notify.text("civ.lord_talk.win.yes", o.lord().name(), dev.primordia.neoforge.money.Money.number(o.price()), dev.primordia.core.civ.roam.WinOverRules.TAKEN));
                notes.add(Notify.text(o.peace() ? "civ.lord_talk.win.no_peace" : "civ.lord_talk.win.no", dev.primordia.core.civ.roam.WinOverRules.ASK_AGAIN, dev.primordia.core.civ.roam.WinOverRules.ASKED));
                Net.send(p, new CityTalkPayload(entity, c.id().toString(), Roamers.who(server, r), Notify.text("civ.lord_talk.said.win"), notes, List.of(
                        new CityTalkPayload.Action(WIN_YES, Notify.text("civ.lord_talk.act.win_yes").getString(), Notify.text("civ.lord_talk.act.win_yes.hint").getString(), true),
                        new CityTalkPayload.Action(BACK, Notify.text("civ.lord_talk.act.back").getString(), "", true))));
            }
            case WIN_YES -> {
                if (t == null || m.caught || speaksForSide(server, c)) return true;
                String who = r.name();
                Optional<Boolean> yes = dev.primordia.neoforge.civ.war.WonOver.ask(p, r, t, p.getRandom()::nextDouble);
                if (yes.isEmpty()) page(p, r, c, entity, Notify.text("civ.lord_talk.said.refused"));
                else if (yes.get()) {
                    Notify.news(p, Notify.Tone.NEWS, "civ.lord_talk.won", who);
                    end(server, p.getUUID(), m);
                } else {
                    Notify.news(p, Notify.Tone.NOTE, "civ.lord_talk.win_refused", who, dev.primordia.core.civ.roam.WinOverRules.ASK_AGAIN);
                    end(server, p.getUUID(), m);
                }
            }
            case RANSOM -> {
                if (!m.caught && Ransoms.has(p)) {
                    listen(server, r.id());
                    Ransoms.open(p, c, bearer);
                }
            }
            case PASSAGE -> {
                Party own = Meetings.ready(p).orElse(null);
                if (!m.caught || own == null) return true;
                int price = MeetingRules.passage(Meetings.ours(p, own), strength(server, r), dev.primordia.neoforge.money.Money.balance(p));
                if (!dev.primordia.neoforge.money.Money.pay(p, price, dev.primordia.core.money.MoneyRules.PASSAGE)) return true;
                parted.get().put(new Pair(p.getUUID(), RealmWars.side(server, c.id())), WorldClock.now(server) + MeetingRules.PASSAGE_LASTS);
                if (t != null) dev.primordia.neoforge.civ.rival.TownNames.did(server, t.id(), dev.primordia.core.civ.rival.TownName.Deed.PAID_TO_PASS);
                Notify.news(p, Notify.Tone.NEWS, "civ.lord_talk.passed", dev.primordia.neoforge.money.Money.number(price), Civilizations.label(server, c));
                end(server, p.getUUID(), m);
            }
            case PART -> {
                Party own = Meetings.ready(p).orElse(null);
                if (!m.caught || own == null || !away(p, own, r, c)) return true;
                Notify.bar(p, Notify.Tone.NOTE, "civ.lord_talk.parted", Roamers.who(server, r));
                end(server, p.getUUID(), m);
            }
            case YIELD -> {
                Party own = Meetings.ready(p).orElse(null);
                if (m.caught || t == null || own == null || !atWar(server, c, t) || !MeetingRules.yields(Meetings.ours(p, own), strength(server, r), c.trait() == RivalTrait.MARTIAL)) return true;
                Notify.news(p, Notify.Tone.NEWS, "civ.lord_talk.yielded", Roamers.who(server, r));
                met.get().remove(p.getUUID());
                for (Roamer o : with(server, r)) Roamers.sentHome(server, o.id());
            }
            default -> {}
        }
        return true;
    }

    /** The player is out of a contest with the lord. One who won has settled it; otherwise the talk goes on where it was once they are back. */
    private static void came(MinecraftServer server, UUID player, Met m, ColosseumFights.Outcome how) {
        if (met.get().get(player) != m) return;
        if (how == ColosseumFights.Outcome.WON) {
            m.duel = false;
            end(server, player, m);
        } else m.back = WorldClock.now(server);
    }

    /** Waits for somebody who is out of a contest to be home, and for the lord's bearer to be there again. */
    private static void home(MinecraftServer server, UUID player, Met m, @Nullable ServerPlayer p, long now) {
        if (m.back == 0) return;
        Roamer r = Roamers.get(server, m.party).orElse(null);
        RivalCity c = r == null ? null : Clans.home(server, r.city()).orElse(null);
        if (p == null || c == null || now - m.back > RETURNS) {
            end(server, player, m);
            return;
        }
        CreatureEntity bearer = Roamers.bearer(m.party).filter(b -> b.level() == p.level() && b.distanceTo(p) <= HEARS).orElse(null);
        if (bearer == null || dev.primordia.neoforge.arena.Scenes.of(p) != null) return;
        m.duel = false;
        m.back = 0;
        m.speaker = bearer.getId();
        m.since = now;
        if (m.caught) Roamers.hold(r.id(), now + MeetingRules.ANSWER + 2 * SmallFight.LOOK);
        page(p, r, c, m.speaker, Notify.text("civ.lord_talk.said.duel.over"));
    }

    /** Ticks somebody has to be back with the lord after a contest. */
    private static final int RETURNS = 60 * 20;

    // ---- robbers ------------------------------------------------------------------------------------------------------

    private static void band(ServerPlayer p, Roamer r, int speaker, Component said) {
        MinecraftServer server = p.server;
        Met m = met.get().get(p.getUUID());
        boolean caught = m != null && m.caught;
        if (!caught) listen(server, r.id());
        Party own = Meetings.ready(p).orElse(null);
        FieldForce foes = foes(server, r).orElse(null);
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        Pair pair = new Pair(p.getUUID(), r.id());
        boolean paid = bribed.get().containsKey(pair), said_no = asked.get().containsKey(pair);
        int here = own == null ? 0 : Armies.number(server, own), there = Roamers.number(server, r);
        notes.add(Notify.text("civ.band_talk.doing", Roamers.doing(server, r)));
        if (own != null) {
            double us = Meetings.ours(p, own), them = strength(server, r);
            notes.add(Notify.text("civ.meeting.numbers", here, there));
            notes.add(Notify.text(us >= them * 1.5 ? "civ.meeting.stronger" : them >= us * 1.5 ? "civ.meeting.weaker" : "civ.meeting.even"));
            notes.add(MeetingRules.battlefield(here, there) ? Notify.text("civ.meeting.field") : Notify.text("civ.meeting.here", MeetingRules.STEP_OUT));
        } else notes.add(Notify.text("civ.lord_talk.with", there));
        if (paid) notes.add(Notify.text("civ.band_talk.paid"));
        boolean can = own != null && foes != null && !paid, lone = own == null && foes != null && !paid;
        String why = paid ? "_paid" : own == null ? "_no" : "_none";
        acts.add(new CityTalkPayload.Action(FIGHT, Notify.text("civ.lord_talk.act.fight").getString(),
                Notify.text(lone ? "civ.band_talk.act.fight.hint_alone" : can ? "civ.band_talk.act.fight.hint" : "civ.band_talk.act.hint" + why).getString(), can || lone));
        if (can) friends(p, here, there, notes, acts);
        FieldForce ours = can ? ours(p, foes) : null;
        if (ours != null && MeetingRules.battlefield(here, there)) notes.addAll(Outlook.notes(p, ours, foes));
        acts.add(new CityTalkPayload.Action(SEND, Notify.text("civ.meeting.act.send").getString(), ours != null ? SentTroops.hint(p, ours, foes).getString() : Notify.text("civ.band_talk.act.hint" + why).getString(), ours != null));
        if (caught) { // they came for money: there is nothing to ask of them
            int price = MeetingRules.toll(own == null ? alone(p) : Meetings.ours(p, own), strength(server, r), dev.primordia.neoforge.money.Money.balance(p));
            boolean has = dev.primordia.neoforge.money.Money.balance(p) >= price;
            acts.add(new CityTalkPayload.Action(PASSAGE, Notify.text("civ.band_talk.act.toll", dev.primordia.neoforge.money.Money.number(price)).getString(), Notify.text(has ? "civ.band_talk.act.toll.hint" : "civ.lord_talk.act.passage.hint_no").getString(), has));
            notes.add(Notify.text("civ.meeting.answer", MeetingRules.ANSWER / 20));
            Net.send(p, new CityTalkPayload(speaker, r.city().toString(), Roamers.who(server, r), said, notes, acts));
            return;
        }
        boolean ask = can && !said_no;
        acts.add(new CityTalkPayload.Action(GIVE_UP, Notify.text("civ.band_talk.act.give_up").getString(), Notify.text(ask ? "civ.band_talk.act.give_up.hint" : can ? "civ.band_talk.act.hint_asked" : "civ.band_talk.act.hint" + why).getString(), ask));
        acts.add(new CityTalkPayload.Action(BRIBE, Notify.text("civ.band_talk.act.bribe").getString(), Notify.text(ask ? "civ.band_talk.act.bribe.hint" : can ? "civ.band_talk.act.hint_asked" : "civ.band_talk.act.hint" + why).getString(), ask));
        Net.send(p, new CityTalkPayload(speaker, r.city().toString(), Roamers.who(server, r), said, notes, acts));
    }

    // ---- caravans -----------------------------------------------------------------------------------------------------

    private static boolean atWar(ServerPlayer p, Roamer r) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        RivalCity c = Clans.home(p.server, r.city()).orElse(null);
        return t != null && c != null && atWar(p.server, c, t);
    }

    /** What a caravan has that a threat could get out of it: its money and its crates at their usual price. */
    private static double carries(MinecraftServer server, Roamer r) {
        var t = dev.primordia.neoforge.civ.rival.Caravans.trade(server, r.id());
        return t.money() + t.crates().entrySet().stream().mapToDouble(e -> e.getValue() * dev.primordia.core.civ.rival.CityGoods.worth(e.getKey())).sum();
    }

    /**
     * A city's caravan is spoken to: where it is going and how many guard it. It can be attacked, or told to hand its goods over or to pay, which it
     * does by chance the weaker it is (Bannerlord's sums for caravans). Taken either way it is as if its cart were stopped: its city holds it against the town.
     */
    private static void caravan(ServerPlayer p, Roamer r, int speaker, Component said) {
        MinecraftServer server = p.server;
        listen(server, r.id());
        Party own = Meetings.ready(p).orElse(null);
        FieldForce foes = foes(server, r).orElse(null);
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        Pair pair = new Pair(p.getUUID(), r.id());
        boolean paid = bribed.get().containsKey(pair), said_no = asked.get().containsKey(pair), war = atWar(p, r);
        int here = own == null ? 0 : Armies.number(server, own), there = Roamers.number(server, r);
        notes.add(Notify.text("civ.band_talk.doing", Roamers.doing(server, r)));
        if (own != null) {
            double us = Meetings.ours(p, own), them = strength(server, r);
            notes.add(Notify.text("civ.meeting.numbers", here, there));
            notes.add(Notify.text(us >= them * 1.5 ? "civ.meeting.stronger" : them >= us * 1.5 ? "civ.meeting.weaker" : "civ.meeting.even"));
        } else notes.add(Notify.text("civ.lord_talk.with", there));
        if (paid) notes.add(Notify.text("civ.band_talk.paid"));
        else if (!war) notes.add(Notify.text("civ.caravan_talk.peace"));
        boolean can = own != null && foes != null && !paid, lone = own == null && foes != null && !paid;
        String no = Notify.text(paid ? "civ.band_talk.act.hint_paid" : own == null ? "civ.band_talk.act.hint_no" : "civ.band_talk.act.hint_none").getString();
        acts.add(new CityTalkPayload.Action(FIGHT, Notify.text("civ.caravan_talk.act.attack").getString(), can || lone ? Notify.text(lone ? "civ.band_talk.act.fight.hint_alone" : "civ.caravan_talk.act.attack.hint").getString() : no, can || lone));
        if (can) friends(p, here, there, notes, acts);
        FieldForce ours = can ? ours(p, foes) : null;
        acts.add(new CityTalkPayload.Action(SEND, Notify.text("civ.meeting.act.send").getString(), ours != null ? SentTroops.hint(p, ours, foes).getString() : no, ours != null));
        boolean ask = can && !said_no;
        String wait = ask ? "" : can ? Notify.text("civ.band_talk.act.hint_asked").getString() : no;
        acts.add(new CityTalkPayload.Action(GIVE_UP, Notify.text("civ.caravan_talk.act.goods").getString(), ask ? Notify.text("civ.caravan_talk.act.goods.hint").getString() : wait, ask));
        acts.add(new CityTalkPayload.Action(BRIBE, Notify.text("civ.caravan_talk.act.pay", dev.primordia.neoforge.money.Money.number(MeetingRules.caravanPays(carries(server, r)))).getString(), ask ? Notify.text("civ.caravan_talk.act.pay.hint").getString() : wait, ask));
        Net.send(p, new CityTalkPayload(speaker, r.city().toString(), Roamers.who(server, r), said, notes, acts));
    }

    private static void caravanAct(ServerPlayer p, Roamer r, Met m, String action) {
        MinecraftServer server = p.server;
        Pair pair = new Pair(p.getUUID(), r.id());
        Party own = Meetings.ready(p).orElse(null);
        long now = WorldClock.now(server);
        FieldForce foes = bribed.get().containsKey(pair) ? null : foes(server, r).orElse(null), ours = foes == null || own == null ? null : ours(p, foes);
        if (foes != null && own == null && action.equals(FIGHT)) alone(p, r, m, foes);
        if (ours == null) return;
        double us = Meetings.ours(p, own), them = strength(server, r), luck = server.overworld().getRandom().nextDouble();
        switch (action) {
            case FIGHT, Meetings.OWN -> start(p, r, null, m, action.equals(Meetings.OWN));
            case SEND -> {
                m.fighting = true;
                SentTroops.fight(p, ours, foes);
                end(server, p.getUUID(), m);
            }
            case GIVE_UP -> {
                if (asked.get().containsKey(pair)) return;
                if (luck < MeetingRules.gives(us, them, MeetingRules.CARAVAN_SURRENDERS)) {
                    Notify.news(p, Notify.Tone.NEWS, "civ.caravan_talk.gave", Roamers.who(server, r));
                    end(server, p.getUUID(), m);
                    dev.primordia.neoforge.civ.rival.RivalRoads.take(server, r.id(), RivalCities.townOf(server, p.getUUID()).map(Town::id).orElse(null));
                } else {
                    asked.get().put(pair, now + MeetingRules.PARTED);
                    caravan(p, r, m.speaker, Notify.text("civ.caravan_talk.said.never"));
                }
            }
            case BRIBE -> {
                if (asked.get().containsKey(pair)) return;
                int sum = MeetingRules.caravanPays(carries(server, r));
                if (sum > 0 && luck < MeetingRules.gives(us, them, MeetingRules.CARAVAN_BRIBES)) {
                    dev.primordia.neoforge.money.Money.earn(p, sum, dev.primordia.core.money.MoneyRules.PASSAGE);
                    bribed.get().put(pair, now + MeetingRules.BRIBED);
                    caravan(p, r, m.speaker, Notify.text("civ.band_talk.said.pays", dev.primordia.neoforge.money.Money.number(sum)));
                } else {
                    asked.get().put(pair, now + MeetingRules.PARTED);
                    caravan(p, r, m.speaker, Notify.text("civ.caravan_talk.said.never"));
                }
            }
            default -> {}
        }
    }

    private static void bandAct(ServerPlayer p, Roamer r, Met m, String action) {
        MinecraftServer server = p.server;
        Pair pair = new Pair(p.getUUID(), r.id());
        Party own = Meetings.ready(p).orElse(null);
        long now = WorldClock.now(server);
        if (action.equals(PASSAGE)) {
            int price = MeetingRules.toll(own == null ? alone(p) : Meetings.ours(p, own), strength(server, r), dev.primordia.neoforge.money.Money.balance(p));
            if (!m.caught || !dev.primordia.neoforge.money.Money.pay(p, price, dev.primordia.core.money.MoneyRules.ROBBED)) return;
            Notify.news(p, Notify.Tone.NEWS, "civ.band_talk.tolled", dev.primordia.neoforge.money.Money.number(price), Roamers.who(server, r));
            Roamers.hold(r.id(), 0);
            end(server, p.getUUID(), m);
            parted.get().put(pair, now + MeetingRules.PASSAGE_LASTS);
            return;
        }
        FieldForce foes = bribed.get().containsKey(pair) ? null : foes(server, r).orElse(null), ours = foes == null || own == null ? null : ours(p, foes);
        if (foes != null && own == null && action.equals(FIGHT)) alone(p, r, m, foes);
        if (ours == null) return;
        double us = Meetings.ours(p, own), them = strength(server, r), luck = server.overworld().getRandom().nextDouble();
        switch (action) {
            case FIGHT, Meetings.OWN -> start(p, r, null, m, action.equals(Meetings.OWN));
            case SEND -> {
                begins(server, m, r);
                SentTroops.fight(p, ours, foes);
                end(server, p.getUUID(), m);
            }
            case GIVE_UP -> {
                if (asked.get().containsKey(pair)) return;
                if (luck < MeetingRules.gives(us, them, MeetingRules.BAND_SURRENDERS)) {
                    Notify.news(p, Notify.Tone.NEWS, "civ.band_talk.gave_up", Roamers.who(server, r));
                    begins(server, m, r); // the party's ledger finds whose it was by this
                    SentTroops.yielded(p, ours, foes);
                    end(server, p.getUUID(), m);
                } else {
                    asked.get().put(pair, now + MeetingRules.PARTED);
                    band(p, r, m.speaker, Notify.text("civ.band_talk.said.never"));
                }
            }
            case BRIBE -> {
                if (asked.get().containsKey(pair)) return;
                if (luck < MeetingRules.gives(us, them, MeetingRules.BAND_BRIBES)) {
                    int sum = MeetingRules.BAND_BRIBE * r.roster().size();
                    dev.primordia.neoforge.money.Money.earn(p, sum, dev.primordia.core.money.MoneyRules.PASSAGE);
                    bribed.get().put(pair, now + MeetingRules.BRIBED);
                    band(p, r, m.speaker, Notify.text("civ.band_talk.said.pays", dev.primordia.neoforge.money.Money.number(sum)));
                } else {
                    asked.get().put(pair, now + MeetingRules.PARTED);
                    band(p, r, m.speaker, Notify.text("civ.band_talk.said.never"));
                }
            }
            default -> {}
        }
    }

    /** The talk or the fight is over. A lord who came after a player, or fought them, leaves them alone for a while. */
    private static void end(MinecraftServer server, UUID player, Met m) {
        met.get().remove(player);
        if (m.caught || m.fighting) parted.get().put(new Pair(player, m.party), WorldClock.now(server) + MeetingRules.PARTED);

        if (met.get().values().stream().anyMatch(o -> o.party.equals(m.party))) return;
        Roamers.hold(m.party, 0);
        for (UUID o : m.beside) Roamers.hold(o, 0);
        if (m.ally != null) Roamers.hold(m.ally, 0);
        for (UUID o : m.allies) Roamers.hold(o, 0);
    }

    // ---- the fight ----------------------------------------------------------------------------------------------------

    /** They fight, and whoever was in danger from them is written down before anybody has gone on. */
    private static void begins(MinecraftServer server, Met m, Roamer r) {
        m.fighting = true;
        met.get().entrySet().stream().filter(e -> e.getValue() == m).findFirst().flatMap(e -> RivalCities.townOf(server, e.getKey())).ifPresent(t -> dev.primordia.neoforge.civ.war.WonOver.attacked(server, r, t.id()));
        m.saves = with(server, r).stream().flatMap(o -> Roamers.threatens(server, o).stream()).distinct().toList();
    }

    /** @param alone no friend may ride in */
    private static void start(ServerPlayer p, Roamer r, RivalCity c, Met m, boolean alone) {
        MinecraftServer server = p.server;
        Party party = Meetings.ready(p).orElse(null);
        FieldForce foes = party == null ? null : foes(server, r).orElse(null);
        FieldForce own = foes == null ? null : ours(p, foes);
        if (own == null) return;
        begins(server, m, r);
        m.beside = Roamers.beside(server, r).stream().map(Roamer::id).toList();
        Roamers.hold(r.id(), WorldClock.now(server) + FIGHTS);
        for (UUID o : m.beside) Roamers.hold(o, WorldClock.now(server) + FIGHTS);
        // Before a city they besiege, its garrison comes out to fight beside the player (docs/joining-battles.md, "Defending a city"). It takes a battlefield.
        FieldForce out = sally(p, r).orElse(null), both = out == null ? null : own.with(out);
        if (both != null && RideIn.field(p, both, foes, alone, Roamers.who(server, r))) {
            Notify.chat(p, Notify.Tone.HINT, "civ.join.sally", out.ledger().from(server), out.count());
            return;
        }
        if (RideIn.field(p, own, foes, alone, Roamers.who(server, r))) return;
        m.formed = m.fought = true; // they fight once
        here(p, party, r, own, foes);
    }

    /**
     * The garrison of the city a lord besieges, as it comes out to fight him beside a player: every one of its troops at home who can fight.
     * Empty if he besieges none, or the player's town is at war with that city itself.
     */
    private static Optional<FieldForce> sally(ServerPlayer p, Roamer r) {
        MinecraftServer server = p.server;
        if (!dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.JOIN_BATTLES)) return Optional.empty();
        RivalCity c = dev.primordia.neoforge.civ.war.SiegeAllies.besieges(server, r).orElse(null);
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        Genome body = c == null ? null : SpeciesRegistry.get(server).find(c.species()).map(s -> s.body()).orElse(null);
        if (t == null || body == null || fights(server, c, t)) return Optional.empty();
        Map<UUID, Squad> squads = new HashMap<>();
        List<FieldForce.Unit> units = new ArrayList<>();
        for (var d : dev.primordia.neoforge.civ.war.SiegeAllies.garrison(server, c)) {
            Squad q = d.squad();
            Troop troop = q.troop().or(() -> FieldForce.best(Troop.Group.LINE, q.rank().tier())).orElse(null);
            if (troop == null) continue;
            squads.put(q.id(), q.troop().isPresent() ? q : new Squad(q.id(), q.rank(), Optional.of(troop), q.size(), q.hurt(), q.species(), q.home(), q.xp(), q.unpaid()));
            units.add(new FieldForce.Unit(troop, d.fit(), d.fit() >= FieldForce.CAPTAINED, q.id()));
        }
        int colour = Civilizations.colour(server, c);
        return units.isEmpty() ? Optional.empty() : Optional.of(new FieldForce(body, colour, Plan.Nature.city(Math.min(5, c.level())), units, new Sally(c.id(), c.name(), body, colour, squads)));
    }

    /** Where a garrison that came out to fight beside a player is written down: whoever falls is the city's loss, at once. */
    private record Sally(UUID city, String name, Genome body, int colour, Map<UUID, Squad> squads) implements FieldLedger {
        @Override
        public Optional<FieldLedger.Home> home(MinecraftServer server, @Nullable UUID squad) {
            return Clans.home(server, city).map(FieldLedger.Home::of);
        }

        @Override
        public Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit) {
            Squad s = squads.get(unit.squad());
            return s == null ? Optional.empty() : Armies.fighter(level, city, s, body, colour);
        }

        @Override
        public boolean healer(MinecraftServer server) {
            return false;
        }

        @Override
        public void fell(MinecraftServer server, FieldForce.Unit unit, boolean killed) {
            dev.primordia.neoforge.civ.war.SiegeAllies.garrisonFell(server, city, unit.squad(), killed);
        }

        @Override
        public Optional<Squad> squad(UUID squad) {
            return Optional.ofNullable(squads.get(squad)).map(s -> new Squad(s.id(), s.rank(), s.troop(), s.size(), s.hurt(), body.id(), s.home(), s.xp(), s.unpaid()));
        }

        @Override
        public String from(MinecraftServer server) {
            return name;
        }

        @Override
        public Optional<UUID> onRoads() {
            return Optional.of(city);
        }

        @Override
        public Optional<Squad> captured(MinecraftServer server, UUID squad, int n) {
            return Optional.empty();
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {}

        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride) {}
    }

    /** One with nobody beside them fights robbers where they stand: lost if they die, and nobody's if they get away. */
    private static void alone(ServerPlayer p, Roamer r, Met m, FieldForce foes) {
        begins(p.server, m, r);
        m.formed = m.fought = m.alone = true;
        Roamers.hold(r.id(), WorldClock.now(p.server) + FIGHTS);
        Vec3 theirs = Roamers.bearer(r.id()).map(CreatureEntity::position).orElseGet(() -> Meetings.ground(p.serverLevel(), r.x(), r.z()));
        Meetings.fight(p.getUUID(), new SmallFight(p, new FieldForce(foes.body(), 0x3F6FD8, foes.nature(), List.of(), null), p.position(), foes, theirs));
        Notify.bar(p, Notify.Tone.DANGER, "civ.band_talk.alone");
        p.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.BATTLE_HORN_OURS.get(), SoundSource.NEUTRAL, 1, 1);
    }

    /** What a player with no army is worth in a fight, on the measure an army's strength is ({@link Meetings#ours}). */
    static double alone(ServerPlayer p) {
        return MeetingRules.alone(p.getMaxHealth(), p.getArmorValue(), p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE));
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
        long now = WorldClock.now(server);
        parted.get().values().removeIf(until -> until <= now);
        asked.get().values().removeIf(until -> until <= now);
        bribed.get().values().removeIf(until -> until <= now);
        for (var e : List.copyOf(met.get().entrySet())) {
            Met m = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (m.duel) home(server, e.getKey(), m, p, now);
            else if (m.fighting) fighting(server, e.getKey(), m, p);
            else if (p == null || Roamers.bearer(m.party).filter(b -> b.level() == p.level() && b.distanceTo(p) <= (m.caught ? MeetingRules.AWAY : HEARS)).isEmpty()) {
                if (p != null && m.caught) p.closeContainer();
                end(server, e.getKey(), m);
            } else if (m.caught && now - m.since >= MeetingRules.ANSWER) attack(p, m);
        }
        if (TownSides.enabled()) for (ServerPlayer p : server.getPlayerList().getPlayers()) look(p, now);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) robbers(p, now);
    }

    /**
     * Robbers who go for a player ({@link Roamers} weighs that, for one with an army and one alone) have come up to them and want their money.
     * The player pays, fights, or is attacked.
     */
    private static void robbers(ServerPlayer p, long now) {
        MinecraftServer server = p.server;
        if (Meetings.busy(p.getUUID()) || met.get().containsKey(p.getUUID()) || !p.isAlive() || !p.gameMode.isSurvival() || !p.serverLevel().canSeeSky(p.blockPosition().above())) return;
        UUID as = Meetings.ready(p).map(Party::id).orElse(p.getUUID());
        String dim = p.level().dimension().location().toString();
        for (Roamer r : Roamers.all(server)) {
            if (!r.band() || !r.dim().equals(dim) || r.from(p.getX(), p.getZ()) > MeetingRules.CALL || !r.purpose().same(Roamer.Goal.HUNT, as) || spared(p.getUUID(), r)) continue;
            CreatureEntity bearer = Roamers.bearer(r.id()).orElse(null);
            if (bearer == null || foes(server, r).isEmpty() || met.get().values().stream().anyMatch(m -> m.party.equals(r.id()))) continue;
            Met m = new Met(r.id(), bearer.getId());
            m.caught = true;
            m.since = now;
            met.get().put(p.getUUID(), m);
            Roamers.hold(r.id(), now + MeetingRules.ANSWER + 2 * SmallFight.LOOK);
            p.playNotifySound(net.minecraft.sounds.SoundEvents.RAID_HORN.value(), SoundSource.NEUTRAL, 32, 1.3f);
            band(p, r, bearer.getId(), Notify.text("civ.band_talk.said.caught"));
            return;
        }
    }

    /** Whether robbers leave a player be for now: they fought, the player paid them, or they paid the player. */
    public static boolean spared(UUID player, Roamer r) {
        Pair pair = new Pair(player, r.id());
        return parted.get().containsKey(pair) || bribed.get().containsKey(pair);
    }

    /**
     * Everybody on the road robbers could go for: a player with their army, and one alone, who counts as their own strength and has
     * their own id for the party's. The town is null for one who has none.
     */
    public static List<Army> travellers(MinecraftServer server) {
        List<Army> out = new ArrayList<>();
        List<ServerPlayer> all = new ArrayList<>(server.getPlayerList().getPlayers());
        all.addAll(onRoad.get());
        for (ServerPlayer p : all) {
            if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || !p.isAlive() || !p.gameMode.isSurvival() || Fields.phase(p).isPresent()) continue;
            Party own = Meetings.ready(p).orElse(null);
            boolean open = !Meetings.busy(p.getUUID()) && !met.get().containsKey(p.getUUID()) && p.serverLevel().canSeeSky(p.blockPosition().above());
            out.add(new Army(p.getUUID(), own == null ? p.getUUID() : own.id(), RivalCities.townOf(server, p.getUUID()).orElse(null), p.level().dimension().location().toString(), p.getX(), p.getZ(),
                    own == null ? alone(p) : Meetings.ours(p, own), dev.primordia.core.civ.war.PartyRules.WALK * (own == null ? p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED) / 0.1 : Armies.pace(server, own)), open, dev.primordia.neoforge.skill.Tracks.shown(p)));
        }
        return out;
    }

    /**
     * A lord who goes for a player's army ({@link Roamers} weighs that) has come up to it and calls out to it,
     * as a city's army does ({@link Meetings}). The player answers, pays for safe passage, gets away if faster, or is attacked.
     */
    private static void look(ServerPlayer p, long now) {
        MinecraftServer server = p.server;
        if (Meetings.busy(p.getUUID()) || met.get().containsKey(p.getUUID()) || !p.serverLevel().canSeeSky(p.blockPosition().above())) return;
        Party own = Meetings.ready(p).orElse(null);
        Town t = own == null ? null : RivalCities.townOf(server, p.getUUID()).orElse(null);
        if (t == null) return;
        String dim = p.level().dimension().location().toString();
        for (Roamer r : Roamers.all(server)) {
            if (!r.lord() || !r.dim().equals(dim) || r.inside(now) || r.from(p.getX(), p.getZ()) > MeetingRules.CALL || !r.purpose().same(Roamer.Goal.HUNT, own.id()) || Roamers.leaderless(server, r)) continue;
            RivalCity c = Clans.home(server, r.city()).orElse(null);
            if (c == null || !atWar(server, c, t) || leaves(server, p.getUUID(), r)) continue;
            if (met.get().values().stream().anyMatch(m -> m.party.equals(r.id())) || dev.primordia.neoforge.civ.war.TownRaids.lordAt(t.id(), r.id())) continue;
            CreatureEntity bearer = Roamers.bearer(r.id()).orElse(null);
            if (bearer == null || foes(server, r).isEmpty()) continue;
            Met m = new Met(r.id(), bearer.getId());
            m.caught = true;
            m.since = now;
            met.get().put(p.getUUID(), m);
            Roamers.hold(r.id(), now + MeetingRules.ANSWER + 2 * SmallFight.LOOK);
            p.playNotifySound(net.minecraft.sounds.SoundEvents.RAID_HORN.value(), SoundSource.NEUTRAL, 32, 0.9f);
            page(p, r, c, bearer.getId(), Notify.text("civ.lord_talk.said.caught" + (c.trait() == RivalTrait.MARTIAL ? "_martial" : ""), t.name()));
            return;
        }
    }

    /**
     * A player's army as the lords near it see it ({@link Roamers}).
     *
     * @param strength with the captains who go along, and with what its troops' bodies bring; {@link #scale} makes it a lord's own measure
     * @param pace     blocks a second
     * @param open     whether anybody could come after it now: it is under the open sky, and neither speaks nor fights
     * @param shown    how far off it is noticed, as a share of how far one is with an ordinary body at its head ({@link dev.primordia.core.skill.ScoutRules#shown})
     */
    public record Army(UUID player, UUID party, Town town, String dim, double x, double z, double strength, double pace, boolean open, double shown) {}

    /** The armies players have with them now. */
    public static List<Army> armies(MinecraftServer server) {
        if (!TownSides.enabled()) return List.of();
        List<Army> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Party own = Meetings.ready(p).orElse(null);
            Town t = own == null ? null : RivalCities.townOf(server, p.getUUID()).orElse(null);
            if (t == null) continue;
            boolean open = !Meetings.busy(p.getUUID()) && !met.get().containsKey(p.getUUID()) && p.serverLevel().canSeeSky(p.blockPosition().above()) && !dev.primordia.neoforge.civ.war.Sieges.assaults(p); // nobody breaks into an assault
            out.add(new Army(p.getUUID(), own.id(), t, p.level().dimension().location().toString(), p.getX(), p.getZ(), Meetings.ours(p, own),
                    dev.primordia.core.civ.war.PartyRules.WALK * Armies.pace(server, own), open, dev.primordia.neoforge.skill.Tracks.shown(p)));
        }
        return out;
    }

    /** What one of a lord's troops brings by their body: a player's army over this is on the measure lords weigh each other by. */
    public static double scale(MinecraftServer server, Roamer r) {
        return Math.max(1e-6, Meetings.worth(body(server, r).orElse(null)));
    }

    /** Whether a lord leaves a player alone for now: they parted not long ago, or the player paid that lord's side. */
    public static boolean leaves(MinecraftServer server, UUID player, Roamer r) {
        return RivalCities.townOf(server, player).filter(t -> dev.primordia.neoforge.civ.war.WonOver.spares(server, r, t.id())).isPresent() || parted.get().containsKey(new Pair(player, r.id())) || parted.get().containsKey(new Pair(player, RealmWars.side(server, r.city())));
    }

    /** No answer came: they attack. */
    private static void attack(ServerPlayer p, Met m) {
        MinecraftServer server = p.server;
        Roamer r = Roamers.get(server, m.party).orElse(null);
        RivalCity c = r == null ? null : Clans.home(server, r.city()).orElse(null);
        p.closeContainer(); // the talk, if it is still open
        if (r != null && r.band()) {
            FieldForce foes = foes(server, r).orElse(null);
            Notify.news(p, Notify.Tone.DANGER, "civ.lord_talk.they_attack", Roamers.who(server, r));
            if (Meetings.ready(p).isPresent()) start(p, r, c, m, false);
            else if (foes != null) alone(p, r, m, foes);
        } else if (c != null) {
            Notify.news(p, Notify.Tone.DANGER, "civ.lord_talk.they_attack", Roamers.who(server, r));
            start(p, r, c, m, false);
        }
        if (!m.fighting) end(server, p.getUUID(), m);
    }

    /** Whether a player's army gets away from a lord by turning round: if it is faster, or the lord would not follow. */
    private static boolean away(ServerPlayer p, Party own, Roamer r, RivalCity c) {
        return MeetingRules.getsAway(dev.primordia.core.civ.war.PartyRules.pace(Armies.units(p.server, own).stream().map(Armies.Unit::squad).toList()), Roamers.pace(r),
                Meetings.ours(p, own), strength(p.server, r), c.trait() == RivalTrait.MARTIAL);
    }

    /** One look at a fight that is on: where it got to, and whether it is over. */
    private static void fighting(MinecraftServer server, UUID player, Met m, @Nullable ServerPlayer p) {
        if (Meetings.fightsHere(player)) return;
        Fields.Phase phase = Fields.phaseOf(player).orElse(null); // it goes on without them while a friend is there
        if (phase != null) {
            m.formed |= phase == Fields.Phase.FORMING || phase == Fields.Phase.FOUGHT;
            m.fought |= phase == Fields.Phase.FOUGHT;
            return;
        }
        if (!m.formed && p != null && m.ally == null) { // the battlefield could not be made: they fight it out where they are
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
        end(server, player, m); // over: who won is written down by the party's own ledger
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
        if (r.lord()) all.addAll(Roamers.beside(server, r));
        return all;
    }

    private static Optional<Genome> body(MinecraftServer server, Roamer r) {
        // Robbers are of no city: they look as the best of them does, as on the road.
        if (!r.lord()) return r.roster().stacks().stream().max(java.util.Comparator.comparing(Squad::rank)).flatMap(q -> SpeciesRegistry.get(server).find(q.species())).map(s -> s.body());
        return Clans.home(server, r.city()).flatMap(c -> SpeciesRegistry.get(server).find(c.species())).map(s -> s.body());
    }

    /** A lord's party as a side of a battle: every one of its troops who can fight, and those of the lords who stand beside it. They all fight in the look of the one spoken to. */
    static Optional<FieldForce> foes(MinecraftServer server, Roamer r) {
        RivalCity c = Clans.home(server, r.city()).orElse(null);
        Genome body = body(server, r).orElse(null);
        if (r.lord() && c == null || body == null) return Optional.empty();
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
        int colour = r.band() || c == null ? 0x3A3A3A : Civilizations.colour(server, c);
        // Each lord and ruler among them fights in person on a battlefield, among their own troops (docs/leaders.md, "On the field").
        List<FieldForce.Lead> leads = new ArrayList<>();
        for (Roamer o : with(server, r)) {
            if (!o.lord() || Roamers.leaderless(server, o)) continue;
            java.util.Set<UUID> own = new java.util.HashSet<>();
            of.forEach((squad, whose) -> {
                if (whose.equals(o.id())) own.add(squad);
            });
            Leaders.of(server, o.city()).filter(l -> !own.isEmpty())
                    .ifPresent(l -> leads.add(new FieldForce.Lead(l.id(), o.city(), new net.minecraft.nbt.CompoundTag(), Math.min(5, dev.primordia.core.civ.roam.LeaderRules.rank(Roamers.rules(server, o.city())).tier()), own, o.city())));
        }
        return units.isEmpty() ? Optional.empty() : Optional.of(new FieldForce(body, colour, r.lord() ? Plan.Nature.city(Math.min(5, c.level())) : Plan.Nature.RAIDERS, units,
                new Lord(r.id(), r.city(), body, colour, squads, of, had, new HashMap<>(), new java.util.HashSet<>(), new java.util.HashSet<>()), leads));
    }

    /**
     * Where a lord's party is written down, and those of the lords beside it.
     *
     * @param of  whose each squad is
     * @param had how many each party was when the fight began, the one spoken to first
     * @param dead how many of each squad were killed so far; whoever was only hurt may be a captive by the end
     * @param there the cities whose lord or ruler stood on the field in person, and {@code down} those of them who went down there
     */
    private record Lord(UUID party, UUID city, Genome body, int colour, Map<UUID, Squad> squads, Map<UUID, UUID> of, Map<UUID, Integer> had, Map<UUID, Integer> dead, java.util.Set<UUID> there, java.util.Set<UUID> down) implements FieldLedger {
        @Override
        public Optional<FieldLedger.Home> home(MinecraftServer server, @Nullable UUID squad) {
            return Roamers.get(server, party).filter(Roamer::lord).flatMap(r -> Clans.home(server, city)).map(FieldLedger.Home::of);
        }

        @Override
        public void dress(MinecraftServer server, FieldForce.Lead lead, CreatureEntity c) {
            if (lead.leads() == null) return;
            Roamers.dress(server, lead.leads(), c);
            c.setCustomName(Roamers.leader(server, lead.leads()));
            there.add(lead.leads());
        }

        @Override
        public void leaderFell(MinecraftServer server, FieldForce.Lead lead) {
            if (lead.leads() != null) down.add(lead.leads());
        }

        /** Whether a party's leader was seen to go down or not to; null where they had no body, so that it is left to chance as ever. */
        @javax.annotation.Nullable
        private Boolean seen(Roamer r) {
            return there.contains(r.city()) ? down.contains(r.city()) : null;
        }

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
            if (killed) dead.merge(unit.squad(), 1, Integer::sum);
            if (whose != null) Roamers.fell(server, whose, unit.squad(), killed);
        }

        @Override
        public Optional<Squad> squad(UUID squad) {
            return Optional.ofNullable(squads.get(squad)).map(s -> new Squad(s.id(), s.rank(), s.troop(), s.size(), s.hurt(), body.id(), s.home(), s.xp(), s.unpaid()));
        }

        @Override
        public String goods(MinecraftServer server) {
            if (Roamers.get(server, party).filter(Roamer::band).isPresent()) return Roamers.get(server, party).flatMap(Roamer::loot).map(Roamer.Loot::item).orElse(""); // what they carried off, if anything
            // What a lord carries most of, if he carries anything: that is what lies on the field. Otherwise what his city is known for.
            Map<String, Integer> packed = new HashMap<>();
            for (UUID id : had.keySet()) Roamers.get(server, id).filter(Roamer::lord).ifPresent(r -> r.pack().crates().forEach((k, n) -> packed.merge(k, n, Integer::sum)));
            return packed.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey)
                    .orElseGet(() -> RivalCityData.get(server).get(city).map(RivalCity::speciality).orElse(""));
        }

        /** A beaten lord's money, his goods, and those he held: the winner's, as a lord who beats another has them. */
        @Override
        public Carried carried(MinecraftServer server, boolean goods) {
            int money = 0;
            Map<String, Integer> items = new java.util.TreeMap<>();
            List<Squad> freed = new ArrayList<>();
            for (UUID id : had.keySet()) {
                if (Roamers.get(server, id).filter(Roamer::lord).isEmpty()) continue;
                dev.primordia.core.civ.roam.Pack took = Roamers.plundered(server, id, goods);
                money += took.money();
                took.crates().forEach((k, n) -> items.merge(k, n * dev.primordia.core.civ.rival.TradeRoute.CRATE, Integer::sum));
                freed.addAll(took.captives().stacks());
            }
            return new Carried(money, items, freed);
        }

        @Override
        public boolean has(@Nullable UUID squad) {
            return squads.containsKey(squad);
        }

        @Override
        public Optional<UUID> onRoads() {
            return Optional.of(party);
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
            return Optional.of(new Squad(UUID.randomUUID(), s.rank(), s.troop(), n, List.of(), body.id(), s.home(), 0, 0));
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {}

        /**
         * What comes of a battle players joined for whoever took a side in it (docs/joining-battles.md): the city of the lord they fought beside
         * thinks better of their town, and so does its ruler's; the city of the lord they fought thinks worse. Nothing for a battle they left.
         * Every town that took a side has its part in this.
         */
        private void remembered(MinecraftServer server, Armies.Outcome how) {
            for (Met m : met.get().values()) {
                if (!m.fighting || m.ally == null || !m.ally.equals(party) && !m.party.equals(party)) continue;
                boolean ally = m.ally.equals(party);
                String lord = Roamers.get(server, party).map(r -> Roamers.who(server, r).getString()).orElse("");
                for (UUID town : (ally ? m.against : m.with).keySet()) RivalCities.addRelation(server, city, town, -GRUDGE, "you fought for its enemy");
                if (how != Armies.Outcome.DRAWN) (ally ? m.with : m.against).forEach((town, share) -> {
                    int thanks = (int) Math.round((THANKS_LEAST + (THANKS_MOST - THANKS_LEAST) * share) * (how == Armies.Outcome.WON ? 1 : 0.5));
                    RivalCities.addRelation(server, city, town, thanks, "you fought beside its lord");
                    UUID seat = Civilizations.seat(server, city);
                    if (seat != null && !seat.equals(city)) RivalCities.addRelation(server, seat, town, thanks, "you fought beside its lord");
                    dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).ifPresent(t -> dev.primordia.neoforge.civ.rival.RivalActs.tell(server, t,
                            Notify.text("civ.join." + (how == Armies.Outcome.WON ? "won" : "lost"), lord, thanks).withStyle(net.minecraft.ChatFormatting.GOLD)));
                });
            }
        }

        /** The fight is over. Whoever of theirs is gone for good counts for the war, and each beaten lord goes home, into hiding, or falls. */
        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride) {
            UUID player = met.get().entrySet().stream().filter(e -> e.getValue().party.equals(party) && e.getValue().fighting).map(Map.Entry::getKey).findFirst().orElse(null);
            Town t = player == null ? null : RivalCities.townOf(server, player).orElse(null);
            ServerPlayer p = player == null ? null : server.getPlayerList().getPlayer(player);
            boolean alone = player != null && met.get().get(player).alone;
            List<dev.primordia.core.civ.rival.Thanks.Saved> saves = player == null || how != Armies.Outcome.LOST ? List.of() : met.get().get(player).saves;
            List<Roamer> lords = new ArrayList<>(); // the beaten, and whom they have lost
            Map<UUID, List<Squad>> gone = new HashMap<>();
            UUID other = against(server, party); // a battle players joined between two lords: each counts its fallen for their own war too
            remembered(server, how);
            for (var e : had.entrySet()) {
                Roamer r = Roamers.get(server, e.getKey()).orElse(null);
                if (r == null) continue;
                if (r.caravan()) { // a beaten caravan is taken, as one whose cart was stopped; any other goes on
                    if (how == Armies.Outcome.LOST) dev.primordia.neoforge.civ.rival.RivalRoads.take(server, r.id(), t == null ? null : t.id());
                    else Roamers.hold(r.id(), 0);
                    continue;
                }
                if (r.band()) { // robbers who are beaten are gone; any other go on as they were
                    if (how == Armies.Outcome.LOST) {
                        if (p != null) Notify.news(p, Notify.Tone.NEWS, "civ.band_talk.scattered", Roamers.who(server, r));
                        Roamers.scattered(server, r.id());
                        if (r.deserters() && t != null) dev.primordia.neoforge.civ.rival.Troubles.beaten(server, r, t, p == null ? t.name() : p.getGameProfile().getName());
                    } else {
                        Roamers.hold(r.id(), 0);
                        int took = how == Armies.Outcome.WON && alone ? MeetingRules.robbed(dev.primordia.neoforge.money.Money.balance(server, player)) : 0;
                        if (took > 0 && dev.primordia.neoforge.money.Money.pay(server, player, took, dev.primordia.core.money.MoneyRules.ROBBED) && p != null) Notify.news(p, Notify.Tone.DANGER, "civ.band_talk.robbed", Roamers.who(server, r), dev.primordia.neoforge.money.Money.number(took));
                    }
                    continue;
                }
                if (t != null) RealmWars.count(server, r.city(), t.id(), Math.max(0, e.getValue() - r.roster().size()), 0, 0);
                if (other != null && r.lord()) RealmWars.count(server, r.city(), other, Math.max(0, e.getValue() - r.roster().size()), 0, 0);
                if (how != Armies.Outcome.LOST) {
                    // One who went down and was not beaten stays with their party, unless they die of it.
                    Component lord = Roamers.who(server, r);
                    if (Boolean.TRUE.equals(seen(r)) && Leaders.wentDown(server, r, false, Component.literal(t == null ? "" : t.name()), server.overworld().getRandom()::nextDouble) == Leaders.Fate.FELL && p != null)
                        Notify.news(p, Notify.Tone.NEWS, "civ.lord_talk.beaten.fell", lord);
                    Roamers.hold(r.id(), 0);
                    continue;
                }
                Component who = Roamers.who(server, r);
                lords.add(r);
                gone.put(r.id(), squads.values().stream().filter(s -> r.id().equals(of.get(s.id())) && dead.containsKey(s.id())).map(s -> s.withHurt(List.of()).withSize(dead.get(s.id()))).toList());
                Leaders.Fate fate = Roamers.beaten(server, r.id(), e.getValue(), Component.literal(t == null ? "" : t.name()), seen(r));
                if (fate == Leaders.Fate.DOWN && t != null) dev.primordia.neoforge.civ.war.LordCaptives.take(server, r.city(), t); // one who went down and lives is the town's captive
                if (p != null && !(fate == Leaders.Fate.DOWN && t != null)) Notify.news(p, Notify.Tone.NEWS, "civ.lord_talk.beaten." + (fate == Leaders.Fate.FELL ? "fell" : fate == Leaders.Fate.DOWN ? "down" : Roamers.get(server, r.id()).isPresent() ? "home" : "broken"), who);
            }
            if (!lords.isEmpty() && p != null) dev.primordia.neoforge.progress.CivFirstEvents.lord(p);
            if (!lords.isEmpty()) Roamers.deserted(server, lords, gone);
            if (t != null) dev.primordia.neoforge.civ.rival.Rescued.thank(server, t, p == null ? t.name() : p.getGameProfile().getName(), saves.stream().filter(x -> Roamers.safe(server, x)).toList());
        }
    }

    // ---- for tests ----------------------------------------------------------------------------------------------------

    public static Optional<Integer> forTestsSpeaker(ServerPlayer p) {
        return Optional.ofNullable(met.get().get(p.getUUID())).map(m -> m.speaker);
    }

    /** One look round a player for a lord who would come after them. Returns whether one called out. */
    public static boolean forTestsLook(ServerPlayer p) {
        look(p, WorldClock.now(p.server));
        Met m = met.get().get(p.getUUID());
        return m != null && m.caught;
    }

    private static final ServerScoped<List<ServerPlayer>> onRoad = ServerScoped.of(ArrayList::new); // memory-only: players a test has on the road who are not on the server's list

    /** A test's own player is one robbers can go for, or with false no longer. */
    public static void forTestsOnRoad(ServerPlayer p, boolean on) {
        onRoad.get().remove(p);
        if (on) onRoad.get().add(p);
    }

    /** One look round a player for robbers who have come for them. Returns whether they called out. */
    public static boolean forTestsRobbers(ServerPlayer p) {
        robbers(p, WorldClock.now(p.server));
        Met m = met.get().get(p.getUUID());
        return m != null && m.caught;
    }

    /** Whether a lord's party leaves a player alone for now. */
    public static boolean forTestsParted(ServerPlayer p, UUID partyOrSide) {
        return parted.get().containsKey(new Pair(p.getUUID(), partyOrSide));
    }

    public static Optional<FieldForce> forTestsFoes(MinecraftServer server, UUID party) {
        return Roamers.get(server, party).flatMap(r -> foes(server, r));
    }
}
