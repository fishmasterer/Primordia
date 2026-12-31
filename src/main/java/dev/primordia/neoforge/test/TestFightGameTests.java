package dev.primordia.neoforge.test;

import dev.primordia.core.companion.Order;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.arena.TestFights;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/** The Test menu's fights in the apexes' arenas (docs/test-tools.md): who comes, and that nobody gains or loses anything. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TestFightGameTests {
    private TestFightGameTests() {}

    /** The ground is made on other threads while test ticks race on. */
    private static final int PATIENCE = 60000;

    private static ServerPlayer body(GameTestHelper helper, ServerPlayer p, double x) {
        TestPlayers.ready(p);
        p.moveTo(helper.absoluteVec(new Vec3(x, 2, 4.5)));
        p.setOnGround(true);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        return p;
    }

    /** What a journal says of deeds: tips, which come and go by themselves, are left out. */
    private static List<Object> kept(dev.primordia.core.journal.Journal j) { return List.of(j.species(), j.seen(), j.parts(), j.dnaBySource(), j.chronicle(), j.extras()); }

    private static int run(ServerPlayer p, int rights, String command) {
        CommandSourceStack s = p.createCommandSourceStack().withPermission(rights).withSuppressedOutput();
        try {
            return p.server.getCommands().getDispatcher().execute(command, s);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return -1;
        }
    }

    private static void fighting(GameTestHelper helper, ServerPlayer... who) {
        for (ServerPlayer p : who) helper.assertTrue(ArenaLevel.is(p.level()) && Arenas.phase(p).orElse(null) == Arena.Phase.FIGHT, "The fight is on");
    }

    /** Alone and in Creative, first with a companion and then without: the apex is beaten, and all is as it was. */
    @GameTest(template = "floor", batch = "testFightSolo", timeoutTicks = PATIENCE)
    public static void aTestFightCountsForNothing(GameTestHelper helper) {
        ServerPlayer p = body(helper, TestPlayers.survival(helper), 4.5);
        p.setGameMode(GameType.CREATIVE);
        p.setHealth(p.getMaxHealth() - 3);
        p.getInventory().clearContent();
        p.getInventory().setItem(3, new ItemStack(Items.COOKED_BEEF, 7));
        CreatureEntity pet = Primordia.CREATURE.get().create(helper.getLevel());
        pet.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        pet.moveTo(p.position());
        pet.tame(p);
        pet.setOrder(Order.FOLLOW);
        helper.getLevel().addFreshEntity(pet);
        pet.setHealth(pet.getMaxHealth() - 1);
        float health = p.getHealth(), pets = pet.getHealth();
        Vec3 from = p.position();
        var before = Evolution.get(p);
        var journal = Journals.get(p);
        net.minecraft.nbt.CompoundTag[] crash = new net.minecraft.nbt.CompoundTag[1];
        helper.assertTrue(run(p, 0, "primordia test apex jungle") == -1, "Only an operator starts one");
        helper.assertTrue(run(p, 2, "primordia test apex jungle") == 1, "Off they go");
        helper.startSequence().thenWaitUntil(() -> fighting(helper, p)).thenExecute(() -> {
            Arena a = Arenas.forTestsArena(p);
            List<CreatureEntity> pack = a.packs();
            helper.assertTrue(pack.size() == 3 && pack.stream().filter(c -> c.knownAs().equals(pet.getUUID())).count() == 1 && pet.away(), "Their own companion and two lent ones: " + pack.size());
            helper.assertTrue(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "The apex fights them");
            p.getInventory().setItem(3, new ItemStack(Items.COOKED_BEEF, 1));
            p.getInventory().setItem(4, new ItemStack(Items.DIAMOND, 5));
            for (CreatureEntity c : pack) c.setHealth(1);
            crash[0] = p.getPersistentData().copy();
            Journals.spotTick(p);
            a.apex().setHealth(1);
            a.apex().invulnerableTime = 0;
            a.apex().hurt(a.level().damageSources().playerAttack(p), 1000);
            helper.assertTrue(Arenas.phase(p).orElse(null) == Arena.Phase.OVER, "It is beaten");
            Arenas.leaves(p);
            helper.assertTrue(p.level() == helper.getLevel() && p.position().distanceTo(from) < 1.5, "Back where they stood");
            helper.assertTrue(p.gameMode.getGameModeForPlayer() == GameType.CREATIVE && p.getHealth() == health, "as they were: " + p.getHealth() + " of " + health);
            helper.assertTrue(p.getInventory().getItem(3).getCount() == 7 && p.getInventory().getItem(4).isEmpty(), "with the same things");
            helper.assertTrue(Evolution.get(p).equals(before) && kept(Journals.get(p)).equals(kept(journal)) && dev.primordia.neoforge.progress.Crowns.hunts(p).dealt().isEmpty(), "and the same progress and journal");
            // As if the game had crashed in there: they log in with what was saved then.
            p.getPersistentData().merge(crash[0]);
            p.setGameMode(GameType.SURVIVAL);
            p.getInventory().setItem(3, new ItemStack(Items.COOKED_BEEF, 1));
            p.getInventory().setItem(4, new ItemStack(Items.DIAMOND, 5));
            for (int i = 0; i < 2; i++) TestFights.loggedIn(p);
            helper.assertTrue(p.getInventory().getItem(3).getCount() == 7 && p.getInventory().getItem(4).isEmpty() && p.gameMode.getGameModeForPlayer() == GameType.CREATIVE, "A crash costs nothing either");
            p.getInventory().setItem(3, ItemStack.EMPTY);
            TestFights.loggedIn(p);
            helper.assertTrue(p.getInventory().getItem(3).isEmpty(), "and is made good only once");
            helper.assertTrue(!pet.away() && pet.getHealth() >= pets, "Nothing happened to the companion: " + pet.getHealth() + " of " + pets);
            run(p, 2, "primordia test apex companions");
            helper.assertTrue(!TestFights.pack(p) && run(p, 2, "primordia test apex desert") == 1, "Again, without companions");
        }).thenWaitUntil(() -> fighting(helper, p)).thenExecute(() -> {
            helper.assertTrue(Arenas.forTestsArena(p).packs().isEmpty() && !pet.away(), "This time they are alone");
            Arenas.leaves(p);
            helper.assertTrue(Arenas.rest(p) == 0 && Arenas.phase(p).isEmpty(), "Leaving early costs no wait");
            pet.discard();
        }).thenSucceed();
    }

    /** Two of no team, one asked by the other, in the arena under water. */
    @GameTest(template = "floor", batch = "testFightGuest", timeoutTicks = PATIENCE)
    public static void aGuestJoinsATestFight(GameTestHelper helper) {
        ServerPlayer host = body(helper, TestPlayers.mock(helper), 2.5), guest = body(helper, TestPlayers.survival(helper), 6.5);
        String name = guest.getGameProfile().getName();
        guest.getInventory().clearContent();
        guest.getInventory().setItem(0, new ItemStack(Items.BREAD, 2));
        helper.assertTrue(run(guest, 0, "apexfight join") == 0, "Nobody has asked yet");
        run(host, 2, "primordia test apex invite " + name);
        helper.assertTrue(TestFights.asks(host, guest) && run(host, 2, "primordia test apex reef") == 1, "Asked");
        helper.assertTrue(TestFights.waiting(host) && Arenas.phase(host).isEmpty(), "It waits for the answer");
        helper.assertTrue(run(guest, 0, "apexfight no") == 1 && !TestFights.waiting(host) && Arenas.phase(guest).isEmpty() && Arenas.phase(host).isPresent(), "Who says no stays, and the other goes alone");
        TestFights.leave(host);
        run(host, 2, "primordia test apex reef");
        run(host, 2, "primordia test apex off");
        helper.assertTrue(!TestFights.waiting(host) && run(guest, 0, "apexfight join") == 0, "Called off");
        run(host, 2, "primordia test apex reef");
        helper.assertTrue(run(guest, 0, "apexfight join") == 1 && Arenas.phase(host).isPresent() && Arenas.phase(guest).isPresent(), "Who says yes comes along");
        helper.startSequence().thenWaitUntil(() -> fighting(helper, host, guest)).thenExecute(() -> {
            Arena a = Arenas.forTestsArena(host);
            helper.assertTrue(a == Arenas.forTestsArena(guest) && a.group() == 2, "Together");
            helper.assertTrue(guest.hasEffect(MobEffects.WATER_BREATHING), "They can breathe there");
            helper.assertTrue(a.packs().size() == 4 && a.packs().stream().allMatch(c -> c.elements().canStay(dev.primordia.core.dwell.Dwelling.WATER)), "Two lent swimmers each: " + a.packs().size());
            helper.assertTrue(Teams.allied(host, guest) && !Teams.allied(host.server, host.getUUID(), guest.getUUID()), "On one side there, though not in one team");
            guest.getInventory().clearContent();
            guest.hasChangedDimension();
            guest.moveTo(host.position());
            guest.setHealth(1);
            guest.invulnerableTime = 0;
            guest.hurt(guest.damageSources().mobAttack(a.apex()), 10000);
            helper.assertTrue(Forms.isDowned(guest), "The other can get them up");
            Arenas.leave(guest);
            helper.assertTrue(guest.level() == helper.getLevel() && !Forms.isDowned(guest) && guest.getInventory().getItem(0).getCount() == 2 && !guest.hasEffect(MobEffects.WATER_BREATHING), "Home, with all they had");
            helper.assertTrue(guest.getHealth() == guest.getMaxHealth() && Arenas.rest(guest) == 0, "unhurt, and free to go again: " + guest.getHealth());
            helper.assertFalse(Teams.allied(host, guest), "and no team of anybody's");
            Arenas.leave(host);
            helper.assertTrue(a.packs().isEmpty() && helper.getLevel().getEntitiesOfClass(CreatureEntity.class, host.getBoundingBox().inflate(40), c -> c.isOwnedBy(host) || c.isOwnedBy(guest)).isEmpty(), "Nothing lent is left");
        }).thenSucceed();
    }
}
