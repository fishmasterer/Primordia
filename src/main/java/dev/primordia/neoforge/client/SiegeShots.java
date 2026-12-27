package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.civ.war.CampWork;
import dev.primordia.neoforge.civ.war.SiegeCamp;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.List;

/** {@code -Pshots=siege}: the siege screen at both sizes, with a siege made up for it. */
final class SiegeShots {
    private SiegeShots() {}

    static SiegeCamp.Open siege() {
        String catapult = made(CampWork.CATAPULT), ram = made(CampWork.RAM);
        return new SiegeCamp.Open(BlockPos.ZERO, "Stonewick", "Frostgate", List.of(new SiegeCamp.Plot("Catapult", catapult, 0, 0, true), new SiegeCamp.Plot("Ram", ram, 0, 0, false),
                new SiegeCamp.Plot("Ladders", "", 900, 2400, false)), 3, 4, List.of(made(CampWork.TOWER)), true, 140, "", 0, 160,
                new SiegeCamp.State(2, true, 62, 35, 3, 6, 31, 15, 2, true, 44, 48, 6, 6, 68));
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
            case 175 -> CityTakenScreen.open(new dev.primordia.neoforge.network.CityTakenPayload(java.util.UUID.randomUUID(), "Frostgate", 3, 340, List.of(620, 410, 95, 140)));
            case 195 -> DevShots.shot(mc, "siege-6-taken-small");
            case 197 -> {
                PartyShots.size(mc, 1600, 960, 4);
                CityTakenScreen.open(new dev.primordia.neoforge.network.CityTakenPayload(java.util.UUID.randomUUID(), "Frostgate", 3, 340, List.of(620, 410, 95, 140)));
            }
            case 220 -> DevShots.shot(mc, "siege-7-taken");
            case 222 -> PartyScreen.forShots(PartyShots.held(true));
            case 245 -> DevShots.shot(mc, "siege-8-party-taken");
            case 247 -> {
                PartyShots.size(mc, 1280, 960, 4);
                PartyScreen.forShots(PartyShots.held(false));
            }
            case 270 -> DevShots.shot(mc, "siege-9-party-held-small");
            default -> {}
        }
        return tick > 280;
    }
}
