# Bodies for jobs

A chief spends DNA on what their people are: one body for the tribe's fighters (hunters and guards) and one for its workers
(every other job). It took the place of kin training, job mastery and the DNA an egg cost, which only raised numbers.

Code: `core/tribe/JobBodies` (the designs), `core/tribe/BodyMorph` (growing), `core/tribe/JobPile` (what the editor shows),
`core/tribe/TrainingRefund` (the old prices), `neoforge/tribe/JobBodyData` (saving, checking, growing), `JobBodyPayload`.

- **Where.** "Shape a body" on the Totem's Kin page, "Shape body" on its Work page and a town's, and You, Fighter and Worker at the
  top left of the creature editor. A chief can do it within 64 blocks of the Totem, in the town's Hall or by a Nest. Their own body still needs a Nest.
- **What it shows.** Beside each job, up to five of what it brings in: wheat, planks, melon, emeralds, meat, armour. A part that
  makes the body better at a job fills in more of them, and more drops on the pile by the creature, which cheers.
- **What it grows.** The Worker's list has one more row: the good this body grows for the town each day, such as wool from fur, as many as each Worker gives. It lies on the pile too.
  See "What your workers grow" in [city-prices.md](city-prices.md). The Worker body also walks with the players' caravans ([roaming-parties.md](roaming-parties.md)).
- **Cost.** A design starts as the chief's body with nothing spent on it. What is put on costs DNA as on any body. What is taken off
  gives back at most what this design had cost, so the parts copied from the chief are worth nothing and no DNA can be made. Kin are never worth DNA themselves, and only change through these designs. Disbanding the tribe gives back what its designs had cost.
- **Growing.** Kin change in eight steps over a day of game time. Once one has begun, the time nobody is near counts too. Changing a design changes the living too, from the body they
  have by then. Without a design a job has the chief's body, so kin follow the chief's changes. One between jobs keeps the last job's body.
- **Who.** Kin of the tribe's own line who are grown. Companions keep their own bodies and grow parts with their bond ("Grow a part" on
  their page). Heroes, and people who came from other cities, stay as they are.
- **Soldiers.** Troops raised from a town's own people wear the fighter body from the moment it is shaped (`Garrisons.look`, `docs/squads.md`).
- **Strength.** Kin have all of their body's health and attack. They had 75%, and up to 130% when a town had trained them fully. The rival
  champion is 1.1 times the chief's own body, whatever the kin that meets it looks like.
- **Old worlds.** Everything spent on kin training and mastery comes back as DNA when the chief next joins, once. It does not count as earned. The
  save step is `SaveFormats.trainingToRefund`. The training of a colony's colonists (`colonies.md`) is another thing and stays.
