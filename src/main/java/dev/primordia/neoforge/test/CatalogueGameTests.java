package dev.primordia.neoforge.test;

import dev.primordia.core.journal.Catalogue;
import dev.primordia.core.journal.Catalogue.Card;
import dev.primordia.core.journal.Catalogue.Kind;
import dev.primordia.core.journal.Catalogue.Shared;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.voyage.Catalogues;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipPlans;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** The journal's Catalogue: what gets a card, and who may put what on the shared shelf. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class CatalogueGameTests {
    private CatalogueGameTests() {}

    private static ServerPlayer player(GameTestHelper helper, int x) {
        ServerPlayer p = TestPlayers.mock(helper);
        BlockPos at = helper.absolutePos(new BlockPos(x, 12, 1));
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return p;
    }

    /** A ship in the air close by: this player's, or nobody's (null). */
    private static ShipEntity ship(GameTestHelper helper, ServerPlayer owner, String name) {
        return Voyage.forTestsShip(helper.getLevel(), owner, ShipLayout.starter(Hull.DART).withName(name), helper.absolutePos(new BlockPos(2, 12, 4)));
    }

    private static List<Card> ships(ServerPlayer p, String name) {
        return Catalogues.forTestsCards(p).stream().filter(c -> c.kind() == Kind.SHIP && c.name().equals(name)).toList();
    }

    private static List<Card> shelf(ServerPlayer p) {
        return Catalogues.read(Catalogues.forTestsPage(p), "Shelf");
    }

    @GameTest(template = "floor", timeoutTicks = 60)
    public static void catalogueShelfIsOptInAndEachToTheirOwn(GameTestHelper helper) {
        ServerPlayer a = player(helper, 1), b = player(helper, 3);
        String name = "Shelf " + Integer.toHexString(a.getUUID().hashCode());
        helper.assertTrue(Catalogues.forTestsCards(a).isEmpty(), "A newcomer has no cards: " + Catalogues.forTestsCards(a));
        ShipEntity s = ship(helper, a, name);
        Catalogues.forTestsLook(a);
        Catalogues.forTestsLook(b);
        Catalogues.forTestsLook(b);
        s.discard();
        Card mine = ships(a, name).getFirst(), seen = ships(b, name).getFirst();
        helper.assertTrue(ships(b, name).size() == 1 && mine.made() && !seen.made() && mine.id().equals(seen.id()), "Both have one card for it, and only its owner made it");
        helper.assertTrue(shelf(a).stream().noneMatch(c -> c.id().equals(mine.id())), "Nothing is shared by itself");

        Catalogues.forTestsAct(b, Catalogues.Act.SHARE, seen.id());
        b.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        b.getInventory().add(new ItemStack(Items.PAPER, 2));
        Catalogues.forTestsAct(b, Catalogues.Act.PLAN, seen.id());
        helper.assertTrue(!b.getInventory().contains(x -> x.is(ShipPlans.PLAN.get())), "No plan of a ship its maker hasn't shared");
        Catalogues.forTestsAct(a, Catalogues.Act.SHARE, mine.id());
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(shelf(b).stream().anyMatch(c -> c.id().equals(mine.id())), "The owner's own is on the shelf"))
                .thenExecute(() -> {
                    Card on = shelf(b).stream().filter(c -> c.id().equals(mine.id())).findFirst().orElseThrow();
                    helper.assertTrue(on.maker().equals(a.getGameProfile().getName()) && on.where().isEmpty() && !on.made(), "Under its maker's name, without where it was");
                    helper.assertTrue(shelf(a).stream().anyMatch(c -> c.id().equals(mine.id()) && c.made()), "Its owner may take it down");
                    Catalogues.forTestsAct(b, Catalogues.Act.PLAN, on.id());
                    helper.assertTrue(b.getInventory().contains(x -> x.is(ShipPlans.PLAN.get())) && b.getInventory().countItem(Items.PAPER) == 1, "A shared ship is written on paper");
                    Catalogues.forTestsAct(b, Catalogues.Act.REMOVE, on.id());
                    helper.assertTrue(shelf(b).stream().anyMatch(c -> c.id().equals(mine.id())), "Nobody else takes it down");
                    PrimordiaConfig.SHARED_SHELF.set(false);
                    try {
                        helper.assertTrue(shelf(b).isEmpty(), "Off: the shelf isn't sent");
                    } finally {
                        PrimordiaConfig.SHARED_SHELF.set(true);
                    }
                    Catalogues.forTestsAct(a, Catalogues.Act.REMOVE, on.id());
                    helper.assertTrue(shelf(b).stream().noneMatch(c -> c.id().equals(mine.id())), "Its owner does");
                }).thenSucceed();
    }

    /** The longest codes there may be, on a full shelf, still go in one message with plenty to spare. */
    @GameTest(template = "floor", batch = "catalogue_full_shelf", timeoutTicks = 60)
    public static void catalogueFullShelfFitsInOneMessage(GameTestHelper helper) {
        ServerPlayer a = player(helper, 1);
        UUID other = UUID.randomUUID();
        List<Shared> full = new java.util.ArrayList<>();
        for (int i = 0; i < Catalogue.SHELF; i++)
            full.add(new Shared(new Card(Kind.SHIP, "ship:test" + i, "A ship with a long name", "Somebody", "", 1, "x".repeat(ShipLayout.MAX_CODE), false,
                    List.of(new Catalogue.Fact("class", "C"), new Catalogue.Fact("hull", "1000"), new Catalogue.Fact("speed", "10"))), other.toString()));
        List<Shared> was = Catalogues.forTestsShelf(helper.getLevel().getServer(), full);
        try {
            var buf = io.netty.buffer.Unpooled.buffer();
            Catalogues.Pages.STREAM_CODEC.encode(buf, new Catalogues.Pages(Catalogues.forTestsPage(a)));
            helper.assertTrue(shelf(a).size() == Catalogue.SHELF && buf.readableBytes() < 256 * 1024, "The whole tab is " + buf.readableBytes() + " bytes");
            helper.assertTrue(shelf(a).getFirst().look().isEmpty() && Catalogues.forTestsCode(a, "ship:test0").orElse("").length() == ShipLayout.MAX_CODE, "A code comes with its own card only");
            helper.assertTrue(Catalogues.forTestsClear(helper.getLevel().getServer(), other) == Catalogue.SHELF && shelf(a).isEmpty(), "An operator clears a player's shelf");
        } finally {
            Catalogues.forTestsShelf(helper.getLevel().getServer(), was);
        }
        helper.succeed();
    }

    @GameTest(template = "floor", timeoutTicks = 60)
    public static void catalogueFavouritesOnlyWhatWasMet(GameTestHelper helper) {
        ServerPlayer a = player(helper, 1);
        ShipEntity s = ship(helper, null, "Passer " + Integer.toHexString(a.getUUID().hashCode()));
        Catalogues.forTestsLook(a);
        String name = s.design().name();
        s.discard();
        Card c = ships(a, name).getFirst();
        Catalogues.forTestsAct(a, Catalogues.Act.FAVOURITE, "planet:primordia:never_met");
        Catalogues.forTestsAct(a, Catalogues.Act.FAVOURITE, c.id());
        var liked = Catalogues.forTestsPage(a).getList("Favourites", net.minecraft.nbt.Tag.TAG_STRING);
        helper.assertTrue(liked.size() == 1 && liked.getString(0).equals(c.id()), "Only a card they have can be a favourite");
        Catalogues.forTestsAct(a, Catalogues.Act.FAVOURITE, c.id());
        helper.assertTrue(Catalogues.forTestsPage(a).getList("Favourites", net.minecraft.nbt.Tag.TAG_STRING).isEmpty(), "And be taken off again");
        helper.succeed();
    }
}
