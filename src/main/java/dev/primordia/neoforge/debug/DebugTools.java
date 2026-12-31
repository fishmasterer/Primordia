package dev.primordia.neoforge.debug;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.clock.WorldCalendar;
import dev.primordia.core.faction.Side;
import dev.primordia.core.progress.StageGoals;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.TownBuildings;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.influence.Visitors;
import dev.primordia.neoforge.civ.rival.Opinions;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.data.EvolutionData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.DebugOverlayPayload;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.Giants;
import dev.primordia.neoforge.progress.WildSpawns;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.Rivals;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.work.Building;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Playtesting tools for ops (permission level 2), all under {@code /primordia}: a live overlay of hidden state, an
 * inspector for whatever you look at, stock, finishing buildings, skipping days, summoning test encounters, setting
 * rival relations and a state dump for bug reports. {@code /primordia help} lists every test command. Debug text is
 * plain English on purpose: ops only, never part of play.
 */
public final class DebugTools {
    private DebugTools() {}

    private static final Logger LOG = LogUtils.getLogger();
    /** What each player's overlay shows ({@link TestOverlay#SECTIONS}); nobody with nothing. Cleared when they log out. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Set<String>>> OVERLAY = dev.primordia.neoforge.util.ServerScoped.perPlayer(() -> new ConcurrentHashMap<>()); // memory-only: debug overlay toggle
    static final double LOOK_RANGE = 32, FINISH_RANGE = 64;
    static final int MAX_DAYS = 30;
    static final List<String> SUMMONS = List.of("alpha", "apex", "giant", "rival_tribe", "rival_city", "visitor");
    static final List<String> STOCKS = List.of("food", "materials", "wealth", "fuel");

    public static void register() {
        NeoForge.EVENT_BUS.addListener(DebugTools::commands);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> OVERLAY.get().remove(e.getEntity().getUUID()));
        WorldClock.everyPlayer(10, DebugTools::overlayTick);
        TestTools.register();
    }

    // ---- commands --------------------------------------------------------------------------------------------

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("primordia").requires(s -> s.hasPermission(2))
                .then(Commands.literal("help").executes(DebugTools::help))
                .then(Commands.literal("debug").executes(DebugTools::toggleOverlay))
                .then(Commands.literal("inspect").executes(DebugTools::inspect))
                .then(Commands.literal("stock").then(Commands.argument("resource", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(STOCKS, b))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 100_000)).executes(DebugTools::stock))))
                .then(Commands.literal("finish").executes(DebugTools::finish))
                .then(Commands.literal("days").then(Commands.argument("days", IntegerArgumentType.integer(1, MAX_DAYS))
                        .executes(DebugTools::days)))
                .then(Commands.literal("summon").then(Commands.argument("what", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(SUMMONS, b))
                        .executes(DebugTools::summon)))
                .then(Commands.literal("relation").then(Commands.argument("value", IntegerArgumentType.integer(-100, 100))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(rivalNames(c.getSource()), b))
                                .executes(c -> relation(c, false)))))
                .then(Commands.literal("loyalty").then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(rivalNames(c.getSource()), b))
                                .executes(c -> relation(c, true)))))
                .then(Commands.literal("bar").then(Commands.argument("bar", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(dev.primordia.core.civ.rival.Bar.values()).map(x -> x.displayName.toLowerCase(Locale.ROOT)), b))
                        .then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                                .then(Commands.argument("name", StringArgumentType.greedyString())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(rivalNames(c.getSource()), b))
                                        .executes(DebugTools::bar)))))
                .then(Commands.literal("report").executes(DebugTools::report)));
    }

    /** Every test command, one line each. Kept by hand: add a line when a command is added. */
    static final List<String[]> HELP = List.of(
            new String[]{"help", "this list"},
            new String[]{"test", "open the Test menu (U); /primordia test help lists its commands"},
            new String[]{"debug", "toggle the live debug overlay (top right)"},
            new String[]{"inspect", "full hidden state of what you look at, in chat"},
            new String[]{"report", "write a state dump file to send with a bug report"},
            new String[]{"skip <stage>", "jump to tide_pool, creature, tribe or civilization"},
            new String[]{"skip ready_tribe", "ready tribe founding and hand over a Totem and Nest"},
            new String[]{"space help", "the Space stage test commands (ready, fuel, unlock, waymarks, tp, corsairs, event, chart)"},
            new String[]{"devolve", "become a normal player again"},
            new String[]{"hatch", "hatch at once"},
            new String[]{"edit", "open your body editor anywhere"},
            new String[]{"dna", "show DNA, parts and biomes"},
            new String[]{"dna add <n>", "add DNA"},
            new String[]{"unlock all|<part>", "unlock parts"},
            new String[]{"grow <part>", "add a part to your body now"},
            new String[]{"sample <part>", "a genetic sample item"},
            new String[]{"parts", "list loaded parts"},
            new String[]{"spawn <preset>", "a tame creature of a preset body"},
            new String[]{"summon <what>", "alpha, apex, giant, rival_tribe, rival_city or visitor"},
            new String[]{"giant", "bring a giant in 48 to 80 blocks away"},
            new String[]{"rivals appear", "every rival tribe settles now"},
            new String[]{"early tribe", "a free tribe's camp 40 blocks ahead of you"},
            new String[]{"early own_sea_tribe", "found your own tribe on the nearest sea floor, with a body that breathes there"},
            new String[]{"early sea_tribe", "a free tribe on the nearest sea floor with room for one, and you at its gate"},
            new String[]{"early cave_tribe", "a free tribe in the nearest caves with room for one, and you at its gate"},
            new String[]{"early stones", "the nearest Meeting Stones, built, and you beside them"},
            new String[]{"early village", "a civilization of two sleeping villages, the first 90 blocks ahead of you"},
            new String[]{"early cart", "a trade cart between two sleeping villages, rolling past you"},
            new String[]{"early hunters", "hunters come for the cart or free camp near you"},
            new String[]{"contract lair", "a city's messenger brings your tribe a contract: escort, lair, waystation or raid"},
            new String[]{"early list", "the world's early villages and free tribes, and where they are"},
            new String[]{"relation <value> <rival>", "set a rival tribe's or city's meter (-100 to 100)"},
            new String[]{"loyalty <value> <city>", "set a rival city's loyalty to your town, or your fullest bar there"},
            new String[]{"bar <trade|influence|force> <value> <city>", "set one of your three bars at a rival city"},
            new String[]{"stock <resource> <n>", "fill tribe food or town food, materials, wealth, fuel"},
            new String[]{"finish", "complete every building under way within 64 blocks"},
            new String[]{"days <n>", "move the world on n days (events and jobs fire)"},
            new String[]{"group simulate <days>", "run the nearest off-screen group forward"},
            new String[]{"group list|info|give", "off-screen groups"},
            new String[]{"blueprint list|place|plan", "blueprints"},
            new String[]{"job <job>", "set the nearest creature's job"},
            new String[]{"orders", "your building orders"},
            new String[]{"claims [bypass]", "claim info, or ignore claims"},
            new String[]{"clock", "world clock and saved jobs"},
            new String[]{"spawns here", "what lives here"},
            new String[]{"content", "content pack problems"},
            new String[]{"roster", "creatures you lead"});

    private static int help(CommandContext<CommandSourceStack> c) {
        c.getSource().sendSuccess(() -> Component.literal("Primordia test commands (/primordia ...)").withStyle(ChatFormatting.GOLD), false);
        for (String[] h : HELP) {
            String cmd = "/primordia " + h[0];
            String suggest = cmd.replaceAll(" [<\\[].*$", " ").replaceAll("\\|.*$", " ");
            Component line = Component.literal(h[0]).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, suggest))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(cmd))))
                    .append(Component.literal("  " + h[1]).withStyle(ChatFormatting.GRAY));
            c.getSource().sendSuccess(() -> line, false);
        }
        return HELP.size();
    }

    // ---- overlay ---------------------------------------------------------------------------------------------

    private static int toggleOverlay(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        boolean on = show(c.getSource().getPlayerOrException(), TestOverlay.WORLD);
        c.getSource().sendSuccess(() -> Component.literal("Debug overlay " + (on ? "on" : "off")), false);
        return 1;
    }

    /** Which sections a player's overlay shows. */
    static Set<String> showing(ServerPlayer p) {
        return OVERLAY.get().getOrDefault(p.getUUID(), Set.of());
    }

    /** Turns one section of a player's overlay on or off. Whether it is on now. */
    static boolean show(ServerPlayer p, String section) {
        Set<String> now = OVERLAY.get().computeIfAbsent(p.getUUID(), k -> ConcurrentHashMap.newKeySet());
        boolean on = now.add(section);
        if (!on) now.remove(section);
        if (now.isEmpty()) hideOverlay(p);
        else overlayTick(p);
        return on;
    }

    static void hideOverlay(ServerPlayer p) {
        OVERLAY.get().remove(p.getUUID());
        dev.primordia.neoforge.network.Net.send(p, new DebugOverlayPayload(List.of()));
    }

    static void overlayTick(ServerPlayer p) {
        Set<String> on = showing(p);
        if (on.isEmpty()) return;
        if (!p.hasPermissions(2)) { // lost op: hide it
            hideOverlay(p);
            return;
        }
        List<String> lines = new ArrayList<>();
        try {
            lines.addAll(TestOverlay.lines(p, on)); // the test's step comes first
            if (on.contains(TestOverlay.WORLD)) lines.addAll(overlay(p));
        } catch (RuntimeException ex) {
            lines = List.of("# Debug overlay", "error: " + ex);
        }
        if (lines.size() > 60) lines = lines.subList(0, 60);
        dev.primordia.neoforge.network.Net.send(p, new DebugOverlayPayload(lines.stream().map(l -> l.length() > 500 ? l.substring(0, 500) : l).toList()));
    }

    /** The overlay: you, your tribe and town, and what you look at. */
    public static List<String> overlay(ServerPlayer p) {
        MinecraftServer server = p.server;
        List<String> out = new ArrayList<>();
        out.add("# You");
        out.addAll(self(p));
        Tribes.ledBy(p).ifPresent(t -> { out.add("# Tribe"); out.addAll(tribe(server, t, false)); });
        Towns.ledBy(p).ifPresent(t -> { out.add("# Town"); out.addAll(town(server, t, false)); });
        Optional<WorkOrder> nearest = openOrdersNear(p, FINISH_RANGE).stream().findFirst();
        nearest.ifPresent(o -> out.add("Building: " + shortId(o.blueprint()) + " " + o.status().name().toLowerCase(Locale.ROOT)
                + " " + o.placed() + " placed" + (o.waitingFor().isEmpty() ? "" : ", needs " + o.waitingFor())));
        HitResult hit = look(p);
        if (hit instanceof EntityHitResult eh) {
            out.add("# Looking at");
            out.addAll(entity(p, eh.getEntity(), false));
        } else if (hit instanceof BlockHitResult bh && hit.getType() != HitResult.Type.MISS) {
            out.add("# Looking at");
            out.addAll(block(p, bh.getBlockPos()));
        }
        return out;
    }

    static List<String> self(ServerPlayer p) {
        MinecraftServer server = p.server;
        EvolutionData d = Evolution.get(p);
        long dt = WorldClock.dayTime(server);
        List<String> out = new ArrayList<>();
        out.add("Stage " + (Forms.isEvolved(p) ? Stages.current(p) : "none (not hatched)") + ", DNA " + d.dna()
                + ", parts " + d.unlockedParts().size());
        out.add("Day " + WorldCalendar.day(dt) + " " + clock(dt) + (WorldCalendar.isNight(dt) ? " night" : "")
                + ", jobs pending " + WorldClock.pending(server).size());
        out.add("At " + p.blockPosition().toShortString() + " in " + p.level().getBiome(p.blockPosition()).unwrapKey()
                .map(k -> k.location().getPath()).orElse("?"));
        return out;
    }

    static String clock(long dayTime) {
        int t = WorldCalendar.timeOfDay(dayTime);
        int hours = (t / 1000 + 6) % 24, minutes = (t % 1000) * 60 / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
    }

    static List<String> tribe(MinecraftServer server, Tribe t, boolean full) {
        List<String> out = new ArrayList<>();
        out.add(t.name() + ": " + t.members().size() + "/" + Tribes.maxMembers(server, t.id()) + " members (peak " + t.peak()
                + "), food " + t.food() + "/" + Tribes.foodCap(server, t) + (t.starvingDays() > 0 ? ", starving " + t.starvingDays() + "d" : ""));
        out.add("Huts " + t.finishedHuts() + ", dens " + t.dens() + ", larders " + t.larders() + ", Totem "
                + t.totem().x() + " " + t.totem().y() + " " + t.totem().z());
        for (RivalTribe r : Rivals.of(server, t.id())) {
            out.add("  rival " + r.name() + ": meter " + Rivals.meter(server, r) + ", goodwill " + r.goodwill()
                    + ", " + r.members() + " members" + r.wonBy().map(w -> ", WON by " + w.name().toLowerCase(Locale.ROOT)).orElse("")
                    + (full ? ", camp " + r.camp().x() + " " + r.camp().y() + " " + r.camp().z() + ", totem " + (r.totemStanding() ? "up" : "down")
                    + ", raid " + r.raid() + ", trade " + r.trade() + ", trials " + r.trials() : ""));
        }
        return out;
    }

    static List<String> town(MinecraftServer server, Town t, boolean full) {
        TownSavedData data = TownSavedData.get(server);
        var goods = data.ledger(t.id()).goods();
        List<String> out = new ArrayList<>();
        out.add(t.name() + ": level " + t.level() + ", " + data.buildings(t.id()).size() + " buildings ("
                + data.buildings(t.id()).stream().filter(b -> !b.done()).count() + " under way), online days " + data.onlineDays(t.id()));
        StringBuilder g = new StringBuilder("Stock");
        for (Resource r : Resource.values()) g.append(' ').append(r.name().toLowerCase(Locale.ROOT)).append(' ').append(goods.amount(r));
        out.add(g.append(" (cap ").append(goods.cap()).append(')').toString());
        RivalCityData cities = RivalCityData.get(server);
        for (UUID id : cities.atlas(t.id())) {
            cities.get(id).ifPresent(city -> {
                var s = cities.standing(id, t.id(), data.onlineDays(t.id()));
                out.add("  city " + city.name() + ": relation " + RivalCities.relation(server, city, t) + ", " + (s.holds() ? "loyalty " + s.loyalty() : dev.primordia.core.civ.rival.AtlasView.bars(s.bars()))
                        + s.held().map(h -> ", held " + h.kind()).orElse("")
                        + (full ? ", at " + city.x() + " " + city.y() + " " + city.z() + ", trait " + city.trait() + ", level " + city.level()
                        + ", citizens " + city.citizens() + ", wants " + city.wants() : ""));
            });
        }
        return out;
    }

    static List<String> entity(ServerPlayer p, Entity e, boolean full) {
        List<String> out = new ArrayList<>();
        out.add(e.getName().getString() + " (" + BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath() + ") "
                + String.format(Locale.ROOT, "%.0f", Math.sqrt(e.distanceToSqr(p))) + "m");
        if (e instanceof LivingEntity le) out.add(String.format(Locale.ROOT, "Health %.1f/%.1f", le.getHealth(), le.getMaxHealth()));
        if (e instanceof CreatureEntity c) {
            out.add("Rank " + c.rank().name().toLowerCase(Locale.ROOT) + ", diet " + c.diet() + ", order " + c.order()
                    + (c.isTame() ? ", tame" : ", wild") + (c.isBaby() ? ", baby" : "") + (Visitors.isVisitor(c) ? ", visitor" : ""));
            out.add("Owner " + Ownership.owner(c).map(Object::toString).orElse("none") + ", rapport " + c.rapport()
                    + (c.tribeTool().isEmpty() ? "" : ", tool " + c.tribeTool()));
            out.add("Target " + describe(p, c.getTarget()) + ", nav " + (c.getNavigation().isDone() ? "idle" : "moving"));
            out.add("Goals " + String.join(", ", runningGoals(c)));
        } else if (e instanceof Mob m) {
            out.add("Target " + describe(p, m.getTarget()));
        }
        if (full) {
            out.add("UUID " + e.getUUID() + ", at " + e.blockPosition().toShortString());
            out.add("Tags " + e.getTags() + ", data " + e.getPersistentData());
        }
        return out;
    }

    static List<String> runningGoals(CreatureEntity c) {
        List<String> names = c.goals().getAvailableGoals().stream().filter(w -> w.isRunning())
                .map(w -> goalName(w.getGoal().getClass())).toList();
        return names.isEmpty() ? List.of("none") : names;
    }

    static String goalName(Class<?> k) {
        String n = k.getSimpleName();
        while (n.isEmpty() && k.getSuperclass() != null) { // anonymous subclass: name its parent
            k = k.getSuperclass();
            n = k.getSimpleName() + "*";
        }
        return n.replace("Goal", "");
    }

    static String describe(ServerPlayer p, Entity e) {
        if (e == null) return "none";
        return e.getName().getString() + " " + String.format(Locale.ROOT, "%.0f", Math.sqrt(e.distanceToSqr(p))) + "m";
    }

    static List<String> block(ServerPlayer p, BlockPos pos) {
        List<String> out = new ArrayList<>();
        var state = p.level().getBlockState(pos);
        out.add(BuiltInRegistries.BLOCK.getKey(state.getBlock()) + " at " + pos.toShortString());
        var be = p.level().getBlockEntity(pos);
        if (be != null) out.add("Block entity " + BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()));
        MinecraftServer server = p.server;
        String dim = p.level().dimension().location().toString();
        for (Tribe t : TribeSavedData.get(server).all()) {
            if (t.totem().dim().equals(dim) && t.totem().x() == pos.getX() && t.totem().y() == pos.getY() && t.totem().z() == pos.getZ())
                out.addAll(tribe(server, t, false));
        }
        for (Town t : TownSavedData.get(server).all()) {
            if (t.hall().dim().equals(dim) && t.hall().x() == pos.getX() && t.hall().y() == pos.getY() && t.hall().z() == pos.getZ())
                out.addAll(town(server, t, false));
        }
        return out;
    }

    /** What the player looks at within {@link #LOOK_RANGE}: an entity before a block. */
    static HitResult look(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), dir = p.getViewVector(1), end = eye.add(dir.scale(LOOK_RANGE));
        HitResult block = p.pick(LOOK_RANGE, 1, false);
        double reach = block.getType() == HitResult.Type.MISS ? LOOK_RANGE * LOOK_RANGE : block.getLocation().distanceToSqr(eye);
        AABB box = p.getBoundingBox().expandTowards(dir.scale(LOOK_RANGE)).inflate(1);
        EntityHitResult ent = ProjectileUtil.getEntityHitResult(p, eye, end, box, e -> !e.isSpectator() && e.isPickable(), reach);
        return ent != null ? ent : block;
    }

    // ---- inspect -----------------------------------------------------------------------------------------------

    private static int inspect(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        HitResult hit = look(p);
        List<String> lines;
        if (hit instanceof EntityHitResult eh) lines = entity(p, eh.getEntity(), true);
        else if (hit instanceof BlockHitResult bh && hit.getType() != HitResult.Type.MISS) {
            lines = new ArrayList<>(block(p, bh.getBlockPos()));
            var be = p.level().getBlockEntity(bh.getBlockPos());
            if (be != null) lines.add("NBT " + be.saveWithoutMetadata(p.registryAccess()));
        } else {
            c.getSource().sendFailure(Component.literal("Look at a creature or block within " + (int) LOOK_RANGE + " blocks"));
            return 0;
        }
        for (String l : lines) c.getSource().sendSuccess(() -> Component.literal(l), false);
        return 1;
    }

    // ---- stock -------------------------------------------------------------------------------------------------

    private static int stock(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String what = StringArgumentType.getString(c, "resource").toLowerCase(Locale.ROOT);
        int n = IntegerArgumentType.getInteger(c, "amount");
        Optional<Resource> r = java.util.Arrays.stream(Resource.values()).filter(x -> x.name().equalsIgnoreCase(what)).findFirst();
        if (r.isEmpty()) {
            c.getSource().sendFailure(Component.literal("Use one of " + String.join(", ", STOCKS)));
            return 0;
        }
        MinecraftServer server = p.server;
        Optional<Town> town = Towns.ledBy(p);
        if (town.isPresent()) {
            if (r.get() == Resource.WEALTH) { // a town's treasure is money
                dev.primordia.neoforge.civ.TownStores.add(server, town.get().id(), Resource.WEALTH, n, dev.primordia.core.money.MoneyRules.DEBUG);
                c.getSource().sendSuccess(() -> dev.primordia.neoforge.money.Money.text(dev.primordia.neoforge.money.Money.fund(server, town.get().id())), true);
                return 1;
            }
            TownSavedData data = TownSavedData.get(server);
            var before = data.ledger(town.get().id());
            long had = before.goods().amount(r.get());
            data.putLedger(town.get().id(), before.receive(r.get(), n));
            long now = data.ledger(town.get().id()).goods().amount(r.get());
            c.getSource().sendSuccess(() -> Component.literal(town.get().name() + " " + what + ": " + had + " -> " + now
                    + (now - had < n ? " (stock cap " + before.goods().cap() + ")" : "")), true);
            return 1;
        }
        Optional<Tribe> tribe = Tribes.ledBy(p);
        if (tribe.isPresent() && r.get() == Resource.FOOD) {
            TribeSavedData data = TribeSavedData.get(server);
            Tribe t = tribe.get();
            Tribe after = t.storeFood(n, Integer.MAX_VALUE).tribe();
            data.put(after);
            Tribes.refreshCopy(p);
            c.getSource().sendSuccess(() -> Component.literal(t.name() + " food: " + t.food() + " -> " + after.food()), true);
            return 1;
        }
        c.getSource().sendFailure(Component.literal(tribe.isPresent() ? "A tribe only stores food; found a town for " + what
                : "You lead no tribe or town. Try /primordia skip tribe or skip civilization"));
        return 0;
    }

    // ---- finish ------------------------------------------------------------------------------------------------

    static List<WorkOrder> openOrdersNear(ServerPlayer p, double range) {
        String dim = p.level().dimension().location().toString();
        return WorkData.get(p.server).board().all().stream()
                .filter(o -> o.status().open() && o.dimension().equals(dim) && o.distanceSq(p.getX(), p.getY(), p.getZ()) <= range * range)
                .sorted(Comparator.comparingDouble(o -> o.distanceSq(p.getX(), p.getY(), p.getZ()))).toList();
    }

    private static int finish(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        List<WorkOrder> orders = openOrdersNear(p, FINISH_RANGE);
        if (orders.isEmpty()) {
            c.getSource().sendFailure(Component.literal("No building under way within " + (int) FINISH_RANGE + " blocks"));
            return 0;
        }
        int done = 0;
        for (WorkOrder o : orders) {
            if (Building.finishNow(level, o)) done++;
        }
        WorkData.get(p.server).setDirty();
        TownBuildings.checkFinished(p.server);
        int n = done;
        c.getSource().sendSuccess(() -> Component.literal("Finished " + n + " of " + orders.size() + " buildings"), true);
        return n;
    }

    // ---- days --------------------------------------------------------------------------------------------------

    private static int days(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        int n = IntegerArgumentType.getInteger(c, "days");
        long from = WorldClock.day(server);
        long to = WorldClock.skipDays(server, n);
        c.getSource().sendSuccess(() -> Component.literal("Day " + from + " -> " + to
                + ". Off-screen groups don't move with this: use /primordia group simulate"), true);
        return (int) (to - from);
    }

    // ---- summon ------------------------------------------------------------------------------------------------

    private static int summon(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String what = StringArgumentType.getString(c, "what").toLowerCase(Locale.ROOT);
        ServerLevel level = p.serverLevel();
        MinecraftServer server = p.server;
        BlockPos at = inFront(p, 8);
        switch (what) {
            case "alpha", "apex", "giant" -> {
                CreatureEntity e;
                if (what.equals("giant")) e = Giants.spawnAt(level, at);
                else {
                    e = Primordia.CREATURE.get().create(level);
                    if (e != null) {
                        if (what.equals("alpha")) {
                            e.setGenome(WildSpawns.designFor(level, at, level.getRandom().nextLong()));
                            e.makeAlpha(WildSpawns.nativeParts(level.getBiome(at)));
                        } else {
                            e.setGenome(ApexDesigns.forLair(level, at));
                            e.setRank(StageGoals.Rank.APEX);
                        }
                        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, p.getYRot() + 180, 0);
                        if (!level.addFreshEntity(e)) e = null;
                    }
                }
                if (e == null) return fail(c, "Couldn't summon a " + what + " here");
                CreatureEntity made = e;
                made.addTag(TestTools.TAG);
                c.getSource().sendSuccess(() -> Component.literal("Summoned " + what + " " + made.getName().getString()
                        + " at " + made.blockPosition().toShortString()), true);
                return 1;
            }
            case "rival_tribe" -> {
                Optional<Tribe> t = Tribes.ledBy(p);
                if (t.isEmpty()) return fail(c, "You lead no tribe. Try /primordia skip tribe");
                int n = Rivals.appearAll(server, t.get()).size();
                c.getSource().sendSuccess(() -> Component.literal(n + " rival tribes settled; see the overlay or /primordia report for where"), true);
                return n;
            }
            case "rival_city" -> {
                Optional<Town> t = Towns.ledBy(p);
                if (t.isEmpty()) return fail(c, "You lead no town. Try /primordia skip civilization");
                int n = RivalCities.ensureRing(server, t.get()).size();
                c.getSource().sendSuccess(() -> Component.literal(n + " rival cities around " + t.get().name()), true);
                return n;
            }
            case "visitor" -> {
                Optional<Town> t = Towns.ledBy(p);
                if (t.isEmpty()) return fail(c, "You lead no town. Try /primordia skip civilization");
                Optional<ServerLevel> townLevel = Optional.ofNullable(server.getLevel(net.minecraft.resources.ResourceKey.create(
                        net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(t.get().hall().dim()))));
                List<UUID> ring = RivalCities.ensureRing(server, t.get());
                Optional<RivalCity> city = ring.stream().map(id -> RivalCityData.get(server).get(id)).flatMap(Optional::stream).findFirst();
                if (city.isEmpty() || townLevel.isEmpty()) return fail(c, "No rival city to send a visitor");
                CreatureEntity v = Visitors.arrive(townLevel.get(), t.get(), city.get(), WorldClock.now(server));
                if (v == null) return fail(c, "The visitor couldn't arrive (is the town edge loaded?)");
                c.getSource().sendSuccess(() -> Component.literal("A visitor from " + city.get().name() + " arrives at "
                        + v.blockPosition().toShortString()), true);
                return 1;
            }
            default -> {
                return fail(c, "Summon one of " + String.join(", ", SUMMONS));
            }
        }
    }

    static BlockPos inFront(ServerPlayer p, int distance) {
        Vec3 look = p.getViewVector(1);
        Vec3 flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 1e-4) flat = new Vec3(0, 0, 1);
        flat = flat.normalize().scale(distance);
        int x = (int) Math.floor(p.getX() + flat.x), z = (int) Math.floor(p.getZ() + flat.z);
        ServerLevel level = p.serverLevel();
        // Under rock or water the ground in front is at about the player's own height, not on the surface over them.
        if (dev.primordia.neoforge.wild.spawn.SpawnProbe.inCave(level, p.blockPosition()))
            for (int up = 0; up <= 4; up++) for (int y : new int[]{p.getBlockY() + up, p.getBlockY() - up}) {
                BlockPos at = new BlockPos(x, y, z);
                if (level.isEmptyBlock(at) && level.isEmptyBlock(at.above()) && level.getBlockState(at.below()).blocksMotion()) return at;
            }
        if (p.isUnderWater()) return new BlockPos(x, Math.max(level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) + 1, p.getBlockY()), z);
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    // ---- relations ---------------------------------------------------------------------------------------------

    static List<String> rivalNames(CommandSourceStack s) {
        if (!(s.getEntity() instanceof ServerPlayer p)) return List.of();
        List<String> names = new ArrayList<>();
        Tribes.ledBy(p).ifPresent(t -> Rivals.of(p.server, t.id()).forEach(r -> names.add(r.name())));
        Towns.ledBy(p).ifPresent(t -> RivalCityData.get(p.server).atlas(t.id())
                .forEach(id -> RivalCityData.get(p.server).get(id).ifPresent(city -> names.add(city.name()))));
        return names;
    }

    private static int bar(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String word = StringArgumentType.getString(c, "bar"), name = StringArgumentType.getString(c, "name").trim();
        int value = IntegerArgumentType.getInteger(c, "value");
        Optional<Town> town = Towns.ledBy(p);
        for (var b : dev.primordia.core.civ.rival.Bar.values()) {
            if (!b.displayName.equalsIgnoreCase(word) || town.isEmpty()) continue;
            for (UUID id : RivalCityData.get(p.server).atlas(town.get().id())) {
                Optional<RivalCity> city = RivalCityData.get(p.server).get(id);
                if (city.isEmpty() || !city.get().name().equalsIgnoreCase(name)) continue;
                RivalCities.setBar(p.server, id, town.get().id(), b, value, "debug");
                c.getSource().sendSuccess(() -> Component.literal(city.get().name() + " " + word + " set to " + value), true);
                return 1;
            }
        }
        return fail(c, "No bar " + word + " at a rival city called " + name + ". Yours: " + String.join(", ", rivalNames(c.getSource())));
    }

    private static int relation(CommandContext<CommandSourceStack> c, boolean loyalty) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        MinecraftServer server = p.server;
        int value = IntegerArgumentType.getInteger(c, "value");
        String name = StringArgumentType.getString(c, "name").trim();
        Optional<Town> town = Towns.ledBy(p);
        if (town.isPresent()) {
            for (UUID id : RivalCityData.get(server).atlas(town.get().id())) {
                Optional<RivalCity> city = RivalCityData.get(server).get(id);
                if (city.isEmpty() || !city.get().name().equalsIgnoreCase(name)) continue;
                if (loyalty) {
                    RivalCities.setLoyalty(server, id, town.get().id(), value, "debug");
                    c.getSource().sendSuccess(() -> Component.literal(city.get().name() + " loyalty set to " + value), true);
                } else {
                    int now = Opinions.of(server, id, town.get().id());
                    RivalCities.addRelation(server, id, town.get().id(), value - now, "debug");
                    int after = Opinions.of(server, id, town.get().id());
                    c.getSource().sendSuccess(() -> Component.literal(city.get().name() + " meter " + now + " -> " + after), true);
                }
                return 1;
            }
        }
        if (!loyalty) {
            Optional<Tribe> tribe = Tribes.ledBy(p);
            if (tribe.isPresent()) {
                for (RivalTribe r : Rivals.of(server, tribe.get().id())) {
                    if (!r.name().equalsIgnoreCase(name)) continue;
                    int now = Rivals.meter(server, r);
                    Relations.change(server, Side.tribe(r.tribe()), Side.tribe(r.id()), value - now);
                    int after = Rivals.meter(server, r);
                    c.getSource().sendSuccess(() -> Component.literal(r.name() + " meter " + now + " -> " + after), true);
                    return 1;
                }
            }
        }
        return fail(c, "No rival " + (loyalty ? "city" : "tribe or city") + " called " + name + ". Yours: " + String.join(", ", rivalNames(c.getSource())));
    }

    // ---- report ------------------------------------------------------------------------------------------------

    private static int report(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        MinecraftServer server = p.server;
        List<String> out = new ArrayList<>();
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
        out.add("Primordia debug report " + stamp);
        out.add("Mod " + net.neoforged.fml.ModList.get().getModContainerById(Primordia.MODID)
                .map(m -> m.getModInfo().getVersion().toString()).orElse("?") + ", player " + p.getGameProfile().getName()
                + ", " + server.getPlayerList().getPlayerCount() + " online");
        out.add("");
        List<String> broken = TestTools.broken(p);
        TestTools.trying(p).ifPresent(g -> out.add("Testing " + g.title()));
        if (!broken.isEmpty()) {
            out.add("== Marked broken in the Test menu");
            out.addAll(broken);
            out.add("");
        }
        out.add("== You");
        out.addAll(self(p));
        out.add("Health " + p.getHealth() + "/" + p.getMaxHealth() + ", food " + p.getFoodData().getFoodLevel()
                + ", creative " + p.isCreative());
        Tribes.ledBy(p).ifPresent(t -> { out.add(""); out.add("== Tribe"); out.addAll(tribe(server, t, true)); });
        Towns.ledBy(p).ifPresent(t -> { out.add(""); out.add("== Town"); out.addAll(town(server, t, true)); });
        out.add("");
        out.add("== Building orders within " + (int) FINISH_RANGE);
        for (WorkOrder o : openOrdersNear(p, FINISH_RANGE))
            out.add(o.blueprint() + " " + o.status() + " at " + o.x() + " " + o.y() + " " + o.z() + ", placed " + o.placed()
                    + (o.waitingFor().isEmpty() ? "" : ", needs " + o.waitingFor()));
        out.add("");
        out.add("== Looking at");
        HitResult hit = look(p);
        if (hit instanceof EntityHitResult eh) out.addAll(entity(p, eh.getEntity(), true));
        else if (hit instanceof BlockHitResult bh && hit.getType() != HitResult.Type.MISS) out.addAll(block(p, bh.getBlockPos()));
        out.add("");
        out.add("== Creatures within 32");
        for (CreatureEntity e : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(32))) {
            out.addAll(entity(p, e, true));
            out.add("");
        }
        out.add("== Saved world-clock jobs");
        WorldClock.pending(server).stream().limit(100).forEach(j -> out.add(j.toString()));
        try {
            Path dir = server.getServerDirectory().resolve("primordia-reports");
            Files.createDirectories(dir);
            Path file = dir.resolve("report-" + stamp + ".txt");
            Files.write(file, out, StandardCharsets.UTF_8);
            String path = file.toAbsolutePath().normalize().toString();
            c.getSource().sendSuccess(() -> Component.literal("Report written: ").append(Component.literal(path)
                    .withStyle(Style.EMPTY.withUnderlined(true).withColor(ChatFormatting.AQUA)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, path)))), false);
            return 1;
        } catch (java.io.IOException ex) {
            LOG.error("Couldn't write the debug report", ex);
            return fail(c, "Couldn't write the report: " + ex.getMessage());
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------------------

    static String shortId(String id) {
        int i = id.indexOf(':');
        return i < 0 ? id : id.substring(i + 1);
    }

    static int fail(CommandContext<CommandSourceStack> c, String msg) {
        c.getSource().sendFailure(Component.literal(msg));
        return 0;
    }
}
