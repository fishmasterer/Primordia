package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.MusicRules.Instrument;
import dev.primordia.core.tribe.RhythmRules;
import dev.primordia.core.tribe.RhythmRules.Pattern;
import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.core.tribe.SongMatchRules.Beat;
import dev.primordia.core.tribe.SongMatchRules.Score;
import dev.primordia.core.tribe.SongMatchRules.Tune;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.RhythmCallPayload;
import dev.primordia.neoforge.network.RhythmEndPayload;
import dev.primordia.neoforge.network.SongPayloads;
import dev.primordia.neoforge.rhythm.Songs;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The song match (rules: {@link SongMatchRules}): a friendly game of the rhythm game between two players at either one's Totem,
 * in peace or war, for fun or for what both put in. It is the other kind of challenge beside the chiefs' bout
 * ({@link TribeRivalry}), and starts from the same place.
 *
 * <p>First both agree at a {@link Table}: each puts in DNA and things from their own pack, which stay in the pack until both
 * accept. Any change clears both acceptances. Then {@link Wagers} takes both stakes and holds them.
 *
 * <p>Then both play the same calls at the same time. Each player's own game judges their notes on its own clock, with the
 * delay of their screen and sound taken off, and says what happened; the server keeps the score. A call ends when both have
 * answered or have had time to.
 *
 * <p>Leaving early (walking off, dying, going offline) is no way out: the calls missed count nothing, the other plays on, and the
 * higher score wins. Whoever is back in time plays on from the next call. If both are gone for a minute, or the world closes, the match
 * is off and both have their own back. Other players can't hurt the two while they play, nor the two them.
 */
public final class SongMatches {
    private SongMatches() {}

    // ---- agreeing -----------------------------------------------------------------------------------------------

    /** Two players agreeing on a match. Nothing here has left anybody's pack. */
    static final class Table {
        final UUID[] who;
        final ServerLevel level;
        final BlockPos at;
        final int[] dna = new int[2];
        final List<List<ItemStack>> items = List.of(new ArrayList<>(), new ArrayList<>());
        final boolean[] yes = new boolean[2];
        Tune tune = Tune.LIVELY;
        boolean joined;
        int revision = 1, age;

        Table(UUID a, UUID b, ServerLevel level, BlockPos at) {
            this.who = new UUID[]{a, b};
            this.level = level;
            this.at = at;
        }

        int side(UUID id) { return who[0].equals(id) ? 0 : who[1].equals(id) ? 1 : -1; }

        void changed() {
            revision++;
            yes[0] = yes[1] = false;
        }

        Wagers.Stake stake(int side) { return new Wagers.Stake(who[side], dna[side], List.copyOf(items.get(side))); }
    }

    /** A match being played. */
    static final class Match {
        final UUID[] who;
        final String[] names;
        final ServerLevel level;
        final BlockPos at;
        final Tune tune;
        final List<Pattern> calls;
        /** The wager's id, or null when nothing was put in, and what was. */
        @Nullable final UUID wager;
        final List<Wagers.Stake> stakes;
        final Score[] scores = {Score.NONE, Score.NONE};
        /** Who was sent the call that is on, and who has answered it. */
        final boolean[] sent = new boolean[2], done = new boolean[2];
        int call;
        /** The game tick the call began, or {@link Songs#NONE} while waiting for {@link #nextAt}. */
        long startAt = Songs.NONE, nextAt;

        Match(Table t, String[] names, @Nullable UUID wager, long seed, long now) {
            this.who = t.who;
            this.names = names;
            this.level = t.level;
            this.at = t.at;
            this.tune = t.tune;
            this.wager = wager;
            this.stakes = List.of(t.stake(0), t.stake(1));
            this.calls = SongMatchRules.calls(t.tune, seed);
            this.nextAt = now + 60;
        }

        int side(UUID id) { return who[0].equals(id) ? 0 : who[1].equals(id) ? 1 : -1; }
    }

    private static final ServerScoped<List<Table>> tables = ServerScoped.of(ArrayList::new); // memory-only: nothing has left a pack yet, so the world closing just clears the table
    private static final ServerScoped<List<Match>> matches = ServerScoped.of(ArrayList::new); // memory-only: what is staked is in the Wagers store, which gives it back when the world opens again

    static void register() {
        Wagers.register();
        WorldClock.every(1, SongMatches::tick);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> reset());
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && spared(p, e.getSource().getEntity())) e.setCanceled(true); });
    }

    /** The world closes, or between tests: every table and match is gone. What is staked stays in {@link Wagers}. */
    public static void reset() {
        tables.get().clear();
        matches.get().clear();
    }

    private static Optional<Table> table(UUID id) { return tables.get().stream().filter(t -> t.side(id) >= 0).findFirst(); }

    static Optional<Match> match(UUID id) { return matches.get().stream().filter(m -> m.side(id) >= 0).findFirst(); }

    /** Whether the player is in a song match now. */
    public static boolean playing(UUID player) { return match(player).isPresent(); }

    private static boolean no(ServerPlayer p, String why, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, "tribe.song_match." + why, args);
        return false;
    }

    /** Whether the player is on their feet by the Totem, this much further off than usual or not. */
    private static boolean by(@Nullable ServerPlayer p, ServerLevel level, BlockPos at, int slack) {
        return p != null && p.isAlive() && !p.hasDisconnected() && !p.isSpectator() && p.serverLevel() == level && p.blockPosition().closerThan(at, SongMatchRules.RANGE + slack);
    }

    /** The nearest Totem both stand by that is home to one of them. */
    static Optional<BlockPos> totem(ServerPlayer a, ServerPlayer b) {
        if (a.serverLevel() != b.serverLevel()) return Optional.empty();
        String dim = a.serverLevel().dimension().location().toString();
        BlockPos best = null;
        for (Tribe t : TribeSavedData.get(a.server).all()) {
            if (!t.totem().dim().equals(dim)) continue;
            BlockPos at = new BlockPos(t.totem().x(), t.totem().y(), t.totem().z());
            if (!by(a, a.serverLevel(), at, 0) || !by(b, a.serverLevel(), at, 0) || best != null && at.distSqr(a.blockPosition()) >= best.distSqr(a.blockPosition())) continue;
            var home = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id());
            if (Tribes.friendly(a.server, a.getUUID(), home) || Tribes.friendly(a.server, b.getUUID(), home)) best = at;
        }
        return Optional.ofNullable(best);
    }

    private static boolean free(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && Forms.isEvolved(p) && Songs.of(p.getUUID()).isEmpty() && !playing(p.getUUID()) && !TribeRivalry.fighting(p.getUUID());
    }

    /** What can be played with those who are near, or with that tribe's chief: opens the choice. False if there is nobody. */
    public static boolean ask(ServerPlayer p, boolean practice, @Nullable Tribe only) {
        List<SongPayloads.Near> near = new ArrayList<>();
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
            if (o == p || only != null && !only.chief().equals(o.getUUID())) continue;
            boolean song = free(p) && free(o) && totem(p, o).isPresent();
            String tribe = Tribes.ledBy(o).filter(t -> TribeRivalry.mayChallenge(p, t.id())).map(Tribe::name).orElse("");
            if (song || !tribe.isEmpty()) near.add(new SongPayloads.Near(o.getUUID(), o.getGameProfile().getName(), song, tribe));
        }
        if (near.isEmpty() && only != null && TribeRivalry.mayChallenge(p, only.id())) near.add(new SongPayloads.Near(only.chief(), only.name(), false, only.name()));
        return !near.isEmpty() && Net.send(p, new SongPayloads.Ask(p.blockPosition(), near, practice));
    }

    /** Practising, picked from the choice at one's own Totem. */
    public static void practise(ServerPlayer p) {
        Tribe t = Tribes.ledBy(p).orElse(null);
        if (t == null || playing(p.getUUID())) return;
        BlockPos at = new BlockPos(t.totem().x(), t.totem().y(), t.totem().z());
        if (t.totem().dim().equals(p.serverLevel().dimension().location().toString()) && p.blockPosition().closerThan(at, 8)) RivalMusic.practice(p, t, at);
    }

    /** Asks another player for a match, or joins theirs if they asked first. */
    public static boolean invite(ServerPlayer p, UUID who) {
        ServerPlayer o = p.server.getPlayerList().getPlayer(who);
        if (o == null || o == p) return no(p, "nobody");
        Table mine = table(p.getUUID()).orElse(null);
        if (mine != null && mine.side(who) >= 0) return join(p);
        if (!free(p) || !free(o) || table(who).filter(t -> t.joined).isPresent()) return no(p, "busy", o.getGameProfile().getName());
        Optional<BlockPos> at = totem(p, o);
        if (at.isEmpty()) return no(p, "both_near", SongMatchRules.RANGE);
        if (table(who).isPresent()) return no(p, "busy", o.getGameProfile().getName());
        if (mine != null) shut(p.server, mine, null);
        Table t = new Table(p.getUUID(), who, p.serverLevel(), at.get());
        tables.get().add(t);
        show(p.server, t);
        Component join = Notify.text("tribe.song_match.join").withStyle(s -> s.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tribe song")));
        Notify.event(o, "tribe", "tribe.song_match.asked", p.getGameProfile().getName());
        Notify.chat(o, Notify.Tone.NEWS, "tribe.song_match.asked_chat", p.getGameProfile().getName(), join);
        return true;
    }

    /** Whether somebody waits for this player's answer. */
    public static boolean invited(ServerPlayer p) { return table(p.getUUID()).filter(t -> !t.joined && t.side(p.getUUID()) == 1).isPresent(); }

    /** Sits down at the table one was asked to, or opens again the one one is at. */
    public static boolean join(ServerPlayer p) {
        Table t = table(p.getUUID()).orElse(null);
        if (t == null) return no(p, "not_asked");
        if (!by(p, t.level, t.at, 0)) return no(p, "both_near", SongMatchRules.RANGE);
        if (t.side(p.getUUID()) == 1 && !t.joined) {
            t.joined = true;
            t.changed();
        }
        show(p.server, t);
        return true;
    }

    /** Something a player does at the table. What it says is checked here, whatever their screen showed. */
    public static void act(ServerPlayer p, int what, int a, int b) {
        Table t = table(p.getUUID()).orElse(null);
        if (t == null) return;
        int side = t.side(p.getUUID());
        if (side == 1 && !t.joined && what != SongPayloads.Act.LEAVE) return;
        List<ItemStack> mine = t.items.get(side);
        boolean stakes = !Wagers.owed(p.server, p.getUUID());
        switch (what) {
            case SongPayloads.Act.DNA -> {
                int n = stakes ? Math.max(0, Math.min(a, Evolution.get(p).dna())) : 0;
                if (n == t.dna[side]) return;
                t.dna[side] = n;
            }
            case SongPayloads.Act.PUT -> { if (!stakes || !put(p, mine, a, b)) return; }
            case SongPayloads.Act.BACK -> {
                if (a < 0 || a >= mine.size() || b <= 0) return;
                ItemStack left = mine.get(a).copy();
                left.shrink(b);
                if (left.isEmpty()) mine.remove(a);
                else mine.set(a, left);
            }
            case SongPayloads.Act.TUNE -> {
                if (Tune.of(a) == t.tune) return;
                t.tune = Tune.of(a);
            }
            case SongPayloads.Act.YES -> {
                if (a != t.revision || !t.joined) return; // for something that has changed since
                t.yes[side] = !t.yes[side];
                if (t.yes[0] && t.yes[1]) begin(p.server, t);
                else show(p.server, t);
                return;
            }
            case SongPayloads.Act.LEAVE -> { shut(p.server, t, p); return; }
            default -> { return; }
        }
        t.changed();
        show(p.server, t);
    }

    /** Puts {@code n} of what lies in a pack slot on the table, never more than the pack holds. */
    private static boolean put(ServerPlayer p, List<ItemStack> mine, int slot, int n) {
        if (slot < 0 || slot >= SongMatchRules.PACK_SLOTS || n <= 0) return false;
        ItemStack from = p.getInventory().getItem(slot);
        if (from.isEmpty()) return false;
        int already = 0;
        for (ItemStack s : mine) if (ItemStack.isSameItemSameComponents(s, from)) already += s.getCount();
        int left = Math.min(Math.min(n, from.getCount()), Wagers.carried(p, from) - already), before = left;
        for (int i = 0; i < mine.size() && left > 0; i++) {
            ItemStack s = mine.get(i);
            int more = ItemStack.isSameItemSameComponents(s, from) ? Math.min(left, s.getMaxStackSize() - s.getCount()) : 0;
            if (more <= 0) continue;
            mine.set(i, s.copyWithCount(s.getCount() + more));
            left -= more;
        }
        if (left > 0 && mine.size() < SongMatchRules.MOST_STACKS) {
            mine.add(from.copyWithCount(left));
            left = 0;
        }
        return left < before;
    }

    private static String name(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p == null ? "" : p.getGameProfile().getName();
    }

    private static void show(MinecraftServer server, Table t) {
        for (int i = 0; i < 2; i++) {
            ServerPlayer p = server.getPlayerList().getPlayer(t.who[i]);
            if (p != null && (i == 0 || t.joined)) Net.send(p, new SongPayloads.Table(t.at, t.who[1 - i], t.revision, t.joined, t.tune.ordinal(), !Wagers.owed(server, t.who[i]), side(server, t, i), side(server, t, 1 - i)));
        }
    }

    private static SongPayloads.Side side(MinecraftServer server, Table t, int i) {
        return new SongPayloads.Side(name(server, t.who[i]), t.dna[i], t.items.get(i).stream().map(ItemStack::copy).toList(), t.yes[i]);
    }

    /** The table is cleared. The other one is told who left, if anybody did. */
    private static void shut(MinecraftServer server, Table t, @Nullable ServerPlayer left) {
        tables.get().remove(t);
        for (int i = 0; i < 2; i++) {
            ServerPlayer p = server.getPlayerList().getPlayer(t.who[i]);
            if (p == null) continue;
            if (i == 0 || t.joined) Net.send(p, new SongPayloads.Shut());
            if (left != null && p != left) no(p, "they_left", left.getGameProfile().getName());
        }
    }

    // ---- playing ------------------------------------------------------------------------------------------------

    /** Both have accepted the same thing: what is staked is taken, and the song begins. */
    private static void begin(MinecraftServer server, Table t) {
        ServerPlayer a = server.getPlayerList().getPlayer(t.who[0]), b = server.getPlayerList().getPlayer(t.who[1]);
        if (!by(a, t.level, t.at, 0) || !by(b, t.level, t.at, 0) || !free(a) || !free(b)) {
            t.changed();
            show(server, t);
            for (ServerPlayer p : new ServerPlayer[]{a, b}) if (p != null) no(p, "both_near", SongMatchRules.RANGE);
            return;
        }
        UUID wager = null;
        Wagers.Stake as = t.stake(0), bs = t.stake(1);
        if (!as.nothing() || !bs.nothing()) {
            wager = UUID.randomUUID();
            if (!Wagers.take(wager, a, as, b, bs)) {
                t.changed();
                show(server, t);
                no(a, "not_there");
                no(b, "not_there");
                return;
            }
        }
        tables.get().remove(t);
        Match m = new Match(t, new String[]{a.getGameProfile().getName(), b.getGameProfile().getName()}, wager, t.level.random.nextLong(), server.overworld().getGameTime());
        matches.get().add(m);
        for (ServerPlayer p : new ServerPlayer[]{a, b}) {
            Net.send(p, new SongPayloads.Shut());
            Notify.bar(p, Notify.Tone.NEWS, "tribe.song_match.begins");
        }
        scores(server, m, 1);
    }

    /** How a player's call went, as their own game says. */
    public static void played(ServerPlayer p, long start, List<Beat> beats) {
        Match m = match(p.getUUID()).orElse(null);
        if (m == null || m.startAt == Songs.NONE || m.startAt != start) return;
        int side = m.side(p.getUUID());
        if (m.done[side] || !m.sent[side]) return;
        Pattern x = m.calls.get(m.call);
        // Nobody has played a bar that hasn't begun. Half the time is asked for, as a slow server's ticks are behind the players' clocks.
        if (p.server.overworld().getGameTime() - start < RhythmRules.callLength(x, x.level().step) / 2) return;
        m.done[side] = true;
        m.scores[side] = m.scores[side].with(x, x.level().step, beats);
    }

    private static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        for (Table t : List.copyOf(tables.get())) if (++t.age % 10 == 0) check(server, t);
        for (Match m : List.copyOf(matches.get())) step(server, m, now);
    }

    /** What is on the table must still be in the packs, and both players by the Totem. */
    private static void check(MinecraftServer server, Table t) {
        for (int i = 0; i < 2; i++) {
            ServerPlayer p = server.getPlayerList().getPlayer(t.who[i]);
            if (!by(p, t.level, t.at, SongMatchRules.SLACK) || !t.joined && t.age > SongMatchRules.INVITE_TICKS) {
                ServerPlayer o = server.getPlayerList().getPlayer(t.who[1 - i]);
                shut(server, t, null);
                for (ServerPlayer q : new ServerPlayer[]{p, o}) if (q != null) no(q, "off");
                return;
            }
            if (Wagers.has(p, t.dna[i], t.items.get(i))) continue;
            t.dna[i] = Math.min(t.dna[i], Evolution.get(p).dna());
            List<ItemStack> on = List.copyOf(t.items.get(i));
            t.items.get(i).removeIf(s -> !Wagers.has(p, 0, on.stream().filter(x -> ItemStack.isSameItemSameComponents(x, s)).toList()));
            t.changed();
            show(server, t);
        }
    }

    private static void step(MinecraftServer server, Match m, long now) {
        ServerPlayer[] p = {server.getPlayerList().getPlayer(m.who[0]), server.getPlayerList().getPlayer(m.who[1])};
        boolean[] here = {by(p[0], m.level, m.at, SongMatchRules.SLACK), by(p[1], m.level, m.at, SongMatchRules.SLACK)};
        if (m.startAt == Songs.NONE) {
            if (now < m.nextAt) return;
            if (!here[0] && !here[1]) {
                // One who fell and is on the way back must not lose their lead because the other steps away for a moment.
                if (now > m.nextAt + SongMatchRules.WAIT_TICKS) over(server, m, true);
                return;
            }
            m.startAt = now + 2; // a moment for the call to reach them
            for (int i = 0; i < 2; i++) {
                m.sent[i] = here[i];
                m.done[i] = false;
                if (here[i]) Net.send(p[i], message(m, i));
                else if (p[i] != null) no(p[i], "come_back");
            }
            return;
        }
        Pattern x = m.calls.get(m.call);
        int st = x.level().step, chief = RhythmRules.chiefStart(st), answer = RhythmRules.answerStart(x, st);
        long rel = now - m.startAt;
        // Whoever is near hears the call from the Totem; the two hear it on their own clocks.
        if (rel >= chief && rel < answer && (rel - chief) % st == 0) sound(m, x, (int) (rel - chief) / st);
        if (rel >= answer && rel % 10 == 0) for (int i = 0; i < 2; i++) if (m.sent[i] && here[i])
            m.level.sendParticles(ParticleTypes.NOTE, p[i].getX(), p[i].getY() + p[i].getBbHeight() + 0.4, p[i].getZ(), 1, 0.3, 0.1, 0.3, 1);
        boolean late = rel > RhythmRules.callLength(x, st) + SongMatchRules.MOST_DELAY / 50 + RhythmRules.RESULT_GRACE_TICKS;
        for (int i = 0; i < 2; i++) if (!m.done[i] && (late || !m.sent[i] && rel > RhythmRules.callLength(x, st) || p[i] == null)) {
            m.done[i] = true; // not here, or never answered: every note was missed
            m.scores[i] = m.scores[i].with(x, st, List.of());
        }
        if (!m.done[0] || !m.done[1]) return;
        m.call++;
        m.startAt = Songs.NONE;
        m.nextAt = now + RhythmRules.GAP_TICKS;
        if (m.call >= m.calls.size()) over(server, m, false);
        else scores(server, m, m.call + 1);
    }

    private static RhythmCallPayload message(Match m, int side) {
        Pattern x = m.calls.get(m.call);
        return new RhythmCallPayload(RhythmCallPayload.MATCH, m.names[1 - side], x, x.level().step, m.startAt, 0, m.call + 1, m.calls.size(), 0, 0, 0, 0, 0, 0, 0);
    }

    private static List<ServerPlayer> watching(Match m) {
        return m.level.players().stream().filter(p -> m.side(p.getUUID()) < 0 && p.blockPosition().closerThan(m.at, SongMatchRules.RANGE + SongMatchRules.SLACK)).toList();
    }

    private static void sound(Match m, Pattern x, int step) {
        for (Instrument i : x.at(step)) {
            var packet = new ClientboundSoundPacket(Holder.direct(Songs.soundOf(i)), SoundSource.RECORDS, m.at.getX() + 0.5, m.at.getY() + 1, m.at.getZ() + 0.5, x.volume(step, i) * 1.5f, x.pitch(step, i), 0);
            for (ServerPlayer w : watching(m)) w.connection.send(packet);
        }
        m.level.sendParticles(ParticleTypes.NOTE, m.at.getX() + 0.5, m.at.getY() + 2.6, m.at.getZ() + 0.5, 1, 0.3, 0.1, 0.3, 1);
    }

    /** Tells both, and whoever is near, how it stands. {@code call} 0: it is over. */
    private static void scores(MinecraftServer server, Match m, int call) {
        for (int i = 0; i < 2; i++) {
            ServerPlayer p = server.getPlayerList().getPlayer(m.who[i]);
            if (p != null) Net.send(p, new SongPayloads.Scores(true, m.names[i], m.names[1 - i], m.scores[i], m.scores[1 - i], call, m.calls.size(), m.tune.ordinal()));
        }
        for (ServerPlayer w : watching(m)) Net.send(w, new SongPayloads.Scores(false, m.names[0], m.names[1], m.scores[0], m.scores[1], call, m.calls.size(), m.tune.ordinal()));
    }

    /** The match is over: played to its end, or off because both have gone. */
    private static void over(MinecraftServer server, Match m, boolean off) {
        matches.get().remove(m);
        int won = off ? -1 : SongMatchRules.winner(m.scores[0], m.scores[1]);
        if (m.wager != null) Wagers.settle(server, m.wager, won < 0 ? null : m.who[won]);
        scores(server, m, 0);
        for (int i = 0; i < 2; i++) {
            ServerPlayer p = server.getPlayerList().getPlayer(m.who[i]);
            if (p == null) continue;
            Net.send(p, new RhythmEndPayload(0));
            if (off) { no(p, "off"); continue; }
            int dna = 0;
            List<ItemStack> items = new ArrayList<>();
            for (int k = 0; k < 2; k++) if (won == i || won < 0 && k == i) {
                dna += m.stakes.get(k).dna();
                m.stakes.get(k).items().forEach(s -> items.add(s.copy()));
            }
            Net.send(p, new SongPayloads.Over(m.at, won < 0 ? 0 : won == i ? 1 : -1, m.who[1 - i], m.names[1 - i], m.scores[i], m.scores[1 - i], dna, items, m.wager != null));
        }
        if (off) return;
        for (ServerPlayer w : watching(m)) {
            if (won < 0) Notify.news(w, Notify.Tone.NEWS, "tribe.song_match.tie_seen", m.names[0], m.names[1], m.scores[0].total());
            else Notify.news(w, Notify.Tone.NEWS, "tribe.song_match.won_seen", m.names[won], m.names[1 - won], m.scores[won].total(), m.scores[1 - won].total());
        }
    }

    // ---- peace while they play ----------------------------------------------------------------------------------

    /** In a match and by its Totem: walking off with one is no shield. */
    private static boolean atMatch(ServerPlayer p) { return match(p.getUUID()).filter(m -> by(p, m.level, m.at, SongMatchRules.SLACK)).isPresent(); }

    /** Whether {@code by}'s blow on this player doesn't count, because one of the two is in a match: a player's, or their creature's. */
    static boolean spared(ServerPlayer p, @Nullable Entity by) {
        UUID who = by instanceof Player q ? q.getUUID() : by instanceof OwnableEntity o ? o.getOwnerUUID() : null;
        return who != null && !who.equals(p.getUUID()) && (atMatch(p) || by instanceof ServerPlayer q && atMatch(q));
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    /** For tests: the revision of the table a player is at, or -1. */
    public static int forTestsRevision(UUID player) { return table(player).map(t -> t.revision).orElse(-1); }

    /** For tests: what a player has put on the table. */
    public static Wagers.Stake forTestsStake(UUID player) { return table(player).map(t -> t.stake(t.side(player))).orElseThrow(); }

    /** For tests: whether a side has accepted. */
    public static boolean forTestsYes(UUID player) { return table(player).filter(t -> t.yes[t.side(player)]).isPresent(); }

    /** For tests: the next call begins now, with its bars already played, for whoever is here. False if the match is over. */
    public static boolean forTestsCall(MinecraftServer server, UUID player) {
        Match m = match(player).orElse(null);
        if (m == null) return false;
        long now = server.overworld().getGameTime();
        m.nextAt = now;
        step(server, m, now);
        if (!matches.get().contains(m)) return false;
        Pattern x = m.calls.get(m.call);
        m.startAt = now - RhythmRules.callLength(x, x.level().step) - 1000; // so late that no answer is an answer too
        return true;
    }

    /** For tests: the next call should have begun this many ticks ago. */
    public static void forTestsWait(MinecraftServer server, UUID player, int ticks) {
        Match m = match(player).orElseThrow();
        long now = server.overworld().getGameTime();
        m.nextAt = now - ticks;
        step(server, m, now);
    }

    /** For tests: a player answers the call that is on, every note {@code offsetMs} from its time. */
    public static void forTestsPlay(ServerPlayer p, int offsetMs) {
        Match m = match(p.getUUID()).orElseThrow();
        List<Beat> beats = new ArrayList<>();
        for (int i = 0; i < m.calls.get(m.call).noteCount(); i++) beats.add(new Beat(i, offsetMs));
        played(p, m.startAt, beats);
    }

    /** For tests: the call that is on is over for whoever has answered or isn't here. */
    public static void forTestsStep(MinecraftServer server, UUID player) {
        match(player).ifPresent(m -> step(server, m, server.overworld().getGameTime()));
    }

    public static int forTestsScore(UUID player) { return match(player).map(m -> m.scores[m.side(player)].total()).orElse(-1); }
}
