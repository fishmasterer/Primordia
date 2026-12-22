package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipDesign;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipRules;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * A ship's body (space-stage-plan.md section 6): an entity you step into, like a boat, made from the owner's ship
 * record at their team's Launch Pad. Only the owner takes the helm, and only with {@code VOYAGE_PILOT}; teammates of
 * any land stage ride along. W flies where the pilot looks, S backs off, A and D turn, jump climbs, and with no input
 * it hovers. With nobody at the helm it settles gently to the ground. Sneak-use by the owner opens the bay.
 *
 * <p>The crew works the tools on its belt ({@link ShipTools}): the owner at the helm uses them all, the first passenger
 * is the gunner and the second the operator. If it is destroyed, its cargo drops where it fell, the creatures
 * aboard get out, and the
 * record remembers the wreck, so the pad can make it again for half the cost.
 */
public class ShipEntity extends LivingEntity {
    private static final EntityDataAccessor<String> DATA_HULL = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_DESIGN = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.STRING);
    /**
     * The owner, sent to every client. The pilot's own client moves the ship, so it has to know whose ship this is:
     * without it no client took the helm, the server waited for one, and the ship never left the pad.
     */
    private static final EntityDataAccessor<java.util.Optional<UUID>> DATA_OWNER = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Float> DATA_THRUST = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.FLOAT);

    /** Hundredths of a unit in the tank, whether the Ward shield is up, and the bay slots creatures take: for the crew's belts. */
    private static final EntityDataAccessor<Integer> DATA_ENERGY = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_WARD = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_LOAD = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.INT);

    /** The belt's cooldowns and who holds what (server). */
    final ShipTools.State belt = new ShipTools.State();

    /** Client: whether the local pilot holds jump. Set by the client setup; the server never asks. */
    public static BooleanSupplier climbKey = () -> false;
    /** Set by the client: whether no screen is open (so the chart isn't asked for over itself). */
    public static BooleanSupplier noScreen = () -> false;
    /** Client side: the tick after which holding climb at the clouds may ask for the chart again. */
    private int askAgain;

    private Hull hull = Hull.DART;
    private ShipDesign design = ShipDesign.starter(Hull.DART);
    private ShipRules.Stats stats = ShipRules.stats(design);
    /** Seconds flown above the clouds with a Star scoop, toward its next unit (not saved: a minute at most). */
    int scooped;
    @Nullable private UUID owner;
    private int generation;
    private final SimpleContainer bay = new SimpleContainer(54);

    public ShipEntity(EntityType<? extends ShipEntity> type, Level level) {
        super(type, level);
        applyHull(false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes()
                .add(Attributes.MAX_HEALTH, Hull.DART.hull)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    // ---- the record -------------------------------------------------------------------------------------------

    public Hull hull() {
        return hull;
    }

    /** What the owner built at the Ship Editor: the hull and what is in its slots. */
    public ShipDesign design() {
        return design;
    }

    public ShipRules.Stats stats() {
        return stats;
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public int generation() {
        return generation;
    }

    public SimpleContainer bay() {
        return bay;
    }

    /** Sets who and what this body is (server), with a full hull. */
    void setUp(Hull h, UUID owner, int generation) {
        setUp(ShipDesign.starter(h), owner, generation);
    }

    /** Sets who and what this body is (server), with a full hull. */
    void setUp(ShipDesign d, UUID owner, int generation) {
        this.owner = owner;
        entityData.set(DATA_OWNER, java.util.Optional.ofNullable(owner));
        this.generation = generation;
        setDesign(d);
        applyHull(true);
    }

    /**
     * A refit in place (server): the body takes the new design, keeps the share of hull it had, and anything the new
     * bay has no room for falls beside it.
     */
    void refit(ShipDesign d) {
        float share = getMaxHealth() <= 0 ? 1 : getHealth() / getMaxHealth();
        setDesign(d);
        applyHull(false);
        setHealth(Math.max(1, share * getMaxHealth()));
        for (int i = itemSlots(); i < bay.getContainerSize(); i++) {
            ItemStack s = bay.removeItemNoUpdate(i);
            if (!s.isEmpty()) spawnAtLocation(s, 0.5f);
        }
        while (getPassengers().size() > stats.seats()) getPassengers().get(getPassengers().size() - 1).stopRiding();
    }

    private void setDesign(ShipDesign d) {
        design = d;
        hull = d.hull();
        stats = ShipRules.stats(d);
        entityData.set(DATA_HULL, hull.id);
        entityData.set(DATA_DESIGN, d.encode());
    }

    private void applyHull(boolean fresh) {
        var hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(stats.hull());
        if (fresh) setHealth(stats.hull());
        refreshDimensions();
    }

    /** How bright the engines burn, 0 to 1 (synced for the renderer). */
    public float thrust() {
        return entityData.get(DATA_THRUST);
    }

    /** Hundredths of a unit in the tank, as the crew sees it. */
    public int energyShown() {
        return entityData.get(DATA_ENERGY);
    }

    void syncEnergy(int hundredths) {
        entityData.set(DATA_ENERGY, hundredths);
    }

    public boolean wardUp() {
        return entityData.get(DATA_WARD);
    }

    public void setWard(boolean up) {
        entityData.set(DATA_WARD, up);
    }

    /** The bay slots the creatures aboard take, as the crew sees it. */
    public int loadShown() {
        return entityData.get(DATA_LOAD);
    }

    void syncLoad(int slots) {
        entityData.set(DATA_LOAD, slots);
    }

    /** The bay slots left for items: the design's, less what the creatures aboard take. */
    int itemSlots() {
        return dev.primordia.core.voyage.SpecimenRules.itemSlots(stats.rows() * 9, Specimens.used(this));
    }

    /** Moves the stacks aboard to the front, so the last slots are free for {@code slots} more of creature. */
    void packBay(int slots) {
        int keep = itemSlots() - slots, free = 0;
        for (int i = Math.max(0, keep); i < bay.getContainerSize(); i++) {
            if (bay.getItem(i).isEmpty()) continue;
            while (free < keep && !bay.getItem(free).isEmpty()) free++;
            if (free >= keep) return; // the caller checked the room, so this doesn't happen
            bay.setItem(free, bay.removeItemNoUpdate(i));
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(DATA_HULL, Hull.DART.id);
        b.define(DATA_DESIGN, "");
        b.define(DATA_OWNER, java.util.Optional.empty());
        b.define(DATA_THRUST, 0f);
        b.define(DATA_ENERGY, 0);
        b.define(DATA_WARD, false);
        b.define(DATA_LOAD, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_OWNER.equals(key) && level().isClientSide) owner = entityData.get(DATA_OWNER).orElse(null);
        if (DATA_HULL.equals(key) && level().isClientSide) {
            hull = Hull.byId(entityData.get(DATA_HULL)).orElse(Hull.DART);
            if (design.hull() != hull) design = ShipDesign.starter(hull);
            stats = ShipRules.stats(design);
            applyHull(false);
        }
        if (DATA_DESIGN.equals(key) && level().isClientSide) {
            ShipDesign.decode(entityData.get(DATA_DESIGN)).ifPresent(d -> {
                design = d;
                hull = d.hull();
                stats = ShipRules.stats(d);
                applyHull(false);
            });
        }
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        var f = ShipMesh.frame(hull == null ? Hull.DART : hull);
        return EntityDimensions.scalable((float) (f.hw() * 2 + 0.6), 1.2f);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Hull", hull.id);
        tag.putString("Design", design.encode());
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("Generation", generation);
        NonNullList<ItemStack> items = NonNullList.withSize(bay.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) items.set(i, bay.getItem(i));
        CompoundTag b = new CompoundTag();
        ContainerHelper.saveAllItems(b, items, registryAccess());
        tag.put("Bay", b);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        Hull saved = Hull.byId(tag.getString("Hull")).orElse(Hull.DART);
        setDesign(ShipDesign.decode(tag.getString("Design")).orElse(ShipDesign.starter(saved)));
        applyHull(false);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        entityData.set(DATA_OWNER, java.util.Optional.ofNullable(owner));
        generation = tag.getInt("Generation");
        super.readAdditionalSaveData(tag);
        NonNullList<ItemStack> items = NonNullList.withSize(bay.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("Bay"), items, registryAccess());
        for (int i = 0; i < items.size(); i++) bay.setItem(i, items.get(i));
    }

    // ---- boarding ---------------------------------------------------------------------------------------------

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!isAlive()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        ServerPlayer sp = (ServerPlayer) player;
        boolean mine = sp.getUUID().equals(owner);
        if (player.isSecondaryUseActive()) {
            if (mine) openBay(sp);
            else Notify.bar(sp, Notify.Tone.NOTE, "voyage.ship.only_owner_bay");
            return InteractionResult.CONSUME;
        }
        Voyage.boardRefusal(sp, this).ifPresentOrElse(key -> Notify.bar(sp, Notify.Tone.DANGER, key), () -> {
            sp.startRiding(this);
            if (mine && !Voyage.mayPilot(sp)) Notify.bar(sp, Notify.Tone.NEWS, "voyage.ship.cannot_pilot_yet");
        });
        return InteractionResult.CONSUME;
    }

    void openBay(ServerPlayer p) {
        int rows = stats.rows();
        if (rows == 0) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.ship.no_hold");
            return;
        }
        MenuType<ChestMenu> type = switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
        int open = itemSlots();
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ChestMenu(type, id, inv, bay, rows) {
            {
                // The creatures aboard stand in the last slots: shown there, never taken or covered.
                for (int i = open; i < rows * 9; i++) {
                    var was = slots.get(i);
                    ItemStack pane = Specimens.marker(ShipEntity.this, rows * 9 - 1 - i);
                    var held = new net.minecraft.world.inventory.Slot(new SimpleContainer(pane), 0, was.x, was.y) {
                        @Override
                        public boolean mayPlace(ItemStack s) {
                            return false;
                        }

                        @Override
                        public boolean mayPickup(Player who) {
                            return false;
                        }
                    };
                    held.index = i;
                    slots.set(i, held);
                }
            }

            @Override
            public boolean stillValid(Player who) {
                return isAlive() && who.distanceToSqr(ShipEntity.this) < 64 && itemSlots() == open;
            }
        }, Notify.text("voyage.ship.bay", design.name())));
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().size() < stats.seats();
    }

    /** The pilot: the owner, aboard, allowed to fly. Anyone else aboard only rides. */
    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        for (Entity e : getPassengers())
            if (e instanceof Player p && p.getUUID().equals(owner) && Voyage.mayPilot(p)) return p;
        return null;
    }

    /** The owner sits in the pilot's seat at the front; everyone else fills the seats behind in the order they boarded. */
    int seatOf(Entity passenger) {
        if (passenger.getUUID().equals(owner)) return 0;
        int seat = 1;
        for (Entity e : getPassengers()) {
            if (e == passenger) return seat;
            if (!e.getUUID().equals(owner)) seat++;
        }
        return seat;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dims, float scale) {
        double[] s = ShipMesh.seat(hull, seatOf(passenger));
        return new Vec3(s[0], s[1], s[2]).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
    }

    private float lastYaw;

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        super.positionRider(passenger, move);
        float turned = getYRot() - lastYaw;
        if (turned != 0 && passenger != getControllingPassenger()) {
            passenger.setYRot(passenger.getYRot() + turned);
            passenger.setYHeadRot(passenger.getYHeadRot() + turned);
        }
    }

    // ---- flying -----------------------------------------------------------------------------------------------

    @Override
    protected Vec3 getRiddenInput(Player p, Vec3 in) {
        return new Vec3(p.xxa, 0, p.zza);
    }

    @Override
    protected void tickRidden(Player p, Vec3 in) {
        float yaw = getYRot() - (float) in.x * 4f;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        p.setYBodyRot(yaw);
    }

    @Override
    protected float getRiddenSpeed(Player p) {
        return 0;
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    @Override
    public void travel(Vec3 input) {
        if (!isControlledByLocalInstance() || !isAlive()) return;
        Vec3 v = getDeltaMovement();
        double[] now = {v.x, v.y, v.z};
        double[] next;
        boolean deep = Deep.is(level());
        if (getControllingPassenger() instanceof Player p) {
            boolean climb = level().isClientSide && climbKey.getAsBoolean();
            double[] want = VoyageRules.wanted(input.z, climb, getYRot(), p.getXRot(), deep ? dev.primordia.core.galaxy.DeepRules.perTick(design) : stats.perTick());
            next = VoyageRules.ease(now, want);
            // Holding climb above the clouds asks for the chart again (it opens by itself once a climb). Ships that fly in space have a key for it.
            if (climb && !Deep.on() && getY() >= dev.primordia.core.voyage.PlanetRules.CHART_ALTITUDE && tickCount >= askAgain
                    && noScreen.getAsBoolean()) {
                askAgain = tickCount + 60;
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new VoyagePayloads.AskChart(0));
            }
        } else if (deep) {
            next = new double[]{v.x * 0.9, v.y * 0.9, v.z * 0.9}; // it waits where it was left
        } else {
            // Nobody at the helm: drift to a stop and settle to the ground.
            next = new double[]{v.x * 0.9, onGround() ? 0 : Math.max(v.y - 0.02, -VoyageRules.SETTLE), v.z * 0.9};
        }
        if (!deep && getY() >= Deep.ceiling(level()) && next[1] > 0) next[1] = 0;
        // A planet's charted area has a soft edge: past it the ship is turned gently back.
        var planet = Planets.at(level());
        if (planet.isPresent() && dev.primordia.core.voyage.PlanetRules.pastEdge(planet.get(), getX(), getZ())) {
            double[] push = dev.primordia.core.voyage.PlanetRules.turnBack(planet.get(), getX(), getZ());
            next[0] = next[0] * 0.8 + push[0];
            next[2] = next[2] * 0.8 + push[1];
        }
        if (deep) next = Deep.steer(level(), position(), next, dev.primordia.core.galaxy.DeepRules.HULL);
        setDeltaMovement(next[0], next[1], next[2]);
        move(MoverType.SELF, getDeltaMovement());
        if (horizontalCollision) setDeltaMovement(getDeltaMovement().multiply(0.3, 1, 0.3));
        if (verticalCollision) setDeltaMovement(getDeltaMovement().multiply(1, 0, 1));
        resetFallDistance();
    }

    @Override
    public void tick() {
        lastYaw = getYRot();
        super.tick();
        if (level().isClientSide) return;
        float speed = (float) getDeltaMovement().length();
        entityData.set(DATA_THRUST, getControllingPassenger() == null ? 0f : Math.min(1f, 0.25f + speed / (float) (Deep.is(level()) ? dev.primordia.core.galaxy.DeepRules.perTick(design) : stats.perTick())));
        ShipTools.tick((ServerLevel) level(), this);
        if ((tickCount + getId()) % 20 == 0) onSecond((ServerLevel) level());
    }

    /** Once a second, server side. A Corsair has its own. */
    protected void onSecond(ServerLevel level) {
        Voyage.secondTick(level, this);
    }

    /** The tick of the last hit taken (the Ward shield mends only after a quiet spell). */
    int lastHit = -1000;

    // ---- damage and the wreck ---------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) return false;
        if (source.getEntity() != null && hasPassenger(source.getEntity())) return false;
        // The Ward shield takes half off every hit, and the hull only mends once the fight has been quiet a while.
        amount = dev.primordia.core.voyage.VoidRules.afterWard(amount, wardUp());
        lastHit = tickCount;
        return super.hurt(source, amount);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isAffectedByPotions() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide && !isRemoved() && !dead) Voyage.wrecked((ServerLevel) level(), this);
        super.die(source);
    }

    /** Puts a stack in the hold's free room (the slots this design's bay has) and returns what didn't fit. */
    public ItemStack stow(ItemStack in) {
        ItemStack left = in.copy();
        int slots = itemSlots();
        for (int pass = 0; pass < 2 && !left.isEmpty(); pass++) {
            for (int i = 0; i < slots && !left.isEmpty(); i++) {
                ItemStack s = bay.getItem(i);
                if (pass == 0 && !s.isEmpty() && ItemStack.isSameItemSameComponents(s, left) && s.getCount() < s.getMaxStackSize()) {
                    int k = Math.min(left.getCount(), s.getMaxStackSize() - s.getCount());
                    s.grow(k);
                    left.shrink(k);
                } else if (pass == 1 && s.isEmpty()) {
                    bay.setItem(i, left);
                    left = ItemStack.EMPTY;
                }
            }
        }
        return left;
    }

    /** Drops the bay's contents here (a wreck, or a stale copy whose ship was remade elsewhere). */
    void spillBay() {
        for (int i = 0; i < bay.getContainerSize(); i++) {
            ItemStack s = bay.removeItemNoUpdate(i);
            if (!s.isEmpty()) spawnAtLocation(s, 0.5f);
        }
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {}

    @Override
    protected void tickDeath() {
        if (!level().isClientSide && !isRemoved()) remove(RemovalReason.KILLED);
    }

    // ---- LivingEntity's equipment (ships have none) -----------------------------------------------------------

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return List.of();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {}

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public boolean shouldShowName() {
        return false;
    }
}
