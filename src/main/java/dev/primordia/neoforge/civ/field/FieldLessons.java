package dev.primordia.neoforge.civ.field;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * What a player's techniques, and those they taught, come to on a battlefield, where {@code core/battle} and not a creature's own mind says what a
 * troop does ({@code core/battle/Lessons}, docs/skills.md). Asked by {@code neoforge/skill}, and no matter of anyone's who isn't in a battle there.
 */
public final class FieldLessons {
    private FieldLessons() {}

    private static Optional<FieldBattle> battle(Entity e) { return e.level() instanceof FieldLevel ? Fields.battle(e) : Optional.empty(); }

    /** Whether somebody, player or troop, is in a battle on a battlefield. */
    public static boolean fights(Entity e) { return battle(e).isPresent(); }

    /** The player who leads this troop in its battle. */
    public static Optional<UUID> leader(Entity troop) { return battle(troop).flatMap(b -> b.leaderOf(troop)); }

    public record At(@Nullable LivingEntity foe, boolean held, boolean down, boolean quiet, boolean shooter) {}

    public static At forTestsAt(Entity e) { return battle(e).orElseThrow().forTestsAt(e); }

    /** Takes a troop off its feet. False for anybody else, and for one who can't be: in the air, underground, or the one who leads. */
    public static boolean trips(LivingEntity e, int ticks) { return battle(e).filter(b -> b.trips(e, ticks)).isPresent(); }

    /** A player's jaws hold a troop for so long, or let go of it with 0. */
    public static void grips(LivingEntity e, int ticks) { battle(e).ifPresent(b -> b.grips(e, ticks)); }

    /** A player's own near them go for one foe, as far as their orders let them. {@code busy}: those too who have hurt somebody already. */
    public static void sends(ServerPlayer p, LivingEntity at, boolean busy) { battle(p).ifPresent(b -> b.sends(p, at, busy)); }

    /** They leap at one. */
    public static void leaps(ServerPlayer p, LivingEntity at) { battle(p).ifPresent(b -> b.leaps(p, at)); }

    /** Those who shoot, and have half of their wait behind them, shoot now. */
    public static void volley(ServerPlayer p) { battle(p).ifPresent(b -> b.volley(p)); }

    /** A troop that shoots can't for so long, once in a while. */
    public static void holdFire(LivingEntity e) { battle(e).ifPresent(b -> b.holdFire(e)); }

    /** Whoever is after a player goes for the nearest of theirs instead. */
    public static void drawsOff(ServerPlayer p) { battle(p).ifPresent(b -> b.drawsOff(p)); }
}
