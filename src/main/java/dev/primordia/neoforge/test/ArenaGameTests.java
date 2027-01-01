package dev.primordia.neoforge.test;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.Arena;
import dev.primordia.neoforge.arena.ArenaHandler;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.ArenaPacks;
import dev.primordia.neoforge.arena.ArenaWorld;
import dev.primordia.neoforge.arena.Arenas;
import dev.primordia.neoforge.civ.field.FieldTrip;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.team.Teams;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Going to an apex's arena with a pack, and coming back (docs/crowns.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ArenaGameTests {
    private ArenaGameTests() {}

    /** The ground is made on other threads while test ticks race on. No test waits it out unless it fails. */
    private static final int PATIENCE = 60000;

    private static ServerPlayer visitor(GameTestHelper helper, int x) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        BlockPos b = helper.absolutePos(new BlockPos(x, 2, 1));
        p.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5, 30, 0);
        p.setOnGround(true);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(p.getUUID())));
        return p;
    }

    private static CreatureEntity companion(GameTestHelper helper, ServerPlayer p) {
        CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
        c.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
        c.moveTo(p.getX(), p.getY(), p.getZ());
        c.tame(p);
        c.setOrder(dev.primordia.core.companion.Order.FOLLOW);
        helper.getLevel().addFreshEntity(c);
        c.pouch.addItem(new ItemStack(Items.EMERALD, 2));
        return c;
    }

    private static CreatureEntity copy(Arena a, CreatureEntity of) {
        return a.packs().stream().filter(c -> c.knownAs().equals(of.getUUID())).findFirst().orElse(null);
    }

    /** What a handler was told. */
    private static final class Heard implements ArenaHandler {
        int started, ended, ticks, used, struck;

        @Override
        public void start(Arena arena) { started++; }

        @Override
        public void tick(Arena arena) { ticks++; }

        @Override
        public void end(Arena arena) { ended++; }

        @Override
        public boolean used(Arena arena, ServerPlayer by, BlockPos at) {
            used++;
            return true;
        }

        @Override
        public void struck(Arena arena, Entity by, BlockPos at) { struck++; }
    }

    /** One goes with a companion. Nothing there can be changed, lost or die; the companion's own self never leaves home, and is as hurt as the one that fought. */
    @GameTest(template = "floor", batch = "arenaAlone", timeoutTicks = PATIENCE)
    public static void anArenaAndBack(GameTestHelper helper) {
        ServerPlayer p = visitor(helper, 1);
        Vec3 from = p.position();
        CreatureEntity pet = companion(helper, p);
        Heard heard = new Heard();
        helper.assertTrue(ArenaPacks.near(p).contains(pet), "It may come");
        helper.assertTrue(Arenas.begin(ArenaLand.GROVE, Map.of(p, List.of(pet.getUUID())), heard) == Arenas.Answer.COMING, "They may go");
        helper.assertTrue(Arenas.visit(p, ArenaLand.GROVE) == Arenas.Answer.ALREADY && p.level() == helper.getLevel(), "But only once, and they wait where they are");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ArenaLevel.is(p.level()), "Brought to the arena")).thenExecute(() -> {
            Arena a = Arenas.forTestsArena(p);
            ArenaLevel arena = (ArenaLevel) p.level();
            BlockPos under = p.blockPosition().below();
            helper.assertTrue(heard.started == 1 && a.group() == 1 && arena.getBlockState(under).isSolid(), "On solid ground: " + arena.getBlockState(under));
            helper.assertTrue(arena.getBiome(under).unwrapKey().orElseThrow().location().getPath().equals(ArenaLand.GROVE.biome()), "under its own sky");
            helper.assertTrue(!arena.setBlock(under, Blocks.GOLD_BLOCK.defaultBlockState(), 3) && !arena.getBlockState(under).is(Blocks.GOLD_BLOCK), "The ground can't be changed");
            BlockPos high = under.above(4);
            helper.assertTrue(a.change(high, "sand") && arena.getBlockState(high).is(Blocks.SAND) && a.change(high.above(), Blocks.WATER.defaultBlockState()), "but by the arena itself");
            helper.assertTrue(!a.change(high.offset(ArenaRules.APART, 0, 0), "sand"), "and only its own");
            CreatureEntity there = copy(a, pet);
            helper.assertTrue(there != null && there.pouch.isEmpty() && there.isOwnedBy(p) && there.position().distanceTo(p.position()) < 12, "The companion stands with them, and its things stayed home");
            helper.assertTrue(pet.away() && pet.level() == helper.getLevel() && pet.isAlive() && !pet.travelsWithOwner() && !pet.hurt(pet.damageSources().generic(), 5) && !pet.canBeSeenAsEnemy(), "Its own self waits at home, where nothing reaches it");
            p.hasChangedDimension(); // a real client says so, and until then nothing can hurt them
            helper.assertTrue(!p.hurt(p.damageSources().generic(), 5), "Nobody is hurt before the fight begins");
            helper.assertTrue(!arena.addFreshEntity(EntityType.PIG.create(arena)), "Nothing else gets in");
        }).thenExecuteAfter(ArenaRules.READY + 5, () -> {
            Arena a = Arenas.forTestsArena(p);
            helper.assertTrue(Arenas.phase(p).orElseThrow() == Arena.Phase.FIGHT && heard.ticks > 0 && a.time() > 0, "The fight is on");
            BlockPos high = null;
            for (BlockPos at : BlockPos.betweenClosed(p.blockPosition().offset(-3, 0, -3), p.blockPosition().offset(3, 5, 3))) if (a.level().getBlockState(at).is(Blocks.SAND)) high = at.immutable();
            helper.assertTrue(high != null && a.level().getBlockState(high.east()).getFluidState().isEmpty() && a.level().getFluidState(high.above().east()).isEmpty(), "Sand hangs where it was put, and water doesn't flow");
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock(p, high, net.minecraft.core.Direction.UP, net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action.START));
            helper.assertTrue(heard.struck == 1, "Its things hear of a blow");
            p.getInventory().clearContent();
            p.drop(new ItemStack(Items.DIAMOND, 3), false);
            helper.assertTrue(p.getInventory().countItem(Items.DIAMOND) == 3, "What is thrown away is back in the pack");
            helper.assertTrue(!a.level().addFreshEntity(new ItemEntity(a.level(), p.getX(), p.getY(), p.getZ(), new ItemStack(Items.DIRT))) && p.getInventory().countItem(Items.DIRT) == 1, "Nothing lies on the ground");
            CreatureEntity there = copy(a, pet);
            there.pouch.addItem(new ItemStack(Items.STICK, 4));
            there.setHealth(there.getMaxHealth() / 2);
            there.carryTo(helper.getLevel(), from);
            helper.assertTrue(!there.isRemoved() && there.level() == a.level(), "One that only stands in can't come home itself");
            p.invulnerableTime = 0;
            p.hurt(p.damageSources().fellOutOfWorld(), 10000);
            helper.assertTrue(p.isAlive(), "Nobody dies there");
        }).thenWaitUntil(() -> helper.assertTrue(p.level() == helper.getLevel(), "They are taken home")).thenExecute(() -> {
            helper.assertTrue(p.position().distanceTo(from) < 0.1 && FieldTrip.of(p).isEmpty() && Arenas.phase(p).isEmpty(), "to the very spot: " + p.position());
            helper.assertTrue(p.getInventory().countItem(Items.DIAMOND) == 3 && p.getInventory().countItem(Items.STICK) == 4, "with everything they had, and what their companion was given: " + p.getInventory().countItem(Items.DIAMOND) + " " + p.getInventory().countItem(Items.STICK));
            helper.assertTrue(p.isAlive() && p.getHealth() > 1 && Arenas.rest(p) > 0, "and have to rest before the next");
            helper.assertTrue(ArenaPacks.near(p).equals(List.of(pet)), "There is still one companion");
            helper.assertTrue(!pet.away() && pet.travelsWithOwner() && Math.abs(pet.getHealth() / pet.getMaxHealth() - 0.5) < 0.05 && pet.pouch.countItem(Items.EMERALD) == 2, "The companion is itself again, as hurt as it got: " + pet.getHealth());
            pet.discard();
        }).thenExecuteAfter(2, () -> helper.assertTrue(heard.ended == 1, "The things have ended once: " + heard.ended)).thenWaitUntil(() -> {
            ArenaWorld.forTestsEmpty();
            helper.assertTrue(ArenaWorld.level().isEmpty() && p.server.getLevel(ArenaLevel.KEY) == null, "The empty world closes");
        }).thenSucceed();
    }

    /** Logging out, or a server that stopped, costs nothing: they are where they came from, and so is their companion. */
    @GameTest(template = "floor", batch = "arenaLogout", timeoutTicks = PATIENCE)
    public static void leavingTheGameLeavesTheArena(GameTestHelper helper) {
        ServerPlayer p = visitor(helper, 1);
        Vec3 from = p.position();
        CreatureEntity pet = companion(helper, p);
        UUID id = pet.getUUID();
        helper.assertTrue(Arenas.visit(p, ArenaLand.CITY) == Arenas.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ArenaLevel.is(p.level()), "Brought to the arena")).thenExecute(() -> {
            helper.assertTrue(p.level().getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER), "The drowned city is under water");
            CompoundTag saved = new CompoundTag();
            helper.assertTrue(pet.away() && pet.saveAsPassenger(saved) && !saved.toString().contains("way\":"), "Its own self is saved at home as ever");
            CreatureEntity there = copy(Arenas.forTestsArena(p), pet);
            helper.assertTrue(!there.shouldBeSaved(), "and the one there never is");
            CreatureEntity again = Primordia.CREATURE.get().create(helper.getLevel());
            again.load(saved);
            helper.assertTrue(!again.away(), "So after a crash it is simply itself");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            helper.assertTrue(Arenas.phase(p).isEmpty() && FieldTrip.of(p).isPresent() && !pet.away() && there.isRemoved(), "Logging out leaves the fight, and the way back is kept");
            Path players;
            try {
                players = Files.createTempDirectory("primordia-players");
                CompoundTag tag = new CompoundTag();
                tag.putString("Dimension", ArenaLevel.KEY.location().toString());
                NbtIo.writeCompressed(tag, players.resolve(p.getStringUUID() + ".dat"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            NeoForge.EVENT_BUS.post(new PlayerEvent.LoadFromFile(p, players.toFile(), p.getStringUUID()));
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(p));
            helper.assertTrue(p.level() == helper.getLevel() && p.position().distanceTo(from) < 0.1 && FieldTrip.of(p).isEmpty(), "They log in where they came from: " + p.position());
            helper.assertTrue(helper.getLevel().getEntity(id) == pet && pet.isAlive(), "beside their companion");
            p.teleportTo(ArenaWorld.level().orElseThrow(), 0.5, 90, 0.5, 0, 0);
            helper.assertTrue(p.level() == helper.getLevel(), "An arena is only reached by a challenge");
            pet.discard();
        }).thenSucceed();
    }

    /** Two come: the first to fall lies downed, and when nobody is left to help, both are taken home alive. */
    @GameTest(template = "floor", batch = "arenaTogether", timeoutTicks = PATIENCE)
    public static void aGroupIsBeatenTogether(GameTestHelper helper) {
        ServerPlayer a = visitor(helper, 1), b = visitor(helper, 4);
        Teams.offer(a, b);
        Teams.offer(b, a);
        Map<ServerPlayer, List<UUID>> both = new LinkedHashMap<>();
        both.put(a, List.of());
        both.put(b, List.of());
        CreatureEntity[] pets = {companion(helper, a), companion(helper, a), companion(helper, a)};
        both.put(a, List.of(pets[0].getUUID(), pets[1].getUUID(), pets[2].getUUID()));
        Heard heard = new Heard();
        helper.assertTrue(Arenas.begin(ArenaLand.SAVANNA, both, heard) == Arenas.Answer.COMING, "They may go");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ArenaLevel.is(a.level()) && ArenaLevel.is(b.level()), "Both are there"))
                .thenExecuteAfter(ArenaRules.READY + 5, () -> {
                    Arena arena = Arenas.forTestsArena(a);
                    helper.assertTrue(arena == Arenas.forTestsArena(b) && arena.group() == 2 && arena.players().size() == 2, "in the same arena");
                    helper.assertTrue(arena.packs().size() == 2 && !pets[2].away(), "Each of two brings two companions at most: " + arena.packs().size());
                    for (ServerPlayer p : List.of(a, b)) p.hasChangedDimension();
                    CreatureEntity out = copy(arena, pets[0]);
                    out.bags.addItem(new ItemStack(Items.CHEST));
                    for (var tool : List.of(Items.SHEARS, Items.BRUSH, Items.NAME_TAG, Items.LEAD, Items.GOLDEN_CARROT)) {
                        a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(tool));
                        a.setShiftKeyDown(tool == Items.GOLDEN_CARROT);
                        a.interactOn(out, net.minecraft.world.InteractionHand.MAIN_HAND);
                        helper.assertTrue(a.getMainHandItem().is(tool) && a.getMainHandItem().getCount() == 1 && a.getInventory().countItem(tool) == 1, "A copy takes and gives nothing for good: " + tool);
                    }
                    a.setShiftKeyDown(false);
                    helper.assertTrue(!out.isLeashed() && a.getInventory().countItem(Items.CHEST) == 0, "nor is it led, or stripped of its bags");
                    a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.COOKED_BEEF, 2));
                    out.setHealth(2);
                    a.interactOn(out, net.minecraft.world.InteractionHand.MAIN_HAND);
                    boolean eats = out.getHealth() > 2;
                    a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 2));
                    a.interactOn(out, net.minecraft.world.InteractionHand.MAIN_HAND);
                    helper.assertTrue(eats || out.getHealth() > 2, "but food still heals it");
                    a.getInventory().clearContent();
                    out.bags.clearContent();
                    // It is fed back up once; the next time it falls it is out (a close one may hold on at 1 health first).
                    for (int i = 0; i < 40 && !out.isDowned(); i++) { out.invulnerableTime = 0; out.hurt(out.damageSources().generic(), 10000); }
                    helper.assertTrue(out.isDowned() && !out.isRemoved(), "The first time it only goes down");
                    for (var meal : List.of(Items.COOKED_BEEF, Items.APPLE)) {
                        a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(meal, 2));
                        a.interactOn(out, net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                    helper.assertTrue(!out.isDowned() && out.isAlive(), "Food gets it up");
                    CreatureEntity other = copy(arena, pets[1]);
                    for (int i = 0; i < 40 && !other.isRemoved(); i++) {
                        other.invulnerableTime = 0;
                        other.hurt(other.damageSources().generic(), 10000);
                        if (other.isDowned()) break;
                    }
                    helper.assertTrue(other.isDowned(), "Another's first fall is its own");
                    for (int i = 0; i < 40 && !out.isRemoved(); i++) { out.invulnerableTime = 0; out.hurt(out.damageSources().generic(), 10000); }
                    helper.assertTrue(out.isRemoved() && pets[0].isAlive(), "Nothing gets it up twice: the second fall puts it out of the fight");
                    a.invulnerableTime = b.invulnerableTime = 0;
                    arena.packs().forEach(Entity::discard); // or one might stand over them
                    a.hurt(a.damageSources().generic(), 1000);
                    helper.assertTrue(Forms.isDowned(a) && a.isAlive(), "The first goes down: the other can still help");
                }).thenExecuteAfter(5, () -> {
                    helper.assertTrue(ArenaLevel.is(a.level()) && heard.ended == 0, "The fight goes on");
                    b.hurt(b.damageSources().generic(), 1000);
                }).thenWaitUntil(() -> helper.assertTrue(a.level() == helper.getLevel() && b.level() == helper.getLevel(), "Both are taken home")).thenExecute(() -> {
                    helper.assertTrue(a.isAlive() && b.isAlive() && !Forms.isDowned(a) && !Forms.isDowned(b) && heard.ended == 1, "alive and on their feet");
                    helper.assertTrue(Math.abs(pets[0].getHealth() / pets[0].getMaxHealth() - ArenaRules.FELL) < 0.05, "The one that fell is badly hurt: " + pets[0].getHealth());
                    for (CreatureEntity c : pets) {
                        helper.assertTrue(!c.away(), "and all of the pack is itself again");
                        c.discard();
                    }
                    Teams.leave(a);
                }).thenSucceed();
    }

    /** Every land's ground is written in blocks and biomes the game has. */
    @GameTest(template = "floor", batch = "arenaGround", timeoutTicks = 200)
    public static void everyArenaCanBeBuilt(GameTestHelper helper) {
        for (ArenaLand land : ArenaLand.values()) {
            String wrong = Arenas.forTestsBuild(land, helper.getLevel().registryAccess());
            helper.assertTrue(wrong.isEmpty(), land + ": " + wrong);
            helper.assertTrue(ArenaPlan.of(land, 1).starts().size() == ArenaPlan.PLAYERS, "with room for four in " + land);
        }
        helper.succeed();
    }
}
