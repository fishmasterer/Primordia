package dev.primordia.neoforge.voyage;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.primordia.core.civ.Town;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Debug commands for empires and spice, beside the Space stage's own under {@code /primordia space}
 * ({@link Voids}): {@code empire list|meter|stance|dawn|party|cordon|post|hail|star|job|ship} and {@code spice give|prices}.
 */
final class EmpireCommands {
    private EmpireCommands() {}

    /** The lines {@code /primordia space help} adds for these. */
    static final List<String[]> HELP = List.of(
            new String[]{"space empire list", "every empire: who runs which post and how your town stands with it"},
            new String[]{"space empire meter <empire> <n>", "set your town's meter with an empire (-100 to 100)"},
            new String[]{"space empire stance <empire> <neutral|allied|war>", "set your town's stance with an empire"},
            new String[]{"space empire dawn [n]", "run n dawns of empire politics now"},
            new String[]{"space empire party <empire>", "that empire's war party attacks you now"},
            new String[]{"space empire cordon", "the Gloam's cordon forms round you now"},
            new String[]{"space empire post", "build this planet's Trade Post where you stand"},
            new String[]{"space empire hail <empire|home>", "hail an empire from anywhere, or see your own town's jobs"},
            new String[]{"space empire star <empire>", "that empire's nearest star to yours becomes your town's"},
            new String[]{"space empire job <empire|home>", "finish and hand in the first job there"},
            new String[]{"space empire ship <empire>", "a ship of that empire joins you now"},
            new String[]{"space spice give <spice> [n]", "give yourself spice (default 16)"},
            new String[]{"space spice prices", "what each post pays your town for each spice today"});

    private static final SuggestionProvider<CommandSourceStack> EMPIRES = (c, b) -> SharedSuggestionProvider.suggest(EmpireRealms.everyone(c.getSource().getServer()).keySet().stream()
            .filter(id -> !id.startsWith(EmpireGen.REACH) || b.getRemaining().contains("realm_r")).map(id -> "\"" + id + "\""), b);
    private static final SuggestionProvider<CommandSourceStack> SPICES = (c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Spice.values()).map(s -> s.id), b);

    static int ok(CommandSourceStack s, String msg) {
        s.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    static int fail(CommandSourceStack s, String msg) {
        s.sendFailure(Component.literal(msg));
        return 0;
    }

    private static Optional<Town> town(CommandSourceStack s) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Optional<Town> t = Voyage.town(s.getPlayerOrException());
        if (t.isEmpty()) fail(s, "You are in no town. Try /primordia space ready");
        return t;
    }

    static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("space")
                        .then(Commands.literal("empire")
                                .then(Commands.literal("list").executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    Optional<Town> t = Voyage.town(p);
                                    var owners = Empires.owners(p.server);
                                    for (var en : EmpireRealms.everyone(p.server).entrySet()) {
                                        // Of the Reach's thousands, those the town has met: asking how it stands with one makes them meet.
                                        if (en.getKey().startsWith(EmpireGen.REACH) && t.filter(x -> Relations.ledger(p.server).known(Side.town(x.id()), Empire.side(en.getKey()))).isEmpty()) continue;
                                        List<String> posts = owners.entrySet().stream().filter(o -> o.getValue().equals(en.getKey())).map(java.util.Map.Entry::getKey).toList();
                                        String stands = t.map(x -> Empires.relation(p.server, x.id(), en.getKey())).map(r -> r.stance().displayName + " " + r.meter()).orElse("no town");
                                        ok(c.getSource(), en.getKey() + "  " + en.getValue().name() + "  [" + en.getValue().trait() + "]  stars " + EmpireLand.of(EmpireRealms.land(p.server), en.getKey()).size() + "  posts " + posts + "  you: " + stands);
                                    }
                                    return 1;
                                }))
                                .then(Commands.literal("meter").then(Commands.argument("empire", StringArgumentType.string()).suggests(EMPIRES)
                                        .then(Commands.argument("n", IntegerArgumentType.integer(-100, 100)).executes(c -> {
                                            Optional<Town> t = town(c.getSource());
                                            String id = StringArgumentType.getString(c, "empire");
                                            if (t.isEmpty() || Empires.get(id).isEmpty()) return fail(c.getSource(), "No such empire: " + id);
                                            var server = c.getSource().getServer();
                                            Standing.setMeter(server, t.get().id(), id, IntegerArgumentType.getInteger(c, "n"));
                                            return ok(c.getSource(), "Meter with " + Empires.get(id).get().name() + " is now " + Empires.relation(server, t.get().id(), id).meter());
                                        }))))
                                .then(Commands.literal("stance").then(Commands.argument("empire", StringArgumentType.string()).suggests(EMPIRES)
                                        .then(Commands.argument("stance", StringArgumentType.word())
                                                .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("neutral", "allied", "war"), b)).executes(c -> {
                                                    Optional<Town> t = town(c.getSource());
                                                    String id = StringArgumentType.getString(c, "empire");
                                                    if (t.isEmpty() || Empires.get(id).isEmpty()) return fail(c.getSource(), "No such empire: " + id);
                                                    var server = c.getSource().getServer();
                                                    Relation r = Empires.relation(server, t.get().id(), id);
                                                    Stance to = Stance.parse(StringArgumentType.getString(c, "stance"));
                                                    Relations.restore(server, Side.town(t.get().id()), Empire.side(id), new Relation(r.meter(), to, 0, r.giftDay(), r.giftsToday()));
                                                    return ok(c.getSource(), "Stance with " + Empires.get(id).get().name() + " is now " + to.displayName);
                                                }))))
                                .then(Commands.literal("dawn").executes(c -> dawns(c.getSource(), 1))
                                        .then(Commands.argument("n", IntegerArgumentType.integer(1, 100)).executes(c -> dawns(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))
                                .then(Commands.literal("party").then(Commands.argument("empire", StringArgumentType.string()).suggests(EMPIRES).executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    String id = StringArgumentType.getString(c, "empire");
                                    if (town(c.getSource()).isEmpty() || Empires.get(id).isEmpty()) return fail(c.getSource(), "No such empire: " + id);
                                    String planet = Planets.entryAt(p.level()).map(java.util.Map.Entry::getKey).orElse("home");
                                    return Empires.forTestsMuster(p, p.serverLevel(), id, planet, false, p.blockPosition()).isPresent()
                                            ? ok(c.getSource(), "A war party of " + Empires.get(id).get().name() + " comes. It only fights while you are at war with it.")
                                            : fail(c.getSource(), "No war party could form here.");
                                })))
                                .then(Commands.literal("hail").then(Commands.argument("empire", StringArgumentType.string()).suggests(EMPIRES).executes(c -> {
                                    String place = place(c.getSource(), StringArgumentType.getString(c, "empire"));
                                    if (place.isEmpty()) return 0;
                                    Empires.open(c.getSource().getPlayerOrException(), place);
                                    return ok(c.getSource(), "You hail them. Their buttons work only at their star or post.");
                                })))
                                .then(Commands.literal("star").then(Commands.argument("empire", StringArgumentType.string()).suggests(EMPIRES).executes(c -> {
                                    Optional<Town> t = town(c.getSource());
                                    String id = StringArgumentType.getString(c, "empire");
                                    return t.isPresent() && EmpireHails.cede(c.getSource().getServer(), t.get().id(), id, "primordia:hush")
                                            ? ok(c.getSource(), "A star is yours.") : fail(c.getSource(), "It has no star to give but its home, or there is no such empire: " + id);
                                })))
                                .then(Commands.literal("job").then(Commands.argument("empire", StringArgumentType.string()).suggests(EMPIRES).executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    Optional<Town> t = town(c.getSource());
                                    String id = StringArgumentType.getString(c, "empire");
                                    if (t.isEmpty() || !id.equals(Jobs.TOWN) && Empires.get(id).isEmpty()) return fail(c.getSource(), "No such empire: " + id);
                                    return Jobs.finish(p, t.get().id(), id) ? ok(c.getSource(), "The job is done.") : fail(c.getSource(), "It has no job open.");
                                })))
                                .then(Commands.literal("ship").then(Commands.argument("empire", StringArgumentType.string()).suggests(EMPIRES).executes(c -> {
                                    String id = StringArgumentType.getString(c, "empire");
                                    return Empires.get(id).flatMap(e2 -> join(c.getSource(), id, e2)).isPresent()
                                            ? ok(c.getSource(), "It comes down beside you.") : fail(c.getSource(), "No such empire: " + id);
                                })))
                                .then(Commands.literal("cordon").executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    var gloam = Empires.core();
                                    if (town(c.getSource()).isEmpty() || gloam.isEmpty()) return fail(c.getSource(), "There is no power at the centre in this data.");
                                    String planet = Planets.entryAt(p.level()).map(java.util.Map.Entry::getKey).orElse("home");
                                    return Empires.forTestsMuster(p, p.serverLevel(), gloam.get().getKey(), planet, true, p.blockPosition()).isPresent()
                                            ? ok(c.getSource(), "The cordon forms.") : fail(c.getSource(), "No cordon could form here.");
                                }))
                                .then(Commands.literal("post").executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    var here = Planets.entryAt(p.level());
                                    if (here.isEmpty() || Empires.postEmpire(p.server, here.get().getKey()).isEmpty()) return fail(c.getSource(), "No empire runs a post on this world.");
                                    Empires.wakePost(p.serverLevel(), here.get().getKey(), p.blockPosition().offset(3, 0, 0));
                                    return ok(c.getSource(), "The Trade Post stands beside you.");
                                })))
                        .then(Commands.literal("spice")
                                .then(Commands.literal("give").then(Commands.argument("spice", StringArgumentType.word()).suggests(SPICES)
                                        .executes(c -> give(c.getSource(), StringArgumentType.getString(c, "spice"), 16))
                                        .then(Commands.argument("n", IntegerArgumentType.integer(1, 640))
                                                .executes(c -> give(c.getSource(), StringArgumentType.getString(c, "spice"), IntegerArgumentType.getInteger(c, "n"))))))
                                .then(Commands.literal("prices").executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    Optional<Town> t = town(c.getSource());
                                    if (t.isEmpty()) return 0;
                                    for (var o : new java.util.TreeMap<>(Empires.owners(p.server)).entrySet()) {
                                        StringBuilder b = new StringBuilder(Planets.get(o.getKey()).map(dev.primordia.core.voyage.Planet::name).orElse(o.getKey())).append(" (")
                                                .append(Empires.get(o.getValue()).map(Empire::name).orElse("?")).append("):");
                                        for (Spice s : Spice.values()) b.append(' ').append(s.id).append(' ').append(Empires.pays(p.server, t.get().id(), o.getKey(), s));
                                        ok(c.getSource(), b.toString());
                                    }
                                    return ok(c.getSource(), "What a lot pays, in lots of " + SpiceRules.LOT + ", day " + WorldClock.day(p.server) + ".");
                                })))));
    }

    private static Optional<EmpireShips.AllyShip> join(CommandSourceStack s, String id, Empire e) {
        return s.getPlayer() == null ? Optional.empty() : EmpireShips.join(s.getPlayer(), id, e);
    }

    /** Where an empire can be hailed: its home star, the first post it runs, or your own town. */
    private static String place(CommandSourceStack s, String id) {
        if (id.equals(Jobs.TOWN)) return Jobs.TOWN;
        var realm = EmpireRealms.realms(s.getServer()).get(id);
        if (realm != null) return EmpireLand.STAR + realm.home();
        fail(s, "No such empire, or it has no home to hail: " + id);
        return "";
    }

    private static int dawns(CommandSourceStack s, int n) {
        var server = s.getServer();
        long day = WorldClock.day(server);
        int events = 0;
        for (int i = 0; i < n; i++) {
            for (var ev : Empires.dawn(server, day + i + 1)) {
                events++;
                ok(s, ev.kind() + " " + ev.a() + " " + ev.b() + (ev.planet().isEmpty() ? "" : " " + ev.planet()));
            }
        }
        return ok(s, n + " dawn" + (n == 1 ? "" : "s") + " of empire politics: " + events + " event" + (events == 1 ? "" : "s") + ".");
    }

    private static int give(CommandSourceStack s, String id, int n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Optional<Spice> spice = Spice.byId(id);
        if (spice.isEmpty()) return fail(s, "No such spice: " + id);
        Empires.give(s.getPlayerOrException(), Empires.item(spice.get()), n);
        return ok(s, "Gave " + n + " " + id + ".");
    }
}
