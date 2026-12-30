package dev.primordia.neoforge.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.primordia.core.phone.PhoneWire;
import dev.primordia.core.phone.PhoneWire.Msg;
import dev.primordia.neoforge.Primordia;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Playing from a phone (docs/phone.md). Started with {@code -Dprimordia.phone=<port>}, the game listens on this computer alone for
 * the app that streams its picture, and takes what the phone's thumbs do as the game's own doings: a stick is walking, a drag is
 * looking, a button is a key binding by name, and a finger on a screen is the pointer. It tells the phone which screen is up and what
 * the player is doing, so that the phone can show the buttons that fit. Without the property none of this exists.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class PhoneBridge {
    private PhoneBridge() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final String PROPERTY = "primordia.phone";
    /** The port, or 0 for no bridge. */
    private static final int PORT = port();
    private static final String TOKEN = System.getProperty(PROPERTY + ".token", "");
    /** A stick nobody has spoken for in this long is let go: the phone lost its signal with a thumb down. */
    private static final long MOVE_STALE_MS = 1000;

    private static final ConcurrentLinkedQueue<Runnable> inbox = new ConcurrentLinkedQueue<>();
    private static volatile Link link;
    private static boolean started;

    private static float moveX, moveY;
    private static boolean run;
    private static long moveAt;
    private static final Set<KeyMapping> held = new HashSet<>();
    private static Map<String, KeyMapping> byName;
    /** The right button of the pointer: two fingers that drag, or one held still. A single finger is {@link Touch}'s. */
    private static boolean rightDown, rightMoved;
    private static double pointerX, pointerY;
    /** Frames so far, the one a finger last came down in, and the screen of the last. */
    private static long frame, downAt = -1;
    private static Screen seen;
    private static String lastState = "";
    /** Where the screen has something to tap, on which screen, and how many ticks ago that was looked at. */
    private static JsonArray busy;
    private static Screen busyOn;
    private static int busyFor;
    private static final int BUSY_TICKS = 5;
    private static boolean away;

    public static boolean on() {
        return PORT > 0;
    }

    /** Whether a phone is playing now: hints then need not name keys nobody has. */
    public static boolean connected() {
        return link != null;
    }

    private static int port() {
        try {
            int p = Integer.parseInt(System.getProperty(PROPERTY, "0").trim());
            return p > 1023 && p < 65536 ? p : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---- the line to the streaming app ----

    private static void start() {
        started = true;
        Minecraft.getInstance().options.pauseOnLostFocus = false;
        Thread t = new Thread(() -> {
            try (ServerSocket server = new ServerSocket(PORT, 1, InetAddress.getLoopbackAddress())) {
                LOG.info("Phone bridge listening on 127.0.0.1:{}", PORT);
                while (true) {
                    Socket s = server.accept();
                    s.setTcpNoDelay(true);
                    Link next = new Link(s);
                    Link old = link;
                    link = next;
                    if (old != null) old.close();
                    next.open();
                }
            } catch (IOException e) {
                LOG.warn("Phone bridge could not listen on port {}: {}", PORT, e.toString());
            }
        }, "primordia-phone-accept");
        t.setDaemon(true);
        t.start();
    }

    /** One connection: a thread that reads lines into the inbox, and one that writes what the game says. */
    private static final class Link {
        private final Socket socket;
        private final LinkedBlockingQueue<String> out = new LinkedBlockingQueue<>(256);
        private volatile boolean greeted = TOKEN.isEmpty();

        Link(Socket socket) {
            this.socket = socket;
        }

        void open() {
            Thread r = new Thread(this::read, "primordia-phone-read");
            r.setDaemon(true);
            r.start();
            Thread w = new Thread(this::write, "primordia-phone-write");
            w.setDaemon(true);
            w.start();
            inbox.add(() -> greet(this));
        }

        private void read() {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder line = new StringBuilder();
                boolean over = false;
                for (int c; (c = in.read()) >= 0; ) {
                    if (c == '\n') {
                        if (!over) take(line.toString());
                        line.setLength(0);
                        over = false;
                    } else if (line.length() >= PhoneWire.MAX_LINE) {
                        over = true;
                    } else if (c != '\r') {
                        line.append((char) c);
                    }
                }
            } catch (IOException ignored) {
                // The app went away; closing says the rest.
            } finally {
                close();
            }
        }

        private void take(String line) {
            Msg m = PhoneWire.read(line).orElse(null);
            if (m == null) return;
            if (m instanceof PhoneWire.Hello h) {
                if (!greeted && same(h.token(), TOKEN)) greeted = true;
                if (greeted) inbox.add(() -> greet(this));
                return;
            }
            if (greeted) inbox.add(new Take(this, m));
        }

        private void write() {
            try {
                OutputStream o = socket.getOutputStream();
                while (!socket.isClosed()) {
                    o.write((out.take() + "\n").getBytes(StandardCharsets.UTF_8));
                    o.flush();
                }
            } catch (IOException | InterruptedException ignored) {
                // Closed.
            } finally {
                close();
            }
        }

        void say(String line) {
            if (!greeted) return;
            while (!out.offer(line)) out.poll();
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Already closed.
            }
            out.offer("");
            inbox.add(() -> {
                if (link == this) {
                    link = null;
                    letGo();
                    away(true);
                }
            });
        }
    }

    /** What a phone said, for the game's own thread. */
    private record Take(Link from, Msg said) implements Runnable {
        @Override
        public void run() {
            if (link == from) handle(said);
        }

        boolean lifts() {
            return said instanceof PhoneWire.Pointer p && p.phase() == PhoneWire.Phase.UP;
        }
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    // ---- the game's side, on its own thread ----

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Pre e) {
        if (PORT == 0) return;
        if (!started) start();
        frame++;
        Screen now = Minecraft.getInstance().screen;
        if (now != seen) {
            seen = now;
            if (now != null && link != null) Touch.opened(now);
        }
        // A finger lifted in the frame it came down in waits for the next, so that the screen has seen where it was.
        for (Runnable r; (r = inbox.peek()) != null && !(downAt == frame && r instanceof Take t && t.lifts()); ) {
            inbox.poll();
            r.run();
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Link l = link;
        if (PORT == 0 || l == null) return;
        if ((moveX != 0 || moveY != 0) && System.currentTimeMillis() - moveAt > MOVE_STALE_MS) stop();
        String now = state();
        if (!now.equals(lastState)) {
            lastState = now;
            l.say(now);
        }
    }

    @SubscribeEvent
    public static void joined(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingIn e) {
        if (PORT != 0 && away) net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.PhoneAwayPayload(true)); // it dropped out on the way in
    }

    /** The stick, laid over whatever the keys said this tick. */
    @SubscribeEvent
    public static void move(MovementInputUpdateEvent e) {
        if (moveX == 0 && moveY == 0) return;
        Input in = e.getInput();
        float slow = e.getEntity() instanceof net.minecraft.client.player.LocalPlayer p && p.isMovingSlowly() ? (float) Math.max(0, Math.min(1, e.getEntity().getAttributeValue(Attributes.SNEAKING_SPEED))) : 1;
        in.leftImpulse = -moveX * slow;
        in.forwardImpulse = moveY * slow;
        in.left = moveX < -0.3f;
        in.right = moveX > 0.3f;
        in.up = moveY > 0.3f;
        in.down = moveY < -0.3f;
    }

    private static void greet(Link l) {
        if (link != l || !l.greeted) return;
        Touch.card = false; // this phone says it itself
        WorldTouch.greet();
        JsonObject hello = new JsonObject();
        hello.addProperty("t", "hello");
        hello.addProperty("v", PhoneWire.VERSION);
        hello.addProperty("mod", ModList.get().getModContainerById(Primordia.MODID).map(c -> c.getModInfo().getVersion().toString()).orElse("?"));
        JsonArray keys = new JsonArray();
        for (KeyMapping k : Minecraft.getInstance().options.keyMappings) {
            JsonObject o = new JsonObject();
            o.addProperty("id", k.getName());
            o.addProperty("name", Touch.label(k));
            o.addProperty("cat", Component.translatable(k.getCategory()).getString());
            keys.add(o);
        }
        hello.add("keys", keys);
        JsonArray caps = new JsonArray();
        caps.add("world_ptr");
        caps.add("scheme");
        caps.add("buttons");
        caps.add("busy");
        caps.add("card");
        caps.add("dig");
        caps.add("hold_use");
        caps.add("away");
        hello.add("caps", caps);
        l.say(hello.toString());
        lastState = state();
        l.say(lastState);
        away(false);
    }

    /** Tells the phone how far the block under the finger is broken: 1 is broken, 0 is none. */
    static void dig(double share) {
        Link l = link;
        if (l != null) l.say("{\"t\":\"dig\",\"p\":" + share + "}");
    }

    /** Tells the server whether somebody is at this game: the shared world keeps those safe who aren't (phone.Resting). */
    private static void away(boolean now) {
        if (now == away) return;
        away = now;
        if (Minecraft.getInstance().getConnection() != null) net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.network.PhoneAwayPayload(now));
    }

    private static void handle(Msg m) {
        Minecraft mc = Minecraft.getInstance();
        switch (m) {
            case PhoneWire.Hello h -> {}
            case PhoneWire.Move v -> {
                moveX = v.x();
                moveY = v.y();
                moveAt = System.currentTimeMillis();
                if (run != (v.run() && !v.still())) {
                    run = v.run() && !v.still();
                    mc.options.keySprint.setDown(run);
                }
            }
            case PhoneWire.Look v -> {
                // Entity.turn takes the mouse's own units, 0.15 of a degree each.
                if (mc.player != null && mc.screen == null) mc.player.turn(v.dx() / 0.15, v.dy() / 0.15);
            }
            case PhoneWire.Key v -> key(mc, v);
            case PhoneWire.Pointer v -> pointer(mc, v);
            case PhoneWire.Scroll v -> scroll(mc, v);
            case PhoneWire.Text v -> {
                Screen s = mc.screen;
                if (s == null) return;
                for (int i = 0; i < v.text().length() && mc.screen == s; i++) {
                    char c = v.text().charAt(i);
                    Screen.wrapScreenError(() -> {
                        if (!ClientHooks.onScreenCharTypedPre(s, c, 0) && !s.charTyped(c, 0)) ClientHooks.onScreenCharTypedPost(s, c, 0);
                    }, "phone charTyped", s.getClass().getCanonicalName());
                }
            }
            case PhoneWire.Away v -> {
                if (v.on() && !away) letGo();
                away(v.on());
            }
            case PhoneWire.Press v -> press(mc, v.code(), v.mods());
            case PhoneWire.View v -> {
                if (v.scheme() != null) Touch.scheme = v.scheme();
                if (v.card()) Touch.card = true;
                if (v.gui() > 0 && mc.options.guiScale().get() != v.gui()) {
                    mc.options.guiScale().set(v.gui());
                    mc.resizeDisplay();
                }
            }
        }
    }

    private static void key(Minecraft mc, PhoneWire.Key v) {
        if (byName == null) {
            byName = new HashMap<>();
            for (KeyMapping k : mc.options.keyMappings) byName.put(k.getName(), k);
        }
        KeyMapping k = byName.get(v.id());
        if (k == null) return;
        if (mc.screen instanceof PadWheel w) {
            // The button that opened a wheel is let go: what the finger slid to is given. A quick tap leaves the wheel up, to be tapped.
            if (!v.down() && held.remove(k)) {
                k.setDown(false);
                w.touchLetGo();
            } else if (v.down()) mc.screen.onClose();
            return;
        }
        if (mc.screen != null) {
            // A screen is up: bindings are deaf, but the screen itself may know the key (the inventory's key shuts the inventory).
            InputConstants.Key bound = k.getKey();
            if (bound.getType() == InputConstants.Type.KEYSYM && bound.getValue() > 0) {
                if (v.down()) press(mc, bound.getValue(), 0);
            }
            if (!v.down() && held.remove(k)) k.setDown(false);
            return;
        }
        if (v.down()) {
            // A song hears its notes as they are played, not at the end of the tick.
            if (RhythmClient.active()) for (int i = 0; i < 3; i++) if (k == PlayerFormClient.ABILITY[i]) {
                RhythmClient.press(i, mc.level.getGameTime() + mc.getTimer().getGameTimeDeltaPartialTick(false));
                return;
            }
            held.add(k);
            k.setDown(true);
            k.clickCount++;
        } else {
            held.remove(k);
            k.setDown(false);
        }
    }

    private static void press(Minecraft mc, int code, int mods) {
        Screen s = mc.screen;
        if (s == null) {
            if (code == InputConstants.KEY_ESCAPE && mc.player != null) mc.pauseGame(false);
            return;
        }
        Screen.wrapScreenError(() -> {
            if (!ClientHooks.onScreenKeyPressedPre(s, code, 0, mods) && !s.keyPressed(code, 0, mods)) ClientHooks.onScreenKeyPressedPost(s, code, 0, mods);
        }, "phone keyPressed", s.getClass().getCanonicalName());
        if (mc.screen != s) return;
        Screen.wrapScreenError(() -> {
            if (!ClientHooks.onScreenKeyReleasedPre(s, code, 0, mods) && !s.keyReleased(code, 0, mods)) ClientHooks.onScreenKeyReleasedPost(s, code, 0, mods);
        }, "phone keyReleased", s.getClass().getCanonicalName());
    }

    /** A finger on the picture: in the world it touches what is there, and on a screen the pointer goes where it is. */
    private static void pointer(Minecraft mc, PhoneWire.Pointer v) {
        Screen s = mc.screen;
        Window w = mc.getWindow();
        double x = v.x() * w.getGuiScaledWidth(), y = v.y() * w.getGuiScaledHeight(), dx = x - pointerX, dy = y - pointerY;
        point(x, y);
        if (v.phase() == PhoneWire.Phase.DOWN) downAt = frame;
        if (s == null) {
            rightDown = false;
            if (v.button() == 0) WorldTouch.finger(v.phase(), v.x(), v.y(), v.held());
            return;
        }
        WorldTouch.stop();
        if (v.phase() != PhoneWire.Phase.DOWN && rightDown || v.phase() == PhoneWire.Phase.DOWN && v.button() == 1) right(s, v.phase(), x, y, dx, dy);
        else switch (v.phase()) {
            case DOWN -> Touch.down(s, x, y);
            case MOVE -> Touch.move(s, x, y);
            case UP -> Touch.up(s, x, y);
            case CANCEL -> Touch.cancel(s);
        }
    }

    /** Puts the pointer somewhere on the screen, in GUI pixels. The game reads it in the window's own points. */
    static void point(double x, double y) {
        Minecraft mc = Minecraft.getInstance();
        Window w = mc.getWindow();
        mc.mouseHandler.xpos = x * w.getScreenWidth() / w.getGuiScaledWidth();
        mc.mouseHandler.ypos = y * w.getScreenHeight() / w.getGuiScaledHeight();
        pointerX = x;
        pointerY = y;
    }

    private static void right(Screen s, PhoneWire.Phase phase, double x, double y, double dx, double dy) {
        String name = s.getClass().getCanonicalName();
        switch (phase) {
            case DOWN -> {
                rightDown = true;
                rightMoved = false;
                if (Touch.held(s)) return; // it is told on the way up, if it isn't a drag
                Screen.wrapScreenError(() -> {
                    s.mouseMoved(x, y);
                    Touch.press(s, x, y, 1);
                }, "phone mouseClicked", name);
            }
            case MOVE -> {
                rightMoved = true;
                Screen.wrapScreenError(() -> {
                    s.mouseMoved(x, y);
                    if (!ClientHooks.onScreenMouseDragPre(s, x, y, 1, dx, dy) && !s.mouseDragged(x, y, 1, dx, dy)) ClientHooks.onScreenMouseDragPost(s, x, y, 1, dx, dy);
                }, "phone mouseDragged", name);
            }
            case UP, CANCEL -> {
                rightDown = false;
                if (!Touch.held(s)) Touch.release(s, x, y, 1);
                else if (!rightMoved && phase == PhoneWire.Phase.UP) Touch.heldTap(s, x, y);
                if (Minecraft.getInstance().screen == s) Touch.carries(s, x, y);
            }
        }
    }

    private static void scroll(Minecraft mc, PhoneWire.Scroll v) {
        Screen s = mc.screen;
        if (s == null) {
            // The belt's tools and a battle's shapes have the wheel first.
            if (mc.player != null && v.dy() != 0 && !ClientHooks.onMouseScroll(mc.mouseHandler, v.dx(), v.dy())) {
                var inventory = mc.player.getInventory();
                inventory.selected = Math.floorMod(inventory.selected - (int) Math.signum(v.dy()), 9);
            }
            return;
        }
        Window w = mc.getWindow();
        wheel(s, v.x() * w.getGuiScaledWidth(), v.y() * w.getGuiScaledHeight(), v.dx(), v.dy());
    }

    /** Turns the wheel over a place on a screen, in GUI pixels. */
    static void wheel(Screen s, double x, double y, double dx, double dy) {
        Minecraft mc = Minecraft.getInstance();
        point(x, y);
        Screen.wrapScreenError(() -> {
            if (!ClientHooks.onScreenMouseScrollPre(mc.mouseHandler, s, dx, dy) && !s.mouseScrolled(x, y, dx, dy)) ClientHooks.onScreenMouseScrollPost(mc.mouseHandler, s, dx, dy);
        }, "phone mouseScrolled", s.getClass().getCanonicalName());
    }

    private static void stop() {
        moveX = moveY = 0;
        if (run) {
            run = false;
            Minecraft.getInstance().options.keySprint.setDown(false);
        }
    }

    /** The phone is gone: nothing it held stays held. */
    private static void letGo() {
        stop();
        for (KeyMapping k : held) k.setDown(false);
        held.clear();
        Minecraft mc = Minecraft.getInstance();
        WorldTouch.stop();
        if (mc.screen != null) {
            Touch.cancel(mc.screen);
            if (rightDown) Touch.release(mc.screen, pointerX, pointerY, 1);
        }
        rightDown = false;
        lastState = "";
        // Nobody is at the game now: it waits, as when its window is left.
        if (mc.player != null && mc.screen == null) mc.pauseGame(false);
    }

    // ---- what the game says ----

    private static String state() {
        Minecraft mc = Minecraft.getInstance();
        Screen s = mc.screen;
        JsonObject o = new JsonObject();
        o.addProperty("t", "state");
        o.addProperty("world", mc.player != null);
        if (s == null) o.add("screen", com.google.gson.JsonNull.INSTANCE);
        else o.addProperty("screen", s.getClass().getSimpleName());
        o.addProperty("kind", kind(mc, s));
        // Looked at a few times a second, or at once on a new screen: a list that is swiped along would say it every tick.
        if (s == null) busy = null;
        else if (busy == null || s != busyOn || ++busyFor >= BUSY_TICKS) {
            busy = Busy.of(s);
            busyFor = 0;
        }
        busyOn = s;
        if (busy != null) o.add("busy", busy);
        double[][] tiles = s != null ? new double[0][] : FriendPopUp.places().length > 0 ? FriendPopUp.places() : TidePoolHud.tiles();
        if (tiles.length > 0) {
            JsonArray card = new JsonArray();
            for (double[] t : tiles) {
                JsonArray one = new JsonArray();
                for (double d : t) one.add(Math.round(d * 1000) / 1000.0);
                card.add(one);
            }
            o.add("card", card);
        }
        String ctx = mc.player == null ? null : ctx();
        if (ctx == null) o.add("ctx", com.google.gson.JsonNull.INSTANCE);
        else o.addProperty("ctx", ctx);
        o.addProperty("typing", s instanceof ChatScreen || s != null && s.getFocused() instanceof EditBox b && b.canConsumeInput() || s instanceof JournalScreen j && j.typing());
        o.addProperty("slot", mc.player == null ? 0 : mc.player.getInventory().selected);
        JsonObject gui = new JsonObject();
        gui.addProperty("w", mc.getWindow().getGuiScaledWidth());
        gui.addProperty("h", mc.getWindow().getGuiScaledHeight());
        o.add("gui", gui);
        if (mc.player != null) o.add("buttons", PhoneButtons.json(mc));
        return o.toString();
    }

    /** What sort of screen is up, for the phone to pick its gestures by. */
    private static String kind(Minecraft mc, Screen s) {
        if (s == null) return mc.player != null ? "world" : "menu";
        if (s instanceof TitleScreen) return "title";
        if (s instanceof PauseScreen) return "pause";
        if (s instanceof ChatScreen) return "chat";
        if (s instanceof PadWheel) return "wheel";
        if (s instanceof dev.primordia.neoforge.client.editor.EditorScreen || s instanceof dev.primordia.neoforge.client.editor.ShapeScreen
                || s instanceof ShipBuilderScreen || s instanceof VehicleEditorScreen || s instanceof YardScreen) return "editor";
        if (s instanceof GalaxyMapScreen || s instanceof AtlasScreen || s instanceof BattleMapScreen || s instanceof PlannerScreen) return "map";
        if (s instanceof AbstractContainerScreen<?>) return "container";
        return "menu";
    }

    /** Whether the player is on their own feet, with nothing of a ship's in hand. */
    static boolean afoot() { return ctx().equals("afoot"); }

    /** What the player is doing, as the controller's bindings tell it apart (PrimordiaControlify): the same thumb does a different job in each. */
    private static String ctx() {
        if (GiveUpClient.downed()) return "downed";
        if (WalkClient.on()) return "walk";
        if (ShipPowerClient.pilot()) return "helm";
        if (ShipPowerClient.engineer()) return "power";
        if (BeltClient.crewing()) return "crew";
        return "afoot";
    }
}
