package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.crew.CrewShares;
import dev.primordia.core.civ.crew.HouseNames;
import dev.primordia.core.job.AutoCounts;
import dev.primordia.core.tribe.RoleAssignment;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.TownCrewsPayload;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A town's crews (town people design, Dec 2026): the share of its hands each job gets ({@link CrewShares}) and the
 * befriended creature that leads each group. A leader works in its crew and everyone in it works a little better.
 * Leaders are kept by group id, so a group that isn't a job (a town's squad) can have one too.
 */
public final class Crews {
    private Crews() {}

    /** @param shares blocks by job id, only those the player set; @param leaders who leads, by group id */
    public record Town(Map<String, Integer> shares, Map<String, UUID> leaders) {
        static final Town NEW = new Town(Map.of(), Map.of());
        static final Codec<Town> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, Codec.INT), "Shares", Map.<String, Integer>of()).forGetter(Town::shares),
                WorldCodecs.field(WorldCodecs.map(Codec.STRING, WorldCodecs.UUID_TEXT), "Leaders", Map.<String, UUID>of()).forGetter(Town::leaders)
        ).apply(i, Town::new));

        public Town {
            shares = Map.copyOf(shares);
            leaders = Map.copyOf(leaders);
        }

        Town withShare(String job, int n) {
            Map<String, Integer> s = new HashMap<>(shares);
            s.put(job, CrewShares.clamp(n));
            return new Town(s, leaders);
        }

        /** One creature leads one group; a null {@code who} leaves the group without a leader. */
        Town withLeader(String group, UUID who) {
            Map<String, UUID> l = new HashMap<>(leaders);
            if (who != null) l.values().removeIf(who::equals);
            if (who == null) l.remove(group);
            else l.put(group, who);
            return new Town(shares, l);
        }
    }

    public record Book(Map<UUID, Town> towns) {
        static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.map(WorldCodecs.UUID_TEXT, Town.CODEC), "Towns", Map.<UUID, Town>of()).forGetter(Book::towns)
        ).apply(i, Book::new));

        public Book {
            towns = Map.copyOf(towns);
        }

        Book with(UUID town, Town t) {
            Map<UUID, Town> m = new HashMap<>(towns);
            if (t == null) m.remove(town);
            else m.put(town, t);
            return new Book(m);
        }
    }

    public static final class Data extends WorldStore<Book> {
        public static final String NAME = "primordia_town_crews";
        public static final Kind<Book, Data> KIND = WorldStore.kind(NAME, SaveFormats.TOWN_CREWS, Book.CODEC, () -> new Book(Map.of()), Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Book b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** What each crew's leader adds to its skill, as of the tribe's last check: read on every piece of work. */
    private static final ServerScoped<Map<UUID, Map<String, Double>>> bonus = ServerScoped.of(HashMap::new); // memory-only: worked out again at each check

    public static Town of(MinecraftServer server, UUID town) {
        return Data.get(server).get().towns().getOrDefault(town, Town.NEW);
    }

    public static void forget(MinecraftServer server, UUID town) {
        bonus.get().remove(town);
        if (Data.get(server).get().towns().containsKey(town)) Data.get(server).update(b -> b.with(town, null));
    }

    private static boolean town(MinecraftServer server, UUID tribe) {
        return TownSavedData.get(server).get(tribe).isPresent();
    }

    // ---- sharing the hands out --------------------------------------------------------------------------------------

    /** Auto's head counts: by the crews' shares in a town, by need in a tribe. {@code builders} is how many could build. */
    public static Map<String, Integer> targets(MinecraftServer server, Tribe t, AutoCounts.Needs n, RoleAssignment.Unlocks u, TribeWork w, int builders) {
        return town(server, t.id()) ? CrewShares.targets(n, u, w.targets(), w.locked(), of(server, t.id()).shares(), Map.of(dev.primordia.core.sim.Roles.BUILDER, builders))
                : AutoCounts.targets(n, u, w.targets(), w.locked());
    }

    /** The pins the jobs are given out by: the player's, and each crew's leader at its crew's work. */
    public static Map<UUID, String> pins(MinecraftServer server, Tribe t, Map<UUID, String> pins) {
        Map<String, UUID> leaders = leaders(server, t);
        if (leaders.isEmpty()) return pins;
        Map<UUID, String> out = new HashMap<>(pins);
        leaders.forEach((group, who) -> {
            String job = CrewShares.jobOf(group);
            if (!job.isEmpty()) out.put(who, job);
        });
        return out;
    }

    /** Who leads what, without those who left the town. */
    public static Map<String, UUID> leaders(MinecraftServer server, Tribe t) {
        if (!town(server, t.id())) return Map.of();
        Map<String, UUID> out = new HashMap<>(of(server, t.id()).leaders());
        out.values().removeIf(id -> t.find(id).filter(m -> !m.kin()).isEmpty());
        return out;
    }

    /** Works out what each leader adds. {@code skills} has the skills of the members who are here and up. */
    public static void lead(MinecraftServer server, Tribe t, Map<UUID, Map<String, Double>> skills) {
        Map<String, Double> out = new HashMap<>();
        leaders(server, t).forEach((group, who) -> {
            String job = CrewShares.jobOf(group);
            if (!job.isEmpty() && !group.startsWith(CrewShares.SQUAD) && skills.containsKey(who)) out.put(job, CrewShares.leaderBonus(skills.get(who).getOrDefault(job, 1.0)));
        });
        if (out.isEmpty()) bonus.get().remove(t.id());
        else bonus.get().put(t.id(), out);
    }

    /** What its crew's leader adds to a member's skill at {@code job}; 0 without one. */
    public static double bonus(UUID town, String job) {
        return bonus.get().getOrDefault(town, Map.of()).getOrDefault(job, 0.0);
    }

    // ---- what the player sets (TribeRoles has checked who asks) --------------------------------------------------------

    public static void share(MinecraftServer server, UUID town, String job, int n) {
        Data.get(server).update(b -> b.with(town, b.towns().getOrDefault(town, Town.NEW).withShare(job, n)));
    }

    /** Whether this member may lead the crew at {@code job}: a befriended creature of the town whose body can do the work. */
    public static boolean mayLead(MinecraftServer server, Tribe t, String job, UUID who) {
        ServerLevel level = Tribes.levelOf(server, t);
        if (!town(server, t.id()) || level == null || t.find(who).filter(m -> !m.kin()).isEmpty()) return false;
        return level.getEntity(who) instanceof CreatureEntity c && c.isAlive() && !c.isBaby() && TribeRoles.canDo(server, t, c, job);
    }

    /** Sets a crew's leader, or none with a null {@code who}. */
    public static void leader(MinecraftServer server, UUID town, String group, UUID who) {
        Data.get(server).update(b -> b.with(town, b.towns().getOrDefault(town, Town.NEW).withLeader(group, who)));
    }

    // ---- the Jobs page -------------------------------------------------------------------------------------------------

    /** What the town's Jobs page shows beside the Totem's own numbers. */
    public static TownCrewsPayload view(MinecraftServer server, Tribe t) {
        Town set = of(server, t.id());
        Map<String, UUID> leaders = leaders(server, t);
        List<TownCrewsPayload.Crew> crews = new ArrayList<>();
        for (String job : RoleSkills.JOBS)
            crews.add(new TownCrewsPayload.Crew(job, CrewShares.share(set.shares(), job, t.copy().diet()),
                    Optional.ofNullable(leaders.get(CrewShares.group(job))), (int) Math.round(bonus(t.id(), job) * 100)));
        ServerLevel level = Tribes.levelOf(server, t);
        List<TownCrewsPayload.Friend> friends = new ArrayList<>();
        for (TribeMember m : t.members())
            if (!m.kin() && level != null && level.getEntity(m.id()) instanceof CreatureEntity c)
                friends.add(new TownCrewsPayload.Friend(m.id(), c.genome(),
                        RoleSkills.JOBS.stream().filter(j -> TribeRoles.canDo(server, t, c, j)).toList()));
        List<Homes.House> houses = Homes.of(server, t.id());
        List<HouseNames.Name> names = Households.names(server, t.id(), houses);
        List<TownCrewsPayload.Home> homes = new ArrayList<>();
        for (int i = 0; i < houses.size(); i++) {
            Homes.House h = houses.get(i);
            homes.add(new TownCrewsPayload.Home(h.plot(), names.get(i).word(), names.get(i).nth(), h.places(), h.living().stream().map(TribeMember::id).toList(), FamilyViews.home(server, t.id(), h)));
        }
        return new TownCrewsPayload(true, crews, friends, homes, Households.of(server, t.id()).coming().size(), FamilyViews.kinds(server, t));
    }
}
