package dev.primordia.neoforge.client;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.primordia.core.anim.Activity;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.war.FieldSpoils;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.weapon.Design;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.AfterBattlePayload;
import dev.primordia.neoforge.network.AfterBattleTakePayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The field after a won battle (docs/loot.md): the player before their banner, their best beside them, the captives on the left and the spoils on the
 * right, where the ground near them is flattest. All of it is only on this player's screen: nobody in it exists, and it is gone when the last of its
 * screens closes. {@link WonScreen} and {@link TakeScreen} are what is said over it. What has been chosen so far is kept here between them.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class WonField {
    private WonField() {}

    /** Where the view stands: over all of it, at the captives, or at the spoils. */
    enum At {
        ALL(0, 10.4, 1.27, 0, 0, 2.0), CAPTIVES(-5.9, 7.6, 1.6, -5.9, 1.0, 0.45), SPOILS(0.6, 5.7, 1.05, 0.05, 1.2, 0.35);

        private final double x, z, up, tx, tz, tup;

        At(double x, double z, double up, double tx, double tz, double tup) {
            this.x = x;
            this.z = z;
            this.up = up;
            this.tx = tx;
            this.tz = tz;
            this.tup = tup;
        }
    }

    static final double FOV = 50;
    /** Milliseconds the view takes from one place to the next, and the picture to come up out of black. */
    private static final long GLIDE = 1100, RISES = 700;
    /** Low sun behind the banner. */
    private static final long DUSK = 12350;
    /** How far round the player the ground is looked at, on a battlefield and out in the world, and how far from it all nobody else is drawn. */
    private static final int LOOK = 40, LOOK_HERE = 18, ALONE = 26;
    private static final int FIRST_ID = -7_340_000, CAPTIVES_SHOWN = 6, ROW = 9, GREY = 0x8A8274;

    @Nullable private static AfterBattlePayload told;
    @Nullable private static ClientLevel level;
    private static final List<Entity> cast = new ArrayList<>();
    private static final Map<BlockPos, BlockState> cleared = new LinkedHashMap<>();
    @Nullable private static CreatureEntity leader, focus;
    private static double mx, mz, ground;
    private static At at = At.ALL;
    private static Vec3 fromEye = Vec3.ZERO, fromTo = Vec3.ZERO;
    private static long movedAt, openedAt;

    // ---- what is chosen ----------------------------------------------------------------------------------------------

    static int[] captives = {};
    /** The weapons that are taken, and who puts each on. */
    static final Map<Integer, Optional<UUID>> weapons = new HashMap<>();
    static int goods, food;

    static AfterBattlePayload told() {
        return told;
    }

    static FieldSpoils.Take take() {
        return new FieldSpoils.Take(weapons.keySet(), goods, food);
    }

    static void take(FieldSpoils.Take t) {
        weapons.keySet().retainAll(t.weapons());
        t.weapons().forEach(i -> weapons.putIfAbsent(i, Optional.empty()));
        goods = t.goods();
        food = t.food();
    }

    /** As it is before anything is chosen: the best that fits. */
    static void reset(boolean who) {
        if (who) captives = told.held().stream().mapToInt(i -> i).toArray();
        else {
            weapons.clear();
            take(told.spoils().best(told.numbers().carried()));
        }
    }

    static Optional<Genome> body(UUID species) {
        return told.bodies().stream().filter(b -> b.id().equals(species)).findFirst();
    }

    // ---- opening and closing -----------------------------------------------------------------------------------------

    static void open(AfterBattlePayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        clear();
        told = msg;
        level = mc.level;
        reset(true);
        reset(false);
        lay(mc);
        at = At.ALL;
        fromEye = eye(at);
        fromTo = to(at);
        movedAt = 0;
        openedAt = Util.getMillis();
        mc.setScreen(new WonScreen());
    }

    /** Whether the view is on the field. */
    static boolean on() {
        return told != null && Minecraft.getInstance().level == level && ours(Minecraft.getInstance().screen);
    }

    private static boolean ours(@Nullable Screen s) {
        return s instanceof WonScreen || s instanceof TakeScreen;
    }

    /** It is over: tells the server what is taken, and the player goes home. */
    static void done() {
        if (told == null) return;
        PacketDistributor.sendToServer(new AfterBattleTakePayload(java.util.Arrays.stream(captives).boxed().toList(), Map.copyOf(weapons), goods, food));
        clear();
        Minecraft.getInstance().setScreen(null);
    }

    private static void clear() {
        if (level != null) {
            for (Entity e : cast) level.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
            if (level == Minecraft.getInstance().level) cleared.forEach((p, s) -> { if (level.getBlockState(p).isAir()) level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE); });
        }
        cast.clear();
        cleared.clear();
        leader = focus = null;
        told = null;
        level = null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (told == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level || mc.player == null) { // taken off the field: the server sees to what is due
            clear();
            if (ours(mc.screen)) mc.setScreen(null);
        } else if (!ours(mc.screen) || mc.player.isDeadOrDying()) done(); // some other screen took its place
        else if (mc.player.hurtTime > 0 && !FieldLevel.is(level.dimension())) done(); // out in the world somebody is at them
    }

    // ---- who stands there --------------------------------------------------------------------------------------------

    private static double wx(double z) {
        return mx + z;
    }

    private static double wz(double x) {
        return mz - x;
    }

    /** Lays it all out, with {@code x} to the right of the picture and {@code z} toward whoever looks. */
    private static void lay(Minecraft mc) {
        double[] spot = flat(mc.player.getBlockX(), mc.player.getBlockZ(), FieldLevel.is(level.dimension()) ? LOOK : LOOK_HERE);
        mx = spot[0] + 0.5;
        mz = spot[1] + 0.5;
        ground = ground(mx, mz);
        for (BlockPos p : BlockPos.betweenClosed((int) mx - 9, (int) ground - 2, (int) mz - 13, (int) mx + 13, (int) ground + 4, (int) mz + 13)) {
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && s.canBeReplaced() | s.is(BlockTags.FLOWERS) && s.getFluidState().isEmpty() && s.getCollisionShape(level, p).isEmpty()) cleared.put(p.immutable(), s);
        }
        cleared.keySet().forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));

        int colour = told.numbers().colour();
        ClientForms.self().ifPresent(f -> {
            leader = put(f.genome, null, 0, 1.2, 0, 0);
            if (leader == null) return;
            var scale = leader.getAttribute(Attributes.SCALE);
            if (scale != null) scale.setBaseValue(f.drawScale(mc.player));
            wields(f.weapon);
        });
        List<Squad> own = new ArrayList<>();
        told.lines().stream().filter(l -> l.left() > 0).sorted(java.util.Comparator.comparing((AfterBattlePayload.Line l) -> l.stack().rank()).reversed())
                .forEach(l -> { for (int i = 0; i < Math.min(l.left(), ROW); i++) own.add(l.stack()); });
        double[][] best = {{0, -0.7}, {-1.9, 0.1}, {1.9, 0.1}, {-1.0, -1.7}, {1.0, -1.7}, {-2.7, 1.5}};
        for (int i = 0; i < Math.min(own.size(), best.length + ROW); i++) {
            boolean guard = i == 5;
            if (guard && told.caught().isEmpty()) continue;
            int n = i - best.length;
            double x = n < 0 ? best[i][0] : -6.4 + n * 1.6, z = n < 0 ? best[i][1] : -3.9 - (n % 2) * 1.3;
            CreatureEntity c = put(own.get(i), colour, x, z, guard ? 60 : (float) (n < 0 ? x * -4 : 0));
            if (c == null) continue;
            if (i == 0) c.setArmyFlag(1);
            else if (!guard && i % 2 == 0) c.setActivity(Activity.CELEBRATE);
        }
        double[][] held = {{-5.7, 1.0}, {-8.0, -1.2}, {-3.9, -2.0}, {-6.2, -3.2}, {-8.6, -4.2}, {-4.4, -4.8}};
        List<Squad> foes = new ArrayList<>();
        for (int k = 0; foes.size() < CAPTIVES_SHOWN && k < CAPTIVES_SHOWN; k++) for (Squad s : told.caught()) if (k < s.size() && foes.size() < CAPTIVES_SHOWN) foes.add(s);
        for (int i = 0; i < foes.size(); i++) {
            CreatureEntity c = put(foes.get(i), GREY, held[i][0], held[i][1], i == 0 ? -12 : -50 + i * 13 % 30);
            if (c == null) continue;
            c.setXRot(35);
            c.xRotO = 35;
            if (i == 0) focus = c;
            else if (i % 2 == 0) c.setActivity(Activity.REST);
        }
        pile();
    }

    private static void pile() {
        FieldSpoils s = told.spoils();
        List<Object[]> pile = new ArrayList<>();
        if (s.food() > 0) pile.addAll(List.of(new Object[] {"barrel", 4.0, 0.0, 0.3, 0.9, 20}, new Object[] {"barrel", 5.0, 0.0, -0.3, 0.9, 50}, new Object[] {"hay_block", 6.3, 0.0, 0.2, 0.95, 10},
                new Object[] {"hay_block", 5.7, 0.9, 0.0, 0.8, 35}, new Object[] {"melon", 6.3, 0.0, 1.3, 0.6, 30}, new Object[] {"pumpkin", 4.6, 0.0, 1.5, 0.5, 15}));
        String good = block(s.good());
        if (s.goods() > 0) pile.addAll(List.of(new Object[] {"chest", 5.3, 0.0, 0.9, 0.9, -20}, new Object[] {good, 4.5, 0.9, 0.0, 0.7, 75}, new Object[] {good, 5.35, 0.85, 0.95, 0.35, 12}, new Object[] {good, 3.8, 0.0, 1.3, 0.55, 5}));
        if (told.numbers().money() > 0) pile.add(new Object[] {"decorated_pot", 7.0, 0.0, 0.9, 0.8, 0});
        for (Object[] b : pile) {
            double x = (double) b[1], z = (double) b[3], px = wx(z), pz = wz(x), size = (double) b[4];
            display(EntityType.BLOCK_DISPLAY, px, ground(px, pz) + (double) b[2], pz, (int) b[5], String.format(Locale.ROOT,
                    "{block_state:{Name:\"minecraft:%s\"},transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[%sf,0f,%sf],scale:[%sf,%sf,%sf]}}", b[0], -size / 2, -size / 2, size, size, size));
        }
        Object[][] lost = {{"shield", -1.2, 3.0}, {"iron_helmet", 1.9, 3.1}, {"arrow", -1.9, 3.2}};
        for (int i = 0; i < lost.length; i++) {
            double px = wx((double) lost[i][2]), pz = wz((double) lost[i][1]);
            display(EntityType.ITEM_DISPLAY, px, ground(px, pz), pz, 40 * i, String.format(Locale.ROOT,
                    "{item:{id:\"minecraft:%s\",count:1},item_display:\"none\",transformation:{left_rotation:[0.707f,0f,0f,0.707f],right_rotation:[0f,0f,0f,1f],translation:[0f,0.04f,0f],scale:[.9f,.9f,.9f]}}", lost[i][0]));
        }
        // A hide for the weapons to lie on.
        if (!s.weapons().isEmpty()) for (int i = 0; i < 5; i++) for (int j = 0; j < 2; j++)
            display(EntityType.BLOCK_DISPLAY, wx(2.2 + j) - 0.5, ground + 0.01, wz(2.1 + i) - 0.5, 0, "{block_state:{Name:\"minecraft:brown_carpet\"}}");
    }

    /** The block that stands for a good: its own if it is one. */
    private static String block(String good) {
        ResourceLocation id = ResourceLocation.tryParse(good);
        return id != null && BuiltInRegistries.ITEM.get(id) instanceof BlockItem b ? BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath() : "decorated_pot";
    }

    /** Where the {@code i}th weapon lies. */
    static Vec3 weapon(int i) {
        return new Vec3(wx(2.75), ground + 0.25, wz(2.3 + i * 0.85));
    }

    /** Over the heads of the captives, and over the spoils. */
    static Vec3 over(boolean who) {
        return who ? new Vec3(wx(0.6), ground + 2.75, wz(-5.9)) : new Vec3(wx(0.2), ground + 2.6, wz(5.1));
    }

    private static CreatureEntity put(Squad s, int colour, double x, double z, float yaw) {
        Genome body = body(s.species()).orElse(null);
        return body == null ? null : put(body, s.troop().orElse(null), x, z, yaw, colour);
    }

    @Nullable
    private static CreatureEntity put(Genome body, @Nullable Troop troop, double x, double z, float yaw, int colour) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        if (c == null) return null;
        c.setNoAi(true);
        c.setGenome(body);
        if (troop != null) c.setSquadMarks(SquadMarks.of(colour, false, troop));
        double px = wx(z), pz = wz(x);
        float turn = yaw - 90;
        add(c, px, ground(px, pz), pz, turn);
        c.yBodyRot = c.yBodyRotO = c.yHeadRot = c.yHeadRotO = turn;
        return c;
    }

    private static void display(EntityType<?> type, double x, double y, double z, float yaw, String is) {
        Entity e = type.create(level);
        if (e == null) return;
        try {
            CompoundTag t = TagParser.parseTag(is);
            e.load(t);
            add(e, x, y, z, yaw);
        } catch (CommandSyntaxException wrong) {
            throw new IllegalStateException(is, wrong);
        }
    }

    private static void add(Entity e, double x, double y, double z, float yaw) {
        e.setId(FIRST_ID - cast.size());
        e.setUUID(UUID.randomUUID());
        e.moveTo(x, y, z, yaw, e.getXRot());
        e.setNoGravity(true);
        cast.add(e);
        level.addEntity(e);
    }

    /** Which captive stands in front. */
    static void look(Squad s) {
        Genome body = body(s.species()).orElse(null);
        if (focus == null || body == null) return;
        focus.setGenome(body);
        s.troop().ifPresent(t -> focus.setSquadMarks(SquadMarks.of(GREY, false, t)));
    }

    /** Who stands in the middle: the player, or a friend of theirs. */
    static void stand(@Nullable AfterBattlePayload.Friend friend) {
        var self = ClientForms.self().orElse(null);
        if (leader == null || self == null) return;
        leader.setGenome(friend == null ? self.genome : friend.body());
        var scale = leader.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(friend == null ? self.drawScale(Minecraft.getInstance().player) : 1);
    }

    /** What they have on, as a design's code; "" for nothing. */
    static void wields(String design) {
        if (leader == null) return;
        Optional<Design> d = Design.parse(design);
        if (d.isPresent()) leader.showWeaponOnly(d.get());
        else leader.showWeapon(null);
    }

    // ---- the ground --------------------------------------------------------------------------------------------------

    /** The first free block over the ground, under any plants and trees. */
    private static double ground(double x, double z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), 0, Mth.floor(z));
        p.setY(level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) - 1);
        for (int i = 0; i < 32; i++) {
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && !s.canBeReplaced() || !s.getFluidState().isEmpty()) break;
            p.move(0, -1, 0);
        }
        return p.getY() + 1;
    }

    /** The flattest open ground round a place, with room for them all, for the view before them and for something to see behind. */
    private static double[] flat(int px, int pz, int far) {
        Map<Long, double[]> known = new HashMap<>();
        java.util.function.BiFunction<Integer, Integer, double[]> of = (x, z) -> known.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> {
            double top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), h = ground(x, z);
            boolean wet = !level.getFluidState(new BlockPos(x, (int) h - 1, z)).isEmpty();
            return new double[] {h, top - h + (wet ? 6 : 0)};
        });
        double[] best = {px, pz};
        double least = Double.MAX_VALUE;
        for (int x = px - far; x <= px + far; x += 4) for (int z = pz - far; z <= pz + far; z += 4) {
            if (!level.hasChunkAt(x - 14, z - 12) || !level.hasChunkAt(x + 14, z + 12)) continue;
            double h0 = of.apply(x, z)[0], bad = Math.hypot(x - px, z - pz) / 4;
            for (int dx = -10; dx <= 10 && bad < least; dx += 2) for (int dz = -6; dz <= 12; dz += 2) {
                double[] h = of.apply(x + dz, z + dx);
                bad += Math.abs(h[0] - h0) + h[1] * 3;
            }
            for (int dz = -8; dz >= -30 && bad < least; dz -= 4) for (int dx = -10; dx <= 10; dx += 5)
                if (level.hasChunkAt(x + dz, z + dx)) bad += Math.max(0, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dz, z + dx) - h0 - 2);
            if (bad >= least) continue;
            least = bad;
            best = new double[] {x, z};
        }
        return best;
    }

    // ---- the view ----------------------------------------------------------------------------------------------------

    private static Vec3 eye(At a) {
        double x = wx(a.z), z = wz(a.x);
        return new Vec3(x, Math.max(ground + a.up, ground(x, z) + 0.7), z);
    }

    private static Vec3 to(At a) {
        return new Vec3(wx(a.tz), ground + a.tup, wz(a.tx));
    }

    static void go(At a) {
        if (a == at) return;
        double k = moved();
        fromEye = fromEye.lerp(eye(at), k);
        fromTo = fromTo.lerp(to(at), k);
        at = a;
        movedAt = Util.getMillis();
    }

    private static double moved() {
        return Ease.soft(0, GLIDE, Util.getMillis() - movedAt);
    }

    /** Whether the view has come to where it goes. */
    static boolean still() {
        return moved() >= 1;
    }

    /** How dark the picture still is, 1 to 0. */
    static double dark() {
        return 1 - Ease.soft(0, RISES, Util.getMillis() - openedAt);
    }

    /** Where the camera stands, or null to leave it ({@code CameraMixin}). */
    @Nullable
    public static Vec3 place() {
        return on() ? fromEye.lerp(eye(at), moved()) : null;
    }

    /** The time of day to draw, for a world at {@code real}: a battlefield is won at dusk, and nobody looks over one by night. */
    public static long hour(long real) {
        if (told == null || !on()) return real;
        long day = Math.floorMod(real, 24000L);
        return FieldLevel.is(level.dimension()) || day > DUSK && day < 23500 ? DUSK : real;
    }

    /** Whether somebody isn't drawn now: whoever really stands where the picture is. */
    static boolean hides(Entity e) {
        return on() && e.level() == level && e.getId() > FIRST_ID && e.distanceToSqr(mx, ground, mz) < ALONE * ALONE;
    }

    /** Where a point is on the screen that is open, in its pixels. */
    static int[] on(Vec3 point, int width, int height) {
        var cam = Minecraft.getInstance().gameRenderer.getMainCamera();
        var v = point.subtract(cam.getPosition()).toVector3f();
        double z = Math.max(0.1, v.dot(cam.getLookVector())), s = height / 2.0 / Math.tan(Math.toRadians(FOV) / 2) / z;
        return new int[] {(int) (width / 2.0 - v.dot(cam.getLeftVector()) * s), (int) (height / 2.0 - v.dot(cam.getUpVector()) * s)};
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void angles(ViewportEvent.ComputeCameraAngles e) {
        if (!on()) return;
        double k = moved();
        Vec3 d = fromTo.lerp(to(at), k).subtract(fromEye.lerp(eye(at), k));
        e.setYaw((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        e.setPitch((float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
        e.setRoll(0);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (on() && e.usedConfiguredFov()) e.setFOV(FOV);
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        if (on()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void outline(RenderHighlightEvent.Block e) {
        if (on()) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void hud(RenderGuiEvent.Pre e) {
        if (on()) e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void others(RenderLivingEvent.Pre<?, ?> e) {
        if (hides(e.getEntity())) e.setCanceled(true);
    }

    // ---- its screens -------------------------------------------------------------------------------------------------

    /**
     * A screen over the field is drawn at about half the player's own GUI scale, so that there is more of the field than of the screen. The scale
     * goes back when it closes.
     */
    static void small(Screen s) {
        var window = Minecraft.getInstance().getWindow();
        int own = window.calculateScale(Minecraft.getInstance().options.guiScale().get(), Minecraft.getInstance().isEnforceUnicode());
        int most = own <= 2 ? own : Math.max(2, (own + 1) / 2);
        if (window.getGuiScale() != most) window.setGuiScale(most);
        s.width = window.getGuiScaledWidth();
        s.height = window.getGuiScaledHeight();
    }

    static void asBefore() {
        var window = Minecraft.getInstance().getWindow();
        window.setGuiScale(window.calculateScale(Minecraft.getInstance().options.guiScale().get(), Minecraft.getInstance().isEnforceUnicode()));
    }
}
