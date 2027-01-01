# Leaders who fall in battle

Each rival city has one **leader**: its lord, or its ruler if it is a capital. A leader is a saved person with a name and a look of
their own. They can die in a battle, and then somebody else leads the city. Nobody dies of age.

Rules: `core/civ/roam/Leader` and `LeaderRules`, tested by `RoamTests` in `./gradlew civTests`. In the world: `neoforge/civ/war/Leaders`,
saved in `primordia_leaders`, tested by `RoamGameTests`. None of the numbers is playtested.

The server setting **`leadersFallInBattle`** (on) is Bannerlord's "death in battle". Theirs has three choices: nobody, everyone but the
player, everyone. A player here comes back anyway, so ours is on or off. Theirs offers no death in battle without aging; ours does.

## A saved person

`Leaders.of(server, city)` gives a city's leader: id, name, `lookSeed`, `parentSeed`, temperament, the day they took over, and whether
they are in hiding. A city's first leader is made when first asked for, with the name its id always gave and a look seed from its id
(`LeaderRules.firstSeed`), so worlds from before have the same leaders and need no migration. The look itself is drawn from the two
seeds by `core/look`; nothing else of it is saved.

## In the world

A party's leader is seen as one body in front of its column: their own look, cloak and, for a ruler, crown. The body is made on their
species, but its strength is theirs and not that of any troop: a lord's is a Champion's, a ruler's a Paragon's (`LeaderRules.rank`).
Looked at, it reads "Lord" or "Ruler" with what they are about, under their name. The leader isn't one of the party's troops, so fights
nobody sees go by the troops alone.

## Going down, and dying

After a fight nobody sees between two lords (`docs/wars.md`), each leader may have **gone down**: for certain if their party lost and
is broken, else with a chance of the share of their own troops who fell, squared: 9, 25 and 49 in 100 when 30%, 50% and 70% fell.

- One who went down **dies** with a chance of 1 in 51 x S, where S is 1 plus a tenth for each level of their city: 1.8 in 100 for a
  village's lord, 1.3 for a great city's ruler. In Bannerlord S comes from level, armour, age and the party's surgeon, which ours
  don't have; the 51 is theirs. It is rare on purpose.
- One who went down, lived and **lost** goes into **hiding**: their party is off the roads and their city sends nobody until they
  are back, a chance of 3 in 10 each dawn. In Bannerlord they would be captured for certain; rivals take no captives from each other yet.
- One who went down and won stays with their party.
- A beaten leader who is still up goes free with what is left of their party. Bannerlord captures one in four of those.
- Fights with robbers and raiders don't bring a leader down yet.

## On the field

When a player fights a lord's party on a battlefield (`docs/battlefields.md`), each lord and ruler in it fights there in person
(`LordMeetings.foes`, `FieldForce.Lead.leads`): one of their own people, in their cloak and a ruler's crown, as big as on the road,
under their name, with the banner of the biggest group of their own troops. They are as strong as a Champion or a Paragon and fight
with the arms of a troop of tier 5. They are none of their party's number, and leave nothing.

- **When one falls**, everyone of their side who still stands loses as much heart as those beside any fall do, however far off, and
  the other side takes heart (`Battle.leaderFell`). The battle's feed names them.
- **Afterwards nothing is left to chance about going down.** One who fell there went down; one who stood or ran did not. The rest is
  as above: one who went down may die, a beaten one who lives is the town's captive ("Captive leaders"), and one who went down but
  whose side won stays with their party.
- In a fight on the spot, and when troops are sent to fight alone, nobody sees the leader and the chances above decide.
- A rival city's own army on its way to a raid (`Meetings`) is led by nobody with a name, and has nobody such on the field.

## Who follows

Somebody follows at once, with a new id, a name of their own and their own look.

- Three times in four the heir is **of the family**: they keep the temperament, and their look keeps something of the one before
  (`parentSeed`). In Bannerlord an heir is picked by points that kin nearly always win.
- Otherwise they are no kin and bring a **temperament of their own** (never a hermit's), which is the city's from then.
- Towns keep **seven tenths** of what they thought of the city, good and bad, as in Bannerlord. Who killed them changes nothing.
- The heir takes over **at home**. The party of the one who fell goes home without a leader (`Roamers.leaderless`): it takes up nothing
  new, drops out of an army or a siege, and can still be attacked on the way. Once it is back and has rested, the heir sets out with their own.
- Somebody there to see it sees the leader fall. The body lies there for 20 seconds (`Armies.dies`) and leaves nothing, and the next in
  the column takes up the banner.
- A player in Creative can strike a leader down on the road (`Roamers.struckDown`); nobody else can hurt them there. That leader is dead in the same way. With
  `leadersFallInBattle` off the blow does nothing.
- The towns that know the city hear who fell, against whom, and who leads now.
- **A capital's heir rules until the next dawn.** Then the lords of the side choose one of the strongest three, as in Bannerlord, and the capital
  may move to another city (`docs/clans.md`, "Who rules").
- Ours: a line never runs out while it has a city, as there is always somebody to follow.

## Looking them up

The Journal's **Rulers** word has a page for every civilization a town has met a city of, and for whoever leads each city it has met. It opens
with the first rival city met. `Rulers` (neoforge/civ/rival) reads the pages from what is kept elsewhere each time the Journal opens and saves nothing; `RulersPage`
(core/journal) is what is sent.

- A civilization: its ruler, its known cities and castles, what towns took from it, its wars, its trade agreements, and what stands between it and the town.
- A lord or ruler, drawn in their cloak and crown: where they are, their civilization, species and temperament, what they hold, their wars, what they think of the town and why.
- What the town hasn't met is only a number ("2 more you haven't met"). Castles are known with their lord's city, as on the Atlas.
- A city that a town holds, or that another city took in, has no leader's page. After a fall the heir has the page.
- Names lead to each other's pages, a rival city's page leads to who leads it, and the search finds them all.

## Trying it

Test menu, "A leader falls in battle": `test roam fall`.

## Captive leaders

`neoforge/civ/war/LordCaptives` on `core/civ/roam/CaptiveLord`, saved in `primordia_lord_captives`, tested by `GarrisonGameTests.aCaptiveLeaderIsRansomedOrLetGo`.

A leader who goes down before a player's army and lives (`Fate.DOWN`, in a fight begun from the talk on the road) is that player's
town's captive, as a beaten lord is in Bannerlord. While they are held their city sends no lord, as while they hide, and they don't
come back by themselves.

- **Ransom.** Whoever speaks for their side (a chief at the bell, their ruler on the road: `WarTalk`) offers the town's leader two
  things. *Take ransom*: their side pays the town's fund 100 for each level of their city plus two, a ruler 2.4 times that, and three
  tenths more for each week held, eight times at most (`CaptiveLord.ransom`; Bannerlord's sum at a fifth, as all our money is).
- **Let go** for nothing: their city thinks 10 better of the town (Bannerlord's 4, on our larger steps).
- **Peace** sends them home: each dawn anybody held by a town that is not at war with their side goes free, and so does one whose
  town is gone.

Ours, not Bannerlord's: nobody is asked at the end of the fight, the leader is simply taken and can be let go at once; there is no
execution, no escape, and their side always pays when asked instead of making offers by chance. Lords held by other lords, and a
player held captive, are not built. The cells of a town's jail don't show them yet.

For others: `LordCaptives.held(server, town)`, `of(server, city)`, `captive(server, city)`, `price`, `ransom(server, city)`,
`release(server, city, goodwill)`.
