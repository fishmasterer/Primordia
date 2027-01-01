package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.SiegeBodies;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.SiegeBody;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What one body can do at a wall and a gate ({@link SiegeBody}): how well it climbs and rams, 0 for not at all, whether it is heavy, and whether it is
 * heavy with something to ram with besides.
 */
public record Limbs(int climb, int ram, boolean heavy, boolean both) {
    static final Limbs NONE = new Limbs(0, 0, false, false);

    static Limbs of(Genome g) {
        CreatureProfile p = StatCalculator.profile(g, PartDataLoader.INSTANCE);
        return of(g, p.level(Abilities.CLIMB), p.level(Abilities.RAM));
    }

    private static Limbs of(Genome g, int climb, int ram) {
        return new Limbs(climb, ram, SiegeBody.heavy(g), ram > 0 && SiegeBody.both(g, PartDataLoader.INSTANCE));
    }

    /** Of somebody in the world: a player by the body they wear. A downed body does nothing. */
    public static Limbs of(LivingEntity e) {
        if (e instanceof Player p) return Forms.genome(p).map(Limbs::of).orElse(NONE);
        return e instanceof CreatureEntity c && !c.isDowned() ? c.genome().map(g -> of(g, c.abilityLevel(Abilities.CLIMB), c.abilityLevel(Abilities.RAM))).orElse(NONE) : NONE;
    }

    /** Whether a player's body climbs, on their own game too. Asked every tick, so it is worked out once for a body. */
    static boolean climbs(Player p) {
        Genome g = (p.level().isClientSide ? seen.apply(p) : Forms.genome(p)).orElse(null);
        return g != null && CLIMBS.computeIfAbsent(g, x -> of(x).climb > 0);
    }

    /** The body a player is seen with on this game, which the client alone knows there. */
    public static java.util.function.Function<Player, java.util.Optional<Genome>> seen = p -> java.util.Optional.empty();
    private static final Map<Genome, Boolean> CLIMBS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** Of the troops of a stack. */
    static Limbs of(MinecraftServer server, Squad stack) {
        return Garrisons.look(server, stack).map(Limbs::of).orElse(NONE);
    }

    /** What the fit troops of some stacks do, by stack. */
    static SiegeBodies count(MinecraftServer server, Map<Squad, Integer> fit) {
        SiegeBodies out = SiegeBodies.NONE;
        Map<UUID, Limbs> known = new java.util.HashMap<>(); // a body is worked out once
        for (Map.Entry<Squad, Integer> e : fit.entrySet()) {
            Limbs l = known.computeIfAbsent(e.getKey().species(), k -> of(server, e.getKey()));
            out = out.with(l.climb > 0, l.ram > 0, e.getValue());
        }
        return out;
    }

    /** What a party's fit troops do. */
    static SiegeBodies of(MinecraftServer server, Party p) {
        return of(server, List.of(p));
    }

    static SiegeBodies of(MinecraftServer server, List<Party> all) {
        Map<Squad, Integer> fit = new java.util.LinkedHashMap<>();
        for (Party p : all) for (Armies.Unit u : Armies.units(server, p)) fit.merge(u.squad(), u.fit(), Integer::sum);
        return count(server, fit);
    }
}
