package dev.primordia.core.journal;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The journal's how-to pages: short, plain text for each system a new creature needs. Keys are written as
 * tokens such as {@code [key:stance]} so the screen can show whatever key the player has bound.
 */
public final class JournalGuide {
    private JournalGuide() {}

    /** One page: a title and short paragraphs. */
    public record Page(String id, String title, List<String> paragraphs) {
        public Page {
            paragraphs = List.copyOf(paragraphs);
        }
    }

    /** Key tokens the pages may use; each matches a Primordia key mapping. */
    public static final Set<String> KEYS = Set.of("journal", "stance", "ability1", "ability2", "ability3", "ability4", "display4",
            "sneak", "jump", "swaphands", "evade", "style", "orders", "party", "map", "power", "powerleft", "powerright", "powermore", "powerless", "seat", "inside", "dock", "mark", "hail", "look", "cut", "boost", "giveup", "team", "skills", "apex", "burrow", "testmenu");

    private static final Pattern TOKEN = Pattern.compile("\\[key:([a-z0-9]+)]");

    public static final List<Page> PAGES = List.of(
            new Page("start_here", "What this game is", List.of(
                    "You hatch as a small creature of your own and change it as you play, from the sea to the stars. The world is still Minecraft's: mining, crafting, farming and building all work as they always did.",
                    "There are five stages: Tide Pool, Creature, Tribe, Town and Space. Each has a goal, and reaching it opens the next. What you built and befriended stays with you.",
                    "The goals: grow up and crawl ashore. Reach evolution level 5 and face the apex. Win five rival tribes. Win the rival cities and raise the Unity Spire. Then rekindle the Kiln at the heart of the galaxy and wake five worlds round it.",
                    "There are three ways through every stage: peaceful (green), middle (blue) and aggressive (red). None is wrong and you can mix them. How you play gives you powers later on.",
                    "DNA is what you earn for doing things, in every stage. You spend it on new body parts, and later on founding a tribe and shaping bodies for its fighters and workers.",
                    "Not sure what to do? The line at the top of your screen is your next goal. The journal's You page shows it too, with a link to the lesson for it.")),
            new Page("first_day", "Your first day", List.of(
                    "Break grass until you have 2 seeds and make 2 sticks from a log. Craft them into a Nest, place it and right-click it to hatch. To begin in the sea it needs a pool of water within 12 blocks.",
                    "Beginning on land is the shorter start. The Tide Pool is optional: it lets your meals choose your mouth, and gives you swimming parts to bring ashore.",
                    "Eat. The icon by your hunger bar shows if your mouth takes plants, meat or both. Put spare food in the Nest by right-clicking it: that feeds the creatures who live there.",
                    "Meet the creatures nearby. Press [key:stance] close to one and answer what it asks for with [key:ability1], [key:ability2], [key:ability3] or [key:display4], and it becomes a friend that follows you.",
                    "With some DNA, right-click your Nest again to change your body. A better mouth, legs or horns make everything after it easier.",
                    "Monsters come out at night. Until you hatch nothing hunts you in the ship's light on the shore. After that, stay by your Nest with your friends, or shut yourself in as in any Minecraft world.")),
            new Page("keys", "Keys to know", List.of(
                    "[key:journal] opens this journal. [key:stance] changes what your keys do: fight, explore or social. In the Tide Pool it calls a mate. Tap [key:evade] to step aside from a blow, or hold it to brace.",
                    "Your moves are on six keys: [key:apex], [key:style], [key:ability4], and under them [key:ability1], [key:ability2], [key:ability3]. Hold [key:stance] for the Moves page, where you choose what goes where.",
                    "Hold [key:orders] for the order wheel: your pack, your kin, your guards or your army. Out of a fight you need a Bone Whistle in your hand. In a fight you don't, and a tap sends everyone at what you look at.",
                    "[key:team] opens the team menu, and in a town [key:party] your party. To sneak and use something means to hold [key:sneak] and right-click it.",
                    "Ships have keys of their own: Flying your ship and The galaxy map and warps say which.",
                    "You can change every key under Options, Controls, Primordia. If one does nothing, look for it in red there: something else is on the same key. With the Controlify mod they all work on a controller.")),
            new Page("screen", "What is on your screen", List.of(
                    "Top middle: your goals. From the Tribe stage on, the first line is what the stage is for and the gold line under it is your next step.",
                    "Top left: your pack, each with its health and the order it is on. A red one with a clock is down and needs help. Near your tribe its size and food show there too, and in a town its food, materials and money.",
                    "Left of the hotbar: your evolution level and your DNA. Right of it: your stance, then the moves you have now with their keys. A dark one is resting.",
                    "By the hunger bar: what you can eat, plants, meat or both. In a fight a bar over your health is your stamina, which stepping aside and bracing use up.",
                    "Look at a creature to see its name, how strong it is and how its kind feels about you. A boss has a second bar: fill it with hits and the boss falls over, open to you.",
                    "On other planets, marks over the hunger bar fill up while the air, heat, cold or dark is hurting you. Get back to your ship before they are full.")),
            new Page("stuck", "If you die or get stuck", List.of(
                    "If you die you wake at your Nest with the same body, level and DNA. Your items lie where you fell, as always in Minecraft. With a friend close by you go down first, and they can feed you to get you up.",
                    "Going hungry? Look at the icon by your hunger bar. A plant eater can graze by sneaking near a wild herd, a meat eater can hunt or fish. The wrong food makes you sick. You can change your mouth at the Nest.",
                    "Too weak to win a fight? Look at the creature first to see its strength next to yours. Bring your pack, step aside when it winds up, and come back with better parts.",
                    "Lost? Follow your Goal Scent, or use a compass on a sign to make a Way Sign that points home. In space, going home is free from anywhere.",
                    "A town that stands still nearly always lacks something. Use the Hall: Needs you says what, and a click takes you there.",
                    "Nothing you skipped is lost. You can go back to your Nest, your pack and wild creatures in every later stage.")),
            new Page("friends", "Playing with friends", List.of(
                    "To team up, sneak and right-click the other player with an empty hand, and they do the same back within a minute. If one of you has a team already, its leader has to do it. [key:team] shows your team.",
                    "To join a friend's tribe, join their team. You then belong to their tribe and don't need a Totem. Finish the Creature stage and you move on to the Tribe stage with them. Craft a Totem only if you want to lead a tribe of your own.",
                    "It is the same with a town: you live in your teammate's, or found one yourself and the two are allied. If several teammates have one, press [key:team] and choose Live here.",
                    "For your first day of play in a team you are a guest: doors open for you, but chests and building wait. The leader can end that sooner with Trust on the team menu.",
                    "The chief sets the tribe's jobs, and a trusted teammate can too. Everyone can bring food and materials, fight, trade and make friends with rivals, and it counts for all of you.",
                    "Teammates can use your Nest, get you up when you are down and answer a creature with you. Players of other teams can't open your chests or build on your land.")),
            new Page("trying", "Trying things out", List.of(
                    "To learn a system without playing up to it, make a new world with cheats on and press [key:testmenu]. Nothing you do there touches your other worlds. On a server only operators can.",
                    "Pick something from the list and press Start this test. You get all it needs and are taken there. The card on your screen says what to do now, and in blue what should happen.",
                    "Under the list, Jump to a stage takes you straight to any stage, Give me things has DNA, parts and goods, and Bosses and raids sends them after you. Night, dawn and healing are along the bottom.",
                    "To try a battle, type /primordia battlefield fight. You lead one army against another on a real battlefield. Add a number for how many troops: /primordia battlefield fight 40. Go back with /primordia battlefield leave.",
                    "Clean up clears away after a test. If a step goes wrong, press [key:testmenu], mark it Broken, then press Write bug report.")),
            new Page("ask_creature", "Your creature", List.of(
                    "Why does food make me sick? Your mouth can't take it. The icon by your hunger bar shows plants, meat or both. Change your mouth at the Nest to change your diet.",
                    "Why won't my new friend follow me? Your pack is full, so it waits at your Nest. Sneak and right-click the Nest to call it out when there is room. A higher level gives you more room.",
                    "Why did that creature walk away? You answered it wrong three times, or you left it. It comes round again after a day.",
                    "Why is a part locked? You haven't found it yet. Fossils and Genetic Samples open parts, and the Parts page says where to look for each.",
                    "How do I get DNA faster? Do things for the first time: meet, befriend and beat new species, and walk into new biomes. The same hunt again pays little.",
                    "How does this stage end? Reach evolution level 5, then befriend or beat the apex in its lair. See The apex.")),
            new Page("ask_tribe", "Your tribe", List.of(
                    "How do I join someone's tribe? Join their team: sneak and right-click their leader with an empty hand, and they do it back. See Playing with friends.",
                    "Why can't I place my Totem? It needs a Nest of yours close by, evolution level 5 and the apex dealt with, and 300 DNA. It can't be near a village, another tribe's land or a stranger's Nest. The message says which it is.",
                    "Why are kin leaving? They are hungry. Put food in the Totem, and give Gatherers or Hunters more hands on the Work page.",
                    "How do I get more kin? Use an egg on the Totem. If the tribe is full, build a Den first. Your own companions join when you bring them to the Totem.",
                    "How do I win a rival tribe? Play music for it and meet its want, or beat its chief. See Rival tribes. You can win each one a different way.",
                    "When can I build a town? With all five rivals won and 14 members. The two needn't come in any order.")),
            new Page("ask_town", "Your town", List.of(
                    "Why does a gatehouse or its roof look cut in half? It isn't finished. Citizens raise the wall a few columns at a time, gates first, and only while you are near. Stay close for a few minutes and it fills in.",
                    "Why is nobody building? Use the Hall and look at Needs you. The town may be short of materials, money or builders, or something of yours may stand in the way: they never break what you built.",
                    "How do I get materials? Put logs, stone or iron in a Town Chest. A chest takes only so much in each 20 minutes played, so a second trip later beats one big load.",
                    "How do I get money? Put a Works beside Houses, open a trade route from a Market, and win cities, which pay every day. See Money.",
                    "Why does nobody move in? You need a House with room, food in the store and citizens who aren't Weary or Angry. After a lost raid it takes 2 days.",
                    "What is the point of it all? Win every rival city on your Atlas, then raise the Unity Spire. See Winning a city.")),
            new Page("ask_rivals", "Raids and rivals", List.of(
                    "Can a rival capture my town? No. If a raid holds your square, it takes a fifth of your goods and food and some of your money, and goes home. Your buildings, chests and land stay yours.",
                    "Can I lose a city I won? Yes. Raids and unhappy people lower its loyalty, and with too little left it breaks away. Another player's town can take one in a war. Guards and a road to it help.",
                    "Why do they raid me? They dislike you, or a neighbour has set itself against you. A Peaceful town is left alone by all but those who dislike it.",
                    "How do I stop a raid? Beat it at the square, meet its army on the road before dusk, or make peace: gifts, trade and a treaty with the city's governor all help.",
                    "Are there armies out in the world? Yes. A city that means to raid you sends its army on foot the same day. You can see its banner bearer on the way. See Meeting an army.",
                    "What happens while I'm away? Nothing, while nobody from your town is on. Raids wait until one of you is back.")),
            new Page("ask_army", "Armies and battles", List.of(
                    "How do I lead an army? Build a Barracks, press [key:party] near your Hall and recruit. Then move troops to your party and press Done. See Your party.",
                    "How do I start a battle? Set out with troops, then walk up to a hostile army or let it come to you, and choose Fight. To just try one, use the test menu: see Trying things out.",
                    "Will I die in a battle? No, and you keep your items. If you fall you wake behind your line and can still give orders. Your troops can be lost for good, though.",
                    "Can I give my troops weapons? Only to learn from, which uses the weapon up. They fight with their own bodies. Better troops have stronger parts: see Better troops. Guards can wear a helmet and chestplate.",
                    "What if I don't know how to command? Do nothing: your captains lead their groups themselves. Or press [key:orders] once to call everyone to you.",
                    "Are my companions troops? No. Companions and kin have names and follow you. Troops are counted in stacks. A companion can lead your garrison.")),
            new Page("ask_space", "Ships and planets", List.of(
                    "How do I get a ship? Finish the Unity Spire, or win by alliance, and a star falls beside it. Craft a Launch Pad from its Star Core and use it. See Launch Pad and your ship.",
                    "How do I leave my world? Climb to y 320, above the clouds. You come out in space, and the strip at the top points to each planet.",
                    "Why does the planet hurt me? It has no air, or is too hot, cold or dark for your body. The galaxy map shows what would help. Stay by your ship until you have it.",
                    "My ship is broken. Is it gone? No. It is only crippled, with everything still aboard. Take it to your pad, or press [key:power] at the helm for a free tow.",
                    "Where did my ship go? Use your Launch Pad and it comes back, from anywhere.",
                    "How do I reach the Kiln? Chart 25 stars or make an ally, buy the Rift drive licence, and fit it. See The Kiln.")),
            new Page("tidepool_grow", "Eat and grow", List.of(
                    "In the Tide Pool you start as a tiny Spawnling. Eat kelp, seagrass and sea pickles for plants, or catch fish and micro-swimmers for meat. To catch one, sprint and swim into it mouth first: you bite by yourself, and harder than with a click.",
                    "Every bite grows you. Five growth steps take you to full size, and each step pays DNA and opens new swim parts. To wear them, press [key:stance] to call a mate and swim to it: the Swim Editor opens.",
                    "A swimmer may drop the part it wears when caught. A Ringfin's spark gland zaps all near you with [key:ability1]. A Bloatfin's ink sac hides you in a stinging cloud with [key:ability2]. A Leechling's sucker mouth rides bigger swimmers.",
                    "What you eat most sets your first mouth on land: mostly plants makes a plant eater, mostly meat a meat eater, and a mix an omnivore. Your swim parts come ashore with you and change: the spark makes your next bite stun.",
                    "Some food is too big to swallow. Charge it, bite it with fangs, or let a hunter gnaw it and eat the crumbs. Eggs feed you, but hatch if you keep near for 20 seconds. Ice in cold water melts against you. Eggs and ice may give a part.")),
            new Page("tidepool_ashore", "Leave the pool", List.of(
                    "At full size, swim to the shore and climb out onto dry ground. Hold [key:sneak] there and you crawl ashore as a creature, with legs and the mouth your meals chose.",
                    "Crawling ashore pays 60 DNA and ends the Tide Pool. Before full size, a Spawnling out of water dries out and washes back to its pool.",
                    "The sea keeps you too. Hold [key:sneak] on the seabed where it is 14 blocks deep: you stay a swimmer, with your fins and your mouth, and breathe water for good.",
                    "In some pools a lit hole opens at the bottom once you are full grown. Follow it to a cave, and hold [key:sneak] on dry rock there. You get legs, Antennae and a Lure light, and see in the dark.",
                    "To change later, open your Nest and choose New Generation. You hatch as a Spawnling of your own species and keep your DNA and level. The way you leave this time decides where your species lives. Your pack waits in the Nest.")),
            new Page("nest", "The Nest", List.of(
                    "Craft a Nest from 2 sticks and 2 seeds (break grass for seeds), and place it. Right-click it to hatch as your creature. To move it, break it and place it again: it keeps its level.",
                    "Your Nest is your home and respawn point. If you die, you come back here as your species.",
                    "Right-click with food to fill its store. Creatures that live here work for you: pick their jobs on the Work tab, or leave it on Auto. Each worker eats once a day.",
                    "Your deeds as a creature grow the Nest: see the goals on its first tab. With a day of food, a bed for each creature (straw on land, kelp in the sea, moss in a cave) and good enough Guards it is Thriving: work goes faster that day.",
                    "Work grows on a creature: after ten fed days in one job it is Seasoned, one more work pip there for good. A Scout tells you of a place worth a visit each dawn. A Healer mends the hurt with the Nest's food and warms eggs.",
                    "On the Nests tab you can travel to another of your Nests in the same world: curl up for three seconds and wake there with your pack. It is free. A hit, an enemy near, a raid, a boss fight or a migration stops it.")),
            new Page("editor", "Evolving", List.of(
                    "Right-click your Nest to open the editor. Build shapes the body and places parts, Paint picks colours and a pattern, and Test lets you walk the new body and try its moves before you spend DNA.",
                    "Click a part in the list to add it, or drag it onto the body. Hold the mouse over it first and the stat bars show what it would change. Drag a part to move it and scroll to resize it. The ? button lists every key.",
                    "Shape, with nothing selected, steps through ready outlines for the body. Press O, or Outline, to see your creature as one dark shape: a heavy middle and thin ends read best from far away.",
                    "On the Paint card, hold the mouse over a colour scheme to see it on your creature, and click to wear it. Surprise me rolls a new one with a pale belly and a bold pattern.",
                    "Saving costs DNA for each new part. Every body needs a mouth, and complexity can't go past 100. Earn DNA by hunting, eating the right food, exploring new biomes, digging up fossils and befriending creatures.",
                    "Locked parts come from fossils in certain biomes, or Genetic Samples found in chests and on wild creatures. The Parts page says where to look.")),
            new Page("diet", "Diet", List.of(
                    "Your mouth sets what you eat. Herbivores eat plants, carnivores eat meat, and omnivores eat both for a little less.",
                    "The right food fills you up and earns DNA. The wrong food barely feeds you and makes you sick.",
                    "Big, complex bodies get hungry faster.",
                    "Herbivores can graze with a wild plant-eating herd: sneak close to it and stay a while, and the herd takes you in as a friend.")),
            new Page("elements", "Sea, land and deep", List.of(
                    "Every body is born to a place: land, sea or caves. There it breathes and sees well. Elsewhere it is hard pressed, until it grows the right part. The editor says where your body is at home.",
                    "Under water you hold your breath for 30 seconds. Fins and paddles make you fast and give you 2 minutes. With Gill slits you stay under for as long as you like, and still live on land.",
                    "In the dark the screen closes in, names are hidden past 6 blocks, your shots spread and a hunter that sees you gets the first blow. A torch, night eyes, or a Lure light on you or beside you lifts it. Fins and gills see in dark water.",
                    "A body of the sea dries out ashore in 30 seconds unless it has a Lung sac, and Slime skin gives it 2 minutes. One of the caves is dazzled by day unless it has Lidded eyes. Feet in water or a roof put it right.",
                    "Your companions have the same clocks. When its time is up, one waits for you at the edge. Tell it to follow and it comes in regardless. Wild hunters let you go once you are where they can't live.",
                    "Look for Gill slits in the ocean, a Lung sac on beaches and rivers, Slime skin in swamps, Lidded eyes under open sky at dawn, and a Lure light in caves below y 0. Antennae let you sense creatures through rock.")),
            new Page("sea", "Life in the sea", List.of(
                    "Kelp grazers, pickers and shellers eat plants. Lurkers lie on the bottom, packs of three go round a school, and glow hunters keep to dark water. Don't touch a drifter: it stings.",
                    "A school that sees a hunter balls up, and half the bites at it miss. Pick off one at its edge, or go for a sheller before it closes. Every sea has reefs with caves to hide in, and their anemones glow at night.",
                    "With an empty hand, a plant eater bites off kelp, seagrass and sea pickles. A mouth that bites cracks a Shell Bed on the seabed for meat. The shells fill again in a day.",
                    "A current runs along every coast and carries you the way its streaks go. Sneak to hold your place. Swim with a school along one at dawn or dusk and it counts as a migration.",
                    "Shots go half as far in water, and a Dash takes you the way you look. A Side line, found in the ocean, shows schools and big bodies on a strip at the top.",
                    "If you can stay under water, the map to an apex may lead to the Tidecrown Elder, on a reef in the open sea. If it surges into a sandbar it lies stranded and open. Strike its bubbles first. Get up on a sandbar when it draws the water in.")),
            new Page("caves", "Life in the caves", List.of(
                    "Gardens grow in the dark: a mossy grove in lush and wet caves, a pale mat on plain stone, and a tangle of roots under forests. A herd that eats one bare walks on to the next.",
                    "With an empty hand, a plant eater bites off the ground of a garden and the fungus on it. It grows back in two days. A mouth that bites, or a body that digs, opens a Grub Nest for meat. It fills again in a day.",
                    "A blind hunter has no eyes and goes by sound. It hears you sprint from 16 blocks and walk from 8. It never hears you sneak or stand still, and it loses you after 3 quiet seconds.",
                    "Droppers hang from the roof and fall on what walks under them. Grit comes down first, so step aside. Grub diggers hide in cracks where no hunter fits, and roof gliders hang in high halls.",
                    "With claws that dig, hold [key:burrow] to tunnel through earth, sand, gravel, clay or moss the way you look, with your pack behind you. Not through stone, not within 3 blocks of anything built, and not on someone else's land.",
                    "Light is a choice. A Lure light or a torch lifts the dark, but the hunters of the caves that have eyes see you in it from twice as far.")),
            new Page("abilities", "Abilities", List.of(
                    "Parts give you passive abilities: glide, swim, bite, sprint and intimidate. On wings, look down to dive and up to climb, press Jump in the air for up to three wingbeats, walk back to brake and sneak to drop.",
                    "A bite part lunges at your target and intimidate roars to scare enemies away. Each move goes on one of six keys. Hold [key:stance] for the Moves page: it shows them all, and you can put any move on any key.",
                    "A shooting part's key, [key:ability4] at first, turns ranged mode on: attack fires and use aims. Press it again to bite as before. A spitter mouth spits venom that poisons, slows and knocks flyers out of the air.",
                    "A Quill back looses a fan of quills, best up close, and an Acid sac lobs acid that leaves a pool. Every shot heats the part. Too many in a row and it overheats, so give it a breath now and then.",
                    "Each active ability has a short cooldown. The Status link on the journal's You page shows your stats and abilities.")),
            new Page("body_work", "Working without tools", List.of(
                    "Some parts do a tool's work while you hold no tool. Claws and talons dig earth, jaws that bite gnaw wood, blades cut plants, and horns, tusks, clubs and stone fists break stone. A body 2 blocks tall also takes the block above.",
                    "A tier I part works as fast as a wooden tool, tier II as a stone one, and tier III or IV as an iron one. Claws that dig start at stone. Your best part for the work counts. The panel in the editor says what your body can do.",
                    "Break stone with your body and you get what a stone pickaxe would: cobblestone, coal, copper and iron ore. Gold, redstone, diamonds and obsidian still need a pickaxe you craft.",
                    "Use a part's move on a block its part works on. A Lunge with biting jaws fells 4 to 16 logs of a tree. A Heavy move with horns or a club cracks 3 to 7 blocks of one stone. One with blades reaps 3 to 7 ripe crops in a row and replants them.",
                    "With a grazing mouth, a muzzle, a horned beak or mammoth tusks you can eat the land when hungry. Hold right-click on grass, ferns or leaves with an empty hand. It is thin food: it won't last long and pays no DNA.",
                    "Hold a tool and the tool does the work. Without arms you use it in your jaws, about a third slower. Bare work is hungry work: each block costs five times the hunger it would with a tool.")),
            new Page("social", "Social stance", List.of(
                    "Press [key:stance] until the social stance is out. Your keys become displays: [key:ability1] Call, [key:ability2] Dance, [key:ability3] Flare and [key:display4] Glow.",
                    "Stand still near a wild creature until its body shows a mood. A bow asks for a Dance, rearing up for a Flare, a song for a Call, a swelling light for a Glow, sniffing for food. If shy, crouch and keep still. Right answers bring it closer.",
                    "Miss three times in a row and it walks off for a day. Walking away or leaving social stance ends the encounter.",
                    "Teammates can join in: each of you may answer the same wish, and every answer counts. Crouching near it together calms it faster. A player from another team can't spoil your encounter.",
                    "Each species remembers you. Befriending raises your standing, and hitting or killing lowers it. Your Journal shows where you stand, under Species.")),
            new Page("wild_minds", "How wild creatures act", List.of(
                    "How you come up to a creature matters. Sneaking brings you closer before it shies away, food it likes in your hand closer still, and sprinting scares it from far off.",
                    "One that may attack faces you and growls for three seconds first. Step back and it lets you go. Come closer or run at it and it strikes. Kinds that are Hostile to you, giants and the apex give no warning.",
                    "About half of all wild creatures are curious. Stand still and one may walk over and sniff you, and its kind likes you a little more for it.",
                    "Each creature remembers you. Feed it by hand, or throw down food near a shy one, and it trusts you. Hit it or its herd and it fears you. Sneak and right-click one that trusts you with an empty hand to stroke it.",
                    "Hunters stalk other herds, the young and the hurt first. Hurt a young one and its whole herd turns on you. When a herd's alpha dies, the strongest one left takes its place a day later.",
                    "Try this: put away your weapon, sneak up to a herd with food in your hand and throw a piece down.")),
            new Page("pack", "Your pack", List.of(
                    "Befriended creatures follow you. Your evolution level sets how many can: 2 at first, up to 5.",
                    "Craft a Bone Whistle from a bone, a stick and string to give orders: follow, stay, hunt or gather.",
                    "When your pack is full, new friends wait at your Nest. Sneak and right-click the Nest to call one out when your pack has room. A hurt one heals there within a day, and more slowly beside you once a fight is over.",
                    "Whistle at one creature until it says \"live at your Nest\" to keep it home. It roams near the Nest, guards it, gets fed and healed there, and frees a pack slot. Whistle at it again to bring it back.",
                    "A downed packmate can be revived: feed it within a minute, or get it out of danger. If nobody comes, it faints: it wakes at your Nest after a day there and 20 food from the store. A Healer halves the time.",
                    "A creature good at one kind of work helps on the road too: a Guard draws attackers off you, a Hauler picks up drops, a Healer mends those who fall back. Look at a companion to see its field skill.")),
            new Page("pack_senses", "What your pack notices", List.of(
                    "A companion with sharp senses stops and stares at danger before you notice it. Look where it looks.",
                    "Each sense catches what another misses. Eyes need a clear view, and only night eyes see well in the dark. Ears and feelers catch what is behind it or beyond a wall. On the Hunt order, sharper senses find monsters further off.")),
            new Page("pack_fight", "Your pack in a fight", List.of(
                    "Look at a creature to see its Might: one number for how strong it is, from its parts and your level. Your creatures gain health and attack each time you evolve. Look at a boss to see how you and your pack compare.",
                    "Companions read wind-ups too. They walk out of a sweep or a stomp. One it is aimed at sidesteps with fast legs or braces with armour, but not every time: a closer bond answers sooner.",
                    "Around a boss each has a place, from the word on its card. A Bruiser stands between it and you, a Striker goes for its side, a Runner circles until it is open, a Shooter keeps behind the Bruiser and a Healer stays far out.",
                    "Against a boss they save their best moves. Stand guard waits until it turns on someone weak, Maul for a long opening, Pin until you are close, and Roars and Charges to fill the stagger bar together.",
                    "In a fight, hold [key:orders] to tell your pack what to do, no whistle needed. Focus sends everyone at what you look at or last hit, and a quick tap does the same. All in holds nothing back. Fall back brings them to you.")),
            new Page("creature_care", "Caring for your creatures", List.of(
                    "Use a brush on a creature of your own and it sheds something from its body, once a day. At a Thriving Nest each creature that lives there sheds one into the store at dawn.",
                    "Put a chest on a creature that hauls well and it wears saddlebags, 9 slots or 15. Sneak and right-click it to open them. Shears take them off. Three of your creatures can wear them at once.",
                    "Raw meat or fish, bone meal and a crop make Ration Mash. Smoke it or cook it on a campfire for a Pack Ration, which heals a hurt creature of yours by 4 hearts.",
                    "At a Nest, a creature with a heat or spark part keeps furnaces and campfires lit with no fuel while they have something to cook. One with a water or spit part keeps farmland wet. They do it when their own job has nothing for them.",
                    "When you crouch-feed a pair, give both their species' favourite food and twins come more often. Give both a golden carrot and the young are more likely to be born different.",
                    "A tribe can keep a creature in its Pen. Lead it in on a lead: it leaves your pack, eats from the Feeding Trough and sheds something each dawn. Call it out with the Bone Whistle.")),
            new Page("team", "Your team", List.of(
                    "Sneak and right-click another player with an empty hand to invite them. They do the same to you to accept. If they or you have a team already, its leader has to do it.",
                    "Teammates can share your Nest, and your pack defends them. A downed teammate is revived if you feed them within 30 seconds. A team can share one tribe and one town, or members can lead their own.",
                    "[key:team] is the team menu: see where everyone is, and turn their markers on or off. Whoever sent the first invite leads: they can name the team, pass the lead and remove members. Your team is also in your Journal, under You.")),
            new Page("growing", "Growing stronger", List.of(
                    "All the DNA you earn counts toward your evolution level, even after you spend it. Levels come at 500, 1,350, 2,950 and 4,950 DNA, and they give you more pack slots.",
                    "Your body keeps growing after that. Three rival tribes won make evolution level 6, town level 5 makes level 7, and landing on five kinds of planet makes level 8. Every win on the way makes room for more parts.",
                    "Most DNA comes from firsts. Each species has five: meet one, impress one, defeat one, bond with them, and beat their alpha. The same hunt or meal again pays little.",
                    "Herds of three or more are led by an alpha, with an extra part from its biome. Beat it for a sample of that part, or win it over: that takes twice the right answers, and food its kind eats.",
                    "Use your Goal Scent to sniff out roughly where your next goal lies (your Nest gives you another if you lose it). Each morning brings new instincts: small goals that pay extra DNA.")),
            new Page("apex", "The apex", List.of(
                    "To finish the Creature stage, reach evolution level 5 and deal with the apex: a huge creature in a lair of its own.",
                    "From evolution level 3, the next fossil you dig up holds a map to the lair, and your Goal Scent leads there too. The lair appears as you come close.",
                    "Right-click the apex to challenge it. You choose to fight or befriend it, which creatures you bring (three alone, two each for two of you, otherwise one) and which teammates near by you ask along. Then you all go to its own arena.",
                    "Each arena has things to use against the apex, and it can use them too. The screen at the lair tells what each does. Nobody dies there and nothing is lost. If you are beaten, catch your breath for two minutes and try again.",
                    "To befriend it, be Allied with species of its land yourself (the screen says which). It attacks to test you: dodge, and never strike back. Then answer the moods it shows, in time. Blows that land and wrong answers cost trust.",
                    "Either way it pays 300 DNA and two parts, and the Tribe stage opens: see Founding a tribe. Every land has an apex. Deal with all twelve first and you are King of creatures. Your Nest gives the maps, and your own Totem ends the chase.")),
            new Page("nether", "The Nether", List.of(
                    "The Nether is optional and never needed for a goal, but it holds life and parts found nowhere else. Any body can go through a portal, and pack members within 16 blocks come with you.",
                    "Each Nether biome has its own species: tougher than surface life, and fire and lava don't hurt them. Nether Fossils hold heat-adapted parts: Cinder Hide, Fungal Maw, Warp Gland, Hollow Bones and Magma Treads.",
                    "Fungus, roots and nether wart are a small meal for any body, and a full one with a Fungal Maw. Bastion and fortress chests can hold samples of Slag Plates and Thermal Sails.",
                    "From evolution level 3, a Nether Fossil holds a map to a lair in a soul sand valley. Defeat or calm the apex inside its great ribcage for Soul Howl, which makes your roar slow everything it hits.")),
            new Page("tribe", "Founding a tribe", List.of(
                    "When the Creature stage is done, craft a Totem from 3 stripped logs, 2 bone blocks, 2 feathers and a Species Card (paper and an ink sac).",
                    "Place the Totem on your Nest and use it to found your tribe: the Nest becomes your camp and the creatures living there become your first members. Founding costs 300 DNA, so save some first.",
                    "Before you found, make your last changes at the Nest: your first 4 kin hatch with your body, for free. A teammate who finishes the Creature stage can join on their Journal's King of creatures page, or found their own.",
                    "Any body can found a tribe in a cave. On the sea floor you must be born to the sea or have Gill slits: your kin swim, a warm vent is your fire and huts are of coral and shell. A town can't stand there yet, so move up first.",
                    "A tribe below has rivals below, where there is room for them. In the sea raiders swim in from every side. In a cave they come by other caves, and dig through the rock if there is no way in. The tunnel closes when the raid is over.")),
            new Page("kin", "Kin and food", List.of(
                    "Your kin live around the Totem. Keep it stocked with food: every member eats each day, and hungry kin leave.",
                    "On the Totem's Work page, kin choose their own jobs, or you set how many do each. The kin best suited to each job takes it; see Jobs.",
                    "Give the tribe an order: Work (they do their jobs), Follow (they fight beside you), Charge (they rush the foe you look at) or Hold (they stand in a line, facing the way you look).",
                    "Hold the Bone Whistle and open the order wheel for your two powers as chief. One comes from what you ate in the Tide Pool, one from how you played the Creature stage. Each works once a day, until you found a town.",
                    "You can also do it by hand. The chief uses an egg on the Totem to hatch kin, for the usual food, and keeps the egg. Use a tool on a member to pin it to that job: a hoe for a gatherer, an axe for a builder, a sword for a hunter.")),
            new Page("jobs", "Jobs", List.of(
                    "Each job is a list of tasks. Gatherers farm and forage. Hunters hunt, then scout. Builders build, then fetch wood (replanting the trees) and stone. Guards patrol by day and keep watch at night.",
                    "Traders come along with crates on their backs when you trade. Builders with nothing to build carry what lies about. A Watch Post sees raids sooner. A Mender's Hut opens the Healer. A creature from your Nest keeps its job.",
                    "The Work page shows what each job does, what it brought in today and who holds it. Kin choose their own; press - or + to fix a count, Let kin choose to hand it back. Click a kin to give it the job, or sneak-use the Bone Whistle on it.",
                    "The tribe keeps a day: a meal at dawn, a break at midday, the fire at dusk, and sleep at night, in a Den's beds if there are some. Work late on the order wheel keeps them at work until midnight, once.",
                    "In a town, citizens find their own work from the buildings you place (see Crews). Each tool on a job board asks for one more: a pickaxe for a Miner, who fills the Town Chests with stone, a note block for a Crier, who entertains the town.")),
            new Page("huts", "Huts", List.of(
                    "Pick a hut on the Totem's Huts page and click the ground where it should stand. It takes some food, and less if there are logs and stone in the Totem's stores or a chest beside it. A crafted Hut Stake does the same on foot.",
                    "Your builders raise it block by block, paying from the Totem's stores and the chests beside it. A finished hut pays you DNA. Kin with nothing to do then level the ground round it.",
                    "A Den makes room for 4 more members (2 Dens at most). From the second hut on, each one grows your tribe's land.",
                    "To move a hut, sneak and use an empty hand on it, twice. It comes down and you get its stake back, to place again for no food.",
                    "Members sleep in a Den's straw beds and mend overnight, eat at the Larder at dawn, rest at the Mender's Hut when hurt and drum at the Drum Circle for Strength. A Watch Post shoots at raiders and monsters, with your Guards at its foot.",
                    "Your Larder smokes up to 60 meat and fish that a full store has no room for, while the firepit is stoked. It feeds dusk meals that come up short. Sneak and use a fishing rod on a pond to pin it for your Gatherers.")),
            new Page("tribe_tools", "Tools and the fire", List.of(
                    "An Armoury arms your hunters and guards. A club's third hit stuns, an axe hits two foes, a spear is thrown and stops a charge. Pick their weapons on the Work page. Use the Armoury with an empty hand to hang the weapon you wear as a design.",
                    "The Drum Circle has a drum, a flute and a horn, so you needn't bring them to a rival, and kin who play along answer calls you miss.",
                    "The chief crafts a Chief's Staff from sticks, a bone block, a feather and a gold nugget, and uses it on the Totem once. From then on kin near you or the Totem work faster and take less from blows.",
                    "Put an Alarm Drum on your land: when a raid comes, every grown member takes a weapon (see Drum posts). Keep logs in the Totem's stores: a fire each dusk makes a better breakfast and keeps prowlers away.",
                    "Hand a giant's bone to a hunter or guard to make them your bone bearer. Their club stuns, their axe strikes and their spear stops everyone round them. There is one champion at a time, and the bone always comes back.",
                    "Show, on the Totem's Camp page, is how grand your tribe looks: weapons, instruments, outfits, members and the staff. New rivals start out liking a tribe with more of it, and give in to its staff.")),
            new Page("drum_posts", "Drum posts", List.of(
                    "An Alarm Drum is a post as well. Put one where you want to fight, such as your gate, and let redstone reach it: your tribe runs to that drum and stands in a line before it, facing out.",
                    "Start with a tripwire across the path and a drum at its end. Any signal will do, from a lever, a pressure plate or a sculk sensor, and a weak one calls as well as a strong one. Striking a drum calls too, in a raid or with a foe near.",
                    "In a raid everyone comes. When the raiders go another way or slip past, your line goes back before the Totem by itself, so give each way in a drum of its own. Nobody leaves a foe close by for another drum.",
                    "With no raid on, only your guards and the kin near the drum come, and look round for 15 seconds. Cows, kin and friends can set off a wire too. A drum that called for nothing isn't heeded for 30 seconds, and longer each time.",
                    "The line stands 14 blocks from the Totem at most, however far off the drum is. Your own orders come before any wire: kin who follow you or hold a place for you stay where they are.",
                    "A drum gives a full signal while your tribe is called to it, so lamps can show which way the raiders came and iron doors can shut behind them. A comparator beside any drum reads 15 while the tribe is at arms.")),
            new Page("drum_crews", "Several drums", List.of(
                    "With more than one way in, give each its own drum. Sneak and use a drum with an empty hand to choose how many it calls: everyone, 3, 5 or 8. It stays that way until you change it.",
                    "A drum that calls a few takes your guards first, then the kin nearest to it, and healers last. Several such drums can call at once, and nobody is called away from one of them to another.",
                    "In a raid the others stand before the Totem, or by the last drum that called everyone. When the raiders leave a drum behind, its few go back to the others.",
                    "With no raid on the others just go on working, so a drum that calls 3 is a good one for a path where cows wander. Keep the drum that calls everyone for the gate your rivals come by.",
                    "Few at a drum can be too few. If the lamp by a drum stays lit and you hear a fight, strike a drum set to everyone nearby, or give an order yourself.")),
            new Page("drum_ambush", "Ambush", List.of(
                    "A line that holds can also strike. Redstone that reaches a drum from below makes everyone who stands at it charge the nearest foe, then form up again. It works only while they stand there, and your tribe rests 10 seconds between charges.",
                    "Try it with one tripwire and two paths of redstone: one straight to the drum, one through repeaters to the block under it. The first calls your line, the second sends it charging as the raiders come close.",
                    "Know who comes. The Hungry like to go round a line for your food, so keep some kin by the Totem. The Proud come straight at you every time. The Frightened stop for 10 seconds when a drum sounds near them, once a raid, or until struck.",
                    "Beat a rival at your drums twice in a row and its next raid comes by another way. You have a full minute's warning, and it says from where. The raid after that comes from their own side again. The Proud never change their way.",
                    "Wires warn, call and steer, but they never win a fight for you. Weapons, guards with shields and a healer behind the line do that.")),
            new Page("camp_rooms", "A camp inside a mountain", List.of(
                    "Your camp can be anywhere: inside a mountain, on a cliff or under a dome. It is every floor your kin can walk to from the Totem. They open wooden doors by themselves.",
                    "With a roof over your Totem, raiders and thieves come in by your own way in, and your first guard holds it. Iron doors keep them out. If they can't get in at all, they wait outside and leave.",
                    "A room you dug can be a hut. Set its block down in the room, for the hut's usual food: a bed for a Den, composter for a Larder, fletching table for a Watch Post, cauldron for a Mender's Hut, note block for a Drum Circle.",
                    "The room needs a roof, 9 blocks of floor (20 for a Drum Circle) and a way to it from the Totem. Sneak while you place the block to keep it as plain furniture.",
                    "Nobody burns, mends or takes down a room. Take its block away and it stops being the hut, but you get a stake that costs no food.")),
            new Page("rivals", "Rival tribes", List.of(
                    "Five other tribes live nearby from the day you found yours. A free tribe that was already here may be one of them. Pick one and a way to win it.",
                    "Fill a rival's meter: meet its want, play for it, bring gifts. Take turns, as the same thing over and over soon counts for nothing. At 90 it will join: use its Totem with an empty hand. Or conquer it: break its Totem and beat its chief.",
                    "A chief fights nobody until you or your kin strike it. Then it fights as a champion: a stagger bar, heavy moves, and a call to its guards at half health. It won't leave its camp. Walk away and it is soon whole again.",
                    "Bring kin to a raid. Each guard goes for one of them, and up to three at a time fight the chief while the rest take on guards. Guards beside their chief are harder to hurt, and they run when it falls.",
                    "Win them all and reach 14 members, and you are ready to found a town: craft a Town Hall from iron, stone bricks, a bell and a banner.",
                    "A rival camp's barrels are its stores. Take from them and it likes you less, and its guards turn on you. If the camp is another tribe's rival, you can't break, take or hurt anything there.")),
            new Page("rival_music", "Music for a rival tribe", List.of(
                    "A friendly or wary rival listens at once. A hostile one must be fed that day first. Then use its Totem with a Hide Drum. Big tribes also want the Reed Flute and Tusk Horn.",
                    "The chief plays a short beat, then you play it back: [key:ability1] drum, [key:ability2] flute, [key:ability3] horn. Press as each note lands on the ring. Two together: press both. Three notes in four will do.",
                    "A good song warms a rival by 12, with kin 20, a full band 30. More songs give a third until you meet its want or a new day comes. After three in a row, do something else for it. You may fail one call, or two with kin, and try again at once.",
                    "Your very first performance opens with three slow lessons that can't fail. If something hits you, the song only pauses and that call starts again.",
                    "Use an instrument on your own Totem to practise. Pass 3 of the 4 songs and you are Rehearsed that day: your gatherers work faster, and your next performance forgives one more slip.")),
            new Page("rival_trade", "Trading with a rival tribe", List.of(
                    "A rival tribe has goods you may lack, and lacks others. Greet its chief and choose Trade. A hostile chief won't. Trading wins nobody over: it is for the goods, and it is how markets work later on.",
                    "Their goods lie on the left mat and yours on the right, in crates of 16. Pick a crate and use + and - to lay some down. Watch the chief: they nod when the swap is fair. Nothing changes hands until you press Trade.",
                    "Low, fair and high tell you what a good is worth there today. A tribe pays most for what it is short of. Each crate you take makes the next one dearer, and each you give is worth less. It evens out over some days.",
                    "Goods count if they are in your bag, on a Trader or in a companion's saddlebags near by. Use goods on a Trader to load it: it carries 4 crates and comes along. Use it with an empty hand to get them back.",
                    "Greeting a chief opens a talk at any time. Ask who they are and what they want, give food or play for them. Hold the Chief's Staff to demand tribute. They remember what you last did to them for three days.")),
            new Page("town", "Founding a town", List.of(
                    "When your tribe has won every rival and has 14 members, the chief crafts a Town Hall. Teammates may share a town or each found their own, and their towns are allied.",
                    "Place it beside your Totem and use it (see the next page). Your kin become citizens, and your land grows to 7x7 chunks. From then on the Totem, a Job Board and the bell all open the town sheet.",
                    "The sheet lists what needs you next: click a line to go there. When citizens raise the Hall building north of the square, its Hall Desk opens the same sheet, and all of it works anywhere inside.")),
            new Page("town_hall", "Building your Town Hall", List.of(
                    "Craft it from 4 iron ingots, a bell, any banner and 3 stone bricks. Your first Hall goes beside your Totem, within 2 blocks and on the same ground, so where your Totem stands decides where your city will.",
                    "Pick flat, dry land. A city reaches 40 blocks out from the Hall on every side, and a Great City 57, on plots of 7 by 7 blocks. Hills, steep slopes and water cost you plots.",
                    "On rough ground the first use only warns you and says how many plots are good. Use the Hall there again to place it anyway. For a better spot, break your Totem and raise it on flatter land of your tribe first.",
                    "Then use the Hall, choose your town's name, look and colour, and press Found the town. Nothing changes until you do.",
                    "Your citizens raise the big Hall building by themselves, for nothing. It goes up just north of the square and is 21 blocks wide and 9 deep. Keep that strip clear: they never touch what you built, so they wait.",
                    "They fill dips of up to 8 blocks there and cut rises of up to 5. If the ground is steeper, level it by hand. The building has one floor in a village, two in a town, three in a city and four in a Great City.")),
            new Page("town_sheet", "The town sheet", List.of(
                    "Use the Hall for your town. Spice, Income, Build and Cities stand along the bottom, and it opens on the one that needs you most. Click one to read what to do next. Click a number over the town to see what the next dawn does to it.",
                    "The arrows by its name go to the cities you hold. At the top is the governor of each place: click them to pick one of your heroes. For any other city press Its numbers in Towns. Robberies near a city make it earn less.",
                    "Defenders counts all that would hold the town: soldiers and guards at home, citizens who help, Watchtowers, Guard Posts with an engine, golems and the wall. When a raid is announced, it says whether they are enough.",
                    "Builders with nothing to build do the work you pick: Feast lifts Mood, Drill has more citizens take up arms, Fields brings 4 food each a day and Coin 20 [money]. Up to 5 builders count. The leader or a steward picks.",
                    "The tiles below open the fund, what each day earns and costs, and your town's bell, look, name and other pages.",
                    "Try this: click Food and see what brings it in. Then set idle builders to Fields and look at the change again.")),
            new Page("town_carried", "Your tribe is a town now", List.of(
                    "Your kin are your citizens now. Those you gave a job keep it, and the rest find work in what you build. They still sleep in your huts. New citizens need Houses, which you build from Blueprints.",
                    "Your fighters are the town's first soldiers. Follow, Charge and Hold work as before. A small guard eats nothing, and the others eat from the food store, as everyone does.",
                    "Your Totem stands, and so does all you built. The Totem, a Job Board and the Hall's bell all open your town's page.",
                    "The Hall gave you a Town Chest, a Claim Post and an Atlas. The chest turns goods into materials and [money]. The post claims a wellspring. The Atlas shows the cities around you.")),
            new Page("civ_start", "Your first days as a town", List.of(
                    "Your first goal in the Civilization stage is to win one city. The top line on your screen says so, and the line under it is always the one next thing to do. After that city, the goal is all of them.",
                    "New things come one at a time. First a light leads you to a wellspring. Claim it and carry a load home. The next thing comes once you have done that one, however long you take, and you may always go ahead by yourself.",
                    "Then the town. Fill a Town Chest with logs and stone, carry 16 logs to the Hall and ring its bell for level 1. Build a House and put a Works beside it. It pays your town at every dawn.",
                    "With that money build a Workshop and your first vehicle, and drive it. Then go to the nearest rival city. The Winning a city page has the three ways to win it.",
                    "Firsts pay your creature DNA: each of the first ten cities won, the first lord beaten, and the first battle won on each kind of land.")),
            new Page("goods", "Materials and money", List.of(
                    "A town runs on food, materials and money. Put items in a Town Chest on your town's land and they turn into these.",
                    "Materials come from building stuff: logs (4 each), planks, stone, sandstone, bricks and clay (1 each), copper ingots (2) and iron ingots (8). Money comes from emeralds, gold ingots and diamonds. Food goes to the town's food store.",
                    "In each 20 minutes played the chest takes 2 materials and 50 [money] per citizen (at least 32 materials). Anything past that waits for the next 20, and sleeping doesn't hurry it.",
                    "Materials and money pay for buildings and for ringing the bell to level up.",
                    "To move a building, sneak and use the Town Blueprint on it, twice, then place it on another plot for nothing, or sneak and use it on the Hall to sell it. A building that loses a quarter of its blocks stops counting until builders repair it.",
                    "Buildings are used too: citizens sleep in the Houses' beds and mend overnight, the dawn meal is eaten at the Granary, a Watchtower shoots at raiders and monsters further than a Watch Post, a Playhouse entertains, and a Works makes money.")),
            new Page("wealth", "Money", List.of(
                    "Your town has one money, [money], kept in its fund. It starts with 1,000. A Works earns 400 a day for each House beside it and for the Hall, as long as citizens staff it, and each city you hold pays up to 2,000.",
                    "Crates you deliver on a trade route pay too, and a city won by trade sends caravans every day. A Claim Post on a river crossing or a coast pays a little. A Town Chest takes an emerald for 50, gold for 25 and a diamond for 100.",
                    "A chest takes 50 [money] per citizen in each 20 minutes played. A party doubles that in a happy town and a riot halves it in an unhappy one. Vehicles and Claim Posts cost 50 a day each.",
                    "Raising the town's level costs [money] too: 500 for level 2, then 1,500, 4,000 and 8,000. The fund pays, or your own purse when the fund holds too little.",
                    "Most of it comes from what you do yourself: bring goods home from wellsprings, carry crates to cities and do what a city asks. Those pay as soon as you arrive, without waiting for dawn.",
                    "Towns lists every city and town you have met. Use the Hall, press Your town, then Towns. There you invite a city to your next festival, open a trade route and set a held city's governor.")),
            new Page("crews", "Crews", List.of(
                    "Citizens find their own work from the buildings you place. A Granary asks for food crews, a Barracks and a Watchtower for guards, a Works and a Workshop for miners and haulers.",
                    "A Market asks for traders, a Temple for healers and a Playhouse for criers. Food comes first, and guards in a raid. Citizens no building asks for bring in food and help the builders.",
                    "You choose jobs only for those you hatched or befriended: sneak-use the Bone Whistle on them. The rest fill in round them. On the Work page, Call them gathers a whole crew round you.",
                    "A creature you befriended can lead a crew. It works there, and everyone in that crew does the job 5 to 15 percent better. The better the leader is at the job, the more it helps.",
                    "Hold [key:orders] with your Bone Whistle for the town's order wheel. Point at who on the inner ring: guards, builders, food crews, all, or friends. Then point at the order on the outer ring, and let go.",
                    "Try this: place a Works, then look at the Work page once it stands. Miners and haulers have taken it up. Then pick a befriended creature as their leader.")),
            new Page("crew_goals", "Crew goals", List.of(
                    "One crew a day can have a goal. Open the Hall's Work page, pick a crew and press More, then Set the goal. It asks for about as much as the crew brought in yesterday, so set it early in the day.",
                    "Met by dusk, the crew works a tenth better the next day. Missed, nothing is lost. A goal for builders is to finish a building.",
                    "After ten goals met under a leader, a crew picks one of two specialities and keeps it for good. Read both first. Hunters may become Trappers, who let their catch go.",
                    "Try this: give your gatherers a leader, and a goal each morning. Guards, healers, traders, scouts, criers and street diggers have no goals.")),
            new Page("mood", "Your citizens' mood", List.of(
                    "Mood on the town sheet says how your citizens feel, from 0 to 100. Click it to see all that moves it. Each dawn after one of you was on, it goes a fifth of the way to where life in your town puts it.",
                    "Six things make it: food in store, a bed for everyone, a Playhouse or Temple for every 10 citizens, a Fountain, Statue or Garden for every 5, parties, and what stands beside what. Works earn money but sour it.",
                    "From 80 your town is Joyful and works faster. Under 50 it works slower, and below 20 it is Angry and works a quarter slower. What it earns stays the same until there is a party or a riot.",
                    "Left Angry for a day, or Weary for three, some citizens stop work and stand round the Hall with signs from noon to dusk. Use one to hear what they want. The leader can sneak-use one to promise it, but must keep it within 2 days.",
                    "After three days of protest the town riots, and its money is halved until the second dusk.",
                    "A street party costs 20 food and 1,500 [money], once every 3 days. Click Mood on the town sheet to hold one, or set a cake down by the Hall. It lifts the mood, sends protesters home and doubles that day's money while the mood is over 50.")),
            new Page("townsfolk", "Newcomers", List.of(
                    "People come to live in your empty Houses by themselves. One comes each dawn, one more for every 10 empty places, and two more to a Joyful town. They walk in by the south avenue.",
                    "Nobody comes while the food store is empty, while the town is Weary or Angry, or for 2 days after a lost raid. If the store stays empty for 2 days, one citizen leaves each day until there is food.",
                    "With a Garden, Fountain, Market, Playhouse or Temple in its ward a House is comfortable. So is every House of a complete Homes ward. When most are, one more comes each dawn and a falling mood falls half as fast.",
                    "Five days in one job make a citizen skilled at it. A Granary, Workshop, Works, Market, Temple or Playhouse at level 3 makes its own kind of work better: the Planner says how when you raise it.",
                    "Citizens of the cities you hold come too, and 4 from the same city please it every day. On the People page click a House to see who lives there, or to move them.",
                    "Try this: build a Garden between your Houses and look at the People page again. It says how many come at the next dawn, or why nobody does.")),
            new Page("building", "Growing your town", List.of(
                    "Citizens lay streets out from the Hall: dirt paths at first, stone from town level 2. Streets stay within 4 blocks of the Hall's height, and they skip water and steep slopes rather than carving through them.",
                    "The Planner shows every plot: pick a building, see what it would earn there, click (see The town planner). Or take a Town Blueprint and right-click the plot itself.",
                    "Ring the Hall's bell to level up. Each level needs a tier material carried in person (16 logs, 16 copper ingots, 16 iron ingots, 32 redstone, then 8 diamonds) and materials from the stockpile and money from the fund.",
                    "Levels, citizens, districts and landmarks turn a village into a town, a city, a Great City and a Capital. The Hall lists what the next size needs. Empty Houses fill by themselves (see Newcomers).",
                    "Your DNA still counts: the chief can shape one body for the town's fighters and one for its workers, at the Totem or a Nest. Kin with those jobs grow into it over a day.",
                    "Citizens raise a Hall, a square and a wall, and make them grander with each town level. They never touch what you built. The leader picks the look and colour at the Hall (see Cities and their land).")),
            new Page("land_styles", "Cities and their land", List.of(
                    "Your town, the cities you hold and new rival cities are built in the style of their land: desert, snow, swamp, taiga, savanna or jungle. On other land they keep the ordinary style.",
                    "The look you choose for your town keeps its colour, lamps and special buildings in any land.",
                    "Rather have the ordinary style? Untick the land's style on the Hall's Look page, or type /town look land off. It is free, and you can turn it back on.",
                    "Citizens rebuild one building a day when a style changes, so a town or a city you won looks mixed for a while. Rival cities from before this was added keep their old style until a town holds them.",
                    "It matters in a siege. A swamp city stands on a deck with steps at its gates. Desert and Hermit towns have stone walls, so their gates take longer to break.")),
            new Page("town_planner", "The town planner", List.of(
                    "Press Plan on the town sheet to see your town from above. Pick a building at the bottom. Free plots turn green where its neighbours make it worth more and red where they make it worth less. Click a plot to order it.",
                    "Click a building that stands to change it. Raise costs what the Blueprint says. Move and Turn are free, but the builders put it up again first. Take down pays you back.",
                    "The pencil at the bottom right starts a draft: buildings you pencil in for free, even on the plots of your town's next size. The numbers are the order they go up in. Click one to change its turn.",
                    "Start building sets the builders to work through the draft. Each building is paid for only when they start on it. If they stop, the planner says what they wait for.",
                    "Try this: pencil in a House with a Works beside it, and read what each would do there before you pay. Cities you hold are here too: plan their wards, or leave that to the governor.",
                    "To use a design of your own for a kind of building, build it by hand on a plot and copy it with the Town Blueprint.")),
            new Page("wards", "Wards", List.of(
                    "Four plots together are a ward. In the planner, press the four squares at the bottom right, pick a purpose and click wards to paint them: Homes, Trade, Craft, Leisure, Arms or Green. Right-click clears one.",
                    "I choose leaves a ward to you. Citizens fill it has them put up what suits it, at the usual prices. They never touch the reserve: 100 materials and 1,000 [money], unless you change it.",
                    "They fill the ward nearest the Hall first. Take something down, and that ward is left to you. From town level 3 they also start homes in empty wards once 530 materials are in store, unless you pick no purpose and press I choose.",
                    "A painted ward counts as a district once a building that suits it stands, and districts make your town grow in size. Decorations don't count, so a Green ward never does.",
                    "Craft and Arms are loud: each House there costs 1 mood. Try this: paint one ward Homes and set it to Citizens fill it, then see what they build.",
                    "A ward is complete once all four plots hold what suits it, or decorations. It then has a name, a sign and a help of its own, like a show at dusk or a market every 3 days. Only the two of each kind nearest the Hall help.")),
            new Page("great_city", "A Great City", List.of(
                    "A city of your own can grow once more. It takes town level 5, 80 citizens, 4 districts and 2 finished Temples. The Town Hall lists what you still lack.",
                    "It happens by itself while your leader is on and near enough that the land 67 blocks each way from the Hall is loaded. Rival cities never grow this large.",
                    "A Great City is 115 blocks across, where a city is 81. It has 32 wards in place of 12 and 138 plots in place of 58. Its Hall gets a fourth floor.",
                    "Its land grows to 9 by 9 chunks round the Hall. The new wall goes up first, then the old one comes down. Your own blocks are never touched, and a Great City never shrinks back.",
                    "Try this: keep the town Joyful until 80 citizens live in it, and paint the wards you leave empty.",
                    "With 120 citizens and 4 Temples, a Great City becomes a Capital: 183 blocks across, 84 wards and 13 by 13 chunks. Citizens raise a great market, a temple square and a park in its corners, for free.")),
            new Page("own_buildings", "Raising town buildings", List.of(
                    "Get a Town Blueprint from the town sheet, or use paper on the Hall. Use it while looking at the sky to pick a building. Sneak and use it on an empty plot to turn it, then use it to build there.",
                    "Your Builders do the rest from the town's stockpile. A wild tree on the plot is felled for you. Anything you built there blocks the plot until you take it away.",
                    "Or build one by hand on a free plot, with a door and a roof, and set its work block down inside. It counts at once, and mends and moves like the others. It takes no materials, only the money that kind costs.",
                    "Work blocks: a bed for a House, composter for a Granary, fletching table for a Watchtower, cartography table for a Market, smithing table for a Barracks, anvil for a Workshop, jukebox for a Playhouse, blast furnace for a Works.",
                    "Use the Blueprint, set to the same kind, on a finished building to raise it: it gets taller and finer. The first use says the price, the second pays. Level 2 needs town level 3 and 8 iron, level 3 needs town level 5 and 4 diamonds.",
                    "Neighbours matter. Put a Works beside a House, and a Playhouse beside a House or the Hall. Keep a Works away from Playhouses and Temples. The Planner shows what each plot would earn and how its neighbours take it.")),
            new Page("scenes", "Scenes in a town", List.of(
                    "Walk through a town and look at its people. Those with nothing to do act out small scenes, and what they act tells you how the place is doing: a ring game, an argument, a queue at an empty stall.",
                    "Scenes go by the mood, the hour, what the city is known for and what has just happened there: a festival, a raid, a new banner. Some are meant for you. A city that likes you greets you, and one that doesn't turns its back.",
                    "Use someone in a scene to read what it is about. Stand in a circle for three seconds to join in. Its people look round and show you how they feel.",
                    "To have one where you like, craft a Scene Stand from a lectern, a painting and a lantern and place it on your town's land. Use it to choose the scene, sneak and use it to choose the hour. Citizens play it once a day.",
                    "They react too. When a building burns, two run over to put it out. They search ruins, and when a city is taken by force some of its people give themselves up in the square.")),
            new Page("cities", "Rival cities", List.of(
                    "Your Atlas came with your Town Hall; craft another from a map and a compass. It shows the rival cities around your town: 7 solo, 2 more for each extra member. Sneak-use it to survey for a resource node to claim.",
                    "Win each city your own way. Trade: run routes, then make its market keeper an offer for the city (Partner). Influence: build a Temple, hold feasts and songs, and impress its visitors (Befriended). Force: lay siege (Occupied).",
                    "Hold three quarters of your Atlas and the cities you never attacked surrender, unless another town stands by them. Come closer to a city on the Atlas to see what it likes and how far along you are.",
                    "A city that joins you flies your colour at once. Its citizens then rebuild it in your town's look, one building a day. The Hall's Towns page can tell it to keep its own look.",
                    "Rival cities act on their own: some raid, some send preachers to turn cities against you, some trade. They like you a little less for each city you hold, and leave you be while nobody from your town is on.",
                    "Its people talk. Those at work trade, find you troops, or take a crate or a candle. One a day wants help. Use anyone in the street with an empty hand for news. Ask three in a day and the city's numbers stay on your Atlas for 10 days.")),
            new Page("city_sheet", "The city sheet", List.of(
                    "Every city runs on the same few numbers. Come closer to a city you have met on your Atlas and point at the line under its name to see them, or press Its numbers in Towns for all of them and why they move.",
                    "Food is how many days its stores last. Order is the mood of its people. Garrison is its guards who are fit to fight. Militia is the citizens who join when it is under siege.",
                    "You see true numbers for 3 days after one of you was there, for 10 days if you talk to three of its people in a day, or always if the city is Friendly or yours. Otherwise the card only says how it looks from outside.",
                    "Try this: visit the nearest city, then read its card. Look at the Garrison before you plan a siege.")),
            new Page("civilizations", "Rival civilizations", List.of(
                    "Most rival cities stand in groups of two or three under one ruler. Each group is a civilization with a name and a colour of its own. Its ruler sits in the capital, its largest city as a rule.",
                    "What you agree with the ruler holds for every city of the civilization: pacts, treaties and tribute. While they are out on the roads, the capital's governor deals for them. Governors of the other cities tell you where the ruler sits.",
                    "The rest stays with each city: how it feels about you, gifts, words, trade, favours and sieges. So you still win the cities one at a time.",
                    "Besiege any city of a civilization you have a treaty with, and the whole treaty is broken. Its ruler thinks 50 less of you. The other cities don't turn on you for it.",
                    "A city you win leaves its civilization. If it was the capital, the largest city left takes its place and keeps what was agreed. With no cities left, the civilization has fallen.",
                    "Try this: open your Journal at Rulers. It has a page for every ruler and lord whose city you have met: what they hold, whom they fight and what they think of you. Win a ruler over first if you want peace with all their cities.")),
            new Page("colosseum", "The colosseum", List.of(
                    "Every city has a colosseum, inside the walls of the largest and by a gatehouse outside the others. Villages and towns have none. Its keeper stands by the front gate, and takes you to a far larger one of that land for each fight.",
                    "Now and then a city opens a championship for a weapon that is on show from the start. The more lords are in the city, the more often, and with three or more the prize is better. It stays open for 15 days.",
                    "Sixteen enter and fight in four rounds. Sides of up to four are drawn anew each round, half of them go on, and the last round is one against one. Up to three of your heroes beside you enter too, and other players' creatures may.",
                    "You have one try, in your own body, or send a hero beside you and watch. Your side is blue, with an arrow over each. Whoever is nearly beaten yields, and their side can still win for them. Wings, gliders and jump packs don't work there.",
                    "You can bet up to 150 on yourself before each round. The bets are paid only if you win it all, and early ones pay more. The champion also gains Influence with the city.",
                    "While no championship is open you can practise against thirty of the garrison. You are paid once a day for how many you beat. Others can watch a fight from the seats: speak to the keeper while one is on.")),
            new Page("war_map", "The war map", List.of(
                    "Use the Hall, press Your town, then War map. It is your Atlas with War chosen: each side's borders, the cities you have met, the lords and armies your town can see, and red banners where a siege or raid is due.",
                    "What is due is told at the top right. Click a city to read, at the bottom left, who rules its civilization and how it stands to you. Point at that line to read all of it.",
                    "To pin a plan, press Pin a plan and click the map, then write a few words, like Siege here at dusk. Any member may, 12 to a town. Everyone in town hears of it, or reads it when they are next on.",
                    "Whoever pinned a plan can take it down, and so can the leader, stewards and the Marshal. Click a captain of yours on the map to give them a duty. Guards and vehicles take no orders from the map.",
                    "Raid at dawn, beside a city on the Atlas, sends your garrison there at the next dawn. If it is as strong as the guards, it brings captives to your Jail and a tenth of the city's goods. The city and its friends think less of you.",
                    "Try this: when a raid is on its way, open the war map, see where it comes from and pin where you want everyone to stand.")),
            new Page("city_prices", "City prices", List.of(
                    "Every city makes goods from its land each day and uses some up. What it has plenty of is cheap there, about half the usual price. What it is short of costs twice as much, or more.",
                    "Use its market keeper, then Open the market. Wing people and burrowers have one outside the city too, with no toll. Click a crate, 16 of one item, then + to add it. You see how the price moves. Nothing changes hands until you press Trade.",
                    "Each crate you sell there makes the next one cheaper, and each you buy makes it dearer. A price you drove down takes weeks to recover, so go round many cities. The keeper has only so much to spend, and its purse fills slowly.",
                    "Bring goods in your bag or a town vehicle parked near by. You can sell weapons too. Orders shows which ones the city pays far more for. With a trade route open, crates you sell also fill your Trade bar, wanted goods fastest.",
                    "Caravans carry real goods from city to city, and you see on the cart how many. Rob one and its crates are yours, but the city that waited runs short and both cities think less of you. War, hunger and sieges make goods dear too.",
                    "Try this: buy what one city makes, then click it on your cart to see who pays most. The market only knows prices you have seen, so visit more markets. A governor's News ends with price news.")),
            new Page("workshops", "Workshops", List.of(
                    "A market keeper sells you a workshop in their city, one in each. Use the keeper and press Buy a workshop. Point at a kind to see what it makes, from what, and about how much a day at today's prices.",
                    "Each dawn it buys what it needs at that market and sells what it makes there. A fifth of what it has over the money it began with comes to your purse, wherever you are.",
                    "It costs a little every day, even when it stands still. That happens when the market has none of what it uses, when its goods are too cheap, or when the keeper has no money left. The keeper tells you which.",
                    "What it makes gets cheaper in that city. Buy some and carry it to one that is short, and you earn twice. You may own one workshop, and one more for every 75 points of Trading.",
                    "War takes it. If your town besieges its city, or fights the town that holds it, the workshop is gone with all it holds. Sell it first.",
                    "Try this: look for a city that has plenty of wheat and is short of leather, and buy a tannery there.")),
            new Page("own_caravans", "Your own caravans", List.of(
                    "Send out a caravan of your own. Come to a market keeper with one of your heroes beside you, press Send out a caravan and pick who leads it. A large one has more guards and carries more.",
                    "What you pay is what it trades with. It picks its cities by itself: it buys what is cheap in one and sells it where it is dear, like the cities' own caravans.",
                    "Each dawn you get a tenth of what it has over the sum it needs, and it pays its guards. When it runs low while you are on, your purse fills it up again, so call in one that only costs you.",
                    "More caravans on the same roads earn less each. A trade agreement with a land draws yours to its cities. It stays away from cities at war with your town, and from besieged ones.",
                    "Robbers go for a caravan if they are stronger than its guards. Then all it has is gone, and its hero is hurt for a day. It stands still and safe while nobody of your town is on.",
                    "To end it, open its hero's page, press Give a duty and call it in. It goes to a city near by and sells all it has. You get the money and your hero back.")),
            new Page("trade_agreements", "Trade agreements", List.of(
                    "Two lands can agree to trade with each other for 84 days. Use a ruler's governor, by the bell, press Trade and then Offer a trade agreement. The leader, a steward or an Envoy can.",
                    "Caravans go twice as gladly to a partner's cities, your own caravans too. Each time a partner's caravan visits a city you hold, 100 [money] goes to your town's fund.",
                    "A ruler says yes to a land about as rich as its own, with cities near by. It helps if it likes you. If it says no, the button tells you what is missing.",
                    "A land has two agreements at most. Rulers make them with each other too, and may offer you one. Saying no to that costs nothing.",
                    "Only war ends one early. If you attack a partner's city, or set another city against it, its ruler thinks 50 less of you. Rival rulers are slower to go to war with a partner.",
                    "Two rulers who both fear a stronger neighbour may become allies. Attack one and the other may go to war with you too. You are told so before you declare war. The war map and your Journal at Rulers say who is whose ally.")),
            new Page("buy_city", "Buying a city from its ruler", List.of(
                    "A ruler may sell you a whole city of theirs. It takes Trading 300, which you earn by buying and selling in cities' markets, and somebody who may deal for the town: the leader, a steward or an Envoy.",
                    "Press Bargain at the ruler's governor, by the bell of the capital, then Ask for, then A city. The price stands beside each. Make it fair lays down what is missing from your town's fund.",
                    "A whole city costs hundreds of thousands. Larger ones cost more, and so do those with tribes and those close to the ruler's other cities. How much the ruler likes you makes no difference to the price.",
                    "The leader can also lay down a city that your town holds: press Add, then A city. The ruler counts it by the same sum, so swapping cities is the cheap way to get one you want.",
                    "A city you buy keeps its garrison, its tribes and its stores. A ruler doesn't sell during a war with you, nor a city that a town is besieging.")),
            new Page("anthem", "Your town's anthem", List.of(
                    "Your town can have a tune of its own. The leader or a steward writes it at the Town Hall: open Mood, then Anthem, and put 8 to 16 notes on the sheet. Pick its speed, its instrument, its drums and what is heard under it.",
                    "Or play it in. Craft an Anthem Stand from a note block, a lectern and a banner, use it and choose Play it in. The next 8 to 16 note blocks struck within 8 blocks become the tune.",
                    "It plays at the Hall when the bell rings, a festival opens, a city joins or a member comes home after a day away, and at dawn in cities you hold. Vehicles sound its first notes when you take the helm. Having one lifts the town's mood by 2.",
                    "Every rival city has a tune too, slow and low in a Martial city, quick and bright in a Merchant one. The Hall's Towns page can turn off the tune of any town or city, for you alone, and the volume is on the anthem's own page.")),
            new Page("dealings", "Dealing with a governor", List.of(
                    "A rival city's governor deals with your town. Any member may give one gift a day from their own purse. A larger gift does more for your standing.",
                    "Your leader, a steward or the Envoy may say a kind word or a hard one, once a day, and may stop or restart trade. Once you have met a city, gifts, words and tribute can go by letter from the Atlas. The rest takes a visit.",
                    "Bargain: lay [money] and goods on the governor's table for goods, [money], an end to its trade with your enemy, or a war beside you. The other city takes that war as yours too, and breaking the pact costs money and a lot of standing.",
                    "Pay for a raid: a city raids a weaker one at dawn and carries off a fifth of its stores. It never raids a city that a town holds.",
                    "A hostile city stronger than your town may demand tribute. Pay, and it leaves you be for three days. Refuse, and it thinks less of you.",
                    "Cities come to you too: to stand together against an enemy, or to ask you to stop trading with one. Accept, refuse or bargain at its governor or by letter. Leave it for three dawns and that is a no.")),
            new Page("demands", "Demands on a ruler", List.of(
                    "What rival cities do to your town, it can do back. Visit a governor: when you can make a demand, the hard word becomes Be hard on it, with whatever you can ask of them now.",
                    "Demand tribute of a ruler whose cities are much weaker than yours. The wider the gap, the more likely they pay. If they pay, you must leave them be for 3 days. If they refuse, they may set themselves against you.",
                    "Ask a city that doesn't dislike you to stop trading with your enemy. You do it at the bargaining table, and it does so for 5 days, for 2,000 [money] at most.",
                    "Your leader can name a ruler your town's enemy for 6 days. Their cities think less of you and their enemies think more. It can't be taken back, so you are asked twice.",
                    "None of this works on another player's town or a city it holds. Try this: before you name an enemy, find out who dislikes them. They may agree to fight beside you.")),
            new Page("favours", "A governor's favours", List.of(
                    "A rival city's governor that thinks well of your town, standing 40 or more, grants a favour in its city's own way. Any member may ask. It costs a little standing, and the same governor grants one every three days.",
                    "A Martial governor lends soldiers who meet your next raid on the road. A Merchant lends coin to your town's fund. A Devout governor blesses everyone in your town who is on: they heal, and traders give them better prices.",
                    "A Builder governor sends stone and timber to your stockpile. A Hermit governor tells you where a city is that you haven't found, and puts it on your Atlas. A close governor, from 75, gives twice as much.",
                    "Ask any governor that isn't hostile for news: who has your town in its sights, raiders on their way, which cities have their eye on each other, and the weakest city near you.",
                    "A city you hold gives its large favour for nothing, whatever it once thought of you. Ask its governor there. The same screen shows the city's focus, and moves it to the next one.")),
            new Page("city_tribes", "The tribes of a city", List.of(
                    "Most rival cities have two or three tribes round them. They send the city food and carts of goods, and their chiefs offer recruits. Whoever holds the city has its tribes too.",
                    "A tribe left in peace grows, up to 12 people and their chief. A large tribe sends more food. A small one sends little, and its carts are half empty. Use the chief to hear how they are doing.",
                    "A raid drives two in five of its people away for good, and the tribe sends nothing for 8 days. Raid it again and again and hardly anyone is left, and its city goes hungry.",
                    "Win them over as you won rival tribes: play for them twice, bring two loads of what they are short of, or raid them. That raises your Influence, Trade or Force at their city. All of a city's tribes together fill a third of a bar.",
                    "Look after the tribes of a city you hold. Keep lords and robbers away from them, and help one that was raided when the city's priest asks. It recovers in half the time, and one of those who left comes back.")),
            new Page("town_name", "What people say of you", List.of(
                    "People talk about what your town does. In time it gets a name for being merciful or harsh, honest or faithless, generous or greedy, brave or cowardly. Your Journal's Town tab shows what you are known for.",
                    "Spare a city you took, let a captured leader go or save people from robbers, and you are merciful. Pillage a city, or raid tribes and cities, and you are harsh.",
                    "Do what governors ask and you are honest. Break a treaty, a trade agreement or a promise and you are not. Give gifts and deal with a city's troubles, and you are generous. Demand tribute or leave troops unpaid, and you are greedy.",
                    "Beat an army much stronger than yours or take a city, and you are brave. Call off an assault or pay a lord to let you pass, and you are not.",
                    "Governors and lords each care about one of these. Martial ones like the brave, Merchants the honest, Devout ones the merciful, Builders the generous. Hermits don't listen to talk. They greet you by it, and it changes their standing.",
                    "A city's market keeper, captain and priest each like two things in a town, and not always the good ones. Talk to them to learn which. A name doesn't fade. Only deeds of the other kind change it.")),
            new Page("hero_hearts", "What heroes think of you", List.of(
                    "Each hero cares for one thing. Kind ones can't bear raids and pillage, Honest ones broken promises, Generous ones greed, Brave ones giving up. Fierce ones like a raid and can't bear mercy.",
                    "Their page says what they care for and how they feel about following you. At a Playhouse you can read it before you hire somebody.",
                    "When your town does what they can't bear, they say so. Open their page to answer. Promise that it won't happen again and they feel better, but break that promise and it hurts twice as much.",
                    "If it goes on, they warn you. After that, once more is too much: a hired hero leaves you at the next dawn. Kin and companions of your own never leave, but they don't help you until you make up for it.",
                    "Do what they like and they feel better about you. One who is proud to follow you learns a quarter faster. Without new deeds, good and bad feelings wear off slowly.",
                    "Try this: before you hire somebody, read what they care for. If you live by raids, look for a Fierce one.")),
            new Page("march_events", "Your troops ask you something", List.of(
                    "Now and then your troops have something to ask you on the road. A line on the screen says so. Right-click one of them to hear what it is.",
                    "There is always a reason. The wounded can't keep up, the food runs low or gets old, two of them quarrel, a sentry fell asleep, or they want a part of what you won.",
                    "Point at an answer to see what it costs and what it does. Some are a gamble, and say how likely it is.",
                    "Some answers get around. Bury your foes or feed people who fled a war, and people speak well of your town. Take from the dead or send them on, and your heroes may mind it too.",
                    "They wait a day for you. After that they settle it themselves. It costs you little, but you miss the better answers.",
                    "Try this: when they ask for a share after a victory, pay them. Troops in high spirits fight better.")),
            new Page("road_help", "Help on the road", List.of(
                    "People remember help they did not ask for. Beat robbers who are near a caravan or a tribe's cart, and the city it belongs to likes your town more. So does the tribe.",
                    "Drive off a lord who has come to raid a tribe or to besiege a city, and they thank you too. If several lords came, all of them have to go first. They thank you once a day.",
                    "Whoever remembers you offers you better troops, and people in the street speak of it for two weeks. A city you hold grows more loyal instead. A city that is hostile to you thanks nobody.")),
            new Page("asks", "What cities ask of you", List.of(
                    "A city that likes your town may ask something of it. Talk to its governor and choose Hear its ask. The same city asks at most once in three days, and your town can have three asks open at a time.",
                    "It may want 16 of a good, a festival with it as guest of honour, a third city taken by force, or its trader seen safely to your Hall. Any member can take an ask on and do it. It is listed with your goals, with the days left.",
                    "Doing it pays your town's fund and the city thinks better of you. Letting it down costs more standing than turning it down. If things change so that it can't be done, it ends and costs nothing.",
                    "A trader walks after you and waits if you leave it behind. A city that is hostile to you may send robbers after it on the way, so don't go alone.",
                    "A city you hold asks for what it lacks when it is unhappy, for loyalty. Your own citizens do too: put right what they ask for, and your town's mood goes up at once.",
                    "A captain, market keeper or priest may have a real trouble: robbers near by, few guards, an empty market, a raided tribe. The city is less safe until it is over. Bring what they ask for, send a hero, or clear out the robbers' hideout.")),
            new Page("winning", "Winning a city", List.of(
                    "Fill a city's bar to win it, by Trade (blue), Influence (green) or Force (red). They don't add up: your best one fills the bar and the others are marks on it. A city's trait makes one way easier at first, so look at it on your Atlas.",
                    "Trade: talk to the city's market keeper to open a route, then deliver what its market board wants. The ruler must not think ill of you. Merchant cities start friendly, and Hermit ones start cold.",
                    "With the bar full by Trade, your leader, a steward or the Treasurer names the keeper one of five prices, once a day. Too low and the city refuses. Far too low and it thinks less of you.",
                    "Influence: build a Temple, sneak-use the city's Hall to invite it, then hold a Feast or a Song at your Temple's lectern at dusk. An unhappy city listens to preachers. A happy one throws things at them.",
                    "Force: plant a War Banner by day within 64 blocks of the city's gate, build engines there and sound the assault. A city taken so is wrecked but for its Hall, and its people rebuild a building a day.",
                    "Mind its face too, from Hostile to Allied. Hover it to see why it feels that way. A Hostile city's bar stops at half until gifts and deliveries mend it.")),
            new Page("held_cities", "Cities you hold", List.of(
                    "A city you won is yours to run. Open Your town and use the arrows by its name to go to each place you hold. Each has its own income, Mood and Defenders.",
                    "Use its Hall to lay it out. Pick a building, then click a ward. The city pays for it from its own stores, and its people build it. A ward in ruins takes nothing until they have put it up again.",
                    "Or let a hero govern. Click the governor at the top of its page and pick one of your heroes. They walk to its Hall and stay there. They add loyalty and income by their Providing skill.",
                    "A governor can place buildings for you too. Until you place something or tell a governor to build, nothing new goes up there.",
                    "Each dawn a held city sends goods and [money] to your town. One won by Trade pays more. One in ruins pays less until it is rebuilt.",
                    "Try this: use the Hall of the first city you win and place one building.")),
            new Page("ruler_visit", "When a ruler comes to you", List.of(
                    "Win a city and its neighbours take notice. After you have seen to your first one, the nearest ruler comes to speak with you, or sends for you.",
                    "The face over a ruler shows what they think of your whole nation, from Hostile to Allied. Hover it for the reasons, the largest first: how near you are, how many cities you hold and how you won them.",
                    "What they say is a warning. It names the city you won and the way they mean to take it: Force, Influence or Trade.",
                    "Answer as you like. A gift raises your standing with them, but you never have to give one. Walking away is an answer too.",
                    "Try this: hear the ruler out, then look at the reasons for the face. The first weighs the most.")),
            new Page("holding_city", "Holding a city", List.of(
                    "The three ways work on your cities too. A rival can buy one, win its people over or attack it. Your Atlas shows who is coming and by which way, a day ahead.",
                    "Trade: deliver what the city's market wants, more than they do. Influence: raise its Mood with a Playhouse or a party. Force: post soldiers there, so that it has more Defenders.",
                    "Can't go yourself? Press Send a hero beside the city on your Atlas. They trade, perform or guard there for some days. Any one answer pushes the bar back, and once their flag is off it, the city holds.",
                    "If you lose the city, its bars start where they stood, so it is easier to win back than it was to win.",
                    "Try this: when a rival leads a bar on your city, look at the city on your Atlas to see what each answer needs.")),
            new Page("routes", "Routes", List.of(
                    "A crew can carry goods for you while you do something else. Give a vehicle with a hold a guard crew, then use the Bone Whistle on it to send it out.",
                    "Send a Trade cart to a city your town has a trade route with, with full crates in its hold. The crew sells them there and comes home. Each delivery moves your Trade bar in that city.",
                    "To move goods between your own places, put down two Loading Posts and pick Run between two loading posts. The crew goes back and forth until you stop it.",
                    "A road makes the run faster, and rails faster still. Robbers wait on long roads, so give a rich load a guard.",
                    "Try this: send one loaded cart to a city, and look at your Trade bar there when it is back.")),
            new Page("boats", "Harbours and boats", List.of(
                    "A harbour is a Vehicle Workshop whose pad lies on the water. Put the Workshop on your town's land at the shore, facing the water.",
                    "The water must be deep enough for a hull, and open all the way to where you want to go. If your boat sits on the ground, move the Workshop further out.",
                    "Boats need a hull and sails or oars. One with seats carries your party, one with crates carries goods, and one with a ram can break the chain of a city's harbour.",
                    "Forward and back set the sails. A boat needs room to turn, so take sails in before you reach the shore.",
                    "Try this: sail to a shore you have not walked to, and step off there.")),
            new Page("what_flies", "What flies", List.of(
                    "With 4 cities, your own counted, your town may build what flies. The Workshop's editor has an Airship and a Biplane ready under Starters.",
                    "An airship hovers and goes anywhere, slowly. A biplane is fast, needs a road or water to take off from, and sinks if it goes too slowly.",
                    "What flies costs [cost:air] [money], the most of the three kinds. Jump climbs and sprint sinks. Come down slowly, or on a road or water: a fast landing on rough ground hurts the hull.",
                    "You can't fly over a city that isn't yours, except to a siege of your own. Your pilot is told in good time to turn away.",
                    "Try this: fly 200 blocks, land softly, and look at your Atlas for the cities you can reach now.")),
            new Page("festivals", "Festivals and visitors", List.of(
                    "Influence makes cities come to you. Each Temple pulls at the cities round your town every day. Districts, buildings and good neighbours make the pull stronger, and a grander rival close by makes it weaker.",
                    "Visitors from cities you have met walk in while you are near the Hall. One that passes a Granary or Market and sees a Temple goes home impressed. Greet it with a display its kind likes and it counts double.",
                    "For a festival you need a Temple, 120 food and 500 [money]. Invite up to two cities with the Hall's Towns button. Then at dusk use the lectern in the Temple and choose a Feast or a Song.",
                    "A Feast wants many kinds of food in a chest by the lectern: 4 for one star, 7 for three. In a Song the crowd asks for Call, Dance, Flare or Glow, and you answer with the same.",
                    "A banner, a jukebox or note block, and fireworks each help. You can hold a festival every 2 days.",
                    "When a city's Influence is at 75 and it has been your guest twice, hold one with it as the only guest. Win two stars and it joins you that night.")),
            new Page("tidepool_dangers", "Dangers and mates", List.of(
                    "Bigger fish hunt small Spawnlings. Slip into kelp, seagrass or sea pickles and a hunter loses you, unless it is right on top of you. A hunter also breaks off from a Spawnling that wears what it fears, such as a spark gland or spikes.",
                    "New swimmers come as you grow. A Ringfin circles three times, then darts in: bite it as it passes. A Leechling rides your back and drinks growth, never health. Dash, scrape past weeds or zap to throw it off, then eat it.",
                    "A Spitfry shoots slow spines that break on kelp, so put weeds between you. A Bloatfin swells when bitten: wait until it shrinks. A Linkworm can only be bitten at its tail, and a Driftjaw never gives up but anything outswims it.",
                    "Not all of them are trouble. A Popbladder bursts into food, a Seepling leaks meat as it flees, and a Pebbleshell can't be hurt: bump it and it flies into whatever is in its way. A Lurkjaw sleeps; a zap or a burst wakes it.",
                    "To try on new swim parts, earn 20 DNA and press [key:stance] to call a mate. Swim to it and the Swim Editor opens. Out of the water you dry out. Before full size, a Spawnling that dries out washes back to its pool.",
                    "Each time you grow, some of your hunters are outgrown: they turn and flee you, and become your food.")),
            new Page("tidepool_boss", "The Old One", List.of(
                    "From step 3 a huge shadow may glide past: the Old One. It only bites what swims into its mouth, until a Spawnling at step 4 bites it. Then it fights.",
                    "It gulps, pulling you toward it, sweeps its tail through its depth, and charges in a line. Each has a long tell. After each move one of its three weak spots glows for 3 seconds: only a bite there counts.",
                    "Every extra Spawnling makes it tougher. If nobody stays near for 10 seconds it swims off and heals. Everyone whose bite counted gets 60 DNA and a chance at its crest, a swim part found nowhere else. It comes back 3 days later.")),
            new Page("fighting", "Fighting", List.of(
                    "Wild creatures wind up before they strike. When one does, step aside: a lunge leaps where it aimed, so a late sidestep makes it miss.",
                    "Just before a creature strikes at you, its head glints. White can be braced or parried. Red can't, so get out of its way. The bigger the creature and the hit, the longer it winds up.",
                    "Alphas, giants and the apex have a stagger bar. Fill it with hits and the creature falls, stunned and open. Strike then.",
                    "Where you hit matters. Armoured sides take less and soft sides more, and a creature that has just struck is open for a moment.",
                    "Alphas, giants and apexes are bosses: the Boss fights page says how they fight. An alpha calls its herd at half health.")),
            new Page("bosses", "Boss fights", List.of(
                    "Giants and apexes have a tough hide. Their armour stops most of a bite and turns shots away. Dodge a big move, then strike while they pant, pale and with their head down. One opens about every 12 seconds.",
                    "A boss goes for whoever hurts it most. Healing, eating in its sight and getting someone up draw it too. It snorts when it turns on someone new, and charges or spits at whoever keeps shooting from afar.",
                    "It can't be hurt from where it can't reach you, such as a high pillar: your hits clang. Heal twice in its sight and it comes for you, and a hit leaves you Shaken, unable to heal for 6 seconds. Brace too often and it breaks your guard.",
                    "Bosses fight in phases. Each new one starts with a roar that throws everyone back and empties the stagger bar. A giant has two: from half health its stomp lands twice, and it throws earth at shooters.",
                    "An apex has three. In the second it links two moves, then rests longer. In the third it rests less and uses its signature move. The Undertow surges through water and pulls you in. The Highwing dives where its shadow falls.",
                    "Every extra player who does a boss real harm makes it tougher for that fight, so a crowd doesn't make it easy. Give each of you a job: one takes its eye, one fills the stagger bar, one keeps the others standing.")),
            new Page("skills", "Skills", List.of(
                    "You get better at what you do. There are fifteen skills, from 0 to 300, and each grows by being used. Press [key:skills] to see yours on your creature.",
                    "Skills of the body belong to the parts you wear. Without a tail or horns, or a part that shoots, that skill waits until you grow one. What you learned stays.",
                    "Fighting only teaches you against something that fights back. Animals in a pen, and whatever comes out of a spawner, teach nothing.",
                    "Minecraft's own ways teach too: mining ore, harvesting, cooking, taming, trading in villages and walking new land. Each 20 minutes played teaches only so much of one skill, however often you sleep.",
                    "New skills open with each stage. Your heroes have skills of their own, and for your party only the best of you counts.",
                    "Try this: press [key:skills], pick a skill and read how it trains.")),
            new Page("made_weapons", "Your blow and your weapons", List.of(
                    "Your blow is your body's. A sword, an axe or a mace in your hand adds a little, half a point at most. To hit harder, grow better claws, teeth or horns, and learn Claws by fighting.",
                    "From the Creature stage you can shape a weapon that your body wears: at your Nest open the editor, then Shape weapon. Bone ones come first. A tribe opens iron, a town diamond, and a rival city won netherite.",
                    "A made weapon counts whatever is in your hand, and then a sword adds nothing. Looting, Fire Aspect and Knockback on a held one still work, and so do shields and tools.",
                    "Enchanted books go on too. Wear the weapon, then sneak and use the book on an anvil, for 5 experience levels a level. It holds two, and one that adds damage: Sharpness, Smite, Bane of Arthropods, or Power on a shooter.",
                    "A blade of giant's bone sleeps. Parry, sidestep a blow or knock a big foe down to wake it, and your next Heavy move is a giant's: all the way round you, or straight through a crowd. Bosses fall sooner, but take no more damage.",
                    "Rival chiefs, giants and the apex are fights for your body. Arrows do half to a chief and never fill a stagger bar. All you have learnt and wear adds 60% at most.")),
            new Page("levels", "Levels and focus", List.of(
                    "All you do counts toward your level as well. Each level gives you a focus point to place, and every fourth an attribute point. Press [key:skills]: the top right says how many wait.",
                    "A focus point goes into one skill, up to five. You learn that skill faster, and its knot moves further along. Past the knot you learn slowly, and soon nothing.",
                    "An attribute point goes into Strength, Toughness, Cunning, Charm or Wits. It does the same for all three skills that hang from it, but less for each.",
                    "There are never enough for everything, so choose what you want to be good at. The stages behind you gave you your first points, by the way you played them.",
                    "Heroes have levels too. They place their own points, unless you say on their page that you will.",
                    "Every 50 points a skill offers two talents, and a last one at 300: one for you or one for your people, for good. The five skills of your body offer techniques, which are things it learns to do. Pick the skill, then press the gold button.")),
            new Page("tracks", "Tracks", List.of(
                    "Lords, robbers and traders leave tracks on their way. A party with a good scout finds them, and only you see what yours has found.",
                    "They show as footprints on the ground, or as a ribbon of scent if your nose found them, and on the Atlas. Stand by them to read what they tell: more with every 25 points, and sooner with the sense for it.",
                    "Your body decides what you notice. Keen eyes see further, and night eyes as well by night. Ears hear others you can't see. A nose finds scent in the dark, but not in rain. A feel for heat shows who is near at night.",
                    "Your Scouting grows with each track and hideout you find, on the road with a party, and as you walk new land. The best of you and the heroes beside you counts.")),
            new Page("evade", "Evade", List.of(
                    "Tap [key:evade] to sidestep the way you are moving, or backwards if you stand still. Hits pass through you for a moment.",
                    "Hold [key:evade] to brace. It stops light hits from the front and halves heavy ones; with a shell, plates or armoured legs it stops both. A creature over twice your size hits harder, and its heavy hits can't be held.",
                    "Start to hold just as a creature strikes and you parry: no damage at all, and it rests longer, wide open. Any hit that glints white can be parried.",
                    "It all runs on stamina, the bar over your health in a fight. With none left you are Winded, and can do neither for a moment.",
                    "Your parts change it. Sprinting legs dash, jumper legs hop over stomps, and wings sidestep in the air. Plates and stout legs brace for less, horns throw back whoever you parry, and quills hurt whoever bites your brace.")),
            new Page("stealth", "Stealth", List.of(
                    "Some parts let you hide, such as padded feet. Crouch and keep still to fade from sight.",
                    "Your next strike from hiding is an ambush and hits twice as hard. Sprinting, swimming, an ability key or being hurt gives you away.",
                    "Hunters already after you lose track once you are hidden, unless they are close.")),
            new Page("giants", "Giants", List.of(
                    "From level 2, a giant of a local species now and then wanders in. You feel it first: heavy footfalls, a tremor, and wild creatures running from it.",
                    "A giant roams for a few days and hits hard. It never notices a sneaking player, and players Allied with its species may walk beside it.",
                    "Fill its stagger bar to knock it down. Felled, it leaves DNA, a part sample, a great feast for your tribe and a giant's bone for each hunter. Or play to it and lead it home: raiders turn back that night. It leaves at dawn.",
                    "Giants come back in the Civilization stage and go for vehicles too. A vehicle with a horn, drum, harp or stage can charm one: for 90 seconds it follows you, spares your town and breaks the gates of a city you besiege.",
                    "In open sea, a Drifting Giant swims a slow loop and harms nobody who lets it be. Hurt it, and its tail sends out a wave: dash through it. It won't follow you out of the water, but then the fight is over.",
                    "In high caves, a Burrowing Giant sinks into the floor and comes up elsewhere. At half health it does so under whoever stays far off: when the ground shakes, step aside. A floor somebody laid stops it, but it shakes you off.")),
            new Page("wild_events", "Things that happen", List.of(
                    "Now and then the wild puts on a show. Each one warns you first: a sound, a sight and a line above your hotbar, ten seconds before it starts. Everyone near sees the same one.",
                    "At night, away from any Nest, a Night Lurker may come out of the dark: glowing eyes, a growl, then a big hunter. Torchlight and fire hold it off. Beat it with friends for DNA and a fang.",
                    "By deep water, a Tidemaw may lunge at the shore three times, then sink. It can't be beaten from land: brace or step aside, which pays a little DNA. Swim far out to sea and it may come up under you.",
                    "On a clear night, stars may fall. Rings on the ground show where they land. Each leaves a Starfall Shard to break for DNA, gone in ten minutes.",
                    "And sometimes a ship with nobody at the helm comes for one creature of a herd, often kin of your pack. Hit it and it lets go.",
                    "Hungry hunters may track you in the open: howls from two sides, then hunters from both. A storm sends herds to cover. And when you are losing a fight, an Allied herd close by may come to help, once a day.")),
            new Page("style", "Play style", List.of(
                    "The Status screen counts your friendly acts and your hunts. Late in the Creature stage, the way you lean gives you a play-style ability.",
                    "It goes on a key by itself, and the Moves page (hold [key:stance]) says which. It follows your lean until the stage ends, then stays.")),
            new Page("downed", "Going down", List.of(
                    "With a teammate close by, or a Loyal packmate that stands over you, a blow that would kill you knocks you down instead. You have a short while.",
                    "A teammate revives you by feeding you, and a packmate standing over you gets you up if it holds. Within 16 blocks of a Nest you may use, you get up by yourself in 10 seconds.",
                    "If the whole team is down with nobody to help, you all die. Leaving the game while down is a death too. To give up, hold [key:giveup] for two seconds.",
                    "When you die, you come back at your Nest as your species.")),
            new Page("orders", "Whistle orders", List.of(
                    "With a Bone Whistle in hand, hold [key:orders] to order your town's guards within 48 blocks: move, follow, charge, hold, or back to their posts.",
                    "Move and Charge go where you look. An order lapses after 10 minutes, or once you have gone.",
                    "Use the whistle on an empty vehicle and choose who drives: a companion, hero, guard or citizen near you. Use it again to give the crew an order: follow, park, go where you point, go home, or work at a city or a wellspring.",
                    "A crew drives itself, and gets there even when nobody watches. It waits while nobody from your town is on.")),
            new Page("spice_cave", "Spice caves", List.of(
                    "A Spice wellspring's spice lies in a cave about 40 blocks under it. Until somebody gets down there, your town gets none of it. One with no room for a cave gives its spice above ground.",
                    "Take the wellspring first, then dig a tunnel 3 wide. Wheels need slabs to climb: half a block at a time. A Boring wagon does it all: hold the jump key to dig ahead, and look up or down to slope the tunnel.",
                    "The bore needs coal in its hold, and lays rails and torches from there too. It stops near water, drops, anything built and other people's land.",
                    "Drive a vehicle into the cave and stop, and it loads there. Your harvester crews know the way from then on.",
                    "Lay rails from the cave to your town and ride a Rail car home with a load. If nearly all of the way was on rails, that wellspring loses half as much for the next 10 days.",
                    "A rival city that holds a Spice wellspring digs a ramp to the cave in 3 days. The ramp stays when you take the wellspring.")),
            new Page("wellsprings", "Wellsprings", List.of(
                    "Wellsprings are a few rich sites in the land between the rival cities. Your Atlas marks each with a drop: pale is free, gold has a city on its way, red is held, green is yours.",
                    "Place a Claim Post within 12 blocks of a free wellspring to take it. It needs no survey, counts toward your cap and fades if nobody visits. The wellspring fills up a little each dawn, but gives your town nothing until someone fetches it.",
                    "On foot, stand still by its goods to load an armful and carry it to your Hall. A vehicle driven there and home brings more. A harvester, one with a tap rig, goes back and forth by itself. A third of each load is lost on the way.",
                    "Rival cities want wellsprings too. A city without one sends its people to the nearest free one and holds it 3 days later. Your town is told when they set out, so you can get a post there first.",
                    "A city's wellspring is guarded. Talk to a guard, or send a vehicle: a trader buys it or bribes the guards, and a preacher wins its people over. Your Claim Post then goes up there. You can also beat the guards, or win the city.",
                    "Another team's wellspring is safe behind its Claim Post. Use the post with an empty hand to offer to buy it. Only a war between your towns lets you break it.")),
            new Page("travel", "Roads and travel", List.of(
                    "Open a trade route at a rival city's market. Ride a road or rail to the city to raise the route's grade: a Trail counts 1 delivery a day, a Road 2 and a Rail 3.",
                    "Place a Signal Post in your town and one in each city you hold. Once a Road or Rail route joins them, use a post to pick a destination, then sneak-use it and stand still for 5 seconds to travel.",
                    "Robbers prey on trade routes. A Waystation costs your town 20 materials and guards every route that passes within 64 blocks, for 128 blocks either way.",
                    "Your first ride to a city with an open route draws the line of your road. Hang a shovel on a job board and an Earthworks citizen paves it each dawn from your town's materials. A finished road counts as a Road.",
                    "The crew waits at a wide crossing, a steep rise or a hill, with a Road Marker. Sneak-use the marker to pay for a bridge, a cutting or, with a Shaper's Hall, a tunnel. Or build it by hand, or walk a new line with a Survey Flag.",
                    "From Town size you can build a Shaper's Hall. Mark ground on your land with a Shaper's Stake, and your Earthworks crew levels, smooths, raises or lowers it for materials, one order a day.")),
            new Page("vehicles", "Vehicles", List.of(
                    "Build a Workshop from its Blueprint at the Town Hall. Then place a Vehicle Workshop on your town's land. The 9 by 11 blocks before it are its pad: vehicles are built, changed and scrapped there. Boats need a pad on water to sail from.",
                    "Use the Vehicle Workshop to build a vehicle from parts, as you build a ship: a body, a bench, and wheels, legs or a hull. Build a starter as it is, or change it first. Chests by the pad and your town's wood help pay. Try it drives it first.",
                    "A heavy vehicle needs a large body or engine. Turning needs speed. Forward and back set a boat's sails, jump sets all. With 4 cities your town can build balloons, and planes, which take off from a road or water. Jump climbs, sprint sinks.",
                    "Vehicles cost [cost:land] [money], [cost:sea] at sea, [cost:air] in the air, then [cost:day] a day. A city fits 6 of each, a house 1, up to 36, and 2 harvesters. A quarter off: Martial war, Devout preachers, Merchant trade, Builder harvest.",
                    "To preach, park a vehicle with a horn, drum, harp or stage within 24 blocks of a rival city. Press [key:power] aboard to play a set: good calls win citizens, failed ones anger the crowd. Left to itself it wins a few. They drift back after.",
                    "A wrecked vehicle can be built again. Its cargo and half its parts wait in the wreck for 7 days, and the Atlas or a compass in your hand shows where. A Builder's Mallet mends a vehicle on the road with what it is made of.")),
            new Page("own_vehicles", "Vehicles of your own", List.of(
                    "In the Civilization stage a Field Workshop lets you build up to 2 vehicles of your own. It needs no town. Set it down where the 9 by 11 blocks before it are clear, and use it as you would a Vehicle Workshop.",
                    "Your own vehicles cost nothing a day and take none of your town's room, but they can't carry weapons. Your town and your team may drive one and open its hold. Only you can change it, scrap it or empty its wreck.",
                    "Nobody can hurt your vehicle unless their town is at war with yours, and on your own land not even then, outside a siege. If you live in no town, no other player can hurt it at all.")),
            new Page("hauling", "Hauling", List.of(
                    "Vehicles are quickest on a road: paths, gravel, stone and planks add 2 to their speed. With crates aboard one goes 10 at most on a road and 6 off it, and rough ground slows it further, so a road between two places that trade pays.",
                    "A Loading Post moves goods between the chests that touch it and a vehicle parked within 7 blocks. It empties the hold until you use it with an empty hand, then it fills it. An arrow on it shows which.",
                    "Use a post with an item to have it move only that, up to 9 kinds. Use it with one of them to take that off again. Sneak and use it with empty hands to have it move anything. It serves the vehicles that whoever set it down may use.",
                    "A guard crew can run between two posts by itself, 18 blocks apart or more. Use the Bone Whistle on your town's crewed vehicle, pick Run between two loading posts, then where to load and where to unload. It waits at each.")),
            new Page("farm_vehicles", "Farm vehicles", List.of(
                    "A farm wagon works a field as you drive. Its Reaper cuts ripe crops in a strip 3 wide, plants them again and puts the rest in the hold. Its Seed Drill tills the ground behind it and sows seeds from the hold.",
                    "A Saw fells the tree you drive into and takes the logs aboard. It plants a sapling from the hold in its place. It leaves anything built alone.",
                    "A Pen carries 4 animals or village folk. Stop by them and tap [key:jump]: they board. Tap it again where you want them, and they walk out.",
                    "A Trawl Net fills by itself as a boat goes over water 2 deep or more.",
                    "Tap [key:jump] at the helm to start a Reaper, Seed Drill or Saw, and again to stop it. They work only with a driver or crew, on your own land or land that is nobody's, and stop when the hold is full.",
                    "A vehicle has one such part, but a Reaper and a Seed Drill go together. The Yard has a design ready for each, under Starters.")),
            new Page("road_vehicles", "Roads and comfort", List.of(
                    "A Paver lays a road 3 wide as you drive, from stone, bricks or gravel in the hold. Where there is a gap of up to 8 blocks it lays planks from the hold. It changes only natural ground, on your own land or land that is nobody's.",
                    "Tap [key:jump] at the helm to start a Paver, and again to stop it. Wheels go faster on a road.",
                    "A Bore Head digs a tunnel 3 wide wherever you could dig by hand. Hold [key:jump], and look up or down to slope it. With coal in the hold it digs, with rails it lays a track, and with torches it hangs one every 8 blocks.",
                    "A Bunk sleeps 2 riders. Press [key:power] aboard at night, by the same rules as a bed. The vehicle can go on under way, and you still respawn where you did before.",
                    "A Galley is a furnace and a crafting table. Hold [key:power] aboard to use them. The furnace goes on cooking as you drive.",
                    "Nothing a mob does with claws or arrows gets through a closed iron cabin: the vehicle takes the blow instead. What explodes still hurts you.")),
            new Page("low_cities", "Cities below", List.of(
                    "Once you have a town you hear of two free cities. One stands on the sea floor and one in the caves. Your Atlas shows where, and each has people of its own that live there.",
                    "The one in the sea shows its towers and a lit mast over the water. Swim down through the opening in its landing stage. In the light of its conduits you can breathe, and the bubbles beside it lift you back up.",
                    "The one in the caves has a gatehouse on the land over it. A stair goes all the way down to its streets.",
                    "Trade there and do what the chief asks, as in any city. Nobody can besiege a free city. The town with the fullest bar there, at least 25, holds it and takes double tribute.",
                    "Each city has a trade gate on the land side: a Sea Gate on the landing stage, a Cave Gate before the gatehouse. Its keeper trades for the city, for a toll of one part in ten. The town that holds the city takes the toll and pays none.",
                    "The sea has fish, ink and prismarine, the caves metal, coal and amethyst. Both pay well for wood, wheat and wool, and land cities for prismarine and amethyst. At 20 and 60 crates a gate grows, and routes there carry one more crate a day.")),
            new Page("charters", "Charter cities", List.of(
                    "Your Town Hall grants a Charter at level 3 and another at level 5.",
                    "Place a Claim Post on a resource node at least 256 blocks from your Hall and from any city (sneak-use your Atlas to survey for one). Use the Charter on that post to found a city of your own there.",
                    "A Charter city grows on its own, under a governor. Ride a road to it to link its Signal Post.")),
            new Page("defence", "Guards and raids", List.of(
                    "A Barracks gives your town 4 Guard Posts. Place them on town land. A post says where a guard stands, and its own body how it fights. Put posts up high for guards that can shoot.",
                    "A Watchtower sees raids coming a dusk earlier. With a Bone Whistle in hand, hold [key:orders] to order your guards. Sneak and use a helmet or chestplate on a guard to equip it.",
                    "Your town can have siege engines. Craft a Ballista, Wall Catapult or Fire Pots and set it on a bare Guard Post. The ballista and pots need a high post; the catapult works anywhere. The post's guard works it when raiders come.",
                    "On the day of a raid the city's army walks to your town, to be there by dusk. Meet and beat it on the way and there is no raid: see Meeting an army.",
                    "Raiders want your square, by the Hall. If they hold it alone for 2 minutes they carry off a fifth of your goods and food, and some money. Guards on posts halve that at best. Last to dawn or beat them all. No raid can take your town.")),
            new Page("squads", "Your troops", List.of(
                    "Your tribe's fighters are your first soldiers, in the fighter body you shaped. Soldiers eat in place of wages. They aren't citizens and don't work. They count in stacks: 12 Sand Levies are one row. Companions and heroes are never troops.",
                    "The troops at home are your garrison: 6 at the Hall, and 50 more for each level of a Barracks. Press [key:party] there and Recruit a citizen to make one a soldier for free. Each House can send 4 in all. Hire others abroad: see Recruiting.",
                    "Your first 6 soldiers eat nothing, wherever they are. Each other eats 3 food a day from the town's store, and twice that on the road. Hungry, they are slower, then stay home, and from the third day some fall ill. Nobody leaves for it.",
                    "The garrison stands at your Guard Posts and by the Barracks. While somebody is in town you see 8 to 16 of them, and up to 24 during a raid. As one falls, another takes its place. Some citizens take up arms too: your militia.",
                    "A companion who lives in your town can lead the garrison, which makes it learn faster. On the Party screen, Choose a companion to drill them picks one.",
                    "Try this: build a Barracks, recruit a citizen, then place a Guard Post. To take troops out into the world, see Your party.")),
            new Page("heroes", "Heroes", List.of(
                    "A hero is one of your kin or a companion with a name and skills of their own. They follow you, never a troop's orders. You can have 1 of your kin and 3 companions.",
                    "To raise one of your kin, open People at your Hall, pick someone you hatched and press Hero. It costs nothing. In a city, the tavern keeper at the Playhouse knows who is for hire.",
                    "Leading, Scouting and the way they fight grow on the road: with days beside your party, blows struck and the way walked. Leading makes room for more troops.",
                    "Trading grows when you trade with them beside you, Providing when they lead a crew or the garrison, and Healing when they work as a Healer or troops are hurt.",
                    "At 50, 100, 150, 200 and 250 a skill offers two talents, or a technique or two for the way they fight. Choose one, for good. Press [key:party] and click a hero to see their page: a gold skill has a choice waiting.",
                    "A hero who is knocked out and gets no help is hurt for a day, then comes back to your Nest, your town or Storage. A hired one wants pay each dawn and leaves after 3 without.")),
            new Page("captains", "Captains and governors", List.of(
                    "One of your heroes can lead a party of their own. Press [key:party], click them, press Give a duty and choose Lead a party. Then move some of your troops over to them. How many they can lead grows with their Leading.",
                    "Open the war map to see their tent. Click it, then Give a duty: follow you, guard a place, patrol a road, or go with a townsmate or a city's trader. They go there by themselves, but wait while you are off.",
                    "They fight weaker armies that come near, bring home captives and send you what they find. They run from stronger ones. On a road they patrol they drive off robbers. When they are with you they join your battles.",
                    "With many hurt, little food or all the captives they can hold they go home by themselves, and come back once all are well. One who loses is hurt for a day and their troops go home. To end the duty, choose Go home.",
                    "A hero can govern too: one who lives in your town can govern it, and one who is with you can govern a city your town holds. The better their Providing, the more loyal the city or the happier your town. Some talents raise its income.",
                    "Try this: give a hero eight troops and have them guard your town while you travel.")),
            new Page("recruits", "Recruiting", List.of(
                    "Hire troops from other peoples. In a city or village speak to its governor, or to the chief of a tribe, and choose Recruits. Your town's fund pays, and whoever you hire joins your party at once with food for 3 days.",
                    "A city has four people who offer troops, a village two, a tribe one. Each has up to three. Click one twice and they walk over to you, or press Take all. Look at the fund and what they eat at the top, then press Hire.",
                    "The first place is open to anyone but an enemy. The second needs a standing of 10 and the third 30, and the best troops wait there. Trade, gifts and missions raise it.",
                    "Each of them finds one new recruit at dawn. Whoever isn't hired gets better: a tier every 3 days, up to III, or IV in a city where a ruler sits.",
                    "A place that came over to you in peace asks half. A village or tribe you beat can be made to give everyone it has for nothing, once a day, but thinks less of you for it.",
                    "They are that place's own species, with its land's troops. Press Troops, or right-click a recruit, to see what they become and whom they are good against.")),
            new Page("squad_upgrades", "Better troops", List.of(
                    "A stack earns experience from every blow it lands, won or lost, from drill at the Barracks and from weapons you give it. Drill teaches Levies the most, and nothing above tier III. Click a stack at home or in camp, then its +.",
                    "A troop's number is its tier, from I to VI. The name over them on the Party screen says how many are ready. Click them, then the button that says what they become. The town's fund pays.",
                    "Two arrows mean two ways to go. You can send some of a stack one way and the rest the other. Every land has troops of its own, and a species' body decides which line it starts on.",
                    "A grey arrow says on hover what is missing: a level 3 Barracks from tier IV, a body part you haven't found, or money.",
                    "Many who fall die, won or lost: 9 in 10 of tier I, 6 in 10 of tier VI, half that in a party with a healer in town. The others are hurt, a red drop. 15 mend each day at home and 5 on the road.")),
            new Page("march", "Your party", List.of(
                    "Press [key:party] near your Hall. Your garrison is on the left and your party on the right. The arrow on a row moves one troop across, Shift moves 5 and Ctrl moves all. Press Done to set out.",
                    "A party holds 30 troops, 25 more for each level of your town above the first, and 20 more with a Marshal. You may take more, but morale falls and a quarter of those too many leave each day. Your companions come along and don't count.",
                    "A banner bearer walks behind you for all of them, with up to 8 more outside cities and towns. The number on the flag is how many march. They are as fast as the slowest troop, and don't follow you through a portal or to space.",
                    "They pack food for 3 days from the town's store as they leave, and each eats as much a day as a citizen does.",
                    "Morale goes from 0 to 100. A win raises it a little. A loss, hunger, no pay or too many troops lower it. The higher it is, the longer they stand in a battle. Under 10, some leave each day. Point at it to see why.",
                    "Away from home the Party screen, or [key:orders], tells them to follow you, camp or go home. Strike a tribe's camp with them near and they join in. If you leave the game they wait 5 minutes, then go home by themselves.")),
            new Page("party_goods", "What your party carries", List.of(
                    "Troops carry things for you. In your inventory, click Party at the top to see what they have. Personal is your own inventory, and works as it always did.",
                    "Shift-click a thing of yours to hand it over, or press Store all I carry to give everything but your hotbar. Your party has no slots: it counts what it has, and you can search it.",
                    "Each healthy troop carries one stack, a Hauler five. Horses and camels carry one and donkeys, mules and llamas with a chest five: lead them near and press Bring animals along. Point at the bar to see who carries what.",
                    "A party that carries too much is slower on the road, and at twice its limit nothing more goes in. You are never slowed yourself.",
                    "Markets, bargains and people in cities take what they need from your party too, and troops eat from it. Press Keep on what nobody may use. Bread, meat, fish, plants and sweets each lift morale by 2, if there is one for every 8 troops.",
                    "Your party keeps everything when you die or it loses. Sent home, it leaves it all at your Hall for you or your next party.")),
            new Page("meeting", "Meeting an army", List.of(
                    "Rival armies walk the world. A city that means to raid you sends one on the day of the raid. While your own army is with you, you are told of a hostile one within 96 blocks. Look for its banner bearer.",
                    "Come within 40 blocks and its bearer speaks. Choose Fight, Tell them to go home, or Turn away. If you say nothing for 30 seconds, an army as strong as yours attacks.",
                    "They go home if you are three times as strong, but troops of a Martial city never do. You can turn away if you are faster or they don't want the fight. Then you have 5 minutes' peace.",
                    "Beat an army on its way to raid you and there is no raid. Its city also has fewer guards until its troops are well again.",
                    "With no army of your own a rival army mostly leaves you be. One bound for your town may chase you for a while if you come close, so keep your distance.",
                    "Large armies fight on a battlefield: see Battles. With fewer than 6 on a side, or 16 in all, it is a small fight on the spot. Go 80 blocks from it and you have lost.")),
            new Page("hideouts", "Robbers' hideouts", List.of(
                    "Robbers live in hideouts by the roads between cities. By night a band goes out for traders, and carries what it takes home. A good scout spots a hideout from afar, and anyone within 40 blocks. Your Atlas then shows it.",
                    "Take troops along, walk up to their fire and right-click one of them. You see how many they are and what they hold. Attack leads your troops in. Send your troops lets them fight without you, which costs more of them.",
                    "Only 10 of your troops go in with you, the best first: more would be heard. Your companions fight too. Go 80 blocks from the fight and you have lost.",
                    "The chief comes out last with up to 3 others and offers to fight you alone, and is much tougher then: compare your health. Win and the others give up. Lose and you live, but the fight is lost. Say no and everybody fights.",
                    "When the hideout falls, the stolen crates lie at the fire, the chest goes to your town's fund and you may take captives. Both cities on that road are safer and like you 5 more, and no robbers come there for 5 days.",
                    "Lose, and your party goes home. Those you beat are missing there until others join, 2 each dawn. A hideout nobody clears is left after 8 days.")),
            new Page("deserters", "Deserters", List.of(
                    "Beat a big army and some of its troops run for good. Those deserters hide by a road near by and rob whoever passes. They are trained troops and stronger than most robbers.",
                    "Your chat says which road they are on, and the captain of the city there asks for help and knows where they hide. Lords who are strong enough hunt them too. After three days they give up and are gone.",
                    "Right-click one of them to talk or fight, as with any robbers. Whoever gives up is your captive, and may join you as the troop they were.")),
            new Page("captives", "Captives", List.of(
                    "Win a fight with your party, and the foes knocked out are caught. You choose who comes along. They follow no orders and fight for nobody. Nobody with a name is ever taken: companions, kin, governors and chiefs always get away.",
                    "Your troops guard them: one captive for every 2 troops. Those beyond that get away at dawn. If your party is beaten, all of them go free.",
                    "Press [key:party] and choose Captives to see them. The Jail is on the left while you are near your Hall. A Barracks raised to level 2 has one, with room for 16. Raiders your town beats off are put there too.",
                    "Captives eat as troops do. Each dawn some offer to join you: about 4 in 10 of tier I, and hardly any of the best. Click the gold + on their row to take them in as troops, for free.",
                    "Any city or village buys captives. Speak to its governor with them beside you. It pays a quarter of what recruiting them costs. The money goes to your town's fund. A city can only spend so much a day.")),
            new Page("won_field", "A won field", List.of(
                    "Win a battle, then hold F while you hold [key:orders] to look over the field. You see your captives, the spoils and what it cost. After a small fight this comes by itself.",
                    "Your town's fund has the money already: a fifth of what recruiting the fallen foes costs.",
                    "Press Choose. First come the captives. Click one for its price in a city. The arrow on its row takes it along or lets it go free. Take all picks the best you can guard.",
                    "Then come the spoils: weapons, food and the goods their city is known for. Each troop who isn't hurt or dead carries one load: a weapon, 8 food or one of a good. The rest is left behind.",
                    "Point at a weapon to compare it with what you fight with now. Once home, put it on at a Nest: open the editor, then Made parts. A companion can wear it too. Or salvage it there, or sell it at any market.",
                    "Go home without choosing, and your troops carry the best that fits.")),
            new Page("battles", "Battles", List.of(
                    "A battlefield is a piece of land like the one you met on. You have a minute to form up behind the gold line. Then the horn sounds and both sides may cross it.",
                    "Banners mark the edges. Stay outside them for 30 seconds and you have left the battle, which loses it. It ends when one side has nobody standing, and 10 seconds later you are back where you met.",
                    "You can't die there or lose items, and you can't change the land. If you fall you wake behind your line: you may still give orders, but not strike.",
                    "Troops watch each other. Each one loses heart when a friend falls or runs, most of all a captain, and takes heart when a foe does. Whoever has none left runs. Blows from behind also hurt far more. So hold them in front and go round.",
                    "Troops with shields shrug off shots from ahead. Rams and maulers break shields. Horned troops stop a charge. Runners catch those who shoot.",
                    "Many who fall are only knocked out and come home hurt. Others die. A Healer in town saves more, and your own blunt blows, from a tail club or ram horns, knock foes out.")),
            new Page("battle_peoples", "Peoples in a battle", List.of(
                    "Before a battle the talk tells you the ground, the hour and how the other people holds. If they don't suit you, turn away and meet them at a better hour or place.",
                    "Most peoples are awake by day. Those with night eyes wake at night, and hidden hunters at dusk and dawn. Out of their hours troops see half as far and lose heart sooner.",
                    "Water slows whoever can't swim, and mud heavy bodies. Fliers told to go round cross over the foe, but not in rain or under trees. Diggers go under, but not through stone. Swimmers strike harder from water and hide in it, so send them there.",
                    "Each people breaks in its own way. A Herd runs when its leader falls, but never at home. A Hunting pack tires of a long even fight. Tanks never run, but strike weaker once worn down.",
                    "Your troops go for whoever you strike, and round to its back. If your body can frighten, your roar also scares foes near you, the smaller the more.",
                    "Try this: bring a Herd's leader down first, and fight a people of the day at night.")),
            new Page("battle_defences", "Defences in a battle", List.of(
                    "Before the horn you can lay defences: Field Stakes and Barricades. Craft them at home and bring them along in your pack.",
                    "Hold one and right-click in your own zone. A ghost shows where it would stand. Left-click takes one up again. Your side may lay 4 on a small field and up to 8 on a large one.",
                    "An enemy charge that runs onto stakes stops dead, and hurts itself. On foot they only slow. A row breaks after 3 chargers, and your own riders know the gaps.",
                    "Nobody walks through a barricade. Shots do half to whoever stands right behind it.",
                    "Win, and those still standing are back in your pack. Lose or leave, and they are gone. The enemy lays its own, and a city of level 4 or 5 lays the most.",
                    "Try this: stakes at the sides for their Runners, and a barricade before the ones of yours who shoot.")),
            new Page("battle_orders", "Orders in a battle", List.of(
                    "You needn't order anyone: captains lead their groups until you do. Tap [key:orders] and everyone comes to you.",
                    "Hold [key:orders] and press 1 to 7 to pick a kind of troop, or 0 for everyone. Left click sends them where you look, and dragging draws their line. Right click sends them at a group of foes. Scroll changes their shape.",
                    "Still holding it: Q follow me, E charge, R hold, F fall back, C shoot or hold fire, and G hands them back to their captain. Hold F for a second and your army leaves the field, which loses the battle.",
                    "Press Tab or the middle mouse button while you hold it for a wheel with every order: go round the left or right, wait in reserve, and Plans, which tell all your captains how to fight.",
                    "[key:map] opens the battle map, where you can see every group you know of. A small map shows while you hold [key:orders].",
                    "Try this: hold your shields in front with R, send one group round the side, and press E for all when the foe turns to face it.")),
            new Page("siege", "Laying siege", List.of(
                    "To take a rival city by force, plant a War Banner by day within 64 blocks of its gate. Use it to build engines, then to sound the assault. It has no time limit: the city is yours once every defender is down or has run.",
                    "Its defenders wind up each blow, so step aside. Only two at a time strike at one of you while the others try to get behind you. One can dodge or brace against a companion's signature move, at most once in 8 seconds.",
                    "Bodies open a city. Grasping arms, clawed feet or six legs climb its wall. Horns, tusks, clubs or a big heavy body ram its gate. Bring both kinds of creature, and they go to their work by themselves. Anyone who loses heart runs.",
                    "A walled city has siege engines: ballistae on its gatehouses and corners, and in a full city catapults behind the wall and fire pots over the gates. Each falls silent if its crew goes down. Siege vehicles says how to break them.",
                    "A city with open water by a gate has a harbour there: a chain, two ballistae and patrol skiffs. A boat with a ram on the chain opens the gate. Get off a barge at the quay and your party steps onto the docks.",
                    "While a banner stands, nobody changes the land within 24 blocks. Fliers cross the wall and Diggers go under. Most cities throw nets, winged ones fly up at you, and Burrowers have roofs. Your own wings open once the assault is on.")),
            new Page("siege_orders", "Leading an assault", List.of(
                    "With troops you both form up first, for up to a minute, and nobody shoots. Hold [key:orders] and press B to blow the horn and begin at once.",
                    "Your troops go in by themselves. To lead them, hold [key:orders]: 1 to 7 pick a kind of troop and 0 everyone, then left click sends them where you look. Q is follow me, E charge, R hold and F fall back.",
                    "Click a gate, a place where yours climb, a siege tower or a broken wall and they go in there. Only creatures that climb can go up the wall. A guard at the top throws them down after 6 seconds, unless somebody stops it.",
                    "C tells them to shoot or hold fire, and G lets them think for themselves again. Hold F for a second and your party leaves the assault.",
                    "Those who ram charge the gate, four at a time. A blow on the way spoils a charge, so keep the guards off them. Four troops bring each siege tower to the wall and two work each catapult. Take the driver's seat to steer one yourself.",
                    "Try this: if your own body climbs, walk into the wall during the assault and go up. If it rams, sprint at the gate and strike.")),
            new Page("siege_ends", "Assault, hunger or a sally", List.of(
                    "The defenders are its real garrison. Up to 100 fight at a time, and others step in as they fall. Use your War Banner twice to call an assault off. If one fails, those you beat are missing next time.",
                    "Each day somebody keeps your camp, the city eats a day of its food. Grazers hold out long and meat-eaters don't. Burrowers bring food in by a tunnel until somebody in your camp digs. With none left, a tenth of them weaken each dawn.",
                    "All of the garrison comes out for your banner when it is more than twice as strong as your camp, or half as strong again while a lord of its side fights you. Send some troops away to draw it out, then meet it in the field.",
                    "Catapults at your camp throw a stone a minute at the walls and the nearest gate while somebody is there. Walls that are down to nothing break open beside that gate, and later on its other side. Everyone can walk in there.",
                    "Lift the siege on the siege screen calls it all off. The breach is closed at once, but the walls take 25 days to mend all the way. The troops you beat are gone until the city has hired others.",
                    "Try this: look at How to take it on the siege screen. It says how each way looks for the party you have with you.")),
            new Page("city_taken", "A city you took", List.of(
                    "When you take a city you say what becomes of it. Mercy takes nothing. Pillage takes a fifth of its goods and its market keeper's money, but costs loyalty. Devastate takes twice as much, costs more, and the city drops a level.",
                    "Open the Party screen there with [key:party] to see its garrison. On that day you can make its beaten troops captives or let them go. Whoever you leave guards the city for you, and your own troops can stay too.",
                    "The city feeds them. Set a limit there, and once the city has a governor it hires one troop a dawn from each of its voices, as long as the garrison stays within it.",
                    "With loyalty under 50 the city pays less, and under 25 nothing. Then it rebels about one day in four, unless one troop for every 6 citizens guards it or you are there. Troops don't make it any more loyal.",
                    "Try this: before you leave a city you have just taken, look at how many troops it needs to stay quiet, and move that many in.")),
            new Page("conquest", "Conquer the world", List.of(
                    "When your town has raised the last banner, or its allies have joined it, space is open. Your leader may also conquer the world: use the Hall, press Your town, then Towns.",
                    "Conquer the world first looks for land, which takes about ten minutes. Then it shows how many cities and castles fit. Open the conquest brings them all in, once in a world, under eight empires.",
                    "The cities and castles your town holds by then stay safe. What you conquer is safe while nobody of your town is on, but not for longer than 7 real days.",
                    "The empires fight each other, and may go to war with you while you are on. Allied towns that are both in it are one side. You can leave after 5 days and give back what you conquered. You can go to space meanwhile.",
                    "A town that doesn't join is left alone by the empires and by everyone in the conquest. Hold every city and castle of it, with your allies, and the world is yours: your leader gets its crown and a monument for the capital.")),
            new Page("town_wars", "War with another town", List.of(
                    "To fight another team's town, both towns must be Open and the server must allow wars, which are off at first. Use the Hall, press Your town, then Towns, and name that town your rival. A full day later you can declare war.",
                    "A war is for one thing: tribute, or one city they have won. Sieges start the day after. For tribute, press Lay siege near their Hall by day. For a city, plant a War Banner near its gate.",
                    "It is fought at the first dusk after one of the defenders is online at midday, or after 3 days without one. Hold the square until the meter fills. Dawn means the defenders held.",
                    "Nobody dies: a beaten fighter gets up on their own side's ground, drops nothing, and counts in the square again after 20 seconds. One siege ends the war.",
                    "Your Town Hall, buildings, chests, land and home cities are always safe. A home city is a Charter city, one within 256 blocks of your Hall, or one of the first two you won.")),
            new Page("allies", "Newcomers and allied towns", List.of(
                    "Only a team's leader can bring in a new player. For their first day of play they are a guest on your town's land: doors work for them, but not chests, blocks or stores. The leader can end the wait with Trust on the team menu.",
                    "If you lead no town, you can choose which teammate's town is your home. Press [key:team] and pick Live here on their row. Its stages and goals move you on too, and leaving the team later doesn't take that home away.",
                    "Players of an allied town show on your map in their own colour. They may use your doors but not your chests, unless your leader types /town allychests on.",
                    "If an ally's town is raided or besieged, you are told. Until the next day you can use a Signal Post of yours to pick that town, then sneak-use it and stand still to go. A button in chat brings you back the same day.")),
            new Page("offices", "Town offices", List.of(
                    "In a town of three or more players, the leader can give one member each office. An officer has a steward's power over one area, so you can trust somebody with the army and not the money.",
                    "The Marshal plants War Banners, runs the siege camp and sounds the assault. The Envoy speaks for the town and makes pacts with cities. The Treasurer spends the town's fund and buys cities.",
                    "Give an office with the buttons on /town citizens. Press one again to take the office back. A town of one or two players needs none: both of you may do it all.",
                    "Some deeds mark the town's name with every city. Only the leader or the Envoy breaks a pact or a promise. Only the leader or the Marshal besieges a city under treaty. You are asked twice.",
                    "Try this: make the player who likes battles your Marshal, and the one who trades your Treasurer.")),
            new Page("unrest", "Cities that rise", List.of(
                    "The cities under one ruler are not always glad of it. One that lords have just conquered resents them for about a month. One that is hungry, crowded or unsafe blames whoever rules it.",
                    "When its people have had enough they are restless. Your chat says so if you have met that city, people in its streets speak of it, and the Atlas has a line for it.",
                    "Then any day may see them rise and throw the ruler out, and be at war with them. They go home to the side they were conquered from, or stand alone if that is gone or has a truce with the ruler.",
                    "You have a hand in it. Robbed roads and raided tribes make a city's people angrier with its ruler. Beaten robbers and full markets calm them. A lord of the ruler's near by, or a siege, keeps them quiet for now.",
                    "If lords took a city from you and it rises, your leader can ask its governor within 30 days to have it back. That is war with that ruler. A city you took by force can rise against you too, unless enough of your troops guard it.")),
            new Page("siege_vehicles", "Siege vehicles", List.of(
                    "Machines break what is built and people take what is held, so bring both. Each machine makes your soldiers count for more, but with no soldiers it takes nothing. The city's card says how many soldiers to bring.",
                    "Open the siege camp with your War Banner. Its four plots each hold a siege tower, a catapult, a war vehicle from your blueprints or one you brought. It also says how many of your troops climb and ram. More troops in the camp build faster.",
                    "Keep 4 of your own on foot close beside a vehicle. With fewer, guards climb on, beat its crew and wreck it. Your soldiers do the same to theirs. A war vehicle with seats and no engine carries a squad to the wall.",
                    "A catapult hits engines, then gates. A siege tower takes those who can't climb to the winch. A ram on wheels does nothing to a city's gate: creatures break it. With no defender left, break the Hall's doors with rammers, stones or blows.",
                    "The city's engines pick vehicles before people. One hit from a crewed catapult silences an engine for 8 seconds, three knock it out. A war vehicle at the wall brings out the city's war wagon, once.",
                    "A vehicle beaten in a siege is only knocked out and is towed home, unless your War Banner falls: then it is a wreck. Mend it by a Vehicle Workshop for a quarter of its cost. In your own town it mends free.")),
            new Page("last_stand", "A city's last stand", List.of(
                    "Defenders who lose heart run to the Hall. If a tenth of the garrison got there, their governor leads them in a last fight there. You go in with up to 11 of yours, against 16 at the most. Beat them all and the city is yours.",
                    "Their governor fights among them, and yields when beaten. The fight goes on until the others are beaten too. If a minute passes without a blow, the city has held out.",
                    "In a war between towns, a held city's governor fights by the bell instead, as a champion. Vehicles only shake it there. Throw two stones at it and it comes for your catapult.",
                    "If enough of them ran, the last fight decides the assault. Lose it and the siege goes back to your camp. Those you beat at the walls are still gone. If too few ran, the city falls at the walls.",
                    "Each people holds in its own way. A herd never runs from its own city and a tank never runs at all, though a worn one hits less hard. A pack tires of an even fight. Wings lose heart under roofs, and everyone does in the hours they sleep.")),
            new Page("endings", "How it ends", List.of(
                    "The Civilization stage can end in three ways. From 6 cities on, your town among them, see them side by side: press How will it end? on the Towns page, or use the Spire Stone. The first one you finish is the one.",
                    "Every city: win each city left by Force, Influence or Trade, then raise the last banner at the Unity Spire. In space, each city sends goods to your Launch Pad at every dawn.",
                    "A last act: the town fund pays for every city left, and all of them join in one night. It needs a vote. In space, those cities send half as much, and half of the Launch Pad's iron and obsidian comes back.",
                    "Union: make every city left Friendly, with a treaty. 4 cities of your own are enough for this one. At dawn your allies offer to stand as one, and your leader answers on the Towns page. It needs no Spire.",
                    "After a union, your allies send a few goods too, the first empire you meet likes you more, and an ally's ship flies along on each pilot's first 3 flights to other stars.",
                    "Try this: pick one and press Aim for it. Your leader can change it at any time. It only sets what your tracker shows.")),
            new Page("spire", "The Unity Spire", List.of(
                    "The Civilization stage ends at the Unity Spire. Every city on your Atlas that you win hangs a banner there. Cities your allies hold count too, up to the number of your own.",
                    "Build the Spire from its Blueprint at the Town Hall: 160 materials and 3,000 [money], in the Temple district. Use the Spire Stone at its foot to count the banners.",
                    "When every banner is in, your leader uses the Spire Stone to raise the last one. That ends the stage and pays 500 DNA.",
                    "There are two more ways to end the stage: a last act, or a union with your allies. The page How it ends has them side by side.",
                    "At the next nightfall, with one of you near, a star falls close to the Spire. Take the Star Core from its crater and keep it safe: it powers what comes next.")),
            new Page("grand_acts", "Grand acts", List.of(
                    "Your leader or a steward can call a grand act from anywhere: press Grand acts on the Towns page, or type /town act. Each member's Tide Pool, Creature and Tribe mark brings the town one to share. Your tracker names one when it would help.",
                    "Force: Hard Hulls keeps your vehicles from harm. Stonefall fells some of a city's buildings and guards. Broken Gates takes a city, wrecked. Influence: Quiet Day heals your town. Good Word makes a city like you. Dark Sky angers its people.",
                    "Trade: Dead Calm stops a city's work for a day. Fat Purse keeps its raiders home. Golden Week fills your Trade bar there. They reach any city you have met that no town holds. In your own siege, some fall when the fight starts.",
                    "With 6 cities, your town among them, you may call a last act: The Last March, The Great Chorus or The Grand Bargain. It takes every city on your Atlas that no town holds. A town can use only one, once ever.",
                    "A last act needs a vote. Members online get 5 minutes, and more than half must say yes. It never takes a city another town holds. With every banner in, it ends the stage at once.")),
            new Page("voyage", "Launch Pad and your ship", List.of(
                    "Craft a Launch Pad from the Star Core with iron, obsidian and an Eye of Ender, and place it on your town's land. That starts the Voyage stage. Each town has one pad, with a landing deck round it.",
                    "Use the pad and it builds a Dart, a small ship, from what is in the chests beside it or on you. Step in to fly. Sneak gets out, or takes you inside high up. Sneak and use the ship for its cargo.",
                    "Use the pad again to call your ship back from anywhere. It is never destroyed: with no hull left it is crippled and keeps all that is aboard. It limps to a dock to be mended, or [key:power] at the helm calls a free tow.",
                    "The gold line at the top is your town's goal. In turn: sell spice, be Friendly with an empire and settle a world, hold four stars, rekindle the Kiln, wake five worlds round it. You never go back one. Under it are your next steps.",
                    "Many planets have no air, or are too hot, cold, heavy or dark for a body. The galaxy map shows how much yours covers, and what would cover the rest. On Hush, a Turtle Shell on your head is enough. Your ship and Landing Beacon shelter you.",
                    "Landing on a new kind of planet raises your complexity cap by 3, up to five times. There are seven kinds: one for each of the six families of life, and one where nothing lives. Any five will do.")),
            new Page("flight", "Flying your ship", List.of(
                    "The ship comes round to where you look. W and S set the throttle, A and D slide, [key:jump] climbs and sprint sinks. Hold [key:look] to look about without steering: let go and the view swings back. On foot the same key evades.",
                    "In first person you sit in a real cockpit, with live screens and open glass. In third person you watch from behind the ship. A heavy ship turns slower: more engines, or more power to them, turn it faster.",
                    "Only the pilot steers: the owner, or a friend Crew lets fly who sits down first. Everyone else takes the next free seat. [key:seat] moves you along, and [key:inside] gets you up to walk about the ship, even in flight.",
                    "Climb past the clouds to y 320 and you leave the sky for the Deep. Fly into a planet's air to come down over its land.",
                    "The throttle stays where you put it, and [key:cut] cuts it. With no throttle and no keys the ship stops by itself. Coming down by itself, it slows for the ground. A hard landing costs a little of the hull.",
                    "[key:boost] boosts for three seconds, longer with an Afterburner, for a little energy. Ships turn best at a middling speed, marked beside the throttle. Light ships answer quickly, heavy ones slowly. In space they drift in a turn.")),
            new Page("first_flights", "Your first flights", List.of(
                    "Your first flights teach you to fly. They begin when you first take off in a ship of your own, and the goal tracker shows each step. They are yours alone: every pilot does their own, but friends may fly along and help.",
                    "Flight school is over your town. Fly through seven marks of light, scan a shining animal, lift one with the Lift beam and set it down in town, then destroy five sick animals. Each tool you need is fitted to your ship for nothing.",
                    "Then a signal comes from another planet of your home star. The wreck there holds a drive for the stars and a Seeker. Until a pilot of your town has been to another star, nobody without that drive can warp to one.",
                    "The wreck names a star. Scan the ruins on one of its planets and three drones come for you alone. Shoot them down or last 90 seconds, then fly home. After that comes a free Outpost Kit, a first empire and a first sale of spice.",
                    "Your creatures come along from your box. Use a Bone Whistle on your landed ship, or the Ship's Nest or Ship Display inside. Send your party to the box to fly, and take them along where you land. With Quarters some live aboard.")),
            new Page("galaxy", "The galaxy map and warps", List.of(
                    "Press [key:map] in the pilot's seat to open the galaxy map. It opens on your star and its planets. Pick one to set a course to it. Scroll out, or press Galaxy, to see the stars: drag to move, right-drag to turn, scroll to zoom.",
                    "Pick another star to warp there. The circle round your ship is how far your drive goes. A longer warp costs more energy, but a full tank always makes any your drive can. Land on two planets that need your drive to learn the next one.",
                    "A dim star is one you have only seen. Warp there to chart it: you learn its name and its planets, and see the stars around it. Teammates have buttons at the bottom left: press one, then fly there.",
                    "Warp from above the clouds or from space. It takes ten seconds: stay at the helm, or it stops and costs nothing. Going home is free from anywhere. A star an empire holds has a Hail button: see Talking with empires.",
                    "The globes show the planet's real land. Your Launch Pad, town, outposts and finds you have been to are pinned on them. Flying in, a mark shows where you will land: gold for land, blue for sea.")),
            new Page("deep", "Flying in space", List.of(
                    "Climb to y 320 and you leave the sky for the Deep, the space between planets. The strip at the top shows which way each planet is and how far. Your course is the gold one.",
                    "Fly into a planet's air to come down over the land below you. Keep away from the sun: its heat gets through the hull.",
                    "Sneak to leave your ship and float. Jump goes up, sneak goes down. There is no air, so go back before the meter fills. If you are lost or left behind, you are brought back to a ship or home.",
                    "Some stars have a belt of asteroids made of stone, ores and ice. Park beside one and mine it from outside. A black hole throws a ship with a Wormhole Key to its pair, far across the galaxy.")),
            new Page("planets", "Life on the planets", List.of(
                    "Craft a Survey Lens from a spyglass, an amethyst shard and copper. On a planet, look at a wild creature and use the lens to write its species into your Journal, under Space. Each first pays DNA once.",
                    "Use the lens on nothing and it points to the planet's Waymark. The planet's apex guards it. Fight it, or survey every species there first: then it watches your displays and you can calm it. Crouch and use it to find ruins.",
                    "Each apex answers its world's display: Glow on Hush, Dance on Selke, Flare on Scald, Call on Brumal. At the third star it asks for two. It leaves Genetic Samples of the planet's parts. A Waymark's mark pays DNA and a relic.",
                    "Undertow of Selke fights in a tide pool. Stand behind a sandbar and its surge leaves it stranded and open. Pack creatures that can't swim wait on dry ground. Highwing of Loft dives: get under an arch and it crashes on top instead.",
                    "Fallow has no apex: found a colony there and raise it to Living, and its Waymark wakes and gives its mark. Most planets hold one to three finds, counted from orbit as signals. Each player takes their own share of a find's chest; some act.",
                    "Relics lie at generated planets' sites, at Waymarks, and buried where the lens points; your town finds each once. Five make a set that pays. Keep them, show them in a Relic Case, gift them to empires or sell them.")),
            new Page("small_finds", "Small finds and minerals", List.of(
                    "Planets are dotted with small things to use or strike. Each player gets their own share of every one, once. The first of each kind pays DNA, and all six kinds of a planet pay more.",
                    "A Glow pod gives you back some of your time in bad air, heat or cold, and grows back. A Storm bloom does it best, but opens only in a storm. A Puffcap throws you high up and sets you down softly.",
                    "A Geode holds crystals, a Star stone raw metal, and a Lost pack a traveller's things. A Marker stone puts the nearest find on your compass, and a Chime crystal shows what is near.",
                    "Each kind of world has a mineral of its own, such as Moonpearl on a moon or Cinderite on a volcano world. Look for seams in cave walls, cliffs and the sea floor, and use a stone pickaxe or better.",
                    "Six pieces make captain's gear. They also make blocks, bricks and a lamp to build with. An outpost sends one piece home each dawn.",
                    "Eight different ones raise a World Garden in a town, which pleases 25 citizens. Two stand in for a Netherite scrap in a weapon. One pays for a troop's rise to Elite or higher when the town's fund can't.")),
            new Page("tribes", "Tribes on the planets", List.of(
                    "Some planets have a people living in camps. Look for the tall smoke of a signal fire, or use the Survey Lens on nothing to point to the nearest camp. Nobody may break or build inside a camp's ring.",
                    "Each camp has a mood toward your team, from Hostile to Allied, made of what it remembers you did. Hand the chief food or drop it by the fire, play an instrument at their fire at night, and do what the chief asks.",
                    "The chief stands by the fire with a sign over its head when the camp needs something: food, a beast driven off, a lost young one brought home, a plant from another land, or a peace gift carried to a camp it feuds with.",
                    "Good done to one camp is taken badly by a camp it feuds with. At Friendly a camp trades and teaches you its people's part. At Allied, crouch and use a member to ask it to join you. Win every camp and they are your allies.",
                    "Striking, killing or stealing their young is remembered. Beating the chief takes half their food, and they fear you until they trust you again.")),
            new Page("planet_cities", "Cities on the planets", List.of(
                    "Some planets have walled cities. Walk up to a gate with no weapon in your hand and it opens, unless the city dislikes your team. Then the guards keep you out, and a city that hates you attacks.",
                    "Each city has a mood toward your team. Bombs, floods, lifting its people, taking spice from its vent and a climate tool that makes the planet worse are remembered badly. Gifts, trade and its requests are remembered well.",
                    "Talk to the governor in the hall for a request: carry goods to a city it trades with, bring something the planet lacks, clear hunters from its fields, or side with it in a war. Its enemy takes that badly.",
                    "At Friendly the market sells you the city's own good and the planet's spice, and the city marks the planet's finds and camps. At Allied someone joins you, the market buys spice and its engines guard your ships.",
                    "Allied with both sides of a war? Carry terms of peace between their halls three times and the war ends. Win every city, and its people start as your allies in space.",
                    "A town may plant a War Banner by a gate to assault a city: work the gate open, then hold the square. A city taken pays your town for ten days, then is free and remembers. A city another team likes can't be taken.")),
            new Page("kiln", "The Kiln", List.of(
                    "The Kiln is the cold forge at the centre of the galaxy, for your town to rekindle. No drive below level 4 goes into the heart of the Gloam's space. Chart 25 stars, and any empire not at war with you sells a Rift drive licence.",
                    "Three alliances give you the licence for nothing, and so do 100 stars. Fit the drive, mend and charge, then pick the Kiln and warp star by star. Drives reach less there. At war with the Gloam, interceptors wait and hold your drive back.",
                    "It is airless, hot, cold and dark at once, so wear the parts the planets gave you: your body's cover is on the map.",
                    "The Keeper wakes at the hearth. It asks for Glow, Dance, Flare and Call in turn, so a body with a display part from every planet can calm it. Or fight it. Then use the hearth to light the Kiln for your town: the Gloam let it pass.",
                    "Rekindling gives you a Kiln Fire to carry home, the Kindler mark on your Lineage, and the Starseed. Use it by water on any world to hatch your next generation there. It is never used up. The galaxy stays open to play in.",
                    "The Forgeheart, the forge's voice, gives your town the Kindling and fits it to your ship if there is room. Your town has 42 uses, for good. Each makes a planet Living at once. Wake five planets of the Gloam's stars to finish the stage.")),
            new Page("shipyard", "The Shipyard", List.of(
                    "Use the Launch Pad, or a Dock Panel by it, with your ship there, then Change it for the Shipyard. The First ship guide shows how. Take a part under Parts, then click where it glows gold. R turns it, F flips it, Mirror builds both sides.",
                    "The flight check says what is wrong. A red number stops the build. A button helps. You need a cockpit, bay door, docking collar, reactor, star drive, engine and energy cell, with landing gear to carry the mass.",
                    "Mass takes away speed, turning and reach; engines push back. Point at a number to see why. Every module runs on the reactor's power. You pay for what you add, and what you take off comes back in full.",
                    "Start from a Dart, a Hauler or an Ark, or from an empty space. Help me choose lists what helps. Locked modules say how to get them. Copy code makes a share code for a friend.")),
            new Page("dry_dock", "The dry dock and your hangar", List.of(
                    "Press Build and the dry dock puts the ship together, one module every 2 seconds. It takes what it needs from chests within 9 blocks of the pad, then from you. Short of something, it waits, and the pad says what is missing.",
                    "Use the pad to see how far it has got, or to stop. A stopped ship goes back to how it was, and everything taken comes back. Nobody can board a ship while it is being built.",
                    "Write a plan at the pad puts a ship on a sheet of paper. Craft a plan with more paper to copy it. Use one on your pad, or pick it in the Ships list, to work on that ship. A plan builds nothing until you press Build.",
                    "You can own 3 ships, 4 from rank 5 and 5 from rank 8. One is out at a time, and the rest wait in the hangar with their cargo. Use the pad to take one out, scrap an empty one or start a new one. Crew sets who else may fly your ship.")),
            new Page("ship_makers", "Makers, licences and hulks", List.of(
                    "At a star an empire holds, hail it from the galaxy map and open Shipyard. Each empire's makers have their own modules: better at one thing, but heavier and dearer.",
                    "A licence lets you build one of their modules. It costs [money] and needs a good enough standing, or an alliance with the makers called Tessellate. You can also buy a whole ship, which waits in your hangar and brings its licences.",
                    "Some raiders you beat leave a hulk adrift for five minutes. You or your team decide. Claim it and it goes to your hangar, crippled: take it out and your pad mends it. Strip it and it teaches you one of its modules.",
                    "The Gloam sell nothing. Their modules come only from their hulks, and the first Gloam ship you beat always leaves one.")),
            new Page("ship_inside", "Inside your ship", List.of(
                    "Use a ship's bay door to go inside. In your seat, press [key:inside] to get up, even in flight. Cockpits, cabins, holds, pens, reactors and engine stations are rooms. You hear and feel the ship fly around you.",
                    "Put your own blocks in the rooms: a chest, a bed, a furnace. The walls can't be broken. Machines stop when nobody is inside. Use the helm in the cockpit to fly, or to sit beside a friend who does. Its windows show where you are.",
                    "Use the door to go out. High in the air it stays shut, and in space you float outside. Sneak and use it to go to the owner's Launch Pad instead.",
                    "If the ship is crippled, everyone and everything inside stays where it is. A new design takes the furniture along with its room, and a room you remove leaves it in a crate. Clear the rooms before you scrap a ship.",
                    "Cook in the Galley to slow one danger on your next landing. Grow plants in the Greenhouse: one becomes 8 in a day. Add-ons improve most working rooms, three for each. Craft them from planets' spices or minerals.",
                    "Furnish a ship and it gets comfortable: sleep or eat aboard, and you heal faster and get hungry slower for a while. Use a ceiling lamp with an empty hand to set its light. Allies' pennants and plates of beaten ships go up by themselves.")),
            new Page("docking", "Docking", List.of(
                    "Fit a docking collar to your ship, joined to its rooms. Your friend's ship needs one too. Bring them within 24 blocks of each other, in space or on the ground, and hold still.",
                    "At the helm, press [key:dock] to ask. The other pilot presses [key:dock] to agree. Neither ship can move until one of you presses it again to undock.",
                    "While you are docked, go inside and use the hatch in the collar to walk into your friend's ship. When the ships come apart you are put back in your own.")),
            new Page("ship_power", "Ship classes and power", List.of(
                    "The reactor sets a ship's class: A to start with, B from pilot rank 4 and C from rank 7. A higher class has more room to build. A higher class needs a bigger landing deck: 7, 11 or 15 blocks a side. Press Board to get in.",
                    "At the helm, [key:powerleft] and [key:powerright] pick a system, and [key:powermore] and [key:powerless] move a pip of the reactor's power. One short of pips runs slower but never stops. Two past full are a boost.",
                    "More to the engines flies and turns faster. More to the drive shortens the wait before a warp. The shield mends faster, weapons fire more often, and the Lift beam and scanner reach further.",
                    "[key:seat] moves you to the next free seat, and the corner of the screen names it. Whoever sits at an engine station is the engineer and shares out the power while the pilot flies. The owner sets who may fly, and can take the helm back so.")),
            new Page("ship_tools", "Ship tools and weapons", List.of(
                    "Ships run on energy. At your pad, your outposts and friendly Trade Posts the tank fills for free. The tank fills slowly in daylight too. Hops and tools use it.",
                    "In your ship the hotbar shows its tool belt. Pick a tool with the number keys, by scrolling or with the bumpers. Attack fires weapons, use works the rest. Press [key:swaphands], or D-pad left on a controller, for your own hotbar.",
                    "A teammate in the second seat is the gunner. One in the third seat works the tools once they have finished Civilization. Flying alone, you do it all. Weapons hurt another team only in a war between your towns.",
                    "Hold use with the Lift beam to lift a creature or item aboard. Creatures take bay slots. Attack sets the last one down. Parked at your pad or an outpost, use it over bare ground to swap creatures with Storage.",
                    "Seen from behind, the white cross is where a shot lands and the small square is the way the ship goes. The dash shows where you are, how high, and the places near you. Use a Survey scanner to find more of them.",
                    "In a fight a panel shows the other ship's shield and hull. Shields go down first. Then shoot on to destroy it, or press [key:mark] to aim at its engines and wear out every pip. Beat its friends or they restart. Once stopped, board it.")),
            new Page("space_weapons", "Weapon parts from space", List.of(
                    "Ships that fight back sometimes teach you a weapon part when you shoot them down. Stripping a hulk always does, until you know them all. Add them to your creature in the editor like any other part.",
                    "Four are made to kill: the Beam organ and Rail spine shoot, the Arm edge cuts and the Arm breaker knocks shields aside. Four only stun and glow blue: the Stun gland and Shock fan shoot, the Arm shock jabs and the Shock horn sweeps.",
                    "Your shooting move turns ranged mode on: attack fires and use aims. The Beam organ is automatic, the others fire once a click, and the Rail spine winds up until you let go. Firing heats the part. Blows are your heavy move.",
                    "A stun never kills. A wild creature you beat with one drops to 1 health and lies knocked out for a minute. Greet it and win it over with displays and food before it wakes. For the first 20 seconds only your team may try.",
                    "Even a kind that hates you can be won over this way, but it takes half as much again. An alpha takes twice as much, and gives you one try a day.",
                    "With a stunning part on, your bare blows and your pack's are held back while you are in social stance: half the damage, and they never kill. Giants, apexes and champions can't be knocked out.")),
            new Page("colonies", "Outposts", List.of(
                    "Your first landing on a planet teaches the Outpost Kit. Use it on the ground there, or on a Nest there, to found your town's colony. A new planet holds one, a Living one 3. Nest Builders are the first colonists. Ships charge there free.",
                    "Place buildings on its plots with your Town Blueprint: 4 at first, then 6, 12 and 20 as the planet's level rises. A Workshop near a spice vent makes spice, more beside a House. A Temple lifts the mood, more beside Houses.",
                    "Every dawn it sends goods to the chests by your Launch Pad. At the Outpost block, collect spice or pick a Trade Post to sell to. Raiders come while one of you is online: fly in and fight, or let two Watchtowers stop them.",
                    "DNA trains your colonists, at the Outpost block. The first training makes them 15% stronger, and they fight when a blight comes. The second makes it 30%, and they guard a colony nobody comes to as well as one more Watchtower.",
                    "A building you raise by hand on a free plot counts here too, as at home, and your town's own designs can be built. One of your heroes can govern the colony, chosen under Governor at the Outpost block: their Providing brings more spice.",
                    "Send goods, at the Outpost block, sends them to another colony or home each dawn. Barrels within 8 blocks of the Outpost send, chests there receive. At your home star each town has its own room for colonies, 96 blocks from another town's.")),
            new Page("colony_soldiers", "Soldiers at a colony", List.of(
                    "Your garrison's soldiers can guard a colony. Use its Outpost block, open Soldiers and send some from home: up to 12 to one colony. They set out at once and are there at the next dawn. Whoever may lead your troops sends them.",
                    "While they are away they aren't in your garrison, so your town is weaker by as many. Send them home the same way: they are back at the next dawn. If a colony is gone, its soldiers are in your garrison again.",
                    "They eat 3 food each a dawn. Each filled row of life on the planet grows 6. Use food on the Outpost block to fill its store of 64, or 256 with a Granary. If there is still too little, 1 spice from the colony's store buys 6.",
                    "With no food and no spice they go hungry. Hungry soldiers are slower, and from the third dawn some fall ill. They never leave. Nobody eats, goes hungry or is hurt while your whole town is away.",
                    "In a raid they shoot at the ships beside you, and in a blight they fight the sick creatures. If nobody comes, every 4 tier II soldiers hold as well as one Watchtower. Some may be hurt, and a few may die.",
                    "Better troops count for more: 4 of tier III do the work of 8 of tier I. The Soldiers tab says how many Watchtowers yours are worth now.")),
            new Page("colony_vehicles", "Vehicles at a colony", List.of(
                    "A colony with a finished Works builds your saved vehicle designs. Use its Outpost block, open Vehicles and press Build beside one. It is ready at the next dawn, and stands by the Works. Only vehicles that go on land can be built there.",
                    "It costs what it costs at home, money too. The items come from your pockets and the chests and barrels within 8 blocks of the Outpost block. It counts toward your town's vehicle limit and never leaves that planet. You can drive it there.",
                    "A vehicle with a hold is a hauler. Every dawn it brings 1 to 3 spice from a vent no Works uses to the colony's store, or as many pieces of the planet's mineral to the chests there. More hold brings more. Press its button to change which.",
                    "Each spice hauler needs a vent of its own, and 4 haulers at most are busy. Together they add up to half of the spice the colony makes itself, never over 8. Nothing is hauled while your whole town is away, or by a knocked-out vehicle.",
                    "While you are near, a colonist climbs in and drives each hauler to its vent and back. It stands parked when nobody is near, or when no colonist is free or big enough to drive it. What it brings at dawn is the same either way.",
                    "A vehicle with a weapon guards the colony: each counts as 1 Turret, 2 at most. If you are there when a raid comes, a colonist drives it out at the raiders, and a bolt thrower or catapult shoots at them.")),
            new Page("gloam_raids", "Gloam raids", List.of(
                    "The Gloam raid colonies near their space once your goal is to hold four stars. One hop away it can be 1 dawn in 4, two hops away 1 in 8. Each is called a day ahead, replaces an ordinary raid, and never comes while your whole town is away.",
                    "Defence 3 holds them off with nobody there, but at least 1 of it must be soldiers or a governing hero: 4 tier II soldiers are 1. Turrets alone only halve the loss. The Outpost block's Soldiers page shows a colony's Defence.",
                    "They take spice, a quarter of the store at most, and shut a Depot until the next dawn. They never take a building or a star. Go there and bring down the Raider before it is over your store, or while it flees, and you lose nothing.",
                    "Beat 3 of their raids in person, or patrols that find you at a star by their border, one a day at most. From then on one ship less meets you at every stop on the way to the Kiln. Peace with them, or a lit Kiln, ends the raids.")),
            new Page("terraforming", "Terraforming", List.of(
                    "Air and heat set a planet's level, best at 50 each; water follows them. A colony teaches six devices: Air Pump, Air Vent, Heater, Cooler, Water Pump and Drain. Within 48 blocks of it each moves its gauge 2 a dawn, and 5 count on one planet.",
                    "A planet goes from Barren to Sheltered, Settled and Living, for every team there. Each level needs a row of life by a colony: 8 each of a small plant, a bush and a tree, and 4 each of two grazers and a hunter. Each row needs new kinds.",
                    "A better planet holds more colonies, up to 3, and they make more. Its ground greens, its hazards slow, and on a Living planet they are gone. Leave a row empty for 3 dawns and the planet slips back, but nothing you built is lost.",
                    "Your ship can push a planet faster from above: see Planet tools. Bring creatures for the rows with the Lift beam.",
                    "Your town may keep one Living planet as a sanctuary: choose it at its Outpost block. Bring species from other worlds with the Lift beam, up to 5 from each. At 5, 10 and 20 you earn a badge, and empires visit and pay.")),
            new Page("world_gifts", "What each world is good for", List.of(
                    "Each kind of world does one job better than any other. Within 48 blocks of your colony there, that job goes about four times as fast and costs less. It stays so for good, at every level.",
                    "Volcano world: furnaces on magma or beside lava need no fuel. Cratered moon: amethyst and dripstone grow fast. Strange highlands: brewing stands are fast and need no blaze powder. Mesa badlands: TNT breaks a far wider hole.",
                    "Dune sea: by day, sand laid in the open turns to glass and clay to terracotta. Broken ice shelf: water poured in the open freezes, and ice pushed by a piston becomes packed ice.",
                    "Sinkhole karst: crops grow in the dark, and bone meal feeds the plants around too. Archipelago: kelp and sugar cane grow fast, and bone meal makes living coral spread.",
                    "Each kind has one hardship too, such as no fire on a moon. It is gone while the planet is Settled or better. The galaxy map tells you both before you land, and what stops you says how to get round it.",
                    "So let one world make what the next one needs. Every climate device takes glass, and a Cooler takes packed ice. The Cargo tab of an Outpost block sends goods home or to another colony. Point at its link to see what each world is good for.")),
            new Page("planet_peoples", "Peoples of other planets", List.of(
                    "Some planets have people of their own, in camps or walled cities. The ground they live on is theirs: nobody can build or break there. Use the Survey Lens on nothing to find the nearest one your team hasn't seen.",
                    "A city remembers what your team did. It greets a stranger's ship with a crowd. Hover low over it or use a ship's tool there and it panics. Hurt it and its wall engines shoot at your ship for three days.",
                    "Cities of different colours trade by cart or go to war. War parties march by day and storm a gate at night. When one people holds every city, they start work on reaching space.",
                    "Buy a Monolith from a Scholar or Builder empire. Set it down within 48 blocks of a camp or city, or use it in your ship to let it down. A camp reaches space in 13 dawns, a city in 7, each with one of your town there. They become allies.",
                    "When every camp or city of a planet's people is Allied with your town, they bring you their star too, if nobody holds it. You need no colony there, and it stays yours while they live there.",
                    "A camp asks for what its own people can't do: a thing from deep water or a dark cave, a lost young one, a beast driven off. Its chief says where, and which bodies it suits. The first of each kind teaches a step to a part they wear.")),
            new Page("sickness", "Sick planets", List.of(
                    "Once your town has an outpost, or you have landed on 3 planets, one in your reach may fall sick: one of its species turns ill. The galaxy map marks its star. You have 4 days to cure it, counting only days someone of your town plays.",
                    "Fly there and destroy 6 sick creatures with the ship's weapons. They roam in herds, named Sick and coughing green. One taken up in the Lift beam counts too, but it dies in the beam. Kill more than 4 healthy ones and it fails.",
                    "Cure it for DNA and [money], and the star's empire likes your town more. Fail, and the species is gone there, the empire likes you less, and a colony world drops a level. 3 full food web rows prevent it.")),
            new Page("planet_tools", "Planet tools", List.of(
                    "From rank 3 a ship can carry tools that change a planet from above. Fit them on its belt in the Shipyard, fly over the planet and use them. None of them touches what anyone built or claimed.",
                    "The Cloud seeder and Vaporiser push a planet's air up or down by 4, the Ember strike and Frost comet its heat, and the Rain bringer and Dry wind its water. Your team can push each gauge once a day, and life still has to hold it.",
                    "The Shaper raises, lowers, levels or smooths the ground under your ship: scroll through the four. The River line digs a channel from where you use it first to where you use it next, up to 64 blocks, and fills it from the sea or a spring.",
                    "The Tinter paints the land under your ship with another biome, from those the planet's level allows. Wild creatures follow it. Once a planet is Living and only your team lives there, its Outpost block can also colour the whole sky and sea.",
                    "The Kindling, the Kiln's gift, makes a planet Living at once. Your town shares 42 uses for good, so spend them where your team will live.",
                    "Water moves the sea only in land nobody has seen yet: the coast you know stays. Above 85 it floods colonies on the shore, and they make a quarter less. Fighting over a planet marks it too, up to 2 points a gauge a day for each team.")),
            new Page("friendly_tools", "Tools for peoples and creatures", List.of(
                    "Some ship tools work on peoples and creatures. Badges open them: the Shipyard names which. Fit one on the belt and use it within 64 blocks of a Trade Post, a city or a camp, or look at a creature within 48.",
                    "Cheer rays and Fireworks make a people like your town more, up to 50 from them all together, and each tool twice a day. The larger the ray, the more a use does. The Crop circler draws rings of light that a city looks at, then runs from.",
                    "A Mind wipe makes a people forget what your town stole, whom it lifted and how it scared them. It never forgets a war or a bomb. The World mind wipe reaches every city and camp on the planet.",
                    "The Enlarger makes a giant of a wild creature: one a planet at a time, one a day. The Species ender ends a species there for good; Wardens never forget it. It fails in your home system, on a sanctuary or where another town has a colony.",
                    "The Species shaper makes a new species out of one you have met, and the Species maker makes one from a bare body with the parts you have found. Both open the editor, cost no DNA and put up to five in your hold.")),
            new Page("world_breaker", "The World breaker", List.of(
                    "The World breaker ends a planet for good. The badges Stood your ground 3 or Founder 3 open it. Each shot takes a Breaker charge from the ship's bay, which empires' Shipyards sell to whoever may fit it.",
                    "Mount it on a Hardpoint. In space, look at a planet and hold use for 10 seconds with the ship still. It takes all the ship's power, and everyone in the star system is told. One hit through your shield stops it; the charge is kept.",
                    "It never works on a planet where anybody has a colony, claimed land, dug or built, where anybody is or left a ship, or where another town has a job or an adventure is on. An empire's planet can only be broken by a town at war with it.",
                    "Break the world an empire lives on and it loses that star. Empires that know your town and hold a star nearby never forget it, and Wardens least of all. Only the Gloam are pleased.")),
            new Page("empires", "Spice and Trade Posts", List.of(
                    "Every planet grows a spice. Your colony gathers it each dawn: collect it at the Outpost block and sell it at a Trade Post, the pavilion near a landing zone, by the lot of 4. Only your best colony at each star pays in full, others half.",
                    "Each post buys three spices, never its own, and refuses the rest. Which three, and what each pays, changes every day, and prices drop as you sell. With a Market, your route sells at the better of two. The first sale of each spice pays DNA.",
                    "Many empires share the galaxy, each with its own temper and stars. Gifts of spice raise your standing with one. Talk to its envoy, or hail it from the galaxy map, for trade, jobs and treaties.",
                    "Freighters carry spice between empires' stars. In space, fly up to one and press [key:hail] to buy from it, ask where it is bound or hear news. Where a load lands the price drops. Where one is lost, the post pays more.",
                    "Raiders may find a freighter while you are at its star. Beat them and its empire thinks better of you. You can rob one too, once it is alone and badly hurt, but its empire won't forget it.",
                    "Four kinds of empire live in a city on their home world. At its Exchange, ask what the city is built of: its own walls, roofs, floors and lamps are sold by 16 for 100 [money]. An empire with a Station has no blocks to sell.")),
            new Page("hailing", "Talking with empires", List.of(
                    "At a star an empire holds, press Hail on the galaxy map, or Win this star to see its bars. Its envoy at a Trade Post opens the same talk. The first of your town to speak to an empire makes first contact, and is named there.",
                    "The first time, choose how to greet them: friendly, proud or plain. Each kind of empire takes it its own way. The speaker's mood shows in its eyes, how it stands and what it says.",
                    "Pick a topic: Trade, Jobs, Diplomacy, Shipyard or Ask. Ask about their people to learn what they honour and won't forgive, or about their stars to put them on your town's map.",
                    "Under the speaker, the meter shows your standing and its band, from Hostile to Allied. Each deed they heard of is a memory there, with who did it. A Scholar likes stars charted, a Warden worlds raised.",
                    "They hail you too: a line waits on your screen until you answer with [key:map], for up to three days. An empire always warns you before it declares war. From afar it is talk only: trade and treaties need their star or post.",
                    "An ally at war calls for your help. Say yes and you stand with it, which fills its bar toward a star. Refuse twice running and its ship goes home until you do it a mission.")),
            new Page("empire_jobs", "Jobs", List.of(
                    "Empires have work: deliver spice, survey a planet's species, chart a star, bring down Corsairs or meet another empire. Hail one and open Jobs. Your home town has jobs too, on the galaxy map at your home star.",
                    "Three jobs are open at once. Most wait until done, but a delivery or a round gives 6 days and a defence 2, counted only on days your town plays. Drop one with the cross: it fails, and they mind.",
                    "Jobs belong to your town, so the whole team works on them. When one is done, go back to whoever gave it and hand it in for [money] and their good will. Teammates who flew with you are paid the same.",
                    "Empires also ask you to raise one of their planets to Living, cure a sick one, bring a creature, plant or spice to one of their worlds, or escort their ship. Lose the ship and you can try again the next day.",
                    "They ask you to defend a post, beat a garrison, mend a food web, thin a species, cheer an unhappy post, or take spice round three ports. With two pilots on, some jobs take two ships.",
                    "Some empires tell a story in jobs: one step at a time, with a reward at the end. Fail a step and the chain ends; it can be taken up again 10 days later. Your home town's jobs always include one your first drive can do.")),
            new Page("diplomacy", "Pacts, alliances and war", List.of(
                    "At standing 20 an empire signs a trade pact: its posts pay a tenth more. Your town holds 1 to 6, by rank. Your first alliance or the top Stargazer badge opens the Embassy for 1,600 [money]: stand it by their post for 1 a day, up to 50.",
                    "From 40 you can ask to ally, once a day; they may say no. Days as allies, missions and help in their wars fill a bar, and full, they give you a border star. An ally sends you a ship too. Your fleet holds one, and up to 5 with top badges.",
                    "Standing is made of memories, and each fades at dawn. Grudges fade even while your town is away, but good memories wait for you. Making peace wipes every memory, so a fresh start never lands far below zero.",
                    "A pact's bar fills with spice you sell them, missions for them, and routes from colonies near their post. When full, offer a sum for a star that isn't their home: too little and the bar drops to half. At a free star the best colony wins it.",
                    "War ends the pact and the embassy. Offer peace for a sum, paid whether or not they take it. Beaten, they may sue for peace and pay you. Your weapons hurt another team's ship only while your towns are at war.",
                    "A war-minded empire may demand tribute before war: pay it or withhold it within 3 days played. An ally can be paid to strike another empire's post, once a day. A friendly empire may offer your town fund money.")),
            new Page("star_war", "Taking a star by war", List.of(
                    "An empire's people live in cities on one world of each star it holds. At war with them, drop Ground bombs on a city until its white flag goes up. Hold your fire for 10 seconds nearby and it is your town's, or bomb on and leave a ruin.",
                    "Bombs do nothing unless your town is at war with that empire. The city's engines shoot at you; a bomb by a corner knocks one out for half a minute. Left alone for a minute, a city mends. Another town's colony, pact or job can save a star.",
                    "With every city taken or gone, the star is yours. It pays half for 3 days, or until 4 soldiers are posted. Its loser may raid it once. Spared cities pay each dawn. A beaten empire may give up its stars. A bought star keeps half its cities.",
                    "When one empire raids another you can see it: three ships over the world its people live on. They leave you alone. Shoot all three down and the raid fails, even one your own town paid for.")),
            new Page("raiders", "Corsairs, raids and the Gloam", List.of(
                    "Corsairs raid the sky, more often round far stars. Shoot them down, or fly off until they give up. The first leaves its Ward shield for your Shipyard. Ships are tougher and pay more the farther from home, and a big empire's more still.",
                    "A colony may be raided, or a blight may drive its creatures mad: never two days running or while your whole team is away. Full food rows stop blights. Get there in 5 minutes. 2 Watchtowers, 8 tier II soldiers or an Uber Turret settle it.",
                    "The Gloam hold the Kiln. At war with them, their raiders meet you by their border and on the outer planets, once a day, and their cordon bars the Kiln's hearth until you beat it or make peace. They never come onto Living land.",
                    "Peace with the Gloam costs [money], less for each lot of spice you give them first. Nobody waits at their stars then. But your allies' ships go home, every empire thinks less of you and none will ally. Fire on them and it is over.",
                    "An empire at war with your town, or one that hates it, sends three interceptors when you reach its star. Fly out or make peace and they go. Its planets have guard ships, which leave you be unless you shoot first.",
                    "Some raiders you beat leave a hulk adrift: see Makers, licences and hulks. Once your town has lit the Kiln, empires offer bounties on Corsair captains: a flagship, with a gunship to guard it, at a star you have charted.")),
            new Page("boarding", "Boarding a ship", List.of(
                    "Shoot out a raider's engines with its shield empty and it hangs adrift. Take its terms, or board it: hold use at its door, or bring a ship with a Docking collar close, hold still for 4 seconds and walk over through your hatch.",
                    "Its crew fight you: deckhands come in ones and twos, a bulwark stands in a doorway, a marksman shoots from the far end of a room. Nobody dies. Beaten, they sit down and are out of it. A hard knock into a wall staggers them.",
                    "The captain holds the helm. Get onto the bridge and bring them down to a quarter of their health: they yield, and the ship is yours to claim or strip.",
                    "The engineer mends the engines: in a minute on a small ship, two on the biggest. Go near and they run, shutting doors. Stand by the engines or the Core for 5 seconds with no crew near to hold it. Hold use to force a door.",
                    "Fall and you wake outside at half health with all you carry, and may go back once, or twice with a medic at work aboard your ship. Bring two companions each. No player's ship can ever be boarded.",
                    "All aboard at the end share the strongbox and the price. Come alongside to sell the ship to that star's yard or an ally's, keep it, or strip it for a part. A pirate taken counts as two for jobs. An empire not at war with you minds.")),
            new Page("money", "Your purse", List.of(
                    "Cities and empires price things in [money]. They are a number in your purse, not an item: they take no room, and you can't drop them or lose them when you die. Open your purse from the journal's You page, your Town Hall or any envoy.",
                    "You earn them by selling spice and by doing jobs. You spend them on market goods, spice, licences, ships, embassies and stars.",
                    "Your town has a fund that lists every move. Anyone in town, spice routes and Fair sales pay in. Its leader, stewards and Treasurer spend it on stars and embassies, and its leader can pay members from it. You can also pay a player near you.",
                    "These used to be paid for in emeralds. The ones you own weren't changed: a Trade Post or a city's market keeper changes them for 50 [money] each, up to a limit in each 20 minutes played. They never change back.")),
            new Page("deeds", "Philosophy, badges and ranks", List.of(
                    "Entering Voyage settles your philosophy, from the paths you took in the four stages before it. Civilization's path is how your town won most of its cities. It's in your Journal, under Space.",
                    "Each philosophy has one ship power. Press [key:power] at the helm to use it, once a day, for no energy. Empires whose ways match yours start out liking you a little more, and opposite ones a little less.",
                    "Badges count what you do. Each has three tiers, and each tier pays DNA once. Those of Voyage are under Space, and their tiers add up to your rank, from 1 to 10, which opens better ship tools. Badges at their top tier make your fleet bigger.",
                    "The stages before Space have badges too, in your Journal under Story. They count what you have done from your first day, pay a little DNA and give no rank. There are also a few hidden feats to find.",
                    "A strong empire allied with your town may offer to teach its ways through a job. Whoever hands that job in takes its philosophy and ship power; the rest of the town stays as it was. Nobody can teach you to be a Knight or a Wanderer.")),
            new Page("past_powers", "Powers from your past", List.of(
                    "Each stage before Space leaves you one small power that is always on, by the way you played it: peaceful, middle or aggressive. Your Journal shows your four, under Space.",
                    "Tide Pool. Peaceful: friendly tools cost less energy, and a still ship mends itself. Middle: energy is cheaper and fills faster. Aggressive: every tool costs two thirds of its energy.",
                    "Creature. Peaceful: an empire's first words with you count double. Middle: warps take half the time. Aggressive: your ship has half as much hull again.",
                    "Tribe. Peaceful: your colonies are happier. Middle: founding one is a little cheaper. Aggressive: licences for Hardpoints cost a fifth less.",
                    "Town. Peaceful: your planets fall sick a third as often. Middle: your colonies make half as much spice again. Aggressive: your colonies are raided a third as often.")),
            new Page("adventures", "Adventures", List.of(
                    "An adventure is a small mission on foot. An empire may ask your town for one under Missions, on a planet it names. Taking the relic of a ruin sometimes starts one close by.",
                    "It begins when you land there. Follow the way on the screen to a site of its own, put up for your party. The bar at the top says what to do and how it goes.",
                    "There are five kinds of goal: get inside, keep something safe, walk somebody home, beat a beast with a name, or carry something fragile. What you carry takes every blow you take.",
                    "Some are aboard a ship that came down. Use it on foot at its Bay door, its jammed hatch or the torn seam in its side. If you fall inside you wake outside, and can go back in once.",
                    "Everyone of your party there is paid: DNA, a badge, and often captain's gear the first time. After that it pays a third, once a day. Two adventures also teach a part that world's hunter wears.",
                    "You have a few days to finish, and only days one of you plays count. If it fails, an empire's adventure can be tried again the next day. Hand a finished one in where you took it.")),
            new Page("adventure_ways", "Three ways in", List.of(
                    "Every site has three ways in, and chat names them as you come near. The front is always guarded: fight the guard, stun it, win it over, or keep low and slip past.",
                    "The other two each suit some bodies: water for fins, a drop for wings, a low hole for small bodies and diggers, the dark for night eyes, bad air for a hide made for it, a heavy door for strength.",
                    "No way is shut to you, only slower. Hold your breath, jump from ledge to ledge, dig the loose earth over a hole, or crouch against a heavy door to push.",
                    "Crouch by a way from inside to open it for everybody. Or stand by it with a friend or pack member whose body it suits: they go in and open it for you.",
                    "Keeping something safe? Fight, roar what comes away, or crouch to lift the thing and hide it in the back wall. Walking somebody home? A big body can crouch to take them on its back.",
                    "Carrying something? Use a friend with it to hand it on, or keep low and slip out unseen. A beast can be killed, stunned or won over. Every path pays the same.")),
            new Page("gear", "Captain's gear", List.of(
                    "Captain's gear is worn on foot beside your armour: one shield, one piece to move with and one helper. Use a piece to put it on, or press the three slots left of your armour in the inventory. It stays on when you die.",
                    "Badges give it as you explore: surveying species and planets, landing, taking Waymarks' marks, dealing with apexes and finishing relic sets. Each badge tier gives that tier of its piece. Your Journal says which, under Space.",
                    "An empire that likes your town sells the first two tiers. You can also craft them, from minerals in a planet's cave walls, cliffs and sea floor: six pieces for the first, three each of two kinds for the second. The third is only earned.",
                    "A Shield Band takes a few hits, then fills again after 10 quiet seconds. It doesn't stop hunger or magic, nor another player's hits unless the server lets creatures fight players.",
                    "Press Jump in the air with a Jump Pack, or hold it with a Glider to sail. Striders make you sprint faster. None of the three works inside a ship.",
                    "A helper is a move like any other: hold [key:stance] to see its key. A Mender heals you and the friends beside you. A Pack Caller brings your pack to you, quick and tough for a while. Then it rests.")),
            new Page("catalogue", "The Catalogue", List.of(
                    "Your Journal keeps a card for everything you have met or made, under Story: creatures, outfits, huts, buildings, vehicles, ships, planets, stars, empires and relics. Go near one you can see and it is written down.",
                    "Turn through the kinds with the word above the shelf, or type a name, a maker or a place. Mark the cards you like as favourites: those are never dropped when a kind gets too long.",
                    "Your own designs have a share code to copy, and a ship's card can write a Ship Plan for a piece of paper. A shared creature can be kept for the editor. Building any of them costs what it always costs.",
                    "Share it puts a creature, vehicle or ship you made on the server's shared shelf, where anyone can see it and copy it. Nothing is shared until you choose to, and you can take it down again.")),
            new Page("ranks", "Ranks", List.of(
                    "Every badge tier adds points, and points add up to your rank, from Fledgling at 1 to Luminary at 10. Ranks only go up. Your Journal shows your rank, under Space, and what the next one needs.",
                    "Rank 3 opens the Beam, the Seeker, the climate tools, the Shaper and the River line. Rank 4 opens class B ships and a second allied ship. Rank 5 gives a fourth ship in your hangar.",
                    "Rank 6 opens the Ground bomb. Rank 7 opens class C ships and a third allied ship. Rank 8 gives a fifth ship, and rank 9 a fourth allied ship.",
                    "Badges come from all you do out there: charting, surveying, trading, jobs, peace and war. Many lives counts how many different badges you hold, so try a bit of everything.")),
            new Page("migration", "Moving your Nest", List.of(
                    "At levels 2, 3 and 4 you catch a Migration Scent: a pouch that points, like a compass, to a site for a new Nest.",
                    "Follow it and place a Nest there within 3 days, with at least half your pack beside you. It pays DNA, and the new Nest has more room for waiting creatures.",
                    "The new Nest becomes your home and respawn point. Your old Nest stays where it is and still works.")),
            new Page("herd_nests", "Wild herd nests", List.of(
                    "Every wild species has home nests out in the world: low bowls of earth, straw and bone where its herd is raised and stays.",
                    "Near the nest of a species that likes you, you and your pack heal, and it may leave you a gift there. Wary and hostile herds defend their nest.",
                    "Right-click a herd nest to see whose it is. Sneak and right-click to eat one of its eggs, if you dare.")),
            new Page("home_finds", "Finds", List.of(
                    "Out in new land you may come upon a find: a bone field, an empty nest, a crashed ship or a giant's bone heap. Each has something for you once, and for each of your friends.",
                    "Guards keep bone fields and wrecks. Win them over or beat them, but not both: strike first and they won't be won over.",
                    "At a bone field dig the four ribs, then the skull. At an empty nest use your call and keep the newcomer safe. At a wreck find the three plates, then open the hatch. By a heap, sneak the bones away while the giant sleeps, or fell it.",
                    "Once you have a tribe, two old camps lie within 450 blocks of your Totem. Win over the three outcasts there with 20 food or a song, or drive them off. Then the cache is yours: food, or a weapon for your Totem.",
                    "A tribe's chief can carry the Great Bone home from the skull of a bone field they settled. A blow makes you drop it. At your Totem it adds Show and makes the Armoury cheaper. A town's leader can take one to the Hall for a Bone Arch.",
                    "Finds stay useful. An empty nest you held is a place to travel to from your Nest. A Waystation raised in an old camp starts as a rest stop. Once you fly, a crashed ship's console charts a star.")),
            new Page("low_finds", "Finds below", List.of(
                    "Two layers of the world hide finds of their own: the sea floor and the caves. Neither shows from afar. Come within 56 blocks at about its height and a message says which way it lies.",
                    "On the sea floor lie sunken ribs, shell fields and rings of warm chimneys. A column of bubbles may give the chimneys away, and the warm water heals you.",
                    "In the rock lie crystal chambers, bone pits and painted walls. Each hollow has three ways in that run out toward the caves near it.",
                    "Nothing guards them. Dig four ribs, then the skull, for a part. Right-click the three shells, crusts or crystals that have something in, and the middle of a painted wall to hear its tale.",
                    "Fossils lie in gravel and sand on the seabed, and in the walls of the deepest caves. If you were born in the sea or the caves, a daily instinct sends you 250 blocks from your Nest in place of a new biome.")),
            new Page("free_peoples", "Tribes and villages already here", List.of(
                    "You are not the first here. A new world starts with three free tribes near where you began and two villages farther out. A camp is worth a visit, but it isn't your rival yet.",
                    "A free tribe hunts nobody. Strike it and it defends itself, but it won't chase you far from its camp. When you found your own tribe close by, it may become one of your rivals.",
                    "City folk don't want a wild creature in their streets. They walk up and shove you toward the edge. It never hurts. Once your team has a town, they leave you be.",
                    "The villages stay small until a town finds them. Then they grow into cities like any other. You can't set up a Totem right beside one, and you are told if you nest there.",
                    "Two more live out of sight, if your world has room for them: one on the sea floor, one in the caves. Pass near above and you hear their drums, and which way they are.",
                    "The sea tribe's camp lies under one great shell, round a vent whose bubbles you can breathe. The cave tribe lives in a hall with a carved face, at the end of a dug way.")),
            new Page("meeting_stones", "Meeting Stones", List.of(
                    "The tribes of the sea floor and the caves come up to trade. Each has a ring of Meeting Stones on dry land near its camp, so you needn't dive or dig to meet them.",
                    "By day one of the tribe waits in the pool. Right-click it, or the carved stone, to trade. The stone also tells you which way the camp lies. By night nobody comes.",
                    "The sea can't make fire. Its people want glass, charcoal, iron, bricks and cooked beef, and give an Air Sac, a Kelp Wrap, nautilus shells, prismarine and sea pickles.",
                    "The caves grow no wood, wool or hide. Their people want string, leather, sticks, wheat and ladders, and give a Glow Jar, amethyst, copper, glow berries and iron.",
                    "An Air Sac lets you breathe under water for 3 minutes. A Kelp Wrap keeps a body with only gills wet for 3 minutes, and any water wets it again. A Glow Jar lights the Dark round you while you hold it, and you can set it down.",
                    "What they have to swap is the same for everybody and comes back each day. Nobody trades with a player who struck one of the tribe's people, until they forget it.")),
            new Page("handy", "Handy tools and blocks", List.of(
                    "Use a compass on a sign and it becomes a Way Sign: how far and which way your Nest, Totem and town lie, then rival camps and cities you have met. Use the compass again to bring it up to date.",
                    "Craft a Seam Pick from an iron ingot, a stick and any planet mineral. Tap stone with it to learn where the nearest mineral seam lies within 32 blocks. Hold a map in your other hand to mark it there.",
                    "A Dispenser can set a creature egg down, feed a hurt tame creature in front of it, or blow a Bone Whistle to call your pack to it.",
                    "Craft a Fossil Bench from a bone block, a brush and planks and place it in a village. Someone there with no job becomes a Paleontologist, who buys bones and sells Species Cards, a Seam Pick and, in time, a rumour of the apex's lair.",
                    "Brush a Fossil instead of mining it: it takes longer, but gives you a part more often.",
                    "Put a recorded Species Card in an item frame or on an armour stand to show its creature. Craft it with blank cards to copy it.")),
            new Page("eggs", "Eggs", List.of(
                    "Crouch and feed two adult companions of the same species. They find each other and lay an egg, sometimes two or three.",
                    "Place the egg to incubate it. Moss, a Nest or a fire beside it halves the wait.",
                    "Where you place it matters: snow, fire and the work it hears all change what hatches. See Hatchery.",
                    "Whoever places an egg raises the hatchling, so eggs can be traded. A hatchling is fragile until it grows up: feed it to speed that up.")),
            new Page("hatchery", "Hatchery", List.of(
                    "Right-click an egg with an empty hand to see how long it has left and what it is taking up. What it lies among changes it in each third of its time: first a part, then its build, then a job. Each crack in the shell ends a third.",
                    "First third: snow or ice gives it fur, water gives it gills, the dark gives it glowing eyes and lightning close by gives it a spark gland. You must have found that part. Cold and water cancel each other out, and so do cold and fire.",
                    "Second third: by a fire it grows slimmer and quicker; in snow or ice, bulkier and tougher, but slower to hatch. A Nest or moss only warms it. Its own young take after its parents, not its egg.",
                    "Last third: work it hears within 8 blocks gives it a head start in that Nest job. A bell calls a Guard, chests a Hauler, crops or a composter a Gatherer, and building a Builder.",
                    "Arrows and kills call a Hunter, note blocks and horns a Scout, and eating a Healer. The loudest wins, so wool between them keeps other work out. Redstone can ring a bell for you.",
                    "Take the same part two generations in a row and it stays in the family. A comparator beside an egg gives 5, 10 or 15 for its three thirds, so pistons can swap snow for a fire in time.")),
            new Page("egg_thieves", "Egg thieves", List.of(
                    "Raiders that come for your Nest's food want eggs too. From the second raid on, one of them may go for an egg you set down within 20 blocks of the Nest. It takes the one nearest to it.",
                    "The thief glows and is slower than you are when you run. Beat it, or win it over, and it drops the egg. Set the egg down again and it goes on from where it was.",
                    "If it gets away, it sets the egg down some way off, and a message says where. The egg goes on growing there for at least five minutes, and takes up what it lies among.",
                    "Go after it: drive them off and it hatches for you, or break it and carry it home, as far along as it is. If one of them is still by it when it hatches, they raise the young one as a wild creature.",
                    "A thief can't take what it can't get to, so walls and shut doors keep an egg safe. A Turtle Egg or Sniffer Egg nearer to where they come from is taken instead, and yours is left alone.",
                    "The signal of a comparator beside an egg goes out as the egg is taken. Let that shut a door on the thief: one that can't get out sets the egg down after a minute.")),
            new Page("remains", "Remains", List.of(
                    "A creature you bring down leaves remains. Look at its head, middle or rear and right-click to take that part. Sneak and right-click to feed on it.",
                    "A part from a clean kill, or from an alpha or bigger, goes into that species' body outline in your journal. Creatures you befriend teach you their parts too.",
                    "Know every part of a body and you can wear its colours in the editor.")),
            new Page("territory", "Marking your ground", List.of(
                    "A Scent Post marks your territory. Strangers who come close are told whose ground it is, you hear that someone came in, and your befriended creatures slowly heal there. It protects no blocks.",
                    "A Species Banner flies your species' colours and name. It keeps the ground in place of your Scent Posts nearby.",
                    "Fill a Feeding Trough with food, and your hurt creatures nearby eat from it, even while you are away. Hoppers can fill it.",
                    "A Feast Cake is a meal to share: anyone can take a slice, even when full, and each slice heals your creatures nearby.")),
            new Page("gifts", "Gifts and barter", List.of(
                    "A Gift Bundle wraps items: click them onto it in your inventory. Use it on a player, a wild creature or a rival tribe's Totem to give it. Wild creatures only want food.",
                    "Three gifts of food in a row warm a rival tribe. Then play for it before it takes more. Gifts alone won't win it. Music does more: rally your kin along to play with you, and a full band of 3 is worth the most.",
                    "A Barter Stump is your trading post. Set what it sells, its price and spare stock; anyone holding the price can use it to buy.")),
            new Page("outfits", "Outfits", List.of(
                    "Craft a Hide outfit from leather: a Headdress, a Mantle, a Kilt and Wraps. Each piece is armour and takes any dye.",
                    "At a Smithing Table, thread a bead on any armour, Hide or not, with copper, gold or an emerald for grade I, II or III. A Fang Bead gives Prowess, a Feather Bead Charisma, a Seed Bead Gathering, a Stone Bead Hardiness.",
                    "Each point is worth 2.5%. Prowess: harder hits. Charisma: rival tribes warm to your deeds faster. Gathering: more from grown crops. Hardiness: more health.",
                    "Use a piece on your kin or a companion to dress it, and shears to undress it. A member's points raise the jobs they help. Wear four pieces with the same bead and the kin following you share half your points.")),
            new Page("journal", "This journal", List.of(
                    "Press [key:journal] or use the Journal in your hand to open it. Pick a word at the bottom, then a picture under it. A gold heading with > opens to show more, and typing anywhere searches every page.",
                    "You: what to do next, your companions, Nests and team. Species: all you have met or seen. Parts: what each does and where to look.",
                    "Guide: these lessons. Story: your past, the news and what you built. Your Town and Space get words of their own when you reach them.")),
            new Page("monsters", "How monsters see you", List.of(
                    "Monsters read your body. A small one is noticed from nearer, a big one from further. Stealth parts bring that down, and a glowing part gives you away. In the editor, the tip on zombie hits survived says how the night sees you.",
                    "A monster alone holds back from a body with more than one and a half times its health. It waits six to eight blocks off until two more come, you hit it or you come within 3 blocks. After 20 seconds, or 5 on Hard, it comes anyway.",
                    "Each kind has its own way. Skeletons keep off a body with Bite and creepers off one with Pounce, as they do wolves and cats. Spiders go for a body under one block tall from further off.",
                    "To a drowned, a body in the water with fins or gills is one more shape, and it is noticed late. With Lidded eyes you can look at an enderman and it stays calm.",
                    "Living monsters can be scared, the undead can't. One that holds back also backs away from a body with Intimidate. In the social stance, a Flare within 8 blocks turns one that is after you for 5 seconds, if you have at least its health.")),
            new Page("villagers", "How villagers see you", List.of(
                    "Villagers look at your body too. One that sees a meat-eater strong enough to hunt it thinks less of you, once. Small bodies and those that eat plants frighten nobody. Whatever your body, you can trade with them for emeralds.",
                    "Your standing with them goes from Hostile to Allied, and you are told when you come near. By day, villagers who are Wary of you run indoors when you come within 16 blocks, and their iron golem stands in your way, but strikes no blow.",
                    "To settle it, right-click a calm golem with an empty hand. It shoves you 3 times. Lose no more than 4 blocks in all, and they think better of you. Walking back doesn't count. Hold [key:evade] to brace and halve a shove. Once a day.",
                    "Or bring their own food: bread in plains and savanna, beetroot in the desert, potatoes in cold land, carrots in swamp and jungle. Sneak and right-click one with it, up to 4 times a day for each villager.",
                    "Stay within 48 blocks of 3 villagers from dusk to dawn. If no monster kills one of them, they remember that night. Trading and time help too: a fright is forgotten in about 2 days.",
                    "Villagers who are Allied with you show you what hands are for. Where at least 3 of them live, you learn the Grasping arms.")),
            new Page("villager_asks", "What villagers ask", List.of(
                    "Villagers ask for what hands alone can't do: a night's watch, a thing from deep water or a dark cave, a parcel for other villagers, or one of them to be found. At least 3 of them have to live round a bell, and be Neutral to you or better.",
                    "Use their bell with an empty hand to hear what they ask, and again to take it on. Your goals show the way. Sneak to ring the bell as ever. They ask for one thing at a time, and for something new every other day.",
                    "Any body can do any of it. Night eyes see who comes on a watch, gills and fins gather faster in the deep, fast legs and wings carry a parcel sooner, and a nose follows the scent of a lost villager.",
                    "It pays emeralds and a better standing. The first time you do each kind, you learn a step to the Grasping arms. Fail or come late, and your standing drops a little.")),
            new Page("pillagers", "How pillagers see you", List.of(
                    "Pillagers are hunters, and weigh your body. One with 36 health or less is prey, and they are Hostile. A bigger one they are Wary of, and a big meat-eater is a rival to them. Raids are as ever.",
                    "The Wary stop within 16 blocks, face you and keep 6 blocks off. They attack if you hurt one of them, or if you stay within 4 blocks of their captain or in their tower for 3 seconds. The captain wears the banner.",
                    "They respect whoever beats their captain alone. While they are Wary or Neutral, right-click him with an empty hand. Bring him to a quarter of his health and he yields, and your standing goes up a band. Once a day.",
                    "You lose if you are down to a quarter of your health, or if you get 24 blocks away. That costs no standing. Killing one of them does, and killing a captain costs the most. Time mends bad standing slowly.",
                    "Sneak and right-click one with raw meat, up to 4 times a day, unless they are Hostile. Two or more who are Allied with you teach you the Ravager horns. Where villagers are Friendly to you, pillagers are Wary of you at best.",
                    "Flare within 8 blocks or Roar to send a patrol off, if you have at least the health of the strongest one there. They run from you for 30 seconds. It doesn't change your standing.")));

    /**
     * The Guide's chapters (journal redesign), one per stage, one for the book itself, and two ahead of them for whoever
     * knows nothing yet or has a question: the chapter id (a stage id, "start", "questions" or "journal"), and its pages in order. Your stage's chapter is open; finished ones fold with a tick, and the
     * next one is folded and marked "later".
     */
    public record Chapter(String id, List<Group> groups) {
        public Chapter {
            groups = List.copyOf(groups);
        }

        Chapter(String id, Group... groups) {
            this(id, List.of(groups));
        }

        /** All its pages, in order. */
        public List<String> pages() {
            return groups.stream().flatMap(g -> g.pages().stream()).toList();
        }

        /** Whether it is sorted into named groups. A short chapter is one plain list. */
        public boolean grouped() {
            return groups.size() > 1;
        }
    }

    /**
     * Pages of a chapter that belong together, under a heading that folds. Its name is
     * {@code primordia.ui.journal.guide.group.<chapter>.<id>} in the lang file; the one group of a short chapter has no id and no name.
     */
    public record Group(String id, List<String> pages) {
        public Group {
            pages = List.copyOf(pages);
        }

        Group(String id, String... pages) {
            this(id, List.of(pages));
        }
    }

    /** The most pages in one group, and the most in a chapter with none: past that a list is too long to look through. */
    public static final int MOST_IN_GROUP = 8;

    /** Where every page is. A new page goes into the group a player would look in for it (docs/guidance.md, "Chapters"). */
    public static final List<Chapter> CHAPTERS = List.of(
            new Chapter("start", new Group("", "start_here", "first_day", "keys", "screen", "stuck", "friends", "trying")),
            new Chapter("questions", new Group("", "ask_creature", "ask_tribe", "ask_town", "ask_rivals", "ask_army", "ask_space")),
            new Chapter("tide_pool", new Group("", "tidepool_grow", "tidepool_dangers", "tidepool_boss", "tidepool_ashore")),
            new Chapter("creature",
                    new Group("first", "nest", "editor", "diet", "growing"),
                    new Group("wild", "social", "wild_minds", "herd_nests", "giants", "territory"),
                    new Group("pack", "pack", "pack_senses", "pack_fight", "creature_care", "team"),
                    new Group("body", "skills", "levels", "elements", "sea", "caves", "abilities", "style", "stealth"),
                    new Group("fight", "fighting", "made_weapons", "evade", "bosses", "downed", "apex", "monsters"),
                    new Group("home", "migration", "eggs", "hatchery", "egg_thieves", "remains", "body_work", "handy"),
                    new Group("world", "home_finds", "low_finds", "free_peoples", "meeting_stones", "wild_events", "nether"),
                    new Group("villagers", "villagers", "villager_asks", "pillagers")),
            new Chapter("tribe",
                    new Group("kin", "tribe", "kin", "jobs", "outfits"),
                    new Group("camp", "huts", "tribe_tools", "drum_posts", "drum_crews", "drum_ambush", "camp_rooms"),
                    new Group("rivals", "rivals", "rival_music", "rival_trade", "gifts")),
            new Chapter("civilization",
                    new Group("first", "town", "town_hall", "town_carried", "civ_start", "town_sheet", "offices"),
                    new Group("work", "goods", "wealth", "workshops", "own_caravans", "crews", "crew_goals"),
                    new Group("people", "mood", "townsfolk", "heroes", "captains", "tracks", "festivals", "scenes", "anthem"),
                    new Group("build", "building", "own_buildings", "town_planner", "land_styles", "wards", "great_city"),
                    new Group("roads", "travel", "vehicles", "own_vehicles", "hauling", "farm_vehicles", "road_vehicles", "wellsprings", "spice_cave"),
                    new Group("cities", "cities", "city_sheet", "winning", "city_prices", "city_tribes", "civilizations", "low_cities", "charters"),
                    new Group("held", "held_cities", "ruler_visit", "holding_city", "routes", "boats", "what_flies"),
                    new Group("chiefs", "dealings", "trade_agreements", "buy_city", "asks", "road_help", "deserters", "demands", "favours"),
                    new Group("troops", "defence", "squads", "recruits", "squad_upgrades", "march", "party_goods", "orders", "war_map"),
                    new Group("battles", "meeting", "battles", "battle_peoples", "battle_defences", "battle_orders", "captives", "won_field", "colosseum"),
                    new Group("sieges", "siege", "siege_orders", "siege_ends", "city_taken", "unrest", "siege_vehicles", "last_stand"),
                    new Group("towns", "town_name", "hero_hearts", "march_events", "hideouts", "allies", "town_wars", "conquest"),
                    new Group("end", "endings", "spire", "grand_acts")),
            new Chapter("voyage",
                    new Group("first", "voyage", "flight", "first_flights", "deep", "galaxy", "planets"),
                    new Group("ship", "shipyard", "dry_dock", "ship_power", "ship_inside", "docking", "ship_tools", "ship_makers"),
                    new Group("ground", "small_finds", "sickness", "planet_tools", "gear", "space_weapons", "terraforming", "adventures", "adventure_ways"),
                    new Group("peoples", "tribes", "planet_cities", "planet_peoples", "friendly_tools"),
                    new Group("trade", "colonies", "world_gifts", "colony_soldiers", "colony_vehicles", "gloam_raids", "empires", "empire_jobs", "money"),
                    new Group("empires", "hailing", "diplomacy", "star_war", "raiders", "boarding"),
                    new Group("end", "deeds", "ranks", "past_powers", "world_breaker", "kiln")),
            new Chapter("journal", new Group("", "journal", "catalogue")));

    /** Chapters to look things up in. Their pages teach no one lesson, so they are never ticked off or counted. */
    public static final Set<String> LOOK_UP = Set.of("start", "questions");

    /**
     * Field notes (onboarding step 5): pages the player is told of the first time they meet their system. Until then
     * they are marked "later" in their chapter, but like every page they can be read from the start (Dec 2026: "if the
     * player doesn't know anything, it should be in there").
     */
    public static final Set<String> FIELD_NOTES = Set.of("tidepool_dangers", "fighting", "stealth", "giants", "wild_events", "style", "downed", "orders");

    /** Whether a page is a field note the player hasn't met yet ({@code done} holds the met ones). */
    public static boolean unmet(String pageId, Set<String> done) {
        return FIELD_NOTES.contains(pageId) && !done.contains(pageId);
    }

    /** How many pages teach a lesson that can be ticked off. */
    public static int lessons() {
        return (int) PAGES.stream().filter(p -> !LOOK_UP.contains(chapterOf(p.id()))).count();
    }

    /** The chapter a page is in ("creature" for "nest"), or "journal" for a page in none. */
    public static String chapterOf(String pageId) {
        for (Chapter c : CHAPTERS) if (c.pages().contains(pageId)) return c.id();
        return "journal";
    }

    /** The group of its chapter a page is in; "" in a chapter that has none. */
    public static String groupOf(String pageId) {
        for (Chapter c : CHAPTERS) for (Group g : c.groups()) if (g.pages().contains(pageId)) return g.id();
        return "";
    }

    public static Page page(String id) {
        for (Page p : PAGES) if (p.id().equals(id)) return p;
        throw new IllegalArgumentException("No journal page " + id);
    }

    /** Key tokens used in {@code text}, in order. */
    public static List<String> keysIn(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = TOKEN.matcher(text);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    /** Replaces each {@code [key:name]} with {@code keyName.apply(name)}, e.g. "V". */
    public static String resolve(String text, Function<String, String> keyName) {
        Matcher m = TOKEN.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(keyName.apply(m.group(1))));
        m.appendTail(sb);
        return sb.toString();
    }
}
