package dev.primordia.neoforge.form;

import dev.primordia.core.battle.Fighter;
import dev.primordia.core.battle.Side;
import dev.primordia.neoforge.network.HandsPayloads.Does;
import dev.primordia.neoforge.network.HandsPayloads.On;
import dev.primordia.neoforge.network.HandsPayloads.Shown;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * A player's blows and braces by sides, in the fights that go by them: {@link dev.primordia.core.battle.Hand} has the rules, and whoever runs
 * the fight says every tick that it goes on ({@link #fights}). In every other fight a player strikes and braces as always.
 */
public final class OwnHands {
    private OwnHands() {}

    /** Ticks after the last word of a fight that it is over for its player. */
    private static final int SILENT = 2;
    /** The cosine of how far to the side of where they look somebody may be whom they strike. */
    private static final double ASIDE = 0.64;
    /** The most ticks a slow connection is given for a brace that goes over to another side. */
    private static final int CREDIT = 3;
    /** Ticks after which it is told again what they do, for whoever has only just come near. */
    private static final int AGAIN = 40;
    /** Who lands a blow just now that they drew. */
    private static ServerPlayer striking;

    private static final class In {
        Fighter f;
        int now;
        long told;
        Shown shown;
        long shownAt;
    }

    private static final ServerScoped<Map<UUID, In>> FIGHTS = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a fight in progress

    public static void register() {
        // In these fights a blow is drawn, never just clicked for, whatever a player's own game says.
        NeoForge.EVENT_BUS.addListener((AttackEntityEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && p != striking && FIGHTS.get().containsKey(p.getUUID())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p); });
    }

    private static void tick(ServerPlayer p) {
        In in = FIGHTS.get().get(p.getUUID());
        if (in != null && p.level().getGameTime() - in.told > SILENT) over(p);
    }

    /** The fight is over for them: they strike as always again. */
    public static void over(ServerPlayer p) {
        In in = FIGHTS.get().remove(p.getUUID());
        if (in == null) return;
        in.f.own.away();
        in.f.own.guard(null, in.now);
        Net.send(p, new On(false));
        Net.near(p, new Shown(p.getId(), Shown.NOTHING, null, 0));
    }

    /** They are in a fight by sides as {@code f}, in which it is {@code now}. Told every tick. */
    public static void fights(ServerPlayer p, Fighter f, int now) {
        if (!able(p)) { // from a saddle they strike as always
            f.own.away();
            over(p);
            return;
        }
        In in = FIGHTS.get().computeIfAbsent(p.getUUID(), id -> new In());
        if (in.f == null) Net.send(p, new On(true));
        in.f = f;
        in.now = now;
        in.told = p.level().getGameTime();
        f.own.rate(p.getAttributeValue(Attributes.ATTACK_SPEED));
        boolean braces = Evade.isBracing(p);
        if (!braces) f.own.guard(null, now);
        Side side = f.own.side();
        byte what = side != null ? f.own.drawn() ? Shown.DRAWS : Shown.STRIKES : braces ? Shown.BRACES : Shown.NOTHING;
        Shown is = new Shown(p.getId(), what, side != null ? side : braces ? f.own.guard(now, 0) : null, what == Shown.DRAWS ? f.own.least() : 0);
        if (is.equals(in.shown) && (what == Shown.NOTHING || in.told - in.shownAt < AGAIN)) return;
        in.shown = is;
        in.shownAt = in.told;
        Net.near(p, is);
    }

    private static boolean able(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !p.isPassenger() && !Forms.isDowned(p);
    }

    /** What their keys say. */
    public static void handle(ServerPlayer p, Does msg) {
        In in = FIGHTS.get().get(p.getUUID());
        if (in == null) return;
        var own = in.f.own;
        switch (msg.what()) {
            case Does.DRAW -> {
                if (msg.side() != null && able(p) && !Evade.isBracing(p)) own.draw(msg.side(), p.getAttributeValue(Attributes.ATTACK_SPEED), in.now);
            }
            case Does.LOOSE -> own.loose();
            case Does.AWAY -> own.away();
            case Does.BRACE -> {
                own.away();
                own.guard(msg.side(), in.now);
            }
            default -> {}
        }
    }

    /** The side they brace on now; null in any other fight, or when their brace goes by itself. */
    public static Side braced(ServerPlayer p) {
        In in = FIGHTS.get().get(p.getUUID());
        return in == null || !Evade.isBracing(p) ? null : in.f.own.guard(in.now, Math.min(CREDIT, (p.connection.latency() + 25) / 50));
    }

    /** The blow they let go lands: on whoever of these is within reach and nearest to where they look, if anybody. */
    public static void strikes(ServerPlayer p, Predicate<LivingEntity> foes) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        double reach = p.entityInteractionRange(), best = ASIDE;
        LivingEntity to = null;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach), e -> e != p && e.isAlive() && foes.test(e))) {
            if (!p.canInteractWithEntity(e, 0)) continue;
            AABB box = e.getBoundingBox();
            double at = box.contains(eye) || box.clip(eye, eye.add(look.scale(reach))).isPresent() ? 1 + 1 / (1 + e.distanceToSqr(p)) : box.getCenter().subtract(eye).normalize().dot(look);
            if (at <= best || !p.hasLineOfSight(e)) continue;
            best = at;
            to = e;
        }
        p.swing(InteractionHand.MAIN_HAND, true);
        if (to == null) return;
        striking = p;
        try {
            p.attack(to);
        } finally {
            striking = null;
        }
    }
}
