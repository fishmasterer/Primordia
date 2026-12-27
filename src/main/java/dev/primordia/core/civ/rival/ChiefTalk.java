package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a rival city's chief says when a player uses it (0.24.6 playtest: "do the chiefs not talk?", then "the chief
 * sounds like it has no personality, can't it respond based on the personality of the city?"). Every line is in
 * the voice of the city's trait: a Martial chief is blunt and measures you by strength, a Merchant chief talks
 * profit, a Devout one speaks of the temple and the songs, a Builder one is proud of its stones, a Hermit one is
 * curt and wants you gone. The greeting follows where your town stands; then what the city values (how to win it),
 * then what it is short of, each picked from a few variants so a second visit doesn't repeat the first. A won city's
 * chief speaks as yours, still in its own voice.
 */
public final class ChiefTalk {
    private ChiefTalk() {}

    /** Relation tiers: at or below {@link #HOSTILE} the chief is hostile, from {@link #WARM} warm, from {@link #CLOSE} close. */
    public static final int HOSTILE = -50, WARM = 40, CLOSE = 75;

    public enum Mood { HOSTILE, COLD, NEUTRAL, WARM, CLOSE }

    public static Mood mood(RivalTrait trait, int relation, boolean attacked) {
        if (attacked || relation <= HOSTILE) return Mood.HOSTILE;
        if (relation < trait.routeOpensAt()) return Mood.COLD;
        if (relation >= CLOSE) return Mood.CLOSE;
        if (relation >= WARM) return Mood.WARM;
        return Mood.NEUTRAL;
    }

    /**
     * The chief's lines. {@code town} is the speaker's town, or null for a player with none; {@code want} an item
     * name the city is short of, or null; {@code salt} picks among the variants (the day and the visit).
     */
    public static List<String> lines(String city, RivalTrait trait, String town, Optional<HeldKind> held, int relation,
                                     boolean attacked, String want, long salt) {
        List<String> out = new ArrayList<>();
        if (town == null) {
            out.add(fill(pick(STRANGER[trait.ordinal()], salt), city, "", ""));
            out.add(advice(trait, city, salt));
            return out;
        }
        if (held.isPresent()) {
            out.add(fill(pick(HELD[trait.ordinal()], salt), city, town, held.get().how));
            if (want != null) out.add(fill(pick(WANT[trait.ordinal()], salt + 1), city, town, want));
            return out;
        }
        Mood m = mood(trait, relation, attacked);
        out.add(fill(pick(GREET[trait.ordinal()][m.ordinal()], salt), city, town, ""));
        out.add(advice(trait, city, salt + 1));
        if (want != null && m != Mood.HOSTILE) out.add(fill(pick(WANT[trait.ordinal()], salt + 2), city, town, want));
        return out;
    }

    /** What this city values, in its chief's words: the way to win it. */
    public static String advice(RivalTrait trait, String city, long salt) {
        return fill(pick(ADVICE[trait.ordinal()], salt), city, "", "");
    }

    static String pick(String[] options, long salt) {
        return options[(int) Math.floorMod(salt, (long) options.length)];
    }

    /** {c} the city, {t} your town, {x} the extra (an item, or how the city was won). */
    static String fill(String line, String city, String town, String extra) {
        return line.replace("{c}", city).replace("{t}", town).replace("{x}", extra);
    }

    // Indexed by RivalTrait order: MARTIAL, MERCHANT, DEVOUT, BUILDER, HERMIT; then by Mood.
    static final String[][][] GREET = {
            { // MARTIAL: blunt, measures everyone by strength
                    {"You dare walk into {c} after what {t} did? Keep your hands where my guards can see them.",
                            "{t}. I remember the name. So do my soldiers. Say your piece and go."},
                    {"{t} has sent no one worth fighting and no one worth feasting. Which are you?",
                            "Hm. Someone from {t}. I've heard nothing of your strength, so I think little of it."},
                    {"Stand straight, traveller from {t}. In {c} we judge a town by its spine.",
                            "{t}, is it? Not weak, not proven either. We'll see."},
                    {"Ha! {t}'s people stand tall. {c} respects that. Sit, there's meat on the fire.",
                            "A friend from {t}. My captains speak well of your lot. Not often they do."},
                    {"{t}! Shield-kin in all but name. When the next war horn sounds, {c} stands at your side.",
                            "There's little left to prove between {c} and {t}. One more good fight and we march as one."}},
            { // MERCHANT: everything is a deal
                    {"{t} costs us money every day this feud runs. Bad business, friend. Very bad business.",
                            "After what {t} did? Our ledgers have your name in red ink. Thick red ink."},
                    {"{t}? No route, no deals, no profit. You're just a customer who hasn't bought anything.",
                            "Welcome to {c}. Prices are high for strangers from {t}. Prices are always high for strangers."},
                    {"Ah, a buyer from {t}! Or a seller? Either way, {c} is open for business.",
                            "{t}, {t}... I've seen the name on a crate or two. Let's see it on a few more."},
                    {"My favourite customers, from {t}! The market likes you, and so do I.",
                            "{t}'s crates arrive on time and full. In {c}, that's practically love."},
                    {"Partner! Well, nearly. {c} and {t} could own every road from here to the sea.",
                            "{t}'s coin and {c}'s market, that's a fortune waiting to happen. Shall we sign?"}},
            { // DEVOUT: the temple, the songs, the faithful
                    {"The temple bell tolls for what {t} did here. I can't bless you, traveller.",
                            "Our priests speak of {t} in their warnings now. Walk carefully in {c}."},
                    {"{t}'s people don't sing at our temple. We don't know you, and the faithful know us.",
                            "Peace be on you, stranger from {t}. Peace is all {c} can offer you for now."},
                    {"Be welcome in {c}, child of {t}. The songs are sung at dusk; you may listen.",
                            "{t}. The elders have spoken your name once or twice, without anger. That's a start."},
                    {"The choir sang of {t} last festival. You are blessed in {c}, friend.",
                            "Light on your road, friend from {t}. The temple keeps a candle for your people."},
                    {"{t}'s voices have joined ours so often the priests call you kin. Soon, perhaps, you will be.",
                            "When {c} and {t} sing together, the temple shakes. One day we'll pray under one roof."}},
            { // BUILDER: proud of its stones, judges by what you've raised
                    {"You've knocked down more than you've built, {t}. {c} doesn't forget a cracked wall.",
                            "{t}, here? Mind you don't break anything. You people break things."},
                    {"What has {t} built that I should know of? Nothing, I thought. Look around, and learn.",
                            "Our walls are older than {t}'s name. Admire them, then be on your way."},
                    {"Welcome to {c}. Mind the new paving. Is {t} building anything worth seeing yet?",
                            "{t}. I hear you've raised a few houses. Mortar holding up?"},
                    {"{t}'s stone came in good and square last season. {c} built a tower with it. Come and look!",
                            "A friend from {t}! Our masons toast your quarries every evening."},
                    {"Half of {c}'s new wall is {t}'s stone. At this rate we'll share a skyline.",
                            "{c} and {t}, building side by side. Nothing would stand taller."}},
            { // HERMIT: curt, wants to be left alone
                    {"{t}. Leave. Now.",
                            "We remember {t}. Go back where you came from."},
                    {"We don't want visitors from {t}. Or anywhere. Please leave.",
                            "{c} keeps to itself. So should {t}."},
                    {"You're from {t}? Fine. Don't touch anything. Don't stay long.",
                            "Quiet, please. {c} isn't used to company, even from {t}."},
                    {"Oh, it's you, from {t}. You may stay a while. Quietly.",
                            "{t}'s folk are... tolerable. More than tolerable, some days."},
                    {"{t} is the only town {c} opens its gate for. Don't tell the others.",
                            "Sit by the fire, friend from {t}. You're the only guest we've ever wanted."}}};

    static final String[][] STRANGER = {
            {"No banner, no town? Then you've no strength behind you. Come back when you lead people.",
                    "{c} speaks to war leaders, not wanderers. Raise a town and we'll talk."},
            {"No town? No route, no deals. Come back with a town and a purse.",
                    "A traveller! Welcome to {c}. Found a town and you'll be my customer."},
            {"Welcome, wanderer. When you speak for a people, come to the temple and speak with me.",
                    "{c} blesses travellers. Found a town, and we may bless it too."},
            {"No town to your name yet? Build one, then come and see how it's really done.",
                    "Welcome to {c}. Take notes. You'll need them when you build your own."},
            {"You have no town and no business here.",
                    "Passing through? Keep passing."}};

    static final String[][] ADVICE = {
            {"Strength is the only coin I count. Prove yours in our colosseum, or at our gates.",
                    "Win our championship or lay siege to our walls. Either way, {c} will respect you."},
            {"Open a road to our market and we'll both grow rich. My keeper by the stall sets the terms.",
                    "Trade routes, Fairs, full crates. That's how you win a Merchant's heart."},
            {"Come and sing at our Song festival. Trade means little to my people.",
                    "Gifts to the temple and voices at the festival will win us. Not crates."},
            {"Bring stone and timber by the cartload, and Feasts for my masons.",
                    "Bulk materials, and a Feast now and then. That's how a Builder city is won."},
            {"Share a Feast with us, if you must share anything. Everything else counts half here.",
                    "A Feast, maybe. Anything else, we hardly notice."}};

    static final String[][] WANT = {
            {"My armourers are short of {x}. Bring some and I'll remember it.",
                    "We need {x} for the next campaign. {t} could earn some honour."},
            {"Our stalls are short of {x}. I'll pay well for it, very well.",
                    "{x} is selling like fresh bread. Bring a crate and we both profit."},
            {"The temple is in need of {x}. A gift would be remembered in our prayers.",
                    "{x} for the festival would please the elders."},
            {"We're short of {x} for the new hall. Bring some, and we'll carve your name on a stone.",
                    "{x}, that's what my masons are shouting for this week."},
            {"We're out of {x}. Leave some at the gate, if you must.",
                    "...{x}. We need {x}. Don't make a fuss about it."}};

    static final String[][] HELD = {
            {"{c} fights for {t} now ({x}). Point us at an enemy.",
                    "Your banner flies over {c}, {t}. My soldiers are yours ({x})."},
            {"{c} trades for {t} now ({x}). And business has never been better.",
                    "{t}'s city, {t}'s profit ({x}). What shall we sell?"},
            {"{c} prays for {t} now ({x}). The temple sings your name at dusk.",
                    "The faithful of {c} are {t}'s faithful ({x}). Bless you."},
            {"{c} builds for {t} now ({x}). Tell us what to raise next.",
                    "Every stone in {c} is {t}'s now ({x}). We'll keep them straight."},
            {"{c} answers to {t} now ({x}). Quietly, as always.",
                    "{t}'s, then ({x}). Just don't send too many visitors."}};

    // ---- dealings ---------------------------------------------------------------------------------------------------

    /** What a chief answers to a dealing ({@link CityDealings}). */
    public enum Reply { GIFT, KIND, HARD, PACT, BROKEN, HIRED, PAID, REFUSED, STOPPED, RESUMED,
        /** An offer of a pact turned down, and one it won't pay more for; its enemy's trade stopped as it asked, or not. */
        TURNED_DOWN, NO_MORE, CUT_OFF, KEPT_ON,
        /** What a town asks by its weight ({@link CityDemands}): tribute paid or not, trade with its enemy stopped, and being named its enemy. */
        PAYS, WONT_PAY, EMBARGO, NAMED,
        /** A trade agreement made ({@link TradePacts}), or turned down by the town. */
        TRADES, NO_TRADE,
        /** A city sold to the town at the table. */
        SOLD }

    /** The chief's answer in its city's voice. {@code other} is the city a pact or a raid is against, or "". */
    public static String reply(Reply r, RivalTrait trait, String city, String town, String other) {
        return fill(REPLY[trait.ordinal()][r.ordinal()], city, town, other);
    }

    // Indexed by RivalTrait order, then by Reply.
    static final String[][] REPLY = {
            { // MARTIAL
                    "A fair gift. {c} pays its debts, and this one I'll remember.",
                    "Plain words, well spoken. I'll tell my captains.",
                    "Say that again outside the walls. No? Then get out of my sight.",
                    "Then {x} has two enemies. Here is our share of the cost. We march.",
                    "So {t}'s word is worth nothing. I'll remember that longer than your coin.",
                    "Good pay for good work. {x} will hear our drums at dawn.",
                    "Wise. My soldiers will look the other way for a while.",
                    "No? Then sleep lightly, {t}.",
                    "Keep your carts home, then. We can feed ourselves.",
                    "Your carts may pass again. My guards will know them.",
                    "Then stay behind your walls. We'll march without you.",
                    "I offered a war, not a market. Forget I asked.",
                    "Good. {x} will feel that before it feels my spears.",
                    "You feed my enemy and look me in the eye? I'll remember.",
                    "Take it. One day I'll come and count it back.",
                    "Come and take it, then. My gate is that way.",
                    "No more carts for {x}. Let them eat their swords.",
                    "Good. I like an enemy who says it to my face.",
                    "Agreed. My guards will see your carts through our gates.",
                    "As you like. My soldiers eat with or without your carts.",
                    "{x} is yours. I took it once, and today I was paid for it. Hold it well."},
            { // MERCHANT
                    "Oh, that is handsome! Consider it entered on the good side of the ledger.",
                    "Flattery is free, and I'll take all you have.",
                    "Insults are bad for business, friend. Yours, mostly.",
                    "{x} has been undercutting us for years. Agreed, and here is our stake.",
                    "A broken contract! Everyone on the road will hear about {t}.",
                    "Paid in full, delivered at dawn. {x} won't enjoy it.",
                    "A pleasure. Your roads are safe with us for a while.",
                    "A poor choice. Trouble costs more than I asked.",
                    "No trade? Your loss as much as ours. The stall stays ready.",
                    "Open again! I kept your place at the market.",
                    "A pity. It was a good offer, and offers go stale.",
                    "More? No, no. The price was the price. Offer withdrawn.",
                    "{x}'s stalls will be very quiet. You're learning, {t}.",
                    "Business with {x} is bad business with us. Noted.",
                    "Everything has a price, even peace. There. Don't make it a habit.",
                    "For that sum I can hire soldiers. No.",
                    "{x} will find our stalls shut. You owe me a good season, {t}.",
                    "Then our books are closed to {t}, and others will hear why.",
                    "Signed! Your caravans and mine, {t}. This will be a good year.",
                    "No? You leave money on the table, friend. Ask me again some day.",
                    "Sold! I have never let go of anything as large as {x}. Mind its books."},
            { // DEVOUT
                    "The temple thanks you. We'll light a lamp for {t}.",
                    "Kind words are half a prayer. Go well.",
                    "I'll pray for your temper, and for {t}.",
                    "{x} has turned from the light. We stand with you, and give this for the cause.",
                    "You swore it before our altar. That can't be unsaid.",
                    "We'll go to {x} at dawn, and ask forgiveness after.",
                    "Peace on your house, then, for a while.",
                    "Then we leave {t} to its fate.",
                    "The road falls quiet. We will wait.",
                    "The bells will ring when your first crate comes in.",
                    "Then we carry it alone. May you never need the same.",
                    "A cause isn't haggled over. We'll say no more of it.",
                    "{x} will have quiet days to think in. You did right.",
                    "You break bread with {x}. We'll pray, but we won't forget.",
                    "Take it from the offering bowl, then. It was meant for the poor.",
                    "The temple's gold isn't yours to ask for. We won't give it.",
                    "We'll turn {x}'s carts away, and pray they learn from it.",
                    "You say it in the temple's own shade. So be it.",
                    "May every caravan between us come home. It is agreed.",
                    "Then we keep to our own roads. Go in peace.",
                    "{x} passes into your care. Its bells will ring for {t} from tomorrow."},
            { // BUILDER
                    "Solid. This will go into the new hall, with {t}'s name on it.",
                    "Good words, well laid. Thank you.",
                    "You knock things down even when you talk.",
                    "{x} has it coming. Agreed: our word, and our share.",
                    "A cracked promise is like a cracked wall. It never holds again.",
                    "We'll go at dawn. {x}'s stores will come in handy.",
                    "That will cover the repairs. We'll leave {t} standing.",
                    "Then mind your walls, {t}.",
                    "Fine. We'll work with what's in the yard.",
                    "Good. The masons were getting restless.",
                    "Shame. Two hands lift more than one.",
                    "No. That's all the stone in the yard. We'll leave it there.",
                    "Good. {x} can try building without your crates.",
                    "So your crates go on holding {x} up. I see where you stand.",
                    "There goes the new roof. Take it and leave us our walls.",
                    "Every stone here was carried by hand. You'll get none of it.",
                    "Not a plank more goes to {x}. We can use them here.",
                    "Then we build the wall higher. On your side first.",
                    "Good. I'll have the gate widened for your carts.",
                    "A pity. I had the road half planned.",
                    "Then {x} is {t}'s. We laid every stone of it, so don't let the roofs go."},
            { // HERMIT
                    "Hm. Leave it there. Thank you.",
                    "That was... nice. You can go now.",
                    "And there's the door.",
                    "{x} is too loud. Fine. Take this and don't make a speech.",
                    "This is why we don't talk to people.",
                    "At dawn. Then nobody speaks of it.",
                    "Good. We won't bother you. Don't bother us.",
                    "Suit yourself. We know where {t} is.",
                    "Quiet at last.",
                    "Fine. One cart at a time.",
                    "Fine. I didn't want to ask anyway.",
                    "No. This is why I don't ask for things.",
                    "Good. Now {x} knows how quiet feels.",
                    "Loud friends you keep. Go away.",
                    "Take it. Then forget the way here.",
                    "No. There's nothing here for you.",
                    "Fine. {x} was noisy anyway.",
                    "An enemy. Good. Enemies don't visit.",
                    "Caravans, then. As long as they leave again.",
                    "Good. Quieter that way.",
                    "Good. {x} was too many people. Now go and look after them."}};
}
