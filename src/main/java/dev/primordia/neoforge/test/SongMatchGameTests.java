package dev.primordia.neoforge.test;

import dev.primordia.core.tribe.SongMatchRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.network.SongPayloads.Act;
import dev.primordia.neoforge.tribe.SongMatches;
import dev.primordia.neoforge.tribe.Wagers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.BiConsumer;

/** Song matches between players and what is staked on them (docs/song-match.md): whatever happens, everything is there once. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class SongMatchGameTests {
    private SongMatchGameTests() {}

    private static final int DNA = 500;

    /** Two players at the first one's Totem with 500 DNA each: ten diamonds on one, a named sword and twenty bread on the other. */
    private static void two(GameTestHelper helper, BiConsumer<ServerPlayer, ServerPlayer> test) {
        ServerPlayer p = TestPlayers.mock(helper), q = TestPlayers.mock(helper);
        var tribe = TownGameTests.chief(helper, p);
        MinecraftServer server = p.server;
        try {
            q.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            q.moveTo(p.position());
            dev.primordia.neoforge.entity.NestBlock.hatch(q);
            Evolution.set(q, Evolution.get(p));
            for (ServerPlayer x : new ServerPlayer[]{p, q}) {
                x.getInventory().clearContent();
                Evolution.set(x, Evolution.get(x).withDna(DNA));
            }
            p.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 10));
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Old Tooth"));
            sword.setDamageValue(7);
            q.getInventory().setItem(3, sword);
            q.getInventory().setItem(20, new ItemStack(Items.BREAD, 20));
            test.accept(p, q);
        } finally {
            SongMatches.reset();
            for (ServerPlayer x : new ServerPlayer[]{p, q}) {
                Wagers.forTestsForget(server, x.getUUID());
                ServerPlayer now = server.getPlayerList().getPlayer(x.getUUID());
                if (now != null && now != x) server.getPlayerList().remove(now);
            }
            TownGameTests.cleanUp(helper, tribe);
        }
        helper.succeed();
    }

    private static int count(ServerPlayer p, Item item) { return p.getInventory().countItem(item); }

    private static int slot(ServerPlayer p, Item item) {
        for (int i = 0; i < SongMatchRules.PACK_SLOTS; i++) if (p.getInventory().getItem(i).is(item)) return i;
        return -1;
    }

    private static int dna(ServerPlayer p) { return Evolution.get(p).dna(); }

    private static void yes(ServerPlayer p) { SongMatches.act(p, Act.YES, SongMatches.forTestsRevision(p.getUUID()), 0); }

    /** Six diamonds and 100 DNA against the sword and 50 DNA, both accepted. */
    private static void begin(GameTestHelper helper, ServerPlayer p, ServerPlayer q) {
        helper.assertTrue(SongMatches.invite(p, q.getUUID()) && SongMatches.join(q), "Asked and joined");
        SongMatches.act(p, Act.PUT, slot(p, Items.DIAMOND), 6);
        SongMatches.act(p, Act.DNA, 100, 0);
        SongMatches.act(q, Act.PUT, slot(q, Items.IRON_SWORD), 1);
        SongMatches.act(q, Act.DNA, 50, 0);
        helper.assertTrue(count(p, Items.DIAMOND) == 10 && dna(p) == DNA, "Nothing leaves a pack before both accept");
        yes(p);
        yes(q);
        helper.assertTrue(SongMatches.playing(p.getUUID()) && SongMatches.playing(q.getUUID()), "The match is on");
        holds(helper, p, 4, 0, DNA - 100, "staked");
        holds(helper, q, 0, 0, DNA - 50, "staked");
        SaveCorpusWriter.snapshot(p.server); // no-op unless writing the save corpus
    }

    private static void holds(GameTestHelper helper, ServerPlayer p, int diamonds, int swords, int dna, String when) {
        helper.assertTrue(count(p, Items.DIAMOND) == diamonds && count(p, Items.IRON_SWORD) == swords && dna(p) == dna,
                when + ": " + count(p, Items.DIAMOND) + " diamonds, " + count(p, Items.IRON_SWORD) + " swords, " + dna(p) + " DNA, not " + diamonds + ", " + swords + ", " + dna);
    }

    /** Every call to the end, each side this far off the beat, or -1 for not answering. */
    private static void play(ServerPlayer p, ServerPlayer q, int pMs, int qMs) {
        for (int i = 0; i < 100 && SongMatches.forTestsCall(p.server, p.getUUID()); i++) {
            if (pMs >= 0) SongMatches.forTestsPlay(p, pMs);
            if (qMs >= 0) SongMatches.forTestsPlay(q, qMs);
            SongMatches.forTestsStep(p.server, p.getUUID());
        }
    }

    /** The same player, back from their file. */
    private static ServerPlayer back(ServerPlayer gone) {
        var server = gone.server;
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(gone.getGameProfile(), false);
        ServerPlayer p = new ServerPlayer(server, gone.serverLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        return p;
    }

    /** The server stops and starts: what was in memory is gone, the store is read back. */
    private static void restart(MinecraftServer server) {
        SongMatches.reset();
        WorldStoreGameTests.reload(server, Wagers.KIND);
        Wagers.forTestsOpened(server);
    }

    /** Any change takes both yeses back, a yes to what has changed since is none, and nobody stakes what they don't have. */
    @GameTest(template = "floor", batch = "song_match")
    public static void bothAcceptTheSameThing(GameTestHelper helper) {
        two(helper, (p, q) -> {
            helper.assertTrue(SongMatches.invite(p, q.getUUID()) && SongMatches.invited(q), "Asked");
            SongMatches.act(q, Act.DNA, 10, 0);
            yes(p);
            helper.assertFalse(SongMatches.forTestsYes(p.getUUID()), "No accepting before the other has joined");
            SongMatches.join(q);
            SongMatches.act(p, Act.PUT, 0, 64);
            SongMatches.act(p, Act.PUT, 0, 64);
            SongMatches.act(p, Act.DNA, 99999, 0);
            var side = SongMatches.forTestsStake(p.getUUID());
            helper.assertTrue(side.dna() == DNA && side.items().size() == 1 && side.items().getFirst().getCount() == 10, "Never more than they carry: " + side);
            int seen = SongMatches.forTestsRevision(q.getUUID());
            yes(p);
            SongMatches.act(q, Act.PUT, 20, 5);
            helper.assertFalse(SongMatches.forTestsYes(p.getUUID()), "A change takes the yes back");
            SongMatches.act(q, Act.YES, seen, 0);
            helper.assertFalse(SongMatches.forTestsYes(q.getUUID()), "A yes to the old table is none");
            yes(q);
            SongMatches.act(p, Act.BACK, 0, 1);
            helper.assertFalse(SongMatches.forTestsYes(q.getUUID()), "Taking back is a change too");
            yes(q);
            SongMatches.act(q, Act.TUNE, 2, 0);
            helper.assertFalse(SongMatches.forTestsYes(q.getUUID()), "And so is another song");
            // Thrown away behind the table's back, in the same tick as the last yes.
            yes(p);
            p.getInventory().setItem(0, ItemStack.EMPTY);
            yes(q);
            helper.assertFalse(SongMatches.playing(p.getUUID()), "No match for what isn't there");
            helper.assertTrue(count(q, Items.BREAD) == 20 && dna(q) == DNA && dna(p) == DNA && !Wagers.owed(p.server, q.getUUID()), "And nothing taken");
            SongMatches.act(q, Act.LEAVE, 0, 0);
            helper.assertTrue(SongMatches.forTestsRevision(p.getUUID()) < 0, "Leaving ends it");
        });
    }

    /** The higher score takes both sides, with the things as they were. */
    @GameTest(template = "floor", batch = "song_match")
    public static void theHigherScoreTakesBoth(GameTestHelper helper) {
        two(helper, (p, q) -> {
            begin(helper, p, q);
            helper.assertFalse(SongMatches.invite(p, q.getUUID()), "One match at a time");
            SongMatches.practise(p);
            helper.assertFalse(dev.primordia.neoforge.tribe.RivalMusic.forTestsPlaying(p.getUUID()), "No other song");
            float health = p.getHealth();
            TestPlayers.ready(p);
            p.hurt(p.damageSources().playerAttack(q), 4);
            helper.assertTrue(p.getHealth() == health, "Nobody is hurt by a player in a match");
            play(p, q, 0, 90);
            helper.assertFalse(SongMatches.playing(p.getUUID()), "Over");
            holds(helper, p, 10, 1, DNA + 50, "won");
            holds(helper, q, 0, 0, DNA - 50, "lost");
            ItemStack sword = p.getInventory().items.stream().filter(s -> s.is(Items.IRON_SWORD)).findFirst().orElseThrow();
            helper.assertTrue(sword.getDamageValue() == 7 && sword.getHoverName().getString().equals("Old Tooth"), "The very sword");
            helper.assertFalse(Wagers.owed(p.server, p.getUUID()) || Wagers.owed(p.server, q.getUUID()), "Nothing is held any more");
        });
    }

    @GameTest(template = "floor", batch = "song_match")
    public static void aTieGivesBackAndFunCostsNothing(GameTestHelper helper) {
        two(helper, (p, q) -> {
            begin(helper, p, q);
            play(p, q, 0, 0);
            holds(helper, p, 10, 0, DNA, "tie");
            holds(helper, q, 0, 1, DNA, "tie");
            helper.assertTrue(SongMatches.invite(q, p.getUUID()) && SongMatches.join(p), "Again, for fun");
            yes(p);
            yes(q);
            helper.assertTrue(SongMatches.playing(p.getUUID()) && !Wagers.owed(p.server, p.getUUID()), "Nothing staked, nothing held");
            play(p, q, 0, -1);
            holds(helper, p, 10, 0, DNA, "fun");
            holds(helper, q, 0, 1, DNA, "fun");
        });
    }

    /** One leaves the game in the middle: the other plays on. Whoever wins, what is theirs waits for them. */
    @GameTest(template = "floor", batch = "song_match")
    public static void leavingTheGameLosesNothing(GameTestHelper helper) {
        two(helper, (p, q) -> {
            var server = p.server;
            begin(helper, p, q);
            SongMatches.forTestsCall(server, p.getUUID());
            SongMatches.forTestsPlay(p, 0);
            SongMatches.forTestsPlay(q, 90);
            SongMatches.forTestsStep(server, p.getUUID());
            helper.assertTrue(SongMatches.forTestsScore(p.getUUID()) > SongMatches.forTestsScore(q.getUUID()), "Ahead");
            server.getPlayerList().remove(p);
            for (int i = 0; i < 100 && SongMatches.forTestsCall(server, q.getUUID()); i++) SongMatches.forTestsStep(server, q.getUUID());
            helper.assertFalse(SongMatches.playing(q.getUUID()), "Over without them");
            holds(helper, q, 0, 0, DNA - 50, "lost to one who left");
            helper.assertTrue(Wagers.owed(server, p.getUUID()), "It waits for the winner");
            restart(server);
            ServerPlayer again = back(p);
            Wagers.forTestsPay(again);
            holds(helper, again, 10, 1, DNA + 50, "the winner is back");
            Wagers.forTestsPay(again);
            holds(helper, again, 10, 1, DNA + 50, "paid once");
        });
    }

    /** Both gone, or the world closed in the middle: everybody has their own back. */
    @GameTest(template = "floor", batch = "song_match")
    public static void aRestartGivesEverybodyTheirOwn(GameTestHelper helper) {
        two(helper, (p, q) -> {
            var server = p.server;
            begin(helper, p, q);
            server.getPlayerList().remove(q);
            restart(server);
            Wagers.forTestsPay(p);
            holds(helper, p, 10, 0, DNA, "after the restart");
            ServerPlayer again = back(q);
            helper.assertTrue(count(again, Items.IRON_SWORD) == 0, "Their file is from after the stakes were taken");
            Wagers.forTestsPay(again);
            holds(helper, again, 0, 1, DNA, "back after the restart");
            helper.assertFalse(Wagers.owed(server, p.getUUID()) || Wagers.owed(server, again.getUUID()), "Nothing is held any more");
        });
    }

    /** Both step away for a moment: whoever leads keeps the lead. Only a minute without either ends it. */
    @GameTest(template = "floor", batch = "song_match")
    public static void bothAwayForAMomentEndsNothing(GameTestHelper helper) {
        two(helper, (p, q) -> {
            begin(helper, p, q);
            SongMatches.forTestsCall(p.server, p.getUUID());
            SongMatches.forTestsPlay(p, 0);
            SongMatches.forTestsPlay(q, 90);
            SongMatches.forTestsStep(p.server, p.getUUID());
            var home = p.position();
            p.moveTo(home.add(100, 0, 0));
            q.moveTo(home.add(100, 0, 0));
            SongMatches.forTestsWait(p.server, p.getUUID(), 20);
            helper.assertTrue(SongMatches.playing(p.getUUID()) && Wagers.owed(p.server, p.getUUID()), "It waits for them");
            p.moveTo(home);
            for (int i = 0; i < 100 && SongMatches.forTestsCall(p.server, p.getUUID()); i++) SongMatches.forTestsStep(p.server, p.getUUID());
            holds(helper, p, 10, 1, DNA + 50, "the leader came back");
            q.moveTo(home);
            ItemStack bread = q.getInventory().getItem(20);
            helper.assertTrue(SongMatches.invite(q, p.getUUID()) && SongMatches.join(p), "Again");
            SongMatches.act(q, Act.PUT, 20, 20);
            yes(p);
            yes(q);
            helper.assertTrue(count(q, Items.BREAD) == 0 && bread.isEmpty(), "Staked");
            p.moveTo(home.add(100, 0, 0));
            q.moveTo(home.add(100, 0, 0));
            SongMatches.forTestsWait(p.server, p.getUUID(), SongMatchRules.WAIT_TICKS + 20);
            helper.assertTrue(!SongMatches.playing(p.getUUID()) && count(q, Items.BREAD) == 20 && count(p, Items.BREAD) == 0, "Off, and everybody has their own");
        });
    }

    /** A crash can leave files from different moments. Neither way is anything there twice. */
    @GameTest(template = "floor", batch = "song_match")
    public static void aCrashCopiesNothing(GameTestHelper helper) {
        two(helper, (p, q) -> {
            var server = p.server;
            CompoundTag before = p.saveWithoutId(new CompoundTag());
            begin(helper, p, q);
            // The store knows of the match, but the player's file is from before it.
            old(p, before);
            restart(server);
            Wagers.forTestsPay(p);
            holds(helper, p, 10, 0, DNA, "never taken, so not given");
            Wagers.forTestsPay(q);
            holds(helper, q, 0, 1, DNA, "the other one's was taken");

            // Paid and saved, but the store's file is from before it was forgotten.
            begin(helper, p, q);
            CompoundTag store = Wagers.KIND.get(server).save(new CompoundTag(), server.registryAccess());
            play(p, q, 0, 90);
            holds(helper, p, 10, 1, DNA + 50, "won");
            server.overworld().getDataStorage().set(Wagers.NAME, Wagers.FACTORY.deserializer().apply(settled(store, p), server.registryAccess()));
            Wagers.forTestsPay(p);
            holds(helper, p, 10, 1, DNA + 50, "had it already");
        });
    }

    private static void old(ServerPlayer p, CompoundTag file) {
        for (String k : java.util.List.copyOf(p.getPersistentData().getAllKeys())) p.getPersistentData().remove(k);
        p.load(file);
    }

    /** The store as it was written when the match was won, before anybody was paid. */
    private static CompoundTag settled(CompoundTag open, ServerPlayer winner) {
        return Wagers.forTestsSettled(open, winner.getUUID(), winner.registryAccess());
    }

    /** No room, or no legs to stand on: it waits, and comes once. */
    @GameTest(template = "floor", batch = "song_match")
    public static void aFullPackAndADeathWait(GameTestHelper helper) {
        two(helper, (p, q) -> {
            var server = p.server;
            begin(helper, p, q);
            for (int i = 0; i < SongMatchRules.PACK_SLOTS; i++) if (p.getInventory().getItem(i).isEmpty()) p.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            play(p, q, 0, 90);
            holds(helper, p, 10, 0, DNA + 50, "what fits is given");
            helper.assertTrue(Wagers.owed(server, p.getUUID()), "The sword waits");
            SaveCorpusWriter.snapshot(p.server); // no-op unless writing the save corpus
            helper.assertTrue(SongMatches.invite(p, q.getUUID()) && SongMatches.join(q), "They can play on");
            SongMatches.act(p, Act.PUT, 0, 5);
            helper.assertTrue(SongMatches.forTestsStake(p.getUUID()).nothing(), "But not stake while something waits");
            SongMatches.act(p, Act.LEAVE, 0, 0);
            restart(server);
            p.setHealth(0);
            p.getInventory().setItem(5, ItemStack.EMPTY);
            Wagers.forTestsPay(p);
            holds(helper, p, 10, 0, DNA + 50, "not to the dead");
            p.setHealth(10);
            Wagers.forTestsPay(p);
            Wagers.forTestsPay(p);
            holds(helper, p, 10, 1, DNA + 50, "once there is room");
        });
    }
}
