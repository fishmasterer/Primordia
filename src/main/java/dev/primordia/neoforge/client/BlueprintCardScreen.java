package dev.primordia.neoforge.client;

import dev.primordia.core.civ.OwnPlan;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.civ.OwnPlans;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.client.ui.TidepoolButton;
import dev.primordia.neoforge.network.TownBlueprintPickPayload;
import dev.primordia.neoforge.work.Blueprints;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.Optional;

/**
 * The Town Blueprint's card: the finished building in 3D (it turns; drag to turn it yourself), its district, cost and
 * effect, and arrows to pick another building. "Use this" sets the blueprint; then right-click a plot to build it.
 * "Copy this plot" makes what stands where the player is the town's own plan for the kind ({@link OwnPlans}).
 */
public class BlueprintCardScreen extends Screen implements Slides {
    private static final Theme T = Theme.VOYAGE;
    private static final int W = 300, H = 200, GOOD = 0xFF3E8E4E;

    private TownBuilding kind;
    private float dragged;
    private TidepoolButton copy, drop;

    public BlueprintCardScreen(TownBuilding kind) {
        super(Component.literal("Town Blueprint"));
        this.kind = kind;
    }

    private Tidepool.Rect frame() {
        return Tidepool.frame(width, height, W, H);
    }

    @Override
    protected void init() {
        this.font = Tidepool.font();
        Tidepool.Rect f = frame();
        addRenderableWidget(TidepoolButton.of(Component.literal("<"), b -> kind = kind.next(-1), f.x() + 12, f.y() + 26, 18, 16).theme(T));
        addRenderableWidget(TidepoolButton.of(Component.literal(">"), b -> kind = kind.next(1), f.x() + 12 + 150 - 18, f.y() + 26, 18, 16).theme(T));
        addRenderableWidget(TidepoolButton.tide(Component.literal(Tidepool.tr("town.use_blueprint")), b -> {
            PacketDistributor.sendToServer(new TownBlueprintPickPayload(kind.id));
            onClose();
        }).bounds(f.right() - 12 - 84, f.bottom() - 28, 84, Tidepool.BUTTON_H).theme(T).primary().build());
        addRenderableWidget(copy = TidepoolButton.of(Component.literal(Tidepool.tr("town.own_copy")), b -> own(true), f.x() + 12, f.bottom() - 28, 92, Tidepool.BUTTON_H).theme(T));
        addRenderableWidget(drop = TidepoolButton.of(Component.literal(Tidepool.tr("town.own_drop")), b -> own(false), f.x() + 12 + 96, f.bottom() - 28, 84, Tidepool.BUTTON_H).theme(T));
    }

    private void own(boolean copying) {
        PacketDistributor.sendToServer(new OwnPlans.Ask(kind.id, copying));
        onClose();
    }

    /** The town's own plan for the kind shown, from the blueprint in hand: the ward's if it has only that. */
    private Optional<Blueprint> own() {
        if (minecraft == null || minecraft.player == null) return Optional.empty();
        for (var hand : net.minecraft.world.InteractionHand.values()) {
            Map<String, String> own = minecraft.player.getItemInHand(hand).get(TownBuildings.OWN.get());
            if (own == null) continue;
            String id = own.getOrDefault(OwnPlan.slot(kind, false), own.get(OwnPlan.slot(kind, true)));
            if (id != null) return Blueprints.get(id);
        }
        return Optional.empty();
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
        T.titlePlate(g, font, kind.displayName, f.cx(), f.y() + 4);
        int x = f.x() + 12, top = f.y() + 24;
        // Left: the facts. Right: the finished building.
        T.card(g, x, top + 22, 150, f.h() - 24 - 22 - 36);
        int y = top + 28;
        Tidepool.centred(g, font, Tidepool.fit(font, kind.displayName, 110), x + 75, top + 6, T.head(), false);
        g.drawString(font, kind.civic() ? Tidepool.tr("town.civic_object") : Tidepool.tr("town.district", kind.district.displayName), x + 6, y, T.cardText(), false);
        y += 14;
        g.drawString(font, Tidepool.tr("town.cost_line", kind.materials, Tidepool.number(kind.money())), x + 6, y, T.cardText(), false);
        y += 14;
        for (var line : font.split(Component.literal(kind.effect), 138)) {
            g.drawString(font, line, x + 6, y, GOOD, false);
            y += 10;
        }
        Optional<Blueprint> own = own();
        copy.visible = OwnPlan.may(kind);
        drop.visible = own.isPresent();
        for (String help : own.isPresent() ? new String[]{"town.own_now", "town.blueprint_help"} : new String[]{"town.blueprint_help", "town.own_help"}) {
            y += 4;
            for (var line : font.split(Component.literal(Tidepool.tr(help)), 138)) {
                if (y > f.bottom() - 46) break;
                g.drawString(font, line, x + 6, y, T.cardMuted(), false);
                y += 10;
            }
        }
        int px = x + 158, pw = f.right() - 12 - px, ph = f.h() - 24 - 36;
        T.card(g, px, top, pw, ph);
        own.or(() -> Blueprints.get(kind.blueprint())).ifPresent(bp -> BlueprintPreview.render(g, bp, px + 4, top + 4, pw - 8, ph - 8, BlueprintPreview.yaw(dragged)));
        for (var r : renderables) r.render(g, mouseX, mouseY, partialTick);
    }
}
