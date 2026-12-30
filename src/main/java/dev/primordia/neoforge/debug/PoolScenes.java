package dev.primordia.neoforge.debug;

import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.StageSkip;
import dev.primordia.neoforge.tidepool.DriftFood;
import dev.primordia.neoforge.tidepool.DriftMorsel;
import dev.primordia.neoforge.tidepool.GlowMorsels;
import dev.primordia.neoforge.tidepool.MicroSwimmer;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The server's side of the pictures and films of a Spawnling and of a small creature: apart from the client, so that a game test can try each scene first. */
public final class PoolScenes {
    private PoolScenes() {}

    /** The top of a pool in the sky, half its width, and its depth. */
    public static final BlockPos AT = new BlockPos(400, 180, 400), WEED = AT.offset(0, -8, -1);
    public static final int HALF = 24, DEEP = 8;

    /** The scenes of the rewards, in order. */
    public enum Reward { BITES, SCHOOL, HUNTER, WEEDS, GLOW, STEP }

    /** Sets a scene up round the player, who faces its middle. What is to be eaten or hunted lies straight ahead. */
    public static void set(ServerPlayer p, Reward scene) {
        empty(p);
        ServerLevel level = p.serverLevel();
        switch (scene) {
            case BITES -> {
                p.setGameMode(GameType.SURVIVAL);
                p.setInvulnerable(true);
                to(p, 0, -6.5, -5);
                // Eleven bites in a line: two size-ups, the second of them the first growth step.
                for (int i = 0; i < 11; i++) food(p, false, Math.sin(i * 0.7) * 0.5, 0.35 + 0.15 * Math.sin(i), 1.6 + i * 0.9);
            }
            case SCHOOL -> {
                var body = Forms.genome(p).orElseThrow();
                List<PartPlacement> parts = new ArrayList<>(body.parts());
                parts.add(new PartPlacement("primordia:spikes_back", 0.5, 0, dev.primordia.core.anim.Vec3.ZERO, 1.0, false));
                p.setData(Primordia.FORM, Forms.get(p).withBody(Optional.of(body.withParts(parts))));
                to(p, TidePoolRules.growthFor(2) + 12, -6, -5);
                for (int i = 0; i < 6; i++) {
                    MicroSwimmer m = MicroSwimmer.create(level, p.position().add(Math.cos(i) * 1.2, 0.4 + 0.2 * (i % 3), 4 + Math.sin(i) * 1.2), Kind.GRAZER);
                    level.addFreshEntity(m);
                    if (i == 0) m.setHealth(1);
                }
            }
            case HUNTER -> {
                to(p, TidePoolRules.growthFor(1) + 40, -6, -5);
                MicroSwimmer m = MicroSwimmer.create(level, p.position().add(0.5, 0.2, 4.5), Kind.HUNTER);
                level.addFreshEntity(m);
                m.setTarget(p);
                for (int i = 0; i < 4; i++) level.addFreshEntity(MicroSwimmer.create(level, m.position().add(1.5 - i, 0.5, 1.5), Kind.GRAZER));
            }
            case WEEDS -> {
                to(p, TidePoolRules.growthFor(2) + 60, -7.4, -5);
                level.setBlock(WEED.below(), Blocks.SAND.defaultBlockState(), 2);
                level.setBlock(WEED, Blocks.SEAGRASS.defaultBlockState(), 2);
                food(p, false, 0, 0.5, 4.6);
            }
            case GLOW -> {
                to(p, TidePoolRules.growthFor(3) + 3, -5.5, -6);
                GlowMorsels.show(level, p.position().add(0.4, 0.8, 11));
            }
            case STEP -> {
                to(p, TidePoolRules.growthFor(4) - 6, -6, -5);
                food(p, true, 0, 0.4, 5);
            }
        }
    }

    /** A creature on land from here on, as small as any, among ferns and tall grass on flat ground at {@code feet}. */
    public static boolean smallCreature(ServerPlayer p, BlockPos feet) {
        ServerLevel level = p.serverLevel();
        for (int x = -9; x <= 9; x++) for (int z = -14; z <= 6; z++) {
            if (x == 0 && z == 0) continue;
            BlockPos at = feet.offset(x, 0, z);
            int pick = Math.floorMod(x * 31 + z * 17 + x * z, 7);
            level.setBlock(at.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            if (pick < 3) level.setBlock(at, Blocks.FERN.defaultBlockState(), 2);
            else if (pick < 5) {
                level.setBlock(at, Blocks.LARGE_FERN.defaultBlockState(), 2);
                level.setBlock(at.above(), Blocks.LARGE_FERN.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
            }
        }
        p.teleportTo(level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, Set.of(), 180, 4);
        p.setGameMode(GameType.SURVIVAL);
        p.setInvulnerable(true);
        return StageSkip.run(p, Stage.CREATURE) == 1;
    }

    private static void food(ServerPlayer p, boolean meat, double x, double y, double z) {
        DriftFood.spawn(p.serverLevel(), p.position().add(x, y, z), meat).setDeltaMovement(Vec3.ZERO);
    }

    public static void empty(ServerPlayer p) {
        AABB all = new AABB(AT).inflate(48);
        p.serverLevel().getEntitiesOfClass(MicroSwimmer.class, all).forEach(Entity::discard);
        p.serverLevel().getEntitiesOfClass(DriftMorsel.class, all).forEach(Entity::discard);
    }

    private static void to(ServerPlayer p, int growth, double y, double z) {
        TidePool.set(p, TidePool.data(p).withGrowth(growth));
        Forms.applyStats(p);
        p.refreshDimensions();
        Forms.sync(p);
        TidePool.syncProgress(p);
        p.teleportTo(p.serverLevel(), AT.getX() + 0.5, AT.getY() + y, AT.getZ() + z, Set.of(), 0, 0);
    }

    /** A box of sand with water in it, a flat middle, and ledges with weeds and coral that climb to a shore all round. */
    public static void dig(ServerLevel level) {
        // Sand needs something under it, or the floor of a pool in the sky falls out.
        for (BlockPos b : BlockPos.betweenClosed(AT.offset(-HALF - 6, -DEEP - 2, -HALF - 6), AT.offset(HALF + 6, -DEEP - 2, HALF + 6))) level.setBlock(b, Blocks.STONE.defaultBlockState(), 2);
        fill(level, HALF + 6, -DEEP - 1, 0, Blocks.SAND);
        fill(level, HALF, -DEEP, 0, Blocks.WATER);
        for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= HALF; z++) {
            double far = Math.hypot(x, z);
            int rise = (int) Math.round(Math.max(0, (far - 6) * 0.33 + 1.3 * Math.sin(x * 0.55) * Math.cos(z * 0.45 + 1))), pick = Math.floorMod(x * 31 + z * 17 + x * z, 23);
            rise = far < 5 ? 0 : Math.min(DEEP - 1, rise);
            for (int y = 0; y < rise; y++) level.setBlock(AT.offset(x, -DEEP + y, z), (pick < 4 ? Blocks.STONE : pick < 8 ? Blocks.GRAVEL : Blocks.SAND).defaultBlockState(), 2);
            if (far < 3) continue;
            BlockPos on = AT.offset(x, -DEEP + rise, z);
            if (pick % 5 == 0) level.setBlock(on, Blocks.SEAGRASS.defaultBlockState(), 2);
            else if (pick == 1 && rise < 5) level.setBlock(on, Blocks.TUBE_CORAL.defaultBlockState(), 2);
            else if (pick == 2 && rise < 5) level.setBlock(on, Blocks.FIRE_CORAL_FAN.defaultBlockState(), 2);
            else if (pick == 3 && far > 5) {
                int tall = DEEP - rise - 2;
                for (int y = 0; y < tall; y++) level.setBlock(on.above(y), (y == tall - 1 ? Blocks.KELP : Blocks.KELP_PLANT).defaultBlockState(), 2);
            }
        }
    }

    public static void fill(ServerLevel level, int half, int low, int high, net.minecraft.world.level.block.Block block) {
        for (BlockPos b : BlockPos.betweenClosed(AT.offset(-half, low, -half), AT.offset(half, high, half))) level.setBlock(b, block.defaultBlockState(), 2);
    }
}
