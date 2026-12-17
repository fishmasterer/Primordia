package dev.primordia.neoforge.remains;

import dev.primordia.core.remains.KeepsakeUses;
import dev.primordia.core.remains.RemainsRules.Family;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A Trophy Rack's hung Keepsakes, and the tribe bonus they give (see {@link TrophyRackBlock}). */
public class TrophyRackBlockEntity extends BlockEntity {
    private final List<ItemStack> hung = new ArrayList<>();
    /** The last day this rack cheered its town (step 4). */
    private long cheerDay = -1;

    public TrophyRackBlockEntity(BlockPos pos, BlockState state) {
        super(Remains.TROPHY_RACK_ENTITY.get(), pos, state);
    }

    public List<ItemStack> hung() { return List.copyOf(hung); }

    public boolean isEmpty() { return hung.isEmpty(); }

    public boolean hang(ItemStack keepsake) {
        if (hung.size() >= KeepsakeUses.RACK_SLOTS || KeepsakeItem.data(keepsake) == null) return false;
        hung.add(keepsake);
        changed();
        return true;
    }

    public ItemStack takeLast() {
        if (hung.isEmpty()) return ItemStack.EMPTY;
        ItemStack s = hung.remove(hung.size() - 1);
        changed();
        return s;
    }

    private void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** The families this rack gives. */
    public Set<Family> families() {
        List<Family> fs = new ArrayList<>();
        for (ItemStack s : hung) {
            var d = KeepsakeItem.data(s);
            if (d != null) fs.add(d.family());
        }
        return KeepsakeUses.rackFamilies(fs);
    }

    public MutableComponent describe() {
        if (hung.isEmpty()) return dev.primordia.neoforge.util.Notify.text("remains.rack.empty").withStyle(ChatFormatting.GRAY);
        MutableComponent c = dev.primordia.neoforge.util.Notify.text("remains.rack.gives").withStyle(ChatFormatting.GOLD);
        for (Family f : families()) c.append(Component.literal("\n  " + f.title + ": " + KeepsakeUses.rackBonus(f)).withStyle(ChatFormatting.GRAY));
        return c;
    }

    // ---- the tribe bonus ----------------------------------------------------------------------------------

    /** The attribute and modifier each family gives a tribe member. */
    private record Bonus(Holder<Attribute> attribute, double amount, AttributeModifier.Operation op) {}

    private static final Map<Family, Bonus> BONUS = new EnumMap<>(Family.class);
    static {
        BONUS.put(Family.FANG, new Bonus(Attributes.ATTACK_DAMAGE, 0.1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        BONUS.put(Family.CLAW, new Bonus(Attributes.MOVEMENT_SPEED, 0.05, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        BONUS.put(Family.HORN, new Bonus(Attributes.KNOCKBACK_RESISTANCE, 0.15, AttributeModifier.Operation.ADD_VALUE));
        BONUS.put(Family.PLATE, new Bonus(Attributes.ARMOR, 2, AttributeModifier.Operation.ADD_VALUE));
        BONUS.put(Family.HIDE, new Bonus(Attributes.MAX_HEALTH, 4, AttributeModifier.Operation.ADD_VALUE));
        BONUS.put(Family.QUILL, new Bonus(Attributes.ATTACK_KNOCKBACK, 0.3, AttributeModifier.Operation.ADD_VALUE));
        BONUS.put(Family.FEATHER, new Bonus(Attributes.SAFE_FALL_DISTANCE, 2, AttributeModifier.Operation.ADD_VALUE));
        BONUS.put(Family.GLAND, new Bonus(Attributes.FOLLOW_RANGE, 4, AttributeModifier.Operation.ADD_VALUE));
    }

    static ResourceLocation modifierId(Family f) {
        return ResourceLocation.fromNamespaceAndPath(dev.primordia.neoforge.Primordia.MODID, "trophy_" + f.id());
    }

    private static final String UNTIL = "primordia_trophy_until";

    public static void serverTick(Level level, BlockPos pos, BlockState state, TrophyRackBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || level.getGameTime() % 100 != (pos.asLong() & 63) % 100 || be.hung.isEmpty()) return;
        be.cheer(sl, pos);
        Set<Family> fams = be.families();
        long until = level.getGameTime() + 220;
        String dim = level.dimension().location().toString();
        double reach = KeepsakeUses.RACK_REACH, totem = KeepsakeUses.RACK_TOTEM_RANGE;
        for (CreatureEntity c : sl.getEntitiesOfClass(CreatureEntity.class, new AABB(pos).inflate(reach), CreatureEntity::isAlive)) {
            var tribe = dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c).orElse(null);
            if (tribe == null || !tribe.totem().dim().equals(dim)) continue;
            var t = tribe.totem();
            if (pos.distSqr(new BlockPos(t.x(), t.y(), t.z())) > totem * totem) continue;
            for (Family f : fams) {
                Bonus b = BONUS.get(f);
                var inst = c.getAttribute(b.attribute());
                if (inst != null) inst.addOrUpdateTransientModifier(new AttributeModifier(modifierId(f), b.amount(), b.op()));
            }
            c.getPersistentData().putLong(UNTIL, until);
        }
    }

    /**
     * On town land, the rack cheers the town (step 4): once a day, Cheer for each hung Keepsake drops for every member
     * near it, as citizens drop it for help given in person.
     */
    private void cheer(ServerLevel sl, BlockPos pos) {
        long today = dev.primordia.neoforge.clock.WorldClock.day(sl.getServer());
        if (today == cheerDay) return;
        var town = dev.primordia.neoforge.civ.TownChests.townAt(sl.getServer(), sl, pos);
        if (town.isEmpty()) return;
        int got = dev.primordia.neoforge.civ.Cheer.dropForMembers(sl, town.get(), pos,
                KeepsakeUses.RACK_CHEER * hung.size(), KeepsakeUses.RACK_CHEER_REACH);
        if (got > 0) {
            cheerDay = today;
            setChanged();
        }
    }

    /** Called now and then by each creature: a member that left the rack's reach loses its trophy bonus. */
    public static void expire(CreatureEntity c) {
        var data = c.getPersistentData();
        if (!data.contains(UNTIL) || data.getLong(UNTIL) >= c.level().getGameTime()) return;
        data.remove(UNTIL);
        for (Family f : Family.values()) {
            var inst = c.getAttribute(BONUS.get(f).attribute());
            if (inst != null) inst.removeModifier(modifierId(f));
        }
        if (c.getHealth() > c.getMaxHealth()) c.setHealth(c.getMaxHealth());
    }

    // ---- saving and sync ----------------------------------------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag list = new ListTag();
        for (ItemStack s : hung) list.add(s.save(registries));
        tag.put("Hung", list);
        tag.putLong("CheerDay", cheerDay);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        hung.clear();
        for (Tag t : tag.getList("Hung", Tag.TAG_COMPOUND)) ItemStack.parse(registries, t).ifPresent(hung::add);
        cheerDay = tag.contains("CheerDay") ? tag.getLong("CheerDay") : -1;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
