package dev.primordia.neoforge.form;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.WingRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A player's own wings ({@link WingRules}). A player's own game moves them ({@code client.WingsClient}), as it does all player
 * movement, so a slow connection never pulls them back. It tells the server when the wings open, beat and fold; the server
 * keeps that, tells everyone who sees them, and the player's pack flies along by it.
 */
public final class Wings {
    private Wings() {}

    public static final int FOLD = 0, OPEN = 1, FLAP = 2;

    /** Client → server: what the player's wings just did. */
    public record Act(int what) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "wings_act"));
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(Act::new, Act::what);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server → client: what the wings of a player in sight just did. */
    public record Shown(int entity, int what) implements CustomPacketPayload {
        public static final Type<Shown> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "wings_shown"));
        public static final StreamCodec<ByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Shown::entity, ByteBufCodecs.VAR_INT, Shown::what, Shown::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static final class State {
        boolean open;
        int left = WingRules.FLAPS, rested;
        long shut = Long.MIN_VALUE / 2;
        Vec3 last, moved = Vec3.ZERO;
    }

    private static final ServerScoped<Map<UUID, State>> STATES = ServerScoped.perPlayer(() -> new HashMap<>()); // memory-only: a glide in progress
    /** On a client: the entity ids of the players whose wings are out, its own among them. */
    public static final Set<Integer> SEEN = ConcurrentHashMap.newKeySet();

    static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof ServerPlayer p && STATES.get().containsKey(p.getUUID()) && e.getEntity() instanceof ServerPlayer to)
                Net.send(to, new Shown(p.getId(), isGliding(p) ? OPEN : FOLD));
        });
    }

    /** On a client: whether its player is in a race through the air. */
    public static volatile boolean raceHere;
    private static final ServerScoped<Set<UUID>> RACING = ServerScoped.of(java.util.HashSet::new); // memory-only: a race goes on no longer than its colosseum is there

    /** In a colosseum nobody may get out of the others' reach, but for a race through the air. */
    private static boolean shut(Player p) {
        return ArenaLevel.colosseum(p.level()) && !(p.level().isClientSide ? raceHere : RACING.get().contains(p.getUUID()));
    }

    /** Server: a player's wings work in the colosseum for a race, or no longer. */
    public static void race(ServerPlayer p, boolean on) {
        if (on) RACING.get().add(p.getUUID());
        else if (RACING.get().remove(p.getUUID()) && STATES.get().get(p.getUUID()) instanceof State s) fold(p, s);
    }

    /** Server: every wingbeat is there again. */
    public static void rested(ServerPlayer p) {
        if (STATES.get().get(p.getUUID()) instanceof State s) s.left = WingRules.FLAPS;
    }

    /** Whether nothing keeps this player's wings shut: they have some, and are in the open air on their own. */
    public static boolean free(Player p) {
        return !p.onGround() && !p.isShiftKeyDown() && !p.getAbilities().flying && !p.isInWater() && !p.isInLava() && !p.onClimbable()
                && !p.isPassenger() && !p.isFallFlying() && !p.isSpectator() && !p.isSleeping() && p.isAlive() && !Forms.downedHere(p)
                && Forms.has(p, Abilities.GLIDE) && !shut(p);
    }

    /** Whether a player's wings are out, on either side. */
    public static boolean isGliding(Player p) {
        if (p.level().isClientSide) return SEEN.contains(p.getId());
        State s = STATES.get().get(p.getUUID());
        return s != null && s.open;
    }

    /** What is left of a flight after its tick's move: no faster than what it flew into let it go. It always falls on past that. */
    public static WingRules.Flight met(Player p, WingRules.Flight f) {
        if (!p.horizontalCollision && !p.verticalCollision) return f;
        return f.stopped(p.horizontalCollision ? Math.hypot(p.getX() - p.xo, p.getZ() - p.zo) : f.fore(), p.verticalCollision && !p.onGround());
    }

    /** Whether the wings rest, and wingbeats come back: on the ground, in water, on a ladder, riding, or flying as in creative. */
    public static boolean rests(Player p) {
        return p.onGround() || p.isInWater() || p.onClimbable() || p.isPassenger() || p.getAbilities().flying;
    }

    /** Server: gliding now, or down again for no longer than {@code ticks}. */
    public static boolean flewLately(ServerPlayer p, int ticks) {
        State s = STATES.get().get(p.getUUID());
        return s != null && (s.open || p.level().getGameTime() - s.shut <= ticks);
    }

    /** Server: how far a gliding player really went in the last tick. */
    public static Vec3 moved(ServerPlayer p) {
        State s = STATES.get().get(p.getUUID());
        return s == null ? Vec3.ZERO : s.moved;
    }

    /** What a player's game says their wings did. One that asks for more than the rules allow shows nothing. */
    public static void act(ServerPlayer p, int what) {
        State s = STATES.get().computeIfAbsent(p.getUUID(), id -> new State());
        if (what == FOLD) {
            fold(p, s);
            return;
        }
        if (what != OPEN && what != FLAP || !Forms.has(p, Abilities.GLIDE) || shut(p) || p.isPassenger() || p.isSpectator() || Forms.isDowned(p)) return;
        if (what == FLAP) {
            if (s.left <= 0) return;
            s.left--;
            p.level().playSound(p, p.getX(), p.getY(), p.getZ(), PrimordiaSounds.WING_BEAT.get(), SoundSource.PLAYERS, 0.7f, 1);
        } else if (s.open) return;
        s.open = true;
        s.rested = 0;
        s.last = p.position();
        s.moved = Vec3.ZERO;
        Net.watching(p, new Shown(p.getId(), what));
    }

    private static void fold(ServerPlayer p, State s) {
        if (!s.open) return;
        s.open = false;
        s.shut = p.level().getGameTime();
        Net.watching(p, new Shown(p.getId(), FOLD));
    }

    /** One tick of a player's wings. Tests call it for mock players, which never tick. */
    public static void tick(ServerPlayer p) {
        State s = STATES.get().get(p.getUUID());
        if (s == null) return;
        if (rests(p)) {
            // Word of a wingbeat can come just before the player's feet have left the ground here.
            if (++s.rested >= 3) fold(p, s);
            if (s.rested % WingRules.REST_TICKS == 0) s.left = Math.min(WingRules.FLAPS, s.left + 1);
            return;
        }
        s.rested = 0;
        if (!s.open) return;
        if (!Forms.has(p, Abilities.GLIDE) || !p.isAlive() || p.isSpectator()) {
            fold(p, s);
            return;
        }
        s.moved = p.position().subtract(s.last);
        if (s.moved.lengthSqr() > 16) s.moved = Vec3.ZERO; // a teleport is no flight
        s.last = p.position();
        p.resetFallDistance();
        p.connection.aboveGroundTickCount = 0; // climbing out of a dive isn't a cheat's hovering
    }
}
