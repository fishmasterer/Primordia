package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.faction.Side;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.moment.RaidBeats;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.PostRules;
import dev.primordia.neoforge.civ.vehicle.ColonyVehicles;
import dev.primordia.neoforge.civ.war.ColonyPosts;
import dev.primordia.core.tribe.TribeUpgrades;
import dev.primordia.core.voyage.Threats;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import dev.primordia.core.voyage.fight.NpcShip;
import dev.primordia.core.voyage.fight.RaidRules;
import dev.primordia.core.voyage.fight.RankScale;
import dev.primordia.core.voyage.fight.ShipKind;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Raids and blights at colonies, in the world ({@link Threats}). The town hears of it wherever its people are, and so do
 * the towns allied with it: five minutes to get there if one of the town flies in that star system, else ten. Any of them
 * who gets there starts the fight round the Outpost block. If nobody can answer, the colony's turrets settle it. Stopping the server calls off whatever was under way, and nothing is lost.
 */
public final class ColonyThreats {
    private ColonyThreats() {}

    static final String TAG = "PrimordiaRaider";

    /** One of a pirate raid on a colony. A blight's beasts are wild ones. */
    public static boolean raids(net.minecraft.world.entity.Entity e) {
        return e.getPersistentData().getString(TAG).equals(Threats.Kind.RAID.id);
    }
    /** Seconds raiders must hold the Outpost block, and how long they stay with nobody to fight or in all. */
    static final int HOLD = 20, IDLE = 30, LAST = 300;
    /** How close a teammate must come for the fight to begin, and how far one may go before it ends. */
    static final double NEAR = 80, FAR = 128;
    static final double TURRET_REACH = 40;
    /** What a turret's shot takes from a first level raider; it grows with theirs ({@link Voids#toughness}). */
    static final float TURRET_HURT = 4;

    /** One threat being answered. */
    private static final class Strike {
        final Outpost colony;
        final Threats.Kind kind;
        long until;
        /** The empire that sent the raiders, whose body they wear, or "" for the Gloam's (or a blight's beasts). */
        final String by;
        /** Null until somebody gets there: creatures for a blight, ships for a raid. */
        List<? extends LivingEntity> party;
        int held, idle, seconds;
        /** A raid's ships: charges each watchtower took, by its place in the colony's buildings. */
        final Map<Integer, Integer> charges = new HashMap<>();
        /** Whether a raider has taken its share, and how long it has been running with it. */
        boolean stolen;
        int stole, fleeing;
        /** A Gloam raid: who is there and who has been told of it, for the scene ({@link VoyageMoments#raid}), whether it was beaten, and the last thief. */
        final Set<UUID> here = new HashSet<>(), told = new HashSet<>();
        boolean won;
        @javax.annotation.Nullable Voids.CorsairEntity thief;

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
        NeoForge.EVENT_BUS.addListener(ColonyThreats::pickup);
    }

    /** The creatures raiding in a level now. */
    static List<LivingEntity> raiders(ServerLevel level) {
        return ours.get().stream().map(level::getEntity).filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast).toList();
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
        // One roll for the whole town, which may name this colony.
        Map<String, Long> founded = new HashMap<>();
        Map<String, Outpost> open = new HashMap<>();
        for (Outpost x : Voyage.Data.get(server).outposts(o.town()).values()) if (Climates.awake(server, x)) {
            founded.put(Climates.landKey(x), x.founded());
            if (today - x.founded() >= Threats.PEACE) open.put(Climates.landKey(x), x);
        }
        if (StarWars.comesBack(server, o, today)) return;
        if (Climates.anyOnline(server, members) && GloamRaids.dawn(server, o, today, open)) return;
        Threats.today(server.overworld().getSeed(), o.town().toString(), today, founded, lastTrouble(server, o.town()),
                        Deeds.townHolds(server, o.town(), dev.primordia.core.voyage.StagePower.PIRATES_B_GONE) ? dev.primordia.core.voyage.StagePower.RARER : 1)
                .filter(c -> c.colony().equals(Climates.landKey(o)))
                .filter(c -> Threats.comes(c.kind(), Climates.stage(server, o.planet()), server.overworld().getSeed(), o.planet(), today, Climates.world(server, o.planet()).rows())).ifPresent(c -> strike(server, o, c.kind()));
    }

    /** The day a town's colonies were last under threat, or a planet in its reach fell sick. */
    static long lastTrouble(MinecraftServer server, UUID town) {
        return Math.max(lastThreat(server, town), Sicknesses.lastStart(server, town));
    }

    /** The day a town's colonies were last under threat, or a very small number if never. */
    static long lastThreat(MinecraftServer server, UUID town) {
        return Voyage.Data.get(server).outposts(town).values().stream().mapToLong(Outpost::threat).filter(d -> d > 0).max().orElse(Long.MIN_VALUE / 2);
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
        List<UUID> members = members(server, o);
        List<ServerPlayer> all = server.getPlayerList().getPlayers();
        // A colony that is safe from it settles it without a call, unless somebody is there to see it. An empire at war always calls.
        if (kind != Threats.Kind.BLIGHT && by.isEmpty() && holds(server, o, kind) && all.stream().noneMatch(p -> (members.contains(p.getUUID()) || ally(p, o)) && Voyage.dim(p.level()).equals(o.dim())
                && p.distanceToSqr(Outposts.pos(o).getCenter()) <= NEAR * NEAR)) {
            settle(server, o, kind);
            unseen(server, o, members);
            return;
        }
        // Whoever is there already, or has a ship to come in from wherever they are.
        if (all.stream().noneMatch(p -> members.contains(p.getUUID()) && (inSystem(p, o.planet()) || Voyage.mayPilot(p)))) {
            settle(server, o, kind);
            unseen(server, o, members);
            ColonyLessons.over(server, o, kind);
            return;
        }
        boolean away = all.stream().anyMatch(p -> members.contains(p.getUUID()) && inSystem(p, o.planet()) && (Planets.at(p.level()).isPresent() || p.getVehicle() instanceof ShipEntity));
        int within = away ? Threats.ANSWER_WITHIN : Threats.ANSWER_FROM_HOME;
        strikes.get().put(Climates.landKey(o), new Strike(o, kind, WorldClock.now(server) + within, by));
        Notify.alertAll(server, members, "voyage.threat." + kind.id, Climates.name(o.planet()), o.x(), o.z(), within / 1200);
        String town = Outposts.town(server, o).map(Town::name).orElse("");
        for (ServerPlayer p : all) if (!members.contains(p.getUUID()) && Voyage.mayPilot(p) && ally(p, o))
            Notify.alert(p, "voyage.threat." + kind.id + "_ally", town, Climates.name(o.planet()), o.x(), o.z(), within / 1200);
    }

    /** Whether a player is of a town allied with the colony's: they are told of its threats and may answer them. */
    private static boolean ally(ServerPlayer p, Outpost o) {
        return Voyage.town(p).filter(t -> !t.id().equals(o.town()) && Relations.allied(p.server, Side.town(t.id()), Side.town(o.town()))).isPresent();
    }

    /** The colonies under threat that this player is told of, for their star map: star, planet, its name and the seconds left to get there (none once the fight is on). */
    static ListTag chart(ServerPlayer p) {
        ListTag out = new ListTag();
        for (Strike s : strikes.get().values()) {
            if (!members(p.server, s.colony).contains(p.getUUID()) && !ally(p, s.colony)) continue;
            CompoundTag t = new CompoundTag();
            t.putInt("Star", star(p.server, s.colony.planet()));
            t.putString("Planet", s.colony.planet());
            t.putString("Name", Climates.name(s.colony.planet()));
            if (s.party == null) t.putInt("Left", (int) Math.max(0, (s.until - WorldClock.now(p.server)) / 20));
            out.add(t);
        }
        return out;
    }

    /** The address of the star a planet circles. */
    static int star(MinecraftServer server, String planet) {
        return Landings.star(server, planet).orElseGet(() -> Galaxies.galaxy(server).role(Planets.get(planet).orElseThrow().starRole())).address();
    }

    /** Whether a player is on a planet of the same star as this one, or in orbit round it. */
    static boolean inSystem(ServerPlayer p, String planetId) {
        if (Voyage.dim(p.level()).equals(Planets.get(planetId).map(dev.primordia.core.voyage.Planet::dimension).orElse(""))) return true;
        String there = PlanetId.ofDimension(planetId).map(PlanetId::star)
                .orElseGet(() -> String.valueOf(Galaxies.galaxy(p.server).role(Planets.get(planetId).orElseThrow().starRole()).address()));
        String here = PlanetId.ofDimension(Voyage.dim(p.level())).map(PlanetId::star).orElseGet(() -> String.valueOf(Galaxies.at(p).address()));
        return here.equals(there);
    }

    /** The colony's turrets, and its soldiers by their strength. A fed Guard at a Nest of the town's in its land holds off as much as one more, and so do fully trained colonists and a governing hero. */
    static int turrets(MinecraftServer server, Outpost o) {
        int towers = o.count(TownBuilding.WATCHTOWER);
        boolean watch = towers > 0 && Deeds.townHolds(server, o.town(), dev.primordia.core.voyage.StagePower.ARMS_DEALER); // the Watchtowers stage power
        return towers + (watch ? dev.primordia.core.voyage.StagePower.WATCHTOWERS_MORE : 0) + (PlanetNests.guarded(server, o) ? 1 : 0)
                + (trained(server, o, TribeUpgrades.COLONISTS_HOLD) ? 1 : 0) + manned(server, o) + ColonyVehicles.turrets(server, o);
    }

    /** What of that is soldiers and a governing hero, without whom the Gloam aren't stopped. */
    static int manned(MinecraftServer server, Outpost o) {
        return ColonyPosts.turrets(server, o) + (Outposts.town(server, o).flatMap(t -> dev.primordia.neoforge.civ.hero.Heroes.governorOf(server, t, ColonyGovernors.place(o))).isPresent() ? 1 : 0);
    }

    /** Whether a colony loses nothing to this with nobody there. */
    private static boolean holds(MinecraftServer server, Outpost o, Threats.Kind kind) {
        int all = turrets(server, o);
        return UberTurrets.of(server, o).isPresent() || (kind == Threats.Kind.GLOAM ? dev.primordia.core.voyage.GloamRules.holds(all, manned(server, o)) : all >= Threats.HOLDS);
    }

    /** Whether somebody lives at a colony and its town's colonists are trained to this tier. */
    private static boolean trained(MinecraftServer server, Outpost o, int tier) {
        return !o.colonists().isEmpty() && dev.primordia.neoforge.tribe.TribeUpgradeData.of(server, o.town()).colonistTier() >= tier;
    }

    /** The same, less the watchtowers a raid's bombers have knocked out. */
    static int turrets(MinecraftServer server, Outpost o, @javax.annotation.Nullable Strike s) {
        int down = s == null ? 0 : (int) s.charges.values().stream().filter(n -> !RaidRules.towerStands(n)).count();
        return Math.max(0, turrets(server, o) - down);
    }

    /** Nobody answered: the turrets hold it off, or some spice is lost. */
    private static void settle(MinecraftServer server, Outpost seen, Threats.Kind kind) {
        settle(server, seen, kind, null);
    }

    private static void settle(MinecraftServer server, Outpost seen, Threats.Kind kind, @javax.annotation.Nullable Strike s) {
        Outpost o = Outposts.current(server, seen);
        int lost = take(server, o, s, kind);
        if (s != null) s.stole = lost;
        Notify.chatAll(server, members(server, o), lost == 0 ? Notify.Tone.NOTE : Notify.Tone.DANGER,
                "voyage.threat." + kind.id + (lost == 0 ? "_held" : "_lost"), Climates.name(o.planet()), lost);
        if (lost > 0) robbed(server, o, kind);
    }

    /** A thief is away with what it took. */
    private static void escaped(MinecraftServer server, Strike s, Outpost o, List<UUID> members) {
        Notify.chatAll(server, members, Notify.Tone.DANGER, "voyage.threat.raid_escaped", Climates.name(o.planet()), s.stole);
        if (s.stole > 0) robbed(server, o, s.kind);
    }

    /** A raid of the Gloam's that got away with spice also shuts the colony's Depot until the next dawn. */
    private static void robbed(MinecraftServer server, Outpost o, Threats.Kind kind) {
        if (kind == Threats.Kind.GLOAM && Depots.shut(server, o)) Notify.chatAll(server, members(server, o), Notify.Tone.DANGER, "voyage.threat.gloam_depot", Climates.name(o.planet()));
    }

    private static int take(MinecraftServer server, Outpost o, @javax.annotation.Nullable Strike s, Threats.Kind kind) {
        int lost = loss(server, o, s, kind);
        if (lost > 0) Empires.setStored(server, o, Empires.stored(server, o.town(), o.key()) - lost);
        return lost;
    }

    /** What it would take now. */
    private static int loss(MinecraftServer server, Outpost o, @javax.annotation.Nullable Strike s, Threats.Kind kind) {
        if (UberTurrets.of(server, o).isPresent()) return 0; // nothing gets past an Uber Turret
        int had = Empires.stored(server, o.town(), o.key()), all = turrets(server, o, s), rank = Deeds.topRank(server, o.town(), p -> true);
        boolean full = PrimordiaConfig.COLONY_FULL_STAKES.get();
        return kind == Threats.Kind.GLOAM ? dev.primordia.core.voyage.GloamRules.loss(had, all, manned(server, o), full, rank) : Threats.loss(had, all, full, rank);
    }

    // ---- the fight --------------------------------------------------------------------------------------------

    /** Its soldiers met what nobody else came to meet. Nothing befalls them while their whole town is away. */
    private static void unseen(MinecraftServer server, Outpost o, List<UUID> members) {
        if (Climates.anyOnline(server, members)) ColonyPosts.unseen(server, o, Climates.name(o.planet()), Threats.party(Climates.stage(server, o.planet())));
    }

    /** Whether a colony is under attack with somebody there to see it. */
    public static boolean fighting(Outpost o) {
        Strike s = strikes.get().get(Climates.landKey(o));
        return s != null && s.party != null;
    }

    /** Whether something is at a colony, or on its way there. */
    static boolean waiting(Outpost o) {
        return strikes.get().containsKey(Climates.landKey(o));
    }

    private static void second(MinecraftServer server) {
        for (Outpost o : Voyage.Data.get(server).allOutposts()) {
            Strike s = strikes.get().get(Climates.landKey(o));
            ColonyPosts.keep(Outposts.level(server, o.dim()), server, o, Outposts.pos(o), s != null && s.party != null);
        }
        if (strikes.get().isEmpty()) return;
        for (var e : List.copyOf(strikes.get().entrySet())) if (step(server, e.getValue())) {
            strikes.get().remove(e.getKey());
            if (e.getValue().kind == Threats.Kind.GLOAM) seenOut(server, e.getValue());
            Outpost at = e.getValue().colony;
            ColonyLessons.over(server, at, e.getValue().kind);
            if (!Climates.anyOnline(server, members(server, at))) ColonyPosts.calledOff(at);
            else if (e.getValue().party != null) ColonyPosts.fought(server, Outposts.current(server, at), Climates.name(at.planet()), e.getValue().party.size());
            if (e.getValue().party != null) for (LivingEntity c : e.getValue().party) {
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
        List<ServerPlayer> near = level == null ? List.of() : level.players().stream().filter(p -> (members.contains(p.getUUID()) || ally(p, o)) && p.isAlive() && !p.isSpectator()
                && p.distanceToSqr(core.getCenter()) <= (s.party == null ? NEAR * NEAR : FAR * FAR)).toList();
        if (s.party == null) {
            if (!near.isEmpty() && level.isLoaded(core)) {
                s.party = muster(level, o, s.kind, s.by, near.get(0));
                if (s.party.isEmpty()) return true;
            } else if (WorldClock.now(server) >= s.until) {
                settle(server, o, s.kind);
                unseen(server, o, members);
                return true;
            }
            return false;
        }
        // A raider that left with its chunk wasn't beaten: flying off until the party unloads is not answering, so the turrets settle it.
        if (s.party.stream().anyMatch(ColonyThreats::unloaded)) {
            if (!s.stolen) settle(server, o, s.kind, s);
            else escaped(server, s, o, members);
            return true;
        }
        if (s.kind != Threats.Kind.BLIGHT) return raid(server, s, o, level, core, near, members);
        List<CreatureEntity> alive = s.party.stream().filter(c -> c.isAlive() && !c.isRemoved()).map(CreatureEntity.class::cast).toList();
        if (alive.isEmpty()) {
            Notify.chatAll(server, members, Notify.Tone.NEWS, "voyage.threat.beaten", Climates.name(o.planet()));
            return true;
        }
        if (++s.seconds >= LAST || near.isEmpty() && ++s.idle >= IDLE) {
            settle(server, o, s.kind);
            return true;
        }
        if (!near.isEmpty()) s.idle = 0;
        ColonyVehicles.meet(level, o, alive);
        if (s.seconds % 2 == 0) shoot(level, o, alive, s);
        else {
            Map<LivingEntity, Double> hits = new HashMap<>();
            ColonyVehicles.volley(level, o, alive, c -> TURRET_HURT, hits);
            hits.forEach((c, n) -> c.hurt(level.damageSources().generic(), n.floatValue()));
        }
        for (CreatureEntity g : level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(core).inflate(TURRET_REACH),
                g -> dev.primordia.neoforge.nest.NestJobs.lives(g) && members.contains(g.getOwnerUUID()) && dev.primordia.neoforge.nest.NestJobs.defends(g)))
            fights(g, alive);
        for (CreatureEntity g : ColonyPosts.standing(o)) fights(g, alive);
        // Trained colonists stand up for their colony as a Nest's Guards do.
        if (trained(server, o, TribeUpgrades.COLONISTS_FIGHT)) for (UUID id : o.colonists())
            if (level.getEntity(id) instanceof CreatureEntity g && g.isAlive() && g.distanceToSqr(core.getCenter()) <= TURRET_REACH * TURRET_REACH) fights(g, alive);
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

    /** Sets a defender on the nearest of them, unless it is fighting already. */
    private static void fights(CreatureEntity g, List<CreatureEntity> alive) {
        if (g.getTarget() == null || !g.getTarget().isAlive()) g.setTarget(alive.stream().min(java.util.Comparator.comparingDouble(g::distanceToSqr)).orElseThrow());
    }

    /** Whether one of a threat's party went with its chunk, not brought down or sent away. */
    private static boolean unloaded(LivingEntity c) {
        return c.getRemovalReason() != null && !c.getRemovalReason().shouldDestroy();
    }

    private static void shoot(ServerLevel level, Outpost o, List<? extends LivingEntity> raiders, Strike s) {
        for (int i = 0; i < o.buildings().size(); i++) {
            TownBuilding.Placed b = o.buildings().get(i);
            if (b.kind() != TownBuilding.WATCHTOWER || !b.done() || !RaidRules.towerStands(s.charges.getOrDefault(i, 0))) continue;
            double x = o.x() + b.plot().minX() + CityPlan.PLOT / 2.0, z = o.z() + b.plot().minZ() + CityPlan.PLOT / 2.0, y = o.y() + 7;
            LivingEntity at = null;
            for (LivingEntity c : raiders)
                if (c.isAlive() && c.distanceToSqr(x, y, z) <= TURRET_REACH * TURRET_REACH && (at == null || c.distanceToSqr(x, y, z) < at.distanceToSqr(x, y, z))) at = c;
            if (at == null) continue;
            at.hurt(level.damageSources().generic(), TURRET_HURT * Voids.toughness(at));
            for (int k = 0; k <= 12; k++)
                level.sendParticles(ParticleTypes.END_ROD, x + (at.getX() - x) * k / 12, y + (at.getY() + 0.5 - y) * k / 12, z + (at.getZ() - z) * k / 12, 1, 0, 0, 0, 0);
        }
    }

    // ---- a raid: ships with jobs (brief W1) ---------------------------------------------------------------------

    /** Where a building stands, at its middle and on the ground. */
    private static Vec3 at(Outpost o, TownBuilding.Placed b) {
        return new Vec3(o.x() + b.plot().minX() + CityPlan.PLOT / 2.0, o.y(), o.z() + b.plot().minZ() + CityPlan.PLOT / 2.0);
    }

    /** The nearest watchtower still standing to this ship, by its place in the colony's buildings, or -1. */
    private static int tower(Outpost o, Strike s, Vec3 from) {
        int best = -1;
        double d = Double.MAX_VALUE;
        for (int i = 0; i < o.buildings().size(); i++) {
            TownBuilding.Placed b = o.buildings().get(i);
            if (b.kind() != TownBuilding.WATCHTOWER || !b.done() || !RaidRules.towerStands(s.charges.getOrDefault(i, 0))) continue;
            double e = at(o, b).distanceToSqr(from);
            if (e < d) {
                d = e;
                best = i;
            }
        }
        return best;
    }

    /** The nearest finished building to this ship, by its place, or -1. */
    private static int building(Outpost o, Vec3 from) {
        int best = -1;
        double d = Double.MAX_VALUE;
        for (int i = 0; i < o.buildings().size(); i++) {
            if (!o.buildings().get(i).done()) continue;
            double e = at(o, o.buildings().get(i)).distanceToSqr(from);
            if (e < d) {
                d = e;
                best = i;
            }
        }
        return best;
    }

    /**
     * One second of a raid. Fighters go for the team's ships and players, then the watchtowers; bombers drop charges on
     * buildings, which knock out a watchtower after {@link RaidRules#CHARGES_TO_DOWN} (never a block); the raider holds
     * over the store, takes the share the turrets still standing allow, and runs. Shot down before it gets away, it
     * drops what it took in a case. Whether it is over.
     */
    private static boolean raid(MinecraftServer server, Strike s, Outpost o, ServerLevel level, BlockPos core, List<ServerPlayer> near, List<UUID> members) {
        List<Voids.CorsairEntity> alive = s.party.stream().filter(c -> c.isAlive() && !c.isRemoved() && c instanceof Voids.CorsairEntity)
                .map(Voids.CorsairEntity.class::cast).toList();
        if (s.kind == Threats.Kind.GLOAM) seen(s, o, near);
        List<Voids.CorsairEntity> raiders = alive.stream().filter(c -> c.kind() == ShipKind.RAIDER).toList();
        if (!s.stolen && (alive.isEmpty() || raiders.isEmpty())) {
            // Every thief down before it took anything: the rest break off.
            s.won = true;
            Notify.chatAll(server, members, Notify.Tone.NEWS, "voyage.threat.beaten", Climates.name(o.planet()));
            if (s.kind == Threats.Kind.GLOAM) GloamRaids.won(server, o.town());
            return true;
        }
        if (s.stolen) {
            List<Voids.CorsairEntity> carrying = raiders.stream().filter(c -> c.carry > 0).toList();
            if (carrying.isEmpty()) {
                s.won = true;
                Notify.chatAll(server, members, Notify.Tone.NEWS, "voyage.threat.raid_case", Climates.name(o.planet()), s.stole);
                if (s.kind == Threats.Kind.GLOAM) GloamRaids.won(server, o.town());
                return true;
            }
            if (++s.fleeing >= RaidRules.FLEE_SECONDS || carrying.stream().allMatch(c -> c.position().distanceTo(core.getCenter()) >= RaidRules.ESCAPE)) {
                escaped(server, s, o, members);
                return true;
            }
        }
        if (++s.seconds >= LAST || near.isEmpty() && ++s.idle >= IDLE) {
            if (!s.stolen) settle(server, o, s.kind, s);
            return true;
        }
        if (!near.isEmpty()) s.idle = 0;
        ColonyVehicles.meet(level, o, alive);
        if (s.seconds % 2 == 0) shoot(level, o, alive, s);
        else ColonyPosts.volley(level, o, alive, c -> TURRET_HURT * Voids.toughness(c)); // between the turrets' shots, so that neither blow swallows the other
        Vec3 home = core.getCenter();
        for (Voids.CorsairEntity c : alive) {
            switch (c.kind()) {
                case RAIDER -> {
                    if (c.carry > 0) {
                        Vec3 away = c.position().subtract(home).multiply(1, 0, 1);
                        if (away.lengthSqr() < 1) away = new Vec3(1, 0, 0);
                        c.goal = home.add(away.normalize().scale(RaidRules.ESCAPE * 1.5)).add(0, 40, 0);
                    } else if (!s.stolen) {
                        c.goal = home.add(0, 4, 0);
                        if (c.position().distanceTo(c.goal) <= 6 + Spacing.crowded(c)) {
                            if (s.held == 0 && s.kind == Threats.Kind.GLOAM) pulls(server, s, o, c, near);
                            if (++s.held >= c.spec().holdSeconds()) steal(server, s, o, c, members);
                        }
                    } else c.goal = home.add(0, 60, 0); // another raider took it: this one leaves with nothing
                }
                case BOMBER -> {
                    int i = c.spec().goesFor(NpcShip.Target.BUILDINGS) ? building(o, c.position()) : -1;
                    int t = tower(o, s, c.position());
                    if (t >= 0 && (i < 0 || c.spec().goesFor(NpcShip.Target.TURRETS))) i = t; // a standing watchtower first: it shoots back
                    c.goal = (i < 0 ? home : at(o, o.buildings().get(i))).add(0, 10, 0);
                    if (i >= 0 && c.spec().chargeSeconds() > 0 && s.seconds % c.spec().chargeSeconds() == 0
                            && c.position().multiply(1, 0, 1).distanceTo(c.goal.multiply(1, 0, 1)) <= 6 + Spacing.crowded(c)) charge(server, level, s, o, i, c, members);
                }
                default -> {
                    ServerPlayer foe = null;
                    for (ServerPlayer p : near) if (!p.isCreative() && (foe == null || p.distanceToSqr(c) < foe.distanceToSqr(c))) foe = p;
                    if (foe != null) c.prey = foe.getUUID();
                    if (s.seconds % PostRules.BURST_SECONDS == 0) ColonyPosts.burst(level, o, c);
                    int t = tower(o, s, c.position());
                    c.goal = (t < 0 ? home : at(o, o.buildings().get(t))).add(0, 14, 0);
                }
            }
        }
        return false;
    }

    /** Whoever is there for a Gloam raid sees the dark come in, once, or again if they left and are back. */
    private static void seen(Strike s, Outpost o, List<ServerPlayer> near) {
        for (ServerPlayer p : near) if (!s.here.contains(p.getUUID())) VoyageMoments.raid(p, o, RaidBeats.Phase.COMES, new CompoundTag());
        s.here.clear();
        near.forEach(p -> s.here.add(p.getUUID()));
        s.told.addAll(s.here);
        s.party.stream().filter(c -> c instanceof Voids.CorsairEntity x && x.kind() == ShipKind.RAIDER && !x.isRemoved()).findFirst().ifPresent(c -> s.thief = (Voids.CorsairEntity) c);
    }

    /** A thief has begun on the store: crates go up for the share it would take. */
    private static void pulls(MinecraftServer server, Strike s, Outpost o, Voids.CorsairEntity c, List<ServerPlayer> near) {
        CompoundTag extra = new CompoundTag();
        extra.putInt("Ship", c.getId());
        extra.putInt("Crates", RaidBeats.crates(loss(server, o, s, s.kind), Empires.stored(server, o.town(), o.key())));
        for (ServerPlayer p : near) VoyageMoments.raid(p, o, RaidBeats.Phase.PULLS, extra);
    }

    /** It is over: the lamps burn again if it was beaten or took nothing, else at the next dawn. A thief shot down is seen to fall. */
    private static void seenOut(MinecraftServer server, Strike s) {
        boolean won = s.won || s.stole == 0;
        CompoundTag extra = new CompoundTag();
        if (s.won && s.thief != null && !s.thief.isAlive()) {
            extra.putString("Theirs", s.thief.design().encode());
            extra.putDouble("X", s.thief.getX());
            extra.putDouble("Y", s.thief.getY());
            extra.putDouble("Z", s.thief.getZ());
        }
        for (UUID id : s.told) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) VoyageMoments.raid(p, s.colony, won ? RaidBeats.Phase.WON : RaidBeats.Phase.LOST, extra);
        }
    }

    /** The raider takes the share the standing turrets allow from the store, and runs with it. */
    private static void steal(MinecraftServer server, Strike s, Outpost seen, Voids.CorsairEntity c, List<UUID> members) {
        Outpost o = Outposts.current(server, seen);
        int n = take(server, o, s, s.kind);
        s.stolen = true;
        s.stole = n;
        // What the store holds, as the route sells it; a store that holds any on a planet growing none came from a post.
        var spice = Climates.spice(server, o.planet()).or(() -> Empires.nativeSpice(server, o.planet())).orElse(dev.primordia.core.voyage.Spice.values()[0]);
        if (n > 0) {
            c.carry = n;
            c.carryItem = Empires.item(spice);
            c.caseTown = o.town();
        }
        Notify.chatAll(server, members, n > 0 ? Notify.Tone.DANGER : Notify.Tone.NOTE, n > 0 ? "voyage.threat.raid_took" : "voyage.threat.raid_held", Climates.name(o.planet()), n);
    }

    /** A bomber's charge: smoke and a blast that breaks no block, and a hit on a building. */
    private static void charge(MinecraftServer server, ServerLevel level, Strike s, Outpost o, int i, Voids.CorsairEntity c, List<UUID> members) {
        Vec3 b = at(o, o.buildings().get(i));
        level.sendParticles(ParticleTypes.EXPLOSION, b.x, b.y + 3, b.z, 2, 1.5, 1, 1.5, 0);
        level.playSound(null, BlockPos.containing(b), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.5f, 1.2f);
        if (o.buildings().get(i).kind() != TownBuilding.WATCHTOWER) return;
        int was = s.charges.getOrDefault(i, 0), now = was + c.spec().chargeHits();
        s.charges.put(i, now);
        if (RaidRules.towerStands(was) && !RaidRules.towerStands(now))
            Notify.chatAll(server, members, Notify.Tone.DANGER, "voyage.threat.tower_down", Climates.name(o.planet()));
    }

    /** A raider's stolen spice where it fell: the robbed town's for a while, then anyone's. */
    static void dropCase(ServerLevel level, Vec3 where, net.minecraft.world.item.Item item, int n, @javax.annotation.Nullable UUID town) {
        long now = level.getGameTime();
        while (n > 0) {
            int k = Math.min(n, item.getDefaultMaxStackSize());
            n -= k;
            ItemEntity e = new ItemEntity(level, where.x, where.y, where.z, new net.minecraft.world.item.ItemStack(item, k));
            e.lifespan = RaidRules.CASE_LASTS * 20;
            if (town != null) {
                e.getPersistentData().putUUID(CASE, town);
                e.getPersistentData().putLong(CASE_AT, now);
            }
            level.addFreshEntity(e);
        }
        level.sendParticles(ParticleTypes.FIREWORK, where.x, where.y, where.z, 20, 0.5, 0.5, 0.5, 0.1);
    }

    static final String CASE = "PrimordiaCaseTown", CASE_AT = "PrimordiaCaseAt";

    /** Only the robbed town picks up a case at first. */
    static void pickup(ItemEntityPickupEvent.Pre e) {
        var item = e.getItemEntity();
        if (!item.getPersistentData().hasUUID(CASE) || !(e.getPlayer() instanceof ServerPlayer p)) return;
        if (!mayOpen(p, item)) e.setCanPickup(net.neoforged.neoforge.common.util.TriState.FALSE);
    }

    /** Whether this item lies in a raider's case. */
    public static boolean isCase(ItemEntity item) {
        return item.getPersistentData().hasUUID(CASE);
    }

    /** Whether this player may take from this case now. */
    public static boolean mayOpen(ServerPlayer p, ItemEntity item) {
        if (!item.getPersistentData().hasUUID(CASE)) return true;
        UUID town = item.getPersistentData().getUUID(CASE);
        long age = (p.serverLevel().getGameTime() - item.getPersistentData().getLong(CASE_AT)) / 20;
        boolean robbed = dev.primordia.neoforge.civ.TownSavedData.get(p.server).all().stream().filter(t -> t.id().equals(town)).findFirst()
                .map(t -> RivalCities.members(p.server, t).contains(p.getUUID())).orElse(false);
        return RaidRules.mayOpen(robbed, age);
    }

    /** A raid's ships, sized by the town's rank, that wait high over the colony, then come in: Corsairs, or the Gloam's own with an interceptor more. */
    private static List<Voids.CorsairEntity> ships(ServerLevel level, Outpost o, ServerPlayer first, boolean gloam) {
        List<Voids.CorsairEntity> out = new ArrayList<>();
        BlockPos core = Outposts.pos(o);
        int rank = Deeds.rankAround(first);
        java.util.Random r = Voids.random(level);
        List<ShipKind> kinds = new ArrayList<>(RankScale.colonyRaid(rank, r));
        if (gloam) for (int i = 0; i < dev.primordia.core.voyage.GloamRules.INTERCEPTORS; i++) kinds.add(ShipKind.INTERCEPTOR);
        for (int i = 0; i < kinds.size(); i++) {
            double turn = Math.PI * 2 * i / kinds.size() + level.random.nextDouble() * 0.5, way = 40;
            Voids.CorsairEntity c = Voids.CORSAIR.get().create(level);
            if (c == null) continue;
            c.step = Voids.strength(level, net.minecraft.world.phys.Vec3.atCenterOf(core), null);
            c.fly(gloam, kinds.get(i), r);
            c.raiding = true;
            c.moveTo(core.getX() + Math.cos(turn) * way, Math.min(core.getY() + 24, level.getMaxBuildHeight() - 12), core.getZ() + Math.sin(turn) * way, 0, 0);
            if (level.addFreshEntity(c)) out.add(c);
        }
        level.playSound(null, core, PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 3, 1.0f);
        Notify.alert(first, gloam ? "voyage.threat.gloam_here" : "voyage.threat.raid_here", out.size());
        return out;
    }

    /** Raiders wear the body of the power at the centre; a blight sends the planet's own creatures mad. */
    private static List<? extends LivingEntity> muster(ServerLevel level, Outpost o, Threats.Kind kind, String by, ServerPlayer first) {
        if (kind != Threats.Kind.BLIGHT) return ships(level, o, first, kind == Threats.Kind.GLOAM);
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

    /** What a dawn of this day brings a colony. */
    public static void forTestsDawn(MinecraftServer server, Outpost o, long day) {
        dawn(server, Outposts.current(server, o), day);
    }

    /** As if the time to get to a colony had run out. */
    public static void forTestsLate(MinecraftServer server, Outpost o) {
        Strike s = strikes.get().get(Climates.landKey(o));
        if (s != null) s.until = 0;
        second(server);
    }

    public static int forTestsTurrets(MinecraftServer server, Outpost o) {
        return turrets(server, o);
    }

    public static boolean forTestsWaiting(Outpost o) {
        return waiting(o);
    }

    /** The raiders in the world for a colony's threat, or none before anybody got there. */
    public static List<? extends LivingEntity> forTestsParty(Outpost o) {
        Strike s = strikes.get().get(Climates.landKey(o));
        return s == null || s.party == null ? List.of() : s.party;
    }
}
