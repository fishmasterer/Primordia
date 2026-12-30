package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.ValueSlider;
import dev.primordia.core.civ.Anthem;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.AnthemPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Writes a town's anthem: a sheet of 16 steps by 25 pitches, one note a step, with its tempo, lead, drums and what is heard
 * under it beside. Play it is heard by the writer alone; Keep it makes it the town's.
 */
public class AnthemScreen extends Screen implements Slides, Busy {
    private static final Theme T = Theme.CIV;
    private static final int W = 400, H = 226, CELL_W = 14, CELL_H = 6, SIDE_W = 120;
    private static final int LINE = 0xFFB9A884, SHEET = 0xFFE9DEC4, DARK = 0xFFDCCFB0, NOTE = 0xFF3A6EA5, HEAD = 0x553E8E4E;

    private AnthemPayloads.Open open;
    private Anthem tune;
    private TidepoolButton keep, play;
    /** The note a drag paints on, so that a drag draws a line and a click takes a note away. */
    private int dragged = -1;

    public AnthemScreen(AnthemPayloads.Open msg) {
        super(Component.literal("Anthem"));
        open = msg;
        tune = Anthem.draft(msg.tune()).orElseGet(Anthem::blank);
    }

    public static void open(AnthemPayloads.Open msg) {
        Minecraft.getInstance().setScreen(new AnthemScreen(msg));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int gridX() {
        return frame().x() + 34;
    }

    private int gridY() {
        return frame().y() + 26;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int x = f.right() - 12 - SIDE_W, y = f.y() + 26;
        y = choice(x, y, "tempo", Anthem.Tempo.values(), tune.tempo(), v -> new Anthem(tune.steps(), v, tune.voice(), tune.drums(), tune.bed()));
        y = choice(x, y, "voice", Anthem.Voice.values(), tune.voice(), v -> new Anthem(tune.steps(), tune.tempo(), v, tune.drums(), tune.bed()));
        y = choice(x, y, "drums", Anthem.Drums.values(), tune.drums(), v -> new Anthem(tune.steps(), tune.tempo(), tune.voice(), v, tune.bed()));
        y = choice(x, y, "bed", Anthem.Bed.values(), tune.bed(), v -> new Anthem(tune.steps(), tune.tempo(), tune.voice(), tune.drums(), v));
        addRenderableWidget(new ValueSlider(x, y + 4, SIDE_W, 16, Tidepool.tr("anthem.volume"), 0, 100, PrimordiaClientConfig.ANTHEM_VOLUME.get(),
                v -> String.valueOf(Math.round(v)), v -> PrimordiaClientConfig.ANTHEM_VOLUME.set((int) Math.round(v))));

        int by = f.bottom() - 30, bx = f.x() + 12;
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("anthem.close"), b -> onClose(), bx, by, 56).theme(T));
        play = addRenderableWidget(TidepoolButton.of("", b -> {
            if (AnthemPlayer.step(tune) >= 0) AnthemPlayer.stop();
            else AnthemPlayer.preview(tune);
        }, bx + 60, by, 56).theme(T));
        var clear = addRenderableWidget(TidepoolButton.of(Tidepool.tr("anthem.clear"), b -> change(Anthem.blank().steps()), bx + 120, by, 56).theme(T));
        clear.active = open.may();
        if (open.stand()) {
            var in = addRenderableWidget(TidepoolButton.of(Tidepool.tr("anthem.play_in"), b -> {
                PacketDistributor.sendToServer(new AnthemPayloads.Write(open.pos(), ""));
                onClose();
            }, bx + 180, by, 70).theme(T));
            in.active = open.may();
            in.setTooltip(Tooltip.create(Component.literal(Tidepool.tr("anthem.play_in.tip", Anthem.LEAST, Anthem.STEPS))));
        }
        keep = addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("anthem.keep")), b -> {
            PacketDistributor.sendToServer(new AnthemPayloads.Write(open.pos(), tune.encode()));
            onClose();
        }).bounds(f.right() - 12 - 90, by, 90, Tidepool.BUTTON_H).theme(T).primary().build());
        update();
    }

    /** One choice as a button that goes to the next with each press. */
    private <E extends Enum<E>> int choice(int x, int y, String what, E[] all, E now, Function<E, Anthem> with) {
        var b = addRenderableWidget(TidepoolButton.of(Tidepool.tr("anthem." + what, Tidepool.tr("anthem." + what + "." + Anthem.id(now))), p -> {
            tune = with.apply(all[(now.ordinal() + (hasShiftDown() ? all.length - 1 : 1)) % all.length]);
            AnthemPlayer.stop();
            rebuildWidgets();
        }, x, y, SIDE_W).theme(T));
        b.active = open.may();
        return y + Tidepool.BUTTON_H + 4;
    }

    private void change(List<Integer> steps) {
        AnthemPlayer.stop();
        tune = new Anthem(steps, tune.tempo(), tune.voice(), tune.drums(), tune.bed());
        update();
    }

    private void update() {
        keep.active = open.may() && tune.valid() && !tune.encode().equals(open.tune());
        play.active = tune.notes() > 0;
        play.setMessage(Component.literal(Tidepool.tr(AnthemPlayer.step(tune) >= 0 ? "anthem.stop" : "anthem.play")));
    }

    @Override
    public void tick() {
        update();
    }

    @Override
    public void removed() {
        AnthemPlayer.stop();
        PrimordiaClientConfig.SPEC.save();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("anthem.title", open.town()), f.cx(), f.y() + 4);
        int x = gridX(), y = gridY(), w = Anthem.STEPS * CELL_W, h = Anthem.PITCHES * CELL_H;
        T.card(g, x - 22, y - 4, w + 28, h + 8);
        for (int p = 0; p < Anthem.PITCHES; p++) {
            int row = y + (Anthem.PITCHES - 1 - p) * CELL_H;
            g.fill(x, row, x + w, row + CELL_H, sharp(p) ? DARK : SHEET);
        }
        for (int s = 0; s <= Anthem.STEPS; s++) g.fill(x + s * CELL_W, y, x + s * CELL_W + 1, y + h, s % 4 == 0 ? T.cardText() : LINE);
        // The note block starts at F sharp, so its three F sharps mark the two octaves.
        for (int p = 0; p < Anthem.PITCHES; p += 12) g.drawString(font, Tidepool.tr("anthem.octave"), x - 17, y + (Anthem.PITCHES - 1 - p) * CELL_H - 1, T.cardText(), false);
        int now = AnthemPlayer.step(tune);
        if (now >= 0) g.fill(x + now * CELL_W, y, x + (now + 1) * CELL_W, y + h, HEAD);
        for (int s = 0; s < Anthem.STEPS; s++) {
            int n = tune.steps().get(s);
            if (n == Anthem.REST) continue;
            int row = y + (Anthem.PITCHES - 1 - n) * CELL_H;
            g.fill(x + s * CELL_W + 2, row, x + (s + 1) * CELL_W - 1, row + CELL_H, NOTE);
        }
        int[] at = cell(mouseX, mouseY);
        if (at != null && open.may()) {
            int row = y + (Anthem.PITCHES - 1 - at[1]) * CELL_H;
            g.fill(x + at[0] * CELL_W + 2, row, x + (at[0] + 1) * CELL_W - 1, row + CELL_H, 0x663A6EA5);
        }
        int sx = f.right() - 12 - SIDE_W, sy = f.y() + 26 + 4 * (Tidepool.BUTTON_H + 4) + 28;
        String count = tune.notes() < Anthem.LEAST ? Tidepool.tr("anthem.few", tune.notes(), Anthem.LEAST) : Tidepool.tr("anthem.notes", tune.notes());
        for (String line : new String[]{open.may() ? count : Tidepool.tr("anthem.rank"), open.by().isEmpty() ? "" : Tidepool.tr("anthem.by", open.by())})
            for (var l : font.split(Component.literal(line), SIDE_W)) {
                g.drawString(font, l, sx, sy, T.text(), false);
                sy += 10;
            }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }

    /** Whether a pitch is a black key; the note block's 0 is F sharp. */
    private static boolean sharp(int pitch) {
        return List.of(1, 3, 6, 8, 10).contains((pitch + 6) % 12);
    }

    /** The step and pitch under the mouse, or null. */
    private int[] cell(double mx, double my) {
        double x = mx - gridX(), y = my - gridY();
        if (x < 0 || y < 0 || x >= Anthem.STEPS * CELL_W || y >= Anthem.PITCHES * CELL_H) return null;
        return new int[]{(int) (x / CELL_W), Anthem.PITCHES - 1 - (int) (y / CELL_H)};
    }

    private void put(int step, int pitch) {
        List<Integer> steps = new ArrayList<>(tune.steps());
        if (steps.get(step) == pitch) return;
        steps.set(step, pitch);
        change(steps);
    }

    @Override
    public void busy(Places to) {
        to.gui(gridX(), gridY(), Anthem.STEPS * CELL_W, Anthem.PITCHES * CELL_H);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int[] at = cell(mx, my);
        if (at == null || !open.may() || button > 1) return super.mouseClicked(mx, my, button);
        boolean away = button == 1 || tune.steps().get(at[0]) == at[1];
        put(at[0], away ? Anthem.REST : at[1]);
        dragged = away ? -1 : at[0];
        if (!away) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvent.createVariableRangeEvent(net.minecraft.resources.ResourceLocation.parse(tune.voice().sound())),
                Anthem.pitch(at[1]), PrimordiaClientConfig.ANTHEM_VOLUME.get() / 100f));
        return true;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return cell(x, y) != null ? dev.primordia.core.phone.Finger.Slide.DRAG : Slides.covered(this, x, y) ? dev.primordia.core.phone.Finger.Slide.WHEEL : dev.primordia.core.phone.Finger.Slide.NONE;
    }


    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        int[] at = cell(mx, my);
        if (dragged < 0 || at == null || button != 0) return super.mouseDragged(mx, my, button, dx, dy);
        dragged = at[0];
        put(at[0], at[1]);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragged = -1;
        return super.mouseReleased(mx, my, button);
    }
}
