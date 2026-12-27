package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The creatures that crew the ship, at the Ship's Nest. Left: a row for each bunk, with who has it, the job (press it for the
 * next one it can do) and what that does. Right: your own creatures that could come, best first, each a button that brings it aboard.
 */
public class ShipmatesScreen extends Screen {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 384, H = 206, TOP = 40, PITCH = 26, FACE = 22, LEFT = 226;

    private record Row(UUID id, String name, Optional<Genome> body, String job, int pips, boolean hungry, boolean relieved, boolean mine, String owner) {
        static Row of(CompoundTag t) {
            return new Row(t.getUUID("Id"), t.getString("Name"), GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, t.getCompound("Body")).result(), t.getString("Job"), t.getInt("Pips"),
                    t.getBoolean("Hungry"), t.getBoolean("Relieved"), t.getBoolean("Mine"), t.getString("Owner"));
        }
    }

    private List<Row> crew = List.of(), could = List.of();
    private int places, page, pages;
    private boolean may;

    public ShipmatesScreen(CompoundTag t) {
        super(Component.literal(Tidepool.tr("voyage.mates.title")));
        read(t);
    }

    private void read(CompoundTag t) {
        crew = rows(t, "Crew");
        could = rows(t, "Could");
        places = t.getInt("Places");
        page = t.getInt("Page");
        pages = Math.max(1, t.getInt("Pages"));
        may = t.getBoolean("May");
    }

    private static List<Row> rows(CompoundTag t, String key) {
        List<Row> out = new ArrayList<>();
        for (Tag x : t.getList(key, Tag.TAG_COMPOUND)) out.add(Row.of((CompoundTag) x));
        return out;
    }

    /** The server took a change. Whoever plays with a controller stays on the button they pressed. */
    void refresh(CompoundTag t) {
        int at = getFocused() == null ? -1 : children().indexOf(getFocused());
        read(t);
        rebuildWidgets();
        if (at >= 0 && !children().isEmpty()) setFocused(children().get(Math.min(at, children().size() - 1)));
    }

    private void send(String act, UUID who, int to) {
        PacketDistributor.sendToServer(new VoyagePayloads.MateAct(act, who, to));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private int rowY(int i) {
        return frame().y() + TOP + i * PITCH;
    }

    private int right() {
        return frame().x() + LEFT + 10;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        int x = f.x() + 12;
        for (int i = 0; i < crew.size(); i++) {
            Row r = crew.get(i);
            if (may) addRenderableWidget(TidepoolButton.tide(Component.literal(job(r.job)), b -> send("job", r.id, page))
                    .bounds(x + LEFT - 12 - 76, rowY(i) + 3, 56, 16).theme(T).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.mates.job.tip")))).build());
            if (r.mine) addRenderableWidget(TidepoolButton.tide(Component.literal("×"), b -> send("home", r.id, page))
                    .bounds(x + LEFT - 12 - 18, rowY(i) + 3, 14, 16).theme(T).tooltip(Tooltip.create(Component.literal(Tidepool.tr("voyage.mates.home", r.name)))).build());
        }
        boolean room = crew.size() < places;
        for (int i = 0; i < could.size(); i++) {
            Row r = could.get(i);
            TidepoolButton add = addRenderableWidget(TidepoolButton.tide(Component.literal("+"), b -> send("add", r.id, page))
                    .bounds(f.right() - 12 - 16, rowY(i) + 3, 16, 16).theme(T).tooltip(Tooltip.create(Component.literal(Tidepool.tr(room ? "voyage.mates.add" : "voyage.mates.full", r.name)))).build());
            add.active = room;
        }
        if (pages > 1) for (int by : new int[]{-1, 1}) addRenderableWidget(TidepoolButton.of(by < 0 ? "<" : ">",
                b -> send("page", new UUID(0, 0), Math.floorMod(page + by, pages)), f.right() - 12 - (by < 0 ? 34 : 16), f.y() + 20, 16).theme(T));
    }

    private static String job(String id) {
        return Tidepool.tr("voyage.mates.job." + (id.isEmpty() ? "off" : id));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        T.panel(g, frame());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        int x = f.x() + 12;
        T.titlePlate(g, font, Tidepool.tr("voyage.mates.title"), f.cx(), f.y() + 4);
        g.drawString(font, Tidepool.tr("voyage.mates.crew", crew.size(), places), x, f.y() + 25, T.head(), false);
        g.fill(right() - 6, f.y() + 24, right() - 5, f.bottom() - 12, 0x409CC0E4);
        for (int i = 0; i < Math.max(places, crew.size()); i++) {
            int y = rowY(i);
            if (i < crew.size()) mate(g, crew.get(i), x, y);
            else {
                g.renderOutline(x, y, FACE, FACE, 0x409CC0E4);
                g.drawString(font, Tidepool.tr("voyage.mates.empty"), x + FACE + 6, y + 7, Tidepool.mix(T.muted(), 0xFF10263C, 0.45), false);
            }
        }
        if (!may) {
            lines(g, Tidepool.tr("voyage.mates.not_yours"));
            return;
        }
        g.drawString(font, Tidepool.tr("voyage.mates.could"), right(), f.y() + 25, T.head(), false);
        if (could.isEmpty()) lines(g, Tidepool.tr("voyage.mates.none"));
        for (int i = 0; i < could.size(); i++) {
            Row r = could.get(i);
            int y = rowY(i), tx = right() + FACE + 6;
            face(g, r, right(), y);
            g.drawString(font, Tidepool.fit(font, r.name, f.right() - 32 - tx), tx, y + 2, T.text(), false);
            if (r.job.isEmpty()) g.drawString(font, Tidepool.tr("voyage.mates.no_job"), tx, y + 12, T.muted(), false);
            else {
                g.drawString(font, job(r.job), tx, y + 12, T.muted(), false);
                WorkPips.draw(g, r.pips, tx + font.width(job(r.job)) + 5, y + 14, WorkPips.ON, WorkPips.OFF);
            }
        }
    }

    private void lines(GuiGraphics g, String s) {
        int y = frame().y() + TOP + 2;
        for (var line : font.split(Component.literal(s), frame().right() - 12 - right())) {
            g.drawString(font, line, right(), y, T.muted(), false);
            y += 10;
        }
    }

    /** One that crews the ship: its face, its name and how good it is at its job, and what it does or why it doesn't. */
    private void mate(GuiGraphics g, Row r, int x, int y) {
        face(g, r, x, y);
        int tx = x + FACE + 6, w = LEFT - 12 - 80 - FACE - 6;
        String name = Tidepool.fit(font, r.owner.isEmpty() ? r.name : Tidepool.tr("voyage.mates.of", r.name, r.owner), w - 24);
        g.drawString(font, name, tx, y + 2, T.text(), false);
        if (!r.job.isEmpty()) WorkPips.draw(g, r.pips, tx + font.width(name) + 5, y + 4, WorkPips.ON, WorkPips.OFF);
        String does = r.relieved ? "voyage.mates.relieved" : r.hungry ? "voyage.mates.hungry" : "voyage.mates.does." + (r.job.isEmpty() ? "off" : r.job);
        g.drawString(font, Tidepool.fit(font, Tidepool.tr(does), w), tx, y + 12, r.hungry && !r.relieved ? Tidepool.BAD_LIGHT : T.muted(), false);
    }

    private void face(GuiGraphics g, Row r, int x, int y) {
        g.fill(x, y, x + FACE, y + FACE, 0x50081624);
        g.renderOutline(x, y, FACE, FACE, 0x709CC0E4);
        r.body.ifPresent(b -> CreaturePortrait.bust(g, b, x + 1, y + 1, x + FACE - 1, y + FACE - 1));
    }
}
