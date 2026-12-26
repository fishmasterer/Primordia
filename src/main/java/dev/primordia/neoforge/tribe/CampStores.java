package dev.primordia.neoforge.tribe;

import dev.primordia.core.faction.Side;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A rival camp's barrels are its stores. As in Spore's tribal stage, raiding them is theft: taking items out by hand
 * (counted when the barrel is closed) or breaking a stocked barrel costs the thief's tribe standing with the rival,
 * ends any peace a gift bought, and sets the camp's guards on the thief. A won camp's stores are the tribe's own.
 */
public final class CampStores {
    private CampStores() {}

    /** What a player held open: whose store, where, and how many items were in it then. */
    private record Peek(UUID rival, BlockPos pos, int before) {}

    private static final ServerScoped<Map<UUID, Peek>> open = ServerScoped.of(() -> new HashMap<>()); // memory-only: stores held open now

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerContainerEvent.Open e) -> {
            if (e.getEntity() instanceof ServerPlayer p) opened(p, e.getContainer());
        });
        NeoForge.EVENT_BUS.addListener((PlayerContainerEvent.Close e) -> {
            if (e.getEntity() instanceof ServerPlayer p) closed(p, e.getContainer());
        });
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            if (e.getPlayer() instanceof ServerPlayer p && e.getLevel() instanceof ServerLevel level) broken(p, level, e.getPos());
        });
    }

    /** The rival camp store behind this menu, if it is one: a barrel or chest inside an unwon rival's camp. */
    private static Optional<BaseContainerBlockEntity> storeOf(net.minecraft.world.inventory.AbstractContainerMenu menu) {
        return menu instanceof ChestMenu m && m.getContainer() instanceof BaseContainerBlockEntity be ? Optional.of(be) : Optional.empty();
    }

    private static Optional<RivalTribe> rivalAt(ServerLevel level, BlockPos pos) {
        return Rivals.campAround(level.getServer(), level.dimension().location().toString(), pos).filter(r -> r.placed() && !r.won());
    }

    static int count(Container c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) n += c.getItem(i).getCount();
        return n;
    }

    private static void opened(ServerPlayer p, net.minecraft.world.inventory.AbstractContainerMenu menu) {
        storeOf(menu).ifPresent(be -> rivalAt(p.serverLevel(), be.getBlockPos()).ifPresent(r -> {
            open.get().put(p.getUUID(), new Peek(r.id(), be.getBlockPos().immutable(), count(be)));
            if (count(be) > 0) p.displayClientMessage(Notify.text(Notify.Tone.HINT, "tribe.rivals.store_watched", r.name()), true);
        }));
    }

    private static void closed(ServerPlayer p, net.minecraft.world.inventory.AbstractContainerMenu menu) {
        Peek peek = open.get().remove(p.getUUID());
        if (peek == null) return;
        Optional<BaseContainerBlockEntity> be = storeOf(menu).filter(b -> b.getBlockPos().equals(peek.pos()));
        if (be.isEmpty()) return;
        int taken = peek.before() - count(be.get());
        if (taken > 0) RivalSavedData.get(p.server).get(peek.rival()).filter(r -> !r.won()).ifPresent(r -> robbed(p, r, taken));
    }

    private static void broken(ServerPlayer p, ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof BaseContainerBlockEntity be)) return;
        int items = count(be);
        if (items > 0) rivalAt(level, pos).ifPresent(r -> robbed(p, r, items));
    }

    /**
     * {@code p} took {@code items} from {@code r}'s stores. The rival's own tribe pays in standing (and its allies
     * hear of it); whoever did it, the camp's guards turn on them and any gift's peace is over.
     */
    static void robbed(ServerPlayer p, RivalTribe r, int items) {
        int delta = r.personality().attack(RivalRules.storeTheftMeter(items));
        boolean ourSide = Rivals.mayConquer(p, r);
        if (ourSide && delta != 0) {
            Relations.change(p.server, Side.tribe(r.tribe()), Side.tribe(r.id()), delta);
            Alliances.ripple(p.server, r, delta);
        }
        RivalCamps.endTruce(r.id());
        EarlyDeeds.caught(p, r);
        boolean chased = !Stages.isSpawnling(p) && RivalCamps.caughtStealing(p, r.id());
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1f, 0.6f);
        p.displayClientMessage(Notify.text(Notify.Tone.DANGER, chased ? "tribe.rivals.store_theft_chased" : "tribe.rivals.store_theft",
                r.name(), items), true);
    }

    public static int forTestsCount(Container c) { return count(c); }

    public static void forTestsRobbed(ServerPlayer p, RivalTribe r, int items) { robbed(p, r, items); }
}
