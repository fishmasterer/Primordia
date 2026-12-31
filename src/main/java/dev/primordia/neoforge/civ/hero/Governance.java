package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.tribe.KinStory;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.tribe.KinStories;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Berths;
import dev.primordia.neoforge.voyage.ColonyGovernors;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Heroes who govern (docs/heroes.md, "Governors"): one for the town, who lives in it, and one for each city it holds and each colony, who is away
 * there as a captain is ({@link Captains}). What they are good at counts for that place alone.
 */
final class Governance {
    private Governance() {}

    static Optional<Hero> of(MinecraftServer server, Town t, UUID place) {
        return Heroes.book(server).heroes().values().stream().filter(h -> governs(h, place) && stop(server, t, h).isEmpty()).findFirst();
    }

    private static boolean governs(Hero h, UUID place) {
        return h.duty().kind() == Duty.Kind.GOVERN && h.duty().of().equals(place);
    }

    /** Why a governor governs no more, a key under {@code civ.heroes.governor}, or "". One whose player leaves the team gives up the place. */
    private static String stop(MinecraftServer server, Town t, Hero h) {
        UUID place = h.duty().of();
        if (RivalCities.townOf(server, h.owner()).filter(x -> x.id().equals(t.id())).isEmpty()) return "left";
        if (place.equals(t.id())) return TribeSavedData.get(server).withMember(h.id()).filter(x -> x.id().equals(t.id())).isPresent() ? "" : "moved";
        if (!held(server, t, place)) return "lost";
        return Captains.away(server, h) && !Berths.aboard(server, h.id()) ? "" : "moved";
    }

    static boolean holds(MinecraftServer server, Town t, UUID city) {
        return RivalCityData.get(server).existing(city, t.id()).filter(CityStanding::holds).isPresent();
    }

    /** Whether a place outside the town is its to govern: a city it holds, or a colony of its. */
    static boolean held(MinecraftServer server, Town t, UUID place) {
        return holds(server, t, place) || ColonyGovernors.of(server, t.id(), place).isPresent();
    }

    static String name(MinecraftServer server, Town t, UUID place) {
        return place.equals(t.id()) ? t.name() : RivalCityData.get(server).get(place).map(RivalCity::name)
                .orElseGet(() -> ColonyGovernors.of(server, t.id(), place).map(ColonyGovernors::name).orElse(""));
    }

    static Optional<Genome> body(MinecraftServer server, Hero h) {
        return HeroDesk.body(server, h.owner(), h.id(), HeroDesk.find(server, h.id()));
    }

    /** Every few seconds, for a hero whose player is on: a governor whose place is lost to them is none. */
    static void look(MinecraftServer server, Hero h) {
        if (h.duty().kind() != Duty.Kind.GOVERN) return;
        Town t = RivalCities.townOf(server, h.owner()).orElse(null);
        String why = t == null ? "left" : stop(server, t, h);
        if (why.isEmpty()) return;
        ServerPlayer p = server.getPlayerList().getPlayer(h.owner());
        Heroes.duty(server, h.id(), Duty.NONE);
        if (p != null) Notify.event(p, "town", "civ.heroes.governor." + why, h.name());
    }

    /** Why a hero can't be sent to govern a place now, a key under {@code civ.heroes.duty.stop}, or "". */
    static String stop(ServerPlayer p, Town t, Hero h, UUID place) {
        MinecraftServer server = p.server;
        if (!Roles.may(server, t, p.getUUID(), TownRoles.Act.BUILD)) return "steward";
        if (h.duty().kind().leads()) return "leads";
        if (h.duty().kind() == Duty.Kind.CARAVAN) return "caravan";
        if (h.duty().kind() == Duty.Kind.HELP) return "helps";
        if (h.duty().errand().isPresent()) return "sent";
        Optional<Tribe> lives = TribeSavedData.get(server).withMember(h.id());
        if (place.equals(t.id())) return lives.filter(x -> x.id().equals(t.id())).isPresent() ? "" : "must_live";
        if (!held(server, t, place)) return "not_held";
        if (Berths.aboard(server, h.id())) return "crews";
        if (h.duty().kind() == Duty.Kind.GOVERN && !h.duty().of().equals(t.id())) return ""; // from one city to another
        return Captains.away(server, h) || body(p, h) != null ? "" : "not_with_you";
    }

    /** The creature of a hero who could set out now: it goes with the player, or lives in the town and is about. */
    @Nullable
    static CreatureEntity body(ServerPlayer p, Hero h) {
        CreatureEntity c = HeroDesk.find(p.server, h.id());
        return c != null && !c.isDowned() && (Heroes.near(p, c) || TribeSavedData.get(p.server).withMember(h.id()).isPresent()) ? c : null;
    }

    /** A hero goes off to a place where nobody sees them, if they aren't away already. False if they can't. */
    static boolean leaves(ServerPlayer p, Hero h) {
        if (Captains.away(p.server, h)) return true;
        CreatureEntity c = body(p, h);
        if (c == null) return false;
        if (TribeSavedData.get(p.server).withMember(h.id()).isPresent()) {
            Tribes.lost(p.server, h.id());
            Ownership.assign(c, Owner.player(p.getUUID()));
        }
        return CreatureStorage.store(p, c, true);
    }

    /** Makes a hero the governor of a place in place of whoever is. */
    static boolean set(ServerPlayer p, UUID hero, UUID place) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        Hero h = Heroes.get(server, hero).filter(x -> x.owner().equals(p.getUUID())).orElse(null);
        if (t == null || h == null || !stop(p, t, h, place).isEmpty()) return false;
        if (!place.equals(t.id()) && !leaves(p, h)) return false;
        settle(server, t, h);
        for (Hero x : List.copyOf(Heroes.book(server).heroes().values())) if (governs(x, place) && !x.id().equals(hero)) {
            ServerPlayer theirs = x.owner().equals(p.getUUID()) ? null : server.getPlayerList().getPlayer(x.owner());
            if (theirs != null) Notify.event(theirs, "town", "civ.heroes.governor.replaced", h.name(), x.name(), name(server, t, place));
            relieve(server, x);
        }
        ColonyGovernors.settle(server, t.id(), place);
        Heroes.duty(server, hero, Duty.of(Duty.Kind.GOVERN, place));
        KinStories.tell(server, hero, KinStory.Kind.GOVERNED, name(server, t, place));
        Notify.event(p, "town", "civ.heroes.governor.set", h.name(), name(server, t, place));
        return true;
    }

    /** The place a hero governs now is about to lose them: a colony's spice so far is what it made with them. */
    private static void settle(MinecraftServer server, Town t, Hero h) {
        if (h.duty().kind() == Duty.Kind.GOVERN) ColonyGovernors.settle(server, t.id(), h.duty().of());
    }

    /** A colony is gone, whether or not its governor's player is on. */
    static void gone(MinecraftServer server, UUID place, String dim, double x, double z) {
        for (Hero h : List.copyOf(Heroes.book(server).heroes().values())) if (governs(h, place)) Captains.back(server, h, dim, x, z);
    }

    /** A governor leaves the place. */
    static void relieve(MinecraftServer server, Hero h) {
        Town t = RivalCities.townOf(server, h.owner()).orElse(null);
        Outpost o = t == null ? null : ColonyGovernors.of(server, t.id(), h.duty().of()).orElse(null);
        if (o != null) {
            ColonyGovernors.settle(server, t.id(), h.duty().of());
            Captains.back(server, h, o.dim(), o.x(), o.z());
            return;
        }
        RivalCity c = RivalCityData.get(server).get(h.duty().of()).orElse(null);
        if (c == null) Heroes.duty(server, h.id(), Duty.NONE);
        else Captains.back(server, h, c.dim(), c.x(), c.z());
    }
}
