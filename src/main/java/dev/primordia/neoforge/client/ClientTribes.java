package dev.primordia.neoforge.client;

import dev.primordia.neoforge.network.TribeViewPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The tribes around the player, as the server last sent them ({@link TribeViewPayload}). Hut paint and Totems are
 * tinted from here: a block takes the colours of the tribe whose land it stands in. When a tribe's colours change the
 * blocks around its Totem are redrawn, so a repaint shows on every hut at once.
 */
public final class ClientTribes {
    private ClientTribes() {}

    /** Hut paint outside any tribe's land: plain tanned hide. */
    public static final int HIDE = 0xC9A27A, HIDE_ACCENT = 0x8A5A3B;

    private static TribeViewPayload view = new TribeViewPayload(List.of(), List.of());

    public static TribeViewPayload view() { return view; }

    static void update(TribeViewPayload next) {
        TribeViewPayload before = view;
        view = next;
        Minecraft mc = Minecraft.getInstance();
        if (mc.levelRenderer == null) return;
        // Redraw the land of every tribe whose colours, Totem or reach changed (or that came or went).
        for (TribeViewPayload.Look l : next.looks()) {
            Optional<TribeViewPayload.Look> old = find(before, l.tribe());
            if (old.isEmpty() || !old.get().equals(l)) redraw(l);
        }
        for (TribeViewPayload.Look l : before.looks()) if (find(next, l.tribe()).isEmpty()) redraw(l);
    }

    private static Optional<TribeViewPayload.Look> find(TribeViewPayload v, UUID tribe) {
        return v.looks().stream().filter(l -> Objects.equals(l.tribe(), tribe)).findFirst();
    }

    private static void redraw(TribeViewPayload.Look l) {
        BlockPos t = l.totem();
        int r = l.reach();
        Minecraft.getInstance().levelRenderer.setBlocksDirty(t.getX() - r, t.getY() - 32, t.getZ() - r, t.getX() + r, t.getY() + 48, t.getZ() + r);
    }

    /** The tribe whose land this block stands in: the nearest Totem within reach. */
    public static Optional<TribeViewPayload.Look> at(BlockPos pos) {
        TribeViewPayload.Look best = null;
        long bestD = Long.MAX_VALUE;
        for (TribeViewPayload.Look l : view.looks()) {
            long dx = pos.getX() - l.totem().getX(), dz = pos.getZ() - l.totem().getZ();
            if (Math.abs(dx) > l.reach() || Math.abs(dz) > l.reach()) continue;
            long d = dx * dx + dz * dz;
            if (d < bestD) { best = l; bestD = d; }
        }
        return Optional.ofNullable(best);
    }

    /** The paint colour for a block here: tint 0 is the tribe's base colour, tint 1 its accent. */
    public static int paint(BlockPos pos, int tint) {
        Optional<TribeViewPayload.Look> l = pos == null ? Optional.empty() : at(pos);
        if (l.isEmpty()) return 0xFF000000 | (tint == 1 ? HIDE_ACCENT : HIDE);
        return 0xFF000000 | (tint == 1 ? l.get().accent() : l.get().base()) & 0xFFFFFF;
    }

    /** A Totem's own colours, if it is a tribe's Totem (either half). */
    public static Optional<TribeViewPayload.Look> totemAt(BlockPos pos) {
        for (TribeViewPayload.Look l : view.looks())
            if (l.totem().equals(pos) || l.totem().equals(pos.below())) return Optional.of(l);
        return Optional.empty();
    }

    /** The tribe with this id. */
    public static Optional<TribeViewPayload.Look> tribe(UUID id) {
        return find(view, id);
    }
}
