package dev.primordia.neoforge.voyage;

import dev.primordia.core.companion.Might;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.voyage.fight.BoardRules;
import dev.primordia.core.voyage.fight.CrewPlan;
import dev.primordia.core.voyage.fight.CrewPlan.Job;
import dev.primordia.core.voyage.fight.NpcShip;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.Rooms.Spot;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Mights;
import dev.primordia.neoforge.form.SpitGlob;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The crew of one ship that is being boarded (boarding design 5.4 and 5.5; who and where in {@link CrewPlan}). Deckhands
 * come at the boarders, bulwarks hold doorways, marksmen shoot down the rooms, the engineer starts the engines again and
 * the captain fights at the helm. The ship is won when the captain yields and lost when the engines are back.
 *
 * <p>Nobody dies: whoever is beaten sits down and is out of it. The crew exist only in the prize's rooms, are never saved
 * and are the same for any number of boarders; only the captain is tougher for each player who fights it, as every champion is.
 */
public final class PrizeCrew {
    /** On each of the crew: its job. One that loads from disk was left by a stop, and is not let in again. */
    private static final String TAG = "PrimordiaPrizeCrew";
    private static final ResourceLocation STATS = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "prize_crew");
    private static final int STEP = 5;
    /** A shut door. */
    private static final Block DOOR = Blocks.WAXED_COPPER_GRATE;
    /** Players this near a prize count in the odds. */
    private static final double PARTY_NEAR = 48;
    /** The captain kneels this long before the ship is given up. */
    private static final int KNEELS_TICKS = 60;

    /** One of the crew. Its body may be gone while nobody is aboard, and comes back as it was. */
    private static final class Hand {
        final Job job;
        /** Where it stands when nobody is near: by the helm once the captain has called. */
        Spot post;
        /** Where it was last seen, to come back there. */
        @Nullable Spot last;
        @Nullable CreatureEntity body;
        double health = 1;
        boolean yielded, fellBack, roused;
        /** Until when it only walks to {@link #to}. */
        int goingUntil;
        @Nullable Spot to;
        /** When a boarder last hurt it, and who. */
        int hurtAt = -CrewPlan.EFFECTS_COUNT_TICKS;
        @Nullable LivingEntity hurtBy;
        int nextShot, aimed = -1, gaveWay = -CrewPlan.GIVES_WAY_EVERY_TICKS;
        @Nullable LivingEntity aimedAt;

        Hand(CrewPlan.Post p) {
            job = p.job();
            post = p.at();
        }
    }

    /** A door someone is forcing. */
    private record Forcing(int door, int held, long last) {}

    private final MinecraftServer server;
    private final Boarding.Party party;
    private final ShipClass size;
    private final double grown;
    private final String empire;
    private final CrewPlan.Plan plan;
    private final List<Hand> hands = new ArrayList<>();
    /** The crew are one people: they side with each other and the captain knows its guards by it. */
    private final Owner people = Owner.settlement(UUID.randomUUID());
    private final Map<Integer, Integer> shut = new LinkedHashMap<>(); // doorway -> tick it was shut
    private final Map<UUID, Forcing> forcing = new HashMap<>();
    private boolean aboard, enginesHeld, coreHeld;
    /** The captain's phase and whether it has called, which outlive its body; how long nobody has been aboard. */
    private int captainPhase = 1, emptyFor;
    private boolean called;
    private int engine, holdEngines, holdCore, shutSoFar, steamAt = -1, noFarther = -100, knelt = -1, ticks;

    PrizeCrew(MinecraftServer server, Boarding.Party party, Voids.CorsairEntity prize) {
        this.server = server;
        this.party = party;
        size = prize.kind().shipClass;
        grown = CrewPlan.grown(NpcShip.strength(prize.step()));
        empire = !prize.empire().isEmpty() ? prize.empire() : prize.design().name().equals(dev.primordia.core.voyage.ship.Yards.GLOAM_RAIDER) ? "gloam" : "";
        plan = CrewPlan.of(Interiors.shellOf(party.design), size);
        for (CrewPlan.Post p : plan.posts()) hands.add(new Hand(p));
    }

    static void register() {
        WorldClock.every(STEP, server -> {
            for (Boarding.Party b : Boarding.all()) if (b.crew != null && !b.over()) b.crew.tick();
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (e.loadedFromDisk() && !e.getLevel().isClientSide() && is(e.getEntity())) e.setCanceled(true);
        });
        // Only the boarders hurt the crew, nobody hurts one who has yielded, and the captain only from its own bridge.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (LivingIncomingDamageEvent e) -> {
            if (!is(e.getEntity())) return;
            PrizeCrew crew = of(e.getEntity());
            if (crew == null || !crew.mayHurt(e.getEntity(), e.getSource().getEntity(), e.getSource().getEntity() == null && e.getSource().getDirectEntity() == null)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre e) -> {
            if (is(e.getEntity()) && of(e.getEntity()) instanceof PrizeCrew crew) e.setNewDamage(crew.takes(e.getEntity(), e.getNewDamage()));
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (LivingDeathEvent e) -> {
            if (!is(e.getEntity())) return;
            e.setCanceled(true);
            e.getEntity().setHealth(1);
            if (of(e.getEntity()) instanceof PrizeCrew crew) crew.hand(e.getEntity()).ifPresent(crew::yields);
        });
        // They can't be befriended, talked to or carried off.
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (is(e.getTarget())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteractSpecific e) -> {
            if (is(e.getTarget())) e.setCanceled(true);
        });
        // A knock into a wall staggers, in these rooms alone.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent e) -> {
            if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide || !close(c) || c.champion().on()) return;
            Vec3 way = new Vec3(-e.getRatioX(), 0, -e.getRatioZ());
            if (way.lengthSqr() < 1e-6) return;
            boolean wall = !c.level().noBlockCollision(c, c.getBoundingBox().move(way.normalize().scale(dev.primordia.core.companion.CloseRules.WALL_REACH)).deflate(0.1));
            long now = c.level().getGameTime(), last = c.getPersistentData().contains(WALLED) ? c.getPersistentData().getLong(WALLED) : Long.MIN_VALUE / 2;
            if (!dev.primordia.core.companion.CloseRules.staggers(true, e.getStrength(), wall, now - last)) return;
            c.getPersistentData().putLong(WALLED, now);
            c.stunned(dev.primordia.core.companion.CloseRules.WALL_STAGGER_TICKS);
            c.level().playSound(null, c.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 0.8f, 0.6f);
        });
    }

    private static final String WALLED = "PrimordiaWalledAt";

    /** Whether a creature is one of a prize's crew. */
    public static boolean is(Entity e) {
        return e instanceof CreatureEntity c && c.getPersistentData().contains(TAG);
    }

    /** Whether someone fights in the rooms of a ship that is boarded, where the rules for close quarters hold. */
    public static boolean close(Entity e) {
        return of(e) != null;
    }

    @Nullable
    private static PrizeCrew of(Entity e) {
        Boarding.Party b = Interiors.is(e.level()) ? Boarding.of(Interiors.plotOf(e)) : null;
        return b == null ? null : b.crew;
    }

    private Optional<Hand> hand(Entity e) {
        return hands.stream().filter(h -> h.body == e).findFirst();
    }

    /** What a prize's captain fights for: the middle of its bridge, and whether it is one of the biggest ships'. */
    public record Bridge(BlockPos middle, boolean big) {}

    /** The bridge of a prize's captain who hasn't yielded, for the rules of champions. */
    public static Optional<Bridge> captain(CreatureEntity c) {
        if (!Job.CAPTAIN.id().equals(c.getPersistentData().getString(TAG)) || c.hasYielded()) return Optional.empty();
        PrizeCrew crew = of(c);
        return crew == null || crew.plan.helm() == null ? Optional.empty() : Optional.of(new Bridge(crew.place(crew.plan.helm()), crew.size == ShipClass.C));
    }

    /** The captain of a small ship is at half health: all of its crew still on their feet come to it. */
    public static void rally(CreatureEntity captain) {
        PrizeCrew crew = of(captain);
        if (crew == null || crew.called) return;
        crew.called = true;
        dev.primordia.neoforge.voice.Voices.say(captain, dev.primordia.core.voice.Voice.Utterance.CALL);
        boolean any = false;
        List<Spot> by = new ArrayList<>(crew.plan.around(crew.plan.helm(), crew.hands.size()));
        for (Hand h : crew.hands) {
            if (!h.job.fights() || h.job == Job.CAPTAIN || h.yielded || by.isEmpty()) continue;
            Spot from = h.body == null || h.body.isRemoved() ? h.post : crew.nearestFloor(h.body);
            if (!crew.plan.walks(from, by.getFirst())) continue; // the crew climb no ladder
            h.post = h.to = by.removeFirst();
            h.goingUntil = crew.ticks + CrewPlan.RALLY_RUN_TICKS;
            h.roused = any = true;
            if (h.body != null) h.body.restrictTo(crew.place(h.post), 3);
        }
        if (any) crew.tell(Notify.Tone.DANGER, "voyage.crew.rally");
    }

    // ---- who they are --------------------------------------------------------------------------------------------

    /** Whether the crew are aboard yet. */
    boolean mustered() {
        return aboard;
    }

    /** The first boarder is in: the crew are at their places. */
    void muster() {
        if (aboard) return;
        aboard = true;
        for (Hand h : hands) embody(h);
        tell(Notify.Tone.DANGER, engineer().isPresent() ? "voyage.crew.meets" : "voyage.crew.meets_plain", CrewPlan.engineSeconds(size));
    }

    private Optional<Hand> engineer() {
        return hands.stream().filter(h -> h.job == Job.ENGINEER && !h.yielded).findFirst();
    }

    private BlockPos place(Spot s) {
        return Interiors.place(party.plot, s);
    }

    /** Puts one of the crew at its place, with the health it had. */
    private void embody(Hand h) {
        ServerLevel level = Interiors.level(server);
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return;
        BlockPos at = place(h.last != null ? h.last : h.post);
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
        c.setGenome(body(h));
        c.setPersistenceRequired();
        c.getPersistentData().putString(TAG, h.job.id());
        c.setGroupOwner(people);
        fit(c, h.job == Job.CAPTAIN);
        set(c, Attributes.MAX_HEALTH, CrewPlan.health(h.job, size) * grown);
        set(c, Attributes.ARMOR, CrewPlan.armour(h.job, size));
        set(c, Attributes.ATTACK_DAMAGE, CrewPlan.attack(h.job, size) * grown);
        set(c, Attributes.MOVEMENT_SPEED, h.job == Job.ENGINEER ? 0.28 : 0.25);
        if (h.job == Job.BULWARK || h.job == Job.HONOUR) set(c, Attributes.KNOCKBACK_RESISTANCE, 0.8);
        c.setHealth((float) Math.max(1, c.getMaxHealth() * h.health));
        // In a doorway it stands between the two blocks of it.
        search:
        for (double dx : new double[]{0, 0.5, -0.5}) for (double dz : new double[]{0, 0.5, -0.5})
            if (level.noBlockCollision(c, c.getBoundingBox().move(dx, 0, dz))) {
                c.setPos(c.getX() + dx, c.getY(), c.getZ() + dz);
                break search;
            }
        c.setCustomName(Notify.text("voyage.crew." + h.job.id()));
        c.restrictTo(place(h.post), h.job == Job.CAPTAIN ? CrewPlan.BRIDGE : 3);
        if (h.job == Job.CAPTAIN) c.phase().carryOn(captainPhase, called);
        if (level.addFreshEntity(c)) h.body = c;
    }

    /** The owners' own people; Corsairs are whoever took to it, a few kinds in every world. */
    private Genome body(Hand h) {
        ServerLevel level = Interiors.level(server);
        String of = Empires.get(empire).map(e -> e.body()).orElse("");
        if (!of.isEmpty()) return ApexDesigns.load(level, ResourceLocation.parse(of));
        List<net.minecraft.resources.ResourceKey<Biome>> homes = List.of(Biomes.SAVANNA, Biomes.TAIGA, Biomes.BADLANDS);
        var home = homes.get(hands.indexOf(h) % homes.size());
        return WildSpawns.designFor(server.overworld(), home.location().toString(), server.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(home), 0);
    }

    /** Makes a body that goes through a doorway aboard, and one big enough to be met. */
    private static void fit(CreatureEntity c, boolean captain) {
        double w = captain ? BoardRules.DOOR_WIDE - 0.2 : 1.4, high = captain ? BoardRules.DOOR_HIGH - 0.3 : 2.4, low = captain ? 1.7 : 1.0;
        double by = Math.min(1, Math.min(w / c.getBbWidth(), high / c.getBbHeight()));
        if (c.getBbHeight() * by < low) by = Math.min(low / c.getBbHeight(), w / c.getBbWidth());
        var scale = c.getAttribute(Attributes.SCALE);
        if (scale != null && Math.abs(by - 1) > 0.01) scale.addOrReplacePermanentModifier(new AttributeModifier(STATS, by - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        c.refreshDimensions();
    }

    /** One of its numbers, whatever its parts give it. */
    private static void set(CreatureEntity c, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, double to) {
        var a = c.getAttribute(what);
        if (a == null) return;
        a.removeModifier(STATS);
        a.addPermanentModifier(new AttributeModifier(STATS, to - a.getValue(), AttributeModifier.Operation.ADD_VALUE));
    }

    // ---- being beaten --------------------------------------------------------------------------------------------

    /** Whether someone counts as one of the boarders: a player, or what is theirs. */
    private static boolean boards(@Nullable Entity by) {
        return by instanceof Player || by instanceof OwnableEntity o && o.getOwnerUUID() != null;
    }

    /** @param lingers whether it is fire, poison or the like, with nobody behind it: it counts for a while after a boarder's blow */
    private boolean mayHurt(LivingEntity crew, @Nullable Entity by, boolean lingers) {
        Hand h = hand(crew).orElse(null);
        if (h == null || h.yielded) return false;
        if (lingers) return ticks - h.hurtAt < CrewPlan.EFFECTS_COUNT_TICKS;
        if (!boards(by)) return false;
        if (h.job != Job.CAPTAIN || inFight(h.body, by)) {
            h.hurtAt = ticks;
            h.hurtBy = by instanceof LivingEntity l ? l : null;
            return true;
        }
        if (by instanceof ServerPlayer p && ticks - noFarther >= 60) {
            noFarther = ticks;
            Notify.bar(p, Notify.Tone.NOTE, "voyage.crew.captain_far");
        }
        return false;
    }

    /** Whether someone can hurt the captain from here: on its bridge, and once it fights as far as a champion's fight goes. */
    private boolean inFight(CreatureEntity captain, Entity by) {
        if (!captain.champion().on()) return onBridge(by);
        BlockPos at = place(plan.helm());
        return Math.abs(by.getY() - at.getY()) < Rooms.UP - 1
                && !dev.primordia.core.companion.ArenaRules.outside(by.getX() - at.getX() - 0.5, by.getZ() - at.getZ() - 0.5, CrewPlan.BRIDGE);
    }

    private boolean onBridge(Entity e) {
        BlockPos at = place(plan.helm());
        double dx = e.getX() - at.getX() - 0.5, dz = e.getZ() - at.getZ() - 0.5;
        return dx * dx + dz * dz <= CrewPlan.BRIDGE * CrewPlan.BRIDGE && Math.abs(e.getY() - at.getY()) < Rooms.UP - 1;
    }

    /** What of a blow one of them takes: it yields with the last of it. */
    private float takes(LivingEntity e, float amount) {
        Hand h = hand(e).orElse(null);
        if (h == null) return amount;
        float floor = h.job == Job.CAPTAIN ? (float) (e.getMaxHealth() * CrewPlan.CAPTAIN_YIELDS) : 1;
        if (e.getHealth() - amount > floor) return amount;
        yields(h);
        return Math.max(0, e.getHealth() - floor);
    }

    /** It sits down and is out of the fight. */
    private void yields(Hand h) {
        if (h.yielded) return;
        h.yielded = true;
        if (h.body != null) {
            h.body.yieldFight();
            for (CreatureEntity c : h.body.level().getEntitiesOfClass(CreatureEntity.class, h.body.getBoundingBox().inflate(24), c -> c.getTarget() == h.body)) c.setTarget(null);
        }
        if (h.job == Job.ENGINEER) tell(Notify.Tone.NEWS, "voyage.crew.engineer_out");
        if (h.job != Job.CAPTAIN) return;
        knelt = ticks;
        party.won = true;
        for (ServerPlayer p : Boarding.aboard(server, party)) party.sharers.add(p.getUUID());
        for (Hand o : hands) yields(o);
        for (ServerPlayer p : Boarding.aboard(server, party)) Notify.chat(p, Notify.Tone.NEWS, "voyage.crew.captain_yields", h.body == null ? "" : h.body.getDisplayName());
    }

    // ---- the clock -----------------------------------------------------------------------------------------------

    private void tell(Notify.Tone tone, String key, Object... args) {
        for (ServerPlayer p : Boarding.aboard(server, party)) Notify.chat(p, tone, key, args);
    }

    private void tick() {
        if (!aboard) return;
        ticks += STEP;
        if (knelt >= 0) {
            if (ticks - knelt >= KNEELS_TICKS) Boarding.end(server, party, false);
            return;
        }
        ServerLevel level = Interiors.level(server);
        List<ServerPlayer> players = Boarding.aboard(server, party).stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
        List<LivingEntity> boarders = new ArrayList<>(players);
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, Interiors.bounds(party.plot), c -> c.isAlive() && !c.isDowned() && c.getOwnerUUID() != null)) boarders.add(c);
        emptyFor = players.isEmpty() ? emptyFor + STEP : 0;
        if (emptyFor >= CrewPlan.CAPTAIN_WHOLE_TICKS) wholeAgain();
        for (Hand h : hands) {
            if (h.yielded) continue;
            if (h.body == null || h.body.isRemoved()) { // nobody was aboard for a while, and the rooms were put away
                if (players.isEmpty()) continue;
                embody(h);
                if (h.body == null) continue;
            }
            if (h.body.isDowned()) { // a stunning blow
                h.body.getUp(1);
                yields(h);
                continue;
            }
            h.health = h.body.getHealth() / h.body.getMaxHealth();
            if (h.job == Job.CAPTAIN && h.body.champion().on()) captainPhase = h.body.phase().now();
            Spot here = nearestFloor(h.body);
            if (h.last == null || !h.last.equals(here)) h.last = here;
            act(h, level, boarders);
        }
        if (!players.isEmpty() && engineTurns(boarders)) return;
        hold(level, players);
        steam(level, boarders);
    }

    /** Nobody has been aboard for as long as a champion's fight lasts by itself: the captain is as it was at the start, whether its body stayed or not. */
    private void wholeAgain() {
        captainPhase = 1;
        for (Hand h : hands) {
            if (h.job != Job.CAPTAIN || h.yielded) continue;
            h.health = 1;
            h.last = null;
            if (h.body == null || h.body.isRemoved()) continue;
            h.body.champion().over();
            h.body.setHealth(h.body.getMaxHealth());
        }
    }

    private Spot spot(Entity e) {
        Rooms.Corner c = Rooms.corner(party.plot);
        return new Spot(e.getBlockX() - c.x(), e.getBlockY() - c.y(), e.getBlockZ() - c.z());
    }

    private static double flat(Entity e, BlockPos to) {
        return Math.abs(e.getY() - to.getY()) >= Rooms.UP - 1 ? 99 : Math.hypot(e.getX() - to.getX() - 0.5, e.getZ() - to.getZ() - 0.5);
    }

    private static boolean onDeck(Entity a, Entity b) {
        return Math.abs(a.getY() - b.getY()) < Rooms.UP - 1;
    }

    private static void walk(CreatureEntity c, BlockPos to, double speed) {
        c.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, speed);
    }

    private static boolean fair(LivingEntity e) {
        return !(e instanceof Player p && p.isCreative());
    }

    private void act(Hand h, ServerLevel level, List<LivingEntity> boarders) {
        CreatureEntity c = h.body;
        LivingEntity near = boarders.stream().filter(e -> fair(e) && onDeck(e, c)).min(Comparator.comparingDouble(c::distanceTo)).orElse(null);
        boolean sees = near != null && near.distanceTo(c) <= CrewPlan.SHOT_RANGE + 4 && c.hasLineOfSight(near);
        if (sees || h.health < 1) h.roused = true;
        // They hear those beside them fight.
        if (!h.roused && hands.stream().anyMatch(o -> o != h && o.roused && !o.yielded && o.body != null && onDeck(o.body, c) && o.body.distanceTo(c) <= CrewPlan.HEARS / 2)) h.roused = true;
        if (ticks < h.goingUntil && h.to != null) {
            c.setTarget(null);
            if (flat(c, place(h.to)) > 1.5) walk(c, place(h.to), 1.35);
            else h.goingUntil = 0;
            if (h.job == Job.ENGINEER) shutBehind(level, c, boarders);
            return;
        }
        if (h.job != Job.CAPTAIN && h.job != Job.ENGINEER && h.job != Job.MARKSMAN && answers(h, near, boarders)) return;
        switch (h.job) {
            case DECKHAND -> {
                if (!h.fellBack && h.health <= CrewPlan.FALLS_BACK) {
                    h.fellBack = true;
                    go(h, boarders, 80);
                    return;
                }
                hunt(h, near, h.roused ? CrewPlan.HEARS : 0);
            }
            case BULWARK -> hold(h, near, 3);
            case HONOUR -> hold(h, near, h.roused && near != null && onBridge(near) ? CrewPlan.BRIDGE : 3);
            case MARKSMAN -> shoot(h, near, sees, boarders);
            case ENGINEER -> work(h, near, sees, boarders, level);
            case CAPTAIN -> {
                if (c.champion().on()) return; // its own mind takes over
                hunt(h, near != null && onBridge(near) && sees ? near : null, CrewPlan.BRIDGE + 1);
            }
        }
    }

    /** Shot at from out of its reach, it goes for whoever did it; if it can't walk there, it steps out of the way. Whether it does. */
    private boolean answers(Hand h, @Nullable LivingEntity near, List<LivingEntity> boarders) {
        LivingEntity by = h.hurtBy;
        if (by == null || ticks - h.hurtAt >= CrewPlan.ANSWERS_TICKS || !by.isAlive() || by.isRemoved() || !fair(by)) return false;
        if (near != null && near.distanceTo(h.body) <= 3) return false; // someone is on it already
        if (!plan.walks(nearestFloor(h.body), nearestFloor(by))) {
            h.hurtBy = null;
            go(h, boarders, CrewPlan.ANSWERS_TICKS);
            return true;
        }
        h.body.clearRestriction();
        h.body.setTarget(by);
        return true;
    }

    private void go(Hand h, List<LivingEntity> boarders, int ticksLong) {
        h.to = plan.back(nearestFloor(h.body), boarders.stream().map(this::spot).toList());
        h.goingUntil = ticks + ticksLong;
        h.body.setTarget(null);
        walk(h.body, place(h.to), 1.35);
    }

    private Spot nearestFloor(Entity e) {
        Spot s = spot(e);
        if (plan.steps().containsKey(s)) return s;
        return plan.steps().keySet().stream().min(Comparator.comparingDouble(o -> Math.pow(o.x() - s.x(), 2) + 4 * Math.pow(o.y() - s.y(), 2) + Math.pow(o.z() - s.z(), 2))).orElse(s);
    }

    /** Goes for whoever is near, else stands at its place. */
    private void hunt(Hand h, @Nullable LivingEntity near, double within) {
        CreatureEntity c = h.body;
        if (near != null && near.distanceTo(c) <= within) {
            c.clearRestriction();
            if (c.getTarget() == null || !c.getTarget().isAlive() || c.getTarget() != near && c.distanceTo(c.getTarget()) > c.distanceTo(near) + 2) c.setTarget(near);
            return;
        }
        toPost(h, 1.5);
    }

    private void toPost(Hand h, double far) {
        CreatureEntity c = h.body;
        c.setTarget(null);
        if (flat(c, place(h.post)) > far) walk(c, place(h.post), 1);
    }

    /** Strikes at whoever comes within reach of its place, and leaves it for nobody. */
    private void hold(Hand h, @Nullable LivingEntity near, double within) {
        if (near != null && flat(near, place(h.post)) <= within && flat(h.body, place(h.post)) <= within) hunt(h, near, within * 2);
        else toPost(h, 0.7);
    }

    private void shoot(Hand h, @Nullable LivingEntity near, boolean sees, List<LivingEntity> boarders) {
        CreatureEntity c = h.body;
        if (sees && near.distanceTo(c) <= CrewPlan.GIVES_WAY && ticks - h.gaveWay >= CrewPlan.GIVES_WAY_EVERY_TICKS) {
            h.gaveWay = ticks;
            h.aimed = -1;
            go(h, boarders, 50);
            return;
        }
        if (h.aimed >= 0) {
            LivingEntity t = h.aimedAt;
            if (t == null || !t.isAlive() || !c.hasLineOfSight(t)) h.aimed = -1;
            else {
                c.getLookControl().setLookAt(t, 60, 60);
                if (ticks - h.aimed < CrewPlan.SHOT_AIM_TICKS) return;
                h.aimed = -1;
                SpitGlob.launchAt(c, t, Shot.QUILLS, c.getAttributeValue(Attributes.ATTACK_DAMAGE));
            }
            h.nextShot = ticks + CrewPlan.SHOT_EVERY_TICKS;
            return;
        }
        if (sees && near.distanceTo(c) <= 2.5) { // cornered
            hunt(h, near, 3);
            return;
        }
        if (!sees && ticks - h.gaveWay < CrewPlan.GIVES_WAY_EVERY_TICKS) c.setTarget(null); // it stays where it gave way to
        else if (!sees) toPost(h, 1.5);
        else c.setTarget(null);
        if (!sees || ticks < h.nextShot || near.distanceTo(c) > CrewPlan.shotRange(coreHeld)) return;
        c.getNavigation().stop();
        h.aimed = ticks;
        h.aimedAt = near;
        c.playSound(SoundEvents.CROSSBOW_LOADING_END.value(), 1, 0.8f);
        ((ServerLevel) c.level()).sendParticles(ParticleTypes.CRIT, c.getX(), c.getEyeY(), c.getZ(), 8, 0.2, 0.2, 0.2, 0.05);
    }

    // ---- the engineer --------------------------------------------------------------------------------------------

    private void work(Hand h, @Nullable LivingEntity near, boolean sees, List<LivingEntity> boarders, ServerLevel level) {
        CreatureEntity c = h.body;
        c.setTarget(null);
        if (sees && near.distanceTo(c) <= CrewPlan.ENGINEER_RUNS) {
            go(h, boarders, 100);
            return;
        }
        if (enginesHeld || plan.engines() == null) return;
        BlockPos at = place(plan.engines());
        if (flat(c, at) <= 2) {
            if (ticks % 40 == 0) level.playSound(null, at, SoundEvents.SMITHING_TABLE_USE, SoundSource.HOSTILE, 0.8f, 0.8f);
            return;
        }
        if (boarders.stream().anyMatch(e -> flat(e, at) < CrewPlan.ENGINEER_RETURNS)) return;
        for (int door : List.copyOf(shut.keySet())) open(level, door); // it opens what it shut, on its way back
        walk(c, at, 1);
    }

    /** Shuts a doorway between it and those after it, with nobody in it. */
    private void shutBehind(ServerLevel level, CreatureEntity c, List<LivingEntity> boarders) {
        if (shutSoFar >= CrewPlan.DOORS || coreHeld || boarders.isEmpty()) return;
        for (int i = 0; i < plan.doorways().size(); i++) {
            if (shut.containsKey(i)) continue;
            AABB box = box(plan.doorways().get(i));
            Vec3 mid = box.getCenter();
            double own = c.position().distanceTo(mid);
            if (own > 4 || Math.abs(mid.y - c.getY()) > 3 || boarders.stream().anyMatch(e -> e.position().distanceTo(mid) < own + 0.5)) continue;
            if (!shut(level, i)) continue;
            shutSoFar++;
            tell(Notify.Tone.NOTE, "voyage.crew.door_shut");
            return;
        }
    }

    /** Shuts one doorway, unless anyone is in it. Whether it is shut. */
    private boolean shut(ServerLevel level, int door) {
        AABB box = box(plan.doorways().get(door));
        AABB room = box.inflate(0.3);
        // The boarders are asked for by themselves too: just after they come in, their part of the rooms may not tell of them yet.
        if (Boarding.aboard(server, party).stream().anyMatch(p -> room.intersects(p.getBoundingBox()))) return false;
        if (!level.getEntitiesOfClass(LivingEntity.class, room, LivingEntity::isAlive).isEmpty()) return false;
        for (Spot s : plan.doorways().get(door).spots()) level.setBlock(place(s), DOOR.defaultBlockState(), Block.UPDATE_ALL);
        shut.put(door, ticks);
        level.playSound(null, BlockPos.containing(box.getCenter()), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 1.2f, 0.6f);
        return true;
    }

    private AABB box(CrewPlan.Doorway d) {
        AABB out = null;
        for (Spot s : d.spots()) out = out == null ? new AABB(place(s)) : out.minmax(new AABB(place(s)));
        return out;
    }

    private void open(ServerLevel level, int door) {
        if (shut.remove(door) == null) return;
        for (Spot s : plan.doorways().get(door).spots()) if (level.getBlockState(place(s)).is(DOOR)) level.setBlock(place(s), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.playSound(null, place(plan.doorways().get(door).spots().getFirst()), SoundEvents.IRON_DOOR_OPEN, SoundSource.HOSTILE, 1.2f, 0.7f);
    }

    /** A boarder uses a shut door: held long enough, it opens. Whether it was one. */
    static boolean force(ServerPlayer p, BlockPos at) {
        PrizeCrew crew = of(p);
        if (crew == null || !p.level().getBlockState(at).is(DOOR)) return false;
        for (int door : List.copyOf(crew.shut.keySet())) {
            if (crew.plan.doorways().get(door).spots().stream().noneMatch(s -> crew.place(s).equals(at))) continue;
            long now = p.serverLevel().getGameTime();
            Forcing f = crew.forcing.get(p.getUUID());
            int held = f != null && f.door == door ? BoardRules.held(f.held, f.last, now) : 0, need = CrewPlan.HOLD_SECONDS * 20;
            crew.forcing.put(p.getUUID(), new Forcing(door, held, now));
            if (held >= need) crew.open(p.serverLevel(), door);
            else Notify.bar(p, Notify.Tone.NOTE, "voyage.crew.forcing", held * 100 / need);
            return true;
        }
        return false;
    }

    /** The engineer at work: whether the engines are back and the boarding over. */
    private boolean engineTurns(List<LivingEntity> boarders) {
        Hand h = engineer().orElse(null);
        if (h == null || enginesHeld || plan.engines() == null) return false;
        BlockPos at = place(plan.engines());
        if (h.body == null || h.body.isRemoved() || ticks < h.goingUntil || flat(h.body, at) > 2) return false; // only someone at the engines mends them
        if (boarders.stream().anyMatch(e -> fair(e) && onDeck(e, h.body) && e.distanceTo(h.body) <= CrewPlan.ENGINEER_RUNS && h.body.hasLineOfSight(e))) return false; // cornered
        if (boarders.stream().anyMatch(e -> flat(e, at) <= CrewPlan.HOLD_REACH)) return false;
        engine += STEP;
        int all = CrewPlan.engineSeconds(size) * 20, left = all - engine;
        if (left == 30 * 20 || left == 10 * 20) tell(Notify.Tone.DANGER, "voyage.crew.engines_soon", left / 20);
        if (left > 0) return false;
        tell(Notify.Tone.DANGER, "voyage.crew.engines_back");
        Interiors.level(server).playSound(null, at, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 2, 0.6f);
        Boarding.end(server, party, true);
        return true;
    }

    /** Boarders by the engines or the Core with none of the crew near hold it, after a while. */
    private void hold(ServerLevel level, List<ServerPlayer> players) {
        if (!enginesHeld && plan.engines() != null && engineer().isPresent()) {
            holdEngines = held(players, plan.engines(), holdEngines, "voyage.crew.holding_engines");
            if (holdEngines >= CrewPlan.HOLD_SECONDS * 20) {
                enginesHeld = true;
                tell(Notify.Tone.NEWS, "voyage.crew.engines_held");
            }
        }
        if (!coreHeld && plan.core() != null) {
            holdCore = held(players, plan.core(), holdCore, "voyage.crew.holding_core");
            if (holdCore >= CrewPlan.HOLD_SECONDS * 20) {
                coreHeld = true;
                for (int door : List.copyOf(shut.keySet())) open(level, door);
                level.playSound(null, place(plan.core()), SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.2f, 0.7f);
                tell(Notify.Tone.NEWS, "voyage.crew.core_held");
            }
        }
    }

    private int held(List<ServerPlayer> players, Spot what, int so, String key) {
        BlockPos at = place(what);
        List<ServerPlayer> by = players.stream().filter(p -> flat(p, at) <= CrewPlan.HOLD_REACH).toList();
        if (by.isEmpty() || hands.stream().anyMatch(h -> !h.yielded && h.body != null && !h.body.isRemoved() && flat(h.body, at) <= CrewPlan.CREW_STOPS && by.stream().anyMatch(p -> p.hasLineOfSight(h.body)))) return 0;
        if (so % 20 == 0) for (ServerPlayer p : by) Notify.bar(p, Notify.Tone.NOTE, key, so * 100 / (CrewPlan.HOLD_SECONDS * 20));
        return so + STEP;
    }

    /** Once, as someone comes into the engine room: a line of the floor glows, and then a pipe bursts along it. */
    private void steam(ServerLevel level, List<LivingEntity> boarders) {
        if (plan.steam().isEmpty() || steamAt >= 0 && ticks - steamAt > CrewPlan.STEAM_WARNS_TICKS) return;
        BlockPos at = place(plan.engines());
        if (steamAt < 0) {
            if (boarders.stream().noneMatch(e -> e instanceof Player && flat(e, at) <= CrewPlan.HOLD_REACH + 1)) return;
            steamAt = ticks;
            level.playSound(null, place(plan.steam().getFirst()), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.2f, 0.5f);
        }
        boolean bursts = ticks - steamAt >= CrewPlan.STEAM_WARNS_TICKS;
        for (Spot s : plan.steam()) {
            BlockPos p = place(s);
            if (!bursts) level.sendParticles(new DustParticleOptions(DustParticleOptions.REDSTONE_PARTICLE_COLOR, 1.4f), p.getX() + 0.5, p.getY() + 0.1, p.getZ() + 0.5, 6, 0.3, 0.02, 0.3, 0);
            else level.sendParticles(ParticleTypes.CLOUD, p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5, 12, 0.3, 0.8, 0.3, 0.02);
        }
        if (!bursts) return;
        steamAt = ticks - CrewPlan.STEAM_WARNS_TICKS - 1;
        level.playSound(null, place(plan.steam().getFirst()), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.6f, 0.9f);
        for (LivingEntity e : boarders) if (plan.steam().stream().anyMatch(s -> new AABB(place(s)).inflate(0, 1, 0).intersects(e.getBoundingBox()))) e.hurt(level.damageSources().hotFloor(), CrewPlan.STEAM_HURTS);
    }

    // ---- before the fight ----------------------------------------------------------------------------------------

    /** Tells whoever starts to force a prize open who is aboard, and how the party that is there now stands against its captain. */
    static void hint(ServerPlayer p, Voids.CorsairEntity prize) {
        ShipClass c = prize.kind().shipClass;
        double grown = CrewPlan.grown(NpcShip.strength(prize.step())), yours = 0;
        for (ServerPlayer o : p.serverLevel().players())
            if (o.isAlive() && !o.isSpectator() && o.distanceTo(prize) <= PARTY_NEAR && Voids.CorsairEntity.team(o).equals(Voids.CorsairEntity.team(p))) yours += Mights.side(o);
        double theirs = Might.of(CrewPlan.health(Job.CAPTAIN, c) * grown, CrewPlan.attack(Job.CAPTAIN, c) * grown, CrewPlan.armour(Job.CAPTAIN, c), 0, 0.25, 1, Set.of());
        Notify.chat(p, Notify.Tone.NEWS, "voyage.crew.hint", CrewPlan.crew(c).size() - 1, net.minecraft.network.chat.Component.translatable("primordia.look.odds." + Might.odds(yours, theirs).id()));
    }

    // ---- for tests -----------------------------------------------------------------------------------------------

    @Nullable
    private static PrizeCrew at(int plot) {
        Boarding.Party b = Boarding.of(plot);
        return b == null ? null : b.crew;
    }

    /** The bodies of a prize's crew who have a job, still fighting or not. */
    public static List<CreatureEntity> forTestsCrew(int plot, @Nullable Job job) {
        PrizeCrew c = at(plot);
        return c == null ? List.of() : c.hands.stream().filter(h -> h.body != null && (job == null || h.job == job)).map(h -> h.body).toList();
    }

    public static CrewPlan.Plan forTestsPlan(int plot) {
        return at(plot).plan;
    }

    public static BlockPos forTestsPlace(int plot, Spot s) {
        return Interiors.place(plot, s);
    }

    /** So many ticks of its clock at once. */
    public static void forTestsTicks(int plot, int n) {
        for (int i = 0; i < n && at(plot) instanceof PrizeCrew c && !c.party.over(); i += STEP) c.tick();
    }

    /** What is held and shut: engines, Core, doors. */
    public static String forTestsState(int plot) {
        PrizeCrew c = at(plot);
        return c == null ? "" : (c.enginesHeld ? "engines " : "") + (c.coreHeld ? "core " : "") + "doors " + c.shut.size() + " engine " + c.engine + " steam " + c.steamAt;
    }

    /** Shuts a doorway at once, as the engineer does. Whether it could be. */
    public static boolean forTestsShut(int plot, int door) {
        PrizeCrew c = at(plot);
        return c.shut(Interiors.level(c.server), door);
    }

    /** Where those with a job have their place now. */
    public static List<Spot> forTestsPosts(int plot, Job job) {
        return at(plot).hands.stream().filter(h -> h.job == job).map(h -> h.post).toList();
    }

    /** Which place on the floor someone stands at. */
    public static Spot forTestsSpot(int plot, Entity e) {
        return at(plot).nearestFloor(e);
    }

    public static boolean forTestsForce(ServerPlayer p, BlockPos at) {
        return force(p, at);
    }
}
