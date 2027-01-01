package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.war.CampGround;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import dev.primordia.neoforge.network.ActRowPayload;
import dev.primordia.neoforge.network.CityTakenPayload;
import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.core.lineage.LineageRules.Mark;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;

import java.util.List;

/** {@code -Pshots=siege}: the siege screen at both sizes, with a siege made up for it. */
final class SiegeShots {
    private SiegeShots() {}

    /** The camp lies where the player stands, before a gate to the north of it. */
    static SiegeCamp.Open siege() {
        String catapult = made(CampWork.CATAPULT), tower = made(CampWork.TOWER);
        BlockPos banner = Minecraft.getInstance().player.blockPosition(), gate = banner.north(24);
        double[] from = PlaceScreen.bottom(banner), dir = CampGround.dir(from, PlaceScreen.bottom(gate));
        List<BlockPos> plots = java.util.stream.IntStream.range(0, 4).mapToObj(i -> CampGround.plot(from, dir, i, 4)).map(p -> BlockPos.containing(CampView.floor(p).add(0, 0.1, 0))).toList();
        return new SiegeCamp.Open(banner, "Stonewick", "Frostgate", List.of(new SiegeCamp.Plot("Catapult", catapult, 0, 0, true, plots.get(0)), new SiegeCamp.Plot("Siege tower", tower, 0, 0, false, plots.get(1)),
                new SiegeCamp.Plot("Catapult", catapult, 900, 2400, false, plots.get(2))), 3, 4, List.of(made(CampWork.TOWER)), true, 140, "", 0, 160,
                new SiegeCamp.State(2, true, 62, 35, 3, 6, 31, 15, 2, true, 44, 48, 6, 6, 68, 2, 31, List.of("Force is half open. 62 soldiers open it.", "Force: 2 war vehicles make your soldiers count for 35% more."), 24, 12, 8, 9, List.of(new SiegeCamp.Kind("Skitter", 24, 1, 0, false), new SiegeCamp.Kind("Ironback", 12, 0, 2, true), new SiegeCamp.Kind("Strider", 8, 0, 0, false)), 3, true, true), new SiegeCamp.Ground(gate, plots, List.of(3), List.of()));
    }

    private static CityTakenPayload taken() {
        return new CityTakenPayload(java.util.UUID.randomUUID(), "Frostgate", 3, 340, List.of(620, 410, 95, 140), "Governor of Frostgate", ClientForms.self().map(f -> f.genome), List.of(), 0x3355AA, java.util.Optional.empty(),
                List.of(new CityTakenPayload.Minds(List.of(), List.of()), new CityTakenPayload.Minds(List.of("Vessa"), List.of()), new CityTakenPayload.Minds(List.of(), List.of("Vessa"))));
    }

    /** A town's row of grand acts, with one that is ready, one at rest and two that need more cities. */
    private static ActRowPayload acts() {
        Component none = Component.empty();
        List<ActRowPayload.Place> on = java.util.stream.Stream.of("Redcrag", "Korr", "Mossend", "Dunhollow").map(n -> new ActRowPayload.Place(java.util.UUID.randomUUID(), n,
                Component.translatable("primordia.msg.civ.acts.row.does.good_word", n, 2), List.of(
                new ActRowPayload.Change(Component.literal("Standing"), new ActRowPayload.Side(Component.literal("Wary"), 1), new ActRowPayload.Side(Component.literal("Friendly"), 3), false),
                new ActRowPayload.Change(Component.literal("Trade"), new ActRowPayload.Side(Component.literal("shut"), -1), new ActRowPayload.Side(Component.literal("open"), -1), false)))).toList();
        return new ActRowPayload(List.of(
                new ActRowPayload.Row(GrandAct.DEAD_CALM, false, ActRowPayload.State.RESTS, 2, none, 2000, true, 3, java.util.Optional.of(Mark.FORAGER), none, List.of()),
                new ActRowPayload.Row(GrandAct.GOOD_WORD, false, ActRowPayload.State.READY, 0, none, 4000, true, 3, java.util.Optional.of(Mark.KINDRED), none, on),
                new ActRowPayload.Row(GrandAct.BROKEN_GATES, false, ActRowPayload.State.CITIES, 4, none, 16000, false, 5, java.util.Optional.of(Mark.AGGRESSIVE), none, List.of()),
                new ActRowPayload.Row(GrandAct.LAST_MARCH, true, ActRowPayload.State.CITIES, 6, none, 12000, false, 0, java.util.Optional.empty(), none, List.of())), 2, 6400, true, false, java.util.Optional.empty());
    }

    private static String made(CampWork w) {
        return w.design(VehicleLooks.DEFAULT).map(VehicleDesign::encode).orElseThrow();
    }

    /** One frame of the run. Returns whether it is over. */
    static boolean run(Minecraft mc, int tick) {
        if (tick == 20) PartyShots.bodies(mc);
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        switch (tick) {
            case 40 -> PartyShots.size(mc, 1600, 960, 4);
            case 60 -> SiegeCampScreen.forShots(siege(), false);
            case 90 -> DevShots.shot(mc, "siege-1");
            case 92 -> PartyShots.hover(mc, 0.7, 0.55);
            case 105 -> DevShots.shot(mc, "siege-2-hover");
            case 107 -> SiegeCampScreen.forShots(siege(), true);
            case 125 -> DevShots.shot(mc, "siege-3-build");
            case 127 -> {
                PartyShots.size(mc, 1280, 960, 4);
                SiegeCampScreen.forShots(siege(), false);
            }
            case 150 -> DevShots.shot(mc, "siege-4-small");
            case 152 -> SiegeCampScreen.forShots(siege(), true);
            case 170 -> DevShots.shot(mc, "siege-5-build-small");
            case 175 -> CityTakenScreen.open(taken());
            case 195 -> DevShots.shot(mc, "siege-6-taken-small");
            case 197 -> {
                PartyShots.size(mc, 1600, 960, 4);
                CityTakenScreen.open(taken());
            }
            case 220 -> DevShots.shot(mc, "siege-7-taken");
            case 222 -> PartyScreen.forShots(PartyShots.held(true));
            case 245 -> DevShots.shot(mc, "siege-8-party-taken");
            case 247 -> {
                PartyShots.size(mc, 1280, 960, 4);
                PartyScreen.forShots(PartyShots.held(false));
            }
            case 270 -> DevShots.shot(mc, "siege-9-party-held-small");
            case 272 -> ActRowScreen.open(acts());
            case 300 -> DevShots.shot(mc, "siege-10-acts-small");
            case 302 -> {
                PartyShots.size(mc, 1600, 960, 4);
                ActRowScreen.open(acts());
            }
            case 330 -> DevShots.shot(mc, "siege-11-acts");
            default -> {}
        }
        return tick > 340;
    }
}
