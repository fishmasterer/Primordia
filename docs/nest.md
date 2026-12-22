# The Nest

How the Nest works as a home that creatures live and work in. Design: "The Nest: a home that lives" (22 Dec 2026,
https://claude.ai/artifact/BYR5hSsrvKFkVpKR7vAvM6). Built in steps; this file grows with each.

## Work pips

- `core/nest/NestRoles`: the seven Nest roles in the order the Nest's levels open them (Guard and Hauler 1, Gatherer
  and Hunter 2, Builder 3, Scout 4, Healer 5), and `rate(body, parts, weights)`, which gives any body a skill and one
  to three pips in each. The skill is the tribe's own sum (`RoleSkills`, weights in `data/primordia/jobs`), so a
  creature reads the same wild, in the pack, at a Nest and in a tribe.
- No pips means the body can't do it: a Hunter needs a mouth that eats meat, a Builder needs arms.
- Each role has its own marks for two and three pips, set over the generated wild species so about one in eight has
  three. After changing a job's weights, run `./gradlew nestRoleTests -Pspread` and move the marks to match.
- `Jobs.rate(body)` works on both sides. Draw pips only through `client/ui/WorkPips`: the Look card, the journal's
  species page (met and seen) and the editor's summary use it.
- `NestRoles.bestAt` sorts creatures by a role, for the storage page's "Best at" row.
