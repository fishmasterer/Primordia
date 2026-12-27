# The town's anthem, and what a town gets back

## The anthem

A town has one tune of its own: 8 to 16 notes on 16 steps, in the note block's two octaves (`core/civ/Anthem`, one
short line of text). With it go a tempo (slow, steady, quick), a lead (the note block's 13 tuned voices), one of four drum
patterns and one of four beds of ambient sound (wind, water, crowd, bells). Everything is played with the game's own sounds.

- **Written** at the Town Hall (the town sheet, Loyalty, then Anthem) or at an **Anthem Stand**. Try it plays it to the writer only.
- **Played in**: use a stand, choose Play it in, and strike 8 to 16 note blocks within 8 blocks. The usual time between
  two notes is one step and longer waits are rests. The stand stops 5 seconds after the last note. The first note block's
  voice is the lead; drums and bed stay as they were.
- **Who**: whoever may ring the bell (leader or steward). The town's news names them.
- **Heard** to 48 blocks: when the bell is rung for a level, when a festival opens, when a city joins, and when a member
  comes home after a day away. One place plays at most once in 5 minutes.
- **Held cities** play their holder's at dawn. **Vehicles** sound its first four notes when a player takes the helm, at
  most every 30 seconds.
- **Rival cities** nobody holds have their own, made from the city's id and trait: Martial low and slow, Merchant quick and
  bright, Devout slow bells, Builder steady, Hermit soft. They play at dawn or when a player first comes by that day, and
  never during a siege.
- **Gives** +2 mood, on its own line.

World data `primordia_anthems` (`neoforge/civ/Anthems`): each town's tune and writer, and when each player was last at
home. Server setting `townAnthems`. Client settings `anthemVolume` (0 to 100, 60) and `anthemsMuted` (the button on each
card of the Hall's Towns page). A tune is sent only to those who hear it.

With `townMoods` off the sheet has no Loyalty, so the tune is written at a stand.

From Spore: that a town has a tune of notes, tempo, instrument, rhythm and ambience, and that other cities' are made by
rule. Ours: note blocks and playing it in, when it plays, the horn, the 5 minutes and the +2.

## Difficulty

`civDifficulty` is EASY, NORMAL, HARD or WORLD (the usual: the world's own difficulty, peaceful as easy). Spore's shares,
**1, 0.75 and 0.5**, multiply:

- what rival cities pay a town: a buyer at the Fair, and a pact;
- what a town gets back for what it sells (`neoforge/civ/SellBack`).

They are the `difficulty` section of `civ_tuning.json`, from 0 to 1.

It also sets how much rivals resent a town that holds many cities and wellsprings: a third as much on EASY and half as much
again on HARD, as in Spore ([rivals-act.md](rivals-act.md)).

**Selling a building**: pack it up with the Town Blueprint, then sneak-use the blueprint on the Hall, twice. Its materials
and money, those of its raised levels too, come back to the town by the share. The iron and diamonds do not.
**Selling a vehicle**: have it within 64 blocks of a Workshop, choose it under Your vehicles, press Sell it twice. The parts are handed over by
the share, reckoned from the least it can have cost, with everything it carried. The leader or a steward may do either.

Crates sold to a city's market pay money by the trade route's own rules and are not scaled.
