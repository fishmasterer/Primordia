package dev.primordia.neoforge.contest;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.GuestRules;
import dev.primordia.core.contest.GuestRules.Candidate;
import dev.primordia.core.contest.GuestRules.Guest;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.core.people.Contest;
import dev.primordia.core.species.Species;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.core.wild.PlayerDesigns;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.influence.Influence;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.tribe.JobBodyData;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.Notices;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.Catalogues;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Other players' creatures in a city's championship (docs/championships.md, "Guests"): who comes when a player enters, and what their owners hear of it. */
final class Guests {
    private Guests() {}

    /** Who comes when this player enters. Those who were asked before stay, as after the game stopped in the middle of it, unless one of them is now the one who enters. */
    static List<Guest> of(ServerPlayer p, RivalCity c, Championship open) {
        if (!PrimordiaConfig.get(PrimordiaConfig.CHAMPIONSHIP_GUESTS)) return List.of();
        if (!open.guests().isEmpty() && open.guests().stream().noneMatch(g -> g.owner().equals(p.getUUID()))) return open.guests();
        MinecraftServer server = p.server;
        Map<UUID, Guest> could = new HashMap<>();
        List<Candidate> all = new ArrayList<>();
        species(server).forEach((id, s) -> {
            Town t = RivalCities.townOf(server, id).orElse(null);
            if (t == null) return;
            boolean met = RivalCityData.get(server).existing(c.id(), t.id()).filter(CityStanding::met).isPresent();
            all.add(new Candidate(id, met, t.hall().dim().equals(c.dim()) ? c.distanceTo(t.hall().x(), t.hall().z()) : Double.MAX_VALUE));
            String whose = Roles.name(server, id), called = s.name().isBlank() ? s.body().name() : s.name();
            boolean named = !called.isBlank() && !called.equals(whose); // a creature nobody named goes by its player's name
            could.put(id, new Guest(id, true, id, (named ? Notify.text("contest.guest.name", whose, called) : Notify.text("contest.guest.unnamed", whose)).getString(), t.name(), body(server, id, t, s)));
        });
        List<Guest> out = GuestRules.choose(all, p.getUUID(), open.seed()).stream().map(could::get).toList();
        if (!out.isEmpty()) return out;
        // Nobody to ask: those that others have put on the shared shelf.
        return GuestRules.draw(Catalogues.creatures(server, p.getUUID()).stream().filter(d -> StatCalculator.profile(d.body(), PartDataLoader.INSTANCE).canMove()).toList(), open.seed())
                .stream().map(d -> new Guest(d.owner(), false, d.body().id(), d.name(), d.maker(), d.body())).toList();
    }

    /** The species of everybody who has played here and whose creature has come onto land. */
    private static Map<UUID, Species> species(MinecraftServer server) {
        SpeciesRegistry all = SpeciesRegistry.get(server);
        Map<UUID, Species> out = new HashMap<>();
        for (Species s : all.all()) if (!s.wild() && PlayerDesigns.stageAllows(s.stage())) for (UUID owner : s.owners()) out.put(owner, s); // the newest, for who has had several
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            Forms.get(p).speciesId().flatMap(all::find).filter(s -> PlayerDesigns.stageAllows(s.stage())).ifPresent(s -> out.put(p.getUUID(), s));
        return out;
    }

    /** The Fighter body of somebody who leads a town and has shaped one, else their own. */
    private static Genome body(MinecraftServer server, UUID player, Town t, Species s) {
        if (!t.leader().equals(player)) return s.body();
        JobBodies shaped = JobBodyData.of(server, t.id());
        return shaped.design(JobBodies.Plan.FIGHTER).isEmpty() ? s.body()
                : shaped.body(java.util.Optional.of(JobBodies.Plan.FIGHTER), TribeSavedData.get(server).get(t.id()).map(x -> x.copy().body()).orElse(s.body()));
    }

    /**
     * It is over: the owner of a guest hears of it, now or when they next log in, and their town has what it is worth.
     *
     * @param reached as {@link GuestRules#influence} has it
     * @param siege   whether a siege put an end to it: then nobody came any further, and it is worth nothing
     */
    static void over(MinecraftServer server, RivalCity c, Contest how, Guest g, int reached, boolean siege) {
        if (!g.told() || reached <= 0) return;
        boolean won = !siege && reached > Championship.ROUNDS;
        MutableComponent line = won ? Notify.text("contest.guest.won", c.name(), Trials.name(how)) : Notify.text("contest.guest.reached", c.name(), Trials.name(how), Math.min(reached, Championship.ROUNDS), Championship.ROUNDS);
        int worth = siege ? 0 : GuestRules.influence(reached);
        Town t = worth == 0 ? null : RivalCities.townOf(server, g.owner()).orElse(null);
        int liked = t == null ? 0 : Influence.gain(server, t, c, worth, LoyaltySource.CHAMPIONSHIP, Influence.renown(server, t).total());
        if (siege) line.append(" ").append(Notify.text("contest.guest.siege"));
        if (liked > 0) line.append(" ").append(Notify.text("contest.guest.liked", t.name(), liked));
        ServerPlayer owner = server.getPlayerList().getPlayer(g.owner());
        if (owner != null) Notify.event(owner, "rival", line);
        else Notices.later(server, List.of(g.owner()), line);
    }
}
