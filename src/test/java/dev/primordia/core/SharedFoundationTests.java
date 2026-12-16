package dev.primordia.core;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.AbilityDef;
import dev.primordia.core.companion.ActiveAbility;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.content.LoadReport;
import dev.primordia.core.editor.EditSession;
import dev.primordia.core.genome.EditHistory;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.GenomeEditRules;
import dev.primordia.core.genome.GenomeEdits;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.ownership.OwnershipRules;
import dev.primordia.core.ownership.Roster;
import dev.primordia.core.ownership.Settlement;
import dev.primordia.core.part.GenomeValidator;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartSlots;
import dev.primordia.core.part.Stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Plain-JVM checks for the shared foundation: the content registry, datapack slots and abilities, shared
 * ownership and the generic editor core. Run with {@code ./gradlew sharedFoundationTests}.
 */
public final class SharedFoundationTests {
    private static int passed, failed;

    static void check(String name, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + name);
        }
    }

    public static void main(String[] args) {
        contentRegistry();
        dataSlots();
        abilities();
        ownership();
        roster();
        editor();
        System.out.println("Shared foundation: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ---- generic content registry -------------------------------------------------------------------------

    static void contentRegistry() {
        ContentRegistry<Integer> r = new ContentRegistry<Integer>("numbers")
                .builtin("t:one", 1)
                .validator((id, v, all, problem) -> {
                    if (v < 0) problem.accept("negative");
                    if (v == 99 && !all.containsKey("t:needed")) problem.accept("needs t:needed");
                });
        List<String> heard = new ArrayList<>();
        r.onChange(x -> heard.add(x.name()));
        check("built-ins are live before any load", r.get("t:one").equals(Optional.of(1)));

        LoadReport rep = r.load(Map.of("t:two", 2, "t:one", 10, "t:bad", -1), List.of("t:broken: bad JSON"));
        check("data overrides a built-in", r.get("t:one").equals(Optional.of(10)));
        check("data adds entries", r.get("t:two").equals(Optional.of(2)));
        check("bad entries are skipped", !r.contains("t:bad"));
        check("decode and validation problems are both reported (" + rep.problems() + ")",
                rep.problems().size() == 2 && rep.problems().stream().anyMatch(p -> p.startsWith("t:bad")));
        check("listeners hear each load", heard.size() == 1);
        check("report counts", rep.live() == 2 && rep.loaded() == 2 && !rep.ok());

        r.load(Map.of("t:one", -5));
        check("a bad override falls back to the built-in", r.get("t:one").equals(Optional.of(1)));
        r.load(Map.of());
        check("removing data restores built-ins only", r.ids().equals(Set.of("t:one")));
        r.load(Map.of("t:needed", 3, "t:x", 99));
        check("cross-references to loaded entries pass", r.contains("t:x"));
        r.load(Map.of("t:needed", -3, "t:x", 99));
        check("an entry pointing at a rejected one is rejected in the second round", !r.contains("t:x") && !r.contains("t:needed"));
    }

    // ---- datapack slots ---------------------------------------------------------------------------------------

    static PartDefinition part(String id, PartSlot slot, double reach) {
        return new PartDefinition(id, slot, 2, 5, new Stats(0, slot.isLocomotion() ? 0.05 : 0, 0, 0, 0, 0), Set.of(), reach);
    }

    static void dataSlots() {
        check("built-ins resolve by any spelling", PartSlot.byId("mouth").orElseThrow() == PartSlot.MOUTH
                && PartSlot.byId("LEG").orElseThrow() == PartSlot.LEG && PartSlot.byId("primordia:fin").orElseThrow() == PartSlot.FIN);
        check("enum-style names stay", PartSlot.MOUTH.name().equals("MOUTH") && PartSlot.DETAIL.ordinal() == 7);

        PartSlot tentacle = new PartSlot("test:tentacle", PartSlot.Kind.LEG, "Tentacle", true, 20, 4);
        PartSlot fake = new PartSlot("primordia:mouth", PartSlot.Kind.DETAIL, "Fake", false, 30, 0);
        LoadReport rep = PartSlots.REGISTRY.load(Map.of("test:tentacle", tentacle, "primordia:mouth", fake));
        check("a datapack slot is live", PartSlot.byId("test:tentacle").orElseThrow() == tentacle);
        check("built-in slots can't be redefined (" + rep.problems() + ")", PartSlot.byId("mouth").orElseThrow() == PartSlot.MOUTH && !rep.ok());
        check("values() lists built-ins then data slots", PartSlot.values().length == 9 && PartSlot.values()[8] == tentacle);
        check("a data slot borrows its kind's rules", tentacle.is(PartSlot.LEG) && tentacle.isLocomotion() && tentacle != PartSlot.LEG);

        // The validator honours the slot's own cap; mirrored parts count twice.
        Map<String, PartDefinition> defs = new HashMap<>();
        for (PartDefinition d : List.of(part("test:tentacle_a", tentacle, 0.3), part("primordia:mouth_basic", PartSlot.MOUTH, 0.2)))
            defs.put(d.id(), d);
        Genome g = GenomeEdits.addPart(CoreTests.genome(List.of()), defs.get("primordia:mouth_basic"));
        for (int i = 0; i < 3; i++) g = GenomeEdits.addPart(g, defs.get("test:tentacle_a"));
        var ctx = new GenomeValidator.PlayerContext(defs.keySet(), 100_000);
        var v = GenomeValidator.validate(null, g, id -> Optional.ofNullable(defs.get(id)), ctx);
        check("more tentacles than the slot allows is reported (" + v + ")", v.stream().anyMatch(x -> x.code().equals("slot_full")));

        PartSlots.REGISTRY.load(Map.of());
        check("unloading the datapack drops its slot", PartSlot.byId("test:tentacle").isEmpty() && PartSlot.values().length == 8);
    }

    // ---- abilities -----------------------------------------------------------------------------------------

    static void abilities() {
        check("four built-in actives on keys 0-3", ActiveAbility.slot(0).orElseThrow().id.equals("primordia:lunge")
                && ActiveAbility.slot(2).orElseThrow().id.equals("primordia:dash")
                && ActiveAbility.slot(3).orElseThrow().id.equals("primordia:spit") && ActiveAbility.slot(4).isEmpty());
        check("built-in passives are registered", Abilities.REGISTRY.contains(Abilities.GLIDE) && Abilities.displayName(Abilities.GLIDE).equals("Glide"));

        // A datapack retunes Roar, adds a passive tag, and adds an active on Roar's key, so it must clash.
        var retuned = new AbilityDef("primordia:roar", "Roar", "", Optional.of(
                new ActiveAbility("primordia:roar", "Roar", Abilities.INTIMIDATE, "primordia:roar", 200, 1)));
        var tag = AbilityDef.passive("test:venom", "Venom", "Bites poison.");
        var pounce = new AbilityDef("test:pounce", "Pounce", "", Optional.of(
                new ActiveAbility("test:pounce", "Pounce", "test:venom", "primordia:lunge", 60, 1)));
        var broken = new AbilityDef("test:zap", "Zap", "", Optional.of(
                new ActiveAbility("test:zap", "Zap", Abilities.BITE, "test:no_such_effect", 10, 2)));
        LoadReport rep = Abilities.REGISTRY.load(Map.of("primordia:roar", retuned, "test:venom", tag, "test:pounce", pounce, "test:zap", broken));
        check("a datapack can retune a built-in cooldown", ActiveAbility.ROAR.live().cooldownTicks == 200);
        check("passive tags load", Abilities.REGISTRY.contains("test:venom"));
        check("a key clash is reported and the later id dropped (" + rep.problems() + ")",
                !Abilities.REGISTRY.contains("test:pounce") && rep.problems().stream().anyMatch(p -> p.contains("key 1")));
        check("unknown effects are rejected", !Abilities.REGISTRY.contains("test:zap"));

        var free = new AbilityDef("test:pounce", "Pounce", "", Optional.of(
                new ActiveAbility("test:pounce", "Pounce", "test:venom", "primordia:lunge", 60, 0)));
        var noLunge = new AbilityDef("primordia:lunge", "Lunge", "", Optional.of(
                new ActiveAbility("primordia:lunge", "Lunge", Abilities.BITE, "primordia:lunge", 80, 1)));
        Abilities.REGISTRY.load(Map.of("test:venom", tag, "test:pounce", free, "primordia:lunge", noLunge));
        check("a new active can take a key a built-in moved off", ActiveAbility.slot(0).map(a -> a.id.equals("test:pounce")).orElse(false));
        check("it needs its own passive", ActiveAbility.slot(0).orElseThrow().availableWith(Set.of("test:venom"))
                && !ActiveAbility.slot(0).orElseThrow().availableWith(Set.of(Abilities.BITE)));
        check("requiring an active ability is rejected", Abilities.REGISTRY.load(Map.of("test:pounce", new AbilityDef("test:pounce", "P", "",
                Optional.of(new ActiveAbility("test:pounce", "P", "primordia:dash", "primordia:lunge", 1, 0))))).problems().stream()
                .anyMatch(p -> p.contains("must require a passive")));
        Abilities.REGISTRY.load(Map.of());
        check("defaults return without data", ActiveAbility.slot(0).orElseThrow().id.equals("primordia:lunge")
                && ActiveAbility.ROAR.live().cooldownTicks == 300);
    }

    // ---- ownership ------------------------------------------------------------------------------------------

    static final UUID ANN = new UUID(1, 1), BEN = new UUID(1, 2), CAT = new UUID(1, 3), DAN = new UUID(1, 4);
    static final UUID REEF = new UUID(2, 1), DUNE = new UUID(2, 2), TOWN = new UUID(3, 1);

    /** Ann and Ben share the reef species; Cat leads the dune species; Cat and Dan are teammates. */
    static final OwnershipRules.World WORLD = new OwnershipRules.World() {
        @Override public Set<UUID> speciesPlayers(UUID s) {
            return s.equals(REEF) ? Set.of(ANN, BEN) : s.equals(DUNE) ? Set.of(CAT) : Set.of();
        }

        @Override public Optional<Settlement> settlement(UUID id) {
            return id.equals(TOWN) ? Optional.of(new Settlement(TOWN, "Shallows", REEF, Optional.of(ANN), "minecraft:overworld", 0, 64, 0))
                    : Optional.empty();
        }

        @Override public boolean playersAllied(UUID a, UUID b) {
            return a.equals(b) || (Set.of(a, b).equals(Set.of(CAT, DAN)));
        }
    };

    static void ownership() {
        Owner reef = Owner.species(REEF), town = Owner.settlement(TOWN), dune = Owner.species(DUNE);
        check("owners round-trip as text", Owner.parse(town.encode()).equals(Optional.of(town))
                && Owner.parse("nonsense").isEmpty() && Owner.parse("tribe:" + REEF).isEmpty());
        check("a player owner is just that player", OwnershipRules.controllers(Owner.player(ANN), WORLD).equals(Set.of(ANN)));
        check("every species owner leads a species member", OwnershipRules.canCommand(reef, ANN, WORLD)
                && OwnershipRules.canCommand(reef, BEN, WORLD) && !OwnershipRules.canCommand(reef, CAT, WORLD));
        check("a settlement is led through its species", OwnershipRules.canCommand(town, BEN, WORLD)
                && OwnershipRules.species(town, WORLD).equals(Optional.of(REEF)));
        check("settlement and species members are allies", OwnershipRules.allied(town, reef, WORLD));
        check("different species are not", !OwnershipRules.allied(reef, dune, WORLD));
        check("a teammate's species counts as friendly", OwnershipRules.friendlyToPlayer(dune, DAN, WORLD)
                && OwnershipRules.allied(dune, Owner.player(DAN), WORLD));
        check("an unknown species has nobody to lead it", OwnershipRules.controllers(Owner.species(new UUID(9, 9)), WORLD).isEmpty());
        check("an unknown settlement too", OwnershipRules.controllers(Owner.settlement(new UUID(9, 9)), WORLD).isEmpty());
    }

    static void roster() {
        Roster<String> r = new Roster<>();
        r.put(new Roster.Entry<>(new UUID(5, 1), Owner.species(REEF), "Bob", "minecraft:overworld", 1, 2, 3, Roster.State.LOADED, 10, null));
        r.put(new Roster.Entry<>(new UUID(5, 2), Owner.settlement(TOWN), "Ada", "minecraft:overworld", 1, 2, 3, Roster.State.UNLOADED, 10, "{saved}"));
        r.put(new Roster.Entry<>(new UUID(5, 3), Owner.species(DUNE), "Cy", "minecraft:overworld", 1, 2, 3, Roster.State.LOADED, 10, null));
        check("count by owner", r.count(Owner.species(REEF)) == 1 && r.count(Owner.settlement(TOWN)) == 1);
        check("species members include its settlements' members", r.ofSpecies(REEF, WORLD).size() == 2);
        check("unloaded members keep their saved data", r.get(new UUID(5, 2)).map(e -> "{saved}".equals(e.data())).orElse(false));
        r.markLoaded(new UUID(5, 2), 20);
        check("marking loaded keeps the snapshot", r.get(new UUID(5, 2)).map(e -> e.state() == Roster.State.LOADED && e.lastSeen() == 20).orElse(false));
        r.remove(new UUID(5, 1));
        check("removing a member", r.size() == 2 && r.byOwner(Owner.species(REEF)).isEmpty());
    }

    // ---- editor core ---------------------------------------------------------------------------------------

    /** A tiny non-creature design: a hut with a number of rooms. */
    record Hut(int rooms) {}

    static void editor() {
        EditSession.Rules<Hut> hutRules = new EditSession.Rules<>() {
            @Override public List<EditSession.Problem> check(Hut before, Hut after) {
                return after.rooms() > 4 ? List.of(new EditSession.Problem("too_big", "At most 4 rooms")) : List.of();
            }

            @Override public int cost(Hut before, Hut after) { return Math.max(0, after.rooms() - before.rooms()) * 10; }
        };
        EditSession<Hut> s = new EditSession<>(new Hut(1), hutRules);
        check("a fresh session is clean", !s.dirty() && !s.canSave() && s.cost() == 0);
        s.apply(h -> new Hut(h.rooms() + 2));
        check("edits change the draft and the cost", s.draft().rooms() == 3 && s.cost() == 20 && s.canSave());
        check("an edit that changes nothing isn't recorded", !s.apply(h -> h) && s.canUndo());
        s.apply(h -> new Hut(h.rooms() + 2));
        check("rules block saving", !s.problems().isEmpty() && !s.canSave());
        s.undo();
        check("undo goes back one edit", s.draft().rooms() == 3 && s.problems().isEmpty() && s.canRedo());
        s.redo();
        check("redo comes back", s.draft().rooms() == 5);
        Hut before = s.draft();
        s.preview(new Hut(2));
        s.preview(new Hut(3));
        s.commitDrag(before);
        s.undo();
        check("a drag is one undo step", s.draft().equals(before));
        s.revert();
        check("revert returns to the saved design", s.draft().rooms() == 1 && !s.dirty());
        s.apply(h -> new Hut(2));
        s.saved();
        check("after saving the draft is the new original", !s.dirty() && s.cost() == 0);

        // The creature editor's rules plug into the same session.
        Map<String, PartDefinition> defs = new HashMap<>();
        PartDefinition leg = part("primordia:leg_stout", PartSlot.LEG, 0.4);
        PartDefinition mouth = part("primordia:mouth_basic", PartSlot.MOUTH, 0.2);
        defs.put(leg.id(), leg);
        defs.put(mouth.id(), mouth);
        Genome start = GenomeEdits.addPart(GenomeEdits.addPart(CoreTests.genome(List.of()), mouth), leg);
        var rules = new GenomeEditRules(id -> Optional.ofNullable(defs.get(id)),
                () -> new GenomeValidator.PlayerContext(defs.keySet(), 0));
        EditSession<Genome> g = new EditSession<>(start, rules, new EditHistory());
        g.apply(x -> GenomeEdits.addPart(x, leg));
        check("creature edits cost DNA through the same session (" + g.problems() + ")", g.cost() > 0
                && g.problems().stream().anyMatch(p -> p.code().equals("not_enough_dna")));
    }
}
