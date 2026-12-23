package dev.primordia.neoforge.test;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.core.voyage.GearRules.Kind;
import dev.primordia.core.voyage.GearRules.Slot;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.voyage.CaptainGear;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Captain's gear (Spore parity F2): each slot on the smallest body, with no arms or legs, and on the largest. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class GearGameTests {
    private GearGameTests() {}

    private static final int HIGH = 12;

    private static List<Genome> bodies() {
        Genome g = Presets.ALL.get("starter").apply(UUID.randomUUID());
        return List.of(GenomeEdits.reshape(g, GenomeEdits.MIN_LENGTH, GenomeEdits.MIN_RADIUS).withParts(List.of()), GenomeEdits.reshape(g, GenomeEdits.MAX_LENGTH, GenomeEdits.MAX_RADIUS));
    }

    private static ServerPlayer player(GameTestHelper helper, Genome body) {
        ServerPlayer p = TestPlayers.mock(helper);
        p.setGameMode(GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(new BlockPos(2, HIGH, 2));
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        Forms.set(p, Optional.of(body));
        p.setHealth(p.getMaxHealth());
        return p;
    }

    private static void tick(ServerPlayer p) {
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(p));
    }

    @GameTest(template = "floor", batch = "gear_shield", timeoutTicks = 100)
    public static void gearShieldTakesAHitBesideArmour(GameTestHelper helper) {
        for (Genome body : bodies()) {
            ServerPlayer p = player(helper, body);
            p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            CaptainGear.forTestsWear(p, Kind.SHIELD_BAND, 1);
            helper.assertTrue(CaptainGear.forTestsCharge(p, -1) == 0 && p.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "It starts empty, and the armour stays on");
            for (int i = 0; i < 61; i++) p.tick(); // past the shelter a player has on arriving
            CaptainGear.forTestsCharge(p, 4);
            float before = p.getHealth();
            p.invulnerableTime = 0;
            p.hurt(p.damageSources().cactus(), 3);
            helper.assertTrue(p.getHealth() == before && CaptainGear.forTestsCharge(p, -1) < 4, "The shield took it: " + p.getHealth() + " of " + before);
            p.invulnerableTime = 0;
            p.hurt(p.damageSources().starve(), 1);
            helper.assertTrue(p.getHealth() == before - 1, "Hunger goes past it");
            ServerPlayer other = player(helper, body);
            for (int i = 0; i < 61; i++) other.tick();
            float charge = CaptainGear.forTestsCharge(p, 4);
            before = p.getHealth();
            p.invulnerableTime = 0;
            p.hurt(p.damageSources().playerAttack(other), 3);
            helper.assertTrue(CaptainGear.forTestsCharge(p, -1) == charge, "With creature PvP off it stays out of a duel");
            ItemStack off = CaptainGear.forTestsWear(p, Kind.SHIELD_BAND, 0);
            helper.assertTrue(CaptainGear.piece(off).filter(x -> x.kind() == Kind.SHIELD_BAND && x.tier() == 1).isPresent() && CaptainGear.worn(p).on().isEmpty(), "It comes off as it went on");
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "gear_movement", timeoutTicks = 100)
    public static void gearMovesAnyBody(GameTestHelper helper) {
        for (Genome body : bodies()) {
            ServerPlayer p = player(helper, body);
            p.setOnGround(false);
            helper.assertTrue(!CaptainGear.forTestsJump(p), "No jump with nothing on");
            CaptainGear.forTestsWear(p, Kind.JUMP_PACK, 3);
            p.fallDistance = 20;
            helper.assertTrue(CaptainGear.forTestsJump(p) && p.fallDistance == 12 && CaptainGear.forTestsJump(p) && !CaptainGear.forTestsJump(p), "Two jumps in the air at the third tier, each breaking 8 blocks of the fall");
            p.setOnGround(true);
            tick(p);
            p.setOnGround(false);
            helper.assertTrue(CaptainGear.forTestsJump(p), "And again after landing");
            ItemStack was = CaptainGear.forTestsWear(p, Kind.STRIDERS, 1);
            helper.assertTrue(CaptainGear.piece(was).filter(x -> x.kind() == Kind.JUMP_PACK).isPresent() && !CaptainGear.forTestsJump(p), "One to a slot");
            ServerPlayer other = player(helper, body);
            other.setItemInHand(InteractionHand.MAIN_HAND, was);
            was.use(helper.getLevel(), other, InteractionHand.MAIN_HAND);
            helper.assertTrue(CaptainGear.worn(other).on().isEmpty(), "A third tier fits only who earned it");
            double walk = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            tick(p);
            helper.assertTrue(p.getAttributeValue(Attributes.MOVEMENT_SPEED) == walk, "Walking is as it was");
            p.setSprinting(true);
            double sprint = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            tick(p);
            helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED) / sprint - 1.1) < 1e-6, "Sprinting is a tenth faster");
            CaptainGear.forTestsWear(p, Kind.GLIDER, 1);
            tick(p);
            helper.assertTrue(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED) - sprint) < 1e-9, "And not without the striders");
            p.setKnownMovement(new net.minecraft.world.phys.Vec3(0, -GearRules.sink(1), 0));
            p.fallDistance = 10;
            tick(p);
            helper.assertTrue(p.fallDistance == 0, "Sailing down is no fall");
            p.setKnownMovement(new net.minecraft.world.phys.Vec3(0, -1, 0));
            p.fallDistance = 10;
            tick(p);
            helper.assertTrue(p.fallDistance == 10, "Dropping is");
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "gear_helper", timeoutTicks = 100)
    public static void gearHelpersMendAndCall(GameTestHelper helper) {
        for (Genome body : bodies()) {
            ServerPlayer p = player(helper, body);
            CaptainGear.forTestsWear(p, Kind.MENDER, 1);
            helper.assertTrue(!CaptainGear.forTestsHelp(p), "Nobody is hurt, so it isn't spent");
            p.setHealth(p.getMaxHealth() - 5);
            helper.assertTrue(CaptainGear.forTestsHelp(p) && p.getHealth() == p.getMaxHealth() - 1, "It heals 4");
            helper.assertTrue(!CaptainGear.forTestsHelp(p), "Then it rests");
            ServerPlayer foe = player(helper, body);
            CaptainGear.forTestsRested(p);
            foe.setHealth(foe.getMaxHealth() - 3);
            p.setHealth(p.getMaxHealth() - 5);
            helper.assertTrue(CaptainGear.forTestsHelp(p) && foe.getHealth() == foe.getMaxHealth() - 3, "A stranger isn't healed");
            CaptainGear.forTestsWear(p, Kind.PACK_CALLER, 1);
            helper.assertTrue(!CaptainGear.forTestsHelp(p), "And swapping helpers doesn't wake it");
            CaptainGear.forTestsRested(p);
            helper.assertTrue(!CaptainGear.forTestsHelp(p), "No pack, no call");
            CreatureEntity c = Primordia.CREATURE.get().create(helper.getLevel());
            c.setGenome(Presets.ALL.get("starter").apply(UUID.randomUUID()));
            c.moveTo(p.getX() + 1, p.getY(), p.getZ());
            helper.getLevel().addFreshEntity(c);
            helper.assertTrue(!CaptainGear.forTestsHelp(p), "A wild one doesn't come");
            c.tame(p);
            helper.assertTrue(CaptainGear.forTestsHelp(p) && c.hasEffect(MobEffects.MOVEMENT_SPEED) && c.hasEffect(MobEffects.DAMAGE_RESISTANCE), "One of the pack does");
            c.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "floor", batch = "gear_worn", timeoutTicks = 100)
    public static void gearIsWornFromTheHandAndTheInventory(GameTestHelper helper) {
        ServerPlayer p = player(helper, bodies().getFirst());
        p.setItemInHand(InteractionHand.MAIN_HAND, CaptainGear.of(Kind.GLIDER, 2));
        ItemStack back = p.getMainHandItem().use(helper.getLevel(), p, InteractionHand.MAIN_HAND).getObject();
        helper.assertTrue(back.isEmpty() && CaptainGear.worn(p).tier(Kind.GLIDER) == 2, "Used, it is on");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        int slot = CaptainGear.Act.SLOT + Slot.MOVEMENT.ordinal();
        p.inventoryMenu.setCarried(new ItemStack(Items.DIAMOND));
        CaptainGear.forTestsAct(p, slot);
        helper.assertTrue(p.inventoryMenu.getCarried().is(Items.DIAMOND) && CaptainGear.worn(p).tier(Kind.GLIDER) == 2, "A diamond doesn't fit the slot");
        p.inventoryMenu.setCarried(CaptainGear.of(Kind.MENDER, 1));
        CaptainGear.forTestsAct(p, slot);
        helper.assertTrue(CaptainGear.worn(p).tier(Kind.MENDER) == 0, "Nor a helper");
        p.inventoryMenu.setCarried(ItemStack.EMPTY);
        CaptainGear.forTestsAct(p, slot);
        helper.assertTrue(CaptainGear.piece(p.inventoryMenu.getCarried()).filter(x -> x.kind() == Kind.GLIDER && x.tier() == 2).isPresent() && CaptainGear.worn(p).on().isEmpty(), "Pressed with an empty hand it comes off");
        CaptainGear.forTestsAct(p, slot);
        helper.assertTrue(p.inventoryMenu.getCarried().isEmpty() && CaptainGear.worn(p).tier(Kind.GLIDER) == 2, "And goes back on");
        helper.succeed();
    }

    /** A badge's tiers each give their piece once: on the one that is worn, else as an item. */
    @GameTest(template = "floor", batch = "gear_badges", timeoutTicks = 100, skyAccess = true)
    public static void badgesGiveGear(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer p = y.p;
        try {
            p.getInventory().clearContent();
            CaptainGear.forTestsGive(p);
            helper.assertTrue(gear(p, Kind.JUMP_PACK) == 0, "Nothing before it is earned");
            NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.WAYMARK_TAKEN, "primordia:one"));
            CaptainGear.forTestsGive(p);
            CaptainGear.forTestsGive(p);
            helper.assertTrue(gear(p, Kind.JUMP_PACK) == 1, "The first tier, once");
            p.getInventory().clearContent();
            CaptainGear.forTestsGive(p);
            helper.assertTrue(gear(p, Kind.JUMP_PACK) == 0, "Lost, it isn't given again");
            CaptainGear.forTestsWear(p, Kind.JUMP_PACK, 1);
            for (String s : List.of("two", "three")) NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.WAYMARK_TAKEN, "primordia:" + s));
            CaptainGear.forTestsGive(p);
            helper.assertTrue(CaptainGear.worn(p).tier(Kind.JUMP_PACK) == 2 && gear(p, Kind.JUMP_PACK) == 0, "The one they wear becomes the second");
        } finally {
            y.cleanUp();
        }
        helper.succeed();
    }

    private static long gear(ServerPlayer p, Kind k) {
        return p.getInventory().items.stream().filter(s -> CaptainGear.piece(s).filter(x -> x.kind() == k).isPresent()).count();
    }
}
