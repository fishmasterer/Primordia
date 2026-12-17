package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Development only: with {@code -Dprimordia.shots=true} the client makes a flat creative world, sets up a few
 * scenes (the starter beside a cow, wolf and camel; playing as the starter; the status screen), saves
 * screenshots to run/screenshots and quits. Lets a build machine take real in-game screenshots unattended:
 * {@code xvfb-run -s "-screen 0 854x480x24" ./gradlew runClient -Pshots}. Does nothing otherwise.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DevShots {
    private DevShots() {}

    static final boolean HERD = "herd".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=crawl}: a sea start, crawling ashore and {@code /primordia skip ready_tribe}, with the HUD showing. */
    static final boolean CRAWL = "crawl".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=huts}: a tribe's huts in its colours, repainted, the Hut Stake's spots, a site and the Huts tab. */
    static final boolean HUTS = "huts".equals(System.getProperty("primordia.shots"));
    static final boolean GOODS = "goods".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=fight}: two staged brawls (walkers, then winged fliers) timed frame by frame; logs FIGHT lines. */
    static final boolean FIGHT = "fight".equals(System.getProperty("primordia.shots"));
    static final boolean JUNGLE = "jungle".equals(System.getProperty("primordia.shots"));
    static final boolean ENABLED = Boolean.getBoolean("primordia.shots") || HERD || CRAWL || GOODS || HUTS || FIGHT || JUNGLE;
    static boolean worldRequested;
    static int tick = -1;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        if (!worldRequested && mc.screen instanceof TitleScreen) {
            worldRequested = true;
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(JUNGLE, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("primordia-shots",
                    new LevelSettings("primordia-shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(20261215L, false, false),
                    ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(JUNGLE ? WorldPresets.NORMAL : WorldPresets.FLAT).value().createWorldDimensions(),
                    null);
            return;
        }
        if (!worldRequested && mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        // Once the scenes start, keep counting while our own screens are open.
        if (mc.player == null || mc.level == null || tick < 0 && mc.screen != null) return;
        tick++;
        var c = mc.player.connection;
        if (HERD) {
            herd(mc, c);
            return;
        }
        if (CRAWL) {
            crawl(mc, c);
            return;
        }
        if (HUTS) {
            huts(mc, c);
            return;
        }
        if (JUNGLE) {
            jungle(mc, c);
            return;
        }
        if (FIGHT) {
            fight(mc, c);
            return;
        }
        if (GOODS) {
            goods(mc, c);
            return;
        }
        switch (tick) {
            case 40 -> {
                mc.options.hideGui = true;
                c.sendCommand("time set 6000");
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("kill @e[type=!player]");
            }
            case 60 -> {
                c.sendCommand("primordia spawn starter");
                c.sendCommand("summon cow -2.5 -60 0.5 {NoAI:1b,Rotation:[150f,0f]}");
                c.sendCommand("summon wolf 2.5 -60 0.5 {NoAI:1b,Rotation:[150f,0f]}");
                c.sendCommand("summon camel 5.5 -60 1.5 {NoAI:1b,Rotation:[150f,0f]}");
            }
            case 70 -> {
                c.sendCommand("data merge entity @e[type=primordia:creature,limit=1] {NoAI:1b}");
                c.sendCommand("tp @e[type=primordia:creature,limit=1] 0 -60 0 150 0");
                c.sendCommand("tp @s 0.5 -59.2 -4.2 facing 0.5 -59.6 0.3");
            }
            case 140 -> shot(mc, "after-1-starter-with-cow-wolf-camel");
            case 150 -> c.sendCommand("tp @s 2.6 -59.5 -1.6 facing 0 -59.55 0.2");
            case 200 -> shot(mc, "after-2-starter-close");
            case 210 -> c.sendCommand("tp @s -2.4 -59.3 1.6 facing 0 -59.6 0");
            case 260 -> shot(mc, "after-3-starter-side");
            case 270 -> {
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("primordia hatch");
                c.sendCommand("primordia dna add 115");
                c.sendCommand("tp @s 0 -60 4 180 10");
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            case 340 -> shot(mc, "after-4-you-as-your-creature");
            case 350 -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                mc.setScreen(new StatusScreen());
            }
            case 400 -> shot(mc, "after-5-status-screen");
            case 410 -> {
                mc.setScreen(null);
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("primordia spawn starter");
                c.sendCommand("primordia spawn starter");
            }
            case 430 -> {
                c.sendCommand("tp @e[type=primordia:creature,limit=2,sort=nearest] 1.5 -60 -2");
                c.sendCommand("primordia spawn starter");
            }
            case 440 -> {
                var server = mc.getSingleplayerServer();
                var uuid = mc.player.getUUID();
                if (server != null) server.execute(() -> {
                    var sp = server.getPlayerList().getPlayer(uuid);
                    if (sp == null) return;
                    var list = sp.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, sp.getBoundingBox().inflate(16));
                    list.sort(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(sp)));
                    for (int i = 0; i < list.size(); i++) {
                        var cr = list.get(i);
                        cr.setNoAi(true);
                        if (i < 2) { cr.tame(sp); cr.setCustomName(net.minecraft.network.chat.Component.literal(i == 0 ? "Pebble" : "Moss")); }
                        else {
                            cr.moveTo(0, -60, -3, 0, 0);
                            cr.setImpressDisplay(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SWEET_BERRIES), 60);
                        }
                        if (i == 1) cr.setHealth(cr.getMaxHealth() * 0.4f);
                    }
                    if (list.size() > 1) list.get(0).moveTo(2, -60, -1, 0, 0);
                    if (list.size() > 1) list.get(1).moveTo(-2, -60, -1, 0, 0);
                });
                c.sendCommand("tp @s 0 -60 1 180 15");
            }
            case 490 -> shot(mc, "after-6-hud");
            case 495 -> ClientState.socialStance = true;
            case 520 -> shot(mc, "after-7-hud-social-stance");
            case 525 -> mc.setScreen(new NestScreen(new dev.primordia.neoforge.network.OpenNestPayload(
                    net.minecraft.core.BlockPos.ZERO, mc.player.getGameProfile().getName(), 120, 200, 2, 4, 2, 3, "")));
            case 560 -> shot(mc, "after-8-nest-screen");
            case 565 -> mc.setScreen(new TeamScreen());
            case 600 -> shot(mc, "after-9-team-screen");
            case 605 -> ClientForms.self().ifPresent(f -> mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, f.genome)));
            case 650 -> shot(mc, "after-10-editor");
            case 660 -> mc.stop();
            default -> { }
        }
    }

    /**
     * {@code -Pshots=herd}: 24 wild creatures of one design in a line from 3 to 80 blocks away, so every level of
     * detail is on screen; logs how many designs the client received and cached, then quits.
     */
    static void herd(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        switch (tick) {
            case 40 -> {
                mc.options.hideGui = true;
                c.sendCommand("time set 6000");
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("kill @e[type=!player]");
            }
            case 60 -> {
                var server = mc.getSingleplayerServer();
                if (server == null) return;
                server.execute(() -> {
                    var level = server.overworld();
                    var design = dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(new java.util.UUID(0, 0));
                    for (int i = 0; i < 24; i++) {
                        var e = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                        if (e == null) continue;
                        double z = -3 - 77.0 * i / 23;
                        e.moveTo(((i % 3) - 1) * 2.5, -60, z, 0, 0);
                        e.setNoAi(true);
                        e.setGenome(design);
                        level.addFreshEntity(e);
                    }
                });
                c.sendCommand("tp @s 0.5 -57.5 3 180 12");
            }
            case 160 -> {
                shot(mc, "herd-1-line");
                int creatures = 0, resolved = 0;
                java.util.Set<Object> rigs = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                for (var e : mc.level.entitiesForRendering()) {
                    if (e instanceof dev.primordia.neoforge.entity.CreatureEntity ce) {
                        creatures++;
                        if (ce.genome().isPresent()) {
                            resolved++;
                            rigs.add(ce.rig());
                        }
                    }
                }
                org.slf4j.LoggerFactory.getLogger("primordia").info(
                        "HERD: {} creatures, {} with a body, {} designs received, {} mesh caches, {} distinct rigs",
                        creatures, resolved, dev.primordia.neoforge.species.ClientGenomes.size(), CreatureMeshes.size(), rigs.size());
            }
            case 170 -> c.sendCommand("tp @s 0.5 -59 -40 180 5");
            case 230 -> shot(mc, "herd-2-middle");
            case 240 -> mc.stop();
            default -> { }
        }
    }

    static void crawl(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        java.util.function.Consumer<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> onServer = job -> {
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayer(uuid);
                if (sp != null) job.accept(sp);
            });
        };
        switch (tick) {
            case 40 -> {
                c.sendCommand("time set 6000");
                c.sendCommand("gamemode survival");
                c.sendCommand("fill -6 -63 -6 6 -61 6 water");
                c.sendCommand("setblock 8 -60 0 primordia:nest");
                c.sendCommand("tp @s 0 -61 0 180 20");
            }
            case 60 -> onServer.accept(sp -> dev.primordia.neoforge.tidepool.TidePool.startInSea(sp, new net.minecraft.core.BlockPos(8, -60, 0)));
            case 160 -> shot(mc, "crawl-1-spawnling-hud");
            case 170 -> onServer.accept(sp -> {
                dev.primordia.neoforge.tidepool.TidePool.set(sp, dev.primordia.neoforge.tidepool.TidePool.data(sp)
                        .withGrowth(dev.primordia.core.tidepool.TidePoolRules.fullGrowth()));
                sp.teleportTo(10.5, -60, 3.5);
                dev.primordia.neoforge.tidepool.TidePool.crawlAshore(sp);
            });
            case 300 -> shot(mc, "crawl-2-land-hud-after-crawling-ashore");
            case 310 -> c.sendCommand("primordia skip ready_tribe");
            case 360 -> shot(mc, "crawl-3-after-skip-tribe");
            case 370 -> mc.stop();
            default -> { }
        }
    }

    static java.util.UUID hutTribe;

    static dev.primordia.core.genome.Genome painted(dev.primordia.core.genome.Genome g, int base, int accent) {
        return new dev.primordia.core.genome.Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(),
                new dev.primordia.core.genome.Paint(base, accent, g.paint().detail(), g.paint().pattern()), g.generation(), g.dnaSpent());
    }

    static void huts(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        java.util.function.Consumer<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> onServer = job -> {
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayer(uuid);
                if (sp != null) job.accept(sp);
            });
        };
        switch (tick) {
            case 40 -> {
                mc.options.hideGui = true;
                c.sendCommand("time set 6000");
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("tp @s 0 -56 16 180 18");
            }
            case 60 -> onServer.accept(sp -> {
                var level = sp.serverLevel();
                var totem = new net.minecraft.core.BlockPos(0, -60, 0);
                var block = dev.primordia.neoforge.Primordia.TOTEM.get();
                level.setBlock(totem, block.defaultBlockState().setValue(dev.primordia.neoforge.tribe.TotemBlock.HALF,
                        net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER), 3);
                level.setBlock(totem.above(), block.defaultBlockState().setValue(dev.primordia.neoforge.tribe.TotemBlock.HALF,
                        net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 3);
                var body = painted(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(sp.getUUID()), 0xD9682B, 0x2BB3A6);
                hutTribe = java.util.UUID.randomUUID();
                var t = new dev.primordia.core.tribe.Tribe(hutTribe, sp.getUUID(), "Shots Tribe",
                        new dev.primordia.core.tribe.Tribe.Totem(level.dimension().location().toString(), 0, -60, 0),
                        new dev.primordia.core.tribe.ChiefCopy(body, dev.primordia.core.progress.Diet.OMNIVORE, java.util.Set.of(),
                                dev.primordia.core.progress.StageGoals.Style.KINDRED),
                        500, java.util.List.of(), 0, 0, 0, dev.primordia.core.tribe.TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 0);
                dev.primordia.neoforge.tribe.TribeSavedData.get(server).put(t);
                var land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, hutTribe);
                for (var ch : dev.primordia.core.tribe.TribeRules.claimChunks(t.totem().dim(), 0, 0, 1))
                    dev.primordia.neoforge.claim.Claims.claim(server, ch, land, 0, sp.getUUID());
                if (level.getBlockEntity(totem) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity be) be.setTribe(hutTribe);
                // Finished huts in three styles, and a fourth being built.
                put(level, "primordia:den", -8, -1, 1);
                put(level, "primordia:den_lodge", 8, -1, 3 | dev.primordia.core.work.Blueprint.MIRROR);
                put(level, "primordia:watch_post_stilts", 8, -10, 0);
                var stake = new dev.primordia.neoforge.tribe.TribeHuts.Stake("larder", hutTribe, 0, 1);
                dev.primordia.neoforge.tribe.TribeHuts.stake(sp, stake, new net.minecraft.core.BlockPos(-8, -60, -10)).ifPresent(o -> {
                    var bp = dev.primordia.neoforge.work.Blueprints.get(o.blueprint()).orElseThrow();
                    var steps = dev.primordia.neoforge.work.Building.steps(bp, o.turns());
                    for (int i = 0; i < steps.size() * 2 / 5; i++)
                        dev.primordia.neoforge.work.Building.step(level, o, i, steps.get(i), dev.primordia.core.work.MaterialStore.FREE, sp);
                    o.waitFor("minecraft:oak_planks");
                });
                var builder = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                if (builder != null) {
                    builder.setGenome(body);
                    builder.moveTo(-4.5, -60, -6.5, 210, 0);
                    builder.setNoAi(true);
                    level.addFreshEntity(builder);
                    builder.setWaitingFor("minecraft:oak_planks");
                }
            });
            case 200 -> shot(mc, "huts-1-village-in-species-colours");
            case 210 -> onServer.accept(sp -> dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(hutTribe).ifPresent(t ->
                    dev.primordia.neoforge.tribe.TribeSavedData.get(server).put(t.withCopy(t.copy().withBody(
                            painted(t.copy().body(), 0x6A3FB5, 0xF2D13A), t.copy().diet(), t.copy().abilityTags())))));
            case 300 -> shot(mc, "huts-2-repainted-at-the-nest");
            case 310 -> onServer.accept(sp -> {
                var item = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.tribe.TribeHuts.HUT_STAKE.get());
                item.set(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get(), new dev.primordia.neoforge.tribe.TribeHuts.Stake("den", hutTribe, 0, 2));
                sp.getInventory().setItem(sp.getInventory().selected, item);
                sp.teleportTo(sp.serverLevel(), 0.5, -46, 18, java.util.Set.of(), 180, 40);
            });
            case 400 -> shot(mc, "huts-3-stake-with-suggested-spots");
            case 410 -> onServer.accept(sp -> {
                if (sp.serverLevel().getBlockEntity(new net.minecraft.core.BlockPos(0, -60, 0)) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity be)
                    dev.primordia.neoforge.tribe.Tribes.openScreen(sp, be);
            });
            case 430 -> {
                mc.options.hideGui = false;
                if (mc.screen instanceof TotemScreen ts) {
                    try {
                        var f = TotemScreen.class.getDeclaredField("tab");
                        f.setAccessible(true);
                        f.setInt(ts, 3);
                        ts.resize(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
                    } catch (ReflectiveOperationException ignored) { }
                }
            }
            case 470 -> shot(mc, "huts-4-huts-tab-styles");
            case 480 -> mc.stop();
            default -> { }
        }
    }

    static void put(net.minecraft.server.level.ServerLevel level, String blueprint, int x, int z, int turns) {
        dev.primordia.neoforge.work.Blueprints.get(blueprint).ifPresent(bp ->
                dev.primordia.neoforge.work.Building.placeAll(level, bp, new net.minecraft.core.BlockPos(x, -60, z), turns));
    }

    static long frameLast, frameSum, frameMax, frames;
    static long[] frameList = new long[20000];
    static boolean timing;

    @SubscribeEvent
    public static void frame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post e) {
        if (!FIGHT && !JUNGLE) return;
        long now = System.nanoTime();
        if (timing && frameLast != 0) {
            long d = now - frameLast;
            frameSum += d;
            frameMax = Math.max(frameMax, d);
            if (frames < frameList.length) frameList[(int) frames] = d;
            frames++;
        }
        frameLast = now;
    }

    static void report(Minecraft mc, String label) {
        timing = false;
        long[] sorted = java.util.Arrays.copyOf(frameList, (int) Math.min(frames, frameList.length));
        java.util.Arrays.sort(sorted);
        var server = mc.getSingleplayerServer();
        org.slf4j.LoggerFactory.getLogger("primordia").info("FIGHT {}: {} frames, avg {} ms, p95 {} ms, max {} ms, server {} ms/tick, creatures {}",
                label, frames, String.format("%.2f", frameSum / 1e6 / Math.max(1, frames)),
                sorted.length == 0 ? 0 : String.format("%.2f", sorted[(int) (sorted.length * 0.95)] / 1e6),
                String.format("%.2f", frameMax / 1e6), server == null ? -1 : String.format("%.2f", server.getAverageTickTimeNanos() / 1e6),
                mc.level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, mc.player.getBoundingBox().inflate(64)).size());
        frameSum = frameMax = frames = 0;
    }

    static void brawl(Minecraft mc, boolean fliers) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        int n = Integer.getInteger("primordia.fight.n", 16);
        server.execute(() -> {
            var level = server.overworld();
            var walker = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(new java.util.UUID(0, 1));
            var flier = dev.primordia.core.genome.GenomeEdits.addPart(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(new java.util.UUID(0, 2)),
                    dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:wing_membrane").orElseThrow());
            java.util.List<dev.primordia.neoforge.entity.CreatureEntity> a = new java.util.ArrayList<>(), b = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                for (int side = 0; side < 2; side++) {
                    var e = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                    if (e == null) continue;
                    boolean air = fliers && side == 0;
                    e.moveTo(((i % 8) - 4) * 2.0, air ? -52 : -60, side == 0 ? -6 - (i / 8) * 2 : 6 + (i / 8) * 2, 0, 0);
                    e.setGenome(air ? flier : walker);
                    e.setPersistenceRequired();
                    if (air) e.setWildMark(new dev.primordia.neoforge.wild.spawn.WildMark(9494, "fight", dev.primordia.core.wild.spawn.Niche.Context.AIR,
                            level.getGameTime(), dev.primordia.core.wild.spawn.Niche.Rhythm.DIURNAL));
                    level.addFreshEntity(e);
                    (side == 0 ? a : b).add(e);
                }
            }
            for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
                a.get(i).setTarget(b.get(i));
                b.get(i).setTarget(a.get(i));
                if (fliers && i % 2 == 0) a.get(i).glideTo(b.get(i).position());
            }
        });
    }

    /** Keeps the brawl going: anyone without a target picks the nearest of the other side; nobody dies. */
    static void keepFighting(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var level = server.overworld();
            var all = level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, new net.minecraft.world.phys.AABB(-40, -64, -40, 40, -20, 40));
            for (var c : all) {
                if (c.getHealth() < c.getMaxHealth() * 0.5f) c.heal(c.getMaxHealth());
                if (c.getTarget() == null || !c.getTarget().isAlive()) {
                    dev.primordia.neoforge.entity.CreatureEntity best = null;
                    for (var o : all) if (o != c && (o.getZ() > 0) != (c.getZ() > 0) && (best == null || o.distanceToSqr(c) < best.distanceToSqr(c))) best = o;
                    if (best != null) c.setTarget(best);
                }
            }
        });
    }

    static void census(Minecraft mc, String label) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var sp = server.getPlayerList().getPlayers().get(0);
            var all = sp.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, sp.getBoundingBox().inflate(96));
            long air = all.stream().filter(e -> e.wildMark() != null && e.wildMark().context == dev.primordia.core.wild.spawn.Niche.Context.AIR).count();
            long glide = all.stream().filter(e -> e.has(dev.primordia.core.companion.Abilities.GLIDE)).count();
            long flying = all.stream().filter(e -> !e.onGround()).count();
            long mobs = sp.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, sp.getBoundingBox().inflate(96)).size();
            org.slf4j.LoggerFactory.getLogger("primordia").info("CENSUS {}: creatures {}, air-niche {}, gliders {}, off ground {}, all mobs {}",
                    label, all.size(), air, glide, flying, mobs);
            for (var e : all) if (!e.onGround()) org.slf4j.LoggerFactory.getLogger("primordia").info("  OFF {} y={} noGrav={} gliding={} glide={} v={} target={} below={} in={} goals={}",
                    e.getName().getString(), String.format("%.2f", e.getY()), e.isNoGravity(), e.isGliding(), e.has(dev.primordia.core.companion.Abilities.GLIDE), e.getDeltaMovement(),
                    e.getTarget() == null ? "-" : e.getTarget().getName().getString(), sp.serverLevel().getBlockState(e.blockPosition().below()).getBlock(),
                    sp.serverLevel().getBlockState(e.blockPosition()).getBlock(),
                    e.goals().getAvailableGoals().stream().filter(w -> w.isRunning()).map(w -> w.getGoal().getClass().getSimpleName()).toList());
        });
    }

    static void jungle(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        if (tick % 20 == 0 && tick > 1700) keepFightingPlayer(mc);
        switch (tick) {
            case 20 -> {
                mc.options.renderDistance().set(6);
                mc.options.simulationDistance().set(6);
            }
            case 40 -> {
                var server = mc.getSingleplayerServer();
                if (server == null) return;
                server.execute(() -> {
                    var level = server.overworld();
                    var found = level.findClosestBiome3d(b -> b.is(net.minecraft.world.level.biome.Biomes.JUNGLE), net.minecraft.core.BlockPos.ZERO, 6400, 32, 64);
                    var sp = server.getPlayerList().getPlayers().get(0);
                    if (found == null) { org.slf4j.LoggerFactory.getLogger("primordia").info("JUNGLE: none found"); return; }
                    var at = found.getFirst();
                    level.getChunk(at);
                    int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
                    org.slf4j.LoggerFactory.getLogger("primordia").info("JUNGLE at {} y {}", at, y);
                    sp.teleportTo(level, at.getX() + 0.5, y + 1, at.getZ() + 0.5, 0, 20);
                    sp.setGameMode(GameType.SURVIVAL);
                });
                c.sendCommand("time set 1000");
                c.sendCommand("difficulty normal");
                c.sendCommand("primordia hatch");
                c.sendCommand("effect give @s resistance infinite 4 true");
                c.sendCommand("effect give @s regeneration infinite 4 true");
            }
            case 400 -> timing = true;
            case 1000 -> { report(mc, "jungle idle, early"); census(mc, "early"); timing = true; }
            case 1600 -> { report(mc, "jungle idle, late"); census(mc, "late"); }
            case 1700 -> timing = true;
            case 2300 -> { report(mc, "jungle fight"); census(mc, "fight"); mc.stop(); }
            default -> { }
        }
    }

    /** Every wild creature within 24 blocks turns on the player, and stays on them; nobody dies. */
    static void keepFightingPlayer(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            var sp = server.getPlayerList().getPlayers().get(0);
            for (var e : sp.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, sp.getBoundingBox().inflate(24))) {
                if (e.isTame()) continue;
                if (e.getHealth() < e.getMaxHealth() * 0.5f) e.heal(e.getMaxHealth());
                if (e.getTarget() != sp) e.setTarget(sp);
                if (e.tickCount % 40 == 0) e.hurt(sp.damageSources().playerAttack(sp), 1f);
            }
        });
    }

    static void fight(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        if (tick % 20 == 0) keepFighting(mc);
        switch (tick) {
            case 40 -> {
                c.sendCommand("time set 6000");
                c.sendCommand("difficulty normal");
                c.sendCommand("primordia hatch");
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("tp @s 0 -54 -16 0 25");
            }
            case 60 -> brawl(mc, false);
            case 120 -> timing = true;
            case 520 -> {
                report(mc, "walkers");
                c.sendCommand("kill @e[type=!player]");
            }
            case 540 -> brawl(mc, true);
            case 600 -> timing = true;
            case 1000 -> {
                report(mc, "fliers");
                mc.stop();
            }
            default -> { }
        }
    }

    static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> {});
    }

    /**
     * {@code -Pshots=goods}: the 0.17 blocks in a row (Barter Stump with a lot and price on it, Feast Cake with a
     * slice gone, Feeding Trough, Scent Post, Species Banner) and the new items in the hotbar; two shots, then quits.
     */
    static void goods(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        switch (tick) {
            case 40 -> {
                c.sendCommand("time set 6000");
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("setblock -4 -60 -4 primordia:barter_stump");
                c.sendCommand("setblock -2 -60 -4 primordia:feast_cake[bites=1]");
                c.sendCommand("setblock 0 -60 -4 primordia:feeding_trough");
                c.sendCommand("setblock 2 -60 -4 primordia:scent_post");
                c.sendCommand("setblock 4 -60 -4 primordia:species_banner[facing=south]");
                c.sendCommand("clear @s");
                for (String item : java.util.List.of("gift_bundle", "call_horn", "hide_drum", "barter_stump", "feast_cake",
                        "feeding_trough", "scent_post", "species_banner"))
                    c.sendCommand("give @s primordia:" + item);
            }
            case 60 -> {
                var server = mc.getSingleplayerServer();
                if (server == null) return;
                server.execute(() -> {
                    var level = server.overworld();
                    if (level.getBlockEntity(new net.minecraft.core.BlockPos(-4, -60, -4)) instanceof dev.primordia.neoforge.goods.BarterStumpBlockEntity be) {
                        be.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COOKED_BEEF, 4));
                        be.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT));
                    }
                    if (level.getBlockEntity(new net.minecraft.core.BlockPos(0, -60, -4)) instanceof dev.primordia.neoforge.goods.FeedingTroughBlockEntity be)
                        be.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 8));
                });
                c.sendCommand("tp @s 0.5 -58.6 1.2 facing 0.5 -59.6 -4");
            }
            case 140 -> shot(mc, "goods-1-blocks");
            case 150 -> {
                mc.options.hideGui = true;
                c.sendCommand("tp @s -3.0 -59.2 -2.2 facing -3.5 -59.8 -4");
            }
            case 210 -> shot(mc, "goods-2-stump-and-cake");
            case 220 -> mc.stop();
            default -> { }
        }
    }
}
