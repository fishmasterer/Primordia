package dev.primordia.neoforge.client;

import dev.primordia.core.civ.war.FieldSpoils;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.weapon.CarvingRules.Prize;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Quality;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.field.Fields;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.AfterBattlePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code -Pshots=won}: a won field with made-up troops, captives and spoils, its two screens at three sizes of the window, and the field after it. */
final class WonShots {
    private WonShots() {}

    private record Size(int wide, int high, String name) {}

    private static final Size[] SIZES = {new Size(1708, 960, ""), new Size(1280, 960, "-small"), new Size(640, 480, "-least")};
    private static final int EACH = 130, LANDS = 160;
    private static volatile List<Genome> bodies;
    private static int there;

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null || mc.level == null) return;
        UUID who = mc.player.getUUID();
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        if (tick == 20) {
            mc.options.renderDistance().set(12);
            mc.options.guiScale().set(0);
            mc.getWindow().setWindowed(SIZES[0].wide, SIZES[0].high);
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(who);
                ServerLevel l = server.overworld();
                bodies = List.of(people(l, Biomes.DESERT, 11), people(l, Biomes.SAVANNA, 23), people(l, Biomes.SWAMP, 5));
                Forms.set(p, Optional.of(GenomeEdits.addPart(DevShots.wearing("mouth_beak", "body_fur", "leg_fast"), PartDataLoader.INSTANCE.get("primordia:arm_claw").orElseThrow())));
                l.setDayTime(6000);
                Fields.visit(p, FieldLand.MEADOW);
            });
        }
        if (tick > 3000) mc.stop();
        if (!FieldLevel.is(mc.level.dimension()) || ++there < LANDS) return;
        int n = (there - LANDS) / EACH, into = (there - LANDS) % EACH;
        if (n >= SIZES.length) {
            if (into == 5) mc.options.hideGui = false;
            if (into == 30) DevShots.shot(mc, "won-9-after");
            if (into == 45) mc.stop();
            return;
        }
        Size s = SIZES[n];
        switch (into) {
            case 0 -> mc.getWindow().setWindowed(s.wide, s.high);
            case 10 -> WonField.open(field());
            case 40 -> DevShots.shot(mc, "won-1-victory" + s.name);
            case 45 -> TakeScreen.forShots(true);
            case 55 -> DevShots.shot(mc, "won-2-glide" + s.name);
            case 80 -> DevShots.shot(mc, "won-3-captives" + s.name);
            case 85 -> TakeScreen.forShots(false);
            case 100 -> org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), s.wide * 0.86, s.high * (s.high < 900 ? 0.37 : 0.185)); // on the first weapon
            case 120 -> DevShots.shot(mc, "won-4-spoils" + s.name);
            case 125 -> WonField.done();
            default -> {}
        }
    }

    private static Genome people(ServerLevel l, ResourceKey<Biome> b, long seed) {
        return RivalCities.people(l, l.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(b), seed);
    }

    private static Squad squad(String troop, int n, Genome body) {
        Troop t = Troop.byId(troop).orElseThrow();
        return new Squad(UUID.randomUUID(), Squad.Rank.at(t.tier()), Optional.of(t), n, List.of(), body.id(), new Claimant(Claimant.CITY, new UUID(0, 1)), 0, 0);
    }

    private static AfterBattlePayload field() {
        Genome us = bodies.get(0), foe = bodies.get(1), other = bodies.get(2);
        Troop levy = Troop.byId("sand_levy").orElseThrow(), better = levy.next().getFirst(), best = better.next().getFirst();
        String[] codes = {"lance_spine.100/cross_spurs.100/long_bone.100/hook_spur.100", "long_hook.105/ridge_cuff.100/stout_bone.100/thorn_spur.100", "ram_fist.100/wrapped_cuff.100/forearm.100/disc_spur.100", "hooked_rake.100/plain_cuff.100/forearm.100/stub_spur.100"};
        Quality[] good = {Quality.FINE, Quality.PLAIN, Quality.PLAIN, Quality.INFERIOR};
        List<Prize> weapons = java.util.stream.IntStream.range(0, codes.length).mapToObj(i -> new Prize(Design.parse(codes[i]).orElseThrow(), good[i])).toList();
        return new AfterBattlePayload("Saltmere", List.of(new AfterBattlePayload.Line(squad(best.id(), 4, us), 0, 1, 0), new AfterBattlePayload.Line(squad(better.id(), 8, us), 0, 0, 2), new AfterBattlePayload.Line(squad("sand_levy", 16, us), 3, 2, 0)),
                new AfterBattlePayload.Numbers(38, 240, 10, 2, 12, 22, 27, 12, 0xC4622D, 0x6E7F56, 0),
                List.of(squad("grass_levy", 6, foe), squad("grass_reaver", 5, other)), List.of(5, 5), new FieldSpoils(weapons, "minecraft:cobblestone", 19, 76), bodies);
    }
}
