# Rival civilizations as allies

Two neighbours who both fear a stronger one become allies. When one is attacked, the other goes to war for it, against players too.
Rules: `core/civ/rival/Pacts`, tested by `PactTests` in `./gradlew civTests`; world side: `neoforge/civ/war/RealmPacts`, saved in `primordia_realm_pacts`, tested by
`RoamGameTests.anAllyComesToHelp`. On while `realmWars` is. None of the numbers is playtested.

## Who becomes whose ally

Each dawn from day 5, a side without an ally looks at one neighbour by chance, 3 dawns in 10. A side has one ally at most.

- **Threat**: how much of the border a neighbour is (1 to 1.7), plus 0.4, plus how many times as strong as us it is (up to 3). From 3 on it is one to be afraid of: with half the border, a tenth stronger than us. A people's hunter ([peoples.md](peoples.md#the-food-chain)) counts as 1.25 times as strong as it is.
- Both must fear somebody, and neither the other.
- **Worth** 41 or more: 6.9 for each step of both threats, 8 if it is the same neighbour, 8 for an enemy both are at war with, 4 for a trade agreement, 2 if both are at peace, and up to 16 more or less for what they think of each other.
  The food chain counts in that: 20 worse of a hunter, 10 worse of prey or a rival, 10 better of who lives apart.
  Two species who mildly dislike each other (-30) ally against the same neighbour, and hardly ever otherwise.
- Players' towns are feared like anybody else, unless they serve a ruler, but are never the ally. Those who are the reason are told so.
- It lasts 10 dawns. If it is still worth it then, it goes on without a word. If not, it is over.

So the strongest side finds no ally, and the more it grows, the more of its neighbours stand together.

## When one is attacked

The ally is called at once, whether the attacker is a rival side or players.

| The ally | When | What happens |
| --- | --- | --- |
| Comes | Otherwise | It is at war with the attacker, from the next dawn if that is players |
| Stays out | It has a war already, or a truce with the attacker; or the attackers are players it may not go to war with now (a new town, nobody there, Peaceful and blameless, under a treaty), or on good terms with it (Friendly standing) | They stay allies |
| Is afraid | The attacker is more than twice as strong as both together | It stays out, and they are allies no longer |

- One who begins a war gets no help with it, and an ally who comes calls nobody else.
- When the one who was attacked makes peace, the ally's war is over too. So it is, by the next dawn, when that war ended any other way, a city that fell or a side that is no more. The ally may make its own peace before that.
- Weighing a war (`docs/wars.md`), a side gains nothing from its ally, and 1.3 times from a side its ally is at war with.
- A city that throws out its ruler calls nobody, and neither does its ruler.

## What a player sees

- Pop-ups for the towns that know either side: two are allies, one goes to war for the other, one leaves the other alone, an alliance is over.
- Before a town declares war, the talk with the ruler and the "sure?" line before every declaration say who may come to help, and from when.
- The war map's line for a civilization and its page in the Journal at Rulers name its ally.

Alliances between towns of players are their own thing (`docs/town-wars.md`). A town can't be a rival side's ally in this sense; it has pacts and treaties.

**From Bannerlord:** that only neighbours with somebody to fear look for an ally, what the threat is made of and what makes an ally worth having, that an ally is called when a war begins, and the 1.3.
**Ours:** only the attacked are helped (there an ally may be called to a war one began); one ally, not two; an ally's war ends with the one it came for; being afraid ends it; the 10 dawns (theirs are 84).
**Left out:** the price an ally asks for coming, and proposing one for a player's own kingdom.
