package dev.primordia.neoforge.form;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * While you edit your own body you are safe (0.15.6), as in Spore, where the world waits while you are in the
 * editor: mobs and creatures drop you as a target and can't hurt you. It lasts until you save, move away from where
 * you opened the editor, or a few minutes pass, so it can't be used as a shield.
 */
public final class EditorSafety {
    private EditorSafety() {}

    /** The longest an open editor keeps you safe, and how far you may drift from where you opened it. */
    public static final int MAX_TICKS = 20 * 60 * 3;
    public static final double MAX_DRIFT = 1.5;

    private record Session(Vec3 at, long until) {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Session>> editing = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: an open editor session

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EditorSafety::changeTarget);
        NeoForge.EVENT_BUS.addListener(EditorSafety::incomingDamage);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) ->
                editing.get().remove(e.getEntity().getUUID()));
    }

    /** The self-editor was just opened for this player: anything hunting them lets go. */
    public static void opened(ServerPlayer p) {
        editing.get().put(p.getUUID(), new Session(p.position(), p.level().getGameTime() + MAX_TICKS));
        for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), m -> m.getTarget() == p)) {
            m.setTarget(null);
            m.getNavigation().stop();
        }
    }

    /** The edit was saved (or abandoned by moving off): safety ends. */
    public static void closed(Player p) {
        editing.get().remove(p.getUUID());
    }

    public static boolean isSafe(Player p) {
        Session s = editing.get().get(p.getUUID());
        if (s == null) return false;
        if (p.level().getGameTime() > s.until() || p.position().distanceTo(s.at()) > MAX_DRIFT || !p.isAlive()) {
            editing.get().remove(p.getUUID());
            return false;
        }
        return true;
    }

    private static void changeTarget(LivingChangeTargetEvent e) {
        if (e.getNewAboutToBeSetTarget() instanceof Player p && !p.level().isClientSide && isSafe(p)) e.setCanceled(true);
    }

    private static void incomingDamage(LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof Player p && !p.level().isClientSide && e.getSource().getEntity() != null && isSafe(p)) e.setCanceled(true);
    }
}
