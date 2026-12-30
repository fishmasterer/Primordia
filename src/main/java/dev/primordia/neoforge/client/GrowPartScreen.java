package dev.primordia.neoforge.client;

import dev.primordia.core.companion.Bond;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.SignatureMoves;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.part.Stats;
import dev.primordia.neoforge.client.ui.BeastTile;
import dev.primordia.neoforge.client.ui.BodyStills;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.network.GrowPartPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** A companion's bond has reached a new tier: its body with each of three parts, and one tap grows it. Closed without a pick, the choice waits. */
public final class GrowPartScreen extends Screen implements Busy {
    private record Choice(String part, Genome body, String gives, String does) {}

    private final GrowPartPayload.Offer offer;
    private final List<Choice> choices = new ArrayList<>();
    private int chosen = -1;
    private double w, h;
    private FinePress grow;
    /** Taps before this are the one that opened it. */
    private final long opened = System.currentTimeMillis();

    GrowPartScreen(GrowPartPayload.Offer offer) {
        super(Component.literal(Tidepool.tr("grow.title", offer.name(), Tidepool.tr("journal.pack.tier." + Bond.Tier.values()[Math.clamp(offer.tier(), 0, Bond.Tier.values().length - 1)].id()))));
        this.offer = offer;
        var parts = PartDataLoader.INSTANCE;
        for (String id : offer.parts()) parts.get(id).ifPresent(def -> {
            Genome with = GenomeEdits.addPart(offer.body(), def);
            choices.add(new Choice(id, with, gives(StatCalculator.profile(offer.body(), parts).stats(), StatCalculator.profile(with, parts).stats()), does(offer.body(), with)));
        });
    }

    static void open(GrowPartPayload.Offer msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null || mc.screen instanceof GrowPartScreen || mc.screen instanceof CreaturesScreen || mc.screen instanceof KinScreen) mc.setScreen(new GrowPartScreen(msg));
    }

    /** "+2 attack, +2 armour". */
    private static String gives(Stats was, Stats is) {
        List<String> out = new ArrayList<>();
        double[][] more = {{is.attack() - was.attack()}, {is.defence() - was.defence()}, {is.health() - was.health()}, {is.perception() - was.perception()}};
        String[] of = {"attack", "armour", "health", "senses"};
        for (int i = 0; i < of.length; i++) {
            long n = Math.round(more[i][0]);
            if (n > 0) out.add("+" + n + " " + Tidepool.tr("stat." + of[i]).toLowerCase(java.util.Locale.ROOT));
        }
        return String.join(", ", out);
    }

    /** Its signature move, if this part would give it another. */
    private static String does(Genome was, Genome is) {
        var before = SignatureMoves.of(MoveRules.Body.of(was, PartDataLoader.INSTANCE));
        var after = SignatureMoves.of(MoveRules.Body.of(is, PartDataLoader.INSTANCE));
        return before == after ? "" : Tidepool.tr("grow.move", after.displayName);
    }

    @Override
    protected void init() {
        w = Fine.from(width);
        h = Fine.from(height);
        grow = addRenderableWidget(FinePress.gold(Tidepool.tr("grow.pick"), this::pick));
        grow.at((w - grow.wide()) / 2, h - 22);
    }

    private void pick() {
        if (chosen < 0) return;
        PacketDistributor.sendToServer(new GrowPartPayload(offer.creature(), choices.get(chosen).part()));
        onClose(); // the server asks again if it has another to choose
    }

    private double wide() { return Math.floor(Math.min((w - 24) / Math.max(1, choices.size()) - 8, Math.max(60, (h - 116) * 1.45))); }

    private double high() { return Math.min(wide() / 1.4, h - 116); }

    private double x(int i) { return (w - choices.size() * (wide() + 8) + 8) / 2 + i * (wide() + 8); }

    private static final double Y = 42;

    private int at(double mx, double my) {
        for (int i = 0; i < choices.size(); i++) if (mx >= x(i) - 2 && mx < x(i) + wide() + 2 && my >= Y - 2 && my < Y + high() + 40) return i;
        return -1;
    }

    @Override
    public void busy(Places to) {
        for (int i = 0; i < choices.size(); i++) to.fine(x(i), Y, wide(), high() + 36);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        int i = at(Fine.from(mx), Fine.from(my));
        if (i < 0 || System.currentTimeMillis() - opened < 250) return false;
        chosen = i;
        Tidepool.click();
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        Tidepool.scrim(g, width, height);
        BodyStills.frame();
        grow.active = chosen >= 0;
        int hot = at(Fine.from(mouseX), Fine.from(mouseY));
        try (Fine f = Fine.open(g)) {
            f.say(Tidepool.title(Tidepool.fitTitle(font, title.getString(), (int) w - 16)), w / 2, 12, 0xFFF0C766, 0.5);
            f.say(Component.literal(Tidepool.fit(Tidepool.font(), Tidepool.tr("grow.how"), (int) w - 12)), w / 2, 26, 0xFFD9C9A4, 0.5);
            for (int i = 0; i < choices.size(); i++) {
                Choice c = choices.get(i);
                BeastTile.scene(f, g, c.body(), offer.land(), x(i), Y, wide(), high(), i == chosen ? BeastTile.How.ON : i == hot ? BeastTile.How.HOT : BeastTile.How.PLAIN);
                double mid = x(i) + wide() / 2, y = Y + high() + 4;
                f.say(Component.literal(Tidepool.fit(Tidepool.font(), JournalScreen.partName(c.part()), (int) wide() + 4)), mid, y, i == chosen ? 0xFFF0C766 : 0xFFF7EDD6, 0.5);
                f.say(Component.literal(Tidepool.fit(Tidepool.font(), c.gives(), (int) wide() + 6)), mid, y + 11, 0xFF8FD08A, 0.5);
                f.say(Component.literal(Tidepool.fit(Tidepool.font(), c.does(), (int) wide() + 6)), mid, y + 22, 0xFFD9C9A4, 0.5);
            }
        }
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
