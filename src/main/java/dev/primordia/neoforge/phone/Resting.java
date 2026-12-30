package dev.primordia.neoforge.phone;

import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Keeps a player of the {@link SharedWorld} safe while nobody is at their phone (docs/shared-world.md): from joining until they first do
 * something, and while the phone has dropped out. A spider once killed somebody whose phone had lost its signal.
 */
public final class Resting {
    private Resting() {}

    /** Ticks it lasts at most: after joining, while the phone is away (the app closes the game after 5 minutes of that), and once it is back. */
    static final int JOINED = 1200, AWAY = 7200, BACK = 200;
    /** Blocks along the ground that count as walking off. Falling and turning the head don't. */
    private static final double STEP = 0.5, JUMP = 8;

    private record Rest(int until, Vec3 from, boolean away) {}

    private static final ServerScoped<Map<UUID, Rest>> resting = ServerScoped.perPlayer(HashMap::new); // memory-only: joining starts it anew

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (SharedWorld.on() && e.getEntity() instanceof ServerPlayer p) {
                begin(p, JOINED, false);
                Notify.bar(p, Notify.Tone.NOTE, "phone.safe_until_you_move");
            }
        });
        bus.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p); });
        bus.addListener(EventPriority.HIGHEST, (LivingIncomingDamageEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && safe(p) && !(e.getSource().getEntity() instanceof Player) && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) e.setCanceled(true);
        });
        bus.addListener((LivingChangeTargetEvent e) -> { if (e.getNewAboutToBeSetTarget() instanceof ServerPlayer p && safe(p)) e.setCanceled(true); });
        bus.addListener((AttackEntityEvent e) -> acted(e.getEntity()));
        bus.addListener((PlayerInteractEvent.LeftClickBlock e) -> acted(e.getEntity()));
        bus.addListener((PlayerInteractEvent.RightClickBlock e) -> acted(e.getEntity()));
        bus.addListener((PlayerInteractEvent.RightClickItem e) -> acted(e.getEntity()));
        bus.addListener((PlayerInteractEvent.EntityInteract e) -> acted(e.getEntity()));
    }

    /** Their phone has dropped out, or is back. */
    public static void away(ServerPlayer p, boolean on) {
        if (!SharedWorld.on()) return;
        Rest now = resting.get().get(p.getUUID());
        if (on == (now != null && now.away)) return;
        begin(p, on ? AWAY : BACK, on);
    }

    static void begin(ServerPlayer p, int ticks, boolean away) {
        resting.get().put(p.getUUID(), new Rest(p.server.getTickCount() + ticks, p.position(), away));
    }

    public static boolean safe(ServerPlayer p) {
        Rest r = resting.get().get(p.getUUID());
        return r != null && p.server.getTickCount() < r.until;
    }

    /** One tick of somebody: whether it is over, and air enough for when it is. */
    static void tick(ServerPlayer p) {
        Rest r = resting.get().get(p.getUUID());
        if (r == null) return;
        double gone = p.position().subtract(r.from).horizontalDistance();
        if (gone > JUMP) { // put somewhere else, as a new player is on joining: that was not their doing
            r = new Rest(r.until, p.position(), r.away);
            resting.get().put(p.getUUID(), r);
            gone = 0;
        }
        boolean walked = !r.away && gone > STEP;
        // One that is over while the phone is away stays on the list, so that saying it again doesn't start another.
        if (walked || !r.away && !safe(p)) resting.get().remove(p.getUUID());
        else if (safe(p)) p.setAirSupply(p.getMaxAirSupply());
    }

    private static void acted(Player who) {
        if (!(who instanceof ServerPlayer p)) return;
        Rest r = resting.get().get(p.getUUID());
        if (r != null && !r.away) resting.get().remove(p.getUUID());
    }

    /** As joining the shared world or losing the phone does, on a server that isn't one. */
    public static void forTestsBegin(ServerPlayer p, int ticks, boolean away) { begin(p, ticks, away); }

    public static void forTestsTick(ServerPlayer p) { tick(p); }
}
