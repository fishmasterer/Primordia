package dev.primordia.core.companion;

import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Who dies and who is knocked out in a battle (Sky, 26 Dec 2026), after Bannerlord. A blow from a blunt part ({@link
 * PartDefinition#blunt}) of a player's own body, or a stunning one ({@link WeaponRules}), always leaves a troop at 1
 * health, lying there until the battle is over. Every other blow is meant to kill, whatever part a troop or companion
 * strikes with, and then the fallen lives by chance ({@link dev.primordia.core.civ.war.WoundTuning}).
 *
 * <p>Blows come from moves, so for a player's body this says for each kind of move whether the part behind it is blunt. A part that gives no
 * move (a dome, a grasping hand) lands the plain blow every body has. Pure rules; {@code neoforge.entity.Stuns} runs them.
 */
public final class KnockoutRules {
    private KnockoutRules() {}

    /** A mouth or arm that isn't blunt and adds this much attack is sharp. A plain mouth adds less, and is neither. */
    public static final double SHARP_ATTACK = 1.5;

    /** The blows a body lands with nothing but its weight. */
    private static final Set<Kind> BULK = EnumSet.of(Kind.SHOVE, Kind.QUAKE);
    /** The plain blows. */
    private static final Set<Kind> PLAIN = EnumSet.of(Kind.SNAP, Kind.NIP);

    /** The kinds of blow that knock out when a body with these parts lands them. */
    public static Set<Kind> blunt(Collection<PartDefinition> parts) {
        EnumSet<Kind> out = EnumSet.copyOf(BULK), kills = EnumSet.noneOf(Kind.class);
        boolean blunt = false, sharp = false;
        for (PartDefinition d : parts) {
            boolean soft = isBlunt(d);
            EnumSet<Kind> gives = gives(d);
            (soft ? out : kills).addAll(gives);
            if (d.slot().is(PartSlot.LEG)) continue; // the plain blow isn't a kick
            blunt |= soft;
            sharp |= !soft && isSharp(d, gives);
        }
        if (blunt && !sharp) out.addAll(PLAIN);
        out.removeAll(kills); // a club and a blade in one slam: the blade cuts
        return Collections.unmodifiableSet(out);
    }

    public static boolean isBlunt(PartDefinition d) { return d.blunt() || d.abilities().contains(Abilities.STUN_TOUCH); }

    private static boolean isSharp(PartDefinition d, Set<Kind> gives) {
        if (!d.slot().is(PartSlot.MOUTH) && !d.slot().is(PartSlot.ARM)) return false; // horns, spikes and tails only cut with their own moves
        double plainTier = d.stats().attack() / (1 + PartTiers.STAT_STEP * (PartTiers.tierOf(d.id()) - 1));
        return !gives.isEmpty() || d.abilities().contains(Abilities.BITE) || plainTier >= SHARP_ATTACK - 0.01;
    }

    private static EnumSet<Kind> gives(PartDefinition d) {
        EnumSet<Kind> out = EnumSet.noneOf(Kind.class);
        for (String id : d.moves()) Kind.byId(id).ifPresent(out::add);
        if (d.abilities().contains(Abilities.POUNCE)) out.add(Kind.POUNCE);
        return out;
    }
}
