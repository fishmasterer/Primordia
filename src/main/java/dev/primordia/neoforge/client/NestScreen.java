package dev.primordia.neoforge.client;

import dev.primordia.core.look.FaceInput;
import dev.primordia.neoforge.client.ui.CreaturePortrait;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.NestActionPayload;
import dev.primordia.neoforge.network.OpenNestPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * The Nest screen: a hub of large action cards around your creature. Evolve opens the editor; Creatures opens the
 * Creatures tab (pack, this Nest's residents and storage, {@link CreaturesScreen}); Food Store and Home explain what the Nest does for you; New Generation (below your
 * creature) hatches you again as a Spawnling in the pool by the Nest, after a second click to confirm.
 */
public class NestScreen extends Screen {
    private OpenNestPayload nest;
    /** When the New Generation card was first clicked; a second click within {@link #CONFIRM_MS} starts it. */
    private long armedAt;
    private static final int CONFIRM_MS = 4000;
    private static final int W = 348, H = 250;

    private record Card(String icon, String title, String line, boolean action, boolean enabled) {}

    public NestScreen(OpenNestPayload nest) {
        super(Component.literal("Nest"));
        this.nest = nest;
    }

    static void open(OpenNestPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof NestScreen s && s.nest.pos().equals(msg.pos())) s.nest = msg;
        else mc.setScreen(new NestScreen(msg));
    }

    /** The Nest hub is woven twigs over a down lining, with eggshell cards. */
    private static final Theme T = Theme.NEST;
    private static final int CARD_TITLE = 0xFF6A2410;

    /** Evolve and Creatures as focusable cards, so the keyboard and controllers can reach them. */
    private final dev.primordia.neoforge.client.ui.FocusCard[] actions = new dev.primordia.neoforge.client.ui.FocusCard[6];

    /** Which card each focusable action is: Evolve, Creatures, New generation, Sleep (the Home card), Level and Make home. */
    private static final int[] ACTION_CARD = {0, 1, 4, 3, 5, 6};

    private static int actionOf(int card) {
        for (int a = 0; a < ACTION_CARD.length; a++) if (ACTION_CARD[a] == card) return a;
        return -1;
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = Tidepool.frame(width, height, W, H); // the same frame render draws, so the cards and their click areas agree
        for (int i = 0; i < 2; i++) {
            int action = i == 0 ? NestActionPayload.EVOLVE : NestActionPayload.CREATURES;
            actions[i] = addRenderableWidget(new dev.primordia.neoforge.client.ui.FocusCard(cardRect(f, i),
                    Component.literal(Tidepool.tr(i == 0 ? "nest.evolve" : "nest.call")),
                    () -> PacketDistributor.sendToServer(new NestActionPayload(nest.pos(), action))));
        }
        actions[3] = addRenderableWidget(new dev.primordia.neoforge.client.ui.FocusCard(cardRect(f, 3),
                Component.literal(Tidepool.tr("nest.home")), () -> {
                    PacketDistributor.sendToServer(new NestActionPayload(nest.pos(), NestActionPayload.SLEEP));
                    onClose();
                }));
        actions[4] = addRenderableWidget(new dev.primordia.neoforge.client.ui.FocusCard(cardRect(f, 5),
                Component.literal(Tidepool.tr("nest.level")), () -> PacketDistributor.sendToServer(new NestActionPayload(nest.pos(), NestActionPayload.UPGRADE))));
        actions[5] = addRenderableWidget(new dev.primordia.neoforge.client.ui.FocusCard(cardRect(f, 6),
                Component.literal(Tidepool.tr("nest.make_home")), () -> PacketDistributor.sendToServer(new NestActionPayload(nest.pos(), NestActionPayload.MAKE_HOME))));
        // A new generation can't be undone until it grows up: the first press only arms it.
        actions[2] = addRenderableWidget(new dev.primordia.neoforge.client.ui.FocusCard(cardRect(f, 4),
                Component.literal(Tidepool.tr("nest.sea")), () -> {
                    if (!armed()) {
                        armedAt = System.currentTimeMillis();
                        return;
                    }
                    armedAt = 0;
                    PacketDistributor.sendToServer(new NestActionPayload(nest.pos(), NestActionPayload.NEW_GENERATION));
                    onClose();
                }));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Tidepool.scrim(g, width, height);
    }

    private Card[] cards() {
        return new Card[]{
                new Card("nest_evolve", Tidepool.tr("nest.evolve"), Tidepool.tr("nest.evolve.line"), true, true),
                new Card("nest_call", Tidepool.tr("nest.call"), Tidepool.tr("nest.call.line", nest.stored(), nest.residents()), true, true),
                new Card("nest_food", Tidepool.tr("nest.food"), Tidepool.tr("of", nest.food(), nest.foodCapacity()), false, true),
                new Card("nest_home", Tidepool.tr("nest.home"), Tidepool.tr("nest.home.line"), true, true),
                new Card("nest_sea", Tidepool.tr("nest.sea"), !nest.seaBlocked().isEmpty() ? Tidepool.tr(nest.seaBlocked())
                        : armed() ? Tidepool.tr("nest.sea.confirm") : Tidepool.tr("nest.sea.line"), true, nest.seaBlocked().isEmpty()),
                new Card("nest_evolve", Tidepool.tr("nest.level.title", nest.level()),
                        nest.upgradeRefusal().isEmpty() ? Tidepool.tr("nest.level.up", nest.level() + 1) : Tidepool.tr(nest.upgradeRefusal()),
                        true, nest.upgradeRefusal().isEmpty()),
                new Card("nest_home", Tidepool.tr(nest.home() ? "nest.is_home" : "nest.make_home"),
                        Tidepool.tr(nest.home() ? "nest.is_home.line" : nest.mine() ? "nest.make_home.line" : "nest.make_home.not_yours"),
                        true, !nest.home() && nest.mine())};
    }

    /** The level card's tip: what this level gives, and the next level's cost. */
    private List<String> levelTip(String title) {
        List<String> t = new java.util.ArrayList<>();
        t.add(title);
        t.add(Tidepool.tr("nest.level.now", nest.residentCapacity(), nest.radius()));
        if (nest.level() < 5) {
            StringBuilder cost = new StringBuilder(Tidepool.tr("nest.level.cost", nest.upgradeDna()));
            for (String line : nest.upgradeItems()) {
                String[] p = line.split(" ", 2);
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(p[1]));
                cost.append(", ").append(p[0]).append(" ").append(item.getDescription().getString());
            }
            t.add(cost.toString());
        }
        t.add(Tidepool.tr("nest.level.tip"));
        return t;
    }

    private boolean armed() {
        return armedAt != 0 && System.currentTimeMillis() - armedAt < CONFIRM_MS;
    }

    private Tidepool.Rect cardRect(Tidepool.Rect f, int i) {
        int cw = 104, ch = 52;
        if (i == 4) return new Tidepool.Rect(f.cx() - cw / 2, f.y() + 26 + 2 * (ch + 8), cw, ch); // under the creature
        if (i == 6) return new Tidepool.Rect(f.x() + 12, f.y() + 26 + 2 * (ch + 8), cw, ch); // the free slot left of the centre card
        int x = i % 2 == 0 ? f.x() + 12 : f.right() - 12 - cw;
        int y = f.y() + 26 + (i / 2) * (ch + 8);
        return new Tidepool.Rect(x, y, cw, ch);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = Tidepool.frame(width, height, W, H);
        T.panel(g, f);
        String title = Tidepool.fit(font, nest.owner().isEmpty() ? Tidepool.tr("nest.title_none") : Tidepool.tr("nest.title", nest.owner()), 150);
        T.titlePlate(g, font, title, f.cx(), f.y() + 4);

        // Your creature in the middle, on a floor disc.
        int px0 = f.cx() - 52, py0 = f.y() + 26, px1 = f.cx() + 52, py1 = f.y() + 26 + 2 * 60 - 4;
        // A soft hollow in the lining for the creature to stand in.
        int hy = py1 - 12;
        for (int k = 0; k < 8; k++) {
            int half = (int) Math.round(48 * Math.sqrt(1 - Math.pow((k - 3.5) / 4.0, 2)));
            g.fill(f.cx() - half, hy + k, f.cx() + half, hy + k + 1, 0x70140C06);
        }
        ClientForms.self().ifPresent(form -> CreaturePortrait.draw(g, form.genome, px0 + 4, py0 + 4, px1 - 4, py1 - 4,
                (float) (CreaturePortrait.FRONT + Math.sin(System.currentTimeMillis() / 2400.0) * 25), 12, true,
                new FaceInput(0, 0, form.genome.name().hashCode(), false, true)));

        List<String> tip = null;
        int tipX = mouseX, tipY = mouseY;
        Card[] cards = cards();
        for (int i = 0; i < cards.length; i++) {
            Card c = cards[i];
            Tidepool.Rect r = cardRect(f, i);
            int a = actionOf(i);
            if (a >= 0) actions[a].active = c.enabled;
            boolean focused = a >= 0 && actions[a].isFocused() && !r.contains(mouseX, mouseY);
            boolean hot = c.action && c.enabled && (r.contains(mouseX, mouseY) || focused);
            if (hot) T.cardSelected(g, r.x(), r.y(), r.w(), r.h());
            else T.card(g, r.x(), r.y(), r.w(), r.h());
            if (!c.enabled) g.setColor(0.55f, 0.6f, 0.6f, 0.7f);
            Tidepool.glyphLarge(g, c.icon, r.x() + 5, r.y() + 5);
            g.setColor(1, 1, 1, 1);
            g.drawString(font, Tidepool.title(Tidepool.fitTitle(font, c.title, r.w() - 46)), r.x() + 41, r.y() + 8, c.enabled ? CARD_TITLE : T.cardMuted(), false);
            g.drawString(font, Tidepool.fit(font, c.line, r.w() - 46), r.x() + 41, r.y() + 20, c.enabled ? T.cardText() : T.cardMuted(), false);
            if (i == 2) Theme.SPECIMEN.bar(g, r.x() + 41, r.y() + 34, r.w() - 48, nest.food() / (double) Math.max(1, nest.foodCapacity()), Tidepool.ATTACK);
            if (i == 1) {
                for (int k = 0; k < Math.min(8, nest.residentCapacity()); k++) {
                    Tidepool.gem(g, k < nest.residents() ? "dna" : "sand", r.x() + 40 + k * 8, r.y() + 34);
                }
            }
            if (c.action) {
                String hint = c.enabled ? Tidepool.tr(i == 4 && armed() ? "nest.sea.again" : "click") : "";
                g.drawString(font, hint, r.right() - 6 - font.width(hint), r.bottom() - 11, T.cardMuted(), false);
            }
            if (r.contains(mouseX, mouseY) || focused) {
                if (focused) { tipX = r.right() - 8; tipY = r.y() + 8; }
                tip = switch (i) {
                    case 0 -> List.of(c.title, Tidepool.tr("nest.evolve.tip"));
                    case 1 -> List.of(c.title, Tidepool.tr("nest.call.tip"), Tidepool.tr("nest.call.tip2", nest.pack(), nest.packLimit(), nest.residents(), nest.residentCapacity(), nest.stored()));
                    case 2 -> List.of(c.title, Tidepool.tr("nest.food.tip"), Tidepool.tr("nest.food.tip2"));
                    case 5 -> levelTip(c.title);
                    case 6 -> List.of(c.title, Tidepool.tr("nest.make_home.tip"), Tidepool.tr("nest.make_home.tip2"));
                    case 4 -> nest.seaBlocked().isEmpty()
                            ? List.of(c.title, Tidepool.tr("nest.sea.tip"), Tidepool.tr("nest.sea.tip2"), Tidepool.tr("nest.sea.tip3"))
                            : List.of(c.title, Tidepool.tr(nest.seaBlocked()), Tidepool.tr("nest.sea.tip"));
                    default -> List.of(c.title, Tidepool.tr("nest.home.tip"), Tidepool.tr("nest.home.tip2"));
                };
            }
        }
        String foot = Tidepool.tr("nest.pack", nest.pack(), nest.packLimit());
        Tidepool.centred(g, font, foot, f.cx(), f.bottom() - 20, T.text(), false);
        if (tip != null) T.tooltip(g, font, tip, tipX, tipY, width, height);
    }
}
