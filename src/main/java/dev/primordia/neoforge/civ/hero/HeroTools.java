package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.skill.Skill;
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

    public static final List<String> WHAT = List.of("make", "skill 150", "skill 300", "down", "heal", "raid", "fed_up", "ask", "ask share");

    public static String act(ServerPlayer p, String what) {
        if (what.equals("make")) return make(p);
        if (what.startsWith("ask")) return dev.primordia.neoforge.civ.war.MarchTalk.forTestsAsk(p, what.equals("ask") ? java.util.Optional.empty() : java.util.Optional.of(dev.primordia.core.civ.war.MarchEvent.SHARE))
                ? "Your troops want a word with you: right-click one of them" : SpaceTests.NO + "you need a party of 8 or more, and there must be something to ask about";
        Hero h = Heroes.owned(p.server, p.getUUID()).stream().findFirst().orElse(null);
        if (h == null) return SpaceTests.NO + "you have no hero: use test hero make in a town of yours";
        return switch (what) {
            case "skill 150" -> skills(p, h, 150);
            case "skill 300" -> skills(p, h, 300);
            case "down" -> {
                if (!(p.serverLevel().getEntity(h.id()) instanceof CreatureEntity c)) yield SpaceTests.NO + h.name() + " isn't near";
                Fainting.faint(c);
                yield h.name() + " is hurt for a day";
            }
            case "heal" -> {
                Fainting.well(p);
                yield "Your hurt companions are well. They stand at your Nest or Totem, or wait in Storage";
            }
            case "raid" -> {
                HeroHearts.did(p.server, dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).orElseThrow().id(), dev.primordia.core.civ.rival.TownName.Deed.RAIDED_TRIBE);
                Hero now = Heroes.get(p.server, h.id()).orElse(h);
                HeroHearts.look(p, now);
                yield now.name() + " feels " + now.heart().feels() + " about following you";
            }
            case "fed_up" -> {
                HeroHearts.forTestsPut(p.server, h.id(), new dev.primordia.core.civ.hero.HeroHeart(h.heart().temper(), -45, java.util.Optional.empty(), -1, -1, -1, -1, false, true));
                yield h.name() + " feels -45 about following you";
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
        for (Skill s : HeroRules.SKILLS) now = now.withSkill(s.fights() ? Heroes.fights(p.server, h) : s, level);
        Heroes.forTestsPut(p.server, now);
        return "Every skill of " + h.name() + " is at " + level;
    }

    /** One skill of the first hero at a level, for the Heroes guide. */
    public static void skill(ServerPlayer p, Skill s, int level) {
        Heroes.owned(p.server, p.getUUID()).stream().findFirst().ifPresent(h -> Heroes.forTestsPut(p.server, h.withSkill(s, level)));
    }

    /** The first hero as one who came for pay and can't bear raids, with nothing against anybody yet. */
    public static void kind(ServerPlayer p) {
        Heroes.owned(p.server, p.getUUID()).stream().findFirst().ifPresent(h -> Heroes.forTestsPut(p.server, h.withPay(HeroRules.PAY, 0)
                .with(dev.primordia.core.civ.hero.HeroHeart.of(dev.primordia.core.civ.hero.HeroHeart.Temper.KIND))));
    }
}
