package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.tidepool.SwimParts;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.tidepool.TidePool;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * {@code -Pshots=touch}: the game played by a phone's fingers over the phone's own line (docs/phone.md), in the world and on the screens that a finger means
 * something of its own on. Each thing it tries is one line in the log, "TOUCH ok" or "TOUCH WRONG", and most are a picture as well.
 */
final class TouchShots {
    private TouchShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final int PORT = Integer.getInteger("primordia.phone", 0);

    private record Step(int after, Runnable does) {}

    private static final List<Step> steps = new ArrayList<>();
    private static int next, waited, wrong;
    private static PrintWriter out;
    private static Socket line;
    private static volatile String hello = "", state = "";
    private static final List<String> dug = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static double from;

    static void tick(Minecraft mc, int tick) {
        if (mc.getSingleplayerServer() == null) return;
        if (steps.isEmpty()) plan(mc);
        if (++waited < steps.get(next).after()) return;
        waited = 0;
        try {
            steps.get(next).does().run();
        } catch (RuntimeException broken) { // the rest is still worth trying
            wrong++;
            LOG.error("TOUCH WRONG: step {} threw", next, broken);
        }
        if (++next < steps.size()) return;
        LOG.info("TOUCH over: {} wrong", wrong);
        mc.stop();
    }

    // ---- what a phone does ------------------------------------------------------------------------------------------

    private static void step(int wait, Runnable does) { steps.add(new Step(wait, does)); }

    private static void say(String line) { out.println(line); }

    private static void ptr(String p, double x, double y, int b) { say("{\"t\":\"ptr\",\"p\":\"" + p + "\",\"x\":" + x + ",\"y\":" + y + ",\"b\":" + b + "}"); }

    private static void key(String id, boolean down) { say("{\"t\":\"key\",\"id\":\"" + id + "\",\"down\":" + down + "}"); }

    /** Where a finger goes, worked out when it does: a place as fractions of the picture, or null for nowhere. */
    private interface Spot extends Supplier<double[]> {}

    private static Spot at(double x, double y) { return () -> new double[] {x, y}; }

    private static double[] gui(double x, double y) {
        var w = Minecraft.getInstance().getWindow();
        return new double[] {x / w.getGuiScaledWidth(), y / w.getGuiScaledHeight()};
    }

    private static double[] on(Spot s) {
        double[] at = s.get();
        if (at == null) throw new IllegalStateException("nothing there to touch");
        return at;
    }

    private static final double[] finger = new double[2];

    private static void tap(Spot s) {
        step(8, () -> {
            double[] p = on(s);
            finger[0] = p[0];
            finger[1] = p[1];
            ptr("down", p[0], p[1], 0);
        });
        step(1, () -> ptr("up", finger[0], finger[1], 0));
    }

    private static boolean blew;

    /** A long press, as the phone sends it on a screen. */
    private static void hold(Spot s) {
        step(8, () -> {
            double[] p = on(s);
            finger[0] = p[0];
            finger[1] = p[1];
            ptr("down", p[0], p[1], 0);
        });
        step(9, () -> {
            ptr("cancel", finger[0], finger[1], 0);
            ptr("down", finger[0], finger[1], 1);
            ptr("up", finger[0], finger[1], 1);
        });
    }

    private static void drag(Spot s, Spot to) {
        double[] end = new double[2];
        step(8, () -> {
            double[] p = on(s), q = on(to);
            finger[0] = p[0];
            finger[1] = p[1];
            end[0] = q[0];
            end[1] = q[1];
            ptr("down", p[0], p[1], 0);
        });
        for (int i = 1; i <= 8; i++) {
            double k = i / 8.0;
            step(1, () -> ptr("move", finger[0] + (end[0] - finger[0]) * k, finger[1] + (end[1] - finger[1]) * k, 0));
        }
        step(1, () -> ptr("up", end[0], end[1], 0));
    }

    private static void press(String id) {
        step(8, () -> key(id, true));
        step(1, () -> key(id, false));
    }

    // ---- what came of it --------------------------------------------------------------------------------------------

    private static void check(String what, BooleanSupplier so) {
        step(10, () -> {
            boolean ok = so.getAsBoolean();
            if (!ok) wrong++;
            LOG.info("TOUCH {}: {}", ok ? "ok" : "WRONG", what);
        });
    }

    private static void shot(Minecraft mc, String name) {
        step(12, () -> {
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(true);
        });
        step(2, () -> DevShots.shot(mc, "touch-" + name));
    }

    private static void close(Minecraft mc) {
        step(6, () -> {
            mc.setScreen(null);
            mc.gameRenderer.shutdownEffect();
        });
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> does) {
        step(4, () -> mc.getSingleplayerServer().execute(() -> does.accept(mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()))));
    }

    private static <T extends Screen> T screen(Class<T> type) {
        Screen s = Minecraft.getInstance().screen;
        if (!type.isInstance(s)) throw new IllegalStateException("the screen is " + s);
        return type.cast(s);
    }

    /** The middle of the button that says so. */
    private static Spot button(String word) {
        return () -> {
            for (var l : Minecraft.getInstance().screen.children())
                if (l instanceof AbstractWidget w && w.visible && w.getMessage().getString().contains(word)) return gui(w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
            return null;
        };
    }

    private static Spot slot(int i) {
        return () -> {
            AbstractContainerScreen<?> s = screen(AbstractContainerScreen.class);
            var to = s.getMenu().slots.get(i);
            return gui(s.getGuiLeft() + to.x + 8, s.getGuiTop() + to.y + 8);
        };
    }

    /** Where something in the world is on the picture. */
    private static Spot place(Supplier<Vec3> what) {
        return () -> {
            Vec3 p = what.get().subtract(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
            Vector3f v = new Matrix4f(WorldTouch.back).invert().transformProject(new Vector3f((float) p.x, (float) p.y, (float) p.z));
            return new double[] {(v.x + 1) / 2, (1 - v.y) / 2};
        };
    }

    // ---- the plan ---------------------------------------------------------------------------------------------------

    private static final BlockPos FEET = new BlockPos(0, -60, 0), BLOCK = new BlockPos(1, -60, 3), CHEST = new BlockPos(-1, -60, 3);

    private static void plan(Minecraft mc) {
        step(40, () -> {
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getWindow().setWindowed(1280, 720);
            mc.resizeDisplay();
        });
        step(10, () -> {
            try {
                Socket s = new Socket(InetAddress.getLoopbackAddress(), PORT);
                line = s;
                out = new PrintWriter(s.getOutputStream(), true, StandardCharsets.UTF_8);
                var in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                Thread t = new Thread(() -> {
                    try {
                        for (String l; (l = in.readLine()) != null; ) if (l.contains("\"t\":\"hello\"")) hello = l; else if (l.contains("\"t\":\"dig\"")) dug.add(l); else state = l;
                    } catch (IOException over) {
                        LOG.info("TOUCH: the line is shut");
                    }
                }, "touch shots");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            say("{\"t\":\"hello\",\"v\":1}");
            say("{\"t\":\"view\",\"gui\":3,\"scheme\":\"tap\"}");
        });
        check("the hello says what the game can do", () -> hello.contains("world_ptr") && hello.contains("scheme"));
        check("the picture has the phone's scale", () -> mc.getWindow().getGuiScale() == 3 && state.contains("\"kind\":\"world\""));

        world(mc);
        chest(mc);
        menus(mc);
        editors(mc);
        creature(mc);
        maps(mc);
        spawnling(mc);
        gone(mc);
    }

    private static void world(Minecraft mc) {
        server(mc, p -> {
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            p.getInventory().clearContent();
            p.getInventory().add(new ItemStack(Items.DIRT, 16));
            p.teleportTo(p.serverLevel(), 0.5, -60, 0.5, 0, 25);
        });
        step(30, () -> {});
        shot(mc, "01-world");
        step(6, () -> say("{\"t\":\"press\",\"code\":256}"));
        check("the pause menu has a button for the coordinates", () -> mc.screen != null && mc.screen.children().stream().anyMatch(c -> c instanceof net.minecraft.client.gui.components.Button b && b.getMessage().getString().startsWith("(")));
        shot(mc, "01b-pause");
        step(1, () -> dev.primordia.neoforge.PrimordiaClientConfig.PHONE_COORDS.set(true));
        close(mc);
        shot(mc, "01c-compass-with-coordinates");
        step(1, () -> dev.primordia.neoforge.PrimordiaClientConfig.PHONE_COORDS.set(false));
        tap(place(() -> new Vec3(1.5, -60.0, 3.5)));
        check("a tap places a block under the finger", () -> mc.level.getBlockState(BLOCK).is(Blocks.DIRT));
        check("the view did not turn for it", () -> Math.abs(mc.player.getYRot()) < 0.5 && Math.abs(mc.player.getXRot() - 25) < 0.5);
        step(8, () -> {
            double[] p = on(place(() -> new Vec3(1.5, -59.5, 3.1)));
            finger[0] = p[0];
            finger[1] = p[1];
            ptr("down", p[0], p[1], 0);
        });
        step(12, () -> DevShots.shot(mc, "touch-02-breaking"));
        step(60, () -> ptr("up", finger[0], finger[1], 0));
        check("a held finger breaks it", () -> mc.level.getBlockState(BLOCK).isAir());
        check("nothing is held after", () -> !mc.options.keyAttack.isDown());
        step(1, () -> dug.clear());
        step(1, () -> {
            double[] p = on(place(() -> new Vec3(1.5, -61.0, 3.1)));
            finger[0] = p[0];
            finger[1] = p[1];
            say("{\"t\":\"ptr\",\"p\":\"down\",\"x\":" + p[0] + ",\"y\":" + p[1] + ",\"b\":0,\"held\":true}");
        });
        step(60, () -> ptr("up", finger[0], finger[1], 0));
        check("the phone is told how the breaking goes", () -> dug.size() > 3 && dug.stream().anyMatch(l -> l.contains("\"p\":1.0")) && dug.getLast().contains("\"p\":0.0"));
        server(mc, p -> {
            p.getInventory().clearContent();
            var pig = EntityType.PIG.create(p.serverLevel());
            pig.setNoAi(true);
            pig.moveTo(1.5, -60, 2.8, 180, 0);
            p.serverLevel().addFreshEntity(pig);
        });
        step(20, () -> {});
        tap(place(() -> pig(mc).position().add(0, 0.45, 0)));
        check("a tap hits a creature", () -> pig(mc).hurtTime > 0 || pig(mc).getHealth() < pig(mc).getMaxHealth());
        step(20, () -> from = pig(mc).getHealth());
        rest(place(() -> pig(mc).position().add(0, 0.45, 0)), 12);
        check("a held finger doesn't", () -> pig(mc).getHealth() >= from);
        server(mc, p -> {
            p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Pig.class, new AABB(FEET).inflate(12)).forEach(g -> g.equipSaddle(new ItemStack(Items.SADDLE), null));
        });
        step(10, () -> {});
        rest(place(() -> pig(mc).position().add(0, 0.45, 0)), 12);
        check("but climbs on one with a saddle", () -> mc.player.getVehicle() == pig(mc));
        server(mc, p -> {
            p.stopRiding();
            p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Pig.class, new AABB(FEET).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
            p.teleportTo(p.serverLevel(), 0.5, -60, 0.5, 0, 25);
            var wolf = EntityType.WOLF.create(p.serverLevel());
            wolf.setNoAi(true);
            wolf.tame(p);
            wolf.moveTo(1.5, -60, 2.8, 180, 0);
            p.serverLevel().addFreshEntity(wolf);
        });
        step(20, () -> from = wolf(mc).getHealth());
        tap(place(() -> wolf(mc).position().add(0, 0.45, 0)));
        check("a tap never hurts your own", () -> wolf(mc).getHealth() >= from && !sits(mc));
        rest(place(() -> wolf(mc).position().add(0, 0.45, 0)), 40);
        check("a hold tells it to sit, once", () -> wolf(mc).getHealth() >= from && sits(mc));
        server(mc, p -> {
            p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.Wolf.class, new AABB(FEET).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
            p.serverLevel().setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
            p.getInventory().clearContent();
            p.getInventory().setItem(p.getInventory().selected, new ItemStack(Items.BREAD, 4));
            p.getFoodData().setFoodLevel(15);
        });
        step(20, () -> {});
        rest(place(() -> new Vec3(-0.5, -59.6, 3.1)), 45);
        check("a hold eats, even at a chest", () -> mc.screen == null && mc.player.getMainHandItem().getCount() < 4);
        server(mc, p -> {
            p.getFoodData().setFoodLevel(20);
            p.serverLevel().setBlock(CHEST, Blocks.DIRT.defaultBlockState(), 3);
        });
        step(20, () -> {});
        rest(place(() -> new Vec3(-0.5, -59.6, 3.1)), 60);
        check("with nothing to eat for the full, it breaks the block", () -> mc.level.getBlockState(CHEST).isAir());
        server(mc, p -> {
            p.getInventory().clearContent();
            p.serverLevel().setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
            p.serverLevel().setBlock(CHEST.north(), Blocks.SHORT_GRASS.defaultBlockState(), 2);
        });
        step(20, () -> {});
        tap(place(() -> new Vec3(-0.5, -59.3, 2.6))); // the grass's upper part: lower, the finger points at the ground before the chest
        check("a tap on grass opens the chest behind it", () -> mc.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen);
        step(4, () -> { if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer(); });
        server(mc, p -> {
            p.serverLevel().setBlock(CHEST.north(), Blocks.AIR.defaultBlockState(), 3);
            var pet = dev.primordia.neoforge.Primordia.CREATURE.get().create(p.serverLevel());
            pet.setGenome(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(p.getUUID()));
            pet.setNoAi(true);
            pet.tame(p);
            pet.moveTo(CHEST.north().getBottomCenter());
            p.serverLevel().addFreshEntity(pet);
        });
        step(20, () -> {});
        tap(place(() -> new Vec3(-0.5, -59.6, 2.6)));
        check("a tap on your own companion opens the chest behind it", () -> mc.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen);
        step(4, () -> { if (mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer(); });
        server(mc, p -> {
            p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, new AABB(CHEST).inflate(3), c -> c.isOwnedBy(p)).forEach(net.minecraft.world.entity.Entity::discard);
            p.serverLevel().setBlock(CHEST, Blocks.AIR.defaultBlockState(), 3);
        });
        for (boolean hold : new boolean[] {false, true}) {
            server(mc, p -> {
                p.getInventory().setItem(p.getInventory().selected, new ItemStack(dev.primordia.neoforge.Primordia.BONE_WHISTLE.get()));
                p.getCooldowns().removeCooldown(dev.primordia.neoforge.Primordia.BONE_WHISTLE.get());
            });
            step(20, () -> {});
            Spot far = place(() -> new Vec3(3.5, -60, 9.5)); // out of reach, and to the side
            if (hold) rest(far, 6);
            else tap(far);
            step(4, () -> blew = mc.player.getCooldowns().isOnCooldown(dev.primordia.neoforge.Primordia.BONE_WHISTLE.get())); // it rests for half a second
            check(hold ? "a hold blows the whistle" : "a tap blows the whistle", () -> blew);
        }
        server(mc, p -> p.getInventory().clearContent());
        step(8, () -> {
            double[] p = {0.7, 0.4};
            ptr("down", p[0], p[1], 0);
        });
        step(1, () -> ptr("cancel", 0.7, 0.4, 0));
        step(1, () -> say("{\"t\":\"look\",\"dx\":20,\"dy\":0}"));
        check("a drag looks round", () -> Math.abs(mc.player.getYRot() - 20) < 0.5);
        server(mc, p -> p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(FEET).inflate(12), e -> e != p).forEach(net.minecraft.world.entity.Entity::discard));
    }

    /** A finger that stays, for so many ticks. */
    private static void rest(Spot s, int ticks) {
        step(8, () -> {
            double[] p = on(s);
            finger[0] = p[0];
            finger[1] = p[1];
            say("{\"t\":\"ptr\",\"p\":\"down\",\"x\":" + p[0] + ",\"y\":" + p[1] + ",\"b\":0,\"held\":true}");
        });
        step(ticks, () -> ptr("up", finger[0], finger[1], 0));
    }

    /** Whether the wolf was told to sit: only the server knows, as without a mind of its own it never takes the pose. */
    private static boolean sits(Minecraft mc) {
        return mc.getSingleplayerServer().getLevel(mc.level.dimension()).getEntity(wolf(mc).getId()) instanceof net.minecraft.world.entity.animal.Wolf w && w.isOrderedToSit();
    }

    private static net.minecraft.world.entity.animal.Wolf wolf(Minecraft mc) {
        return mc.level.getEntitiesOfClass(net.minecraft.world.entity.animal.Wolf.class, new AABB(FEET).inflate(12)).getFirst();
    }

    private static LivingEntity pig(Minecraft mc) {
        return mc.level.getEntitiesOfClass(net.minecraft.world.entity.animal.Pig.class, new AABB(FEET).inflate(12)).getFirst();
    }

    private static void chest(Minecraft mc) {
        server(mc, p -> {
            p.serverLevel().setBlock(CHEST, Blocks.CHEST.defaultBlockState(), 3);
            if (p.serverLevel().getBlockEntity(CHEST) instanceof ChestBlockEntity c) {
                c.setItem(0, new ItemStack(Items.APPLE, 12));
                c.setItem(1, new ItemStack(Items.IRON_INGOT, 5));
            }
            p.teleportTo(p.serverLevel(), 0.5, -60, 0.5, 0, 25);
        });
        step(20, () -> {});
        tap(place(() -> new Vec3(-0.5, -59.6, 3.1)));
        check("a tap opens a chest", () -> mc.screen instanceof AbstractContainerScreen<?>);
        hold(slot(0));
        shot(mc, "03-chest-held");
        step(1, () -> {
            var c = screen(AbstractContainerScreen.class).getMenu();
            if (!c.getCarried().isEmpty()) LOG.info("TOUCH: a hold takes {}", c.getCarried());
        });
        tap(slot(0)); // puts back or takes up what the hold left
        step(8, () -> {
            AbstractContainerScreen<?> s = screen(AbstractContainerScreen.class);
            if (!s.getMenu().getCarried().isEmpty()) LOG.info("TOUCH: carried {}", s.getMenu().getCarried());
        });
        close(mc);
        tap(place(() -> new Vec3(-0.5, -59.6, 3.1)));
        drag(slot(1), slot(4));
        check("a drag carries a stack to another slot", () -> menu(4).is(Items.IRON_INGOT) && menu(1).isEmpty() && screen(AbstractContainerScreen.class).getMenu().getCarried().isEmpty());
        step(10, () -> {
            double[] p = on(slot(4));
            ptr("down", p[0], p[1], 0);
        });
        step(1, () -> ptr("up", on(slot(4))[0], on(slot(4))[1], 0));
        step(1, () -> ptr("down", on(slot(4))[0], on(slot(4))[1], 0));
        step(1, () -> ptr("up", on(slot(4))[0], on(slot(4))[1], 0));
        check("two quick taps send it across", () -> menu(4).isEmpty() && screen(AbstractContainerScreen.class).getMenu().getCarried().isEmpty()
                && mc.player.getInventory().countItem(Items.IRON_INGOT) == 5);
        shot(mc, "04-chest");
        close(mc);
    }

    private static ItemStack menu(int i) { return screen(AbstractContainerScreen.class).getMenu().slots.get(i) instanceof net.minecraft.world.inventory.Slot s ? s.getItem() : ItemStack.EMPTY; }

    private static void menus(Minecraft mc) {
        press("key.primordia.journal");
        shot(mc, "05-journal");
        check("the Journal's button opens it", () -> mc.screen instanceof JournalScreen);
        check("and the phone is told where its tabs are", () -> state.contains("\"busy\":[["));
        drag(at(0.7, 0.7), at(0.7, 0.3));
        shot(mc, "06-journal-swiped");
        close(mc);
        press("key.primordia.actions");
        check("a quick tap leaves the wheel open", () -> mc.screen instanceof ActionWheelScreen);
        shot(mc, "07-wheel");
        tap(at(0.5, 0.25));
        shot(mc, "08-wheel-tapped");
        check("a tap picks from the wheel", () -> !(mc.screen instanceof ActionWheelScreen));
        close(mc);
        server(mc, p -> p.getInventory().setItem(p.getInventory().selected, new ItemStack(dev.primordia.neoforge.Primordia.BONE_WHISTLE.get())));
        step(20, () -> {});
        press("key.primordia.actions");
        shot(mc, "07-wheel-whistle");
        step(2, () -> ActionWheelScreen.run(ActionWheelScreen.Action.ORDERS));
        check("its Orders opens the order wheel", () -> mc.screen instanceof WhistleOrdersScreen || mc.screen instanceof TownWheelScreen);
        close(mc);
        server(mc, p -> p.getInventory().setItem(p.getInventory().selected, ItemStack.EMPTY));
        step(20, () -> {});
        step(8, () -> key("key.primordia.actions", true));
        step(6, () -> ptr("down", 0.5, 0.5, 0));
        step(1, () -> ptr("move", 0.55, 0.45, 0));
        step(1, () -> ptr("move", 0.5, 0.28, 0));
        shot(mc, "09-wheel-slid");
        step(1, () -> {
            ptr("up", 0.5, 0.28, 0);
            key("key.primordia.actions", false);
        });
        check("letting go picks what the finger slid to", () -> !(mc.screen instanceof ActionWheelScreen));
        close(mc);
        for (String k : List.of("skills", "party", "team", "test_menu")) {
            press("key.primordia." + k);
            shot(mc, "10-" + k);
            close(mc);
        }
        press("key.inventory");
        shot(mc, "11-inventory");
        close(mc);
        step(4, () -> {
            from = mc.options.fov().get();
            mc.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(null, mc.options));
        });
        drag(button("FOV"), () -> {
            double[] p = on(button("FOV"));
            return new double[] {p[0] + 0.12, p[1]};
        });
        check("a drag moves a slider", () -> mc.options.fov().get() != from);
        step(1, () -> mc.options.fov().set((int) from));
        shot(mc, "12-options");
        close(mc);
        step(1, () -> mc.setScreen(new CampScreen(new dev.primordia.neoforge.network.OpenTotemPayload(BlockPos.ZERO, true,
                "Bramble Tribe", "", "Social", "Rally", 140, 0, 0, 0, 6, 12, 80, 200, false, 0, 1L, true, 20,
                List.of(new dev.primordia.neoforge.network.OpenTotemPayload.Member("Bramble", true, 20, 20)), dev.primordia.neoforge.network.OpenTotemPayload.Card.NONE, 95, 0, false,
                new dev.primordia.neoforge.network.TribeHudPayload.Powers("seas_bounty", true, "wild_kin", false)), dev.primordia.core.tribe.CampShots.Page.CAMP)));
        shot(mc, "13-camp");
        close(mc);
    }

    /** The middle of a module of the ship on the picture, looked for as a finger would: a place where that module is what is there. */
    private static Spot module(int nth) {
        return () -> {
            ShipEditorScreen s = screen(ShipEditorScreen.class);
            java.util.Map<ShipLayout.Placed, List<double[]>> seen = new java.util.LinkedHashMap<>();
            for (int y = 40; y < s.height - 70; y += 4) for (int x = 40; x < s.width - 40; x += 4)
                if (s.moduleAt(x, y) instanceof ShipLayout.Placed p && !Slides.covered(s, x, y)) seen.computeIfAbsent(p, k -> new ArrayList<>()).add(new double[] {x, y});
            var all = seen.values().stream().filter(l -> l.size() > 5).toList();
            if (all.size() <= nth) return null;
            double[] mid = all.get(nth).get(all.get(nth).size() / 2);
            return gui(mid[0], mid[1]);
        };
    }

    private static void editors(Minecraft mc) {
        var dart = ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).withName("Wayfarer");
        step(4, () -> mc.setScreen(new ShipBuilderScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(FEET, dart.encode(), List.of("outpost", "ring2"), 3,
                new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(1, 4, 0), DevShots.devYard()))));
        step(30, () -> from = screen(ShipEditorScreen.class).yaw);
        shot(mc, "14-shipyard");
        drag(() -> gui(mc.screen.width * 0.6, 50), () -> gui(mc.screen.width * 0.75, 55));
        check("a drag turns the ship", () -> Math.abs(screen(ShipEditorScreen.class).yaw - from) > 5);
        check("and picks nothing up", () -> screen(ShipEditorScreen.class).carried == null);
        tap(module(0));
        check("a tap picks a part", () -> screen(ShipEditorScreen.class).selected != null);
        shot(mc, "15-shipyard-picked");
        hold(module(1));
        check("a held finger picks one more", () -> screen(ShipEditorScreen.class).chosen.size() == 2);
        check("and takes nothing off", () -> screen(ShipEditorScreen.class).design.modules().size() == dart.modules().size());
        shot(mc, "16-shipyard-two");
        close(mc);

        step(4, () -> {
            var wagon = dev.primordia.core.civ.vehicle.VehicleDesign.framed(dev.primordia.core.civ.vehicle.VehicleStarter.WAGON_STARTER.layout(dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT));
            var open = new dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Open(FEET, wagon.encode(), List.of(), List.of(), true, List.of(), "", "", 0, "", List.of(),
                    dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Fleet.NONE, 2, dev.primordia.neoforge.civ.vehicle.WorkshopPayloads.Pad.NONE, true, false, 0, java.util.Optional.empty());
            mc.setScreen(new VehicleEditorScreen(open, wagon, null, null));
        });
        shot(mc, "17-workshop");
        tap(() -> gui(60 / dev.primordia.neoforge.client.ui.Fine.from(1), 50 / dev.primordia.neoforge.client.ui.Fine.from(1)));
        check("a tap on the bars shows the numbers", () -> ShipEditorScreen.numbers);
        shot(mc, "18-workshop-numbers");
        close(mc);
    }

    private static dev.primordia.neoforge.client.editor.EditorScreen body() { return screen(dev.primordia.neoforge.client.editor.EditorScreen.class); }

    private static Spot spot(int owner) {
        return () -> body().forTestsSpot(owner) instanceof double[] p ? gui(p[0], p[1]) : null;
    }

    private static Spot tile(int i) {
        return () -> gui(body().forTestsTile(i)[0], body().forTestsTile(i)[1]);
    }

    private static dev.primordia.core.genome.Genome draft;

    /** Notes the draft and the view, to be told from what they are after the next touch. */
    private static void note(int what) {
        step(6, () -> {
            draft = body().forTestsDraft();
            from = body().forTestsNow()[what];
        });
    }

    private static void creature(Minecraft mc) {
        step(4, () -> mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, EditorShots.sample())));
        step(30, () -> {});
        shot(mc, "25-creature");
        note(0);
        drag(spot(-2), () -> {
            double[] p = on(spot(-2));
            return new double[] {p[0] + 0.1, p[1]};
        });
        check("a drag beside the creature turns it", () -> Math.abs(body().forTestsNow()[0] - from) > 5 && body().forTestsDraft().equals(draft));
        note(0);
        drag(spot(0), () -> {
            double[] p = on(spot(0));
            return new double[] {p[0] + 0.08, p[1] + 0.02};
        });
        check("a drag moves a part", () -> !body().forTestsDraft().equals(draft) && body().forTestsDraft().parts().size() == draft.parts().size());
        shot(mc, "26-creature-part");
        note(1);
        drag(tile(4), tile(1));
        check("a swipe goes through the shelf and takes nothing", () -> body().forTestsNow()[1] > from && body().forTestsDraft().equals(draft));
        note(1);
        tap(tile(1));
        check("a tap on the shelf adds a part", () -> body().forTestsDraft().parts().size() > draft.parts().size());
        hold(tile(2));
        shot(mc, "27-creature-tile-held");
        note(1);
        drag(tile(1), spot(-1));
        check("a tile is dragged onto the body", () -> !body().forTestsDraft().equals(draft));
        step(4, () -> body().forTestsPen());
        step(20, () -> {
            from = body().forTestsNow()[2];
            ptr("down", 0.5, 0.45, 0);
        });
        for (int i = 1; i <= 6; i++) {
            double y = 0.45 - i * 0.03;
            step(1, () -> ptr("move", 0.5, y, 0));
        }
        step(20, () -> DevShots.shot(mc, "touch-28-creature-pen"));
        step(1, () -> ptr("up", 0.5, 0.27, 0));
        check("a finger walks it in the pen", () -> body().forTestsNow()[2] > from + 0.2);
        step(2, () -> from = body().forTestsNow()[2]);
        check("and it stops when the finger is lifted", () -> Math.abs(body().forTestsNow()[2] - from) < 0.3);
        close(mc);
    }

    private static void maps(Minecraft mc) {
        step(4, () -> {
            dev.primordia.neoforge.voyage.Galaxies.devContent();
            mc.setScreen(new GalaxyMapScreen(dev.primordia.neoforge.voyage.Galaxies.devChart(false)));
        });
        step(100, () -> {});
        shot(mc, "19-galaxy");
        drag(at(0.6, 0.5), at(0.4, 0.4));
        for (int i = 0; i < 6; i++) step(2, () -> say("{\"t\":\"scroll\",\"x\":0.5,\"y\":0.5,\"dx\":0,\"dy\":-1}"));
        step(60, () -> {});
        shot(mc, "20-galaxy-pinched");
        close(mc);
        step(4, () -> PlannerShots.open(4));
        shot(mc, "21-planner");
        drag(at(0.6, 0.5), at(0.45, 0.4));
        shot(mc, "22-planner-dragged");
        close(mc);
        step(10, () -> say("{\"t\":\"view\",\"gui\":3,\"scheme\":\"crosshair\"}"));
        shot(mc, "23-world-crosshair");
        press("key.primordia.stance");
        check("the buttons are renamed with the stance", () -> ClientForms.self().isEmpty() || state.contains("\"name\":\"Dance\""));
        press("key.primordia.stance");
    }

    /** The choice of a part by its tile, and the mark of a mate, in the pool of the Tide Pool's own pictures. */
    private static void spawnling(Minecraft mc) {
        server(mc, p -> {
            p.serverLevel().setDayTime(6000);
            p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            p.teleportTo(p.serverLevel(), PoolShots.AT.getX(), PoolShots.AT.getY() + 3, PoolShots.AT.getZ(), 0, 30);
        });
        step(40, () -> {});
        server(mc, p -> PoolShots.dig(p.serverLevel()));
        step(40, () -> {});
        server(mc, p -> {
            if (!TidePool.startInSea(p, PoolShots.AT)) throw new IllegalStateException("no pool to start in");
            PoolShots.grow(p, 1);
        });
        step(300, () -> say("{\"t\":\"view\",\"gui\":3,\"scheme\":\"crosshair\",\"card\":true}"));
        server(mc, p -> {
            TidePool.set(p, TidePool.data(p).withOffers(SwimParts.withOffer(SwimParts.withOffer(0, 1), 2)));
            TidePool.syncProgress(p);
        });
        step(20, () -> {});
        shot(mc, "29-two-parts");
        check("the phone is told where the two parts are", () -> TidePoolHud.tiles().length == 2 && state.contains("\"card\":[["));
        step(1, () -> from = ClientState.spawnling.offer());
        step(8, () -> ptr("down", tileOf(0)[0], tileOf(0)[1], 0));
        step(1, () -> ptr("move", 0.5, 0.9, 0));
        step(1, () -> ptr("up", 0.5, 0.9, 0));
        check("a finger that slides off a part chooses nothing", () -> ClientState.spawnling.offer() == from);
        tap(() -> tileOf(1));
        check("a tap on a part chooses it", () -> ClientState.spawnling.offer() != from);
        server(mc, p -> {
            TidePool.set(p, TidePool.data(p).withOffers(0));
            TidePool.syncProgress(p);
            // One ahead and to the side, as a call would bring it.
            var mate = dev.primordia.neoforge.tidepool.MicroSwimmer.createMate(p.serverLevel(), p.getEyePosition().add(1.5, 0.4, 6), dev.primordia.neoforge.form.Forms.genome(p).orElseThrow(), p);
            p.serverLevel().addFreshEntity(mate);
            dev.primordia.neoforge.tidepool.Mates.waitFor(p, mate);
        });
        step(20, () -> {});
        check("the game knows whose mate it is", () -> MateMark.mine(mc) != null);
        shot(mc, "30-mate-in-sight");
        step(4, () -> say("{\"t\":\"look\",\"dx\":130,\"dy\":0}"));
        shot(mc, "31-mate-out-of-sight");
        close(mc);
    }

    private static double[] tileOf(int i) {
        double[] t = TidePoolHud.tiles()[i];
        return new double[] {t[0] + t[2] / 2, t[1] + t[3] / 2};
    }

    private static void gone(Minecraft mc) {
        step(10, () -> say("{\"t\":\"move\",\"x\":0,\"y\":1}"));
        step(5, () -> {
            try {
                line.close();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        check("the game waits when the phone goes away", () -> mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen);
        shot(mc, "24-gone");
    }
}
