package dev.primordia.neoforge.vanilla;

import dev.primordia.core.civ.war.GuardGear;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * Town guards wear what you hand them (vanilla bridges audit, idea 9; numbers in {@link GuardGear}). Sneak and use a
 * helmet, chestplate or sword on your own town's guard at its post: it puts it on and hands back what it wore. The gear
 * sits in the guard's own equipment slots, so it is drawn on the body, saved with it and dropped if it dies. What the
 * items would add by vanilla's rules is cancelled out by modifiers of our own, and our smaller numbers are added
 * instead.
 */
public final class GuardGearing {
    private GuardGearing() {}

    static final ResourceLocation ARMOUR = id("guard_gear_armour"), TOUGHNESS = id("guard_gear_toughness"),
            KNOCKBACK = id("guard_gear_knockback"), ATTACK = id("guard_gear_attack");

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path); }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, GuardGearing::interact);
        NeoForge.EVENT_BUS.addListener(GuardGearing::incoming);
        NeoForge.EVENT_BUS.addListener(GuardGearing::worn);
    }

    /** Whether this player may dress this creature: it guards a post of the player's own town. */
    public static boolean mayGear(Player p, CreatureEntity c) {
        if (!(p instanceof ServerPlayer sp) || !c.isAlive()) return false;
        Optional<UUID> town = GuardPosts.townOfPost(c);
        return town.isPresent() && RivalCities.townOf(sp.server, sp.getUUID()).filter(t -> t.id().equals(town.get())).isPresent();
    }

    /** The slot a stack goes in on a guard, or null: helmets, chestplates and swords only. */
    public static EquipmentSlot slotFor(ItemStack stack) {
        if (stack.getItem() instanceof dev.primordia.neoforge.tribe.Outfits.OutfitItem) return null; // outfits have their own rules
        if (stack.getItem() instanceof ArmorItem a && (a.getEquipmentSlot() == EquipmentSlot.HEAD || a.getEquipmentSlot() == EquipmentSlot.CHEST))
            return a.getEquipmentSlot();
        if (stack.getItem() instanceof SwordItem) return EquipmentSlot.MAINHAND;
        return null;
    }

    private static void interact(PlayerInteractEvent.EntityInteract e) {
        if (!e.getEntity().isShiftKeyDown() || !(e.getTarget() instanceof CreatureEntity c)) return;
        ItemStack held = e.getItemStack();
        EquipmentSlot slot = slotFor(held);
        if (slot == null) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (e.getLevel().isClientSide) return;
        if (!mayGear(e.getEntity(), c)) {
            Notify.bar((ServerPlayer) e.getEntity(), Notify.Tone.NOTE, "vanilla.guard_gear.not_yours");
            return;
        }
        if (slot == EquipmentSlot.MAINHAND && GuardPosts.townOfPost(c).filter(t -> dev.primordia.neoforge.civ.war.Garrisons.squadOf(c.getServer(), t, c.getUUID()).isPresent()).isPresent()) {
            Notify.bar((ServerPlayer) e.getEntity(), Notify.Tone.NOTE, "vanilla.guard_gear.no_weapons");
            return;
        }
        give(e.getEntity(), c, held, slot);
    }

    /** Puts one of {@code held} on the guard in {@code slot}; what it wore goes back to the player. */
    public static void give(Player p, CreatureEntity c, ItemStack held, EquipmentSlot slot) {
        ItemStack old = c.getItemBySlot(slot);
        c.setItemSlot(slot, held.split(1));
        c.setDropChance(slot, 2f); // what you gave it, it drops
        if (!old.isEmpty() && !p.getInventory().add(old)) p.drop(old, false);
        refresh(c);
        c.playSound(slot == EquipmentSlot.MAINHAND ? net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON.value() : net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GENERIC.value());
    }

    /** Whether a guard wears or holds anything we count. */
    public static boolean geared(LivingEntity c) {
        return c instanceof CreatureEntity && (counted(c.getItemBySlot(EquipmentSlot.HEAD)) || counted(c.getItemBySlot(EquipmentSlot.CHEST))
                || c.getItemBySlot(EquipmentSlot.MAINHAND).getItem() instanceof SwordItem);
    }

    /** Gear we count: anything but a tribe outfit, which keeps its own rules. */
    static boolean counted(ItemStack stack) {
        return !stack.isEmpty() && !(stack.getItem() instanceof dev.primordia.neoforge.tribe.Outfits.OutfitItem);
    }

    /** The armour points its gear counts for, before the body's own defence. */
    public static int gearArmour(LivingEntity c) {
        return GuardGear.armour(points(c.getItemBySlot(EquipmentSlot.HEAD)), points(c.getItemBySlot(EquipmentSlot.CHEST)));
    }

    /** The attack its sword adds, or 0. */
    public static int swordBonus(LivingEntity c) {
        if (!(c.getItemBySlot(EquipmentSlot.MAINHAND).getItem() instanceof SwordItem s)) return 0;
        return GuardGear.swordBonus(s.getTier().getAttackDamageBonus() >= Tiers.IRON.getAttackDamageBonus());
    }

    private static int points(ItemStack stack) {
        return counted(stack) && stack.getItem() instanceof ArmorItem a ? a.getDefense() : 0;
    }

    /** Sets the modifiers that make the gear count for our numbers instead of vanilla's. Called on every change and by each guard sweep. */
    public static void refresh(CreatureEntity c) {
        double[] item = new double[4]; // armour, toughness, knockback resistance, attack: what vanilla would add
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND}) {
            ItemStack stack = c.getItemBySlot(slot);
            if (!counted(stack)) continue;
            stack.forEachModifier(slot, (attr, mod) -> {
                if (mod.operation() != AttributeModifier.Operation.ADD_VALUE) return;
                if (attr.is(Attributes.ARMOR)) item[0] += mod.amount();
                else if (attr.is(Attributes.ARMOR_TOUGHNESS)) item[1] += mod.amount();
                else if (attr.is(Attributes.KNOCKBACK_RESISTANCE)) item[2] += mod.amount();
                else if (attr.is(Attributes.ATTACK_DAMAGE)) item[3] += mod.amount();
            });
        }
        AttributeInstance armour = c.getAttribute(Attributes.ARMOR);
        double body = armour == null ? 0 : armour.getBaseValue();
        int gear = gearArmour(c);
        set(c, Attributes.ARMOR, ARMOUR, (gear > 0 ? GuardGear.armourBonus(body, gear) : 0) - item[0]);
        set(c, Attributes.ARMOR_TOUGHNESS, TOUGHNESS, -item[1]);
        set(c, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, -item[2]);
        set(c, Attributes.ATTACK_DAMAGE, ATTACK, swordBonus(c) - item[3]);
    }

    private static void set(LivingEntity c, Holder<Attribute> attr, ResourceLocation id, double amount) {
        AttributeInstance a = c.getAttribute(attr);
        if (a == null) return;
        AttributeModifier now = a.getModifier(id);
        if (now != null && Math.abs(now.amount() - amount) < 1e-6) return;
        a.removeModifier(id);
        if (Math.abs(amount) > 1e-6) a.addPermanentModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
    }

    /** Whether a blow comes from (or goes to) someone gear never counts against: a player or a creature. */
    static boolean exempt(Object e) {
        return e instanceof Player || e instanceof CreatureEntity;
    }

    /** Against players and creatures, gear counts for nothing: the armour it adds is given back, and the sword's edge too. */
    private static void incoming(LivingIncomingDamageEvent e) {
        DamageSource src = e.getSource();
        LivingEntity victim = e.getEntity();
        if (geared(victim) && exempt(src.getEntity()) && !src.is(DamageTypeTags.BYPASSES_ARMOR)) {
            float amount = e.getAmount(), total = victim.getArmorValue(), tough = (float) victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            AttributeInstance a = victim.getAttribute(Attributes.ARMOR);
            int gear = gearArmour(victim);
            float without = total - (float) (gear > 0 && a != null ? GuardGear.armourBonus(a.getBaseValue(), gear) : 0);
            float withGear = CombatRules.getDamageAfterAbsorb(victim, amount, src, total, tough);
            float bare = CombatRules.getDamageAfterAbsorb(victim, amount, src, without, tough);
            if (withGear > 0 && bare > withGear) e.setAmount(amount * bare / withGear);
        }
        if (src.getEntity() instanceof CreatureEntity by && exempt(victim) && geared(by) && src.getDirectEntity() == by)
            e.setAmount(Math.max(0, e.getAmount() - swordBonus(by)));
    }

    /** Each blow a guard takes wears its armour by 3. */
    private static void worn(LivingDamageEvent.Post e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide || e.getNewDamage() <= 0) return;
        boolean changed = false;
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST}) {
            ItemStack stack = c.getItemBySlot(slot);
            if (!counted(stack) || !stack.isDamageableItem()) continue;
            stack.hurtAndBreak(GuardGear.WEAR_PER_BLOW, c, slot);
            changed = true;
        }
        if (changed) refresh(c);
    }
}
