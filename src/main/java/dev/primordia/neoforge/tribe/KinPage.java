package dev.primordia.neoforge.tribe;

import dev.primordia.core.companion.Order;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.KinTalent;
import dev.primordia.core.tribe.RoleSkills;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.civ.hero.Hero;
import dev.primordia.neoforge.civ.HallDoors;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.network.KinActionPayload;
import dev.primordia.neoforge.network.KinPagePayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The page of one of a tribe's own (docs/kin-look.md): what it tells the tribe's players, and what they decide on it. Whoever may command
 * gives jobs; only the chief takes a companion along or makes a hero.
 */
public final class KinPage {
    private KinPage() {}

    public static void act(ServerPlayer p, KinActionPayload m) {
        Tribe t = tribe(p, m.id());
        if (t == null) return;
        boolean chief = t.chief().equals(p.getUUID());
        if (!chief && (m.action() == KinActionPayload.Action.PACK || m.action() == KinActionPayload.Action.HERO)) return;
        switch (m.action()) {
            case ASK -> { }
            case BACK -> {
                if (p.serverLevel().dimension().location().toString().equals(t.totem().dim()) && (Tribes.totemPos(t).closerThan(p.blockPosition(), 64) || HallDoors.covers(p, Tribes.totemPos(t)))
                        && p.serverLevel().getBlockEntity(Tribes.totemPos(t)) instanceof TotemBlockEntity be) Tribes.openScreen(p, be);
                return;
            }
            case JOB -> TribeRoles.pin(p, t.id(), m.id(), m.job());
            case PACK -> {
                if (!(body(p, t, m.id()) instanceof CreatureEntity c)) return;
                if (CreatureEntity.packSize(p) >= CreatureEntity.packLimit(p)) {
                    Notify.bar(p, Notify.Tone.NOTE, "nest.creatures.pack_full");
                    break;
                }
                if (!Tribes.release(p, c)) break;
                c.setOrder(Order.FOLLOW);
                return; // no longer one of the tribe: there is no page to show
            }
            case GROW -> {
                if (!(body(p, t, m.id()) instanceof CreatureEntity c) || dev.primordia.neoforge.entity.BondGrowth.show(p, c)) return;
            }
            case HERO -> {
                if (t.find(m.id()).filter(TribeMember::kin).isPresent()) Heroes.raise(p, m.id());
                else if (body(p, t, m.id()) instanceof CreatureEntity c) Heroes.name(p, c);
            }
        }
        page(p, m.id()).ifPresent(page -> Net.send(p, page));
    }

    /** The tribe a member belongs to, if it is the player's own or the one they live in. */
    private static Tribe tribe(ServerPlayer p, UUID member) {
        return Tribes.ledBy(p).filter(x -> x.has(member)).or(() -> Tribes.teamTribe(p).filter(x -> x.has(member))).orElse(null);
    }

    private static CreatureEntity body(ServerPlayer p, Tribe t, UUID id) {
        ServerLevel level = Tribes.levelOf(p.server, t);
        return level != null && level.getEntity(id) instanceof CreatureEntity c && c.isAlive() ? c : null;
    }

    /** What the page shows, for a member of the tribe {@code p} leads or lives in. */
    public static Optional<KinPagePayload> page(ServerPlayer p, UUID id) {
        Tribe t = tribe(p, id);
        TribeMember m = t == null ? null : t.find(id).orElse(null);
        if (m == null) return Optional.empty();
        CreatureEntity c = body(p, t, id);
        var a = Activities.of(id);
        boolean doing = a.job().equals(m.role());
        long practised = c == null || m.role().equals(Roles.IDLE) ? 0 : TribeRoles.practice(c).getOrDefault(m.role(), 0L);
        int marks = Math.max(KinTalent.marks(practised), c == null ? 0 : c.training());
        List<String> jobs = !m.known() ? List.of() : TribeRoles.rows(p.server, t.id()).stream().filter(TribeRoles.RoleRow::unlocked).map(TribeRoles.RoleRow::role).toList();
        List<UUID> all = t.members().stream().map(TribeMember::id).toList();
        int at = all.indexOf(id), n = all.size();
        return Optional.of(new KinPagePayload(id, c != null && c.level() == p.level() ? c.getId() : -1,
                c != null ? c.getName().getString() : "", m.kin(), m.role(), TribeRoles.work(p.server, t).pins().containsKey(id), doing ? a.task() : "", doing ? a.reason() : "",
                c == null ? 0 : c.getHealth(), c == null ? 0 : c.getMaxHealth(), marks, m.role().equals(Roles.IDLE) || c == null ? 0 : KinTalent.daysToMark(practised, marks),
                KinTalent.gift(id, RoleSkills.TALENTS, c == null ? "" : TribeRoles.learntGift(c)), KinStories.of(p.server, id).deeds(), jobs,
                !m.kin() && c != null && Heroes.get(p.server, id).isEmpty(), c != null && canHero(p, t, m, c),
                c != null && !m.kin() && dev.primordia.neoforge.entity.BondGrowth.mayShow(p, c), all.get(Math.floorMod(at - 1, n)), all.get((at + 1) % n)));
    }

    private static boolean canHero(ServerPlayer p, Tribe t, TribeMember m, CreatureEntity c) {
        return TownSavedData.get(p.server).get(t.id()).isPresent() && !m.newcomer() && !c.isBaby() && Heroes.get(p.server, m.id()).isEmpty()
                && Heroes.room(p.server, p.getUUID(), m.kin() ? Hero.Kind.KIN : Hero.Kind.COMPANION) > 0;
    }
}
