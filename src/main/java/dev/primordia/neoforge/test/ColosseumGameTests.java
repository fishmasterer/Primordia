package dev.primordia.neoforge.test;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.arena.Scenes;
import dev.primordia.neoforge.civ.field.FieldTrip;
import dev.primordia.neoforge.civ.rival.Colosseums;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.contest.ColosseumFights;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.OwnHands;
import dev.primordia.neoforge.network.HandsPayloads;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.world.damagesource.DamageSource;
import dev.primordia.core.battle.Side;
import dev.primordia.core.companion.MoveRules.Phase;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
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
            var level = p.server.overworld();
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

    /** Whether they stand in the colosseum their fight is brought to. */
    private static boolean there(ServerPlayer p) {
        if (!ColosseumFights.there(p)) {
            java.util.concurrent.locks.LockSupport.parkNanos(5_000_000); // a test server ticks faster than ground is made
            return false;
        }
        p.hasChangedDimension(); // a real client says so, and until then nothing can hurt them
        return true;
    }

    private static boolean home(ServerPlayer p) { return !ArenaLevel.colosseum(p.level()) && FieldTrip.of(p).isEmpty(); }

    private static Set set(ServerPlayer p, RivalCity c, Colosseums.Arena a) {
        int[] by = a.spot().building().host();
        BlockPos at = a.at(by[0], 1, by[1]);
        p.teleportTo(at.getX() + .5, at.getY(), at.getZ() + .5);
        p.setHealth(p.getMaxHealth());
        return new Set(c, a, p);
    }

    /** A blow of a player's that nobody can turn aside, as one from far off. */
    static DamageSource sure(ServerPlayer p) { return new DamageSource(p.damageSources().playerAttack(p).typeHolder(), null, p); }

    private static void strike(ServerPlayer p, CreatureEntity c) {
        c.invulnerableTime = 0;
        c.hurt(sure(p), 10_000);
    }

    @GameTest(template = "floor", batch = "colosseum_win", timeoutTicks = 6000)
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
                if (ColosseumFights.forTestsShown(s.city.id()).size() < 7) return; // the keeper and some of the people
                helper.assertTrue(RivalCityWorld.lookAt(p, ColosseumFights.forTestsShown(s.city.id()).getFirst()).orElseThrow()[1].equals("colosseum_keeper"), "A label says who the keeper is");
                helper.assertTrue(ColosseumFights.forTestsShown(s.city.id()).stream().allMatch(e -> s.arena.spot().outside(e.getBlockX(), e.getBlockZ()) <= 1), "The colosseum keeper and the crowd are there");
                helper.assertTrue(ColosseumFights.fight(p, s.city.id(), 100) && !ColosseumFights.fight(p, s.city.id(), 0), "Entered, once");
                helper.assertTrue(Money.balance(p) == had - 100, "The bet is paid");
                rounds[0] = 1;
                return;
            }
            if (!there(p)) return;
            if (ColosseumFights.waits(p)) {
                if (rounds[0] == 1) helper.assertTrue(ColosseumFights.forTestsCrowd(p).size() >= 12 && ColosseumFights.forTestsCrowd(p).stream().allMatch(e -> e.level() == p.level() && e.isAlive()), "The city's people watch: " + ColosseumFights.forTestsCrowd(p).size());
                helper.assertTrue(ColosseumFights.round(p) == rounds[0], "On to the next round");
                helper.assertTrue(ColosseumFights.fight(p, s.city.id(), 0), "Fought too: health " + p.getHealth() + ", downed " + Forms.isDowned(p) + ", rides " + p.isPassenger() + ", body " + Forms.genome(p).isPresent());
                rounds[0]++;
            }
            p.setHealth(p.getMaxHealth());
            ColosseumFights.forTestsHurry(p);
            List<CreatureEntity> foes = ColosseumFights.foes(p);
            if (!foes.isEmpty()) {
                helper.assertTrue(foes.stream().noneMatch(f -> f.ringSide().ours() || f.ringSide() == dev.primordia.core.contest.RingSide.NONE), "Every foe wears another side's colour");
                List<CreatureEntity> all = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(100), f -> f.ringSide() != dev.primordia.core.contest.RingSide.NONE);
                helper.assertTrue(all.stream().map(f -> f.getName().getString()).distinct().count() == all.size(), "Each has a name of their own");
                helper.assertTrue(all.stream().filter(f -> !foes.contains(f)).allMatch(f -> f.ringSide().ours()), "And the player's side is blue");
                strike(p, foes.getFirst());
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(rounds[0] == Championship.ROUNDS && ColosseumFights.round(p) < 0 && !ColosseumFights.fought(p), "Four rounds: " + rounds[0]);
            done[0] = true;
            Set s = where.get();
            var won = Weapons.book(p.server, p.getUUID()).weapons();
            helper.assertTrue(won.size() == 1 && won.getFirst().design().equals(open[0].prize().design()) && won.getFirst().quality() == open[0].prize().quality(), "The very prize: " + won);
            helper.assertTrue(Money.balance(p) == had - 100 + ColosseumRules.pays(100, 0, 0), "And the bet: " + Money.balance(p));
            helper.assertTrue(ColosseumFights.open(p.server, s.city.id()).isEmpty() && !ColosseumFights.fight(p, s.city.id(), 0), "And it is over");
            if (!home(p)) Scenes.leaves(p);
            BlockPos keeper = s.arena.at(s.arena.spot().building().host()[0], 1, s.arena.spot().building().host()[1]);
            helper.assertTrue(home(p) && p.blockPosition().distManhattan(keeper) <= 1, "They are back by the keeper: " + p.blockPosition() + " " + keeper);
            s.gone();
        });
    }

    @GameTest(template = "floor", batch = "colosseum_lose", timeoutTicks = 6000)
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
            if (!there(p)) return;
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
            foe.hurt(sure(p), 5);
            p.invulnerableTime = 0;
            p.hurt(foe.damageSources().mobAttack(foe), 5);
            helper.assertTrue(foe.getHealth() == was && p.getHealth() == p.getMaxHealth(), "And are out of it");
            Scenes.leaves(p);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(struck[0] && ColosseumFights.round(p) < 0 && home(p), "Leaving ends it, and brings them back");
            helper.assertTrue(ColosseumFights.open(p.server, s.city.id()).isEmpty() && Weapons.book(p.server, p.getUUID()).weapons().isEmpty(), "With one try and no prize");
            s.gone();
        });
    }

    /** The others fight one another too, and whoever is left over at the end is paid for all. */
    @GameTest(template = "floor", batch = "colosseum_practice", timeoutTicks = 6000)
    public static void practiceIsPaidOnceADay(GameTestHelper helper) {
        Set s = set(helper, 37000);
        ServerPlayer p = s.p;
        int had = Money.balance(p);
        helper.assertTrue(ColosseumFights.practise(p, s.city.id()) && !ColosseumFights.practise(p, s.city.id()), "Begun, once");
        int[] beaten = {0};
        boolean[] hit = {false}, done = {false};
        helper.onEachTick(() -> {
            if (done[0] || !there(p)) return;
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
            helper.assertTrue(beaten[0] == 6 && !ColosseumFights.fought(p), "Over");
            if (!done[0]) helper.assertTrue(Money.balance(p) == had + ColosseumRules.pay(6), "Paid for six: " + (Money.balance(p) - had));
            done[0] = true;
            Scenes.leaves(p);
            helper.assertTrue(home(p), "Home");
            s.gone();
        });
    }

    /** They fight by the bout's rules: blows from every side that are wound up first, and guards. The player and the others are struck. */
    @GameTest(template = "floor", batch = "colosseum_sides", timeoutTicks = 3000)
    public static void fightersDrawBackToASideAndGuard(GameTestHelper helper) {
        Set s = set(helper, 41000);
        ServerPlayer p = s.p;
        helper.assertTrue(ColosseumFights.practise(p, s.city.id()), "Begun");
        java.util.Set<Side> from = java.util.EnumSet.noneOf(Side.class);
        boolean[] saw = new boolean[3], done = {false};
        helper.onEachTick(() -> {
            if (done[0] || !there(p)) return;
            ColosseumFights.forTestsHurry(p);
            for (CreatureEntity f : ColosseumFights.foes(p)) {
                if (f.combatPhase() == Phase.TELL && f.combatSide() != null) from.add(f.combatSide());
                saw[0] |= f.combatPhase() == Phase.GUARD;
                saw[1] |= f.getHealth() < f.getMaxHealth();
            }
            saw[2] |= p.getHealth() < p.getMaxHealth();
            p.setHealth(p.getMaxHealth());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(from.size() == 4 && saw[0] && saw[1] && saw[2], "Sides " + from + ", a guard " + saw[0] + ", others struck " + saw[1] + ", the player struck " + saw[2]);
            done[0] = true;
            Scenes.leaves(p);
            helper.assertTrue(home(p), "Home");
            s.gone();
        });
    }

    /** The player draws a blow back to a side, lets it go, and it lands on the one before them. A brace to the right side stops one for nothing, and one to the wrong side stops nothing. */
    @GameTest(template = "floor", batch = "colosseum_hands", timeoutTicks = 4000)
    public static void aPlayerDrawsAndBracesToASide(GameTestHelper helper) {
        Set s = set(helper, 41000);
        ServerPlayer p = s.p;
        helper.assertTrue(ColosseumFights.practise(p, s.city.id()), "Begun");
        boolean[] saw = new boolean[3], done = {false};
        int[] tries = new int[2];
        double[] left = {0};
        CreatureEntity[] at = {null};
        helper.onEachTick(() -> {
            if (done[0] || !there(p)) return;
            ColosseumFights.forTestsHurry(p);
            CreatureEntity near = ColosseumFights.foes(p).stream().min(java.util.Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
            if (near == null) return;
            var way = near.getBoundingBox().getCenter().subtract(p.getEyePosition());
            p.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
            p.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
            CreatureEntity by = ColosseumFights.foes(p).stream().filter(f -> f.combatPhase() == Phase.TELL && f.combatSide() != null && f.combatBlow() == dev.primordia.core.battle.BlowKind.QUICK && f.distanceToSqr(p) < 16).findFirst().orElse(null);
            boolean right = tries[0] % 2 == 0;
            Evade.tick(p, p.level().getGameTime());
            if (saw[0] && by != null && !Evade.isBracing(p)) {
                Side to = right ? by.combatSide().across() : by.combatSide();
                if (!to.meets(by.combatSide()) || right) {
                    OwnHands.handle(p, new HandsPayloads.Does(HandsPayloads.Does.BRACE, to));
                    Evade.hold(p);
                    left[0] = Evade.stamina(p);
                    at[0] = by;
                }
            } else if (Evade.isBracing(p) && at[0] != null && at[0].combatPhase() == Phase.RECOVERY && p.getHealth() == p.getMaxHealth()) { // its blow came to nothing
                saw[1] |= right && Evade.stamina(p) >= left[0] && OwnHands.braced(p) != null;
                Evade.release(p);
                tries[0]++;
            } else if (Evade.isBracing(p) && p.getHealth() < p.getMaxHealth()) {
                saw[2] |= !right;
                Evade.release(p);
                tries[0]++;
            } else if (Evade.isBracing(p) && ++tries[1] % 40 == 0) Evade.release(p);
            else if (!saw[0] && p.distanceToSqr(near) < 9 && p.level().getGameTime() % 20 == 0) {
                OwnHands.handle(p, new HandsPayloads.Does(HandsPayloads.Does.DRAW, Side.values()[(int) (p.level().getGameTime() / 20 % 4)]));
                OwnHands.handle(p, new HandsPayloads.Does(HandsPayloads.Does.LOOSE, (Side) null));
            }
            saw[0] |= near.getLastHurtByMob() == p;
            p.setHealth(p.getMaxHealth());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(saw[0] && saw[1] && saw[2], "Struck one " + saw[0] + ", stopped one for nothing " + saw[1] + ", was hit past the brace " + saw[2]);
            done[0] = true;
            Scenes.leaves(p);
            helper.assertTrue(home(p), "Home");
            s.gone();
        });
    }

    /** Practice is no cure, whoever watches has no part in it, and logging out gives up the fight but not the way back. */
    @GameTest(template = "floor", batch = "colosseum_watch", timeoutTicks = 6000)
    public static void othersWatchFromTheSeats(GameTestHelper helper) {
        Set s = set(helper, 41000);
        ServerPlayer p = s.p, q = TestPlayers.survival(helper), late = TestPlayers.survival(helper);
        for (ServerPlayer o : List.of(q, late)) o.teleportTo(p.getX(), p.getY(), p.getZ());
        BlockPos from = p.blockPosition();
        p.setHealth(3);
        helper.assertTrue(!ColosseumFights.watch(q, s.city.id()), "There is nothing to watch yet");
        helper.assertTrue(ColosseumFights.practise(p, s.city.id()) && p.serverLevel() == p.server.overworld(), "They wait where they are");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(there(p), "Brought there")).thenExecute(() -> {
            helper.assertTrue(ArenaLevel.colosseum(p.level()) && p.getHealth() == p.getMaxHealth() && p.level().getBlockState(p.blockPosition().below()).isSolid(), "On solid ground");
            helper.assertTrue(!p.level().addFreshEntity(net.minecraft.world.entity.EntityType.PIG.create(p.level())), "Nothing else gets in");
            helper.assertTrue(!p.level().setBlock(p.blockPosition().below(), Blocks.GOLD_BLOCK.defaultBlockState(), 3), "The ground can't be changed");
            helper.assertTrue(ColosseumFights.watch(q, s.city.id()), "Another may watch: " + q.blockPosition() + " of " + from + ", alive " + q.isAlive() + ", downed " + Forms.isDowned(q) + ", fights " + Scenes.at(s.city.id()).size());
            helper.assertTrue(!ColosseumFights.watch(q, s.city.id()), "Once");
        }).thenWaitUntil(() -> helper.assertTrue(q.level() == p.level() && Scenes.watches(q) && !Scenes.watches(p), "They come too")).thenExecuteAfter(2, () -> {
            q.hasChangedDimension();
            ColosseumFights.forTestsHurry(p);
        }).thenWaitUntil(() -> {
            ColosseumFights.forTestsHurry(p);
            helper.assertTrue(!ColosseumFights.foes(p).isEmpty(), "It begins");
        }).thenExecuteAfter(4, () -> {
            float was = q.getHealth();
            CreatureEntity foe = ColosseumFights.foes(p).getFirst();
            float foes = foe.getHealth();
            q.hurt(p.damageSources().playerAttack(p), 5);
            q.hurt(q.damageSources().generic(), 5);
            foe.invulnerableTime = 0;
            foe.hurt(q.damageSources().playerAttack(q), 5);
            helper.assertTrue(q.getHealth() == was && foe.getHealth() == foes, "Who watches neither strikes nor is struck");
            q.teleportTo(p.getX(), p.getY(), p.getZ());
        }).thenExecuteAfter(2, () -> {
            helper.assertTrue(q.distanceTo(p) > 10, "and stays in the seats: " + q.distanceTo(p));
            Scenes.leaves(q);
            helper.assertTrue(home(q) && q.blockPosition().equals(from) && ColosseumFights.fought(p), "They may leave, and it goes on");
            helper.assertTrue(ColosseumFights.watch(late, s.city.id()), "Somebody else comes");
        }).thenWaitUntil(() -> helper.assertTrue(Scenes.watches(late), "to a seat")).thenExecute(() -> {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            helper.assertTrue(!ColosseumFights.fought(p) && p.getHealth() == 3 && FieldTrip.of(p).isPresent(), "Logging out ends it, is no cure, and the way back is kept: " + p.getHealth());
        }).thenWaitUntil(() -> helper.assertTrue(home(late) && late.blockPosition().equals(from), "Whoever watched goes home")).thenExecute(() -> {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(p));
            helper.assertTrue(home(p) && p.blockPosition().equals(from), "They log in where they came from: " + p.blockPosition());
            p.teleportTo(Scenes.forTestsLevel().orElseThrow(), .5, 90, .5, 0, 0);
            helper.assertTrue(home(p), "A colosseum is only reached by its keeper");
            s.gone();
        }).thenSucceed();
    }

    /** Whoever would die there without a blow, as by falling out of the world, is out of it and alive at home. The bet is lost once. */
    @GameTest(template = "floor", batch = "colosseum_fall", timeoutTicks = 6000)
    public static void nobodyDiesInAColosseum(GameTestHelper helper) {
        Set s = set(helper, 45000);
        ServerPlayer p = s.p;
        ColosseumFights.openNow(p.server, s.city).orElseThrow();
        Money.earn(p, 100, dev.primordia.core.money.MoneyRules.LOOT);
        int had = Money.balance(p);
        helper.assertTrue(ColosseumFights.fight(p, s.city.id(), 40), "Entered");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(there(p), "Brought there")).thenWaitUntil(() -> {
            ColosseumFights.forTestsHurry(p);
            helper.assertTrue(!ColosseumFights.foes(p).isEmpty(), "Begun");
        }).thenExecuteAfter(4, () -> {
            p.invulnerableTime = 0;
            p.hurt(p.damageSources().fellOutOfWorld(), 10_000);
            helper.assertTrue(p.isAlive(), "Alive");
        }).thenWaitUntil(() -> helper.assertTrue(home(p), "Taken home")).thenExecute(() -> {
            helper.assertTrue(p.isAlive() && !Forms.isDowned(p) && !ColosseumFights.fought(p) && Money.balance(p) == had - 40, "It is lost, with the bet: " + Money.balance(p));
            s.gone();
        }).thenSucceed();
    }

    /** A server that stops decides nothing: they are home for the save, the championship is still open and the bet is theirs again. */
    @GameTest(template = "floor", batch = "colosseum_stop", timeoutTicks = 6000)
    public static void aServerThatStopsCostsNothing(GameTestHelper helper) {
        Set s = set(helper, 49000);
        ServerPlayer p = s.p;
        ColosseumFights.openNow(p.server, s.city).orElseThrow();
        Money.earn(p, 100, dev.primordia.core.money.MoneyRules.LOOT);
        int had = Money.balance(p);
        BlockPos from = p.blockPosition();
        helper.assertTrue(ColosseumFights.fight(p, s.city.id(), 40), "Entered");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(there(p), "Brought there")).thenExecuteAfter(5, () -> {
            Scenes.forTestsStop(p.server);
            helper.assertTrue(home(p) && p.blockPosition().equals(from), "They are home: " + p.blockPosition());
            helper.assertTrue(ColosseumFights.open(p.server, s.city.id()).isPresent() && Money.balance(p) == had - 40, "It is still open, and the bet not decided");
            ColosseumFights.forTestsCrash(p); // what was in memory is gone with the server
            helper.assertTrue(ColosseumFights.fight(p, s.city.id(), 0) && Money.balance(p) == had, "They may enter again, and have it back: " + Money.balance(p));
        }).thenWaitUntil(() -> helper.assertTrue(there(p), "Brought there again")).thenExecute(() -> {
            Scenes.leaves(p);
            helper.assertTrue(home(p) && ColosseumFights.open(p.server, s.city.id()).isEmpty() && Money.balance(p) == had, "Leaving does decide it");
            s.gone();
        }).thenSucceed();
    }

    /** Cities of the sea and of the caves have their own: one is drowned, and nobody who fights there runs out of air. */
    @GameTest(template = "floor", batch = "colosseum_low", timeoutTicks = 12_000)
    public static void citiesBelowFightInTheirOwnLand(GameTestHelper helper) {
        Set s = set(helper, 57000);
        ServerPlayer p = s.p;
        RivalCityData data = RivalCityData.get(p.server);
        var steps = helper.startSequence();
        for (var home : List.of(dev.primordia.core.dwell.Dwelling.WATER, dev.primordia.core.dwell.Dwelling.UNDERGROUND)) {
            boolean sea = home == dev.primordia.core.dwell.Dwelling.WATER;
            steps.thenExecute(() -> {
                RivalCity c = data.get(s.city.id()).orElseThrow();
                data.put(new RivalCity(c.id(), c.name(), c.species(), c.colour(), c.trait(), c.dim(), c.x(), c.y(), c.z(), c.ringLevel(), c.level(), c.citizens(), c.buildings(), c.stock(), c.guardBonus(), c.lastDefeatDay(),
                        c.wants(), c.speciality(), c.wantsDay(), c.lastDay(), c.met(), c.founded(), c.roster(), home, c.castle(), c.ground()));
                helper.assertTrue(ColosseumFights.practise(p, s.city.id()), "Begun");
            }).thenWaitUntil(() -> helper.assertTrue(there(p), "Brought there")).thenExecute(() -> {
                String biome = p.level().getBiome(p.blockPosition()).unwrapKey().orElseThrow().location().getPath();
                helper.assertTrue(biome.equals(sea ? "warm_ocean" : "lush_caves") && p.level().getFluidState(p.blockPosition()).isEmpty() != sea, "In their own land: " + biome);
                ColosseumFights.forTestsHurry(p);
            }).thenWaitUntil(() -> {
                ColosseumFights.forTestsHurry(p);
                helper.assertTrue(!ColosseumFights.foes(p).isEmpty(), "It begins");
            }).thenExecuteAfter(400, () -> {
                helper.assertTrue(p.isAlive() && p.getAirSupply() > p.getMaxAirSupply() / 2 && ColosseumFights.foes(p).stream().allMatch(f -> f.getAirSupply() > f.getMaxAirSupply() / 2), "Nobody runs out of air: " + p.getAirSupply());
                helper.assertTrue(ColosseumFights.forTestsCrowd(p).isEmpty() || ColosseumFights.forTestsCrowd(p).stream().filter(CreatureEntity::isAlive).count() > ColosseumFights.forTestsCrowd(p).size() * .9, "Nor does the crowd");
                Scenes.leaves(p);
                helper.assertTrue(home(p) && p.getAirSupply() == p.getMaxAirSupply(), "Home");
            });
        }
        steps.thenExecute(s::gone).thenSucceed();
    }

    /** What a fighter threw comes with them when they log out. */
    @GameTest(template = "floor", batch = "colosseum_trident", timeoutTicks = 6000)
    public static void aThrownTridentIsNotLost(GameTestHelper helper) {
        Set s = set(helper, 53000);
        ServerPlayer p = s.p;
        helper.assertTrue(ColosseumFights.practise(p, s.city.id()), "Begun");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(there(p), "Brought there")).thenExecute(() -> {
            var t = new net.minecraft.world.entity.projectile.ThrownTrident(p.level(), p, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TRIDENT));
            t.pickup = net.minecraft.world.entity.projectile.AbstractArrow.Pickup.ALLOWED;
            helper.assertTrue(p.level().addFreshEntity(t), "Thrown");
        }).thenExecuteAfter(3, () -> {
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            helper.assertTrue(p.getInventory().countItem(net.minecraft.world.item.Items.TRIDENT) == 1, "It is in their pack before they are saved");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(p));
            helper.assertTrue(home(p) && p.getInventory().countItem(net.minecraft.world.item.Items.TRIDENT) == 1, "Once");
            s.gone();
        }).thenSucceed();
    }

    @GameTest(template = "floor")
    public static void everyColosseumIsMadeOfRealBlocks(GameTestHelper helper) {
        for (var land : dev.primordia.core.arena.ColosseumLand.values()) {
            String wrong = Scenes.forTestsBuild(land, helper.getLevel().registryAccess());
            helper.assertTrue(wrong.isEmpty(), land + ": " + wrong);
        }
        helper.succeed();
    }
}
