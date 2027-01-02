package dev.primordia.neoforge.test;

import dev.primordia.core.civ.Town;
import dev.primordia.core.contest.BodyClass;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.contest.GuestRules;
import dev.primordia.core.contest.RingSide;
import dev.primordia.core.contest.TrialRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.ShareCode;
import dev.primordia.core.journal.Catalogue;
import dev.primordia.core.journal.Catalogue.Shared;
import dev.primordia.core.people.Contest;
import dev.primordia.core.people.WayOfLife;
import dev.primordia.core.tribe.JobBodies;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.arena.Scene;
import dev.primordia.neoforge.arena.Scenes;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.contest.Champions;
import dev.primordia.neoforge.contest.ColosseumFights;
import dev.primordia.neoforge.contest.Trials;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.JobBodyData;
import dev.primordia.neoforge.util.Notices;
import dev.primordia.neoforge.voyage.Adventures;
import dev.primordia.neoforge.voyage.Catalogues;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static dev.primordia.neoforge.test.ContestKindGameTests.blow;
import static dev.primordia.neoforge.test.ContestKindGameTests.held;
import static dev.primordia.neoforge.test.ContestKindGameTests.home;
import static dev.primordia.neoforge.test.ContestKindGameTests.liked;
import static dev.primordia.neoforge.test.ContestKindGameTests.near;
import static dev.primordia.neoforge.test.ContestKindGameTests.survivor;
import static dev.primordia.neoforge.test.ContestKindGameTests.there;

/** Who else may be in a championship (docs/championships.md): a hero in the player's place, and other players' creatures as guests. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ChampionshipEntrantGameTests {
    private ChampionshipEntrantGameTests() {}

    /** A player with a town of their own, by the colosseum keeper of a city. */
    private record Chief(ServerPlayer p, dev.primordia.core.tribe.Tribe tribe, Town town) {
        static Chief of(GameTestHelper helper, String town) {
            ServerPlayer p = TestPlayers.survival(helper);
            var tribe = TownGameTests.chief(helper, p);
            Stages.completeCurrent(p);
            Town t = Towns.found(p, TownGameTests.hall(helper, p), town).orElseThrow();
            TestPlayers.ready(p);
            Forms.set(p, Optional.of(starter()));
            return new Chief(p, tribe, t);
        }

        /** One of their companions, a hero now and beside them. */
        CreatureEntity hero(GameTestHelper helper, Genome body) {
            CreatureEntity c = HeroGameTests.companion(helper, p);
            c.setGenome(body);
            helper.assertTrue(Heroes.name(p, c), "A hero");
            c.teleportTo(p.getX(), p.getY(), p.getZ());
            c.setHealth(c.getMaxHealth() * .5f);
            return c;
        }

        /** Whether this many of their heroes are beside them: ground that was only just walked on shows nobody at first. */
        boolean beside(int heroes) {
            if (Heroes.with(p).size() == heroes) return true;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000); // a test server ticks faster than ground is read
            return false;
        }

        void gone(GameTestHelper helper, ContestKindGameTests.Held h) {
            if (!home(p)) Scenes.leaves(p);
            for (var x : Heroes.owned(p.server, p.getUUID())) {
                Heroes.dismiss(p.server, x.id());
                if (p.server.overworld().getEntity(x.id()) instanceof CreatureEntity c) c.discard();
            }
            h.gone();
            RivalActs.Data.get(p.server).forget(h.city().id());
            RivalCityData.get(p.server).forgetCity(h.city().id());
            TownGameTests.cleanUp(helper, tribe);
        }
    }

    private static Genome starter() { return Presets.ALL.get("starter").apply(UUID.randomUUID()); }

    /** A blow that nobody can turn aside. */
    private static void strike(LivingEntity by, CreatureEntity at, float amount) {
        at.invulnerableTime = 0;
        at.hurt(new DamageSource(by.damageSources().mobAttack(by).typeHolder(), null, by), amount);
    }

    /** What a player reads of something that was sent to them, in the chat or by the edge of the screen; or else what kind of thing it was. */
    private static String line(Object sent) {
        if (sent instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket c) return c.content().getString();
        return sent instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket x ? x.payload() instanceof dev.primordia.neoforge.network.NotifyToastPayload t ? t.detail().getString() : x.payload().type().id().getPath() : sent.getClass().getSimpleName();
    }

    private static String name(ServerPlayer p, CreatureEntity c) { return Heroes.get(p.server, c.getUUID()).orElseThrow().name(); }

    // ---- a hero in your place -----------------------------------------------------------------------------------------

    /** A hero wins the championship for the player, who sits in the seats meanwhile, can neither strike nor be struck there, and has everything a champion has. */
    @GameTest(template = "floor", batch = "championship_hero_wins", timeoutTicks = 12_000)
    public static void aHeroWinsTheChampionshipForThePlayer(GameTestHelper helper) {
        Chief me = Chief.of(helper, "Sendhold");
        ServerPlayer p = me.p;
        MinecraftServer server = p.server;
        var h = held(helper, p, 90_000, WayOfLife.PACK);
        CreatureEntity sent = me.hero(helper, starter()), other = me.hero(helper, starter());
        String name = name(p, sent), second = name(p, other);
        Money.earn(p, 100, "test");
        int had = Money.balance(p), steps = Adventures.forTestsSteps(p), thought = liked(server, h.city(), me.town);
        var prize = h.open().prize();
        float health = sent.getHealth(), most = sent.getMaxHealth();
        double attack = sent.getAttributeValue(Attributes.ATTACK_DAMAGE);
        int[] rounds = {0}, looked = {0};
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0]) return;
            if (rounds[0] == 0) {
                if (!me.beside(2)) return;
                Map<UUID, net.minecraft.network.chat.Component> choices = ColosseumFights.forTestsChoices(p, h.city());
                helper.assertTrue(choices.keySet().equals(java.util.Set.of(p.getUUID(), sent.getUUID(), other.getUUID())) && choices.values().stream().noneMatch(x -> x.getString().isBlank()), "Themselves or either hero, each with a line: " + choices);
                helper.assertTrue(!ColosseumFights.fight(p, h.city().id(), 0, Optional.of(UUID.randomUUID())) && !ColosseumFights.fought(p), "Nobody who isn't a hero of theirs");
                helper.assertTrue(ColosseumFights.fight(p, h.city().id(), 50, Optional.of(sent.getUUID())), "Sent");
                helper.assertTrue(Money.balance(p) == had - 50, "The bet is paid");
                rounds[0] = 1;
                return;
            }
            if (!there(p)) return;
            if (ColosseumFights.waits(p)) {
                helper.assertTrue(!Scenes.watches(p), "Down on the sand between two rounds");
                helper.assertTrue(ColosseumFights.fight(p, h.city().id(), 0), "On to the next");
                rounds[0]++;
                return;
            }
            ColosseumFights.forTestsHurry(p);
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            CreatureEntity c = ColosseumFights.forTestsHero(p).orElse(null);
            if (c == null || foes.isEmpty()) return;
            helper.assertTrue(Scenes.watches(p), "In a seat while the match is on");
            if (looked[0]++ == 0) {
                helper.assertTrue(c != sent && c.getName().getString().equals(name) && c.ringSide().ours(), "The hero is there, in blue: " + c.getName().getString());
                helper.assertTrue(near(c.getMaxHealth(), most) && near((float) c.getAttributeValue(Attributes.ATTACK_DAMAGE), attack) && c.getHealth() == c.getMaxHealth(), "With the strength they have, and whole: " + c.getHealth() + " of " + c.getMaxHealth() + ", " + most);
                List<Fighter> in = ColosseumFights.forTestsEntered(p).orElseThrow().rivals();
                helper.assertTrue(in.size() == Championship.FIGHTERS - 1 && in.stream().noneMatch(f -> f.name().equals(name)) && in.stream().filter(f -> f.name().equals(second)).count() == 1, "In the player's place only, and the other hero in a soldier's");
                CreatureEntity foe = foes.getFirst();
                float was = foe.getHealth(), mine = p.getHealth();
                blow(p, foe, 1000);
                blow(foe, p, 5);
                helper.assertTrue(foe.getHealth() == was && foe.isAlive() && ColosseumFights.foes(p).contains(foe) && p.getHealth() == mine, "Whoever sits there can neither strike nor be struck");
            }
            c.setHealth(c.getMaxHealth());
            strike(c, foes.getFirst(), 1000);
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rounds[0] == Championship.ROUNDS && !ColosseumFights.fought(p), "Every round: " + rounds[0])).thenExecute(() -> {
            done[0] = true;
            if (!home(p)) Scenes.leaves(p);
            helper.assertTrue(home(p), "Home");
        }).thenWaitUntil(() -> helper.assertTrue(me.beside(2), "Both heroes are by them again")).thenExecute(() -> {
            try {
                var won = Weapons.book(server, p.getUUID()).weapons();
                helper.assertTrue(won.size() == 1 && won.getFirst().design().equals(prize.design()) && won.getFirst().quality() == prize.quality(), "The prize is the player's: " + won);
                helper.assertTrue(Money.balance(p) == had - 50 + ColosseumRules.pays(50, 0, 0), "And what the bet pays: " + Money.balance(p));
                helper.assertTrue(Adventures.forTestsSteps(p) == steps + 1, "A step to a part of theirs: " + (Adventures.forTestsSteps(p) - steps));
                helper.assertTrue(Champions.is(server, p.getUUID(), WayOfLife.PACK), "Champion of this people");
                helper.assertTrue(liked(server, h.city(), me.town) >= thought + ColosseumRules.INFLUENCE / 2, "The Influence: " + liked(server, h.city(), me.town));
                helper.assertTrue(server.overworld().getEntity(sent.getUUID()) instanceof CreatureEntity c && c.isAlive() && !c.isDowned() && c.getHealth() >= health, "The hero is as well as before");
                helper.assertTrue(Heroes.get(server, sent.getUUID()).isPresent(), "And a hero still");
            } finally {
                me.gone(helper, h);
            }
        }).thenSucceed();
    }

    /** A hero who is beaten has lost it for the player, and nobody is hurt by it. Nor does anybody else enter in their place. */
    @GameTest(template = "floor", batch = "championship_hero_loses", timeoutTicks = 6000)
    public static void aHeroWhoIsBeatenLosesTheChampionship(GameTestHelper helper) {
        Chief me = Chief.of(helper, "Losehold");
        ServerPlayer p = me.p;
        var h = held(helper, p, 93_000, WayOfLife.PACK);
        CreatureEntity sent = me.hero(helper, starter());
        float health = sent.getHealth();
        Money.earn(p, 100, "test");
        int had = Money.balance(p);
        boolean[] fell = {false}, went = {false};
        helper.onEachTick(() -> {
            if (!went[0] && me.beside(1)) {
                went[0] = true;
                helper.assertTrue(ColosseumFights.fight(p, h.city().id(), 40, Optional.of(sent.getUUID())), "Sent");
            }
            if (!went[0] || fell[0] && !ColosseumFights.fought(p) || !there(p)) return;
            ColosseumFights.forTestsHurry(p);
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            if (foes.isEmpty()) return;
            // everybody on the blue side yields, the hero first
            ColosseumFights.forTestsHero(p).ifPresent(c -> strike(foes.getFirst(), c, 1000));
            for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(150), c -> c.ringSide().ours())) strike(foes.getFirst(), c, 1000);
            fell[0] = true;
        });
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(fell[0] && !ColosseumFights.fought(p), "Lost");
            if (!home(p)) Scenes.leaves(p);
            helper.assertTrue(home(p) && me.beside(1), "Home, and the hero is by them");
        }).thenExecute(() -> {
            try {
                helper.assertTrue(ColosseumFights.open(p.server, h.city().id()).isEmpty() && !ColosseumFights.fight(p, h.city().id(), 0), "It is over for the player");
                helper.assertTrue(Weapons.book(p.server, p.getUUID()).weapons().isEmpty() && Money.balance(p) == had - 40 && !Champions.is(p.server, p.getUUID(), WayOfLife.PACK), "No prize, no bet and no champion");
                helper.assertTrue(p.isAlive() && !Forms.isDowned(p), "The player is well");
                helper.assertTrue(p.server.overworld().getEntity(sent.getUUID()) instanceof CreatureEntity c && c.isAlive() && !c.isDowned() && c.getHealth() >= health, "And so is the hero");
            } finally {
                me.gone(helper, h);
            }
        }).thenSucceed();
    }

    /** In a race the hero flies the gates by themselves. If they are the player's hero no more it is lost, as it is when the player leaves. */
    @GameTest(template = "floor", batch = "championship_hero_race", timeoutTicks = 12_000)
    public static void aHeroRacesAndIsLostWithThePlayersLeave(GameTestHelper helper) {
        Chief me = Chief.of(helper, "Flyhold");
        ServerPlayer p = me.p;
        var h = held(helper, p, 96_000, WayOfLife.WING);
        helper.assertTrue(h.open().contest() == Contest.AIR_COURSE, "The air course");
        CreatureEntity sent = me.hero(helper, ContestKindGameTests.of(WayOfLife.WING));
        int[] stage = {0};
        Vec3[] from = {null};
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(me.beside(1), "The hero is by them")).thenExecute(() -> {
            helper.assertTrue(ColosseumFights.fight(p, h.city().id(), 0, Optional.of(sent.getUUID())), "Sent");
        }).thenWaitUntil(() -> {
            if (there(p)) ColosseumFights.forTestsHurry(p);
            CreatureEntity c = ColosseumFights.forTestsHero(p).orElse(null);
            if (from[0] == null && c != null && !ColosseumFights.foes(p).isEmpty()) from[0] = c.position();
            helper.assertTrue(from[0] != null && c != null && Scenes.watches(p) && c.position().distanceTo(from[0]) > 12, "They race, and the player looks on");
        }).thenExecute(() -> {
            Heroes.dismiss(p.server, sent.getUUID());
        }).thenWaitUntil(() -> helper.assertTrue(!ColosseumFights.fought(p), "A hero no more, and it is lost")).thenExecute(() -> {
            if (!home(p)) Scenes.leaves(p);
            helper.assertTrue(ColosseumFights.open(p.server, h.city().id()).isEmpty(), "With one try");
            ColosseumFights.openNow(p.server, h.city()).orElseThrow();
        }).thenWaitUntil(() -> {
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
            helper.assertTrue(p.server.overworld().getEntity(sent.getUUID()) instanceof CreatureEntity c && Heroes.name(p, c), "A hero again");
        }).thenWaitUntil(() -> {
            if (stage[0] == 0 && home(p) && ColosseumFights.fight(p, h.city().id(), 0, Optional.of(sent.getUUID()))) stage[0] = 1;
            helper.assertTrue(stage[0] == 1 && there(p) && Scenes.watches(p), "Sent again");
        }).thenExecute(() -> {
            try {
                Scenes.leaves(p); // what the key does
                helper.assertTrue(!ColosseumFights.fought(p) && home(p) && ColosseumFights.open(p.server, h.city().id()).isEmpty(), "Whoever leaves their seat has lost it");
            } finally {
                me.gone(helper, h);
            }
        }).thenSucceed();
    }

    // ---- guests -------------------------------------------------------------------------------------------------------

    /**
     * Another player's Fighter takes a soldier's place, if their town has met the city: with its own body and its owner's name, as strong as the rules shape
     * it and held back by its class. Its owner hears how it did, also if they weren't there, and their town has Influence for the last round. Never in their own.
     */
    @GameTest(template = "floor", batch = "championship_guest", timeoutTicks = 12_000)
    public static void anotherPlayersFighterComesAsAGuest(GameTestHelper helper) {
        Chief owner = Chief.of(helper, "Guesthold");
        ServerPlayer q = owner.p, p = survivor(helper);
        MinecraftServer server = p.server;
        var h = held(helper, p, 99_000, WayOfLife.PACK);
        UUID kind = Forms.get(q).speciesId().orElseThrow();
        Genome fighter = ContestKindGameTests.heavy();
        JobBodyData.get(server).forTestsPut(owner.tribe.id(), JobBodies.NONE.with(JobBodies.Plan.FIGHTER, fighter));
        ColosseumFights.forTestsKept(server, h.city().id(), Optional.of(BodyClass.LIGHT));
        helper.assertTrue(ColosseumFights.forTestsWould(p, h.city()).orElseThrow().getKey().guests().isEmpty(), "Not before their town has met the city");
        var cities = RivalCityData.get(server);
        cities.put(cities.standing(h.city().id(), owner.town.id(), 0).metNow());
        helper.assertTrue(ColosseumFights.forTestsWould(p, h.city()).orElseThrow().getKey().guests().size() == 1, "And then they come");
        helper.assertTrue(ColosseumFights.forTestsWould(p, h.city()).orElseThrow().getKey().at(GuestRules.place(0)).name().equals("test-survivor's creature"), "One that has no name of its own is its player's creature");
        SpeciesRegistry.get(server).update(kind, s -> s.withName("Thornback"));
        helper.assertTrue(ColosseumFights.forTestsWould(q, h.city()).orElseThrow().getKey().guests().isEmpty(), "Never against themselves");
        PrimordiaConfig.CHAMPIONSHIP_GUESTS.set(false);
        try {
            helper.assertTrue(ColosseumFights.forTestsWould(p, h.city()).orElseThrow().getKey().guests().isEmpty(), "Nobody where guests are turned off");
        } finally {
            PrimordiaConfig.CHAMPIONSHIP_GUESTS.set(true);
        }
        int number = GuestRules.place(0);
        until(helper, p, h, (c, far) -> far < Championship.ROUNDS && c.round(0, Championship.everybody()).stream().anyMatch(m -> m.side(Championship.YOU) >= 0 && m.side(number) >= 0 && m.side(number) != m.side(Championship.YOU)), "One who meets the player first");
        helper.assertTrue(ColosseumFights.fight(p, h.city().id(), 0), "Entered");
        helper.assertTrue(ColosseumFights.forTestsReadsBack(server) && h.open().guests().size() == 1, "They are kept with the championship from now on");
        int[] stage = {0}, had = {0};
        helper.startSequence().thenWaitUntil(() -> {
            if (there(p)) ColosseumFights.forTestsHurry(p);
            helper.assertTrue(ColosseumFights.there(p) && !ColosseumFights.foes(p).isEmpty(), "It begins");
        }).thenExecute(() -> {
            Championship in = ColosseumFights.forTestsEntered(p).orElseThrow();
            Fighter as = in.at(number);
            CreatureEntity c = ColosseumFights.body(p, number).orElseThrow();
            helper.assertTrue(in.rivals().size() == Championship.FIGHTERS - 1 && as.name().equals("test-survivor's Thornback") && as.from().equals("Guesthold") && c.getName().getString().equals(as.name()), "By their owner's name: " + as + ", " + c.getName().getString());
            helper.assertTrue(c.genome().orElseThrow().parts().equals(fighter.parts()) && c.ringSide() != RingSide.BLUE, "The Fighter their town shaped");
            var is = TrialRules.shaped(Trials.build(c.genome().get()), GuestRules.GRADE);
            helper.assertTrue(near(c.getMaxHealth(), is.health()) && near((float) c.getAttributeValue(Attributes.ATTACK_DAMAGE), is.attack()), "As their body shapes their grade: " + c.getMaxHealth() + " and " + is);
            helper.assertTrue(ColosseumFights.forTestsAbove(p, c) == BodyClass.HEAVY.above(BodyClass.LIGHT), "And held back by their class: " + ColosseumFights.forTestsAbove(p, c));
            float deals = ContestKindGameTests.takes(p, () -> blow(c, p, 4)), takes = ContestKindGameTests.takes(c, () -> blow(p, c, 3));
            ColosseumFights.forTestsAbove(p, c, 0);
            float plain = ContestKindGameTests.takes(p, () -> blow(c, p, 4)), bare = ContestKindGameTests.takes(c, () -> blow(p, c, 3));
            helper.assertTrue(plain > 1 && near(deals, plain * BodyClass.deals(2)), "Their blows do less: " + deals + " and " + plain);
            helper.assertTrue(bare > .5 && near(takes, bare * BodyClass.takes(2)), "And they take more: " + takes + " and " + bare);
            var channel = (io.netty.channel.embedded.EmbeddedChannel) q.connection.getConnection().channel();
            channel.flushOutbound(); // what is sent is held until the end of the tick
            channel.outboundMessages().clear();
            Scenes.leaves(p);
            channel.flushOutbound();
            var sent = List.copyOf(channel.outboundMessages());
            long told = sent.stream().filter(m -> line(m).contains(h.city().name())).count();
            helper.assertTrue(told == 1 && Notices.waiting(server, q.getUUID()).isEmpty(), "An owner who is there is told at once, and once: " + told + " of " + sent.stream().map(ChampionshipEntrantGameTests::line).toList());
            helper.assertTrue(liked(server, h.city(), owner.town) == 0, "And nothing for an early round");
        }).thenWaitUntil(() -> {
            if (stage[0] == 0 && home(p)) {
                ColosseumFights.openNow(server, h.city()).orElseThrow();
                ColosseumFights.forTestsKept(server, h.city().id(), Optional.of(BodyClass.HEAVY));
                had[0] = until(helper, p, h, (c, far) -> far >= Championship.ROUNDS, "One who comes to the last round");
                stage[0] = 1;
            }
            if (stage[0] == 1 && ColosseumFights.fight(p, h.city().id(), 0)) {
                stage[0] = 2;
                server.getPlayerList().remove(q); // now the owner is away
            }
            helper.assertTrue(stage[0] == 2 && there(p), "It begins again");
        }).thenExecute(() -> {
            try {
                Scenes.leaves(p);
                int worth = GuestRules.influence(had[0]), has = liked(server, h.city(), owner.town);
                helper.assertTrue(has >= Math.max(1, worth / 2) && has <= worth, "Influence for the owner's town: " + has + " of " + worth);
                var told = Notices.waiting(server, q.getUUID());
                helper.assertTrue(told.size() == 1 && told.getFirst().getString().contains(h.city().name()) && told.getFirst().getString().contains(Trials.name(Contest.FIGHT).getString()) && told.getFirst().getString().contains("Guesthold"), "One message waits for the owner: " + told);
                helper.assertTrue(Weapons.book(server, q.getUUID()).weapons().isEmpty(), "But no weapon");
            } finally {
                owner.gone(helper, h);
            }
        }).thenSucceed();
    }

    /** Where there is no other player to ask, guests are drawn from the designs on the shared shelf, by the designs' names; never the player's own. */
    @GameTest(template = "floor", batch = "championship_guest_shelf", timeoutTicks = 1000)
    public static void designsOffTheShelfComeWhereNobodyElsePlays(GameTestHelper helper) {
        ServerPlayer p = survivor(helper);
        var h = held(helper, p, 105_000, WayOfLife.PACK);
        List<Shared> was = Catalogues.forTestsShelf(p.server, List.of(shared("Mine", p.getUUID()), shared("Longtail", UUID.randomUUID())));
        try {
            Championship in = ColosseumFights.forTestsWould(p, h.city()).orElseThrow().getKey();
            helper.assertTrue(in.guests().size() == 1 && !in.guests().getFirst().told() && in.at(GuestRules.place(0)).name().equals("Longtail"), "The other's design, and its maker hears nothing: " + in.guests());
            Catalogues.forTestsShelf(p.server, List.of(shared("Mine", p.getUUID())));
            helper.assertTrue(ColosseumFights.forTestsWould(p, h.city()).orElseThrow().getKey().guests().isEmpty(), "With none but the player's own there is no guest");
        } finally {
            Catalogues.forTestsShelf(p.server, was);
            h.gone();
        }
        helper.succeed();
    }

    private static Shared shared(String name, UUID by) {
        return new Shared(new Catalogue.Card(Catalogue.Kind.CREATURE, "creature:" + name, name, "Somebody", "", 1, ShareCode.encode(starter()), false, List.of()), by.toString());
    }

    /** Opens championships until one is as it should be. Returns how far the first guest comes in it if the player leaves at once. */
    private static int until(GameTestHelper helper, ServerPlayer p, ContestKindGameTests.Held h, java.util.function.BiPredicate<Championship, Integer> good, String what) {
        var held = h.open().held();
        for (int i = 0; i < 400; i++) {
            var would = ColosseumFights.forTestsWould(p, h.city()).orElseThrow();
            if (good.test(would.getKey(), would.getValue())) return would.getValue();
            ColosseumFights.openNow(p.server, h.city()).orElseThrow();
            ColosseumFights.forTestsKept(p.server, h.city().id(), held);
        }
        helper.fail("Not in 400 championships: " + what);
        return 0;
    }
}
