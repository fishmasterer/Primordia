package dev.primordia.neoforge.civ.hero;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.civ.hero.HeroHeart;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.species.GivenNames;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.Recruits;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.CreatureRecord;
import dev.primordia.neoforge.entity.Nests;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.HeroPayload;
import dev.primordia.neoforge.network.SkillPagePayload;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.skill.Learning;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.core.stage.StageFlow;
import dev.primordia.core.genome.Genome;
import java.util.Arrays;
import dev.primordia.neoforge.network.PartyPayload;
import dev.primordia.neoforge.tribe.KinStories;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** A hero's page (docs/heroes.md): what it shows a player, and what they decide on it. */
public final class HeroDesk {
    private HeroDesk() {}

    private static final List<EquipmentSlot> OUTFIT = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    public static void act(ServerPlayer p, HeroActionPayload m) {
        boolean show = switch (m.action()) {
            case ASK -> true;
            case PLAYHOUSE -> {
                playhouse(p);
                yield false;
            }
            case NAME -> {
                CreatureEntity c = find(p.server, m.id());
                if (c != null) Heroes.name(p, c);
                yield true;
            }
            case RAISE -> {
                Heroes.raise(p, m.id());
                yield true;
            }
            case HIRE -> {
                hire(p).ifPresentOrElse(c -> show(p, c.getUUID()), () -> playhouse(p));
                yield false;
            }
            case DISMISS -> {
                if (own(p, m.id()).isPresent()) Heroes.dismiss(p.server, m.id());
                yield true;
            }
            case PERK -> {
                Talent.byId(m.perk()).ifPresent(k -> Heroes.choose(p, m.id(), k));
                yield true;
            }
            case PROMISE, REFUSE -> {
                HeroHearts.answer(p, m.id(), m.action() == HeroActionPayload.Action.PROMISE);
                yield true;
            }
            case DUTIES -> {
                Duties.show(p, m.id());
                yield false;
            }
            case GOVERNORS -> {
                Duties.governors(p, m.id());
                yield false;
            }
            case SEND -> {
                Duties.senders(p, m.id(), m.perk());
                yield false;
            }
            case SKILLS -> {
                Net.send(p, skills(p));
                yield false;
            }
            case TALENT -> {
                Talent.byId(m.perk()).ifPresent(k -> { if (m.id().equals(p.getUUID())) Talents.choose(p, k); else Heroes.choose(p, m.id(), k); });
                Net.send(p, skills(p));
                yield false;
            }
            case FOCUS, ATTRIBUTE, POINTS -> {
                place(p, m);
                Net.send(p, skills(p));
                yield false;
            }
            case FIEFS -> {
                dev.primordia.neoforge.civ.rival.Fiefs.show(p, m.id());
                yield false;
            }
            case DUTY -> {
                if (m.perk().startsWith(dev.primordia.neoforge.civ.rival.Fiefs.PICK)) dev.primordia.neoforge.civ.rival.Fiefs.give(p, m.id(), m.perk());
                else Duties.give(p, m.id(), m.perk());
                yield false;
            }
        };
        if (show) show(p, m.id());
    }

    /** A point goes where its owner wants it, if they have one and can learn that. */
    private static void place(ServerPlayer p, HeroActionPayload m) {
        SkillPagePayload.Person who = skills(p).people().stream().filter(x -> x.id().equals(m.id())).findFirst().orElse(null);
        if (who == null) return;
        boolean you = m.id().equals(p.getUUID());
        UnaryOperator<Growth> change = switch (m.action()) {
            case FOCUS -> Skill.byId(m.perk()).filter(who.open()::contains).<UnaryOperator<Growth>>map(s -> g -> g.place(s)).orElse(null);
            case ATTRIBUTE -> who.open().stream().map(s -> s.attribute).filter(a -> a.id().equals(m.perk())).findFirst().<UnaryOperator<Growth>>map(a -> g -> g.place(a)).orElse(null);
            default -> you ? null : g -> g.withByHand(!g.byHand());
        };
        if (change == null) return;
        if (you) Skills.grow(p, change);
        else Heroes.place(p, m.id(), change);
    }

    private static Optional<Hero> own(ServerPlayer p, UUID id) {
        return Heroes.get(p.server, id).filter(h -> h.owner().equals(p.getUUID()));
    }

    @Nullable
    static CreatureEntity find(MinecraftServer server, UUID id) {
        for (ServerLevel l : server.getAllLevels()) if (l.getEntity(id) instanceof CreatureEntity c && c.isAlive()) return c;
        return null;
    }

    private static void show(ServerPlayer p, UUID id) {
        view(p, id).ifPresent(v -> Net.send(p, v));
    }

    /** The page of a player's hero, or of their own companion or kin who could be one. */
    public static Optional<HeroPayload> view(ServerPlayer p, UUID id) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        int colour = t == null ? 0 : Garrisons.colour(server, t);
        CreatureEntity c = find(server, id);
        Hero h = own(p, id).orElse(null);
        if (h != null) return Optional.of(new HeroPayload(id, h.name(), h.kind() == Hero.Kind.KIN, HeroPayload.About.HERO, "", body(p.server, p.getUUID(), id, c), colour, task(p, id, c), place(p, t, h), hours(p, id),
                Heroes.cost(h.pay()), 0, h.settled(Heroes.fights(server, h)).sheet(), Heroes.fights(server, h), outfit(c), KinStories.of(server, id).deeds(), Optional.empty(), heart(h, HeroHearts.day(p))));
        if (c == null || Heroes.of(c).isPresent()) return Optional.empty();
        var member = Tribes.ledBy(p).flatMap(x -> x.find(id));
        boolean kin = member.filter(m -> m.kin()).isPresent();
        if (member.isEmpty() && !(c.ownCompanion() && p.getUUID().equals(c.getOwnerUUID()))) return Optional.empty();
        String why = t == null ? "no_town" : c.isBaby() ? "young" : kin && member.get().newcomer() ? "newcomer"
                : Heroes.room(server, p.getUUID(), kin ? Hero.Kind.KIN : Hero.Kind.COMPANION) == 0 ? kin ? "full.kin" : "full.companion" : "";
        return Optional.of(new HeroPayload(id, c.getName().getString(), kin, kin ? HeroPayload.About.RAISE : HeroPayload.About.NAME, why, c.genome(), colour, task(p, id, c), "", 0, 0, 0,
                Sheet.NONE, SkillParts.fights(c.genome(), PartDataLoader.INSTANCE), outfit(c), KinStories.of(server, id).deeds(), Optional.empty(), HeroPayload.Heart.NONE));
    }

    private static HeroPayload.Heart heart(Hero h, long day) {
        HeroHeart e = h.heart();
        return new HeroPayload.Heart(e.temper().id(), e.feels(), e.says().map(d -> d.id()).orElse(""), e.believes(day));
    }

    /** The skill page: the player's own sheet and those of their heroes, or nobody before there is a body to learn with. */
    public static SkillPagePayload skills(ServerPlayer p) {
        String stage = StageFlow.furthest(Stages.current(p), Stages.progress(p).completed());
        List<SkillPagePayload.Person> all = new ArrayList<>();
        List<Skill> open = Arrays.stream(Skill.values()).filter(s -> Learning.open(p, s)).toList();
        Genome own = Forms.genome(p).orElse(null);
        if (own == null || open.isEmpty()) return new SkillPagePayload(stage, all);
        all.add(new SkillPagePayload.Person(p.getUUID(), p.getGameProfile().getName(), own, Skills.of(p.server, p.getUUID()), open, open.stream().filter(s -> !SkillParts.has(s, Forms.fight(p))).toList()));
        for (Hero h : Heroes.owned(p.server, p.getUUID())) {
            Skill fights = Heroes.fights(p.server, h);
            body(p.server, p.getUUID(), h.id(), find(p.server, h.id())).ifPresent(b -> all.add(new SkillPagePayload.Person(h.id(), h.name(), b, h.settled(fights).sheet(),
                    HeroRules.skills(fights), List.of())));
        }
        return new SkillPagePayload(stage, all);
    }

    /** A player's heroes for the Party screen: those who go with them first. One nobody knows the whereabouts of isn't shown. */
    public static List<PartyPayload.Hero> cards(ServerPlayer p) {
        List<PartyPayload.Hero> out = new ArrayList<>();
        for (Hero h : Heroes.owned(p.server, p.getUUID())) {
            CreatureEntity c = find(p.server, h.id());
            Skill best = HeroRules.SKILLS.stream().max(Comparator.comparingDouble(h::value)).map(s -> s.fights() ? Heroes.fights(p.server, h) : s).orElseThrow();
            body(p.server, p.getUUID(), h.id(), c).ifPresent(b -> out.add(new PartyPayload.Hero(h.id(), h.name(), b, 1, h.kind() == Hero.Kind.KIN ? "kin" : "companion", task(p, h.id(), c),
                    h.level(best) == 0 ? "" : best.id(), h.level(best), !HeroRules.open(h, Heroes.fights(p.server, h)).isEmpty())));
        }
        out.sort(Comparator.comparing(h -> !h.task().equals("with")));
        return out;
    }

    private static List<ItemStack> outfit(@Nullable CreatureEntity c) {
        return OUTFIT.stream().map(s -> c == null ? ItemStack.EMPTY : c.getItemBySlot(s).copy()).toList();
    }

    /** What a hero looks like: as they stand, or as they are stored or recover. */
    static Optional<Genome> body(MinecraftServer server, UUID owner, UUID id, @Nullable CreatureEntity c) {
        if (c != null) return c.genome();
        CreatureStorage storage = CreatureStorage.get(server);
        CompoundTag kept = storage.recovering(owner).stream().filter(r -> r.id().equals(id)).map(r -> r.creature).findFirst()
                .orElseGet(() -> storage.stored(owner, id).orElse(null));
        return kept == null ? Optional.empty() : CreatureRecord.summary(kept).genome().flatMap(g -> GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, g).result());
    }

    /** What a hero does or where they are: a key under {@code hero.task}. */
    static String task(ServerPlayer p, UUID id, @Nullable CreatureEntity c) {
        if (Fainting.recovers(p.server, p.getUUID(), id)) return "hurt";
        Duty.Kind duty = Heroes.get(p.server, id).map(h -> h.duty().kind()).orElse(Duty.Kind.NONE);
        if (duty.leads() && Captains.party(p.server, id).isEmpty()) return "returns";
        if (Heroes.get(p.server, id).filter(h -> h.duty().errand().isPresent() && h.duty().x() <= 0).isPresent()) return "walks";
        if (duty != Duty.Kind.NONE) return duty.id();
        var home = TribeSavedData.get(p.server).withMember(id);
        if (home.isPresent()) return Crews.leaders(p.server, home.get()).containsValue(id) ? "leads" : "home";
        if (c != null) return c.isDowned() ? "down" : Heroes.near(p, c) ? "with" : "waits";
        return CreatureStorage.get(p.server).stored(p.getUUID(), id).isPresent() ? "stored" : "far";
    }

    /** The name of where a hero does their duty, if it has one. */
    private static String place(ServerPlayer p, @Nullable Town t, Hero h) {
        UUID of = h.duty().of();
        return t == null || of.equals(Duty.NOBODY) ? "" : of.equals(t.id()) ? t.name() : dev.primordia.neoforge.civ.TownSavedData.get(p.server).get(of).map(Town::name)
                .or(() -> RivalCityData.get(p.server).get(of).map(RivalCity::name)).or(() -> Optional.ofNullable(p.server.getPlayerList().getPlayer(of)).map(o -> o.getGameProfile().getName())).orElse("");
    }

    static int hours(ServerPlayer p, UUID id) {
        return CreatureStorage.get(p.server).recovering(p.getUUID()).stream().filter(r -> r.id().equals(id)).findFirst().map(r -> Math.ceilDiv(Math.max(1, r.left()), 1_000)).orElse(0);
    }

    // ---- at a city's Playhouse --------------------------------------------------------------------------------------

    /** Somebody who waits at a city's Playhouse to be hired. */
    private record Wanderer(RivalCity city, long time, String name, Genome body, Sheet knows, HeroHeart.Temper temper, int price) {}

    /** Who waits in the city a player hires in: somebody of another people, for a week, unless they were hired. No village has a Playhouse. */
    private static Optional<Wanderer> waits(ServerPlayer p) {
        MinecraftServer server = p.server;
        RivalCity city = Recruits.cityOf(p).filter(c -> c.size() != dev.primordia.core.civ.CitySize.VILLAGE).orElse(null);
        long time = HeroRules.time(WorldClock.day(server));
        if (city == null || Heroes.book(server).hired().getOrDefault(city.id(), -1L) == time) return Optional.empty();
        long seed = city.id().getMostSignificantBits() ^ time * 0x9E3779B97F4A7C15L;
        List<Genome> peoples = ForHire.peoples(server, city);
        if (peoples.isEmpty()) return Optional.empty();
        Genome body = peoples.get((int) Math.floorMod(seed >>> 7, (long) peoples.size()));
        Sheet knows = HeroRules.wanderer(seed, SkillParts.fights(Optional.of(body), PartDataLoader.INSTANCE));
        int price = Heroes.cost(HeroRules.price(knows));
        return Optional.of(new Wanderer(city, time, GivenNames.pick(body.name(), seed, List.of()), body, knows, HeroHeart.Temper.of(seed), price));
    }

    private static String stop(ServerPlayer p, Town t, Wanderer w) {
        String no = Recruits.stop(p, t, w.city());
        if (!no.isEmpty()) return no;
        if (Heroes.room(p.server, p.getUUID(), Hero.Kind.COMPANION) == 0) return "full.companion";
        if (!CreatureEntity.hasRoomFor(p)) return p.getData(Primordia.HOME).isEmpty() ? "no_nest" : "pack";
        return Money.fund(p.server, t.id()) < w.price() ? "poor" : "";
    }

    /** Somebody at a tavern who looks for work: their name and price. The player has to be standing by whoever speaks for the city. */
    public static Optional<Map.Entry<String, Integer>> waiting(ServerPlayer p) {
        return waits(p).map(w -> Map.entry(w.name(), w.price()));
    }

    /** Whether one more creature has no room beside the player, and goes to their Storage. */
    private static boolean stored(ServerPlayer p) {
        return CreatureEntity.packSize(p) >= CreatureEntity.packLimit(p);
    }

    /** Shows a player who waits at the Playhouse of the city they hire in. */
    public static void playhouse(ServerPlayer p) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        Wanderer w = t == null ? null : waits(p).orElse(null);
        if (w == null) {
            Notify.bar(p, Notify.Tone.NOTE, "civ.heroes.nobody");
            return;
        }
        Net.send(p, view(p, t, w));
    }

    /** The page of whoever waits in the city a player hires in. */
    public static Optional<HeroPayload> forHire(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID()).flatMap(t -> waits(p).map(w -> view(p, t, w)));
    }

    private static HeroPayload view(ServerPlayer p, Town t, Wanderer w) {
        int left = HeroRules.left(WorldClock.day(p.server));
        return new HeroPayload(HeroActionPayload.NOBODY, w.name(), false, HeroPayload.About.HIRE, stop(p, t, w), Optional.of(w.body()), Garrisons.colour(p.server, t), "", w.city().name(), 0,
                Heroes.cost(HeroRules.PAY), w.price(), w.knows(), SkillParts.fights(Optional.of(w.body()), PartDataLoader.INSTANCE), outfit(null), List.of(),
                Optional.of(new HeroPayload.Offer(left, Money.fund(p.server, t.id()), stored(p))), new HeroPayload.Heart(w.temper().id(), 0, "", false));
    }

    /** Hires whoever waits: the town's fund pays, and they go with the player from then on, or to their Storage while the pack is full. */
    public static Optional<CreatureEntity> hire(ServerPlayer p) {
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        Wanderer w = t == null ? null : waits(p).orElse(null);
        if (w == null || !stop(p, t, w).isEmpty() || !Roles.check(p, t, TownRoles.Act.FUND)) return Optional.empty();
        boolean stored = stored(p);
        CreatureEntity c = Primordia.CREATURE.get().create(p.serverLevel());
        if (c == null || !Money.charge(p.server, t.id(), w.price(), MoneyRules.RECRUITS)) return Optional.empty();
        c.setGenome(w.body());
        c.setDwelling(w.city().dwelling());
        c.moveTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
        c.tame(p);
        c.setGivenName(w.name());
        c.setHealth(c.getMaxHealth());
        p.serverLevel().addFreshEntity(c);
        Heroes.hired(p.server, p.getUUID(), c, w.knows(), w.temper(), w.city().id(), w.time());
        if (stored) Nests.sendHome(p, c);
        else Notify.event(p, "town", "civ.heroes.hired", w.name());
        return Optional.of(c);
    }
}
