package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.GreatHall;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.roam.Leader;
import dev.primordia.core.look.Dress;
import dev.primordia.core.species.GivenNames;
import dev.primordia.neoforge.civ.war.Leaders;
import dev.primordia.neoforge.civ.war.Roamers;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The great hall of a big city's keep or of a castle, and who is in it beside the lords ({@link HallLords}): two of the lord's family
 * by the high seat, two guests at the tables and two guards at the door. A castle has a castellan on the high seat instead of a family,
 * as its lord lives in their city. Nobody is there in a siege, or once a town holds the place.
 */
public final class HallCourt {
    private HallCourt() {}

    public static void register() {
        HallGuards.register();
    }

    /** The guards look once who is inside (tests). */
    public static void forTestsWatch(ServerLevel level, RivalCity c) {
        HallGuards.watch(level, c);
    }

    /** A player slips in with this luck, 0 the best: whether they could try (tests). */
    public static boolean forTestsSneak(ServerPlayer p, RivalCity c, double luck) {
        return HallGuards.act(p, c, HallGuards.SNEAK, luck).isPresent();
    }

    /** The role of one of them, before what they are. */
    static final String COURT = "court:";
    private static final String LORD = "court:lord";

    private enum Who {
        CASTELLAN, KIN, OTHER_KIN, GUEST, OTHER_GUEST, GUARD, OTHER_GUARD;

        String role() {
            return COURT + name();
        }

        /** What their lines and names are filed under. */
        String key() {
            return switch (this) {
                case CASTELLAN -> "castellan";
                case KIN, OTHER_KIN -> "kin";
                case GUEST, OTHER_GUEST -> "guest";
                case GUARD, OTHER_GUARD -> "guard";
            };
        }

        GreatHall.Spot spot() {
            return switch (this) {
                case CASTELLAN -> GreatHall.SEAT;
                case KIN -> GreatHall.BESIDE.get(0);
                case OTHER_KIN -> GreatHall.BESIDE.get(1);
                case GUEST -> GreatHall.GUESTS.get(0);
                case OTHER_GUEST -> GreatHall.GUESTS.get(1);
                case GUARD -> GreatHall.GUARDS.get(0);
                case OTHER_GUARD -> GreatHall.GUARDS.get(1);
            };
        }
    }

    // ---- where -----------------------------------------------------------------------------------------------------------

    /** Where a place's great hall is, if it stands: not in a square city, in one that is no city yet, or in one not yet mended. */
    public static Optional<GreatHall.Place> place(MinecraftServer server, RivalCity c) {
        int[] shown = RivalCityData.get(server).shown(c.id());
        return c.placed() ? RivalCityWorld.builtSize(shown).flatMap(size -> GreatHall.place(c.ground(), size, shown[2])) : Optional.empty();
    }

    /** One of its spots in the world: the block somebody's feet are in. */
    public static BlockPos at(RivalCity c, GreatHall.Place hall, GreatHall.Spot spot) {
        int[] o = hall.of(spot);
        return new BlockPos(c.x() + o[0], c.y() + o[1], c.z() + o[2]);
    }

    /** Where to go to see a place's lord: the door of its great hall, or of the Hall on its square. */
    public static BlockPos door(MinecraftServer server, RivalCity c) {
        return place(server, c).map(h -> at(c, h, GreatHall.DOOR)).orElseGet(() -> new BlockPos(c.x() + RivalCityLayout.CHIEF_HALL[0], c.y() + 1, c.z() + RivalCityLayout.CHIEF_HALL[1]));
    }

    // ---- who is there ----------------------------------------------------------------------------------------------------

    private static List<Who> in(MinecraftServer server, RivalCity c) {
        if (place(server, c).isEmpty() || RivalCities.holder(server, c.id()).isPresent() || Sieges.shut(server, c.id()) || Sieges.on(server, c.id()).isPresent()) return List.of();
        return c.castle() ? List.of(Who.CASTELLAN, Who.GUEST, Who.GUARD, Who.OTHER_GUARD) : List.of(Who.KIN, Who.OTHER_KIN, Who.GUEST, Who.OTHER_GUEST, Who.GUARD, Who.OTHER_GUARD);
    }

    /** Whether guards are at its door. */
    static boolean guarded(MinecraftServer server, RivalCity c) {
        return in(server, c).contains(Who.GUARD);
    }

    /** Shows them at their places, and sends away who has no business there any more. */
    static void show(ServerLevel level, RivalCity c, List<UUID> list) {
        MinecraftServer server = level.getServer();
        List<Who> in = in(server, c);
        Map<Who, CreatureEntity> there = new HashMap<>();
        for (UUID id : List.copyOf(list)) {
            if (!(RivalCityWorld.find(server, id) instanceof CreatureEntity e)) continue;
            Optional<Who> who = who(e);
            if (who.isEmpty()) continue;
            if (!in.contains(who.get()) || !name(server, c, who.get()).getString().equals(e.getCustomName() == null ? "" : e.getCustomName().getString()) || there.putIfAbsent(who.get(), e) != null)
                RivalCityWorld.send(server, c.id(), e);
        }
        if (in.isEmpty()) return;
        GreatHall.Place hall = place(server, c).orElseThrow();
        for (Who w : in) {
            BlockPos at = at(c, hall, w.spot());
            CreatureEntity e = there.get(w);
            if (e == null) {
                e = RivalCityWorld.spawn(level, c, w.role(), at);
                if (e == null) continue; // that ground isn't loaded
                dress(server, c, w, e);
                e.setCustomName(name(server, c, w));
                e.restrictTo(at, 1);
                e.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at(c, hall, w.key().equals("guard") ? new GreatHall.Spot(w.spot().x(), 2, 12) : GreatHall.DOOR)));
                e.yBodyRot = e.yBodyRotO = e.yHeadRotO = e.getYHeadRot();
            } else if (e.position().distanceTo(Vec3.atBottomCenterOf(at)) > 3) {
                e.getNavigation().stop();
                e.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
            }
        }
    }

    private static void dress(MinecraftServer server, RivalCity c, Who w, CreatureEntity e) {
        int colour = Civilizations.colour(server, c);
        switch (w.key()) {
            case "castellan" -> dev.primordia.neoforge.tribe.RivalLife.cloak(e, colour, false, Dress.leader(seed(c, w)));
            case "guard" -> e.setDress(Dress.pack(Dress.Job.GUARD, 0, true, colour));
            case "guest" -> e.setDress(Dress.pack(w == Who.GUEST ? Dress.Job.TRADER : Dress.Job.HEALER, 0, false, colour));
            default -> e.setDress(Dress.pack(Dress.Job.PLAIN, 0, false, colour));
        }
    }

    private static long seed(RivalCity c, Who w) {
        return c.id().getMostSignificantBits() ^ 31L * (w.ordinal() + 1) * 0x9E3779B97F4A7C15L;
    }

    /** Whose hall it is: the lord of the city, or of the castle; a castle that is nobody's has none. */
    private static Optional<RivalCity> lord(MinecraftServer server, RivalCity c) {
        return RivalCityData.get(server).get(Civilizations.lordly(server, c.id())).filter(x -> !x.castle());
    }

    private static Component name(MinecraftServer server, RivalCity c, Who w) {
        if (w.key().equals("guard")) return Notify.text("civ.court.name.guard");
        String people = SpeciesRegistry.get(server).find(c.species()).map(s -> s.body().name()).orElse("");
        // A new lord has a family of their own.
        long house = w.key().equals("kin") ? Leaders.of(server, c.id()).map(Leader::lookSeed).orElse(0L) : 0;
        Set<String> taken = new HashSet<>(List.of(Leaders.name(server, c.id())));
        if (w == Who.OTHER_KIN) taken.add(GivenNames.pick(people, seed(c, Who.KIN) ^ house, taken));
        String own = GivenNames.pick(people, seed(c, w) ^ house, taken);
        return switch (w.key()) {
            case "castellan" -> Notify.text("civ.court.name.castellan", own, c.name());
            case "kin" -> Notify.text("civ.court.name.kin", own, Leaders.name(server, c.id()));
            default -> Notify.text("civ.court.name.guest", own, c.name());
        };
    }

    static Optional<Who> who(Entity e) {
        String role = e.getPersistentData().getString(RivalCityWorld.TAG_ROLE);
        for (Who w : Who.values()) if (w.role().equals(role)) return Optional.of(w);
        return Optional.empty();
    }

    /** What a look card calls them. */
    static String looks(String role) {
        return role.contains("GUARD") ? "guard" : role.contains("CASTELLAN") ? "castellan" : "court";
    }

    // ---- the talk -----------------------------------------------------------------------------------------------------

    private static Optional<RivalCity> speaks(ServerPlayer p, Entity e) {
        if (e.distanceTo(p) > CityTalk.REACH) return Optional.empty();
        return RivalCityWorld.cityOf(e).filter(c -> !Sieges.shut(p.server, c)).flatMap(id -> RivalCityData.get(p.server).get(id));
    }

    static void use(ServerPlayer p, Entity e) {
        if (RivalCityWorld.cityOf(e).filter(c -> RivalCityWorld.shut(p, c)).isPresent()) return;
        RivalCity c = speaks(p, e).orElse(null);
        Who w = who(e).orElse(null);
        if (c == null || w == null) return;
        RivalCities.meet(p);
        if (e instanceof CreatureEntity body) body.getLookControl().setLookAt(p);
        RivalCity lord = lord(p.server, c).orElse(null);
        boolean cold = lord != null && HallLords.closed(p, lord).isPresent();
        page(p, e, c, w, lord, w.key().equals("guard") ? HallGuards.said(p, c) : Notify.text("civ.court.said." + w.key() + (cold ? ".cold" : ""), c.name()));
    }

    private static void page(ServerPlayer p, Entity e, RivalCity c, Who w, RivalCity lord, Component said) {
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        if (w.key().equals("guard")) HallGuards.offers(p, c, acts);
        if (lord != null) acts.add(CityFolk.action(LORD, Notify.text("civ.court.lord", Leaders.name(p.server, lord.id())), Notify.text("civ.court.lord.does"), HallLords.closed(p, lord)));
        CityTalk.folk(p, c, e, name(p.server, c, w), said, List.of(), acts, Optional.empty());
    }

    /** A button of the talk. False when this is nobody of a lord's court. */
    static boolean act(ServerPlayer p, Entity e, String action) {
        Who w = who(e).orElse(null);
        if (w == null) return false;
        RivalCity c = speaks(p, e).orElse(null);
        RivalCity lord = c == null ? null : lord(p.server, c).orElse(null);
        if (c != null && w.key().equals("guard") && (action.equals(HallGuards.BRIBE) || action.equals(HallGuards.SNEAK))) {
            HallGuards.act(p, c, action, p.getRandom().nextDouble()).ifPresent(said -> {
                if (e.distanceTo(p) <= CityTalk.REACH) page(p, e, c, w, lord, said);
                Notify.bar(p, said);
            });
            return true;
        }
        if (lord != null && action.equals(LORD) && HallLords.closed(p, lord).isEmpty())
            page(p, e, c, w, lord, HallLords.in(p.server, c).contains(lord.id()) ? Notify.text("civ.court.lord.here", Roamers.leader(p.server, lord.id())) : HallLords.where(p, lord));
        return true;
    }
}
