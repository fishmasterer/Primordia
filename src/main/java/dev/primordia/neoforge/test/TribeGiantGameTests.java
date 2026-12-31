package dev.primordia.neoforge.test;

import dev.primordia.core.progress.GiantRules;
import dev.primordia.core.tribe.MusicRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeGiantRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.progress.Giants;
import dev.primordia.neoforge.test.TribeTacticsGameTests.Field;
import dev.primordia.neoforge.tribe.DuskRitual;
import dev.primordia.neoforge.tribe.RivalMusic;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.TribeGiants;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.TribeWorkData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Giants and a tribe (docs/tribe-giants.md), on the same stone field as {@link TribeTacticsGameTests}. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class TribeGiantGameTests {
    private TribeGiantGameTests() {}

    private static CreatureEntity giant(Field f, double x, double z) {
        CreatureEntity g = Giants.spawnAt(f.level(), BlockPos.containing(f.spot(x, z)));
        Vec3 at = f.spot(x, z);
        g.moveTo(at.x, at.y, at.z, 180, 0);
        return g;
    }

    private static Tribe now(Field f) { return TribeSavedData.get(f.level().getServer()).get(f.tribe().id()).orElseThrow(); }

    private static void done(Field f) {
        TribeGiants.reset();
        DuskRitual.reset();
        f.clear();
        f.helper().succeed();
    }

    /** One of the kin strikes last: the chief who fought beside it is paid, the store is full and the next feast is great, once. */
    @GameTest(template = "floor", batch = "tribe_giant_feast")
    public static void aFelledGiantFeedsTheTribe(GameTestHelper helper) {
        Field f = TribeTacticsGameTests.field(helper, 12, 2);
        var server = f.level().getServer();
        dev.primordia.neoforge.entity.NestBlock.hatch(f.chief());
        CreatureEntity g = giant(f, 0, 8);
        g.setNoAi(true);
        int dna = Evolution.get(f.chief()).dna();
        g.hurt(f.level().damageSources().playerAttack(f.chief()), 5);
        g.invulnerableTime = 0;
        g.setHealth(1);
        g.hurt(f.level().damageSources().mobAttack(f.kin().get(0)), 1000);
        helper.assertTrue(g.isDeadOrDying(), "It is down");
        helper.assertTrue(Evolution.get(f.chief()).dna() - dna >= GiantRules.DNA, "Its hunter is paid, whoever struck last: " + (Evolution.get(f.chief()).dna() - dna));
        helper.assertTrue(f.chief().getInventory().countItem(dev.primordia.neoforge.weapon.GiantBones.ITEM.get()) == 1, "with one of its bones");
        int cap = Tribes.foodCap(server, now(f));
        helper.assertTrue(now(f).food() == cap, "The store is full: " + now(f).food() + " of " + cap);
        TribeWorkData work = TribeWorkData.get(server);
        helper.assertTrue(work.greatFeast(f.tribe().id()), "A great feast waits");
        var saved = work.save(new net.minecraft.nbt.CompoundTag(), f.level().registryAccess());
        helper.assertTrue(TribeWorkData.FACTORY.deserializer().apply(saved, f.level().registryAccess()).greatFeast(f.tribe().id()), "and is saved");
        DuskRitual.reset();
        helper.assertTrue(DuskRitual.hold(server, f.level(), now(f), null) && now(f).food() == cap, "It costs the store nothing");
        helper.assertTrue(f.kin().get(1).hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED), "and blesses the tribe as any feast does");
        DuskRitual.reset();
        helper.assertTrue(DuskRitual.hold(server, f.level(), now(f), null) && now(f).food() < cap, "The next one is an ordinary one");
        done(f);
    }

    /** Played to, it follows the chief home, harms nobody of theirs, sends raiders back and sets off in the morning. */
    @GameTest(template = "floor", batch = "tribe_giant_song", timeoutTicks = 900)
    public static void aGiantIsLedHomeAndScaresRaiders(GameTestHelper helper) {
        Field f = TribeTacticsGameTests.field(helper, 38, 3);
        var server = f.level().getServer();
        long was = f.level().getDayTime();
        TribeGiants.reset();
        RivalRaids.reset();
        CreatureEntity g = giant(f, 0, 33);
        Vec3 stand = f.spot(0, 14);
        f.chief().moveTo(stand.x, stand.y, stand.z, 0, 0);
        RivalMusic.played(f.chief(), MusicRules.Instrument.DRUM);
        helper.assertTrue(TribeGiants.tribe(g) == null, "One song isn't enough");
        RivalMusic.played(f.chief(), MusicRules.Instrument.DRUM);
        helper.assertTrue(TribeGiants.tribe(g) == null, "and playing faster doesn't help");
        helper.runAfterDelay(TribeGiantRules.EVERY + 5, () -> {
            RivalMusic.played(f.chief(), MusicRules.Instrument.DRUM);
            helper.assertTrue(f.tribe().id().equals(TribeGiants.tribe(g)), "With three kin playing along the second song charms it");
            float had = f.kin().get(0).getHealth();
            f.kin().get(0).hurt(f.level().damageSources().mobAttack(g), 5);
            helper.assertTrue(f.kin().get(0).getHealth() == had, "It does the kin no harm");
            Vec3 home = f.spot(0, 2);
            f.chief().moveTo(home.x, home.y, home.z, 0, 0);
        });
        RivalRaids.Raid[] raid = {null};
        boolean[] morning = {false};
        helper.succeedWhen(() -> {
            if (!morning[0]) {
                helper.assertTrue(TribeGiants.guestOf(f.level(), now(f)).isPresent(), "It comes home with the chief: " + g.position().subtract(f.spot(0, 0)));
                if (raid[0] == null) {
                    RivalTribe r = TribeTacticsGameTests.rival(f, -200, 6);
                    raid[0] = RivalRaids.start(server, f.tribe(), r, 0);
                }
                helper.assertTrue(RivalRaids.raidOn(f.tribe().id()).isEmpty(), "Raiders turn back");
                helper.assertFalse(raid[0].spawned(), "before anyone comes near");
                f.level().setDayTime(TribeGiantRules.morning(f.level().getDayTime()) + 5);
                morning[0] = true;
            }
            helper.assertTrue(TribeGiants.guestOf(f.level(), now(f)).isEmpty(), "In the morning it sets off");
            helper.assertTrue(TribeGiants.charmed(g), "and is gentle until it is away");
            g.hurt(f.level().damageSources().mobAttack(f.kin().get(0)), 1);
            helper.assertFalse(TribeGiants.charmed(g), "A blow from the tribe makes it wild at once");
            f.level().setDayTime(was);
            TribeGiants.reset();
            DuskRitual.reset();
            f.clear();
        });
    }
}
