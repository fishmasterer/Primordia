package dev.primordia.neoforge.civ.war;

import dev.primordia.core.battle.Breed;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.WallCross;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.civ.rival.CityPeople;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Wings;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Fliers over a besieged city's wall and diggers under it, in one assault, and what the city does about them: {@link WallCross} has the rules,
 * docs/sieges.md, "Over the wall and under it" the why. A player's own wings meet the same answer.
 */
public final class Crossers {
    /** How high over what is below they fly, how near their place they come down, and the most they rise or sink in a tick. */
    private static final double HIGH = 5, DOWN = 6, CLIMB = 0.4;
    /** From how far outside the wall one starts, and ticks before one who couldn't, or was brought down, tries again. */
    private static final int FROM = 34, AGAIN = 20 * SiegeRules.SECOND;
    /** How far a guard comes to the one who comes up before it, or flies up to one in the air, and how far down in the earth they look for rock. */
    private static final double MEETS = 12, DEEP = 2;
    /** Ticks a net holds. */
    static final int NETTED = 4 * SiegeRules.SECOND;

    /** What a leader is told once in an assault. */
    private enum Word { OVER, UNDER, RAIN, ROCK, NETS, ROOFS, FLIERS }

    /** One on its way. */
    static final class Cross {
        final WallCross.How how;
        final Vec3 to;
        final SiegeRules.Gate side;
        int ready;
        boolean moves, top;

        private Cross(WallCross.How how, Vec3 to, SiegeRules.Gate side) {
            this.how = how;
            this.to = to;
            this.side = side;
            ready = WallCross.ready(how);
        }

        boolean under() {
            return how == WallCross.How.UNDER && moves;
        }

        boolean aloft() {
            return how == WallCross.How.OVER && moves && !top;
        }
    }

    @Nullable
    private UUID city;
    private final Map<UUID, Cross> going = new HashMap<>();
    private final Map<UUID, Long> rests = new HashMap<>(), nets = new HashMap<>();
    private final Set<Word> told = EnumSet.noneOf(Word.class);
    /** Cities whose people a game test chose. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, WayOfLife>> TESTS = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: game tests

    public static void forTestsPeople(UUID city, WayOfLife way) {
        TESTS.get().put(city, way);
    }

    /** The way of life a game test chose for a city, for one awake by day. */
    static Optional<Breed> tested(UUID city) {
        return Optional.ofNullable(TESTS.get().get(city)).map(w -> new Breed(w, Niche.Rhythm.DIURNAL, false, false, false));
    }

    /** How a stack's troops cross, or null. */
    @Nullable
    static WallCross.How how(Squad stack) {
        return stack.troop().map(t -> WallCross.How.of(t.role())).orElse(null);
    }

    boolean has(CreatureEntity c) {
        return going.containsKey(c.getUUID());
    }

    /** Whether nobody can see or strike it. */
    boolean under(UUID id) {
        return going.get(id) instanceof Cross x && x.under();
    }

    boolean aloft(UUID id) {
        return going.get(id) instanceof Cross x && x.aloft();
    }

    @Nullable
    private static WayOfLife way(ServerLevel level, @Nullable UUID city) {
        if (city == null) return null;
        if (TESTS.get().containsKey(city)) return TESTS.get().get(city);
        RivalCity c = RivalCityData.get(level.getServer()).get(city).orElse(null);
        return c == null ? null : CityPeople.of(level.getServer(), c).map(p -> p.way()).orElse(null);
    }

    // ---- setting out -----------------------------------------------------------------------------------------------

    /** One sets out over the wall or under it, if sky and earth let it. */
    boolean start(ServerLevel level, Sieges.Siege s, Sieges.Geo g, CreatureEntity c, WallCross.How how, List<LivingEntity> attackers) {
        city = s.city;
        long now = level.getGameTime();
        double out = g.out(c.getX() - g.x() - 0.5, c.getZ() - g.z() - 0.5);
        if (now < rests.getOrDefault(c.getUUID(), 0L) || out > FROM || !c.onGround() || c.isPassenger()) return false;
        boolean over = how == WallCross.How.OVER;
        SiegeRules.Gate side = Ways.nearest(g, c.position());
        int i = Math.floorMod(c.getId(), 7) - 3;
        boolean roofs = over && WallCross.answer(way(level, s.city)) == WallCross.Answer.ROOFS;
        // On to the wall itself, beside the gatehouse, where the streets have roofs; else down behind the gate.
        int in = roofs ? 0 : over ? -6 - Math.floorMod(c.getId(), 3) * 2 : -5;
        double along = roofs ? i * 1.5 + (i < 0 ? -6 : 6) : i * 1.5;
        Vec3 to = Vec3.atBottomCenterOf(CityGuards.ground(level, g.face(side, in).add(side.dx == 0 ? along : 0, 0, side.dz == 0 ? along : 0)));
        Word no = over && level.isRainingAt(BlockPos.containing(c.position().add(0, c.getBbHeight() + 1, 0))) ? Word.RAIN : !over && !earth(level, c.position(), to, g.y()) ? Word.ROCK : null;
        if (no != null) {
            rests.put(c.getUUID(), now + AGAIN);
            tell(level, s, no, attackers);
            return false;
        }
        going.put(c.getUUID(), new Cross(how, to, side));
        tell(level, s, over ? Word.OVER : Word.UNDER, attackers);
        return true;
    }

    /** Whether there is earth all the way, a little under the lower of the ground there and the city's. */
    private static boolean earth(ServerLevel level, Vec3 from, Vec3 to, int floor) {
        double d = Sieges.flat(from, to);
        return WallCross.dug(d, at -> {
            Vec3 p = from.lerp(to, d < 1e-6 ? 0 : at / d);
            BlockPos b = CityGuards.ground(level, p);
            return level.getBlockState(b.atY(Math.min(b.getY() - 1, floor) - (int) DEEP)).is(BlockTags.MINEABLE_WITH_SHOVEL);
        });
    }

    // ---- on the way ------------------------------------------------------------------------------------------------

    /** One tick of one who crosses. */
    void move(ServerLevel level, Sieges.Night n, CreatureEntity c) {
        Cross x = going.get(c.getUUID());
        if (x == null) return;
        c.getNavigation().stop();
        c.fallDistance = 0;
        if (x.top) {
            onTop(level, n, c, x);
            return;
        }
        c.setTarget(null);
        c.setDeltaMovement(Vec3.ZERO);
        boolean over = x.how == WallCross.How.OVER;
        if (x.ready-- > 0) {
            if (!over && x.ready % 4 == 0) dust(level, c, 6);
            return;
        }
        if (!x.moves) {
            x.moves = true;
            c.setNoGravity(true);
            c.noPhysics = true;
            if (over) {
                c.setGliding(true);
                level.playSound(null, c.getX(), c.getY(), c.getZ(), PrimordiaSounds.WING_BEAT.get(), SoundSource.NEUTRAL, 1, 0.9f + 0.2f * level.random.nextFloat());
            } else {
                c.setInvisible(true);
                for (CreatureEntity f : CityGuards.standing(level, n)) if (f.getTarget() == c) f.setTarget(null);
                dust(level, c, 20);
            }
        }
        double dx = x.to.x - c.getX(), dz = x.to.z - c.getZ(), d = Math.hypot(dx, dz), step = Math.min(d, WallCross.pace(x.how));
        double nx = d < 1e-6 ? c.getX() : c.getX() + dx / d * step, nz = d < 1e-6 ? c.getZ() : c.getZ() + dz / d * step, y = c.getY();
        if (over) {
            double want = x.to.y;
            if (d > DOWN) for (int ahead = 0; ahead <= 9; ahead += 3) want = Math.max(want, CityGuards.ground(level, new Vec3(nx + dx / d * ahead, 0, nz + dz / d * ahead)).getY() + HIGH);
            y += Math.max(-CLIMB, Math.min(CLIMB, want - y));
            // It doesn't go through a wall it hasn't got over yet.
            if (d > DOWN && y < CityGuards.ground(level, new Vec3(nx, 0, nz)).getY() + 1) {
                nx = c.getX();
                nz = c.getZ();
            }
        } else {
            y = Math.min(CityGuards.ground(level, new Vec3(nx, 0, nz)).getY(), Math.max(c.getY(), x.to.y)); // what shows over the ground is only its dust
            if (level.getGameTime() % 4 == Math.floorMod(c.getId(), 4)) dust(level, c, 4);
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        c.setYRot(yaw);
        c.yBodyRot = c.yHeadRot = yaw;
        c.setPos(nx, y, nz);
        if (d - step > 0.3 || over && Math.abs(y - x.to.y) > 0.5) return;
        c.setPos(x.to.x, x.to.y, x.to.z);
        x.top = over && WallCross.answer(way(level, city)) == WallCross.Answer.ROOFS;
        body(c, x);
        if (x.top) return;
        going.remove(c.getUUID());
        if (!over && WallCross.feels(way(level, city))) for (CreatureEntity f : CityGuards.standing(level, n)) if (f.distanceTo(c) <= MEETS) f.setTarget(c);
    }

    /** One on a wall whose streets have roofs: it fights the guards there, and climbs down inside once there are none by it. */
    private void onTop(ServerLevel level, Sieges.Night n, CreatureEntity c, Cross x) {
        CreatureEntity guard = CityGuards.onWall(level, n, c.position(), 6).orElse(null);
        if (guard != null) {
            c.setTarget(guard);
            return;
        }
        Vec3 in = Vec3.atBottomCenterOf(CityGuards.ground(level, x.to.add(-x.side.dx * Ways.INSIDE, 0, -x.side.dz * Ways.INSIDE)));
        c.teleportTo(in.x, in.y, in.z);
        going.remove(c.getUUID());
    }

    /** It is a body like any other again. */
    private void body(CreatureEntity c, Cross x) {
        if (!x.moves) return;
        c.setNoGravity(false);
        c.noPhysics = false;
        c.setGliding(false);
        if (x.how == WallCross.How.OVER) return;
        c.setInvisible(false);
        if (!(c.level() instanceof ServerLevel level)) return;
        dust(level, c, 24);
        level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.NEUTRAL, 1.2f, 0.7f);
    }

    /** One crosses no longer: it fell, or was brought down. */
    void leaves(CreatureEntity c) {
        Cross x = going.remove(c.getUUID());
        if (x != null && !x.top) body(c, x);
    }

    private static void dust(ServerLevel level, CreatureEntity c, int much) {
        BlockPos b = CityGuards.ground(level, c.position());
        BlockState on = level.getBlockState(b.below());
        if (!on.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, on), c.getX(), b.getY() + 0.1, c.getZ(), much, c.getBbWidth() * 0.4, 0.1, c.getBbWidth() * 0.4, 0.1);
    }

    // ---- what the city does ----------------------------------------------------------------------------------------

    /** One second of the city's answer to whoever is in the air over it, the players among them. */
    void answer(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers) {
        if (!g.walled()) return;
        List<LivingEntity> up = attackers.stream().filter(a -> aloft(a.getUUID()) || a instanceof ServerPlayer p && Wings.isGliding(p) && !p.gameMode.isCreative()).toList();
        if (up.isEmpty()) return;
        long now = level.getGameTime();
        WallCross.Answer answer = WallCross.answer(way(level, s.city));
        boolean dark = SiegeActs.dark(level.getServer(), s.city); // the watch sees nobody come
        List<CreatureEntity> guards = answer == WallCross.Answer.NETS ? CityGuards.onWalls(level, n) : CityGuards.standing(level, n);
        for (LivingEntity a : up) {
            if (answer == WallCross.Answer.ROOFS) {
                if (a instanceof ServerPlayer p && Ways.inside(g, p.position())) {
                    SiegeRules.Gate side = g.toward(p.getX() - g.x(), p.getZ() - g.z());
                    SiegeGround.foldWings(p, SiegeRules.SECOND * 2, new Vec3(side.dx * 0.8, 0.2, side.dz * 0.8));
                    Notify.bar(p, Notify.Tone.DANGER, "civ.cross.roofs_you");
                }
                continue;
            }
            if (dark) continue;
            double reach = answer == WallCross.Answer.NETS ? SiegeTuning.now().netReach() : MEETS;
            CreatureEntity by = guards.stream().filter(f -> f.distanceTo(a) <= reach && f.onGround() && !f.isPassenger() && WallCross.throwsNet(nets.getOrDefault(f.getUUID(), -10_000L), now))
                    .min(java.util.Comparator.comparingDouble(f -> f.distanceToSqr(a))).orElse(null);
            if (by == null) continue;
            nets.put(by.getUUID(), now);
            by.swing(InteractionHand.MAIN_HAND);
            if (answer == WallCross.Answer.NETS) {
                net(level, a);
                tell(level, s, Word.NETS, attackers);
            } else {
                meets(level, by, a);
                tell(level, s, Word.FLIERS, attackers);
            }
        }
        if (answer == WallCross.Answer.ROOFS && up.stream().anyMatch(a -> a instanceof CreatureEntity)) tell(level, s, Word.ROOFS, attackers);
    }

    /** A net brings somebody down where they are. */
    private void net(ServerLevel level, LivingEntity a) {
        level.playSound(null, a.getX(), a.getY(), a.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.HOSTILE, 1.5f, 0.6f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBWEB.defaultBlockState()), a.getX(), a.getY() + a.getBbHeight() / 2, a.getZ(), 24, a.getBbWidth() * 0.5, 0.4, a.getBbWidth() * 0.5, 0.1);
        a.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, NETTED, 5, false, false));
        if (a instanceof ServerPlayer p) {
            SiegeGround.foldWings(p, NETTED, new Vec3(0, -0.1, 0));
            Notify.bar(p, Notify.Tone.DANGER, "civ.cross.net_you");
        } else if (a instanceof CreatureEntity c) {
            leaves(c);
            rests.put(c.getUUID(), level.getGameTime() + AGAIN);
        }
    }

    /** A guard with wings comes up at one in the air, strikes, and glides down again. */
    private static void meets(ServerLevel level, CreatureEntity guard, LivingEntity a) {
        Vec3 to = a.position().subtract(guard.position());
        guard.setDeltaMovement(to.x * 0.12, Math.min(1.1, 0.35 + to.y * 0.09), to.z * 0.12);
        guard.hasImpulse = true;
        guard.hurtMarked = true;
        guard.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 3 * SiegeRules.SECOND, 0, false, false));
        level.playSound(null, guard.getX(), guard.getY(), guard.getZ(), PrimordiaSounds.WING_BEAT.get(), SoundSource.HOSTILE, 1, 1.1f);
        a.invulnerableTime = 0;
        guard.doHurtTarget(a);
    }

    private void tell(ServerLevel level, Sieges.Siege s, Word w, List<LivingEntity> attackers) {
        if (!told.add(w)) return;
        String city = RivalCityData.get(level.getServer()).get(s.city).map(RivalCity::name).orElse("");
        for (LivingEntity a : attackers) if (a instanceof ServerPlayer p) Notify.bar(p, w.ordinal() < 2 ? Notify.Tone.NEWS : Notify.Tone.NOTE, "civ.cross." + w.name().toLowerCase(java.util.Locale.ROOT), city);
    }
}
