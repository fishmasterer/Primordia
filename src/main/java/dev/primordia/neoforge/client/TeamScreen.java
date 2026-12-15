package dev.primordia.neoforge.client;

import dev.primordia.neoforge.network.TeamActionPayload;
import dev.primordia.neoforge.network.TeamInfoPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import dev.primordia.neoforge.client.ui.Theme;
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

    /** The team screen is a camp hide with lacing and a painted band. */
    private static final Theme T = Theme.CAMP;

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = Tidepool.frame(width, height, 260, 190);
        leave = addRenderableWidget(TidepoolButton.of("Leave team", b -> {
            PacketDistributor.sendToServer(new TeamActionPayload(true));
            b.active = false;
        }, f.right() - 12 - 90, f.bottom() - 30, 90).theme(T));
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
        T.panel(g, f);
        String title = last.inTeam() ? "Your Team" : "No Team Yet";
        T.titlePlate(g, font, title, f.cx(), f.y() + 4);
        int x = f.x() + 12, y = f.y() + 24, w = f.w() - 24;
        if (!last.inTeam()) {
            Tidepool.glyphLarge(g, "team", f.cx() - 16, y);
            y += 38;
            String[] help = last.scoreboard()
                    ? new String[]{"Teams on this server follow the", "scoreboard. Ask an admin to add you."}
                    : new String[]{"Craft a Kinship Charm (bone, string,", "gold nugget) and use it on a player.",
                    "They use theirs on you to accept.", "", "Teammates can revive you, use your", "Nest, and your packs defend each other."};
            for (String line : help) {
                Tidepool.centred(g, font, line, f.cx(), y, T.text(), false);
                y += 11;
            }
            for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
            return;
        }
        String count = last.members().size() + " of " + last.maxSize() + " members";
        Tidepool.centred(g, font, count, f.cx(), y - 4, T.muted(), false);
        y += 8;
        for (TeamInfoPayload.Member m : last.members()) {
            if (y + 26 > f.bottom() - 32) break;
            if (m.self()) T.cardSelected(g, x, y, w, 26);
            else T.card(g, x, y, w, 26);
            Tidepool.medallion(g, x + 1, y + 1, m.downed());
            Tidepool.glyph(g, m.downed() ? "rapport" : "team", x + 5, y + 5);
            if (m.downed()) Tidepool.icon(g, "downed", x + 8, y + 8);
            Tidepool.medallionRim(g, x + 1, y + 1, m.downed());
            int down = 0xFFA4301E;
            g.drawString(font, Tidepool.fit(font, m.name() + (m.self() ? " (you)" : ""), w - 80), x + 30, y + 5, m.downed() ? down : T.cardText(), false);
            g.drawString(font, Tidepool.fit(font, m.state(), w - 80), x + 30, y + 15, m.downed() ? down : T.cardMuted(), false);
            String lv = "Lv " + m.level();
            Tidepool.right(g, font, lv, x + w - 8, y + 10, T.head(), false);
            y += 29;
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }
}
