package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.VehicleDesign;
import dev.primordia.core.genome.ShareCode;
import dev.primordia.core.journal.Catalogue;
import dev.primordia.core.journal.Catalogue.Card;
import dev.primordia.core.journal.Catalogue.Fact;
import dev.primordia.core.journal.Catalogue.Kind;
import dev.primordia.core.voyage.GearRules;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.entity.Presets;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** {@code -Pshots=catalogue}, and a part of the release scene: one card of each kind on the journal's Catalogue tab. */
final class CatalogueShots {
    private CatalogueShots() {}

    private static List<Card> cards() {
        String body = ShareCode.encode(Presets.ALL.get("starter").apply(new UUID(3, 9)));
        String ship = ShipLayout.starter(Hull.HAULER).encode();
        String skiff = new VehicleDesign("Mud Hopper", dev.primordia.core.civ.vehicle.VehiclePart.SKIFF, List.of(), dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT).encode();
        return List.of(
                new Card(Kind.CREATURE, "creature:a", "Bramblefoot", "Dana", "@minecraft:overworld", 4, body, true, List.of(new Fact("parts", "9"), new Fact("befriended", "3"), new Fact("hunted", "0"))),
                new Card(Kind.OUTFIT, "outfit:a", "", "Ash", "Hush", 40, "primordia:hide_headdress,c0392b,prowess,2;primordia:hide_mantle,2e86c1,charisma,1;primordia:hide_kilt,,,;primordia:hide_wraps,,gathering,1", false,
                        List.of(new Fact("pieces", "4"), new Fact("prowess", "2"), new Fact("charisma", "1"))),
                new Card(Kind.HUT, "hut:a", "Sleeping hut", "Oakmere", "@minecraft:overworld", 11, dev.primordia.core.tribe.HutKind.values()[0].styles().get(0).blueprint(), true, List.of(new Fact("blocks", "64"))),
                new Card(Kind.BUILDING, "building:a", "House", "Oakmere", "@minecraft:overworld", 21, dev.primordia.core.civ.TownBuilding.HOUSE.blueprint(), true, List.of(new Fact("blocks", "120"))),
                new Card(Kind.VEHICLE, "vehicle:a", "Mud Hopper", "Oakmere", "@minecraft:overworld", 25, skiff, true, List.of(new Fact("hull", "20"), new Fact("speed", "8.0"), new Fact("seats", "2"))),
                new Card(Kind.SHIP, "ship:a", "Long Walk", "Dana", "Hush", 44, ship, true, List.of(new Fact("class", "A"), new Fact("hull", "110"), new Fact("shield", "40"), new Fact("cargo", "36"))),
                new Card(Kind.PLANET, "planet:primordia:hush", "Hush", "", "Vell", -1, "6a8f5a,2f5d8a", false, List.of(new Fact("firsts", "3 / 7"), new Fact("cover", "12%"))),
                new Card(Kind.STAR, "star:12", "Vell", "Dana", "", 41, "binary", false, List.of(new Fact("star", "binary"), new Fact("planets", "4"))),
                new Card(Kind.EMPIRE, "empire:a", "The Ossan Host", "", "", -1, body, false, List.of(new Fact("temper", "Warlike"), new Fact("standing", "-12"))),
                new Card(Kind.RELIC, "relic:a", "", "", "Hush", -1, "star_maps.1", false));
    }

    /** In a world, after the cards: captain's gear on the player's own body, and its slots in the inventory. */
    private static boolean gear(Minecraft mc, int t) {
        if (t == 0) {
            mc.setScreen(null);
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            if (server == null) return true;
            server.execute(() -> {
                var p = server.getPlayerList().getPlayer(id);
                for (var k : List.of(GearRules.Kind.SHIELD_BAND, GearRules.Kind.JUMP_PACK, GearRules.Kind.MENDER)) dev.primordia.neoforge.voyage.CaptainGear.forTestsWear(p, k, 2);
            });
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        }
        if (t == 30) DevShots.shot(mc, "gear-1-worn");
        if (t == 35) mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
        if (t == 50) DevShots.shot(mc, "gear-2-inventory");
        return t > 55;
    }

    /** Runs the scene; true once it is over. */
    static boolean run(Minecraft mc, int t) {
        List<Card> all = cards();
        if (t == 40) {
            if (mc.level == null) dev.primordia.neoforge.voyage.Galaxies.devContent();
            var snap = dev.primordia.core.journal.JournalPages.snapshot(dev.primordia.core.journal.Journal.EMPTY, 900, java.util.Map.of(), List.of(), Set.of())
                    .withStage(dev.primordia.core.stage.Stage.VOYAGE, dev.primordia.core.journal.JournalPages.YouCard.NONE);
            mc.setScreen(new JournalScreen(snap));
            if (mc.screen instanceof JournalScreen s) s.devCatalogue(0);
        }
        // After the server's own answer, when there is a server.
        if (t == 60) {
            Card on = all.get(5);
            JournalCatalogue.devFill(all, List.of(new Card(on.kind(), on.id(), on.name(), on.maker(), "", on.day(), on.look(), true, on.facts())), Set.of("ship:a"));
        }
        int n = (t - 70) / 15;
        if (t < 70) return false;
        if (n >= all.size()) return mc.level == null || gear(mc, t - 70 - 15 * all.size());
        if ((t - 70) % 15 == 0 && mc.screen instanceof JournalScreen s) s.devCatalogue(n);
        if ((t - 70) % 15 == 12) DevShots.shot(mc, "catalogue-" + (n + 1) + "-" + all.get(n).kind().id);
        return false;
    }
}
