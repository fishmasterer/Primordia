package dev.primordia.neoforge.stage;

import dev.primordia.core.stage.Stage;
import dev.primordia.core.tidepool.TidePoolRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownHallBlockEntity;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.tidepool.TidePool;
import dev.primordia.neoforge.tribe.TotemBlock;
import dev.primordia.neoforge.tribe.TotemBlockEntity;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Optional;

/**
 * Debug (op): {@code /primordia skip <stage>} drops a player straight into a stage, set up so it can be played at
 * once. {@code tide_pool}: a fresh Spawnling in water by the player (a small pool is dug if there is none).
 * {@code creature}: hatched on land. {@code tribe}: the creature stage done and a tribe founded on the spot, with a
 * Nest and Totem placed. {@code civilization}: all of that, the tribe stage done, and a town founded at a Town Hall
 * placed by the Totem. Each step runs the real code (crawl ashore, Tribes.found, Towns.found), so what follows plays
 * the normal way.
 */
public final class StageSkip {
    private StageSkip() {}

    public static final List<String> TARGETS = List.of(Stage.TIDE_POOL, Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION);

    public static int run(ServerPlayer p, String target) {
        int want = Stage.order(target), now = Forms.isEvolved(p) ? Stage.order(Stages.current(p)) : -1;
        if (!TARGETS.contains(target)) return fail(p, "Unknown stage " + target + ". Use one of " + String.join(", ", TARGETS) + ".");
        if (now >= want && !(Stage.TIDE_POOL.equals(target) && now <= Stage.order(Stage.CREATURE) && !Stages.leadsTribe(p)))
            return fail(p, "You are already in the " + Stages.current(p) + " stage. Use /primordia devolve first to start over.");
        return switch (target) {
            case Stage.TIDE_POOL -> tidePool(p);
            case Stage.CREATURE -> creature(p);
            case Stage.TRIBE -> tribe(p);
            default -> civilization(p);
        };
    }

    static int tidePool(ServerPlayer p) {
        if (Forms.isEvolved(p)) Forms.set(p, Optional.empty());
        ServerLevel level = p.serverLevel();
        if (TidePool.findPool(level, p.blockPosition()).isEmpty()) digPool(level, ground(level, p.blockPosition().offset(4, 0, 0)));
        if (!TidePool.startInSea(p, p.blockPosition())) return fail(p, "No water for a tide pool here.");
        return done(p, "Skipped to the Tide Pool stage.");
    }

    static int creature(ServerPlayer p) {
        if (!Forms.isEvolved(p)) NestBlock.hatch(p);
        if (Stages.isSpawnling(p)) {
            TidePool.set(p, TidePool.data(p).withGrowth(TidePoolRules.fullGrowth()));
            TidePool.crawlAshore(p);
        }
        if (!Stage.CREATURE.equals(Stages.current(p))) return fail(p, "Could not reach the creature stage.");
        p.getInventory().placeItemBackInInventory(new net.minecraft.world.item.ItemStack(Primordia.NEST_ITEM.get()));
        return done(p, "Skipped to the Creature stage. Here is a Nest to place.");
    }

    static int tribe(ServerPlayer p) {
        if (Stages.leadsTribe(p)) return 1;
        if (SkipToTribe.prepare(p) == 0) return 0;
        ServerLevel level = p.serverLevel();
        BlockPos nestPos = ground(level, p.blockPosition().offset(2, 0, 0));
        level.setBlockAndUpdate(nestPos, Primordia.NEST.get().defaultBlockState());
        if (level.getBlockEntity(nestPos) instanceof NestBlockEntity nest) nest.claim(p);
        BlockPos totemPos = ground(level, p.blockPosition().offset(-2, 0, 0));
        level.setBlockAndUpdate(totemPos, Primordia.TOTEM.get().defaultBlockState());
        level.setBlockAndUpdate(totemPos.above(), Primordia.TOTEM.get().defaultBlockState().setValue(TotemBlock.HALF, DoubleBlockHalf.UPPER));
        if (!(level.getBlockEntity(totemPos) instanceof TotemBlockEntity totem)) return fail(p, "Could not place the Totem.");
        totem.setPlacer(p.getUUID());
        if (Tribes.found(p, totem, "").isEmpty()) return fail(p, "The tribe could not be founded here (see the reason above). Try open land.");
        return done(p, "Skipped to the Tribe stage: your tribe is founded at the Totem beside you.");
    }

    static int civilization(ServerPlayer p) {
        if (!Stages.leadsTribe(p) && tribe(p) == 0) return 0;
        if (Stage.TRIBE.equals(Stages.current(p))) Stages.completeCurrent(p);
        if (!Towns.readyToFound(p)) return fail(p, "Could not finish the tribe stage.");
        ServerLevel level = p.serverLevel();
        BlockPos hallPos = ground(level, p.blockPosition().offset(0, 0, 3));
        level.setBlockAndUpdate(hallPos, Primordia.TOWN_HALL.get().defaultBlockState());
        if (!(level.getBlockEntity(hallPos) instanceof TownHallBlockEntity hall)) return fail(p, "Could not place the Town Hall.");
        hall.setPlacer(p.getUUID());
        if (Towns.found(p, hall, "").isEmpty()) return fail(p, "The town could not be founded here (see the reason above).");
        return done(p, "Skipped to the Civilization stage: your town is founded at the Town Hall beside you.");
    }

    /** The first open block above the ground at a column. */
    static BlockPos ground(ServerLevel level, BlockPos at) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
    }

    /** A 5x5, 3-deep pool of water centred on {@code top}, the open block above the ground. */
    static void digPool(ServerLevel level, BlockPos top) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 1; y <= 3; y++)
            level.setBlockAndUpdate(top.offset(x, -y, z), Blocks.WATER.defaultBlockState());
    }

    private static int fail(ServerPlayer p, String why) {
        dev.primordia.neoforge.util.Notify.bar(p, Component.literal(why).withStyle(ChatFormatting.RED));
        return 0;
    }

    private static int done(ServerPlayer p, String what) {
        dev.primordia.neoforge.util.Notify.event(p, "tribe", Component.literal(what).withStyle(ChatFormatting.GREEN));
        return 1;
    }
}
