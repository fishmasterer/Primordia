package dev.primordia.core.text;

import java.util.Map;
import java.util.Optional;

/**
 * News that stays at the edge of the screen as a small picture until the Journal is opened, as Bannerlord's does: a war, a siege, somebody
 * lost, a peace, an offer. Told by the key of its message, so whoever sends the news needn't know. Everything else is a pop-up and no more.
 */
public final class Keeps {
    private Keeps() {}

    /** What it is about, with its picture (one of the kit's icons) and whether it is bad news. */
    public enum Kind {
        WAR("attack", true), SIEGE("armour", true), LOSS("downed", true), PEACE("heart_social", false), OFFER("role_trader", false);

        public final String icon;
        public final boolean bad;

        Kind(String icon, boolean bad) {
            this.icon = icon;
            this.bad = bad;
        }
    }

    /** What every message key starts with. */
    public static final String PREFIX = "primordia.msg.";

    public static final Map<String, Kind> KEYS = Map.ofEntries(
            Map.entry("civ.town_war.declared", Kind.WAR), Map.entry("civ.town_war.declared.strength", Kind.WAR), Map.entry("civ.town_war.declared.border", Kind.WAR),
            Map.entry("civ.town_war.declared.land", Kind.WAR), Map.entry("civ.diplomacy.they_denounce", Kind.WAR),
            Map.entry("civ.player_sieges.declared", Kind.SIEGE), Map.entry("civ.town_war.city_besieged", Kind.SIEGE), Map.entry("civ.held_town.assault", Kind.SIEGE),
            Map.entry("civ.lord_siege.yours", Kind.SIEGE), Map.entry("civ.town_raids.army_set_out", Kind.SIEGE), Map.entry("civ.town_raids.messenger_from_martial_city", Kind.SIEGE),
            Map.entry("civ.heroes.died", Kind.LOSS), Map.entry("civ.heroes.left", Kind.LOSS), Map.entry("civ.heroes.captain_lost", Kind.LOSS), Map.entry("civ.held_town.taken", Kind.LOSS),
            Map.entry("civ.rival_cities.no_longer_answers", Kind.LOSS), Map.entry("civ.free_cities.lost_hold", Kind.LOSS), Map.entry("civ.caravan.lost", Kind.LOSS),
            Map.entry("civ.town_war.peace", Kind.PEACE), Map.entry("civ.held_town.peace", Kind.PEACE),
            Map.entry("civ.town_war.offer", Kind.OFFER), Map.entry("civ.town_war.peace_offered", Kind.OFFER), Map.entry("civ.union.offer", Kind.OFFER),
            Map.entry("civ.trade_deals.offers_contract", Kind.OFFER));

    /** What a message with this whole key is, if it is one that waits. */
    public static Optional<Kind> of(String key) {
        return key.startsWith(PREFIX) ? Optional.ofNullable(KEYS.get(key.substring(PREFIX.length()))) : Optional.empty();
    }
}
