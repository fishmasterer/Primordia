package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.WhistleRules;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.WorkPips;
import dev.primordia.neoforge.network.JobPickPayload;
import dev.primordia.neoforge.network.JobWheelPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Bone Whistle's job wheel (job system redesign, "Whistle"): the jobs one creature may take, with its skill in
 * each, around the cursor. A click picks one: a tribe member is pinned to it. A pinned member's wheel also offers
 * Unpin. Esc or a click in the middle picks nothing. The game doesn't pause.
 */
public class JobWheelScreen extends Screen implements PadWheel {
    static final int RING = 64, DEAD = 16;
    private final JobWheelPayload wheel;
    private final List<JobWheelPayload.Option> wedges = new ArrayList<>();
    private int hovered = -1;
    private final PadWheel.Aim aim = new PadWheel.Aim();

    JobWheelScreen(JobWheelPayload wheel) {
        super(Component.translatable("primordia.ui.jobs.wheel_title", wheel.name()));
        this.wheel = wheel;
        wedges.addAll(wheel.options());
        if (wheel.pinned()) wedges.add(new JobWheelPayload.Option("", 0)); // Unpin
    }

    public static void open(JobWheelPayload msg) {
        if (msg.options().isEmpty()) return;
        Minecraft.getInstance().setScreen(new JobWheelScreen(msg));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // No dimming: you still see the creature you picked.
    }

    private String label(JobWheelPayload.Option o) {
        if (o.job().isEmpty()) return Tidepool.tr("jobs.unpin");
        String name = o.job().equals("idle") ? Tidepool.tr("jobs.wheel_none") : Tidepool.tr("journal.pack.job." + o.job());
        return o.skill() > 0 && o.pips() == 0 ? name + " " + String.format(Locale.ROOT, "%.1f", o.skill()) : name;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int cx = width / 2, cy = height / 2;
        hovered = aim.wedge(mouseX, mouseY, cx, cy, wedges.size(), DEAD);
        float best = 0;
        for (var o : wedges) best = Math.max(best, o.skill());
        for (int i = 0; i < wedges.size(); i++) {
            var o = wedges.get(i);
            double a = Math.toRadians(i * 360.0 / wedges.size());
            int x = cx + (int) Math.round(Math.sin(a) * RING), y = cy - (int) Math.round(Math.cos(a) * RING);
            String text = label(o);
            int tw = font.width(text), w = tw + (o.pips() > 0 ? WorkPips.W + 5 : 0);
            boolean on = i == hovered, current = o.job().equals(wheel.current());
            g.fill(x - w / 2 - 4, y - 7, x + w / 2 + 4, y + 7, on ? 0xC0B08020 : current ? 0xA0305030 : 0x90000000);
            int colour = on ? 0xFFFFFFFF : best > 0 && o.skill() >= best ? Tidepool.SAND : 0xFFD8D0B0;
            g.drawString(font, text, x - w / 2, y - 4, colour);
            if (o.pips() > 0) WorkPips.draw(g, o.pips(), x - w / 2 + tw + 5, y - 3, WorkPips.ON, WorkPips.OFF);
        }
        g.drawCenteredString(font, getTitle(), cx, cy - RING - 24, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hovered = WhistleRules.wedge(mouseX - width / 2.0, mouseY - height / 2.0, wedges.size(), DEAD);
        pick();
        return true;
    }

    @Override
    public void padAim(float x, float y) {
        aim.stick(x, y);
    }

    @Override
    public boolean touchPoints() { return hovered >= 0; }

    @Override
    public void padConfirm() {
        pick();
    }

    private void pick() {
        if (hovered >= 0 && hovered < wedges.size())
            PacketDistributor.sendToServer(new JobPickPayload(wheel.entityId(), wedges.get(hovered).job()));
        onClose();
    }
}
