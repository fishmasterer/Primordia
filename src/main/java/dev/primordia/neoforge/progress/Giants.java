package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.progress.GiantRules;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Roaming giants (see {@link GiantRules}), after the original's epic creatures: now and then a giant of a local
 * species wanders in near a player. There is no message or icon; you feel it coming through heavy footfalls, a
 * tremor within 24 blocks and wild creatures running from it. It roams for a few days, pushes through leaves like a
 * ravager, hits hard, and leaves DNA, a part sample and bones when felled. It never notices a sneaking player, and
 * players Allied with its species may walk beside it.
 */
public final class Giants {
    private Giants() {}

    /** The game time a giant appeared, in its persistent data, so its days survive a reload. */
    public static final String BORN = "PrimordiaGiantBorn";
    /** The middle of a Drifting Giant's loop, saved the same way. */
    private static final String LOOP = "PrimordiaGiantLoop";
    private static final String SIGHTING_COOLDOWN = "giant_sighting";

    static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(Giants::commands);
    }

    /** /primordia giant: brings a giant in near you now (op), for testing and for server events. */
    private static void commands(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(net.minecraft.commands.Commands.literal("giant").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    CreatureEntity g = spawnNear(p);
                    if (g == null) {
                        c.getSource().sendFailure(Notify.text("progress.giants.no_open_dry_ground"));
                        return 0;
                    }
                    c.getSource().sendSuccess(() -> Notify.text("progress.giants.appeared_at", g.getName().getString(), g.blockPosition().toShortString()), true);
                    return 1;
                })));
    }

    // ---- appearing -----------------------------------------------------------------------------------------

    /** Every goal tick (40 ticks) per player; rolls for a giant once every {@link GiantRules#CHECK_TICKS}. */
    static void playerTick(ServerPlayer player) {
        if (player.tickCount % GiantRules.CHECK_TICKS != 0) return;
        if (!PrimordiaConfig.get(PrimordiaConfig.ROAMING_GIANTS) || !PrimordiaConfig.hostileAllowed(player.server)) return;
        ServerLevel level = player.serverLevel();
        String stage = dev.primordia.neoforge.stage.Stages.current(player);
        boolean roamed = (dev.primordia.core.stage.Stage.CREATURE.equals(stage) || dev.primordia.core.stage.Stage.TRIBE.equals(stage) || dev.primordia.core.stage.Stage.CIVILIZATION.equals(stage))
                && dev.primordia.neoforge.form.Forms.isEvolved(player) && !player.isCreative();
        boolean cooling = dev.primordia.neoforge.clock.WorldClock.cooldownLeft(player.server, SIGHTING_COOLDOWN, player.getUUID()) > 0;
        if (!GiantRules.shouldSpawn(Evolution.get(player).level(), level.dimension() == Level.OVERWORLD, roamed,
                count(level), nearby(level, player.position(), GiantRules.NEARBY_RADIUS) != null, cooling, level.getRandom().nextDouble())) return;
        spawnNear(player);
    }

    /** Giants loaded in this level. */
    public static int count(ServerLevel level) {
        int n = 0;
        for (var e : level.getEntities(Primordia.CREATURE.get(), c -> c.isGiant() && c.isAlive())) n++;
        return n;
    }

    @Nullable
    static CreatureEntity nearby(ServerLevel level, Vec3 at, double radius) {
        for (var c : level.getEntities(Primordia.CREATURE.get(), c -> c.isGiant() && c.isAlive())) {
            if (c.position().distanceToSqr(at) <= radius * radius) return c;
        }
        return null;
    }

    /**
     * Brings a giant in somewhere 48 to 80 blocks from the player, on dry land or in the open sea, or in a hall of the caves
     * nearer by if that is where they are. Returns the giant, or null if there was no good spot.
     */
    @Nullable
    public static CreatureEntity spawnNear(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var random = level.getRandom();
        if (dev.primordia.neoforge.wild.spawn.SpawnProbe.inCave(level, player.blockPosition())) {
            BlockPos hall = hall(level, player.blockPosition(), GiantRules.CAVE_MIN, GiantRules.CAVE_MAX);
            CreatureEntity giant = hall == null ? null : spawnInCave(level, hall);
            if (giant != null) dev.primordia.neoforge.clock.WorldClock.tryCooldown(player.server, SIGHTING_COOLDOWN, player.getUUID(), GiantRules.PLAYER_COOLDOWN_TICKS);
            return giant;
        }
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = GiantRules.SPAWN_MIN + random.nextDouble() * (GiantRules.SPAWN_MAX - GiantRules.SPAWN_MIN);
            int x = (int) Math.floor(player.getX() + Math.cos(angle) * dist), z = (int) Math.floor(player.getZ() + Math.sin(angle) * dist);
            if (!level.hasChunkAt(new BlockPos(x, 0, z))) continue;
            BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            boolean sea = openSea(level, pos.below());
            if (!sea && (!suitable(level, pos) || dev.primordia.neoforge.tribe.TribeGiants.byCamp(level, x + 0.5, z + 0.5))) continue;
            CreatureEntity giant = sea ? spawnInSea(level, pos.below(GiantRules.SEA_DRAUGHT)) : spawnAt(level, pos);
            if (giant == null) return null;
            dev.primordia.neoforge.clock.WorldClock.tryCooldown(player.server, SIGHTING_COOLDOWN, player.getUUID(), GiantRules.PLAYER_COOLDOWN_TICKS);
            return giant;
        }
        return null;
    }

    /** Dry, open ground in a land biome. */
    static boolean suitable(ServerLevel level, BlockPos pos) {
        var biome = level.getBiome(pos);
        if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN) || biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_BEACH)) return false;
        if (!level.getFluidState(pos.below()).isEmpty() || !level.getFluidState(pos).isEmpty()) return false;
        // Room to stand up: nothing solid in the few blocks above the ground.
        for (int up = 0; up < 4; up++) if (level.getBlockState(pos.above(up)).isSolid()) return false;
        // Open, fairly level ground: not a ledge, a pit or the rim of a ravine.
        return LairSites.score(level, pos, 2) >= 0.7;
    }

    /** Whether {@code top}, the highest block of water here, is over the open sea: deep, and deep all round. */
    public static boolean openSea(ServerLevel level, BlockPos top) {
        if (!level.getBiome(top).is(BiomeTags.IS_OCEAN)) return false;
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) if (!deep(level, top.relative(d, GiantRules.SEA_ROOM), GiantRules.SEA_DEPTH_ROUND)) return false;
        return deep(level, top, GiantRules.SEA_DEPTH);
    }

    private static boolean deep(ServerLevel level, BlockPos top, int depth) {
        if (!level.isLoaded(top)) return false;
        for (int down = 0; down < depth; down++) if (!level.getFluidState(top.below(down)).is(net.minecraft.tags.FluidTags.WATER)) return false;
        return true;
    }

    /** A Drifting Giant: one of the local drifters, grown huge. */
    @Nullable
    public static CreatureEntity spawnInSea(ServerLevel level, BlockPos pos) {
        CreatureEntity giant = ofNiche(level, pos, GiantRules.DRIFTERS, net.minecraft.world.level.biome.Biomes.OCEAN);
        if (giant == null) return null;
        giant.getPersistentData().putLong(LOOP, pos.asLong());
        level.addFreshEntity(giant);
        return giant;
    }

    /** A Burrowing Giant: one of the diggers of the caves, grown huge. {@code pos} is the first free block over the floor. */
    @Nullable
    public static CreatureEntity spawnInCave(ServerLevel level, BlockPos pos) {
        CreatureEntity giant = ofNiche(level, pos, GiantRules.DIGGERS, net.minecraft.world.level.biome.Biomes.DRIPSTONE_CAVES);
        if (giant != null) level.addFreshEntity(giant);
        return giant;
    }

    /** A giant of the species that has this niche here, or, asked for by hand where nobody has it, in {@code home}. */
    @Nullable
    private static CreatureEntity ofNiche(ServerLevel level, BlockPos pos, String wanted, net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome> home) {
        CreatureEntity giant = Primordia.CREATURE.get().create(level);
        if (giant == null) return null;
        var biome = level.getBiome(pos);
        String id = dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeId(biome);
        var niches = new java.util.ArrayList<>(dev.primordia.core.wild.spawn.Habitats.resolve(id, dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeTags(biome)).niches());
        var there = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).getHolderOrThrow(home);
        niches.addAll(dev.primordia.core.wild.spawn.Habitats.resolve(home.location().toString(), dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeTags(there)).niches());
        var niche = niches.stream().filter(n -> n.id().equals(wanted)).findFirst().orElse(null);
        if (niche == null) return null;
        Genome design = WildSpawns.designForNiche(level, id, biome, niche);
        dev.primordia.neoforge.species.SpeciesRegistry.get(level.getServer()).ensureWild(design, design.name());
        giant.setGenome(design);
        var mark = new dev.primordia.neoforge.wild.spawn.WildMark(level.getRandom().nextLong() | 1, niche.id(), niche.context(), level.getGameTime(), niche.rhythm());
        mark.amphibious = dev.primordia.neoforge.wild.spawn.WildMark.amphibious(niche);
        giant.setWildMark(mark);
        giant.setRank(StageGoals.Rank.GIANT);
        giant.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        giant.getPersistentData().putLong(BORN, level.getGameTime());
        return giant;
    }

    /**
     * A hall of the caves between {@code least} and {@code most} blocks from here that a giant fits in: the first free block
     * over its floor, or null. It looks at a few dozen columns, and only at ground nobody has built on.
     */
    @Nullable
    public static BlockPos hall(ServerLevel level, BlockPos from, int least, int most) {
        var random = level.getRandom();
        for (int attempt = 0; attempt < 40; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2, dist = least + random.nextDouble() * (most - least);
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(from.getX() + (int) (Math.cos(angle) * dist), 0, from.getZ() + (int) (Math.sin(angle) * dist));
            if (!level.hasChunkAt(p)) continue;
            int free = 0;
            for (int y = from.getY() + GiantRules.CAVE_UP + GiantRules.HALL_HIGH; y >= Math.max(from.getY() - GiantRules.CAVE_UP, level.getMinBuildHeight() + 1); y--) {
                if (level.getBlockState(p.setY(y)).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty()) {
                    free++;
                    continue;
                }
                if (free >= GiantRules.HALL_HIGH && fits(level, p.above())) return p.above().immutable();
                free = 0;
            }
        }
        return null;
    }

    /** Whether a giant can come up here: a hall high enough, with nearly level ground of the caves' own all round. */
    static boolean fits(ServerLevel level, BlockPos at) {
        if (!dev.primordia.neoforge.wild.spawn.SpawnProbe.inCave(level, at)) return false;
        int r = GiantRules.HALL_ROUND;
        for (int x = -r; x <= r; x += r) for (int z = -r; z <= r; z += r) {
            boolean floor = false;
            for (int y = 1; y >= -1 && !floor; y--) {
                BlockPos p = at.offset(x, y - 1, z);
                var ground = level.getBlockState(p);
                if (ground.getCollisionShape(level, p).isEmpty()) continue;
                if (!ground.isFaceSturdy(level, p, net.minecraft.core.Direction.UP) || !dev.primordia.neoforge.dwell.Burrowing.natural(ground)) return false;
                floor = true;
                for (int up = 1; up < GiantRules.HALL_HIGH - 1; up++) {
                    BlockPos over = p.above(up);
                    if (!level.getBlockState(over).getCollisionShape(level, over).isEmpty() || !level.getFluidState(over).isEmpty()) return false;
                }
            }
            if (!floor) return false;
        }
        return true;
    }

    /** A giant of the local species, at full health, with the time it appeared. */
    @Nullable
    public static CreatureEntity spawnAt(ServerLevel level, BlockPos pos) {
        CreatureEntity giant = Primordia.CREATURE.get().create(level);
        if (giant == null) return null;
        Genome design = WildSpawns.designFor(level, pos, level.getRandom().nextLong());
        giant.setGenome(design);
        giant.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        giant.setRank(StageGoals.Rank.GIANT);
        BlockPos spot = dev.primordia.neoforge.entity.Unstick.landing(level, giant, pos, 0, true, Integer.MAX_VALUE);
        if (spot != null) giant.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, giant.getYRot(), 0);
        giant.getPersistentData().putLong(BORN, level.getGameTime());
        level.addFreshEntity(giant);
        return giant;
    }

    // ---- roaming and fighting ------------------------------------------------------------------------------

    /** Every server tick for each giant. */
    public static void tick(CreatureEntity giant) {
        if (!(giant.level() instanceof ServerLevel level)) return;
        if (giant.isAquatic()) {
            if (giant.tickCount % GiantRules.BLOW_TICKS == 0) blow(giant, level);
            if (giant.tickCount % 100 == 0) maybeLeave(giant, level);
            return;
        }
        if (giant.tickCount % GiantRules.STEP_TICKS == 0 && giant.getDeltaMovement().horizontalDistanceSqr() > 4e-4) step(giant, level);
        if (giant.tickCount % 10 == 0) trample(giant, level);
        if (giant.roams()) dev.primordia.neoforge.voyage.PlanetGiants.tick(giant);
        else {
            if (giant.tickCount % 20 == 0 && !dev.primordia.neoforge.tribe.TribeGiants.second(giant, level)) dev.primordia.neoforge.civ.vehicle.GiantSongs.second(giant, level);
            if (giant.tickCount % 100 == 0) maybeLeave(giant, level);
        }
    }

    /** A Drifting Giant blows: a plume over the water where it swims, and a low sound a long way off. */
    static void blow(CreatureEntity giant, ServerLevel level) {
        int x = giant.getBlockX(), z = giant.getBlockZ(), top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        if (!giant.isInWater() || top - giant.getY() > 3 * GiantRules.SEA_DRAUGHT) return;
        level.playSound(null, x, top, z, PrimordiaSounds.TIDE_SPLASH.get(), SoundSource.NEUTRAL, 3.0f, 0.5f);
        for (int up = 0; up < 5; up++)
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, giant.getX(), top + up * 0.8, giant.getZ(), 6, 0.2 + up * 0.12, 0.3, 0.2 + up * 0.12, 0.02);
    }

    /** A heavy footstep, felt by players nearby. */
    static void step(CreatureEntity giant, ServerLevel level) {
        // Volume 3 carries about 48 blocks: you hear it coming before you see it.
        level.playSound(null, giant.blockPosition(), PrimordiaSounds.GIANT_STEP.get(), SoundSource.HOSTILE, 3.0f, 0.45f);
        shake(level, giant.position());
    }

    private static void shake(ServerLevel level, Vec3 at) {
        for (ServerPlayer p : level.getPlayers(p -> p.distanceToSqr(at) <= GiantRules.TREMOR_RANGE * GiantRules.TREMOR_RANGE)) {
            double s = GiantRules.shake(GiantRules.STEP_SHAKE, Math.sqrt(p.distanceToSqr(at)), GiantRules.TREMOR_RANGE);
            if (s > 0.02) Net.send(p, CombatFeedbackPayload.shake(s));
        }
    }

    /**
     * Pushes through undergrowth like a vanilla ravager: breaks leaves and soft plants inside its body (never logs,
     * stone or anything built, such as a hedge). Off when mobGriefing is off, and never inside claimed land or by a camp.
     */
    static void trample(CreatureEntity giant, ServerLevel level) {
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        if (giant.getDeltaMovement().horizontalDistanceSqr() < 1e-4 && giant.getNavigation().isDone()) return;
        if (dev.primordia.neoforge.tribe.TribeGiants.byCamp(level, giant.getX(), giant.getZ())) return;
        AABB box = giant.getBoundingBox().inflate(0.4, 0, 0.4);
        int broken = 0;
        for (BlockPos pos : BlockPos.betweenClosed((int) Math.floor(box.minX), (int) Math.floor(box.minY), (int) Math.floor(box.minZ),
                (int) Math.floor(box.maxX), (int) Math.floor(box.maxY), (int) Math.floor(box.maxZ))) {
            var state = level.getBlockState(pos);
            if (state.isAir() || !state.getFluidState().isEmpty()) continue;
            boolean soft = state.is(BlockTags.LEAVES) || (state.canBeReplaced() && !state.is(BlockTags.FIRE) && !state.is(BlockTags.SNOW));
            if (!soft || state.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && state.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) continue;
            if (dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), pos).isPresent()) continue;
            level.destroyBlock(pos, false, giant);
            if (++broken >= 24) return;
        }
    }

    /** After its days are up, a giant leaves the world once nobody is near enough to see it go. */
    static void maybeLeave(CreatureEntity giant, ServerLevel level) {
        var data = giant.getPersistentData();
        if (!data.contains(BORN)) data.putLong(BORN, level.getGameTime()); // summoned by hand: its days start now
        boolean watched = level.getNearestPlayer(giant, GiantRules.LEAVE_RANGE) != null;
        if (GiantRules.mayLeave(data.getLong(BORN), level.getGameTime(), watched)) giant.discard();
    }

    /**
     * Long walks across the world: it keeps a heading and strides 20 to 40 blocks at a time, turning away when the
     * way is blocked, so it really roams instead of milling about one spot. Only giants use it.
     */
    public static final class RoamGoal extends Goal {
        private final CreatureEntity giant;

        public RoamGoal(CreatureEntity giant) {
            this.giant = giant;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (!giant.isGiant() || giant.isAquatic() || giant.burrows() || giant.roams() || giant.isTame() || giant.getTarget() != null || dev.primordia.neoforge.tribe.TribeGiants.charmed(giant)) return false;
            if (giant.getRandom().nextInt(40) != 0) return false;
            return pickAndGo();
        }

        private boolean pickAndGo() {
            var random = giant.getRandom();
            if (Float.isNaN(giant.giantHeading)) giant.giantHeading = random.nextFloat() * 360;
            for (int attempt = 0; attempt < 4; attempt++) {
                giant.giantHeading += (random.nextFloat() - 0.5f) * 50; // a slow wander off a straight line
                double rad = Math.toRadians(giant.giantHeading);
                double dist = 20 + random.nextDouble() * 20;
                int x = (int) Math.floor(giant.getX() - Math.sin(rad) * dist), z = (int) Math.floor(giant.getZ() + Math.cos(rad) * dist);
                if (!giant.level().hasChunkAt(new BlockPos(x, 0, z))) { giant.giantHeading += 180; continue; }
                if (!dev.primordia.neoforge.tribe.TribeGiants.clear((ServerLevel) giant.level(), giant.getX(), giant.getZ(), x + 0.5, z + 0.5)) { giant.giantHeading += 60 + random.nextFloat() * 120; continue; }
                int y = giant.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                if (!giant.level().getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) { giant.giantHeading += 90 + random.nextFloat() * 180; continue; }
                if (giant.getNavigation().moveTo(x + 0.5, y, z + 0.5, 0.8)) return true;
                giant.giantHeading += 90 + random.nextFloat() * 180;
            }
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            return !giant.getNavigation().isDone() && giant.getTarget() == null;
        }

        @Override
        public void stop() {
            giant.getNavigation().stop();
        }
    }

    /**
     * How the Burrowing Giant gets about when nobody is fighting it: it sinks into the floor, a mound and a rumble run over
     * to another part of the caves, and it comes up there. It is at the other end from the moment it is out of sight, so
     * whatever breaks this off leaves it standing on a floor and never in the rock.
     */
    public static final class UnderGoal extends Goal {
        private final CreatureEntity giant;
        private BlockPos to;
        private Vec3 from;
        private int ticks, rises;

        public UnderGoal(CreatureEntity giant) {
            this.giant = giant;
            setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            if (!giant.burrows() || giant.isTame() || giant.getTarget() != null || !giant.onGround() || giant.isNoAi() || giant.combatPhase() != dev.primordia.core.companion.MoveRules.Phase.NONE) return false;
            if (giant.getRandom().nextInt(GiantRules.UNDER_EVERY / 2) != 0) return false; // asked every other tick
            return under();
        }

        private boolean under() {
            to = hall((ServerLevel) giant.level(), giant.blockPosition(), GiantRules.UNDER_MIN, GiantRules.UNDER_MAX);
            return to != null;
        }

        /** For tests: it goes now. */
        public boolean now() {
            if (!under()) return false;
            start();
            return true;
        }

        @Override
        public void start() {
            ticks = 0;
            from = giant.position();
            rises = GiantRules.UNDER_SINKS + (int) (from.distanceTo(Vec3.atBottomCenterOf(to)) / GiantRules.UNDER_SPEED);
            giant.getNavigation().stop();
        }

        @Override
        public boolean canContinueToUse() { return to != null && ticks < rises + GiantRules.UNDER_RISES && giant.getTarget() == null; }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            if (to == null || !(giant.level() instanceof ServerLevel level)) return;
            ticks++;
            giant.setDeltaMovement(0, Math.min(0, giant.getDeltaMovement().y), 0);
            Vec3 end = Vec3.atBottomCenterOf(to);
            if (ticks == GiantRules.UNDER_SINKS) {
                if (!fits(level, to)) { // somebody has built there meanwhile
                    to = null;
                    return;
                }
                burst(level, from);
                giant.setInvisible(true);
                giant.moveTo(end.x, end.y, end.z, giant.getRandom().nextFloat() * 360, 0);
            }
            Vec3 at = ticks < GiantRules.UNDER_SINKS ? from : from.lerp(end, Math.min(1, (double) (ticks - GiantRules.UNDER_SINKS) / Math.max(1, rises - GiantRules.UNDER_SINKS)));
            if (ticks % 5 == 0) {
                level.playSound(null, at.x, at.y, at.z, PrimordiaSounds.CHARGE_PAW.get(), SoundSource.HOSTILE, 1.6f, 0.4f);
                dust(level, ticks < rises ? at : end, 12);
                shake(level, at);
            }
            if (ticks == rises) {
                giant.setInvisible(false);
                burst(level, end);
            }
        }

        private static void dust(ServerLevel level, Vec3 at, int n) {
            BlockPos floor = BlockPos.containing(at).below();
            var ground = level.getBlockState(floor);
            if (!ground.isAir()) level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, ground), at.x, at.y + 0.1, at.z, n, 0.9, 0.1, 0.9, 0.1);
        }

        private static void burst(ServerLevel level, Vec3 at) {
            dust(level, at, 80);
            level.playSound(null, at.x, at.y, at.z, PrimordiaSounds.STOMP.get(), SoundSource.HOSTILE, 2.0f, 0.6f);
            shake(level, at);
        }

        @Override
        public void stop() {
            giant.setInvisible(false);
            to = null;
        }
    }

    /** The Drifting Giant's slow loop in the open sea, round where it came. It keeps to deep water. */
    public static final class DriftGoal extends Goal {
        private final CreatureEntity giant;

        public DriftGoal(CreatureEntity giant) {
            this.giant = giant;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return giant.isGiant() && giant.isAquatic() && giant.getTarget() == null && giant.isInWater() && !giant.isNoAi();
        }

        @Override
        public void tick() {
            if (!giant.getNavigation().isDone() || !dev.primordia.neoforge.util.Ticks.every(giant, 10)) return;
            var data = giant.getPersistentData();
            if (!data.contains(LOOP)) data.putLong(LOOP, giant.blockPosition().asLong());
            BlockPos middle = BlockPos.of(data.getLong(LOOP));
            double angle = GiantRules.next(giant.getX() - middle.getX(), giant.getZ() - middle.getZ());
            // Over a shoal the loop is cut short.
            for (double r = GiantRules.LOOP; r >= GiantRules.LOOP / 4; r -= GiantRules.LOOP / 4) {
                int x = (int) Math.floor(middle.getX() + Math.cos(angle) * r), z = (int) Math.floor(middle.getZ() + Math.sin(angle) * r);
                if (!giant.level().hasChunkAt(new BlockPos(x, 0, z))) continue;
                BlockPos top = new BlockPos(x, giant.level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
                if (!deep((ServerLevel) giant.level(), top, GiantRules.SEA_DEPTH_ROUND)) continue;
                if (giant.getNavigation().moveTo(x + 0.5, top.getY() - GiantRules.SEA_DRAUGHT, z + 0.5, GiantRules.LOOP_PACE)) return;
            }
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void stop() { giant.getNavigation().stop(); }
    }

    // ---- reward --------------------------------------------------------------------------------------------

    /** A giant felled by a player or their pack: DNA, a part sample you don't have, and bones. */
    public static void felled(ServerPlayer player, CreatureEntity giant) {
        felled(player, giant, true);
    }

    /** As above; one a Pit Snare killed outright pays no DNA ({@code pays} false), only what it leaves. */
    static void felled(ServerPlayer player, CreatureEntity giant, boolean pays) {
        reward(player, giant, pays);
        int bones = GiantRules.BONES_MIN + giant.getRandom().nextInt(GiantRules.BONES_MAX - GiantRules.BONES_MIN + 1);
        giant.spawnAtLocation(new ItemStack(Items.BONE, bones));
        giant.spawnAtLocation(new ItemStack(Items.BONE_BLOCK, 2));
        player.serverLevel().playSound(null, giant.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
        if (pays || dev.primordia.neoforge.tribe.ChiefPowers.tookGiant(giant)) dev.primordia.neoforge.tribe.TribeGiants.felled(player, giant);
    }

    /** Everyone who has fought it and is still near, evolved players only: whoever struck last is not the only one paid. */
    static List<ServerPlayer> hunters(CreatureEntity giant) {
        return giant.recovery().fighters().keySet().stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast)
                .filter(p -> !p.isRemoved() && p.level() == giant.level() && p.distanceToSqr(giant) <= GiantRules.LEAVE_RANGE * GiantRules.LEAVE_RANGE && dev.primordia.neoforge.form.Forms.isEvolved(p)).toList();
    }

    /** What one of its hunters gets for themselves. */
    static void reward(ServerPlayer player, CreatureEntity giant, boolean pays) {
        dev.primordia.neoforge.data.Journals.note(player, dev.primordia.core.journal.Chronicle.Kind.BEAST, giant.getName().getString(), "giant");
        if (pays) Progression.giveDna(player, GiantRules.DNA, "felled the " + giant.getName().getString());
        List<String> parts = giant.genome().map(g -> g.parts().stream().map(p -> p.partId()).toList()).orElse(List.of());
        for (String id : Goals.missingParts(player, parts, GiantRules.SAMPLES, giant.getRandom())) dev.primordia.neoforge.progress.Samples.give(player, id, giant);
        dev.primordia.neoforge.weapon.GiantBones.give(player, giant.getName().getString());
        Notify.event(player, "creature", "progress.giants.felled", giant.getName().getString());
    }

    /** Cleared between game tests. */
    static void reset() {
        dev.primordia.neoforge.clock.WorldClock.cooldowns().clearKind(SIGHTING_COOLDOWN);
    }
}
