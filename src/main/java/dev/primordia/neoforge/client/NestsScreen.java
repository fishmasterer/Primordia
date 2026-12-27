package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.network.ChooseHomePayload;
import dev.primordia.neoforge.network.NestTravelPayload;
import dev.primordia.neoforge.network.OpenNestsPayload;
import dev.primordia.neoforge.network.OpenNestsPayload.Card;
import dev.primordia.neoforge.network.OpenNestsPayload.Travel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import static dev.primordia.neoforge.client.NestFrame.skin;

/**
 * The Nests tab (Nest system design, mockups v4): one card for each Nest you own, home first, with a picture of the
 * country it stands in, its level, how far it is and who lives there. Make Home works from here however far the Nest
 * is, and Travel takes you there. Teammates' Nests you have stood at come after your own. Three cards show at a time; the wheel or the arrows go through the rest.
 */
public class NestsScreen extends Screen {
    private OpenNestsPayload view;
    private int scroll;
    private static final int ROWS = 3, CARD_W = 380, CARD_H = 47, PITCH = 51, TOWN_PITCH = 49, PLACES = 6;
    private static final int BUTTON_W = 58, BUTTON_H = 14;
    private final TidepoolButton[] makeHome = new TidepoolButton[ROWS], travel = new TidepoolButton[ROWS], team = new TidepoolButton[ROWS];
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
        return new Tidepool.Rect(f.x() + 10, f.y() + NestFrame.top() + row * (NestFrame.town() ? TOWN_PITCH : PITCH), CARD_W, CARD_H);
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
        NestFrame.camp = view.shell().camp();
        NestFrame.at(view.pos());
        for (var b : NestFrame.buttons(font, NestFrame.frame(width, height), NestFrame.TAB_NESTS, view.pos())) addRenderableWidget(b);
        for (int i = 0; i < ROWS; i++) {
            final int row = i;
            Tidepool.Rect c = card(i);
            makeHome[i] = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.make_home")), b -> {
                int k = row + scroll;
                if (k < view.nests().size()) PacketDistributor.sendToServer(new ChooseHomePayload(view.pos(), view.nests().get(k).at()));
            }, c.right() - 8 - BUTTON_W, c.y() + 4, BUTTON_W, BUTTON_H).theme(skin()));
            travel[i] = addRenderableWidget(TidepoolButton.of(Component.literal(Tidepool.tr("nest.travel")), b -> {
                int k = row + scroll;
                if (k >= view.nests().size()) return;
                PacketDistributor.sendToServer(new NestTravelPayload(view.pos(), view.nests().get(k).at(), NestTravelPayload.TRAVEL));
                onClose(); // to see yourself curl up; the tab comes back if you can't go
            }, c.right() - 8 - BUTTON_W, c.y() + 20, BUTTON_W, BUTTON_H).theme(skin()));
            team[i] = addRenderableWidget(TidepoolButton.of(Component.empty(), b -> {
                int k = row + scroll;
                if (k < view.nests().size()) PacketDistributor.sendToServer(new NestTravelPayload(view.pos(), view.nests().get(k).at(),
                        view.nests().get(k).travel().team() == Travel.OPEN ? NestTravelPayload.CLOSE : NestTravelPayload.OPEN));
            }, c.right() - 8 - BUTTON_W - 18, c.y() + 18, 16, 16).theme(skin()));
        }
        int y = card(ROWS).y() + 3, x = card(0).right();
        up = addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> scrollBy(-1), x - 29, y, 14, 13).theme(skin()));
        down = addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> scrollBy(1), x - 14, y, 14, 13).theme(skin()));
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
        NestFrame.at(view.pos());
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
        NestFrame.at(view.pos());
        NestFrame.draw(g, font, NestFrame.frame(width, height), view.shell().ownerName(), NestFrame.TAB_NESTS, view.shell().home(), mouseX, mouseY);
        for (int i = 0; i < ROWS; i++) {
            int k = i + scroll;
            Card n = k < view.nests().size() ? view.nests().get(k) : null;
            makeHome[i].visible = n != null && !n.home() && n.travel().own();
            travel[i].visible = n != null && !here(n);
            travel[i].active = n != null && n.travel().refusal().isEmpty();
            team[i].visible = n != null && n.travel().team() != Travel.ALONE && n.travel().team() != Travel.FIND;
            if (n != null) drawCard(g, card(i), n);
            for (TidepoolButton b : java.util.List.of(makeHome[i], travel[i], team[i])) NestFrame.shadow(g, b);
        }
        boolean more = maxScroll() > 0;
        up.visible = down.visible = more;
        up.active = scroll > 0;
        down.active = scroll < maxScroll();
        int y = card(ROWS).y() + (NestFrame.town() ? 2 : 4);
        NestFrame.wrapped(g, font, Tidepool.tr("nest.nests.note", view.nests().stream().filter(n -> n.travel().own()).count(), view.maxNests(), view.evolutionLevel()), card(0).x() + 2, y,
                CARD_W - (more ? 40 : 4), skin().muted());
        super.render(g, mouseX, mouseY, partialTick);
        for (int i = 0; i < ROWS; i++) {
            Card n = i + scroll < view.nests().size() ? view.nests().get(i + scroll) : null;
            if (n == null) continue;
            boolean open = n.travel().team() == Travel.OPEN;
            if (team[i].visible) {
                if (!open) g.setColor(1, 1, 1, 0.35f);
                Tidepool.glyph(g, "team", team[i].getX(), team[i].getY());
                g.setColor(1, 1, 1, 1);
                if (team[i].isMouseOver(mouseX, mouseY))
                    skin().tooltip(g, font, java.util.List.of(Tidepool.tr(open ? "nest.travel.open" : "nest.travel.closed"), Tidepool.tr("nest.travel.team.tip")), mouseX, mouseY, width, height);
            }
            // An inactive button still says why.
            if (travel[i].visible && mouseX >= travel[i].getX() && mouseX < travel[i].getRight() && mouseY >= travel[i].getY() && mouseY < travel[i].getBottom())
                skin().tooltip(g, font, java.util.List.of(Tidepool.tr("nest.travel"), n.travel().refusal().isEmpty() ? Tidepool.tr("nest.travel.tip")
                        : Component.translatable("primordia.msg." + n.travel().refusal()).getString()), mouseX, mouseY, width, height);
            if (makeHome[i].visible && makeHome[i].isMouseOver(mouseX, mouseY))
                NestFrame.makeHomeTip(g, font, mouseX, mouseY, width, height);
        }
    }

    /** The Nest this tab is open at. */
    private boolean here(Card n) {
        var level = Minecraft.getInstance().level;
        return n.at().pos().equals(view.pos()) && level != null && n.at().dimension().equals(level.dimension());
    }

    private void drawCard(GuiGraphics g, Tidepool.Rect c, Card n) {
        NestFrame.card(g, c.x(), c.y(), c.w(), c.h(), n.home());
        String dimension = n.at().dimension().location().toString(), biome = NestFrame.biomeName(n.biome());
        g.blitSprite(Tidepool.sprite("nest_land_" + NestFrame.land(dimension, n.biome())), c.x() + 6, c.y() + 5, 52, 36);
        int x = c.x() + 65, y = c.y(), right = c.x() + 222;
        boolean find = n.travel().team() == Travel.FIND;
        String name = find ? Tidepool.tr("nest.nests.empty_nest") : !n.travel().own() ? NestFrame.title(n.travel().owner()) : n.home() ? NestFrame.title(view.shell().owner() ? view.shell().ownerName() : Minecraft.getInstance().getUser().getName())
                : biome.isEmpty() ? Tidepool.tr("nest.title_none") : Tidepool.tr("nest.nests.name", biome);
        Component title = Tidepool.title(Tidepool.fitTitle(font, name, right - x - NestFrame.EGGS_W - 12));
        g.drawString(font, title, x, y + 7, NestFrame.cardTitle(), false);
        NestFrame.eggs(g, n.level(), x + font.width(title) + 7, y + 5);
        String where = here(n) ? Tidepool.tr("nest.nests.here") : JournalScreen.whereFromHere(dimension, n.at().pos().getX(), n.at().pos().getZ());
        // A long biome name gives way: how far and which way is what you came to read.
        int spare = right - x - 6 - font.width(Tidepool.tr("nest.nests.where", "", where));
        g.drawString(font, Tidepool.fit(font, biome.isEmpty() ? where : Tidepool.tr("nest.nests.where", Tidepool.fit(font, biome, spare), where), right - x - 6), x, y + 19, skin().cardMuted(), false);
        if (find) {
            g.drawString(font, Tidepool.fit(font, Tidepool.tr("nest.nests.empty_nest_note"), right - x - 6), x, y + 31, skin().cardMuted(), false);
            return;
        }

        int px = x, places = Math.min(PLACES, Math.max(n.capacity(), n.bodies().size()));
        for (int k = 0; k < places; k++, px += 17) {
            NestFrame.portraitWell(g, px, y + 28, 15, 14);
            if (k >= n.bodies().size()) continue;
            final int bx = px;
            n.bodies().get(k).ifPresent(b -> CreaturePortrait.draw(g, b, bx + 1, y + 29, bx + 14, y + 41,
                    CreaturePortrait.FRONT, 10, false, new FaceInput(0, 0, b.name().hashCode(), false, true)));
        }
        g.drawString(font, Tidepool.fit(font, Tidepool.tr("nest.nests.living", n.bodies().size(), n.capacity()), right - px - 6), px + 4, y + 31, skin().cardText(), false);

        g.drawString(font, Tidepool.tr("nest.food.store"), right, y + 7, skin().cardMuted(), false);
        Tidepool.icon(g, "food", right, y + 20);
        g.drawString(font, Tidepool.tr("of", n.food(), NestBlockEntity.FOOD_CAPACITY), right + 13, y + 21, skin().cardText(), false);
        NestFrame.thinBar(g, right, y + 33, 80, n.food() / (double) NestBlockEntity.FOOD_CAPACITY, NestFrame.MOSS, 0xFFD9CAA8);
        if (!n.home() && n.travel().own() && (n.hauler() || n.waiting() > 0))
            g.drawString(font, Tidepool.fit(font, n.hauler() ? Tidepool.tr("nest.nests.hauler") : Tidepool.tr("nest.nests.waiting", n.waiting()), c.right() - right - 6),
                    right, y + 37, n.hauler() ? skin().cardMuted() : NestFrame.RUST, false);
        if (n.home()) {
            String s = Tidepool.tr("journal.nests.home");
            Tidepool.glyph(g, "nest_home", c.right() - 9 - font.width(s) - 19, y + 3);
            Tidepool.right(g, font, s, c.right() - 9, y + 8, 0xFFB8862B, false);
        }
    }
}
