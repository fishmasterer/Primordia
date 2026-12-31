package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.faction.Relation;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.EmpireLand;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.headquarters.CommissionRules.Bar;
import dev.primordia.core.voyage.headquarters.HomeRules;
import dev.primordia.core.voyage.headquarters.HomeRules.Bond;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqState;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownLooks;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.voyage.headquarters.HeadquartersData;
import dev.primordia.neoforge.voyage.headquarters.HqVisits;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * An empire's home, won by a town without a fight ({@link HomeRules}): the bars, how they fill, the signing with the leader
 * at the headquarters, and what each bond brings. It is the town's for good, and rests while the two are at war.
 */
public final class Homes {
    private Homes() {}

    private static final String STAND = "headquarters_stand", SIGN = "headquarters_sign:", BACK = "headquarters_back";

    // ---- the bars ---------------------------------------------------------------------------------------------

    /** How full a bond's bar is. What a town did for a warlike empire's wars counts as Influence with it. */
    public static int bar(MinecraftServer server, UUID town, String empire, Bond bond) {
        HeadquartersData d = HeadquartersData.get(server);
        int n = d.bar(town, empire, bond.bar);
        return Math.min(StarBars.FULL, bond == Bond.UNION ? n + d.bar(town, empire, Bar.FORCE) : n);
    }

    /** Whether a town has won one of an empire's stars the way a bond asks: bought one, or was given one by it as an ally. One that has none to spare asks for nothing. */
    static boolean before(MinecraftServer server, UUID town, String empire, Bond bond) {
        int holds = EmpireLand.of(EmpireRealms.land(server), empire).size();
        if (bond == Bond.UNION) return StarInfluence.gave(server, town, empire) || holds <= StarInfluence.KEEPS;
        if (holds <= 1) return true;
        EmpireRealms.Data d = EmpireRealms.Data.get(server);
        // One that is only a colony yet doesn't say how it was got: it was bought, unless they have given one.
        boolean gave = StarInfluence.gave(server, town, empire);
        String mine = EmpireLand.TOWN + town;
        return EmpireRealms.land(server).entrySet().stream().filter(e -> e.getValue().equals(mine)).map(e -> d.passed.getOrDefault(e.getKey(), ""))
                .anyMatch(how -> how.equals("bought|" + empire) || !gave && how.equals("raw|" + empire));
    }

    /** Spice was sold by hand at an empire's Exchange: so many lots a day count. */
    static void sold(ServerPlayer p, UUID town, String empire, String spice, int lots) {
        HeadquartersData d = HeadquartersData.get(p.server);
        int counts = d.lots(town, empire, lots, StarBars.LOTS_A_DAY, WorldClock.day(p.server));
        String craves = Empires.get(empire).map(Empire::craves).orElse("");
        d.fill(town, empire, Bar.TRADE, HomeRules.lots(counts, spice.equals(craves), Empires.relation(p.server, town, empire).meter(), EmpireDeals.stars(p.server, town)));
    }

    /** A town answered an ally's call for help with yes. */
    static void stood(MinecraftServer server, UUID town, String empire) {
        HeadquartersData.get(server).fill(town, empire, Bar.INFLUENCE, HomeRules.STOOD_WITH);
    }

    /** A dawn with someone of the town on, for each empire it has met: a day as allies, and a partner's share. */
    static void dawn(MinecraftServer server, UUID town, EmpireGen.Realm realm, Relation r) {
        String empire = realm.id();
        if (r.stance() == Stance.ALLIED && HqVisits.received(server, town, empire)) HeadquartersData.get(server).fill(town, empire, Bar.INFLUENCE, HomeRules.ALLIED_DAY);
        if (bond(server, town, empire).filter(Bond.PARTNERSHIP::equals).isEmpty()) return;
        Voyage.Data.get(server).addDepot(town, net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Empires.item(share(server, realm))).toString(), HomeRules.SHARE);
    }

    /** What a partner's Exchange sends: the spice of its home world. */
    private static Spice share(MinecraftServer server, EmpireGen.Realm realm) {
        int world = Galaxies.galaxy(server).star(realm.home()).map(EmpireLand::raisedPlanet).orElse(-1);
        return world < 0 ? Spice.MOONSALT : Climates.spice(server, StarPlanets.id(realm.home(), world).dimension()).orElse(Spice.MOONSALT);
    }

    // ---- the bond ---------------------------------------------------------------------------------------------

    /** What a town and an empire are to each other, while the empire holds its home and the two aren't at war. */
    public static Optional<Bond> bond(MinecraftServer server, UUID town, String empire) {
        Optional<Bond> b = HeadquartersData.get(server).bond(town, empire);
        if (b.isEmpty() || Empires.relation(server, town, empire).stance() == Stance.WAR) return Optional.empty();
        EmpireGen.Realm realm = EmpireRealms.realms(server).get(empire);
        return realm == null || !empire.equals(EmpireRealms.land(server).get(realm.home())) ? Optional.empty() : b;
    }

    /** The home stars of the empires a town has a bond with. Each counts as a star of its own. */
    static Set<Integer> stars(MinecraftServer server, UUID town) {
        Set<Integer> out = new HashSet<>();
        for (String empire : HeadquartersData.get(server).bonds(town)) if (bond(server, town, empire).isPresent()) out.add(EmpireRealms.realms(server).get(empire).home());
        return out;
    }

    static boolean partner(MinecraftServer server, UUID town, String empire) {
        return bond(server, town, empire).filter(Bond.PARTNERSHIP::equals).isPresent();
    }

    static boolean union(MinecraftServer server, UUID town, String empire) {
        return bond(server, town, empire).filter(Bond.UNION::equals).isPresent();
    }

    /** Every star of a town's partners: a ship is filled at any of their posts. */
    static Set<Integer> partnerStars(MinecraftServer server, UUID town) {
        Set<Integer> out = new HashSet<>();
        for (String empire : HeadquartersData.get(server).bonds(town)) if (partner(server, town, empire)) out.addAll(EmpireLand.of(EmpireRealms.land(server), empire));
        return out;
    }

    // ---- how things stand there -------------------------------------------------------------------------------

    /**
     * How an empire's headquarters looks now that somebody has won it, or not.
     *
     * @param other the dye of the town that has, or empty
     */
    public record Look(HqState state, String other) {
        /** A number of its own, 0 for the everyday look, for what is laid to be compared with. */
        public int code() {
            return state == HqState.BUSY ? 0 : state.ordinal() * 100 + 1 + Math.max(0, DyeColor.byName(other, DyeColor.WHITE).getId());
        }
    }

    private static final Look EVERYDAY = new Look(HqState.BUSY, "");

    /** The town that has taken an empire's home by force, whose headquarters it is now. One it took before there were headquarters counts too. */
    public static Optional<UUID> conqueror(MinecraftServer server, String empire) {
        EmpireGen.Realm r = EmpireRealms.realms(server).get(empire);
        String by = r == null ? null : EmpireRealms.land(server).get(r.home());
        return by == null || !by.startsWith(EmpireLand.TOWN) ? Optional.empty() : Optional.of(UUID.fromString(by.substring(EmpireLand.TOWN.length())));
    }

    /** With more than one town bound to an empire, the first of them hangs its colours there. */
    public static Look look(MinecraftServer server, String empire, HqKind kind) {
        if (!HqModels.looks(kind)) return EVERYDAY;
        Optional<Town> won = conqueror(server, empire).flatMap(t -> TownSavedData.get(server).get(t));
        if (won.isPresent()) return new Look(HqState.CONQUERED, dye(server, won.get()));
        return HeadquartersData.get(server).bound(empire).stream().sorted().flatMap(t -> TownSavedData.get(server).get(t).stream()).findFirst()
                .map(t -> new Look(HqState.PARTNERED, dye(server, t))).orElse(EVERYDAY);
    }

    private static String dye(MinecraftServer server, Town t) {
        return PrimordiaConfig.get(PrimordiaConfig.TOWN_LOOKS) ? TownLooks.now(server, t).colour() : "cyan";
    }

    // ---- with the leader --------------------------------------------------------------------------------------

    /** The button that asks the leader how the two stand. */
    static CityTalkPayload.Action button(MinecraftServer server, UUID town, String empire) {
        boolean ready = false;
        if (HeadquartersData.get(server).bond(town, empire).isEmpty()) for (Bond b : Bond.values()) ready |= lacks(server, town, empire, b).isEmpty();
        return new CityTalkPayload.Action(STAND, Notify.text(ready ? "voyage.home.ready" : "voyage.home.stand").getString(), Notify.text("voyage.home.stand_hint").getString(), true);
    }

    private static Optional<String> lacks(MinecraftServer server, UUID town, String empire, Bond b) {
        Relation r = Empires.relation(server, town, empire);
        return HomeRules.lacks(b, before(server, town, empire, b), bar(server, town, empire, b), r.meter(), r.stance());
    }

    private static void talk(ServerPlayer p, Town town, HqVisits.Here h, Entity leader) {
        String empire = h.empire(), name = Empires.get(empire).map(Empire::name).orElse("?");
        List<Component> notes = new ArrayList<>();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        Bond had = HeadquartersData.get(p.server).bond(town.id(), empire).orElse(null);
        Component said;
        if (had != null) {
            said = Notify.text("voyage.home.said." + had.id());
            notes.add(Notify.text("voyage.home.has." + had.id(), had == Bond.UNION ? HomeRules.SHIPS : HomeRules.SHARE));
        } else {
            said = Notify.text("voyage.home.said");
            for (Bond b : Bond.values()) {
                Optional<String> no = lacks(p.server, town.id(), empire, b);
                notes.add(Notify.text("voyage.home.bar." + b.id(), bar(p.server, town.id(), empire, b)));
                boolean paid = b == Bond.UNION || Money.payer(p, town.id(), HomeRules.PRICE).isPresent();
                Component hint = no.isPresent() ? Notify.text("voyage.home.no." + b.id() + "." + no.get(), HomeRules.STANDING)
                        : paid ? Notify.text("voyage.home.has." + b.id(), b == Bond.UNION ? HomeRules.SHIPS : HomeRules.SHARE) : Notify.text("voyage.empire.no_money", Money.text(HomeRules.PRICE));
                acts.add(new CityTalkPayload.Action(SIGN + b.id(), Notify.text("voyage.home.sign." + b.id(), Money.text(HomeRules.PRICE)).getString(), hint.getString(), no.isEmpty() && paid));
            }
        }
        acts.add(new CityTalkPayload.Action(BACK, Notify.text("voyage.table.back").getString(), "", true));
        Component title = leader.getCustomName() == null ? Component.literal(name) : leader.getCustomName();
        if (!Net.send(p, new CityTalkPayload(leader.getId(), "headquarters:" + h.star(), title, said, notes, acts))) p.sendSystemMessage(said);
    }

    /** A button on the leader's talk was pressed: checked again here. Whether it was one of these. */
    static boolean act(ServerPlayer p, Town town, HqVisits.Here h, Entity leader, String action) {
        if (!action.equals(STAND) && !action.startsWith(SIGN)) return false;
        if (action.startsWith(SIGN)) Bond.byId(action.substring(SIGN.length())).ifPresent(b -> sign(p, town, h.empire(), b));
        talk(p, town, h, leader);
        return true;
    }

    static boolean ours(String action) {
        return action.equals(STAND) || action.startsWith(SIGN);
    }

    /** A Partnership spends the town's money, which a steward may; a Union is the leader's to make. */
    private static void sign(ServerPlayer p, Town town, String empire, Bond b) {
        HeadquartersData d = HeadquartersData.get(p.server);
        if (d.bond(town.id(), empire).isPresent() || lacks(p.server, town.id(), empire, b).isPresent()) return;
        if (!Roles.check(p, town, b == Bond.UNION ? TownRoles.Act.LEAD : TownRoles.Act.FUND)) return;
        if (b == Bond.PARTNERSHIP && !Money.payForTown(p, town.id(), HomeRules.PRICE, MoneyRules.STAR)) return;
        d.bind(town.id(), empire, b);
        int home = EmpireRealms.realms(p.server).get(empire).home();
        Empires.tell(p.server, town.id(), Notify.Tone.NEWS, "voyage.home.signed." + b.id(), p.getGameProfile().getName(), Empires.get(empire).map(Empire::name).orElse("?"),
                Galaxies.galaxy(p.server).star(home).map(Star::name).orElse("?"));
        HqFights.field(p.server, home).ifPresentOrElse(at -> VoyageMoments.homeWon(p.server, town.id(), at, b == Bond.PARTNERSHIP ? Light.TRADE : Light.INFLUENCE, p),
                () -> VoyageMoments.starWon(p.server, town.id(), empire, home, b == Bond.PARTNERSHIP ? "bought" : "given"));
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static void forTestsPress(ServerPlayer p, Entity leader, Bond b) {
        Commissions.act(p, leader, SIGN + b.id());
    }

    public static Optional<String> forTestsLacks(MinecraftServer server, UUID town, String empire, Bond b) {
        return lacks(server, town, empire, b);
    }

    /** A town is bought a star of an empire's, or given one, as an offer or a full bar would. */
    public static void forTestsBefore(MinecraftServer server, UUID town, String empire, int star, boolean bought) {
        if (!bought) EmpireRealms.Data.get(server).starGifts.add(Empires.key(town, empire));
        EmpireRealms.give(server, star, town, bought);
    }

    /** A star of an empire's that isn't its home, or -1. */
    public static int forTestsOther(MinecraftServer server, String empire) {
        int home = EmpireRealms.realms(server).get(empire).home();
        return EmpireLand.of(EmpireRealms.land(server), empire).stream().filter(s -> s != home).findFirst().orElse(-1);
    }

    public static void forTestsDawn(MinecraftServer server, UUID town, String empire) {
        dawn(server, town, EmpireRealms.realms(server).get(empire), Empires.relation(server, town, empire));
    }

    public static Set<Integer> forTestsStars(MinecraftServer server, UUID town) {
        return stars(server, town);
    }
}
