package dev.primordia.neoforge.client;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.Gathering;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.progress.ApexDesigns;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** {@code -Pshots=gate}: the screen before an apex's arena, for one, two and four players made up for it. */
final class GateShots {
    private GateShots() {}

    private static final String[] PLAYERS = {"You", "Tam", "Mira", "Juno"}, KIN = {"Loox", "Bramble", "Pip", "Old Tusk", "Dapple", "Ember", "Moss", "Rill"};
    private static volatile Genome apex;
    private static volatile List<Genome> kin;

    static void bodies(Minecraft mc) {
        mc.getSingleplayerServer().execute(() -> {
            ServerLevel level = mc.getSingleplayerServer().overworld();
            apex = ApexDesigns.load(level, ApexDesigns.JUNGLE);
            kin = List.of(PartyShots.people(level, Biomes.DESERT, 11), PartyShots.people(level, Biomes.SWAMP, 5), PartyShots.people(level, Biomes.SAVANNA, 23), PartyShots.people(level, Biomes.DESERT, 42));
        });
    }

    private static UUID id(int i) { return new UUID(7, i); }

    private static Gathering.Beast beast(int i, boolean coming, String stop) { return new Gathering.Beast(id(100 + i), KIN[i], kin.get(i % kin.size()), coming, stop); }

    static Gathering of(UUID you, int players) {
        int each = players == 1 ? 3 : players == 2 ? 2 : 1;
        List<Gathering.Guest> guests = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < players; i++) {
            List<Gathering.Beast> pack = new ArrayList<>();
            for (int k = 0; k < each; k++) pack.add(beast(next++, true, ""));
            guests.add(new Gathering.Guest(i == 0 ? you : id(i), PLAYERS[i], kin.get((i + 1) % kin.size()), i != 1 && players > 1, pack));
        }
        List<Gathering.Beast> yours = new ArrayList<>(guests.getFirst().pack());
        yours.add(beast(6, false, ""));
        yours.add(beast(7, false, "downed"));
        return new Gathering(ArenaLand.GROVE, new Gathering.Apex(null, "Vinefang Stalker", apex, 2.2), you, false, new Gathering.Strength(3, new int[]{100, 155, 170, 220}[players - 1], each), guests, yours,
                List.of(new Gathering.Friend(id(50), "Wren", false, ""), new Gathering.Friend(id(51), "Oak", true, "")), 4, 12,
                List.of(new Gathering.Kin("Fernback", true), new Gathering.Kin("Longtoe", false), new Gathering.Kin("Mudsnout", true)), 3, new Gathering.Worth(8.8, 6, 0.5, 9), new Gathering.Stops("", "", ""));
    }

    /** Opens it on one of its words, looking north from where the player stands. */
    static void open(Minecraft mc, int players, String word) {
        if (apex == null || kin == null) return;
        BlockPos fire = mc.player.blockPosition();
        GateScreen s = new GateScreen(fire, new double[]{0, 1}, of(mc.player.getUUID(), players), a -> {});
        mc.setScreen(s);
        if (!s.chosen().equals(word)) s.press(word);
    }

    /** One frame of the run. Returns whether it is over. */
    static boolean run(Minecraft mc, int tick) {
        if (tick == 20) bodies(mc);
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        switch (tick) {
            case 40 -> PartyShots.size(mc, 1600, 960, 4);
            case 60 -> open(mc, 4, "pack");
            case 90 -> DevShots.shot(mc, "gate-1-four");
            case 92 -> open(mc, 2, "ask");
            case 120 -> DevShots.shot(mc, "gate-2-two");
            case 122 -> open(mc, 1, "know");
            case 150 -> DevShots.shot(mc, "gate-3-alone");
            case 152 -> {
                PartyShots.size(mc, 1280, 960, 4);
                open(mc, 4, "befriend");
            }
            case 180 -> DevShots.shot(mc, "gate-4-four-small");
            default -> {}
        }
        return tick > 190;
    }
}
