package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.core.civ.vehicle.AirRules;
import dev.primordia.core.civ.vehicle.Handling;
import dev.primordia.core.civ.vehicle.RailRules;
import dev.primordia.core.civ.vehicle.Suspension;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.vehicle.VehiclePart;
import dev.primordia.core.civ.vehicle.VehicleRules;
import dev.primordia.core.voyage.ship.HullWalk;
import dev.primordia.core.voyage.ship.ShipAnim.On;
import dev.primordia.neoforge.voyage.Decked;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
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
import java.util.Optional;
import java.util.UUID;

/**
 * A vehicle built at a Vehicle Workshop (research 9.6): a box-mesh entity whose stats all come from its design's
 * parts. The first rider drives it (W and S for speed, A and D to turn), the rest ride along; sneak-use opens the
 * hold. Only members of the town that built it may board or open it. Who may damage it is {@link Guard}'s to say, and
 * what is left of it when it is wrecked is a {@link Wreck}.
 *
 * <p>It reports what it does through {@link dev.primordia.api.event.VehicleEvent}: arriving on a rival city's land
 * (Trade), a crewed ram against a gate, and a crewed catapult's hits on wall posts (Force). It never breaks a block.
 */
public class VehicleEntity extends LivingEntity implements Decked {
    private static final EntityDataAccessor<String> DATA_DESIGN = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);
    /** The skies shut to one that flies ({@link AirRules#encode}), for its pilot's game. */
    private static final EntityDataAccessor<String> DATA_SHUT = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_KNOCKED = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** How far a boat's sails are set, 0 to {@link Handling#FULL_SAIL}. */
    private static final EntityDataAccessor<Integer> DATA_SAIL = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.INT);
    /** Whether its work part is at work, and who is seen in its pen. */
    private static final EntityDataAccessor<Boolean> DATA_WORKS = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    /** Whether it may climb the banks here ({@link Climbing#wild}). */
    private static final EntityDataAccessor<Boolean> DATA_WILD = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> DATA_PENNED = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.COMPOUND_TAG);
    /** How well each of those aboard fits their seat, in hundredths, seven bits each from the first ({@link #fit}), and what those in its harnesses pull more or less than its design counts on. */
    private static final EntityDataAccessor<Long> DATA_FITS = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> DATA_DRAWN = SynchedEntityData.defineId(VehicleEntity.class, EntityDataSerializers.INT);
    /** Entity event: the catapult threw. */
    static final byte EVENT_THROW = 61;
    /** Entity event: the ram struck a gate. */
    static final byte EVENT_RAM = 62;

    private VehicleDesign design = VehicleDesign.starter(VehicleLooks.DEFAULT);
    private VehicleRules.Stats stats = VehicleRules.stats(design);
    @Nullable private UUID town;
    /** Whose own it is, where it is no town's. */
    @Nullable private UUID owner;
    private final SimpleContainer hold = new SimpleContainer(VehicleRules.MAX_HOLD);
    private VehicleRules.Ground ground = VehicleRules.Ground.ROUGH;
    /** Server: the rival city whose land it is on, for {@code Arrived}. */
    @Nullable private UUID onCity;
    private int reload;
    /** Server: what a guard crew is told to do, and who it follows. */
    private dev.primordia.core.civ.vehicle.CrewOrders.Mode crewMode = dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE;
    @Nullable private UUID crewLeader;
    /** Server: where the crew is sent ({@link Errands}), and whether it goes for foes near where it stands. */
    @Nullable private Errands.Trip trip;
    /** Server: how a crew that follows its leader finds its way. */
    private final WayFinder follows = new WayFinder();
    private final dev.primordia.core.civ.vehicle.Detour round = new dev.primordia.core.civ.vehicle.Detour();
    private boolean aggressive;
    /** Client: ticks since the catapult last threw, for the arm. */
    public int sinceThrow = 100;
    /** Client: ticks since it came where it was sent, and how hard it turns now and did a tick ago, -1 to 1. */
    private int sinceArrived = 1000;
    private double turns, turnsWas;
    static final byte EVENT_ARRIVED = 63;
    /** Client: ticks since the ram last struck, for the log's swing. */
    public int sinceRam = 100;
    /** Client: what its moving parts do, for one built from parts. */
    public final dev.primordia.core.voyage.ship.ShipAnim.Running rig = new dev.primordia.core.voyage.ship.ShipAnim.Running();
    /** Whether it has rail wheels, and a bore head. */
    private boolean railCar, bores;
    /** Server: the last slice of tunnel it dug, how many ticks it is into the next, and how many slices the coal it burns is still good for. */
    @Nullable dev.primordia.core.civ.vehicle.BoreRules.Slice slice;
    int bored, coal;
    /** The work its parts do ({@link Works}); whether its driver has it on, and what it needs to know from tick to tick. */
    private java.util.Set<dev.primordia.core.civ.vehicle.Work> works = java.util.Set.of();
    boolean workOn, pressed;
    int sawn, sawFor, saidAt = -1000;
    double workedX, workedZ, trawled;
    /** Server: who stands in its pen, as the game saves them ({@link Pens}). */
    private net.minecraft.nbt.ListTag penned = new net.minecraft.nbt.ListTag();
    /** What it does for its riders ({@link Aboard}), where the sleepers lie, and the furnace in its galley. */
    private java.util.Set<dev.primordia.core.civ.vehicle.Comfort> comforts = java.util.Set.of();
    private List<double[]> bunks = List.of();
    private final Galley galley = new Galley();
    /** Where each of those in its pen stands, in blocks from its foot. */
    private List<double[]> stalls = List.of();
    /** Server: the ride of the load aboard, from its wellspring so far, and how far it went in the last second. */
    @Nullable WellspringHaul.Ride ride;
    private Vec3 secondAgo = Vec3.ZERO;
    double wentLately;
    /** Where each rider sits, the driver first. */
    private List<dev.primordia.core.civ.vehicle.FrameStats.Place> seats = List.of();
    /** How it flies, or null; whether it is in the air now, and for how many ticks. */
    @Nullable private AirRules.Kind flies;
    private boolean aloft;
    private int airborne;
    /** Client: what its pilot's keys tell it, 1 to climb and -1 to sink. */
    public int lift;
    /** Server: the sails as its helm sets them. */
    private final Handling.Sails sails = new Handling.Sails();
    /** Where the helm is, -1 to 1, on the side that moves it. */
    private double helm;
    /** Client: how its body lies and how much of its sail is taken in, and whether it is kept level for a viewer who asked for that. */
    private final Handling.Body body = new Handling.Body();
    private double furled = 1, furledWas = 1;
    public boolean steady;
    /** How many blocks a cell of it is a side: how much bigger it is than it is drawn. */
    private double size = 1;
    /** How far its hull reaches behind and ahead of its middle, in blocks. */
    private double[] length = {-1, 1};
    /** The skies shut to it near here, and how far its pilot's messages may take it (server). */
    private List<AirRules.Shut> shut = List.of();
    private final AirRules.Purse purse = new AirRules.Purse();
    private double pace;
    /** How high it last stood on the ground, and whether a player flew it a tick ago (server). */
    private double stood = Double.MAX_VALUE;
    private boolean piloted;
    @Nullable private Vec3 lastAt;
    /** What those on foot walk on and into, or empty; and how far that reaches from its middle, and up. */
    private List<double[]> hull = List.of();
    private double reach, top;
    /** Server: the design a refit turns it into, and the game time it's done. */
    @Nullable private VehicleDesign refitTo;
    private long refitDone;
    /** The saved design a refit is to, if there is one. */
    @Nullable private UUID refitOf;
    private VehiclePlate plate = VehiclePlate.NONE;
    /** Server: how far it had gone when it took on the load it has, or -1 with none; and when it was last struck in a fight. */
    private double loadedAt = -1;
    private long foughtAt = Long.MIN_VALUE / 2; // not saved: a vehicle loaded again is in a new fight
    /** Server: how many seconds it has stood empty in another town's way. */
    int inTheWay;
    /** Its design's line where this version of the game can't read it, kept so that saving the vehicle doesn't lose it. */
    @Nullable private String unread;
    /** Server: the Workshop it was built at, where it is towed when knocked out, and when it was knocked out. */
    @Nullable private net.minecraft.core.GlobalPos home;
    private long knockedAt;
    private long struckAt = Long.MIN_VALUE / 2; // not saved: a vehicle loaded again hasn't been struck lately
    /** Server: the besieged city whose war wagon this is, for its one sortie, and the point it drives at. */
    @Nullable private UUID sortie;
    @Nullable private Vec3 way;
    /** Server: a copy to be tried for a minute ({@link Trials}), which is nobody's, does nothing and is never saved. */
    private boolean trial;

    public VehicleEntity(EntityType<? extends VehicleEntity> type, Level level) {
        super(type, level);
        applyStats(false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.STEP_HEIGHT, 0.6);
    }

    // ---- design -----------------------------------------------------------------------------------------------

    public VehicleDesign design() {
        return design;
    }

    public VehicleRules.Stats stats() {
        return stats;
    }

    @Nullable
    public UUID town() {
        return town;
    }

    /** The player whose own vehicle it is, or null. */
    @Nullable
    public UUID owner() {
        return owner;
    }

    public void setOwner(@Nullable UUID player) {
        owner = player;
    }

    /** Whom it is kept for in {@link VehicleSavedData}: its town, else the player whose own it is, else null. */
    @Nullable
    public UUID keeper() {
        return town != null ? town : owner;
    }

    /** The hold: the first {@link #holdSlots()} slots are usable. */
    public SimpleContainer hold() {
        return hold;
    }

    public int holdSlots() {
        return trial ? 0 : VehicleRules.holdSlots(stats.cargo());
    }

    void setTrial() {
        trial = true;
    }

    public boolean trial() {
        return trial;
    }

    @Override
    public boolean shouldBeSaved() {
        return !trial && super.shouldBeSaved();
    }

    /** Nor with the player who drives it. */
    @Override
    public boolean saveAsPassenger(CompoundTag tag) {
        return !trial && super.saveAsPassenger(tag);
    }

    // ---- knocked out --------------------------------------------------------------------------------------------

    /** Beaten in a siege or a raid: it lies there, can't be boarded, and is mended at the Workshop ({@link KnockOuts}). */
    public boolean knockedOut() {
        return entityData.get(DATA_KNOCKED);
    }

    void setKnockedOut(boolean out) {
        entityData.set(DATA_KNOCKED, out);
        if (out) knockedAt = level().getGameTime();
    }

    /** As if nobody had struck it for a while (tests). */
    public void forTestsRested() {
        struckAt = Long.MIN_VALUE / 2;
    }

    /** When it was last struck. */
    public long struckAt() {
        return struckAt;
    }

    long knockedAt() {
        return knockedAt;
    }

    public Optional<net.minecraft.core.GlobalPos> home() {
        return Optional.ofNullable(home);
    }

    public void setHome(BlockPos workshop) {
        home = net.minecraft.core.GlobalPos.of(level().dimension(), workshop.immutable());
    }

    // ---- refits ------------------------------------------------------------------------------------------------

    /** Whether it is parked at a Workshop being refitted (it can't be boarded or opened until done). */
    public boolean refitting() {
        return refitTo != null;
    }

    @Nullable
    public VehicleDesign refitTo() {
        return refitTo;
    }

    public long refitTicksLeft() {
        return refitTo == null ? 0 : Math.max(0, refitDone - level().getGameTime());
    }

    /** Starts a refit (server): paid for already, done at {@code done}. */
    public void startRefit(VehicleDesign to, long done) {
        refitTo = to;
        refitOf = null;
        refitDone = done;
        ejectPassengers();
    }

    /** Whether this version of the game can read its design; what it is shown as is a cart where it can't. */
    boolean known() {
        return unread == null;
    }

    /** Its design's line, as it was written where it can't be read. */
    String line() {
        return unread != null ? unread : design.encode();
    }

    /** Which saved design a refit is to. */
    void refitOf(@Nullable UUID saved) {
        refitOf = saved;
    }

    public VehiclePlate plate() {
        return plate;
    }

    public void setPlate(VehiclePlate p) {
        plate = p;
    }

    /** One second for its plate: how far it went, on its own wheels, and whether a load was taken off it. */
    private void record() {
        if (keeper() == null || sortie != null || knockedOut()) return;
        // Not where it was towed or taken: nothing drives this far in a second.
        if (wentLately > 0.05 && wentLately < 40) plate = plate.went(wentLately);
        if (hold.isEmpty()) {
            if (loadedAt >= 0 && plate.far() - loadedAt >= VehiclePlate.LOAD_GOES) plate = plate.delivered();
            loadedAt = -1;
        } else if (loadedAt < 0) loadedAt = plate.far();
    }

    /** Finishes a refit now: the new design, a full hull, and anything the smaller hold can't keep set down beside it. */
    public void finishRefit() {
        if (refitTo == null || !(level() instanceof ServerLevel sl)) return;
        VehicleDesign to = refitTo;
        refitTo = null;
        setKnockedOut(false);
        setDesign(to, town, true);
        for (int i = holdSlots(); i < hold.getContainerSize(); i++) {
            ItemStack s = hold.removeItemNoUpdate(i);
            if (!s.isEmpty()) spawnAtLocation(s, 0.5f);
        }
        if (keeper() != null) VehicleSavedData.get(sl.getServer()).addVehicle(keeper(), getUUID(), to.name(), refitOf);
        sl.playSound(null, blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_BUILT.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.7f, 1.3f);
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 1, getZ(), 12, 1, 0.5, 1, 0);
    }

    /** Sets the design (server), with full hull when {@code fresh}. */
    public void setDesign(VehicleDesign d, @Nullable UUID town, boolean fresh) {
        this.town = town;
        entityData.set(DATA_DESIGN, d.encode());
        design = d;
        unread = null;
        applyStats(fresh);
    }

    private void applyStats(boolean fresh) {
        stats = VehicleRules.stats(design);
        size = dev.primordia.core.civ.vehicle.FrameStats.size(design);
        seats = dev.primordia.core.civ.vehicle.FrameStats.seats(design);
        if (!level().isClientSide) measure();
        hull = dev.primordia.core.civ.vehicle.FrameStats.solid(design);
        flies = design.frame() == null ? null : AirRules.kind(design.frame().layout()).orElse(null);
        railCar = design.frame() != null && design.frame().stats().rail();
        bores = design.frame() != null && design.frame().stats().bore();
        works = design.frame() == null ? java.util.Set.of() : dev.primordia.core.civ.vehicle.Work.of(design.frame().layout());
        comforts = design.frame() == null ? java.util.Set.of() : dev.primordia.core.civ.vehicle.Comfort.of(design.frame().layout());
        bunks = design.frame() == null ? List.of() : dev.primordia.core.civ.vehicle.FrameStats.bunks(design.frame().layout());
        stalls = design.frame() == null ? List.of() : dev.primordia.core.civ.vehicle.FrameStats.stalls(design.frame().layout());
        length = design.frame() == null ? new double[]{-size * dev.primordia.core.civ.vehicle.VehicleMesh.frame(design.chassis()).hl(), size * dev.primordia.core.civ.vehicle.VehicleMesh.frame(design.chassis()).hl()}
                : dev.primordia.core.civ.vehicle.FrameStats.length(design.frame().layout());
        wheels = rolls() ? Suspension.wheels(design) : List.of();
        climbs = rolls() ? dev.primordia.core.civ.vehicle.Terrain.climbs(design) : 1;
        spans = rolls() ? dev.primordia.core.civ.vehicle.Terrain.reach(design) : 1;
        lifts = new double[wheels.size()];
        liftsWas = lifts;
        high = new double[0];
        reach = top = 0;
        for (double[] b : hull) {
            reach = Math.max(reach, Math.max(Math.hypot(b[0], b[2]), Math.max(Math.hypot(b[3], b[5]), Math.max(Math.hypot(b[0], b[5]), Math.hypot(b[3], b[2])))));
            top = Math.max(top, b[4]);
        }
        var hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(stats.hull());
        steps();
        if (fresh) setHealth(stats.hull());
        refreshDimensions();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(DATA_DESIGN, "");
        b.define(DATA_KNOCKED, false);
        b.define(DATA_SHUT, "");
        b.define(DATA_SAIL, 0);
        b.define(DATA_WORKS, false);
        b.define(DATA_WILD, false);
        b.define(DATA_PENNED, new CompoundTag());
        b.define(DATA_FITS, -1L);
        b.define(DATA_DRAWN, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SHUT.equals(key)) shut = AirRules.decode(entityData.get(DATA_SHUT));
        if (DATA_DESIGN.equals(key)) VehicleDesign.decode(entityData.get(DATA_DESIGN)).ifPresent(d -> {
            design = d;
            applyStats(false);
            wear.reshaped();
        });
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        if (design != null && design.frame() != null) {
            var box = dev.primordia.core.civ.vehicle.FrameStats.box(design.frame().layout());
            return EntityDimensions.scalable((float) box.wide(), (float) box.tall());
        }
        return switch (design == null ? VehiclePart.CART : design.chassis()) {
            case WAGON -> EntityDimensions.scalable(2.8f, 1.9f);
            case SKIFF -> EntityDimensions.scalable(2.4f, 1.2f);
            case BARGE -> EntityDimensions.scalable(2.8f, 1.3f);
            default -> EntityDimensions.scalable(2.4f, 1.6f);
        };
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Design", line());
        if (coal > 0) tag.putInt("Coal", coal);
        if (workOn) tag.putBoolean("Working", true);
        if (trawled > 0) tag.putDouble("Trawled", trawled);
        if (!penned.isEmpty()) tag.put("Penned", penned.copy());
        if (!galley.idle()) tag.put("Galley", galley.save(registryAccess()));
        if (slice != null) tag.putIntArray("Slice", new int[]{slice.x(), slice.z(), slice.way().ordinal(), slice.half(), slice.grade()});
        if (town != null) tag.putUUID("Town", town);
        if (owner != null) tag.putUUID("Owner", owner);
        NonNullList<ItemStack> items = NonNullList.withSize(hold.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) items.set(i, hold.getItem(i));
        CompoundTag h = new CompoundTag();
        ContainerHelper.saveAllItems(h, items, registryAccess());
        tag.put("Hold", h);
        if (refitTo != null) {
            tag.putString("RefitTo", refitTo.encode());
            tag.putLong("RefitDone", refitDone);
            if (refitOf != null) tag.putUUID("RefitOf", refitOf);
        }
        tag.put("Plate", plate.save());
        if (loadedAt >= 0) tag.putDouble("LoadedAt", loadedAt);
        if (inTheWay > 0) tag.putInt("InTheWay", inTheWay);
        tag.putString("Crew", crewMode.id);
        if (knockedOut()) {
            tag.putBoolean("KnockedOut", true);
            tag.putLong("KnockedAt", knockedAt);
        }
        if (home != null) net.minecraft.core.GlobalPos.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, home).result().ifPresent(x -> tag.put("Home", x));
        if (crewLeader != null) tag.putUUID("CrewLeader", crewLeader);
        if (trip != null) tag.put("Trip", trip.save());
        if (aggressive) tag.putBoolean("Aggressive", true);
        if (sortie != null) tag.putUUID("Sortie", sortie);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        VehicleDesign.decode(tag.getString("Design")).ifPresent(d -> {
            design = d;
            entityData.set(DATA_DESIGN, d.encode());
            applyStats(false);
        });
        unread = VehicleDesign.decode(tag.getString("Design")).isPresent() || tag.getString("Design").isBlank() ? null : tag.getString("Design");
        town = tag.hasUUID("Town") ? tag.getUUID("Town") : null;
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        super.readAdditionalSaveData(tag);
        NonNullList<ItemStack> items = NonNullList.withSize(hold.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("Hold"), items, registryAccess());
        for (int i = 0; i < items.size(); i++) hold.setItem(i, items.get(i));
        refitTo = tag.contains("RefitTo") ? VehicleDesign.decode(tag.getString("RefitTo")).orElse(null) : null;
        refitDone = tag.getLong("RefitDone");
        refitOf = tag.hasUUID("RefitOf") ? tag.getUUID("RefitOf") : null;
        plate = VehiclePlate.load(tag.getCompound("Plate"));
        loadedAt = tag.contains("LoadedAt") ? tag.getDouble("LoadedAt") : -1;
        inTheWay = tag.getInt("InTheWay");
        crewMode = dev.primordia.core.civ.vehicle.CrewOrders.Mode.byId(tag.getString("Crew"));
        crewLeader = tag.hasUUID("CrewLeader") ? tag.getUUID("CrewLeader") : null;
        trip = tag.contains("Trip") ? Errands.Trip.load(tag.getCompound("Trip")) : null;
        aggressive = tag.getBoolean("Aggressive");
        entityData.set(DATA_KNOCKED, tag.getBoolean("KnockedOut"));
        knockedAt = tag.getLong("KnockedAt");
        coal = tag.getInt("Coal");
        workOn = tag.getBoolean("Working");
        trawled = tag.getDouble("Trawled");
        penned = tag.getList("Penned", net.minecraft.nbt.Tag.TAG_COMPOUND).copy();
        Pens.show(this);
        galley.load(tag.getCompound("Galley"), registryAccess());
        int[] cut = tag.getIntArray("Slice");
        slice = cut.length != 5 ? null : new dev.primordia.core.civ.vehicle.BoreRules.Slice(cut[0], cut[1], dev.primordia.core.civ.vehicle.BoreRules.Way.values()[Math.floorMod(cut[2], 4)], cut[3], cut[4]);
        sortie = tag.hasUUID("Sortie") ? tag.getUUID("Sortie") : null;
        home = tag.contains("Home") ? net.minecraft.core.GlobalPos.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag.get("Home")).result().orElse(null) : null;
    }

    public dev.primordia.core.civ.vehicle.CrewOrders.Mode crewMode() {
        return crewMode;
    }

    public void setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode mode, @Nullable UUID leader) {
        if (trip != null) Errands.dropped(this, trip);
        trip = null;
        crewMode = mode;
        crewLeader = leader;
        if (mode != dev.primordia.core.civ.vehicle.CrewOrders.Mode.SORTIE) push(false, 1);
    }

    /** Whether its crew follows, and nobody in particular: it has only just got in and waits for an order. */
    boolean waitsForOrder() {
        return crewMode == dev.primordia.core.civ.vehicle.CrewOrders.Mode.FOLLOW && crewLeader == null;
    }

    /** Where the crew is sent, or null. */
    @Nullable
    Errands.Trip trip() {
        return trip;
    }

    /** Sends the crew somewhere, in place of any order it had. */
    void setTrip(Errands.Trip to) {
        setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.ERRAND, null);
        trip = to;
    }

    /** Whether the crew goes for foes near where it was sent, or holds its place. */
    public boolean aggressive() {
        return aggressive;
    }

    void setAggressive(boolean on) {
        aggressive = on;
    }

    /** The city whose war wagon this is, on its sortie; null for every other vehicle. */
    @Nullable
    public UUID sortie() {
        return sortie;
    }

    /** Sends a city's war wagon out. */
    public void sendOut(UUID city) {
        sortie = city;
        setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.SORTIE, null);
    }

    /** Whether enough troops walk with it to push a heavy one that has no engine, whoever drives, and to lift it over a block. */
    private boolean pushed;
    /** Whom a crew under {@code FOLLOW} goes after. */
    @Nullable UUID crewLeader() {
        return crewLeader;
    }

    /** Its crew in the air. */
    private final Flier flier = new Flier();
    /** How high a step they lift it over. */
    private double heave = 1;

    private void push(boolean on, double high) {
        if (pushed == on && heave == high) return;
        pushed = on;
        heave = high;
        steps();
    }

    private void steps() {
        var step = getAttribute(Attributes.STEP_HEIGHT);
        double own = rolls() ? Math.max(CLIMBS, stats.stepHeight()) : stats.stepHeight();
        if (step != null) step.setBaseValue(pushed ? Math.max(heave, own) : own);
    }

    /** How high a step anything on wheels goes up: a block, so that natural ground never stops it, and no fence or wall. */
    private static final double CLIMBS = 1;

    /** How high a bank it climbs, and how it does. */
    private int climbs = 1;
    private double spans = 1;
    private final Climbing climbing = new Climbing();

    /** How high it climbs here, in blocks. */
    int climbsHere() {
        return entityData.get(DATA_WILD) ? climbs : 1;
    }

    /** How wide a gap it gets over here at this speed, in blocks: a moat or a trench on the land of others takes no more than its own width. */
    double spans(double speed) {
        return entityData.get(DATA_WILD) ? spans + dev.primordia.core.civ.vehicle.Terrain.leap(Math.abs(speed), design.chassis().heavy()) : Math.min(spans, getBbWidth());
    }

    /** Whether it drives through this block: wild leaves, for one on land. */
    public boolean parts(net.minecraft.world.level.block.state.BlockState b) {
        return rolls() && Climbing.parts(b, planet && entityData.get(DATA_WILD));
    }

    /** Whether it is on another planet. */
    private final boolean planet = Climbing.planet(level());

    /** Whether it goes on land, on wheels or legs, and never flies. */
    private boolean rolls() {
        return flies == null && design.chassis().domain == VehiclePart.Domain.LAND;
    }

    /** Troops of its own side work it in an assault: it goes where {@link #driveAt} says, and {@code pushed} by several even when it is heavy, over steps as high as {@code lift}. */
    public void crewed(boolean pushed, double lift) {
        push(pushed, lift);
        if (crewMode != dev.primordia.core.civ.vehicle.CrewOrders.Mode.SORTIE) setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.SORTIE, null);
    }

    /** Where a war wagon or an engine with troops on it drives next; null stops it. */
    public void driveAt(@Nullable Vec3 at) {
        way = at;
    }

    /** Whoever aboard can work its parts: on their feet, the driver first. */
    java.util.stream.Stream<LivingEntity> crew() {
        return getPassengers().stream().filter(e -> e instanceof LivingEntity l && l.isAlive()
                && !(l instanceof dev.primordia.neoforge.entity.CreatureEntity c && c.isDowned())).map(e -> (LivingEntity) e);
    }

    /** Whoever sits in the driver's seat: a player, or a guard under a crew order. */
    @Nullable LivingEntity driver() {
        return getFirstPassenger() instanceof LivingEntity d ? d : null;
    }

    /** What whoever drives adds to it: nothing if that is a player, or a crew that is nobody's own. */
    public dev.primordia.core.civ.vehicle.DriverSkill skill() {
        return town == null || !(driver() instanceof dev.primordia.neoforge.entity.CreatureEntity c) || c.isDowned() ? dev.primordia.core.civ.vehicle.DriverSkill.NONE : Drivers.skill(c);
    }

    // ---- riding -----------------------------------------------------------------------------------------------

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!isAlive()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        ServerPlayer sp = (ServerPlayer) player;
        if (trial) {
            Notify.bar(sp, Notify.Tone.NOTE, "civ.vehicles.trial.theirs");
            return InteractionResult.CONSUME;
        }
        if (player.getItemInHand(hand).getItem() instanceof dev.primordia.neoforge.progress.BoneWhistleItem && Errands.pointed(sp, this)) return InteractionResult.CONSUME;
        if (!Vehicles.mayUse(sp, this)) {
            Notify.bar(sp, Notify.Tone.DANGER, owner != null ? "civ.vehicles.own.theirs" : "civ.vehicle_entity.this_vehicle_belongs_another");
            return InteractionResult.CONSUME;
        }
        if (refitting()) {
            sp.displayClientMessage(Notify.text("civ.vehicle_entity.being_refitted_into_sec", refitTo.name(), Math.max(1, (refitTicksLeft() + 19) / 20)), true);
            return InteractionResult.CONSUME;
        }
        if (knockedOut() && !player.isSecondaryUseActive()) {
            KnockOuts.repair(sp, this);
            return InteractionResult.CONSUME;
        }
        if (!player.isSecondaryUseActive() && dev.primordia.neoforge.tribe.TribeHuts.isTool(player.getItemInHand(hand), "tribe_mallet")) {
            Guard.mallet(sp, this, hand);
            return InteractionResult.CONSUME;
        }
        if (!player.isSecondaryUseActive() && player.getItemInHand(hand).getItem() instanceof dev.primordia.neoforge.progress.BoneWhistleItem) {
            Vehicles.whistleCrew(sp, this);
            return InteractionResult.CONSUME;
        }
        if (player.isSecondaryUseActive()) {
            openHold(sp);
            return InteractionResult.CONSUME;
        }
        if (stats.siegeTower() && dev.primordia.neoforge.civ.war.Sieges.climb(sp, this)) {
            level().broadcastEntityEvent(this, EVENT_THROW); // the bridge drops
            return InteractionResult.CONSUME;
        }
        dev.primordia.neoforge.civ.war.Sieges.makeRoom(this);
        if (!canAddPassenger(player)) {
            sp.displayClientMessage(Notify.text("civ.vehicle_entity.no_free_seat"), true);
            return InteractionResult.CONSUME;
        }
        // Whoever gets in from the front would look back over it: they look the way it goes, as on a horse.
        player.setYRot(getYRot());
        player.setYHeadRot(getYRot());
        player.startRiding(this);
        if (getFirstPassenger() == player) dev.primordia.neoforge.civ.Anthems.horn(this);
        var jump = net.minecraft.network.chat.Component.keybind("key.jump");
        if (getFirstPassenger() == player && !VehicleRules.canDrive(design, dev.primordia.neoforge.form.Movement.drawnHeight(player)))
            Notify.bar(sp, Notify.Tone.NEWS, "civ.vehicle_entity.too_heavy_for_pull");
        else if (getFirstPassenger() == player && sails())
            Notify.bar(sp, Notify.Tone.NOTE, "civ.vehicles.sails_how", jump);
        else if (!comforts.isEmpty() && !(getFirstPassenger() == player && Works.how(this) != null) && (comforts.size() > 1 || !comforts.contains(dev.primordia.core.civ.vehicle.Comfort.CABIN)))
            Notify.bar(sp, Notify.Tone.NOTE, comforts.contains(dev.primordia.core.civ.vehicle.Comfort.BUNK) ? comforts.contains(dev.primordia.core.civ.vehicle.Comfort.GALLEY) ? "civ.aboard.how.both" : "civ.aboard.how.bunk"
                    : "civ.aboard.how.galley", net.minecraft.network.chat.Component.keybind("key.primordia.ship_power"));
        else if (getFirstPassenger() == player && Works.how(this) != null)
            Notify.bar(sp, Notify.Tone.NOTE, Works.how(this), jump);
        else if (dev.primordia.core.craft.CraftRules.cramped(fit(player)))
            Notify.bar(sp, Notify.Tone.NOTE, getFirstPassenger() == player ? "civ.vehicles.cramped.driver" : "civ.vehicles.cramped");
        else if (place(player) != null && place(player).pull() > 0) Notify.bar(sp, Notify.Tone.NOTE, "civ.vehicles.harnessed");
        return InteractionResult.CONSUME;
    }

    void openHold(ServerPlayer p) {
        if (aloft) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.land_first");
            return;
        }
        int rows = holdSlots() / 9;
        if (rows == 0) {
            p.displayClientMessage(Notify.text("civ.vehicle_entity.this_vehicle_has_no"), true);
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
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new ChestMenu(type, id, inv, hold, rows) {
            @Override
            public boolean stillValid(Player who) {
                return isAlive() && who.distanceToSqr(VehicleEntity.this) < 64;
            }
        }, Notify.text("civ.vehicle_entity.hold", design.name())));
    }

    /** The city's own skiffs know the way through its chain. */
    @Override
    public boolean canCollideWith(Entity other) {
        return !(sortie != null && other instanceof dev.primordia.neoforge.civ.war.HarbourChainEntity) && super.canCollideWith(other);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity who) {
        if (level() instanceof ServerLevel l) {
            var ashore = dev.primordia.neoforge.civ.war.Harbours.landing(l, this, who);
            if (ashore.isPresent()) return ashore.get();
        }
        return super.getDismountLocationForPassenger(who);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return !knockedOut() && getPassengers().size() < stats.seats();
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof Player p ? p : null;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dims, float scale) {
        var at = place(passenger);
        double[] berth = passenger instanceof LivingEntity l && l.isSleeping() ? berth(passenger) : null;
        if (berth != null) return seat(berth[0], berth[1], berth[2]);
        return at == null ? super.getPassengerAttachmentPoint(passenger, dims, scale) : seat(at.x(), at.y(), at.z());
    }

    /** The place in a bunk this rider has, or would have if they lay down now; null when all are taken. */
    @Nullable
    double[] berth(Entity who) {
        int before = 0;
        for (Entity e : getPassengers()) {
            if (e == who) {
                if (who instanceof LivingEntity l && l.isSleeping()) break;
                continue;
            }
            if (e instanceof LivingEntity l && l.isSleeping()) before++;
        }
        return before < bunks.size() ? bunks.get(before) : null;
    }

    public java.util.Set<dev.primordia.core.civ.vehicle.Comfort> comforts() {
        return comforts;
    }

    public Galley galley() {
        return galley;
    }

    /** The place this rider has aboard, or null on one with none. */
    @Nullable
    public dev.primordia.core.civ.vehicle.FrameStats.Place place(Entity passenger) {
        return seats.isEmpty() ? null : seats.get(Math.min(Math.max(0, getPassengers().indexOf(passenger)), seats.size() - 1));
    }

    /** Whether a passenger goes on foot: one in a harness is, whatever it pulls. */
    public boolean walks(Entity passenger) {
        var at = knockedOut() || !onGround() ? null : place(passenger);
        return at != null && at.pull() > 0;
    }

    // ---- built round the bodies aboard (docs/vehicles.md) -----------------------------------------------------

    /** How well somebody aboard fits their seat, as a share of their size: 1 for one that sits whole, or isn't aboard. */
    public double fit(Entity passenger) {
        return fit(getPassengers().indexOf(passenger));
    }

    private double fit(int i) {
        return i < 0 || i >= 9 ? 1 : Math.min(1, (entityData.get(DATA_FITS) >> 7 * i & 127) / 100.0);
    }

    /** Server: what the bodies aboard make of their seats and harnesses. */
    void measure() {
        long fits = -1L;
        int drawn = 0;
        List<Entity> aboard = getPassengers();
        for (int i = 0; i < seats.size(); i++) {
            var at = seats.get(i);
            LivingEntity e = i < aboard.size() && aboard.get(i) instanceof LivingEntity l ? l : null;
            double tall = e == null ? 0 : Riders.height(e);
            if (e != null && i < 9) fits = fits & ~(127L << 7 * i) | Math.round(100 * Riders.of(e).share(at, tall)) << 7 * i;
            // One it can count on only where somebody is in it.
            if (at.pull() > 0) drawn += e == null ? -at.pull() : (int) Math.round(at.pull() * (dev.primordia.core.craft.CraftRules.pulls(tall) - 1));
        }
        entityData.set(DATA_FITS, fits);
        entityData.set(DATA_DRAWN, drawn);
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        if (!level().isClientSide && !seats.isEmpty()) measure();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide && !seats.isEmpty()) measure();
    }

    /** What its design does with what is in its harnesses now, and which design and pull that is. */
    private dev.primordia.core.civ.vehicle.FrameStats pulled;
    private VehicleDesign pulledOf;
    private int pulledBy;

    /** Blocks a second on this ground with whoever is in its harnesses. */
    double speedOn(VehicleRules.Ground g) {
        int by = entityData.get(DATA_DRAWN);
        if (by == 0 || design.frame() == null) return VehicleRules.speedOn(design, g);
        if (pulledOf != design || pulledBy != by) {
            pulled = dev.primordia.core.civ.vehicle.FrameStats.of(design.frame().layout(), by);
            pulledOf = design;
            pulledBy = by;
        }
        return pulled.on(g);
    }

    /** The ticks between two shots: by the best pair of hands for it aboard. */
    private int reloads(int plain) {
        double best = 9;
        List<Entity> aboard = getPassengers();
        for (int i = 0; i < aboard.size(); i++) if (aboard.get(i) instanceof LivingEntity l) {
            var r = Riders.of(l);
            best = Math.min(best, dev.primordia.core.craft.CraftRules.reload(i == 0, r.armed(), r.jobs(), fit(i)));
        }
        return best == 9 ? plain : Math.max(1, (int) Math.round(plain * best));
    }

    /** Whether somebody aboard is shut in by the cabin they sit in, which holds a planet's air off as a room does. */
    public boolean encloses(Entity passenger) {
        var at = knockedOut() ? null : place(passenger);
        return at != null && at.closed();
    }

    /** A seat, turned the way it faces and, in a player's own game, tipped as its body lies. */
    private Vec3 seat(double x, double y, double z) {
        double[] at = level().isClientSide && !knockedOut() ? Handling.tipped(body.at(1), middle(), x, y, z) : new double[]{x, y, z};
        return new Vec3(at[0], at[1], at[2]).yRot(-getYRot() * Mth.DEG_TO_RAD);
    }

    // ---- walking on it ----------------------------------------------------------------------------------------

    @Override
    public List<double[]> hull() {
        return hull;
    }

    /** One that lies knocked out on its side holds nobody. */
    @Override
    public boolean firm() {
        return isAlive() && !knockedOut();
    }

    @Override
    public double distanceToHull(Vec3 from) {
        Vec3 at = from.subtract(position()).yRot(getYRot() * Mth.DEG_TO_RAD);
        return HullWalk.apart(hull, new double[]{at.x, at.y, at.z});
    }

    /** Whoever walks on its decks isn't flying, whatever the server makes of the air under them. */
    private void holdWalkers() {
        if (hull.isEmpty() || !firm()) return;
        for (Player p : level().players()) if (p instanceof ServerPlayer sp && sp.getVehicle() == null && onDecks(sp.position())) {
            sp.connection.aboveGroundTickCount = 0;
            if (sp.fallDistance < 4) sp.resetFallDistance();
        }
    }

    /** Whether a place is on it or just over it, with room for what a walker's own game hears late. */
    boolean onDecks(Vec3 at) {
        double up = at.y - getY();
        return up > -1 && up < top + HullWalk.AIR && Math.hypot(at.x - getX(), at.z - getZ()) < reach + 1.5;
    }

    /** It shoves no player aside: it is solid to them. Creatures it still moves out of its way. */
    @Override
    protected void doPush(Entity other) {
        if (!(other instanceof Player)) super.doPush(other);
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

    @Override
    protected Vec3 getRiddenInput(Player p, Vec3 in) {
        return new Vec3(p.xxa, 0, p.zza);
    }

    @Override
    protected void tickRidden(Player p, Vec3 in) {
        boolean rolls = railed() && getDeltaMovement().horizontalDistanceSqr() > 1e-4; // the rails steer it
        if (knockedOut() || !VehicleRules.canDrive(design, dev.primordia.neoforge.form.Movement.drawnHeight(p))) return;
        if (!isControlledByLocalInstance()) { // the server hears from its pilot's game where it heads
            yBodyRot = yHeadRot = getYRot();
            p.setYBodyRot(getYRot());
            return;
        }
        float before = getYRot();
        if (digs(p) && !rolls) { // it squares up to the way it digs
            helm = 0;
            float square = before + Mth.clamp(Mth.wrapDegrees(dev.primordia.core.civ.vehicle.BoreRules.Way.of(before).yaw() - before), -3, 3);
            setYRot(square);
            yBodyRot = yHeadRot = square;
            p.setYBodyRot(square);
            return;
        }
        double sin = Mth.sin(before * Mth.DEG_TO_RAD), cos = Mth.cos(before * Mth.DEG_TO_RAD);
        double along = (getDeltaMovement().z * cos - getDeltaMovement().x * sin) * 20;
        helm = Handling.helm(helm, in.x, design.chassis().heavy());
        double rate = rolls ? 0 : railed() ? turnRate() : turnRate() * Handling.bite(way(), along);
        if (along < -0.2 && !aloft) rate = -rate; // going astern steers the other way, like a cart
        float yaw = before - (float) (helm * rate);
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
    public void travel(Vec3 input) {
        if (!isControlledByLocalInstance() || !isAlive()) return;
        if (flies != null && fly(input)) return;
        boolean sea = flies != null || design.chassis().domain == VehiclePart.Domain.SEA;
        if (railCar) ground = sampleGround();
        boolean player = getControllingPassenger() != null;
        double target = 0;
        if (knockedOut()) target = 0;
        else if (getControllingPassenger() instanceof Player p && VehicleRules.canDrive(design, dev.primordia.neoforge.form.Movement.drawnHeight(p))) {
            double perTick = speedOn(ground) / 20.0;
            if (sails()) target = perTick * Handling.underSail(entityData.get(DATA_SAIL), input.z, rowed());
            else if (input.z > 0) target = perTick;
            else if (input.z < 0) target = -perTick * Handling.BACK;
        } else if (!level().isClientSide && crewMode != dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE
                && driver() instanceof LivingEntity d && !(d instanceof Player) && (pushed || VehicleRules.canDrive(design, dev.primordia.neoforge.form.Movement.drawnHeight(d)))) {
            target = speedOn(ground) / 20.0 * (1 + skill().speed()) * crewThrottle();
        }
        boolean rolling = rolls() && !isInWater();
        if (rolling && way() != Handling.Way.LEGS) target *= Suspension.pull(climbed / Math.max(0.05, went) * Math.signum(target));
        if (rolling && target != 0 && Climbing.leaves(this) != null) target *= design.chassis().heavy() ? dev.primordia.core.civ.vehicle.Terrain.LEAVES_HEAVY : dev.primordia.core.civ.vehicle.Terrain.LEAVES;
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 v = getDeltaMovement();
        double along = v.x * fwd.x + v.z * fwd.z;
        var rail = rail().orElse(null);
        if (rail != null) along = Math.signum(along) * v.length(); // on a slope part of its way is up
        double accel = design.chassis().heavy() ? 0.012 : 0.02;
        double next = along + Mth.clamp(target - along, -accel * 2, accel);
        // A boat with someone at the helm runs on, and slides a little through its turns.
        boolean glides = sea && flies == null && isInWater() && getControllingPassenger() != null;
        if (target == 0) next = glides ? Math.abs(along) < 0.004 ? 0 : along * Handling.COAST : rolling && player && !knockedOut() ? Math.abs(along) < 0.004 ? 0 : along * Handling.ROLL_ON : next * 0.85;
        if (rail != null && roll(rail, fwd, next)) return;
        if (railCar) next = Mth.clamp(next, -RailRules.CRAWL / 20, RailRules.CRAWL / 20);
        double side = glides ? (v.x * fwd.z - v.z * fwd.x) * Handling.DRIFT : 0;
        double vy = v.y;
        if (isInWater()) {
            double depth = getFluidHeight(FluidTags.WATER);
            if (sea) vy = vy * 0.6 + (depth - 0.25 * size) * 0.08;
            else vy = vy * 0.8 - 0.01;
        } else {
            vy = rail != null ? Mth.clamp(rail.y() - getY(), -0.2, 0.2) : (vy - 0.08) * 0.98;
        }
        if (rolling && !pushed) {
            Double up = climbing.rise(this, fwd.scale(Math.signum(next)), target != 0, climbs, entityData.get(DATA_WILD), design.chassis().heavy());
            if (up != null) vy = up;
            else if (climbing.bridges(this, fwd, spans(along * 20))) {
                vy = 0;
                setOnGround(true); // on both sides of it: it takes a step there as it does anywhere
            }
        }
        setDeltaMovement(fwd.x * next + fwd.z * side, vy, fwd.z * next - fwd.x * side);
        if (rail != null) offRails();
        else if (getControllingPassenger() instanceof Player p && digs(p)) {
            // Along the middle of its tunnel, which is hardly wider than it is.
            var to = dev.primordia.core.civ.vehicle.BoreRules.Way.of(getYRot());
            Vec3 d = getDeltaMovement();
            if (to.dx != 0) setDeltaMovement(d.x, d.y, Mth.clamp(Mth.floor(getZ()) + 0.5 - getZ(), -0.05, 0.05));
            else setDeltaMovement(Mth.clamp(Mth.floor(getX()) + 0.5 - getX(), -0.05, 0.05), d.y, d.z);
        }
        Vec3 before = position();
        move(MoverType.SELF, getDeltaMovement());
        double got = (getX() - before.x) * fwd.x + (getZ() - before.z) * fwd.z;
        climbed += (getY() - before.y - climbed) * 0.1;
        went += (Math.abs(got) - went) * 0.1;
        // Along a wall or a tree it scrapes on; what it runs straight into stops it.
        if (horizontalCollision) {
            double keeps = rolling && Math.abs(got) > Math.abs(next) * 0.5 ? 0.95 : 0.2;
            setDeltaMovement(getDeltaMovement().multiply(keeps, 1, keeps));
        }
    }

    /** How far up and how far along it goes in a tick, over the last half second or so: how steep its way is. */
    private double climbed, went;

    /** Whether this driver holds the key that digs. */
    private boolean digs(Player p) {
        return bores && p.jumping && onGround();
    }

    // ---- on rails ---------------------------------------------------------------------------------------------

    /** The work its parts do. */
    public java.util.Set<dev.primordia.core.civ.vehicle.Work> works() {
        return works;
    }

    /** Whether its work part is seen to turn. */
    void shows(boolean on) {
        entityData.set(DATA_WORKS, on);
    }

    public net.minecraft.nbt.ListTag penned() {
        return penned;
    }

    void showPenned(CompoundTag seen) {
        entityData.set(DATA_PENNED, seen);
    }

    /** Who is seen in its pen, and where each stands. */
    public CompoundTag seenPenned() {
        return entityData.get(DATA_PENNED);
    }

    public List<double[]> stalls() {
        return stalls;
    }

    /** Client: those in its pen as they are drawn, made once from what the server sent. */
    @Nullable public Object pennedOf;
    public List<Entity> pennedSeen = List.of();

    /** Whether it has a bore head. */
    boolean digger() {
        return bores;
    }

    public boolean railCar() {
        return railCar;
    }

    /** Whether it has rail wheels and stands or goes on rails. */
    public boolean railed() {
        return railCar && rail().isPresent();
    }

    /** How far it went in the last second, in blocks (server). */
    double wentLately() {
        return wentLately;
    }

    /** The rails in the world, as far as they are loaded. */
    @Nullable
    private RailRules.Shape railIn(int x, int y, int z) {
        BlockPos at = new BlockPos(x, y, z);
        if (!level().isLoaded(at)) return null;
        var s = level().getBlockState(at);
        return s.getBlock() instanceof net.minecraft.world.level.block.BaseRailBlock b ? RailRules.Shape.valueOf(b.getRailDirection(s, level(), at, null).name()) : null;
    }

    /** The rail it is on, for one with wheels for it. */
    private java.util.Optional<RailRules.Spot> rail() {
        return railCar ? RailRules.on(this::railIn, getX(), getY(), getZ()) : java.util.Optional.empty();
    }

    /** On rails it moves as a small box off the ground, so that slopes and curves are no wall to it. Its place says so, so both sides agree. */
    @Override
    protected net.minecraft.world.phys.AABB makeBoundingBox() {
        var whole = super.makeBoundingBox();
        if (!railed()) return whole;
        double half = Math.min(RailRules.WIDE, getBbWidth()) / 2;
        return new net.minecraft.world.phys.AABB(getX() - half, getY() + RailRules.LIFT, getZ() - half, getX() + half, getY() + Math.max(getBbHeight(), RailRules.LIFT + 0.5), getZ() + half);
    }

    /** One tick along the rails. False when it lies across them or stands at their end, where it drives as it would anywhere. */
    private boolean roll(RailRules.Spot rail, Vec3 fwd, double next) {
        if (leaves && crewMode == dev.primordia.core.civ.vehicle.CrewOrders.Mode.ERRAND) return false;
        double way = next < 0 ? -1 : 1;
        Boolean on = RailRules.along(rail, fwd.x * way, fwd.z * way).orElse(null);
        if (on == null) return false;
        if (Math.abs(next) < 1e-3) {
            setDeltaMovement(Vec3.ZERO);
            return true;
        }
        RailRules.Go go = RailRules.go(this::railIn, rail, on, Math.abs(next));
        Vec3 d = new Vec3(go.at().x() - getX(), go.at().y() - getY(), go.at().z() - getZ());
        if (go.end() && d.horizontalDistance() < 0.02) return false;
        // From beside the middle of the track it comes on to it a little at a time.
        double most = Math.abs(next) + 0.15;
        if (d.length() > most) d = d.scale(most / d.length());
        Vec3 was = position();
        setDeltaMovement(d);
        move(MoverType.SELF, d);
        resetFallDistance();
        double hx = go.headX() * way, hz = go.headZ() * way;
        setYRot(getYRot() + Mth.clamp(Mth.wrapDegrees(dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(hx, hz) - getYRot()), -RAIL_TURN, RAIL_TURN));
        yBodyRot = yHeadRot = getYRot();
        double yaw = getYRot() * Mth.DEG_TO_RAD, went = Math.min(Math.abs(next), position().distanceTo(was));
        setDeltaMovement(-Mth.sin((float) yaw) * went * way, 0, Mth.cos((float) yaw) * went * way);
        return true;
    }

    /**
     * Before it drives off the rails, where it is its whole size again: only where that has room, on the ground there or a block up from
     * beside a slope. Else it stays on them.
     */
    private void offRails() {
        Vec3 d = getDeltaMovement();
        double x = getX() + d.x, z = getZ() + d.z;
        if (RailRules.on(this::railIn, x, getY(), z).isPresent()) return;
        for (double y : new double[]{getY(), Math.ceil(getY() - 1e-3)})
            if (level().noCollision(this, getDimensions(getPose()).makeBoundingBox(x, y + 1e-3, z))) {
                setDeltaMovement(d.x, y - getY(), d.z);
                return;
            }
        setDeltaMovement(0, d.y, 0);
    }

    /** Degrees a tick it comes round to the way the track goes. */
    private static final float RAIL_TURN = 25;

    /** A crew's steering on the track towards a place, or null where the rails lead no nearer to it. */
    @Nullable
    dev.primordia.core.civ.vehicle.CrewOrders.Steer along(double x, double y, double z) {
        RailRules.Spot at = rail().orElse(null);
        if (at == null) return null;
        Vec3 to = new Vec3(x, Double.isNaN(y) ? -999 : y, z);
        // Near it, it looks again often, so as not to go past.
        int look = Math.hypot(x - getX(), z - getZ()) < 32 ? 4 : 40;
        if (railWay == null || railFor.distanceToSqr(to) > 4 || dev.primordia.neoforge.util.Ticks.every(this, look)) {
            railFor = to;
            var way = RailRules.way(this::railIn, at, x, y, z).orElse(null);
            railWay = way == null ? new Vec3(0, 0, 0) : new Vec3(way[0], 0, way[1]);
        } else if (railWay.lengthSqr() > 0) { // on round the curves, the way it goes already
            double yaw = getYRot() * Mth.DEG_TO_RAD;
            boolean on = RailRules.along(at, -Math.sin(yaw), Math.cos(yaw)).orElse(true);
            railWay = new Vec3(at.headX(on), 0, at.headZ(on));
        }
        leaves = railWay.lengthSqr() == 0; // then it drives off across the rails
        return leaves ? null : new dev.primordia.core.civ.vehicle.CrewOrders.Steer(dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(railWay.x, railWay.z), 1);
    }

    /** Server: the way its crew goes along the track now, none if it leads no nearer, and the place that is for. */
    @Nullable private Vec3 railWay;
    private boolean leaves;
    private Vec3 railFor = Vec3.ZERO;

    // ---- flying -----------------------------------------------------------------------------------------------

    /** How it flies, or null for one that doesn't. */
    @Nullable
    public AirRules.Kind flies() {
        return flies;
    }

    /** Whether it is in the air. */
    public boolean aloft() {
        return aloft;
    }

    void setShut(List<AirRules.Shut> all) {
        entityData.set(DATA_SHUT, AirRules.encode(all));
    }

    /** How far over the ground, or the water, it is. */
    private double high() {
        return getY() - ground(getX(), getZ());
    }

    private int ground(double x, double z) {
        return level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
    }

    private double fastest() {
        return Math.max(stats.speed(), design.frame().stats().airSpeed());
    }

    /** One tick in the air, or of leaving the ground. Returns false for one that stays on it. */
    private boolean fly(Vec3 input) {
        boolean helm = getControllingPassenger() instanceof Player p && !knockedOut() && VehicleRules.canDrive(design, dev.primordia.neoforge.form.Movement.drawnHeight(p));
        boolean storm = level().isThundering(), closed = AirRules.shut(shut, getX(), getZ());
        dev.primordia.core.civ.vehicle.AirPilot.Order told = null;
        double keys = input.z, top = design.frame().stats().airSpeed();
        if (!helm && !level().isClientSide && Flier.crewed(this)) { // its crew gives the orders a pilot's keys would
            told = flier.order(this, turnRate(), getDeltaMovement().horizontalDistance() * 20);
            lift = told == null ? 0 : told.lift();
            helm = true;
            top *= 1 + skill().speed();
            if (aloft && told != null) {
                keys = told.on() ? 1 : 0;
                setYRot(skill().turned(getYRot(), told.yaw()));
                yBodyRot = yHeadRot = getYRot();
            }
        }
        float yaw = getYRot() * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw)), v = getDeltaMovement();
        double along = v.x * fwd.x + v.z * fwd.z;
        // A pilot's game moved it until now: the server takes over at the speed it had.
        if (piloted && !level().isClientSide) along = pace / 20;
        if (!aloft) {
            boolean stands = onGround() || isInWater() && (flies == AirRules.Kind.BALLOON || design.frame().stats().floats() > 0);
            if (!helm || lift <= 0 || !stands || !AirRules.lifts(flies, along * 20, storm, closed)) return false;
            aloft = true;
        }
        double want = AirRules.ahead(flies, top, keys, helm, along * 20) / 20;
        if (flies == AirRules.Kind.PLANE && helm) want = Handling.pitched(want * 20, top, lift > 0 && high() >= flies.ceiling ? 0 : lift) / 20;
        double next = along + Mth.clamp(want - along, -0.02, 0.02);
        double climb = knockedOut() ? -AirRules.DROP : AirRules.climb(flies, next * 20, high(), lift, helm, storm, closed);
        double vy = v.y + Mth.clamp(climb / 20 - v.y, -0.03, 0.03);
        if (vy > 0 && climb <= 0) vy = 0; // the ceiling is where it stops
        double[] by = AirRules.slide(shut, getX(), getZ(), fwd.x * next, fwd.z * next);
        setDeltaMovement(by[0], vy, by[1]);
        move(MoverType.SELF, getDeltaMovement());
        if (horizontalCollision) setDeltaMovement(getDeltaMovement().multiply(0.2, 1, 0.2));
        return true;
    }

    /** Whether it is in the air after this tick, and what a landing costs. */
    private void settle() {
        Vec3 now = position();
        double went = lastAt == null ? 0 : Math.hypot(now.x - lastAt.x, now.z - lastAt.z) * 20;
        lastAt = now;
        purse.tick(flies, fastest());
        if (onGround() || isInWater()) stood = now.y;
        boolean was = aloft;
        if (onGround() || isInWater()) aloft = false;
        // The pilot's own game knows when it took off. Off a ledge it flies, over a bump it doesn't.
        else if (!aloft) aloft = level().noCollision(this, getBoundingBox().expandTowards(0, isControlledByLocalInstance() ? -1.2 : -0.5, 0));
        if (aloft) airborne++;
        else if (was && !level().isClientSide && airborne > 20 && getControllingPassenger() != null && !knockedOut()) land();
        if (!aloft) airborne = 0;
        piloted = getControllingPassenger() != null;
        pace += (Math.min(went, fastest() * 1.5) - pace) * 0.3;
    }

    private void land() {
        ground = sampleGround();
        boolean smooth = ground == VehicleRules.Ground.ROAD || isInWater();
        float left = (float) AirRules.landed(getHealth(), getMaxHealth(), pace, smooth);
        if (left >= getHealth()) return;
        setHealth(left);
        level().playSound(null, blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_CREAK.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 1f, 0.7f);
        if (getControllingPassenger() instanceof ServerPlayer p) Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.rough_landing");
    }

    /**
     * Whether its pilot's game may move it here (server, from their message): no further than it flies, not up past its ceiling, and
     * not into a shut sky. A vehicle that doesn't fly is held to nothing more than the game holds it to.
     */
    public boolean mayFly(double x, double y, double z) {
        if (flies == null) return true;
        if (aloft) {
            if (y > getY() + 1e-3 && y - ground(x, z) > flies.ceiling + 2) return false;
            // Driving down a step under a shut sky is no flight: it stays under where it stood, with the ground right below.
            boolean steps = y <= stood + 0.1 && !level().noCollision(this, getBoundingBox().move(x - getX(), y - getY(), z - getZ()).expandTowards(0, -1.3, 0));
            if (!steps && AirRules.trespasses(shut, getX(), getZ(), x, z, 1)) return false;
        }
        return purse.spend(Math.hypot(x - getX(), z - getZ()), y - getY(), aloft);
    }

    /** In the air nothing pulls it down but its own rules. */
    @Override
    public boolean isNoGravity() {
        return aloft || bridging;
    }

    private boolean bridging;

    /** A guard crew's steering this tick: turns the vehicle, and says how hard to drive (0 to 1). */
    private double crewThrottle() {
        var order = switch (crewMode) {
            case FOLLOW -> {
                Player leader = crewLeader == null ? null : level().getPlayerByUUID(crewLeader);
                yield leader == null || leader.isSpectator()
                        ? new dev.primordia.core.civ.vehicle.CrewOrders.Steer(getYRot(), 0) : Errands.follow(this, leader, follows, round);
            }
            case WORK -> dev.primordia.core.civ.vehicle.CrewOrders.work(stats.ram(), horizontalCollision, getYRot());
            case SORTIE -> way == null || crew().findAny().isEmpty() ? new dev.primordia.core.civ.vehicle.CrewOrders.Steer(getYRot(), 0)
                    : dev.primordia.core.civ.vehicle.CrewOrders.charge(way.x - getX(), way.z - getZ(), getYRot());
            case ERRAND -> Errands.steer(this);
            case NONE -> new dev.primordia.core.civ.vehicle.CrewOrders.Steer(getYRot(), 0);
        };
        float yaw = skill().turned(getYRot(), order.yaw());
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        return order.throttle();
    }

    /** What it stands or floats on now. */
    VehicleRules.Ground sampleGround() {
        if (aloft) return VehicleRules.Ground.AIR;
        if (railed()) return VehicleRules.Ground.RAIL;
        if (isInWater()) {
            return level().getBiome(blockPosition()).is(BiomeTags.IS_OCEAN) ? VehicleRules.Ground.OPEN_SEA : VehicleRules.Ground.RIVER;
        }
        if (!onGround()) return ground;
        BlockPos below = getBlockPosBelowThatAffectsMyMovement();
        boolean road = level().getBlockState(below).is(Vehicles.ROAD) || level().getBlockState(below.above()).is(Vehicles.ROAD)
                || level().getBlockState(blockPosition()).is(Vehicles.ROAD);
        return road ? VehicleRules.Ground.ROAD : VehicleRules.Ground.ROUGH;
    }

    public VehicleRules.Ground ground() {
        return ground;
    }

    @Override
    public void tick() {
        lastYaw = getYRot();
        super.tick();
        if (flies != null) settle();
        if (getControllingPassenger() == null) helm = 0;
        if (dev.primordia.neoforge.util.Ticks.every(this, 5)) ground = sampleGround();
        if (level().isClientSide) {
            sinceThrow++;
            sinceRam++;
            sinceArrived++;
            turnsWas = turns;
            turns += (knockedOut() ? -turns : Mth.clamp(Mth.wrapDegrees(getYRot() - lastYaw) / turnRate(), -1, 1) - turns) * 0.3;
            lieDown();
            if (rolls() && Math.hypot(getX() - xo, getZ() - zo) > 0.03) {
                var in = Climbing.leaves(this);
                if (in != null) Climbing.rustle(this, in);
            }
            wear.tick(getUUID().getLeastSignificantBits(), Mth.clamp(getHealth() / getMaxHealth(), 0, 1), 0, 8, () -> dev.primordia.neoforge.client.HurtLooks.quads(design));
            if (design.frame() != null) moveParts();
            return;
        }
        holdWalkers();
        if (rolls() && dev.primordia.neoforge.util.Ticks.every(this, 5)) {
            boolean wild = Climbing.wild((ServerLevel) level(), this);
            if (wild != entityData.get(DATA_WILD)) entityData.set(DATA_WILD, wild);
        }
        // Its driver's own game moves it: the server only has to know that one over a gap doesn't fly.
        bridging = rolls() && getControllingPassenger() instanceof Player && climbing.bridges(this, Vec3.directionFromRotation(0, getYRot()), spans(20 * Math.hypot(getX() - xo, getZ() - zo)));
        if (rolls() && design.chassis().heavy()) Works.snap((ServerLevel) level(), this);
        if (railed()) resetFallDistance();
        if (sails()) trim();
        if (refitTo != null) {
            if (level().getGameTime() >= refitDone) finishRefit();
            else if (dev.primordia.neoforge.util.Ticks.every(this, 40)) {
                ServerLevel sl = (ServerLevel) level();
                sl.playSound(null, blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_REFIT.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.4f, 1f);
                sl.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, getX(), getY() + 1, getZ(), 6, 0.8, 0.4, 0.8, 0.05);
            }
            return;
        }
        if (trial) {
            if (dev.primordia.neoforge.util.Ticks.every(this, 20)) Skies.second((ServerLevel) level(), this);
            return;
        }
        if (reload > 0) reload--;
        if (bores && getControllingPassenger() instanceof ServerPlayer p) Boring.tick((ServerLevel) level(), this, p);
        if (!works.isEmpty()) Works.tick((ServerLevel) level(), this);
        else if (entityData.get(DATA_WORKS)) shows(false);
        if (!penned.isEmpty() && stalls.isEmpty()) Pens.spill((ServerLevel) level(), this);
        if (!galley.idle()) {
            if (comforts.contains(dev.primordia.core.civ.vehicle.Comfort.GALLEY)) galley.tick((ServerLevel) level(), this);
            else galley.empty().forEach(this::spawnAtLocation); // a refit took it off
        }
        if (crewMode != dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && getPassengers().isEmpty()) setCrew(dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE, null);
        if (stats.ram() && dev.primordia.neoforge.util.Ticks.every(this, 5)) Vehicles.ramChampion((ServerLevel) level(), this);
        if (dev.primordia.neoforge.util.Ticks.every(this, 20)) {
            wentLately = position().distanceTo(secondAgo);
            secondAgo = position();
            record();
        }
        if (dev.primordia.neoforge.util.Ticks.every(this, 20) && isVehicle()) measure(); // a body may change aboard
        if (dev.primordia.neoforge.util.Ticks.every(this, 20)) Vehicles.secondTick((ServerLevel) level(), this);
        if (stats.catapult() && !knockedOut() && reload == 0 && !getPassengers().isEmpty() && getDeltaMovement().horizontalDistanceSqr() < 0.0025) {
            if (Vehicles.throwCatapult((ServerLevel) level(), this)) reload = reloads(dev.primordia.core.civ.vehicle.SiegeHooks.CATAPULT_RELOAD_TICKS);
            else reload = 20;
        }
        if (stats.boltThrower() && !knockedOut() && reload == 0 && !getPassengers().isEmpty())
            reload = BoltThrowers.shoot((ServerLevel) level(), this) ? reloads(dev.primordia.core.civ.vehicle.SiegeHooks.BOLT_RELOAD_TICKS) : 5;
    }

    /** Client: tells its moving parts what it is doing. */
    private void moveParts() {
        double yaw = getYRot() * Mth.DEG_TO_RAD, along = (getX() - xo) * -Math.sin(yaw) + (getZ() - zo) * Math.cos(yaw);
        // At all of it a wheel turns as fast as the ground goes by.
        double share = knockedOut() ? 0 : along * 20 / 6.6;
        rig.tell(On.SPEED, share);
        rig.tell(On.THROTTLE, Math.abs(share));
        stroke += Math.min(1, Math.abs(share)) * 0.35;
        rig.tell(On.DRIFT, Math.sin(stroke) * Math.min(1, Math.abs(share) * 3));
        rig.tell(On.TURN, Mth.wrapDegrees(getYRot() - lastYaw) / 4);
        rig.tell(On.AIM, stats.boltThrower() && getFirstPassenger() != null ? Mth.wrapDegrees(getFirstPassenger().getYHeadRot() - getYRot()) / 180 : 0);
        // A throw takes 4 ticks and the arm comes slowly back; a ram draws back and drives home.
        double arm = stats.ram() ? sinceRam < 20 ? Math.sin(Math.PI * sinceRam / 20.0) : 0 : sinceThrow > 20 ? Math.max(0, 1 - (sinceThrow - 20) / 40.0) : Math.min(1, sinceThrow / 4.0);
        rig.tell(On.SPOOL, stats.ram() || stats.catapult() || !entityData.get(DATA_WORKS) ? arm : 1);
        rig.tell(On.ENERGY, 1);
        rig.tell(On.GEAR, sails() ? furled : 0); // sails gather on it
        rig.tick();
    }

    // ---- how it handles ---------------------------------------------------------------------------------------

    /** Whether it is a boat whose sails its helm sets. */
    public boolean sails() {
        return flies == null && design.chassis().domain == VehiclePart.Domain.SEA && design.has(VehiclePart.SAIL);
    }

    /** How far its sails are set, 0 to {@link Handling#FULL_SAIL}. */
    public int sail() {
        return entityData.get(DATA_SAIL);
    }

    /** Whether something other than its sails drives it well. */
    private boolean rowed() {
        return design.has(VehiclePart.OARS) || design.frame() != null && design.frame().stats().engine();
    }

    private Handling.Way way() {
        if (aloft) return flies == AirRules.Kind.PLANE ? Handling.Way.PLANE : Handling.Way.BALLOON;
        if (stats.stepHeight() >= 1) return Handling.Way.LEGS; // by its parts, whatever it climbs
        return flies == null && design.chassis().domain == VehiclePart.Domain.SEA ? Handling.Way.BOAT : Handling.Way.WHEELS;
    }

    /** Degrees a tick it turns, all the way over and at speed. */
    private double turnRate() {
        return (aloft ? design.frame().stats().turn() / 20.0 : design.chassis().heavy() ? 2.5 : 4) * dev.primordia.core.craft.CraftRules.turn(fit(0)); // whoever steers hunched does it slower
    }

    /** Server: whoever has the helm sets the sails, a crew sails under full, and a boat nobody has the helm of is furled. */
    private void trim() {
        if (getControllingPassenger() instanceof ServerPlayer p && !knockedOut() && VehicleRules.canDrive(design, dev.primordia.neoforge.form.Movement.drawnHeight(p))) {
            int now = sails.tick(p.zza, p.jumping);
            if (now == sail()) return;
            entityData.set(DATA_SAIL, now);
            if (now == 0) Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.sails_furled");
            else Notify.bar(p, Notify.Tone.NOTE, "civ.vehicles.sails", now, Handling.FULL_SAIL);
            return;
        }
        boolean crewed = !knockedOut() && crewMode != dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && getDeltaMovement().horizontalDistanceSqr() > 1e-4;
        sails.put(crewed ? Handling.FULL_SAIL : 0);
        entityData.set(DATA_SAIL, sails.set());
    }

    /** How its body lies this far into the tick (client). */
    public Handling.Lie lie(float partial) {
        return body.at(partial);
    }

    /** How many blocks a cell of it is a side. */
    public double size() {
        return size;
    }

    /** How high over its foot it tips about. */
    public double middle() {
        return getBbHeight() / 2;
    }

    /** How much of its sail is taken in, 0 to 1 (client). */
    public double furled(float partial) {
        return Mth.lerp(partial, furledWas, furled);
    }

    /** How far its hull reaches behind and ahead of its middle, in blocks. */
    public double[] length() {
        return length;
    }

    /** Where its wheels are, on land; client: how far each is off its place to stand on its own ground, now and a tick ago. */
    private List<Suspension.Wheel> wheels = List.of();
    private double[] lifts = {}, liftsWas = {}, high = {};
    /** The last tick it went up a bank. */
    private int rose = -5;

    /** Client: how far the wheels are off their places this far into the tick, in blocks, by their parts' cells. */
    public java.util.Map<Integer, Float> lifts(float partial) {
        java.util.Map<Integer, Float> out = new java.util.HashMap<>();
        for (int i = 0; i < wheels.size() && i < lifts.length; i++) if (wheels.get(i).cell() >= 0) out.put(wheels.get(i).cell(), (float) Mth.lerp(partial, liftsWas[i], lifts[i]));
        return out;
    }

    /** The ground beside its foot, as a wheel finds it. */
    private double groundAt(double x, double z, double from) {
        Vec3 at = new Vec3(x, 0, z).yRot(-getYRot() * Mth.DEG_TO_RAD);
        double most = getY() + from + (tickCount - rose < 5 ? climbs : CLIMBS) + 0.05;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(most); y >= Mth.floor(getY() + from - 1.5); y--) {
            var shape = level().getBlockState(p.set(Mth.floor(getX() + at.x), y, Mth.floor(getZ() + at.z))).getCollisionShape(level(), p, net.minecraft.world.phys.shapes.CollisionContext.of(this));
            if (shape.isEmpty()) continue;
            double top = y + shape.max(net.minecraft.core.Direction.Axis.Y);
            return top > most ? Suspension.Ground.WALL : top - getY();
        }
        return Suspension.Ground.HOLE;
    }

    /** Client: a tick on its wheels over the ground. Where someone walks its decks they stand on them level, and a viewer who asked for that sees it level too. */
    private void ride(boolean level) {
        if (!onGround() && getY() - yo > 0.02) rose = tickCount; // up a bank: its nose goes up to the edge
        // One that stands still needs no new look at the ground but now and then, for a block that was dug from under it.
        if (high.length != wheels.size() || getX() != xo || getY() != yo || getZ() != zo || getYRot() != lastYaw || dev.primordia.neoforge.util.Ticks.every(this, 10))
            high = Suspension.stands(this::groundAt, wheels, size);
        Handling.Lie to = Suspension.lie(wheels, high);
        body.ride(level ? new Handling.Lie(0, 0, to.rise()) : to, yo, getY());
        body.lift(Suspension.sunk(wheels, high, body.at(1), middle()));
        liftsWas = lifts;
        lifts = Suspension.travel(wheels, high, body.at(1), middle());
    }

    /** Client: how hard it turns, -1 (left) to 1 (right), as those aboard show it. */
    public double turns(float partial) {
        return Mth.lerp(partial, turnsWas, turns);
    }

    /** Client: how high those aboard throw their hands up, 0 to 1: three times, for two seconds, when they get where they were sent. */
    public double cheers(float partial) {
        double t = (sinceArrived + partial) / 40;
        return t >= 1 || knockedOut() ? 0 : Math.min(1, Math.min(t, 1 - t) * 6) * (0.75 + 0.25 * Math.cos(t * 6 * Math.PI));
    }

    /** Client: a tick of how its body lies, from how it goes, so that everyone sees it the same. */
    private void lieDown() {
        furledWas = furled;
        furled += (1 - sail() / (double) Handling.FULL_SAIL - furled) * 0.15;
        double yaw = getYRot() * Mth.DEG_TO_RAD, along = ((getX() - xo) * -Math.sin(yaw) + (getZ() - zo) * Math.cos(yaw)) * 20;
        double turned = Mth.wrapDegrees(getYRot() - lastYaw) / turnRate();
        Handling.Lie to = Handling.Lie.LEVEL;
        if (knockedOut() || steady) to = Handling.Lie.LEVEL;
        else if (aloft) to = Handling.air(flies, turned, along, (getY() - yo) * 20, tickCount);
        else if (isInWater() && (flies != null || design.chassis().domain == VehiclePart.Domain.SEA)) {
            boolean open = ground == VehicleRules.Ground.OPEN_SEA;
            to = Handling.sea(getX(), getZ(), level().getGameTime() % 72000, Handling.waves(open, level().isRaining(), level().isThundering()),
                    design.chassis().heavy(), along / Math.max(1, speedOn(ground)), turned);
        }
        var rail = to == Handling.Lie.LEVEL && !steady ? rail().orElse(null) : null;
        if (rail != null && rail.shape().slope()) RailRules.along(rail, -Math.sin(yaw), Math.cos(yaw)).ifPresent(on -> slope = Math.toDegrees(Math.atan(rail.rise(on))));
        else slope = 0;
        if (slope != 0) to = new Handling.Lie(slope, 0, 0);
        // Whoever walks its decks stands on them as they lie level, so it hardly tips under them.
        boolean rides = !wheels.isEmpty() && !isInWater() && !knockedOut() && !railed();
        boolean walked = (to != Handling.Lie.LEVEL || rides) && !hull.isEmpty() && level().players().stream().anyMatch(p -> p.getVehicle() == null && p.getY() > getY() + 0.2 && onDecks(p.position()) && distanceToHull(p.position()) < 0.3);
        if (rides && !walked) {
            ride(steady);
            return;
        }
        if (lifts.length > 0) {
            lifts = new double[lifts.length];
            liftsWas = lifts;
        }
        if (walked) to = to.times(0.12);
        body.tick(to);
    }

    private double stroke;
    /** Client: how steep the rails are that it goes up or down, in degrees. */
    private double slope;

    /** What is built from parts may reach well past the box it moves as. */
    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(3 * size);
    }

    /** It is taken hold of a little past the box it moves as, which is smaller than it looks. */
    @Override
    public float getPickRadius() {
        return 0.8f;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_THROW) sinceThrow = 0;
        else if (id == EVENT_RAM) sinceRam = 0;
        else if (id == EVENT_ARRIVED) sinceArrived = 0;
        else super.handleEntityEvent(id);
    }

    @Nullable UUID onCity() {
        return onCity;
    }

    void setOnCity(@Nullable UUID city) {
        onCity = city;
    }

    // ---- damage and the wreck ---------------------------------------------------------------------------------

    /** The boring wagon a rival city has standing at the end of the tunnel it digs ({@code home.SpiceRoots}): nobody's to drive or to break. */
    public static final String DIGGERS = "primordia_diggers_wagon";

    public boolean diggers() {
        return getTags().contains(DIGGERS);
    }

    /** How it shows the blows it has taken (client). */
    public final dev.primordia.core.voyage.ship.HullWear wear = new dev.primordia.core.voyage.ship.HullWear();

    @Override
    public void handleDamageEvent(DamageSource source) {
        super.handleDamageEvent(source);
        Vec3 from = source.getSourcePosition(), way = from == null ? Vec3.ZERO : from.subtract(position().add(0, middle(), 0));
        way = way.lengthSqr() < 0.01 ? new Vec3(0, 1, 0) : way.normalize().yRot(getYRot() * Mth.DEG_TO_RAD);
        wear.struck(new float[]{(float) way.x, (float) way.y, (float) way.z});
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if ((diggers() || trial) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) return false;
        if (source.getEntity() != null && hasPassenger(source.getEntity())) return false;
        if (knockedOut() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (level() instanceof net.minecraft.server.level.ServerLevel l && town() != null && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && dev.primordia.neoforge.civ.act.GrandActs.turns(this, town(), source)) return false;
        if (level() instanceof ServerLevel l && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && Guard.keeps(l, this, source)) return false;
        boolean hit = super.hurt(source, (float) (amount * armour(source)));
        if (hit) struckAt = level().getGameTime();
        if (hit && keeper() != null && source.getEntity() instanceof LivingEntity && !level().isClientSide) {
            if (level().getGameTime() - foughtAt > VehiclePlate.FIGHT_ENDS) plate = plate.fought();
            foughtAt = level().getGameTime();
        }
        return hit;
    }

    /**
     * The share of a hit that gets through the plating on the side it comes from (VehicleRules.damageFactor): front
     * plating turns blows from ahead, side plating arrows from the walls. Hits with no position get no help.
     */
    public double armour(DamageSource source) {
        var from = source.getSourcePosition();
        if (from == null) return 1.0;
        double dx = from.x - getX(), dz = from.z - getZ();
        if (dx * dx + dz * dz < 1e-6) return 1.0;
        double towards = Math.toDegrees(Math.atan2(-dx, dz));
        return dev.primordia.core.civ.vehicle.VehicleRules.damageFactor(design, towards - getYRot());
    }

    /** Whether {@code at} is before its front. */
    public boolean faces(Vec3 at) {
        double degrees = Math.toDegrees(Math.atan2(-(at.x - getX()), at.z - getZ())) - getYRot();
        return VehicleRules.facing(degrees).filter(dev.primordia.core.civ.vehicle.Mount.FRONT::equals).isPresent();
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
        if (!level().isClientSide && !isRemoved() && !dead && !trial && !knockedOut() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && KnockOuts.spared((ServerLevel) level(), this)) {
            KnockOuts.knockOut((ServerLevel) level(), this);
            return;
        }
        if (!level().isClientSide && !isRemoved() && !dead && !trial) {
            Riders.escape((ServerLevel) level(), this);
            Vehicles.wrecked((ServerLevel) level(), this, source);
        }
        super.die(source);
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {}

    @Override
    protected void tickDeath() {
        if (!level().isClientSide && !isRemoved()) remove(RemovalReason.KILLED);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel l && reason.shouldDestroy() && !penned.isEmpty()) Pens.spill(l, this);
        if (!level().isClientSide && reason.shouldDestroy() && keeper() != null)
            VehicleSavedData.get(((ServerLevel) level()).getServer()).removeVehicle(keeper(), getUUID());
        super.remove(reason);
    }

    // ---- LivingEntity's equipment (vehicles have none) --------------------------------------------------------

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

    /** The vehicle's design name, for chat and the hold's title. */
    public Optional<String> label() {
        return Optional.of(design.name());
    }
}
