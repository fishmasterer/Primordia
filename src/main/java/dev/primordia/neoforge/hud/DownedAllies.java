package dev.primordia.neoforge.hud;

import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.DownedAlliesPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server side of the downed-ally markers: every 10 ticks, lists the allies lying downed in the player's dimension
 * (their own companions, teammates, and teammates' companions) and sends them if the list changed.
 */
public final class DownedAllies {
    private DownedAllies() {}

    /** Allies farther than this aren't marked. */
    public static final double RANGE = 256;
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, DownedAlliesPayload>> last = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new ConcurrentHashMap<>()); // memory-only: the last HUD sent, so only changes are sent

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % HudSync.PERIOD == 5) send(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> last.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> last.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> last.get().remove(e.getEntity().getUUID()));
    }

    static void send(ServerPlayer p) {
        DownedAlliesPayload now = build(p);
        DownedAlliesPayload before = last.get().get(p.getUUID()); // null after a login, respawn or dimension change: always send
        if (now.equals(before)) return;
        if (Net.send(p, now)) last.get().put(p.getUUID(), now);
    }

    public static DownedAlliesPayload build(ServerPlayer p) {
        List<Entity> down = new ArrayList<>();
        double r2 = RANGE * RANGE;
        // The tribe's own kin are marked too (playtest 0.25.8: a downed kin had no beacon); they answer to the Totem,
        // so they are on nobody's team.
        var tribe = dev.primordia.neoforge.tribe.TribeRoles.commandedBy(p);
        for (CreatureEntity c : p.serverLevel().getEntities(EntityTypeTest.forClass(CreatureEntity.class),
                c -> c.isAlive() && c.isDowned() && c.distanceToSqr(p) <= r2
                        && ((c.isTame() && Teams.allied(p, c)) || tribe.map(t -> t.has(c.getUUID())).orElse(false))))
            down.add(c);
        for (ServerPlayer o : p.serverLevel().players())
            if (o != p && o.isAlive() && Forms.isDowned(o) && o.distanceToSqr(p) <= r2 && Teams.allied(p, o)) down.add(o);
        if (down.isEmpty()) return DownedAlliesPayload.EMPTY;
        down.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
        List<DownedAlliesPayload.Marker> out = new ArrayList<>();
        for (Entity e : down) {
            if (out.size() >= DownedAlliesPayload.MAX) break;
            boolean player = e instanceof ServerPlayer;
            int seconds = e instanceof CreatureEntity c ? c.downedSecondsLeft() : Forms.downedSecondsLeft((ServerPlayer) e);
            // Rounded to half a block, so a creature settling as it falls doesn't resend every check.
            out.add(new DownedAlliesPayload.Marker(e.getId(), e.getName().getString(), half(e.getX()), half(e.getY()), half(e.getZ()),
                    seconds, player));
        }
        return new DownedAlliesPayload(out);
    }

    private static double half(double v) { return Math.round(v * 2) / 2.0; }
}
