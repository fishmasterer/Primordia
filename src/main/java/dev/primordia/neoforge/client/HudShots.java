package dev.primordia.neoforge.client;

import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.client.ui.Toasts;
import dev.primordia.neoforge.network.NotifyToastPayload;
import dev.primordia.neoforge.network.HudStatePayload;
import dev.primordia.neoforge.network.HudStatePayload.Goal;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;

import java.util.List;

/**
 * {@code -Pshots=hud}: the Creature stage's displays, on flat land: the label over a wild creature with and without Shift, the social stance,
 * a small creature close by, a Nest, and the pop-ups, at the usual size, scale 3, half a splitscreen and the smallest window. Development only.
 */
final class HudShots {
    private HudShots() {}

    private static int wanted = 2;
    private static volatile int far = -1;

    /** One client tick in the world. True once all of them are taken. */
    static boolean run(Minecraft mc, int tick) {
        if (tick == 20) mc.getSingleplayerServer().execute(() -> {
            ServerLevel level = mc.getSingleplayerServer().overworld();
            var biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            far = stand(level, RivalCities.people(level, biomes.getHolderOrThrow(Biomes.SAVANNA), 7), 0, -4, 1);
            stand(level, RivalCities.people(level, biomes.getHolderOrThrow(Biomes.SWAMP), 33), 12, -3, 0.4f);
            level.setBlockAndUpdate(new BlockPos(24, -60, -4), Primordia.NEST.get().defaultBlockState());
        });
        if (tick >= 60) ClientState.hud = new HudStatePayload(far < 0 ? List.of() : List.of(new HudStatePayload.Member(far, "Rusk", 14, 20, 0, false, 0, true, 60, -1, true, 0)), 5, -1, 0, 0,
                List.of(new Goal("Find a fossil in the badlands", 1, 3)), List.of(), new Goal("Befriend or hunt species of this land", 2, 5));
        if (mc.options.guiScale().get() != wanted) { // a scale the window has no room for yet is turned down, so it is asked for until it takes
            mc.options.guiScale().set(wanted);
            mc.resizeDisplay();
        }
        switch (tick) {
            case 22 -> {
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                for (String c : new String[]{"primordia hatch", "primordia dna add 140", "gamemode survival", "tp @s 0.5 -60 0.5 180 4"}) mc.player.connection.sendCommand(c);
            }
            case 25 -> size(mc, 1920, 1080, 4);
            case 90 -> {
                mc.getToasts().clear();
                Hud.prompt("greet", net.minecraft.network.chat.Component.empty().append(net.minecraft.network.chat.Component.keybind("key.primordia.stance")).append(": greet it"));
            }
            case 105 -> DevShots.shot(mc, "hud-1-wild");
            case 106 -> PadKeys.shown = true;
            case 115 -> {
                DevShots.shot(mc, "hud-2-shift");
                PadKeys.shown = false;
                ClientState.socialStance = true;
            }
            case 125 -> {
                DevShots.shot(mc, "hud-3-social");
                size(mc, 1280, 960, 3);
            }
            case 145 -> {
                DevShots.shot(mc, "hud-4-scale-3");
                size(mc, 960, 1080, 3);
            }
            case 165 -> {
                DevShots.shot(mc, "hud-5-split");
                size(mc, 1280, 960, 4);
            }
            case 185 -> {
                DevShots.shot(mc, "hud-6-smallest");
                ClientState.socialStance = false;
                size(mc, 1920, 1080, 4);
                mc.player.connection.sendCommand("tp @s 12.5 -60 0.5 facing 12.5 -59.8 -2.5");
            }
            case 215 -> {
                DevShots.shot(mc, "hud-7-small-and-close");
                mc.player.connection.sendCommand("tp @s 24.5 -60 -1 facing 24.5 -59.8 -3.5");
            }
            case 250 -> {
                DevShots.shot(mc, "hud-8-nest");
                mc.player.connection.sendCommand("tp @s 0.5 -60 0.5 180 4");
                say("parts_found", "Part found", "Tail club, in your editor", NotifyToastPayload.Scene.NONE, "detail_tail_club", false);
                say("pack", "Your pack", "Bram has grown up.", new NotifyToastPayload.Scene(List.of(body()), "", 0), "", false);
                say("town", "Your town", "A new house stands by the square.", NotifyToastPayload.Scene.NONE, "", false);
                say("voyage", "Voyage", "Your ship is ready to leave.", NotifyToastPayload.Scene.NONE, "", false);
            }
            case 256 -> DevShots.shot(mc, "hud-9-pop-ups-arrive");
            case 285 -> {
                DevShots.shot(mc, "hud-10-pop-ups");
                Toasts.clear();
                say("alert.raid", "The Ashra are coming", "To raid your Totem", new NotifyToastPayload.Scene(List.of(body(), body(), body()), "", 40), "", true);
                say("evolution_level", "Level 4", "New: room for one more in your pack.", NotifyToastPayload.Scene.NONE, "", false);
            }
            case 330 -> {
                DevShots.shot(mc, "hud-11-danger-and-level");
                Toasts.clear();
                say("alert", "Danger", "Something huge stirs in the lair...", NotifyToastPayload.Scene.NONE, "", true);
                size(mc, 1280, 960, 4);
            }
            case 370 -> {
                DevShots.shot(mc, "hud-12-danger-smallest");
                Toasts.clear();
                size(mc, 1920, 1080, 4);
            }
            default -> {}
        }
        return tick > 385;
    }

    private static Genome body() {
        return ClientForms.self().map(s -> s.genome).orElseThrow();
    }

    private static void say(String group, String title, String detail, NotifyToastPayload.Scene scene, String part, boolean alert) {
        var icon = alert && scene.seconds() > 0 ? new net.minecraft.world.item.ItemStack(Primordia.TOTEM_ITEM.get()) : net.minecraft.world.item.ItemStack.EMPTY;
        if (!part.isEmpty()) scene = new NotifyToastPayload.Scene(List.of(), "primordia:" + part, 0);
        Toasts.handle(new NotifyToastPayload(group, net.minecraft.network.chat.Component.literal(title), net.minecraft.network.chat.Component.literal(detail), icon, alert, scene));
    }

    private static int stand(ServerLevel level, Genome body, int x, int z, float growth) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.moveTo(x + 0.5, -60, z + 0.5, 60, 0);
        c.setGenome(body);
        c.setAge(-(int) ((1 - growth) * dev.primordia.core.breeding.BreedingRules.GROWTH_TICKS));
        c.setNoAi(true);
        level.addFreshEntity(c);
        return c.getId();
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        wanted = scale;
    }
}
