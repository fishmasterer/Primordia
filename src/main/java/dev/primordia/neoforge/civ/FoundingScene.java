package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownDress;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.core.moment.Founding;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.FoundingPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * The world's side of a tribe becoming a city ({@link Founding}): who sees it, and what their kin do meanwhile. The town is founded before it
 * starts, so leaving or skipping changes nothing.
 */
public final class FoundingScene {
    private FoundingScene() {}

    private record Run(ServerLevel level, BlockPos totem, BlockPos hall, List<UUID> kin, Set<UUID> watch, long from) {}

    private static final ServerScoped<List<Run>> RUNS = ServerScoped.of(() -> new ArrayList<>()); // memory-only: seconds long

    static void register() {
        WorldClock.every(1, FoundingScene::tick);
        // Nobody who watches can be hurt until it is over.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (LivingIncomingDamageEvent e) -> {
            if (e.getEntity().level().isClientSide || RUNS.get().isEmpty() || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
            for (Run r : RUNS.get()) if (r.watch.contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
    }

    static void begin(ServerPlayer founder, Town town, Tribe tribe, ServerLevel level) {
        MinecraftServer server = founder.server;
        BlockPos hall = Towns.hallOf(town), totem = new BlockPos(tribe.totem().x(), tribe.totem().y(), tribe.totem().z());
        // A Hall far from its Totem has its own flame: the picture can't hold both.
        if (!tribe.totem().dim().equals(level.dimension().location().toString()) || !totem.closerThan(hall, Founding.NEAR) || !level.isLoaded(totem)) totem = hall;
        CitySize size = Towns.size(server, town);
        FoundingPayload msg = new FoundingPayload(totem, hall, TownBuildings.palette(server, town, level, hall), TownDress.stage(size, town.level()), TownStreets.tier(size, town.level()), town.name(), town.citizensAtFounding());
        List<UUID> members = dev.primordia.neoforge.civ.rival.RivalCities.members(server, town);
        List<ServerPlayer> watch = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (!p.blockPosition().closerThan(hall, Founding.NEAR)) continue;
            if (p == founder || members.contains(p.getUUID())) {
                watch.add(p);
                Net.send(p, msg);
            } else p.playNotifySound(PrimordiaSounds.TOWN_BELL.get(), SoundSource.BLOCKS, 1, 1);
        }
        RUNS.get().add(new Run(level, totem, hall, tribe.members().stream().map(TribeMember::id).toList(), watch.stream().map(ServerPlayer::getUUID).collect(Collectors.toSet()), WorldClock.now(server)));
    }

    /** Whether this player is watching one now. */
    public static boolean forTestsWatches(ServerPlayer p) { return RUNS.get().stream().anyMatch(r -> r.watch.contains(p.getUUID())); }

    private static void tick(MinecraftServer server) {
        List<Run> runs = RUNS.get();
        if (runs.isEmpty()) return;
        long now = WorldClock.now(server);
        runs.removeIf(r -> now >= r.from + Math.round(Founding.LENGTH * 20) + 10);
        for (Run r : runs) {
            double t = (now - r.from) / 20.0;
            if ((now - r.from) % 5 == 0) for (int i = 0; i < r.kin.size(); i++)
                if (r.level.getEntity(r.kin.get(i)) instanceof CreatureEntity c && c.isAlive()) plays(r, c, i, t);
        }
    }

    /** They turn to the flame, run to the Hall when it lands there, and cheer. */
    private static void plays(Run r, CreatureEntity c, int i, double t) {
        if (t < Founding.LANDS) {
            c.getNavigation().stop();
            c.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(t < Founding.LEAPS ? r.totem.above(2) : r.hall.above(2)));
        } else if (t < Founding.CARD) {
            double a = i * 2.39996, far = 4 + i % 3 * 1.5;
            if (c.position().distanceToSqr(Vec3.atCenterOf(r.hall)) > 49) c.getNavigation().moveTo(r.hall.getX() + 0.5 + Math.cos(a) * far, r.hall.getY(), r.hall.getZ() + 0.5 + Math.sin(a) * far, 1.3);
        } else if (t < Founding.CARD + 0.25) c.celebrate();
    }
}
