package dev.primordia.neoforge.skill;

import dev.primordia.core.skill.Bearing;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * How practised each player looks ({@link Bearing}), for everybody's game to draw. It goes out with the body ({@link Forms#sync}), and once
 * more when a stage is reached. Nothing of it is saved: it follows from the skills.
 */
public final class Bearings {
    private Bearings() {}

    /** What was last sent of each player. */
    private static final ServerScoped<Map<UUID, Integer>> TOLD = ServerScoped.perPlayer(HashMap::new); // memory-only: what clients know of who is here

    /** All stages of a player in one number, of the skills that are open to them and that their body has a part for. */
    public static int of(ServerPlayer p) {
        return Bearing.pack(s -> Learning.open(p, s) && SkillParts.has(s, Forms.fight(p)) ? Optional.of(Bearing.of(Skills.value(p.server, p.getUUID(), s))) : Optional.empty());
    }

    /** Their body has just been sent, with this. */
    public static void told(ServerPlayer p, int bearing) {
        TOLD.get().put(p.getUUID(), bearing);
    }

    /** Sends a player's body again if they look more practised than clients know, or less. Once a second, and by tests, which don't wait for that. */
    public static void tell(ServerPlayer p) {
        if (TOLD.get().getOrDefault(p.getUUID(), 0) != of(p)) Forms.sync(p);
    }
}
