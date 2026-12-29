package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.PlansPickPayload;
import dev.primordia.neoforge.work.Blueprints;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Map;

/**
 * The Building Plans' card (cohesion step 8): the same card as the Town Blueprint's ({@link BlueprintCardScreen}), so
 * both blueprint tools behave alike. The finished building turns in 3D; arrows pick another; "Use this" sets the plans,
 * then right-click a block to plan it there.
 */
public class PlansCardScreen extends Screen implements Slides {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 300, H = 200;

    private final List<String> ids = Blueprints.ids();
    private int at;
    private float dragged;

    public PlansCardScreen(String current) {
        super(Component.translatable("item.primordia.building_plans"));
        at = Math.max(0, ids.indexOf(current));
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    private void step(int d) {
        if (!ids.isEmpty()) at = Math.floorMod(at + d, ids.size());
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> step(-1), f.x() + 12, f.y() + 26, 18, 16).theme(T));
        addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> step(1), f.x() + 12 + 150 - 18, f.y() + 26, 18, 16).theme(T));
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("town.use_blueprint")), b -> {
            if (!ids.isEmpty()) PacketDistributor.sendToServer(new PlansPickPayload(ids.get(at)));
            onClose();
        }).bounds(f.right() - 12 - 100, f.bottom() - 28, 100, Tidepool.BUTTON_H).theme(T).primary().build());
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
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return Slides.covered(this, x, y) ? dev.primordia.core.phone.Finger.Slide.WHEEL : dev.primordia.core.phone.Finger.Slide.DRAG;
    }


    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        dragged += (float) dx * 2;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        Tidepool.Rect f = frame();
        T.panel(g, f);
        T.titlePlate(g, font, getTitle().getString(), f.cx(), f.y() + 4);
        int x = f.x() + 12, top = f.y() + 24;
        var bp = ids.isEmpty() ? java.util.Optional.<dev.primordia.core.work.Blueprint>empty() : Blueprints.get(ids.get(at));
        T.card(g, x, top + 22, 150, f.h() - 24 - 22 - 36);
        if (bp.isEmpty()) {
            g.drawString(font, Tidepool.tr("plans.none"), x + 6, top + 28, T.cardMuted(), false);
        } else {
            var b = bp.get();
            Tidepool.centred(g, font, Tidepool.fit(font, b.name(), 110), x + 75, top + 6, T.head(), false);
            int y = top + 28;
            g.drawString(font, Tidepool.tr("plans.size", b.sizeX(), b.sizeZ()), x + 6, y, T.cardText(), false);
            y += 14;
            for (Map.Entry<String, Integer> e : b.cost().entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(4).toList()) {
                var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(e.getKey()));
                g.drawString(font, Tidepool.fit(font, e.getValue() + " × " + block.getName().getString(), 138), x + 6, y, T.cardText(), false);
                y += 10;
            }
            y += 6;
            for (var line : font.split(Component.literal(Tidepool.tr("plans.help")), 138)) {
                g.drawString(font, line, x + 6, y, T.cardMuted(), false);
                y += 10;
            }
            int px = x + 158, pw = f.right() - 12 - px, ph = f.h() - 24 - 36;
            T.card(g, px, top, pw, ph);
            BlueprintPreview.render(g, b, px + 4, top + 4, pw - 8, ph - 8, BlueprintPreview.yaw(dragged));
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }
}
