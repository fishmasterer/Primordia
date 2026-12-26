package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.civ.family.Family;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * One of each family that waits at a town's gate ({@link Households.Gate}), standing on the avenue while a player is about.
 * Using it says who they are and what they want; using it again welcomes them. They are never saved.
 */
public final class GateFamilies {
    private GateFamilies() {}

    public static final String TAG = "primordia_family_at_gate";
    /** Players this close to the Hall are about. */
    private static final int ABOUT = 80;
    /** Ticks in which a second use welcomes them. */
    private static final int AGAIN = 10 * 20;

    private record Waiting(UUID town, HouseNames.Name name) {}

    private record Asked(UUID who, long until) {}

    private static final ServerScoped<Map<UUID, Waiting>> WAITING = ServerScoped.of(HashMap::new); // memory-only: which creature stands for which family; they are placed again after a restart
    private static final ServerScoped<Map<UUID, Asked>> ASKED = ServerScoped.of(HashMap::new); // memory-only: whom a player just spoke to

    static void register() {
        WorldClock.every(Families.TICK, GateFamilies::tick);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity().getPersistentData().getBoolean(TAG) && !WAITING.get().containsKey(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (WAITING.get().containsKey(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !WAITING.get().containsKey(e.getTarget().getUUID())) return;
            if (e.getHand() == InteractionHand.MAIN_HAND) use(p, e.getTarget());
            e.setCancellationResult(InteractionResult.SUCCESS);
            e.setCanceled(true);
        });
    }

    /** The creatures standing for a town's waiting families now. */
    public static List<UUID> standing(UUID town) {
        return WAITING.get().entrySet().stream().filter(e -> e.getValue().town().equals(town)).map(Map.Entry::getKey).toList();
    }

    private static void tick(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) tick(server, t);
    }

    /** Puts one of each waiting family at the gate, and takes away those who moved in or went on. Public for tests. */
    public static void tick(MinecraftServer server, Town t) {
        ServerLevel level = Towns.levelOf(server, t);
        if (level == null) return;
        List<Family> families = Households.of(server, t.id()).gate().map(Households.Gate::families).orElse(List.of());
        List<HouseNames.Name> missing = new ArrayList<>(families.stream().map(Family::name).toList());
        for (UUID id : standing(t.id())) {
            HouseNames.Name name = WAITING.get().get(id).name();
            Entity e = level.getEntity(id);
            if (e != null && e.isAlive() && missing.remove(name)) continue;
            WAITING.get().remove(id);
            if (e != null) e.discard();
        }
        if (missing.isEmpty() || !about(server, t, level)) return;
        for (int i = 0; i < families.size(); i++) if (missing.contains(families.get(i).name())) stand(server, t, level, families.get(i), i);
    }

    private static boolean about(MinecraftServer server, Town t, ServerLevel level) {
        return RivalCities.members(server, t).stream().map(server.getPlayerList()::getPlayer)
                .anyMatch(p -> p != null && p.level() == level && Math.hypot(p.getX() - t.hall().x(), p.getZ() - t.hall().z()) <= ABOUT);
    }

    /** At the end of the south avenue, one on each side. */
    private static void stand(MinecraftServer server, Town t, ServerLevel level, Family f, int side) {
        Optional<Genome> body = f.city().isPresent() ? Families.body(server, f.city().get())
                : Tribes.body(server, t.id());
        int x = t.hall().x() + (side == 0 ? -2 : 2), z = t.hall().z() + CityPlan.edge(Towns.size(server, t).rings) - 1;
        if (body.isEmpty() || !level.isLoaded(new BlockPos(x, t.hall().y(), z))) return;
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return;
        c.setGenome(body.get());
        c.moveTo(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 180, 0);
        c.setGroupOwner(Owner.settlement(f.city().orElse(c.getUUID()))); // nobody's yet, so nobody tames or commands it
        c.getPersistentData().putBoolean(TAG, true);
        c.setCustomName(Families.name(f).copy().withStyle(ChatFormatting.GOLD));
        c.setCustomNameVisible(true);
        c.restrictTo(c.blockPosition(), 2);
        WAITING.get().put(c.getUUID(), new Waiting(t.id(), f.name()));
        if (!level.addFreshEntity(c)) WAITING.get().remove(c.getUUID());
        else c.addTag(Raids.RAIDER_TAG); // keeps a plant-eater from bolting, as for a city's visitors
    }

    /** A player uses one: the first time it tells about its family, the second time that moves in. Public for tests. */
    public static void use(ServerPlayer p, Entity e) {
        Waiting w = WAITING.get().get(e.getUUID());
        Optional<Town> t = w == null ? Optional.empty() : TownSavedData.get(p.server).get(w.town());
        Optional<Households.Gate> gate = t.flatMap(x -> Households.of(p.server, x.id()).gate());
        Optional<Family> f = gate.flatMap(g -> g.families().stream().filter(x -> x.name().equals(w.name())).findFirst());
        if (f.isEmpty()) return;
        long now = p.serverLevel().getGameTime();
        Asked was = ASKED.get().get(p.getUUID());
        if (was == null || !was.who().equals(e.getUUID()) || now > was.until()) {
            ASKED.get().put(p.getUUID(), new Asked(e.getUUID(), now + AGAIN));
            MutableComponent wants = Component.empty();
            for (var want : f.get().wants()) {
                if (!wants.getSiblings().isEmpty()) wants.append(", ");
                wants.append(Component.translatable("primordia.ui.family.want." + want.id()));
            }
            Notify.news(p, Notify.Tone.NOTE, "civ.families.hello", Families.name(f.get()), Families.trade(f.get()), wants);
            return;
        }
        ASKED.get().remove(p.getUUID());
        if (TribeSavedData.get(p.server).get(w.town()).filter(x -> TribeRoles.mayCommand(p, x)).isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.families.not_you");
            return;
        }
        Families.welcome(p.server, t.get(), w.name()).ifPresent(why -> Notify.news(p, why));
        tick(p.server, t.get());
    }
}
