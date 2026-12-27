package dev.primordia.neoforge.tribe;

import dev.primordia.core.genome.Paint;
import dev.primordia.core.tribe.CampPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.TribeViewPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps each player's client up to date on the tribes around them ({@link TribeViewPayload}): Totems and colours for
 * the hut paint tint, and the player's own tribe's hut sites for the ghost that stays up while builders work. The
 * colours are the chief's copy of the species ({@code ChiefCopy}), so a repaint at a Nest reaches every hut within
 * two seconds. Only changes are sent.
 */
public final class TribeView {
    private TribeView() {}

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, TribeViewPayload>> last = dev.primordia.neoforge.util.ServerScoped.of(() -> new ConcurrentHashMap<>()); // memory-only: the last view sent
    /** Plain tanned hide, for a tribe with no colours. Matches the client's default. */
    static final int HIDE = 0xC9A27A, HIDE_ACCENT = 0x8A5A3B;

    /** How near a rival's camp a player's client is told its colours, in blocks: past the furthest it can be drawn. */
    private static final int CAMP_SEEN = 640;

    public static void register() {
        WorldClock.everyPlayer(40, TribeView::sync);
    }

    /** Sends what changed now, and not at the next look. */
    static void sync(ServerPlayer p) {
        TribeViewPayload now = build(p);
        if (now.equals(last.get().get(p.getUUID()))) return;
        last.get().put(p.getUUID(), now);
        if (p.connection.hasChannel(now)) PacketDistributor.sendToPlayer(p, now);
    }

    /** The colours of the rivals this tribe has won, in the order they settled: one carving each on its Totem. */
    static List<Integer> trophies(net.minecraft.server.MinecraftServer server, Tribe t) {
        List<Integer> out = new ArrayList<>();
        for (dev.primordia.core.tribe.RivalTribe r : Rivals.of(server, t.id()))
            if (r.won() && out.size() < TribeViewPayload.MAX_TROPHIES) out.add(CampPlan.paint(r.index()));
        return out;
    }

    /** A tribe's base paint colour (0xRRGGBB), plain hide if it has no body copy yet. */
    public static int colour(Tribe t) {
        Paint paint = t.copy() == null || t.copy().body() == null ? null : t.copy().body().paint();
        return paint == null ? HIDE : paint.base() & 0xFFFFFF;
    }

    /** Its second colour. */
    static int accent(Tribe t) {
        Paint paint = t.copy() == null || t.copy().body() == null ? null : t.copy().body().paint();
        return paint == null ? HIDE_ACCENT : paint.accent() & 0xFFFFFF;
    }

    public static TribeViewPayload build(ServerPlayer p) {
        String dim = p.level().dimension().location().toString();
        List<TribeViewPayload.Look> looks = new ArrayList<>();
        for (Tribe t : TribeSavedData.get(p.server).all()) {
            if (!t.totem().dim().equals(dim) || looks.size() >= TribeViewPayload.MAX) continue;
            // A tribe without a body copy (a test, or a save mid-upgrade) wears plain hide.
            Paint paint = t.copy() == null || t.copy().body() == null ? null : t.copy().body().paint();
            looks.add(new TribeViewPayload.Look(t.id(), Tribes.totemPos(t), (t.claimRadius() + 1) * 16,
                    paint == null ? HIDE : paint.base(), paint == null ? HIDE_ACCENT : paint.accent(), trophies(p.server, t), t.name()));
        }
        // Rivals' camps are painted the same way, each in its own colours.
        for (dev.primordia.core.tribe.RivalTribe r : RivalSavedData.get(p.server).all()) {
            if (looks.size() >= TribeViewPayload.MAX) break;
            if (!r.placed() || !r.camp().dim().equals(dim) || Math.abs(r.camp().x() - p.getBlockX()) > CAMP_SEEN || Math.abs(r.camp().z() - p.getBlockZ()) > CAMP_SEEN) continue;
            looks.add(new TribeViewPayload.Look(r.id(), RivalCamps.campPos(r), CampPlan.REACH + 6, CampPlan.paint(r.index()), CampPlan.accent(r.index()), List.of(), "")); // no name: only a tribe of players has it on its Totem
        }
        List<TribeViewPayload.Site> sites = new ArrayList<>();
        Optional<Tribe> own = Tribes.ledBy(p);
        if (own.isEmpty()) own = TribeHud.nearestLivedIn(p);
        if (own.isPresent() && own.get().totem().dim().equals(dim))
            for (TribeHuts.Site s : TribeHuts.sites(p.server, own.get()))
                sites.add(new TribeViewPayload.Site(s.blueprint(), s.origin(), s.turns(), s.placed(), s.total(), s.waitingFor()));
        return new TribeViewPayload(looks, sites);
    }
}
