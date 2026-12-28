package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityMissions;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CityTroubles;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.Voice;
import dev.primordia.core.civ.rival.VoiceJobs;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.neoforge.civ.war.PartyGoods;
import dev.primordia.neoforge.civ.SellBack;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Recruits;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.Where;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The people who speak for a rival city, as somebody a town knows: each has a name, an opinion of the town of their own and a job for it
 * now and then ({@link VoiceJobs}, docs/city-folk.md). The market keeper is met at the stall, the captain and the priest at their work
 * ({@link CityFolk}). What they think decides which of their troops they offer ({@link Recruits}).
 */
public final class CityVoices {
    private CityVoices() {}

    public static final String GIVE = "voice:give", TAKE = "voice:take", HAND = "voice:hand";

    // ---- who they are ---------------------------------------------------------------------------------------------------

    public static String name(MinecraftServer server, RivalCity c, Voice.Role r) {
        return Recruits.name(server, c, r.id());
    }

    /** Their name and what they are: "Miko, captain of Wyrreach". */
    static Component title(MinecraftServer server, RivalCity c, Voice.Role r) {
        return Notify.text("civ.voices.title." + r.id(), name(server, c, r), c.name());
    }

    private static Optional<CityStanding> standing(MinecraftServer server, UUID city, UUID town) {
        return RivalCityData.get(server).existing(city, town);
    }

    public static int lean(MinecraftServer server, UUID city, UUID town, Voice.Role r) {
        return standing(server, city, town).map(s -> Voice.lean(s, r)).orElse(0);
    }

    /** What one of them thinks of a town: what their city does, what they make of its name ({@link TownNames}), and what it did for them. */
    public static int opinion(MinecraftServer server, RivalCity c, Town t, Voice.Role r) {
        int relation = Math.max(-100, Math.min(100, RivalCities.relation(server, c, t) + TownNames.moves(server, c, t, r)));
        return standing(server, c.id(), t.id()).map(s -> Voice.opinion(s, r, relation)).orElse(relation);
    }

    /** Moves what one of them thinks of a town, apart from their city. */
    static void lean(MinecraftServer server, UUID city, UUID town, Voice.Role r, int by) {
        RivalCities.putProgress(server, city, town, Voice.ROUTE, r.id(), VoiceJobs.leaned(lean(server, city, town, r), by));
    }

    private static int get(MinecraftServer server, UUID city, UUID town, String key) {
        return RivalCities.progress(server, city, town, VoiceJobs.ROUTE, key);
    }

    private static void put(MinecraftServer server, UUID city, UUID town, String key, int value) {
        RivalCities.putProgress(server, city, town, VoiceJobs.ROUTE, key, value);
    }

    /** How often a town has helped one of them. */
    static int times(MinecraftServer server, RivalCity c, Town t, Voice.Role r) {
        return get(server, c.id(), t.id(), VoiceJobs.times(r));
    }

    // ---- their jobs -----------------------------------------------------------------------------------------------------

    private static long window(MinecraftServer server, Town t) {
        return CityMissions.window(TownSavedData.get(server).onlineDays(t.id()));
    }

    /** What one of them asks of a town now, if anything. A message the town already carries stays the job until it is there. */
    public static Optional<VoiceJobs.Job> job(MinecraftServer server, RivalCity c, Town t, Voice.Role r) {
        if (!VoiceJobs.asks(r) || !CityRequests.deals(server, c, t)) return Optional.empty();
        if (carries(server, c, t, r).isPresent()) return Optional.of(new VoiceJobs.Job(VoiceJobs.Kind.WORD, "", 0));
        long window = window(server, t);
        if (get(server, c.id(), t.id(), VoiceJobs.done(r)) == window + 1) return Optional.empty();
        return VoiceJobs.job(c.id(), r, window, c.wants(), addressee(server, c, t).isPresent());
    }

    /** The city a message of theirs is on its way to with this town, if one is. */
    public static Optional<RivalCity> carries(MinecraftServer server, RivalCity c, Town t, Voice.Role r) {
        RivalCityData data = RivalCityData.get(server);
        List<UUID> atlas = data.atlas(t.id());
        int to = get(server, c.id(), t.id(), VoiceJobs.to(r));
        return to <= 0 || to > atlas.size() ? Optional.empty() : data.get(atlas.get(to - 1)).filter(RivalCity::placed);
    }

    /** Where somebody here would send a message: the nearest city the town has met and that deals with it. */
    private static Optional<RivalCity> addressee(MinecraftServer server, RivalCity c, Town t) {
        RivalCityData data = RivalCityData.get(server);
        return data.atlas(t.id()).stream().filter(id -> !id.equals(c.id()) && data.existing(id, t.id()).map(CityStanding::met).orElse(false)).flatMap(id -> data.get(id).stream())
                .filter(o -> o.placed() && o.dim().equals(c.dim()) && CityRequests.deals(server, o, t)).min(Comparator.comparingDouble(o -> Math.hypot(o.x() - c.x(), o.z() - c.z())));
    }

    private static int pay(MinecraftServer server) {
        return SellBack.difficulty(server).pays(CityMissions.now().whole("pay_voice"));
    }

    /** How many of what is asked for the player has at hand, with their party beside them. Hands {@code take} of it over, if that isn't 0. */
    private static int carried(ServerPlayer p, VoiceJobs.Job j, int take) {
        java.util.function.Predicate<ItemStack> is = s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(j.item());
        if (take > 0) PartyGoods.spend(p, is, take);
        return PartyGoods.count(p, is);
    }

    /** What one of them has to say of themselves on their page: what they remember, and their job with its button. */
    static void page(ServerPlayer p, RivalCity c, Town t, Voice.Role r, List<Component> notes, List<CityTalkPayload.Action> acts) {
        MinecraftServer server = p.server;
        TownNames.admires(c, r).ifPresent(notes::add);
        int times = times(server, c, t, r);
        if (times > 0) notes.add(times == 1 ? Notify.text("civ.voices.helped_once", t.name()) : Notify.text("civ.voices.helped", t.name(), times));
        Optional<CityTroubles.Trouble> trouble = Troubles.asked(server, c, t, r);
        trouble.ifPresent(x -> Troubles.page(p, c, t, x, notes, acts));
        Optional<VoiceJobs.Job> job = job(server, c, t, r);
        if (job.isEmpty() || trouble.isPresent() && carries(server, c, t, r).isEmpty()) return; // what is wrong comes before any favour
        VoiceJobs.Job j = job.get();
        Component reward = Notify.text("civ.voices.reward", Money.text(pay(server)), CityMissions.now().whole("voice_lean"), name(server, c, r));
        if (j.kind() == VoiceJobs.Kind.BRING) {
            String item = RivalCityWorld.itemName(j.item());
            int have = carried(p, j, 0);
            notes.add(Notify.text("civ.voices.bring." + r.id(), j.count(), item));
            acts.add(new CityTalkPayload.Action(GIVE, Notify.text("civ.folk_talk.give", j.count(), item).getString(), (have >= j.count() ? reward : Notify.text("civ.folk_talk.give.short", have)).getString(), have >= j.count()));
            return;
        }
        Optional<RivalCity> on = carries(server, c, t, r);
        RivalCity to = on.or(() -> addressee(server, c, t)).orElse(null);
        if (to == null) return;
        notes.add(Notify.text(on.isPresent() ? "civ.voices.word.carried" : "civ.voices.word", name(server, to, Voice.Role.KEEPER), to.name(), Where.describe(p, to.dim(), to.x(), to.y(), to.z())));
        if (on.isEmpty()) acts.add(new CityTalkPayload.Action(TAKE, Notify.text("civ.voices.take").getString(), reward.getString(), true));
    }

    /** A message from elsewhere that this player's town has for the market keeper here. */
    private record Letter(RivalCity from, Voice.Role by) {}

    private static Optional<Letter> letter(MinecraftServer server, RivalCity c, Town t) {
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.atlas(t.id())) {
            RivalCity from = data.get(id).orElse(null);
            if (from == null || id.equals(c.id())) continue;
            for (Voice.Role r : Voice.Role.values()) if (carries(server, from, t, r).filter(o -> o.id().equals(c.id())).isPresent()) return Optional.of(new Letter(from, r));
        }
        return Optional.empty();
    }

    /** The button to hand a message over, on a market keeper's page. */
    static void letters(ServerPlayer p, RivalCity c, Town t, List<CityTalkPayload.Action> acts) {
        letter(p.server, c, t).ifPresent(l -> acts.add(new CityTalkPayload.Action(HAND, Notify.text("civ.voices.hand").getString(),
                Notify.text("civ.voices.hand.does", name(p.server, l.from(), l.by()), l.from().name()).getString(), true)));
    }

    /** The people here, but for {@code but}, who have a job for the town: one line for each. */
    static List<Component> asking(MinecraftServer server, RivalCity c, Town t, Optional<Voice.Role> but) {
        List<Component> out = new ArrayList<>();
        for (Voice.Role r : Voice.Role.values())
            if (but.filter(r::equals).isEmpty()) if (Troubles.asked(server, c, t, r).isPresent()) out.add(Notify.text("civ.voices.has_trouble", title(server, c, r)));
            else if (job(server, c, t, r).isPresent() && carries(server, c, t, r).isEmpty()) out.add(Notify.text("civ.voices.has_job", title(server, c, r)));
        return out;
    }

    /** One of the buttons above, pressed at {@code r}, or at a door's keeper if there is none. What they say to it; empty if it could not be done. */
    static Optional<Component> act(ServerPlayer p, RivalCity c, Town t, Optional<Voice.Role> r, String action) {
        MinecraftServer server = p.server;
        if (action.equals(HAND)) {
            Letter l = letter(server, c, t).orElse(null);
            if (l == null) return Optional.empty();
            put(server, l.from().id(), t.id(), VoiceJobs.to(l.by()), 0);
            lean(server, c.id(), t.id(), Voice.Role.KEEPER, CityMissions.now().whole("voice_letter"));
            done(p, l.from(), t, l.by());
            return Optional.of(Notify.text("civ.voices.hand.said", name(server, l.from(), l.by())));
        }
        CityTroubles.Trouble trouble = r.flatMap(x -> Troubles.asked(server, c, t, x)).orElse(null);
        if (action.equals(Troubles.GIVE)) return trouble == null ? Optional.empty() : Troubles.give(p, c, t, trouble);
        VoiceJobs.Job j = r.flatMap(x -> job(server, c, t, x)).orElse(null);
        if (j == null) return Optional.empty();
        if (action.equals(GIVE) && j.kind() == VoiceJobs.Kind.BRING && carried(p, j, 0) >= j.count()) {
            carried(p, j, j.count());
            done(p, c, t, r.get());
            return Optional.of(Notify.text("civ.voices.give.said", t.name()));
        }
        if (action.equals(TAKE) && j.kind() == VoiceJobs.Kind.WORD && carries(server, c, t, r.get()).isEmpty()) {
            RivalCity to = addressee(server, c, t).orElse(null);
            if (to == null) return Optional.empty();
            put(server, c.id(), t.id(), VoiceJobs.to(r.get()), RivalCityData.get(server).atlas(t.id()).indexOf(to.id()) + 1);
            return Optional.of(Notify.text("civ.voices.take.said", to.name()));
        }
        return Optional.empty();
    }

    /** One of them remembers a town that helped them, and thinks better of it. */
    static void helped(MinecraftServer server, RivalCity c, Town t, Voice.Role r) {
        put(server, c.id(), t.id(), VoiceJobs.times(r), times(server, c, t, r) + 1);
        lean(server, c.id(), t.id(), r, CityMissions.now().whole("voice_lean"));
    }

    /** Shows who could be sent about the trouble of whoever is spoken to, for a press of {@link Troubles#HERO}. False if it was another button. */
    static boolean askHero(ServerPlayer p, RivalCity c, Town t, Optional<Voice.Role> r, String action) {
        if (!action.equals(Troubles.HERO)) return false;
        r.flatMap(x -> Troubles.asked(p.server, c, t, x)).ifPresent(x -> Troubles.askHero(p, c, x));
        return true;
    }

    /** One of them was helped: the town's fund is paid, they think better of it, and their city a little. */
    private static void done(ServerPlayer p, RivalCity c, Town t, Voice.Role r) {
        MinecraftServer server = p.server;
        put(server, c.id(), t.id(), VoiceJobs.done(r), (int) window(server, t) + 1);
        helped(server, c, t, r);
        int by = CityMissions.now().whole("voice_lean"), pay = pay(server);
        Money.earnFund(server, t.id(), pay, MoneyRules.MISSION);
        p.level().playSound(null, p.blockPosition(), PrimordiaSounds.CITY_AGREES.get(), SoundSource.NEUTRAL, 0.7f, 1);
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.voices.done", p.getGameProfile().getName(), title(server, c, r), Money.text(pay), by);
    }
}
