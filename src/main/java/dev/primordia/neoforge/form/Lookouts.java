package dev.primordia.neoforge.form;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.Lookout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rearing up to look over the grass ({@link Lookout}): held on a key, for any body on land. The eyes really are higher, so what is
 * seen and what is pointed at agree, and everyone near sees the body rear. It walks slowly like that, and comes down when it is
 * hurt, jumps, swims, or has no room over its head.
 */
public final class Lookouts {
    private Lookouts() {}

    /** Client to server: the key went down, or came up. */
    public record Held(boolean held) implements CustomPacketPayload {
        public static final Type<Held> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "lookout"));
        public static final StreamCodec<ByteBuf, Held> STREAM_CODEC = ByteBufCodecs.BOOL.map(Held::new, Held::held);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server to clients: a player is up, or down again. */
    public record Shown(int entity, boolean up) implements CustomPacketPayload {
        public static final Type<Shown> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "lookout_shown"));
        public static final StreamCodec<ByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shown::entity, ByteBufCodecs.BOOL, Shown::up, Shown::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** How much slower a reared body walks. */
    static final double SLOWER = -0.6;
    private static final ResourceLocation SLOW = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "lookout");

    /** Who is up, and how much higher their eyes are for it. */
    private static final ServerScoped<Map<UUID, Double>> UP = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a key held down
    /** On a client: the entity ids of the players who are up, its own among them. */
    public static final Set<Integer> SEEN = ConcurrentHashMap.newKeySet();

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            Double was = UP.get().get(p.getUUID());
            if (was == null) return;
            if (!can(p)) {
                hold(p, false);
                return;
            }
            // Under a lower roof, or out from under one, the eyes go as high as there is room for.
            double now = rise(p, true);
            if (Math.abs(now - was) < 0.01) return;
            UP.get().put(p.getUUID(), now);
            p.refreshDimensions();
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof ServerPlayer p && UP.get().containsKey(p.getUUID()) && e.getEntity() instanceof ServerPlayer to) Net.send(to, new Shown(p.getId(), true));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) hold(p, false); });
    }

    public static boolean isUp(Player p) {
        return p.level().isClientSide ? SEEN.contains(p.getId()) : UP.get().containsKey(p.getUUID());
    }

    /** Whether a body may be up now. Both sides ask, so the key does nothing where the answer is plain. */
    public static boolean can(Player p) {
        return p.onGround() && !p.isInWater() && !p.isInLava() && !p.isPassenger() && !p.isSpectator() && !p.isSleeping() && p.isAlive() && p.hurtTime == 0
                && !p.isShiftKeyDown() && !p.isSprinting() && !p.getAbilities().flying && Forms.genome(p).isPresent() && !dev.primordia.neoforge.stage.Stages.isSpawnling(p)
                && !Forms.downedHere(p) && rise(p, true) > 0.05;
    }

    public static void hold(ServerPlayer p, boolean held) {
        if (held == UP.get().containsKey(p.getUUID()) || held && !can(p)) return;
        if (held) UP.get().put(p.getUUID(), rise(p, true));
        else UP.get().remove(p.getUUID());
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(SLOW);
            if (held) speed.addTransientModifier(new AttributeModifier(SLOW, SLOWER, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        p.refreshDimensions();
        Net.near(p, new Shown(p.getId(), held));
    }

    /** How much higher the eyes of this player are when up, in blocks: what the body gives, and no more than there is room for. */
    static double rise(Player p, boolean ask) {
        if (!ask && !isUp(p)) return 0;
        var g = Forms.genome(p).orElse(null);
        if (g == null) return 0;
        BodyFit fit = Forms.fit(g);
        var size = Movement.hitbox(p, p.getType().getDimensions().scale(p.getScale()));
        double k = size.height() / fit.height(), eye = Math.min(size.height() * 0.95, fit.eyeHeight() * k);
        double most = Lookout.rise(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE, fit.scale() * k, eye);
        // The eyes may not end up in a block: that hurts.
        double w = 0.2, room = 0;
        while (room < most) {
            double next = Math.min(most, room + 0.1);
            if (!p.level().noCollision(new AABB(p.getX() - w, p.getY() + eye + room, p.getZ() - w, p.getX() + w, p.getY() + eye + next + 0.2, p.getZ() + w))) break;
            room = next;
        }
        return room;
    }
}
