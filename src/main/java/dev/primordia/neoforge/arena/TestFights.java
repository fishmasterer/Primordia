package dev.primordia.neoforge.arena;

import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.dwell.Dwelling;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.ApexDesigns.Lair;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.SpaceTests;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Test menu's fights with an apex in its own arena (docs/test-tools.md): alone, with companions, and with other players who are asked
 * and say yes. No lair is needed. Nobody gains or loses anything by one: everybody goes home as they came ({@link TestKept}), and
 * it counts for nothing ({@link Arena#test}). An operator starts one; whoever is asked needs no rights to join.
 */
public final class TestFights {
    private TestFights() {}

    /** How long those who are asked have to answer, in ticks. Then it starts with those who said yes. */
    private static final int WAIT = 60 * 20;
    /** The command of those who are asked. It is nobody's right in particular, so it isn't under {@code /primordia}. */
    private static final String ANSWER = "apexfight";

    /** Who goes along the next time this player starts one. */
    private static final class Choice {
        boolean pack = true;
        final Set<UUID> guests = new LinkedHashSet<>();
    }

    /** A fight whose guests have been asked. */
    private static final class Call {
        final Lair land;
        final int until;
        /** What each said: null while they haven't. */
        final Map<UUID, Boolean> said = new LinkedHashMap<>();

        Call(Lair land, int until) {
            this.land = land;
            this.until = until;
        }
    }

    private static final ServerScoped<Map<UUID, Choice>> CHOICES = ServerScoped.perPlayer(HashMap::new); // memory-only: buttons of a menu
    private static final ServerScoped<Map<UUID, Call>> CALLS = ServerScoped.perPlayer(LinkedHashMap::new); // memory-only: a minute long

    static void register() {
        WorldClock.every(20, TestFights::tick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) loggedIn(p); });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> e.getDispatcher().register(Commands.literal(ANSWER)
                .then(Commands.literal("join").executes(c -> answer(c.getSource().getPlayerOrException(), true) ? 1 : 0))
                .then(Commands.literal("no").executes(c -> answer(c.getSource().getPlayerOrException(), false) ? 1 : 0))));
    }

    /** The game stopped in the middle of their test without a word: FieldTrip brings them back, and here are their things. */
    public static void loggedIn(ServerPlayer p) {
        TestKept kept = TestKept.saved(p);
        if (kept == null) return;
        p.removeAllEffects();
        kept.giveBack(p);
    }

    // ---- who comes ----------------------------------------------------------------------------------------------

    private static Choice choice(ServerPlayer p) { return CHOICES.get().computeIfAbsent(p.getUUID(), k -> new Choice()); }

    public static boolean pack(ServerPlayer p) { return choice(p).pack; }

    public static boolean asks(ServerPlayer p, ServerPlayer guest) { return choice(p).guests.contains(guest.getUUID()); }

    public static boolean waiting(ServerPlayer p) { return CALLS.get().containsKey(p.getUUID()); }

    public static String togglePack(ServerPlayer p) {
        Choice c = choice(p);
        c.pack = !c.pack;
        return c.pack ? "Companions come along to test fights" : "No companions come along to test fights";
    }

    public static String toggleGuest(ServerPlayer p, String name) {
        ServerPlayer guest = p.server.getPlayerList().getPlayerByName(name);
        if (guest == null || guest == p) return SpaceTests.NO + "nobody else here is called " + name;
        Set<UUID> guests = choice(p).guests;
        if (guests.remove(guest.getUUID())) return name + " won't be asked along";
        guests.removeIf(id -> p.server.getPlayerList().getPlayer(id) == null);
        if (guests.size() >= ArenaPlan.PLAYERS - 1) return SpaceTests.NO + "an arena holds " + ArenaPlan.PLAYERS + " players";
        guests.add(guest.getUUID());
        return name + " will be asked along when you pick an apex";
    }

    /** Why somebody can't go now: a key under {@code progress.arena.test.stop}, or "". */
    private static String stop(ServerPlayer p) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return "stage";
        if (Arenas.phase(p).isPresent() || dev.primordia.neoforge.civ.field.Fields.phase(p).isPresent()) return "busy";
        if (!p.isAlive() || p.isSpectator() || Forms.isDowned(p)) return "down";
        return p.level().dimension() == Level.OVERWORLD ? "" : "away";
    }

    private static Component why(String stop) { return Notify.text("progress.arena.test.stop." + stop); }

    // ---- starting -----------------------------------------------------------------------------------------------

    /** Starts the fight with the apex of a land, or asks the guests first. */
    public static String start(ServerPlayer p, String where) {
        Lair land = Lair.byName(where.toUpperCase(Locale.ROOT));
        if (land == null) return SpaceTests.NO + "no apex with an arena lives there";
        SpaceTests.goHome(p);
        String no = stop(p);
        if (!no.isEmpty()) return SpaceTests.NO + why(no).getString();
        cancel(p);
        List<ServerPlayer> guests = choice(p).guests.stream().map(p.server.getPlayerList()::getPlayer).filter(g -> g != null && g != p).toList();
        if (guests.isEmpty()) return begin(p, land, List.of());
        Call call = new Call(land, p.server.getTickCount() + WAIT);
        CALLS.get().put(p.getUUID(), call);
        String apex = name(p, land);
        for (ServerPlayer g : guests) {
            call.said.put(g.getUUID(), null);
            Notify.event(g, "creature", "progress.arena.test.asked", p.getGameProfile().getName(), apex);
            g.sendSystemMessage(Notify.text("progress.arena.test.invite", p.getGameProfile().getName(), apex).append(" ")
                    .append(link("join", "/" + ANSWER + " join", ChatFormatting.AQUA)).append(" ").append(link("no", "/" + ANSWER + " no", ChatFormatting.GRAY)));
        }
        p.sendSystemMessage(Component.literal("Asked " + String.join(", ", guests.stream().map(g -> g.getGameProfile().getName()).toList()) + ". It starts when they have all answered, or in a minute. ")
                .append(link("now", "/primordia test apex now", ChatFormatting.AQUA)).append(" ").append(link("off", "/primordia test apex off", ChatFormatting.GRAY)));
        return "";
    }

    private static Component link(String key, String command, ChatFormatting colour) {
        return Notify.text("progress.arena.test." + key).withStyle(s -> s.withColor(colour).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Notify.text("progress.arena.test.free"))));
    }

    /** What the apex of a land is called. */
    public static String name(ServerPlayer p, Lair land) { return ApexDesigns.load(p.serverLevel(), land.design).name(); }

    /** Doesn't wait for the rest to answer. */
    public static String now(ServerPlayer p) {
        Call call = CALLS.get().remove(p.getUUID());
        if (call == null) return SpaceTests.NO + "nobody is being asked along";
        List<ServerPlayer> coming = new ArrayList<>();
        call.said.forEach((id, yes) -> {
            ServerPlayer g = p.server.getPlayerList().getPlayer(id);
            if (g == null) return;
            if (!Boolean.TRUE.equals(yes)) {
                if (yes == null) Notify.bar(g, Notify.Tone.NOTE, "progress.arena.test.went", p.getGameProfile().getName());
                return;
            }
            String no = stop(g);
            if (no.isEmpty()) coming.add(g);
            else g.displayClientMessage(why(no), true);
        });
        String no = stop(p);
        if (no.isEmpty()) return begin(p, call.land, coming);
        for (ServerPlayer g : coming) Notify.bar(g, Notify.Tone.NOTE, "progress.arena.test.called_off", p.getGameProfile().getName());
        return SpaceTests.NO + why(no).getString();
    }

    /** Calls it off, and tells those who were asked. False if nobody was. */
    public static boolean cancel(ServerPlayer p) {
        Call call = CALLS.get().remove(p.getUUID());
        if (call == null) return false;
        call.said.forEach((id, yes) -> {
            if (!Boolean.FALSE.equals(yes)) Notify.bar(p.server.getPlayerList().getPlayer(id), Notify.Tone.NOTE, "progress.arena.test.called_off", p.getGameProfile().getName());
        });
        return true;
    }

    /** Takes a player out of the test fight they are in. */
    public static void leave(ServerPlayer p) {
        cancel(p);
        Arena a = Arenas.of(p);
        if (a != null && a.test) Arenas.leave(p);
    }

    private static String begin(ServerPlayer p, Lair land, List<ServerPlayer> guests) {
        boolean pack = pack(p);
        List<ServerPlayer> all = new ArrayList<>(List.of(p));
        all.addAll(guests);
        Dwelling in = land == Lair.REEF ? Dwelling.WATER : Dwelling.LAND;
        Map<ServerPlayer, List<UUID>> coming = new LinkedHashMap<>();
        for (ServerPlayer q : all) coming.put(q, !pack ? List.of() : ArenaPacks.near(q).stream().filter(c -> c.elements().canStay(in)).limit(ArenaRules.pack(all.size())).map(Entity::getUUID).toList());
        Arenas.Answer how = Arenas.beginTest(coming, new Challenges.Challenge(land, UUID.randomUUID(), p.blockPosition(), ApexDesigns.load(p.serverLevel(), land.design), List.of(), Set.of(), false), pack);
        if (how != Arenas.Answer.COMING) {
            for (ServerPlayer g : guests) Notify.bar(g, Notify.Tone.NOTE, how.key());
            return SpaceTests.NO + Notify.text(how.key()).getString();
        }
        for (ServerPlayer q : all) Notify.bar(q, Notify.Tone.HINT, how.key());
        return p.level().getDifficulty() == Difficulty.PEACEFUL ? "The world is on Peaceful: the apex may not fight" : "";
    }

    // ---- those who are asked -----------------------------------------------------------------------------------

    private static boolean answer(ServerPlayer p, boolean yes) {
        UUID host = null;
        for (var e : CALLS.get().entrySet()) if (e.getValue().said.containsKey(p.getUUID()) && !Boolean.FALSE.equals(e.getValue().said.get(p.getUUID()))) host = e.getKey(); // the newest
        ServerPlayer by = host == null ? null : p.server.getPlayerList().getPlayer(host);
        if (by == null) {
            Notify.bar(p, Notify.Tone.NOTE, "progress.arena.test.none");
            return false;
        }
        String no = yes ? stop(p) : "";
        if (!no.isEmpty()) { // they can still put that right, and ask again
            p.displayClientMessage(why(no), true);
            return false;
        }
        Call call = CALLS.get().get(host);
        call.said.put(p.getUUID(), yes);
        Notify.bar(by, Notify.Tone.NEWS, yes ? "progress.arena.test.comes" : "progress.arena.test.stays", p.getGameProfile().getName());
        if (call.said.containsValue(null)) {
            if (yes) Notify.bar(p, Notify.Tone.HINT, "progress.arena.test.wait");
        } else tell(by, now(by));
        return true;
    }

    private static void tick(MinecraftServer server) {
        for (UUID id : List.copyOf(CALLS.get().keySet())) {
            Call call = CALLS.get().get(id);
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) CALLS.get().remove(id);
            else {
                call.said.keySet().removeIf(g -> server.getPlayerList().getPlayer(g) == null);
                if (server.getTickCount() >= call.until || !call.said.containsValue(null)) tell(p, now(p));
            }
        }
    }

    private static void tell(ServerPlayer p, String said) {
        if (!said.isEmpty()) p.sendSystemMessage(Component.literal(said));
    }

    // ---- in the arena -------------------------------------------------------------------------------------------

    /** Whether something is in the arena of a test now. */
    public static boolean in(@Nullable Entity e) {
        if (e == null || e.level().isClientSide || !ArenaLevel.is(e.level())) return false;
        Arena a = Arenas.at(e.level(), e.blockPosition());
        return a != null && a.test;
    }

    /** Whether two are in the same test: there they are on one side, whatever teams they are in. */
    public static boolean together(Entity a, Entity b) {
        return a.level() == b.level() && in(a) && in(b) && Arenas.at(a.level(), a.blockPosition()) == Arenas.at(b.level(), b.blockPosition());
    }
}
