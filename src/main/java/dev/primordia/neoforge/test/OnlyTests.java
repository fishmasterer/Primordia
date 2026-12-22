package dev.primordia.neoforge.test;

import dev.primordia.neoforge.Primordia;
import net.minecraft.gametest.framework.GameTestRegistry;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.regex.Pattern;

/** {@code ./gradlew runGameTestServer -PgameTests=<regex>}: only the in-game tests whose name matches, to re-run failures. */
@EventBusSubscriber(modid = Primordia.MODID)
public final class OnlyTests {
    private OnlyTests() {}

    // The test server copies the list just after its data packs load, so this is the last moment to trim it.
    @SubscribeEvent
    static void pick(AddReloadListenerEvent e) {
        String only = System.getProperty("primordia.gameTests", "");
        if (only.isEmpty()) return;
        Pattern p = Pattern.compile(only, Pattern.CASE_INSENSITIVE);
        GameTestRegistry.getAllTestFunctions().removeIf(t -> !p.matcher(t.testName()).find());
    }
}
