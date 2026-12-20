package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.CreatureMovePayload;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload.Row;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Nest's Creatures tab: three columns, Pack (your companions within 16 blocks), This Nest (its residents) and
 * Storage (shared by all your Nests), each with a small picture of the body. Pick a creature, then the button for
 * where it goes. A resident's Job button gives it the next job its diet and the Nest's level allow. The server
 * checks every move and sends the tab again.
 */
public class CreaturesScreen extends Screen {
    private OpenCreaturesPayload view;
    @Nullable private UUID selected;
    private int selectedPlace = -1;
    private final int[] scroll = new int[3];
    private final TidepoolButton[] moveTo = new TidepoolButton[3];
    private TidepoolButton jobButton;

    private static final Theme T = Theme.NEST;
    private static final int W = 400, H = 230, ROW = 24, TOP = 40;
    private static final String[] PLACE_KEY = {"creatures.pack", "creatures.nest", "creatures.storage"};
    private static final String[] MOVE_KEY = {"creatures.to_pack", "creatures.to_nest", "creatures.to_storage"};

    public CreaturesScreen(OpenCreaturesPayload view) {
        super(Component.literal("Creatures"));
        this.view = view;
    }

    static void open(OpenCreaturesPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CreaturesScreen s && s.view.pos().equals(msg.pos())) s.refresh(msg);
        else mc.setScreen(new CreaturesScreen(msg));
    }

    private void refresh(OpenCreaturesPayload msg) {
        view = msg;
        if (selected != null && rows(selectedPlace).stream().noneMatch(r -> r.id().equals(selected))) {
            selected = null;
            selectedPlace = -1;
        }
        for (int c = 0; c < 3; c++) scroll[c] = Math.max(0, Math.min(scroll[c], rows(c).size() - visibleRows()));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int columnWidth() {
        return (frame().w() - 24 - 2 * 8) / 3;
    }

    private int columnX(int c) {
        return frame().x() + 12 + c * (columnWidth() + 8);
    }

    private int visibleRows() {
        return Math.max(1, (frame().h() - TOP - 34) / ROW);
    }

    private List<Row> rows(int place) {
        List<Row> out = new ArrayList<>();
        for (Row r : view.rows()) if (r.place() == place) out.add(r);
        return out;
    }

    private int capacity(int place) {
        return switch (place) {
            case OpenCreaturesPayload.PACK -> view.packLimit();
            case OpenCreaturesPayload.NEST -> view.nestCapacity();
            default -> view.storageCapacity();
        };
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        addRenderableWidget(TidepoolButton.of(Tidepool.tr("creatures.back"),
                b -> PacketDistributor.sendToServer(new NestActionPayload(view.pos(), NestActionPayload.BACK)), f.x() + 12, f.bottom() - 26, 60).theme(T));
        jobButton = addRenderableWidget(TidepoolButton.of(Tidepool.tr("creatures.job"), b -> {
            if (selected != null && selectedPlace == OpenCreaturesPayload.NEST)
                PacketDistributor.sendToServer(new CreatureMovePayload(view.pos(), selected, OpenCreaturesPayload.NEST, OpenCreaturesPayload.NEST));
        }, f.x() + 76, f.bottom() - 26, 60).theme(T));
        int x = f.right() - 12;
        for (int place = 2; place >= 0; place--) {
            final int to = place;
            x -= 56;
            moveTo[place] = addRenderableWidget(TidepoolButton.of(Tidepool.tr(MOVE_KEY[place]), b -> move(to), x, f.bottom() - 26, 52).theme(T));
            x -= 4;
        }
    }

    private void move(int to) {
        if (selected == null || selectedPlace < 0 || selectedPlace == to) return;
        PacketDistributor.sendToServer(new CreatureMovePayload(view.pos(), selected, selectedPlace, to));
    }

    private boolean canMove(int to) {
        if (selected == null || selectedPlace == to) return false;
        if ((to == OpenCreaturesPayload.NEST || selectedPlace == OpenCreaturesPayload.NEST) && !view.owner()) return false;
        Row r = rows(selectedPlace).stream().filter(x -> x.id().equals(selected)).findFirst().orElse(null);
        if (r == null || !r.here()) return false;
        return view.count(to) < capacity(to);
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
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        for (int c = 0; c < 3; c++) {
            int i = rowAt(c, mx, my);
            if (i < 0) continue;
            Row r = rows(c).get(i);
            boolean same = r.id().equals(selected);
            selected = same ? null : r.id();
            selectedPlace = same ? -1 : c;
            Tidepool.click();
            return true;
        }
        return false;
    }

    /** The row index under the mouse in column {@code c}, or -1. */
    private int rowAt(int c, double mx, double my) {
        int x = columnX(c), w = columnWidth();
        if (mx < x || mx >= x + w || my < frame().y() + TOP) return -1;
        int k = (int) ((my - frame().y() - TOP) / ROW);
        if (k >= visibleRows()) return -1;
        int i = k + scroll[c];
        return i < rows(c).size() ? i : -1;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        for (int c = 0; c < 3; c++) {
            int x = columnX(c);
            if (mx >= x && mx < x + columnWidth()) {
                scroll[c] = Math.max(0, Math.min(scroll[c] - (int) Math.signum(dy), rows(c).size() - visibleRows()));
                return true;
            }
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, Tidepool.tr("creatures.title"), f.cx(), f.y() + 4);
        for (int place = 0; place < 3; place++) moveTo[place].active = canMove(place);
        jobButton.visible = selected != null && selectedPlace == OpenCreaturesPayload.NEST && view.owner();
        super.render(g, mouseX, mouseY, partialTick);

        int cw = columnWidth(), vis = visibleRows();
        for (int c = 0; c < 3; c++) {
            int x = columnX(c);
            List<Row> rows = rows(c);
            String head = Tidepool.tr(PLACE_KEY[c]) + "  " + rows.size() + "/" + capacity(c);
            T.heading(g, font, head, x, f.y() + 26, cw);
            if (c == OpenCreaturesPayload.NEST && !view.owner()) {
                drawWrapped(g, Tidepool.tr("creatures.not_owner"), x + 2, f.y() + TOP + 4, cw - 4);
                continue;
            }
            if (rows.isEmpty()) g.drawString(font, Tidepool.tr("creatures.empty"), x + 4, f.y() + TOP + 6, T.cardMuted(), false);
            for (int k = 0; k < vis && k + scroll[c] < rows.size(); k++) {
                Row r = rows.get(k + scroll[c]);
                int y = f.y() + TOP + k * ROW;
                boolean sel = r.id().equals(selected);
                boolean hot = mouseX >= x && mouseX < x + cw && mouseY >= y && mouseY < y + ROW - 2;
                if (sel || hot) T.cardSelected(g, x, y, cw, ROW - 2);
                else T.card(g, x, y, cw, ROW - 2);
                r.genome().ifPresent(genome -> CreaturePortrait.draw(g, genome, x + 2, y + 1, x + 22, y + ROW - 3,
                        CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, genome.name().hashCode(), false, true)));
                int tx = x + 25;
                g.drawString(font, Tidepool.fit(font, r.name(), cw - 30), tx, y + 3, r.here() ? T.cardText() : T.cardMuted(), false);
                if (!r.job().isEmpty()) {
                    String job = Tidepool.tr("job." + r.job());
                    g.drawString(font, job, x + cw - 4 - font.width(job), y + 3, T.dna(), false);
                }
                if (!r.here()) g.drawString(font, Tidepool.tr("creatures.away"), tx, y + 12, T.cardMuted(), false);
                else if (r.health() >= 0) Theme.SPECIMEN.bar(g, tx, y + 13, cw - 30, r.health(), Tidepool.ATTACK);
            }
            if (scroll[c] > 0) Tidepool.centred(g, font, "^", x + cw / 2, f.y() + TOP - 8, T.cardMuted(), false);
            if (scroll[c] + vis < rows.size()) Tidepool.centred(g, font, "v", x + cw / 2, f.y() + TOP + vis * ROW - 2, T.cardMuted(), false);
        }
        if (selected == null) drawWrapped(g, Tidepool.tr("creatures.hint"), f.x() + 80, f.bottom() - 28, f.w() - 80 - 3 * 56 - 16);
        if (jobButton.visible && jobButton.isHovered())
            T.tooltip(g, font, List.of(Tidepool.tr("creatures.job"), Tidepool.tr("creatures.job.tip"), Tidepool.tr("creatures.job.tip2")), mouseX, mouseY, width, height);
    }

    private void drawWrapped(GuiGraphics g, String s, int x, int y, int w) {
        int line = 0;
        for (var seq : font.split(Component.literal(s), w)) g.drawString(font, seq, x, y + 10 * line++, T.text(), false);
    }
}
