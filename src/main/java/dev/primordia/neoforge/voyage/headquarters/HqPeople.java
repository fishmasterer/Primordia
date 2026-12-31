package dev.primordia.neoforge.voyage.headquarters;

import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.EmpireRealms;
import dev.primordia.neoforge.voyage.Empires;
import dev.primordia.neoforge.voyage.Galaxies;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who is in a station: its leader, the keeper of each place, guards, passers-by, and the envoys of other empires. Each is
 * at their spot while a player is near, and none is ever saved. A capital's people are its city's ({@code Capitals}).
 */
final class HqPeople {
    private HqPeople() {}

    private static final String TAG = "PrimordiaStation", T_STAR = "Star", T_SPOT = "Spot", T_OF = "Of", T_GUARD = "Guard";
    /** In blocks: they are there this near a player, and go again past the second. */
    private static final int SHOWN = 56, GONE = 72;

    private static final ServerScoped<Map<Integer, Map<Integer, UUID>>> shown = ServerScoped.of(HashMap::new); // memory-only: entities shown now, by star and spot
    private static final ServerScoped<Set<UUID>> ours = ServerScoped.of(HashSet::new); // memory-only: entities spawned this session

    private static final ServerScoped<Map<Integer, Set<Integer>>> fallen = ServerScoped.of(HashMap::new); // memory-only: guards beaten in a fight that is itself not kept, by star and spot

    static void register() {
        WorldClock.every(20, HqPeople::second);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity().getPersistentData().contains(TAG) && !ours.get().contains(e.getEntity().getUUID())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !e.getTarget().getPersistentData().contains(TAG)) return;
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
            if (e.getHand() == InteractionHand.MAIN_HAND) talk(p, e.getTarget()); // nor are they fed with the other hand
        });
    }

    static void second(MinecraftServer server) {
        ServerLevel deep = null;
        Map<Integer, HqVisits.Here> near = new HashMap<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) Stations.here(p).ifPresent(h -> near.put(h.star(), h));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (dev.primordia.neoforge.voyage.space.Deep.is(p.level())) deep = p.serverLevel();
        if (deep != null) for (HqVisits.Here h : near.values()) station(deep, h);
        for (int star : List.copyOf(shown.get().keySet())) if (!near.containsKey(star)) hide(server, star);
    }

    private static void hide(MinecraftServer server, int star) {
        ServerLevel deep = dev.primordia.neoforge.voyage.space.Deep.level(server);
        for (UUID id : shown.get().remove(star).values()) gone(deep.getEntity(id), id);
    }

    private static void gone(@Nullable Entity e, UUID id) {
        ours.get().remove(id);
        if (e != null) e.discard();
    }

    private static boolean still(HqPlan.Use u) {
        return u == HqPlan.Use.LEADER || u == HqPlan.Use.KEEPER || u == HqPlan.Use.GUARD || u == HqPlan.Use.ENVOY || u == HqPlan.Use.EMBASSY;
    }

    /** Whether somebody belongs to a station: they are spoken to, never befriended. */
    static boolean is(Entity e) {
        return e.getPersistentData().contains(TAG);
    }

    /** Whether somebody is a guard at a station. */
    static boolean guard(Entity e) {
        return e.getPersistentData().getCompound(TAG).getBoolean(T_GUARD);
    }

    private static void station(ServerLevel deep, HqVisits.Here h) {
        Map<Integer, UUID> out = shown.get().computeIfAbsent(h.star(), k -> new HashMap<>());
        boolean war = dev.primordia.neoforge.voyage.HqFights.flagged(h.empire());
        if (!war) fallen.get().remove(h.star());
        int envoy = 0;
        for (int i = 0; i < h.plan().spots().size(); i++) {
            HqPlan.Spot s = h.plan().spots().get(i);
            int row = s.use() == HqPlan.Use.ENVOY ? envoy++ : -1;
            if (!still(s.use()) && s.use() != HqPlan.Use.PERSON) continue;
            if (h.taken() && !HqVisits.stays(s, h.plan())) {
                if (out.remove(i) instanceof UUID left) gone(deep.getEntity(left), left);
                continue;
            }
            Vec3 at = new Vec3(h.at().getX() + s.x(), h.at().getY() + s.y(), h.at().getZ() + s.z());
            UUID id = out.get(i);
            Entity m = id == null ? null : deep.getEntity(id);
            if (war && s.use() == HqPlan.Use.GUARD) {
                Set<Integer> down = fallen.get().computeIfAbsent(h.star(), k -> new HashSet<>());
                if (m == null && id != null && deep.isLoaded(BlockPos.containing(at)) || m instanceof CreatureEntity c && (!c.isAlive() || c.isDowned())) down.add(i); // fought and beaten: nobody takes their place in this fight
            }
            if (m != null && s.use() == HqPlan.Use.GUARD) m.setInvulnerable(!war); // only in a fight
            if (war && s.use() != HqPlan.Use.GUARD && s.use() != HqPlan.Use.LEADER || fallen.get().getOrDefault(h.star(), Set.of()).contains(i)) {
                if (id != null) gone(m, id); // the others hide until the fight is over
                out.remove(i);
                continue;
            }
            double near = deep.players().stream().filter(p -> !p.isSpectator()).mapToDouble(p -> p.position().distanceTo(at)).min().orElse(Double.MAX_VALUE);
            String guest = s.use() == HqPlan.Use.EMBASSY ? dev.primordia.neoforge.voyage.EnvoysRow.guest(deep.getServer(), h.empire()).map(UUID::toString).orElse("") : null;
            if (m != null && m.isAlive() && near <= GONE && (guest == null || guest.equals(m.getPersistentData().getCompound(TAG).getString(T_OF)))) {
                if (m.position().distanceTo(at) > 24) m.teleportTo(at.x, at.y, at.z);
                continue;
            }
            if (id != null) {
                gone(m, id);
                out.remove(i);
            }
            if (near > SHOWN) continue;
            LevelChunk c = deep.getChunkSource().getChunkNow(BlockPos.containing(at).getX() >> 4, BlockPos.containing(at).getZ() >> 4);
            if (c == null || Stations.laid(c) == 0) continue;
            String of = guest != null ? guest.isEmpty() ? null : guest : row < 0 ? h.empire() : envoys(deep.getServer(), h.empire(), row);
            if (of == null) continue;
            CreatureEntity made = make(deep, h, s, i, of, at);
            if (made != null) out.put(i, made.getUUID());
        }
    }

    /** Whose envoy has a door on the Row: every written empire the host isn't at war with has one, as far as the doors go. */
    @Nullable
    public static String envoys(MinecraftServer server, String host, int row) {
        return Empires.all().keySet().stream().filter(e -> !e.equals(host) && Empires.between(server, host, e) != Stance.WAR && Empires.core().filter(c -> c.getKey().equals(e)).isEmpty()).sorted().skip(row).findFirst().orElse(null);
    }

    @Nullable
    private static CreatureEntity make(ServerLevel deep, HqVisits.Here h, HqPlan.Spot s, int spot, String of, Vec3 at) {
        CreatureEntity m = Primordia.CREATURE.get().create(deep);
        if (m == null) return null;
        m.moveTo(at.x, at.y, at.z, s.yaw(), 0);
        m.finalizeSpawn(deep, deep.getCurrentDifficultyAt(m.blockPosition()), MobSpawnType.EVENT, null);
        boolean town = s.use() == HqPlan.Use.EMBASSY;
        m.setGenome(town ? dev.primordia.neoforge.voyage.EnvoysRow.body(deep.getServer(), UUID.fromString(of)).orElseThrow() : EmpireRealms.body(deep, of));
        m.setYHeadRot(s.yaw());
        m.setYBodyRot(s.yaw());
        m.setPersistenceRequired();
        m.setInvulnerable(true);
        if (still(s.use()) || HqTownsfolk.stands(h.plan(), spot)) m.setNoAi(true);
        else m.restrictTo(BlockPos.containing(at), 6);
        HqPlace place = h.plan().placeAt(s.x(), s.y(), s.z()).orElse(HqPlace.DOCK);
        String who = HqVisits.empire(of);
        switch (s.use()) {
            case LEADER -> {
                m.setCustomName(Notify.text("voyage.headquarters.leader", who));
                dev.primordia.neoforge.tribe.RivalLife.regent(m, h.kind(), of);
            }
            case KEEPER -> m.setCustomName(place == HqPlace.DOCK ? Notify.text("voyage.headquarters.dock_master") : Notify.text("voyage.headquarters.keeper", HqVisits.name(h.kind(), place)));
            case ENVOY -> m.setCustomName(Notify.text("voyage.empire.envoy_name", who));
            case EMBASSY -> m.setCustomName(dev.primordia.neoforge.voyage.EnvoysRow.name(deep.getServer(), UUID.fromString(of)));
            default -> {}
        }
        if (s.use() != HqPlan.Use.LEADER && !town) HqTownsfolk.dress(m, h.kind(), h.plan(), spot, of, h.empire());
        CompoundTag t = new CompoundTag();
        t.putInt(T_STAR, h.star());
        t.putInt(T_SPOT, spot);
        t.putString(T_OF, of);
        t.putBoolean(T_GUARD, s.use() == HqPlan.Use.GUARD);
        m.getPersistentData().put(TAG, t);
        ours.get().add(m.getUUID());
        if (deep.addFreshEntity(m)) return m;
        ours.get().remove(m.getUUID());
        return null;
    }

    /** The place somebody keeps at a station. */
    static java.util.Optional<HqPlace> keeps(HqVisits.Here h, Entity m) {
        CompoundTag t = m.getPersistentData().getCompound(TAG);
        if (!m.getPersistentData().contains(TAG) || t.getInt(T_STAR) != h.star() || t.getInt(T_SPOT) >= h.plan().spots().size()) return java.util.Optional.empty();
        HqPlan.Spot s = h.plan().spots().get(t.getInt(T_SPOT));
        return s.use() == HqPlan.Use.KEEPER ? h.plan().placeAt(s.x(), s.y(), s.z()) : java.util.Optional.empty();
    }

    /** Whether somebody is the leader at a station. */
    static boolean leads(HqVisits.Here h, Entity m) {
        CompoundTag t = m.getPersistentData().getCompound(TAG);
        return m.getPersistentData().contains(TAG) && t.getInt(T_STAR) == h.star() && t.getInt(T_SPOT) < h.plan().spots().size() && h.plan().spots().get(t.getInt(T_SPOT)).use() == HqPlan.Use.LEADER;
    }

    private static void talk(ServerPlayer p, Entity m) {
        CompoundTag t = m.getPersistentData().getCompound(TAG);
        HqVisits.Here h = HqVisits.here(p).filter(x -> x.star() == t.getInt(T_STAR) && t.getInt(T_SPOT) < x.plan().spots().size()).orElse(null);
        if (h == null) return;
        HqPlan.Spot s = h.plan().spots().get(t.getInt(T_SPOT));
        String who = HqVisits.empire(t.getString(T_OF));
        switch (s.use()) {
            case LEADER -> HqVisits.leader(p, h, m);
            case KEEPER -> {
                HqPlace place = h.plan().placeAt(s.x(), s.y(), s.z()).orElse(HqPlace.DOCK);
                if (HqVisits.keeper(p, h, place, m)) return;
                if (place == HqPlace.DOCK && dev.primordia.neoforge.voyage.Commissions.owed(p, h.empire())) Notify.bar(p, Notify.Tone.NEWS, "voyage.commission.dock_says");
                else Notify.bar(p, Notify.Tone.NOTE, place == HqPlace.DOCK ? "voyage.headquarters.dock_says" : "voyage.headquarters.keeper_says", who);
            }
            case ENVOY -> dev.primordia.neoforge.voyage.EnvoysRow.envoy(p, h, m, t.getString(T_OF));
            case EMBASSY -> Notify.bar(p, Notify.Tone.NOTE, "voyage.row.town_envoy_says");
            case GUARD -> guard(p, t.getInt(T_SPOT));
            default -> HqTownsfolk.talk(p, h, m);
        }
    }

    /** What a guard says: another thing at each post. */
    static void guard(ServerPlayer p, int spot) {
        Notify.bar(p, Notify.Tone.NOTE, "voyage.folk.says.guard." + Math.floorMod(spot, dev.primordia.core.voyage.headquarters.HqFolk.JOB_LINES));
    }

    /** Whose envoy somebody at a station is. */
    static java.util.Optional<String> speaksFor(HqVisits.Here h, Entity m) {
        CompoundTag t = m.getPersistentData().getCompound(TAG);
        return m.getPersistentData().contains(TAG) && t.getInt(T_STAR) == h.star() && t.getInt(T_SPOT) < h.plan().spots().size() && h.plan().spots().get(t.getInt(T_SPOT)).use() == HqPlan.Use.ENVOY ? java.util.Optional.of(t.getString(T_OF)) : java.util.Optional.empty();
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    static java.util.List<Entity> all(ServerLevel deep, HqVisits.Here h, HqPlan.Use use) {
        return shown.get().getOrDefault(h.star(), Map.of()).entrySet().stream().filter(e -> h.plan().spots().get(e.getKey()).use() == use).map(e -> deep.getEntity(e.getValue())).filter(java.util.Objects::nonNull).toList();
    }

    @Nullable
    static Entity shown(ServerLevel deep, HqVisits.Here h, HqPlan.Use use) {
        for (var e : shown.get().getOrDefault(h.star(), Map.of()).entrySet()) if (h.plan().spots().get(e.getKey()).use() == use) return deep.getEntity(e.getValue());
        return null;
    }
}
