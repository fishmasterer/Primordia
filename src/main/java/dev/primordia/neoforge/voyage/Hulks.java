package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.voyage.ShipRecord;
import dev.primordia.core.voyage.VoidRules;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Salvage: an enemy ship that is brought down is sometimes left adrift as a hulk. Whoever beat it, or one of their team,
 * claims it, crippled, for their hangar or strips it for what it teaches. The first to choose decides.
 */
public final class Hulks {
    private Hulks() {}

    public static final DeferredHolder<EntityType<?>, EntityType<HulkEntity>> HULK = Voyage.ENTITIES.register("hulk",
            () -> EntityType.Builder.<HulkEntity>of(HulkEntity::new, MobCategory.MISC).sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(2).build("hulk"));

    /** How often a beaten ship is left as a hulk, and how long it lasts, in seconds. */
    private static final double CHANCE = 0.25;
    private static final int LASTS = 300;
    /** How near a player has to be to its hull to board it, and how far they go before it asks again. */
    private static final double REACH = 12, AWAY = 24;
    /** A mark among a player's finds: the first Gloam ship they beat has been left to them. */
    private static final String FIRST_GLOAM = "hulk:gloam";

    /** Set by tests in place of the chance, or null. */
    @Nullable public static Double forTestsChance;

    static void register(IEventBus modBus) {
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(HULK.get(), ShipEntity.createAttributes().build()));
    }

    /** A player beat this ship: it may be left where it was. The first Gloam ship always is. */
    static Optional<HulkEntity> beaten(ServerLevel level, ShipEntity ship, boolean gloam, ServerPlayer by) {
        Voyage.Data d = Voyage.Data.get(level.getServer());
        boolean first = gloam && !d.drives(by.getUUID()).contains(FIRST_GLOAM);
        if (!first && level.getRandom().nextDouble() >= (forTestsChance != null ? forTestsChance : CHANCE)) return Optional.empty();
        if (first) d.addDrive(by.getUUID(), FIRST_GLOAM);
        return leave(level, ship.position(), ship.getYRot(), ship.design(), by);
    }

    static Optional<HulkEntity> leave(ServerLevel level, Vec3 at, float yaw, ShipLayout design, ServerPlayer by) {
        return leave(level, at, yaw, design, by.getUUID());
    }

    /** The same for someone who may not be online. */
    static Optional<HulkEntity> leave(ServerLevel level, Vec3 at, float yaw, ShipLayout design, UUID by) {
        HulkEntity h = HULK.get().create(level);
        if (h == null) return Optional.empty();
        h.dress(design);
        h.by = by;
        h.moveTo(at.x, at.y, at.z, yaw, 0);
        level.addFreshEntity(h);
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(by);
        if (p != null) Notify.chat(p, Notify.Tone.NEWS, "voyage.hulk.left", design.name());
        return Optional.of(h);
    }

    /** Shows a player what can be done with a hulk, if it is theirs to decide. */
    static void open(ServerPlayer p, HulkEntity h) {
        if (!h.isFor(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hulk.not_yours");
            return;
        }
        Prizes.Offer o = h.prize == null ? null : Prizes.offer(p, p.serverLevel(), h.position(), h.prize);
        Net.send(p, new VoyagePayloads.Hulk(h.getId(), h.design().encode(), Hangars.room(p), Prizes.teaches(h.design(), Voyage.found(p)).orElse(""), h.left,
                o == null ? "" : Prizes.buyer(o), o == null ? 0 : o.price()));
    }

    /** What becomes of a hulk. */
    public enum Choice { CLAIM, STRIP, SELL }

    public static boolean decide(ServerPlayer p, int id, boolean claim) {
        return decide(p, id, claim ? Choice.CLAIM : Choice.STRIP);
    }

    /** Claims, strips or sells a hulk; only a ship taken by boarding sells. Whether it was done; then the hulk is gone. */
    public static boolean decide(ServerPlayer p, int id, Choice choice) {
        boolean claim = choice == Choice.CLAIM;
        if (!(p.level().getEntity(id) instanceof HulkEntity h) || h.isRemoved()) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hulk.gone");
            return false;
        }
        if (!h.isFor(p) || !h.near(p, REACH) || !Voyage.mayPilot(p)) {
            Notify.bar(p, Notify.Tone.NOTE, h.isFor(p) ? h.near(p, REACH) ? "voyage.pad.finish_civilization" : "voyage.hulk.too_far" : "voyage.hulk.not_yours");
            return false;
        }
        if (claim && !Hangars.room(p)) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.hail.no.yard_hangar");
            return false;
        }
        if (choice == Choice.SELL && h.prize == null) return false;
        ServerLevel level = p.serverLevel();
        h.discard();
        if (choice == Choice.SELL) {
            Prizes.sell(p, level, h.position(), h.prize, h.design().name());
            level.playSound(null, h.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1, 0.7f);
            return true;
        }
        if (claim) {
            Hangars.arrive(p, ShipRecord.fresh(p.getUUID(), h.design()).withCrippled(true).withOwed(dev.primordia.core.voyage.ship.ShipCost.of(h.design()))); // nobody paid for it, so it scraps for nothing
            Notify.chat(p, Notify.Tone.NEWS, "voyage.hulk.claimed", h.design().name());
            level.playSound(null, h.blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1, 0.7f);
        } else {
            if (h.prize != null) {
                if (!Prizes.taught(p, h.prize, h.design())) Notify.chat(p, Notify.Tone.NOTE, "voyage.prize.stripped_none"); // its cargo is theirs already
            } else {
                Optional<ModuleVariant> v = Prizes.teaches(h.design(), Voyage.found(p)).flatMap(dev.primordia.core.voyage.ship.Modules::get);
                if (v.isPresent()) {
                    Voyage.Data.get(p.server).addDrive(p.getUUID(), v.get().unlock());
                    Notify.chat(p, Notify.Tone.NEWS, "voyage.hulk.stripped", v.get().name());
                } else {
                    VoidRules.corsairLoot(Voids.random(level)).forEach((item, n) -> p.getInventory().placeItemBackInInventory(Voids.stack(item, n)));
                    Notify.chat(p, Notify.Tone.NOTE, "voyage.hulk.scrap");
                }
            }
            dev.primordia.neoforge.progress.SpaceParts.teach(p);
            level.sendParticles(ParticleTypes.EXPLOSION, h.getX(), h.getY() + 0.5, h.getZ(), 3, 0.8, 0.4, 0.8, 0);
            level.playSound(null, h.blockPosition(), SoundEvents.ANVIL_DESTROY, SoundSource.BLOCKS, 0.8f, 0.8f);
        }
        NeoForge.EVENT_BUS.post(new DeedEvent(p, claim ? DeedEvent.HULK_CLAIMED : DeedEvent.HULK_STRIPPED, ""));
        return true;
    }

    /**
     * A dead ship. It hangs still in the Deep, and over a planet it comes down slowly until it lies on the ground, so it
     * can be reached on foot too. Nothing harms it and nobody flies it. Never saved: it is nobody's yet.
     */
    public static class HulkEntity extends ShipEntity {
        @Nullable private UUID by;
        /** What it is worth, if it was taken by boarding: only then does anyone buy it. */
        @Nullable Prizes.Prize prize;
        private int left = LASTS;
        /** Who has been asked since they came near. */
        private final Set<UUID> asked = new HashSet<>();

        public HulkEntity(EntityType<? extends ShipEntity> type, Level level) {
            super(type, level);
        }

        boolean isFor(ServerPlayer p) {
            if (prize != null) return p.getUUID().equals(by) || prize.party().contains(p.getUUID()); // whoever took it, not their whole team
            return by != null && Hangars.together(p.server, by, p.getUUID());
        }

        boolean near(ServerPlayer p, double reach) {
            Entity at = p.getVehicle() instanceof ShipEntity s ? s : p;
            return at.level() == level() && distanceToHull(at.position()) <= reach * reach;
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }

        @Override
        public InteractionResult interact(Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer p) open(p, this);
            return InteractionResult.sidedSuccess(level().isClientSide);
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

        @Override
        public void travel(Vec3 input) {
            if (level().isClientSide || !isAlive()) return;
            setDeltaMovement(Deep.is(level()) ? Vec3.ZERO : new Vec3(0, -0.06, 0));
            move(MoverType.SELF, getDeltaMovement());
        }

        @Override
        protected void onSecond(ServerLevel level) {
            if (--left <= 0) {
                level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(), 3, 0.8, 0.4, 0.8, 0);
                discard();
                return;
            }
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1, getZ(), 2, 0.8, 0.3, 0.8, 0.01);
            // A pilot who comes alongside is asked at once; on foot they use it.
            for (ServerPlayer p : level.players()) {
                if (!near(p, AWAY)) asked.remove(p.getUUID());
                else if (p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p && near(p, REACH - 2) && isFor(p) && asked.add(p.getUUID())) open(p, this);
            }
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            return source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurt(source, amount);
        }

        @Override
        public void die(DamageSource source) {
            discard();
        }

        @Override
        public void addAdditionalSaveData(CompoundTag tag) {}

        @Override
        public void readAdditionalSaveData(CompoundTag tag) {}
    }
}
