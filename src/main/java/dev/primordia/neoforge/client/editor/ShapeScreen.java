package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.companion.FireRule;
import dev.primordia.core.companion.Shot;
import dev.primordia.core.diorama.Daylight;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Kind;
import dev.primordia.core.weapon.Piece.Slot;
import dev.primordia.core.weapon.Piece.Way;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.ShooterStats;
import dev.primordia.core.weapon.TailStats;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.core.weapon.WeaponStats;
import dev.primordia.neoforge.client.ClientWeapons;
import dev.primordia.neoforge.client.look.CreatureLooks;
import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.EditorClosedPayload;
import dev.primordia.neoforge.network.WeaponActPayload;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The Shape view (docs/weapon-parts.md): a weapon held up by firelight over a carver's roll of hide with its pieces in pockets. Costs show
 * only once Make is pressed, and what can be learned only when a piece nobody taught is asked for.
 */
public final class ShapeScreen extends Screen {
    /** What the roll shows: pieces to shape with, weapons owned, or one of the steps after them. */
    private enum Step { SHAPE, YOURS, MAKE, MADE, LEARN, APART, TRY }

    private static final int EDGE = 8;
    private static final Daylight HOUR = Daylight.DUSK;
    private static final int[] ARMOUR = {0, 15, 20};
    private static final String[] ARMOUR_KEYS = {"none", "iron", "diamond"};
    private static final int[] QUALITY = {0xFF8A3B28, 0xFFB5623F, 0xFFD8C49A, 0xFF7AC8B4, 0xFFF0C860, 0xFFF08CD0};
    private static final Paint WOOD = new Paint(0x7A5230, 0xB08A4A, 0x8A3B28, "none");

    private final EditorScreen parent;
    private final Entity target;
    private final Genome body;
    private final WeaponDrawing drawing = new WeaponDrawing();
    private EditorStage stage;
    private boolean back;

    private Step step = Step.SHAPE;
    private Slot slot = Slot.BLADE;
    private Kind kind;
    private Design design;
    /** The families this body can wear, and the design last on the picture of each that isn't now. */
    private final List<Family> families;
    private final Map<Family, Design> others = new java.util.EnumMap<>(Family.class);
    /** The weapon looked at among those owned, or just made. */
    private UUID chosen;
    private int page;
    private Piece lesson;
    private int seen = ClientWeapons.changes(), heard;
    /** Waiting for the server's answer, and for how many ticks more. */
    private boolean asked;
    private int patience;
    private double skillBefore;

    private WeaponDrawing.Arm arm;
    private Design armOf;
    private int bandY;
    private boolean small;

    private int armour;
    private long tryFrom;
    private CreatureRig tryRig;

    private boolean pad;
    private List<Component> padKeys = List.of();

    ShapeScreen(EditorScreen parent, Entity target, Genome body) {
        super(Component.translatable("primordia.ui.shape.title"));
        this.parent = parent;
        this.target = target;
        this.body = body;
        WeaponBook b = ClientWeapons.book();
        var fits = Weapons.fits(java.util.Optional.of(body));
        families = fits.isEmpty() ? List.of(Family.CLAW) : List.copyOf(fits);
        for (Family f : families) others.put(f, start(b, f));
        List<Design> kept = b.designs().stream().filter(d -> families.contains(d.family())).toList();
        design = others.get(kept.isEmpty() ? families.getFirst() : kept.getLast().family());
        kind = design.blade().kind;
    }

    /** The design a family begins with: the last one kept, or what is worn, if every piece of it is known. */
    private Design start(WeaponBook b, Family f) {
        Design last = b.designs().stream().filter(d -> d.family() == f).reduce((x, y) -> y).or(() -> b.wornBy(target.getUUID(), f.way).map(Weapon::design)).orElse(Design.first(f));
        return last.family() == f && b.known().containsAll(last.pieces()) ? last : Design.first(f);
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("shape." + key, args); }

    private static String pieceName(Piece p) { return tr("piece." + p.id()); }

    private static String tier(int t) { return Tidepool.tr("shape.tier." + t); }

    // ---- what is on the picture and what it does -------------------------------------------------------------

    private WeaponBook book() { return ClientWeapons.book(); }

    private Weapon weapon() { return chosen == null ? null : book().weapon(chosen).orElse(null); }

    /** The weapon on the picture: one that exists, or the design as it would most likely come out. */
    private Design shown() { return (step == Step.YOURS || step == Step.MADE || step == Step.APART) && weapon() != null ? weapon().design() : design; }

    private Quality shownQuality() { return (step == Step.YOURS || step == Step.MADE || step == Step.APART) && weapon() != null ? weapon().quality() : Quality.PLAIN; }

    private double[] shownNumbers() { return numbers(shown(), shownQuality()); }

    private double raw() { return StatCalculator.profile(body, PartDataLoader.INSTANCE).stats().attack() - 1; }

    /** Four numbers to show. Claws' and jaws' are damage a blow, blows a second, reach and seconds before a dodge; a tail's damage a slam, seconds between slams, reach and arc; a shooter's damage a shot, shots before it overheats, reach and degrees off. */
    private double[] numbers(Design d, Quality q) {
        return switch (d.family()) {
            case TAIL -> TailStats.of(d, q).numbers(attack());
            case SHOOTER -> shots(ShooterStats.of(d, q));
            case CLAW, JAW -> numbers(WeaponStats.of(d, q));
        };
    }

    /** What the target shoots with, or would. */
    private Shot shot() { return Shot.of(StatCalculator.profile(body, PartDataLoader.INSTANCE).abilities()).filter(s -> !s.fromSpace()).orElse(Shot.QUILLS); }

    /** A shooter's, or the body's own shot's. A creature keeps the pace of the part it shoots from. */
    private double[] shots(ShooterStats s) {
        if (forPlayer()) return s == null ? ShooterStats.plain(shot(), attack()) : s.numbers(attack());
        return s == null ? new double[]{shot().hit(attack()) * shot().count, 0, shot().range, 0} : new double[]{attack() * s.creature(shot()) * s.count(), 0, Math.min(shot().range, s.rule().reach()), 0};
    }

    /** What a move of the target's body goes by. */
    private double attack() { return forPlayer() ? Math.max(2, 1 + CombatRules.playerBodyAttack(raw())) : raw() + 1; }

    /** Claws' or jaws', or bare hands'. */
    private double[] numbers(WeaponStats w) {
        double raw = raw();
        if (!(target instanceof Player p)) return new double[]{(raw + 1) * (w == null ? 1 : w.companionDamage()), 0, w == null ? 0 : w.reach(), 0};
        double worn = book().wornBy(p.getUUID(), Way.BLOW).map(x -> x.stats().reach()).orElse(0.0);
        double arm = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) - (p.getMainHandItem().isEmpty() ? worn : 0);
        return w == null ? new double[]{1 + CombatRules.playerBodyAttack(raw), 2, arm, 0} : new double[]{w.blow(raw), w.rate(), arm + w.reach(), w.dodgeAfter()};
    }

    /** What the target fights with now: the weapon of this family it wears, or its own body. */
    private double[] numbersNow(Family f) {
        Weapon worn = book().wornBy(target.getUUID(), f.way).orElse(null);
        return worn != null ? numbers(worn.design(), worn.quality()) : f == Family.TAIL ? TailStats.plain(attack()) : f == Family.SHOOTER ? shots(null) : numbers(null);
    }

    /** Whether all four numbers mean something: a companion bites at its own pace. */
    private boolean four() { return forPlayer() || shown().family() == Family.TAIL; }

    private static String num(double v) { return v == 0 ? "0" : v >= 100 ? Integer.toString((int) Math.round(v)) : String.format(Locale.ROOT, v < 1 && v > 0 ? "%.2f" : "%.1f", v); }

    // ---- layout ---------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        small = width < 430 || height < 236;
        int band = switch (step) {
            case SHAPE, YOURS -> height >= 300 ? 96 : small ? 74 : 82;
            case LEARN, APART -> 0;
            default -> 62;
        };
        if (pad && band > 0) band += 12;
        bandY = height - band;
        switch (step) {
            case SHAPE -> shapeWidgets();
            case YOURS -> yoursWidgets();
            case MAKE -> makeWidgets();
            case MADE -> madeWidgets();
            case LEARN -> sheetWidgets(teacher() == null || lesson.tier > ClientWeapons.openTier() ? null : () -> { chosen = teacher().id(); go(Step.APART); });
            case APART -> sheetWidgets(this::salvage);
            case TRY -> tryWidgets();
        }
    }

    private void go(Step to) {
        step = to;
        if (to == Step.TRY) tryFrom = Util.getMillis();
        rebuildWidgets();
    }

    /** What had the focus keeps it, so that a controller stays where it was. */
    @Override
    protected void rebuildWidgets() {
        int at = getFocused() == null ? -1 : children().indexOf(getFocused());
        Step was = built;
        super.rebuildWidgets();
        built = step;
        if (at >= 0 && at < children().size() && was == step) setFocused(children().get(at));
    }

    private Step built;

    private void corner() {
        var done = Hide.button(tr("done"), this::onClose);
        addRenderableWidget(done.at(width - EDGE - done.getWidth(), 7));
        var test = Hide.button(tr("try"), () -> go(Step.TRY));
        addRenderableWidget(test.at(done.getX() - 4 - test.getWidth(), 7));
    }

    /** Where they end. */
    private int tabs() {
        int x = EDGE + 2;
        List<Hide.Press> all = new ArrayList<>();
        for (Slot s : Slot.values()) all.add(Hide.tab(slotName(s), () -> { slot = s; go(Step.SHAPE); }).on(() -> step == Step.SHAPE && slot == s));
        if (!book().weapons().isEmpty()) all.add(Hide.tab(tr("yours"), this::yours).on(() -> step == Step.YOURS));
        for (int i = 0; i < all.size(); i++) {
            boolean on = i < 4 ? step == Step.SHAPE && slot.ordinal() == i : step == Step.YOURS;
            addRenderableWidget(all.get(i).at(x, bandY - Hide.TAB - (on ? 6 : 4)).tall(on ? 18 : 15));
            x += all.get(i).getWidth() + 3;
        }
        return x;
    }

    private String slotName(Slot s) { return tr("slot." + (design.family() == Family.CLAW ? "" : design.family().id() + ".") + s.name().toLowerCase(Locale.ROOT)); }

    /** Which family to shape, at the right end of the tabs, when the body can wear more than one. Where they don't all fit after {@code from} there is one, that goes on to the next. */
    private void familyTabs(int from) {
        if (families.size() < 2) return;
        List<Hide.Press> all = new ArrayList<>();
        for (Family f : families) all.add(Hide.tab(tr("family." + f.id()), () -> shape(f)).on(() -> design.family() == f));
        int now = families.indexOf(design.family()), wide = all.stream().mapToInt(t -> t.getWidth() + 3).sum();
        if (from + wide > width - EDGE) {
            Family next = families.get((now + 1) % families.size());
            var one = Hide.tab(tr("family." + design.family().id()), () -> shape(next)).on(() -> true);
            one.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(tr("family.next", tr("family." + next.id())))));
            all = List.of(one);
            now = 0;
        }
        int x = width - EDGE;
        for (int i = all.size() - 1; i >= 0; i--) {
            x -= all.get(i).getWidth();
            addRenderableWidget(all.get(i).at(x, bandY - Hide.TAB - (i == now ? 6 : 4)).tall(i == now ? 18 : 15));
            x -= 3;
        }
    }

    private void shape(Family f) {
        others.put(design.family(), design);
        design = others.getOrDefault(f, Design.first(f));
        kind = design.blade().kind;
        go(Step.SHAPE);
    }

    private void yours() {
        if (weapon() == null) chosen = book().wornBy(target.getUUID()).stream().findFirst().orElse(book().weapons().getLast()).id();
        go(Step.YOURS);
    }

    private int plaqueX() { return width - EDGE - (small ? 58 : 74); }

    private int feet() { return height - (pad ? 12 : 0); }

    private void shapeWidgets() {
        corner();
        familyTabs(tabs());
        int left = EDGE;
        if (slot == Slot.BLADE) {
            int y = bandY + 5, row = small ? 18 : (feet() - bandY - 5) / 3;
            for (Kind k : Kind.values()) {
                addRenderableWidget(new KindButton(k, EDGE - 2, y, small ? 46 : 70, row - 2));
                y += row;
            }
            left += small ? 48 : 74;
        }
        List<Piece> all = slot == Slot.BLADE ? Piece.blades(design.family(), kind) : Piece.of(design.family(), slot);
        int rows = all.size() > 4 ? 2 : 1, right = plaqueX() - 8, rod = 18, gap = 3;
        int w = (right - left + gap) / 4 - gap, h = (feet() - bandY - rod - 4 - (rows - 1) * gap) / rows;
        for (int i = 0; i < all.size(); i++) addRenderableWidget(new Pocket(all.get(i), left + i % 4 * (w + gap), bandY + 1 + i / 4 * (h + gap), w, h));
        if (design.at(slot) != Piece.NO_SPUR)
            addRenderableWidget(new Hide.Slide(left + 2, feet() - rod, Math.min(220, right - left - 4), small ? tr("size_of", pieceName(design.at(slot))) : tr("size"), Design.MIN_SIZE, Design.MAX_SIZE, design.sizeOf(slot),
                    v -> Math.round(v) + "%", v -> design = design.withSize(slot, (int) Math.round(v))));
        addRenderableWidget(Hide.plaque(tr("make"), () -> go(Step.MAKE)).at(plaqueX(), bandY + 20).wide(small ? 58 : 74).tall(22));
    }

    private void yoursWidgets() {
        corner();
        tabs();
        List<Weapon> all = book().weapons().reversed();
        int right = plaqueX() - 8, gap = 3, w = (right - EDGE + gap) / 4 - gap, h = (feet() - bandY - 6 - gap) / 2;
        page = Math.max(0, Math.min(page, (all.size() - 1) / 8));
        for (int i = page * 8; i < Math.min(all.size(), page * 8 + 8); i++)
            addRenderableWidget(new Owned(all.get(i), EDGE + i % 4 * (w + gap), bandY + 1 + i % 8 / 4 * (h + gap), w, h));
        if (all.size() > 8) {
            var next = Hide.button(tr("page", page + 1, (all.size() + 7) / 8), () -> { page = (page + 1) % ((book().weapons().size() + 7) / 8); rebuildWidgets(); });
            addRenderableWidget(next.at(plaqueX(), bandY - Hide.TAB - 4));
        }
        Weapon it = weapon();
        if (it == null) return;
        boolean on = it.wearer().filter(target.getUUID()::equals).isPresent(), other = it.wearer().isPresent() && !on;
        var wear = Hide.plaque(tr(on ? "take_off" : "wear"), () -> { if (on) takeOff(); else wear(); }).at(plaqueX(), bandY + 16).wide(small ? 58 : 74).tall(20);
        wear.active = on || Weapons.fits(java.util.Optional.of(body), it.family());
        if (!wear.active) wear.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(tr("unfit." + it.family().id()))));
        addRenderableWidget(wear);
        if (other) addRenderableWidget(Hide.button(tr("take_off"), this::takeOff).at(plaqueX(), bandY + 42).wide(small ? 58 : 74));
        else if (!on) addRenderableWidget(Hide.button(tr("apart"), () -> go(Step.APART)).at(plaqueX(), bandY + 42).wide(small ? 58 : 74));
    }

    private void makeWidgets() {
        var make = Hide.plaque(tr("make_it"), this::make).wide(82).tall(24);
        make.active = why().isEmpty() && !asked;
        addRenderableWidget(make.at(width - EDGE - 82, bandY + 14));
        addRenderableWidget(Hide.button(tr("back"), () -> go(Step.SHAPE)).at(width - EDGE - 82, bandY + 42).wide(82));
    }

    private void madeWidgets() {
        addRenderableWidget(Hide.plaque(tr("wear"), this::wear).at(width - EDGE - 82, bandY + 10).wide(82).tall(22));
        addRenderableWidget(Hide.button(tr("keep"), () -> go(Step.SHAPE)).at(width - EDGE - 82, bandY + 36).wide(82));
    }

    /** The middle card, for a piece to learn or a weapon to take apart. */
    private int[] sheet() {
        int w = Math.min(280, width - 20), h = 132;
        return new int[]{(width - w) / 2, (height - h) / 2, w, h};
    }

    private void sheetWidgets(Runnable yes) {
        int[] s = sheet();
        int y = s[1] + s[3] - 32, x = s[0] + 14;
        if (yes != null) {
            var go = Hide.plaque(tr("apart"), yes).wide(100).tall(20);
            go.active = step != Step.APART || apartBar().isEmpty() && !asked;
            addRenderableWidget(go.at(x, y));
            x += 106;
        }
        addRenderableWidget(Hide.button(tr("not_now"), this::fromSheet).at(x, y + 2).wide(74).tall(16));
    }

    private void fromSheet() { go(step == Step.APART && lesson == null ? Step.YOURS : Step.SHAPE); lesson = null; }

    private void tryWidgets() {
        corner();
        int x = width - EDGE;
        for (int i = ARMOUR.length - 1; i >= 0; i--) {
            int n = i;
            var b = Hide.tab(tr("armour." + ARMOUR_KEYS[i]), () -> { armour = n; tryFrom = Util.getMillis(); }).on(() -> armour == n);
            x -= b.getWidth();
            addRenderableWidget(b.at(x, bandY + 22).tall(16));
            x -= 3;
        }
        addRenderableWidget(Hide.button(tr("back"), () -> go(Step.SHAPE)).at(width - EDGE - 60, bandY + 42).wide(60));
    }

    // ---- what is asked of the server ------------------------------------------------------------------------

    private void ask(WeaponActPayload msg) {
        if (asked) return;
        asked = true;
        patience = 100;
        heard = ClientWeapons.answers();
        skillBefore = book().skill();
        PacketDistributor.sendToServer(msg);
    }

    private void make() { ask(WeaponActPayload.design(WeaponActPayload.Act.MAKE, design.code())); rebuildWidgets(); }

    private void salvage() { ask(WeaponActPayload.weapon(WeaponActPayload.Act.SALVAGE, chosen, Util.NIL_UUID)); }

    private void wear() { ask(WeaponActPayload.weapon(WeaponActPayload.Act.WEAR, chosen, target.getUUID())); }

    private void takeOff() { ask(WeaponActPayload.weapon(WeaponActPayload.Act.TAKE_OFF, chosen, Util.NIL_UUID)); }

    @Override
    public void tick() {
        if (asked && --patience <= 0) {
            asked = false; // no answer came: they may try again
            rebuildWidgets();
        }
        if (seen == ClientWeapons.changes()) return;
        seen = ClientWeapons.changes();
        boolean mine = asked && heard != ClientWeapons.answers();
        if (mine) asked = false;
        String event = ClientWeapons.event();
        if (event.equals("made") && mine) {
            chosen = ClientWeapons.about().orElse(null);
            step = Step.MADE;
        } else if (event.equals("salvaged") && mine) {
            chosen = null;
            step = Step.SHAPE;
            if (lesson != null && lesson.family == design.family() && book().knows(lesson)) design = design.with(lesson);
            lesson = null;
        } else if (step == Step.MADE && mine && event.equals("worn")) step = Step.YOURS;
        if (step == Step.YOURS && weapon() == null) {
            if (book().weapons().isEmpty()) step = Step.SHAPE;
            else chosen = book().weapons().getLast().id();
        }
        if ((step == Step.MADE || step == Step.APART) && weapon() == null) step = Step.SHAPE;
        rebuildWidgets();
    }

    private int has(Item item) { return minecraft.player.getInventory().countItem(item); }

    /** Why the design can't be made now, as the server would say it; "" when it can. */
    private String why() {
        WeaponBook.Bar bar = book().canMake(design, ClientWeapons.openTier());
        if (bar == WeaponBook.Bar.TIER_CLOSED && design.topTier() >= CarvingRules.CITY_WON_TIER) return tr("bar.tier_closed_4");
        if (bar != WeaponBook.Bar.NONE) return tr("bar." + bar.name().toLowerCase(Locale.ROOT));
        if (minecraft.player.hasInfiniteMaterials()) return "";
        boolean enough = has(Items.CHARCOAL) >= CarvingRules.CHARCOAL;
        for (var c : CarvingRules.cost(design).entrySet()) enough &= has(Weapons.item(c.getKey())) >= c.getValue();
        return enough ? "" : tr("bar.materials");
    }

    private String apartBar() {
        if (weapon() == null) return tr("bar.gone");
        WeaponBook.Bar bar = book().canSalvage(chosen);
        return bar == WeaponBook.Bar.NONE ? "" : tr("bar." + bar.name().toLowerCase(Locale.ROOT));
    }

    /** One of the player's weapons that has the piece they want to learn, and may be taken apart; null for none. */
    private Weapon teacher() {
        return book().weapons().stream().filter(w -> w.wearer().isEmpty() && w.design().pieces().contains(lesson))
                .max(java.util.Comparator.comparingDouble(CarvingRules::pointsFromSalvage)).orElse(null);
    }

    // ---- drawing --------------------------------------------------------------------------------------------

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        drawing.frame(g, body);
        if (stage == null) stage = new EditorStage(target, false);
        if (step == Step.TRY) post(g);
        else scene(g);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        switch (step) {
            case SHAPE, YOURS -> {
                Hide.band(g, bandY, width, height);
                Hide.cords(g, plaqueX(), bandY - 2, bandY + (step == Step.SHAPE ? 20 : 16), small ? 58 : 74);
            }
            case MAKE -> { Hide.band(g, bandY, width, height); makeSheet(g); }
            case MADE -> { Hide.band(g, bandY, width, height); madeSheet(g); }
            case LEARN, APART -> { g.fill(0, 0, width, height, 0x90140B07); int[] s = sheet(); Hide.patch(g, s[0], s[1], s[2], s[3]); lessonSheet(g, s); }
            case TRY -> { Hide.band(g, bandY, width, height); tryCount(g); }
        }
        for (var r : renderables) r.render(g, mx, my, pt);
        if (pad && bandY < height) {
            int x = EDGE;
            for (Component c : padKeys) {
                if (x + font.width(c) > width - EDGE) break;
                g.drawString(font, c, x, height - 11, Hide.CREAM, false);
                x += font.width(c) + 10;
            }
        }
    }

    private void backdrop(GuiGraphics g, double size, float floor, List<OrientedBox> boxes, CreatureLooks.Entry look, Genome genome, float yaw) {
        PoseStack ps = g.pose();
        float scale = (float) (height * .6 / size);
        ps.pushPose();
        ps.translate(width / 2f, floor, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-10));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.scale(-1, 1, 1);
        Matrix4f view = new Matrix4f(ps.last().pose());
        ps.popPose();
        stage.draw(g, width, height, view, scale, yaw, 10, size, false, 0, 0, HOUR, boxes, look, genome, Util.getMillis() / 1000.0, null);
        com.mojang.blaze3d.systems.RenderSystem.clear(256, net.minecraft.client.Minecraft.ON_OSX);
    }

    /** The weapon held up, its numbers beside the pieces they come from. */
    private void scene(GuiGraphics g) {
        Design d = shown();
        if (arm == null || !d.equals(armOf)) arm = WeaponDrawing.arm(body, armOf = d);
        int foot = step == Step.LEARN || step == Step.APART ? height - 70 : bandY - 14;
        backdrop(g, 2.4, foot + 6, List.of(), arm.look(), arm.genome(), 210);
        g.fillGradient(0, 0, width, height, 0x70140B07, 0xA0140B07);
        g.flush();

        boolean row = small, full = step == Step.SHAPE || step == Step.YOURS;
        int top = row ? 22 : 40, low = full ? foot - (row ? 30 : 34) : foot - 4;
        // Sized by the longest weapon there is, so that a longer one looks longer.
        float most = (float) Math.min(width * (row ? .72 : .52) / 1.25, Math.max(40, low - top) / .62);
        Matrix4f view = WeaponDrawing.view(arm, arm.boxes(), width / 2f, (top + low) / 2f, width * (row ? .8f : .56f), Math.max(40, low - top), most);
        stage.held(view, arm.boxes(), arm.look(), arm.genome(), HOUR);
        if (step == Step.SHAPE) drawing.light(g, arm, slot, view);
        com.mojang.blaze3d.systems.RenderSystem.clear(256, net.minecraft.client.Minecraft.ON_OSX);

        if (step == Step.LEARN || step == Step.APART) return;
        Weapon w = full && step == Step.SHAPE ? null : step == Step.MAKE ? null : weapon();
        big(g, w == null ? WeaponDrawing.title(d) : WeaponDrawing.title(w), EDGE + 1, 7, Hide.CREAM, row ? 1 : 2, width - 110);
        String under = WeaponDrawing.kind(d);
        if (w != null && !w.from().isEmpty()) under += ", " + tr(w.won() ? "won_from" : "made_by", w.from());
        if (w != null && w.wearer().isPresent()) under += ", " + wearer(w);
        g.drawString(font, Tidepool.fit(font, under, width - 120), EDGE + 1, row ? 18 : 26, Hide.DIM, true);
        if (!full) return;
        double[] now = numbersNow(d.family()), is = shownNumbers();
        if (row) numbersRow(g, is, now, bandY - Hide.TAB - 34);
        else numbersRound(g, is, now, view, low);
    }

    private String wearer(Weapon w) {
        UUID id = w.wearer().orElseThrow();
        if (id.equals(minecraft.player.getUUID())) return tr("worn_by_you");
        for (Entity e : minecraft.level.entitiesForRendering()) if (e.getUUID().equals(id)) return tr("worn_by", e.getName().getString());
        return tr("worn");
    }

    /** The title face at {@code k} times its size. */
    private void big(GuiGraphics g, String s, int x, int y, int colour, int k, int room) {
        if (k > 1 && font.width(Tidepool.title(s)) * k > room) k = 1;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(k, k, 1);
        g.drawString(font, Tidepool.title(s), 0, 0, colour, true);
        g.pose().popPose();
    }

    private int bigWidth(String s, int k) { return font.width(Tidepool.title(s)) * k; }

    /** Better is teal, worse orange, and the same plain. {@code up}: more is better. */
    private static int colour(double is, double was, boolean up) {
        if (num(is).equals(num(was))) return Hide.CREAM;
        return is > was == up ? Hide.GOOD : Hide.BAD;
    }

    private boolean forPlayer() { return target instanceof Player; }

    private void number(GuiGraphics g, int x, int y, double is, double was, boolean up, String key) {
        String s = num(is);
        big(g, s, x, y, colour(is, was, up), 2, 200);
        g.drawString(font, tr(key), x + bigWidth(s, 2) + 4, y + 6, Hide.CREAM, true);
        if (!num(is).equals(num(was))) g.drawString(font, tr("was", num(was)), x, y + 19, Hide.DIM, true);
    }

    private void numbersRound(GuiGraphics g, double[] is, double[] was, Matrix4f view, int low) {
        Vec3 tip = arm.end(Slot.BLADE, 1, -.4), knuckle = arm.end(Slot.KNUCKLE, 0, 1), heel = arm.end(Slot.SPUR, 0, -1);
        if (heel == null) heel = arm.end(Slot.BONE, -.3, -1);
        int right = width - 92, y = Math.max(34, low - 74);
        if (tip != null) string(g, WeaponDrawing.at(view, tip), right - 3, y + 12);
        boolean tail = tailed(), shoots = shooting();
        number(g, right, y, is[0], was[0], true, shoots ? "damage_shot" : "damage");
        if (four()) {
            int at = Math.max(EDGE + bigWidth(WeaponDrawing.title(shown()), 2) + 14, width / 2 - 70);
            boolean above = at + 110 < width - 90;
            int dx = above ? at : EDGE + 1, dy = above ? 8 : 40;
            if (above && knuckle != null) string(g, WeaponDrawing.at(view, knuckle), dx + 40, dy + 22);
            number(g, dx, dy, is[3], was[3], tail, tail ? "arc" : shoots ? "stray" : "dodge");
            String pace = tail ? "recharge" : shoots ? "shots" : "rate";
            if (heel != null) string(g, WeaponDrawing.at(view, heel), EDGE + 9 + bigWidth(num(is[1]), 2) + font.width(tr(pace)), low - 36);
            number(g, EDGE + 1, low - 46, is[1], was[1], !tail, pace);
        }
        // Reach, as a cord with a knot where it ended before.
        double most = Math.max(is[2], was[2]);
        int x0 = width / 4, x1 = width * 3 / 4, y1 = bandY - Hide.TAB - 9;
        if (most <= 0) return;
        double floor = shoots ? 0 : Math.max(0, was[2] - 2), span = shoots ? Math.max(42, most) : Math.max(.1, was[2] + WeaponStats.MAX_REACH - floor);
        int end = x0 + (int) ((x1 - x0) * (is[2] - floor) / span), knot = x0 + (int) ((x1 - x0) * (was[2] - floor) / span);
        cord(g, x0, Math.min(end, knot), y1, 0xFFF0D8A0);
        if (end != knot) cord(g, Math.min(end, knot), Math.max(end, knot), y1, end > knot ? Hide.GOOD : Hide.BAD);
        for (int x : new int[]{x0, knot, end}) g.fill(x, y1 - 3, x + 1, y1 + 4, x == end ? colour(is[2], was[2], true) : 0xFFF0D8A0);
        String s = num(is[2]);
        String words = num(is[2]).equals(num(was[2])) ? tr("reach") : tr("reach_was", num(was[2]));
        int at = x0 + (x1 - x0 - bigWidth(s, 2) - 4 - font.width(words)) / 2;
        big(g, s, at, y1 - 21, colour(is[2], was[2], true), 2, 200);
        g.drawString(font, words, at + bigWidth(s, 2) + 4, y1 - 15, Hide.CREAM, true);
    }

    private void numbersRow(GuiGraphics g, double[] is, double[] was, int y) {
        boolean tail = tailed(), shoots = shooting();
        String[] keys = {shoots ? "damage_shot" : "damage", tail ? "recharge_short" : shoots ? "shots_short" : "rate_short", "reach_short", tail ? "arc_short" : shoots ? "stray_short" : "dodge_short"};
        int n = four() ? 4 : 2, w = (width - 2 * EDGE) / n;
        for (int i = 0, k = 0; i < 4; i++) {
            if (!four() && (i & 1) == 1) continue;
            int x = EDGE + 1 + k++ * w;
            big(g, num(is[i]), x, y, colour(is[i], was[i], i != (tail ? 1 : 3)), 2, w);
            g.drawString(font, tr(keys[i]), x, y + 19, Hide.CREAM, true);
        }
    }

    private static void cord(GuiGraphics g, int x0, int x1, int y, int colour) {
        for (int x = x0; x < x1; x++) {
            g.fill(x, y + (x / 3 & 1), x + 1, y + (x / 3 & 1) + 1, colour);
            g.fill(x, y + 2, x + 1, y + 3, 0x60000000);
        }
    }

    /** A dotted thread from a piece to its number. */
    private static void string(GuiGraphics g, float[] from, int x, int y) {
        int n = (int) (Math.hypot(x - from[0], y - from[1]) / 3);
        for (int i = 1; i < n; i++) {
            int px = Math.round(from[0] + (x - from[0]) * i / n), py = Math.round(from[1] + (y - from[1]) * i / n);
            g.fill(px, py, px + 1, py + 1, 0xE0F4EAD0);
        }
        int px = Math.round(from[0]), py = Math.round(from[1]);
        g.fill(px - 1, py - 1, px + 2, py + 2, 0xFF1A0F0A);
        g.fill(px, py, px + 1, py + 1, Hide.CREAM);
    }

    // ---- the steps ------------------------------------------------------------------------------------------

    private void makeSheet(GuiGraphics g) {
        double[] odds = Quality.odds(book().skill(), design);
        int best = 0;
        for (int i = 1; i < odds.length; i++) if (odds[i] > odds[best]) best = i;
        int x = EDGE + 2, w = Math.min(300, width - 82 - 3 * EDGE - 6), y = bandY + 3;
        String why = why();
        big(g, why.isEmpty() ? tr("likely", tr("quality." + Quality.values()[best].id())) : why, x, y, why.isEmpty() ? Hide.CREAM : Hide.BAD, 1, w);
        y += 13;
        g.fill(x - 1, y - 1, x + w + 1, y + 8, 0xFF1A0F0A);
        double at = 0;
        List<String> rest = new ArrayList<>();
        for (int i = 0; i < odds.length; i++) {
            int from = x + (int) Math.round(at * w), to = x + (int) Math.round((at += odds[i]) * w);
            if (to > from) g.fill(from, y, to, y + 7, QUALITY[i]);
            if (i != best && Math.round(odds[i] * 100) > 0) rest.add(tr("odds", Math.round(odds[i] * 100), tr("quality." + Quality.values()[i].id())));
        }
        g.drawString(font, Tidepool.fit(font, String.join(", ", rest), w), x, y + 11, Hide.DIM, false);
        y += 22;
        for (var c : cost().entrySet()) {
            boolean enough = minecraft.player.hasInfiniteMaterials() || has(c.getKey()) >= c.getValue();
            g.renderItem(new ItemStack(c.getKey()), x, y);
            String n = tr("of_your", c.getValue(), has(c.getKey()));
            g.drawString(font, n, x + 18, y + 5, enough ? Hide.CREAM : Hide.BAD, false);
            x += 24 + font.width(n);
        }
        int tired = CarvingRules.makeStamina(design);
        String n = tr("stamina", tired, (int) book().stamina());
        if (x + font.width(n) < width - 82 - 2 * EDGE) g.drawString(font, n, x, y + 5, book().stamina() >= tired ? Hide.CREAM : Hide.BAD, false);
    }

    private Map<Item, Integer> cost() {
        Map<Item, Integer> out = new java.util.LinkedHashMap<>();
        CarvingRules.cost(design).forEach((m, n) -> out.put(Weapons.item(m), n));
        out.put(Items.CHARCOAL, CarvingRules.CHARCOAL);
        return out;
    }

    private void madeSheet(GuiGraphics g) {
        Weapon w = weapon();
        if (w == null) return;
        boolean good = w.quality().compareTo(Quality.PLAIN) > 0, poor = w.quality().compareTo(Quality.PLAIN) < 0;
        big(g, tr("work", tr("quality." + w.quality().id())), EDGE + 2, bandY + 3, good ? Hide.GOOD : poor ? Hide.BAD : Hide.CREAM, 2, width - 110);
        g.drawString(font, tr("hits_for", num(shownNumbers()[0])), EDGE + 2, bandY + 26, Hide.CREAM, false);
        int before = (int) skillBefore, now = (int) book().skill();
        g.drawString(font, now > before ? tr("skill_up", before, now) : tr("skill", now), EDGE + 2, bandY + 38, Hide.DIM, false);
    }

    private void lessonSheet(GuiGraphics g, int[] s) {
        int x = s[0] + 14, y = s[1] + 14, px = 62, tx = x + px + 14, room = s[2] - px - 40;
        Weapon w = step == Step.APART ? weapon() : teacher();
        Piece p = lesson != null ? lesson : w == null ? null : teaches(w);
        if (step == Step.APART && lesson == null && w != null) drawing.whole(g, body, w.design(), x + px / 2, y + px / 2 - 6, px);
        else if (p != null) drawing.piece(g, body, p, book().learned(p), x + px / 2, y + px / 2 - 6, px);
        String name = lesson == null && w != null ? WeaponDrawing.title(w) : p == null ? "" : pieceName(p);
        g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, name, room)), tx, y, Hide.CREAM, true);
        if (p != null) {
            boolean own = lesson != null;
            String what = own ? p.kind == null ? tier(p.tier) : tr("kind_tier", tr("kind." + p.kind.name().toLowerCase(Locale.ROOT)), tier(p.tier)) : tr("teaches", pieceName(p).toLowerCase(Locale.ROOT));
            g.drawString(font, Tidepool.fit(font, what, room), tx, y + 13, Hide.DIM, true);
            g.drawString(font, tr("learned", (int) Math.floor(book().learned(p) * book().needed(p)), (int) Math.ceil(book().needed(p))), tx, y + 28, Hide.TEAL, true);
        }
        List<String> lines = new ArrayList<>();
        if (p != null && p.tier > ClientWeapons.openTier()) lines.add(tr(p.tier >= CarvingRules.CITY_WON_TIER ? "bar.tier_closed_4" : "bar.tier_closed"));
        else if (w == null) lines.add(tr("no_teacher"));
        else {
            if (step == Step.LEARN) lines.add(tr("has_piece", WeaponDrawing.title(w)));
            else if (!apartBar().isEmpty()) lines.add(apartBar());
            else {
                List<String> gets = new ArrayList<>();
                CarvingRules.remains(w.design()).forEach((m, n) -> gets.add(n + " " + tr("item." + m.name().toLowerCase(Locale.ROOT))));
                lines.add(tr("remains", String.join(", ", gets)));
            }
            lines.add(tr("points", (int) Math.floor(CarvingRules.pointsFromSalvage(w))));
        }
        int ly = y + 60;
        for (String l : lines) for (var part : font.split(Component.literal(l), s[2] - 28)) {
            g.drawString(font, part, x, ly, l.equals(lines.get(0)) ? Hide.CREAM : Hide.DIM, false);
            ly += 11;
        }
    }

    /** What taking a weapon apart teaches first; null when it has nothing new. */
    private Piece teaches(Weapon w) {
        for (Piece p : w.design().pieces()) if (!book().knows(p) && p.tier <= ClientWeapons.openTier()) return p;
        return null;
    }

    // ---- trying it ------------------------------------------------------------------------------------------

    private boolean tailed() { return shown().family() == Family.TAIL; }

    private boolean shooting() { return shown().family() == Family.SHOOTER; }

    private double rate() { return shooting() ? 1 / between() : tailed() ? 1 / shownNumbers()[1] : forPlayer() ? shownNumbers()[1] : 1; }

    /** How far into its first wait it begins: a tail's is long, so its first slam comes after a second. */
    private double early() { return tailed() ? 1 - rate() : .5; }

    /** Seconds a shot takes to the post. */
    private static final double FLIGHT = .12;

    /** Seconds a swing takes to land, and as many after. */
    private double swings() { return tailed() ? .4 : .15; }

    /** Seconds from one shot to the next. */
    private double between() { return forPlayer() ? ShooterStats.of(shown(), shownQuality()).seconds() : shot().cooldownTicks / 20.0; }

    /** Blows landed since it began, seconds since the last, and until the next. A player's shooter overheats and cools as it would. */
    private double[] blows() {
        double t = (Util.getMillis() - tryFrom) / 1000.0;
        if (!shooting()) {
            double at = t * rate() + early(), since = at % 1 / rate();
            return new double[]{Math.floor(at), since, 1 / rate() - since};
        }
        FireRule rule = ShooterStats.of(shown(), shownQuality()).rule();
        int shots = forPlayer() ? rule.shots() : 1;
        double each = between(), round = forPlayer() ? shots * each + rule.coolTicks() / 20.0 : each, u = t - .5;
        if (u < 0) return new double[]{0, 9, -u};
        double rounds = Math.floor(u / round), in = u - rounds * round;
        int k = Math.min(shots - 1, (int) (in / each));
        return new double[]{rounds * shots + k + 1, in - k * each, k < shots - 1 ? (k + 1) * each - in : round - in};
    }

    private double hit() {
        int darts = shooting() ? ShooterStats.of(shown(), shownQuality()).count() : 1;
        return darts * shown().blade().kind.through(shownNumbers()[0] / darts, ARMOUR[armour]);
    }

    private void post(GuiGraphics g) {
        Design d = shown();
        if (arm == null || !d.equals(armOf)) {
            arm = WeaponDrawing.arm(body, armOf = d);
            tryRig = null;
        }
        if (tryRig == null) tryRig = new CreatureRig(arm.genome(), WeaponDrawing.PARTS);
        double[] blow = blows();
        // The swing lands half way through, on the beat.
        double toNext = blow[2], in = swings(), swing = blow[1] < in ? .5 + blow[1] / in / 2 : toNext < in ? .5 - toNext / in / 2 : 0;
        CreatureRig.Motion motion = new CreatureRig.Motion(0, Util.getMillis() / 1000.0, 0, 0);
        List<OrientedBox> all = new ArrayList<>(BodyMesher.build(arm.genome(), WeaponDrawing.PARTS, tryRig, tryRig.pose(motion, CreatureRig.FLAT), motion, swing, arm.look().look(), FaceInput.NONE));
        boolean tail = tailed();
        double front = 0, tall = 0;
        for (OrientedBox b : all) {
            front = Math.max(front, tail ? -b.center().z() : b.center().z());
            tall = Math.max(tall, b.center().y());
        }
        double away = shooting() ? 2 : .4, size = Math.max(2, Math.max(tall * 1.5, body.spineLength() + 1.2 + away)), shake = blow[1] < .12 ? .03 * Math.sin(blow[1] * 90) : 0, h = Math.max(1.3, tall * 1.25);
        List<OrientedBox> post = new ArrayList<>();
        Vec3 ax = new Vec3(1, 0, 0), ay = Vec3.UP, az = new Vec3(0, 0, 1);
        double pz = (front + away) * (tail ? -1 : 1) + shake;
        if (shooting() && toNext < FLIGHT) { // what it shot, on its way
            double z = pz - away * toNext / FLIGHT;
            post.add(new OrientedBox(new Vec3(0, h * .5, z), ax, ay, az, .05, .05, .14, OrientedBox.Paint.WHITE));
        }
        post.add(new OrientedBox(new Vec3(0, h / 2, pz), ax, ay, az, .2, h / 2, .2, OrientedBox.Paint.BASE));
        post.add(new OrientedBox(new Vec3(0, h * .5, pz), ax, ay, az, .27, h * .22, .27, OrientedBox.Paint.ACCENT));
        for (double y : new double[]{.36, .64}) post.add(new OrientedBox(new Vec3(0, h * y, pz), ax, ay, az, .28, .03, .28, OrientedBox.Paint.DETAIL));
        backdrop(g, size, bandY - 18, all, arm.look(), arm.genome(), 105);
        // The post in its own colours, in the same place.
        PoseStack ps = g.pose();
        float scale = (float) (height * .6 / size);
        ps.pushPose();
        ps.translate(width / 2f, bandY - 18, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-10));
        ps.mulPose(Axis.YP.rotationDegrees(105));
        ps.scale(-1, 1, 1);
        Matrix4f view = new Matrix4f(ps.last().pose());
        ps.popPose();
        stage.held(view, post, arm.look(), dev.primordia.core.genome.GenomeEdits.withPaint(body, WOOD), HOUR);
        com.mojang.blaze3d.systems.RenderSystem.clear(256, net.minecraft.client.Minecraft.ON_OSX);
        // Each blow's number floats up from where it lands.
        float[] at = WeaponDrawing.at(view, new Vec3(0, h * .8, pz));
        for (int k = 0; k < 2; k++) {
            double age = blow[1] + k / rate();
            if (blow[0] - k < 1 || age > 1.1) continue;
            int alpha = (int) (255 * Math.min(1, (1.1 - age) * 2.5));
            if (alpha > 8) big(g, num(hit()), (int) at[0] - 8 + k * 14, (int) (at[1] - 10 - age * 34), alpha << 24 | (k == 0 ? 0xF4EAD0 : 0xCDB78F), 2, 200);
        }
        big(g, WeaponDrawing.title(d), EDGE + 1, 7, Hide.CREAM, small ? 1 : 2, width - 110);
    }

    private void tryCount(GuiGraphics g) {
        double[] blow = blows();
        int n = (int) blow[0];
        String total = Integer.toString((int) Math.round(n * hit()));
        big(g, total, EDGE + 2, bandY + 12, Hide.GOOD, 2, 200);
        int x = EDGE + 8 + bigWidth(total, 2);
        g.drawString(font, tr(shooting() ? "from_shots" : "from_blows", n), x, bandY + 10, Hide.CREAM, false);
        g.drawString(font, tr("in_seconds", num((Util.getMillis() - tryFrom) / 1000.0)), x, bandY + 21, Hide.DIM, false);
        String s = tr("armour_on");
        g.drawString(font, s, width - EDGE - font.width(s), bandY + 8, Hide.DIM, false);
    }

    // ---- pockets --------------------------------------------------------------------------------------------

    /** A hollow with something in it that can be chosen. */
    private abstract class Hollow extends AbstractButton {
        Hollow(int x, int y, int w, int h, String name) { 
            super(x, y, w, h, Component.literal(name));
            if (w < 74) setTooltip(net.minecraft.client.gui.components.Tooltip.create(getMessage()));
        }

        abstract boolean lit();

        abstract void picture(GuiGraphics g, int cx, int cy, int px);

        boolean dim() { return false; }

        int notches() { return 0; }

        @Override
        public void playDownSound(SoundManager sounds) { Tidepool.click(); }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            int x = getX(), y = getY();
            Hide.hollow(g, x, y, width, height, isHoveredOrFocused(), lit());
            // The picture beside the name where that leaves it bigger, and alone where neither has room: the name is then in its tip.
            boolean flat = width > height * 2.1;
            if (width < 74) {
                picture(g, x + width / 2, y + height / 2, Math.min(width, height) - 4);
                if (notches() > 0) Hide.notches(g, x + width - 4 - notches() * 3, y + height - 11, notches(), dim() ? Hide.FAINT : Hide.CREAM);
                return;
            }
            int px = flat ? height - 2 : Math.min(width - 6, height - 12);
            picture(g, flat ? x + 2 + px / 2 : x + width / 2, flat ? y + height / 2 : y + 2 + px / 2, px);
            int colour = dim() ? Hide.FAINT : lit() ? Hide.CREAM : Hide.DIM, n = notches(), left = flat ? x + px + 5 : x + 5;
            int room = x + width - 5 - left - (flat && height >= 34 ? 0 : n * 3 + 2);
            if (flat) {
                var lines = font.split(getMessage(), room);
                int ty = y + (height - Math.min(2, lines.size()) * 9) / 2;
                for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), left, ty + i * 9, colour, true);
            } else g.drawString(font, Tidepool.fit(font, getMessage().getString(), room), left, y + height - 11, colour, true);
            if (n > 0) Hide.notches(g, x + width - 4 - n * 3, y + height - 11, n, colour);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    private final class Pocket extends Hollow {
        private final Piece piece;

        Pocket(Piece piece, int x, int y, int w, int h) {
            super(x, y, w, h, pieceName(piece));
            this.piece = piece;
        }

        @Override
        public void onPress() {
            if (!book().knows(piece)) {
                lesson = piece;
                go(Step.LEARN);
                return;
            }
            boolean slides = (design.at(slot) == Piece.NO_SPUR) != (piece == Piece.NO_SPUR);
            design = design.with(piece);
            if (slides) rebuildWidgets();
        }

        @Override
        boolean lit() { return design.at(slot) == piece; }

        @Override
        boolean dim() { return !book().knows(piece); }

        @Override
        int notches() { return piece == Piece.NO_SPUR ? 0 : piece.tier; }

        @Override
        void picture(GuiGraphics g, int cx, int cy, int px) { if (piece != Piece.NO_SPUR) drawing.piece(g, body, piece, book().learned(piece), cx, cy, px); }
    }

    private final class Owned extends Hollow {
        private final Weapon weapon;

        Owned(Weapon weapon, int x, int y, int w, int h) {
            super(x, y, w, h, WeaponDrawing.title(weapon));
            this.weapon = weapon;
        }

        @Override
        public void onPress() {
            chosen = weapon.id();
            rebuildWidgets();
        }

        @Override
        boolean lit() { return weapon.id().equals(chosen); }

        @Override
        void picture(GuiGraphics g, int cx, int cy, int px) { drawing.whole(g, body, weapon.design(), cx, cy, px); }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            super.renderWidget(g, mx, my, pt);
            if (weapon.wearer().isPresent()) g.fill(getX() + width - 7, getY() + 4, getX() + width - 4, getY() + 7, Hide.TEAL);
        }
    }

    /** Cut, Pierce or Blunt, and what each is good for. */
    private final class KindButton extends AbstractButton {
        private final Kind of;

        KindButton(Kind of, int x, int y, int w, int h) {
            super(x, y, w, h, Component.literal(tr("kind." + of.name().toLowerCase(Locale.ROOT))));
            this.of = of;
        }

        @Override
        public void onPress() { turn(of); }

        @Override
        public void playDownSound(SoundManager sounds) { Tidepool.click(); }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float pt) {
            boolean on = kind == of, hot = isHoveredOrFocused();
            if (on || hot) Hide.hollow(g, getX(), getY(), width, height, hot, false);
            boolean two = height >= 21;
            g.drawString(font, Tidepool.title(getMessage().getString()), getX() + 5, getY() + (two ? 2 : (height - 9) / 2), on ? Hide.CREAM : Hide.DIM, true);
            if (two) g.drawString(font, tr("kind." + of.name().toLowerCase(Locale.ROOT) + ".for"), getX() + 5, getY() + 12, on ? Hide.DIM : Hide.FAINT, false);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    private void turn(Kind to) {
        kind = to;
        rebuildWidgets();
    }

    // ---- the controller -------------------------------------------------------------------------------------

    public void padInUse(boolean on, List<Component> keys) {
        padKeys = keys;
        if (on == pad) return;
        pad = on;
        rebuildWidgets();
    }

    /** The next tab, or the one before. */
    public void padTab(int by) {
        if (step != Step.SHAPE && step != Step.YOURS) return;
        int n = book().weapons().isEmpty() ? 4 : 5, at = Math.floorMod((step == Step.YOURS ? 4 : slot.ordinal()) + by, n);
        if (at == 4) yours();
        else {
            slot = Slot.values()[at];
            go(Step.SHAPE);
        }
    }

    public void padKind() {
        if (step != Step.SHAPE) return;
        slot = Slot.BLADE;
        turn(Kind.values()[(kind.ordinal() + 1) % Kind.values().length]);
    }

    public void padTry() { go(step == Step.TRY ? Step.SHAPE : Step.TRY); }

    public void padSize(int by) {
        if (step != Step.SHAPE || design.at(slot) == Piece.NO_SPUR) return;
        design = design.withSize(slot, design.sizeOf(slot) + by);
        rebuildWidgets();
    }

    // ---- leaving --------------------------------------------------------------------------------------------

    /** Out of a step first, then back to the editor. */
    @Override
    public void onClose() {
        switch (step) {
            case SHAPE, YOURS -> {
                back = true;
                minecraft.setScreen(parent.again());
            }
            case LEARN, APART -> fromSheet();
            default -> go(Step.SHAPE);
        }
    }

    @Override
    public void removed() {
        drawing.close();
        if (stage != null) stage.close();
        stage = null;
        // Closed by something else, a blow or another screen: the editor is over too.
        if (!back && target == minecraft.player) PacketDistributor.sendToServer(new EditorClosedPayload());
    }

    @Override
    public boolean isPauseScreen() { return parent.isPauseScreen(); }

    /** Development screenshots: a step, a tab and a design. */
    public void forTests(String to, int tab, String code) {
        if (tab >= 0) slot = Slot.values()[tab];
        if (!code.isEmpty()) design = Design.parse(code).orElse(design);
        kind = design.blade().kind;
        if (to.equals("YOURS")) { yours(); return; }
        if (to.equals("LEARN")) lesson = Piece.blades(design.family(), Kind.PIERCE).get(1);
        if (to.equals("MADE") || to.equals("APART")) chosen = book().weapons().getLast().id();
        go(Step.valueOf(to));
    }
}
