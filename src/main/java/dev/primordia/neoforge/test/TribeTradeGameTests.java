package dev.primordia.neoforge.test;

import dev.primordia.core.faction.Side;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.RivalWants;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMarket;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeTrade;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.Optional;

/** Swapping goods with a rival tribe (docs/tribe-market.md): what the server lets happen. The prices are core's TribeMarketTests. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public class TribeTradeGameTests {

    private record Fair(GameTestHelper helper, ServerPlayer p, Tribe tribe, RivalTribe rival) {
        static Fair of(GameTestHelper helper, RivalTribe.Trade trade) {
            var p = TestPlayers.mock(helper);
            var server = helper.getLevel().getServer();
            p.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1, 1, 1)));
            p.getInventory().clearContent();
            BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1)), camp = helper.absolutePos(new BlockPos(3, 1, 3));
            Tribe t = Tribe.found(java.util.UUID.randomUUID(), p.getUUID(), "Swap Tribe",
                    new Tribe.Totem(helper.getLevel().dimension().location().toString(), at.getX(), at.getY(), at.getZ()),
                    new dev.primordia.core.tribe.ChiefCopy(null, dev.primordia.core.progress.Diet.OMNIVORE, java.util.Set.of(), dev.primordia.core.progress.StageGoals.Style.KINDRED), 0, 0, 0);
            t = new Tribe(t.id(), t.chief(), t.name(), t.totem(), t.copy(), 0, java.util.List.of(new dev.primordia.core.tribe.TribeMember(java.util.UUID.randomUUID(),
                    dev.primordia.core.tribe.TribeMember.Kind.KIN, dev.primordia.core.sim.Roles.GATHERER, 0)), 0, 0, 0, t.freeHatched(), t.nextFreeHatch(), 0, t.foundedDay(), 1);
            TribeSavedData.get(server).put(t);
            RivalTribe r = Rivals.appear(server, t).get(0);
            r = new RivalTribe(r.id(), r.tribe(), r.index(), r.name(), r.seed(), r.species(), r.diet(), r.colour(),
                    new Tribe.Totem(t.totem().dim(), camp.getX(), camp.getY(), camp.getZ()), r.members(), r.size(), r.food(), true, 0, 0, null, trade, null, null);
            RivalSavedData.get(server).put(r);
            Fair f = new Fair(helper, p, t, r);
            f.warm(20);
            return f;
        }

        void warm(int to) { Relations.change(p.server, Side.tribe(tribe.id()), Side.tribe(rival.id()), to - Rivals.meter(p.server, rival)); }

        RivalTribe now() { return RivalSavedData.get(p.server).get(rival.id()).orElseThrow(); }

        /** A good it has most of, that isn't one it is short of. */
        String has() {
            var s = TribeTrade.stock(p.server, now());
            return TribeTrade.has(p.server, now()).stream().max(java.util.Comparator.comparingInt(g -> TribeMarket.good(s, g).whole())).orElseThrow();
        }

        String wants() { return TribeTrade.wants(p.server, now()).get(0); }

        int stock(String good) { return TribeMarket.good(TribeTrade.stock(p.server, now()), good).whole(); }

        void done() {
            Rivals.forget(p.server, tribe.id());
            TribeSavedData.get(p.server).remove(tribe.id());
            helper.succeed();
        }
    }

    static Item item(String good) { return BuiltInRegistries.ITEM.get(ResourceLocation.parse(good)); }

    @GameTest(template = "floor", batch = "tribe_trade")
    public static void aFairSwapMovesTheGoodsAndWarmsNobody(GameTestHelper helper) {
        Fair f = Fair.of(helper, null);
        String mine = f.wants(), theirs = f.has();
        for (int i = 0; i < 8; i++) f.p.getInventory().add(new ItemStack(item(mine), 16));
        int had = f.p.getInventory().countItem(item(mine)), meter = Rivals.meter(f.p.server, f.now()), stock = f.stock(theirs), short_ = f.stock(mine);
        helper.assertTrue(TribeTrade.forTestsSwap(f.p, f.now(), Map.of(mine, had / 16), Map.of(theirs, 1)), had / 16 + " crates of " + mine + " it is short of buy one of " + theirs);
        helper.assertTrue(f.p.getInventory().countItem(item(mine)) == 0 && f.p.getInventory().countItem(item(theirs)) == 16, "The goods changed hands");
        helper.assertTrue(f.stock(theirs) == stock - 1 && f.stock(mine) == short_ + had / 16, "and it holds one less, and what it was given: " + f.now().trade());
        helper.assertTrue(Rivals.meter(f.p.server, f.now()) == meter && !f.now().won(), "It is no warmer for it: " + Rivals.meter(f.p.server, f.now()));
        var file = RivalSavedData.get(f.p.server).save(new net.minecraft.nbt.CompoundTag(), f.p.server.registryAccess());
        helper.assertTrue(RivalSavedData.load(file, f.p.server.registryAccess()).get(f.rival.id()).orElseThrow().equals(f.now()), "What it holds is saved");
        f.done();
    }

    @GameTest(template = "floor", batch = "tribe_trade")
    public static void aRefusalCostsNothing(GameTestHelper helper) {
        Fair f = Fair.of(helper, null);
        String mine = f.wants(), theirs = f.has();
        f.p.getInventory().add(new ItemStack(item(mine), 16));
        var before = f.now();
        helper.assertFalse(TribeTrade.forTestsSwap(f.p, f.now(), Map.of(), Map.of(theirs, 1)), "Nothing for something is no deal");
        helper.assertFalse(TribeTrade.forTestsSwap(f.p, f.now(), Map.of(mine, 5), Map.of(theirs, 1)), "Nor is what isn't there");
        helper.assertFalse(TribeTrade.forTestsSwap(f.p, f.now(), Map.of(mine, -1), Map.of(theirs, 1)), "Nor less than nothing");
        helper.assertFalse(TribeTrade.forTestsSwap(f.p, f.now(), Map.of(mine, Integer.MAX_VALUE), Map.of(theirs, 1)), "Nor more than there is anywhere");
        helper.assertFalse(TribeTrade.forTestsSwap(f.p, f.now(), Map.of("minecraft:dirt", 1), Map.of(theirs, 1)), "Nor what it doesn't trade in");
        helper.assertTrue(f.p.getInventory().countItem(item(mine)) == 16 && f.p.getInventory().countItem(item(theirs)) == 0 && f.now().equals(before), "Nothing moved");
        f.warm(-80);
        helper.assertTrue(TribeTrade.forTestsRefusal(f.p, f.now()).isPresent(), "A hostile chief doesn't trade");
        f.done();
    }

    @GameTest(template = "floor", batch = "tribe_trade")
    public static void whatDoesntFitIsntTraded(GameTestHelper helper) {
        Fair f = Fair.of(helper, null);
        String mine = f.wants(), theirs = f.has();
        var inv = f.p.getInventory();
        for (int i = 0; i < inv.items.size(); i++) inv.setItem(i, new ItemStack(Items.DIRT, 64));
        inv.setItem(0, new ItemStack(item(mine), 64));
        inv.setItem(1, new ItemStack(item(mine), 65 - 16 + 15));
        helper.assertTrue(TribeTrade.forTestsLook(f.p, f.now()).room() == 0, "No room for a crate");
        helper.assertFalse(TribeTrade.forTestsSwap(f.p, f.now(), Map.of(mine, 3), Map.of(theirs, 1)), "Three crates given leave no slot free");
        helper.assertTrue(inv.countItem(item(mine)) == 128 && inv.countItem(item(theirs)) == 0, "Nothing moved");
        helper.assertTrue(TribeTrade.forTestsSwap(f.p, f.now(), Map.of(mine, 8), Map.of(theirs, 1)), "All of them make the room");
        f.done();
    }

    /** An old save's pact that waited for its price is honoured for nothing, once, when the chief is there to hear it. */
    @GameTest(template = "floor", batch = "tribe_trade")
    public static void anOldPactIsHonoured(GameTestHelper helper) {
        Fair f = Fair.of(helper, new RivalTribe.Trade(true, RivalTribe.Settle.PACT, Optional.empty()));
        f.warm(20);
        Rivals.forTestsPayOwed(f.p.server, f.now());
        helper.assertTrue(Rivals.meter(f.p.server, f.now()) == 20 + RivalWants.PACT && f.now().meeting().pact(), "It warms by the pact: " + Rivals.meter(f.p.server, f.now()));
        Rivals.forTestsPayOwed(f.p.server, f.now());
        helper.assertTrue(Rivals.meter(f.p.server, f.now()) == 20 + RivalWants.PACT, "once");
        f.done();
    }
}
