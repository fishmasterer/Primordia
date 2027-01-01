package dev.primordia.neoforge.skill;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerHeavy;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What techniques do in the world (docs/skills.md, "Techniques"): who has them, and what those of Tail and horns do that are taught to a player's own
 * creatures. Those of Claws and jaws are in {@link ClawTechniques}. A technique changes what a move does and never how hard it hits. The numbers are in {@link TechniqueRules}, and what changes a
 * player's own Heavy move is in {@link PlayerHeavy}.
 */
public final class Techniques {
    private Techniques() {}

    private static final ResourceLocation PROP = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "prop"), FIRM_LINE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "firm_line");

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(Techniques::braced);
        bus.addListener((LivingKnockBackEvent e) -> { if (held(e.getEntity())) e.setCanceled(true); });
        bus.addListener(Techniques::landed);
        ClawTechniques.register();
        WorldClock.everyPlayer(20, Techniques::stand);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            give(p, FIRMED, FIRM_LINE, TechniqueRules.FIRM, List.of());
            give(p, PROPPED, PROP, TechniqueRules.PROPPED, List.of());
        });
    }

    // ---- who has them -----------------------------------------------------------------------------------------------

    /** Whether a player has learnt a technique that works for the body they are in now: one of a skill that is closed waits, and so does one for a body without its part. */
    public static boolean has(ServerPlayer p, Talent t) {
        return learnt(p, t) && SkillParts.has(t.skill, Forms.fight(p));
    }

    private static boolean learnt(ServerPlayer p, Talent t) {
        return Skills.of(p.server, p.getUUID()).talents().contains(t) && Learning.open(p, t.skill);
    }

    /** All the techniques a player has in the body they are in now. */
    public static Set<Talent> own(ServerPlayer p) {
        return Skills.of(p.server, p.getUUID()).talents().stream().filter(t -> t.technique() && has(p, t)).collect(Collectors.toSet());
    }

    /** Whether a player's own creatures were taught this: by the player, whatever body they are in, or by a hero who is with them, as in {@link PartySkills#gift}. */
    public static boolean taught(ServerPlayer p, Talent t) {
        return learnt(p, t) || Heroes.with(p).stream().anyMatch(h -> h.sheet().talents().contains(t));
    }

    /** A player's own creatures who are near enough to do what they were taught, the nearest first: pack, kin, heroes and troops. */
    public static List<CreatureEntity> theirs(ServerPlayer p) {
        if (!p.isAlive()) return List.of();
        return p.level().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(TechniqueRules.TAUGHT_NEAR), c -> c.isAlive() && near(p, c) && mine(p, c))
                .stream().sorted(Comparator.comparingDouble(p::distanceToSqr)).toList();
    }

    private static boolean near(ServerPlayer p, CreatureEntity c) { return p.distanceTo(c) <= TechniqueRules.TAUGHT_NEAR; }

    private static boolean mine(ServerPlayer p, LivingEntity e) { return BodySkills.player(e).filter(p.getUUID()::equals).isPresent(); }

    /** Those of them who can do a thing now: a few at most, on the ground and on their feet. */
    private static List<CreatureEntity> ready(ServerPlayer p, boolean free) {
        return theirs(p).stream().filter(c -> c.onGround() && !c.isDowned() && !(free && c.midMove())).limit(TechniqueRules.TAUGHT_MOST).toList();
    }

    /** The player near this creature whose own it is, if they or a hero with them taught it this. */
    @Nullable
    static ServerPlayer teacher(CreatureEntity c, Talent t) {
        ServerPlayer p = BodySkills.player(c).map(c.getServer().getPlayerList()::getPlayer).orElse(null);
        return p != null && p.isAlive() && p.level() == c.level() && near(p, c) && taught(p, t) ? p : null;
    }

    // ---- down -------------------------------------------------------------------------------------------------------

    static double size(LivingEntity e) { return TechniqueRules.size(e.getBbWidth(), e.getBbHeight()); }

    /** Whether somebody goes down or is held by whoever does it to them, only staggers, or stands: by how big they are against each other. */
    static TechniqueRules.Yields yields(double by, LivingEntity to) {
        return TechniqueRules.yields(by, size(to), to instanceof CreatureEntity c && c.staggers(), Stuns.boss(to));
    }

    /** Takes somebody off their feet, if they are no bigger than whoever does it; a big one's stagger bar fills a little instead. Returns whether they went down. */
    public static boolean trip(LivingEntity by, LivingEntity to) {
        if (!to.isAlive()) return false;
        CreatureEntity c = to instanceof CreatureEntity x ? x : null;
        switch (yields(size(by), to)) {
            case FALLS -> {
                if (c == null) to.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, TechniqueRules.TRIP_TICKS, 9), by);
                else if (c.isDowned()) return false;
                else if (c.isTame()) c.daze(TechniqueRules.TRIP_TICKS); // a tame one is never stunned (CombatState)
                else c.knockDown(TechniqueRules.TRIP_TICKS);
                if (by instanceof ServerPlayer p) ClawTechniques.down(p, to);
                return true;
            }
            case STAGGERS -> c.addStagger(c.staggerCapacity() * TechniqueRules.TRIP_STAGGER_SHARE);
            case STANDS -> {}
        }
        return false;
    }

    /** A creature's sweep or slam landed: it trips, if it was taught to or is a hero who knows how. */
    private static void landed(LivingDamageEvent.Post e) {
        if (e.getEntity().level().isClientSide || e.getNewDamage() <= 0 || !(e.getSource().getEntity() instanceof CreatureEntity c) || e.getSource().getDirectEntity() != c
                || Stuns.move(e.getSource()).filter(TechniqueRules.TRIPS::contains).isEmpty()) return;
        if (Heroes.knows(c, Talent.TRIP) || teacher(c, Talent.KIN_TRIP) != null) trip(c, e.getEntity());
    }

    // ---- bracing ----------------------------------------------------------------------------------------------------

    /** Called as a player begins to brace and as they stop: one who props themselves on their tail is hard to push meanwhile. */
    public static void props(ServerPlayer p, boolean braces) {
        firm(p, PROP, braces && has(p, Talent.PROP) ? TechniqueRules.PROPPED : 0);
    }

    /** Which creature took a blow together with its player, and when. */
    private static final ServerScoped<Map<UUID, Long>> HELD = ServerScoped.of(HashMap::new); // memory-only: a tick long

    private static void braced(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide || e.getSource().getEntity() == null || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        ServerPlayer p = teacher(c, Talent.BRACE_TOGETHER);
        if (p == null || !Evade.isBracing(p)) return;
        e.setAmount((float) (e.getAmount() * TechniqueRules.BRACED_TAKES));
        long now = c.level().getGameTime();
        HELD.get().values().removeIf(at -> at != now);
        HELD.get().put(c.getUUID(), now);
    }

    /** Whether the blow landing on it now is one it braces against together with its player: it isn't moved by it. */
    public static boolean held(Entity e) {
        return e instanceof CreatureEntity c && !c.level().isClientSide && HELD.get().getOrDefault(c.getUUID(), Long.MIN_VALUE) == c.level().getGameTime();
    }

    // ---- hard to push -----------------------------------------------------------------------------------------------

    /** Whose creatures stand firm now, and whose heroes prop themselves. */
    private static final ServerScoped<Map<UUID, Set<CreatureEntity>>> FIRMED = ServerScoped.perPlayer(HashMap::new), PROPPED = ServerScoped.perPlayer(HashMap::new); // memory-only: a second long

    /** Once a second. Also called by tests, which don't wait for it. */
    public static void stand(ServerPlayer p) {
        give(p, FIRMED, FIRM_LINE, TechniqueRules.FIRM, taught(p, Talent.FIRM_LINE) ? theirs(p) : List.of());
        boolean any = Heroes.owned(p.server, p.getUUID()).stream().anyMatch(h -> h.sheet().talents().contains(Talent.PROP));
        List<CreatureEntity> heroes = new ArrayList<>();
        if (any) p.serverLevel().getEntities(EntityTypeTest.forClass(CreatureEntity.class), c -> c.isAlive() && mine(p, c) && Heroes.knows(c, Talent.PROP), heroes);
        give(p, PROPPED, PROP, TechniqueRules.PROPPED, heroes); // they don't brace: they always stand so
    }

    /** These of a player's creatures are hard to push from now on, and those who were and aren't among them no longer. */
    private static void give(ServerPlayer p, ServerScoped<Map<UUID, Set<CreatureEntity>>> all, ResourceLocation id, double n, Collection<CreatureEntity> now) {
        Set<CreatureEntity> was = all.get().remove(p.getUUID());
        if (was != null) for (CreatureEntity c : was) if (!now.contains(c)) firm(c, id, 0);
        for (CreatureEntity c : now) firm(c, id, n);
        if (!now.isEmpty()) all.get().put(p.getUUID(), Set.copyOf(now));
    }

    private static void firm(LivingEntity e, ResourceLocation id, double n) {
        var a = e.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (a == null) return;
        if (n > 0) a.addOrUpdateTransientModifier(new AttributeModifier(id, n, AttributeModifier.Operation.ADD_VALUE));
        else a.removeModifier(id);
    }

    // ---- with the player's own moves --------------------------------------------------------------------------------

    /** Whom a creature of a player's may strike in what they do together: a foe of the player, none of their own, and nobody a pack creature may never fight. */
    static boolean foe(ServerPlayer p, CreatureEntity c, LivingEntity e) {
        return e != c && PlayerHeavy.foe(p, e) && !spares(e) && !mine(p, e) && c.canAttack(e);
    }

    /** Whether what is taught leaves this one alone: a player or anything of theirs, where creatures don't fight those. */
    static boolean spares(LivingEntity e) { return !PrimordiaConfig.creaturePvp() && BodySkills.player(e).isPresent(); }

    /** A creature's own blow with this move, {@code times} its attack. */
    private static boolean strikes(CreatureEntity c, LivingEntity e, Kind k, double times) {
        if (!(e instanceof Player)) e.invulnerableTime = 0; // blows from many sides all count. A player keeps the moment of safety they always have
        if (!e.hurt(Stuns.creatureBlow(c, k), (float) (c.getAttributeValue(Attributes.ATTACK_DAMAGE) * times))) return false;
        c.setLastHurtMob(e);
        return true;
    }

    /** Those who run beside a charge: the way they all run, for how long still, and whom each has met. */
    private static final class Wedge {
        final float yaw;
        final Map<CreatureEntity, Set<UUID>> met = new HashMap<>();
        int left = TechniqueRules.WEDGE_TICKS;

        Wedge(float yaw) { this.yaw = yaw; }
    }

    private static final ServerScoped<Map<UUID, Wedge>> WEDGES = ServerScoped.perPlayer(HashMap::new); // memory-only: half a second long

    /** A player's charge began, along {@code yaw}: theirs run with it. */
    public static void wedge(ServerPlayer p, float yaw) {
        if (!taught(p, Talent.WEDGE)) return;
        Wedge w = new Wedge(yaw);
        for (CreatureEntity c : ready(p, true)) w.met.put(c, new HashSet<>());
        if (!w.met.isEmpty()) WEDGES.get().put(p.getUUID(), w);
    }

    /** Once a tick, before the player's own move ({@link PlayerHeavy#tick}). */
    public static void tick(ServerPlayer p) {
        ClawTechniques.tick(p);
        Wedge w = WEDGES.get().get(p.getUUID());
        if (w == null) return;
        double yaw = Math.toRadians(w.yaw), vx = -Math.sin(yaw) * MoveRules.CHARGE_RUN_SPEED, vz = Math.cos(yaw) * MoveRules.CHARGE_RUN_SPEED;
        w.left--;
        w.met.entrySet().removeIf(r -> {
            CreatureEntity c = r.getKey();
            if (c.isRemoved() || !c.isAlive() || c.isDowned() || c.level() != p.level()) return true;
            boolean edge = c.ledgeAhead(vx, vz);
            if (!edge) {
                c.getNavigation().stop();
                c.setYRot(w.yaw);
                c.setYBodyRot(w.yaw);
                c.setYHeadRot(w.yaw);
                c.setDeltaMovement(vx, c.getDeltaMovement().y, vz);
                for (LivingEntity e : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(0.8), e -> foe(p, c, e))) {
                    if (!r.getValue().add(e.getUUID()) || !strikes(c, e, Kind.CHARGE, TechniqueRules.WEDGE_BLOW)) continue;
                    trip(c, e);
                    c.playSound(PrimordiaSounds.CHARGE_HIT.get(), 1.0f, 1.0f);
                }
            }
            if (edge || w.left <= 0) c.setDeltaMovement(c.getDeltaMovement().multiply(0.2, 1, 0.2));
            c.hurtMarked = true;
            return edge;
        });
        if (w.left <= 0 || w.met.isEmpty()) WEDGES.get().remove(p.getUUID());
    }

    /** The ring round a creature that stomps with its player. */
    private static final MoveRules.Shape STOMP = new MoveRules.Shape(MoveRules.Area.RING, 360, TechniqueRules.STOMP_REACH, TechniqueRules.STOMP_BLOW, 0, 0, false, false);

    /** A player's tail slam landed: theirs stomp where they stand. */
    public static void stomp(ServerPlayer p) {
        if (!taught(p, Talent.STOMP_WITH_ME)) return;
        for (CreatureEntity c : ready(p, false)) {
            double r = c.getBbWidth() / 2, far = r + STOMP.reach() + 1;
            for (LivingEntity e : c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(far, 2, far), e -> foe(p, c, e)))
                if (MoveRules.hits(STOMP, Kind.STOMP, c.getYRot(), e.getX() - c.getX(), e.getZ() - c.getZ(), e.getY() - c.getY(), r, e.getBbWidth() / 2, e.onGround())) strikes(c, e, Kind.STOMP, STOMP.damage());
            c.playSound(PrimordiaSounds.STOMP.get(), 1.0f, 0.8f);
            p.serverLevel().sendParticles(Motes.CHARGE.type(), c.getX(), c.getY(0.4), c.getZ(), 16, 1.2, 0, 1.2, 0);
        }
    }
}
