package dev.primordia.neoforge.progress;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.core.progress.Grazing;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.social.Social;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server side of grazing with a herd (0.17.2); the rules and the reasons are in {@link Grazing}. */
public final class HerdGrazing {
    private HerdGrazing() {}

    /** Seconds between ticks (called from {@link Goals#tick}, every 40 game ticks). */
    static final int STEP = 2;

    /** One player's grazing: which species, how long, how long away. */
    static final class State {
        String species = "";
        int seconds, away;
    }

    private static final Map<UUID, State> states = new ConcurrentHashMap<>();
    /** World day each player was last taken in by each species: once a species a day, like the daily Impress pay. */
    private static final Map<UUID, Map<String, Long>> takenIn = new ConcurrentHashMap<>();

    /** A wild plant-eater doesn't shy away from a sneaking herbivore: it reads as one of the herd. */
    public static boolean blendsIn(Player p, CreatureEntity c) {
        return p.isCrouching() && c.isWildHerbivore() && Grazing.grazes(Forms.diet(p)) && Forms.isEvolved(p)
                && !dev.primordia.neoforge.stage.Stages.isSpawnling(p);
    }

    static boolean grazer(ServerPlayer p) {
        return LoopGoals.inCreatureStage(p) && Forms.isEvolved(p) && !dev.primordia.neoforge.stage.Stages.isSpawnling(p)
                && Grazing.grazes(Forms.diet(p));
    }

    /** The species of the biggest herd close by (at least {@link Grazing#MIN_HERD}), with its members, or empty. */
    static List<CreatureEntity> herd(ServerPlayer p) {
        Map<String, List<CreatureEntity>> by = new HashMap<>();
        for (CreatureEntity c : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(Grazing.RANGE),
                c -> c.isAlive() && c.isWildHerbivore() && !c.isBaby())) {
            String s = Social.species(c);
            if (!s.isEmpty()) by.computeIfAbsent(s, k -> new java.util.ArrayList<>()).add(c);
        }
        List<CreatureEntity> best = List.of();
        for (var members : by.values()) if (members.size() >= Grazing.MIN_HERD && members.size() > best.size()) best = members;
        return best;
    }

    public static void tick(ServerPlayer p) {
        if (!grazer(p)) {
            states.remove(p.getUUID());
            return;
        }
        State st = states.computeIfAbsent(p.getUUID(), k -> new State());
        List<CreatureEntity> herd = p.isCrouching() ? herd(p) : List.of();
        String species = herd.isEmpty() ? "" : Social.species(herd.get(0));
        long day = WorldClock.day(p.server);
        boolean already = !species.isEmpty() && takenIn.getOrDefault(p.getUUID(), Map.of()).getOrDefault(species, -1L) == day;
        boolean close = !herd.isEmpty() && !already;
        if (close && !species.equals(st.species)) {
            st.species = species;
            st.seconds = 0;
        }
        st.away = close ? 0 : st.away + STEP;
        st.seconds = Grazing.advance(st.seconds, STEP, close, st.away);
        if (!close) return;
        CreatureEntity lead = herd.get(0);
        String name = lead.genome().map(g -> g.name()).filter(n -> !n.isBlank()).orElse(lead.getName().getString());
        if (!Grazing.accepted(st.seconds)) {
            p.displayClientMessage(Component.literal("Grazing with the " + name + " herd... " + (100 * st.seconds / Grazing.SECONDS) + "%")
                    .withStyle(ChatFormatting.GREEN), true);
            for (CreatureEntity c : herd) if (p.getRandom().nextInt(3) == 0)
                p.serverLevel().sendParticles(ParticleTypes.HAPPY_VILLAGER, c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 2, 0.3, 0.2, 0.3, 0);
            return;
        }
        states.remove(p.getUUID());
        takenIn.computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>()).put(species, day);
        for (CreatureEntity c : herd)
            p.serverLevel().sendParticles(ParticleTypes.HEART, c.getX(), c.getY() + c.getBbHeight(), c.getZ(), 3, 0.3, 0.2, 0.3, 0);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.HERD_CALL.get(), SoundSource.PLAYERS, 0.8f, 1.2f);
        p.sendSystemMessage(Component.literal("The " + name + " herd takes you in.").withStyle(ChatFormatting.GREEN));
        Social.grazed(p, lead);
    }

    /** Cleared between game tests. */
    public static void reset() {
        states.clear();
        takenIn.clear();
    }
}
