package dev.primordia.neoforge.client;

import com.mojang.logging.LogUtils;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.remains.OldBones;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** {@code -Pshots=bones}: a player dies on flat land, hatches again, follows the scent and the birds, and digs their things up with the game's own key. */
final class BonesShots {
    private BonesShots() {}

    private static final Logger LOG = LogUtils.getLogger();
    private static net.minecraft.world.phys.Vec3 bones;

    private static Genome body(UUID by) {
        return new Genome(Genome.CURRENT_FORMAT, new UUID(7, 9), "Digger", by,
                List.of(new SpineSegment(0, 0.2, 8), new SpineSegment(0.5, 0.32, 0), new SpineSegment(1, 0.24, 6)), 1.4,
                List.of(p("leg_stout", 0.25, 90, true), p("leg_stout", 0.72, 90, true), p("mouth_fangs", 1, 0, false),
                        p("eyes_basic", 0.95, 30, true), p("detail_antlers", 0.93, 0, false), p("spikes_back", 0.5, 0, false)),
                new Paint(0x3E7C8C, 0xE8D9A8, 0xD9573B, "stripes"), 1, 0);
    }

    private static PartPlacement p(String id, double seg, double angle, boolean mirror) { return new PartPlacement("primordia:" + id, seg, angle, Vec3.ZERO, 1, mirror); }

    /** Stands the player so far from the bones, facing them or a little over them. */
    private static void stand(Minecraft mc, double off, double over) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayer(mc.player.getUUID());
            ServerLevel level = p.serverLevel();
            int x = (int) Math.floor(bones.x - off * 0.8), z = (int) Math.floor(bones.z - off * 0.6);
            level.getChunk(x >> 4, z >> 4);
            p.teleportTo(level, x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5, 0, 0);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, bones.add(0, over, 0));
        });
    }

    static boolean run(Minecraft mc, int tick) {
        var server = mc.getSingleplayerServer();
        if (server == null) return true;
        mc.getToasts().clear();
        switch (tick) {
            case 40 -> {
                mc.getWindow().setWindowed(1708, 960);
                mc.options.renderDistance().set(10);
                mc.options.guiScale().set(3);
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                mc.resizeDisplay();
                server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
                    ServerLevel level = p.serverLevel();
                    level.setDayTime(3500);
                    BlockPos at = p.blockPosition();
                    level.getChunk(at);
                    Forms.set(p, Optional.of(body(p.getUUID())));
                    p.setGameMode(GameType.SURVIVAL);
                    p.teleportTo(level, at.getX() + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), at.getZ() + 0.5, 200, 0);
                    p.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
                    p.getInventory().setItem(1, new ItemStack(Items.BREAD, 12));
                    p.getInventory().setItem(3, new ItemStack(Items.TORCH, 40));
                    p.getInventory().setItem(20, new ItemStack(Items.DIAMOND, 9));
                    p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                });
            }
            case 300 -> {
                DevShots.shot(mc, "bones-1-alive");
                server.execute(() -> {
                    ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
                    p.serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, server);
                    p.hurt(p.damageSources().genericKill(), Float.MAX_VALUE);
                    bones = OldBones.of(p).getFirst().place();
                    LOG.info("Shots: bones at {}: {}", bones, OldBones.of(p).getFirst().kept());
                });
            }
            case 340 -> mc.player.respawn();
            case 380 -> {
                mc.setScreen(null);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                stand(mc, 70, 10);
            }
            case 520 -> DevShots.shot(mc, "bones-2-far");
            case 530 -> stand(mc, 13, 1);
            case 640 -> DevShots.shot(mc, "bones-3-scent");
            case 650 -> stand(mc, 4, 0.3);
            case 720 -> DevShots.shot(mc, "bones-4-near");
            case 725 -> {
                stand(mc, 2.8, 0.3);
            }
            case 780 -> DevShots.shot(mc, "bones-5-look");
            case 785 -> mc.options.keyUse.setDown(true);
            case 805 -> DevShots.shot(mc, "bones-6-dig");
            case 870 -> {
                mc.options.keyUse.setDown(false);
                DevShots.shot(mc, "bones-7-back");
                LOG.info("Shots: bones dug, the bag: {}", mc.player.getInventory().items.stream().filter(i -> !i.isEmpty()).toList());
            }
            case 890 -> { return true; }
            default -> { }
        }
        return false;
    }
}
