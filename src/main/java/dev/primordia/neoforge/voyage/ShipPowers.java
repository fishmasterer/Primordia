package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.galaxy.Charting;
import dev.primordia.core.galaxy.DriveRange;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The ship power each {@link Philosophy} gives: used from the pilot's seat, once a game day, for no fuel. A power that
 * finds nothing to act on says so and is kept.
 *
 * <p>Three of them sway creatures for a while: calm ones attack nobody, friendly ones leave players alone, and ones on
 * your side fight whatever fights you.
 */
public final class ShipPowers {
    private ShipPowers() {}

    enum Mood { CALM, FRIENDLY, ALLY }

    /** @param until the world clock's tick it ends at; {@code called} raiders leave then */
    record Sway(Mood mood, UUID by, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, long until, boolean called) {}

    private static final ServerScoped<Map<UUID, Sway>> swayed = ServerScoped.of(HashMap::new); // memory-only: a restart ends every power
    /** The tag on a Conqueror's raiders. One left over from a session that ended goes when its chunk loads. */
    static final String TAG_CALLED = "PrimordiaCalledRaider";
    /** How far one on your side looks for a fight, and how high over the ground raiders can still be called. */
    static final int FIGHT = 24, LOW = 48;
    /** A Warden this close to their pad is home already. */
    static final int HOME = 64;

    static void register() {
        WorldClock.every(20, ShipPowers::step);
        NeoForge.EVENT_BUS.addListener((LivingChangeTargetEvent e) -> {
            if (e.getNewAboutToBeSetTarget() != null && !e.getEntity().level().isClientSide && spares(e.getEntity(), e.getNewAboutToBeSetTarget())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() instanceof LivingEntity by && !by.level().isClientSide && spares(by, e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(ShipPowers::stageStrikes);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof CreatureEntity c && c.getPersistentData().contains(TAG_CALLED)
                    && !swayed.get().containsKey(c.getUUID())) e.setCanceled(true);
        });
    }

    /**
     * Two stage powers in a fight: First Strike, the first blow on something that isn't fighting yet, from the ship or
     * on foot; and Claws, every blow on foot. Never on a player: nothing here makes one player hit another harder.
     */
    private static void stageStrikes(LivingIncomingDamageEvent e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || e.getEntity() instanceof Player || e.getEntity().level().isClientSide) return;
        float amount = e.getAmount();
        boolean fresh = e.getEntity().getLastHurtByMob() == null && !(e.getEntity() instanceof Mob m && m.getTarget() != null);
        // An opening pays as much as First Strike does, and only one of the two counts for a Space weapon.
        if (e.getSource() instanceof dev.primordia.neoforge.entity.Stuns.Weapon && e.getEntity() instanceof CreatureEntity c && c.isOpen()) fresh = false;
        if (fresh && Deeds.holds(p, dev.primordia.core.voyage.StagePower.POWER_MONGER)) amount *= dev.primordia.core.voyage.StagePower.FIRST_STRIKE_TIMES;
        if (!(p.getVehicle() instanceof ShipEntity) && Deeds.holds(p, dev.primordia.core.voyage.StagePower.PRIME_SPECIMEN)) amount += dev.primordia.core.voyage.StagePower.CLAWS_DAMAGE;
        e.setAmount(amount);
    }

    // ---- swayed creatures --------------------------------------------------------------------------------------

    private static Optional<Sway> sway(Entity e) {
        Sway s = swayed.get().get(e.getUUID());
        return s == null || e.getServer() == null || WorldClock.now(e.getServer()) >= s.until ? Optional.empty() : Optional.of(s);
    }

    /** Whether a Shepherd has calmed this: it hunts nobody for now. */
    public static boolean calm(Entity e) {
        return sway(e).filter(s -> s.mood == Mood.CALM).isPresent();
    }

    /** Whether a swayed creature leaves this target alone. */
    private static boolean spares(LivingEntity e, LivingEntity target) {
        Sway s = sway(e).orElse(null);
        if (s == null) return false;
        return switch (s.mood) {
            case CALM -> true;
            case FRIENDLY -> target instanceof Player || target instanceof ShipEntity;
            case ALLY -> !foe(s, target);
        };
    }

    private static boolean party(Entity e) {
        return e instanceof CreatureEntity && e.getPersistentData().contains(Empires.TAG_PARTY);
    }

    /** What one on your side fights: monsters, war parties, Corsairs, and anything hunting a player. */
    private static boolean foe(Sway s, LivingEntity e) {
        if (!e.isAlive() || e instanceof Player || sway(e).filter(o -> o.mood != Mood.FRIENDLY).isPresent()) return false;
        if (e instanceof Voids.CorsairEntity c && c.corsair() || e instanceof Enemy || party(e)) return true;
        if (e instanceof CreatureEntity c && c.isTame()) return false;
        return e instanceof Mob m && m.getTarget() instanceof Player;
    }

    private static void put(ServerPlayer p, LivingEntity e, Mood mood, long ticks, boolean called) {
        swayed.get().put(e.getUUID(), new Sway(mood, p.getUUID(), e.level().dimension(), WorldClock.now(p.server) + ticks, called));
        if (e instanceof Mob m) m.setTarget(null);
    }

    /** Once a second: those on your side pick their fights, and what has run out ends. */
    static void step(MinecraftServer server) {
        if (swayed.get().isEmpty()) return;
        long now = WorldClock.now(server);
        for (var en : List.copyOf(swayed.get().entrySet())) {
            Sway s = en.getValue();
            ServerLevel level = server.getLevel(s.dim);
            Entity e = level == null ? null : level.getEntity(en.getKey());
            if (now >= s.until || s.called && (e == null || !e.isAlive())) {
                swayed.get().remove(en.getKey());
                if (s.called && e != null && e.isAlive()) {
                    level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 0.5, e.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
                    e.discard();
                }
                continue;
            }
            if (s.mood != Mood.ALLY || !(e instanceof Mob m)) continue;
            if (m.getTarget() != null && m.getTarget().level() == level && foe(s, m.getTarget())) continue;
            LivingEntity best = null;
            for (LivingEntity x : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(FIGHT), x -> x != m && foe(s, x)))
                if (best == null || x.distanceToSqr(m) < best.distanceToSqr(m)) best = x;
            m.setTarget(best);
            ServerPlayer by = server.getPlayerList().getPlayer(s.by);
            if (best == null && by != null && by.level() == level && by.position().subtract(m.position()).horizontalDistance() > 12)
                m.getNavigation().moveTo(by.getX(), m.getY(), by.getZ(), 1.2);
        }
    }

    // ---- using a power -----------------------------------------------------------------------------------------

    /** The pilot uses their power. Returns whether it was spent. */
    public static boolean use(ServerPlayer p) {
        Philosophy f = Deeds.philosophy(p).orElse(null);
        ShipEntity ship = Jumps.piloting(p).orElse(null);
        if (ship != null && ship.crippled()) { // the same key calls for help
            Tows.press(p, ship);
            return false;
        }
        if (f == null || ship == null) return refuse(p, f == null ? "voyage.power.none" : "voyage.power.not_pilot");
        Deeds.Data d = Deeds.Data.get(p.server);
        long day = WorldClock.day(p.server);
        if (!Philosophy.ready(d.of(p.getUUID()).powerDay, day)) return refuse(p, "voyage.power.used");
        ServerLevel level = p.serverLevel();
        boolean done = switch (f) {
            case SHEPHERD -> safari(p, level, ship);
            case WARDEN -> goHome(p, ship);
            case WANDERER -> refuse(p, "voyage.power.wanderer_none"); // as in Spore
            case MERCHANT -> infuse(p);
            case SCHOLAR -> wave(p, level, ship);
            case CONQUEROR -> callRaiders(p, level, ship);
            case ZEALOT -> frenzy(p, level, ship);
            case BARD -> calmAll(p, level, ship);
            case KNIGHT -> escort(p, ship);
            case DIPLOMAT -> cling(p, level, ship);
        };
        if (!done) return false;
        d.of(p.getUUID()).powerDay = day;
        d.setDirty();
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        Deeds.send(p);
        return true;
    }

    private static boolean refuse(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, key, args);
        return false;
    }

    private static boolean did(ServerPlayer p, String key, Object... args) {
        Notify.news(p, Notify.Tone.NEWS, key, args);
        return true;
    }

    private static <T extends LivingEntity> List<T> near(ServerLevel level, ShipEntity ship, Class<T> type, int range, java.util.function.Predicate<T> which) {
        return level.getEntitiesOfClass(type, ship.getBoundingBox().inflate(range), e -> e.isAlive() && e.distanceToSqr(ship) <= (double) range * range && which.test(e));
    }

    /**
     * Shepherd, Spore's Ecologist (Safari Vacuum): a pair of every species near comes up into the bay at once, as far
     * as there is room, and every hostile creature left near is calmed (ours, beside it).
     */
    private static boolean safari(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        Map<String, Integer> taken = new HashMap<>();
        int lifted = 0;
        List<Mob> all = near(level, ship, Mob.class, Philosophy.SAFARI_RANGE, m -> Specimens.mayLift(p, ship, m)
                && !(m instanceof CreatureEntity c && (c.isTame() || c.isGiant() || party(c) || c.getPersistentData().contains(Empires.TAG_ENVOY) || c.getPersistentData().contains(TAG_CALLED))));
        all.sort(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(ship)));
        for (Mob m : all) {
            String species = Specimens.species(m);
            if (taken.getOrDefault(species, 0) >= Philosophy.SAFARI_PAIR) continue;
            if (!Specimens.fits(ship, dev.primordia.core.voyage.SpecimenRules.slots(m.getBbWidth(), m.getBbHeight()))) continue;
            level.sendParticles(ParticleTypes.END_ROD, m.getX(), m.getY() + m.getBbHeight() / 2, m.getZ(), 10, 0.3, 0.6, 0.3, 0.05);
            if (!Specimens.take(p, ship, m)) continue;
            taken.merge(species, 1, Integer::sum);
            lifted++;
        }
        int calmed = calmNear(p, level, ship, Philosophy.CALM_SECONDS);
        if (lifted == 0 && calmed == 0) return refuse(p, all.isEmpty() ? "voyage.power.nobody" : "voyage.power.bay_full");
        return did(p, "voyage.power.shepherd", lifted, taken.size(), calmed);
    }

    /** Every monster, wild creature and Corsair near stops fighting for a while. How many. */
    private static int calmNear(ServerPlayer p, ServerLevel level, ShipEntity ship, int seconds) {
        var all = near(level, ship, LivingEntity.class, Philosophy.CALM_RANGE,
                e -> e instanceof Voids.CorsairEntity || e instanceof Mob && e instanceof Enemy || e instanceof CreatureEntity c && !c.isTame());
        for (LivingEntity e : all) {
            put(p, e, Mood.CALM, seconds * 20L, false);
            if (e instanceof CreatureEntity c) c.calm(seconds * 20);
        }
        return all.size();
    }

    /**
     * Knight, Spore's Summon Mini-U ({@code kToolCallForBackup}): one more ship joins the pilot beside them, over the
     * fleet's limit if need be, for a few minutes.
     */
    private static boolean escort(ServerPlayer p, ShipEntity ship) {
        if (EmpireShips.escorted(p)) return refuse(p, "voyage.power.escort_out");
        if (EmpireShips.escort(p, ship, Philosophy.ESCORT_SECONDS * 20).isEmpty()) return refuse(p, "voyage.power.not_here");
        return did(p, "voyage.power.knight", Philosophy.ESCORT_SECONDS / 60);
    }

    /**
     * Diplomat, Spore's Static Cling: the turrets and ships near stop where they are for a while. Here that is war
     * parties, Corsairs and empire ships near the pilot: held still and harmless. Never a player's, and never on a
     * planet where another town has a colony or a claim.
     */
    private static boolean cling(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        if (otherTownHere(p)) return refuse(p, "voyage.power.another_town");
        var all = near(level, ship, LivingEntity.class, Philosophy.CLING_RANGE, e -> e instanceof Voids.CorsairEntity || party(e));
        if (all.isEmpty()) return refuse(p, "voyage.power.no_party");
        int ticks = Philosophy.CLING_SECONDS * 20;
        for (LivingEntity e : all) {
            put(p, e, Mood.CALM, ticks, false);
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 9, false, true));
            e.setDeltaMovement(Vec3.ZERO);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(), 12, 0.4, 0.4, 0.4, 0.05);
        }
        return did(p, "voyage.power.diplomat", all.size(), Philosophy.CLING_SECONDS);
    }

    /**
     * The Kindred stage power, on a player's first landing on a planet: the wild creatures near are friendly to every
     * player for a game day. The empires' people, apexes and giants aren't swayed. How many.
     */
    static int befriendNear(ServerPlayer p) {
        var all = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(Philosophy.FRIEND_RANGE),
                c -> c.isAlive() && !c.isTame() && !c.isApex() && !c.isGiant() && !party(c) && !c.getPersistentData().contains(Empires.TAG_ENVOY) && !c.getPersistentData().contains(TAG_CALLED));
        for (CreatureEntity c : all) {
            put(p, c, Mood.FRIENDLY, 24000, false);
            c.calm(24000);
        }
        return all.size();
    }

    /** Whether another town has a colony or a claim on the planet the pilot is at. */
    static boolean otherTownHere(ServerPlayer p) {
        var here = Planets.entryAt(p.level());
        if (here.isEmpty()) return false;
        UUID mine = Voyage.town(p).map(Town::id).orElse(null);
        for (dev.primordia.core.voyage.Outpost o : Voyage.Data.get(p.server).allOutposts())
            if (o.planet().equals(here.get().getKey()) && !o.town().equals(mine)) return true;
        var claims = dev.primordia.neoforge.claim.Claims.map(p.server).snapshot().getOrDefault(p.level().dimension().location().toString(), Map.of());
        for (var c : claims.values()) {
            boolean players = c.kind().equals(dev.primordia.core.claim.Claimant.PLAYER) || c.kind().equals(dev.primordia.core.claim.Claimant.TEAM)
                    || c.kind().equals(dev.primordia.core.claim.Claimant.SETTLEMENT);
            if (players && !c.id().equals(mine) && !c.id().equals(p.getUUID())) return true;
        }
        return false;
    }

    /**
     * Bard, Spore's Soothing Song: every empire with a star near the pilot's, that knows the town, thinks better of it for a
     * while (the {@code song} deed, which fades in days). Ours beside it: every monster, wild creature and Corsair near
     * stops fighting.
     */
    private static boolean calmAll(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        int heard = song(p);
        int n = calmNear(p, level, ship, Philosophy.SONG_SECONDS);
        if (n == 0 && heard == 0) return refuse(p, "voyage.power.nobody");
        if (heard > 0) did(p, "voyage.power.song", heard);
        return n == 0 || did(p, "voyage.power.bard", n, Philosophy.SONG_SECONDS);
    }

    /** The empires that hear a Bard's song: those the town knows with a star near the pilot's. Returns how many. */
    private static int song(ServerPlayer p) {
        Town town = Voyage.town(p).orElse(null);
        if (town == null) return 0;
        Star at = Galaxies.at(p);
        var g = Galaxies.galaxy(p.server);
        java.util.Set<String> near = new java.util.TreeSet<>();
        for (var e : EmpireRealms.holders(p.server).entrySet())
            if (!e.getValue().startsWith(dev.primordia.core.galaxy.EmpireLand.TOWN) && g.star(e.getKey()).map(s -> s.distance(at) <= Philosophy.SONG_RANGE).orElse(false)) near.add(e.getValue());
        near.retainAll(EmpireRealms.knownTo(p));
        for (String id : near) Standing.feel(p.server, town.id(), id, dev.primordia.core.voyage.EmpireDeeds.SONG, 1, p);
        return near.size();
    }

    /** Spore's broken code: every empire that knows the town hears of it. */
    private static void codeBroken(ServerPlayer p) {
        Voyage.town(p).ifPresent(t -> {
            for (String id : EmpireRealms.knownTo(p)) Standing.feel(p.server, t.id(), id, dev.primordia.core.voyage.EmpireDeeds.CODE_BROKEN, 1, p);
        });
    }

    /**
     * Scholar, Spore's Scientist (Gravitation Wave): every empire building near the ship on this planet is levelled, and
     * the code is broken. Only an empire's own pavilion goes: the blocks it was built of, its Trade Post and its envoy;
     * never a block a player placed, and never where another town has a colony or a claim. Its post is gone until the
     * empire sends another the next day. Where there is no empire building, ours: the stars around are charted.
     */
    private static boolean wave(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        List<String> posts = Empires.postsNear(level, ship.blockPosition(), Philosophy.WAVE_RANGE);
        if (posts.isEmpty()) return chart(p, ship);
        if (otherTownHere(p)) return refuse(p, "voyage.power.another_town");
        int n = 0;
        for (String planet : posts) if (Empires.level(level, planet)) n++;
        if (n == 0) return chart(p, ship);
        level.playSound(null, ship.blockPosition(), net.minecraft.sounds.SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2f, 0.6f);
        codeBroken(p);
        return did(p, "voyage.power.wave", n);
    }

    /**
     * Zealot, Spore's Fanatical Frenzy: the empire star the ship is at turns to the town, with a call, and the code is
     * broken. Never an empire's home star or the Gloam's, never a star a town holds, and never where another town has a
     * colony at this star. Where there is no star to turn, ours: the nearest empire's war party fights for the pilot.
     */
    /** The key of a town's Frenzy rest among an empire's asks: the day it ends, put back a day for each day the town didn't play. */
    static final String FRENZY_KEY = "|frenzy";

    private static boolean frenzy(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        Town town = Voyage.town(p).orElse(null);
        Star at = Galaxies.at(p);
        String empire = town == null ? null : EmpireRealms.empireAt(p.server, at.address()).orElse(null);
        if (empire == null) return turn(p, level, ship);
        var realm = EmpireRealms.realms(p.server).get(empire);
        if (realm == null || realm.home() == at.address() || Galaxies.galaxy(p.server).gloam(at)) return refuse(p, "voyage.power.frenzy_home");
        for (Outpost o : Voyage.Data.get(p.server).allOutposts())
            if (!o.town().equals(town.id()) && EmpireRealms.starOf(p.server, o.planet()).map(s -> s.address() == at.address()).orElse(false))
                return refuse(p, "voyage.power.another_town");
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        long today = WorldClock.day(p.server);
        Long rest = d.offers.get(town.id() + FRENZY_KEY);
        if (rest != null && rest >= today) return refuse(p, "voyage.power.frenzy_rest", rest - today + 1);
        // Another town's paid progress with this empire stands: its pact's bar toward a star, or an open job at this star.
        String mine = town.id().toString();
        for (var x : d.pacts.entrySet())
            if (!x.getKey().startsWith(mine) && x.getKey().endsWith("|" + empire) && x.getValue() > 0) return refuse(p, "voyage.power.frenzy_pact");
        for (var x : d.boards.entrySet()) {
            if (x.getKey().startsWith(mine) || !x.getKey().endsWith("|" + empire)) continue;
            for (var j : x.getValue().open)
                if (EmpireRealms.starOf(p.server, j.target()).map(s -> s.address() == at.address()).orElse(false)) return refuse(p, "voyage.power.frenzy_job");
        }
        d.offers.put(town.id() + FRENZY_KEY, today + Philosophy.FRENZY_REST_DAYS);
        d.setDirty();
        EmpireRealms.give(p.server, at.address(), town.id());
        Empires.addNews(p.server, new EmpirePolitics.Event(EmpirePolitics.Kind.STAR_TAKEN, empire, dev.primordia.core.galaxy.EmpireLand.TOWN + town.id(),
                dev.primordia.core.galaxy.EmpireLand.STAR + at.address(), WorldClock.day(p.server)));
        Empires.tell(p.server, town.id(), Notify.Tone.NEWS, "voyage.power.frenzy_star", p.getName().getString(), at.name(), Empires.get(empire).map(dev.primordia.core.voyage.Empire::name).orElse("?"));
        Standing.feel(p.server, town.id(), empire, dev.primordia.core.voyage.EmpireDeeds.TOOK_STAR, 1, p);
        codeBroken(p);
        return did(p, "voyage.power.frenzy", at.name());
    }

    /**
     * Merchant, Spore's Trader (Cash Infusion): the bar of the town's pact with the empire that holds this star fills at
     * once, and the empire calls to say a star is for sale. Only the town's own pact, and the star must still be paid for.
     */
    private static boolean infuse(ServerPlayer p) {
        Town town = Voyage.town(p).orElse(null);
        String empire = town == null ? null : EmpireRealms.empireAt(p.server, Galaxies.at(p).address()).orElse(null);
        if (empire == null) return refuse(p, "voyage.power.no_pact_here");
        String name = Empires.get(empire).map(dev.primordia.core.voyage.Empire::name).orElse("?");
        return switch (EmpireDeals.fill(p.server, town.id(), empire)) {
            case NO_PACT -> refuse(p, "voyage.power.no_pact", name);
            case FULL -> refuse(p, "voyage.power.pact_full", name);
            case FILLED -> did(p, "voyage.power.merchant", name);
        };
    }

    /** Scholar: charts the stars around, without the credit or the badge that going there gives. */
    private static boolean chart(ServerPlayer p, ShipEntity ship) {
        Star at = Galaxies.at(p);
        int drive = Jumps.drive(p), n = 0;
        // The first drive never leaves its star, so it charts as far as every pilot sees.
        double range = Math.max(DriveRange.of(drive) * Philosophy.CHART_RANGE, Charting.sight(drive));
        for (Star s : Galaxies.galaxy(p.server).stars())
            if (s.role() != Star.Role.HOME && s.distance(at) <= range && Galaxies.Data.get(p.server).chart(Galaxies.team(p), s.address())) n++;
        if (n == 0) return refuse(p, "voyage.power.no_stars");
        Jumps.openChart(p); // only above the clouds
        return did(p, "voyage.power.scholar", n);
    }

    /** Conqueror, Spore's Warrior (Raider Rally): raiders of their own species drop in below the ship and fight for a minute. */
    private static boolean callRaiders(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        if (otherTownHere(p)) return refuse(p, "voyage.power.another_town");
        Genome body = Forms.genome(p).orElse(null);
        int made = 0;
        for (int i = 0; body != null && i < Philosophy.RAIDERS; i++) {
            double a = Math.PI * 2 * i / Philosophy.RAIDERS;
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BlockPos.containing(ship.getX() + Math.cos(a) * 4, 0, ship.getZ() + Math.sin(a) * 4));
            if (at.getY() <= level.getMinBuildHeight() + 1 || ship.getY() - at.getY() > LOW) continue;
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body);
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot(), 0);
            c.setPersistenceRequired();
            c.getPersistentData().putBoolean(TAG_CALLED, true);
            c.setCustomName(Notify.text("voyage.power.raider_name", p.getName().getString()));
            c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, Philosophy.RAIDER_SECONDS * 20, 0));
            put(p, c, Mood.ALLY, Philosophy.RAIDER_SECONDS * 20L, true); // before it joins, or it would look left over
            if (level.addFreshEntity(c)) made++;
            else swayed.get().remove(c.getUUID());
        }
        if (made == 0) return refuse(p, "voyage.power.too_high");
        return did(p, "voyage.power.conqueror", made, Philosophy.RAIDER_SECONDS);
    }

    /** Zealot: the nearest empire's war party fights for them. Spore's Fanatical Frenzy (a star changes hands) comes with standing that fades (brief G). */
    private static boolean turn(ServerPlayer p, ServerLevel level, ShipEntity ship) {
        if (otherTownHere(p)) return refuse(p, "voyage.power.another_town");
        var all = near(level, ship, CreatureEntity.class, Philosophy.TURN_RANGE, ShipPowers::party);
        CreatureEntity first = null;
        for (CreatureEntity c : all) if (first == null || c.distanceToSqr(ship) < first.distanceToSqr(ship)) first = c;
        if (first == null) return refuse(p, "voyage.power.no_party");
        String empire = first.getPersistentData().getString(Empires.TAG_PARTY);
        int n = 0;
        for (CreatureEntity c : all) if (c.getPersistentData().getString(Empires.TAG_PARTY).equals(empire)) {
            put(p, c, Mood.ALLY, Philosophy.TURN_SECONDS * 20L, false);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 8, 0.4, 0.3, 0.4, 0);
            n++;
        }
        return did(p, "voyage.power.zealot", n, Philosophy.TURN_SECONDS);
    }

    /** Warden, Spore's Shaman (Return Ticket): home over their own pad from any world, any height and any orbit, with everyone aboard. */
    private static boolean goHome(ServerPlayer p, ShipEntity ship) {
        String home = Jumps.homeDim(p);
        if (!Planets.dim(ship.level()).equals(home)) {
            Vec3 was = ship.position();
            ship.setPos(was.x, Math.max(was.y, PlanetRules.CHART_ALTITUDE), was.z); // the jump asks for the height
            if (Jumps.jump(p, PlanetRules.HOME)) return true;
            ship.setPos(was);
            return false;
        }
        ServerLevel level = p.serverLevel();
        boolean orbit = Galaxies.leaveOrbit(p);
        BlockPos pad = Voyage.town(p).map(Town::id).flatMap(t -> Voyage.Data.get(p.server).pad(t)).map(Voyage.Site::pos).orElse(level.getSharedSpawnPos());
        if (pad.distSqr(ship.blockPosition().atY(pad.getY())) <= (double) HOME * HOME) return orbit ? did(p, "voyage.power.warden") : refuse(p, "voyage.power.home_already");
        Vec3 at = new Vec3(pad.getX() + 0.5, Math.min(pad.getY() + PlanetRules.ARRIVE_ABOVE, level.getMaxBuildHeight() - 16), pad.getZ() + 0.5);
        // As a jump does it: everyone off, moved, and seated again once the clients have caught up.
        List<Entity> riders = new ArrayList<>(ship.getPassengers());
        ChunkPos chunk = new ChunkPos(BlockPos.containing(at));
        level.getChunkSource().addRegionTicket(Jumps.ARRIVAL, chunk, 2, chunk);
        level.getChunk(chunk.x, chunk.z);
        ship.ejectPassengers();
        ship.teleportTo(at.x, at.y, at.z);
        ship.setDeltaMovement(Vec3.ZERO);
        for (Entity e : riders) {
            if (e instanceof ServerPlayer sp) sp.teleportTo(level, at.x, at.y + 0.5, at.z, ship.getYRot(), sp.getXRot());
            else e.teleportTo(at.x, at.y + 0.5, at.z);
            e.resetFallDistance();
        }
        WorldClock.later(p.server, 3, () -> {
            if (!(level.getEntity(ship.getUUID()) instanceof ShipEntity s)) return;
            for (Entity e : riders) if (level.getEntity(e.getUUID()) == e) e.startRiding(s, true);
        });
        return did(p, "voyage.power.warden");
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    /** Forgets a town's Frenzy rest. */
    public static void forTestsForgetFrenzy(MinecraftServer server, java.util.UUID town) {
        EmpireRealms.Data.get(server).offers.remove(town + FRENZY_KEY);
    }

    /** Forgets a day's use, so a test can go again. */
    public static void forTestsRested(ServerPlayer p) {
        Deeds.Data.get(p.server).of(p.getUUID()).powerDay = -1;
    }

    /** The raiders called by this player that are still here. */
    public static List<CreatureEntity> forTestsRaiders(ServerPlayer p) {
        List<CreatureEntity> out = new ArrayList<>();
        swayed.get().forEach((id, s) -> {
            if (s.called && s.by.equals(p.getUUID()) && p.serverLevel().getEntity(id) instanceof CreatureEntity c) out.add(c);
        });
        return out;
    }

    /** Runs out every power this player has going, as time would. */
    public static void forTestsEnd(ServerPlayer p) {
        swayed.get().replaceAll((id, s) -> s.by.equals(p.getUUID()) ? new Sway(s.mood, s.by, s.dim, 0, s.called) : s);
        step(p.server);
    }

    public static void forTestsStep(MinecraftServer server) {
        step(server);
    }

    public static void forTestsForget(ServerPlayer p) {
        forTestsRaiders(p).forEach(Entity::discard);
        swayed.get().values().removeIf(s -> s.by.equals(p.getUUID()));
    }

    /** Marks a creature as one of an empire's war party. */
    public static void forTestsEnlist(CreatureEntity c, String empire) {
        c.getPersistentData().putString(Empires.TAG_PARTY, empire);
    }
}
