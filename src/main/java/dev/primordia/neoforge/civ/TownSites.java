package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.SiteSurvey;
import dev.primordia.core.civ.TownStreets;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Looks over the land a city would cover before its Town Hall goes down ({@link SiteSurvey}). On rough ground the first
 * use only warns; using the Hall there again places it all the same.
 */
public final class TownSites {
    private TownSites() {}

    /** A warning counts for this long and this far: the Hall may shift a block or two between the two uses. */
    static final int CONFIRM_TICKS = 300, CONFIRM_REACH = 3;
    /** Uses closer together than this are one press of the button held down. */
    static final int HELD_TICKS = 10;

    private record Warned(BlockPos pos, long last) {}
    private static final ServerScoped<Map<UUID, Warned>> WARNED = ServerScoped.perPlayer(HashMap::new); // memory-only: who was just warned, and where

    /** What the ground round a Hall at {@code hall} would take. Trees and plants don't count; land not loaded or built on is left out. */
    public static SiteSurvey survey(ServerLevel level, BlockPos hall) {
        return SiteSurvey.of((dx, dz) -> {
            int x = hall.getX() + dx, z = hall.getZ() + dz;
            if (!level.hasChunk(x >> 4, z >> 4)) return Optional.empty();
            Optional<TownStreetLayer.Column> c = TownStreetLayer.survey(level, x, z, hall.getY());
            if (c.isEmpty()) return Optional.of(new SiteSurvey.Column(-TownStreetLayer.RANGE, false)); // a drop past looking
            BlockState s = c.get().state();
            boolean wet = !s.getFluidState().isEmpty();
            if (!wet && !TribeHuts.clearable(s) && !TownStreets.natural(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString())) return Optional.empty();
            return Optional.of(new SiteSurvey.Column(c.get().top() - (hall.getY() - 1), wet));
        });
    }

    /** Whether the Hall may go down now: the ground is good, or the player was warned of it and used the Hall again. */
    static boolean accepted(ServerPlayer p, ServerLevel level, BlockPos pos, boolean moving) {
        Map<UUID, Warned> warned = WARNED.get();
        Warned before = warned.get(p.getUUID());
        long now = level.getGameTime();
        if (before != null && now - before.last() <= CONFIRM_TICKS && before.pos().closerThan(pos, CONFIRM_REACH)) {
            if (now - before.last() < HELD_TICKS) {
                warned.put(p.getUUID(), new Warned(before.pos(), now));
                return false;
            }
            warned.remove(p.getUUID());
            return true;
        }
        SiteSurvey s = survey(level, pos);
        if (!s.rough()) return true;
        warned.put(p.getUUID(), new Warned(pos.immutable(), now));
        if (!s.fewPlots()) Notify.alert(p, "civ.town_sites.steep");
        else Notify.alert(p, moving ? "civ.town_sites.rough_move" : "civ.town_sites.rough", s.usable(), s.plots());
        Notify.bar(p, Notify.Tone.HINT, "civ.town_sites.again");
        return false;
    }

    /** The camp decides where the town will stand, so a Totem on rough ground says so while it is still easy to move. */
    public static void warnCamp(ServerPlayer p, ServerLevel level, BlockPos totem) {
        if (Towns.ledBy(p).isPresent()) return;
        SiteSurvey s = survey(level, totem);
        if (s.fewPlots()) Notify.event(p, "tribe", "civ.town_sites.rough_camp", s.usable(), s.plots());
    }
}
