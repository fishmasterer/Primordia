package dev.primordia.neoforge.network;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.StatCalculator;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * Client → server: "evolve my creature into this genome". Sent by the editor's Save button.
 * The server re-validates everything and charges DNA; the client's numbers are never trusted.
 */
public record SaveGenomePayload(int entityId, Genome genome) implements CustomPacketPayload {
    public static final Type<SaveGenomePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "save_genome"));

    public static final StreamCodec<ByteBuf, SaveGenomePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SaveGenomePayload::entityId,
            ByteBufCodecs.fromCodec(GenomeCodecs.GENOME), SaveGenomePayload::genome,
            SaveGenomePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SaveGenomePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (player.level().getEntity(msg.entityId()) instanceof dev.primordia.neoforge.voyage.ShipEntity ship) { // a species made aboard
                dev.primordia.neoforge.voyage.CreatureTools.make(player, ship, msg.genome());
                return;
            }
            Result r;
            if (msg.entityId() == player.getId()) { r = applySelfEdit(player, msg.genome()); dev.primordia.neoforge.form.EditorSafety.closed(player); }
            else if (player.level().getEntity(msg.entityId()) instanceof CreatureEntity creature) r = applyEdit(player, creature, msg.genome());
            else return;
            player.displayClientMessage(Component.literal(r.message()), true);
            if (r.ok() && msg.entityId() == player.getId() && !dev.primordia.neoforge.stage.Stages.isSpawnling(player))
                dev.primordia.neoforge.progress.Prompts.done(player, dev.primordia.core.journal.InstinctPrompts.Prompt.NEST);
        });
    }

    public record Result(boolean ok, String message, int cost) {}

    /**
     * Saving your own body: you must be at a Nest, and a body you live in needs a mouth to eat and a way to move.
     * Validation and DNA work exactly as for creatures.
     */
    public static Result applySelfEdit(ServerPlayer player, Genome proposed) {
        Genome before = dev.primordia.neoforge.form.Forms.genome(player).orElse(null);
        if (before == null) return new Result(false, "Hatch at a Nest first.", 0);
        if (dev.primordia.neoforge.stage.Stages.isSpawnling(player)) return applySwimEdit(player, before, proposed);
        if (!dev.primordia.neoforge.stage.Stages.allows(player, dev.primordia.core.stage.StageRules.Feature.LAND_EDITOR))
            return new Result(false, "You can't reshape your body in this stage.", 0);
        if (!dev.primordia.neoforge.entity.NestBlock.nestNear(player.level(), player.blockPosition()))
            return new Result(false, "You can only evolve at your Nest.", 0);
        if (dev.primordia.core.progress.Diet.of(proposed, PartDataLoader.INSTANCE) == dev.primordia.core.progress.Diet.NONE)
            return new Result(false, "Your body needs a mouth.", 0);
        Validated v = validateAndCharge(player, before, proposed);
        if (!v.result().ok()) return v.result();
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(v.genome()));
        EvolutionData after = Evolution.get(player); // you've now seen every part you have: the Nest hint clears
        Evolution.set(player, after.withGoals(after.goals().withSeenParts(after.unlockedParts())));
        dev.primordia.neoforge.tribe.Tribes.refreshCopy(player); // kin hatched from now on wear the new body
        dev.primordia.neoforge.stage.Transitions.award(player, "discover/evolve");
        dev.primordia.neoforge.data.Journals.note(player, dev.primordia.core.journal.Chronicle.Kind.EVOLVED, v.genome().name(), String.valueOf(v.genome().generation()));
        return v.result();
    }

    /** The Swim Editor: anywhere in water, swim parts reached by growth only, and the usual checks and DNA. */
    static Result applySwimEdit(ServerPlayer player, Genome before, Genome proposed) {
        if (!dev.primordia.neoforge.tidepool.TidePool.inWater(player)) return new Result(false, "Evolve in the water.", 0);
        int step = dev.primordia.neoforge.tidepool.TidePool.data(player).step();
        if (!dev.primordia.core.tidepool.SwimParts.allowed(proposed, step, dev.primordia.neoforge.data.Evolution.get(player).unlockedParts()))
            return new Result(false, "Only swim parts you have grown into or found can go on a Spawnling.", 0);
        if (dev.primordia.core.progress.Diet.of(proposed, PartDataLoader.INSTANCE) == dev.primordia.core.progress.Diet.NONE)
            return new Result(false, "Your body needs a mouth.", 0);
        // As in the cell stage: a new body takes a mate. Call one (V) and swim to it, then save.
        if (!dev.primordia.neoforge.tidepool.Mates.maySave(player))
            return new Result(false, "Find a mate to evolve: call one, then swim to it.", 0);
        Validated v = validateAndCharge(player, before, proposed);
        if (!v.result().ok()) return v.result();
        dev.primordia.neoforge.form.Forms.set(player, java.util.Optional.of(v.genome()));
        dev.primordia.neoforge.tidepool.Mates.hatched(player);
        return v.result();
    }

    public record Validated(Result result, Genome genome) {}

    /** Checks a body for one the player may build out of {@code before}, and takes or gives back the DNA between them. */
    public static Validated validateAndCharge(ServerPlayer player, Genome before, Genome proposed) {
        EvolutionData data = Evolution.get(player);
        var context = new GenomeValidator.PlayerContext(data.unlockedParts(), data.dna(), data.complexityCap());
        List<GenomeValidator.Violation> problems = GenomeValidator.validate(before, proposed, PartDataLoader.INSTANCE, context);
        if (!problems.isEmpty()) return new Validated(new Result(false, problems.get(0).message(), 0), null);
        int cost = StatCalculator.editCost(before, proposed, PartDataLoader.INSTANCE);
        var paid = data.spend(cost);
        if (paid.isEmpty()) return new Validated(new Result(false, "Not enough DNA: this body costs " + cost + ".", 0), null);
        Evolution.set(player, paid.get());
        // A pattern worn until now stays this player's to put back on.
        if (before != null && before.paint() != null && !dev.primordia.core.genome.CoatPatterns.known(before.paint().pattern(), data.unlockedParts()))
            Evolution.set(player, Evolution.get(player).unlock(dev.primordia.core.genome.CoatPatterns.unlockId(before.paint().pattern())));
        Genome base = before != null ? before : proposed;
        Genome result = new Genome(base.format(), base.id(), dev.primordia.core.genome.GenomeEdits.cleanName(proposed.name(), before != null ? before.name() : "Creature"), base.author(),
                proposed.segments(), proposed.spineLength(), proposed.parts(),
                proposed.paint(), base.generation() + 1, Math.max(0, base.dnaSpent() + cost), proposed.build());
        if (cost > 0) dev.primordia.neoforge.progress.DailyInstincts.record(player, dev.primordia.core.progress.Instincts.Kind.EVOLVE);
        return new Validated(new Result(true, cost > 0 ? "Evolved! Spent " + cost + " DNA." : cost < 0 ? "Body updated. " + -cost + " DNA refunded." : "Body updated.", cost), result);
    }

    /** The whole server-side save: ownership, distance, validation, DNA, then the new genome. */
    public static Result applyEdit(ServerPlayer player, CreatureEntity creature, Genome proposed) {
        if (!creature.isOwnedBy(player)) return new Result(false, "That creature isn't yours.", 0);
        // Kin have the bodies of their jobs: taking parts off one, which it then grows again, would give DNA for nothing.
        if (dev.primordia.neoforge.tribe.TribeRoles.tribeOf(creature).flatMap(t -> t.find(creature.getUUID())).filter(m -> m.kin()).isPresent())
            return new Result(false, "Shape the bodies of your kin at the Totem.", 0);
        if (creature.distanceToSqr(player) > 16 * 16) return new Result(false, "Too far from your creature.", 0);

        Genome before = creature.genome().orElse(null);
        EvolutionData data = Evolution.get(player);
        var context = new GenomeValidator.PlayerContext(data.unlockedParts(), data.dna(), data.complexityCap());
        List<GenomeValidator.Violation> problems = GenomeValidator.validate(before, proposed, PartDataLoader.INSTANCE, context);
        if (!problems.isEmpty()) return new Result(false, problems.get(0).message(), 0);

        int cost = StatCalculator.editCost(before, proposed, PartDataLoader.INSTANCE);
        var paid = data.spend(cost);
        if (paid.isEmpty()) return new Result(false, "Not enough DNA: this body costs " + cost + ".", 0);
        Evolution.set(player, paid.get());
        // Identity fields come from the server's copy; only the body, paint and name come from the client.
        Genome base = before != null ? before : proposed;
        creature.setGenome(new Genome(base.format(), base.id(), dev.primordia.core.genome.GenomeEdits.cleanName(proposed.name(), before != null ? before.name() : "Creature"), base.author(),
                proposed.segments(), proposed.spineLength(), proposed.parts(),
                proposed.paint(), base.generation() + 1, Math.max(0, base.dnaSpent() + cost), proposed.build()));
        return new Result(true, cost > 0 ? "Evolved! Spent " + cost + " DNA." : cost < 0 ? "Creature updated. " + -cost + " DNA refunded." : "Creature updated.", cost);
    }
}
