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
    private final java.util.Map<UUID, dev.primordia.neoforge.nest.Resident> residents = new java.util.LinkedHashMap<>();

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

    /** The level it had before it was moved, if it can't stand at it yet ({@link MovedNest}); 0 otherwise. */
    private int earned;
    /** Set as it is broken: whether it was its owner's home. Never saved. */
    private boolean leftAsHome;

    /** The highest level paid for here: what it takes along when it is moved. */
    public int earnedLevel() { return Math.max(earned, nestLevel()); }

    public void earn(int level) {
        earned = dev.primordia.core.nest.NestLevels.clamp(level);
        setChanged();
    }

    boolean leftAsHome() { return leftAsHome; }

    /** Notes whether it is its owner's home, before breaking it gives them another one. */
    void leaving() {
        leftAsHome = owner != null && level instanceof ServerLevel s && s.getServer().getPlayerList().getPlayer(owner) instanceof ServerPlayer o && Nests.isHome(o, this);
    }

    public void setNestLevel(int level) {
        nestLevel = dev.primordia.core.nest.NestLevels.clamp(level);
        setChanged();
        showLevel();
    }

    /** The layer it stands in as last read, or null before the first look. Never saved. */
    @Nullable private dev.primordia.core.dwell.Dwelling place;

    /** Where it stands: on land, on the seabed (a Reef Nest) or in the rock (a Den). Read again every few seconds. */
    public dev.primordia.core.dwell.Dwelling place() {
        return place != null || !(level instanceof ServerLevel server) ? java.util.Objects.requireNonNullElse(place, dev.primordia.core.dwell.Dwelling.LAND)
                : (place = dev.primordia.neoforge.nest.NestPlaces.at(server, worldPosition));
    }

    /** Reads its place again and shows it: after its surroundings changed. */
    public void lookRound() {
        place = null;
        showLevel();
    }

    /**
     * The block looks its level ({@link NestBlock#LEVEL}) and its place; clients read the ground's size from it too. A
     * Nest under water from before there were Reef Nests loses its pocket of air.
     */
    private void showLevel() {
        if (level == null || level.isClientSide) return;
        BlockState s = level.getBlockState(worldPosition);
        if (!s.hasProperty(NestBlock.LEVEL)) return;
        BlockState now = s.setValue(NestBlock.LEVEL, nestLevel()).setValue(NestBlock.LOOK, NestBlock.Look.of(place()));
        if (place() == dev.primordia.core.dwell.Dwelling.WATER) now = now.setValue(NestBlock.WATERLOGGED, true);
        if (now != s) level.setBlock(worldPosition, now, net.minecraft.world.level.block.Block.UPDATE_ALL);
    }

    /** True if a Totem stands on this Nest: it is its tribe's camp (Nest levels design, step 4). */
    public boolean isCamp() {
        return level != null && level.getBlockState(worldPosition.above()).getBlock() instanceof dev.primordia.neoforge.tribe.TotemBlock;
    }

    /** True while an old Nest waits for its owner to be online to get its level. */
    public boolean levelPending() { return nestLevel == 0; }

    public boolean hasResident(UUID id) { return residents.containsKey(id); }

    /** The creatures living here, in the order they came. */
    public java.util.Map<UUID, dev.primordia.neoforge.nest.Resident> residents() { return java.util.Collections.unmodifiableMap(residents); }

    /** Names of the creatures living here, in the order they came. */
    public java.util.List<String> residentNames() { return residents.values().stream().map(dev.primordia.neoforge.nest.Resident::name).toList(); }

    /** Lets a creature live here. False if there's no room (a creature already living here always fits). */
    public boolean addResident(CreatureEntity c) {
        if (!residents.containsKey(c.getUUID()) && residents.size() >= residentCapacity()) return false;
        dev.primordia.neoforge.nest.Resident was = residents.get(c.getUUID());
        remember(was == null ? dev.primordia.neoforge.nest.Resident.of(c) : was.seen(c));
        return true;
    }

    /** Keeps what the Nest remembers of a loaded resident up to date (its name, its body). */
    public void refresh(CreatureEntity c) {
        dev.primordia.neoforge.nest.Resident r = residents.get(c.getUUID());
        if (r != null) remember(r.seen(c));
    }

    // ---- roles and meals (NestJobs) ---------------------------------------------------------------------------

    /** Whether residents without a pin are given roles by the Nest. */
    private boolean auto = true;

    public boolean auto() { return auto; }

    public void setAuto(boolean on) {
        if (auto == on) return;
        auto = on;
        setChanged();
    }

    /** The role a resident works at now, as {@code NestJobs.assign} worked it out. */
    public void setWorking(UUID id, String role) {
        if (residents.containsKey(id)) remember(residents.get(id).working(role));
    }

    /** Adds fed working days to a resident's service. */
    public void serve(UUID id, java.util.Map<String, Integer> days) {
        if (residents.containsKey(id)) remember(residents.get(id).served(days));
    }

    /** Its owner's pick for a resident; "" for none. */
    public void setPin(UUID id, String role) {
        if (residents.containsKey(id)) remember(residents.get(id).pin(role));
    }

    /** What this Nest keeps in the ledger: its item store, land and meals. Only for an owned Nest in a world. */
    public dev.primordia.neoforge.nest.NestYard yard() {
        return dev.primordia.neoforge.nest.NestLedger.yard(((ServerLevel) level).getServer(), net.minecraft.core.GlobalPos.of(level.dimension(), worldPosition.immutable()));
    }

    /** Sets the food store to this many points (the dawn pay and meals). */
    public void setFood(int points) {
        food = Math.max(0, Math.min(FOOD_CAPACITY, points));
        setChanged();
    }

    /** The ledger's number, changed while this Nest wasn't loaded. */
    public void adoptFood(int points) {
        food = Math.max(0, Math.min(FOOD_CAPACITY, points));
        super.setChanged();
    }

    /** Residents the last meal didn't reach: they rest until there is food. */
    public java.util.Set<UUID> unfed() { return level instanceof ServerLevel && owner != null ? yard().unfed() : java.util.Set.of(); }

    public boolean isUnfed(UUID id) { return unfed().contains(id); }

    private void remember(dev.primordia.neoforge.nest.Resident r) {
        if (!r.equals(residents.put(r.id(), r))) setChanged();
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

    public void removeResident(UUID id) {
        if (residents.remove(id) == null) return;
        if (level instanceof ServerLevel here) dev.primordia.neoforge.voyage.PlanetNests.left(here, id);
        setChanged();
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
        // A camp from before the Nest grew into the Totem's foot catches up (and a lone Nest drops it).
        if (level.getGameTime() % CARE_INTERVAL == 0 && state.hasProperty(NestBlock.CAMP) && state.getValue(NestBlock.CAMP) != NestBlock.totemAbove(level, pos))
            level.setBlock(pos, state.setValue(NestBlock.CAMP, !state.getValue(NestBlock.CAMP)), net.minecraft.world.level.block.Block.UPDATE_ALL);
        if (level.getGameTime() % CARE_INTERVAL == 0 || nest.place == null) nest.lookRound(); // a Nest from before levels had looks; and its layer may have changed
        if (!nest.herd.isEmpty() && nest.owner != null) nest.moveHerdToStorage();
        if (nest.nestLevel == 0 && nest.owner != null && level.getGameTime() % 20 == 0
                && level.getServer() != null && level.getServer().getPlayerList().getPlayer(nest.owner) instanceof ServerPlayer o) {
            nest.setNestLevel(dev.primordia.core.nest.NestLevels.startingLevel(dev.primordia.neoforge.data.Evolution.get(o).level(),
                    nest.residents.size(), nest.extraHerd));
        }
        if (level.getGameTime() % 40 == 0 && level instanceof ServerLevel server) dev.primordia.neoforge.nest.NestJobs.tick(server, nest);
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

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putString("OwnerName", ownerName);
        tag.putInt("Food", food);
        tag.putInt("ExtraHerd", extraHerd);
        tag.putInt("Level", nestLevel);
        if (earned > nestLevel) tag.putInt("Earned", earned);
        tag.put("Herd", herd.copy());
        ListTag living = new ListTag();
        for (var r : residents.values()) living.add(r.save());
        tag.put("Living", living);
        if (!auto) tag.putBoolean("NoAuto", true);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ownerName = tag.getString("OwnerName");
        food = tag.getInt("Food");
        extraHerd = tag.getInt("ExtraHerd");
        nestLevel = tag.contains("Level") ? tag.getInt("Level") : 0; // no Level: saved before levels
        earned = tag.getInt("Earned");
        herd.clear();
        herd.addAll(tag.getList("Herd", Tag.TAG_COMPOUND));
        auto = !tag.getBoolean("NoAuto");
        residents.clear();
        for (Tag t : tag.getList("Living", Tag.TAG_COMPOUND)) {
            var r = dev.primordia.neoforge.nest.Resident.load((CompoundTag) t);
            residents.put(r.id(), r);
        }
        // Saved before 0.27: ids and names only.
        ListTag ids = tag.getList("Residents", Tag.TAG_INT_ARRAY), names = tag.getList("ResidentNames", Tag.TAG_STRING);
        for (int i = 0; i < ids.size(); i++) {
            UUID id = net.minecraft.nbt.NbtUtils.loadUUID(ids.get(i));
            residents.putIfAbsent(id, new dev.primordia.neoforge.nest.Resident(id, i < names.size() ? names.getString(i) : "", java.util.Optional.empty()));
        }
    }
}
