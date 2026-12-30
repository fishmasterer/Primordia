package dev.primordia.neoforge.tribe;

import dev.primordia.core.civ.rival.VillageRules;
import dev.primordia.core.tribe.RivalChiefTalk;
import dev.primordia.core.tribe.RivalChiefTalk.Reply;
import dev.primordia.core.tribe.RivalRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.CityTalkPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Talking with a rival tribe's chief on the talk screen a city's chief uses (Sky, 25 Dec 2026: "expand on the
 * dialogue between player and tribes, especially the chief"). Greeting the chief opens it: the chief speaks by mood
 * in its tribe's voice and brings up what the player's tribe last did to it ({@link ChiefMemory}). The player can ask
 * who its tribe is and what it wants, give the food in hand, start a song with the instrument in hand, demand tribute
 * with the Chief's Staff out, or leave. Each does just what the same thing does at the rival's Totem; the words are
 * in {@link RivalChiefTalk}.
 */
public final class RivalChiefScreen {
    private RivalChiefScreen() {}

    /** Every button here starts with this, so {@code CityTalk.act} can hand it on. A trailing "!" closes the screen. */
    static final String PREFIX = "rc:";
    static final String WHO = PREFIX + "who", WANT = PREFIX + "want", GIFT = PREFIX + "gift", PLAY = PREFIX + "play" + CityTalkPayload.CLOSES,
            DEMAND = PREFIX + "demand", BYE = PREFIX + "bye" + CityTalkPayload.CLOSES, RECRUITS = PREFIX + "recruits", RAID = PREFIX + "raid" + CityTalkPayload.CLOSES;

    /**
     * More choices on a rival chief's screen from elsewhere, such as a trade pact: {@code actions} adds buttons (ids
     * starting with {@link #PREFIX}) above Leave; {@code act} handles a press and returns the chief's answer to show,
     * or empty if the id isn't its own. The screen refreshes after a press either way.
     */
    public interface Choice {
        List<CityTalkPayload.Action> actions(ServerPlayer p, RivalTribe r);

        Optional<String> act(ServerPlayer p, RivalTribe r, String action);

        /** What the chief adds to its greeting about this, or empty. Not asked of a won tribe's chief or a hostile one. */
        default Optional<String> greeting(ServerPlayer p, RivalTribe r) {
            return Optional.empty();
        }
    }

    private static final List<Choice> CHOICES = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Adds a {@link Choice} to every rival chief's screen. Call once, at startup. */
    public static void add(Choice c) {
        CHOICES.add(c);
    }

    /** The chief greeted: its greeting, and what it remembers. */
    public static void open(ServerPlayer p, Entity chief, RivalTribe r) {
        RivalRules.Mood mood = mood(p, r);
        long salt = p.getRandom().nextInt(1 << 16);
        String said = RivalChiefTalk.greet(r.name(), r.personality().fixed(), mood, r.won(), salt);
        if (!r.won()) {
            Optional<RivalChiefTalk.Deed> seen = ChiefMemory.recall(p.server, r.id());
            if (seen.isPresent()) said += " " + RivalChiefTalk.remember(r.name(), r.personality(), seen.get(), salt + 3);
            if (mood != RivalRules.Mood.HOSTILE)
                for (Choice c : CHOICES) said += c.greeting(p, r).map(g -> " " + g).orElse("");
        }
        show(p, chief, r, said, List.of());
    }

    /** A button pressed on a rival chief's screen. Returns whether it was one of ours. */
    public static boolean act(ServerPlayer p, Entity e, String action) {
        if (!action.startsWith(PREFIX)) return false;
        if (!RivalCamps.isChief(e)) return true;
        Optional<RivalTribe> found = RivalCamps.rivalOf(e).flatMap(id -> RivalSavedData.get(p.server).get(id));
        if (found.isEmpty()) return true;
        RivalTribe r = found.get();
        RivalRules.Mood mood = mood(p, r);
        long salt = p.getRandom().nextInt(1 << 16);
        boolean talks = r.won() || mood != RivalRules.Mood.HOSTILE;
        boolean deals = !r.won() && Rivals.mayDeal(p, r);
        ItemStack held = p.getMainHandItem();
        switch (action) {
            case WHO -> {
                if (!talks) break;
                List<String> l = RivalChiefTalk.who(r.name(), r.personality(), r.hiddenKnown(), r.members(), salt);
                show(p, e, r, l.get(0), l.subList(1, l.size()));
                return true;
            }
            case WANT -> {
                if (!talks || r.won()) break;
                List<String> l = RivalChiefTalk.wants(r.name(), instruments(r), ask(p, r), salt);
                if (l.isEmpty()) break;
                show(p, e, r, l.get(0), l.subList(1, l.size()));
                return true;
            }
            case GIFT -> {
                if (!deals) break;
                Optional<RivalRules.GiftTaken> taken = Rivals.feed(p, r, held, e.blockPosition());
                Reply reply = taken.map(t -> switch (t) {
                    case COUNTS -> Reply.GIFT_TAKEN;
                    case CAPPED -> Reply.GIFT_CAPPED;
                    case TOO_MANY -> Reply.GIFT_FULL;
                }).orElse(Reply.NOT_FOOD);
                answer(p, e, r, reply);
                return true;
            }
            case PLAY -> {
                if (deals && talks && RivalMusic.instrumentOf(held) != null) RivalMusic.offer(p, r, held);
                return true;
            }
            case DEMAND -> {
                if (!deals || !held.is(TribeTools.CHIEF_STAFF.get())) break;
                Optional<Reply> reply = Rivals.demand(p, r);
                if (reply.isPresent()) {
                    answer(p, e, r, reply.get());
                    return true;
                }
                break;
            }
            case RECRUITS -> {
                if (!talks) break;
                dev.primordia.neoforge.civ.war.Recruits.openTribe(p, r, e);
                return true;
            }
            case RAID -> {
                VillageRaids.start(p, r);
                return true;
            }
            case BYE -> {
                String line = RivalChiefTalk.reply(r.name(), r.personality().fixed(), Reply.BYE, mood);
                p.displayClientMessage(Component.literal(title(r) + ": \u201C" + line + "\u201D"), true);
                return true;
            }
            default -> {
                for (Choice c : CHOICES) {
                    Optional<String> said = c.act(p, r, action);
                    if (said.isPresent()) {
                        RivalTribe now = RivalSavedData.get(p.server).get(r.id()).orElse(r);
                        show(p, e, now, said.get(), List.of());
                        return true;
                    }
                }
            }
        }
        open(p, e, RivalSavedData.get(p.server).get(r.id()).orElse(r));
        return true;
    }

    /** The screen after the chief answered something, with the tribe as it is now. */
    private static void answer(ServerPlayer p, Entity e, RivalTribe before, Reply reply) {
        RivalTribe r = RivalSavedData.get(p.server).get(before.id()).orElse(before);
        show(p, e, r, RivalChiefTalk.reply(r.name(), r.personality().fixed(), reply, mood(p, r)), List.of());
    }

    private static void show(ServerPlayer p, Entity chief, RivalTribe r, String said, List<String> more) {
        RivalRules.Mood mood = mood(p, r);
        boolean won = r.won();
        boolean talks = won || mood != RivalRules.Mood.HOSTILE;
        boolean deals = !won && Rivals.mayDeal(p, r);
        List<Component> notes = new ArrayList<>();
        for (String m : more) notes.add(Component.literal("\u201C" + m + "\u201D"));
        dev.primordia.core.civ.rival.RivalCity city = Villages.city(p.server, r.id()).orElse(null);
        if (won) notes.add(Component.literal("The " + r.name() + " follow your tribe."));
        else if (city != null) {
            notes.add(Notify.text("tribe.villages.answers_to", r.name(), city.name()).withStyle(ChatFormatting.GRAY));
            notes.add(Villages.gives(p.server, r) ? Notify.text("tribe.villages.brings", Villages.good(p.server, r.id()).map(dev.primordia.neoforge.civ.rival.RivalCityWorld::itemName).orElse("")).withStyle(ChatFormatting.GRAY)
                    : Notify.text("tribe.villages.nothing").withStyle(ChatFormatting.GRAY));
            int mends = Villages.mends(p.server, r.id());
            if (mends > 0) notes.add(Notify.text("tribe.villages.mends", mends).withStyle(ChatFormatting.GRAY));
            else notes.add(Notify.text(r.size() >= VillageRules.MOST ? "tribe.villages.size.full" : "tribe.villages.size." + VillageRules.level(r.size())).withStyle(ChatFormatting.GRAY));
        }
        else {
            notes.add(Component.literal("The " + r.name() + " are " + mood.name().toLowerCase(Locale.ROOT) + " towards you.").withStyle(ChatFormatting.GRAY));
            if (deals) notes.add(Component.literal("Gifts it will take before a song or another deed: " + Rivals.giftsLeft(p.server, r) + ".").withStyle(ChatFormatting.GRAY));
            else notes.add(Component.literal("Only the chief of the " + owner(p, r) + " can deal with them.").withStyle(ChatFormatting.GRAY));
        }

        String quiet = "It won't talk while it wants you gone.", noDeal = "Only the chief of the " + owner(p, r) + " can do this.";
        ItemStack held = p.getMainHandItem();
        List<CityTalkPayload.Action> acts = new ArrayList<>();
        acts.add(act(WHO, "Who are you?", "Ask about its tribe.", talks ? null : quiet));
        boolean town = dev.primordia.neoforge.civ.rival.RivalCities.townOf(p.server, p.getUUID()).isPresent();
        if (town) acts.add(act(RECRUITS, Notify.text("civ.recruits.ask").getString(), Notify.text("civ.recruits.ask.tribe", r.name()).getString(), talks ? null : quiet));
        if (!won && city == null) { // a city's tribe is dealt with through its city
            acts.add(act(WANT, "What you want?", "What it wants carried today, and the songs it listens to.", talks ? null : quiet));
            boolean food = held.get(DataComponents.FOOD) != null;
            acts.add(act(GIFT, "Give food", "Hand over one " + held.getHoverName().getString() + ". Gift Bundles go on its Totem.",
                    !deals ? noDeal : !food ? "Hold food in your hand to give it." : Rivals.giftsLeft(p.server, r) == 0 ? "Its belly is full. Play for them first." : null));
            boolean instrument = RivalMusic.instrumentOf(held) != null;
            String songs = String.join(", ", instruments(r));
            acts.add(act(PLAY, "Play for them", "Start a performance. Play each instrument the chief calls for.",
                    !deals ? noDeal : !talks ? quiet : !instrument ? "Hold an instrument they listen to" + (songs.isEmpty() ? "." : ": " + songs + ".") : null));
            acts.add(act(DEMAND, "Demand tribute", "Food without a fight if your tribe outclasses theirs. They take it badly either way. Once a day.",
                    !deals ? noDeal : !held.is(TribeTools.CHIEF_STAFF.get()) ? "Hold the Chief's Staff out to demand tribute." : null));
        }
        if (town && city != null) acts.add(act(RAID, Notify.text("tribe.raid.ask").getString(), Notify.text("tribe.raid.ask.tip", city.name(), VillageRules.MENDS).getString(),
                VillageRaids.refusal(p, r).map(Component::getString).orElse(null)));
        for (Choice c : CHOICES) acts.addAll(c.actions(p, r));
        acts.add(act(BYE, "Leave", "Say goodbye.", null));

        CityTalkPayload talk = new CityTalkPayload(chief.getId(), r.id().toString(), Component.literal(title(r)), Component.literal(said), notes, acts);
        if (!Net.send(p, talk)) { // a client without the screen: the old card
            Notify.Readout card = Notify.readout("totem", talk.title());
            card.line(Component.literal("\u201C" + said + "\u201D"));
            for (Component n : notes) card.line(n.copy().withStyle(ChatFormatting.GRAY));
            card.send(p);
        }
    }

    /** What one of the rival's other members says when greeted: a short line by its tribe's mood, on a card of its own. */
    public static void memberTalk(ServerPlayer p, Entity e) {
        Optional<RivalTribe> found = RivalCamps.rivalOf(e).flatMap(id -> RivalSavedData.get(p.server).get(id));
        if (found.isEmpty()) return;
        RivalTribe r = found.get();
        String line = RivalChiefTalk.member(mood(p, r), r.won(), p.getRandom().nextInt(1 << 16));
        Notify.readout("totem", Component.literal(r.name())).line(Component.literal("\u201C" + line + "\u201D")).send(p);
    }

    private static CityTalkPayload.Action act(String id, String label, String hint, String no) {
        return new CityTalkPayload.Action(id, label, no == null ? hint : no, no == null);
    }

    private static RivalRules.Mood mood(ServerPlayer p, RivalTribe r) {
        return RivalRules.mood(Rivals.meter(p.server, r));
    }

    private static String title(RivalTribe r) {
        return "Chief of the " + r.name();
    }

    private static List<String> instruments(RivalTribe r) {
        List<String> out = new ArrayList<>();
        if (!r.won()) for (var i : r.wantedInstruments()) out.add(i.title);
        return out;
    }

    private static String ask(ServerPlayer p, RivalTribe r) {
        return r.won() ? "" : r.askToday(WorldClock.day(p.server)).name().toLowerCase(Locale.ROOT);
    }

    /** The player tribe this rival neighbours. */
    private static String owner(ServerPlayer p, RivalTribe r) {
        return TribeSavedData.get(p.server).get(r.tribe()).map(t -> t.name()).orElse("tribe next door");
    }
}
