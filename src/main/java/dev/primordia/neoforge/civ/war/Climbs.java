package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Where bodies that climb go up a city's wall in an assault (docs/sieges.md, "Climbers"): the troops at a few places, a player at the wall before
 * them, and a companion after its owner. Nothing is carried or built. A guard on the wall by the top throws down whoever is on their way up there,
 * unless somebody stops them. Each place is kept with its siege for as long as the assault lasts, and never saved.
 */
public final class Climbs {
    private Climbs() {}

    public static final DeferredBlock<ClimbBlock> BLOCK = Sieges.BLOCKS.register("siege_ladder", // its name from when ladders were carried
            () -> new ClimbBlock(BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(-1f, 3_600_000f).sound(SoundType.STONE)
                    .noCollission().replaceable().noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)));
    /** A siege ladder from before creatures climbed by themselves: it comes apart into plain ladders. */
    public static final DeferredItem<OldLadder> ITEM = Sieges.ITEMS.register("siege_ladder", () -> new OldLadder(new Item.Properties().stacksTo(4)));

    /** Runs the class's registrations with {@link Sieges}' own. */
    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> move(e.getServer()));
    }

    /** Whose a place is: the troops', who count it as a way in, or one player's or companion's, for as long as they use it. */
    enum Whose { TROOPS, PLAYER, COMPANION }

    /** One place: where its foot is, how high it goes with the step over the wall's edge, which way one looks out from the wall, and how far a guard has got with throwing down whoever is on it. */
    static final class Climb {
        final BlockPos foot;
        final int height;
        final Direction facing;
        final Whose whose;
        final UUID by;
        /** How many blocks out from the wall the middle of a wide body is. */
        final int out;
        int push;
        /** The guard sent to its top. */
        UUID guard;
        /** When somebody last used it, in the world's ticks; and whether it is no more. */
        long used;
        boolean gone;

        Climb(BlockPos foot, int height, Direction facing, Whose whose, @Nullable UUID by, int out) {
            this.foot = foot.immutable();
            this.height = height;
            this.facing = facing;
            this.whose = whose;
            this.by = by;
            this.out = out;
        }

        Climb as(Whose whose, UUID by, int out, long now) {
            Climb c = new Climb(foot, height, facing, whose, by, out);
            c.used = now;
            return c;
        }

        int rise() {
            return Math.max(1, height - 1);
        }

        boolean has(BlockPos at) {
            int up = at.getY() - foot.getY(), dx = at.getX() - foot.getX(), dz = at.getZ() - foot.getZ();
            int ahead = dx * facing.getStepX() + dz * facing.getStepZ(), aside = dx * facing.getStepZ() + dz * facing.getStepX();
            return up >= 0 && up < height && aside == 0 && ahead >= 0 && ahead <= out;
        }

        /** Where somebody stands who has climbed it: on the wall, a step in from its edge. */
        Vec3 top() {
            return Vec3.atBottomCenterOf(foot.above(height - 1).relative(facing.getOpposite()));
        }

        /** Where the ground inside the wall is looked for, behind it. */
        Vec3 inside() {
            return Vec3.atBottomCenterOf(foot.relative(facing.getOpposite(), Ways.INSIDE));
        }

        /** Where a body of a width is that has got so far up it: flat against the wall. */
        Vec3 on(double up, double wide) {
            return Vec3.atBottomCenterOf(foot).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(Math.max(0, wide / 2 - 0.5))).add(0, up, 0);
        }

        /** Whether somebody stands at its foot, to start up it. */
        boolean at(LivingEntity e, double near) {
            return e.onGround() && Sieges.flat(e.position(), Vec3.atBottomCenterOf(foot)) <= near + e.getBbWidth() / 2 && Math.abs(e.getY() - foot.getY()) <= 2;
        }
    }

    /** A siege ladder somebody still has. */
    public static final class OldLadder extends Item {
        OldLadder(Properties props) {
            super(props);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
            ItemStack old = p.getItemInHand(hand);
            if (!(p instanceof ServerPlayer sp)) return InteractionResultHolder.success(old);
            Notify.bar(sp, Notify.Tone.NEWS, "civ.siege_ladder.apart");
            return InteractionResultHolder.success(new ItemStack(Items.LADDER, LADDERS * old.getCount()));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.primordia.siege_ladder.tip").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    /** What an old siege ladder comes apart into. */
    private static final int LADDERS = 3;

    // ---- where the wall can be climbed ------------------------------------------------------------------------------

    /** The climb whose wall is next to {@code at}, if its wall can be climbed there. */
    private static Optional<Climb> fit(ServerLevel level, Sieges.Geo g, boolean stone, BlockPos at) {
        int dx = at.getX() - g.x(), dz = at.getZ() - g.z();
        if (g.line().climbAt(dx, dz, stone).isPresent()) return Optional.empty();
        SiegeRules.Gate side = g.toward(dx, dz);
        Direction out = Direction.getNearest(side.dx, 0, side.dz), in = out.getOpposite();
        BlockPos over = at;
        while (over.getY() - at.getY() <= AssaultRules.CLIMB_MOST && free(level, over) && solid(level, over.relative(in))) over = over.above();
        // Up to the wall's edge, with nothing over the head, nor more wall behind this one.
        if (over.equals(at) || !free(level, over) || solid(level, over.relative(in)) || solid(level, over.above().relative(in)) || solid(level, over.above().relative(in, 2))) return Optional.empty();
        BlockPos foot = at;
        while (over.getY() - foot.getY() <= AssaultRules.CLIMB_MOST && free(level, foot.below())) foot = foot.below();
        BlockPos before = foot.relative(out);
        if (free(level, before) && free(level, before.below()) && free(level, before.below(2))) return Optional.empty(); // a ledge, that nobody gets to
        int rise = over.getY() - foot.getY();
        return rise < AssaultRules.CLIMB_LEAST || rise > AssaultRules.CLIMB_MOST || !solid(level, foot.below()) ? Optional.empty() : Optional.of(new Climb(foot, rise + 1, out, Whose.TROOPS, null, 0));
    }

    private static boolean free(ServerLevel level, BlockPos at) {
        BlockState b = level.getBlockState(at);
        return b.isAir() || b.is(BLOCK.get());
    }

    private static boolean solid(ServerLevel level, BlockPos at) {
        return !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }

    /** How far along the wall a place is looked for, and blocks from one place of the troops to the next. */
    private static final int LOOKS = 24, ROOM = 6;

    /** The places where the wall can be climbed within {@link #LOOKS} blocks, the nearest first. */
    static List<Climb> places(ServerLevel level, Sieges.Geo g, boolean stone, BlockPos me) {
        List<Climb> all = new ArrayList<>();
        for (int x = -LOOKS; x <= LOOKS; x++) for (int z = -LOOKS; z <= LOOKS; z++) {
            BlockPos at = me.offset(x, 0, z);
            if (!level.isLoaded(at) || g.line().climbAt(at.getX() - g.x(), at.getZ() - g.z(), stone).isPresent()) continue;
            // From the ground there, which may lie higher or lower than where they stand.
            int up = 0;
            while (up < 6 && !free(level, at.above(up))) up++;
            fit(level, g, stone, at.above(up)).ifPresent(all::add);
        }
        all.sort(Comparator.comparingDouble(l -> l.foot.distSqr(me)));
        return all;
    }

    /** Where the next place of an assault is: at one side of the city, near somebody, with room to those that are there. */
    static Optional<Climb> next(ServerLevel level, Sieges.Geo g, boolean stone, SiegeRules.Gate side, Vec3 near, List<Climb> others) {
        BlockPos before = BlockPos.containing(g.face(side, 3));
        return places(level, g, stone, before).stream().filter(l -> l.facing.getStepX() == side.dx && l.facing.getStepZ() == side.dz)
                .filter(l -> others.stream().allMatch(o -> o.foot.distManhattan(l.foot) >= ROOM)).min(Comparator.comparingDouble(l -> Sieges.flat(near, Vec3.atBottomCenterOf(l.foot))));
    }

    /** Whether a city's wall is of stone, with towers along it. */
    static boolean stone(ServerLevel level, Sieges.Siege s, Sieges.Geo g) {
        return RivalCityData.get(level.getServer()).get(s.city).map(c -> CityBuilder.stoneWall(RivalCityWorld.kit(level, c), g.size())).orElse(false);
    }

    // ---- going up ---------------------------------------------------------------------------------------------------

    /** How near a foot one starts up, how far apart two of them are on the way, and how high up one can be thrown from unhurt. */
    static final double UP_FROM = 2, APART = 2.5;

    /** How far a body gets up in a tick. */
    static double speed(Limbs of) {
        return AssaultRules.climbs(of.climb(), of.heavy()) / 20;
    }

    /** Somebody is on their way up, so far, and looks at the wall. */
    static void hold(CreatureEntity c, Climb l, double up) {
        float yaw = l.facing.getOpposite().toYRot();
        c.getNavigation().stop();
        c.setDeltaMovement(Vec3.ZERO);
        c.fallDistance = 0;
        c.setYRot(yaw);
        c.yBodyRot = c.yHeadRot = yaw;
        c.setPos(l.on(up, c.getBbWidth()));
    }

    /** Somebody is thrown from the wall, and falls. */
    static void drop(LivingEntity a, Climb l) {
        a.setDeltaMovement(Vec3.atLowerCornerOf(l.facing.getNormal()).scale(0.45).add(0, 0.15, 0));
        a.hasImpulse = true;
        a.hurtMarked = true;
    }

    // ---- players ----------------------------------------------------------------------------------------------------

    /** Ticks between two looks for a player at a wall, ticks a place stays after its last use, and how near the wall they have to be. */
    private static final int EVERY = 5, KEPT = 40;
    private static final double NEAR = 1.5;
    /** Who was thrown down, and until when the wall gives them no hold. */
    private static final ServerScoped<Map<UUID, Long>> THROWN = ServerScoped.of(HashMap::new); // memory-only: two seconds

    /** A player who storms a city and whose body climbs holds on to the wall before them. */
    private static void players(ServerLevel level, Sieges.Siege s, Sieges.Night n) {
        long now = level.getGameTime();
        for (Climb l : List.copyOf(s.climbs)) if (l.whose != Whose.TROOPS && now - l.used > KEPT) remove(level, s, l);
        for (UUID id : n.attackers) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p == null || p.level() != level || p.isPassenger() || p.isSpectator() || !p.isAlive() || now < THROWN.get().getOrDefault(id, 0L) || !Limbs.climbs(p)) continue;
            BlockPos at = p.blockPosition();
            Climb on = s.climbs.stream().filter(l -> l.whose == Whose.PLAYER && id.equals(l.by) && at.getY() >= l.foot.getY() - 1 && at.getY() <= l.foot.getY() + l.height
                    && Sieges.flat(p.position(), Vec3.atBottomCenterOf(l.foot)) <= NEAR + l.out).findFirst().orElse(null);
            if (on != null) {
                on.used = now;
                if (on.has(at) || !p.horizontalCollision) continue;
            }
            RivalCity c = RivalCityData.get(level.getServer()).get(s.city).orElse(null);
            Sieges.Geo g = c == null ? null : Sieges.Geo.of(level.getServer(), c);
            if (g == null || !g.walled() || Ways.inside(g, p.position())) continue;
            SiegeRules.Gate side = g.toward(at.getX() - g.x(), at.getZ() - g.z());
            Direction in = Direction.getNearest(-side.dx, 0, -side.dz);
            int wide = (int) Math.floor(p.getBbWidth() / 2 + 0.01);
            for (int d = 0; d <= wide + 1; d++) {
                BlockPos cell = at.relative(in, d);
                if (!free(level, cell)) break;
                if (!solid(level, cell.relative(in))) continue;
                fit(level, g, stone(level, s, g), cell).ifPresent(l -> {
                    boolean first = s.climbs.stream().noneMatch(x -> id.equals(x.by));
                    hold(level, s, l.as(Whose.PLAYER, id, wide, now));
                    if (first) Notify.bar(p, Notify.Tone.NEWS, "civ.climb.hold");
                });
                break;
            }
        }
    }

    /** A wall gives hold from now on. */
    private static void hold(ServerLevel level, Sieges.Siege s, Climb l) {
        s.climbs.add(l); // known before the first block is there
        // Not a block placed by hand, which the locked ground and the city's claim would both take away again at once.
        boolean caught = level.captureBlockSnapshots;
        level.captureBlockSnapshots = false;
        for (BlockPos at : cells(l)) if (level.getBlockState(at).isAir()) level.setBlockAndUpdate(at, BLOCK.get().defaultBlockState());
        level.captureBlockSnapshots = caught;
    }

    private static List<BlockPos> cells(Climb l) {
        List<BlockPos> out = new ArrayList<>();
        for (int d = 0; d <= l.out; d++) for (int y = 0; y < l.height; y++) out.add(l.foot.relative(l.facing, d).above(y));
        return out;
    }

    /** Whether a block belongs to an assault that goes on. */
    static boolean known(ServerLevel level, BlockPos at) {
        String dim = level.dimension().location().toString();
        for (Sieges.Siege s : Sieges.Data.get(level.getServer()).all())
            if (s.dim.equals(dim)) for (Climb l : s.climbs) if (l.whose == Whose.PLAYER && l.has(at)) return true;
        return false;
    }

    private static void remove(ServerLevel level, Sieges.Siege s, Climb l) {
        l.gone = true;
        s.climbs.remove(l);
        CityGuards.fromTop(l.guard);
        l.guard = null;
        if (l.whose == Whose.PLAYER) for (BlockPos at : cells(l)) if (level.getBlockState(at).is(BLOCK.get()) && !known(level, at)) level.removeBlock(at, false);
    }

    /** Nobody climbs at a siege any more. A chunk that isn't loaded is loaded for it: nothing may stay at a city's wall. */
    static void clear(MinecraftServer server, Sieges.Siege s) {
        ServerLevel level = s.climbs.isEmpty() ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
        if (level != null) for (Climb l : List.copyOf(s.climbs)) remove(level, s, l);
    }

    // ---- companions ------------------------------------------------------------------------------------------------

    /** A companion on its way up. */
    private static final class Up {
        final CreatureEntity who;
        final Climb climb;
        final LivingEntity after;
        final double speed;
        double up;

        Up(CreatureEntity who, Climb climb, LivingEntity after) {
            this.who = who;
            this.climb = climb;
            this.after = after;
            speed = speed(Limbs.of(who));
        }
    }

    private static final ServerScoped<Map<UUID, Up>> UP = ServerScoped.of(HashMap::new); // memory-only: whoever is on a wall when the world closes stands where they were

    /** One second of the companions whose owner is over the wall, or on it: those that climb come up after them. */
    private static void follow(ServerLevel level, Sieges.Siege s, Sieges.Geo g, List<LivingEntity> attackers) {
        if (!g.walled()) return;
        for (LivingEntity a : attackers) {
            if (!(a instanceof CreatureEntity c) || !c.isTame() || !(c.getOwner() instanceof ServerPlayer p) || UP.get().containsKey(c.getUUID())
                    || c.isOrderedToSit() || c.isPassenger() || c.isVehicle() || c.isDowned() || c.getTarget() != null || Ways.inside(g, c.position()) || !attackers.contains(p) || Limbs.of(c).climb() <= 0) continue;
            Climb l = s.climbs.stream().filter(x -> x.whose != Whose.PLAYER).min(Comparator.comparingDouble(x -> c.position().distanceToSqr(Vec3.atBottomCenterOf(x.foot)))).orElse(null);
            boolean over = Ways.inside(g, p.position()) || s.climbs.stream().anyMatch(x -> p.getY() >= x.top().y - 1);
            if (!over || l != null && c.getY() >= l.top().y - 1) continue;
            if (l == null) {
                l = next(level, g, stone(level, s, g), g.toward((int) c.getX() - g.x(), (int) c.getZ() - g.z()), c.position(), List.of()).map(x -> x.as(Whose.COMPANION, p.getUUID(), 0, level.getGameTime())).orElse(null);
                if (l == null) continue;
                s.climbs.add(l);
            }
            l.used = level.getGameTime();
            Vec3 foot = Vec3.atBottomCenterOf(l.foot);
            Climb to = l;
            if (!l.at(c, UP_FROM)) c.getNavigation().moveTo(foot.x, foot.y, foot.z, 1.2);
            else if (UP.get().values().stream().noneMatch(x -> x.climb == to && x.up < APART)) UP.get().put(c.getUUID(), new Up(c, l, p));
        }
    }

    /** One tick of them: up, and at the top to whoever they follow. */
    private static void climb(ServerLevel level) {
        for (Up b : List.copyOf(UP.get().values())) {
            Climb l = b.climb;
            CreatureEntity c = b.who;
            if (c.level() != level && !c.isRemoved()) continue;
            if (l.gone || c.isRemoved() || !c.isAlive() || c.isDowned()) {
                UP.get().remove(c.getUUID());
                continue;
            }
            l.used = level.getGameTime();
            hold(c, l, b.up);
            b.up += b.speed;
            if (b.up < l.rise()) continue;
            UP.get().remove(c.getUUID());
            Vec3 to = b.after.getY() >= l.top().y - 1 ? l.top() : Vec3.atBottomCenterOf(CityGuards.ground(level, l.inside()));
            c.teleportTo(to.x, to.y, to.z);
        }
    }

    private static void move(MinecraftServer server) {
        if (!UP.get().isEmpty()) for (ServerLevel level : server.getAllLevels()) climb(level);
        if (server.getTickCount() % EVERY != 0) return;
        for (Sieges.Siege s : Sieges.Data.get(server).all()) {
            Sieges.Night n = Sieges.nights().get(s.city);
            if (n == null || !s.fighting() || !Storm.on(server, s)) continue;
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(s.dim)));
            if (level != null) players(level, s, n);
        }
    }

    // ---- being thrown down -------------------------------------------------------------------------------------------

    /** How near a top, or the guard there, a besieger must be to stop them, and from how far a wall guard comes to it. */
    private static final double STOPS = 3, COMES = 24;

    /** Who is on their way up somewhere now. */
    private static List<LivingEntity> on(Sieges.Night n, Climb l, List<LivingEntity> attackers) {
        List<LivingEntity> out = new ArrayList<>(n.stormers.on(l));
        for (Up b : UP.get().values()) if (b.climb == l) out.add(b.who);
        for (LivingEntity a : attackers) if (a instanceof ServerPlayer p && !p.onGround() && !p.getAbilities().flying && l.has(p.blockPosition())) out.add(p);
        return out;
    }

    /** One second of every place where somebody climbs. */
    static void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers) {
        follow(level, s, g, attackers);
        for (Climb l : List.copyOf(s.climbs)) {
            if (!level.isLoaded(l.foot)) continue;
            Vec3 top = l.top();
            if (l.guard == null || !(level.getEntity(l.guard) instanceof CreatureEntity e) || e.isDowned())
                l.guard = CityGuards.onWall(level, n, top, COMES).map(e2 -> {
                    CityGuards.toTop(e2, BlockPos.containing(top.add(Vec3.atLowerCornerOf(l.facing.getOpposite().getNormal()))));
                    return e2.getUUID();
                }).orElse(null);
            List<LivingEntity> up = on(n, l, attackers);
            LivingEntity guard = up.isEmpty() ? null : CityGuards.onWall(level, n, top, SiegeTuning.now().pushReach()).orElse(null);
            boolean stopped = SiegeActs.dark(level.getServer(), s.city);
            for (LivingEntity a : attackers) if (a.position().distanceTo(top) <= STOPS && a.getY() >= top.y - 1 || guard != null && a.distanceTo(guard) <= STOPS) stopped = true;
            boolean was = l.push > 0;
            l.push = AssaultRules.push(l.push, guard != null, stopped, Sieges.SECOND);
            if (l.push <= 0) continue;
            guard.swing(InteractionHand.MAIN_HAND);
            level.playSound(null, BlockPos.containing(top), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.HOSTILE, 1.5f, 0.6f + 0.1f * l.push / Sieges.SECOND);
            level.sendParticles(ParticleTypes.CLOUD, top.x, top.y + 0.5, top.z, 6, 0.4, 0.3, 0.4, 0.02);
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, guard.getX(), guard.getY() + guard.getBbHeight() + 0.3, guard.getZ(), 1, 0, 0, 0, 0);
            if (!was) near(l, attackers, "civ.climb.pushing");
            if (!AssaultRules.pushedOff(l.push)) continue;
            throwDown(level, n, l, up);
            near(l, attackers, "civ.climb.thrown");
        }
    }

    /** Everybody on their way up there falls. The wall can be climbed again at once. */
    private static void throwDown(ServerLevel level, Sieges.Night n, Climb l, List<LivingEntity> up) {
        l.push = 0;
        n.stormers.letGo(l);
        UP.get().values().removeIf(b -> b.climb == l);
        for (LivingEntity a : up) {
            if (a instanceof ServerPlayer) THROWN.get().put(a.getUUID(), level.getGameTime() + KEPT);
            drop(a, l);
        }
        level.playSound(null, BlockPos.containing(l.top()), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 2, 0.7f);
        for (LivingEntity a : up) if (a instanceof ServerPlayer) for (Sieges.Siege s : Sieges.Data.get(level.getServer()).all())
            for (Climb x : List.copyOf(s.climbs)) if (a.getUUID().equals(x.by) && x.whose == Whose.PLAYER) remove(level, s, x);
    }

    private static void near(Climb l, List<LivingEntity> attackers, String key) {
        for (LivingEntity a : attackers)
            if (a instanceof ServerPlayer p && Sieges.flat(p.position(), Vec3.atBottomCenterOf(l.foot)) <= 32) Notify.bar(p, Notify.Tone.DANGER, key);
    }

    // ---- for tests -------------------------------------------------------------------------------------------------

    /** Where the wall can be climbed nearest somewhere: the foot, the top, and somewhere inside. */
    public static Optional<Vec3[]> forTestsPlace(ServerLevel level, UUID city, Vec3 near) {
        Sieges.Siege s = Sieges.on(level.getServer(), city).orElseThrow();
        Sieges.Geo g = Sieges.Geo.of(level.getServer(), RivalCityData.get(level.getServer()).get(city).orElseThrow());
        return places(level, g, stone(level, s, g), BlockPos.containing(near)).stream().findFirst().map(l -> new Vec3[]{Vec3.atBottomCenterOf(l.foot), l.top(), l.inside()});
    }

    /** The troops climb at the nearest place to somewhere from now on. Returns its foot and its top. */
    public static Vec3[] forTestsClimb(ServerLevel level, UUID city, Vec3 near) {
        Sieges.Siege s = Sieges.on(level.getServer(), city).orElseThrow();
        Sieges.Geo g = Sieges.Geo.of(level.getServer(), RivalCityData.get(level.getServer()).get(city).orElseThrow());
        Climb l = places(level, g, stone(level, s, g), BlockPos.containing(near)).getFirst();
        s.climbs.add(l);
        return new Vec3[]{Vec3.atBottomCenterOf(l.foot), l.top()};
    }

    /** How many places the troops climb at, and how many are on their way up or at the top. */
    public static int[] forTestsSeen(MinecraftServer server, UUID city) {
        Sieges.Siege s = Sieges.on(server, city).orElse(null);
        Sieges.Night n = Sieges.nights().get(city);
        return s == null ? new int[2] : new int[]{(int) s.climbs.stream().filter(l -> l.whose == Whose.TROOPS).count(), n == null ? 0 : s.climbs.stream().mapToInt(l -> n.stormers.on(l).size()).sum()};
    }

    /** Puts one of tonight's guards on the wall by the top of the first place, as if it had walked there. */
    public static void forTestsAtTop(ServerLevel level, UUID city, CreatureEntity guard) {
        guard.moveTo(Sieges.on(level.getServer(), city).orElseThrow().climbs.getFirst().top());
        CityGuards.forTestsOnWall(guard);
    }

    /** Makes one of tonight's guards one of those on the wall, wherever it is. */
    public static void forTestsGuard(CreatureEntity guard) {
        CityGuards.forTestsOnWall(guard);
    }

    /** One look for players at a wall. */
    public static void forTestsPlayers(ServerLevel level, UUID city) {
        Sieges.Siege s = Sieges.on(level.getServer(), city).orElseThrow();
        if (Sieges.nights().get(city) instanceof Sieges.Night n && Storm.on(level.getServer(), s)) players(level, s, n);
    }

    /** Whether a companion is on its way up a wall. */
    public static boolean forTestsUp(CreatureEntity c) {
        return UP.get().containsKey(c.getUUID());
    }
}
