package dev.primordia.neoforge.test;

import com.mojang.logging.LogUtils;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.SkipToTribe;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.Optional;

/** The world side of the pictures of bodies for jobs ({@code -Pshots=bodies}), apart from the client so that a game test can run it first. */
public final class JobBodyScene {
    private JobBodyScene() {}

    /** Out of whatever came before: in the Overworld, leading no tribe. */
    public static void leave(ServerPlayer p) {
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        if (p.level() != p.server.overworld()) {
            BlockPos home = p.server.overworld().getSharedSpawnPos();
            p.teleportTo(p.server.overworld(), home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5, 180, 0);
        }
        Tribes.ledBy(p).ifPresent(old -> Tribes.disband(p.server, old));
    }

    /** A Nest and a Totem side by side, and a tribe there: further off each time the ground is refused. */
    public static Optional<BlockPos> found(ServerPlayer p) {
        SkipToTribe.prepare(p);
        if (!Stage.TRIBE.equals(Forms.get(p).stage()) && !Stage.CREATURE.equals(Forms.get(p).stage())) p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.CREATURE));
        var level = p.serverLevel();
        BlockPos from = p.blockPosition();
        for (int go = 0; go < 16; go++) {
            BlockPos here = from.offset(350 * go, 0, 120 * go);
            level.getChunk(here.getX() >> 4, here.getZ() >> 4);
            here = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here);
            p.teleportTo(level, here.getX() + 0.5, here.getY(), here.getZ() + 0.5, 180, 0);
            BlockPos nest = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.offset(2, 0, -2));
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.offset(-2, 0, -2));
            // Level ground only: the chief's own body needs the Nest within reach, and an empty column is no ground at all.
            if (Math.min(nest.getY(), at.getY()) <= level.getMinBuildHeight() || Math.abs(nest.getY() - at.getY()) > 1 || Math.abs(nest.getY() - here.getY()) > 1) continue;
            level.setBlockAndUpdate(nest, Primordia.NEST.get().defaultBlockState());
            if (level.getBlockEntity(nest) instanceof NestBlockEntity b) b.claim(p);
            level.setBlockAndUpdate(at, Primordia.TOTEM.get().defaultBlockState());
            level.setBlockAndUpdate(at.above(), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
            if (level.getBlockEntity(at) instanceof TotemBlockEntity be) {
                be.setPlacer(p.getUUID());
                var no = Tribes.foundingRefusal(p, be);
                if (no.isEmpty() && Tribes.found(p, be, "Bramble Tribe").isPresent()) {
                    LogUtils.getLogger().info("Body shots: a tribe at {}", at);
                    return Optional.of(at);
                }
                LogUtils.getLogger().info("Body shots: no tribe at {}: {}", at, no);
            }
            for (BlockPos b : new BlockPos[]{at.above(), at, nest}) level.removeBlock(b, false);
        }
        LogUtils.getLogger().error("Body shots: no ground for a tribe");
        return Optional.empty();
    }
}
