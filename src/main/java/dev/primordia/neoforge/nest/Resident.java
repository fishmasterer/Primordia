package dev.primordia.neoforge.nest;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.nest.NestService;
import dev.primordia.core.work.Job;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * One creature living at a Nest, as the Nest remembers it: enough to show it, and to work out what it does, while it
 * isn't loaded. {@code role} is the role its owner pinned it to when {@code pinned}, and otherwise the one it was given;
 * {@code working} is the role it has now, which differs while a pinned role isn't open yet. {@code days} is how long it has worked in
 * each role ({@link NestService}). The Nest saves these and the {@link NestLedger} keeps a copy. {@code body} is empty for one saved
 * before bodies were kept, until it is next loaded near the Nest.
 */
public record Resident(UUID id, String name, Optional<Genome> body, String role, boolean pinned, String working, Map<String, Integer> days) {
    public Resident(UUID id, String name, Optional<Genome> body, String role, boolean pinned, String working) {
        this(id, name, body, role, pinned, working, Map.of());
    }

    public Resident(UUID id, String name, Optional<Genome> body) {
        this(id, name, body, "", false, "");
    }

    public static Resident of(CreatureEntity c) {
        // A job from before Nest roles, or one given in the pack, is its owner's pick.
        String pin = !c.work.pin().isEmpty() ? c.work.pin() : c.work.role().isEmpty() && c.work.job() != Job.NONE ? c.work.job().id() : "";
        return new Resident(c.getUUID(), c.getName().getString(), c.genome(), pin.isEmpty() ? c.work.role() : pin, !pin.isEmpty(), c.work.role(), c.work.days());
    }

    /** The same resident with its name and body as they are on {@code c} now. */
    public Resident seen(CreatureEntity c) {
        return new Resident(id, c.getName().getString(), c.genome(), role, pinned, working, days);
    }

    public Resident pin(String to) {
        return new Resident(id, name, body, to.isEmpty() ? working : to, !to.isEmpty(), working, days);
    }

    public Resident working(String now) {
        return new Resident(id, name, body, pinned ? role : now, pinned, now, days);
    }

    /** With these fed working days added to what it has. */
    public Resident served(Map<String, Integer> more) {
        return new Resident(id, name, body, role, pinned, working, NestService.plus(days, more));
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("Id", id);
        t.putString("Name", name);
        body.flatMap(b -> GenomeCodecs.GENOME.encodeStart(NbtOps.INSTANCE, b).result()).ifPresent(b -> t.put("Body", b));
        if (!role.isEmpty()) t.putString("Role", role);
        if (pinned) t.putBoolean("Pinned", true);
        if (!working.isEmpty()) t.putString("Working", working);
        if (!days.isEmpty()) t.put("Days", NestYard.counts(days));
        return t;
    }

    public static Resident load(CompoundTag t) {
        return new Resident(t.hasUUID("Id") ? t.getUUID("Id") : new UUID(0, 0), t.getString("Name"),
                t.contains("Body") ? GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, t.get("Body")).result() : Optional.empty(),
                t.getString("Role"), t.getBoolean("Pinned"), t.getString("Working"), Map.copyOf(NestYard.counts(t.getCompound("Days"))));
    }
}
