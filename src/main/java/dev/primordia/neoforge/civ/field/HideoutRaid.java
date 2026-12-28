package dev.primordia.neoforge.civ.field;

import dev.primordia.core.battle.Plan;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.TradeRoute;
import dev.primordia.core.civ.roam.Hideout;
import dev.primordia.core.civ.roam.HideoutRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.Hideouts;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.species.SpeciesRegistry;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Clearing out a robbers' hideout (docs/roaming-parties.md, "Hideouts"): the talk at their fire, the few who go in with a player, their chief
 * who comes last and offers to fight them alone, and what is found when it falls. The fight is a {@link SmallFight}, the hideout is {@link Hideouts}.
 */
public final class HideoutRaid {
    private HideoutRaid() {}

    private static final String RAID = "raid" + CityTalkPayload.CLOSES, SEND = "send" + CityTalkPayload.CLOSES, LEAVE = "leave" + CityTalkPayload.CLOSES, ALONE = "alone" + CityTalkPayload.CLOSES, ALL = "all" + CityTalkPayload.CLOSES;
    /** Days until one of theirs who was only knocked out fights again. */
    private static final int HURT = 2;

    /** Whom a player's fight in a hideout is asking, and who asks. */
    private record Asked(SmallFight fight, int speaker) {}

    private static final ServerScoped<Map<UUID, Asked>> asked = ServerScoped.of(HashMap::new); // memory-only: a restart ends the fight

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, HideoutRaid::dying);
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getHand() != InteractionHand.MAIN_HAND) return;
            Hideouts.standsFor(e.getTarget()).flatMap(id -> Hideouts.get(p.server, id)).ifPresent(h -> {
                talk(p, h, e.getTarget().getId());
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.SUCCESS);
            });
        });
    }

    /** Whoever the chief beats alone is knocked out, and lives. */
    private static void dying(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || Meetings.fightOf(p.getUUID()).filter(f -> f.spares(p, e.getSource().getEntity())).isEmpty()) return;
        e.setCanceled(true);
        p.setHealth((float) Math.max(1, p.getMaxHealth() * HideoutRules.SPARED));
        Notify.news(p, Notify.Tone.DANGER, "civ.hideout.spared");
    }

    // ---- the talk ---------------------------------------------------------------------------------------------------

    /** What keeps a player from going in, as the end of a hint's key, or "" for nothing. */
    private static String refusal(ServerPlayer p, Hideout h) {
        if (p.level().dimension() != Level.OVERWORLD || !p.isAlive() || p.isSpectator() || Fields.phase(p).isPresent() || Meetings.busy(p.getUUID()) || Hideouts.busy(h.id())) return "_busy";
        return Armies.with(p).filter(a -> Armies.number(p.server, a) > 0).isEmpty() ? "_alone" : "";
    }

    private static void talk(ServerPlayer p, Hideout h, int speaker) {
        Hideouts.spot(p, h);
        String no = refusal(p, h);
        int day = (int) WorldClock.day(p.server), troops = Armies.with(p).map(a -> Armies.number(p.server, a)).orElse(0);
        List<Component> notes = new ArrayList<>();
        notes.add(Notify.text("civ.hideout.number", h.roster().fit(day)));
        Hideouts.band(p.server, h).ifPresent(r -> notes.add(Notify.text(h.from(r.x(), r.z()) <= HideoutRules.SEEN ? "civ.hideout.band_in" : "civ.hideout.band_out", r.roster().size())));
        if (h.crates() > 0) notes.add(Notify.text("civ.hideout.crates", h.crates()));
        if (no.isEmpty()) notes.add(Notify.text(troops > HideoutRules.GO_IN ? "civ.hideout.few" : "civ.hideout.all", HideoutRules.GO_IN));
        Net.send(p, new CityTalkPayload(speaker, h.a().toString(), Hideouts.name(h), Notify.text("civ.hideout.said"), notes, List.of(
                action(RAID, "raid", no.isEmpty(), no), send(p, h, no.isEmpty()), action(LEAVE, "leave", true, ""))));
    }

    /** The button that has the troops go in without the player, which says how it would go. */
    private static CityTalkPayload.Action send(ServerPlayer p, Hideout h, boolean can) {
        Town town = can ? RivalCities.townOf(p.server, p.getUUID()).orElse(null) : null;
        FieldForce foes = town == null ? null : foes(p.server, Hideouts.withBand(p.server, h), p.getUUID(), town.id()).orElse(null), own = foes == null ? null : own(p, foes, town).orElse(null);
        return new CityTalkPayload.Action(SEND, Notify.text("civ.meeting.act.send").getString(), own == null ? "" : SentTroops.hint(p, own, foes).getString(), own != null);
    }

    /** Their chief stands before the player with the last of them. */
    private static void asks(ServerPlayer p, Hideout h, SmallFight fight, CreatureEntity chief) {
        asked.get().put(p.getUUID(), new Asked(fight, chief.getId()));
        Net.send(p, new CityTalkPayload(chief.getId(), h.a().toString(), Hideouts.name(h), Notify.text("civ.hideout.chief"),
                List.of(Notify.text("civ.hideout.alone"), Notify.text("civ.hideout.odds", Math.round(chief.getMaxHealth() * HideoutRules.aloneHealth(h.level())), Math.round(p.getHealth())), Notify.text("civ.hideout.answer", HideoutRules.ANSWER / 20)), List.of(action(ALONE, "alone", true, ""), action(ALL, "all", true, ""))));
    }

    private static CityTalkPayload.Action action(String id, String key, boolean enabled, String hint) {
        return new CityTalkPayload.Action(id, Notify.text("civ.hideout.act." + key).getString(), Notify.text("civ.hideout.act." + key + ".hint" + hint).getString(), enabled);
    }

    /** A button of either talk. False when it is somebody else's talk. */
    public static boolean act(ServerPlayer p, int entity, String action) {
        Asked a = asked.get().get(p.getUUID());
        if (a != null && a.speaker == entity) {
            asked.get().remove(p.getUUID());
            a.fight.answer(p, action.equals(ALONE));
            return true;
        }
        Hideout h = Optional.ofNullable(p.level().getEntity(entity)).flatMap(Hideouts::standsFor).flatMap(id -> Hideouts.get(p.server, id)).orElse(null);
        if (h == null) return false;
        if ((action.equals(RAID) || action.equals(SEND)) && p.distanceTo(p.level().getEntity(entity)) <= HideoutRules.TALK && refusal(p, h).isEmpty()) start(p, h.id(), action.equals(SEND));
        return true;
    }

    // ---- the fight --------------------------------------------------------------------------------------------------

    /** Some of the player's go in, with them or without. */
    private static void start(ServerPlayer p, UUID id, boolean sent) {
        Town town = RivalCities.townOf(p.server, p.getUUID()).orElse(null);
        Party party = Armies.with(p).orElse(null);
        Hideout h = town == null || party == null ? null : Hideouts.attacked(p.server, id).orElse(null);
        FieldForce foes = h == null ? null : foes(p.server, h, p.getUUID(), town.id()).orElse(null);
        FieldForce own = foes == null ? null : own(p, foes, town).orElse(null);
        if (own == null) {
            Hideouts.kept(id);
            return;
        }
        if (sent) {
            SentTroops.fight(p, own, foes); // what comes of it is the ledgers' to write down, as after a fought one
            return;
        }
        ServerLevel level = p.serverLevel();
        BlockPos fire = Hideouts.middle(level, h);
        SmallFight[] fight = new SmallFight[1];
        fight[0] = new SmallFight(p, own, p.position(), foes, Vec3.atBottomCenterOf(fire), new SmallFight.Chief(h.chief(), HideoutRules.about(foes.count() - 1), HideoutRules.ANSWER, HideoutRules.aloneHealth(h.level()), HideoutRules.aloneBlow(h.level()), (who, body) -> asks(who, h, fight[0], body)));
        Meetings.fight(p.getUUID(), fight[0]);
        Notify.bar(p, Notify.Tone.DANGER, "civ.hideout.begins");
        p.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.BATTLE_HORN_OURS.get(), SoundSource.NEUTRAL, 1, 1);
    }

    private static Optional<FieldForce> own(ServerPlayer p, FieldForce foes, Town town) {
        return FieldForce.of(p, foes.body(), Garrisons.colour(p.server, town)).map(HideoutRaid::few);
    }

    /** The best of an army, as many as go in. */
    private static FieldForce few(FieldForce all) {
        List<Integer> go = HideoutRules.goIn(all.units().stream().map(FieldForce.Unit::count).toList(), all.units().stream().map(u -> u.troop().tier()).toList());
        List<FieldForce.Unit> units = new ArrayList<>();
        for (int i = 0; i < go.size(); i++) if (go.get(i) > 0) {
            FieldForce.Unit u = all.units().get(i);
            units.add(new FieldForce.Unit(u.troop(), go.get(i), false, u.squad()));
        }
        return new FieldForce(all.body(), all.colour(), all.nature(), units, all.ledger(), all.heroes());
    }

    /** All who can fight there, as a side of a fight. */
    private static Optional<FieldForce> foes(MinecraftServer server, Hideout h, UUID player, UUID town) {
        Genome body = h.roster().stacks().stream().findFirst().flatMap(s -> SpeciesRegistry.get(server).find(s.species())).map(s -> s.body()).orElse(null);
        if (body == null) return Optional.empty();
        long day = WorldClock.day(server);
        List<Squad> squads = new ArrayList<>();
        List<FieldForce.Unit> units = new ArrayList<>();
        for (Squad s : h.roster().stacks()) {
            Troop troop = s.troop().or(() -> FieldForce.best(Troop.Group.LINE, s.rank().tier())).orElse(null);
            if (troop == null || s.fit(day) <= 0) continue;
            squads.add(new Squad(s.id(), s.rank(), Optional.of(troop), s.size(), s.hurt(), s.species(), s.home(), 0, 0));
            units.add(new FieldForce.Unit(troop, s.fit(day), false, s.id()));
        }
        return units.isEmpty() ? Optional.empty() : Optional.of(new FieldForce(body, 0x3A3A3A, Plan.Nature.city(1), units, new Robbers(h, body, player, town, new Roster(squads))));
    }

    /** Where those of a hideout are written down. What it holds now is kept here too, for whoever is caught is counted after it fell. */
    private static final class Robbers implements FieldLedger {
        private final Hideout hideout;
        private final Genome body;
        private final UUID player, town;
        private final Roster began;
        private Roster now;

        Robbers(Hideout hideout, Genome body, UUID player, UUID town, Roster began) {
            this.hideout = hideout;
            this.body = body;
            this.player = player;
            this.town = town;
            this.began = now = began;
        }

        @Override
        public Optional<CreatureEntity> made(ServerLevel level, FieldForce.Unit unit) {
            return began.stack(unit.squad()).flatMap(s -> Armies.fighter(level, hideout.id(), s, body, 0x3A3A3A));
        }

        @Override
        public boolean healer(MinecraftServer server) {
            return false;
        }

        @Override
        public void fell(MinecraftServer server, FieldForce.Unit unit, boolean killed) {
            long day = WorldClock.day(server);
            now = now.fell(unit.squad(), killed, day, day + HURT);
            Hideouts.change(server, hideout.id(), h -> h.with(h.roster().fell(unit.squad(), killed, day, day + HURT)));
        }

        @Override
        public Optional<Squad> squad(UUID squad) {
            return began.stack(squad);
        }

        @Override
        public String from(MinecraftServer server) {
            return hideout.name();
        }

        @Override
        public Optional<Squad> captured(MinecraftServer server, UUID squad, int n) {
            long day = WorldClock.day(server);
            Squad s = now.stack(squad).orElse(null);
            int went = s == null ? 0 : Math.min(n, s.stillHurt(day).size());
            if (went <= 0) return Optional.empty();
            now = now.captured(squad, went, day);
            Hideouts.change(server, hideout.id(), h -> h.with(h.roster().captured(squad, went, day)));
            Garrisons.look(server, body);
            return Optional.of(new Squad(UUID.randomUUID(), s.rank(), s.troop(), went, List.of(), s.species(), s.home(), 0, 0));
        }

        @Override
        public void learnt(MinecraftServer server, UUID squad, double xp, double worth) {}

        @Override
        public void fought(MinecraftServer server, Armies.Outcome how, double pride) {
            asked.get().remove(player);
            if (how == Armies.Outcome.LOST || now.fit(WorldClock.day(server)) == 0) cleared(server, hideout.id(), player, town);
            else {
                Hideouts.kept(hideout.id());
                ServerPlayer p = server.getPlayerList().getPlayer(player);
                if (p != null) Notify.news(p, Notify.Tone.NOTE, "civ.hideout.kept", hideout.name());
            }
        }
    }

    // ---- when it falls ----------------------------------------------------------------------------------------------

    /** The crates they had lie at their fire, the chest goes to the town's fund, and the two cities on that road are glad of it. */
    private static void cleared(MinecraftServer server, UUID id, UUID player, UUID town) {
        Hideout h = Hideouts.fallen(server, id).orElse(null);
        if (h == null) return;
        RivalCities.level(server, h.dim()).ifPresent(level -> {
            BlockPos at = Hideouts.middle(level, h);
            h.stash().forEach((item, crates) -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.tryParse(item)).ifPresent(i -> {
                for (int n = 0; n < crates; n++) Block.popResource(level, at, new ItemStack(i, TradeRoute.CRATE));
            }));
        });
        int chest = CivTuning.money(HideoutRules.chest(h.level()));
        Money.earnFund(server, town, chest, MoneyRules.LOOT);
        List<String> glad = new ArrayList<>();
        for (UUID c : List.of(h.a(), h.b())) {
            RivalCity city = RivalCityData.get(server).get(c).filter(x -> RivalCityData.get(server).onMap(x) && RivalActs.free(server, c)).orElse(null);
            if (city == null) continue;
            RivalCities.warm(server, c, town, HideoutRules.THANKS, "you cleared out robbers on its road");
            glad.add(city.name());
        }
        Town t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(town).orElse(null);
        if (t == null) return;
        var members = RivalCities.members(server, t);
        ServerPlayer by = server.getPlayerList().getPlayer(player);
        dev.primordia.neoforge.civ.rival.Troubles.cleared(server, h, t, by == null ? t.name() : by.getGameProfile().getName());
        Notify.newsAll(server, members, Notify.Tone.NEWS, "civ.hideout.cleared", h.name(), Money.text(chest));
        if (glad.size() == 2) Notify.newsAll(server, members, Notify.Tone.NOTE, "civ.hideout.glad", glad.get(0), glad.get(1), HideoutRules.QUIET);
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null && h.crates() > 0) Notify.bar(p, Notify.Tone.NOTE, "civ.hideout.found", h.crates());
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** Who offers to fight a player alone now. */
    public static Optional<Integer> forTestsAsked(ServerPlayer p) {
        return Optional.ofNullable(asked.get().get(p.getUUID())).map(Asked::speaker);
    }
}
