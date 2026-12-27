package dev.primordia.neoforge.contest;

import dev.primordia.core.civ.Colosseum;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroSkill;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.species.Species;
import dev.primordia.core.weapon.WeaponBook;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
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

/**
 * The fights in the cities' colosseums (docs/championships.md). A city opens a championship now and then, more often with more lords in it. The
 * colosseum keeper by the gate enters a player in it, and lets them practise for a little money while none is open. Whoever would lose the last
 * of their health yields and is out of the match, and nobody who isn't in it can touch those who are.
 */
public final class ColosseumFights {
    private ColosseumFights() {}

    private static final String TAG = "PrimordiaArena", KEEPER = "colosseum_keeper";
    private static final int LOOK = 2, PAUSE = 80;
    /** How near a player must be for the colosseum keeper and the crowd to be there, how many watch a fight, and up to which row of seats. */
    private static final double SHOW = 72, HIDE = 96;
    private static final int CROWD = 36, CROWD_TOP = 5;
    /** Championships are cried in cities no further off than this. */
    private static final double NEWS = 3000;

    private enum State { WAITING, PAUSE, FIGHT }

    /** Somebody in the ring who isn't the player: their number and side. */
    private record In(CreatureEntity body, int number, int side) {}

    /** What one player has going on in a colosseum. One player fights in each at a time. */
    private static final class Session {
        final UUID city;
        final ServerLevel level;
        final Colosseums.Arena arena;
        final Colosseum building;
        /** Null in a practice fight. */
        final Championship contest;
        final Map<UUID, Genome> bodies;
        final Set<Integer> heroes;
        List<Integer> in = Championship.everybody();
        Championship.Match match;
        State state = State.WAITING;
        int round, wait, time, mySide, staked, came, beaten, nextIn;
        boolean yielded;
        /** The health they came to practise with, and leave with: it is no cure. */
        float health;
        final List<In> ring = new ArrayList<>();

        Session(UUID city, ServerLevel level, Colosseums.Arena arena, Championship contest, Map<UUID, Genome> bodies, Set<Integer> heroes) {
            this.city = city;
            this.level = level;
            this.arena = arena;
            this.building = arena.spot().building();
            this.contest = contest;
            this.bodies = bodies;
            this.heroes = heroes;
        }

        boolean practice() { return contest == null; }

        Vec3 at(double[] p) { return new Vec3(arena.spot().x() + p[0], arena.y() + 1, arena.spot().z() + p[1]); }

        Vec3 middle() { return at(building.middle()); }
    }

    private static final ServerScoped<Map<UUID, Session>> SESSIONS = ServerScoped.of(HashMap::new); // memory-only: whoever goes away in the middle has lost
    /** Those who are there to be seen, by city: the colosseum keeper first, then the crowd. */
    private static final ServerScoped<Map<UUID, List<CreatureEntity>>> SHOWN = ServerScoped.of(HashMap::new); // memory-only: shown again while a player is near

    public static void register() {
        WorldClock.every(100, ColosseumFights::newDay);
        WorldClock.every(20, ColosseumFights::show);
        WorldClock.every(LOOK, ColosseumFights::tick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) leave(p, "left"); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, ColosseumFights::struck);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ColosseumFights::hurt);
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

    public static Optional<Championship> open(MinecraftServer server, UUID city) { return Optional.ofNullable(data(server).get().open().get(city)); }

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

    private static boolean fought(UUID city) { return SESSIONS.get().values().stream().anyMatch(s -> s.city.equals(city)); }

    /** The cities whose lords are in this one: its own, unless they are out on the roads, and those who came. */
    private static List<RivalCity> lords(MinecraftServer server, RivalCity c) {
        List<RivalCity> out = new ArrayList<>();
        if (!Roamers.away(server, c.id())) out.add(c);
        double near = RivalCityLayout.footprint(c.size()) + 24;
        for (Roamer r : Roamers.all(server))
            if (r.lord() && r.dim().equals(c.dim()) && Math.max(Math.abs(r.x() - c.x()), Math.abs(r.z() - c.z())) <= near && !r.city().equals(c.id()))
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
                first.map(p -> Weapons.book(server, p.getUUID()).known()).orElse(WeaponBook.EMPTY.known()), server.overworld().getRandom().nextLong());
        data(server).update(k -> k.opened(made));
        for (ServerPlayer p : hear) Notify.event(p, "rival", "contest.city.announced", c.name(), where(p, c), Championships.title(made.prize()));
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
                .map(c -> (Component) Notify.text("contest.city.news", c.name(), (int) c.distanceTo(p.getBlockX(), p.getBlockZ()), where(p, c), Championships.title(open(p.server, c.id()).orElseThrow().prize()))).toList();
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
            Colosseum b = a.spot().building();
            if (now.isEmpty() || !KEEPER.equals(now.getFirst().getPersistentData().getString(RivalCityWorld.TAG_ROLE))) {
                int[] at = b.host();
                CreatureEntity e = RivalCityWorld.performer(level, c, a.at(at[0], 1, at[1]), mid.add(0, 1.5, 0));
                if (e == null) continue;
                e.getPersistentData().putString(RivalCityWorld.TAG_ROLE, KEEPER);
                e.setCustomName(Notify.text("contest.city.keeper", c.name()));
                e.setCustomNameVisible(true);
                e.joinCrowd();
                now.addFirst(e);
            }
            boolean full = open(server, c.id()).isPresent() || fought(c.id());
            if (!full) while (now.size() > 1) RivalCityWorld.leave(now.removeLast());
            else if (now.size() <= CROWD) crowd(level, c, a, b, now);
        }
        for (UUID city : List.copyOf(shown.keySet())) if (RivalCityData.get(server).get(city).isEmpty()) hide(city);
    }

    /** A few more come to watch, each with a seat of their own in the lower rows. */
    private static void crowd(ServerLevel level, RivalCity c, Colosseums.Arena a, Colosseum b, List<CreatureEntity> now) {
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

    private static void cheer(UUID city) {
        List<CreatureEntity> now = SHOWN.get().getOrDefault(city, List.of());
        for (int i = 1; i < now.size(); i += 2) now.get(i).celebrate();
    }

    // ---- at the colosseum keeper ------------------------------------------------------------------------------------------

    private static void talk(ServerPlayer p, UUID city) {
        if (besieged(p.server, city)) return;
        Session s = SESSIONS.get().get(p.getUUID());
        if (s != null && s.state != State.WAITING) return;
        RivalCityData.get(p.server).get(city).ifPresent(c -> view(p, c, s));
    }

    private static void view(ServerPlayer p, RivalCity c, Session s) {
        Session as = s != null ? s : open(p.server, c.id()).flatMap(x -> prepare(p, c, x)).orElse(null);
        var kept = data(p.server).get();
        int won = kept.won().getOrDefault(p.getUUID(), 0);
        boolean paid = kept.practised().getOrDefault(p.getUUID(), -1L) >= WorldClock.day(p.server);
        var standing = new ColosseumPayload.Standing(as == null ? 0 : as.round, as == null ? List.of() : as.in, s != null, won, as == null ? 0 : as.staked, Money.balance(p), paid);
        Net.send(p, new ColosseumPayload(c.id(), c.name(), Optional.ofNullable(as).map(x -> x.contest), standing, as == null ? List.of() : List.copyOf(as.heroes), as == null ? Map.of() : as.bodies,
                lines(p, c.id(), 2).stream().map(Component::getString).toList()));
    }

    /** The championship as this player would fight it: with their heroes who are by, the best fighters first. */
    private static Optional<Session> prepare(ServerPlayer p, RivalCity c, Championship open) {
        List<Fighter> heroes = new ArrayList<>();
        Map<UUID, Genome> bodies = new HashMap<>();
        String home = RivalCities.townOf(p.server, p.getUUID()).map(Town::name).orElse("");
        for (Hero h : Heroes.with(p).stream().sorted(Comparator.comparingInt((Hero h) -> -h.level(HeroSkill.FIGHTING)).thenComparing(Hero::id)).toList())
            if (heroes.size() < ColosseumRules.HEROES && p.serverLevel().getEntity(h.id()) instanceof CreatureEntity e && e.genome().isPresent()) {
                heroes.add(new Fighter(h.name(), home, h.id(), Math.min(5, 2 + h.level(HeroSkill.FIGHTING) / 25)));
                bodies.put(h.id(), e.genome().get());
            }
        Championship with = open.with(heroes);
        for (Fighter f : with.rivals()) if (!bodies.containsKey(f.species())) Championships.body(p, f.species()).ifPresent(g -> bodies.put(f.species(), g));
        Set<Integer> mine = new HashSet<>();
        for (int i = 0; i < heroes.size(); i++) mine.add(Championship.FIGHTERS - 1 - i);
        return Colosseums.of(p.server, c.id()).map(a -> new Session(c.id(), p.serverLevel(), a, with, bodies, mine));
    }

    public static void chosen(ServerPlayer p, ColosseumActionPayload msg) {
        Session s = SESSIONS.get().get(p.getUUID());
        switch (msg.action()) {
            case ColosseumActionPayload.FIGHT -> fight(p, msg.city(), msg.bet());
            case ColosseumActionPayload.PRACTICE -> practise(p, msg.city());
            case ColosseumActionPayload.GIVE_UP -> { if (s != null && s.state == State.WAITING) leave(p, "gave_up"); }
            default -> { }
        }
    }

    /** Why a player can't go into a colosseum's ring; empty if they can. */
    private static String bar(ServerPlayer p, UUID city, Colosseums.Arena a) {
        if (a == null || besieged(p.server, city)) return "none";
        if (Championships.round(p) >= 0) return "already";
        if (p.level().players().stream().noneMatch(x -> x == p) || !Colosseums.inside(a, p) && !byKeeper(p, city)) return "keeper";
        if (SESSIONS.get().entrySet().stream().anyMatch(e -> e.getValue().city.equals(city) && !e.getKey().equals(p.getUUID()))) return "taken";
        if (p.isCreative()) return "creative";
        return !p.isAlive() || Forms.isDowned(p) || p.isSpectator() || p.isPassenger() || Forms.genome(p).isEmpty() ? "body" : "";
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
    public static boolean fight(ServerPlayer p, UUID city, int bet) {
        Session s = SESSIONS.get().get(p.getUUID());
        if (s != null && (s.practice() || s.state != State.WAITING || !s.city.equals(city))) return refuse(p, "already");
        Colosseums.Arena a = Colosseums.of(p.server, city).orElse(null);
        String why = bar(p, city, a);
        if (!why.isEmpty()) return refuse(p, why);
        if (Weapons.book(p.server, p.getUUID()).weapons().size() >= WeaponBook.MOST_WEAPONS) return refuse(p, "full");
        if (s == null) {
            RivalCity c = RivalCityData.get(p.server).get(city).orElse(null);
            s = c == null ? null : open(p.server, city).flatMap(x -> prepare(p, c, x)).orElse(null);
            if (s == null) return refuse(p, "none");
        }
        if (s.round == 0) giveBack(p); // from before the game stopped
        int put = Math.max(0, Math.min(ColosseumRules.MOST_BET, bet));
        if (put > 0 && !Money.pay(p, put, MoneyRules.GAMES)) return refuse(p, "money");
        if (put > 0) data(p.server).update(k -> k.bet(p.getUUID(), put));
        s.staked += ColosseumRules.pays(put, s.round, data(p.server).get().won().getOrDefault(p.getUUID(), 0));
        SESSIONS.get().put(p.getUUID(), s);
        int round = s.round;
        s.match = s.contest.round(round, s.in).stream().filter(m -> m.side(Championship.YOU) >= 0).findFirst().orElseThrow();
        s.mySide = s.match.side(Championship.YOU);
        for (int side = 0; side < s.match.sides().size(); side++) {
            List<Integer> on = s.match.sides().get(side);
            for (int i = 0; i < on.size(); i++) {
                double[] at = s.building.start(side, s.match.sides().size(), i, on.size());
                if (on.get(i) == Championship.YOU) stand(p, s, at);
                else add(s, s.contest.at(on.get(i)), on.get(i), side, at);
            }
        }
        ready(p, s);
        Notify.news(p, Notify.Tone.HINT, "contest.city.round", round + 1, Championship.ROUNDS, s.match.sides().size(), s.match.sides().getFirst().size());
        return true;
    }

    public static boolean practise(ServerPlayer p, UUID city) {
        if (SESSIONS.get().containsKey(p.getUUID())) return refuse(p, "already");
        Colosseums.Arena a = Colosseums.of(p.server, city).orElse(null);
        String why = open(p.server, city).isPresent() ? "championship" : bar(p, city, a);
        if (!why.isEmpty()) return refuse(p, why);
        Session s = new Session(city, p.serverLevel(), a, null, Map.of(), Set.of());
        SESSIONS.get().put(p.getUUID(), s);
        s.health = p.getHealth();
        double[] mid = s.building.middle();
        stand(p, s, new double[] {mid[0], mid[1], p.getYRot()});
        for (int i = 0; i < ColosseumRules.AT_ONCE; i++) sendIn(p, s);
        ready(p, s);
        Notify.news(p, Notify.Tone.HINT, "contest.city.practice", ColosseumRules.PRACTICE);
        return true;
    }

    private static void stand(ServerPlayer p, Session s, double[] at) {
        Vec3 to = s.at(at);
        p.teleportTo(s.level, to.x, to.y, to.z, (float) at[2], 0);
    }

    private static void ready(ServerPlayer p, Session s) {
        s.state = State.PAUSE;
        s.wait = PAUSE;
        s.time = 0;
        s.yielded = false;
        p.setHealth(p.getMaxHealth());
        s.level.playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_DRUM.get(), SoundSource.NEUTRAL, 1.4f, .9f + .1f * s.round);
    }

    /** One more opponent for a practice fight, on nobody's side but their own. */
    private static void sendIn(ServerPlayer p, Session s) {
        RivalCity c = RivalCityData.get(p.server).get(s.city).orElse(null);
        Species kind = c == null ? null : SpeciesRegistry.get(p.server).find(c.species()).orElse(null);
        if (kind == null) return;
        int n = s.came++;
        String name = dev.primordia.core.species.GivenNames.pick(kind.name(), s.level.getRandom().nextLong(), s.ring.stream().map(i -> i.body.getName().getString()).toList());
        double[] at = s.building.start(n % 4, 4, n / 4 % 2, 2);
        add(s, new Fighter(name, c.name(), kind.id(), ColosseumRules.practice(n)), Championship.FIGHTERS + n, 1 + n, at);
        s.nextIn = ColosseumRules.next(s.beaten);
    }

    private static void add(Session s, Fighter f, int number, int side, double[] at) {
        Genome g = s.bodies.get(f.species());
        if (g == null) g = SpeciesRegistry.get(s.level.getServer()).find(f.species()).map(Species::body).orElse(null);
        if (g == null) return;
        CreatureEntity c = Championships.fighter(s.level, f, g, TAG, s.at(at), (float) at[2], new UUID(s.city.getLeastSignificantBits(), side), number * 31L + s.round);
        if (c == null) return;
        c.goalSelector.addGoal(0, new SparGoal(c, () -> s.state == State.FIGHT && in(s, c) != null, () -> foe(s, c, side)));
        if (s.level.addFreshEntity(c)) s.ring.add(new In(c, number, side));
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
        for (var e : SESSIONS.get().entrySet()) if (e.getValue() == s) return s.level.getServer().getPlayerList().getPlayer(e.getKey());
        return null;
    }

    /** The nearest one still in the ring on another side. */
    private static LivingEntity foe(Session s, CreatureEntity c, int side) {
        LivingEntity best = null;
        if (side != s.mySide && !s.yielded) {
            ServerPlayer p = player(s);
            if (p != null && p.isAlive() && p.level() == c.level()) best = p;
        }
        for (In i : s.ring) if (i.side != side && (best == null || i.body.distanceToSqr(c) < best.distanceToSqr(c))) best = i.body;
        return best;
    }

    // ---- while it goes on ---------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        for (var e : List.copyOf(SESSIONS.get().entrySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p != null) step(p, e.getValue());
        }
    }

    private static void step(ServerPlayer p, Session s) {
        if (!p.isAlive() || Forms.isDowned(p) || p.isSpectator()) { leave(p, "fell"); return; }
        if (p.level() != s.level || s.arena.spot().outside(p.getBlockX(), p.getBlockZ()) > (s.state == State.WAITING ? 12 : 0)) { leave(p, "left"); return; }
        if (besieged(p.server, s.city)) {
            giveBack(p);
            leave(p, "siege");
            return;
        }
        if (s.state == State.WAITING) {
            if ((s.time += LOOK) >= ColosseumRules.REST) leave(p, "left");
            return;
        }
        if (s.state == State.PAUSE) {
            s.wait -= LOOK;
            if (s.wait <= 0) {
                s.state = State.FIGHT;
                s.level.playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.4f, 1);
            } else if (s.wait % 20 < LOOK) Notify.bar(p, Notify.Tone.HINT, "contest.soon", (s.wait + 19) / 20);
            return;
        }
        s.time += LOOK;
        for (In i : List.copyOf(s.ring)) {
            if (!i.body.isAlive() || i.body.isRemoved()) s.ring.remove(i); // lost some other way
            else if (inSeats(s, i.body)) i.body.teleportTo(s.middle().x, s.middle().y, s.middle().z);
        }
        if (!s.yielded && inSeats(s, p)) p.teleportTo(s.middle().x, s.middle().y, s.middle().z);
        if (s.practice()) {
            if (s.yielded || s.time >= ColosseumRules.LONGEST_PRACTICE) { practised(p, s); return; }
            if (s.came < ColosseumRules.PRACTICE && s.ring.size() < ColosseumRules.AT_ONCE && (s.nextIn -= LOOK) <= 0) sendIn(p, s);
            if (s.ring.isEmpty() && s.came >= ColosseumRules.PRACTICE) practised(p, s);
            return;
        }
        Set<Integer> stand = new HashSet<>();
        for (In i : s.ring) stand.add(i.side);
        if (!s.yielded) stand.add(s.mySide);
        if (stand.size() <= s.match.through() || s.time >= ColosseumRules.MATCH) decided(p, s, stand);
    }

    /** Whether somebody got up among the seats, where a fight can't follow. */
    private static boolean inSeats(Session s, Entity e) {
        return !s.building.onSand(e.getX() - s.arena.spot().x(), e.getZ() - s.arena.spot().z(), -1) && Math.abs(e.getY() - s.arena.y() - 1) > .6;
    }

    /** The match is over: the sides that stand go on, or when time is up those with the most health left. */
    private static void decided(ServerPlayer p, Session s, Set<Integer> stand) {
        double[] left = new double[s.match.sides().size()];
        for (In i : s.ring) left[i.side] += i.body.getHealth() / i.body.getMaxHealth();
        if (!s.yielded) left[s.mySide] += p.getHealth() / p.getMaxHealth();
        List<Integer> best = java.util.stream.IntStream.range(0, left.length).boxed().sorted(Comparator.comparingInt((Integer i) -> stand.contains(i) ? 0 : 1).thenComparingDouble(i -> -left[i])).limit(s.match.through()).toList();
        clear(s);
        if (!best.contains(s.mySide)) {
            List<Integer> on = next(s, best);
            end(p, s);
            Fighter w = s.contest.champion(s.round + 1, on);
            p.setHealth(p.getMaxHealth());
            Notify.news(p, Notify.Tone.NOTE, "contest.city.lost", w.name(), w.from());
            return;
        }
        s.in = next(s, best);
        s.round++;
        cheer(s.city);
        p.setHealth(p.getMaxHealth());
        if (s.round >= Championship.ROUNDS) { champion(p, s); return; }
        s.state = State.WAITING;
        s.time = 0;
        Notify.bar(p, Notify.Tone.NEWS, s.yielded ? "contest.city.side_won" : "contest.city.won");
        RivalCityData.get(p.server).get(s.city).ifPresent(c -> view(p, c, s));
    }

    private static List<Integer> next(Session s, List<Integer> best) {
        List<Integer> on = new ArrayList<>();
        for (Championship.Match m : s.contest.round(s.round, s.in))
            if (m.side(Championship.YOU) >= 0) for (int side : best) on.addAll(m.sides().get(side));
            else on.addAll(s.contest.settle(s.round, m));
        Collections.sort(on);
        return List.copyOf(on);
    }

    private static void champion(ServerPlayer p, Session s) {
        end(p, s);
        data(p.server).update(k -> k.champion(p.getUUID()));
        Weapons.win(p.server, p.getUUID(), s.contest.prize().design(), s.contest.prize().quality(), "championship");
        if (s.staked > 0) Money.earn(p, s.staked, MoneyRules.GAMES);
        RivalCity c = RivalCityData.get(p.server).get(s.city).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        int liked = c == null || t == null ? 0 : Influence.gain(p.server, t, c, ColosseumRules.INFLUENCE, LoyaltySource.CHAMPIONSHIP, Influence.renown(p.server, t).total());
        String name = c == null ? "" : c.name();
        Notify.event(p, "rival", "contest.city.champion", name, Championships.title(s.contest.prize()));
        if (s.staked > 0) Notify.news(p, Notify.Tone.NEWS, "contest.city.bet_won", Money.text(s.staked));
        if (liked > 0) Notify.news(p, Notify.Tone.NEWS, "contest.city.liked", name, liked);
        s.level.playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.NEUTRAL, 1.6f, 1.2f);
        Vec3 mid = s.middle();
        s.level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, mid.x, mid.y + 2, mid.z, 60, 3, 1.5, 3, .3);
        cheer(s.city);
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
        if (all) cheer(s.city);
    }

    /** The player is out of it before it was decided. */
    private static void leave(ServerPlayer p, String how) {
        Session s = SESSIONS.get().get(p.getUUID());
        if (s == null) return;
        clear(s);
        end(p, s);
        if (s.practice()) {
            if (p.isAlive() && !Forms.isDowned(p)) p.setHealth(Math.min(s.health, p.getHealth()));
            Notify.news(p, Notify.Tone.NOTE, "contest.city.practised_free", s.beaten);
            return;
        }
        List<Integer> others = new ArrayList<>(s.in);
        Fighter w = s.contest.champion(s.round, others);
        Notify.news(p, Notify.Tone.NOTE, "contest.city." + how, w.name(), w.from());
    }

    /** The end of a player's part in a colosseum. A championship is over with it, whoever won. */
    private static void end(ServerPlayer p, Session s) {
        SESSIONS.get().remove(p.getUUID());
        if (!s.practice()) data(p.server).update(k -> k.closed(s.city).decided(p.getUUID()));
    }

    private static void clear(Session s) {
        for (In i : List.copyOf(s.ring)) out(s, i);
    }

    private static void out(Session s, In i) {
        s.ring.remove(i);
        s.level.sendParticles(ParticleTypes.POOF, i.body.getX(), i.body.getY() + .5, i.body.getZ(), 12, .4, .4, .4, .02);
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
        if (by == null) { // falls and the like: the sand is kind
            if (isFighter(v)) e.setCanceled(true);
            return;
        }
        int a = side(s, v), b = side(s, by);
        if (s.state != State.FIGHT || a < 0 || b < 0 || a == b) e.setCanceled(true);
    }

    /** What a player is in the middle of. Between two rounds they are like anybody else. */
    private static Session fighting(ServerPlayer p) {
        Session s = SESSIONS.get().get(p.getUUID());
        return s == null || s.state == State.WAITING ? null : s;
    }

    /** The side somebody stands on now, or -1 for whoever isn't in it, or no longer. */
    private static int side(Session s, Entity e) {
        In i = in(s, e);
        if (i != null) return i.side;
        return e instanceof ServerPlayer p && SESSIONS.get().get(p.getUUID()) == s && !s.yielded ? s.mySide : -1;
    }

    /** The last word on a blow, when armour and all else have had theirs: one that would go too far puts them out and does no harm. */
    private static void hurt(LivingDamageEvent.Pre e) {
        LivingEntity v = e.getEntity();
        if (v.level().isClientSide) return;
        Session s = isFighter(v) ? of(v) : v instanceof ServerPlayer p ? SESSIONS.get().get(p.getUUID()) : null;
        if (s == null || s.state != State.FIGHT || !ContestRules.yields(v.getHealth(), e.getNewDamage(), v.getMaxHealth())) return;
        In i = in(s, v);
        if (i == null && e.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        e.setNewDamage(0);
        ServerPlayer p = player(s);
        if (i == null) {
            s.yielded = true;
            if (p != null && !s.practice()) Notify.news(p, Notify.Tone.NOTE, "contest.city.yield");
            return;
        }
        if (e.getSource().getEntity() == p) s.beaten++;
        WorldClock.later(s.level.getServer(), 1, () -> { if (s.ring.contains(i)) out(s, i); }); // not in the middle of its own blow
        if (s.beaten % 3 == 0) cheer(s.city);
    }

    // ---- for tests and the Try it menu ------------------------------------------------------------------------------------

    /** Has a city open one now, whatever was open. Empty if it has no colosseum. */
    public static Optional<Championship> openNow(MinecraftServer server, RivalCity c) {
        if (Colosseums.of(server, c.id()).isEmpty()) return Optional.empty();
        data(server).update(k -> k.closed(c.id()));
        return open(server, c);
    }

    /** The round a player is in, from 0, or -1. */
    public static int round(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()) ? SESSIONS.get().get(p.getUUID()).round : -1; }

    /** Those a player may strike now. */
    public static List<CreatureEntity> foes(ServerPlayer p) {
        Session s = SESSIONS.get().get(p.getUUID());
        return s == null || s.state != State.FIGHT ? List.of() : s.ring.stream().filter(i -> i.side != s.mySide).map(In::body).toList();
    }

    public static boolean waits(ServerPlayer p) { return SESSIONS.get().containsKey(p.getUUID()) && SESSIONS.get().get(p.getUUID()).state == State.WAITING; }

    public static void forTestsHurry(ServerPlayer p) { Optional.ofNullable(SESSIONS.get().get(p.getUUID())).ifPresent(s -> s.wait = Math.min(s.wait, LOOK)); }

    /** They walk out of it. */
    public static void forTestsLeave(ServerPlayer p) { leave(p, "left"); }

    /** Forgets what is only in memory of a fight, as when the game stops all at once. */
    public static void forTestsCrash(ServerPlayer p) { Optional.ofNullable(SESSIONS.get().remove(p.getUUID())).ifPresent(ColosseumFights::clear); }

    public static void forTestsShow(MinecraftServer server) { show(server); }

    /** The colosseum keeper and the crowd of a city now. */
    public static List<CreatureEntity> forTestsShown(UUID city) { return List.copyOf(SHOWN.get().getOrDefault(city, List.of())); }

    public static boolean forTestsReadsBack(MinecraftServer server) {
        var ops = net.minecraft.nbt.NbtOps.INSTANCE;
        var now = data(server).get();
        return ChampionshipsData.CODEC.encodeStart(ops, now).flatMap(t -> ChampionshipsData.CODEC.parse(ops, t)).result().filter(now::equals).isPresent();
    }
}
