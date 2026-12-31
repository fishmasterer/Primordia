package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.TribeCombatRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.List;
import java.util.UUID;

/**
 * Members' fighting strength from their role ({@link TribeCombatRules}): hunters and guards fight with their role
 * skill, the spear and the shield count in a fight, and a tribe with a Den has a healer. Kin's 75% share is applied
 * with their training in {@link TribeUpgradeData#applyKin}.
 */
public final class TribeCombat {
    private TribeCombat() {}

    public static final ResourceLocation ROLE_ATTACK = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe_role_attack");
    static final ResourceLocation ROLE_ARMOUR = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tribe_role_armour");

    static void register() {
        WorldClock.every(TribeCombatRules.HEAL_TICKS, TribeCombat::healAll);
        KinFight.register();
        Tactics.register();
        TribeBlows.register();
        WorldClock.every(Healers.MEND_CHECK, Healers::mend);
        // The camp's own fires don't burn the camp (playtest 0.25.8: members walked into the hearth and campfires
        // set by the Totem until they died). Other fire and lava still hurt.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent e) -> {
            if (e.getSource().is(net.minecraft.world.damagesource.DamageTypes.CAMPFIRE) && e.getEntity() instanceof CreatureEntity c
                    && !c.level().isClientSide() && campfireSafe(c)) e.setCanceled(true);
        });
    }

    /** A tribe's member or a rival tribe's: at home around campfires. */
    public static boolean campfireSafe(CreatureEntity c) {
        return RivalCamps.rivalOf(c).isPresent() || TribeRoles.tribeOf(c).isPresent();
    }

    /**
     * What a heal looks like (playtest 0.25.8: "there's no healing animation for the healers"): the healer turns to
     * its patient and swings, green motes run from one to the other, and a soft chime plays.
     */
    static void showHeal(ServerLevel level, CreatureEntity healer, CreatureEntity patient) {
        level.sendParticles(ParticleTypes.HEART, patient.getX(), patient.getY() + patient.getBbHeight() + 0.3, patient.getZ(), 1, 0.2, 0.1, 0.2, 0);
        if (healer == patient) return;
        healer.getLookControl().setLookAt(patient);
        healer.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        net.minecraft.world.phys.Vec3 from = healer.position().add(0, healer.getBbHeight() * 0.7, 0);
        net.minecraft.world.phys.Vec3 to = patient.position().add(0, patient.getBbHeight() * 0.6, 0);
        int steps = Math.max(3, (int) (from.distanceTo(to) * 2));
        for (int i = 0; i <= steps; i++) {
            net.minecraft.world.phys.Vec3 at = from.lerp(to, i / (double) steps);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0);
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, from.x, from.y + 0.4, from.z, 4, 0.3, 0.2, 0.3, 0);
        level.playSound(null, healer.blockPosition(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                net.minecraft.sounds.SoundSource.NEUTRAL, 0.6f, 1.3f);
    }

    /** Sets a member's fighting modifiers for its role and weapon; members out of a fighting role lose the skill's. */
    public static void apply(CreatureEntity c, String role, double skill, boolean tool, java.util.Optional<dev.primordia.core.tribe.Weapon> weapon,
                             java.util.Optional<dev.primordia.core.weapon.Design> design) {
        set(c.getAttribute(Attributes.ATTACK_DAMAGE), ROLE_ATTACK, TribeCombatRules.attackDelta(role, skill, weapon, design),
                AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        set(c.getAttribute(Attributes.ARMOR), ROLE_ARMOUR, TribeCombatRules.armour(role, tool), AttributeModifier.Operation.ADD_VALUE);
    }

    static void set(AttributeInstance a, ResourceLocation id, double amount, AttributeModifier.Operation op) {
        if (a == null) return;
        AttributeModifier now = a.getModifier(id);
        if (now != null && now.amount() == amount) return;
        a.removeModifier(id);
        if (amount != 0) a.addTransientModifier(new AttributeModifier(id, amount, op));
    }

    /** Every tribe's healer heals hurt members near it. */
    static void healAll(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) heal(server, t);
    }

    /** Each healer heals each hurt member (itself too) within range. Returns how many heals it gave. */
    public static int heal(MinecraftServer server, Tribe t) {
        List<UUID> healers = TribeCombatRules.healers(t);
        if (healers.isEmpty()) return 0;
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null) return 0;
        int healed = 0;
        float amount = TribeCombatRules.healAmount(TribeRoles.work(server, t).built(dev.primordia.core.tribe.HutKind.MENDER) > 0);
        double r2 = TribeCombatRules.HEAL_RANGE * TribeCombatRules.HEAL_RANGE;
        for (UUID h : healers) {
            if (!(level.getEntity(h) instanceof CreatureEntity healer) || !healer.isAlive() || healer.isDowned()) continue;
            for (TribeMember m : t.members()) {
                if (!(level.getEntity(m.id()) instanceof CreatureEntity c) || !c.isAlive() || c.isDowned() || c.getHealth() >= c.getMaxHealth()) continue;
                if (c.distanceToSqr(healer) > r2) continue;
                c.heal(amount);
                showHeal(level, healer, c);
                dev.primordia.neoforge.job.JobToday.add(server, t.id(), dev.primordia.core.job.JobCatalogue.HEALER, 1);
                healed++;
            }
        }
        return healed;
    }
}
