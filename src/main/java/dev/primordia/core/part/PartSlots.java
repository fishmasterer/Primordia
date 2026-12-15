package dev.primordia.core.part;

import dev.primordia.core.content.ContentRegistry;

/**
 * Datapack part slots ({@code data/<namespace>/slots/*.json}) as a {@link ContentRegistry}. Loading it updates
 * what {@link PartSlot#values()} and {@link PartSlot#byId} see. Built-in slots are not in it and can't be
 * redefined.
 */
public final class PartSlots {
    private PartSlots() {}

    public static final ContentRegistry<PartSlot> REGISTRY = new ContentRegistry<PartSlot>("slots")
            .validator((id, slot, all, problem) -> {
                if (!id.contains(":")) problem.accept("slot ids need a namespace");
                if (PartSlot.isBuiltinId(id) && PartSlot.byId(id).orElseThrow() != slot)
                    problem.accept("built-in slots can't be redefined");
                if (slot.displayName().isBlank()) problem.accept("needs a name");
            });

    static {
        REGISTRY.onChange(r -> PartSlot.setDataSlots(r.all().values()));
    }
}
