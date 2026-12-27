package dev.primordia.neoforge.weapon;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.weapon.Piece.Kind;
import dev.primordia.core.weapon.Piece.Way;
import dev.primordia.core.weapon.TailStats;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.neoforge.entity.Stuns;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;

/** What a worn tail makes of the tail slam, for a player ({@code PlayerHeavy}) and for a companion ({@code PartMoves}). */
public final class TailBlows {
    private TailBlows() {}

    /** The tail a player slams with. What they hold makes no difference to it. */
    public static Optional<Weapon> of(ServerPlayer p) { return Weapons.worn(p, Way.HEAVY); }

    /** The slam as it meets this one: against another player it counts as tier II at most, unless the server is at war. */
    public static MoveRules.Shape shape(Weapon tail, LivingEntity struck) {
        TailStats is = tail.tail();
        return WeaponBlows.held(struck) ? is.shapeHeld(tail.heldTail()) : is.shape();
    }

    /** After it hit. {@code shooting}: whoever slams has been shooting, and it is no way to keep someone off. */
    public static void landed(Weapon tail, LivingEntity hit, boolean shooting) {
        if (tail.tail().kind() == Kind.PIERCE && !shooting) Stuns.slow(hit, TailStats.SLOW_TICKS);
    }
}
