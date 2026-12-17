package dev.primordia.core.part;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * The editor's part list, sorted into categories you can page through, with a search and an ability filter, so the
 * 200-odd parts (with tiers) stay easy to find. Every part is in exactly one category besides {@link Category#ALL}.
 */
public final class PartCategories {
    private PartCategories() {}

    public enum Category {
        ALL("All parts"),
        MOUTHS("Mouths"),
        EYES("Eyes"),
        LEGS("Legs"),
        ARMS("Arms"),
        WINGS_FINS("Wings and fins"),
        WEAPONS("Horns and weapons"),
        ARMOUR("Armour"),
        BODY("Body and head"),
        SENSES("Senses and looks");

        public final String title;

        Category(String title) { this.title = title; }

        /** The lang key under primordia.ui: editor.cat.<name>. */
        public String key() { return "editor.cat." + name().toLowerCase(Locale.ROOT); }
    }

    /** Where a part goes: by slot first, then a detail part by what it does (attack, defence, or senses). */
    public static Category of(PartDefinition d) {
        String path = d.id().substring(d.id().indexOf(':') + 1);
        switch (d.slot().kind()) {
            case MOUTH: return Category.MOUTHS;
            case EYES: return Category.EYES;
            case LEG: return Category.LEGS;
            case ARM: return Category.ARMS;
            case WING: case FIN: return Category.WINGS_FINS;
            case BODY: return path.startsWith("body_") ? Category.ARMOUR : Category.BODY;
            default: break;
        }
        if (path.startsWith("head_")) return Category.BODY;
        if (path.startsWith("tail_fins")) return Category.WINGS_FINS;
        Stats s = d.stats();
        if (s.attack() > 0 || !d.moves().isEmpty()) return Category.WEAPONS;
        if (s.defence() > s.perception()) return Category.ARMOUR;
        return Category.SENSES;
    }

    /**
     * The parts to list: in {@code category}, granting {@code ability} (empty for any), and whose shown name contains
     * {@code query} (case ignored; empty for any). Keeps the input order.
     */
    public static List<PartDefinition> filter(Collection<PartDefinition> parts, Category category, String ability, String query,
                                              Function<String, String> name) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<PartDefinition> out = new ArrayList<>();
        for (PartDefinition d : parts) {
            if (category != Category.ALL && of(d) != category) continue;
            if (ability != null && !ability.isEmpty() && !d.abilities().contains(ability)) continue;
            if (!q.isEmpty() && !name.apply(d.id()).toLowerCase(Locale.ROOT).contains(q)
                    && !d.id().toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(d);
        }
        return out;
    }

    /** The abilities any of these parts grant, sorted, for the ability filter. */
    public static List<String> abilities(Collection<PartDefinition> parts) {
        TreeSet<String> all = new TreeSet<>();
        for (PartDefinition d : parts) all.addAll(d.abilities());
        return List.copyOf(all);
    }
}
