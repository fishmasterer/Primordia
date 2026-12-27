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
        boolean roamed = (dev.primordia.core.stage.Stage.CREATURE.equals(stage) || dev.primordia.core.stage.Stage.CIVILIZATION.equals(stage))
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
     * Brings a giant in somewhere 48 to 80 blocks from the player, on dry land or in the open sea, and tells nearby players which way
     * the ground is shaking. Returns the giant, or null if there was no good spot.
     */
    @Nullable
    public static CreatureEntity spawnNear(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var random = level.getRandom();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = GiantRules.SPAWN_MIN + random.nextDouble() * (GiantRules.SPAWN_MAX - GiantRules.SPAWN_MIN);
            int x = (int) Math.floor(player.getX() + Math.cos(angle) * dist), z = (int) Math.floor(player.getZ() + Math.sin(angle) * dist);
            if (!level.hasChunkAt(new BlockPos(x, 0, z))) continue;
            BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            boolean sea = openSea(level, pos.below());
            if (!sea && !suitable(level, pos)) continue;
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
        CreatureEntity giant = Primordia.CREATURE.get().create(level);
        if (giant == null) return null;
        var biome = level.getBiome(pos);
        String id = dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeId(biome);
        // Asked for by hand where no drifters live, it is the open ocean's.
        var niches = new java.util.ArrayList<>(dev.primordia.core.wild.spawn.Habitats.resolve(id, dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeTags(biome)).niches());
        var ocean = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).getHolderOrThrow(net.minecraft.world.level.biome.Biomes.OCEAN);
        niches.addAll(dev.primordia.core.wild.spawn.Habitats.resolve("minecraft:ocean", dev.primordia.neoforge.wild.spawn.SpawnProbe.biomeTags(ocean)).niches());
        var niche = niches.stream().filter(n -> n.id().equals(GiantRules.DRIFTERS)).findFirst().orElse(null);
        if (niche == null) return null;
        Genome design = WildSpawns.designForNiche(level, id, biome, niche);
        dev.primordia.neoforge.species.SpeciesRegistry.get(level.getServer()).ensureWild(design, design.name());
        giant.setGenome(design);
        var mark = new dev.primordia.neoforge.wild.spawn.WildMark(level.getRandom().nextLong() | 1, niche.id(), niche.context(), level.getGameTime(), niche.rhythm());
        mark.amphibious = true;
        giant.setWildMark(mark);
        giant.setRank(StageGoals.Rank.GIANT);
        giant.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        giant.getPersistentData().putLong(BORN, level.getGameTime());
        giant.getPersistentData().putLong(LOOP, pos.asLong());
        level.addFreshEntity(giant);
        return giant;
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
            if (giant.tickCount % 20 == 0) dev.primordia.neoforge.civ.vehicle.GiantSongs.second(giant, level);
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
        for (ServerPlayer p : level.getPlayers(p -> p.distanceToSqr(giant) <= GiantRules.TREMOR_RANGE * GiantRules.TREMOR_RANGE)) {
            double s = GiantRules.shake(GiantRules.STEP_SHAKE, p.distanceTo(giant), GiantRules.TREMOR_RANGE);
            if (s > 0.02) Net.send(p, CombatFeedbackPayload.shake(s));
        }
    }

    /**
     * Pushes through undergrowth like a vanilla ravager: breaks leaves and soft plants inside its body (never logs,
     * stone or anything built). Off when mobGriefing is off, and never inside claimed land.
     */
    static void trample(CreatureEntity giant, ServerLevel level) {
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        if (giant.getDeltaMovement().horizontalDistanceSqr() < 1e-4 && giant.getNavigation().isDone()) return;
        AABB box = giant.getBoundingBox().inflate(0.4, 0, 0.4);
        int broken = 0;
        for (BlockPos pos : BlockPos.betweenClosed((int) Math.floor(box.minX), (int) Math.floor(box.minY), (int) Math.floor(box.minZ),
                (int) Math.floor(box.maxX), (int) Math.floor(box.maxY), (int) Math.floor(box.maxZ))) {
            var state = level.getBlockState(pos);
            if (state.isAir() || !state.getFluidState().isEmpty()) continue;
            boolean soft = state.is(BlockTags.LEAVES) || (state.canBeReplaced() && !state.is(BlockTags.FIRE) && !state.is(BlockTags.SNOW));
            if (!soft) continue;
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
            if (!giant.isGiant() || giant.isAquatic() || giant.roams() || giant.isTame() || giant.getTarget() != null || dev.primordia.neoforge.civ.vehicle.GiantSongs.town(giant) != null) return false;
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
        dev.primordia.neoforge.data.Journals.note(player, dev.primordia.core.journal.Chronicle.Kind.BEAST, giant.getName().getString(), "giant");
        if (pays) Progression.giveDna(player, GiantRules.DNA, "felled the " + giant.getName().getString());
        List<String> parts = giant.genome().map(g -> g.parts().stream().map(p -> p.partId()).toList()).orElse(List.of());
        for (String id : Goals.missingParts(player, parts, GiantRules.SAMPLES, giant.getRandom())) dev.primordia.neoforge.progress.Samples.give(player, id, giant);
        int bones = GiantRules.BONES_MIN + giant.getRandom().nextInt(GiantRules.BONES_MAX - GiantRules.BONES_MIN + 1);
        giant.spawnAtLocation(new ItemStack(Items.BONE, bones));
        giant.spawnAtLocation(new ItemStack(Items.BONE_BLOCK, 2));
        player.serverLevel().playSound(null, giant.blockPosition(), PrimordiaSounds.GOAL_COMPLETE.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
        Notify.event(player, "creature", "progress.giants.felled", giant.getName().getString());
    }

    /** Cleared between game tests. */
    static void reset() {
        dev.primordia.neoforge.clock.WorldClock.cooldowns().clearKind(SIGHTING_COOLDOWN);
    }
}
