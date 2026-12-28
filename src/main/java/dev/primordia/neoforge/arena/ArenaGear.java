package dev.primordia.neoforge.arena;

import dev.primordia.core.arena.Gathering;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.crown.ArenaBody;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** What Minecraft's gear is worth in an arena: a little, and never what decides a fight (docs/crowns.md). */
final class ArenaGear {
    private ArenaGear() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, (LivingIncomingDamageEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !byAnother(p, e.getSource().getEntity())) return;
            e.addReductionModifier(Reduction.ARMOR, (c, less) -> (float) Math.min(less, c.getNewDamage() - StageGoals.afterArmour(c.getNewDamage(), armour(p), 0)));
            e.addReductionModifier(Reduction.ENCHANTMENTS, (c, less) -> 0);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre e) -> {
            if (e.getEntity() instanceof ServerPlayer p && byAnother(p, e.getSource().getEntity())) e.setNewDamage(Math.min(e.getNewDamage(), p.getMaxHealth() * ArenaRules.ONE_BLOW));
        });
    }

    private static boolean byAnother(ServerPlayer p, Entity by) { return by != null && by != p && ArenaLevel.is(p.level()); }

    private static double defence(ServerPlayer p) { return Forms.arenaStats(p).map(Stats::defence).orElse(0.0); }

    /** The armour that counts: up to iron's, or a body's own if that is more. */
    private static double armour(ServerPlayer p) { return Math.min(p.getAttributeValue(Attributes.ARMOR), Math.max(ArenaBody.ARMOUR, defence(p))); }

    /** Whether a player wears armour, or has a weapon on their body or in their hand. */
    static boolean worn(ServerPlayer p) {
        for (EquipmentSlot s : EquipmentSlot.values()) if (s.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && !p.getItemBySlot(s).isEmpty()) return true;
        return p.getMainHandItem().getItem() instanceof ProjectileWeaponItem || Forms.heldAttack(p) > 0 || !Weapons.worn(p).isEmpty();
    }

    /** What a player's body is worth in an arena, and what their gear adds, for the screen before it. */
    static Gathering.Worth worth(ServerPlayer p) {
        Stats s = Forms.arenaStats(p).orElse(null);
        if (s == null) return Gathering.Worth.NONE;
        return new Gathering.Worth(1 + CombatRules.playerBodyAttack(s.attack() - 1), s.defence(), CombatRules.held(Forms.heldAttack(p), Weapons.inUse(p).isPresent()), Math.max(0, armour(p) - s.defence()));
    }
}
