package dev.primordia.neoforge.contest;

import dev.primordia.core.arena.ColosseumLand;
import dev.primordia.core.arena.ColosseumPlan;
import dev.primordia.core.civ.Colosseum;
import dev.primordia.core.civ.ColosseumDoor;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.contest.BodyClass;
import dev.primordia.core.contest.Build;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.contest.GuestRules;
import dev.primordia.core.contest.GuestRules.Guest;
import dev.primordia.core.contest.RaceRules;
import dev.primordia.core.contest.RingSide;
import dev.primordia.core.contest.StandIns;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.people.Contest;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.species.Species;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.arena.Scene;
import dev.primordia.neoforge.arena.Scenes;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.hero.HeroFights;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.rival.Colosseums;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.LordSieges;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.ColosseumActionPayload;
import dev.primordia.neoforge.network.ColosseumPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.RacePayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The fights in the cities' colosseums (docs/championships.md). A city opens a championship now and then, more often with more lords in it. The
 * colosseum keeper by the gate enters a player in it, and lets them practise for a little money while none is open. Each fight is brought to a
 * colosseum of its own in another world ({@link Scenes}), so several players can fight at once, and others may watch. Whoever would lose the last
 * of their health yields and is out of the match, and nobody who isn't in it can touch those who are.
 */
public final class ColosseumFights {
    private ColosseumFights() {}

    private static final String TAG = "PrimordiaArena", KEEPER = "colosseum_keeper";
    private static final int LOOK = 2, PAUSE = 80;
    /** How near a player must be for the colosseum keeper and the crowd to be there, how many people stand about in its seats while a championship is open, and up to which row of seats. */
    private static final double SHOW = 72, HIDE = 96;
    private static final int CROWD = 12, CROWD_TOP = 5;
    /** How many of the city's people come to their seats at a fight in a second. */
    private static final int SEATED = 12;
    /** Ticks somebody may stand out of the others' reach before they are brought down. The colosseum itself lets nobody up there ({@code ColosseumLid}); this is for whoever gets there all the same. */
    private static final int PERCHED = 100;
    /** Championships are cried in cities no further off than this. */
    private static final double NEWS = 3000;

    /** Blocks from the wall that a fighter's middle keeps. */
    private static final double EDGE = 2;

    /** How a challenge came out for the player. {@link #NEVER}: it never came to it, and counts for nothing. */
    public enum Outcome { WON, LOST, NEVER }

    /**
     * A challenge to somebody met on the road: one against one, at a contest of theirs (docs/roaming-parties.md).
     *
     * @param foe   who they are in the ring, and {@code body} their body
     * @param city  the city whose people's contest it is, for its ground and who watches
     * @param begun told when it has begun, and {@code done} once how it came out
     */
    public record Duel(Fighter foe, Genome body, UUID city, Contest how, Runnable begun, Consumer<Outcome> done) {}

    private enum State { COMING, WAITING, PAUSE, FIGHT }

    /** Somebody in the ring who isn't the player: their number and side. */
    private record In(CreatureEntity body, int number, int side) {}

    /** The hero who fights in the player's place all through a championship: their creature as it was when they entered, with the health, attack and armour it had. */
    private record StandIn(Fighter as, FieldForce.Lead lead, double health, double attack, double armour) {}

    /** What one player has going on in a colosseum. Each has a scene to themselves. */
    private static final class Session {
        final UUID city;
        final MinecraftServer server;
        /** Null until they have entered, and with no ground yet while they are {@link State#COMING}. */
        Scene scene;
        /** Null in a practice fight and in a duel. */
        final Championship contest;
        /** Null but in a duel. */
        final Duel duel;
        final Map<UUID, Genome> bodies;
        final Set<Integer> heroes;
        /** Null while the player fights themselves. */
        StandIn hero;
        /** Who the player could enter as, themselves first. */
        List<ColosseumPayload.Choice> choices = List.of();
        /** By the number of each guest: how many classes they are above this championship's, and the last round they have come to, from 1. */
        final Map<Integer, Integer> heavier = new HashMap<>(), reached = new HashMap<>();
        List<Integer> in = Championship.everybody();
        Championship.Match match;
        State state = State.WAITING;
        int round, wait, time, mySide, staked, came, beaten, nextIn, perched;
        /** Whether whoever fights in the player's place, themselves or their hero, is out of this match. */
        boolean yielded;
        /** How many classes the player, or the hero in their place, is above this championship's, which costs them. */
        int above;
        /** The health they came to practise with, and leave with: it is no cure. */
        float health;
        final List<In> ring = new ArrayList<>();
        /** The fight that is on, or the last; null in a race. */
        RingFight fight;
        /** The race that is on, and the points of each side in a stand. */
        RaceRun race;
        int[] points = {};
        private final Map<UUID, Build> builds = new HashMap<>();
        final List<CreatureEntity> crowd = new ArrayList<>();
        /** Where the crowd sits, and how many of the seats have been given out. */
        List<ColosseumPlan.Seat> seats;
        int seated;
        CreatureEntity keeper;

        Session(UUID city, MinecraftServer server, Championship contest, Duel duel, Map<UUID, Genome> bodies, Set<Integer> heroes) {
            this.duel = duel;
            this.city = city;
            this.server = server;
            this.contest = contest;
            this.bodies = bodies;
            this.heroes = heroes;
        }

        boolean practice() { return contest == null && duel == null; }

        /** What they meet at. Practice is a fight. */
        Contest how() { return duel != null ? duel.how : contest != null ? contest.contest() : Contest.FIGHT; }

        /** Somebody in it by their number. */
        Fighter at(int number) { return duel != null ? duel.foe : number == Championship.YOU ? hero.as : contest.at(number); }

        /** Whether the player is on the sand themselves and still in it. */
        boolean up() { return hero == null && !yielded; }

        int above(int number) { return number == Championship.YOU ? above : heavier.getOrDefault(number, 0); }

        Build build(UUID species) {
            return builds.computeIfAbsent(species, id -> Optional.ofNullable(bodies.get(id)).or(() -> SpeciesRegistry.get(server).find(id).map(Species::body)).map(Trials::build).orElse(Build.PLAIN));
        }

        /** What the others bring to the matches that nobody sees. */
        Championship.Field field() {
            return new Championship.Field(RaceRules.medium(how(), scene != null && scene.land == ColosseumLand.SEA), f -> build(contest.at(f).species()), this::above);
        }

        ServerLevel level() { return scene.level(); }

        /** The spot nearest to one of the plan's where somebody can stand. */
        Vec3 near(double x, double z) {
            int[] at = scene.plan().near((int) Math.floor(x), (int) Math.floor(z));
            return scene.at(at[0] + .5, scene.plan().floor(at[0], at[1]), at[1] + .5);
        }

        Vec3 middle() { return near(0, 0); }
    }

    private static final ServerScoped<Map<UUID, Session>> SESSIONS = ServerScoped.of(HashMap::new); // memory-only: whoever goes away in the middle has lost
    /** Those who are there to be seen, by city: the colosseum keeper first, then the crowd. */
    private static final ServerScoped<Map<UUID, List<CreatureEntity>>> SHOWN = ServerScoped.of(HashMap::new); // memory-only: shown again while a player is near

    public static void register() {
        WorldClock.every(100, ColosseumFights::newDay);
        WorldClock.every(20, ColosseumFights::show);
        WorldClock.every(LOOK, ColosseumFights::tick);
        WorldClock.every(1, server -> SESSIONS.get().values().forEach(s -> {
            if (s.race != null) s.race.tick(s.state == State.FIGHT);
            else if (s.fight != null) s.fight.tick(s.state == State.FIGHT);
        }));
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> { if (!e.getEntity().level().isClientSide && fightOf(e.getEntity()) instanceof RingFight f) f.took(e); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, ColosseumFights::struck);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ColosseumFights::hurt);
        NeoForge.EVENT_BUS.addListener((LivingKnockBackEvent e) -> { if (!e.getEntity().level().isClientSide && fightOf(e.getEntity()) instanceof RingFight f) e.setStrength((float) (e.getStrength() * f.pushed(e.getEntity()))); });
        NeoForge.EVENT_BUS.addListener((LivingChangeTargetEvent e) -> { if (e.getNewAboutToBeSetTarget() != null && isFighter(e.getNewAboutToBeSetTarget())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> { if (e.loadedFromDisk() && isFighter(e.getEntity())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !KEEPER.equals(e.getTarget().getPersistentData().getString(RivalCityWorld.TAG_ROLE))) return;
            if (e.getHand() == InteractionHand.MAIN_HAND) RivalCityWorld.cityOf(e.getTarget()).ifPresent(c -> talk(p, c));
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        });
    }

    static boolean isFighter(Entity e) { return e.getTags().contains(TAG); }

    // ---- when one is held -------------------------------------------------------------------------------------------

    private static ChampionshipsData data(MinecraftServer server) { return ChampionshipsData.get(server); }

    public static Optional<Championship> open(MinecraftServer server, UUID city) { return Optional.ofNullable(data(server).get().open().get(city)).map(c -> c.held().isPresent() ? c : RivalCityData.get(server).get(city).map(x -> c.in(Trials.bodyClass(server, x))).orElse(c)); }

    /** How many classes a player's body is above the one a championship is held for. */
    private static int above(ServerPlayer p, Championship c) { return c == null ? 0 : Forms.genome(p).map(g -> above(g, c)).orElse(0); }

    private static int above(Genome g, Championship c) { return c.held().map(Trials.bodyClass(g)::above).orElse(0); }

    private static boolean besieged(MinecraftServer server, UUID city) { return Sieges.on(server, city).isPresent() || LordSieges.on(server, city).isPresent(); }

    private static void newDay(MinecraftServer server) {
        if (!RivalCities.enabled()) return;
        for (UUID id : data(server).get().bets().keySet()) { // the game stopped in the middle of it: they may enter again, and have their bets back
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && !SESSIONS.get().containsKey(id)) giveBack(p);
        }
        long day = WorldClock.day(server);
        for (Championship c : data(server).get().open().values()) // a siege puts an end to one, and so does a colosseum that is gone
            if (!fought(c.city()) && (ColosseumRules.over(c, day) || besieged(server, c.city()) || Colosseums.of(server, c.city()).isEmpty())) data(server).update(k -> k.closed(c.city()));
        if (data(server).get().day() == day) return;
        data(server).update(k -> k.thought(day));
        for (RivalCity c : RivalCityData.get(server).all()) {
            if (Colosseums.of(server, c.id()).isEmpty() || open(server, c.id()).isPresent() || besieged(server, c.id())) continue;
            if (server.overworld().getRandom().nextDouble() < ColosseumRules.chance(lords(server, c).size())) open(server, c);
        }
    }

    private static void giveBack(ServerPlayer p) {
        int put = data(p.server).get().bets().getOrDefault(p.getUUID(), 0);
        if (put <= 0) return;
        data(p.server).update(k -> k.decided(p.getUUID()));
        Money.earn(p, put, MoneyRules.GAMES);
        Notify.news(p, Notify.Tone.NOTE, "contest.city.bet_back", Money.text(put));
    }

    private static boolean fought(UUID city) { return SESSIONS.get().values().stream().anyMatch(s -> s.duel == null && s.city.equals(city)); }

    /** The cities whose lords are in this one: its own, unless they are out on the roads, and those who came. */
    private static List<RivalCity> lords(MinecraftServer server, RivalCity c) {
        List<RivalCity> out = new ArrayList<>();
        if (!Roamers.away(server, c.id())) out.add(c);
        double near = c.reach() + 24;
        for (Roamer r : Roamers.all(server))
            if (r.lord() && !Roamers.leaderless(server, r) && r.dim().equals(c.dim()) && Math.max(Math.abs(r.x() - c.x()), Math.abs(r.z() - c.z())) <= near && !r.city().equals(c.id()))
                RivalCityData.get(server).get(r.city()).ifPresent(out::add);
        return out;
    }

    private static Optional<ContestRules.Guest> guest(MinecraftServer server, RivalCity c) {
        return SpeciesRegistry.get(server).find(c.species()).map(s -> new ContestRules.Guest(c.name(), s.id(), s.name()));
    }

    private static Optional<Championship> open(MinecraftServer server, RivalCity c) {
        Optional<ContestRules.Guest> soldier = guest(server, c);
        if (soldier.isEmpty()) return Optional.empty();
        List<ContestRules.Guest> lords = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (RivalCity from : lords(server, c)) guest(server, from).ifPresent(g -> {
            lords.add(g);
            names.add(Leaders.name(server, from.id()));
        });
        List<ServerPlayer> hear = server.getPlayerList().getPlayers().stream().filter(p -> hears(p, c)).sorted(Comparator.comparingDouble(p -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).toList();
        // The prize is something that whoever hears of it first could wear and learn from; to others it is worth what it sells for.
        Optional<ServerPlayer> first = hear.stream().findFirst();
        Championship made = ColosseumRules.open(c.id(), WorldClock.day(server), lords, names, List.of(soldier.get()), first.map(p -> Weapons.fits(Forms.genome(p))).orElse(Set.of()),
                first.map(p -> Weapons.book(server, p.getUUID()).known()).orElse(WeaponBook.EMPTY.known()), server.overworld().getRandom().nextLong(), Trials.of(server, c)).in(Trials.bodyClass(server, c));
        data(server).update(k -> k.opened(made));
        for (ServerPlayer p : hear) Notify.event(p, "rival", "contest.city.announced", c.name(), where(p, c), Trials.name(made.held().orElseThrow()), Trials.name(made.contest()), Trials.tests(made.contest()), Championships.title(made.prize()));
        return Optional.of(made);
    }

    /** Whether a player hears of what goes on in a city: their town has met it, it isn't far, and it is no enemy. */
    private static boolean hears(ServerPlayer p, RivalCity c) {
        return p.level().dimension().location().toString().equals(c.dim()) && c.distanceTo(p.getBlockX(), p.getBlockZ()) <= NEWS && RivalCities.townOf(p.server, p.getUUID()).filter(t ->
                RivalCityData.get(p.server).existing(c.id(), t.id()).filter(CityStanding::met).isPresent() && RivalCities.relation(p.server, c, t) > RivalCityRules.HOSTILE).isPresent();
    }

    private static String where(ServerPlayer p, RivalCity c) { return AtlasView.direction(c.x() - p.getBlockX(), c.z() - p.getBlockZ()); }

    /** The championships a player hears of, the nearest first, a line for each. */
    private static List<Component> lines(ServerPlayer p, UUID but, int most) {
        return data(p.server).get().open().values().stream().filter(c -> !c.city().equals(but)).flatMap(c -> RivalCityData.get(p.server).get(c.city()).filter(x -> hears(p, x)).stream())
                .sorted(Comparator.comparingDouble(c -> c.distanceTo(p.getBlockX(), p.getBlockZ()))).limit(most)
                .map(c -> line(p, c)).toList();
    }

    private static Component line(ServerPlayer p, RivalCity c) {
        Championship is = open(p.server, c.id()).orElseThrow();
        return Notify.text("contest.city.news", c.name(), (int) c.distanceTo(p.getBlockX(), p.getBlockZ()), where(p, c), Trials.name(is.contest()), Trials.name(is.held().orElse(BodyClass.HEAVY)), Championships.title(is.prize()));
    }

    /** A line of a chief's news about the nearest one that is open. */
    public static Optional<Component> news(ServerPlayer p) { return lines(p, null, 1).stream().findFirst(); }

    // ---- who is there to be seen --------------------------------------------------------------------------------------

    private static void show(MinecraftServer server) {
        Map<UUID, List<CreatureEntity>> shown = SHOWN.get();
        for (RivalCity c : RivalCityData.get(server).all()) {
            Colosseums.Arena a = Colosseums.of(server, c.id()).orElse(null);
            ServerLevel level = RivalCities.level(server, c.dim()).orElse(null);
            List<CreatureEntity> now = shown.get(c.id());
            if (a == null || level == null) {
                if (now != null) hide(c.id());
                continue;
            }
            double range = now == null ? SHOW : HIDE;
            Vec3 mid = new Vec3(a.spot().midX(), a.y(), a.spot().midZ());
            if (besieged(server, c.id()) || level.players().stream().noneMatch(p -> !p.isSpectator() && p.position().distanceToSqr(mid) <= range * range)) {
                if (now != null) hide(c.id());
                continue;
            }
            if (now == null) shown.put(c.id(), now = new ArrayList<>());
            now.removeIf(e -> {
                if (e.isAlive() && !e.isRemoved()) return false;
                RivalCityWorld.leave(e); // so that one whose chunk was unloaded doesn't come back beside whoever takes its place
                return true;
            });
            ColosseumDoor b = a.spot().building();
            if (now.isEmpty() || !KEEPER.equals(now.getFirst().getPersistentData().getString(RivalCityWorld.TAG_ROLE))) {
                int[] at = b.host();
                CreatureEntity e = RivalCityWorld.performer(level, c, a.at(at[0], 1, at[1]), mid.add(0, 1.5, 0));
                if (e == null) continue;
                role(e, c);
                now.addFirst(e);
            }
            boolean full = open(server, c.id()).isPresent() || fought(c.id());
            if (!full) while (now.size() > 1) RivalCityWorld.leave(now.removeLast());
            else if (now.size() <= CROWD) crowd(level, c, a, b, now);
        }
        for (UUID city : List.copyOf(shown.keySet())) if (RivalCityData.get(server).get(city).isEmpty()) hide(city);
    }

    /** A few more come to watch, each with a seat of their own in the lower rows. */
    private static void crowd(ServerLevel level, RivalCity c, Colosseums.Arena a, ColosseumDoor b, List<CreatureEntity> now) {
        List<Colosseum.Seat> seats = new ArrayList<>(b.seats().stream().filter(s -> s.y() <= CROWD_TOP).toList());
        Collections.shuffle(seats, new Random(c.id().getLeastSignificantBits()));
        Vec3 mid = new Vec3(a.spot().midX(), a.y() + 1.5, a.spot().midZ());
        Set<BlockPos> taken = new HashSet<>();
        for (CreatureEntity e : now) taken.add(e.getRestrictCenter());
        int come = 6;
        for (int i = 0; i < Math.min(CROWD, seats.size()) && come > 0; i++) {
            Colosseum.Seat s = seats.get(i);
            BlockPos at = a.at(s.x(), s.y() + 1, s.z());
            if (taken.contains(at)) continue;
            CreatureEntity e = RivalCityWorld.performer(level, c, at, mid);
            if (e == null) return;
            e.setCustomName(null);
            e.joinCrowd().facing = mid;
            now.add(e);
            come--;
        }
    }

    private static void hide(UUID city) {
        List<CreatureEntity> now = SHOWN.get().remove(city);
        if (now != null) now.forEach(RivalCityWorld::leave);
    }

    private static void cheer(Session s) {
        for (int i = 0; i < s.crowd.size(); i += 2) s.crowd.get(i).celebrate();
    }

    /** A few more of the city's people take their seats at a fight. */
    private static void fill(Session s) {
        RivalCity c = RivalCityData.get(s.server).get(s.city).orElse(null);
        if (c == null) return;
        if (s.seats == null) s.seats = s.scene.plan().crowd(ColosseumRules.CROWD);
        Vec3 mid = s.scene.at(0, 1.5, 0);
        for (int i = 0; i < SEATED && s.seated < s.seats.size(); i++) {
            CreatureEntity e = s.scene.letIn(() -> RivalCityWorld.performer(s.level(), c, s.scene.seat(s.seats.get(s.seated)), mid));
            s.seated++;
            if (e == null) continue;
            e.setCustomName(null);
            e.joinCrowd().facing = mid;
            s.crowd.add(e);
        }
    }

    /** Between two rounds the colosseum keeper stands by the player, to be spoken to about the next. */
    private static void keeper(ServerPlayer p, Session s) {
        RivalCity c = RivalCityData.get(s.server).get(s.city).orElse(null);
        if (c == null) return;
        Vec3 at = s.scene.inPlan(p.position());
        s.keeper = s.scene.letIn(() -> RivalCityWorld.performer(s.level(), c, BlockPos.containing(s.near(at.x + 3, at.z)), p.position()));
        if (s.keeper != null) role(s.keeper, c);
    }

    private static void role(CreatureEntity e, RivalCity c) {
        e.getPersistentData().putString(RivalCityWorld.TAG_ROLE, KEEPER);
        e.setCustomName(Notify.text("contest.city.keeper", c.name()));
        e.setCustomNameVisible(true);
        e.joinCrowd();
    }

    private static void dismiss(Session s) {
        if (s.keeper != null) RivalCityWorld.leave(s.keeper);
        s.keeper = null;
    }

    // ---- at the colosseum keeper ------------------------------------------------------------------------------------------

    private static void talk(ServerPlayer p, UUID city) {
        if (besieged(p.server, city)) return;
        Session s = SESSIONS.get().get(p.getUUID());
        if (s != null && s.state != State.WAITING || s == null && Scenes.of(p) != null) return;
        RivalCityData.get(p.server).get(city).ifPresent(c -> view(p, c, s));
    }

    private static void view(ServerPlayer p, RivalCity c, Session s) { view(p, c, s, Optional.empty()); }

    /** @param hero who they think of sending, before they have entered */
    private static void view(ServerPlayer p, RivalCity c, Session s, Optional<UUID> hero) {
        Session as = s != null ? s : open(p.server, c.id()).flatMap(x -> prepare(p, c, x, hero).or(() -> prepare(p, c, x, Optional.empty()))).orElse(null);
        var enters = ColosseumPayload.Enters.NOBODY;
        var kept = data(p.server).get();
        int won = kept.won().getOrDefault(p.getUUID(), 0);
        boolean paid = kept.practised().getOrDefault(p.getUUID(), -1L) >= WorldClock.day(p.server);
        if (as != null && s == null) enters = new ColosseumPayload.Enters(as.choices, as.hero == null ? Optional.empty() : Optional.of(as.hero.as.species()), as.hero == null ? "" : as.hero.as.name());
        else if (as != null && as.hero != null) enters = new ColosseumPayload.Enters(List.of(), Optional.of(as.hero.as.species()), as.hero.as.name());
        var standing = new ColosseumPayload.Standing(as == null ? 0 : as.round, as == null ? List.of() : as.in, s != null, won, as == null ? 0 : as.staked, Money.balance(p), paid, as == null ? 0 : as.above);
        Net.send(p, new ColosseumPayload(c.id(), c.name(), Optional.ofNullable(as).map(x -> x.contest.inviting(List.of())), standing, as == null ? List.of() : List.copyOf(as.heroes), as == null ? Map.of() : as.bodies,
                lines(p, c.id(), 2).stream().map(Component::getString).toList(), enters, s == null && !Scenes.at(c.id()).isEmpty()));
    }

    /**
     * The championship as this player would enter it: with their heroes who are by, the best fighters first, and its guests. Empty if the hero
     * who should stand in for them can't.
     */
    private static Optional<Session> prepare(ServerPlayer p, RivalCity c, Championship open, Optional<UUID> standsIn) {
        Map<UUID, Hero> who = new HashMap<>();
        Map<UUID, Genome> bodies = new HashMap<>();
        List<StandIns.Hero> by = new ArrayList<>();
        for (Hero h : Heroes.with(p)) if (p.serverLevel().getEntity(h.id()) instanceof CreatureEntity e && e.genome().isPresent()) {
            who.put(h.id(), h);
            bodies.put(h.id(), e.genome().get());
            by.add(new StandIns.Hero(h.id(), h.level(Skill.CLAWS), Trials.build(e.genome().get())));
        }
        RaceRules.Medium in = RaceRules.medium(open.contest(), land(p, c.id(), Colosseums.of(p.server, c.id()).map(a -> a.at(0, 1, 0)).orElse(p.blockPosition())) == ColosseumLand.SEA);
        List<StandIns.Hero> offered = StandIns.offered(by, open.contest(), in);
        if (standsIn.isPresent() && offered.stream().noneMatch(h -> h.id().equals(standsIn.get()))) return Optional.empty();

        String home = RivalCities.townOf(p.server, p.getUUID()).map(Town::name).orElse("");
        List<Fighter> heroes = StandIns.beside(by, standsIn).stream().map(h -> fighter(who.get(h.id()), home)).toList();
        List<Guest> guests = Guests.of(p, c, open);
        for (Guest g : guests) bodies.put(g.id(), g.body());
        Championship with = open.inviting(guests).received().with(heroes);
        for (Fighter f : with.rivals()) if (!bodies.containsKey(f.species())) Championships.body(p, f.species()).ifPresent(g -> bodies.put(f.species(), g));
        Set<Integer> mine = new HashSet<>();
        for (int i = 0; i < heroes.size(); i++) mine.add(Championship.FIGHTERS - 1 - i);
        Session s = new Session(c.id(), p.server, with, null, bodies, mine);
        for (int i = 0; i < guests.size(); i++) s.heavier.put(GuestRules.place(i), above(guests.get(i).body(), with));
        s.above = above(p, with);
        if (standsIn.isPresent()) {
            Fighter as = fighter(who.get(standsIn.get()), home);
            var lead = HeroFights.lead(p, who.get(as.species()), as.grade());
            if (lead.isEmpty() || !(p.serverLevel().getEntity(as.species()) instanceof CreatureEntity e)) return Optional.empty();
            s.hero = new StandIn(as, lead.get(), e.getMaxHealth(), e.getAttributeValue(Attributes.ATTACK_DAMAGE), e.getAttributeValue(Attributes.ARMOR));
            s.above = above(bodies.get(as.species()), with);
        }
        List<ColosseumPayload.Choice> choices = new ArrayList<>();
        choices.add(new ColosseumPayload.Choice(Optional.empty(), "", Trials.fit(StandIns.fit(open.contest(), in, Forms.genome(p).map(Trials::build).orElse(Build.PLAIN))), above(p, with)));
        for (StandIns.Hero h : offered) choices.add(new ColosseumPayload.Choice(Optional.of(h.id()), who.get(h.id()).name(), Trials.fit(StandIns.fit(open.contest(), in, h.body())), above(bodies.get(h.id()), with)));
        s.choices = List.copyOf(choices);
        return Optional.of(s);
    }

    /** A hero as one of those who enter. Their own id is what their body goes by. */
    private static Fighter fighter(Hero h, String home) { return new Fighter(h.name(), home, h.id(), Math.min(5, 2 + h.level(Skill.CLAWS) / 75)); }

    public static void chosen(ServerPlayer p, ColosseumActionPayload msg) {
        Session s = SESSIONS.get().get(p.getUUID());
        switch (msg.action()) {
            case ColosseumActionPayload.FIGHT -> fight(p, msg.city(), msg.bet(), msg.hero());
            case ColosseumActionPayload.PRACTICE -> practise(p, msg.city());
            case ColosseumActionPayload.GIVE_UP -> { if (s != null && s.state == State.WAITING) leave(p, "gave_up"); }
            case ColosseumActionPayload.WATCH -> watch(p, msg.city());
            case ColosseumActionPayload.SEND -> { // only to see how it would be
                Colosseums.Arena a = Colosseums.of(p.server, msg.city()).orElse(null);
                if (s == null && Scenes.of(p) == null && a != null && !besieged(p.server, msg.city()) && by(p, msg.city(), a)) RivalCityData.get(p.server).get(msg.city()).ifPresent(c -> view(p, c, null, msg.hero()));
            }
            default -> { }
        }
    }

    /** Why a player can't go into a colosseum's ring; empty if they can. */
    private static String bar(ServerPlayer p, UUID city, Colosseums.Arena a, boolean practice) {
        if (a == null || besieged(p.server, city)) return "none";
        if (Championships.round(p) >= 0) return "already";
        if (!SESSIONS.get().containsKey(p.getUUID())) {
            if (Scenes.of(p) != null) return "already";
            if (p.level().players().stream().noneMatch(x -> x == p) || !by(p, city, a)) return "keeper";
            if (!practice && SESSIONS.get().values().stream().anyMatch(s -> s.contest != null && s.city.equals(city))) return "taken";
            if (!Scenes.hasRoom()) return "room";
        }
        if (p.isCreative()) return "creative";
        return fit(p) ? "" : "body";
    }

    private static boolean by(ServerPlayer p, UUID city, Colosseums.Arena a) {
        String dim = p.level().dimension().location().toString();
        return RivalCityData.get(p.server).get(city).filter(c -> c.dim().equals(dim)).isPresent() && Colosseums.inside(a, p) || byKeeper(p, city);
    }

    private static boolean byKeeper(ServerPlayer p, UUID city) {
        List<CreatureEntity> now = SHOWN.get().getOrDefault(city, List.of());
        return !now.isEmpty() && now.getFirst().level() == p.level() && now.getFirst().distanceTo(p) <= 8;
    }

    private static boolean refuse(ServerPlayer p, String why) {
        Notify.bar(p, Notify.Tone.NOTE, "contest.no." + why);
        return false;
    }

    /** Enters the championship, or goes into its next round, with a bet on it. */
    public static boolean fight(ServerPlayer p, UUID city, int bet) { return fight(p, city, bet, Optional.empty()); }

    /** The same. @param hero who enters in the player's place. It is settled with the first round, and asked no more after it */
    public static boolean fight(ServerPlayer p, UUID city, int bet, Optional<UUID> hero) {
        Session s = SESSIONS.get().get(p.getUUID());
        if (s != null && (s.contest == null || s.state != State.WAITING || !s.city.equals(city))) return refuse(p, "already");
        Colosseums.Arena a = Colosseums.of(p.server, city).orElse(null);
        String why = bar(p, city, a, false);
        if (!why.isEmpty()) return refuse(p, why);
        if (Weapons.book(p.server, p.getUUID()).weapons().size() >= WeaponBook.MOST_WEAPONS) return refuse(p, "full");
        if (s == null) {
            RivalCity c = RivalCityData.get(p.server).get(city).orElse(null);
            if (c == null || open(p.server, city).isEmpty()) return refuse(p, "none");
            s = prepare(p, c, open(p.server, city).get(), hero).orElse(null);
            if (s == null) return refuse(p, "hero");
        }
        boolean enters = s.scene == null;
        if (s.round == 0) giveBack(p); // from before the game stopped
        int put = Math.max(0, Math.min(ColosseumRules.MOST_BET, bet));
        if (put > 0 && !Money.pay(p, put, MoneyRules.GAMES)) return refuse(p, "money");
        if (put > 0) data(p.server).update(k -> k.bet(p.getUUID(), put));
        List<Guest> guests = s.contest.guests();
        if (enters) open(p.server, city).filter(x -> !x.guests().equals(guests)).ifPresent(x -> data(p.server).update(k -> k.opened(x.inviting(guests)))); // from now on it is settled who comes
        s.staked += ColosseumRules.pays(put, s.round, data(p.server).get().won().getOrDefault(p.getUUID(), 0));
        if (s.scene != null) begin(p, s);
        else come(p, s);
        return true;
    }

    /** Has their colosseum made, and brings them there. */
    private static void come(ServerPlayer p, Session s) {
        s.state = State.COMING;
        SESSIONS.get().put(p.getUUID(), s);
        BlockPos by = s.duel != null ? p.blockPosition() : Colosseums.of(p.server, s.city).map(a -> a.at(0, 1, 0)).orElse(p.blockPosition());
        s.scene = Scenes.open(p, s.city, land(p, s.city, by), new Scene.Fight() {
            @Override
            public void ready(Scene scene) {
                ServerPlayer now = player(s);
                if (now == null) return;
                fill(s);
                if (s.contest == null) s.health = now.getHealth();
                if (s.practice()) drill(now, s);
                else begin(now, s);
            }

            @Override
            public void left(ServerPlayer who, boolean fell) {
                if (SESSIONS.get().get(who.getUUID()) != s) return;
                if (s.state == State.COMING) callOff(who, s);
                else leave(who, fell ? "fell" : "left");
            }

            @Override
            public void failed(ServerPlayer who) {
                if (who != null) callOff(who, s);
                else if (SESSIONS.get().values().remove(s) && s.duel != null) s.duel.done.accept(Outcome.NEVER); // bets are given back when they are here again
            }

            @Override
            public void closed(Scene scene) {
                dismiss(s);
                s.crowd.forEach(RivalCityWorld::leave);
                s.crowd.clear();
            }
        });
    }

    /** The land whose colosseum a city's fights are brought to. */
    private static ColosseumLand land(ServerPlayer p, UUID city, BlockPos by) {
        String land = p.level().getBiome(by).unwrapKey().map(k -> k.location().toString()).orElse("");
        return ColosseumLand.of(RivalCityData.get(p.server).get(city).map(RivalCity::dwelling).orElse(Dwelling.LAND), CampPlan.biome(land).name());
    }

    /** It never came to a fight: the championship stays open, and the bet is theirs again. */
    private static void callOff(ServerPlayer p, Session s) {
        SESSIONS.get().remove(p.getUUID());
        s.scene.finish(0);
        if (s.duel != null) s.duel.done.accept(Outcome.NEVER);
        else if (!s.practice()) giveBack(p);
    }

    /** Watches somebody's fight in this city from the seats. */
    public static boolean watch(ServerPlayer p, UUID city) {
        Colosseums.Arena a = Colosseums.of(p.server, city).orElse(null);
        if (SESSIONS.get().containsKey(p.getUUID())) return refuse(p, "already");
        if (a == null || !by(p, city, a)) return refuse(p, "keeper");
        for (Scene s : Scenes.at(city)) if (Scenes.watch(p, s)) return true;
        return refuse(p, "seats");
    }

    /** The player's match of the round that is next, with everybody at their place. */
    private static void begin(ServerPlayer p, Session s) {
        dismiss(s);
        int round = s.round;
        Contest how = s.how();
        s.match = s.duel != null ? new Championship.Match(List.of(List.of(Championship.YOU), List.of(1))) : s.contest.round(round, s.in).stream().filter(m -> m.side(Championship.YOU) >= 0).findFirst().orElseThrow();
        s.mySide = s.match.side(Championship.YOU);
        s.points = new int[s.match.sides().size()];
        if (s.hero == null) s.above = above(p, s.contest);
        for (int guest : s.heavier.keySet()) if (s.in.contains(guest)) s.reached.put(guest, round + 1);
        if (TrialRules.race(how)) s.race = new RaceRun(s.scene, RaceRules.medium(how, s.scene.plan().drowned()), s.city.getLeastSignificantBits() + (s.contest == null ? 0 : s.contest.seed()));
        else open(p, s);
        for (int side = 0; side < s.match.sides().size(); side++) {
            List<Integer> on = s.match.sides().get(side);
            for (int i = 0; i < on.size(); i++) {
                double[] at = s.race != null ? s.race.start(side, s.match.sides().size()) : s.scene.plan().start(side, s.match.sides().size(), i, on.size());
                if (on.get(i) == Championship.YOU && s.hero == null) {
                    stand(p, s, at);
                    if (s.race != null) s.race.add(p, Championship.YOU, at, BodyClass.gate(s.above));
                } else add(s, s.at(on.get(i)), on.get(i), side, at);
            }
        }
        if (s.hero != null) {
            if (s.ring.stream().noneMatch(i -> i.number == Championship.YOU)) { leave(p, "hero_gone"); return; }
            Scenes.sits(p, s.scene);
        }
        ready(p, s);
        if (s.duel != null) s.duel.begun.run();
        else if (s.race != null) Notify.news(p, Notify.Tone.HINT, "contest.city.round_race", round + 1, Championship.ROUNDS, s.match.size(), s.match.through());
        else if (s.hero != null) Notify.news(p, Notify.Tone.HINT, "contest.city.round_hero", round + 1, Championship.ROUNDS, s.match.sides().size(), s.match.sides().getFirst().size(), s.hero.as.name());
        else Notify.news(p, Notify.Tone.HINT, "contest.city.round", round + 1, Championship.ROUNDS, s.match.sides().size(), s.match.sides().getFirst().size());
        Notify.news(p, Notify.Tone.HINT, "contest.city.how", Trials.name(how), Trials.tests(how));
    }

    /** Takes up a challenge. Returns why it can't be now, or nothing if the colosseum is on its way: then {@link Duel#done} is told how it came out, whatever happens. */
    public static String duel(ServerPlayer p, Duel d) {
        if (SESSIONS.get().containsKey(p.getUUID()) || Scenes.of(p) != null || Championships.round(p) >= 0) return "already";
        if (!Scenes.hasRoom()) return "room";
        if (p.isCreative()) return "creative";
        if (!fit(p)) return "body";
        Session s = new Session(d.city, p.server, null, d, Map.of(d.foe.species(), d.body), Set.of());
        come(p, s);
        Notify.bar(p, Notify.Tone.HINT, "contest.city.coming");
        return "";
    }

    private static boolean fit(ServerPlayer p) { return p.isAlive() && !Forms.isDowned(p) && !p.isSpectator() && !p.isPassenger() && Forms.genome(p).isPresent(); }

    public static boolean practise(ServerPlayer p, UUID city) {
        if (SESSIONS.get().containsKey(p.getUUID())) return refuse(p, "already");
        Colosseums.Arena a = Colosseums.of(p.server, city).orElse(null);
        String why = open(p.server, city).isPresent() ? "championship" : bar(p, city, a, true);
        if (!why.isEmpty()) return refuse(p, why);
        Session s = new Session(city, p.server, null, null, Map.of(), Set.of());
        come(p, s);
        return true;
    }

    /** A practice fight begins, with the player in the middle. */
    private static void drill(ServerPlayer p, Session s) {
        Vec3 mid = s.middle();
        p.teleportTo(s.level(), mid.x, mid.y, mid.z, p.getYRot(), 0);
        open(p, s);
        for (int i = 0; i < ColosseumRules.AT_ONCE; i++) sendIn(p, s);
        ready(p, s);
        Notify.news(p, Notify.Tone.HINT, "contest.city.practice", ColosseumRules.PRACTICE);
    }

    private static void stand(ServerPlayer p, Session s, double[] at) {
        Vec3 to = s.scene.at(at[0], at[1], at[2]);
        p.teleportTo(s.level(), to.x, to.y, to.z, (float) at[3], 0);
    }

    private static void ready(ServerPlayer p, Session s) {
        s.state = State.PAUSE;
        s.wait = PAUSE;
        s.time = 0;
        s.yielded = false;
        s.perched = 0;
        s.scene.fighting(false);
        whole(p, s);
        s.level().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.NEUTRAL, 1.4f, .9f + .1f * s.round);
    }

    /** The player is whole again, if it is they who fight. */
    private static void whole(ServerPlayer p, Session s) { if (s.hero == null) p.setHealth(p.getMaxHealth()); }

    /** One more opponent for a practice fight, on nobody's side but their own. */
    private static void sendIn(ServerPlayer p, Session s) {
        RivalCity c = RivalCityData.get(p.server).get(s.city).orElse(null);
        Species kind = c == null ? null : SpeciesRegistry.get(p.server).find(c.species()).orElse(null);
        if (kind == null) return;
        int n = s.came++;
        String name = dev.primordia.core.species.GivenNames.pick(kind.name(), s.level().getRandom().nextLong(), s.ring.stream().map(i -> i.body.getName().getString()).toList());
        double[] at = s.scene.plan().start(n % 4, 4, n / 4 % 2, 2);
        add(s, new Fighter(name, c.name(), kind.id(), ColosseumRules.practice(n)), Championship.FIGHTERS + n, 1 + n, at);
        s.nextIn = ColosseumRules.next(s.beaten);
    }

    private static void add(Session s, Fighter f, int number, int side, double[] at) {
        Genome g = s.bodies.get(f.species());
        if (g == null) g = SpeciesRegistry.get(s.server).find(f.species()).map(Species::body).orElse(null);
        if (g == null) return;
        Vec3 to = s.scene.at(at[0], at[1], at[2]);
        UUID fights = new UUID(s.city.getLeastSignificantBits(), side);
        CreatureEntity c = number == Championship.YOU ? copy(s, to, (float) at[3], fights) : Championships.fighter(s.level(), f, g, TAG, to, (float) at[3], fights, number * 31L + s.round);
        if (c == null) return;
        c.setRingSide(s.practice() ? RingSide.ALONE : RingSide.of(side, s.mySide));
        if (!s.scene.letIn(() -> s.level().addFreshEntity(c))) return;
        s.ring.add(new In(c, number, side));
        if (s.race != null) s.race.add(c, number, s.build(f.species()), s.contest != null ? s.contest.spread(s.round, number) : RaceRules.spread(s.level().getRandom().nextLong()), at, BodyClass.gate(s.above(number)));
        else s.fight.add(c, side, f.grade());
    }

    /** A copy of the hero who stands in for the player, whole and as strong as they are themselves. They stay where they were, whatever becomes of it. */
    private static CreatureEntity copy(Session s, Vec3 at, float yaw, UUID side) {
        CreatureEntity c = HeroFights.copy(s.level(), side, s.hero.lead).orElse(null);
        if (c == null) return null;
        c.moveTo(at.x, at.y, at.z, yaw, 0);
        c.addTag(TAG);
        Championships.fights(c, s.hero.health, s.hero.attack, s.hero.armour, s.hero.as.name());
        return c;
    }

    private static In in(Session s, Entity e) {
        for (In i : s.ring) if (i.body == e) return i;
        return null;
    }

    private static Session of(Entity e) {
        for (Session s : SESSIONS.get().values()) if (in(s, e) != null) return s;
        return null;
    }

    private static ServerPlayer player(Session s) {
        for (var e : SESSIONS.get().entrySet()) if (e.getValue() == s) return s.server.getPlayerList().getPlayer(e.getKey());
        return null;
    }

    private static RingFight fightOf(LivingEntity e) {
        Session s = isFighter(e) ? of(e) : e instanceof ServerPlayer p ? fighting(p) : null;
        return s == null ? null : s.fight;
    }

    /** A new fight on the sand, with the player in it. Edges as {@link ColosseumPlan#onSand} has them. */
    private static void open(ServerPlayer p, Session s) {
        s.fight = new RingFight(s.level(), s.scene.at(0, 0, 0), ColosseumPlan.LONG - EDGE, ColosseumPlan.SHORT - EDGE, s.level().getRandom().nextLong());
        if (s.hero == null) s.fight.add(p, s.mySide);
        if (s.how() == Contest.STAND) s.fight.stand(e -> e instanceof ServerPlayer x ? Forms.genome(x).map(Trials::build).orElse(Build.PLAIN) : s.ring.stream().filter(i -> i.body == e).findFirst().map(i -> s.build(s.at(i.number).species())).orElse(Build.PLAIN));
    }

    // ---- while it goes on ---------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        for (var e : List.copyOf(SESSIONS.get().entrySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) step(p, e.getValue());
        }
    }

    private static void step(ServerPlayer p, Session s) {
        if (s.state == State.COMING) {
            if (s.duel == null && besieged(p.server, s.city) || !p.isAlive()) callOff(p, s);
            return;
        }
        if (!p.isAlive() || Forms.isDowned(p) || p.isSpectator()) { leave(p, "fell"); return; }
        if (p.level() != s.level()) { leave(p, "left"); return; }
        if (p.server.getTickCount() % 20 < LOOK) fill(s);
        if (s.duel == null && besieged(p.server, s.city)) {
            giveBack(p);
            leave(p, "siege");
            return;
        }
        if (s.hero != null && p.server.getTickCount() % 20 < LOOK && !HeroFights.able(p, s.hero.as.species())) { leave(p, "hero_gone"); return; }
        if (s.state == State.WAITING) {
            if ((s.time += LOOK) >= ColosseumRules.REST) leave(p, "left");
            return;
        }
        if (s.state == State.PAUSE) {
            s.wait -= LOOK;
            if (s.wait <= 0) {
                s.state = State.FIGHT;
                s.scene.fighting(true);
                s.level().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.4f, 1);
            } else if (s.wait % 20 < LOOK) Notify.bar(p, Notify.Tone.HINT, "contest.soon", (s.wait + 19) / 20);
            return;
        }
        s.time += LOOK;
        for (In i : List.copyOf(s.ring)) {
            if (!i.body.isAlive() || i.body.isRemoved()) s.ring.remove(i); // lost some other way
            else if (s.race == null && inSeats(s, i.body)) back(s, i.body);
            else i.body.setAirSupply(i.body.getMaxAirSupply());
        }
        if (s.up()) {
            if (inSeats(s, p)) back(s, p);
            s.perched = s.race == null && perches(s, p) ? s.perched + LOOK : 0;
            if (s.perched > PERCHED) back(s, p);
        }
        if (s.practice()) {
            if (s.yielded || s.time >= ColosseumRules.LONGEST_PRACTICE) { practised(p, s); return; }
            if (s.came < ColosseumRules.PRACTICE && s.ring.size() < ColosseumRules.AT_ONCE && (s.nextIn -= LOOK) <= 0) sendIn(p, s);
            if (s.ring.isEmpty() && s.came >= ColosseumRules.PRACTICE) practised(p, s);
            return;
        }
        if (s.race != null) {
            if (s.hero != null && s.time % 20 < LOOK) s.race.runs().stream().filter(r -> r.racer() == Championship.YOU).findFirst().ifPresent(r ->
                    Notify.bar(p, Notify.Tone.HINT, "contest.race.hero", s.hero.as.name(), r.gates(), RaceRules.ALL, RaceRules.place(s.race.runs(), Championship.YOU), s.match.size()));
            if (s.race.over(s.match.through())) decided(p, s, RaceRules.order(s.race.runs()).stream().map(r -> s.match.side(r.racer())).limit(s.match.through()).toList());
            return;
        }
        Set<Integer> stand = new HashSet<>();
        for (In i : s.ring) stand.add(i.side);
        if (s.up()) stand.add(s.mySide);
        if (s.how() == Contest.STAND) {
            if (s.time % 20 < LOOK) score(p, s);
            if (TrialRules.settled(s.points, stand, s.match.through()) || s.time >= TrialRules.ticks(Contest.STAND)) decided(p, s, best(p, s, stand));
        } else if (stand.size() <= s.match.through() || s.time >= TrialRules.ticks(s.how())) decided(p, s, best(p, s, stand));
    }

    /** Whether somebody got up among the seats, where a fight can't follow. */
    private static boolean inSeats(Session s, Entity e) {
        Vec3 at = s.scene.inPlan(e.position());
        return !ColosseumPlan.onSand(at.x, at.z, -1) && Math.abs(at.y) > .6;
    }

    /** Whether somebody stands on top of what lies on the sand, higher than others can reach. */
    private static boolean perches(Session s, Entity e) {
        Vec3 at = s.scene.inPlan(e.position());
        return e.onGround() && at.y - s.scene.plan().floor((int) Math.floor(at.x), (int) Math.floor(at.z)) > 2.5;
    }

    private static void back(Session s, Entity e) {
        Vec3 at = s.scene.inPlan(e.position()), to = s.near(at.x, at.z);
        e.resetFallDistance();
        e.teleportTo(to.x, to.y, to.z);
        s.perched = 0;
    }

    /** A second of a stand: a point for everybody in the ring, and everybody is told and shown how it is. */
    private static void score(ServerPlayer p, Session s) {
        for (In i : s.ring) if (s.fight.inRing(i.body)) s.points[i.side]++;
        if (s.up() && s.fight.inRing(p)) s.points[s.mySide]++;
        int others = java.util.stream.IntStream.range(0, s.points.length).filter(i -> i != s.mySide).map(i -> s.points[i]).max().orElse(0);
        if (s.hero != null) Notify.bar(p, Notify.Tone.HINT, "contest.stand.hero", s.hero.as.name(), s.points[s.mySide], others, Math.max(0, TrialRules.ticks(Contest.STAND) - s.time) / 20);
        else Notify.bar(p, Notify.Tone.HINT, s.yielded || s.fight.inRing(p) ? "contest.stand.in" : "contest.stand.out", s.points[s.mySide], others, Math.max(0, TrialRules.ticks(Contest.STAND) - s.time) / 20);
        Vec3 mid = s.middle();
        for (ServerPlayer x : s.level().players()) if (x.position().distanceTo(mid) < ColosseumPlan.HALF) Net.send(x, new RacePayload(List.of(BlockPos.containing(mid)), -1, (float) TrialRules.ring(), false));
    }

    /** Who goes on: in a stand those with the most points, else the sides that stand, and then those with the most health left. */
    private static List<Integer> best(ServerPlayer p, Session s, Set<Integer> stand) {
        double[] left = new double[s.match.sides().size()];
        for (In i : s.ring) left[i.side] += i.body.getHealth() / i.body.getMaxHealth();
        if (s.up()) left[s.mySide] += p.getHealth() / p.getMaxHealth();
        return java.util.stream.IntStream.range(0, left.length).boxed().sorted(Comparator.comparingInt((Integer i) -> -s.points[i]).thenComparingInt(i -> stand.contains(i) ? 0 : 1).thenComparingDouble(i -> -left[i])).limit(s.match.through()).toList();
    }

    /** The match is over, and these sides go on. */
    private static void decided(ServerPlayer p, Session s, List<Integer> best) {
        if (s.race != null && s.race.in() == RaceRules.Medium.AIR && s.hero == null && !p.onGround()) back(s, p); // the lid goes on again, and a fall would hurt from now on
        clear(s);
        if (s.duel != null) {
            boolean won = best.contains(s.mySide);
            end(p, s);
            p.setHealth(Math.min(s.health, p.getMaxHealth()));
            if (won) cheer(s);
            s.duel.done.accept(won ? Outcome.WON : Outcome.LOST);
            return;
        }
        if (!best.contains(s.mySide)) {
            List<Integer> on = next(s, best);
            end(p, s);
            Fighter w = s.contest.champion(s.round + 1, on, s.field());
            guests(s, s.round + 1, on, false);
            whole(p, s);
            Notify.news(p, Notify.Tone.NOTE, "contest.city.lost", w.name(), w.from());
            return;
        }
        s.in = next(s, best);
        s.round++;
        cheer(s);
        whole(p, s);
        if (s.round >= Championship.ROUNDS) { champion(p, s); return; }
        if (s.hero != null) { // down from their seat, to speak to the keeper
            Scenes.rises(p, s.scene);
            stand(p, s, s.scene.plan().start(0, 2, 0, 1));
        }
        s.state = State.WAITING;
        s.scene.fighting(false);
        s.time = 0;
        keeper(p, s);
        if (s.yielded && s.hero != null) Notify.bar(p, Notify.Tone.NEWS, "contest.city.side_won_hero", s.hero.as.name());
        else Notify.bar(p, Notify.Tone.NEWS, s.yielded ? "contest.city.side_won" : "contest.city.won");
        RivalCityData.get(p.server).get(s.city).ifPresent(c -> view(p, c, s));
    }

    private static List<Integer> next(Session s, List<Integer> best) {
        List<Integer> on = new ArrayList<>();
        for (Championship.Match m : s.contest.round(s.round, s.in))
            if (m.side(Championship.YOU) >= 0) for (int side : best) on.addAll(m.sides().get(side));
            else on.addAll(s.contest.settle(s.round, m, s.field()));
        Collections.sort(on);
        return List.copyOf(on);
    }

    /** It is over for the guests too: their owners hear how far they came. @param in who is left before {@code round}, whose matches nobody sees any more */
    private static void guests(Session s, int round, List<Integer> in, boolean siege) {
        RivalCity c = RivalCityData.get(s.server).get(s.city).orElse(null);
        if (c == null) return;
        for (int i = 0; i < s.contest.guests().size(); i++) {
            int number = GuestRules.place(i), before = s.reached.getOrDefault(number, 0);
            Guests.over(s.server, c, s.contest.contest(), s.contest.guests().get(i), siege ? before : Math.max(before, s.contest.reached(round, in, s.field(), number)), siege);
        }
    }

    private static void champion(ServerPlayer p, Session s) {
        end(p, s);
        guests(s, Championship.ROUNDS, s.in, false);
        data(p.server).update(k -> k.champion(p.getUUID()));
        Weapons.win(p.server, p.getUUID(), s.contest.prize().design(), s.contest.prize().quality(), "championship");
        if (s.staked > 0) Money.earn(p, s.staked, MoneyRules.GAMES);
        RivalCity c = RivalCityData.get(p.server).get(s.city).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        int liked = c == null || t == null ? 0 : Influence.gain(p.server, t, c, ColosseumRules.INFLUENCE, LoyaltySource.CHAMPIONSHIP, Influence.renown(p.server, t).total());
        String name = c == null ? "" : c.name();
        if (s.hero != null) Notify.event(p, "rival", "contest.city.champion_hero", s.hero.as.name(), name, Championships.title(s.contest.prize()));
        else Notify.event(p, "rival", "contest.city.champion", name, Championships.title(s.contest.prize()));
        if (s.staked > 0) Notify.news(p, Notify.Tone.NEWS, "contest.city.bet_won", Money.text(s.staked));
        if (c != null && t != null) Champions.won(p, c, t);
        if (liked > 0) Notify.news(p, Notify.Tone.NEWS, "contest.city.liked", name, liked);
        s.level().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.6f, 1.2f);
        Vec3 mid = s.middle();
        s.level().sendParticles(ParticleTypes.TOTEM_OF_UNDYING, mid.x, mid.y + 2, mid.z, 60, 3, 1.5, 3, .3);
        cheer(s);
    }

    /** A practice fight is over: they are paid for whom they beat, once a day. */
    private static void practised(ServerPlayer p, Session s) {
        boolean all = !s.yielded && s.ring.isEmpty();
        clear(s);
        end(p, s);
        p.setHealth(Math.min(s.health, p.getMaxHealth()));
        long day = WorldClock.day(p.server);
        int pay = ColosseumRules.pay(all ? ColosseumRules.PRACTICE : s.beaten);
        if (pay > 0 && data(p.server).get().practised().getOrDefault(p.getUUID(), -1L) < day) {
            Money.earn(p, pay, MoneyRules.GAMES);
            data(p.server).update(k -> k.paid(p.getUUID(), day));
            Notify.news(p, Notify.Tone.NEWS, "contest.city.practised", s.beaten, Money.text(pay));
        } else Notify.news(p, Notify.Tone.NOTE, "contest.city.practised_free", s.beaten);
        if (all) cheer(s);
    }

    /** The player is out of it before it was decided. */
    private static void leave(ServerPlayer p, String how) {
        Session s = SESSIONS.get().get(p.getUUID());
        if (s == null) return;
        clear(s);
        end(p, s);
        if (s.duel != null) {
            if (p.isAlive() && !Forms.isDowned(p)) p.setHealth(Math.min(s.health, p.getHealth()));
            s.duel.done.accept(Outcome.LOST);
            return;
        }
        if (s.practice()) {
            if (p.isAlive() && !Forms.isDowned(p)) p.setHealth(Math.min(s.health, p.getHealth()));
            Notify.news(p, Notify.Tone.NOTE, "contest.city.practised_free", s.beaten);
            return;
        }
        List<Integer> others = new ArrayList<>(s.in);
        Fighter w = s.contest.champion(s.round, others, s.field());
        guests(s, s.round, others, how.equals("siege"));
        Notify.news(p, Notify.Tone.NOTE, "contest.city." + how, w.name(), w.from());
    }

    /** The end of a player's part in a colosseum. A championship is over with it, whoever won. */
    private static void end(ServerPlayer p, Session s) {
        SESSIONS.get().remove(p.getUUID());
        s.scene.finish(ColosseumRules.AFTER);
        if (s.contest != null) data(p.server).update(k -> k.closed(s.city).decided(p.getUUID()));
    }

    private static void clear(Session s) {
        for (In i : List.copyOf(s.ring)) out(s, i);
        if (s.race != null) s.race.end();
        else if (s.how() == Contest.STAND) RaceRun.clear(s.scene);
        s.race = null;
    }

    private static void out(Session s, In i) {
        s.ring.remove(i);
        s.level().sendParticles(ParticleTypes.POOF, i.body.getX(), i.body.getY() + .5, i.body.getZ(), 12, .4, .4, .4, .02);
        i.body.discard();
    }

    // ---- blows ----------------------------------------------------------------------------------------------------------

    /** Only two who are in the same match, on other sides and before either has yielded, can hurt one another. Nobody else can hurt either, or be hurt by them. */
    private static void struck(LivingIncomingDamageEvent e) {
        LivingEntity v = e.getEntity();
        if (v.level().isClientSide) return;
        Entity by = e.getSource().getEntity();
        Session s = isFighter(v) ? of(v) : by != null && isFighter(by) ? of(by) : v instanceof ServerPlayer p ? fighting(p) : null;
        if (s == null && by instanceof ServerPlayer p) s = fighting(p);
        if (s == null) {
            if (isFighter(v) || by != null && isFighter(by)) e.setCanceled(true);
            return;
        }
        if (s.race != null) { // nobody hurts anybody in a race, nor themselves
            if (!e.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) e.setCanceled(true);
            return;
        }
        if (by == null) { // falls and the like: the sand is kind
            if (isFighter(v)) e.setCanceled(true);
            return;
        }
        int a = side(s, v), b = side(s, by);
        if (s.state != State.FIGHT || a < 0 || b < 0 || a == b) e.setCanceled(true);
        else s.fight.struck(e);
    }

    /** What a player is in the middle of. Between two rounds they are like anybody else. */
    private static Session fighting(ServerPlayer p) {
        Session s = SESSIONS.get().get(p.getUUID());
        return s == null || s.state == State.WAITING || s.state == State.COMING ? null : s;
    }

    /** The side somebody stands on now, or -1 for whoever isn't in it, or no longer. */
    private static int side(Session s, Entity e) {
        In i = in(s, e);
        if (i != null) return i.side;
        return e instanceof ServerPlayer p && SESSIONS.get().get(p.getUUID()) == s && s.up() ? s.mySide : -1;
    }

    /** How many classes somebody in a match is above its championship's. */
    private static int above(Session s, Entity e) {
        In i = e == null ? null : in(s, e);
        return i != null ? s.above(i.number) : e instanceof ServerPlayer p && SESSIONS.get().get(p.getUUID()) == s ? s.above : 0;
    }

    /** The last word on a blow, when armour and all else have had theirs: one that would go too far puts them out and does no harm. */
    private static void hurt(LivingDamageEvent.Pre e) {
        LivingEntity v = e.getEntity();
        if (v.level().isClientSide) return;
        Session s = isFighter(v) ? of(v) : v instanceof ServerPlayer p ? SESSIONS.get().get(p.getUUID()) : null;
        if (s == null || s.state != State.FIGHT || s.race != null) return;
        int hit = above(s, v), by = above(s, e.getSource().getEntity());
        if (hit > 0 || by > 0) e.setNewDamage((float) (e.getNewDamage() * BodyClass.takes(hit) * BodyClass.deals(by)));
        if (!TrialRules.yields(s.how(), v.getHealth(), e.getNewDamage(), v.getMaxHealth())) return;
        In i = in(s, v);
        if (i == null && e.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        e.setNewDamage(0);
        ServerPlayer p = player(s);
        if (i == null) {
            s.yielded = true;
            s.fight.out(v);
            if (p != null && s.contest != null) Notify.news(p, Notify.Tone.NOTE, "contest.city.yield");
            return;
        }
        if (i.number == Championship.YOU) {
            s.yielded = true;
            if (p != null) Notify.news(p, Notify.Tone.NOTE, "contest.city.yield_hero", s.hero.as.name());
        }
        s.fight.out(i.body);
        if (e.getSource().getEntity() == p) s.beaten++;
        WorldClock.later(s.server, 1, () -> { if (s.ring.contains(i)) out(s, i); }); // not in the middle of its own blow
        if (s.beaten % 3 == 0) cheer(s);
    }

    // ---- for tests and the Try it menu ------------------------------------------------------------------------------------

    /** Has a city open one now, whatever was open. Empty if it has no colosseum. */
    public static Optional<Championship> openNow(MinecraftServer server, RivalCity c) {
        if (Colosseums.of(server, c.id()).isEmpty()) return Optional.empty();
        data(server).update(k -> k.closed(c.id()));
        return open(server, c);
    }

    /** Whether a player has a fight, or is to be brought to one. */
    public static boolean fought(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()); }

    /** Whether a player's fight has its ground, and they stand on it. */
    public static boolean there(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()) && SESSIONS.get().get(p.getUUID()).state != State.COMING; }

    /** Those who watch a player's fight from the seats, but for other players. */
    public static List<CreatureEntity> forTestsCrowd(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()) ? List.copyOf(SESSIONS.get().get(p.getUUID()).crowd) : List.of(); }

    /** The round a player is in, from 0, or -1. */
    public static int round(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()) ? SESSIONS.get().get(p.getUUID()).round : -1; }

    /** Those a player may strike now. */
    public static List<CreatureEntity> foes(ServerPlayer p) {
        Session s = SESSIONS.get().get(p.getUUID());
        return s == null || s.state != State.FIGHT ? List.of() : s.ring.stream().filter(i -> i.side != s.mySide).map(In::body).toList();
    }

    public static boolean waits(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()) && SESSIONS.get().get(p.getUUID()).state == State.WAITING; }

    /** The hero who fights for a player now, as they stand on the sand. */
    public static Optional<CreatureEntity> forTestsHero(ServerPlayer p) { return body(p, Championship.YOU); }

    /** Somebody in a player's match by their number. */
    public static Optional<CreatureEntity> body(ServerPlayer p, int number) {
        return Optional.ofNullable(SESSIONS.get().get(p.getUUID())).flatMap(s -> s.ring.stream().filter(i -> i.number == number).findFirst()).map(In::body);
    }

    /** The championship as a player fights it, with their heroes and its guests. */
    public static Optional<Championship> forTestsEntered(ServerPlayer p) { return Optional.ofNullable(SESSIONS.get().get(p.getUUID())).map(s -> s.contest); }

    /** Who a player could enter as now: the lines on how they suit it, by hero, with the player's own under their own id. */
    public static Map<UUID, Component> forTestsChoices(ServerPlayer p, RivalCity c) {
        Map<UUID, Component> out = new HashMap<>();
        open(p.server, c.id()).flatMap(x -> prepare(p, c, x, Optional.empty())).ifPresent(s -> s.choices.forEach(x -> out.put(x.hero().orElse(p.getUUID()), x.fit())));
        return out;
    }

    /** Who would be in a city's championship if a player entered it now themselves, and how far the first guest would come if the player left at once (0 without a guest). */
    public static Optional<Map.Entry<Championship, Integer>> forTestsWould(ServerPlayer p, RivalCity c) {
        return open(p.server, c.id()).flatMap(x -> prepare(p, c, x, Optional.empty())).map(s -> Map.entry(s.contest, s.contest.guests().isEmpty() ? 0 : Math.max(1, s.contest.reached(0, Championship.everybody(), s.field(), GuestRules.place(0)))));
    }

    /** How many classes above the championship's somebody in a player's match counts as. */
    public static int forTestsAbove(ServerPlayer p, CreatureEntity c) { return above(SESSIONS.get().get(p.getUUID()), c); }

    public static void forTestsAbove(ServerPlayer p, CreatureEntity c, int above) {
        Session s = SESSIONS.get().get(p.getUUID());
        s.heavier.put(in(s, c).number, above);
    }

    /** The points of the player's side in a stand, and the most of another. */
    public static int[] forTestsPoints(ServerPlayer p) {
        Session s = SESSIONS.get().get(p.getUUID());
        return new int[] {s.points[s.mySide], java.util.stream.IntStream.range(0, s.points.length).filter(i -> i != s.mySide).map(i -> s.points[i]).max().orElse(0)};
    }

    /** Where the gate is that a player has to pass next, while they race. */
    public static Optional<Vec3> forTestsGate(ServerPlayer p) {
        Session s = SESSIONS.get().get(p.getUUID());
        return s == null || s.race == null || s.state != State.FIGHT ? Optional.empty() : s.race.runs().stream().filter(r -> r.racer() == Championship.YOU && r.gates() < RaceRules.ALL).findFirst().map(r -> s.race.gate(r.next()));
    }

    /** The gates that the others have passed, together. */
    public static int forTestsPassed(ServerPlayer p) { return SESSIONS.get().get(p.getUUID()).race.runs().stream().filter(r -> r.racer() != Championship.YOU).mapToInt(RaceRules.Run::gates).sum(); }

    /** The championship as it is in the save: one from before there were classes has none. */
    public static Optional<BodyClass> forTestsKept(MinecraftServer server, UUID city) { return data(server).get().open().get(city).held(); }

    /** Has what is open in a city be held for another class, or be from before there were any. */
    public static void forTestsKept(MinecraftServer server, UUID city, Optional<BodyClass> held) {
        Championship c = data(server).get().open().get(city);
        data(server).update(k -> k.opened(new Championship(c.city(), c.day(), c.prize(), c.lords(), c.rivals(), c.seed(), c.contest(), held, c.guests())));
    }

    /** What a player who hears of a city's championship is told. */
    public static String forTestsLine(ServerPlayer p, RivalCity c) { return line(p, c).getString(); }

    /** How many classes above the championship's a player counts as, and the same for what follows. */
    public static int forTestsAbove(ServerPlayer p) { return SESSIONS.get().get(p.getUUID()).above; }

    public static void forTestsAbove(ServerPlayer p, int above) { SESSIONS.get().get(p.getUUID()).above = above; }

    public static void forTestsHurry(ServerPlayer p) { Optional.ofNullable(SESSIONS.get().get(p.getUUID())).ifPresent(s -> s.wait = Math.min(s.wait, LOOK)); }

    /** Forgets what is only in memory of a fight, as when the game stops all at once. */
    public static void forTestsCrash(ServerPlayer p) { Optional.ofNullable(SESSIONS.get().remove(p.getUUID())).ifPresent(s -> {
        clear(s);
        s.scene.finish(0);
    }); }

    public static void forTestsShow(MinecraftServer server) { show(server); }

    /** The colosseum keeper and the crowd of a city now. */
    public static List<CreatureEntity> forTestsShown(UUID city) { return List.copyOf(SHOWN.get().getOrDefault(city, List.of())); }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var now = data(server).get();
        return ChampionshipsData.CODEC.encodeStart(ops, now).flatMap(t -> ChampionshipsData.CODEC.parse(ops, t)).result().filter(now::equals).isPresent();
    }
}
