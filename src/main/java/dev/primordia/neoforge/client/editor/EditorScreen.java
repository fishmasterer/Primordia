package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Life;
import dev.primordia.core.anim.TestPen;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.BodyBuild;
import dev.primordia.core.genome.EditHistory;
import dev.primordia.core.editor.PartDrag;
import dev.primordia.core.genome.EditorGeometry;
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
import dev.primordia.neoforge.client.ClientState;
import dev.primordia.neoforge.client.CreatureRenderer;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.SaveGenomePayload;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.gui.components.Checkbox;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The creature editor. Left: parts palette. Centre: live 3D preview (drag to turn) with the selected part's
 * controls below it. Right: name, body shape, paint, stats, DNA cost and Save.
 *
 * <p>Everything edits a local draft; Save sends it to the server, which re-validates and charges DNA.
 */
public class EditorScreen extends Screen {
    static final int[] PALETTE = {
            0x6B5A3E, 0xC9A227, 0x2E2A24, 0x3E6B5A, 0xE0D8B0, 0x1E2A24, 0x3A3460, 0xA040C0,
            0x8A9A50, 0xB04030, 0x2F5D8C, 0xD87A2C, 0xE8E4DA, 0x5A5A5A, 0x7FB8A8, 0x4A2C1E};

    private final net.minecraft.world.entity.Entity target;
    private final Genome original;
    private Genome draft;
    private int selected = -1;
    /** Where to say "no parts match", or -1 when the list has parts. */
    private int emptyListY = -1, emptyListX = 8;

    // Preview state. Zoom eases toward its target; the view centres on focus, an offset in rig space from the
    // body's middle that F moves to the selected part.
    private static final float YAW = 210, PITCH = 18;
    private float yaw = YAW, pitch = PITCH, zoom = 1, zoomTarget = 1;
    private Vec3 focus = Vec3.ZERO, focusTarget = Vec3.ZERO;

    /** Asking whether to throw the unsaved draft away (Esc, Cancel). */
    private boolean confirmLeave;
    /** Leaving is decided (saved, discarded, or the creature is gone): onClose doesn't ask again. */
    private boolean leaving;
    /** A mouse button is down; Esc then puts back what this press changed instead of closing. */
    private boolean mouseHeld;
    /** The press began on the body: a click without a drag selects it. */
    private boolean pressedBody;

    // Direct manipulation (0.12 editor overhaul): what the left mouse is dragging.
    private enum Drag { NONE, ORBIT, PART, HANDLE, SPINE_HEAD, SPINE_TAIL, VERTEBRA, KNEE }
    /** The selected vertebra (spine control point), or -1 when a part is selected instead. */
    private int vertebra = -1;
    /** Part controls show placement (false) or the Shape sliders: length, width, bend and turn (true). */
    private boolean shapeTab;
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
    private final EditHistory history = new EditHistory();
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
    private final List<Button> toolbar = new ArrayList<>();
    private Button undoButton, redoButton;

    // Test pen: walk the draft around a small floor before saving.
    private boolean pen;
    private final TestPen penState = new TestPen();
    /** The draft's reactions to edits, its test pen moves and where it looks. */
    private final dev.primordia.core.anim.EditorMood mood = new dev.primordia.core.anim.EditorMood();
    private final Set<Integer> held = new HashSet<>();
    private boolean walking = true;
    private double walkPhase, animTime;
    private long lastNanos = Util.getNanos();
    private CreatureRig rig;
    private Genome rigFor;

    // Layout, set in init().
    private int leftW, rightX, rightW, prevX0, prevX1, prevY0, prevY1, footerY, summaryY;
    /** Where the body inspector's paint swatches sit, or -1 when it isn't showing. */
    private int swatchY = -1;
    private Button saveButton;

    private String nameValue;

    public EditorScreen(CreatureEntity creature) {
        this(creature, creature.genome().orElseThrow());
    }

    /** Edits {@code target}'s body: a creature, or the player themselves when they play as their creature. */
    public EditorScreen(net.minecraft.world.entity.Entity target, Genome genome) {
        this(target, genome, genome);
    }

    /** Starts with {@code startDraft} loaded (e.g. from a Species Card); costs and unlocks are against {@code genome}. */
    public EditorScreen(net.minecraft.world.entity.Entity target, Genome genome, Genome startDraft) {
        super(Component.translatable(target instanceof net.minecraft.world.entity.player.Player pl && dev.primordia.neoforge.stage.Stages.isSpawnling(pl)
                ? "primordia.ui.editor.title_swim"
                : target instanceof net.minecraft.world.entity.player.Player ? "primordia.ui.editor.title_self"
                : target instanceof dev.primordia.neoforge.voyage.ShipEntity ? "primordia.ui.editor.title_species" : "primordia.ui.editor.title"));
        this.target = target;
        this.original = genome;
        // The editor was knocked shut (a hit, another screen) with work in it: bring that draft back, if the body
        // hasn't changed since and no Species Card draft was asked for.
        Stash kept = stash;
        if (kept != null && kept.target().equals(target.getUUID()) && kept.original().equals(genome) && startDraft.equals(genome)) {
            startDraft = kept.draft();
            restoredAt = Util.getMillis();
        }
        stash = null;
        this.draft = startDraft;
        this.nameValue = startDraft.name();
        // Opens on the body: its name, build and paint, and the whole creature's summary.
    }

    // ---- layout and widgets ------------------------------------------------------------------------------

    /** The editor is a rock pool: basalt rims, teal water, glassy cards. */
    private static final Theme T = Theme.CREATURE;

    private static TidepoolButton.Builder tb(Component text, Button.OnPress onPress) {
        return TidepoolButton.tide(text, onPress).theme(T);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        // Three pools with 8px rims: content keeps 8px clear of every rim.
        leftW = Math.min(124, width / 4 - 6);
        rightW = Math.min(144, width / 3 - 8);
        rightX = width - rightW - 8;
        prevX0 = leftW + 26;
        prevX1 = rightX - 18;
        prevY0 = 20;
        // The preview takes the whole middle; under it, a footer with complexity, cost and problems.
        footerY = height - 24;
        prevY1 = footerY - 4;
        // The creature summary (stats, diet) sits above Save in the inspector column.
        summaryY = height - 22 - 6 - SUMMARY_H;
        swatchY = -1;
        hideChips.clear();
        partList = null;
        gallery = null;

        if (confirmLeave) {
            buildConfirmLeave();
            return;
        }
        if (paintSlot >= 0) {
            buildPaintPicker();
            buildModeTabs();
            return;
        }
        buildPalette();
        buildInspector();
        buildToolbar();
        buildFooter();
    }

    // ---- leaving with unsaved changes ----------------------------------------------------------------------

    /** An unsaved draft from an editor that closed without Save or Discard, kept until the editor opens again. */
    private record Stash(java.util.UUID target, Genome original, Genome draft) {}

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
        glowMask.close();
        if (hintsShown()) hintsSeen = true; // a card kept shut by a small window still waits to be read
        if (!leaving && unsaved()) stash = new Stash(target.getUUID(), original, draft);
        if (minecraft != null && target == minecraft.player) PacketDistributor.sendToServer(new dev.primordia.neoforge.network.EditorClosedPayload());
    }

    /** True when the draft differs from the saved body, so closing would lose work. */
    private boolean unsaved() {
        return !draft.equals(original);
    }

    @Override
    public void onClose() {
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
        leaving = true;
        onClose();
    }

    private void stayEditing() {
        confirmLeave = false;
        rebuildWidgets();
    }

    private static final int CONFIRM_W = 200, CONFIRM_H = 64;

    /** "Leave without saving?" with Keep editing (the safe default) and Discard changes. */
    private void buildConfirmLeave() {
        int x = (width - CONFIRM_W) / 2, y = (height - CONFIRM_H) / 2;
        int half = (CONFIRM_W - 16 - 4) / 2, by = y + CONFIRM_H - 26;
        Button keep = tb(Component.literal(Tidepool.tr("editor.leave.keep")), b -> stayEditing())
                .bounds(x + 8, by, half, 18).primary().build();
        addRenderableWidget(keep);
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.leave.discard")), b -> leave())
                .bounds(x + 8 + half + 4, by, half, 18).build());
        setInitialFocus(keep);
    }

    /** The leave question or the paint picker, over the live preview; the rest of the editor waits behind them. */
    private void renderModal(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        renderPreview(g);
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        if (confirmLeave) {
            g.fill(0, 0, width, height, 0x99000000);
            int x = (width - CONFIRM_W) / 2, y = (height - CONFIRM_H) / 2;
            T.card(g, x, y, CONFIRM_W, CONFIRM_H);
            Tidepool.centred(g, font, Tidepool.tr("editor.leave.title"), width / 2, y + 9, T.head(), false);
            Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("editor.leave.body", draft.name()), CONFIRM_W - 16),
                    width / 2, y + 21, T.text(), false);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
    }

    // ---- paint picker --------------------------------------------------------------------------------------

    /** Which colour the picker is painting (0 base, 1 accent, 2 detail), or -1 when it is closed. */
    private int paintSlot = -1;
    /** The draft when the picker opened: Revert goes back to its paint, and closing makes one undo step from it. */
    private Genome paintOpenedWith;
    /** Colours used lately, newest first; kept while the game runs. */
    private static List<Integer> recentColours = List.of();
    private PaintPicker picker;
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
            mood.react(dev.primordia.core.anim.EditorMood.Cue.PAINTED);
        }
        paintSlot = -1;
        paintOpenedWith = null;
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

    /** The picker card, low on the right so the creature stays in view, with its buttons over its free spaces. */
    private void buildPaintPicker() {
        int x = Math.max(4, width - PaintPicker.W - 6), y = Math.max(4, height - PaintPicker.H - 6);
        int colour = slotColour(draft.paint(), paintSlot);
        hexBox = null;
        picker = new PaintPicker(x, y, T, PALETTE, () -> recentColours, colour, this::setColour);
        addRenderableWidget(picker);
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            var b = tb(Component.literal(Tidepool.tr(PAINT_KEYS[i])), btn -> { if (slot != paintSlot) openPaint(slot); })
                    .bounds(x + 8 + i * 54, y + 6, 50, 14);
            if (i == paintSlot) b.primary();
            addRenderableWidget(b.build());
        }
        EditBox hex = new EditBox(font, x + PaintPicker.NOW_X, y + PaintPicker.NOW_Y + PaintPicker.NOW_H + 4, PaintPicker.NOW_W, 14,
                Component.literal(Tidepool.tr("editor.paint.hex")));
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

        int by = y + PaintPicker.H - 22;
        String pattern = draft.paint().pattern() == null ? "solid" : draft.paint().pattern();
        addRenderableWidget(tb(Component.literal("<"), b -> cyclePattern(-1)).bounds(x + 8, by, 14, 16).build());
        addRenderableWidget(tb(Component.literal(Tidepool.fit(font, Tidepool.tr("editor.pattern." + pattern), 66)), b -> cyclePattern(1))
                .bounds(x + 24, by, 70, 16)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.pattern.tip")))).build());
        addRenderableWidget(tb(Component.literal(">"), b -> cyclePattern(1)).bounds(x + 96, by, 14, 16).build());
        Button revert = tb(Component.literal(Tidepool.tr("editor.paint.revert")), b -> revertPaint()).bounds(x + 118, by, 50, 16).build();
        revert.active = paintOpenedWith != null && !paintOpenedWith.paint().equals(draft.paint());
        addRenderableWidget(revert);
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.paint.done")), b -> closePaint()).bounds(x + 174, by, 50, 16).primary().build());
        buildHideIdeas(x, y - 20);
    }

    /** Ready colour schemes in a strip over the picker card, and Surprise me: a good-looking creature in one click. */
    private void buildHideIdeas(int x, int y) {
        var ideas = dev.primordia.core.genome.HideIdeas.IDEAS;
        hideChips.clear();
        int cw = 20, cx = x + 8;
        for (var idea : ideas) {
            String name = Tidepool.tr("editor.hide." + idea.key());
            var chip = new HideChip(cx, y + 2, cw, 13, Component.literal(name), idea.paint(), idea.paint().equals(draft.paint()),
                    () -> wearScheme(idea.paint()));
            chip.setTooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.hide.tip", name))));
            addRenderableWidget(chip);
            hideChips.add(chip);
            cx += cw + 3;
        }
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.hide.surprise")),
                b -> wearScheme(dev.primordia.core.genome.HideIdeas.surprise(new java.util.Random())))
                .bounds(cx + 2, y, x + PaintPicker.W - 8 - cx - 2, 16)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.hide.surprise.tip")))).build());
    }

    /** The colour scheme chips now on the paint card (none while it is shut). */
    private final List<HideChip> hideChips = new ArrayList<>();

    /** Puts on a whole colour scheme inside the open paint card, so Revert and Done treat it like any colour. */
    private void wearScheme(Paint paint) {
        if (paint.equals(draft.paint())) return;
        rememberColour();
        draft = GenomeEdits.withPaint(draft, paint);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PAINT.get(), 1.2f);
        rebuildWidgets();
    }

    /** Undo, redo and the test pen, along the top edge of the preview. */
    private void buildToolbar() {
        toolbar.clear();
        undoButton = redoButton = null;
        int y = prevY0 + 2, x = prevX1 - 2;
        int tabsEnd = buildModeTabs();
        // A narrow preview (big GUI scale): Undo and Redo drop to the second row rather than cover the tabs.
        undoLow = tabsEnd + 68 > x;
        if (undoLow) y += 16;
        if (pen) {
            buildPenMoves();
            return;
        }
        Button redo = tb(Component.literal(Tidepool.tr("editor.redo")), b -> redo()).bounds(x - 32, y, 32, 14).build();
        redo.active = history.canRedo();
        Button undo = tb(Component.literal(Tidepool.tr("editor.undo")), b -> undo()).bounds(x - 66, y, 32, 14).build();
        undo.active = history.canUndo();
        addRenderableWidget(undo);
        addRenderableWidget(redo);
        toolbar.add(undo);
        toolbar.add(redo);
        undoButton = undo;
        redoButton = redo;
        var helpB = tb(Component.literal("?"), b -> { showHints = !hintsShown(); hintsByThemselves = false; hintsSeen = true; rebuildWidgets(); })
                .bounds(prevX0 + 4, prevY1 - 16, 14, 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.hints.tip"))));
        if (hintsShown() || !hintsSeen) helpB.primary();
        Button help = helpB.build();
        addRenderableWidget(help);
        toolbar.add(help);
        var shapeB = tb(Component.literal(Tidepool.tr("editor.silhouette")), b -> toggleSilhouette())
                .bounds(prevX0 + 20, prevY1 - 16, Math.max(14, font.width(Tidepool.tr("editor.silhouette")) + 10), 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.silhouette.tip"))));
        if (silhouette) shapeB.primary();
        Button shapeBtn = shapeB.build();
        addRenderableWidget(shapeBtn);
        toolbar.add(shapeBtn);
        buildPairButtons();
        buildSpineTools();
        buildDesignRow();
    }

    /** Under the mode tabs, along the top left of the preview: the symmetry and line-up edits that would do something to the selected part. */
    private void buildPairButtons() {
        if (vertebra >= 0 || selected < 0 || selected >= draft.parts().size()) return;
        var parts = PartDataLoader.INSTANCE;
        int at = selected;
        startRow();
        // A body has one shot: with two ranged parts on, the one picked last is it.
        if (GenomeEdits.shotWaits(draft, at, parts))
            rowButton(Tidepool.tr("editor.shot.use"), Tidepool.tr("editor.shot.use.tip"), () -> pairEdit(g -> GenomeEdits.toFront(g, selected), 0));
        java.util.function.BiConsumer<String, Runnable> add = (key, run) ->
                rowButton(Tidepool.tr("editor.pair." + key), Tidepool.tr("editor.pair." + key + ".tip"), run);
        if (current().mirror()) add.accept("split", this::splitOrJoin);
        else if (dev.primordia.core.genome.PairEdits.partnerOf(draft, at) >= 0) add.accept("join", this::splitOrJoin);
        if (dev.primordia.core.genome.PairEdits.flipSide(draft, at) != draft)
            add.accept("flip", () -> pairEdit(g -> dev.primordia.core.genome.PairEdits.flipSide(g, selected), selected));
        if (dev.primordia.core.genome.PairEdits.spaceEvenly(draft, at, parts) != draft)
            add.accept("space", () -> pairEdit(g -> dev.primordia.core.genome.PairEdits.spaceEvenly(g, selected, parts), selected));
        if (dev.primordia.core.genome.PairEdits.matchKind(draft, at, parts) != draft)
            add.accept("match", () -> pairEdit(g -> dev.primordia.core.genome.PairEdits.matchKind(g, selected, parts), selected));
    }

    /** Where the next button of the row under the mode tabs goes. */
    private int rowX, rowY;

    private void startRow() {
        rowX = prevX0 + 4;
        rowY = prevY0 + 18;
    }

    /** One more button on the row under the mode tabs; left out (null) if the row is full. */
    private Button rowButton(String label, String tip, Runnable run) {
        int w = Math.min(font.width(label) + 10, prevX1 - prevX0 - 8);
        // The first row stops short of Undo and Redo when they share it; a full row wraps to the next.
        int right = prevX1 - 4 - (undoLow && rowY == prevY0 + 18 ? 68 : 0);
        if (rowX + w > right) {
            if (rowY >= prevY0 + 50) return null;
            rowX = prevX0 + 4;
            rowY += 16;
        }
        Button b = tb(Component.literal(label), btn -> run.run()).bounds(rowX, rowY, w, 14)
                .tooltip(Tooltip.create(Component.literal(tip))).build();
        addRenderableWidget(b);
        toolbar.add(b);
        rowX += w + 2;
        return b;
    }

    /** With a vertebra selected: the whole-spine tools that would change something. */
    private void buildSpineTools() {
        if (vertebra < 0) return;
        startRow();
        spineTool("smooth", dev.primordia.core.genome.SpineEdits::smooth);
        spineTool("straighten", dev.primordia.core.genome.SpineEdits::straighten);
        spineTool("even", dev.primordia.core.genome.SpineEdits::spaceEvenly);
        spineTool("taper_head", g -> dev.primordia.core.genome.SpineEdits.taper(g, true, 0.85));
        spineTool("taper_tail", g -> dev.primordia.core.genome.SpineEdits.taper(g, false, 0.85));
    }

    private void spineTool(String key, java.util.function.Function<Genome, Genome> tool) {
        if (tool.apply(draft) == draft) return;
        rowButton(Tidepool.tr("editor.spine." + key), Tidepool.tr("editor.spine." + key + ".tip"), () -> {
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

    /** Which kept design the row shows. */
    private int designAt;

    /** With nothing selected: keep this design, and step through, use or forget the kept ones. */
    private void buildDesignRow() {
        // Land designs only: a swimmer's body is its own kind and isn't kept or swapped here.
        if (vertebra >= 0 || selected >= 0 || swimEditor()) return;
        startRow();
        var kept = DesignLibrary.all();
        rowButton(Tidepool.tr("editor.designs.keep"), Tidepool.tr("editor.designs.keep.tip"), () -> {
            note(DesignLibrary.keep(draft) ? "editor.designs.kept" : "editor.designs.failed");
            designAt = 0;
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.3f);
            rebuildWidgets();
        });
        if (kept.isEmpty()) return;
        designAt = Math.max(0, Math.min(designAt, kept.size() - 1));
        var shown = kept.get(designAt);
        if (kept.size() > 1) rowButton("<", Tidepool.tr("editor.designs.step.tip"), () -> { designAt = (designAt + kept.size() - 1) % kept.size(); rebuildWidgets(); });
        String label = Tidepool.tr("editor.designs.use", Tidepool.fit(font, shown.name(), 70), designAt + 1, kept.size());
        rowButton(label, Tidepool.tr("editor.designs.use.tip"), () -> {
            Genome g = dev.primordia.core.genome.ShareCode.apply(shown.code(), draft).orElse(null);
            if (g == null) { note("editor.share.bad"); return; }
            if (g.equals(draft)) return;
            history.record(draft);
            pressSnapshot = null;
            draft = g;
            mood.react(dev.primordia.core.anim.EditorMood.Cue.PAINTED);
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 0.9f);
            note("editor.share.pasted");
            rebuildWidgets();
        });
        if (kept.size() > 1) rowButton(">", Tidepool.tr("editor.designs.step.tip"), () -> { designAt = (designAt + 1) % kept.size(); rebuildWidgets(); });
        rowButton(Tidepool.tr("editor.designs.forget"), Tidepool.tr("editor.designs.forget.tip"), () -> {
            DesignLibrary.forget(designAt);
            rebuildWidgets();
        });
    }

    /** In the test pen: a button for each move, beside their keys. */
    private void buildPenMoves() {
        startRow();
        int[] keys = {GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_E, GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_Q};
        String[] names = {"bite", "eat", "cheer", "rest", "shake", "call"};
        for (int i = 0; i < keys.length; i++) {
            int key = keys[i];
            rowButton(Tidepool.tr("editor.pen.move." + names[i]), Tidepool.tr("editor.pen.move." + names[i] + ".tip"), () -> {
                penMove(key);
                setFocused(null); // so W, A, S, D and Space keep walking the creature, not pressing the button
            });
        }
    }

    /** What the editor is doing: shaping the body, painting it, or walking it about in the test pen. */
    private enum Mode { BUILD, PAINT, TEST }

    private Mode mode() {
        return pen ? Mode.TEST : paintSlot >= 0 ? Mode.PAINT : Mode.BUILD;
    }

    /** Build, Paint and Test, as tabs along the top-left of the preview. */
    /** Whether Undo and Redo sit on the second row of the preview's toolbar (a narrow preview). */
    private boolean undoLow;

    /** Builds the tabs; returns the x just past the last one. */
    private int buildModeTabs() {
        int x = prevX0 + 4, y = prevY0 + 2;
        Mode now = mode();
        int natural = 0;
        for (Mode m : Mode.values()) natural += Math.max(30, font.width(Tidepool.tr("editor.mode." + m.name().toLowerCase(Locale.ROOT))) + 10) + 2;
        // Squeezed evenly when the preview is narrower than the tabs (the labels clip to fit).
        boolean squeeze = natural > prevX1 - prevX0 - 8;
        for (Mode m : Mode.values()) {
            String key = "editor.mode." + m.name().toLowerCase(Locale.ROOT);
            int w = squeeze ? (prevX1 - prevX0 - 8 - 4) / 3 : Math.max(30, font.width(Tidepool.tr(key)) + 10);
            var b = tb(Component.literal(Tidepool.tr(key)), btn -> switchMode(m)).bounds(x, y, w, 14)
                    .tooltip(Tooltip.create(Component.literal(Tidepool.tr(key + ".tip"))));
            if (m == now) b.primary();
            Button built = b.build();
            addRenderableWidget(built);
            if (paintSlot < 0) toolbar.add(built);
            x += w + 2;
        }
        return x;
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
        return showHints && !(hintsByThemselves && hintsHeight() > (prevY1 - prevY0) * 0.4);
    }

    private int hintsWidth() {
        return Math.min(220, prevX1 - prevX0 - 12);
    }

    private int hintsHeight() {
        int lines = 0;
        for (String k : HINTS) lines += font.split(Component.literal("- " + Tidepool.tr(k)), hintsWidth() - 12).size();
        return lines * 10 + 10;
    }

    /** Development screenshots ({@code DevShots}): select a part (or a vertebra) and pick the controls tab. */
    public void devShow(int part, boolean shape, int vert) {
        selected = Math.min(part, draft.parts().size() - 1);
        shapeTab = shape;
        vertebra = vert;
        walking = false;
        rebuildWidgets();
    }

    private void togglePen() {
        pen = !pen;
        pitch = pen ? 35 : 18;
        penState.x = penState.z = penState.y = penState.vy = penState.heading = 0;
        held.clear();
        setFocused(null);
        rebuildWidgets();
    }

    private void undo() {
        Genome g = history.undo(draft);
        if (g != draft) { draft = g; ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 0.8f); rebuildWidgets(); }
    }

    private void redo() {
        Genome g = history.redo(draft);
        if (g != draft) { draft = g; ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.1f); rebuildWidgets(); }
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
        category = c;
        listScroll[0] = 0;
        bodiesOpen = false;
        rebuildWidgets();
    }

    /** Development screenshots: the gallery of bodies opened. */
    public void forTestsBodies() {
        bodiesOpen = true;
        selectBody();
        rebuildWidgets();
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

    /** The part list's category, ability filter and search, kept while the game runs (PartCategories). */
    private static dev.primordia.core.part.PartCategories.Category category = dev.primordia.core.part.PartCategories.Category.ALL;
    private static String abilityFilter = "";
    private static String search = "";
    private EditBox searchBox;

    /** Search and ability rows above the part list (the category tabs run down the list's side). Returns the list's top. */
    private int buildFilters(List<PartDefinition> shown, String hint) {
        int y = LIST_Y, w = leftW;
        searchBox = new EditBox(font, 8, y, w, 14, Component.literal(Tidepool.tr("editor.search")));
        searchBox.setHint(Component.literal(Tidepool.fit(font, hint, w - 10)).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        searchBox.setMaxLength(32);
        searchBox.setValue(search);
        searchBox.setResponder(v -> {
            if (v.equals(search)) return;
            search = v;
            listScroll[0] = 0;
            rebuildWidgets();
            if (searchBox != null) {
                setFocused(searchBox);
                searchBox.setFocused(true);
                searchBox.moveCursorToEnd(false);
            }
        });
        addRenderableWidget(searchBox);
        y += 17;
        List<String> abilities = dev.primordia.core.part.PartCategories.abilities(shown);
        if (!abilityFilter.isEmpty() && !abilities.contains(abilityFilter)) abilityFilter = "";
        String abLabel = abilityFilter.isEmpty() ? Tidepool.tr("editor.ability.any") : Tidepool.tr("editor.ability.only", prettyName(abilityFilter));
        addRenderableWidget(tb(Component.literal("<"), b -> cycleAbility(abilities, -1)).bounds(8, y, 14, 14).build());
        addRenderableWidget(tb(Component.literal(abLabel), b -> cycleAbility(abilities, 1)).bounds(24, y, w - 32, 14).build());
        addRenderableWidget(tb(Component.literal(">"), b -> cycleAbility(abilities, 1)).bounds(w - 6, y, 14, 14).build());
        return y + 18;
    }

    private void cycleAbility(List<String> abilities, int step) {
        List<String> all = new ArrayList<>();
        all.add("");
        all.addAll(abilities);
        abilityFilter = all.get(Math.floorMod(all.indexOf(abilityFilter) + step, all.size()));
        listScroll[0] = 0;
        rebuildWidgets();
    }

    /** Every part the list could show before filters: a higher tier only once you own it, and parts of other planets from the Space stage on. */
    private List<PartDefinition> shownBase() {
        List<PartDefinition> parts = new ArrayList<>(allParts());
        // A higher tier shows once you own it, so the list doesn't triple with parts you can't use yet.
        parts.removeIf(d -> dev.primordia.core.part.PartTiers.tierOf(d.id()) > 1 && !usable(d));
        if (!inSpaceStage()) parts.removeIf(d -> dev.primordia.core.part.PartCategories.fromSpace(d) && !usable(d));
        return parts;
    }

    /** The part list's scroll, in pixels, kept across rebuilds and while the game runs. */
    private static final double[] listScroll = {0};
    private final PartThumbs thumbs = new PartThumbs();
    private PartList partList;
    /** The part being dragged out of the list, not yet over the creature, or null. */
    private PartDefinition carried;
    private double carriedX, carriedY;
    /** The heading over the part list: the open category and how many parts it shows. */
    private String listHeading = "";

    /** The DNA line sits under the list's tabs, and the list (or its search box) under that. */
    private static final int DNA_Y = 21, LIST_Y = 38;
    /** The left column shows the gallery of bodies instead of the parts; kept while the game runs. */
    private static boolean bodiesOpen;
    private static final double[] bodyScroll = {0};
    private BodyGallery gallery;

    /** Parts and Bodies, over the left column. */
    private void buildListTabs() {
        int half = (leftW - 2) / 2;
        for (int i = 0; i < 2; i++) {
            final boolean bodies = i == 1;
            var b = tb(Component.literal(Tidepool.tr(bodies ? "editor.bodies" : "editor.parts")), btn -> showBodies(bodies)).bounds(8 + i * (half + 2), 5, half, 14)
                    .tooltip(Tooltip.create(Component.literal(Tidepool.tr(bodies ? "editor.bodies.tip" : "editor.parts.tip"))));
            if (bodies == bodiesOpen) b.primary();
            addRenderableWidget(b.build());
        }
    }

    private void showBodies(boolean on) {
        if (bodiesOpen == on) return;
        bodiesOpen = on;
        rebuildWidgets();
    }

    private static final List<String> BODY_KINDS = List.of("mammal", "reptile", "bird", "amphibian", "insect");

    /** Every body to wear: the classic one, the home bodies kind by kind, then those of other planets. */
    private List<BodyGallery.Body> bodies() {
        List<BodyGallery.Body> out = new ArrayList<>();
        out.add(new BodyGallery.Body(null, Tidepool.tr("editor.bodies.group.classic"), bodyName(null), false));
        for (String kind : BODY_KINDS) for (String id : dev.primordia.core.part.HomeBodies.ALL)
            if (dev.primordia.core.wild.WildDesigns.kindOf(id).equals(kind))
                out.add(new BodyGallery.Body(id, Tidepool.tr("editor.bodies.group." + kind), bodyName(id), false));
        boolean space = inSpaceStage();
        for (PartDefinition d : PartDataLoader.INSTANCE.all().values().stream().sorted(Comparator.comparing(PartDefinition::id)).toList()) {
            if (!dev.primordia.core.look.BodyKit.is(d.id()) || dev.primordia.core.part.HomeBodies.isHome(d.id())) continue;
            boolean usable = usable(d);
            if (!usable && !space && dev.primordia.core.part.PartCategories.fromSpace(d)) continue;
            out.add(new BodyGallery.Body(d.id(), Tidepool.tr("editor.bodies.group.other"),
                    usable ? describe(d) : bodyName(d.id()) + "\n" + Tidepool.tr("editor.locked", d.unlock().hint()), !usable));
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

    private void buildPalette() {
        // A swimmer's body is its own kind, with none to swap it for.
        boolean showing = bodiesOpen && !swimEditor();
        if (!swimEditor()) buildListTabs();
        if (showing) {
            listHeading = "";
            emptyListY = -1;
            gallery = new BodyGallery(8, LIST_Y, leftW, height - 8 - LIST_Y, T, bodies(), dev.primordia.core.part.HomeBodies.body(draft), () -> draft, thumbs, bodyScroll,
                    b -> wearBody(b.id()));
            addRenderableWidget(gallery);
            return;
        }
        List<PartDefinition> base = shownBase();
        boolean filtered = base.size() > 12;
        // A category that was open may have nothing to show any more, or not for this player.
        if (!filtered || dev.primordia.core.part.PartCategories.filter(base, category, "", "", EditorScreen::prettyName).isEmpty())
            category = dev.primordia.core.part.PartCategories.Category.ALL;
        int top = filtered ? buildFilters(base, Tidepool.tr("editor.search_in", Tidepool.tr(category.key()).toLowerCase(Locale.ROOT))) : LIST_Y;
        List<PartDefinition> parts = filtered
                ? dev.primordia.core.part.PartCategories.filter(base, category, abilityFilter, search, EditorScreen::prettyName) : base;
        List<dev.primordia.core.part.PartCategories.Category> cats = new ArrayList<>();
        java.util.Map<dev.primordia.core.part.PartCategories.Category, PartDefinition> samples = new java.util.EnumMap<>(dev.primordia.core.part.PartCategories.Category.class);
        if (filtered) {
            for (var c : dev.primordia.core.part.PartCategories.Category.values()) {
                List<PartDefinition> in = dev.primordia.core.part.PartCategories.filter(base, c, "", "", EditorScreen::prettyName);
                if (in.isEmpty()) continue;
                cats.add(c);
                samples.put(c, in.stream().filter(this::usable).findFirst().orElse(in.get(0)));
            }
        }
        // Parts you can place first; locked ones wait at the bottom.
        parts = new ArrayList<>(parts);
        parts.sort(Comparator.comparing((PartDefinition d) -> !usable(d)));
        listHeading = swimEditor() ? Tidepool.tr("editor.parts") : ""; // elsewhere the tabs say it
        emptyListY = parts.isEmpty() ? top + 4 : -1;
        emptyListX = filtered ? 8 + PartList.STRIP_W + 4 : 8;
        partList = new PartList(8, top, leftW, height - 8 - top, T, dev.primordia.core.part.PartTiers.lines(parts), cats, samples::get, category, this::usable,
                def -> usable(def) ? swimEditor() ? describeInWater(def) : describe(def) : Tidepool.tr("editor.locked", def.unlock().hint()),
                () -> draft, thumbs, listScroll, new PartList.Host() {
                    @Override public void add(PartDefinition def) { addFromList(def); }
                    @Override public void carry(PartDefinition def, double mx, double my) { carryFromList(def, mx, my); }
                    @Override public void dropCarry() { carried = null; }
                    @Override public void category(dev.primordia.core.part.PartCategories.Category c) {
                        category = c;
                        listScroll[0] = 0;
                        ui(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.2f);
                        rebuildWidgets();
                    }
                });
        addRenderableWidget(partList);
    }

    /** A click on a part in the list: it goes where it fits best. */
    private void addFromList(PartDefinition def) {
        draft = GenomeEdits.addPart(draft, def);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1f);
        if (def.slot().kind() == dev.primordia.core.part.PartSlot.Kind.MOUTH) callOut(def.id());
        mood.react(cueFor(def));
        selected = draft.parts().size() - 1;
        vertebra = -1;
        rebuildWidgets();
    }

    /** How the creature takes a new part: a chomp for a mouth, a few steps for legs, a cheer for the rest. */
    private static dev.primordia.core.anim.EditorMood.Cue cueFor(PartDefinition def) {
        return def.slot().is(PartSlot.MOUTH) ? dev.primordia.core.anim.EditorMood.Cue.NEW_MOUTH : def.slot().is(PartSlot.LEG) ? dev.primordia.core.anim.EditorMood.Cue.NEW_LEGS : dev.primordia.core.anim.EditorMood.Cue.ADDED;
    }

    /** The reaction to a part carried in from the list, held back until it is let go so the body stays still under the mouse. */
    private dev.primordia.core.anim.EditorMood.Cue cueOnRelease;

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
        mouseDragged(mx, my, 0, 0, 0);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1f);
        if (def.slot().kind() == dev.primordia.core.part.PartSlot.Kind.MOUTH) callOut(def.id());
        cueOnRelease = cueFor(def);
        rebuildWidgets();
    }

    // ---- the inspector: whatever is selected -------------------------------------------------------------

    /** Inspector rows are this far apart; the header (name of what's selected) sits at INSPECT_Y. */
    private static final int ROW = 17, INSPECT_Y = 26;

    /**
     * The right column: the creature's name, then the controls for what is selected (a part, a vertebra, or the
     * body and its paint when nothing else is), the creature summary, and Save and Cancel.
     */
    private void buildInspector() {
        int x = rightX, w = rightW;
        EditBox name = new EditBox(font, x, 6, w, 14, Component.literal(Tidepool.tr("editor.name")));
        name.setMaxLength(GenomeEdits.MAX_NAME);
        name.setValue(nameValue);
        name.setResponder(v -> { nameValue = v; draft = GenomeEdits.withName(draft, v); });
        addRenderableWidget(name);

        int half = (w - 4) / 2, by = height - 22;
        saveButton = tb(Component.literal(Tidepool.tr("editor.save")), b -> save()).bounds(x, by, half, 18).primary().build();
        saveButton.active = canSave();
        addRenderableWidget(saveButton);
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.cancel")), b -> onClose()).bounds(x + half + 4, by, half, 18).build());

        if (pen) return;
        if (selected >= draft.parts().size()) selected = draft.parts().size() - 1;
        if (selected >= 0 && isBody(selected)) selected = -1; // a sculpted body is the body, not a part on it
        int before = children().size();
        if (vertebra >= 0) buildVertebraControls(x, w, INSPECT_Y);
        else if (selected >= 0) buildPartControls(x, w, INSPECT_Y);
        else buildBodyControls(x, w, INSPECT_Y);
        fitInspector(new ArrayList<>(children().subList(before, children().size())));
    }

    /** How far the inspector's controls are scrolled up, when they don't all fit (a big GUI scale). */
    private int inspectorScroll;
    /** How many pixels of controls don't fit, or 0. */
    private int inspectorOverflow;
    /** The bottom of the room the controls may use; the summary hides when it's needed for them. */
    private int inspectorBottom;
    private boolean summaryHidden;

    /**
     * On a small screen (a big GUI scale) the controls can run past Save. Then the creature summary gives up its
     * room, and if that isn't enough the controls scroll with the wheel; any that are scrolled out of the column
     * are hidden, so nothing sits under Save or the header.
     */
    private void fitInspector(List<? extends net.minecraft.client.gui.components.events.GuiEventListener> added) {
        List<net.minecraft.client.gui.components.AbstractWidget> rows = new ArrayList<>();
        int bottom = 0;
        for (var c : added) {
            if (c instanceof net.minecraft.client.gui.components.AbstractWidget a && a.getY() > INSPECT_Y) {
                rows.add(a);
                bottom = Math.max(bottom, a.getY() + a.getHeight());
            }
        }
        summaryHidden = bottom > summaryY - 6;
        inspectorBottom = summaryHidden ? height - 26 : summaryY - 6;
        inspectorOverflow = Math.max(0, bottom - inspectorBottom);
        inspectorScroll = Math.max(0, Math.min(inspectorOverflow, inspectorScroll));
        int top = INSPECT_Y + 15;
        for (var a : rows) {
            a.setY(a.getY() - inspectorScroll);
            a.visible = a.getY() >= top && a.getY() + a.getHeight() <= inspectorBottom;
        }
        if (swatchY >= 0) {
            swatchY -= inspectorScroll;
            if (swatchY < top || swatchY + 3 > inspectorBottom) swatchY = -1;
        }
    }

    /** Header arrows that step through the parts (or vertebrae), with the title drawn between them. */
    private void headerArrows(int x, int w, int y, Runnable prev, Runnable next) {
        addRenderableWidget(tb(Component.literal("<"), b -> prev.run()).bounds(x, y, 14, 14).build());
        addRenderableWidget(tb(Component.literal(">"), b -> next.run()).bounds(x + w - 14, y, 14, 14).build());
    }

    /** Place, Shape and Body tabs under a part's header; the open one is lit. */
    private void partTabs(int x, int w, int y) {
        int third = (w - 4) / 3;
        String[] keys = {"editor.tab.place", "editor.tab.shape", "editor.tab.body"};
        for (int i = 0; i < 3; i++) {
            final int tab = i;
            var b = tb(Component.literal(Tidepool.tr(keys[i])), btn -> {
                if (tab == 2) selectBody();
                else shapeTab = tab == 1;
                rebuildWidgets();
            }).bounds(x + i * (third + 2), y, third, 14);
            if (i == (shapeTab ? 1 : 0)) b.primary();
            addRenderableWidget(b.build());
        }
    }

    private void selectBody() {
        selected = -1;
        vertebra = -1;
    }

    private void buildPartControls(int x, int w, int y) {
        PartPlacement p = draft.parts().get(selected);
        headerArrows(x, w, y, () -> stepPart(-1), () -> stepPart(1));
        partTabs(x, w, y + 16);
        int r = y + 34, half = (w - 4) / 2, x2 = x + half + 4;
        if (shapeTab) {
            buildShapeControls(x, x2, half, r, p);
        } else {
            buildPlaceSliders(x, w, r, p);
            addRenderableWidget(new ValueSlider(x, r + 2 * ROW, w, 14, Tidepool.tr("editor.size"), 0.5, 1.5, inHand(p).scale(),
                    v -> String.format(Locale.ROOT, "%.0f%%", v * 100), v -> updateSelected(GenomeEdits.withScale(inHand(current()), v))).resetTo(1));
            addRenderableWidget(Checkbox.builder(Component.literal(Tidepool.tr("editor.mirror")), font)
                    .pos(x, r + 3 * ROW).selected(p.mirror())
                    .onValueChange((cb, v) -> { updateSelected(GenomeEdits.withMirror(current(), v)); rebuildWidgets(); })
                    .build());
            addRenderableWidget(Checkbox.builder(Component.literal(Tidepool.tr("editor.walk")), font)
                    .pos(x2, r + 3 * ROW).selected(walking).onValueChange((cb, v) -> walking = v).build());
        }
        int ar = r + 4 * ROW;
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.duplicate")), b -> duplicateSelected()).bounds(x, ar, half, 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.duplicate.tip")))).build());
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.remove")), b -> removeSelected()).bounds(x2, ar, half, 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.remove.tip")))).build());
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
    private void buildPlaceSliders(int x, int w, int r, PartPlacement p) {
        PartDefinition def = defOf(p);
        var hold = PartDrag.hold(lastDrawn, selected);
        boolean face = def != null && p.seg() >= 0.8 && (def.slot().is(PartSlot.EYES) || def.slot().is(PartSlot.MOUTH));
        if (face || hold == dev.primordia.core.look.CreatureLook.Hold.SOCKET) {
            double max = 0.35;
            addRenderableWidget(new ValueSlider(x, r, w, 14, Tidepool.tr("editor.across"), -max, max, p.offset().x(), EditorScreen::pixels,
                    v -> { PartPlacement c = inHand(current()); updateSelected(PartDrag.withOffset(c, new Vec3(v, c.offset().y(), c.offset().z()))); }).resetTo(0));
            addRenderableWidget(new ValueSlider(x, r + ROW, w, 14, Tidepool.tr("editor.height"), -max, max, p.offset().y(), EditorScreen::pixels,
                    v -> { PartPlacement c = inHand(current()); updateSelected(PartDrag.withOffset(c, new Vec3(c.offset().x(), v, c.offset().z()))); }).resetTo(0));
            return;
        }
        ValueSlider along = new ValueSlider(x, r, w, 14, Tidepool.tr("editor.position"), 0, 1, p.seg(),
                v -> v < 0.08 ? Tidepool.tr("editor.tail") : v > 0.92 ? Tidepool.tr("editor.head") : String.format(Locale.ROOT, "%.0f%%", v * 100),
                v -> updateSelected(GenomeEdits.withSeg(current(), v)));
        ValueSlider around = new ValueSlider(x, r + ROW, w, 14, Tidepool.tr("editor.angle"), 0, 360, p.angleDeg(),
                v -> angleName(v), v -> updateSelected(GenomeEdits.withAngle(current(), v)));
        boolean fixed = hold == dev.primordia.core.look.CreatureLook.Hold.FIXED;
        along.active = !fixed;
        around.active = !fixed && !(def != null && def.slot().is(PartSlot.LEG));
        addRenderableWidget(along);
        addRenderableWidget(around);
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
        draft = g;
        selected = draft.parts().size() - 1;
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PLACE.get(), 1.15f);
        mood.react(dev.primordia.core.anim.EditorMood.Cue.ADDED);
        rebuildWidgets();
    }

    private void removeSelected() {
        if (selected < 0 || selected >= draft.parts().size()) return;
        history.record(draft);
        pressSnapshot = null;
        draft = GenomeEdits.removePart(draft, selected);
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_REMOVE.get(), 1f);
        mood.react(dev.primordia.core.anim.EditorMood.Cue.REMOVED);
        selected = Math.min(selected, draft.parts().size() - 1);
        rebuildWidgets();
    }

    /** Length, width, and either the joint bend (legs, arms) or a free turn in three axes (everything else). */
    private void buildShapeControls(int x, int x2, int half, int y, PartPlacement p) {
        PartDefinition def = defOf(p);
        boolean limb = def != null && (def.slot().is(PartSlot.LEG) || def.slot().is(PartSlot.ARM));
        PartShape sh = p.shape();
        addRenderableWidget(new ValueSlider(x, y, half, 14, Tidepool.tr(limb ? "editor.shape.length" : "editor.shape.stretch"), PartShape.MIN_LENGTH, PartShape.MAX_LENGTH, sh.length(),
                EditorScreen::percent, v -> updateShape(current().shape().withLength(v))).resetTo(1));
        addRenderableWidget(new ValueSlider(x2, y, half, 14, Tidepool.tr(limb ? "editor.shape.thickness" : "editor.shape.width"), PartShape.MIN_WIDTH, PartShape.MAX_WIDTH, sh.width(),
                EditorScreen::percent, v -> updateShape(current().shape().withWidth(v))).resetTo(1));
        int resetX, resetY;
        if (limb) {
            boolean leg = def.slot().is(PartSlot.LEG);
            addRenderableWidget(new ValueSlider(x, y + ROW, half, 14, Tidepool.tr(leg ? "editor.shape.knee" : "editor.shape.elbow"), -PartShape.MAX_BEND, PartShape.MAX_BEND, sh.bend(),
                    v -> Math.abs(v) < 0.05 ? Tidepool.tr("editor.shape.normal")
                            : v < 0 ? Tidepool.tr(leg ? "editor.shape.back" : "editor.shape.open", percent(-v)) : Tidepool.tr("editor.shape.bent", percent(v)),
                    v -> updateShape(current().shape().withBend(v))).resetTo(0));
            resetX = x2;
            resetY = y + ROW;
        } else {
            addRenderableWidget(new ValueSlider(x, y + ROW, half, 14, Tidepool.tr("editor.shape.tilt"), -PartShape.MAX_TURN, PartShape.MAX_TURN, sh.pitch(),
                    EditorScreen::degrees, v -> updateShape(current().shape().withPitch(v))).resetTo(0));
            addRenderableWidget(new ValueSlider(x2, y + ROW, half, 14, Tidepool.tr("editor.shape.twist"), -PartShape.MAX_TURN, PartShape.MAX_TURN, sh.yaw(),
                    EditorScreen::degrees, v -> updateShape(current().shape().withYaw(v))).resetTo(0));
            addRenderableWidget(new ValueSlider(x, y + 2 * ROW, half, 14, Tidepool.tr("editor.shape.lean"), -PartShape.MAX_TURN, PartShape.MAX_TURN, sh.roll(),
                    EditorScreen::degrees, v -> updateShape(current().shape().withRoll(v))).resetTo(0));
            resetX = x2;
            resetY = y + 2 * ROW;
        }
        Button reset = tb(Component.literal(Tidepool.tr("editor.shape.reset")), b -> {
                    history.record(draft);
                    pressSnapshot = null;
                    updateSelected(GenomeEdits.resetShape(current()));
                    rebuildWidgets();
                }).bounds(resetX, resetY, half, 14).build();
        reset.active = !sh.isDefault();
        addRenderableWidget(reset);
    }

    /** Thickness, bend and position of the selected vertebra, and adding or removing vertebrae. */
    private void buildVertebraControls(int x, int w, int y) {
        List<SpineSegment> segs = draft.segments();
        vertebra = Math.max(0, Math.min(vertebra, segs.size() - 1));
        SpineSegment v = segs.get(vertebra);
        int half = (w - 4) / 2, x2 = x + half + 4, n = segs.size();
        headerArrows(x, w, y, () -> { vertebra = (vertebra + n - 1) % n; rebuildWidgets(); }, () -> { vertebra = (vertebra + 1) % n; rebuildWidgets(); });
        int r = y + 18;
        boolean end = vertebra == 0 || vertebra == n - 1;
        final int idx = vertebra;
        if (!end) {
            addRenderableWidget(new ValueSlider(x, r, w, 14, Tidepool.tr("editor.vert.position"), 0, 1, v.t(),
                    t -> String.format(Locale.ROOT, "%.0f%%", t * 100), t -> draft = GenomeEdits.moveVertebra(draft, idx, t)));
            r += ROW;
        }
        addRenderableWidget(new ValueSlider(x, r, w, 14, Tidepool.tr("editor.vert.thickness"), GenomeEdits.MIN_RADIUS, GenomeEdits.MAX_RADIUS, v.radius(),
                rr -> String.format(Locale.ROOT, "%.2f", rr), rr -> draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.sizeVertebra(draft, idx, rr))));
        addRenderableWidget(new ValueSlider(x, r + ROW, w, 14, Tidepool.tr("editor.vert.bend"), -GenomeEdits.MAX_PITCH, GenomeEdits.MAX_PITCH, v.pitchDeg(),
                a -> Math.abs(a) < 2 ? Tidepool.tr("editor.vert.straight")
                        : Tidepool.tr(a > 0 ? "editor.vert.up" : "editor.vert.down", String.format(Locale.ROOT, "%.0f", Math.abs(a) / 4)),
                a -> draft = GenomeEdits.bendVertebra(draft, idx, a)).resetTo(0));
        addRenderableWidget(new ValueSlider(x, r + 2 * ROW, w, 14, Tidepool.tr("editor.vert.depth"),
                dev.primordia.core.genome.SpineSegment.MIN_DEPTH, dev.primordia.core.genome.SpineSegment.MAX_DEPTH, v.depth(),
                d -> Math.abs(d - 1) < 0.03 ? Tidepool.tr("editor.vert.depth.even") : Tidepool.tr(d > 1 ? "editor.vert.depth.tall" : "editor.vert.depth.flat", percent(d)),
                d -> draft = GenomeEdits.deepenVertebra(draft, idx, d)).resetTo(1));
        int ar = r + 3 * ROW;
        Button add = tb(Component.literal(Tidepool.tr("editor.vert.add")), b -> {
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
                }).bounds(x, ar, half, 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.vert.add.tip"))))
                .build();
        add.active = segs.size() < GenomeEdits.MAX_VERTEBRAE;
        addRenderableWidget(add);
        Button remove = tb(Component.literal(Tidepool.tr("editor.vert.remove")), b -> removeVertebra()).bounds(x2, ar, half, 14).build();
        remove.active = !end;
        addRenderableWidget(remove);
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.tab.body")), b -> { selectBody(); rebuildWidgets(); }).bounds(x, ar + ROW, w, 14).build());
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
        rebuildWidgets();
    }

    private void updateShape(PartShape sh) {
        updateSelected(current().withShape(sh));
    }

    private static String percent(double v) { return String.format(Locale.ROOT, "%.0f%%", v * 100); }

    private static String degrees(double v) { return String.format(Locale.ROOT, "%+.0f\u00B0", v); }

    /** The body: its length, thickness and build, and its paint (when no part or vertebra is selected). */
    private void buildBodyControls(int x, int w, int y) {
        int r = y + 16;
        addRenderableWidget(new ValueSlider(x, r, w, 14, Tidepool.tr("editor.length"), GenomeEdits.MIN_LENGTH, GenomeEdits.MAX_LENGTH,
                draft.spineLength(), v -> String.format(Locale.ROOT, "%.1f", v),
                v -> draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.reshape(draft, v, draft.maxRadius()))));
        addRenderableWidget(new ValueSlider(x, r + ROW, w, 14, Tidepool.tr("editor.thickness"), GenomeEdits.MIN_RADIUS, GenomeEdits.MAX_RADIUS,
                draft.maxRadius(), v -> String.format(Locale.ROOT, "%.2f", v),
                v -> draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.reshape(draft, draft.spineLength(), v))));
        // The body it wears; the button opens the gallery to swap it.
        if (!swimEditor()) {
            String name = Tidepool.tr("editor.body_row", bodyName(dev.primordia.core.part.HomeBodies.body(draft)));
            var row = tb(Component.literal(Tidepool.fit(font, name, w - 8)), b -> showBodies(!bodiesOpen)).bounds(x, r + 2 * ROW, w, 14)
                    .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.bodies.tip"))));
            if (bodiesOpen) row.primary();
            addRenderableWidget(row.build());
            r += ROW;
        }
        // Ready outlines for the back: one heavy mass and thin ends read best (see SpineEdits.Shape).
        var shapeNow = dev.primordia.core.genome.SpineEdits.shapeOf(draft);
        var shapeNext = dev.primordia.core.genome.SpineEdits.nextShape(draft);
        String shapeName = Tidepool.tr("editor.shape." + (shapeNow == null ? "own" : shapeNow.name().toLowerCase(Locale.ROOT)));
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.shape", shapeName)), b -> {
                    Genome g = dev.primordia.core.genome.SpineEdits.shape(draft, shapeNext);
                    if (g == draft) return;
                    history.record(draft);
                    pressSnapshot = null; // recorded here, so the click doesn't record it again
                    draft = g;
                    ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_TICK.get(), 1.1f);
                    rebuildWidgets();
                }).bounds(x, r + 2 * ROW, w, 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.shape.tip",
                        Tidepool.tr("editor.shape." + shapeNext.name().toLowerCase(Locale.ROOT)))))).build());
        r += ROW;
        // The body build: how deep the torso is against its width, and the head's own width and height.
        BodyBuild build = draft.build();
        addRenderableWidget(new ValueSlider(x, r + 2 * ROW, w, 14, Tidepool.tr("editor.depth"), BodyBuild.MIN_DEPTH, BodyBuild.MAX_DEPTH,
                build.depth(), EditorScreen::percent, v -> draft = draft.withBuild(draft.build().withDepth(v))).resetTo(1));
        int halfB = (w - 4) / 2;
        addRenderableWidget(new ValueSlider(x, r + 3 * ROW, halfB, 14, Tidepool.tr("editor.head_wide"), BodyBuild.MIN_HEAD, BodyBuild.MAX_HEAD,
                build.headWide(), EditorScreen::percent, v -> draft = draft.withBuild(draft.build().withHeadWide(v))).resetTo(1));
        addRenderableWidget(new ValueSlider(x + halfB + 4, r + 3 * ROW, halfB, 14, Tidepool.tr("editor.head_tall"), BodyBuild.MIN_HEAD, BodyBuild.MAX_HEAD,
                build.headTall(), EditorScreen::percent, v -> draft = draft.withBuild(draft.build().withHeadTall(v))).resetTo(1));

        // Paint: each button opens the picker; "Wear its colours" once you know a species' whole body.
        int py = r + 4 * ROW + 2;
        var worn = wearable();
        int cols = worn.isEmpty() ? 3 : 4;
        int third = (w - 2 * (cols - 1)) / cols;
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            addRenderableWidget(tb(Component.literal(Tidepool.tr(PAINT_KEYS[i])), b -> openPaint(slot)).bounds(x + i * (third + 2), py, third, 14)
                    .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.paint.tip")))).build());
        }
        if (!worn.isEmpty()) {
            Button wear = tb(Component.literal(Tidepool.tr("editor.paint.wear")), b -> wearNext(worn)).bounds(x + 3 * third + 6, py, third, 14).build();
            wear.setTooltip(Tooltip.create(Component.literal(
                    Tidepool.tr("editor.paint.wear.tip", String.join(", ", worn.stream().map(Genome::name).toList())))));
            addRenderableWidget(wear);
        }
        swatchY = py + 15;
        swatchCols = cols;
    }

    private int swatchCols = 3;

    /** Swaps the body for another (null: the classic built one), as one undo step. */
    private void wearBody(String bodyId) {
        Genome g = dev.primordia.core.part.HomeBodies.wear(draft, bodyId, PartDataLoader.INSTANCE);
        if (g.equals(draft)) return;
        history.record(draft);
        pressSnapshot = null; // recorded here, so the click doesn't record it again
        draft = g;
        selected = -1;
        mood.react(dev.primordia.core.anim.EditorMood.Cue.ADDED);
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
        mood.react(dev.primordia.core.anim.EditorMood.Cue.PAINTED);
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
        draft = g;
        selected = Math.max(0, Math.min(selectAfter, draft.parts().size() - 1));
        ui(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.2f);
        rebuildWidgets();
    }

    /** Split the selected pair into two parts, or join the selected part and the one facing it into a pair. */
    private void splitOrJoin() {
        if (selected < 0) return;
        if (current().mirror()) pairEdit(g -> dev.primordia.core.genome.PairEdits.splitPair(g, selected), selected);
        else pairEdit(g -> dev.primordia.core.genome.PairEdits.joinPair(g, selected), dev.primordia.core.genome.PairEdits.indexAfterJoin(draft, selected));
    }

    private void updateSelected(PartPlacement p) {
        draft = GenomeEdits.setPart(draft, selected, p);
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
        for (int i = 0; i < worn.size(); i++) if (worn.get(i).paint().equals(draft.paint())) idx = i;
        draft = GenomeEdits.withPaint(draft, worn.get((idx + 1) % worn.size()).paint());
        ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_PAINT.get(), 1.2f);
        mood.react(dev.primordia.core.anim.EditorMood.Cue.PAINTED);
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
        return !draft.equals(original) && problems().isEmpty();
    }

    private void save() {
        if (!canSave()) return;
        PacketDistributor.sendToServer(new SaveGenomePayload(target.getId(), draft));
        leave();
    }

    @Override
    public void tick() {
        super.tick();
        // Keep the Save button's state current as the draft changes.
        if (saveButton != null) saveButton.active = canSave();
        // The problems chip follows the draft; rebuilt between presses, never in the middle of a drag or typing.
        if (problemsButton != null && !mouseHeld && !(getFocused() instanceof EditBox) && problems().size() != problemsShown) rebuildWidgets();
        // Wheel and arrow-key nudges don't rebuild the screen, so keep Undo and Redo current here.
        if (undoButton != null) undoButton.active = history.canUndo();
        if (redoButton != null) redoButton.active = history.canRedo();
        if (!target.isAlive()) leave();
    }

    // ---- drawing -----------------------------------------------------------------------------------------

    /** Tidepool chrome: a scrim, the palette and inspector panels and the preview well, under the widgets. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        // Three pools side by side; the rims run off the screen edges so the content keeps clear of them.
        T.panel(g, -4, -4, leftW + 20, height + 8);
        T.panel(g, leftW + 17, -4, rightX - 9 - (leftW + 17), height + 8);
        T.panel(g, rightX - 9, -4, width - rightX + 13, height + 8);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderMouseX = mouseX;
        renderMouseY = mouseY;
        if (confirmLeave || paintSlot >= 0) {
            renderModal(g, mouseX, mouseY, partialTick);
            return;
        }
        thumbs.frame(g, draft);
        super.render(g, mouseX, mouseY, partialTick);
        if (!listHeading.isEmpty()) T.heading(g, font, Tidepool.fit(font, listHeading, leftW), 8, 8, 0);
        int tcx = (prevX0 + prevX1) / 2;
        T.titlePlate(g, font, Tidepool.fit(font, draft.name(), prevX1 - prevX0 - 40), tcx, 7);

        if (restoredAt > 0 && Util.getMillis() - restoredAt < RESTORED_NOTE_MS) {
            Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("editor.restored"), prevX1 - prevX0 - 8), (prevX0 + prevX1) / 2, prevY0 + 20, T.dna(), true);
        }
        if (emptyListY >= 0) g.drawString(font, Tidepool.fit(font, Tidepool.tr("editor.no_match"), leftW + 8 - emptyListX), emptyListX, emptyListY, T.muted(), false);
        // Preview creature.
        renderPreview(g);
        renderInspectorHeader(g);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        if (pen) {
            g.drawString(font, Tidepool.tr("editor.pen.hint"), prevX0 + 4, prevY1 - 20, 0xAAFFFFFF, false);
            g.drawString(font, Tidepool.tr("editor.pen.hint_moves"), prevX0 + 4, prevY1 - 11, 0xAAFFFFFF, false);
        } else {
            renderHandles(g, mouseX, mouseY);
            if (hintsShown()) renderHints(g);
        }
        g.pose().popPose();

        renderPaintSwatches(g);
        if (summaryHidden) pendingTip = null; else renderSummary(g, mouseX, mouseY);
        renderDna(g, mouseX, mouseY);
        if (inspectorOverflow > 0) {
            // A thin scrollbar at the column's edge says there's more below (or above).
            int top = INSPECT_Y + 15, track = inspectorBottom - top;
            int knob = Math.max(8, track * track / (track + inspectorOverflow));
            int ky = top + (track - knob) * inspectorScroll / inspectorOverflow;
            g.fill(width - 4, top, width - 2, inspectorBottom, 0x30000000);
            g.fill(width - 4, ky, width - 2, ky + knob, T.muted());
        }
        renderFooter(g);
        // The toolbar sits over the preview, so draw it again on top of the creature.
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        for (Button b : toolbar) b.render(g, mouseX, mouseY, partialTick);
        if (carried != null) {
            // The part being dragged out of the list floats under the mouse until it reaches the creature.
            thumbs.draw(g, carried, draft, (int) carriedX, (int) carriedY, 22);
        }
        if (pendingTip == null && partList != null && carried == null) pendingTip = partList.hoverTip(mouseX, mouseY);
        if (pendingTip == null && gallery != null) {
            var body = gallery.at(mouseX, mouseY);
            if (body != null) pendingTip = body.tip();
        }
        if (pendingTip == null && !making() && mouseX >= 8 && mouseX < 8 + leftW && mouseY >= DNA_Y && mouseY < DNA_Y + 14)
            pendingTip = Tidepool.tr("editor.dna.tip", ClientState.dna(), Math.max(0, cachedCost), Math.max(0, -cachedCost));
        if (pendingTip != null) g.renderTooltip(font, font.split(Component.literal(pendingTip), 180), mouseX, mouseY);
        g.pose().popPose();
    }

    private static final String[] HINTS = {"editor.hint1", "editor.hint2", "editor.hint_pairs", "editor.hint_view", "editor.hint_list", "editor.hint_keys"};

    /** The how-to card, just above the "?" button, in the preview's lower-left corner. */
    private void renderHints(GuiGraphics g) {
        int w = hintsWidth(), lh = 10;
        List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
        for (String k : HINTS) lines.addAll(font.split(Component.literal("- " + Tidepool.tr(k)), w - 12));
        int h = lines.size() * lh + 10, x = prevX0 + 4, y = prevY1 - 20 - h;
        T.card(g, x, y, w, h);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 6, y + 6 + i * lh, T.text(), false);
    }

    /** The title over the inspector: the part, the vertebra, or "Body". */
    private void renderInspectorHeader(GuiGraphics g) {
        if (pen) return;
        int x = rightX, w = rightW, y = INSPECT_Y + 3;
        String t;
        int colour = T.head();
        if (vertebra >= 0) {
            int n = draft.segments().size();
            t = Tidepool.tr("editor.vert.title", vertebra + 1, n)
                    + (vertebra == 0 ? " " + Tidepool.tr("editor.vert.tail") : vertebra == n - 1 ? " " + Tidepool.tr("editor.vert.head") : "");
            colour = 0xFFA0FFA0;
        } else if (selected >= 0 && selected < draft.parts().size()) {
            int at = 1, of = 0; // the body worn isn't one of the parts
            for (int i = 0; i < draft.parts().size(); i++) if (!isBody(i)) { of++; if (i < selected) at++; }
            t = prettyName(current().partId()) + "  " + at + "/" + of;
        } else {
            T.heading(g, font, Tidepool.tr("editor.body"), x, y - 1, 0);
            if (draft.parts().isEmpty()) Tidepool.centred(g, font, Tidepool.fit(font, Tidepool.tr("editor.add_hint"), prevX1 - prevX0 - 8),
                    (prevX0 + prevX1) / 2, prevY0 + 20, T.muted(), true);
            return;
        }
        Tidepool.centred(g, font, Tidepool.fit(font, t, w - 32), x + w / 2, y, colour, false);
    }

    /**
     * The DNA left once this draft is saved, over the list where it is spent, and what the draft takes or gives back beside
     * it. With a part under the mouse in the list, both are as if it had been added.
     */
    private void renderDna(GuiGraphics g, int mouseX, int mouseY) {
        refresh();
        int x = 8, w = leftW, right = x + w - 5;
        T.card(g, x, DNA_Y, w, 14);
        Tidepool.icon(g, "dna", x + 4, DNA_Y + 2);
        if (making()) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("editor.dna_free"), w - 20), x + 16, DNA_Y + 3, T.dna(), false);
            return;
        }
        var trying = partList == null ? null : partList.partAt(mouseX, mouseY);
        int cost = trying == null ? cachedCost : StatCalculator.editCost(original, GenomeEdits.addPart(draft, trying), PartDataLoader.INSTANCE);
        int left = ClientState.dna() - cost;
        if (cost != 0) {
            String change = (cost > 0 ? "\u2212" : "+") + Math.abs(cost);
            right -= font.width(change);
            g.drawString(font, change, right, DNA_Y + 3, cost > 0 ? T.buttonText(false, true) : T.cardGood(), false);
            right -= 4;
        }
        String text = Tidepool.tr("editor.dna_left", left);
        if (font.width(text) > right - x - 16) text = String.valueOf(left);
        g.drawString(font, text, x + 16, DNA_Y + 3, left < 0 ? Tidepool.BAD : T.dna(), false);
    }

    private void renderPaintSwatches(GuiGraphics g) {
        if (swatchY < 0) return;
        int x = rightX, w = rightW;
        int third = (w - 2 * (swatchCols - 1)) / swatchCols;
        int[] cols = {draft.paint().base(), draft.paint().accent(), draft.paint().detail()};
        for (int i = 0; i < 3; i++) {
            int sx = x + i * (third + 2);
            g.fill(sx, swatchY, sx + third, swatchY + 3, 0xFF000000 | cols[i]);
        }
    }

    private static final String[] STAT_NAMES = {"health", "speed", "attack", "armour", "senses", "jump"};
    private static final double[] STAT_MAX = {60, 0.5, 20, 15, 24, 1.2};
    private static final String[] STAT_FORMAT = {"%.0f", "%.2f", "%.0f", "%.0f", "%.0f", "%.2f"};
    /** Six stat rows, the diet line and the work pips. */
    private static final int STAT_ROW = 9, SUMMARY_H = 6 * STAT_ROW + 22;

    /** The creature at a glance, above Save: a bar per stat (the live change in green or red) and its diet. */
    private void renderSummary(GuiGraphics g, int mouseX, int mouseY) {
        refresh();
        int x = rightX, w = rightW, y = summaryY;
        g.fill(x, y - 4, x + w, y - 3, 0x605FA9A6);
        double[] b = values(originalProfile.stats()), n = values(cachedProfile.stats());
        // Spore's part preview: with a part under the mouse in the list, the bars show what adding it would change.
        var trying = partList == null || paintSlot >= 0 ? null : partList.partAt(mouseX, mouseY);
        if (trying != null) {
            if (tryFor != draft || !trying.id().equals(tryId)) {
                tryFor = draft;
                tryId = trying.id();
                tryStats = values(StatCalculator.profile(GenomeEdits.addPart(draft, trying), PartDataLoader.INSTANCE).stats());
            }
            b = n;
            n = tryStats;
        }
        int[] colours = {Tidepool.HEALTH, Tidepool.SPEED, Tidepool.ATTACK, Tidepool.ARMOUR, Tidepool.SENSES, Tidepool.JUMP};
        String tip = null;
        for (int i = 0; i < 6; i++) {
            int ry = y + i * STAT_ROW;
            Tidepool.icon(g, STAT_NAMES[i], x, ry - 1);
            double was = Math.min(1, b[i] / STAT_MAX[i]), is = Math.min(1, n[i] / STAT_MAX[i]);
            T.bar(g, x + 12, ry + 1, w - 12, was, colours[i], is - was);
            if (mouseX >= x && mouseX < x + w && mouseY >= ry - 1 && mouseY < ry - 1 + STAT_ROW) {
                String fmt = STAT_FORMAT[i];
                tip = Tidepool.tr("editor.stat.tip", Tidepool.tr("stat." + STAT_NAMES[i]),
                        String.format(Locale.ROOT, fmt, b[i]), String.format(Locale.ROOT, fmt, n[i]));
                tip += statSources(i, fmt);
            }
        }
        int dy = y + 6 * STAT_ROW + 1;
        dev.primordia.core.progress.Diet diet = dev.primordia.core.progress.Diet.of(draft, PartDataLoader.INSTANCE);
        String line = Tidepool.tr("editor.diet." + diet.id());
        int ab = cachedProfile.abilities().size();
        if (ab > 0) line += "  \u00B7 " + Tidepool.tr(ab == 1 ? "editor.ability_one" : "editor.abilities", ab);
        var traits = dev.primordia.core.part.BodyTraits.of(draft, PartDataLoader.INSTANCE);
        if (!traits.isEmpty()) line += "  \u00B7 " + Tidepool.tr(traits.size() == 1 ? "editor.trait_one" : "editor.traits", traits.size());
        g.drawString(font, Tidepool.fit(font, line, w), x, dy, diet == dev.primordia.core.progress.Diet.NONE ? Tidepool.BAD : T.text(), false);
        if ((ab > 0 || !traits.isEmpty()) && mouseX >= x && mouseX < x + w && mouseY >= dy - 1 && mouseY < dy + 9) {
            List<String> lines = new ArrayList<>();
            if (ab > 0) lines.add(String.join(", ", cachedProfile.abilities().stream().map(EditorScreen::prettyName).sorted().toList()));
            for (var t : traits) lines.add(Tidepool.tr("trait." + t.id()) + ": " + Tidepool.tr("trait." + t.id() + ".tip"));
            tip = String.join("\n", lines);
        }
        // What this body would be good at: your kin take your body, so it decides what your tribe is good at later.
        var rated = dev.primordia.neoforge.client.ui.WorkPips.of(draft);
        int px = x, py = dy + 11;
        for (var r : dev.primordia.core.nest.NestRoles.best(rated, Math.max(1, (w + 6) / (11 + dev.primordia.neoforge.client.ui.WorkPips.W + 6)))) {
            Tidepool.icon(g, "role_" + r.role(), px, py - 1);
            dev.primordia.neoforge.client.ui.WorkPips.draw(g, r.pips(), px + 11, py + 1, dev.primordia.neoforge.client.ui.WorkPips.ON,
                    dev.primordia.neoforge.client.ui.WorkPips.OFF);
            px += 11 + dev.primordia.neoforge.client.ui.WorkPips.W + 6;
        }
        if (mouseX >= x && mouseX < x + w && mouseY >= py - 1 && mouseY < py + 9) {
            List<String> lines = new ArrayList<>();
            lines.add(Tidepool.tr("work.good_at"));
            for (var r : rated.values()) lines.add(dev.primordia.neoforge.client.ui.WorkPips.name(r.role()) + ": "
                    + (r.pips() == 0 ? Tidepool.tr("work.cant." + r.role()) : Tidepool.tr("of", r.pips(), dev.primordia.core.nest.NestRoles.MAX_PIPS)));
            lines.add(Tidepool.tr("work.tip.kin"));
            tip = String.join("\n", lines);
        }
        pendingTip = tip;
    }

    /** The stats the body would have with the part under the mouse in the list added, and what they were worked out for. */
    private Genome tryFor;
    private String tryId;
    private double[] tryStats;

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

    /** A tooltip to draw last, over everything (set while drawing the summary). */
    private String pendingTip;

    /** Under the preview: the complexity meter, what saving costs against the DNA you have, and the problems chip. */
    private void renderFooter(GuiGraphics g) {
        if (pen) return;
        refresh();
        int x = prevX0, y = footerY;
        int right = problemsButton != null && !problemsButton.getMessage().getString().isEmpty() ? problemsButton.getX() - 4 : prevX1;
        int cap = ClientState.context().complexityCap(), now = cachedProfile.complexity();
        String ct = now + "/" + cap;
        int barW = Math.max(16, right - (x + 12) - font.width(ct) - 4);
        Tidepool.icon(g, "complexity", x, y);
        T.bar(g, x + 12, y + 2, barW, Math.min(1, now / (double) Math.max(1, cap)), now > cap ? Tidepool.BAD : T.head());
        g.drawString(font, ct, x + 12 + barW + 4, y + 1, now > cap ? Tidepool.BAD : T.text(), false);
        int cy = y + 11;
        Tidepool.icon(g, "dna", x, cy - 1);
        String cost = making() ? Tidepool.tr("editor.species_free", dev.primordia.core.voyage.SpeciesMaking.MADE) : draft.equals(original) ? Tidepool.tr("editor.no_change")
                : Tidepool.tr(cachedCost < 0 ? "editor.refund" : "editor.cost", Math.abs(cachedCost));
        g.drawString(font, Tidepool.fit(font, cost, prevX1 - x - 12), x + 12, cy, cachedCost > ClientState.dna() ? Tidepool.BAD : T.dna(), false);
    }

    // ---- problems -----------------------------------------------------------------------------------------

    private Button problemsButton;
    private boolean showProblems;
    /** How many problems the chip was built for. */
    private int problemsShown;

    /** "2 problems" at the footer's right when something blocks Save; open, it lists them over the preview. */
    private void buildFooter() {
        problemsButton = null;
        if (pen) return;
        List<GenomeValidator.Violation> list = problems();
        problemsShown = list.size();
        if (list.isEmpty()) {
            showProblems = false;
            // An empty, hidden button: tick() rebuilds once problems appear.
            problemsButton = Button.builder(Component.empty(), b -> {}).bounds(0, 0, 0, 0).build();
            problemsButton.visible = false;
            return;
        }
        String label = list.size() == 1 ? Tidepool.tr("editor.problem") : Tidepool.tr("editor.problems", list.size());
        int w = font.width(label) + 12;
        problemsButton = tb(Component.literal(label), b -> { showProblems = !showProblems; rebuildWidgets(); })
                .bounds(prevX1 - w, footerY - 1, w, 12).build();
        addRenderableWidget(problemsButton);
        if (!showProblems) return;
        int rows = Math.min(list.size(), 5), y = prevY1 - 2 - rows * 13;
        for (int i = 0; i < rows; i++) {
            var v = list.get(i);
            String text = Tidepool.fit(font, readable(v.message()), prevX1 - prevX0 - 14);
            Button line = tb(Component.literal(text), b -> {
                        showProblems = false;
                        if (v.part() >= 0 && v.part() < draft.parts().size()) { selected = v.part(); vertebra = -1; shapeTab = false; }
                        rebuildWidgets();
                    }).bounds(prevX0 + 4, y + i * 13, prevX1 - prevX0 - 8, 12)
                    .tooltip(Tooltip.create(Component.literal(Tidepool.tr(v.part() >= 0 ? "editor.problem.go" : "editor.problem.close")))).build();
            addRenderableWidget(line);
            toolbar.add(line);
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
        double[] gaze = dev.primordia.core.anim.EditorMood.gaze(mx - h[0], my - h[1], r[0] - h[0], r[1] - h[1], u[0] - h[0], u[1] - h[1]);
        mood.look(gaze[0], gaze[1], dt);
    }

    private static double[] values(Stats s) {
        return new double[]{s.health(), s.speed(), s.attack(), s.defence(), s.perception(), s.jump()};
    }

    private void renderPreview(GuiGraphics g) {
        if (rig == null || rigFor != draft) {
            rig = new CreatureRig(draft, PartDataLoader.INSTANCE);
            rigFor = draft;
        }
        long now = Util.getNanos();
        double dt = Math.min(0.1, (now - lastNanos) / 1e9);
        lastNanos = now;
        // The camera eases: it closes half the gap to its target every 1/20 s.
        double ease = 1 - Math.pow(0.5, dt * 20);
        zoom += (float) ((zoomTarget - zoom) * ease);
        focus = focus.add(focusTarget.sub(focus).scale(ease));
        // Hold the body still while something is being dragged, so it doesn't walk out from under the mouse.
        boolean holding = drag != Drag.NONE && drag != Drag.ORBIT;
        boolean still = holding || aiming();
        if (!still) animTime += dt;
        mood.update(dt, holding);
        long seed = draft.id().getMostSignificantBits() ^ draft.id().getLeastSignificantBits();
        double time = animTime;
        CreatureRig.Motion motion;
        if (pen) {
            Stats st = StatCalculator.profile(draft, PartDataLoader.INSTANCE).stats();
            int fwd = (held.contains(GLFW.GLFW_KEY_W) || held.contains(GLFW.GLFW_KEY_UP) || padFwd > 0 ? 1 : 0)
                    - (held.contains(GLFW.GLFW_KEY_S) || held.contains(GLFW.GLFW_KEY_DOWN) || padFwd < 0 ? 1 : 0);
            int turn = (held.contains(GLFW.GLFW_KEY_A) || held.contains(GLFW.GLFW_KEY_LEFT) || padTurn > 0 ? 1 : 0)
                    - (held.contains(GLFW.GLFW_KEY_D) || held.contains(GLFW.GLFW_KEY_RIGHT) || padTurn < 0 ? 1 : 0);
            double v = Math.max(0.02, st.speed()) * TestPen.BLOCKS_PER_SPEED;
            penState.update(dt, fwd, turn, held.contains(GLFW.GLFW_KEY_SPACE) || padJump, st.speed(), st.jump(), rig.plan().frequency(v));
            if (penState.moving || penState.airborne()) mood.wake();
            motion = new CreatureRig.Motion(penState.cycle, time, -0.35 * penState.turnRate, penState.moving ? 1 : 0,
                    1, penState.airborne() ? 1 : 0, 0, 0, 0, 0);
            mood.look(0, 0, dt);
        } else {
            // New legs get tried out: a few steps on the spot even with Walk off.
            double stepping = walking ? 1 : mood.stepping();
            if (stepping > 0 && !still) walkPhase += rig.plan().frequency(1.5) * dt;
            motion = new CreatureRig.Motion(walkPhase, time, 0, stepping);
            watchCursor(dt);
        }
        Life life = mood.life(seed);
        motion = motion.withLife(life);
        // Spore's paint preview: a colour scheme under the mouse shows on the creature before it is clicked.
        Genome shown = draft;
        if (paintSlot >= 0) for (HideChip chip : hideChips) if (chip.isMouseOver(renderMouseX, renderMouseY)) shown = GenomeEdits.withPaint(draft, chip.paint());
        // So does a body under the mouse in the gallery.
        CreatureRig shownRig = rig;
        var body = gallery == null || pen || confirmLeave || drag != Drag.NONE ? null : gallery.at(renderMouseX, renderMouseY);
        trying = body != null && !java.util.Objects.equals(body.id(), dev.primordia.core.part.HomeBodies.body(draft));
        if (trying) {
            shown = dev.primordia.core.part.HomeBodies.wear(draft, body.id(), PartDataLoader.INSTANCE);
            if (tryRig == null || !shown.equals(tryRigFor)) tryRig = new CreatureRig(tryRigFor = shown, PartDataLoader.INSTANCE);
            shownRig = tryRig;
        }
        CreatureRig.Pose pose = shownRig.pose(motion, CreatureRig.FLAT);
        var look = dev.primordia.neoforge.client.look.CreatureLooks.get(shown, shownRig);
        BodyMesher.Built drawn = BodyMesher.built(shown, PartDataLoader.INSTANCE, shownRig, pose, motion, mood.attack(), look.look(),
                new dev.primordia.core.look.FaceInput(mood.lookYaw(), mood.lookPitch(), seed, false, life.happy() > 0.3));
        List<OrientedBox> boxes = drawn.boxes();

        int cx = (prevX0 + prevX1) / 2, cy = (prevY0 + prevY1) / 2;
        double size = Math.max(draft.spineLength() + 0.6, Math.max(rig.bodyHeight() + draft.maxRadius() * 2, rig.longNeck() ? rig.top() + 0.2 : 0) + 0.4);
        if (pen) size *= 2.2;
        float scale = (float) (Math.min(prevX1 - prevX0, prevY1 - prevY0) * 0.8 / size) * zoom;

        g.enableScissor(prevX0, prevY0, prevX1, prevY1);
        // The silhouette: the creature flat and dark on a pale ground, to judge its outline alone.
        if (silhouette) g.fill(prevX0, prevY0, prevX1, prevY1, SILHOUETTE_GROUND);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.translate(0, -(rig.bodyHeight() + draft.maxRadius()) / 2, 0);
        ps.scale(-1, 1, 1);
        if (!pen) ps.translate(-focus.x(), -focus.y(), -focus.z());
        if (pen) {
            renderPenFloor(g, ps);
            ps.translate(0, penState.y, 0);
            ps.mulPose(Axis.YP.rotation((float) penState.heading));
        } else if (!trying) { // what can be taken hold of is always the draft's
            view = new Matrix4f(ps.last().pose());
            lastAtlas = look.look() == null ? null : look.look().atlas();
            lastBoxes = boxes;
            lastDrawn = drawn;
            lastPose = pose;
            bodyBoxes = look.look() != null ? look.look().bodyBoxes() : pose.spine().size() - 1;
        }

        Lighting.setupForEntityInInventory();
        var buffers = g.bufferSource();
        PoseStack.Pose last = ps.last();
        if (silhouette) drawSilhouette(boxes, look, buffers, last);
        else CreatureRenderer.drawLook(boxes, shown, look, last, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        if (!pen && !trying && !confirmLeave && paintSlot < 0 && !silhouette) highlightParts(drawn, look, buffers, last);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
        g.disableScissor();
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

    /** Every box in one dark colour, cut out as the skin is, so only the outline reads. */
    private void drawSilhouette(List<OrientedBox> boxes, dev.primordia.neoforge.client.look.CreatureLooks.Entry look,
                                net.minecraft.client.renderer.MultiBufferSource buffers, PoseStack.Pose last) {
        VertexConsumer plain = buffers.getBuffer(RenderType.entityCutoutNoCull(CreatureRenderer.SKIN));
        for (OrientedBox b : boxes) if (b.skin() == null) CreatureRenderer.drawBox(plain, last, b, SILHOUETTE_INK, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        VertexConsumer skinned = buffers.getBuffer(RenderType.entityCutoutNoCull(look.atlas()));
        for (OrientedBox b : boxes) if (b.skin() != null) CreatureRenderer.drawSkinned(skinned, last, b, look.width(), look.height(), LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, SILHOUETTE_INK);
    }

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
        if (sel < 0 && hov < 0) return;
        List<OrientedBox> boxes = new ArrayList<>();
        List<Integer> colours = new ArrayList<>();
        for (int i = bodyBoxes; i < drawn.boxes().size(); i++) {
            int owner = drawn.owners().get(i);
            if (owner < 0 || owner >= draft.parts().size()) continue;
            int colour = owner == sel ? SELECTED_GLOW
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

    private static final int SELECTED_GLOW = 0x60FFD040, HOVER_GLOW = 0x60FFFFFF;
    private static final double GLOW_GAP = 0.005;

    /** Back to the starting angle, zoom and centre (middle-click, or double-click empty space). */
    private void resetView() {
        yaw = YAW;
        pitch = PITCH;
        zoomTarget = 1;
        focusTarget = Vec3.ZERO;
    }

    /** The middle of the body in rig space: where the view centres when focus is zero. */
    private Vec3 bodyMiddle() {
        return new Vec3(0, (rig.bodyHeight() + draft.maxRadius()) / 2, 0);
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
        if (mid == null || target.sub(focusTarget).length() < 0.05) {
            focusTarget = Vec3.ZERO;
            zoomTarget = 1;
        } else {
            focusTarget = target;
            zoomTarget = Math.max(zoomTarget, 2f);
        }
    }

    /** Esc while the mouse is down: put back what this press changed (a drag in the preview, a slider) and stop it. */
    private void cancelPress() {
        drag = Drag.NONE;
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
        return mx >= prevX0 && mx < prevX1 && my >= prevY0 && my < prevY1;
    }

    // ---- direct manipulation ------------------------------------------------------------------------------

    /** Rig space to screen. */
    private double[] toScreen(Vec3 v) {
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
    private static final int REACH = 2;

    /** The drawn box under the mouse, or one of a part just beside it, or -1. */
    private int boxAt(double mx, double my) {
        EditorGeometry.Hit hit = pick(mx, my, false);
        if (hit != null) return hit.box();
        for (int k = 0; k < 8; k++) {
            double a = Math.PI * k / 4;
            hit = pick(mx + REACH * Math.cos(a), my + REACH * Math.sin(a), false);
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
        if (selected < 0 || selected >= draft.parts().size() || lastPose == null || view == null) return null;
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
        return near(p, mx, my, 5);
    }

    private static boolean near(double[] p, double mx, double my, double reach) {
        return p != null && Math.abs(p[0] - mx) <= reach && Math.abs(p[1] - my) <= reach;
    }

    /** Whether the mouse is on a handle of the spine: anywhere near it, but over a part only on the handle itself, so the part can be taken. */
    private boolean onSpine(double[] p, double mx, double my) {
        return near(p, mx, my) && (near(p, mx, my, 3) || ownerAt(mx, my) < 0);
    }

    /** Whether the mouse is on a handle of the selected part: anywhere near it, but over another part only on the handle itself. */
    private boolean onOwn(double[] p, double mx, double my) {
        if (!near(p, mx, my)) return false;
        if (near(p, mx, my, 3)) return true;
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
            g.drawCenteredString(font, note, (prevX0 + prevX1) / 2, prevY0 + 38, alpha << 24 | 0xFFE0A0);
        }
        if (view == null || trying) return;
        double mx = mouseNow()[0], my = mouseNow()[1];
        g.enableScissor(prevX0, prevY0, prevX1, prevY1);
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
        g.disableScissor();
        if (drag == Drag.PART && snap != null && snap.snapped()) {
            String label = snapLabel(snap.along() != null ? snap.along() : snap.around());
            g.drawString(font, label, mouseX + 8, mouseY - 4, 0xFF9FE8FF, true);
        }
        if (!inPreview(mouseX, mouseY)) hovered = -2;
        if (inPreview(mouseX, mouseY) && drag == Drag.NONE) {
            int box = boxAt(mx, my);
            hovered = ownerOf(box);
            hoveredCopy = hovered < 0 ? 0 : PartDrag.copyOf(lastDrawn, box, draft.parts().get(hovered).instances());
            // Only parts are named: the body is what they sit on, not one of them.
            String label = hovered >= 0 ? prettyName(draft.parts().get(hovered).partId()) : null;
            if (sh != null && (onSpine(sh[0], mx, my) || onSpine(sh[1], mx, my))) label = Tidepool.tr("editor.hover.stretch");
            int vi = vertebraAt(mx, my);
            if (vi >= 0) label = Tidepool.tr(vi == 0 || vi == vh.length - 1 ? "editor.hover.vertebra_end" : "editor.hover.vertebra");
            if (ph != null && onOwn(ph[1], mx, my)) label = Tidepool.tr(limbSelected() ? "editor.hover.lengthen" : "editor.hover.resize");
            if (kh != null && onOwn(kh, mx, my)) label = Tidepool.tr("editor.hover.knee");
            if (label != null) g.drawString(font, label, mouseX + 8, mouseY - 4, 0xFFFFE0A0, true);
        }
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

    /** A checkered floor under the test pen, moved so the camera follows the creature. */
    private void renderPenFloor(GuiGraphics g, PoseStack ps) {
        var vc = g.bufferSource().getBuffer(RenderType.entityCutoutNoCull(CreatureRenderer.SKIN));
        PoseStack.Pose last = ps.last();
        int n = (int) TestPen.HALF_SIZE;
        for (int i = -n; i < n; i++) {
            for (int j = -n; j < n; j++) {
                Vec3 c = new Vec3(i + 0.5 - penState.x, -0.03, j + 0.5 - penState.z);
                OrientedBox tile = new OrientedBox(c, new Vec3(1, 0, 0), Vec3.UP, new Vec3(0, 0, 1), 0.5, 0.03, 0.5, OrientedBox.Paint.WHITE);
                int colour = ((i + j) & 1) == 0 ? 0x5E7A45 : 0x6E8A52;
                CreatureRenderer.drawBox(vc, last, tile, colour, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (confirmLeave) return super.mouseClicked(mx, my, button);
        if (paintSlot >= 0) {
            // While picking paint, the preview still turns so you can see the colours all round.
            if (super.mouseClicked(mx, my, button)) return true;
            if (picker != null && picker.isMouseOver(mx, my)) return true; // the card's bare space, not the water behind
            if (!inPreview(mx, my)) return false;
            drag = Drag.ORBIT;
            return true;
        }
        mouseHeld = true;
        snap = null;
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
            drag = Drag.ORBIT;
            return true;
        }
        double[][] sh = spineHandles();
        double[][] ph = vertebra >= 0 ? null : partHandle();
        double[] kh = vertebra >= 0 ? null : kneeHandle();
        int vi = vertebraAt(mx, my);
        long now = Util.getMillis();
        boolean doubleClick = now - lastClick < 350 && Math.hypot(mx - lastClickX, my - lastClickY) < 4;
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
            handleStartDist = Math.max(4, Math.hypot(sh[1][0] - sh[0][0], sh[1][1] - sh[0][1]));
        } else if (sh != null && onSpine(sh[0], mx, my)) {
            drag = Drag.SPINE_TAIL;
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
                drag = Drag.PART;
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
                yaw += (float) dx * 1.5f;
                pitch = Math.max(-60, Math.min(80, pitch + (float) dy));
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
                Vec3[] ray = ray(mx + grabX, my + grabY);
                PartPlacement placed = PartDrag.to(lastDrawn, bodyBoxes, lastPose.spine(), selected, p, def.slot(), sculpted(), ray[0], ray[1], oneSide);
                // The guides are for places along and around the body; what a head or shoulder holds has none.
                if (PartDrag.hold(lastDrawn, selected) == dev.primordia.core.look.CreatureLook.Hold.SURFACE) placed = snapped(placed, def);
                updateSelected(placed);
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
                double[][] sh = spineHandles();
                if (sh == null) break;
                double[] fixed = drag == Drag.SPINE_HEAD ? sh[0] : sh[1];
                double dist = Math.hypot(mx - fixed[0], my - fixed[1]);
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
        if (confirmLeave || paintSlot >= 0) {
            drag = Drag.NONE;
            return super.mouseReleased(mx, my, button);
        }
        Drag was = drag;
        drag = Drag.NONE;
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
        if (confirmLeave) return true;
        if (paintSlot >= 0) {
            if (inPreview(mx, my)) zoomTarget = (float) Math.max(0.4, Math.min(3, zoomTarget * (sy > 0 ? 1.1 : 1 / 1.1)));
            return true;
        }
        if (inspectorOverflow > 0 && mx >= rightX - 4 && !(getChildAt(mx, my).orElse(null) instanceof ValueSlider)) {
            int was = inspectorScroll;
            inspectorScroll = Math.max(0, Math.min(inspectorOverflow, inspectorScroll - (int) Math.signum(sy) * 17));
            if (was != inspectorScroll) rebuildWidgets();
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
            zoomTarget = (float) Math.max(0.4, Math.min(3, zoomTarget * (sy > 0 ? 1.1 : 1 / 1.1)));
            return true;
        }
        Genome before = draft;
        int owner = ownerAt(mx, my);
        double k = sy > 0 ? 1.06 : 1 / 1.06;
        if (owner >= 0) {
            selected = owner;
            PartPlacement p = inHand(draft.parts().get(owner));
            draft = GenomeEdits.setPart(draft, owner, GenomeEdits.withScale(p, p.scale() * k));
        } else if (owner == -1) {
            EditorGeometry.Hit hit = pick(mx, my, true);
            if (hit != null) draft = dev.primordia.core.part.HomeBodies.refit(GenomeEdits.scaleRadiusAt(draft, EditorGeometry.surfaceAt(hit.point(), lastPose.spine()).seg(), k));
        } else {
            zoomTarget = (float) Math.max(0.4, Math.min(3, zoomTarget * (sy > 0 ? 1.1 : 1 / 1.1)));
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
        if (confirmLeave) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { stayEditing(); return true; }
            return super.keyPressed(key, scan, mods);
        }
        if (paintSlot >= 0) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { closePaint(); return true; }
            return super.keyPressed(key, scan, mods);
        }
        if (pen) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { togglePen(); return true; }
            penMove(key);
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
            history.record(draft);
            draft = GenomeEdits.removePart(draft, selected);
            ui(dev.primordia.neoforge.sound.PrimordiaSounds.EDITOR_REMOVE.get(), 1f);
            mood.react(dev.primordia.core.anim.EditorMood.Cue.REMOVED);
            selected = Math.min(selected, draft.parts().size() - 1);
            rebuildWidgets();
            return true;
        }
        // Arrow keys on a focused slider nudge it: one undo step per burst, like the wheel.
        Genome before = draft;
        boolean used = super.keyPressed(key, scan, mods);
        if (getFocused() instanceof ValueSlider && !before.equals(draft)) recordBurst(before);
        return used;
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
        yaw += (float) dYaw;
        pitch = (float) Math.max(-60, Math.min(80, pitch + dPitch));
    }

    public void padZoom(double factor) {
        zoomTarget = (float) Math.max(0.4, Math.min(3, zoomTarget * factor));
    }

    /** Selects the next (+1) or previous (-1) part on the body, as clicking it in the preview would. */
    public void padCycleSelection(int dir) {
        int n = draft.parts().size();
        if (pen || n == 0) return;
        if (selected < 0 || vertebra >= 0) selected = dir > 0 ? -1 : n;
        vertebra = -1;
        stepPart(dir);
    }

    public void padUndo() {
        if (!pen) undo();
    }

    public void padRedo() {
        if (!pen) redo();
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

    private static String describe(PartDefinition def) {
        Stats s = def.stats();
        List<String> bits = new ArrayList<>();
        if (s.health() != 0) bits.add(Tidepool.tr("editor.d.health", String.format(Locale.ROOT, "%+.0f", s.health())));
        if (s.speed() != 0) bits.add(Tidepool.tr("editor.d.speed", String.format(Locale.ROOT, "%+.2f", s.speed())));
        if (s.attack() != 0) bits.add(Tidepool.tr("editor.d.attack", String.format(Locale.ROOT, "%+.0f", s.attack())));
        if (s.defence() != 0) bits.add(Tidepool.tr("editor.d.armour", String.format(Locale.ROOT, "%+.0f", s.defence())));
        if (s.perception() != 0) bits.add(Tidepool.tr("editor.d.senses", String.format(Locale.ROOT, "%+.0f", s.perception())));
        if (s.jump() != 0) bits.add(Tidepool.tr("editor.d.jump", String.format(Locale.ROOT, "%+.2f", s.jump())));
        for (String a : def.abilities()) bits.add(Tidepool.tr("editor.d.ability", prettyName(a)));
        if (def.diet() != dev.primordia.core.progress.Diet.NONE) bits.add(Tidepool.tr("editor.d.diet", Tidepool.tr("diet." + def.diet().id())));
        // What it lets a Nest's resident tend (core/nest/Tending): from the part file's "chores".
        dev.primordia.neoforge.data.PartDataLoader.INSTANCE.renderData(def.id()).ifPresent(j -> j.chores().forEach(c -> {
            if (dev.primordia.core.nest.Tending.Chore.parse(c) != null) bits.add(Tidepool.tr("editor.d.chore." + c));
        }));
        bits.add(Tidepool.tr("editor.d.complexity", def.complexity()));
        return Tidepool.tr("editor.d.title", prettyName(def.id()), def.cost()) + "\n" + String.join(", ", bits);
    }

    /** A swim part in the Swim Editor: what it does in the water, since land stats mean nothing to a Spawnling. */
    private static String describeInWater(PartDefinition def) {
        String key = dev.primordia.core.tidepool.SwimParts.waterTipKey(def.id());
        if (key == null) return describe(def);
        return Tidepool.tr("editor.d.title", prettyName(def.id()), def.cost()) + "\n" + Tidepool.tr(key);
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

    /** Test pen moves: B bite, E eat, C cheer, R rest (again to get up), X shake, Q call. */
    private void penMove(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_B -> mood.play(dev.primordia.core.anim.EditorMood.Move.BITE);
            case GLFW.GLFW_KEY_E -> mood.play(dev.primordia.core.anim.EditorMood.Move.EAT);
            case GLFW.GLFW_KEY_C -> mood.play(dev.primordia.core.anim.EditorMood.Move.CHEER);
            case GLFW.GLFW_KEY_R -> mood.play(dev.primordia.core.anim.EditorMood.Move.REST);
            case GLFW.GLFW_KEY_X -> mood.play(dev.primordia.core.anim.EditorMood.Move.SHAKE);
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
