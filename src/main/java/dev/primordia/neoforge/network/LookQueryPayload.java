package dev.primordia.neoforge.network;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client → server: "I'm looking at this creature, tell me what only you know" (its tribe, its owner's name, its job).
 * The look card asks once when it opens and again now and then while it stays, so this data only goes to the player
 * looking, never to everyone nearby. Answered with {@link LookInfoPayload}.
 *
 * <p>Pattern from look-at info mods that fetch server data per target on demand (written fresh here).
 */
public record LookQueryPayload(int entityId) implements CustomPacketPayload {
    public static final Type<LookQueryPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "look_query"));
    public static final StreamCodec<ByteBuf, LookQueryPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LookQueryPayload::entityId, LookQueryPayload::new);

    /** At most one answer per player this often, whatever the client sends. */
    public static final long MIN_GAP_MS = 200;
    /** Further than this the player can't be looking at it. */
    public static final double RANGE = 24;

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> lastAnswer =
            dev.primordia.neoforge.util.ServerScoped.of(ConcurrentHashMap::new); // memory-only: rate limit

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void handle(LookQueryPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            long now = net.minecraft.Util.getMillis();
            Long last = lastAnswer.get().get(p.getUUID());
            if (last != null && now - last < MIN_GAP_MS) return;
            lastAnswer.get().put(p.getUUID(), now);
            answer(p, msg.entityId()).ifPresent(info -> PacketDistributor.sendToPlayer(p, info));
        });
    }

    /** With its Might and the player's odds, for a chief who would fight as a champion. */
    private static LookInfoPayload champion(LookInfoPayload info, ServerPlayer p, CreatureEntity c) {
        String odds = dev.primordia.neoforge.entity.Mights.odds(p, c);
        return odds.isEmpty() ? info : info.might(dev.primordia.core.companion.Might.shown(c.might()), odds);
    }

    /** "lord" or "ruler" for who leads a city's troops or a civilization, told by their cloak; "" for anybody else. */
    private static String lead(CreatureEntity c) {
        var dress = dev.primordia.core.look.Dress.unpack(c.dress(), 0);
        return !dress.noble() || dev.primordia.neoforge.voyage.headquarters.HqTownsfolk.envoy(c) ? "" : dress.job() == dev.primordia.core.look.Dress.Job.LORD ? "lord" : "ruler"; // who leads an empire of the stars rules too
    }

    /** What the player may learn about the creature with this id, if it is near enough to be looked at. */
    public static java.util.Optional<LookInfoPayload> answer(ServerPlayer p, int entityId) {
        if (!(p.serverLevel().getEntity(entityId) instanceof CreatureEntity c) || c.distanceTo(p) > RANGE)
            return java.util.Optional.empty();
        if (c.aboard() != null) return dev.primordia.neoforge.voyage.AboardBodies.look(p.server, c).map(a -> new LookInfoPayload(entityId, "", a[0], a[1], "", "", "crew", "", ""));
        var rival = dev.primordia.neoforge.tribe.Rivals.lookAt(p, c);
        if (rival.isPresent()) return java.util.Optional.of(new LookInfoPayload(entityId, rival.get()[0], "",
                dev.primordia.neoforge.tribe.RivalCamps.isChief(c) ? "chief" : "", "", "", rival.get()[1], rival.get()[2], "")).map(i -> champion(i, p, c));
        var city = dev.primordia.neoforge.civ.rival.RivalCityWorld.lookAt(p, c);
        if (city.isPresent()) return java.util.Optional.of(new LookInfoPayload(entityId, "", city.get()[0], lead(c).equals("ruler") ? "ruler" : city.get()[1], "", "",
                "city_" + city.get()[2], "", "")).map(i -> champion(i, p, c));
        // An army's or a party's troops are nobody's citizens, and never read "Wild".
        if (dev.primordia.neoforge.civ.war.Armies.madeHere(c)) return java.util.Optional.of(new LookInfoPayload(entityId, "", "", "", "", "",
                dev.primordia.neoforge.civ.war.Armies.leads(p, c) ? "troops_yours" : !lead(c).isEmpty() ? lead(c)
                        : dev.primordia.neoforge.civ.war.Roamers.robs(p.server, c) ? "robber" : "troops", "", ""))
                .map(i -> i.might(dev.primordia.core.companion.Might.shown(c.might()), dev.primordia.neoforge.entity.Mights.odds(p, c)));
        var tribe = dev.primordia.neoforge.tribe.TribeRoles.tribeOf(c);
        String owner = "";
        if (c.isTame() && c.getOwner() instanceof net.minecraft.world.entity.player.Player o) owner = o.getGameProfile().getName();
        else if (c.isTame() && c.getOwnerUUID() != null && p.server.getProfileCache() != null)
            owner = p.server.getProfileCache().get(c.getOwnerUUID()).map(com.mojang.authlib.GameProfile::getName).orElse("");
        String role = tribe.map(t -> dev.primordia.neoforge.tribe.TribeRoles.roleOf(t, c.getUUID())).orElseGet(() -> dev.primordia.neoforge.nest.NestJobs.lives(c) ? c.work.role() : "");
        // Kept by a settlement but not on its member list (an old save, or a list that fell behind): still say whose
        // it is, never "someone's" (playtest 0.25.10).
        String settlement = tribe.map(t -> t.name()).orElseGet(() -> c.groupOwner()
                .filter(o -> o.kind() == dev.primordia.core.ownership.Owner.Kind.SETTLEMENT)
                .flatMap(o -> dev.primordia.neoforge.tribe.TribeSavedData.get(p.server).get(o.id())).map(t -> t.name()).orElse(""));
        var a = dev.primordia.neoforge.job.Activities.of(c.getUUID());
        boolean mine = tribe.isPresent() || dev.primordia.neoforge.nest.NestJobs.lives(c) ? a.job().equals(role) : a.job().equals(c.work.job().id());
        String learnt = dev.primordia.neoforge.tribe.TribeRoles.learntGift(c);
        String talent = tribe.isEmpty() ? "" : dev.primordia.core.tribe.KinTalent.gift(c.getUUID(), dev.primordia.core.tribe.RoleSkills.TALENTS, learnt)
                + "|" + dev.primordia.core.tribe.KinTalent.flaw(c.getUUID(), dev.primordia.core.tribe.RoleSkills.TALENTS, learnt)
                + "|" + dev.primordia.core.tribe.KinTalent.rank(dev.primordia.neoforge.tribe.TribeRoles.practice(c).getOrDefault(role, 0L));
        return java.util.Optional.of(new LookInfoPayload(entityId, settlement, owner, role,
                mine ? a.task() : "", mine ? a.reason() : "", "", "", talent, String.join(",", dev.primordia.core.nest.NestService.seasoned(c.work.days())))
                .might(dev.primordia.core.companion.Might.shown(c.might()), dev.primordia.neoforge.entity.Mights.odds(p, c)));
    }
}
