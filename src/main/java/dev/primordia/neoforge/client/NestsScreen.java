package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.ChooseHomePayload;
import dev.primordia.neoforge.network.OpenNestsPayload;
import dev.primordia.neoforge.network.OpenNestsPayload.Card;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static dev.primordia.neoforge.client.NestFrame.CARD_TITLE;
import static dev.primordia.neoforge.client.NestFrame.T;

/**
 * The Nests tab (Nest system design, mockups v4): one card for each Nest you own, home first, with a picture of the
 * country it stands in, its level, how far it is and who lives there. Make Home works from here however far the Nest
 * is. Three cards show at a time; the wheel or the arrows go through the rest.
 */
public class NestsScreen extends Screen {
    private OpenNestsPayload view;
    private int scroll;
    private static final int ROWS = 3, CARD_W = 380, CARD_H = 47, PITCH = 51, PLACES = 6;
    private final TidepoolButton[] makeHome = new TidepoolButton[ROWS];
    private TidepoolButton up, down;

    public NestsScreen(OpenNestsPayload view) {
        super(Component.literal("Nests"));
        this.view = view;
    }

    static void open(OpenNestsPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NestsScreen s && s.view.pos().equals(msg.pos())) {
            s.view = msg;
            s.scrollBy(0);
        } else mc.setScreen(new NestsScreen(msg));
    }

    private Tidepool.Rect card(int row) {
        Tidepool.Rect f = NestFrame.frame(width, height);
        return new Tidepool.Rect(f.x() + 10, f.y() + NestFrame.TOP + row * PITCH, CARD_W, CARD_H);
    }

    private int maxScroll() {
        return Math.max(0, view.nests().size() - ROWS);
    }

    private void scrollBy(int rows) {
        scroll = Math.max(0, Math.min(scroll + rows, maxScroll()));
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        for (int i = 0; i < ROWS; i++) {
            final int row = i;
            Tidepool.Rect c = card(i);
            makeHome[i] = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.make_home")), b -> {
                int k = row + scroll;
                if (k < view.nests().size()) PacketDistributor.sendToServer(new ChooseHomePayload(view.pos(), view.nests().get(k).at()));
            }, c.right() - 8 - 58, c.y() + 5, 58, 16).theme(T));
        }
        int y = card(ROWS).y() + 3, x = card(0).right();
        up = addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> scrollBy(-1), x - 29, y, 14, 13).theme(T));
        down = addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> scrollBy(1), x - 14, y, 14, 13).theme(T));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // Drawn first in render, under the panel.
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        NestFrame.camp = view.shell().camp();
        return NestFrame.clickTab(font, NestFrame.frame(width, height), mx, my, NestFrame.TAB_NESTS, view.pos()) || super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scrollBy((int) -Math.signum(dy));
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
        NestFrame.camp = view.shell().camp();
        NestFrame.draw(g, font, NestFrame.frame(width, height), view.shell().ownerName(), NestFrame.TAB_NESTS, view.shell().home(), mouseX, mouseY);
        for (int i = 0; i < ROWS; i++) {
            int k = i + scroll;
            makeHome[i].visible = k < view.nests().size() && !view.nests().get(k).home();
            if (k < view.nests().size()) drawCard(g, card(i), view.nests().get(k));
            NestFrame.shadow(g, makeHome[i]);
        }
        boolean more = maxScroll() > 0;
        up.visible = down.visible = more;
        up.active = scroll > 0;
        down.active = scroll < maxScroll();
        int y = card(ROWS).y() + 4;
        NestFrame.wrapped(g, font, Tidepool.tr("nest.nests.note", view.nests().size(), view.maxNests(), view.evolutionLevel()), card(0).x() + 2, y,
                CARD_W - (more ? 40 : 4), T.muted());
        super.render(g, mouseX, mouseY, partialTick);
        for (int i = 0; i < ROWS; i++)
            if (makeHome[i].visible && makeHome[i].isMouseOver(mouseX, mouseY))
                T.tooltip(g, font, java.util.List.of(Tidepool.tr("nest.make_home"), Tidepool.tr("nest.make_home.tip"), Tidepool.tr("nest.make_home.tip2")), mouseX, mouseY, width, height);
    }

    private void drawCard(GuiGraphics g, Tidepool.Rect c, Card n) {
        NestFrame.card(g, c.x(), c.y(), c.w(), c.h(), n.home());
        String dimension = n.at().dimension().location().toString(), biome = NestFrame.biomeName(n.biome());
        g.blitSprite(Tidepool.sprite("nest_land_" + NestFrame.land(dimension, n.biome())), c.x() + 6, c.y() + 5, 52, 36);
        int x = c.x() + 65, y = c.y(), right = c.x() + 222;
        String name = n.home() ? NestFrame.title(view.shell().owner() ? view.shell().ownerName() : Minecraft.getInstance().getUser().getName())
                : biome.isEmpty() ? Tidepool.tr("nest.title_none") : Tidepool.tr("nest.nests.name", biome);
        Component title = Tidepool.title(Tidepool.fitTitle(font, name, right - x - NestFrame.EGGS_W - 12));
        g.drawString(font, title, x, y + 7, CARD_TITLE, false);
        NestFrame.eggs(g, n.level(), x + font.width(title) + 7, y + 5);
        boolean here = n.at().pos().equals(view.pos()) && Minecraft.getInstance().level != null && n.at().dimension().equals(Minecraft.getInstance().level.dimension());
        String where = here ? Tidepool.tr("nest.nests.here") : JournalScreen.whereFromHere(dimension, n.at().pos().getX(), n.at().pos().getZ());
        // A long biome name gives way: how far and which way is what you came to read.
        int spare = right - x - 6 - font.width(Tidepool.tr("nest.nests.where", "", where));
        g.drawString(font, Tidepool.fit(font, biome.isEmpty() ? where : Tidepool.tr("nest.nests.where", Tidepool.fit(font, biome, spare), where), right - x - 6), x, y + 19, T.cardMuted(), false);

        int px = x, places = Math.min(PLACES, Math.max(n.capacity(), n.bodies().size()));
        for (int k = 0; k < places; k++, px += 17) {
            NestFrame.portraitWell(g, px, y + 28, 15, 14);
            if (k >= n.bodies().size()) continue;
            final int bx = px;
            n.bodies().get(k).ifPresent(b -> CreaturePortrait.draw(g, b, bx + 1, y + 29, bx + 14, y + 41,
                    CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, b.name().hashCode(), false, true)));
        }
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("nest.nests.living", n.bodies().size(), n.capacity()), right - px - 6), px + 4, y + 31, T.cardText(), false);

        g.drawString(font, Tidepool.tr("nest.food.store"), right, y + 7, T.cardMuted(), false);
        Tidepool.icon(g, "food", right, y + 20);
        g.drawString(font, Tidepool.tr("of", n.food(), NestBlockEntity.FOOD_CAPACITY), right + 13, y + 21, T.cardText(), false);
        NestFrame.thinBar(g, right, y + 33, 80, n.food() / (double) NestBlockEntity.FOOD_CAPACITY, NestFrame.MOSS, 0xFFD9CAA8);
        if (!n.home() && (n.hauler() || n.waiting() > 0))
            g.drawString(font, Tidepool.fit(font, n.hauler() ? Tidepool.tr("nest.nests.hauler") : Tidepool.tr("nest.nests.waiting", n.waiting()), c.right() - right - 6),
                    right, y + 37, n.hauler() ? T.cardMuted() : NestFrame.RUST, false);
        if (n.home()) {
            String s = Tidepool.tr("journal.nests.home");
            Tidepool.glyph(g, "nest_home", c.right() - 9 - font.width(s) - 19, y + 3);
            Tidepool.right(g, font, s, c.right() - 9, y + 8, 0xFFB8862B, false);
        }
    }
}
