package dev.primordia.neoforge.client;

import com.mojang.math.Axis;
import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.ShareCode;
import dev.primordia.core.journal.Catalogue;
import dev.primordia.core.journal.Catalogue.Card;
import dev.primordia.core.journal.Catalogue.Fact;
import dev.primordia.core.journal.Catalogue.Kind;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.editor.DesignLibrary;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.tribe.Outfits;
import dev.primordia.neoforge.voyage.Catalogues;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.RelicHunt;
import dev.primordia.neoforge.work.Blueprints;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * The journal's cards of what was built and met, client side: the cards the server sent, the filter, how each kind is
 * drawn, and what can be done with a card. {@link JournalScreen} lays it out.
 */
public final class JournalCatalogue {
    private JournalCatalogue() {}

    private static List<Card> cards = List.of(), shelf = List.of();
    private static Set<String> favourites = Set.of();
    private static boolean shelfOn, operator, asked;

    /** 0 is everything, 1 the favourites, then each kind, then the shared shelf. */
    private static int filter;

    /** What the last press did ("Copied"), for a few seconds. */
    private static String said = "";
    private static long saidAt;

    /** The list as last filtered, kept until something it depends on changes: the screen asks several times a frame. */
    private static List<Card> shown;
    private static String shownFor = "";

    /** Something a card offers: a lang key suffix, and what it does. */
    record Action(String key, Runnable go) {}

    // ---- from the server ---------------------------------------------------------------------------------------

    /** Asks the server for the tab. */
    static void ask() {
        if (Minecraft.getInstance().getConnection() != null) send(Catalogues.Act.OPEN, "");
    }

    private static void send(String what, String id) {
        PacketDistributor.sendToServer(new Catalogues.Act(what, id));
    }

    public static void receive(CompoundTag t) {
        cards = Catalogues.read(t, "Cards");
        shelf = Catalogues.read(t, "Shelf");
        Set<String> liked = new HashSet<>();
        for (Tag x : t.getList("Favourites", Tag.TAG_STRING)) liked.add(x.getAsString());
        favourites = liked;
        shelfOn = t.getBoolean("ShelfOn");
        operator = t.getBoolean("Operator");
        asked = true;
        shown = null;
        if (filter >= filters()) filter = 0;
    }

    /** Codes the server has sent, by card. */
    private static final Map<String, String> CODES = new java.util.HashMap<>();
    private static long codeAskedAt;

    public static void receive(Catalogues.Look l) {
        CODES.put(l.id(), l.code());
    }

    /** A card with its design's code, which is asked for the first time the card is looked at; "" until it comes. */
    static Card coded(Card c) {
        if (!Catalogues.coded(c.kind()) || !c.look().isEmpty()) return c;
        String code = CODES.get(c.id());
        if (code != null) return c.withLook(code);
        if (Util.getMillis() - codeAskedAt > 250 && Minecraft.getInstance().getConnection() != null) {
            codeAskedAt = Util.getMillis();
            send(Catalogues.Act.LOOK, c.id());
        }
        return c;
    }

    /** Leaving a world: the next one's cards are its own. */
    static void forget() {
        cards = shelf = List.of();
        favourites = Set.of();
        shelfOn = operator = asked = false;
        CODES.clear();
        shown = null;
    }

    static boolean asked() {
        return asked;
    }

    // ---- the list ----------------------------------------------------------------------------------------------

    private static int filters() {
        return 2 + Kind.values().length + (shelfOn ? 1 : 0);
    }

    static void turnFilter(int by) {
        filter = Math.floorMod(filter + by, filters());
    }

    static boolean onShelf() {
        return filter == 2 + Kind.values().length;
    }

    static String filterName() {
        return Tidepool.tr("journal.catalogue.filter." + (filter == 0 ? "all" : filter == 1 ? "favourites" : onShelf() ? "shelf" : Kind.values()[filter - 2].id));
    }

    /** Every card, whatever the filter. */
    static List<Card> all() {
        return cards;
    }

    /** Shows everything, and gives the row a card is on. */
    static int rowOf(Card c) {
        filter = 0;
        var all = shown();
        for (int i = 0; i < all.size(); i++) if (all.get(i).id().equals(c.id())) return i;
        return 0;
    }

    /** The kit's sprite for a kind. */
    static String sign(Kind k) {
        return switch (k) {
            case CREATURE -> "icon_parts";
            case OUTFIT -> "icon_armour";
            case HUT, BUILDING -> "plan_house";
            case VEHICLE -> "icon_role_hauler";
            case SHIP -> "icon_compass_ship";
            case PLANET -> "icon_compass_unknown";
            case STAR -> "icon_lantern";
            case EMPIRE -> "icon_crown";
            case RELIC -> "icon_dna";
        };
    }

    static List<Card> shown() {
        String now = String.valueOf(filter);
        if (shown == null || !now.equals(shownFor)) {
            Kind kind = filter < 2 || onShelf() ? null : Kind.values()[filter - 2];
            // The favourites are of both: a design liked on the shelf is found here too.
            List<Card> from = new ArrayList<>(onShelf() ? shelf : cards);
            if (filter == 1) shelf.stream().filter(s -> cards.stream().noneMatch(c -> c.id().equals(s.id()))).forEach(from::add);
            shown = Catalogue.show(from.stream().map(c -> c.name().isEmpty() ? named(c) : c).toList(), kind, filter == 1, favourites, "");
            shownFor = now;
        }
        return shown;
    }

    /** A card whose name is in the lang file, with that name, so it can be searched and sorted by it. */
    private static Card named(Card c) {
        return new Card(c.kind(), c.id(), name(c), c.maker(), c.where(), c.day(), c.look(), c.made(), c.facts());
    }

    static String name(Card c) {
        if (!c.name().isEmpty()) return c.name();
        return switch (c.kind()) {
            case RELIC -> I18n.get("primordia.relic." + c.look());
            case OUTFIT -> Tidepool.tr("journal.catalogue.outfit_of", c.maker());
            default -> Tidepool.tr("journal.catalogue.kind." + c.kind().id);
        };
    }

    static String sub(Card c) {
        String kind = Tidepool.tr("journal.catalogue.kind." + c.kind().id);
        return (favourites.contains(c.id()) ? "* " : "") + (c.maker().isEmpty() || c.kind() == Kind.OUTFIT ? kind : kind + ", " + c.maker());
    }

    // ---- the card ----------------------------------------------------------------------------------------------

    static String value(Fact f) {
        return f.key().equals("star") ? Tidepool.tr("voyage.star." + f.value()) : f.value();
    }

    /** Who made it, and where and when it was met. */
    static List<String> lines(Card c, UnaryOperator<String> dimension) {
        List<String> out = new ArrayList<>();
        if (!c.maker().isEmpty()) out.add(Tidepool.tr("journal.catalogue." + switch (c.kind()) {
            case STAR -> "charted_by";
            case OUTFIT -> "worn_by";
            case HUT, BUILDING -> "built_by";
            default -> "made_by";
        }, c.maker()));
        String where = c.where().startsWith("@") ? dimension.apply(c.where().substring(1)) : c.where();
        if (!where.isEmpty()) out.add(Tidepool.tr(c.kind() == Kind.PLANET ? "journal.catalogue.circles" : "journal.catalogue.where", where));
        if (c.day() >= 0 && !onShelf()) out.add(Tidepool.tr("journal.catalogue.day", c.day() + 1));
        return out;
    }

    static List<Action> actions(Card c) {
        List<Action> out = new ArrayList<>();
        out.add(new Action(favourites.contains(c.id()) ? "unfavourite" : "favourite", () -> send(Catalogues.Act.FAVOURITE, c.id())));
        Optional<Card> shared = shelf.stream().filter(s -> s.id().equals(c.id())).findFirst();
        // A design of someone else's can be copied only once they have shared it.
        if (c.kind().design && (c.made() || shared.isPresent())) {
            if (c.kind() == Kind.SHIP) out.add(new Action("plan", () -> send(Catalogues.Act.PLAN, c.id())));
            if (c.kind() == Kind.CREATURE && !c.look().isEmpty()) out.add(new Action("keep", () -> genome(c).ifPresent(g -> say(DesignLibrary.keep(dev.primordia.core.genome.GenomeEdits.withName(g, c.name())) ? "kept" : "not_kept"))));
            if (!c.look().isEmpty()) out.add(new Action("copy", () -> {
                Minecraft.getInstance().keyboardHandler.setClipboard(c.look());
                say("copied." + c.kind().id);
            }));
            if (shared.isPresent() && (shared.get().made() || operator)) out.add(new Action("remove", () -> send(Catalogues.Act.REMOVE, c.id())));
            else if (shelfOn && c.made() && shared.isEmpty()) out.add(new Action("share", () -> send(Catalogues.Act.SHARE, c.id())));
        }
        return out;
    }

    private static void say(String key) {
        said = Tidepool.tr("journal.catalogue.said." + key);
        saidAt = Util.getMillis();
    }

    static String said() {
        return Util.getMillis() - saidAt < 4000 ? said : "";
    }

    // ---- drawing -----------------------------------------------------------------------------------------------

    /** Designs read from their codes, by code: reading one every frame would be slow. */
    private static final Map<String, Optional<?>> READ = new java.util.LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Optional<?>> e) {
            return size() > 32;
        }
    };

    @SuppressWarnings("unchecked")
    private static <T> Optional<T> read(String code, Function<String, Optional<T>> reader) {
        return (Optional<T>) READ.computeIfAbsent(code, reader);
    }

    private static Optional<Genome> genome(Card c) {
        return read(c.look(), code -> ShareCode.apply(code, Presets.ALL.get("starter").apply(new UUID(0, 0))));
    }

    /** The trim of a ship that left its own to its owner's colour: a card can't know that colour. */
    private static final int TRIM = 0x4FB3BF;

    /** The thing on a card, turning slowly, plus however far it has been dragged. */
    static void model(GuiGraphics g, Card c, int x0, int y0, int x1, int y1, float dragged) {
        float yaw = BlueprintPreview.yaw(dragged);
        if (c.look().isEmpty() && c.kind() != Kind.PLANET) return;
        switch (c.kind()) {
            case CREATURE, EMPIRE -> genome(c).ifPresent(b -> CreaturePortrait.draw(g, b, x0, y0, x1, y1, yaw, 12, true,
                    new dev.primordia.core.look.FaceInput(0, 0, c.id().hashCode(), false, false)));
            case SHIP -> read(c.look(), ShipLayout::decode).ifPresent(l -> ShipPreview.draw(g, l, x0, y0, x1, y1, yaw, 20, TRIM));
            case VEHICLE -> read(c.look(), VehicleDesign::decode).ifPresent(d -> VehiclePreview.draw(g, d, x0, y0, x1, y1, yaw, 18));
            case HUT, BUILDING -> Blueprints.get(c.look()).ifPresent(bp -> BlueprintPreview.render(g, bp, x0, y0, x1 - x0, y1 - y0, yaw));
            case OUTFIT -> outfit(g, c.look(), x0, y0, x1, y1);
            case RELIC -> item(g, RelicHunt.RelicItem.of(c.look()), (x0 + x1) / 2f, (y0 + y1) / 2f, Math.max(3, (x1 - x0) / 32f), yaw);
            case PLANET -> {
                int land, low;
                String[] two = c.look().split(",");
                if (two.length == 2) {
                    land = Integer.parseInt(two[0], 16);
                    low = Integer.parseInt(two[1], 16);
                } else {
                    land = GalaxyMapScreen.colour(Planets.get(c.id().substring("planet:".length())).orElse(null));
                    low = Tidepool.darken(land);
                }
                ball(g, (x0 + x1) / 2, (y0 + y1) / 2, Math.min(x1 - x0, y1 - y0) / 2 - 4, land, low, c.id().hashCode() * 31L, yaw, 2);
            }
            case STAR -> star(g, (x0 + x1) / 2, (y0 + y1) / 2, Math.min(x1 - x0, y1 - y0) / 2 - 4, dev.primordia.core.galaxy.Star.Kind.byId(c.look()));
        }
    }

    /** A planet by its id, {@code r} from its middle to its edge, in dots of {@code px}. */
    static void planet(GuiGraphics g, String id, int cx, int cy, int r, float yaw, int px) {
        int land = GalaxyMapScreen.colour(Planets.get(id).orElse(null));
        ball(g, cx, cy, r, land, Tidepool.darken(land), ("planet:" + id).hashCode() * 31L, yaw, px);
    }

    /** A relic by its id, swaying. */
    static void relic(GuiGraphics g, String id, float cx, float cy, float scale, float dragged) {
        item(g, RelicHunt.RelicItem.of(id), cx, cy, scale, BlueprintPreview.yaw(dragged));
    }

    /** A planet as the galaxy map paints one: patches of land on low ground, lit from the upper left, turning. */
    private static void ball(GuiGraphics g, int cx, int cy, int r, int land, int low, long seed, float yaw, int px) {
        for (int y = -r; y < r; y += px) for (int x = -r; x < r; x += px) {
            double nx = (x + 1.0) / r, ny = (y + 1.0) / r, flat = nx * nx + ny * ny;
            if (flat > 1) continue;
            double nz = Math.sqrt(1 - flat);
            int i = (int) Math.floor(Math.floorMod((long) Math.toDegrees(Math.atan2(nx, nz)) + (long) yaw, 360L) / 11.25), j = (int) (Math.acos(-ny) / Math.PI * 16);
            double light = Math.max(0.25, Math.min(1, 0.45 + 0.6 * (nz * 0.6 - nx * 0.5 - ny * 0.5)));
            g.fill(cx + x, cy + y, cx + x + px, cy + y + px, SpaceDraw.shade(SpaceDraw.patch(seed, i, j) ? land : low, light));
        }
    }

    /** A star: a bright middle and a glow, a double one for a pair, a dark middle for a black hole. */
    private static void star(GuiGraphics g, int cx, int cy, int r, dev.primordia.core.galaxy.Star.Kind kind) {
        int rgb = GalaxyMapScreen.colour(kind) & 0xFFFFFF;
        double beat = 1 + 0.03 * Math.sin(Util.getMillis() / 500.0);
        boolean pair = kind == dev.primordia.core.galaxy.Star.Kind.BINARY;
        for (int side = pair ? -1 : 0; side <= (pair ? 1 : 0); side += 2) {
            int sx = cx + (int) (side * r * 0.45 * Math.cos(Util.getMillis() / 1500.0));
            int size = pair ? r / 2 : r;
            for (int ring = 4; ring >= 1; ring--) disc(g, sx, cy, (int) (size * beat * (0.4 + ring * 0.15)), 0x28000000 | rgb);
            disc(g, sx, cy, (int) (size * 0.45), kind == dev.primordia.core.galaxy.Star.Kind.BLACK_HOLE ? 0xFF05030A : 0xFF000000 | Tidepool.lighten(0xFF000000 | rgb));
        }
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int argb) {
        for (int y = -r; y < r; y++) {
            int half = (int) Math.sqrt(r * r - (y + 0.5) * (y + 0.5));
            g.fill(cx - half, cy + y, cx + half, cy + y + 1, argb);
        }
    }

    private static void outfit(GuiGraphics g, String look, int x0, int y0, int x1, int y1) {
        String[] pieces = look.split(";");
        for (int i = 0; i < pieces.length; i++) {
            String[] f = pieces[i].split(",", -1);
            if (f.length != 4 || ResourceLocation.tryParse(f[0]) == null) continue;
            ItemStack s = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(f[0])));
            if (!f[1].isEmpty()) s.set(DataComponents.DYED_COLOR, new DyedItemColor(Integer.parseInt(f[1], 16), false));
            if (!f[2].isEmpty()) dev.primordia.core.tribe.OutfitRules.Stat.parse(f[2]).ifPresent(stat -> s.set(Outfits.BEAD.get(), new Outfits.Bead(stat, Integer.parseInt(f[3]))));
            int col = i % 2, row = i / 2;
            item(g, s, x0 + (x1 - x0) * (1 + 2 * col) / 4f, y0 + (y1 - y0) * (1 + 2 * row) / 4f, 1.8f, 0);
        }
    }

    private static void item(GuiGraphics g, ItemStack s, float cx, float cy, float scale, float yaw) {
        var ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 100);
        ps.scale(scale, scale, 1);
        // A flat picture turned all the way round would vanish twice, so it sways.
        if (yaw != 0) ps.mulPose(Axis.YP.rotationDegrees((float) (35 * Math.sin(Math.toRadians(yaw)))));
        ps.translate(0, 0, -150); // an item is drawn that far forward, and would swing round out of the picture
        g.renderItem(s, -8, -8);
        ps.popPose();
    }

    /** For {@link DevShots}: fills the tab without a server. */
    static void devFill(List<Card> all, List<Card> shared, Set<String> liked) {
        cards = List.copyOf(all);
        shelf = List.copyOf(shared);
        favourites = new HashSet<>(liked);
        shelfOn = asked = true;
        shown = null;
        filter = 0;
    }
}
