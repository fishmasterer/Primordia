package dev.primordia.neoforge.job;

import dev.primordia.core.companion.StatusBoard;
import dev.primordia.core.job.Activity;
import dev.primordia.core.job.Needs;
import dev.primordia.core.job.Reason;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Watches every tribe's members (job system redesign, step 4): a member blocked for ten seconds shows a bubble over
 * its head until the cause clears, and the chief gets one grouped line a minute that names the fix ("3 builders are
 * waiting for oak planks. Put some in the Totem's stores."), in place of each builder's own message.
 */
public final class JobWatch {
    private JobWatch() {}

    static final ServerScoped<Map<UUID, Long>> LAST_ALERT = ServerScoped.of(() -> new HashMap<>()); // memory-only: when each tribe was last told

    public static void register() {
        WorldClock.every(dev.primordia.core.job.Ladder.THINK_TICKS, JobWatch::watch);
    }

    static void watch(MinecraftServer server) {
        for (Tribe t : TribeSavedData.get(server).all()) watch(server, t);
    }

    /** Updates the bubbles of one tribe's loaded members and sends the grouped alert when one is due. */
    public static List<Activity> watch(MinecraftServer server, Tribe t) {
        ServerLevel level = Tribes.levelOf(server, t);
        List<Activity> stuck = new ArrayList<>();
        if (level == null) return stuck;
        long now = level.getGameTime();
        for (TribeMember m : t.members()) {
            if (!(level.getEntity(m.id()) instanceof CreatureEntity c) || !c.isAlive()) continue;
            Activity a = Activities.of(m.id());
            if (Needs.stuck(a, now) && !Reason.code(a.reason()).equals(Reason.NO_MATERIALS)) { // a builder shows the item it needs
                c.setStatus(StatusBoard.Reason.STUCK, a.reason());
                stuck.add(a);
            } else {
                c.clearStatus(StatusBoard.Reason.STUCK);
                if (Needs.stuck(a, now)) stuck.add(a);
            }
        }
        Long last = LAST_ALERT.get().get(t.id());
        if (last != null && now - last < Needs.ALERT_TICKS) return stuck;
        Needs.alert(stuck).ifPresent(g -> {
            LAST_ALERT.get().put(t.id(), now);
            var chief = server.getPlayerList().getPlayer(t.chief());
            if (chief == null) return;
            String code = Reason.code(g.reason());
            Component job = Component.translatable("primordia.ui.jobs.plural." + g.job());
            Object detail = Reason.detail(g.reason()).isEmpty() ? "" : itemName(Reason.detail(g.reason()));
            Notify.bar(chief, Notify.Tone.HINT, "job.alert." + code, g.count(), job, detail);
        });
        return stuck;
    }

    static Component itemName(String id) {
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.tryParse(id));
        return item == net.minecraft.world.item.Items.AIR ? Component.literal(id) : Component.translatable(item.getDescriptionId());
    }
}
