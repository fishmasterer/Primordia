package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.StarChart;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.moment.StarBeats;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;
import dev.primordia.neoforge.voyage.Galaxies;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Pictures of the card for a star ({@link StarCard}) and of a star just won ({@link StarWonView}) from the title screen: {@code -Pshots=star}, and in the galaxy map's own set. */
final class StarShots {
    private StarShots() {}

    /** A picture: its name, the GUI scale (2 as on a computer with small writing, 4 as on a phone), and how things stand. */
    private record Shot(String name, int scale, String stance, int meter, int trade, int influence, int beaten, int ships, boolean here, boolean people) {}

    private static final List<Shot> ALL = List.of(
            new Shot("trade", 2, "NEUTRAL", 45, 62, 0, 0, 2, false, false),
            new Shot("force", 2, "WAR", -60, -1, 0, 40, 3, true, false),
            new Shot("influence", 2, "ALLIED", 80, 30, 70, 0, 1, true, false),
            new Shot("people", 2, "NEUTRAL", 0, 0, 0, 0, 1, true, true),
            new Shot("phone-trade", 4, "NEUTRAL", 45, 62, 0, 0, 2, false, false),
            new Shot("phone-offer", 4, "NEUTRAL", 60, 100, 0, 0, 2, true, false),
            new Shot("phone-shut", 4, "NEUTRAL", -20, -1, 0, 0, 1, false, false));
    private static int at, ticks, waited;

    /** A star just won, from above it, at one second of its scene. */
    private static final class Won extends Screen {
        private static final LightRing RING = StarBeats.ring(true);
        private final double t;
        private final StarWonView view;

        Won(CompoundTag star, Light way, double t) {
            super(Component.empty());
            this.t = t;
            view = new StarWonView(star, way, RING, 0x169C9C, false);
        }

        @Override
        public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {}

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partial) { view.draw(g, t); }

        @Override
        public void removed() { view.close(); }
    }

    private record Over(Light way, double t) {}

    private static final List<Over> WON = List.of(new Over(Light.TRADE, 5.9), new Over(Light.FORCE, 5.9), new Over(Light.INFLUENCE, 5.9), new Over(Light.TRADE, 5), new Over(Light.INFLUENCE, 7));

    /** A made-up star with three worlds and a giant with a moon, and its ships. */
    private static CompoundTag won() {
        CompoundTag t = new CompoundTag();
        t.putLong("Seed", 77);
        t.putIntArray("Giants", new int[]{6 | 3 << 4 | 300 << 8});
        t.putIntArray("Worlds", new int[]{1 | 40 << 8, 3 | 215 << 8, 5 | 130 << 8, 6 | 1 << 4 | 1 << 7 | 60 << 8});
        CompoundTag balls = new CompoundTag();
        for (int i = 0; i < 4; i++) {
            CompoundTag one = new CompoundTag();
            one.putIntArray("Look", (i % 2 == 0 ? dev.primordia.core.galaxy.deep.BallLook.HOME : dev.primordia.core.galaxy.deep.BallLook.plain(0xB0603A, 0x6E3A28, 0xB0603A)).pack());
            one.putLong("Seed", 5 + i);
            balls.put("" + i, one);
        }
        t.put("Balls", balls);
        List<ShipLayout> yard = Yards.offers(42, "nova", dev.primordia.core.voyage.ship.Makers.ids().getFirst(), 0xC0A040);
        t.putString("Ours", yard.getLast().encode());
        t.putString("Theirs", yard.getFirst().encode());
        return t;
    }

    private static boolean won(Minecraft mc) {
        Over o = WON.get(at - ALL.size());
        switch (++ticks) {
            case 5 -> {
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
            }
            case 10 -> mc.setScreen(new Won(won(), o.way, o.t));
            case 60 -> DevShots.shot(mc, "star-won-" + (at - ALL.size() + 1) + "-" + o.way.name().toLowerCase(java.util.Locale.ROOT));
            case 64 -> {
                mc.setScreen(new TitleScreen());
                at++;
                ticks = 0;
            }
            default -> {}
        }
        return at >= ALL.size() + WON.size();
    }

    /** One tick of them; whether all are taken. */
    static boolean run(Minecraft mc) {
        if (at >= ALL.size() + WON.size()) return true;
        if (at >= ALL.size()) return won(mc);
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
        if (ticks == 0 && at == 0 && !(mc.screen instanceof TitleScreen) && !(mc.screen instanceof HailScreen)) return false;
        Shot s = ALL.get(at);
        switch (++ticks) {
            case 5 -> {
                mc.getWindow().setWindowed(1708, 960);
                mc.options.guiScale().set(s.scale);
                mc.resizeDisplay();
                Galaxies.devContent();
            }
            case 10 -> {
                CompoundTag chart = chart(s);
                mc.setScreen(new GalaxyMapScreen(chart));
                if (mc.screen instanceof GalaxyMapScreen m) {
                    m.devShow(true, Galaxies.devLast(), 0);
                    m.devCard();
                }
            }
            case 34 -> {
                if (mc.screen instanceof GalaxyMapScreen m && !m.devReady() && waited++ < 1200) ticks--;
            }
            case 40 -> DevShots.shot(mc, "star-" + (at + 1) + "-" + s.name);
            case 44 -> {
                at++;
                ticks = 0;
                waited = 0;
            }
            default -> {}
        }
        return false;
    }

    /** The made-up map, with how the town stands with whoever holds its last star written over it. */
    private static CompoundTag chart(Shot s) {
        CompoundTag t = Galaxies.devChart(true), galaxy = t.getCompound("Galaxy"), empires = t.getCompound("Empires");
        int star = galaxy.getInt("At");
        if (!s.here) galaxy.putInt("At", 2);
        var held = StarChart.read(galaxy.getByteArray("Stars")).stream().filter(r -> r.address() == star).findFirst().orElseThrow();
        empires.putInt("Ships", s.ships);
        empires.putInt("Stars", 3);
        CompoundTag force = new CompoundTag(), people = new CompoundTag();
        force.putInt("" + star, s.beaten);
        people.putInt("" + star, 40);
        empires.put("Force", force);
        empires.put("People", people);
        if (s.people) {
            galaxy.putByteArray("Stars", StarChart.write(StarChart.read(galaxy.getByteArray("Stars")).stream().map(r -> r.address() == star ? new StarChart.Row(r.address(), r.x(), r.y(), r.kind(), r.role(), r.name(), "", r.link(), r.worlds(), r.giants(), r.by(), r.day(), true, r.sick(), r.gone()) : r).toList()));
            return t;
        }
        CompoundTag e = empires.getCompound("Empires").getCompound(held.holder());
        e.putBoolean("Met", true);
        e.putInt("Meter", s.meter);
        e.putString("Stance", s.stance);
        e.putInt("Trade", s.trade);
        e.putBoolean("Route", true);
        e.putInt("TradeDay", 6);
        e.putInt("Influence", s.influence);
        e.putInt("InfluenceDay", 10);
        e.putString("Craves", "emberpepper");
        e.putInt("Home", -1);
        ListTag fleet = new ListTag();
        List<ShipLayout> yard = Yards.offers(42, held.holder(), dev.primordia.core.voyage.ship.Makers.ids().getFirst(), e.getInt("Colour"));
        fleet.add(StringTag.valueOf(yard.getLast().encode()));
        fleet.add(StringTag.valueOf(yard.getFirst().encode()));
        e.put("Fleet", fleet);
        return t;
    }
}
