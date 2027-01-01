package dev.primordia.neoforge.civ.field;

import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.ScoutRules;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.RivalArmies;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.BattleFallEvent;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.skill.Tracks;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.nest.CreatureMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * A player's army and a rival city's meeting on the map (docs/battlefields.md, "Meeting an army"): the sighting, the talk before
 * the fight, and where it is fought. Rules: {@link MeetingRules}. The rival's army is {@link RivalArmies}, the player's {@link Armies}.
 */
public final class Meetings {
    private Meetings() {}

    static final String OWN = "fight_own" + CityTalkPayload.CLOSES;
    private static final String FIGHT = "fight" + CityTalkPayload.CLOSES, SEND = "send" + CityTalkPayload.CLOSES, PART = "part" + CityTalkPayload.CLOSES, YIELD = "yield" + CityTalkPayload.CLOSES;

    /** Two armies facing each other. Once the fight is on, {@code battle} is where it got to. */
    private static final class Meeting {
        final UUID player, army;
        /** When the talk began, or while it hasn't, when they met. */
        long since;
        /** {@code formed} once the ground was made, {@code fought} once the fighting began. */
        boolean told, fighting, formed, fought;
        /** The player's own army, once they fight. */
        @Nullable Party own;
        /** The talk's speaker, as the client names it. */
        int speaker = -1;

        Meeting(UUID player, UUID army, long since) {
            this.player = player;
            this.army = army;
            this.since = since;
        }
    }

    private record Pair(UUID player, UUID army) {}

    private static final ServerScoped<Map<UUID, Meeting>> meetings = ServerScoped.of(HashMap::new); // memory-only: after a restart they meet again
    private static final ServerScoped<Map<UUID, SmallFight>> fights = ServerScoped.of(HashMap::new); // memory-only: a restart ends the fight; who fell is written down already
    private static final ServerScoped<Map<Pair, Long>> parted = ServerScoped.of(HashMap::new); // memory-only: until when two armies leave each other alone
    private static final ServerScoped<Set<Pair>> seen = ServerScoped.of(HashSet::new); // memory-only: whom a player was told of
    private static final ServerScoped<Set<Pair>> heard = ServerScoped.of(HashSet::new); // memory-only: and whom they were told that they hear

    static void register() {
        WorldClock.every(SmallFight.LOOK, Meetings::tick);
        Outlook.register();
        WorldClock.every(1, server -> fights.get().values().forEach(SmallFight::fights));
        NeoForge.EVENT_BUS.addListener((BattleFallEvent e) -> fight(e.troop()).ifPresent(f -> f.fell(e.troop(), e.blow().getEntity(), e.killed())));
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            for (SmallFight f : fights.get().values()) if (f.friendly(e.getEntity(), e.getSource().getEntity())) e.setCanceled(true);
            else if (!e.isCanceled()) f.struck(e);
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> fights.get().values().forEach(f -> f.took(e)));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            SmallFight f = e.getEntity() instanceof ServerPlayer p ? fights.get().get(p.getUUID()) : null;
            if (f != null) f.died();
        });
    }

    private static Optional<SmallFight> fight(net.minecraft.world.entity.Entity e) {
        for (SmallFight f : fights.get().values()) if (f.has(e)) return Optional.of(f);
        return Optional.empty();
    }

    /** Whether a player's army is fighting where it stands. */
    public static boolean fightsHere(UUID player) {
        return fights.get().containsKey(player);
    }

    /** A player's fight begins where they stand. It is looked after here until it is over. */
    static void fight(UUID player, SmallFight f) {
        fights.get().put(player, f);
    }

    /** The fight a player is in where they stand. */
    static Optional<SmallFight> fightOf(UUID player) {
        return Optional.ofNullable(fights.get().get(player));
    }

    /** Whether a player's army faces another now, or fights it where it stands. */
    public static boolean busy(UUID player) {
        return meetings.get().containsKey(player) || fights.get().containsKey(player) || LordMeetings.fights(player);
    }

    // ---- each look --------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        fights.get().values().removeIf(f -> !f.tick());
        long now = server.overworld().getGameTime();
        parted.get().values().removeIf(until -> until <= now);
        for (Meeting m : List.copyOf(meetings.get().values())) step(server, m, now);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) look(p, now);
    }

    /** The army a player could fight with here, if they are where armies meet: under the open sky at home. */
    static Optional<Party> ready(ServerPlayer p) {
        if (p.level().dimension() != Level.OVERWORLD || !p.isAlive() || p.isSpectator() || Fields.phase(p).isPresent()) return Optional.empty();
        return Armies.with(p).filter(a -> Armies.number(p.server, a) > 0);
    }

    private static void look(ServerPlayer p, long now) {
        if (busy(p.getUUID())) return;
        Party own = ready(p).orElse(null);
        if (own == null) return;
        ScoutRules.Look look = Tracks.view(p);
        List<RivalArmies.Army> near = RivalArmies.near(p.serverLevel(), p.getX(), p.getZ(), look.most() + MeetingRules.LOST - MeetingRules.SEEN).stream().filter(a -> hostile(p.server, own, a)).toList();
        for (var known : List.of(seen.get(), heard.get())) known.removeIf(s -> s.player.equals(p.getUUID()) && near.stream().noneMatch(a -> a.id().equals(s.army)));
        RivalArmies.Army nearest = null;
        for (RivalArmies.Army a : near) {
            Pair pair = new Pair(p.getUUID(), a.id());
            double far = far(p, a);
            ScoutRules.Notice notice = Tracks.notices(p.serverLevel(), a.x(), a.z(), number(p.server, a), look, far);
            if (notice == ScoutRules.Notice.SEEN && seen.get().add(pair)) sighted(p, a, far);
            else if (notice == ScoutRules.Notice.HEARD && !seen.get().contains(pair) && heard.get().add(pair)) heard(p, a, far);
            if (!parted.get().containsKey(pair) && !taken(a.id()) && (nearest == null || far < far(p, nearest))) nearest = a;
        }
        // Nobody marches into a cave after someone, and a leader inside is met when they come out.
        if (nearest == null || far(p, nearest) > MeetingRules.CALL || !p.serverLevel().canSeeSky(p.blockPosition().above())) return;
        if (city(p.server, nearest).isEmpty() || foes(p.server, nearest).isEmpty()) return;
        meetings.get().put(p.getUUID(), new Meeting(p.getUUID(), nearest.id(), now));
        RivalArmies.hold(p.server, nearest.id(), true);
    }

    private static boolean taken(UUID army) {
        return meetings.get().values().stream().anyMatch(m -> m.army.equals(army));
    }

    private static double far(ServerPlayer p, RivalArmies.Army a) {
        return Math.hypot(a.x() - p.getX(), a.z() - p.getZ());
    }

    /** On its way to the town a party comes from, or from a city that is that town's enemy. */
    public static boolean hostile(MinecraftServer server, Party own, RivalArmies.Army a) {
        if (a.town().equals(own.town())) return true;
        Town t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(own.town()).orElse(null);
        return t != null && city(server, a).filter(c -> RivalCities.relation(server, c, t) <= RivalCityRules.HOSTILE).isPresent();
    }

    private static Optional<RivalCity> city(MinecraftServer server, RivalArmies.Army a) {
        return RivalCityData.get(server).get(a.city());
    }

    private static void sighted(ServerPlayer p, RivalArmies.Army a, double far) {
        city(p.server, a).ifPresent(c -> {
            Notify.news(p, Notify.Tone.DANGER, "civ.meeting.sighted", c.name(), number(p.server, a), (int) Math.round(far), Notify.text("civ.meeting.way." + way(a.x() - p.getX(), a.z() - p.getZ())));
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.NEUTRAL, 32, 0.9f);
        });
    }

    /** Somebody who is heard and not seen: that they are there, and about how many. Who it is, is told once they are seen. */
    private static void heard(ServerPlayer p, RivalArmies.Army a, double far) {
        Notify.news(p, Notify.Tone.DANGER, "civ.meeting.heard", Tracks.about(PartySkills.best(p, Skill.SCOUTING), number(p.server, a), a.id()), (int) Math.round(far), Notify.text("civ.meeting.way." + way(a.x() - p.getX(), a.z() - p.getZ())));
    }

    private static String way(double x, double z) {
        String[] ways = {"east", "south_east", "south", "south_west", "west", "north_west", "north", "north_east"};
        return ways[Math.floorMod((int) Math.round(Math.atan2(z, x) / (Math.PI / 4)), 8)];
    }

    /** One look at two armies that face each other. */
    private static void step(MinecraftServer server, Meeting m, long now) {
        ServerPlayer p = server.getPlayerList().getPlayer(m.player);
        if (m.fighting) {
            fighting(server, m, p);
            return;
        }
        Party own = p == null ? null : ready(p).orElse(null);
        RivalArmies.Army a = own == null ? null : RivalArmies.near(p.serverLevel(), p.getX(), p.getZ(), MeetingRules.AWAY).stream().filter(x -> x.id().equals(m.army)).findFirst().orElse(null);
        if (a == null) { // gone, or they walked away from each other
            if (p != null && m.told) p.closeContainer();
            part(server, m);
            return;
        }
        if (!m.told) {
            CreatureEntity bearer = RivalArmies.bearer(a.id()).orElse(null);
            if (bearer != null) {
                m.since = now;
                talk(p, own, a, m, bearer);
            }
        }
        if (now - m.since < MeetingRules.ANSWER) return;
        if (!m.told) part(server, m); // nobody came to speak
        else if (MeetingRules.wants(ours(p, own) + RideIn.strength(p), strength(server, a), martial(server, a))) {
            Notify.news(p, Notify.Tone.DANGER, "civ.meeting.they_attack", city(server, a).map(RivalCity::name).orElse(""));
            p.closeContainer(); // the talk, if it is still open
            start(p, own, a, m, false);
        } else {
            p.closeContainer();
            part(server, m);
        }
    }

    /** They leave each other alone for a while. */
    private static void part(MinecraftServer server, Meeting m) {
        meetings.get().remove(m.player);
        parted.get().put(new Pair(m.player, m.army), server.overworld().getGameTime() + MeetingRules.PARTED);
        RivalArmies.hold(server, m.army, false);
    }

    // ---- the talk ---------------------------------------------------------------------------------------------

    private static void talk(ServerPlayer p, Party own, RivalArmies.Army a, Meeting m, CreatureEntity bearer) {
        RivalCity c = city(p.server, a).orElse(null);
        if (c == null) return;
        m.told = true;
        m.speaker = bearer.getId();
        double us = ours(p, own), them = strength(p.server, a);
        int here = Armies.number(p.server, own) + Captains.joins(p, Armies.number(p.server, own)).stream().mapToInt(x -> Armies.number(p.server, x)).sum(), there = number(p.server, a);
        FieldForce foes = foes(p.server, a).orElse(null), ours = foes == null ? null : side(p, foes).orElse(null);
        boolean faster = away(p, own, a), yields = MeetingRules.yields(us, them, martial(p.server, a)), wants = MeetingRules.wants(us + RideIn.strength(p), them, martial(p.server, a));
        List<Component> notes = new ArrayList<>();
        notes.add(Notify.text("civ.meeting.numbers", here, there));
        notes.add(Notify.text(us >= them * 1.5 ? "civ.meeting.stronger" : them >= us * 1.5 ? "civ.meeting.weaker" : "civ.meeting.even"));
        notes.add(MeetingRules.battlefield(here, there) ? Notify.text("civ.meeting.field") : Notify.text("civ.meeting.here", MeetingRules.STEP_OUT));
        if (MeetingRules.battlefield(here, there)) notes.addAll(Outlook.notes(p, ours, foes));
        if (MeetingRules.battlefield(here, there) && CreatureMoves.leavesBehind(p)) notes.add(Notify.text("civ.meeting.companions"));
        boolean friends = RideIn.offered(p, here, there);
        if (friends) notes.add(RideIn.note(p));
        notes.add(wants ? Notify.text("civ.meeting.answer", MeetingRules.ANSWER / 20) : Notify.text("civ.meeting.they_wait"));
        List<CityTalkPayload.Action> acts = new ArrayList<>(List.of(
                action(FIGHT, "fight", true, ""),
                new CityTalkPayload.Action(SEND, Notify.text("civ.meeting.act.send").getString(), ours == null ? "" : SentTroops.hint(p, ours, foes).getString(), ours != null),
                action(YIELD, "yield", yields, yields ? "" : "_no"),
                action(PART, "part", faster, faster ? "" : "_no")));
        if (friends) acts.add(1, RideIn.own(OWN));
        String said = "civ.meeting.said." + (yields ? "afraid" : c.trait() == RivalTrait.MARTIAL ? "martial" : a.town().equals(own.town()) ? "bound" : "other");
        Net.send(p, new CityTalkPayload(bearer.getId(), c.id().toString(), Notify.text("civ.meeting.title", c.name()),
                Notify.text(said, RivalCities.townOf(p.server, p.getUUID()).map(Town::name).orElse("")), notes, acts));
    }

    private static CityTalkPayload.Action action(String id, String key, boolean enabled, String hint) {
        return new CityTalkPayload.Action(id, Notify.text("civ.meeting.act." + key).getString(), Notify.text("civ.meeting.act." + key + ".hint" + hint).getString(), enabled);
    }

    /** A button of the talk. False when it is somebody else's talk. */
    public static boolean act(ServerPlayer p, int entity, String action) {
        Meeting m = meetings.get().get(p.getUUID());
        if (m == null || m.speaker != entity) return false;
        Party own = ready(p).orElse(null);
        RivalArmies.Army a = RivalArmies.near(p.serverLevel(), p.getX(), p.getZ(), MeetingRules.AWAY).stream().filter(x -> x.id().equals(m.army)).findFirst().orElse(null);
        if (m.fighting || own == null || a == null) return true;
        String city = city(p.server, a).map(RivalCity::name).orElse("");
        switch (action) {
            case FIGHT -> start(p, own, a, m, false);
            case OWN -> start(p, own, a, m, true);
            case SEND -> send(p, a, m);
            case PART -> {
                if (!away(p, own, a)) return true;
                Notify.bar(p, Notify.Tone.NOTE, "civ.meeting.parted", city);
                part(p.server, m);
            }
            case YIELD -> {
                if (!MeetingRules.yields(ours(p, own), strength(p.server, a), martial(p.server, a))) return true;
                Notify.news(p, Notify.Tone.NEWS, "civ.meeting.yielded", city);
                part(p.server, m);
                RivalArmies.giveWay(p.server, a.id());
            }
            default -> {}
        }
        return true;
    }

    // ---- the fight --------------------------------------------------------------------------------------------

    /** @param alone no friend may ride in */
    private static void start(ServerPlayer p, Party party, RivalArmies.Army a, Meeting m, boolean alone) {
        MinecraftServer server = p.server;
        FieldForce foes = foes(server, a).orElse(null);
        FieldForce own = foes == null ? null : side(p, foes).orElse(null);
        if (own == null) {
            part(server, m);
            return;
        }
        m.fighting = true;
        m.own = party;
        if (RideIn.field(p, own, foes, alone, Notify.text("civ.meeting.title", city(server, a).map(RivalCity::name).orElse("")))) return;
        m.formed = m.fought = true; // they fight once
        here(p, party, a, own, foes);
    }

    /** The player's side of it: their party, and the captains who go along. */
    private static Optional<FieldForce> side(ServerPlayer p, FieldForce foes) {
        return FieldForce.of(p, foes.body(), RivalCities.townOf(p.server, p.getUUID()).map(t -> Garrisons.colour(p.server, t)).orElse(0x3F6FD8));
    }

    /** They fight without their leader, and it is over at once. */
    private static void send(ServerPlayer p, RivalArmies.Army a, Meeting m) {
        FieldForce foes = foes(p.server, a).orElse(null), own = foes == null ? null : side(p, foes).orElse(null);
        if (own != null) SentTroops.fight(p, own, foes);
        part(p.server, m);
    }

    /** They fight where they stand. */
    private static void here(ServerPlayer p, Party party, RivalArmies.Army a, FieldForce own, FieldForce foes) {
        Vec3 ours = Armies.bearer(party.id()).map(CreatureEntity::position).filter(v -> v.distanceTo(p.position()) < MeetingRules.CALL).orElse(p.position());
        Vec3 theirs = RivalArmies.bearer(a.id()).map(CreatureEntity::position).orElseGet(() -> ground(p.serverLevel(), a.x(), a.z()));
        fights.get().put(p.getUUID(), new SmallFight(p, own, ours, foes, theirs));
        Notify.bar(p, Notify.Tone.DANGER, "civ.meeting.step_out");
        p.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.BATTLE_HORN_OURS.get(), SoundSource.NEUTRAL, 1, 1);
    }

    static Vec3 ground(ServerLevel level, double x, double z) {
        return Vec3.atBottomCenterOf(dev.primordia.neoforge.civ.road.Grounds.ground(level, (int) Math.floor(x), (int) Math.floor(z)));
    }

    private static void fighting(MinecraftServer server, Meeting m, @Nullable ServerPlayer p) {
        if (fights.get().containsKey(m.player)) return;
        Fields.Phase phase = Fields.phaseOf(m.player).orElse(null); // it goes on without them while a friend is there
        if (phase != null) {
            m.formed |= phase == Fields.Phase.FORMING || phase == Fields.Phase.FOUGHT;
            m.fought |= phase == Fields.Phase.FOUGHT;
            return;
        }
        if (m.formed && !m.fought) { // they left before the horn, and have lost all the same
            m.fought = true;
            Armies.fought(server, m.own, Armies.Outcome.LOST);
            RivalArmies.fought(server, m.army, Armies.Outcome.WON);
        }
        // The battlefield could not be made: they fight it out where they are.
        Party own = m.formed || p == null ? null : ready(p).orElse(null);
        RivalArmies.Army a = own == null ? null : RivalArmies.near(p.serverLevel(), p.getX(), p.getZ(), MeetingRules.AWAY).stream().filter(x -> x.id().equals(m.army)).findFirst().orElse(null);
        FieldForce foes = a == null ? null : foes(server, a).orElse(null);
        FieldForce ours = foes == null ? null : side(p, foes).orElse(null);
        m.formed = m.fought = true;
        if (ours != null) here(p, own, a, ours, foes);
        else part(server, m);
    }

    // ---- the other army ---------------------------------------------------------------------------------------

    private static int number(MinecraftServer server, RivalArmies.Army a) {
        return RivalArmies.units(server, a.id()).stream().mapToInt(RivalArmies.Unit::fit).sum();
    }

    public static double strength(MinecraftServer server, RivalArmies.Army a) {
        double worth = worth(city(server, a).flatMap(c -> SpeciesRegistry.get(server).find(c.species())).map(s -> s.body()).orElse(null));
        return RivalArmies.units(server, a.id()).stream().mapToDouble(u -> u.fit() * u.squad().rank().strength()).sum() * worth;
    }

    public static double strength(MinecraftServer server, Party p) {
        return Armies.units(server, p).stream().mapToDouble(u -> u.squad().rank().strength() * u.fit() * worth(Garrisons.look(server, u.squad()).orElse(null))).sum();
    }

    /** What a body brings to a fight before any training: its health times its blow, as a rank's strength is both together. */
    public static double worth(@Nullable Genome body) {
        if (body == null) return Stats.BASE.health() * Stats.BASE.attack();
        Stats s = StatCalculator.profile(body, PartDataLoader.INSTANCE).stats();
        return s.health() * s.attack();
    }

    /** The strength a player meets another army with: their own party's, and that of the captains who go with them. */
    static double ours(ServerPlayer p, Party own) {
        return strength(p.server, own) + Captains.joins(p, Armies.number(p.server, own)).stream().mapToDouble(x -> strength(p.server, x)).sum();
    }

    private static boolean away(ServerPlayer p, Party own, RivalArmies.Army a) {
        MinecraftServer server = p.server;
        return MeetingRules.getsAway(PartyRules.pace(Armies.units(server, own).stream().map(Armies.Unit::squad).toList()),
                PartyRules.pace(RivalArmies.units(server, a.id()).stream().map(RivalArmies.Unit::squad).toList()), ours(p, own), strength(server, a), martial(server, a));
    }

    private static boolean martial(MinecraftServer server, RivalArmies.Army a) {
        return city(server, a).filter(c -> c.trait() == RivalTrait.MARTIAL).isPresent();
    }

    /** A rival city's army as a side of a battle. */
    static Optional<FieldForce> foes(MinecraftServer server, RivalArmies.Army a) {
        RivalCity c = city(server, a).orElse(null);
        Genome body = c == null ? null : SpeciesRegistry.get(server).find(c.species()).map(s -> s.body()).orElse(null);
        if (body == null) return Optional.empty();
        Map<UUID, Squad> squads = new HashMap<>();
        List<FieldForce.Unit> units = new ArrayList<>();
        for (RivalArmies.Unit u : RivalArmies.units(server, a.id())) {
            Troop troop = u.squad().troop().or(() -> FieldForce.best(Troop.Group.LINE, u.squad().rank().tier())).orElse(null);
            if (troop == null || u.fit() <= 0) continue;
            Squad q = u.squad();
            squads.put(q.id(), q.troop().isPresent() ? q : new Squad(q.id(), q.rank(), Optional.of(troop), q.size(), q.hurt(), q.species(), q.home(), q.xp(), q.unpaid()));
            units.add(new FieldForce.Unit(troop, u.fit(), u.fit() >= FieldForce.CAPTAINED, u.squad().id()));
        }
        return units.isEmpty() ? Optional.empty() : Optional.of(new FieldForce(body, Civilizations.colour(server, c), Plan.Nature.city(Math.min(5, c.level())), units, new Rival(a.id(), body, Civilizations.colour(server, c), squads)));
    }

    /** Where a rival city's army is written down. */
    private record Rival(UUID army, Genome body, int colour, Map<UUID, Squad> squads) implements FieldLedger {
        @Override
        public Optional<FieldLedger.Home> home(MinecraftServer server, @Nullable UUID squad) {
            return RivalArmies.get(server, army).flatMap(a -> city(server, a)).map(FieldLedger.Home::of);
        }

        @Override
        public Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit) {
            Squad s = squads.get(unit.squad());
            return s == null ? Optional.empty() : Armies.fighter(level, army, s, body, colour);
        }

        @Override
        public boolean healer(MinecraftServer server) {
            return false;
        }

        @Override
        public void fell(MinecraftServer server, FieldForce.Unit unit, boolean killed) {
            RivalArmies.fell(server, army, unit.squad(), killed);
        }

        @Override
        public Optional<Squad> squad(UUID squad) {
            return Optional.ofNullable(squads.get(squad)).map(s -> new Squad(s.id(), s.rank(), s.troop(), s.size(), s.hurt(), body.id(), s.home(), s.xp(), s.unpaid()));
        }

        @Override
        public String goods(MinecraftServer server) {
            return RivalArmies.get(server, army).flatMap(a -> city(server, a)).map(RivalCity::speciality).orElse("");
        }

        @Override
        public String from(MinecraftServer server) {
            return RivalArmies.get(server, army).flatMap(a -> city(server, a)).map(RivalCity::name).orElse("");
        }

        @Override
        public Optional<Squad> captured(MinecraftServer server, UUID squad, int n) {
            return RivalArmies.get(server, army).flatMap(a -> RivalArmies.captured(server, a.city(), squad, n));
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {}

        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride) {
            RivalArmies.fought(server, army, how);
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** Whether a player is being asked what to do about an army, and who speaks. */
    public static Optional<Integer> forTestsSpeaker(ServerPlayer p) {
        return Optional.ofNullable(meetings.get().get(p.getUUID())).filter(m -> m.told).map(m -> m.speaker);
    }

    /** What a player with an army knows of another after a look round now. */
    public static ScoutRules.Notice forTestsKnown(ServerPlayer p, UUID army) {
        look(p, p.serverLevel().getGameTime());
        Pair pair = new Pair(p.getUUID(), army);
        return seen.get().contains(pair) ? ScoutRules.Notice.SEEN : heard.get().contains(pair) ? ScoutRules.Notice.HEARD : ScoutRules.Notice.NONE;
    }

    /** A rival army as it would stand in a fight. */
    public static Optional<FieldForce> forTestsFoes(MinecraftServer server, UUID army) {
        return RivalArmies.get(server, army).flatMap(a -> foes(server, a));
    }

    /** Whether somebody has a part in a player's fight on the spot, so that the foes go for them. */
    public static boolean forTestsIn(ServerPlayer host, net.minecraft.world.entity.LivingEntity e) {
        return fightOf(host.getUUID()).filter(f -> f.forTestsIn(e)).isPresent();
    }

    /** Whether a troop fights for the player there. */
    public static boolean forTestsOurs(ServerPlayer host, net.minecraft.world.entity.LivingEntity e) {
        return fightOf(host.getUUID()).filter(f -> f.forTestsOurs(e)).isPresent();
    }

    public static boolean forTestsFightsHere(ServerPlayer p) {
        return fights.get().containsKey(p.getUUID());
    }
}
