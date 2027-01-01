package dev.primordia.core.companion;

import dev.primordia.core.content.ContentRegistry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Every ability, built-in and from datapacks, in one registry. The string constants are the ids of the
 * built-in passives that code gives an effect; everything else about an ability (name, cooldown, key, what it
 * needs) is read from {@link #REGISTRY}, so a datapack can retune or add one.
 */
public final class Abilities {
    private Abilities() {}

    public static final String BITE = "primordia:bite";
    public static final String SPRINT = "primordia:sprint";
    public static final String GLIDE = "primordia:glide";
    public static final String SWIM = "primordia:swim";
    public static final String INTIMIDATE = "primordia:intimidate";
    /** Claws: bare-handed digging of soft blocks at shovel speed. */
    public static final String DIG = "primordia:dig";
    /** Grasping arms, clawed feet or six legs: over a city's wall in a siege ({@link dev.primordia.core.part.SiegeBody}). */
    public static final String CLIMB = "primordia:climb";
    /** Horns, tusks, a heavy head or a heavy body: charges a city's gate in a siege. */
    public static final String RAM = "primordia:ram";
    /** Quills: whoever hits it up close gets pricked. */
    public static final String THORNS = "primordia:thorns";
    /** Tail club: hit it from behind and it swipes you away. */
    public static final String TAIL_SWIPE = "primordia:tail_swipe";
    /** Jumper legs: crouches, then leaps at a target a few blocks off. */
    public static final String POUNCE = "primordia:pounce";
    /** Glowing eyes: notices you from further away at night (and lets a player see in the dark). */
    public static final String NIGHT_EYES = "primordia:night_eyes";
    /** Padded feet: crouch to fade from sight; the first strike from hiding is an ambush. See {@link StealthRules}. */
    public static final String STEALTH = "primordia:stealth";
    /** Spitter mouth: a gland that lets you spit at things out of reach (the Spit key). */
    public static final String SPIT_GLAND = "primordia:spit_gland";
    /** Cinder Hide: fire and lava hurt half as much, and you stop burning as soon as you leave the fire. */
    public static final String HEATPROOF = "primordia:heatproof";
    /** Fungal Maw: Nether fungus, roots and wart are full meals that pay DNA. */
    public static final String FUNGIVORE = "primordia:fungivore";
    /** Warp Gland: Dash becomes a short teleport the way you look ({@link dev.primordia.core.wild.NetherRules#BLINK_RANGE} blocks). */
    public static final String BLINK = "primordia:blink";
    /** Hollow Bones: soul sand doesn't slow you, and falls hurt less. */
    public static final String HOLLOW_BONES = "primordia:hollow_bones";
    /** Magma Treads: walk on lava while moving, like a strider, and magma blocks don't hurt. */
    public static final String LAVA_WALK = "primordia:lava_walk";
    /** Soul Howl (the Nether apex's part): Roar also slows everything it hits, like soul sand. */
    public static final String SOUL_HOWL = "primordia:soul_howl";
    /** Slag Plates: hard to knock back. */
    public static final String SLAG = "primordia:slag";
    /** Thermal Sails: gliding over lava, fire or a campfire lifts you. */
    public static final String THERMAL = "primordia:thermal";
    /** Lithic Shell (Voyage, Hush): the body keeps its own air, so an airless world never fills the exposure meter. */
    public static final String SEALED = "primordia:sealed";
    /** Abyssal Hide (Voyage, Selke): the body takes the deep sea's pressure. */
    public static final String DEEP_BODY = "primordia:deep_body";
    /** Mammoth Pelt (Voyage, Brumal): the body keeps its warmth on a frozen world. */
    public static final String INSULATED = "primordia:insulated";

    /** Gill slits: breathes under water for good ({@link dev.primordia.core.dwell.Elements}). */
    public static final String GILLS = "primordia:gills";
    /** Lung sac: a body born to the water breathes in the open air for good. */
    public static final String LUNGS = "primordia:lungs";
    /** Slime skin: a body with no lungs lasts four times as long out of water. */
    public static final String SLIME_SKIN = "primordia:slime_skin";
    /** Lidded eyes: a body born underground isn't dazzled by the open sky. */
    public static final String LIDDED_EYES = "primordia:lidded_eyes";
    /** Lure light: lifts the dark near it, and is noticed from further off. The social display has the same id. */
    public static final String GLOW = "primordia:glow";
    /** Antennae: every so often, creatures near show through rock. */
    public static final String SIDE_LINE = "primordia:side_line";
    public static final String ECHO = "primordia:echo";

    /** Spark gland on land (the Tide Pool's zap): the next bite stuns, then it recharges. */
    public static final String TOUCH_SHOCK = "primordia:touch_shock";
    /** Ink sac on land (the Tide Pool's poison cloud): a puff behind you when hurt, and the chaser loses you. */
    public static final String INK_PUFF = "primordia:ink_puff";
    /** Sucker mouth on land (the Tide Pool's drain): a bite heals you for a share of it. */
    public static final String DRAIN_BITE = "primordia:drain_bite";

    /** The stunning Space parts: in social stance, blows are held back ({@link WeaponRules#HELD_BACK}). */
    public static final String STUN_TOUCH = "primordia:stun_touch";

    /** Keys Z, X, C and G. */
    public static final int KEYS = 4;

    /** Effects the game knows how to run. The game layer adds its handlers here before data loads. */
    private static final Set<String> EFFECTS = new HashSet<>(Set.of(
            ActiveAbility.LUNGE.effect, ActiveAbility.ROAR.effect, ActiveAbility.DASH.effect, ActiveAbility.SPIT.effect));

    public static final ContentRegistry<AbilityDef> REGISTRY = new ContentRegistry<AbilityDef>("abilities")
            .builtin(BITE, AbilityDef.passive(BITE, "Bite", "Bites hit harder on an opening or from behind."))
            .builtin(SPRINT, AbilityDef.passive(SPRINT, "Sprint", "Faster while sprinting or chasing."))
            .builtin(GLIDE, AbilityDef.passive(GLIDE, "Glide", "Glide on your wings, beat them three times in the air, and take no fall damage."))
            .builtin(SWIM, AbilityDef.passive(SWIM, "Swim", "Fast in water, and holds its breath for two minutes."))
            .builtin(INTIMIDATE, AbilityDef.passive(INTIMIDATE, "Intimidate", "Hostile mobs nearby are weakened."))
            .builtin(DIG, AbilityDef.passive(DIG, "Dig", "Dig soft blocks bare-handed, and hold the Burrow key to tunnel through them."))
            .builtin(CLIMB, AbilityDef.passive(CLIMB, "Climb", "Climbs over a city's wall in a siege: walk into it."))
            .builtin(RAM, AbilityDef.passive(RAM, "Ram", "Charges a city's gate in a siege: sprint and strike it."))
            .builtin(THORNS, AbilityDef.passive(THORNS, "Quills", "Whoever hits you up close gets pricked."))
            .builtin(TAIL_SWIPE, AbilityDef.passive(TAIL_SWIPE, "Tail swipe", "Attackers behind you get swiped away."))
            .builtin(POUNCE, AbilityDef.passive(POUNCE, "Pounce", "Crouch, then leap at a target a few blocks off."))
            .builtin(NIGHT_EYES, AbilityDef.passive(NIGHT_EYES, "Night eyes", "See in the dark and spot prey further at night."))
            .builtin(STEALTH, AbilityDef.passive(STEALTH, "Stealth", "Crouch a moment to fade from sight; your first strike from hiding is an ambush."))
            .builtin(SPIT_GLAND, AbilityDef.passive(SPIT_GLAND, "Spit gland", "Lets you spit at things out of reach."))
            .builtin(Shot.QUILLS.ability, AbilityDef.passive(Shot.QUILLS.ability, "Quill shot", "Lets you loose a fan of quills at things close by."))
            .builtin(Shot.ACID.ability, AbilityDef.passive(Shot.ACID.ability, "Acid gland", "Lets you lob acid that leaves a burning pool."))
            .builtin(Shot.BEAM.ability, AbilityDef.passive(Shot.BEAM.ability, "Beam organ", "Lets you fire a fast bolt of light."))
            .builtin(Shot.RAIL.ability, AbilityDef.passive(Shot.RAIL.ability, "Rail spine", "Lets you fire a spike that hits hard from far off, after a long wind-up."))
            .builtin(Shot.STUN.ability, AbilityDef.passive(Shot.STUN.ability, "Stun gland", "Lets you fire a bolt that stuns and never kills."))
            .builtin(EarthThrow.ABILITY, AbilityDef.passive(EarthThrow.ABILITY, "Earth throw", "With no shooting part, the Spit key tears up the ground and lobs it."))
            .builtin(Shot.SPARKS.ability, AbilityDef.passive(Shot.SPARKS.ability, "Shock fan", "Lets you throw three sparks that stun and never kill."))
            .builtin(STUN_TOUCH, AbilityDef.passive(STUN_TOUCH, "Stun touch", "In social stance your bare blows and your pack's do half the damage and never kill."))
            .builtin(HEATPROOF, AbilityDef.passive(HEATPROOF, "Heatproof", "Fire and lava hurt half as much; you stop burning as soon as you leave the fire."))
            .builtin(FUNGIVORE, AbilityDef.passive(FUNGIVORE, "Fungus eater", "Nether fungus, roots and wart are full meals that earn DNA."))
            .builtin(BLINK, AbilityDef.passive(BLINK, "Blink", "Dash becomes a short teleport the way you look. Gives Dash on its own."))
            .builtin(HOLLOW_BONES, AbilityDef.passive(HOLLOW_BONES, "Hollow bones", "Soul sand doesn't slow you, and falls hurt half as much."))
            .builtin(LAVA_WALK, AbilityDef.passive(LAVA_WALK, "Lava walk", "Walk on lava while moving, like a strider. Magma blocks don't hurt."))
            .builtin(SOUL_HOWL, AbilityDef.passive(SOUL_HOWL, "Soul howl", "Your roar also slows everything it hits, like soul sand."))
            .builtin(SLAG, AbilityDef.passive(SLAG, "Slag plates", "Heavy plates: hard to knock back."))
            .builtin(THERMAL, AbilityDef.passive(THERMAL, "Thermals", "Gliding over lava, fire or a campfire lifts you up."))
            .builtin(SEALED, AbilityDef.passive(SEALED, "Sealed", "Your body keeps its own air: an airless world can't hurt you."))
            .builtin(DEEP_BODY, AbilityDef.passive(DEEP_BODY, "Deep body", "Your body takes the pressure of deep water on any world."))
            .builtin(INSULATED, AbilityDef.passive(INSULATED, "Insulated", "Your body keeps its warmth: a frozen world can't hurt you."))
            .builtin(GILLS, AbilityDef.passive(GILLS, "Gills", "Breathes under water for as long as it likes."))
            .builtin(LUNGS, AbilityDef.passive(LUNGS, "Lungs", "Breathes in the open air for as long as it likes."))
            .builtin(SLIME_SKIN, AbilityDef.passive(SLIME_SKIN, "Slime skin", "A body with no lungs lasts two minutes out of water."))
            .builtin(LIDDED_EYES, AbilityDef.passive(LIDDED_EYES, "Lidded eyes", "The open sky never dazzles you."))
            .builtin(GLOW, AbilityDef.passive(GLOW, "Glow", "Lights the dark around you, but hunters notice you from twice as far."))
            .builtin(SIDE_LINE, AbilityDef.passive(SIDE_LINE, "Side line", "Under water you feel schools and big bodies within 32 blocks. A strip at the top shows where."))
            .builtin(ECHO, AbilityDef.passive(ECHO, "Echo", "Every 20 seconds you feel where creatures near you are, even through rock."))
            .builtin(TOUCH_SHOCK, AbilityDef.passive(TOUCH_SHOCK, "Touch shock", "Your next bite stuns for a moment, then the gland recharges."))
            .builtin(INK_PUFF, AbilityDef.passive(INK_PUFF, "Ink puff", "When hurt, a puff of ink behind you makes the chaser lose you for a few seconds."))
            .builtin(DRAIN_BITE, AbilityDef.passive(DRAIN_BITE, "Drain bite", "Your bites heal you for a quarter of the damage."))
            .builtin(ActiveAbility.LUNGE.id, active(ActiveAbility.LUNGE, "Leap forward and bite the first thing you touch."))
            .builtin(ActiveAbility.ROAR.id, active(ActiveAbility.ROAR, "Push back, weaken and slow hostile mobs around you."))
            .builtin(ActiveAbility.DASH.id, active(ActiveAbility.DASH, "A quick burst forward that dodges hits for a moment."))
            .builtin(ActiveAbility.SPIT.id, active(ActiveAbility.SPIT, "Spit venom that poisons and slows, and knocks flyers down."))
            .validator(Abilities::validate);

    private static AbilityDef active(ActiveAbility a, String description) {
        return new AbilityDef(a.id, a.displayName, description, Optional.of(a));
    }

    /** Lets the game layer declare an effect it can run (before data loads). */
    public static void registerEffect(String effectId) { EFFECTS.add(effectId); }

    public static Set<String> effects() { return Set.copyOf(EFFECTS); }

    private static void validate(String id, AbilityDef def, java.util.Map<String, AbilityDef> all,
                                 java.util.function.Consumer<String> problem) {
        if (!id.contains(":")) problem.accept("ability ids need a namespace");
        if (def.name().isBlank()) problem.accept("needs a name");
        def.active().ifPresent(a -> {
            if (!EFFECTS.contains(a.effect)) problem.accept("unknown effect " + a.effect + " (known: " + EFFECTS + ")");
            if (a.cooldownTicks < 0) problem.accept("cooldown can't be negative");
            if (a.key < 0 || a.key >= KEYS) problem.accept("key must be 0 to " + (KEYS - 1));
            AbilityDef req = all.get(a.requires);
            if (req == null) problem.accept("requires unknown ability " + a.requires);
            else if (req.isActive()) problem.accept("must require a passive ability, not " + a.requires);
            for (AbilityDef other : all.values()) {
                if (other.id().equals(id) || other.active().isEmpty()) continue;
                // Only report the clash once: on the later id.
                if (other.active().get().key == a.key && other.id().compareTo(id) < 0)
                    problem.accept("key " + a.key + " is already used by " + other.id());
            }
        });
    }

    public static Optional<AbilityDef> get(String id) { return REGISTRY.get(id); }

    /** Display name for an ability id; the id's path when it isn't registered. */
    public static String displayName(String id) {
        return get(id).map(AbilityDef::name).orElse(id.substring(id.indexOf(':') + 1));
    }

    /** Active abilities by key. */
    public static List<ActiveAbility> active() {
        List<ActiveAbility> out = new ArrayList<>();
        for (AbilityDef d : REGISTRY.all().values()) d.active().ifPresent(out::add);
        out.sort(Comparator.comparingInt((ActiveAbility a) -> a.key).thenComparing(a -> a.id));
        return out;
    }
}
