package dev.primordia.neoforge.test;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.Roster;
import dev.primordia.core.part.PartSlot;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.ownership.OwnershipData;
import dev.primordia.neoforge.species.SpeciesRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;
import java.util.UUID;

/** In-game checks for shared ownership and the data-driven content pipeline (0.12.0). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class OwnershipGameTests {
    private OwnershipGameTests() {}

    private static CreatureEntity creature(GameTestHelper helper, UUID genomeOwner) {
        CreatureEntity c = helper.spawn(Primordia.CREATURE.get(), new BlockPos(2, 1, 2));
        c.setGenome(Presets.ALL.get("starter").apply(genomeOwner));
        c.setNoAi(true);
        return c;
    }

    /** A species led by {@code players}, registered straight in the world's species registry. */
    private static UUID species(GameTestHelper helper, UUID... players) {
        UUID id = UUID.randomUUID();
        var body = Presets.ALL.get("starter").apply(players[0]);
        var reg = SpeciesRegistry.get(helper.getLevel().getServer());
        reg.player(players[0], id, body, body, "Testers", dev.primordia.core.stage.Stage.CREATURE);
        for (int i = 1; i < players.length; i++) {
            UUID p = players[i];
            reg.update(id, s -> s.withOwner(p));
        }
        return id;
    }

    @GameTest(template = "floor", batch = "ownership")
    public static void contentPipelineLoadsEveryKind(GameTestHelper helper) {
        var dirs = ContentPipeline.INSTANCE.directories();
        helper.assertTrue(dirs.indexOf("slots") < dirs.indexOf("abilities") && dirs.indexOf("abilities") < dirs.indexOf("parts"),
                "Slots load before abilities, abilities before parts: " + dirs);
        helper.assertTrue(ContentPipeline.INSTANCE.report("parts").map(r -> r.live() == PartDataLoader.INSTANCE.all().size()).orElse(false),
                "The parts report matches the live parts");
        helper.assertTrue(ContentPipeline.INSTANCE.reports().values().stream().allMatch(r -> r.ok()),
                "Shipped content has no problems: " + ContentPipeline.INSTANCE.reports());
        helper.assertTrue(ActiveAbility.slot(0).map(a -> a.id.equals(ActiveAbility.LUNGE.id)).orElse(false)
                && Abilities.REGISTRY.contains(Abilities.BITE), "Built-in abilities are live");
        helper.assertTrue(PartDataLoader.INSTANCE.all().values().stream().allMatch(d -> PartSlot.byId(d.slot().id()).isPresent()),
                "Every part's slot resolves");
        var sync = ContentPipeline.INSTANCE.syncPayload();
        helper.assertTrue(sync.content().get("parts").size() == PartDataLoader.INSTANCE.all().keySet().stream()
                        .filter(id -> dev.primordia.core.part.PartTiers.tierOf(id) == 1).count(),
                "Clients get every part file");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "ownership")
    public static void speciesMembersAnswerEveryOwner(GameTestHelper helper) {
        ServerPlayer founder = TestPlayers.mock(helper);
        ServerPlayer sharer = TestPlayers.mock(helper);
        ServerPlayer stranger = TestPlayers.mock(helper);
        UUID sp = species(helper, founder.getUUID(), sharer.getUUID());

        CreatureEntity c = creature(helper, founder.getUUID());
        c.tame(founder);
        helper.assertFalse(c.isOwnedBy(sharer), "Before sharing, only the founder leads it");
        Ownership.assign(c, Owner.species(sp));
        helper.assertTrue(c.isOwnedBy(founder) && c.isOwnedBy(sharer), "Every species owner leads a species member");
        helper.assertFalse(c.isOwnedBy(stranger), "A stranger doesn't");
        helper.assertTrue(c.isAlliedTo(sharer), "A species member is friendly to the species' players");
        helper.assertTrue(c.canBeRevivedBy(sharer), "Any species owner can revive it");
        helper.assertTrue(CreatureEntity.packSize(founder) == 0, "Species members don't fill the founder's personal pack");

        CreatureEntity wildMate = creature(helper, founder.getUUID());
        Ownership.assign(wildMate, Owner.species(sp));
        helper.assertTrue(c.isFriendlyWith(wildMate) && c.isAlliedTo(wildMate), "Members of one species are on one side");
        helper.assertFalse(c.removeWhenFarAway(1000), "Owned creatures never despawn");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "ownership")
    public static void settlementMembersBelongToTheSpecies(GameTestHelper helper) {
        ServerPlayer founder = TestPlayers.mock(helper);
        UUID sp = species(helper, founder.getUUID());
        var town = new dev.primordia.core.ownership.Settlement(UUID.randomUUID(), "Test Hollow " + UUID.randomUUID(), sp,
                Optional.of(founder.getUUID()), "minecraft:overworld", 0, 64, 0);
        OwnershipData.get(helper.getLevel().getServer()).putSettlement(town);

        CreatureEntity villager = creature(helper, founder.getUUID());
        Ownership.assign(villager, Owner.settlement(town.id()));
        CreatureEntity roamer = creature(helper, founder.getUUID());
        Ownership.assign(roamer, Owner.species(sp));
        helper.assertTrue(villager.isOwnedBy(founder), "The species' players lead its settlement's members");
        helper.assertTrue(villager.isFriendlyWith(roamer), "Settlement members and species members are allies");
        var roster = OwnershipData.get(helper.getLevel().getServer()).roster();
        helper.assertTrue(roster.count(Owner.settlement(town.id())) == 1, "The roster counts the settlement's member");
        helper.assertTrue(roster.ofSpecies(sp, Ownership.world(helper.getLevel().getServer())).size() == 2,
                "Species members include settlement members");
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "ownership")
    public static void ownerSurvivesSaveAndRosterTracksRemoval(GameTestHelper helper) {
        ServerPlayer founder = TestPlayers.mock(helper);
        UUID sp = species(helper, founder.getUUID());
        CreatureEntity c = creature(helper, founder.getUUID());
        Ownership.assign(c, Owner.species(sp));

        // The owner is part of the creature's own save, so it is back after a chunk reload.
        CompoundTag saved = new CompoundTag();
        c.saveWithoutId(saved);
        CreatureEntity copy = helper.spawn(Primordia.CREATURE.get(), new BlockPos(3, 1, 3));
        copy.load(saved);
        helper.assertTrue(copy.groupOwner().equals(Optional.of(Owner.species(sp))), "The species owner is saved with the creature");

        // The world-level roster survives a save too.
        var server = helper.getLevel().getServer();
        var data = OwnershipData.get(server);
        helper.assertTrue(data.roster().get(c.getUUID()).map(e -> e.state() == Roster.State.LOADED).orElse(false),
                "Assigned creatures are on the roster");
        CompoundTag disk = data.save(new CompoundTag(), server.registryAccess());
        helper.assertTrue(disk.getInt("DataVersion") >= 1, "Ownership data is versioned");

        UUID id = c.getUUID();
        c.remove(Entity.RemovalReason.KILLED);
        helper.runAfterDelay(1, () -> {
            helper.assertFalse(OwnershipData.get(server).roster().get(id).isPresent(), "A dead member leaves the roster");
            helper.succeed();
        });
    }

    /** A tribe's creature (group owner, no player Owner) stays tame through a save, with its bond and pouch. */
    @GameTest(template = "floor", batch = "ownership")
    public static void groupCreaturesStayTameThroughASave(GameTestHelper helper) {
        var level = helper.getLevel();
        var c = helper.spawn(Primordia.CREATURE.get(), new net.minecraft.core.BlockPos(2, 1, 2));
        c.setNoAi(true);
        dev.primordia.neoforge.ownership.Ownership.assign(c, dev.primordia.core.ownership.Owner.settlement(new java.util.UUID(7, 7)));
        c.pouch.addItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLOW_BERRIES, 3));
        helper.assertTrue(c.isTame() && c.getOwnerUUID() == null, "Set-up: tame with no player owner");
        var tag = new net.minecraft.nbt.CompoundTag();
        c.saveWithoutId(tag);
        var back = Primordia.CREATURE.get().create(level);
        back.load(tag);
        helper.assertTrue(back.isTame(), "A tribe's creature comes back tame");
        helper.assertTrue(back.pouch.countItem(net.minecraft.world.item.Items.GLOW_BERRIES) == 3, "Its pouch is kept");
        var again = new net.minecraft.nbt.CompoundTag();
        back.saveWithoutId(again);
        helper.assertTrue(dev.primordia.neoforge.entity.CreatureRecord.read(again, level.registryAccess()).bond().isPresent(),
                "It saves its bond again");
        c.discard();
        helper.succeed();
    }

    private static Roster.Entry<CompoundTag> entry(UUID entity, Owner owner, Roster.State state, CompoundTag data) {
        return new Roster.Entry<>(entity, owner, "One", "minecraft:overworld", 0, 0, 0, state, 0, data);
    }

    /**
     * The shared world, 31 Dec 2026: the roster grew by a rival camp's seven every run. A camp's folk are made anew whenever a player comes
     * near, and the copies saved with their chunk are turned away as it loads, so they never left and their entries stayed.
     */
    @GameTest(template = "floor", batch = "ownership_camp")
    public static void aCampsSavedFolkLeaveTheRoster(GameTestHelper helper) {
        EarlyPeopleGameTests.clean(helper, () -> {
            var server = helper.getLevel().getServer();
            var data = OwnershipData.get(server);
            ServerPlayer p = TestPlayers.mock(helper);
            var r = EarlyPeopleGameTests.free(helper, new BlockPos(3, 1, 3), 4);
            Owner camp = Owner.settlement(r.id());
            dev.primordia.neoforge.tribe.RivalCamps.forTestsShow(server, r);
            var folk = EarlyPeopleGameTests.folk(helper, r.id());
            helper.assertTrue(folk.size() > 1 && data.roster().count(camp) == folk.size(), "Its folk are on the roster while they are out: " + folk.size() + ", " + data.roster().count(camp));

            // The server stops: each is kept as it was saved. The next run makes the camp's folk anew.
            java.util.List<CompoundTag> saved = new java.util.ArrayList<>();
            for (CreatureEntity c : folk) {
                CompoundTag t = new CompoundTag();
                helper.assertTrue(c.save(t), "Saved with its chunk");
                saved.add(t);
            }
            dev.primordia.neoforge.tribe.RivalCamps.forTestsHide(server, r.id());
            for (int i = 0; i < folk.size(); i++) data.putMember(entry(folk.get(i).getUUID(), camp, Roster.State.UNLOADED, saved.get(i)));
            dev.primordia.neoforge.tribe.RivalCamps.forTestsShow(server, r);
            int out = EarlyPeopleGameTests.folk(helper, r.id()).size();
            helper.assertTrue(data.roster().count(camp) == out + saved.size(), "Until their chunk loads, the old ones are still held");

            // Their chunk loads: the saved copies are turned away, and their entries go with them.
            for (CompoundTag t : saved) {
                Entity copy = net.minecraft.world.entity.EntityType.loadEntityRecursive(t, helper.getLevel(), e -> e);
                helper.assertTrue(copy != null && !helper.getLevel().addFreshEntity(copy), "A saved copy is turned away");
            }
            helper.assertTrue(data.roster().count(camp) == out && EarlyPeopleGameTests.folk(helper, r.id()).size() == out, "Only those who are out are on the roster: " + data.roster().count(camp) + " of " + out);

            // A player's own is never taken off this way, whoever turns it away: its entry is how it is brought back.
            CreatureEntity own = Primordia.CREATURE.get().create(helper.getLevel());
            own.setGenome(Presets.ALL.get("starter").apply(p.getUUID()));
            own.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 1, 2.5)));
            own.getPersistentData().putUUID(dev.primordia.neoforge.tribe.RivalCamps.TAG_RIVAL, r.id());
            CompoundTag ownSaved = new CompoundTag();
            own.save(ownSaved);
            data.putMember(entry(own.getUUID(), Owner.player(p.getUUID()), Roster.State.UNLOADED, ownSaved));
            helper.assertTrue(!helper.getLevel().addFreshEntity(own) && data.roster().get(own.getUUID()).filter(e -> e.data() != null).isPresent(), "A player's companion keeps its entry");

            // What earlier runs left: entries of the camp for creatures that are nowhere. The start of a run takes those, and nothing else.
            UUID tribe = UUID.randomUUID(), kin = UUID.randomUUID(), stored = UUID.randomUUID(), packed = UUID.randomUUID();
            dev.primordia.neoforge.tribe.RivalCamps.forTestsHide(server, r.id());
            data.roster().byOwner(camp).forEach(e -> data.removeMember(e.entity()));
            for (int i = 0; i < 78; i++) data.putMember(entry(UUID.randomUUID(), camp, i % 2 == 0 ? Roster.State.UNLOADED : Roster.State.LOADED, i % 2 == 0 ? saved.get(0) : null));
            data.putMember(entry(kin, Owner.settlement(tribe), Roster.State.UNLOADED, saved.get(0)));
            data.putMember(entry(stored, Owner.player(p.getUUID()), Roster.State.UNLOADED, ownSaved));
            data.putMember(entry(packed, Owner.species(UUID.randomUUID()), Roster.State.LOADED, null));
            int before = data.roster().size();
            try {
                helper.assertTrue(Ownership.sweep(server) == 78 && data.roster().count(camp) == 0 && data.roster().size() == before - 78, "The camp's stale entries go: " + data.roster().count(camp));
                helper.assertTrue(data.roster().get(kin).isPresent() && data.roster().get(stored).isPresent() && data.roster().get(packed).isPresent() && data.roster().get(own.getUUID()).isPresent(),
                        "A tribe's member, a stored companion and a species' creature stay");
                helper.assertTrue(Ownership.sweep(server) == 0, "and a second start finds nothing");
            } finally {
                for (UUID id : java.util.List.of(kin, stored, packed, own.getUUID())) data.removeMember(id);
                data.roster().byOwner(camp).forEach(e -> data.removeMember(e.entity()));
            }
        });
    }
}
