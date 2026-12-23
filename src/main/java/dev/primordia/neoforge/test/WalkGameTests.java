package dev.primordia.neoforge.test;

import dev.primordia.core.voyage.ship.CrewRights;
import dev.primordia.core.voyage.ship.FlightCheck;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.ShipLayout.Placed;
import dev.primordia.core.voyage.ship.Snap;
import dev.primordia.core.voyage.ship.WalkRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.Voyage;
import dev.primordia.neoforge.voyage.Walks;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Walk mode (Shipyard step 6c): building a ship in first person round its pad, on a plan the server holds. */
@GameTestHolder(Primordia.MODID)
@PrefixGameTestTemplate(false)
public final class WalkGameTests {
    private WalkGameTests() {}

    /** A free place for a plate on a plan, nearest the pad, and the player moved within easy reach of it. */
    private static Placed near(ShipyardGameTests.Yard y, ShipLayout plan, ServerPlayer p) {
        Placed at = Snap.points(plan, "plate", 0, false).stream()
                .min(Comparator.comparingDouble(c -> Walks.cell(y.ship, c.x(), c.y(), c.z()).distanceToSqr(y.pad.getCenter()))).orElseThrow();
        Vec3 c = Walks.cell(y.ship, at.x(), at.y(), at.z());
        p.teleportTo(c.x + 2, c.y, c.z + 2);
        return at;
    }

    private static List<ItemStack> pockets(ServerPlayer p) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) out.add(p.getInventory().getItem(i).copy());
        return out;
    }

    private static boolean same(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!ItemStack.matches(a.get(i), b.get(i))) return false;
        return true;
    }

    /**
     * In and out of Walk mode with the inventory as it was, also on logging out; placing within reach and not past it;
     * nothing locked; taking off; the plan kept over a restart; out of range ends it; Build hands the plan to the dry dock.
     */
    @GameTest(template = "floor", batch = "walk_one", timeoutTicks = 100, skyAccess = true)
    public static void walkModeBuildsAPlanAndGivesEverythingBack(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        try {
            var p = y.p;
            p.getInventory().setItem(0, new ItemStack(Items.DIRT, 5));
            p.getInventory().setItem(8, new ItemStack(Items.IRON_PICKAXE));
            p.getInventory().selected = 3;
            List<ItemStack> was = pockets(p);
            ShipLayout built = y.ship.design();

            boolean in = Walks.enter(p, y.pad, p.getUUID(), "");
            helper.assertTrue(in && Walks.walking(p) && p.getAbilities().mayfly, "In Walk mode, hovering: " + in + " " + Walks.walking(p) + " " + p.getAbilities().mayfly + " " + p.gameMode.getGameModeForPlayer());
            helper.assertTrue(!Walks.enter(p, y.pad, p.getUUID(), ""), "Not twice");
            helper.assertTrue(Walks.forTestsPlan(p.server, p.getUUID()).isEmpty(), "No plan until something changes");

            Placed at = near(y, built, p);
            Vec3 c = Walks.cell(y.ship, at.x(), at.y(), at.z());
            p.teleportTo(c.x + 14, c.y, c.z);
            helper.assertTrue(!Walks.forTestsPlace(p, "plate", at.x(), at.y(), at.z(), 0, false, false), "Out of reach");
            at = near(y, built, p);
            Set<String> found = Voyage.found(p);
            Optional<String> locked = Modules.ids().stream().filter(id -> {
                ModuleVariant v = Modules.get(id).orElseThrow();
                return !v.kind().single && !FlightCheck.available(v, found);
            }).findFirst();
            final Placed spot = at;
            locked.ifPresent(id -> helper.assertTrue(!Walks.forTestsPlace(p, id, spot.x(), spot.y(), spot.z(), 0, false, false), "Not what isn't found: " + id));
            helper.assertTrue(Walks.forTestsPlace(p, "plate", at.x(), at.y(), at.z(), 0, false, false), "A plate where it joins");
            ShipLayout plan = Walks.forTestsPlan(p.server, p.getUUID()).orElseThrow();
            helper.assertTrue(WalkRules.changes(built, plan).added().size() == 1 && y.ship.design().equals(built), "On the plan, not on the ship");
            helper.assertTrue(Walks.forTestsTake(p, at.x(), at.y(), at.z(), false) && Walks.forTestsPlan(p.server, p.getUUID()).isEmpty(), "Taken off again, nothing planned");
            helper.assertTrue(Walks.forTestsPlace(p, "plate", at.x(), at.y(), at.z(), 0, false, false), "On again");

            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(p));
            helper.assertTrue(!Walks.walking(p) && !p.getAbilities().mayfly && !p.getPersistentData().getBoolean("primordia.walking"), "Logging out ends it");
            helper.assertTrue(same(pockets(p), was) && p.getInventory().selected == 3, "The inventory as it was");
            helper.assertTrue(Walks.forTestsPlan(p.server, p.getUUID()).isPresent(), "The plan is kept");
            helper.assertTrue(Walks.forTestsReloadedPlan(p.server, p.getUUID()).equals(Walks.forTestsPlan(p.server, p.getUUID())), "And over a restart");

            // Dying ends it too, and keeps the plan.
            helper.assertTrue(Walks.enter(p, y.pad, p.getUUID(), ""), "In again");
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(p, p.damageSources().generic()));
            helper.assertTrue(!Walks.walking(p) && !p.getAbilities().mayfly && Walks.forTestsPlan(p.server, p.getUUID()).isPresent(), "Dying ends it, the plan kept");
            p.setHealth(p.getMaxHealth());

            // Back on it: the same plan. Too far from the pad ends it, with a slow fall.
            helper.assertTrue(Walks.enter(p, y.pad, p.getUUID(), ""), "Back in");
            p.teleportTo(y.pad.getX() + 0.5 + WalkRules.RANGE + 6, y.pad.getY() + 8, y.pad.getZ() + 0.5);
            Walks.forTestsTick(p.server);
            helper.assertTrue(!Walks.walking(p) && !p.getAbilities().mayfly && p.hasEffect(MobEffects.SLOW_FALLING), "Out of range: out of Walk mode, floating down");

            // Leaving with the plan dropped throws it away.
            p.removeAllEffects();
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5);
            helper.assertTrue(Walks.enter(p, y.pad, p.getUUID(), ""), "In again");
            Walks.leave(p, false, "");
            helper.assertTrue(Walks.forTestsPlan(p.server, p.getUUID()).isEmpty(), "Dropped");

            // Flight a builder had already is not Walk mode's to take back.
            p.getAbilities().mayfly = true;
            helper.assertTrue(Walks.enter(p, y.pad, p.getUUID(), ""), "In, able to fly already");
            Walks.leave(p, false, "");
            helper.assertTrue(p.getAbilities().mayfly, "Their own flight is left alone");
            p.getAbilities().mayfly = false;

            // The Overview's layout to start from; Build hands it to the dry dock, paid for, and ends Walk mode.
            ShipLayout start = built.place(Snap.points(built, "plate", 0, false).get(0));
            helper.assertTrue(Walks.enter(p, y.pad, p.getUUID(), start.encode()) && Walks.forTestsPlan(p.server, p.getUUID()).orElseThrow().equals(start), "Starts on the Overview's plan");
            y.pay(start);
            helper.assertTrue(Walks.forTestsBuild(p), "Build");
            helper.assertTrue(!Walks.walking(p) && Walks.forTestsPlan(p.server, p.getUUID()).isEmpty(), "Out of Walk mode, the plan done with");
            helper.assertTrue(y.ship.design().equals(start) || Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().design().equals(start)
                    || Voyage.forTestsJob(p.server, p.getUUID()), "The dry dock has it");
        } finally {
            Walks.leave(y.p, false, "");
            y.cleanUp();
        }
        helper.succeed();
    }

    /** Two who may rebuild a ship work on one plan; one who may not can't start; the plan goes only when the last drops it. */
    @GameTest(template = "floor", batch = "walk_two", timeoutTicks = 100, skyAccess = true)
    public static void twoBuildersShareOnePlan(GameTestHelper helper) {
        ShipyardGameTests.Yard y = new ShipyardGameTests.Yard(helper);
        ServerPlayer friend = TestPlayers.mock(helper), other = TestPlayers.mock(helper);
        try {
            var p = y.p;
            for (ServerPlayer f : List.of(friend, other)) f.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 3.5);
            Hangars.setCrew(p, CrewRights.MINE.withRebuild(CrewRights.Access.NAMED).with(friend.getUUID(), "Friend"));
            helper.assertTrue(!Walks.enter(other, y.pad, p.getUUID(), ""), "Not without the right");
            p.setLastHurtByMob(friend);
            helper.assertTrue(!Walks.enter(p, y.pad, p.getUUID(), ""), "Not while something is after you");
            p.setLastHurtByMob(null);
            helper.assertTrue(Walks.enter(friend, y.pad, p.getUUID(), "") && Walks.enter(p, y.pad, p.getUUID(), ""), "Both on the ship");
            ShipLayout built = y.ship.design();
            Placed a = near(y, built, p);
            helper.assertTrue(Walks.forTestsPlace(p, "plate", a.x(), a.y(), a.z(), 0, false, false), "The owner places one");
            ShipLayout plan = Walks.forTestsPlan(p.server, p.getUUID()).orElseThrow();
            Placed b = near(y, plan, friend);
            helper.assertTrue(Walks.forTestsPlace(friend, "plate", b.x(), b.y(), b.z(), 0, false, false), "The friend places one beside it");
            plan = Walks.forTestsPlan(p.server, p.getUUID()).orElseThrow();
            helper.assertTrue(plan.at(a.x(), a.y(), a.z()).isPresent() && plan.at(b.x(), b.y(), b.z()).isPresent(), "One plan with both");
            helper.assertTrue(Voyage.Data.get(p.server).ship(friend.getUUID()).isEmpty(), "The friend has no ship of their own from it");

            // The Overview's whole layout becomes the plan only if it was made from the plan as it is now.
            p.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 2.5);
            int rev = Walks.forTestsRev(p.getUUID());
            ShipLayout mine = plan.remove(plan.at(a.x(), a.y(), a.z()).orElseThrow());
            helper.assertTrue(Walks.forTestsSet(p, y.pad, p.getUUID(), mine.encode(), rev) && Walks.forTestsPlan(p.server, p.getUUID()).orElseThrow().equals(mine)
                    && Walks.forTestsRev(p.getUUID()) == rev + 1, "The Overview's layout, made from this plan, is the plan now");
            helper.assertTrue(!Walks.forTestsSet(p, y.pad, p.getUUID(), plan.encode(), rev) && Walks.forTestsPlan(p.server, p.getUUID()).orElseThrow().equals(mine),
                    "One made from an older plan is left out");
            helper.assertTrue(Walks.forTestsSet(p, y.pad, p.getUUID(), mine.encode(), rev + 1) && Walks.forTestsRev(p.getUUID()) == rev + 2, "Taken, the number goes up, also with nothing changed");
            helper.assertTrue(!Walks.forTestsSet(other, y.pad, p.getUUID(), plan.encode(), rev + 2) && Walks.forTestsPlan(p.server, p.getUUID()).orElseThrow().equals(mine),
                    "Nor one from someone without the right");
            helper.assertTrue(!Voyage.refit(p, y.pad, plan.encode()) && !Voyage.forTestsJob(p.server, p.getUUID()), "Build from an Overview behind the plan is held back while others build");
            Walks.leave(friend, false, "");
            helper.assertTrue(Walks.forTestsPlan(p.server, p.getUUID()).isPresent(), "Dropping it leaves it for the one still on it");
            Hangars.setCrew(p, CrewRights.MINE);
            friend.teleportTo(y.pad.getX() + 0.5, y.pad.getY() + 1, y.pad.getZ() + 3.5);
            helper.assertTrue(!Walks.enter(friend, y.pad, p.getUUID(), ""), "The right taken back");
            Walks.leave(p, false, "");
            helper.assertTrue(Walks.forTestsPlan(p.server, p.getUUID()).isEmpty(), "The last one out drops it");
        } finally {
            for (ServerPlayer f : List.of(y.p, friend, other)) Walks.leave(f, false, "");
            y.cleanUp();
        }
        helper.succeed();
    }
}
