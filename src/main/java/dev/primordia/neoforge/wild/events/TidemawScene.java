package dev.primordia.neoforge.wild.events;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.core.wild.events.WildEvents;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Tidemaw (the decomp's sea monster), at the shore. Bubbles, a wake and a shadow first; then a huge swimmer lunges
 * from the water at whatever is nearest the edge, three times, each with a heavy telegraph, and sinks. It never leaves
 * the water, reaches five blocks inland, and takes a tenth of any hit while its head is under: a hazard and a sight,
 * not a fight to win. A lunge braced or dodged pays a little DNA, once a day.
 * <p>
 * Out at sea it does its Spore job: a Creature-stage player swimming 24 blocks or more from any shore over deep water
 * gets its shadow under them, then the lunge from below, and it follows them while they swim on.
 */
final class TidemawScene implements Scene {
    static final ResourceLocation BIGGER = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "tidemaw");
    /** Players already paid for a dodge today, by the world day. */
    private static final ServerScoped<Map<UUID, Long>> PAID = ServerScoped.of(HashMap::new); // memory-only: at worst a restart pays one more dodge

    private enum Phase { REST, TELL, STRIKE, OPEN }

    /** The open water it lies in, at the surface block. */
    private BlockPos rest;
    private int surface;
    @Nullable private CreatureEntity maw;
    private Phase phase = Phase.REST;
    private long phaseEnds;
    private int lunges, idle;
    @Nullable private BlockPos edge;
    @Nullable private Vec3 aim;
    /** Out at sea, after a swimmer, rather than at a shore. */
    private boolean deep;
    @Nullable private UUID swimmer;

    @Override
    public String prepare(ServerLevel level, ServerPlayer anchor, List<ServerPlayer> around) {
        if (offshore(level, anchor)) {
            BlockPos top = waterTop(level, anchor.blockPosition());
            if (top == null) return "no open water over the swimmer";
            deep = true;
            swimmer = anchor.getUUID();
            rest = top;
            surface = top.getY();
            return null;
        }
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        int r = EventCreatureRules.SHORE_RANGE;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            BlockPos top = surfaceAt(level, anchor.getBlockX() + dx, anchor.getBlockZ() + dz);
            if (top == null || depth(level, top) < 2) continue;
            double d = dx * dx + dz * dz;
            if (d < bestD) { bestD = d; best = top; }
        }
        if (best == null) return "no water close by";
        // Out from the shore into open water deep and wide enough for it.
        Vec3 out = Vec3.atCenterOf(best).subtract(anchor.position()).multiply(1, 0, 1);
        out = out.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : out.normalize();
        for (int step = 0; step <= 12; step++) {
            BlockPos p = surfaceAt(level, best.getX() + (int) Math.round(out.x * step), best.getZ() + (int) Math.round(out.z * step));
            if (p == null) continue;
            if (EventCreatureRules.deepEnough(depth(level, p), width(level, p))) {
                rest = p;
                surface = p.getY();
                return null;
            }
        }
        return "no deep water by the shore";
    }

    @Override
    public double chanceFactor(ServerLevel level, ServerPlayer anchor, dev.primordia.core.wild.events.WildEvent def) {
        return offshore(level, anchor) ? def.number("deep_factor", EventCreatureRules.DEEP_FACTOR) : 1;
    }

    /** Whether {@code p} swims out at sea: no shore within 24 blocks on sixteen bearings, and deep water under them. */
    static boolean offshore(ServerLevel level, ServerPlayer p) {
        if (p.isPassenger()) return false; // in a boat, not swimming
        BlockPos top = waterTop(level, p.blockPosition());
        if (top == null) return false;
        int nearest = -1;
        for (int i = 0; i < 16 && nearest < 0; i++) {
            double a = i * Math.PI / 8;
            for (int step = 2; step < EventCreatureRules.OFFSHORE; step += 2) {
                int x = p.getBlockX() + (int) Math.round(Math.cos(a) * step), z = p.getBlockZ() + (int) Math.round(Math.sin(a) * step);
                if (!level.isLoaded(new BlockPos(x, 0, z))) continue;
                if (surfaceAt(level, x, z) == null) { nearest = step; break; }
            }
        }
        return EventCreatureRules.offshore(nearest, depth(level, top));
    }

    /** For the game test: after {@code swimmer} out at sea, from the water over them, without the look for a shore. */
    void presetDeep(ServerLevel level, ServerPlayer swimmer, BlockPos top) {
        deep = true;
        this.swimmer = swimmer.getUUID();
        rest = top;
        surface = top.getY();
    }

    boolean deep() {
        return deep;
    }

    @Override
    public String warning() {
        return deep ? "warning_deep" : "warning";
    }

    /** For the game test: lie at {@code rest} without looking for deep water. */
    void preset(ServerLevel level, BlockPos rest) {
        this.rest = rest;
        this.surface = rest.getY();
    }

    /** The top water block of a column, if its top is water. */
    @Nullable
    static BlockPos surfaceAt(ServerLevel level, int x, int z) {
        if (!level.isLoaded(new BlockPos(x, 0, z))) return null;
        BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        return level.getFluidState(top).is(FluidTags.WATER) ? top : null;
    }

    /** The top water block of the water {@code at} is in (a swimmer's feet or head), or null when it isn't water. */
    @Nullable
    static BlockPos waterTop(ServerLevel level, BlockPos at) {
        BlockPos.MutableBlockPos p = at.mutable();
        if (!level.getFluidState(p).is(FluidTags.WATER)) p.move(0, -1, 0); // swimming at the top, feet just above
        if (!level.getFluidState(p).is(FluidTags.WATER)) return null;
        while (p.getY() < level.getMaxBuildHeight() && level.getFluidState(p.above()).is(FluidTags.WATER)) p.move(0, 1, 0);
        return p.immutable();
    }

    static int depth(ServerLevel level, BlockPos top) {
        int d = 0;
        BlockPos.MutableBlockPos p = top.mutable();
        while (d < 40 && level.getFluidState(p).is(FluidTags.WATER)) { d++; p.move(0, -1, 0); }
        return d;
    }

    /** The longer of the water's runs east-west and north-south through this surface block. */
    static int width(ServerLevel level, BlockPos top) {
        int best = 0;
        for (int[] axis : new int[][]{{1, 0}, {0, 1}}) {
            int run = 1;
            for (int sign = -1; sign <= 1; sign += 2)
                for (int i = 1; i < 40; i++) {
                    BlockPos p = top.offset(axis[0] * i * sign, 0, axis[1] * i * sign);
                    if (!level.isLoaded(p) || !level.getFluidState(p).is(FluidTags.WATER)) break;
                    run++;
                }
            best = Math.max(best, run);
        }
        return best;
    }

    @Override
    public void leadIn(WildEventDirector.Live live, int left) {
        ServerLevel level = live.level;
        if (live.level.getGameTime() % 3 != 0) return;
        if (deep) {
            // Its shadow, under the swimmer, keeping with them.
            ServerPlayer p = swimmer == null ? null : level.getServer().getPlayerList().getPlayer(swimmer);
            if (p == null || p.level() != level) return;
            level.sendParticles(ParticleTypes.SQUID_INK, p.getX(), p.getY() - 4, p.getZ(), 10, 2.0, 0.3, 2.0, 0.0);
            level.sendParticles(ParticleTypes.BUBBLE, p.getX(), p.getY() - 2, p.getZ(), 6, 1.5, 0.5, 1.5, 0.05);
            if (left % 40 == 0) level.playSound(null, p.blockPosition(), SoundEvents.GUARDIAN_AMBIENT, SoundSource.HOSTILE, 2.0f, 0.3f);
            return;
        }
        double t = left * 0.05;
        double x = rest.getX() + 0.5 + Math.cos(t) * 3, z = rest.getZ() + 0.5 + Math.sin(t) * 3;
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, surface - 1.5, z, 6, 0.8, 0.5, 0.8, 0.05);
        level.sendParticles(ParticleTypes.SPLASH, x, surface + 1.0, z, 8, 1.2, 0.05, 1.2, 0.1);
        level.sendParticles(ParticleTypes.SQUID_INK, x, surface - 2.0, z, 4, 1.5, 0.2, 1.5, 0.0);
        if (left % 40 == 0) level.playSound(null, rest, SoundEvents.GUARDIAN_AMBIENT, SoundSource.HOSTILE, 2.0f, 0.4f);
    }

    @Override
    public boolean begin(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return false;
        c.setGenome(WildSpawns.designForEvent(level, rest, "swimmer", "tidemaw", true));
        c.finalizeSpawn(level, level.getCurrentDifficultyAt(rest), MobSpawnType.EVENT, null);
        c.setCustomName(Component.translatableWithFallback("primordia.wild_events.tidemaw.name", "Tidemaw").withStyle(ChatFormatting.DARK_AQUA));
        c.setNoAi(true);
        c.setNoGravity(true);
        c.setPersistenceRequired();
        var scale = c.getAttribute(Attributes.SCALE);
        if (scale != null) scale.addPermanentModifier(new AttributeModifier(BIGGER, EventCreatureRules.TIDEMAW_SCALE, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        var kb = c.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.setBaseValue(1);
        c.refreshDimensions();
        c.setHealth(c.getMaxHealth());
        place(c, rest, under(c));
        live.own(c);
        level.addFreshEntity(c);
        maw = c;
        rest(level, 40);
        return true;
    }

    /** Its feet's height while it lies fully under. */
    private double under(CreatureEntity c) {
        int bottom = rest.getY() - depth((ServerLevel) c.level(), rest) + 1;
        return Math.max(bottom, surface - c.getBbHeight() - 1.0);
    }

    /** Its feet's height while its head is out. */
    private double up(CreatureEntity c) {
        return surface + 1 - c.getBbHeight() * 0.45;
    }

    private static void place(CreatureEntity c, BlockPos column, double y) {
        c.moveTo(column.getX() + 0.5, y, column.getZ() + 0.5, c.getYRot(), 0);
        c.setDeltaMovement(Vec3.ZERO);
    }

    private void rest(ServerLevel level, int ticks) {
        phase = Phase.REST;
        phaseEnds = level.getGameTime() + ticks;
    }

    @Override
    public boolean tick(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        CreatureEntity c = maw;
        if (c == null || !c.isAlive() || c.isRemoved()) return false;
        long now = level.getGameTime();
        // It never leaves the water: whatever pushed it, it is back in its own.
        if (!c.isInWater()) place(c, edge != null ? edge : rest, phase == Phase.REST ? under(c) : up(c));
        if (now < phaseEnds) {
            if (phase == Phase.TELL && now % 2 == 0 && edge != null) {
                level.sendParticles(ParticleTypes.SPLASH, edge.getX() + 0.5, surface + 1.1, edge.getZ() + 0.5, 12, 1.0, 0.1, 1.0, 0.2);
                level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, edge.getX() + 0.5, surface - 0.5, edge.getZ() + 0.5, 8, 0.6, 0.4, 0.6, 0.1);
            }
            if (phase == Phase.REST && edge == null) place(c, rest, under(c));
            return true;
        }
        switch (phase) {
            case REST -> {
                if (lunges >= EventCreatureRules.LUNGES) {
                    sink(level, c);
                    return false;
                }
                LivingEntity target = target(level, live);
                if (target == null) {
                    edge = null;
                    if (++idle > 30) { sink(level, c); return false; } // nobody comes near the edge for half a minute
                    rest(level, 20);
                    return true;
                }
                idle = 0;
                aim = target.position();
                Vec3 face = aim.subtract(Vec3.atCenterOf(edge));
                c.setYRot((float) Math.toDegrees(Math.atan2(-face.x, face.z)));
                c.yBodyRot = c.getYRot();
                place(c, edge, surface - c.getBbHeight() * 0.8);
                phase = Phase.TELL;
                int tell = MoveRules.Weight.HEAVY.tell(MoveRules.Tempo.WILD) * 2; // the rise out of the water is part of the warning
                phaseEnds = now + WildEvents.stretched(tell, WildEventDirector.relaxed());
                level.playSound(null, edge, SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE, 2.0f, 0.5f);
            }
            case TELL -> {
                place(c, edge, up(c));
                strike(level, live, c);
                lunges++;
                phase = Phase.STRIKE;
                phaseEnds = now + 6;
            }
            case STRIKE -> {
                phase = Phase.OPEN; // head out: it can be hurt in full for a moment
                phaseEnds = now + MoveRules.Weight.HEAVY.recovery;
            }
            case OPEN -> {
                level.sendParticles(ParticleTypes.SPLASH, c.getX(), surface + 1, c.getZ(), 30, 1.5, 0.2, 1.5, 0.3);
                level.playSound(null, c.blockPosition(), SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 2.0f, 0.5f);
                if (deep && edge != null) rest = edge; // out at sea it keeps with the swimmer
                edge = null;
                place(c, rest, under(c));
                rest(level, 50);
            }
        }
        return true;
    }

    /** The nearest player, pack creature or wild herd member within its reach of the water's edge, and that edge. */
    @Nullable
    private LivingEntity target(ServerLevel level, WildEventDirector.Live live) {
        if (deep) return swimmerTarget(level, live);
        List<LivingEntity> near = new ArrayList<>();
        for (ServerPlayer p : live.audience()) if (live.mayHunt(p)) near.add(p);
        near.addAll(level.getEntitiesOfClass(CreatureEntity.class, new AABB(rest).inflate(24),
                x -> x != maw && live.allows(x) && x.isAlive() && !WildEventDirector.isEventCreature(x) && !x.isApex() && !x.isGiant()
                        && (!x.isTame() || x.getOwner() instanceof ServerPlayer o && o.distanceToSqr(x) < 32 * 32)));
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : near) {
            if (e.distanceToSqr(Vec3.atCenterOf(rest)) > 24 * 24) continue;
            BlockPos w = edgeFor(level, e);
            if (w == null) continue;
            double d = e.distanceToSqr(Vec3.atCenterOf(rest));
            if (d < bestD) { bestD = d; best = e; edge = w; }
        }
        return best;
    }

    /** Out at sea: the nearest player it may hunt who swims within 32 blocks, and the water right over them. */
    @Nullable
    private LivingEntity swimmerTarget(ServerLevel level, WildEventDirector.Live live) {
        LivingEntity best = null;
        double bestD = 32 * 32;
        for (ServerPlayer p : live.audience()) {
            if (!live.mayHunt(p) || p.isPassenger()) continue;
            double d = p.distanceToSqr(Vec3.atCenterOf(rest));
            if (d > bestD) continue;
            BlockPos top = waterTop(level, p.blockPosition());
            if (top == null || top.getY() != surface || depth(level, top) < 3) continue;
            bestD = d;
            best = p;
            edge = top;
        }
        return best;
    }

    /** The nearest water it can rise from, deep enough to hold it, within its reach of {@code e}. */
    @Nullable
    private BlockPos edgeFor(ServerLevel level, LivingEntity e) {
        int r = (int) Math.ceil(EventCreatureRules.REACH);
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            BlockPos top = surfaceAt(level, e.getBlockX() + dx, e.getBlockZ() + dz);
            if (top == null || top.getY() != surface || depth(level, top) < 3) continue;
            double inland = Math.sqrt(dx * dx + dz * dz);
            if (!EventCreatureRules.inReach(inland) || inland >= bestD) continue;
            bestD = inland;
            best = top;
        }
        return best;
    }

    /** The lunge: everything in a five-block reach from the edge towards where it aimed. */
    private void strike(ServerLevel level, WildEventDirector.Live live, CreatureEntity c) {
        Vec3 from = Vec3.atCenterOf(edge).with(net.minecraft.core.Direction.Axis.Y, surface + 1);
        Vec3 dir = aim.subtract(from).multiply(1, 0, 1);
        dir = dir.lengthSqr() < 1e-4 ? Vec3.ZERO : dir.normalize();
        level.sendParticles(ParticleTypes.SPLASH, from.x, from.y, from.z, 60, 1.5, 0.5, 1.5, 0.4);
        level.playSound(null, edge, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.0f, 0.4f);
        double reach = EventCreatureRules.REACH + 0.5;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, from).inflate(reach, 3, reach), x -> x != c && x.isAlive())) {
            Vec3 to = e.position().subtract(from).multiply(1, 0, 1);
            double along = to.dot(dir), across = to.subtract(dir.scale(along)).length();
            boolean inLine = to.length() <= 2 || along >= 0 && along <= reach && across <= 2;
            if (!inLine || WildEventDirector.isEventCreature(e) || !live.allows(e) || !WildEventDirector.mayHurt(e)) continue;
            if (e instanceof ServerPlayer p) {
                if (!live.mayHunt(p)) continue;
                boolean dodged = Evade.isDodging(p), braced = !dodged && Evade.isBracing(p);
                if (dodged || braced) {
                    live.takers.add(p.getUUID());
                    pay(p);
                    if (dodged) continue;
                    p.hurt(level.damageSources().mobAttack(c), EventCreatureRules.LUNGE_DAMAGE * 0.25f);
                    continue;
                }
            } else if (e instanceof CreatureEntity cr && cr.isApex()) continue;
            e.hurt(level.damageSources().mobAttack(c), EventCreatureRules.LUNGE_DAMAGE);
            if (dir != Vec3.ZERO) e.push(dir.x * 0.6, 0.3, dir.z * 0.6);
        }
    }

    /** A dodged or braced lunge pays a little DNA, the first time each day. */
    private static void pay(ServerPlayer p) {
        long day = WorldClock.day(p.server);
        Long last = PAID.get().put(p.getUUID(), day);
        if (last != null && last == day) return;
        Progression.giveDna(p, EventCreatureRules.DODGE_DNA, "the Tidemaw's lunge");
    }

    private void sink(ServerLevel level, CreatureEntity c) {
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, c.getX(), surface - 1, c.getZ(), 60, 1.5, 1.0, 1.5, 0.2);
        level.playSound(null, c.blockPosition(), SoundEvents.GUARDIAN_DEATH, SoundSource.HOSTILE, 1.5f, 0.3f);
        c.discard();
    }

    @Override
    public void end(WildEventDirector.Live live) {
        if (maw != null && maw.isAlive() && !maw.isRemoved()) sink(live.level, maw);
        for (ServerPlayer p : live.audience()) Notify.bar(p, Notify.Tone.NOTE, "wild_events.tidemaw.gone");
    }

    @Override
    public void hurt(WildEventDirector.Live live, Entity creature, LivingIncomingDamageEvent e) {
        // From the shore it can't be beaten: a tenth of any hit while its head is under.
        e.setAmount(EventCreatureRules.takes(creature.isEyeInFluid(FluidTags.WATER), e.getAmount()));
    }

    /** Whether the Tidemaw of this live event is in water: for the game test. */
    boolean inWater() {
        return maw != null && maw.isInWater();
    }

    @Nullable
    CreatureEntity maw() {
        return maw;
    }
}
