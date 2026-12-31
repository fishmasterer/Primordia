package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.VoidRules;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.core.voyage.fight.FleetRules;
import dev.primordia.core.voyage.fight.SpacingRules;
import dev.primordia.core.voyage.fight.StopRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The allied fleet, as Spore's: an ally sends each pilot of the town a ship by itself once they ally, stronger the larger
 * the empire is. It follows them on every planet and through every star's space, and fights whatever fights them. A
 * pilot has room for as many as {@link dev.primordia.core.voyage.Ranks#fleet} says; a new one takes the place of the
 * one with the weakest guns. One shot down is gone, and costs a little standing; its empire can be asked for another.
 *
 * <p>For many players: the pilots about one place share {@link FleetRules#MOST_FRIENDS} such ships, one each at least.
 */
public final class EmpireShips {
    private EmpireShips() {}

    public static final DeferredHolder<EntityType<?>, EntityType<AllyShip>> ALLY_SHIP = Voyage.ENTITIES.register("ally_ship",
            () -> EntityType.Builder.<AllyShip>of(AllyShip::new, MobCategory.MISC).sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(1).build("ally_ship"));

    private static final ServerScoped<Map<UUID, AllyShip>> escorts = ServerScoped.of(HashMap::new); // memory-only: a Knight's escort, while it flies
    private static final ServerScoped<Map<UUID, Map<String, AllyShip>>> flying = ServerScoped.perPlayer(HashMap::new); // memory-only: the ship comes back when its pilot next lands

    static void register(IEventBus modBus) {
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(ALLY_SHIP.get(), ShipEntity.createAttributes().add(Attributes.FOLLOW_RANGE, 64).build()));
    }

    /** Once a second for each player: a new ally sends its ship, those they have join them, and they leave when the alliance is over. */
    static void second(ServerPlayer p) {
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        Town town = Voyage.town(p).orElse(null);
        String mine = p.getUUID() + "|";
        java.util.Set<String> allies = new java.util.TreeSet<>();
        if (town != null) {
            var ours = Relations.ledger(p.server).relationsOf(Side.town(town.id()));
            if (ours.entrySet().stream().anyMatch(x -> x.getKey().is(Empire.SIDE) && x.getValue().stance() == Stance.ALLIED))
                for (String id : EmpireRealms.everyone(p.server).keySet()) {
                    var r = ours.get(Empire.side(id));
                    if (r != null && r.stance() == Stance.ALLIED) allies.add(id);
                }
        }
        if (d.sent.removeIf(k -> k.startsWith(mine) && !allies.contains(k.substring(mine.length())))) d.setDirty();
        for (String id : allies) {
            Empire e = Empires.get(id).orElse(null);
            if (e == null || StarInfluence.snubbed(p.server, town.id(), id) || !d.sent.add(mine + id)) continue;
            d.setDirty();
            if (!d.lent.contains(mine + id)) lend(p, id, e);
        }
        if (town != null && GloamPeace.grounded(p.server, town.id())) {
            // At peace with the Gloam they stay at home. They are still lent, and come back when it is over.
            for (String id : List.copyOf(flying(p).keySet())) sendHome(p, id);
            return;
        }
        int place = 0, share = -1;
        for (String key : List.copyOf(d.lent)) {
            if (!key.startsWith(mine)) continue;
            if (share < 0) share = FleetRules.friends(pilots(p, d));
            String id = key.substring(mine.length());
            if (place++ < share) second(p, d, town, key, id);
            else sendHome(p, id); // more pilots came: it waits its turn
        }
        guests(p, d, town, mine, allies, place);
    }

    /** In the Gloam's space at war every ally sends a ship for the trip, {@link StopRules#ALLIES} in all, over the fleet's limit. One lost comes again after the next dawn. */
    private static void guests(ServerPlayer p, EmpireRealms.Data d, @Nullable Town town, String mine, java.util.Set<String> allies, int place) {
        boolean stop = town != null && GloamStops.at(p).isPresent();
        if (stop) for (String id : allies) {
            if (place >= StopRules.ALLIES) break;
            Empire e = Empires.get(id).orElse(null);
            if (e == null || StarInfluence.snubbed(p.server, town.id(), id) || d.lent.contains(mine + id) || java.util.Objects.equals(d.shipLost.get(mine + id), WorldClock.day(p.server))) continue;
            place++;
            AllyShip s = flying(p).get(id);
            if (s != null && s.isAlive() && !s.isRemoved() && s.level() == p.level() && s.distanceTo(p) < 96) continue;
            join(p, id, e).ifPresent(g -> g.guest = true);
        }
        for (var x : List.copyOf(flying(p).entrySet())) if (x.getValue().guest && (!stop || !allies.contains(x.getKey()))) sendHome(p, x.getKey());
    }

    /** The allied ships that fight beside this town's pilots here, the oldest first. */
    static List<AllyShip> beside(ServerLevel level, UUID town) {
        List<AllyShip> out = new java.util.ArrayList<>();
        for (ServerPlayer p : level.players())
            if (Voyage.town(p).filter(t -> t.id().equals(town)).isPresent())
                for (AllyShip s : flying(p).values()) if (s.isAlive() && !s.isRemoved() && s.level() == level && s.distanceTo(p) <= FleetRules.TAKES_WITHIN) out.add(s);
        out.sort(java.util.Comparator.comparingInt(Entity::getId));
        return out;
    }

    /** The allied ship that takes this interceptor on itself, or null for one that is left to the pilots: the oldest ship takes the oldest. */
    @Nullable
    static AllyShip takes(Voids.CorsairEntity c, ServerLevel level) {
        if (c.against == null || !c.intercepting()) return null;
        List<AllyShip> allies = beside(level, c.against).stream().filter(a -> a.distanceTo(c) <= VoidRules.CORSAIR_LEASH).toList();
        if (allies.isEmpty()) return null;
        long before = level.getEntitiesOfClass(Voids.CorsairEntity.class, c.getBoundingBox().inflate(FleetRules.TAKES_WITHIN), o -> o.getId() < c.getId() && c.against.equals(o.against) && o.intercepting()).size();
        return before < allies.size() ? allies.get((int) before) : null;
    }

    /** How many pilots with allied ships are about the same place as this one, themselves among them. */
    private static int pilots(ServerPlayer p, EmpireRealms.Data d) {
        String here = EmpireFleets.place(p.level(), p.position());
        return (int) p.serverLevel().players().stream().filter(o -> !o.isSpectator() && d.lent.stream().anyMatch(k -> k.startsWith(o.getUUID() + "|"))
                && EmpireFleets.place(o.level(), o.position()).equals(here)).count();
    }

    /** An ally's ship joins a pilot's fleet. In a full one it takes the place of the ship with the weakest guns. */
    static void lend(ServerPlayer p, String empireId, Empire e) {
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        String mine = p.getUUID() + "|";
        List<String> had = new java.util.ArrayList<>(d.lent.stream().filter(k -> k.startsWith(mine) && !k.equals(mine + empireId)).map(k -> k.substring(mine.length())).toList());
        had.sort(java.util.Comparator.comparingInt(id -> Empires.get(id).map(o -> EmpireDeals.tier(p.server, id, o)).orElse(0)));
        while (had.size() >= Deeds.fleet(p)) {
            String weakest = had.remove(0);
            d.lent.remove(mine + weakest);
            sendHome(p, weakest);
            Notify.chat(p, Notify.Tone.NOTE, "voyage.hail.ship_room", Empires.get(weakest).map(Empire::name).orElse(weakest));
        }
        d.lent.add(mine + empireId);
        d.setDirty();
        Notify.chat(p, Notify.Tone.NEWS, "voyage.hail.ship", e.name());
    }

    private static void second(ServerPlayer p, EmpireRealms.Data d, @Nullable Town town, String key, String empireId) {
        Empire e = Empires.get(empireId).orElse(null);
        if (town == null || e == null || Empires.relation(p.server, town.id(), empireId).stance() != Stance.ALLIED && !OwnPlaces.hired(p, town.id(), empireId)) {
            d.lent.remove(key);
            d.setDirty();
            sendHome(p, empireId);
            if (e != null) Notify.chat(p, Notify.Tone.NOTE, "voyage.hail.ship_home", e.name());
            return;
        }
        AllyShip s = flying(p).get(empireId);
        boolean first = s != null && s.isAlive() && !s.isRemoved() && s.level() == p.level() && s.distanceTo(p) < 96;
        String other = empireId + SECOND;
        if (!Homes.union(p.server, town.id(), empireId)) sendHome(p, other);
        else if (first) {
            AllyShip o = flying(p).get(other);
            if (o == null || !o.isAlive() || o.isRemoved() || o.level() != p.level() || o.distanceTo(p) >= 96) join(p, other, e);
        }
        if (first) return;
        if (Planets.entryAt(p.level()).isEmpty() && !Deep.is(p.level()) || p.isSpectator() || !p.isAlive()) return;
        join(p, empireId, e);
    }

    /** What the second ship of a Union is known by beside its first. */
    private static final String SECOND = "#2";

    private static String lender(String key) {
        return key.endsWith(SECOND) ? key.substring(0, key.length() - SECOND.length()) : key;
    }

    /** The ship comes down out of the sky beside its pilot, in place of the one it had. */
    static Optional<AllyShip> join(ServerPlayer p, String empireId, Empire e) {
        AllyShip old = flying(p).get(empireId);
        float well = old == null ? 1 : old.getHealth() / old.getMaxHealth(); // one that caught up is as hurt as it was
        if (old != null && !old.isRemoved()) old.discard(); // only this one: a Union's other ship flies on
        ServerLevel level = p.serverLevel();
        AllyShip s = ALLY_SHIP.get().create(level);
        if (s == null) return Optional.empty();
        s.pilot = p.getUUID();
        s.lender = lender(empireId);
        s.dress(EmpireYards.offers(level.getServer(), s.lender, e).get(0));
        s.strength = FleetRules.allyStrength(EmpireDeals.tier(level.getServer(), s.lender, e));
        java.util.Objects.requireNonNull(s.getAttribute(Attributes.MAX_HEALTH)).setBaseValue(s.getMaxHealth() * s.strength);
        s.setHealth(Math.max(1, s.getMaxHealth() * well));
        s.setCustomName(Notify.text("voyage.hail.ship_name", e.name()));
        s.colour = new DustParticleOptions(new Vector3f((e.colour() >> 16 & 255) / 255f, (e.colour() >> 8 & 255) / 255f, (e.colour() & 255) / 255f), 1.2f);
        double a = SpacingRules.angle(Math.PI / 4, flying(p).size(), FleetRules.MOST_FRIENDS); // each comes down in a place of its own
        s.moveTo(p.getX() + Math.cos(a) * 14, Deep.is(level) ? p.getY() + 6 : Math.min(p.getY() + 14, level.getMaxBuildHeight() - 12), p.getZ() + Math.sin(a) * 14, 0, 0);
        level.addFreshEntity(s);
        flying(p).put(empireId, s);
        return Optional.of(s);
    }

    /** Whether a player's escort is still flying: one at a time. */
    static boolean escorted(ServerPlayer p) {
        AllyShip s = escorts.get().get(p.getUUID());
        return s != null && !s.isRemoved();
    }

    /**
     * The Knight's power: a ship like the pilot's own joins them beside their ship for a while, over the fleet's limit.
     * Never saved, and it goes when the time is up.
     */
    static Optional<AllyShip> escort(ServerPlayer p, ShipEntity ship, int ticks) {
        ServerLevel level = p.serverLevel();
        AllyShip s = ALLY_SHIP.get().create(level);
        if (s == null) return Optional.empty();
        s.pilot = p.getUUID();
        s.dress(ship.design());
        s.setCustomName(Notify.text("voyage.power.escort_name", p.getName().getString()));
        s.moveTo(ship.getX() + 6, Math.min(ship.getY() + 4, level.getMaxBuildHeight() - 12), ship.getZ() + 6, 0, 0);
        s.lifeTicks = ticks; // it leaves by its own count, and is never saved, so a restart can't leave it for good
        if (!level.addFreshEntity(s)) return Optional.empty();
        escorts.get().put(p.getUUID(), s);
        return Optional.of(s);
    }

    /**
     * An ally's ship that comes along on a flight, in its own colour. Each stop has one of its own. False if the pilot's own escort is out: that one
     * stays, as there is one to a pilot.
     */
    static boolean along(ServerPlayer p, ShipEntity ship, int ticks, net.minecraft.network.chat.Component name, int rgb) {
        AllyShip had = escorts.get().get(p.getUUID());
        if (had != null && !had.isRemoved()) {
            if (!had.along) return false;
            had.discard();
        }
        Optional<AllyShip> s = escort(p, ship, ticks);
        s.ifPresent(a -> {
            a.along = true;
            a.setCustomName(name);
            a.colour = new DustParticleOptions(new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f), 1.2f);
        });
        return s.isPresent();
    }

    /** An empire's ship to escort: it comes down beside the pilot and keeps by them, and fights nothing. */
    static Optional<AllyShip> convoy(ServerPlayer p, String empireId, Empire e) {
        ServerLevel level = p.serverLevel();
        AllyShip s = ALLY_SHIP.get().create(level);
        if (s == null) return Optional.empty();
        s.pilot = p.getUUID();
        s.lender = empireId;
        s.convoy = true;
        s.dress(EmpireYards.offers(level.getServer(), empireId, e).get(0));
        s.setCustomName(Notify.text("voyage.escort.ship_name", e.name()));
        s.colour = new DustParticleOptions(new Vector3f((e.colour() >> 16 & 255) / 255f, (e.colour() >> 8 & 255) / 255f, (e.colour() & 255) / 255f), 1.2f);
        s.moveTo(p.getX() + 8, Math.min(p.getY() + 4, level.getMaxBuildHeight() - 12), p.getZ() + 8, 0, 0);
        level.addFreshEntity(s);
        return Optional.of(s);
    }

    private static Map<String, AllyShip> flying(ServerPlayer p) {
        return flying.get().computeIfAbsent(p.getUUID(), k -> new HashMap<>());
    }

    /** Whether this empire's ship flies with a pilot now. */
    static boolean flies(ServerPlayer p, String empireId) {
        AllyShip s = flying(p).get(empireId);
        return s != null && s.isAlive() && !s.isRemoved();
    }

    static void sendHome(ServerPlayer p, String empireId) {
        AllyShip s = flying(p).remove(empireId);
        if (s != null && !s.isRemoved()) s.discard();
        if (!empireId.endsWith(SECOND)) sendHome(p, empireId + SECOND);
    }

    /**
     * An ally's ship. It circles its pilot, and what it fights at a distance: Corsairs, war parties and monsters near
     * them. Nobody boards it and no player's blow lands on it. Never saved.
     */
    public static class AllyShip extends ShipEntity {
        @Nullable UUID pilot;
        private String lender = "";
        /** Ticks until it leaves, for an escort; -1 for a lent ship, which stays while its lender lends it. */
        int lifeTicks = -1;
        /** A ship being escorted ({@link Escorts}), not one lent to fight. */
        boolean convoy;
        /** Sent only for the trip through the Gloam's space. */
        boolean guest;
        /** One that a union's ally sends along ({@link EndingGifts}), not the pilot's own power. */
        boolean along;
        /** Its hull and guns against an ordinary ship's. */
        double strength = 1;
        private DustParticleOptions colour = new DustParticleOptions(new Vector3f(0.5f, 0.9f, 0.8f), 1.2f);
        @Nullable private LivingEntity foe;
        private double orbit;
        private int cooldown, alone;

        public AllyShip(EntityType<? extends ShipEntity> type, Level level) {
            super(type, level);
            orbit = level.getRandom().nextDouble() * Math.PI * 2;
        }

        /** The empire whose ship it is. */
        String lender() {
            return lender;
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }

        @Override
        public boolean shouldShowName() {
            return true;
        }

        @Override
        public InteractionResult interact(Player player, InteractionHand hand) {
            return InteractionResult.PASS;
        }

        @Nullable
        @Override
        public LivingEntity getControllingPassenger() {
            return null;
        }

        @Override
        protected boolean canAddPassenger(Entity passenger) {
            return false;
        }

        @Nullable
        private ServerPlayer pilot() {
            return pilot != null && level() instanceof ServerLevel sl && sl.getPlayerByUUID(pilot) instanceof ServerPlayer p && p.isAlive() ? p : null;
        }

        private boolean hostile(LivingEntity e) {
            return e.isAlive() && (e instanceof Voids.CorsairEntity c && c.hostileTo(pilot()) || e instanceof Enemy || e.getPersistentData().contains(Empires.TAG_PARTY));
        }

        @Override
        public void travel(Vec3 input) {
            if (level().isClientSide || !isAlive()) return;
            LivingEntity by = foe != null ? foe : pilot();
            Vec3 want = new Vec3(0, 0.4, 0); // nobody to follow: climb away
            if (by != null) {
                // The pilot's fleet shares one circle and one clock, so its ships stay evenly spread on it.
                List<AllyShip> fleet = flying.get().getOrDefault(pilot, Map.of()).values().stream().filter(s -> s.isAlive() && s.level() == level()).toList();
                int slot = fleet.indexOf(this);
                orbit = slot < 0 ? orbit + 0.03 : SpacingRules.angle(level().getGameTime() % 100_000 * 0.03, slot, fleet.size());
                double out = foe != null ? VoidRules.CORSAIR_ORBIT : 8;
                if (slot >= 0) out = Math.min(SpacingRules.ring(out, fleet.size(), SpacingRules.clear(Spacing.half(this), Spacing.half(this))), VoidRules.CORSAIR_RANGE * 0.8);
                Vec3 d = by.position().add(Math.cos(orbit) * out, 7, Math.sin(orbit) * out).subtract(position());
                want = d.length() < 1 ? Vec3.ZERO : d.normalize().scale(Math.min(foe != null ? 0.55 : 1.2, d.length() * 0.1));
                Vec3 face = foe != null ? foe.position().subtract(position()) : want;
                if (face.horizontalDistanceSqr() > 1e-4) setYRot((float) Math.toDegrees(Math.atan2(-face.x, face.z)));
                yBodyRot = getYRot();
            }
            want = Spacing.steer(this, want, foe != null ? 0.55 : 1.2, foe);
            if (!Deep.is(level()) && getY() >= VoyageRules.ceiling(level().getMaxBuildHeight()) && want.y > 0) want = new Vec3(want.x, 0, want.z);
            setDeltaMovement(getDeltaMovement().lerp(want, 0.1));
            move(MoverType.SELF, getDeltaMovement());
        }

        @Override
        public void tick() {
            super.tick();
            if (!(level() instanceof ServerLevel sl)) return;
            if (lifeTicks >= 0 && tickCount >= lifeTicks) {
                discard();
                return;
            }
            if (foe != null && (!hostile(foe) || foe.level() != sl || distanceTo(foe) > VoidRules.CORSAIR_LEASH)) foe = null;
            if (foe != null && --cooldown <= 0 && distanceTo(foe) <= VoidRules.CORSAIR_RANGE && hasLineOfSight(foe)) {
                cooldown = VoidRules.CORSAIR_FIRE_TICKS;
                Voids.pulse(sl, this, foe, colour, sl.damageSources().mobAttack(this), (float) (VoidRules.CORSAIR_DAMAGE * strength) * Voids.toughness(foe));
            }
        }

        @Override
        protected void onSecond(ServerLevel level) {
            ServerPlayer p = pilot();
            if (p == null) {
                if (++alone > VoidRules.CORSAIR_PATIENCE) discard();
                return;
            }
            alone = 0;
            if (convoy) return;
            // The interceptor that is after this ship comes first: it is the one it took on.
            for (Voids.CorsairEntity c : level.getEntitiesOfClass(Voids.CorsairEntity.class, getBoundingBox().inflate(VoidRules.CORSAIR_LEASH), c -> c.intercepting() && c.hostileTo(p) && getUUID().equals(c.quarry))) foe = c;
            if (foe != null) return;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(VoidRules.CORSAIR_RANGE), this::hostile))
                if (foe == null || e.distanceToSqr(p) < foe.distanceToSqr(p)) foe = e;
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            return !(source.getEntity() instanceof Player) && super.hurt(source, amount);
        }

        @Override
        public void die(DamageSource source) {
            if (!level().isClientSide && !isRemoved() && !dead && pilot() != null && convoy) Escorts.lost(pilot(), this);
            else if (!level().isClientSide && !isRemoved() && !dead && pilot() != null && !lender.isEmpty()) { // the Knight's escort has no lender to tell
                EmpireRealms.Data d = EmpireRealms.Data.get(pilot().server);
                d.shipLost.put(pilot + "|" + lender, WorldClock.day(pilot().server));
                d.lent.remove(pilot + "|" + lender);
                flying(pilot()).values().remove(this);
                sendHome((ServerPlayer) pilot(), lender); // a Union's other ship goes with it, until one is sent again
                d.setDirty();
                // A lent ship lost is a deal broken: the lender remembers it.
                ServerPlayer by = pilot();
                Voyage.town(by).ifPresent(t -> Standing.feel(by.server, t.id(), lender, dev.primordia.core.voyage.EmpireDeeds.DEAL_BROKEN, 1, by));
                Notify.chat(pilot(), Notify.Tone.DANGER, "voyage.hail.ship_lost");
            }
            super.die(source);
        }

        @Override
        public void addAdditionalSaveData(CompoundTag tag) {}

        @Override
        public void readAdditionalSaveData(CompoundTag tag) {}
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static Optional<AllyShip> forTestsJoin(ServerPlayer p, String empireId) {
        return join(p, empireId, Empires.get(empireId).orElseThrow());
    }

    /** Every allied ship of this pilot's gone. */
    public static void forTestsHome(ServerPlayer p) {
        for (String id : List.copyOf(flying(p).keySet())) sendHome(p, id);
    }

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    public static List<String> forTestsFleet(ServerPlayer p) {
        return lent(p);
    }

    /** The empires whose ships are in a pilot's fleet, in order. */
    static List<String> lent(ServerPlayer p) {
        String mine = p.getUUID() + "|";
        return EmpireRealms.Data.get(p.server).lent.stream().filter(k -> k.startsWith(mine)).map(k -> k.substring(mine.length())).toList();
    }

    public static Optional<AllyShip> forTestsFlying(ServerPlayer p, String empireId) {
        return Optional.ofNullable(flying(p).get(empireId)).filter(s -> !s.isRemoved());
    }

    /** Whether it has found this to fight. */
    public static boolean forTestsFights(AllyShip s, LivingEntity e) {
        s.onSecond((ServerLevel) s.level());
        return s.foe == e;
    }
}
