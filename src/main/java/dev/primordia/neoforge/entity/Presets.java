package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** Test bodies for M1: one per gait, so every gait can be checked in-game with /primordia spawn. */
public final class Presets {
    private Presets() {}

    private static PartPlacement p(String id, double seg, double angle, double scale, boolean mirror) {
        return new PartPlacement("primordia:" + id, seg, angle, Vec3.ZERO, scale, mirror);
    }

    private static Genome body(UUID author, String name, double length, List<PartPlacement> parts, Paint paint) {
        return new Genome(Genome.CURRENT_FORMAT, UUID.randomUUID(), name, author,
                List.of(new SpineSegment(0, 0.25, 0), new SpineSegment(0.5, 0.4, -5), new SpineSegment(1, 0.25, 10)),
                length, parts, paint, 1, 0);
    }

    public static final Map<String, Function<UUID, Genome>> ALL = Map.of(
            "starter", a -> body(a, "Starter", 1.2, List.of(
                    p("leg_stout", 0.25, 90, 1.0, true), p("leg_stout", 0.75, 90, 1.0, true),
                    p("mouth_basic", 1.0, 0, 1.0, false), p("eyes_basic", 0.95, 30, 1.0, true)),
                    Paint.DEFAULT),
            "biped", a -> body(a, "Strider", 1.0, List.of(
                    p("leg_fast", 0.5, 90, 1.2, true), p("mouth_basic", 1.0, 0, 1.0, false)),
                    new Paint(0x3E6B5A, 0xE0E0C0, 0x1E2A24, "belly")),
            "hexapod", a -> body(a, "Skitter", 1.8, List.of(
                    p("leg_stout", 0.15, 90, 0.8, true), p("leg_stout", 0.5, 90, 0.8, true),
                    p("leg_stout", 0.85, 90, 0.8, true), p("mouth_crusher", 1.0, 0, 0.9, false)),
                    new Paint(0x2E2A44, 0xA040C0, 0x101018, "spots")),
            "crawler", a -> body(a, "Slug", 1.4, List.of(
                    p("fin_tail", 0.0, 0, 1.0, false), p("eyes_basic", 0.95, 20, 1.0, true)),
                    new Paint(0x8A9A50, 0xD0E080, 0x404820, "gradient")));
}
