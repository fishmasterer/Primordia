package dev.primordia.neoforge.wild.events;

import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Mights;
import dev.primordia.neoforge.progress.GeneticSampleItem;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Random;

/**
 * The Night Lurker (the decomp's night predator). During the lead-in only its eyes are seen, circling 16 to 20 blocks
 * out with a growl. Then a big hunter of the land's own style comes out of the dark for the nearest awake player or wild
 * herd. It keeps out of light 10 and brighter and away from fire, so a torch ring or a campfire holds it off, and it
 * leaves at dawn or after four minutes. Beaten, it pays an alpha's hunt and a fang to everyone who hurt it.
 */
final class NightLurkerScene implements Scene {
    static final ResourceLocation STRONGER = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "night_lurker");
    /** The part sample everyone who took part gets: a fang, to refine a bite part with. */
    static final String TROPHY = "primordia:mouth_fangs";

    /** How far out it comes from its player (tests bring it closer). */
    static int distance = EventCreatureRules.CIRCLE_MIN + 2;

    private BlockPos centre;
    private boolean atNight;
    /** {@link #distance} when it was prepared. */
    private int out;
    private double angle;
    @Nullable private CreatureEntity lurker;
    private long nextGrowl;
    private int backingOff;

    @Override
    public String prepare(ServerLevel level, ServerPlayer anchor, List<ServerPlayer> around) {
        centre = anchor.blockPosition();
        out = distance;
        angle = new Random(level.getSeed() ^ centre.asLong()).nextDouble() * Math.PI * 2;
        // It needs somewhere dark to come from.
        for (int i = 0; i < 8; i++, angle += Math.PI / 4)
            if (dark(level, ring(level, out))) return null;
        return "nowhere dark for it to come from";
    }

    private BlockPos ring(ServerLevel level, double r) {
        int x = centre.getX() + (int) Math.round(Math.cos(angle) * r), z = centre.getZ() + (int) Math.round(Math.sin(angle) * r);
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    static boolean dark(ServerLevel level, BlockPos p) {
        return level.isLoaded(p) && !heldOff(level, p);
    }

    /** Light 10 or more from blocks, or a fire close by: it won't go there. */
    static boolean heldOff(ServerLevel level, BlockPos p) {
        int light = level.getBrightness(LightLayer.BLOCK, p);
        if (light >= EventCreatureRules.LIGHT_LIMIT) return true;
        // One look round for fires and lamps. Light of 10 can only come from a lamp within five steps, so this also
        // catches a torch whose light the engine hasn't spread yet (just placed, or in a test).
        int r = EventCreatureRules.FIRE_RANGE;
        boolean fire = false;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-r, -2, -r), p.offset(r, 2, r))) {
            BlockState s = level.getBlockState(q);
            if (s.isAir()) continue;
            if (s.getBlock() instanceof BaseFireBlock || s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT)) fire = true;
            int glow = s.getLightEmission(level, q);
            if (glow > 0) light = Math.max(light, glow - q.distManhattan(p));
        }
        return EventCreatureRules.heldOff(light, fire);
    }

    @Override
    public void leadIn(WildEventDirector.Live live, int left) {
        ServerLevel level = live.level;
        angle += 0.02;
        double r = EventCreatureRules.CIRCLE_MIN + (EventCreatureRules.CIRCLE_MAX - EventCreatureRules.CIRCLE_MIN) * (0.5 + 0.5 * Math.sin(angle * 3));
        BlockPos at = ring(level, r);
        if (live.age() % 4 == 0) {
            // Two eyes in the dark, side by side across the line to the players.
            double sx = -Math.sin(angle) * 0.35, sz = Math.cos(angle) * 0.35;
            for (int s = -1; s <= 1; s += 2)
                level.sendParticles(ParticleTypes.GLOW, at.getX() + 0.5 + sx * s, at.getY() + 1.6, at.getZ() + 0.5 + sz * s, 1, 0, 0, 0, 0);
        }
        long now = level.getGameTime();
        if (now >= nextGrowl) {
            nextGrowl = now + 50 + level.getRandom().nextInt(30);
            level.playSound(null, at, SoundEvents.WOLF_GROWL, SoundSource.HOSTILE, 2.0f, 0.5f);
        }
    }

    @Override
    public boolean begin(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        BlockPos at = null;
        for (int i = 0; i < 8 && at == null; i++, angle += Math.PI / 4) {
            BlockPos p = ring(level, out);
            if (dark(level, p)) at = p;
        }
        if (at == null) return false;
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return false;
        c.setGenome(WildSpawns.designForEvent(level, at, "stalker", "night_lurker", false));
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, (float) Math.toDegrees(angle) + 90, 0);
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null);
        c.setCustomName(Component.translatableWithFallback("primordia.wild_events.night_lurker.name", "Night Lurker").withStyle(ChatFormatting.DARK_PURPLE));
        c.setPersistenceRequired();
        strengthen(c, live);
        live.own(c);
        level.addFreshEntity(c);
        lurker = c;
        atNight = TimeOfDay.of(level.getDayTime()) == TimeOfDay.NIGHT;
        level.playSound(null, at, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.0f, 0.6f);
        // Wild herds near it bolt.
        for (CreatureEntity h : level.getEntitiesOfClass(CreatureEntity.class, new AABB(at).inflate(24), x -> !x.isTame() && x != c))
            dev.primordia.neoforge.wild.FoodChains.spook(h, c);
        return true;
    }

    /** Raises {@code c}'s health and attack so its Might comes to {@code target} (never weaker than its body). */
    static void scaleTo(CreatureEntity c, double target, ResourceLocation id) {
        double k = EventCreatureRules.strengthFactor(target, c.might());
        for (var attr : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
            var inst = c.getAttribute(attr);
            if (inst != null && k > 1) inst.addPermanentModifier(new AttributeModifier(id, k - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
        c.setHealth(c.getMaxHealth());
    }

    /** As strong as the area asks: 1.3 times the median of the players it may hunt, and a third bigger. */
    private static void strengthen(CreatureEntity c, WildEventDirector.Live live) {
        List<Double> mights = new java.util.ArrayList<>();
        for (ServerPlayer p : live.audience())
            if (live.mayHunt(p)) mights.add(Mights.of(p));
        double target = EventCreatureRules.lurkerMight(mights, live.def.number("might_factor", EventCreatureRules.MIGHT_FACTOR));
        scaleTo(c, target, STRONGER);
        var scale = c.getAttribute(Attributes.SCALE);
        if (scale != null) scale.addPermanentModifier(new AttributeModifier(STRONGER, EventCreatureRules.LURKER_SCALE, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        c.setHealth(c.getMaxHealth());
    }

    @Override
    public boolean tick(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        CreatureEntity c = lurker;
        if (c == null || !c.isAlive() || c.isRemoved()) return false;
        // Dawn sends it off (sleeping through the night too).
        if (atNight && TimeOfDay.of(level.getDayTime()) != TimeOfDay.NIGHT) {
            leave(level, c);
            return false;
        }
        if (live.age() % 4 == 0) {
            double yaw = Math.toRadians(c.getYRot() + 90), h = c.getBbHeight() * 0.85, f = c.getBbWidth() * 0.55;
            double sx = -Math.sin(yaw) * 0.3, sz = Math.cos(yaw) * 0.3;
            for (int s = -1; s <= 1; s += 2)
                level.sendParticles(ParticleTypes.GLOW, c.getX() + Math.cos(yaw) * f + sx * s, c.getY() + h, c.getZ() + Math.sin(yaw) * f + sz * s, 1, 0, 0, 0, 0);
        }
        // Light keeps it off its prey at once; the rest of its thinking is twice a second.
        if (c.getTarget() != null && live.age() % 2 == 0 && heldOff(level, c.getTarget().blockPosition())) c.setTarget(null);
        if (c.getTarget() != null && !live.allows(c.getTarget())) c.setTarget(null);
        if (live.age() % 10 != 0) return true;
        // Never in claimed land it wasn't led into, and never where it is lit or by a fire.
        boolean claimed = dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), c.blockPosition()).isPresent();
        LivingEntity target = c.getTarget();
        if (target != null && (!target.isAlive() || target.distanceToSqr(c) > 48 * 48 || heldOff(level, target.blockPosition())
                || target instanceof ServerPlayer p && !live.mayHunt(p))) {
            c.setTarget(null);
            target = null;
        }
        if (heldOff(level, c.blockPosition()) || claimed && target == null) {
            c.setTarget(null);
            backAway(c, level);
            return ++backingOff < 60; // held off for ten seconds: it gives up and leaves
        }
        backingOff = Math.max(0, backingOff - 1);
        if (target == null) {
            target = pick(level, c, live);
            if (target != null) c.setTarget(target);
            else if (live.audience().isEmpty()) {
                leave(level, c);
                return false;
            }
        }
        if (target == null && level.getGameTime() >= nextGrowl) {
            nextGrowl = level.getGameTime() + 80;
            level.playSound(null, c.blockPosition(), SoundEvents.WOLF_GROWL, SoundSource.HOSTILE, 1.5f, 0.5f);
        }
        return true;
    }

    /** The nearest awake player or wild herd member it may go for: none who stand in light or by a fire. */
    @Nullable
    private static LivingEntity pick(ServerLevel level, CreatureEntity c, WildEventDirector.Live live) {
        LivingEntity best = null;
        double bestD = 40 * 40;
        for (ServerPlayer p : live.audience()) {
            if (!live.mayHunt(p) || !WildEventDirector.awake(p) || heldOff(level, p.blockPosition())) continue;
            double d = p.distanceToSqr(c);
            if (d < bestD) { best = p; bestD = d; }
        }
        for (CreatureEntity h : level.getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(32),
                x -> x != c && live.allows(x) && x.isAlive() && !x.isTame() && x.groupOwner().isEmpty() && !WildEventDirector.isEventCreature(x) && !x.isApex() && !x.isGiant())) {
            if (heldOff(level, h.blockPosition())) continue;
            double d = h.distanceToSqr(c);
            if (d < bestD) { best = h; bestD = d; }
        }
        return best;
    }

    private static void backAway(CreatureEntity c, ServerLevel level) {
        Vec3 from = c.position();
        Vec3 to = DefaultRandomPos.getPosAway(c, 12, 4, from.add(c.getLookAngle()));
        if (to != null && !heldOff(level, BlockPos.containing(to))) c.getNavigation().moveTo(to.x, to.y, to.z, 1.2);
    }

    private static void leave(ServerLevel level, CreatureEntity c) {
        level.sendParticles(ParticleTypes.LARGE_SMOKE, c.getX(), c.getY() + 1, c.getZ(), 30, 0.6, 0.8, 0.6, 0.02);
        level.playSound(null, c.blockPosition(), SoundEvents.WOLF_WHINE, SoundSource.HOSTILE, 1.5f, 0.5f);
        c.discard();
    }

    @Override
    public void end(WildEventDirector.Live live) {
        if (lurker != null && lurker.isAlive() && !lurker.isRemoved()) leave(live.level, lurker);
    }

    @Override
    public void died(WildEventDirector.Live live, Entity creature, DamageSource source) {
        ServerPlayer killer = WildEventDirector.playerBehind(source.getEntity());
        if (killer != null) live.takers.add(killer.getUUID());
        // Everyone who hurt it shares the hunt: no kill-stealing.
        for (ServerPlayer p : WildEventDirector.online(live.level.getServer(), live.takers)) {
            Progression.giveDna(p, EventCreatureRules.LURKER_DNA, "Night Lurker");
            var fang = GeneticSampleItem.of(TROPHY);
            if (!p.getInventory().add(fang)) p.drop(fang, false);
            Notify.news(p, Notify.Tone.NEWS, "wild_events.night_lurker.beaten");
        }
        live.finish();
    }
}
