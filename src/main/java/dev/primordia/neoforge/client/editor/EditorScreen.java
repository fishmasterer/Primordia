package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.TestPen;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.EditHistory;
import dev.primordia.core.genome.EditorGeometry;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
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
    private int palettePage = 0;

    // Preview state.
    private float yaw = 210, pitch = 18, zoom = 1;

    // Direct manipulation (0.12 editor overhaul): what the left mouse is dragging.
    private enum Drag { NONE, ORBIT, PART, HANDLE, SPINE_HEAD, SPINE_TAIL }
    private Drag drag = Drag.NONE;
    private double pressX, pressY;
    private boolean moved;
    private Genome dragStart;
    private double handleStartDist;
    private final EditHistory history = new EditHistory();
    private Genome pressSnapshot;
    private long lastScrollRecord;
    // From the last frame: rig-space boxes and pose, and the rig-to-screen matrix.
    private List<OrientedBox> lastBoxes = List.of();
    private CreatureRig.Pose lastPose;
    private int bodyBoxes;
    private Matrix4f view;
    private int hovered = -2;
    private final List<Button> toolbar = new ArrayList<>();

    // Test pen: walk the draft around a small floor before saving.
    private boolean pen;
    private final TestPen penState = new TestPen();
    private final Set<Integer> held = new HashSet<>();
    private boolean walking = true;
    private double walkPhase;
    private long lastNanos = Util.getNanos();
    private CreatureRig rig;
    private Genome rigFor;

    // Layout, set in init().
    private int leftW, rightX, rightW, prevX0, prevX1, prevY0, prevY1, controlsY;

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
        super(Component.translatable(target instanceof net.minecraft.world.entity.player.Player ? "primordia.ui.editor.title_self" : "primordia.ui.editor.title"));
        this.target = target;
        this.original = genome;
        this.draft = startDraft;
        this.nameValue = original.name();
        if (!draft.parts().isEmpty()) selected = 0;
    }

    // ---- layout and widgets ------------------------------------------------------------------------------

    /** The editor is a rock pool: basalt rims, teal water, glassy cards. */
    private static final Theme T = Theme.POOL;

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
        controlsY = height - 4 * 18 - 30;
        prevY1 = controlsY - 4;

        buildPalette();
        buildPartControls();
        buildRightPanel();
        buildToolbar();
    }

    /** Undo, redo and the test pen, along the top edge of the preview. */
    private void buildToolbar() {
        toolbar.clear();
        int y = prevY0 + 2, x = prevX1 - 2;
        Button penButton = tb(Component.literal(Tidepool.tr(pen ? "editor.pen.back" : "editor.pen")), b -> togglePen())
                .bounds(x - (pen ? 86 : 52), y, pen ? 86 : 52, 14)
                .tooltip(Tooltip.create(Component.literal(Tidepool.tr("editor.pen.tip"))))
                .build();
        addRenderableWidget(penButton);
        toolbar.add(penButton);
        if (pen) return;
        Button redo = tb(Component.literal(Tidepool.tr("editor.redo")), b -> redo()).bounds(x - 52 - 34, y, 32, 14).build();
        redo.active = history.canRedo();
        Button undo = tb(Component.literal(Tidepool.tr("editor.undo")), b -> undo()).bounds(x - 52 - 68, y, 32, 14).build();
        undo.active = history.canUndo();
        addRenderableWidget(undo);
        addRenderableWidget(redo);
        toolbar.add(undo);
        toolbar.add(redo);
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
        if (g != draft) { draft = g; rebuildWidgets(); }
    }

    private void redo() {
        Genome g = history.redo(draft);
        if (g != draft) { draft = g; rebuildWidgets(); }
    }

    private List<PartDefinition> allParts() {
        List<PartDefinition> list = new ArrayList<>(PartDataLoader.INSTANCE.all().values());
        list.sort(Comparator.comparing((PartDefinition d) -> d.slot().ordinal()).thenComparing(PartDefinition::id));
        return list;
    }

    private void buildPalette() {
        List<PartDefinition> parts = allParts();
        int rowH = 18, top = 20;
        int perPage = Math.max(1, (height - top - 30) / rowH);
        int pages = Math.max(1, (parts.size() + perPage - 1) / perPage);
        palettePage = Math.min(palettePage, pages - 1);
        int from = palettePage * perPage;
        for (int i = from; i < Math.min(parts.size(), from + perPage); i++) {
            PartDefinition def = parts.get(i);
            boolean unlocked = ClientState.unlocked().contains(def.id());
            String label = prettyName(def.id());
            Button b = tb(Component.literal(label), btn -> {
                        draft = GenomeEdits.addPart(draft, def);
                        selected = draft.parts().size() - 1;
                        rebuildWidgets();
                    })
                    .bounds(8, top + (i - from) * rowH, leftW, 16)
                    .tooltip(Tooltip.create(Component.literal(unlocked
                            ? describe(def)
                            : Tidepool.tr("editor.locked", def.unlock().hint()))))
                    .cost(def.cost())
                    .build();
            b.active = unlocked;
            addRenderableWidget(b);
        }
        if (pages > 1) {
            int y = height - 26;
            addRenderableWidget(tb(Component.literal("<"), b -> { palettePage = (palettePage + pages - 1) % pages; rebuildWidgets(); })
                    .bounds(8, y, 20, 16).build());
            addRenderableWidget(tb(Component.literal(">"), b -> { palettePage = (palettePage + 1) % pages; rebuildWidgets(); })
                    .bounds(leftW - 12, y, 20, 16).build());
        }
    }

    private void buildPartControls() {
        int x = prevX0, w = prevX1 - prevX0, y = controlsY;
        if (pen) return;
        if (draft.parts().isEmpty()) {
            selected = -1;
            return;
        }
        selected = Math.max(0, Math.min(selected, draft.parts().size() - 1));
        PartPlacement p = draft.parts().get(selected);

        addRenderableWidget(tb(Component.literal("<"), b -> { selected = (selected + draft.parts().size() - 1) % draft.parts().size(); rebuildWidgets(); })
                .bounds(x, y, 16, 16).build());
        addRenderableWidget(tb(Component.literal(">"), b -> { selected = (selected + 1) % draft.parts().size(); rebuildWidgets(); })
                .bounds(x + w - 16, y, 16, 16).build());

        int half = (w - 4) / 2;
        addRenderableWidget(new ValueSlider(x, y + 18, half, 16, Tidepool.tr("editor.position"), 0, 1, p.seg(),
                v -> v < 0.08 ? Tidepool.tr("editor.tail") : v > 0.92 ? Tidepool.tr("editor.head") : String.format(Locale.ROOT, "%.0f%%", v * 100),
                v -> updateSelected(GenomeEdits.withSeg(current(), v))));
        addRenderableWidget(new ValueSlider(x + half + 4, y + 18, half, 16, Tidepool.tr("editor.angle"), 0, 360, p.angleDeg(),
                v -> angleName(v), v -> updateSelected(GenomeEdits.withAngle(current(), v))));
        addRenderableWidget(new ValueSlider(x, y + 36, half, 16, Tidepool.tr("editor.size"), 0.5, 1.5, p.scale(),
                v -> String.format(Locale.ROOT, "%.0f%%", v * 100), v -> updateSelected(GenomeEdits.withScale(current(), v))));
        addRenderableWidget(Checkbox.builder(Component.literal(Tidepool.tr("editor.mirror")), font)
                .pos(x + half + 4, y + 36).selected(p.mirror())
                .onValueChange((cb, v) -> { updateSelected(GenomeEdits.withMirror(current(), v)); rebuildWidgets(); })
                .build());
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.remove")), b -> {
                    draft = GenomeEdits.removePart(draft, selected);
                    selected = Math.min(selected, draft.parts().size() - 1);
                    rebuildWidgets();
                }).bounds(x, y + 54, half, 16).build());
        Checkbox walk = Checkbox.builder(Component.literal(Tidepool.tr("editor.walk")), font)
                .pos(x + half + 4, y + 54).selected(walking).onValueChange((cb, v) -> walking = v).build();
        addRenderableWidget(walk);
    }

    private void buildRightPanel() {
        int x = rightX, w = rightW, y = 20;
        EditBox name = new EditBox(font, x, y, w, 16, Component.literal(Tidepool.tr("editor.name")));
        name.setMaxLength(24);
        name.setValue(nameValue);
        name.setResponder(v -> { nameValue = v; draft = GenomeEdits.withName(draft, v); });
        addRenderableWidget(name);
        y += 20;

        addRenderableWidget(new ValueSlider(x, y, w, 16, Tidepool.tr("editor.length"), GenomeEdits.MIN_LENGTH, GenomeEdits.MAX_LENGTH,
                draft.spineLength(), v -> String.format(Locale.ROOT, "%.1f", v),
                v -> draft = GenomeEdits.reshape(draft, v, draft.maxRadius())));
        y += 18;
        addRenderableWidget(new ValueSlider(x, y, w, 16, Tidepool.tr("editor.thickness"), GenomeEdits.MIN_RADIUS, GenomeEdits.MAX_RADIUS,
                draft.maxRadius(), v -> String.format(Locale.ROOT, "%.2f", v),
                v -> draft = GenomeEdits.reshape(draft, draft.spineLength(), v)));
        y += 20;

        int third = (w - 4) / 3;
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.paint.base")), b -> cyclePaint(0)).bounds(x, y, third, 16).build());
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.paint.accent")), b -> cyclePaint(1)).bounds(x + third + 2, y, third, 16).build());
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.paint.detail")), b -> cyclePaint(2)).bounds(x + 2 * third + 4, y, third, 16).build());

        int by = height - 22;
        int halfW = (w - 4) / 2;
        Button save = tb(Component.literal(Tidepool.tr("editor.save")), b -> save()).bounds(x, by, halfW, 18).primary().build();
        save.active = canSave();
        addRenderableWidget(save);
        addRenderableWidget(tb(Component.literal(Tidepool.tr("editor.cancel")), b -> onClose()).bounds(x + halfW + 4, by, halfW, 18).build());
    }

    private PartPlacement current() {
        return draft.parts().get(selected);
    }

    private void updateSelected(PartPlacement p) {
        draft = GenomeEdits.setPart(draft, selected, p);
    }

    private void cyclePaint(int slot) {
        Paint pt = draft.paint();
        int now = slot == 0 ? pt.base() : slot == 1 ? pt.accent() : pt.detail();
        int idx = 0;
        for (int i = 0; i < PALETTE.length; i++) if (PALETTE[i] == now) idx = i;
        int next = PALETTE[(idx + 1) % PALETTE.length];
        Paint np = switch (slot) {
            case 0 -> new Paint(next, pt.accent(), pt.detail(), pt.pattern());
            case 1 -> new Paint(pt.base(), next, pt.detail(), pt.pattern());
            default -> new Paint(pt.base(), pt.accent(), next, pt.pattern());
        };
        draft = GenomeEdits.withPaint(draft, np);
    }

    // ---- validation and save ---------------------------------------------------------------------------

    private List<GenomeValidator.Violation> problems() {
        return GenomeValidator.validate(original, draft, PartDataLoader.INSTANCE, ClientState.context());
    }

    private boolean canSave() {
        return !draft.equals(original) && problems().isEmpty();
    }

    private void save() {
        if (!canSave()) return;
        PacketDistributor.sendToServer(new SaveGenomePayload(target.getId(), draft));
        onClose();
    }

    @Override
    public void tick() {
        super.tick();
        // Keep the Save button's state current as the draft changes.
        children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals(Tidepool.tr("editor.save")))
                .forEach(c -> ((Button) c).active = canSave());
        if (!target.isAlive()) onClose();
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
        super.render(g, mouseX, mouseY, partialTick);
        T.heading(g, font, Tidepool.tr("editor.parts"), 8, 8, 0);
        int tcx = (prevX0 + prevX1) / 2;
        T.titlePlate(g, font, Tidepool.fit(font, draft.name(), prevX1 - prevX0 - 40), tcx, 7);

        // Preview creature.
        renderPreview(g);
        if (selected >= 0) {
            g.drawCenteredString(font, Tidepool.tr("editor.part", selected + 1, draft.parts().size(), prettyName(current().partId())), (prevX0 + prevX1) / 2, controlsY + 4, T.head());
        } else {
            Tidepool.centred(g, font, Tidepool.tr("editor.add_hint"), (prevX0 + prevX1) / 2, controlsY + 4, T.muted(), false);
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        if (pen) {
            g.drawString(font, Tidepool.tr("editor.pen.hint"), prevX0 + 4, prevY1 - 11, 0xAAFFFFFF, false);
        } else {
            int w = prevX1 - prevX0 - 8;
            g.drawString(font, font.plainSubstrByWidth(Tidepool.tr("editor.hint1"), w), prevX0 + 4, prevY1 - 20, T.muted(), false);
            g.drawString(font, font.plainSubstrByWidth(Tidepool.tr("editor.hint2"), w), prevX0 + 4, prevY1 - 11, T.muted(), false);
            renderHandles(g, mouseX, mouseY);
        }
        g.pose().popPose();

        renderPaintSwatches(g);
        renderStats(g);
        // The toolbar sits over the preview, so draw it again on top of the creature.
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        for (Button b : toolbar) b.render(g, mouseX, mouseY, partialTick);
        g.pose().popPose();
    }

    private void renderPaintSwatches(GuiGraphics g) {
        int x = rightX, w = rightW, y = 20 + 20 + 18 + 20 + 17;
        int third = (w - 4) / 3;
        int[] cols = {draft.paint().base(), draft.paint().accent(), draft.paint().detail()};
        for (int i = 0; i < 3; i++) {
            int sx = x + i * (third + 2);
            g.fill(sx, y, sx + third, y + 4, 0xFF000000 | cols[i]);
        }
    }

    private static final String[] STAT_NAMES = {"health", "speed", "attack", "armour", "senses", "jump"};
    private static final double[] STAT_MAX = {60, 0.5, 20, 15, 24, 1.2};

    private void renderStats(GuiGraphics g) {
        int x = rightX, w = rightW, y = 20 + 20 + 18 + 20 + 26;
        CreatureProfile before = StatCalculator.profile(original, PartDataLoader.INSTANCE);
        CreatureProfile now = StatCalculator.profile(draft, PartDataLoader.INSTANCE);
        double[] b = values(before.stats()), n = values(now.stats());
        int barX = x + 44, barW = w - 46;
        int[] colours = {Tidepool.HEALTH, Tidepool.SPEED, Tidepool.ATTACK, Tidepool.ARMOUR, Tidepool.SENSES, Tidepool.JUMP};
        for (int i = 0; i < 6; i++) {
            int ry = y + i * 10;
            g.drawString(font, Tidepool.tr("stat." + STAT_NAMES[i]), x, ry, T.text(), false);
            double was = Math.min(1, b[i] / STAT_MAX[i]), is = Math.min(1, n[i] / STAT_MAX[i]);
            T.bar(g, barX, ry + 1, barW, was, colours[i], is - was); // the live change shows as a green or red sliver
        }
        y += 64;

        g.drawString(font, Tidepool.tr("editor.complexity", now.complexity(), GenomeValidator.MAX_COMPLEXITY), x, y,
                now.complexity() > GenomeValidator.MAX_COMPLEXITY ? Tidepool.BAD : T.text(), false);
        y += 10;
        int cost = StatCalculator.editCost(original, draft, PartDataLoader.INSTANCE);
        Tidepool.icon(g, "dna", x, y - 1);
        g.drawString(font, Tidepool.tr("editor.cost", cost, ClientState.dna()), x + 11, y,
                cost > ClientState.dna() ? Tidepool.BAD : T.dna(), false);
        y += 10;
        dev.primordia.core.progress.Diet diet = dev.primordia.core.progress.Diet.of(draft, PartDataLoader.INSTANCE);
        g.drawString(font, Tidepool.tr("editor.diet." + diet.id()), x, y, diet == dev.primordia.core.progress.Diet.NONE ? Tidepool.ATTACK : T.text(), false);
        y += 10;
        if (!now.abilities().isEmpty()) {
            String abilities = String.join(", ", now.abilities().stream().map(EditorScreen::prettyName).sorted().toList());
            for (var line : font.split(Component.literal(abilities), w)) {
                g.drawString(font, line, x, y, T.dna(), false);
                y += 9;
            }
        }
        List<GenomeValidator.Violation> problems = problems();
        if (!problems.isEmpty()) {
            for (var line : font.split(Component.literal(problems.get(0).message()), w)) {
                g.drawString(font, line, x, y, Tidepool.BAD, false);
                y += 9;
            }
        }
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
        double time = now / 1e9;
        CreatureRig.Motion motion;
        if (pen) {
            Stats st = StatCalculator.profile(draft, PartDataLoader.INSTANCE).stats();
            int fwd = (held.contains(GLFW.GLFW_KEY_W) || held.contains(GLFW.GLFW_KEY_UP) ? 1 : 0)
                    - (held.contains(GLFW.GLFW_KEY_S) || held.contains(GLFW.GLFW_KEY_DOWN) ? 1 : 0);
            int turn = (held.contains(GLFW.GLFW_KEY_A) || held.contains(GLFW.GLFW_KEY_LEFT) ? 1 : 0)
                    - (held.contains(GLFW.GLFW_KEY_D) || held.contains(GLFW.GLFW_KEY_RIGHT) ? 1 : 0);
            double v = Math.max(0.02, st.speed()) * TestPen.BLOCKS_PER_SPEED;
            penState.update(dt, fwd, turn, held.contains(GLFW.GLFW_KEY_SPACE), st.speed(), st.jump(), rig.plan().frequency(v));
            motion = new CreatureRig.Motion(penState.cycle, time, -0.35 * penState.turnRate, penState.moving ? 1 : 0,
                    1, penState.airborne() ? 1 : 0, 0, 0, 0, 0);
        } else {
            if (walking) walkPhase += rig.plan().frequency(1.5) * dt;
            motion = new CreatureRig.Motion(walkPhase, time, 0, walking ? 1 : 0);
        }
        CreatureRig.Pose pose = rig.pose(motion, CreatureRig.FLAT);
        var look = dev.primordia.neoforge.client.look.CreatureLooks.get(draft, rig);
        List<OrientedBox> boxes = BodyMesher.build(draft, PartDataLoader.INSTANCE, rig, pose, motion, 0, look.look(),
                dev.primordia.core.look.FaceInput.NONE);

        int cx = (prevX0 + prevX1) / 2, cy = (prevY0 + prevY1) / 2;
        double size = Math.max(draft.spineLength() + 0.6, rig.bodyHeight() + draft.maxRadius() * 2 + 0.4);
        if (pen) size *= 2.2;
        float scale = (float) (Math.min(prevX1 - prevX0, prevY1 - prevY0) * 0.8 / size) * zoom;

        g.enableScissor(prevX0, prevY0, prevX1, prevY1);
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(cx, cy, 150);
        ps.scale(scale, scale, -scale);
        ps.mulPose(Axis.ZP.rotationDegrees(180));
        ps.mulPose(Axis.XP.rotationDegrees(-pitch));
        ps.mulPose(Axis.YP.rotationDegrees(yaw));
        ps.translate(0, -(rig.bodyHeight() + draft.maxRadius()) / 2, 0);
        ps.scale(-1, 1, 1);
        if (pen) {
            renderPenFloor(g, ps);
            ps.translate(0, penState.y, 0);
            ps.mulPose(Axis.YP.rotation((float) penState.heading));
        } else {
            view = new Matrix4f(ps.last().pose());
            lastBoxes = boxes;
            lastPose = pose;
            bodyBoxes = look.look() != null ? look.look().bodyBoxes() : pose.spine().size() - 1;
        }

        Lighting.setupForEntityInInventory();
        var buffers = g.bufferSource();
        PoseStack.Pose last = ps.last();
        CreatureRenderer.drawLook(boxes, draft, look, last, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        g.flush();
        Lighting.setupFor3DItems();
        ps.popPose();
        g.disableScissor();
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
        return EditorGeometry.raycast(r[0], r[1], boxes);
    }

    /** -2 nothing, -1 the body, otherwise a part index. */
    private int ownerAt(double mx, double my) {
        EditorGeometry.Hit hit = pick(mx, my, false);
        return EditorGeometry.ownerOf(hit, bodyBoxes, draft, PartDataLoader.INSTANCE, lastPose.spine(), rig::radiusAt);
    }

    private PartDefinition defOf(PartPlacement p) {
        return PartDataLoader.INSTANCE.get(p.partId()).orElse(null);
    }

    /** Screen positions of the selected part's anchor and resize handle, or null. */
    private double[][] partHandle() {
        if (selected < 0 || selected >= draft.parts().size() || lastPose == null || view == null) return null;
        PartPlacement p = draft.parts().get(selected);
        PartDefinition def = defOf(p);
        if (def == null) return null;
        Vec3[] at = EditorGeometry.anchorAndTip(p, p.angleDeg(), def.reach() * p.scale(), lastPose.spine(), rig::radiusAt, def.slot());
        return new double[][]{toScreen(at[0]), toScreen(at[1])};
    }

    /** Screen positions of the tail and head spine handles, just past each end of the body. */
    private double[][] spineHandles() {
        if (lastPose == null || view == null) return null;
        List<Vec3> sp = lastPose.spine();
        Vec3 tail = sp.get(0), head = sp.get(sp.size() - 1);
        Vec3 tDir = tail.sub(sp.get(1)).normalize(), hDir = head.sub(sp.get(sp.size() - 2)).normalize();
        return new double[][]{toScreen(tail.add(tDir.scale(rig.radiusAt(0) + 0.08))), toScreen(head.add(hDir.scale(rig.radiusAt(1) + 0.08)))};
    }

    private static boolean near(double[] p, double mx, double my) {
        return p != null && Math.abs(p[0] - mx) <= 5 && Math.abs(p[1] - my) <= 5;
    }

    private void renderHandles(GuiGraphics g, int mouseX, int mouseY) {
        if (view == null) return;
        g.enableScissor(prevX0, prevY0, prevX1, prevY1);
        double[][] sh = spineHandles();
        if (sh != null) for (double[] h : sh) square(g, h, near(h, mouseX, mouseY) ? 0xFFFFFFFF : 0xFF60C0E0);
        double[][] ph = partHandle();
        if (ph != null) {
            square(g, ph[1], near(ph[1], mouseX, mouseY) ? 0xFFFFFFFF : 0xFFFFD040);
        }
        g.disableScissor();
        if (inPreview(mouseX, mouseY) && drag == Drag.NONE) {
            hovered = ownerAt(mouseX, mouseY);
            String label = hovered >= 0 ? prettyName(draft.parts().get(hovered).partId()) : hovered == -1 ? Tidepool.tr("editor.hover.body") : null;
            if (near(sh == null ? null : sh[0], mouseX, mouseY) || near(sh == null ? null : sh[1], mouseX, mouseY)) label = Tidepool.tr("editor.hover.stretch");
            if (ph != null && near(ph[1], mouseX, mouseY)) label = Tidepool.tr("editor.hover.resize");
            if (label != null) g.drawString(font, label, mouseX + 8, mouseY - 4, 0xFFFFE0A0, true);
        }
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
        pressSnapshot = draft;
        if (super.mouseClicked(mx, my, button)) return true;
        if (!inPreview(mx, my)) return false;
        pressX = mx;
        pressY = my;
        moved = false;
        dragStart = draft;
        if (pen || button != 0) {
            drag = Drag.ORBIT;
            return true;
        }
        double[][] sh = spineHandles();
        double[][] ph = partHandle();
        if (ph != null && near(ph[1], mx, my)) {
            drag = Drag.HANDLE;
            handleStartDist = Math.max(4, Math.hypot(ph[1][0] - ph[0][0], ph[1][1] - ph[0][1]));
        } else if (sh != null && near(sh[1], mx, my)) {
            drag = Drag.SPINE_HEAD;
            handleStartDist = Math.max(4, Math.hypot(sh[1][0] - sh[0][0], sh[1][1] - sh[0][1]));
        } else if (sh != null && near(sh[0], mx, my)) {
            drag = Drag.SPINE_TAIL;
            handleStartDist = Math.max(4, Math.hypot(sh[1][0] - sh[0][0], sh[1][1] - sh[0][1]));
        } else {
            int owner = ownerAt(mx, my);
            if (owner >= 0) {
                if (owner != selected) { selected = owner; rebuildWidgets(); }
                drag = Drag.PART;
            } else {
                drag = Drag.ORBIT;
            }
        }
        return true;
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
                EditorGeometry.Hit hit = pick(mx, my, true);
                PartPlacement p = current();
                PartDefinition def = defOf(p);
                if (hit != null && def != null) {
                    EditorGeometry.Surface surf = EditorGeometry.surfaceAt(hit.point(), lastPose.spine());
                    updateSelected(EditorGeometry.moveTo(p, def.slot(), surf, hasAltDown()));
                }
            }
            case HANDLE -> {
                double[][] ph = partHandle();
                if (ph == null) break;
                double dist = Math.hypot(mx - ph[0][0], my - ph[0][1]);
                PartPlacement start = dragStart.parts().get(selected);
                updateSelected(GenomeEdits.withScale(current(), start.scale() * dist / handleStartDist));
            }
            case SPINE_HEAD, SPINE_TAIL -> {
                double[][] sh = spineHandles();
                if (sh == null) break;
                double[] fixed = drag == Drag.SPINE_HEAD ? sh[0] : sh[1];
                double dist = Math.hypot(mx - fixed[0], my - fixed[1]);
                draft = GenomeEdits.stretch(dragStart, dist / handleStartDist);
            }
            default -> {}
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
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
        if (!inPreview(mx, my)) return super.mouseScrolled(mx, my, sx, sy);
        if (pen || hasShiftDown()) {
            zoom = (float) Math.max(0.4, Math.min(3, zoom * (sy > 0 ? 1.1 : 1 / 1.1)));
            return true;
        }
        Genome before = draft;
        int owner = ownerAt(mx, my);
        double k = sy > 0 ? 1.06 : 1 / 1.06;
        if (owner >= 0) {
            selected = owner;
            PartPlacement p = draft.parts().get(owner);
            draft = GenomeEdits.setPart(draft, owner, GenomeEdits.withScale(p, p.scale() * k));
        } else if (owner == -1) {
            EditorGeometry.Hit hit = pick(mx, my, true);
            if (hit != null) draft = GenomeEdits.scaleRadiusAt(draft, EditorGeometry.surfaceAt(hit.point(), lastPose.spine()).seg(), k);
        } else {
            zoom = (float) Math.max(0.4, Math.min(3, zoom * (sy > 0 ? 1.1 : 1 / 1.1)));
            return true;
        }
        if (!before.equals(draft)) {
            long now = Util.getMillis();
            // One undo step per burst of scrolling.
            if (now - lastScrollRecord > 700) history.record(before);
            lastScrollRecord = now;
            rebuildWidgets();
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (pen) {
            if (key == GLFW.GLFW_KEY_ESCAPE) { togglePen(); return true; }
            held.add(key);
            return true;
        }
        if (hasControlDown() && !(getFocused() instanceof EditBox)) {
            if (key == GLFW.GLFW_KEY_Z) { if (hasShiftDown()) redo(); else undo(); return true; }
            if (key == GLFW.GLFW_KEY_Y) { redo(); return true; }
        }
        if (key == GLFW.GLFW_KEY_DELETE && selected >= 0 && !(getFocused() instanceof EditBox)) {
            history.record(draft);
            draft = GenomeEdits.removePart(draft, selected);
            selected = Math.min(selected, draft.parts().size() - 1);
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(key, scan, mods);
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

    // ---- text helpers ------------------------------------------------------------------------------------

    /**
     * A part or ability's display name: {@code part.<namespace>.<path>} from the lang file if present, otherwise the
     * id made readable ("primordia:leg_stout" → "Leg stout").
     */
    public static String prettyName(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        String ns = id.contains(":") ? id.substring(0, id.indexOf(':')) : "primordia";
        String key = "part." + ns + "." + path;
        if (net.minecraft.client.resources.language.I18n.exists(key)) return net.minecraft.client.resources.language.I18n.get(key);
        String s = path.replace('_', ' ');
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
        bits.add(Tidepool.tr("editor.d.complexity", def.complexity()));
        return Tidepool.tr("editor.d.title", prettyName(def.id()), def.cost()) + "\n" + String.join(", ", bits);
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
}
