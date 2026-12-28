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
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;

import java.util.List;

/**
 * The camp's Firepit (brief T4, Spore's firepit): the tribe's hearth campfire beside the Totem. At dusk it takes
 * {@link TribeRules#FIRE_LOGS} logs from the stores and is stoked through the night: dawn meals cooked on it heal
 * {@link TribeRules#FIRE_MEAL} times as much. Without logs it still burns as the hearth always has (members light it,
 * and lit fires keep night prowlers off), only the meal bonus is lost; so a tribe from before the firepit loses nothing.
 * A camp with no campfire near its Totem gets one beside it at the first dusk with logs.
 */
public final class Firepit {
    private Firepit() {}

    /** Whether the tribe's firepit is stoked now (fed at this dusk or the one before). */
    public static boolean lit(MinecraftServer server, Tribe t) {
        return TribeRoles.work(server, t).gear().lit(WorldClock.day(server));
    }

    /** Dusk: feed the fire from the stores, or let it go out. Runs with the dusk meal, while the chief is on. */
    static void dusk(MinecraftServer server, ServerLevel level, Tribe t) {
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        boolean sea = SeaCamp.at(level, t), fed = sea || takeLogs(TribeHuts.stores(level, t), TribeRules.FIRE_LOGS); // a vent needs no logs
        data.put(w.withGear(w.gear().withFueled(fed ? WorldClock.day(server) : -1)));
        BlockPos hearth = TribeLife.hearth(level, t);
        if (fed && !burns(level, hearth, sea)) hearth = build(level, t);
        if (fed) {
            TribeLife.light(level, hearth);
            return;
        }
        // Said once, when a stoked fire first goes without, so a tribe that never stocks logs hears nothing nightly.
        ServerPlayer chief = server.getPlayerList().getPlayer(t.chief());
        if (chief != null && w.gear().fueled() >= 0) Notify.news(chief, Notify.Tone.HINT, "tribe.firepit.out", t.name(), TribeRules.FIRE_LOGS);
    }

    /** For tests: dusk comes for this tribe's firepit. */
    public static void forTestsDusk(MinecraftServer server, ServerLevel level, Tribe t) {
        dusk(server, level, t);
    }

    /** How many logs the stores hold. */
    static int logs(List<Container> stores) {
        int have = 0;
        for (Container c : stores)
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(ItemTags.LOGS)) have += c.getItem(i).getCount();
        return have;
    }

    /** Takes {@code n} logs from the stores if they hold that many; takes nothing otherwise. */
    static boolean takeLogs(List<Container> stores, int n) {
        if (logs(stores) < n) return false;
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

    /** The fire a tribe is founded at: the campfire by its Totem, or a new one toward {@code side}, burning. */
    static void first(ServerLevel level, Tribe t, Direction side) {
        TribeLife.forgetHearth(t);
        BlockPos at = TribeLife.hearth(level, t);
        if (!burns(level, at, SeaCamp.at(level, t))) at = build(level, t, side);
        TribeLife.light(level, at);
    }

    private static boolean burns(ServerLevel level, BlockPos at, boolean sea) { return sea ? SeaCamp.hearth(level, at) : level.getBlockState(at).getBlock() instanceof CampfireBlock; }

    static BlockPos build(ServerLevel level, Tribe t) { return build(level, t, null); }

    /** Sets a campfire beside the Totem on open ground: well before it toward {@code side} if there is one, or the first free spot two to three blocks out. */
    private static BlockPos build(ServerLevel level, Tribe t, @javax.annotation.Nullable Direction side) {
        BlockPos totem = Tribes.totemPos(t);
        List<BlockPos> spots = new java.util.ArrayList<>();
        if (side != null) for (int r = CampLand.FIRE_OUT; r >= 2; r--) spots.add(totem.relative(side, r));
        CampLand.front(level, t).ifPresent(d -> spots.add(totem.relative(d, CampLand.FIRE_OUT))); // before the pole, where the camp's paths meet
        for (int r = 2; r <= 3; r++) for (Direction d : Direction.Plane.HORIZONTAL) spots.add(totem.relative(d, r));
        boolean sea = SeaCamp.at(level, t);
        for (BlockPos p : spots) {
                for (int dy = 1; dy >= -1; dy--) {
                    BlockPos at = p.above(dy);
                    if (sea) {
                        if (!SeaCamp.open(level, at)) continue;
                        TribeLife.forgetHearth(t);
                        return at;
                    }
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
