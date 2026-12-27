package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.hero.HeroSkill;
import dev.primordia.neoforge.civ.rival.PlayerCaravans;
import dev.primordia.neoforge.nest.CreatureStorage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

/** Heroes who lead a caravan of their player's (docs/heroes.md, "Caravans"): they are away as a captain is ({@link Captains}). */
public final class CaravanLeaders {
    private CaravanLeaders() {}

    /** The heroes who are with a player and free to go. */
    public static List<Hero> free(ServerPlayer p) {
        return Captains.fights(p) ? List.of() : Heroes.owned(p.server, p.getUUID()).stream().filter(h -> h.duty().kind() == Duty.Kind.NONE && Captains.body(p, h) != null).toList();
    }

    /** One of those leaves their player for a caravan. */
    public static boolean go(ServerPlayer p, UUID hero) {
        return free(p).stream().anyMatch(h -> h.id().equals(hero)) && CreatureStorage.store(p, Captains.body(p, Heroes.get(p.server, hero).orElseThrow()), true);
    }

    public static void leads(MinecraftServer server, UUID hero, UUID caravan) {
        Heroes.duty(server, hero, Duty.of(Duty.Kind.CARAVAN, caravan));
    }

    /** What a caravan pays its owner teaches who leads it. */
    public static void paid(MinecraftServer server, UUID hero, double money) {
        Heroes.learn(server, hero, HeroSkill.TRADING, HeroRules.traded(money));
    }

    /** The caravan is no more, at a place its hero is safe in. */
    public static void back(MinecraftServer server, UUID hero, String dim, double x, double z) {
        Heroes.get(server, hero).filter(h -> h.duty().kind() == Duty.Kind.CARAVAN).ifPresent(h -> Captains.back(server, h, dim, x, z));
    }

    /** The caravan was taken: its hero is as badly off as any who is beaten. */
    public static void lost(MinecraftServer server, UUID hero) {
        Heroes.get(server, hero).filter(h -> h.duty().kind() == Duty.Kind.CARAVAN).ifPresent(h -> Captains.hurt(server, h));
    }

    /** Every few seconds, for a hero whose player is on: one who was taken out of Storage leads no caravan, and one whose caravan is gone is back. */
    static void look(MinecraftServer server, Hero h) {
        if (h.duty().kind() != Duty.Kind.CARAVAN) return;
        if (!Captains.away(server, h)) {
            Heroes.duty(server, h.id(), Duty.NONE);
            PlayerCaravans.callIn(server, h.duty().of());
        } else if (!PlayerCaravans.out(server, h.duty().of())) Captains.back(server, h, "", 0, 0);
    }
}
