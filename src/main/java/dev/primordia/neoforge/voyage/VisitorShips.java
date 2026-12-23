package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import net.minecraft.server.level.ServerLevel;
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
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * The ship of the Visitors (wild events, brief L): a small built-in design with nobody at the helm, drawn by the
 * Voyage ship renderer. It flies where its event sends it, ignores players, takes no harm, and tells its event when
 * anyone strikes it. Never saved.
 */
public final class VisitorShips {
    private VisitorShips() {}

    public static final DeferredHolder<EntityType<?>, EntityType<VisitorShip>> VISITOR_SHIP = Voyage.ENTITIES.register("visitor_ship",
            () -> EntityType.Builder.<VisitorShip>of(VisitorShip::new, MobCategory.MISC).sized(1.7f, 1.2f).clientTrackingRange(16).updateInterval(1).build("visitor_ship"));

    private static final int HULL = 0xB8C4D0, TRIM = 0x5FE0C8;

    static void register(IEventBus modBus) {
        modBus.addListener((EntityAttributeCreationEvent e) -> e.put(VISITOR_SHIP.get(), ShipEntity.createAttributes().build()));
    }

    public static class VisitorShip extends ShipEntity {
        @Nullable private Vec3 goal;
        private double speed = 0.5;
        @Nullable private Consumer<Player> struck;

        public VisitorShip(EntityType<? extends ShipEntity> type, Level level) {
            super(type, level);
        }

        /** Puts on its look: call once, before it is added to the world. */
        public void dressUp() {
            dress(ShipLayout.starter(Hull.DART).withName("Visitors").withPaint(HULL, TRIM));
        }

        /** Flies towards {@code to} at {@code blocksPerTick}, and stops there. */
        public void flyTo(Vec3 to, double blocksPerTick) {
            goal = to;
            speed = blocksPerTick;
        }

        @Nullable
        public Vec3 goal() {
            return goal;
        }

        /** Whether it has come within a block of where it was sent. */
        public boolean arrived() {
            return goal == null || position().distanceToSqr(goal) < 1;
        }

        /** Called with whoever strikes it. */
        public void onStruck(Consumer<Player> c) {
            struck = c;
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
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

        @Override
        public void travel(Vec3 input) {
            if (level().isClientSide || !isAlive()) return;
            Vec3 want = Vec3.ZERO;
            if (goal != null) {
                Vec3 d = goal.subtract(position());
                want = d.length() < 0.2 ? Vec3.ZERO : d.normalize().scale(Math.min(speed, d.length() * 0.2));
                if (d.horizontalDistanceSqr() > 0.25) setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
                yBodyRot = getYRot();
            }
            setDeltaMovement(getDeltaMovement().lerp(want, 0.15));
            noPhysics = true; // it flies through leaves and over hills on its own course
            move(MoverType.SELF, getDeltaMovement());
        }

        @Override
        protected void onSecond(ServerLevel level) {
            // Not a ship of anyone's: none of the Voyage upkeep runs on it.
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            Entity by = source.getEntity();
            if (by instanceof Player p && struck != null) struck.accept(p);
            return false;
        }
    }
}
