# Gliding on your own wings

Any part with the Glide ability gives it. The rules are `core/companion/WingRules` (tested by `./gradlew wingTests`), the server's part is
`form/Wings`, and the flying, the view and the feathers are `client/WingsClient`.

- **Opening:** the wings open by themselves once you are 1.5 blocks below where your feet left the ground, or with a wingbeat. A hop leaves them shut.
- **Steering:** you go where you look. Down is a dive that gives speed, up spends it on height, and a turn banks. Back brakes. Sneak folds the wings.
- **Wingbeats:** Jump in the air, three times. One comes back for each quarter second on the ground, in water or on a ladder. Three feathers over
  the hotbar show what is left.
- **No free flying:** nothing but a wingbeat, heat under Thermal Sails or a push adds height, and `WingTests` flies at random to check it.
- **Better wings** (the part's tier, I to IV) glide faster (10 to 12.4 blocks a second) and flatter (4.5 to 7.5 blocks along for one down), and
  each beat lifts more (1.6 to 2.5 blocks). It is always three beats. Hollow Bones flatten the glide further.
- **In creative,** Jump twice from the ground flies as usual, and flying brings the wingbeats back. On spread wings Jump only beats them, however fast you
  press it: creative flying hovers, so it would leave you hanging by the next tree. To fly from a glide, hold Sneak and press Jump twice.
- **Landing** never hurts. Walls, trunks and leaves only take your speed, and you fall on past them. A blow knocks you off your line.
- **Landing on water** (`core/companion/SkidRules`, `client/WaterSkid`): flat and fast (under 35 degrees, over 6.4 blocks a second) you skid over it on your
  feet, wings out, until your speed is spent, and then sink in and swim. A level glide skids 5 to 12 blocks and a swoop 20 or more; a long, slim or big body goes further.
  Look to steer a little, Back digs in, Sneak drops you in, and Jump takes off again with a wingbeat if one is left (they don't come back on the water).
  Steep or slow you go straight in. A low shore is hopped onto. Every game sees the skid for itself, so nothing is sent for it.
- **What still stops you:** the ground of a siege keeps wings shut, and an apex treats you as it does any flier: with no way to you for 3 seconds
  its hide closes.
- **Your pack:** winged companions fly beside you, and are put beside you again if they fall 20 blocks behind. The others stay on the ground they are on
  and join you 2 seconds after you land, even if their land has unloaded, so a glide never sends them home or drops them in a tree
  (`entity/LostCompanions`, which has every way a companion falls behind: by air, over water, and when you die). Elytra count as a glide.
- **Multiplayer:** your own game moves you, as with walking, so lag never pulls you back. The server is told when wings open, beat and fold, and
  tells whoever sees you. It counts the wingbeats too.
- **The view** leans into turns, widens with speed, and from outside stands further off and higher to fit the wings in, and to the outside of
  a turn. Wingtips draw thin white lines in a dive, a tight turn and a wingbeat (`client/WingTrails`).
- **The body** (`core/anim/Soar`): it points the way it flies with its legs behind it, leans into turns, bends its wingtips under a load, sweeps its
  wings back in a dive and puts its feet out when the ground is near. A body that stands upright lies down level on the air (`CreatureRig.level`),
  because wings lie in the plane of the back they grow on, and stands up again to land. Flying ahead in creative looks like a glide too; hovering beats
  the wings. `./gradlew glidePreview -Pout=/tmp/glide.png` draws a glide without the game.
- **The wings** (`core/look/LocomotionLook.wingPose`) are chains: shoulder, elbow, wrist, and then three fingers, the first with a joint of its own, or eight
  fans of feathers. Each joint trails the one before it, so a beat runs out to the tip; on the way up the wing half closes. On the ground the elbow, wrist and
  fingers fold shut along the side. A skin wing's skin is flat pieces, each tied to three points on the bones (`primordia:skin` in the model: three of
  `[bone, [x, y, z]]`), so it stretches and pleats with them. All of it is look only: glide, stats and saved creatures know nothing of it. The models
  come from `tools/art/redesign/fine_wings.py`. `./gradlew wingPreview -Pout=/tmp/wings.png` draws every kind close up; give a folder for a film.
- **Settings:** `glideLeans` in `primordia-client.toml` stops the view from leaning and moving aside. FOV Effects scales the widening. Everything works on
  Controlify's own Jump, look, move and sneak bindings.

Where the ideas come from: Spore's creature stage (flaps in the air), the public flight guide of Book of Dragons (dive, brake, a leaning camera),
and how Better Flight (LGPL, by rejahtavi) makes a flap an upward push with a little forward. No code or art of theirs is used.
