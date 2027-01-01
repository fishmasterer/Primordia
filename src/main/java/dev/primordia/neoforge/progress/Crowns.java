package dev.primordia.neoforge.progress;

import dev.primordia.core.social.Reputation;
import dev.primordia.core.companion.Abilities;
import dev.primordia.core.crown.Crown;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.core.dwell.Elements;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.rival.WorldKing;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.dwell.PlayerElements;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.network.CrestPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.SyncCrownPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** King of creatures, on the server (docs/crowns.md): each player's tally of the twelve lands, and the maps their Nest gives. */
public final class Crowns {
    private Crowns() {}

    /** How near a Nest of yours you ask it for a map. */
    private static final double AT_NEST = 16;
    /** Between two maps, for each takes a long look over the land. */
    private static final int MAP_EVERY = 100;
    private static final String MAP = "crown_map";
    /** What the Nest teaches somebody who has nothing that lets them stay under water. */
    public static final String GILLS = "primordia:gill_slits";

    /** Whether this player may still win it: a Creature with no Totem of their own. A friend's tribe closes nothing. */
    public static boolean open(ServerPlayer p) { return Stage.CREATURE.equals(Stages.current(p)); }

    /** Whether a step into the Tribe stage would close a crown this player has begun and not won. */
    public static boolean atStake(ServerPlayer p) {
        var g = Evolution.get(p).goals();
        return open(p) && g.apexDealt() && g.hunts().crown().isEmpty();
    }

    /** The team's tribe that waits while they go for the crown ({@link dev.primordia.neoforge.stage.TeamStages}). */
    private static Optional<Tribe> waiting(ServerPlayer p) {
        return atStake(p) && Stages.readyToEnter(p) ? Tribes.teamTribe(p) : Optional.empty();
    }

    /** Asked for on the page, which has warned them: they go on with their team's tribe, and the crown is closed. */
    public static void join(ServerPlayer p) {
        if (waiting(p).isPresent() && Stages.enter(p, Stage.TRIBE)) send(p);
    }

    /** What this player has dealt with, with the land a save from before the lands were kept only tells by its map. */
    public static Hunts hunts(ServerPlayer p) {
        EvolutionData d = Evolution.get(p);
        var g = d.goals();
        if (!g.apexDealt() || !g.hasLair() || !g.hunts().dealt().isEmpty()) return g.hunts();
        var level = p.server.overworld();
        ApexDesigns.Lair old = ApexDesigns.Lair.of(level.getBiome(new BlockPos(g.lairX(), level.getSeaLevel(), g.lairZ())));
        if (old == null) return g.hunts();
        Hunts known = g.hunts().withDealt(old.name());
        Evolution.set(p, d.withGoals(g.withHunts(known)));
        return known;
    }

    /** After an apex is dealt with: the twelfth makes a king, if they are still a Creature. */
    static void check(ServerPlayer p) {
        Hunts h = hunts(p);
        if (!h.crown().isEmpty() || !open(p) || !Crown.complete(h.dealt())) return;
        var kind = Crown.route(h.befriended().size(), h.defeated().size());
        EvolutionData d = Evolution.get(p);
        Evolution.set(p, d.withGoals(d.goals().withHunts(h.withCrown(kind.name()))));
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.MILESTONE.get(), SoundSource.PLAYERS, 1.0f, 0.8f);
        Notify.event(p, "creature", "progress.crown.king");
        if (enroll(p)) for (ServerPlayer other : p.server.getPlayerList().getPlayers())
            if (other != p) Notify.news(other, Notify.Tone.NEWS, "progress.crown.other", p.getGameProfile().getName());
        named(p);
    }

    /** Puts a king on the world's roll. Somebody crowned before there was one is added when they are next seen. */
    private static boolean enroll(ServerPlayer p) {
        String kind = Evolution.get(p).goals().hunts().crown();
        return !kind.isEmpty() && KingsData.get(p.server).add(p.getUUID(), new Crown.King(p.getGameProfile().getName(), kind, WorldClock.day(p.server)));
    }

    /** The Test menu's: this crown whatever they have done, or none with {@code NONE}. Only they are told. */
    public static void testCrown(ServerPlayer p, dev.primordia.core.progress.StageGoals.Style kind) {
        boolean none = kind == dev.primordia.core.progress.StageGoals.Style.NONE;
        EvolutionData d = Evolution.get(p);
        Evolution.set(p, d.withGoals(d.goals().withHunts(d.goals().hunts().withCrown(none ? "" : kind.name()))));
        KingsData.get(p.server).remove(p.getUUID()); // and on again with the crown they have now
        enroll(p);
        named(p);
        send(p);
    }

    // ---- the title -----------------------------------------------------------------------------------------------

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.NameFormat e) -> {
            if (e.getEntity() instanceof ServerPlayer p && titled(p)) e.setDisplayname(Component.translatable(WorldKing.is(p) ? "primordia.name.world" : "primordia.name.king", e.getDisplayname()));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.TabListNameFormat e) -> {
            if (e.getEntity() instanceof ServerPlayer p && titled(p))
                e.setDisplayName(Component.translatable(WorldKing.is(p) ? "primordia.name.world" : "primordia.name.king.long", e.getDisplayName() != null ? e.getDisplayName() : p.getName()));
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            enroll(p);
            if (titled(p)) named(p);
            send(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && titled(p)) showCrest(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && titled(p)) showCrest(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getTarget() instanceof ServerPlayer of && e.getEntity() instanceof ServerPlayer to && titled(of)) Net.send(to, crestOf(of));
        });
    }

    /** A king's right: no wild creature of the home world attacks them first, unless its species is Hostile to them. An apex still does. */
    public static boolean spares(CreatureEntity c, ServerPlayer p) {
        var dim = c.level().dimension();
        return isKing(p) && !c.isApex() && (dim == Level.OVERWORLD || dim == Level.NETHER || dim == Level.END) && c.bandFor(p) != Reputation.Band.HOSTILE;
    }

    /** Whether they won the crown, in whatever stage they are now. */
    public static boolean isKing(ServerPlayer p) { return !Evolution.get(p).goals().hunts().crown().isEmpty(); }

    /** Whether their name says that they are a king, of creatures or of the world. */
    private static boolean titled(ServerPlayer p) { return isKing(p) || WorldKing.is(p); }

    /** Their name and what they wear, as they are now: also once they are King of the world no longer. */
    public static void named(ServerPlayer p) {
        p.refreshDisplayName();
        p.refreshTabListName();
        showCrest(p);
    }

    private static CrestPayload crestOf(ServerPlayer p) {
        Hunts h = Evolution.get(p).goals().hunts();
        return new CrestPayload(p.getId(), h.crown(), !h.bare(), WorldKing.is(p), WorldKing.crowned(p));
    }

    /** Tells a king and everyone who sees them of their crest. */
    private static void showCrest(ServerPlayer p) {
        Net.send(p, crestOf(p));
        Net.watching(p, crestOf(p));
    }

    /** They beat this land's apex with neither armour nor weapon, now or an earlier time. */
    public static void clawed(ServerPlayer p, String land) {
        EvolutionData d = Evolution.get(p);
        Hunts h = d.goals().hunts();
        if (h.clawed().contains(land)) return;
        Evolution.set(p, d.withGoals(d.goals().withHunts(h.withClawed(land))));
        Notify.event(p, "creature", "progress.crown.clawed");
        send(p);
    }

    /** Asked for on the page: the crest goes on, or comes off. */
    public static void crest(ServerPlayer p) {
        if (!isKing(p)) return;
        EvolutionData d = Evolution.get(p);
        Hunts h = d.goals().hunts();
        Evolution.set(p, d.withGoals(d.goals().withHunts(h.withBare(!h.bare()))));
        showCrest(p);
        send(p);
    }

    // ---- the Journal's page --------------------------------------------------------------------------------------

    /** Empty until the first apex is dealt with. */
    public static Crown.Page page(ServerPlayer p) {
        if (!Evolution.get(p).goals().apexDealt()) return Crown.Page.NONE;
        Hunts h = hunts(p);
        Elements.Body body = PlayerElements.body(p);
        List<Crown.Row> rows = new ArrayList<>();
        for (Crown.Land l : Crown.Land.values())
            rows.add(new Crown.Row(l, Crown.state(l, h.befriended(), h.defeated(), h.dealt()), ApexDesigns.Lair.valueOf(l.name()).open(body), h.on() && h.land().equals(l.name()), h.clawed().contains(l.name())));
        boolean offered = open(p) && !knowsWater(p) && !h.dealt().contains(Crown.Land.REEF.name());
        return new Crown.Page(rows, open(p), h.crown(), atNest(p), offered ? GILLS : "", Crown.OFFER_DNA,
                waiting(p).map(Tribe::name).orElse(""), KingsData.get(p.server).roll(), !h.bare());
    }

    /** Whether this body, or a part they know, lets them stay under water. */
    private static boolean knowsWater(ServerPlayer p) {
        return PlayerElements.body(p).canStay(Dwelling.WATER) || Evolution.get(p).unlockedParts().stream().map(PartDataLoader.INSTANCE::get)
                .anyMatch(d -> d.isPresent() && (d.get().abilities().contains(Abilities.GILLS) || d.get().abilities().contains(Abilities.SEALED)));
    }

    private static boolean atNest(ServerPlayer p) {
        return NestLedger.nearest(p).filter(at -> at.dimension().equals(p.level().dimension()) && at.pos().closerToCenterThan(p.position(), AT_NEST)).isPresent();
    }

    public static void send(ServerPlayer p) {
        Net.send(p, new SyncCrownPayload(page(p)));
        dev.primordia.neoforge.apexmove.ApexPowers.send(p); // which grow with the same list
    }

    // ---- what the Nest gives -------------------------------------------------------------------------------------

    /** Asked for on the page: the map to this land's lair. */
    public static void askMap(ServerPlayer p, Crown.Land land) {
        if (!asks(p)) return;
        if (hunts(p).dealt().contains(land.name())) return;
        if (p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            Notify.bar(p, Notify.Tone.NOTE, "progress.crown.overworld");
            return;
        }
        if (!WorldClock.tryCooldown(p.server, MAP, p.getUUID(), MAP_EVERY)) return;
        ApexDesigns.Lair lair = ApexDesigns.Lair.valueOf(land.name());
        if (Goals.mapTo(p, List.of(lair), "progress.crown.map")) send(p);
        else Notify.bar(p, Notify.Tone.NOTE, "progress.crown.far", lair.where);
    }

    /** Asked for on the page: the part that lets a body stay under water, for DNA. */
    public static void askPart(ServerPlayer p) {
        if (!asks(p) || knowsWater(p)) return;
        var left = Evolution.get(p).spend(Crown.OFFER_DNA);
        if (left.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "progress.crown.dna", Crown.OFFER_DNA);
            return;
        }
        Evolution.set(p, left.get());
        Progression.unlockPart(p, GILLS);
        send(p);
    }

    private static boolean asks(ServerPlayer p) {
        if (!open(p) || !Evolution.get(p).goals().apexDealt()) return false;
        if (atNest(p)) return true;
        Notify.bar(p, Notify.Tone.NOTE, "progress.crown.at_nest");
        return false;
    }

    /** Cleared between game tests. */
    static void reset() { WorldClock.cooldowns().clearKind(MAP); }
}
