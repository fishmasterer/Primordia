package dev.thumbwise.trial;

import com.mojang.logging.LogUtils;
import dev.thumbwise.client.Phone;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import org.slf4j.Logger;

/** Plays the mod by itself in a new flat world, writes "TRIAL ok" or "TRIAL BAD" for each thing it does, and closes the game. */
@Mod("thumbwise_trial")
public final class Trial {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int GROUND = -61; // the grass of the flat world
    private final Minecraft mc = Minecraft.getInstance();
    private final AtomicLong ticks = new AtomicLong();
    private final List<Long> hits = new ArrayList<>();
    private volatile boolean taken;
    private volatile int clicks;
    private boolean begun;

    public Trial(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            ticks.incrementAndGet();
            if (!begun && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                begun = true;
                Thread t = new Thread(this::all, "trial");
                t.setDaemon(true);
                t.start();
            }
        });
        NeoForge.EVENT_BUS.addListener((AttackEntityEvent e) -> { if (e.getEntity().level().isClientSide) synchronized (hits) { hits.add(ticks.get()); } });
        NeoForge.EVENT_BUS.addListener((InputEvent.InteractionKeyMappingTriggered e) -> {
            if (!e.isAttack()) return;
            clicks++;
            if (taken) { e.setSwingHand(false); e.setCanceled(true); }
        });
    }

    private void all() {
        try {
            mc.execute(() -> mc.createWorldOpenFlows().createFreshLevel("trial-" + System.currentTimeMillis(),
                    new LevelSettings("Trial", GameType.SURVIVAL, false, Difficulty.EASY, true, new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen));
            for (int i = 0; i < 1200 && !client(() -> mc.player != null && mc.screen == null && mc.level.getGameTime() > 40); i++) rest(2);
            serve("gamerule doMobSpawning false");
            serve("gamerule doDaylightCycle false");
            for (Step s : new Step[] {this::jumping, this::fighting, this::nearly, this::building, this::ground, this::tower}) {
                try {
                    s.run();
                } catch (Throwable t) {
                    LOG.error("TRIAL BAD a step broke off", t);
                }
                client(() -> { keys(false); return 0; });
                taken = false;
            }
        } catch (Throwable t) {
            LOG.error("TRIAL BAD broke off", t);
        }
        LOG.info("TRIAL over");
        mc.execute(mc::stop);
    }
    private interface Step { void run() throws Exception; }

    private void jumping() throws Exception {
        check("auto-jump is off without a phone", !client(() -> mc.options.autoJump().get()), "");
        if (net.neoforged.fml.ModList.get().isLoaded("primordia")) {
            for (String f : new String[] {"LINE", "FINGER"}) {
                var x = Phone.class.getDeclaredField(f);
                x.setAccessible(true);
                check("Primordia's " + f + " is found", x.get(null) != null, "");
            }
        }
        phone(true);
        check("and on with one", client(() -> mc.options.autoJump().get()), "");
        stand(0.5, GROUND + 1, 0.5, 0, 0);
        block(0, GROUND + 1, 3, true);
        client(() -> { mc.options.keyUp.setDown(true); return 0; });
        rest(20);
        double y = client(() -> mc.player.getY());
        check("walks up a block by itself", client(() -> mc.player.getZ()) > 3 , "y " + y);
        client(() -> { mc.options.keyUp.setDown(false); return 0; });
        block(0, GROUND + 1, 3, false);
        phone(false);
        check("and off again after", !client(() -> mc.options.autoJump().get()), "");
    }

    private void fighting() throws Exception {
        give("iron_sword", 1);
        for (boolean on : new boolean[] {false, true}) {
            phone(on);
            stand(0.5, GROUND + 1, 0.5, 0, 10);
            int id = zombie(0.5, 3);
            float before = health(id);
            int n = hold(75);
            float lost = before - health(id);
            if (!on) check("without a phone a held attack hits once", n == 1, n);
            else {
                check("with one it goes on", n >= 5 && n <= 7, n + " hits in 75 ticks, " + gaps());
                check("and every hit counts in full", lost > (n - 1) * 5, lost + " health");
            }
            serve("kill @e[type=!player]");
        }
        // Another mod's move on the button.
        stand(0.5, GROUND + 1, 0.5, 0, 10);
        zombie(0.5, 3);
        taken = true;
        int was = clicks, n = hold(60);
        check("a move of another mod is left alone", n == 0 && clicks - was == 1, (clicks - was) + " clicks");
        taken = false;
        serve("kill @e[type=!player]");
        rest(5);
        // Mining.
        stand(0.5, GROUND + 1, 0.5, 0, 60);
        n = hold(30);
        check("holding on the ground hits nobody", n == 0, n);
    }

    private void nearly() throws Exception {
        give("iron_sword", 1);
        phone(true);
        stand(0.5, GROUND + 1, 0.5, -12, 5);
        zombie(0.5, 3);
        check("the look really misses", client(() -> !(mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult)), "");
        check("a near miss hits", hold(2) == 1, "");
        phone(false);
        rest(15);
        check("but not without a phone", hold(2) == 0, "");
        phone(true);
        stand(0.5, GROUND + 1, 0.5, -25, 5);
        check("a wide miss does not", hold(2) == 0, "");
        stand(0.5, GROUND + 1, 0.5, -12, 5);
        for (int x = -1; x <= 1; x++) for (int y = 1; y <= 3; y++) block(x, GROUND + y, 1, true);
        rest(3);
        check("nobody is hit through a wall", hold(2) == 0, "");
        for (int x = -1; x <= 1; x++) for (int y = 1; y <= 3; y++) block(x, GROUND + y, 1, false);
        serve("kill @e[type=!player]");
    }

    private void building() throws Exception {
        for (int fast = 0; fast < 2; fast++) {
            phone(true);
            int y = 80 + fast * 10, f = fast;
            block(0, y, 0, true);
            give("cobblestone", 64);
            stand(0.5, y + 1, 0.5, 0, 45);
            use(true);
            rest(3);
            check("the air past the block underfoot is built on", stone(0, y, 1), "");
            client(() -> { mc.options.keyUp.setDown(true); mc.player.setSprinting(f == 1); mc.options.keySprint.setDown(f == 1); return 0; });
            rest(fast == 1 ? 60 : 80);
            client(() -> { mc.options.keyUp.setDown(false); return 0; });
            use(false);
            rest(10);
            row(fast == 1 ? "a bridge at a run" : "a bridge at a walk", 0, y, 1, 0, 1, fast == 1 ? 12 : 12);
            check("and the player is still on it", client(() -> mc.player.getY()) > y, client(() -> mc.player.position()));
        }
        phone(false);
        block(0, 100, 0, true);
        give("cobblestone", 64);
        stand(0.5, 101, 0.5, 0, 45);
        use(true);
        rest(5);
        use(false);
        check("nothing of it without a phone", !stone(0, 100, 1), "");
    }

    /** A row on the ground, walking sideways, with somebody who is much quicker than usual. */
    private void ground() throws Exception {
        phone(true);
        give("cobblestone", 64);
        stand(30.5, GROUND + 1, 0.5, 0, 35);
        server(() -> me().addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200, 4)));
        rest(5);
        BlockPos at = client(() -> ((net.minecraft.world.phys.BlockHitResult) mc.hitResult).getBlockPos().above());
        use(true);
        rest(2);
        client(() -> { mc.options.keyLeft.setDown(true); return 0; }); // facing south, left is east
        rest(25);
        client(() -> { mc.options.keyLeft.setDown(false); return 0; });
        use(false);
        rest(10);
        row("a row on the ground, very fast", at.getX(), at.getY(), at.getZ(), 1, 0, 6);
        server(() -> me().removeAllEffects());
        give("cobblestone", 64);
        stand(45.5, GROUND + 1, 0.5, 0, 35);
        BlockPos one = client(() -> ((net.minecraft.world.phys.BlockHitResult) mc.hitResult).getBlockPos().above());
        use(true);
        rest(40);
        check("standing still lays one block", stone(one.getX(), one.getY(), one.getZ()) && left() == 63, left() + " left");
        client(() -> { mc.options.keyDown.setDown(true); return 0; });
        rest(50);
        client(() -> { mc.options.keyDown.setDown(false); return 0; });
        use(false);
        rest(10);
        row("a row walking backwards", one.getX(), one.getY(), one.getZ(), 0, -1, 6);
    }

    private void tower() throws Exception {
        phone(true);
        give("cobblestone", 64);
        stand(60.5, GROUND + 1, 0.5, 0, 90);
        client(() -> { mc.options.keyJump.setDown(true); return 0; });
        use(true);
        rest(80);
        use(false);
        client(() -> { mc.options.keyJump.setDown(false); return 0; });
        rest(15);
        int n = 0;
        while (stone(60, GROUND + 1 + n, 0)) n++;
        check("jumping with use held builds up", n >= 4, n + " blocks");
        check("a block is used up for each", left() == 64 - n, left());
    }

    /** All in a line, none beside it, and one used up for each. */
    private void row(String what, int x, int y, int z, int dx, int dz, int least) throws Exception {
        int n = 0, beside = 0;
        while (stone(x + n * dx, y, z + n * dz)) n++;
        for (int i = -3; i < n + 4; i++) for (int s = -2; s <= 2; s++) for (int h = -1; h <= 2; h++) {
            boolean on = s == 0 && h == 0;
            if (!on && stone(x + i * dx + s * dz, y + h, z + i * dz + s * dx) || on && i >= n && stone(x + i * dx, y, z + i * dz)) beside++;
        }
        check(what, n >= least && beside == 0 && left() == 64 - n, n + " in a line, " + beside + " elsewhere, " + left() + " left");
    }

    // Doing things
    private void keys(boolean down) { for (KeyMapping k : new KeyMapping[] {mc.options.keyAttack, mc.options.keyUse, mc.options.keyUp, mc.options.keyLeft, mc.options.keyDown, mc.options.keyJump, mc.options.keySprint}) k.setDown(down); }
    private void press(KeyMapping k) { k.setDown(true); KeyMapping.click(k.getKey()); }
    private void use(boolean down) throws Exception { client(() -> { if (down) press(mc.options.keyUse); else mc.options.keyUse.setDown(false); return 0; }); }
    private int hold(int n) throws Exception {
        synchronized (hits) { hits.clear(); }
        client(() -> { press(mc.options.keyAttack); return 0; });
        rest(n);
        client(() -> { mc.options.keyAttack.setDown(false); return 0; });
        rest(2);
        synchronized (hits) { return hits.size(); }
    }
    private String gaps() { synchronized (hits) { StringBuilder s = new StringBuilder("gaps"); for (int i = 1; i < hits.size(); i++) s.append(' ').append(hits.get(i) - hits.get(i - 1)); return s.toString(); } }
    private void phone(boolean on) throws Exception { client(() -> { Phone.connected(on); return 0; }); rest(3); }
    private void stand(double x, double y, double z, float yaw, float pitch) throws Exception {
        server(() -> me().teleportTo((ServerLevel) me().level(), x, y, z, yaw, pitch));
        rest(15);
    }
    private void give(String what, int n) throws Exception {
        serve("clear @p");
        serve("item replace entity @p hotbar.0 with minecraft:" + what + " " + n);
        client(() -> { mc.player.getInventory().selected = 0; return 0; });
        rest(15);
    }
    private int zombie(double x, double z) throws Exception {
        int[] id = {0};
        server(() -> {
            Mob m = EntityType.ZOMBIE.create((ServerLevel) me().level());
            m.setNoAi(true);
            m.setSilent(true);
            m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300);
            m.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            m.getAttribute(Attributes.ARMOR).setBaseValue(0);
            m.setHealth(300);
            m.moveTo(x, GROUND + 1, z, 180, 0);
            me().level().addFreshEntity(m);
            id[0] = m.getId();
        });
        rest(10);
        return id[0];
    }
    private float health(int id) throws Exception { float[] h = {0}; server(() -> h[0] = me().level().getEntity(id) instanceof LivingEntity l ? l.getHealth() : 0); return h[0]; }
    private void block(int x, int y, int z, boolean there) throws Exception { server(() -> me().level().setBlockAndUpdate(new BlockPos(x, y, z), (there ? Blocks.STONE : Blocks.AIR).defaultBlockState())); }
    /** As the server has it. */
    private boolean stone(int x, int y, int z) throws Exception { boolean[] b = {false}; server(() -> b[0] = me().level().getBlockState(new BlockPos(x, y, z)).is(Blocks.COBBLESTONE)); return b[0]; }
    private int left() throws Exception { int[] n = {0}; server(() -> n[0] = me().getInventory().countItem(Items.COBBLESTONE)); return n[0]; }
    private ServerPlayer me() { return mc.getSingleplayerServer().getPlayerList().getPlayers().get(0); }
    private void serve(String command) throws Exception { server(() -> mc.getSingleplayerServer().getCommands().performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack().withSuppressedOutput().withEntity(me()).withPosition(me().position()), command)); }
    private void server(Runnable r) { mc.getSingleplayerServer().submit(r).join(); }
    private <T> T client(Callable<T> c) throws Exception { return mc.submit(() -> { try { return c.call(); } catch (Exception e) { throw new RuntimeException(e); } }).join(); }
    private void rest(int n) throws InterruptedException { for (long t = ticks.get() + n; ticks.get() < t; ) Thread.sleep(5); }
    private void check(String what, boolean ok, Object seen) { LOG.info("TRIAL {} {} {}", ok ? "ok " : "BAD", what, seen); }
}
