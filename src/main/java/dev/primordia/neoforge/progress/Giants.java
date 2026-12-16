package dev.primordia.neoforge.progress;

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
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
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
 * Roaming giants (see {@link GiantRules}): now and then a giant of a local species wanders in near a player. It
 * roams for a few days, tramples plants and leaves in its way, rears up and slams the ground when something comes
 * close, and leaves DNA, a part sample and bones when felled. Kindred players can calm one for a while with
 * Lullaby Call, and players Allied with its species may walk beside it.
 */
public final class Giants {
    private Giants() {}

    /** The game time a giant appeared, in its persistent data, so its days survive a reload. */
    public static final String BORN = "PrimordiaGiantBorn";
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
                        c.getSource().sendFailure(Component.literal("No open dry ground 48 to 80 blocks away for a giant."));
                        return 0;
                    }
                    c.getSource().sendSuccess(() -> Component.literal("A " + g.getName().getString() + " appeared at "
                            + g.blockPosition().toShortString() + "."), true);
                    return 1;
                })));
    }

    // ---- appearing -----------------------------------------------------------------------------------------

    /** Every goal tick (40 ticks) per player; rolls for a giant once every {@link GiantRules#CHECK_TICKS}. */
    static void playerTick(ServerPlayer player) {
        if (player.tickCount % GiantRules.CHECK_TICKS != 0) return;
        if (!PrimordiaConfig.get(PrimordiaConfig.ROAMING_GIANTS)) return;
        ServerLevel level = player.serverLevel();
        boolean creature = dev.primordia.core.stage.Stage.CREATURE.equals(dev.primordia.neoforge.stage.Stages.current(player))
                && dev.primordia.neoforge.form.Forms.isEvolved(player) && !player.isCreative();
        boolean cooling = dev.primordia.neoforge.clock.WorldClock.cooldownLeft(player.server, SIGHTING_COOLDOWN, player.getUUID()) > 0;
        if (!GiantRules.shouldSpawn(Evolution.get(player).level(), level.dimension() == Level.OVERWORLD, creature,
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
     * Brings a giant in somewhere 48 to 80 blocks from the player, on dry land, and tells nearby players which way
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
            if (!suitable(level, pos)) continue;
            CreatureEntity giant = spawnAt(level, pos);
            if (giant == null) return null;
            dev.primordia.neoforge.clock.WorldClock.tryCooldown(player.server, SIGHTING_COOLDOWN, player.getUUID(), GiantRules.PLAYER_COOLDOWN_TICKS);
            announce(level, giant);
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
        giant.getPersistentData().putLong(BORN, level.getGameTime());
        level.addFreshEntity(giant);
        return giant;
    }

    /** "The ground trembles. A Giant Mossback roams to the north-east." for players within earshot. */
    static void announce(ServerLevel level, CreatureEntity giant) {
        double range = GiantRules.SPAWN_MAX * 1.5;
        for (ServerPlayer p : level.getPlayers(p -> p.distanceToSqr(giant) <= range * range)) {
            String way = GiantRules.direction(giant.getX() - p.getX(), giant.getZ() - p.getZ());
            p.sendSystemMessage(Component.literal("The ground trembles. A " + giant.getName().getString() + " roams to the " + way + ".")
                    .withStyle(ChatFormatting.DARK_PURPLE));
            p.playNotifySound(SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 0.7f, 0.45f);
            Net.send(p, CombatFeedbackPayload.shake(0.35));
        }
    }

    // ---- roaming and fighting ------------------------------------------------------------------------------

    /** Every server tick for each giant. */
    public static void tick(CreatureEntity giant) {
        if (!(giant.level() instanceof ServerLevel level)) return;
        stompTick(giant, level);
        if (giant.tickCount % GiantRules.STEP_TICKS == 0 && giant.getDeltaMovement().horizontalDistanceSqr() > 4e-4) step(giant, level);
        if (giant.tickCount % 10 == 0) trample(giant, level);
        if (giant.tickCount % 100 == 0) maybeLeave(giant, level);
    }

    /** A heavy footstep, felt by players nearby. */
    static void step(CreatureEntity giant, ServerLevel level) {
        level.playSound(null, giant.blockPosition(), SoundEvents.RAVAGER_STEP, SoundSource.HOSTILE, 2.0f, 0.5f);
        for (ServerPlayer p : level.getPlayers(p -> p.distanceToSqr(giant) <= GiantRules.TREMOR_RANGE * GiantRules.TREMOR_RANGE)) {
            double s = GiantRules.shake(GiantRules.STEP_SHAKE, p.distanceTo(giant), GiantRules.TREMOR_RANGE);
            if (s > 0.02) Net.send(p, CombatFeedbackPayload.shake(s));
        }
    }

    /** Rears up when its target comes close, then slams the ground and throws everything around it. */
    static void stompTick(CreatureEntity giant, ServerLevel level) {
        if (giant.giantStompWindup > 0) {
            giant.getNavigation().stop();
            if (--giant.giantStompWindup == 0) {
                giant.setWindingUp(false);
                slam(giant, level);
            }
            return;
        }
        if (giant.giantStompCooldown > 0) { giant.giantStompCooldown--; return; }
        LivingEntity t = giant.getTarget();
        if (t == null || !t.isAlive() || giant.isCalm()) return;
        if (giant.distanceTo(t) > giant.getBbWidth() / 2 + GiantRules.STOMP_TRIGGER) return;
        giant.giantStompCooldown = GiantRules.STOMP_COOLDOWN_TICKS;
        giant.giantStompWindup = GiantRules.STOMP_WINDUP_TICKS;
        giant.setWindingUp(true);
        giant.setDeltaMovement(giant.getDeltaMovement().add(0, 0.35, 0));
        giant.hurtMarked = true;
        giant.playSound(SoundEvents.RAVAGER_ROAR, 2.0f, 0.55f);
    }

    /** The slam: hurts and lifts everything in reach except other giants, with dust and a strong shake. */
    static void slam(CreatureEntity giant, ServerLevel level) {
        double r = GiantRules.STOMP_RADIUS + giant.getBbWidth() / 2;
        float dmg = (float) (giant.getAttributeValue(Attributes.ATTACK_DAMAGE) * GiantRules.STOMP_DAMAGE);
        AABB area = giant.getBoundingBox().inflate(GiantRules.STOMP_RADIUS, 1.5, GiantRules.STOMP_RADIUS);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, e -> e != giant && e.isAlive()
                && !(e instanceof CreatureEntity c && c.isGiant()) && !e.isSpectator()
                && !(e instanceof ServerPlayer sp && sp.isCreative()))) {
            double d = e.distanceTo(giant);
            if (d > r) continue;
            if (!e.onGround() && e.getY() > giant.getY() + 1.5) continue; // jumped clear
            e.hurt(giant.damageSources().mobAttack(giant), dmg);
            Vec3 away = e.position().subtract(giant.position()).multiply(1, 0, 1);
            away = away.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : away.normalize();
            double resist = 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            e.setDeltaMovement(e.getDeltaMovement().add(away.x * GiantRules.STOMP_PUSH * resist, GiantRules.STOMP_LIFT * resist, away.z * GiantRules.STOMP_PUSH * resist));
            e.hurtMarked = true;
        }
        var ground = level.getBlockState(giant.blockPosition().below());
        if (!ground.isAir()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), giant.getX(), giant.getY() + 0.1, giant.getZ(),
                    80, r / 2, 0.1, r / 2, 0.2);
        }
        level.sendParticles(ParticleTypes.EXPLOSION, giant.getX(), giant.getY() + 0.3, giant.getZ(), 4, r / 3, 0.1, r / 3, 0);
        level.playSound(null, giant.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.6f, 0.55f);
        for (ServerPlayer p : level.getPlayers(p -> p.distanceToSqr(giant) <= GiantRules.STOMP_SHAKE_RANGE * GiantRules.STOMP_SHAKE_RANGE)) {
            double s = GiantRules.shake(GiantRules.STOMP_SHAKE, p.distanceTo(giant), GiantRules.STOMP_SHAKE_RANGE);
            if (s > 0.02) Net.send(p, CombatFeedbackPayload.shake(s));
        }
    }

    /**
     * Pushes through undergrowth: breaks leaves, plants and snow inside its body (never logs, stone or anything
     * built). Off when mobGriefing is off, and never inside claimed land.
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
            boolean soft = state.is(BlockTags.LEAVES) || (state.canBeReplaced() && !state.is(BlockTags.FIRE));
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
            if (!giant.isGiant() || giant.isTame() || giant.getTarget() != null || giant.giantStompWindup > 0) return false;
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
            return !giant.getNavigation().isDone() && giant.getTarget() == null && giant.giantStompWindup == 0;
        }

        @Override
        public void stop() {
            giant.getNavigation().stop();
        }
    }

    // ---- reward --------------------------------------------------------------------------------------------

    /** A giant felled by a player or their pack: DNA, a part sample you don't have, and bones. */
    public static void felled(ServerPlayer player, CreatureEntity giant) {
        Progression.giveDna(player, GiantRules.DNA, "felled the " + giant.getName().getString());
        List<String> parts = giant.genome().map(g -> g.parts().stream().map(p -> p.partId()).toList()).orElse(List.of());
        for (String id : Goals.missingParts(player, parts, GiantRules.SAMPLES, giant.getRandom())) giant.spawnAtLocation(GeneticSampleItem.of(id));
        int bones = GiantRules.BONES_MIN + giant.getRandom().nextInt(GiantRules.BONES_MAX - GiantRules.BONES_MIN + 1);
        giant.spawnAtLocation(new ItemStack(Items.BONE, bones));
        giant.spawnAtLocation(new ItemStack(Items.BONE_BLOCK, 2));
        player.serverLevel().playSound(null, giant.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0f, 0.8f);
        player.sendSystemMessage(Component.literal("You felled the " + giant.getName().getString() + "!").withStyle(ChatFormatting.GOLD));
    }

    /** Cleared between game tests. */
    static void reset() {
        dev.primordia.neoforge.clock.WorldClock.cooldowns().clearKind(SIGHTING_COOLDOWN);
    }
}
