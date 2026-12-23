package dev.primordia.neoforge.wild.events;

import dev.primordia.core.wild.events.WildEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.List;

/**
 * One kind of wild event on the ground, after the decomp's four questions (should I start, start, tick, stop). A scene
 * is made fresh for each try, so {@link #prepare} may keep what it found (a shore, a herd, a dark spot) for the rest.
 */
interface Scene {
    /**
     * Whether this place suits the event round {@code anchor}, the player it comes to: the reason it doesn't, or null.
     * Keeps what it found for {@link #leadIn} and {@link #begin}.
     */
    String prepare(ServerLevel level, ServerPlayer anchor, List<ServerPlayer> around);

    /** Each tick of the lead-in, which can be seen and heard: {@code left} ticks until it starts. */
    void leadIn(WildEventDirector.Live live, int left);

    /** The lead-in is over. False calls the event off (its place changed under it). */
    boolean begin(WildEventDirector.Live live);

    /** Each tick after {@link #begin}. False when it is over. */
    boolean tick(WildEventDirector.Live live);

    /** It is over, or the server is stopping: take away what it brought. */
    void end(WildEventDirector.Live live);

    /** One of its creatures is about to be hurt. */
    default void hurt(WildEventDirector.Live live, Entity creature, LivingIncomingDamageEvent e) {}

    /** One of its creatures fell. */
    default void died(WildEventDirector.Live live, Entity creature, DamageSource source) {}

    /** Whether herds near it should take cover (falling stars). */
    default boolean sendsForCover() { return false; }

    /** The last part of its warning's message key ({@code wild_events.<kind>.<this>}). */
    default String warning() { return "warning"; }

    /** How much likelier this check is for {@code anchor} than the file's chance (the Tidemaw, for a swimmer far out). */
    default double chanceFactor(ServerLevel level, ServerPlayer anchor, WildEvent def) { return 1; }
}
