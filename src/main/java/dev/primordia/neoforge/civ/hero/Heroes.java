package dev.primordia.neoforge.civ.hero;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.core.civ.hero.HeroBook;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.civ.hero.HeroHeart;
import dev.primordia.core.civ.hero.HeroRules;
import dev.primordia.core.civ.rival.TradeRank;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.skill.Growth;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.SkillParts;
import dev.primordia.core.skill.TalentRules;
import dev.primordia.core.tribe.KinStory;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Crews;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.PackCommands;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.nest.CreatureStorage;
import dev.primordia.neoforge.nest.Fainting;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.save.SaveBackups;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.skill.SkillsData;
import dev.primordia.neoforge.skill.Talents;
import dev.primordia.neoforge.tribe.KinStories;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * The heroes of a world (docs/heroes.md): who they are, what they learn by doing, and what they give the player they follow. A
 * hero's body is an ordinary creature with the same id, so where it stands, is stored or recovers is nothing this class keeps.
 */
public final class Heroes {
    private Heroes() {}

    // ---- what is saved ----------------------------------------------------------------------------------------------

    public static final class Data extends WorldStore<HeroBook> {
        public static final String NAME = "primordia_heroes";

        private static final Codec<Duty> DUTY = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.byName(Duty.Kind.class).fieldOf("Kind").forGetter(Duty::kind),
                WorldCodecs.field(WorldCodecs.UUID, "Of", Duty.NOBODY).forGetter(Duty::of),
                WorldCodecs.field(Codec.INT, "X", 0).forGetter(Duty::x),
                WorldCodecs.field(Codec.INT, "Z", 0).forGetter(Duty::z)
        ).apply(i, Duty::new));
        private static final Codec<Hero> HERO = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.UUID.fieldOf("Id").forGetter(Hero::id),
                WorldCodecs.UUID.fieldOf("Owner").forGetter(Hero::owner),
                WorldCodecs.byName(Hero.Kind.class).fieldOf("Kind").forGetter(Hero::kind),
                WorldCodecs.field(Codec.STRING, "Name", "").forGetter(Hero::name),
                WorldCodecs.field(SkillsData.SHEET, "Sheet", Sheet.NONE).forGetter(Hero::sheet),
                WorldCodecs.unless(Codec.DOUBLE, "Fought", 0.0).forGetter(Hero::fought),
                WorldCodecs.field(Codec.INT, "Pay", 0).forGetter(Hero::pay),
                WorldCodecs.field(Codec.INT, "Unpaid", 0).forGetter(Hero::unpaid),
                WorldCodecs.unless(DUTY, "Duty", Duty.NONE).forGetter(Hero::duty),
                WorldCodecs.unless(Codec.INT, "SetOut", 0).forGetter(Hero::setOut),
                WorldCodecs.unless(HeroHearts.CODEC, "Heart", HeroHeart.NONE).forGetter(h -> h.heart().equals(HeroHeart.of(HeroHeart.Temper.of(h.id()))) ? HeroHeart.NONE : h.heart()) // nothing to say of one who feels nothing yet
        ).apply(i, Hero::new));
        private static final Codec<HeroBook> BOOK = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.field(WorldCodecs.list(HERO, () -> SaveBackups.unreadable(NAME)), "Heroes", List.of()).forGetter(b -> List.copyOf(b.heroes().values())),
                WorldCodecs.field(WorldCodecs.list(WorldCodecs.UUID), "Begun", List.of()).forGetter(b -> List.copyOf(b.begun())),
                WorldCodecs.field(Codec.unboundedMap(WorldCodecs.UUID_TEXT, Codec.LONG), "Hired", Map.of()).forGetter(HeroBook::hired)
        ).apply(i, (heroes, begun, hired) -> {
            Map<UUID, Hero> m = new java.util.LinkedHashMap<>();
            heroes.forEach(h -> m.put(h.id(), h));
            return new HeroBook(m, java.util.Set.copyOf(begun), hired);
        }));

        public static final Kind<HeroBook, Data> KIND = WorldStore.kind(NAME, SaveFormats.HEROES, BOOK, () -> HeroBook.EMPTY, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(HeroBook b) {
            super(KIND, b);
        }

        static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    public static HeroBook book(MinecraftServer server) {
        return Data.get(server).get();
    }

    public static Optional<Hero> get(MinecraftServer server, UUID id) {
        return book(server).get(id);
    }

    /** The hero this creature is, if it is one. */
    public static Optional<Hero> of(CreatureEntity c) {
        return c.getServer() == null ? Optional.empty() : get(c.getServer(), c.getUUID());
    }

    /** The same for a copy that fights for a hero elsewhere as well ({@link HeroFights}). Whatever becomes of the copy itself is none of the hero's. */
    static Optional<Hero> known(CreatureEntity c) {
        return c.getServer() == null ? Optional.empty() : get(c.getServer(), c.knownAs());
    }

    public static List<Hero> owned(MinecraftServer server, UUID player) {
        return book(server).of(player);
    }

    // ---- while the game runs ----------------------------------------------------------------------------------------

    /** How often a player's heroes are looked after, in ticks. */
    private static final int STEP = 100;

    public static void register() {
        WorldClock.everyPlayer(STEP, Heroes::step);
        NeoForge.EVENT_BUS.addListener(Heroes::strikes);
        NeoForge.EVENT_BUS.addListener(Heroes::landed);
        // One who stopped being a hero while nobody had them loaded is an ordinary companion when they are back.
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity() instanceof CreatureEntity c && c.getAttribute(Attributes.MAX_HEALTH) != null
                    && c.getAttribute(Attributes.MAX_HEALTH).hasModifier(TOUGH) && known(c).isEmpty()) toughen(c, 0);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDeathEvent e) -> {
            if (e.getEntity() instanceof CreatureEntity c && c.level() instanceof ServerLevel level) died(level.getServer(), c.getUUID());
        });
    }

    private static final ServerScoped<Map<UUID, Vec3>> WALKED = ServerScoped.of(HashMap::new); // memory-only: where each was at the last look

    private static void step(ServerPlayer p) {
        begin(p);
        for (Hero h : owned(p.server, p.getUUID())) {
            grow(p.server, settle(p.server, h));
            Captains.look(p.server, h);
            HeroFights.look(p, h);
            Governance.look(p.server, h);
            Helpers.look(p, h);
            Envoys.look(p.server, h);
            CaravanLeaders.look(p.server, h);
            HeroHearts.look(p, h);
            if (!(p.serverLevel().getEntity(h.id()) instanceof CreatureEntity c) || !c.isAlive()) {
                WALKED.get().remove(h.id());
                continue;
            }
            if (!keeps(p, h, c)) continue;
            if (h.pay() != 0) ForHire.settle(p.server, c);
            c.nameIfKept();
            String name = c.givenName();
            if (!name.isEmpty()) Data.get(p.server).update(b -> b.change(h.id(), x -> x.called(name)));
            toughen(c, HeroRules.gives(h, Boon.HEALTH));
            Vec3 was = WALKED.get().put(h.id(), c.position());
            // Only the road counts: not a jump through the air by whistle or portal, and not without its player.
            if (was != null && c.distanceTo(p) <= PartyRules.WITH && was.distanceTo(c.position()) <= STEP) learn(p.server, h.id(), Skill.SCOUTING, HeroRules.walked(was.distanceTo(c.position())));
        }
    }

    /**
     * Whether a hero still is its player's. One that was given away or set free is a hero no more, and one whose player no longer
     * leads the town it lives in goes with the player.
     */
    private static boolean keeps(ServerPlayer p, Hero h, CreatureEntity c) {
        if (c.groupOwner().isEmpty()) {
            if (p.getUUID().equals(c.getOwnerUUID())) return true;
            dismiss(p.server, h.id());
            return false;
        }
        Optional<Tribe> lives = TribeSavedData.get(p.server).withMember(h.id());
        if (lives.isPresent() && !lives.get().chief().equals(p.getUUID())) {
            TribeSavedData.get(p.server).put(lives.get().leave(h.id()));
            Ownership.assign(c, Owner.player(p.getUUID()));
        }
        return true;
    }

    // ---- who is one -------------------------------------------------------------------------------------------------

    /**
     * The first time a player with a town has companions about, those become heroes as far as there is room: those who go with them
     * first, the closest friends before the others. The rest stay what they were.
     */
    private static void begin(ServerPlayer p) {
        MinecraftServer server = p.server;
        if (book(server).begun().contains(p.getUUID()) || RivalCities.townOf(server, p.getUUID()).isEmpty()) return;
        Comparator<CreatureEntity> closest = Comparator.comparingInt((CreatureEntity c) -> c.bond.value()).reversed();
        List<CreatureEntity> who = new ArrayList<>(PackCommands.members(p).stream().sorted(closest).toList());
        Tribes.ledBy(p).ifPresent(t -> t.members().stream().filter(m -> !m.kin()).map(m -> p.serverLevel().getEntity(m.id()))
                .filter(CreatureEntity.class::isInstance).map(CreatureEntity.class::cast).sorted(closest).forEach(who::add));
        who.removeIf(c -> !c.isAlive() || c.isBaby() || of(c).isPresent());
        if (who.isEmpty()) return;
        List<String> names = new ArrayList<>();
        for (CreatureEntity c : who) if (room(server, p.getUUID(), Hero.Kind.COMPANION) > 0) names.add(add(server, p.getUUID(), Hero.Kind.COMPANION, c).name());
        Data.get(server).update(b -> b.began(p.getUUID()));
        if (!names.isEmpty()) Notify.event(p, "town", "civ.heroes.begun", String.join(", ", names));
    }

    static Hero add(MinecraftServer server, UUID owner, Hero.Kind kind, CreatureEntity c) {
        c.nameIfKept();
        Hero h = Hero.named(c.getUUID(), owner, kind, c.getName().getString());
        Data.get(server).update(b -> b.with(h));
        KinStories.tell(server, h.id(), KinStory.Kind.BECAME_HERO, "");
        return grow(server, h);
    }

    /** How many more of a kind may follow a player. Nobody has a name yet that adds to it. */
    public static int room(MinecraftServer server, UUID player, Hero.Kind kind) {
        return HeroRules.room(owned(server, player), kind, 0);
    }

    /** Makes a player's own companion a hero, whether it goes with them or lives in the town they lead. Says why not. */
    public static boolean name(ServerPlayer p, CreatureEntity c) {
        if (RivalCities.townOf(p.server, p.getUUID()).isEmpty()) return no(p, "no_town");
        boolean mine = c.ownCompanion() ? p.getUUID().equals(c.getOwnerUUID())
                : Tribes.ledBy(p).flatMap(t -> t.find(c.getUUID())).filter(m -> !m.kin()).isPresent();
        if (!mine || !c.isAlive() || c.isBaby() || of(c).isPresent()) return no(p, "not_yours");
        if (room(p.server, p.getUUID(), Hero.Kind.COMPANION) == 0) return no(p, "full.companion");
        Notify.bar(p, Notify.Tone.NEWS, "civ.heroes.named", add(p.server, p.getUUID(), Hero.Kind.COMPANION, c).name());
        return true;
    }

    /**
     * Raises one of the kin a player hatched at their Totem to be a hero. It costs nothing, for hatching them did. They stay in the
     * town, as a companion does, and are nobody's citizen from now on. Those who came to the town by themselves are townsfolk for good.
     */
    public static boolean raise(ServerPlayer p, UUID kin) {
        Tribe t = Tribes.ledBy(p).orElse(null);
        if (t == null || TownSavedData.get(p.server).get(t.id()).isEmpty()) return no(p, "no_town");
        TribeMember m = t.find(kin).orElse(null);
        CreatureEntity c = Tribes.level(p.server, t.id()).map(l -> l.getEntity(kin)).filter(CreatureEntity.class::isInstance).map(CreatureEntity.class::cast).orElse(null);
        if (m == null || !m.kin() || m.newcomer() || c == null || !c.isAlive()) return no(p, "not_yours");
        if (c.isBaby()) return no(p, "young");
        if (room(p.server, p.getUUID(), Hero.Kind.KIN) == 0) return no(p, "full.kin");
        TribeSavedData.get(p.server).put(t.withKind(kin, TribeMember.Kind.COMPANION));
        Notify.bar(p, Notify.Tone.NEWS, "civ.heroes.raised", add(p.server, p.getUUID(), Hero.Kind.KIN, c).name());
        return true;
    }

    /** It is a hero no more. Its creature stays whoever's it is. */
    public static void dismiss(MinecraftServer server, UUID id) {
        Data.get(server).update(b -> b.without(id));
        for (ServerLevel l : server.getAllLevels()) if (l.getEntity(id) instanceof CreatureEntity c) toughen(c, 0);
    }

    static void died(MinecraftServer server, UUID id) {
        Hero h = get(server, id).orElse(null);
        if (h == null) return;
        Data.get(server).update(b -> b.without(id));
        ServerPlayer p = server.getPlayerList().getPlayer(h.owner());
        if (p != null) Notify.alert(p, "civ.heroes.died", h.name());
    }

    private static boolean no(ServerPlayer p, String why) {
        Notify.bar(p, Notify.Tone.NOTE, "civ.heroes." + why);
        return false;
    }

    /** Somebody was hired at a city's Playhouse, with what they already know. */
    static void hired(MinecraftServer server, UUID owner, CreatureEntity c, Sheet knows, HeroHeart.Temper temper, UUID city, long time) {
        Hero h = add(server, owner, Hero.Kind.COMPANION, c);
        Data.get(server).update(b -> b.with(h.withPay(HeroRules.PAY, 0).with(knows).with(HeroHeart.of(temper))).hiredAt(city, time));
    }

    /** A lord who was won over goes with a player as a hired companion does, paid by their town ({@code docs/winning-a-lord-over.md}). */
    public static Hero wonOver(MinecraftServer server, UUID owner, CreatureEntity c, Sheet knows, HeroHeart.Temper temper) {
        Hero h = add(server, owner, Hero.Kind.COMPANION, c);
        Data.get(server).update(b -> b.with(h.withPay(HeroRules.PAY, 0).with(knows).with(HeroHeart.of(temper))));
        return h;
    }

    /** What a hero's hire or pay comes to in this world's money: like troops they cost as much more as any army does. */
    public static int cost(int base) {
        return CivTuning.money(base * dev.primordia.core.civ.war.SquadTuning.now().armyCost());
    }

    /** What the town pays its players' hired heroes at the next dawn. */
    public static int payroll(MinecraftServer server, Town t) {
        int n = 0;
        for (Hero h : book(server).heroes().values())
            if (h.pay() != 0 && RivalCities.townOf(server, h.owner()).filter(x -> x.id().equals(t.id())).isPresent()) n += cost(h.pay());
        return n;
    }

    /** The town pays its players' hired heroes each dawn. One who gets nothing for so long leaves for good, which is no death. */
    public static void payDawn(MinecraftServer server, Town t) {
        for (Hero h : List.copyOf(book(server).heroes().values())) {
            if (h.pay() == 0 || RivalCities.townOf(server, h.owner()).filter(x -> x.id().equals(t.id())).isEmpty()) continue;
            boolean paid = Money.charge(server, t.id(), cost(h.pay()), MoneyRules.WAGES);
            int without = paid ? 0 : h.unpaid() + 1;
            ServerPlayer p = server.getPlayerList().getPlayer(h.owner());
            if (without >= HeroRules.PATIENCE) {
                leave(server, h);
                if (p != null) Notify.alert(p, "civ.heroes.left", h.name());
                continue;
            }
            if (without != h.unpaid()) Data.get(server).update(b -> b.change(h.id(), x -> x.withPay(x.pay(), without)));
            if (!paid && p != null) Notify.event(p, "town", "civ.heroes.unpaid", h.name(), HeroRules.PATIENCE - without);
        }
    }

    /** A hired hero goes their own way, from wherever they are. */
    static void leave(MinecraftServer server, Hero h) {
        dismiss(server, h.id());
        Tribes.lost(server, h.id());
        CreatureStorage storage = CreatureStorage.get(server);
        storage.take(h.owner(), h.id());
        storage.recovering(h.owner()).stream().filter(r -> r.id().equals(h.id())).toList().forEach(r -> storage.well(h.owner(), r));
        for (ServerLevel l : server.getAllLevels()) if (l.getEntity(h.id()) instanceof CreatureEntity c) {
            c.dropBags(true);
            c.discard();
        }
    }

    // ---- knocked out ------------------------------------------------------------------------------------------------

    /** Whether a hero nobody got up in time dies of it this time: only where the server, or a Hardcore world, lets heroes die. */
    public static boolean dies(CreatureEntity c) {
        return c.getServer() != null && of(c).isPresent() && dies(c.getServer());
    }

    static boolean dies(MinecraftServer server) {
        return (PrimordiaConfig.get(PrimordiaConfig.HERO_DEATH) || Fainting.permanentDeath(server)) && server.overworld().getRandom().nextDouble() < HeroRules.DIES;
    }

    /** What a player's heroes make of the time one of them takes to recover: 0 changes nothing, 1 halves it. */
    public static double recovers(MinecraftServer server, UUID player) {
        return PartySkills.gift(server.getPlayerList().getPlayer(player), owned(server, player).stream().filter(h -> !Fainting.recovers(server, player, h.id())).toList(), Boon.RECOVER);
    }

    // ---- learning ---------------------------------------------------------------------------------------------------

    /** The way of fighting a hero is best at, or their body is made for. */
    static Skill fights(MinecraftServer server, Hero h) {
        return h.fights(SkillParts.fights(Governance.body(server, h), PartDataLoader.INSTANCE));
    }

    /** What an older world knew of a hero's fighting goes to one of the three skills once their body is about. */
    private static Hero settle(MinecraftServer server, Hero h) {
        if (h.fought() == 0) return h;
        Hero now = Governance.body(server, h).map(g -> h.settled(SkillParts.fights(Optional.of(g), PartDataLoader.INSTANCE))).orElse(h);
        Data.get(server).update(b -> b.with(now));
        return now;
    }

    /** The points their past and their level gave a hero, placed by themselves unless their player does that. */
    private static Hero grow(MinecraftServer server, Hero h) {
        if (!HeroRules.grows(h)) return h;
        Hero now = HeroRules.grown(h, fights(server, h));
        if (now != h) Data.get(server).update(b -> b.with(now));
        return now;
    }

    /** What a player decides about a hero's points: one of a skill's focus or of an attribute, or who places them. */
    static void place(ServerPlayer p, UUID id, UnaryOperator<Growth> change) {
        get(p.server, id).filter(h -> h.owner().equals(p.getUUID())).map(h -> settle(p.server, h)).ifPresent(h -> {
            Data.get(p.server).update(b -> b.with(h.with(h.sheet().with(change.apply(h.sheet().growth())))));
            get(p.server, id).ifPresent(x -> grow(p.server, x));
        });
    }

    /** A hero fought: that teaches the one of the three they fight with. */
    public static void fought(MinecraftServer server, UUID id, int experience) {
        get(server, id).map(h -> settle(server, h)).filter(h -> h.fought() == 0).ifPresent(h -> learn(server, id, fights(server, h), experience));
    }

    /** A hero did something that teaches a skill. Tells its player when that opens a choice. */
    public static void learn(MinecraftServer server, UUID id, Skill skill, int experience) {
        if (experience <= 0) return;
        Hero h = get(server, id).map(x -> grow(server, x)).orElse(null);
        if (h == null) return;
        Hero taught = HeroRules.learnt(h, skill, experience, WorldClock.playedDay(server), dev.primordia.neoforge.skill.Skills.speed());
        if (taught == h) return;
        Data.get(server).update(b -> b.with(taught));
        Hero now = grow(server, taught);
        ServerPlayer p = server.getPlayerList().getPlayer(h.owner());
        if (p != null && TalentRules.opens(skill, h.level(skill), now.level(skill), true))
            Notify.event(p, "town", Talent.techniques(skill) ? "civ.heroes.choice.technique" : "civ.heroes.choice", h.name(), Notify.text("civ.heroes.skill." + skill.id()), now.level(skill));
        if (p != null && now.sheet().growth().byHand() && now.sheet().growth().level() > h.sheet().growth().level())
            Notify.event(p, "town", "civ.heroes.level", h.name(), now.sheet().growth().level());
    }

    /** A hero takes a talent they are offered. */
    public static boolean choose(ServerPlayer p, UUID id, Talent talent) {
        Optional<Hero> now = get(p.server, id).filter(h -> h.owner().equals(p.getUUID())).flatMap(h -> HeroRules.choose(h, fights(p.server, h), talent));
        now.ifPresent(h -> {
            Data.get(p.server).update(b -> b.with(h));
            if (p.serverLevel().getEntity(id) instanceof CreatureEntity c) toughen(c, HeroRules.gives(h, Boon.HEALTH));
        });
        return now.isPresent();
    }

    /** Dawn of a town's day teaches the heroes who live there: to govern, whoever governs a place or leads a crew or the garrison, and to heal, its Healers. */
    public static void townDawn(MinecraftServer server, UUID town) {
        HeroHearts.dawn(server, town);
        Envoys.dawn(server, town);
        for (Hero h : List.copyOf(book(server).heroes().values()))
            if (h.duty().kind() == Duty.Kind.GOVERN && RivalCities.townOf(server, h.owner()).filter(x -> x.id().equals(town)).isPresent()
                    && !dev.primordia.neoforge.voyage.ColonyGovernors.asleep(server, town, h.duty().of())) learn(server, h.id(), Skill.PROVIDING, HeroRules.DAY);
        Tribe t = TribeSavedData.get(server).get(town).orElse(null);
        if (t == null) return;
        Collection<UUID> leads = Crews.leaders(server, t).values();
        for (TribeMember m : t.members()) {
            if (m.kin()) continue;
            if (leads.contains(m.id())) learn(server, m.id(), Skill.PROVIDING, HeroRules.DAY);
            if (m.role().equals(JobCatalogue.HEALER)) learn(server, m.id(), Skill.HEALING, HeroRules.DAY);
        }
    }

    /** Dawn on the road teaches those who go with a party: to lead by how many march, and to heal by how many are hurt. */
    public static void partyDawn(MinecraftServer server, Party party, int hurt) {
        for (Hero h : with(server, party)) {
            learn(server, h.id(), Skill.LEADING, HeroRules.led(party.roster().size()));
            learn(server, h.id(), Skill.HEALING, HeroRules.healed(hurt));
        }
    }

    /** A party won a fight. */
    public static void won(MinecraftServer server, Party party) {
        for (Hero h : with(server, party)) {
            learn(server, h.id(), Skill.LEADING, HeroRules.DAY / 2);
            KinStories.tell(server, h.id(), KinStory.Kind.WON_BATTLE, "");
        }
    }

    /** A player traded for this many credits with those who go with them looking on. */
    public static void traded(ServerPlayer p, long credits) {
        double scale = CivTuning.money(1_000) / 1_000.0;
        if (scale > 0) for (Hero h : with(p)) learn(p.server, h.id(), Skill.TRADING, HeroRules.traded(credits / scale));
    }

    private record Bought(long day, long credits) {}

    private static final ServerScoped<Map<List<UUID>, Bought>> BOUGHT = ServerScoped.of(HashMap::new); // memory-only: a restart forgets a day's shopping

    /** What a talent of a player's, or of a hero's with them, pays on top for goods they sold in a city. {@code gets} and {@code costs} are one deal's. */
    public static int sold(ServerPlayer p, UUID city, long gets, long costs) {
        List<UUID> key = List.of(p.getUUID(), city);
        long day = WorldClock.day(p.server);
        Bought was = BOUGHT.get().get(key);
        long spent = (was == null || was.day() != day ? 0 : was.credits()) + costs;
        BOUGHT.get().put(key, new Bought(day, Math.max(0, spent - gets)));
        return HeroRules.bonus(gets, spent, TradeRank.better(PartySkills.gift(p, Boon.SELL)));
    }

    /** A player speaks to a hero of theirs who leads a party: what they could do now. */
    public static void talk(ServerPlayer p, UUID hero) {
        Duties.show(p, hero);
    }

    // ---- away on duty -----------------------------------------------------------------------------------------------

    /** A hero sets out at the head of so many. */
    public static void setOut(MinecraftServer server, UUID id, int troops) {
        Data.get(server).update(b -> b.change(id, h -> h.withSetOut(troops)));
    }

    static void duty(MinecraftServer server, UUID id, Duty d) {
        Data.get(server).update(b -> b.change(id, h -> h.on(d)));
    }

    /** Who governs a place, the town itself or a city it holds: their id, name, look and what they are. */
    public record Governor(UUID id, String name, Optional<dev.primordia.core.genome.Genome> body, String role) {}

    /** The hero who governs a place of a town's: the town by its own id, a city it holds by the city's. */
    public static Optional<Governor> governorOf(MinecraftServer server, Town town, UUID place) {
        return Governance.of(server, town, place).map(h -> new Governor(h.id(), h.name(), Governance.body(server, h), h.kind() == Hero.Kind.KIN ? "kin" : "companion"));
    }

    /** What whoever governs a place gives it. A town that was given to nobody is its leader's own to govern, but a held city needs somebody there. */
    private static double governs(MinecraftServer server, Town town, UUID place, Boon b) {
        return Governance.of(server, town, place).map(h -> h.helps() ? HeroRules.gives(h, b) : 0.0).orElseGet(() -> {
            if (!place.equals(town.id())) return 0.0;
            Sheet s = dev.primordia.neoforge.skill.Skills.of(server, town.leader());
            return Math.min(b.most, HeroRules.points(s::level, b) + TalentRules.gives(s.talents(), b));
        });
    }

    /** A hero who is away at a city for their town: which bar what they do there is for, and for how many more dawns; Force is guarding it. */
    public record Errand(UUID hero, String name, dev.primordia.core.civ.rival.Bar bar, int days) {}

    /** The hero a town has at work at a city now, the first of them if there are several. */
    public static Optional<Errand> errand(MinecraftServer server, Town town, UUID city) {
        return Envoys.at(server, town.id(), city).findFirst().map(h -> new Errand(h.id(), h.name(), h.duty().errand().orElseThrow().bar, h.duty().x()));
    }

    /** Whether a town could send one more hero to a city now. */
    public static boolean canSend(MinecraftServer server, Town town, UUID city) {
        return RivalCityData.get(server).get(city).filter(c -> Envoys.open(server, town, c)).isPresent();
    }

    /** How many soldiers the heroes who guard a city for the town that holds it count for. */
    public static int guarding(MinecraftServer server, UUID town, UUID city) { return Envoys.guarding(server, town, city); }

    /** Whether a hero of a town's performs at a city. */
    public static boolean performs(MinecraftServer server, UUID town, UUID city) {
        return Envoys.at(server, town, city).anyMatch(h -> h.duty().kind() == Duty.Kind.PERFORM);
    }

    /** A colony is gone: whoever governed it is free. */
    public static void colonyGone(MinecraftServer server, UUID place, String dim, double x, double z) {
        Governance.gone(server, place, dim, x, z);
    }

    /** The loyalty a day a place gains by whoever governs it. */
    public static int loyalty(MinecraftServer server, Town town, UUID place) {
        return (int) governs(server, town, place, Boon.LOYALTY);
    }

    /** The share of its income a place earns on top by whoever governs it. */
    public static double income(MinecraftServer server, Town town, UUID place) {
        return governs(server, town, place, Boon.INCOME);
    }

    // ---- what they give ---------------------------------------------------------------------------------------------

    /** A player's heroes who are with them now, on their feet and willing to help. */
    public static List<Hero> with(ServerPlayer p) {
        if (p.level() instanceof dev.primordia.neoforge.civ.field.FieldLevel) return HeroFights.along(p).stream().filter(Hero::helps).toList();
        return owned(p.server, p.getUUID()).stream().filter(h -> h.helps() && p.serverLevel().getEntity(h.id()) instanceof CreatureEntity c && near(p, c)).toList();
    }

    /** The body a hero has now, or had when they were put away. */
    public static Optional<dev.primordia.core.genome.Genome> body(MinecraftServer server, Hero h) { return Governance.body(server, h); }

    static boolean near(ServerPlayer p, CreatureEntity c) {
        return c.isAlive() && !c.isDowned() && c.level() == p.level() && c.distanceTo(p) <= PartyRules.WITH;
    }

    /** The heroes who go with a party: the one who leads it, or those of the player who does, while the two are together. */
    public static List<Hero> with(MinecraftServer server, Party party) {
        if (party.leader().kind() == Party.Leader.Kind.COMPANION) return Captains.of(server, party).map(List::of).orElse(List.of());
        ServerPlayer p = server.getPlayerList().getPlayer(party.leader().id());
        if (p != null && p.level() instanceof dev.primordia.neoforge.civ.field.FieldLevel) return with(p); // in its battle
        return p == null || !party.dim().equals(p.level().dimension().location().toString()) || !PartyRules.with(party, p.getX(), p.getZ()) ? List.of() : with(p);
    }

    /** What a hero's own talents and points do for the body they stand in now; nothing for anybody else. */
    public static double own(CreatureEntity c, Boon b) {
        return known(c).map(h -> HeroRules.gives(h, b)).orElse(0.0);
    }

    /** Whether this is a hero who has learnt a technique, and has the part for it if it is one for their own body; never anybody else. */
    public static boolean knows(CreatureEntity c, Talent t) {
        return known(c).filter(h -> h.sheet().talents().contains(t)).isPresent() && (t.kind == Talent.Kind.TAUGHT || SkillParts.has(t.skill, c.fight()));
    }

    /** The player whose hero this is, if both are here. */
    @Nullable
    public static ServerPlayer player(CreatureEntity c) {
        return known(c).map(h -> c.getServer().getPlayerList().getPlayer(h.owner())).filter(p -> p.level() == c.level() && c.distanceTo(p) <= PartyRules.WITH).orElse(null);
    }

    private static final ResourceLocation TOUGH = ResourceLocation.fromNamespaceAndPath("primordia", "hero");

    /** Gives a hero's body the health its talents add, keeping the share of it that it had. */
    private static void toughen(CreatureEntity c, double more) {
        var health = c.getAttribute(Attributes.MAX_HEALTH);
        if (health == null) return;
        var old = health.getModifier(TOUGH);
        if ((old == null ? 0 : old.amount()) == more) return;
        float share = c.getHealth() / Math.max(1, c.getMaxHealth());
        health.removeModifier(TOUGH);
        if (more > 0) health.addPermanentModifier(new AttributeModifier(TOUGH, more, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        if (!c.isDowned()) c.setHealth(Math.max(1, share * c.getMaxHealth()));
    }

    /** Another player's side, which a hero's skill is held back against in peace. */
    private static boolean players(LivingEntity e) {
        return e instanceof Player || e instanceof TamableAnimal t && t.isTame();
    }

    private static void strikes(LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide || !(e.getSource().getEntity() instanceof CreatureEntity c) || c == e.getEntity()) return;
        known(c).ifPresent(h -> e.setAmount((float) (e.getAmount() * (1 + HeroRules.damage(HeroRules.gives(h, Boon.DAMAGE) + Talents.edge(c, e.getEntity()), players(e.getEntity()) && !PrimordiaConfig.townWar())))));
    }

    /** A blow teaches to fight if it was struck at something that fights: nobody learns from cattle. */
    private static void landed(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        if (!(hit.level() instanceof ServerLevel level) || !(e.getSource().getEntity() instanceof CreatureEntity c) || c == hit) return;
        if (hit instanceof Enemy || hit instanceof Player || hit instanceof Mob m && m.getTarget() != null || c.standsFor().isPresent())
            fought(level.getServer(), c.knownAs(), HeroRules.blow(Math.min(e.getNewDamage(), hit.getMaxHealth())));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    public static void forTestsStep(ServerPlayer p) {
        step(p);
    }

    public static void forTestsPut(MinecraftServer server, Hero h) {
        Data.get(server).update(b -> b.with(h));
    }

    /** The book read again as it would be after a restart. */
    public static HeroBook forTestsAgain(MinecraftServer server) {
        var saved = Data.get(server).save(new net.minecraft.nbt.CompoundTag(), server.registryAccess());
        return Data.FACTORY.deserializer().apply(saved, server.registryAccess()).get();
    }
}
