package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CityBuilder;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalTrait;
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
import dev.primordia.neoforge.sound.PrimordiaSounds;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A siege on a rival city no other town holds ({@link AssaultRules}): the town sounds the assault at its War Banner, by
 * day or night; gates have health that rams, stones and blows take; and three waves of the city's own defenders hold
 * the square before the chief does. {@link Sieges} runs it, and keeps the old night for a war between towns.
 */
public final class Storm {
    private Storm() {}

    /** One of the three waves in the square (memory-only: after a restart it begins again as far as the meter had got). */
    static final class Wave {
        final int number;
        /** How much of the wave was done when it began. */
        final double done;
        final List<UUID> members = new ArrayList<>();
        UUID captain;
        boolean captainDown;
        /** Ticks no besieger has been in the square, and ticks none of the wave on their feet have been. */
        int away, astray;
        /** How many it began with in the world, how many still wait to join it, and how many who fell were carried off. */
        int began, waits, gone;

        Wave(int number, double done) {
            this.number = number;
            this.done = done;
        }
    }

    /** Ticks a wave may be out of a square that has besiegers in it before it is brought back. */
    private static final int ASTRAY = 10 * SiegeRules.SECOND;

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
        int wait = AssaultRules.wait(SiegeCamp.ready(level, s), s.camp);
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
        Sieges.open(p.server, p.serverLevel(), s, RivalCityData.get(p.server).get(s.city).orElseThrow(), TownSavedData.get(p.server).get(s.town).orElseThrow());
        return Optional.empty();
    }

    // ---- the gates -------------------------------------------------------------------------------------------------

    /** One second of besiegers at a gate that is shut: the ram's blows, and those of companions with nobody to fight. */
    static void work(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, SiegeRules.Gate gate, boolean inner,
                     List<LivingEntity> attackers, long now) {
        int i = gate.ordinal();
        if (!inner) {
            int was = n.ramFor[i];
            n.ramFor[i] = now < n.ramUntil[i] ? was + Sieges.SECOND : 0;
            for (int k = AssaultRules.ramBlows(was, n.ramFor[i]); k > 0; k--) strike(level, s, c, t, g, n, gate, false, SiegeTuning.now().ramBlow());
        }
        Vec3 out = inner ? g.innerFace(gate, 2) : g.face(gate, 2);
        for (LivingEntity a : attackers) {
            if (a instanceof Player || Math.abs(a.getY() - out.y) > 6 || Sieges.flat(a.position(), out) > SiegeRules.AT_GATE) continue;
            if (a instanceof TamableAnimal m && m.getTarget() != null && m.getTarget().isAlive() || a.getVehicle() != null) continue;
            if (!a.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) continue;
            a.swing(InteractionHand.MAIN_HAND);
            strike(level, s, c, t, g, n, gate, inner, AssaultRules.onGate(a.getAttributeValue(Attributes.ATTACK_DAMAGE)));
        }
    }

    /** A blow lands on a shut gate: it is heard and seen, the bars crack as they weaken, and the last one opens it. */
    static void strike(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, SiegeRules.Gate gate, boolean inner, double blow) {
        int i = gate.ordinal();
        if (blow <= 0 || (inner ? n.innerOpen[i] : s.open[i])) return;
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

    /** A besieger hits a city's gate: a quarter of the blow counts. */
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
            for (SiegeRules.Gate gate : g.gates()) for (boolean inner : new boolean[]{false, true}) {
                if (inner && !g.innerWall(c) || Sieges.flat(hit, inner ? g.innerFace(gate, 0) : g.face(gate, 0)) > dev.primordia.core.civ.CityGrid.AVENUE + 0.5) continue;
                float strength = p.getAttackStrengthScale(0.5f);
                strike(p.serverLevel(), s, c, t, g, n, gate, inner, AssaultRules.onGate(p.getAttributeValue(Attributes.ATTACK_DAMAGE) * (0.2 + strength * strength * 0.8)));
                return true;
            }
        }
        return false;
    }

    /** The shut gate a stone comes down at, or an engine still standing there takes it instead. */
    static void stone(ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, BlockPos at) {
        if (!s.fighting() || !g.walled()) return;
        for (SiegeRules.Gate gate : g.gates())
            if (Sieges.flat(Vec3.atBottomCenterOf(at), g.face(gate, 0)) <= STONE_ON_GATE) strike(level, s, c, t, g, n, gate, false, SiegeTuning.now().catapultBlow());
    }

    static final double STONE_ON_GATE = 2.5;

    /** Where a catapult at an offset from the centre throws to hit the nearest gate still shut in its range. */
    static Optional<int[]> gateAim(Sieges.Siege s, Sieges.Geo g, double dx, double dz, double range) {
        if (!s.fighting() || !g.walled()) return Optional.empty();
        return g.gates().stream().filter(x -> !s.open(x)).map(x -> g.line().face(x, 1))
                .filter(o -> Math.hypot(o[0] - dx, o[1] - dz) <= range).min(java.util.Comparator.comparingDouble(o -> Math.hypot(o[0] - dx, o[1] - dz)));
    }

    // ---- the three waves -------------------------------------------------------------------------------------------

    /** One second of the square: the wave in it, how much of it is beaten, and what comes next. */
    static void square(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, List<LivingEntity> attackers, long now) {
        boolean there = attackers.stream().anyMatch(g::inSquare), held = g.innerHolds(c, n);
        n.inSquare = there;
        if (!n.spawned || !level.isLoaded(g.hall())) return;
        if (n.wave == null) {
            if (s.wave == 0 && (!there || held)) return;
            begin(server, level, s, c, t, g, n, s.wave > 0 ? s.wave : AssaultRules.wave(s.meter));
        }
        Wave w = n.wave;
        w.away = there || now < n.catapultUntil ? 0 : w.away + Sieges.SECOND;
        if (AssaultRules.away(w.away)) {
            w.away = 0;
            List<CreatureEntity> down = new ArrayList<>();
            for (UUID id : w.members) if (level.getEntity(id) instanceof CreatureEntity e && e.isAlive() && e.isDowned()) down.add(e);
            down.sort(java.util.Comparator.comparing(e -> e.getUUID().equals(w.captain))); // the captain last
            int up = AssaultRules.getUp(down.size());
            for (CreatureEntity e : down.subList(0, up)) CityGuards.rise(level, e);
            if (up > 0) Sieges.tell(server, t, Notify.text("civ.storm.square_left", c.name(), up).withStyle(ChatFormatting.RED));
        }
        List<CreatureEntity> up = standing(level, w);
        // A wave that chased somebody off, or can't find its way down from the wall, comes back to the square.
        w.astray = !there || up.isEmpty() || up.stream().anyMatch(g::inSquare) ? 0 : w.astray + Sieges.SECOND;
        if (w.astray >= ASTRAY) {
            w.astray = 0;
            for (CreatureEntity e : up) CityGuards.toSquare(level, e);
        }
        n.guarded = !up.isEmpty();
        if (w.captainDown) for (CreatureEntity e : up) if (e.getUUID().equals(w.captain)) { // got up when the square was left
            w.captainDown = false;
            e.setGlowingTag(true);
        }
        if (w.captain != null && !w.captainDown && up.stream().noneMatch(e -> e.getUUID().equals(w.captain))) {
            w.captainDown = true;
            if (level.getEntity(w.captain) instanceof CreatureEntity e) {
                e.setGlowingTag(false);
                Sieges.tell(server, t, Notify.text("civ.storm.captain_down", e.getName()).withStyle(ChatFormatting.GOLD));
            }
        }
        s.meter = AssaultRules.meter(w.number, w.done, w.gone + w.members.size() - up.size(), w.gone + w.waits + w.members.size());
        Reserves.join(level, c, g, n, w, up.size());
        if (!up.isEmpty() || w.waits > 0 || !standing(level, w).isEmpty()) return;
        if (w.number < AssaultRules.WAVES) {
            begin(server, level, s, c, t, g, n, w.number + 1);
            return;
        }
        n.wave = null; // the chief's guards get up by the old rule
        Sieges.lastStand(server, level, s, c, t, g, n);
    }

    static List<CreatureEntity> standing(ServerLevel level, Wave w) {
        List<CreatureEntity> out = new ArrayList<>();
        for (UUID id : w.members) if (level.getEntity(id) instanceof CreatureEntity e && e.isAlive() && !e.isDowned()) out.add(e);
        return out;
    }

    /**
     * A wave begins: first the square's own guards, then those of the wall and the gates with a militia and a captain,
     * then everyone left, with those who have not had their one recovery, and a second captain.
     */
    private static void begin(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity c, Town t, Sieges.Geo g, Sieges.Night n, int number) {
        Wave w = new Wave(number, AssaultRules.share(s.meter, number));
        n.wave = w;
        s.wave = number;
        List<CreatureEntity> up;
        if (number == 1) up = CityGuards.squareShare(level, n);
        else {
            if (!n.rallied) {
                n.rallied = true;
                CityGuards.militia(level, c, g, n);
                Sieges.offer(server, s, c, t, n);
            }
            if (number == AssaultRules.WAVES) {
                if (c.trait() == RivalTrait.DEVOUT && !n.secondBell) Sieges.secondBell(server, level, c, t, g, n);
                else CityGuards.lastRecovery(level, n);
            }
            up = CityGuards.free(level, n);
            Optional<CreatureEntity> captain = CityGuards.captain(level, c, n, up);
            if (captain.isPresent()) {
                w.captain = captain.get().getUUID();
                if (!up.contains(captain.get())) up.add(captain.get());
                level.playSound(null, captain.get().blockPosition(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 3, 1);
            }
            for (CreatureEntity e : up) CityGuards.charge(level, e);
            if (g.keep()) for (CreatureEntity e : up) CityGuards.fromTheWall(level, g, e);
        }
        for (CreatureEntity e : up) w.members.add(e.getUUID());
        w.began = Math.max(1, up.size());
        w.waits = n.reserves.forWave(number);
        Sieges.Data.get(server).setDirty();
        if (up.isEmpty() && w.waits == 0) return;
        level.playSound(null, g.bell(), PrimordiaSounds.SIEGE_DRUM.get(), SoundSource.HOSTILE, 3, 0.8f);
        Sieges.tell(server, t, (w.captain == null ? Notify.text("civ.storm.wave", number, AssaultRules.WAVES, up.size() + w.waits, c.name())
                : Notify.text("civ.storm.wave_led", number, AssaultRules.WAVES, up.size() + w.waits, level.getEntity(w.captain).getName())).withStyle(ChatFormatting.RED));
    }

    /** A large body's blows count for more on a captain, and an Aggressive tribe's town's on the whole wave (its Tribe mark). */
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
        if (n == null || n.wave == null || !n.wave.members.contains(v.getUUID())) return;
        Sieges.Siege s = Sieges.on(v.getServer(), city.get()).orElse(null);
        if (s == null || !Sieges.attacker(s, by)) return;
        double blow = e.getAmount();
        if (v.getUUID().equals(n.wave.captain)) blow = AssaultRules.onCaptain(blow, dev.primordia.neoforge.form.Movement.drawnHeight(by));
        if (TownSavedData.get(v.getServer()).get(s.town).filter(t -> LineageRules.townMark(t.style()) == LineageRules.Mark.AGGRESSIVE).isPresent()) blow *= LineageRules.TOWN_MARK;
        e.setAmount((float) blow);
    }

    // ---- telling ---------------------------------------------------------------------------------------------------

    /** What the bar over the fight says, and how full it is: the weakest gate until one is open, then the waves. */
    record Bar(String text, double share) {}

    static Bar bar(ServerLevel level, Sieges.Siege s, RivalCity c, Sieges.Geo g, Sieges.Night n) {
        if (s.phase == SiegeRules.Phase.DECLARED) return new Bar("in camp (sound the assault at the War Banner)", 1);
        int left = AssaultRules.left(s.assault, g.way());
        String time = ", " + (left >= SiegeRules.MINUTE ? left / SiegeRules.MINUTE + " min" : left / SiegeRules.SECOND + " s") + " left" + (n.stormers.waits() ? ". Your troops ran: fetch them at your War Banner" : "");
        if (g.walled() && !s.wayIn()) return gate("gate", s.gates, g.wall() == RivalCityLayout.Wall.STONE, time);
        if (g.innerWall(c) && !Sieges.anyOpen(n.innerOpen) && !(g.oneGate() && s.breach != null)) return gate("inner gate", n.inner, true, time);
        if (n.wave == null) return new Bar("go to the square" + time, s.meter);
        StringBuilder b = new StringBuilder("wave " + n.wave.number + " of " + AssaultRules.WAVES + ", " + (standing(level, n.wave).size() + n.wave.waits) + " still up");
        if (!n.inSquare) b.append(n.strongPoint ? " (your vehicle holds the square)" : " (back to the square)");
        return new Bar(b + time, s.meter);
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

    /** As if the assault had gone on for its whole time. */
    public static void forTestsTimeUp(MinecraftServer server, UUID city) {
        Sieges.on(server, city).ifPresent(s -> s.assault = 200 * SiegeRules.MINUTE);
    }

    /** As if the camp had stood this long. */
    public static void forTestsCamped(MinecraftServer server, UUID city, int ticks) {
        Sieges.on(server, city).ifPresent(s -> s.camp = ticks);
    }

    public static boolean forTestsBlow(ServerPlayer p, BlockPos at) {
        return blow(p, at);
    }

    /** The wave in the square, 0 if none has begun. */
    public static int forTestsWave(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null || n.wave == null ? 0 : n.wave.number;
    }

    /** How many of the garrison still wait to step in. */
    public static int forTestsReserve(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null ? 0 : n.reserves.left() + (n.wave == null ? 0 : n.wave.waits);
    }

    public static List<UUID> forTestsMembers(UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null || n.wave == null ? List.of() : List.copyOf(n.wave.members);
    }

    public static Optional<CreatureEntity> forTestsCaptain(ServerLevel level, UUID city) {
        Sieges.Night n = Sieges.nights().get(city);
        return n == null || n.wave == null || n.wave.captain == null ? Optional.empty()
                : Optional.ofNullable(level.getEntity(n.wave.captain) instanceof CreatureEntity e ? e : null);
    }

    private static Level level(MinecraftServer server, Sieges.Siege s) {
        return server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(s.dim)));
    }
}
