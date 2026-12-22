package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.List;

/**
 * The camp's Firepit (brief T4, Spore's firepit): the tribe's hearth campfire beside the Totem. At dusk it takes
 * {@link TribeRules#FIRE_LOGS} logs from the stores and burns through the night; without them it goes out and nobody
 * can light it until the next dusk with logs. While it burns, dawn meals heal {@link TribeRules#FIRE_MEAL} times as
 * much. A camp with no campfire near its Totem gets one beside it at the first dusk with logs.
 */
public final class Firepit {
    private Firepit() {}

    /** Whether the tribe's firepit burns now (fed at this dusk or the one before). */
    public static boolean lit(MinecraftServer server, Tribe t) {
        return TribeRoles.work(server, t).gear().lit(WorldClock.day(server));
    }

    /** Dusk: feed the fire from the stores, or let it go out. Runs with the dusk meal, while the chief is on. */
    static void dusk(MinecraftServer server, ServerLevel level, Tribe t) {
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        boolean fed = takeLogs(TribeHuts.stores(level, t), TribeRules.FIRE_LOGS);
        data.put(w.withGear(w.gear().withFueled(fed ? WorldClock.day(server) : -1)));
        BlockPos hearth = TribeLife.hearth(level, t);
        if (fed && !(level.getBlockState(hearth).getBlock() instanceof CampfireBlock)) hearth = build(level, t);
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (fed) {
            TribeLife.light(level, hearth);
            return;
        }
        BlockState s = level.getBlockState(hearth);
        if (s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT)) {
            level.setBlock(hearth, s.setValue(BlockStateProperties.LIT, false), 11);
            level.playSound(null, hearth, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6f, 1.0f);
        }
        if (chief != null) Notify.news(chief, Notify.Tone.HINT, "tribe.firepit.out", t.name(), TribeRules.FIRE_LOGS);
    }

    /** For tests: dusk comes for this tribe's firepit. */
    public static void forTestsDusk(MinecraftServer server, ServerLevel level, Tribe t) {
        dusk(server, level, t);
    }

    /** Takes {@code n} logs from the stores if they hold that many; takes nothing otherwise. */
    static boolean takeLogs(List<Container> stores, int n) {
        int have = 0;
        for (Container c : stores)
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(ItemTags.LOGS)) have += c.getItem(i).getCount();
        if (have < n) return false;
        int left = n;
        for (Container c : stores)
            for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
                ItemStack st = c.getItem(i);
                if (!st.is(ItemTags.LOGS)) continue;
                int take = Math.min(left, st.getCount());
                st.shrink(take);
                left -= take;
                c.setChanged();
            }
        return true;
    }

    /** Sets a campfire beside the Totem on open ground, the first free spot two to three blocks out. */
    static BlockPos build(ServerLevel level, Tribe t) {
        BlockPos totem = Tribes.totemPos(t);
        for (int r = 2; r <= 3; r++)
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos p = totem.relative(d, r);
                for (int dy = 1; dy >= -1; dy--) {
                    BlockPos at = p.above(dy);
                    if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
                            && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
                        level.setBlock(at, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), 11);
                        TribeLife.forgetHearth(t);
                        return at;
                    }
                }
            }
        return TribeLife.hearth(level, t);
    }
}
