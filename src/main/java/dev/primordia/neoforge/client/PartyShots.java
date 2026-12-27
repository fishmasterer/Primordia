package dev.primordia.neoforge.client;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.network.PartyPayload;
import dev.primordia.neoforge.network.RecruitsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** {@code -Pshots=party}: the Party and Recruits screens with made-up troops in them, at the usual size and at the smallest. */
final class PartyShots {
    private PartyShots() {}

    private static volatile List<Genome> bodies;

    /** One client tick in the world. True once all of them are taken. */
    static boolean run(Minecraft mc, int tick) {
        if (tick == 20) mc.getSingleplayerServer().execute(() -> {
            ServerLevel level = mc.getSingleplayerServer().overworld();
            bodies = List.of(people(level, Biomes.DESERT, 11), people(level, Biomes.SWAMP, 5), people(level, Biomes.SAVANNA, 23), people(level, Biomes.DESERT, 42), people(level, Biomes.DESERT, 77));
        });
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        switch (tick) {
            case 40 -> size(mc, 1600, 960, 4);
            case 60 -> PartyScreen.forShots(party("", true));
            case 100 -> DevShots.shot(mc, "party-1-home");
            case 105 -> {
                hover(mc, 0.44, 0.9);
            }
            case 120 -> DevShots.shot(mc, "party-2-morale");
            case 125 -> hover(mc, 0.78, 0.36);
            case 140 -> DevShots.shot(mc, "party-3-row");
            case 145 -> PartyScreen.forShots(party("not_home", true));
            case 160 -> DevShots.shot(mc, "party-4-away");
            case 165 -> RecruitsScreen.forShots(recruits(), 0);
            case 185 -> DevShots.shot(mc, "recruits-1");
            case 190 -> RecruitsScreen.forShots(recruits(), 3);
            case 210 -> DevShots.shot(mc, "recruits-2-cart");
            case 215 -> hover(mc, 0.33, 0.27);
            case 230 -> DevShots.shot(mc, "recruits-3-hover");
            case 235 -> {
                size(mc, 1280, 960, 4);
                PartyScreen.forShots(party("", true));
            }
            case 260 -> DevShots.shot(mc, "party-5-small");
            case 265 -> RecruitsScreen.forShots(recruits(), 3);
            case 285 -> DevShots.shot(mc, "recruits-4-small");
            case 290 -> TroopScreen.open(Troop.byId("hornguard").orElseThrow(), bodies.get(0), 0xC4622D);
            case 310 -> DevShots.shot(mc, "troop-1-small");
            case 315 -> {
                size(mc, 1600, 960, 4);
                TroopScreen.open(Troop.byId("sun_gorer").orElseThrow(), bodies.get(0), 0xC4622D);
            }
            case 340 -> DevShots.shot(mc, "troop-2");
            case 345 -> PartyScreen.forShots(party("", true), true);
            case 365 -> DevShots.shot(mc, "captives-1-home");
            case 368 -> hover(mc, 0.62, 0.38);
            case 372 -> hover(mc, 0.63, 0.385);
            case 385 -> DevShots.shot(mc, "captives-2-row");
            case 388 -> PartyScreen.forShots(party("not_home", true), true);
            case 405 -> DevShots.shot(mc, "captives-3-away");
            case 408 -> PartyScreen.forShots(party("ransom", true), true);
            case 425 -> DevShots.shot(mc, "captives-4-sell");
            case 428 -> AfterBattleScreen.forShots(won());
            case 445 -> DevShots.shot(mc, "after-battle-1");
            case 448 -> {
                size(mc, 1280, 960, 4);
                AfterBattleScreen.forShots(won());
            }
            case 470 -> DevShots.shot(mc, "after-battle-2-small");
            case 475 -> {
                size(mc, 1280, 960, 4);
                PartyScreen.forShots(party("", true), true);
            }
            case 495 -> DevShots.shot(mc, "captives-5-small");
            default -> {}
        }
        return tick > 505;
    }

    private static void size(Minecraft mc, int w, int h, int scale) {
        mc.getWindow().setWindowed(w, h);
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    private static void hover(Minecraft mc, double x, double y) {
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), mc.getWindow().getScreenWidth() * x, mc.getWindow().getScreenHeight() * y);
    }

    private static Genome people(ServerLevel level, ResourceKey<Biome> biome, long seed) {
        return RivalCities.people(level, level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(biome), seed);
    }

    private static Squad stack(int species, String troop, int size, int hurt, double learnt) {
        Troop t = Troop.byId(troop).orElseThrow();
        Squad.Rank rank = Squad.Rank.at(t.tier());
        return new Squad(UUID.randomUUID(), rank, java.util.Optional.of(t), size, Collections.nCopies(hurt, 99L), bodies.get(species).id(), new Claimant(Claimant.SETTLEMENT, UUID.randomUUID()), (int) (rank.lesson() * learnt), 0);
    }

    private static final UUID FOES = UUID.randomUUID();

    private static Squad foes(int species, String troop, int size) {
        Squad s = stack(species, troop, size, 0, 0);
        return new Squad(s.id(), s.rank(), s.troop(), size, List.of(), s.species(), new Claimant(Claimant.CITY, species == 2 ? FOES : UUID.randomUUID()), 0, 0);
    }

    private static dev.primordia.neoforge.network.AfterBattlePayload won() {
        var line = List.of(new dev.primordia.neoforge.network.AfterBattlePayload.Line(stack(0, "frillguard", 6, 0, 0.4), 0, 2, 0, 640),
                new dev.primordia.neoforge.network.AfterBattlePayload.Line(stack(0, "frillneck", 5, 0, 0.9), 0, 0, 2, 820),
                new dev.primordia.neoforge.network.AfterBattlePayload.Line(stack(2, "grass_levy", 8, 0, 0.1), 2, 3, 0, 410),
                new dev.primordia.neoforge.network.AfterBattlePayload.Line(stack(1, "marsh_levy", 4, 0, 0.1), 0, 0, 0, 90));
        return new dev.primordia.neoforge.network.AfterBattlePayload("Saltmere", line, new Captives(new Roster(List.of(foes(1, "spitter", 2), foes(1, "marsh_levy", 5))), Roster.NONE), 14, 105, 28, 71, 0xC4622D, bodies);
    }

    private static PartyPayload party(String apart, boolean marshal) {
        Troop levy = Troop.byId("sand_levy").orElseThrow(), better = levy.next().getFirst(), other = levy.next().getLast(), best = better.next().getFirst();
        Roster mine = new Roster(List.of(stack(0, best.id(), 6, 1, 0.5), stack(0, better.id(), 5, 0, 2.2), stack(0, other.id(), 4, 2, 0.7), stack(1, "marsh_levy", 3, 0, 1.3), stack(2, "grass_levy", 3, 0, 0.2)));
        Roster town = new Roster(List.of(stack(0, other.next().getFirst().id(), 8, 1, 0.3), stack(0, better.id(), 12, 0, 0.6), stack(1, "spitter", 4, 0, 0.1), stack(0, "sand_levy", 7, 0, 3.4)));
        List<PartyPayload.Up> ups = new ArrayList<>();
        for (Roster r : List.of(mine, town)) for (Squad s : r.stacks()) for (Troop to : s.troop().orElseThrow().next())
            ups.add(new PartyPayload.Up(s.species(), s.troop().orElseThrow().id(), to.id(), 50 * to.tier(), to == other ? List.of("barracks") : List.of()));
        var n = new PartyPayload.Numbers(marshal ? 24 : 16, 48, 0, 12, 0, 12, 0, 140, 31, 1240, 5, 0xC4622D, marshal, 2, 0, 0, 16, 1200);
        Captives held = new Captives(new Roster(List.of(foes(2, "grass_levy", 4), foes(1, "spitter", 2))), new Roster(List.of(foes(2, "grass_levy", 2)))),
                jail = new Captives(new Roster(List.of(foes(1, "marsh_levy", 5))), new Roster(List.of(foes(1, "marsh_levy", 1))));
        boolean sells = apart.equals("ransom");
        return new PartyPayload(true, "Saltmere", apart, mine, town, "MARCH", n, true, true, ups, bodies,
                List.of(new PartyPayload.Hero(UUID.randomUUID(), "Rook", bodies.get(0), 0), new PartyPayload.Hero(UUID.randomUUID(), "Vessa", bodies.get(3), 3)),
                List.of(new PartyPayload.Hero(UUID.randomUUID(), "Orrin", bodies.get(4), 4)), held, apart.isEmpty() ? jail : Captives.NONE, sells ? "Stonewick" : "", sells ? FOES : new UUID(0, 0));
    }

    private static RecruitsPayload recruits() {
        Troop levy = Troop.byId("sand_levy").orElseThrow(), a = levy.next().getFirst(), b = levy.next().getLast(), up = a.next().getFirst();
        UUID s = bodies.get(3).id();
        RecruitsPayload.Slot dawn = new RecruitsPayload.Slot("", s, 0, 0), ten = new RecruitsPayload.Slot("", s, 0, 10), thirty = new RecruitsPayload.Slot("", s, 0, 30);
        return new RecruitsPayload(true, "Dunhollow", "desert", List.of(
                new RecruitsPayload.Voice("0", "Hesta", "elder", bodies.get(3), 34, List.of(offer(levy, s, 25), offer(a, s, 50), offer(levy, s, 25))),
                new RecruitsPayload.Voice("1", "Marro", "captain", bodies.get(4), 12, List.of(offer(up, s, 125), offer(b, s, 50), thirty)),
                new RecruitsPayload.Voice("2", "Illi", "merchant", bodies.get(3), 6, List.of(offer(levy, s, 25), ten, thirty)),
                new RecruitsPayload.Voice("3", "Dov", "priest", bodies.get(4), 41, List.of(dawn, offer(b, s, 50), offer(levy, s, 25)))),
                bodies, party("", true).party(), "Saltmere", new RecruitsPayload.Numbers(24, 0, 1240, 0xC4622D), "", false);
    }

    private static RecruitsPayload.Slot offer(Troop t, UUID species, int price) {
        return new RecruitsPayload.Slot(t.id(), species, price, 0);
    }
}
