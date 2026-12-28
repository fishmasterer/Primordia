package dev.primordia.neoforge.nest;

import dev.primordia.core.nest.NestWork;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.NestWorkPayload;
import dev.primordia.neoforge.network.OpenCreaturesPayload;
import dev.primordia.neoforge.network.OpenWorkPayload;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** The Nest's Work tab on the server: what it shows, and what its buttons do. Every ask is checked again here. */
public final class NestWorkTab {
    private NestWorkTab() {}

    /** Sends the Work tab for {@code nest}. False if the client can't show it, or it is a camp, whose work is the Totem's. */
    public static boolean open(ServerPlayer p, NestBlockEntity nest) {
        return !nest.isCamp() && Net.send(p, view(p, nest));
    }

    public static OpenWorkPayload view(ServerPlayer p, NestBlockEntity nest) {
        boolean owner = nest.isOwner(p);
        List<OpenWorkPayload.Worker> workers = new ArrayList<>();
        if (owner) {
            NestJobs.assign(nest);
            for (Resident r : nest.residents().values()) {
                String task = "", reason = NestJobs.recovers(nest, r.id()) ? NestJobs.RECOVERING : NestPlaces.breathless(p.serverLevel(), nest, r.id()) ? NestJobs.CANT_BREATHE : NestJobs.barred(nest, r) ? NestJobs.BARREN : nest.isUnfed(r.id()) ? NestJobs.UNFED : "";
                if (p.serverLevel().getEntity(r.id()) instanceof CreatureEntity c) {
                    var a = Activities.of(c.getUUID());
                    if (a.job().equals(r.working())) {
                        task = a.task();
                        if (reason.isEmpty()) reason = a.reason();
                    }
                }
                workers.add(new OpenWorkPayload.Worker(r.id(), r.working(), r.pinned(), task, reason));
            }
        }
        return new OpenWorkPayload(nest.getBlockPos(), CreatureMoves.shell(p, nest), new OpenWorkPayload.Ground(nest.auto(), nest.radius(), gives(nest)), workers,
                owner ? CreatureMoves.rows(p, nest) : List.of());
    }

    /** Kinds of goods shown under "This land gives". */
    private static final int SHOWN = 5;

    private static java.util.Map<String, List<String>> gives(NestBlockEntity nest) {
        java.util.Map<String, List<String>> out = new java.util.HashMap<>();
        if (nest.owner() != null) for (String role : dev.primordia.core.nest.NestDawn.EARNERS) out.put(role, nest.yard().land().top(role, SHOWN));
        return out;
    }

    /** A button on the Work tab. Refusals are told on the action bar; the tab is sent again either way. */
    public static void act(ServerPlayer p, NestWorkPayload msg) {
        if (p.distanceToSqr(msg.pos().getCenter()) > CreatureMoves.USE_RANGE * CreatureMoves.USE_RANGE) return;
        if (!(p.level().getBlockEntity(msg.pos()) instanceof NestBlockEntity nest) || !nest.isOwner(p) || nest.isCamp()) return;
        String refusal = null;
        if (msg.from() == NestWorkPayload.AUTO) {
            nest.setAuto(!msg.role().isEmpty());
            NestJobs.assign(nest);
        } else refusal = give(p, nest, msg);
        if (refusal != null) Notify.bar(p, Notify.Tone.DANGER, refusal);
        open(p, nest);
    }

    private static String give(ServerPlayer p, NestBlockEntity nest, NestWorkPayload msg) {
        if (msg.from() != OpenCreaturesPayload.NEST) {
            // Check the role before anyone moves, so a refusal leaves everything where it was.
            boolean fits = NestWork.open(nest.nestLevel()).contains(msg.role()) && CreatureMoves.rows(p, nest).stream()
                    .filter(r -> r.id().equals(msg.id()) && r.place() == msg.from()).findFirst()
                    .map(r -> r.ratings().get(msg.role())).map(x -> x.pips() > 0).orElse(false);
            if (!fits) return "nest.work.cant";
            String why = CreatureMoves.tryMove(p, nest, msg.id(), msg.from(), OpenCreaturesPayload.NEST);
            if (why != null) return why;
        }
        if (!msg.role().isEmpty() && nest.residents().containsKey(msg.id()) && NestJobs.barred(nest, nest.residents().get(msg.id()))) {
            NestJobs.pin(nest, msg.id(), msg.role()); // kept for when it can
            return NestPlaces.breathless(p.serverLevel(), nest, msg.id()) ? "nest.work.cant_breathe" : "nest.work.barren";
        }
        return NestJobs.pin(nest, msg.id(), msg.role()) ? null : "nest.work.cant";
    }
}
