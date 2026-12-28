package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CityBackStreet;
import dev.primordia.core.civ.CityGrid;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.GangRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.TownRaids;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What a gang's leader in a rival city's back street has for a town ({@link GangRules}, docs/city-folk.md): something to bring, or a fight in the yard. */
public final class CityGang {
    private CityGang() {}

    static final String GIVE = "folk:gang_give", FIGHT = "folk:gang_fight";
    /** A fight is called off once nobody of the town is this near, and thugs go for whoever is within their reach. */
    private static final double LEFT = 48, REACH = 24;

    private record Fight(UUID city, String dim, BlockPos yard, List<CreatureEntity> thugs) {}

    /** The fight each town is in. */
    private static final ServerScoped<Map<UUID, Fight>> fights = ServerScoped.of(() -> new HashMap<>()); // memory-only: a fight nobody finished is simply asked for again

    public static void register() {
        WorldClock.every(20, CityGang::tick);
    }

    // ---- their job ------------------------------------------------------------------------------------------------------

    private static int get(MinecraftServer server, RivalCity c, Town t, String key) {
        return RivalCities.progress(server, c.id(), t.id(), GangRules.ROUTE, key);
    }

    private static int window(MinecraftServer server, Town t) {
        return (int) CityMissions.window(TownSavedData.get(server).onlineDays(t.id()));
    }

    static int times(MinecraftServer server, RivalCity c, Town t) {
        return get(server, c, t, GangRules.TIMES);
    }

    /** What the leader wants of a town now, if anything. */
    public static Optional<GangRules.Job> job(MinecraftServer server, RivalCity c, Town t) {
        int window = window(server, t);
        return get(server, c, t, GangRules.DONE) == window + 1 ? Optional.empty() : Optional.of(GangRules.job(c.id(), window, server.getWorldData().getDifficulty() != Difficulty.PEACEFUL));
    }

    private static int pay(MinecraftServer server, RivalCity c, Town t) {
        return SellBack.difficulty(server).pays((int) Math.round(GangRules.pay(CityMissions.now().whole("pay_gang"), times(server, c, t))));
    }

    /** How many of what is asked for the player has at hand, with their party beside them. Hands {@code take} of it over, if that isn't 0. */
    private static int carried(ServerPlayer p, GangRules.Job j, int take) {
        java.util.function.Predicate<ItemStack> is = s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(j.item());
        if (take > 0) PartyGoods.spend(p, is, take);
        return PartyGoods.count(p, is);
    }

    static void page(ServerPlayer p, RivalCity c, Optional<Town> town, List<Component> notes, List<CityTalkPayload.Action> acts) {
        if (town.isEmpty()) return;
        Town t = town.get();
        int times = times(p.server, c, t);
        if (times > 0) notes.add(Notify.text(times == 1 ? "civ.voices.helped_once" : "civ.voices.helped", t.name(), times));
        Fight on = fights.get().get(t.id());
        if (on != null) {
            notes.add(Notify.text("civ.gang.fighting"));
            return;
        }
        Optional<GangRules.Job> job = job(p.server, c, t);
        if (job.isEmpty()) {
            notes.add(Notify.text("civ.gang.nothing"));
            return;
        }
        GangRules.Job j = job.get();
        Component money = Money.text(pay(p.server, c, t));
        if (j.kind() == GangRules.Kind.TROUBLE) {
            notes.add(Notify.text("civ.gang.trouble"));
            acts.add(CityFolk.action(FIGHT, Notify.text("civ.gang.fight"), Notify.text("civ.gang.fight.does", money, GangRules.GRUDGE), Optional.empty()));
            return;
        }
        String item = RivalCityWorld.itemName(j.item());
        int have = carried(p, j, 0);
        notes.add(Notify.text("civ.gang.bring", j.count(), item));
        acts.add(CityFolk.action(GIVE, Notify.text("civ.folk_talk.give", j.count(), item), Notify.text("civ.gang.reward", money),
                have >= j.count() ? Optional.empty() : Optional.of(Notify.text("civ.folk_talk.give.short", have))));
    }

    /** One of the buttons above. What the leader says to it; empty if it could not be done. */
    static Optional<Component> act(ServerPlayer p, RivalCity c, Town t, String action) {
        GangRules.Job j = job(p.server, c, t).orElse(null);
        if (j == null || fights.get().containsKey(t.id())) return Optional.empty();
        if (action.equals(GIVE) && j.kind() == GangRules.Kind.BRING && carried(p, j, 0) >= j.count()) {
            carried(p, j, j.count());
            done(p.server, c, t);
            return Optional.of(Notify.text("civ.gang.give.said"));
        }
        return action.equals(FIGHT) && j.kind() == GangRules.Kind.TROUBLE && start(p.serverLevel(), c, t) ? Optional.of(Notify.text("civ.gang.fight.said")) : Optional.empty();
    }

    /** The town's fund is paid, and the leader remembers it. */
    private static void done(MinecraftServer server, RivalCity c, Town t) {
        int pay = pay(server, c, t);
        RivalCities.putProgress(server, c.id(), t.id(), GangRules.ROUTE, GangRules.DONE, window(server, t) + 1);
        RivalCities.putProgress(server, c.id(), t.id(), GangRules.ROUTE, GangRules.TIMES, times(server, c, t) + 1);
        Money.earnFund(server, t.id(), pay, MoneyRules.MISSION);
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.gang.done", c.name(), Money.text(pay));
    }

    // ---- the fight ------------------------------------------------------------------------------------------------------

    private static boolean start(ServerLevel level, RivalCity c, Town t) {
        CityGrid.Ward w = CityPlanning.shownBackStreet(level.getServer(), c.id()).map(CityGrid.WARDS::get).orElse(null);
        if (w == null) return false;
        int[][] yard = CityBackStreet.yard(w);
        BlockPos middle = new BlockPos(c.x() + yard[0][0], c.y() + 1, c.z() + yard[0][1]);
        List<CreatureEntity> out = new ArrayList<>();
        int n = GangRules.thugs(members(level, t, middle).size());
        for (int i = 0; i < n; i++) {
            CreatureEntity e = Robbery.robber(level, c.species(), c.id(), c.name(), c.x() + yard[i][0], c.y() + 1, c.z() + yard[i][1]);
            if (e == null) continue;
            e.setCustomName(Notify.text("civ.gang.thug").withStyle(ChatFormatting.RED));
            out.add(e);
        }
        if (out.isEmpty()) return false;
        fights.get().put(t.id(), new Fight(c.id(), c.dim(), middle, out));
        level.playSound(null, middle, PrimordiaSounds.WAR_HORN.get(), SoundSource.HOSTILE, 1, 1.5f);
        return true;
    }

    private static List<ServerPlayer> members(ServerLevel level, Town t, BlockPos at) {
        List<UUID> all = RivalCities.members(level.getServer(), t);
        return level.players().stream().filter(p -> all.contains(p.getUUID()) && p.isAlive() && !p.isSpectator() && p.blockPosition().closerThan(at, LEFT)).toList();
    }

    private static void tick(MinecraftServer server) {
        for (Map.Entry<UUID, Fight> e : List.copyOf(fights.get().entrySet())) step(server, e.getKey(), e.getValue());
    }

    private static void step(MinecraftServer server, UUID town, Fight f) {
        Town t = TownSavedData.get(server).get(town).orElse(null);
        RivalCity c = RivalCityData.get(server).get(f.city()).orElse(null);
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(f.dim())));
        List<CreatureEntity> up = f.thugs().stream().filter(x -> x.isAlive() && !x.isRemoved()).toList();
        boolean beaten = up.isEmpty() && f.thugs().stream().allMatch(x -> x.getRemovalReason() == null || x.getRemovalReason() == Entity.RemovalReason.KILLED);
        if (t != null && c != null && beaten) {
            fights.get().remove(town);
            done(server, c, t);
            CityVoices.lean(server, c.id(), town, Voice.Role.CAPTAIN, -GangRules.GRUDGE);
            return;
        }
        if (t == null || c == null || level == null || up.isEmpty() || members(level, t, f.yard()).isEmpty()) {
            fights.get().remove(town);
            up.forEach(Entity::discard);
            if (t != null) Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.HINT, "civ.gang.gone");
            return;
        }
        for (CreatureEntity x : up) {
            if (x.getTarget() != null && TownRaids.foe(server, t, x.getTarget())) continue;
            x.setTarget(level.getEntitiesOfClass(LivingEntity.class, x.getBoundingBox().inflate(REACH), l -> TownRaids.foe(server, t, l)).stream()
                    .min(Comparator.comparingDouble(l -> l.distanceToSqr(x))).orElse(null));
        }
    }

    /** For tests: the thugs a town has to fight now. */
    public static List<CreatureEntity> forTestsThugs(UUID town) {
        return Optional.ofNullable(fights.get().get(town)).map(Fight::thugs).orElse(List.of());
    }

    public static void forTestsStep(MinecraftServer server) {
        tick(server);
    }
}
