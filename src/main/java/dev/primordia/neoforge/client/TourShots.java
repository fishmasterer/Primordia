package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.neoforge.client.death.DeathView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.tutorial.TutorialSteps;
import org.slf4j.Logger;

import java.util.List;

/**
 * {@code -Pshots=tour}: a release's one run of the real game, as a list of scenes that anyone may add to. Each is played by itself on flat
 * land at scale 4, by a hatched player with the survival rules, who is healed and brought back to the middle before the next. To add one, write a
 * {@code static boolean run(Minecraft mc, int t)} that is given the ticks since its start and is true once it is done, and name it in
 * {@link #SCENES}; take pictures with {@link DevShots#shot}. {@code SHOT_ONLY=bar,death}: only those. Development only.
 */
final class TourShots {
    private TourShots() {}

    static final boolean ON = "tour".equals(System.getProperty("primordia.shots"));
    private static final Logger LOG = LogUtils.getLogger();

    interface Run { boolean tick(Minecraft mc, int t); }

    /** @param most the ticks after which it is given up, so that one that sticks costs only itself */
    record Scene(String name, int most, Run run) {}

    private static final List<Scene> SCENES = java.util.stream.Stream.of(
            new Scene("bar", 700, TourShots::bar),
            new Scene("entries", 300, TourShots::entries),
            new Scene("death", 700, TourShots::death)
    ).filter(s -> System.getenv("SHOT_ONLY") == null || List.of(System.getenv("SHOT_ONLY").split(",")).contains(s.name)).toList();

    /** Ticks between two scenes, to put everything back. */
    private static final int REST = 30;
    private static int at, from = 60;

    /** One client tick in the world. True once all of them are taken. */
    static boolean run(Minecraft mc, int tick) {
        if (tick == 20) {
            mc.getTutorial().setStep(TutorialSteps.NONE);
            mc.getWindow().setWindowed(1708, 960);
            say(mc, "primordia hatch", "gamemode survival", "gamerule doImmediateRespawn false", "gamerule keepInventory false", "time set 3000");
        }
        if (tick < from - REST) return false;
        if (mc.options.guiScale().get() != 4) {
            mc.options.guiScale().set(4);
            mc.resizeDisplay();
        }
        if (at >= SCENES.size()) return true;
        int t = tick - from;
        if (t == -REST) {
            mc.setScreen(null);
            say(mc, "effect clear @s", "clear @s", "effect give @s minecraft:instant_health 1 20", "effect give @s minecraft:saturation 1 20", "tp @s 0.5 -60 0.5 180 12");
        }
        if (t < 0) return false;
        Scene s = SCENES.get(at);
        if (t == 0) LOG.info("Shots: tour, {}", s.name);
        if (!s.run.tick(mc, t) && t < s.most) return false;
        if (t >= s.most) LOG.warn("Shots: tour, {} did not end", s.name);
        at++;
        from = tick + 1 + REST;
        return at >= SCENES.size();
    }

    static void say(Minecraft mc, String... commands) { for (String c : commands) mc.player.connection.sendCommand(c); }

    /** The body over the hotbar: whole, armoured, torn, ill, hungry, in the water and with food in hand. */
    private static boolean bar(Minecraft mc, int t) {
        switch (t) {
            case 30 -> DevShots.shot(mc, "bar-1-whole");
            case 31 -> say(mc, "item replace entity @s armor.chest with minecraft:iron_chestplate", "item replace entity @s armor.head with minecraft:golden_helmet", "item replace entity @s armor.legs with minecraft:diamond_leggings", "damage @s 7");
            case 34 -> DevShots.shot(mc, "bar-2-blow");
            case 70 -> DevShots.shot(mc, "bar-3-armour");
            case 71 -> say(mc, "effect give @s minecraft:poison 20 0", "effect give @s minecraft:hunger 20 200");
            case 110 -> DevShots.shot(mc, "bar-4-poison");
            case 111 -> say(mc, "effect clear @s", "effect give @s minecraft:absorption 60 1", "effect give @s minecraft:regeneration 20 1", "give @s minecraft:cooked_beef 4");
            case 150 -> DevShots.shot(mc, "bar-5-mends-with-food-in-hand");
            case 151 -> say(mc, "effect clear @s", "damage @s 12 minecraft:out_of_world");
            case 190 -> DevShots.shot(mc, "bar-6-low");
            case 191 -> say(mc, "effect give @s minecraft:instant_health 1 20", "fill -2 -60 -2 2 -56 2 minecraft:water");
            case 290 -> DevShots.shot(mc, "bar-7-under-water");
            case 291 -> say(mc, "fill -2 -60 -2 2 -56 2 minecraft:air");
            default -> {}
        }
        return t > 300;
    }

    /** One advancement of each kind, as they are written and when they stand. */
    private static boolean entries(Minecraft mc, int t) {
        String[] won = {"story/smelt_iron", "story/shiny_gear", "adventure/kill_all_mobs"};
        int n = t / 80;
        if (n >= won.length) return true;
        if (t % 80 == 5) say(mc, "advancement grant @s only minecraft:" + won[n]);
        if (t % 80 == 20) DevShots.shot(mc, "entries-" + (n + 1) + "-written");
        if (t % 80 == 60) DevShots.shot(mc, "entries-" + (n + 1) + "-stands");
        return false;
    }

    private static int gone = -1;

    /** Killed by another creature with things in its pack; its view, its bones and the shell it comes out of. */
    private static boolean death(Minecraft mc, int t) {
        if (t == 2) say(mc, "give @s minecraft:bread 14", "summon minecraft:zombie 2.5 -60 0.5 {NoAI:1b}", "fill 6 -60 -8 8 -58 -6 minecraft:oak_leaves");
        if (t == 30) say(mc, "damage @s 1000 minecraft:mob_attack by @e[type=minecraft:zombie,limit=1]");
        if (t > 30 && gone < 0) {
            if (DeathView.on()) gone = t;
            else if (t > 200) return true;
            return false;
        }
        int d = t - gone;
        if (d == 12 || d == 32 || d == 52 || d == 60 || d == 110) DevShots.shot(mc, "death-" + (d < 20 ? 1 : d < 40 ? 2 : d < 56 ? 3 : d < 70 ? 4 : 5));
        if (d == 115) press(mc);
        if (d > 115 && !DeathView.on()) {
            if (back == 0) back = t;
            int b = t - back;
            if (b % 5 == 2 && b < 45) DevShots.shot(mc, "death-6-shell-" + b / 5);
            if (b == 60) say(mc, "kill @e[type=minecraft:zombie]");
            return b > 70;
        }
        return false;
    }

    private static int back;

    /** Presses the button to hatch again with the key for it. */
    private static void press(Minecraft mc) {
        if (mc.screen != null) mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
    }
}
