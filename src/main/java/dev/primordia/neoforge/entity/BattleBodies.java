package dev.primordia.neoforge.entity;

import dev.primordia.neoforge.network.BattleBodiesPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.species.GenomeSync;
import dev.primordia.neoforge.util.ServerScoped;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Troops lying dead or knocked out on a battlefield (docs/knock-outs.md). A troop made for one battle stops being a creature when it
 * falls: nothing here has a mind, a hitbox or a tick, so a field can be strewn with them. Clients draw them
 * ({@code BattleBodiesClient}). Whoever runs the battle clears its ground at the end.
 */
public final class BattleBodies {
    private BattleBodies() {}

    /** How near a player must come to be told of a body, in blocks: further than creatures are drawn. */
    private static final double NEAR = 192;

    private record Lying(BattleBodiesPayload.Body body, long genomeKey, CompoundTag genome) {
        boolean in(AABB area) { return area.contains(body.x(), body.y(), body.z()); }
    }

    /** The bodies a player's client has, all in one level. */
    private record Known(ResourceKey<Level> level, IntSet ids) {}

    private static final ServerScoped<Map<ResourceKey<Level>, List<Lying>>> lying = ServerScoped.of(HashMap::new); // memory-only: a battle ends with the server
    private static final ServerScoped<Map<UUID, Known>> known = ServerScoped.perPlayer(HashMap::new); // memory-only: what each client was sent

    public static void register() {
        NeoForge.EVENT_BUS.addListener(BattleBodies::tick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> known.get().remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> {
            if (e.getLevel() instanceof ServerLevel l) lying.get().remove(l.dimension());
        });
    }

    /** A dead or knocked-out troop becomes a body where it lies, and is a creature no more. */
    static void lay(CreatureEntity c) {
        if (!(c.level() instanceof ServerLevel level) || c.isRemoved()) return;
        var looks = c.getEntityData().getNonDefaultValues();
        List<ItemStack> worn = Arrays.stream(EquipmentSlot.values()).map(s -> c.getItemBySlot(s).copy()).toList();
        lying.get().computeIfAbsent(level.dimension(), k -> new ArrayList<>()).add(new Lying(
                new BattleBodiesPayload.Body(c.getX(), c.getY(), c.getZ(), c.yBodyRot, c.getScale(),
                        new ClientboundSetEntityDataPacket(c.getId(), looks == null ? List.of() : looks), worn),
                c.genomeKey(), c.genomeTag()));
        for (ServerPlayer p : level.players()) tell(p, level); // before the creature goes, so nobody sees a gap
        c.discard();
    }

    /** How many lie in an area. */
    public static int count(ServerLevel level, AABB area) {
        return (int) lying.get().getOrDefault(level.dimension(), List.of()).stream().filter(b -> b.in(area)).count();
    }

    /** The battle there is over: its bodies are gone. */
    public static void clear(ServerLevel level, AABB area) {
        List<Lying> here = lying.get().get(level.dimension());
        if (here == null) return;
        List<Integer> gone = here.stream().filter(b -> b.in(area)).map(b -> b.body.id()).toList();
        here.removeIf(b -> b.in(area));
        if (here.isEmpty()) lying.get().remove(level.dimension());
        for (ServerPlayer p : level.players()) {
            Known k = known.get().get(p.getUUID());
            if (k == null || k.level != level.dimension()) continue;
            List<Integer> theirs = gone.stream().filter(id -> k.ids.remove(id.intValue())).toList();
            if (!theirs.isEmpty()) Net.send(p, new BattleBodiesPayload(List.of(), theirs));
        }
    }

    private static void tick(ServerTickEvent.Post e) {
        if (lying.get().isEmpty() || e.getServer().getTickCount() % 20 != 0) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) tell(p, p.serverLevel());
    }

    /** Sends a player the bodies near them that their client lacks. */
    private static void tell(ServerPlayer p, ServerLevel level) {
        List<Lying> here = lying.get().get(level.dimension());
        if (here == null) return;
        Known k = known.get().compute(p.getUUID(), (id, was) -> was != null && was.level == level.dimension() ? was
                : new Known(level.dimension(), new IntOpenHashSet()));
        List<Lying> fresh = here.stream().filter(b -> !k.ids.contains(b.body.id()) && p.distanceToSqr(b.body.x(), b.body.y(), b.body.z()) < NEAR * NEAR).toList();
        if (fresh.isEmpty()) return;
        for (Lying b : fresh) GenomeSync.ensureSent(p, b.genomeKey, b.genome);
        if (Net.send(p, new BattleBodiesPayload(fresh.stream().map(Lying::body).toList(), List.of())))
            for (Lying b : fresh) k.ids.add(b.body.id());
    }

    /** Test hook: the body of a creature, by the id it had, as clients are told of it. */
    public static Optional<BattleBodiesPayload.Body> forTests(ServerLevel level, int id) {
        return lying.get().getOrDefault(level.dimension(), List.of()).stream().map(Lying::body).filter(b -> b.id() == id).findFirst();
    }
}
