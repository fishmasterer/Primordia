package dev.primordia.neoforge.civ.field;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.neoforge.civ.hero.Captains;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.team.Teams;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Friends of the same town who ride into a player's battle before the horn (docs/battlefields.md, "Friends"), each with the party they have with
 * them, or alone. Nobody is brought there unasked, and nobody of another town may come. {@link Fields} draws both sides up anew when one arrives.
 */
public final class RideIn {
    private RideIn() {}

    /** Blocks from where the armies met within which a friend hears of it and may come. */
    static final double NEAR = 96;
    /** Ticks that are left before the horn, at the least, when a friend arrives: time to be placed and give an order. */
    static final int READY = 200;
    private static final String RIDE = "ride" + CityTalkPayload.CLOSES;

    /** Whether somebody could ride into a battle met here by a player: of that player's town, near, and free to. */
    private static boolean may(ServerPlayer p, UUID host, Vec3 at) {
        if (p.getUUID().equals(host) || p.level().dimension() != Level.OVERWORLD || !p.isAlive() || p.isSpectator() || Stages.isSpawnling(p)) return false;
        if (Math.hypot(p.getX() - at.x, p.getZ() - at.z) > NEAR || Fields.phase(p).isPresent() || Meetings.busy(p.getUUID())) return false;
        return friends(p, host);
    }

    /** Whether two players are of one town. */
    static boolean friends(ServerPlayer p, UUID other) {
        UUID town = RivalCities.townOf(p.server, p.getUUID()).map(Town::id).orElse(null);
        return town != null && !p.getUUID().equals(other) && RivalCities.townOf(p.server, other).filter(t -> t.id().equals(town)).isPresent();
    }

    /** Whether a player may help another in a fight on the spot: of one town, or of one team where the other has no town. */
    static boolean helps(ServerPlayer p, UUID other) {
        return friends(p, other) || RivalCities.townOf(p.server, other).isEmpty() && Teams.allied(p.server, p.getUUID(), other);
    }

    /** Everyone who could ride into a battle a player began here. */
    static List<ServerPlayer> near(ServerPlayer host) {
        if (host.level().dimension() != Level.OVERWORLD) return List.of();
        return host.server.getPlayerList().getPlayers().stream().filter(p -> may(p, host.getUUID(), host.position())).toList();
    }

    /** How many troops these have with them who can fight. */
    static int troops(List<ServerPlayer> friends) {
        int n = 0;
        for (ServerPlayer p : friends) {
            Party own = Meetings.ready(p).orElse(null);
            if (own != null) n += Armies.number(p.server, own) + Captains.joins(p, Armies.number(p.server, own)).stream().mapToInt(c -> Armies.number(p.server, c)).sum();
        }
        return n;
    }

    /** What friends near would add to a player's army, for a foe who weighs whether to attack it. */
    static double strength(ServerPlayer host) {
        return near(host).stream().mapToDouble(p -> Meetings.ready(p).map(own -> Meetings.ours(p, own)).orElse(0.0)).sum();
    }

    /** Whether a talk offers to fight without them: friends are near, and the armies would go to a battlefield. */
    static boolean offered(ServerPlayer host, int here, int there) {
        return MeetingRules.battlefield(here, there) && !near(host).isEmpty();
    }

    /** What a talk says of friends near. */
    static Component note(ServerPlayer host) {
        List<ServerPlayer> near = near(host);
        return Notify.text(near.size() == 1 ? "civ.ride.near_one" : "civ.ride.near", near.size(), troops(near));
    }

    /** The button to fight without them. */
    static CityTalkPayload.Action own(String id) {
        return new CityTalkPayload.Action(id, Notify.text("civ.ride.act.own").getString(), Notify.text("civ.ride.act.own.hint").getString(), true);
    }

    /** Takes a player to a battlefield, with their friends near told of it unless they fight on their own. False if it has to be fought where they stand, and they are told why. */
    static boolean field(ServerPlayer p, FieldForce own, FieldForce foes, boolean alone, Component who) {
        if (!MeetingRules.battlefield(own.count(), foes.count())) return false;
        Fields.Answer a = Fields.fight(p, null, own, foes, !alone);
        if (a == Fields.Answer.COMING) {
            Notify.bar(p, Notify.Tone.HINT, a.key());
            if (!alone) invite(p, who);
            return true;
        }
        if (a == Fields.Answer.NO_ROOM || a == Fields.Answer.STARTED) Notify.chat(p, Notify.Tone.NOTE, "civ.meeting.on_the_spot." + (a == Fields.Answer.NO_ROOM ? "no_room" : "taken"));
        return false;
    }

    /** Tells every friend near that they may come. */
    static void invite(ServerPlayer host, Component foes) {
        for (ServerPlayer p : near(host)) {
            Notify.news(p, Notify.Tone.NEWS, "civ.ride.invite", host.getGameProfile().getName(), foes);
            p.sendSystemMessage(Notify.text("civ.ride.click").withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/town ride"))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Notify.text("civ.ride.click.hover")))));
        }
    }

    /** A friend asks to ride into the nearest battle that is open to them. */
    public static boolean ride(ServerPlayer p) {
        UUID host = Fields.hosts().stream().filter(h -> may(p, h, Fields.open(h).orElseThrow()) && !Fields.been(h, p.getUUID()))
                .min(Comparator.comparingDouble(h -> Fields.open(h).orElseThrow().distanceToSqr(p.position()))).orElse(null);
        if (host == null || !Fields.ride(p, host)) {
            Notify.bar(p, Notify.Tone.NOTE, Fields.hosts().stream().anyMatch(h -> friends(p, h)) ? "civ.ride.cannot" : "civ.ride.none");
            return false;
        }
        Notify.bar(p, Notify.Tone.HINT, Fields.Answer.COMING.key());
        ServerPlayer leader = p.server.getPlayerList().getPlayer(host);
        if (leader != null) Notify.news(leader, Notify.Tone.NEWS, "civ.ride.comes", p.getGameProfile().getName(), troops(List.of(p)));
        return true;
    }

    /** A friend uses the banner bearer of a player whose battle is open: the way in without a chat line. False if they can't ride into it. */
    public static boolean talk(ServerPlayer p, Party party, CreatureEntity bearer) {
        ServerPlayer host = Armies.player(p.server, party);
        UUID id = host != null ? host.getUUID() : party.leader().kind() == Party.Leader.Kind.PLAYER ? party.leader().id() : null;
        Vec3 at = id == null ? null : Fields.open(id).orElse(null);
        if (at == null || !may(p, id, at) || Fields.been(id, p.getUUID())) return false;
        List<Component> notes = new ArrayList<>();
        int with = troops(List.of(p));
        notes.add(with == 0 ? Notify.text("civ.ride.alone") : Notify.text("civ.ride.with", with));
        Net.send(p, new CityTalkPayload(bearer.getId(), "", Notify.text("civ.ride.title"), Notify.text("civ.ride.said"), notes,
                List.of(new CityTalkPayload.Action(RIDE, Notify.text("civ.ride.act.ride").getString(), Notify.text("civ.ride.act.ride.hint").getString(), true))));
        return true;
    }

    /** The button of {@link #talk}. False when it is another talk's. */
    public static boolean act(ServerPlayer p, String action) {
        if (!action.equals(RIDE)) return false;
        ride(p);
        return true;
    }
}
