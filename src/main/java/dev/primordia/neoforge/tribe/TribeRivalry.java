package dev.primordia.neoforge.tribe;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.influence.InfluenceRules;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.RelationLedger;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeRivalryRules;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rivalry between players' tribes (rival multiplayer design, step 9). A chief who uses another player tribe's Totem
 * meets that tribe; gifts and Barter Stump sales already move the two tribes' meter. At {@link TribeRivalryRules#FRIEND_MIN}
 * the chiefs can become friends (allied). A chief can challenge another at their Totem: a friendly bout
 * between the two chiefs, where blows only wear a fighter down and nobody is hurt; the loser's tribe gives a tenth of
 * its food. When both tribes found towns, their meter and friendship carry over to the towns ({@link #carryOver}).
 */
public final class TribeRivalry {
    private TribeRivalry() {}

    /** An open challenge: the challenger's tribe and chief, the challenged tribe, whether accepted, and the bout's state. */
    public static final class Challenge {
        public final UUID from, to, fromChief, toChief;
        public boolean accepted;
        public int ticks;
        public final Map<UUID, Double> worn = new HashMap<>();

        Challenge(UUID from, UUID to, UUID fromChief, UUID toChief) {
            this.from = from;
            this.to = to;
            this.fromChief = fromChief;
            this.toChief = toChief;
        }
    }

    /** Open challenges by challenged tribe (memory only). */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Challenge>> challenges = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: kept in the Open store each second and when the world closes
    /** Friendship offers: offering tribe → offered tribe. */
    static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, UUID>> offers = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: kept in the Open store each second and when the world closes

    public static void register() {
        NeoForge.EVENT_BUS.addListener(TribeRivalry::commands);
        NeoForge.EVENT_BUS.addListener(TribeRivalry::attack);
        WorldClock.every(20, TribeRivalry::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> stopping(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> restore(e.getServer()));
    }

    // ---- saved: open challenges and offers ----------------------------------------------------------------------

    /** A challenge as saved: it is always saved open, so a bout the world closed on can be accepted again. */
    public record OpenChallenge(UUID from, UUID to, UUID fromChief, UUID toChief) {}

    public record Saved(java.util.List<OpenChallenge> challenges, Map<UUID, UUID> offers) {}

    /**
     * Open challenges and friendship offers between tribes ({@code primordia_tribe_rivalry}). A bout under way when
     * the world closes is not fought on with nobody there: it goes back to an open challenge, nobody winning.
     */
    public static final class Open extends dev.primordia.neoforge.save.WorldStore<Saved> {
        public static final String NAME = "primordia_tribe_rivalry";
        static final com.mojang.serialization.Codec<OpenChallenge> CHALLENGE = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                dev.primordia.neoforge.save.WorldCodecs.UUID.fieldOf("From").forGetter(OpenChallenge::from),
                dev.primordia.neoforge.save.WorldCodecs.UUID.fieldOf("To").forGetter(OpenChallenge::to),
                dev.primordia.neoforge.save.WorldCodecs.UUID.fieldOf("FromChief").forGetter(OpenChallenge::fromChief),
                dev.primordia.neoforge.save.WorldCodecs.UUID.fieldOf("ToChief").forGetter(OpenChallenge::toChief)
        ).apply(i, OpenChallenge::new));
        static final com.mojang.serialization.Codec<Saved> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
                dev.primordia.neoforge.save.WorldCodecs.field(dev.primordia.neoforge.save.WorldCodecs.list(CHALLENGE), "Challenges", java.util.List.of()).forGetter(Saved::challenges),
                dev.primordia.neoforge.save.WorldCodecs.field(dev.primordia.neoforge.save.WorldCodecs.map(dev.primordia.neoforge.save.WorldCodecs.UUID_TEXT,
                        dev.primordia.neoforge.save.WorldCodecs.UUID_TEXT), "Offers", Map.of()).forGetter(Saved::offers)
        ).apply(i, Saved::new));
        public static final Kind<Saved, Open> KIND = dev.primordia.neoforge.save.WorldStore.kind(NAME,
                dev.primordia.neoforge.save.SaveFormats.TRIBE_RIVALRY, CODEC, () -> new Saved(java.util.List.of(), Map.of()), Open::new);
        public static final Factory<Open> FACTORY = KIND.factory();

        private Open(Saved saved) {
            super(KIND, saved);
        }

        public static Open get(MinecraftServer server) {
            return KIND.get(server);
        }

        /** Saves the challenges and offers as they are now (the store stays clean if nothing changed). */
        void sync() {
            java.util.List<OpenChallenge> open = new java.util.ArrayList<>();
            for (Challenge c : challenges.get().values()) open.add(new OpenChallenge(c.from, c.to, c.fromChief, c.toChief));
            Saved now = new Saved(java.util.List.copyOf(open), Map.copyOf(offers.get()));
            update(old -> old.equals(now) ? old : now);
        }
    }

    /** The world is closing: what is open is saved (a bout under way as an open challenge again). */
    public static void stopping(MinecraftServer server) {
        Open.get(server).sync();
    }

    /** For tests: a challenge, accepted or not, and an offer of friendship. */
    public static void forTestsOpen(UUID from, UUID to, UUID fromChief, UUID toChief, boolean accepted, UUID offerFrom, UUID offerTo) {
        Challenge c = new Challenge(from, to, fromChief, toChief);
        c.accepted = accepted;
        challenges.get().put(to, c);
        offers.get().put(offerFrom, offerTo);
    }

    /** For tests: the offer a tribe has made, if any. */
    public static Optional<UUID> forTestsOffer(UUID from) {
        return Optional.ofNullable(offers.get().get(from));
    }

    /** The world has opened: the saved challenges (all open) and offers are back. */
    public static void restore(MinecraftServer server) {
        Saved saved = Open.get(server).get();
        for (OpenChallenge c : saved.challenges()) challenges.get().put(c.to(), new Challenge(c.from(), c.to(), c.fromChief(), c.toChief()));
        offers.get().putAll(saved.offers());
    }

    static Side side(UUID tribe) {
        return Side.tribe(tribe);
    }

    public static boolean met(MinecraftServer server, UUID a, UUID b) {
        return Relations.ledger(server).known(side(a), side(b));
    }

    public static Optional<Challenge> challenge(UUID challenged) {
        return Optional.ofNullable(challenges.get().get(challenged));
    }

    /** A player tribe {@code tribe} has met, for its Totem's Rivals tab: the other tribe, the meter between them, and how things stand. */
    public record Met(Tribe tribe, int meter, boolean friends, String note, java.util.List<String> acts) {}

    /** Every player tribe {@code tribe} has met, by name. */
    public static java.util.List<Met> metBy(MinecraftServer server, UUID tribe) {
        java.util.List<Met> out = new java.util.ArrayList<>();
        for (Tribe o : TribeSavedData.get(server).all()) {
            if (o.id().equals(tribe) || !met(server, tribe, o.id())) continue;
            Relation r = Relations.get(server, side(tribe), side(o.id()));
            boolean friends = r.stance() == Stance.ALLIED;
            Challenge toUs = challenges.get().get(tribe), fromUs = challenges.get().get(o.id());
            String note = TribeRivalryRules.cardNote(r.meter(), friends, tribe.equals(offers.get().get(o.id())), o.id().equals(offers.get().get(tribe)),
                    toUs != null && toUs.from.equals(o.id()), fromUs != null && fromUs.from.equals(tribe));
            boolean challenged = toUs != null && toUs.from.equals(o.id());
            out.add(new Met(o, r.meter(), friends, note, TribeRivalryRules.cardActs(r.meter(), friends, o.id().equals(offers.get().get(tribe)),
                    challenged, busy(tribe) || busy(o.id()))));
        }
        out.sort(java.util.Comparator.comparing(m -> m.tribe().name()));
        return out;
    }

    // ---- meeting ---------------------------------------------------------------------------------------------------

    /** A chief used another player tribe's Totem: the two tribes meet. */
    public static void visit(ServerPlayer p, UUID otherTribe) {
        MinecraftServer server = p.server;
        Optional<Tribe> mine = Tribes.ledBy(p);
        Optional<Tribe> other = TribeSavedData.get(server).get(otherTribe);
        if (mine.isEmpty() || other.isEmpty() || mine.get().id().equals(otherTribe)) return;
        if (!met(server, mine.get().id(), otherTribe)) {
            Relations.meet(server, side(mine.get().id()), side(otherTribe));
            Notify.chat(p, Notify.Tone.NEWS, "tribe.rivalry.met", other.get().name());
            Notify.chatAll(server, other.get().members().stream().map(m -> m.id()).toList(), Notify.Tone.NEWS, "tribe.rivalry.they_met", mine.get().name());
        } else if (!SongMatches.ask(p, false, null)) {
            Relation r = Relations.get(server, side(mine.get().id()), side(otherTribe));
            Notify.chat(p, Notify.Tone.NOTE, "tribe.rivalry.standing", other.get().name(), r.meter(), r.stance() == Stance.ALLIED ? "friends" : "neutral");
        }
    }

    // ---- friends -----------------------------------------------------------------------------------------------------

    /** A chief offers friendship, or accepts the other's offer. */
    public static boolean friend(ServerPlayer p, UUID other) {
        MinecraftServer server = p.server;
        Optional<Tribe> mine = Tribes.ledBy(p);
        Optional<Tribe> o = TribeSavedData.get(server).get(other);
        if (mine.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.chief_only"); return false; }
        if (o.isEmpty() || other.equals(mine.get().id())) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.no_such_tribe"); return false; }
        UUID a = mine.get().id();
        Relation r = Relations.get(server, side(a), side(other));
        Optional<String> no = TribeRivalryRules.friendRefusal(met(server, a, other), r.stance() == Stance.ALLIED, r.meter());
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.refused", no.get()); return false; }
        if (a.equals(offers.get().get(other))) {
            RelationLedger.StanceResult res = Relations.setStance(server, side(a), side(other), Stance.ALLIED);
            if (res != RelationLedger.StanceResult.CHANGED) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.refused", "Not yet. Try again tomorrow."); return false; }
            offers.get().remove(other);
            tellBoth(server, mine.get(), o.get(), Notify.Tone.NEWS, "tribe.rivalry.friends", mine.get().name(), o.get().name());
            return true;
        }
        offers.get().put(a, other);
        Notify.chatAll(server, o.get().members().stream().map(m -> m.id()).toList(), Notify.Tone.NEWS, "tribe.rivalry.friend_offered", mine.get().name());
        Notify.news(p, Notify.Tone.NOTE, "tribe.rivalry.friend_sent", o.get().name());
        return true;
    }

    // ---- the challenge ----------------------------------------------------------------------------------------------

    /** A chief challenges another tribe at its Totem. */
    public static boolean challenge(ServerPlayer p, UUID other) {
        MinecraftServer server = p.server;
        Optional<Tribe> mine = Tribes.ledBy(p);
        Optional<Tribe> o = TribeSavedData.get(server).get(other);
        if (mine.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.chief_only"); return false; }
        if (o.isEmpty() || other.equals(mine.get().id())) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.no_such_tribe"); return false; }
        Optional<String> no = TribeRivalryRules.challengeRefusal(met(server, mine.get().id(), other), distance(p, o.get()),
                busy(mine.get().id()) || busy(other));
        if (no.isPresent()) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.refused", no.get()); return false; }
        challenges.get().put(other, new Challenge(mine.get().id(), other, p.getUUID(), o.get().chief()));
        tellBoth(server, mine.get(), o.get(), Notify.Tone.NEWS, "tribe.rivalry.challenged", mine.get().name(), o.get().name(), mine.get().name());
        return true;
    }

    /** The challenged chief accepts: the bout starts. */
    public static boolean accept(ServerPlayer p) {
        MinecraftServer server = p.server;
        Optional<Tribe> mine = Tribes.ledBy(p);
        Challenge c = mine.map(t -> challenges.get().get(t.id())).orElse(null);
        if (c == null || c.accepted) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.no_challenge"); return false; }
        c.accepted = true;
        c.ticks = 0;
        c.worn.clear();
        TribeSavedData.get(server).get(c.from).ifPresent(f -> tellBoth(server, f, mine.get(), Notify.Tone.HINT, "tribe.rivalry.bout_begins", f.name(), mine.get().name()));
        return true;
    }

    /** The challenged chief turns it down. Refusing costs nothing. */
    public static boolean decline(ServerPlayer p) {
        Optional<Tribe> mine = Tribes.ledBy(p);
        Challenge c = mine.map(t -> challenges.get().remove(t.id())).orElse(null);
        if (c == null) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.no_challenge"); return false; }
        TribeSavedData.get(p.server).get(c.from).ifPresent(f -> tellBoth(p.server, f, mine.get(), Notify.Tone.NOTE, "tribe.rivalry.declined", mine.get().name()));
        return true;
    }

    /** Whether this player is fighting a bout now. */
    static boolean fighting(UUID player) {
        for (Challenge c : challenges.get().values()) if (c.accepted && (c.fromChief.equals(player) || c.toChief.equals(player))) return true;
        return false;
    }

    /** Whether this chief could challenge that tribe to a bout where they stand now. */
    static boolean mayChallenge(ServerPlayer p, UUID other) {
        Optional<Tribe> mine = Tribes.ledBy(p), o = TribeSavedData.get(p.server).get(other);
        return mine.isPresent() && o.isPresent() && !mine.get().id().equals(other)
                && TribeRivalryRules.challengeRefusal(met(p.server, mine.get().id(), other), distance(p, o.get()), busy(mine.get().id()) || busy(other)).isEmpty();
    }

    static boolean busy(UUID tribe) {
        for (Challenge c : challenges.get().values()) if (c.from.equals(tribe) || c.to.equals(tribe)) return true;
        return false;
    }

    static double distance(ServerPlayer p, Tribe t) {
        if (!p.level().dimension().location().toString().equals(t.totem().dim())) return Double.MAX_VALUE;
        return Math.hypot(p.getX() - t.totem().x(), p.getZ() - t.totem().z());
    }

    /** Blows between the two chiefs in an accepted bout wear them down and hurt nobody. */
    static void attack(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer by) || !(e.getTarget() instanceof ServerPlayer target)) return;
        for (Challenge c : challenges.get().values())
            if (c.accepted && (c.fromChief.equals(by.getUUID()) && c.toChief.equals(target.getUUID())
                    || c.toChief.equals(by.getUUID()) && c.fromChief.equals(target.getUUID()))) {
                e.setCanceled(true);
                blow(by, target, (float) by.getAttributeValue(Attributes.ATTACK_DAMAGE));
                return;
            }
    }

    /** One chief's blow on the other. Returns whether it counted. Public for tests. */
    public static boolean blow(ServerPlayer by, ServerPlayer target, float amount) {
        for (Challenge c : challenges.get().values()) {
            boolean pair = c.accepted && (c.fromChief.equals(by.getUUID()) && c.toChief.equals(target.getUUID())
                    || c.toChief.equals(by.getUUID()) && c.fromChief.equals(target.getUUID()));
            if (!pair) continue;
            double w = InfluenceRules.wear(c.worn.getOrDefault(target.getUUID(), 0.0), amount, target.getMaxHealth());
            c.worn.put(target.getUUID(), w);
            target.serverLevel().sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1, target.getZ(), 4, 0.2, 0.2, 0.2, 0.1);
            if (InfluenceRules.wornOut(w)) settle(by.server, c, by.getUUID().equals(c.fromChief));
            return true;
        }
        return false;
    }

    static void tick(MinecraftServer server) {
        tickBouts(server);
        Open.get(server).sync();
    }

    static void tickBouts(MinecraftServer server) {
        for (Challenge c : challenges.get().values().stream().toList()) {
            if (!c.accepted) continue;
            c.ticks += 20;
            ServerPlayer a = server.getPlayerList().getPlayer(c.fromChief), b = server.getPlayerList().getPlayer(c.toChief);
            Optional<Tribe> at = TribeSavedData.get(server).get(c.to);
            if (at.isEmpty()) { challenges.get().remove(c.to); continue; }
            boolean aGone = a == null || distance(a, at.get()) > TribeRivalryRules.CHALLENGE_RANGE * 2;
            boolean bGone = b == null || distance(b, at.get()) > TribeRivalryRules.CHALLENGE_RANGE * 2;
            if (aGone || bGone) { settle(server, c, bGone && !aGone); continue; }
            if (c.ticks >= InfluenceRules.BOUT_TICKS)
                settle(server, c, c.worn.getOrDefault(c.toChief, 0.0) > c.worn.getOrDefault(c.fromChief, 0.0));
        }
    }

    /** The bout's end: the loser's tribe gives a tenth of its food to the winner's. */
    static void settle(MinecraftServer server, Challenge c, boolean challengerWon) {
        challenges.get().remove(c.to);
        UUID winner = challengerWon ? c.from : c.to, loser = challengerWon ? c.to : c.from;
        Optional<Tribe> w = TribeSavedData.get(server).get(winner), l = TribeSavedData.get(server).get(loser);
        if (w.isEmpty() || l.isEmpty()) return;
        int given = Tribes.takeFood(server, loser, TribeRivalryRules.foodGiven(l.get().food()));
        if (given > 0) Tribes.storeFood(server, winner, given);
        tellBoth(server, w.get(), l.get(), Notify.Tone.NEWS, "tribe.rivalry.bout_won", w.get().name(), l.get().name(), given);
    }

    static void tellBoth(MinecraftServer server, Tribe a, Tribe b, Notify.Tone tone, String key, Object... args) {
        java.util.List<UUID> ids = new java.util.ArrayList<>();
        a.members().forEach(m -> ids.add(m.id()));
        b.members().forEach(m -> ids.add(m.id()));
        if (!ids.contains(a.chief())) ids.add(a.chief());
        if (!ids.contains(b.chief())) ids.add(b.chief());
        Notify.chatAll(server, ids, tone, key, args);
    }

    // ---- carrying over --------------------------------------------------------------------------------------------

    /** A town was founded: its tribe's meter and friendship with every other founded tribe become the towns'. */
    public static void carryOver(MinecraftServer server, Town founded) {
        for (Town other : TownSavedData.get(server).all()) {
            if (other.id().equals(founded.id()) || !met(server, founded.id(), other.id())) continue;
            Relation r = Relations.saved(server, side(founded.id()), side(other.id())); // what they earned, not a team's bond
            dev.primordia.neoforge.civ.Diplomacy.meet(server, founded.id(), other.id());
            Relation now = Relations.saved(server, Side.town(founded.id()), Side.town(other.id()));
            if (r.meter() != now.meter()) Relations.change(server, Side.town(founded.id()), Side.town(other.id()), r.meter() - now.meter());
            if (r.stance() == Stance.ALLIED) Relations.setStance(server, Side.town(founded.id()), Side.town(other.id()), Stance.ALLIED);
        }
    }

    /** For tests: forgets every challenge and offer. */
    public static void forTestsClear() {
        challenges.get().clear();
        offers.get().clear();
    }

    // ---- commands ---------------------------------------------------------------------------------------------------

    static Optional<UUID> resolve(MinecraftServer server, String name) {
        for (Tribe t : TribeSavedData.get(server).all()) if (t.name().equalsIgnoreCase(name.trim())) return Optional.of(t.id());
        return Optional.empty();
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("tribe")
                // What to challenge that tribe's chief to: a song match or a bout.
                .then(Commands.literal("ask").then(Commands.argument("tribe", StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<Tribe> t = resolve(p.server, StringArgumentType.getString(c, "tribe")).flatMap(id -> TribeSavedData.get(p.server).get(id));
                    if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.no_such_tribe"); return 0; }
                    if (SongMatches.ask(p, false, t.get())) return 1;
                    Notify.bar(p, Notify.Tone.NOTE, "tribe.song_match.both_near", dev.primordia.core.tribe.SongMatchRules.RANGE);
                    return 0;
                })))
                .then(Commands.literal("song").executes(c -> SongMatches.join(c.getSource().getPlayerOrException()) ? 1 : 0)
                        .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player()).executes(c ->
                                SongMatches.invite(c.getSource().getPlayerOrException(), net.minecraft.commands.arguments.EntityArgument.getPlayer(c, "player").getUUID()) ? 1 : 0)))
                .then(Commands.literal("friend").then(Commands.argument("tribe", StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> t = resolve(p.server, StringArgumentType.getString(c, "tribe"));
                    if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.no_such_tribe"); return 0; }
                    return friend(p, t.get()) ? 1 : 0;
                })))
                .then(Commands.literal("challenge").then(Commands.argument("tribe", StringArgumentType.greedyString()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Optional<UUID> t = resolve(p.server, StringArgumentType.getString(c, "tribe"));
                    if (t.isEmpty()) { Notify.bar(p, Notify.Tone.NOTE, "tribe.rivalry.no_such_tribe"); return 0; }
                    return challenge(p, t.get()) ? 1 : 0;
                })))
                .then(Commands.literal("accept").executes(c -> accept(c.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("decline").executes(c -> decline(c.getSource().getPlayerOrException()) ? 1 : 0)));
    }
}
