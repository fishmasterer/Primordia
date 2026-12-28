package dev.primordia.neoforge.weapon;

import dev.primordia.core.companion.CombatRules;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;

/**
 * What a sword, an axe or a mace does in the hand of a creature: a little ({@link CombatRules#held}). Its own attack and pace are taken out of
 * the body's attributes in {@code Forms.applyGear}. What Minecraft adds to the blow itself, for its enchantments and a mace's fall, is
 * taken out here. Looting, Fire Aspect, Knockback and everything else a held thing does stays.
 */
public final class HeldThings {
    private HeldThings() {}

    /** The blow a player strikes now, as Minecraft works it out. */
    private record Blow(ServerPlayer by, Entity at, long time, double charge, double crit) {}
    private static Blow blow;

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (AttackEntityEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) blow = new Blow(p, e.getTarget(), p.level().getGameTime(), p.getAttackStrengthScale(.5F), 1);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (CriticalHitEvent e) -> {
            if (blow != null && blow.by == e.getEntity() && e.isCriticalHit()) blow = new Blow(blow.by, blow.at, blow.time, blow.charge, e.getDamageMultiplier());
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && Forms.strikesWithBody(p)) tell(p); });
        // First, so that all the rest works on the body's own blow.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, HeldThings::incoming);
        // A made weapon does its own work: a sword in hand sweeps nothing beside it.
        NeoForge.EVENT_BUS.addListener((SweepAttackEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && Weapons.inUse(p).isPresent()) e.setSweeping(false); });
    }

    private static final String TOLD = "primordia_body_blow";

    /** Says once, ever, that the body does the hitting: on joining with a body, or on first taking a weapon of Minecraft's in hand. */
    static void tell(ServerPlayer p) {
        CompoundTag kept = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (kept.getBoolean(TOLD)) return;
        kept.putBoolean(TOLD, true);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        Notify.event(p, "creature", "weapon.body_blow");
    }

    /** What the hand holds has changed, and with it the body's attributes. */
    public static void changed(ServerPlayer p) { if (Forms.strikesWithBody(p) && Forms.heldAttack(p) > 0) tell(p); }

    private static void incoming(LivingIncomingDamageEvent e) {
        DamageSource s = e.getSource();
        if (!(s.getEntity() instanceof ServerPlayer p) || s.getDirectEntity() != p || !s.is(DamageTypes.PLAYER_ATTACK)) return;
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty() || !Forms.strikesWithBody(p)) return;
        LivingEntity struck = e.getEntity();
        e.addReductionModifier(DamageContainer.Reduction.ARMOR, (c, less) -> Math.max(less, armour(struck, c.getNewDamage()))); // whatever Breach takes off it
        Blow b = blow;
        if (b == null || b.by != p || b.at != struck || b.time != p.level().getGameTime()) return;
        blow = null; // a sweep's other hits are none of this
        float attack = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        double books = EnchantmentHelper.modifyDamage(p.serverLevel(), held, struck, s, attack) - attack, fall = held.getItem().getAttackDamageBonus(struck, attack, s);
        if (books == 0 && fall == 0) return;
        double own = Forms.heldAttack(p);
        boolean made = Weapons.inUse(p).isPresent();
        double adds = CombatRules.held(own + books + fall, made) - CombatRules.held(own, made);
        e.setAmount((float) Math.max(0, e.getAmount() - books * b.charge - fall * b.crit + adds * b.charge));
    }

    /** What armour takes off a hit with nothing to weaken it. */
    private static float armour(LivingEntity struck, float damage) {
        float toughness = 2 + (float) struck.getAttributeValue(Attributes.ARMOR_TOUGHNESS) / 4, armour = struck.getArmorValue();
        return damage * net.minecraft.util.Mth.clamp(armour - damage / toughness, armour * .2F, 20) / 25;
    }
}
