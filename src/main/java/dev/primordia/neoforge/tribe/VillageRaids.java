package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.core.civ.war.PlayerSiegeRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.Demands;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.TownWars;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Players raiding the tribes of a rival city, as a village is raided in Bannerlord (docs/villages.md): its people fight first, then the
 * raiders stay by its Totem until they have everything. It gives its city nothing until it has mended ({@link VillageRules#MENDS}).
 */
public final class VillageRaids {
    private VillageRaids() {}

    private static final int SECOND = 20;
    /** What the city thinks of the town for it: half of what a raid on the city itself costs. */
    private static final int HELD_AGAINST = 15;

    /** A raid that goes on: whose, how much of it is done, and when a raider was last there. */
    private static final class Raid {
        final UUID town;
        double done;
        long seen;
        /** Whether its people are beaten and its goods are being taken. */
        boolean looting;
        final ServerBossEvent bar;

        Raid(UUID town, String tribe, long now) {
            this.town = town;
            seen = now;
            bar = new ServerBossEvent(Notify.text("tribe.raid.fight", tribe), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
        }
    }

    private static final ServerScoped<Map<UUID, Raid>> RAIDS = ServerScoped.of(HashMap::new); // memory-only: a raid the server stops in is off

    static void register() {
        WorldClock.every(SECOND, VillageRaids::step);
    }

    // ---- starting ---------------------------------------------------------------------------------------------------

    /** Why a player can't raid this tribe now; empty when they can. Only for a tribe that belongs to a city. */
    static Optional<Component> refusal(ServerPlayer p, RivalTribe r) {
        MinecraftServer server = p.server;
        RivalCity c = Villages.city(server, r.id()).orElseThrow();
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        if (t == null) return Optional.of(Notify.text("tribe.raid.no.town"));
        if (!Roles.may(server, t, p.getUUID(), TownRoles.Act.WAR_BANNER)) return Optional.of(Notify.text("tribe.raid.no.role"));
        Optional<Component> kept = dev.primordia.neoforge.civ.rival.ConquestTowns.refusal(server, t.id(), c.id());
        if (kept.isPresent()) return kept;
        Town holder = RivalCities.holder(server, c.id()).flatMap(id -> TownSavedData.get(server).get(id)).orElse(null);
        if (holder != null) {
            if (holder.id().equals(t.id())) return Optional.of(Notify.text("tribe.raid.no.yours"));
            Optional<TownWars.War> war = TownWars.between(server, t.id(), holder.id());
            if (war.isEmpty() || !PlayerSiegeRules.warned(war.get().since(), WorldClock.day(server))) return Optional.of(Notify.text("tribe.raid.no.peace", c.name(), holder.name()));
            if (!online(server, holder)) return Optional.of(Notify.text("tribe.raid.no.away", holder.name()));
        } else {
            if (Demands.leftBe(server, c.id(), t.id())) return Optional.of(Notify.text("tribe.raid.no.paid", c.name()));
            if (Dealings.treaty(server, c.id(), t.id()) && !Roles.may(server, t, p.getUUID(), TownRoles.Act.BREAK_WORD)) return Optional.of(Notify.text("tribe.raid.no.word", c.name()));
        }
        dev.primordia.core.civ.rival.PledgeRules.Pledge pledge = Pledges.of(server, r.id(), t.id());
        if (pledge.way().filter(w -> w != dev.primordia.core.civ.rival.Bar.FORCE).isPresent()) return Optional.of(Notify.text("tribe.pledge.no.raid", r.name()));
        int mends = Villages.mends(server, r.id());
        if (mends > 0) return Optional.of(Notify.text("tribe.raid.no.mends", mends));
        return RAIDS.get().containsKey(r.id()) ? Optional.of(Notify.text("tribe.raid.no.already")) : Optional.empty();
    }

    /** A player orders a raid. Returns whether that was answered: not for a tribe that belongs to no city. */
    static boolean start(ServerPlayer p, RivalTribe r) {
        MinecraftServer server = p.server;
        RivalCity c = Villages.city(server, r.id()).orElse(null);
        if (c == null) return false;
        Optional<Component> no = refusal(p, r);
        if (no.isPresent()) {
            Notify.bar(p, no.get());
            return true;
        }
        Town t = RivalCities.townOf(server, p.getUUID()).orElseThrow();
        RAIDS.get().put(r.id(), new Raid(t.id(), r.name(), WorldClock.now(server)));
        RivalCities.attacked(server, c.id(), t.id());
        RivalCities.addRelation(server, c.id(), t.id(), -HELD_AGAINST, "you raided its tribe");
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "tribe.raid.on", t.name(), r.name(), c.name());
        RivalCities.holder(server, c.id()).flatMap(id -> TownSavedData.get(server).get(id))
                .ifPresent(h -> Notify.alertAll(server, RivalCities.members(server, h), "tribe.raid.on_yours", t.name(), r.name(), c.name()));
        RivalCamps.caughtStealing(p, r.id());
        if (Armies.of(p).isPresent() && Armies.with(p).isEmpty()) Notify.bar(p, Notify.Tone.NOTE, "tribe.camp_fight.far");
        return true;
    }

    private static boolean online(MinecraftServer server, Town t) {
        return RivalCities.members(server, t).stream().anyMatch(m -> server.getPlayerList().getPlayer(m) != null);
    }

    // ---- the raid ---------------------------------------------------------------------------------------------------

    private static void step(MinecraftServer server) {
        long now = WorldClock.now(server);
        for (Map.Entry<UUID, Raid> e : List.copyOf(RAIDS.get().entrySet())) {
            RivalTribe r = RivalSavedData.get(server).get(e.getKey()).orElse(null);
            RivalCity c = Villages.city(server, e.getKey()).orElse(null);
            ServerLevel level = r == null ? null : Rivals.levelOf(server, r.camp().dim());
            if (c == null || level == null || step(level, r, c, e.getValue(), now)) {
                e.getValue().bar.removeAllPlayers();
                RAIDS.get().remove(e.getKey());
            }
        }
        if (Math.floorMod(now, 3L * SECOND) < SECOND) smoke(server);
    }

    /** One second of a raid. Returns whether it is over. */
    private static boolean step(ServerLevel level, RivalTribe r, RivalCity c, Raid raid, long now) {
        MinecraftServer server = level.getServer();
        Town t = TownSavedData.get(server).get(raid.town).orElse(null);
        if (t == null || RivalCities.holder(server, c.id()).filter(raid.town::equals).isPresent()) return true; // the city became theirs
        Vec3 camp = Vec3.atBottomCenterOf(RivalCamps.campPos(r));
        List<UUID> members = RivalCities.members(server, t);
        List<ServerPlayer> here = level.getPlayers(p -> p.isAlive() && !p.isSpectator() && members.contains(p.getUUID()) && p.position().closerThan(camp, VillageRules.RAID_RANGE));
        // Whoever walks off still sees the bar for a way, which says why it stands still.
        List<ServerPlayer> see = level.getPlayers(p -> !p.isSpectator() && members.contains(p.getUUID()) && p.position().closerThan(camp, VillageRules.RAID_SEEN));
        for (ServerPlayer p : List.copyOf(raid.bar.getPlayers())) if (!see.contains(p)) raid.bar.removePlayer(p);
        see.forEach(raid.bar::addPlayer);
        if (here.isEmpty()) {
            raid.bar.setName(Notify.text("tribe.raid.paused", VillageRules.RAID_RANGE, clock(VillageRules.RAID_LEFT - (now - raid.seen))));
            if (now - raid.seen < VillageRules.RAID_LEFT) return false;
            Notify.newsAll(server, members, Notify.Tone.NOTE, "tribe.raid.off", r.name());
            return true;
        }
        raid.seen = now;
        boolean fights = !RivalCamps.folk(server, r.id()).isEmpty();
        double fast = VillageRules.raids(men(here, WorldClock.day(server)));
        if (fights) for (ServerPlayer p : here) {
            RivalCamps.caughtStealing(p, r.id());
            CampFight.join(p, r);
        }
        else {
            if (!raid.looting) for (ServerPlayer p : here) Notify.news(p, Notify.Tone.NEWS, "tribe.raid.loots", r.name(), VillageRules.RAID_RANGE, clock((1 - raid.done) / fast));
            raid.done += fast * SECOND;
            here.forEach(p -> CampFight.loot(p, r));
        }
        raid.looting = !fights;
        raid.bar.setName(fights ? Notify.text("tribe.raid.fight", r.name()) : Notify.text("tribe.raid.bar", r.name(), clock((1 - raid.done) / fast)));
        raid.bar.setProgress((float) Math.min(1, raid.done));
        if (raid.done < 1) return false;
        int left = done(level, r, c);
        Pledges.beaten(server, r, t);
        dev.primordia.neoforge.civ.rival.TownNames.did(server, t.id(), dev.primordia.core.civ.rival.TownName.Deed.RAIDED_TRIBE);
        Notify.eventAll(server, members, "town", "tribe.raid.done", t.name(), r.name(), c.name(), VillageRules.MENDS);
        if (left > 0) Notify.eventAll(server, members, "town", "tribe.raid.left", left);
        return true;
    }

    /** So many ticks as minutes and seconds. */
    private static String clock(double ticks) {
        int s = (int) Math.max(0, Math.ceil(ticks / SECOND));
        return "%d:%02d".formatted(s / 60, s % 60);
    }

    /** A player beat the last of a camp without having ordered a raid: they are told how to take its goods, if they may. */
    static void beaten(ServerPlayer p, RivalTribe r) {
        if (r.members() > 0 || !RivalCamps.folk(p.server, r.id()).isEmpty() || Villages.city(p.server, r.id()).isEmpty() || refusal(p, r).isPresent()) return;
        Notify.news(p, Notify.Tone.NOTE, "tribe.raid.none_yet", r.name());
    }

    /** The raiders: the players there, and those of their parties who can fight. */
    private static int men(List<ServerPlayer> here, long day) {
        int n = 0;
        for (ServerPlayer p : here) n += 1 + Armies.with(p).map(Party::roster).map(x -> x.fit(day)).orElse(0);
        return n;
    }

    /** They have everything: a load of its good and a day of its food lie by the Totem, and it has to mend. How many of its people go for good. */
    private static int done(ServerLevel level, RivalTribe r, RivalCity c) {
        MinecraftServer server = level.getServer();
        BlockPos at = RivalCamps.campPos(r).above();
        Villages.good(server, r.id()).ifPresent(good -> crates(level, at, good, Villages.crates(r)));
        crates(level, at, "minecraft:bread", 1);
        return Villages.raided(server, r.id());
    }

    private static void crates(ServerLevel level, BlockPos at, String good, int n) {
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(good)).ifPresent(item -> {
            for (int i = 0; i < n; i++) Block.popResource(level, at, new ItemStack(item, TradeRoute.CRATE));
        });
    }

    /** Smoke stands over a raided camp until it has mended. */
    private static void smoke(MinecraftServer server) {
        long day = WorldClock.day(server);
        for (VillageRules.Village v : Villages.state(server).villages()) {
            if (v.mends(day) == 0) continue;
            RivalTribe r = RivalSavedData.get(server).get(v.tribe()).orElse(null);
            ServerLevel level = r == null || !r.placed() ? null : Rivals.levelOf(server, r.camp().dim());
            if (level == null || !level.isLoaded(RivalCamps.campPos(r))) continue;
            Vec3 at = Vec3.atBottomCenterOf(RivalLife.fire(r));
            for (int i = 0; i < 3; i++) level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, at.x + (i - 1) * 4, at.y + 2, at.z + (i % 2) * 4, 1, 0.3, 0.2, 0.3, 0.01);
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static Optional<Component> forTestsRefusal(ServerPlayer p, RivalTribe r) {
        return refusal(p, r);
    }

    /** Orders a raid, then runs so many seconds of it. Returns how much is done, or 1 once it is over. */
    public static double forTestsRaid(ServerPlayer p, RivalTribe r, int seconds) {
        start(p, r);
        for (int i = 0; i < seconds; i++) step(p.server);
        return Optional.ofNullable(RAIDS.get().get(r.id())).map(x -> x.done).orElse(1.0);
    }
}
