package dev.primordia.neoforge.debug;

import dev.primordia.core.debug.TestGuides;
import dev.primordia.core.nest.NestNeeds;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.nest.NestCare;
import dev.primordia.neoforge.nest.NestLedger;
import dev.primordia.neoforge.nest.NestUpgrades;
import dev.primordia.neoforge.nest.PackSkills;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.nest.Resident;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Voids;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The sections of the op debug overlay: {@code world} is the older one ({@link DebugTools#overlay}); the rest are
 * here. To show something new, add a line to its section's method: the menu and the commands need no change.
 */
final class TestOverlay {
    private TestOverlay() {}

    static final String WORLD = "world", BOSS = "boss", PACK = "pack", NEST = "nest", GUIDE = "guide";
    static final List<String> SECTIONS = List.of(GUIDE, BOSS, PACK, NEST, WORLD);
    static final double RANGE = 64;

    /** Damage each fighter has done to a boss since it was last at full health, by boss and then by name. */
    private static final ServerScoped<Map<UUID, Map<String, Float>>> DAMAGE = ServerScoped.of(HashMap::new); // memory-only: debug overlay tally

    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            LivingEntity hurt = e.getEntity();
            if (hurt.level().isClientSide || !boss(hurt)) return;
            Entity by = e.getSource().getEntity();
            DAMAGE.get().computeIfAbsent(hurt.getUUID(), k -> new HashMap<>()).merge(by == null ? "other" : by.getName().getString(), e.getNewDamage(), Float::sum);
            if (hurt.isDeadOrDying()) DAMAGE.get().remove(hurt.getUUID());
        });
    }

    private static boolean boss(LivingEntity e) {
        return e instanceof Voids.CorsairEntity || e instanceof CreatureEntity c && (c.isAlpha() || c.isApex() || c.isGiant());
    }

    static List<String> lines(ServerPlayer p, Set<String> on) {
        List<String> out = new ArrayList<>();
        if (on.contains(GUIDE)) out.addAll(guide(p));
        if (on.contains(BOSS)) out.addAll(boss(p));
        if (on.contains(PACK)) out.addAll(pack(p));
        if (on.contains(NEST)) out.addAll(nest(p));
        return out;
    }

    // ---- guide --------------------------------------------------------------------------------------------------

    /** Letters to a line: the overlay doesn't wrap. */
    private static final int WRAP = 52;

    /** The steps of the system being tried, with what should happen after each. */
    static List<String> guide(ServerPlayer p) {
        Optional<TestGuides.Guide> g = TestTools.trying(p);
        if (g.isEmpty()) return List.of("# Try it", "Press U and pick a system to try");
        List<String> out = new ArrayList<>(List.of("# Try it: " + g.get().title()));
        int n = 1;
        for (TestGuides.Step s : g.get().steps()) {
            wrap(out, n++ + ". ", s.action());
            wrap(out, "    > ", s.expect());
        }
        return out;
    }

    private static void wrap(List<String> out, String before, String text) {
        StringBuilder line = new StringBuilder(before);
        String indent = " ".repeat(before.length());
        for (String word : text.split(" ")) {
            if (line.length() > before.length() && line.length() + word.length() > WRAP) {
                out.add(line.toString().stripTrailing());
                line = new StringBuilder(indent);
            }
            line.append(word).append(' ');
        }
        out.add(line.toString().stripTrailing());
    }

    // ---- boss ---------------------------------------------------------------------------------------------------

    static List<String> boss(ServerPlayer p) {
        List<String> out = new ArrayList<>(List.of("# Bosses"));
        List<LivingEntity> near = p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(RANGE), e -> e.isAlive() && boss(e));
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
        if (near.isEmpty()) out.add("None within " + (int) RANGE + " blocks");
        for (LivingEntity e : near.subList(0, Math.min(3, near.size()))) {
            out.add(e.getName().getString() + "  " + fight(e) + "  " + (int) e.distanceTo(p) + "m");
            if (e instanceof CreatureEntity c) {
                var r = c.recovery();
                out.add("  " + (r.recovering() ? "recovering" : r.fighting() ? "fighting" : "at rest") + ", after " + DebugTools.describe(p, c.getTarget()));
                long now = c.level().getGameTime();
                r.fighters().forEach((who, at) -> out.add("  in the fight: " + who.getName().getString() + ", last blow " + (now - at) / 20 + "s ago"));
                c.threat().scores().entrySet().stream().sorted(Map.Entry.<LivingEntity, Double>comparingByValue().reversed()).limit(5)
                        .forEach(t -> out.add(String.format(Locale.ROOT, "  threat: %s %.0f", t.getKey().getName().getString(), t.getValue())));
            }
            if (e.getHealth() >= e.getMaxHealth()) DAMAGE.get().remove(e.getUUID());
            Map<String, Float> done = DAMAGE.get().getOrDefault(e.getUUID(), Map.of());
            done.entrySet().stream().sorted(Map.Entry.<String, Float>comparingByValue().reversed()).limit(5)
                    .forEach(d -> out.add(String.format(Locale.ROOT, "  damage: %s %.0f", d.getKey(), d.getValue())));
        }
        return out;
    }

    /** Health, attack and armour as they are now, with every bonus counted. */
    private static String fight(LivingEntity e) {
        return String.format(Locale.ROOT, "hp %.0f/%.0f (%.0f%%)  atk %.1f  arm %.1f", e.getHealth(), e.getMaxHealth(), 100 * e.getHealth() / Math.max(1, e.getMaxHealth()),
                e.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? e.getAttributeValue(Attributes.ATTACK_DAMAGE) : 0, e.getAttributeValue(Attributes.ARMOR));
    }

    // ---- pack ---------------------------------------------------------------------------------------------------

    static List<String> pack(ServerPlayer p) {
        List<String> out = new ArrayList<>(List.of("# Companions"));
        out.add("You  " + fight(p));
        List<CreatureEntity> mine = TestTools.pack(p);
        if (mine.isEmpty()) out.add("No companions within " + (int) RANGE + " blocks");
        for (CreatureEntity c : mine.subList(0, Math.min(6, mine.size()))) {
            var skill = PackSkills.skill(c);
            out.add(c.getName().getString() + "  " + fight(c) + String.format(Locale.ROOT, "  might %.0f", c.might()));
            out.add("  " + (c.isDowned() ? "DOWNED " + c.downedSecondsLeft() + "s" : c.order().name().toLowerCase(Locale.ROOT)) + ", bond " + c.bond.value() + ", skill "
                    + (skill.role().isEmpty() ? "none" : skill.role() + (skill.strong() ? " (strong)" : "")) + ", after " + DebugTools.describe(p, c.getTarget()));
        }
        return out;
    }

    // ---- Nest ---------------------------------------------------------------------------------------------------

    static List<String> nest(ServerPlayer p) {
        List<String> out = new ArrayList<>(List.of("# Nest"));
        Optional<NestBlockEntity> found = nearest(p);
        if (found.isEmpty()) {
            out.add("None of yours is loaded in this world");
            return out;
        }
        NestBlockEntity nest = found.get();
        NestNeeds.Look look = NestCare.look(nest);
        out.add("Level " + nest.nestLevel() + (nest.isCamp() ? " camp" : "") + ", " + nest.residentCount() + "/" + nest.residentCapacity() + " live here, "
                + (nest.yard().thriving() ? "Thriving today" : "not Thriving today"));
        for (NestNeeds.Need n : NestNeeds.Need.values())
            out.add("  " + n.name().toLowerCase(Locale.ROOT) + " " + look.have(n) + " of " + look.wants(n) + (look.met(n) ? "" : "  SHORT"));
        out.add("  food for " + look.days() + " days, store " + nest.yard().store().used() + "/" + nest.yard().store().open() + " slots");
        for (Resident r : nest.residents().values())
            out.add("  " + r.name() + ": " + (r.working().isEmpty() ? "no role" : r.working()) + (nest.isUnfed(r.id()) ? ", UNFED" : ""));
        NestUpgrades.goals(p, nest).forEach(g -> out.add("  next level: " + g.key() + " " + g.have() + "/" + g.need()));
        Raids.Raid raid = Raids.raidOn(p.getUUID());
        if (raid != null) out.add("  RAID by " + raid.name + (raid.spawned() ? ": " + raid.raiders.stream().filter(LivingEntity::isAlive).count() + " left" : " in " + raid.warning(p.server) / 20 + "s"));
        return out;
    }

    /** The player's nearest Nest that is loaded in their world. */
    static Optional<NestBlockEntity> nearest(ServerPlayer p) {
        return NestLedger.ownedBy(p.server, p.getUUID()).stream()
                .filter(at -> at.dimension() == p.level().dimension() && p.level().isLoaded(at.pos()))
                .sorted(Comparator.comparingDouble((GlobalPos at) -> at.pos().distSqr(p.blockPosition())))
                .map(at -> p.level().getBlockEntity(at.pos()) instanceof NestBlockEntity n ? n : null)
                .filter(java.util.Objects::nonNull).findFirst();
    }
}
