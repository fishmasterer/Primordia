package dev.primordia.neoforge.entity;

import dev.primordia.core.battle.BlowKind;
import dev.primordia.core.battle.Side;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import com.mojang.serialization.Dynamic;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.RigAnimator;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowOwnerGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.companion.Order;
import dev.primordia.core.companion.Abilities;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.pathfinder.PathType;
import java.util.Set;
import dev.primordia.core.progress.DnaRewards;
import dev.primordia.neoforge.progress.Progression;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.food.FoodProperties;

import java.util.Optional;

/**
 * A player-designed companion. Clients get the genome by reference: entity data carries only its 64-bit
 * content key, and {@link dev.primordia.neoforge.species.GenomeSync} sends each design to a client once, so a
 * herd of one species costs one genome on the wire. Stats are recomputed on the server, never trusted from
 * the client.
 *
 * <p>GeckoLib (GeoEntity) is added in M1b once part models exist; M1 renders the rig as lines.
 */
public class CreatureEntity extends TamableAnimal {
    /** The genome's content key (0 = none); the design itself travels in GenomeDefPayload. */
    private static final EntityDataAccessor<Long> GENOME_KEY =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.LONG);

    /** How grown a hatchling is (0 to 1), synced so clients draw it at the right size. */
    private static final EntityDataAccessor<Float> GROWTH =
            SynchedEntityData.defineId(CreatureEntity.class, net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DOWNED =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BOOLEAN);

    /**
     * Lives among buildings: owned, or a member of a tribe or city (yours or a rival's). Synced because the hitbox
     * depends on it and only the server knows who belongs to a settlement.
     */
    private static final EntityDataAccessor<Boolean> SETTLED =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BOOLEAN);

    /** Server: whether this creature lives among buildings right now (see {@link #SETTLED}). */
    private boolean livesAmongBuildings() {
        return isTame() || groupOwner != null || dev.primordia.neoforge.tribe.RivalCamps.rivalOf(this).isPresent()
                || dev.primordia.neoforge.civ.CityFolk.is(this);
    }

    /** True if it has the slim, door-width hitbox of a creature that lives among buildings. */
    public boolean isDoorWidth() { return isTame() || entityData.get(SETTLED); }

    /** A player's own companion: owned, but no tribe's kin and no soldier. It follows its player past open doors, so it is as slim as one. */
    public boolean isCompanion() {
        return isTame() && belonging() == dev.primordia.core.tribe.Belonging.NONE && squadMarks() == 0;
    }

    /** A tribe's or a city's chief: the one with the staff, larger than its people. */
    public boolean isChief() { return dev.primordia.neoforge.tribe.RivalLife.CHIEF_STAFF.equals(tribeTool()); }

    /** How far a companion's or a chief's hitbox was slimmed on each side for doors. Aiming at it and blows, its own and others', still go by the wider body. */
    private float slimmed() {
        if (genome == null) return 0;
        if (isChief() && isDoorWidth()) return Math.max(0, getBbWidth() * (getScale() - 1)) / 2;
        if (!isCompanion()) return 0;
        double body = Math.min(bodyWidth(), dev.primordia.core.anim.BodyFit.CREATURE_DOOR_WIDTH);
        return (float) Math.max(0, body - dev.primordia.core.anim.BodyFit.MAX_WIDTH) / 2 * getScale() * getAgeScale();
    }

    private double bodyWidth() { return Math.min(2.0, Math.max(0.5, 2 * genome.maxRadius() + 0.3)); }

    @Override
    public float getPickRadius() { return super.getPickRadius() + slimmed(); }

    @Override
    public net.minecraft.world.phys.AABB getHitbox() { return super.getHitbox().inflate(slimmed(), 0, slimmed()); }

    @Nullable private Genome genome;
    /** Server: the encoded genome, saved and sent to clients. */
    private CompoundTag genomeTag = new CompoundTag();
    /** Client: the key the current genome came from. */
    private long resolvedKey;
    /** Server: players whose client tracks this creature. */
    private final Set<ServerPlayer> watchers = new java.util.HashSet<>();
    /** A species or settlement that owns this creature as well as (or instead of) its player; see {@link dev.primordia.neoforge.ownership.Ownership}. */
    @Nullable private dev.primordia.core.ownership.Owner groupOwner;

    // Server-side M4 state.
    private Set<String> abilities = Set.of();
    private java.util.Map<String, Integer> abilityLevels = java.util.Map.of();
    private Order order = Order.FOLLOW;
    /** Job, work spot and a gatherer's load (0.12.0). */
    public final dev.primordia.neoforge.work.WorkState work = new dev.primordia.neoforge.work.WorkState();
    /** How close it is to its owner (0.13.0); see {@link Bonds}. */
    public final dev.primordia.core.companion.Bond bond = new dev.primordia.core.companion.Bond();
    /** What it carries for its owner: sneak and right-click it with an empty hand. A tribe's Trader has its load of goods in it. */
    public final net.minecraft.world.SimpleContainer pouch = new net.minecraft.world.SimpleContainer(dev.primordia.core.companion.Bond.POUCH_SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            showCrates();
        }

        @Override
        public boolean stillValid(Player p) {
            return isAlive() && !isDowned() && p.level() == level() && p.distanceToSqr(CreatureEntity.this) < 64;
        }
    };
    /**
     * Saddlebags (Palworld audit, idea 4): a chest it wears, shown beside its pouch. Always 18 slots so the screen is two
     * full rows; only the first {@link #bagSlots()} take items.
     */
    public final net.minecraft.world.SimpleContainer bags = new net.minecraft.world.SimpleContainer(18) {
        @Override
        public void setChanged() {
            super.setChanged();
            showCrates();
        }

        @Override
        public boolean stillValid(Player p) {
            return isAlive() && !isDowned() && p.level() == level() && p.distanceToSqr(CreatureEntity.this) < 64;
        }

        @Override
        public boolean canPlaceItem(int slot, net.minecraft.world.item.ItemStack stack) {
            return slot < bagSlots();
        }
    };
    private boolean wearsBags;
    /** The in-game day ({@code NestWork.mealDay}) it last moulted by a brush or into a Nest's store (idea 3). Saved. */
    private long moultedOn = dev.primordia.core.remains.Moulting.NEVER;
    /** What its owner last courted it with (idea 5). Only for the courtship that follows, so never saved. */
    public dev.primordia.core.breeding.BreedingRules.Courtship courtedWith = dev.primordia.core.breeding.BreedingRules.Courtship.PLAIN;

    public boolean wearsBags() { return wearsBags; }

    public void setWearsBags(boolean on) {
        wearsBags = on;
        showCrates();
    }

    /** The goods it is seen to carry, one item id for a crate, at most {@link dev.primordia.core.tribe.TribeMarket#CARRIES}. */
    public java.util.List<String> crates() {
        String s = entityData.get(CRATES);
        return s.isEmpty() ? java.util.List.of() : java.util.List.of(s.split(","));
    }

    /** Whoever sees it is told what it has on its back or in its saddlebags: whole crates of what tribes trade in. */
    private void showCrates() {
        if (level().isClientSide) return;
        java.util.Map<String, Integer> n = new java.util.TreeMap<>();
        for (var s : pouch.getItems()) n.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
        if (wearsBags) for (var s : bags.getItems()) n.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int c = 1; out.size() < dev.primordia.core.tribe.TribeMarket.CARRIES && c <= dev.primordia.core.tribe.TribeMarket.CARRIES; c++) // one of each first
            for (var e : n.entrySet()) if (e.getValue() >= c * dev.primordia.core.tribe.TribeMarket.CRATE && dev.primordia.core.tribe.TribeMarket.GOODS.contains(e.getKey())
                    && out.size() < dev.primordia.core.tribe.TribeMarket.CARRIES) out.add(e.getKey());
        String s = String.join(",", out);
        if (!s.equals(entityData.get(CRATES))) entityData.set(CRATES, s);
    }

    /** Server: a load that isn't its own goods, such as an egg it stole: one item id, "" for none. */
    public void showLoad(String item) { entityData.set(CRATES, item); }

    public long moultedOn() { return moultedOn; }

    public void setMoultedOn(long day) { moultedOn = day; }

    /** Its pips at Hauler, with a Seasoned one's extra pip. */
    public int haulerPips() {
        var r = dev.primordia.neoforge.nest.NestJobs.ratings(genome(), work.days()).get(dev.primordia.core.job.JobCatalogue.HAULER);
        return r == null ? 0 : r.pips();
    }

    /** Slots its bags hold now: 0 without bags. */
    public int bagSlots() {
        return wearsBags ? dev.primordia.core.companion.Saddlebags.slots(haulerPips()) : 0;
    }

    /** Whether anything is in its bags. */
    public boolean bagsHoldItems() {
        return !bags.isEmpty();
    }

    /** Puts a stack in its bags, as far as their open slots go. Returns what didn't fit. */
    public net.minecraft.world.item.ItemStack putInBags(net.minecraft.world.item.ItemStack stack) {
        int open = bagSlots();
        for (int i = 0; i < open && !stack.isEmpty(); i++) {
            var in = bags.getItem(i);
            if (!in.isEmpty() && net.minecraft.world.item.ItemStack.isSameItemSameComponents(in, stack)) {
                int move = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
                if (move > 0) { in.grow(move); stack.shrink(move); }
            }
        }
        for (int i = 0; i < open && !stack.isEmpty(); i++) {
            if (bags.getItem(i).isEmpty()) {
                bags.setItem(i, stack.copy());
                stack.setCount(0);
            }
        }
        if (open > 0) bags.setChanged();
        return stack;
    }

    /** Drops what is in its bags where it stands, and the chest too when {@code takeOff}. */
    public void dropBags(boolean takeOff) {
        if (level().isClientSide) return;
        net.minecraft.world.Containers.dropContents(level(), this, bags);
        if (takeOff && wearsBags) {
            wearsBags = false;
            spawnAtLocation(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CHEST));
        }
    }

    private int downedTicks;
    /** Knocked out by a stunning hit ({@link Stuns}); synced. {@link #isDowned} is true then too. */
    private static final EntityDataAccessor<Boolean> KNOCKED_OUT = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BOOLEAN);
    private static final String TAG_OUT = "PrimordiaOut", TAG_TRIED = "PrimordiaOutTried";
    /** Ticks until it comes round, and until anyone but {@link #outBy}'s side may befriend it. */
    private int outTicks, outClaim;
    @Nullable private java.util.UUID outBy;
    /** Come round, it keeps away from people for this long. */
    private int shyTicks;
    /** Downed near a fight with an alpha, giant or apex: it gets up when the clock runs out instead of dying (not saved). */
    private boolean bossDown;
    /** How often it has gone down in the apex's arena it stands in (not saved: it is gone when that fight is). */
    private int arenaDowns;
    /** Its part in the wild food chain: what it hunts or runs from ({@link dev.primordia.neoforge.wild.FoodChains}). */
    private final dev.primordia.neoforge.wild.FoodChains.State foodChain = new dev.primordia.neoforge.wild.FoodChains.State();

    public dev.primordia.neoforge.wild.FoodChains.State foodChain() { return foodChain; }
    private int befriendTries;
    /** Game time before which this wild creature is still busy with the last meal it was offered (not saved). */
    private long befriendReadyAt;

    /** Done with the last meal it was offered: ready to be fed again (tests). */
    public void finishMeal() { befriendReadyAt = 0; }
    private final dev.primordia.neoforge.social.ImpressEncounter impress = new dev.primordia.neoforge.social.ImpressEncounter();
    private final java.util.Map<java.util.UUID, Long> lastHitBy = new java.util.HashMap<>();
    /** The wish bubble's icon and the rapport bar (-1 = no encounter), synced for the renderer. */
    private static final EntityDataAccessor<ItemStack> WISH_ICON =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CreatureEntity.class, net.minecraft.network.syncher.EntityDataSerializers.ITEM_STACK);
    /** What it says with its body ({@link dev.primordia.core.anim.BodyTalk}), and a bit that changes each time it says something, even the same again. */
    private static final EntityDataAccessor<Byte> TALK =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> RAPPORT =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CreatureEntity.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    /** Alpha or apex (a StageGoals.Rank ordinal), synced for the name and size. */
    /**
     * The move a wild creature is making and its phase (tell, strike, recovery, stunned), packed as
     * {@code kind * 16 + phase}: readable on the client for the pose, puffs and panting.
     */
    private static final EntityDataAccessor<Integer> COMBAT =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.INT);
    /** {@link #crates}, with commas. */
    private static final EntityDataAccessor<String> CRATES = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.STRING);
    /** The role tool a tribe member carries (an item id path such as "tribe_spear"), "" for none; drawn by the renderer. */
    private static final EntityDataAccessor<String> TRIBE_TOOL =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.STRING);
    /**
     * Why the creature isn't working, as {@link dev.primordia.core.companion.StatusBoard.Entry#encode()}: only the most
     * urgent reason syncs, and the client draws it over the creature's head. "" when nothing is wrong.
     */
    private static final EntityDataAccessor<String> STATUS =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.STRING);
    /** What the creature is busy with, for animation ({@link dev.primordia.core.anim.Activity}). */
    private static final EntityDataAccessor<Byte> ACTIVITY =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BYTE);
    /** An apex is out of its shell, for whoever draws it. */
    private static final EntityDataAccessor<Boolean> SHED = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BOOLEAN);
    /** Gliding on purpose (taken off from a ledge): the renderer holds the wings out. */
    private static final EntityDataAccessor<Boolean> GLIDING =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BOOLEAN);
    /** Hangs from the roof of a cave, head down. */
    private static final EntityDataAccessor<Boolean> HANGING = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BOOLEAN);
    /** Colour variation within the species (see {@link dev.primordia.core.genome.ColourMorph}); -1 for none. */
    private static final EntityDataAccessor<Integer> COLOUR_VARIANT =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.INT);
    /** Entity events for one-off animations: a meal, and a short celebration. */
    public static final byte EVENT_EAT = 60, EVENT_CELEBRATE = 61, EVENT_SNORT = 62;
    private static final EntityDataAccessor<Boolean> CHAMPION =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> RANK =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CreatureEntity.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    /** A kin's training tier (0 untrained), synced so the renderer draws its marks: crest, war paint ({@code TrainingMarks}). */
    private static final EntityDataAccessor<Integer> TRAINING =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.INT);
    /** The marks of the town squad it serves in ({@link dev.primordia.core.anim.SquadMarks}), 0 for none. Not saved: the town sets them. */
    /** The design of the weapon it wears, for drawing it; "" for none. */
    private static final EntityDataAccessor<String> WEAPON = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.STRING);
    /** That weapon (server). Its owner's book is what counts; this is what it said when last asked. */
    private Optional<dev.primordia.core.weapon.Weapon> weapon = Optional.empty();
    private static final EntityDataAccessor<Integer> SQUAD_MARKS = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.INT);
    /** What a tribe's kin or a rival's people wear ({@link dev.primordia.core.look.Dress#pack}), 0 for nothing: only a look. */
    private static final EntityDataAccessor<Integer> DRESS = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.INT);
    /** The number of the {@link dev.primordia.core.contest.RingSide} it fights on in a colosseum. Not saved: no fighter is. */
    /** How well it fights in a bout, 1 to 6; 0 while it is in none. */
    private static final EntityDataAccessor<Byte> BOUT = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> RING_SIDE = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BYTE);
    /** How many march behind the flag it carries; 0 for no flag. */
    private static final EntityDataAccessor<Integer> ARMY_FLAG = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.INT);
    /**
     * The creature's own name ("" until it has one), synced so the client shows it (playtest 0.25.10: kin, citizens and
     * companions each get a name; the species goes on the line below). The custom name carries whichever is shown.
     */
    private static final EntityDataAccessor<String> GIVEN_NAME =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.STRING);
    /** Whose it is, as clients may know it: a {@link dev.primordia.core.tribe.Belonging} ordinal, kept up by the server. */
    private static final EntityDataAccessor<Byte> BELONGS =
            SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BYTE);
    /** Its {@link dev.primordia.core.anim.Personality} as its body gives it, plus 1; 0 while its seed picks it (a people's own). */
    private static final EntityDataAccessor<Byte> TEMPERAMENT = SynchedEntityData.defineId(CreatureEntity.class, EntityDataSerializers.BYTE);
    /** Where the given name is saved on the entity's tag. */
    public static final String TAG_GIVEN_NAME = "PrimordiaGivenName";
    private static final String TAG_DRESS = "PrimordiaDress";
    /** The longest name a player may give. */
    public static final int MAX_GIVEN_NAME = 24;
    /** An apex's health bar, shown to players nearby. */
    @Nullable private net.minecraft.server.level.ServerBossEvent apexBar;

    // Client-side animation state.
    @Nullable private CreatureRig rig;
    private final dev.primordia.core.anim.MeshLod.TickCache lodCache = new dev.primordia.core.anim.MeshLod.TickCache();
    private final RigAnimator animator = new RigAnimator();

    public CreatureEntity(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, Stats.BASE.health())
                .add(Attributes.MOVEMENT_SPEED, Stats.BASE.speed())
                .add(Attributes.ATTACK_DAMAGE, Stats.BASE.attack())
                .add(Attributes.ARMOR, Stats.BASE.defence())
                .add(Attributes.FOLLOW_RANGE, Stats.BASE.perception());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(GENOME_KEY, 0L);
        builder.define(DOWNED, false);
        builder.define(KNOCKED_OUT, false);
        builder.define(SETTLED, false);
        builder.define(GROWTH, 1.0f);
        builder.define(WISH_ICON, ItemStack.EMPTY);
        builder.define(RAPPORT, -1);
        builder.define(TALK, (byte) 0);
        builder.define(RANK, 0);
        builder.define(CHAMPION, false);
        builder.define(COMBAT, 0);
        builder.define(TRIBE_TOOL, "");
        builder.define(CRATES, "");
        builder.define(STATUS, "");
        builder.define(ACTIVITY, (byte) 0);
        builder.define(GLIDING, false);
        builder.define(SHED, false);
        builder.define(HANGING, false);
        builder.define(COLOUR_VARIANT, dev.primordia.core.genome.ColourMorph.NONE);
        builder.define(TRAINING, 0);
        builder.define(WEAPON, "");
        builder.define(SQUAD_MARKS, 0);
        builder.define(DRESS, 0);
        builder.define(ARMY_FLAG, 0);
        builder.define(RING_SIDE, (byte) 0);
        builder.define(BOUT, (byte) 0);
        builder.define(GIVEN_NAME, "");
        builder.define(BELONGS, (byte) 0);
        builder.define(TEMPERAMENT, (byte) 0);
    }

    // ---- social ------------------------------------------------------------------------------------------

    public dev.primordia.neoforge.social.ImpressEncounter impress() { return impress; }

    public void setImpressDisplay(ItemStack icon, int rapport) {
        entityData.set(WISH_ICON, icon);
        entityData.set(RAPPORT, rapport);
    }

    private static final int TALK_AGAIN = 0x40;
    private int talkSince;
    /** Server: the tick at which it stops by itself, or 0 to go on until told. */
    private int talkEnds;

    public dev.primordia.core.anim.BodyTalk talk() { return dev.primordia.core.anim.BodyTalk.of(entityData.get(TALK) & TALK_AGAIN - 1); }

    /** How long it has been saying that. */
    public int talkTicks() { return Math.max(0, tickCount - talkSince); }

    /** Server: it says something with its body from now on, or for so many ticks if that isn't 0. */
    public void talk(dev.primordia.core.anim.BodyTalk what, int ticks) {
        if (what != dev.primordia.core.anim.BodyTalk.NONE || talk() != what)
            entityData.set(TALK, (byte) (what.ordinal() | ~entityData.get(TALK) & TALK_AGAIN));
        talkSince = tickCount;
        talkEnds = ticks > 0 ? tickCount + ticks : 0;
    }

    public ItemStack wishIcon() { return entityData.get(WISH_ICON); }

    public String tribeTool() { return entityData.get(TRIBE_TOOL); }

    /** The item this builder is stopped for, "" when it isn't. */
    public String waitingFor() {
        return level().isClientSide ? (status().reason() == dev.primordia.core.companion.StatusBoard.Reason.NEEDS_ITEM ? status().detail() : "")
                : statusBoard.detail(dev.primordia.core.companion.StatusBoard.Reason.NEEDS_ITEM);
    }

    public void setWaitingFor(String itemId) {
        if (itemId.isEmpty()) clearStatus(dev.primordia.core.companion.StatusBoard.Reason.NEEDS_ITEM);
        else setStatus(dev.primordia.core.companion.StatusBoard.Reason.NEEDS_ITEM, itemId);
    }

    /** Server side: every reason this creature can't work right now. Not saved: each system sets its reason again. */
    private final dev.primordia.core.companion.StatusBoard statusBoard = new dev.primordia.core.companion.StatusBoard();

    /** The most urgent reason this creature isn't working, as synced (both sides). */
    public dev.primordia.core.companion.StatusBoard.Entry status() {
        return dev.primordia.core.companion.StatusBoard.Entry.decode(entityData.get(STATUS));
    }

    public boolean hasStatus(dev.primordia.core.companion.StatusBoard.Reason reason) {
        return statusBoard.has(reason);
    }

    public void setStatus(dev.primordia.core.companion.StatusBoard.Reason reason) {
        setStatus(reason, "");
    }

    public void setStatus(dev.primordia.core.companion.StatusBoard.Reason reason, String detail) {
        statusBoard.set(reason, detail);
        syncStatus();
    }

    public void clearStatus(dev.primordia.core.companion.StatusBoard.Reason reason) {
        if (statusBoard.clear(reason) || statusBoard.top().isNone()) syncStatus();
    }

    private void syncStatus() {
        String now = statusBoard.top().encode();
        if (!now.equals(entityData.get(STATUS))) entityData.set(STATUS, now);
    }

    /** Kin training tier for the marks it wears (0 for anything that isn't trained kin). */
    public int training() { return entityData.get(TRAINING); }

    public void setTraining(int tier) {
        if (tier != training()) entityData.set(TRAINING, Math.max(0, tier));
    }

    /** The side it fights on in a colosseum, for its colours. */
    public dev.primordia.core.contest.RingSide ringSide() { return dev.primordia.core.contest.RingSide.of(entityData.get(RING_SIDE)); }

    /** How well it fights in a bout by {@code core.battle.Bout}, 1 to 6; 0 while it is in none. */
    public int bout() { return entityData.get(BOUT); }

    public void setBout(int tier) { entityData.set(BOUT, (byte) tier); }

    public void setRingSide(dev.primordia.core.contest.RingSide side) { entityData.set(RING_SIDE, (byte) side.number()); }

    /** An outline is in the colour of its side, where it has one. */
    @Override
    public int getTeamColor() {
        var side = ringSide();
        return side == dev.primordia.core.contest.RingSide.NONE ? super.getTeamColor() : side.rgb;
    }

    public int armyFlag() { return entityData.get(ARMY_FLAG); }

    public void setArmyFlag(int number) {
        if (number != armyFlag()) entityData.set(ARMY_FLAG, number);
    }

    public Optional<dev.primordia.core.weapon.Weapon> weapon() { return weapon; }

    /** The weapon it bites with, if what it wears is one. */
    public Optional<dev.primordia.core.weapon.Weapon> claw() { return weapon.filter(w -> w.family().way == dev.primordia.core.weapon.Piece.Way.BLOW); }

    /** The weapon it slams with, if what it wears is one. */
    public Optional<dev.primordia.core.weapon.Weapon> tail() { return weapon.filter(w -> w.family() == dev.primordia.core.weapon.Piece.Family.TAIL); }

    /** The shooter it shoots with, if what it wears is one. */
    public Optional<dev.primordia.core.weapon.Weapon> shooter() { return weapon.filter(w -> w.family() == dev.primordia.core.weapon.Piece.Family.SHOOTER); }

    public String weaponDesign() { return entityData.get(WEAPON); }

    /** Only {@link dev.primordia.neoforge.weapon.Weapons} says what it wears. */
    public void showWeapon(@Nullable dev.primordia.core.weapon.Weapon w) {
        weapon = Optional.ofNullable(w);
        String design = w == null ? kinDesign : w.design().code();
        if (!design.equals(weaponDesign())) entityData.set(WEAPON, design);
    }

    /** The look of the weapon its tribe's Armoury gave it, a design's code or ""; set again at each look at its job. */
    private String kinDesign = "";

    public void setKinDesign(String design) {
        if (design.equals(kinDesign)) return;
        kinDesign = design;
        showWeapon(weapon.orElse(null));
    }

    /** Stops it where it stands, open, for {@code ticks}. A longer stun it is already in runs its course. */
    public void stunned(int ticks) {
        if (!isDowned() && combat.stunLeft() < ticks) combat.stun(ticks);
    }

    /** Whose copy this is, for one that only stands in for it in a fight, and the player the original belongs to. */
    public record StandsFor(java.util.UUID id, java.util.UUID owner) {}

    @Nullable private StandsFor standsFor;

    /**
     * Makes this a copy of someone for one fight, such as a hero on a battlefield. What is kept by the original's id counts for the copy too, such
     * as the weapon it wears, and the copy's end changes none of it. Never saved, as a copy isn't.
     */
    public void standFor(java.util.UUID original, java.util.UUID owner) {
        standsFor = new StandsFor(original, owner);
        dev.primordia.neoforge.weapon.Weapons.refresh(this);
    }

    public Optional<StandsFor> standsFor() { return Optional.ofNullable(standsFor); }

    /** The id others know this one by: its own, or the original's of a copy. */
    public java.util.UUID knownAs() { return standsFor == null ? getUUID() : standsFor.id(); }

    /** For a weapon that is there to be seen and changes nothing about how it fights. */
    public void showWeaponOnly(dev.primordia.core.weapon.Design d) { entityData.set(WEAPON, d.code()); }

    @Override
    protected net.minecraft.world.phys.AABB getAttackBoundingBox() {
        double further = claw().map(w -> w.stats().reach()).orElse(0.0) + slimmed();
        return further == 0 ? super.getAttackBoundingBox() : super.getAttackBoundingBox().inflate(further, 0, further);
    }

    @Override
    public boolean isWithinMeleeAttackRange(LivingEntity target) {
        double less = claw().map(w -> dev.primordia.neoforge.weapon.WeaponBlows.tooFar(w, target)).orElse(0.0);
        return super.isWithinMeleeAttackRange(target) && (less == 0 || getAttackBoundingBox().inflate(-less, 0, -less).intersects(target.getHitbox()));
    }

    public int squadMarks() { return entityData.get(SQUAD_MARKS); }

    public void setSquadMarks(int marks) {
        if (marks != squadMarks()) entityData.set(SQUAD_MARKS, marks);
    }

    /** What it wears, packed ({@link dev.primordia.core.look.Dress}); 0 for nothing. */
    public int dress() { return entityData.get(DRESS); }

    /** One of a player's tribe or of a rival's people, out in the world: in a fight it moves with the colosseum's blows. */
    public boolean tribal() { return dress() != 0 && squadMarks() == 0; }

    public void setDress(int dress) {
        if (dress != dress()) entityData.set(DRESS, dress);
    }

    public void setTribeTool(String tool) {
        if (!tool.equals(tribeTool())) {
            entityData.set(TRIBE_TOOL, tool);
        }
    }

    public int rapport() { return entityData.get(RAPPORT); }

    public dev.primordia.core.progress.StageGoals.Rank rank() {
        return dev.primordia.core.progress.StageGoals.Rank.of(entityData.get(RANK));
    }

    /** Leads its herd: harder to impress, leaves its extra part (see Goals.alphaDealt). */
    public boolean isAlpha() { return rank() == dev.primordia.core.progress.StageGoals.Rank.ALPHA; }

    /** The extra biome part an alpha carries ("" if none). */
    private String alphaPart = "";
    /**
     * Players this creature has already been impressed by (0.18). An Impress pays its DNA, standing and bond
     * progress once per creature and player: with a full pack and no Nest room the creature stays wild, and
     * impressing it again used to pay every time.
     */
    private final java.util.Set<java.util.UUID> impressedBy = new java.util.HashSet<>();

    public String alphaPart() { return alphaPart; }

    /** Its species' paint, under the coat an alpha wears; null without one. */
    @Nullable private dev.primordia.core.genome.Paint alphaPaint;

    /** Puts on an alpha's dark coat with bright markings. */
    private void wearCoat() {
        if (genome == null || alphaPaint != null) return;
        alphaPaint = genome.paint();
        Genome g = dev.primordia.core.genome.GenomeEdits.withPaint(genome, dev.primordia.core.genome.AlphaCoat.of(alphaPaint));
        encode(g);
        genome = g; // other colours on the same body: what it can do and take stays as it is, in the middle of a fight too
        rig = null;
        if (!level().isClientSide) dev.primordia.neoforge.species.GenomeSync.changed(this);
    }

    /** Wild creatures calmed by Lullaby Call don't attack until this game time. */
    private long calmUntil;

    public void calm(int ticks) {
        calmUntil = level().getGameTime() + ticks;
        setTarget(null);
        getNavigation().stop();
        if (level() instanceof net.minecraft.server.level.ServerLevel sl)
            sl.sendParticles(Motes.BOND.type(), getX(), getY() + getBbHeight(), getZ(), 3, 0.3, 0.2, 0.3, 0);
    }

    public boolean isCalm() { return level().getGameTime() < calmUntil; }

    /** Makes a herd's alpha: carries one extra fossil part from its biome, if the biome has any. */
    public void makeAlpha(java.util.List<dev.primordia.core.part.PartDefinition> biomeParts) {
        if (genome == null) return;
        if (!biomeParts.isEmpty()) {
            var extra = biomeParts.get(getRandom().nextInt(biomeParts.size()));
            alphaPart = extra.id();
            setGenome(dev.primordia.core.genome.AlphaCoat.grown(dev.primordia.core.genome.GenomeEdits.addPart(genome, extra)));
        }
        wearCoat();
        setRank(dev.primordia.core.progress.StageGoals.Rank.ALPHA);
    }

    public boolean isApex() { return rank() == dev.primordia.core.progress.StageGoals.Rank.APEX; }

    /** How far outside its long body these feet are, blocks; negative inside it ({@link BodyBlock}). */
    public double bodyGap(LivingEntity e) { return BodyBlock.gap(this, e); }

    /**
     * A Nether native: immune to fire and lava and unafraid of them, with stats from the alpha floor (Nether
     * integration). Decided per creature, since every wild creature shares one entity type.
     */
    private boolean heatproof;

    public boolean isHeatproof() { return heatproof; }

    public void setHeatproof(boolean on) {
        heatproof = on;
        if (on) clearFire();
        if (genome != null && !level().isClientSide) applyStats(StatCalculator.profile(genome, PartDataLoader.INSTANCE));
    }

    @Override
    public boolean fireImmune() {
        return heatproof || super.fireImmune();
    }

    /** Players who calmed this apex: it never turns on them and comes to their defence nearby. */
    private final java.util.Set<java.util.UUID> guarding = new java.util.HashSet<>();

    public java.util.Set<java.util.UUID> guarding() { return java.util.Collections.unmodifiableSet(guarding); }

    public boolean guards(LivingEntity e) { return e instanceof Player p && guarding.contains(p.getUUID()); }

    /** A roaming giant (see progress.Giants): huge, territorial, never befriended. */
    public boolean isGiant() { return rank() == dev.primordia.core.progress.StageGoals.Rank.GIANT; }

    /** The likeness of a creature that crews a ship, seen in its rooms ({@code voyage.AboardBodies}): never saved, and walked by the ship. Known on the server only. */
    @Nullable private dev.primordia.neoforge.voyage.AboardBodies.Body aboard;

    @Nullable public dev.primordia.neoforge.voyage.AboardBodies.Body aboard() { return aboard; }

    public void setAboard(dev.primordia.neoforge.voyage.AboardBodies.Body a) {
        aboard = a;
        setNoAi(true);
        setNoGravity(true);
        setInvulnerable(true);
        setPersistenceRequired();
        noPhysics = true;
        entityData.set(SETTLED, true); // slim enough for a doorway
    }

    @Override
    public boolean isPushable() { return aboard == null && !away && !presence() && super.isPushable(); }

    @Override
    public boolean canBeLeashed() { return aboard == null && !arenaCopy() && !presence() && super.canBeLeashed(); }

    @Override
    public boolean startRiding(net.minecraft.world.entity.Entity on, boolean force) { return aboard == null && !presence() && super.startRiding(on, force); }

    /** In an apex's arena a copy fights for a companion, which waits unseen at the lair itself ({@link dev.primordia.neoforge.arena.ArenaPacks}). Known on the server only, and never saved. */
    private boolean away;

    /** Whether this is a companion's copy, there for a fight in an arena. */
    public boolean arenaCopy() { return standsFor != null && dev.primordia.neoforge.arena.ArenaLevel.is(level()); }

    /** Whether another stands in for this one. Then nobody sees, hurts or moves it, and it does nothing. */
    public boolean away() { return away; }

    public void setAway(boolean on) {
        if (away == on) return;
        away = on;
        if (on) {
            setTarget(null);
            getNavigation().stop();
            setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        }
        // Whoever watches it now is told that it is gone, or back.
        if (level() instanceof ServerLevel level && level.getEntity(getId()) == this) {
            level.getChunkSource().removeEntity(this);
            level.getChunkSource().addEntity(this);
        }
    }

    /** The challenge this is the apex of, in the arena world. Known on the server only. */
    @Nullable private dev.primordia.neoforge.arena.Arena arena;

    @Nullable
    public dev.primordia.neoforge.arena.Arena arena() { return arena; }

    /** Makes this the apex of a challenge, as tough as its group asks. */
    public void setArena(dev.primordia.neoforge.arena.Arena arena, double health) {
        this.arena = arena;
        coop.fixed(health);
        if (arena.step() != null) setBase(Attributes.ATTACK_DAMAGE, arena.step().attack);
    }

    /**
     * An apex at its lair in the overworld is a presence: it can be found and walked up to, but it harms nobody and nothing harms,
     * moves or calms it. It is met in its arena (docs/crowns.md). Known on the server only.
     */
    public boolean presence() {
        return isApex() && !isTame() && level().dimension() == net.minecraft.world.level.Level.OVERWORLD && bossUnstick.lair() != null && land() != null;
    }

    @Nullable private dev.primordia.neoforge.progress.ApexDesigns.Lair land;
    @Nullable private dev.primordia.core.genome.Genome landOf;

    /** The land an apex belongs to; null for the Nether's, a planet's, and any other creature. */
    @Nullable
    public dev.primordia.neoforge.progress.ApexDesigns.Lair land() {
        if (landOf != genome) {
            landOf = genome;
            land = genome == null ? null : dev.primordia.neoforge.progress.ApexDesigns.Lair.home(genome);
        }
        return land;
    }

    @Override
    public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect) { return !presence() && super.canBeAffected(effect); }

    @Override
    public boolean broadcastToPlayer(ServerPlayer p) { return !away && super.broadcastToPlayer(p); }

    @Override
    public boolean canBeSeenAsEnemy() { return !away && !presence() && super.canBeSeenAsEnemy(); }

    /** Walks a generated planet's round (see voyage.PlanetGiants): there while somebody is near, and never saved. Known on the server only. */
    private boolean roams;

    public boolean roams() { return roams; }

    public void setRoams() { roams = true; }

    @Override
    public boolean shouldBeSaved() { return !roams && standsFor == null && aboard == null && !dev.primordia.neoforge.civ.war.Armies.madeHere(this) && !dev.primordia.neoforge.civ.rival.RivalCityWorld.performs(this) && super.shouldBeSaved(); }

    /** A rider who leaves the game leaves it here, rather than taking it along in their own file. */
    @Override
    public boolean hasExactlyOnePlayerPassenger() { return !roams && super.hasExactlyOnePlayerPassenger(); }

    @Override
    protected boolean canAddPassenger(net.minecraft.world.entity.Entity passenger) { return roams || super.canAddPassenger(passenger); }

    @Override
    protected net.minecraft.world.phys.Vec3 getPassengerAttachmentPoint(net.minecraft.world.entity.Entity passenger, net.minecraft.world.entity.EntityDimensions size, float scale) {
        var at = super.getPassengerAttachmentPoint(passenger, size, scale);
        return isGiant() ? at.add(dev.primordia.neoforge.voyage.PlanetGiants.seat(this, getPassengers().indexOf(passenger))) : at;
    }

    @Override
    public net.minecraft.world.phys.Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return isGiant() ? dev.primordia.neoforge.voyage.PlanetGiants.beside(this, passenger) : super.getDismountLocationForPassenger(passenger);
    }

    /** A Burrowing Giant (server): one of the diggers of the caves, grown huge. */
    public boolean burrows() { return isGiant() && wildMark != null && wildMark.niche.equals(dev.primordia.core.progress.GiantRules.DIGGERS); }

    /** The way a roaming giant is heading (not saved). */
    public float giantHeading = Float.NaN;

    /** Makes this wild creature an alpha or apex: bigger and tougher, named for it, at full health. */
    public void setRank(dev.primordia.core.progress.StageGoals.Rank rank) {
        entityData.set(RANK, rank.ordinal());
        if (genome != null) {
            applyGenome(genome);
            setHealth(getMaxHealth());
        }
        if (rank != dev.primordia.core.progress.StageGoals.Rank.NORMAL) setPersistenceRequired();
    }

    /** Befriended through the social path: joins the pack if there's room, otherwise stays wild but friendly. */
    public void befriendBy(ServerPlayer player) {
        if (dev.primordia.neoforge.home.HomeFindWork.guard(this)) { // a find's guard is settled, not led away
            setTarget(null);
            level().broadcastEntityEvent(this, (byte) 7);
            return;
        }
        if (dev.primordia.neoforge.social.Belongs.toSomebody(this)) { // won with its tribe or city, never one by one
            dev.primordia.neoforge.social.Belongs.refuse(player, this, false);
            return;
        }
        if (isKnockedOut()) comeRound(dev.primordia.core.companion.WeaponRules.JOINS_AT);
        if (isApex()) {
            // An apex can't be led, but a calmed one accepts you and its species with it. Once only per player.
            if (guarding.contains(player.getUUID())) return;
            setTarget(null);
            level().broadcastEntityEvent(this, (byte) 7);
            playSound(PrimordiaSounds.MILESTONE.get(), 1.0f, 0.7f);
            dev.primordia.neoforge.util.Notify.event(player, "pack", genome(), Notify.text("entity.creature_entity.calmed_accepts", getName().getString()).withStyle(net.minecraft.ChatFormatting.GOLD));
            dev.primordia.neoforge.progress.Goals.apexDealt(player, this, "calmed");
            dev.primordia.neoforge.progress.Goals.apexCalmed(player, this);
            guarding.add(player.getUUID());
            if (apexBar != null) apexBar.removePlayer(player);
            return;
        }
        if (isAlpha()) dev.primordia.neoforge.progress.Goals.alphaDealt(player, this);
        int max = packLimit(player);
        boolean full = packSize(player) >= max;
        if (full && !Nests.hasRoom(player)) {
            player.displayClientMessage(Notify.text("entity.creature_entity.impressed_but_pack_full", getName().getString(), max), true);
            level().broadcastEntityEvent(this, (byte) 7);
            return;
        }
        tame(player);
        dev.primordia.neoforge.nest.BoxMarks.joined(this);
        // Joining your pack, you learn a part of it; then it moults one every few days while fed (loot, step 2).
        dev.primordia.neoforge.remains.BodyStudy.shed(player, this);
        moultDay = dev.primordia.neoforge.clock.WorldClock.day(player.server);
        fedSinceMoult = false;
        setOrder(Order.FOLLOW);
        setTarget(null);
        getNavigation().stop();
        level().broadcastEntityEvent(this, (byte) 7);
        playSound(PrimordiaSounds.REWARD_CHIME.get(), 0.8f, 1.2f);
        for (var p : genome.parts()) if (Progression.bodiesTeach(p.partId())) Progression.unlockPart(player, p.partId());
        Progression.learnPattern(player, genome());
        if (full) dev.primordia.neoforge.nest.WhoRests.ask(player, this);
        else dev.primordia.neoforge.util.Notify.event(player, "pack", genome(), Notify.text("entity.creature_entity.has_befriended", getName().getString()).withStyle(net.minecraft.ChatFormatting.GREEN));
    }

    /**
     * A fight that began before the other side became a friend stops here. Targets picked by the goals already skip
     * friends, but a target set earlier (a wild creature that was then befriended, raid survivors who joined, a rival
     * that became an ally) used to be chased until one of them died, because Minecraft never checks a target again.
     */
    private void dropFriendlyTarget() {
        LivingEntity t = getTarget();
        if (t == null || !t.isAlive()) return;
        if (isAlliedTo(t) || t.isAlliedTo(this) || dev.primordia.neoforge.tribe.Alliances.standsWith(this, t)) {
            setTarget(null);
            if (getLastHurtByMob() == t) setLastHurtByMob(null); // or the hurt-by goal picks it straight back up
        }
    }

    /** Records that this player impressed it. Returns false if they already had (then the Impress pays nothing). */
    public boolean markImpressedBy(java.util.UUID player) {
        return impressedBy.add(player);
    }

    public boolean wasImpressedBy(java.util.UUID player) {
        return impressedBy.contains(player);
    }

    /** True if the player could take one more creature in now: room in the pack, or a Nest with room. */
    public static boolean hasRoomFor(ServerPlayer player) {
        return packSize(player) < packLimit(player) || Nests.hasRoom(player);
    }

    /** Pack size allowed by your evolution level, never above the server's cap. */
    public static int packLimit(ServerPlayer player) {
        int byLevel = dev.primordia.core.progress.DnaRewards.packSlots(dev.primordia.neoforge.data.Evolution.get(player).level())
                + dev.primordia.core.progress.Instincts.bonusPackSlots(dev.primordia.neoforge.progress.LoopGoals.bondedCount(player));
        return Math.min(byLevel, dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.MAX_PACK));
    }

    /** The wild herd nest this creature was raised at (null if none): it stays near it and defends it. */
    @Nullable private BlockPos homeNest;

    /** Set on wild creatures the spawner made: they are removed when nobody is around (see WildSpawner). */
    @Nullable private dev.primordia.neoforge.wild.spawn.WildMark wildMark;

    @Nullable public dev.primordia.neoforge.wild.spawn.WildMark wildMark() { return wildMark; }

    public void setWildMark(@Nullable dev.primordia.neoforge.wild.spawn.WildMark mark) {
        wildMark = mark;
        if (mark != null) dwelling = dev.primordia.core.dwell.Dwelling.of(mark.context);
        applyMoveMode();
    }

    /** Where it is at home: its niche's place, and for good, whoever it joins later. Known to the server only. */
    private dev.primordia.core.dwell.Dwelling dwelling = dev.primordia.core.dwell.Dwelling.LAND;

    public dev.primordia.core.dwell.Dwelling dwelling() { return dwelling; }

    public void setDwelling(dev.primordia.core.dwell.Dwelling at) {
        dwelling = at;
        applyMoveMode();
    }

    /** At home in the water, wild or owned: it swims freely, never drowns and doesn't stroll ashore by itself. */
    public boolean livesInWater() { return dwelling == dev.primordia.core.dwell.Dwelling.WATER || reefHome; }

    /** Lives at a Reef Nest and breathes there, wherever it was born: it swims like one born to the water. Never saved: its Nest says so. */
    private boolean reefHome;

    /** Its Nest says whether it stands on the seabed ({@link NestKeeping#check}), or its tribe whether its camp does. */
    public void setReefHome(boolean reef) {
        boolean now = reef && elements.breathesInWater();
        if (now == reefHome) return;
        reefHome = now;
        applyMoveMode();
    }

    /** A wild wader, or one that was. */
    boolean wades() { return wildMark != null && wildMark.amphibious; }

    /** Wild waders and everything at home in the water move on land and in water in one, the way an axolotl or frog does. */
    public boolean isAmphibious() { return livesInWater() || wildMark != null && wildMark.amphibious || dives; }

    /**
     * It goes under for its fight and swims at any depth: the Tidecrown Elder while it is an apex, and a companion with a swim part
     * for as long as the boss it fights is one that has been under water. Not saved: it is looked up again.
     */
    private boolean dives;

    /** Whether it has gone under for its fight. */
    public boolean dives() { return dives; }

    private void divesOrNot() {
        CreatureEntity boss = packFight.boss();
        boolean now = rush.elder() || boss != null && has(Abilities.SWIM) && (dives || boss.isUnderWater());
        if (now && isTame()) setAirSupply(getMaxAirSupply()); // it holds its breath for the fight
        if (now == dives) return;
        dives = now;
        applyMoveMode();
    }

    /** A wild school: lives in the water full time and swims back if beached. */
    public boolean isAquatic() { return wildMark != null && wildMark.aquatic() && !isTame() && groupOwner == null; }

    /**
     * Swaps pathfinding to match the movement mode, as a drowned does: amphibious creatures path through water and
     * swim with smooth turns; everything else keeps ground pathfinding.
     */
    /** Ground navigation that suits big bodies: wider node reach and straight lines where the body fits (see {@link WideGroundNavigation}). */
    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new WideGroundNavigation(this, level);
    }

    /** The navigation that moves this creature, whatever it rides (compare {@code getNavigation}). */
    net.minecraft.world.entity.ai.navigation.PathNavigation ownNavigation() { return navigation; }

    /** How high a swimmer steps on land. */
    private static final double SWIMMER_STEP = 1.0;

    private void applyMoveMode() {
        boolean amph = isAmphibious();
        if (amph && !(navigation instanceof net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation)) {
            navigation = new net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation(this, level());
            moveControl = new SwimControl(this);
            setPathfindingMalus(PathType.WATER, 0.0f);
            // A swimmer's move control never jumps, so ashore it steps up a block, as a frog does.
            if (getAttributeBaseValue(Attributes.STEP_HEIGHT) < SWIMMER_STEP) setBase(Attributes.STEP_HEIGHT, SWIMMER_STEP);
        } else if (!amph && navigation instanceof net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation) {
            navigation = createNavigation(level());
            navigation.setCanFloat(true); // FloatGoal told only the navigation it was made with
            if (getAttributeBaseValue(Attributes.STEP_HEIGHT) == SWIMMER_STEP) setBase(Attributes.STEP_HEIGHT, Attributes.STEP_HEIGHT.value().getDefaultValue());
            moveControl = new net.minecraft.world.entity.ai.control.MoveControl(this);
            setPathfindingMalus(PathType.WATER, has(Abilities.SWIM) ? 0.0f : 8.0f);
        }
        shunLand();
    }

    /** A wild school that can't live ashore doesn't run, wander or give way up the beach; one washed up still finds its way back. */
    private void shunLand() {
        setPathfindingMalus(PathType.WALKABLE, isAquatic() && !elements.canStay(dev.primordia.core.dwell.Dwelling.LAND) ? 8.0f : 0.0f);
    }

    /** Blocks a second it swims at when it is going somewhere, or 0 for as fast as a land animal does, well under one. Not saved. */
    private double swimPace;

    /** For one on the march, which would take half a minute over a river. */
    public void setSwimPace(double blocksPerSecond) { swimPace = blocksPerSecond; }

    /** In water an amphibious body swims freely (no sinking), as an axolotl does. */
    @Override
    public void travel(net.minecraft.world.phys.Vec3 input) {
        if (!level().isClientSide) dev.primordia.neoforge.wild.SeaCurrents.carry(this);
        if (isAmphibious() && isControlledByLocalInstance() && isInWater()) {
            moveRelative(getSpeed(), input);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.9));
        } else {
            letGo();
            // What it falls short of its pace: water keeps four fifths of a push each tick, so that a steady one carries it five times as far.
            if (swimPace > 0 && input.z > 0 && isControlledByLocalInstance() && isInWater())
                moveRelative((float) Math.max(0, swimPace / 20 / 5 - 0.02 * Math.min(1, input.length())), new net.minecraft.world.phys.Vec3(0, 0, 1));
            super.travel(input);
            // One who climbs goes straight up: what sped it along the wall would take it under whatever hangs over beside it.
            if (scrambles && !onGround() && horizontalCollision) setDeltaMovement(0, getDeltaMovement().y, 0);
        }
    }

    /** The goal selector, for tests and commands that look up a goal. */
    public net.minecraft.world.entity.ai.goal.GoalSelector goals() { return goalSelector; }

    /** Game time until which this wild creature stays awake after an alarm (not saved). */
    private long awakeUntil;

    public long awakeUntil() { return awakeUntil; }

    public void setAwakeUntil(long t) {
        awakeUntil = Math.max(awakeUntil, t);
        if (activity() == dev.primordia.core.anim.Activity.REST && !isTame()) setActivity(dev.primordia.core.anim.Activity.NONE);
    }

    /** A wild creature lying asleep in its herd's rest (see HerdRhythmGoal). */
    public boolean isAsleep() {
        return !isTame() && groupOwner == null && activity() == dev.primordia.core.anim.Activity.REST;
    }

    /** Someone fed, groomed or impressed this wild creature: keep it a few days even if it was spawned to rotate. */
    public void remember() {
        if (wildMark != null && !level().isClientSide)
            wildMark.rememberedUntil = level().getGameTime() + dev.primordia.core.wild.spawn.SpawnerRules.REMEMBER_TICKS;
    }

    /** Whether any player has impressed it. */
    public boolean impressedByAnyone() { return !impressedBy.isEmpty(); }

    @Nullable public BlockPos homeNest() { return homeNest; }

    /** Makes this wild creature a member of the herd at {@code nest}: it wanders no further than the home radius. */
    public void setHomeNest(@Nullable BlockPos nest) {
        homeNest = nest == null ? null : nest.immutable();
        if (homeNest != null) restrictTo(homeNest, dev.primordia.core.wild.HerdNestRules.HOME_RADIUS);
        else clearRestriction();
    }

    /** True if this wild herd member stands its ground against {@code p} because its nest is close and p is unwelcome there. */
    public boolean defendsHomeAgainst(LivingEntity e) {
        if (homeNest == null || isTame() || !(e instanceof ServerPlayer p) || p.gameMode.isCreative() || p.isSpectator()) return false;
        if (!dev.primordia.core.wild.HerdNestRules.inTerritory(p.distanceToSqr(homeNest.getX() + 0.5, homeNest.getY(), homeNest.getZ() + 0.5))) return false;
        return dev.primordia.neoforge.wild.HerdNests.welcome(p, dev.primordia.neoforge.social.Social.species(this))
                == dev.primordia.core.wild.HerdNestRules.Welcome.DEFEND;
    }

    /** A befriended herd member leaves its nest behind and follows you. */
    @Override
    public void tame(Player player) {
        super.tame(player);
        if (homeNest != null) setHomeNest(null);
        if (!level().isClientSide) celebrate();
        if (!level().isClientSide && player instanceof ServerPlayer sp && genome != null) { // plan A2: show its move on befriending
            var sig = signature();
            dev.primordia.neoforge.util.Notify.event(sp, "pack", genome(), Notify.text("entity.creature_entity.signature_move", getName().getString(), sig.displayName, sig.effect)
                    .withStyle(net.minecraft.ChatFormatting.GOLD));
        }
    }

    /** How far this creature flees from a player, by that player's reputation with its species. */
    private boolean shouldFlee(LivingEntity e) {
        if (!(e instanceof ServerPlayer p)) return false;
        float flee = fleeDistance(p);
        return flee > 0 && distanceTo(p) < flee;
    }

    /**
     * How close this wild creature lets that player come before it shies away (0 = it doesn't): by the player's
     * standing with its species and by how they come (sneaking and offering food it eats bring them closer,
     * sprinting keeps them further off).
     */
    public float fleeDistance(ServerPlayer p) {
        if (p.gameMode.isCreative() || p.isSpectator() || impress.isWith(p)) return 0;
        if (defendsHomeAgainst(p)) return 0; // no running from an intruder at the nest
        if (dev.primordia.neoforge.progress.HerdGrazing.blendsIn(p, this)) return 0; // a herbivore grazing with the herd
        if (isAsleep() && !dev.primordia.core.wild.spawn.HerdRhythm.notices(false, p.isCrouching(), distanceTo(p))) return 0;
        float flee = dominatedBy(p) ? dev.primordia.core.progress.CreatureGoals.DOMINATED_FLEE
                : isWildHerbivore() ? bandFor(p).fleeDistance() : 0;
        return flee * (float) dev.primordia.core.social.Approach.factor(p.isCrouching(), p.isSprinting(), offersFood(p));
    }

    /** True if that player is holding out food this creature eats. */
    public boolean offersFood(Player p) {
        ItemStack held = p.getMainHandItem();
        return genome != null && held.has(DataComponents.FOOD) && diet().accepts(isMeat(held));
    }

    /** What this wild creature remembers of each player it has met ({@link dev.primordia.core.social.Memory}); saved. */
    private final java.util.Map<java.util.UUID, Integer> memory = new java.util.HashMap<>();
    /** Game time from which it can be petted again (not saved). */
    public long petReadyAt;

    public int memoryOf(Player p) { return memory.getOrDefault(p.getUUID(), 0); }

    public void setMemoryOf(Player p, int value) {
        if (value == 0) memory.remove(p.getUUID());
        else memory.put(p.getUUID(), value);
    }

    /** How this one creature treats that player: its species' band, shifted by what it remembers of them itself. */
    public dev.primordia.core.social.Reputation.Band bandFor(ServerPlayer p) {
        return dev.primordia.core.social.Memory.seenAs(dev.primordia.neoforge.social.Social.band(p, this), memoryOf(p));
    }

    /** Players this wild creature has warned and turned on, with the game time it forgets at (not saved). */
    private final java.util.Map<java.util.UUID, Long> provoked = new java.util.HashMap<>();

    /** Its warning was ignored: it goes for that player for a while without warning again. */
    public void provoke(Player p) {
        provoked.put(p.getUUID(), level().getGameTime() + dev.primordia.core.social.Approach.PROVOKED_TICKS);
    }

    public boolean provokedBy(Player p) {
        Long until = provoked.get(p.getUUID());
        if (until != null && until <= level().getGameTime()) provoked.remove(p.getUUID());
        return provoked.containsKey(p.getUUID());
    }

    /** True if this creature would turn on that player now but owes them a warning first (see WarnGoal). */
    public boolean warnsBeforeAttacking(ServerPlayer p) {
        return attacksOnSight(p) && dev.primordia.core.social.Approach.warns(bandFor(p), isApex() || isGiant());
    }

    /** What the hunting goal asks: a threat in range that it either never warns or has already warned. */
    private boolean attacksNow(LivingEntity e) {
        return attacksOnSight(e) && elements.hunts(e) && e instanceof ServerPlayer p && (!warnsBeforeAttacking(p) || provokedBy(p));
    }

    /** True if this wild creature's species is Dominated by that player (alphas and apexes don't back down). */
    public boolean dominatedBy(LivingEntity e) {
        return e instanceof Player p && !isTame() && !isAlpha() && !isApex() && !isGiant()
                && dev.primordia.neoforge.progress.LoopGoals.bond(p, this) == dev.primordia.core.progress.CreatureGoals.Bond.DOMINATED;
    }

    /** Meat-eaters attack players whose reputation with their species is low. */
    public boolean attacksOnSight(LivingEntity e) {
        if (roams || presence() || arena != null && (arena.befriending() || !arena.apexSees()) || !(e instanceof ServerPlayer p) || p.gameMode.isCreative() || p.isSpectator() || isTame() || impress.isWith(p) || isCalm() || guards(p)) return false;
        if (groupOwner != null || dev.primordia.neoforge.progress.Crowns.spares(this, p)) return false; // a tribe's or city's own fight when their people do, not as wild hunters
        if (!isApex() && dominatedBy(p)) return false;
        if (isAsleep() && !dev.primordia.core.wild.spawn.HerdRhythm.notices(false, p.isCrouching(), distanceTo(p))) return false;
        if (defendsHomeAgainst(p)) return true; // every herd member, plant-eaters too, defends its nest
        var band = bandFor(p);
        double range = band.attackRange();
        if (isGiant() && isAquatic()) return false; // a Drifting Giant hunts nobody
        if (isGiant()) { // a giant goes for any stranger close by, but never notices one sneaking past
            return !dev.primordia.neoforge.tribe.TribeGiants.charmed(this) && dev.primordia.core.progress.GiantRules.notices(band == dev.primordia.core.social.Reputation.Band.ALLIED, p.isCrouching(), distanceTo(p));
        } else if (isApex()) { // the apex defends its lair from anyone who isn't a friend of its biome
            range = band == dev.primordia.core.social.Reputation.Band.ALLIED || band == dev.primordia.core.social.Reputation.Band.FRIENDLY ? 0 : 16;
            if (arena != null) range = ARENA_RANGE; // they came to fight it
            // A planet's apex lets anyone near who has surveyed all its species, so they can show it their light.
            if (dev.primordia.neoforge.voyage.PlanetLife.isApex(this)) range = dev.primordia.neoforge.voyage.PlanetLife.mayCalm(p, this) ? 0 : 16;
        } else if (!diet().eatsMeat()) return false;
        else if (wildMark != null && wildMark.context == dev.primordia.core.wild.spawn.Niche.Context.CAVE) {
            var way = dev.primordia.neoforge.wild.DeepLives.way(this);
            if (way == dev.primordia.core.wild.DeepLife.Way.LISTEN) return wantsAsPrey(p) && dev.primordia.neoforge.wild.DeepLives.hears(this, p);
            if (way == dev.primordia.core.wild.DeepLife.Way.DIG || dev.primordia.core.wild.DeepLife.hangs(way) && isHanging()) return false; // it runs, or waits for them to come under
            // It is always night down there.
            range = nightRange(p, band) * (dev.primordia.neoforge.wild.DeepLives.lit(p) ? dev.primordia.core.wild.DeepLife.LIT_NOTICED : 1);
        } else if (level().dimensionType().hasSkyLight() && level().isNight()) {
            // Predators are bolder at night: further on wary or hostile players, and close up on neutral ones.
            range = nightRange(p, band);
        }
        range *= dev.primordia.neoforge.worldgen.PlanetWeathers.sight(level(), getX(), getZ()); // fog: it comes twice as near before it is seen, and sees half as far
        return range > 0 && distanceTo(p) < range;
    }

    /** How far an apex sees in its arena: all of it. */
    private static final double ARENA_RANGE = 96;

    /** How near a meat-eater lets a player come by night. */
    private static double nightRange(ServerPlayer p, dev.primordia.core.social.Reputation.Band band) {
        return band == dev.primordia.core.social.Reputation.Band.NEUTRAL
                ? (dev.primordia.core.progress.Instincts.feared(dev.primordia.neoforge.progress.LoopGoals.bondedCount(p)) ? 0
                        : dev.primordia.core.progress.Instincts.NIGHT_NEUTRAL_RANGE)
                : band.attackRange() * dev.primordia.core.progress.Instincts.NIGHT_RANGE;
    }

    /** Whether a hunter of the caves would go for a player at all: anyone its species has nothing against, unless they are feared. */
    public boolean wantsAsPrey(Player e) {
        return diet().eatsMeat() && e instanceof ServerPlayer p && !p.gameMode.isCreative() && !p.isSpectator() && p.isAlive() && !impress.isWith(p) && !isCalm()
                && !dominatedBy(p) && nightRange(p, bandFor(p)) > 0 && !dev.primordia.neoforge.progress.Crowns.spares(this, p);
    }

    /** Whether a shy creature, whatever it eats, runs from a player at this distance. */
    public boolean shiesFrom(ServerPlayer p) {
        if (p.gameMode.isCreative() || p.isSpectator() || impress.isWith(p) || offersFood(p)) return false;
        return distanceTo(p) < bandFor(p).fleeDistance() * dev.primordia.core.social.Approach.factor(p.isCrouching(), p.isSprinting(), false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new dev.primordia.neoforge.civ.vehicle.Drivers.BoardGoal(this)); // to the vehicle it was asked to drive
        goalSelector.addGoal(1, new FloatGoal(this) {
            @Override
            public boolean canUse() { return !livesInWater() && !dives && super.canUse(); } // they swim at any depth
        });
        goalSelector.addGoal(1, new LairLife.HomeGoal(this)); // an apex at home rests and prowls inside its ring
        goalSelector.addGoal(7, new dev.primordia.neoforge.wild.spawn.WaterLifeGoal(this));
        goalSelector.addGoal(6, new dev.primordia.neoforge.wild.spawn.GliderGoal(this));
        goalSelector.addGoal(5, new dev.primordia.neoforge.wild.spawn.RoofGoal(this));
        // Vanilla sits a tame mob whose owner is missing. A group's creature (a tribe member) has no player owner, so
        // it sits only when told to.
        goalSelector.addGoal(2, new SitWhenOrderedToGoal(this) {
            @Override
            public boolean canUse() {
                return groupOwner != null ? isOrderedToSit() && onGround() && !isInWaterOrBubble() : super.canUse();
            }
        });
        // Wild herbivores keep their distance from players until befriended.
        // Wild herbivores keep their distance, further from players their species distrusts.
        // Any wild creature of a species you dominate keeps away too (alphas and apexes stand their ground).
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Player.class, e -> isWildHerbivore() || dominatedBy(e), 24.0f, 1.0, 1.3,
                this::shouldFlee));
        // Wild creatures run from a roaming giant (pack creatures stand by you).
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, CreatureEntity.class, dev.primordia.core.progress.GiantRules.FLEE_RANGE, 1.1, 1.4,
                e -> e instanceof CreatureEntity c && (c.isGiant() && !c.isAquatic() || dev.primordia.neoforge.wild.events.WildEventDirector.isEventCreature(c))
                        && !isGiant() && !isTame() && !dev.primordia.neoforge.wild.events.WildEventDirector.isEventCreature(this)));
        // Rain sends a herd under cover and its young into a huddle; a lightning strike or falling stars send it running.
        goalSelector.addGoal(4, new dev.primordia.neoforge.wild.events.HerdWeatherGoal(this));
        // Hatchlings keep away from monsters (Spore: babies flee danger and don't fight back).
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Monster.class, 10.0f, 1.0, 1.3, e -> isBaby()));
        // The wild food chain: a herd that hears the alarm runs together, and a hungry meat-eater stalks other herds.
        goalSelector.addGoal(3, new dev.primordia.neoforge.wild.HerdFleeGoal(this));
        goalSelector.addGoal(2, new dev.primordia.neoforge.nest.EggThieves.ThiefGoal(this)); // nothing else takes its mind off an egg
        goalSelector.addGoal(2, new AnswerGoal(this)); // out of the way of a wind-up, or braced for it
        goalSelector.addGoal(3, new RetreatGoal(this)); // a badly hurt companion falls back to its owner
        goalSelector.addGoal(3, new ShooterGoal(this)); // with a ranged part: keep a distance and a clear line
        goalSelector.addGoal(3, new PlaceGoal(this)); // its place around a boss
        goalSelector.addGoal(4, new StalkGoal(this)); // low and still while its owner stalks
        goalSelector.addGoal(4, new AlertGoal(this)); // stares at danger its owner hasn't noticed
        goalSelector.addGoal(4, new WindupMeleeGoal(this, 1.2, true));
        goalSelector.addGoal(6, new dev.primordia.neoforge.wild.HuntGoal(this));
        // Towards players: a warning before it turns on you, and the curious ones come over to look.
        goalSelector.addGoal(3, new dev.primordia.neoforge.social.WarnGoal(this));
        goalSelector.addGoal(6, new dev.primordia.neoforge.social.CuriousGoal(this));
        goalSelector.addGoal(2, new dev.primordia.neoforge.social.TouchGoal(this)); // a new friend comes to touch heads
        goalSelector.addGoal(5, new dev.primordia.neoforge.social.HangBackGoal(this)); // while someone befriends another of them
        // A wild herd's young keep to a grown member and play.
        goalSelector.addGoal(6, new dev.primordia.neoforge.wild.YoungGoal(this));
        goalSelector.addGoal(5, new dev.primordia.neoforge.social.EatOfferingGoal(this));
        goalSelector.addGoal(5, new net.minecraft.world.entity.ai.goal.BreedGoal(this, 1.0));
        // Jobs (builder, gatherer, guard) run at priority 5 and keep a working creature from following.
        dev.primordia.neoforge.work.WorkGoals.add(this, goalSelector, targetSelector);
        dev.primordia.neoforge.tribe.TribeGoals.add(this, goalSelector, targetSelector);
        goalSelector.addGoal(5, new CreatureElements.WaitGoal(this)); // out of its element too long, it waits at the edge
        goalSelector.addGoal(5, new GiveRoomGoal(this)); // out of its owner's way while they work
        goalSelector.addGoal(5, new MannerGoal(this)); // each walks with its owner in its own way
        goalSelector.addGoal(6, new FollowOwnerGoal(this, 1.0, (float) CompanionRules.CATCH_UP_FROM, 2.0f) {
            /** Left behind, it runs until it is with its owner again. */
            @Override
            public void tick() {
                super.tick();
                getNavigation().setSpeedModifier(getTarget() == null ? CompanionRules.catchUp(getAttributeValue(Attributes.MOVEMENT_SPEED)) : 1);
            }

            // A creature living at its Nest stays there (the Nest order), and so does a tribe's or town's member.
            @Override
            public boolean canUse() { return followsOwner() && holdAt == null && !elements.waits() && super.canUse(); }

            @Override
            public boolean canContinueToUse() { return followsOwner() && holdAt == null && !elements.waits() && super.canContinueToUse(); }
        });
        goalSelector.addGoal(7, new net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal(this, 1.0) { // herd members head home
            @Override
            public boolean canUse() { return !marches() && super.canUse(); }

            @Override
            public boolean canContinueToUse() { return !marches() && super.canContinueToUse(); }
        });
        goalSelector.addGoal(6, new dev.primordia.neoforge.progress.Giants.RoamGoal(this));
        goalSelector.addGoal(6, new dev.primordia.neoforge.progress.Giants.DriftGoal(this));
        goalSelector.addGoal(6, new dev.primordia.neoforge.progress.Giants.UnderGoal(this));
        // Wild herds live a day (forage, drink, gather, sleep) instead of wandering at random; owned creatures stroll.
        goalSelector.addGoal(7, new dev.primordia.neoforge.wild.spawn.HerdRhythmGoal(this));
        // Not while it waits at the edge of its element: a stroll along the bank would have it slip back in.
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8) {
            @Override
            public boolean canUse() {
                return !elements().waits() && !roams && !(livesInWater() && isInWater()) && !dev.primordia.neoforge.wild.spawn.HerdRhythmGoal.livesFree(CreatureEntity.this) && super.canUse();
            }

            /** One of a player's pack doesn't stroll into their view, nor through it, by the way it would really walk: a wall can lead it there. */
            @Override
            protected net.minecraft.world.phys.Vec3 getPosition() {
                var to = super.getPosition();
                if (to == null || !ownCompanion() || !(getOwner() instanceof Player p)) return to;
                var path = getNavigation().createPath(to.x, to.y, to.z, 1); // as moveTo will
                if (path == null) return null;
                double[] way = new double[2 + 2 * path.getNodeCount()];
                way[0] = getX() - p.getX();
                way[1] = getZ() - p.getZ();
                for (int i = 0; i < path.getNodeCount(); i++) {
                    var at = path.getEntityPosAtNode(CreatureEntity.this, i);
                    way[2 + 2 * i] = at.x - p.getX();
                    way[3 + 2 * i] = at.z - p.getZ();
                }
                return dev.primordia.core.companion.CompanionRules.crossesView(p.getYRot(), way) ? null : to;
            }
        });
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new OwnerHurtByTargetGoal(this));
        targetSelector.addGoal(1, new ApexGuardGoal(this));
        targetSelector.addGoal(2, new OwnerHurtTargetGoal(this) {
            @Override
            public boolean canUse() { return !PackStalk.waits(CreatureEntity.this) && super.canUse(); } // out of a stalk each picks its own moment
        });
        targetSelector.addGoal(2, new DefendTeammateGoal(this));
        targetSelector.addGoal(3, new HurtByTargetGoal(this));
        // Hunt order: go after hostile mobs nearby (not creepers, like a wolf). The Nest order guards its Nest from them.
        targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Monster.class, 10, true, false,
                e -> (isTame() && order == Order.HUNT && !isDowned() && !(e instanceof Creeper) && !PackStalk.leaves(this, e)) || NestKeeping.guards(this, e)) {
            /** Vanilla fixes how far it notices when the goal is made, before the creature has its parts: a hunter goes by its own senses. */
            @Override
            protected void findTarget() {
                targetConditions.range(order == Order.HUNT ? getFollowDistance() : dev.primordia.core.part.Stats.BASE.perception());
                super.findTarget();
            }
        });
        // Wild meat-eaters sometimes hunt animals; a city's people and soldiers, wild by that name too, don't.
        targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Player.class, 20, true, false, this::attacksNow));
        targetSelector.addGoal(5, new NearestAttackableTargetGoal<>(this, Animal.class, 200, true, false,
                e -> (!isTame() && groupOwner == null && !roams && (isGiant() ? !isAquatic() : diet().eatsMeat()) && !(e instanceof CreatureEntity)
                        && !(isGiant() && (dev.primordia.neoforge.tribe.TribeGiants.charmed(this) || dev.primordia.neoforge.tribe.TribeGiants.byCamp((ServerLevel) level(), e.getX(), e.getZ()))))
                        || NestKeeping.guards(this, e))); // Nest order: raiders at its Nest
    }

    public boolean isWildHerbivore() {
        // Raiders (0.11.0) come for the Nest's food instead of keeping their distance.
        return !isTame() && !isApex() && !isGiant() && genome != null && diet() == Diet.HERBIVORE
                && !getTags().contains(dev.primordia.neoforge.nest.Raids.RAIDER_TAG);
    }

    // ---- genome ------------------------------------------------------------------------------------------

    public Optional<Genome> genome() {
        return Optional.ofNullable(genome);
    }

    /** Server side: replace the genome, re-sync it and recompute stats. Its first body starts at full health. */
    public void setGenome(Genome g) {
        boolean first = genome == null;
        encode(g);
        applyGenome(g);
        if (first && !level().isClientSide) setHealth(getMaxHealth());
        // The design goes out now; the key follows with the next entity data sync, so clients already have it.
        if (!level().isClientSide) dev.primordia.neoforge.species.GenomeSync.changed(this);
    }

    private void encode(Genome g) {
        GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, g).result().ifPresent(tag -> {
            if (tag instanceof CompoundTag ct) {
                genomeTag = ct;
                entityData.set(GENOME_KEY, dev.primordia.neoforge.species.GenomeSync.key(ct));
            }
        });
    }

    /** The genome's content key, shared by every creature with the same design (0 = none yet). */
    public long genomeKey() { return entityData.get(GENOME_KEY); }

    /** Server: the encoded genome. */
    public CompoundTag genomeTag() { return genomeTag; }

    /** Server: players whose client currently tracks this creature. */
    public Set<ServerPlayer> watchers() { return watchers; }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        watchers.add(player);
        dev.primordia.neoforge.species.GenomeSync.ensureSent(player, this);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        watchers.remove(player);
    }

    /** Client: picks up the design for the synced key once it has arrived. */
    public void resolveClientGenome() {
        long key = genomeKey();
        if (key == 0 || key == resolvedKey) return;
        Genome g = dev.primordia.neoforge.species.ClientGenomes.get(key);
        if (g == null) return;
        resolvedKey = key;
        // A title given before it joined the world comes before its design, and its species' name must not take that one's place: a colosseum's fighters were all called Belarsa.
        Component told = getCustomName();
        applyGenome(g);
        if (told != null) setCustomName(told);
    }

    private void applyGenome(Genome g) {
        this.genome = g;
        this.rig = null; // rebuilt lazily on the client
        showName(); // its own name if it has one, else its species (micro-swimmers by their design)
        if (!level().isClientSide) applyStats(StatCalculator.profile(g, PartDataLoader.INSTANCE));
        refreshDimensions();
    }

    /** A player's own creature, not a tribe's or a town's: it keeps its wild health and grows with its owner. */
    public boolean ownCompanion() { return isTame() && groupOwner == null; }

    @Override
    protected void applyTamingSideEffects() {
        super.applyTamingSideEffects();
        if (!level().isClientSide && genome != null) applyStats(StatCalculator.profile(genome, PartDataLoader.INSTANCE));
    }

    private void applyStats(CreatureProfile p) {
        abilities = Set.copyOf(p.abilities());
        abilityLevels = p.abilityLevels();
        if (genome != null) fight = dev.primordia.core.companion.MoveRules.Body.of(genome, PartDataLoader.INSTANCE);
        setPathfindingMalus(PathType.WATER, has(Abilities.SWIM) || isAmphibious() ? 0.0f : 8.0f);
        shunLand();
        // A native walks through fire as if it weren't there; anything else keeps the vanilla dread of it.
        setPathfindingMalus(PathType.DANGER_FIRE, heatproof ? 0.0f : 8.0f);
        setPathfindingMalus(PathType.DAMAGE_FIRE, heatproof ? 0.0f : 16.0f);
        Stats s = p.stats();
        setBase(Attributes.MAX_HEALTH, (isTame() && groupOwner != null ? s.health() : s.health() * dev.primordia.core.companion.CombatRules.WILD_HEALTH_MULTIPLIER)
                * (isBaby() ? dev.primordia.core.breeding.BreedingRules.HATCHLING_HEALTH : 1.0));
        setBase(Attributes.MOVEMENT_SPEED, s.speed());
        setBase(Attributes.ATTACK_DAMAGE, s.attack());
        setBase(Attributes.ARMOR, s.defence());
        setBase(Attributes.FOLLOW_RANGE, s.perception());
        setBase(Attributes.JUMP_STRENGTH, CompanionRules.creatureJump(s.jump()));
        var rank = rank();
        // Nether natives start at the alpha floor: the Nether is for a body that has been rebuilt once or twice.
        if (heatproof && rank == dev.primordia.core.progress.StageGoals.Rank.NORMAL && !isTame()) {
            setBase(Attributes.MAX_HEALTH, getAttributeBaseValue(Attributes.MAX_HEALTH) * dev.primordia.core.progress.StageGoals.Rank.ALPHA.healthMultiplier);
        }
        if (rank == dev.primordia.core.progress.StageGoals.Rank.ALPHA && !isTame()) {
            setBase(Attributes.MAX_HEALTH, getAttributeBaseValue(Attributes.MAX_HEALTH) * rank.healthMultiplier);
            setBase(Attributes.KNOCKBACK_RESISTANCE, 0.3);
        } else if (rank == dev.primordia.core.progress.StageGoals.Rank.APEX && !isTame()) {
            // The apex's numbers come from the gear-aware fight model, not from its parts.
            setBase(Attributes.MAX_HEALTH, dev.primordia.core.progress.StageGoals.APEX_HEALTH);
            setBase(Attributes.ATTACK_DAMAGE, arena == null || arena.step() == null ? dev.primordia.core.progress.StageGoals.APEX_ATTACK : arena.step().attack);
            setBase(Attributes.ARMOR, dev.primordia.core.progress.StageGoals.APEX_ARMOUR);
            setBase(Attributes.ARMOR_TOUGHNESS, dev.primordia.core.progress.StageGoals.APEX_TOUGHNESS);
            setBase(Attributes.KNOCKBACK_RESISTANCE, 0.9);
            setBase(Attributes.FOLLOW_RANGE, 24);
        } else if (rank == dev.primordia.core.progress.StageGoals.Rank.GIANT && !isTame()) {
            // A giant's fixed numbers are for the wild one only: one that ended up in a pack (older saves) uses its parts.
            // Like the apex, a giant's numbers are fixed rather than part-based (see GiantRules).
            setBase(Attributes.MAX_HEALTH, isAquatic() ? dev.primordia.core.progress.GiantRules.SEA_HEALTH : burrows() ? dev.primordia.core.progress.GiantRules.CAVE_HEALTH : dev.primordia.core.progress.GiantRules.HEALTH);
            setBase(Attributes.ATTACK_DAMAGE, dev.primordia.core.progress.GiantRules.ATTACK);
            setBase(Attributes.ARMOR, dev.primordia.core.progress.GiantRules.ARMOUR);
            setBase(Attributes.ARMOR_TOUGHNESS, dev.primordia.core.progress.GiantRules.TOUGHNESS);
            setBase(Attributes.KNOCKBACK_RESISTANCE, 1.0);
            setBase(Attributes.FOLLOW_RANGE, 20);
            setBase(Attributes.STEP_HEIGHT, 1.5);
            setBase(Attributes.MOVEMENT_SPEED, Math.max(0.2, Math.min(0.26, s.speed())));
        }
        setBase(Attributes.SCALE, isTame() && !isAlpha() ? 1.0 : rank.scale); // an alpha stays as large as you met it
        applyBond();
        temper.body(p);
    }

    private static final ResourceLocation LEVEL_ID = ResourceLocation.fromNamespaceAndPath("primordia", "owner_level");

    /**
     * A companion grows with its owner: more health and attack for each of their evolution levels ({@code Might.ownerBonus}).
     * The bonus is saved, so it stands while its owner is away. It keeps the share of health it had.
     */
    public void growWithOwner() {
        double bonus;
        if (!ownCompanion()) bonus = 0;
        else if (getOwner() instanceof ServerPlayer p) bonus = dev.primordia.core.companion.Might.ownerBonus(dev.primordia.neoforge.data.Evolution.get(p).level());
        else return;
        var health = getAttribute(Attributes.MAX_HEALTH);
        var old = health == null ? null : health.getModifier(LEVEL_ID);
        if (health == null || (old == null ? 0 : old.amount()) == bonus) return;
        float share = getHealth() / Math.max(1, getMaxHealth());
        for (var attr : java.util.List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
            var inst = getAttribute(attr);
            if (inst == null) continue;
            inst.removeModifier(LEVEL_ID);
            if (bonus > 0) inst.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(LEVEL_ID, bonus,
                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
        if (!isDowned()) setHealth(Math.max(1, share * getMaxHealth()));
    }

    /** Its Might as it stands: rank, bond and its owner's level are in its health and attack already (server). */
    public double might() {
        double m = dev.primordia.core.companion.Might.of(getMaxHealth(), getAttributeValue(Attributes.ATTACK_DAMAGE), getAttributeValue(Attributes.ARMOR),
                getAttributeValue(Attributes.ARMOR_TOUGHNESS), getAttributeBaseValue(Attributes.MOVEMENT_SPEED), 1, abilities);
        return weakness.applies() ? dev.primordia.core.companion.Might.hidden(m) : m;
    }

    private static final ResourceLocation BOND_ID = ResourceLocation.fromNamespaceAndPath("primordia", "bond");

    /** Call after the bond changes. */
    public void applyBond() {
        // Worlds from before 0.46.0: what a bond added unseen, its parts give now (BondGrowth).
        for (var attr : java.util.List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
            var inst = getAttribute(attr);
            if (inst != null) inst.removeModifier(BOND_ID);
        }
        setHealth(Math.min(getHealth(), getMaxHealth()));
    }

    private void setBase(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double v) {
        var inst = getAttribute(attr);
        if (inst != null) inst.setBaseValue(v);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (GENOME_KEY.equals(key) && level().isClientSide) resolveClientGenome();
        if (GROWTH.equals(key) || DATA_FLAGS_ID.equals(key) || TRIBE_TOOL.equals(key) || SETTLED.equals(key) || BELONGS.equals(key) || SQUAD_MARKS.equals(key))
            refreshDimensions(); // tamed, made chief, joined a settlement or a squad, or turned wild: the hitbox changes
        if (COMBAT.equals(key)) combatSince = tickCount;
        if (TALK.equals(key)) talkSince = tickCount;
        if (GIVEN_NAME.equals(key) && level().isClientSide && genome != null && !hasCustomName()) showName(); // the server says what it is called
    }

    /** A rival tribe's, a tribe's kin, or neither: synced, so the client never has to guess "Wild". */
    public dev.primordia.core.tribe.Belonging belonging() { return dev.primordia.core.tribe.Belonging.byId(entityData.get(BELONGS)); }

    /** Brings {@link #belonging()} up to date from the server's own records (rival mark, the tribe that keeps it). */
    public void refreshBelonging() {
        if (level().isClientSide) return;
        var b = dev.primordia.core.tribe.Belonging.of(dev.primordia.neoforge.tribe.RivalCamps.isRivals(this),
                groupOwner().filter(o -> o.kind() == dev.primordia.core.ownership.Owner.Kind.SETTLEMENT && getServer() != null
                        && dev.primordia.neoforge.tribe.TribeSavedData.get(getServer()).get(o.id()).isPresent()).isPresent());
        if (b.ordinal() != entityData.get(BELONGS)) entityData.set(BELONGS, (byte) b.ordinal());
        // It left its clothes with its tribe. A lord and a ruler belong to a city, not a tribe, and keep theirs.
        if (b == dev.primordia.core.tribe.Belonging.NONE && dress() != 0 && !dev.primordia.core.look.Dress.unpack(dress(), 0).noble()) setDress(0);
    }

    /** The creature's own name, or "" if it has none (wild creatures, and anything not yet named). */
    public String givenName() { return entityData.get(GIVEN_NAME); }

    /** Names the creature; "" takes its name away, and it reads as its species again. */
    public void setGivenName(String name) {
        String n = name == null ? "" : name.strip();
        if (n.length() > MAX_GIVEN_NAME) n = n.substring(0, MAX_GIVEN_NAME);
        entityData.set(GIVEN_NAME, n);
        if (genome != null) showName();
    }

    /**
     * Its species: "Hobkin", for a herd's alpha as much as for the rest. Whatever is kept or told about a species (the
     * journal, the registry, a census) uses this, never {@link #getName}, which has the rank or a given name in it.
     * Empty before it has a design.
     */
    public String speciesName() {
        if (genome == null) return "";
        return this instanceof dev.primordia.neoforge.tidepool.MicroSwimmer m && !m.isMate()
                ? dev.primordia.core.tidepool.SwimNames.of(genome) : genome.name();
    }

    /** A body of its own in its species' colours. */
    dev.primordia.core.genome.Genome uncoated(dev.primordia.core.genome.Genome g) {
        return alphaPaint == null ? g : dev.primordia.core.genome.GenomeEdits.withPaint(g, alphaPaint);
    }

    /** It goes wild: it loses what it wears of a Minecraft mob's own, which no wild creature has ({@link dev.primordia.core.progress.MobParts#isMobs}). */
    public void dropMobParts() {
        if (genome == null) return;
        var wild = dev.primordia.core.progress.MobParts.without(genome, dev.primordia.neoforge.data.PartDataLoader.INSTANCE);
        if (wild != genome) setGenome(wild);
    }

    /** Its species' body: its own, without the extra part and the coat of an alpha. */
    public Optional<dev.primordia.core.genome.Genome> speciesBody() {
        return genome().map(this::uncoated).map(g -> {
            if (alphaPart.isEmpty()) return g;
            for (int i = g.parts().size() - 1; i >= 0; i--) // added last (makeAlpha)
                if (g.parts().get(i).partId().equals(alphaPart)) return dev.primordia.core.genome.GenomeEdits.removePart(g, i);
            return g;
        });
    }

    /** Shows the creature's own name where it has one, else its species with its rank in front ("Alpha Hobkin"). */
    private void showName() {
        String given = givenName();
        setCustomName(net.minecraft.network.chat.Component.literal(given.isEmpty() ? rank().named(speciesName()) : given));
    }

    /**
     * Gives a kept creature its own name if it has none: a companion, or a member of a tribe or town. The name is
     * made from its species' sounds and differs from every other loaded creature of the same keeper or settlement.
     */
    public void nameIfKept() {
        if (!givenName().isEmpty() || genome == null || !isTame() || !(level() instanceof net.minecraft.server.level.ServerLevel sl)) return;
        java.util.UUID keeper = getOwnerUUID();
        var settlement = dev.primordia.neoforge.tribe.TribeRoles.tribeOf(this).map(dev.primordia.core.tribe.Tribe::id).orElse(null);
        if (keeper == null && settlement == null) return;
        java.util.List<String> taken = new java.util.ArrayList<>();
        for (var e : sl.getAllEntities()) {
            if (e == this || !(e instanceof CreatureEntity o) || o.givenName().isEmpty()) continue;
            boolean same = settlement != null ? o.groupOwner().map(g -> g.id().equals(settlement)).orElse(false)
                    : keeper.equals(o.getOwnerUUID()) && o.groupOwner().isEmpty();
            if (same) taken.add(o.givenName());
        }
        setGivenName(dev.primordia.core.species.GivenNames.pick(genome.name(), getUUID().getLeastSignificantBits() ^ sl.getGameTime(), taken));
    }

    /** Client: the tick the current move phase began, for the pose's progress. */
    private int combatSince;

    private static Optional<Genome> decode(Tag tag) {
        if (tag instanceof CompoundTag ct && ct.isEmpty()) return Optional.empty();
        return GenomeCodecs.GENOME.parse(new Dynamic<>(NbtOps.INSTANCE, tag)).result();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        toRecord().write(tag, registryAccess());
        if (!givenName().isEmpty()) tag.putString(TAG_GIVEN_NAME, givenName());
        if (dress() != 0) tag.putInt(TAG_DRESS, dress());
        if (pendingRemains != null) tag.put(TAG_REMAINS, pendingRemains.save()); // the world may stop while it is dying
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(GIVEN_NAME, tag.getString(TAG_GIVEN_NAME)); // before the record, whose design shows the name
        setDress(tag.getInt(TAG_DRESS));
        pendingRemains = tag.contains(TAG_REMAINS) ? dev.primordia.neoforge.remains.RemainsEntity.Pending.load(tag.getCompound(TAG_REMAINS)) : null;
        applyRecord(CreatureRecord.read(tag, registryAccess()));
        // Vanilla read the health while the bond's bonus was still off, and cut it to the lower limit.
        if (tag.contains("Health", 99) && tag.getFloat("Health") > getHealth()) setHealth(tag.getFloat("Health"));
        if (genome != null) showName();
    }

    /** Everything this creature saves of its own (see {@link CreatureRecord}). */
    public CreatureRecord toRecord() {
        var reg = registryAccess();
        java.util.List<net.minecraft.world.item.ItemStack> pouchItems = new java.util.ArrayList<>();
        for (int i = 0; i < pouch.getContainerSize(); i++) if (!pouch.getItem(i).isEmpty()) pouchItems.add(pouch.getItem(i).copy());
        Optional<java.util.List<net.minecraft.world.item.ItemStack>> bagItems = Optional.empty();
        if (wearsBags) {
            java.util.List<net.minecraft.world.item.ItemStack> in = new java.util.ArrayList<>();
            for (int i = 0; i < bags.getContainerSize(); i++) if (!bags.getItem(i).isEmpty()) in.add(bags.getItem(i).copy());
            bagItems = Optional.of(in);
        }
        var bondRec = isTame() ? Optional.of(new CreatureRecord.Bond(bond.saveTimes(), bond.wantId(), bond.favourite(), pouchItems, bagItems, moultedOn, temper.save())) : Optional.<CreatureRecord.Bond>empty();
        var workRec = work.job() == dev.primordia.core.work.Job.NONE && work.carriedCount() == 0 ? Optional.<CreatureRecord.Work>empty()
                : Optional.of(new CreatureRecord.Work(work.job().id(), work.post(), work.carriedCopy()));
        return new CreatureRecord(
                genomeTag.isEmpty() ? Optional.empty() : Optional.of(genomeTag.copy()),
                order.id(),
                Optional.ofNullable(keptAt).map(BlockPos::asLong),
                moultDay,
                fedSinceMoult,
                growTicks != dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS ? Optional.of(growTicks) : Optional.empty(),
                heatproof,
                groupOwner == null ? "" : groupOwner.encode(),
                level().isClientSide ? tribeTool() : dev.primordia.neoforge.tribe.ArmFetch.kept(this),
                Optional.of(colourVariant()),
                new CreatureRecord.Combat(entityData.get(RANK), alphaPart, Optional.ofNullable(alphaPaint), isDowned() ? downedTicks : 0, java.util.List.copyOf(guarding)),
                new CreatureRecord.Wild(wildMark == null ? Optional.empty() : Optional.of(wildMark.save()), java.util.List.copyOf(impressedBy),
                        Optional.ofNullable(homeNest).map(BlockPos::asLong), false,
                        // A group's creature (a rival camp's) keeps what it remembers: it may be saved untamed and is tamed on load.
                        isTame() && groupOwner == null ? java.util.Map.of() : java.util.Map.copyOf(memory)),
                bondRec, workRec, new CreatureRecord.NestLife(work.role(), work.pin(), work.days()),
                new CreatureRecord.Place(dwelling == dev.primordia.core.dwell.Dwelling.LAND ? "" : dwelling.id(), new CreatureRecord.Elements(elements.clock())));
    }

    /** Loads a saved record into this creature, in the order the fields depend on each other. Synced data is set from it. */
    private void applyRecord(CreatureRecord r) {
        var combatRec = r.combat();
        var wild = r.wild();
        entityData.set(RANK, combatRec.rank());
        growTicks = r.growTicks().map(t -> Math.max(1, t)).orElse(dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS);
        entityData.set(GROWTH, (float) dev.primordia.core.breeding.BreedingRules.growth(getAge(), growTicks));
        moultDay = r.moultDay();
        fedSinceMoult = r.fedSinceMoult();
        alphaPart = combatRec.alphaPart();
        alphaPaint = combatRec.alphaPaint().orElse(null);
        heatproof = r.heatproof();
        groupOwner = dev.primordia.core.ownership.Owner.parse(r.groupOwner()).filter(dev.primordia.core.ownership.Owner::isGroup).orElse(null);
        // A group's creatures are tame with no player Owner, and vanilla tames on load only from Owner: tame them here,
        // before the bond is applied, or they come back wild and stop saving their bond and pouch.
        if (groupOwner != null && !isTame()) setTame(true, false);
        setTribeTool(r.tribeTool());
        float saved = getHealth();
        r.genome().flatMap(CreatureEntity::decode).ifPresent(this::setGenome);
        setHealth(saved);
        order = Order.parse(r.order());
        if (order == Order.NEST) {
            if (r.keptAt().isPresent()) {
                keptAt = BlockPos.of(r.keptAt().get());
                restrictTo(keptAt, NestKeeping.RADIUS);
            } else order = Order.STAY;
        }
        if (wild.herdNest().isPresent() && !isTame()) setHomeNest(BlockPos.of(wild.herdNest().get()));
        var w = r.work();
        work.load(w.map(CreatureRecord.Work::job).orElse(""), w.flatMap(CreatureRecord.Work::post).orElse(null),
                w.map(CreatureRecord.Work::carried).orElse(java.util.List.of()));
        work.setRole(r.nest().role());
        work.setPin(r.nest().pin());
        work.setDays(r.nest().days());
        if (combatRec.downedTicks() > 0) {
            downedTicks = combatRec.downedTicks();
            entityData.set(DOWNED, true);
        }
        r.bond().ifPresent(b -> {
            bond.load(b.times(), b.want(), b.favourite());
            pouch.clearContent();
            for (var stack : b.pouch()) pouch.addItem(stack.copy());
            bags.clearContent();
            wearsBags = b.bags().isPresent();
            // Slot by slot rather than addItem, so a creature whose pips dropped keeps what it carried.
            int slot = 0;
            for (var stack : b.bags().orElse(java.util.List.of())) if (slot < bags.getContainerSize()) bags.setItem(slot++, stack.copy());
            moultedOn = b.moultedOn();
            temper.load(b.lived());
            showCrates();
            applyBond();
        });
        impressedBy.clear();
        impressedBy.addAll(wild.impressedBy());
        memory.clear();
        memory.putAll(wild.memory());
        guarding.clear();
        guarding.addAll(combatRec.apexGuarding());
        if (r.colourVariant().isPresent()) setColourVariant(r.colourVariant().get());
        else if (!isTame()) // wild creatures from before colour variation: a herd morph from the herd (or nest) and a shade of its own
            setColourVariant(dev.primordia.core.genome.ColourMorph.roll(wild.mark().isPresent() ? wild.mark().get().getLong("Herd")
                    : wild.herdNest().orElse(getUUID().getMostSignificantBits()), getUUID().getLeastSignificantBits()));
        setDwelling(dev.primordia.core.dwell.Dwelling.byId(r.place().dwelling()));
        elements.clock(r.place().elements().clock());
        if (wild.mark().isPresent()) {
            setWildMark(dev.primordia.neoforge.wild.spawn.WildMark.load(wild.mark().get()));
            if (wildMark.context == dev.primordia.core.wild.spawn.Niche.Context.AIR) setNoGravity(false); // saved mid-flight
        }
        else if (wild.preSpawner() && impressedBy.isEmpty() && dev.primordia.neoforge.wild.spawn.WildSpawner.drainsFromOldWorld(this))
            wildMark = dev.primordia.neoforge.wild.spawn.WildSpawner.oldWorldMark(level().getGameTime()); // the old never-despawning wildlife drains away
    }

    // ---- client animation --------------------------------------------------------------------------------

    /** Showing a move's tell (its wind-up): readable on both sides. */
    public boolean isWindingUp() { return combatPhase() == dev.primordia.core.companion.MoveRules.Phase.TELL; }

    /** The phase of the move this creature is making (NONE when it isn't), synced to clients. */
    public dev.primordia.core.companion.MoveRules.Phase combatPhase() {
        var all = dev.primordia.core.companion.MoveRules.Phase.values();
        int p = entityData.get(COMBAT) & 15;
        return p < all.length ? all[p] : dev.primordia.core.companion.MoveRules.Phase.NONE;
    }

    /** The move this creature is making, synced to clients (meaningless when {@link #combatPhase} is NONE). */
    public dev.primordia.core.companion.MoveRules.Kind combatKind() {
        return dev.primordia.core.companion.MoveRules.Kind.of(entityData.get(COMBAT) >> 4 & 255);
    }

    /** Spent after a move or stunned: hits on it do more (server). */
    public boolean isOpen() { return combat.open(); }

    /** The length goes along, so the animation keeps time with the server whatever its rank and the world's settings. */
    public void syncCombat(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase, int ticks) {
        syncCombat(kind, phase, ticks, null, null);
    }

    /**
     * @param blow the kind of blow a troop makes on a battlefield, or null
     * @param side the side it comes from, or the guard is held to, or null
     */
    private void syncCombat(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase, int ticks, @Nullable BlowKind blow, @Nullable Side side) {
        entityData.set(COMBAT, phase.ordinal() | kind.ordinal() << 4 | Math.min(ticks, 0xFFF) << 12 | (blow == null ? 0 : blow.ordinal() + 1) << 24 | (side == null ? 0 : side.ordinal() + 1) << 27);
    }

    /** A player parried its strike: it rests {@code ticks} longer, wide open (server). */
    public void parried(int ticks) { combat.parry(ticks); }

    /**
     * Shows a phase of a plain bite or a shot that somebody else times, as a battle does (server). Nothing comes of it by itself.
     * A troop shows it in the way of its line ({@link dev.primordia.core.anim.FightStyle}).
     */
    public void showMove(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase, int ticks) {
        showMove(kind, phase, ticks, null);
    }

    /** The same of a troop's blow, by what it does: that decides which of its body's blows it is seen to make (server). */
    public void showMove(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase, int ticks, @Nullable BlowKind blow) {
        showMove(kind, phase, ticks, blow, null);
    }

    /** The same, from a side, or with its guard held to one (server). */
    public void showMove(dev.primordia.core.companion.MoveRules.Kind kind, dev.primordia.core.companion.MoveRules.Phase phase, int ticks, @Nullable BlowKind blow, @Nullable Side side) {
        if (!combat.busy()) syncCombat(kind, phase, ticks, blow, side);
    }

    /** Its head glints: a blow is about to land on a player. White for one to guard, red for one to get away from (server). */
    public void glintBlow(boolean guarded) { Glints.flash(this, dev.primordia.core.companion.MoveRules.Kind.SNAP, yBodyRot, guarded); }

    /** A blow knocked it off its feet: it does nothing for so many ticks. */
    public void knockDown(int ticks) { combat.stun(ticks); }

    /** It loses what it was doing and begins nothing for so many ticks, but it isn't open: blows do no more than they always do. */
    public void daze(int ticks) {
        combat.cancel();
        combat.pin(ticks);
    }

    /**
     * Winds up a blow at {@code t}, who should be its target: a move its parts give it if one is ready, else a plain bite
     * (server). False, and nothing begins, while it is in a move or two others are winding up at the same one.
     */
    public boolean strikeAt(LivingEntity t) {
        if (combat.busy() || !combat.slotFree(t)) return false;
        var move = partMoves.choose(t);
        if (move == dev.primordia.core.companion.MoveRules.Kind.SNAP) partMoves.snapAt(t);
        else partMoves.start(move, t);
        return true;
    }

    /** In the middle of a move, which owns its body: a goal that sees this leaves it alone (server). */
    public boolean midMove() { return combat.busy() || combat.pinned() || isCharging() || moves.isLunging(); }

    /** Drops the move it is making, with no strike and no rest (server). */
    public void dropMove() { combat.cancel(); }

    /** Server: the tell, strike and recovery of its current move. */
    CombatState combat() { return combat; }

    /** What the creature is busy with, for animation. Jobs and stage code set it; NONE when free. */
    public dev.primordia.core.anim.Activity activity() { return dev.primordia.core.anim.Activity.of(entityData.get(ACTIVITY)); }

    public void setActivity(dev.primordia.core.anim.Activity a) {
        if (a == dev.primordia.core.anim.Activity.NONE && lifting()) return; // it straightens up first
        if (activity() != a) entityData.set(ACTIVITY, (byte) a.ordinal());
    }

    private int liftUntil;
    private dev.primordia.core.anim.Activity shownOnce = dev.primordia.core.anim.Activity.NONE;

    /** Server: bends down for something and has it up in a moment. A goal that carries things waits while {@link #lifting}. */
    public void lift() {
        busy(dev.primordia.core.anim.Activity.LIFT, dev.primordia.core.anim.WorkMoves.PICK_UP);
    }

    /** Server: stands and shows this move once, for so many ticks. */
    public void busy(dev.primordia.core.anim.Activity a, int ticks) {
        setActivity(a);
        shownOnce = a;
        liftUntil = tickCount + ticks;
        getNavigation().stop();
    }

    public boolean lifting() { return tickCount < liftUntil; }

    /** Server: works at a place: looks at it, turns its whole body to it over a few ticks, and does that work's move. Call it every tick. */
    public void workAt(net.minecraft.world.phys.Vec3 at, dev.primordia.core.anim.Activity a) {
        getLookControl().setLookAt(at);
        double dx = at.x - getX(), dz = at.z - getZ();
        if (getNavigation().isDone() && dx * dx + dz * dz > 0.04) {
            float to = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90;
            setYRot(net.minecraft.util.Mth.approachDegrees(getYRot(), to, 12));
            setYBodyRot(getYRot());
        }
        setActivity(a);
    }

    /** Client: what its work got it this round, to be drawn in its hand, or empty. */
    public net.minecraft.world.item.ItemStack inHand() { return WorkFx.inHand(animator, plucked); }

    private net.minecraft.world.item.ItemStack plucked = net.minecraft.world.item.ItemStack.EMPTY;

    /** Server: plays a short celebration on every watching client (hops, happy eyes, fast tail wag). */
    public void celebrate() { level().broadcastEntityEvent(this, EVENT_CELEBRATE); }

    /** Server: plays the eating animation on every watching client (head down, chewing). */
    public void playEat() { level().broadcastEntityEvent(this, EVENT_EAT); }

    /** Server: a boss snorts at its new target, its head dipping for a moment on every watching client. */
    void snort() {
        level().broadcastEntityEvent(this, EVENT_SNORT);
        dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.GROWL);
    }

    private int eatTicks, celebrateTicks, snortTicks;

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_EAT) eatTicks = 40;
        else if (id == EVENT_CELEBRATE) celebrateTicks = 60;
        else if (id == EVENT_SNORT) snortTicks = dev.primordia.core.companion.ThreatRules.SNORT_TICKS;
        else super.handleEntityEvent(id);
    }

    /** Melee reach, widened by {@code grace} blocks sideways, for a wound-up strike. */
    public boolean inStrikeReach(LivingEntity target, double grace) {
        return getAttackBoundingBox().inflate(grace, 0, grace).intersects(target.getHitbox());
    }

    /** Climbs out of pits an owned creature can't walk out of. */
    private final Unstick unstick = new Unstick();
    private final CreatureElements elements = new CreatureElements(this);

    /** Water and dry land for this creature (server). */
    public CreatureElements elements() { return elements; }


    /** Who is fighting this alpha, giant or apex, and its recovery once they are gone. */
    private final BossRecovery recovery = new BossRecovery(this);

    public BossRecovery recovery() { return recovery; }

    /** A rival tribe's or city's chief in a fight. */
    private final Champion champion = new Champion(this);

    public Champion champion() { return champion; }

    /** Tells clients whether it is fighting as a champion. */
    void championShown(boolean on) { entityData.set(CHAMPION, on); }

    /** Whether it is a champion in a fight now, on either side. */
    public boolean isChampion() { return entityData.get(CHAMPION); }

    /** Told to run, it attacks nobody for this long, whoever strikes it: whoever tells it does so again every second. */
    private static final int RUN_HOLDS_TICKS = 40;
    private long runsUntil = Long.MIN_VALUE;
    /** Where it is running to (memory-only). */
    @Nullable private BlockPos runsTo;

    /** A beaten side's fighter: lets go of its target and makes off from {@code who}, or stands down with nobody near. */
    public void runFrom(@Nullable LivingEntity who) {
        setTarget(null);
        runsUntil = level().getGameTime() + RUN_HOLDS_TICKS;
        makeOff(who);
    }

    /** Whether it is running from a lost fight now: it neither fights nor stops to warn anyone off. */
    public boolean runs() { return level().getGameTime() < runsUntil; }

    private void makeOff(@Nullable LivingEntity who) {
        if (isDowned() || who == null) return;
        // Already on the way out: let it get there. Any other walk, into the fight or back to its post, is dropped.
        if (runsTo != null && !getNavigation().isDone() && runsTo.equals(getNavigation().getTargetPos())) return;
        runsTo = null;
        for (int i = 0; i < 4 && runsTo == null; i++) { // a look round finds no spot now and then
            var away = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(this, 16, 7, who.position());
            if (away != null && getNavigation().moveTo(away.x, away.y, away.z, 1.4)) runsTo = getNavigation().getTargetPos();
        }
    }

    /** Whether it fights as a boss (server): an alpha, giant or apex on its own in the wild, or a champion. */
    public boolean fightsAsBoss() {
        return !isTame() && (champion.on() || groupOwner == null && dev.primordia.core.companion.StaggerRules.staggers(rank()));
    }

    /** Keeps a wild alpha, giant or apex out of holes and traps. */
    private final BossUnstick bossUnstick = new BossUnstick(this);

    private final LairLife lairLife = new LairLife(this);

    LairLife lairLife() { return lairLife; }

    /** Who an apex at its lair looks at now. Known on the server only. */
    @Nullable
    public ServerPlayer watching() { return lairLife.watched(); }

    public BossUnstick bossUnstick() { return bossUnstick; }

    /** Whom a wild alpha, giant or apex goes for in a fight, and which move it makes. */
    private final BossThreat threat = new BossThreat(this);
    private final BossBrain brain = new BossBrain(this);
    private final BossPhase phase = new BossPhase(this);
    private final BossCoop coop = new BossCoop(this);
    private final ApexRush rush = new ApexRush(this);
    private final BossWeakness weakness = new BossWeakness(this);

    public BossThreat threat() { return threat; }

    public BossBrain brain() { return brain; }

    public BossPhase phase() { return phase; }

    public BossCoop coop() { return coop; }

    /** How much heart each player's pack has against it, as an apex ({@link BossHeart}). */
    private final BossHeart heart = new BossHeart(this);

    public BossHeart heart() { return heart; }

    /** The share of the blow being struck now that a faint-hearted pack gets through ({@link BossHeart#takes}). */
    private double heartTakes = 1;

    /** After its armour, not before: armour turns a weak blow better than a strong one, and the share should be what it says. */
    @Override
    protected float getDamageAfterArmorAbsorb(net.minecraft.world.damagesource.DamageSource source, float amount) {
        return super.getDamageAfterArmorAbsorb(source, amount) * (float) heartTakes;
    }

    /** A player hurts this wild event creature by about so much: it grows tougher for each one after the first who does it real harm, as a boss does. */
    public void struckByPlayer(net.minecraft.world.entity.player.Player p, float amount) { coop.struck(p, amount); }

    private final BossSides bossSides = new BossSides(this);

    /** The last blow it took, which only a harder one gets past for half a second. */
    float lastBlow() { return lastHurt; }

    void lastBlow(float amount) { lastHurt = amount; }

    ApexRush rush() { return rush; }

    /** A giant's or apex's hide, and when it is open (server). */
    public BossWeakness weakness() { return weakness; }

    private final ClosedHide closedHide = new ClosedHide(this);

    /** Whom it can't be hurt by, as it has no way to them. */
    public ClosedHide closedHide() { return closedHide; }

    private final BossGround ground = new BossGround(this);

    /** The ground an apex has taken in its arena. */
    public BossGround ground() { return ground; }

    private final AlphaLeash leash = new AlphaLeash(this);

    /** What brings an alpha back to its herd. */
    public AlphaLeash leash() { return leash; }

    private final HealerMark healerMark = new HealerMark(this);

    /** Whom it goes for because they heal in front of it. */
    public HealerMark healerMark() { return healerMark; }

    /** Slow wears off a boss sooner, and never takes hold while it charges or leaps. */
    @Override
    public boolean addEffect(MobEffectInstance e, @Nullable Entity source) {
        if (!level().isClientSide && !e.getEffect().value().isBeneficial() && closedHide.closedTo(source)) return false;
        if (!level().isClientSide && e.is(MobEffects.MOVEMENT_SLOWDOWN) && brain.runs()) {
            if (isCharging() || rush.airborne() || pounceAir > 0 || moves.isLunging() || bossUnstick.leaping()) return false;
            e = new MobEffectInstance(e.getEffect(), e.mapDuration(d -> Math.max(1, d / dev.primordia.core.companion.BossMoves.SLOW_DIVISOR)),
                    e.getAmplifier(), e.isAmbient(), e.isVisible(), e.showIcon());
        }
        return super.addEffect(e, source);
    }

    /** Vanilla lets a mob with a target jump down as far as its health allows: hundreds of blocks for a boss. */
    @Override
    public int getMaxFallDistance() {
        return bossUnstick != null && bossUnstick.mindsDrops() ? dev.primordia.core.companion.BossStuck.MAX_DROP : super.getMaxFallDistance();
    }

    @Override
    protected net.minecraft.world.phys.Vec3 maybeBackOffFromEdge(net.minecraft.world.phys.Vec3 move, net.minecraft.world.entity.MoverType mover) {
        return !level().isClientSide && mover == net.minecraft.world.entity.MoverType.SELF ? bossUnstick.backOff(move) : super.maybeBackOffFromEdge(move, mover);
    }

    /** Server: its part in a crowd that is only there to be seen; null for every other creature. Never saved. */
    @Nullable private dev.primordia.neoforge.crowd.CrowdMind crowd;

    @Nullable public dev.primordia.neoforge.crowd.CrowdMind crowd() { return crowd; }

    /** Trades its whole mind for a crowd member's simple one. */
    public dev.primordia.neoforge.crowd.CrowdMind joinCrowd() {
        if (crowd != null) return crowd;
        goalSelector.removeAllGoals(g -> true);
        targetSelector.removeAllGoals(g -> true);
        setTarget(null);
        return crowd = new dev.primordia.neoforge.crowd.CrowdMind(this);
    }

    /** Has something else walk it: a battle does ({@code civ.field.FieldBattle}). Until its body changes. */
    public void setMoveControl(net.minecraft.world.entity.ai.control.MoveControl legs) { moveControl = legs; }

    /** Gives it its whole mind back. */
    public void leaveCrowd() {
        if (crowd == null) return;
        crowd = null;
        goalSelector.removeAllGoals(g -> true);
        registerGoals();
    }

    /** A crowd's ways use no ladders: a member that brushes against one, or a scaffold, would climb it (rival city, 26 Dec). */
    @Override
    public boolean onClimbable() {
        return crowd == null && (scrambles && horizontalCollision || super.onClimbable());
    }

    /** Whether it is seen going straight up a wall that it faces, hand over hand. Only for how it looks. */
    private boolean upAWall() {
        double up = getY() - yo;
        if (onGround() || isInLiquid() || isGliding() || isPassenger() || up < 0.03 || up > 0.35 || Math.hypot(getX() - xo, getZ() - zo) > 0.06) return false;
        net.minecraft.world.phys.Vec3 on = net.minecraft.world.phys.Vec3.directionFromRotation(0, yBodyRot).scale(getBbWidth() / 2 + 0.5);
        net.minecraft.core.BlockPos at = net.minecraft.core.BlockPos.containing(getX() + on.x, getY() + 0.3, getZ() + on.z);
        return !level().getBlockState(at).getCollisionShape(level(), at).isEmpty();
    }

    /** One who climbs with something over its head would slide along under it, into a cave: it lets go, and looks for another way from the ground. */
    private void letGo() {
        if (scrambles && !onGround() && horizontalCollision && !level().noBlockCollision(this, getBoundingBox().deflate(0.01).move(0, 0.3, 0))) scrambles = false; // a hair slimmer, or the wall it climbs may count
    }

    /** Until when it is on the march. Not saved. */
    private int marchesUntil = -1;

    /** Said at every look by whoever leads it on a march ({@code ArmyWalk}), who alone says where it walks: its own way home would take it straight there, through a cave. */
    public void onTheMarch() { marchesUntil = tickCount + 20; }

    private boolean marches() { return tickCount <= marchesUntil; }

    /** Whether it climbs what it walks against, as a spider does, and whether a way is being looked for that leads over such ledges. Not saved. */
    private boolean scrambles, looksUp;

    /** For one on the march whose way leads up a ledge: until it is told otherwise it climbs what it walks against, out of the water too. */
    public void setScrambles(boolean on) { scrambles = on; }

    public boolean scrambles() { return scrambles; }

    /** Looks for a way, which may lead up ledges as high as a party's way is planned over. It still steps no higher than before. */
    public <T> T wayUp(java.util.function.Supplier<T> look) {
        looksUp = true;
        try {
            return look.get();
        } finally {
            looksUp = false;
        }
    }

    @Override
    public float maxUpStep() {
        // A swimmer's feet are a block below the water's top, which is what a bank is measured from.
        return looksUp ? Math.max(dev.primordia.core.civ.road.Footing.STEEP + (isInLiquid() ? 1 : 0), super.maxUpStep()) : super.maxUpStep();
    }

    /** One that hops up through a scaffold's plate falls back through it: whoever descends does, and that is all this decides for a creature. */
    @Override
    public boolean isDescending() {
        return crowd != null || super.isDescending();
    }

    /** A crowd brushes past itself: its members look for others to push only now and then. */
    @Override
    protected void pushEntities() {
        if (crowd == null || dev.primordia.neoforge.util.Ticks.every(this, dev.primordia.core.crowd.CrowdRules.PUSH_EVERY)) super.pushEntities();
    }

    @Override
    public void tick() {
        if (away || crowd != null && crowd.rests()) return;
        super.tick();
        if (level().isClientSide) {
            if (genomeKey() != resolvedKey) resolveClientGenome();
            if (genome != null) clientAnimationTick();
        }
        if (!level().isClientSide && liftUntil > 0 && !lifting()) {
            liftUntil = 0;
            if (activity() == shownOnce) setActivity(dev.primordia.core.anim.Activity.NONE);
        }
        if (aboard != null) {
            aboard.tick(this);
            return;
        }
        if (!level().isClientSide && (tickCount + getId()) % 100 == 20) nameIfKept();
        if (!level().isClientSide && (tickCount + getId()) % 20 == 5) refreshBelonging();
        if (!level().isClientSide && (tickCount + getId()) % 20 == 6 && (isTame() || weapon.isPresent())) dev.primordia.neoforge.weapon.Weapons.refresh(this);
        if (!level().isClientSide) {
            // Summoned with NBT (or loaded from an old save) without a design: give it a wild one so it's never invisible.
            if (genome == null && !isTame() && level() instanceof net.minecraft.server.level.ServerLevel sl) {
                setGenome(WildSpawns.designFor(sl, blockPosition(), getRandom().nextLong()));
            }
            serverAbilityTick();
            if (dev.primordia.neoforge.util.Ticks.every(this, 200)) moultTick();
            champion.tick();
            recovery.tick();
            bossUnstick.tick();
            lairLife.tick();
            threat.tick();
            leash.tick();
            temper.tick();
            elements.tick();
            closedHide.tick();
            weakness.tick();
            phase.tick();
            ground.tick();
            brain.tick();
            if (isTame() && dev.primordia.neoforge.util.Ticks.every(this, 20)) Bonds.tick(this, 20);
            if (isTame() && dev.primordia.neoforge.util.Ticks.every(this, 40)) growWithOwner();
            if (isTame() && dev.primordia.neoforge.util.Ticks.every(this, dev.primordia.core.companion.Resting.STEP)) dev.primordia.neoforge.nest.PackSkills.rest(this);
            // Never fights one its owner is winning over.
            if (ownerIsWooing(getTarget())) setTarget(null);
            if (noRoomFor > 0) noRoomFor--;
            // A settlement's members are marked after they spawn, so this is looked at on the first tick and now and then.
            if ((tickCount <= 2 || dev.primordia.neoforge.util.Ticks.every(this, 20)) && entityData.get(SETTLED) != livesAmongBuildings())
                entityData.set(SETTLED, livesAmongBuildings());
            if (!isTame() && dev.primordia.neoforge.util.Ticks.every(this, 10)) dev.primordia.neoforge.wild.FoodChains.tick(this);
            if (order == Order.NEST && dev.primordia.neoforge.util.Ticks.every(this, 40)) NestKeeping.check(this);
            if (isTame() || groupOwner != null && !champion.on()) unstick.tick(this); // tribe members and pets climb out of pits
            else if (entityData.get(SETTLED) && !champion.on() && !isApex()) unstick.tick(this, true); // and so do visitors and other cities' folk
            if (!isTame() && entityData.get(SETTLED) && dev.primordia.neoforge.util.Ticks.every(this, OffRoofs.EVERY)) OffRoofs.look(this);
            if ((isTame() || groupOwner != null) && dev.primordia.neoforge.util.Ticks.every(this, 10)) dropFriendlyTarget();
            if (talkEnds > 0 && tickCount >= talkEnds) talk(dev.primordia.core.anim.BodyTalk.NONE, 0);
            if (canBeImpressed()) {
                impress.tick(this);
                if (impress.active() && dev.primordia.neoforge.util.Ticks.every(this, 20)) remember();
                if (isAlive() && dev.primordia.neoforge.util.Ticks.every(this, 20) && !isApex() && !isGiant()) dev.primordia.neoforge.wild.FirstNeighbours.idleChat(this);
            }
            if ((isApex() || champion.on()) && !isTame() && isAlive()) {
                if (dev.primordia.neoforge.util.Ticks.every(this, 10)) apexBarTick();
                chargeTick();
            } else {
                clearApexBar(); // dying, or calmed and tamed: the fight is over
                // Horns and antlers give any wild body the charge (step 2), with the apex's tell and wall stun.
                if (!isTame() && isAlive() && (chargeLeft > 0 || fight.has(dev.primordia.core.companion.MoveRules.Kind.CHARGE) || brain.runs())) chargeTick();
                else if (isTame() && chargeLeft > 0) chargeRunTick(getTarget()); // an ally's signature charge
            }
            if (isGiant() && !isTame()) dev.primordia.neoforge.progress.Giants.tick(this);
        }
    }

    private void apexBarTick() {
        // One at its lair has a bar only while a fight goes on in its arena, for those who wait outside.
        dev.primordia.neoforge.arena.Arena watched = null;
        boolean presence = presence();
        if (presence) {
            if (getHealth() < getMaxHealth()) setHealth(getMaxHealth());
            if (getTarget() != null) setTarget(null);
            watched = dev.primordia.neoforge.arena.Challenges.watched(getUUID());
            if (watched == null || watched.apex() == null) {
                clearApexBar();
                return;
            }
        }
        if (apexBar == null) {
            String body = apexBody(); // its own bar, by its body (client/BossBars)
            Component name = dev.primordia.core.look.BossBarLook.of(body) == null ? getName()
                    : getName().copy().withStyle(st -> st.withInsertion(dev.primordia.core.look.BossBarLook.health(body)));
            apexBar = new net.minecraft.server.level.ServerBossEvent(name, net.minecraft.world.BossEvent.BossBarColor.RED,
                    net.minecraft.world.BossEvent.BossBarOverlay.NOTCHED_10);
        }
        CreatureEntity shown = presence ? watched.apex() : this;
        apexBar.setProgress(net.minecraft.util.Mth.clamp(shown.getHealth() / shown.getMaxHealth(), 0, 1));
        double r = arena != null ? ARENA_RANGE : dev.primordia.core.progress.StageGoals.APEX_BAR_RANGE;
        for (ServerPlayer p : java.util.List.copyOf(apexBar.getPlayers())) {
            if (!p.isAlive() || p.level() != level() || p.distanceToSqr(this) > r * r) apexBar.removePlayer(p);
        }
        for (ServerPlayer p : ((net.minecraft.server.level.ServerLevel) level()).getPlayers(p -> p.distanceToSqr(this) <= r * r && (presence || !guards(p)))) apexBar.addPlayer(p);
    }

    private int chargeCooldown = dev.primordia.core.progress.StageGoals.CHARGE_COOLDOWN_TICKS, chargeLeft;
    /** How long the charge it is making runs, ticks. */
    private int chargeRun = dev.primordia.core.progress.StageGoals.CHARGE_TICKS;

    /**
     * The apex's signature move. Tell: it lowers its head and paws the ground while a streak of dust marks the line
     * it will run. Strike: it runs that line, hitting hard and throwing back whatever it meets. Then it is spent; if
     * it ran into a wall it is stunned for {@link dev.primordia.core.companion.MoveRules#WALL_STUN_TICKS}, fully open.
     */
    private void chargeTick() {
        rush.whirl();
        if (rush.tick()) return;
        LivingEntity t = combat.aim();
        if (chargeLeft > 0) { chargeRunTick(t); return; }
        if (combat.busy()) {
            if (combat.phase() == dev.primordia.core.companion.MoveRules.Phase.TELL
                    && combat.kind() == dev.primordia.core.companion.MoveRules.Kind.CHARGE) chargeTellTick();
            return;
        }
        if (--chargeCooldown > 0 || brain.runs() || t == null || !t.isAlive() || dev.primordia.neoforge.civ.war.Sieges.keepsPost(this)) return;
        double d = distanceTo(t);
        if (d < dev.primordia.core.progress.StageGoals.CHARGE_MIN || d > dev.primordia.core.progress.StageGoals.CHARGE_MAX) return;
        if (!combat.slotFree(t)) return;
        startCharge(t, dev.primordia.core.progress.StageGoals.CHARGE_TICKS);
    }

    boolean chargeReady() { return chargeCooldown <= 0; }

    /** Paws the ground at {@code at}, then runs for {@code ticks} (a boss after a shooter runs further). */
    void startCharge(LivingEntity at, int ticks) {
        chargeCooldown = dev.primordia.core.progress.StageGoals.CHARGE_COOLDOWN_TICKS;
        chargeRun = net.minecraft.util.Mth.clamp(ticks, dev.primordia.core.progress.StageGoals.CHARGE_TICKS, dev.primordia.core.companion.BossMoves.ANSWER_RUN_MAX_TICKS);
        if (rush.flies()) {
            rush.dive(at);
            return;
        }
        combat.tell(dev.primordia.core.companion.MoveRules.Kind.CHARGE, at, () -> {
            chargeLeft = chargeRun;
            rush.runs();
            dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.ROAR);
        });
    }

    /** Pawing the ground: dust kicked up at its feet, and a dust streak along the line it is about to run. */
    private void chargeTellTick() {
        if (!(level() instanceof ServerLevel sl)) return;
        double yaw = Math.toRadians(combat.lockedYaw()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        if (tickCount % 6 == 0) playSound(PrimordiaSounds.CHARGE_PAW.get(), 1.0f, 0.7f);
        if (tickCount % 3 != 0) return;
        var ground = getBlockStateOn();
        var dust = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, ground.isAir() ? net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState() : ground);
        sl.sendParticles(dust, getX() + fx * getBbWidth() * 0.4, getY() + 0.1, getZ() + fz * getBbWidth() * 0.4, 6, 0.3, 0.05, 0.3, 0.05);
        double length = dev.primordia.core.companion.MoveRules.CHARGE_RUN_SPEED * chargeRun;
        for (double s = getBbWidth() / 2 + 1; s <= length; s += 1.5) {
            sl.sendParticles(Motes.CHARGE.type(), getX() + fx * s, getY() + 0.1, getZ() + fz * s, 1, 0.15, 0, 0.15, 0.005);
        }
    }

    private void chargeRunTick(LivingEntity t) {
        int ran = chargeRun - chargeLeft;
        chargeLeft--;
        if (isTame() && t != null && dev.primordia.neoforge.civ.hero.Heroes.knows(this, dev.primordia.core.skill.Talent.TURNING_CHARGE)) // a hero's own technique
            combat.heads(dev.primordia.core.skill.TechniqueRules.turned(combat.lockedYaw(), (float) dev.primordia.core.companion.MoveRules.yawToward(t.getX() - getX(), t.getZ() - getZ())));
        double yaw = Math.toRadians(combat.lockedYaw()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double v = rush.speed();
        if (bossUnstick.ledgeAhead(fx * v, fz * v)) { // it digs in at the edge, spent
            endCharge();
            rush.stops(false);
            combat.strikeDone();
            return;
        }
        setDeltaMovement(fx * v, rush.climb(getDeltaMovement().y), fz * v);
        hurtMarked = true;
        boolean ram = champion.meetsRam(fx, fz);
        if (!ram && t != null && t.isAlive() && distanceTo(t) < getBbWidth() / 2 + 1.5) {
            float dmg = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * dev.primordia.core.progress.StageGoals.CHARGE_DAMAGE);
            t.hurt(Stuns.creatureBlow(this, dev.primordia.core.companion.MoveRules.Kind.CHARGE), dmg);
            if (isTame()) allyMoves.chargeHit(t);
            else if (t instanceof ServerPlayer sp) BondFights.cover(sp, this); // a Trusted ally steps in
            t.knockback(dev.primordia.core.progress.StageGoals.CHARGE_KNOCKBACK, -fx, -fz);
            t.hurtMarked = true;
            playSound(PrimordiaSounds.CHARGE_HIT.get(), 1.2f, 0.8f);
            if (t instanceof ServerPlayer p) dev.primordia.neoforge.network.Net.send(p, dev.primordia.neoforge.network.CombatFeedbackPayload.shake(0.6));
            endCharge();
            rush.stops(false);
            combat.strikeDone();
            return;
        }
        if (ram || horizontalCollision && ran >= dev.primordia.core.companion.MoveRules.CHARGE_WALL_GRACE) {
            // Head first into a wall or tree: stunned, and wide open.
            endCharge();
            if (rush.stops(true)) {
                combat.strikeDone();
                return;
            }
            combat.stun(dev.primordia.core.companion.MoveRules.WALL_STUN_TICKS);
            brain.kit().crashed(fx, fz);
            playSound(PrimordiaSounds.CHARGE_CRASH.get(), 1.4f, 0.5f);
            playSound(PrimordiaSounds.CLANG.get(), 0.6f, 0.6f);
            if (level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.EXPLOSION, getX() + fx * getBbWidth() / 2, getY(0.5), getZ() + fz * getBbWidth() / 2, 1, 0, 0, 0, 0);
                for (ServerPlayer p : sl.getPlayers(p -> p.distanceToSqr(this) < 24 * 24)) {
                    double s = 0.5 * (1 - Math.sqrt(p.distanceToSqr(this)) / 24);
                    if (s > 0.05) dev.primordia.neoforge.network.Net.send(p, dev.primordia.neoforge.network.CombatFeedbackPayload.shake(s));
                }
            }
            return;
        }
        if (chargeLeft <= 0 || rush.aground()) {
            endCharge();
            rush.stops(false);
            combat.strikeDone(); // ran past: spent
        }
    }

    private void endCharge() {
        chargeLeft = 0;
        setDeltaMovement(getDeltaMovement().multiply(0.2, 1, 0.2));
    }

    public boolean isCharging() { return chargeLeft > 0; }

    /** Whether a step this way would take it over an edge it couldn't climb back from, where it minds that (server). */
    public boolean ledgeAhead(double dx, double dz) { return bossUnstick.ledgeAhead(dx, dz); }

    @Override
    public void remove(RemovalReason reason) {
        clearApexBar();
        clearStaggerBar();
        // The death animation is over: the body stays as Remains (creature loot, step 1).
        if (reason == RemovalReason.KILLED && pendingRemains != null && level() instanceof net.minecraft.server.level.ServerLevel sl) {
            var r = pendingRemains;
            pendingRemains = null;
            dev.primordia.neoforge.remains.RemainsEntity.leave(sl, this, r);
        }
        super.remove(reason);
    }

    /** The day this pack member last moulted a piece, and whether it was fed since. Server only, saved. */
    private long moultDay = -1;
    private boolean fedSinceMoult;

    /** A fed pack member moults a piece for its owner every few days (creature loot, step 2). */
    private void moultTick() {
        if (!isTame() || isDowned() || !(getOwner() instanceof ServerPlayer owner) || distanceToSqr(owner) > 48 * 48) return;
        long today = dev.primordia.neoforge.clock.WorldClock.day(owner.server);
        if (moultDay < 0) moultDay = today;
        if (!dev.primordia.core.remains.BodyPieces.moults(today, moultDay, fedSinceMoult)) return;
        moultDay = today;
        fedSinceMoult = false;
        dev.primordia.neoforge.remains.BodyStudy.shed(owner, this);
    }

    /** How the last hit landed (null for none, or one with no side), for a clean kill. Server only. */
    private dev.primordia.core.companion.MoveRules.HitKind lastHitKind;
    /** Set at death when this body will lie as Remains once its death animation ends. Server only. */
    private dev.primordia.neoforge.remains.RemainsEntity.Pending pendingRemains;
    private static final String TAG_REMAINS = "LeavesRemains";

    /** A clean kill: the last hit landed on the soft side, or on a staggered or spent body. */
    public boolean lastHitClean() {
        return lastHitKind == dev.primordia.core.companion.MoveRules.HitKind.SOFT
                || lastHitKind == dev.primordia.core.companion.MoveRules.HitKind.OPEN;
    }

    /** Marks this dying body to lie as Remains (see Progression's kill handler). */
    public void leaveRemains(dev.primordia.neoforge.remains.RemainsEntity.Pending pending) {
        this.pendingRemains = pending;
    }

    /** Also on chunk unload, which skips {@link #remove}: an old apex's bar used to stay on screen for good. */
    @Override
    public void onRemovedFromLevel() {
        brain.kit().gone();
        clearApexBar();
        clearStaggerBar();
        super.onRemovedFromLevel();
    }

    // ---- stagger (big creatures) -------------------------------------------------------------------------

    private double stagger;
    private long lastStaggerHit;
    @Nullable private net.minecraft.server.level.ServerBossEvent staggerBar;

    /** Alphas, giants, the apex and champions have a stagger bar; wild ones only. */
    public boolean staggers() {
        return !isTame() && (isChampion() || dev.primordia.core.companion.StaggerRules.staggers(rank()));
    }

    /** How full the stagger bar is, 0..1 (server). */
    public double staggerFill() {
        return stagger / staggerCapacity();
    }

    /** Fills the stagger bar; a full bar knocks the creature down, stunned and open, and empties it. */
    public void addStagger(double amount) {
        if (level().isClientSide || !staggers() || amount <= 0 || combat.phase() == dev.primordia.core.companion.MoveRules.Phase.STUNNED) return;
        lastStaggerHit = level().getGameTime();
        stagger += amount;
        if (stagger >= staggerCapacity()) collapse();
    }

    /** Knocked down, stunned and open, with its stagger bar empty. */
    void collapse() {
        stagger = 0;
        pounceAir = 0; // out of the air: no bite on the way down
        if (chargeLeft > 0) endCharge();
        combat.stun(dev.primordia.core.companion.StaggerRules.COLLAPSE_TICKS);
        dev.primordia.neoforge.weapon.GiantBones.felled(this);
        playSound(PrimordiaSounds.STAGGER.get(), 1.4f, 0.8f);
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(0.3), getZ(), 2, getBbWidth() * 0.3, 0.1, getBbWidth() * 0.3, 0);
            for (ServerPlayer p : sl.getPlayers(p -> p.distanceToSqr(this) < 24 * 24)) {
                dev.primordia.neoforge.network.Net.send(p, dev.primordia.neoforge.network.CombatFeedbackPayload.shake(0.35));
                dev.primordia.neoforge.progress.Prompts.show(p, dev.primordia.core.journal.InstinctPrompts.Prompt.STAGGER);
                dev.primordia.neoforge.progress.Prompts.meet(p, "fighting");
            }
        }
    }

    void clearStagger() { stagger = 0; }

    void scaleStagger(double by) { stagger *= by; }

    /** What its stagger bar holds. */
    public double staggerCapacity() {
        return champion.on() ? dev.primordia.core.companion.StaggerRules.championCapacity(getMaxHealth())
                : dev.primordia.core.companion.StaggerRules.capacity(getMaxHealth(), rank());
    }

    /** Test hook: empties the stagger bar. */
    public void clearStaggerForTest() { stagger = 0; }

    /** Drains the bar when nobody has hit it for a while, and shows it to players close by. */
    private void staggerTick() {
        if (!staggers() || !isAlive() || presence()) { clearStaggerBar(); stagger = 0; return; }
        double cap = staggerCapacity();
        stagger = dev.primordia.core.companion.StaggerRules.decay(stagger, cap, level().getGameTime() - lastStaggerHit);
        if (!dev.primordia.neoforge.util.Ticks.every(this, 5)) return;
        boolean down = combat.phase() == dev.primordia.core.companion.MoveRules.Phase.STUNNED;
        // The apex's shows whenever its health bar does; an alpha's or giant's once it is in a fight.
        boolean show = isApex() || stagger > 0 || down || getTarget() != null;
        if (!show) { clearStaggerBar(); return; }
        if (staggerBar == null) {
            staggerBar = new net.minecraft.server.level.ServerBossEvent(Notify.text("entity.creature_entity.stagger"),
                    net.minecraft.world.BossEvent.BossBarColor.YELLOW, net.minecraft.world.BossEvent.BossBarOverlay.NOTCHED_6);
        }
        net.minecraft.network.chat.MutableComponent says = Component.literal(down ? "Staggered!" : "Stagger");
        // An apex with a bar of its own has this one as a line under it.
        if (apexBar != null && dev.primordia.core.look.BossBarLook.of(apexBody()) != null)
            says.withStyle(st -> st.withInsertion(dev.primordia.core.look.BossBarLook.stagger(apexBar.getId(), down)));
        staggerBar.setName(says);
        staggerBar.setProgress(down ? 1f : (float) Math.min(1, stagger / cap));
        double r = isApex() || champion.on() ? dev.primordia.core.progress.StageGoals.APEX_BAR_RANGE : 24;
        for (ServerPlayer p : java.util.List.copyOf(staggerBar.getPlayers())) {
            if (!p.isAlive() || p.level() != level() || p.distanceToSqr(this) > r * r) staggerBar.removePlayer(p);
        }
        for (ServerPlayer p : ((ServerLevel) level()).getPlayers(p -> p.distanceToSqr(this) <= r * r)) staggerBar.addPlayer(p);
    }

    /** The health and stagger bars it has shown so far, for tests. */
    public java.util.List<net.minecraft.server.level.ServerBossEvent> bossBars() {
        return java.util.stream.Stream.of(java.util.Optional.ofNullable(apexBar), java.util.Optional.ofNullable(staggerBar)).flatMap(java.util.Optional::stream).toList();
    }

    private void clearStaggerBar() {
        if (staggerBar != null) staggerBar.removeAllPlayers();
    }

    private void clearApexBar() {
        if (apexBar != null) apexBar.removeAllPlayers();
    }

    /**
     * Jumper legs: crouch for a moment (the tell), then leap at a target a few blocks off. A wild pouncer bites
     * what it lands on and then lands spent, hit or miss, so a sidestep earns an opening; a pack member just leaps.
     */
    private void pounceTick() {
        if (pounceCooldown > 0) pounceCooldown--;
        LivingEntity t = getTarget();
        if (!isTame()) {
            if (pounceAir > 0) pounceAirTick(t);
            if (brain.runs() || combat.busy() || t == null || pounceCooldown > 0 || !onGround() || !getSensing().hasLineOfSight(t)
                    || dev.primordia.neoforge.civ.war.Sieges.keepsPost(this)) return;
            double d = distanceTo(t);
            if (d < CompanionRules.POUNCE_MIN || d > CompanionRules.POUNCE_MAX || !combat.slotFree(t)) return;
            startPounce(false);
            return;
        }
        if (pounceCrouch > 0) {
            getNavigation().stop();
            if (--pounceCrouch == 0) {
                if (t != null && t.isAlive() && onGround()) leapAt(t);
                pounceCooldown = CompanionRules.POUNCE_COOLDOWN_TICKS;
            }
            return;
        }
        if (t == null || pounceCooldown > 0 || !onGround() || !getSensing().hasLineOfSight(t)) return;
        double d = distanceTo(t);
        if (d < CompanionRules.POUNCE_MIN || d > CompanionRules.POUNCE_MAX) return;
        pounceCrouch = CompanionRules.POUNCE_CROUCH_TICKS;
        lookAt(t, 30, 30);
    }

    boolean pounceReady(LivingEntity t) { return pounceCooldown <= 0 && onGround() && getSensing().hasLineOfSight(t); }

    /** @param gliding it spreads its wings on the way */
    void startPounce(boolean gliding) {
        pounceCooldown = CompanionRules.POUNCE_COOLDOWN_TICKS;
        combat.tell(dev.primordia.core.companion.MoveRules.Kind.POUNCE, () -> {
            pounceLeap();
            if (gliding && pounceAir > 0 && getTarget() != null) moves.glideTo(getTarget().position());
        });
    }

    /** Leaps along the locked aim, as far as the target was when the aim locked. */
    private void pounceLeap() {
        LivingEntity t = getTarget();
        if (t == null || !t.isAlive() || !onGround()) { combat.strikeDone(); return; }
        double reach = Math.max(0, Math.hypot(t.getX() - getX(), t.getZ() - getZ()) - 1);
        double yaw = Math.toRadians(combat.lockedYaw()), v = CompanionRules.pounceSpeed(reach);
        setDeltaMovement(-Math.sin(yaw) * v, CompanionRules.POUNCE_UP, Math.cos(yaw) * v);
        hasImpulse = true;
        hurtMarked = true;
        pounceAir = dev.primordia.core.companion.MoveRules.LEAP_TIMEOUT_TICKS;
        playSound(PrimordiaSounds.LEAP.get(), 1.0f, 0.8f);
    }

    private void leapAt(LivingEntity t) {
        double dx = t.getX() - getX(), dz = t.getZ() - getZ(), d = Math.hypot(dx, dz);
        if (d < 1e-3) return;
        double v = CompanionRules.pounceSpeed(Math.max(0, d - 1));
        setDeltaMovement(dx / d * v, CompanionRules.POUNCE_UP, dz / d * v);
        hasImpulse = true;
        playSound(PrimordiaSounds.LEAP.get(), 1.0f, 0.8f);
    }

    /** In the air after a wild pounce: bite the target on contact, then land spent. */
    private void pounceAirTick(LivingEntity t) {
        pounceAir--;
        boolean started = pounceAir < dev.primordia.core.companion.MoveRules.LEAP_TIMEOUT_TICKS - 2;
        if (t != null && t.isAlive() && pounceBite && distanceTo(t) < getBbWidth() / 2 + t.getBbWidth() / 2 + 0.6) {
            pounceBite = false;
            float dmg = (float) (getAttributeValue(Attributes.ATTACK_DAMAGE) * dev.primordia.core.companion.MoveRules.POUNCE_DAMAGE);
            if (t.hurt(Stuns.creatureBlow(this, dev.primordia.core.companion.MoveRules.Kind.POUNCE), dmg)) {
                setLastHurtMob(t);
                playSound(PrimordiaSounds.HIT_HEAVY.get(), 1.0f, 0.9f);
                dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.BITE);
            }
        }
        if ((started && onGround()) || pounceAir <= 0 || isInWater()) {
            pounceAir = 0;
            pounceBite = true;
            combat.strikeDone();
        }
    }

    // ---- abilities (M4) ----------------------------------------------------------------------------------

    public boolean has(String ability) {
        return abilities.contains(ability);
    }

    /** How good it is at one, from 1, or 0 without it. */
    public int abilityLevel(String ability) { return has(ability) ? abilityLevels.getOrDefault(ability, 1) : 0; }

    /** The passive abilities its parts give it. */
    public Set<String> abilities() { return abilities; }

    /** Spit, Roar, Lunge, Dash, taking off, stealth: the moves its parts give it (server). */
    private final Temper temper = new Temper(this);

    /** Its nature, and what it has lived through. */
    public Temper temper() { return temper; }

    void showTemperament(@Nullable dev.primordia.core.anim.Personality p) { entityData.set(TEMPERAMENT, (byte) (p == null ? 0 : p.ordinal() + 1)); }

    /** Server: off a height on open wings, down on {@code to}. */
    void dropOnto(net.minecraft.world.phys.Vec3 to) { moves.takeOff(to); }

    private final CreatureMoves moves = new CreatureMoves(this);
    private final CombatState combat = new CombatState(this);
    private final PartMoves partMoves = new PartMoves(this);
    private final AllyMoves allyMoves = new AllyMoves(this);
    /** Taunted (an ally's Stand guard or Nip): it attacks this one until the time runs out. */
    @Nullable private LivingEntity tauntedBy;
    private long tauntUntil;
    /** Its moves and guarded sides, from its parts (server). */
    private dev.primordia.core.companion.MoveRules.Body fight = dev.primordia.core.companion.MoveRules.Body.PLAIN;

    /** Its moves and guarded sides, from its parts. */
    public dev.primordia.core.companion.MoveRules.Body fight() { return fight; }

    CreatureMoves moves() { return moves; }

    /** Looses its body's own shot at {@code t}, for a guard that shoots from its post. False if it has none; while the shot recharges it waits. */
    public boolean looseShot(LivingEntity t) {
        if (!dev.primordia.core.companion.Shot.isRanged(abilities())) return false;
        moves.shoot(t);
        return true;
    }

    /** Whether it has a shot of its own. */
    public boolean shoots() { return dev.primordia.core.companion.Shot.isRanged(abilities()); }

    /** It shoots at {@code t} with its player, whatever its wait, or as soon as it can. */
    public void shootNow(LivingEntity t) { moves.shootNow(t); }

    /** It can't shoot for so many ticks. */
    public void holdFire(int ticks) { moves.holdFire(ticks); }

    /** Whether it has its shot ready (server). */
    public boolean shotReady() { return moves.shotReady(); }

    /** Whether the shot that hurts it now is the first to meet the move it is winding up. */
    public boolean meetsWindUp() { return combat.meets(); }

    /** The move it is winding up comes to nothing. */
    public void spoilMove() { combat.spoil(); }

    /** Test hook: roars at once. */
    public void roarForTest() { moves.roar(); }

    PartMoves partMoves() { return partMoves; }

    /** Sets these moves recharging as if it had just made them, so that a test can watch another. */
    public void spendMoves(dev.primordia.core.companion.MoveRules.Kind... kinds) { for (var k : kinds) if (k == dev.primordia.core.companion.MoveRules.Kind.CHARGE) chargeCooldown = dev.primordia.core.progress.StageGoals.CHARGE_COOLDOWN_TICKS; else partMoves.spend(k); }

    AllyMoves allyMoves() { return allyMoves; }

    private final PackFight packFight = new PackFight(this);

    /** Its answers to wind-ups and its place around a boss, as a pack creature (server). */
    public PackFight packFight() { return packFight; }

    /** What its current tell or strike is aimed at, holding one of that one's attack slots; null when none (server). */
    @Nullable public LivingEntity attackingTarget() { return combat.attackingTarget(); }

    /** The move it is making now sweeps up whoever stands near (server). */
    boolean strikesWide() { return combat.busy() && dev.primordia.core.companion.MoveRules.wide(combat.kind()); }

    /** You walk through your own companions: they neither push you nor hold you up in a tunnel. */
    @Override
    public void push(Entity by) {
        if (!level().isClientSide && isTame() && by instanceof CreatureEntity mate && mate.isTame() && (DryFeet.climbsOut(this) || DryFeet.climbsOut(mate))) return;
        if (!passesThrough(by)) super.push(by);
    }

    @Override
    protected void doPush(Entity other) {
        if (!passesThrough(other)) super.doPush(other);
    }

    private boolean passesThrough(Entity e) { return !level().isClientSide && dev.primordia.neoforge.skill.RunTechniques.makesWay(this, e) || isKnockedOut() || e instanceof CreatureEntity c && c.isKnockedOut()
            || e instanceof Player p && isTame() && !isVehicle() && p.getUUID().equals(getOwnerUUID()); }

    /** Held by an ally's pincers: it can't turn or walk (server). */
    public boolean isPinned() { return combat.pinned(); }

    /** Holds it so, or lets it go again (server). */
    public void pin(int ticks) { combat.pin(ticks); }

    public void unpin() { combat.unpin(); }

    /** A pack creature's signature move, from its body. */
    public dev.primordia.core.companion.SignatureMoves.Signature signature() { return allyMoves.signature(); }

    /** A pack creature's signature move is charged (server). */
    public boolean signatureReady() { return allyMoves.ready(); }

    /** Standing over its downed owner (a Loyal bond, plan A4): who, and ticks until it gets them up. */
    @Nullable private java.util.UUID standingOver;
    private int standLeft;

    @Nullable public java.util.UUID standingOver() { return standingOver; }

    /** Stands over its downed owner and gets them up when the time is up, if it is still standing. */
    public void standOver(ServerPlayer p) {
        standingOver = p.getUUID();
        standLeft = dev.primordia.core.companion.BondPerks.STAND_OVER_REVIVE_TICKS;
    }

    private void standOverTick() {
        if (standingOver == null) return;
        if (!(level().getPlayerByUUID(standingOver) instanceof ServerPlayer p) || !dev.primordia.neoforge.form.Forms.isDowned(p)) {
            standingOver = null;
            hold(null);
            return;
        }
        if (!BondFights.guarding(p, this) || dev.primordia.neoforge.form.Shaken.is(this)) { // a boss drove it off
            standingOver = null;
            p.displayClientMessage(Notify.text("entity.creature_entity.couldn_t_stay_by", getName().getString()).withStyle(net.minecraft.ChatFormatting.RED), false);
            return;
        }
        if (--standLeft <= 0) {
            standingOver = null;
            hold(null);
            dev.primordia.neoforge.form.Forms.revive(p, this);
        }
    }

    /** Answering an Allied player's Call (plan R1): fights beside them until the time runs out. */
    @Nullable private java.util.UUID helping;
    private long helpUntil;

    /** Comes to fight beside {@code p} for {@code ticks}. */
    public void helpFight(Player p, int ticks) {
        helping = p.getUUID();
        helpUntil = level().getGameTime() + ticks;
        dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.CALL);
    }

    /** Fighting beside a player who called it (server). */
    public boolean isHelping() { return helping != null; }

    /** The player it is helping, if they are here: its kills are theirs to answer for. */
    @Nullable public net.minecraft.server.level.ServerPlayer helped() {
        return helping != null && level().getPlayerByUUID(helping) instanceof net.minecraft.server.level.ServerPlayer p ? p : null;
    }

    private void helpTick() {
        if (helping == null || !dev.primordia.neoforge.util.Ticks.every(this, 10)) return;
        Player p = level().getPlayerByUUID(helping);
        if (p == null || !p.isAlive() || isTame() || level().getGameTime() >= helpUntil || distanceToSqr(p) > 64 * 64) {
            if (getTarget() != null && getTarget() != p) setTarget(null);
            helping = null;
            return;
        }
        LivingEntity foe = foeOf(p);
        if (foe != null && getTarget() != foe) setTarget(foe);
        else if (foe == null && getTarget() == null && distanceTo(p) > 5) getNavigation().moveTo(p, 1.2);
    }

    /** Another player's pet, or a member of a player's tribe: a wild helper never fights those. */
    private static boolean playersOwn(LivingEntity e) {
        if (e instanceof CreatureEntity c) return c.groupOwner().isEmpty() ? c.isTame() : dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c).isPresent();
        return e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null;
    }

    /** What is fighting {@code p} right now: what hit them, what they hit, or what is hunting them. */
    @Nullable private LivingEntity foeOf(Player p) {
        String mine = dev.primordia.neoforge.social.Social.species(this);
        java.util.function.Predicate<LivingEntity> ok = e -> e != null && e.isAlive() && e != this && e != p && !(e instanceof Player)
                && !(e instanceof CreatureEntity c && (c.isOwnedBy(p) || dev.primordia.neoforge.social.Social.species(c).equals(mine)))
                && !playersOwn(e) && !(p instanceof net.minecraft.server.level.ServerPlayer sp && !dev.primordia.neoforge.tribe.RivalCamps.fairGame(sp, e))
                && distanceToSqr(e) < 32 * 32;
        LivingEntity hurtBy = p.getLastHurtByMob();
        if (ok.test(hurtBy) && p.tickCount - p.getLastHurtByMobTimestamp() < 200) return hurtBy;
        LivingEntity hit = p.getLastHurtMob();
        if (ok.test(hit) && p.tickCount - p.getLastHurtMobTimestamp() < 200) return hit;
        return level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(16), m -> m.getTarget() == p && ok.test(m))
                .stream().findFirst().orElse(null);
    }

    /** Where the whistle told it to hold (it fights what comes, then walks back), or null when it follows you. */
    @Nullable private BlockPos holdAt;

    @Nullable public BlockPos holdAt() { return holdAt; }

    /** Holds at {@code pos} (null: back to following). Not saved: a hold is for one fight. */
    public void hold(@Nullable BlockPos pos) {
        holdAt = pos == null ? null : pos.immutable();
        if (pos != null) getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.2);
    }

    private void holdTick() {
        if (holdAt == null || getTarget() != null || !dev.primordia.neoforge.util.Ticks.every(this, 20)) return;
        if (!isTame() || isDowned() || order == Order.NEST) { holdAt = null; return; }
        if (blockPosition().distSqr(holdAt) > 4) getNavigation().moveTo(holdAt.getX() + 0.5, holdAt.getY(), holdAt.getZ() + 0.5, 1.1);
    }

    /** What it keeps for its field skill in the pack and for its care at the Nest (server, not saved). */
    public final dev.primordia.neoforge.nest.PackSkills.Field field = new dev.primordia.neoforge.nest.PackSkills.Field();

    /** Turns {@code m} on this creature for {@code ticks}: a Guard's field skill. */
    public void drawAttention(net.minecraft.world.entity.Mob m, int ticks) { AllyMoves.taunt(m, this, ticks); }

    /** Makes it attack {@code by} for {@code ticks}, whatever else it was after. */
    void taunt(LivingEntity by, int ticks) {
        tauntedBy = by;
        tauntUntil = level().getGameTime() + ticks;
        setTarget(by);
    }

    /** Who is taunting it now, or null. */
    @Nullable LivingEntity taunter() { return tauntedBy; }

    private void tauntTick() {
        if (tauntedBy == null) return;
        if (!tauntedBy.isAlive() || level().getGameTime() >= tauntUntil || isTame()) { tauntedBy = null; return; }
        if (threat.leads()) return; // a boss in a fight weighs the taunt itself
        if (getTarget() != tauntedBy) setTarget(tauntedBy);
    }

    /** An ally's charge: runs along its aim like the apex's (see {@link #chargeTick}). */
    void startAllyCharge() {
        chargeLeft = chargeRun = dev.primordia.core.progress.StageGoals.CHARGE_TICKS;
        dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.ROAR);
    }

    /** Test hook: the first so many ticks of its signature charge at its target. */
    public void chargeForTest(int ticks) {
        startAllyCharge();
        for (int i = 0; i < ticks && isCharging(); i++) chargeRunTick(getTarget());
    }

    /** For a moment after a tail slam its rear is soft, armoured or not (server). */
    public boolean rearExposed() { return partMoves.rearExposed(); }

    /** Leaps and glides toward {@code to} (a wild glider's bout; see GliderGoal). */
    public void glideTo(net.minecraft.world.phys.Vec3 to) { moves.takeOff(to); }

    /** This animal's colour variation within its species, or -1 for the species' own colours. */
    public int colourVariant() { return entityData.get(COLOUR_VARIANT); }

    public void setColourVariant(int v) { entityData.set(COLOUR_VARIANT, v); }

    public boolean isGliding() { return entityData.get(GLIDING); }

    void setShed(boolean on) { entityData.set(SHED, on); }

    public void setGliding(boolean g) { if (isGliding() != g) entityData.set(GLIDING, g); }

    public boolean isHanging() { return entityData.get(HANGING); }

    public void setHanging(boolean h) { if (isHanging() != h) entityData.set(HANGING, h); }

    /** Server: whether a dash's dodge is on. */
    public boolean isDodging() { return moves.isDodging(); }

    private static final ResourceLocation SPRINT_ID = ResourceLocation.fromNamespaceAndPath("primordia", "sprint");
    private static final ResourceLocation SWIM_ID = ResourceLocation.fromNamespaceAndPath("primordia", "swim");
    private static final ResourceLocation NIGHT_EYES_ID = ResourceLocation.fromNamespaceAndPath("primordia", "night_eyes");
    private int pounceCrouch, pounceCooldown, pounceAir;
    /** The pounce in the air may still bite (one bite per leap). */
    private boolean pounceBite = true;
    private static final ResourceLocation STRIKE_ID = ResourceLocation.fromNamespaceAndPath("primordia", "strike");

    private void serverAbilityTick() {
        if (outTicks == 0 && !isKnockedOut() && getPersistentData().contains(TAG_OUT)) { // saved while it lay there
            outTicks = getPersistentData().getInt(TAG_OUT);
            entityData.set(KNOCKED_OUT, true);
        }
        if (isKnockedOut()) {
            outTick();
            return;
        }
        if (shyTicks > 0 && shyTicks-- % 20 == 0) runFrom(level().getNearestPlayer(this, 16));
        else if (runs() && tickCount % 5 == 0 && getNavigation().isDone()) makeOff(level().getNearestPlayer(this, 16)); // a short way out: on with the next
        if (isDowned()) {
            // While the owner is dead the clock waits: they can't feed it, and they'll bring it back on respawn.
            if (getOwner() instanceof Player owner && owner.isDeadOrDying()) return;
            if (getOwner() == null && getOwnerUUID() != null) return; // owner offline: wait for them
            // Forgiving downs (0.25): a companion's clock stops while an ally stands with it, and if it runs out with
            // nothing hunting it, it gets up on its own. Town and siege guards keep their own rules.
            // Where death is for good, near a boss fight the clock never waits and never kills (see RecoveryRules.PACK_SPARED_RANGE).
            // Where it faints instead, a boss fight is no different: it would only come back into it for ever.
            if (isTame() && !bossDown && dev.primordia.neoforge.util.Ticks.every(this, 20)) bossDown = spared();
            if (isTame() && !bossDown && dev.primordia.neoforge.form.Forms.allyHolding(this)) return;
            if (--downedTicks <= 0 && isTame() && (bossDown || !dev.primordia.neoforge.form.Forms.threatened(this))) {
                getUp((float) CompanionRules.SELF_RECOVER_HEALTH);
                if (getOwner() instanceof ServerPlayer owner)
                    Notify.event(owner, "pack", genome(), "entity.creature_entity.got_up_alone", getName().getString());
            } else if (downedTicks <= 0) {
                downedUnrescued();
            } else if (downedTicks % 20 == 0 && level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.DAMAGE_INDICATOR, getX(), getY() + getBbHeight(), getZ(), 2, 0.2, 0.1, 0.2, 0);
            }
            return;
        }
        if (dev.primordia.neoforge.util.Ticks.every(this, 10)) divesOrNot();
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            toggle(speed, SPRINT_ID, has(Abilities.SPRINT) && getTarget() != null, CompanionRules.SPRINT_MULTIPLIER - 1);
            toggle(speed, SWIM_ID, has(Abilities.SWIM) && isInWater(), CompanionRules.SWIM_MULTIPLIER - 1);
        }
        var follow = getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null && dev.primordia.neoforge.util.Ticks.every(this, 20))
            toggle(follow, NIGHT_EYES_ID, has(Abilities.NIGHT_EYES) && level().isNight(), CompanionRules.NIGHT_EYES_RANGE - 1);
        if (has(Abilities.POUNCE) || pounceAir > 0) pounceTick();
        if (has(Abilities.GLIDE) && !onGround() && getDeltaMovement().y < -CompanionRules.GLIDE_MAX_FALL) {
            setDeltaMovement(getDeltaMovement().x, -CompanionRules.GLIDE_MAX_FALL, getDeltaMovement().z);
        }
        combat.tick();
        partMoves.tick();
        if (isTame()) packFight.tick();
        allyMoves.tick();
        tauntTick();
        holdTick();
        helpTick();
        standOverTick();
        staggerTick();
        if (isAlive() && !dev.primordia.neoforge.tidepool.TidePool.isMicroSwimmer(this)) moves.tick();
        if (has(Abilities.INTIMIDATE) && dev.primordia.neoforge.util.Ticks.every(this, CompanionRules.INTIMIDATE_INTERVAL_TICKS)) {
            LivingEntity owner = getOwner();
            for (Monster m : level().getEntitiesOfClass(Monster.class, getBoundingBox().inflate(CompanionRules.INTIMIDATE_RADIUS))) {
                LivingEntity t = m.getTarget();
                if (t == this || (owner != null && t == owner) || !isTame()) {
                    m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0));
                    m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0));
                }
            }
        }
    }

    private static void toggle(net.minecraft.world.entity.ai.attributes.AttributeInstance inst, ResourceLocation id, boolean on, double amount) {
        if (on) inst.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        else inst.removeModifier(id);
    }

    /** Bites hit harder on open or soft targets; a pack helps through its signature moves, not a flat bonus. */
    @Override
    public boolean doHurtTarget(Entity target) {
        return claw().isEmpty() ? bites(target) : dev.primordia.neoforge.weapon.WeaponBlows.bite(this, () -> bites(target));
    }

    private boolean bites(Entity target) {
        double mult = moves.ambush();
        // Out of the dark, or out of the sun, at someone who can't see it coming.
        if (target instanceof ServerPlayer p && dev.primordia.neoforge.dwell.PlayerElements.surprises(this, p) && mult == 1)
            mult = dev.primordia.core.companion.StealthRules.AMBUSH_MULTIPLIER;
        double bite = target instanceof LivingEntity victim ? biteMultiplier(this, has(Abilities.BITE), victim) : 1;
        if (bite > 1) {
            mult *= bite;
            dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.BITE);
        }
        var attack = getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack == null || mult == 1) return super.doHurtTarget(target);
        attack.addOrUpdateTransientModifier(new AttributeModifier(STRIKE_ID, mult - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        try {
            return super.doHurtTarget(target);
        } finally {
            attack.removeModifier(STRIKE_ID);
        }
    }

    /**
     * The bite bonus is earned: bite parts hit harder when the target is open (a spent or stunned creature) or the
     * hit lands on its soft side. Shared by creatures and evolved players.
     */
    public static double biteMultiplier(LivingEntity attacker, boolean hasBite, LivingEntity victim) {
        if (!hasBite) return 1;
        return dev.primordia.core.companion.MoveRules.biteMultiplier(true, HitSides.of(victim, attacker.position()));
    }

    /**
     * The share of a shot from {@code from} that reaches it: damage, poison, slow and acid pool alike
     * ({@code SpitGlob.share} asks for all of them). All of it, except for a boss whose hide turns some of it away.
     */
    public double shotShare(dev.primordia.core.companion.Shot shot, net.minecraft.world.phys.Vec3 from) {
        return weakness.applies() ? weakness.shotShare(from) : 1;
    }

    /** Its owner is impressing this one right now (server). */
    private boolean ownerIsWooing(LivingEntity target) {
        return !level().isClientSide && isTame() && target instanceof CreatureEntity wooed
                && (wooed.arena != null && wooed.arena.trial() != null || wooed.impress().active() && getOwner() instanceof Player o && wooed.impress().includes(o));
    }

    /** Without creature PvP (the default), pack creatures never fight players or other players' creatures. */
    @Override
    public boolean canAttack(LivingEntity target) {
        if (!level().isClientSide && (runs() || presence())) return false;
        // Tribe guards, hunters and raiders leave the Tide Pool's small life alone (Spawnlings and micro-swimmers).
        if (!level().isClientSide && dev.primordia.neoforge.tidepool.TidePool.protectedFromGroups(this, target)) return false;
        if (target instanceof CreatureEntity out && (out.isKnockedOut() || out.yielded)) return false;
        if (ownerIsWooing(target) || leash.returning()) return false;
        if (!level().isClientSide && !ground.minds(target)) return false; // it holds its ground in its arena
        if (!level().isClientSide && arena != null && arena.trial() != null && !arena.trial().tests(target)) return false;
        if (!dev.primordia.neoforge.PrimordiaConfig.creaturePvp() && isTame()) {
            if (target instanceof Player) return false;
            if (target instanceof CreatureEntity other && other.isTame() && !isFriendlyWith(other)) return false;
        }
        if (!level().isClientSide && staggers() && BossRecovery.down(target)) return false; // a boss leaves the fallen be
        if (bossUnstick.ring().outside(target)) return false; // its fight stays in its lair
        return super.canAttack(target);
    }

    /**
     * A befriended creature sides with its owner's whole team: their players and their creatures. A species or
     * settlement member also sides with everyone who shares that species, online or not.
     */
    @Override
    public boolean isAlliedTo(Entity other) {
        if (isTame() && dev.primordia.neoforge.team.Teams.allied(this, other)) return true;
        if (groupOwner != null && !level().isClientSide && dev.primordia.neoforge.ownership.Ownership.allied(this, other)) return true;
        if (isGiant() && dev.primordia.neoforge.civ.vehicle.GiantSongs.spares(this, other)) return true;
        return super.isAlliedTo(other);
    }

    /** Same owner, owners on the same team, or members of the same species. */
    public boolean isFriendlyWith(CreatureEntity other) {
        if (!isTame() || !other.isTame()) return false;
        if (dev.primordia.neoforge.team.Teams.allied(this, other)) return true;
        return !level().isClientSide && (groupOwner != null || other.groupOwner != null)
                && dev.primordia.neoforge.ownership.Ownership.allied(groupOwner != null ? this : other, groupOwner != null ? other : this);
    }

    /** Its player owner, or any player who leads its species or settlement. */
    @Override
    public boolean isOwnedBy(LivingEntity entity) {
        if (super.isOwnedBy(entity)) return true;
        return groupOwner != null && entity instanceof Player p && !level().isClientSide
                && dev.primordia.neoforge.ownership.Ownership.canCommand(p, this);
    }

    /** It gave up a fight for good (memory-only: whoever does is never saved). */
    private boolean yielded;

    public boolean hasYielded() { return yielded; }

    /** It sits down with its hands up: it does nothing more, and nobody can hurt it. */
    public void yieldFight() {
        yielded = true;
        combat.cancel();
        champion.over();
        setTarget(null);
        getNavigation().stop();
        removeAllEffects();
        clearFire();
        setInSittingPose(true);
        setNoAi(true);
        setInvulnerable(true);
    }

    public Optional<dev.primordia.core.ownership.Owner> groupOwner() { return Optional.ofNullable(groupOwner); }

    /** Use {@link dev.primordia.neoforge.ownership.Ownership#assign} so the roster stays up to date. */
    public void setGroupOwner(@Nullable dev.primordia.core.ownership.Owner owner) {
        boolean was = groupOwner != null;
        this.groupOwner = owner != null && owner.isGroup() ? owner : null;
        if (was != (groupOwner != null) && isTame() && genome != null && !level().isClientSide) { // a tribe's own have their part stats
            float share = getHealth() / Math.max(1, getMaxHealth());
            applyStats(StatCalculator.profile(genome, PartDataLoader.INSTANCE));
            growWithOwner();
            setHealth(Math.max(1, share * getMaxHealth()));
        }
        if (groupOwner != null) dropWildMark(); // a tribe member is no longer rotating wildlife, even if it turns wild again
    }

    /** It is wild no longer. What is at home in the water still swims; a wader walks round the water again. */
    private void dropWildMark() {
        if (wildMark != null) setWildMark(null);
    }

    /** Taming clears the spawned mark, so a creature that later turns wild again is never rotated out. */
    @Override
    public void setTame(boolean tame, boolean applyTamingSideEffects) {
        super.setTame(tame, applyTamingSideEffects);
        if (tame) dropWildMark();
        refreshDimensions(); // owned creatures are slim enough for a door
    }

    /** Whether players can start an Impress encounter with this creature (Tide Pool micro-swimmers can't). */
    protected boolean canBeImpressed() {
        return !isGiant() && !presence() && arena == null; // a giant has no interest in your songs
    }

    /** Spawner-made wild creatures follow the spawner's despawn rules; everything else keeps the vanilla ones. */
    @Override
    public void checkDespawn() {
        if (homeNest != null && (tickCount + getId()) % 100 == 0 && level() instanceof net.minecraft.server.level.ServerLevel sl)
            dev.primordia.neoforge.wild.Settled.leaveNest(this, sl);
        if (wildMark != null && level() instanceof net.minecraft.server.level.ServerLevel sl) {
            if (dev.primordia.neoforge.wild.spawn.WildSpawner.shouldDespawn(this, sl)) discard();
            return;
        }
        super.checkDespawn();
    }

    /** Owned creatures never despawn, whoever is online. */
    @Override
    public boolean removeWhenFarAway(double distance) {
        if (isTame() || groupOwner != null) return false;
        return super.removeWhenFarAway(distance);
    }

    @Override
    public boolean canDrownInFluidType(net.neoforged.neoforge.fluids.FluidType type) {
        return elements.drowns() && super.canDrownInFluidType(type);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, net.minecraft.world.damagesource.DamageSource source) {
        if (has(Abilities.GLIDE)) return false;
        // Measured here, not as an attribute: a planet's low gravity makes every jump higher.
        double forgiven = CompanionRules.fallForgiven(getAttributeValue(Attributes.JUMP_STRENGTH) + getJumpBoostPower(), getGravity());
        return super.causeFallDamage((float) Math.max(0, distance - forgiven), multiplier, source);
    }

    // ---- orders (M4) -------------------------------------------------------------------------------------

    public Order order() {
        return order;
    }

    public void setOrder(Order o) {
        if (order == Order.NEST && o != Order.NEST) {
            NestKeeping.leave(this, keptAt);
            if (!level().isClientSide) dev.primordia.neoforge.tribe.Pens.forget(this); // out of a Pen too, if it was in one
            keptAt = null;
            setReefHome(false);
            clearRestriction();
            if (groupOwner == null) { // its Nest's work stays at the Nest; its role goes with it
                work.dropCarried(this);
                work.set(this, dev.primordia.core.work.Job.NONE, null);
            }
        }
        if (o == Order.NEST) {
            // Only NestKeeping.send gives a creature a Nest to live at; without one it simply stays.
            if (keptAt != null) {
                keepAt(keptAt, (int) Math.max(NestKeeping.RADIUS, getRestrictRadius()));
                return;
            }
            o = Order.STAY;
        }
        order = o;
        if (o == Order.FOLLOW) elements.toldToFollow();
        boolean stay = o == Order.STAY;
        setOrderedToSit(stay);
        setInSittingPose(stay);
        if (stay) {
            getNavigation().stop();
            setTarget(null);
        }
        if (o != Order.HUNT && getTarget() instanceof Monster) setTarget(null);
    }

    /** The Nest this creature lives at (the Nest order), or null. */
    @Nullable private BlockPos keptAt;

    @Nullable public BlockPos keptAt() { return keptAt; }

    /**
     * Kept in a tribe's Pen round the post at {@code post} (Palworld audit, idea 10): it leaves its Nest and its job, and
     * takes the Nest order so it is out of the pack, with the post as where it is kept. Only {@code tribe/Pens} calls this.
     */
    public void penAt(BlockPos post, int radius) {
        if (order == Order.NEST) NestKeeping.leave(this, keptAt);
        work.dropCarried(this);
        work.set(this, dev.primordia.core.work.Job.NONE, null);
        work.setRole("");
        work.setPin("");
        keepAt(post, radius);
    }

    /** Lives around the Nest at {@code nest}: roams within {@code radius} blocks and guards it. See NestKeeping.send. */
    void keepAt(BlockPos nest, int radius) {
        order = Order.NEST;
        keptAt = nest.immutable();
        setOrderedToSit(false);
        setInSittingPose(false);
        getNavigation().stop();
        setTarget(null);
        restrictTo(keptAt, radius);
    }

    /**
     * Whether it goes after its owner as a pet does. Not at its Nest (the Nest order), and not as a tribe's or town's
     * member: a companion that joined the camp keeps its old owner, so the pet follow used to pull it off its job or
     * the Totem whenever its tribe goals paused, and teleport it to that player once they were 12 blocks off
     * (playtest, Dec 2026: "creatures based at the nest keep teleporting to me, even on job or defend"). Members follow
     * a player only by Rally or the Bone Whistle's pick ({@code TribeGoals.RallyGoal}).
     */
    public boolean followsOwner() {
        return order != Order.NEST && groupOwner == null;
    }

    /** A creature living at its Nest or in a tribe doesn't teleport to its owner (see also the follow goal in registerGoals). */
    @Override
    public boolean shouldTryTeleportToOwner() {
        return followsOwner() && !elements.waits() && !PackStalk.reads(this) && !ownerInAnotherPrize() && !LostCompanions.holdsBack(this) && super.shouldTryTeleportToOwner();
    }

    /** Whether the owner is inside a boarded prize this creature isn't in: it only crosses by the door, with them. */
    private boolean ownerInAnotherPrize() {
        if (!(getOwner() instanceof net.minecraft.world.entity.Entity o) || o.level() != level()) return false;
        int theirs = dev.primordia.neoforge.voyage.Interiors.plotOf(o);
        return dev.primordia.core.voyage.fight.BoardRules.hostilePlot(theirs) && theirs != dev.primordia.neoforge.voyage.Interiors.plotOf(this);
    }

    // ---- downed and revive (M4 co-op) --------------------------------------------------------------------

    /** Down and helpless: a companion or guard waiting to be got up, or anything knocked out. */
    public boolean isDowned() {
        return entityData.get(DOWNED) || isKnockedOut();
    }

    // ---- knocked out (core.companion.WeaponRules) ---------------------------------------------------------

    /** Out cold from a stunning hit, at 1 health: it can be befriended as it lies there. */
    public boolean isKnockedOut() { return entityData.get(KNOCKED_OUT); }

    private static final String TAG_BATTLE = "PrimordiaBattle", TAG_HEALER = "PrimordiaBattleHealer", TAG_MADE = "PrimordiaBattleMade";
    /** How long one made for a battle may take to come to the ground, knocked out, before it is a body where it is. */
    private static final int DROP_TICKS = 40;

    /**
     * Makes it a troop of a battle: when it falls it is dead or knocked out by the rules of {@link
     * dev.primordia.core.companion.KnockoutRules}, and the knocked out lie there until {@link #leaveBattle}. Whoever runs a
     * battle, siege or raid says so here, and nothing else turns it on. Never for a named companion, which falls as it
     * always does. Call it again when the healer falls. Each fall posts a {@link BattleFallEvent}.
     *
     * @param rank   the troop's rank, 1 for the lowest
     * @param healer whether its party has a healer
     * @param made   made for this battle, from a record: knocked out, it is a creature no more, only one of its {@link
     *               BattleBodies}. A citizen or guard that lives on after the battle is not
     */
    public void enterBattle(int rank, boolean healer, boolean made) {
        getPersistentData().putBoolean(TAG_MADE, made);
        getPersistentData().putInt(TAG_BATTLE, Math.max(1, rank));
        getPersistentData().putBoolean(TAG_HEALER, healer);
    }

    /** The battle is over: one that lies knocked out comes round in its own time. */
    public void leaveBattle() {
        getPersistentData().remove(TAG_BATTLE);
        getPersistentData().remove(TAG_HEALER);
        getPersistentData().remove(TAG_MADE);
    }

    /** A troop of a battle that is still on (server). */
    public boolean isBattling() { return getPersistentData().contains(TAG_BATTLE); }

    /** Fights in a battle on a battlefield, which shows and sounds its blows itself. */
    private boolean onField() { return dev.primordia.neoforge.civ.field.FieldLevel.is(level().dimension()) && isBattling(); }

    /** How the last hit landed (server): on a guarded side, a soft one, or neither. */
    public dev.primordia.core.companion.MoveRules.HitKind lastHit() {
        return lastHitKind == null ? dev.primordia.core.companion.MoveRules.HitKind.PLAIN : lastHitKind;
    }

    /** Which way the blow that felled it throws it, blocks a tick, until it has been thrown. */
    @Nullable
    private net.minecraft.world.phys.Vec3 flung;

    /** It falls to a blow that throws it (server). */
    public void fling(net.minecraft.world.phys.Vec3 way) { flung = way; }

    private void flies() {
        if (flung == null) return;
        setDeltaMovement(flung);
        setOnGround(false);
        hasImpulse = true;
        flung = null;
    }

    /** The sculpted body it wears as an apex, or null. */
    @Nullable
    public String apexBody() { return isApex() ? dev.primordia.core.look.ApexLook.of(genome) : null; }

    /** Whether it dies as a body does ({@link dev.primordia.core.anim.DeathMotion}): not a troop, which falls in its own way, nor one that lay there already. */
    public boolean fallsDead() { return deathTime > 0 && squadMarks() == 0 && !isDowned(); }

    private boolean laid;
    private float wasFaded, isFaded;

    /** Client: lies there dead in a scene, at a tick of its death, with so much of its colour gone. Told every tick. */
    public void laid(int tick, double faded) {
        wasFaded = laid ? isFaded : (float) faded;
        isFaded = (float) faded;
        laid = true;
        deathTime = tick;
    }

    /** Client: how far its colour and its light have gone out of it as it dies, 0 to 1. */
    public float faded(float pt) {
        if (laid) return net.minecraft.util.Mth.lerp(pt, wasFaded, isFaded);
        if (deathTime <= 0) return 0;
        String body = apexBody();
        double from = dev.primordia.core.anim.DeathMotion.lands(body, isApex()), to = dev.primordia.core.anim.DeathMotion.ticks(body, isApex());
        return (float) net.minecraft.util.Mth.clamp((deathTime - 1 + pt - from) / (to - from), 0, 1);
    }

    /** Client: this body is only drawn, so nobody can point at it. */
    private boolean scenery;

    public void scenery() { scenery = true; }

    @Override
    public boolean isPickable() { return !scenery && super.isPickable(); }

    /** Client: a staged moment holds this body in a pose. */
    public void staged(dev.primordia.core.anim.FightPose pose) { animator.staged(pose); }

    /** Client: whether its eyes have closed for good. */
    public boolean eyesShut() { return deathTime > 0 && dev.primordia.core.anim.DeathMotion.shut(apexBody(), isApex(), deathTime); }

    /** The dead of a battle lie where they fell until it is over. Everything else dies in its own time, and its Remains lie as it fell. */
    @Override
    protected void tickDeath() {
        if (level().isClientSide) {
            super.tickDeath();
            return;
        }
        if (!madeForBattle()) {
            if (deathTime == 0) {
                setNoGravity(false);
                yBodyRot = getYRot(); // clients turn it the same way, so it lies in one direction for everyone
            }
            String body = apexBody();
            deathTime++;
            if (isApex()) ApexDeaths.sound(this, body, deathTime);
            boolean lies = dev.primordia.neoforge.civ.war.Armies.lies(this);
            if (deathTime < (lies ? dev.primordia.neoforge.civ.war.Armies.LIES : dev.primordia.core.anim.DeathMotion.ticks(body, isApex())) || isRemoved()) return;
            if (lies) dev.primordia.neoforge.civ.war.Armies.forget(this);
            if (pendingRemains == null) level().broadcastEntityEvent(this, net.minecraft.world.entity.EntityEvent.POOF);
            remove(RemovalReason.KILLED);
            return;
        }
        flies();
        if (++deathTime >= FALLEN && (onGround() || isInWater() || deathTime >= FALLEN + DROP_TICKS)) BattleBodies.lay(this);
    }

    /** Ticks in which the dead of a battle fall. */
    private static final int FALLEN = 18;

    /** Made for this battle alone: it leaves nothing behind, no drops, experience, DNA or Remains (server). */
    public boolean madeForBattle() { return isBattling() && getPersistentData().getBoolean(TAG_MADE); }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, net.minecraft.world.damagesource.DamageSource source) {
        if (!madeForBattle() && !dev.primordia.neoforge.civ.war.Armies.lies(this)) super.dropAllDeathLoot(level, source);
    }

    /** The chance that a blow which fells it kills it. */
    double diesInBattle() {
        return dev.primordia.core.civ.war.WoundTuning.now().dies(getPersistentData().getInt(TAG_BATTLE), getPersistentData().getBoolean(TAG_HEALER));
    }

    /** Lying knocked out in a battle, it doesn't mend. */
    @Override
    public void heal(float amount) {
        if (!isKnockedOut() || !isBattling()) super.heal(amount);
    }

    /** Ticks since it was knocked out in the air. */
    private int dropped;

    /** A stunning hit would have killed it: it lies unconscious instead, and everything lets go of it. */
    void knockOut(@Nullable ServerPlayer by) {
        if (isDowned()) return;
        if (isBattling()) by = null; // nobody wins it over in a battle
        entityData.set(KNOCKED_OUT, true);
        outTicks = dev.primordia.core.companion.WeaponRules.OUT_TICKS;
        getPersistentData().putInt(TAG_OUT, outTicks);
        outClaim = by == null ? 0 : dev.primordia.core.companion.WeaponRules.CLAIM_TICKS;
        outBy = by == null ? null : by.getUUID();
        combat.cancel();
        impress.end(this);
        setTarget(null);
        getNavigation().stop();
        ejectPassengers();
        stopRiding();
        clearFire();
        removeEffect(MobEffects.POISON);
        removeEffect(MobEffects.WITHER);
        for (Mob m : level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(32), m -> m.getTarget() == this)) m.setTarget(null);
        if (by != null) Notify.bar(by, Notify.Tone.NEWS, groupOwner == null ? "entity.stuns.out" : "entity.stuns.out_group", getName().getString());
    }

    private void outTick() {
        flies();
        if (madeForBattle() && (onGround() || isInWater() || ++dropped >= DROP_TICKS)) {
            BattleBodies.lay(this);
            return;
        }
        if (outClaim > 0) outClaim--;
        if (dev.primordia.neoforge.util.Ticks.every(this, 20) && level() instanceof ServerLevel sl) {
            getPersistentData().putInt(TAG_OUT, outTicks);
            sl.sendParticles(ParticleTypes.ENCHANTED_HIT, getX(), getY() + getBbHeight() + 0.2, getZ(), 3, 0.25, 0.05, 0.25, 0);
        }
        if (impress.active() || isBattling()) return; // someone is winning it over, or the battle isn't over
        if (--outTicks <= 0) {
            comeRound(dev.primordia.core.companion.WeaponRules.WAKES_AT);
            shyTicks = 160;
        }
    }

    /** Awake again, with at least this share of its health. */
    public void comeRound(float share) {
        clearOut();
        setLastHurtByMob(null);
        setTarget(null);
        setHealth(Math.max(getHealth(), getMaxHealth() * share));
    }

    /** Someone failed to win it over: it wakes and makes off. */
    public void wakeShy() {
        comeRound(dev.primordia.core.companion.WeaponRules.WAKES_AT);
        shyTicks = 160;
    }

    private void clearOut() {
        entityData.set(KNOCKED_OUT, false);
        outTicks = 0;
        outBy = null;
        getPersistentData().remove(TAG_OUT);
    }

    /** Whether it is still for whoever knocked it out, and {@code p} isn't on their side. */
    public boolean outForOthers(ServerPlayer p) {
        return outClaim > 0 && outBy != null && !outBy.equals(p.getUUID()) && !dev.primordia.neoforge.team.Teams.allied(p.server, outBy, p.getUUID());
    }

    /** A knocked-out alpha gives one try a game day: takes today's, or says it is gone. */
    public boolean takeAlphaTry(ServerPlayer p) {
        long day = dev.primordia.neoforge.clock.WorldClock.day(p.server) + 1;
        if (getPersistentData().getLong(TAG_TRIED) == day) return false;
        getPersistentData().putLong(TAG_TRIED, day);
        return true;
    }

    /** Test hook. */
    public void setOutTicksForTest(int ticks) { outTicks = ticks; }

    /** Seconds left to revive a downed companion (server side; 0 when not downed). */
    public int downedSecondsLeft() {
        return isDowned() ? (downedTicks + 19) / 20 : 0;
    }

    // ---- voice: every sound the body makes comes from its mouth and size (see core.voice.Voice) -----------

    @Override
    public void playAmbientSound() {
        if (!level().isClientSide && !isDowned()) dev.primordia.neoforge.voice.Voices.chatter(this);
    }

    /** Vanilla's default (80) makes a herd chatter constantly; this is about one idle sound per creature per 15 seconds. */
    @Override
    public int getAmbientSoundInterval() {
        return 240;
    }

    /** Footsteps: the block's step sound, deeper for big feet, skittering for many legs. */
    @Override
    protected void playStepSound(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (level().isClientSide || isInWater()) { super.playStepSound(pos, state); return; }
        var type = state.getSoundType(level(), pos, this);
        dev.primordia.neoforge.voice.Voices.footstep(this, type.getStepSound(), type.getVolume() * 0.15f, type.getPitch());
    }

    @Override
    protected void playHurtSound(net.minecraft.world.damagesource.DamageSource source) {
        // On a battlefield the blow itself is heard (BlowsClient), and not a cry for each of hundreds.
        if (!level().isClientSide && !onField()) dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.HURT);
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return null; // played by die(), in the creature's own voice
    }

    /** Tamed companions, and town guards on their first fall of the night, are knocked down instead of dying; feeding them in time brings them back. */
    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        brain.kit().gone();
        if (arenaCopy() && (isDowned() || source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY))) {
            dev.primordia.neoforge.arena.ArenaPacks.fell(this); // the one it stands in for lives
            return;
        }
        if (!level().isClientSide && (isTame() || dev.primordia.neoforge.civ.hero.Heroes.of(this).isPresent() || dev.primordia.neoforge.civ.war.GuardPosts.goesDown(this) || dev.primordia.neoforge.civ.war.Sieges.goesDown(this)) && !isDowned() && !isBattling()
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            setHealth(1);
            if (getRandom().nextDouble() < bond.holdOnChance()) { // a close companion may tough it out at 1 HP
                Bonds.heldOn(this);
                return;
            }
            // In an apex's arena it is got up as often as a player is: once. The next time it falls, it is out of the fight.
            if (arenaCopy() && arenaDowns++ >= dev.primordia.core.crown.ArenaRules.PACK_REVIVES) {
                dev.primordia.neoforge.arena.ArenaPacks.fell(this);
                return;
            }
            entityData.set(DOWNED, true);
            downedTicks = dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.DOWNED_SECONDS) * 20;
            setTarget(null);
            getNavigation().stop();
            bossDown = isTame() && spared();
            temper.knockedOut(source);
            if (getOwner() instanceof ServerPlayer owner) {
                Notify.alert(owner, Notify.text(bossDown ? "entity.creature_entity.down_gets_up_in_seconds" : arenaCopy() ? "entity.creature_entity.down_feed_once_within_seconds" : "entity.creature_entity.down_feed_within_seconds", getName().getString(), downedTicks / 20).withStyle(net.minecraft.ChatFormatting.RED));
            }
            return;
        }
        // Falling out of the world leaves nobody to feed, so there it faints at once.
        if (!level().isClientSide && source.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD) && dev.primordia.neoforge.nest.Fainting.faints(this) && !dev.primordia.neoforge.civ.hero.Heroes.dies(this)) {
            dev.primordia.neoforge.nest.Fainting.faint(this);
            return;
        }
        if (!level().isClientSide) {
            if (order == Order.NEST) NestKeeping.leave(this, keptAt);
            work.dropCarried(this);
            Bonds.dropPouch(this);
            dropBags(true);
            if (!isRemoved() && !dead) dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.DEATH);
            if (!dead && !isTame()) dev.primordia.neoforge.wild.HerdLives.alphaFell(this, source.getEntity() instanceof LivingEntity k ? k : null);
        }
        boolean falls = !level().isClientSide && !dead && isBattling() && !isKnockedOut();
        super.die(source);
        if (falls && dead) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new BattleFallEvent(this, true, source));
    }

    /**
     * The apex and giants are bigger than the trees and caves they live among, so their heads end up in leaves and
     * rock and they suffocated (0.16.0 playtest). Like the Wither and the Ender Dragon, they don't take wall damage.
     */
    @Override
    public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) {
        if (aboard != null || away) return true;
        if (presence() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.isCreativePlayer()) return true;
        if (livesInWater() && source.is(net.minecraft.world.damagesource.DamageTypes.HOT_FLOOR)) return true; // a warm vent is their hearth
        if ((isApex() || isGiant()) && source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) return true;
        if (recovery.applies() && BossWeakness.shrugsOff(source)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (!level().isClientSide && elements.spared(source, amount)) return false;
        // Out cold, only a player's own hit that means to kill does anything to it.
        boolean finished = isKnockedOut() && !isBattling() && source.getEntity() instanceof Player && !Stuns.stuns(source);
        if (isDowned() && !finished && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        // Stuck in a wall (a teleport, a block placed on it, growing up in a tunnel): step out to the nearest clear
        // spot instead of suffocating. Only if there is one; otherwise it takes the damage as before.
        if (!level().isClientSide && source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)
                && teleportNear(blockPosition(), 0)) return false;
        // A dash dodges hits from mobs and players for a moment, as the player's Dash does.
        boolean thing = source instanceof dev.primordia.neoforge.arena.Arena.FromThing;
        if (!level().isClientSide && source.getEntity() != null && !thing && moves.isDodging()
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (!level().isClientSide) {
            if (!thing && (closedHide.turns(source) || ground.turns(source))) return false;
            double sea = dev.primordia.neoforge.wild.FoodChains.lands(this, source.getEntity());
            if (sea <= 0) return false; // one of a ball of fish: the bite found nothing
            amount *= (float) sea;
            if (recovery.applies() && source.getEntity() == null && source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE))
                amount *= (float) dev.primordia.core.companion.BossReach.FIRE_SHARE;
            double lands = packFight.braced(source);
            if (lands <= 0) return false;
            amount *= (float) (lands * coop.takes());
            heartTakes = heart.takes(source);
        }
        // Where the hit came from: armoured sides take less, the soft side more, and a spent or stunned creature
        // is open, guards off. Each has its own sound so you learn a body by fighting it.
        if (!level().isClientSide && source.getEntity() instanceof ServerPlayer striker
                && combat.phase() == dev.primordia.core.companion.MoveRules.Phase.STUNNED)
            dev.primordia.neoforge.progress.Prompts.done(striker, dev.primordia.core.journal.InstinctPrompts.Prompt.STAGGER);
        var hit = level().isClientSide ? null : HitSides.of(this, source);
        // A giant's or apex's hide is tougher, and turns shots away wherever they came from (a dispenser too).
        boolean toughHide = !level().isClientSide && weakness.applies();
        if (toughHide && hit == null && BossWeakness.isShot(source) && source.getSourcePosition() != null) hit = HitSides.of(this, source.getSourcePosition());
        toughHide &= hit != null;
        // No opening bonus for a player's shot or a Space weapon's bolt from far off, nor after the first of a burst.
        if (hit == dev.primordia.core.companion.MoveRules.HitKind.OPEN && source.getDirectEntity() instanceof dev.primordia.neoforge.form.SpitGlob bolt && (source instanceof Stuns.Weapon || bolt.rapid())
                && (bolt.follows() || bolt.flown() > dev.primordia.core.companion.WeaponRules.OPENING_RANGE)) hit = dev.primordia.core.companion.MoveRules.HitKind.PLAIN;
        boolean arrowAtChief = !level().isClientSide && champion.on() && BossWeakness.isArrow(source);
        double takes = arrowAtChief ? dev.primordia.core.companion.BossHide.arrow(null, hit == null ? dev.primordia.core.companion.MoveRules.HitKind.PLAIN : hit, false)
                : hit == null ? 1 : toughHide ? weakness.takes(hit, source) : hit.multiplier;
        if (dev.primordia.neoforge.mobpower.MobPowers.strikes(source)) takes = Math.min(takes, 1); // a power does only so much, from behind too
        if (takes <= 0) {
            weakness.bounce(source);
            return false;
        }
        amount *= (float) takes;
        // A boss's wide move catches a pack creature that isn't its target less hard.
        if (!level().isClientSide && isTame() && source.getEntity() instanceof CreatureEntity boss && boss != this && source.getDirectEntity() == boss
                && (boss.champion.on() || groupOwner == null && boss.rank() != dev.primordia.core.progress.StageGoals.Rank.NORMAL && !boss.isTame()) && boss.combat.aim() != this && boss.strikesWide())
            amount *= (float) dev.primordia.core.companion.Might.WIDE_SHARE;
        // A raider close to its living leader shrugs off part of each hit (plan C2): take the leader down first.
        if (!level().isClientSide && (dev.primordia.neoforge.nest.Raids.leaderNear(this) || Champion.leaderNear(this)))
            amount = (float) dev.primordia.core.nest.RaidRoles.damageTaken(amount, true);
        if (!level().isClientSide) lastHitKind = hit;
        var side = bossSides.of(source);
        if (side != null) {
            bossSides.before(side);
            if (source.getDirectEntity() instanceof dev.primordia.neoforge.form.SpitGlob g && g.rapid()) lastBlow(0); // each of a player's shots counts
        }
        boolean hurt = super.hurt(source, amount);
        heartTakes = 1;
        if (side != null) bossSides.after(side);
        if (hurt && !onField()) HitSides.feedback(this, hit, source);
        if (hurt && !level().isClientSide) {
            if (source.getEntity() instanceof ServerPlayer leader) heart.struck(leader);
            combat.hurt(amount);
            brain.kit().hurt(source, amount);
        }
        if (hurt && hit != null && isAlive() && !arrowAtChief) {
            addStagger(toughHide ? weakness.stagger(amount, hit, source) : dev.primordia.core.companion.StaggerRules.fill(amount, hit)
                    * (BossWeakness.isShot(source) ? dev.primordia.core.companion.BossHide.SHOT_STAGGER : 1)); // from afar it is safe, so it topples less
            if (toughHide) weakness.struck();
        }
        if (hurt && !level().isClientSide && source.getEntity() instanceof LivingEntity a && source.getDirectEntity() == a
                && dev.primordia.core.companion.MoveRules.zone(yBodyRot, a.getX() - getX(), a.getZ() - getZ()) == dev.primordia.core.companion.MoveRules.Zone.REAR)
            partMoves.hitFromBehind();
        if (hurt) PartHooks.onHurt(this, abilities, source);
        // Free wildlife that is losing breaks away from the fight, once.
        if (hurt && !level().isClientSide && isAlive() && source.getEntity() instanceof LivingEntity winner)
            dev.primordia.neoforge.wild.FoodChains.maybeBreakAway(this, winner);
        // A herd's young one hurt: the grown ones beside it turn on whoever did it.
        if (hurt && !level().isClientSide && isBaby() && !isTame() && source.getEntity() instanceof LivingEntity by)
            dev.primordia.neoforge.wild.HerdLives.youngHurt(this, by);
        // Bitten by a wild hunter: its cry sends the herd running.
        if (hurt && !level().isClientSide && isAlive() && source.getEntity() instanceof CreatureEntity hunter && !hunter.isTame()
                && hunter.foodChain().prey() != null)
            dev.primordia.neoforge.wild.FoodChains.alarm(this, hunter);
        else if (hurt && !level().isClientSide && isAlive() && source.getEntity() instanceof LivingEntity beast
                && dev.primordia.neoforge.wild.VanillaHunters.hunter(beast)) // or by a wild wolf or fox
            dev.primordia.neoforge.wild.FoodChains.alarm(this, beast);
        else if (hurt && !level().isClientSide && source.getEntity() instanceof ServerPlayer p) // or struck by a player, dead or alive
            dev.primordia.neoforge.wild.FoodChains.struck(this, p);
        if (hurt && !level().isClientSide && !isTame() && source.getEntity() instanceof ServerPlayer p
                && !dev.primordia.neoforge.tidepool.TidePool.isMicroSwimmer(this) // tiny fish aren't a species you meet
                && !dev.primordia.neoforge.contest.Championships.isFighter(this) && !dev.primordia.neoforge.civ.influence.FestivalGuests.isGuest(this)) { // and a friendly bout is no attack
            impress.end(this);
            dev.primordia.neoforge.social.Memories.note(this, p, dev.primordia.core.social.Memory.HIT);
            dev.primordia.neoforge.social.Memories.witnessed(this, p, isAlive() ? dev.primordia.core.social.Memory.SAW_HIT : dev.primordia.core.social.Memory.SAW_KILL);
            long now = level().getGameTime();
            if (now - lastHitBy.getOrDefault(p.getUUID(), -10000L) > 1200 && isAlive()) {
                lastHitBy.put(p.getUUID(), now);
                dev.primordia.neoforge.social.Social.changeReputation(p, this, dev.primordia.core.social.Reputation.HIT);
            }
        }
        return hurt;
    }

    @Override
    protected boolean isImmobile() {
        return isDowned() || super.isImmobile();
    }

    /** Who may revive this companion: its owner or anyone on the owner's team. */
    public boolean canBeRevivedBy(Player player) {
        if (getOwnerUUID() != null && dev.primordia.neoforge.team.Teams.allied(player, this)) return true;
        return groupOwner != null && isOwnedBy(player);
    }

    /** True if this companion goes with its owner: tame, following or hunting (not staying or living at a Nest), and not on a job or a group's. */
    public boolean travelsWithOwner() {
        return !away && isTame() && groupOwner == null && order != Order.STAY && order.inPack() && work.job() == dev.primordia.core.work.Job.NONE;
    }

    /** How far from where its owner died a companion still hears them come back. */
    public static final double REJOIN_RANGE = 96;

    /** After a death, companions that were with the player get up and join them where they respawned. */
    public static int bringCompanions(ServerPlayer owner, boolean fromEnd) {
        if (fromEnd) return 0;
        LostCompanions.diedAway(owner); // those further off follow, once they stand there
        var death = owner.getLastDeathLocation().orElse(null);
        if (death == null || owner.getServer() == null) return 0;
        ServerLevel where = owner.getServer().getLevel(death.dimension());
        if (where == null) return 0;
        var near = new net.minecraft.world.phys.AABB(death.pos()).inflate(REJOIN_RANGE);
        int n = 0;
        for (CreatureEntity c : where.getEntitiesOfClass(CreatureEntity.class, near,
                c -> c.isAlive() && owner.getUUID().equals(c.getOwnerUUID()) && c.travelsWithOwner())) {
            c.rejoin(owner);
            n++;
        }
        return n;
    }

    /** The owner respawned: get back up if downed and come to them. */
    public void rejoin(ServerPlayer owner) {
        if (isDowned()) revive(owner);
        setTarget(null);
        getNavigation().stop();
        fallDistance = 0;
        BlockPos at = Unstick.landing(owner.serverLevel(), this, owner.blockPosition(), 0, false, Integer.MAX_VALUE);
        if (at == null) teleportTo(owner.serverLevel(), owner.getX(), owner.getY(), owner.getZ(), java.util.Set.of(), getYRot(), getXRot());
        else teleportTo(owner.serverLevel(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), getYRot(), getXRot());
    }

    /** No creature follows its owner onto a battlefield or into an arena: only what the fight brings there itself is on it. */
    @Override
    public boolean teleportTo(ServerLevel level, double x, double y, double z, java.util.Set<net.minecraft.world.entity.RelativeMovement> relative, float turn, float tilt) {
        if (level != level() && (arenaCopy() || level instanceof dev.primordia.neoforge.civ.field.FieldLevel || dev.primordia.neoforge.arena.ArenaLevel.borrowed(level))) return false;
        return super.teleportTo(level, x, y, z, relative, turn, tilt);
    }

    /** A copy of a companion never leaves its arena, by any way, or there would be two of it. */
    @Override
    public net.minecraft.world.entity.Entity changeDimension(net.minecraft.world.level.portal.DimensionTransition to) {
        return arenaCopy() && to.newLevel() != level() ? null : super.changeDimension(to);
    }

    /** Moves to solid ground near a point, in any world, as it is: a downed creature stays downed. */
    public void carryTo(ServerLevel level, net.minecraft.world.phys.Vec3 near) {
        setTarget(null);
        getNavigation().stop();
        fallDistance = 0;
        BlockPos at = Unstick.landing(level, this, BlockPos.containing(near), 0, false, Integer.MAX_VALUE);
        if (at == null) teleportTo(level, near.x, near.y, near.z, java.util.Set.of(), getYRot(), getXRot());
        else teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), getYRot(), getXRot());
    }

    /** Ticks to wait before looking for room again after a teleport found none (the follow goal asks every tick). */
    private int noRoomFor;

    /**
     * Teleports next to {@code around}, landing only where the whole body fits on solid ground; stays put if there is
     * no room. True if it moved. Every companion teleport goes through here so none lands inside a wall.
     */
    public boolean teleportNear(BlockPos around, int minDist) {
        if (!(level() instanceof ServerLevel level) || noRoomFor > 0) return false;
        BlockPos at = Unstick.landing(level, this, around, minDist);
        if (at == null) {
            noRoomFor = 10;
            return false;
        }
        getNavigation().stop();
        fallDistance = 0;
        moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, getYRot(), getXRot());
        return true;
    }

    /**
     * Game tests only: told, with the call stack, whenever something puts this creature more than 1.5 blocks from
     * where it was in one go (every teleport ends in moveTo). Null in play. A test that fails now and then in CI
     * names the code that moved its creature instead of only saying that it moved.
     */
    @Nullable public java.util.function.Consumer<Throwable> jumpWatch;

    @Override
    public void moveTo(double x, double y, double z, float yRot, float xRot) {
        if (jumpWatch != null && position().distanceToSqr(x, y, z) > 2.25) jumpWatch.accept(new Throwable("moved"));
        boolean far = level() instanceof ServerLevel && isAddedToLevel() && position().distanceToSqr(x, y, z) > SEEN_ANEW * SEEN_ANEW;
        super.moveTo(x, y, z, yRot, xRot);
        if (far) seenAnew();
    }

    /** Put further than this in one go, blocks, it is shown to everyone anew. */
    private static final double SEEN_ANEW = 32;

    /**
     * Tells everyone who sees it of it once more, where it is now. The game tells a player who comes to see a creature of the last place it
     * noted for it, and only then of its move. A player's own game moves nothing that stands in land it hasn't loaded, so one put beside them
     * from far away never came into sight until they rejoined (30 Dec 2026: "my companions are all invisible after i died").
     */
    private void seenAnew() {
        if (isPassenger() || isVehicle() || !(level() instanceof ServerLevel level) || level.getEntity(getId()) != this) return; // it went to sleep there: it is noted afresh when it wakes
        level.getChunkSource().removeEntity(this);
        level.getChunkSource().addEntity(this);
    }

    /** Minecraft's follow-teleport, made safe for big bodies (see {@link Unstick#landing}). */
    @Override
    public void tryToTeleportToOwner() {
        if (getOwner() == null || teleportNear(getOwner().blockPosition(), 2)) return;
        if (getOwner() instanceof ServerPlayer p && LostCompanions.atSea(p)) LostCompanions.swimBeside(this, p);
    }

    /**
     * The downed clock ran out with no rescue. The one place that decides what becomes of it: a player's own creature
     * faints and recovers at the Nest, anything else (or with permanent death on) dies for real.
     */
    private void downedUnrescued() {
        if (arenaCopy()) {
            dev.primordia.neoforge.arena.ArenaPacks.fell(this);
            return;
        }
        if (dev.primordia.neoforge.nest.Fainting.faints(this) && !dev.primordia.neoforge.civ.hero.Heroes.dies(this)) {
            dev.primordia.neoforge.nest.Fainting.faint(this);
            return;
        }
        entityData.set(DOWNED, false);
        hurt(damageSources().genericKill(), Float.MAX_VALUE);
    }

    /** Home from an apex's arena, where another stood in for it: as much of its health as that one had left, and the bond they made there. */
    public void backFromArena(float health, long[] bondThen) {
        setHealth(Math.max(1, health * getMaxHealth()));
        long[] times = bond.saveTimes();
        for (int i = 0; i < times.length; i++) if (i != 5 && i != 6) times[i] = bondThen[i]; // all but where it last walked: what is done once a day stays done
        bond.load(times, bond.wantId(), bond.favourite());
        applyBond();
    }

    /** Whether the boss fight near it gets it up again by itself: only where it would otherwise die for good. */
    private boolean spared() { return !dev.primordia.neoforge.nest.Fainting.faints(this) && BossRecovery.fightNear(this); }

    /** Before it is saved to recover: no longer down, burning or poisoned, and at the health it wakes with. */
    public void wakeForRecord() {
        clearOut();
        entityData.set(DOWNED, false);
        downedTicks = 0;
        ejectPassengers();
        stopRiding();
        removeAllEffects();
        clearFire();
        setHealth(getMaxHealth() * dev.primordia.core.nest.Recovery.WAKES_AT);
    }

    /** One that is down is carried: it doesn't steer the healer under it, which would stop the healer's own walk. */
    @Override
    public boolean canControlVehicle() { return !isDowned() && super.canControlVehicle(); }

    /** A town guard gets up after being downed, at {@code healthShare} of its health (civilization guards: once a night). */
    public void getUp(float healthShare) {
        if (getVehicle() instanceof CreatureEntity) stopRiding(); // a healer was carrying it
        clearOut();
        entityData.set(DOWNED, false);
        downedTicks = 0;
        setHealth(Math.max(1, getMaxHealth() * healthShare));
        level().broadcastEntityEvent(this, (byte) 7);
    }

    /** Test hook: ticks left on a downed creature's revive clock. */
    public void strikeForTest(dev.primordia.core.companion.MoveRules.Kind k) { combat.strikeForTest(k); }

    public void startMoveForTest(dev.primordia.core.companion.MoveRules.Kind k) { partMoves.start(k, getTarget()); }

    public void resetCombatForTest() { combat.cancel(); }

    /** Lands {@code k} on everything in its shape now, for tests. */
    public void landForTest(dev.primordia.core.companion.MoveRules.Kind k) { partMoves.area(k); }

    /** Shoots at {@code at} now, for tests. */
    public void looseForTest(LivingEntity at) { moves.looseForTest(at); }

    /** Winds up a charge at {@code at} now, for tests. */
    public void chargeForTest(LivingEntity at) { startCharge(at, dev.primordia.core.progress.StageGoals.CHARGE_TICKS); }

    public void stunForTest(int ticks) { combat.stun(ticks); }

    public void strikeDoneForTest() { combat.strikeDone(); }

    /** Tests: it fights as the apex of a land this hard does, outside an arena. */
    public void temperForTest(dev.primordia.core.companion.BossPhases.Temper t) { phase.temperForTest(t); }

    /** Tests: winds up {@code k}, which does nothing when it strikes. */
    public void tellForTest(dev.primordia.core.companion.MoveRules.Kind k) { combat.tell(k, combat::strikeDone); }

    public boolean isParriedForTest() { return combat.parried(); }

    public int downedTicksForTest() { return downedTicks; }

    /** Test hook: sets a downed creature's revive clock. */
    public void setDownedTicksForTest(int ticks) { if (isDowned()) downedTicks = ticks; }

    /** Keeps a downed creature down for at least this many ticks more (a guard waiting to get up). */
    public void holdDown(int ticks) {
        if (isKnockedOut()) outTicks = Math.max(outTicks, ticks);
        else if (isDowned()) downedTicks = Math.max(downedTicks, ticks);
    }

    void revive(Player by) {
        BossThreat.gotUp(by, this);
        entityData.set(DOWNED, false);
        downedTicks = 0;
        setHealth((float) (getMaxHealth() * CompanionRules.REVIVE_HEALTH));
        level().broadcastEntityEvent(this, (byte) 7);
        celebrate();
        if (getOwner() instanceof ServerPlayer owner) {
            dev.primordia.neoforge.util.Notify.event(owner, "pack", genome(), Notify.text("entity.creature_entity.was_revived", getName().getString(), (by == owner ? "" : " by " + by.getName().getString())).withStyle(net.minecraft.ChatFormatting.GREEN));
        }
    }

    /** How far towards white a spent boss goes. */
    private static final double SPENT_PALE = 0.35;

    /** Client only: the marks its way of fighting was looked up for, that way (null for no troop), and whether its arm swung a tick ago. */
    private int fightsAs;
    @Nullable
    private dev.primordia.core.anim.FightStyle.Kit fightKit;
    private boolean wasSwinging, wasDowned;
    /** Client only: the game time at which it was seen to go down, or 0. */
    private long fellAt;

    /** Client: how far a blow has thrown it from its place. Only drawn. */
    private final dev.primordia.core.anim.Shove shove = new dev.primordia.core.anim.Shove();

    /** Client: a blow that landed, on it or its own, holds it still and throws it so many blocks along a way of length 1. */
    public void struck(double wayX, double wayZ, double blocks, int hold) {
        if (hold > 0) animator.hold(hold);
        if (blocks > 0) shove.kick(wayX, wayZ, blocks, hold);
    }

    /** Client: its blow was turned aside. */
    public void reels(double wayX, double wayZ, double blocks, int hold) {
        struck(wayX, wayZ, blocks, hold);
        animator.reel();
    }

    public net.minecraft.world.phys.Vec3 shoved(float pt) { return new net.minecraft.world.phys.Vec3(shove.x(pt), 0, shove.z(pt)); }

    /** Client: what keeps its drawn body out of walls ({@code ClearOfWalls.Kept}). */
    @Nullable
    private Object keptClear;

    @SuppressWarnings("unchecked")
    public <T> T keptClear(java.util.function.Supplier<T> fresh) {
        if (keptClear == null) keptClear = fresh.get();
        return (T) keptClear;
    }

    /** Client: what the blow it made last sounds like. */
    public dev.primordia.core.anim.Thud thud() { return animator.thud(); }

    /** Client: this is the body of a creature that is in the level still, and goes over as it does. */
    public void fallsAs(CreatureEntity was) {
        fellAt = was.fellAt != 0 ? was.fellAt : level().getGameTime();
    }

    /** Client: how a troop that is down lies or falls ({@link dev.primordia.core.anim.FightGestures#tumble}), or null for any other creature. */
    @Nullable
    public double[] tumble(float pt) {
        if (squadMarks() == 0) return null;
        return dev.primordia.core.anim.FightGestures.tumble(getId(), fellAt == 0 ? 1000 : level().getGameTime() - fellAt + pt);
    }

    /**
     * Client: one tick of swimming for a body that is only a picture and so never ticks by itself.
     *
     * @param moved  how far it came this tick
     * @param turned how far it turned, in degrees
     */
    public void swimsAlong(net.minecraft.world.phys.Vec3 moved, float turned) {
        CreatureRig r = rig();
        if (r != null && genome != null) dev.primordia.core.tidepool.PoolLife.swim(animator, r.plan(), genome.spineLength(), moved.x, moved.y, moved.z, turned);
    }

    private void clientAnimationTick() {
        shove.tick(isDowned() || combatPhase() == dev.primordia.core.companion.MoveRules.Phase.STUNNED);
        // A readable tell before a strike: the body takes the move's pose (see RigAnimator), with angry puffs over
        // the head as a backup cue. Not on a battlefield, where dozens strike at once and their puffs would hide the fight.
        if (isWindingUp() && tickCount % 3 == 0 && bout() == 0 && !dev.primordia.neoforge.civ.field.FieldLevel.is(level().dimension())) {
            level().addParticle(Motes.ANGRY.type(),
                    getX() + (random.nextDouble() - 0.5) * getBbWidth(), getY() + getBbHeight() + 0.3,
                    getZ() + (random.nextDouble() - 0.5) * getBbWidth(), 0, 0.02, 0);
        }
        CreatureRig r = rig();
        if (eatTicks > 0) eatTicks--;
        if (celebrateTicks > 0) celebrateTicks--;
        if (snortTicks > 0) snortTicks--;
        long day = Math.floorMod(dev.primordia.neoforge.worldgen.PlanetDays.hours(level()), 24000L); // the planet's hours
        boolean night = day >= 13000 && day < 23000;
        var owner = getOwner();
        boolean happy = isTame() && owner != null && owner.distanceToSqr(this) < 36;
        animator.seed(getUUID().getMostSignificantBits() ^ getUUID().getLeastSignificantBits()); // picks its temperament
        if (entityData.get(TEMPERAMENT) > 0) animator.temperament(dev.primordia.core.anim.Personality.values()[Math.min(4, entityData.get(TEMPERAMENT)) - 1]); // unless its body does
        // A troop fights with the parts of its line, and stands ready for as long as there is a fight.
        if (squadMarks() != fightsAs) {
            fightsAs = squadMarks();
            fightKit = dev.primordia.core.anim.SquadMarks.troop(fightsAs).map(dev.primordia.core.anim.FightStyle::of).orElse(null);
        }
        if (bout() > 0 && (fightKit == null || fightKit == tribeKit)) fightKit = genome().map(g -> dev.primordia.core.anim.FightStyle.of(g, bout(), dev.primordia.core.weapon.Design.parse(weaponDesign()).map(dev.primordia.core.weapon.Design::family).orElse(null))).orElse(null);
        tribeFights();
        rousedO = roused;
        boolean foe = !isDowned() && !fallsDead() && (isAggressive() || bout() > 0 || combatPhase() != dev.primordia.core.companion.MoveRules.Phase.NONE);
        roused = net.minecraft.util.Mth.clamp(roused + (foe ? 1 / 6f : -1 / 20f), 0, 1);
        String body = apexBody();
        animator.apex(body).bare(entityData.get(SHED)).proud(isAlpha() && !isDowned());
        animator.dies(fallsDead() ? deathTime : -1, isApex());
        if (fallsDead()) yBodyRot = net.minecraft.util.Mth.rotLerp(0.3f, yBodyRot, getYRot());
        animator.fights(fightKit, isAggressive() || bout() > 0 || dev.primordia.neoforge.civ.field.FieldLevel.is(level().dimension()), swinging && !wasSwinging, deathTime > 0);
        animator.holds(!getMainHandItem().isEmpty() || dev.primordia.core.look.KinWear.SCULPTED.contains(tribeTool()), !getOffhandItem().isEmpty());
        animator.talks(isDowned() ? dev.primordia.core.anim.BodyTalk.NONE : talk(), talkTicks());
        if (talk() == dev.primordia.core.anim.BodyTalk.GLOWING && tickCount % 4 == 0 && talk().inTime(talkTicks())) // for a body with nothing that glows, too
            level().addParticle(net.minecraft.core.particles.ParticleTypes.GLOW, getRandomX(0.7), getRandomY(), getRandomZ(0.7), 0, 0.02, 0);
        else if (talk() == dev.primordia.core.anim.BodyTalk.SINGING && tickCount % 9 == 0 && !talk().inTime(talkTicks()))
            level().addParticle(Motes.NOTE.type(), getX(), getY() + getBbHeight() + 0.2, getZ(), random.nextGaussian() * 0.02, 0.03, random.nextGaussian() * 0.02);
        if (isDowned() && !wasDowned && tickCount > 2) fellAt = level().getGameTime();
        wasDowned = isDowned();
        wasSwinging = swinging;
        if (isGliding() && getY() - yo > 0.08 && !animator.flapping()) animator.flap(); // it climbs by its wings
        if (isGliding()) animator.landing(getY() < yo && !level().noCollision(this, getBoundingBox().expandTowards(0, -2, 0)));
        animator.tick(r.plan(), genome.spineLength(), new dev.primordia.core.anim.RigAnimator.Move(getX() - xo, getZ() - zo, getY() - yo,
                onGround() || getVehicle() instanceof dev.primordia.neoforge.civ.vehicle.VehicleEntity v && v.walks(this), net.minecraft.util.Mth.wrapDegrees(yBodyRot - yBodyRotO), 1, isInWater(), isShiftKeyDown(), isGliding(),
                dev.primordia.core.anim.RigAnimator.Move.ahead(getX() - xo, getZ() - zo, yBodyRot), upAWall()),
                new dev.primordia.core.anim.RigAnimator.Cues(hurtTime, activity(), eatTicks > 0, celebrateTicks > 0,
                        getHealth() / Math.max(1, getMaxHealth()), happy, night && !isAggressive() && !isDowned(), true, combatCue()));
        if (animator.struck()) plucked = WorkFx.land(this, animator.toil());
    }

    private float roused, rousedO;

    /** Client: how far its arms are up against a foe, 0 to 1 ({@link dev.primordia.core.look.ArmStance}). They come up fast and sink slowly. */
    public float roused(float partialTick) { return net.minecraft.util.Mth.lerp(partialTick, rousedO, roused); }

    /** Client: how long one of a tribe's people keeps its way of fighting once a fight is over, to stand easy again, and what its kit was made for. */
    private static final int TRIBE_EASES = 20;
    private int tribeFought;
    @Nullable
    private Genome tribeBody;
    private String tribeHeld = "";
    @Nullable
    private dev.primordia.core.anim.FightStyle.Kit tribeKit;

    /** Client: in a fight, and only then, one of a tribe's people has the blows of its parts, or of the weapon it holds. At work its arms and jaws work. */
    private void tribeFights() {
        if (bout() > 0 || squadMarks() != 0) return;
        var phase = combatPhase();
        if (tribal() && (isAggressive() || phase != dev.primordia.core.companion.MoveRules.Phase.NONE)) tribeFought = TRIBE_EASES;
        else if (tribeFought > 0) tribeFought--;
        if (tribeFought == 0) {
            if (fightKit == tribeKit) fightKit = null;
            return;
        }
        if (tribeKit == null || tribeBody != genome || !tribeHeld.equals(tribeTool())) {
            tribeBody = genome;
            tribeHeld = tribeTool();
            tribeKit = genome == null ? null : dev.primordia.core.anim.FightStyle.of(genome, dev.primordia.core.tribe.Weapon.ofTool(tribeHeld).orElse(null));
        }
        fightKit = tribeKit;
    }

    /** The kind of blow a troop makes on a battlefield; null for any other move. */
    @Nullable
    public BlowKind combatBlow() {
        int blow = entityData.get(COMBAT) >> 24 & 7;
        return blow <= 0 || blow > BlowKind.values().length ? null : BlowKind.values()[blow - 1];
    }

    /** The side a fighter's blow comes from, or its guard is held to, as it has it itself; null for none. */
    @Nullable
    public Side combatSide() {
        int side = entityData.get(COMBAT) >> 27 & 7;
        return side == 0 || side > Side.values().length ? null : Side.values()[side - 1];
    }

    /** Client: the move it makes now, and how far along its warning is. */
    public dev.primordia.core.anim.RigAnimator.Combat combatCue() {
        var phase = combatPhase();
        if (phase == dev.primordia.core.companion.MoveRules.Phase.NONE && snortTicks > 0) // a snort borrows the head-low pose, half way down
            return new dev.primordia.core.anim.RigAnimator.Combat(dev.primordia.core.companion.MoveRules.Kind.GORE_SWEEP, dev.primordia.core.companion.MoveRules.Phase.TELL, 0.5);
        if (phase == dev.primordia.core.companion.MoveRules.Phase.NONE) return dev.primordia.core.anim.RigAnimator.Combat.NONE;
        var kind = combatKind();
        int length = entityData.get(COMBAT) >> 12 & 0xFFF;
        double progress = length <= 0 || phase == dev.primordia.core.companion.MoveRules.Phase.STRIKE ? 1 : Math.min(1, (tickCount - combatSince) / (double) length);
        return new dev.primordia.core.anim.RigAnimator.Combat(kind, phase, progress, length, combatBlow(), combatSide());
    }

    /** Client only: how pale a boss is while it is spent or stunned, 0 for its own colours. */
    public float paleness(float partialTick) {
        return staggers() ? (float) (SPENT_PALE * animator.life(partialTick).spent()) : 0;
    }

    /** Client only: nose-up pitch while swimming, radians. */
    public double bodyPitch(float partialTick) {
        return animator.pitch(partialTick);
    }

    /** Client only: everything the rig needs besides leg phase, interpolated for this frame. */
    public CreatureRig.Motion motion(float partialTick) {
        CreatureRig.Motion m = animator.motion(partialTick);
        double up = roused(partialTick);
        return up <= 0 ? m : m.withLife(m.life().fighting(m.life().fight().with(dev.primordia.core.anim.FightPose.Ch.ROUSED, up), m.life().kit()));
    }

    public double stepOffset(float partialTick) {
        return animator.stepOffset(partialTick);
    }

    private boolean liesStill;

    /** Client: only there to draw a body with ({@code BattleBodiesClient}). It never moves, so its mesh is built once. */
    public void lieStill() {
        liesStill = true;
        shove.stop();
    }

    /** Client: it is dead, and nobody saw it fall: it lies as the knocked out do. */
    public void liesDead() { entityData.set(KNOCKED_OUT, true); }

    public boolean liesStill() { return liesStill; }

    /** Client: this creature's mid-distance mesh (see MeshLod). */
    public dev.primordia.core.anim.MeshLod.TickCache lodCache() { return lodCache; }

    /** The body's rig. On the client every creature of a design shares one. */
    public CreatureRig rig() {
        if (rig == null && genome != null) {
            rig = level().isClientSide && resolvedKey != 0 ? dev.primordia.neoforge.species.ClientGenomes.rig(resolvedKey, genome)
                    : new CreatureRig(genome, PartDataLoader.INSTANCE);
        }
        return rig;
    }

    public double cyclePhase(float partialTick) {
        return animator.cyclePhase(partialTick);
    }

    /** Where a head on a long neck is in the world, facing {@code yawDeg}: up on its neck, or out in front with the neck {@code level}. Null for any other body. */
    @Nullable
    public net.minecraft.world.phys.Vec3 longNeckHead(float yawDeg, boolean level) {
        if (genome == null || !rig().longNeck() && (rig().neck() == null || !rig().neck().high())) return null;
        return headAt(yawDeg, level);
    }

    /** What can be hit of a head that a neck holds out of the hitbox, where it is at rest: a cube about the skull. Null for a body without a neck, and for one that is down. */
    @Nullable
    public net.minecraft.world.phys.AABB headBox() {
        if (genome == null || rig().neck() == null || isDowned() || isKnockedOut() || isDeadOrDying()) return null;
        double r = Math.max(0.15, rig().radiusAt(1)) * getScale() * getAgeScale();
        return net.minecraft.world.phys.AABB.ofSize(headAt(yBodyRot, false), 2 * r, 2 * r, 2 * r);
    }

    private net.minecraft.world.phys.Vec3 headAt(float yawDeg, boolean level) {
        var at = rig().headPoint(level);
        double k = getScale() * getAgeScale(), yaw = Math.toRadians(yawDeg);
        return new net.minecraft.world.phys.Vec3(getX() - Math.sin(yaw) * at.z() * k, getY() + at.y() * k, getZ() + Math.cos(yaw) * at.z() * k);
    }

    /** What {@link #armyFlag} is for one who walks behind a flag on the roads. */
    public static final int TRAVELS = -1;
    /** How far off a party on the roads is drawn: other creatures of a person's size only to 64. */
    private static final double TRAVELS_SEEN = 128;

    /** A party on the roads is drawn from as far as it has bodies, so that it is seen coming ({@code Roamers.SHOW}). */
    @Override
    public boolean shouldRenderAtSqrDistance(double distSq) {
        double far = TRAVELS_SEEN * getViewScale();
        return super.shouldRenderAtSqrDistance(distSq) || armyFlag() != 0 && distSq < far * far;
    }

    /** A long neck reaches far out of the hitbox, so the head still draws when the body is just off the screen's edge. */
    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        var box = super.getBoundingBoxForCulling();
        if (armyFlag() > 0) box = box.inflate(1.5, 0, 1.5).expandTowards(0, 5, 0); // the flag stands far above it
        return genome != null && rig().neck() != null ? box.inflate((rig().longNeck() ? genome.spineLength() : rig().neckLength()) * getScale()) : box;
    }

    /** Hitbox follows the design: wider and taller bodies get bigger boxes (validator caps them). */
    @Override
    protected net.minecraft.world.entity.EntityDimensions getDefaultDimensions(net.minecraft.world.entity.Pose pose) {
        if (genome == null) return super.getDefaultDimensions(pose);
        float width = (float) bodyWidth();
        // Creatures that live among buildings (companions, kin, citizens, and rival tribes' and cities' members) get
        // a slim hitbox, so they fit through a one-block door or tunnel and can use the houses built
        // for them. They still draw full size. Wildlife keeps its real width: a narrow gap stops a big beast.
        if (isDoorWidth()) width = Math.min(width, (float) dev.primordia.core.anim.BodyFit.CREATURE_DOOR_WIDTH);
        if (isCompanion()) width = Math.min(width, (float) dev.primordia.core.anim.BodyFit.MAX_WIDTH);
        float height = (float) Math.min(2.0, Math.max(0.4, rig().bodyHeight()
                + genome.maxRadius()));
        if (isDoorWidth()) height = Math.min(height, (float) dev.primordia.core.anim.BodyFit.CREATURE_DOOR_HEIGHT);
        var size = net.minecraft.world.entity.EntityDimensions.scalable(width, height).scale(getAgeScale());
        if (!isDoorWidth() || !isChief()) return size;
        // A chief is drawn larger than its people and lives in the same houses: it goes through any door they do. Its name stays over its head.
        float larger = Math.max(1, getScale());
        return size.scale(1 / larger).withAttachments(net.minecraft.world.entity.EntityAttachments.builder()
                .attach(net.minecraft.world.entity.EntityAttachment.NAME_TAG, 0, size.height(), 0));
    }

    // ---- TamableAnimal -----------------------------------------------------------------------------------

    /** What this creature eats, from its mouth parts. Works on both sides (parts are synced to clients). */
    public Diet diet() {
        return genome == null ? Diet.NONE : Diet.of(genome, PartDataLoader.INSTANCE);
    }

    /** Meat and fish count as meat; any other food counts as plants. */
    public static boolean isMeat(ItemStack stack) {
        return stack.is(ItemTags.MEAT) || stack.is(ItemTags.FISHES);
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return stack.get(DataComponents.FOOD) != null && diet().accepts(isMeat(stack));
    }

    /** Meals in the last few minutes; each one makes the next worth less DNA. One is forgotten per minute. */
    private int recentMeals;

    /** How many ticks this creature had to grow when it hatched: a day for eggs and paid kin, a minute for free kin. */
    private int growTicks = dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS;

    /** Hatches young with {@code ticks} to grow up: hatchling size now, full size when the time is up. */
    public void hatchYoung(int ticks) {
        growTicks = Math.max(1, ticks);
        setAge(-growTicks);
    }

    /** Keeps the synced growth (and so the size) in step with the age at once, so a hatchling never shows full size. */
    @Override
    public void setAge(int age) {
        super.setAge(age);
        if (!level().isClientSide) entityData.set(GROWTH, (float) dev.primordia.core.breeding.BreedingRules.growth(getAge(), growTicks));
    }

    @Override
    public void aiStep() {
        super.aiStep();
        // A downed body in water floats up to the surface, where it can be seen and revived; it used to sink out of
        // sight while the downed marker pointed at the water (tribe playtest, Dec 2026).
        if (isDowned() && isInWater() && getFluidHeight(net.minecraft.tags.FluidTags.WATER) > getFluidJumpThreshold()) {
            var v = getDeltaMovement();
            setDeltaMovement(v.x * 0.8, Math.min(0.12, Math.max(v.y, 0) + 0.04), v.z * 0.8);
        }
        if (!level().isClientSide && recentMeals > 0 && dev.primordia.neoforge.util.Ticks.every(this, 1200)) recentMeals--;
        if (!level().isClientSide && dev.primordia.neoforge.util.Ticks.every(this, 20)) {
            dev.primordia.neoforge.nest.WhoRests.tick(this);
            if (isRemoved()) return;
            if (isAlpha() && !isTame() && alphaPaint == null) wearCoat(); // one from before they had a coat; a friend keeps the colours it is known by
            float g = (float) dev.primordia.core.breeding.BreedingRules.growth(getAge(), growTicks);
            if (Math.abs(g - entityData.get(GROWTH)) > 0.005f) entityData.set(GROWTH, g);
        }
    }

    /**
     * Food does three things: the owner feeds a companion for DNA, a teammate revives a downed companion, and
     * anyone can try to befriend a wild creature.
     */
    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (aboard != null) {
            if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp) dev.primordia.neoforge.voyage.AboardBodies.use(sp, this);
            return InteractionResult.CONSUME;
        }
        // A brush, a chest, shears or a golden carrot on your own creature (Palworld audit, ideas 3 to 5).
        InteractionResult gear = dev.primordia.neoforge.nest.PackGear.use(this, player, hand, stack);
        if (gear != null) return gear;
        // A Name Tag renames a creature you keep or command. Vanilla's own naming would take anyone's, and would be lost,
        // as the shown name is rebuilt from the creature's own name and species; Handling brings the click here instead.
        if (stack.is(net.minecraft.world.item.Items.NAME_TAG) && stack.has(DataComponents.CUSTOM_NAME)) {
            if (player instanceof ServerPlayer sp) {
                if (genome == null || !dev.primordia.neoforge.tribe.Outfits.mayDress(sp, this)) {
                    sp.displayClientMessage(Notify.text(isTame() ? "entity.creature_entity.not_yours_to_name" : "entity.creature_entity.wild_name"), true);
                    return InteractionResult.FAIL;
                }
                setGivenName(stack.getHoverName().getString());
                stack.consume(1, sp);
                sp.displayClientMessage(Notify.text("entity.creature_entity.named", speciesName(), givenName()), true);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (roams) return hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp ? dev.primordia.neoforge.voyage.PlanetGiants.use(this, sp, stack) : InteractionResult.PASS;
        if (!isTame()) remember(); // fed or handled: don't rotate it out from under the player
        if (stack.isEmpty() && hand == InteractionHand.MAIN_HAND && isTame() && isOwnedBy(player) && !isDowned() && genome != null) {
            if (!level().isClientSide && player instanceof ServerPlayer sp) {
                if (player.isShiftKeyDown()) Bonds.openPouch(this, sp);
                else if (!BondGrowth.show(sp, this)) Bonds.groom(this, sp);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        if (stack.isEmpty() && hand == InteractionHand.MAIN_HAND && !isTame() && (!isDowned() || isKnockedOut()) && genome != null
                && !dev.primordia.neoforge.stage.Stages.isSpawnling(player)) {
            // Right-click greets (onboarding step 2): stance and the Impress open together. Sneaking, it is a hand held
            // out to pet it instead.
            if (!level().isClientSide && player instanceof ServerPlayer sp) {
                if (player.isShiftKeyDown() && !isKnockedOut()) dev.primordia.neoforge.social.Memories.pet(sp, this);
                else dev.primordia.neoforge.social.Social.greet(sp, this);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null || genome == null) return super.mobInteract(player, hand);
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(player)) return InteractionResult.PASS; // far too small to feed or befriend it
        boolean client = level().isClientSide;
        Diet d = diet();
        boolean meat = isMeat(stack);

        if (!d.accepts(meat)) {
            if (player instanceof ServerPlayer sp) {
                // An alpha doesn't say what it eats: that is learned from its kind (Sky, 30 Dec 2026).
                if (isAlpha() && !isTame()) sp.displayClientMessage(Notify.text("entity.creature_entity.alpha_wont_eat", getName().getString()), true);
                else sp.displayClientMessage(Notify.text("entity.creature_entity.won_t_eat_that", getName().getString(), (d == Diet.NONE ? "it has no mouth" : "it's a " + d.id())), true);
            }
            return InteractionResult.sidedSuccess(client);
        }

        if (isKnockedOut()) { // food counts only as part of winning it over
            return !client && player instanceof ServerPlayer sp && impress.giveFood(this, sp, stack) ? InteractionResult.SUCCESS : InteractionResult.sidedSuccess(client);
        }
        if (isDowned()) {
            if (!canBeRevivedBy(player)) return InteractionResult.PASS;
            if (!client && dev.primordia.neoforge.form.Shaken.stops(player)) return InteractionResult.FAIL;
            if (!client) {
                stack.consume(1, player);
                dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.EAT);
                playEat();
                revive(player);
            }
            return InteractionResult.sidedSuccess(client);
        }

        if (!isTame()) {
            if (!client && player instanceof ServerPlayer sp && dev.primordia.neoforge.social.Belongs.toSomebody(this)) {
                dev.primordia.neoforge.social.Belongs.refuse(sp, this, false);
                return InteractionResult.SUCCESS;
            }
            if (!client && player instanceof ServerPlayer sp && dev.primordia.neoforge.home.HomeFindWork.fed(sp, this, stack)) return InteractionResult.SUCCESS;
            if (!client && player instanceof ServerPlayer sp) dev.primordia.neoforge.social.Memories.note(this, sp, dev.primordia.core.social.Memory.FED);
            if (!client && player instanceof ServerPlayer sp && impress.giveFood(this, sp, stack)) return InteractionResult.SUCCESS;
            if (!client && player instanceof ServerPlayer sp) befriend(sp, stack, d, meat);
            return InteractionResult.sidedSuccess(client);
        }

        if (!client && isOwnedBy(player) && getHealth() < getMaxHealth() && dev.primordia.neoforge.form.Shaken.stops(player)) return InteractionResult.FAIL;
        if (!isOwnedBy(player)) return InteractionResult.PASS; // only the owner feeds for DNA and breeds
        if (!client && player instanceof ServerPlayer sp && dev.primordia.neoforge.breeding.Breeding.court(this, sp, stack)) {
            return InteractionResult.SUCCESS;
        }
        if (!client && player instanceof ServerPlayer sp) {
            if (isBaby()) setAge(dev.primordia.core.breeding.BreedingRules.fedAge(getAge())); // feeding speeds growing up
            BossThreat.healed(sp, this, food.nutrition());
            heal(food.nutrition());
            Bonds.fed(this, sp, stack);
            fedSinceMoult = true;
            Progression.giveDna(sp, DnaRewards.food(food.nutrition(), recentMeals), "fed " + getName().getString());
            recentMeals++;
            stack.consume(1, player);
            dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.EAT);
            playEat();
            level().broadcastEntityEvent(this, (byte) 7); // hearts
        }
        return InteractionResult.sidedSuccess(client);
    }

    /**
     * What its owner's hand does to a companion's copy in an arena, instead of {@link #mobInteract}: food gets it up or heals it,
     * and an empty hand strokes it or opens its pouch. Anything it would give for good (its bags, what it moults, an egg) stays
     * with the one it stands in for.
     */
    public void tendCopy(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food != null && diet().accepts(isMeat(stack)) && !dev.primordia.neoforge.form.Shaken.stops(player)) {
            if (isDowned() ? !canBeRevivedBy(player) : !isOwnedBy(player) || getHealth() >= getMaxHealth()) return;
            if (isDowned()) revive(player);
            else {
                BossThreat.healed(player, this, food.nutrition());
                heal(food.nutrition());
                level().broadcastEntityEvent(this, (byte) 7);
            }
            stack.consume(1, player);
            dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.EAT);
            playEat();
        } else if (stack.isEmpty() && hand == InteractionHand.MAIN_HAND && isOwnedBy(player) && !isDowned()) {
            if (player.isShiftKeyDown()) Bonds.openPouch(this, player);
            else if (!BondGrowth.show(player, this)) Bonds.groom(this, player);
        }
    }

    /** Feeding a wild creature may befriend it. A befriended creature teaches you every part it has. */
    private void befriend(ServerPlayer player, ItemStack stack, Diet d, boolean meat) {
        if (dev.primordia.neoforge.home.HomeFindWork.guard(this)) return; // a find's guard is won over at its find, never fed away
        if (isGiant() || isApex()) { // a giant or the apex never joins a pack (see progress.Giants), not even for food
            player.displayClientMessage(Notify.text("entity.creature_entity.giant_wont_befriend", getName().getString()), true);
            return;
        }
        if (isAlpha()) { // it leads its herd: food is only part of winning it over
            player.displayClientMessage(Notify.text("entity.creature_entity.alpha_food_alone", getName().getString()), true);
            return;
        }
        int pack = packSize(player);
        int max = packLimit(player);
        boolean full = pack >= max;
        if (full && !Nests.hasRoom(player)) {
            player.displayClientMessage(Notify.text("entity.creature_entity.pack_full_creatures_have", max), true);
            return;
        }
        long now = level().getGameTime();
        if (now < befriendReadyAt) { // still eating the last one: spamming food does nothing
            player.displayClientMessage(Notify.text("entity.creature_entity.still_eating", getName().getString()), true);
            return;
        }
        befriendReadyAt = now + CompanionRules.BEFRIEND_FEED_COOLDOWN;
        String favourite = dev.primordia.neoforge.social.ImpressEncounter.taste(this).food();
        boolean loved = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(favourite);
        FoodProperties food = stack.get(DataComponents.FOOD);
        int nutrition = food == null ? 1 : food.nutrition();
        stack.consume(1, player);
        dev.primordia.neoforge.voice.Voices.say(this, dev.primordia.core.voice.Voice.Utterance.EAT);
        playEat();
        boolean specialist = d != Diet.OMNIVORE; // a specialist loves the one kind of food it eats
        if (getRandom().nextDouble() < CompanionRules.befriendChance(loved, specialist, nutrition, befriendTries)) {
            tame(player);
            dev.primordia.neoforge.nest.BoxMarks.joined(this);
            setOrder(Order.FOLLOW);
            setTarget(null);
            getNavigation().stop();
            level().broadcastEntityEvent(this, (byte) 7);
            for (var p : genome.parts()) if (Progression.bodiesTeach(p.partId())) Progression.unlockPart(player, p.partId());
            if (!full) dev.primordia.neoforge.util.Notify.event(player, "pack", genome(), Notify.text("entity.creature_entity.has_befriended", getName().getString())
                    .withStyle(net.minecraft.ChatFormatting.GREEN));
            dev.primordia.neoforge.social.Social.impressed(player, this); // the gift route pays like the display route
            if (full) dev.primordia.neoforge.nest.WhoRests.ask(player, this); // after Social.impressed, which needs it in the world
        } else {
            befriendTries++;
            level().broadcastEntityEvent(this, (byte) 6); // smoke
            if (!loved) { // a hint: what it really wants
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(favourite));
                if (item != net.minecraft.world.item.Items.AIR)
                    player.displayClientMessage(Notify.text("entity.creature_entity.wants_favourite", getName().getString(),
                            new ItemStack(item).getHoverName().getString()), true);
            }
        }
    }

    /** How many of this player's own creatures are in the loaded world (species and settlement members, and creatures living at a Nest, don't count). */
    public static int packSize(ServerPlayer player) {
        // Loaded ones in every dimension, then the saved roster for the rest, so a companion parked on Stay far away
        // (or in another dimension) still takes its slot and can't be used to befriend past the limit.
        java.util.Set<java.util.UUID> counted = new java.util.HashSet<>();
        for (ServerLevel level : player.server.getAllLevels()) {
            for (CreatureEntity c : level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(CreatureEntity.class),
                    c -> c.isAlive() && !c.arenaCopy() && c.groupOwner().isEmpty() && player.getUUID().equals(c.getOwnerUUID()) && c.order().inPack())) {
                counted.add(c.getUUID());
            }
        }
        int n = counted.size();
        var roster = dev.primordia.neoforge.ownership.OwnershipData.get(player.server).roster();
        for (var e : roster.byOwner(dev.primordia.core.ownership.Owner.player(player.getUUID()))) {
            if (counted.contains(e.entity()) || e.state() != dev.primordia.core.ownership.Roster.State.UNLOADED || e.data() == null) continue;
            if (dev.primordia.core.companion.Order.parse(CreatureRecord.summary(e.data()).order()).inPack()) n++;
        }
        return n;
    }

    /** Wild creatures get a design generated from the biome they spawn in. */
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason,
                                        @Nullable SpawnGroupData data) {
        // A natural spawn group is a herd: one species, and its third member leads it as the alpha.
        Herd herd = data instanceof Herd h ? h : new Herd(getRandom().nextLong());
        herd.members++;
        super.finalizeSpawn(level, difficulty, reason, herd);
        // Nether natives (spawned or hatched from a Nether herd nest) are born heat-proof (Nether integration).
        if (!isTame() && level.getLevel().dimension() == net.minecraft.world.level.Level.NETHER) setHeatproof(true);
        // So are the natives of a planet whose hazard is heat (Voyage: Scald's lava seas).
        if (!isTame() && dev.primordia.neoforge.voyage.Planets.at(level.getLevel())
                .map(pl -> pl.hazards().contains(dev.primordia.core.voyage.Hazard.HEAT.id)).orElse(false)) setHeatproof(true);
        if (!isTame() && colourVariant() < 0) setColourVariant(dev.primordia.core.genome.ColourMorph.roll(herd.seed, getRandom().nextLong()));
        if (genome == null && !isTame()) {
            // Every member reads its species from the same spot: the herd's origin, else where its first member
            // spawned. Reading each member's own spot split a herd that straddled a biome border into two species.
            if (herd.firstAt == null) herd.firstAt = blockPosition();
            BlockPos from = herd.origin != null ? herd.origin : herd.firstAt;
            setGenome(herd.genome != null ? herd.genome : herd.slot >= 0 ? WildSpawns.designForSlot(level.getLevel(), from,
                    herd.seed, herd.slot, herd.playerDesigns)
                    : WildSpawns.designFor(level.getLevel(), from, herd.seed));
            // A wild species grows with whoever is nearest: a new player meets its plain first generation, and the
            // whole design only at the top level (core Generations). Other players' designs and alien planets' own
            // creatures are met as they were made, and so is everything where nobody is about.
            if ((reason == MobSpawnType.NATURAL || reason == MobSpawnType.CHUNK_GENERATION)
                    && dev.primordia.core.wild.WildDesigns.WILD.equals(genome.author())
                    && !(level.getLevel() instanceof dev.primordia.neoforge.worldgen.PlanetLevel)
                    && level.getLevel().getNearestPlayer(getX(), getY(), getZ(), -1, false) instanceof net.minecraft.server.level.ServerPlayer near) {
                setGenome(dev.primordia.core.wild.Generations.at(genome, dev.primordia.neoforge.data.Evolution.get(near).level(),
                        dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
            }
            // Very rarely one of them has the eyes of another kind of animal.
            if ((reason == MobSpawnType.NATURAL || reason == MobSpawnType.CHUNK_GENERATION) && dev.primordia.core.wild.WildDesigns.WILD.equals(genome.author())
                    && !(level.getLevel() instanceof dev.primordia.neoforge.worldgen.PlanetLevel))
                setGenome(dev.primordia.core.wild.WildDesigns.oddEyed(genome, getRandom().nextLong(), dev.primordia.neoforge.data.PartDataLoader.INSTANCE));
            setGenome(dev.primordia.core.genome.CoatPatterns.individual(genome, herd.seed + herd.members)); // no two that stand together look alike
            if ((reason == MobSpawnType.NATURAL || reason == MobSpawnType.CHUNK_GENERATION)
                    && herd.members == dev.primordia.core.progress.StageGoals.ALPHA_HERD_SIZE) {
                makeAlpha(WildSpawns.nativeParts(level instanceof net.minecraft.server.level.ServerLevel sl
                        ? dev.primordia.neoforge.voyage.TerraChunks.nativeBiome(sl, blockPosition()) : level.getBiome(blockPosition())));
            } else if (reason == MobSpawnType.NATURAL && wildMark != null && !wildMark.aquatic()
                    && dev.primordia.core.wild.HerdLife.young(herd.seed, herd.members)) {
                // Some of a land herd's later members are its young, part-grown.
                hatchYoung((int) (dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS
                        * dev.primordia.core.wild.HerdLife.growthLeft(herd.seed, herd.members)));
            }
        }
        return herd;
    }

    /** Shared by a spawn group: its species seed and how many have spawned. */
    static final class Herd extends net.minecraft.world.entity.AgeableMob.AgeableMobGroupData {
        final long seed;
        /** The biome species to use (0 to 3), or -1 to pick one from the seed. */
        final int slot;
        /** Whether this herd may be a player's design living wild. */
        final boolean playerDesigns;
        /** Where the herd started: every member takes its species from this spot's biome, even across a border. */
        @Nullable final BlockPos origin;
        /** A fixed design for every member (a niche's own species), or null. */
        @Nullable final dev.primordia.core.genome.Genome genome;
        int members;
        /** Where the first member spawned, for herds with no origin. */
        @Nullable BlockPos firstAt;

        Herd(long seed) {
            this(seed, -1, true, null, null);
        }

        Herd(long seed, int slot, boolean playerDesigns, @Nullable BlockPos origin, @Nullable dev.primordia.core.genome.Genome genome) {
            super(false); // no babies
            this.seed = seed;
            this.slot = slot;
            this.playerDesigns = playerDesigns;
            this.origin = origin;
            this.genome = genome;
        }
    }

    /** Spawn group data for a herd the wild spawner places: one species slot of the origin's biome, shared by every member. */
    public static SpawnGroupData herd(long seed, int slot, boolean playerDesigns, BlockPos origin) {
        return new Herd(seed, slot, playerDesigns, origin.immutable(), null);
    }

    /** Spawn group data for a herd of one given design (a niche's own species). */
    public static SpawnGroupData herd(long seed, dev.primordia.core.genome.Genome design) {
        return new Herd(seed, -1, false, null, design);
    }

    /**
     * Wild creatures in the open: grass, sand, terracotta or stone, in daylight-level light. In the Nether, on its own
     * ground (netherrack, nylium, soul soil, basalt, blackstone) at any light, since the Nether has no daylight.
     */
    public static boolean checkSpawnRules(EntityType<CreatureEntity> type, LevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        var below = level.getBlockState(pos.below());
        if (level instanceof net.minecraft.world.level.ServerLevelAccessor sla && sla.getLevel().dimension() == net.minecraft.world.level.Level.NETHER) {
            return below.is(BlockTags.BASE_STONE_NETHER) || below.is(BlockTags.NYLIUM) || below.is(net.minecraft.world.level.block.Blocks.SOUL_SOIL)
                    || below.is(net.minecraft.world.level.block.Blocks.SOUL_SAND) || below.is(net.minecraft.world.level.block.Blocks.GRAVEL);
        }
        boolean ground = below.is(BlockTags.ANIMALS_SPAWNABLE_ON) || below.is(BlockTags.SAND)
                || below.is(BlockTags.TERRACOTTA) || below.is(BlockTags.BASE_STONE_OVERWORLD);
        return ground && (MobSpawnType.ignoresLightRequirements(reason) || level.getRawBrightness(pos, 0) > 8);
    }

    @Nullable
    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) {
        return null; // creatures lay eggs instead; see spawnChildFromBreeding
    }

    // ---- breeding and growing up ---------------------------------------------------------------------------

    @Override
    public boolean canMate(net.minecraft.world.entity.animal.Animal other) {
        return other instanceof CreatureEntity c && dev.primordia.neoforge.breeding.Breeding.canMate(this, c);
    }

    /** Mating lays eggs rather than a live baby. */
    @Override
    public void spawnChildFromBreeding(ServerLevel level, net.minecraft.world.entity.animal.Animal partner) {
        if (partner instanceof CreatureEntity c) dev.primordia.neoforge.breeding.Breeding.layEggs(level, this, c);
    }

    /** 0 = just hatched, 1 = grown. */
    public float growth() {
        return entityData.get(GROWTH);
    }

    /** Hatchlings start small and grow evenly (vanilla babies are a fixed half size). */
    @Override
    public float getAgeScale() {
        return (float) dev.primordia.core.breeding.BreedingRules.sizeAt(growth());
    }

    /** Growing up restores full health and the right to fight. */
    @Override
    protected void ageBoundaryReached() {
        super.ageBoundaryReached();
        if (!level().isClientSide && genome != null) {
            if (!isBaby()) growTicks = dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS; // a fresh day for its own young
            entityData.set(GROWTH, isBaby() ? 0f : 1f);
            applyStats(StatCalculator.profile(genome, PartDataLoader.INSTANCE));
            if (!isBaby() && getOwner() instanceof ServerPlayer owner) {
                dev.primordia.neoforge.util.Notify.event(owner, "pack", genome(), Notify.text("entity.creature_entity.has_grown_up", getName().getString()).withStyle(net.minecraft.ChatFormatting.GREEN));
            }
        }
    }
}
