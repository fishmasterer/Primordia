# Companions that read you

Rules: `core/companion/Nature`, `Stalk` and `LivedThrough` (`./gradlew stalkTests`). In the world:
`neoforge/entity/Temper` (one per creature), `PackStalk` (one per player), `StalkGoal`, `MannerGoal`. Game tests:
`StalkGameTests`. Design: https://claude.ai/artifact/Gd8hbhXmRxoj2VFqfFRAjv

**Nothing here is ever told to the player.** No message, label or icon says what a companion feels or which nature it
has. It shows in posture, distance, waiting, where it looks and what it runs from.

## Nature

Two scales read from the body, with a small lean of its own: bold or wary (health, armour, attack, diet, an alpha), and
patient or restless (speed, senses, padded feet). They make one of the four `Personality` temperaments: bold and
patient is LAZY, bold and restless PLAYFUL, wary and patient CURIOUS, wary and restless SKITTISH. The server syncs it
(`TEMPERAMENT`) and it also picks the idle acts. A tribe's or town's people keep the one their seed gives them.

A nature changes distance, timing and manner. It never breaks a stalk, ignores the whistle or leaves the owner in
danger, and none is stronger than another.

| | Walking with you | In a stalk | At your strike |
| --- | --- | --- | --- |
| Lazy | lets you go first | slow to settle, lies flat | a beat late |
| Playful | runs ahead and doubles back | a little too close, tail twitching | first |
| Curious | stops to look at things | finds cover, looks to you and back | when the prey looks away |
| Skittish | keeps close, starts at explosions and lightning | nearer you, freezes when the prey stirs | once another is in |

## The stalk

A player who is crouched and faces a wild creature, animal or monster within 24 blocks for a second is stalking. It
doesn't count while they swing an arm, hold out food, win a creature over or graze among a herd, nor for anything
somebody owns or that stands on their own land. The pack then stops, drops low and waits, however long. From Familiar on
each takes its own place, by its fighting word: a Bruiser beside the owner, a Striker to one side, a Runner round the
far side, a Flier on ground above the prey, a Shooter behind the owner, a Swimmer in water by the prey if there is some,
a Healer well back. Padded feet creep closest. One that finds no way stays by its owner.

Only the owner's own blow sends them in. A Bruiser takes the herd's alpha if it has turned on you, and a Healer stays out.
Standing for 2 seconds, sprinting, backing off or letting the prey get 32 blocks away ends it. So does an attack on any
of them, or a whistle order, and then the owner has to stand up before they read the next one. On the Hunt order they
leave monsters be that aren't after the owner or the pack. Nothing here adds damage.

## Danger you haven't noticed

`SenseRules`, `PackSenses` (one per player) and `AlertGoal`. A companion that follows you stops, makes one short sound and
stares at a danger you don't have in view, with a glance back at you. Which danger depends on its parts:

| Part | Notices | Misses |
| --- | --- | --- |
| Eyes | what is in clear view on the side it faces, as far as its Senses reach | what is behind it or a wall; half as far in the dark |
| Night eyes | the same in the dark, and 1.5 times as far by night | what is behind it or a wall |
| Ears, antennae, barbels | all round and through walls | anything past 16 blocks, or more than 4 up or down |

One that sees stands stock still, one that hears tips its head. One companion at a time, never one in the owner's way,
at most every 20 seconds, once for each danger and whatever stands with it, and never in a fight or a stalk. Unlike a
nature, this is told to the player: on the part's card and in the Journal.

## Giving room

A companion in front of its owner goes to their side or behind them while they swing an arm or win a creature over, and
once they have stood still for a second and a half, so the pack doesn't fill the view. One they look straight at waits
four seconds, as they may be about to stroke it. Food in hand, a crouch or an open window keeps it where it is. It
doesn't stroll into their view either. On a touch screen a tap goes past your own pack to the creature, chest or door
behind; a hold still strokes.

## What it lives through

Saved with the bond as `lived`. Each win beside its owner makes a wary one a little bolder. A knock-out makes any of
them warier for a day, and what did it leaves a mark: fire (it goes round flames) or a kind of creature (it keeps
further off and goes in later, unless that is after it or its owner). Two wins against that kind wear the mark away; any
win wears at fire. At most three marks, the oldest goes first.
