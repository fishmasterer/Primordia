package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.voyage.Hull;
import dev.primordia.core.voyage.ship.Inside;
import dev.primordia.core.voyage.ship.PowerSystem;
import dev.primordia.core.voyage.ship.RoomKind;
import dev.primordia.core.voyage.ship.Rooms;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.ShipTools;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** {@code -Pshots=lived}: a lived-in ship's rooms: each wall screen and station, things on tables, a locker open, someone on a bench, and who may open the hold. */
final class LivedShots {
    private LivedShots() {}

    private static final int EACH = 30;

    private record View(String name, Vec3 eye, float yaw, float pitch) {}

    private static List<View> views;
    private static ShipEntity ship;
    private static BlockPos couch, locker;

    static void tick(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        mc.getToasts().clear();
        var me = mc.player.getUUID();
        if (tick == 40) server.execute(() -> {
            try {
                build(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException | AssertionError e) {
                LogUtils.getLogger().error("Shots: no ship to live in", e);
            }
        });
        if (tick < 130 || views == null) return;
        int n = (tick - 130) / EACH, t = (tick - 130) % EACH;
        if (n < views.size()) {
            View v = views.get(n);
            mc.options.hideGui = true;
            if (t == 0) server.execute(() -> server.getPlayerList().getPlayer(me).teleportTo(server.getLevel(Interiors.KEY), v.eye.x, v.eye.y - mc.player.getEyeHeight(), v.eye.z, v.yaw, v.pitch));
            if (t == EACH - 4) DevShots.shot(mc, "lived-" + v.name);
            return;
        }
        int at = tick - 130 - views.size() * EACH;
        if (at == 1) server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(me);
            p.setGameMode(GameType.SURVIVAL);
            Vec3 by = Vec3.atBottomCenterOf(couch);
            p.teleportTo(p.serverLevel(), by.x, by.y + 0.5, by.z, 0, 10);
            use(p, couch);
        });
        if (at == 10) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        if (at == 30) DevShots.shot(mc, "lived-bench");
        if (at == 31) {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            mc.options.hideGui = false;
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayer(me);
                p.stopRiding();
                if (locker != null) use(p, locker);
            });
        }
        if (at == 45) DevShots.shot(mc, "lived-locker");
        if (at == 46) mc.player.closeContainer();
        if (at == 60) mc.stop();
    }

    private static void use(ServerPlayer p, BlockPos at) {
        var s = p.serverLevel().getBlockState(at);
        var face = s.hasProperty(Interiors.PanelBlock.FACING) ? s.getValue(Interiors.PanelBlock.FACING) : net.minecraft.core.Direction.UP;
        s.useWithoutItem(p.serverLevel(), p, new BlockHitResult(Vec3.atCenterOf(at), face, at, false));
    }

    private static void build(ServerPlayer p) {
        ShipLayout l = ShipLayout.starter(Hull.DART);
        for (String m : new String[]{"dome_store", "dome_quarters", "dome_galley", "iron_lab", "iron_engine_room", "dome_sick_bay"}) l = with(l, m);
        l = l.withName("Curlew");
        ship = ShipTools.forTestsShip(p, p.server.overworld(), p.blockPosition().offset(6, 0, 6), l);
        int k = 0;
        for (String id : new String[]{"primordia:frostclove", "primordia:moonsalt", "primordia:rimeglass", "minecraft:iron_ingot", "minecraft:bread", "minecraft:cooked_beef"})
            ship.bay().setItem(k++, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)), 12 + k * 7));
        p.setHealth(p.getMaxHealth() * 0.6f);
        ship.knock(PowerSystem.ENGINES);
        if (!Interiors.enter(p, ship)) throw new IllegalStateException("Not let in");
        int plot = Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().plot();
        var store = Voyage.Data.get(p.server).rooms(plot);
        store.arrived("Hush", 0x9AA0B0, 0);
        store.arrived("Selke", 0x3C82AA, 3);
        store.arrived("Brumal", 0xC8DCEC, 6);
        p.setGameMode(GameType.SPECTATOR);
        Rooms.Shell shell = Rooms.of(l);
        Rooms.Corner c = Rooms.corner(plot);
        java.util.function.Function<Rooms.Spot, BlockPos> at = s -> new BlockPos(c.x() + s.x(), c.y() + s.y(), c.z() + s.z());
        List<View> out = new ArrayList<>();
        for (Inside.Detail d : Inside.Detail.values()) {
            if (!d.live() && d != Inside.Detail.SHELF && d != Inside.Detail.PICTURE) continue;
            var on = shell.looks().entrySet().stream().filter(e -> e.getValue().detail() == d && e.getValue().style() != Inside.PLAIN || e.getValue().detail() == d && d.live()).toList();
            if (on.isEmpty()) continue;
            Vec3 mid = Vec3.ZERO;
            int many = d.live() ? on.size() : 1;
            for (int i = 0; i < many; i++) mid = mid.add(Vec3.atCenterOf(at.apply(on.get(i).getKey())).scale(1.0 / many));
            var f = on.get(0).getValue().facing();
            out.add(look(d.id, mid, new Vec3(f.x * 2.4 + f.z * 0.7, 0.15, f.z * 2.4 - f.x * 0.7)));
        }
        for (Rooms.Piece piece : new Rooms.Piece[]{Rooms.Piece.STUDY_BENCH, Rooms.Piece.MEDIC, Rooms.Piece.ENGINE_BOARD, Rooms.Piece.SCREENS}) shell.all(piece).stream().findFirst().ifPresent(s -> {
            var to = shell.facing().get(s); // where its back is
            out.add(look(piece.name().toLowerCase(java.util.Locale.ROOT), Vec3.atCenterOf(at.apply(s)).add(0, 0.2, 0), new Vec3(-to.x * 1.5, 0.75, -to.z * 1.5)));
        });
        ItemStack[] things = {new ItemStack(Items.CAKE), new ItemStack(Items.RABBIT_STEW), new ItemStack(Items.LANTERN), new ItemStack(Items.BREAD), new ItemStack(Items.APPLE)};
        List<Rooms.Spot> tops = new ArrayList<>(shell.all(Rooms.Piece.TABLE));
        tops.addAll(shell.all(Rooms.Piece.COUNTER));
        for (int i = 0; i < tops.size(); i++) {
            BlockPos b = at.apply(tops.get(i));
            p.serverLevel().getBlockState(b).useItemOn(things[i % things.length].copy(), p.serverLevel(), p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(b), net.minecraft.core.Direction.UP, b, false));
        }
        Rooms.Spot table = tops.getFirst();
        out.add(look("table", Vec3.atCenterOf(at.apply(table)).add(0, 0.5, 0), new Vec3(1.6, 1.1, 1.6)));
        out.add(look("galley", Vec3.atCenterOf(at.apply(table)), new Vec3(-1.5, 1.4, -2.2)));
        couch = shell.all(Rooms.Piece.COUCH).stream().findFirst().map(at).orElse(null);
        locker = shell.looks().entrySet().stream().filter(e -> e.getValue().detail() == Inside.Detail.LOCKER && e.getValue().style() != Inside.PLAIN)
                .filter(e -> shell.at(e.getKey().x(), e.getKey().y(), e.getKey().z()) == Rooms.Piece.WALL && shell.kind(e.getKey().x() + e.getValue().facing().x, e.getKey().y(), e.getKey().z() + e.getValue().facing().z).filter(r -> r == RoomKind.GALLEY).isPresent())
                .findFirst().map(e -> at.apply(e.getKey())).orElse(null);
        views = out;
    }

    private static View look(String name, Vec3 at, Vec3 from) {
        Vec3 eye = at.add(from), to = at.subtract(eye);
        return new View(name, eye, (float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))));
    }

    private static ShipLayout with(ShipLayout d, String module) {
        int rooms = Rooms.of(d).rooms();
        for (int y = 0; y < ShipClass.C.high; y++) for (int z = 0; z < ShipClass.C.length; z++) for (int x = 0; x < ShipClass.C.wide; x++) {
            if (d.at(x, y, z).isPresent()) continue;
            ShipLayout more = d.place(new ShipLayout.Placed(module, x, y, z));
            if (more.modules().size() > d.modules().size() && Rooms.of(more).rooms() > rooms) return more;
        }
        throw new IllegalStateException("Nowhere for a " + module);
    }
}
