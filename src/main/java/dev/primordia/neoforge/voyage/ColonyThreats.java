package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Raids and blights at colonies, in the world ({@link Threats}). If one of the town is in the colony's star system they
 * hear of it and have five minutes to get there, or ten from home; then it is a fight round the Outpost block. If nobody can answer, the
 * colony's turrets settle it. Stopping the server calls off whatever was under way, and nothing is lost.
 */
public final class ColonyThreats {
    private ColonyThreats() {}

    static final String TAG = "PrimordiaRaider";
    /** Seconds raiders must hold the Outpost block, and how long they stay with nobody to fight or in all. */
    static final int HOLD = 20, IDLE = 30, LAST = 300;
    /** How close a teammate must come for the fight to begin, and how far one may go before it ends. */
    static final double NEAR = 80, FAR = 128;
    static final double TURRET_REACH = 40;
    static final float TURRET_HURT = 4;

    /** One threat being answered. */
    private static final class Strike {
        final Outpost colony;
        final Threats.Kind kind;
        final long until;
        /** The empire that sent the raiders, whose body they wear, or "" for the Gloam's (or a blight's beasts). */
        final String by;
        /** Null until somebody gets there. */
        List<CreatureEntity> party;
        int held, idle, seconds;

        Strike(Outpost colony, Threats.Kind kind, long until, String by) {
            this.colony = colony;
            this.kind = kind;
            this.until = until;
            this.by = by;
        }
    }

    private static final ServerScoped<Map<String, Strike>> strikes = ServerScoped.of(LinkedHashMap::new); // memory-only: a restart calls them off
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: the raiders in the world now

    static void register() {
        WorldClock.every(20, ColonyThreats::second);
        // A raider left over from a session that ended goes when its chunk loads.
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof CreatureEntity c && isRaider(c) && !ours.get().contains(c.getUUID())) e.setCanceled(true);
        });
    }

    static boolean isRaider(CreatureEntity c) {
        return c.getPersistentData().contains(TAG);
    }

    // ---- when -------------------------------------------------------------------------------------------------

    /** A dawn at a colony: perhaps something comes. */
    static void dawn(MinecraftServer server, Outpost o, long today) {
        if (o.threat() >= today || !PrimordiaConfig.RAIDS.get() || server.getWorldData().getDifficulty() == Difficulty.PEACEFUL) return;
        List<UUID> members = members(server, o);
        if (!PrimordiaConfig.COLONY_FULL_STAKES.get() && !Climates.anyOnline(server, members)) return;
        if (!Climates.awake(server, o)) return;
        Threats.today(server.overworld().getSeed(), Climates.landKey(o), today, o.founded()).ifPresent(kind -> strike(server, o, kind));
    }

    private static List<UUID> members(MinecraftServer server, Outpost o) {
        return Outposts.town(server, o).map(t -> RivalCities.members(server, t)).orElse(List.of());
    }

    static void strike(MinecraftServer server, Outpost o, Threats.Kind sent) {
        strike(server, o, sent, "");
    }

    /** As above, sent by an empire (its turn's raid, brief I2), whose raiders wear its body. */
    static void strike(MinecraftServer server, Outpost o, Threats.Kind sent, String by) {
        Threats.Kind kind = Threats.at(sent, Climates.stage(server, o.planet()));
        if (strikes.get().containsKey(Climates.landKey(o))) return;
        Voyage.Data.get(server).putOutpost(Outposts.current(server, o).struck(WorldClock.day(server)));
        List<ServerPlayer> near = members(server, o).stream().map(u -> server.getPlayerList().getPlayer(u)).filter(p -> p != null && inSystem(p, o.planet())).toList();
        if (near.isEmpty()) {
            settle(server, o, kind);
            return;
        }
        boolean away = near.stream().anyMatch(p -> Planets.at(p.level()).isPresent() || p.getVehicle() instanceof ShipEntity);
        int within = away ? Threats.ANSWER_WITHIN : Threats.ANSWER_FROM_HOME;
        strikes.get().put(Climates.landKey(o), new Strike(o, kind, WorldClock.now(server) + within, by));
        Notify.alertAll(server, members(server, o), "voyage.threat." + kind.id, Climates.name(o.planet()), o.x(), o.z(), within / 1200);
    }

    /** Whether a player is on a planet of the same star as this one, or in orbit round it. */
    static boolean inSystem(ServerPlayer p, String planetId) {
        if (Voyage.dim(p.level()).equals(Planets.get(planetId).map(dev.primordia.core.voyage.Planet::dimension).orElse(""))) return true;
        String there = PlanetId.ofDimension(planetId).map(PlanetId::star)
                .orElseGet(() -> String.valueOf(Galaxies.galaxy(p.server).role(Planets.get(planetId).orElseThrow().starRole()).address()));
        String here = PlanetId.ofDimension(Voyage.dim(p.level())).map(PlanetId::star).orElseGet(() -> String.valueOf(Galaxies.at(p).address()));
        return here.equals(there);
    }

    /** The colony's turrets. A fed Guard at a Nest of the town's in its land holds off as much as one more. */
    static int turrets(MinecraftServer server, Outpost o) {
        int towers = o.count(TownBuilding.WATCHTOWER);
        boolean watch = towers > 0 && Deeds.townHolds(server, o.town(), dev.primordia.core.voyage.StagePower.WATCHTOWERS); // the Watchtowers stage power
        return towers + (watch ? dev.primordia.core.voyage.StagePower.WATCHTOWERS_MORE : 0) + (PlanetNests.guarded(server, o) ? 1 : 0);
    }

    /** Nobody answered: the turrets hold it off, or some spice is lost. */
    private static void settle(MinecraftServer server, Outpost seen, Threats.Kind kind) {
        Outpost o = Outposts.current(server, seen);
        int lost = take(server, o);
        Notify.chatAll(server, members(server, o), lost == 0 ? Notify.Tone.NOTE : Notify.Tone.DANGER,
                "voyage.threat." + kind.id + (lost == 0 ? "_held" : "_lost"), Climates.name(o.planet()), lost);
    }

    private static int take(MinecraftServer server, Outpost o) {
        int had = Empires.stored(server, o.town(), o.key()), lost = Threats.loss(had, turrets(server, o), PrimordiaConfig.COLONY_FULL_STAKES.get());
        if (lost > 0) Empires.setStored(server, o, had - lost);
        return lost;
    }

    // ---- the fight --------------------------------------------------------------------------------------------

    private static void second(MinecraftServer server) {
        if (strikes.get().isEmpty()) return;
        for (var e : List.copyOf(strikes.get().entrySet())) if (step(server, e.getValue())) {
            strikes.get().remove(e.getKey());
            if (e.getValue().party != null) for (CreatureEntity c : e.getValue().party) {
                ours.get().remove(c.getUUID());
                if (!c.isRemoved() && c.isAlive()) c.discard();
            }
        }
    }

    /** One second of a threat. Whether it is over. */
    private static boolean step(MinecraftServer server, Strike s) {
        Outpost o = Outposts.current(server, s.colony);
        List<UUID> members = members(server, o);
        if (!Climates.anyOnline(server, members)) return true; // they all left: called off, for nothing bad happens while a whole team is away
        ServerLevel level = Outposts.level(server, o.dim());
        BlockPos core = Outposts.pos(o);
        List<ServerPlayer> near = level == null ? List.of() : level.players().stream().filter(p -> members.contains(p.getUUID()) && p.isAlive() && !p.isSpectator()
                && p.distanceToSqr(core.getCenter()) <= (s.party == null ? NEAR * NEAR : FAR * FAR)).toList();
        if (s.party == null) {
            if (!near.isEmpty() && level.isLoaded(core)) {
                s.party = muster(level, o, s.kind, s.by, near.get(0));
                if (s.party.isEmpty()) return true;
            } else if (WorldClock.now(server) >= s.until) {
                settle(server, o, s.kind);
                return true;
            }
            return false;
        }
        List<CreatureEntity> alive = s.party.stream().filter(c -> c.isAlive() && !c.isRemoved()).toList();
        if (alive.isEmpty()) {
            Notify.chatAll(server, members, Notify.Tone.NEWS, "voyage.threat.beaten", Climates.name(o.planet()));
            return true;
        }
        if (++s.seconds >= LAST || near.isEmpty() && ++s.idle >= IDLE) {
            settle(server, o, s.kind);
            return true;
        }
        if (!near.isEmpty()) s.idle = 0;
        if (s.seconds % 2 == 0) shoot(level, o, alive);
        for (CreatureEntity g : level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(core).inflate(TURRET_REACH),
                g -> dev.primordia.neoforge.nest.NestJobs.lives(g) && members.contains(g.getOwnerUUID()) && dev.primordia.neoforge.nest.NestJobs.defends(g)))
            if (g.getTarget() == null || !g.getTarget().isAlive()) g.setTarget(alive.stream().min(java.util.Comparator.comparingDouble(g::distanceToSqr)).orElseThrow());
        boolean there = false;
        for (CreatureEntity c : alive) {
            if (c.distanceToSqr(core.getCenter()) <= 36) there = true;
            ServerPlayer foe = null;
            for (ServerPlayer p : near) if (!p.isCreative() && (foe == null || p.distanceToSqr(c) < foe.distanceToSqr(c))) foe = p;
            if (foe != null && foe.distanceToSqr(c) <= 14 * 14) c.setTarget(foe);
            else {
                c.setTarget(null);
                if (c.getNavigation().isDone()) c.getNavigation().moveTo(core.getX() + 0.5, core.getY(), core.getZ() + 0.5, 1.1);
            }
        }
        if (!there || ++s.held < HOLD) return false;
        settle(server, o, s.kind);
        return true;
    }

    private static void shoot(ServerLevel level, Outpost o, List<CreatureEntity> raiders) {
        for (TownBuilding.Placed b : o.buildings()) {
            if (b.kind() != TownBuilding.WATCHTOWER || !b.done()) continue;
            double x = o.x() + b.plot().minX() + CityPlan.PLOT / 2.0, z = o.z() + b.plot().minZ() + CityPlan.PLOT / 2.0, y = o.y() + 7;
            CreatureEntity at = null;
            for (CreatureEntity c : raiders)
                if (c.isAlive() && c.distanceToSqr(x, y, z) <= TURRET_REACH * TURRET_REACH && (at == null || c.distanceToSqr(x, y, z) < at.distanceToSqr(x, y, z))) at = c;
            if (at == null) continue;
            at.hurt(level.damageSources().generic(), TURRET_HURT);
            for (int i = 0; i <= 12; i++)
                level.sendParticles(ParticleTypes.END_ROD, x + (at.getX() - x) * i / 12, y + (at.getY() + 0.5 - y) * i / 12, z + (at.getZ() - z) * i / 12, 1, 0, 0, 0, 0);
        }
    }

    /** Raiders wear the body of the power at the centre; a blight sends the planet's own creatures mad. */
    private static List<CreatureEntity> muster(ServerLevel level, Outpost o, Threats.Kind kind, String by, ServerPlayer first) {
        List<CreatureEntity> out = new ArrayList<>();
        BlockPos core = Outposts.pos(o);
        var sender = by.isEmpty() ? Empires.core().map(Map.Entry::getValue) : Empires.get(by);
        var gloam = kind == Threats.Kind.RAID ? sender.filter(e -> !e.body().isEmpty()).orElse(null) : null;
        var body = gloam != null ? ApexDesigns.load(level, ResourceLocation.parse(gloam.body())) : WildSpawns.designFor(level, core, o.x() * 31L + o.z());
        int n = Threats.party(Climates.stage(level.getServer(), o.planet()));
        for (int i = 0; i < n; i++) {
            double turn = Math.PI * 2 * i / n + level.random.nextDouble() * 0.5, way = 28 + level.random.nextDouble() * 6;
            int x, z;
            do { // closer in, if the ground that far out isn't loaded
                x = core.getX() + (int) Math.round(Math.cos(turn) * way);
                z = core.getZ() + (int) Math.round(Math.sin(turn) * way);
                way -= 6;
            } while (!level.hasChunk(x >> 4, z >> 4) && way > 0);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (y <= level.getMinBuildHeight() + 1) y = core.getY();
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            if (c == null) continue;
            c.setGenome(body);
            c.moveTo(x + 0.5, y, z + 0.5, level.random.nextFloat() * 360, 0);
            c.setPersistenceRequired();
            c.getPersistentData().putString(TAG, kind.id);
            c.setCustomName(Notify.text("voyage.threat." + kind.id + "_name").withStyle(net.minecraft.ChatFormatting.RED));
            ours.get().add(c.getUUID());
            if (level.addFreshEntity(c)) out.add(c);
            else ours.get().remove(c.getUUID());
        }
        level.playSound(null, core, PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 3, kind == Threats.Kind.RAID ? 1.0f : 0.6f);
        Notify.alert(first, "voyage.threat." + kind.id + "_here", out.size());
        return out;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    /** One second of whatever is under way. */
    public static void forTestsSecond(MinecraftServer server) {
        second(server);
    }

    public static boolean forTestsWaiting(Outpost o) {
        return strikes.get().containsKey(Climates.landKey(o));
    }

    /** The raiders in the world for a colony's threat, or none before anybody got there. */
    public static List<CreatureEntity> forTestsParty(Outpost o) {
        Strike s = strikes.get().get(Climates.landKey(o));
        return s == null || s.party == null ? List.of() : s.party;
    }
}
