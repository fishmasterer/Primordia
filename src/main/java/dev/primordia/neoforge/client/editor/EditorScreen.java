package dev.primordia.neoforge.client.editor;

import dev.primordia.neoforge.client.ui.Hide;
import dev.primordia.neoforge.client.ui.ValueSlider;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.EditorCamera;
import dev.primordia.core.anim.EditorMood;
import dev.primordia.core.anim.EditorPops;
import dev.primordia.core.anim.PracticeDummy;
import dev.primordia.core.look.PaintWash;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Life;
import dev.primordia.core.anim.Dance;
import dev.primordia.core.anim.TestPen;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.editor.PartDrag;
import dev.primordia.core.genome.EditorGeometry;
import dev.primordia.core.genome.CoatPatterns;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.PartShape;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Dressing;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Way;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.client.ClientWeapons;
import dev.primordia.neoforge.client.ClientState;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.client.Slides;
import dev.primordia.neoforge.client.Touch;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.SaveGenomePayload;
import dev.primordia.neoforge.network.WeaponActPayload;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.AbstractWidget;
import dev.primordia.core.editor.NoClip;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import dev.primordia.core.tribe.JobBodies.Plan;
import dev.primordia.core.people.BodyGood;
import dev.primordia.core.tribe.JobPile;
import dev.primordia.neoforge.network.JobBodyPayload;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The creature editor. The creature stands in its own country over the whole screen ({@link EditorStage}); along the bottom is
 * the {@link Shelf} of parts, or the colours, or the moves to try. Over the creature: its name, Undo and Redo and how the body
 * plays at the left, Build, Paint and Test in the middle with the body's complexity under them, DNA and Save at the right with the tools for what is selected under
 * them.
 *
 * <p>Everything edits a local draft; Save sends it to the server, which re-validates and charges DNA.
 */
public class EditorScreen extends Screen implements Slides {
    static final int[] PALETTE = {
            0x6B5A3E, 0xC9A227, 0x2E2A24, 0x3E6B5A, 0xE0D8B0, 0x1E2A24, 0x3A3460, 0xA040C0,
            0x8A9A50, 0xB04030, 0x2F5D8C, 0xD87A2C, 0xE8E4DA, 0x5A5A5A, 0x7FB8A8, 0x4A2C1E};

    private final net.minecraft.world.entity.Entity target;
    private final Genome original;
    private Genome draft;
    /** The made weapons on the draft, and those that were on when the editor opened. */
    private Dressing dressing;
    private final Dressing dressedAs;
    private int selected = -1;

    // Preview state. Zoom eases toward its target; the view centres on focus, an offset in rig space from the
    // body's middle that F moves to the selected part.
    private final EditorCamera camera = new EditorCamera();

    /** Asking whether to throw the unsaved draft away (Esc, Cancel). */
    private boolean confirmLeave;
    /** Leaving is decided (saved, discarded, or the creature is gone): onClose doesn't ask again. */
    private boolean leaving;
    /** A mouse button is down; Esc then puts back what this press changed instead of closing. */
    private boolean mouseHeld;
    /** The press began on the body: a click without a drag selects it. */
    private boolean pressedBody;

    // Direct manipulation (0.12 editor overhaul): what the left mouse is dragging.
    private enum Drag { NONE, ORBIT, PART, HANDLE, SPINE_HEAD, SPINE_TAIL, VERTEBRA, KNEE, WEAPON, WALK }
    /** The selected vertebra (spine control point), or -1 when a part is selected instead. */
    private int vertebra = -1;
    /** Which of the selected thing's tools is open ("move", "size"...), or "" for none. */
    private String tool = "";
    private double[] dragAxis;
    private long lastClick;
    private double lastClickX, lastClickY;
    private Drag drag = Drag.NONE;
    private double pressX, pressY;
    private boolean moved;
    private Genome dragStart;
    private double handleStartDist;
    /** Where on screen the dragged handle measures from, and how far the mouse took hold from the dragged part's own place. */
    private double[] handleFrom;
    private double grabX, grabY;
    private final Steps history = new Steps();
    private Genome pressSnapshot;
    /** The guide the dragged part last clicked onto, drawn while the drag lasts. */
    private dev.primordia.core.genome.EditorSnap.Result snap;
    private long lastScrollRecord;
    // From the last frame: rig-space boxes and pose, and the rig-to-screen matrix.
    private List<OrientedBox> lastBoxes = List.of();
    /** The same boxes with whose each is, and where each part is mounted. */
    private BodyMesher.Built lastDrawn;
    private CreatureRig.Pose lastPose;
    private int bodyBoxes;
    private Matrix4f view;
    /** What is under the mouse (-2 nothing, -1 the body, otherwise a part) and which of a pair's two copies. */
    private int hovered = -2, hoveredCopy;
    /** The painted skin of the last frame, so a click goes through what is clear in it. */
    private dev.primordia.core.look.Img lastAtlas;
    private final GlowMask glowMask = new GlowMask();
    private Button undoButton, redoButton;

    // Test pen: walk the draft around a small floor before saving.
    private boolean pen;
    private final TestPen penState = new TestPen();
    /** The draft's reactions to edits, its test pen moves and where it looks. */
    private final EditorMood mood = new EditorMood();
    private final Set<Integer> held = new HashSet<>();
    private boolean walking = true;
    private double walkPhase, animTime;
    private long lastNanos = Util.getNanos();
    private CreatureRig rig;
    private Genome rigFor;

    // Layout, set in init(). The creature has the whole screen above the shelf; prevY0 and prevY1 are what it is framed between.
    private int shelfY, shelfH, prevX0, prevX1, prevY0, prevY1;
    /** Whether everything along the top fits on one line, with room for the sentences about the body. */
    private boolean wide;
    /** The card of tools for what is selected; no height when there is none. */
    private int cardX, cardY, cardW, cardH;
    /** Where the bar for the light and the view begins. */
    private int viewX;
    private Hide.Press saveButton;
    /** The name is being typed. */
    private boolean naming;

    private String nameValue;

    /** Whose body this is when it is the one for the tribe's fighters or workers (docs/job-bodies.md), or null. */
    @javax.annotation.Nullable private final Plan plan;
    /** Whether the bodies for jobs can be turned to from here, and the player's own from one of those. */
    private final boolean leads, you;

    /** The body for a job, for the chief {@code self}. {@code you}: their own can be shaped here too. */
    public static EditorScreen forJob(net.minecraft.world.entity.Entity self, Plan plan, Genome body, boolean you) {
        return new EditorScreen(self, body, body, plan, true, you);
    }

    /** A chief's own body, with the ones for their tribe's jobs beside it. */
    public static EditorScreen forChief(net.minecraft.world.entity.Entity self, Genome body, Genome startDraft) {
        return new EditorScreen(self, body, startDraft, null, true, true);
    }

    public EditorScreen(CreatureEntity creature) {
        this(creature, creature.genome().orElseThrow());
    }

    /** Edits {@code target}'s body: a creature, or the player themselves when they play as their creature. */
    public EditorScreen(net.minecraft.world.entity.Entity target, Genome genome) {
        this(target, genome, genome);
    }

    /** Starts with {@code startDraft} loaded (e.g. from a Species Card); costs and unlocks are against {@code genome}. */
    public EditorScreen(net.minecraft.world.entity.Entity target, Genome genome, Genome startDraft) {
        this(target, genome, startDraft, null, false, false);
    }

    private EditorScreen(net.minecraft.world.entity.Entity target, Genome genome, Genome startDraft, @javax.annotation.Nullable Plan plan, boolean leads, boolean you) {
        super(plan != null ? Component.translatable("primordia.ui.editor.body." + plan.id()) : Component.translatable(target instanceof net.minecraft.world.entity.player.Player pl && dev.primordia.neoforge.stage.Stages.isSpawnling(pl)
                ? "primordia.ui.editor.title_swim"
                : target instanceof net.minecraft.world.entity.player.Player ? "primordia.ui.editor.title_self"
                : target instanceof dev.primordia.neoforge.voyage.ShipEntity ? "primordia.ui.editor.title_species" : "primordia.ui.editor.title"));
        this.target = target;
        this.original = genome;
        this.plan = plan;
        this.leads = leads;
        this.you = you;
        // The editor was knocked shut (a hit, another screen) with work in it: bring that draft back, if the body
        // hasn't changed since and no Species Card draft was asked for.
        this.dressedAs = this.dressing = plan != null ? new Dressing(List.of()) : Dressing.of(ClientWeapons.book(), target.getUUID());
        Stash kept = stash;
        if (kept != null && kept.target().equals(target.getUUID()) && kept.plan() == plan && kept.original().equals(genome) && startDraft.equals(genome)) {
            startDraft = kept.draft();
            this.dressing = kept.dressing();
            restoredAt = Util.getMillis();
        }
        stash = null;
        this.draft = startDraft;
        this.nameValue = startDraft.name();
        // Opens on the body: its name, build and paint, and the whole creature's summary.
    }

    // ---- layout and widgets ------------------------------------------------------------------------------

    private static final int EDGE = 8;

    private static Hide.Press word(String key, Runnable run) { return Hide.word(Tidepool.tr(key), run); }

    private static Hide.Press button(String key, Runnable run) { return Hide.button(Tidepool.tr(key), run); }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        wide = width >= 430;
        boolean paint = paintSlot >= 0;
        // The shelf is lower on a short screen: a half or a quarter of a split one, or a big GUI scale.
        shelfH = pen ? 40 : paint || height >= 280 ? 84 : 66;
        if (padHints) shelfH += 13;
        shelfY = height - shelfH;
        prevX0 = 0;
        prevX1 = width;
        prevY0 = paint || pen || posing ? 16 : 34; // clear of the complexity gauge
        prevY1 = shelfY;
        cardH = 0;
        hideChips.clear();
        bodyWords.clear();
        shelf = null;
        problemsButton = null;
        undoButton = redoButton = saveButton = null;

        if (confirmLeave) {
            buildConfirmLeave();
            return;
        }
        if (posing) {
            buildPosing();
            return;
        }
        buildTop();
        buildViewBar();
        if (!paint && !pen) buildBodies();
        if (paint) buildPaintShelf();
        else if (pen) buildPenMoves();
        else {
            buildShelf();
            buildTools();
            buildProblems();
            buildTangled();
        }
        if (padTools) focusTools();
    }

    // ---- along the top ---------------------------------------------------------------------------------------

    /** The name, the modes, DNA and Save, and under the name Undo, Redo, Leave and "?". */
    private void buildTop() {
        if (naming) {
            EditBox name = new Hide.Field(EDGE, 5, 120, Tidepool.tr("editor.name"));
            name.setMaxLength(GenomeEdits.MAX_NAME);
            name.setValue(nameValue);
            name.setResponder(v -> { nameValue = v; draft = GenomeEdits.withName(draft, v); });
            nameBox = name;
            addRenderableWidget(name);
            setInitialFocus(name);
        } else addRenderableWidget(new NamePlate());

        // Build, Paint and Test: in the middle, or at the right when the name needs that room.
        List<Hide.Press> modes = new ArrayList<>();
        int w = 0;
        for (Mode m : Mode.values()) {
            String key = "editor.mode." + m.name().toLowerCase(Locale.ROOT);
            var b = Hide.tab(Tidepool.tr(key), () -> switchMode(m)).on(() -> mode() == m).tip(Tidepool.tr(key + ".tip"));
            modes.add(b);
            w += b.getWidth() + 2;
        }
        modesW = w - 2;
        modesX = wide ? (width - modesW) / 2 : width - EDGE - modesW;
        int x = modesX;
        for (var b : modes) {
            addRenderableWidget(b.at(x, -4).tall(mode() == Mode.values()[modes.indexOf(b)] ? 23 : 21)); // hung from the top edge
            x += b.getWidth() + 2;
        }

        int y = 24;
        x = EDGE;
        if (!pen && paintSlot < 0) {
            undoButton = button("editor.undo", this::undo).at(x, y);
            undoButton.active = history.canUndo();
            addRenderableWidget(undoButton);
            x += undoButton.getWidth() + 2;
            redoButton = button("editor.redo", this::redo).at(x, y);
            redoButton.active = history.canRedo();
            addRenderableWidget(redoButton);
            x += redoButton.getWidth() + 2;
        }
        var leave = button("editor.leave", this::onClose).at(x, y);
        addRenderableWidget(leave);
        x += leave.getWidth() + 2;
        if (!pen && paintSlot < 0 && mayShape()) {
            var shape = button("editor.weapon", () -> shape(null)).at(x, y);
            shape.active = !dev.primordia.neoforge.weapon.Weapons.fits(java.util.Optional.of(draft)).isEmpty();
            shape.tip(Tidepool.tr(shape.active ? "editor.weapon.tip" : "editor.weapon.arms"));
            addRenderableWidget(shape);
            x += shape.getWidth() + 2;
        }
        if (!pen && paintSlot < 0) addRenderableWidget(Hide.button("?", () -> { showHints = !hintsShown(); hintsByThemselves = false; hintsSeen = true; rebuildWidgets(); })
                .on(() -> hintsShown() || !hintsSeen).at(x, y).wide(14).tip(Tidepool.tr("editor.hints.tip")));
        int buttonsEnd = x + 14;

        saveButton = Hide.plaque(saveLabel(), this::save).wide(84).tall(20);
        saveButton.at(width - EDGE - 84, wide ? 8 : 24);
        saveButton.active = canSave();
        addRenderableWidget(saveButton);
        placeGauge(buttonsEnd);
    }

    private EditBox nameBox;
    private int modesX, modesW;

    /** Save, and what it costs or gives back. */
    private String saveLabel() {
        refresh();
        if (making() || cachedCost == 0) return Tidepool.tr("editor.save");
        return Tidepool.tr(cachedCost > 0 ? "editor.save_for" : "editor.save_back", Math.abs(cachedCost));
    }

    /** The creature's name, big; a click opens it for typing. */
    private final class NamePlate extends net.minecraft.client.gui.components.AbstractWidget {
        private final String shown = fitTitle(plan != null ? Tidepool.tr("editor.body." + plan.id()) : draft.name().isBlank() ? Tidepool.tr("editor.name") : draft.name(), (wide ? Math.min(140, modesRoom()) : EditorScreen.this.width - 150) / 2);

        NamePlate() {
            super(EDGE, 3, 0, 18, Component.literal(Tidepool.tr("editor.name")));
            width = font.width(Tidepool.title(shown)) * 2 + 2;
            setTooltip(Tooltip.create(Component.literal(Tidepool.tr(plan != null ? "editor.body.tip" : "editor.name.tip"))));
        }

        @Override
        public void onClick(double mx, double my) {
            if (plan != null) return; // named for the job
            naming = true;
            EditorScreen.this.rebuildWidgets();
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            var ps = g.pose();
            ps.pushPose();
            ps.translate(getX(), getY() + 4, 0); // the title face stands two pixels over its line
            ps.scale(2, 2, 1);
            g.drawString(font, Tidepool.title(shown), 0, 0, plan == null && isHoveredOrFocused() ? Hide.GOLD : Hide.CREAM, true);
            ps.popPose();
        }

        @Override
        protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    /** As much of a name as fits in the title face. */
    private String fitTitle(String s, int w) {
        if (font.width(Tidepool.title(s)) <= w) return s;
        while (!s.isEmpty() && font.width(Tidepool.title(s + "...")) > w) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    /** The room left of the modes when they are in the middle. */
    private int modesRoom() { return width / 2 - 80; }

    /** Day, Dusk and Night, the outline, and walking on the spot, at the right just above the shelf. */
    private void buildViewBar() {
        List<Hide.Press> bar = new ArrayList<>();
        if (paintSlot < 0 && !pen) {
            bar.add(word("editor.walk", () -> walking = !walking).on(() -> walking).tip(Tidepool.tr("editor.walk.tip")));
            bar.add(word("editor.clear", this::toggleClear).on(EditorRoom::on).tip(Tidepool.tr("editor.clear.tip")));
            bar.add(word("editor.silhouette", this::toggleSilhouette).on(() -> silhouette).tip(Tidepool.tr("editor.silhouette.tip")));
        }
        if (paintSlot < 0 && !pen) bar.add(word("editor.picture", this::togglePosing).tip(Tidepool.tr("editor.picture.tip")));
        // The outline has no light of its own, so none is marked beside it, and picking one goes back to the creature in that light.
        for (var d : dev.primordia.core.diorama.Daylight.values()) bar.add(word(d.key(), () -> {
            daylight = d;
            if (silhouette) toggleSilhouette();
        }).on(() -> !silhouette && daylight == d));
        int w = 0;
        for (var b : bar) w += b.getWidth();
        viewX = width - EDGE - w;
        int x = viewX;
        for (var b : bar) {
            addRenderableWidget(b.at(x, shelfY - 33));
            x += b.getWidth();
        }
    }

    /** The light the creature is seen in, kept while the game runs. */
    private static dev.primordia.core.diorama.Daylight daylight = dev.primordia.core.diorama.Daylight.DAY;
    private EditorStage stage;

    // ---- leaving with unsaved changes ----------------------------------------------------------------------

    /** An unsaved draft from an editor that closed without Save or Discard, kept until the editor opens again. */
    private record Stash(java.util.UUID target, @javax.annotation.Nullable Plan plan, Genome original, Genome draft, Dressing dressing) {}

    private static Stash stash;
    /** When a stashed draft was brought back (a line says so for a few seconds), or 0. */
    private long restoredAt;
    private static final long RESTORED_NOTE_MS = 5000;

    /**
     * Called whenever this screen goes away, however that happens. If it went without Save or Discard (a hit,
     * dying, another screen opening) the draft is kept for next time. Editing your own body also ends its
     * safety and the "evolving" tag for other players.
     */
    @Override
    public void removed() {
        super.removed();
        thumbs.close();
        weaponArt.close();
        glowMask.close();
        if (stage != null) stage.close();
        stage = null;
        if (hintsShown()) hintsSeen = true; // a card kept shut by a small window still waits to be read
        if (!leaving && unsaved()) stash = new Stash(target.getUUID(), plan, original, draft, dressing);
        if (minecraft != null && target == minecraft.player && !shaping) PacketDistributor.sendToServer(new dev.primordia.neoforge.network.EditorClosedPayload());
    }

    /** Off to shape a weapon and back: the editor is still open as far as anyone else can tell. */
    private boolean shaping;

    /** Beginning with a family, or with the last one shaped. */
    private void shape(Family family) {
        shaping = true;
        minecraft.setScreen(new ShapeScreen(this, target, draft, family));
    }

    /** Development screenshots. */
    public void forTestsShape() { shape(null); }

    /** Development screenshots: the made parts, with these on. */
    public void forTestsMade(java.util.UUID... on) {
        showHints = false;
        madeOpen = true;
        for (var id : on) ClientWeapons.book().weapon(id).ifPresent(this::putOn);
        rebuildWidgets();
    }

    /** Back from there, with the draft as it was. */
    EditorScreen again() {
        shaping = false;
        stash = null;
        return this;
    }

    /** Whether this body may wear a weapon: the player's own or a companion's, once they are a creature. */
    private boolean mayShape() {
        return dev.primordia.neoforge.client.ClientWeapons.openTier() > 0 && plan == null && !making() && !swimEditor()
                && (target == minecraft.player || target instanceof CreatureEntity c && c.isOwnedBy(minecraft.player));
    }

    /** True when the draft differs from the saved body, so closing would lose work. */
    private boolean unsaved() {
        return !draft.equals(original) || !changedWeapons().none();
    }

    @Override
    public void onClose() {
        if (posing) {
            togglePosing();
            return;
        }
        if (!leaving && unsaved()) {
            confirmLeave = true;
            pen = false;
            held.clear();
            rebuildWidgets();
            return;
        }
        super.onClose();
    }

    /** Closes without asking: after saving, after choosing Discard, or when the creature is gone. */
    private void leave() {
        if (turnTo != null && savedAt == 0) { // on to the body that was asked for
            confirmLeave = false;
            PacketDistributor.sendToServer(new JobBodyPayload(turnTo, java.util.Optional.empty()));
            draft = original;
            dressing = dressedAs;
            turnTo = null;
            rebuildWidgets();
            return;
        }
        leaving = true;
        onClose();
    }

    private void stayEditing() {
        turnTo = null;
        confirmLeave = false;
        rebuildWidgets();
    }

    private static final int CONFIRM_W = 200, CONFIRM_H = 64;

    /** "Leave without saving?" with Keep editing (the safe default) and Discard changes. */
    private void buildConfirmLeave() {
        int x = (width - CONFIRM_W) / 2, y = (height - CONFIRM_H) / 2;
        int half = (CONFIRM_W - 16 - 4) / 2, by = y + CONFIRM_H - 26;
        var keep = Hide.plaque(Tidepool.tr("editor.leave.keep"), this::stayEditing).at(x + 8, by).wide(half).tall(18);
        addRenderableWidget(keep);
        addRenderableWidget(button("editor.leave.discard", this::leave).at(x + 8 + half + 4, by).wide(half).tall(18));
        setInitialFocus(keep);
    }

    /** The leave question over the creature. */
    private void renderModal(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        g.fill(0, 0, width, height, 0x99000000);
        int x = (width - CONFIRM_W) / 2, y = (height - CONFIRM_H) / 2;
        Hide.patch(g, x, y, CONFIRM_W, CONFIRM_H);
        Tidepool.centred(g, font, Tidepool.tr("editor.leave.title"), width / 2, y + 9, Hide.GOLD, false);
        Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("editor.leave.body", draft.name()), CONFIRM_W - 16), width / 2, y + 21, Hide.CREAM, false);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }

    // ---- the paint shelf --------------------------------------------------------------------------------------

    /** Which colour the picker is painting (0 base, 1 accent, 2 detail), or -1 when it is closed. */
    private int paintSlot = -1;
    /** The draft when the picker opened: Revert goes back to its paint, and closing makes one undo step from it. */
    private Genome paintOpenedWith;
    /** Colours used lately, newest first; kept while the game runs. */
    private static List<Integer> recentColours = List.of();
    private PaintBox picker;
    private EditBox hexBox;

    private static final String[] PAINT_KEYS = {"editor.paint.base", "editor.paint.accent", "editor.paint.detail"};

    private void openPaint(int slot) {
        if (paintSlot < 0) paintOpenedWith = draft;
        else rememberColour();
        paintSlot = slot;
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PAINT.get(), 0.9f + slot * 0.1f);
        rebuildWidgets();
    }

    /** Done (or Esc): keep the colours, as one undo step. */
    private void closePaint() {
        rememberColour();
        if (paintOpenedWith != null && !paintOpenedWith.paint().equals(draft.paint())) {
            history.record(paintOpenedWith);
            mood.react(EditorMood.Cue.PAINTED);
        }
        paintSlot = -1;
        paintOpenedWith = null;
        pressSnapshot = null; // recorded already: letting go of the mouse must not record it again
        rebuildWidgets();
    }

    /** Revert: every colour and the pattern back to how they were when the picker opened. */
    private void revertPaint() {
        if (paintOpenedWith == null) return;
        draft = GenomeEdits.withPaint(draft, paintOpenedWith.paint());
        rebuildWidgets();
    }

    private static int slotColour(Paint p, int slot) {
        return slot == 0 ? p.base() : slot == 1 ? p.accent() : p.detail();
    }

    /** Adds the colour being painted to the recent row, if the picker changed it. */
    private void rememberColour() {
        if (paintSlot < 0 || paintOpenedWith == null) return;
        int now = slotColour(draft.paint(), paintSlot);
        if (now != slotColour(paintOpenedWith.paint(), paintSlot)) recentColours = dev.primordia.core.genome.PaintColours.remember(recentColours, now);
    }

    private void setColour(int rgb) {
        Paint pt = draft.paint();
        Paint np = switch (paintSlot) {
            case 0 -> new Paint(rgb, pt.accent(), pt.detail(), pt.pattern());
            case 1 -> new Paint(pt.base(), rgb, pt.detail(), pt.pattern());
            default -> new Paint(pt.base(), pt.accent(), rgb, pt.pattern());
        };
        draft = GenomeEdits.withPaint(draft, np);
        String hex = hexOf(rgb);
        if (hexBox != null && !hexBox.getValue().equalsIgnoreCase(hex)) hexBox.setValue(hex);
    }

    private static String hexOf(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    private void cyclePattern(int step) {
        Paint pt = draft.paint();
        draft = GenomeEdits.withPaint(draft, new Paint(pt.base(), pt.accent(), pt.detail(),
                dev.primordia.core.genome.PaintColours.nextPattern(pt.pattern(), step)));
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PAINT.get(), 1.1f);
        rebuildWidgets();
    }

    /** Wide enough for the longest pattern's name. */
    private static final int PATTERN_W = 72;

    /** How rare the pattern on the creature is, and how to get it while it isn't the player's: it may be tried on, and Save says no. */
    private String patternTip(String pattern) {
        String tier = Tidepool.tr("journal.species.rarity." + CoatPatterns.tier(pattern).id());
        boolean own = CoatPatterns.known(pattern, ClientState.unlocked()) || pattern.equals(CoatPatterns.kind(original.paint().pattern()));
        return Tidepool.tr(own ? "editor.pattern.tip" : "editor.pattern.locked", tier);
    }

    /** The colours on the shelf: which one is painted and the pattern over the picker, and whole colour schemes beside it. */
    private void buildPaintShelf() {
        int x = EDGE, y = shelfY + 4;
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            var b = Hide.word(Tidepool.tr(PAINT_KEYS[i]), () -> { if (slot != paintSlot) openPaint(slot); }).on(() -> slot == paintSlot).at(x + 8, y);
            addRenderableWidget(b);
            paintX[i] = x;
            x += b.getWidth() + 10;
        }
        String pattern = CoatPatterns.kind(draft.paint().pattern());
        x += 4;
        addRenderableWidget(Hide.button("<", () -> cyclePattern(-1)).at(x, y).wide(12));
        addRenderableWidget(Hide.button(Tidepool.tr("editor.pattern." + pattern), () -> cyclePattern(1)).at(x + 13, y).wide(PATTERN_W).tip(patternTip(pattern)));
        addRenderableWidget(Hide.button(">", () -> cyclePattern(1)).at(x + 14 + PATTERN_W, y).wide(12));
        x += 30 + PATTERN_W;
        revert = button("editor.paint.revert", this::revertPaint);
        if (x + revert.getWidth() > width - EDGE) revert.wide(width - EDGE - x);
        revert.active = paintOpenedWith != null && !paintOpenedWith.paint().equals(draft.paint());
        addRenderableWidget(revert.at(x, y));
        x += revert.getWidth() + 4;
        var worn = wearable();
        if (!worn.isEmpty()) {
            var wear = button("editor.paint.wear", () -> wearNext(worn));
            if (x + wear.getWidth() <= width - EDGE) addRenderableWidget(wear.at(x, y).tip(Tidepool.tr("editor.paint.wear.tip", String.join(", ", worn.stream().map(Genome::name).toList()))));
        }

        y += 19;
        int colour = slotColour(draft.paint(), paintSlot);
        picker = new PaintBox(EDGE, y, PALETTE, () -> recentColours, colour, this::setColour);
        addRenderableWidget(picker);
        EditBox hex = new Hide.Field(EDGE + PaintBox.SW_X, y + 43, 58, Tidepool.tr("editor.paint.hex"));
        hex.setMaxLength(7);
        hex.setValue(hexOf(colour));
        hex.setResponder(v -> {
            int rgb = dev.primordia.core.genome.PaintColours.parseHex(v);
            if (rgb < 0 || rgb == slotColour(draft.paint(), paintSlot)) return;
            setColour(rgb);
            picker.show(rgb);
        });
        hexBox = hex;
        addRenderableWidget(hex);

        // Whole schemes: as many to a row as fit, bigger where there is room.
        int left = EDGE + PaintBox.W + 10, room = width - EDGE - left, ideas = dev.primordia.core.genome.HideIdeas.IDEAS.size();
        int cols = Math.min(ideas, Math.max(3, room / 40)), cw = Math.min(44, room / cols - 4), rows = (ideas + cols - 1) / cols, ch = Math.min(38, (42 - (rows - 1) * 4) / rows);
        for (int i = 0; i < ideas; i++) {
            var idea = dev.primordia.core.genome.HideIdeas.IDEAS.get(i);
            var chip = new HideChip(left + i % cols * (cw + 4), y + i / cols * (ch + 4), cw, ch, Component.literal(Tidepool.tr("editor.hide." + idea.key())), idea.paint(),
                    () -> mine(idea.paint()).equals(draft.paint()), () -> wearScheme(idea.paint()));
            chip.setTooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.hide.tip", chip.getMessage().getString()))));
            addRenderableWidget(chip);
            hideChips.add(chip);
        }
        addRenderableWidget(button("editor.hide.surprise", () -> wearScheme(dev.primordia.core.genome.HideIdeas.surprise(new java.util.Random(), CoatPatterns.known(ClientState.unlocked()))))
                .at(left, y + 44).tip(Tidepool.tr("editor.hide.surprise.tip")));
    }

    /** Where each colour's swatch is, left of its name. */
    private final int[] paintX = new int[3];
    private Hide.Press revert;

    /** The colour scheme chips now on the paint card (none while it is shut). */
    private final List<HideChip> hideChips = new ArrayList<>();

    /** Somebody's colours on this creature: with their pattern if the player has learnt it, else with the one it has on. */
    private Paint mine(Paint paint) { return CoatPatterns.allowed(draft.paint(), paint, ClientState.unlocked()); }

    /** Puts on a whole colour scheme inside the open paint card, so Revert and Done treat it like any colour. */
    private void wearScheme(Paint scheme) {
        Paint paint = mine(scheme);
        if (paint.equals(draft.paint())) return;
        rememberColour();
        draft = GenomeEdits.withPaint(draft, paint);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PAINT.get(), 1.2f);
        rebuildWidgets();
    }

    /** Which kept design the row shows. */
    private int designAt;

    /** Keep this design, and step through, use or forget the kept ones. */
    private void designRow() {
        var kept = DesignLibrary.all();
        cardButton(Tidepool.tr("editor.designs.keep"), Tidepool.tr("editor.designs.keep.tip"), () -> {
            note(DesignLibrary.keep(draft) ? "editor.designs.kept" : "editor.designs.failed");
            designAt = 0;
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.3f);
            rebuildWidgets();
        });
        if (kept.isEmpty()) return;
        designAt = Math.max(0, Math.min(designAt, kept.size() - 1));
        var shown = kept.get(designAt);
        if (kept.size() > 1) cardButton("<", Tidepool.tr("editor.designs.step.tip"), () -> { designAt = (designAt + kept.size() - 1) % kept.size(); rebuildWidgets(); });
        String label = Tidepool.tr("editor.designs.use", Tidepool.fit(font, shown.name(), 70), designAt + 1, kept.size());
        cardButton(label, Tidepool.tr("editor.designs.use.tip"), () -> {
            Genome g = dev.primordia.core.genome.ShareCode.apply(shown.code(), draft).orElse(null);
            if (g == null) { note("editor.share.bad"); return; }
            if (g.equals(draft)) return;
            history.record(draft);
            pressSnapshot = null;
            draft = g;
            mood.react(EditorMood.Cue.PAINTED);
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 0.9f);
            note("editor.share.pasted");
            rebuildWidgets();
        });
        if (kept.size() > 1) cardButton(">", Tidepool.tr("editor.designs.step.tip"), () -> { designAt = (designAt + 1) % kept.size(); rebuildWidgets(); });
        cardButton(Tidepool.tr("editor.designs.forget"), Tidepool.tr("editor.designs.forget.tip"), () -> {
            DesignLibrary.forget(designAt);
            rebuildWidgets();
        });
    }

    /** In the test pen: a button for each move on the shelf, beside their keys. */
    private void buildPenMoves() {
        if (dancing) {
            buildDance();
            return;
        }
        int[] keys = {GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_E, GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_Q};
        String[] names = {"bite", "eat", "cheer", "rest", "shake", "call"};
        int x = EDGE;
        for (int i = 0; i < keys.length; i++) {
            int key = keys[i];
            var b = button("editor.pen.move." + names[i], () -> {
                penMove(key);
                setFocused(null); // so W, A, S, D and Space keep walking the creature, not pressing the button
            }).tip(Tidepool.tr("editor.pen.move." + names[i] + ".tip")).at(x, shelfY + 5);
            addRenderableWidget(b);
            x += b.getWidth() + 3;
        }
        x = penButton(x, button("editor.pen.dance", this::toggleDance).tip(Tidepool.tr("editor.pen.dance.tip")));
        penButton(x, young());
    }

    private int penButton(int x, Hide.Press b) {
        addRenderableWidget(b.at(x, shelfY + 5));
        return x + b.getWidth() + 3;
    }

    // ---- dancing, and its young ----------------------------------------------------------------------------------------

    private boolean dancing;
    private double danced;
    /** It was walked off its dance: that ends after this frame, not in the middle of it. */
    private boolean walkedOff;
    private Dance.Tune tune = Dance.Tune.LIVELY;
    /** How many of it dance side by side: 1 or 3. */
    private int dancers = 1;
    /** The test pen shows it at the size it hatches at. */
    private boolean asYoung;

    private Hide.Press young() {
        return button(asYoung ? "editor.pen.grown" : "editor.pen.young", this::toggleYoung).tip(Tidepool.tr("editor.pen.young.tip"));
    }

    private void toggleYoung() {
        asYoung = !asYoung;
        setFocused(null);
        rebuildWidgets();
    }

    private void toggleDance() {
        dancing = !dancing;
        danced = 0;
        mood.wake();
        setFocused(null);
        rebuildWidgets();
    }

    /** While it dances: to what, how many of them, and a way to stop. */
    private void buildDance() {
        int x = penButton(EDGE, button("editor.pen.dance.stop", this::toggleDance).tip(Tidepool.tr("editor.pen.dance.stop.tip")));
        x = penButton(x, button("editor.pen.tune." + tune.name().toLowerCase(Locale.ROOT), () -> {
            tune = tune.next();
            danced = 0;
            setFocused(null);
            rebuildWidgets();
        }).tip(Tidepool.tr("editor.pen.tune.tip")));
        x = penButton(x, button(dancers == 1 ? "editor.pen.dancers.one" : "editor.pen.dancers.three", () -> {
            dancers = dancers == 1 ? 3 : 1;
            setFocused(null);
            rebuildWidgets();
        }).tip(Tidepool.tr("editor.pen.dancers.tip")));
        penButton(x, young());
    }

    /** The steps the draft's body has. */
    private List<Dance.Step> danceSteps() {
        return Dance.steps(!rig.plan().legs().isEmpty(), wears(PartSlot.ARM), wears(PartSlot.WING), wears(PartSlot.DETAIL));
    }

    private boolean wears(PartSlot slot) {
        return draft.parts().stream().map(this::defOf).anyMatch(d -> d != null && d.slot().is(slot));
    }

    /** The dance a moment on, with what sounds in it. {@code heard} is off while a clip is made, which has no sound and its own clock. */
    private Dance.Frame dance(double dt, long seed, boolean heard) {
        double from = danced == 0 ? -1e-6 : danced;
        danced += dt;
        if (heard) for (var h : tune.between(from, danced)) dev.primordia.neoforge.client.AnthemPlayer.note(h);
        return Dance.at(danced, tune, danceSteps(), seed);
    }

    /** What the editor is doing: shaping the body, painting it, or walking it about in the test pen. */
    private enum Mode { BUILD, PAINT, TEST }

    private Mode mode() {
        return pen ? Mode.TEST : paintSlot >= 0 ? Mode.PAINT : Mode.BUILD;
    }

    private void switchMode(Mode m) {
        Mode now = mode();
        if (m == now) return;
        if (now == Mode.PAINT) closePaint();
        if (now == Mode.TEST) togglePen();
        if (m == Mode.PAINT) openPaint(0);
        if (m == Mode.TEST) togglePen();
    }

    /** Whether the how-to lines show over the preview; they open by themselves the first time the editor does. */
    private static boolean hintsSeen;
    private boolean showHints = !hintsSeen;
    /** True while the how-to card is open only because the editor opened it, not the player. */
    private boolean hintsByThemselves = !hintsSeen;

    /**
     * Whether the how-to card is drawn. Opened by itself, it stays shut when it would cover much of the creature
     * (a small window or a big GUI scale; playtest 22 Dec 2026); the "?" stays lit until it has been read.
     */
    private boolean hintsShown() {
        return showHints && !(hintsByThemselves && hintsHeight() > (prevY1 - prevY0) * 0.5);
    }

    private int hintsWidth() {
        return Math.min(250, width - 2 * EDGE);
    }

    private int hintsHeight() {
        int lines = 0;
        for (String k : HINTS) lines += font.split(Component.literal("- " + Tidepool.tr(k)), hintsWidth() - 12).size();
        return lines * 10 + 10;
    }

    /** Development screenshots ({@code DevShots}): select a part (or a vertebra) and pick the controls tab. */
    public void devShow(int part, boolean shape, int vert) {
        selected = Math.min(part, draft.parts().size() - 1);
        tool = shape ? "shape" : "move";
        vertebra = vert;
        walking = false;
        rebuildWidgets();
    }

    private void togglePen() {
        pen = !pen;
        hop = dancing = asYoung = false;
        camera.turnTo(pen ? 110 : EditorCamera.YAW, pen ? 28 : EditorCamera.PITCH); // from the side, so that the dummy ahead hides nothing
        penState.x = penState.z = penState.y = penState.vy = penState.floor = penState.heading = 0;
        held.clear();
        setFocused(null);
        rebuildWidgets();
    }

    /** The body and what is on it, as one step to go back to. */
    private record Step(Genome draft, Dressing dressing) {}

    private final class Steps extends dev.primordia.core.editor.History<Step> {
        /** Before anything on it changes, or with the body as it was when that has changed already. */
        void record(Genome before) { record(new Step(before, dressing)); }
    }

    private void undo() { step(history.undo(new Step(draft, dressing)), 0.8f); }

    private void redo() { step(history.redo(new Step(draft, dressing)), 1.1f); }

    private void step(Step to, float pitch) {
        if (to.draft() == draft && to.dressing() == dressing) return;
        draft = to.draft();
        dressing = to.dressing();
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), pitch);
        rebuildWidgets();
    }

    /** True aboard a ship, where a new species is made: it costs no DNA, and keeps the parts of the one it is made from. */
    private boolean making() {
        return target instanceof dev.primordia.neoforge.voyage.ShipEntity;
    }

    private GenomeValidator.PlayerContext context() {
        return making() ? dev.primordia.core.voyage.SpeciesMaking.context(ClientState.unlocked(), original, ClientState.complexityCap()) : ClientState.context();
    }

    /** True when a Spawnling edits its own body: the Swim Editor, with swim parts only. */
    private boolean swimEditor() {
        return target instanceof net.minecraft.world.entity.player.Player p && dev.primordia.neoforge.stage.Stages.isSpawnling(p);
    }

    /** Whether the player may place this part now: unlocked, and in the Swim Editor also reached by growth. */
    private boolean usable(PartDefinition def) {
        if (!context().unlockedParts().contains(def.id()) && !dev.primordia.core.part.HomeBodies.isHome(def.id())) return false;
        return !swimEditor() || dev.primordia.core.tidepool.SwimParts.usable(def.id(),
                dev.primordia.core.tidepool.TidePoolRules.step(ClientState.spawnling.growth()), ClientState.unlocked());
    }

    /** Development screenshots: a category opened. */
    public void forTestsList(dev.primordia.core.part.PartCategories.Category c) {
        var g = dev.primordia.core.part.PartCategories.Group.of(c);
        openGroup(g == null ? dev.primordia.core.part.PartCategories.Group.HEAD : g);
    }

    /** Development screenshots: the gallery of bodies opened. */
    public void forTestsBodies() {
        selectBody();
        openGroup(dev.primordia.core.part.PartCategories.Group.BODY);
    }

    /** Development screenshots: wearing a home body (null: the classic one), nothing selected. */
    public void forTestsWear(String kitId) {
        showHints = false;
        selectBody();
        draft = dev.primordia.core.part.HomeBodies.wear(draft, kitId, PartDataLoader.INSTANCE);
        rebuildWidgets();
    }

    /**
     * Development screenshots: where on screen to take hold of a part or (with {@code handle}) of the selected part's resize
     * handle, or null when it isn't in sight.
     */
    public double[] forTestsAt(String partId, boolean handle) {
        showHints = false;
        if (handle) return partHandle() == null ? null : partHandle()[1];
        for (int i = bodyBoxes; lastDrawn != null && i < lastDrawn.boxes().size(); i++) {
            int owner = lastDrawn.owners().get(i);
            if (owner < 0 || draft.parts().get(owner) != forTestsPart(partId)) continue;
            OrientedBox b = lastDrawn.boxes().get(i);
            for (int k = 0; k < 27; k++) { // its middle may be clear or hidden
                double[] at = toScreen(b.center().add(b.ax().scale(b.hx() * SPOTS[k % 3])).add(b.ay().scale(b.hy() * SPOTS[k / 3 % 3])).add(b.az().scale(b.hz() * SPOTS[k / 9])));
                if (ownerAt(at[0], at[1]) == owner && vertebraAt(at[0], at[1]) < 0) return at;
            }
        }
        return null;
    }

    private static final double[] SPOTS = {0, 0.7, -0.7};

    /** Development screenshots: a part as the draft has it now, the last of its kind. */
    public PartPlacement forTestsPart(String partId) {
        return draft.parts().stream().filter(p -> p.partId().equals(partId)).reduce((a, b) -> b).orElse(null);
    }

    /** Development screenshots: well inside where there is any part (0), the body (-1) or nothing (-2) on the screen, or null. */
    public double[] forTestsSpot(int owner) {
        List<double[]> all = new ArrayList<>();
        for (int y = 60; y < shelfY - 40; y += 3) for (int x = 60; x < width - 60; x += 3) {
            int is = ownerAt(x, y);
            if (inPreview(x, y) && !handleAt(x, y) && (owner >= 0 ? is >= 0 : is == owner)) all.add(new double[]{x, y});
        }
        return all.isEmpty() ? null : all.get(all.size() / 2);
    }

    private boolean handleAt(double x, double y) {
        double[][] spine = spineHandles(), part = partHandle();
        return vertebraAt(x, y) >= 0 || spine != null && (near(spine[0], x, y) || near(spine[1], x, y)) || part != null && near(part[1], x, y) || near(kneeHandle(), x, y);
    }

    /** Development screenshots: the foot of a tile of the shelf, counted from the left when nothing is scrolled. */
    public double[] forTestsTile(int i) { return new double[]{shelf.getX() + 24 + i * 49, shelf.getY() + shelf.getHeight() - 8}; }

    /** Development screenshots: how far the view is turned, how far the shelf is scrolled, and how far the creature is from the pen's middle. */
    public double[] forTestsNow() { return new double[]{camera.yaw(), shelf == null ? 0 : shelf.scrolled(), Math.hypot(penState.x, penState.z)}; }

    public Genome forTestsDraft() { return draft; }

    public void forTestsPen() { togglePen(); }

    /** Development screenshots: the country and the light to stand in; null for where the player is. */
    public void forTestsStage(dev.primordia.core.diorama.Setting setting, dev.primordia.core.diorama.Daylight light) {
        showHints = false;
        forTestsSetting = setting;
        daylight = light;
        if (stage != null) stage.close();
        stage = null;
    }

    private static dev.primordia.core.diorama.Setting forTestsSetting;

    /** Development screenshots: the creature in one of the wide scenes, seen as other screens show it. */
    public void forTestsScene(EditorStage.Scene scene, double yaw, double pitch) {
        forTestsScene = scene;
        camera.turnTo(yaw, pitch);
    }

    private static EditorStage.Scene forTestsScene = EditorStage.Scene.SLICE;

    /** Development screenshots: the creature as a kind that isn't known yet. */
    public void forTestsDark(boolean on) { if (stage != null) stage.dark(on); }

    /** Development screenshots: a controller in use, its mark so many tiles along the shelf. */
    public void forTestsPad(int along) {
        padInUse(true, List.of(Component.literal("A Put on"), Component.literal("B Back"), Component.literal("X Undo"), Component.literal("Y Part tools")));
        for (int i = 0; i < along; i++) padStep(1);
    }

    /** Development screenshots: the outline view on or off. */
    public void forTestsSilhouette(boolean on) {
        showHints = false;
        if (silhouette != on) toggleSilhouette();
        else rebuildWidgets();
    }

    /** Development screenshots: the body with a ready outline and nothing selected, or the paint card wearing a scheme. */
    public void forTestsLook(dev.primordia.core.genome.SpineEdits.Shape shape, Paint paint) {
        selectBody();
        if (shape != null) draft = dev.primordia.core.genome.SpineEdits.shape(draft, shape);
        if (paint != null) {
            if (paintSlot < 0) openPaint(0);
            draft = GenomeEdits.withPaint(draft, paint);
        } else if (paintSlot >= 0) closePaint();
        rebuildWidgets();
    }

    /** Development screenshots: the first stretch of the back made this thick, as a drag on it would. */
    public void forTestsBody(double radius) {
        var segments = new ArrayList<>(draft.segments());
        var first = segments.get(0);
        segments.set(0, new dev.primordia.core.genome.SpineSegment(first.t(), radius, first.pitchDeg()));
        draft = draft.withSegments(segments);
    }

    private List<PartDefinition> allParts() {
        List<PartDefinition> list = new ArrayList<>(PartDataLoader.INSTANCE.all().values());
        if (swimEditor()) list.removeIf(d -> !dev.primordia.core.tidepool.SwimParts.isSwimPart(d.id()));
        list.removeIf(d -> dev.primordia.core.look.BodyKit.is(d.id())); // worn from the gallery of bodies, not added as a part
        list.sort(Comparator.comparing((PartDefinition d) -> d.slot().ordinal()).thenComparing(PartDefinition::id));
        return list;
    }

    /** The shelf's open group and search, kept while the game runs. */
    private static dev.primordia.core.part.PartCategories.Group group = dev.primordia.core.part.PartCategories.Group.HEAD;
    private static String search = "";
    private EditBox searchBox;

    /** Every part the list could show before filters: a higher tier only once you own it, and parts of other planets from the Space stage on. */
    private List<PartDefinition> shownBase() {
        List<PartDefinition> parts = new ArrayList<>(allParts());
        // A higher tier shows once you own it, so the list doesn't triple with parts you can't use yet.
        parts.removeIf(d -> dev.primordia.core.part.PartTiers.tierOf(d.id()) > 1 && !usable(d));
        if (!inSpaceStage()) parts.removeIf(d -> dev.primordia.core.part.PartCategories.fromSpace(d) && !usable(d));
        return parts;
    }

    /** Where each group's row is, kept while the game runs; "" is the search's. */
    private static final java.util.Map<String, Shelf.Place> PLACES = new java.util.HashMap<>();
    private final PartThumbs thumbs = new PartThumbs();
    private Shelf shelf;
    /** The part being dragged out of the list, not yet over the creature, or null. */
    private PartDefinition carried;
    private double carriedX, carriedY;
    private static final List<String> BODY_KINDS = List.of("mammal", "reptile", "bird", "amphibian", "insect");

    /** Every body to wear: the classic one, the home bodies kind by kind, then those of other planets. */
    private List<Shelf.Body> bodies() {
        List<Shelf.Body> out = new ArrayList<>();
        out.add(new Shelf.Body(null, bodyName(null), Tidepool.tr("editor.bodies.group.classic"), false));
        for (String kind : BODY_KINDS) for (String id : dev.primordia.core.part.HomeBodies.ALL)
            if (dev.primordia.core.wild.WildDesigns.kindOf(id).equals(kind))
                out.add(new Shelf.Body(id, capitalised(id.substring(id.indexOf("kit_home_") + 9)), Tidepool.tr("editor.bodies.group." + kind), false));
        boolean space = inSpaceStage();
        for (PartDefinition d : PartDataLoader.INSTANCE.all().values().stream().sorted(Comparator.comparing(PartDefinition::id)).toList()) {
            if (!dev.primordia.core.look.BodyKit.is(d.id()) || dev.primordia.core.part.HomeBodies.isHome(d.id())) continue;
            boolean usable = usable(d);
            if (!usable && !space && dev.primordia.core.part.PartCategories.fromSpace(d)) continue;
            out.add(new Shelf.Body(d.id(), bodyName(d.id()), usable ? Tidepool.tr("editor.bodies.group.other") : Tidepool.tr("editor.locked", d.unlock().hint()), !usable));
        }
        return out;
    }

    private static String bodyName(String id) {
        if (id == null) return Tidepool.tr("editor.home_body.classic");
        if (!dev.primordia.core.part.HomeBodies.isHome(id)) return prettyName(id);
        return Tidepool.tr("editor.home_body", capitalised(id.substring(id.indexOf("kit_home_") + 9)),
                Tidepool.tr("editor.home_body.kind." + dev.primordia.core.wild.WildDesigns.kindOf(id)));
    }

    private boolean inSpaceStage() {
        return minecraft != null && minecraft.player != null && dev.primordia.core.stage.Stage.VOYAGE.equals(dev.primordia.neoforge.form.Forms.get(minecraft.player).stage());
    }

    private void openGroup(dev.primordia.core.part.PartCategories.Group g) {
        group = g;
        madeOpen = false;
        search = "";
        rebuildWidgets();
    }

    /** The row of parts, the groups over it, and the search. */
    private void buildShelf() {
        unlockedShown = ClientState.unlocked();
        List<PartDefinition> base = shownBase();
        boolean groups = base.size() > 12; // a swimmer has too few parts to sort
        String query = groups ? search.trim() : "";
        java.util.Map<dev.primordia.core.part.PartCategories.Group, List<PartDefinition>> in = new java.util.EnumMap<>(dev.primordia.core.part.PartCategories.Group.class);
        if (groups) for (var g : dev.primordia.core.part.PartCategories.Group.values()) {
            List<PartDefinition> parts = dev.primordia.core.part.PartCategories.in(base, g);
            if (!parts.isEmpty() || g == dev.primordia.core.part.PartCategories.Group.BODY && !swimEditor()) in.put(g, parts);
        }
        if (groups && !in.containsKey(group)) group = in.keySet().iterator().next();
        if (groups) buildTabs(in, base.size(), query.isEmpty());

        boolean made = groups && query.isEmpty() && madeShown();
        List<PartDefinition> parts = new ArrayList<>(made ? List.of() : !groups ? base
                : query.isEmpty() ? in.get(group) : dev.primordia.core.part.PartCategories.search(base, query, EditorScreen::prettyName));
        // Parts you can place first; locked ones wait at the end.
        parts.sort(Comparator.comparing((PartDefinition d) -> !usable(d)));
        List<Shelf.Tile> tiles = new ArrayList<>();
        // A swimmer's body is its own kind, with none to swap it for.
        if (!swimEditor()) for (Shelf.Body b : bodies())
            if (query.isEmpty() ? !made && group == dev.primordia.core.part.PartCategories.Group.BODY : b.name().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) tiles.add(Shelf.Tile.of(b));
        for (var line : dev.primordia.core.part.PartTiers.lines(parts)) tiles.add(Shelf.Tile.of(line));
        weaponsShown = ClientWeapons.changes();
        if (made || !query.isEmpty() && mayShape()) for (Weapon w : ClientWeapons.book().weapons().reversed()) {
            Shelf.Made m = tile(w);
            if (made || m.name().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) tiles.add(Shelf.Tile.of(m));
        }
        noMade = made && tiles.isEmpty();
        var place = PLACES.computeIfAbsent(query.isEmpty() ? groups ? made ? "made" : group.name() : "swim" : "", k -> new Shelf.Place());
        int y = shelfY + 7;
        noMatch = tiles.isEmpty() && !made;
        shelf = new Shelf(EDGE, y, width - 2 * EDGE, height - (padHints ? 13 : 0) - 5 - y, tiles, this::usable, dev.primordia.core.part.HomeBodies.body(draft), () -> draft, thumbs, weaponArt, place,
                padHints && !padTools, new Shelf.Host() {
                    @Override public void add(PartDefinition def) { addFromList(def); }
                    @Override public String name(PartDefinition def) { return shortName(def.id()); }
                    @Override public void wear(Shelf.Body body) { wearBody(body.id()); }
                    @Override public void carry(PartDefinition def, double mx, double my) { carryFromList(def, mx, my); }
                    @Override public void putOn(Shelf.Made made) { putOnFromShelf(made); }
                    @Override public void carry(Shelf.Made made, double mx, double my) { carryWeapon(made.weapon(), mx, my); }
                    @Override public void dropCarry() {
                        carried = null;
                        dropWeapon();
                    }
                });
        addRenderableWidget(shelf);
    }

    /** The parts found when the shelf was last filled: finding one more fills it again. */
    private java.util.Set<String> unlockedShown = java.util.Set.of();

    /** A part's name on its tile, where the tab says what kind of part it is and the notches which tier: "Fangs", not "Mouth fangs II". */
    private static String shortName(String id) {
        String base = dev.primordia.core.part.PartTiers.baseOf(id), key = base.substring(base.indexOf(':') + 1);
        for (String kind : new String[]{"mouth_", "eyes_", "leg_", "arm_", "detail_", "ears_", "head_", "body_", "torso_"})
            if (key.startsWith(kind)) return capitalised(key.substring(kind.length()).replace('_', ' '));
        return prettyName(base);
    }

    /** Nothing on the shelf is called what was searched for. */
    private boolean noMatch;

    private void buildTabs(java.util.Map<dev.primordia.core.part.PartCategories.Group, List<PartDefinition>> in, int parts, boolean open) {
        int box = wide ? 104 : 84, x = EDGE, room = width - 2 * EDGE - box - 6, n = in.size() + (mayShape() ? 1 : 0);
        String made = Tidepool.tr("editor.made");
        int words = mayShape() ? font.width(made) : 0;
        for (var g : in.keySet()) words += font.width(Tidepool.tr(g.key()));
        // The names stand closer together before they give way to pictures.
        int pad = Math.min(16, (room - words) / n - 2);
        boolean named = pad >= 7;
        for (var e : in.entrySet()) {
            var g = e.getKey();
            String name = Tidepool.tr(g.key());
            int w = named ? font.width(name) + pad : Math.min(30, room / n - 2);
            PartDefinition sample = e.getValue().stream().filter(this::usable).findFirst().orElse(e.getValue().isEmpty() ? null : e.getValue().get(0));
            boolean body = g == dev.primordia.core.part.PartCategories.Group.BODY || sample == null; // the classic body itself
            addRenderableWidget(new Shelf.Tab(x, shelfY - Hide.TAB, w, name, (gg, cx, cy, size) -> {
                if (body) thumbs.drawBody(gg, null, draft, cx, cy, size + 5);
                else thumbs.draw(gg, sample, draft, cx, cy, size);
            }, named, open && !madeShown() && g == group, () -> openGroup(g)));
            x += w + 2;
        }
        if (mayShape()) addRenderableWidget(new Shelf.Tab(x, shelfY - Hide.TAB, named ? font.width(made) + pad : Math.min(30, room / n - 2), made,
                (gg, cx, cy, size) -> weaponArt.whole(gg, draft, Design.FIRST, cx, cy, size), named, open && madeShown(), this::openMade));
        searchBox = new Hide.Field(width - EDGE - box, shelfY - Hide.TAB, box, Tidepool.tr("editor.search")).hint(Tidepool.tr("editor.search_all", parts));
        searchBox.setMaxLength(32);
        searchBox.setValue(search);
        searchBox.setResponder(v -> {
            if (v.equals(search)) return;
            search = v;
            PLACES.remove("");
            rebuildWidgets();
            if (searchBox != null) {
                setFocused(searchBox);
                searchBox.setFocused(true);
                searchBox.moveCursorToEnd(false);
            }
        });
        addRenderableWidget(searchBox);
    }

    /** A click on a part in the list: it goes where it fits best. */
    private void addFromList(PartDefinition def) {
        draft = GenomeEdits.addPart(draft, def);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1f);
        if (def.slot().kind() == dev.primordia.core.part.PartSlot.Kind.MOUTH) callOut(def.id());
        mood.react(cueFor(def));
        selected = draft.parts().size() - 1;
        makeRoom(selected, false);
        turnToSee(selected);
        vertebra = -1;
        rebuildWidgets();
    }

    /** How the creature takes a new part: a chomp for a mouth, a few steps for legs, a cheer for the rest. */
    private static EditorMood.Cue cueFor(PartDefinition def) {
        return def.slot().is(PartSlot.MOUTH) ? EditorMood.Cue.NEW_MOUTH : def.slot().is(PartSlot.LEG) ? EditorMood.Cue.NEW_LEGS : EditorMood.Cue.ADDED;
    }

    /** The reaction to a part carried in from the list, held back until it is let go so the body stays still under the mouse. */
    private EditorMood.Cue cueOnRelease;

    /**
     * A part dragged out of the list. Over the water it floats under the mouse; once it reaches the creature it is
     * added there and the drag carries on as an ordinary part drag, so it can be slid to just the right spot.
     */
    private void carryFromList(PartDefinition def, double mx, double my) {
        carried = def;
        carriedX = mx;
        carriedY = my;
        if (!inPreview(mx, my) || pick(mx, my, true) == null) return;
        carried = null;
        draft = GenomeEdits.addPart(draft, def);
        selected = draft.parts().size() - 1;
        vertebra = -1;
        dragStart = draft;
        pressX = mx;
        pressY = my;
        moved = true;
        drag = Drag.PART;
        grabX = grabY = 0;
        room.done();
        if (keepsClear(selected)) room.fresh();
        mouseDragged(mx, my, 0, 0, 0);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1f);
        if (def.slot().kind() == dev.primordia.core.part.PartSlot.Kind.MOUTH) callOut(def.id());
        cueOnRelease = cueFor(def);
        rebuildWidgets();
    }

    // ---- made weapons --------------------------------------------------------------------------------------------

    /** Whether the shelf shows the made parts, kept while the game runs. */
    private static boolean madeOpen;
    private final WeaponDrawing weaponArt = new WeaponDrawing();
    /** The made parts are open and there are none. */
    private boolean noMade;
    /** The {@link ClientWeapons#changes} the shelf was filled at. */
    private int weaponsShown;
    /** The part whose own tools are open though a weapon covers it, or -1. */
    private int under = -1;
    private Weapon carriedWeapon;

    private boolean madeShown() { return madeOpen && mayShape(); }

    private void openMade() {
        madeOpen = true;
        search = "";
        rebuildWidgets();
    }

    /** A companion has room for one weapon in all. */
    private boolean oneOnly() { return !(target instanceof net.minecraft.world.entity.player.Player); }

    private Dressing with(Weapon w) { return dressing.with(w, ClientWeapons.book(), oneOnly()); }

    /** Those of {@code on} that are still the player's and have a limb on {@code g}. */
    private static List<Weapon> weapons(Genome g, Dressing on) {
        return on.weapons(ClientWeapons.book(), f -> WeaponLook.place(g, f, PartDataLoader.INSTANCE) >= 0);
    }

    /** What saving would put on and take off. */
    private Dressing.Change changedWeapons() { return Dressing.change(weapons(original, dressedAs), weapons(draft, dressing)); }

    /** The weapon on the draft for a way of attacking: what a new one would be put in place of. */
    java.util.Optional<Weapon> madeOn(Way way) { return weapons(draft, dressing).stream().filter(w -> w.family().way == way).findFirst(); }

    private List<Integer> places(Family f) { return WeaponLook.places(draft, f, PartDataLoader.INSTANCE); }

    // The draft as it is drawn, worked out once per change.
    private Genome dressed, dressedFor;
    private Dressing dressedWith;
    private WeaponBook dressedBook;
    private final java.util.Map<Integer, Weapon> weaponAt = new java.util.HashMap<>();

    private Genome dressed() {
        if (dressed != null && dressedFor == draft && dressedWith == dressing && dressedBook == ClientWeapons.book()) return dressed;
        dressedFor = draft;
        dressedWith = dressing;
        dressedBook = ClientWeapons.book();
        weaponAt.clear();
        for (Weapon w : weapons(draft, dressing)) weaponAt.put(WeaponLook.place(draft, w.family(), PartDataLoader.INSTANCE), w);
        return dressed = dressed(draft);
    }

    private Genome dressed(Genome g) { return WeaponLook.on(g, weapons(g, dressing).stream().map(Weapon::design).toList(), PartDataLoader.INSTANCE); }

    /** The weapon that covers a part of the draft, or null. */
    private Weapon weaponAt(int part) {
        dressed();
        return weaponAt.get(part);
    }

    /** Whether the card is about the weapon on the selected part, not the part. */
    private boolean weaponCard() { return vertebra < 0 && selected >= 0 && under != selected && weaponAt(selected) != null; }

    private Shelf.Made tile(Weapon w) {
        boolean fits = !places(w.family()).isEmpty(), on = fits && dressing.on().contains(w.id());
        boolean other = !on && w.wearer().filter(id -> !id.equals(target.getUUID())).isPresent();
        String where = Tidepool.tr(other ? "editor.made.other" : (on ? "editor.made.on." : "editor.made.for.") + w.family().id());
        return new Shelf.Made(w, WeaponDrawing.title(w), where, on, fits);
    }

    private void madeLines(Shelf.Made made, List<String> lines) {
        lines.add(WeaponDrawing.kind(made.weapon().design()));
        if (!made.weapon().enchants().isEmpty()) lines.add(WeaponDrawing.books(made.weapon()));
        if (!made.fits()) lines.add(Tidepool.tr("shape.unfit." + made.weapon().family().id()));
        else if (!made.on() && made.weapon().wearer().filter(id -> !id.equals(target.getUUID())).isPresent()) lines.add(Tidepool.tr("editor.made.other.tip"));
    }

    private void putOnFromShelf(Shelf.Made made) {
        if (!made.fits()) {
            note("shape.unfit." + made.weapon().family().id());
            return;
        }
        putOn(made.weapon());
        rebuildWidgets();
    }

    /** A weapon goes on the limb it fits, which is then selected. */
    void putOn(Weapon w) {
        madeOpen = true;
        var at = places(w.family());
        if (!at.isEmpty()) putOn(w, at.getFirst());
    }

    /** The same on limb {@code part}: the first one that fits carries it, so that limb becomes the first. */
    private void putOn(Weapon w, int part) {
        boolean first = places(w.family()).getFirst() == part, on = dressing.on().contains(w.id());
        if (!first || !on) {
            history.record(draft);
            pressSnapshot = null; // recorded here, so letting go of the mouse doesn't record it again
            if (!first) draft = GenomeEdits.toFront(draft, part);
            if (!on) dressing = with(w);
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1f);
            mood.react(EditorMood.Cue.ADDED);
        }
        selected = places(w.family()).getFirst();
        vertebra = under = -1;
        tool = "";
        turnToSee(selected);
    }

    private void takeOff(Weapon w) {
        history.record(draft);
        pressSnapshot = null;
        dressing = dressing.without(w.id());
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_REMOVE.get(), 1f);
        mood.react(EditorMood.Cue.REMOVED);
        rebuildWidgets();
    }

    /** A weapon under the mouse, off the shelf or off the limb it was on. */
    private void carryWeapon(Weapon w, double mx, double my) {
        carriedWeapon = w;
        carriedX = mx;
        carriedY = my;
    }

    /** Let go over a limb it fits it goes on that one, and anywhere else on the body on the first. */
    private void dropWeapon() {
        Weapon w = carriedWeapon;
        carriedWeapon = null;
        if (w == null || !inPreview(carriedX, carriedY)) return;
        int over = ownerAt(carriedX, carriedY);
        var fit = places(w.family());
        if (fit.contains(over)) putOn(w, over);
        else if (over >= -1 && fit.isEmpty()) note("shape.unfit." + w.family().id());
        else if (over >= -1 && !dressing.on().contains(w.id())) putOn(w, fit.getFirst());
        rebuildWidgets();
    }

    /** One line of words on the card. */
    private record CardLine(String text, int y) {}

    private final List<CardLine> cardLines = new ArrayList<>();

    private void cardLine(String text) {
        nextRow();
        cardLines.add(new CardLine(Tidepool.fit(font, text, cardW - 2 * EDGE), rowY + 1));
        rowY += 13;
    }

    private void weaponTools(Weapon w) {
        String family = w.family().id();
        var fit = places(w.family());
        titleArrows(() -> stepPart(-1), () -> stepPart(1));
        cardLine(Tidepool.tr("editor.made.on." + family));
        if (fit.size() > 1) doWord("editor.tool.move", Tidepool.tr("editor.made.move.tip"), () -> {
            // The last of the others: each goes to the front in turn, so they all get theirs.
            putOn(w, places(w.family()).getLast());
            rebuildWidgets();
        });
        doWord("editor.made.off", Tidepool.tr("editor.made.off.tip"), () -> takeOff(w));
        doWord("editor.made.another", Tidepool.tr("editor.made.another.tip"), () -> shape(w.family()));
        doWord("editor.made.under", Tidepool.tr("editor.made.under.tip", prettyName(current().partId())), () -> { under = selected; tool = ""; rebuildWidgets(); });
        if (fit.size() > 1) {
            cardLine(Tidepool.tr("editor.made.drag." + family));
            rowX = cardX + 7;
            rowY -= 2;
        }
    }

    /** The made weapon whose numbers are shown: the one pointed at, the selected one, or any that is on. */
    private Weapon lookedAt(int mouseX, int mouseY) {
        var made = shelf == null || drag != Drag.NONE || carriedWeapon != null ? null : shelf.made(mouseX, mouseY);
        if (made != null && made.fits()) return made.weapon();
        if (weaponCard()) return weaponAt(selected);
        return weapons(draft, dressing).stream().findFirst().orElse(null);
    }

    /** What a weapon does on this body, then how many hits it takes to kill and be killed. */
    private List<Plays.Row> weaponRows(Weapon w, Playing was, Playing is, List<Plays.Row> body) {
        Family f = w.family();
        if (numbers == null || numbersFor != draft) numbers = new WeaponNumbers(target, numbersFor = draft);
        Weapon before = weapons(was.of(), was.on()).stream().filter(x -> x.family().way == f.way).findFirst().orElse(null);
        double[] had = before != null ? numbers.of(before) : numbers.bare(f), has = numbers.of(w);
        List<Plays.Row> out = new ArrayList<>();
        String[] icons = {"attack", "speed", "senses"};
        for (int i = 0; i < 3; i++) {
            if (i == 1 && !numbers.four(f)) continue;
            String a = WeaponNumbers.text(had[i]), b = WeaponNumbers.text(has[i]), label = Tidepool.tr("shape." + WeaponNumbers.key(f, i));
            out.add(new Plays.Row(icons[i], "", b, " " + label, a.equals(b) ? 0 : has[i] > had[i] == WeaponNumbers.up(f, i) ? 1 : -1, a.equals(b) ? "" : a, label));
        }
        out.add(body.get(1));
        out.add(body.get(0));
        return out;
    }

    private WeaponNumbers numbers;
    private Genome numbersFor;

    private void readNow() {
        if (now == null || now.of() != draft || now.on() != dressing) now = playing(draft, dressing);
    }

    // ---- the tools for whatever is selected ----------------------------------------------------------------

    /** Where the next row, or the next button on this one, goes on the card. */
    private int rowX, rowY;

    /**
     * The card at the upper right: what is selected (a part, a vertebra, or the body when nothing else is), a word for each
     * thing to do to it, and under them the sliders of the one that is open.
     */
    private void buildTools() {
        if (selected >= draft.parts().size()) selected = draft.parts().size() - 1;
        if (selected >= 0 && isBody(selected)) selected = -1; // a sculpted body is the body, not a part on it
        cardW = width >= 640 ? 232 : 158;
        cardX = width - EDGE - cardW;
        cardY = wide ? 34 : 47;
        rowX = cardX + 7;
        rowY = cardY + 18;
        int first = children().size();
        cardLines.clear();
        if (vertebra >= 0) vertebraTools();
        else if (selected >= 0) partTools();
        else bodyTools();
        cardH = rowY - cardY + (rowX > cardX + 7 ? 21 : 7);
        toolsFrom = first;
        if (children().stream().skip(first).anyMatch(c -> c instanceof ValueSlider)) return;
        // Nothing but words: the card is only as wide as they are.
        int right = cardX + font.width(Tidepool.title(cardTitle())) + (selected >= 0 || vertebra >= 0 ? 54 : 16);
        for (var c : children().subList(first, children().size())) if (c instanceof AbstractWidget b && b.getY() >= cardY + 18) right = Math.max(right, b.getX() + b.getWidth() + 7);
        for (CardLine l : cardLines) right = Math.max(right, cardX + 14 + font.width(l.text()));
        int spare = Math.max(0, cardX + cardW - right);
        for (var c : children().subList(first, children().size())) if (c instanceof AbstractWidget b && b.getY() >= cardY + 18) b.setX(b.getX() + spare);
        cardX += spare;
        cardW -= spare;
    }

    /** The place of the first tool among the screen's widgets. */
    private int toolsFrom;

    /** The row under the last one. */
    private void nextRow() {
        if (rowX == cardX + 7) return;
        rowX = cardX + 7;
        rowY += 16;
    }

    private void onCard(Hide.Press b) {
        if (rowX + b.getWidth() > cardX + cardW - 6) nextRow();
        addRenderableWidget(b.at(rowX, rowY));
        rowX += b.getWidth();
    }

    /** A word that opens a tool, or shuts it. */
    private void toolWord(String name) {
        onCard(word("editor.tool." + name, () -> { tool = tool.equals(name) ? "" : name; rebuildWidgets(); }).on(() -> tool.equals(name)));
    }

    /** A word that does something at once. */
    private void doWord(String key, String tip, Runnable run) {
        onCard(word(key, run).tip(tip));
    }

    private void cardButton(String label, String tip, Runnable run) {
        var b = Hide.button(label, run).tip(tip);
        if (b.getWidth() > cardW - 8) b.wide(cardW - 8);
        onCard(b);
        rowX += 2;
    }

    private Hide.Slide slide(String key, double min, double max, double now, java.util.function.DoubleFunction<String> format, java.util.function.DoubleConsumer onChange) {
        nextRow();
        var s = new Hide.Slide(cardX + EDGE, rowY + 1, cardW - 2 * EDGE, Tidepool.tr(key), min, max, now, format, onChange);
        addRenderableWidget(s);
        rowY += 18;
        return s;
    }

    /** Arrows either side of the card's title, to step through the parts or vertebrae, and one to go back to the body. */
    private void titleArrows(Runnable prev, Runnable next) {
        int x = cardX + cardW - 6;
        addRenderableWidget(Hide.word("x", () -> { selectBody(); rebuildWidgets(); }).tip(Tidepool.tr("editor.tool.body.tip")).at(x -= 12, cardY + 5).wide(12));
        addRenderableWidget(Hide.word(">", next).at(x -= 12, cardY + 5).wide(12));
        addRenderableWidget(Hide.word("<", prev).at(x - 12, cardY + 5).wide(12));
    }

    /** What the card is about: the part, the vertebra, or the body. */
    private String cardTitle() {
        if (vertebra >= 0) {
            int n = draft.segments().size();
            return Tidepool.tr("editor.vert.title", vertebra + 1, n)
                    + (vertebra == 0 ? " " + Tidepool.tr("editor.vert.tail") : vertebra == n - 1 ? " " + Tidepool.tr("editor.vert.head") : "");
        }
        if (weaponCard()) return WeaponDrawing.title(weaponAt(selected));
        return selected >= 0 && selected < draft.parts().size() ? prettyName(current().partId()) : Tidepool.tr("editor.body");
    }

    private void selectBody() {
        selected = -1;
        vertebra = -1;
    }

    private void partTools() {
        if (weaponCard()) {
            weaponTools(weaponAt(selected));
            return;
        }
        PartPlacement p = draft.parts().get(selected);
        PartDefinition def = defOf(p);
        boolean limb = def != null && (def.slot().is(PartSlot.LEG) || def.slot().is(PartSlot.ARM));
        titleArrows(() -> stepPart(-1), () -> stepPart(1));
        for (String t : new String[]{"move", "size", "turn", "shape", "pair"}) toolWord(t);
        doWord("editor.tool.copy", Tidepool.tr("editor.duplicate.tip"), this::duplicateSelected);
        doWord("editor.tool.remove", Tidepool.tr("editor.remove.tip"), this::removeSelected);
        if (weaponAt(selected) != null) doWord("editor.made.back", Tidepool.tr("editor.made.back.tip"), () -> { under = -1; tool = ""; rebuildWidgets(); });
        nextRow();
        switch (tool) {
            case "move" -> placeSliders(p);
            case "size" -> slide("editor.size", 0.5, 1.5, inHand(p).scale(), EditorScreen::percent, v -> updateSelected(GenomeEdits.withScale(inHand(current()), v))).resetTo(1);
            case "turn" -> turnSliders(p, def, limb);
            case "shape" -> shapeSliders(p, limb);
            case "pair" -> pairButtons();
            default -> {}
        }
        // A body has one shot: with two ranged parts on, the one picked last is it.
        if (GenomeEdits.shotWaits(draft, selected, PartDataLoader.INSTANCE)) {
            nextRow();
            cardButton(Tidepool.tr("editor.shot.use"), Tidepool.tr("editor.shot.use.tip"), () -> pairEdit(g -> GenomeEdits.toFront(g, selected), 0));
        }
    }

    /** Whether it is a pair, and the symmetry and line-up edits that would do something to it. */
    private void pairButtons() {
        var parts = PartDataLoader.INSTANCE;
        int at = selected;
        cardButton(Tidepool.tr(current().mirror() ? "editor.pair.single" : "editor.mirror"), Tidepool.tr("editor.mirror.tip"),
                () -> pairEdit(g -> GenomeEdits.setPart(g, selected, GenomeEdits.withMirror(g.parts().get(selected), !g.parts().get(selected).mirror())), selected));
        java.util.function.BiConsumer<String, Runnable> add = (key, run) ->
                cardButton(Tidepool.tr("editor.pair." + key), Tidepool.tr("editor.pair." + key + ".tip"), run);
        if (current().mirror()) add.accept("split", this::splitOrJoin);
        else if (dev.primordia.core.genome.PairEdits.partnerOf(draft, at) >= 0) add.accept("join", this::splitOrJoin);
        if (dev.primordia.core.genome.PairEdits.flipSide(draft, at) != draft)
            add.accept("flip", () -> pairEdit(g -> dev.primordia.core.genome.PairEdits.flipSide(g, selected), selected));
        if (dev.primordia.core.genome.PairEdits.spaceEvenly(draft, at, parts) != draft)
            add.accept("space", () -> pairEdit(g -> dev.primordia.core.genome.PairEdits.spaceEvenly(g, selected, parts), selected));
        if (dev.primordia.core.genome.PairEdits.matchKind(draft, at, parts) != draft)
            add.accept("match", () -> pairEdit(g -> dev.primordia.core.genome.PairEdits.matchKind(g, selected, parts), selected));
    }

    /** Whether a placement is the sculpted body the creature wears. */
    private boolean isBody(int part) {
        return dev.primordia.core.look.BodyKit.is(draft.parts().get(part).partId());
    }

    /** Selects the next part, past the sculpted body. */
    private void stepPart(int step) {
        int n = draft.parts().size();
        for (int tries = 0; tries < n; tries++) {
            selected = Math.floorMod(selected + step, n);
            if (!isBody(selected)) break;
        }
        rebuildWidgets(); // with nothing but a sculpted body to select, this opens the body
    }

    /**
     * Where the part is: along the body and around it, or for an eye or a mouth across the face and up it. A slider that
     * would do nothing (a tail's end, the side a leg hangs from) is dimmed.
     */
    private void placeSliders(PartPlacement p) {
        PartDefinition def = defOf(p);
        var hold = PartDrag.hold(lastDrawn, selected);
        boolean face = def != null && p.seg() >= 0.8 && (def.slot().is(PartSlot.EYES) || def.slot().is(PartSlot.MOUTH));
        if (face || hold == dev.primordia.core.look.CreatureLook.Hold.SOCKET) {
            double max = 0.35;
            slide("editor.across", -max, max, p.offset().x(), EditorScreen::pixels,
                    v -> { PartPlacement c = inHand(current()); updateSelected(PartDrag.withOffset(c, new Vec3(v, c.offset().y(), c.offset().z()))); }).resetTo(0);
            slide("editor.height", -max, max, p.offset().y(), EditorScreen::pixels,
                    v -> { PartPlacement c = inHand(current()); updateSelected(PartDrag.withOffset(c, new Vec3(c.offset().x(), v, c.offset().z()))); }).resetTo(0);
            return;
        }
        var along = slide("editor.position", 0, 1, p.seg(),
                v -> v < 0.08 ? Tidepool.tr("editor.tail") : v > 0.92 ? Tidepool.tr("editor.head") : percent(v), v -> updateSelected(GenomeEdits.withSeg(current(), v)));
        var around = slide("editor.angle", 0, 360, p.angleDeg(), EditorScreen::angleName, v -> updateSelected(GenomeEdits.withAngle(current(), v)));
        boolean fixed = hold == dev.primordia.core.look.CreatureLook.Hold.FIXED;
        along.active = !fixed;
        around.active = !fixed && !(def != null && def.slot().is(PartSlot.LEG));
    }

    /** An offset in blocks, as the pixels it is on a texture. */
    private static String pixels(double v) { return String.format(Locale.ROOT, "%+.1f px", v * 16); }

    /** A copy of the selected part beside it, selected (the button, or Ctrl+D). */
    private void duplicateSelected() {
        if (selected < 0 || selected >= draft.parts().size()) return;
        Genome g = GenomeEdits.duplicatePart(draft, selected);
        if (g == draft) return;
        history.record(draft);
        pressSnapshot = null; // recorded here, so a click on the button doesn't record it again
        boolean before = liesIn(selected);
        draft = g;
        selected = draft.parts().size() - 1;
        makeRoom(selected, before);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1.15f);
        mood.react(EditorMood.Cue.ADDED);
        rebuildWidgets();
    }

    private void removeSelected() {
        if (selected < 0 || selected >= draft.parts().size()) return;
        if (weaponCard()) {
            takeOff(weaponAt(selected));
            return;
        }
        history.record(draft);
        pressSnapshot = null;
        draft = GenomeEdits.removePart(draft, selected);
        under = -1;
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_REMOVE.get(), 1f);
        mood.react(EditorMood.Cue.REMOVED);
        selected = Math.min(selected, draft.parts().size() - 1);
        rebuildWidgets();
    }

    /** The joint's bend (legs, arms), or a free turn in three axes (everything else). */
    private void turnSliders(PartPlacement p, PartDefinition def, boolean limb) {
        PartShape sh = p.shape();
        if (limb) {
            boolean leg = def.slot().is(PartSlot.LEG);
            slide(leg ? "editor.shape.knee" : "editor.shape.elbow", -PartShape.MAX_BEND, PartShape.MAX_BEND, sh.bend(),
                    v -> Math.abs(v) < 0.05 ? Tidepool.tr("editor.shape.normal")
                            : v < 0 ? Tidepool.tr(leg ? "editor.shape.back" : "editor.shape.open", percent(-v)) : Tidepool.tr("editor.shape.bent", percent(v)),
                    v -> updateShape(current().shape().withBend(v))).resetTo(0);
            return;
        }
        slide("editor.shape.tilt", -PartShape.MAX_TURN, PartShape.MAX_TURN, sh.pitch(), EditorScreen::degrees, v -> updateShape(current().shape().withPitch(v))).resetTo(0);
        slide("editor.shape.twist", -PartShape.MAX_TURN, PartShape.MAX_TURN, sh.yaw(), EditorScreen::degrees, v -> updateShape(current().shape().withYaw(v))).resetTo(0);
        slide("editor.shape.lean", -PartShape.MAX_TURN, PartShape.MAX_TURN, sh.roll(), EditorScreen::degrees, v -> updateShape(current().shape().withRoll(v))).resetTo(0);
    }

    private void shapeSliders(PartPlacement p, boolean limb) {
        PartShape sh = p.shape();
        slide(limb ? "editor.shape.length" : "editor.shape.stretch", PartShape.MIN_LENGTH, PartShape.MAX_LENGTH, sh.length(), EditorScreen::percent,
                v -> updateShape(current().shape().withLength(v))).resetTo(1);
        slide(limb ? "editor.shape.thickness" : "editor.shape.width", PartShape.MIN_WIDTH, PartShape.MAX_WIDTH, sh.width(), EditorScreen::percent,
                v -> updateShape(current().shape().withWidth(v))).resetTo(1);
        if (!sh.isDefault()) cardButton(Tidepool.tr("editor.shape.reset"), Tidepool.tr("editor.shape.reset.tip"), () -> pairEdit(g -> GenomeEdits.setPart(g, selected, GenomeEdits.resetShape(g.parts().get(selected))), selected));
    }

    /** Thickness, bend and position of the selected vertebra, the whole spine's tools, and adding or removing vertebrae. */
    private void vertebraTools() {
        List<SpineSegment> segs = draft.segments();
        vertebra = Math.max(0, Math.min(vertebra, segs.size() - 1));
        SpineSegment v = segs.get(vertebra);
        int n = segs.size();
        titleArrows(() -> { vertebra = (vertebra + n - 1) % n; rebuildWidgets(); }, () -> { vertebra = (vertebra + 1) % n; rebuildWidgets(); });
        boolean end = vertebra == 0 || vertebra == n - 1;
        final int idx = vertebra;
        toolWord("shape");
        toolWord("spine");
        if (n < GenomeEdits.MAX_VERTEBRAE) doWord("editor.vert.add", Tidepool.tr("editor.vert.add.tip"), () -> {
            // Halfway to the next one toward the head (or the tail, from the head end).
            int j = vertebra < segs.size() - 1 ? vertebra + 1 : vertebra - 1;
            double t = (segs.get(vertebra).t() + segs.get(j).t()) / 2;
            Genome g = GenomeEdits.addVertebra(draft, t);
            if (g != draft) {
                history.record(draft);
                pressSnapshot = null;
                draft = g;
                vertebra = indexOfVertebra(t);
            }
            rebuildWidgets();
        });
        if (!end) doWord("editor.vert.remove", Tidepool.tr("editor.vert.remove.tip"), this::removeVertebra);
        nextRow();
        if (tool.equals("spine")) {
            spineTool("smooth", dev.primordia.core.genome.SpineEdits::smooth);
            spineTool("straighten", dev.primordia.core.genome.SpineEdits::straighten);
            spineTool("even", dev.primordia.core.genome.SpineEdits::spaceEvenly);
            spineTool("taper_head", g -> dev.primordia.core.genome.SpineEdits.taper(g, true, 0.85));
            spineTool("taper_tail", g -> dev.primordia.core.genome.SpineEdits.taper(g, false, 0.85));
        }
        if (!tool.equals("shape")) return;
        if (!end) slide("editor.vert.position", 0, 1, v.t(), EditorScreen::percent, t -> draft = GenomeEdits.moveVertebra(draft, idx, t));
        slide("editor.vert.thickness", GenomeEdits.MIN_RADIUS, GenomeEdits.MAX_RADIUS, v.radius(),
                rr -> String.format(Locale.ROOT, "%.2f", rr), rr -> draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.sizeVertebra(draft, idx, rr)));
        slide("editor.vert.bend", -GenomeEdits.MAX_PITCH, GenomeEdits.MAX_PITCH, v.pitchDeg(),
                a -> Math.abs(a) < 2 ? Tidepool.tr("editor.vert.straight")
                        : Tidepool.tr(a > 0 ? "editor.vert.up" : "editor.vert.down", String.format(Locale.ROOT, "%.0f", Math.abs(a) / 4)),
                a -> draft = GenomeEdits.bendVertebra(draft, idx, a)).resetTo(0);
        slide("editor.vert.depth", dev.primordia.core.genome.SpineSegment.MIN_DEPTH, dev.primordia.core.genome.SpineSegment.MAX_DEPTH, v.depth(),
                d -> Math.abs(d - 1) < 0.03 ? Tidepool.tr("editor.vert.depth.even") : Tidepool.tr(d > 1 ? "editor.vert.depth.tall" : "editor.vert.depth.flat", percent(d)),
                d -> draft = GenomeEdits.deepenVertebra(draft, idx, d)).resetTo(1);
    }

    /** One of the whole-spine tools, if it would change something. */
    private void spineTool(String key, java.util.function.Function<Genome, Genome> tool) {
        if (tool.apply(draft) == draft) return;
        cardButton(Tidepool.tr("editor.spine." + key), Tidepool.tr("editor.spine." + key + ".tip"), () -> {
            Genome g = tool.apply(draft);
            if (g == draft) return;
            history.record(draft);
            pressSnapshot = null; // recorded here, so the click doesn't record it again
            draft = g;
            vertebra = Math.min(vertebra, draft.segments().size() - 1);
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.1f);
            rebuildWidgets();
        });
    }

    private int indexOfVertebra(double t) {
        List<SpineSegment> segs = draft.segments();
        int best = 0;
        for (int i = 1; i < segs.size(); i++) if (Math.abs(segs.get(i).t() - t) < Math.abs(segs.get(best).t() - t)) best = i;
        return best;
    }

    private void removeVertebra() {
        Genome g = GenomeEdits.removeVertebra(draft, vertebra);
        if (g == draft) return;
        history.record(draft);
        draft = g;
        vertebra = Math.max(0, vertebra - 1);
        pressSnapshot = null;
        rebuildWidgets();
    }

    private void updateShape(PartShape sh) {
        updateSelected(current().withShape(sh));
    }

    private static String percent(double v) { return String.format(Locale.ROOT, "%.0f%%", v * 100); }

    private static String degrees(double v) { return String.format(Locale.ROOT, "%+.0f\u00B0", v); }

    /** The body: its length and thickness, its build, a ready outline for its back, and kept designs. */
    private void bodyTools() {
        toolWord("size");
        toolWord("build");
        toolWord("outline");
        if (!swimEditor()) toolWord("designs"); // a swimmer's body is its own kind and isn't kept or swapped here
        nextRow();
        switch (tool) {
            case "size" -> {
                slide("editor.length", GenomeEdits.MIN_LENGTH, GenomeEdits.MAX_LENGTH, draft.spineLength(), v -> String.format(Locale.ROOT, "%.1f", v),
                        v -> draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.reshape(draft, v, draft.maxRadius())));
                slide("editor.thickness", GenomeEdits.MIN_RADIUS, GenomeEdits.MAX_RADIUS, draft.maxRadius(), v -> String.format(Locale.ROOT, "%.2f", v),
                        v -> draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.reshape(draft, draft.spineLength(), v)));
            }
            case "build" -> {
                BodyBuild build = draft.build();
                slide("editor.depth", BodyBuild.MIN_DEPTH, BodyBuild.MAX_DEPTH, build.depth(), EditorScreen::percent, v -> draft = draft.withBuild(draft.build().withDepth(v))).resetTo(1);
                slide("editor.head_wide", BodyBuild.MIN_HEAD, BodyBuild.MAX_HEAD, build.headWide(), EditorScreen::percent, v -> draft = draft.withBuild(draft.build().withHeadWide(v))).resetTo(1);
                slide("editor.head_tall", BodyBuild.MIN_HEAD, BodyBuild.MAX_HEAD, build.headTall(), EditorScreen::percent, v -> draft = draft.withBuild(draft.build().withHeadTall(v))).resetTo(1);
            }
            case "outline" -> {
                // One heavy mass and thin ends read best (see SpineEdits.Shape).
                var now = dev.primordia.core.genome.SpineEdits.shapeOf(draft);
                for (var shape : dev.primordia.core.genome.SpineEdits.Shape.values()) if (shape != now) {
                    String name = Tidepool.tr("editor.shape." + shape.name().toLowerCase(Locale.ROOT));
                    cardButton(name, Tidepool.tr("editor.shape.tip", name), () -> {
                        Genome g = dev.primordia.core.genome.SpineEdits.shape(draft, shape);
                        if (g == draft) return;
                        history.record(draft);
                        pressSnapshot = null; // recorded here, so the click doesn't record it again
                        draft = g;
                        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.1f);
                        rebuildWidgets();
                    });
                }
            }
            case "designs" -> designRow();
            default -> {}
        }
    }

    /** Swaps the body for another (null: the classic built one), as one undo step. */
    private void wearBody(String bodyId) {
        Genome g = dev.primordia.core.part.HomeBodies.wear(draft, bodyId, PartDataLoader.INSTANCE);
        if (g.equals(draft)) return;
        history.record(draft);
        pressSnapshot = null; // recorded here, so the click doesn't record it again
        draft = g;
        selected = -1;
        mood.react(EditorMood.Cue.ADDED);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1.0f);
        rebuildWidgets();
    }

    private PartPlacement current() {
        return draft.parts().get(selected);
    }

    /** The dragged part after snapping to the body's guides; Ctrl places it freely. */
    private PartPlacement snapped(PartPlacement placed, PartDefinition def) {
        if (hasControlDown()) {
            snap = null;
            return placed;
        }
        boolean was = snap != null && snap.snapped();
        var before = snap;
        snap = dev.primordia.core.genome.EditorSnap.snap(draft, selected, placed, def.slot(), PartDataLoader.INSTANCE);
        // A soft tick each time the part clicks onto a new guide.
        if (snap.snapped() && !(was && java.util.Objects.equals(before.along(), snap.along()) && java.util.Objects.equals(before.around(), snap.around()))) {
            if (minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.8f, 0.12f));
        }
        return snap.placement();
    }

    /** A short line over the preview that fades after a few seconds (a design copied, a code that didn't work). */
    private String note;
    private long noteUntil;

    private void note(String key) {
        note = Tidepool.tr(key);
        noteUntil = Util.getMillis() + 3500;
    }

    /** Ctrl+C: the draft's design to the clipboard as a share code. */
    private void copyDesign() {
        if (minecraft == null) return;
        minecraft.keyboardHandler.setClipboard(dev.primordia.core.genome.ShareCode.encode(draft));
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.3f);
        note("editor.share.copied");
    }

    /** Ctrl+V: a share code from the clipboard becomes the draft, as one undo step. Save still checks and prices it. */
    private void pasteDesign() {
        if (minecraft == null) return;
        String text = minecraft.keyboardHandler.getClipboard();
        Genome g = dev.primordia.core.genome.ShareCode.apply(text, draft).orElse(null);
        if (g == null) {
            note(dev.primordia.core.genome.ShareCode.looksLikeCode(text) ? "editor.share.bad" : "editor.share.none");
            return;
        }
        if (g.equals(draft)) return;
        history.record(draft);
        draft = g;
        selected = -1;
        vertebra = -1;
        mood.react(EditorMood.Cue.PAINTED);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 0.9f);
        note("editor.share.pasted");
        rebuildWidgets();
    }

    /** Applies a symmetry or line-up edit to the selected part as one undo step. */
    private void pairEdit(java.util.function.Function<Genome, Genome> edit, int selectAfter) {
        Genome g = edit.apply(draft);
        if (g == draft) return;
        history.record(draft);
        pressSnapshot = null; // recorded here, so a click on a button doesn't record it again
        boolean before = liesIn(selected);
        draft = g;
        selected = Math.max(0, Math.min(selectAfter, draft.parts().size() - 1));
        makeRoom(selected, before);
        ui(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.2f);
        rebuildWidgets();
    }

    /** Split the selected pair into two parts, or join the selected part and the one facing it into a pair. */
    private void splitOrJoin() {
        if (selected < 0) return;
        if (current().mirror()) pairEdit(g -> dev.primordia.core.genome.PairEdits.splitPair(g, selected), selected);
        else pairEdit(g -> dev.primordia.core.genome.PairEdits.joinPair(g, selected), dev.primordia.core.genome.PairEdits.indexAfterJoin(draft, selected));
    }

    /** The selected part sized, turned or moved by a slider or a handle: with No clipping on, as far as there is room. */
    private void updateSelected(PartPlacement p) {
        if (keepsClear(selected)) {
            draft = room.with(draft, room.toward(p));
            againstUntil = room.against() == NoClip.NOTHING ? 0 : Util.getMillis() + 900;
        } else draft = GenomeEdits.setPart(draft, selected, p);
    }

    // ---- no clipping ----------------------------------------------------------------------------------------

    private final EditorRoom room = new EditorRoom();
    /** The parts of the draft that lie in something, and until when they are pointed out. */
    private Set<Integer> tangled = Set.of();
    private long tangledShownUntil;
    /** Until when what stopped the wheel or a slider is pointed out: there may be no press under way that shows it. */
    private long againstUntil;
    /** How many of them the line about it was built for. */
    private int tangledShown;
    private Button tangledButton;

    /** Whether the part is to be kept clear, and ready for it. */
    private boolean keepsClear(int part) { return EditorRoom.on() && part >= 0 && room.ready(draft, dressed(), part); }

    private void toggleClear() {
        room.done();
        EditorRoom.set(!EditorRoom.on());
        note(EditorRoom.on() ? "editor.clear.on" : "editor.clear.off");
        rebuildWidgets();
    }

    /** Finds a part that was just put on, or changed all at once, the nearest clear place; one that lay in something already is left alone. */
    private void makeRoom(int part, boolean before) {
        if (!keepsClear(part)) return;
        PartPlacement p = draft.parts().get(part);
        if (before || !room.troubled(p)) return;
        PartPlacement to = room.settle(p);
        if (room.troubled(to)) note("editor.clear.no_room");
        if (!to.equals(p)) draft = room.with(draft, to);
        else room.done();
    }

    /** Whether the part lies in something as it is. */
    private boolean liesIn(int part) { return keepsClear(part) && room.troubled(draft.parts().get(part)); }

    /** Where the drag has got to, for the frames after it in which there is more to look at. */
    private double dragX, dragY;
    private boolean waits;

    /** The part under the mouse, with No clipping on. */
    private void dragClear(double mx, double my, PartDefinition def, boolean oneSide) {
        dragX = mx;
        dragY = my;
        waits = PartDrag.mounts(lastDrawn, selected).isEmpty();
        if (waits) return; // just off the shelf: it has to be drawn once to know what holds it
        boolean homeless = room.homeless();
        if (room.turns(oneSide)) {
            room.done();
            if (!keepsClear(selected)) return;
            if (homeless) room.fresh();
        }
        room.hold(view, lastScale, lastDrawn, bodyBoxes, lastPose.spine(), current(), oneSide, mx + grabX, my + grabY);
        boolean guides = !hasControlDown() && PartDrag.hold(lastDrawn, selected) == dev.primordia.core.look.CreatureLook.Hold.SURFACE;
        dev.primordia.core.genome.EditorSnap.Result[] on = new dev.primordia.core.genome.EditorSnap.Result[1];
        PartPlacement p = room.drag(mx + grabX, my + grabY, def.slot(), sculpted(), !guides ? null : q -> {
            on[0] = dev.primordia.core.genome.EditorSnap.snap(draft, selected, q, def.slot(), PartDataLoader.INSTANCE);
            return on[0].snapped() ? on[0].placement() : null;
        });
        if (on[0] != null && on[0].snapped() && p.equals(on[0].placement())) snapped(p, def);
        else snap = null;
        if (!p.equals(current())) draft = room.with(draft, p);
    }

    /** "2 parts overlap" and "Make room" just over the shelf, while No clipping is on and something lies in something. */
    private void buildTangled() {
        tangledButton = null;
        tangledShown = 0;
        if (!EditorRoom.on() || pen || paintSlot >= 0 || tangled.isEmpty()) return;
        tangledShown = tangled.size();
        tangledButton = Hide.button(Tidepool.tr(tangledShown == 1 ? "editor.clear.one" : "editor.clear.some", tangledShown), this::showTangled).tip(Tidepool.tr("editor.clear.some.tip"));
        var fix = Hide.button(Tidepool.tr(room.clearing() ? "editor.clear.fixing" : "editor.clear.fix"), () -> {
            room.untangle(draft, dressed());
            rebuildWidgets();
        }).tip(Tidepool.tr("editor.clear.fix.tip"));
        // Left of the light and the view like the problems, over them if there are any or if there is no room for it there.
        int w = tangledButton.getWidth() + 2 + fix.getWidth(), x = Math.min((width - w) / 2, viewX - 6 - w);
        int y = problemsButton != null || x < EDGE ? shelfY - 49 : shelfY - 33;
        x = Math.max(EDGE, x);
        tangledButton.setX(x);
        tangledButton.setY(y);
        addRenderableWidget(tangledButton);
        addRenderableWidget(fix.at(x + tangledButton.getWidth() + 2, y));
    }

    /** Points the overlapping parts out for a while, and selects the next of them. */
    private void showTangled() {
        tangledShownUntil = Util.getMillis() + 4000;
        int next = -1;
        for (int k = 1; k <= draft.parts().size() && next < 0; k++) {
            int i = Math.floorMod(selected + k, draft.parts().size());
            if (tangled.contains(i) && !isBody(i)) next = i;
        }
        if (next < 0) return;
        selected = next;
        vertebra = -1;
        tool = "";
        turnToSee(next);
        rebuildWidgets();
    }

    /** Between edits: what lies in what now, and the parts that have been moved clear. */
    private void lookForTangles() {
        if (!EditorRoom.on() || mouseHeld || drag != Drag.NONE || pen || paintSlot >= 0) return;
        Genome clear = room.untangled(draft);
        if (clear != null) {
            if (clear == draft) note("editor.clear.no_room");
            else {
                history.record(draft);
                draft = clear;
                ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1.1f);
                note("editor.clear.fixed");
            }
            tangledShown = -1;
        }
        tangled = room.tangled(draft, dressed());
    }

    /** Species whose whole body you know: their colours are yours to wear. */
    private static List<dev.primordia.core.genome.Genome> wearable() {
        var snap = dev.primordia.neoforge.client.ClientJournal.latest().orElse(null);
        if (snap == null) return List.of();
        java.util.Map<String, dev.primordia.core.genome.Genome> bodies = new java.util.HashMap<>();
        for (var e : snap.catalogue()) e.body().ifPresent(b -> bodies.put(e.id(), b));
        List<dev.primordia.core.genome.Genome> out = new java.util.ArrayList<>();
        for (var row : snap.species()) {
            var body = bodies.get(row.id());
            if (body != null && dev.primordia.core.progress.StudyLadder.has(row.study(), dev.primordia.core.progress.StudyLadder.Rung.KNOW_BODY)) out.add(body);
        }
        out.sort(java.util.Comparator.comparing(dev.primordia.core.genome.Genome::name));
        return out;
    }

    /** Puts on the next known species' paint and pattern. */
    private void wearNext(List<dev.primordia.core.genome.Genome> worn) {
        int idx = -1;
        for (int i = 0; i < worn.size(); i++) if (mine(worn.get(i).paint()).equals(draft.paint())) idx = i;
        draft = GenomeEdits.withPaint(draft, mine(worn.get((idx + 1) % worn.size()).paint()));
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PAINT.get(), 1.2f);
        mood.react(EditorMood.Cue.PAINTED);
    }

    // ---- validation and save ---------------------------------------------------------------------------

    // What the draft adds up to, worked out once per change instead of every frame.
    private Genome cachedFor;
    private List<GenomeValidator.Violation> cachedProblems = List.of();
    private CreatureProfile cachedProfile, originalProfile;
    private int cachedCost;

    private void refresh() {
        if (cachedFor == draft) return;
        cachedFor = draft;
        cachedProblems = making() ? dev.primordia.core.voyage.SpeciesMaking.problems(original, draft, PartDataLoader.INSTANCE, context())
                : GenomeValidator.validate(original, draft, PartDataLoader.INSTANCE, context());
        cachedProfile = StatCalculator.profile(draft, PartDataLoader.INSTANCE);
        cachedCost = making() ? 0 : StatCalculator.editCost(original, draft, PartDataLoader.INSTANCE);
        if (originalProfile == null) originalProfile = StatCalculator.profile(original, PartDataLoader.INSTANCE);
    }

    private List<GenomeValidator.Violation> problems() {
        refresh();
        return cachedProblems;
    }

    private boolean canSave() {
        return unsaved() && problems().isEmpty();
    }

    private void save() {
        if (savedAt > 0 || !canSave()) return;
        if (saveButton != null) saveFrom = new double[]{saveButton.getX() + saveButton.getWidth() / 2.0, saveButton.getY() + saveButton.getHeight() / 2.0};
        posing = pen = confirmLeave = false;
        paintSlot = -1;
        held.clear();
        padWalk(0, 0, false);
        if (!draft.equals(original)) PacketDistributor.sendToServer(plan != null ? new JobBodyPayload(plan.id(), java.util.Optional.of(draft)) : new SaveGenomePayload(target.getId(), draft));
        // After the body, since they may go on a limb it only has now.
        Dressing.Change change = changedWeapons();
        if (change.off() != null) PacketDistributor.sendToServer(WeaponActPayload.weapon(WeaponActPayload.Act.TAKE_OFF, change.off(), Util.NIL_UUID));
        for (var id : change.wear()) PacketDistributor.sendToServer(WeaponActPayload.weapon(WeaponActPayload.Act.WEAR, id, target.getUUID()));
        leaving = true; // it is saved: whatever closes the screen from here on, there is nothing to keep
        savedAt = Util.getMillis();
        silhouette = false;
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1.3f);
        mood.react(EditorMood.Cue.ADDED);
        camera.whole();
        rebuildWidgets();
    }

    /** When Save was pressed, or 0: the DNA flies into the creature before the screen closes. */
    private long savedAt;
    private static final long SAVE_MS = 1100;

    /** DNA from the button into the body, each speck on its own curve, and a glow where it goes in. */
    private void renderSaving(GuiGraphics g) {
        double t = (Util.getMillis() - savedAt) / (double) SAVE_MS;
        if (stage == null || saveFrom == null || lastPose == null || view == null) return;
        double[] to = toScreen(new BodyMesher.Spine(lastPose.spine()).pointAt(0.5));
        List<float[]> out = new ArrayList<>();
        double in = 0;
        for (int i = 0; i < 34; i++) {
            double k = (t * 1.35 - i * 0.011) / 0.8;
            if (k <= 0) continue;
            if (k >= 1) { in = Math.max(in, 1 - (k - 1) * 3); continue; }
            double e = k * k * (3 - 2 * k), bend = Math.sin(Math.PI * k) * (((i * 0.618) % 1) - 0.5) * 130;
            double dx = to[0] - saveFrom[0], dy = to[1] - saveFrom[1], len = Math.max(1, Math.hypot(dx, dy));
            float x = (float) (saveFrom[0] + dx * e - dy / len * bend), y = (float) (saveFrom[1] + dy * e + dx / len * bend);
            boolean gold = i % 4 == 0;
            out.add(new float[]{x, y, 0, 3.5f + 2 * (i % 3), gold ? 1f : 0.45f, gold ? 0.85f : 1f, gold ? 0.45f : 0.85f, (float) Math.min(1, Math.min(k, 1 - k) * 6)});
        }
        if (in > 0) out.add(new float[]{(float) to[0], (float) to[1], 0, (float) (45 + 60 * (1 - in)), 0.5f, 1f, 0.85f, (float) in * 0.7f});
        g.flush();
        stage.lights(out);
    }

    private double[] saveFrom;

    @Override
    public void tick() {
        super.tick();
        if (savedAt > 0) {
            if (Util.getMillis() - savedAt >= SAVE_MS || !target.isAlive()) leave();
            return;
        }
        // Keep the Save button's state current as the draft changes.
        if (saveButton != null) {
            saveButton.active = canSave();
            saveButton.setMessage(Component.literal(saveLabel()));
        }
        lookForTangles();
        if (!pen && paintSlot < 0 && !posing && !confirmLeave && !mouseHeld && !(getFocused() instanceof EditBox) && (EditorRoom.on() ? tangled.size() : 0) != tangledShown) rebuildWidgets();
        // The problems chip follows the draft; rebuilt between presses, never in the middle of a drag or typing.
        if (!pen && paintSlot < 0 && !confirmLeave && !mouseHeld && !(getFocused() instanceof EditBox) && (problems().size() != problemsShown || !ClientState.unlocked().equals(unlockedShown) || weaponsShown != ClientWeapons.changes())) rebuildWidgets();
        // Wheel and arrow-key nudges don't rebuild the screen, so keep Undo and Redo current here.
        if (revert != null) revert.active = paintOpenedWith != null && !paintOpenedWith.paint().equals(draft.paint());
        if (undoButton != null) undoButton.active = history.canUndo();
        if (redoButton != null) redoButton.active = history.canRedo();
        if (!target.isAlive()) leave();
    }

    // ---- drawing -----------------------------------------------------------------------------------------

    /** The creature in its country, its handles, and the hide the controls sit on. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderPreview(g);
        if (confirmLeave) return;
        if (plan != null && !pen && paintSlot < 0) renderPile(g);
        if (!pen && paintSlot < 0) renderHandles(g, mouseX, mouseY);
        if (pen) renderDummy(g);
        // The shelf runs off the screen's edges; everything else has a piece of hide of its own.
        Hide.band(g, shelfY, width, height);
        Hide.strip(g, viewX - 2, shelfY - 34, width - EDGE + 4 - viewX, 16);
        if (cardH > 0) Hide.patch(g, cardX, cardY, cardW, cardH);
        Hide.cords(g, saveButton.getX(), wide ? 0 : 17, saveButton.getY(), saveButton.getWidth());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderMouseX = mouseX;
        renderMouseY = mouseY;
        if (confirmLeave) {
            renderModal(g, mouseX, mouseY, partialTick);
            return;
        }
        if (posing) {
            renderPosing(g, mouseX, mouseY, partialTick);
            return;
        }
        if (savedAt > 0) { // the controls are done with
            renderPreview(g);
            renderSaving(g);
            return;
        }
        refresh();
        thumbs.frame(g, draft);
        weaponArt.frame(g, draft);
        if (problemsButton != null) problemsButton.visible = showProblems || padHints || shelf == null || shelf.part(mouseX, mouseY) == null && shelf.body(mouseX, mouseY) == null && shelf.made(mouseX, mouseY) == null;
        super.render(g, mouseX, mouseY, partialTick);
        pendingTip = null;
        renderDna(g, mouseX, mouseY);
        if (cardH > 0) g.drawString(font, Tidepool.title(fitTitle(cardTitle(), cardW - (vertebra >= 0 || selected >= 0 ? 54 : 14))), cardX + EDGE, cardY + 8, Hide.CREAM, true);
        if (cardH > 0) for (CardLine l : cardLines) g.drawString(font, l.text(), cardX + EDGE, l.y(), Hide.DIM, true);
        if (paintSlot >= 0) {
            int[] now = {draft.paint().base(), draft.paint().accent(), draft.paint().detail()};
            for (int i = 0; i < 3; i++) {
                g.fill(paintX[i], shelfY + 6, paintX[i] + 9, shelfY + 15, 0xFF000000);
                g.fill(paintX[i] + 1, shelfY + 7, paintX[i] + 8, shelfY + 14, 0xFF000000 | now[i]);
            }
        } else if (pen) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("editor.pen.hint") + "   " + Tidepool.tr("editor.pen.hint_moves"), width - 2 * EDGE), EDGE, shelfY + 26, Hide.DIM, false);
        } else {
            if (noMatch) g.drawString(font, Tidepool.tr("editor.no_match"), EDGE, shelfY + 24, Hide.DIM, false);
            if (noMade) {
                int y = shelfY + 14;
                for (var l : font.split(Component.literal(Tidepool.tr("editor.made.none")), Math.min(360, width - 2 * EDGE))) g.drawString(font, l, EDGE, y += 10, Hide.CREAM, false);
            }
            renderPlays(g, mouseX, mouseY);
        }
        String line = restoredAt > 0 && Util.getMillis() - restoredAt < RESTORED_NOTE_MS ? Tidepool.tr("editor.restored")
                : draft.parts().isEmpty() ? Tidepool.tr("editor.add_hint") : null;
        String breath = breathWarning();
        if (breath != null) Tidepool.centred(g, font, Tidepool.fit(font, breath, width - 2 * EDGE), width / 2, shelfY - 46, Hide.BAD, true);
        else if (line != null) Tidepool.centred(g, font, Tidepool.fit(font, line, width - 2 * EDGE), width / 2, shelfY - 46, Hide.TEAL, true);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        if (paintSlot < 0 && !pen) {
            if (hintsShown()) renderHints(g);
            else if (carried == null && carriedWeapon == null) renderHoverCard(g, mouseX, mouseY);
        }
        // The part being dragged off the shelf floats under the mouse until it reaches the creature.
        if (carried != null) thumbs.draw(g, carried, draft, (int) carriedX, (int) carriedY, 30);
        if (carriedWeapon != null) weaponArt.whole(g, draft, carriedWeapon.design(), (int) carriedX, (int) carriedY, 44);
        if (padHints) renderPadHints(g);
        if (pendingTip != null) g.renderTooltip(font, font.split(Component.literal(pendingTip), 180), mouseX, mouseY);
        g.pose().popPose();
    }

    private static final String[] HINTS = {"editor.hint1", "editor.hint2", "editor.hint_pairs", "editor.hint_view", "editor.hint_list", "editor.hint_keys"};

    /** The how-to card, just above the shelf at the left. */
    private void renderHints(GuiGraphics g) {
        int w = hintsWidth(), lh = 10;
        List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
        for (String k : HINTS) lines.addAll(font.split(Component.literal("- " + Tidepool.tr(k)), w - 12));
        int h = lines.size() * lh + 10, x = EDGE, y = Math.max(42, shelfY - 18 - h);
        Hide.patch(g, x, y, w, h);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 6, y + 6 + i * lh, Hide.CREAM, false);
    }

    /** The DNA you have, left of Save. */
    private void renderDna(GuiGraphics g, int mouseX, int mouseY) {
        String text = making() ? Tidepool.tr("editor.dna_free") : Tidepool.tr("editor.dna", ClientState.dna());
        int y = saveButton.getY() + 3, right = saveButton.getX() - 6;
        if (!wide && making()) return; // no room, and nothing to pay
        int w = font.width(text) + 12, x = right - w;
        Hide.strip(g, x - 3, y, w + 5, 14);
        Tidepool.icon(g, "dna", x, y + 2);
        g.drawString(font, text, x + 12, y + 3, cachedCost > ClientState.dna() ? Hide.BAD : Hide.TEAL, true);
        if (!making() && mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + 14)
            pendingTip = Tidepool.tr("editor.dna.tip", ClientState.dna(), Math.max(0, cachedCost), Math.max(0, -cachedCost));
        else if (saveButton.isHovered() && making()) pendingTip = Tidepool.tr("editor.species_free", dev.primordia.core.voyage.SpeciesMaking.MADE);
    }

    // ---- how the body plays --------------------------------------------------------------------------------

    private static final String[] STAT_FORMAT = {"%.0f", "%.2f", "%.0f", "%.0f", "%.0f", "%.2f"};

    /** A body, the sentences about it, and what it can do. */
    private record Playing(Genome of, Dressing on, CreatureProfile profile, dev.primordia.core.editor.BodyReading reading, dev.primordia.core.progress.Diet diet) {}

    private Playing saved, now, tried;

    private Playing playing(Genome g, Dressing on) {
        CreatureProfile p = StatCalculator.profile(g, PartDataLoader.INSTANCE);
        var bare = ownBody() ? dev.primordia.core.editor.BodyReading.player(p.stats(), dev.primordia.core.anim.BodyFit.of(g, PartDataLoader.INSTANCE), growth())
                .withWork(swimEditor() ? java.util.Map.of() : dev.primordia.core.work.BodyWork.of(g, PartDataLoader.INSTANCE))
                : dev.primordia.core.editor.BodyReading.companion(p.stats());
        // Its plain blows are those of what is on its arms or in its mouth.
        var blow = weapons(g, on).stream().filter(w -> w.family().way == Way.BLOW).findFirst();
        return new Playing(g, on, p, blow.map(w -> bare.withBlow(new WeaponNumbers(target, g).of(w)[0])).orElse(bare), dev.primordia.core.progress.Diet.of(g, PartDataLoader.INSTANCE));
    }

    private boolean ownBody() { return plan == null && minecraft != null && target == minecraft.player; }

    private double growth() { return dev.primordia.core.progress.DnaRewards.growthHealth(ClientState.lifetimeDna()); }

    /** The body with the part or the body pointed at on the shelf put on, or null when none is. */
    private Playing trying(int mouseX, int mouseY) {
        if (shelf == null || drag != Drag.NONE || carried != null) return null;
        var part = shelf.part(mouseX, mouseY);
        var body = shelf.body(mouseX, mouseY);
        var made = shelf.made(mouseX, mouseY);
        if (made != null && (made.on() || !made.fits()) || part == null && body == null && made == null) return null;
        String id = part != null ? part.id() : made != null ? "made " + made.weapon().id() : "body " + body.id();
        if (tried == null || tryFor != draft || tryOn != dressing || !id.equals(tryId)) {
            tryFor = draft;
            tryOn = dressing;
            tryId = id;
            tried = made != null ? playing(draft, with(made.weapon()))
                    : playing(part != null ? GenomeEdits.addPart(draft, part) : dev.primordia.core.part.HomeBodies.wear(draft, body.id(), PartDataLoader.INSTANCE), dressing);
        }
        return tried;
    }

    /**
     * What the body does in play, in sentences: against the saved body, or with something on the shelf pointed at, what putting it
     * on would change. A narrow screen has only the numbers; pointing at one says the rest.
     */
    private void renderPlays(GuiGraphics g, int mouseX, int mouseY) {
        if (saved == null) saved = playing(original, dressedAs);
        readNow();
        Playing next = trying(mouseX, mouseY), was = next == null ? saved : now, is = next == null ? now : next;
        if (plan != null) {
            renderJobs(g, mouseX, mouseY, was, is);
            return;
        }
        changes = next == null ? List.of() : Plays.of(was.reading(), is.reading(), was.diet(), is.diet(), ownBody()).stream().filter(r -> r.change() != 0).toList();
        List<Plays.Row> rows = Plays.of(was.reading(), is.reading(), was.diet(), is.diet(), ownBody());
        Weapon lookedAt = madeShown() ? lookedAt(mouseX, mouseY) : null;
        if (lookedAt != null) {
            // With the made parts open it is about them: what the one looked at does, and what comes of it.
            rows = weaponRows(lookedAt, was, is, rows);
            changes = next == null ? List.of() : rows.stream().filter(r -> r.change() != 0).toList();
        }
        List<Chip> chips = wide && lookedAt == null ? chips(was, is) : List.of();
        int x = EDGE, y = 42, w = wide ? 164 : 60, rh = wide ? 13 : 11;
        int lines = chips.isEmpty() ? 0 : chips.get(chips.size() - 1).row() + 1;
        boolean homes = wide && lookedAt == null && feelsElements();
        int top = bodiesH(), full = top + (wide ? 11 : 8) + rows.size() * rh + (homes ? rh : 0) + lines * 13;
        while (lines > 0 && y + full > shelfY - 18) { lines--; full -= 13; }
        Hide.patch(g, x, y, w, full);
        renderBodies(g, mouseX, mouseY);
        int ry = y + top + (wide ? 8 : 6);
        int[] stats = {0, 2, 1, 4, 5};
        for (int i = 0; i < rows.size(); i++, ry += rh) {
            var r = rows.get(i);
            if (r.change() != 0) g.fill(x + 6, ry - 2, x + w - 6, ry + rh - 2, r.change() > 0 ? 0x304FA060 : 0x30B04040);
            if (wide) r.drawBig(g, font, x + 6, ry, w - 13, 24);
            else {
                Tidepool.icon(g, r.icon(), x + 6, ry - 1);
                if (i < 5) g.drawString(font, r.number().isEmpty() ? "-" : r.number(), x + 18, ry, r.colour(), false);
            }
            if (over(mouseX, mouseY, x, ry - 2, w, rh))
                pendingTip = lookedAt != null ? r.text() : r.text() + (i < stats.length ? "\n" + Tidepool.tr("stat." + STAT_NAMES[stats[i]]) + statSources(stats[i], STAT_FORMAT[stats[i]])
                        + (i == 0 ? "\n" + Tidepool.tr("stat.armour") + statSources(3, STAT_FORMAT[3]) + night(is) : "")
                        : i > stats.length ? "\n" + Tidepool.tr("editor.plays.work.tip")
                        : "\n" + work(is.of()) + (feelsElements() && !wide ? "\n" + home(is) : ""));
        }
        if (homes) {
            // Where it can live, which a part may have just changed.
            int now = elements(is).reach().size(), before = elements(was).reach().size();
            if (now != before) g.fill(x + 6, ry - 2, x + w - 6, ry + rh - 2, now > before ? 0x304FA060 : 0x30B04040);
            g.drawString(font, Tidepool.fit(font, home(is), w - 13), x + 6, ry, now > before ? Hide.GOOD : now < before ? Hide.BAD : Hide.CREAM, true);
            if (over(mouseX, mouseY, x, ry - 2, w, rh)) pendingTip = home(is) + "\n" + Tidepool.tr("editor.home.tip");
            ry += rh;
        }
        for (Chip c : chips) {
            if (c.row() >= lines) continue;
            int cx = x + 7 + c.x(), cy = ry + c.row() * 13;
            Hide.strip(g, cx, cy, c.w(), 12);
            g.drawString(font, c.text(), cx + 4, cy + 2, c.change() > 0 ? Hide.GOOD : c.change() < 0 ? Hide.BAD : Hide.CREAM, false);
            if (!c.tip().isEmpty() && over(mouseX, mouseY, cx, cy, c.w(), 12)) pendingTip = c.tip();
        }
        playsH = full;
        playsW = w;
        renderGauge(g, mouseX, mouseY, now.profile().complexity(), is.profile().complexity());
    }

    // ---- the bodies for jobs ---------------------------------------------------------------------------------

    /** You, Fighter and Worker, at the top of the panel at the left: drawn with it, since it lies over the other controls. */
    private final List<Hide.Press> bodyWords = new ArrayList<>();

    private void buildBodies() {
        if (!leads) return;
        int x = EDGE + 4, y = 45;
        for (Plan p : new Plan[]{null, Plan.FIGHTER, Plan.WORKER}) {
            if (p == null && !you) continue;
            var b = word("editor.body." + (p == null ? "you" : p.id()), () -> turn(p)).on(() -> p == plan);
            if (p != null) b.tip(Tidepool.tr("editor.body.tip"));
            bodyWords.add(addWidget(b.at(x, y)));
            if (wide) x += b.getWidth() + 3;
            else y += 13;
        }
    }

    private int bodiesH() { return bodyWords.isEmpty() ? 0 : wide ? 16 : bodyWords.size() * 13 + 2; }

    private void renderBodies(GuiGraphics g, int mouseX, int mouseY) {
        for (var b : bodyWords) b.render(g, mouseX, mouseY, 0);
    }

    /** Asks for another of the bodies. What was changed on this one is saved or let go of first. */
    private void turn(@javax.annotation.Nullable Plan to) {
        if (to == plan) return;
        if (unsaved()) {
            turnTo = to == null ? "" : to.id();
            onClose();
            return;
        }
        PacketDistributor.sendToServer(new JobBodyPayload(to == null ? "" : to.id(), java.util.Optional.empty()));
    }

    /** The body asked for when the question about unsaved changes came up, or null. */
    @javax.annotation.Nullable private String turnTo;

    /** Another body's editor takes this one's place: the player is still at it as far as anybody else can tell. */
    public void giveWay() {
        shaping = true;
        leaving = true;
        stash = null;
    }

    /** How many of its job's things each job of this plan earns with a body. */
    private int earns(Genome body, String job) {
        var r = dev.primordia.neoforge.client.ui.WorkPips.of(body).get(job);
        return r == null ? 0 : JobPile.count(r.pips() > 0, r.skill());
    }

    /** What the body is for: each job it does, with more of what that job brings in the better it is at it. */
    private void renderJobs(GuiGraphics g, int mouseX, int mouseY, Playing was, Playing is) {
        List<JobPile.Row> rows = JobPile.rows(plan);
        int x = EDGE, y = 42, w = wide ? 164 : 60, rh = wide ? 19 : 13, top = bodiesH(), full = top + 9 + (rows.size() + (plan == Plan.WORKER ? 1 : 0)) * rh;
        Hide.patch(g, x, y, w, full);
        renderBodies(g, mouseX, mouseY);
        int ry = y + top + 5;
        int[] had = rows.stream().mapToInt(r -> earns(was.of(), r.job())).toArray();
        for (int i = 0; i < rows.size(); i++, ry += rh) {
            var r = rows.get(i);
            int n = earns(is.of(), r.job());
            if (n != had[i]) g.fill(x + 6, ry, x + w - 6, ry + rh, n > had[i] ? 0x304FA060 : 0x30B04040);
            Tidepool.icon(g, "role_" + r.job(), x + (wide ? 9 : 5), ry + (rh - 9) / 2);
            String name = dev.primordia.neoforge.client.ui.WorkPips.name(r.job());
            if (wide) g.drawString(font, Tidepool.fit(font, name, 50), x + 22, ry + (rh - 7) / 2, n > had[i] ? Hide.GOOD : n < had[i] ? Hide.BAD : Hide.CREAM, true);
            float px = wide ? 13 : 8, step = wide ? 16 : 8;
            for (int k = 0; k < JobPile.FULL; k++) thing(g, r.item(), x + (wide ? 74 : 15) + k * step, ry + (rh - px) / 2, px, k < n);
            if (over(mouseX, mouseY, x, ry, w, rh)) pendingTip = name + "\n" + Tidepool.tr(n == 0 ? "work.cant." + r.job() : "editor.body.row");
        }
        if (plan == Plan.WORKER) { // what the body itself grows for the town
            var had0 = BodyGood.of(was.of());
            var grows = BodyGood.of(is.of());
            int n = grows.map(BodyGood::each).orElse(0), before = had0.map(BodyGood::each).orElse(0);
            if (n != before) g.fill(x + 6, ry, x + w - 6, ry + rh, n > before ? 0x304FA060 : 0x30B04040);
            String item = grows.or(() -> had0).map(BodyGood::item).orElse(BodyGood.WOOL);
            if (wide) g.drawString(font, Tidepool.fit(font, Tidepool.tr("editor.body.grows"), 62), x + 9, ry + (rh - 7) / 2, n > before ? Hide.GOOD : n < before ? Hide.BAD : Hide.CREAM, true);
            float px = wide ? 13 : 8, step = wide ? 16 : 8;
            for (int k = 0; k < JobPile.FULL; k++) thing(g, item, x + (wide ? 74 : 15) + k * step, ry + (rh - px) / 2, px, k < n);
            if (over(mouseX, mouseY, x, ry, w, rh)) pendingTip = Tidepool.tr("editor.body.grows") + "\n" + (n == 0 ? Tidepool.tr("editor.body.grows.none")
                    : Tidepool.tr("editor.body.grows.tip", n, itemName(item))) + "\n" + Tidepool.tr("editor.body.grows.parts");
        }
        changes = List.of();
        playsH = full;
        playsW = w;
        renderGauge(g, mouseX, mouseY, now.profile().complexity(), is.profile().complexity());
    }

    private static String itemName(String item) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(item)).getDescription().getString();
    }

    /** An item, or only its dark shape where it is still to be earned. */
    private static void thing(GuiGraphics g, String item, float x, float y, float size, boolean lit) {
        var ps = g.pose();
        ps.pushPose();
        ps.translate(x, y, 0);
        ps.scale(size / 16, size / 16, 1);
        if (!lit) g.setColor(0.09f, 0.05f, 0.03f, 1);
        g.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(item))), 0, 0);
        g.flush();
        if (!lit) g.setColor(1, 1, 1, 1);
        ps.popPose();
    }

    private Genome pileFor;
    private List<String> pile = List.of();
    private long pileGrew;
    private int pileHad;
    private static final long DROP_MS = 280;

    /** What this body would bring in, in a heap beside it. New things drop on it, and the creature is glad of them. */
    private void renderPile(GuiGraphics g) {
        if (rig == null || lastScale <= 0) return;
        if (pileFor != draft) {
            List<String> is = JobPile.pile(plan, BodyGood.of(draft), job -> earns(draft, job));
            if (pileFor != null && is.size() > pile.size()) {
                pileGrew = Util.getMillis();
                pileHad = pile.size();
                mood.play(EditorMood.Move.CHEER);
            }
            pileFor = draft;
            pile = is;
        }
        if (pile.isEmpty()) return;
        float px = (float) Math.max(12, Math.min(26, lastScale * 0.45));
        double[] foot = toScreen(Vec3.ZERO);
        double x0 = Math.min(foot[0] + lastScale * rig.viewSize() * 0.5, width - EDGE - px * 3.4), y0 = Math.min(foot[1] + px * 0.4, shelfY - 36);
        long since = Util.getMillis() - pileGrew;
        int[] rows = {5, 4, 3, 2};
        int n = 0;
        for (int r = 0; r < rows.length; r++) for (int i = 0; i < rows[r] && n < pile.size(); i++, n++) {
            double fall = n < pileHad || pileGrew == 0 ? 0 : Math.max(0, 1 - (since - (n - pileHad) * 90) / (double) DROP_MS);
            if (fall > 1.0001) continue; // still to come
            thing(g, pile.get(n), (float) (x0 + (i + r * 0.5) * px * 0.62), (float) (y0 - px - r * px * 0.42 - fall * fall * 40), px, true);
        }
        // Items are drawn high over the page: what comes after them starts from a clean slate.
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.clear(256, net.minecraft.client.Minecraft.ON_OSX);
    }

    /** How large a block of the creature was drawn in the last frame. */
    private float lastScale;

    // ---- complexity ------------------------------------------------------------------------------------------

    private static final int GAUGE_H = 36;
    private int gaugeX, gaugeY, gaugeW;

    /** Under the modes and between the buttons at the left (which end at {@code buttons}) and what is at the right, or beside the stats where that is too tight. */
    private void placeGauge(int buttons) {
        int card = width - EDGE - (width >= 640 ? 232 : 158) - 6;
        int left = wide ? Math.max(buttons, EDGE + 164) + 8 : buttons + 6;
        int right = wide ? card : saveButton.getX() - 14 - (making() ? 0 : font.width(Tidepool.tr("editor.dna", ClientState.dna())) + 12);
        gaugeY = 25;
        if (right - left < (wide ? 130 : 100)) {
            left = EDGE + (wide ? 164 : 60) + 4;
            right = card;
            gaugeY = 42;
        }
        gaugeW = Math.min(180, right - left);
        gaugeX = Math.max(left, Math.min((width - gaugeW) / 2, right - gaugeW));
    }

    /**
     * How much body this level can hold and how much of it is used: what decides whether another part fits, so it stands on its
     * own over the creature. With a part on the shelf pointed at, {@code next} is what it would come to.
     */
    private void renderGauge(GuiGraphics g, int mouseX, int mouseY, int used, int next) {
        int cap = ClientState.context().complexityCap(), x = gaugeX, y = gaugeY, w = gaugeW;
        boolean over = next > cap;
        Hide.patch(g, x, y, w, GAUGE_H);
        // The number, big, and what it is out of.
        var big = Tidepool.title(String.valueOf(next));
        String of = "/ " + cap;
        int numbers = font.width(big) * 2 + 3 + font.width(of), nx = x + w - 8 - numbers;
        String label = over ? Tidepool.tr("editor.complexity.over", next - cap) : Tidepool.tr("editor.complexity");
        // The word goes in the title face, in the body face where that is too wide, and the icon stands alone where both are.
        int room = w - 20 - 6 - numbers - 8;
        Component name = font.width(Tidepool.title(label)) <= room ? Tidepool.title(label) : Component.literal(label);
        boolean named = font.width(name) <= room;
        if (named) g.drawString(font, name, x + 20, y + 13, over ? Hide.BAD : Hide.GOLD, true);
        boolean icon = named || numbers + 28 <= w;
        if (!named) nx = x + (w - numbers + (icon ? 12 : 0)) / 2;
        if (icon) Tidepool.icon(g, "complexity", named ? x + 8 : nx - 12, y + 12);
        int colour = over ? Hide.BAD : Hide.CREAM;
        var ps = g.pose();
        ps.pushPose();
        ps.translate(nx, y + 9, 0);
        ps.scale(2, 2, 1);
        g.drawString(font, big, 0, 0, colour, true);
        ps.popPose();
        g.drawString(font, of, nx + font.width(big) * 2 + 3, y + 16, over ? Hide.BAD : Hide.DIM, true);
        // The bar: what is used, and what the part pointed at would add or take away.
        int bx = x + 8, by = y + GAUGE_H - 10, bw = w - 16;
        int now = filled(used, cap, bw), then = filled(next, cap, bw);
        g.fill(bx - 1, by - 1, bx + bw + 1, by + 5, 0xFF1A0F0A);
        g.fill(bx, by, bx + Math.min(now, then), by + 4, over ? Hide.BAD : Hide.GOLD);
        if (now != then) g.fill(bx + Math.min(now, then), by, bx + Math.max(now, then), by + 4, over ? 0xFFFFC0A8 : then > now ? Hide.GOOD : 0xFF746142);
        if (over(mouseX, mouseY, x, y, w, GAUGE_H)) pendingTip = Tidepool.tr("editor.plays.complexity.tip", next, cap);
    }

    private static int filled(int used, int cap, int w) { return cap <= 0 ? w : Math.max(0, Math.min(w, Math.round(w * used / (float) cap))); }

    /** Whether the elements (docs/elements.md) are felt by the body being made: the player's own, out of the Tide Pool. */
    private boolean feelsElements() {
        return ownBody() && dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.ELEMENTS)
                && !dev.primordia.neoforge.stage.Stages.isSpawnling(minecraft.player);
    }

    private dev.primordia.core.dwell.Elements.Body elements(Playing p) {
        return new dev.primordia.core.dwell.Elements.Body(dev.primordia.neoforge.form.Forms.get(minecraft.player).born(), p.profile().abilities());
    }

    /** How the night sees the body being made ({@code docs/monsters.md}), on a line of its own, or nothing where it doesn't look. */
    private String night(Playing p) {
        if (!ownBody() || dev.primordia.neoforge.stage.Stages.isSpawnling(minecraft.player) || !dev.primordia.neoforge.vanilla.MonsterReads.on()) return "";
        return "\n" + Tidepool.tr("editor.night.seen." + dev.primordia.core.wild.MonsterSight.seen(dev.primordia.core.anim.BodyFit.of(p.of(), PartDataLoader.INSTANCE).height(), p.profile().abilities()))
                + " " + Tidepool.tr("editor.night.prey." + dev.primordia.core.wild.MonsterSight.prey(dev.primordia.core.editor.BodyReading.playerHealth(p.profile().stats(), growth())));
    }

    /** "At home in: Land, Sea". */
    private String home(Playing p) {
        return Tidepool.tr("editor.home", elements(p).reach().stream().map(d -> Tidepool.tr("dwelling." + d.id())).collect(java.util.stream.Collectors.joining(", ")));
    }

    /** What saving this body here and now would leave the player short of, or null: the water over their head, or the air round them. */
    private String breathWarning() {
        if (saved == null || now == null || !feelsElements()) return null;
        var had = elements(saved);
        var has = elements(now);
        boolean under = minecraft.player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER);
        if (under) return had.breathesWater() && !has.breathesWater() ? Tidepool.tr("editor.no_gills") : null;
        return had.breathesAir() && !has.breathesAir() ? Tidepool.tr("editor.no_lungs") : null;
    }

    private int playsW, playsH;
    /** The sentences that what is pointed at on the shelf would change. */
    private List<Plays.Row> changes = List.of();

    private static boolean over(double mx, double my, int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    /** An ability or a trait of the whole body, on a chip: gained (1), lost (-1) or kept. */
    private record Chip(String text, String tip, int change, int x, int row, int w) {}

    private List<Chip> chips(Playing was, Playing is) {
        List<String[]> all = new ArrayList<>(); // text, tip, change
        var had = was.profile().abilities();
        for (String a : is.profile().abilities().stream().sorted().toList()) all.add(new String[]{prettyName(a), "", had.contains(a) ? "0" : "1"});
        for (String a : had.stream().sorted().toList()) if (!is.profile().abilities().contains(a)) all.add(new String[]{prettyName(a), "", "-1"});
        for (var t : dev.primordia.core.part.BodyTraits.of(is.of(), PartDataLoader.INSTANCE)) all.add(new String[]{Tidepool.tr("trait." + t.id()), Tidepool.tr("trait." + t.id() + ".tip"), "0"});
        all.sort(Comparator.comparingInt(c -> c[2].equals("0") ? 1 : 0)); // what changes comes first, so it is never cut off
        List<Chip> out = new ArrayList<>();
        int x = 0, row = 0;
        for (String[] c : all) {
            int change = Integer.parseInt(c[2]);
            String text = (change > 0 ? "+ " : change < 0 ? "\u2212 " : "") + c[0];
            int w = font.width(text) + 8;
            if (x > 0 && x + w > 150) { x = 0; row++; }
            out.add(new Chip(text, c[1], change, x, row, w));
            x += w + 2;
        }
        return out;
    }

    /** What this body would be good at: your kin take your body, so it decides what your tribe is good at later. */
    private String work(Genome g) {
        List<String> lines = new ArrayList<>();
        lines.add(Tidepool.tr("work.good_at"));
        for (var r : dev.primordia.neoforge.client.ui.WorkPips.of(g).values()) lines.add(dev.primordia.neoforge.client.ui.WorkPips.name(r.role()) + ": "
                + (r.pips() == 0 ? Tidepool.tr("work.cant." + r.role()) : Tidepool.tr("of", r.pips(), dev.primordia.core.nest.NestRoles.MAX_PIPS)));
        lines.add(Tidepool.tr("work.tip.kin"));
        return String.join("\n", lines);
    }

    /** What is pointed at on the shelf, just above it: its name and cost, and what putting it on would do. */
    private void renderHoverCard(GuiGraphics g, int mouseX, int mouseY) {
        if (shelf == null) return;
        var part = shelf.part(mouseX, mouseY);
        var body = shelf.body(mouseX, mouseY);
        var made = shelf.made(mouseX, mouseY);
        if (part == null && body == null && made == null) return;
        boolean locked = part != null ? !usable(part) : made != null ? !made.fits() : body.locked();
        String title = part != null ? prettyName(part.id()) : made != null ? made.name() : body.name(), cost = part == null || locked ? "" : Tidepool.tr("editor.dna", part.cost());
        List<Plays.Row> rows = wide || locked ? List.of() : changes;
        List<String> lines = new ArrayList<>();
        if (made != null) madeLines(made, lines);
        else if (part == null) lines.add(body.tip());
        else if (locked) lines.add(Tidepool.tr("editor.locked", dev.primordia.core.progress.MobParts.hint(part)));
        else {
            if (swimEditor()) {
                String water = dev.primordia.core.tidepool.SwimParts.waterTipKey(part.id());
                if (water != null) lines.add(Tidepool.tr(water));
            }
            for (String a : part.abilities()) if (now != null && !now.profile().abilities().contains(a)) lines.add(Tidepool.tr("editor.plays.new", prettyName(a)));
            PartDataLoader.INSTANCE.renderData(part.id()).ifPresent(j -> j.chores().forEach(c -> {
                if (dev.primordia.core.nest.Tending.Chore.parse(c) != null) lines.add(capitalised(Tidepool.tr("editor.d.chore." + c)));
            }));
            // The sentences go by whole hits and tenths: what a part adds that is too little to change one is said as it is.
            String adds = adds(part.stats());
            if (!adds.isEmpty()) lines.add(adds);
            else if (lines.isEmpty() && changes.isEmpty()) lines.add(Tidepool.tr(part.stats().speed() != 0 || part.stats().jump() != 0 ? "editor.plays.small"
                    : part.moves().isEmpty() && part.diet() == dev.primordia.core.progress.Diet.NONE && part.abilities().isEmpty() && part.work().isEmpty() ? "editor.plays.looks" : "editor.plays.same"));
            dev.primordia.core.companion.SenseRules.of(part).ifPresent(s -> lines.add(Tidepool.tr(s.key())));
            for (var s : dev.primordia.core.sense.Sense.of(part).stream().sorted().toList()) lines.add(Tidepool.tr("editor.scouts." + s.id()));
            lines.add(Tidepool.tr("editor.plays.adds_complexity", part.complexity()));
        }
        // Beside the panel, or under it where there is room for that.
        boolean beside = wide && 42 + playsH > shelfY - 72 && viewX - 6 - (EDGE + playsW + 4) >= 120;
        int x = beside ? EDGE + playsW + 4 : EDGE, w = beside ? Math.min(210, viewX - 6 - x) : wide ? 210 : width - 2 * EDGE;
        List<net.minecraft.util.FormattedCharSequence> text = new ArrayList<>();
        for (String l : lines) text.addAll(font.split(Component.literal(l), w - 18));
        int h = 26 + (rows.size() + text.size()) * 10, y = shelfY - 18 - h - (padHints && problemsButton != null ? 18 : 0);
        Hide.patch(g, x, y, w, h);
        g.drawString(font, Tidepool.fit(font, title, w - 24 - font.width(cost)), x + 9, y + 8, Hide.GOLD, true);
        g.drawString(font, cost, x + w - 9 - font.width(cost), y + 8, Hide.TEAL, true);
        y += 20;
        for (var r : rows) { r.draw(g, font, x + 9, y, x + w - 9); y += 10; }
        for (var l : text) { g.drawString(font, l, x + 9, y, Hide.CREAM, false); y += 10; }
    }

    /** The whole points a part adds: "+2 health, +1 armour", or "". */
    private static String adds(Stats s) {
        double[] v = values(s);
        List<String> out = new ArrayList<>();
        for (int i : new int[]{0, 3, 2, 4}) if (Math.round(v[i]) != 0) out.add(String.format(Locale.ROOT, "%+d ", Math.round(v[i])) + Tidepool.tr("stat." + STAT_NAMES[i]).toLowerCase(Locale.ROOT));
        return String.join(", ", out);
    }

    private static final String[] STAT_NAMES = {"health", "speed", "attack", "armour", "senses", "jump"};

    /** The stats the body would have with the part under the mouse in the list added, and what they were worked out for. */
    private Genome tryFor;
    private Dressing tryOn;
    private String tryId;

    /** Where stat {@code i} comes from, one line each: the starting body, every part that changes it, every body trait. */
    private String statSources(int i, String fmt) {
        StringBuilder out = new StringBuilder();
        for (var share : StatCalculator.breakdown(draft, PartDataLoader.INSTANCE)) {
            double v = values(share.stats())[i];
            if (v == 0) continue;
            String who = share.trait() != null ? Tidepool.tr("trait." + share.trait().id())
                    : share.part() < 0 ? Tidepool.tr("editor.stat.from_body")
                    : prettyName(share.partId()) + (share.instances() > 1 ? " \u00D7" + share.instances() : "");
            String amount = String.format(Locale.ROOT, fmt, Math.abs(v));
            out.append('\n').append(who).append(share.part() < 0 && share.trait() == null ? " " : v > 0 ? " +" : " \u2212").append(amount);
        }
        return out.toString();
    }

    /** A tooltip to draw last, over everything. */
    private String pendingTip;

    // ---- problems -----------------------------------------------------------------------------------------

    private Button problemsButton;
    private boolean showProblems;
    /** How many problems the chip was built for. */
    private int problemsShown;

    /** "2 problems" over the middle of the shelf when something blocks Save; open, it lists them above itself. */
    private void buildProblems() {
        List<GenomeValidator.Violation> list = problems();
        problemsShown = list.size();
        if (list.isEmpty()) {
            showProblems = false;
            return; // tick() rebuilds once problems appear
        }
        String label = list.size() == 1 ? Tidepool.tr("editor.problem") : Tidepool.tr("editor.problems", list.size());
        int w = Math.min(width - 2 * EDGE, 300);
        problemsButton = Hide.button(label, () -> { showProblems = !showProblems; rebuildWidgets(); });
        // Left of the light and the view, in the middle if they leave room for it there.
        problemsButton.setX(Math.max(EDGE, Math.min((width - problemsButton.getWidth()) / 2, viewX - 6 - problemsButton.getWidth())));
        problemsButton.setY(shelfY - 33);
        addRenderableWidget(problemsButton);
        if (!showProblems) return;
        int rows = Math.min(list.size(), 5), y = shelfY - 37 - rows * 15;
        for (int i = 0; i < rows; i++) {
            var v = list.get(i);
            addRenderableWidget(Hide.button(readable(v.message()), () -> {
                        showProblems = false;
                        if (v.part() >= 0 && v.part() < draft.parts().size()) { selected = v.part(); vertebra = -1; tool = ""; }
                        rebuildWidgets();
                    }).at((width - w) / 2, y + i * 15).wide(w).tip(Tidepool.tr(v.part() >= 0 ? "editor.problem.go" : "editor.problem.close")));
        }
    }

    /** A validator message with part ids ("primordia:leg_stout") turned into names ("Stout leg"). */
    private static String readable(String message) {
        var m = java.util.regex.Pattern.compile("[a-z0-9_]+:[a-z0-9_/]+").matcher(message);
        StringBuilder out = new StringBuilder();
        while (m.find()) m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(prettyName(m.group())));
        m.appendTail(out);
        return out.toString();
    }

    /** The creature watches the cursor while it is over the preview and nothing is being dragged. */
    private void watchCursor(double dt) {
        if (minecraft == null || lastPose == null || view == null || drag != Drag.NONE || confirmLeave) {
            mood.look(0, 0, dt);
            return;
        }
        double mx = minecraft.mouseHandler.xpos() * width / Math.max(1, minecraft.getWindow().getScreenWidth());
        double my = minecraft.mouseHandler.ypos() * height / Math.max(1, minecraft.getWindow().getScreenHeight());
        if (!inPreview(mx, my)) {
            mood.look(0, 0, dt);
            return;
        }
        Vec3 head = new BodyMesher.Spine(lastPose.spine()).pointAt(1);
        double[] h = toScreen(head), r = toScreen(head.add(new Vec3(1, 0, 0))), u = toScreen(head.add(Vec3.UP));
        // For a picture it never looks down: the mouse has to go down there to take it.
        double[] gaze = EditorMood.gaze(mx - h[0], posing ? Math.min(0, my - h[1]) : my - h[1], r[0] - h[0], r[1] - h[1], u[0] - h[0], u[1] - h[1]);
        mood.look(gaze[0], gaze[1], dt);
    }

    private static double[] values(Stats s) {
        return new double[]{s.health(), s.speed(), s.attack(), s.defence(), s.perception(), s.jump()};
    }

    private void renderPreview(GuiGraphics g) {
        if (drag == Drag.PART && moved && lastDrawn != null && (waits || room.more())) mouseDragged(dragX, dragY, 0, 0, 0);
        Genome dressed = dressed();
        if (rig == null || rigFor != dressed) {
            rig = new CreatureRig(dressed, WeaponDrawing.PARTS);
            rigFor = dressed;
        }
        long now = Util.getNanos();
        double dt = clip != null ? dev.primordia.core.editor.Clip.DELAY / 100.0 : Math.min(0.1, (now - lastNanos) / 1e9);
        lastNanos = now;
        pops.see(dressed, lastDrawn);
        pops.update(dt);
        // Hold the body still while something is being dragged, so it doesn't walk out from under the mouse.
        boolean holding = drag != Drag.NONE && drag != Drag.ORBIT;
        boolean still = holding || aiming();
        if (!still) animTime += dt;
        double[] mouse = mouseNow();
        if (mouse[0] != restX || mouse[1] != restY) camera.stir();
        restX = mouse[0];
        restY = mouse[1];
        camera.update(dt, drag == Drag.ORBIT, still || pen || posing || confirmLeave || savedAt > 0 || getFocused() instanceof EditBox);
        mood.update(dt, holding);
        long seed = draft.id().getMostSignificantBits() ^ draft.id().getLeastSignificantBits();
        double time = animTime;
        CreatureRig.Motion motion;
        Dance.Frame dance = null;
        double grown = pen && asYoung ? dev.primordia.core.breeding.BreedingRules.HATCHLING_SIZE : 1;
        if (pen) {
            Stats st = StatCalculator.profile(draft, PartDataLoader.INSTANCE).stats();
            int fwd = (held.contains(GLFW.GLFW_KEY_W) || held.contains(GLFW.GLFW_KEY_UP) || padFwd > 0 ? 1 : 0)
                    - (held.contains(GLFW.GLFW_KEY_S) || held.contains(GLFW.GLFW_KEY_DOWN) || padFwd < 0 ? 1 : 0);
            int turn = (held.contains(GLFW.GLFW_KEY_A) || held.contains(GLFW.GLFW_KEY_LEFT) || padTurn > 0 ? 1 : 0)
                    - (held.contains(GLFW.GLFW_KEY_D) || held.contains(GLFW.GLFW_KEY_RIGHT) || padTurn < 0 ? 1 : 0);
            double v = Math.max(0.02, st.speed()) * TestPen.BLOCKS_PER_SPEED;
            penState.update(dt, fwd, turn, held.contains(GLFW.GLFW_KEY_SPACE) || padJump || hop, st.speed(), st.jump(), rig.plan().frequency(v), stage == null ? TestPen.FLAT : stage::floor);
            hop = false;
            if (penState.moving || penState.airborne()) mood.wake();
            motion = new CreatureRig.Motion(penState.cycle, time, -0.35 * penState.turnRate, penState.moving ? 1 : 0,
                    1, penState.airborne() ? 1 : 0, 0, 0, 0, 0);
            if (dancing && (penState.moving || penState.airborne())) walkedOff = true;
            else if (dancing) motion = (dance = dance(dt, seed, true)).motion();
            mood.look(0, 0, dt);
            practise(dt);
        } else if (posing) {
            if (pose == EditorMood.Posed.DANCE) dance = dance(dt, seed, clip == null);
            motion = dance != null ? dance.motion() : new CreatureRig.Motion(pose == EditorMood.Posed.STRIDE ? 0.2 : 0, time, 0, pose == EditorMood.Posed.STRIDE ? 1 : 0);
            watchCursor(dt);
        } else {
            // New legs get tried out: a few steps on the spot even with Walk off.
            double stepping = walking ? 1 : mood.stepping();
            if (stepping > 0 && !still) walkPhase += rig.plan().frequency(1.5) * dt;
            motion = new CreatureRig.Motion(walkPhase, time, 0, stepping);
            watchCursor(dt);
        }
        Life life = dance != null ? motion.life() : posing ? EditorMood.posed(pose, seed) : mood.life(seed);
        motion = motion.withLife(life);
        // Spore's paint preview: a colour scheme under the mouse shows on the creature before it is clicked.
        Genome shown = dressed;
        if (paintSlot >= 0) for (HideChip chip : hideChips) if (chip.isMouseOver(renderMouseX, renderMouseY)) shown = GenomeEdits.withPaint(dressed, chip.paint());
        // So does a body under the mouse in the gallery.
        CreatureRig shownRig = rig;
        var body = shelf == null || pen || confirmLeave || drag != Drag.NONE ? null : shelf.body(renderMouseX, renderMouseY);
        trying = body != null && !java.util.Objects.equals(body.id(), dev.primordia.core.part.HomeBodies.body(draft));
        if (trying) {
            shown = dressed(dev.primordia.core.part.HomeBodies.wear(draft, body.id(), PartDataLoader.INSTANCE));
            if (tryRig == null || !shown.equals(tryRigFor)) tryRig = new CreatureRig(tryRigFor = shown, WeaponDrawing.PARTS);
            shownRig = tryRig;
        }
        if (stage == null) stage = forTestsSetting != null ? new EditorStage(forTestsSetting) : new EditorStage(target, swimEditor());
        var look = dev.primordia.neoforge.client.look.CreatureLooks.get(shown, shownRig);
        raised = look.lift();
        double up = raised + (stage.underWater() && shownRig.plan().legs().isEmpty() ? dev.primordia.core.diorama.Stage.afloat(animTime) : 0);
        CreatureRig.Pose pose = shownRig.pose(motion, CreatureRig.FLAT, up);
        BodyMesher.Built drawn = BodyMesher.built(shown, WeaponDrawing.PARTS, shownRig, pose, motion, mood.attack(), look.look(),
                new dev.primordia.core.look.FaceInput(mood.lookYaw(), mood.lookPitch(), seed, false, life.happy() > 0.3));
        // What the mouse takes hold of is where everything belongs; what is seen may still be on its way there.
        BodyMesher.Built seen = trying ? drawn : pops.drawn(drawn);
        List<OrientedBox> boxes = seen.boxes();
        look = washed(shown, look, drawn.boxes());

        // Between the panels, where they leave little else.
        boolean tight = width < 640 && !pen && paintSlot < 0 && !confirmLeave && cardH > 0;
        int cx = tight ? (EDGE + (wide ? 164 : 60) + width - EDGE - 150) / 2 : (prevX0 + prevX1) / 2, cy = (prevY0 + prevY1) / 2;
        double size = rig.viewSize();
        if (pen) size *= 2.2;
        float yaw = (float) (camera.yaw() + (clip == null ? 0 : dev.primordia.core.editor.Clip.turn(clip.size()))), pitch = (float) camera.pitch();
        Vec3 focus = camera.focus();
        float scale = (float) (Math.min(prevX1 - prevX0, prevY1 - prevY0) * 0.74 / size * camera.zoom());

        lastScale = scale;
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.translate(0, -bodyMiddle().y(), 0);
        ps.scale(-1, 1, 1);
        if (!pen) ps.translate(-focus.x(), -focus.y(), -focus.z());
        Matrix4f ground = new Matrix4f(ps.last().pose());
        List<OrientedBox> standing = boxes;
        double lift = dance == null ? 0 : dance.lift() * bodyMiddle().y() * 2, about = dance == null ? 0 : dance.turn();
        List<EditorStage.Guest> line = List.of();
        if (pen) {
            double heading = penState.heading + about;
            ps.translate(0, penState.y + lift * grown, 0);
            ps.mulPose(Axis.YP.rotation((float) heading));
            ps.scale((float) grown, (float) grown, (float) grown);
            standing = boxes.stream().map(b -> b.placed(grown, Vec3.ZERO).turned(heading, penState.y + lift * grown)).toList();
            if (dance != null && dancers > 1) {
                // To its left and right, clear of each other however long they are when they turn about.
                double apart = (Math.max(draft.spineLength(), 2 * draft.maxRadius()) + 0.6) * grown;
                Vec3 beside = new Vec3(Math.cos(penState.heading), 0, -Math.sin(penState.heading));
                List<EditorStage.Guest> more = new ArrayList<>();
                for (int side = -1; side <= 1; side += 2) {
                    Vec3 by = beside.scale(side * apart);
                    more.add(new EditorStage.Guest(standing.stream().map(b -> b.placed(1, by)).toList(), look, shown));
                }
                line = more;
            }
        } else if (dance != null) {
            ps.translate(0, lift, 0);
            ps.mulPose(Axis.YP.rotation((float) about));
            standing = boxes.stream().map(b -> b.turned(about, lift)).toList();
        } else if (!trying) { // what can be taken hold of is always the draft's
            view = new Matrix4f(ps.last().pose());
            lastAtlas = look.look() == null ? null : look.look().atlas();
            lastBoxes = drawn.boxes();
            lastDrawn = drawn;
            lastPose = pose;
            bodyBoxes = look.look() != null ? look.look().bodyBoxes() : pose.spine().size() - 1;
        }

        Lighting.setupForEntityInInventory();
        var buffers = g.bufferSource();
        PoseStack.Pose last = ps.last();
        if (silhouette) EditorStage.outline(g, width, height, new Matrix4f(last.pose()), boxes, look, SILHOUETTE_GROUND, SILHOUETTE_INK);
        else {
            if (forTestsScene != EditorStage.Scene.SLICE) stage.scene(forTestsScene);
            double unzoomed = pen ? size / 2.2 : size;
            stage.guests(line, 0);
            stage.draw(g, width, height, ground, scale, yaw, pitch, unzoomed, pen, penState.x, penState.z, daylight, standing, look, shown, animTime, pen ? dummy : null);
            // On the pen's floor the creature's own space has moved with it, and what falls or flies is in that.
            Matrix4f here = new Matrix4f(last.pose());
            for (var d : pops.dropped()) {
                CreatureRig dropRig = droppedRig(d.of());
                stage.parts(here, d.boxes(), dev.primordia.neoforge.client.look.CreatureLooks.get(d.of(), dropRig), d.of(), daylight);
            }
            stage.specks(here, scale, pops.specks());
        }
        if (!pen && !trying && !confirmLeave && paintSlot < 0 && !silhouette && !posing && savedAt == 0) highlightParts(seen, look, buffers, last);
        g.flush();
        if (drag == Drag.PART && moved && !silhouette && !trying) showTwin(seen, look, new Matrix4f(last.pose()));
        if (pen && stage != null) headOfDummy = stage.dummyHead() == null ? null : onScreen(ground, stage.dummyHead().sub(new Vec3(penState.x, 0, penState.z)));
        Lighting.setupFor3DItems();
        ps.popPose();
        // The scene is as deep as it is wide: what is drawn over it starts from a clean slate.
        com.mojang.blaze3d.systems.RenderSystem.clear(256, net.minecraft.client.Minecraft.ON_OSX);
        if (walkedOff) {
            walkedOff = false;
            minecraft.tell(() -> { if (dancing) toggleDance(); });
        }
    }

    private final EditorPops pops = new EditorPops();
    private double restX, restY;
    private CreatureRig dropRig;
    private Genome dropRigFor;

    /** The bones of the creature something fell off. */
    private CreatureRig droppedRig(Genome of) {
        if (dropRigFor != of) dropRig = new CreatureRig(dropRigFor = of, WeaponDrawing.PARTS);
        return dropRig;
    }

    // ---- paint that runs over the body ------------------------------------------------------------------------------

    /** What the creature wore in the last frame, and the paint on its way over it. */
    private Genome wore;
    private dev.primordia.core.look.Img woreSkin;
    private PaintWash wash;
    private long washFrom, paintedAt;

    /**
     * New paint, clicked or only pointed at, runs over the body from the side the mouse is on. While a colour is being dragged
     * about it changes at once instead, so that the eye can follow it.
     */
    private dev.primordia.neoforge.client.look.CreatureLooks.Entry washed(Genome shown, dev.primordia.neoforge.client.look.CreatureLooks.Entry look, List<OrientedBox> boxes) {
        if (look.look() == null || stage == null) return look;
        var skin = look.skin() == null ? look.look().atlas() : look.skin().atlas();
        long now = Util.getMillis();
        if (wore != null && wore != shown && !wore.paint().equals(shown.paint())) {
            boolean same = GenomeEdits.withPaint(wore, shown.paint()).parts().equals(shown.parts()) && wore.segments().equals(shown.segments())
                    && woreSkin != null && woreSkin.w() == skin.w() && woreSkin.h() == skin.h();
            if (same && now - paintedAt > 150 && view != null && !boxes.isEmpty()) {
                double[] m = mouseNow();
                Vec3 from = boxes.get(0).center();
                double near = Double.MAX_VALUE;
                for (OrientedBox b : boxes) {
                    double[] at = toScreen(b.center());
                    double d = Math.hypot(at[0] - m[0], at[1] - m[1]);
                    if (d < near) { near = d; from = b.center(); }
                }
                wash = new PaintWash(wash != null ? wash.still() : woreSkin, skin, boxes, from);
                washFrom = now;
            } else wash = null;
            paintedAt = now;
        } else if (wore != null && wore != shown && wash != null && !wore.equals(shown)) wash = null; // the body changed under it
        wore = shown;
        woreSkin = skin;
        double t = (now - washFrom) / 1000.0;
        if (wash != null && t >= PaintWash.SECONDS) wash = null;
        return wash == null ? look : stage.wearing(look, wash.at(t));
    }

    /** While one of a pair is dragged, the one on the far side shows through the body. */
    private void showTwin(BodyMesher.Built seen, dev.primordia.neoforge.client.look.CreatureLooks.Entry look, Matrix4f here) {
        if (stage == null || selected < 0 || selected >= draft.parts().size() || lastPose == null) return;
        var mounts = PartDrag.mounts(seen, selected);
        if (mounts.size() < 2) return;
        Vec3 viewer = camera.viewer();
        List<OrientedBox> twin = new ArrayList<>();
        var spine = new BodyMesher.Spine(lastPose.spine());
        for (var m : mounts) {
            Vec3 at = m.drawn(), out = at.sub(spine.pointAt(EditorGeometry.surfaceAt(at, lastPose.spine()).seg()));
            if (out.length() < 1e-3 || out.normalize().dot(viewer) >= -0.15) continue;
            for (int i = bodyBoxes; i < seen.boxes().size() && i < seen.owners().size(); i++)
                if (seen.owners().get(i) == selected && seen.boxes().get(i).center().x() * at.x() >= 0) twin.add(seen.boxes().get(i));
        }
        if (!twin.isEmpty()) stage.twin(here, twin, look, dressed());
    }

    // ---- the test pen's dummy ------------------------------------------------------------------------------------------

    private final PracticeDummy dummy = new PracticeDummy();
    private double[] headOfDummy;
    private long lastBite;

    /** A bite that reaches the dummy swings it. It goes down after as many as a zombie would. */
    private void practise(double dt) {
        double dx = dev.primordia.core.diorama.Diorama.DUMMY_X + 0.5, dz = dev.primordia.core.diorama.Diorama.DUMMY_Z + 0.5;
        boolean near = PracticeDummy.reached(penState.x, penState.z, penState.heading, draft.spineLength() / 2, dx, dz) && penState.y < 1.5;
        readNow();
        if (dummy.update(dt, mood.attack(), near, Math.atan2(dx - penState.x, dz - penState.z), now.reading().kills())) {
            lastBite = Util.getMillis();
            ui(net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_STRONG, 0.9f + 0.05f * dummy.taken());
        }
    }

    /** Over the dummy: how many bites it has taken, of how many a zombie would. */
    private void renderDummy(GuiGraphics g) {
        if (headOfDummy == null || dummy.taken() == 0 || Util.getMillis() - lastBite > 3000) return;
        String line = Tidepool.tr(dummy.isDown() ? "editor.pen.dummy_down" : "editor.pen.dummy", dummy.taken(), now.reading().kills());
        Tidepool.centred(g, font, line, (int) headOfDummy[0], (int) Math.max(48, headOfDummy[1] - 12), dummy.isDown() ? Hide.GOLD : Hide.CREAM, true);
    }

    // ---- a picture ---------------------------------------------------------------------------------------------------

    /** Posing for a picture: nothing but the creature, its country and one row of words. */
    private boolean posing;
    private EditorMood.Posed pose = EditorMood.Posed.STAND;
    /** The next frame is the picture, with nothing over it. */
    private boolean shoot;
    private long flashAt;
    /** The next picture goes on a postcard, not in the folder. */
    private boolean card;
    /** The pictures of the clip being made, or null while none is. */
    private List<int[]> clip;
    private int clipHeight;
    private static long cardAt = Long.MIN_VALUE / 2;

    /** The screen as it was just drawn, 0xRRGGBB. */
    private int[] screen() {
        try (var image = net.minecraft.client.Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            int[] out = image.getPixelsRGBA();
            for (int i = 0; i < out.length; i++) out[i] = (out[i] & 0xFF) << 16 | out[i] & 0xFF00 | out[i] >> 16 & 0xFF;
            return out;
        }
    }

    /** Sends the picture on the screen to be a postcard, if there is a paper for it. */
    private void sendCard() {
        long now = Util.getMillis();
        boolean free = minecraft.player.hasInfiniteMaterials();
        if (!free && minecraft.player.getInventory().countItem(net.minecraft.world.item.Items.PAPER) == 0) {
            note("editor.picture.card.paper");
            return;
        }
        if (now - cardAt < dev.primordia.core.editor.Postcard.WAIT * 50L) {
            note("editor.picture.card.wait");
            return;
        }
        cardAt = now;
        var target = minecraft.getMainRenderTarget();
        int[] square = dev.primordia.core.editor.Postcard.square(screen(), target.width, target.height);
        PacketDistributor.sendToServer(new dev.primordia.neoforge.network.PostcardPayload(
                dev.primordia.core.editor.Postcard.paint(square, dev.primordia.neoforge.goods.Postcards.palette()), draft.name()));
        note("editor.picture.card.made");
    }

    /** One more picture of the clip. After the last it is written, away from the game's own thread. */
    private void film() {
        var target = minecraft.getMainRenderTarget();
        int w = Math.min(dev.primordia.core.editor.Clip.WIDTH, target.width), h = dev.primordia.core.editor.Clip.height(w, target.width, target.height);
        if (clip.isEmpty()) clipHeight = h;
        clip.add(dev.primordia.core.editor.Clip.smaller(screen(), target.width, target.height, w, clipHeight)); // the window may be pulled about meanwhile
        if (clip.size() < dev.primordia.core.editor.Clip.FRAMES) return;
        List<int[]> all = clip;
        int high = clipHeight;
        clip = null;
        if (all.stream().anyMatch(p -> p.length != all.get(0).length)) {
            note("editor.picture.clip.failed");
            return;
        }
        int wide = all.get(0).length / high;
        var folder = minecraft.gameDirectory.toPath().resolve("screenshots");
        note("editor.picture.clip.writing");
        Util.ioPool().execute(() -> {
            String said = "editor.picture.clip.made";
            try {
                java.nio.file.Files.createDirectories(folder);
                var file = folder.resolve("creature_" + Util.getFilenameFormattedDateTime() + ".gif");
                try (var out = java.nio.file.Files.newOutputStream(file)) {
                    dev.primordia.core.editor.Clip.write(all, wide, high, out);
                }
            } catch (java.io.IOException | RuntimeException e) {
                com.mojang.logging.LogUtils.getLogger().warn("A clip could not be written", e);
                said = "editor.picture.clip.failed";
            }
            String key = said;
            minecraft.execute(() -> note(key));
        });
    }

    private void togglePosing() {
        posing = !posing;
        shoot = card = false;
        clip = null;
        danced = 0;
        if (posing) {
            silhouette = false;
            if (naming) doneNaming();
        }
        rebuildWidgets();
    }

    private void buildPosing() {
        List<Hide.Press> row = new ArrayList<>();
        row.add(word("editor.picture.pose." + pose.name().toLowerCase(Locale.ROOT), () -> {
            pose = EditorMood.Posed.values()[(pose.ordinal() + 1) % EditorMood.Posed.values().length];
            rebuildWidgets();
        }).tip(Tidepool.tr("editor.picture.pose.tip")));
        for (var d : dev.primordia.core.diorama.Daylight.values()) row.add(word(d.key(), () -> daylight = d).on(() -> daylight == d));
        row.add(word("editor.picture.done", this::togglePosing));
        int w = 0;
        for (var b : row) w += b.getWidth();
        var take = Hide.plaque(Tidepool.tr("editor.picture.take"), () -> shoot = true).wide(96).tall(18);
        var card = button("editor.picture.card", () -> { if (clip == null) shoot = this.card = true; }).tip(Tidepool.tr("editor.picture.card.tip"));
        var film = button("editor.picture.clip", () -> { if (clip == null) clip = new ArrayList<>(); }).tip(Tidepool.tr("editor.picture.clip.tip"));
        viewX = (width - w) / 2;
        int x = viewX, y = height - 24;
        for (var b : row) {
            addRenderableWidget(b.at(x, y));
            x += b.getWidth();
        }
        viewTo = x;
        addRenderableWidget(take.at((width - 96) / 2, y - 24));
        addRenderableWidget(film.at((width - 96) / 2 - 4 - film.getWidth(), y - 22));
        addRenderableWidget(card.at((width + 96) / 2 + 4, y - 22));
        setInitialFocus(take);
    }

    private int viewTo;

    private void renderPosing(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderPreview(g);
        if (clip != null) {
            g.flush();
            film();
            return; // nothing over it, not even a word
        }
        if (shoot) {
            shoot = false;
            g.flush();
            if (card) {
                card = false;
                flashAt = Util.getMillis();
                ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.6f);
                sendCard();
                return;
            }
            net.minecraft.client.Screenshot.grab(minecraft.gameDirectory, minecraft.getMainRenderTarget(), said -> {});
            flashAt = Util.getMillis();
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.6f);
            note("editor.picture.taken");
            return;
        }
        Hide.strip(g, viewX - 4, height - 25, viewTo - viewX + 8, 16);
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        long since = Util.getMillis() - flashAt;
        if (since < 260) g.fill(0, 0, width, height, (int) (170 * (1 - since / 260.0)) << 24 | 0xFFFFFF);
        if (note != null && Util.getMillis() < noteUntil) Tidepool.centred(g, font, note, width / 2, height - 62, Hide.GOLD, true);
    }

    /** The preview is showing a body from the gallery on the creature, not the draft. */
    private boolean trying;
    private CreatureRig tryRig;
    private Genome tryRigFor;

    /** Whether the preview shows the creature as a flat dark shape (O, or the button by "?"). */
    private static boolean silhouette;
    private static final int SILHOUETTE_GROUND = 0xFFD9DCCB, SILHOUETTE_INK = 0xFF15181C;
    /** Where the mouse was this frame, for previews drawn from the render pass. */
    private int renderMouseX, renderMouseY;

    private void toggleSilhouette() {
        silhouette = !silhouette;
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), silhouette ? 0.9f : 1.1f);
        rebuildWidgets();
    }

    /**
     * Lights up the selected part (gold) and the part under the mouse (white), so you can see what a drag will grab. Only
     * what a part's skin covers is lit, and of a pair only the one under the mouse.
     */
    private void highlightParts(BodyMesher.Built drawn, dev.primordia.neoforge.client.look.CreatureLooks.Entry look,
                                net.minecraft.client.renderer.MultiBufferSource buffers, PoseStack.Pose last) {
        int sel = vertebra >= 0 ? -1 : selected;
        int hov = drag == Drag.NONE ? hovered : -2;
        int against = mouseHeld || Util.getMillis() < againstUntil ? room.against() : NoClip.NOTHING;
        boolean point = tangledButton != null && (tangledButton.isHovered() || Util.getMillis() < tangledShownUntil);
        if (sel < 0 && hov < 0 && !point) return;
        List<OrientedBox> boxes = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        for (int i = bodyBoxes; i < drawn.boxes().size(); i++) {
            int owner = drawn.owners().get(i);
            if (owner < 0 || owner >= draft.parts().size()) continue;
            int colour = owner == against || point && tangled.contains(owner) ? AGAINST_GLOW : owner == sel ? SELECTED_GLOW
                    : owner == hov && PartDrag.copyOf(drawn, i, draft.parts().get(owner).instances()) == hoveredCopy ? HOVER_GLOW : 0;
            if (colour == 0) continue;
            // A hair bigger than the box, so the glow sits just over its surface.
            OrientedBox b = drawn.boxes().get(i);
            boxes.add(new OrientedBox(b.center(), b.ax(), b.ay(), b.az(), b.hx() + GLOW_GAP, b.hy() + GLOW_GAP, b.hz() + GLOW_GAP, OrientedBox.Paint.WHITE, b.skin()));
            colours.add(colour);
        }
        if (boxes.isEmpty()) return;
        VertexConsumer plain = buffers.getBuffer(RenderType.entityTranslucent(CreatureRenderer.SKIN));
        for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).skin() == null)
            CreatureRenderer.drawBox(plain, last, boxes.get(i), colours.get(i), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        VertexConsumer skinned = buffers.getBuffer(RenderType.entityTranslucent(glowMask.of(look)));
        for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).skin() != null)
            CreatureRenderer.drawSkinned(skinned, last, boxes.get(i), look.width(), look.height(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, colours.get(i));
    }

    private static final int SELECTED_GLOW = 0x60FFD040, HOVER_GLOW = 0x60FFFFFF, AGAINST_GLOW = 0x70FF6A3C;
    private static final double GLOW_GAP = 0.005;

    /** Back to the starting angle, zoom and centre (middle-click, or double-click empty space). */
    private void resetView() {
        camera.reset();
    }

    /** How far what it wears underneath holds the body up. */
    private double raised;

    /**
     * The middle of the body in rig space: where the view centres when focus is zero. It goes up with the body, so when a part
     * dragged underneath holds that higher, the ground sinks away and the part stays under the mouse.
     */
    private Vec3 bodyMiddle() {
        boolean floats = stage != null && stage.underWater() && rig.plan().legs().isEmpty();
        return new Vec3(0, rig.highest() / 2 + raised + (floats ? dev.primordia.core.diorama.Stage.AFLOAT : 0), 0);
    }

    /** F: centre and zoom in on the selected part or vertebra; F again goes back to the whole body. */
    private void frameSelected() {
        if (pen || lastPose == null || rig == null) return;
        Vec3 mid = null;
        if (vertebra >= 0 && vertebra < draft.segments().size()) {
            mid = new BodyMesher.Spine(lastPose.spine()).pointAt(draft.segments().get(vertebra).t());
        } else if (selected >= 0 && selected < draft.parts().size()) {
            List<OrientedBox> own = copyInFront(selected);
            for (OrientedBox b : own) mid = (mid == null ? Vec3.ZERO : mid).add(b.center().scale(1.0 / own.size()));
        }
        Vec3 target = mid == null ? Vec3.ZERO : mid.sub(bodyMiddle());
        if (mid == null || camera.framing(target)) camera.whole();
        else {
            camera.frame(target, 2);
            if (selected >= 0 && vertebra < 0) turnToSee(selected);
        }
    }

    /** Turns the view until a part that was put on or picked out of sight can be seen, whichever of a pair is nearer. */
    private void turnToSee(int part) {
        if (rig == null || pen || part < 0 || part >= draft.parts().size()) return;
        PartPlacement p = draft.parts().get(part);
        Vec3 viewer = camera.viewer(), best = null;
        double a = Math.toRadians(p.angleDeg()), up = Math.cos(a);
        PartDefinition def = defOf(p);
        // What is on top, underneath or on the face shows from the front as well as from anywhere.
        if (def == null || Math.abs(up) > 0.8 || def.slot().is(PartSlot.MOUTH) || def.slot().is(PartSlot.EYES)) return;
        for (int side = 1; side >= (p.mirror() ? -1 : 1); side -= 2) {
            Vec3 out = new Vec3(Math.sin(a) * side, 0, 0);
            if (best == null || out.dot(viewer) > best.dot(viewer)) best = out;
        }
        camera.show(best);
    }

    /** Esc while the mouse is down: put back what this press changed (a drag in the preview, a slider) and stop it. */
    private void cancelPress() {
        room.done();
        drag = Drag.NONE;
        carried = null;
        carriedWeapon = null;
        if (pressSnapshot != null && !pressSnapshot.equals(draft)) {
            draft = pressSnapshot;
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 0.7f);
        }
        pressSnapshot = null;
        setDragging(false);
        rebuildWidgets();
    }

    /** One undo step for a burst of small changes (scrolling, arrow keys): a new step after 0.7 s of quiet. */
    private void recordBurst(Genome before) {
        long now = Util.getMillis();
        if (now - lastScrollRecord > 700) history.record(before);
        lastScrollRecord = now;
    }

    // ---- input -------------------------------------------------------------------------------------------

    private boolean inPreview(double mx, double my) {
        return mx >= 0 && mx < width && my >= 0 && my < shelfY && !(cardH > 0 && over(mx, my, cardX, cardY, cardW, cardH))
                && !(!pen && paintSlot < 0 && (over(mx, my, EDGE, 42, playsW, playsH) || over(mx, my, gaugeX, gaugeY, gaugeW, GAUGE_H)));
    }

    // ---- direct manipulation ------------------------------------------------------------------------------

    /** Rig space to screen. */
    private double[] toScreen(Vec3 v) {
        return onScreen(view, v);
    }

    private static double[] onScreen(Matrix4f view, Vec3 v) {
        Vector3f o = view.transformPosition(new Vector3f((float) v.x(), (float) v.y(), (float) v.z()));
        return new double[]{o.x, o.y};
    }

    /** The mouse ray in rig space, pointing away from the viewer. */
    private Vec3[] ray(double mx, double my) {
        Matrix4f inv = new Matrix4f(view).invert();
        Vector3f near = inv.transformPosition(new Vector3f((float) mx, (float) my, 1000));
        Vector3f far = inv.transformPosition(new Vector3f((float) mx, (float) my, -1000));
        Vec3 o = new Vec3(near.x, near.y, near.z);
        return new Vec3[]{o, new Vec3(far.x, far.y, far.z).sub(o).normalize()};
    }

    private EditorGeometry.Hit pick(double mx, double my, boolean bodyOnly) {
        if (view == null || lastPose == null) return null;
        Vec3[] r = ray(mx, my);
        List<OrientedBox> boxes = bodyOnly ? lastBoxes.subList(0, Math.min(bodyBoxes, lastBoxes.size())) : lastBoxes;
        return bodyOnly ? EditorGeometry.raycast(r[0], r[1], boxes) : EditorGeometry.raycastSeen(r[0], r[1], boxes, lastAtlas);
    }

    /** -2 nothing, -1 the body, otherwise a part index. */
    private int ownerAt(double mx, double my) {
        return ownerOf(boxAt(mx, my));
    }

    private int ownerOf(int box) {
        if (box < 0 || lastDrawn == null || box >= lastDrawn.owners().size()) return -2;
        int owner = lastDrawn.owners().get(box);
        return owner < draft.parts().size() ? owner : -1; // the last frame can still show a part just removed
    }

    /** How near a part, in pixels, the empty space beside it still takes it: feelers and claws are thin. */
    private static final int REACH = 2, FINGER_REACH = 4;

    /** The drawn box under the mouse, or one of a part just beside it, or -1. */
    private int boxAt(double mx, double my) {
        EditorGeometry.Hit hit = pick(mx, my, false);
        if (hit != null) return hit.box();
        int reach = Touch.on() ? FINGER_REACH : REACH;
        for (int k = 0; k < 8; k++) {
            double a = Math.PI * k / 4;
            hit = pick(mx + reach * Math.cos(a), my + reach * Math.sin(a), false);
            if (hit != null && ownerOf(hit.box()) >= 0) return hit.box();
        }
        return -1;
    }

    /** Where the mouse is, not rounded to a whole pixel of the screen's scale: the same spot a click reports. */
    private double[] mouseNow() {
        if (minecraft == null) return new double[]{renderMouseX, renderMouseY};
        return new double[]{minecraft.mouseHandler.xpos() * width / Math.max(1, minecraft.getWindow().getScreenWidth()),
                minecraft.mouseHandler.ypos() * height / Math.max(1, minecraft.getWindow().getScreenHeight())};
    }

    private PartDefinition defOf(PartPlacement p) {
        return PartDataLoader.INSTANCE.get(p.partId()).orElse(null);
    }

    /** The boxes of one copy of a part as last drawn: the nearer to the viewer when it is a pair. */
    private List<OrientedBox> copyInFront(int part) {
        List<OrientedBox> one = new ArrayList<>(), two = new ArrayList<>();
        if (lastDrawn == null || part >= draft.parts().size()) return one;
        int copies = draft.parts().get(part).instances();
        for (int i = 0; i < lastDrawn.boxes().size(); i++) if (lastDrawn.owners().get(i) == part)
            (PartDrag.copyOf(lastDrawn, i, copies) == 0 ? one : two).add(lastDrawn.boxes().get(i));
        return two.isEmpty() || !one.isEmpty() && depth(one) >= depth(two) ? one : two;
    }

    /** How near the viewer boxes are, on average. */
    private double depth(List<OrientedBox> boxes) {
        double z = 0;
        for (OrientedBox b : boxes) z += view.transformPosition(new Vector3f((float) b.center().x(), (float) b.center().y(), (float) b.center().z())).z / boxes.size();
        return z;
    }

    /** Screen positions the selected part's resize handle measures from and sits at, or null. */
    private double[][] partHandle() {
        if (selected < 0 || selected >= draft.parts().size() || lastPose == null || view == null || weaponCard()) return null;
        int leg = selectedLeg();
        if (leg >= 0) return new double[][]{toScreen(lastPose.legs().get(leg).hip()), toScreen(lastPose.legs().get(leg).foot())};
        List<OrientedBox> own = copyInFront(selected);
        if (own.isEmpty()) return null;
        if (limbSelected()) {
            // An arm's handle is on the box furthest from its first one, the upper arm.
            Vec3 from = own.get(0).center(), tip = from;
            for (OrientedBox b : own) if (b.center().distanceTo(from) > tip.distanceTo(from)) tip = b.center();
            return new double[][]{toScreen(from), toScreen(tip)};
        }
        // Any other part's is at the upper right corner of what it covers on screen.
        double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE;
        for (OrientedBox b : own) {
            for (int c = 0; c < 8; c++) {
                double[] at = toScreen(b.center().add(b.ax().scale((c & 1) == 0 ? b.hx() : -b.hx())).add(b.ay().scale((c & 2) == 0 ? b.hy() : -b.hy()))
                        .add(b.az().scale((c & 4) == 0 ? b.hz() : -b.hz())));
                x0 = Math.min(x0, at[0]);
                x1 = Math.max(x1, at[0]);
                y0 = Math.min(y0, at[1]);
                y1 = Math.max(y1, at[1]);
            }
        }
        return new double[][]{{(x0 + x1) / 2, (y0 + y1) / 2}, {x1 + 4, y0 - 4}};
    }

    /** Whether the creature wears a sculpted body, which gives its eyes and mouth their places and sizes. */
    private boolean sculpted() {
        for (PartPlacement p : draft.parts()) if (dev.primordia.core.look.BodyKit.is(p.partId())) return true;
        return false;
    }

    /** A part ready to be moved or sized by hand (see {@link PartDrag#inHand}). */
    private PartPlacement inHand(PartPlacement p) {
        PartDefinition def = defOf(p);
        return def == null ? p : PartDrag.inHand(p, def.slot(), sculpted());
    }

    /** Screen positions of the tail and head spine handles, just past each end of the body. */
    private double[][] spineHandles() {
        if (lastPose == null || view == null) return null;
        List<Vec3> sp = lastPose.spine();
        Vec3 tail = sp.get(0), head = sp.get(sp.size() - 1);
        Vec3 tDir = tail.sub(sp.get(1)).normalize(), hDir = head.sub(sp.get(sp.size() - 2)).normalize();
        return new double[][]{toScreen(tail.add(tDir.scale(rig.radiusAt(0) + 0.08))), toScreen(head.add(hDir.scale(headReach(head, hDir) + 0.2)))};
    }

    /** How far the drawn head and mouth reach past the end of the spine, so its handle stands clear of the face. */
    private double headReach(Vec3 end, Vec3 forward) {
        double far = rig.radiusAt(1);
        if (lastDrawn == null || lastDrawn.mesh() == null) return far;
        for (int i = 0; i < lastDrawn.boxes().size(); i++) {
            int owner = lastDrawn.owners().get(i);
            boolean head = i >= lastDrawn.mesh().headFrom() && i < lastDrawn.mesh().headTo();
            PartDefinition def = owner < 0 || owner >= draft.parts().size() ? null : defOf(draft.parts().get(owner));
            if (!head && (def == null || !def.slot().is(PartSlot.MOUTH))) continue;
            OrientedBox b = lastDrawn.boxes().get(i);
            double half = Math.abs(b.ax().dot(forward)) * b.hx() + Math.abs(b.ay().dot(forward)) * b.hy() + Math.abs(b.az().dot(forward)) * b.hz();
            far = Math.max(far, b.center().sub(end).dot(forward) + half);
        }
        return far;
    }

    /** Screen positions of the vertebra handles: just above the back at each spine control point. */
    private double[][] vertebraHandles() {
        if (lastPose == null || view == null) return null;
        BodyMesher.Spine sp = new BodyMesher.Spine(lastPose.spine());
        List<SpineSegment> segs = draft.segments();
        double[][] out = new double[segs.size()][];
        for (int i = 0; i < segs.size(); i++) {
            double t = segs.get(i).t();
            out[i] = toScreen(sp.pointAt(t).add(Vec3.UP.scale(rig.radiusAt(t) * 1.15 + 0.06)));
        }
        return out;
    }

    private int vertebraAt(double mx, double my) {
        double[][] vh = vertebraHandles();
        if (vh == null) return -1;
        for (int i = 0; i < vh.length; i++) if (onSpine(vh[i], mx, my)) return i;
        return -1;
    }

    /** Index in the pose's legs of the selected placement's first leg, or -1 if it isn't a leg. */
    private int selectedLeg() {
        if (selected < 0 || selected >= draft.parts().size() || lastPose == null) return -1;
        int idx = 0;
        for (int i = 0; i < draft.parts().size(); i++) {
            PartPlacement p = draft.parts().get(i);
            PartDefinition def = defOf(p);
            if (def == null || !def.slot().is(PartSlot.LEG)) continue;
            if (i == selected) {
                for (int k = 0; k < lastPose.legs().size(); k++) if (lastPose.legs().get(k).leg().index() == idx) return k;
                return -1;
            }
            idx += p.instances();
        }
        return -1;
    }

    /** Screen position of the selected leg's knee handle, or null. */
    private double[] kneeHandle() {
        int li = selectedLeg();
        return li < 0 || view == null ? null : toScreen(lastPose.legs().get(li).knee());
    }

    private boolean limbSelected() {
        if (selected < 0 || selected >= draft.parts().size()) return false;
        PartDefinition def = defOf(current());
        return def != null && (def.slot().is(PartSlot.LEG) || def.slot().is(PartSlot.ARM));
    }

    private static boolean near(double[] p, double mx, double my) {
        return near(p, mx, my, Touch.on() ? 9 : 5);
    }

    /** Whether it is on the handle itself, which goes before what lies under it. */
    private static boolean onTop(double[] p, double mx, double my) {
        return near(p, mx, my, Touch.on() ? 5 : 3);
    }

    private static boolean near(double[] p, double mx, double my, double reach) {
        return p != null && Math.abs(p[0] - mx) <= reach && Math.abs(p[1] - my) <= reach;
    }

    /** Whether the mouse is on a handle of the spine: anywhere near it, but over a part only on the handle itself, so the part can be taken. */
    private boolean onSpine(double[] p, double mx, double my) {
        return near(p, mx, my) && (onTop(p, mx, my) || ownerAt(mx, my) < 0);
    }

    /** Whether the mouse is on a handle of the selected part: anywhere near it, but over another part only on the handle itself. */
    private boolean onOwn(double[] p, double mx, double my) {
        if (!near(p, mx, my)) return false;
        if (onTop(p, mx, my)) return true;
        int owner = ownerAt(mx, my);
        return owner < 0 || owner == selected;
    }

    /** Whether there is a part or a handle under the mouse: the body holds still for it to be taken. */
    private boolean aiming() {
        double mx = mouseNow()[0], my = mouseNow()[1];
        if (pen || view == null || lastPose == null || !inPreview(mx, my)) return false;
        double[][] ph = vertebra >= 0 ? null : partHandle();
        return hovered >= 0 || ph != null && onOwn(ph[1], mx, my) || vertebra < 0 && onOwn(kneeHandle(), mx, my) || vertebraAt(mx, my) >= 0;
    }

    private void renderHandles(GuiGraphics g, int mouseX, int mouseY) {
        if (note != null && Util.getMillis() < noteUntil) {
            int alpha = (int) Math.max(16, Math.min(255, (noteUntil - Util.getMillis()) * 255 / 600));
            g.drawCenteredString(font, note, width / 2, shelfY - 58, alpha << 24 | 0xFFE0A0);
        }
        if (view == null || trying) return;
        double mx = mouseNow()[0], my = mouseNow()[1];
        double[][] sh = spineHandles();
        if (sh != null) for (double[] h : sh) square(g, h, onSpine(h, mx, my) ? 0xFFFFFFFF : 0xFF60C0E0);
        double[][] vh = vertebraHandles();
        if (vh != null) for (int i = 0; i < vh.length; i++)
            dot(g, vh[i], i == vertebra || onSpine(vh[i], mx, my) ? 0xFFFFFFFF : 0xFF70D870);
        double[][] ph = vertebra >= 0 ? null : partHandle();
        if (ph != null) {
            square(g, ph[1], onOwn(ph[1], mx, my) ? 0xFFFFFFFF : 0xFFFFD040);
        }
        double[] kh = vertebra >= 0 ? null : kneeHandle();
        if (kh != null) dot(g, kh, onOwn(kh, mx, my) ? 0xFFFFFFFF : 0xFFE080F0);
        if (drag == Drag.PART && snap != null && snap.snapped() && selected >= 0) renderSnapGuides(g);
        if (drag == Drag.PART && snap != null && snap.snapped()) {
            String label = snapLabel(snap.along() != null ? snap.along() : snap.around());
            g.drawString(font, label, mouseX + 8, mouseY - 4, 0xFF9FE8FF, true);
        }
        if ((drag == Drag.PART || drag == Drag.HANDLE || drag == Drag.KNEE || Util.getMillis() < againstUntil) && room.against() != NoClip.NOTHING) g.drawString(font, againstLabel(room.against()), mouseX + 8, mouseY - 4, 0xFFFFB08A, true);
        if (!inPreview(mouseX, mouseY)) hovered = -2;
        if (inPreview(mouseX, mouseY) && drag == Drag.NONE) {
            int box = boxAt(mx, my);
            hovered = ownerOf(box);
            hoveredCopy = hovered < 0 ? 0 : PartDrag.copyOf(lastDrawn, box, draft.parts().get(hovered).instances());
            // Only parts are named: the body is what they sit on, not one of them.
            Weapon on = weaponAt(hovered);
            String label = on != null ? WeaponDrawing.title(on) : hovered >= 0 ? prettyName(draft.parts().get(hovered).partId()) : null;
            if (sh != null && (onSpine(sh[0], mx, my) || onSpine(sh[1], mx, my))) label = Tidepool.tr("editor.hover.stretch");
            int vi = vertebraAt(mx, my);
            if (vi >= 0) label = Tidepool.tr(vi == 0 || vi == vh.length - 1 ? "editor.hover.vertebra_end" : "editor.hover.vertebra");
            if (ph != null && onOwn(ph[1], mx, my)) label = Tidepool.tr(limbSelected() ? "editor.hover.lengthen" : "editor.hover.resize");
            if (kh != null && onOwn(kh, mx, my)) label = Tidepool.tr("editor.hover.knee");
            if (label != null) g.drawString(font, label, mouseX + 8, mouseY - 4, 0xFFFFE0A0, true);
        }
    }

    /** What the part under the mouse has come up against. */
    private String againstLabel(int against) {
        return against == NoClip.BODY ? Tidepool.tr("editor.clear.against_body") : against == NoClip.TWIN || against >= draft.parts().size() ? Tidepool.tr("editor.clear.against_twin")
                : Tidepool.tr("editor.clear.against", prettyName(draft.parts().get(against).partId()));
    }

    private String snapLabel(dev.primordia.core.genome.EditorSnap.Guide guide) {
        String other = guide.other() >= 0 && guide.other() < draft.parts().size() ? prettyName(draft.parts().get(guide.other()).partId()) : "";
        return switch (guide.kind()) {
            case LEVEL -> Tidepool.tr("editor.snap.level", other);
            case EVEN -> Tidepool.tr("editor.snap.even");
            case MIDDLE -> Tidepool.tr("editor.snap.middle");
            case SAME_ANGLE -> Tidepool.tr("editor.snap.same_angle", other);
            case ANGLE_STEP -> Tidepool.tr("editor.snap.angle_step");
        };
    }

    /** The guide a dragged part has clicked onto: a ring round the body for a place along it, a line along it for an angle. */
    private void renderSnapGuides(GuiGraphics g) {
        BodyMesher.Spine sp = new BodyMesher.Spine(lastPose.spine());
        PartPlacement p = current();
        if (snap.along() != null) {
            double t = snap.along().value();
            Vec3 at = sp.pointAt(t), fwd = sp.tangentAt(t), up = fwd.upAcross(), right = up.cross(fwd).normalize();
            double r = rig.radiusAt(t) * 1.25 + 0.03;
            for (int k = 0; k < 40; k++) {
                double a = Math.PI * 2 * k / 40;
                pixel(g, toScreen(at.add(up.scale(Math.cos(a) * r)).add(right.scale(Math.sin(a) * r))), 0xFF9FE8FF);
            }
        }
        if (snap.around() != null) {
            double a = Math.toRadians(snap.around().value());
            for (int side = 0; side < (p.mirror() ? 2 : 1); side++) {
                for (int k = -8; k <= 8; k++) {
                    double t = Math.max(0, Math.min(1, p.seg() + k * 0.02));
                    Vec3 fwd = sp.tangentAt(t), up = fwd.upAcross(), right = up.cross(fwd).normalize();
                    double r = rig.radiusAt(t) * 1.25 + 0.03;
                    pixel(g, toScreen(sp.pointAt(t).add(up.scale(Math.cos(a) * r)).add(right.scale((side == 0 ? 1 : -1) * Math.sin(a) * r))), 0xFFFFE0A0);
                }
            }
        }
    }

    private static void pixel(GuiGraphics g, double[] p, int colour) {
        int x = (int) Math.round(p[0]), y = (int) Math.round(p[1]);
        g.fill(x - 1, y - 1, x + 2, y + 2, 0xA0000000);
        g.fill(x, y, x + 1, y + 1, colour);
    }

    /** A small round-ish handle (a plus of two bars), told apart from the square ones. */
    private static void dot(GuiGraphics g, double[] p, int colour) {
        int x = (int) Math.round(p[0]), y = (int) Math.round(p[1]);
        g.fill(x - 3, y - 2, x + 4, y + 3, 0xFF000000);
        g.fill(x - 2, y - 3, x + 3, y + 4, 0xFF000000);
        g.fill(x - 2, y - 1, x + 3, y + 2, colour);
        g.fill(x - 1, y - 2, x + 2, y + 3, colour);
    }

    private static void square(GuiGraphics g, double[] p, int colour) {
        int x = (int) Math.round(p[0]), y = (int) Math.round(p[1]);
        g.fill(x - 3, y - 3, x + 4, y + 4, 0xFF000000);
        g.fill(x - 2, y - 2, x + 3, y + 3, colour);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        boolean was = naming, used = clicked(mx, my, button);
        // The click goes on to focus the name plate it hit, which is gone by then: the box that took its place gets it instead.
        if (naming && !was && nameBox != null) setFocused(nameBox);
        return used;
    }

    private boolean clicked(double mx, double my, int button) {
        if (savedAt > 0) return true;
        camera.stop();
        if (confirmLeave) return super.mouseClicked(mx, my, button);
        if (posing) {
            if (super.mouseClicked(mx, my, button)) return true;
            if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) camera.reset();
            else drag = Drag.ORBIT;
            return true;
        }
        if (naming && !getChildAt(mx, my).filter(c -> c == getFocused()).isPresent()) doneNaming();
        if (paintSlot >= 0) {
            // While picking paint, the preview still turns so you can see the colours all round.
            if (super.mouseClicked(mx, my, button)) return true;
            if (!inPreview(mx, my)) return false;
            drag = Drag.ORBIT;
            return true;
        }
        mouseHeld = true;
        snap = null;
        room.done();
        pressSnapshot = draft;
        if (super.mouseClicked(mx, my, button)) return true;
        if (!inPreview(mx, my)) return false;
        pressX = mx;
        pressY = my;
        moved = false;
        dragStart = draft;
        if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            resetView();
            return true;
        }
        if (pen || button != 0) {
            drag = pen && button == 0 && Touch.on() ? Drag.WALK : Drag.ORBIT;
            return true;
        }
        double[][] sh = spineHandles();
        double[][] ph = vertebra >= 0 ? null : partHandle();
        double[] kh = vertebra >= 0 ? null : kneeHandle();
        int vi = vertebraAt(mx, my);
        long now = Util.getMillis();
        boolean doubleClick = now - lastClick < 350 && Math.hypot(mx - lastClickX, my - lastClickY) < (Touch.on() ? 12 : 4);
        lastClick = now;
        lastClickX = mx;
        lastClickY = my;
        if (kh != null && onOwn(kh, mx, my)) {
            drag = Drag.KNEE;
            CreatureRig.LegPose leg = lastPose.legs().get(selectedLeg());
            double[] mid = toScreen(leg.hip().add(leg.foot()).scale(0.5));
            double dx = kh[0] - mid[0], dy = kh[1] - mid[1], len = Math.hypot(dx, dy);
            dragAxis = len < 1e-3 ? new double[]{1, 0} : new double[]{dx / len, dy / len};
        } else if (ph != null && onOwn(ph[1], mx, my)) {
            drag = Drag.HANDLE;
            handleFrom = ph[0];
            handleStartDist = Math.max(4, Math.hypot(ph[1][0] - ph[0][0], ph[1][1] - ph[0][1]));
        } else if (vi >= 0) {
            if (vi != vertebra) { vertebra = vi; rebuildWidgets(); }
            drag = Drag.VERTEBRA;
            dragAxis = spineScreenAxes(draft.segments().get(vi).t());
        } else if (sh != null && onSpine(sh[1], mx, my)) {
            drag = Drag.SPINE_HEAD;
            handleFrom = sh[0];
            handleStartDist = Math.max(4, Math.hypot(sh[1][0] - sh[0][0], sh[1][1] - sh[0][1]));
        } else if (sh != null && onSpine(sh[0], mx, my)) {
            drag = Drag.SPINE_TAIL;
            handleFrom = sh[1];
            handleStartDist = Math.max(4, Math.hypot(sh[1][0] - sh[0][0], sh[1][1] - sh[0][1]));
        } else {
            int owner = ownerAt(mx, my);
            if (owner == -1 && doubleClick) {
                // Double-click the body: a new vertebra there.
                EditorGeometry.Hit hit = pick(mx, my, true);
                if (hit != null) {
                    double t = EditorGeometry.surfaceAt(hit.point(), lastPose.spine()).seg();
                    Genome g = GenomeEdits.addVertebra(draft, t);
                    if (g != draft) {
                        draft = g;
                        vertebra = indexOfVertebra(Math.max(GenomeEdits.MIN_GAP, Math.min(1 - GenomeEdits.MIN_GAP, t)));
                        rebuildWidgets();
                    }
                }
                drag = Drag.ORBIT;
            } else if (owner >= 0) {
                if (owner != selected || vertebra >= 0) { selected = owner; vertebra = -1; rebuildWidgets(); }
                // With another limb that could carry it, it is the weapon that is taken hold of; else the limb under it.
                Weapon on = weaponCard() ? weaponAt(selected) : null;
                drag = on != null && places(on.family()).size() > 1 ? Drag.WEAPON : Drag.PART;
                takeHold(mx, my);
            } else {
                // Double-click empty water: the view goes back to how it started.
                if (doubleClick && owner == -2) resetView();
                // A click on the body (without turning the view) opens the body in the inspector.
                pressedBody = owner == -1;
                drag = Drag.ORBIT;
            }
        }
        return true;
    }

    /**
     * Notes how far from its own place the selected part was taken hold of, so a long part pulled by its tip doesn't jump
     * to put its root under the mouse. A part that can't move says so.
     */
    private void takeHold(double mx, double my) {
        grabX = grabY = 0;
        double near = Double.MAX_VALUE;
        for (var m : PartDrag.mounts(lastDrawn, selected)) {
            double[] at = toScreen(m.drawn());
            double d = Math.hypot(at[0] - mx, at[1] - my);
            if (d >= near) continue;
            near = d;
            grabX = at[0] - mx;
            grabY = at[1] - my;
        }
        if (PartDrag.hold(lastDrawn, selected) == dev.primordia.core.look.CreatureLook.Hold.FIXED) note("editor.fixed_tail");
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (drag == Drag.NONE) return super.mouseDragged(mx, my, button, dx, dy);
        if (Math.hypot(mx - pressX, my - pressY) > 2) moved = true;
        switch (drag) {
            case ORBIT -> {
                camera.turn(dx * 1.5, dy);
            }
            // In the test pen a finger is the stick: it walks and turns the way it was slid from where it came down.
            case WALK -> padWalk(my < pressY - STICK ? 1 : my > pressY + STICK ? -1 : 0, mx < pressX - STICK ? 1 : mx > pressX + STICK ? -1 : 0, false);
            case WEAPON -> {
                if (moved && weaponAt(selected) != null) carryWeapon(weaponAt(selected), mx, my);
            }
            case PART -> {
                if (!moved || selected < 0) break;
                PartPlacement p = current();
                PartDefinition def = defOf(p);
                if (def == null || lastDrawn == null || lastPose == null) break;
                // A part that was on one side when the drag began (placed with Alt, or half of a split pair) stays
                // single; the Mirror box pairs it again.
                PartPlacement began = selected < dragStart.parts().size() ? dragStart.parts().get(selected) : p;
                boolean oneSide = hasAltDown() || !began.mirror() && began.angleDeg() != 0 && began.angleDeg() != 180
                        && !def.slot().is(PartSlot.MOUTH);
                if (keepsClear(selected)) {
                    dragClear(mx, my, def, oneSide);
                    break;
                }
                Vec3[] ray = ray(mx + grabX, my + grabY);
                PartPlacement placed = PartDrag.to(lastDrawn, bodyBoxes, lastPose.spine(), selected, p, def.slot(), sculpted(), ray[0], ray[1], oneSide);
                // The guides are for places along and around the body; what a head or shoulder holds has none.
                if (PartDrag.hold(lastDrawn, selected) == dev.primordia.core.look.CreatureLook.Hold.SURFACE) placed = snapped(placed, def);
                draft = GenomeEdits.setPart(draft, selected, placed);
            }
            case HANDLE -> {
                if (handleFrom == null || selected < 0) break;
                double k = Math.hypot(mx - handleFrom[0], my - handleFrom[1]) / handleStartDist;
                PartPlacement start = dragStart.parts().get(selected);
                // Limbs lengthen (the gait follows); other parts grow.
                if (limbSelected()) updateShape(current().shape().withLength(start.shape().length() * k));
                else updateSelected(GenomeEdits.withScale(inHand(current()), inHand(start).scale() * k));
            }
            case VERTEBRA -> {
                if (vertebra < 0 || dragAxis == null) break;
                SpineSegment start = dragStart.segments().get(Math.min(vertebra, dragStart.segments().size() - 1));
                double ddx = mx - pressX, ddy = my - pressY;
                // Along the spine on screen slides it; across (toward the back) bends the body there.
                double along = ddx * dragAxis[0] + ddy * dragAxis[1];
                double up = ddx * dragAxis[2] + ddy * dragAxis[3];
                Genome g = GenomeEdits.bendVertebra(dragStart, vertebra, start.pitchDeg() + up * 2.0);
                if (dragAxis[4] > 1e-3) g = GenomeEdits.moveVertebra(g, vertebra, start.t() + along / dragAxis[4]);
                draft = g;
            }
            case KNEE -> {
                if (dragAxis == null || selected < 0) break;
                PartShape start = dragStart.parts().get(selected).shape();
                double out = (mx - pressX) * dragAxis[0] + (my - pressY) * dragAxis[1];
                double sign = start.bend() < 0 ? -1 : 1;
                updateShape(current().shape().withBend(start.bend() + sign * out / 30));
            }
            case SPINE_HEAD, SPINE_TAIL -> {
                // Measured from where the other end was when it was taken hold of: a longer body may lie higher and is drawn smaller.
                if (handleFrom == null) break;
                double dist = Math.hypot(mx - handleFrom[0], my - handleFrom[1]);
                draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.stretch(dragStart, dist / handleStartDist));
            }
            default -> {}
        }
        return true;
    }

    /**
     * Screen directions at spine position t: {along-x, along-y, up-x, up-y, pixels per whole spine}. "Up" is the
     * screen direction of the body's up, made perpendicular to the spine on screen.
     */
    private double[] spineScreenAxes(double t) {
        BodyMesher.Spine sp = new BodyMesher.Spine(lastPose.spine());
        double[] tail = toScreen(sp.pointAt(0)), head = toScreen(sp.pointAt(1));
        double ax = head[0] - tail[0], ay = head[1] - tail[1], len = Math.hypot(ax, ay);
        if (len < 1e-3) { ax = 1; ay = 0; } else { ax /= len; ay /= len; }
        double[] a = toScreen(sp.pointAt(t)), b = toScreen(sp.pointAt(t).add(Vec3.UP));
        double ux = b[0] - a[0], uy = b[1] - a[1];
        double d = ux * ax + uy * ay;
        ux -= d * ax;
        uy -= d * ay;
        double ul = Math.hypot(ux, uy);
        if (ul < 1e-3) { ux = -ay; uy = ax; } else { ux /= ul; uy /= ul; }
        return new double[]{ax, ay, ux, uy, len};
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        mouseHeld = false;
        snap = null;
        waits = false;
        if (drag == Drag.PART && room.homeless() && selected >= 0) makeRoom(selected, false); // let go before it had a place
        room.done();
        if (cueOnRelease != null) {
            mood.react(cueOnRelease);
            cueOnRelease = null;
        }
        if (pressedBody && drag == Drag.ORBIT && !moved && !confirmLeave && paintSlot < 0) {
            pressedBody = false;
            if (selected >= 0 || vertebra >= 0) {
                selectBody();
                drag = Drag.NONE;
                pressSnapshot = null;
                rebuildWidgets();
                return true;
            }
        }
        pressedBody = false;
        if (confirmLeave || posing || paintSlot >= 0) {
            drag = Drag.NONE;
            return super.mouseReleased(mx, my, button);
        }
        Drag was = drag;
        drag = Drag.NONE;
        if (was == Drag.WALK) {
            padWalk(0, 0, false);
            hop = !moved; // a tap jumps
        }
        if (was == Drag.WEAPON) dropWeapon();
        boolean r = super.mouseReleased(mx, my, button);
        if (pressSnapshot != null && !pressSnapshot.equals(draft)) {
            history.record(pressSnapshot);
            pressSnapshot = null;
            rebuildWidgets();
        } else if (was != Drag.NONE && was != Drag.ORBIT) {
            rebuildWidgets();
        }
        return r || was != Drag.NONE;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (confirmLeave || savedAt > 0) return true;
        if (posing) {
            camera.zoomBy(sy > 0 ? 1.1 : 1 / 1.1);
            return true;
        }
        if (paintSlot >= 0) {
            if (inPreview(mx, my)) camera.zoomBy(sy > 0 ? 1.1 : 1 / 1.1);
            return true;
        }
        if (!inPreview(mx, my)) {
            // Over a slider the wheel nudges it: one undo step per burst.
            Genome before = draft;
            boolean used = super.mouseScrolled(mx, my, sx, sy);
            if (!before.equals(draft)) recordBurst(before);
            return used;
        }
        if (pen || hasShiftDown()) {
            camera.zoomBy(sy > 0 ? 1.1 : 1 / 1.1);
            return true;
        }
        Genome before = draft;
        int owner = ownerAt(mx, my);
        double k = sy > 0 ? 1.06 : 1 / 1.06;
        if (owner >= 0) {
            selected = owner;
            PartPlacement p = inHand(draft.parts().get(owner));
            updateSelected(GenomeEdits.withScale(p, p.scale() * k));
        } else if (owner == -1) {
            EditorGeometry.Hit hit = pick(mx, my, true);
            if (hit != null) draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.scaleRadiusAt(draft, EditorGeometry.surfaceAt(hit.point(), lastPose.spine()).seg(), k));
        } else {
            camera.zoomBy(sy > 0 ? 1.1 : 1 / 1.1);
            return true;
        }
        if (!before.equals(draft)) {
            long now = Util.getMillis();
            recordBurst(before);
            // A tick per step, higher when growing; at most one every 60 ms so a fast wheel doesn't buzz.
            if (now - lastScaleTick > 60) { ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), sy > 0 ? 1.2f : 0.85f); lastScaleTick = now; }
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        camera.stir();
        if (savedAt > 0) {
            if (key == GLFW.GLFW_KEY_ESCAPE) leave();
            return true;
        }
        if (posing) {
            if (key == GLFW.GLFW_KEY_P || key == GLFW.GLFW_KEY_ESCAPE) { togglePosing(); return true; }
            return super.keyPressed(key, scan, mods);
        }
        if (confirmLeave) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { stayEditing(); return true; }
            return super.keyPressed(key, scan, mods);
        }
        if (naming && (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            doneNaming();
            return true;
        }
        if (naming) { // every other key is for the name
            super.keyPressed(key, scan, mods);
            return true;
        }
        if (paintSlot >= 0) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { closePaint(); return true; }
            return super.keyPressed(key, scan, mods);
        }
        if (pen) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { togglePen(); return true; }
            if (!held.contains(key) || key != GLFW.GLFW_KEY_V && key != GLFW.GLFW_KEY_Y) penMove(key); // those two turn something on and off: once a press
            held.add(key);
            return true;
        }
        if (hasControlDown() && !(getFocused() instanceof EditBox)) {
            if (key == GLFW.GLFW_KEY_Z) { if (hasShiftDown()) redo(); else undo(); return true; }
            if (key == GLFW.GLFW_KEY_Y) { redo(); return true; }
            if (key == GLFW.GLFW_KEY_D) { duplicateSelected(); return true; }
            if (key == GLFW.GLFW_KEY_C) { copyDesign(); return true; }
            if (key == GLFW.GLFW_KEY_V) { pasteDesign(); return true; }
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && mouseHeld) {
            cancelPress();
            return true;
        }
        if (key == GLFW.GLFW_KEY_O && !(getFocused() instanceof EditBox) && !pen) {
            toggleSilhouette();
            return true;
        }
        if (key == GLFW.GLFW_KEY_P && !hasControlDown() && !mouseHeld && !(getFocused() instanceof EditBox)) {
            togglePosing();
            return true;
        }
        if (key == GLFW.GLFW_KEY_F && !(getFocused() instanceof EditBox)) {
            frameSelected();
            return true;
        }
        if (selected >= 0 && vertebra < 0 && !hasControlDown() && !(getFocused() instanceof EditBox)) {
            var parts = PartDataLoader.INSTANCE;
            if (key == GLFW.GLFW_KEY_X) { splitOrJoin(); return true; }
            if (key == GLFW.GLFW_KEY_V) { pairEdit(g -> dev.primordia.core.genome.PairEdits.flipSide(g, selected), selected); return true; }
            if (key == GLFW.GLFW_KEY_E) { pairEdit(g -> dev.primordia.core.genome.PairEdits.spaceEvenly(g, selected, parts), selected); return true; }
            if (key == GLFW.GLFW_KEY_M) { pairEdit(g -> dev.primordia.core.genome.PairEdits.matchKind(g, selected, parts), selected); return true; }
        }
        if (key == GLFW.GLFW_KEY_DELETE && vertebra >= 0 && !(getFocused() instanceof EditBox)) {
            removeVertebra();
            return true;
        }
        if (key == GLFW.GLFW_KEY_DELETE && selected >= 0 && !(getFocused() instanceof EditBox)) {
            removeSelected();
            return true;
        }
        // Arrow keys on a focused slider nudge it: one undo step per burst, like the wheel.
        Genome before = draft;
        boolean used = super.keyPressed(key, scan, mods);
        if (getFocused() instanceof ValueSlider && !before.equals(draft)) recordBurst(before);
        return used;
    }

    private void doneNaming() {
        naming = false;
        rebuildWidgets();
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        held.remove(key);
        return super.keyReleased(key, scan, mods);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- controller hooks ----------------------------------------------------------------------------------
    // Called by the optional Controlify bridge (dev.primordia.neoforge.compat.controlify). Nothing here refers to
    // Controlify, so the editor works the same without it.

    /** Test pen walking from a stick: -1..1 forward and turn (left is positive), plus jump. */
    private int padFwd, padTurn;
    private boolean padJump;
    /** A finger's tap in the pen: one jump. */
    private boolean hop;
    /** How far a finger slides, in GUI pixels, before it walks or turns. */
    private static final int STICK = 8;

    /** Over the creature a slide does what the mouse's drag does there, whatever {@link #clicked} takes hold of; everywhere else it goes through a list. */
    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return inPreview(x, y) ? dev.primordia.core.phone.Finger.Slide.DRAG : dev.primordia.core.phone.Finger.Slide.WHEEL;
    }

    public boolean inTestPen() {
        return pen;
    }

    public void padWalk(int forward, int turn, boolean jump) {
        padFwd = forward;
        padTurn = turn;
        padJump = jump;
    }

    public void padLeaveTestPen() {
        if (pen) { padWalk(0, 0, false); togglePen(); }
    }

    /** Turns and tilts the preview by these many degrees. */
    public void padOrbit(double dYaw, double dPitch) {
        camera.turn(dYaw, dPitch);
    }

    public void padZoom(double factor) {
        camera.zoomBy(factor);
    }

    /** A controller is in use, so the shelf shows what its buttons do and which tile it is on. */
    private boolean padHints;
    /** The controller is on the tools and the rest of the screen, not on the shelf. */
    private boolean padTools;
    /** What each button does, with its picture: set by the bridge. */
    private List<Component> padKeys = List.of();

    /** Told by the bridge whenever a controller is or stops being what the player uses. */
    public void padInUse(boolean on, List<Component> keys) {
        padKeys = keys;
        if (on == padHints || mouseHeld) return;
        padHints = on;
        padTools = false;
        rebuildWidgets();
    }

    /** Whether the controller moves along the shelf; otherwise it moves between the controls as on any screen. */
    public boolean padOnShelf() { return shelf != null && !padTools && !confirmLeave && !naming; }

    public void padStep(int dir) { if (shelf != null) shelf.step(dir); }

    public void padPutOn() {
        if (shelf == null) return;
        Genome before = draft;
        boolean part = shelf.putOn();
        if (part && before != draft) history.record(before); // a body records itself
    }

    /** The next or previous group on the shelf. */
    public void padGroup(int dir) {
        if (!padOnShelf()) return;
        var all = dev.primordia.core.part.PartCategories.Group.values();
        int at = Math.floorMod((madeShown() ? all.length : group.ordinal()) + dir, all.length + (mayShape() ? 1 : 0));
        if (at == all.length) openMade();
        else openGroup(all[at]);
    }

    /** Build, Paint and Test in turn. */
    public void padMode(int dir) {
        if (confirmLeave || savedAt > 0) return;
        if (posing) togglePosing();
        padWalk(0, 0, false);
        padTools = false;
        switchMode(Mode.values()[Math.floorMod(mode().ordinal() + dir, Mode.values().length)]);
    }

    /** To the tools of what is selected (the newest part when nothing is), or back to the shelf. */
    public void padTools() {
        if (shelf == null || confirmLeave) return;
        padTools = !padTools;
        if (padTools && selected < 0 && vertebra < 0 && !draft.parts().isEmpty()) selected = draft.parts().size() - 1;
        rebuildWidgets();
    }

    public boolean padInTools() { return padTools; }

    private void focusTools() {
        if (shelf != null && toolsFrom < children().size()) setInitialFocus(children().get(Math.min(children().size() - 1, toolsFrom + (selected >= 0 || vertebra >= 0 ? 3 : 0))));
    }

    private void renderPadHints(GuiGraphics g) {
        int x = EDGE;
        for (Component c : padKeys) {
            if (x + font.width(c) > width - EDGE) break;
            g.drawString(font, c, x, height - 11, Hide.CREAM, false);
            x += font.width(c) + 10;
        }
    }

    public void padUndo() {
        if (!pen && !posing && savedAt == 0 && paintSlot < 0 && !confirmLeave) undo();
    }

    public void padRedo() {
        if (!pen && !posing && savedAt == 0 && paintSlot < 0 && !confirmLeave) redo();
    }

    // ---- text helpers ------------------------------------------------------------------------------------

    /**
     * A part or ability's display name: {@code part.<namespace>.<path>} from the lang file if present, otherwise the
     * id made readable ("primordia:leg_stout" → "Leg stout").
     */
    public static String prettyName(String id) {
        int tier = dev.primordia.core.part.PartTiers.tierOf(id);
        if (tier > 1) return Tidepool.tr("part.tier." + tier, prettyName(dev.primordia.core.part.PartTiers.baseOf(id)));
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        String ns = id.contains(":") ? id.substring(0, id.indexOf(':')) : "primordia";
        String key = "part." + ns + "." + path;
        if (net.minecraft.client.resources.language.I18n.exists(key)) return net.minecraft.client.resources.language.I18n.get(key);
        String s = (path.startsWith("kit_") ? path.substring(4) + " body" : path).replace('_', ' ');
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String capitalised(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String angleName(double a) {
        if (a < 22.5 || a >= 337.5) return Tidepool.tr("angle.top");
        if (a < 67.5) return Tidepool.tr("angle.upper_right");
        if (a < 112.5) return Tidepool.tr("angle.right");
        if (a < 157.5) return Tidepool.tr("angle.lower_right");
        if (a < 202.5) return Tidepool.tr("angle.bottom");
        if (a < 247.5) return Tidepool.tr("angle.lower_left");
        if (a < 292.5) return Tidepool.tr("angle.left");
        return Tidepool.tr("angle.upper_left");
    }

    private long lastScaleTick;

    /** An editor sound, played to this player only. */
    private void ui(net.minecraft.sounds.SoundEvent sound, float pitch) {
        if (minecraft != null) minecraft.getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, pitch, 0.5f));
    }

    /** Test pen moves: B bite, E eat, C cheer, R rest (again to get up), X shake, Q call, V dance (again to stop), Y its young. */
    private void penMove(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_B -> mood.play(EditorMood.Move.BITE);
            case GLFW.GLFW_KEY_E -> mood.play(EditorMood.Move.EAT);
            case GLFW.GLFW_KEY_C -> mood.play(EditorMood.Move.CHEER);
            case GLFW.GLFW_KEY_R -> mood.play(EditorMood.Move.REST);
            case GLFW.GLFW_KEY_X -> mood.play(EditorMood.Move.SHAKE);
            case GLFW.GLFW_KEY_V -> toggleDance();
            case GLFW.GLFW_KEY_Y -> toggleYoung();
            case GLFW.GLFW_KEY_Q -> {
                mood.wake();
                draft.parts().stream().map(this::defOf).filter(d -> d != null && d.slot().is(PartSlot.MOUTH)).findFirst()
                        .ifPresent(d -> callOut(d.id()));
            }
            default -> {}
        }
    }

    /** A new mouth gives the creature a new voice: it calls out once in it, so you hear what you picked. */
    private void callOut(String mouthId) {
        var t = dev.primordia.core.voice.Voice.timbre(mouthId);
        var sound = dev.primordia.neoforge.voice.Voices.sound(t.call());
        if (sound != null && minecraft != null) minecraft.getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, Math.max(0.5f, Math.min(2.0f, t.callPitch())), 0.8f));
    }
}
