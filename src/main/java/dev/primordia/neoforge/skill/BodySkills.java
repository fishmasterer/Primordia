package dev.primordia.neoforge.skill;

import dev.primordia.core.skill.Boon;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.skill.SkillRules;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.PlayerSieges;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.contest.Championships;
import dev.primordia.neoforge.entity.BossWeakness;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.SpitGlob;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.weapon.WeaponBlows;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;

/** The skills of a player's own body: the three ways of fighting, Running and Evading. They count for nobody else. */
public final class BodySkills {
    private BodySkills() {}

    /** On a mob that a spawner made: it teaches nothing. */
    private static final String FROM_SPAWNER = "primordia_spawner";
    /** Something this close that is after a player makes a run of theirs a chase. */
    private static final double CHASED = 24;
    /** Nobody runs further than this in a second: more is a jump through the air. */
    private static final double FASTEST = 40;

    /** What a block's sprint adds to Minecraft's hunger. */
    private static final double SPRINTED = 0.1;

    static void register() {
        NeoForge.EVENT_BUS.addListener(BodySkills::strikes);
        NeoForge.EVENT_BUS.addListener(BodySkills::landed);
        NeoForge.EVENT_BUS.addListener((FinalizeSpawnEvent e) -> {
            if (e.getSpawnType() == MobSpawnType.SPAWNER || e.getSpawnType() == MobSpawnType.TRIAL_SPAWNER) e.getEntity().getPersistentData().putBoolean(FROM_SPAWNER, true);
        });
        WorldClock.everyPlayer(20, BodySkills::ran);
    }

    /** How far a player has come in a skill that counts for their body now: 0 without the part for it, or while it is closed. */
    public static double value(ServerPlayer p, Skill s) {
        return Learning.open(p, s) && SkillParts.has(s, Forms.fight(p)) ? Skills.value(p.server, p.getUUID(), s) : 0;
    }

    // ---- fighting ---------------------------------------------------------------------------------------------------

    /** Whether a plain blow is the body's own: any of a creature's body's, and without one only with nothing held that is made to hit with. */
    private static boolean bodys(ServerPlayer p) {
        return Forms.strikesWithBody(p) || p.getMainHandItem().getAttributeModifiers().modifiers().stream().noneMatch(m -> m.attribute().is(Attributes.ATTACK_DAMAGE));
    }

    /** The way of fighting a hit was struck with, or empty for one that is no skill of the body's: an arrow, a power, a ship's weapon. */
    static Optional<Skill> way(DamageSource s) {
        if (!(s.getEntity() instanceof ServerPlayer p) || s instanceof WeaponBlows.ByOtherMeans || s instanceof BossWeakness.Ranged || s.is(DamageTypes.THORNS)) return Optional.empty();
        if (s.getDirectEntity() instanceof SpitGlob) return Optional.of(Skill.SHOOTING);
        if (s.getDirectEntity() != p) return Optional.empty();
        if (s instanceof Stuns.Slam) return Optional.of(Skill.TAIL);
        if (Stuns.isMove(s)) return Optional.of(Stuns.move(s).filter(SkillParts.TAIL::contains).isPresent() ? Skill.TAIL : Skill.CLAWS);
        return s.is(DamageTypes.PLAYER_ATTACK) && bodys(p) ? Optional.of(Skill.CLAWS) : Optional.empty();
    }

    /** The player this is, or whose pack, hero, tribe or troops it belongs to; empty for all that is nobody's. */
    public static Optional<UUID> player(LivingEntity e) {
        if (e instanceof Player) return Optional.of(e.getUUID());
        if (e instanceof CreatureEntity c) {
            if (c.standsFor().isPresent()) return c.standsFor().map(CreatureEntity.StandsFor::owner);
            Optional<UUID> chief = c.groupOwner().filter(o -> o.kind() == Owner.Kind.SETTLEMENT).flatMap(o -> TribeSavedData.get(e.getServer()).get(o.id())).map(Tribe::chief);
            if (chief.isPresent()) return chief;
        }
        return e instanceof TamableAnimal t && t.isTame() ? Optional.ofNullable(t.getOwnerUUID()) : Optional.empty();
    }

    /** Whether something holds of the towns of two players. */
    private static boolean towns(MinecraftServer server, UUID a, UUID b, BiPredicate<UUID, UUID> holds) {
        return RivalCities.townOf(server, a).flatMap(x -> RivalCities.townOf(server, b).map(y -> holds.test(x.id(), y.id()))).orElse(false);
    }

    /**
     * What a player's skill adds to a hit on this one, held back against other players and theirs. While the skill is closed it adds nothing, not even
     * what every practised body has: the Tide Pool's bites are as they were set.
     */
    private static double more(ServerPlayer p, Skill s, LivingEntity struck) {
        double all = (Learning.open(p, s) ? Math.min(Boon.DAMAGE.most, SkillRules.damage(s, value(p, s))) : 0) + Talents.edge(p);
        return player(struck).map(o -> Math.min(all, towns(p.server, p.getUUID(), o, (a, b) -> TownWars.between(p.server, a, b).isPresent())
                ? SkillRules.MOST_AT_WAR : SkillRules.MOST_AT_PLAYERS)).orElse(all);
    }

    private static void strikes(LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide || e.getSource().getEntity() == e.getEntity()) return;
        way(e.getSource()).ifPresent(s -> Learnt.raise(e, 1 + more((ServerPlayer) e.getSource().getEntity(), s, e.getEntity())));
    }

    private static void landed(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        if (hit.level().isClientSide || hit == e.getSource().getEntity()) return;
        way(e.getSource()).ifPresent(s -> {
            ServerPlayer p = (ServerPlayer) e.getSource().getEntity();
            if (!teaches(p, hit)) return;
            Learning.teach(p, s, SkillRules.blow(Math.min(e.getNewDamage(), hit.getMaxHealth()), s == Skill.SHOOTING ? p.distanceTo(hit) : 0), minecrafts(hit));
        });
    }

    /**
     * Whether fighting this teaches a player: it can fight back and no spawner made it. Nothing of any player's does, so that friends
     * can't train on each other, but in the Colosseum and in a siege between their two towns.
     */
    public static boolean teaches(ServerPlayer p, LivingEntity e) {
        if (Championships.isFighter(e)) return true;
        if (dev.primordia.neoforge.arena.TestFights.in(p)) return false; // it counts for nothing
        Optional<UUID> theirs = player(e);
        if (theirs.isPresent()) return towns(p.server, p.getUUID(), theirs.get(), (a, b) -> PlayerSieges.opposed(p.server, a, b));
        return !e.getPersistentData().getBoolean(FROM_SPAWNER) && (e instanceof Enemy || e instanceof CreatureEntity || e instanceof Mob m && m.getTarget() != null);
    }

    private static boolean minecrafts(LivingEntity e) {
        return !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals(Primordia.MODID);
    }

    // ---- on foot ----------------------------------------------------------------------------------------------------

    private static final ServerScoped<Map<UUID, Vec3>> WERE = ServerScoped.perPlayer(HashMap::new); // memory-only: a second long

    private static void ran(ServerPlayer p) {
        Vec3 was = WERE.get().put(p.getUUID(), p.position());
        if (was != null) ran(p, p.position().distanceTo(was));
    }

    /** So many blocks in the last second. Also called by tests, whose mock players don't move by themselves. */
    public static void ran(ServerPlayer p, double blocks) {
        if (blocks < 1 || blocks > FASTEST || p.isPassenger() || p.getAbilities().flying || !(p.isSprinting() || p.isSwimming() || p.onClimbable() || p.isFallFlying())) return;
        var after = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(CHASED), m -> m.getTarget() == p);
        boolean chased = after.stream().anyMatch(m -> teaches(p, m));
        // Never below nothing: what a run in leaps cost less than this is no food.
        if (after.isEmpty() && p.isSprinting() && !p.isInWater() && Techniques.has(p, Talent.SECOND_WIND_RUN))
            p.getFoodData().setExhaustion((float) Math.max(0, p.getFoodData().getExhaustionLevel() - SPRINTED * blocks));
        Learning.teach(p, Skill.RUNNING, SkillRules.ran(blocks, chased), !chased);
    }

    /** A sidestep, brace or parry met a blow. */
    public static void evaded(ServerPlayer p, LivingEntity by, int experience) {
        if (!teaches(p, by)) return;
        Learning.teach(p, Skill.EVADING, experience, minecrafts(by));
        if (experience == SkillRules.PARRIED) dev.primordia.neoforge.weapon.GiantBones.did(p, dev.primordia.core.weapon.GiantBone.PARRY);
        if (experience == SkillRules.SIDESTEPPED) dev.primordia.neoforge.weapon.GiantBones.did(p, dev.primordia.core.weapon.GiantBone.SIDESTEP);
    }
}
