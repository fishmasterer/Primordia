package dev.primordia.core;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.death.Fate;
import dev.primordia.core.death.LastScene;
import dev.primordia.core.hud.Hearts;
import dev.primordia.core.moment.Opening;

import javax.imageio.ImageIO;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** The hearts over the hotbar, and the last scene. Run with {@code ./gradlew lastSceneTests}. */
public final class LastSceneTests {
    private static int passed, failed;

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAILED: " + what);
        }
    }

    public static void main(String[] args) throws Exception {
        hearts();
        dies();
        System.out.println("Hearts and the last scene: " + passed + " checks passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void hearts() throws Exception {
        String atlas = Files.readString(Path.of("src/main/resources/assets/minecraft/atlases/gui.json"));
        for (String i : Hearts.ICONS) check("the game makes our " + i, atlas.contains("\"minecraft:gui/sprites/" + i + "\""));
        check("and nothing that is never drawn", atlas.split("gui/sprites/", -1).length - 1 == Hearts.ICONS.size());
        var from = ImageIO.read(new File("src/main/resources/assets/primordia/textures/gui/hearts/minecraft.png"));
        var to = ImageIO.read(new File("src/main/resources/assets/primordia/textures/gui/hearts/primordia.png"));
        check("each colour has one to turn into, or the game will not load them", from.getWidth() == to.getWidth() && from.getHeight() == to.getHeight());
        for (String i : Hearts.ICONS) check("an icon is its own in our colours: " + i, Hearts.ours(i, true).equals("gui/sprites/" + i + Hearts.OURS));
        for (String i : new String[]{"hud/heart/poisoned_full", "hud/heart/withered_half", "hud/heart/frozen_full", "hud/heart/absorbing_full", "hud/food_full", "hud/air"})
            check("Minecraft keeps what says something by its colour: " + i, Hearts.ours(i, false).equals(i) && !Hearts.lost(i));
        for (String ail : new String[]{"", "poisoned_", "withered_", "frozen_"}) for (String hard : new String[]{"", "hardcore_"}) for (String much : new String[]{"full", "half"}) {
            String i = "hud/heart/" + ail + hard + much + "_blinking";
            check("a lost heart is bone, whatever ailed it: " + i, Hearts.lost(i) && Hearts.half(i) == much.equals("half") && Hearts.ours(i, false).equals("gui/sprites/hud/heart/" + hard + much + "_blinking" + Hearts.OURS));
        }
        check("sockets flash only with Minecraft's bar", Hearts.ours("hud/heart/container_blinking", false).equals(Hearts.ours("hud/heart/container", false)) && !Hearts.lost("hud/heart/container_blinking"));
        check("in a last scene they go out one by one", Hearts.left(10, 0) == 10 && Hearts.left(10, 1.8) == 5 && Hearts.left(10, 3) == 0);
    }

    private static void dies() throws Exception {
        check("whoever did it comes first", Fate.of("mob", true) == Fate.SLAIN && Fate.of("fall", true) == Fate.SLAIN && Fate.of("explosion", true) == Fate.BLAST);
        check("the land kills in its own ways", Fate.of("fall", false) == Fate.FALL && Fate.of("lava", false) == Fate.LAVA && Fate.of("starve", false) == Fate.STARVED && Fate.of("some_mod", false) == Fate.OTHER && Fate.of(null, false) == Fate.OTHER);
        String lang = Files.readString(Path.of("src/main/resources/assets/primordia/lang/en_us.json"));
        for (Fate f : Fate.values()) check(f + " has words", lang.contains("\"primordia.ui.last." + f.id + "\""));
        for (String kind : new String[]{"task", "goal", "challenge"}) {
            check("a " + kind + " has words", lang.contains("\"primordia.ui.hud.entry." + kind + "\""));
            check("a " + kind + " has its frame", Files.exists(Path.of("src/main/resources/assets/primordia/textures/gui/sprites/tidepool/fine/entry_" + kind + ".png")));
        }
        for (LastScene s : List.of(LastScene.FULL, LastScene.SHORT, LastScene.STILL)) {
            check("nobody waits for the buttons", s.buttons() <= 1);
            check("the hide is whole, then gone", s.left(0) == 0 && s.left(s.gone()) == 1 && s.goes() < s.gone());
            check("the words are all there in the end", s.line(6, 2) == 1 && s.rises(6) == 1);
        }
        check("who has just died sees it short", LastScene.of(Opening.Length.FULL, 20) == LastScene.SHORT && LastScene.of(Opening.Length.FULL, 1e6) == LastScene.FULL);
        check("who wants no staged moments keeps their view", LastScene.of(Opening.Length.OFF, 1e6).moves() == 0);
        for (double t : new double[]{0, 3, 20}) {
            Vec3 o = LastScene.orbit(t, 1, 5);
            check("the view stays as far off, and above", Math.abs(o.length() - 5) < 1e-9 && o.y() > 1);
            double[] look = LastScene.look(o, Vec3.ZERO);
            check("it looks down on the body", look[1] > 0 && look[1] < 60);
        }
        check("the long way round is never taken", Math.abs(LastScene.turn(170, -170, 1) - 190) < 1e-9);
        check("the shell breaks and is gone", LastScene.shell(0) == 0 && LastScene.shell(1.2) == 2 && LastScene.shown(LastScene.HATCHED) < 1e-9);
        check("every state has a name of its own", Arrays.stream(Fate.values()).map(f -> f.id).distinct().count() == Fate.values().length);
    }
}
