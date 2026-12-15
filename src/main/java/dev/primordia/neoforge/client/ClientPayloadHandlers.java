package dev.primordia.neoforge.client;

import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.OpenEditorPayload;
import dev.primordia.neoforge.network.SyncEvolutionPayload;
import dev.primordia.neoforge.network.SyncPartsPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashSet;

/**
 * Client-side handlers for server → client payloads. Only ever called on the client: the common
 * registration wraps each call in a lambda, so a dedicated server never loads this class.
 */
public final class ClientPayloadHandlers {
    private ClientPayloadHandlers() {}

    public static void syncParts(SyncPartsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            // In single-player the integrated server already filled the shared loader; skip the copy.
            if (Minecraft.getInstance().hasSingleplayerServer()) return;
            PartDataLoader.INSTANCE.acceptSync(msg.parts());
        });
    }

    /** A creature design arrived: store it and show any creatures that were waiting for it. */
    public static void genomeDef(dev.primordia.neoforge.network.GenomeDefPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            dev.primordia.neoforge.species.ClientGenomes.put(msg.key(), msg.genome());
            var level = Minecraft.getInstance().level;
            if (level == null) return;
            for (var e : level.entitiesForRendering()) {
                if (e instanceof CreatureEntity c && c.genomeKey() == msg.key()) c.resolveClientGenome();
            }
        });
    }

    public static void teamInfo(dev.primordia.neoforge.network.TeamInfoPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> TeamScreen.accept(msg));
    }

    public static void syncEvolution(SyncEvolutionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.set(msg.dna(), new HashSet<>(msg.unlocked()), msg.lifetimeDna(), msg.style(), msg.stage()));
    }

    public static void syncForm(dev.primordia.neoforge.network.SyncFormPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ClientForms.set(msg.entityId(), msg.genome(), msg.downed());
            // Keep the client's copy of the body too: hitbox, eye height and gliding are simulated here as well.
            var level = Minecraft.getInstance().level;
            if (level != null && level.getEntity(msg.entityId()) instanceof net.minecraft.world.entity.player.Player p) {
                p.setData(dev.primordia.neoforge.Primordia.FORM, p.getData(dev.primordia.neoforge.Primordia.FORM).withBody(msg.genome()));
                p.refreshDimensions();
            }
        });
    }

    public static void openEditor(OpenEditorPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && msg.entityId() == mc.player.getId()) {
                ClientForms.self().ifPresent(f -> mc.setScreen(new EditorScreen(mc.player, f.genome, msg.draft().orElse(f.genome))));
                return;
            }
            if (mc.level != null && mc.level.getEntity(msg.entityId()) instanceof CreatureEntity creature
                    && creature.genome().isPresent()) {
                mc.setScreen(new EditorScreen(creature));
            }
        });
    }

    public static void combatFeedback(dev.primordia.neoforge.network.CombatFeedbackPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (msg.shake() > 0) CameraShake.start(msg.shake());
            if (msg.slot() >= 0) PlayerFormClient.syncCooldown(msg.slot(), msg.cooldownLeft());
        });
    }
}
