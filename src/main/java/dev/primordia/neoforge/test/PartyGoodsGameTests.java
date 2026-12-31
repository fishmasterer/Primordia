package dev.primordia.neoforge.test;

import dev.primordia.core.civ.war.CarryRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.GoodsStore;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.civ.war.PartyGoods.Where;
import dev.primordia.neoforge.civ.war.PartyGoodsMenu;
import dev.primordia.neoforge.network.PartyGoodsActionPayload;
import dev.primordia.neoforge.network.PartyGoodsActionPayload.Action;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Donkey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** What a party carries for its leader (docs/party-goods.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class PartyGoodsGameTests {
    private PartyGoodsGameTests() {}

    private static final Troop FOOT = Troop.all().stream().filter(t -> t.first() && t.lands().isEmpty() && t.role().group() == Troop.Group.LINE).findFirst().orElseThrow();

    /** A player at their Hall with so many troops and nothing in their pockets. */
    static GarrisonGameTests.Place out(GameTestHelper helper, String name, int troops) {
        var at = GarrisonGameTests.place(helper, name, 0, 0);
        at.barracks(1);
        at.serve(troops, FOOT);
        at.setOut(helper);
        at.p().getInventory().clearContent();
        Party x = Armies.of(at.p()).orElseThrow();
        Armies.forTestsPut(at.p().server, x.at(at.p().getX(), at.p().getZ()).withFood(0, 0));
        helper.assertTrue(PartyGoods.where(at.p()) == Where.WITH, "The goods are with the party: " + PartyGoods.where(at.p()));
        return at;
    }

    private static long has(ServerPlayer p, Item what) { return PartyGoods.of(p).rows().stream().filter(r -> r.one().is(what)).mapToLong(GoodsStore.Row::count).sum(); }

    private static GoodsStore.Row row(ServerPlayer p, Item what) { return PartyGoods.of(p).rows().stream().filter(r -> r.one().is(what)).findFirst().orElseThrow(); }

    private static int put(ServerPlayer p, ItemStack s) { return PartyGoods.put(p, s, s.getCount()); }

    @GameTest(template = "floor", batch = "party_goods_in_out", timeoutTicks = 100)
    public static void goodsAreCountedByKindAndHeldToTheLimit(GameTestHelper helper) {
        var at = out(helper, "Packwell", 10);
        ServerPlayer p = at.p();
        Party x = Armies.of(p).orElseThrow();
        long can = PartyGoods.capacity(p, x);
        helper.assertTrue(can >= 11 * CarryRules.STACK, "Ten troops and their leader: " + CarryRules.stacks(can));
        for (int i = 0; i < 3; i++) put(p, new ItemStack(Items.COBBLESTONE, 64));
        helper.assertTrue(PartyGoods.of(p).rows().size() == 1 && has(p, Items.COBBLESTONE) == 192 && PartyGoods.load(p) == 3 * CarryRules.STACK, "One kind, one row");
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(7);
        put(p, worn);
        put(p, new ItemStack(Items.IRON_PICKAXE));
        helper.assertTrue(PartyGoods.of(p).rows().size() == 3, "A worn tool is another kind than a new one");
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(NonNullList.of(ItemStack.EMPTY, new ItemStack(Items.DIRT, 64), new ItemStack(Items.DIRT, 32))));
        helper.assertTrue(GoodsStore.weighs(box) == CarryRules.STACK * 5 / 2, "A box weighs what is in it as well");
        helper.assertTrue(put(p, new ItemStack(Primordia.JOURNAL_ITEM.get())) == 0, "The Journal stays");

        int in = 0;
        for (int i = 0; i < 200; i++) in += put(p, new ItemStack(Items.SAND, 64));
        helper.assertTrue(in > 0 && PartyGoods.load(p) <= 2 * can && PartyGoods.load(p) > 2 * can - CarryRules.STACK, "Twice what they can carry goes in, and no more: " + CarryRules.stacks(PartyGoods.load(p)));
        double light = new ServerPace(p).now();
        PartyGoods.take(p, row(p, Items.SAND), 64 * 9);
        helper.assertTrue(p.getInventory().countItem(Items.SAND) == 64 * 9 && has(p, Items.SAND) == in - 64 * 9, "What is taken out is in the pockets");
        helper.assertTrue(new ServerPace(p).now() > light, "A lighter party is faster");

        // What the screen asks for is held to what there is.
        PartyGoodsMenu menu = new PartyGoodsMenu(7, p.getInventory());
        p.getInventory().clearContent();
        menu.act(p, new PartyGoodsActionPayload(Action.TAKE, 7, row(p, Items.COBBLESTONE).id, Integer.MIN_VALUE, ""));
        helper.assertTrue(p.getInventory().countItem(Items.COBBLESTONE) == 1 && has(p, Items.COBBLESTONE) == 191, "At least one");
        menu.act(p, new PartyGoodsActionPayload(Action.TAKE, 7, row(p, Items.COBBLESTONE).id, Integer.MAX_VALUE, ""));
        menu.act(p, new PartyGoodsActionPayload(Action.TAKE, 7, 9999, 5, ""));
        helper.assertTrue(p.getInventory().countItem(Items.COBBLESTONE) == 192 && has(p, Items.COBBLESTONE) == 0, "and no more than there is");
        menu.setCarried(new ItemStack(Items.APPLE, 5));
        menu.act(p, new PartyGoodsActionPayload(Action.STORE, 7, 0, 2, ""));
        helper.assertTrue(menu.getCarried().getCount() == 5 && has(p, Items.APPLE) == 0 || menu.getCarried().getCount() + has(p, Items.APPLE) == 5, "Nothing is lost on the way in");
        menu.setCarried(ItemStack.EMPTY);

        // Full pockets take nothing, and nothing falls to the ground.
        for (int i = 0; i < 36; i++) p.getInventory().setItem(i, new ItemStack(Items.STICK, 64));
        long before = has(p, Items.SAND);
        helper.assertTrue(PartyGoods.take(p, row(p, Items.SAND), 64) == 0 && has(p, Items.SAND) == before, "No room, no sand");
        helper.succeed();
    }

    /** The pace of a player's party, worked out anew. */
    private record ServerPace(ServerPlayer p) {
        double now() {
            Armies.forTestsTick(p.server);
            return Armies.pace(p.server, Armies.of(p).orElseThrow());
        }
    }

    @GameTest(template = "floor", batch = "party_goods_eat", timeoutTicks = 100)
    public static void aVariedTableLiftsMorale(GameTestHelper helper) {
        var at = out(helper, "Feastford", 40);
        ServerPlayer p = at.p();
        java.util.function.IntSupplier morale = () -> dev.primordia.core.civ.war.RosterRules.sum(Armies.morale(p.server, Armies.of(p).orElseThrow()));
        int was = morale.getAsInt();
        put(p, new ItemStack(Items.BREAD, 4));
        helper.assertTrue(morale.getAsInt() == was, "Four loaves for forty are no treat");
        put(p, new ItemStack(Items.BREAD, 3));
        put(p, new ItemStack(Items.COOKED_COD, 5));
        put(p, new ItemStack(Items.SALMON, 5));
        put(p, new ItemStack(Items.COOKIE, 5));
        put(p, new ItemStack(Items.GOLDEN_APPLE, 5));
        put(p, new ItemStack(Items.ROTTEN_FLESH, 5));
        put(p, new ItemStack(Items.APPLE, 5));
        helper.assertTrue(morale.getAsInt() == was + 8, "Bread, fish, sweets and fruit: " + was + " to " + morale.getAsInt());
        PartyGoods.of(p).keep(row(p, Items.APPLE), true);
        helper.assertTrue(morale.getAsInt() == was + 6, "What is kept is nobody's treat");
        double knew = dev.primordia.neoforge.skill.Skills.of(p.server, p.getUUID()).value(dev.primordia.core.skill.Skill.PROVIDING);
        int rations = 1000; // enough for the day, so that they eat no more of the goods than the treat
        Party home = Armies.of(p).orElseThrow();
        Armies.forTestsPut(p.server, home.at(home.x() + 200, home.z()).withFood(rations, 0));
        Garrisons.dawn(p.server, at.town());
        helper.assertTrue(has(p, Items.BREAD) == 2 && has(p, Items.COOKIE) == 0 && has(p, Items.SALMON) == 0 && has(p, Items.COOKED_COD) == 5, "They eat one for every eight of them, the plainest first");
        helper.assertTrue(has(p, Items.APPLE) == 5 && has(p, Items.GOLDEN_APPLE) == 5 && has(p, Items.ROTTEN_FLESH) == 5, "and of nothing else");
        helper.assertTrue(Armies.of(p).orElseThrow().food() > rations - dev.primordia.core.civ.war.RosterRules.eats(40), "What was more than enough is kept with the rations");
        dev.primordia.neoforge.skill.Learning.learn(p);
        helper.assertTrue(dev.primordia.neoforge.skill.Skills.of(p.server, p.getUUID()).value(dev.primordia.core.skill.Skill.PROVIDING) > knew, "and it teaches Providing");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "goods_eat", timeoutTicks = 100)
    public static void troopsEatWhatIsNotKept(GameTestHelper helper) {
        var at = out(helper, "Breadford", 40);
        ServerPlayer p = at.p();
        put(p, new ItemStack(Items.BREAD, 64));
        put(p, new ItemStack(Items.COOKED_BEEF, 20));
        put(p, new ItemStack(Items.COBBLESTONE, 20));
        PartyGoods.of(p).keep(row(p, Items.COOKED_BEEF), true);
        helper.assertTrue(PartyGoods.food(p) > 0, "There is something to eat");
        Garrisons.dawn(p.server, at.town());
        helper.assertTrue(has(p, Items.BREAD) < 64 && has(p, Items.COOKED_BEEF) == 20 && has(p, Items.COBBLESTONE) == 20, "They eat the bread and leave what is kept: " + has(p, Items.BREAD));
        helper.assertTrue(Armies.of(p).orElseThrow().hungry() == 0, "Nobody is hungry");
        PartyGoods.take(p, row(p, Items.BREAD), 64);
        Armies.forTestsPut(p.server, Armies.of(p).orElseThrow().withFood(0, 0)); // what was left of the bread
        for (int i = 0; i < 3; i++) Garrisons.dawn(p.server, at.town());
        helper.assertTrue(has(p, Items.COOKED_BEEF) == 20 && Armies.of(p).map(x -> x.hungry() > 0).orElse(true), "They go hungry before they touch it");

        // Handed over or sold: pockets first, then the party's, never what is kept.
        p.getInventory().clearContent();
        p.getInventory().add(new ItemStack(Items.COBBLESTONE, 5));
        helper.assertTrue(PartyGoods.count(p, s -> s.is(Items.COBBLESTONE)) == 25 && PartyGoods.count(p, s -> s.is(Items.COOKED_BEEF)) == 0, "What is at hand");
        PartyGoods.spend(p, s -> s.is(Items.COBBLESTONE), 12);
        helper.assertTrue(p.getInventory().countItem(Items.COBBLESTONE) == 0 && has(p, Items.COBBLESTONE) == 13, "is spent from the pockets first");
        PartyGoods.Chest chest = PartyGoods.chest(p);
        helper.assertTrue(chest.getItem(0).getCount() == 13 && chest.getContainerSize() > 1 && chest.getItem(1).isEmpty(), "A market sees a chest");
        chest.setItem(0, ItemStack.EMPTY);
        chest.setItem(1, new ItemStack(Items.WHEAT, 64));
        helper.assertTrue(has(p, Items.COBBLESTONE) == 0 && has(p, Items.WHEAT) == 64, "and what changes in it changes in the goods");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "party_goods_place", timeoutTicks = 100)
    public static void goodsStayWithThePartyAndWaitAtTheHall(GameTestHelper helper) {
        var at = out(helper, "Farhaven", 6);
        ServerPlayer p = at.p();
        put(p, new ItemStack(Items.COBBLESTONE, 64));
        Party x = Armies.of(p).orElseThrow();
        // Beaten: they keep all of it.
        Armies.forTestsPut(p.server, x.at(p.getX() + PartyRules.WITH + 30, p.getZ()));
        helper.assertTrue(PartyGoods.where(p) == Where.AWAY && PartyGoods.take(p, row(p, Items.COBBLESTONE), 1) == 0 && put(p, new ItemStack(Items.DIRT)) == 0, "Too far off: only to look at");
        Armies.forTestsPut(p.server, x.at(p.getX() + 900, p.getZ()));
        Armies.fought(p.server, Armies.of(p).orElseThrow(), Armies.Outcome.LOST);
        helper.assertTrue(PartyGoods.where(p) == Where.HOMEWARD && has(p, Items.COBBLESTONE) == 64 && PartyGoods.take(p, row(p, Items.COBBLESTONE), 1) == 0, "Beaten and on their way home with everything: " + PartyGoods.where(p));
        Party home = Armies.all(p.server).stream().filter(o -> o.id().equals(x.id())).findFirst().orElseThrow();
        Armies.sendHome(p.server, home.at(at.town().hall().x(), at.town().hall().z()));
        helper.assertTrue(PartyGoods.where(p) == Where.HALL && put(p, new ItemStack(Items.DIRT)) == 0, "It lies at the Hall: " + PartyGoods.where(p));
        helper.assertTrue(PartyGoods.take(p, row(p, Items.COBBLESTONE), 4) == 4, "to be taken out");
        double z = p.getZ();
        p.moveTo(p.getX(), p.getY(), z + PartyRules.GATE + 40);
        helper.assertTrue(PartyGoods.where(p) == Where.HALL_FAR && PartyGoods.take(p, row(p, Items.COBBLESTONE), 4) == 0, "but only there");
        p.moveTo(p.getX(), p.getY(), z);
        at.serve(3, FOOT);
        at.setOut(helper);
        helper.assertTrue(PartyGoods.where(p) == Where.WITH && has(p, Items.COBBLESTONE) == 60, "The next party takes it along");
        Armies.of(p).ifPresent(q -> Armies.putAway(q.id())); // its troops stood on beside the floor, enemies to the test next door
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "party_goods_beasts", timeoutTicks = 100)
    public static void animalsCarryAndComeBack(GameTestHelper helper) {
        var at = out(helper, "Mulehome", 4);
        ServerPlayer p = at.p();
        Party x = Armies.of(p).orElseThrow();
        long can = PartyGoods.capacity(p, x);
        Donkey d = EntityType.DONKEY.create(helper.getLevel());
        d.moveTo(p.position());
        d.tameWithName(p);
        d.getSlot(499).set(new ItemStack(Items.CHEST));
        helper.getLevel().addFreshEntity(d);
        d.getSlot(500).set(new ItemStack(Items.DIRT));
        helper.assertTrue(PartyGoods.near(p).contains(d) && PartyGoods.lead(p) == 0 && d.isAlive(), "Not with something in its chest");
        d.getSlot(500).set(ItemStack.EMPTY);
        helper.assertTrue(PartyGoods.lead(p) == 1 && d.isRemoved(), "It goes along");
        helper.assertTrue(PartyGoods.capacity(p, x) - can == 5 * CarryRules.STACK, "and carries five stacks");
        helper.assertTrue(PartyGoods.giveBack(p, "minecraft:donkey") == 1 && PartyGoods.of(p).beasts().isEmpty(), "It comes back");
        var back = PartyGoods.near(p);
        helper.assertTrue(back.size() == 1 && ((Donkey) back.getFirst()).hasChest() && p.getUUID().equals(back.getFirst().getOwnerUUID()) && !back.getFirst().getUUID().equals(d.getUUID()), "as it was");
        back.getFirst().discard();
        helper.succeed();
    }

    /** What can't be read stays as it was saved, and takes nothing else with it. */
    @GameTest(template = "floor", batch = "party_goods_save", timeoutTicks = 100)
    public static void oneUnknownThingLosesNothing(GameTestHelper helper) {
        var at = out(helper, "Keepsafe", 4);
        ServerPlayer p = at.p();
        put(p, new ItemStack(Items.COBBLESTONE, 64));
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(7);
        put(p, worn);
        PartyGoods.of(p).keep(row(p, Items.IRON_PICKAXE), true);
        var ops = p.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        CompoundTag saved = (CompoundTag) GoodsStore.CODEC.encodeStart(ops, PartyGoods.of(p)).getOrThrow();
        ListTag rows = saved.getList("rows", Tag.TAG_COMPOUND);
        CompoundTag gone = rows.getCompound(0).copy(), broken = rows.getCompound(0).copy();
        gone.getCompound("item").putString("id", "othermod:gone");
        broken.getCompound("item").put("components", new CompoundTag());
        broken.getCompound("item").getCompound("components").putString("minecraft:damage", "none");
        rows.add(1, gone);
        rows.add(broken);
        GoodsStore read = GoodsStore.CODEC.parse(ops, saved).getOrThrow();
        helper.assertTrue(read.rows().size() == 2 && read.forTestsUnread() == 2 && read.rows().get(1).kept() && read.rows().get(1).one().getDamageValue() == 7, "All that can be read is: " + read.rows().size());
        ListTag again = ((CompoundTag) GoodsStore.CODEC.encodeStart(ops, read).getOrThrow()).getList("rows", Tag.TAG_COMPOUND);
        helper.assertTrue(again.size() == 4 && again.contains(gone) && again.contains(broken), "and the rest is saved as it was");
        helper.assertTrue(read.load() == PartyGoods.of(p).load(), "It weighs the same");
        List<Integer> ids = PartyGoods.of(p).rows().stream().map(r -> r.id).toList();
        PartyGoods.take(p, row(p, Items.COBBLESTONE), 64);
        put(p, new ItemStack(Items.COBBLESTONE, 1));
        helper.assertTrue(!ids.contains(row(p, Items.COBBLESTONE).id), "A row's number is used once");
        helper.succeed();
    }
}
