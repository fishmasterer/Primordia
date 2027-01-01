package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.core.lineage.LineageRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A siege on a rival city no other town holds ({@link AssaultRules}): the town sounds the assault at its War Banner, by day or night, and
 * gates have health that charges, stones and blows take. The fight itself is an {@link Assault}. {@link Sieges} runs it, and keeps the old night
 * for a war between towns.
 */
public final class Storm {
    private Storm() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(Storm::blowOnGate);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Storm::blowOnDefender);
    }

    /** Whether a siege follows these rules. */
    static boolean on(MinecraftServer server, Sieges.Siege s) {
        return AssaultRules.applies(s.war, RivalCities.heldByAnother(server, s.city, s.town));
    }

    // ---- the signal ------------------------------------------------------------------------------------------------

    /** Why the town can't attack yet, if it can't. */
    static Optional<MutableComponent> refusal(ServerLevel level, Sieges.Siege s) {
        if (s.fighting()) return Optional.of(Notify.text("civ.storm.under_way"));
        int wait = Math.max(s.gathers, AssaultRules.wait(SiegeCamp.ready(level, s), SiegeCamp.bodies(level, s).ready(), s.camp));
        return wait <= 0 ? Optional.empty() : Optional.of(Notify.text("civ.storm.not_ready", (wait + SiegeRules.SECOND - 1) / SiegeRules.SECOND));
    }

    /** Why this player can't have the city stormed from the banner now, if they can't. */
    static Optional<MutableComponent> may(ServerPlayer p, BlockPos banner) {
        Sieges.Siege s = SiegeCamp.at(p, banner).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        RivalCity c = s == null ? null : RivalCityData.get(p.server).get(s.city).orElse(null);
        if (s == null || t == null || c == null || !t.id().equals(s.town)) return Optional.of(Notify.text("civ.siege_camp.not_yours"));
        if (!on(p.server, s)) return Optional.of(Notify.text("civ.storm.at_dusk"));
        if (!Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER)) return Optional.of(Notify.text("civ.storm.rank", t.name()));
        return refusal(p.serverLevel(), s);
    }

    /** The leader or a steward sounds the assault at the banner. Returns why not, if not. */
    static Optional<MutableComponent> sound(ServerPlayer p, BlockPos banner) {
        Optional<MutableComponent> no = may(p, banner);
        if (no.isPresent()) return no;
        Sieges.Siege s = SiegeCamp.at(p, banner).orElseThrow();
        s.led = p.getUUID();
        RivalCity c = RivalCityData.get(p.server).get(s.city).orElseThrow();
        Sieges.open(p.server, p.serverLevel(), s, c, TownSavedData.get(p.server).get(s.town).orElseThrow());
        if (Armies.of(p).map(a -> Armies.number(p.server, a)).orElse(0) > 0) { // alone there is nobody to form up
            Sieges.Night n = Sieges.night(s, c);
            n.fight = new Assault();
            n.fight.form();
            Notify.alert(p, "civ.storm.forming", Assault.FORMS / SiegeRules.SECOND);
        }
        return Optional.empty();
    }

    /** Whether both sides at a city still take their places, before the horn. */
    static boolean forming(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n != null && n.fight != null && n.fight.forming();
    }

    /** A leader tells the troops of their party what to do, with the keys of a battlefield. */
    public static void order(ServerPlayer p, dev.primordia.neoforge.network.FieldOrderPayload o) {
        for (Sieges.Siege s : Sieges.Data.get(p.server).all()) {
            Sieges.Night n = Sieges.nights().get(s.city);
            RivalCity c = n == null || n.fight == null || !s.fighting() || !s.dim.equals(p.level().dimension().location().toString()) ? null : RivalCityData.get(p.server).get(s.city).orElse(null);
            if (c == null || !n.stormers.leads(p)) continue;
            Sieges.Geo g = Sieges.Geo.of(p.server, c);
            if (o.say() == dev.primordia.core.field.FieldCommand.Say.HORN) {
                if (p.getUUID().equals(s.led)) n.fight.sound(p.serverLevel(), g, List.of(p));
            } else if (!n.fight.inHall()) n.stormers.order(p, o, s, g, n);
            return;
        }
    }

    /** How long after asking for it once the leader may ask again to have the assault called off, in ticks. */
    private static final int SURE = 10 * SiegeRules.SECOND;
    private static final dev.primordia.neoforge.util.ServerScoped<java.util.Map<UUID, Long>> ASKED = dev.primordia.neoforge.util.ServerScoped.of(java.util.HashMap::new); // memory-only: asked again after a restart

    /** Whoever may sound the assault calls it off at the banner, by using it twice. Returns whether using the banner had to do with that. */
    static boolean retreat(ServerPlayer p, BlockPos banner) {
        Sieges.Siege s = SiegeCamp.at(p, banner).orElse(null);
        Town t = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        Sieges.Night n = s == null ? null : Sieges.nights().get(s.city);
        if (n == null || n.fight == null || !s.fighting() || t == null || !t.id().equals(s.town) || !Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER)) return false;
        long now = WorldClock.now(p.server);
        Long asked = ASKED.get().remove(p.getUUID());
        if (asked == null || now - asked > SURE) {
            ASKED.get().put(p.getUUID(), now);
            Notify.bar(p, Notify.text("civ.storm.retreat_sure").withStyle(ChatFormatting.YELLOW));
            return true;
        }
        n.fight.retreat();
        dev.primordia.neoforge.civ.rival.TownNames.did(p.server, t.id(), dev.primordia.core.civ.rival.TownName.Deed.CALLED_OFF);
        Sieges.tell(p.server, t, Notify.text("civ.storm.retreat", p.getName(), RivalCityData.get(p.server).get(s.city).map(RivalCity::name).orElse("?")).withStyle(ChatFormatting.YELLOW));
        return true;
    }

    // ---- the gates -------------------------------------------------------------------------------------------------

    /** One second of besiegers at a gate that is shut: those who ram charge it, and a few others with nobody to fight strike beside them ({@link Charges}). A charmed giant beats at it too. */
    static void work(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, SiegeRules.Gate gate, boolean inner,
                     List<LivingEntity> attackers, long now) {
        int i = gate.ordinal();
        if (!inner) {
            int was = n.ramFor[i];
            n.ramFor[i] = now < n.ramUntil[i] ? was + Sieges.SECOND : 0;
            for (int k = AssaultRules.ramBlows(was, n.ramFor[i]); k > 0; k--) strike(level, s, c, t, g, n, gate, false, SiegeTuning.now().ramBlow() * (1 + n.ramHarder[i]));
        }
        Vec3 out = inner ? g.innerFace(gate, 2) : g.face(gate, 2);
        for (double blow : n.charges[i + (inner ? 4 : 0)].second(level, attackers, out, new Vec3(gate.dx, 0, gate.dz), SiegeTuning.now().ramAbreast(), SiegeTuning.now().footAbreast())) strike(level, s, c, t, g, n, gate, inner, blow);
    }

    /** A blow lands on a shut gate: it is heard and seen, the bars crack as they weaken, and the last one opens it. */
    static void strike(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, SiegeRules.Gate gate, boolean inner, double blow) {
        int i = gate.ordinal();
        if (blow <= 0 || (inner ? n.innerOpen[i] : s.open[i])) return;
        if (n.fight != null) n.fight.stirs();
        boolean stone = inner || g.wall() == RivalCityLayout.Wall.STONE;
        double lost = AssaultRules.struckGate(inner ? n.inner[i] : s.gates[i], stone, blow);
        if (inner) n.inner[i] = lost; else s.gates[i] = lost;
        Sieges.Data.get(level.getServer()).setDirty();
        BlockPos at = BlockPos.containing(inner ? g.innerFace(gate, 0) : g.face(gate, 0));
        level.playSound(null, at, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.BLOCKS, 0.5f + (float) Math.min(1, blow / 20), 0.9f - 0.3f * (float) lost);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Sieges.CITY_GATE.get().defaultBlockState()), at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5,
                6 + (int) (40 * lost), gate.dx == 0 ? 1.6 : 0.3, 1.2, gate.dz == 0 ? 1.6 : 0.3, 0.05);
        if (lost >= 1) {
            if (inner) Sieges.openInner(level, s, c, t, g, n, gate); else Sieges.openGate(level, s, c, t, g, gate);
            return;
        }
        cracks(level, c, g, gate, inner, lost);
    }

    /** Cracks over a gate's bars, further on the weaker it is. Nothing is broken; they fade by themselves on each screen. */
    private static void cracks(ServerLevel level, RivalCity c, Sieges.Geo g, SiegeRules.Gate gate, boolean inner, double lost) {
        int[] mid = inner ? g.line().innerFace(gate, 0) : g.line().face(gate, 0);
        int stage = Math.min(9, (int) (lost * 10)), id = -7000 - Math.floorMod(c.id().hashCode(), 100_000) * 1000 - gate.ordinal() * 200 - (inner ? 100 : 0);
        for (int w = -dev.primordia.core.civ.CityGrid.AVENUE; w <= dev.primordia.core.civ.CityGrid.AVENUE; w++) for (int dy = -7; dy <= 8; dy++) {
            BlockPos b = new BlockPos(c.x() + mid[0] + (gate.dx == 0 ? w : 0), c.y() + dy, c.z() + mid[1] + (gate.dz == 0 ? w : 0));
            if (level.isLoaded(b) && level.getBlockState(b).is(Sieges.CITY_GATE.get())) level.destroyBlockProgress(id--, b, stage);
        }
    }

    /** A besieger hits a city's gate: a quarter of the blow counts, and all of a charge. */
    private static void blowOnGate(PlayerInteractEvent.LeftClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        if (!p.level().getBlockState(e.getPos()).is(Sieges.CITY_GATE.get())) return;
        if (blow(p, e.getPos())) p.resetAttackStrengthTicker();
    }

    /** A player's blow at a gate block. Returns whether it landed on a gate their town storms. */
    static boolean blow(ServerPlayer p, BlockPos at) {
        MinecraftServer server = p.server;
        for (Sieges.Siege s : Sieges.Data.get(server).all()) {
            Sieges.Night n = Sieges.nights().get(s.city);
            if (n == null || !s.fighting() || !n.attackers.contains(p.getUUID()) || !on(server, s) || !s.dim.equals(p.level().dimension().location().toString())) continue;
            RivalCity c = RivalCityData.get(server).get(s.city).orElse(null);
            Town t = TownSavedData.get(server).get(s.town).orElse(null);
            if (c == null || t == null) continue;
            Sieges.Geo g = Sieges.Geo.of(server, c);
            Vec3 hit = Vec3.atBottomCenterOf(at);
            float scale = p.getAttackStrengthScale(0.5f);
            double blow = AssaultRules.onGate(p.getAttributeValue(Attributes.ATTACK_DAMAGE) * (0.2 + scale * scale * 0.8));
            if (n.fight != null && n.fight.doors != null && n.fight.doors.struck() && !n.fight.doors.down() && n.fight.doors.near(hit, HallDoors.BLOW)) {
                double charge = n.charges[0].player(p);
                if (n.fight.doors.blow(p.serverLevel(), charge > 0 ? charge : blow)) {
                    n.fight.stirs();
                    if (charge > 0) Notify.bar(p, Notify.Tone.NEWS, "civ.storm.rammed", dev.primordia.core.civ.war.MachineRules.doorsLeft(n.fight.doors.lost()), Math.round(dev.primordia.core.civ.war.MachineTuning.now().hallDoors()));
                    return true;
                }
            }
            for (SiegeRules.Gate gate : g.gates()) for (boolean inner : new boolean[]{false, true}) {
                if (inner && !g.innerWall(c) || Sieges.flat(hit, inner ? g.innerFace(gate, 0) : g.face(gate, 0)) > dev.primordia.core.civ.CityGrid.AVENUE + 0.5) continue;
                double charge = (inner ? n.innerOpen : s.open)[gate.ordinal()] ? 0 : n.charges[0].player(p);
                strike(p.serverLevel(), s, c, t, g, n, gate, inner, charge > 0 ? charge : blow);
                boolean stone = inner || g.wall() == RivalCityLayout.Wall.STONE;
                if (charge > 0) Notify.bar(p, Notify.Tone.NEWS, "civ.storm.rammed", AssaultRules.gateLeft((inner ? n.inner : s.gates)[gate.ordinal()], stone), Math.round(AssaultRules.gateHealth(stone)));
                return true;
            }
        }
        return false;
    }

    /** The shut gate a stone comes down at, or an engine still standing there takes it instead. */
    static void stone(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, BlockPos at) {
        if (!s.fighting() || !g.walled()) return;
        if (n.fight != null && n.fight.doors != null && n.fight.doors.stone(level, at)) n.fight.stirs();
        for (SiegeRules.Gate gate : g.gates())
            if (Sieges.flat(Vec3.atBottomCenterOf(at), g.face(gate, 0)) <= STONE_ON_GATE) strike(level, s, c, t, g, n, gate, false, SiegeTuning.now().catapultBlow());
    }

    static final double STONE_ON_GATE = 2.5;

    /** Where a catapult at an offset from the centre throws to hit the nearest gate still shut in its range, or the Hall's doors once the walls are won. */
    static Optional<int[]> gateAim(Sieges.Siege s, Sieges.Geo g, double dx, double dz, double range) {
        if (!s.fighting() || !g.walled()) return Optional.empty();
        Sieges.Night n = Sieges.nights().get(s.city);
        if (n != null && n.fight != null && n.fight.doors != null && n.fight.doors.struck() && !n.fight.doors.down()) {
            Vec3 at = n.fight.doors.step;
            int[] o = {(int) Math.floor(at.x) - g.x(), (int) Math.floor(at.z) - g.z()};
            return Math.hypot(o[0] - dx, o[1] - dz) <= range ? Optional.of(o) : Optional.empty();
        }
        return g.gates().stream().filter(x -> !s.open(x)).map(x -> g.line().face(x, 1))
                .filter(o -> Math.hypot(o[0] - dx, o[1] - dz) <= range).min(java.util.Comparator.comparingDouble(o -> Math.hypot(o[0] - dx, o[1] - dz)));
    }

    // ---- the fight -------------------------------------------------------------------------------------------------

    /** A large body's blows count for more on the governor, and an Aggressive tribe's town's on every defender (its Tribe mark). */
    private static void blowOnDefender(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof CreatureEntity v) || !(e.getSource().getEntity() instanceof LivingEntity by) || v.getServer() == null) return;
        Optional<UUID> city = RivalCityWorld.cityOf(v);
        Sieges.Night n = city.map(Sieges.nights()::get).orElse(null);
        // A big city's defenders aren't picked off from across the water: only blows from the locked ground count.
        if (n != null && CityGuards.onDuty(v) && RivalCityData.get(v.getServer()).get(city.get())
                .filter(c -> c.ground().planned() && c.beyond(by.getX(), by.getZ()) > dev.primordia.core.civ.war.SiegeLock.MARGIN + Sieges.BY_GATE).isPresent()) {
            e.setCanceled(true);
            return;
        }
        if (n == null || n.fight == null || !CityGuards.onDuty(v)) return;
        Sieges.Siege s = Sieges.on(v.getServer(), city.get()).orElse(null);
        if (s == null || !Sieges.attacker(s, by)) return;
        double blow = e.getAmount();
        if (v.getUUID().equals(n.chief)) blow = AssaultRules.onCaptain(blow, dev.primordia.neoforge.form.Movement.drawnHeight(by));
        if (TownSavedData.get(v.getServer()).get(s.town).filter(t -> LineageRules.townMark(t.style()) == LineageRules.Mark.AGGRESSIVE).isPresent()) blow *= LineageRules.TOWN_MARK;
        e.setAmount((float) blow);
    }

    // ---- telling ---------------------------------------------------------------------------------------------------

    /** What the bar over the fight says, and how full it is: the weakest gate until one is open, and who still fights on each side. */
    record Bar(String text, double share) {}

    static Bar bar(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        if (s.phase == SiegeRules.Phase.DECLARED) return new Bar("in camp (sound the assault at the War Banner)", 1);
        Assault a = n.fight;
        if (a == null) return new Bar("the assault begins", 1);
        if (a.retreats()) return new Bar("your troops pull back", 1);
        String stand = a.theirs + " of theirs and " + a.ours + " of yours still fight";
        if (a.inHall()) return new Bar(a.theirs == 0 ? "to the hall" : "in the hall: " + stand, a.theirs == 0 ? 1 : a.theirs / (double) dev.primordia.core.civ.war.AssaultEnd.HALL_DEFEND);
        if (a.doors != null && a.doors.struck()) return new Bar("break the Hall's doors: " + dev.primordia.core.civ.war.MachineRules.doorsLeft(a.doors.lost()) + " of " + Math.round(dev.primordia.core.civ.war.MachineTuning.now().hallDoors()), 1 - a.doors.lost());
        if (a.doors != null && a.doors.early()) return new Bar("the Hall: its defenders still hold. " + stand, 1 - s.meter);
        if (a.theirs == 0) return new Bar(g.walled() && !s.wayIn() ? "to the walls" : "into the city", 1);
        if (g.walled() && !s.wayIn()) return gate("gate", s.gates, g.wall() == RivalCityLayout.Wall.STONE, ", " + stand);
        return new Bar(stand, 1 - s.meter);
    }

    private static Bar gate(String what, double[] lost, boolean stone, String time) {
        double most = 0;
        for (double x : lost) most = Math.max(most, x);
        return new Bar(what + " " + AssaultRules.gateLeft(most, stone) + " of " + Math.round(AssaultRules.gateHealth(stone)) + time, 1 - most);
    }

    // ---- for tests -------------------------------------------------------------------------------------------------

    public static boolean forTestsOn(MinecraftServer server, UUID city) {
        return Sieges.on(server, city).filter(s -> on(server, s)).isPresent();
    }

    /** Sounds the assault as this player. Returns whether it was sounded. */
    public static boolean forTestsSound(ServerPlayer p, BlockPos banner) {
        return sound(p, banner).isEmpty();
    }

    /** Sounds the assault without anybody asking: the city's siege opens now. */
    public static void forTestsAssault(MinecraftServer server, UUID city) {
        Sieges.Siege s = Sieges.on(server, city).orElseThrow();
        if (!s.fighting()) Sieges.open(server, (ServerLevel) level(server, s), s, RivalCityData.get(server).get(city).orElseThrow(), TownSavedData.get(server).get(s.town).orElseThrow());
    }

    /** Has both sides form up first, as when a player sounds the assault. */
    public static void forTestsForm(ServerPlayer p, UUID city) {
        Sieges.Siege s = Sieges.on(p.server, city).orElseThrow();
        forTestsAssault(p.server, city);
        s.led = p.getUUID();
        Sieges.Night n = Sieges.night(s, RivalCityData.get(p.server).get(city).orElseThrow());
        n.fight = new Assault();
        n.fight.form();
    }

    public static boolean forTestsForming(UUID city) {
        return forming(city);
    }

    /** As if the camp had stood this long. */
    public static void forTestsCamped(MinecraftServer server, UUID city, int ticks) {
        Sieges.on(server, city).ifPresent(s -> {
            s.camp = ticks;
            s.gathers = 0;
        });
    }

    public static boolean forTestsBlow(ServerPlayer p, BlockPos at) {
        return blow(p, at);
    }

    /** How many of the garrison still wait to step in. */
    public static int forTestsReserve(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null ? 0 : n.reserves.left();
    }

    /** How many defenders have got to the hall, and how many of the besiegers' troops have run. */
    public static int[] forTestsRan(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null || n.fight == null ? new int[2] : new int[]{n.fight.ran(), n.stormers.ran()};
    }

    /** Whether an assault on this city has won the walls and the Hall's doors still stand. */
    public static boolean atHallDoors(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n != null && n.fight != null && n.fight.doors != null && n.fight.doors.struck() && !n.fight.doors.down();
    }

    /** The city this town is at the Hall's doors of. */
    public static java.util.Optional<RivalCity> doorsOf(MinecraftServer server, UUID town) {
        return Sieges.Data.get(server).all().stream().filter(s -> s.town.equals(town) && atHallDoors(s.city)).findFirst()
                .flatMap(s -> dev.primordia.neoforge.civ.rival.RivalCityData.get(server).get(s.city));
    }

    /** Whether the walls are won and only the Hall's doors are left, and how much of them. */
    public static java.util.OptionalInt forTestsDoors(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null || n.fight == null || n.fight.doors == null || !n.fight.doors.struck() ? java.util.OptionalInt.empty() : java.util.OptionalInt.of(dev.primordia.core.civ.war.MachineRules.doorsLeft(n.fight.doors.lost()));
    }

    /** Where they are struck at, and with {@code broken} they are down at once. */
    public static Vec3 forTestsDoorstep(ServerLevel level, UUID city, boolean broken) {
        Sieges.Night n = Sieges.nights().get(city);
        RivalCity c = RivalCityData.get(level.getServer()).get(city).orElseThrow();
        if (n.fight == null) n.fight = new Assault();
        if (n.fight.doors == null) n.fight.doors = new HallDoors(level, c, Sieges.Geo.of(level.getServer(), c));
        if (broken) n.fight.doors.forTestsBreak();
        return n.fight.doors.step;
    }

    /** Whether the walls are won and the hall is fought for, or will be in a moment. */
    public static boolean forTestsHall(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n != null && n.fight != null && n.fight.inHall();
    }

    /** The assault is called off at once. */
    public static void forTestsOver(MinecraftServer server, UUID city) {
        Sieges.Siege s = Sieges.on(server, city).orElseThrow();
        Assault.over(server, (ServerLevel) level(server, s), s, RivalCityData.get(server).get(city).orElseThrow(), TownSavedData.get(server).get(s.town).orElseThrow(), dev.primordia.core.civ.war.AssaultEnd.End.CALLED_OFF);
    }

    /** So many of the city's soldiers lose heart now. */
    public static void forTestsBreak(ServerLevel level, UUID city, int many) {
        Sieges.nights().get(city).fight.forTestsBreak(level, Sieges.nights().get(city), Sieges.Geo.of(level.getServer(), RivalCityData.get(level.getServer()).get(city).orElseThrow()), many);
    }

    /** Takes all their heart from a city's defenders. */
    public static void forTestsShake(UUID city) {
        Sieges.nights().get(city).fight.forTestsShake();
    }

    /** How many of them are running now. */
    public static int forTestsRunning(UUID city) {
        return Sieges.nights().get(city).fight.forTestsRunning();
    }

    public static boolean forTestsSecondBell(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n != null && n.secondBell;
    }

    /** How long the camp still has to gather. */
    public static int forTestsGathers(MinecraftServer server, UUID city) {
        return Sieges.on(server, city).orElseThrow().gathers;
    }

    public static boolean forTestsRetreat(ServerPlayer p, BlockPos banner) {
        return retreat(p, banner);
    }

    private static Level level(MinecraftServer server, Sieges.Siege s) {
        return server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(s.dim)));
    }
}
