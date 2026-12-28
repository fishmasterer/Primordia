package dev.primordia.neoforge.client;

import dev.primordia.core.tribe.TribeUpgrades;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemActionPayload;
import dev.primordia.neoforge.network.TotemTabsPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * What the Totem's screens share beside {@link PlaceScreen}: the Totem they are of, what the server said of its tribe, and a town's row of
 * words. A tribe's pages are {@link CampScreen}'s, a town's {@link TownLifeScreen}'s.
 */
abstract class SceneScreen extends PlaceScreen {
    OpenTotemPayload totem;

    SceneScreen(Component title, OpenTotemPayload totem) {
        super(title);
        this.totem = totem;
    }

    @Override
    BlockPos place() { return totem.pos(); }

    @Override
    Set<UUID> people() {
        Set<UUID> ids = new HashSet<>();
        for (Worker k : tabs().workers()) ids.add(k.id());
        return ids;
    }

    static TotemTabsPayload tabs() { return TotemScreen.tabs; }

    void send(int action, String text) { PacketDistributor.sendToServer(new TotemActionPayload(totem.pos(), action, text)); }

    /** What the server says now. */
    void told(OpenTotemPayload msg) {
        totem = msg;
        rebuildWidgets();
    }

    /** A town's row: its people, their work, its goods, the Totem, and the way back to the town's sheet. */
    void townWords(String on) {
        FinePress back = addRenderableWidget(FinePress.word(Tidepool.tr("town.back"), () -> TownTabs.go(HallDoors.OVERVIEW)));
        back.at(w - EDGE - back.wide(), wordsY());
        List<FinePress> row = new ArrayList<>();
        for (String page : TownTabs.LIFE)
            row.add(FinePress.word(TownTabs.pageLabel(page), page.equals(HallDoors.GOODS) ? () -> TownTabs.go(page) : () -> TownLifeScreen.turn(totem, page)).on(() -> page.equals(on)));
        words(row, w - EDGE - back.wide() - 13);
    }

    /** DNA for better kin. */
    FinePress training() {
        int cost = tabs().nextKinDna(), next = tabs().kinTier() + 1;
        FinePress b = FinePress.word(cost == TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.kin_needs_town") : cost < 0 ? Tidepool.tr("tribe.kin_trained")
                : Tidepool.tr(next > TribeUpgrades.TRIBE_KIN_TIERS ? "tribe.train_citizens" : "tribe.train_kin", next, cost), () -> send(TotemActionPayload.UPGRADE, "kin"));
        b.active = cost >= 0 && ClientState.dna() >= cost;
        if (next <= TribeUpgrades.KIN_TRAINING_BONUS.length) {
            long more = Math.round((TribeUpgrades.KIN_TRAINING_BONUS[next - 1] - (next > 1 ? TribeUpgrades.KIN_TRAINING_BONUS[next - 2] : 0)) * 100);
            tip(b, TribeUpgrades.KinMark.of(next).map(m -> Component.translatable("primordia.ui.tribe.train_kin.tip_mark", more, Component.translatable("primordia.ui.tribe.kin_mark." + m.name().toLowerCase(Locale.ROOT))))
                    .orElseGet(() -> Component.translatable("primordia.ui.tribe.train_kin.tip", more)));
        }
        return b;
    }

    /** DNA for more skill at a job. */
    FinePress mastery(TotemTabsPayload.Role r) {
        int cost = r.nextMasteryDna();
        FinePress b = FinePress.word(cost == TribeUpgrades.NEEDS_TOWN ? Tidepool.tr("tribe.needs_town") : cost < 0 ? Tidepool.tr("tribe.mastered") : Tidepool.tr("tribe.master", cost),
                () -> send(TotemActionPayload.UPGRADE, "mastery:" + r.role()));
        b.active = cost >= 0 && ClientState.dna() >= cost;
        return cost < 0 ? b : tip(b, Component.translatable("primordia.ui.tribe.master.tip", Math.round(TribeUpgrades.MASTERY_SKILL * 100), cost, ClientState.dna()));
    }

    /** A job on the shelf: its tool and how many are at it. */
    void jobTile(Fine f, int i, TotemTabsPayload.Role q, boolean on) {
        if (!tile(f, i, on, q.role())) return;
        double x = tileX(i), y = h - 38;
        item(f, new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(q.icon()))), x, y);
        if (!q.unlocked()) f.box(x + 1, y + 1, Fine.FRAME - 2, Fine.FRAME - 2, 0xA0140D0B);
        else f.say(Component.literal(String.valueOf(q.count())), x + Fine.FRAME / 2.0 + 0.5, y + 24, q.count() < q.target() ? GOLD : q.count() == 0 ? SOFT : WHITE, 0.5);
    }
}
