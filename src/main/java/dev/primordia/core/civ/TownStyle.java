package dev.primordia.core.civ;

import dev.primordia.core.tribe.TribeCard;

import java.util.Optional;
import java.util.Set;

/**
 * A town's starting style, from how its tribe won its rivals. Spore set the first city's type from the tribal stage
 * the same way (aggressive tribes became military cities, friendly ones religious, a mix economic), but there the type
 * also decided how every rival treated you, which players disliked (civilization-stage-research.md, 7.2). Here a style
 * only makes a few buildings cheaper and locks nothing.
 */
public enum TownStyle {
    /** Most rivals won by raids. */
    MARTIAL(TribeCard.AGGRESSIVE, "Martial", Set.of("barracks", "watchtower", "wall")),
    /** Most rivals won by trade, or an even split (Spore's mixed outcome). */
    MERCANTILE(TribeCard.INDUSTRIOUS, "Mercantile", Set.of("market", "workshop", "granary")),
    /** Most rivals won by the chief's trials. */
    HEARTHBOUND(TribeCard.FRIENDLY, "Hearthbound", Set.of("house", "temple"));

    /** What a style takes off its buildings' cost, in percent. */
    public static final int DISCOUNT_PERCENT = 20;

    public final TribeCard card;
    public final String displayName;
    /** Building kinds this style builds cheaper. The buildings come in a later release; the names are their ids. */
    public final Set<String> cheaper;

    TownStyle(TribeCard card, String displayName, Set<String> cheaper) {
        this.card = card;
        this.displayName = displayName;
        this.cheaper = cheaper;
    }

    /** The style for a tribe's card. A tribe that never earned one (rivals won before cards existed) is Mercantile. */
    public static TownStyle of(Optional<TribeCard> card) {
        if (card.isEmpty()) return MERCANTILE;
        for (TownStyle s : values()) if (s.card == card.get()) return s;
        return MERCANTILE;
    }

    /** A building's cost in this style: {@link #DISCOUNT_PERCENT} off the kinds it favours, rounded up. */
    public int cost(String buildingKind, int base) {
        if (!cheaper.contains(buildingKind)) return base;
        return (base * (100 - DISCOUNT_PERCENT) + 99) / 100;
    }

    /** One line for the founding screen, e.g. "Houses and temples 20% cheaper". */
    public String perk() {
        var kinds = cheaper.stream().sorted().map(k -> k + "s").toList();
        String list = kinds.size() == 1 ? kinds.get(0)
                : String.join(", ", kinds.subList(0, kinds.size() - 1)) + " and " + kinds.get(kinds.size() - 1);
        return Character.toUpperCase(list.charAt(0)) + list.substring(1) + " " + DISCOUNT_PERCENT + "% cheaper";
    }

    public static TownStyle parse(String name) {
        for (TownStyle s : values()) if (s.name().equals(name)) return s;
        return MERCANTILE;
    }
}
