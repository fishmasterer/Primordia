package dev.primordia.neoforge.progress;

import dev.primordia.core.field.FieldLand;
import dev.primordia.core.progress.BodyGrowth;
import dev.primordia.core.progress.CivFirsts;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * Pays a player the DNA for Civilization's firsts ({@link CivFirsts}), each once in their life. Only one who has come to
 * Civilization: a friend of an earlier stage who is along would grow up on what others win.
 */
public final class CivFirstEvents {
    private CivFirstEvents() {}

    /** A city joined their town. One they had won before this paid is no first. */
    static void city(ServerPlayer p, UUID city, String name) {
        if (!Evolution.get(p).growth().contains(BodyGrowth.cityKey(city))) first(p, CivFirsts.city(city), name + " joined your town");
    }

    /** An army of theirs has beaten a lord's. */
    public static void lord(ServerPlayer p) {
        first(p, CivFirsts.LORD, "your first lord beaten");
    }

    /** They led the side that won a battle on such land. */
    public static void battle(ServerPlayer p, FieldLand land) {
        first(p, CivFirsts.land(land), "first battle won: " + land.id());
    }

    private static void first(ServerPlayer p, String key, String reason) {
        if (!Forms.isEvolved(p) || Stage.order(Stages.holdings(p).furthest()) < Stage.order(Stage.CIVILIZATION)) return;
        EvolutionData d = Evolution.get(p);
        int dna = CivFirsts.pays(d.growth(), key);
        if (dna == 0) return;
        Evolution.set(p, d.grow(key));
        Progression.giveDna(p, dna, reason);
    }
}
