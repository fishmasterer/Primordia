package dev.primordia.neoforge.wild.events;

import dev.primordia.core.wild.events.EventLedger;
import dev.primordia.core.wild.events.StarfallRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.joml.Vector3f;

import java.util.List;
import java.util.Random;

/**
 * Starfall (the decomp's meteor strike, as a shower). 12 to 20 stars streak over the area on a clear night; 3 to 6 come
 * down, each after a ring on the ground has shown for two seconds, doing 6 damage within 2.5 blocks and setting nothing
 * alight. No griefing by the sky ({@link StarfallRules#allowed}): a star breaks no blocks and never lands in claimed
 * land, near a Nest, Totem or Town Hall, or beside a block a player placed. Each leaves a Starfall Shard on the ground.
 */
final class StarfallScene implements Scene {
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);

    /** The shard a star leaves: broken by hand, it pays its breaker DNA, and now and then a fossil part. */
    public static final DeferredBlock<ShardBlock> SHARD = BLOCKS.register("starfall_shard",
            () -> new ShardBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE).strength(0.4f)
                    .sound(SoundType.AMETHYST_CLUSTER).lightLevel(s -> 9).noLootTable().noOcclusion().pushReaction(PushReaction.DESTROY)));

    private static final ParticleOptions RING = new DustParticleOptions(new Vector3f(1.0f, 0.55f, 0.2f), 1.2f);

    static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }

    private BlockPos centre;
    private StarfallRules.Plan plan;
    private int next;

    @Override
    public String prepare(ServerLevel level, ServerPlayer anchor, List<ServerPlayer> around) {
        Random rng = new Random(level.getSeed() ^ anchor.blockPosition().asLong() ^ level.getGameTime());
        int spread = StarfallRules.CENTRE_SPREAD;
        centre = anchor.blockPosition().offset(rng.nextInt(spread * 2 + 1) - spread, 0, rng.nextInt(spread * 2 + 1) - spread);
        return null;
    }

    /** The land as Starfall sees it: claims, sites and players' builds. Unloaded land counts as built on. */
    static StarfallRules.Ground ground(ServerLevel level) {
        MinecraftServer server = level.getServer();
        return new StarfallRules.Ground() {
            @Override
            public boolean claimed(int x, int z) {
                return Claims.ownerAt(server, level.dimension(), new BlockPos(x, 64, z)).isPresent();
            }

            @Override
            public boolean nearSite(int x, int z, int r) {
                return WildEventDirector.siteDistance(level, new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z)) <= r;
            }

            @Override
            public boolean nearPlaced(int x, int z, int r) {
                for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                    BlockPos p = new BlockPos(x + dx, 0, z + dz);
                    if (!level.isLoaded(p) || !LairSites.wild(level, p.getX(), p.getZ())) return true;
                }
                return false;
            }
        };
    }

    @Override
    public void leadIn(WildEventDirector.Live live, int left) {
        ServerLevel level = live.level;
        if (left % 50 == 0) level.playSound(null, centre.above(20), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 3.0f, 0.5f);
        if (left % 15 == 0) {
            Random r = new Random(left * 31L ^ centre.asLong());
            streak(live, centre.getX() + r.nextInt(80) - 40, centre.getZ() + r.nextInt(80) - 40, false);
        }
    }

    @Override
    public boolean begin(WildEventDirector.Live live) {
        ServerLevel level = live.level;
        plan = StarfallRules.plan(new Random(level.getSeed() ^ centre.asLong() ^ live.area), centre.getX(), centre.getZ(), live.def.durationTicks(), ground(level));
        return true;
    }

    @Override
    public boolean tick(WildEventDirector.Live live) {
        long age = live.age();
        ServerLevel level = live.level;
        for (StarfallRules.Streak s : plan.landings()) {
            long until = s.at() - age;
            // The ring on the ground for the two seconds before it lands.
            if (until > 0 && until <= StarfallRules.RING_TICKS && until % 4 == 0) ring(level, s);
        }
        while (next < plan.streaks().size() && plan.streaks().get(next).at() <= age) {
            StarfallRules.Streak s = plan.streaks().get(next++);
            if (s.lands()) land(live, s);
            else streak(live, s.x() + level.getRandom().nextInt(90) - 45, s.z() + level.getRandom().nextInt(90) - 45, false);
        }
        return true;
    }

    private static int groundY(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    private static void ring(ServerLevel level, StarfallRules.Streak s) {
        int y = groundY(level, s.x(), s.z());
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            level.sendParticles(RING, s.x() + 0.5 + Math.cos(a) * StarfallRules.BLAST, y + 0.1, s.z() + 0.5 + Math.sin(a) * StarfallRules.BLAST, 1, 0, 0, 0, 0);
        }
    }

    /** A line of light down the sky, seen from far off by everyone in the area. */
    private static void streak(WildEventDirector.Live live, int x, int z, boolean lands) {
        ServerLevel level = live.level;
        int y = groundY(level, x, z);
        Vec3 to = new Vec3(x + 0.5, lands ? y : y + 40, z + 0.5);
        Vec3 from = to.add(-30, 70, -18);
        for (ServerPlayer p : live.audience())
            for (int i = 0; i <= 24; i++) {
                Vec3 at = from.lerp(to, i / 24.0);
                level.sendParticles(p, i > 20 ? ParticleTypes.FLAME : ParticleTypes.END_ROD, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            }
    }

    private void land(WildEventDirector.Live live, StarfallRules.Streak s) {
        land(live, s, groundY(live.level, s.x(), s.z()));
    }

    /** A star lands at {@code y}: the ground under the open sky, or (game tests, under the test's barrier roof) the floor. */
    void land(WildEventDirector.Live live, StarfallRules.Streak s, int y) {
        ServerLevel level = live.level;
        streak(live, s.x(), s.z(), true);
        BlockPos at = new BlockPos(s.x(), y, s.z());
        level.sendParticles(ParticleTypes.EXPLOSION, at.getX() + 0.5, y + 0.5, at.getZ() + 0.5, 3, 0.6, 0.3, 0.6, 0);
        level.sendParticles(ParticleTypes.END_ROD, at.getX() + 0.5, y + 0.5, at.getZ() + 0.5, 30, 0.8, 0.8, 0.8, 0.15);
        level.playSound(null, at, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.AMBIENT, 1.5f, 1.4f);
        // It hurts what stands where the ring was: nothing catches fire, and no block breaks.
        double r = StarfallRules.BLAST;
        Vec3 c = Vec3.atBottomCenterOf(at);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r, 3, r))) {
            // Never a villager, a tribe's or town's member, or an owned creature whose owner is away.
            if (!WildEventDirector.mayHurt(e)) continue;
            float dmg = StarfallRules.damageAt(Math.sqrt(e.distanceToSqr(c)));
            if (dmg > 0) e.hurt(level.damageSources().explosion(null, null), dmg);
        }
        // The shard sits on open ground only: never in water, never in place of a plant or anything else.
        if (level.getBlockState(at).isAir() && level.getFluidState(at).isEmpty() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) {
            level.setBlock(at, SHARD.get().defaultBlockState(), Block.UPDATE_ALL);
            String dim = level.dimension().location().toString();
            WildEventData.get(level.getServer()).update(l -> l.withShard(new EventLedger.Shard(dim, at.getX(), at.getY(), at.getZ(), WorldClock.now(level.getServer()))));
        }
    }

    @Override
    public void end(WildEventDirector.Live live) {
        for (ServerPlayer p : live.audience()) Notify.bar(p, Notify.Tone.NOTE, "wild_events.starfall.over");
    }

    @Override
    public boolean sendsForCover() {
        return true;
    }

    /** The plan, for the game test. */
    StarfallRules.Plan plan() {
        return plan;
    }

    // ---- the shard ------------------------------------------------------------------------------------------------

    /** Shards left untouched for ten minutes fade, where their land is loaded. */
    static void expireShards(MinecraftServer server) {
        var data = WildEventData.get(server);
        var gone = data.get().expired(WorldClock.now(server), StarfallRules.SHARD_LIFE_TICKS);
        for (EventLedger.Shard s : gone) {
            ServerLevel level = null;
            for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(s.dim())) level = l;
            BlockPos at = new BlockPos(s.x(), s.y(), s.z());
            if (level != null && !level.isLoaded(at)) continue;
            if (level != null && level.getBlockState(at).is(SHARD.get())) {
                level.removeBlock(at, false);
                level.sendParticles(ParticleTypes.END_ROD, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.02);
            }
            data.update(l -> l.withoutShard(s.dim(), s.x(), s.y(), s.z()));
        }
    }

    /** {@code p} broke a shard: it pays them, and no one else. */
    static void broken(ServerPlayer p, ServerLevel level, BlockPos pos) {
        String dim = level.dimension().location().toString();
        WildEventData.get(level.getServer()).update(l -> l.withoutShard(dim, pos.getX(), pos.getY(), pos.getZ()));
        Progression.giveDna(p, StarfallRules.SHARD_DNA, "Starfall Shard");
        if (level.getRandom().nextDouble() < StarfallRules.SHARD_FOSSIL_CHANCE) {
            List<String> parts = Progression.fossilCandidates(p, level, pos);
            if (!parts.isEmpty()) Progression.unlockPart(p, parts.get(level.getRandom().nextInt(parts.size())), dev.primordia.core.journal.PartFind.FOSSIL);
        }
    }

    public static final class ShardBlock extends Block {
        private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 9, 12);

        public ShardBlock(Properties props) {
            super(props);
        }

        @Override
        protected VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return SHAPE;
        }

        @Override
        public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
            if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) broken(sp, server, pos);
            return super.playerWillDestroy(level, pos, state, player);
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, net.minecraft.util.RandomSource r) {
            if (r.nextInt(3) == 0) level.addParticle(ParticleTypes.END_ROD, pos.getX() + 0.3 + r.nextDouble() * 0.4, pos.getY() + 0.7, pos.getZ() + 0.3 + r.nextDouble() * 0.4, 0, 0.02, 0);
        }
    }
}
