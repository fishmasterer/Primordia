package dev.primordia.neoforge.form;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * While you edit your own body you are safe (0.15.6), as in Spore, where the world waits while you are in the
 * editor: mobs and creatures drop you as a target, and nothing hurts you (fire, falling and drowning included;
 * only the void and /kill still do). It lasts until you save or close the editor, move away from where you opened
 * it, or a few minutes pass, so it can't be used as a shield.
 *
 * <p>Other players see that you are editing: "evolving" on your name tag and motes drawn in around you.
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
        NeoForge.EVENT_BUS.addListener(EditorSafety::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof Player p && e.getEntity() instanceof ServerPlayer watcher && editing.get().containsKey(p.getUUID())) {
                dev.primordia.neoforge.network.Net.send(watcher, new dev.primordia.neoforge.network.EditorStatusPayload(p.getId(), true));
            }
        });
    }

    /** How often (ticks) open sessions are checked for their end and draw their motes. */
    static final int TICK_EVERY = 10;

    /** Ends sessions that ran out or drifted (telling watchers), and draws motes flowing into everyone still editing. */
    private static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) {
        if (editing.get().isEmpty() || e.getServer().overworld().getGameTime() % TICK_EVERY != 0) return;
        for (UUID id : List.copyOf(editing.get().keySet())) {
            ServerPlayer p = e.getServer().getPlayerList().getPlayer(id);
            if (p == null) { editing.get().remove(id); continue; }
            if (!isSafe(p)) continue; // isSafe ended it and told watchers
            // Glyphs drawn in toward the body, like DNA being rewritten.
            p.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT,
                    p.getX(), p.getY() + p.getBbHeight() * 0.6, p.getZ(), 6, 0.3, 0.3, 0.3, 1.0);
        }
    }

    /** Tells this player and everyone who can see them (with the mod) that they started or stopped editing. */
    private static void status(Player p, boolean on) {
        if (!(p instanceof ServerPlayer sp)) return;
        var msg = new dev.primordia.neoforge.network.EditorStatusPayload(sp.getId(), on);
        dev.primordia.neoforge.network.Net.send(sp, msg);
        for (ServerPlayer watcher : sp.serverLevel().getChunkSource().chunkMap.getPlayers(sp.chunkPosition(), false)) {
            if (watcher != sp) dev.primordia.neoforge.network.Net.send(watcher, msg);
        }
    }

    /** The self-editor was just opened for this player: anything hunting them lets go. */
    public static void opened(ServerPlayer p) {
        editing.get().put(p.getUUID(), new Session(p.position(), p.level().getGameTime() + MAX_TICKS));
        status(p, true);
        for (Mob m : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(32), m -> m.getTarget() == p)) {
            m.setTarget(null);
            m.getNavigation().stop();
        }
    }

    /** The edit was saved or the editor closed: safety ends. */
    public static void closed(Player p) {
        if (editing.get().remove(p.getUUID()) != null) status(p, false);
    }

    public static boolean isSafe(Player p) {
        Session s = editing.get().get(p.getUUID());
        if (s == null) return false;
        if (p.level().getGameTime() > s.until() || p.position().distanceTo(s.at()) > MAX_DRIFT || !p.isAlive()) {
            editing.get().remove(p.getUUID());
            status(p, false);
            return false;
        }
        return true;
    }

    private static void changeTarget(LivingChangeTargetEvent e) {
        if (e.getNewAboutToBeSetTarget() instanceof Player p && !p.level().isClientSide && isSafe(p)) e.setCanceled(true);
    }

    private static void incomingDamage(LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof Player p && !p.level().isClientSide && isSafe(p)
                && !e.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) e.setCanceled(true);
    }
}
