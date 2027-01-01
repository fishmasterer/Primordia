package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.social.Reputation;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.voyage.BeltRules;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.ShipPart;
import dev.primordia.core.voyage.SideEffect;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.fight.AimRules;
import dev.primordia.core.voyage.ship.StarTravel;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.VoidRules;
import dev.primordia.core.voyage.ship.PowerRules;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The ship's belt at work ({@link BeltRules}): the crew's button presses, each tool's effect, what weapons may hurt,
 * and the energy that pays for it all. The client only says which slot and which button; everything is checked here,
 * at the press and again at every pulse of a held tool.
 */
public final class ShipTools {
    private ShipTools() {}

    public static final DeferredHolder<EntityType<?>, EntityType<ShotEntity>> SHOT = Voyage.ENTITIES.register("ship_shot",
            () -> EntityType.Builder.<ShotEntity>of(ShotEntity::new, MobCategory.MISC)
                    .sized(0.4f, 0.4f).clientTrackingRange(8).updateInterval(2).fireImmune().noSave().build("ship_shot"));

    static final DustParticleOptions BEAM_TRAIL = new DustParticleOptions(new Vector3f(1f, 0.55f, 0.2f), 0.9f);
    static final DustParticleOptions PARTICLE_TRAIL = new DustParticleOptions(new Vector3f(0.7f, 0.45f, 1f), 1.2f);
    static final DustParticleOptions LIFT_TRAIL = new DustParticleOptions(new Vector3f(0.55f, 0.95f, 1f), 1.1f);

    /** Tests turn the PvP option on without touching the server's config. */
    @Nullable public static Boolean forTestsPvp;
    @Nullable public static Boolean forTestsBreakBlocks;

    static void register() {}

    static void payloads(net.neoforged.neoforge.network.registration.PayloadRegistrar r) {
        ShipHails.payloads(r);
        Autopilot.payloads(r);
        r.playToServer(VoyagePayloads.UseTool.TYPE, VoyagePayloads.UseTool.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            if (msg.button() == VoyagePayloads.UseTool.RELEASE) release(p);
            else press(p, msg.slot(), msg.button() == VoyagePayloads.UseTool.ATTACK, msg.mode());
        }));
        r.playToServer(VoyagePayloads.ShiftPower.TYPE, VoyagePayloads.ShiftPower.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) shiftPower(p, msg.system(), msg.up());
        }));
        r.playToServer(VoyagePayloads.NextSeat.TYPE, VoyagePayloads.NextSeat.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) nextSeat(p);
        }));
        r.playToServer(VoyagePayloads.Boost.TYPE, VoyagePayloads.Boost.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && p.getVehicle() instanceof ShipEntity ship) ship.boost(p);
        }));
        r.playToServer(VoyagePayloads.GoInside.TYPE, VoyagePayloads.GoInside.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && p.getVehicle() instanceof ShipEntity ship) Interiors.door(p, ship);
        }));
        r.playToServer(VoyagePayloads.Mark.TYPE, VoyagePayloads.Mark.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Marks.press(p);
        }));
        r.playToServer(VoyagePayloads.AskDock.TYPE, VoyagePayloads.AskDock.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            if (msg.boosts()) Docking.pressOrBoost(p);
            else Docking.press(p);
        }));
        r.playToClient(VoyagePayloads.Ride.TYPE, VoyagePayloads.Ride.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideClient.ride(msg)));
        r.playToClient(VoyagePayloads.Charted.TYPE, VoyagePayloads.Charted.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideClient.charted(msg)));
        r.playToClient(VoyagePayloads.Larder.TYPE, VoyagePayloads.Larder.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideClient.larder(msg.shelf())));
        r.playToClient(VoyagePayloads.Shelf.TYPE, VoyagePayloads.Shelf.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShelfClient.told(msg.plot(), msg.shelf())));
        r.playToClient(VoyagePayloads.Trophies.TYPE, VoyagePayloads.Trophies.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.TrophyClient.told(msg.plot(), msg.all())));
        r.playToClient(VoyagePayloads.Boards.TYPE, VoyagePayloads.Boards.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideClient.boards(msg.boards())));
        r.playToClient(VoyagePayloads.Crew.TYPE, VoyagePayloads.Crew.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideCrew.seen(msg)));
        r.playToServer(VoyagePayloads.SeeOut.TYPE, VoyagePayloads.SeeOut.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Outlook.ask(p, msg.on());
        }));
        r.playToClient(VoyagePayloads.LandSeen.TYPE, VoyagePayloads.LandSeen.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideOutside.land(msg)));
        r.playToClient(VoyagePayloads.HullSeen.TYPE, VoyagePayloads.HullSeen.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideOutside.hull(msg)));
        r.playToClient(VoyagePayloads.ShipsSeen.TYPE, VoyagePayloads.ShipsSeen.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideOutside.ships(msg)));
        r.playToClient(VoyagePayloads.Airlock.TYPE, VoyagePayloads.Airlock.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.RideClient.airlock(msg.shut())));
        r.playToClient(VoyagePayloads.ToolUsed.TYPE, VoyagePayloads.ToolUsed.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.BeltClient.used(msg)));
        r.playToClient(VoyagePayloads.Foe.TYPE, VoyagePayloads.Foe.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.FoeClient.told(msg)));
        r.playToClient(VoyagePayloads.SpecimenList.TYPE, VoyagePayloads.SpecimenList.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.BeltClient.openSpecimens(msg)));
        r.playToClient(VoyagePayloads.RiverFrom.TYPE, VoyagePayloads.RiverFrom.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.SculptGhost.from(msg)));
        r.playToClient(VoyagePayloads.TintChoices.TYPE, VoyagePayloads.TintChoices.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.BeltClient.tints(msg.biomes())));
        r.playToClient(VoyagePayloads.Tint.TYPE, VoyagePayloads.Tint.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.PlanetSkies.tint(msg)));
        r.playToServer(VoyagePayloads.MoveSpecimen.TYPE, VoyagePayloads.MoveSpecimen.STREAM_CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p) Specimens.move(p, msg.creature(), msg.aboard());
        }));
    }

    // ---- what a ship's body remembers -------------------------------------------------------------------------

    /** A tool someone aboard is holding down, and what the Lift beam has hold of. */
    static final class Held {
        final ShipPart part;
        @Nullable Entity target;
        /** The Shaper's work while use is held. */
        @Nullable Sculpting.Stroke stroke;
        @Nullable Tinting.Stroke tint;
        @Nullable WorldBreaker.Charge charge;
        /** How the power was shared out before a World breaker took it all. */
        @Nullable PowerRules.Sharing before;

        Held(ShipPart part) {
            this.part = part;
        }
    }

    /** A body's tools: when each is ready, and who is holding what. A new body starts fresh; nothing here is saved. */
    static final class State {
        final Map<ShipPart, Long> readyAt = new EnumMap<>(ShipPart.class);
        final Map<UUID, Held> held = new HashMap<>();
        /** Seeker locks being held, by crew member. */
        final Map<UUID, Lock> locks = new HashMap<>();
        final Sculpting.Site ground = new Sculpting.Site();
    }

    // ---- the crew ---------------------------------------------------------------------------------------------

    /** Whether a player has Voyage's tools. The client goes by what the ship they are in was told. */
    static boolean voyageTools(Player p) {
        return p instanceof ServerPlayer sp ? Voyage.mayPilot(sp) : p.getVehicle() instanceof ShipEntity s && s.able(p);
    }

    /** The seat the belt's rules go by. The engineer has the power to look after and no tools; a seat past the cockpit's stations works nothing. */
    private static int crewSeat(ShipEntity ship, Player p) {
        int seat = ship.seatOf(p);
        return seat == ship.stationSeat() || !ship.works(seat) ? -1 : seat;
    }

    /** Whether this passenger may use this tool from where they sit. */
    public static boolean mayUse(Player p, ShipEntity ship, ShipPart part) {
        return p.getVehicle() == ship && BeltRules.mayUse(part, ship.getControllingPassenger() == p, crewSeat(ship, p), voyageTools(p));
    }

    /** The ship whose belt this player works, on either side: aboard, in a crew seat, with something on the belt. */
    public static Optional<ShipEntity> crewed(Player p) {
        if (!(p.getVehicle() instanceof ShipEntity s) || s instanceof Voids.CorsairEntity || s.design().belt().isEmpty()) return Optional.empty();
        return BeltRules.crew(s.getControllingPassenger() == p, crewSeat(s, p), voyageTools(p)) ? Optional.of(s) : Optional.empty();
    }

    /** Moves a pip into a system or out of it, for the pilot or the engineer of the ship they sit in. Whether anything changed. */
    public static boolean shiftPower(ServerPlayer p, int system, boolean up) {
        if (!(p.getVehicle() instanceof ShipEntity ship) || !p.isAlive() || !ship.isAlive() || !ship.engineer(p)
                || system < 0 || system >= PowerSystem.values().length) return false;
        if (charging(ship)) return false; // the World breaker has it all
        PowerRules.Sharing now = ship.power(), next = PowerRules.move(now, ship.powerWanted(), ship.stats().powerMade(), PowerSystem.values()[system], up);
        if (next.equals(now)) return false;
        ship.sharePower(next);
        return true;
    }

    /** Moves someone aboard to the next free seat. Whoever has the helm keeps it until they get off. */
    public static boolean nextSeat(ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity ship) || !p.isAlive()) return false;
        if (ship.seatOf(p) == 0) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.seat.helm_stays");
            return false;
        }
        release(p);
        if (ship.nextSeat(p)) return true;
        Notify.bar(p, Notify.Tone.NOTE, "voyage.seat.none_free");
        return false;
    }

    // ---- energy -----------------------------------------------------------------------------------------------

    /** The record of this very body, or empty for a Corsair or a stale copy. */
    public static Optional<ShipRecord> record(ShipEntity ship) {
        if (ship.owner() == null || !(ship.level() instanceof ServerLevel level)) return Optional.empty();
        return Voyage.Data.get(level.getServer()).ship(ship.owner()).filter(r -> r.current(ship.generation(), ship.getUUID()));
    }

    /** Hundredths of a unit in the tank. */
    public static int energy(ShipEntity ship) {
        return record(ship).map(ShipRecord::hundredths).orElse(0);
    }

    static void setEnergy(ShipEntity ship, int hundredths) {
        record(ship).ifPresent(r -> {
            ShipRecord next = r.withHundredths(hundredths);
            if (next.hundredths() != r.hundredths()) Voyage.Data.get(ship.level().getServer()).putShip(next);
            ship.syncEnergy(next.hundredths());
        });
    }

    /** What one use costs this ship, in hundredths: less with Power Monger, and for a friendly tool with Social Suave. */
    static int cost(ShipEntity ship, ShipPart part) {
        int e = ship.design().tool(part).energy();
        if (ship.owner() == null || !(ship.level() instanceof ServerLevel level)) return e;
        var server = level.getServer();
        return dev.primordia.core.voyage.StagePower.energy(e, part.standing() > 0 || dev.primordia.core.voyage.FriendlyTools.cheer(part) > 0, Deeds.holds(server, ship.owner(), dev.primordia.core.voyage.StagePower.POWER_MONGER), Deeds.holds(server, ship.owner(), dev.primordia.core.voyage.StagePower.SOCIAL_SUAVE));
    }

    /** One use is paid for and the tool cools down; the whole crew's belts show it. */
    static void spend(ShipEntity ship, ShipPart part) {
        var t = ship.design().tool(part);
        int cooldown = t.weapon() ? Math.max(1, (int) Math.round(t.cooldown() * ship.powered().cooldown())) : t.cooldown();
        if (t.weapon()) cooldown = dev.primordia.core.voyage.fight.AimRules.cooldown(cooldown, Marks.aimOf(ship)); // aimed at a system: 70% of the rate
        boolean gunner = Berths.pips(ship, dev.primordia.core.voyage.ship.CrewWork.Job.GUNNER) > 0 || ship.getPassengers().size() > 1;
        cooldown = Math.max(1, (int) Math.round(cooldown * ship.pilotBody().map(r -> dev.primordia.core.craft.CraftRules.toolWait(r.armed(), r.jobs(), gunner)).orElse(1.0)));
        setEnergy(ship, energy(ship) - cost(ship, part));
        switch (part) { // a tool for a city's people is no fright to it
            case SMALL_CHEER_RAY, CHEER_RAY, GRAND_CHEER_RAY, FIREWORKS, CROP_CIRCLER, MIND_WIPE, WORLD_WIPE -> { }
            default -> dev.primordia.neoforge.voyage.people.PlanetCities.toolUsed(ship);
        }
        long now = ship.level().getGameTime(), ready = now + cooldown;
        for (ShipPart p : ship.design().belt()) {
            // Guns share a trigger: the others wait this shot out too, unless they wait longer already.
            if (p != part && (!ship.design().waits(part, p) || ship.belt.readyAt.getOrDefault(p, 0L) >= ready)) continue;
            ship.belt.readyAt.put(p, ready);
            for (Entity e : ship.getPassengers())
                if (e instanceof ServerPlayer sp) Net.send(sp, new VoyagePayloads.ToolUsed(p.id, cooldown));
        }
    }

    /**
     * Somewhere that charges ships for free: the owner's town's Launch Pad, one of its outposts, or the Trade Post of an
     * empire that likes the town.
     */
    static boolean atPort(ServerLevel level, ShipEntity ship) {
        if (ship.owner() == null) return false;
        MinecraftServer server = level.getServer();
        Optional<Town> town = RivalCities.townOf(server, ship.owner());
        if (town.isEmpty()) return false;
        if (parkedHome(level, ship, town.get())) return true;
        if (dev.primordia.neoforge.voyage.headquarters.HqVisits.port(level, ship).map(e -> Empires.relation(server, town.get().id(), e).stance()).filter(Stance.ALLIED::equals).isPresent()) return true;
        for (Voyage.Site site : Empires.Data.get(server).sites.values()) {
            if (!site.dim().equals(Voyage.dim(level)) || !Voyage.parkedAt(ship, level, site.pos())) continue;
            Optional<String> empire = Empires.Data.get(server).planetOfPost(site.dim(), site.pos()).flatMap(p -> Empires.postEmpire(server, p));
            if (empire.isEmpty()) continue;
            Relation r = Empires.relation(server, town.get().id(), empire.get());
            if (r.stance() == Stance.ALLIED || Homes.partner(server, town.get().id(), empire.get()) || r.stance() != Stance.WAR && r.band().ordinal() >= Reputation.Band.FRIENDLY.ordinal()) return true;
        }
        return false;
    }

    /**
     * Somewhere that mends a ship: the owner's town's Launch Pad, one of its outposts or an ally's Trade Post, for nothing, or
     * the post of an empire that was paid to.
     */
    static boolean atDock(ServerLevel level, ShipEntity ship) {
        Optional<Town> town = ship.owner() == null ? Optional.empty() : RivalCities.townOf(level.getServer(), ship.owner());
        if (town.isEmpty()) return false;
        if (parkedHome(level, ship, town.get())) return true;
        return postAt(level, ship).map(e -> Empires.relation(level.getServer(), town.get().id(), e).stance())
                .filter(s -> s == Stance.ALLIED || ship.paidMending() && dev.primordia.core.voyage.EmpireRules.trades(s)).isPresent();
    }

    /** The empire whose Trade Post a ship is parked at. */
    static Optional<String> postAt(ServerLevel level, ShipEntity ship) {
        Empires.Data d = Empires.Data.get(level.getServer());
        for (Voyage.Site site : d.sites.values())
            if (site.dim().equals(Voyage.dim(level)) && Voyage.parkedAt(ship, level, site.pos()))
                return d.planetOfPost(site.dim(), site.pos()).flatMap(p -> Empires.postEmpire(level.getServer(), p));
        return dev.primordia.neoforge.voyage.headquarters.HqVisits.port(level, ship);
    }

    /** On the town's own pad or at one of its outposts. */
    static boolean parkedHome(ServerLevel level, ShipEntity ship, Town town) {
        Voyage.Data d = Voyage.Data.get(level.getServer());
        String dim = Voyage.dim(level);
        if (d.pad(town.id()).filter(s -> s.dim().equals(dim) && Voyage.parkedAt(ship, level, s.pos())).isPresent()) return true;
        for (Outpost o : d.outposts(town.id()).values())
            if (o.dim().equals(dim) && Voyage.parkedAt(ship, level, Outposts.pos(o))) return true;
        return false;
    }

    // ---- once a second and once a tick ------------------------------------------------------------------------

    /** Once a second: the tank fills where it can, and the Ward shield drains it while it is up. */
    static void second(ServerLevel level, ShipEntity ship) {
        Tinting.second(level, ship);
        Optional<ShipRecord> rec = record(ship);
        if (rec.isEmpty()) return;
        int had = rec.get().hundredths(), full = rec.get().full();
        boolean port = had < full && atPort(level, ship);
        boolean dry = had < full && !port && GloamStops.dry(ship); // nothing comes back by itself in the Gloam's space at war
        boolean day = had < full && !dry && level.dimensionType().hasSkyLight() && level.isDay() && level.canSeeSky(BlockPos.containing(ship.position()).above(2));
        // Anything spent since last second (a tool, a hop) starts the quiet spell again.
        if (ship.energyWas >= 0 && had < ship.energyWas) ship.spentAt = ship.tickCount;
        boolean charge = ship.owner() != null && Deeds.holds(level.getServer(), ship.owner(), dev.primordia.core.voyage.StagePower.GENTLE_GENERALIST);
        int now = BeltRules.recharge(had, full, port, day, ship.tickCount / 20, charge ? dev.primordia.core.voyage.StagePower.CHARGE_TIMES : 1);
        // Spore's energy comes back by itself: after a quiet spell the reactor fills the tank, twice as fast with a Star
        // scoop up high (parts-and-flight.md 2.2).
        if (now < full && !dry && StarTravel.quiet((ship.tickCount - ship.spentAt) / 20)) {
            boolean high = ship.design().has(ShipPart.FUEL_SCOOP) && (ship.getY() >= dev.primordia.core.voyage.ShipRules.SCOOP_ALTITUDE
                    || dev.primordia.neoforge.voyage.space.Deep.is(level));
            now = Math.min(full, now + StarTravel.recharge(ship.stats().powerMade(), high) * (charge ? dev.primordia.core.voyage.StagePower.CHARGE_TIMES : 1));
        }
        ship.specimen(ship.owner() != null && Deeds.holds(level.getServer(), ship.owner(), dev.primordia.core.voyage.StagePower.PRIME_SPECIMEN));
        // Mend: a still ship patches itself up a little, once the fight has been quiet a while. Never a crippled one: only a dock mends that.
        if (!ship.crippled() && ship.tickCount - ship.lastHit >= dev.primordia.core.voyage.StagePower.MEND_QUIET_SECONDS * 20
                && ship.getHealth() < ship.getMaxHealth() && ship.getDeltaMovement().lengthSqr() < 1e-3 && ship.owner() != null
                && Deeds.holds(level.getServer(), ship.owner(), dev.primordia.core.voyage.StagePower.SOCIAL_SUAVE))
            ship.heal(ship.getMaxHealth() * dev.primordia.core.voyage.StagePower.MEND_PER_SECOND / 100f);
        if (port && now - had >= BeltRules.UNIT && ship.getControllingPassenger() instanceof ServerPlayer p)
            Notify.bar(p, Notify.Tone.NEWS, "voyage.ship.charged", rec.get().stats().tank());
        boolean manned = ship.stationSeat() >= 0 && ship.works(ship.stationSeat()) && ship.getPassengers().stream().anyMatch(e -> e instanceof ServerPlayer && ship.seatOf(e) == ship.stationSeat())
                || ship.stationSeat() >= 0 && ship.pilotBody().filter(r -> dev.primordia.core.craft.CraftRules.engineHand(r.jobs())).isPresent(); // a pilot with an arm to spare sees to the engines too
        int engineer = Berths.pips(ship, dev.primordia.core.voyage.ship.CrewWork.Job.ENGINEER);
        // A raised Ward shield's pool refills after a quiet spell, shorter with someone good at the engines, by the power the SHIELD system runs on.
        if (ship.wardUp() && ship.shieldPool() < ship.shieldMax() && ship.tickCount - ship.lastHit > Combat.calmSeconds(manned || engineer >= dev.primordia.core.voyage.ship.CrewWork.STEADIES) * 20) {
            var run = ship.running();
            ship.setShieldPool(ship.shieldPool() + Combat.refill(ship.shieldMax(), dev.primordia.core.voyage.ship.PowerRules.share(run, ship.powerWanted(), dev.primordia.core.voyage.ship.PowerSystem.SHIELD),
                    dev.primordia.core.voyage.ship.PowerRules.boost(run, ship.powerWanted(), dev.primordia.core.voyage.ship.PowerSystem.SHIELD), ship.stats().refill()));
            if (ship.shieldPool() >= ship.shieldMax() / 2 && ship.getControllingPassenger() instanceof ServerPlayer p) FightLessons.done(p, FightLessons.Lesson.SHIELD);
        }
        if (AddOns.has(ship, dev.primordia.core.voyage.ship.AddOn.MENDER)) Interiors.workshop(ship);
        // Knocked-out pips come back, four times as fast with crew at the engine station, and faster again with an Engine room.
        ship.mendKnocks(ship.stats().has(dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM), manned, dev.primordia.core.voyage.ship.CrewWork.mends(engineer));
        if (ship.wardUp()) {
            double mending = ship.powered().mending();
            int cost = (int) Math.ceil(BeltRules.tool(ShipPart.WARD_SHIELD).energy() / mending);
            if (ship.getPassengers().isEmpty() || !ship.design().has(ShipPart.WARD_SHIELD)) ship.setWard(false);
            else if (now < cost) {
                ship.setWard(false);
                for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.DANGER, "voyage.tool.ward_out");
            } else {
                now -= cost;
                ship.spentAt = ship.tickCount;
                if (ship.getHealth() < ship.getMaxHealth() && ship.tickCount - ship.lastHit > VoidRules.WARD_CALM_SECONDS * 20) ship.heal((float) mending);
            }
        }
        setEnergy(ship, now);
        ship.energyWas = now;
    }

    /** Every tick: held tools keep working while their holder still sits there. */
    static void tick(ServerLevel level, ShipEntity ship) {
        Sculpting.tick(level, ship);
        locks(level, ship);
        Turrets.tick(level, ship);
        if (ship.belt.held.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, Held>> it = ship.belt.held.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Held h = e.getValue();
            if (!(level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p) || !p.isAlive() || p.getVehicle() != ship
                    || !ship.design().belt().contains(h.part) || !work(level, ship, p, h)) {
                letGo(level, ship, h);
                it.remove();
            }
        }
    }

    /** How the ship's power is shared out, or was before a World breaker took it all: what is saved. */
    static PowerRules.Sharing sharing(ShipEntity ship) {
        return ship.belt.held.values().stream().filter(h -> h.before != null).findFirst().map(h -> h.before).orElseGet(ship::power);
    }

    /** Whether a World breaker has the ship's power. */
    private static boolean charging(ShipEntity ship) {
        return ship.belt.held.values().stream().anyMatch(h -> h.before != null);
    }

    /** Every hand comes off the ship's tools. */
    static void letGoAll(ShipEntity ship) {
        if (ship.level() instanceof ServerLevel level) ship.belt.held.values().forEach(h -> letGo(level, ship, h));
        ship.belt.held.clear();
    }

    private static void letGo(ServerLevel level, ShipEntity ship, Held h) {
        if (h.before != null) ship.sharePower(h.before);
        h.before = null;
        if (h.tint != null) Tinting.show(level, h.tint); // what was painted before a pass was through
        if (h.target != null) Specimens.drop(h.target);
        h.target = null;
    }

    // ---- presses ----------------------------------------------------------------------------------------------

    /** A crew member pressed a button with this belt slot in hand. */
    public static void press(ServerPlayer p, int slot, boolean attack) {
        press(p, slot, attack, 0);
    }

    /** @param mode the Shaper's {@code Sculpt.Mode} by number, or which of its biomes the Tinter is to paint; no other tool has modes */
    public static void press(ServerPlayer p, int slot, boolean attack, int mode) {
        if (!(p.getVehicle() instanceof ShipEntity ship) || ship instanceof Voids.CorsairEntity || !ship.isAlive() || !p.isAlive()) return;
        release(p);
        ShipPart part = ship.design().onBelt(slot);
        if (part == null) return;
        var t = BeltRules.tool(part);
        boolean setDown = part == ShipPart.LIFT_BEAM && attack;
        if (t.weapon() != attack && !setDown) return;
        Optional<BeltRules.Refusal> no = refusal(p, ship, part);
        if (ship.crippled() && !setDown) no = Optional.of(BeltRules.Refusal.CRIPPLED);
        // A held tool that is still cooling starts by itself when it is ready.
        if (no.isPresent() && !(no.get() == BeltRules.Refusal.COOLING && t.held() && !setDown && part != ShipPart.WORLD_BREAKER)) {
            refuse(p, no.get(), part);
            return;
        }
        if (setDown) {
            if (Specimens.setDown(p, ship)) spend(ship, part);
            return;
        }
        if (t.held()) {
            Held h = new Held(part);
            if (part == ShipPart.LIFT_BEAM) {
                h.target = Specimens.under(p, ship);
                if (h.target == null) {
                    if (!Specimens.saysWhy(p, ship) && !Specimens.open(p, ship)) Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lift.nothing");
                    return;
                }
            }
            if (part == ShipPart.SHAPER) h.stroke = Sculpting.stroke(p, ship, dev.primordia.core.voyage.Sculpt.Mode.of(mode));
            if (part == ShipPart.TINTER && (h.tint = Tinting.stroke(p, (ServerLevel) ship.level(), mode)) == null) return;
            if (part == ShipPart.WORLD_BREAKER && (h.charge = WorldBreaker.start(p, ship)) == null) return;
            if (part == ShipPart.WORLD_BREAKER) {
                h.before = ship.power();
                ship.sharePower(PowerRules.all(dev.primordia.core.voyage.ship.PowerSystem.WEAPONS, ship.powerWanted(), ship.stats().powerMade()));
            }
            if (work((ServerLevel) ship.level(), ship, p, h)) ship.belt.held.put(p.getUUID(), h);
            else letGo((ServerLevel) ship.level(), ship, h);
            return;
        }
        boolean used = switch (part) {
            case SEEKER -> seek(p, ship);
            case STATIC_LANCE -> lance(p, ship);
            case GROUND_BOMB -> bomb(p, ship);
            case WARD_SHIELD -> {
                ship.setWard(!ship.wardUp());
                Notify.bar(p, Notify.Tone.NEWS, ship.wardUp() ? "voyage.tool.ward_up" : "voyage.tool.ward_down");
                sound(ship, SoundEvents.BEACON_POWER_SELECT, ship.wardUp() ? 1.4f : 0.8f);
                yield ship.wardUp(); // lowering it is free
            }
            case KINDLING -> Kiln.use(p, ship);
            case CLOUD_SEEDER, VAPORISER, EMBER_STRIKE, FROST_COMET, RAIN_BRINGER, DRY_WIND -> ClimateTools.use(p, ship, dev.primordia.core.voyage.Climate.Push.of(part).orElseThrow());
            case RIVER_LINE -> Sculpting.point(p, ship);
            case REPAIR_PACK -> patch(p, ship);
            case SMALL_CHEER_RAY, CHEER_RAY, GRAND_CHEER_RAY, FIREWORKS -> dev.primordia.neoforge.voyage.people.PeopleTools.cheer(p, ship, part);
            case CROP_CIRCLER -> dev.primordia.neoforge.voyage.people.PeopleTools.circle(p, ship);
            case MIND_WIPE, WORLD_WIPE -> dev.primordia.neoforge.voyage.people.PeopleTools.wipe(p, ship, part == ShipPart.WORLD_WIPE);
            case ENLARGER -> CreatureTools.enlarge(p, ship);
            case SPECIES_ENDER -> CreatureTools.end(p, ship);
            case SPECIES_SHAPER, SPECIES_MAKER -> CreatureTools.design(p, ship, part); // paid for once a species is made
            case SURVEY_SCANNER -> Voids.scan((ServerLevel) ship.level(), ship, p);
            default -> false;
        };
        if (used) spend(ship, part);
    }

    /** The Repair pack: a quarter of the hull at once, for a ship that lacks any. */
    private static boolean patch(ServerPlayer p, ShipEntity ship) {
        if (ship.getHealth() >= ship.getMaxHealth()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.pack_whole");
            return false;
        }
        ship.heal((float) (ship.getMaxHealth() * dev.primordia.core.voyage.ShipRules.PACK_MENDS));
        Notify.bar(p, Notify.Tone.NEWS, "voyage.tool.pack", Math.round(100 * ship.getHealth() / ship.getMaxHealth()));
        sound(ship, SoundEvents.ANVIL_USE, 1.3f);
        return true;
    }

    /** The button came up. */
    public static void release(ServerPlayer p) {
        if (!(p.getVehicle() instanceof ShipEntity ship)) return;
        Held h = ship.belt.held.remove(p.getUUID());
        if (h != null) letGo((ServerLevel) ship.level(), ship, h);
    }

    static Optional<BeltRules.Refusal> refusal(ServerPlayer p, ShipEntity ship, ShipPart part) {
        // The Ward shield can always be lowered, on an empty tank or a cooling switch.
        boolean lowering = part == ShipPart.WARD_SHIELD && ship.wardUp();
        return BeltRules.refusal(part, mayUse(p, ship, part), lowering ? BeltRules.UNIT : energy(ship),
                ship.level().getGameTime(), lowering ? 0 : ship.belt.readyAt.getOrDefault(part, 0L), part == null ? 0 : cost(ship, part));
    }

    private static void refuse(ServerPlayer p, BeltRules.Refusal why, ShipPart part) {
        switch (why) {
            case WRONG_SEAT -> Notify.bar(p, Notify.Tone.NOTE, BeltRules.tool(part).weapon() ? "voyage.tool.seat.weapon" : "voyage.tool.seat.tool");
            case CRIPPLED -> Notify.bar(p, Notify.Tone.DANGER, "voyage.tool.crippled");
            case NO_ENERGY -> Notify.bar(p, Notify.Tone.DANGER, "voyage.tool.no_energy", p.getVehicle() instanceof ShipEntity s ? s.design().called(part) : part.title);
            default -> { } // the belt shows the cooldown
        }
    }

    /** One tick of a held tool. False ends it. */
    private static boolean work(ServerLevel level, ShipEntity ship, ServerPlayer p, Held h) {
        if (h.part == ShipPart.LIFT_BEAM && !Specimens.pull(p, ship, h)) return false;
        Optional<BeltRules.Refusal> no = refusal(p, ship, h.part);
        if (no.isPresent()) {
            if (no.get() == BeltRules.Refusal.COOLING) return true;
            refuse(p, no.get(), h.part);
            return false;
        }
        // Paid for by the column, and it works every tick, so its cooldown is nothing to tell anyone.
        if (h.part == ShipPart.SHAPER) return Sculpting.work(level, ship, p, h.stroke);
        if (h.part == ShipPart.TINTER) return Tinting.work(level, ship, p, h.tint);
        if (h.part == ShipPart.WORLD_BREAKER) return WorldBreaker.work(level, ship, p, h.charge);
        switch (h.part) {
            case PULSE_CANNON -> fire(p, ship, h.part, ParticleTypes.END_ROD, SoundEvents.BLAZE_SHOOT, 1.6f);
            case BEAM -> fire(p, ship, h.part, BEAM_TRAIL, SoundEvents.BEACON_AMBIENT, 1.8f);
            case PARTICLE_BEAM -> fire(p, ship, h.part, PARTICLE_TRAIL, SoundEvents.BEACON_ACTIVATE, 1.4f);
            default -> { }
        }
        if (h.part.standing() < 0) Standing.toolUsed(p, h.part, ship.blockPosition(), false);
        spend(ship, h.part);
        return true;
    }

    private static void sound(ShipEntity ship, SoundEvent s, float pitch) {
        ship.level().playSound(null, ship.blockPosition(), s, SoundSource.PLAYERS, 0.6f, pitch);
    }

    // ---- weapons ----------------------------------------------------------------------------------------------

    /** Where a shot ends, and what it hits: null for nothing, or something it may not hurt. */
    public record Aim(Vec3 end, @Nullable LivingEntity target) {}

    /** The first thing on the line of a crew member's own look. Their client asks too, to mark it. */
    public static Aim aim(Player p, ShipEntity ship, double range) {
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f), far = eye.add(look.scale(range));
        HitResult wall = p.level().clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 end = wall.getType() == HitResult.Type.MISS ? far : wall.getLocation();
        var hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, new AABB(eye, end).inflate(1),
                e -> {
                    // A ship is hit where it has modules.
                    if (e instanceof ShipHitBox b) return b.isPickable() && b.getParent() != ship;
                    return e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != ship && !ship.hasPassenger(e) && !(e instanceof ShipEntity s && !s.isPickable());
                }, 0.4f);
        if (hit == null) {
            ShipEntity near = foeNear(p, ship, eye, end);
            return near == null ? new Aim(end, null) : new Aim(near.getBoundingBox().getCenter(), near);
        }
        return new Aim(hit.getLocation(), hit.getEntity() instanceof ShipHitBox b ? b.getParent() : (LivingEntity) hit.getEntity());
    }

    /** Whether a ship is one the player on this computer fights: set by the client, which isn't told whose quarrels are whose. */
    public static java.util.function.Predicate<ShipEntity> clientFoe = s -> false;

    /**
     * An enemy ship the line only just misses ({@link AimRules#miss}), or null. Both ships move, and a pilot sees the other
     * where it was a moment ago, so a good shot would often go by. Never one that is beaten or has no quarrel with the player.
     */
    @Nullable
    private static ShipEntity foeNear(Player p, ShipEntity ship, Vec3 eye, Vec3 end) {
        ShipEntity best = null;
        double least = Double.MAX_VALUE;
        for (Voids.CorsairEntity c : p.level().getEntitiesOfClass(Voids.CorsairEntity.class, new AABB(eye, end).inflate(12), c -> c != ship && c.isAlive() && foe(p, c))) {
            Vec3 middle = c.getBoundingBox().getCenter();
            double miss = AimRules.miss(eye.distanceTo(middle));
            boolean close = false;
            for (ShipHitBox b : c.getParts()) close |= b.isPickable() && b.getBoundingBox().inflate(miss).clip(eye, end).isPresent();
            if (!close || p.level().clip(new ClipContext(eye, middle, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
            double off = middle.subtract(eye).normalize().distanceToSqr(end.subtract(eye).normalize());
            if (off < least) {
                least = off;
                best = c;
            }
        }
        return best;
    }

    private static boolean foe(Player p, Voids.CorsairEntity c) {
        return p instanceof ServerPlayer sp ? c.hostileTo(sp) && !c.adrift() && !c.struck() && !c.leaving() && !c.gaveUp() : clientFoe.test(c);
    }

    /** A pulse or a tick of the Beam: a line of light from the ship to where it is aimed, and the hit. */
    private static void fire(ServerPlayer p, ShipEntity ship, ShipPart part, ParticleOptions trail, SoundEvent sound, float pitch) {
        var t = ship.design().tool(part);
        Aim a = aim(p, ship, t.range());
        for (Vec3 from : ship.muzzles(part)) Voids.trail((ServerLevel) ship.level(), from, a.end(), trail);
        sound(ship, sound, pitch);
        if (a.target() == null) {
            Vec3 eye = p.getEyePosition();
            ClimateTools.mark(p, ship, (ServerLevel) ship.level(), part.sideEffect(), ClimateTools.struck(ship.level(), eye, eye.add(p.getViewVector(1f).scale(t.range())), p));
            return;
        }
        if (mayHurt(p, ship, a.target())) {
            ClimateTools.mark(p, ship, (ServerLevel) ship.level(), part.sideEffect(), SideEffect.Hit.COMBATANT);
            Turrets.mark(ship, a.target());
            Strikes.hit(p, ship, a.target(), part, t.damage());
        } else Notify.bar(p, Notify.Tone.NOTE, HomeLimits.here((ServerLevel) ship.level()) ? "voyage.tool.barred_home" : "voyage.tool.barred");
    }

    /** A Seeker's lock in the making: what it is on, and the tick it started. */
    private record Lock(UUID target, long since) {}

    /** Starts a lock on what is nearest the middle of the crosshair: held there for {@link Combat#LOCK_TICKS}, a Seeker goes after it. Nothing is paid until then. */
    private static boolean seek(ServerPlayer p, ShipEntity ship) {
        LivingEntity best = lockable(p, ship);
        if (best == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.no_lock");
            return false;
        }
        ship.belt.locks.put(p.getUUID(), new Lock(best.getUUID(), ship.level().getGameTime()));
        Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.locking", best.getDisplayName());
        sound(ship, SoundEvents.NOTE_BLOCK_BIT.value(), 1.6f);
        return false; // paid for at the launch
    }

    /** Once a tick: a lock held long enough launches, one lost ends. */
    private static void locks(ServerLevel level, ShipEntity ship) {
        if (ship.belt.locks.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, Lock>> it = ship.belt.locks.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (!(level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p) || p.getVehicle() != ship || !p.isAlive() || ship.crippled()) {
                it.remove();
                continue;
            }
            LivingEntity now = lockable(p, ship);
            if (now == null || !now.getUUID().equals(e.getValue().target())) {
                it.remove();
                Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.lock_lost");
                continue;
            }
            if (level.getGameTime() - e.getValue().since() < Combat.lockTicks(now instanceof ShipEntity on ? on.stats().lock() : 100, ship.stats().aim(), AddOns.has(ship, dev.primordia.core.voyage.ship.AddOn.AIMING_SCOPE))) continue;
            it.remove();
            Optional<BeltRules.Refusal> no = refusal(p, ship, ShipPart.SEEKER);
            if (no.isPresent()) {
                // Another crew member's Seeker went first: this lock waits for the next one, quietly.
                if (no.get() != BeltRules.Refusal.COOLING) refuse(p, no.get(), ShipPart.SEEKER);
                continue;
            }
            Notify.bar(p, Notify.Tone.NEWS, "voyage.tool.locked_on", now.getDisplayName());
            if (launch(p, ship, ShipPart.SEEKER, now, p.getViewVector(1f).scale(0.8))) spend(ship, ShipPart.SEEKER);
        }
    }

    /** Breaks every Seeker lock on this ship: a boost shakes them off (parts-and-flight.md, section 4). */
    public static void shakeLocks(ShipEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        for (ShipEntity s : level.getEntitiesOfClass(ShipEntity.class, target.getBoundingBox().inflate(Combat.FARTHEST + 8)))
            s.belt.locks.values().removeIf(l -> l.target().equals(target.getUUID()));
    }

    /** What a crew member's crosshair is on, near enough its middle to lock: the nearest to the middle, in range and in sight. */
    @Nullable
    private static LivingEntity lockable(ServerPlayer p, ShipEntity ship) {
        double range = ship.design().tool(ShipPart.SEEKER).range();
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1f);
        LivingEntity best = null;
        double bestDot = 0.94; // about 20 degrees off the crosshair
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, eye).inflate(range),
                e -> e != ship && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand) && mayHurt(p, ship, e) && quarrel(p, e))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dot = to.normalize().dot(look);
            if (to.length() <= range && dot > bestDot && p.hasLineOfSight(e)) {
                bestDot = dot;
                best = e;
            }
        }
        return best;
    }

    /** The Static lance: a bolt of static where the crew member aims, harmless to hull and shield, that knocks a pip out (a pair knocks two). */
    private static boolean lance(ServerPlayer p, ShipEntity ship) {
        var t = ship.design().tool(ShipPart.STATIC_LANCE);
        Aim a = aim(p, ship, t.range());
        for (Vec3 from : ship.muzzles(ShipPart.STATIC_LANCE)) Voids.trail((ServerLevel) ship.level(), from, a.end(), ParticleTypes.ELECTRIC_SPARK);
        sound(ship, SoundEvents.TRIDENT_THUNDER.value(), 1.8f);
        if (!(a.target() instanceof ShipEntity hit)) return true; // it only troubles ships; a miss still spends the bolt
        if (mayHurt(p, ship, hit)) {
            Turrets.mark(ship, hit);
            Strikes.hit(p, ship, hit, ShipPart.STATIC_LANCE, Math.max(1, ship.design().guns(ShipPart.STATIC_LANCE).size()));
        }
        else Notify.bar(p, Notify.Tone.NOTE, "voyage.tool.barred");
        return true;
    }

    /** A ship's Ward shield pool has run dry: everyone aboard hears it, and the hull takes the rest. */
    static void shieldBroke(ShipEntity ship) {
        sound(ship, SoundEvents.SHIELD_BREAK, 0.8f);
        for (Entity e : ship.getPassengers()) if (e instanceof ServerPlayer sp) Notify.bar(sp, Notify.Tone.DANGER, "voyage.tool.ward_broke");
        if (ship.getControllingPassenger() instanceof ServerPlayer p) FightLessons.show(p, FightLessons.Lesson.SHIELD);
    }

    /**
     * A Static lance struck a ship: sparks. A Corsair with its engines stopped limps while its shield holds and is adrift
     * once the shield is down too, for terms (B1 step 4); one that can't be disabled (a colony raid's) gives
     * up its cargo as before.
     */
    static void lanced(ServerLevel level, ShipEntity ship, net.minecraft.world.damagesource.DamageSource by) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, ship.getX(), ship.getY() + 1, ship.getZ(), 20, 1, 0.6, 1, 0.3);
        if (!(ship instanceof Voids.CorsairEntity c) || !c.enginesOut()) return;
        ServerPlayer sp = by.getEntity() instanceof ServerPlayer p ? p : null;
        if (c.canDisable()) c.checkAdrift(sp);
        else c.giveUp(sp);
    }

    private static boolean bomb(ServerPlayer p, ShipEntity ship) {
        return launch(p, ship, ShipPart.GROUND_BOMB, null, new Vec3(ship.getDeltaMovement().x * 0.3, -0.2, ship.getDeltaMovement().z * 0.3));
    }

    private static boolean launch(ServerPlayer p, ShipEntity ship, ShipPart part, @Nullable LivingEntity target, Vec3 speed) {
        if (target != null) Turrets.mark(ship, target);
        // A pair of launchers sends two missiles. A struck ship can't be hurt again at once, so the first carries what both do.
        boolean gone = false;
        for (Vec3 from : ship.muzzles(part)) {
            ShotEntity s = SHOT.get().create(ship.level());
            if (s == null) break;
            s.arm(part, p, ship, target);
            if (gone) s.damage = 0;
            s.moveTo(from.x, Math.min(from.y, ship.getY() + 1) - 0.4, from.z);
            s.setDeltaMovement(speed);
            gone |= ship.level().addFreshEntity(s);
        }
        if (!gone) return false;
        sound(ship, part == ShipPart.SEEKER ? SoundEvents.FIREWORK_ROCKET_LAUNCH : SoundEvents.DISPENSER_LAUNCH, 0.8f);
        return true;
    }

    /** A Seeker on its way to what it locked, or a Ground bomb falling. Never saved. */
    public static class ShotEntity extends Entity {
        private ShipPart part = ShipPart.GROUND_BOMB;
        @Nullable private ServerPlayer shooter;
        @Nullable private ShipEntity ship;
        @Nullable private LivingEntity target;
        private int life = 200;
        /** What it does where it hits, by the launcher it left; 0 for the second of a pair. */
        private float damage;

        public ShotEntity(EntityType<?> type, Level level) {
            super(type, level);
            noPhysics = true;
        }

        void arm(ShipPart part, ServerPlayer shooter, ShipEntity ship, @Nullable LivingEntity target) {
            this.part = part;
            this.shooter = shooter;
            this.ship = ship;
            this.target = target;
            damage = ship.design().tool(part).damage();
        }

        @Override
        protected void defineSynchedData(SynchedEntityData.Builder b) {}

        @Override
        public void tick() {
            super.tick();
            if (!(level() instanceof ServerLevel level)) return;
            if (--life <= 0 || shooter == null || shooter.isRemoved() || ship == null || part == ShipPart.SEEKER && (target == null || !target.isAlive() || target.level() != level)) {
                level.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 6, 0.1, 0.1, 0.1, 0.02);
                discard();
                return;
            }
            Vec3 v = getDeltaMovement();
            if (part == ShipPart.SEEKER) {
                Vec3 to = target.getBoundingBox().getCenter().subtract(position());
                v = v.lerp(to.normalize().scale(1.3), 0.35);
                if (to.length() <= Math.max(1.4, target.getBbWidth())) {
                    if (damage > 0) ClimateTools.mark(shooter, ship, level, part.sideEffect(), SideEffect.Hit.COMBATANT);
                    if (damage > 0 && mayHurt(shooter, ship, target)) Strikes.hit(shooter, ship, target, part, damage);
                    burst(level);
                    return;
                }
            } else v = v.add(0, -0.06, 0);
            Vec3 next = position().add(v);
            HitResult wall = level.clip(new ClipContext(position(), next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
            boolean struck = part == ShipPart.GROUND_BOMB && !level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().expandTowards(v),
                    e -> e.isAlive() && e != ship && !ship.hasPassenger(e)).isEmpty();
            if (wall.getType() != HitResult.Type.MISS || struck) {
                ClimateTools.mark(shooter, ship, level, part.sideEffect(), wall.getType() == HitResult.Type.MISS ? SideEffect.Hit.COMBATANT : ClimateTools.struck(level, position(), next, this));
                if (wall.getType() != HitResult.Type.MISS) setPos(wall.getLocation());
                if (part == ShipPart.GROUND_BOMB) detonate(level, position(), shooter, ship);
                burst(level);
                return;
            }
            setPos(next);
            setDeltaMovement(v);
            level.sendParticles(part == ShipPart.SEEKER ? ParticleTypes.SOUL_FIRE_FLAME : ParticleTypes.SMOKE, getX(), getY(), getZ(), 3, 0.05, 0.05, 0.05, 0.01);
        }

        private void burst(ServerLevel level) {
            level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(), getZ(), part == ShipPart.SEEKER ? 1 : 4, 0.6, 0.3, 0.6, 0);
            level.playSound(null, blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1f, 1.1f);
            discard();
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }

        @Override
        protected void readAdditionalSaveData(CompoundTag tag) {}

        @Override
        protected void addAdditionalSaveData(CompoundTag tag) {}
    }

    /**
     * A Ground bomb goes off: it hurts the creatures and ships in reach that its shooter may hurt. Blocks break only with
     * the server's {@code shipWeaponsBreakBlocks}, and never on the home world, on claimed land, whoever owns it,
     * nor in an empire's city.
     */
    static void detonate(ServerLevel level, Vec3 at, ServerPlayer shooter, ShipEntity ship) {
        double r = BeltRules.tool(ShipPart.GROUND_BOMB).range();
        dev.primordia.neoforge.voyage.people.PlanetCities.struck(level, at.x, at.z, shooter);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r), e -> mayHurt(shooter, ship, e) && quarrel(shooter, e))) {
            float dmg = BeltRules.bombDamage(Math.sqrt(e.getBoundingBox().distanceToSqr(at)));
            if (dmg > 0) Strikes.hit(shooter, ship, e, ShipPart.GROUND_BOMB, dmg);
        }
        boolean breaks = forTestsBreakBlocks != null ? forTestsBreakBlocks : PrimordiaConfig.get(PrimordiaConfig.SHIP_WEAPONS_BREAK_BLOCKS);
        if (!breaks || HomeLimits.here(level) || dev.primordia.neoforge.voyage.people.PlanetCities.empires(level, at.x, at.z)) return;
        level.explode(shooter, null, new ExplosionDamageCalculator() {
            @Override
            public boolean shouldBlockExplode(Explosion ex, BlockGetter g, BlockPos pos, BlockState state, float power) {
                return Claims.ownerAt(level.getServer(), level.dimension(), pos).isEmpty();
            }

            @Override
            public boolean shouldDamageEntity(Explosion ex, Entity e) {
                return false; // done above, by our own rules
            }

            @Override
            public float getKnockbackMultiplier(Entity e) {
                return 0;
            }
        }, at.x, at.y, at.z, 2.5f, false, Level.ExplosionInteraction.TNT);
    }

    // ---- what a weapon may hurt -------------------------------------------------------------------------------

    /**
     * Whether a crew member's ship weapon may hurt this. Corsairs and monsters always. What belongs to a player only in a
     * war between the two towns with PvP on, never your own side's. A tribe's or a city's own people only in a siege.
     * Anything else unless it stands on land that protects its animals from you. On the home world only monsters and Corsairs.
     */
    public static boolean mayHurt(ServerPlayer p, ShipEntity ship, LivingEntity e) {
        return mayTouch(p, ship, e) && (!(e.level() instanceof ServerLevel level) || !HomeLimits.here(level) || HomeLimits.target(e));
    }

    /** As {@link #mayHurt}, for the tools that aren't weapons: those have their own rules for the home world. */
    static boolean mayTouch(ServerPlayer p, ShipEntity ship, LivingEntity e) {
        if (!e.isAlive() || e.isSpectator() || e == ship || ship.hasPassenger(e)) return false;
        if (e instanceof Voids.CorsairEntity) return true;
        MinecraftServer server = p.server;
        Optional<UUID> owner = playerBehind(server, e);
        if (owner.isPresent()) {
            boolean own = ownSide(server, p.getUUID(), owner.get()) || ship.owner() != null && ownSide(server, ship.owner(), owner.get());
            return BeltRules.mayHurtOwned(own, atWar(server, p.getUUID(), owner.get()), pvp(server));
        }
        if (e instanceof CreatureEntity c && c.groupOwner().isPresent()) return Sieges.fightable(server, e, p);
        if (e instanceof Enemy) return true;
        return Claims.may(p, e.level().dimension(), e.blockPosition(), ClaimAction.HURT_ANIMALS);
    }

    /** Not an empire's ship that has no quarrel with this player: only a shot aimed at one hits it, never a blast or a lock. */
    static boolean quarrel(ServerPlayer p, LivingEntity e) {
        return !(e instanceof Voids.CorsairEntity c) || c.hostileTo(p);
    }

    /** A ship left with nobody aboard is safe from other players while nobody of its owner's town is there to answer. */
    static boolean spared(MinecraftServer server, ShipEntity ship, @Nullable Entity by) {
        // While its pilot is inside a prize, no player can hurt their ship: a pilot who is away can't defend it (boarding design 7).
        if (by != null && playerBehind(server, by).isPresent() && Boarding.pilotAboard(server, ship)) return true;
        if (ship.owner() == null || by == null || playerBehind(server, by).isEmpty() || !ship.getPassengers().isEmpty() || !Rides.inside(ship).isEmpty()) return false;
        Set<UUID> side = new HashSet<>();
        RivalCities.townOf(server, ship.owner()).ifPresent(town -> side.addAll(RivalCities.members(server, town)));
        side.add(ship.owner());
        return !Climates.anyOnline(server, side);
    }

    /** The player something belongs to: themselves, a ship's or creature's owner, or the leader of a town's vehicle or folk. */
    static Optional<UUID> playerBehind(MinecraftServer server, Entity e) {
        if (e instanceof Player pl) return Optional.of(pl.getUUID());
        if (e instanceof ShipEntity s) return Optional.ofNullable(s.owner());
        if (e instanceof VehicleEntity v) return v.owner() != null ? Optional.of(v.owner()) : leader(server, v.town());
        if (e instanceof CreatureEntity c && c.groupOwner().isPresent()) return leader(server, c.groupOwner().get().id());
        return e instanceof OwnableEntity o ? Optional.ofNullable(o.getOwnerUUID()) : Optional.empty();
    }

    private static Optional<UUID> leader(MinecraftServer server, @Nullable UUID town) {
        if (town == null) return Optional.empty();
        Optional<UUID> t = dev.primordia.neoforge.civ.TownSavedData.get(server).all().stream().filter(x -> x.id().equals(town)).map(Town::leader).findFirst();
        return t.isPresent() ? t : dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(town).map(dev.primordia.core.tribe.Tribe::chief);
    }

    static boolean ownSide(MinecraftServer server, UUID a, UUID b) {
        if (Teams.allied(server, a, b)) return true;
        Optional<Town> t = RivalCities.townOf(server, a);
        return t.isPresent() && RivalCities.members(server, t.get()).contains(b);
    }

    private static boolean atWar(MinecraftServer server, UUID a, UUID b) {
        Optional<Town> x = RivalCities.townOf(server, a), y = RivalCities.townOf(server, b);
        return x.isPresent() && y.isPresent() && TownWars.switchOn() && TownWars.war(server, x.get().id(), y.get().id()).isPresent();
    }

    static boolean pvp(MinecraftServer server) {
        return forTestsPvp != null ? forTestsPvp : PrimordiaConfig.creaturePvp() && server.isPvpAllowed();
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsSecond(ShipEntity ship) {
        second((ServerLevel) ship.level(), ship);
    }

    /** A tool is ready again at once, as if its cooldown had passed. */
    /** Whether anyone aboard is holding a tool down. */
    public static boolean forTestsHolding(ShipEntity ship) {
        return !ship.belt.held.isEmpty();
    }

    public static void forTestsReady(ShipEntity ship) {
        ship.belt.readyAt.clear();
    }

    public static void forTestsDetonate(ServerPlayer p, ShipEntity ship, Vec3 at) {
        detonate((ServerLevel) ship.level(), at, p, ship);
    }

    /** A ship with a record and energy for a player, as the pad would make it, wherever a test wants it. */
    public static ShipEntity forTestsShip(ServerPlayer p, ServerLevel level, BlockPos at, dev.primordia.core.voyage.ship.ShipLayout d) {
        ShipEntity s = Voyage.SHIP.get().create(level);
        ShipRecord r = ShipRecord.fresh(p.getUUID(), d).withBody(s.getUUID());
        r = r.withEnergy(r.stats().tank());
        s.setUp(d, p.getUUID(), r.generation());
        s.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        Voyage.Data.get(level.getServer()).putShip(r);
        level.addFreshEntity(s);
        return s;
    }
}
