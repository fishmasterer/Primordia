package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.hero.HeroSkill;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.SpaceTests;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.nest.Fainting;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** What the Test menu does with heroes: {@code /primordia test hero <what>}. */
public final class HeroTools {
    private HeroTools() {}

    public static final List<String> WHAT = List.of("make", "skill 50", "skill 100", "down", "heal");

    public static String act(ServerPlayer p, String what) {
        if (what.equals("make")) return make(p);
        Hero h = Heroes.owned(p.server, p.getUUID()).stream().findFirst().orElse(null);
        if (h == null) return SpaceTests.NO + "you have no hero: use test hero make in a town of yours";
        return switch (what) {
            case "skill 50" -> skills(p, h, 50);
            case "skill 100" -> skills(p, h, 100);
            case "down" -> {
                if (!(p.serverLevel().getEntity(h.id()) instanceof CreatureEntity c)) yield SpaceTests.NO + h.name() + " isn't near";
                Fainting.faint(c);
                yield h.name() + " is hurt for a day";
            }
            case "heal" -> {
                Fainting.well(p);
                yield "Your hurt companions are well. They stand at your Nest or Totem, or wait in Storage";
            }
            default -> SpaceTests.NO + "use one of: " + String.join(", ", WHAT);
        };
    }

    /** A new companion beside the player, who is a hero of theirs. */
    public static String make(ServerPlayer p) {
        if (Heroes.room(p.server, p.getUUID(), Hero.Kind.COMPANION) == 0) return "You have as many companion heroes as you can";
        CreatureEntity c = Primordia.CREATURE.get().create(p.serverLevel());
        if (c == null) return SpaceTests.NO + "nobody came";
        c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        c.moveTo(p.getX() + 1, p.getY(), p.getZ(), p.getYRot(), 0);
        c.tame(p);
        c.setHealth(c.getMaxHealth());
        p.serverLevel().addFreshEntity(c);
        if (Heroes.name(p, c)) return c.givenName() + " is a hero now";
        c.discard();
        return SpaceTests.NO + "you need a town first";
    }

    /** Every skill at a level, with nothing chosen yet. */
    private static String skills(ServerPlayer p, Hero h, int level) {
        Hero now = h;
        for (HeroSkill s : HeroSkill.values()) now = now.withPoints(s, HeroRules.pointsFor(level));
        Heroes.forTestsPut(p.server, now);
        return "Every skill of " + h.name() + " is at " + level;
    }

    /** One skill of the first hero at a level, for the Heroes guide. */
    public static void skill(ServerPlayer p, HeroSkill s, int level) {
        Heroes.owned(p.server, p.getUUID()).stream().findFirst().ifPresent(h -> Heroes.forTestsPut(p.server, h.withPoints(s, HeroRules.pointsFor(level))));
    }
}
