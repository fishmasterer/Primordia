package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.Personality;
import dev.primordia.core.claim.Relation;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.Bond;
import dev.primordia.core.companion.Nature;
import dev.primordia.core.companion.Order;
import dev.primordia.core.companion.PackPlaces.Place;
import dev.primordia.core.companion.Stalk;
import dev.primordia.core.companion.Stalk.Phase;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.progress.HerdGrazing;
import dev.primordia.neoforge.social.Belongs;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.wild.FoodChains;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One player's pack reading that player's stalk ({@link Stalk}). While its owner is low and faces something wild each of
 * them holds low, or takes its own place once it trusts them ({@link StalkGoal}); when the owner strikes, each goes in
 * as its nature has it ({@link Nature}). Nothing here is told to the player, and nothing adds damage. Not saved.
 */
public final class PackStalk {
    private static final int EVERY_TICKS = 5;
    /** Packmates this near their owner take part. */
    private static final double PACK = 40;
    /** One this near the prey, with it as its target, is in the fight. */
    private static final double IN_IT = 4;
    private static final double NOISE = 28;

    private static final ServerScoped<Map<UUID, PackStalk>> PLANS = ServerScoped.perPlayer(HashMap::new); // memory-only: a stalk in progress

    private final Stalk stalk = new Stalk();
    @Nullable private LivingEntity prey;
    /** Something else wild that the owner has turned to, and since when. */
    @Nullable private LivingEntity turnedTo;
    private int turned;
    /** The owner's ticks at their last blow, and those of whatever last hurt them or a packmate, when last looked at. */
    private int blow = -1;
    private long began;
    private List<CreatureEntity> pack = List.of();
    private final Set<CreatureEntity> in = new HashSet<>();

    public static void register() {
        WorldClock.everyPlayer(EVERY_TICKS, PackStalk::tick);
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> { if (!e.isCanceled()) won(e.getEntity()); });
        NeoForge.EVENT_BUS.addListener((ExplosionEvent.Detonate e) -> noise(e.getLevel(), e.getExplosion().center()));
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> { if (e.getEntity() instanceof LightningBolt b) noise(e.getLevel(), b.position()); });
    }

    private static void noise(Level level, Vec3 at) {
        if (level.isClientSide) return;
        for (CreatureEntity c : level.getEntitiesOfClass(CreatureEntity.class, net.minecraft.world.phys.AABB.ofSize(at, NOISE * 2, NOISE * 2, NOISE * 2), CreatureEntity::ownCompanion)) c.temper().hears(at);
    }

    /** {@code e} has fallen: whoever fought it beside their owner has won. */
    private static void won(LivingEntity e) {
        if (e.level().isClientSide || !(e instanceof Mob)) return;
        if (e instanceof CreatureEntity m && (m.isTame() || m.madeForBattle())) return;
        for (CreatureEntity c : e.level().getEntitiesOfClass(CreatureEntity.class, e.getBoundingBox().inflate(16),
                c -> c.ownCompanion() && !c.isDowned() && (c.getTarget() == e || c.getLastHurtMob() == e)))
            if (c.getOwner() instanceof ServerPlayer p && p.isAlive() && p.level() == c.level() && c.distanceTo(p) <= Temper.WITH_OWNER) c.temper().won(e);
    }

    // ---- asked by each companion ----------------------------------------------------------------------------

    @Nullable
    private static PackStalk of(CreatureEntity c) {
        UUID owner = c.getOwnerUUID();
        PackStalk s = owner == null || c.level().isClientSide ? null : PLANS.get().get(owner);
        return s != null && s.stalk.phase() != Phase.NONE && s.pack.contains(c) ? s : null;
    }

    /** Whether it holds low with its owner now, or waits its moment once they have struck. */
    static boolean reads(CreatureEntity c) {
        PackStalk s = of(c);
        return s != null && !s.in.contains(c);
    }

    /** Whether the owner's own blow doesn't send it in: it has its own moment, it is on its own target already, or it is a Healer and stays out. */
    static boolean waits(CreatureEntity c) {
        PackStalk s = of(c);
        return s != null && (!s.in.contains(c) || s.stalk.phase() == Phase.STRIKE
                && (c.getTarget() != null && c.getTarget().isAlive() || c.packFight().place() == Place.FAR && familiar(c)));
    }

    /** Whether a creature on the Hunt order leaves {@code monster} be, for the sake of the stalk. */
    static boolean leaves(CreatureEntity c, LivingEntity monster) {
        PackStalk s = of(c);
        if (s == null || s.stalk.phase() != Phase.HOLD) return false;
        LivingEntity after = monster instanceof Mob m ? m.getTarget() : null;
        return after == null || after != c.getOwner() && !(after instanceof CreatureEntity m && s.pack.contains(m));
    }

    @Nullable
    static LivingEntity prey(CreatureEntity c) {
        PackStalk s = of(c);
        return s == null ? null : s.prey;
    }

    static Phase phase(CreatureEntity c) {
        PackStalk s = of(c);
        return s == null ? Phase.NONE : s.stalk.phase();
    }

    /** Which of the pack it is, so that no two take one spot. */
    static int slot(CreatureEntity c) {
        PackStalk s = of(c);
        return s == null ? 0 : s.pack.indexOf(c);
    }

    /** A whistle order was given: it comes before a stalk. */
    public static void called(ServerPlayer p) {
        PackStalk s = PLANS.get().get(p.getUUID());
        if (s != null) s.stalk.called();
    }

    // ---- the owner ------------------------------------------------------------------------------------------

    /** Also called by tests, whose mock players don't tick. */
    public static void tick(ServerPlayer p) {
        PackStalk s = PLANS.get().get(p.getUUID());
        if (s == null) {
            if (!p.isCrouching()) return;
            PLANS.get().put(p.getUUID(), s = new PackStalk());
        } else if (s.stalk.phase() == Phase.NONE && !p.isCrouching()) {
            PLANS.get().remove(p.getUUID());
            return;
        }
        s.look(p);
    }

    private void look(ServerPlayer p) {
        Phase was = stalk.phase();
        boolean fit = p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.isFallFlying();
        LivingEntity faced = fit && was != Phase.STRIKE ? faced(p) : null;
        if (was == Phase.NONE) {
            if (faced != prey && faced != null) stalk.turnsTo(p.distanceTo(faced));
            prey = faced;
        } else if (was == Phase.HOLD && faced != null && faced != prey) {
            turned = faced == turnedTo ? turned + EVERY_TICKS : 0;
            turnedTo = faced;
            if (turned >= Stalk.BEGINS || !there(p, prey)) {
                prey = faced;
                stalk.turnsTo(p.distanceTo(faced));
            }
        } else turnedTo = null;

        // Their own blow: at what they stalk, or at another that stands by it.
        int at = p.getLastHurtMobTimestamp();
        LivingEntity hit = p.getLastHurtMob();
        boolean struck = was == Phase.HOLD && blow >= 0 && at != blow;
        blow = at;
        if (struck && hit != null && hit != prey && !hit.isAlliedTo(p)) prey = hit;

        Phase now = stalk.tick(new Stalk.Seen(p.isCrouching(), p.isSprinting(), prey != null && faced == prey && !busy(p),
                prey == null ? 0 : p.distanceTo(prey), fit && there(p, prey), struck, broken(p)), EVERY_TICKS);
        if (now == Phase.HOLD && was == Phase.NONE) {
            began = p.level().getGameTime();
            in.clear();
        }
        if (now == Phase.NONE) {
            if (was != Phase.NONE) {
                pack = List.of();
                prey = turnedTo = null;
            }
            return;
        }
        pack = pack(p, now);
        if (now == Phase.STRIKE) strike(p);
    }

    private static boolean there(ServerPlayer p, @Nullable LivingEntity e) { return e != null && e.isAlive() && !e.isRemoved() && e.level() == p.level(); }

    private List<CreatureEntity> pack(ServerPlayer p, Phase now) {
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(PACK), c -> c.isOwnedBy(p) && takesPart(c)
                && (now == Phase.STRIKE || c.getTarget() == null)).stream().sorted(Comparator.comparing(Entity::getUUID)).toList();
    }

    /** Not one told to stay, at its Nest, at work, hurt, carried or waiting at the edge of its element. */
    private static boolean takesPart(CreatureEntity c) {
        return c.travelsWithOwner() && c.order() != Order.STAY && !c.isOrderedToSit() && !c.isDowned() && c.holdAt() == null && !c.isPassenger() && !c.isVehicle()
                && !c.isLeashed() && !c.elements().waits() && !c.isBaby() && !c.packFight().fallingBack();
    }

    /** The wild thing nearest the middle of the owner's view that they can see, or null. */
    @Nullable
    private LivingEntity faced(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), look = p.getViewVector(1);
        LivingEntity best = null;
        double least = Math.cos(Math.toRadians(Stalk.FACING));
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(Stalk.RANGE), e -> e != p && wild(p, e))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            if (to.length() > Stalk.RANGE) continue;
            double on = to.normalize().dot(look) + (e == prey ? 0.03 : 0); // it stays with the one it has
            if (on <= least || !p.hasLineOfSight(e)) continue;
            least = on;
            best = e;
        }
        return best;
    }

    /** A wild creature, animal or monster, that is nobody's and not on the player's own land. */
    private static boolean wild(ServerPlayer p, LivingEntity e) {
        if (!e.isAlive() || e.isInvisible() || e.isAlliedTo(p)) return false;
        if (e instanceof CreatureEntity c) {
            if (Belongs.toSomebody(c) || c.isDowned() || HerdGrazing.blendsIn(p, c)) return false;
        } else if (!(e instanceof Animal || e instanceof WaterAnimal || e instanceof Enemy)) return false;
        if (e instanceof OwnableEntity o && o.getOwnerUUID() != null || e instanceof Mob m && m.isLeashed()) return false;
        return Claims.ownerAt(p.server, e.level().dimension(), e.blockPosition()).map(o -> Claims.relation(p.server, p.getUUID(), o) != Relation.MEMBER).orElse(true);
    }

    /** Mining, building, holding out food or winning somebody over. */
    private boolean busy(ServerPlayer p) {
        return p.swinging || p.getMainHandItem().has(DataComponents.FOOD) && (!(prey instanceof CreatureEntity c) || c.offersFood(p))
                || Social.wooed(p).isPresent();
    }

    /** Whether anything has turned on the owner or the pack since the stalk began. */
    private boolean broken(ServerPlayer p) {
        if (stalk.phase() != Phase.HOLD) return p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() < 40;
        long since = p.level().getGameTime() - began;
        if (attacked(p, since)) return true;
        for (CreatureEntity c : pack) if (attacked(c, since) || c.getTarget() != null) return true;
        return false;
    }

    private static boolean attacked(LivingEntity e, long since) {
        return e.getLastHurtByMob() != null && e.getLastHurtByMob().isAlive() && e.tickCount - e.getLastHurtByMobTimestamp() < since;
    }

    // ---- the strike -----------------------------------------------------------------------------------------

    private void strike(ServerPlayer p) {
        if (prey == null) return;
        int since = stalk.struckFor();
        boolean danger = p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() <= since;
        boolean another = false;
        int fighters = 0;
        for (CreatureEntity c : pack) {
            if (c.packFight().place() != Place.FAR) fighters++;
            another |= c.getTarget() == prey && c.distanceTo(prey) - (c.getBbWidth() + prey.getBbWidth()) / 2 < IN_IT;
        }
        for (CreatureEntity c : pack) {
            if (in.contains(c)) continue;
            if (c.getTarget() != null) { // in a fight of its own already
                in.add(c);
                continue;
            }
            Place place = c.packFight().place();
            if (place == Place.FAR && familiar(c)) {
                if (since >= Nature.LONGEST_WAIT) in.add(c); // up again, but it leaves the biting to the others
                continue;
            }
            boolean away = Stalk.looksAway(prey.yBodyRot, c.getX() - prey.getX(), c.getZ() - prey.getZ());
            var moment = new Nature.Moment(since, danger, away, another, fighters < 2);
            if (!Nature.goesIn(c.temper().temperament(), moment, c.temper().shyOf(prey))) continue;
            in.add(c);
            LivingEntity at = place == Place.FRONT ? leader(p) : prey;
            if (at.isAlive() && c.canAttack(at) && c.wantsToAttack(at, p)) {
                c.setTarget(at);
                if (place == Place.BEHIND && c.has(Abilities.GLIDE) && c.onGround() && c.getY() - at.getY() >= 2) c.dropOnto(at.position());
            }
        }
    }

    /** The herd's alpha once it has turned on the owner or the pack, for a Bruiser to take; else the prey. */
    private LivingEntity leader(ServerPlayer p) {
        if (!(prey instanceof CreatureEntity hit)) return prey;
        return p.serverLevel().getEntitiesOfClass(CreatureEntity.class, hit.getBoundingBox().inflate(16),
                a -> a.isAlive() && a.isAlpha() && !a.isTame() && FoodChains.sameHerd(hit, a) && a.getTarget() != null).stream().findFirst().map(a -> (LivingEntity) a).orElse(prey);
    }

    /** From this much trust on it takes its own place; before that it holds low by its owner. */
    static boolean familiar(CreatureEntity c) { return c.bond.tier().ordinal() >= Bond.Tier.FAMILIAR.ordinal(); }

    static double creep(CreatureEntity c) { return Nature.creep(c.temper().temperament()); }

    static boolean is(CreatureEntity c, Personality p) { return c.temper().temperament() == p; }

    // ---- tests ----------------------------------------------------------------------------------------------

    public static Phase phaseForTest(ServerPlayer p) {
        PackStalk s = PLANS.get().get(p.getUUID());
        return s == null ? Phase.NONE : s.stalk.phase();
    }
}
