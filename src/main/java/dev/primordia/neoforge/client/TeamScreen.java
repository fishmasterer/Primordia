package dev.primordia.neoforge.client;

import dev.primordia.neoforge.network.TeamActionPayload;
import dev.primordia.neoforge.network.TeamInfoPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** The team screen (K): your team's members with their level and state, and a leave button. */
public class TeamScreen extends Screen {
    /** The latest team the server sent, kept so the screen opens with something while it asks for an update. */
    static TeamInfoPayload last = new TeamInfoPayload(java.util.List.of(), 8, false);

    private Button leave;

    public TeamScreen() {
        super(Component.literal("Team"));
    }

    static void accept(TeamInfoPayload info) {
        last = info;
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof TeamScreen s) s.refresh();
    }

    @Override
    protected void init() {
        Tidepool.Rect f = Tidepool.frame(width, height, 260, 190);
        leave = addRenderableWidget(TidepoolButton.of("Leave team", b -> {
            PacketDistributor.sendToServer(new TeamActionPayload(true));
            b.active = false;
        }, f.right() - 10 - 90, f.bottom() - 28, 90));
        refresh();
        PacketDistributor.sendToServer(new TeamActionPayload(false));
    }

    private void refresh() {
        if (leave != null) leave.visible = leave.active = last.inTeam() && !last.scoreboard();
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
        Tidepool.Rect f = Tidepool.frame(width, height, 260, 190);
        Tidepool.panel(g, f);
        String title = last.inTeam() ? "Your Team" : "No Team Yet";
        int bw = Math.min(f.w() - 60, font.width(title) + 80);
        Tidepool.banner(g, f.cx() - bw / 2, f.y() - 5, bw, 22);
        Tidepool.glowText(g, font, title, f.cx() - font.width(title) / 2, f.y() + 2, Tidepool.GILT, Tidepool.GILT_SHADOW);
        int x = f.x() + 10, y = f.y() + 24, w = f.w() - 20;
        if (!last.inTeam()) {
            Tidepool.glyphLarge(g, "team", f.cx() - 16, y);
            y += 38;
            String[] help = last.scoreboard()
                    ? new String[]{"Teams on this server follow the", "scoreboard. Ask an admin to add you."}
                    : new String[]{"Craft a Kinship Charm (bone, string,", "gold nugget) and use it on a player.",
                    "They use theirs on you to accept.", "", "Teammates can revive you, use your", "Nest, and your packs defend each other."};
            for (String line : help) {
                Tidepool.centred(g, font, line, f.cx(), y, Tidepool.TEXT, false);
                y += 11;
            }
            for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
            return;
        }
        String count = last.members().size() + " / " + last.maxSize() + " members";
        Tidepool.centred(g, font, count, f.cx(), y - 4, Tidepool.MUTED, false);
        y += 8;
        for (TeamInfoPayload.Member m : last.members()) {
            if (y + 26 > f.bottom() - 32) break;
            if (m.self()) Tidepool.cardSelected(g, x, y, w, 26);
            else Tidepool.card(g, x, y, w, 26);
            Tidepool.medallion(g, x + 1, y + 1, m.downed());
            Tidepool.glyph(g, m.downed() ? "rapport" : "team", x + 5, y + 5);
            if (m.downed()) Tidepool.icon(g, "downed", x + 8, y + 8);
            Tidepool.medallionRim(g, x + 1, y + 1, m.downed());
            int nameColour = m.downed() ? Tidepool.BAD_LIGHT : m.self() ? Tidepool.GILT : Tidepool.TEXT;
            g.drawString(font, Tidepool.fit(font, m.name() + (m.self() ? " (you)" : ""), w - 120), x + 30, y + 5, nameColour, false);
            g.drawString(font, m.state(), x + 30, y + 15, m.downed() ? Tidepool.BAD : Tidepool.MUTED, false);
            // Level as a small gem badge on the right.
            String lv = "Lv " + m.level();
            Tidepool.chip(g, font, x + w - 8 - font.width(lv) - 8, y + 7, lv, Tidepool.SAND);
            y += 29;
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }
}
