package dev.primordia.neoforge.test;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.Colosseums;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.contest.ColosseumFights;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Championships and practice in a city's colosseum (docs/championships.md). */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class ColosseumGameTests {
    private ColosseumGameTests() {}

    private record Set(RivalCity city, Colosseums.Arena arena, ServerPlayer p) {
        void gone() {
            var level = p.serverLevel();
            RivalCityWorld.forget(p.server, city.id());
            ColosseumFights.forTestsShow(p.server);
            for (int x = -1; x <= arena.spot().width(); x++) for (int z = -1; z <= arena.spot().depth(); z++) for (int y = 1; y <= dev.primordia.core.civ.Colosseum.TOP; y++)
                level.setBlock(arena.at(x, y, z), Blocks.AIR.defaultBlockState(), 2);
        }
    }

    /** Somebody by the colosseum keeper of a city that has a colosseum. */
    private static Set set(GameTestHelper helper, int offset) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(UUID.randomUUID())));
        UUID species = dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).all().stream().findFirst().orElseThrow().id();
        RivalCity c = RivalCityGameTests.city(helper, offset, species);
        RivalCityWorld.lay(p.serverLevel(), c);
        c = RivalCityData.get(p.server).get(c.id()).orElseThrow();
        return set(p, c, Colosseums.buildNow(p.serverLevel(), c).orElseThrow());
    }

    private static Set set(ServerPlayer p, RivalCity c, Colosseums.Arena a) {
        int[] by = a.spot().building().host();
        BlockPos at = a.at(by[0], 1, by[1]);
        p.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        p.setHealth(p.getMaxHealth());
        return new Set(c, a, p);
    }

    private static void strike(ServerPlayer p, CreatureEntity c) {
        c.invulnerableTime = 0;
        c.hurt(p.damageSources().playerAttack(p), 10_000);
    }

    @GameTest(template = "floor", batch = "colosseum_win", timeoutTicks = 600)
    public static void fourRoundsWinTheCitysChampionship(GameTestHelper helper) {
        Set s = set(helper, 29000);
        win(helper, s.p, () -> s);
    }

    /** The same in a city on one of the six plans, turned a quarter: its colosseum is inside the walls and built with the rest of it. */
    @GameTest(template = "floor", batch = "colosseum_big_city", timeoutTicks = 12_000)
    public static void aBigCityHoldsItsChampionshipInsideItsWalls(GameTestHelper helper) {
        ServerPlayer p = TestPlayers.survival(helper);
        TestPlayers.ready(p);
        Forms.set(p, Optional.of(Presets.ALL.get("starter").apply(UUID.randomUUID())));
        var level = p.serverLevel();
        RivalCityData data = RivalCityData.get(p.server);
        BlockPos at = helper.absolutePos(new BlockPos(3, 1, 3)).offset(0, 0, 54_000);
        var start = dev.primordia.core.civ.rival.RivalCityRules.start(4);
        UUID id = UUID.randomUUID(), species = dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).all().stream().findFirst().orElseThrow().id();
        data.put(new RivalCity(id, "Ringham", species, 0, dev.primordia.core.civ.rival.RivalTrait.MARTIAL, level.dimension().location().toString(), at.getX(), RivalCity.UNPLACED, at.getZ(), 4, 4,
                start.citizens(), start.buildings(), start.stock(), 0, -1, List.of("minecraft:sand"), "minecraft:wheat", 0, 0, false)
                .on(dev.primordia.core.civ.rival.CityGround.on(dev.primordia.core.civ.CityShape.HARBOUR_FORT, 1)));
        Set[] stands = {null};
        helper.onEachTick(() -> {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || stands[0] != null) return;
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000); // a test server ticks faster than ground is made
            if (!c.placed()) {
                RivalCityWorld.lay(level, c);
                return;
            }
            for (int i = 0; i < 12; i++) dev.primordia.neoforge.civ.rival.BigCityWorld.forTestsStrip(level, c);
            Colosseums.Arena a = Colosseums.of(p.server, id).orElse(null);
            if (a == null) return;
            int[] n = new int[2];
            java.util.Map<BlockPos, String> drawn = new java.util.HashMap<>();
            a.spot().building().build(RivalCityWorld.kit(level, c), (x, y, z, b) -> { if (y > 0) drawn.put(a.at(x, y, z), b); });
            java.util.Map<String, Integer> wrong = new java.util.TreeMap<>();
            drawn.forEach((where, b) -> dev.primordia.neoforge.work.Building.stateOf(b).ifPresent(want -> {
                n[0]++;
                if (level.getBlockState(where).isSolid() == want.isSolid()) return; // which kind of stone lies where is by chance
                n[1]++;
                wrong.merge(b.split("\\[")[0] + " is " + level.getBlockState(where).getBlock().getDescriptionId(), 1, Integer::sum);
            }));
            helper.assertTrue(n[0] > 1000 && n[1] * 50 < n[0], "It stands where the fights take it to: " + n[1] + " of " + n[0] + " blocks are open or filled that shouldn't be, " + wrong);
            stands[0] = set(p, c, a);
        });
        win(helper, p, () -> stands[0]);
    }

    private static void win(GameTestHelper helper, ServerPlayer p, java.util.function.Supplier<Set> where) { // where: null until the city stands
        Championship[] open = {null};
        Money.earn(p, 200, "test");
        int had = Money.balance(p);
        int[] rounds = {0};
        boolean[] done = {false};
        helper.onEachTick(() -> {
            Set s = where.get();
            if (done[0] || s == null) return;
            if (open[0] == null) {
                open[0] = ColosseumFights.openNow(p.server, s.city).orElseThrow();
                helper.assertTrue(ColosseumFights.forTestsReadsBack(p.server), "Saved whole");
            }
            ColosseumFights.forTestsShow(p.server);
            if (rounds[0] == 0) {
                if (ColosseumFights.forTestsShown(s.city.id()).size() < 7) return;
                helper.assertTrue(ColosseumFights.forTestsShown(s.city.id()).stream().allMatch(e -> s.arena.spot().outside(e.getBlockX(), e.getBlockZ()) <= 1), "The colosseum keeper and the crowd are there");
                helper.assertTrue(ColosseumFights.fight(p, s.city.id(), 100) && !ColosseumFights.fight(p, s.city.id(), 0), "Entered, once");
                helper.assertTrue(Money.balance(p) == had - 100, "The bet is paid");
                rounds[0] = 1;
                return;
            }
            if (ColosseumFights.waits(p)) {
                helper.assertTrue(ColosseumFights.round(p) == rounds[0], "On to the next round");
                helper.assertTrue(ColosseumFights.fight(p, s.city.id(), 0), "Fought too");
                rounds[0]++;
            }
            ColosseumFights.forTestsHurry(p);
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            if (!foes.isEmpty()) strike(p, foes.getFirst());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(rounds[0] == Championship.ROUNDS && ColosseumFights.round(p) < 0, "Four rounds: " + rounds[0]);
            done[0] = true;
            Set s = where.get();
            var won = Weapons.book(p.server, p.getUUID()).weapons();
            helper.assertTrue(won.size() == 1 && won.getFirst().design().equals(open[0].prize().design()) && won.getFirst().quality() == open[0].prize().quality(), "The very prize: " + won);
            helper.assertTrue(Money.balance(p) == had - 100 + ColosseumRules.pays(100, 0, 0), "And the bet: " + Money.balance(p));
            helper.assertTrue(ColosseumFights.open(p.server, s.city.id()).isEmpty() && !ColosseumFights.fight(p, s.city.id(), 0), "And it is over");
            helper.assertTrue(p.serverLevel().getEntitiesOfClass(CreatureEntity.class, new net.minecraft.world.phys.AABB(s.arena.at(0, -2, 0)).expandTowards(72, 24, 72), dev.primordia.neoforge.contest.Championships::isFighter).isEmpty(), "Nobody is left in the ring");
            s.gone();
        });
    }

    @GameTest(template = "floor", batch = "colosseum_lose", timeoutTicks = 400)
    public static void whoeverYieldsLivesAndMayStillBeCarriedOn(GameTestHelper helper) {
        Set s = set(helper, 33000);
        ServerPlayer p = s.p;
        ColosseumFights.openNow(p.server, s.city).orElseThrow();
        Money.earn(p, 100, dev.primordia.core.money.MoneyRules.LOOT);
        int had = Money.balance(p);
        ColosseumFights.fight(p, s.city.id(), 40);
        ColosseumFights.forTestsCrash(p);
        helper.assertTrue(Money.balance(p) == had - 40, "The bet is put");
        ColosseumFights.fight(p, s.city.id(), 0);
        helper.assertTrue(Money.balance(p) == had, "The game stopped before it was decided, so the bet is theirs again: " + Money.balance(p) + " of " + had);
        boolean[] struck = {false};
        helper.onEachTick(() -> {
            ColosseumFights.forTestsHurry(p);
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            if (struck[0] || foes.isEmpty()) return;
            struck[0] = true;
            CreatureEntity foe = foes.getFirst();
            p.invulnerableTime = 0;
            p.hurt(foe.damageSources().mobAttack(foe), 1000);
            helper.assertTrue(p.isAlive() && !Forms.isDowned(p) && p.getHealth() == p.getMaxHealth(), "They yield and come to no harm: " + p.getHealth());
            float was = foe.getHealth();
            foe.invulnerableTime = 0;
            foe.hurt(p.damageSources().playerAttack(p), 5);
            p.invulnerableTime = 0;
            p.hurt(foe.damageSources().mobAttack(foe), 5);
            helper.assertTrue(foe.getHealth() == was && p.getHealth() == p.getMaxHealth(), "And are out of it");
            p.teleportTo(p.getX(), p.getY(), p.getZ() + 200);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(struck[0] && ColosseumFights.round(p) < 0, "Leaving ends it");
            helper.assertTrue(ColosseumFights.open(p.server, s.city.id()).isEmpty() && Weapons.book(p.server, p.getUUID()).weapons().isEmpty(), "With one try and no prize");
            s.gone();
        });
    }

    /** The others fight one another too, and whoever is left over at the end is paid for all. */
    @GameTest(template = "floor", batch = "colosseum_practice", timeoutTicks = 1200)
    public static void practiceIsPaidOnceADay(GameTestHelper helper) {
        Set s = set(helper, 37000);
        ServerPlayer p = s.p;
        int had = Money.balance(p);
        helper.assertTrue(ColosseumFights.practise(p, s.city.id()) && !ColosseumFights.practise(p, s.city.id()), "Begun, once");
        int[] beaten = {0};
        boolean[] hit = {false}, done = {false};
        helper.onEachTick(() -> {
            if (done[0]) return;
            ColosseumFights.forTestsHurry(p);
            p.setHealth(p.getMaxHealth());
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            if (foes.stream().anyMatch(f -> f.getHealth() < f.getMaxHealth())) hit[0] = true;
            if (hit[0] && beaten[0] < 6 && !foes.isEmpty() && helper.getTick() % 3 == 0) {
                strike(p, foes.getFirst());
                beaten[0]++;
            } else if (beaten[0] == 6 && !foes.isEmpty()) {
                p.invulnerableTime = 0;
                p.hurt(foes.getFirst().damageSources().mobAttack(foes.getFirst()), 1000);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(beaten[0] == 6 && ColosseumFights.round(p) < 0, "Over");
            done[0] = true;
            helper.assertTrue(Money.balance(p) == had + ColosseumRules.pay(6), "Paid for six: " + (Money.balance(p) - had));
            p.setHealth(3);
            helper.assertTrue(ColosseumFights.practise(p, s.city.id()) && p.getHealth() == p.getMaxHealth(), "They may go on");
            ColosseumFights.forTestsLeave(p);
            helper.assertTrue(p.getHealth() == 3, "Practice is no cure: " + p.getHealth());
            ColosseumFights.practise(p, s.city.id());
            p.teleportTo(p.getX(), p.getY(), p.getZ() + 200);
            s.gone();
        });
    }
}
