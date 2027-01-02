package dev.primordia.neoforge.client;

import dev.primordia.core.contest.Championship;
import dev.primordia.core.contest.ColosseumRules;
import dev.primordia.core.contest.ContestRules;
import dev.primordia.core.contest.Fighter;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.client.editor.ShapeScreen;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.ColosseumPayload;
import dev.primordia.neoforge.network.WeaponActPayload.Act;
import dev.primordia.neoforge.weapon.Weapons;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code -Pshots=shape}: the Shape view in every step and at three window sizes, a worn weapon in the world from behind and in first person, and the championship. */
final class ShapeShots {
    private ShapeShots() {}

    static boolean done;
    private static final int STEP = 24;
    private static final String IRON = "long_hook.105/ridge_cuff.100/stout_bone.100/thorn_spur.100";

    private static final String TAIL = "scythe_tail.100/ridge_collar.100/slim_tail.100/fin_root.100", SHOOTER = "shard_fan.100/ring_muzzle.100/slim_barrel.100/ribbed_sac.100", JAWS = "fangs.100/ridge_brow.100/stout_jaw.100/disc_hinge.100";

    private record Shot(String name, String to, int tab, String design) {}

    private static final List<Shot> SHOTS = List.of(new Shot("1-blade", "SHAPE", 0, IRON), new Shot("2-knuckle", "SHAPE", 1, ""), new Shot("3-bone", "SHAPE", 2, ""), new Shot("4-spur", "SHAPE", 3, ""),
            new Shot("5-yours", "YOURS", 0, ""), new Shot("6-make", "MAKE", 0, ""), new Shot("7-made", "MADE", 0, ""), new Shot("8-learn", "LEARN", 0, ""), new Shot("9-apart", "APART", 0, ""),
            new Shot("10-try", "TRY", 0, ""), new Shot("11-blunt", "SHAPE", 0, "ram_fist.100/wrapped_cuff.100/forearm.100/disc_spur.100"),
            new Shot("12-tail-tip", "SHAPE", 0, TAIL), new Shot("13-tail-collar", "SHAPE", 1, ""), new Shot("14-tail-try", "TRY", 0, ""), new Shot("15-tail-blunt", "SHAPE", 2, "maul_tail.100/cage_collar.100/great_tail.100/anvil_root.100"),
            new Shot("16-jaw-teeth", "SHAPE", 0, JAWS), new Shot("17-jaw-bone", "SHAPE", 2, "sabres.100/plate_brow.100/long_jaw.100/weight_hinge.100"), new Shot("18-jaw-try", "TRY", 0, JAWS), new Shot("19-jaw-tusks", "SHAPE", 0, "war_tusks.100/crown_brow.100/great_jaw.100/anvil_hinge.100"),
            new Shot("20-shooter-dart", "SHAPE", 0, SHOOTER), new Shot("21-shooter-barrel", "SHAPE", 2, "harpoon.100/crown_muzzle.100/great_barrel.100/great_sac.100"), new Shot("22-shooter-try", "TRY", 0, SHOOTER),
            new Shot("23-editor", "EDITOR", 0, ""), new Shot("24-editor-off", "EDITOR", 1, ""));
    private static final int[][] SIZES = {{1708, 960, 4}, {1920, 1080, 3}, {960, 720, 3}};

    static boolean run(Minecraft mc, int t) {
        var g = DevShots.wearing("mouth_beak", "body_fur", "leg_fast");
        if (t == 20) {
            var server = mc.getSingleplayerServer();
            var me = mc.player.getUUID();
            server.execute(() -> {
                var p = server.getPlayerList().getPlayer(me);
                p.serverLevel().setBlockAndUpdate(p.blockPosition().offset(2, 0, 2), Primordia.NEST.get().defaultBlockState());
                var life = dev.primordia.neoforge.data.Evolution.get(p);
                var past = new java.util.HashSet<>(life.stages().completed());
                past.addAll(List.of(Stage.TIDE_POOL, Stage.CREATURE));
                dev.primordia.neoforge.data.Evolution.set(p, life.withStages(life.stages().withCompleted(past)));
                p.setData(Primordia.FORM, Forms.get(p).withStage(Stage.TRIBE));
                Forms.set(p, Optional.of(dev.primordia.core.genome.GenomeEdits.addPart(dev.primordia.core.genome.GenomeEdits.addPart(g,
                        PartDataLoader.INSTANCE.get("primordia:arm_claw").orElseThrow()), PartDataLoader.INSTANCE.get("primordia:detail_tail_club").orElseThrow())));
                p.getInventory().clearContent();
                p.getInventory().setItem(9, new ItemStack(Items.BONE, 12));
                p.getInventory().setItem(10, new ItemStack(Items.IRON_INGOT, 9));
                p.getInventory().setItem(11, new ItemStack(Items.CHARCOAL, 3));
                Weapons.forTest(server, me, b -> {
                    WeaponBook out = new WeaponBook(java.util.Map.of(Piece.LONG_HOOK, 25.0, Piece.RIDGE_CUFF, 25.0, Piece.STOUT_BONE, 25.0, Piece.THORN_SPUR, 25.0, Piece.RAM_FIST, 25.0,
                            Piece.DISC_SPUR, 25.0, Piece.BARBED_SPIKE, 11.0), 120, List.of(), List.of());
                    String[] all = {JAWS, TAIL, "fang_spike.100/plain_cuff.100/short_bone.100/no_spur.100", "barbed_spike.95/horn_ring.100/slim_bone.104/no_spur.100", IRON};
                    for (int i = 0; i < all.length; i++) out = out.with(new Weapon(new UUID(7, i), Design.parse(all[i]).orElseThrow(), i == 4 ? Quality.FINE : Quality.PLAIN, i == 2 ? p.getGameProfile().getName() : "Redcrag", i != 2, Optional.empty()));
                    return out;
                });
            });
        }
        int n = (t - 60) / STEP, at = (t - 60) % STEP;
        if (t < 60) return false;
        mc.getToasts().clear();
        if (n < SHOTS.size() * SIZES.length) {
            Shot shot = SHOTS.get(n % SHOTS.size());
            int size = n / SHOTS.size();
            if (at == 0 && n % SHOTS.size() == 0) {
                mc.getWindow().setWindowed(SIZES[size][0], SIZES[size][1]);
                mc.options.guiScale().set(SIZES[size][2]);
                mc.resizeDisplay();
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                mc.setScreen(new EditorScreen(mc.player, ClientForms.self().orElseThrow().genome));
            }
            if (at == 1 && mc.screen instanceof EditorScreen e && !shot.to.equals("EDITOR")) e.forTestsShape();
            if (at == 1 && shot.to.equals("EDITOR")) {
                mc.setScreen(null);
                var e = new EditorScreen(mc.player, ClientForms.self().orElseThrow().genome);
                mc.setScreen(e);
                e.forTestsMade(shot.tab == 0 ? new UUID[]{new UUID(7, 1), new UUID(7, 4)} : new UUID[0]);
            }
            if (at == 3 && mc.screen instanceof ShapeScreen s) s.forTests(shot.to, shot.tab, shot.design);
            if (at == STEP - 2) DevShots.shot(mc, "shape-" + SIZES[size][0] + "-" + shot.name);
            return false;
        }
        int k = n - SHOTS.size() * SIZES.length;
        if (k == 0 && at == 0) {
            mc.setScreen(null);
            var server = mc.getSingleplayerServer();
            var me = mc.player.getUUID();
            server.execute(() -> {
                for (int i : new int[]{0, 1}) Weapons.act(server.getPlayerList().getPlayer(me), Act.WEAR, new UUID(7, i), me, "");
            });
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        }
        if (k == 1 && at == 0) DevShots.shot(mc, "shape-world-front");
        if (k == 1 && at == 1) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        if (k == 1 && at == 12) DevShots.shot(mc, "shape-world-back");
        if (k == 1 && at == 13) mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (k == 2 && at == 0) DevShots.shot(mc, "shape-world-first");
        if (k == 2 && at == 2) mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
        if (k == 3 && at == 0) DevShots.shot(mc, "shape-world-inventory");
        int m = k - 4; // a colosseum's screen: before the championship is entered, in its second round, and with none open
        if (m >= 0 && at == 0) {
            int[] size = SIZES[m / 3];
            mc.getWindow().setWindowed(size[0], size[1]);
            mc.options.guiScale().set(size[2]);
            mc.resizeDisplay();
            var lord = new ContestRules.Guest("Redcrag", g.id(), "Kerrak");
            var soldier = new ContestRules.Guest("Mossback", g.id(), "Ooli");
            Championship c = ColosseumRules.open(new java.util.UUID(1, 1), 3, List.of(lord, soldier, lord), List.of("Karrek", "Oolin", "Dessa"), List.of(soldier), java.util.Set.of(), WeaponBook.EMPTY.known(), 11)
                    .with(List.of(new Fighter("Ash", "Home", g.id(), 4))).in(dev.primordia.core.contest.BodyClass.LIGHT);
            List<Integer> in = Championship.everybody();
            for (int r = 0; r < m % 3; r++) { // the player's side goes on each time
                List<Integer> on = new java.util.ArrayList<>();
                for (var match : c.round(r, in)) {
                    int mine = match.side(Championship.YOU);
                    if (mine < 0) on.addAll(c.settle(r, match));
                    else for (int side = 0; side < match.through(); side++) on.addAll(match.sides().get((mine + side) % match.sides().size()));
                }
                in = on.stream().sorted().toList();
            }
            boolean quiet = m % 3 == 2;
            mc.setScreen(new ColosseumScreen(new ColosseumPayload(c.city(), "Redcrag", quiet ? Optional.empty() : Optional.of(c), new ColosseumPayload.Standing(quiet ? 0 : m % 3, in, m % 3 == 1, 0, m % 3 * 200, 640, false, quiet ? 0 : 1),
                    List.of(Championship.FIGHTERS - 1), java.util.Map.of(g.id(), g), quiet ? List.of("Mossback holds a championship, 840 blocks to the north. The prize: Fine Long Hook.") : List.of(), m % 3 != 0 ? ColosseumPayload.Enters.NOBODY : new ColosseumPayload.Enters(List.of(
                    new ColosseumPayload.Choice(java.util.Optional.empty(), "", net.minecraft.network.chat.Component.translatable("primordia.msg.contest.fit.fights", "24.0", "5.0"), 1),
                    new ColosseumPayload.Choice(Optional.of(new java.util.UUID(3, 3)), "Ash", net.minecraft.network.chat.Component.translatable("primordia.msg.contest.fit.fights", "18.0", "6.0"), 0)), Optional.empty(), ""), m % 3 == 0)));
        }
        if (m >= 0 && at == STEP - 2) DevShots.shot(mc, "colosseum-" + SIZES[m / 3][0] + "-" + (m % 3 + 1));
        if (m == 3 * SIZES.length - 1 && at == STEP - 1) {
            return done = true;
        }
        return false;
    }
}
