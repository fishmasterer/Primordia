package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.OrientedBox;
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
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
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
    private float yaw = 210, pitch = 18;
    private boolean dragging;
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
        super(Component.literal(target instanceof net.minecraft.world.entity.player.Player ? "Evolve your body" : "Creature editor"));
        this.target = target;
        this.original = genome;
        this.draft = startDraft;
        this.nameValue = original.name();
        if (!draft.parts().isEmpty()) selected = 0;
    }

    // ---- layout and widgets ------------------------------------------------------------------------------

    @Override
    protected void init() {
        leftW = Math.min(130, width / 4);
        rightW = Math.min(150, width / 3);
        rightX = width - rightW - 6;
        prevX0 = leftW + 12;
        prevX1 = rightX - 6;
        prevY0 = 20;
        controlsY = height - 4 * 18 - 30;
        prevY1 = controlsY - 4;

        buildPalette();
        buildPartControls();
        buildRightPanel();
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
            String label = prettyName(def.id()) + "  " + def.cost();
            Button b = Button.builder(Component.literal(label), btn -> {
                        draft = GenomeEdits.addPart(draft, def);
                        selected = draft.parts().size() - 1;
                        rebuildWidgets();
                    })
                    .bounds(6, top + (i - from) * rowH, leftW, 16)
                    .tooltip(Tooltip.create(Component.literal(unlocked
                            ? describe(def)
                            : "Locked. " + def.unlock().hint() + ".")))
                    .build();
            b.active = unlocked;
            addRenderableWidget(b);
        }
        if (pages > 1) {
            int y = height - 26;
            addRenderableWidget(Button.builder(Component.literal("<"), b -> { palettePage = (palettePage + pages - 1) % pages; rebuildWidgets(); })
                    .bounds(6, y, 20, 16).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> { palettePage = (palettePage + 1) % pages; rebuildWidgets(); })
                    .bounds(leftW - 14, y, 20, 16).build());
        }
    }

    private void buildPartControls() {
        int x = prevX0, w = prevX1 - prevX0, y = controlsY;
        if (draft.parts().isEmpty()) {
            selected = -1;
            return;
        }
        selected = Math.max(0, Math.min(selected, draft.parts().size() - 1));
        PartPlacement p = draft.parts().get(selected);

        addRenderableWidget(Button.builder(Component.literal("<"), b -> { selected = (selected + draft.parts().size() - 1) % draft.parts().size(); rebuildWidgets(); })
                .bounds(x, y, 16, 16).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> { selected = (selected + 1) % draft.parts().size(); rebuildWidgets(); })
                .bounds(x + w - 16, y, 16, 16).build());

        int half = (w - 4) / 2;
        addRenderableWidget(new ValueSlider(x, y + 18, half, 16, "Position", 0, 1, p.seg(),
                v -> v < 0.08 ? "tail" : v > 0.92 ? "head" : String.format(Locale.ROOT, "%.0f%%", v * 100),
                v -> updateSelected(GenomeEdits.withSeg(current(), v))));
        addRenderableWidget(new ValueSlider(x + half + 4, y + 18, half, 16, "Angle", 0, 360, p.angleDeg(),
                v -> angleName(v), v -> updateSelected(GenomeEdits.withAngle(current(), v))));
        addRenderableWidget(new ValueSlider(x, y + 36, half, 16, "Size", 0.5, 1.5, p.scale(),
                v -> String.format(Locale.ROOT, "%.0f%%", v * 100), v -> updateSelected(GenomeEdits.withScale(current(), v))));
        addRenderableWidget(Checkbox.builder(Component.literal("Mirror"), font)
                .pos(x + half + 4, y + 36).selected(p.mirror())
                .onValueChange((cb, v) -> { updateSelected(GenomeEdits.withMirror(current(), v)); rebuildWidgets(); })
                .build());
        addRenderableWidget(Button.builder(Component.literal("Remove part"), b -> {
                    draft = GenomeEdits.removePart(draft, selected);
                    selected = Math.min(selected, draft.parts().size() - 1);
                    rebuildWidgets();
                }).bounds(x, y + 54, half, 16).build());
        Checkbox walk = Checkbox.builder(Component.literal("Walk"), font)
                .pos(x + half + 4, y + 54).selected(walking).onValueChange((cb, v) -> walking = v).build();
        addRenderableWidget(walk);
    }

    private void buildRightPanel() {
        int x = rightX, w = rightW, y = 20;
        EditBox name = new EditBox(font, x, y, w, 16, Component.literal("Name"));
        name.setMaxLength(24);
        name.setValue(nameValue);
        name.setResponder(v -> { nameValue = v; draft = GenomeEdits.withName(draft, v); });
        addRenderableWidget(name);
        y += 20;

        addRenderableWidget(new ValueSlider(x, y, w, 16, "Length", GenomeEdits.MIN_LENGTH, GenomeEdits.MAX_LENGTH,
                draft.spineLength(), v -> String.format(Locale.ROOT, "%.1f", v),
                v -> draft = GenomeEdits.reshape(draft, v, draft.maxRadius())));
        y += 18;
        addRenderableWidget(new ValueSlider(x, y, w, 16, "Thickness", GenomeEdits.MIN_RADIUS, GenomeEdits.MAX_RADIUS,
                draft.maxRadius(), v -> String.format(Locale.ROOT, "%.2f", v),
                v -> draft = GenomeEdits.reshape(draft, draft.spineLength(), v)));
        y += 20;

        int third = (w - 4) / 3;
        addRenderableWidget(Button.builder(Component.literal("Base"), b -> cyclePaint(0)).bounds(x, y, third, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Accent"), b -> cyclePaint(1)).bounds(x + third + 2, y, third, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Detail"), b -> cyclePaint(2)).bounds(x + 2 * third + 4, y, third, 16).build());

        int by = height - 22;
        int halfW = (w - 4) / 2;
        Button save = Button.builder(Component.literal("Save"), b -> save()).bounds(x, by, halfW, 18).build();
        save.active = canSave();
        addRenderableWidget(save);
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(x + halfW + 4, by, halfW, 18).build());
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
        children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().equals("Save"))
                .forEach(c -> ((Button) c).active = canSave());
        if (!target.isAlive()) onClose();
    }

    // ---- drawing -----------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawString(font, "Parts", 6, 8, 0xFFFFFF);
        g.drawCenteredString(font, draft.name() + "  (generation " + original.generation() + ")",
                (prevX0 + prevX1) / 2, 8, 0xFFFFFF);

        // Preview frame and creature.
        g.fill(prevX0, prevY0, prevX1, prevY1, 0x66000000);
        renderPreview(g);
        if (selected >= 0) {
            g.drawCenteredString(font, "Part " + (selected + 1) + "/" + draft.parts().size() + ": "
                    + prettyName(current().partId()), (prevX0 + prevX1) / 2, controlsY + 4, 0xFFE0A0);
        } else {
            g.drawCenteredString(font, "Click a part on the left to add it", (prevX0 + prevX1) / 2, controlsY + 4, 0xAAAAAA);
        }
        g.drawString(font, "Drag to turn", prevX0 + 4, prevY1 - 11, 0x88FFFFFF, false);

        renderPaintSwatches(g);
        renderStats(g);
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

    private static final String[] STAT_NAMES = {"Health", "Speed", "Attack", "Defence", "Senses", "Jump"};
    private static final double[] STAT_MAX = {60, 0.5, 20, 15, 24, 1.2};

    private void renderStats(GuiGraphics g) {
        int x = rightX, w = rightW, y = 20 + 20 + 18 + 20 + 26;
        CreatureProfile before = StatCalculator.profile(original, PartDataLoader.INSTANCE);
        CreatureProfile now = StatCalculator.profile(draft, PartDataLoader.INSTANCE);
        double[] b = values(before.stats()), n = values(now.stats());
        int barX = x + 44, barW = w - 46;
        for (int i = 0; i < 6; i++) {
            int ry = y + i * 10;
            g.drawString(font, STAT_NAMES[i], x, ry, 0xCCCCCC, false);
            g.fill(barX, ry + 1, barX + barW, ry + 7, 0xFF303030);
            int fillW = (int) (barW * Math.min(1, n[i] / STAT_MAX[i]));
            int baseW = (int) (barW * Math.min(1, b[i] / STAT_MAX[i]));
            int colour = n[i] > b[i] + 1e-6 ? 0xFF60D060 : n[i] < b[i] - 1e-6 ? 0xFFD06060 : 0xFFC9A227;
            g.fill(barX, ry + 1, barX + fillW, ry + 7, colour);
            g.fill(barX + baseW, ry, barX + baseW + 1, ry + 8, 0xFFFFFFFF); // marker: current creature
        }
        y += 64;

        g.drawString(font, "Complexity " + now.complexity() + "/" + GenomeValidator.MAX_COMPLEXITY, x, y,
                now.complexity() > GenomeValidator.MAX_COMPLEXITY ? 0xFF6060 : 0xCCCCCC, false);
        y += 10;
        int cost = StatCalculator.editCost(original, draft, PartDataLoader.INSTANCE);
        g.drawString(font, "Cost " + cost + " DNA  (have " + ClientState.dna() + ")", x, y,
                cost > ClientState.dna() ? 0xFF6060 : 0xCCCCCC, false);
        y += 10;
        dev.primordia.core.progress.Diet diet = dev.primordia.core.progress.Diet.of(draft, PartDataLoader.INSTANCE);
        g.drawString(font, "Diet: " + switch (diet) {
            case NONE -> "can't eat (add a mouth)";
            case HERBIVORE -> "herbivore (plants)";
            case CARNIVORE -> "carnivore (meat, fish)";
            case OMNIVORE -> "omnivore (anything)";
        }, x, y, diet == dev.primordia.core.progress.Diet.NONE ? 0xFFB060 : 0xCCCCCC, false);
        y += 10;
        if (!now.abilities().isEmpty()) {
            String abilities = String.join(", ", now.abilities().stream().map(EditorScreen::prettyName).sorted().toList());
            for (var line : font.split(Component.literal(abilities), w)) {
                g.drawString(font, line, x, y, 0x9FD0FF, false);
                y += 9;
            }
        }
        List<GenomeValidator.Violation> problems = problems();
        if (!problems.isEmpty()) {
            for (var line : font.split(Component.literal(problems.get(0).message()), w)) {
                g.drawString(font, line, x, y, 0xFF6060, false);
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
        if (walking) walkPhase += rig.plan().frequency(1.5) * dt;
        double time = now / 1e9;
        CreatureRig.Pose pose = rig.pose(new CreatureRig.Motion(walkPhase, time, 0, walking ? 1 : 0), CreatureRig.FLAT);
        var look = dev.primordia.neoforge.client.look.CreatureLooks.get(draft, rig);
        List<OrientedBox> boxes = BodyMesher.build(draft, PartDataLoader.INSTANCE, rig, pose,
                new CreatureRig.Motion(walkPhase, time, 0, walking ? 1 : 0), 0, look.look(), dev.primordia.core.look.FaceInput.NONE);

        int cx = (prevX0 + prevX1) / 2, cy = (prevY0 + prevY1) / 2;
        double size = Math.max(draft.spineLength() + 0.6, rig.bodyHeight() + draft.maxRadius() * 2 + 0.4);
        float scale = (float) (Math.min(prevX1 - prevX0, prevY1 - prevY0) * 0.8 / size);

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

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (inPreview(mx, my)) {
            dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            yaw += (float) dx * 1.5f;
            pitch = Math.max(-60, Math.min(80, pitch + (float) dy));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- text helpers ------------------------------------------------------------------------------------

    /** "primordia:leg_stout" → "Leg stout". */
    public static String prettyName(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        String s = path.replace('_', ' ');
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String describe(PartDefinition def) {
        Stats s = def.stats();
        List<String> bits = new ArrayList<>();
        if (s.health() != 0) bits.add(String.format(Locale.ROOT, "%+.0f health", s.health()));
        if (s.speed() != 0) bits.add(String.format(Locale.ROOT, "%+.2f speed", s.speed()));
        if (s.attack() != 0) bits.add(String.format(Locale.ROOT, "%+.0f attack", s.attack()));
        if (s.defence() != 0) bits.add(String.format(Locale.ROOT, "%+.0f defence", s.defence()));
        if (s.perception() != 0) bits.add(String.format(Locale.ROOT, "%+.0f senses", s.perception()));
        if (s.jump() != 0) bits.add(String.format(Locale.ROOT, "%+.2f jump", s.jump()));
        for (String a : def.abilities()) bits.add("ability: " + prettyName(a));
        if (def.diet() != dev.primordia.core.progress.Diet.NONE) bits.add("diet: " + def.diet().id());
        bits.add("complexity " + def.complexity());
        return prettyName(def.id()) + " (" + def.cost() + " DNA)\n" + String.join(", ", bits);
    }

    private static String angleName(double a) {
        if (a < 22.5 || a >= 337.5) return "top";
        if (a < 67.5) return "upper right";
        if (a < 112.5) return "right";
        if (a < 157.5) return "lower right";
        if (a < 202.5) return "bottom";
        if (a < 247.5) return "lower left";
        if (a < 292.5) return "left";
        return "upper left";
    }
}
