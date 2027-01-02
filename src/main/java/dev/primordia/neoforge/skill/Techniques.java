package dev.primordia.neoforge.skill;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.field.FieldLessons;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.tribe.Party;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerHeavy;
import dev.primordia.neoforge.form.PlayerShots;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What techniques do in the world (docs/skills.md, "Techniques"): who has them, and what those of Tail and horns do that are taught to a player's own
 * creatures. Those of the other skills of the body are in {@link ClawTechniques}, {@link ShotTechniques}, {@link RunTechniques} and {@link EvadeTechniques}. A technique changes what a move does and never how hard it hits. The numbers are in {@link TechniqueRules}, and what changes a
 * player's own Heavy move is in {@link PlayerHeavy}.
 */
public final class Techniques {
    private Techniques() {}

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(Techniques::braced);
        bus.addListener((LivingKnockBackEvent e) -> { if (held(e.getEntity())) e.setCanceled(true); });
        bus.addListener(Techniques::landed);
        ClawTechniques.register();
        ShotTechniques.register();
        RunTechniques.register();
        EvadeTechniques.register();
        WorldClock.everyPlayer(20, Techniques::stand);
        WorldClock.everyPlayer(10, Techniques::watch);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            PROP.to(p, List.of());
            FIRM_LINE.to(p, List.of());
            RunTechniques.left(p);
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

    private static boolean mine(ServerPlayer p, LivingEntity e) { return owner(e).filter(p.getUUID()::equals).isPresent(); }

    /** Whose somebody is. A troop on a battlefield is its side's, and only here it is also the player's who leads it. */
    private static Optional<UUID> owner(LivingEntity e) { return BodySkills.player(e).or(() -> FieldLessons.leader(e)); }

    /** What a troop on a battlefield does with its blows and shots: what it was taught, and as a hero what it knows itself. */
    public static Set<Talent> onField(CreatureEntity c) {
        Set<Talent> out = EnumSet.noneOf(Talent.class);
        for (Talent t : ON_FIELD) if (teacher(c, t) != null) out.add(t);
        if (Heroes.knows(c, Talent.TRIP)) out.add(Talent.KIN_TRIP);
        if (Heroes.knows(c, Talent.HOLD_ON)) out.add(Talent.HOLD_ON);
        return out;
    }

    private static final Set<Talent> ON_FIELD = EnumSet.of(Talent.KIN_TRIP, Talent.KIN_HOLD, Talent.TWO_PIN, Talent.PIN_DOWN);

    /** The share of a shove on a battlefield that one stands up to. */
    public static double stands(LivingEntity e) {
        var a = e.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        return a == null ? 0 : Math.min(1, java.util.stream.Stream.of(PROP, FIRM_LINE).map(l -> a.getModifier(l.id)).filter(java.util.Objects::nonNull).mapToDouble(AttributeModifier::amount).sum());
    }

    /** Those of them who can do a thing now: a few at most, on the ground and on their feet. */
    static List<CreatureEntity> ready(ServerPlayer p, boolean free) {
        return theirs(p).stream().filter(c -> c.onGround() && !c.isDowned() && !(free && c.midMove())).limit(TechniqueRules.TAUGHT_MOST).toList();
    }

    /** The player near this creature whose own it is, if they or a hero with them taught it this. */
    @Nullable
    static ServerPlayer teacher(CreatureEntity c, Talent t) {
        ServerPlayer p = owner(c).map(c.getServer().getPlayerList()::getPlayer).orElse(null);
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
                else if (FieldLessons.fights(c)) {
                    if (!FieldLessons.trips(c, TechniqueRules.TRIP_TICKS)) return false;
                }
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
        PROP.set(p, braces && has(p, Talent.PROP));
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

    // ---- what they are lent -----------------------------------------------------------------------------------------

    /** Something a player's creatures have while they are near and were taught to, on one attribute; never saved. */
    static final class Lent {
        final ResourceLocation id;
        final Holder<Attribute> what;
        final AttributeModifier.Operation how;
        final double n;
        /** Who of each player's has it now. */
        private final ServerScoped<Map<UUID, Set<CreatureEntity>>> on = ServerScoped.perPlayer(HashMap::new); // memory-only: a second long

        Lent(String id, Holder<Attribute> what, AttributeModifier.Operation how, double n) {
            this.id = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, id);
            this.what = what;
            this.how = how;
            this.n = n;
        }

        /** These of a player's creatures have it from now on, and those who did and aren't among them no longer. */
        void to(ServerPlayer p, Collection<CreatureEntity> now) {
            Set<CreatureEntity> was = on.get().remove(p.getUUID());
            if (was != null) for (CreatureEntity c : was) if (!now.contains(c)) set(c, false);
            for (CreatureEntity c : now) set(c, true);
            if (!now.isEmpty()) on.get().put(p.getUUID(), Set.copyOf(now));
        }

        void set(LivingEntity e, boolean has) {
            var a = e.getAttribute(what);
            if (a == null) return;
            if (has) a.addOrUpdateTransientModifier(new AttributeModifier(id, n, how));
            else a.removeModifier(id);
        }
    }

    private static final Lent PROP = new Lent("prop", Attributes.KNOCKBACK_RESISTANCE, AttributeModifier.Operation.ADD_VALUE, TechniqueRules.PROPPED),
            FIRM_LINE = new Lent("firm_line", Attributes.KNOCKBACK_RESISTANCE, AttributeModifier.Operation.ADD_VALUE, TechniqueRules.FIRM);

    /** Once a second. Also called by tests, which don't wait for it. */
    public static void stand(ServerPlayer p) {
        FIRM_LINE.to(p, taught(p, Talent.FIRM_LINE) ? theirs(p) : List.of());
        boolean any = Heroes.owned(p.server, p.getUUID()).stream().anyMatch(h -> h.sheet().talents().contains(Talent.PROP));
        List<CreatureEntity> heroes = new ArrayList<>();
        if (any) p.serverLevel().getEntities(EntityTypeTest.forClass(CreatureEntity.class), c -> c.isAlive() && mine(p, c) && Heroes.knows(c, Talent.PROP), heroes);
        PROP.to(p, heroes); // they don't brace: they always stand so
    }

    // ---- drawing off ------------------------------------------------------------------------------------------------

    /** Twice a second: what theirs do for a player who aims, is winded or lies downed, and as they run. Also called by tests, which don't wait for it. */
    public static void watch(ServerPlayer p) {
        boolean downed = Forms.isDowned(p) && taught(p, Talent.STAND_OVER_ME);
        if (downed || PlayerShots.readies(p) && taught(p, Talent.COVER_ME) || Evade.isWinded(p) && taught(p, Talent.BACK_ME_UP)) drawOff(p);
        if (downed) comeTo(p);
        RunTechniques.near(p);
    }

    /** The foes near a player that are after them or, if {@code any}, after one of theirs: no bosses. */
    private static List<Mob> after(ServerPlayer p, boolean any) {
        return p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(TechniqueRules.TAUGHT_NEAR), m -> m.isAlive() && p.distanceTo(m) <= TechniqueRules.TAUGHT_NEAR
                && !Stuns.boss(m) && !m.getType().is(Tags.EntityTypes.BOSSES) && m.getTarget() != null && (m.getTarget() == p || any && mine(p, m.getTarget())));
    }

    /** Each foe that is after a player goes for the nearest of theirs that may fight it instead, for a while, and that one for the foe. */
    private static void drawOff(ServerPlayer p) {
        if (FieldLessons.fights(p)) {
            FieldLessons.drawsOff(p);
            return;
        }
        List<Mob> foes = after(p, false);
        if (foes.isEmpty()) return;
        List<CreatureEntity> own = theirs(p);
        for (Mob m : foes) own.stream().filter(c -> ClawTechniques.goes(p, c, m)).min(Comparator.comparingDouble(m::distanceToSqr)).ifPresent(c -> {
            if (!(c.getTarget() instanceof Mob on && on.isAlive() && on.getTarget() == c)) c.setTarget(m); // one at a time
            c.drawAttention(m, TechniqueRules.DRAWN_OFF_TICKS);
        });
    }

    /** Theirs who are on nobody come to a player who lies downed: for the nearest foe that is after any of them, and else to their side. */
    private static void comeTo(ServerPlayer p) {
        List<Mob> foes = after(p, true);
        for (CreatureEntity c : theirs(p)) {
            if (!follows(p, c)) continue;
            foes.stream().filter(m -> ClawTechniques.goes(p, c, m)).min(Comparator.comparingDouble(c::distanceToSqr)).ifPresentOrElse(c::setTarget, () -> {
                if (!c.midMove() && c.distanceTo(p) > 2) c.getNavigation().moveTo(p, 1.2);
            });
        }
    }

    /** Whether one of a player's goes along with them now: on its feet, on nobody, and not told to stay. */
    static boolean follows(ServerPlayer p, CreatureEntity c) {
        return !c.isDowned() && !c.isPassenger() && !c.isOrderedToSit() && !c.isBattling() && (c.getTarget() == null || !c.getTarget().isAlive())
                && (c.groupOwner().isPresent() || c.standsFor().isPresent() ? Party.leader(c) == p : c.travelsWithOwner());
    }

    // ---- with the player's own moves --------------------------------------------------------------------------------

    /** Whom a creature of a player's may strike in what they do together: a foe of the player, none of their own, and nobody a pack creature may never fight. */
    static boolean foe(ServerPlayer p, CreatureEntity c, LivingEntity e) {
        if (Fields.foes(c, e).filter(foes -> !foes).isPresent()) return false; // on their own side of a battle
        return e != c && PlayerHeavy.foe(p, e) && !spares(e) && !mine(p, e) && c.canAttack(e);
    }

    /** Whether what is taught leaves this one alone: a player or anything of theirs, where creatures don't fight those. */
    static boolean spares(LivingEntity e) {
        return !PrimordiaConfig.creaturePvp() && BodySkills.player(e).isPresent() && (e instanceof Player || !FieldLessons.fights(e)); // in a battle the sides say who fights whom
    }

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
        RunTechniques.tick(p);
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
