package dev.primordia.neoforge.voyage;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpirePolitics;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.talk.Calls;
import dev.primordia.core.voyage.talk.LineSet;
import dev.primordia.core.voyage.talk.Mood;
import dev.primordia.core.voyage.talk.Say;
import dev.primordia.core.voyage.talk.TalkLines;
import dev.primordia.core.voyage.talk.TalkRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Talking with an empire: what its speaker says and how it feels ({@link TalkRules}, {@link TalkLines}), what it
 * remembers of a town, what it answers when asked about itself, and the calls it makes to pilots ({@link Calls}).
 * What can be done at a hail is still in {@link Empires#act} and {@link EmpireHails}; this adds the conversation
 * round it, and nothing is said here that those rules did not do.
 */
public final class Talks {
    private Talks() {}

    /** The place of a call answered from anywhere: this and the empire's id. Nothing that needs a post or an orbit can be done there. */
    public static final String CALL = "~";

    private static final Codec<LineSet> SET = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("say").forGetter(LineSet::say),
            Codec.STRING.listOf().optionalFieldOf("temperament", List.of()).forGetter(s -> List.copyOf(s.temperaments())),
            Codec.STRING.listOf().optionalFieldOf("mood", List.of()).forGetter(s -> List.copyOf(s.moods())),
            Codec.STRING.listOf().optionalFieldOf("stance", List.of()).forGetter(s -> List.copyOf(s.stances())),
            Codec.STRING.optionalFieldOf("regard", "").forGetter(LineSet::regard),
            Codec.STRING.listOf().fieldOf("lines").forGetter(LineSet::lines)
    ).apply(i, (say, t, m, s, regard, lines) -> new LineSet(say, Set.copyOf(t), Set.copyOf(m), Set.copyOf(s), regard, lines)));
    static final Codec<LineSet.Book> BOOK = RecordCodecBuilder.create(i -> i.group(SET.listOf().fieldOf("sets").forGetter(LineSet.Book::sets)).apply(i, LineSet.Book::new));

    /** What the speaker says next to each player, set by an act and read when the screen is next sent. */
    private record Reply(String empire, Say say, int delta, boolean noEffect) {
        Reply(String empire, Say say, int delta) {
            this(empire, say, delta, false);
        }
    }

    private static final ServerScoped<Map<UUID, Reply>> pending = ServerScoped.perPlayer(HashMap::new); // memory-only: lives for one act
    private static final ServerScoped<Map<UUID, CompoundTag>> told = ServerScoped.perPlayer(HashMap::new); // memory-only: the answer on show
    private static final ServerScoped<Map<UUID, Boolean>> yes = ServerScoped.perPlayer(HashMap::new); // memory-only: lives for one act
    private static final ServerScoped<Map<String, String>> last = ServerScoped.of(HashMap::new); // memory-only: the last line said to each player by each empire
    private static final ServerScoped<Map<UUID, Integer>> sent = ServerScoped.perPlayer(HashMap::new); // memory-only: the calls each client was last told of

    static void register() {
        LineSet.REGISTRY.validator((id, book, all, problem) -> book.sets().forEach(s -> s.problems(problem)));
        ContentPipeline.register(ContentType.of("empire_lines", BOOK, LineSet.REGISTRY));
    }

    static boolean remote(String place) {
        return place.startsWith(CALL);
    }

    // ---- mood and words ---------------------------------------------------------------------------------------

    /** Whether a town is the stronger of the two, as a demand measures it. */
    static boolean stronger(MinecraftServer server, UUID town, String empireId, Empire e) {
        int allies = (int) Relations.ledger(server).relationsOf(Side.town(town)).entrySet().stream()
                .filter(x -> x.getKey().is(Empire.SIDE) && x.getValue().stance() == Stance.ALLIED).count();
        int theirs = EmpireLand.of(EmpireRealms.land(server), empireId).size();
        int ours = (int) EmpireRealms.townStars(server).values().stream().filter(town::equals).count();
        return EmpireRules.givesIn(e, theirs, ours, allies, EmpireRealms.Data.get(server).wins.getOrDefault(town.toString(), 0));
    }

    static Mood mood(MinecraftServer server, UUID town, String empireId, Empire e, int delta) {
        Relation r = Empires.relation(server, town, empireId);
        return TalkRules.mood(e, r.stance(), r.meter(), delta, stronger(server, town, empireId, e));
    }

    /** One line for an occasion, in this empire's voice and mood, with the names filled in. {spice} is left for the client, which has its name. */
    static String line(ServerPlayer p, UUID town, String empireId, Empire e, Say say, int delta, String star, String other) {
        MinecraftServer server = p.server;
        Relation r = Empires.relation(server, town, empireId);
        TalkLines.Who who = new TalkLines.Who(e.trait(), mood(server, town, empireId, e, delta), r.stance().name().toLowerCase(Locale.ROOT),
                TalkRules.regard(e, Deeds.philosophy(p).orElse(null)));
        Map<String, String> names = new HashMap<>();
        names.put("empire", e.name());
        names.put("town", TownSavedData.get(server).get(town).map(Town::name).orElse(""));
        names.put("player", p.getGameProfile().getName());
        names.put("spice", e.craved().isPresent() ? "{spice}" : "");
        names.put("star", star);
        names.put("other", other);
        String key = p.getUUID() + "|" + empireId;
        String said = TalkLines.pick(TalkLines.all(), say, who, p.getRandom().nextInt(1 << 20), last.get().getOrDefault(key, ""), names).orElse("");
        last.get().put(key, said);
        return said;
    }

    /** An act was done (or refused) at a hail: the speaker answers it when the screen is next sent. */
    static void replied(ServerPlayer p, String empireId, Empire e, String act, String arg, boolean done, int delta) {
        String answered = said.get().remove(p.getUUID());
        if (answered != null) {
            act = answered;
            done = true; // a deal they turned down was still answered
        }
        boolean flag = Boolean.TRUE.equals(yes.get().remove(p.getUUID()));
        Town town = Voyage.town(p).orElse(null);
        boolean none = town != null && Standing.noEffect(town.id(), empireId);
        pending.get().put(p.getUUID(), new Reply(empireId, TalkRules.reply(act, done, delta, act.equals("gift") && arg.equals(e.craves()), flag, none), delta, none));
    }

    /** The act a deal's answer is spoken for (ally_no, star_refused, peace_honoured...), in place of the act asked. */
    static void said(ServerPlayer p, String act) {
        said.get().put(p.getUUID(), act);
    }

    private static final ServerScoped<Map<UUID, String>> said = ServerScoped.perPlayer(HashMap::new); // memory-only: lives for one act

    /** For a demand, whether they gave in; for a ship, whether one was lent. Read by {@link #replied}. */
    static void flag(ServerPlayer p, boolean flag) {
        yes.get().put(p.getUUID(), flag);
    }

    private static void say(ServerPlayer p, String empireId, Say say, int delta) {
        pending.get().put(p.getUUID(), new Reply(empireId, TalkRules.honest(say, delta), delta));
    }

    // ---- calls ------------------------------------------------------------------------------------------------

    static List<Calls.Call> waiting(MinecraftServer server, UUID player) {
        return EmpireRealms.Data.get(server).calls.computeIfAbsent(player.toString(), k -> new ArrayList<>());
    }

    /** An empire calls a pilot: it waits on their HUD until they answer or it lapses. */
    static void call(ServerPlayer p, String empireId, Calls.Kind kind, String arg, int delta) {
        if (Empires.get(empireId).isEmpty()) return;
        if (Calls.add(waiting(p.server, p.getUUID()), new Calls.Call(empireId, kind, WorldClock.day(p.server), arg, delta))) EmpireRealms.Data.get(p.server).setDirty();
    }

    /** An empire calls every pilot of a town who is on. Nobody is called while away. */
    static void callTown(MinecraftServer server, UUID town, String empireId, Calls.Kind kind, String arg, int delta) {
        for (ServerPlayer p : EmpireHails.online(server, town)) call(p, empireId, kind, arg, delta);
    }

    /** An empire felt a deed of a town's ({@link Standing}): worth a call if it moved them enough and they are not at war. */
    static void felt(MinecraftServer server, UUID town, String empireId, String deed, int by) {
        if (EmpireDeeds.QUIET.contains(deed) || !Calls.worthACall(by) || Empires.relation(server, town, empireId).stance() == Stance.WAR) return;
        callTown(server, town, empireId, by > 0 ? Calls.Kind.THANKS : Calls.Kind.ANGER, deed, by);
    }

    static String mark(String what, UUID town, String empireId) {
        return what + "|" + town + "|" + empireId;
    }

    /**
     * Whether an empire declares war on a town now. It warns first, with a call to whoever of the town is on, and
     * declares no sooner than the day after; a town that mends things is warned afresh the next time.
     */
    static boolean declares(MinecraftServer server, UUID town, String empireId, Empire e, Relation r) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        String key = mark("warn", town, empireId);
        long today = WorldClock.day(server);
        Long warned = d.marks.get(key);
        if (!TalkRules.warns(e, r.stance(), r.meter())) {
            if (warned != null && r.stance() == Stance.NEUTRAL) { d.marks.remove(key); d.marks.remove(mark("demand", town, empireId)); d.setDirty(); }
            return false;
        }
        if (warned == null) {
            d.marks.put(key, today);
            d.setDirty();
            callTown(server, town, empireId, Calls.Kind.WARNING, "", 0);
            return false;
        }
        return TalkRules.declaresNow(e, r.stance(), r.meter(), today - warned);
    }

    /** A dawn: warnings go to towns that have earned one, and an empire attacked by another asks its friends to stand with it. */
    static void dawn(MinecraftServer server, List<EmpirePolitics.Event> events) {
        for (Town t : TownSavedData.get(server).all()) {
            if (EmpireHails.online(server, t.id()).isEmpty()) continue;
            Side a = Side.town(t.id());
            for (var x : EmpireRealms.everyone(server).entrySet()) {
                if (!Relations.ledger(server).known(a, Empire.side(x.getKey()))) continue;
                Relation r = Relations.get(server, a, Empire.side(x.getKey()));
                if (r.stance() == Stance.NEUTRAL) declares(server, t.id(), x.getKey(), x.getValue(), r); // warns; war itself waits for a meeting
            }
        }
        pleas(server, events);
    }

    /** An empire attacked by another asks its friends of each town with someone on to stand with it. */
    static void pleas(MinecraftServer server, List<EmpirePolitics.Event> events) {
        for (Town t : TownSavedData.get(server).all()) {
            if (EmpireHails.online(server, t.id()).isEmpty()) continue;
            Side a = Side.town(t.id());
            for (EmpirePolitics.Event ev : events) {
                if (ev.kind() != EmpirePolitics.Kind.WAR || Empires.get(ev.b()).isEmpty() || Empires.get(ev.a()).isEmpty()) continue;
                if (!Relations.ledger(server).known(a, Empire.side(ev.b()))) continue;
                Relation r = Relations.get(server, a, Empire.side(ev.b()));
                if (r.stance() != Stance.WAR && r.meter() >= TalkRules.PLEA_MIN) {
                    callTown(server, t.id(), ev.b(), Calls.Kind.PLEA, ev.a(), 0);
                    if (r.stance() == Stance.ALLIED) StarInfluence.asked(server, t.id(), ev.b());
                }
            }
        }
    }

    /** Once a second: old calls lapse, an empire greets a pilot new to its space, and the client hears of what waits. */
    static void second(ServerPlayer p) {
        MinecraftServer server = p.server;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        List<Calls.Call> calls = d.calls.get(p.getUUID().toString());
        Town town = Voyage.town(p).orElse(null);
        if (calls != null) {
            List<Calls.Call> lapsed = Calls.lapse(calls, WorldClock.day(server));
            if (!lapsed.isEmpty()) d.setDirty();
            // A call of theirs left unanswered is remembered; a greeting is not.
            if (town != null) for (Calls.Call c : lapsed)
                if (c.kind() != Calls.Kind.GREET) Standing.feel(server, town.id(), c.empire(), EmpireDeeds.IGNORED_HAIL, 1, p);
        }
        Star at = town == null ? null : Galaxies.orbiting(p).orElse(null);
        if (at != null && PlanetLife.tools(p)) {
            String holder = EmpireRealms.land(server).get(at.address());
            Empire e = holder == null ? null : Empires.get(holder).orElse(null);
            if (e != null && !Relations.ledger(server).known(Side.town(town.id()), Empire.side(holder)) && d.marks.putIfAbsent(mark("greet", town.id(), holder), WorldClock.day(server)) == null) {
                d.setDirty();
                call(p, holder, Calls.Kind.GREET, at.name(), 0);
            }
        }
        int hash = calls == null ? 0 : calls.hashCode();
        // Sent whenever it changes, and once to a pilot who has just come in, whose game may still show another world's.
        if (!Integer.valueOf(hash).equals(sent.get().put(p.getUUID(), hash))) Net.send(p, new VoyagePayloads.Calls(ring(server, calls == null ? List.of() : calls)));
    }

    private static CompoundTag ring(MinecraftServer server, List<Calls.Call> calls) {
        ListTag list = new ListTag();
        for (Calls.Call c : calls) {
            Empire e = Empires.get(c.empire()).orElse(null);
            if (e == null) continue;
            CompoundTag t = new CompoundTag();
            t.putString("Empire", c.empire());
            t.putString("Name", e.name());
            t.putInt("Colour", e.colour());
            t.putString("Kind", c.kind().id);
            list.add(t);
        }
        CompoundTag out = new CompoundTag();
        out.put("Calls", list);
        return out;
    }

    // ---- acts -------------------------------------------------------------------------------------------------

    /** Whether this is one of the acts of a talk, which need no post and no orbit. */
    static boolean talks(String act) {
        return act.equals("ask") || act.equals("compliment") || act.equals("insult") || act.startsWith("tone_") || act.startsWith("plea_") || act.startsWith("offer_") || act.startsWith("sue_") || act.startsWith("tribute_") || act.startsWith("purse_") || act.equals("answer") || act.equals("dismiss");
    }

    /** An act at a call answered from afar: only talk. */
    static boolean remoteAct(ServerPlayer p, String place, String act, String arg) {
        String empireId = place.substring(CALL.length());
        Empire e = Empires.get(empireId).orElse(null);
        Town town = Voyage.town(p).orElse(null);
        if (e == null || town == null || !talks(act)) return false;
        List<Calls.Call> calls = waiting(p.server, p.getUUID());
        Calls.Call call = Calls.from(calls, empireId).orElse(null);
        if (act.equals("dismiss")) {
            if (call != null) { calls.remove(call); EmpireRealms.Data.get(p.server).setDirty(); }
            return call != null;
        }
        boolean done;
        if (act.equals("answer")) {
            if (call == null) return false; // only they can open this channel
            boolean stranger = !EmpireRealms.Data.get(p.server).contacts.containsKey(Empires.key(town.id(), empireId));
            EmpireHails.meet(p, town.id(), empireId, e, EmpireDeeds.SPOKE);
            String other = Empires.get(call.arg()).map(Empire::name).orElse("");
            pending.get().remove(p.getUUID());
            CompoundTag t = Empires.screen(p, place);
            Say say = TalkRules.honest(call.kind().say, call.kind() == Calls.Kind.WAR ? -1 : call.kind() == Calls.Kind.PEACE ? 1 : call.delta());
            if (stranger && (call.kind() == Calls.Kind.WELCOME || call.kind() == Calls.Kind.GREET)) say = FirstMeetings.says(p.server, town.id(), empireId).orElse(say);
            speak(t, p, town.id(), empireId, e, say, call.delta(), call.kind() == Calls.Kind.GREET || call.kind() == Calls.Kind.GIFT || call.kind() == Calls.Kind.SIEGE ? call.arg() : "", other);
            if (call.kind() != Calls.Kind.PLEA && call.kind() != Calls.Kind.SUE && call.kind() != Calls.Kind.ALLIANCE && call.kind() != Calls.Kind.DEMAND && call.kind() != Calls.Kind.PURSE) { calls.remove(call); EmpireRealms.Data.get(p.server).setDirty(); }
            Net.send(p, new VoyagePayloads.Envoy(t));
            return true;
        }
        done = act(p, town.id(), empireId, e, act, arg);
        Net.send(p, new VoyagePayloads.Envoy(Empires.screen(p, place)));
        return done;
    }

    /** One of the acts of a talk, at a hail or a call. */
    static boolean act(ServerPlayer p, UUID town, String empireId, Empire e, String act, String arg) {
        MinecraftServer server = p.server;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        switch (act) {
            case "ask" -> {
                CompoundTag answer = answer(p, town, empireId, e, arg);
                if (answer == null) return false;
                told.get().put(p.getUUID(), answer);
                say(p, empireId, Say.byId("ask_" + arg).orElse(Say.DONE), 0);
                return true;
            }
            case "tone_warm", "tone_proud", "tone_plain" -> {
                if (d.marks.putIfAbsent(mark("tone", town, empireId), WorldClock.day(server)) != null) return false;
                d.setDirty();
                int before = Empires.relation(server, town, empireId).meter();
                if (!act.equals("tone_plain")) Standing.feel(server, town, empireId, act.equals("tone_warm") ? EmpireDeeds.GREET_WARM : EmpireDeeds.GREET_PROUD,
                        Deeds.townHolds(server, town, dev.primordia.core.voyage.StagePower.GRACIOUS_GREETING) ? dev.primordia.core.voyage.StagePower.GREETING_TIMES : 1, p);
                pending.get().put(p.getUUID(), new Reply(empireId, TalkRules.reply(act, true, 0, false, false), Empires.relation(server, town, empireId).meter() - before));
                return true;
            }
            case "compliment", "insult" -> {
                // Each once a day: a word is only worth something now and then.
                if (d.marks.getOrDefault(mark(act, town, empireId), -1L) == WorldClock.day(server)) return false;
                d.marks.put(mark(act, town, empireId), WorldClock.day(server));
                d.setDirty();
                int before = Empires.relation(server, town, empireId).meter();
                Standing.feel(server, town, empireId, act.equals("compliment") ? EmpireDeeds.COMPLIMENT : EmpireDeeds.INSULT, 1, p);
                int delta = Empires.relation(server, town, empireId).meter() - before;
                boolean none = Standing.noEffect(town, empireId);
                pending.get().put(p.getUUID(), new Reply(empireId, TalkRules.reply(act, true, delta, false, false, none), delta, none));
                return true;
            }
            case "sue_yes", "sue_no" -> {
                Calls.Call call = Calls.from(waiting(server, p.getUUID()), empireId).filter(c -> c.kind() == Calls.Kind.SUE).orElse(null);
                if (call == null) return false;
                // Peace is the leader's to make or refuse; anyone else leaves the call waiting.
                var t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).orElse(null);
                if (t == null || !dev.primordia.neoforge.civ.Roles.check(p, t, dev.primordia.core.civ.TownRoles.Act.LEAD)) return false;
                for (ServerPlayer q : EmpireHails.online(server, town))
                    waiting(server, q.getUUID()).removeIf(c -> c.kind() == Calls.Kind.SUE && c.empire().equals(empireId));
                waiting(server, p.getUUID()).remove(call);
                d.setDirty();
                int before = Empires.relation(server, town, empireId).meter();
                if (act.equals("sue_yes")) {
                    String[] parts = call.arg().split("\\|", 2);
                    int sum = 0;
                    try { sum = Integer.parseInt(parts[0]); } catch (NumberFormatException ignored) {}
                    Empires.suedPeace(server, town, empireId, parts.length > 1 ? parts[1] : "", p, sum);
                }
                int delta = Empires.relation(server, town, empireId).meter() - before;
                pending.get().put(p.getUUID(), new Reply(empireId, TalkRules.reply(act, true, delta, false, false), delta));
                return true;
            }
            case "tribute_pay", "tribute_no", "purse_yes", "purse_no" -> {
                var t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).orElse(null);
                if (t == null) return false;
                int before = Empires.relation(server, town, empireId).meter();
                boolean ok = switch (act) {
                    case "tribute_pay" -> EmpireDeals.payTribute(p, t, empireId);
                    case "tribute_no" -> EmpireDeals.refuseTribute(p, t, empireId);
                    default -> EmpireDeals.answerPurse(p, t, empireId, act.equals("purse_yes"));
                };
                if (!ok) return false;
                int delta = Empires.relation(server, town, empireId).meter() - before;
                pending.get().put(p.getUUID(), new Reply(empireId, TalkRules.reply(act, true, delta, false, false), delta));
                return true;
            }
            case "plea_yes", "plea_no" -> {
                Calls.Call call = Calls.from(waiting(server, p.getUUID()), empireId).filter(c -> c.kind() == Calls.Kind.PLEA).orElse(null);
                if (call == null) return false;
                // The town answers once: the plea goes from every pilot of it, on or not.
                TownSavedData.get(server).get(town).ifPresent(t -> {
                    for (UUID m : dev.primordia.neoforge.civ.rival.RivalCities.members(server, t))
                        waiting(server, m).removeIf(c -> c.kind() == Calls.Kind.PLEA && c.empire().equals(empireId) && c.arg().equals(call.arg()));
                });
                waiting(server, p.getUUID()).remove(call);
                d.setDirty();
                int before = Empires.relation(server, town, empireId).meter();
                if (act.equals("plea_yes")) {
                    Standing.feel(server, town, empireId, EmpireDeeds.SIDED, 1, p);
                    if (Relations.ledger(server).known(Side.town(town), Empire.side(call.arg())))
                        Standing.feel(server, town, call.arg(), EmpireDeeds.SIDED_AGAINST, 1, p);
                }
                StarInfluence.answered(p, town, empireId, act.equals("plea_yes"));
                int delta = Empires.relation(server, town, empireId).meter() - before;
                pending.get().put(p.getUUID(), new Reply(empireId, TalkRules.reply(act, true, delta, false, false), delta));
                otherName.get().put(p.getUUID(), Empires.get(call.arg()).map(Empire::name).orElse(""));
                return true;
            }
            case "offer_yes", "offer_no" -> {
                // Their offer of alliance: yes makes it, with no roll and whatever the town's standing (brief I2).
                Calls.Call call = Calls.from(waiting(server, p.getUUID()), empireId).filter(c -> c.kind() == Calls.Kind.ALLIANCE).orElse(null);
                if (call == null) return false;
                // The town answers once, for everyone of it, on or not.
                TownSavedData.get(server).get(town).ifPresent(t -> {
                    for (UUID m : dev.primordia.neoforge.civ.rival.RivalCities.members(server, t))
                        waiting(server, m).removeIf(c -> c.kind() == Calls.Kind.ALLIANCE && c.empire().equals(empireId));
                });
                waiting(server, p.getUUID()).remove(call);
                d.setDirty();
                int before = Empires.relation(server, town, empireId).meter();
                // The offer holds while they still think that well of this town.
                boolean stands = dev.primordia.core.voyage.mind.EmpireMind.allianceCurve(before) > 0.5;
                boolean made = act.equals("offer_yes") && stands && Empires.ask(server, town, empireId, dev.primordia.core.voyage.EmpireRules.Ask.ALLY, p, true).isEmpty();
                int delta = Empires.relation(server, town, empireId).meter() - before;
                pending.get().put(p.getUUID(), new Reply(empireId, made ? TalkRules.honest(Say.ALLIED, delta) : act.equals("offer_yes") ? Say.REFUSED : Say.OFFER_NO, delta));
                return act.equals("offer_no") || made;
            }
            default -> {
                return false;
            }
        }
    }

    /** The sum of a peace offer's call: the part of its arg before the bar. */
    static int parseSum(String arg) {
        try {
            return Integer.parseInt(arg.split("\\|", 2)[0]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static final ServerScoped<Map<UUID, String>> otherName = ServerScoped.perPlayer(HashMap::new); // memory-only: lives for one act

    /** What an empire tells of itself: rows for the screen, by what was asked. Null for a question there is none for. */
    private static CompoundTag answer(ServerPlayer p, UUID town, String empireId, Empire e, String what) {
        MinecraftServer server = p.server;
        CompoundTag out = new CompoundTag();
        out.putString("Kind", what);
        ListTag rows = new ListTag();
        Galaxy g = Galaxies.galaxy(server);
        switch (what) {
            case "self" -> {
                // The kinds it feels its own way, by what one of each is worth to it.
                for (String kind : EmpireDeeds.LIST) {
                    var k = dev.primordia.core.faction.DeedKind.of(kind);
                    if (!k.byTemperament().containsKey(e.trait())) continue;
                    CompoundTag r = new CompoundTag();
                    r.putString("Deed", kind);
                    r.putInt("By", (int) Math.round(k.row(e.trait()).base()));
                    if (r.getInt("By") != 0) rows.add(r);
                }
                out.putInt("Gifts", (int) Math.round(e.temperament().gifts() * 100));
                out.put("Mind", EmpireMinds.describe(server, empireId)); // its quirk, arms, strength and wealth
            }
            case "neighbours" -> {
                Set<String> pairs = EmpireLand.neighbours(g, EmpireRealms.realms(server), EmpireRealms.land(server), empireId);
                for (var x : EmpireRealms.everyone(server).entrySet()) {
                    if (x.getKey().equals(empireId) || !pairs.contains(EmpirePolitics.pair(empireId, x.getKey()))) continue;
                    CompoundTag r = new CompoundTag();
                    r.putString("Name", x.getValue().name());
                    r.putInt("Colour", x.getValue().colour());
                    r.putString("Stance", Empires.between(server, empireId, x.getKey()).name());
                    r.putBoolean("Met", Relations.ledger(server).known(Side.town(town), Empire.side(x.getKey())));
                    rows.add(r);
                    if (rows.size() >= 6) break;
                }
            }
            case "wars" -> {
                List<EmpirePolitics.Event> all = Empires.Data.get(server).news.stream().filter(ev -> ev.a().equals(empireId) || ev.b().equals(empireId)).toList();
                for (EmpirePolitics.Event ev : all.subList(Math.max(0, all.size() - 4), all.size())) rows.add(Empires.newsRow(server, ev));
            }
            case "craves" -> {
                if (e.craved().isEmpty()) return null;
                out.putString("Spice", e.craves());
                out.putInt("Gift", EmpireRules.giftWorth(e.craved().get(), 1, e));
            }
            case "stars" -> {
                EmpireGen.Realm realm = EmpireRealms.realms(server).get(empireId);
                List<Integer> stars = EmpireLand.of(EmpireRealms.land(server), empireId);
                if (stars.isEmpty()) return null;
                Star here = Galaxies.at(p);
                // Their home and the three nearest of the rest go on the town's map.
                List<Star> show = new ArrayList<>();
                if (realm != null && stars.contains(realm.home())) g.star(realm.home()).ifPresent(show::add);
                stars.stream().map(g::star).flatMap(Optional::stream).filter(s -> !show.contains(s)).sorted(java.util.Comparator.comparingDouble(here::distance)).limit(3).forEach(show::add);
                Set<Integer> marked = EmpireRealms.Data.get(server).told.computeIfAbsent(town.toString(), k -> new TreeSet<>());
                for (Star s : show) {
                    marked.add(s.address());
                    CompoundTag r = new CompoundTag();
                    r.putString("Name", s.name());
                    r.putInt("Far", (int) Math.round(here.distance(s)));
                    r.putBoolean("Home", realm != null && realm.home() == s.address());
                    rows.add(r);
                }
                EmpireRealms.Data.get(server).setDirty();
                out.putInt("Stars", stars.size());
            }
            default -> {
                return null;
            }
        }
        out.put("Rows", rows);
        return out;
    }

    /** Somebody told a town of a star: it is on its map from now on. */
    static void tell(MinecraftServer server, UUID town, int star) {
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        if (d.told.computeIfAbsent(town.toString(), k -> new TreeSet<>()).add(star)) d.setDirty();
    }

    /** The stars empires have told a town of: on its map as seen, whether or not it has flown near. */
    static Set<Integer> told(MinecraftServer server, UUID town) {
        return EmpireRealms.Data.get(server).told.getOrDefault(town.toString(), Set.of());
    }

    // ---- the screen -------------------------------------------------------------------------------------------

    /** Adds the conversation to the hail screen: the speaker's mood and words, what they remember, and what stands next. */
    static void screen(CompoundTag t, ServerPlayer p, UUID town, String place, String empireId, Empire e) {
        MinecraftServer server = p.server;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        Relation r = Empires.relation(server, town, empireId);
        String key = Empires.key(town, empireId);
        boolean first = !e.core() && !d.marks.containsKey(mark("tone", town, empireId));
        Reply reply = pending.get().remove(p.getUUID());
        if (reply != null && !reply.empire.equals(empireId)) reply = null;
        String star = EmpireRealms.starOf(server, place).map(Star::name).orElse("");
        Say say = reply != null ? reply.say : first ? FirstMeetings.says(server, town, empireId).orElse(Say.GREET_FIRST) : Say.GREET;
        String other = Optional.ofNullable(otherName.get().remove(p.getUUID())).orElse("");
        CompoundTag talk = speak(t, p, town, empireId, e, say, reply == null ? 0 : reply.delta, star, other);
        talk.putBoolean("NoEffect", reply != null && reply.noEffect && reply.delta == 0);
        talk.putBoolean("Remote", remote(place));
        talk.putBoolean("First", first);
        talk.putFloat("Pitch", 0.7f + Math.floorMod(empireId.hashCode(), 60) / 100f);
        talk.putLong("Today", WorldClock.day(server));
        Calls.from(waiting(server, p.getUUID()), empireId).filter(c -> c.kind() == Calls.Kind.PLEA)
                .ifPresent(c -> talk.putString("Plea", Empires.get(c.arg()).map(Empire::name).orElse("")));
        Calls.from(waiting(server, p.getUUID()), empireId).filter(c -> c.kind() == Calls.Kind.SUE)
                .ifPresent(c -> talk.putInt("Sue", parseSum(c.arg())));
        EmpireDeals.screenDemands(talk, p, town, empireId);
        Calls.from(waiting(server, p.getUUID()), empireId).filter(c -> c.kind() == Calls.Kind.ALLIANCE).ifPresent(c -> talk.putBoolean("Offer", true));
        Standing.screen(talk, server, town, empireId, e);
        talk.putBoolean("Today_" + "compliment", d.marks.getOrDefault(mark("compliment", town, empireId), -1L) == WorldClock.day(server));
        talk.putBoolean("Today_" + "insult", d.marks.getOrDefault(mark("insult", town, empireId), -1L) == WorldClock.day(server));
        ListTag next = new ListTag();
        for (TalkRules.Step s : TalkRules.next(e, r.stance(), r.meter(), d.pacts.containsKey(key), Empires.Data.get(server).beaten.getOrDefault(key, 0))) {
            CompoundTag x = new CompoundTag();
            x.putString("Id", s.id());
            x.putInt("At", s.at());
            x.putInt("Away", s.away());
            next.add(x);
        }
        talk.put("Next", next);
        for (dev.primordia.core.voyage.Spice s : dev.primordia.core.voyage.Spice.values())
            talk.putInt(e.craved().filter(c -> c == s).isPresent() ? "GiftCraved" : "GiftAny", EmpireRules.giftWorth(s, 1, e));
        CompoundTag topics = new CompoundTag();
        for (Say s : List.of(Say.TOPIC_TRADE, Say.TOPIC_MISSIONS, Say.TOPIC_DIPLOMACY, Say.TOPIC_YARD, Say.TOPIC_ASK, Say.FAREWELL))
            topics.putString(s.id, line(p, town, empireId, e, s, 0, star, ""));
        talk.put("Topics", topics);
        CompoundTag answer = told.get().get(p.getUUID());
        if (answer != null && reply != null && reply.say.id.startsWith("ask_")) talk.put("Told", answer);
        else told.get().remove(p.getUUID());
    }

    /** Puts what the speaker says now, and how it looks saying it, on the screen. */
    private static CompoundTag speak(CompoundTag t, ServerPlayer p, UUID town, String empireId, Empire e, Say say, int delta, String star, String other) {
        CompoundTag talk = t.getCompound("Talk");
        talk.putString("Say", say.id);
        talk.putString("Mood", mood(p.server, town, empireId, e, delta).id);
        talk.putString("Line", line(p, town, empireId, e, say, delta, star, other));
        talk.putInt("Delta", delta);
        t.put("Talk", talk);
        return talk;
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static boolean forTestsDeclares(MinecraftServer server, UUID town, String empireId) {
        return declares(server, town, empireId, Empires.get(empireId).orElseThrow(), Empires.relation(server, town, empireId));
    }

    /** A call that came in this many days ago. */
    public static void forTestsCall(ServerPlayer p, String empireId, Calls.Kind kind, int daysAgo) {
        waiting(p.server, p.getUUID()).add(new Calls.Call(empireId, kind, WorldClock.day(p.server) - daysAgo, "", 0));
    }

    /** An empire calls for help against another now. */
    public static void forTestsPlea(ServerPlayer p, String empireId, String foe) {
        waiting(p.server, p.getUUID()).add(new Calls.Call(empireId, Calls.Kind.PLEA, WorldClock.day(p.server), foe, 0));
    }

    public static void forTestsSecond(ServerPlayer p) {
        second(p);
    }

    public static List<Calls.Call> forTestsCalls(ServerPlayer p) {
        return List.copyOf(waiting(p.server, p.getUUID()));
    }

    public static void forTestsDawn(MinecraftServer server, List<EmpirePolitics.Event> events) {
        dawn(server, events);
    }


    /** Sets back the day an empire warned a town, as if it were that long ago. */
    public static void forTestsAgeWarning(MinecraftServer server, UUID town, String empireId, int days) {
        EmpireRealms.Data.get(server).marks.computeIfPresent(mark("warn", town, empireId), (k, v) -> v - days);
    }
}
