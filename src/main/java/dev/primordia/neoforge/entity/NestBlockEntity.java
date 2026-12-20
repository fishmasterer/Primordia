package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * A Nest's state: who owns it, the food stored in it, and the residents who live around it. Raids take from its
 * food store and migration adds room (0.11.0). Creatures that don't fit the pack go to the owner's
 * {@link dev.primordia.neoforge.nest.CreatureStorage}, shared by all their Nests; a herd saved inside a Nest by an
 * older version moves there the first time the Nest ticks.
 */
public class NestBlockEntity extends BlockEntity {
    /** Residents a Nest from before levels held (six, plus migration room), until its level is set. */
    public static final int RESIDENT_CAPACITY = 6;
    /** Food points a Nest holds (one point per hunger point of food). */
    public static final int FOOD_CAPACITY = 200;
    /** The Nest feeds its owner and heals their pack within this range. */
    public static final double CARE_RANGE = 8;
    /** How often the Nest feeds and heals, in ticks. */
    public static final int CARE_INTERVAL = 100;
    /** Health a pack creature regains per food point. */
    public static final float HEAL_PER_FOOD = 2;

    @Nullable private UUID owner;
    private String ownerName = "";
    private int food;
    /**
     * The Nest's level, 1 to 5 ({@link dev.primordia.core.nest.NestLevels}). 0 is a Nest saved before levels: it is
     * set to its owner's evolution level, for free, the first time it ticks with its owner online.
     */
    private int nestLevel = 1;
    /** Extra room earned by founding this Nest on a migration. */
    private int extraHerd;
    /**
     * Creatures waiting inside the Nest, from before storage. An owned Nest moves them into its owner's storage on its
     * first tick; an unowned one keeps them until it is claimed, or lets them out if it is broken.
     */
    private final ListTag herd = new ListTag();
    /** Creatures told to live around this Nest (the whistle's Nest order). They roam outside, unlike the herd. */
    private final java.util.Map<UUID, String> residents = new java.util.LinkedHashMap<>();
    /**
     * Each resident's job and what the dawn needs to know about it (diet, species, health), kept while it is away
     * so jobs pay out with the Nest unloaded. A resident with no entry (from before jobs) is a guard.
     */
    private final java.util.Map<UUID, Work> work = new java.util.HashMap<>();

    /** A resident's job, and its diet, species and power as last seen ({@link dev.primordia.core.nest.NestJobs.Worker}). */
    public record Work(String job, boolean plants, boolean meat, String species, double power) {
        public static final Work GUARD = new Work("guard", true, true, "", 1);

        public dev.primordia.core.nest.NestJobs.Worker worker() {
            return new dev.primordia.core.nest.NestJobs.Worker(dev.primordia.core.nest.NestJobs.Job.parse(job), plants, meat, species, power);
        }
    }

    public NestBlockEntity(BlockPos pos, BlockState state) {
        super(Primordia.NEST_ENTITY.get(), pos, state);
    }

    @Nullable public UUID owner() { return owner; }

    public String ownerName() { return ownerName; }

    public boolean isOwner(ServerPlayer p) { return owner != null && owner.equals(p.getUUID()); }

    /** Players who may use this Nest: its owner, their allies, or anyone if nobody owns it. */
    public boolean mayUse(ServerPlayer p) {
        if (owner == null || isOwner(p)) return true;
        return dev.primordia.neoforge.team.Teams.allied(p.server, owner, p.getUUID());
    }

    public void claim(ServerPlayer p) {
        owner = p.getUUID();
        ownerName = p.getName().getString();
        setChanged();
    }

    public int food() { return food; }

    /** Stores food points; returns how many fitted. */
    public int addFood(int points) {
        int added = Math.max(0, Math.min(points, FOOD_CAPACITY - food));
        food += added;
        if (added > 0) setChanged();
        return added;
    }

    /** Food points one dropped bread carries: bread's own 5 hunger. */
    public static final int POINTS_PER_BREAD = 5;

    /** The Nest is gone: its stored food drops as bread, one per {@link #POINTS_PER_BREAD} points, rounded up. */
    public void dropFood() {
        if (level == null || level.isClientSide || food <= 0) return;
        int bread = (food + POINTS_PER_BREAD - 1) / POINTS_PER_BREAD;
        food = 0;
        while (bread > 0) {
            int n = Math.min(64, bread);
            bread -= n;
            net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                    new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, n));
        }
    }

    /** Takes up to {@code points} food from the store (a raid); returns how much was taken. */
    public int takeFood(int points) {
        int taken = Math.max(0, Math.min(points, food));
        food -= taken;
        if (taken > 0) setChanged();
        return taken;
    }

    /** Creatures from an old save still waiting inside this Nest (see {@link #herd}). */
    public int herdSize() { return herd.size(); }

    /** Room a migration added to this Nest. */
    public void addResidentRoom(int extra) {
        extraHerd += Math.max(0, extra);
        setChanged();
    }

    public int residentCount() { return residents.size(); }

    /** How many creatures can live around this Nest: its level's number, plus any migration room. */
    public int residentCapacity() {
        return (nestLevel == 0 ? RESIDENT_CAPACITY : dev.primordia.core.nest.NestLevels.residents(nestLevel)) + extraHerd;
    }

    /** The Nest's level, 1 to 5 (an old Nest whose level isn't set yet reads as 1). */
    public int nestLevel() { return Math.max(1, nestLevel); }

    /** How far residents roam from this Nest. */
    public int radius() {
        return nestLevel == 0 ? dev.primordia.core.nest.NestLevels.radius(dev.primordia.core.nest.NestLevels.MAX)
                : dev.primordia.core.nest.NestLevels.radius(nestLevel);
    }

    public void setNestLevel(int level) {
        nestLevel = dev.primordia.core.nest.NestLevels.clamp(level);
        setChanged();
    }

    /** True while an old Nest waits for its owner to be online to get its level. */
    public boolean levelPending() { return nestLevel == 0; }

    public boolean hasResident(UUID id) { return residents.containsKey(id); }

    /** The creatures living here and their names, in the order they came. */
    public java.util.Map<UUID, String> residents() { return java.util.Collections.unmodifiableMap(residents); }

    /** Names of the creatures living here, in the order they came. */
    public java.util.List<String> residentNames() { return java.util.List.copyOf(residents.values()); }

    /** Lets a creature live here. False if there's no room (a creature already living here always fits). */
    public boolean addResident(UUID id, String name) {
        if (!residents.containsKey(id) && residents.size() >= residentCapacity()) return false;
        if (!name.equals(residents.put(id, name))) setChanged();
        return true;
    }

    /** Keeps the journal's list of Nests current (see NestLedger). */
    @Override
    public void setChanged() {
        super.setChanged();
        if (level != null && !level.isClientSide) dev.primordia.neoforge.nest.NestLedger.record(this);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) dev.primordia.neoforge.nest.NestLedger.record(this);
    }

    /** A resident's job and what the dawn knows of it. */
    public Work work(UUID id) { return work.getOrDefault(id, Work.GUARD); }

    /** Sets a resident's job, if its diet and the Nest's level allow it. */
    public boolean setJob(UUID id, dev.primordia.core.nest.NestJobs.Job job) {
        if (!residents.containsKey(id)) return false;
        Work w = work(id);
        if (!dev.primordia.core.nest.NestJobs.allowed(job, nestLevel(), w.plants(), w.meat())) return false;
        work.put(id, new Work(job.id, w.plants(), w.meat(), w.species(), w.power()));
        setChanged();
        return true;
    }

    /** Notes a resident's diet, species and health for the dawn (it keeps its job). */
    public void noteResident(CreatureEntity c) {
        if (!residents.containsKey(c.getUUID())) return;
        Work w = work(c.getUUID());
        var diet = c.diet();
        double power = dev.primordia.core.nest.NestJobs.power(c.getMaxHealth(), dev.primordia.core.part.Stats.BASE.health());
        Work now = new Work(w.job(), diet.eatsPlants(), diet.eatsMeat(), dev.primordia.neoforge.social.Social.species(c), Math.round(power * 100) / 100.0);
        if (!now.equals(work.get(c.getUUID()))) {
            work.put(c.getUUID(), now);
            setChanged();
        }
    }

    public void removeResident(UUID id) {
        work.remove(id);
        if (residents.remove(id) != null) setChanged();
    }

    /**
     * Moves an old herd into the owner's storage (past its limit if need be, so nothing is lost). Returns how many
     * moved. Does nothing for an unowned Nest.
     */
    public int moveHerdToStorage() {
        if (owner == null || herd.isEmpty() || !(level instanceof ServerLevel server)) return 0;
        var storage = dev.primordia.neoforge.nest.CreatureStorage.get(server.getServer());
        int n = herd.size();
        for (Tag t : herd) storage.add(owner, (CompoundTag) t, true);
        herd.clear();
        setChanged();
        return n;
    }

    /** The Nest was broken: everyone waiting walks out, still befriended. */
    public void dropHerd() {
        if (!(level instanceof ServerLevel server)) return;
        for (Tag t : herd) {
            CreatureEntity c = Primordia.CREATURE.get().create(server);
            if (c == null) continue;
            c.load((CompoundTag) t);
            c.moveTo(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, 0, 0);
            server.addFreshEntity(c);
        }
        herd.clear();
    }

    /** Server tick: every few seconds, feed the owner and heal their pack from the food store. */
    public static void serverTick(Level level, BlockPos pos, BlockState state, NestBlockEntity nest) {
        if (!nest.herd.isEmpty() && nest.owner != null) nest.moveHerdToStorage();
        if (nest.nestLevel == 0 && nest.owner != null && level.getGameTime() % 20 == 0
                && level.getServer() != null && level.getServer().getPlayerList().getPlayer(nest.owner) instanceof ServerPlayer o) {
            nest.setNestLevel(dev.primordia.core.nest.NestLevels.startingLevel(dev.primordia.neoforge.data.Evolution.get(o).level(),
                    nest.residents.size(), nest.extraHerd));
        }
        if (level.getGameTime() % CARE_INTERVAL == 0 && nest.owner != null && level instanceof ServerLevel sl) nest.collectDawn(sl);
        if (level.getGameTime() % CARE_INTERVAL != 0 || nest.food <= 0 || nest.owner == null) return;
        AABB area = new AABB(pos).inflate(CARE_RANGE);
        var owner = level.getPlayerByUUID(nest.owner);
        if (owner instanceof ServerPlayer sp && area.contains(sp.position()) && sp.getFoodData().needsFood()) {
            int want = Math.min(nest.food, 20 - sp.getFoodData().getFoodLevel());
            sp.getFoodData().eat(want, 0.3f);
            nest.food -= want;
            nest.setChanged();
        }
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, area,
                c -> c.isTame() && nest.owner.equals(c.getOwnerUUID()) && c.getHealth() < c.getMaxHealth())) {
            if (nest.food <= 0) break;
            c.heal(HEAL_PER_FOOD);
            nest.food--;
            nest.setChanged();
        }
    }

    /**
     * Takes in what the residents brought at dawn while the Nest was away (step 3): food into the store, and young
     * from a Brood pair, born beside a parent and living here if there's room, else sent to the owner's storage.
     */
    void collectDawn(ServerLevel level) {
        var p = dev.primordia.neoforge.nest.NestLedger.takeForNest(level, worldPosition);
        if (p.food() > 0) addFood(p.food());
        int left = p.young();
        for (int i = 0; i < p.young(); i++) if (raiseYoung(level)) left--;
        dev.primordia.neoforge.nest.NestLedger.returnYoung(level, worldPosition, left);
    }

    private boolean raiseYoung(ServerLevel level) {
        CreatureEntity parent = null;
        for (var e : work.entrySet()) {
            if (dev.primordia.core.nest.NestJobs.Job.parse(e.getValue().job()) != dev.primordia.core.nest.NestJobs.Job.BROOD) continue;
            if (level.getEntity(e.getKey()) instanceof CreatureEntity c && c.isAlive() && c.genome().isPresent()) { parent = c; break; }
        }
        if (parent == null || owner == null) return false;
        CreatureEntity young = Primordia.CREATURE.get().create(level);
        if (young == null) return false;
        young.moveTo(parent.getX(), parent.getY(), parent.getZ(), level.random.nextFloat() * 360f, 0);
        young.setGenome(parent.genome().get());
        young.hatchYoung(dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS);
        young.setPersistenceRequired();
        young.setTame(true, false);
        young.setOwnerUUID(owner);
        level.addFreshEntity(young);
        if (dev.primordia.neoforge.entity.NestKeeping.settle(this, young) != null) {
            dev.primordia.neoforge.nest.CreatureStorage.store(level.getServer(), owner, young, true);
        }
        if (level.getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer o)
            dev.primordia.neoforge.util.Notify.event(o, "pack", "nest.jobs.young_born", parent.getName().getString());
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putString("OwnerName", ownerName);
        tag.putInt("Food", food);
        tag.putInt("ExtraHerd", extraHerd);
        tag.putInt("Level", nestLevel);
        tag.put("Herd", herd.copy());
        ListTag ids = new ListTag();
        ListTag names = new ListTag();
        residents.forEach((id, name) -> {
            ids.add(net.minecraft.nbt.NbtUtils.createUUID(id));
            names.add(net.minecraft.nbt.StringTag.valueOf(name));
        });
        tag.put("Residents", ids);
        ListTag works = new ListTag();
        work.forEach((id, w) -> {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", id);
            t.putString("Job", w.job());
            t.putBoolean("Plants", w.plants());
            t.putBoolean("Meat", w.meat());
            t.putString("Species", w.species());
            t.putDouble("Power", w.power());
            works.add(t);
        });
        tag.put("ResidentWork", works);
        tag.put("ResidentNames", names);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ownerName = tag.getString("OwnerName");
        food = tag.getInt("Food");
        extraHerd = tag.getInt("ExtraHerd");
        nestLevel = tag.contains("Level") ? tag.getInt("Level") : 0; // no Level: saved before levels
        herd.clear();
        herd.addAll(tag.getList("Herd", Tag.TAG_COMPOUND));
        residents.clear();
        ListTag ids = tag.getList("Residents", Tag.TAG_INT_ARRAY), names = tag.getList("ResidentNames", Tag.TAG_STRING);
        for (int i = 0; i < ids.size(); i++) residents.put(net.minecraft.nbt.NbtUtils.loadUUID(ids.get(i)), i < names.size() ? names.getString(i) : "");
        work.clear();
        for (Tag t : tag.getList("ResidentWork", Tag.TAG_COMPOUND)) {
            CompoundTag w = (CompoundTag) t;
            if (w.hasUUID("Id") && residents.containsKey(w.getUUID("Id")))
                work.put(w.getUUID("Id"), new Work(w.getString("Job"), w.getBoolean("Plants"), w.getBoolean("Meat"), w.getString("Species"), w.getDouble("Power")));
        }
    }
}
