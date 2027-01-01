package dev.primordia.neoforge.test;

import dev.primordia.neoforge.breeding.EggBlockEntity;
import dev.primordia.neoforge.nest.EggThieves;
import dev.primordia.core.nest.MigrationRules;
import dev.primordia.core.nest.RaidRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.MovedNest;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.nest.Migrations;
import dev.primordia.neoforge.nest.NestFeatures;
import dev.primordia.neoforge.nest.NestProgress;
import dev.primordia.neoforge.nest.Raids;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** In-game checks for Nest migration and raids (0.11.0). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class NestGameTests {
    private NestGameTests() {}

    private static ServerPlayer creature(GameTestHelper helper, int lifetimeDna) {
        for (int x = 0; x < 7; x++) for (int y = 1; y < 4; y++) for (int z = 0; z < 7; z++)
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.moveTo(helper.absoluteVec(new Vec3(3, 1, 4)));
        NestBlock.hatch(p);
        Evolution.set(p, Evolution.get(p).addDna(lifetimeDna));
        return p;
    }

    private static NestBlockEntity nest(GameTestHelper helper, ServerPlayer owner) {
        helper.setBlock(new BlockPos(3, 1, 2), Primordia.NEST.get());
        NestBlockEntity nest = (NestBlockEntity) helper.getBlockEntity(new BlockPos(3, 1, 2));
        nest.claim(owner);
        Nests.setHome(owner, nest);
        return nest;
    }

    private static CreatureEntity packMember(GameTestHelper helper, ServerPlayer owner) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(4, 1, 3));
        c.setGenome(Presets.ALL.get("starter").apply(owner.getUUID()));
        c.tame(owner);
        c.setNoAi(true);
        return c;
    }

    /** Storage (Nest levels step 1): an old herd moves in, and the Creatures tab moves between pack, Nest and storage. */
    @GameTest(template = "floor", batch = "nest")
    public static void storageTakesTheHerdAndTheTabMovesCreatures(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        NestBlockEntity nest = nest(helper, p);
        var storage = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
        var reg = helper.getLevel().registryAccess();

        // A Nest saved with a herd inside (before storage): its first tick moves the herd into the owner's storage.
        CreatureEntity old = packMember(helper, p);
        CompoundTag oldTag = new CompoundTag();
        old.saveWithoutId(oldTag);
        oldTag.remove("UUID"); // the old herd dropped the UUID
        old.discard();
        CompoundTag saved = nest.saveWithFullMetadata(reg);
        net.minecraft.nbt.ListTag herd = new net.minecraft.nbt.ListTag();
        herd.add(oldTag);
        saved.put("Herd", herd);
        nest.loadWithComponents(saved, reg);
        helper.assertTrue(nest.herdSize() == 1, "The old herd loads");
        NestBlockEntity.serverTick(helper.getLevel(), nest.getBlockPos(), nest.getBlockState(), nest);
        helper.assertTrue(nest.herdSize() == 0 && storage.size(p.getUUID()) == 1, "It moves into storage");
        java.util.UUID oldId = storage.newest(p.getUUID());

        int PACK = dev.primordia.neoforge.network.OpenCreaturesPayload.PACK, NEST = dev.primordia.neoforge.network.OpenCreaturesPayload.NEST,
                STORE = dev.primordia.neoforge.network.OpenCreaturesPayload.STORAGE;
        // Storage to this Nest: it lives here.
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, oldId, STORE, NEST) == null, "Storage to Nest");
        helper.assertTrue(nest.hasResident(oldId) && storage.size(p.getUUID()) == 0, "It lives at the Nest now");
        CreatureEntity resident = (CreatureEntity) helper.getLevel().getEntity(oldId);
        helper.assertTrue(resident != null && resident.order() == dev.primordia.core.companion.Order.NEST, "Kept at the Nest");
        // Nest to pack, pack to storage, storage to pack.
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, oldId, NEST, PACK) == null && !nest.hasResident(oldId)
                && resident.order().inPack(), "Nest to pack");
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, oldId, PACK, STORE) == null && resident.isRemoved()
                && storage.size(p.getUUID()) == 1, "Pack to storage");
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, oldId, STORE, PACK) == null
                && helper.getLevel().getEntity(oldId) instanceof CreatureEntity back && back.isOwnedBy(p), "Storage to pack, same creature");
        // Release: back to the wild, from storage (beside the Nest) or the pack, and a stranger can't release a resident.
        int WILD = dev.primordia.neoforge.network.OpenCreaturesPayload.WILD;
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, oldId, PACK, WILD) == null
                && helper.getLevel().getEntity(oldId) instanceof CreatureEntity freed && !freed.isTame() && freed.getOwnerUUID() == null
                && freed.isAlive(), "Released from the pack: wild, alive, no owner");
        CreatureEntity kept = packMember(helper, p);
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, kept.getUUID(), PACK, STORE) == null, "Stored");
        helper.assertTrue(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, kept.getUUID(), STORE, WILD) == null
                && storage.size(p.getUUID()) == 0 && helper.getLevel().getEntity(kept.getUUID()) instanceof CreatureEntity out && !out.isTame(),
                "Released from storage beside the Nest");
        // A befriended creature stored straight away is named, and an old unnamed one in storage gets a name too.
        CreatureEntity fresh = packMember(helper, p);
        fresh.setGivenName("");
        dev.primordia.neoforge.nest.CreatureStorage.store(p, fresh, true);
        helper.assertTrue(!storage.of(p.getUUID()).get(storage.size(p.getUUID()) - 1).getString(CreatureEntity.TAG_GIVEN_NAME).isEmpty(), "Named when stored");
        storage.of(p.getUUID()).get(storage.size(p.getUUID()) - 1).remove(CreatureEntity.TAG_GIVEN_NAME);
        helper.assertTrue(storage.nameUnnamed(p.getUUID())
                && !storage.of(p.getUUID()).get(storage.size(p.getUUID()) - 1).getString(CreatureEntity.TAG_GIVEN_NAME).isEmpty(), "Old unnamed one named");
        storage.take(p.getUUID(), storage.newest(p.getUUID()));

        // Full storage refuses, and a stranger can't touch the Nest's residents.
        for (int i = 0; i < dev.primordia.neoforge.nest.CreatureStorage.CAPACITY; i++) storage.add(p.getUUID(), new CompoundTag(), true);
        helper.assertTrue("nest.creatures.storage_full".equals(dev.primordia.neoforge.nest.CreatureMoves.tryMove(p, nest, oldId, PACK, STORE)), "Storage full");
        ServerPlayer other = TestPlayers.mock(helper);
        helper.assertTrue("nest.creatures.not_yours".equals(dev.primordia.neoforge.nest.CreatureMoves.tryMove(other, nest, oldId, PACK, NEST)), "Not your Nest");

        // Storage saves and loads, and keeps each creature's UUID.
        CompoundTag file = storage.save(new CompoundTag(), reg);
        var copy = dev.primordia.neoforge.nest.CreatureStorage.FACTORY.deserializer().apply(file, reg);
        helper.assertTrue(copy.size(p.getUUID()) == storage.size(p.getUUID())
                && copy.of(p.getUUID()).stream().allMatch(t -> t.hasUUID("UUID")), "Storage round-trips");
        helper.succeed();
    }

    /** Right-clicking a Nest with the Totem places the Totem instead of opening the Nest screen (0.26.3). */
    @GameTest(template = "floor", batch = "nest")
    public static void theTotemGoesOnTheNestWithAPlainClick(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        NestBlockEntity nest = nest(helper, p);
        var totem = new net.minecraft.world.item.ItemStack(Primordia.TOTEM_ITEM.get());
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, totem);
        var hit = new net.minecraft.world.phys.BlockHitResult(nest.getBlockPos().getCenter().add(0, 0.5, 0), net.minecraft.core.Direction.UP, nest.getBlockPos(), false);
        var r = nest.getBlockState().useItemOn(totem, helper.getLevel(), p, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        helper.assertTrue(r == net.minecraft.world.ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION, "The Totem item gets the click: " + r);
        helper.succeed();
    }

    /**
     * Tribe playtest (Dec 2026): a Totem on the Nest turns it into the pole's carved foot, you come back beside the pole
     * instead of inside it, and sleeping there weaves a nest beside the Totem that unravels by day.
     */
    @GameTest(template = "floor", batch = "campsleep")
    public static void theNestGrowsIntoTheTotemsFootAndYouSleepBesideIt(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        NestBlockEntity nest = nest(helper, p);
        var level = helper.getLevel();
        BlockPos at = nest.getBlockPos();
        level.setBlock(at.above(), Primordia.TOTEM.get().defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
        level.setBlock(at.above(2), Primordia.TOTEM.get().defaultBlockState().setValue(dev.primordia.neoforge.tribe.TotemBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), net.minecraft.world.level.block.Block.UPDATE_ALL);
        helper.assertTrue(level.getBlockState(at).getValue(NestBlock.CAMP), "The Nest becomes the Totem's foot");
        BlockPos respawn = Nests.respawnSpot(level, at);
        helper.assertTrue(Math.abs(respawn.getY() - at.getY()) <= 1 && Math.abs(respawn.getX() - at.getX()) + Math.abs(respawn.getZ() - at.getZ()) == 2,
                "Respawn beside the pole: " + respawn.subtract(at));

        long time = level.getDayTime();
        level.setDayTime(18000);
        level.updateSkyBrightness();
        NestBlock.sleep(p, at);
        BlockPos bed = p.getSleepingPos().orElse(null);
        level.setDayTime(time);
        level.updateSkyBrightness();
        helper.assertTrue(p.isSleeping() && bed != null && !bed.equals(at), "Sleeps beside the Totem, not in the pole: " + bed);
        helper.assertTrue(level.getBlockState(bed).is(Primordia.SLEEPING_NEST.get()), "On a woven nest");
        BlockPos after = p.getRespawnPosition();
        helper.assertTrue(after != null && !after.equals(bed) && Nests.standable(level, after),
                "Respawn stays beside the pole, off the woven nest: " + (after == null ? null : after.subtract(at)));
        p.stopSleeping();

        level.setDayTime(1000);
        level.updateSkyBrightness();
        level.getBlockState(bed).tick(level, bed, level.getRandom());
        level.setDayTime(time);
        level.updateSkyBrightness();
        helper.assertTrue(level.getBlockState(bed).isAir(), "The nest unravels by day");

        level.removeBlock(at.above(2), false);
        level.removeBlock(at.above(), false);
        helper.assertFalse(level.getBlockState(at).getValue(NestBlock.CAMP), "A lone Nest again once the Totem is gone");
        helper.succeed();
    }

    /**
     * Sky's tribe playtest (Dec 2026): with a Totem on the Nest, a respawn spot the game can't use (inside the pole, or
     * under a sleeping nest woven at night) brings you back beside the pole, not to world spawn, and stays your respawn.
     */
    @GameTest(template = "floor", batch = "campsleep")
    public static void aBlockedCampRespawnStillBringsYouHome(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        NestBlockEntity nest = nest(helper, p);
        var level = helper.getLevel();
        BlockPos at = nest.getBlockPos();
        level.setBlock(at.above(), Primordia.TOTEM.get().defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
        level.setBlock(at.above(2), Primordia.TOTEM.get().defaultBlockState().setValue(dev.primordia.neoforge.tribe.TotemBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), net.minecraft.world.level.block.Block.UPDATE_ALL);
        // 1: the respawn was left inside the pole.
        p.setRespawnPosition(level.dimension(), at.above(), 0, true, false);
        BlockPos first = respawnLands(helper, p, at);
        helper.assertTrue(first.equals(p.getRespawnPosition()), "The new spot is kept as the respawn: " + p.getRespawnPosition());
        // 2: a sleeping nest was woven on the respawn spot.
        level.setBlock(first, Primordia.SLEEPING_NEST.get().defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
        BlockPos second = respawnLands(helper, p, at);
        helper.assertTrue(!second.equals(first), "Gets up beside the woven nest, not in it");
        // Someone else's Nest is not a way home.
        level.setBlock(second, Blocks.STONE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
        level.setBlock(second.above(), Blocks.STONE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
        nest.claim(TestPlayers.mock(helper));
        var t = p.findRespawnPositionAndUseSpawnBlock(false, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING);
        var e = net.neoforged.neoforge.event.EventHooks.firePlayerRespawnPositionEvent(p, t, false);
        helper.assertTrue(e.getDimensionTransition().missingRespawnBlock(), "A stranger's Nest doesn't catch you");
        helper.succeed();
    }

    /** Where the respawn sends the player now, checked to be beside the Nest at {@code at}. */
    private static BlockPos respawnLands(GameTestHelper helper, ServerPlayer p, BlockPos at) {
        var t = p.findRespawnPositionAndUseSpawnBlock(false, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING);
        helper.assertTrue(t.missingRespawnBlock(), "The game can't use the saved spot");
        var e = net.neoforged.neoforge.event.EventHooks.firePlayerRespawnPositionEvent(p, t, false);
        var d = e.getDimensionTransition();
        BlockPos lands = BlockPos.containing(d.pos());
        helper.assertTrue(!d.missingRespawnBlock() && d.newLevel() == helper.getLevel() && lands.distManhattan(at) <= 4 && !lands.equals(at.above()),
                "Comes back beside the pole: " + lands.subtract(at));
        helper.assertTrue(e.copyOriginalSpawnPosition(), "Keeps the respawn for next time");
        return lands;
    }

    /** Nest levels (step 2): buying a level, the outpost cap, "Make this my home" and an old Nest's free level. */
    @GameTest(template = "floor", batch = "nest")
    public static void nestLevelsAndTheHomeNest(GameTestHelper helper) {
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1) + 500);
        NestBlockEntity home = nest(helper, p);
        helper.assertTrue(home.nestLevel() == 1 && home.residentCapacity() == 2 && home.radius() == 16, "A new Nest is level 1");
        int evo = Evolution.get(p).level();
        helper.assertTrue(evo >= 2, "Evolution level 2 or more: " + evo);
        helper.assertTrue(dev.primordia.neoforge.nest.NestUpgrades.refusal(p, home).equals("nest.level.goals"), "Has goals to finish first: " + dev.primordia.neoforge.nest.NestUpgrades.refusal(p, home));
        for (int i = 0; i < 2; i++) {
            CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2 + i, 1, 4));
            c.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
            c.tame(p);
            helper.assertTrue(dev.primordia.neoforge.entity.NestKeeping.settle(home, c) == null, "Settles");
        }
        home.addFood(100);
        for (String kind : new String[]{"test:a", "test:b", "test:c"}) dev.primordia.neoforge.data.Journals.befriended(p, kind, kind); // level 2's deeds
        helper.assertTrue(dev.primordia.neoforge.nest.NestUpgrades.refusal(p, home).equals("nest.level.items"), "Needs the materials: " + dev.primordia.neoforge.nest.NestUpgrades.refusal(p, home));
        p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BIRCH_LOG, 16));
        p.getInventory().add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 8));
        int dna = Evolution.get(p).dna();
        helper.assertTrue(dev.primordia.neoforge.nest.NestUpgrades.upgrade(p, home).isEmpty(), "Any logs count");
        helper.assertTrue(home.nestLevel() == 2 && home.residentCapacity() == 3 && home.radius() == 24, "Level 2");
        helper.assertTrue(helper.getLevel().getBlockState(home.getBlockPos()).getValue(NestBlock.LEVEL) == 2, "The block looks it");
        helper.assertTrue(Evolution.get(p).dna() == dna - dev.primordia.core.nest.NestLevels.dna(2)
                && !p.getInventory().contains(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT)), "Paid");

        // A second Nest is an outpost: it doesn't take the home, and stays a level below it.
        BlockPos at = new BlockPos(5, 1, 5);
        helper.setBlock(at, Primordia.NEST.get());
        NestBlockEntity outpost = (NestBlockEntity) helper.getBlockEntity(at);
        outpost.claim(p);
        helper.assertTrue(Nests.isHome(p, home) && !Nests.isHome(p, outpost), "The first Nest stays home");
        // Your Nests stand 32 blocks apart, and you keep one plus one per evolution level.
        BlockPos near = helper.absolutePos(new BlockPos(5, 1, 12)), far = helper.absolutePos(at).offset(40, 0, 0);
        helper.assertTrue(dev.primordia.neoforge.nest.NestLedger.placeRefusal(p, helper.getLevel(), near).equals("entity.nest_block.too_close"), "Too close");
        String farOk = dev.primordia.neoforge.nest.NestLedger.placeRefusal(p, helper.getLevel(), far);
        helper.assertTrue(evo == 2 ? farOk.isEmpty() : farOk.isEmpty() || farOk.equals("entity.nest_block.too_many"), "Far enough: " + farOk);
        helper.assertTrue(dev.primordia.neoforge.nest.NestLedger.placeRefusal(p, helper.getLevel(), helper.absolutePos(at)).equals("entity.nest_block.too_close"),
                "Its own spot isn't counted, but the home next to it is");
        helper.assertTrue(dev.primordia.neoforge.nest.NestUpgrades.refusal(p, outpost).equals("nest.level.outpost"), "Capped below home");
        helper.assertTrue(dev.primordia.neoforge.nest.NestUpgrades.makeHome(p, outpost) && Nests.isHome(p, outpost), "Make this my home");

        // A Nest saved before levels gets its owner's evolution level, for free.
        CompoundTag saved = home.saveWithFullMetadata(helper.getLevel().registryAccess());
        saved.remove("Level");
        home.loadWithComponents(saved, helper.getLevel().registryAccess());
        helper.assertTrue(home.levelPending() && home.residentCapacity() == NestBlockEntity.RESIDENT_CAPACITY, "Old Nest keeps its room until set");
        helper.succeedWhen(() -> { // the Nest's own tick sets it, once a second
            helper.assertTrue(!home.levelPending() && home.nestLevel() == Math.min(5, evo), "Set from the owner's level: " + home.nestLevel());
        });
    }

    @SuppressWarnings("unchecked")
    @GameTest(template = "floor", batch = "nest")
    public static void levelTwoGivesAMigrationScent(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        Migrations.check(p);
        helper.assertFalse(NestFeatures.get(p).migrating(), "No scent at level 1");
        Evolution.set(p, Evolution.get(p).addDna(dev.primordia.core.progress.DnaRewards.nextLevelDna(1))); // level 2
        helper.assertTrue(dev.primordia.neoforge.form.Forms.isEvolved(p) && Evolution.get(p).level() == 2,
                "Hatched at level 2: " + dev.primordia.neoforge.form.Forms.isEvolved(p) + " " + Evolution.get(p).level());
        Migrations.check(p);
        NestProgress np = NestFeatures.get(p);
        helper.assertTrue(np.migrating() && np.scentLevel() == 2, "Level 2 starts a migration: " + np);
        double d = Math.hypot(np.siteX() - p.getX(), np.siteZ() - p.getZ());
        helper.assertTrue(d >= MigrationRules.MIN_DISTANCE - 2 && d <= MigrationRules.MAX_DISTANCE + 2, "Site distance " + d);
        boolean hasScent = false;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) hasScent |= Migrations.isScent(p.getInventory().getItem(i));
        helper.assertTrue(hasScent, "The player carries a Migration Scent");
        Migrations.check(p);
        helper.assertTrue(NestFeatures.get(p).issuedAt() == np.issuedAt(), "The same level doesn't give a second scent");
        // 0.17.5: a lost scent (say, dropped on death) comes back while the migration is on, and doesn't glow.
        p.getInventory().clearContent();
        Migrations.check(p);
        net.minecraft.world.item.ItemStack back = net.minecraft.world.item.ItemStack.EMPTY;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (Migrations.isScent(p.getInventory().getItem(i))) back = p.getInventory().getItem(i);
        helper.assertTrue(!back.isEmpty() && !back.hasFoil(), "A lost scent comes back, without a glint");
        helper.assertTrue(back.get(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER).target().get().pos().getX() == np.siteX(), "Still leads to the same site");
        helper.assertTrue(NestFeatures.get(p).issuedAt() == np.issuedAt(), "Restoring doesn't restart the migration");
        // 0.23.0: the scent is its own pouch, and an old compass scent is swapped for one leading to the same site.
        helper.assertTrue(back.is(dev.primordia.neoforge.Primordia.MIGRATION_SCENT.get()), "The scent is the Migration Scent pouch");
        p.getInventory().clearContent();
        var old = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COMPASS);
        back.getComponents().forEach(c -> old.set((net.minecraft.core.component.DataComponentType<Object>) c.type(), c.value()));
        p.getInventory().add(old);
        Migrations.check(p);
        int pouches = 0, compasses = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            var s = p.getInventory().getItem(i);
            if (s.is(dev.primordia.neoforge.Primordia.MIGRATION_SCENT.get()) && Migrations.isScent(s)
                    && s.get(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER).target().get().pos().getZ() == np.siteZ()) pouches++;
            if (s.is(net.minecraft.world.item.Items.COMPASS)) compasses++;
        }
        helper.assertTrue(pouches == 1 && compasses == 0, "An old compass scent is swapped for the pouch: " + pouches + ", " + compasses);
        // Saves and loads.
        var tag = NestProgress.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, np).getOrThrow();
        helper.assertTrue(NestProgress.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag).getOrThrow().equals(np), "Progress round-trips");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "nest")
    public static void migrationNeedsThePackAndPays(GameTestHelper helper) {
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        BlockPos at = nest.getBlockPos();
        long now = p.server.overworld().getGameTime();
        String dim = helper.getLevel().dimension().location().toString();
        NestFeatures.set(p, NestFeatures.get(p).withScent(2, dim, at.getX() + 5, at.getZ(), now, 1));
        int dna = Evolution.get(p).dna();
        helper.assertFalse(Migrations.tryArrive(p, nest), "Without half the pack the migration isn't done");
        helper.assertTrue(NestFeatures.get(p).migrating(), "It can still be finished");
        packMember(helper, p);
        helper.assertTrue(Migrations.tryArrive(p, nest), "With the pack it is");
        helper.assertTrue(nest.residentCapacity() == dev.primordia.core.nest.NestLevels.residents(nest.nestLevel()) + MigrationRules.HERD_BONUS, "New Nest has more room");
        helper.assertTrue(Evolution.get(p).dna() == dna + MigrationRules.rewardDna(2), "Migration DNA paid");
        helper.assertFalse(NestFeatures.get(p).migrating(), "Migration over");
        // The room survives a save.
        CompoundTag saved = nest.saveWithFullMetadata(helper.getLevel().registryAccess());
        var copy = new NestBlockEntity(at, nest.getBlockState());
        copy.loadWithComponents(saved, helper.getLevel().registryAccess());
        helper.assertTrue(copy.residentCapacity() == nest.residentCapacity(), "Room saves");

        // A scent that is three days old has faded.
        NestFeatures.set(p, NestFeatures.get(p).withScent(3, dim, at.getX(), at.getZ(), now - MigrationRules.WINDOW_TICKS - 1, 0));
        helper.assertFalse(Migrations.tryArrive(p, nest), "Too late");
        helper.assertFalse(NestFeatures.get(p).migrating(), "The scent faded");
        helper.succeed();
    }

    private static Raids.Raid raid(GameTestHelper helper, ServerPlayer p, NestBlockEntity nest) {
        var genome = Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
        Raids.Raid r = Raids.start(p, nest, "test:raider", "Raider", genome, 0);
        Raids.tickAll(p.server);
        helper.assertTrue(r.spawned() && r.raiders.size() == RaidRules.raiders(Evolution.get(p).level()), "Raiders arrive: " + r.raiders.size());
        helper.assertTrue(r.raiders.stream().allMatch(c -> c.getTags().contains(Raids.RAIDER_TAG)), "Raiders are tagged");
        return r;
    }

    /** An egg of {@code p}'s at {@code rel}, {@code along} ticks along. */
    private static EggBlockEntity egg(GameTestHelper helper, ServerPlayer p, BlockPos rel, int along) {
        helper.setBlock(rel, Primordia.CREATURE_EGG.get());
        var egg = (EggBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(rel));
        egg.start(new dev.primordia.neoforge.breeding.EggData(Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), "", java.util.List.of()), p);
        egg.advance(along);
        return egg;
    }

    /** A raid with one that wants an egg, held still where {@code rel} is. */
    private static Raids.Raid thieves(GameTestHelper helper, ServerPlayer p, NestBlockEntity nest, BlockPos rel) {
        Raids.Raid r = Raids.start(p, nest, "test:raider", "Raider", Presets.ALL.get("starter").apply(java.util.UUID.randomUUID()), 0);
        helper.assertTrue(!r.wantsEggs, "A first raid is after food only");
        r.wantsEggs = true;
        Raids.tickAll(p.server);
        helper.assertTrue(r.thief != null && r.thief != r.leader() && r.egg != null, "One is after an egg");
        for (CreatureEntity c : r.raiders) c.setNoAi(true);
        r.thief.moveTo(helper.absoluteVec(Vec3.atBottomCenterOf(rel)));
        return r;
    }

    /** A thief takes an egg and the raid goes on. Beaten, it drops the egg, which goes on from where it was. */
    @GameTest(template = "floor", batch = "nest_thief")
    public static void aBeatenThiefDropsTheEgg(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        BlockPos rel = new BlockPos(6, 1, 6), at = helper.absolutePos(rel);
        egg(helper, p, rel, 9000);
        Raids.Raid r = thieves(helper, p, nest, new BlockPos(5, 1, 5));
        CreatureEntity thief = r.thief;
        Raids.tickAll(p.server);
        helper.assertBlockPresent(Blocks.AIR, rel);
        helper.assertTrue(EggThieves.carries(thief) && r.outcome == null && !r.raiders.contains(thief), "It has the egg, and the raid goes on");
        thief.kill();
        Raids.tickAll(p.server);
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(5), i -> i.getItem().is(Primordia.CREATURE_EGG_ITEM.get()));
        helper.assertTrue(drops.size() == 1 && !EggThieves.carries(thief), "It drops the egg: " + drops.size());
        helper.setBlock(rel, Primordia.CREATURE_EGG.get());
        var stack = drops.get(0).getItem();
        var back = (EggBlockEntity) level.getBlockEntity(at);
        back.setDown(stack, stack.get(Primordia.EGG_DATA.get()), p);
        helper.assertTrue(back.progress() >= 9000 && back.takenBy().isEmpty() && p.getUUID().equals(back.keeper()), "It goes on from where it was: " + back.progress());
        drops.get(0).discard();
        Raids.reset();
        r.raiders.forEach(CreatureEntity::discard);
        helper.succeed();
    }

    /** One that got away sets the egg down. It hatches wild while they are by it, and for its keeper once they are gone. One that was saved with an egg sets it down too. */
    @GameTest(template = "floor", batch = "nest_thief")
    public static void aStolenEggIsSetDownAndCanBeWonBack(GameTestHelper helper) {
        var level = helper.getLevel();
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        BlockPos rel = new BlockPos(6, 1, 6);
        for (int round = 0; round < 3; round++) {
            egg(helper, p, rel, 23000);
            Raids.Raid r = thieves(helper, p, nest, new BlockPos(5, 1, 5));
            CreatureEntity thief = r.thief;
            Raids.tickAll(p.server);
            helper.assertTrue(EggThieves.carries(thief), "It has the egg");
            if (round == 2) { // its chunk goes and comes back
                var saved = new net.minecraft.nbt.CompoundTag();
                thief.save(saved);
                Raids.reset();
                r.raiders.forEach(CreatureEntity::discard);
                thief.discard();
                thief = (CreatureEntity) net.minecraft.world.entity.EntityType.create(saved, level).orElseThrow();
                thief.setUUID(java.util.UUID.randomUUID());
                helper.assertTrue(level.addFreshEntity(thief), "It comes back");
                Raids.tickAll(p.server);
            } else Raids.stopping(p.server);
            BlockPos at = BlockPos.findClosestMatch(helper.absolutePos(rel), 5, 3, b -> level.getBlockEntity(b) instanceof EggBlockEntity).orElse(null);
            helper.assertTrue(at != null && !EggThieves.carries(thief) && thief.isAlive() && !thief.getTags().contains(Raids.RAIDER_TAG), "It sets the egg down and stays, round " + round);
            var egg = (EggBlockEntity) level.getBlockEntity(at);
            helper.assertTrue(egg.progress() == dev.primordia.core.breeding.BreedingRules.INCUBATION_TICKS - dev.primordia.core.nest.EggThiefRules.LEAST_LEFT, "With five minutes left: " + egg.progress());
            if (round == 1) thief.discard();
            CreatureEntity young = egg.hatch(level, at);
            helper.assertTrue(young != null && young.isTame() == (round == 1), "Theirs while they are by it, round " + round);
            young.discard();
            thief.discard();
        }
        helper.succeed();
    }

    /** By itself it walks to the egg, takes it and carries it away from the Nest. */
    @GameTest(template = "floor", batch = "nest_thief_walk", timeoutTicks = 400)
    public static void aThiefWalksToTheEggAndRuns(GameTestHelper helper) {
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        BlockPos rel = new BlockPos(3, 1, 3);
        egg(helper, p, rel, 0);
        Raids.Raid r = thieves(helper, p, nest, new BlockPos(6, 1, 6));
        CreatureEntity thief = r.thief;
        thief.setNoAi(false);
        Vec3[] took = {null};
        helper.onEachTick(() -> {
            Raids.tickAll(p.server);
            if (took[0] == null && EggThieves.carries(thief)) took[0] = thief.position();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(took[0] != null, "It takes the egg, now at " + thief.blockPosition());
            Vec3 at = Vec3.atBottomCenterOf(nest.getBlockPos()); // the test's walls are close by, so it can't get far
            helper.assertTrue(thief.position().distanceTo(took[0]) > 2 && thief.position().distanceTo(at) > took[0].distanceTo(at) - 0.5, "It runs with it, from " + took[0] + " to " + thief.position());
            Raids.reset();
            r.raiders.forEach(CreatureEntity::discard);
            thief.discard();
        });
    }

    /** Behind walls an egg is safe, and a Turtle Egg nearer to the thief goes first. */
    @GameTest(template = "floor", batch = "nest_thief")
    public static void wallsAndDecoysKeepAnEgg(GameTestHelper helper) {
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        BlockPos rel = new BlockPos(6, 1, 6);
        egg(helper, p, rel, 0);
        for (var d : net.minecraft.core.Direction.values()) if (d != net.minecraft.core.Direction.DOWN) helper.setBlock(rel.relative(d), Blocks.GLASS);
        Raids.Raid r = thieves(helper, p, nest, new BlockPos(4, 1, 6));
        CreatureEntity thief = r.thief;
        Raids.tickAll(p.server);
        helper.assertTrue(!EggThieves.carries(thief) && helper.getBlockState(rel).is(Primordia.CREATURE_EGG.get()), "Not through the glass");
        BlockPos decoy = new BlockPos(3, 1, 6);
        helper.setBlock(decoy, Blocks.TURTLE_EGG);
        r.egg = helper.absolutePos(decoy);
        Raids.tickAll(p.server);
        helper.assertTrue(EggThieves.carries(thief) && helper.getBlockState(decoy).isAir(), "It takes the Turtle Egg");
        Raids.stopping(p.server);
        helper.assertTrue(thief.isRemoved() && helper.getBlockState(rel).is(Primordia.CREATURE_EGG.get()), "And is off with it");
        for (var d : net.minecraft.core.Direction.values()) helper.setBlock(rel.relative(d), d == net.minecraft.core.Direction.DOWN ? helper.getBlockState(rel.below()) : Blocks.AIR.defaultBlockState());
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "nest", timeoutTicks = 200)
    public static void raidersRunWhenTheirLeaderFalls(GameTestHelper helper) {
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        Raids.Raid r = raid(helper, p, nest);
        helper.assertTrue(r.raiders.size() >= 2, "Need a leader and a follower: " + r.raiders.size());
        CreatureEntity follower = r.raiders.get(1);
        follower.moveTo(r.leader().position());
        float hp = follower.getHealth();
        follower.hurt(helper.getLevel().damageSources().generic(), 5);
        helper.assertTrue(Math.abs(hp - follower.getHealth() - 5 * dev.primordia.core.nest.RaidRoles.AURA_DAMAGE_TAKEN) < 0.01,
                "A raider by its leader should take 20% less: lost " + (hp - follower.getHealth()));
        r.leader().kill();
        helper.onEachTick(() -> Raids.tickAll(p.server));
        helper.succeedWhen(() -> {
            helper.assertTrue(r.outcome == Raids.Outcome.DEFENDED, "Outcome " + r.outcome);
            helper.assertTrue(r.raiders.stream().allMatch(c -> c.isRemoved() || !c.isAlive()), "The rest should be gone");
        });
    }

    @GameTest(template = "floor", batch = "nest")
    public static void raidersReachingTheNestTakeAStack(GameTestHelper helper) {
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        nest.addFood(100);
        Raids.Raid r = raid(helper, p, nest);
        r.raiders.get(1).moveTo(Vec3.atBottomCenterOf(nest.getBlockPos()));
        Raids.tickAll(p.server);
        helper.assertTrue(r.outcome == Raids.Outcome.FOOD_TAKEN, "Outcome " + r.outcome);
        helper.assertTrue(nest.food() == 100 - RaidRules.FOOD_TAKEN, "One stack taken: " + nest.food());
        helper.assertTrue(r.raiders.stream().allMatch(CreatureEntity::isRemoved), "Raiders leave");
        helper.assertTrue(helper.getBlockState(new BlockPos(3, 1, 2)).is(Primordia.NEST.get()), "No block damage");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "nest")
    public static void beatingOrImpressingEndsTheRaid(GameTestHelper helper) {
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        nest.addFood(100);
        Raids.Raid r = raid(helper, p, nest);
        int dna = Evolution.get(p).dna();
        r.raiders.forEach(c -> c.kill());
        Raids.tickAll(p.server);
        helper.assertTrue(r.outcome == Raids.Outcome.DEFENDED && Evolution.get(p).dna() == dna + RaidRules.DEFENDED_DNA, "Defended: " + r.outcome);
        helper.assertTrue(nest.food() == 100, "Food kept");

        Raids.Raid r2 = raid(helper, p, nest);
        r2.leader().tame(p);
        Raids.tickAll(p.server);
        helper.assertTrue(r2.outcome == Raids.Outcome.CALMED, "Impressing the leader calls it off: " + r2.outcome);
        helper.assertTrue(r2.raiders.stream().noneMatch(c -> c.getTags().contains(Raids.RAIDER_TAG)), "No longer raiders");
        helper.assertTrue(Raids.raidOn(p.getUUID()) == null, "Raid over");

        Raids.Raid r3 = raid(helper, p, nest);
        p.moveTo(p.getX() + RaidRules.OWNER_RANGE + 10, p.getY(), p.getZ());
        Raids.tickAll(p.server);
        helper.assertTrue(r3.outcome == Raids.Outcome.CALLED_OFF, "With the owner away the raid stops: " + r3.outcome);
        helper.assertTrue(r3.raiders.stream().allMatch(CreatureEntity::isRemoved), "Raiders gone");
        helper.succeed();
    }

    // ---- the Nest order: allies that live at the Nest --------------------------------------------------------

    private static void whistle(CreatureEntity c, ServerPlayer p, int times) {
        for (int i = 0; i < times; i++) dev.primordia.neoforge.progress.BoneWhistleItem.whistleAt(p, c);
    }

    /** Whistling at one creature cycles follow, stay, hunt, Nest: at the Nest it roams there and frees its pack slot. */
    @GameTest(template = "floor", batch = "nest")
    public static void anAllyCanLiveAtTheNest(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        NestBlockEntity nest = nest(helper, p);
        CreatureEntity c = packMember(helper, p);
        helper.assertTrue(CreatureEntity.packSize(p) == 1, "In the pack at first");
        whistle(c, p, 3);
        helper.assertTrue(c.order() == dev.primordia.core.companion.Order.NEST, "Fourth order is the Nest: " + c.order());
        helper.assertTrue(nest.getBlockPos().equals(c.keptAt()) && nest.hasResident(c.getUUID()), "Lives at the home Nest");
        helper.assertTrue(c.hasRestriction() && c.getRestrictCenter().equals(nest.getBlockPos())
                && c.getRestrictRadius() == nest.radius(), "Roams around the Nest");
        helper.assertTrue(CreatureEntity.packSize(p) == 0 && !c.travelsWithOwner(),
                "Frees its pack slot and doesn't follow");
        helper.assertFalse(c.isOrderedToSit(), "Not sitting: it wanders");
        whistle(c, p, 1);
        helper.assertTrue(c.order() == dev.primordia.core.companion.Order.FOLLOW && c.keptAt() == null && !c.hasRestriction()
                && nest.residentCount() == 0 && CreatureEntity.packSize(p) == 1, "Whistled again: back in the pack");
        helper.succeed();
    }

    /** A companion parked on Stay in an unloaded chunk still takes its pack slot; one left at the Nest does not. */
    @GameTest(template = "floor", batch = "nest")
    public static void parkedCompanionsStillFillThePack(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        var roster = dev.primordia.neoforge.ownership.OwnershipData.get(p.server);
        var owner = dev.primordia.core.ownership.Owner.player(p.getUUID());
        CompoundTag stay = new CompoundTag();
        stay.putString("Order", dev.primordia.core.companion.Order.STAY.id());
        CompoundTag home = new CompoundTag();
        home.putString("Order", dev.primordia.core.companion.Order.NEST.id());
        var parked = java.util.UUID.randomUUID();
        var resident = java.util.UUID.randomUUID();
        roster.putMember(new dev.primordia.core.ownership.Roster.Entry<>(parked, owner, "Parked", "minecraft:overworld",
                5000, 64, 5000, dev.primordia.core.ownership.Roster.State.UNLOADED, 0, stay));
        roster.putMember(new dev.primordia.core.ownership.Roster.Entry<>(resident, owner, "Home", "minecraft:overworld",
                5000, 64, 5000, dev.primordia.core.ownership.Roster.State.UNLOADED, 0, home));
        try {
            packMember(helper, p);
            helper.assertTrue(CreatureEntity.packSize(p) == 2, "One here plus one parked far away: " + CreatureEntity.packSize(p));
        } finally {
            roster.removeMember(parked);
            roster.removeMember(resident);
        }
        helper.succeed();
    }

    /** A resident only rejoins a pack with room; without a Nest the cycle skips the Nest order. */
    @GameTest(template = "floor", batch = "nest")
    public static void nestResidentsNeedRoom(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        CreatureEntity homeless = packMember(helper, p);
        whistle(homeless, p, 3);
        helper.assertTrue(homeless.order() == dev.primordia.core.companion.Order.FOLLOW, "No Nest: back to follow, " + homeless.order());
        nest(helper, p);
        CreatureEntity c = packMember(helper, p);
        whistle(c, p, 3);
        helper.assertTrue(c.order() == dev.primordia.core.companion.Order.NEST, "Sent home");
        while (CreatureEntity.packSize(p) < CreatureEntity.packLimit(p)) packMember(helper, p);
        whistle(c, p, 1);
        helper.assertTrue(c.order() == dev.primordia.core.companion.Order.NEST, "Full pack: it stays at the Nest");
        helper.succeed();
    }

    /** A resident keeps its Nest through a save, guards it, and waits where it is if the Nest is broken. */
    @GameTest(template = "floor", batch = "nest")
    public static void nestResidentsGuardAndRemember(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        NestBlockEntity nest = nest(helper, p);
        BlockPos at = nest.getBlockPos();
        CreatureEntity c = packMember(helper, p);
        whistle(c, p, 3);
        CompoundTag tag = new CompoundTag();
        c.saveWithoutId(tag);
        CreatureEntity copy = Primordia.CREATURE.get().create(helper.getLevel());
        copy.load(tag);
        helper.assertTrue(copy.order() == dev.primordia.core.companion.Order.NEST && at.equals(copy.keptAt())
                && copy.hasRestriction(), "Saved and loaded: still lives at the Nest");
        var zombie = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(5, 1, 5));
        zombie.setNoAi(true);
        helper.assertTrue(dev.primordia.neoforge.entity.NestKeeping.guards(c, zombie), "Guards against a monster at the Nest");
        zombie.moveTo(Vec3.atCenterOf(at).add(40, 0, 0));
        helper.assertFalse(dev.primordia.neoforge.entity.NestKeeping.guards(c, zombie), "Ignores one far from the Nest");
        zombie.discard();
        helper.setBlock(new BlockPos(3, 1, 2), Blocks.AIR);
        dev.primordia.neoforge.entity.NestKeeping.check(c);
        helper.assertTrue(c.order() == dev.primordia.core.companion.Order.STAY && c.keptAt() == null, "Nest gone: it stays put");
        helper.succeed();
    }

    /** The journal lists every Nest you own, home first, with who lives there; a broken Nest drops off the list. */
    @GameTest(template = "floor", batch = "nest")
    public static void journalListsAllYourNests(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        helper.setBlock(new BlockPos(1, 1, 5), Primordia.NEST.get());
        NestBlockEntity old = (NestBlockEntity) helper.getBlockEntity(new BlockPos(1, 1, 5));
        old.claim(p);
        NestBlockEntity home = nest(helper, p);
        CreatureEntity c = packMember(helper, p);
        whistle(c, p, 3);
        var rows = dev.primordia.neoforge.nest.NestLedger.rows(p).stream()
                .filter(r -> Math.abs(r.x() - home.getBlockPos().getX()) < 8 && Math.abs(r.z() - home.getBlockPos().getZ()) < 8).toList();
        helper.assertTrue(rows.size() == 2, "Both Nests listed: " + rows);
        helper.assertTrue(rows.get(0).home() && rows.get(0).x() == home.getBlockPos().getX() && rows.get(0).z() == home.getBlockPos().getZ(),
                "Home Nest first: " + rows);
        helper.assertTrue(rows.get(0).residents().equals(java.util.List.of(c.getName().getString())), "Shows who lives there: " + rows.get(0));
        var snap = dev.primordia.neoforge.data.Journals.snapshot(p);
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.encode(buf, new dev.primordia.neoforge.network.SyncJournalPayload(snap));
        var back = dev.primordia.neoforge.network.SyncJournalPayload.STREAM_CODEC.decode(buf).snapshot();
        helper.assertTrue(back.nests().equals(snap.nests()) && !snap.nests().isEmpty(), "Nest rows reach the client");
        helper.setBlock(new BlockPos(1, 1, 5), Blocks.AIR);
        long left = dev.primordia.neoforge.nest.NestLedger.rows(p).stream()
                .filter(r -> Math.abs(r.x() - home.getBlockPos().getX()) < 8 && Math.abs(r.z() - home.getBlockPos().getZ()) < 8).count();
        helper.assertTrue(left == 1, "Broken Nest is forgotten");
        helper.succeed();
    }

    /** A resident's body stays with the Nest: saved, loaded again, copied to the ledger, and refreshed when it changes. */
    @GameTest(template = "floor", batch = "nest")
    public static void residentsKeepTheirBodies(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        NestBlockEntity nest = nest(helper, p);
        CreatureEntity c = packMember(helper, p);
        whistle(c, p, 3);
        var provider = helper.getLevel().registryAccess();
        var kept = nest.residents().get(c.getUUID());
        helper.assertTrue(kept != null && kept.body().equals(c.genome()) && kept.body().isPresent(), "The Nest knows its body");
        var tag = nest.saveWithoutMetadata(provider);
        NestBlockEntity again = new NestBlockEntity(nest.getBlockPos(), nest.getBlockState());
        again.loadWithComponents(tag, provider);
        helper.assertTrue(again.residents().equals(nest.residents()), "Saved and loaded: " + again.residents().keySet());
        // One saved before bodies were kept: ids and names only.
        tag.remove("Living");
        var ids = new net.minecraft.nbt.ListTag();
        ids.add(net.minecraft.nbt.NbtUtils.createUUID(c.getUUID()));
        var names = new net.minecraft.nbt.ListTag();
        names.add(net.minecraft.nbt.StringTag.valueOf("Mossy"));
        tag.put("Residents", ids);
        tag.put("ResidentNames", names);
        NestBlockEntity old = new NestBlockEntity(nest.getBlockPos(), nest.getBlockState());
        old.loadWithComponents(tag, provider);
        helper.assertTrue(old.residentNames().equals(java.util.List.of("Mossy")) && old.residents().get(c.getUUID()).body().isEmpty(), "An older save keeps who lives there");
        old.refresh(c);
        helper.assertTrue(old.residents().get(c.getUUID()).equals(kept), "Its body is filled in once it is loaded near the Nest");
        helper.succeed();
    }

    /** The Nests tab lists your Nests with who lives there, reaches the client whole, and Make Home there works on a Nest you own and no other. */
    @GameTest(template = "floor", batch = "nest")
    public static void nestsTabListsAndChoosesHome(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0), other = creature(helper, 0);
        helper.setBlock(new BlockPos(1, 1, 5), Primordia.NEST.get());
        NestBlockEntity first = (NestBlockEntity) helper.getBlockEntity(new BlockPos(1, 1, 5));
        first.claim(p);
        NestBlockEntity home = nest(helper, p);
        CreatureEntity c = packMember(helper, p);
        whistle(c, p, 3);
        var cards = dev.primordia.neoforge.nest.NestList.cards(p, home.getBlockPos());
        var top = cards.get(0);
        helper.assertTrue(cards.size() == 2 && top.home() && top.at().pos().equals(home.getBlockPos()), "Home first: " + cards);
        helper.assertTrue(top.bodies().equals(java.util.List.of(c.genome())) && !top.biome().isEmpty(), "Who lives there and where it stands: " + top.biome());
        var msg = new dev.primordia.neoforge.network.OpenNestsPayload(home.getBlockPos(), dev.primordia.neoforge.nest.CreatureMoves.shell(p, home), 4, 3, cards);
        var buf = io.netty.buffer.Unpooled.buffer();
        dev.primordia.neoforge.network.OpenNestsPayload.STREAM_CODEC.encode(buf, msg);
        helper.assertTrue(dev.primordia.neoforge.network.OpenNestsPayload.STREAM_CODEC.decode(buf).equals(msg) && !buf.isReadable(), "The tab reaches the client whole");

        p.moveTo(home.getBlockPos().getCenter());
        var target = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), first.getBlockPos());
        helper.assertTrue(dev.primordia.neoforge.nest.NestList.chooseHome(p, home.getBlockPos(), target)
                && dev.primordia.neoforge.entity.Nests.isHome(p, first) && !dev.primordia.neoforge.entity.Nests.isHome(p, home), "The other Nest is home now");
        helper.assertTrue(!dev.primordia.neoforge.nest.NestList.chooseHome(p, home.getBlockPos(), target), "It already is");
        var nowhere = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), first.getBlockPos().above(5));
        helper.assertTrue(!dev.primordia.neoforge.nest.NestList.chooseHome(p, home.getBlockPos(), nowhere), "Not where no Nest stands");
        other.moveTo(home.getBlockPos().getCenter());
        dev.primordia.neoforge.nest.NestList.chooseHome(other, home.getBlockPos(), target);
        helper.assertTrue(!dev.primordia.neoforge.entity.Nests.isHome(other, first), "Not another player's Nest");
        helper.succeed();
    }

    /** Travel between Nests: curled up for a moment, then awake at the other with the pack. A hit, an enemy or a raid stops it; so does a place never seen. */
    @GameTest(template = "floor", batch = "nesttravel", timeoutTicks = 400)
    public static void travelBetweenNests(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        NestBlockEntity home = nest(helper, p);
        // The other Nest stands out of this one's ring, on its own small floor.
        BlockPos farAt = home.getBlockPos().offset(0, 0, 40);
        var level = helper.getLevel();
        for (BlockPos b : BlockPos.betweenClosed(farAt.offset(-6, -1, -6), farAt.offset(6, 5, 6)))
            level.setBlockAndUpdate(b, b.getY() < farAt.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(farAt, Primordia.NEST.get().defaultBlockState());
        ((NestBlockEntity) level.getBlockEntity(farAt)).claim(p);
        dev.primordia.neoforge.nest.NestLedger.record((NestBlockEntity) level.getBlockEntity(farAt));
        dev.primordia.neoforge.nest.NestLedger.record(home);
        var to = net.minecraft.core.GlobalPos.of(level.dimension(), farAt);
        CreatureEntity a = packMember(helper, p), b = packMember(helper, p);
        java.util.function.BooleanSupplier go = () -> dev.primordia.neoforge.nest.NestTravels.start(p, home.getBlockPos(), to);
        java.util.function.Supplier<String> why = () -> dev.primordia.neoforge.nest.NestList.cards(p, home.getBlockPos()).stream().filter(c -> c.at().equals(to)).findFirst().orElseThrow().travel().refusal();

        var zombie = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(6, 1, 6));
        zombie.setNoAi(true);
        helper.assertTrue(!go.getAsBoolean() && why.get().equals("nest.travel.enemy"), "Not beside an enemy: " + why.get());
        zombie.discard();
        helper.runAfterDelay(70, () -> { // a player who just joined can't be hurt for three seconds
            // As below: a party another test left standing beside this floor is an enemy too (PR 1433: troops left by goodsStayWithThePartyAndWaitAtTheHall).
            for (var m : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(dev.primordia.core.nest.NestTravel.ENEMY_RANGE))) if (m != a && m != b) m.discard();
            helper.assertTrue(why.get().isEmpty() && go.getAsBoolean() && dev.primordia.neoforge.nest.NestTravels.travelling(p), "Curled up: " + why.get());
            dev.primordia.neoforge.nest.NestTravels.tick(p, level.getGameTime() + 5);
            helper.assertTrue(p.distanceToSqr(home.getBlockPos().getCenter()) < 64, "Not there yet");
            p.invulnerableTime = 0;
            p.hurt(level.damageSources().generic(), 1);
            helper.assertTrue(!dev.primordia.neoforge.nest.NestTravels.travelling(p) && why.get().equals("nest.travel.hurt"), "A hit ends it, and for ten seconds: " + why.get());
            helper.runAfterDelay(dev.primordia.core.nest.NestTravel.HIT_TICKS + 1, () -> {
                p.moveTo(helper.absoluteVec(new Vec3(3, 1, 4)));
                // Whatever wandered over in these ten seconds, from another test or out of the night, is an enemy too.
                for (var m : level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(dev.primordia.core.nest.NestTravel.ENEMY_RANGE))) if (m != a && m != b) m.discard();
                helper.assertTrue(go.getAsBoolean(), "Again: " + why.get());
                dev.primordia.neoforge.nest.NestTravels.wakeForTest(p);
                helper.assertTrue(p.distanceToSqr(farAt.getCenter()) < 100, "Awake at the other Nest: " + p.position());
                helper.assertTrue(level.noCollision(p), "With room to stand");
                for (CreatureEntity c : java.util.List.of(a, b)) helper.assertTrue(c.distanceToSqr(p) < 100, "The whole pack came: " + c.position());
                helper.assertTrue(!go.getAsBoolean(), "Not from outside the ring");
                helper.succeed();
            });
        });
    }

    /** A teammate may travel to a Nest they have stood at, until its owner closes it; a stranger never. */
    @GameTest(template = "floor", batch = "nesttravel")
    public static void teammatesTravelWhereTheyHaveBeen(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0), mate = TestPlayers.mock(helper);
        NestBlockEntity nest = nest(helper, p);
        dev.primordia.neoforge.nest.NestLedger.record(nest);
        var server = helper.getLevel().getServer();
        // The mate's own Nest is far off: only the ledger knows it, as for any Nest nobody is near.
        var own = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), nest.getBlockPos().offset(300, 0, 0));
        var here = net.minecraft.core.GlobalPos.of(helper.getLevel().dimension(), nest.getBlockPos());
        dev.primordia.neoforge.nest.NestLedger.enter(server, own, new dev.primordia.neoforge.nest.NestLedger.Entry(mate.getUUID(), 0, 1, "nest", java.util.List.of(), 2, ""));
        java.util.function.Supplier<java.util.Optional<String>> card = () -> dev.primordia.neoforge.nest.NestList.cards(mate, own.pos()).stream()
                .filter(c -> c.at().equals(here)).findFirst().map(c -> c.travel().refusal());
        mate.moveTo(nest.getBlockPos().getCenter());
        dev.primordia.neoforge.nest.NestTravels.visit(mate);
        mate.moveTo(own.pos().getCenter());
        helper.assertTrue(card.get().isEmpty(), "A stranger's Nest isn't listed");
        java.util.UUID team = java.util.UUID.randomUUID();
        dev.primordia.neoforge.team.Teams.roster(server).restore(team, java.util.List.of(p.getUUID(), mate.getUUID()));
        helper.assertTrue(card.get().isEmpty(), "Nor a teammate's never stood at");
        mate.moveTo(nest.getBlockPos().getCenter());
        dev.primordia.neoforge.nest.NestTravels.visit(mate);
        mate.moveTo(own.pos().getCenter());
        helper.assertTrue(card.get().equals(java.util.Optional.of("")), "Listed once they have been there: " + card.get());
        helper.assertTrue(!dev.primordia.neoforge.nest.NestTravels.setOpen(mate, here, false), "Only its owner closes it");
        dev.primordia.neoforge.nest.NestTravels.setOpen(p, here, false);
        helper.assertTrue(card.get().equals(java.util.Optional.of("nest.travel.closed")), "Closed: " + card.get());
        var reg = helper.getLevel().registryAccess();
        var saved = dev.primordia.neoforge.nest.NestLedger.get(server).save(new CompoundTag(), reg);
        helper.assertTrue(saved.toString().contains("Visitors") && saved.toString().contains("Closed"), "Kept in the save");
        dev.primordia.neoforge.team.Teams.roster(server).leave(p.getUUID());
        dev.primordia.neoforge.team.Teams.roster(server).leave(mate.getUUID());
        helper.assertTrue(card.get().isEmpty(), "Gone with the team");
        dev.primordia.neoforge.nest.NestLedger.forget(helper.getLevel(), own.pos());
        helper.succeed();
    }

    /** Places a Nest as {@code p} would, through the block's own placement hook. */
    private static BlockPos place(GameTestHelper helper, ServerPlayer p, BlockPos rel) {
        helper.setBlock(rel, Primordia.NEST.get());
        BlockPos at = helper.absolutePos(rel);
        var state = helper.getLevel().getBlockState(at);
        state.getBlock().setPlacedBy(helper.getLevel(), at, state, p, new net.minecraft.world.item.ItemStack(Primordia.NEST.get()));
        return at;
    }

    /** With two Nests you respawn at the newest one, and breaking it sends you back to the other, not an empty spot. */
    @GameTest(template = "floor", batch = "nest")
    public static void respawnFollowsTheNewestNestAndSurvivesABreak(GameTestHelper helper) {
        ServerPlayer p = creature(helper, 0);
        BlockPos first = place(helper, p, new BlockPos(1, 1, 1));
        helper.assertTrue(first.above().equals(p.getRespawnPosition()), "Placing a Nest makes it your respawn");
        BlockPos second = place(helper, p, new BlockPos(5, 1, 5));
        helper.assertTrue(second.above().equals(p.getRespawnPosition()), "The second Nest takes over: " + p.getRespawnPosition());
        helper.getLevel().destroyBlock(second, false);
        helper.assertTrue(first.above().equals(p.getRespawnPosition()), "Breaking it falls back to the first: " + p.getRespawnPosition());
        NestBlockEntity home = Nests.home(p);
        helper.assertTrue(home != null && home.getBlockPos().equals(first), "And the first is home again");
        helper.succeed();
    }

    /** Breaks the Nest at {@code at} by hand and takes what it dropped. */
    private static net.minecraft.world.item.ItemStack pickUp(GameTestHelper helper, ServerPlayer p, BlockPos at) {
        helper.assertTrue(p.gameMode.destroyBlock(at), "Broken");
        var drops = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(at).inflate(3), i -> i.getItem().is(Primordia.NEST_ITEM.get()));
        helper.assertTrue(drops.size() == 1 && drops.get(0).getItem().getCount() == 1, "One Nest drops: " + drops.size());
        var stack = drops.get(0).getItem().copy();
        drops.get(0).discard();
        return stack;
    }

    private static NestBlockEntity putDown(GameTestHelper helper, ServerPlayer p, BlockPos rel, net.minecraft.world.item.ItemStack stack) {
        helper.setBlock(rel, Primordia.NEST.get());
        BlockPos at = helper.absolutePos(rel);
        var state = helper.getLevel().getBlockState(at);
        state.getBlock().setPlacedBy(helper.getLevel(), at, state, p, stack);
        return (NestBlockEntity) helper.getLevel().getBlockEntity(at);
    }

    /** Uses {@code stack} on the floor under {@code rel}, as a right-click does. */
    private static boolean useOnFloor(GameTestHelper helper, ServerPlayer p, BlockPos rel, net.minecraft.world.item.ItemStack stack) {
        BlockPos floor = helper.absolutePos(rel).below();
        helper.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), net.minecraft.core.Direction.UP, floor, false);
        stack.useOn(new net.minecraft.world.item.context.UseOnContext(p, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        return helper.getLevel().getBlockState(helper.absolutePos(rel)).is(Primordia.NEST.get());
    }

    /** A Nest that is moved keeps its level, for its owner alone, within what their evolution and home allow. */
    @GameTest(template = "floor", batch = "nest")
    public static void aMovedNestKeepsItsLevel(GameTestHelper helper) {
        int dna = 0;
        for (int l = 1; l < 5; l++) dna += dev.primordia.core.progress.DnaRewards.nextLevelDna(l);
        ServerPlayer p = creature(helper, dna);
        helper.assertTrue(Evolution.get(p).level() >= 5, "Evolved: " + Evolution.get(p).level());
        var grown = Evolution.get(p);
        NestBlockEntity home = nest(helper, p);
        home.setNestLevel(5);
        NestBlockEntity outpost = putDown(helper, p, new BlockPos(5, 1, 5), new net.minecraft.world.item.ItemStack(Primordia.NEST.get()));
        outpost.setNestLevel(4);

        var stack = pickUp(helper, p, home.getBlockPos());
        var moved = MovedNest.of(stack);
        helper.assertTrue(moved != null && moved.level() == 5 && moved.home() && moved.owner().equals(p.getUUID()), "It carries its level: " + moved);
        helper.assertTrue(Nests.isHome(p, outpost), "The other Nest is home meanwhile");
        ServerPlayer stranger = TestPlayers.mock(helper);
        stranger.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var lent = stack.copy();
        helper.assertTrue(!useOnFloor(helper, stranger, new BlockPos(1, 1, 1), lent) && lent.getCount() == 1, "Nobody else can place it");
        helper.assertTrue(useOnFloor(helper, stranger, new BlockPos(1, 1, 1), new net.minecraft.world.item.ItemStack(Primordia.NEST.get())), "A plain one they can");
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.AIR);

        home = putDown(helper, p, new BlockPos(1, 1, 1), stack);
        helper.assertTrue(home.nestLevel() == 5 && Nests.isHome(p, home) && outpost.nestLevel() == 4, "Level 5 and home again: " + home.nestLevel());

        // An outpost stays below the home, but what it earned isn't lost.
        home.setNestLevel(2);
        stack = pickUp(helper, p, outpost.getBlockPos());
        helper.assertTrue(MovedNest.of(stack).level() == 4 && !MovedNest.of(stack).home(), "The outpost's level");
        outpost = putDown(helper, p, new BlockPos(5, 1, 5), stack);
        helper.assertTrue(outpost.nestLevel() == 1 && outpost.earnedLevel() == 4 && Nests.isHome(p, home), "Held below the home: " + outpost.nestLevel());
        var copy = new NestBlockEntity(outpost.getBlockPos(), outpost.getBlockState());
        copy.loadWithComponents(outpost.saveWithFullMetadata(helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(copy.nestLevel() == 1 && copy.earnedLevel() == 4, "What it earned saves");
        dev.primordia.neoforge.nest.NestUpgrades.makeHome(p, outpost);
        NestBlock.openScreen(p, outpost);
        helper.assertTrue(outpost.nestLevel() == 4, "As the home it rises: " + outpost.nestLevel());

        // Placed by hand with no other Nest near, by an owner who isn't that far evolved.
        stack = pickUp(helper, p, outpost.getBlockPos());
        pickUp(helper, p, home.getBlockPos());
        Evolution.set(p, new dev.primordia.neoforge.data.EvolutionData(0, grown.unlockedParts()));
        BlockPos rel = new BlockPos(5, 1, 1); // clear of their own body
        helper.assertTrue(useOnFloor(helper, p, rel, stack) && stack.isEmpty(), "Placed, and the item is used up");
        NestBlockEntity again = (NestBlockEntity) helper.getBlockEntity(rel);
        helper.assertTrue(again.nestLevel() == 1 && again.earnedLevel() == 4, "Never past its owner's evolution level: " + again.nestLevel());
        Evolution.set(p, grown);
        helper.assertTrue(dev.primordia.neoforge.nest.NestUpgrades.upgrade(p, again).isEmpty() && again.nestLevel() == 4
                && Evolution.get(p).dna() == grown.dna(), "Evolved, it gets its level back for free");

        again.setNestLevel(1);
        again.earn(1);
        helper.assertTrue(MovedNest.of(pickUp(helper, p, again.getBlockPos())) == null, "A level 1 Nest drops a plain one");
        helper.succeed();
    }

    /** Closing the world takes the owner from their Nest, which calls a raid off: it ends and its raiders leave first. */
    @GameTest(template = "floor", batch = "restart_nest_raid", timeoutTicks = 100)
    public static void aNestRaidIsCalledOffWhenTheWorldCloses(GameTestHelper helper) {
        ServerPlayer p = creature(helper, dev.primordia.core.progress.DnaRewards.nextLevelDna(1));
        NestBlockEntity nest = nest(helper, p);
        Raids.Raid r = raid(helper, p, nest);
        Raids.stopping(p.server);
        helper.assertTrue(Raids.raidOn(p.getUUID()) == null && r.outcome == Raids.Outcome.CALLED_OFF, "Called off: " + r.outcome);
        helper.assertTrue(r.raiders.stream().allMatch(CreatureEntity::isRemoved), "Its raiders are gone before the world is saved");
        helper.succeed();
    }

}
