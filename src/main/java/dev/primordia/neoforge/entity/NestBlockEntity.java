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
 * A Nest's state: who owns it, the food stored in it, and the herd that waits there (befriended creatures that
 * didn't fit in your pack). Raids take from its food store and migration adds herd room (0.11.0).
 */
public class NestBlockEntity extends BlockEntity {
    /** Creatures that can wait at a new Nest. Migration adds to it ({@link #herdCapacity()}). */
    public static final int HERD_CAPACITY = 6;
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
    /** Extra herd room earned by founding this Nest on a migration. */
    private int extraHerd;
    private final ListTag herd = new ListTag();
    /** Creatures told to live around this Nest (the whistle's Nest order). They roam outside, unlike the herd. */
    private final java.util.Map<UUID, String> residents = new java.util.LinkedHashMap<>();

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

    public int herdSize() { return herd.size(); }

    /** How many creatures can wait here. */
    public int herdCapacity() { return HERD_CAPACITY + extraHerd; }

    public void addHerdCapacity(int extra) {
        extraHerd += Math.max(0, extra);
        setChanged();
    }

    public int residentCount() { return residents.size(); }

    /** How many creatures can live around this Nest: as many as can wait inside it. */
    public int residentCapacity() { return herdCapacity(); }

    public boolean hasResident(UUID id) { return residents.containsKey(id); }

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

    public void removeResident(UUID id) {
        if (residents.remove(id) != null) setChanged();
    }

    /** Sends a creature to wait here. False if the herd is full. */
    public boolean store(CreatureEntity c) {
        if (herd.size() >= herdCapacity()) return false;
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        tag.remove("UUID");
        tag.remove("Pos");
        herd.add(tag);
        c.discard();
        setChanged();
        return true;
    }

    /** Lets the newest waiting creature out next to the Nest, following {@code p}. */
    @Nullable
    public CreatureEntity release(ServerPlayer p) {
        if (herd.isEmpty() || !(level instanceof ServerLevel server)) return null;
        CompoundTag tag = (CompoundTag) herd.remove(herd.size() - 1);
        CreatureEntity c = Primordia.CREATURE.get().create(server);
        if (c == null) return null;
        c.load(tag);
        c.moveTo(worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 0.5, p.getYRot(), 0);
        c.tame(p);
        c.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        server.addFreshEntity(c);
        setChanged();
        return c;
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
        tag.put("Herd", herd.copy());
        ListTag ids = new ListTag();
        ListTag names = new ListTag();
        residents.forEach((id, name) -> {
            ids.add(net.minecraft.nbt.NbtUtils.createUUID(id));
            names.add(net.minecraft.nbt.StringTag.valueOf(name));
        });
        tag.put("Residents", ids);
        tag.put("ResidentNames", names);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        ownerName = tag.getString("OwnerName");
        food = tag.getInt("Food");
        extraHerd = tag.getInt("ExtraHerd");
        herd.clear();
        herd.addAll(tag.getList("Herd", Tag.TAG_COMPOUND));
        residents.clear();
        ListTag ids = tag.getList("Residents", Tag.TAG_INT_ARRAY), names = tag.getList("ResidentNames", Tag.TAG_STRING);
        for (int i = 0; i < ids.size(); i++) residents.put(net.minecraft.nbt.NbtUtils.loadUUID(ids.get(i)), i < names.size() ? names.getString(i) : "");
    }
}
