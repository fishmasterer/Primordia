package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.VoidRules;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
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

/** The ship an ally lends a pilot: it follows them on every planet they land on and fights whatever fights them. */
public final class EmpireShips {
    private EmpireShips() {}

    public static final DeferredHolder<EntityType<?>, EntityType<AllyShip>> ALLY_SHIP = Voyage.ENTITIES.register("ally_ship",
            () -> EntityType.Builder.<AllyShip>of(AllyShip::new, MobCategory.MISC).sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(1).build("ally_ship"));

    private static final ServerScoped<Map<UUID, AllyShip>> escorts = ServerScoped.of(HashMap::new); // memory-only: a Knight's escort, while it flies
    private static final ServerScoped<Map<UUID, Map<String, AllyShip>>> flying = ServerScoped.perPlayer(HashMap::new); // memory-only: the ship comes back when its pilot next lands

    static void register(IEventBus modBus) {
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(ALLY_SHIP.get(), ShipEntity.createAttributes().add(Attributes.FOLLOW_RANGE, 64).build()));
    }

    /** Once a second for each player: their ally's ship joins them on a planet, and leaves when the alliance is over. */
    static void second(ServerPlayer p) {
        EmpireRealms.Data d = EmpireRealms.Data.get(p.server);
        String mine = p.getUUID() + "|";
        for (String key : List.copyOf(d.lent)) if (key.startsWith(mine)) second(p, d, key, key.substring(mine.length()));
    }

    private static void second(ServerPlayer p, EmpireRealms.Data d, String key, String empireId) {
        Town town = Voyage.town(p).orElse(null);
        Empire e = Empires.get(empireId).orElse(null);
        if (town == null || e == null || Empires.relation(p.server, town.id(), empireId).stance() != Stance.ALLIED) {
            d.lent.remove(key);
            d.setDirty();
            sendHome(p, empireId);
            if (e != null) Notify.chat(p, Notify.Tone.NOTE, "voyage.hail.ship_home", e.name());
            return;
        }
        AllyShip s = flying(p).get(empireId);
        if (s != null && s.isAlive() && !s.isRemoved() && s.level() == p.level() && s.distanceTo(p) < 96) return;
        if (Planets.entryAt(p.level()).isEmpty() || p.isSpectator() || !p.isAlive() || d.shipLost.getOrDefault(key, -1L) == WorldClock.day(p.server)) return;
        join(p, empireId, e);
    }

    /** The ship comes down out of the sky beside its pilot, in place of the one it had. */
    static Optional<AllyShip> join(ServerPlayer p, String empireId, Empire e) {
        sendHome(p, empireId);
        ServerLevel level = p.serverLevel();
        AllyShip s = ALLY_SHIP.get().create(level);
        if (s == null) return Optional.empty();
        s.pilot = p.getUUID();
        s.lender = empireId;
        s.dress(EmpireYards.offers(level.getServer(), empireId, e).get(0));
        s.setCustomName(Notify.text("voyage.hail.ship_name", e.name()));
        s.colour = new DustParticleOptions(new Vector3f((e.colour() >> 16 & 255) / 255f, (e.colour() >> 8 & 255) / 255f, (e.colour() & 255) / 255f), 1.2f);
        s.moveTo(p.getX() + 10, Math.min(p.getY() + 14, level.getMaxBuildHeight() - 12), p.getZ() + 10, 0, 0);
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

    static void sendHome(ServerPlayer p, String empireId) {
        AllyShip s = flying(p).remove(empireId);
        if (s != null && !s.isRemoved()) s.discard();
    }

    /**
     * An ally's ship. It circles its pilot, and what it fights at a distance: Corsairs, war parties and monsters near
     * them. Nobody boards it and no player's blow lands on it. Never saved; shot down, it is back the next day.
     */
    public static class AllyShip extends ShipEntity {
        @Nullable UUID pilot;
        private String lender = "";
        /** Ticks until it leaves, for an escort; -1 for a lent ship, which stays while its lender lends it. */
        int lifeTicks = -1;
        /** A ship being escorted ({@link Escorts}), not one lent to fight. */
        boolean convoy;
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
                orbit += 0.03;
                double out = foe != null ? VoidRules.CORSAIR_ORBIT : 8;
                Vec3 d = by.position().add(Math.cos(orbit) * out, 7, Math.sin(orbit) * out).subtract(position());
                want = d.length() < 1 ? Vec3.ZERO : d.normalize().scale(Math.min(foe != null ? 0.55 : 1.2, d.length() * 0.1));
                Vec3 face = foe != null ? foe.position().subtract(position()) : want;
                if (face.horizontalDistanceSqr() > 1e-4) setYRot((float) Math.toDegrees(Math.atan2(-face.x, face.z)));
                yBodyRot = getYRot();
            }
            if (getY() >= VoyageRules.ceiling(level().getMaxBuildHeight()) && want.y > 0) want = new Vec3(want.x, 0, want.z);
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
                Voids.pulse(sl, this, foe, colour, sl.damageSources().mobAttack(this), VoidRules.CORSAIR_DAMAGE);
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
            if (foe != null || convoy) return;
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

    public static Optional<AllyShip> forTestsFlying(ServerPlayer p, String empireId) {
        return Optional.ofNullable(flying(p).get(empireId)).filter(s -> !s.isRemoved());
    }

    /** Whether it has found this to fight. */
    public static boolean forTestsFights(AllyShip s, LivingEntity e) {
        s.onSecond((ServerLevel) s.level());
        return s.foe == e;
    }
}
