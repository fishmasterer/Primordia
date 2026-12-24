# Scenes in towns, camps and cities

Spore's cities and camps show small staged scenes that tell you how a place is doing. So do ours: now and then two to six
citizens with nothing to do walk to their places, act one out for some ten seconds, and go back to their day.

Rules: `core/civ/Scene` (one scene) and `core/civ/Scenes` (which one, when). World side: `neoforge/civ/TownScenes`, and
`SceneStands` for stands. Server setting `townScenes`. Every number is ours.

## A scene file

`data/<namespace>/scenes/<id>.json`, through the content pipeline, so `/reload` and data packs work. A file with a problem
is left out and named in the log and in `/primordia content`.

- `where`: `square`, `street`, `gate`, `firepit` or `building:<kind>`. In a rival city a building's scene plays in the street.
- `places`: two to six, each `x` and `z` in blocks east and south of the middle (at most 5), with an optional `holds`
  (`tribe_mallet`, `tribe_spear`, `tribe_shield`, `tribe_basket`, `protest_sign`) and `young` for a young one if there is one.
- `steps`: `{ "actor": 0, "do": "talk", "for": 60 }`, one after the other, in ticks. No `actor` is everyone. Between 60 and
  1,200 ticks in all. Those not named watch the one who is.
- `do`: `cheer`, `dance`, `work`, `sit`, `eat`, `bow`, `talk`, `argue`, `sing`, `look_out`, `watch`, `wait`. These use the moves
  creatures already have; `work` with a mallet is hammering, with a spear a drill.
- `prop`: a block shown in the middle. `circle` false is a row, all facing south. `joy` true: joining it cheers the town.
- `when`: `mood_least`, `mood_most`, `time` (dawn, day, dusk, night), `speciality` (trade, craft, war, faith, farm), `attitude`
  (friendly, neutral, hostile), `greets` (the attitude is to the nearest player's town, and it is played at them), `after`
  (taken, won, festival, siege, raid, birth, protest, request), `needs` (buildings), `stage` (tribe, civ).
- Its name and line are `primordia.ui.scene.<id>` and `primordia.msg.civ.scene.<id>`.

## Which one, and when

- Each place shows one every 30 to 60 seconds while a player is near, on ground within 48 blocks of one. At most three at
  once, and one in any 16 by 16 blocks. The same one never twice running.
- Every condition must hold. What has just happened weighs six times as much, a speciality or an attitude twice.
- **A town's or camp's** mood is its own; a camp without moods counts as 60, or 25 when it starves. **A city's** is the one
  preachers see. A Hearthbound town plays the scenes of faith, a Builder city those of craft, a Hermit's those of farming.
- **Who**: citizens without a job, on a break or at the evening fire, guards on the night watch, and a city's townsfolk. Not its
  chief, its keeper or anyone at work.
- **Room**: every place needs firm open ground on the town's own land, with no door, gate or vehicle beside it.
- **It ends** at once when a raid lands, a siege is on, or an actor is hurt, picks a fight or is called away, and after 10
  seconds if somebody can't reach their place.

## Joining in, and stands

- Stand in a circle for 3 seconds and you are in it. A joyful one in your own town gives 1 cheer, once a day for each player and
  3 a day for the town. The count is not saved, so a restart begins the day's again.
- Use somebody in a scene for a line on what it is about.
- **Scene Stand** (lectern, painting, lantern): on the town's land, by those who may build. Use it for the next scene, sneak and
  use it for the hour. Citizens play it beside the stand once a day, whatever the mood. Saved in `primordia_scenes`.

## Not as the brief had it

- Citizens have no poses of their own for each act, so a scene is told by who stands where, what they hold, which way they
  face, their voices and the moves above.
- A joining player's own creature doesn't act along.
