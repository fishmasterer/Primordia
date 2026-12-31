package dev.primordia.neoforge.social;

import dev.primordia.neoforge.civ.CityFolk;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.Alliances;
import dev.primordia.neoforge.tribe.EarlyDeeds;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.ColonyThreats;
import dev.primordia.neoforge.voyage.ShipPowers;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import net.minecraft.server.level.ServerPlayer;

/**
 * Whether a creature is one of somebody's people, and so is never befriended: not by displays, food, a hand held out or after a
 * knock-out (docs/befriending.md). Every way to win one over asks here. A Nest's raiders are wild and may be calmed, so
 * {@code Raids.RAIDER_TAG} alone says nothing: it is also on everyone that plant-eaters shouldn't flee from.
 */
public final class Belongs {
    private Belongs() {}

    /** Server: a player's, a tribe's or a city's, a soldier of any side, a shipmate, or sent by any of them. */
    public static boolean toSomebody(CreatureEntity c) {
        return c.isTame() || c.groupOwner().isPresent() || c.aboard() != null || RivalCamps.unwonMember(c) || CityFolk.is(c) || Armies.madeHere(c)
                || ImpressEncounter.spokenTo(c) || Alliances.sent(c) || ColonyThreats.raids(c) || ShipPowers.called(c) || HqVisits.staff(c);
    }

    /** Server: whether this player can't befriend it. A creature may win a few of a free tribe over, who stay with their tribe ({@link EarlyDeeds}). */
    public static boolean barred(ServerPlayer p, CreatureEntity c) {
        return toSomebody(c) && !EarlyDeeds.mayBefriend(p, c);
    }

    /** Tells a player who greeted or fed one why it won't be befriended, or lets a rival chief speak. */
    public static void refuse(ServerPlayer p, CreatureEntity c, boolean greeting) {
        if (RivalCamps.unwonMember(c)) {
            if (greeting && EarlyDeeds.refuses(p, c)) return;
            if (greeting && RivalCamps.isChief(c)) RivalCamps.chiefTalk(p, c);
            else RivalCamps.refuseBefriend(p, c);
        } else if (CityFolk.is(c)) CityFolk.refuseBefriend(p, c);
        else Notify.bar(p, Notify.Tone.NOTE, Armies.madeHere(c) ? "social.belongs.soldier" : "social.belongs.somebody");
    }
}
