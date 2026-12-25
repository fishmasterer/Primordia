package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import javax.annotation.Nullable;
import java.util.Optional;

/**
 * A rival camp is part of one tribe's story (Sky, 25 Dec 2026): each player wins their own rivals, as the one tribe
 * does in Spore. So a player the camp doesn't face ({@link Rivals#keptOut}) can't break its blocks, open its stores or
 * hurt its people, and is told whose rival it is. They may still strike back at one that has turned on them, such as a
 * raider that picked them out. The Totem itself is kept by {@link Rivals#mayBreakTotem}.
 * <p>
 * These listeners run early and cancel, so {@link CampStores} and {@link RivalCamps} never count an outsider's theft
 * or blow.
 */
public final class CampPeace {
    private CampPeace() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, BlockEvent.BreakEvent.class, CampPeace::breakBlock);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, PlayerInteractEvent.RightClickBlock.class, CampPeace::open);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingIncomingDamageEvent.class, CampPeace::hurt);
    }

    /** The placed rival camp around {@code pos} that is closed to {@code p}, if any. */
    public static Optional<RivalTribe> closedCamp(ServerPlayer p, ServerLevel level, BlockPos pos) {
        return Rivals.campAround(level.getServer(), level.dimension().location().toString(), pos)
                .filter(r -> r.placed() && Rivals.keptOut(p, r));
    }

    private static void tell(ServerPlayer p, RivalTribe r) {
        p.displayClientMessage(Rivals.notYours(p.server, r, "tribe.rivals.not_your_camp"), true);
    }

    private static void breakBlock(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level)) return;
        if (e.getState().is(Primordia.RIVAL_TOTEM.get())) return; // the Totem has its own rule and its own words
        closedCamp(p, level, e.getPos()).ifPresent(r -> {
            e.setCanceled(true);
            tell(p, r);
        });
    }

    private static void open(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getLevel() instanceof ServerLevel level)) return;
        if (!(level.getBlockEntity(e.getPos()) instanceof BaseContainerBlockEntity)) return;
        closedCamp(p, level, e.getPos()).ifPresent(r -> {
            e.setCanceled(true);
            tell(p, r);
        });
    }

    private static void hurt(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide()) return;
        Entity by = e.getSource().getEntity();
        ServerPlayer p = playerBehind(by);
        if (p == null || !mayNotHurt(p, by, c)) return;
        e.setCanceled(true);
        RivalCamps.rivalOf(c).flatMap(id -> RivalSavedData.get(p.server).get(id)).ifPresent(r -> tell(p, r));
    }

    /**
     * Whether a blow on {@code c} by {@code p} (through {@code by}: the player, or a pet of theirs) is turned aside:
     * {@code c} belongs to a rival that is closed to {@code p}, and hasn't turned on the player or that pet.
     */
    public static boolean mayNotHurt(ServerPlayer p, @Nullable Entity by, CreatureEntity c) {
        Optional<RivalTribe> r = RivalCamps.rivalOf(c).flatMap(id -> RivalSavedData.get(p.server).get(id));
        if (r.isEmpty() || !Rivals.keptOut(p, r.get())) return false;
        LivingEntity after = c.getTarget();
        return after == null || after != p && after != by;
    }

    @Nullable
    private static ServerPlayer playerBehind(@Nullable Entity e) {
        if (e instanceof ServerPlayer p) return p;
        return e instanceof CreatureEntity c && c.getOwner() instanceof ServerPlayer o ? o : null;
    }
}
