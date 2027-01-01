package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.HallSeats;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.Ransoms;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.civ.war.TownSides;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Where;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The lords in a rival city's Hall (docs/city-folk.md): the city's own while they rest at home, and those of its ruler's who are
 * inside its walls for food or troops. Where the place has a great hall they are in that, with the lord's court ({@link HallCourt}), and so is a
 * ruler at home, who otherwise stands by the bell ({@link Civilizations#chief}). They are talked to as
 * on the road ({@link dev.primordia.neoforge.civ.field.LordMeetings}), and nobody fights here.
 */
public final class HallLords {
    private HallLords() {}

    /** The role of a lord in the Hall, before the id of the city they serve. */
    static final String LORD = "lord:";
    private static final String ABOUT = "hall:about", WHERE = "hall:where", BARGAIN = "hall:bargain", RANSOM = "hall:ransom", BACK = "hall:back";
    /** The most lords one of them tells of. */
    private static final int TELLS = 8;

    /** The cities whose lords are in this city's Hall now, its own first. */
    public static List<UUID> in(MinecraftServer server, RivalCity c) {
        if (c.castle() && HallCourt.place(server, c).isEmpty() || RivalCities.holder(server, c.id()).isPresent() || Sieges.shut(server, c.id())) return List.of();
        List<UUID> out = new ArrayList<>();
        if (!c.castle() && home(server, c.id())) out.add(c.id());
        for (Roamer r : Roamers.guests(server, c.id())) if (!out.contains(r.city())) out.add(r.city());
        return out.stream().limit(HallSeats.MOST).toList();
    }

    /** Whether a city's lord is resting at home, in its Hall. */
    private static boolean home(MinecraftServer server, UUID city) {
        return !Roamers.away(server, city) && !Leaders.hiding(server, city) && RivalCityData.get(server).get(city).filter(c -> !Civilizations.rulerIn(server, c)).isPresent();
    }

    /** Shows who is there and lets go of who has left. */
    static void show(ServerLevel level, RivalCity c, List<UUID> list) {
        MinecraftServer server = level.getServer();
        List<UUID> in = in(server, c);
        List<CreatureEntity> there = new ArrayList<>();
        for (UUID id : List.copyOf(list)) {
            if (!(RivalCityWorld.find(server, id) instanceof CreatureEntity e)) continue;
            UUID of = of(e).orElse(null);
            if (of == null) continue;
            if (in.contains(of) && name(server, of).getString().equals(e.getCustomName() == null ? "" : e.getCustomName().getString())) there.add(e);
            else RivalCityWorld.send(server, c.id(), e); // ridden out, or somebody else leads now
        }
        if (there.size() == in.size()) return;
        List<BlockPos> seats = seats(level, c);
        boolean great = HallCourt.place(server, c).isPresent();
        for (UUID of : in) {
            if (there.stream().anyMatch(e -> of(e).filter(of::equals).isPresent())) continue;
            // In a great hall the high seat is for whoever's hall it is.
            Optional<BlockPos> at = seats.stream().skip(great && !of.equals(c.id()) ? 1 : 0).filter(s -> there.stream().noneMatch(e -> e.distanceToSqr(Vec3.atBottomCenterOf(s)) < 4)).findFirst();
            if (at.isEmpty()) return;
            CreatureEntity e = RivalCityWorld.spawn(level, c, LORD + of, at.get());
            if (e == null) return;
            dev.primordia.neoforge.civ.war.Clans.home(server, of).flatMap(x -> SpeciesRegistry.get(server).find(x.species())).ifPresent(s -> e.setGenome(s.body()));
            Roamers.dress(server, of, e);
            e.setCustomName(name(server, of));
            e.setCustomNameVisible(true);
            e.restrictTo(at.get(), 1);
            e.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(HallCourt.door(server, c)));
            e.yBodyRot = e.yBodyRotO = e.yHeadRotO = e.getYHeadRot();
            there.add(e);
        }
    }

    /** Where they stand: in a great hall before the high seat and at the ends of the dais, else as there is room in the Hall as it is built. */
    static List<BlockPos> seats(ServerLevel level, RivalCity c) {
        Optional<GreatHall.Place> hall = HallCourt.place(level.getServer(), c);
        if (hall.isPresent()) return List.of(HallCourt.at(c, hall.get(), GreatHall.SEAT), HallCourt.at(c, hall.get(), GreatHall.BESIDE.get(2)), HallCourt.at(c, hall.get(), GreatHall.BESIDE.get(3)));
        return HallSeats.find((dx, dz) -> {
            BlockPos at = new BlockPos(c.x() + dx, c.y() + 1, c.z() + dz);
            return !free(level, at.below()) && free(level, at) && free(level, at.above()) && !(level.getBlockState(at).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) && roofed(level, at);
        }).stream().map(s -> new BlockPos(c.x() + s[0], c.y() + 1, c.z() + s[1])).toList();
    }

    private static boolean free(ServerLevel level, BlockPos at) {
        return level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }

    private static boolean roofed(ServerLevel level, BlockPos at) {
        for (int h = 2; h < 16; h++) if (!free(level, at.above(h))) return true;
        return false;
    }

    /** The city whose lord this is, if it is one in a Hall. */
    private static Optional<UUID> of(Entity e) {
        String role = e.getPersistentData().getString(RivalCityWorld.TAG_ROLE);
        return role.startsWith(LORD) ? Optional.of(UUID.fromString(role.substring(LORD.length()))) : Optional.empty();
    }

    private static Component name(MinecraftServer server, UUID city) {
        return Roamers.leader(server, city);
    }

    // ---- the talk -----------------------------------------------------------------------------------------------------

    /** The city whose lord a player speaks to in a Hall, for a screen the talk opened. */
    static Optional<RivalCity> speaks(ServerPlayer p, Entity e) {
        if (e.distanceTo(p) > CityTalk.REACH) return Optional.empty();
        return RivalCityWorld.cityOf(e).filter(c -> !Sieges.shut(p.server, c)).flatMap(c -> of(e)).flatMap(id -> dev.primordia.neoforge.civ.war.Clans.home(p.server, id));
    }

    /** A player turns to one of them. */
    static void use(ServerPlayer p, Entity e) {
        if (RivalCityWorld.cityOf(e).filter(c -> RivalCityWorld.shut(p, c)).isPresent()) return;
        RivalCity c = speaks(p, e).orElse(null);
        if (c == null) return;
        RivalCities.meet(p);
        if (e instanceof CreatureEntity body) body.getLookControl().setLookAt(p);
        if (!Greetings.first(p, c, Greetings.CITY, e, name(p.server, c.id()))) begin(p, e, c, Optional.empty());
    }

    private static void begin(ServerPlayer p, Entity e, RivalCity c, Optional<Component> greeted) {
        Optional<Town> t = town(p);
        String stance = t.isEmpty() ? "stranger" : !war(p.server, c, t.get()) ? "peace" : c.trait() == RivalTrait.MARTIAL ? "war_martial" : "war";
        page(p, e, c, Notify.text("civ.hall_lord.said." + stance, t.map(Town::name).orElse("")), greeted);
    }

    /** The page again, opening with what they say to something done on another screen. */
    static void answered(ServerPlayer p, Entity e, String said) {
        speaks(p, e).ifPresent(c -> page(p, e, c, Component.literal(said)));
    }

    private static Optional<Town> town(ServerPlayer p) {
        return RivalCities.townOf(p.server, p.getUUID());
    }

    private static boolean war(MinecraftServer server, RivalCity c, Town t) {
        return TownSides.enabled() && TownSides.war(server, c, t).isPresent();
    }

    private static void page(ServerPlayer p, Entity e, RivalCity c, Component said) {
        page(p, e, c, said, Optional.empty());
    }

    private static void page(ServerPlayer p, Entity e, RivalCity c, Component said, Optional<Component> greeted) {
        Town t = town(p).orElse(null);
        List<Component> notes = new ArrayList<>(greeted.stream().toList());
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        acts.add(CityFolk.action(ABOUT, Notify.text("civ.lord_talk.act.about"), Notify.text("civ.hall_lord.about.does"), Optional.empty()));
        if (others(p, c).size() > 0) acts.add(CityFolk.action(WHERE, Notify.text("civ.hall_lord.where"), Notify.text("civ.hall_lord.where.does"), closed(p, c)));
        if (t != null) {
            if (Ransoms.has(p)) acts.add(CityFolk.action(RANSOM, Notify.text("civ.lord_talk.act.ransom"), Notify.text("civ.lord_talk.act.ransom.hint"), Optional.empty()));
            boolean war = war(p.server, c, t);
            if (!war && Bargains.open(p, c, t)) acts.add(CityFolk.action(BARGAIN, Notify.text("civ.lord_talk.act.bargain"), Notify.text("civ.hall_lord.bargain.does", c.name()), Optional.empty()));
            if (Civilizations.isSeat(p.server, c.id())) {
                acts.addAll(WarTalk.peace(p, c, t));
                WarTalk.oath(p, c, t).ifPresent(acts::add);
                WarTalk.war(p, c, t).ifPresent(acts::add);
            } else if (war) notes.add(Notify.text("civ.lord_talk.not_ruler", Civilizations.label(p.server, c)));
        }
        CityTalk.folk(p, c, e, name(p.server, c.id()), said, notes, acts, Optional.empty());
    }

    /** Why they won't say where their friends are, if they won't. */
    static Optional<Component> closed(ServerPlayer p, RivalCity c) {
        return town(p).filter(t -> war(p.server, c, t) || RivalCities.relation(p.server, c, t) <= RivalCityRules.HOSTILE).map(t -> Notify.text("civ.hall_lord.where.no", t.name()));
    }

    /** The other cities under the same ruler. */
    private static List<RivalCity> others(ServerPlayer p, RivalCity c) {
        return Civilizations.of(p.server, c.id()).stream().flatMap(v -> v.cities().stream()).filter(id -> !id.equals(c.id()) && RivalCities.holder(p.server, id).isEmpty())
                .flatMap(id -> RivalCityData.get(p.server).get(id).stream()).filter(x -> !x.castle()).limit(TELLS).toList();
    }

    /** Where a city's lord is now. */
    static Component where(ServerPlayer p, RivalCity o) {
        Component who = name(p.server, o.id());
        Roamer r = Roamers.lordOf(p.server, o.id()).orElse(null);
        if (r == null) return Leaders.hiding(p.server, o.id()) ? Notify.text("civ.hall_lord.where.hiding", who) : Notify.text("civ.hall_lord.where.home", who, o.name());
        int far = (int) Math.round(r.from(p.getX(), p.getZ()));
        return Roamers.within(p.server, r).map(in -> Notify.text("civ.hall_lord.where.guest", who, in.name()))
                .orElseGet(() -> Notify.text("civ.hall_lord.where.road", who, far, Where.compass(r.x() - p.getX(), r.z() - p.getZ()), Roamers.doing(p.server, r)));
    }

    private static Component about(MinecraftServer server, Entity e, RivalCity c) {
        Optional<RivalCity> here = RivalCityWorld.cityOf(e).flatMap(id -> RivalCityData.get(server).get(id));
        Optional<Roamer> guest = Roamers.lordOf(server, c.id());
        if (guest.isPresent()) return Notify.text("civ.hall_lord.about.guest", here.map(RivalCity::name).orElse("?"));
        return Notify.text(Roamers.rests(server, c.id()) ? "civ.hall_lord.about.rest" : "civ.hall_lord.about.ready");
    }

    /** A button of the talk. False when this is nobody of the Hall's. */
    static boolean act(ServerPlayer p, Entity e, String action) {
        if (of(e).isEmpty()) return false;
        RivalCity c = speaks(p, e).orElse(null);
        if (c == null) return true;
        if (Greetings.is(action)) {
            begin(p, e, c, Greetings.answer(p, c, Greetings.CITY, e, action));
            return true;
        }
        Town t = town(p).orElse(null);
        if (t != null && WarTalk.is(action)) {
            if (!Civilizations.isSeat(p.server, c.id())) return true;
            WarTalk.Answer a = WarTalk.act(p, c, t, action).orElse(null);
            if (a == null || a.more().isEmpty()) page(p, e, c, a == null ? Notify.text("civ.lord_talk.said.refused") : Component.literal(a.said()));
            else {
                List<CityTalkPayload.Action> more = new ArrayList<>(a.more());
                more.add(back());
                CityTalk.folk(p, c, e, name(p.server, c.id()), Component.literal(a.said()), List.of(Component.literal(a.note())), more, Optional.empty());
            }
            return true;
        }
        switch (action) {
            case ABOUT -> page(p, e, c, about(p.server, e, c));
            case BACK -> page(p, e, c, Notify.text("civ.lord_talk.said.back"));
            case WHERE -> {
                if (closed(p, c).isEmpty()) CityTalk.folk(p, c, e, name(p.server, c.id()), Notify.text("civ.hall_lord.where.said"), others(p, c).stream().map(o -> where(p, o)).toList(), List.of(back()), Optional.empty());
            }
            case BARGAIN -> {
                if (t != null && !war(p.server, c, t) && Bargains.open(p, c, t)) Bargains.show(p, c, t, e);
            }
            case RANSOM -> {
                if (t != null && Ransoms.has(p)) Ransoms.open(p, c, e);
            }
            default -> {}
        }
        return true;
    }

    private static CityTalkPayload.Action back() {
        return CityFolk.action(BACK, Notify.text("civ.lord_talk.act.back"), Component.empty(), Optional.empty());
    }
}
