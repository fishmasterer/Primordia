package dev.primordia.neoforge.test;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyDraft;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.field.AfterBattle;
import dev.primordia.neoforge.civ.field.FieldForce;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.Payroll;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.civ.war.OldSquads;
import dev.primordia.neoforge.civ.war.PartyOrders;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A town's troops in the world ({@link Garrisons}, {@link Armies}): what they cost, what a fight does to them, and how they go out and come home. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GarrisonGameTests {
    private GarrisonGameTests() {}

    /** A town with this many citizens, guards first, none of them loaded unless a test spawns them. */
    record Place(ServerPlayer p, Tribe tribe, Town town, List<UUID> citizens) {
        Garrisons.Garrison garrison() {
            return Garrisons.of(p.server, town.id());
        }

        Squad stack(int i) {
            return garrison().roster().stacks().get(i);
        }

        long day() {
            return TownSavedData.get(p.server).onlineDays(town.id());
        }

        /** So many of a troop serve in the garrison now, of the player's own species. */
        Squad serve(int n, Troop troop) {
            var body = Presets.ALL.get("starter").apply(p.getUUID());
            Garrisons.look(p.server, body);
            Squad s = Squad.levies(UUID.randomUUID(), n, body.id(), new Claimant(Claimant.SETTLEMENT, town.id())).withTroop(troop);
            Garrisons.forTestsPut(p.server, town.id(), garrison().roster().with(s));
            return garrison().roster().stacks().stream().filter(x -> Roster.alike(x, s)).findFirst().orElseThrow();
        }

        /** All of the garrison goes out with the player, who stands by the Hall. */
        Party setOut(GameTestHelper helper) {
            p.moveTo(town.hall().x() + 3, town.hall().y(), town.hall().z() + 3);
            helper.assertTrue(PartyOrders.settle(p, town, garrison().roster().stacks().stream().map(s -> move(false, s, s.size())).toList()), "They set out");
            return Armies.of(p).orElseThrow();
        }

        void eat(int food) {
            dev.primordia.neoforge.tribe.Tribes.storeFood(p.server, town.id(), food);
        }

        int people() {
            return TribeSavedData.get(p.server).get(town.id()).orElseThrow().population();
        }

        void barracks(int column) {
            TownSavedData.get(p.server).addBuilding(town.id(), new TownBuilding.Placed(TownBuilding.BARRACKS,
                    new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, column, 0), UUID.randomUUID(), true));
        }

        void fund(int n) {
            Money.forget(p.server, p.getUUID(), town.id());
            if (n > 0) Money.earnFund(p.server, town.id(), n, dev.primordia.core.money.MoneyRules.WAGES);
        }

        String role(UUID id) {
            return TribeSavedData.get(p.server).get(town.id()).orElseThrow().members().stream().filter(m -> m.id().equals(id)).map(TribeMember::role).findFirst().orElse("gone");
        }
    }

    static final Troop FOOT = Troop.all().stream().filter(t -> t.first() && t.lands().isEmpty() && t.role().group() == Troop.Group.LINE).findFirst().orElseThrow();

    private static PartyDraft.Step move(boolean mine, Squad s, int n) {
        return new PartyDraft.Step(PartyDraft.What.MOVE, mine, s.species(), PartyDraft.kind(s), "", n);
    }

    static Place place(GameTestHelper helper, String name, int guards, int others) {
        ServerPlayer p = TestPlayers.mock(helper);
        Tribe tribe = TownGameTests.chief(helper, p);
        Stages.completeCurrent(p);
        Town town = Towns.found(p, TownGameTests.hall(helper, p), name).orElseThrow();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < guards + others; i++) ids.add(UUID.randomUUID());
        Place at = new Place(p, tribe, town, ids);
        enlist(at, ids, guards);
        return at;
    }

    private static void enlist(Place at, List<UUID> ids, int guards) {
        Tribe now = TribeSavedData.get(at.p.server).get(at.town.id()).orElseThrow();
        List<TribeMember> members = new ArrayList<>(now.members());
        for (UUID id : ids) members.add(new TribeMember(id, TribeMember.Kind.KIN, members.size() - now.members().size() < guards ? Roles.GUARD : Roles.IDLE, members.size() + 1));
        var people = new dev.primordia.core.tribe.ChiefCopy(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(at.p.getUUID()), now.copy().diet(), now.copy().abilityTags(), now.copy().style());
        TribeSavedData.get(at.p.server).put(new Tribe(now.id(), now.chief(), now.name(), now.totem(), people, now.food(), members, now.dens(), now.larders(),
                now.claimRadius(), now.freeHatched(), now.nextFreeHatch(), now.starvingDays(), now.foundedDay(), now.joinCounter()));
    }

    /** Where the fund falls short, a planet's mineral pays for a troop of the top ranks, and only then. */
    @GameTest(template = "floor", batch = "garrison_minerals")
    public static void mineralsPayForTheBestTroops(GameTestHelper helper) {
        Place at = place(helper, "Gemwall", 0, 12);
        var server = at.p.server;
        Garrisons.forTestsLand(at.town.id(), "");
        at.p.moveTo(at.town.hall().x() + 3, at.town.hall().y(), at.town.hall().z() + 3);
        TownSavedData.get(server).addBuilding(at.town.id(), new TownBuilding.Placed(TownBuilding.BARRACKS, new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, 1, 0), UUID.randomUUID(), true).atLevel(9));
        for (var d : dev.primordia.neoforge.data.PartDataLoader.INSTANCE.all().values()) for (int i = 0; i < 4; i++) dev.primordia.neoforge.progress.Progression.unlockPart(at.p, d.id());
        Squad from = null;
        Troop to = null;
        for (Troop t : Troop.all()) {
            if (to != null || Squad.Rank.at(t.tier()) != Squad.Rank.VETERAN) continue;
            Squad s = at.serve(3, t).withXp(30_000);
            for (Troop n : t.next()) if (to == null && Garrisons.forTestsStops(at.p, at.town.id(), s, n).isEmpty() && Garrisons.price(server, at.town.id(), s, n) > 0) {
                from = s;
                to = n;
            }
            Garrisons.forTestsPut(server, at.town.id(), Roster.NONE);
        }
        helper.assertTrue(to != null, "Some veteran can become an elite");
        Garrisons.forTestsPut(server, at.town.id(), Roster.NONE.with(from));
        int price = Garrisons.price(server, at.town.id(), from, to);
        PartyDraft.Step up = new PartyDraft.Step(PartyDraft.What.RAISE, false, from.species(), from.troop().orElseThrow().id(), to.id(), 3);
        var pearl = dev.primordia.neoforge.voyage.Minerals.set(dev.primordia.core.galaxy.PlanetMinerals.Mineral.MOONPEARL).piece().get();
        at.fund(price + 1);
        at.p.getInventory().add(new net.minecraft.world.item.ItemStack(pearl, 1));
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(up)), "One paid and one mineral are not three");
        helper.assertTrue(Money.fund(server, at.town.id()) == price + 1 && at.p.getInventory().countItem(pearl) == 1, "and nothing is taken");
        at.p.getInventory().add(new net.minecraft.world.item.ItemStack(pearl, 4));
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(up)), "One paid and two minerals are");
        helper.assertTrue(Money.fund(server, at.town.id()) == 1 && at.p.getInventory().countItem(pearl) == 3, "The fund goes first: " + Money.fund(server, at.town.id()) + ", " + at.p.getInventory().countItem(pearl));
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** Every squad of a world from before 0.41 becomes troops: nobody is lost, nor what they learnt, nor who was hurt or out on the march. */
    @GameTest(template = "floor", batch = "garrison_old", timeoutTicks = 100)
    public static void oldSquadsBecomeTroops(GameTestHelper helper) throws Exception {
        var server = helper.getLevel().getServer();
        // The two squads that 0.40.1 saved, in a town of this world.
        var corpus = SaveCorpus.read(SaveCorpus.root().resolve("0.40.1/world/primordia_garrisons.snbt"));
        CompoundTag old = corpus.getList("Towns", Tag.TAG_COMPOUND).stream().map(x -> (CompoundTag) x).filter(x -> !x.getList("Squads", Tag.TAG_COMPOUND).isEmpty()).findFirst().orElseThrow().copy();
        List<UUID> served = old.getList("Squads", Tag.TAG_COMPOUND).stream().flatMap(x -> ((CompoundTag) x).getList("Members", Tag.TAG_COMPOUND).stream()).map(x -> ((CompoundTag) x).getUUID("Id")).toList();
        helper.assertTrue(served.size() == 12, "Twelve served: " + served.size());
        Place at = place(helper, "Oldwall", 0, 10);
        enlist(at, served, 12);
        at.fund(777);
        old.putUUID("Town", at.town.id());
        int people = at.people();
        load(server, old, new ListTag(), new ListTag());
        Roster r = at.garrison().roster();
        helper.assertTrue(r.size() == 12 && at.people() == people - 12, "Twelve are troops, and the rest are still citizens: " + r.size() + " and " + at.people() + " of " + people);
        helper.assertTrue(r.stacks().size() == 1 && r.stacks().getFirst().rank() == Squad.Rank.GUARD && r.stacks().getFirst().troop().orElseThrow().id().equals("domehead"), "of the troop and rank they were: " + r);
        helper.assertTrue(served.stream().allMatch(id -> at.role(id).equals("gone")) && at.citizens.stream().noneMatch(id -> at.role(id).equals("gone")), "Whoever served in none stays as they were");
        helper.assertTrue(Money.fund(server, at.town.id()) == 777, "No money is lost");
        helper.assertTrue(Garrisons.ownTroops(server, at.town.id()) == 12, "They still count for the town's size");
        OldSquads.convert(server);
        helper.assertTrue(at.garrison().roster().equals(r) && at.people() == people - 12, "It is done once");

        // One squad out with its player, hurt and with things learnt, and one at home.
        Place far = place(helper, "Oldmarch", 0, 4);
        List<UUID> out = java.util.stream.Stream.generate(UUID::randomUUID).limit(6).toList(), home = java.util.stream.Stream.generate(UUID::randomUUID).limit(8).toList();
        enlist(far, out, 6);
        enlist(far, home, 8);
        UUID marching = UUID.randomUUID();
        ListTag squads = new ListTag();
        squads.add(squad(far, marching, "VETERAN", 600, out, 2));
        squads.add(squad(far, UUID.randomUUID(), "GUARD", 80, home, 1));
        CompoundTag town = new CompoundTag();
        town.putUUID("Town", far.town.id());
        town.put("Squads", squads);
        CompoundTag party = new CompoundTag();
        party.putUUID("Id", UUID.randomUUID());
        party.putUUID("Town", far.town.id());
        party.putString("LedBy", "PLAYER");
        party.putUUID("Leader", far.p.getUUID());
        party.putString("State", "CAMP");
        party.putString("Dim", "minecraft:overworld");
        party.putDouble("X", 5000);
        ListTag ids = new ListTag(), parties = new ListTag(), bodies = new ListTag();
        ids.add(NbtUtils.createUUID(marching));
        party.put("Squads", ids);
        parties.add(party);
        CreatureEntity one = Primordia.CREATURE.get().create(helper.getLevel());
        var strange = Presets.ALL.get("starter").apply(UUID.randomUUID());
        one.setGenome(strange);
        for (int i = 0; i < 6; i++) { // the sixth of them is home again, and waits for its chunk
            CompoundTag body = new CompoundTag();
            body.putUUID("Id", out.get(i));
            body.putUUID("Town", far.town.id());
            body.putBoolean("Out", i < 5);
            CompoundTag creature = new CompoundTag();
            one.saveWithoutId(creature);
            body.put("Creature", creature);
            bodies.add(body);
        }
        people = far.people();
        load(server, town, parties, bodies);
        Party p = Armies.of(far.p).orElseThrow();
        helper.assertTrue(far.garrison().gone().contains(out.get(5)) && far.garrison().gone().containsAll(home) && !far.garrison().gone().contains(out.get(0)), "Whoever's creature is still in town, or waits for its chunk, goes when it is next seen");
        helper.assertTrue(p.roster().size() == 5 && p.roster().fit(far.day()) == 3 && p.state() == Party.State.CAMP && p.x() == 5000 && p.food() > 0, "Five are out, two of them hurt, where they were: " + p);
        helper.assertTrue(p.roster().stacks().getFirst().species().equals(strange.id()) && p.roster().stacks().getFirst().xp() == 500 && Garrisons.look(server, p.roster().stacks().getFirst()).orElseThrow().equals(strange), "in their own body, with their share of what they learnt");
        helper.assertTrue(far.garrison().roster().size() == 9 && far.garrison().roster().fit(far.day()) == 8 && far.people() == people - 14, "Nine are at home, and nobody is lost: " + far.garrison());
        helper.assertTrue(far.garrison().roster().stacks().stream().mapToInt(Squad::xp).sum() == 180, "nor anything learnt");
        helper.assertTrue(Armies.forTestsReads(server) && Garrisons.read(Garrisons.write(far.town.id(), far.garrison())).equals(far.garrison()), "All of it is read as it was written");
        SaveCorpusWriter.snapshot(server);

        var torn = Garrisons.write(far.town.id(), far.garrison());
        var first = torn.getList("Stacks", Tag.TAG_COMPOUND).getCompound(0);
        first.putString("Home", "?");
        first.remove("Species");
        first.remove("Id");
        helper.assertTrue(Garrisons.read(torn).roster().size() == 9 && Garrisons.read(torn).equals(Garrisons.read(torn)), "A stack that lost its name and home keeps everyone");
        for (Place x : List.of(at, far)) {
            Garrisons.forget(server, x.town.id());
            TownGameTests.cleanUp(helper, x.tribe);
        }
        helper.succeed();
    }

    /** A town whose old squads can't be read keeps them for the next start: the others are done once, and the world opens. */
    @GameTest(template = "floor", batch = "garrison_old_broken", timeoutTicks = 100)
    public static void oneTownThatCantBeReadStopsNoOther(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        List<Place> places = List.of(place(helper, "Oldone", 0, 2), place(helper, "Oldtwo", 0, 2));
        ListTag towns = new ListTag();
        List<List<UUID>> served = new ArrayList<>();
        boolean[] broken = {true};
        for (Place x : places) {
            List<UUID> ids = java.util.stream.Stream.generate(UUID::randomUUID).limit(8).toList();
            served.add(ids);
            enlist(x, ids, 8);
            ListTag squads = new ListTag();
            squads.add(squad(x, UUID.randomUUID(), "GUARD", 80, ids, 0));
            CompoundTag town = x == places.get(0) ? new CompoundTag() : new CompoundTag() {
                @Override
                public ListTag getList(String key, int type) {
                    if (broken[0] && key.equals("Squads")) throw new IllegalStateException("A test: this town can't be read");
                    return super.getList(key, type);
                }
            };
            town.putUUID("Town", x.town.id());
            town.put("Squads", squads);
            towns.add(town);
        }
        Place first = places.get(0), second = places.get(1);
        int people = second.people();
        for (Tag x : towns) OldSquads.forTestsOld(server, (CompoundTag) x, new ListTag(), new ListTag());
        OldSquads.convert(server);
        helper.assertTrue(first.garrison().roster().size() == 8, "The first is done");
        helper.assertTrue(second.garrison().roster().isEmpty() && second.people() == people && served.get(1).stream().allMatch(id -> second.role(id).equals(Roles.GUARD)), "The second is as it was");
        broken[0] = false;
        OldSquads.convert(server);
        helper.assertTrue(first.garrison().roster().size() == 8, "The first isn't done twice");
        helper.assertTrue(second.garrison().roster().size() == 8 && second.people() == people - 8, "and the second is done once it can be read");
        OldSquads.convert(server);
        helper.assertTrue(second.garrison().roster().size() == 8, "Once");
        for (Place x : places) {
            Garrisons.forget(server, x.town.id());
            TownGameTests.cleanUp(helper, x.tribe);
        }
        helper.succeed();
    }

    private static CompoundTag squad(Place at, UUID id, String rank, int xp, List<UUID> members, int hurt) {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putString("Rank", rank);
        t.putString("Troop", Troop.all().stream().filter(x -> x.tier() == Squad.Rank.byId(rank).tier() && x.lands().isEmpty()).findFirst().orElseThrow().id());
        t.putUUID("Species", at.town.id());
        t.putString("Home", new Claimant(Claimant.SETTLEMENT, at.town.id()).key());
        t.putInt("Xp", xp);
        ListTag l = new ListTag();
        for (int i = 0; i < members.size(); i++) {
            CompoundTag m = new CompoundTag();
            m.putUUID("Id", members.get(i));
            if (i < hurt) m.putLong("Back", at.day() + 2);
            l.add(m);
        }
        t.put("Members", l);
        return t;
    }

    private static void load(net.minecraft.server.MinecraftServer server, CompoundTag town, ListTag parties, ListTag bodies) {
        OldSquads.forTestsOld(server, town, parties, bodies);
        OldSquads.convert(server);
    }

    /** Troops are called up one at a time, drill in their Barracks, and are upgraded one by one for the town's money; a click on the screen settles nothing by itself. */
    @GameTest(template = "floor", batch = "garrison_new", timeoutTicks = 100)
    public static void troopsAreCalledUpDrilledAndUpgraded(GameTestHelper helper) {
        Place at = place(helper, "Newwall", 0, 12);
        var server = at.p.server;
        Garrisons.forTestsLand(at.town.id(), ""); // the floor is plains: this is about the common troops
        at.p.moveTo(at.town.hall().x() + 3, at.town.hall().y(), at.town.hall().z() + 3);
        at.eat(500);
        at.fund(100_000);
        Runnable call = () -> PartyOrders.act(at.p, dev.primordia.neoforge.network.PartyActionPayload.of(dev.primordia.neoforge.network.PartyActionPayload.Action.CALL_UP));
        int people = at.people();
        helper.assertTrue(Garrisons.most(server, at.town.id()) == 6 && Garrisons.raises(server, at.town.id()) == 6, "Six can stand guard at the Hall before there is a House or a Barracks");
        call.run();
        helper.assertTrue(at.garrison().roster().size() == 1, "and one of them joins today");
        at.barracks(1);
        helper.assertTrue(Garrisons.most(server, at.town.id()) == 56, "A Barracks holds 50 more");
        call.run();
        helper.assertTrue(at.garrison().roster().size() == 1, "A town of 12 gives one a day");
        dev.primordia.neoforge.civ.war.Recruits.forTestsNewDay(server, at.town.id());
        call.run();
        helper.assertTrue(at.garrison().roster().size() == 2 && at.garrison().roster().stacks().size() == 1 && at.people() == people - 2 && at.stack(0).rank() == Squad.Rank.LEVY, "Two are troops, and citizens no longer");
        for (int i = 0; i < 3; i++) Garrisons.dawn(server, at.town);
        helper.assertTrue(at.garrison().roster().size() == 2, "Nobody joins by themselves");
        helper.assertTrue(at.stack(0).xp() == 600 && Garrisons.ready(server, at.town.id()) == 1, "Three days of drill make them ready: " + at.stack(0).xp());

        Troop first = at.stack(0).troop().orElseThrow(), next = first.next().getFirst();
        PartyDraft.Step up = new PartyDraft.Step(PartyDraft.What.RAISE, false, at.stack(0).species(), first.id(), next.id(), 1);
        helper.assertFalse(PartyOrders.settle(TestPlayers.mock(helper), at.town, List.of(up)), "A stranger gives no orders here");
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(up)), "No part of the next tier has been found");
        helper.assertTrue(PartyOrders.view(at.p, at.town, true).steps().stream().filter(u -> u.to().equals(next.id())).findFirst().orElseThrow().stops().equals(List.of("part")), "and the screen says so");
        String part = dev.primordia.neoforge.data.PartDataLoader.INSTANCE.all().values().stream().filter(d -> dev.primordia.core.civ.war.TroopTypes.found(next, List.of(d.id()), dev.primordia.neoforge.data.PartDataLoader.INSTANCE))
                .findFirst().orElseThrow().id();
        for (int i = 0; i < 2; i++) dev.primordia.neoforge.progress.Progression.unlockPart(at.p, part); // the second find is what refines it
        at.fund(1);
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(up)), "It costs more than that");
        at.fund(100_000);
        int price = Garrisons.price(server, at.town.id(), at.stack(0), next);
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(up)), "One is upgraded");
        Roster r = at.garrison().roster();
        helper.assertTrue(r.size() == 2 && r.stacks().size() == 2 && r.stacks().stream().anyMatch(s -> s.troop().orElseThrow() == next && s.size() == 1) && r.stacks().stream().mapToInt(Squad::xp).sum() == 300, "and the other stays as it was, with what is left: " + r);
        helper.assertTrue(price > 0 && Money.fund(server, at.town.id()) == 100_000 - price, "for " + price);

        var sent = PartyOrders.view(at.p, at.town, true);
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.PartyPayload.STREAM_CODEC.encode(buf, sent);
        var got = dev.primordia.neoforge.network.PartyPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(got.garrison().equals(sent.garrison()) && got.numbers().equals(sent.numbers()) && got.steps().equals(sent.steps()) && got.bodies().size() == sent.bodies().size() && got.heroes().size() == sent.heroes().size() && !buf.isReadable(),
                "The screen arrives as it was sent");
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** Weapons nobody wears teach troops, at home and in camp. Each is used up, once, for what it is worth. */
    @GameTest(template = "floor", batch = "garrison_arm", timeoutTicks = 100)
    public static void troopsLearnFromWeapons(GameTestHelper helper) {
        Place at = place(helper, "Armswick", 0, 12);
        var server = at.p.server;
        var random = java.util.random.RandomGenerator.of("L64X128MixRandom");
        List<dev.primordia.core.weapon.Weapon> has = new ArrayList<>();
        for (int i = 0; i < 3; i++) has.add(dev.primordia.neoforge.weapon.Weapons.win(server, at.p.getUUID(), dev.primordia.core.weapon.CarvingRules.prize(java.util.Set.of(dev.primordia.core.weapon.Piece.Family.CLAW), 2, java.util.Set.of(), random), dev.primordia.core.weapon.Quality.PLAIN, "Redcrag"));
        at.barracks(1);
        at.eat(500);
        at.fund(100_000);
        at.p.moveTo(at.town.hall().x() + 3, at.town.hall().y(), at.town.hall().z() + 3);
        Squad s = at.serve(12, FOOT);
        int first = has.get(0).worth(), second = has.get(1).worth(), before = s.xp();
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(arm(false, s, has.get(0), first + 1))), "It teaches what it is worth");
        dev.primordia.neoforge.weapon.Weapons.forTest(server, at.p.getUUID(), b -> b.wear(has.get(2).id(), at.p.getUUID(), false));
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(arm(false, s, has.get(2), has.get(2).worth()))), "Not one that somebody wears");
        helper.assertFalse(PartyOrders.settle(TestPlayers.mock(helper), at.town, List.of(arm(false, s, has.get(0), first))), "Nor one of somebody else's");
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(arm(false, s, has.get(0), first), arm(false, s, has.get(0), first))) && at.stack(0).xp() == before + first, "The garrison learns from it once: " + at.stack(0).xp());
        helper.assertTrue(dev.primordia.neoforge.weapon.Weapons.book(server, at.p.getUUID()).weapons().size() == 2, "And it is used up");

        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(move(false, s, 6))), "Six march");
        Squad own = Armies.of(at.p).orElseThrow().roster().stacks().getFirst();
        int had = own.xp();
        at.p.moveTo(at.p.getX() + 300, at.p.getY(), at.p.getZ());
        Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().at(at.p.getX(), at.p.getZ()).with(Party.State.MARCH));
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(arm(true, own, has.get(1), second))), "Not on the march");
        Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().with(Party.State.CAMP));
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(arm(true, own, has.get(1), second))) && Armies.of(at.p).orElseThrow().roster().stacks().getFirst().xp() == had + second, "But in camp");
        helper.assertTrue(dev.primordia.neoforge.weapon.Weapons.book(server, at.p.getUUID()).weapons().size() == 1, "The one that is worn is left");
        Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().with(Roster.NONE));
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    private static PartyDraft.Step arm(boolean mine, Squad s, dev.primordia.core.weapon.Weapon w, int teaches) {
        return new PartyDraft.Step(PartyDraft.What.ARM, mine, s.species(), PartyDraft.kind(s), w.id().toString(), teaches);
    }

    /** What a troop is worth is asked of the fund again, as it was before they ate in place of it. */
    private static void wages(Runnable test) {
        var was = dev.primordia.core.civ.war.SquadTuning.now();
        dev.primordia.core.civ.war.SquadTuning.use(dev.primordia.core.civ.war.SquadTuning.read(java.util.Map.of("town_wages", 1.0), new ArrayList<>()));
        try {
            test.run();
        } finally {
            dev.primordia.core.civ.war.SquadTuning.use(was);
        }
    }

    /** A garrison eats from the town's store and is paid nothing. Hungry, it is slow the first day, stays at home from the second, and a tenth fall ill from the third. Nobody ever leaves for it. */
    @GameTest(template = "floor", batch = "garrison_eats", timeoutTicks = 100)
    public static void aGarrisonEatsAndNobodyLeavesHungry(GameTestHelper helper) {
        Place at = place(helper, "Potluck", 0, 10);
        var server = at.p.server;
        at.barracks(1);
        Squad s = at.serve(24, FOOT);
        Garrisons.forTestsPut(server, at.town.id(), at.garrison().roster().each(SquadRules::unpaid)); // an older world's, who were owed a day
        at.fund(100);
        at.eat(1000);
        int food = TribeSavedData.get(server).get(at.town.id()).orElseThrow().food();
        Garrisons.dawn(server, at.town);
        helper.assertTrue(Money.fund(server, at.town.id()) == 100 && Garrisons.unpaid(server, at.town.id()) == 0 && at.garrison().roster().size() == 24, "Nobody is paid and nobody is owed anything: " + at.garrison());
        helper.assertTrue(TribeSavedData.get(server).get(at.town.id()).orElseThrow().food() == food - 54, "The first six eat nothing, and eighteen eat 3 each");
        dev.primordia.neoforge.tribe.Tribes.takeFood(server, at.town.id(), Integer.MAX_VALUE);
        at.p.moveTo(at.town.hall().x() + 3, at.town.hall().y(), at.town.hall().z() + 3);
        Garrisons.dawn(server, at.town);
        helper.assertTrue(at.garrison().hungry() == 1 && at.garrison().roster().fit(at.day()) == 24, "A day without food and all are still well");
        Garrisons.dawn(server, at.town);
        helper.assertTrue(at.garrison().hungry() == 2 && at.garrison().roster().fit(at.day()) == 24 && !PartyOrders.settle(at.p, at.town, List.of(move(false, s, 4))), "After two they won't set out");
        for (int i = 0; i < 6; i++) Garrisons.dawn(server, at.town);
        helper.assertTrue(at.garrison().roster().size() == 24 && at.garrison().roster().fit(at.day()) < 24, "From the third some fall ill, and nobody leaves however long it lasts: " + at.garrison());
        at.eat(1000);
        Garrisons.dawn(server, at.town);
        helper.assertTrue(at.garrison().hungry() == 0 && PartyOrders.settle(at.p, at.town, List.of(move(false, at.stack(0), 1))), "One meal and they march again");
        Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().with(Roster.NONE));
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** The day a tribe founds its town its guards are the first soldiers, ready to be better ones, in the body its chief shaped for fighters. */
    @GameTest(template = "floor", batch = "garrison_first", timeoutTicks = 100)
    public static void aTribesFightersAreItsFirstSoldiers(GameTestHelper helper) {
        Place at = place(helper, "Firstwatch", 3, 8);
        var server = at.p.server;
        int people = at.people();
        helper.assertTrue(at.garrison().roster().isEmpty(), "Nobody serves yet");
        helper.assertTrue(Garrisons.founded(server, at.town) == 3, "Its three guards serve");
        helper.assertTrue(at.garrison().roster().size() == 3 && at.people() == people - 3 && Garrisons.ready(server, at.town.id()) == 1 && at.stack(0).xp() == 900, "as troops who are ready for more, and citizens no longer: " + at.garrison());
        var kin = Garrisons.look(server, at.stack(0)).orElseThrow();
        var shaped = kin.withParts(kin.parts().subList(0, 1));
        dev.primordia.neoforge.tribe.JobBodyData.get(server).forTestsPut(at.town.id(), dev.primordia.core.tribe.JobBodies.NONE.with(dev.primordia.core.tribe.JobBodies.Plan.FIGHTER, shaped));
        var now = Garrisons.look(server, at.stack(0)).orElseThrow();
        helper.assertTrue(now.id().equals(kin.id()) && now.parts().size() == 1 && kin.parts().size() > 1, "They wear the fighter body as soon as it is shaped, and are still kin");
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** Each House sends four of its own to the garrison. Those already there stay when there are too many. */
    @GameTest(template = "floor", batch = "garrison_houses", timeoutTicks = 100)
    public static void housesDecideHowManyServe(GameTestHelper helper) {
        Place at = place(helper, "Homeguard", 0, 12);
        var server = at.p.server;
        at.barracks(1);
        at.p.moveTo(at.town.hall().x() + 3, at.town.hall().y(), at.town.hall().z() + 3);
        at.serve(8, FOOT);
        Runnable call = () -> PartyOrders.act(at.p, dev.primordia.neoforge.network.PartyActionPayload.of(dev.primordia.neoforge.network.PartyActionPayload.Action.CALL_UP));
        call.run();
        helper.assertTrue(Garrisons.raises(server, at.town.id()) == 0 && at.garrison().roster().size() == 8, "Eight serve where there is no House for them, and no more can join");
        Garrisons.dawn(server, at.town);
        helper.assertTrue(at.garrison().roster().size() == 8, "but all of them stay");
        TownSavedData.get(server).addBuilding(at.town.id(), new TownBuilding.Placed(TownBuilding.HOUSE, new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, 2, 0), UUID.randomUUID(), true));
        helper.assertTrue(Garrisons.raises(server, at.town.id()) == 2, "A House raises four");
        call.run();
        helper.assertTrue(at.garrison().roster().size() == 9, "and the next one joins");
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** Where a town pays wages they come from its fund, and unpaid, five leave each dawn. */
    @GameTest(template = "floor", batch = "garrison_pay", timeoutTicks = 100)
    public static void unpaidTroopsLeave(GameTestHelper helper) {
        wages(() -> unpaid(helper));
    }

    private static void unpaid(GameTestHelper helper) {
        Place at = place(helper, "Paywall", 0, 10);
        var server = at.p.server;
        at.barracks(1);
        Squad s = at.serve(24, FOOT);
        int wage = dev.primordia.core.civ.CivTuning.money(SquadRules.wage(s));
        at.fund(wage + 1);
        at.eat(1000);
        var old = Garrisons.write(at.town.id(), at.garrison()); // as it was saved before garrisons had morale: what is saved is only what recent events add to 50
        old.remove("Spirit");
        Garrisons.Garrison was = Garrisons.read(old);
        int morale = dev.primordia.core.civ.war.RosterRules.sum(dev.primordia.core.civ.war.RosterRules.reasons(was.roster(), 24, was.hungry(), was.spirit()));
        helper.assertTrue(was.equals(at.garrison()) && morale == 50, "A garrison of an older save rests at 50: " + morale);
        Garrisons.dawn(server, at.town);
        helper.assertTrue(at.garrison().roster().size() == 24, "and nobody leaves it at the next dawn");
        helper.assertTrue(Money.fund(server, at.town.id()) == 1, "24 are paid");
        Garrisons.dawn(server, at.town);
        helper.assertTrue(Money.fund(server, at.town.id()) == 1 && Garrisons.unpaid(server, at.town.id()) == 19, "Nothing is taken when it isn't enough, and the Hall says so");
        helper.assertTrue(at.garrison().roster().size() == 19 && at.garrison().spirit() == -6, "and five of them leave: " + at.garrison());
        Garrisons.dawn(server, at.town);
        helper.assertTrue(at.garrison().roster().size() == 14, "and five more: " + at.garrison().roster().size());
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** The day before the fund can't pay everyone the town says so, once until a dawn has paid them and the next is covered too. */
    @GameTest(template = "floor", batch = "garrison_short", timeoutTicks = 100)
    public static void theTownWarnsADayBeforeWagesFail(GameTestHelper helper) {
        wages(() -> warns(helper));
    }

    private static void warns(GameTestHelper helper) {
        Place at = place(helper, "Lastcoin", 0, 10);
        var server = at.p.server;
        UUID town = at.town.id();
        at.barracks(1);
        int wage = dev.primordia.core.civ.CivTuning.money(SquadRules.wage(at.serve(24, FOOT)));
        helper.assertTrue(Payroll.tomorrow(server, at.town) == wage, "The next dawn's wages are the garrison's: " + Payroll.tomorrow(server, at.town));
        int comes = dev.primordia.neoforge.civ.TownSheets.beforeWages(server, at.town);
        helper.assertTrue(comes < wage, "and what comes in is less: " + comes);
        at.eat(1000);
        at.fund(2 * wage);
        Payroll.watch(server, at.town);
        helper.assertTrue(!Payroll.told(town), "Nothing is said while the fund covers it");
        at.fund(wage - comes);
        Payroll.watch(server, at.town);
        helper.assertTrue(!Payroll.told(town), "nor when what comes in before the wages is just enough");
        at.fund(wage - comes - 1);
        Payroll.watch(server, at.town);
        helper.assertTrue(Payroll.told(town) && at.garrison().roster().size() == 24, "One short, and the town says so while all are still there");
        at.fund(wage);
        Garrisons.dawn(server, at.town);
        helper.assertTrue(Payroll.told(town) && at.garrison().roster().size() == 24, "A dawn that is only just paid leaves the next one short, which is the same shortfall");
        Garrisons.dawn(server, at.town);
        helper.assertTrue(Payroll.told(town) && at.garrison().roster().size() == 19, "and five leave as before when it isn't");
        at.fund(100_000);
        Garrisons.dawn(server, at.town);
        helper.assertTrue(!Payroll.told(town), "Paid, with enough for the next: it is over");
        at.fund(0);
        Payroll.watch(server, at.town);
        helper.assertTrue(Payroll.told(town), "and the next shortfall is told again");
        Garrisons.forget(server, town);
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** The citizens whose work is guarding: a Barracks asks for some. */
    private static java.util.Set<UUID> guards(Place at) {
        return dev.primordia.neoforge.tribe.TribeSavedData.get(at.p.server).get(at.town.id()).orElseThrow().members().stream()
                .filter(m -> m.role().equals(dev.primordia.core.sim.Roles.GUARD)).map(m -> m.id()).collect(java.util.stream.Collectors.toSet());
    }

    /** Some of a garrison stand in the town, others take the place of the fallen, and citizens arm beside them while the alarm lasts. */
    @GameTest(template = "floor", batch = "garrison_alarm", timeoutTicks = 100)
    public static void theGarrisonStandsInTown(GameTestHelper helper) {
        Place at = place(helper, "Bellwall", 0, 0);
        var server = at.p.server;
        List<CreatureEntity> citizens = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(1 + i % 5, 1, 1 + i / 5));
            c.setGenome(Presets.ALL.get("starter").apply(at.p.getUUID()));
            c.setNoAi(true);
            citizens.add(c);
        }
        enlist(at, citizens.stream().map(CreatureEntity::getUUID).toList(), 0);
        enlist(at, java.util.stream.Stream.generate(UUID::randomUUID).limit(28).toList(), 0);
        at.barracks(1);
        Squad s = at.serve(20, FOOT);
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        List<CreatureEntity> there = Garrisons.forTestsStanding(at.town.id());
        helper.assertTrue(there.size() == 8 && there.stream().allMatch(c -> !c.shouldBeSaved() && c.work.job() == dev.primordia.core.work.Job.GUARD && GuardPosts.kitOf(c).isPresent()
                && dev.primordia.core.anim.SquadMarks.troop(c.squadMarks()).orElse(null) == FOOT && GuardPosts.goesDown(c) && c.groupOwner().isPresent()), "Eight of the twenty stand there as what they are, and are never saved: " + there.size());
        helper.assertFalse(dev.primordia.neoforge.tribe.TribeRoles.setLeader(at.p, at.town.id(), Garrisons.group(at.town.id()), citizens.get(5).getUUID()), "A citizen can't lead the garrison");

        GuardPosts.soundAlarm(server, at.town.id());
        GuardPosts.forTestsMan(helper.getLevel(), at.town);
        helper.assertTrue(Garrisons.forTestsStanding(at.town.id()).size() == 20, "All of them at the bell: " + Garrisons.forTestsStanding(at.town.id()).size());
        List<CreatureEntity> armed = citizens.stream().filter(c -> Garrisons.militia(at.town.id(), c.getUUID())).toList();
        helper.assertTrue(!armed.isEmpty() && armed.stream().allMatch(c -> c.work.job() == dev.primordia.core.work.Job.GUARD && GuardPosts.kitOf(c).isPresent()), "Citizens take up arms with them: " + armed.size());
        CreatureEntity guard = there.getFirst(), foe = helper.spawn(Primordia.CREATURE.get(), new BlockPos(6, 1, 6));
        foe.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
        foe.setNoAi(true);
        foe.hurt(helper.getLevel().damageSources().mobAttack(guard), 12);
        foe.discard();
        helper.assertTrue(at.stack(0).xp() == 0, "What a fight teaches is counted when it is over");
        there.get(1).kill();
        GuardPosts.forTestsQuiet(at.town.id());
        fate(0, () -> GuardPosts.forTestsMan(helper.getLevel(), at.town));
        helper.assertTrue(at.stack(0).xp() > 0 && at.stack(0).size() == 20 && at.stack(0).fit(at.day()) == 19 && at.stack(0).fit(at.day() + 1) == 20, "They learnt a little, and the one who fell is well tomorrow: " + at.garrison());
        helper.assertTrue(armed.stream().noneMatch(c -> Garrisons.militia(at.town.id(), c.getUUID())
                || GuardPosts.kitOf(c).isPresent() && !guards(at).contains(c.getUUID())) && Garrisons.forTestsStanding(at.town.id()).size() == 8, "and all of it is as before");

        // Those who don't live are gone, by the same rule as on a battlefield.
        Garrisons.forTestsFell(at.town.id(), at.stack(0).id(), 8);
        fate(1, () -> Garrisons.forTestsFought(server, at.town));
        helper.assertTrue(at.stack(0).size() == 12 && at.stack(0).id().equals(s.id()), "Eight are gone: " + at.stack(0).size());
        citizens.forEach(net.minecraft.world.entity.Entity::discard);
        Garrisons.forget(server, at.town.id());
        helper.assertTrue(there.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "None of them outlives the garrison");
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** A party fights on a battlefield as itself: who falls there has fallen, they learn, and beaten they go home. */
    @GameTest(template = "floor", batch = "garrison_battle", timeoutTicks = 60000)
    public static void aPartyFights(GameTestHelper helper) {
        Place at = place(helper, "Fieldwall", 0, 0);
        at.barracks(1);
        at.serve(6, FOOT);
        var server = at.p.server;
        at.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        at.p.setOnGround(true);
        Party army = at.setOut(helper);
        Armies.fought(server, army, Armies.Outcome.DRAWN);
        helper.assertTrue(Armies.of(at.p).orElseThrow().state() == army.state(), "Nobody goes home after a draw");
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        FieldForce own = FieldForce.of(at.p, body, 0x3F6FD8).orElseThrow();
        helper.assertTrue(own.count() == 6, "All six come: " + own.count());
        // Few enough that they stay and fight, and far better: they are beaten.
        helper.assertTrue(Fields.fight(at.p, dev.primordia.core.field.FieldLand.SNOW, own,
                FieldForce.sample(body, 0xC83A32, dev.primordia.core.battle.Plan.Nature.city(3), 7, 4)) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(20, () -> {
            int made = 0;
            for (var e : ((FieldLevel) at.p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Armies.madeHere(c)) made++;
            helper.assertTrue(made == 6, "The six themselves stand on the field: " + made);
            helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(new PartyDraft.Step(PartyDraft.What.DISMISS, true, army.roster().stacks().getFirst().species(), FOOT.id(), "", 1))), "Nobody is sent away in the middle of a battle");
            Fields.soundHorn(at.p);
        }).thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p) && Fields.leave(at.p), "It ends")).thenExecute(() -> {
            List<Squad> left = java.util.stream.Stream.concat(at.garrison().roster().stacks().stream(), Armies.all(server).stream().filter(x -> x.id().equals(army.id())).flatMap(x -> x.roster().stacks().stream())).toList();
            int size = left.stream().mapToInt(Squad::size).sum(), fit = SquadRules.fit(left, at.day()), xp = left.stream().mapToInt(Squad::xp).sum();
            helper.assertTrue(fit < 6, "Some fell: " + fit + " of " + size + " can fight");
            helper.assertTrue(size == 0 || xp > 0, "They learnt from it: " + xp);
            helper.assertTrue(Armies.all(server).stream().noneMatch(x -> x.id().equals(army.id()) && x.state() != Party.State.HOME), "Beaten, they go home");
        }).thenSucceed();
    }

    /** The first battle won on a kind of land, and the first lord beaten, pay their leader DNA. */
    @GameTest(template = "floor", batch = "battle_first", timeoutTicks = 60000)
    public static void aFirstWonBattlePaysDna(GameTestHelper helper) {
        Place at = place(helper, "Firstwall", 0, 0);
        var city = foeholm(helper, at, 12, 4);
        var server = at.p.server;
        var made = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, city.id(), at.p.getX() + 6, at.p.getZ());
        var lord = made.with(new Roster(List.of(made.roster().stacks().getFirst().withSize(2))));
        dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, lord);
        dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, city.id(), at.town.id());
        FieldForce own = FieldForce.of(at.p, Presets.ALL.get("starter").apply(UUID.randomUUID()), 0x3F6FD8).orElseThrow();
        FieldForce foes = dev.primordia.neoforge.civ.field.LordMeetings.forTestsFoes(server, lord.id()).orElseThrow();
        int dna = dev.primordia.neoforge.data.Evolution.get(at.p).dna();
        helper.assertTrue(Fields.fight(at.p, dev.primordia.core.field.FieldLand.SNOW, own, foes) == Fields.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(20, () -> Fields.soundHorn(at.p))
                .thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p) && Fields.leave(at.p), "It ends")).thenExecute(() -> {
                    try {
                        int got = dev.primordia.neoforge.data.Evolution.get(at.p).dna() - dna;
                        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(at.p).growth().contains(dev.primordia.core.progress.CivFirsts.land(dev.primordia.core.field.FieldLand.SNOW)) && got >= dev.primordia.core.progress.CivFirsts.LAND_DNA, "Twelve beat two on snow, a first: " + got);
                    } finally {
                        dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, java.util.Set.of(city.id(), at.town.id()));
                        unmeet(helper, at);
                    }
                }).thenSucceed();
    }

    /** A lord fights on a battlefield in person, under their own name. One who goes down there and is beaten hides, or is dead with an heir in their place. */
    @GameTest(template = "floor", batch = "lord_in_person", timeoutTicks = 60000)
    public static void aLordFightsInPerson(GameTestHelper helper) {
        Place at = place(helper, "Crownwall", 0, 0);
        var city = foeholm(helper, at, 12, 4);
        var server = at.p.server;
        var made = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, city.id(), at.p.getX() + 6, at.p.getZ());
        var lord = made.with(new Roster(List.of(made.roster().stacks().getFirst().withSize(2))));
        dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, lord);
        dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, city.id(), at.town.id());
        var leader = dev.primordia.neoforge.civ.war.Leaders.of(server, city.id()).orElseThrow();
        FieldForce own = FieldForce.of(at.p, Presets.ALL.get("starter").apply(UUID.randomUUID()), 0x3F6FD8).orElseThrow();
        FieldForce foes = dev.primordia.neoforge.civ.field.LordMeetings.forTestsFoes(server, lord.id()).orElseThrow();
        helper.assertTrue(foes.heroes().size() == 1 && city.id().equals(foes.heroes().getFirst().leads()) && foes.count() == 2, "The lord comes with his two, and is none of their number");
        helper.assertTrue(Fields.fight(at.p, dev.primordia.core.field.FieldLand.SNOW, own, foes) == Fields.Answer.COMING, "They may go");
        Runnable over = () -> {
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, java.util.Set.of(city.id(), at.town.id()));
            unmeet(helper, at);
        };
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(40, () -> {
            try {
                int named = 0, all = 0;
                for (var e : ((FieldLevel) at.p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Armies.madeHere(c)) {
                    if (c.isCustomNameVisible() && c.getName().getString().contains(leader.name())) named++;
                    all++;
                }
                helper.assertTrue(named == 1 && all == own.count() + 3, "He stands there himself beside his two, under his name: " + named + " of " + all + ", with " + own.count());
                Fields.soundHorn(at.p);
            } catch (RuntimeException e) {
                over.run();
                throw e;
            }
        }).thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p) && Fields.leave(at.p), "It ends")).thenExecute(() -> {
            try {
                boolean heir = dev.primordia.neoforge.civ.war.Leaders.of(server, city.id()).map(l -> !l.id().equals(leader.id())).orElse(false);
                // Begun without the talk on the road, it is nobody's fight to take a captive from: one who went down and lives hides.
                boolean ran = dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).isEmpty() || dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).filter(r -> r.roster().size() < 2).isPresent();
                helper.assertTrue(heir || dev.primordia.neoforge.civ.war.Leaders.hiding(server, city.id()) || ran, "Twelve beat three: he went down with them and hides or is dead, or he ran and is beaten");
            } finally {
                over.run();
            }
        }).thenSucceed();
    }

    /**
     * Two lords at war who are about to fight wait for a player near whose town is at war with one of them (docs/joining-battles.md). The player's
     * army and the other lord's are one side on a battlefield; won together, that lord's city thinks better of the town, and what fell counts for both wars.
     */
    @GameTest(template = "floor", batch = "join_lords", timeoutTicks = 60000)
    public static void aTownFightsBesideALord(GameTestHelper helper) {
        Place at = place(helper, "Sidewall", 0, 0);
        var foe = foeholm(helper, at, 10, 4);
        var server = at.p.server;
        UUID species = UUID.randomUUID();
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(UUID.randomUUID(), species, Presets.ALL.get("starter").apply(species), Presets.ALL.get("starter").apply(species), "Friends", "civilization");
        var hall = at.town.hall();
        var friend = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Friendholm", species, 0x3AC832, dev.primordia.core.civ.rival.RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(),
                hall.x() - 4000, hall.y(), hall.z(), 1, 1, 4, List.of(TownBuilding.HOUSE), dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        dev.primordia.neoforge.civ.rival.RivalCityData.get(server).put(friend);
        var all = java.util.Set.of(foe.id(), friend.id(), at.town.id());
        Runnable over = () -> {
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(server, all);
            dev.primordia.neoforge.civ.rival.RivalCityData.get(server).forgetCity(friend.id()); // or it is there for the lords of the next test to raid
            unmeet(helper, at);
        };
        try {
            var one = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, foe.id(), at.p.getX() + 8, at.p.getZ());
            var enemy = one.with(new Roster(List.of(one.roster().stacks().getFirst().withSize(6))));
            var two = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, friend.id(), at.p.getX() + 14, at.p.getZ());
            var ally = two.with(new Roster(List.of(two.roster().stacks().getFirst().withSize(8))));
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, enemy);
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, ally);
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, foe.id(), at.town.id());
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, foe.id(), friend.id());
            int thought = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, friend, at.town);
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.facing(server).size() == 1, "The two lords wait for the player to take a side: "
                    + dev.primordia.neoforge.civ.war.Roamers.get(server, enemy.id()).map(r -> r.roster().size() + " at " + (int) r.x() + " " + r.purpose()).orElse("gone") + ", "
                    + dev.primordia.neoforge.civ.war.Roamers.get(server, ally.id()).map(r -> r.roster().size() + " at " + (int) r.x() + " " + r.purpose()).orElse("gone"));
            helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, enemy.id()).orElseThrow().roster().size() == 6, "And have not fought yet");
            helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.join(at.p), "The player takes the side of the lord the town is not at war with");
            helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.inBattle(ally.id()) && dev.primordia.neoforge.civ.field.LordMeetings.inBattle(enemy.id()), "Both lords are in that battle");
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(40, () -> {
                try {
                    int bodies = 0, leaders = 0;
                    for (var e : ((FieldLevel) at.p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Armies.madeHere(c)) {
                        bodies++;
                        if (c.isCustomNameVisible()) leaders++;
                    }
                    helper.assertTrue(bodies == 10 + 8 + 6 + 2 && leaders == 2, "Ten of the town's, eight of the friend's, six foes and both lords stand there: " + bodies + ", " + leaders + " with a name");
                    Fields.soundHorn(at.p);
                } catch (RuntimeException e) {
                    over.run();
                    throw e;
                }
            }).thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p) && Fields.leave(at.p), "It ends")).thenExecute(() -> {
                try {
                    int now = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, friend, at.town);
                    helper.assertTrue(now >= thought + 3 && now <= thought + 8, "Eighteen beat six, and the friend's city thinks better of the town: " + thought + " to " + now);
                    helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, ally.id()).isPresent(), "The lord they fought beside is still on the road");
                    helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, enemy.id()).map(r -> r.roster().size() < 6).orElse(true), "And the one they fought is beaten");
                } finally {
                    over.run();
                }
            }).thenSucceed();
        } catch (RuntimeException e) {
            over.run();
            throw e;
        }
    }

    /**
     * A second town comes to a battle a first has joined between two lords, on the side its own wars give it (docs/joining-battles.md): here
     * the other one. Each town's troops fight, each city remembers who stood where, and the players of towns not at war do each other no harm.
     */
    @GameTest(template = "floor", batch = "join_lords_sides", timeoutTicks = 60000)
    public static void townsTakeOppositeSidesBetweenLords(GameTestHelper helper) {
        Place at = place(helper, "Sidewall", 0, 0);
        var foe = foeholm(helper, at, 10, 4);
        Place other = place(helper, "Otherwall", 0, 0);
        var server = at.p.server;
        other.barracks(1);
        other.serve(6, FOOT);
        other.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        other.p.setOnGround(true);
        other.setOut(helper);
        other.p.moveTo(at.p.getX() - 4, at.p.getY(), at.p.getZ());
        UUID species = UUID.randomUUID();
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(UUID.randomUUID(), species, Presets.ALL.get("starter").apply(species), Presets.ALL.get("starter").apply(species), "Friends", "civilization");
        var hall = at.town.hall();
        var friend = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Friendholm", species, 0x3AC832, dev.primordia.core.civ.rival.RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(),
                hall.x() - 4000, hall.y(), hall.z(), 1, 1, 4, List.of(TownBuilding.HOUSE), dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        dev.primordia.neoforge.civ.rival.RivalCityData.get(server).put(friend);
        var all = java.util.Set.of(foe.id(), friend.id(), at.town.id(), other.town.id());
        Runnable over = () -> {
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(server, all);
            dev.primordia.neoforge.civ.rival.RivalCityData.get(server).forgetCity(friend.id());
            unmeet(helper, other);
            unmeet(helper, at);
        };
        try {
            var one = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, foe.id(), at.p.getX() + 8, at.p.getZ());
            var enemy = one.with(new Roster(List.of(one.roster().stacks().getFirst().withSize(6))));
            var two = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, friend.id(), at.p.getX() + 14, at.p.getZ());
            var ally = two.with(new Roster(List.of(two.roster().stacks().getFirst().withSize(8))));
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, enemy);
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, ally);
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, foe.id(), at.town.id());
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, foe.id(), friend.id());
            int thought = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, friend, other.town);
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, friend.id(), other.town.id()); // only now, or that lord comes at them first
            helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.join(at.p), "The first takes the side of the lord their town is not at war with: facing " + dev.primordia.neoforge.civ.war.Roamers.facing(server).size()
                    + " phase " + Fields.phase(at.p).isPresent()
                    + " town " + dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, at.p.getUUID()).map(t -> t.name()).orElse("none") + " army " + Armies.of(at.p).isPresent());
            helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.join(other.p), "The second comes to the same battle");
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel && other.p.level() instanceof FieldLevel, "Both are brought there")).thenExecuteAfter(40, () -> {
                try {
                    int bodies = 0;
                    for (var e : ((FieldLevel) at.p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Armies.madeHere(c)) bodies++;
                    helper.assertTrue(bodies == 10 + 8 + 6 + 6 + 2, "Ten and eight on one side, six and six on the other, and both lords: " + bodies);
                    helper.assertTrue(Fields.side(at.p).orElseThrow() != Fields.side(other.p).orElseThrow(), "The two towns stand on opposite sides");
                    float health = other.p.getHealth();
                    other.p.hurt(at.p.damageSources().playerAttack(at.p), 4);
                    helper.assertTrue(other.p.getHealth() == health, "Before the horn nobody is hurt");
                    Fields.soundHorn(at.p);
                } catch (RuntimeException e) {
                    over.run();
                    throw e;
                }
            }).thenWaitUntil(() -> helper.assertTrue(Fields.phase(at.p).orElseThrow() == Fields.Phase.FOUGHT, "It sounds")).thenExecuteAfter(5, () -> {
                try {
                    if (!Fields.decided(at.p)) {
                        float health = other.p.getHealth();
                        other.p.invulnerableTime = 0;
                        other.p.hurt(at.p.damageSources().playerAttack(at.p), 4);
                        helper.assertTrue(other.p.getHealth() == health, "The two towns are not at war with each other, so their players do each other no harm: " + health + " to " + other.p.getHealth());
                    }
                } catch (RuntimeException e) {
                    over.run();
                    throw e;
                }
            }).thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p), "It ends")).thenExecute(() -> {
                try {
                    helper.assertTrue(Fields.leave(at.p), "The first goes home");
                    Fields.leave(other.p);
                    int now = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, friend, other.town);
                    helper.assertTrue(now <= thought - 3, "The friend's city thinks worse of the town that fought for its enemy: " + thought + " to " + now);
                } finally {
                    over.run();
                }
            }).thenSucceed();
        } catch (RuntimeException e) {
            over.run();
            throw e;
        }
    }

    /**
     * A town fights a lord who besieges a city it is not at war with (docs/joining-battles.md, "Defending a city"): the garrison comes out and
     * fights beside the town's army on a battlefield, and whoever of it falls is the city's loss.
     */
    @GameTest(template = "floor", batch = "join_lords_sally", timeoutTicks = 60000)
    public static void aGarrisonComesOutBesideATown(GameTestHelper helper) {
        Place at = place(helper, "Sallywall", 0, 0);
        var foe = foeholm(helper, at, 10, 4);
        var server = at.p.server;
        UUID species = UUID.randomUUID();
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(UUID.randomUUID(), species, Presets.ALL.get("starter").apply(species), Presets.ALL.get("starter").apply(species), "Friends", "civilization");
        var friend = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Friendholm", species, 0x3AC832, dev.primordia.core.civ.rival.RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(),
                (int) at.p.getX() + 30, (int) at.p.getY(), (int) at.p.getZ(), 1, 1, 4, List.of(TownBuilding.HOUSE), dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        var cities = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        cities.put(friend);
        var all = java.util.Set.of(foe.id(), friend.id(), at.town.id());
        Runnable over = () -> {
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.LordSieges.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(server, all);
            cities.forgetCity(friend.id());
            unmeet(helper, at);
        };
        try {
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, foe.id(), at.town.id());
            dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, foe.id(), friend.id());
            var one = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, foe.id(), at.p.getX() + 8, at.p.getZ());
            var siege = new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.BESIEGE, friend.id(), one.x(), one.z(), 0);
            var lord = one.with(new Roster(List.of(one.roster().stacks().getFirst().withSize(8)))).with(siege);
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, lord);
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            var bearer = dev.primordia.neoforge.civ.war.Roamers.bearer(lord.id()).orElseThrow();
            dev.primordia.neoforge.civ.war.LordSieges.forTestsCamp(server, new dev.primordia.neoforge.civ.war.LordSieges.Camp(friend.id(), foe.id(), List.of(), 1, 0, 0, 0));
            helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).flatMap(r -> dev.primordia.neoforge.civ.war.SiegeAllies.besieges(server, r)).isPresent(), "The lord besieges the city: "
                    + dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).map(r -> r.purpose().toString()).orElse("gone"));
            int garrison = dev.primordia.neoforge.civ.war.SiegeAllies.garrison(server, friend).stream().mapToInt(d -> d.fit()).sum();
            helper.assertTrue(garrison > 0, "which has a garrison");
            helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.open(at.p, lord, bearer), "He speaks");
            dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).orElse(-1), "lord:fight!");
            helper.startSequence().thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought to a battlefield: phase " + Fields.phase(at.p) + ", fights here " + dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p)
                    + ", fights him " + dev.primordia.neoforge.civ.field.LordMeetings.fights(at.p.getUUID()) + ", bearer " + (bearer.isRemoved() ? "gone" : String.valueOf((int) bearer.distanceTo(at.p)))
                    + ", war " + dev.primordia.neoforge.civ.war.TownSides.war(server, foe, at.town).isPresent() + ", army " + Armies.with(at.p).isPresent() + ", foes " + dev.primordia.neoforge.civ.field.LordMeetings.forTestsFoes(server, lord.id()).isPresent())).thenExecuteAfter(40, () -> {
                try {
                    int bodies = 0;
                    for (var e : ((FieldLevel) at.p.level()).getAllEntities()) if (e instanceof CreatureEntity c && Armies.madeHere(c)) bodies++;
                    helper.assertTrue(bodies == 10 + garrison + 8 + 1, "Ten of the town's, the garrison's " + garrison + ", eight foes and their lord: " + bodies);
                    Fields.soundHorn(at.p);
                } catch (RuntimeException e) {
                    over.run();
                    throw e;
                }
            }).thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p) && Fields.leave(at.p), "It ends")).thenExecute(() -> {
                try {
                    int now = dev.primordia.neoforge.civ.war.SiegeAllies.garrison(server, cities.get(friend.id()).orElseThrow()).stream().mapToInt(d -> d.fit()).sum();
                    helper.assertTrue(now <= garrison, "Who fell of the garrison is the city's loss: " + garrison + " to " + now);
                    helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).map(r -> r.roster().size() < 8).orElse(true), "Ten and the garrison beat eight");
                } finally {
                    over.run();
                }
            }).thenSucceed();
        } catch (RuntimeException e) {
            over.run();
            throw e;
        }
    }

    /** A party of so many of a town at its Hall, its leader beside it, and a rival city's army {@code far} off on its way to that town. */
    static UUID meet(GameTestHelper helper, Place at, int own, int citizens, int far) {
        var city = foeholm(helper, at, own, citizens);
        return dev.primordia.neoforge.civ.war.RivalArmies.forTestsSend(at.p.server, city.id(), at.town.id(), at.p.getX() + far, at.p.getZ());
    }

    /** The player is out in the open with so many troops, and far off stands a city that is no friend's. */
    private static dev.primordia.core.civ.rival.RivalCity foeholm(GameTestHelper helper, Place at, int own, int citizens) {
        var server = at.p.server;
        at.barracks(1);
        if (own > 0) at.serve(own, FOOT);
        var hall = at.town.hall();
        at.p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        at.p.setOnGround(true);
        if (own > 0) at.setOut(helper); // with none, they go alone
        UUID species = UUID.randomUUID();
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(UUID.randomUUID(), species, Presets.ALL.get("starter").apply(species), Presets.ALL.get("starter").apply(species), "Foes", "civilization");
        var city = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Foeholm", species, 0xC83A32, dev.primordia.core.civ.rival.RivalTrait.BUILDER, helper.getLevel().dimension().location().toString(),
                hall.x() + 4000, hall.y(), hall.z(), 1, 1, citizens, List.of(TownBuilding.HOUSE), dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        city = city.withGarrison(city.roster().garrison().subList(0, 2)); // of whom one squad stays at home: few enough to beat
        dev.primordia.neoforge.civ.rival.RivalCityData.get(server).put(city);
        // They meet out in the open: a test's own ground has walls and a lid.
        var level = helper.getLevel();
        openGround(level, hall, true);
        double y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hall.x(), hall.z() + 40);
        at.p.moveTo(hall.x() + 0.5, y, hall.z() + 40.5);
        return city;
    }

    /** Robbers on the road are spoken to. Before an army they can be fought or told to give themselves up or to pay; who asks once and hears no has to wait, and beaten robbers are gone. */
    @GameTest(template = "floor", batch = "meeting_band", timeoutTicks = 4800)
    public static void robbersOnTheRoadAreSpokenToAndFought(GameTestHelper helper) {
        Place at = place(helper, "Robwall", 0, 0);
        var city = foeholm(helper, at, 8, 4);
        var server = at.p.server;
        java.util.Set<UUID> all = java.util.Set.of(city.id(), at.town.id());
        var some = dev.primordia.neoforge.civ.war.Roamers.forTestsBand(server, city.id(), city.id(), at.p.getX() + 4, at.p.getZ());
        var band = some.with(new Roster(List.of(some.roster().stacks().getFirst().withSize(4)))); // few enough to fight where they stand
        dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, band);
        dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
        var bearer = dev.primordia.neoforge.civ.war.Roamers.bearer(band.id()).orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.open(at.p, band, bearer), "Robbers speak");
        int speaker = dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).orElseThrow();
        // Asked until the answer is known: once they say no, they hear no more of it for a while.
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, speaker, "lord:bribe");
        int purse = dev.primordia.neoforge.money.Money.balance(at.p);
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, speaker, "lord:bribe");
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, speaker, "lord:give_up!");
        boolean there = dev.primordia.neoforge.civ.war.Roamers.get(server, band.id()).isPresent();
        helper.assertTrue(dev.primordia.neoforge.money.Money.balance(at.p) == purse, "Nobody is asked twice, or pays twice");
        if (!there) { // they gave themselves up at the first word after a no was not said: all of them are captives
            helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isEmpty(), "The talk is over with them");
        } else {
            dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, speaker, "lord:fight!");
            boolean paid = !dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p);
            if (paid) helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, band.id()).isPresent(), "Whoever took their money leaves them be");
        }
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.busy(at.p.getUUID()), "It ends"))
                .thenExecuteAfter(20, () -> {
                    try {
                        boolean fought = dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isEmpty();
                        helper.assertTrue(!fought || dev.primordia.neoforge.civ.war.Roamers.get(server, band.id()).isEmpty(), "Eight beat a handful of robbers, and they are gone from the road");
                        helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.busy(at.p.getUUID()), "Nobody is still fighting");
                    } finally {
                        dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
                        unmeet(helper, at);
                    }
                }).thenSucceed();
    }

    /** A city's caravan is spoken to through its master. An army that attacks it fights its guards where they stand, and a beaten caravan is off the road with its crates lying there. */
    @GameTest(template = "floor", batch = "meeting_caravan", timeoutTicks = 4800)
    public static void aCaravanOnTheRoadIsSpokenToAndTaken(GameTestHelper helper) {
        Place at = place(helper, "Cartwall", 0, 0);
        var city = foeholm(helper, at, 8, 4);
        var server = at.p.server;
        var level = helper.getLevel();
        java.util.Set<UUID> all = java.util.Set.of(city.id(), at.town.id());
        var some = dev.primordia.neoforge.civ.war.Roamers.forTestsCaravan(server, city.id(), city.id(), at.p.getX() + 6, at.p.getZ(), java.util.Map.of("minecraft:leather", 3));
        var caravan = some.with(new Roster(List.of(some.roster().stacks().getFirst().withSize(3)))); // few enough to beat
        dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, caravan);
        Runnable over = () -> {
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at.p.blockPosition()).inflate(32)).forEach(net.minecraft.world.entity.Entity::discard);
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
            dev.primordia.neoforge.civ.rival.RivalRoads.forTestsTick(server);
            unmeet(helper, at);
        };
        try {
            dev.primordia.neoforge.civ.rival.RivalRoads.forTestsTick(server);
            var master = dev.primordia.neoforge.civ.war.Roamers.bearer(caravan.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("A caravan near a player is there, with its master"));
            helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.open(at.p, caravan, master), "Its master speaks for it");
            dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).orElse(-1), "lord:fight!");
            helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "Attacked, its guards fight where they stand");
        } catch (RuntimeException e) {
            over.run();
            throw e;
        }
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.busy(at.p.getUUID()), "It ends"))
                .thenExecuteAfter(20, () -> {
                    try {
                        helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, caravan.id()).isEmpty() && dev.primordia.neoforge.civ.war.Roamers.bearer(caravan.id()).isEmpty(), "Eight beat three guards, and the caravan is off the road");
                        int hides = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at.p.blockPosition()).inflate(32)).stream()
                                .filter(i -> i.getItem().is(net.minecraft.world.item.Items.LEATHER)).mapToInt(i -> i.getItem().getCount()).sum();
                        helper.assertTrue(hides == 48, "Its three crates lie on the road: " + hides);
                    } finally {
                        over.run();
                    }
                }).thenSucceed();
    }

    /** Robbers beaten beside a tribe's cart: the city it was for, and the tribe, think better of the town, and people there speak of it. */
    @GameTest(template = "floor", batch = "meeting_thanks")
    public static void whoeverIsSavedOnTheRoadIsGrateful(GameTestHelper helper) {
        Place at = place(helper, "Thankwall", 0, 0);
        var city = foeholm(helper, at, 8, 4);
        var server = at.p.server;
        java.util.Set<UUID> all = java.util.Set.of(city.id(), at.town.id());
        UUID[] camp = new UUID[1];
        try {
            var tribe = dev.primordia.neoforge.tribe.Villages.forTests(helper.getLevel(), city, new BlockPos(city.x() - 150, city.y(), city.z()));
            camp[0] = tribe.id();
            java.util.function.Consumer<Boolean> beat = withCart -> {
                if (withCart) dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, dev.primordia.neoforge.civ.war.TribeCarts.send(server, tribe, city, "minecraft:leather").with(Roster.NONE).at(at.p.getX() + 30, at.p.getZ()));
                var some = dev.primordia.neoforge.civ.war.Roamers.forTestsBand(server, city.id(), city.id(), at.p.getX() + 4, at.p.getZ());
                dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, some.with(new Roster(List.of(some.roster().stacks().getFirst().withSize(2)))));
                dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
                var band = dev.primordia.neoforge.civ.war.Roamers.get(server, some.id()).orElseThrow();
                var bearer = dev.primordia.neoforge.civ.war.Roamers.bearer(band.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("They stand before the player"));
                helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.open(at.p, band, bearer), "Robbers speak");
                dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, bearer.getId(), "lord:send!");
                helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, band.id()).isEmpty(), "Eight sent at two beat them");
            };
            java.util.function.IntSupplier city1 = () -> dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, at.town),
                    tribe1 = () -> dev.primordia.neoforge.faction.Relations.get(server, dev.primordia.core.faction.Side.tribe(at.town.id()), dev.primordia.core.faction.Side.tribe(tribe.id())).meter();
            int c0 = city1.getAsInt(), t0 = tribe1.getAsInt();
            beat.accept(false);
            helper.assertTrue(city1.getAsInt() == c0 && tribe1.getAsInt() == t0, "Nobody was in danger, and nobody says thanks");
            beat.accept(true);
            helper.assertTrue(city1.getAsInt() >= c0 + dev.primordia.core.civ.rival.Thanks.Kind.CART.city && tribe1.getAsInt() == t0 + dev.primordia.core.civ.rival.Thanks.Kind.CART.tribe,
                    "City and tribe think better of the town: " + c0 + " to " + city1.getAsInt() + ", " + t0 + " to " + tribe1.getAsInt());
            helper.assertTrue(dev.primordia.neoforge.civ.rival.CityCrowd.forTestsLines(at.p, city).stream().anyMatch(l -> l.key().equals("saved.cart") && l.arg().equals(at.town.name())), "and people there speak of it");
            int c1 = city1.getAsInt(), t1 = tribe1.getAsInt();
            beat.accept(true);
            helper.assertTrue(city1.getAsInt() == c1 && tribe1.getAsInt() == t1, "They thank once a day: " + c1 + " to " + city1.getAsInt() + ", " + t1 + " to " + tribe1.getAsInt());
        } finally {
            if (camp[0] != null) dev.primordia.neoforge.tribe.RivalSavedData.get(server).remove(camp[0]); // the next test's land is nobody's
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
            unmeet(helper, at);
        }
        helper.succeed();
    }

    /** A city's leader whom a town holds: their city sends no lord, their side pays ransom for them or the town lets them go, and without a war they go home. */
    @GameTest(template = "floor", batch = "lord_captive")
    public static void aCaptiveLeaderIsRansomedOrLetGo(GameTestHelper helper) {
        Place at = place(helper, "Holdwall", 0, 0);
        var city = foeholm(helper, at, 2, 4);
        var server = at.p.server;
        try {
            String who = dev.primordia.neoforge.civ.war.Leaders.name(server, city.id());
            dev.primordia.neoforge.civ.war.LordCaptives.take(server, city.id(), at.town);
            var held = dev.primordia.neoforge.civ.war.LordCaptives.held(server, at.town.id());
            helper.assertTrue(held.size() == 1 && dev.primordia.neoforge.civ.war.LordCaptives.captive(server, city.id()) && dev.primordia.neoforge.civ.war.Leaders.hiding(server, city.id()), "Taken, they are the town's, and their city has nobody to send");
            int price = dev.primordia.neoforge.civ.war.LordCaptives.price(server, held.getFirst());
            helper.assertTrue(price == dev.primordia.core.civ.roam.CaptiveLord.ransom(city.level(), false, 0), "Their ransom goes by their city: " + price);
            var acts = dev.primordia.neoforge.civ.rival.WarTalk.peace(at.p, city, at.town);
            helper.assertTrue(acts.stream().anyMatch(a -> a.id().equals("captive:ransom:" + city.id()) && a.enabled() && a.label().contains(who)) && acts.stream().anyMatch(a -> a.id().equals("captive:free:" + city.id())),
                    "Whoever speaks for their side is offered both: " + acts.stream().map(a -> a.id()).toList());
            int fund = Money.fund(server, at.town.id());
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WarTalk.act(at.p, city, at.town, "captive:ransom:" + city.id()).isPresent() && Money.fund(server, at.town.id()) == fund + price, "Their side pays the town's fund: " + (Money.fund(server, at.town.id()) - fund));
            helper.assertTrue(!dev.primordia.neoforge.civ.war.LordCaptives.captive(server, city.id()) && !dev.primordia.neoforge.civ.war.Leaders.hiding(server, city.id()), "And they are home, and lead again");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WarTalk.act(at.p, city, at.town, "captive:ransom:" + city.id()).isEmpty() && Money.fund(server, at.town.id()) == fund + price, "Nobody is paid for twice");
            dev.primordia.neoforge.civ.war.LordCaptives.take(server, city.id(), at.town);
            int thinks = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, city, at.town);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.WarTalk.act(at.p, city, at.town, "captive:free:" + city.id()).isPresent() && !dev.primordia.neoforge.civ.war.LordCaptives.captive(server, city.id()), "Let go for nothing, they are home");
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.relation(server, dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(city.id()).orElseThrow(), at.town) == thinks + dev.primordia.core.civ.roam.CaptiveLord.GOODWILL, "And their city thinks better of the town");
            dev.primordia.neoforge.civ.war.LordCaptives.take(server, city.id(), at.town);
            dev.primordia.neoforge.civ.war.LordCaptives.newDay(server);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.LordCaptives.captive(server, city.id()) && !dev.primordia.neoforge.civ.war.Leaders.hiding(server, city.id()), "With no war between them, the next dawn sends them home");
        } finally {
            dev.primordia.neoforge.civ.war.LordCaptives.forTestsForget(server, java.util.Set.of(city.id()));
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, java.util.Set.of(city.id(), at.town.id()));
            unmeet(helper, at);
        }
        helper.succeed();
    }

    /**
     * Robbers go for one who travels alone near where they hide: they come up and want money, and whoever pays is left be. Others who get no
     * answer in money are fought by the traveller alone, and take a tenth of the purse of one they bring down.
     */
    @GameTest(template = "floor", batch = "meeting_band_alone", timeoutTicks = 4800)
    public static void robbersComeForOneAlone(GameTestHelper helper) {
        Place at = place(helper, "Lonewall", 0, 0);
        var city = foeholm(helper, at, 0, 4);
        var server = at.p.server;
        var level = helper.getLevel();
        java.util.Set<UUID> all = java.util.Set.of(city.id(), at.town.id());
        var hall = at.town.hall();
        int far = dev.primordia.core.civ.roam.RoamRules.HALL + 40; // nobody is gone for by their own Hall
        List<net.minecraft.world.level.ChunkPos> ground = new ArrayList<>();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) ground.add(new net.minecraft.world.level.ChunkPos((hall.x() >> 4) + x, (hall.z() + far >> 4) + z));
        ground.forEach(c -> level.setChunkForced(c.x, c.z, true));
        at.p.moveTo(hall.x() + 0.5, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hall.x(), hall.z() + far), hall.z() + far + 0.5);
        dev.primordia.neoforge.money.Money.earn(at.p, 1000, dev.primordia.core.money.MoneyRules.LOOT);
        dev.primordia.neoforge.civ.field.LordMeetings.forTestsOnRoad(at.p, true);
        int[] before = new int[1];
        UUID[] next = new UUID[1];
        Runnable over = () -> {
            ground.forEach(c -> level.setChunkForced(c.x, c.z, false));
            dev.primordia.neoforge.civ.field.LordMeetings.forTestsOnRoad(at.p, false);
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
            unmeet(helper, at);
        };
        helper.startSequence().thenExecuteAfter(20, () -> { // the ground is there by now
            try {
                helper.assertTrue(level.canSeeSky(at.p.blockPosition().above()), "They stand in the open");
                int purse = dev.primordia.neoforge.money.Money.balance(at.p);
                var first = dev.primordia.neoforge.civ.war.Roamers.forTestsBand(server, city.id(), city.id(), at.p.getX() + 6, at.p.getZ());
                dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
                helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, first.id()).map(r -> r.purpose().same(dev.primordia.core.civ.roam.Roamer.Goal.HUNT, at.p.getUUID())).orElse(false), "Robbers go for one alone: "
                        + dev.primordia.neoforge.civ.war.Roamers.get(server, first.id()).map(r -> r.purpose().toString()).orElse("gone") + " " + dev.primordia.neoforge.civ.field.LordMeetings.travellers(server));
                helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.forTestsRobbers(at.p), "They come up and call out");
                dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).orElse(-1), "lord:passage!");
                int paid = purse - dev.primordia.neoforge.money.Money.balance(at.p);
                helper.assertTrue(paid >= dev.primordia.core.field.MeetingRules.TOLL_LEAST && paid < purse / 8, "They are paid a small part of the purse: " + paid);
                helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.spared(at.p.getUUID(), first) && dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isEmpty(), "And leave whoever paid be");
                dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
                helper.assertFalse(dev.primordia.neoforge.civ.war.Roamers.get(server, first.id()).map(r -> r.purpose().goal() == dev.primordia.core.civ.roam.Roamer.Goal.HUNT).orElse(true), "They go back to what they were about");
                dev.primordia.neoforge.civ.war.Roamers.scattered(server, first.id());
                // Others come, and get a fight.
                next[0] = dev.primordia.neoforge.civ.war.Roamers.forTestsBand(server, city.id(), city.id(), at.p.getX() - 6, at.p.getZ()).id();
                dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
                helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.forTestsRobbers(at.p), "The next come up too");
                dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).orElse(-1), "lord:fight!");
                helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "One alone fights them where they stand");
                before[0] = dev.primordia.neoforge.money.Money.balance(at.p);
            } catch (RuntimeException e) {
                over.run();
                throw e;
            }
        }).thenExecuteAfter(40, () -> at.p.kill())
                .thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.busy(at.p.getUUID()), "It ends"))
                .thenExecute(() -> {
                    try {
                        helper.assertTrue(dev.primordia.neoforge.money.Money.balance(at.p) == before[0] - dev.primordia.core.field.MeetingRules.robbed(before[0]), "They took a tenth of the purse: " + before[0] + ", " + dev.primordia.neoforge.money.Money.balance(at.p));
                        helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, next[0]).filter(r -> dev.primordia.neoforge.civ.field.LordMeetings.spared(at.p.getUUID(), r)).isPresent(), "And go their way, leaving them be for now");
                    } finally {
                        over.run();
                    }
                }).thenSucceed();
    }

    /**
     * A lord on the road is spoken to: anyone hears what he is about. In a war a much stronger army sends him home with a word, and one that fights
     * him fights where they stand; beaten with too few left, his party is off the roads and his dead count for the war.
     */
    @GameTest(template = "floor", batch = "meeting_lord", timeoutTicks = 4800)
    public static void aLordOnTheRoadIsSpokenToAndFought(GameTestHelper helper) {
        Place at = place(helper, "Lordwall", 0, 0);
        var city = foeholm(helper, at, 8, 4);
        var server = at.p.server;
        java.util.Set<UUID> all = java.util.Set.of(city.id(), at.town.id());
        java.util.function.IntFunction<dev.primordia.core.civ.roam.Roamer> sets = n -> {
            var r = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, city.id(), at.p.getX() + 4, at.p.getZ());
            Squad first = r.roster().stacks().getFirst();
            var few = r.with(new Roster(List.of(first.withSize(n))));
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, few);
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            return dev.primordia.neoforge.civ.war.Roamers.get(server, few.id()).orElseThrow();
        };
        // Whoever beats a lord has what he carried: his money with the loot, every kind of his goods on the field, and those he held offer to serve.
        {
            var rich = sets.apply(2);
            Squad held = rich.roster().stacks().getFirst().withSize(3);
            held = new Squad(UUID.randomUUID(), held.rank(), held.troop(), 3, List.of(), held.species(), held.home(), 0, 0);
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, rich.with(new dev.primordia.core.civ.roam.Pack(300, java.util.Map.of("minecraft:clay_ball", 2, "minecraft:brick", 1), new Roster(List.of(held)), java.util.Map.of())));
            FieldForce ours = FieldForce.of(at.p, Presets.ALL.get("starter").apply(UUID.randomUUID()), 0x3F6FD8).orElseThrow(),
                    theirs = dev.primordia.neoforge.civ.field.LordMeetings.forTestsFoes(server, rich.id()).orElseThrow();
            List<Captured.Down> down = new ArrayList<>();
            for (FieldForce.Unit u : theirs.units()) down.add(new Captured.Down(theirs, u, u.count()));
            int fund = Money.fund(server, at.town.id()), crate = dev.primordia.core.civ.rival.TradeRoute.CRATE, willing = Armies.of(at.p).orElseThrow().captives().willing().size();
            dev.primordia.neoforge.civ.rival.TownNames.forTestsPut(server, at.town.id(), dev.primordia.core.civ.rival.TownName.NONE);
            AfterBattle.forTestsWon(server, ours, down);
            helper.assertTrue(dev.primordia.neoforge.civ.rival.TownNames.of(server, at.town.id()).points(dev.primordia.core.civ.rival.TownName.Side.COURAGE) == 0, "Beating two of his is nothing to speak of");
            var field = AfterBattle.forTestsField(at.p.getUUID()).orElseThrow();
            var left = dev.primordia.neoforge.civ.war.Roamers.get(server, rich.id()).orElseThrow().pack();
            var spoils = field.spoils();
            java.util.Map<String, Integer> lies = new java.util.HashMap<>();
            for (int i = 0; i < spoils.piles(); i++) if (spoils.goods(i) > 0) lies.merge(spoils.good(i), spoils.goods(i), Integer::sum);
            helper.assertTrue(field.numbers().money() >= 300 && Money.fund(server, at.town.id()) - fund == field.numbers().money(), "His 300 is in the loot: " + field.numbers().money());
            helper.assertTrue(lies.getOrDefault("minecraft:clay_ball", 0) >= 2 * crate && lies.getOrDefault("minecraft:brick", 0) >= crate, "Both kinds of his goods lie there: " + lies);
            helper.assertTrue(left.money() == 0 && left.crates().isEmpty() && left.captives().size() == 0, "He has none of it any more: " + left);
            helper.assertTrue(field.freed() == 1 && field.freed(field.caught().size() - 1) && field.caught().getLast().size() == 3 && field.held().size() == field.caught().size(), "The three he held are shown last, as freed: " + field.freed() + " of " + field.caught().size());
            // The leader takes two of the freed, no foes, and some of each kind of goods.
            List<Integer> who = new ArrayList<>(java.util.Collections.nCopies(field.caught().size(), 0));
            who.set(who.size() - 1, 2);
            int brick = spoils.piles() > 1 && spoils.good(1).equals("minecraft:brick") ? 1 : 0, clay0 = dev.primordia.neoforge.civ.war.PartyGoods.count(at.p, s -> s.is(net.minecraft.world.item.Items.CLAY_BALL)), brick0 = dev.primordia.neoforge.civ.war.PartyGoods.count(at.p, s -> s.is(net.minecraft.world.item.Items.BRICK));
            AfterBattle.forTestsShow(at.p);
            AfterBattle.take(at.p, new dev.primordia.neoforge.network.AfterBattleTakePayload(who, java.util.Set.of(), brick == 1 ? 3 : 2, 0, List.of(brick == 1 ? 2 : 3)));
            var now = Armies.of(at.p).orElseThrow().captives();
            helper.assertTrue(now.willing().size() == willing + 2, "Two of the freed come along, offering to serve: " + now);
            helper.assertTrue(dev.primordia.neoforge.civ.war.PartyGoods.count(at.p, s -> s.is(net.minecraft.world.item.Items.CLAY_BALL)) == clay0 + 3 && dev.primordia.neoforge.civ.war.PartyGoods.count(at.p, s -> s.is(net.minecraft.world.item.Items.BRICK)) == brick0 + 2,
                    "Three clay and two bricks are taken: " + (dev.primordia.neoforge.civ.war.PartyGoods.count(at.p, s -> s.is(net.minecraft.world.item.Items.CLAY_BALL)) - clay0) + ", " + (dev.primordia.neoforge.civ.war.PartyGoods.count(at.p, s -> s.is(net.minecraft.world.item.Items.BRICK)) - brick0));
            helper.assertTrue(AfterBattle.forTestsField(at.p.getUUID()).isEmpty(), "And that settles it");
            AfterBattle.forTestsWon(server, ours, down.stream().map(d -> new Captured.Down(d.force(), d.unit(), 500)).toList());
            helper.assertTrue(dev.primordia.neoforge.civ.rival.TownNames.of(server, at.town.id()).points(dev.primordia.core.civ.rival.TownName.Side.COURAGE) == dev.primordia.core.civ.rival.TownName.Deed.BEAT_THE_ODDS.by, "Beating many more than their own is");
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
        }
        var lord = sets.apply(2);
        var bearer = dev.primordia.neoforge.civ.war.Roamers.bearer(lord.id()).orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.open(at.p, lord, bearer), "He speaks");
        int speaker = dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).orElseThrow();
        helper.assertTrue(speaker == bearer.getId(), "through his bearer");
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, speaker, "lord:about");
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, speaker, "lord:fight!");
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, speaker, "lord:yield!");
        helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p) && dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).filter(r -> r.purpose().equals(lord.purpose())).isPresent(),
                "At peace nobody fights him or sends him anywhere");
        dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).filter(r -> r.x() == lord.x() && r.z() == lord.z()).isPresent(), "He stands still while he is spoken to: " + lord.x() + "," + lord.z() + " -> " + dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).map(r -> r.x() + "," + r.z() + " " + r.purpose()));
        dev.primordia.neoforge.civ.war.RealmWars.forTestsWar(server, city.id(), at.town.id());
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, speaker, "lord:yield!");
        var sent = dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).orElseThrow();
        helper.assertTrue(sent.purpose().same(dev.primordia.core.civ.roam.Roamer.Goal.HOME, city.id()) && dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isEmpty(),
                "In a war eight tell two to go home, and they go: " + sent.purpose());
        dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
        helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, lord.id()).filter(r -> r.purpose().goal() == dev.primordia.core.civ.roam.Roamer.Goal.HOME || r.purpose().goal() == dev.primordia.core.civ.roam.Roamer.Goal.FLEE).isPresent(), "and stay on that road, or run while the eight are this near");
        // A lord with a party stronger than the player's army comes after it by himself: pay, or be attacked.
        helper.assertTrue(!dev.primordia.neoforge.civ.field.LordMeetings.forTestsLook(at.p), "Two who were sent home call out to nobody");
        var strong = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, city.id(), at.p.getX() + 4, at.p.getZ());
        dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, strong.with(new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.PATROL, city.id(), strong.x(), strong.z(), 0)));
        java.util.function.BooleanSupplier calls = () -> {
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            return dev.primordia.neoforge.civ.field.LordMeetings.forTestsLook(at.p);
        };
        helper.assertTrue(!calls.getAsBoolean(), "By their own Hall, and far from his side's land, he leaves them be");
        // For the rest the Hall is far off and his city near. Both are back before the next tick.
        var towns = dev.primordia.neoforge.civ.TownSavedData.get(server);
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var hall = at.town.hall();
        var town = towns.get(at.town.id()).orElseThrow();
        rivals.put(rivals.get(city.id()).orElseThrow().at((int) at.p.getX() + 140, hall.y(), (int) at.p.getZ()));
        helper.assertTrue(!calls.getAsBoolean(), "By their Hall he leaves them be, near his land too");
        towns.put(town.withHall(new dev.primordia.core.civ.Town.Hall(hall.dim(), hall.x() - 1000, hall.y(), hall.z())));
        // Out of sight, 110 blocks off, he still sets out against an army in his side's land, and against one that besieges its city.
        var weighs = (java.util.function.Function<dev.primordia.core.civ.roam.Roamer.Goal, dev.primordia.core.civ.roam.Roamer.Purpose>) goal -> {
            dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, strong.at(at.p.getX() + 110, at.p.getZ()).with(new dev.primordia.core.civ.roam.Roamer.Purpose(goal, city.id(), strong.x(), strong.z(), 0)));
            dev.primordia.neoforge.civ.war.Roamers.forTestsLook(server);
            return dev.primordia.neoforge.civ.war.Roamers.get(server, strong.id()).orElseThrow().purpose();
        };
        UUID army = Armies.of(at.p).orElseThrow().id();
        var sets110 = weighs.apply(dev.primordia.core.civ.roam.Roamer.Goal.PATROL);
        helper.assertTrue(sets110.same(dev.primordia.core.civ.roam.Roamer.Goal.HUNT, army), "He sets out against an army in his land: " + sets110);
        rivals.put(rivals.get(city.id()).orElseThrow().at((int) at.p.getX() + 90, hall.y(), (int) at.p.getZ()));
        dev.primordia.neoforge.civ.war.Sieges.forTestsDeclared(server, city.id(), at.town.id(), hall.dim(), at.p.blockPosition());
        towns.put(town); // by their Hall he hunts nobody, so this is for the city
        var relief = weighs.apply(dev.primordia.core.civ.roam.Roamer.Goal.PATROL);
        dev.primordia.neoforge.civ.war.Sieges.forTestsForget(server, city.id());
        towns.put(town.withHall(new dev.primordia.core.civ.Town.Hall(hall.dim(), hall.x() - 1000, hall.y(), hall.z())));
        helper.assertTrue(relief.same(dev.primordia.core.civ.roam.Roamer.Goal.DEFEND, city.id()), "and comes to the help of a city they besiege: " + relief);
        rivals.put(rivals.get(city.id()).orElseThrow().at((int) at.p.getX() + 140, hall.y(), (int) at.p.getZ()));
        dev.primordia.neoforge.civ.war.Roamers.forTestsPut(server, strong);
        boolean called = calls.getAsBoolean();
        towns.put(town);
        rivals.put(rivals.get(city.id()).orElseThrow().at(city.x(), city.y(), city.z()));
        helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, strong.id()).orElseThrow().purpose().same(dev.primordia.core.civ.roam.Roamer.Goal.HUNT, Armies.of(at.p).orElseThrow().id()), "He goes for the army");
        helper.assertTrue(strong.roster().size() >= 15 && called && dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isPresent(), "A lord with " + strong.roster().size() + " calls out to eight");
        int caller = dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).orElseThrow();
        helper.assertTrue(!dev.primordia.neoforge.civ.field.LordMeetings.open(at.p, strong, dev.primordia.neoforge.civ.war.Roamers.bearer(strong.id()).orElseThrow()), "It is his talk, not the player's");
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, caller, "lord:yield!");
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, caller, "lord:passage!");
        helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isPresent(), "Nobody sends him home, and an empty purse buys nothing");
        dev.primordia.neoforge.money.Money.earn(at.p, 1000, dev.primordia.core.money.MoneyRules.DEBUG);
        int purse = dev.primordia.neoforge.money.Money.balance(at.p);
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, caller, "lord:passage!");
        int paid = purse - dev.primordia.neoforge.money.Money.balance(at.p);
        helper.assertTrue(paid >= purse * 0.075 - 1 && paid <= purse * 0.375 + 1 && dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isEmpty(), "Safe passage is paid from the purse: " + paid + " of " + purse);
        helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.forTestsParted(at.p, dev.primordia.neoforge.civ.war.RealmWars.side(server, city.id())) && !dev.primordia.neoforge.civ.field.LordMeetings.forTestsLook(at.p),
                "and no lord of that side calls out again for now");
        // Another, and the troops are sent at him without their leader: it is settled at once.
        var third = sets.apply(2);
        helper.assertTrue(third.purpose().same(dev.primordia.core.civ.roam.Roamer.Goal.FLEE, Armies.of(at.p).orElseThrow().id()), "Two run from eight: " + third.purpose());
        var thirds = dev.primordia.neoforge.civ.war.Roamers.bearer(third.id()).orElseThrow();
        helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.open(at.p, third, thirds), "The next one speaks");
        int dna = dev.primordia.neoforge.data.Evolution.get(at.p).dna();
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, thirds.getId(), "lord:send!");
        helper.assertTrue(dev.primordia.neoforge.data.Evolution.get(at.p).dna() == dna + dev.primordia.core.progress.CivFirsts.LORD_DNA, "The first lord beaten pays DNA: " + (dev.primordia.neoforge.data.Evolution.get(at.p).dna() - dna));
        helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, third.id()).isEmpty() && dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isEmpty() && !dev.primordia.neoforge.civ.field.Meetings.busy(at.p.getUUID()),
                "Eight sent at two beat them, and the two are off the roads");
        // Another lord, and this one is fought.
        var second = sets.apply(3);
        var his = dev.primordia.neoforge.civ.war.Roamers.bearer(second.id()).orElseThrow();
        UUID us = dev.primordia.neoforge.civ.war.TownSides.id(server, at.town.id()), them = dev.primordia.neoforge.civ.war.RealmWars.side(server, city.id());
        helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.open(at.p, second, his), "He speaks too");
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, his.getId(), "lord:fight!");
        helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "Too few for a battlefield, they fight here");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "It ends"))
                .thenExecuteAfter(20, () -> {
                    try {
                        var left = dev.primordia.neoforge.civ.war.Roamers.get(server, second.id());
                        var war = dev.primordia.neoforge.civ.war.RealmWars.state(server).war(us, them).orElseThrow();
                        int dead = war.a().equals(them) ? war.lostA() : war.lostB();
                        helper.assertTrue(left.isEmpty(), "Three could not go on even whole: beaten, his party is off the roads: " + left);
                        helper.assertTrue(dead >= 0 && dead <= 5, "and whoever of theirs is dead counts for the war, of the two sent at and the three fought: " + dead);
                        helper.assertTrue(dev.primordia.neoforge.civ.field.LordMeetings.forTestsSpeaker(at.p).isEmpty() && !dev.primordia.neoforge.civ.field.Meetings.busy(at.p.getUUID()), "The meeting is over");
                        helper.assertTrue(helper.getLevel().getEntitiesOfClass(CreatureEntity.class, at.p.getBoundingBox().inflate(60), CreatureEntity::isBattling).isEmpty(), "All are put away again");
                    } finally {
                        dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
                        dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(server, all);
                        dev.primordia.neoforge.civ.war.TownSides.forTestsForget(server, all);
                        unmeet(helper, at);
                    }
                }).thenSucceed();
    }

    /** A lord who is no ruler is asked to leave their side: one who says yes is the leader's companion, their troops offer to serve, and an heir leads their city (docs/winning-a-lord-over.md). */
    @GameTest(template = "floor", batch = "meeting_win_over", timeoutTicks = 600)
    public static void aLordIsWonOver(GameTestHelper helper) {
        Place at = place(helper, "Winhold", 0, 0);
        var one = foeholm(helper, at, 0, 4);
        // A Barracks with a Jail, for his troops to wait in.
        TownSavedData.get(at.p.server).addBuilding(at.town.id(), new TownBuilding.Placed(TownBuilding.BARRACKS, new CityPlan.Plot(CityPlan.Quarter.SOUTH_WEST, 3, 0), UUID.randomUUID(), true, false, false, "", dev.primordia.core.civ.war.CaptiveRules.JAIL_LEVEL));
        var server = at.p.server;
        var two = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Farholm", one.species(), 0xC83A32, dev.primordia.core.civ.rival.RivalTrait.BUILDER, one.dim(),
                one.x() + 200, one.y(), one.z(), 1, 1, 4, List.of(TownBuilding.HOUSE), dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        dev.primordia.neoforge.civ.rival.RivalCityData.get(server).put(two);
        java.util.Set<UUID> all = java.util.Set.of(one.id(), two.id(), at.town.id());
        try {
            dev.primordia.neoforge.civ.rival.Civilizations.ensure(server, List.of(one, two));
            helper.assertTrue(dev.primordia.neoforge.civ.rival.Civilizations.together(server, one.id(), two.id()), "The two cities are one side");
            var city = dev.primordia.neoforge.civ.rival.Civilizations.isSeat(server, one.id()) ? two : one;
            var seat = city == one ? two : one;
            var r = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, city.id(), at.p.getX() + 4, at.p.getZ());
            dev.primordia.neoforge.civ.war.Roamers.forTestsTick(server);
            var ruler = dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, seat.id(), at.p.getX() + 40, at.p.getZ());
            var lord = dev.primordia.neoforge.civ.war.Leaders.of(server, city.id()).orElseThrow();
            Money.earnFund(server, at.town.id(), 100000, dev.primordia.core.money.MoneyRules.DEBUG);
            for (var c : List.of(city, seat)) dev.primordia.neoforge.civ.rival.RivalCities.addRelation(server, c.id(), at.town.id(), 60 - dev.primordia.neoforge.civ.rival.RivalCities.relation(server, c, at.town), "test");
            var offer = dev.primordia.neoforge.civ.war.WonOver.offer(at.p, r, at.town).orElseThrow();
            helper.assertTrue(offer.no().isEmpty() && offer.price() > 0 && offer.chance() > 0.4 && offer.peace(), "A lord who thinks well of the town can be asked, for a price: " + offer.no().map(net.minecraft.network.chat.Component::getString) + " " + offer.chance());
            helper.assertTrue(dev.primordia.neoforge.civ.war.WonOver.offer(at.p, ruler, at.town).orElseThrow().no().isPresent(), "Never one who rules");
            ServerPlayer other = TestPlayers.mock(helper);
            helper.assertTrue(dev.primordia.neoforge.civ.war.WonOver.offer(other, r, at.town).orElseThrow().no().isPresent(), "Only the town's leader asks");
            // He says no.
            int fund = Money.fund(server, at.town.id()), thought = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, seat, at.town);
            helper.assertTrue(dev.primordia.neoforge.civ.war.WonOver.ask(at.p, r, at.town, () -> 0.99).equals(java.util.Optional.of(false)), "With no luck he says no");
            helper.assertTrue(Money.fund(server, at.town.id()) == fund && dev.primordia.neoforge.civ.rival.RivalCities.relation(server, seat, at.town) == thought - dev.primordia.core.civ.roam.WinOverRules.ASKED,
                    "Nothing is paid, and his ruler thinks less of the town for trying: " + dev.primordia.neoforge.civ.rival.RivalCities.relation(server, seat, at.town));
            helper.assertTrue(dev.primordia.neoforge.civ.war.WonOver.offer(at.p, r, at.town).orElseThrow().no().isPresent() && dev.primordia.neoforge.civ.war.WonOver.ask(at.p, r, at.town, () -> 0).isEmpty()
                    && dev.primordia.neoforge.civ.war.WonOver.forTestsReadsBack(server), "Nobody asks him again at once, and that is kept as written");
            // He says yes.
            dev.primordia.neoforge.civ.war.WonOver.forTestsForget(server);
            int heroes = dev.primordia.neoforge.civ.hero.Heroes.owned(server, at.p.getUUID()).size(), room = dev.primordia.neoforge.civ.war.Garrisons.jailRoom(server, at.town.id()), his = r.roster().size();
            thought = dev.primordia.neoforge.civ.rival.RivalCities.relation(server, seat, at.town);
            helper.assertTrue(dev.primordia.neoforge.civ.war.WonOver.ask(at.p, r, at.town, () -> 0).equals(java.util.Optional.of(true)), "With luck he says yes");
            var mine = dev.primordia.neoforge.civ.hero.Heroes.owned(server, at.p.getUUID());
            helper.assertTrue(mine.size() == heroes + 1, "The leader has one more hero: " + mine.size());
            var hero = mine.get(mine.size() - 1);
            helper.assertTrue(hero.name().equals(lord.name()) && hero.pay() > 0 && dev.primordia.neoforge.civ.war.WonOver.was(server, hero.id()), "It is the lord by name, paid as one who was hired: " + hero);
            helper.assertTrue(helper.getLevel().getEntity(hero.id()) instanceof CreatureEntity c && at.p.getUUID().equals(c.getOwnerUUID()), "His body follows the leader");
            helper.assertTrue(Money.fund(server, at.town.id()) == fund - offer.price(), "The fund paid his price: " + (fund - Money.fund(server, at.town.id())));
            helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCities.relation(server, seat, at.town) == thought - dev.primordia.core.civ.roam.WinOverRules.TAKEN, "His ruler thinks much less of the town");
            helper.assertTrue(dev.primordia.neoforge.civ.war.Roamers.get(server, r.id()).isEmpty(), "His party is off the roads");
            var heir = dev.primordia.neoforge.civ.war.Leaders.of(server, city.id()).orElseThrow();
            helper.assertTrue(!heir.id().equals(lord.id()) && !heir.name().equals(lord.name()), "Somebody else leads his city: " + heir);
            int came = dev.primordia.neoforge.civ.war.Garrisons.of(server, at.town.id()).jail().willing().size();
            helper.assertTrue(came == Math.min(his, room) && came > 0, "His troops offer to serve, as many as the Jail has room for: " + came + " of " + his + ", room " + room);
            helper.assertTrue(dev.primordia.neoforge.civ.war.WonOver.offer(at.p, dev.primordia.neoforge.civ.war.Roamers.forTestsLord(server, city.id(), at.p.getX() + 4, at.p.getZ()), at.town).orElseThrow().no().isPresent(), "The heir is not asked in their first days");
            // He never leads anything again, and is forgotten when he is no hero any more.
            dev.primordia.neoforge.civ.war.WonOver.forTestsDawn(server);
            helper.assertTrue(dev.primordia.neoforge.civ.war.WonOver.was(server, hero.id()) && dev.primordia.neoforge.civ.war.Leaders.of(server, city.id()).orElseThrow().id().equals(heir.id()), "A dawn changes nothing");
            dev.primordia.neoforge.civ.hero.Heroes.dismiss(server, hero.id());
            dev.primordia.neoforge.civ.war.WonOver.forTestsDawn(server);
            helper.assertTrue(!dev.primordia.neoforge.civ.war.WonOver.was(server, hero.id()) && dev.primordia.neoforge.civ.war.Leaders.of(server, city.id()).orElseThrow().id().equals(heir.id()), "Sent away he is gone, and his city keeps its heir");
        } finally {
            dev.primordia.neoforge.civ.war.WonOver.forTestsForget(server);
            dev.primordia.neoforge.civ.war.Roamers.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.Leaders.forTestsForget(server, all);
            // Two cities this close together change how far apart the world's cities count as being, which the tests after this one go by.
            for (var c : List.of(one, two)) {
                dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(server, c.id());
                dev.primordia.neoforge.civ.rival.RivalActs.Data.get(server).forget(c.id());
                dev.primordia.neoforge.civ.rival.RivalCityData.get(server).forgetCity(c.id());
            }
            dev.primordia.neoforge.civ.war.RealmWars.forTestsForget(server, all);
            dev.primordia.neoforge.civ.war.TownSides.forTestsForget(server, all);
            unmeet(helper, at);
        }
        helper.succeed();
    }

    private static void openGround(net.minecraft.server.level.ServerLevel level, dev.primordia.core.civ.Town.Hall hall, boolean loaded) {
        for (int x = -2; x <= 3; x++) for (int z = -1; z <= 5; z++) level.setChunkForced((hall.x() >> 4) + x, (hall.z() >> 4) + z, loaded);
    }

    /** Neither army nor city is left for the tests after this one. */
    static void unmeet(GameTestHelper helper, Place at) {
        openGround(helper.getLevel(), at.town.hall(), false);
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(at.p.server);
        rivals.all().stream().filter(c -> c.name().equals("Foeholm")).map(dev.primordia.core.civ.rival.RivalCity::id).toList().forEach(rivals::forgetCity);
        Garrisons.forget(at.p.server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.assertTrue(Armies.of(at.p).isEmpty(), "Their army is gone with their town");
    }

    /** At night a leader with ears is warned of somebody they only hear, and told who it is once they see them. */
    @GameTest(template = "floor", batch = "meeting_heard", timeoutTicks = 400)
    public static void aLeaderHearsAnArmyAtNight(GameTestHelper helper) {
        Place at = place(helper, "Hearwall", 0, 0);
        UUID foes = meet(helper, at, 5, 4, 55);
        var server = at.p.server;
        var body = dev.primordia.neoforge.form.Forms.genome(at.p);
        var none = dev.primordia.core.skill.ScoutRules.Notice.NONE;
        SkillGameTests.atNight(helper.getLevel(), () -> {
            dev.primordia.neoforge.form.Forms.set(at.p, java.util.Optional.of(Presets.ALL.get("starter").apply(at.p.getUUID())));
            helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsKnown(at.p, foes) == none, "Too dark to see them from there");
            dev.primordia.neoforge.form.Forms.set(at.p, java.util.Optional.of(SkillGameTests.with(at.p, "ears_round")));
            helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsKnown(at.p, foes) == dev.primordia.core.skill.ScoutRules.Notice.HEARD, "Ears hear them");
            dev.primordia.neoforge.form.Forms.set(at.p, java.util.Optional.of(SkillGameTests.with(at.p, "eyes_owl")));
            helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsKnown(at.p, foes) == dev.primordia.core.skill.ScoutRules.Notice.SEEN, "and night eyes see them");
        });
        dev.primordia.neoforge.form.Forms.set(at.p, body);
        unmeet(helper, at);
        helper.succeed();
    }

    /** Two small armies meet: their leader is asked first, and up to eight a side fight where they stand. Who falls has fallen on both sides. */
    @GameTest(template = "floor", batch = "meeting_small", timeoutTicks = 4800)
    public static void smallArmiesFightWhereTheyMeet(GameTestHelper helper) {
        Place at = place(helper, "Meetwall", 0, 0);
        UUID foes = meet(helper, at, 5, 4, 14);
        var server = at.p.server;
        int before = Armies.number(server, Armies.of(at.p).orElseThrow()), there = foesLeft(server, foes);
        java.util.Set<dev.primordia.core.battle.Side> sides = java.util.EnumSet.noneOf(dev.primordia.core.battle.Side.class);
        helper.onEachTick(() -> {
            if (dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p)) helper.getLevel().getEntitiesOfClass(CreatureEntity.class, at.p.getBoundingBox().inflate(60), CreatureEntity::isBattling).stream().map(CreatureEntity::combatSide).filter(java.util.Objects::nonNull).forEach(sides::add);
        });
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> {
                    helper.assertTrue(before == 5 && there >= 1, before + " against " + there);
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "fight!");
                    helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "Too few for a battlefield, they fight here");
                }).thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "It ends"))
                .thenExecute(() -> {
                    int now = Armies.of(at.p).map(a -> Armies.number(server, a)).orElse(0), left = foesLeft(server, foes);
                    helper.assertTrue(now < before || left < there, "Somebody fell: " + now + " of " + before + ", " + left + " of " + there);
                    helper.assertTrue(at.p.level() == helper.getLevel(), "Nobody went anywhere");
                    helper.assertTrue(sides.size() > 1, "They strike and guard by sides: " + sides);
                    helper.assertTrue(helper.getLevel().getEntitiesOfClass(CreatureEntity.class, at.p.getBoundingBox().inflate(60), CreatureEntity::isBattling).isEmpty(), "All are put away again");
                }).thenExecuteAfter(60, () -> {
                    helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p), "They fight only once");
                    helper.assertTrue(!dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "and the others may go on");
                    unmeet(helper, at);
                }).thenSucceed();
    }

    /** A town's party of Veterans stands a few steps from the fire of a hideout with three crates, by the road between two cities. */
    private static dev.primordia.core.civ.roam.Hideout hideout(GameTestHelper helper, Place at) {
        meet(helper, at, 12, 4, 4000);
        var server = at.p.server;
        level(helper, at);
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var a = rivals.all().stream().filter(c -> c.name().equals("Foeholm")).findFirst().orElseThrow();
        Armies.of(at.p).ifPresent(p -> Armies.forTestsPut(server, p.with(p.roster().each(s -> Squad.trained(s.id(), Squad.Rank.CHAMPION, java.util.Optional.empty(), s.size(), s.species(), s.home())))));
        var b = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Foeholm", a.species(), 0xC83A32, a.trait(), a.dim(), a.x() + 400, a.y(), a.z(), 1, 1, 4, List.of(TownBuilding.HOUSE),
                dev.primordia.core.sim.Stockpile.EMPTY, 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, Long.MAX_VALUE, true);
        rivals.put(b);
        double x = at.p.getX() + 7, z = at.p.getZ();
        var one = Squad.levies(UUID.randomUUID(), 5, a.species(), new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SPECIES, a.species()));
        var band = new dev.primordia.core.civ.roam.Roamer(UUID.randomUUID(), dev.primordia.core.civ.roam.Roamer.Kind.BAND, a.id(), "Foeholm", new dev.primordia.core.civ.war.Roster(List.of(one)),
                new dev.primordia.core.civ.roam.Roamer.Purpose(dev.primordia.core.civ.roam.Roamer.Goal.LURK, b.id(), x, z, 0), a.dim(), x, z, x, z, 0, 0, 0, 0, java.util.Optional.empty());
        var h = dev.primordia.neoforge.civ.war.Hideouts.forTestsSettle(server, a.id(), b.id(), band);
        dev.primordia.neoforge.civ.war.Hideouts.change(server, h.id(), o -> o.stashed("minecraft:sand", 3));
        at.p.setInvulnerable(true);
        return h;
    }

    /** Where each town's player fights, whose chunks are kept loaded until then. */
    private static final java.util.Map<UUID, BlockPos> grounds = new java.util.HashMap<>();

    /** The player and their army go where the ground is level all round, clear of every other test's walls and lids: a fight goes far. */
    static void level(GameTestHelper helper, Place at) {
        var level = helper.getLevel();
        int x = at.p.getBlockX(), z = at.p.getBlockZ(), floor = level.getMinBuildHeight() + 4;
        while (!levelAt(level, x, z, floor)) {
            x -= 16;
            helper.assertTrue(x > at.p.getBlockX() - 1600, "There is level ground near");
        }
        held(level, x, z, true);
        grounds.put(at.town.id(), new BlockPos(x, floor, z));
        at.p.moveTo(x + 0.5, floor, z + 0.5);
        double px = at.p.getX(), pz = at.p.getZ();
        Armies.of(at.p).ifPresent(p -> Armies.forTestsPut(at.p.server, p.at(px, pz)));
    }

    private static boolean levelAt(net.minecraft.server.level.ServerLevel level, int x, int z, int floor) {
        for (int dx = -40; dx <= 40; dx += 4) for (int dz = -40; dz <= 40; dz += 4) {
            level.getChunk(x + dx >> 4, z + dz >> 4);
            if (level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz) != floor) return false;
        }
        return true;
    }

    private static void held(net.minecraft.server.level.ServerLevel level, int x, int z, boolean held) {
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.setChunkForced((x >> 4) + dx, (z >> 4) + dz, held);
    }

    private static CreatureEntity chief(GameTestHelper helper, dev.primordia.core.civ.roam.Hideout h) {
        return dev.primordia.neoforge.civ.war.Hideouts.chief(h.id()).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("Nobody stands at the fire"));
    }

    /** The player steps up to the chief at the fire and goes in. */
    private static void raid(GameTestHelper helper, Place at, dev.primordia.core.civ.roam.Hideout h) {
        step(helper, at, h, "raid!");
    }

    /** The player steps up to the chief at the fire and says something. */
    private static void step(GameTestHelper helper, Place at, dev.primordia.core.civ.roam.Hideout h, String says) {
        CreatureEntity chief = chief(helper, h);
        at.p.moveTo(chief.getX() - 3, chief.getY(), chief.getZ());
        dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, chief.getId(), says);
    }

    private static boolean fightsHere(Place at) {
        return dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p);
    }

    private static int asked(Place at) {
        return dev.primordia.neoforge.civ.field.HideoutRaid.forTestsAsked(at.p).orElseThrow(() -> new net.minecraft.gametest.framework.GameTestAssertException("Their chief has not come yet"));
    }

    private static void leaveHideout(GameTestHelper helper, Place at, dev.primordia.core.civ.roam.Hideout h) {
        dev.primordia.neoforge.civ.war.Hideouts.forTestsForget(at.p.server, h.id());
        helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, at.p.getBoundingBox().inflate(60)).forEach(net.minecraft.world.entity.Entity::discard);
        BlockPos ground = grounds.remove(at.town.id());
        held(helper.getLevel(), ground.getX(), ground.getZ(), false);
        unmeet(helper, at);
    }

    private static int likes(Place at, dev.primordia.core.civ.roam.Hideout h) {
        var server = at.p.server;
        return dev.primordia.neoforge.civ.rival.RivalCities.relation(server, dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(h.a()).orElseThrow(), at.town);
    }

    /** What is left where a hideout fell: nothing of it but its crates, and two cities that are glad. */
    private static void fell(GameTestHelper helper, Place at, dev.primordia.core.civ.roam.Hideout h, int fund, int liked) {
        var server = at.p.server;
        helper.assertTrue(dev.primordia.neoforge.civ.war.Hideouts.get(server, h.id()).isEmpty(), "The hideout is gone");
        helper.assertTrue(!dev.primordia.neoforge.civ.war.Hideouts.forTestsOpen(server, h.a(), h.b(), 9), "And no robbers come to its road for a while");
        int sand = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, at.p.getBoundingBox().inflate(40), i -> i.getItem().is(net.minecraft.world.item.Items.SAND)).stream().mapToInt(i -> i.getItem().getCount()).sum()
                + at.p.getInventory().countItem(net.minecraft.world.item.Items.SAND);
        helper.assertTrue(sand == 48, "Its three crates lie there: " + sand);
        helper.assertTrue(Money.fund(server, at.town.id()) > fund, "The chest is the town's");
        helper.assertTrue(likes(at, h) > liked, "Its cities are glad of it: " + liked + ", now " + likes(at, h));
    }

    /** Ten go into a hideout. Their chief comes last and offers to fight the player alone, and with the chief the others give up. */
    @GameTest(template = "floor", batch = "hideout_alone", timeoutTicks = 6000)
    public static void aHideoutFallsWithItsChief(GameTestHelper helper) {
        Place at = place(helper, "Lonewall", 0, 0);
        var h = hideout(helper, at);
        var server = at.p.server;
        int fund = Money.fund(server, at.town.id()), liked = likes(at, h);
        CreatureEntity[] alone = {null};
        helper.startSequence().thenWaitUntil(() -> chief(helper, h))
                .thenExecute(() -> {
                    helper.assertTrue(dev.primordia.neoforge.civ.war.Hideouts.get(server, h.id()).orElseThrow().known().contains(at.p.getUUID()), "Whoever comes this near has seen it");
                    raid(helper, at, h);
                    helper.assertTrue(fightsHere(at) && dev.primordia.neoforge.civ.war.Hideouts.busy(h.id()), "They fight");
                }).thenWaitUntil(() -> asked(at))
                .thenExecute(() -> {
                    var chief = (CreatureEntity) helper.getLevel().getEntity(asked(at));
                    helper.assertTrue(chief.isInvulnerable(), "Nobody strikes while the chief talks");
                    float plain = chief.getMaxHealth();
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, chief.getId(), "alone!");
                    helper.assertTrue(!chief.isInvulnerable(), "The two of them fight");
                    helper.assertTrue(Math.abs(chief.getHealth() - plain * dev.primordia.core.civ.roam.HideoutRules.aloneHealth(1)) < 0.1, "The chief is tougher alone: " + chief.getHealth() + ", not " + plain);
                    var own = helper.getLevel().getEntitiesOfClass(CreatureEntity.class, at.p.getBoundingBox().inflate(60), c -> c.isBattling() && !c.isInvulnerable() && c != chief).getFirst();
                    float health = chief.getHealth();
                    chief.hurt(helper.getLevel().damageSources().mobAttack(own), 5);
                    helper.assertTrue(chief.getHealth() == health, "Nobody else has a part in it");
                    alone[0] = chief;
                }).thenWaitUntil(() -> {
                    if (alone[0].isAlive()) { // a chief may turn a blow aside, so one is not always enough
                        alone[0].invulnerableTime = 0;
                        alone[0].hurt(helper.getLevel().damageSources().playerAttack(at.p), 10_000);
                    }
                    helper.assertTrue(!fightsHere(at), "It ends");
                })
                .thenExecute(() -> {
                    fell(helper, at, h, fund, liked);
                    leaveHideout(helper, at, h);
                }).thenSucceed();
    }

    /** If the player won't fight the chief alone everybody fights to the last. */
    @GameTest(template = "floor", batch = "hideout_all", timeoutTicks = 6000)
    public static void aHideoutIsFoughtToTheLast(GameTestHelper helper) {
        Place at = place(helper, "Lastwall", 0, 0);
        var h = hideout(helper, at);
        int fund = Money.fund(at.p.server, at.town.id()), liked = likes(at, h);
        helper.startSequence().thenWaitUntil(() -> chief(helper, h))
                .thenExecute(() -> raid(helper, at, h))
                .thenWaitUntil(() -> asked(at))
                .thenExecute(() -> {
                    var last = helper.getLevel().getEntitiesOfClass(CreatureEntity.class, at.p.getBoundingBox().inflate(60), c -> c.isBattling() && c.isInvulnerable());
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, asked(at), "all!");
                    last.forEach(c -> c.setHealth(1)); // the army can lose this one, and that is another test's
                })
                .thenWaitUntil(() -> helper.assertTrue(!fightsHere(at), "It ends"))
                .thenExecute(() -> {
                    fell(helper, at, h, fund, liked);
                    leaveHideout(helper, at, h);
                }).thenSucceed();
    }

    /** Ten of many may be sent in without the player, and count for ten. A hideout they win falls as a fought one does. */
    @GameTest(template = "floor", batch = "hideout_sent", timeoutTicks = 1200)
    public static void aHideoutFallsToTroopsSentIn(GameTestHelper helper) {
        Place at = place(helper, "Sentfold", 0, 0);
        var h = hideout(helper, at);
        var server = at.p.server;
        int fund = Money.fund(server, at.town.id()), liked = likes(at, h), before = Armies.number(server, Armies.of(at.p).orElseThrow());
        FieldForce all = FieldForce.of(at.p, Presets.ALL.get("starter").apply(UUID.randomUUID()), 0).orElseThrow();
        FieldForce.Unit first = all.units().getFirst();
        FieldForce half = new FieldForce(all.body(), 0, all.nature(), List.of(new FieldForce.Unit(first.troop(), first.count() / 2, false, first.squad())), all.ledger(), List.of());
        double whole = dev.primordia.neoforge.civ.field.SentTroops.forTestsStrength(server, all), part = dev.primordia.neoforge.civ.field.SentTroops.forTestsStrength(server, half);
        helper.assertTrue(whole > 0 && Math.abs(part / whole - half.strength() / all.strength()) < 0.01, "Only those who go count: " + part + " of " + whole);
        helper.startSequence().thenWaitUntil(() -> chief(helper, h))
                .thenExecute(() -> {
                    step(helper, at, h, "send!");
                    helper.assertTrue(!fightsHere(at), "It is over at once");
                    helper.assertTrue(Armies.of(at.p).map(a -> Armies.number(server, a)).orElse(0) >= before - 10, "No more than ten went in");
                    fell(helper, at, h, fund, liked);
                    AfterBattle.forTestsLeft(at.p);
                    leaveHideout(helper, at, h);
                }).thenSucceed();
    }

    /** Whoever the chief beats alone lives, and has lost. */
    @GameTest(template = "floor", batch = "hideout_beaten", timeoutTicks = 6000)
    public static void whoTheChiefBeatsAloneLives(GameTestHelper helper) {
        Place at = place(helper, "Fallwall", 0, 0);
        var h = hideout(helper, at);
        helper.startSequence().thenWaitUntil(() -> chief(helper, h))
                .thenExecute(() -> raid(helper, at, h))
                .thenWaitUntil(() -> asked(at))
                .thenExecute(() -> {
                    var chief = (CreatureEntity) helper.getLevel().getEntity(asked(at));
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, chief.getId(), "alone!");
                    at.p.setInvulnerable(false);
                    at.p.invulnerableTime = 0;
                    at.p.hurt(helper.getLevel().damageSources().mobAttack(chief), 10_000);
                    helper.assertTrue(at.p.isAlive() && at.p.getHealth() >= 1, "They live: " + at.p.getHealth());
                    at.p.setInvulnerable(true);
                }).thenWaitUntil(() -> helper.assertTrue(!fightsHere(at), "It ends"))
                .thenExecute(() -> {
                    helper.assertTrue(dev.primordia.neoforge.civ.war.Hideouts.get(at.p.server, h.id()).isPresent() && !dev.primordia.neoforge.civ.war.Hideouts.busy(h.id()), "The robbers keep their hideout");
                    leaveHideout(helper, at, h);
                }).thenSucceed();
    }

    /** Whoever leaves has lost: the robbers keep their hideout, and others make up for the fallen. */
    @GameTest(template = "floor", batch = "hideout_left", timeoutTicks = 2400)
    public static void aHideoutIsKeptAgainstWhoLeaves(GameTestHelper helper) {
        Place at = place(helper, "Turnwall", 0, 0);
        var h = hideout(helper, at);
        var server = at.p.server;
        int full = h.roster().size();
        helper.startSequence().thenWaitUntil(() -> chief(helper, h))
                .thenExecute(() -> raid(helper, at, h))
                .thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.war.Hideouts.get(server, h.id()).orElseThrow().roster().fit(dev.primordia.neoforge.clock.WorldClock.day(server)) < full, "One of them falls"))
                .thenExecute(() -> at.p.moveTo(at.p.getX(), at.p.getY(), at.p.getZ() + 120))
                .thenWaitUntil(() -> helper.assertTrue(!fightsHere(at), "It ends"))
                .thenExecute(() -> {
                    var left = dev.primordia.neoforge.civ.war.Hideouts.get(server, h.id()).orElseThrow();
                    helper.assertTrue(!dev.primordia.neoforge.civ.war.Hideouts.busy(h.id()) && left.crates() == 3, "They keep it and what they have");
                    helper.assertTrue(Armies.of(at.p).map(a -> a.state() == Party.State.HOME).orElse(true), "The player's army goes home");
                    leaveHideout(helper, at, h);
                }).thenSucceed();
    }

    /** Troops sent to fight do it without their leader and at once. It costs both sides, a won one leaves a field to choose from, and the beaten army's raid is off. */
    @GameTest(template = "floor", batch = "meeting_sent", timeoutTicks = 1200)
    public static void troopsFightWithoutTheirLeader(GameTestHelper helper) {
        Place at = place(helper, "Sendwall", 0, 0);
        UUID foes = meet(helper, at, 20, 4, 14);
        var server = at.p.server;
        int before = Armies.number(server, Armies.of(at.p).orElseThrow()), there = foesLeft(server, foes);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> {
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "send!");
                    int now = Armies.of(at.p).map(a -> Armies.number(server, a)).orElse(0), left = foesLeft(server, foes);
                    helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.busy(at.p.getUUID()) && at.p.level() == helper.getLevel(), "It is over at once, and nobody went anywhere");
                    helper.assertTrue(before == 20 && there >= 1 && left < there && now >= before - 12, "So many against so few win: " + now + " of " + before + ", " + left + " of " + there);
                    helper.assertTrue(dev.primordia.neoforge.civ.war.RivalArmies.homeward(server, foes) && !dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "The beaten go home");
                    helper.assertTrue(Armies.of(at.p).isPresent(), "and the winners stay out");
                    helper.assertTrue(AfterBattle.forTestsField(at.p.getUUID()).isPresent(), "They have a field to look over");
                    AfterBattle.forTestsLeft(at.p);
                    unmeet(helper, at);
                }).thenSucceed();
    }

    /** Sent against too many they are beaten: they go home with fewer, and nothing is won. */
    @GameTest(template = "floor", batch = "meeting_sent_lost", timeoutTicks = 200)
    public static void troopsSentAgainstTooManyAreBeaten(GameTestHelper helper) {
        Place at = place(helper, "Sentwick", 0, 0);
        UUID foes = meet(helper, at, 4, 40, 600);
        var server = at.p.server;
        FieldForce ours = FieldForce.of(at.p, Presets.ALL.get("starter").apply(UUID.randomUUID()), 0x3F6FD8).orElseThrow(),
                theirs = dev.primordia.neoforge.civ.field.Meetings.forTestsFoes(server, foes).orElseThrow();
        UUID party = Armies.of(at.p).orElseThrow().id();
        double own = dev.primordia.neoforge.civ.field.SentTroops.forTestsStrength(server, ours), against = dev.primordia.neoforge.civ.field.SentTroops.forTestsStrength(server, theirs);
        helper.assertTrue(own * 1.15 < against, own + " against " + against);
        helper.assertTrue(!dev.primordia.neoforge.civ.field.SentTroops.forTestsFight(at.p, ours, theirs, 1), "Not even with all the luck");
        int left = Armies.get(server, party).map(a -> Armies.number(server, a)).orElseGet(() -> Garrisons.of(server, at.town.id()).roster().fit(Garrisons.day(server, at.town.id())));
        helper.assertTrue(Armies.of(at.p).isEmpty() && left == 1, "Six in ten fell, rounded up, and one goes home: " + left);
        helper.assertTrue(AfterBattle.forTestsField(at.p.getUUID()).isEmpty() && !dev.primordia.neoforge.civ.war.RivalArmies.homeward(server, foes), "They have nothing of it, and the raid goes on");
        unmeet(helper, at);
        helper.succeed();
    }

    /** Whoever walks away from their own in a fight has lost it, and the raid they stood in the way of goes on. */
    @GameTest(template = "floor", batch = "meeting_left", timeoutTicks = 1200)
    public static void whoLeavesASmallFightLosesIt(GameTestHelper helper) {
        Place at = place(helper, "Leavewall", 0, 0);
        UUID foes = meet(helper, at, 5, 4, 14);
        var server = at.p.server;
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> {
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "fight!");
                    at.p.moveTo(at.p.getX(), at.p.getY(), at.p.getZ() + 100);
                }).thenWaitUntil(() -> helper.assertTrue(!dev.primordia.neoforge.civ.field.Meetings.forTestsFightsHere(at.p) && !dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "It ends"))
                .thenExecute(() -> {
                    helper.assertTrue(Armies.of(at.p).map(a -> a.state() == Party.State.HOME).orElse(true), "The player's army goes home");
                    helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityData.get(server).all().stream().flatMap(c -> c.roster().army().stream()).anyMatch(a -> a.id().equals(foes) && !a.home()), "Theirs marches on");
                    unmeet(helper, at);
                }).thenSucceed();
    }

    /** A rival's soldier has the health its body gives, as a player's has, and every ready-made body gets fair room in the ranks. */
    @GameTest(template = "floor", batch = "garrison_bodies")
    public static void bodiesAreFairInABattle(GameTestHelper helper) {
        var guard = Troop.all().stream().filter(t -> t.role().group() == Troop.Group.LINE && t.tier() == 1).findFirst().orElseThrow();
        var squad = new dev.primordia.core.civ.war.Squad(UUID.randomUUID(), dev.primordia.core.civ.war.Squad.Rank.at(1), java.util.Optional.of(guard), 8, java.util.List.of(), UUID.randomUUID(), null, 0, 0);
        dev.primordia.neoforge.entity.Presets.ALL.forEach((name, make) -> {
            var body = make.apply(UUID.randomUUID());
            CreatureEntity c = Armies.fighter(helper.getLevel(), UUID.randomUUID(), squad, body, 0).orElseThrow();
            double part = dev.primordia.core.part.StatCalculator.profile(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE).stats().health();
            helper.assertTrue(Math.abs(c.getMaxHealth() - part * guard.health()) < 0.1, name + " has " + c.getMaxHealth() + ", its body gives " + part * guard.health());
            double[] stands = dev.primordia.core.anim.BodyFit.stands(body, c.rig());
            helper.assertTrue(stands[0] > 0.2 && stands[0] < 5 && stands[1] > 0.4 && stands[1] < 8, name + " is " + stands[0] + " wide and " + stands[1] + " long");
            Armies.forget(c);
        });
        helper.succeed();
    }

    /** The leader of a won fight chooses who and what comes along. More than can be guarded or carried is refused, and a weapon is only put on at a Nest. */
    @GameTest(template = "floor", batch = "won_field", timeoutTicks = 200)
    public static void aWonFieldIsChosenFrom(GameTestHelper helper) {
        Place at = place(helper, "Spoilwick", 0, 0);
        UUID foes = meet(helper, at, 12, 40, 600);
        var server = at.p.server;
        // Any kind of weapon can lie among the spoils, so its body can wear every one.
        var body = Presets.ALL.get("starter").apply(UUID.randomUUID());
        for (String part : List.of("primordia:arm_claw", "primordia:detail_tail_club", "primordia:acid_sac")) body = dev.primordia.core.genome.GenomeEdits.addPart(body, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get(part).orElseThrow());
        dev.primordia.neoforge.form.Forms.set(at.p, java.util.Optional.of(body));
        helper.assertTrue(dev.primordia.neoforge.weapon.Weapons.fits(java.util.Optional.of(body)).size() == dev.primordia.core.weapon.Piece.Family.values().length, "It can wear any weapon: " + dev.primordia.neoforge.weapon.Weapons.fits(java.util.Optional.of(body)));
        FieldForce ours = FieldForce.of(at.p, Presets.ALL.get("starter").apply(UUID.randomUUID()), 0x3F6FD8).orElseThrow(),
                theirs = dev.primordia.neoforge.civ.field.Meetings.forTestsFoes(server, foes).orElseThrow();
        List<Captured.Down> down = new ArrayList<>();
        for (FieldForce.Unit u : theirs.units()) {
            for (int i = 0; i < u.count(); i++) theirs.ledger().fell(server, u, false);
            down.add(new Captured.Down(theirs, u, u.count()));
        }
        at.p.getInventory().clearContent();
        int food = Armies.of(at.p).orElseThrow().food();
        AfterBattle.forTestsWon(server, ours, down);
        var field = AfterBattle.forTestsField(at.p.getUUID()).orElseThrow();
        List<Integer> one = new ArrayList<>(java.util.Collections.nCopies(field.caught().size(), 0)), all = field.caught().stream().map(Squad::size).toList();
        one.set(one.size() - 1, 1);
        AfterBattle.take(at.p, new dev.primordia.neoforge.network.AfterBattleTakePayload(one, java.util.Set.of(), 0, 0));
        helper.assertTrue(AfterBattle.forTestsField(at.p.getUUID()).isPresent(), "Nobody chooses before they have seen it");
        AfterBattle.forTestsShow(at.p);
        boolean arms = !field.spoils().weapons().isEmpty();
        AfterBattle.take(at.p, new dev.primordia.neoforge.network.AfterBattleTakePayload(one, arms ? java.util.Set.of(0) : java.util.Set.of(), 2, 1));
        Party now = Armies.of(at.p).orElseThrow();
        helper.assertTrue(now.captives().size() == 1, "One captive comes along and the others go free: " + now.captives().size());
        helper.assertTrue(now.food() == food + 8, "One load of food: " + (now.food() - food));
        long goods = dev.primordia.neoforge.civ.war.PartyGoods.of(at.p).rows().stream().mapToLong(dev.primordia.neoforge.civ.war.GoodsStore.Row::count).sum();
        helper.assertTrue(goods == 2 && at.p.getInventory().isEmpty(), "Two of the good, with the party: " + goods);
        var weapons = dev.primordia.neoforge.weapon.Weapons.book(server, at.p.getUUID());
        helper.assertTrue(!arms || weapons.wornBy(at.p.getUUID()).isEmpty() && weapons.weapons().size() == 1, "and the weapon comes home, on nobody");
        if (arms) {
            // This is open country, where a Nest of the world's own may stand.
            for (var q : net.minecraft.core.BlockPos.betweenClosed(at.p.blockPosition().offset(-dev.primordia.neoforge.entity.NestBlock.EDIT_RANGE, -3, -dev.primordia.neoforge.entity.NestBlock.EDIT_RANGE), at.p.blockPosition().offset(dev.primordia.neoforge.entity.NestBlock.EDIT_RANGE, 3, dev.primordia.neoforge.entity.NestBlock.EDIT_RANGE)))
                if (helper.getLevel().getBlockState(q).is(dev.primordia.neoforge.Primordia.NEST.get())) helper.getLevel().setBlockAndUpdate(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            helper.assertFalse(dev.primordia.neoforge.weapon.Weapons.act(at.p, dev.primordia.neoforge.network.WeaponActPayload.Act.WEAR, weapons.weapons().getFirst().id(), at.p.getUUID(), ""), "It isn't put on out here");
            var here = at.p.blockPosition();
            var was = helper.getLevel().getBlockState(here);
            helper.getLevel().setBlockAndUpdate(here, dev.primordia.neoforge.Primordia.NEST.get().defaultBlockState());
            boolean on = dev.primordia.neoforge.weapon.Weapons.act(at.p, dev.primordia.neoforge.network.WeaponActPayload.Act.WEAR, weapons.weapons().getFirst().id(), at.p.getUUID(), "");
            helper.getLevel().setBlockAndUpdate(here, was);
            helper.assertTrue(on && dev.primordia.neoforge.weapon.Weapons.book(server, at.p.getUUID()).wornBy(at.p.getUUID()).size() == 1, "It is at a Nest");
        }
        helper.assertTrue(AfterBattle.forTestsField(at.p.getUUID()).isEmpty(), "It is settled once");

        // Asked for more than can be: they keep who they have, and get the best load.
        Armies.forTestsPut(server, now.with(Captives.NONE));
        AfterBattle.forTestsWon(server, ours, down);
        AfterBattle.forTestsShow(at.p);
        int most = AfterBattle.forTestsField(at.p.getUUID()).orElseThrow().numbers().carried();
        AfterBattle.take(at.p, new dev.primordia.neoforge.network.AfterBattleTakePayload(all.stream().map(n -> 99).toList(), java.util.Set.of(77), 9999, 0));
        helper.assertTrue(Armies.of(at.p).orElseThrow().captives().size() <= 6 && Armies.of(at.p).orElseThrow().food() <= now.food() + 8 * most, "Nobody takes more than there is");
        unmeet(helper, at);
        helper.succeed();
    }

    /** A won fight brings captives, who are missing in their city. They go to the Jail, some come to serve, others are sold or let go, and a beaten party loses them. */
    @GameTest(template = "floor", batch = "captives", timeoutTicks = 200)
    public static void captivesAreTakenHeldAndSold(GameTestHelper helper) {
        Place at = place(helper, "Jailwall", 0, 0);
        UUID foes = meet(helper, at, 12, 40, 600);
        var server = at.p.server;
        at.eat(10_000);
        at.fund(100_000);
        Party army = Armies.of(at.p).orElseThrow();
        var rivals = dev.primordia.neoforge.civ.rival.RivalCityData.get(server);
        var city = rivals.all().stream().filter(c -> c.name().equals("Foeholm")).findFirst().orElseThrow();
        FieldForce ours = FieldForce.of(at.p, Presets.ALL.get("starter").apply(UUID.randomUUID()), 0x3F6FD8).orElseThrow(),
                theirs = dev.primordia.neoforge.civ.field.Meetings.forTestsFoes(server, foes).orElseThrow();
        List<Captured.Down> down = new ArrayList<>();
        int fell = 0;
        for (FieldForce.Unit u : theirs.units()) {
            for (int i = 0; i < u.count(); i++) theirs.ledger().fell(server, u, false);
            down.add(new Captured.Down(theirs, u, u.count()));
            fell += u.count();
        }
        helper.assertTrue(fell >= 8 && foesLeft(server, foes) == 0, "All of them are down: " + fell);
        Captured.won(server, theirs, List.of());
        int fund0 = Money.fund(server, at.town.id()), food0 = army.food();
        AfterBattle.forTestsWon(server, ours, down);
        var field = AfterBattle.forTestsField(at.p.getUUID()).orElseThrow();
        helper.assertTrue(field.caught().stream().mapToInt(Squad::size).sum() == fell && field.numbers().carried() > 12 * 64 && field.spoils().food() == dev.primordia.core.civ.war.LootRules.food(fell) && field.spoils().goods() > 0, "All there is to choose from is known: " + field);
        AfterBattle.forTestsLeft(at.p);
        helper.assertTrue(AfterBattle.forTestsField(at.p.getUUID()).isEmpty(), "Whoever goes without choosing");
        Party now = Armies.of(at.p).orElseThrow();
        int found = Money.fund(server, at.town.id()) - fund0;
        helper.assertTrue(found > 0 && now.food() == food0 + field.spoils().food(), "has all of it, as there is room: " + found);
        int want = Math.min(6, fell), got = now.captives().size();
        helper.assertTrue(got == want && now.roster().size() == 12, "As many as twelve can guard: " + got + " of " + fell);
        helper.assertTrue(now.captives().all().stacks().stream().allMatch(s -> s.home().id().equals(city.id()) && Garrisons.look(server, s).isPresent()), "It is known whose they are and what they look like: " + now.captives().all().stacks());
        long today = dev.primordia.neoforge.clock.WorldClock.day(server);
        var after = rivals.get(city.id()).orElseThrow();
        helper.assertTrue(after.roster().size() == city.roster().size() - got && after.roster().away(today + 2) == city.roster().away(today) - got && after.guards(today) == city.guards(today), "Their city has lost them, and the others mend: " + after.roster().size());
        Captured.won(server, ours, down);
        helper.assertTrue(Armies.of(at.p).orElseThrow().captives().size() == Math.min(6, got * 2) || got == 6, "Another fight brings no more than they can guard");
        helper.assertTrue(Armies.forTestsReads(server), "Captives are read as they were written");

        // Home: no Jail before the Barracks is raised.
        var hall = at.town.hall();
        at.p.moveTo(hall.x() + 3, hall.y(), hall.z() + 3);
        Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().at(at.p.getX(), at.p.getZ()));
        Squad one = Armies.of(at.p).orElseThrow().captives().all().stacks().getFirst();
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(captive(PartyDraft.What.HAND_OVER, true, one, 1))), "There is no Jail");
        TownSavedData data = TownSavedData.get(server);
        data.buildings(at.town.id()).forEach(b -> data.putBuilding(at.town.id(), b.finished(2)));
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(captive(PartyDraft.What.HAND_OVER, true, one, 1))) && at.garrison().jail().size() == 1, "A level 2 Barracks has one");
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(move(true, army.roster().stacks().getFirst(), 12))), "Captives can't be left alone on the road");
        SaveCorpusWriter.snapshot(server);
        helper.assertTrue(Garrisons.forTestsReads(server), "and so is the Jail");

        // Dawns: they eat, and sooner or later the common ones offer to serve.
        int left = Armies.of(at.p).orElseThrow().captives().size();
        for (int i = 0; i < 12; i++) Garrisons.dawn(server, at.town);
        now = Armies.of(at.p).orElseThrow();
        helper.assertTrue(now.captives().size() + at.garrison().jail().size() <= left + 1, "Nobody is added");
        Roster before = now.roster();
        Captives known = new Captives(new Roster(List.of(foe(one, 4))), new Roster(List.of(foe(one, 2))));
        Armies.forTestsPut(server, now.with(known));
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(captive(PartyDraft.What.ENLIST, true, one, 5))), "Those who offered are taken in");
        now = Armies.of(at.p).orElseThrow();
        helper.assertTrue(now.roster().size() == before.size() + 2 && now.captives().size() == 4 && now.captives().willing().isEmpty(), "both of them, and nobody who didn't");
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(captive(PartyDraft.What.FREE, true, one, 1))) && Armies.of(at.p).orElseThrow().captives().size() == 3, "One is let go");

        // Sold to a city: only with whoever buys beside them.
        CreatureEntity chief = dev.primordia.neoforge.Primordia.CREATURE.get().create(helper.getLevel());
        chief.moveTo(at.p.position());
        helper.getLevel().addFreshEntity(chief);
        int fund = Money.fund(server, at.town.id());
        dev.primordia.neoforge.civ.war.Ransoms.open(at.p, rivals.get(city.id()).orElseThrow(), chief);
        int each = dev.primordia.core.civ.CivTuning.money(dev.primordia.core.civ.war.CaptiveRules.ransom(one));
        var buyer = rivals.get(city.id()).orElseThrow();
        dev.primordia.neoforge.civ.rival.Markets.forTestsPurse(server, buyer, 2 * each - 1);
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(captive(PartyDraft.What.HAND_OVER, true, one, 2))), "The city can't pay for two today");
        dev.primordia.neoforge.civ.rival.Markets.forTestsPurse(server, buyer, 2 * each);
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(captive(PartyDraft.What.HAND_OVER, true, one, 2))), "Two are sold");
        helper.assertTrue(dev.primordia.neoforge.civ.rival.Markets.purse(server, buyer) == 0, "and its purse is empty");
        helper.assertTrue(rivals.get(city.id()).orElseThrow().roster().size() == buyer.roster().size() + 2, "They serve their own city again");
        helper.assertTrue(each > 0 && Money.fund(server, at.town.id()) == fund + 2 * each && Armies.of(at.p).orElseThrow().captives().size() == 1 && at.garrison().jail().size() <= 1, "and the city pays for each: " + each);
        chief.discard();

        // Beaten, a party's captives are free.
        Armies.fought(server, Armies.of(at.p).orElseThrow(), Armies.Outcome.LOST);
        helper.assertTrue(Armies.all(server).stream().filter(x -> x.id().equals(army.id())).allMatch(x -> x.captives().isEmpty()) && at.garrison().jail().size() <= 1, "The last one is free");
        unmeet(helper, at);
        helper.succeed();
    }

    /** Raiders a town beats off go to its Jail, as far as it has room. */
    @GameTest(template = "floor", batch = "captives_raid", timeoutTicks = 100)
    public static void beatenRaidersGoToTheJail(GameTestHelper helper) {
        Place at = place(helper, "Barwall", 0, 0);
        UUID foes = meet(helper, at, 12, 40, 600);
        var server = at.p.server;
        UUID city = dev.primordia.neoforge.civ.rival.RivalCityData.get(server).all().stream().filter(c -> c.name().equals("Foeholm")).findFirst().orElseThrow().id();
        TownSavedData data = TownSavedData.get(server);
        data.buildings(at.town.id()).forEach(b -> data.putBuilding(at.town.id(), b.finished(2)));
        int there = foesLeft(server, foes);
        fate(0, () -> dev.primordia.neoforge.civ.war.RivalArmies.forTestsRaided(server, city, there, at.town));
        helper.assertTrue(at.garrison().jail().size() == Math.min(16, there), "The " + there + " are in the Jail: " + at.garrison().jail().size());
        unmeet(helper, at);
        helper.succeed();
    }

    /** Does something while each of the fallen dies by this chance, 0 or 1, whatever its tier. */
    static void fate(int dies, Runnable what) {
        var was = dev.primordia.core.civ.war.WoundTuning.now();
        dev.primordia.core.civ.war.WoundTuning.use(new dev.primordia.core.civ.war.WoundTuning(1, 0, dies == 1 ? 0 : 1e12, 0, 0, 0));
        try {
            what.run();
        } finally {
            dev.primordia.core.civ.war.WoundTuning.use(was);
        }
    }

    private static PartyDraft.Step captive(PartyDraft.What what, boolean mine, Squad s, int n) {
        return new PartyDraft.Step(what, mine, s.species(), PartyDraft.kind(s), "", n);
    }

    private static Squad foe(Squad like, int n) {
        return new Squad(UUID.randomUUID(), like.rank(), like.troop(), n, List.of(), like.species(), like.home(), 0, 0);
    }

    @GameTest(template = "floor", batch = "meeting_field", timeoutTicks = 24000)
    public static void armiesMeetAndGoToABattlefield(GameTestHelper helper) {
        Place at = place(helper, "Fieldmeet", 0, 0);
        UUID foes = meet(helper, at, 30, 40, 14);
        var server = at.p.server;
        var met = at.p.position();
        int before = Armies.number(server, Armies.of(at.p).orElseThrow()), there = foesLeft(server, foes);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> {
                    helper.assertTrue(before == 30 && there >= 8, before + " against " + there);
                    FieldForce them = dev.primordia.neoforge.civ.field.Meetings.forTestsFoes(server, foes).orElseThrow();
                    List<String> told = dev.primordia.neoforge.civ.field.Outlook.forTestsNotes(at.p, FieldForce.of(at.p, them.body(), 0x3F6FD8).orElseThrow(), them);
                    helper.assertTrue(told.stream().anyMatch(s -> s.startsWith("The hour: ")) && told.stream().anyMatch(s -> s.startsWith("They are ")), "They are told of the hour and of who they fight: " + told);
                    dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "fight!");
                    helper.assertTrue(Fields.phase(at.p).isPresent(), "They go to a battlefield");
                }).thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(20, () -> Fields.soundHorn(at.p))
                .thenWaitUntil(() -> helper.assertTrue(Fields.decided(at.p) && Fields.leave(at.p), "It ends")).thenExecuteAfter(20, () -> {
                    helper.assertTrue(at.p.position().distanceTo(met) < 3, "Back where they met");
                    int now = Armies.of(at.p).map(a -> Armies.number(server, a)).orElse(0), left = foesLeft(server, foes);
                    // Outnumbered, their commander may lead them off the field before anybody falls. Then they are on their way home.
                    boolean home = dev.primordia.neoforge.civ.rival.RivalCityData.get(server).all().stream().flatMap(c -> c.roster().army().stream()).noneMatch(a -> a.id().equals(foes) && !a.home());
                    helper.assertTrue(left < there || home, "They lost some or left: " + now + " of " + before + ", " + left + " of " + there);
                    helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isEmpty(), "and nobody asks again at once");
                    helper.assertTrue(!dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "and the others may go on");
                    unmeet(helper, at);
                }).thenSucceed();
    }

    /** Leaving a battlefield is losing, before the horn and after it. The ground is made beside the ticks, which a test server runs far faster: hence the time. */
    @GameTest(template = "floor", batch = "meeting_left_forming", timeoutTicks = 24000)
    public static void whoLeavesBeforeTheHornLoses(GameTestHelper helper) {
        leaveTheField(helper, "Earlyleave", false);
    }

    @GameTest(template = "floor", batch = "meeting_left_battle", timeoutTicks = 24000)
    public static void whoLeavesABattleLoses(GameTestHelper helper) {
        leaveTheField(helper, "Lateleave", true);
    }

    private static void leaveTheField(GameTestHelper helper, String name, boolean horn) {
        Place at = place(helper, name, 0, 0);
        UUID foes = meet(helper, at, 30, 40, 14);
        var server = at.p.server;
        var met = at.p.position();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).isPresent(), "They talk"))
                .thenExecute(() -> dev.primordia.neoforge.civ.rival.CityTalk.act(at.p, dev.primordia.neoforge.civ.field.Meetings.forTestsSpeaker(at.p).orElseThrow(), "fight!"))
                .thenWaitUntil(() -> helper.assertTrue(at.p.level() instanceof FieldLevel, "Brought there")).thenExecuteAfter(20, () -> {
                    if (horn) Fields.soundHorn(at.p);
                }).thenExecuteAfter(40, () -> at.p.teleportTo(helper.getLevel(), met.x, met.y, met.z, 0, 0))
                .thenWaitUntil(() -> helper.assertTrue(Fields.phase(at.p).isEmpty() && !dev.primordia.neoforge.civ.war.RivalArmies.held(foes), "It ends"))
                .thenExecute(() -> {
                    helper.assertTrue(Armies.of(at.p).map(a -> a.state() == Party.State.HOME).orElse(true), "The player's army goes home");
                    helper.assertTrue(dev.primordia.neoforge.civ.rival.RivalCityData.get(server).all().stream().flatMap(c -> c.roster().army().stream()).anyMatch(a -> a.id().equals(foes) && !a.home()), "Theirs marches on");
                    unmeet(helper, at);
                }).thenSucceed();
    }

    static int foesLeft(net.minecraft.server.MinecraftServer server, UUID army) {
        return dev.primordia.neoforge.civ.war.RivalArmies.units(server, army).stream().mapToInt(dev.primordia.neoforge.civ.war.RivalArmies.Unit::fit).sum();
    }

    /** Out of every town and city. */
    private static final int OUT = 400;

    private static void load(ServerLevel level, int x, int z, boolean on) {
        for (int cx = x - 48 >> 4; cx <= x + 48 >> 4; cx++) for (int cz = z - 48 >> 4; cz <= z + 48 >> 4; cz++) level.setChunkForced(cx, cz, on);
    }

    /** A party stays in the street while its leader is over a roof, and comes down from one. */
    @GameTest(template = "floor", batch = "garrison_roof", timeoutTicks = 1450)
    public static void aPartyStaysOffTheRoofs(GameTestHelper helper) {
        Place at = place(helper, "Roofwall", 0, 12);
        var server = at.p.server;
        var level = helper.getLevel();
        int x = at.town.hall().x() + OUT, z = at.town.hall().z() - 9000; // far from the cities of other tests: in one only the flag bearer walks along
        load(level, x, z, true);
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        // A house 13 wide and 7 high with a parapet, on open ground.
        List<net.minecraft.core.BlockPos> house = new ArrayList<>();
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) for (int dy = 0; dy <= 7; dy++) {
            boolean rim = Math.max(Math.abs(dx), Math.abs(dz)) == 6;
            if (rim || dy == 6) house.add(new net.minecraft.core.BlockPos(x + dx, y + dy, z + dz));
        }
        house.forEach(b -> level.setBlockAndUpdate(b, net.minecraft.world.level.block.Blocks.SANDSTONE.defaultBlockState()));
        at.p.setNoGravity(true);
        at.p.moveTo(x - 20, y, z);
        Squad like = at.serve(3, FOOT);
        List<Squad> kinds = Troop.all().stream().limit(4).map(t -> Squad.trained(UUID.randomUUID(), like.rank(), java.util.Optional.of(t), 3, like.species(), like.home())).toList();
        Party army = new Party(UUID.randomUUID(), at.town.id(), Party.Leader.player(at.p.getUUID()), new Roster(kinds), Party.State.MARCH, level.dimension().location().toString(), at.p.getX(), at.p.getZ(), 100, 0, 0, dev.primordia.core.civ.war.Captives.NONE);
        java.util.function.Supplier<List<CreatureEntity>> all = () -> java.util.stream.Stream.concat(Armies.bearer(army.id()).stream(), Armies.forTestsColumn(army.id()).stream()).toList();
        boolean[] over = {false};
        int[] seen = {0};
        CreatureEntity[] up = {null};
        helper.onEachTick(() -> {
            if (over[0]) for (CreatureEntity c : all.get()) seen[0] = Math.max(seen[0], c.blockPosition().getY() - y);
        });
        helper.startSequence().thenExecuteAfter(40, () -> {
            Armies.forTestsPut(server, army);
            Armies.forTestsTick(server);
            Armies.forTestsTick(server);
            helper.assertTrue(all.get().size() == 5, "They stand there: " + all.get().size());
            at.p.moveTo(x, y + 14, z); // up over the house
            over[0] = true;
        }).thenExecuteAfter(900, () -> {
            over[0] = false;
            helper.assertTrue(seen[0] <= 2, "Nobody was put on the roof: " + seen[0]);
            CreatureEntity b = Armies.bearer(army.id()).orElseThrow();
            helper.assertTrue(Math.hypot(b.getX() - x, b.getZ() - z) < 20, "They wait below: " + b.position());
            for (CreatureEntity c : all.get()) c.moveTo(x + 0.5, y + 7, z + 0.5);
        }).thenExecuteAfter(120, () -> {
            for (CreatureEntity c : all.get()) helper.assertTrue(c.getY() < y + 3, "All of them came down: " + c.position());
            // Whoever is put down there is put beside it, and one of another tribe's people who is up there comes down.
            helper.assertTrue(dev.primordia.neoforge.tribe.Rivals.stand(level, x, z, y).getY() == y && dev.primordia.neoforge.tribe.Rivals.stand(level, x + 6, z + 1, y).getY() == y, "Beside the house, not on it: " + dev.primordia.neoforge.tribe.Rivals.stand(level, x, z, y).subtract(new BlockPos(x, y, z)) + ", " + dev.primordia.neoforge.tribe.Rivals.stand(level, x + 6, z + 1, y).subtract(new BlockPos(x, y, z)));
            CreatureEntity folk = Primordia.CREATURE.get().create(level);
            folk.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(UUID.randomUUID()));
            folk.setGroupOwner(dev.primordia.core.ownership.Owner.settlement(UUID.randomUUID()));
            folk.setPersistenceRequired();
            folk.moveTo(x + 2.5, y + 7, z + 0.5);
            level.addFreshEntity(folk);
            up[0] = folk;
        }).thenExecuteAfter(230, () -> { // looked at every 100 ticks, and passed over while it is in the air, hopping onto the parapet: so two looks
            helper.assertTrue(up[0].isAlive() && up[0].getY() < y + 3, "One of the people came down: " + up[0].position());
            up[0].discard();
            house.forEach(b -> level.setBlockAndUpdate(b, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
            load(level, x, z, false);
            Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().with(Party.State.HOME));
        }).thenSucceed();
    }

    /** A party of this many good troops stands with its leader, far from every town. */
    private static Party beside(GameTestHelper helper, Place at, int n) {
        Squad like = at.serve(1, FOOT);
        Party army = new Party(UUID.randomUUID(), at.town.id(), Party.Leader.player(at.p.getUUID()),
                new Roster(List.of(Squad.trained(UUID.randomUUID(), Squad.Rank.CHAMPION, java.util.Optional.of(FOOT), n, like.species(), like.home()))),
                Party.State.MARCH, helper.getLevel().dimension().location().toString(), at.p.getX(), at.p.getZ(), 100, 0, 0, dev.primordia.core.civ.war.Captives.NONE);
        Armies.forTestsPut(at.p.server, army);
        return army;
    }

    /** Whoever raids a tribe's camp has their party with them: it beats the camp, writes down who fell, and carries off the goods. */
    @GameTest(template = "floor", batch = "garrison_camp_raid", timeoutTicks = 6000)
    public static void aPartyFightsInACamp(GameTestHelper helper) {
        Place at = place(helper, "Raidwall", 0, 12);
        var server = at.p.server;
        var level = helper.getLevel();
        int x = at.town.hall().x() + OUT, y = at.town.hall().y(), z = at.town.hall().z() + OUT;
        load(level, x, z, true);
        at.p.setNoGravity(true);
        at.p.setInvulnerable(true);
        at.p.moveTo(x + 14, y, z);
        UUID folk = UUID.randomUUID(), maker = UUID.randomUUID();
        var body = Presets.ALL.get("starter").apply(maker);
        dev.primordia.neoforge.species.SpeciesRegistry.get(server).player(maker, folk, body, body, body.name(), "TRIBAL");
        var city = new dev.primordia.core.civ.rival.RivalCity(UUID.randomUUID(), "Lootburg", folk, 0, dev.primordia.core.civ.rival.RivalTrait.BUILDER, level.dimension().location().toString(), x + 90000, y, z, 2, 2, 24,
                dev.primordia.core.civ.rival.RivalCityRules.start(2).buildings(), dev.primordia.core.sim.Stockpile.of(java.util.Map.of(), dev.primordia.core.sim.Stockpile.DEFAULT_CAP), 0, -1, List.of(), "minecraft:clay_ball",
                dev.primordia.neoforge.clock.WorldClock.day(server), Long.MAX_VALUE, true);
        dev.primordia.neoforge.civ.rival.RivalCityData.get(server).put(city);
        dev.primordia.core.tribe.RivalTribe[] r = {null};
        Party[] army = {null};
        int[] most = {0}, took = {0};
        boolean[] laden = {false}, on = {false};
        java.util.function.Supplier<List<CreatureEntity>> camp = () -> level.getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(new BlockPos(x, y, z)).inflate(60),
                c -> c.isAlive() && dev.primordia.neoforge.tribe.RivalCamps.rivalOf(c).isPresent());
        helper.onEachTick(() -> {
            if (!on[0]) return;
            List<CreatureEntity> out = dev.primordia.neoforge.tribe.CampFight.forTestsOut(at.p);
            most[0] = Math.max(most[0], out.size());
            if (!camp.get().isEmpty()) took[0]++;
            laden[0] |= out.stream().anyMatch(c -> c.activity() == dev.primordia.core.anim.Activity.GIVE);
        });
        helper.startSequence().thenExecuteAfter(40, () -> {
            r[0] = dev.primordia.neoforge.tribe.Villages.forTests(level, city, new BlockPos(x, y, z)).placedAt(y);
            dev.primordia.neoforge.tribe.RivalSavedData.get(server).put(r[0]);
            army[0] = beside(helper, at, 24);
        }).thenExecuteAfter(60, () -> {
            helper.assertTrue(camp.get().size() >= 5, "The camp's people are out: " + camp.get().size());
            helper.assertTrue(dev.primordia.neoforge.tribe.CampFight.forTestsOut(at.p).isEmpty(), "Nobody fights before the raid");
            on[0] = true;
            helper.assertTrue(dev.primordia.neoforge.tribe.VillageRaids.forTestsRefusal(at.p, r[0]).isEmpty(), "They may raid it");
            dev.primordia.neoforge.tribe.VillageRaids.forTestsRaid(at.p, r[0], 0);
        }).thenWaitUntil(() -> helper.assertTrue(camp.get().isEmpty(), "Some of the camp still stand: " + camp.get().size() + ", after losing " + (24 - Armies.of(at.p).map(a -> Armies.number(server, a)).orElse(0)))).thenWaitUntil(() -> helper.assertTrue(laden[0], "They carry its goods to the Totem")).thenExecute(() -> {
            helper.assertTrue(most[0] > 0 && most[0] <= dev.primordia.core.field.MeetingRules.STEP_OUT, "Eight at most fought at once: " + most[0]);
            Party now = Armies.of(at.p).orElseThrow();
            System.out.println("Camp raid: " + Armies.number(server, now) + " of 24 can still fight, beaten after " + took[0] + " ticks");
            helper.assertTrue(now.id().equals(army[0].id()) && Armies.number(server, now) > 0 && now.state() == Party.State.MARCH, "The party is still out");
            at.p.moveTo(x + 200, y, z); // the raid is left, and they are a record again
        }).thenExecuteAfter(300, () -> {
            helper.assertTrue(dev.primordia.neoforge.tribe.CampFight.forTestsOut(at.p).isEmpty() && !dev.primordia.neoforge.tribe.CampFight.fights(army[0].id()), "Everybody is put away");
            dev.primordia.neoforge.civ.rival.RivalCityWorld.forget(server, city.id());
            dev.primordia.neoforge.tribe.RivalSavedData.get(server).remove(r[0].id());
            load(level, x, z, false);
            Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().with(Party.State.HOME));
        }).thenSucceed();
    }

    /** At any tribe's camp a blow is enough for the party to join in. When its leader leaves, it stops. */
    @GameTest(template = "floor", batch = "garrison_camp_blow", timeoutTicks = 500)
    public static void aBlowBringsThePartyIn(GameTestHelper helper) {
        Place at = place(helper, "Blowwall", 0, 12);
        var server = at.p.server;
        var level = helper.getLevel();
        int x = at.town.hall().x() - OUT, y = at.town.hall().y(), z = at.town.hall().z() + OUT;
        load(level, x, z, true);
        at.p.setNoGravity(true);
        at.p.setInvulnerable(true);
        at.p.moveTo(x + 10, y, z);
        dev.primordia.core.tribe.RivalTribe[] r = {null};
        Party[] army = {null};
        helper.startSequence().thenExecuteAfter(40, () -> {
            r[0] = dev.primordia.neoforge.tribe.EarlyPeoples.forTests(level, new BlockPos(x, y, z), 6).placedAt(y);
            dev.primordia.neoforge.tribe.RivalSavedData.get(server).put(r[0]);
            army[0] = beside(helper, at, 24);
        }).thenExecuteAfter(60, () -> {
            CreatureEntity chief = dev.primordia.neoforge.tribe.RivalCamps.chief(server, r[0].id());
            helper.assertTrue(chief != null && !dev.primordia.neoforge.tribe.CampFight.fights(army[0].id()), "Nobody fights yet");
            chief.hurt(level.damageSources().playerAttack(at.p), 1);
        }).thenExecuteAfter(40, () -> {
            List<CreatureEntity> out = dev.primordia.neoforge.tribe.CampFight.forTestsOut(at.p);
            helper.assertTrue(!out.isEmpty() && out.stream().anyMatch(c -> c.getTarget() != null), "They join in: " + out.size());
            float had = out.getFirst().getHealth();
            out.getFirst().hurt(level.damageSources().playerAttack(at.p), 1);
            helper.assertTrue(out.getFirst().getHealth() == had, "Their leader doesn't hurt them");
            at.p.moveTo(x + 200, y, z);
        }).thenExecuteAfter(40, () -> {
            helper.assertTrue(!dev.primordia.neoforge.tribe.CampFight.fights(army[0].id()), "They stop when their leader is gone");
            dev.primordia.neoforge.tribe.RivalSavedData.get(server).remove(r[0].id());
            load(level, x, z, false);
            Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().with(Party.State.HOME));
        }).thenSucceed();
    }

    /** However many kinds of troop a party has, and however they change, eight at most walk behind its banner and nobody is left standing. In a town the banner goes alone. */
    @GameTest(template = "floor", batch = "garrison_column", timeoutTicks = 200)
    public static void eightAtMostWalkBehindTheBanner(GameTestHelper helper) {
        Place at = place(helper, "Columnwall", 0, 12);
        var server = at.p.server;
        var level = helper.getLevel();
        var hall = at.town.hall();
        int x = hall.x() + OUT, z = hall.z();
        load(level, x, z, true);
        at.p.setNoGravity(true);
        at.p.moveTo(x, hall.y(), z);
        Squad like = at.serve(3, FOOT);
        List<Squad> kinds = Troop.all().stream().limit(24).map(t -> Squad.trained(UUID.randomUUID(), like.rank(), java.util.Optional.of(t), 3, like.species(), like.home())).toList();
        Party army = new Party(UUID.randomUUID(), at.town.id(), Party.Leader.player(at.p.getUUID()), new Roster(kinds.subList(0, 2)), Party.State.CAMP, level.dimension().location().toString(), at.p.getX(), at.p.getZ(), 100, 0, 0, dev.primordia.core.civ.war.Captives.NONE);
        java.util.function.LongSupplier stand = () -> java.util.stream.StreamSupport.stream(level.getAllEntities().spliterator(), false)
                .filter(e -> e instanceof CreatureEntity c && !c.isRemoved() && Armies.madeHere(c) && c.groupOwner().filter(dev.primordia.core.ownership.Owner.settlement(army.id())::equals).isPresent()).count();
        helper.runAfterDelay(40, () -> {
            Armies.forTestsPut(server, army);
            Armies.forTestsTick(server);
            Armies.forTestsTick(server);
            for (int[] part : new int[][]{{0, 2}, {0, 12}, {0, 24}, {10, 24}, {5, 13}, {0, 24}, {23, 24}, {0, 9}}) {
                Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().with(new Roster(kinds.subList(part[0], part[1]))));
                for (int i = 0; i < 3; i++) Armies.forTestsTick(server);
                int want = Math.min(8, part[1] - part[0]);
                helper.assertTrue(Armies.forTestsColumn(army.id()).size() == want && stand.getAsLong() == want + 1, part[0] + " to " + part[1] + ": " + want + " and the bearer, but " + stand.getAsLong() + " stand there");
            }
            CreatureEntity one = Armies.forTestsColumn(army.id()).getFirst(), bearer = Armies.bearer(army.id()).orElseThrow();
            helper.assertTrue(!one.shouldBeSaved() && dev.primordia.core.anim.SquadMarks.troop(one.squadMarks()).isPresent() && Armies.leads(at.p, one), "Each is a troop of the player's, and in no save");
            at.p.moveTo(one.getX() + 2, one.getY(), one.getZ());
            var click = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(at.p, net.minecraft.world.InteractionHand.MAIN_HAND, one);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(click);
            helper.assertTrue(click.isCanceled(), "A click on one opens the party");

            // Into the town and out again.
            at.p.moveTo(hall.x() + 3, hall.y(), hall.z() + 3);
            bearer.moveTo(hall.x() + 5, hall.y(), hall.z() + 5);
            Armies.forTestsTick(server);
            helper.assertTrue(!bearer.isRemoved() && Armies.forTestsColumn(army.id()).isEmpty() && stand.getAsLong() == 1, "In a town only the banner: " + stand.getAsLong());
            at.p.moveTo(x, hall.y(), z);
            bearer.moveTo(x, hall.y(), z);
            Armies.forTestsTick(server);
            helper.assertTrue(Armies.forTestsColumn(army.id()).size() == 8 && stand.getAsLong() == 9, "and out of it all of them again: " + stand.getAsLong());
            bearer.discard();
            at.p.moveTo(hall.x() + 3, hall.y(), hall.z() + 3);
            Armies.forTestsTick(server);
            helper.assertTrue(stand.getAsLong() == 0, "Nobody of the column is left behind: " + stand.getAsLong());
            load(level, x, z, false);
            Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().with(Party.State.HOME));
            Armies.forTestsTick(server);
            helper.succeed();
        });
    }

    /** A party is one bearer and its column in the world, defends nothing at home, eats and mends on the road, and comes home to the garrison. */
    @GameTest(template = "floor", batch = "garrison_march", timeoutTicks = 200)
    public static void aPartyMarchesAndComesHome(GameTestHelper helper) {
        Place at = place(helper, "Marchwall", 0, 12);
        at.barracks(1);
        var server = at.p.server;
        var level = helper.getLevel();
        Troop better = FOOT.next().getFirst();
        Squad foot = at.serve(20, FOOT);
        Squad guards = at.serve(4, better);
        at.eat(1000);
        at.fund(100_000);
        int store = TribeSavedData.get(server).get(at.town.id()).orElseThrow().food();
        var hall = at.town.hall();
        at.p.moveTo(hall.x() + 3, hall.y(), hall.z() + 3);
        double before = Garrisons.defence(server, at.town).strength();

        helper.assertFalse(PartyOrders.settle(TestPlayers.mock(helper), at.town, List.of(move(false, foot, 1))), "A stranger takes no troops along");
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(move(false, foot, 12), move(false, guards, 4), move(true, foot, 2))), "They set out");
        Party army = Armies.of(at.p).orElseThrow();
        helper.assertTrue(army.roster().size() == 14 && at.garrison().roster().size() == 10, "Fourteen go, and ten stay: " + army.roster().size());
        helper.assertTrue(army.food() == 3 * RosterRules.eats(14, 6) && TribeSavedData.get(server).get(at.town.id()).orElseThrow().food() == store - army.food(), "with food for three days out of the store: " + army.food());
        helper.assertTrue(Garrisons.defence(server, at.town).strength() < before, "The town is weaker without them");
        helper.assertTrue(Armies.forTestsReads(server), "All of it is read as it was written");
        SaveCorpusWriter.snapshot(server);

        Armies.forTestsTick(server);
        Armies.forTestsTick(server);
        CreatureEntity bearer = Armies.bearer(army.id()).orElse(null);
        helper.assertTrue(bearer != null && bearer.armyFlag() == 14 && !bearer.shouldBeSaved() && !bearer.canBeSeenAsEnemy(), "One bearer walks with the number, and nothing hunts it");
        helper.assertTrue(Armies.forTestsColumn(army.id()).isEmpty(), "In a town it walks alone");

        // Nobody befriends a soldier (0.42.0 playtest: "why can i befriend my party flag holder?"): the leader's click opens the party.
        at.p.teleportTo(level, bearer.getX() + 2, bearer.getY(), bearer.getZ(), 0, 0);
        at.p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        dev.primordia.neoforge.social.Social.setStance(at.p, true);
        for (CreatureEntity c : List.of(bearer)) {
            helper.assertTrue(dev.primordia.neoforge.social.Belongs.toSomebody(c), "It is somebody's");
            for (int i = 0; i < 10; i++) {
                c.tickCount = i;
                c.impress().tick(c);
            }
            helper.assertFalse(c.impress().active() || dev.primordia.neoforge.social.Social.greet(at.p, c) || c.impress().active(), "It takes no interest in the player, asked or not");
            c.befriendBy(at.p);
            helper.assertFalse(c.isTame(), "Nor is it won over");
            var click = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(at.p, net.minecraft.world.InteractionHand.MAIN_HAND, c);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(click);
            helper.assertTrue(click.isCanceled(), "A click opens the party instead");
            helper.assertTrue(dev.primordia.neoforge.network.LookQueryPayload.answer(at.p, c.getId()).orElseThrow().rival().equals("troops_yours"), "And the card says whose it is");
        }
        dev.primordia.neoforge.social.Social.setStance(at.p, false);
        at.p.moveTo(hall.x() + 3, hall.y(), hall.z() + 3);

        UUID stack = army.roster().stacks().stream().filter(x -> x.troop().orElseThrow() == FOOT).findFirst().orElseThrow().id();
        CreatureEntity f = Armies.fighter(level, army, stack).orElseThrow();
        helper.assertTrue(dev.primordia.core.anim.SquadMarks.troop(f.squadMarks()).orElse(null) == FOOT && f.getHealth() == f.getMaxHealth() && !f.shouldBeSaved(), "A battle gets a fresh one");
        for (int i = 0; i < 5; i++) Armies.fell(server, army, stack, false);
        Armies.fell(server, army, stack, true);
        Armies.learnt(server, army, stack, 50);
        Party now = Armies.of(at.p).orElseThrow();
        helper.assertTrue(now.roster().size() == 13 && Armies.number(server, now) == 8 && now.roster().stack(stack).orElseThrow().xp() == 50, "Five are hurt, one is gone, and they learnt, with no ending needed: " + now);
        Armies.fought(server, now, Armies.Outcome.WON);
        helper.assertTrue(RosterRules.morale(Armies.morale(server, Armies.of(at.p).orElseThrow())) == 50, "A win nobody bled for changes nothing");

        // Two dawns on the road: they eat, and up to five of the hurt mend each time.
        for (int i = 0; i < 2; i++) Garrisons.dawn(server, at.town);
        now = Armies.of(at.p).orElseThrow();
        helper.assertTrue(Armies.number(server, now) == 13 && now.food() == 3 * RosterRules.eats(14, 6) - 2 * RosterRules.eats(13, 6) && now.roster().stacks().stream().allMatch(x -> x.unpaid() == 0), "All are well again and food is left for a day: " + now);
        for (int i = 0; i < 4; i++) Garrisons.dawn(server, at.town);
        now = Armies.of(at.p).orElseThrow();
        helper.assertTrue(now.hungry() == 3 && now.roster().size() == 13 && Armies.number(server, now) < 13 && RosterRules.morale(Armies.morale(server, now)) <= 20, "Starved, many are ill and all lose heart: " + now);

        // Its leader is far ahead: it follows at its own pace. Told to camp, it stays.
        Party behind = now.at(at.p.getX() + 1000, at.p.getZ());
        Armies.forTestsPut(server, behind);
        Armies.bearer(army.id()).ifPresent(net.minecraft.world.entity.Entity::discard);
        Armies.forTestsTick(server);
        double moved = behind.x() - Armies.of(at.p).orElseThrow().x();
        helper.assertTrue(moved > 5 && moved < 20 && Armies.with(at.p).isEmpty(), "It walks after its leader: " + moved);
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(move(true, foot, 1))), "Nobody goes home from there");
        Armies.order(at.p, Party.State.CAMP);
        double camp = Armies.of(at.p).orElseThrow().x();
        Armies.forTestsTick(server);
        helper.assertTrue(Armies.of(at.p).orElseThrow().x() == camp, "In camp it stays");

        int size = now.roster().size();
        int home = at.garrison().roster().size();
        Armies.forTestsPut(server, Armies.of(at.p).orElseThrow().at(at.p.getX(), at.p.getZ()));
        Armies.order(at.p, Party.State.HOME);
        helper.assertTrue(Armies.of(at.p).isEmpty() && Armies.all(server).stream().noneMatch(x -> x.town().equals(at.town.id())) && at.garrison().roster().size() == home + size, "Home, all of them are in the garrison again");
        helper.assertTrue(at.garrison().roster().fit(at.day() + 1) == home + size, "where the hurt are well by tomorrow");
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }

    /** A party over its limit loses a quarter of those too many each day, a Marshal makes room for twenty more, and no more join a full garrison. */
    @GameTest(template = "floor", batch = "garrison_limits", timeoutTicks = 100)
    public static void limitsHold(GameTestHelper helper) {
        Place at = place(helper, "Fullwall", 0, 4);
        var server = at.p.server;
        at.barracks(1);
        at.eat(1000);
        at.fund(1_000_000);
        Squad s = at.serve(40, FOOT);
        Party army = at.setOut(helper);
        helper.assertTrue(Armies.most(server, at.town.id()) == 30 && army.roster().size() == 40, "Too many may set out");
        Garrisons.dawn(server, at.town);
        helper.assertTrue(Armies.of(at.p).orElseThrow().roster().size() == 38, "and a quarter of the ten too many leave at dawn");
        at.serve(20, FOOT);
        helper.assertFalse(PartyOrders.settle(at.p, at.town, List.of(move(true, s, 37))), "Thirty-seven more don't fit beside twenty");
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(move(true, s, 36))) && at.garrison().roster().size() == 56, "Thirty-six do: the free guard has places of its own");
        helper.assertTrue(PartyOrders.settle(at.p, at.town, List.of(new PartyDraft.Step(PartyDraft.What.DISMISS, true, s.species(), FOOT.id(), "", 2))) && Armies.of(at.p).isEmpty(), "The last are sent away, and there is no party");
        Garrisons.forget(server, at.town.id());
        TownGameTests.cleanUp(helper, at.tribe);
        helper.succeed();
    }
}
