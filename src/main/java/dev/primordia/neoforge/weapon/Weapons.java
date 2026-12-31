package dev.primordia.neoforge.weapon;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.MarketRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.WeaponLook;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.weapon.CarvingRules;
import dev.primordia.core.weapon.Design;
import dev.primordia.core.weapon.Material;
import dev.primordia.core.weapon.Piece.Family;
import dev.primordia.core.weapon.Piece.Way;
import dev.primordia.core.weapon.Piece;
import dev.primordia.core.weapon.Quality;
import dev.primordia.core.weapon.Weapon;
import dev.primordia.core.weapon.WeaponBook;
import dev.primordia.neoforge.civ.Towns;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.WeaponActPayload;
import dev.primordia.neoforge.network.WeaponBookPayload;
import dev.primordia.neoforge.skill.Learning;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.voyage.Minerals;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.Ticks;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The weapons players own, make and wear (docs/weapon-parts.md). {@link WeaponsData} is the only place a weapon is kept; what a body has on is
 * looked up there, so taking a weapon off, dying and changing hands can never lose or double one.
 */
public final class Weapons {
    private Weapons() {}

    /** How far off a companion may be to be handed a weapon at the Nest. */
    private static final double HAND_OVER = 48;
    private static final int REST_EVERY = 200;

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) send(p, "", null); });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p && Ticks.every(p, REST_EVERY)) { rest(p); look(p); } });
        // Last, so a death that something put off takes nothing.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.getServer() != null) died(c);
        });
        HeldThings.register();
        WeaponBlows.register();
        WeaponBooks.register();
    }

    // ---- the books ------------------------------------------------------------------------------------------

    public static WeaponBook book(MinecraftServer server, UUID player) { return WeaponsData.get(server).get().of(player); }

    /** The one way a book changes. Whoever owns it is told, if they are here. */
    private static void change(MinecraftServer server, UUID player, UnaryOperator<WeaponBook> change, String event, UUID about) {
        WeaponBook was = book(server, player);
        WeaponsData.get(server).update(a -> a.with(player, change));
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null && (!event.isEmpty() || !book(server, player).equals(was))) send(p, event, about);
    }

    /** The same for what teaches carving as well, if they are here: {@code p}. */
    private static void learn(MinecraftServer server, UUID player, @Nullable ServerPlayer p, WeaponBook.Done done, UnaryOperator<WeaponBook> also, String event, UUID about) {
        if (p != null && done.learned() > 0) {
            Learning.teach(p, Skill.CARVING, CarvingRules.TEACHES * done.learned(), false);
            Learning.learn(p);
        }
        change(server, player, b -> also.apply(done.book()), event, about); // last, so that whoever is told has the skill already
    }

    /** How sure a player's hand is ({@link CarvingRules#hand}). */
    private static double hand(MinecraftServer server, UUID player) { return CarvingRules.hand(Skills.value(server, player, Skill.CARVING)); }

    /** What a world from before the sheets kept of their skill, by player. */
    public static Map<UUID, Double> oldSkill(MinecraftServer server) { return WeaponsData.get(server).get().carving(); }

    public static void forgetOldSkill(MinecraftServer server) { WeaponsData.get(server).update(dev.primordia.core.weapon.Armoury::withoutCarving); }

    /** What a player may learn and make by now: bone in the Creature stage, iron once they can lead a tribe, tier III in a town, and tier IV when that town has won a city. */
    public static int openTier(ServerPlayer p) {
        if (Stages.isSpawnling(p)) return 0;
        if (!Stages.allows(p, StageRules.Feature.TRIBE_COMMAND)) return Forms.genome(p).isPresent() ? CarvingRules.CREATURE_TIER : 0;
        Optional<Town> town = Towns.teamTown(p);
        boolean city = town.filter(t -> RivalCityData.get(p.server).held(t.id()) > 0).isPresent();
        return CarvingRules.openTier(town.isPresent(), city, book(p.server, p.getUUID()).known());
    }

    /** What each player here was last told is open. */
    private static final ServerScoped<Map<UUID, Integer>> TOLD = ServerScoped.perPlayer(HashMap::new); // memory-only: told again on joining

    private static void send(ServerPlayer p, String event, UUID about) {
        int open = openTier(p);
        Integer was = TOLD.get().put(p.getUUID(), open);
        Net.send(p, new WeaponBookPayload(book(p.server, p.getUUID()), open, event, Optional.ofNullable(about)));
        if (was != null && open > was && open >= CarvingRules.TOWN_TIER) Notify.event(p, "tribe", open >= CarvingRules.CITY_WON_TIER ? "weapon.tier_4" : "weapon.tier_3");
    }

    /** The stage changed, and with it what may be made. */
    public static void refresh(ServerPlayer p) { send(p, "", null); }

    /** A town founded or joined and a city won open more, and nothing else says so. */
    private static void look(ServerPlayer p) { if (!Integer.valueOf(openTier(p)).equals(TOLD.get().get(p.getUUID()))) refresh(p); }

    private static void rest(ServerPlayer p) {
        WeaponBook b = book(p.server, p.getUUID());
        double hand = hand(p.server, p.getUUID());
        if (b.stamina() >= CarvingRules.maxStamina(hand) || !NestBlock.nestNear(p.level(), p.blockPosition())) return;
        change(p.server, p.getUUID(), x -> x.rested(Math.round(REST_EVERY * (1 + Talents.own(p, Boon.STAMINA))), hand), "", null);
    }

    // ---- who wears what -------------------------------------------------------------------------------------

    /** Whether a body has what a weapon of this family is worn on. */
    public static boolean fits(Optional<Genome> g, Family family) { return g.filter(x -> WeaponLook.place(x, family, PartDataLoader.INSTANCE) >= 0).isPresent(); }

    /** The families a body can wear. */
    public static Set<Family> fits(Optional<Genome> g) {
        Set<Family> out = EnumSet.noneOf(Family.class);
        for (Family f : Family.values()) if (fits(g, f)) out.add(f);
        return out;
    }

    /** Whether a weapon does anything here: in an arena, only one a creature could make. */
    private static boolean works(net.minecraft.world.level.Level level, Weapon w) {
        return !dev.primordia.neoforge.arena.ArenaLevel.is(level) || w.design().topTier() <= dev.primordia.core.crown.ArenaBody.WEAPON_TIER;
    }

    /** The weapons on a player's body, whatever is in their hand. */
    public static List<Weapon> worn(ServerPlayer p) {
        if (Stages.isSpawnling(p)) return List.of();
        List<Weapon> all = book(p.server, p.getUUID()).wornBy(p.getUUID());
        return all.isEmpty() ? all : all.stream().filter(w -> fits(Forms.genome(p), w.family()) && works(p.level(), w)).toList();
    }

    /** The one among them for a way of attacking. */
    public static Optional<Weapon> worn(ServerPlayer p, Way way) { return worn(p).stream().filter(w -> w.family().way == way).findFirst(); }

    /** The weapon a player strikes a plain blow with: the one they wear, whatever is in their hand. */
    public static Optional<Weapon> inUse(ServerPlayer p) { return worn(p, Way.BLOW); }

    /** The weapon on a creature: one of its own player's, and only while it is theirs alone. {@link CreatureEntity#weapon} remembers it. */
    static Optional<Weapon> worn(CreatureEntity c) {
        CreatureEntity.StandsFor of = c.standsFor().orElse(null);
        if (of != null) return c.getServer() == null ? Optional.empty() : book(c.getServer(), of.owner()).wornBy(of.id()).stream().filter(w -> fits(c.genome(), w.family()) && works(c.level(), w)).findFirst();
        UUID owner = c.getOwnerUUID();
        if (owner == null || !c.ownCompanion() || c.getServer() == null) return Optional.empty();
        return book(c.getServer(), owner).wornBy(c.getUUID()).stream().filter(w -> fits(c.genome(), w.family()) && works(c.level(), w)).findFirst();
    }

    /**
     * Shows on a creature what the books say it wears. Run now and then for each companion, so it holds however a creature changes hands: a
     * weapon of anyone but its owner comes off it and is only kept again.
     */
    public static void refresh(CreatureEntity c) {
        MinecraftServer server = c.getServer();
        if (server == null) return;
        UUID owner = c.ownCompanion() ? c.getOwnerUUID() : null;
        WeaponsData.get(server).get().books().forEach((p, b) -> { if (!p.equals(owner) && !b.wornBy(c.getUUID()).isEmpty()) change(server, p, x -> x.takeOff(c.getUUID()), "", null); });
        c.showWeapon(worn(c).orElse(null));
    }

    private static void died(CreatureEntity c) {
        for (UUID p : WeaponsData.get(c.getServer()).get().books().keySet()) change(c.getServer(), p, b -> b.takeOff(c.getUUID()), "", null);
        c.showWeapon(null);
    }

    /** After anything about a wearer's weapon changed. */
    private static void shown(MinecraftServer server, UUID wearer) {
        ServerPlayer p = server.getPlayerList().getPlayer(wearer);
        if (p != null) {
            Forms.applyStats(p);
            Forms.sync(p);
            return;
        }
        for (var level : server.getAllLevels()) if (level.getEntity(wearer) instanceof CreatureEntity c) refresh(c);
    }

    // ---- what a player asks for -----------------------------------------------------------------------------

    /** Does what the Shape view asks, if the rules let it. Says why not otherwise. */
    public static boolean act(ServerPlayer p, WeaponActPayload.Act act, UUID weapon, UUID wearer, String code) {
        String why = switch (act) {
            case MAKE -> Design.parse(code).map(d -> make(p, d)).orElse("gone");
            case SALVAGE -> salvage(p, weapon);
            case WEAR -> wear(p, weapon, wearer);
            case TAKE_OFF -> takeOff(p, weapon);
        };
        if (why.isEmpty()) return true;
        Notify.bar(p, Notify.Tone.NOTE, "weapon.no." + why);
        send(p, "no", null); // what they see may be out of date
        return false;
    }

    /** The smith whose forge a player uses, by their entity. */
    private static final ServerScoped<Map<UUID, Integer>> FORGES = ServerScoped.perPlayer(HashMap::new); // memory-only: a screen that is open
    /** Further than this from the smith, and the forge is out of reach. */
    private static final double FORGE_REACH = 16;

    /** A smith lets a player work at their forge (docs/city-folk.md). Whether they could work anywhere. */
    public static boolean atForge(ServerPlayer p, net.minecraft.world.entity.Entity smith) {
        if (openTier(p) == 0 || Forms.genome(p).isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "weapon.no.stage");
            return false;
        }
        FORGES.get().put(p.getUUID(), smith.getId());
        send(p, "forge", null);
        return true;
    }

    private static boolean byForge(ServerPlayer p) {
        Integer id = FORGES.get().get(p.getUUID());
        var smith = id == null ? null : p.level().getEntity(id);
        return smith != null && smith.isAlive() && smith.distanceTo(p) <= FORGE_REACH;
    }

    /** Why nothing can be carved here and now; "" when it can. */
    private static String closed(ServerPlayer p) {
        if (openTier(p) == 0 || Forms.genome(p).isEmpty()) return "stage";
        return !p.isAlive() || Forms.isDowned(p) || !NestBlock.nestNear(p.level(), p.blockPosition()) && !byForge(p) ? "nest" : "";
    }

    private static String bar(WeaponBook.Bar bar) { return bar == WeaponBook.Bar.NONE ? "" : bar.name().toLowerCase(java.util.Locale.ROOT); }

    private static String make(ServerPlayer p, Design d) {
        String closed = closed(p);
        if (!closed.isEmpty()) return closed;
        String bar = bar(book(p.server, p.getUUID()).canMake(d, openTier(p)));
        if (bar.equals("tier_closed")) return CarvingRules.closed(d.topTier());
        if (!bar.isEmpty()) return bar;
        String unpaid = pay(p, d);
        if (!unpaid.isEmpty()) return unpaid;
        UUID id = UUID.randomUUID();
        learn(p.server, p.getUUID(), p, book(p.server, p.getUUID()).make(id, d, p.getGameProfile().getName(), openTier(p), hand(p.server, p.getUUID()) + Talents.own(p, Boon.CRAFT), Talents.own(p, Boon.PIECES), java.util.random.RandomGenerator.of("L64X128MixRandom")),
                b -> b.keep(d), "made", id);
        return "";
    }

    /** Takes what a design costs, or says that something is missing and takes nothing. */
    private static String pay(ServerPlayer p, Design d) {
        Map<Material, Integer> cost = CarvingRules.cost(d);
        if (!p.hasInfiniteMaterials()) {
            for (var c : cost.entrySet()) if (has(p, c.getKey()) < c.getValue()) return "materials";
            if (p.getInventory().countItem(Items.CHARCOAL) < CarvingRules.CHARCOAL) return "materials";
            int gems = CarvingRules.minerals(cost.getOrDefault(Material.SCRAP, 0), p.getInventory().countItem(Items.NETHERITE_SCRAP));
            cost.forEach((m, n) -> take(p, item(m), Math.min(n, p.getInventory().countItem(item(m)))));
            Minerals.take(p, gems);
            take(p, Items.CHARCOAL, CarvingRules.CHARCOAL);
        }
        return "";
    }

    public static String forTestsPay(ServerPlayer p, Design d) { return pay(p, d); }

    private static String salvage(ServerPlayer p, UUID weapon) {
        String closed = closed(p);
        if (!closed.isEmpty()) return closed;
        String bar = bar(book(p.server, p.getUUID()).canSalvage(weapon));
        if (!bar.isEmpty()) return bar;
        Weapon w = book(p.server, p.getUUID()).weapon(weapon).orElseThrow();
        learn(p.server, p.getUUID(), p, book(p.server, p.getUUID()).salvage(weapon, openTier(p), Talents.own(p, Boon.PIECES), java.util.random.RandomGenerator.of("L64X128MixRandom")), b -> b, "salvaged", weapon);
        CarvingRules.remains(w.design()).forEach((m, n) -> p.getInventory().placeItemBackInInventory(new ItemStack(item(m), n)));
        if (p.getRandom().nextDouble() < Talents.own(p, Boon.SALVAGE)) p.getInventory().placeItemBackInInventory(new ItemStack(item(Material.of(w.design().topTier()))));
        return "";
    }

    /** What a body has to have for it. */
    private static String needs(Family f) {
        return switch (f) {
            case CLAW -> "arms";
            case TAIL -> "tail";
            case JAW -> "mouth";
            case SHOOTER -> "shooter";
        };
    }

    private static String wear(ServerPlayer p, UUID weapon, UUID wearer) {
        String closed = closed(p);
        if (!closed.isEmpty()) return closed;
        Weapon w = book(p.server, p.getUUID()).weapon(weapon).orElse(null);
        if (w == null) return "gone";
        if (!wearer.equals(p.getUUID())) {
            if (!(p.serverLevel().getEntity(wearer) instanceof CreatureEntity c) || !c.isAlive() || !c.ownCompanion() || !p.getUUID().equals(c.getOwnerUUID())
                    || c.distanceTo(p) > HAND_OVER) return "companion";
            if (!fits(c.genome(), w.family())) return needs(w.family());
        } else if (!fits(Forms.genome(p), w.family())) return needs(w.family());
        change(p.server, p.getUUID(), b -> b.wear(weapon, wearer, !wearer.equals(p.getUUID())), "worn", weapon);
        w.wearer().filter(was -> !was.equals(wearer)).ifPresent(was -> shown(p.server, was));
        shown(p.server, wearer);
        return "";
    }

    /** Anywhere and always, so that nothing can hold on to a weapon. */
    private static String takeOff(ServerPlayer p, UUID weapon) {
        UUID wearer = book(p.server, p.getUUID()).weapon(weapon).flatMap(Weapon::wearer).orElse(null);
        if (wearer == null) return "gone";
        change(p.server, p.getUUID(), b -> b.takeOff(wearer), "off", weapon);
        shown(p.server, wearer);
        return "";
    }

    /** How much of a material somebody has for a weapon: planet minerals stand in for Netherite scrap ({@link CarvingRules#MINERALS_FOR_SCRAP}). */
    public static int has(net.minecraft.world.entity.player.Player p, Material m) {
        return p.getInventory().countItem(item(m)) + (m == Material.SCRAP ? Minerals.count(p) / CarvingRules.MINERALS_FOR_SCRAP : 0);
    }

    public static Item item(Material m) {
        return switch (m) {
            case BONE -> Items.BONE;
            case IRON -> Items.IRON_INGOT;
            case DIAMOND -> Items.DIAMOND;
            case SCRAP -> Items.NETHERITE_SCRAP;
            case GIANT -> GiantBones.ITEM.get();
        };
    }

    private static void take(ServerPlayer p, Item item, int n) {
        p.getInventory().clearOrCountMatchingItems(s -> s.is(item), n, p.inventoryMenu.getCraftSlots());
    }

    /** A book went onto one of their weapons. */
    static void enchanted(ServerPlayer p, Weapon now) { change(p.server, p.getUUID(), b -> b.with(now), "book", now.id()); }

    // ---- the market -----------------------------------------------------------------------------------------

    /** These weapons of a player's, or empty when one of them isn't theirs to sell: gone, or on somebody. */
    public static Optional<List<Weapon>> forSale(ServerPlayer p, java.util.Set<UUID> weapons) {
        WeaponBook b = book(p.server, p.getUUID());
        List<Weapon> out = weapons.stream().flatMap(id -> b.weapon(id).stream()).filter(w -> w.wearer().isEmpty()).toList();
        return out.size() == weapons.size() ? Optional.of(out) : Optional.empty();
    }

    /** They are gone for good, sold or given to troops. Only after {@link #forSale}, and whoever calls it pays. */
    public static void spent(ServerPlayer p, java.util.Set<UUID> weapons) {
        change(p.server, p.getUUID(), b -> {
            for (UUID id : weapons) b = b.without(id);
            return b;
        }, "", null);
    }

    // ---- prizes ---------------------------------------------------------------------------------------------

    /** A weapon taken from a foe goes to {@code player}, here or not. */
    public static Weapon win(MinecraftServer server, UUID player, int tier, String from) {
        var random = java.util.random.RandomGenerator.of("L64X128MixRandom");
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        Design d = CarvingRules.prize(p == null ? Set.of() : fits(Forms.genome(p)), tier, book(server, player).known(), random);
        return win(server, player, d, CarvingRules.prizeQuality(d, random), from);
    }

    /** The same for a weapon that was settled beforehand. */
    public static Weapon win(MinecraftServer server, UUID player, Design d, Quality q, String from) {
        Weapon w = new Weapon(UUID.randomUUID(), d, q, from, true, Optional.empty());
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        learn(server, player, p, book(server, player).won(w, p == null ? d.topTier() : openTier(p), java.util.random.RandomGenerator.of("L64X128MixRandom")), b -> b, "won", w.id());
        if (p != null) Notify.event(p, "tribe", book(server, player).weapon(w.id()).isPresent() ? "weapon.won" : "weapon.won_full", w.title(), from);
        return w;
    }

    /** One brought home from a won field. It is only kept: like any other it is put on at a Nest. */
    public static void take(MinecraftServer server, UUID player, CarvingRules.Prize prize, String from) {
        Weapon w = new Weapon(UUID.randomUUID(), prize.design(), prize.quality(), from, true, Optional.empty());
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        learn(server, player, p, book(server, player).won(w, p == null ? prize.design().topTier() : openTier(p), java.util.random.RandomGenerator.of("L64X128MixRandom")), b -> b, "won", w.id());
        if (p != null && book(server, player).weapon(w.id()).isEmpty()) Notify.event(p, "tribe", "weapon.won_full", w.title(), from);
    }

    /** The first time a rival tribe's chief falls, their weapon goes to whoever leads the tribe that beat them. */
    public static void chiefBeaten(MinecraftServer server, UUID rival, UUID player, String from) {
        if (WeaponsData.get(server).get().chiefs().contains(rival)) return;
        WeaponsData.get(server).update(a -> a.chiefPaid(rival));
        win(server, player, 2, from);
    }

    // ---- for tests ------------------------------------------------------------------------------------------

    public static void forTest(MinecraftServer server, UUID player, UnaryOperator<WeaponBook> change) { change(server, player, change, "", null); }
}
