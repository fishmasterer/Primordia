package dev.primordia.neoforge.work;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.content.LoadReport;
import dev.primordia.core.work.Blueprint;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Blueprints from {@code data/<ns>/blueprints/*.json} (format: {@link Blueprint}), loaded, reloaded and synced through
 * the shared content pipeline. A blueprint naming a block that doesn't exist is reported by {@code /primordia content}
 * and skipped.
 */
public final class Blueprints {
    private Blueprints() {}

    public static final ContentRegistry<Blueprint> REGISTRY = new ContentRegistry<Blueprint>("blueprints")
            .validator((id, bp, all, problem) -> {
                for (String block : bp.cost().keySet()) {
                    ResourceLocation rl = ResourceLocation.tryParse(block);
                    if (rl == null || !BuiltInRegistries.BLOCK.containsKey(rl)) problem.accept("unknown block " + block);
                }
            });

    /** The file as written; turned into a {@link Blueprint} on load. */
    public record BlueprintJson(Optional<String> name, Map<String, String> palette, List<List<String>> layers,
                                Optional<List<Integer>> anchor) {
        public static final Codec<BlueprintJson> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("name").forGetter(BlueprintJson::name),
                Codec.unboundedMap(Codec.STRING, Codec.STRING).fieldOf("palette").forGetter(BlueprintJson::palette),
                Codec.STRING.listOf().listOf().fieldOf("layers").forGetter(BlueprintJson::layers),
                Codec.INT.listOf(3, 3).optionalFieldOf("anchor").forGetter(BlueprintJson::anchor)
        ).apply(i, BlueprintJson::new));
    }

    public static void register() {
        // Your town's buildings in the city-design forms, one per kind and wood (TownForms); kept off the Plans list.
        dev.primordia.core.civ.TownForms.all().forEach(REGISTRY::builtin);
        ContentPipeline.register(new ContentType<>("blueprints", BlueprintJson.CODEC, Blueprints::accept));
    }

    private static LoadReport accept(Map<String, BlueprintJson> decoded, List<String> problems) {
        Map<String, Blueprint> ok = new LinkedHashMap<>();
        List<String> all = new ArrayList<>(problems);
        decoded.forEach((id, j) -> {
            try {
                int[] anchor = j.anchor().map(a -> new int[]{a.get(0), a.get(1), a.get(2)}).orElse(null);
                ok.put(id, Blueprint.of(j.name().orElse(id), j.palette(), j.layers(), anchor));
            } catch (IllegalArgumentException ex) {
                all.add(id + ": " + ex.getMessage());
            }
        });
        return REGISTRY.load(ok, all);
    }

    /** Town forms beyond the plain ones (a colour of its own, a kind of House, a third storey), made the first time one is asked for. */
    private static final Map<String, Optional<Blueprint>> FORMS = new java.util.concurrent.ConcurrentHashMap<>();

    /** A raised building's blueprint and the level 1 one it was made from: made again when a reload brings another. */
    private record Raised(Blueprint base, Blueprint made) {}

    private static final Map<String, Raised> RAISED = new java.util.concurrent.ConcurrentHashMap<>();

    public static Optional<Blueprint> get(String id) {
        int level = dev.primordia.core.civ.BuildingLevels.levelOf(id);
        if (level == 1) return plain(id);
        Optional<Blueprint> base = plain(dev.primordia.core.civ.BuildingLevels.baseOf(id));
        if (base.isEmpty()) return base;
        Raised r = RAISED.get(id);
        if (r == null || r.base() != base.get()) RAISED.put(id, r = new Raised(base.get(), dev.primordia.core.civ.BuildingLevels.dress(dev.primordia.core.civ.BuildingLevels.baseOf(id), base.get(), level)));
        return Optional.of(r.made());
    }

    /** Towns' own plans ({@link dev.primordia.core.civ.OwnPlan}) this side knows. Their ids come from their blocks, so an entry never goes stale. */
    private static final Map<String, Blueprint> OWN = new java.util.concurrent.ConcurrentHashMap<>();

    /** Makes a town's own plan known here: the server's on loading and copying, a client's when it is sent one. */
    public static void own(dev.primordia.core.civ.OwnPlan plan) {
        try {
            OWN.computeIfAbsent(plan.id(), k -> plan.blueprint());
        } catch (IllegalArgumentException e) {
            com.mojang.logging.LogUtils.getLogger().warn("A town's own plan \"{}\" can't be read: {}", plan.name(), e.getMessage());
        }
    }

    /** Lets go of own plans nothing uses any more. */
    public static void forgetOwn(java.util.Collection<String> ids) {
        ids.forEach(OWN::remove);
    }

    private static Optional<Blueprint> plain(String id) {
        if (id != null && id.startsWith(dev.primordia.core.civ.OwnPlan.PREFIX)) return Optional.ofNullable(OWN.get(id));
        if (dev.primordia.core.tribe.HutRoom.isRoom(id)) return dev.primordia.core.tribe.HutRoom.blueprint(id);
        Optional<Blueprint> known = REGISTRY.get(id);
        Optional<dev.primordia.core.tribe.HutKind> reef = known.isPresent() ? Optional.empty() : dev.primordia.core.tribe.ReefHut.kind(id);
        if (reef.isPresent()) {
            Optional<Blueprint> land = REGISTRY.get(reef.get().blueprint());
            if (land.isEmpty()) return land;
            Raised r = RAISED.get(id);
            if (r == null || r.base() != land.get()) RAISED.put(id, r = new Raised(land.get(), dev.primordia.core.tribe.ReefHut.of(reef.get(), land.get())));
            return Optional.of(r.made());
        }
        if (known.isPresent() || id == null || !id.startsWith(dev.primordia.core.civ.TownForms.PREFIX)) return known;
        Optional<Blueprint> made = FORMS.get(id);
        if (made == null) {
            made = dev.primordia.core.civ.TownForms.parse(id).map(dev.primordia.core.civ.TownForms.Form::blueprint);
            if (made.isPresent()) FORMS.put(id, made); // only real forms are kept, so a bad id can't fill it
        }
        return made;
    }

    /** Ids in a stable order, for cycling on the Building Plans. */
    public static List<String> ids() {
        return REGISTRY.all().keySet().stream().filter(id -> !id.startsWith(dev.primordia.core.civ.TownForms.PREFIX)).sorted().toList();
    }
}
