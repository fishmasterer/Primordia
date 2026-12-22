package dev.primordia.neoforge.hud;

import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.HudStatePayload;
import dev.primordia.neoforge.network.Net;
import net.minecraft.server.level.ServerPlayer;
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

/** Server side of the HUD: every 10 ticks, builds each player's {@link HudStatePayload} and sends it if it changed. */
public final class HudSync {
    private HudSync() {}

    static final int PERIOD = 10;
    static final double NEAR = 48, IMPRESS_RANGE = 24;
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, HudStatePayload>> last = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new ConcurrentHashMap<>()); // memory-only: the last HUD sent, so only changes are sent

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.tickCount % PERIOD == 0) send(p, false);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> last.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> last.get().remove(e.getEntity().getUUID()));
    }

    /** Sends the player's HUD state if it changed since the last send (or always, with {@code force}). */
    public static void send(ServerPlayer p, boolean force) {
        HudStatePayload now = build(p);
        HudStatePayload before = last.get().get(p.getUUID());
        if (!force && now.equals(before)) return;
        if (Net.send(p, now)) last.get().put(p.getUUID(), now);
    }

    public static HudStatePayload build(ServerPlayer p) {
        List<CreatureEntity> pack = new ArrayList<>(p.serverLevel().getEntities(EntityTypeTest.forClass(CreatureEntity.class),
                // Nest residents aren't in the party bar, and nor are tribe members: they have the tribe strip under it
                // (tribe playtest, Dec 2026: the whole tribe filled the column and it stopped at 16).
                c -> c.isAlive() && c.isTame() && c.groupOwner().isEmpty() && c.isOwnedBy(p) && c.order().inPack()));
        pack.sort(Comparator.comparingInt(CreatureEntity::getId)); // stable rows: they don't jump as creatures move
        List<HudStatePayload.Member> members = new ArrayList<>();
        for (CreatureEntity c : pack) {
            if (members.size() >= 16) break;
            members.add(new HudStatePayload.Member(c.getId(), c.getName().getString(), Math.round(c.getHealth() * 2) / 2f, c.getMaxHealth(),
                    c.order().ordinal(), c.isDowned(), c.downedSecondsLeft(), c.distanceToSqr(p) < NEAR * NEAR,
                    c.bond.value(), c.bond.want() == null ? -1 : c.bond.want().ordinal(), c.signatureReady(),
                    dev.primordia.neoforge.nest.PackSkills.skill(c).code()));
        }
        int impressId = -1, rapport = 0, misses = 0;
        CreatureEntity best = null;
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(IMPRESS_RANGE),
                c -> c.impress().active() && c.impress().includes(p))) {
            if (best == null || c.distanceToSqr(p) < best.distanceToSqr(p)) best = c;
        }
        if (best != null) {
            impressId = best.getId();
            rapport = best.impress().rapport();
            misses = best.impress().misses();
        }
        List<HudStatePayload.Goal> goals = new ArrayList<>();
        for (var goal : dev.primordia.neoforge.progress.LoopGoals.goals(p))
            goals.add(new HudStatePayload.Goal(goal.text(), goal.have(), goal.need()));
        List<HudStatePayload.Goal> today = new ArrayList<>();
        for (var goal : dev.primordia.neoforge.progress.DailyInstincts.lines(p))
            today.add(new HudStatePayload.Goal(goal.text(), goal.have(), goal.need()));
        HudStatePayload.Goal stage = dev.primordia.neoforge.progress.LoopGoals.stage(p)
                .map(g -> new HudStatePayload.Goal(g.text(), g.have(), g.need())).orElse(HudStatePayload.Goal.NONE);
        return new HudStatePayload(members, CreatureEntity.packLimit(p), impressId, rapport, misses, goals, today, stage);
    }
}
