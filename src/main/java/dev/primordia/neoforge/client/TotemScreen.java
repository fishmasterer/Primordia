package dev.primordia.neoforge.client;

import dev.primordia.core.job.Reason;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.OpenTotemPayload;
import dev.primordia.neoforge.network.TotemTabsPayload;
import dev.primordia.neoforge.network.TotemTabsPayload.Role;
import dev.primordia.neoforge.network.TotemTabsPayload.Worker;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Which screen a Totem opens, what the server says for all of them, and the words they have for people and jobs. A tribe's pages are
 * {@link CampScreen}'s, a town's {@link TownLifeScreen}'s, and founding a tribe is {@link FoundScreen}'s.
 */
public final class TotemScreen {
    private TotemScreen() {}

    /** The roles, huts, rivals and people, sent just before the screen opens. */
    public static TotemTabsPayload tabs = TotemTabsPayload.EMPTY;

    /** Opens the Totem's screen, or brings the one that is open up to date. */
    static void open(OpenTotemPayload msg) {
        if (FoundScreen.takes(msg)) return;
        if (TownTabs.on()) TownLifeScreen.open(msg);
        else CampScreen.open(msg);
    }

    /** What a job does in a few words ({@code jobs.does.<job>} without its "Name: " lead), or "" if the lang file has none. */
    static String does(String job) {
        String key = "primordia.ui.jobs.does." + job;
        if (!I18n.exists(key)) return "";
        String s = Component.translatable(key).getString();
        int colon = s.indexOf(": ");
        return colon > 0 && colon < 24 ? s.substring(colon + 2) : s;
    }

    /** "Harvesting", "Waiting: nothing ripe", "Resting", "Away". */
    static String activityText(Worker w) {
        if (!w.here()) return Tidepool.tr("jobs.away");
        if (!w.reason().isEmpty()) return Tidepool.tr("jobs.waiting", reasonText(w.reason()));
        if (!w.task().isEmpty()) return Tidepool.tr("jobs.task." + w.task());
        return Tidepool.tr(w.job().equals(Roles.IDLE) ? "jobs.free" : "jobs.between");
    }

    /** A reason code in words, with its item if it names one. */
    static String reasonText(String reason) {
        String detail = Reason.detail(reason);
        String item = detail.isEmpty() ? "" : itemName(detail);
        return Tidepool.tr("jobs.reason." + Reason.code(reason), item);
    }

    private static String itemName(String id) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(id));
        return item == Items.AIR ? id : Component.translatable(item.getDescriptionId()).getString();
    }

    static String jobName(String job) {
        return Component.translatable("primordia.ui.journal.pack.job." + job).getString();
    }

    /** What a job brought in today, "+31 food today", or "" if the job has nothing to count. */
    static String today(Role r) {
        String key = "primordia.ui.jobs.today." + r.role();
        return I18n.exists(key) ? Component.translatable(key, r.today()).getString() : "";
    }
}
