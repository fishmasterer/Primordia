# Drum posts

Redstone at an Alarm Drum calls the tribe to that drum, so Minecraft's sensors decide where its people fight. A wire warns and steers;
it makes nobody stronger. Rules: `core/tribe/DrumRules`; in the world: `neoforge/tribe/DrumPosts`, `Tactics.post`, `AlarmDrumBlock`.
Nothing is needed: a tribe with a drum and a guard still gets its line before the Totem when a raid is announced.

| | In a raid | With no raid on |
| --- | --- | --- |
| What calls | A new signal, or a blow by the tribe's side | A new signal, or a blow with a foe within 24 blocks |
| Who comes | Every grown member within 64 blocks, with a weapon | Guards within 64 blocks and kin within 32. Their order stays Work |
| Where | 2 blocks outside the drum, 14 from the Totem at most, facing out. A drum within 6 blocks of the Totem means the Totem | The same |
| Until | No raider is within 24 blocks of the line, or one is nearer the Totem than the line is and 8 from it. Before they arrive, a wire's call lasts 15 s, a blow's until they come | 15 s, or longer while a foe that one of them can see is within 12 blocks, 60 s at most |

- **The chief's word first.** A wire moves nobody who follows, charges or holds a place for the chief.
- **Nobody leaves a foe** within 8 blocks for another drum.
- **Called for nothing**, a drum isn't heeded for 30 s, then 60, 120 and 240; a call with a foe there clears that. One message a day says which drum.
- **Every signal calls the same**, however weak. How many come is a setting on the drum, so no wire ever changes it.
- **More signals at a drum that is already calling do nothing.**
- **Raids that hold a line** form it 8 blocks beyond the tribe's when that stands on their side (22 from the Totem at most).
- **Signals out.** The called drum gives 15 while its call lasts; any blow gives a one-second pulse; a comparator reads 15 from every drum
  while the tribe is at arms. Until 0.46 every drum gave 15 through the whole alarm, which left them deaf to a second wire. A drum
  that gives a signal listens to none, and what is left in its wires as it stops is no call.
- In a town the drums do nothing without a tribe raid: towns have their own bell.
- **Saves.** Calls last seconds and aren't saved. The drum has one more block state, `triggered`.

## Several drums

Sneaking and using a drum with an empty hand sets how many it calls (`DrumRules.crew`, block state `crew`): everyone, 3, 5 or 8.

- A drum for a few takes guards first, then the nearest, healers last, and nobody who is in a fight or at another such drum. Those it has
  stay until its call ends; one who falls is replaced.
- Drums for a few call side by side. Only one call for everyone stands at a time: the newest, unless a foe is within 8 blocks of the old one.
- In a raid the rest stand before the Totem or at the drum for everyone. With no raid on they go on working.
- Each call ends by itself by the rules above. A drum within 6 blocks of the Totem calls all of them back to it.
- The first time a drum's call meets a foe or a raid, the chief is told once that drums can call a few (`PrimordiaDrumCrews` on the player).

## Ambush

- A new signal in the block **under** a drum (or from anything else below it) sends those who stand there charging: the nearest foe within 24 blocks and
  those with it, by the rules of the chief's own Charge (`TribeTactics`) and with its rest of 10 s, shared with it. Healers stay. After 6 s they form up again.
- Below never calls, and the drum gives no signal down, so calling and charging are never mixed up. With nobody at the drum or no foe near, nothing happens and no rest is used.
- Whoever stands in the line that takes it loses the line's shelter while they run. A charge breaks on raiders who hold a line facing it, as ever.

## Rivals who learn

`core/tribe/RaidWays`. The warning names a rival's manner every time.

| Rival | In a raid |
| --- | --- |
| Hungry | Holds a line and sends one round it in 8 raids of 10 that could (others 5 of 10) |
| Proud | Always charges, and never changes its way |
| Frightened | Stops for 10 s when a drum sounds within 24 blocks of one of them, once a raid, until struck |

- **Beaten twice running** while some of the tribe held a drum, a rival's next raid comes from 45 to 90 degrees round, with a 60 s warning that says so.
  The one after comes from its own side. A raid that got the food, gave up or was beaten without a drum starts the count again. Only on open land.
- Saved as `BeatenAtDrum` in `primordia_rivals`, optional, so no format step.
- Test menu: "Ambush at a drum"; `/primordia test raid learnt`.

- Not played yet: every number here is from a design review.
