package dev.primordia.neoforge.client;

import dev.primordia.neoforge.network.TeamActionPayload;
import dev.primordia.neoforge.network.TeamInfoPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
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
        leave = addRenderableWidget(Button.builder(Component.literal("Leave team"), b -> {
            PacketDistributor.sendToServer(new TeamActionPayload(true));
            b.active = false;
        }).bounds(width / 2 - 50, height / 2 + 80, 100, 20).build());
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
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int w = 220, x = (width - w) / 2, y = height / 2 - 95;
        g.fill(x - 8, y - 8, x + w + 8, y + 172, 0xC0101418);
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, last.inTeam() ? "Your team (" + last.members().size() + "/" + last.maxSize() + ")" : "No team yet", width / 2, y, 0xFFFFFF);
        y += 18;
        if (!last.inTeam()) {
            String[] help = last.scoreboard()
                    ? new String[]{"Teams on this server follow the", "scoreboard. Ask an admin to add you."}
                    : new String[]{"Craft a Kinship Charm (bone, string,", "gold nugget) and use it on a player.",
                    "They use theirs on you to accept.", "", "Teammates can revive you, use your", "Nest, and your packs defend each other."};
            for (String line : help) {
                g.drawCenteredString(font, line, width / 2, y, 0xBBBBBB);
                y += 11;
            }
            return;
        }
        for (TeamInfoPayload.Member m : last.members()) {
            int colour = m.downed() ? 0xFF6060 : m.self() ? 0x7FE8FF : 0xFFFFFF;
            g.drawString(font, m.name(), x, y, colour, false);
            g.drawString(font, "Lv " + m.level(), x + 110, y, 0xFFE080, false);
            g.drawString(font, m.state(), x + w - font.width(m.state()), y, m.downed() ? 0xFF6060 : 0xAAAAAA, false);
            y += 12;
        }
    }
}
