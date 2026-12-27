package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.Townsfolk;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureRecord;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notices;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Worlds from before 0.41, whose squads were eight citizens each (docs/squads.md, "Old worlds"). As such a world opens, everyone
 * who served in one becomes a troop of the same rank in the town's garrison, or in the party they marched with, and is a citizen
 * no longer. Nobody is lost, and neither is what their squad had learnt nor who was hurt. Citizens who served in none stay as they are.
 */
public final class OldSquads {
    private OldSquads() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** What a town's old squads come to. Nothing of the world changes until all of it is known. */
    private record Read(Town town, Garrisons.Garrison garrison, List<Party> parties, Set<UUID> served, Set<String> groups, Optional<UUID> leader) {}

    /**
     * Reads what an old world kept, once: what is read is no longer kept. Each town goes by itself, so one that can't be read
     * keeps what it had for the next start, and stops neither the others nor the world from opening.
     */
    public static void convert(MinecraftServer server) {
        Garrisons.Data g = Garrisons.Data.get(server);
        Armies.Data a = Armies.Data.get(server);
        if (g.old.isEmpty() && a.oldParties.isEmpty() && a.oldBodies.isEmpty()) return;
        Map<UUID, CompoundTag> bodies = new HashMap<>();
        for (Tag x : a.oldBodies) if (((CompoundTag) x).hasUUID("Id")) bodies.put(((CompoundTag) x).getUUID("Id"), (CompoundTag) x);
        List<CompoundTag> parties = new ArrayList<>();
        for (Tag x : a.oldParties) parties.add((CompoundTag) x);
        ListTag left = new ListTag();
        for (Tag x : g.old) {
            CompoundTag old = (CompoundTag) x;
            Optional<Read> read;
            try {
                read = town(server, old, parties, bodies);
            } catch (RuntimeException e) {
                LOG.error("The squads of town {} can't be read. They are kept as they were.", old.hasUUID("Town") ? old.getUUID("Town") : "?", e);
                left.add(old);
                continue;
            }
            read.ifPresent(r -> settle(server, r));
        }
        g.old = left;
        if (left.isEmpty()) { // whoever couldn't be read needs these again
            a.oldParties = new ListTag();
            a.oldBodies = new ListTag();
        }
        g.setDirty();
        a.setDirty();
    }

    /** They are troops from here on, and citizens no longer. */
    private static void settle(MinecraftServer server, Read r) {
        UUID id = r.town().id();
        Garrisons.Data.get(server).put(id, r.garrison());
        r.parties().forEach(Armies.Data.get(server)::put);
        r.groups().forEach(g -> Crews.leader(server, id, g, null));
        r.leader().ifPresent(l -> Crews.leader(server, id, Garrisons.group(id), l));
        r.served().forEach(who -> Tribes.lost(server, who));
        if (!r.served().isEmpty()) Notices.later(server, RivalCities.members(server, r.town()), Notify.text("civ.garrison.converted", r.served().size(), r.town().name()));
    }

    private static Optional<Read> town(MinecraftServer server, CompoundTag old, List<CompoundTag> parties, Map<UUID, CompoundTag> bodies) {
        if (!old.hasUUID("Town")) return Optional.empty();
        UUID id = old.getUUID("Town");
        Town t = TownSavedData.get(server).get(id).orElse(null);
        if (t == null) return Optional.empty(); // a town that is no more has no troops
        long day = Garrisons.day(server, id);
        Garrisons.Garrison was = Garrisons.of(server, id);
        Roster home = was.roster();
        Map<CompoundTag, Roster> marching = new LinkedHashMap<>();
        Set<UUID> gone = new HashSet<>(was.gone());
        gone.addAll(Garrisons.ids(old, "Gone"));
        Map<String, UUID> leaders = Crews.of(server, id).leaders();
        UUID leader = null;
        Set<UUID> served = new HashSet<>();
        Set<String> groups = new HashSet<>();
        ListTag squads = old.getList("Squads", Tag.TAG_COMPOUND);
        for (int i = 0; i < squads.size(); i++) {
            CompoundTag c = squads.getCompound(i);
            Squad s = SquadNbt.read(Garrisons.mended(id, i, c)).orElse(null);
            if (s == null) continue;
            UUID led = leaders.get(CrewShares.squad(s.id()));
            if (led != null) {
                if (leader == null) leader = led;
                groups.add(CrewShares.squad(s.id()));
            }
            CompoundTag out = parties.stream().filter(p -> p.hasUUID("Town") && p.getUUID("Town").equals(id) && p.hasUUID("Id") && p.hasUUID("Leader")
                    && !p.getString("State").equals(Party.State.HOME.name()) && squads(p).contains(s.id())).findFirst().orElse(null);
            // Who they were: each species is a stack of its own, and so are those who are out.
            Map<UUID, List<Long>> here = new LinkedHashMap<>(), away = new LinkedHashMap<>();
            ListTag members = c.getList("Members", Tag.TAG_COMPOUND);
            for (Tag x : members) {
                CompoundTag m = (CompoundTag) x;
                if (!m.hasUUID("Id")) continue;
                UUID who = m.getUUID("Id");
                Genome body = body(server, id, who, bodies.get(who)).orElse(null);
                if (body != null) Garrisons.look(server, body);
                boolean marches = out != null && bodies.containsKey(who) && bodies.get(who).getBoolean("Out");
                (marches ? away : here).computeIfAbsent(body == null ? s.species() : body.id(), k -> new ArrayList<>()).add(m.getLong("Back"));
                if (!marches) gone.add(who); // its creature stands in town, or waits for its chunk there
                served.add(who);
            }
            for (var e : here.entrySet()) home = home.with(stack(id, s, e.getKey(), e.getValue(), members.size()));
            if (out != null) for (var e : away.entrySet())
                marching.put(out, marching.getOrDefault(out, Roster.NONE).with(RosterRules.marching(stack(id, s, e.getKey(), e.getValue(), members.size()), day)));
        }
        List<Party> out = new ArrayList<>();
        marching.forEach((p, r) -> out.add(new Party(p.getUUID("Id"), id,
                new Party.Leader(p.getString("LedBy").equals(Party.Leader.Kind.COMPANION.name()) ? Party.Leader.Kind.COMPANION : Party.Leader.Kind.PLAYER, p.getUUID("Leader")),
                r, Party.State.byId(p.getString("State")), p.getString("Dim"), p.getDouble("X"), p.getDouble("Z"),
                RosterRules.eats(r.size()) * RosterRules.PACK_DAYS, 0, 0, dev.primordia.core.civ.war.Captives.NONE)));
        return Optional.of(new Read(t, new Garrisons.Garrison(home, gone, was.hungry(), was.spirit(), was.jail()), out, served, groups, Optional.ofNullable(leader)));
    }

    /** Those of a squad who are of one species, all of them this town's own people: of its rank, with their share of what it had learnt. */
    private static Squad stack(UUID town, Squad s, UUID species, List<Long> back, int all) {
        return new Squad(UUID.randomUUID(), s.rank(), s.troop(), back.size(), back.stream().filter(b -> b > 0).toList(), species, new Claimant(Claimant.SETTLEMENT, town),
                (int) ((long) s.xp() * back.size() / Math.max(1, all)), s.unpaid());
    }

    private static List<UUID> squads(CompoundTag party) {
        List<UUID> out = new ArrayList<>();
        for (Tag x : party.getList("Squads", Tag.TAG_INT_ARRAY)) if (((IntArrayTag) x).size() == 4) out.add(NbtUtils.loadUUID(x));
        return out;
    }

    /** The body a member of a squad had: as it was kept on the march, or its people's own. */
    private static Optional<Genome> body(MinecraftServer server, UUID town, UUID who, CompoundTag kept) {
        Optional<Genome> own = kept == null ? Optional.empty() : CreatureRecord.summary(kept.getCompound("Creature")).genome()
                .flatMap(g -> GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, g).result());
        if (own.isPresent()) return own;
        Tribe tribe = TribeSavedData.get(server).get(town).orElse(null);
        if (tribe == null) return Optional.empty();
        return tribe.find(who).flatMap(m -> Townsfolk.body(server, tribe, m)).or(() -> Optional.ofNullable(tribe.copy().body()));
    }

    /** Tests: this town's squads, and these parties and bodies, are as an old world kept them. */
    public static void forTestsOld(MinecraftServer server, CompoundTag town, ListTag parties, ListTag bodies) {
        Garrisons.Data.get(server).old.add(town);
        Armies.Data.get(server).oldParties = parties;
        Armies.Data.get(server).oldBodies = bodies;
    }
}
