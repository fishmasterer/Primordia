package dev.primordia.core.part;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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
        EARS("Ears and feelers"),
        HEAD("Head shapes"),
        BODY("Body shapes"),
        KITS("Whole bodies"),
        LEGS("Legs"),
        ARMS("Arms"),
        WINGS("Wings"),
        FINS("Fins"),
        TAILS("Tails"),
        WEAPONS("Horns and weapons"),
        ARMOUR("Hides and armour"),
        CRESTS("Crests and glows");

        public final String title;

        Category(String title) { this.title = title; }

        /** The lang key under primordia.ui: editor.cat.<name>. */
        public String key() { return "editor.cat." + name().toLowerCase(Locale.ROOT); }
    }

    /** The shelf's few groups, each a place on the body, so any part is two clicks away. */
    public enum Group {
        BODY(Category.KITS, Category.BODY),
        HEAD(Category.MOUTHS, Category.EYES, Category.EARS, Category.HEAD),
        LEGS(Category.LEGS),
        ARMS(Category.ARMS),
        BACK(Category.WINGS, Category.CRESTS),
        TAIL(Category.TAILS, Category.FINS),
        WEAPONS(Category.WEAPONS),
        SKIN(Category.ARMOUR);

        public final List<Category> categories;

        Group(Category... categories) { this.categories = List.of(categories); }

        /** The lang key under primordia.ui: editor.group.<name>. */
        public String key() { return "editor.group." + name().toLowerCase(Locale.ROOT); }

        /** The group holding a category; null for {@link Category#ALL}. */
        public static Group of(Category c) {
            for (Group g : values()) if (g.categories.contains(c)) return g;
            return null;
        }
    }

    /** The parts of one group, category by category in the group's own order. */
    public static List<PartDefinition> in(Collection<PartDefinition> parts, Group group) {
        List<PartDefinition> out = new ArrayList<>();
        for (Category c : group.categories) for (PartDefinition d : parts) if (of(d) == c) out.add(d);
        return out;
    }

    /** Parts found by what they are called or by an ability they give, whatever group they are in. */
    public static List<PartDefinition> search(Collection<PartDefinition> parts, String query, Function<String, String> name) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<PartDefinition> out = filter(parts, Category.ALL, "", q, name);
        // "Fangs" are found by "mouth" too: the id says what kind of part it is where the name doesn't.
        if (!q.isEmpty()) for (PartDefinition d : parts) if (!out.contains(d) && d.id().substring(d.id().indexOf(':') + 1).replace('_', ' ').contains(q)) out.add(d);
        for (PartDefinition d : parts) if (!out.contains(d) && d.abilities().stream().anyMatch(a -> name.apply(a).toLowerCase(Locale.ROOT).contains(q))) out.add(d);
        return out;
    }

    /** Where a part goes: by slot first, then a detail part by where it sits, then by what it does (attack, defence, or looks). */
    public static Category of(PartDefinition d) {
        String path = d.id().substring(d.id().indexOf(':') + 1);
        switch (d.slot().kind()) {
            case MOUTH: return Category.MOUTHS;
            case EYES: return Category.EYES;
            case LEG: return Category.LEGS;
            case ARM: return Category.ARMS;
            case WING: return Category.WINGS;
            case FIN: return Category.FINS;
            case BODY: return path.startsWith("kit_") ? Category.KITS : path.startsWith("torso_") || path.startsWith("hollow_") || path.equals("lung_sac") || path.equals("side_line") ? Category.BODY : Category.ARMOUR;
            default: break;
        }
        if (path.startsWith("head_") || path.equals("gill_slits") || path.endsWith("_gills")) return Category.HEAD;
        if (path.startsWith("tail_") || path.startsWith("detail_tail_") || path.equals("bee_stinger") || path.equals("fox_brush")) return Category.TAILS;
        if (path.startsWith("ear_") || path.startsWith("ears_") || path.endsWith("antennae") || path.endsWith("barbels")) return Category.EARS;
        Stats s = d.stats();
        if (s.attack() > 0 || !d.moves().isEmpty()) return Category.WEAPONS;
        if (s.defence() > s.perception()) return Category.ARMOUR;
        return Category.CRESTS;
    }

    /** The climates only planets have ({@code dev.primordia.core.wild.Climate}). */
    private static final Set<String> PLANETS = Set.of("primordia:is_hush", "primordia:is_selke", "primordia:is_scald", "primordia:is_brumal", "primordia:is_verdance", "primordia:is_loft");

    /** Whether a part can only be found on other planets, so it isn't listed until the player is in the Space stage or has it. */
    public static boolean fromSpace(PartDefinition d) {
        return d.unlock().type().id().equals("alien") || d.unlock().type().id().equals("space") || PLANETS.contains(d.unlock().where());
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
