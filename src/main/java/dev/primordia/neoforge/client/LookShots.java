package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.genome.CoatPatterns;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.wild.WildDesigns;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.progress.WildSpawns;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * {@code -Pshots=looks}, and a part of the release ones: how creatures look. The player's own body with each pair of arms, holding, digging, eating,
 * drawing a bow and behind a shield; the wild species of sixteen lands; four herds; animals with another kind's eyes; every new part on a plain body; arms raised at a foe; worn armour of every make, with and without trims; the newcomers of 0.50.0.
 */
final class LookShots {
    private LookShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** A meadow in the sky, so it is the same on flat land and on natural. */
    private static final int X = -3000, Y = 200, Z = 3000;
    private static final int ARM = 210, ROW = 70;

    private static final List<String> ARMS = List.of("arm_grasper", "arm_claw", "arm_pincer", "arm_scythe", "arm_ape", "arm_monkey", "arm_raptor", "arm_walker",
            "arm_tentacle", "arm_edge", "arm_breaker", "arm_shock", "golem_fists", "ender_arms");
    private static final List<String> LANDS = List.of("plains", "forest", "savanna", "jungle", "swamp", "desert", "snowy_plains", "windswept_hills", "flower_forest", "taiga",
            "badlands", "beach", "river", "deep_ocean", "lush_caves", "cherry_grove");
    private static final List<List<String>> PARTS = List.of(
            List.of("horns_goat", "warden_horns", "ravager_horns", "axolotl_gills", "wither_heads", "hoglin_mane"),
            List.of("warden_chest", "blaze_rods", "mooshroom_caps", "guardian_spikes", "creeper_pods", "bee_stinger"),
            List.of("fox_brush", "phantom_wings", "squid_arms", "breeze_coil", "puffer_spines", "woolly_fleece"),
            List.of("strider_bristles", "shulker_lid", "wing_dragon", "wing_great", "wing_insect", "wing_feather"),
            List.of("mouth_duck_bill", "mouth_gape", "mouth_horn_beak", "mouth_long_bill", "mouth_river_jaws", "mouth_snuffler", "mouth_stag_jaws", "mouth_tube"),
            List.of("eyes_compound", "eyes_cuttle", "eyes_doe", "eyes_frog", "eyes_gecko", "eyes_goat", "eyes_hawk", "eyes_masked", "eyes_owl"),
            List.of("acid_sac", "beam_organ", "spark_gland", "stun_gland", "ink_sac", "warp_gland"),
            List.of("body_fur", "body_plates", "body_shell", "torso_shell", "slime_skin", "cinder_hide"));

    /** What the last two rows wear, helmet first. */
    private static final List<List<Item>> ARMOUR = List.of(
            List.of(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS),
            List.of(Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS),
            List.of(Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS),
            List.of(Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS),
            List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS),
            List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS));
    private static final List<net.minecraft.world.entity.EquipmentSlot> WORN = List.of(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
            net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET);

    private static final List<CreatureEntity> there = new ArrayList<>();
    private static volatile boolean laid;
    private static final int NOT_YET = Integer.MIN_VALUE;
    private static int from = NOT_YET;
    /** {@code SHOT_ROWS=29}: no arms, and only the rows from that one on. */
    private static final int FIRST_ROW = System.getenv("SHOT_ROWS") == null ? -1 : Integer.parseInt(System.getenv("SHOT_ROWS"));

    /** One client tick in the world. True once all of it is taken. */
    static boolean run(Minecraft mc, int now) {
        var server = mc.getSingleplayerServer();
        if (server == null) return false;
        mc.getToasts().clear();
        UUID me = mc.player.getUUID();
        Consumer<Consumer<ServerPlayer>> onServer = job -> server.execute(() -> {
            try {
                job.accept(server.getPlayerList().getPlayer(me));
            } catch (RuntimeException e) {
                LOG.error("Shots: looks at tick {}", now, e);
            }
        });
        if (now == 20) {
            mc.options.hideGui = true;
            onServer.accept(p -> {
                lay(p);
                laid = true;
            });
        }
        if (!laid || from == NOT_YET && !mc.level.getBlockState(new BlockPos(X, Y - 1, Z)).is(Blocks.GRASS_BLOCK)) return false;
        if (from == NOT_YET) from = now + 40 - (FIRST_ROW < 0 ? 0 : ARMS.size() * ARM);
        int t = now - from;
        if (t < 0) return false;
        if (t < ARMS.size() * ARM) {
            arm(mc, onServer, ARMS.get(t / ARM), t % ARM);
            return false;
        }
        t -= ARMS.size() * ARM;
        if (t == 0) {
            mc.setCameraEntity(mc.player);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            onServer.accept(p -> {
                p.setGameMode(GameType.CREATIVE);
                p.getInventory().clearContent();
                Forms.set(p, Optional.empty());
                p.serverLevel().setBlockAndUpdate(new BlockPos(X, Y, Z + 2), Blocks.AIR.defaultBlockState());
            });
        }
        int n = t / ROW + Math.max(0, FIRST_ROW), at = t % ROW;
        int rows = LANDS.size() + 4 + 1 + PARTS.size() + 2 + 3 + 1;
        if (n >= rows) {
            if (n == rows && at == 0) {
                mc.options.hideGui = false;
                onServer.accept(p -> p.teleportTo(p.server.overworld(), 0.5, 150, 0.5, 0, 0));
            }
            return at > 20;
        }
        if (at == 1) onServer.accept(p -> row(p, n));
        if (at == 50) DevShots.shot(mc, "looks-" + name(n));
        // Closer, from the other side of the row.
        if (at == 52) onServer.accept(p -> CivShotsWorld.view(p, X - 5.5, Y + 1.6, Z + 4.2, X + 1, Y + 0.8, Z));
        if (at == 64) DevShots.shot(mc, "looks-" + name(n) + "-close");
        return false;
    }

    private static String name(int n) {
        if (n < LANDS.size()) return "wild-" + LANDS.get(n);
        n -= LANDS.size();
        if (n < 4) return "herd-" + LANDS.get(n);
        return n == 4 ? "odd-eyes" : n < 5 + PARTS.size() ? "parts-" + (n - 4) : n < 7 + PARTS.size() ? "roused-" + (n - 4 - PARTS.size()) : n < 10 + PARTS.size() ? "armour-" + (n - 6 - PARTS.size()) : "newcomers";
    }

    private static void lay(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        level.setDayTime(4000);
        for (BlockPos b : BlockPos.betweenClosed(X - 24, Y - 1, Z - 24, X + 24, Y - 1, Z + 24)) level.setBlock(b, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        level.setBlockAndUpdate(new BlockPos(X, Y, Z + 2), Blocks.OBSIDIAN.defaultBlockState());
        p.setGameMode(GameType.SURVIVAL);
        p.stopRiding();
        p.teleportTo(level, X + 0.5, Y, Z + 0.5, 0, 25);
    }

    // ---- the player's own body ------------------------------------------------------------------------------------------

    private static void hold(Consumer<Consumer<ServerPlayer>> onServer, Item main, Item off) {
        onServer.accept(p -> {
            p.getInventory().clearContent();
            p.getInventory().selected = 0;
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(main));
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(off));
            if (main == Items.BOW) p.getInventory().setItem(9, new ItemStack(Items.ARROW, 16));
        });
    }

    /** The eye stands before the body at its side and looks past it at the block it digs, which the game's own aim then finds. */
    private static void eye(Minecraft mc) {
        var eye = new ArmorStand(mc.level, X + 3.1, Y - 0.35, Z + 3.3);
        double dx = X + 0.75 - eye.getX(), dy = Y + 0.75 - eye.getEyeY(), dz = Z + 1.9 - eye.getZ();
        eye.setYRot((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90));
        eye.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        eye.setOldPosAndRot();
        eye.setYHeadRot(eye.getYRot());
        eye.yHeadRotO = eye.getYRot();
        mc.setCameraEntity(eye);
    }

    private static void arm(Minecraft mc, Consumer<Consumer<ServerPlayer>> onServer, String arm, int t) {
        if (mc.screen != null) mc.setScreen(null);
        mc.setWindowActive(true);
        mc.mouseHandler.grabMouse();
        mc.player.setYRot(0);
        mc.player.setXRot(25);
        if (t == 0) {
            eye(mc);
            onServer.accept(p -> {
                Genome g = Presets.ALL.get("biped").apply(new UUID(49, ARMS.indexOf(arm)));
                for (String id : List.of("eyes_basic", arm)) g = GenomeEdits.addPart(g, PartDataLoader.INSTANCE.get("primordia:" + id).orElseThrow());
                Forms.set(p, Optional.of(g));
                p.teleportTo(p.serverLevel(), X + 0.5, Y, Z + 0.5, 0, 25);
                p.setHealth(p.getMaxHealth());
            });
            hold(onServer, Items.IRON_PICKAXE, Items.AIR);
        }
        mc.options.keyAttack.setDown(t >= 42 && t < 74);
        mc.options.keyUse.setDown(t >= 90 && t < 112 || t >= 126 && t < 152 || t >= 168 && t < 188);
        if (t == 42) net.minecraft.client.KeyMapping.click(mc.options.keyAttack.getKey()); // the game begins to dig with the press, not with the button held
        switch (t) {
            case 40 -> DevShots.shot(mc, "looks-arm-" + arm + "-1-holds");
            case 56, 60, 64 -> DevShots.shot(mc, "looks-arm-" + arm + "-2-digs-" + t);
            case 66 -> LOG.info("Shots: {} digs: {}", arm, mc.gameMode.isDestroying());
            case 76 -> hold(onServer, Items.GOLDEN_APPLE, Items.TORCH);
            case 108 -> {
                DevShots.shot(mc, "looks-arm-" + arm + "-3-eats");
                LOG.info("Shots: {} eats: {}", arm, mc.player.isUsingItem());
            }
            case 113 -> hold(onServer, Items.BOW, Items.AIR);
            case 150 -> {
                DevShots.shot(mc, "looks-arm-" + arm + "-4-bow");
                LOG.info("Shots: {} draws: {}", arm, mc.player.isUsingItem());
            }
            case 155 -> hold(onServer, Items.IRON_SWORD, Items.SHIELD);
            case 166 -> DevShots.shot(mc, "looks-arm-" + arm + "-5-sword");
            case 184 -> DevShots.shot(mc, "looks-arm-" + arm + "-6-blocks");
            case 190 -> hold(onServer, Items.OAK_LOG, Items.LANTERN);
            case 205 -> DevShots.shot(mc, "looks-arm-" + arm + "-7-carries");
            default -> { }
        }
    }

    // ---- rows of creatures ----------------------------------------------------------------------------------------------

    private static Genome wild(ServerLevel level, String land, int slot) {
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(land)));
        return WildSpawns.designFor(level, "minecraft:" + land, biome, slot);
    }

    /** The species of a body shape of 0.50.0 that comes to this land in every world. */
    private static Genome newcomer(ServerLevel level, String land) {
        var biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(ResourceKey.create(Registries.BIOME, ResourceLocation.withDefaultNamespace(land)));
        var niche = dev.primordia.neoforge.wild.spawn.NicheSpecies.resolve(level, biome).niches().stream().filter(x -> x.since() >= 3).findFirst().orElseThrow();
        return WildSpawns.designForNiche(level, "minecraft:" + land, biome, niche);
    }

    private static void trim(ServerLevel level, ItemStack worn, int i) {
        var materials = level.registryAccess().registryOrThrow(Registries.TRIM_MATERIAL).holders().toList();
        var patterns = level.registryAccess().registryOrThrow(Registries.TRIM_PATTERN).holders().toList();
        worn.set(net.minecraft.core.component.DataComponents.TRIM, new net.minecraft.world.item.armortrim.ArmorTrim(materials.get(i % materials.size()), patterns.get(i % patterns.size())));
    }

    private static void row(ServerPlayer p, int n) {
        ServerLevel level = p.serverLevel();
        there.forEach(c -> c.discard());
        there.clear();
        List<Genome> who = new ArrayList<>();
        int k = n - LANDS.size();
        int worn3 = k - 7 - PARTS.size(); // 0 and 1: armour of every make, 2: with trims, 3: the newcomers, who wear nothing
        if (worn3 == 3) for (String land : List.of("desert", "jungle", "plains", "forest")) who.add(newcomer(level, land));
        else if (k < 0) for (int i = 0; i < WildSpawns.SPECIES_PER_BIOME; i++) who.add(wild(level, LANDS.get(n), i));
        else if (k < 4) for (int i = 0; i < 6; i++) who.add(CoatPatterns.individual(wild(level, LANDS.get(k), 0), i));
        else if (k == 4) for (int land = 0; who.size() < 5; land++) {
            Genome g = wild(level, LANDS.get(land), 1);
            for (long roll = 0; roll < 5000; roll++) {
                Genome odd = WildDesigns.oddEyed(g, roll, PartDataLoader.INSTANCE);
                if (odd != g) {
                    who.add(odd);
                    break;
                }
            }
        }
        else if (k >= 7 + PARTS.size()) for (int i = 0; i < ARMOUR.size(); i++) who.add(wild(level, LANDS.get(i + ARMOUR.size() * (worn3 % 2)), 0));
        else if (k >= 5 + PARTS.size()) for (String arm : ARMS.subList((k - 5 - PARTS.size()) * 7, (k - 4 - PARTS.size()) * 7))
            who.add(GenomeEdits.addPart(Presets.ALL.get("biped").apply(new UUID(51, k)), PartDataLoader.INSTANCE.get("primordia:" + arm).orElseThrow()));
        else for (String id : PARTS.get(k - 5)) {
            Genome g = Presets.ALL.get("starter").apply(new UUID(50, k));
            var def = PartDataLoader.INSTANCE.get("primordia:" + id).orElseThrow();
            if (id.startsWith("mouth_") || id.startsWith("eyes_")) { // in the place of the one it has
                String slot = id.startsWith("mouth_") ? ":mouth_" : ":eyes_";
                g = g.withParts(g.parts().stream().filter(x -> !x.partId().contains(slot)).toList());
            }
            who.add(GenomeEdits.addPart(g, def));
        }
        double gap = 2.6, left = X + 0.5 - gap * (who.size() - 1) / 2;
        for (int i = 0; i < who.size(); i++) {
            CreatureEntity c = Primordia.CREATURE.get().create(level);
            c.setGenome(who.get(i));
            c.setNoAi(true);
            c.setInvulnerable(true);
            c.setAggressive(k == 5 + PARTS.size() || k == 6 + PARTS.size()); // a foe about: its arms come up
            c.moveTo(left + i * gap, Y, Z, -35, 0);
            c.setYHeadRot(-35);
            c.setYBodyRot(-35);
            if (worn3 >= 0 && worn3 < 3) for (int s = 0; s < 4; s++) {
                ItemStack worn = new ItemStack(ARMOUR.get(i).get(s));
                if (s == 1) worn.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, i == 4);
                if (worn3 == 2) trim(level, worn, i);
                c.setItemSlot(WORN.get(s), worn);
            }
            level.addFreshEntity(c);
            there.add(c);
        }
        LOG.info("Shots: looks {}: {}", name(n), who.stream().map(g -> g.parts().stream().map(x -> x.partId().replace("primordia:", "")).toList() + " " + g.paint().pattern()).toList());
        CivShotsWorld.view(p, X + 0.5, Y + 2.2, Z + Math.max(7.5, who.size() * 1.35), X + 0.5, Y + 0.7, Z);
    }
}
