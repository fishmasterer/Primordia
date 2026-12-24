package dev.primordia.neoforge.vanilla;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDress;
import dev.primordia.neoforge.civ.Moods;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Vanilla ties for a town (second vanilla audit, findings 7, 9, 11 and 12): golems guard it, a pillager raid that
 * reaches it sounds the alarm and counts as a raid beaten or lost, its Hall gives a comparator signal, and a banner
 * used on the Hall sets the town's colour. See {@code docs/vanilla-gameplay.md}.
 */
public final class TownTies {
    private TownTies() {}

    /** How far from the Hall a golem counts toward the town's safety, in blocks. */
    public static final int GOLEM_RANGE = 48;
    /** Ticks between looks at raids and the Hall's comparator signal. */
    static final int SWEEP = 100;

    /** The pillager raid each town is under, if any (memory only: a raid outlives no restart of this watch). */
    private static final ServerScoped<Map<UUID, Raid>> RAIDS = ServerScoped.of(HashMap::new); // memory-only: the raids being watched now

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (e.getServer().getTickCount() % SWEEP == 0) sweep(e.getServer());
        });
    }

    /** Iron golems players built and snow golems near the town's Hall, while its land is loaded; 0 otherwise. */
    public static int golems(MinecraftServer server, Town t) {
        Optional<ServerLevel> level = levelOf(server, t);
        if (level.isEmpty()) return 0;
        BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
        if (!level.get().isLoaded(hall)) return 0;
        AABB box = new AABB(hall).inflate(GOLEM_RANGE);
        int iron = level.get().getEntitiesOfClass(IronGolem.class, box, g -> g.isAlive() && g.isPlayerCreated()).size();
        int snow = level.get().getEntitiesOfClass(SnowGolem.class, box, net.minecraft.world.entity.LivingEntity::isAlive).size();
        return iron + snow;
    }

    static void sweep(MinecraftServer server) {
        Map<UUID, Raid> raids = RAIDS.get();
        for (Town t : TownSavedData.get(server).all()) {
            Optional<ServerLevel> level = levelOf(server, t);
            if (level.isEmpty()) continue;
            BlockPos hall = new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
            if (!level.get().isLoaded(hall)) continue;
            // The Hall's comparator signal follows the town's mood.
            level.get().updateNeighbourForOutputSignal(hall, level.get().getBlockState(hall).getBlock());
            raids.put(t.id(), watch(server, t, raids.get(t.id()), level.get().getRaidAt(hall)));
        }
    }

    /** One look at the raid on a town: the alarm when one starts, the mood when it ends. Returns the raid to keep watching. */
    static Raid watch(MinecraftServer server, Town t, Raid was, Raid now) {
        if (was != null && (was.isVictory() || was.isLoss() || was.isStopped())) {
            if (!was.isStopped()) Moods.raid(server, t, was.isVictory());
            was = null;
        }
        if (was == null && now != null && now.isActive()) {
            GuardPosts.soundAlarm(server, t.id());
            return now;
        }
        return was;
    }

    /** The Hall's comparator signal: the town's mood from 0 (furious) to 15 (delighted). */
    public static int hallSignal(MinecraftServer server, UUID town) {
        double mood = TownSavedData.get(server).mood(town).mood();
        return Math.max(0, Math.min(15, (int) Math.round(mood / 100.0 * 15)));
    }

    /**
     * A banner used on the town's Hall: its base colour becomes the town's colour, at the usual price of a new colour.
     * Returns whether the banner was used.
     */
    public static boolean banner(ServerPlayer p, ItemStack stack) {
        if (!(stack.getItem() instanceof BannerItem banner)) return false;
        Optional<Town> led = dev.primordia.neoforge.civ.Roles.townFor(p, dev.primordia.core.civ.TownRoles.Act.LEAD);
        if (led.isEmpty()) return false;
        String colour = banner.getColor().getName();
        if (!dev.primordia.core.civ.TownForms.COLOURS.contains(colour)) {
            dev.primordia.neoforge.util.Notify.bar(p, dev.primordia.neoforge.util.Notify.Tone.NOTE, "vanilla.town_ties.banner_colour", TownLooks.colourName(colour));
            return true;
        }
        TownDress.Choice now = TownLooks.now(p.server, led.get());
        TownLooks.choose(p, new TownDress.Choice(now.look(), colour));
        return true;
    }

    private static Optional<ServerLevel> levelOf(MinecraftServer server, Town t) {
        return Optional.ofNullable(server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(t.hall().dim()))));
    }
}
