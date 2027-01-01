package dev.primordia.neoforge.voyage;

import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ShipRamp;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.core.voyage.ship.Combat;
import dev.primordia.core.voyage.ship.FlightRules;
import dev.primordia.core.voyage.ship.ModuleKind;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.PowerRules;
import dev.primordia.core.voyage.ship.ShipAnim;
import dev.primordia.core.voyage.ship.ShipBody;
import dev.primordia.core.voyage.ship.ShipJob;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipStats;
import dev.primordia.core.voyage.ship.SteerRules;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.core.Direction;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * A ship's body (space-stage-plan.md section 6): an entity you step into, like a boat, made from the owner's ship
 * record at their team's Launch Pad. The owner takes the helm, or someone the owner lets fly it ({@link Hangars#mayFly}),
 * and only with {@code VOYAGE_PILOT}; teammates of any land stage ride along. W flies where the pilot looks, S backs off, A and D turn, jump climbs, and with no input
 * it hovers, and goes on hovering while someone who may fly it is aboard or inside. With nobody like that it settles gently to the ground. Sneak-use by the owner opens the bay.
 *
 * <p>The crew works the tools on its belt ({@link ShipTools}): the owner at the helm uses them all, whoever sits in the
 * seat behind is the gunner and in the next the operator. The pilot, and whoever sits at the engine station, share out the
 * reactor's power ({@link PowerRules}). It is never destroyed: with no hull left it is {@link #crippled()}, with everything
 * aboard, until a dock has mended enough of it.
 */
public class ShipEntity extends LivingEntity implements Decked {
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

    /** How the reactor's power is shared, packed ({@link PowerRules.Sharing#pack}), and which seat each rider has, by their id. */
    private static final EntityDataAccessor<Integer> DATA_POWER = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> DATA_SEATS = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.COMPOUND_TAG);
    /** The riders who may fly and use the ship's fittings; see {@link #able}. */
    private static final EntityDataAccessor<CompoundTag> DATA_ABLE = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.COMPOUND_TAG);

    /** The entity id of the ship it is docked to, or 0 ({@link Docking}). */
    private static final EntityDataAccessor<Integer> DATA_DOCKED = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.INT);
    /** How long the sleeve from its collar to the doorway of the berth it lies at is, or 0. */
    private static final EntityDataAccessor<Float> DATA_SLEEVE = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.FLOAT);

    /** Whether it is crippled: no hull left, slow and out of the fight. */
    private static final EntityDataAccessor<Boolean> DATA_CRIPPLED = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.BOOLEAN);
    /** Whether the autopilot flies it ({@link Autopilot}): then the server moves it, also for its pilot. Never saved. */
    private static final EntityDataAccessor<Boolean> DATA_AUTO = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.BOOLEAN);
    /** The game time its boost ends, 0 for one that never had any. */
    private static final EntityDataAccessor<Integer> DATA_BOOST = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.INT);
    /** Whether it stands on the ground. Its ramps follow this, which everyone who sees it is told, and never a tick's own {@link #onGround}. */
    private static final EntityDataAccessor<Boolean> DATA_LANDED = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.BOOLEAN);
    /** How far its star drive has charged for a jump, 0 to 1, in twentieths: the rings spin up and the stars pull ahead. */
    private static final EntityDataAccessor<Float> DATA_SPOOL = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.FLOAT);
    /** What the dry dock is building on it: the kind, the steps done and the ship wanted, or "" ({@link ShipJob}). */
    private static final EntityDataAccessor<String> DATA_WORK = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.STRING);
    /** What the Ward shield's pool holds ({@link Combat}), or -1 for full: the crew's HUD shows it. Not saved: it starts full. */
    private static final EntityDataAccessor<Float> DATA_SHIELD = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.FLOAT);
    /** Pips knocked out of each system, three bits each in {@link PowerSystem} order: the pilot's own game flies by them too. */
    private static final EntityDataAccessor<Integer> DATA_KNOCKED = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.INT);

    /** The belt's cooldowns and who holds what (server). */
    final ShipTools.State belt = new ShipTools.State();

    /** Client: whether the local pilot holds jump. Set by the client setup; the server never asks. */
    public static BooleanSupplier climbKey = () -> false;
    /** Client: whether they hold the key that sinks. */
    public static BooleanSupplier sinkKey = () -> false;
    /** Set by the client: whether no screen is open (so the chart isn't asked for over itself). */
    public static BooleanSupplier noScreen = () -> false;

    /** What a ship asks of the pilot at this computer. */
    public interface Helm {
        /** Whether the ship comes round to where they look; else the side keys turn it and their view goes with it. */
        boolean byView();

        /** Whether the throttle stays where it is put; else the ship goes only while the key is held. */
        boolean throttleStays();

        /** Whether they look about now, without steering. */
        boolean looking();

        /** How far down they mean to fly, in degrees. */
        float pitch(Player p);
    }

    /** Set by the client; the server never asks. */
    public static Helm helm = new Helm() {
        @Override
        public boolean byView() {
            return false;
        }

        @Override
        public boolean throttleStays() {
            return true;
        }

        @Override
        public boolean looking() {
            return false;
        }

        @Override
        public float pitch(Player p) {
            return p.getXRot();
        }
    };
    /** Client side: how far the ship turned last tick, how far down it points and how that changes, and how far the side keys slide it. */
    private double turning, aim, aiming, slide;
    /** The pilot's throttle, from {@link FlightRules#REVERSE} to 1, and whether it waits at nothing for the key to be let go (client). */
    private double throttle;
    private boolean notch;
    /** The tick their hands were last on it, and how far down the ground is, up to {@link FlightRules#LOW}. */
    private int flownAt = -100;
    private double over = FlightRules.LOW;
    /** The heading the server last let its pilot turn to, and what they may still turn, in degrees. NaN when nobody's turns count. */
    private double heading = Double.NaN, mayTurn;
    /** Where it was a tick ago, how fast it goes by that, and how far its pilot may still take it at once, in blocks (server). */
    @Nullable private Vec3 lastAt;
    private double pace, mayGo;
    /** Its way in a tick, smoothed (server): the pilot's own game never says how fast it goes. */
    private Vec3 flew = Vec3.ZERO;
    /** On every screen but its pilot's: what carries it from one message of the server's to the next. */
    private final dev.primordia.core.voyage.ship.Glide glide = new dev.primordia.core.voyage.ship.Glide();

    /** Client side: the tick after which holding climb at the clouds may ask for the chart again. */
    private int askAgain;

    private ShipLayout design = ShipLayout.starter(Hull.DART);
    private ShipStats stats = ShipStats.of(design);
    /** How tall a body its cockpit holds, and how much room is under the glass beside a plain one ({@link dev.primordia.core.voyage.ship.CockpitFit}). */
    private double holds = dev.primordia.core.voyage.ship.CockpitFit.tall(design), glass = dev.primordia.core.voyage.ship.CockpitFit.room(design);
    private ShipMesh.Model model = ShipMesh.model(design);
    private ShipBody body = ShipBody.of(design);
    private PowerRules.Sharing wants = PowerRules.wants(design);
    private final ShipHitBox[] boxes = new ShipHitBox[ShipBody.MOST];
    /** What the dry dock is building, or null, and what the ship looks like meanwhile. */
    @Nullable private ShipJob work;
    @Nullable private ShipLayout workShown;
    /** Set when the body may have come to stand in blocks: it is lifted out on the next tick (server). */
    private boolean unsettled;
    /** Whether a dock has begun to mend it (not saved: it only says so once). */
    boolean mending;
    /** Seconds flown above the clouds with a Star scoop, toward its next unit (not saved: a minute at most). */
    int scooped;
    @Nullable private UUID owner;
    private int generation;
    private final SimpleContainer bay = new SimpleContainer(54);
    /** What each of the crew was last told the Tinter may paint. Memory only: a crew that comes back is told again. */
    final java.util.Map<net.minecraft.world.entity.Entity, List<String>> toldTints = new java.util.HashMap<>();

    public ShipEntity(EntityType<? extends ShipEntity> type, Level level) {
        super(type, level);
        for (int i = 0; i < boxes.length; i++) boxes[i] = new ShipHitBox(this);
        setId(ENTITY_COUNTER.getAndAdd(boxes.length + 1) + 1);
        show(design);
        applyHull(false);
    }

    // ---- the boxes it is hit by -------------------------------------------------------------------------------

    /** The boxes' ids follow the ship's, on both sides, so a click on one finds it. */
    @Override
    public void setId(int id) {
        super.setId(id);
        if (boxes != null) for (int i = 0; i < boxes.length; i++) boxes[i].setId(id + i + 1);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        for (ShipHitBox b : boxes) b.follow();
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public ShipHitBox[] getParts() {
        return boxes;
    }

    /** A ship is hit where it has modules, not by the box it moves as. */
    @Override
    public boolean isPickable() {
        return super.isPickable() && !boxes[0].used();
    }

    /** How far a point is from the nearest part of the ship, squared. */
    @Override
    public double distanceToHull(Vec3 from) {
        double least = getBoundingBox().distanceToSqr(from);
        for (ShipHitBox b : boxes) if (b.used()) least = Math.min(least, b.getBoundingBox().distanceToSqr(from));
        if (!steps().isEmpty()) least = Math.min(least, dev.primordia.core.voyage.ship.HullWalk.apart(steps(), rig(from)));
        return least;
    }

    /** Everything drawn of it: a long ship reaches far out of the box it moves as. */
    @Override
    public AABB getBoundingBoxForCulling() {
        double r = Math.hypot(model.frame().hl(), model.frame().hw()) + 1 + (docked() == 0 ? 0 : Docking.RANGE);
        return new AABB(getX() - r, getY() - 1, getZ() - r, getX() + r, getY() + Math.max(r, model.frame().high() + 1), getZ() + r);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes()
                .add(Attributes.MAX_HEALTH, Hull.DART.hull)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    // ---- the record -------------------------------------------------------------------------------------------

    /** What the owner built in the Shipyard. */
    public ShipLayout design() {
        return design;
    }

    public ShipStats stats() {
        return stats;
    }

    /** What the ship looks like, and where its seats are. */
    public ShipMesh.Model model() {
        return model;
    }

    /** What the dry dock is building on this ship, or null. It can't be boarded or flown meanwhile. */
    @Nullable
    public ShipJob work() {
        return work;
    }

    /** What to draw: the ship, or as much of it as the dry dock has built (client). */
    public ShipLayout shown() {
        return workShown != null ? workShown : design;
    }

    /** Shows how far the dry dock has got, or that it is done (null, server). */
    void showWork(@Nullable ShipJob job) {
        String s = job == null ? "" : job.kind().ordinal() + ";" + job.done() + ";" + job.to().encode();
        if (!s.equals(entityData.get(DATA_WORK))) entityData.set(DATA_WORK, s);
        readWork(s);
    }

    private void readWork(String s) {
        String[] f = s.split(";", 3);
        java.util.Optional<ShipLayout> to = f.length < 3 ? java.util.Optional.empty() : ShipLayout.decode(f[2]);
        work = to.map(l -> {
            ShipJob j = switch (ShipJob.Kind.values()[Integer.parseInt(f[0])]) {
                case REFIT -> ShipJob.refit(design, l, null);
                case NEW -> ShipJob.fresh(l, null);
            };
            return new ShipJob(j.kind(), j.from(), j.to(), Integer.parseInt(f[1]), java.util.Map.of(), null);
        }).orElse(null);
        workShown = work == null || !level().isClientSide ? null : work.shown();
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
    void setUp(ShipLayout d, UUID owner, int generation) {
        this.owner = owner;
        entityData.set(DATA_OWNER, java.util.Optional.ofNullable(owner));
        this.generation = generation;
        setDesign(d);
        applyHull(true);
        unsettled = true;
    }

    /**
     * A refit in place (server): the body takes the new design and keeps the share of hull it had. The stacks aboard move
     * up into the new holds; {@link Voyage#refit} has checked that they, the creatures and the riders fit.
     */
    void refit(ShipLayout d) {
        float share = getMaxHealth() <= 0 ? 1 : getHealth() / getMaxHealth();
        setDesign(d);
        applyHull(false);
        setHealth(Math.max(1, share * getMaxHealth()));
        packBay(0);
        reseat();
        unsettled = true;
    }

    /** Gives a ship nobody owns its looks and its shape (server). Its hull and how it fights are its own business. */
    void dress(ShipLayout d) {
        setDesign(d);
        refreshDimensions();
    }

    public void forTestsDress(ShipLayout d) { dress(d); }

    private void setDesign(ShipLayout d) {
        PowerRules.Sharing wanted = wants;
        show(d);
        // Power is shared out as it comes again when the ship wants it otherwise.
        if (!wants.equals(wanted) || !PowerRules.allowed(power(), wants, stats.powerMade())) sharePower(PowerRules.standard(wants, stats.powerMade()));
        entityData.set(DATA_DESIGN, d.encode());
    }

    private void show(ShipLayout d) {
        design = d;
        stats = ShipStats.of(d);
        holds = dev.primordia.core.voyage.ship.CockpitFit.tall(d);
        glass = dev.primordia.core.voyage.ship.CockpitFit.room(d);
        model = ShipMesh.model(d);
        body = ShipBody.of(d);
        hull = null;
        lies = null;
        laid = null;
        steps = footing = null;
        wants = PowerRules.wants(d);
        for (int i = 0; i < boxes.length; i++) {
            boxes[i].fit(i < body.parts().size() ? body.parts().get(i) : null);
            boxes[i].follow();
        }
    }

    @Nullable private List<double[]> hull;

    /** What someone on foot walks on and into, in blocks of rig space. */
    @Override
    public List<double[]> hull() {
        if (hull == null) hull = dev.primordia.core.voyage.ship.HullWalk.boxes(design);
        return hull;
    }

    /** The hull, and the ramps while they are down. */
    @Override
    public List<double[]> footing() {
        if (steps().isEmpty()) return hull();
        if (footing == null) footing = java.util.stream.Stream.concat(hull().stream(), steps().stream()).toList();
        return footing;
    }

    @Override
    public boolean firm() {
        return isAlive() && work == null;
    }

    /** The space it moves as, and the boxes it is hit by. */
    public ShipBody body() {
        return body;
    }

    // ---- power ------------------------------------------------------------------------------------------------

    /** The pips each system wants. */
    public PowerRules.Sharing powerWanted() {
        return wants;
    }

    /** What its reactor makes. */
    protected int powerMade() {
        return stats.powerMade();
    }

    /** The pips each system has. */
    public PowerRules.Sharing power() {
        return PowerRules.Sharing.unpack(entityData.get(DATA_POWER)).orElseGet(() -> PowerRules.standard(wants, stats.powerMade()));
    }

    /** What the sharing does to the ship, with any pips a hit has knocked out taken away. */
    public PowerRules.Effect powered() {
        return PowerRules.effect(running(), wants);
    }

    /** The pips each system runs on now: its share, less any knocked out. */
    public PowerRules.Sharing running() {
        PowerRules.Sharing s = power();
        for (PowerSystem sys : PowerSystem.values()) s = s.with(sys, Combat.running(s.of(sys), knocked(sys)));
        return s;
    }

    // ---- the shield pool and knocked-out systems ---------------------------------------------------------------

    /** What the Ward shield's pool holds when full. */
    public float shieldMax() {
        return Combat.capacity(stats.shield(), getMaxHealth());
    }

    /** What it holds now. */
    public float shieldPool() {
        float v = entityData.get(DATA_SHIELD);
        return v < 0 ? shieldMax() : Math.min(v, shieldMax());
    }

    void setShieldPool(float v) {
        entityData.set(DATA_SHIELD, Math.max(0, Math.min(shieldMax(), v)));
    }

    /** Pips knocked out of a system now. */
    public int knocked(PowerSystem sys) {
        return entityData.get(DATA_KNOCKED) >>> 3 * sys.ordinal() & 7;
    }

    /** When each knocked-out pip comes back, by system, in ticks of this body's life (server). */
    private final java.util.Map<PowerSystem, java.util.List<Integer>> knocks = new java.util.EnumMap<>(PowerSystem.class);

    /** Knocks a pip out of a system for {@link Combat#knockTicks}, if it has any left to lose (server). */
    public boolean knock(PowerSystem sys) {
        return knock(sys, false);
    }

    /** Pips this system can lose at a time. */
    protected int mostKnocked(PowerSystem sys) {
        return Combat.MOST_KNOCKED;
    }

    /** As above; one an EM weapon knocks out is back sooner on a ship that is grounded ({@link ShipStats#em}). */
    boolean knock(PowerSystem sys, boolean em) {
        var list = knocks.computeIfAbsent(sys, k -> new java.util.ArrayList<>());
        if (list.size() >= mostKnocked(sys) || power().of(sys) - list.size() <= 0) return false;
        list.add(tickCount + Combat.knockTicks(stats.mend(), em ? stats.em() : 100));
        syncKnocks();
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1, getZ(), 12, 0.8, 0.5, 0.8, 0.2);
            for (Entity e : getPassengers())
                if (e instanceof net.minecraft.server.level.ServerPlayer sp) dev.primordia.neoforge.util.Notify.bar(sp, dev.primordia.neoforge.util.Notify.Tone.DANGER,
                        "voyage.ship.knocked." + sys.id());
        }
        return true;
    }

    /** One second of mending knocked-out pips, as a player's ship has it with nobody at the engine station. For tests. */
    public void forTestsMendASecond() {
        mendKnocks(stats.has(dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM), false, 0);
    }

    /** Once a second: knocked-out pips come back in time, faster with crew at the engine station (server). {@code crew}: ticks more from a creature that crews it. */
    void mendKnocks(boolean engineRoom, boolean station, int crew) {
        if (knocks.isEmpty()) return;
        // A second passes; the station makes it four, an Engine room adds one more, and the two together five. A Coolant Tank adds another to the Engine room's.
        int step = crew + (station ? Combat.STATION_MENDS * 20 - 20 : 0) + (!engineRoom ? 0 : 20 * (AddOns.has(this, dev.primordia.core.voyage.ship.AddOn.COOLANT_TANK) ? dev.primordia.core.voyage.ship.RoomKind.COOLED_MENDS : dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM_MENDS) - 20);
        boolean changed = false;
        for (var list : knocks.values()) {
            if (step > 0) list.replaceAll(t -> t - step);
            changed |= list.removeIf(t -> t <= tickCount);
        }
        knocks.values().removeIf(java.util.List::isEmpty);
        if (changed) syncKnocks();
    }

    /** Someone aboard mended a system by hand: all the power knocked out of it is back (server). */
    void fix(PowerSystem sys) {
        if (knocks.remove(sys) != null) syncKnocks();
    }

    private void syncKnocks() {
        int packed = 0;
        for (var e : knocks.entrySet()) packed |= Math.min(7, e.getValue().size()) << 3 * e.getKey().ordinal();
        entityData.set(DATA_KNOCKED, packed);
    }

    /** Holds every knocked-out pip out for this many more ticks (server): an AI ship under fire doesn't mend. */
    void delayKnocks(int ticks) {
        for (var list : knocks.values()) list.replaceAll(t -> t + ticks);
    }

    /** Where in the world a system's first module is, for the ring aimed fire shows; empty if it has none. */
    public java.util.Optional<Vec3> systemAt(PowerSystem sys) {
        for (var placed : design.modules()) {
            if (!placed.variant().flatMap(PowerSystem::of).filter(sys::equals).isPresent()) continue;
            double[] m = ShipMesh.middle(design, placed);
            return java.util.Optional.of(position().add(new Vec3(m[0], m[1], m[2]).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD)));
        }
        return java.util.Optional.empty();
    }

    /** The system whose module is nearest a point in the world, of those that draw power; empty for a ship with none. */
    public java.util.Optional<PowerSystem> nearestSystem(Vec3 at) {
        PowerSystem best = null;
        double bestD = Double.MAX_VALUE;
        for (var placed : design.modules()) {
            var sys = placed.variant().flatMap(PowerSystem::of);
            if (sys.isEmpty()) continue;
            double[] m = ShipMesh.middle(design, placed);
            Vec3 w = position().add(new Vec3(m[0], m[1], m[2]).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD));
            double d = w.distanceToSqr(at);
            if (d < bestD) {
                bestD = d;
                best = sys.get();
            }
        }
        return java.util.Optional.ofNullable(best);
    }

    /** Shares the power out (server). A sharing this ship can't have changes nothing. */
    public void sharePower(PowerRules.Sharing s) {
        if (PowerRules.allowed(s, powerWanted(), powerMade())) entityData.set(DATA_POWER, s.pack());
    }

    /** Whether its captain holds Prime Specimen: hull x1.5 (server; the attribute syncs). */
    private boolean specimen;

    /** Its captain holds Prime Specimen, or no longer does: the whole hull follows, and what it has left stays. */
    public void specimen(boolean holds) {
        if (holds == specimen) return;
        specimen = holds;
        applyHull(false);
        if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
    }

    /** The hull its modules give, with Prime Specimen. */
    public float wholeHull() {
        return specimen ? stats.hull() * dev.primordia.core.voyage.StagePower.SPECIMEN_PERCENT / 100f : stats.hull();
    }

    private void applyHull(boolean fresh) {
        var hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(wholeHull());
        if (fresh) setHealth(wholeHull());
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
        return dev.primordia.core.voyage.SpecimenRules.itemSlots(stats.rows() * 9, stats.pens(), Specimens.used(this));
    }

    /** Moves the stacks aboard to the front, so the last slots are free for {@code slots} more of creature. */
    void packBay(int slots) {
        int keep = dev.primordia.core.voyage.SpecimenRules.itemSlots(stats.rows() * 9, stats.pens(), Specimens.used(this) + slots), free = 0;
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
        b.define(DATA_DESIGN, "");
        b.define(DATA_OWNER, java.util.Optional.empty());
        b.define(DATA_THRUST, 0f);
        b.define(DATA_ENERGY, 0);
        b.define(DATA_WARD, false);
        b.define(DATA_LOAD, 0);
        b.define(DATA_POWER, 0);
        b.define(DATA_SEATS, new CompoundTag());
        b.define(DATA_ABLE, new CompoundTag());
        b.define(DATA_WORK, "");
        b.define(DATA_DOCKED, 0);
        b.define(DATA_SLEEVE, 0f);
        b.define(DATA_CRIPPLED, false);
        b.define(DATA_AUTO, false);
        b.define(DATA_SHIELD, -1f);
        b.define(DATA_KNOCKED, 0);
        b.define(DATA_BOOST, 0);
        b.define(DATA_SPOOL, 0f);
        b.define(DATA_LANDED, false);
    }

    /** The design as this client was last told it. */
    @Nullable private String shownAs;

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_OWNER.equals(key) && level().isClientSide) owner = entityData.get(DATA_OWNER).orElse(null);
        // Told again with nothing new, as through an open door with any other change, it stays as it is, its ramp where it lies.
        if (DATA_DESIGN.equals(key) && level().isClientSide && !entityData.get(DATA_DESIGN).equals(shownAs)) {
            shownAs = entityData.get(DATA_DESIGN);
            ShipLayout.decode(entityData.get(DATA_DESIGN)).ifPresent(d -> {
                show(d);
                applyHull(false);
                wear.reshaped();
            });
        }
        if ((DATA_DESIGN.equals(key) || DATA_WORK.equals(key)) && level().isClientSide) readWork(entityData.get(DATA_WORK));
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return body == null ? EntityDimensions.scalable(3, 1.2f) : EntityDimensions.scalable(body.width(), body.high());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Design", design.encode());
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putInt("Generation", generation);
        tag.putInt("Power", ShipTools.sharing(this).pack());
        tag.putBoolean("Crippled", crippled());
        tag.putBoolean("MendPaid", paid);
        tag.putBoolean("Specimen", specimen);
        tag.putInt("BoostEnds", entityData.get(DATA_BOOST));
        if (beside != null) tag.putLong("Beside", beside.asLong());
        NonNullList<ItemStack> items = NonNullList.withSize(bay.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) items.set(i, bay.getItem(i));
        CompoundTag b = new CompoundTag();
        ContainerHelper.saveAllItems(b, items, registryAccess());
        tag.put("Bay", b);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        // A body from before modules has its hull's name too, and one from before the Ship Editor only that.
        setDesign(ShipLayout.decode(tag.getString("Design")).orElseGet(() -> ShipLayout.starter(Hull.byId(tag.getString("Hull")).orElse(Hull.DART))));
        applyHull(false);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        entityData.set(DATA_OWNER, java.util.Optional.ofNullable(owner));
        generation = tag.getInt("Generation");
        beside = tag.contains("Beside") ? net.minecraft.core.BlockPos.of(tag.getLong("Beside")) : null;
        PowerRules.Sharing.unpack(tag.getInt("Power")).ifPresent(this::sharePower);
        unsettled = true;
        entityData.set(DATA_CRIPPLED, tag.getBoolean("Crippled"));
        paid = tag.getBoolean("MendPaid");
        specimen = tag.getBoolean("Specimen");
        entityData.set(DATA_BOOST, tag.getInt("BoostEnds"));
        super.readAdditionalSaveData(tag);
        applyHull(false); // the saved maximum goes with the ship as it was: its modules decide
        NonNullList<ItemStack> items = NonNullList.withSize(bay.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag.getCompound("Bay"), items, registryAccess());
        for (int i = 0; i < items.size(); i++) bay.setItem(i, items.get(i));
    }

    // ---- docking ----------------------------------------------------------------------------------------------

    /** The entity id of the ship this one is docked to, or 0. A docked ship doesn't move. */
    public int docked() {
        return entityData.get(DATA_DOCKED);
    }

    public void setDocked(int other) {
        entityData.set(DATA_DOCKED, other);
        if (other == 0) entityData.set(DATA_SLEEVE, 0f);
    }

    /** The sleeve between its collar and a berth's doorway, straight out of the collar, in blocks. */
    public float sleeve() {
        return entityData.get(DATA_SLEEVE);
    }

    public void setSleeve(float blocks) {
        entityData.set(DATA_SLEEVE, blocks);
    }

    /** Whether the autopilot flies it. */
    public boolean auto() {
        return entityData.get(DATA_AUTO);
    }

    /** The autopilot takes it over from where it is and how fast it goes, or lets go of it (server). */
    void setAuto(boolean on) {
        if (on && !auto()) setDeltaMovement(flew);
        entityData.set(DATA_AUTO, on);
    }

    /** Whether someone may have the helm, wherever aboard they are (server). */
    boolean mayFly(ServerPlayer p) {
        return able(p) && mayHelm(p);
    }

    /** The autopilot let go: the pilot's own game flies on from how fast it went (client). */
    public void takeOver() {
        setDeltaMovement(getX() - xo, getY() - yo, getZ() - zo);
        throttle = helm.throttleStays() ? Math.max(0, Math.min(1, getDeltaMovement().length() / Math.max(0.01, fullSpeed(Deep.is(level()))))) : 0;
    }

    /** A docked ship is moved by the server alone, also for its pilot: it may be on its way in. So is one on autopilot. */
    @Override
    public boolean isControlledByLocalInstance() {
        if (auto()) return !level().isClientSide;
        return !(level().isClientSide && docked() != 0) && super.isControlledByLocalInstance();
    }

    /** Where another ship's collar joins it in the world: its own collar, or its bay door if it has none. */
    public java.util.Optional<Vec3[]> joint() {
        return collar().or(() -> opening(ModuleKind.BAY_DOOR));
    }

    /** Where its docking collar opens in the world, and a point farther out from it, if it has one. */
    public java.util.Optional<Vec3[]> collar() {
        return opening(ModuleKind.COLLAR);
    }

    private java.util.Optional<Vec3[]> opening(ModuleKind kind) {
        return ShipMesh.opening(design, kind).map(at -> java.util.Arrays.stream(at)
                .map(c -> position().add(new Vec3(c[0], c[1], c[2]).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD))).toArray(Vec3[]::new));
    }

    // ---- boarding ---------------------------------------------------------------------------------------------

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!isAlive()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        ServerPlayer sp = (ServerPlayer) player;
        if (work != null) {
            Notify.bar(sp, Notify.Tone.NOTE, "voyage.ship.being_built");
            return InteractionResult.CONSUME;
        }
        if (whistled(sp)) return InteractionResult.CONSUME;
        if (player.isSecondaryUseActive()) {
            if (Hangars.mayHold(sp, this)) Holds.open(sp, this, null);
            else if (Hangars.openFor(sp, this)) return InteractionResult.CONSUME;
            else Notify.bar(sp, Notify.Tone.NOTE, "voyage.ship.only_owner_bay");
            return InteractionResult.CONSUME;
        }
        board(sp);
        return InteractionResult.CONSUME;
    }

    /** A Bone Whistle used on the ship opens the box, to choose who comes along. */
    private boolean whistled(ServerPlayer p) {
        return !p.isSecondaryUseActive() && p.getMainHandItem().is(dev.primordia.neoforge.Primordia.BONE_WHISTLE.get()) && ShipBox.open(p, this);
    }

    /** Whether a player who clicked the ship here was looking at its bay door. */
    boolean onDoor(Player player, Vec3 clicked) {
        if (!isAlive() || work != null || player.isSecondaryUseActive() || owner() == null && !level().isClientSide || getClass() != ShipEntity.class) return false;
        Vec3 eye = player.getEyePosition().subtract(position()).yRot(getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
        Vec3 to = clicked.subtract(position()).yRot(getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
        return ShipBody.seen(design, eye.x, eye.y, eye.z, to.x, to.y, to.z).flatMap(ShipLayout.Placed::variant)
                .map(v -> v.kind() == dev.primordia.core.voyage.ship.ModuleKind.BAY_DOOR).orElse(false);
    }

    InteractionResult useDoor(Player player) {
        if (player instanceof ServerPlayer p && !whistled(p)) Interiors.door(p, this);
        return level().isClientSide ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
    }

    /** Takes a player aboard, or tells them why not. */
    void board(ServerPlayer p) {
        Voyage.boardRefusal(p, this).ifPresentOrElse(key -> Notify.bar(p, Notify.Tone.DANGER, key), () -> {
            p.startRiding(this);
            if (p.getUUID().equals(owner) && !Voyage.mayPilot(p)) Notify.bar(p, Notify.Tone.NEWS, "voyage.ship.cannot_pilot_yet");
        });
    }

    /** Nothing harms a crippled ship, nor one in the dry dock, short of what harms everything. */
    @Override
    public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) {
        return super.isInvulnerableTo(source) || crippled() || !level().isClientSide && dev.primordia.neoforge.voyage.space.Warps.inTrip(getUUID()) || work != null && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return work == null && getPassengers().size() + guests < stats.seats();
    }

    /** The pilot: whoever has the seat at the helm and is allowed to fly. Anyone else aboard only rides. */
    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        for (Entity e : getPassengers())
            if (e instanceof Player p && seatOf(p) == 0 && able(p)) return p;
        return null;
    }

    /**
     * Whether a rider may fly, and use what is on the ship. The server knows, and writes it on the ship: a client that
     * worked it out for itself once kept the pilot from steering, or steered a ship the server gave no pilot.
     */
    public boolean able(Player p) {
        return p instanceof ServerPlayer sp ? Voyage.mayPilot(sp) : toldAble(p);
    }

    /** What clients were told of a rider ({@link #able}). */
    public boolean toldAble(Player p) {
        return entityData.get(DATA_ABLE).contains(p.getStringUUID());
    }

    private void tellAble() {
        CompoundTag able = new CompoundTag();
        for (Entity e : getPassengers()) if (e instanceof ServerPlayer p && Voyage.mayPilot(p)) able.putBoolean(p.getStringUUID(), true);
        entityData.set(DATA_ABLE, able);
    }

    /** The seat someone was given or went to; 0, at the front, is the helm. */
    public int seatOf(Entity passenger) {
        CompoundTag seats = entityData.get(DATA_SEATS);
        String id = passenger.getStringUUID();
        return seats.contains(id) ? seats.getInt(id) : passenger.getUUID().equals(owner) ? 0 : Math.min(1, stats.seats() - 1);
    }

    /** Whether someone may have the seat at the helm: the owner, and who the owner lets fly it (server). */
    private boolean mayHelm(Entity e) {
        return e.getUUID().equals(owner) || e instanceof ServerPlayer p && Voyage.mayPilot(p) && Hangars.mayFly(p, this);
    }

    /**
     * Someone who may fly it is in a seat or inside, so it stays in the air where they left the helm (server). With only
     * guests aboard it comes down, so that nobody is left up there with no way to land.
     */
    private boolean held;

    private boolean flierAboard() {
        for (net.minecraft.world.entity.player.Player p : level().getServer().getPlayerList().getPlayers())
            if ((p.getVehicle() == this || Interiors.within(p, this)) && able(p) && mayHelm(p)) return true;
        return false;
    }

    /** The engine station's seat, the last, or -1 on a ship without one. */
    public int stationSeat() {
        return stats.seats() > 1 && !design.of(ModuleKind.STATION).isEmpty() ? stats.seats() - 1 : -1;
    }

    /** Whether whoever sits in this seat works a system: within the cockpit's stations ({@link ShipStats#works}). */
    public boolean works(int seat) {
        return stats.works(seat, stationSeat());
    }

    /** Whether someone aboard may share out the power: the pilot, and whoever sits at the engine station. */
    public boolean engineer(Entity passenger) {
        return passenger.getVehicle() == this && (passenger == getControllingPassenger() || seatOf(passenger) == stationSeat() && works(stationSeat()));
    }

    private boolean free(int seat, Entity but) {
        for (Entity e : getPassengers()) if (e != but && seatOf(e) == seat) return false;
        return true;
    }

    private void seat(Entity e, int seat) {
        CompoundTag seats = entityData.get(DATA_SEATS).copy();
        if (seat < 0) seats.remove(e.getStringUUID());
        else seats.putInt(e.getStringUUID(), seat);
        entityData.set(DATA_SEATS, seats);
    }

    /** Puts a rider in a seat if it is free and theirs to take (server). */
    public boolean takeSeat(Entity e, int seat) {
        if (e.getVehicle() != this || seat < 0 || seat == 0 && !mayHelm(e) || seat >= stats.seats() || !free(seat, e)) return false;
        seat(e, seat);
        return true;
    }

    /** Moves a rider to the next free seat after theirs, round to the first (server). False if there is none, or they have the helm. */
    public boolean nextSeat(Entity e) {
        int n = stats.seats(), from = seatOf(e);
        if (from == 0) return false;
        for (int i = 1; i < n; i++) if (takeSeat(e, (from + i) % n)) return true;
        return false;
    }

    /** Gives a rider the seat they had in the ship's last body; whoever sat down there first changes with them (server). */
    void putBack(Entity e, int seat) {
        if (e.getVehicle() != this || seat < 0 || seat >= stats.seats()) return;
        int now = seatOf(e);
        for (Entity other : getPassengers()) if (other != e && seatOf(other) == seat) seat(other, now);
        seat(e, seat);
    }

    /** The first free seat for someone who comes aboard: the helm if they may have it, the engine station only when it is the last one left. */
    private void giveSeat(Entity e) {
        for (int seat = 0; seat < stats.seats(); seat++) if (takeSeat(e, seat)) return;
        seat(e, stats.seats() - 1);
    }

    /** After a refit, or a change of who may fly: everyone gets a seat again, whoever has the helm first. */
    void reseat() {
        List<Entity> riders = new java.util.ArrayList<>(getPassengers());
        riders.sort(java.util.Comparator.comparingInt(this::seatOf));
        CompoundTag none = new CompoundTag();
        for (Entity e : riders) none.putInt(e.getStringUUID(), -1);
        entityData.set(DATA_SEATS, none);
        for (Entity e : riders) giveSeat(e);
    }

    @Override
    protected void addPassenger(Entity e) {
        super.addPassenger(e);
        if (level().isClientSide) return;
        giveSeat(e);
        tellAble();
    }

    @Override
    protected void removePassenger(Entity e) {
        super.removePassenger(e);
        if (level().isClientSide) return;
        seat(e, -1);
        Marks.left(e);
        tellAble();
    }

    /** Whoever rides a ship stays in their seat under water, and breathes there (see {@link Voyage}). */
    @Override
    public boolean canBeRiddenUnderFluidType(net.neoforged.neoforge.fluids.FluidType type, Entity rider) {
        return true;
    }

    /** Ground this far under a ship is near enough to get off by letting go of the seat. */
    private static final int LET_GO = 3;

    /** Whether someone who lets go of their seat here would be on the ground, and not fall. */
    private boolean letsOff(Player p) {
        return onGround() || work() != null || p.getAbilities().mayfly || p.isSpectator() || !isAlive() || isRemoved() || !Deep.is(level()) && beside(p, LET_GO) != null;
    }

    /** In flight, letting go of the seat takes a rider inside the ship and never out of it (server, before the game gets them off). */
    private void holdRiders() {
        for (Entity e : List.copyOf(getPassengers())) if (e instanceof ServerPlayer p && p.isShiftKeyDown() && !letsOff(p)) {
            p.setShiftKeyDown(false);
            if (design.of(ModuleKind.BAY_DOOR).isEmpty()) dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.NOTE, "voyage.ship.land_first");
            else Interiors.door(p, this);
        }
    }

    /** Whoever walks on the hull isn't flying, whatever the server makes of the air under them. */
    private void holdWalkers() {
        for (Player p : level().players()) if (p instanceof ServerPlayer sp && sp.getVehicle() == null && onHull(sp)) {
            sp.connection.aboveGroundTickCount = 0;
            if (sp.fallDistance < 4) sp.resetFallDistance(); // a jump on a ship that climbs or sinks is still only a jump
        }
    }

    /** It shoves nobody aside: its hull is solid to those on foot. */
    @Override
    protected void pushEntities() {}

    /** Whether someone is on the hull or just over it. */
    private boolean onHull(Player p) {
        if (!steps().isEmpty() && dev.primordia.core.voyage.ship.HullWalk.over(steps(), rig(p.position()))) return true;
        double wide = Math.max(model.frame().hl(), model.frame().hw()) + 2, high = model.frame().high() + 4;
        return Math.abs(p.getX() - getX()) < wide && Math.abs(p.getZ() - getZ()) < wide && p.getY() > getY() - 2 && p.getY() < getY() + high;
    }

    /** A ship that leaves this world from the air sets down softly whoever walked on it. */
    @Override
    public void remove(RemovalReason why) {
        if (!level().isClientSide && !onGround() && !Deep.is(level())) for (Player p : level().players()) if (p.getVehicle() == null && onHull(p) && !p.onGround())
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 1200, 0, false, false));
        super.remove(why);
    }

    /** Off a ship that stands on the ground, you step out beside it; the ship may be five blocks high. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity e) {
        // Also off one that hovers just over the ground: whoever may let go there (letsOff) steps down to it.
        Vec3 stand = Deep.is(level()) ? null : beside(e, LET_GO);
        if (stand == null) stand = onTop(e);
        return stand != null ? stand : super.getDismountLocationForPassenger(e);
    }

    /** On the ship's highest deck with room over it, or null. The game's own place, over the seat, is in the middle of a big ship. */
    @Nullable
    private Vec3 onTop(LivingEntity e) {
        if (!firm()) return null;
        return hull().stream().sorted(java.util.Comparator.comparingDouble(b -> -b[4]))
                .map(b -> position().add(new Vec3((b[0] + b[3]) / 2, b[4] + 0.01, (b[2] + b[5]) / 2).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD)))
                .filter(at -> !shut(e, at) && level().noBlockCollision(e, e.getDimensions(Pose.STANDING).makeBoundingBox(at))).findFirst().orElse(null);
    }

    /** Whether someone with their feet here is in the ship's solid parts, or walled in between them. */
    private boolean shut(LivingEntity e, Vec3 feet) {
        Vec3 at = feet.subtract(position()).yRot(getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
        return firm() && dev.primordia.core.voyage.ship.HullWalk.shut(hull(), new double[]{at.x, at.y, at.z}, e.getBbHeight());
    }

    /** Who was walled in by the hull when last looked. */
    private final java.util.Set<UUID> walledIn = new java.util.HashSet<>();

    /**
     * Brings out whoever is walled in by the hull, as when they got off into the middle of it or it came down round them: on
     * the second look, a second apart, so that nobody is moved for a step the server saw late.
     */
    private void freeWalledIn() {
        java.util.Set<UUID> now = new java.util.HashSet<>();
        if (firm() && getDeltaMovement().lengthSqr() < 0.25) for (Player p : List.copyOf(level().players())) {
            if (!(p instanceof ServerPlayer sp) || !p.isAlive() || p.isPassenger() || p.isSpectator() || p.isSleeping() || Walks.walking(p) || !onHull(p) || !shut(p, p.position())) continue;
            if (!walledIn.contains(p.getUUID())) {
                now.add(p.getUUID());
                continue;
            }
            Vec3 to = getDismountLocationForPassenger(p);
            sp.teleportTo(to.x, to.y, to.z);
            sp.resetFallDistance();
        }
        walledIn.clear();
        walledIn.addAll(now);
    }

    public void forTestsFreeWalledIn() {
        freeWalledIn();
    }

    /** Where someone can stand on one of the ship's sides, or null. */
    @Nullable
    private Vec3 beside(LivingEntity e, int down) {
        for (int turn : new int[]{90, -90, 180, 0}) {
            double out = (turn % 180 == 0 ? model.frame().hl() : model.frame().hw()) + 0.8;
            Vec3 stand = stand(e, position().add(new Vec3(0, 0, out).yRot(-(getYRot() + turn) * net.minecraft.util.Mth.DEG_TO_RAD)), down);
            if (stand != null) return stand;
        }
        // The middle of every side is blocked: anywhere along them, and a little farther out.
        for (double more : new double[]{0.8, 3}) for (int turn : new int[]{90, -90, 180, 0}) {
            boolean end = turn % 180 == 0;
            double out = (end ? model.frame().hl() : model.frame().hw()) + more, side = end ? model.frame().hw() : model.frame().hl();
            for (double along = 2; along <= side; along += 2) for (int way = -1; way <= 1; way += 2) {
                Vec3 stand = stand(e, position().add(new Vec3(along * way, 0, out).yRot(-(getYRot() + turn) * net.minecraft.util.Mth.DEG_TO_RAD)), down);
                if (stand != null) return stand;
            }
        }
        return null;
    }

    /** Where someone can stand at this place beside the ship, on ground at most this far under it, or null. */
    @Nullable
    private Vec3 stand(LivingEntity e, Vec3 at, int down) {
        for (int dy = 1; dy >= -down; dy--) {
            net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(at.x, getY() + dy, at.z);
            double floor = level().getBlockFloorHeight(pos);
            if (!net.minecraft.world.entity.vehicle.DismountHelper.isBlockFloorValid(floor)) continue;
            Vec3 stand = new Vec3(at.x, pos.getY() + floor, at.z);
            if (shut(e, stand)) continue;
            for (Pose pose : e.getDismountPoses())
                if (net.minecraft.world.entity.vehicle.DismountHelper.canDismountTo(level(), stand, e, pose)) {
                    e.setPose(pose);
                    return stand;
                }
        }
        return null;
    }

    /** Ground this far under a ship that hovers is near enough to step down to. */
    private static final int STEP_DOWN = 6;

    /**
     * Where someone who comes out by the bay door goes: onto the ground, also from a ship that hovers low, or out to float by a
     * ship that hangs still between the stars. Empty when it is high up or someone is flying it: then the door stays shut.
     */
    java.util.Optional<Vec3> out(LivingEntity e) {
        if (onGround() || work() != null) return java.util.Optional.of(step(e));
        if (getControllingPassenger() != null) return java.util.Optional.empty();
        java.util.Optional<Vec3[]> door = opening(ModuleKind.BAY_DOOR);
        if (Deep.is(level())) return java.util.Optional.of(door.map(d -> d[0].add(d[1].subtract(d[0]).normalize().scale(1.5))).orElseGet(() -> getDismountLocationForPassenger(e)));
        if (door.isPresent()) {
            Vec3 at = stand(e, door.get()[0].add(door.get()[1].subtract(door.get()[0]).normalize().scale(0.9)), STEP_DOWN);
            if (at != null) return java.util.Optional.of(at);
        }
        return java.util.Optional.ofNullable(beside(e, STEP_DOWN));
    }

    /** Where someone who comes out by the bay door of a ship on the ground stands: before it, or beside the ship if that is blocked. */
    Vec3 step(LivingEntity e) {
        Vec3 before = opening(ModuleKind.BAY_DOOR).map(d -> stand(e, d[0].add(d[1].subtract(d[0]).normalize().scale(0.9)), 3)).orElse(null);
        return before != null ? before : getDismountLocationForPassenger(e);
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dims, float scale) {
        double[][] seats = model.seats();
        double[] s = seats[Math.min(seatOf(passenger), seats.length - 1)];
        return new Vec3(s[0], s[1], s[2]).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
    }

    private float lastYaw;

    /** Where a tool on the belt works from, in the world: its mount, or under the middle of a ship without one. */
    public Vec3 muzzle(dev.primordia.core.voyage.ShipPart tool) {
        return muzzles(tool).get(0);
    }

    /** As above for each gun of a pair. */
    public java.util.List<Vec3> muzzles(dev.primordia.core.voyage.ShipPart tool) {
        return ShipMesh.muzzles(design, tool).stream().map(at -> position().add(new Vec3(at[0], at[1], at[2]).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD))).toList();
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        super.positionRider(passenger, move);
        float turned = getYRot() - lastYaw;
        if (passenger instanceof LivingEntity body) body.setYBodyRot(getYRot());
        if (passenger instanceof Player) {
            // The pilot's own view goes with the nose, or ahead of it. Everyone else's is theirs: a turn never drags it.
            if (!level().isClientSide || !isControlledByLocalInstance() || passenger != getControllingPassenger()) return;
            turned = helm.byView() && !helm.looking() ? 0 : turned;
        }
        if (turned != 0) {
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
        slide = 0;
        // The pilot's own game turns the ship and tells the server, as it does where the ship goes.
        if (!level().isClientSide) return;
        if (tickCount - flownAt > 5) throttle = turning = aim = aiming = 0;
        flownAt = tickCount;
        if (docked() != 0 || auto()) {
            throttle = turning = 0;
            return;
        }
        push(in.z);
        FlightRules.Craft craft = craft();
        double cap = turnCap() * FlightRules.turning(getDeltaMovement().length() / craft.top()), swing = craft.swing();
        if (!helm.byView() || helm.looking()) turning = SteerRules.keys(turning, -in.x, cap, swing);
        else {
            // On the ground they look round freely until they take off.
            boolean stands = onGround() && throttle <= 0 && !climbKey.getAsBoolean();
            turning = stands ? SteerRules.keys(turning, -in.x, cap, swing) : SteerRules.turn(turning, p.getYRot() - getYRot(), cap, swing);
            if (!stands) slide = Math.max(-1, Math.min(1, -in.x));
        }
        aiming = SteerRules.turn(aiming, helm.pitch(p) - aim, cap, swing);
        aim += aiming;
        float yaw = getYRot() + (float) turning;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        p.setYBodyRot(yaw);
    }

    /** Moves the throttle for a tick of the pilot's key, forward or back. */
    private void push(double key) {
        if (!helm.throttleStays()) {
            throttle = key > 0 ? key : key * -FlightRules.REVERSE;
            return;
        }
        if (key == 0) notch = false;
        if (notch) return;
        double was = throttle;
        throttle = FlightRules.throttle(throttle, key);
        notch = was != 0 && throttle == 0;
    }

    /** The pilot's throttle, -0.3 to 1. Only their own game knows it. */
    public double throttle() {
        return throttle;
    }

    /** Lets the throttle go to nothing: the ship stops by itself. */
    public void cut() {
        throttle = 0;
    }

    private FlightRules.Craft craft() {
        boolean deep = Deep.is(level());
        return FlightRules.craft(stats, fullSpeed(deep), !deep);
    }

    /** Whether it boosts now. */
    public boolean boosting() {
        return level().getGameTime() < entityData.get(DATA_BOOST);
    }

    /** How far it is on its way to the next boost, 0 to 1. */
    public double boostReady() {
        int ends = entityData.get(DATA_BOOST);
        return ends == 0 ? 1 : Math.max(0, Math.min(1, (level().getGameTime() - ends) / (double) FlightRules.BOOST_WAIT));
    }

    /** How long its boost lasts, in ticks. */
    public int boostTicks() {
        return design.modules().stream().anyMatch(m -> dev.primordia.core.voyage.ship.Modules.base(m.id()).equals(dev.primordia.core.voyage.ShipPart.AFTERBURNER.id)) ? FlightRules.BOOST_LONG : FlightRules.BOOST;
    }

    /** The pilot asks for a boost (server). Returns whether there is one. */
    public boolean boost(ServerPlayer p) {
        if (getControllingPassenger() != p || docked() != 0 || auto() || onGround() || boostReady() < 1) return false;
        if (crippled()) {
            dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.DANGER, "voyage.ship.crippled_boost");
            return false;
        }
        int left = ShipTools.energy(this);
        if (left < FlightRules.BOOST_COST) {
            dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.DANGER, "voyage.ship.no_boost");
            return false;
        }
        ShipTools.setEnergy(this, left - FlightRules.BOOST_COST);
        entityData.set(DATA_BOOST, (int) level().getGameTime() + boostTicks());
        return true;
    }

    /** The most it turns in a tick, in degrees, with the power the engines have now. */
    private double turnCap() {
        return stats.turn() * powered().speed() / 20 * (crippled() ? dev.primordia.core.voyage.ShipRules.CRIPPLED_TURN : 1) * dev.primordia.core.craft.CraftRules.turn(pilotFit());
    }

    /** How whoever flies it sits in its cockpit, as a share of their size: 1 with nobody at the helm. */
    public double pilotFit() {
        return getControllingPassenger() instanceof Player p ? dev.primordia.core.craft.CraftRules.inCockpit(dev.primordia.neoforge.form.Movement.drawnHeight(p), holds) : 1;
    }

    /** How much room is under its glass, beside a plain cockpit's. */
    public double glass() {
        return glass;
    }

    /** What the body at the helm can do, or empty with nobody there. */
    public java.util.Optional<dev.primordia.core.craft.Rider> pilotBody() {
        return java.util.Optional.ofNullable(getControllingPassenger()).map(dev.primordia.neoforge.civ.vehicle.Riders::of);
    }

    /** Whoever watches the map: who sits at the engine station, and the pilot who has a hand to spare for it, or no one else to do it. */
    public java.util.List<dev.primordia.core.craft.Rider> watchers() {
        java.util.List<dev.primordia.core.craft.Rider> out = new java.util.ArrayList<>();
        if (works(stationSeat())) for (Entity e : getPassengers()) if (e != getControllingPassenger() && seatOf(e) == stationSeat()) out.add(dev.primordia.neoforge.civ.vehicle.Riders.of(e));
        pilotBody().filter(r -> out.isEmpty() || r.jobs() > 1).ifPresent(out::add);
        return out;
    }

    /** How far they see, as a share of the plain reach. */
    public double sight() {
        return watchers().stream().mapToDouble(r -> dev.primordia.core.craft.CraftRules.sight(r.perception())).max().orElse(1);
    }

    /** The pilot's game says where the ship points; the server holds that to what the ship can do. */
    private void holdTurn() {
        double cap = turnCap();
        if (auto() || !(getControllingPassenger() instanceof ServerPlayer p)) {
            heading = Double.NaN;
            return;
        }
        if (Double.isNaN(heading)) {
            heading = getYRot();
            mayTurn = SteerRules.refill(cap * 1000, cap);
            return;
        }
        mayTurn = SteerRules.refill(mayTurn, cap);
        double asked = SteerRules.wrap(getYRot() - heading), got = SteerRules.allow(asked, mayTurn);
        mayTurn -= Math.abs(got);
        heading += got;
        if (Math.abs(asked - got) < 1e-3) return;
        setYRot((float) heading);
        yBodyRot = yHeadRot = getYRot();
        p.connection.send(new net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket(this));
    }

    /** Where the game itself puts it, it may point any way. */
    @Override
    public void moveTo(double x, double y, double z, float yaw, float pitch) {
        super.moveTo(x, y, z, yaw, pitch);
        heading = Double.NaN;
        lastAt = null;
        fell = 0;
    }

    /** How far the pilot's messages may take it between two ticks: a little more than it can fly, saved up for up to two seconds. */
    public double reach() {
        return mayGo;
    }

    /**
     * The pilot's game moved it this far (server, from their message). Returns false when that is further than it can fly, even
     * with what it saved: the move is refused and the ship stays where it was. What the game moves itself is never charged.
     */
    public boolean spend(double went) {
        if (docked() != 0 || auto()) return false; // only the game moves a docked ship, or one on autopilot
        if (went > mayGo + 0.05) return false;
        mayGo -= went;
        return true;
    }

    /** Measures how fast it goes, and gives back a tick of what it may fly (server). A flown ship is moved by its pilot's messages. */
    private void measure() {
        double full = fullSpeed(Deep.is(level())), top = level().getGameTime() < entityData.get(DATA_BOOST) + 20 ? full * FlightRules.BOOST_TOP : full;
        if (lastAt == null) {
            // Just placed, carried or moved by the game: it starts with the whole of what it may save up.
            lastAt = position();
            flew = Vec3.ZERO;
            mayGo = FlightRules.refill(top * 1000, top);
            return;
        }
        double went = position().distanceTo(lastAt);
        flew = flew.lerp(position().subtract(lastAt), 0.3);
        lastAt = position();
        pace += (went - pace) * 0.3;
        // It is a moment before the last of a boost has worn off.
        mayGo = FlightRules.refill(mayGo, top);
    }

    // ---- on the screens of those who don't fly it --------------------------------------------------------------

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        if (!level().isClientSide) super.lerpTo(x, y, z, yaw, pitch, steps);
        else glide.to(new double[]{getX(), getY(), getZ(), getYRot()}, x, y, z, yaw);
    }

    @Override
    public double lerpTargetX() {
        return glide.on() ? glide.goal(0) : super.lerpTargetX();
    }

    @Override
    public double lerpTargetY() {
        return glide.on() ? glide.goal(1) : super.lerpTargetY();
    }

    @Override
    public double lerpTargetZ() {
        return glide.on() ? glide.goal(2) : super.lerpTargetZ();
    }

    @Override
    public float lerpTargetYRot() {
        return glide.on() ? (float) glide.goal(3) : super.lerpTargetYRot();
    }

    /** The pilot's own game knows how fast it goes. The server's word, sent with a hit, would stop it dead in the air. */
    @Override
    public void lerpMotion(double x, double y, double z) {
        if (!isControlledByLocalInstance()) super.lerpMotion(x, y, z);
    }

    private void glide() {
        if (isControlledByLocalInstance()) {
            glide.letGo();
            return;
        }
        if (!glide.on()) return;
        double[] to = glide.step();
        setPos(to[0], to[1], to[2]);
        // The heading keeps counting past 360, so that nothing between two ticks goes the long way round.
        setYRot((float) (getYRot() + SteerRules.wrap(to[3] - getYRot())));
        yBodyRot = yHeadRot = getYRot();
    }

    @Override
    protected float getRiddenSpeed(Player p) {
        return 0;
    }

    @Override
    public boolean isNoGravity() {
        return true;
    }

    /** Full speed in blocks a tick, with the power the engines have now. */
    public double fullSpeed(boolean deep) {
        return (deep ? dev.primordia.core.galaxy.DeepRules.perTick(stats.speed()) : stats.perTick()) * (crippled() ? Math.min(1, powered().speed()) * dev.primordia.core.voyage.ShipRules.CRIPPLED_SPEED : powered().speed());
    }

    /** How far a ship is lifted at most to get it out of blocks. */
    public static final int LIFT = 24;
    /** How far from its pad a ship is set down at most where there is no room on it. */
    private static final int BESIDE = 24;

    /** The pad it was called to and had no room on, so it stands near by; it counts as on that pad until it flies again. */
    @Nullable private net.minecraft.core.BlockPos beside;

    @Nullable
    public net.minecraft.core.BlockPos beside() {
        return beside;
    }

    /** Whether it stands beside this pad and there is room on the pad now. */
    boolean besideButFits(net.minecraft.core.BlockPos pad) {
        return pad.equals(beside) && level().noBlockCollision(this, getDimensions(getPose()).makeBoundingBox(Vec3.atBottomCenterOf(pad.above())).deflate(1e-3));
    }

    /**
     * Sets a ship down that was called to a pad. Where something stands on the pad it goes to the nearest open ground instead,
     * and its owner hears where: nothing of theirs is ever broken for it, and it is never left up on a roof if there is ground.
     */
    void settleAt(net.minecraft.core.BlockPos pad) {
        beside = null;
        unsettled = false;
        if (level().noBlockCollision(this, getBoundingBox().deflate(1e-3))) return;
        Vec3 at = openGround(pad);
        if (at == null) {
            settle();
            return;
        }
        teleportTo(at.x, at.y, at.z);
        setDeltaMovement(Vec3.ZERO);
        beside = pad.immutable();
        if (owner != null && level().getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer p) {
            Direction way = Direction.getNearest(at.x - pad.getX() - 0.5, 0, at.z - pad.getZ() - 0.5);
            Notify.chat(p, Notify.Tone.NEWS, "voyage.ship.beside", design.name(), (int) Math.round(Math.hypot(at.x - pad.getX() - 0.5, at.z - pad.getZ() - 0.5)),
                    Notify.text("voyage.way." + way.getName()));
        }
    }

    /** The nearest place round a pad where it can stand on the ground, on nobody else's land, or null. */
    @Nullable
    private Vec3 openGround(net.minecraft.core.BlockPos pad) {
        var here = claim(pad);
        int half = (int) Math.ceil(getBbWidth() / 2);
        List<net.minecraft.core.BlockPos> near = new java.util.ArrayList<>();
        for (int x = -BESIDE; x <= BESIDE; x++) for (int z = -BESIDE; z <= BESIDE; z++) near.add(pad.offset(x, 0, z));
        near.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(pad)));
        for (net.minecraft.core.BlockPos b : near) {
            if (!level().hasChunksAt(b.offset(-half, 0, -half), b.offset(half, 0, half))) continue;
            int top = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, b.getX(), b.getZ());
            if (Math.abs(top - pad.getY()) > LIFT || !level().getFluidState(new net.minecraft.core.BlockPos(b.getX(), top - 1, b.getZ())).isEmpty()) continue;
            var floor = new net.minecraft.core.BlockPos(b.getX(), top - 1, b.getZ());
            var shape = level().getBlockState(floor).getCollisionShape(level(), floor);
            Vec3 at = new Vec3(b.getX() + 0.5, shape.isEmpty() ? top : top - 1 + shape.max(Direction.Axis.Y), b.getZ() + 0.5);
            if (!level().noBlockCollision(this, getDimensions(getPose()).makeBoundingBox(at).deflate(1e-3))) continue;
            // It has to look like ground, not the top of a tree or a post.
            int level = 0, leaves = 0;
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                net.minecraft.core.BlockPos under = new net.minecraft.core.BlockPos(b.getX() + x * half, top - 1, b.getZ() + z * half);
                int high = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, under.getX(), under.getZ());
                if (top - high <= 2) level++;
                if (level().getBlockState(under.atY(high - 1)).is(net.minecraft.tags.BlockTags.LEAVES)) leaves++;
            }
            if (level < 7 || leaves > 0) continue;
            var land = claim(b);
            if (land.isPresent() && !land.equals(here)) continue;
            return at;
        }
        return null;
    }

    /**
     * A ship that has come to stand in blocks where it is (refitted into something bigger, or loaded from before ships were full
     * size) goes straight up to the first free place, and its owner hears of it. Where there is none it stays: it can still be
     * flown out. Whether it moved.
     */
    public boolean settle() {
        unsettled = false;
        AABB box = getBoundingBox();
        if (level().noBlockCollision(this, box.deflate(1e-3))) return false;
        box = box.move(0, Math.floor(getY()) - getY(), 0); // it is set down on a whole block, so that is where room is looked for
        for (int up = 1; up <= LIFT; up++) {
            if (!level().noBlockCollision(this, box.move(0, up, 0))) continue;
            teleportTo(getX(), Math.floor(getY()) + up, getZ());
            setDeltaMovement(Vec3.ZERO);
            int wide = (int) Math.ceil(getBbWidth());
            if (owner != null && level().getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer p)
                Notify.chat(p, Notify.Tone.NEWS, "voyage.ship.lifted", design.name(), up, wide, wide);
            return true;
        }
        return false;
    }

    /** Whose land this is, if it is anyone's (server). */
    private java.util.Optional<UUID> claim(net.minecraft.core.BlockPos at) {
        return dev.primordia.neoforge.claim.Claims.ownerAt(level().getServer(), level().dimension(), at).map(c -> c.id());
    }

    @Override
    public void travel(Vec3 input) {
        if (!isControlledByLocalInstance() || !isAlive()) return;
        if (docked() != 0) {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        Vec3 v = getDeltaMovement();
        double[] now = {v.x, v.y, v.z};
        boolean deep = Deep.is(level());
        double[] next = auto() && !level().isClientSide ? Autopilot.fly(this, now, craft(), turnCap()) : null;
        if (next != null) {
            // It flies itself.
        } else if (getControllingPassenger() instanceof Player p) {
            boolean climb = level().isClientSide && climbKey.getAsBoolean();
            double lift = (climb ? 1 : 0) - (level().isClientSide && sinkKey.getAsBoolean() ? 1 : 0);
            if (onGround() && throttle > 0.05) lift = 1; // off the ground first
            next = FlightRules.fly(now, new FlightRules.Stick(throttle, slide, lift, getYRot(), aim), craft(), boosting());
            over = deep ? FlightRules.LOW : overGround();
            // Coming down by its jets it slows for the ground. A dive under power is the pilot's own.
            if (over < FlightRules.LOW && throttle <= 0.4 && !boosting()) next[1] = Math.max(next[1], -FlightRules.sink(over));
            // Holding climb above the clouds asks for the chart again (it opens by itself once a climb). Ships that fly in space have a key for it.
            if (climb && !Deep.on() && getY() >= dev.primordia.core.voyage.PlanetRules.CHART_ALTITUDE && tickCount >= askAgain
                    && noScreen.getAsBoolean()) {
                askAgain = tickCount + 60;
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new VoyagePayloads.AskChart(0));
            }
        } else if (deep || held && !onGround()) {
            next = new double[]{v.x * 0.9, v.y * 0.9, v.z * 0.9}; // it waits where it was left
        } else {
            // Nobody aboard who could fly it: drift to a stop and settle to the ground.
            next = new double[]{v.x * 0.9, Math.max(v.y - 0.02, -VoyageRules.SETTLE), v.z * 0.9};
        }
        // A ship that stands keeps its weight on the ground: with no step down at all the game takes it for one in the air.
        if (!deep && onGround() && next[1] <= 0) next[1] = Math.min(next[1], -0.02);
        if (!deep && getY() >= Deep.ceiling(level()) && next[1] > 0) next[1] = 0;
        // A planet's charted area has a soft edge: past it the ship is turned gently back.
        var planet = Planets.at(level());
        if (planet.isPresent() && dev.primordia.core.voyage.PlanetRules.pastEdge(planet.get(), getX(), getZ())) {
            double[] push = dev.primordia.core.voyage.PlanetRules.turnBack(planet.get(), getX(), getZ());
            next[0] = next[0] * 0.8 + push[0];
            next[2] = next[2] * 0.8 + push[1];
        }
        if (deep) next = Deep.steer(level(), position(), next, dev.primordia.core.galaxy.DeepRules.gap(body.width()));
        setDeltaMovement(next[0], next[1], next[2]);
        move(MoverType.SELF, getDeltaMovement());
        // What it ran into takes that way out of its speed, and scrubs a little off the rest: it slides along and never springs back.
        if (horizontalCollision) setDeltaMovement(getDeltaMovement().scale(0.85));
        if (verticalCollision) setDeltaMovement(getDeltaMovement().multiply(1, 0, 1));
        resetFallDistance();
    }

    /** How far down the ground is under its middle, up to {@link FlightRules#LOW} blocks. */
    private double overGround() {
        if (onGround()) return 0;
        var hit = level().clip(new net.minecraft.world.level.ClipContext(position().add(0, 0.5, 0), position().add(0, -FlightRules.LOW, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.ANY, this));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? FlightRules.LOW : Math.max(0, getY() - hit.getLocation().y);
    }

    /** Whether it stood on the ground a tick ago, and how fast it came down since then (server). */
    private boolean stood = true;
    private double fell;

    /** A pilot who comes down too hard pays a little of the hull for it, and never the last tenth. */
    private void touchDown() {
        double down = lastAt == null ? 0 : lastAt.y - getY();
        // Messages that came late and all at once move it further in one tick than it flew: no landing is judged from them.
        boolean bunched = lastAt != null && position().distanceTo(lastAt) > fullSpeed(Deep.is(level())) * FlightRules.BOOST_TOP * 1.1 + 0.05;
        if (bunched) down = Math.min(down, fell);
        double cost = onGround() && !stood && getControllingPassenger() instanceof ServerPlayer ? FlightRules.rough(Math.max(fell, down)) : 0;
        stood = onGround();
        fell = down;
        float left = (float) Math.max(getMaxHealth() * 0.1, getHealth() - cost * getMaxHealth());
        if (cost <= 0 || left >= getHealth()) return;
        setHealth(left);
        level().playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.IRON_GOLEM_DAMAGE, net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 0.6f);
        if (getControllingPassenger() instanceof ServerPlayer p) dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.DANGER, "voyage.ship.rough");
    }

    @Override
    public void tick() {
        lastYaw = getYRot();
        super.tick();
        if (level().isClientSide) glide();
        for (ShipHitBox b : boxes) b.follow();
        moveRamp();
        if (level().isClientSide) {
            moveGear();
            tip();
            animate();
            wear.tick(getUUID().getLeastSignificantBits(), Math.max(0, Math.min(1, getHealth() / getMaxHealth())), shieldMax() <= 0 ? 0 : shieldPool() / shieldMax(),
                    dev.primordia.core.voyage.ship.HullWear.most(model.frame()), () -> dev.primordia.core.voyage.ship.HullWear.quads(model));
            return;
        }
        if (unsettled) settle();
        holdRiders();
        holdWalkers();
        if (tickCount % 20 == 0) freeWalledIn();
        holdTurn();
        if (getControllingPassenger() != null) {
            held = true;
            if (!onGround()) beside = null;
        }
        else if (tickCount % 10 == 0) held = flierAboard();
        if (!getPassengers().isEmpty() && tickCount % 20 == 0) tellAble(); // they may have finished Civilization on the way
        touchDown();
        measure();
        // In twentieths: the panels ease between them, and every step is a message.
        entityData.set(DATA_THRUST, getControllingPassenger() == null && !auto() ? 0f : (float) Math.round(20 * Math.min(1, 0.25 + pace / fullSpeed(Deep.is(level())))) / 20);
        ShipTools.tick((ServerLevel) level(), this);
        if ((tickCount + getId()) % 20 == 0) {
            if (owner == null) mendKnocks(stats.has(dev.primordia.core.voyage.ship.RoomKind.ENGINE_ROOM), false, 0); // a player's ship mends with the rest of its second (ShipTools.second)
            Marks.second((ServerLevel) level(), this);
            onSecond((ServerLevel) level());
        }
    }

    // ---- landing gear (client, looks only) and ramp -----------------------------------------------------------

    private static final float GEAR_SPEED = 0.05f;
    private float gear, gearWas, ramp, rampWas;
    private boolean high;

    private void moveGear() {
        if (tickCount % 5 == 1) high = Deep.is(level()) || !onGround() && level().clip(new net.minecraft.world.level.ClipContext(position().add(0, 0.5, 0), position().add(0, -FlightRules.LOW, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.ANY, this)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
        boolean first = tickCount <= 1;
        gearWas = gear;
        gear = net.minecraft.util.Mth.approach(gear, high ? 1 : 0, first ? 1 : GEAR_SPEED);
    }

    /** A ship off the ground for this many ticks has left it. */
    private static final int LEFT = 3;
    private int aloft;
    /** How each ramp lies on the ground there is, or null until that is looked at. */
    @Nullable private List<ShipRamp.Lie> lies;
    @Nullable private ShipMesh.Model laid;
    @Nullable private List<double[]> steps, footing;

    /** Lets the ramps down onto the ground once it has landed, and shuts them once it has left. */
    private void moveRamp() {
        if (!level().isClientSide) {
            aloft = onGround() ? 0 : aloft + 1;
            if (aloft == 0) entityData.set(DATA_LANDED, true);
            else if (aloft >= LEFT) entityData.set(DATA_LANDED, false);
        }
        boolean landed = landed();
        // The ground is looked at before they open, and now and then after: someone may dig or build there.
        if (landed && !model.ramps().isEmpty() && (lies == null || ramp == 1 || (tickCount + getId()) % 20 == 0)) {
            List<ShipRamp.Lie> now = model.ramps().stream().map(r -> r.on(d -> ground(r, d))).toList();
            if (!now.equals(lies)) {
                lies = now;
                laid = null;
                steps = footing = null;
            }
        }
        rampWas = ramp;
        ramp = net.minecraft.util.Mth.approach(ramp, landed ? 0 : 1, tickCount <= 1 ? 1 : GEAR_SPEED);
    }

    /**
     * A tick of a ship that is only looked at and never ticked itself, as the one seen through its own open door is
     * ({@code client.DoorView}): its ramp lies on the ground there, and its lamps and vanes go on as on the ship itself.
     */
    public void seen() {
        if (!level().hasChunkAt(blockPosition())) return; // its ground has not come yet
        moveRamp();
        moveGear();
        animate();
    }

    /** Whether it neither moves nor turns: only then is a door a place that stays where it is. */
    public boolean atRest() {
        return getDeltaMovement().lengthSqr() < dev.primordia.core.voyage.ShipDoor.STILL * dev.primordia.core.voyage.ShipDoor.STILL
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(getYRot() - yRotO)) < 0.01f && position().distanceToSqr(xo, yo, zo) < dev.primordia.core.voyage.ShipDoor.STILL * dev.primordia.core.voyage.ShipDoor.STILL;
    }

    /** Whether it stands on the ground. */
    public boolean landed() {
        return entityData.get(DATA_LANDED);
    }

    /** How high the ground is under a ramp so far out from its hinge, over the ship's foot: the highest across its width. */
    private double ground(ShipRamp r, double far) {
        double best = -r.most() - 1;
        for (double across : new double[]{0.05, 0.5, 0.95}) {
            double[] at = r.spot(far, across);
            Vec3 from = position().add(new Vec3(at[0], at[1] + 1, at[2]).yRot(-getYRot() * net.minecraft.util.Mth.DEG_TO_RAD));
            var hit = level().clip(new net.minecraft.world.level.ClipContext(from, from.add(0, -1 - at[1] - r.most() - 1, 0),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this));
            if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) best = Math.max(best, hit.getLocation().y - getY());
        }
        return best;
    }

    /** A place in the world as the ship has it, in blocks of rig space. */
    private double[] rig(Vec3 world) {
        Vec3 at = world.subtract(position()).yRot(getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
        return new double[]{at.x, at.y, at.z};
    }

    /** What the ramps hold someone up with: nothing until they are all the way down. */
    private List<double[]> steps() {
        if (ramp > 0 || lies == null || !landed()) return List.of();
        if (steps == null) {
            List<double[]> all = new java.util.ArrayList<>();
            for (int i = 0; i < lies.size(); i++) all.addAll(model.ramps().get(i).steps(lies.get(i)));
            steps = List.copyOf(all);
        }
        return steps;
    }

    /** How each of its ramps lies, in the order the model has them; empty before it first landed. */
    public List<ShipRamp.Lie> lies() {
        return lies == null ? List.of() : lies;
    }

    /** Its model with the ramps opening onto the ground there is. */
    public ShipMesh.Model laid() {
        if (lies == null) return model;
        if (laid == null) laid = ShipMesh.laid(model, lies);
        return laid;
    }

    private float nose, noseWas, bank, bankWas;
    private double noseMoves, bankMoves;

    // ---- moving parts (client, looks only) ---------------------------------------------------------------------

    /** Its moving parts' channels, eased from tick to tick: flames, vanes, rings and lamps follow them ({@link ShipAnim}). */
    public final ShipAnim.Running anim = new ShipAnim.Running();
    private double sideWas, upWas, alongWas;
    private boolean down = true;

    /** Sets how far the star drive has charged, 0 to 1 (server). Sent in twentieths, so only a real step is a message. */
    public void setSpool(float share) {
        float v = Math.round(20 * Math.max(0, Math.min(1, share))) / 20f;
        if (entityData.get(DATA_SPOOL) != v) entityData.set(DATA_SPOOL, v);
    }

    /** How far the star drive has charged for a jump, 0 to 1. */
    public float spool() {
        return entityData.get(DATA_SPOOL);
    }

    /** Which way and how hard it is pushed this tick, in shares of its top speed a tick: to its right, up, and ahead. */
    private final double[] pushed = new double[3];

    /** Its way this tick against its nose, as shares of its top speed: to its right, up and ahead. */
    public double[] going() {
        double full = Math.max(0.01, fullSpeed(Deep.is(level())));
        double yaw = Math.toRadians(getYRot()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double vx = getX() - xo, vy = getY() - yo, vz = getZ() - zo;
        return new double[]{(vx * -fz + vz * fx) / full, vy / full, (vx * fx + vz * fz) / full};
    }

    /** How hard its jets pushed it this tick, as in {@link #going}: they fire on the side away from it. */
    public double[] pushed() {
        return pushed;
    }

    private void animate() {
        double[] g = going();
        double speed = Math.sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]);
        pushed[0] = g[0] - sideWas;
        pushed[1] = g[1] - upWas;
        pushed[2] = g[2] - alongWas;
        boolean flown = getControllingPassenger() != null;
        double push = !flown ? 0 : isControlledByLocalInstance() ? (throttle >= 0 ? 0.2 + 0.8 * throttle : -throttle) : thrust();
        double turnCap = Math.max(0.1, stats.turn() / 20.0);
        anim.tell(ShipAnim.On.THROTTLE, crippled() ? push * 0.4 : push);
        anim.tell(ShipAnim.On.BOOST, boosting() ? 1 : 0);
        anim.tell(ShipAnim.On.TURN, SteerRules.wrap(getYRot() - yRotO) / turnCap);
        anim.tell(ShipAnim.On.CLIMB, g[1] * 2);
        anim.tell(ShipAnim.On.DRIFT, g[0] * 2);
        anim.tell(ShipAnim.On.BRAKE, Math.max(0, -pushed[2]) * 20);
        anim.tell(ShipAnim.On.SPEED, Math.min(1, speed));
        anim.tell(ShipAnim.On.GEAR, gear);
        anim.tell(ShipAnim.On.RAMP, ramp);
        anim.tell(ShipAnim.On.COLLAR, docked() != 0 ? 1 : 0);
        anim.tell(ShipAnim.On.SPOOL, spool());
        anim.tell(ShipAnim.On.LOAD, Math.min(1, stats.powerWanted() / (double) Math.max(1, stats.powerMade())) * (0.4 + 0.6 * Math.min(1, Math.abs(push))));
        anim.tell(ShipAnim.On.SHIELD, wardUp() ? 1 : 0);
        anim.tell(ShipAnim.On.HIT, hurtTime / 10.0);
        anim.tell(ShipAnim.On.ENERGY, energyShown() / (100.0 * Math.max(1, stats.tank())));
        // Its tools look where its pilot does, which every game already knows: a rider's head turns for all to see.
        Entity eye = getControllingPassenger();
        anim.tell(ShipAnim.On.AIM, eye == null ? 0 : net.minecraft.util.Mth.wrapDegrees(eye.getYHeadRot() - getYRot()) / 180.0);
        anim.tell(ShipAnim.On.TILT, eye == null ? 0 : (eye.getXRot() + nose) / 90.0);
        // It sinks on its legs once for each landing, and not for one that comes into view parked.
        boolean stands = onGround() || landed();
        if (stands && !down && tickCount > 5) anim.land((float) Math.min(1, -upWas * fullSpeed(Deep.is(level())) / 0.35));
        down = stands;
        sideWas = g[0];
        upWas = g[1];
        alongWas = g[2];
        anim.tick();
    }

    /** Raises the nose in a climb and leans into a turn, each a little at a time. Near the ground it levels itself. */
    private void tip() {
        double up = getY() - yo, along = Math.hypot(getX() - xo, getZ() - zo);
        boolean flies = !onGround() && !landed() && docked() == 0;
        noseWas = nose;
        bankWas = bank;
        double[] n = SteerRules.roll(nose, noseMoves, flies ? Math.toDegrees(Math.atan2(up, Math.max(0.15, along))) * (high ? 0.4 : 0.12) : 0);
        double[] b = SteerRules.roll(bank, bankMoves, flies ? SteerRules.lean(SteerRules.wrap(getYRot() - yRotO)) * (high ? 1 : 0.4) : 0);
        nose = (float) n[0];
        noseMoves = n[1];
        bank = (float) b[0];
        bankMoves = b[1];
    }

    /** How far its nose is up, in degrees. */
    public float nose(float partial) {
        return net.minecraft.util.Mth.lerp(partial, noseWas, nose);
    }

    /** How far it leans to its right, in degrees. */
    public float bank(float partial) {
        return net.minecraft.util.Mth.lerp(partial, bankWas, bank);
    }

    /** How far the gear is folded up, 0 to 1. */
    public float gear(float partial) {
        return net.minecraft.util.Mth.lerp(partial, gearWas, gear);
    }

    /** How far the ramp is up, 0 to 1. */
    public float ramp(float partial) {
        return net.minecraft.util.Mth.lerp(partial, rampWas, ramp);
    }

    /** Once a second, server side. A Corsair has its own. */
    protected void onSecond(ServerLevel level) {
        Voyage.secondTick(level, this);
    }

    /** The tick energy was last spent, and the tank as it was last second, in hundredths (-1 at first): the reactor refills only after a quiet spell. Not saved. */
    int spentAt = 0, energyWas = -1;

    /** As if it had stood on the ground for a while: landed, at rest, its ramp down. */
    public void forTestsLanded() {
        setOnGround(true);
        setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        setOldPosAndRot();
        entityData.set(DATA_LANDED, true);
        ramp = rampWas = 0;
    }

    /** As if the last hit were long ago, so the shield refills from the next second. */
    public void forTestsCalm() {
        lastHit = tickCount - 10000;
    }

    /** Every knocked-out pip comes back now. */
    public void forTestsMendKnocks() {
        knocks.clear();
        syncKnocks();
    }

    /** As if nothing had been spent for the whole quiet spell, so the reactor refills from the next second. */
    public void forTestsQuiet() {
        spentAt = tickCount - dev.primordia.core.voyage.ship.StarTravel.QUIET_SECONDS * 20;
    }

    /** The tick of the last hit taken (the Ward shield mends only after a quiet spell). */
    int lastHit = -1000;
    /** The tick the Workshop last mended it. */
    int benchAt = -1000;
    /** Seats kept for someone who isn't a player: an envoy carried for a job (Ferries). Memory only. */
    int guests;

    public int guests() {
        return guests;
    }

    /** What its turrets fire at, and until what game tick (Turrets); and the tick its turrets may fire again. Memory only. */
    java.util.UUID markOn;
    long markUntil, turretsReady;
    /** Which kind of turret fires next, where there is more than one. */
    int turretTurn;

    /** As if it had not been hit for a long while, and the Workshop had not mended it lately. */
    public void forTestsUnhit() {
        lastHit = tickCount - 20 * 60;
        benchAt = -1000;
    }

    public void forTestsHit() {
        lastHit = tickCount;
    }

    // ---- damage, and what is left of a beaten ship ------------------------------------------------------------

    /** Its plot in the ships' world, or 0, for tests. */
    public int forTestsPlot() {
        return ShipTools.record(this).map(dev.primordia.core.voyage.ShipRecord::plot).orElse(0);
    }

    /** Adrift (B1 step 4): only an AI ship can be. A player's ship never is. */
    public boolean adrift() {
        return false;
    }

    /** Whether its hull was shot away and no dock has mended enough of it yet: it limps, can't fight and can't be hurt. */
    public boolean crippled() {
        return entityData.get(DATA_CRIPPLED);
    }

    /** Leaves it crippled, with this much hull (server). */
    void cripple(float hull) {
        entityData.set(DATA_CRIPPLED, true);
        if (boosting()) entityData.set(DATA_BOOST, (int) level().getGameTime()); // its boost dies with it
        setWard(false);
        setHealth(Math.max(1, hull));
        clearFire();
    }

    /** It can fight again (server). */
    public void fit() {
        entityData.set(DATA_CRIPPLED, false);
    }

    /** Takes over the state of the hull from the body this one replaces (server). */
    void hurtLike(ShipEntity was) {
        setHealth(Math.max(1, Math.min(was.getHealth(), getMaxHealth())));
        entityData.set(DATA_CRIPPLED, was.crippled());
        paid = was.paid;
        // The fight goes with it: the shield as low as it was, the knocked-out pips and the time since the last hit.
        if (was.entityData.get(DATA_SHIELD) >= 0) setShieldPool(was.shieldPool());
        lastHit = tickCount - (was.tickCount - was.lastHit);
        knocks.clear();
        was.knocks.forEach((sys, list) -> {
            var mine = new java.util.ArrayList<Integer>();
            for (int t : list) mine.add(tickCount + (t - was.tickCount));
            knocks.put(sys, mine);
        });
        syncKnocks();
    }

    /** Whether an empire that only trades with its owner was paid to mend it. It holds until the hull is whole. */
    private boolean paid;

    boolean paidMending() {
        return paid;
    }

    void paidMending(boolean is) {
        paid = is;
    }

    /** Seconds until the tow its pilot asked for comes, or 0. */
    int tow;
    /** Seconds a friend's ship has been patching it up ({@link Crews}). */
    int patching;

    /** Beaten, a player's or not: it smokes, and can be told from a whole one across a fight. */
    public boolean beaten() {
        return crippled() || this instanceof Voids.CorsairEntity && getHealth() < 0.4f * getMaxHealth();
    }

    /** Beaten: nothing goes on fighting it. */
    @Override
    public boolean canBeSeenAsEnemy() {
        return !crippled() && super.canBeSeenAsEnemy();
    }

    /** How it shows the hits it has taken (client). */
    public final dev.primordia.core.voyage.ship.HullWear wear = new dev.primordia.core.voyage.ship.HullWear();

    /** The way a hit came from, a unit in the world: straight down if nobody knows. */
    private Vec3 wayOf(DamageSource source) {
        Vec3 from = source.getSourcePosition();
        Vec3 way = from == null ? Vec3.ZERO : from.subtract(position().add(0, model.frame().high() / 2, 0));
        return way.lengthSqr() < 0.01 ? new Vec3(0, 1, 0) : way.normalize();
    }

    /** A way in the world as the ship has it. */
    float[] fromWay(Vec3 way) {
        Vec3 v = way.yRot(getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
        return new float[]{(float) v.x, (float) v.y, (float) v.z};
    }

    /** Tells everyone in sight that the shield was hit, from where: the game says so only of the hull. */
    private void wardHit(DamageSource source) {
        Vec3 way = wayOf(source);
        dev.primordia.neoforge.network.Net.watching(this, new VoyagePayloads.WardHit(getId(), (float) way.x, (float) way.y, (float) way.z));
    }

    @Override
    public void handleDamageEvent(DamageSource source) {
        super.handleDamageEvent(source);
        wear.struck(fromWay(wayOf(source)));
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getHurtSound(DamageSource source) {
        return dev.primordia.neoforge.sound.PrimordiaSounds.SHIP_HIT.get();
    }

    /**
     * When each shooter's last hit on this ship landed (server). Another ship's guns, and a turret beside its own crew's, are shooters
     * of their own, so nobody's hit is lost because somebody else's just landed; one shooter still lands no two within {@link Combat#HURT_TICKS}.
     */
    private final java.util.Map<UUID, Integer> hitBy = new java.util.HashMap<>(), hitByTurret = new java.util.HashMap<>();

    /** Whether this player's turrets hit it within the moment a struck thing is safe from them. Their own guns don't count. */
    boolean struckByTurret(Entity shooter) {
        return lately(hitByTurret, shooter);
    }

    private boolean lately(java.util.Map<UUID, Integer> by, Entity shooter) {
        Integer last = by.get(shooter.getUUID());
        return last != null && tickCount - last < Combat.HURT_TICKS;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        Entity shooter = source.getEntity();
        if (level().isClientSide || shooter == null || !(source instanceof ShipShot || shooter instanceof ShipEntity)) return struck(source, amount);
        var by = source instanceof ShipShot shot && shot.turret ? hitByTurret : hitBy;
        int was = invulnerableTime;
        if (!lately(by, shooter)) invulnerableTime = 0;
        boolean hit = struck(source, amount);
        if (invulnerableTime == 0) invulnerableTime = was; // it did no damage: whoever hit it before is held off as they were
        if (!hit) return false;
        by.put(shooter.getUUID(), tickCount);
        if (by.size() > 16) by.values().removeIf(t -> tickCount - t > 200);
        return true;
    }

    private boolean struck(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) return false;
        if (source.getEntity() != null && hasPassenger(source.getEntity()) || crippled()) return false;
        if (level() instanceof ServerLevel sl && ShipTools.spared(sl.getServer(), this, source.getEntity())) return false;
        if (isInvulnerableTo(source) || isDeadOrDying()) return false; // warping, in the dry dock: nothing touches it
        Combat.Kind kind = source instanceof ShipShot shot ? Combat.kind(shot.weapon) : Combat.Kind.PLAIN;
        // A raised shield stops EM. Past it, EM harms no hull and no shield and doesn't count as a hit for mending: it knocks a pip out, the engines' first.
        if (kind == Combat.Kind.EM) {
            if (!(level() instanceof ServerLevel sl) || shieldStops(source)) return false;
            if (!knock(PowerSystem.ENGINES, true)) nearestSystem(source.getSourcePosition() != null ? source.getSourcePosition() : position()).ifPresent(sys -> knock(sys, true));
            else for (int i = 1; i < Combat.pips(amount); i++) knock(PowerSystem.ENGINES, true); // a pair's second pip is the engines' or nobody's
            ShipTools.lanced(sl, this, source);
            return true;
        }
        if (source instanceof ShipShot && source.getEntity() instanceof Player && !(this instanceof Voids.CorsairEntity)) amount *= Combat.BETWEEN_PLAYERS;
        // A raised Ward shield's pool takes the hit first, at the weapon's rate against shields; what it can't hold
        // reaches the hull at the rate against hulls. The pool and the hull only mend once the fight has been quiet a while.
        Combat.Hit hit = Combat.hit(amount, kind, wardUp() ? shieldPool() : 0);
        if (hit.hull() <= 0) {
            // All on the pool: each shooter is rate-limited as on the hull.
            if (hit.shield() <= 0 || invulnerableTime > 10 || !(level() instanceof ServerLevel)) return false;
            invulnerableTime = 20;
            lastHit = tickCount;
            setShieldPool(shieldPool() - hit.shield());
            wardHit(source);
            return true;
        }
        if (!super.hurt(source, hit.hull())) return false;
        lastHit = tickCount;
        if (hit.shield() > 0 && level() instanceof ServerLevel) {
            setShieldPool(shieldPool() - hit.shield());
            wardHit(source);
            if (hit.broke()) ShipTools.shieldBroke(this);
        }
        amount = hit.hull();
        Rides.hit(this, amount / getMaxHealth());
        if (level() instanceof ServerLevel sl) {
            dev.primordia.neoforge.voyage.space.Warps.knocked(sl.getServer(), getUUID());
            // A hit that reached the hull may knock a pip out of the system nearest the shot.
            // Not the hit that crippled it: a crippled ship already limps, and only a dock mends it.
            if (!isDeadOrDying() && !crippled() && random.nextDouble() < Combat.knockChance(kind, amount, getMaxHealth()))
                nearestSystem(source.getSourcePosition() != null ? source.getSourcePosition() : position()).ifPresent(this::strayKnock);
        }
        return true;
    }

    /** A hit nobody aimed took a pip from the system nearest it. */
    protected void strayKnock(PowerSystem sys) {
        knock(sys);
    }

    /** Whether a raised shield stops a Static lance's bolt: it does while its pool holds anything, and whoever fired is told. */
    protected boolean shieldStops(DamageSource source) {
        if (!wardUp() || shieldPool() <= 0) return false;
        wardHit(source);
        if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer by)
            dev.primordia.neoforge.util.Notify.bar(by, dev.primordia.neoforge.util.Notify.Tone.NOTE, "voyage.tool.lance_shield");
        return true;
    }

    /** A player's ship under the world is brought home instead ({@link Tows#second}). */
    @Override
    protected void onBelowWorld() {
        if (owner == null) super.onBelowWorld();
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
        if (level() instanceof ServerLevel sl && !isRemoved() && !dead) {
            if (owner != null) { // someone's ship is never destroyed
                Voyage.crippled(sl, this, source);
                return;
            }
            spillBay();
            if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer by) ClimateTools.wrecked(by, sl, blockPosition());
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION, getX(), getY() + 0.5, getZ(), 4, 0.8, 0.4, 0.8, 0);
        }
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

    /** Drops the bay's contents here (nobody's ship, or a stale copy whose ship was remade elsewhere). */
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
