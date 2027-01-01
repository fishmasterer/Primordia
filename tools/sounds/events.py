"""Primordia's own sound events: what each one is called, its subtitle, and what it plays.

Each event lists variants. A variant names a vanilla sound event (its files are played from the player's own
game, never copied into the jar) or one of our own files ("primordia:<path>" under assets/primordia/sounds),
with a pitch and volume multiplier and a weight. SPREAD adds slightly lower and higher copies so repeated
sounds never come out identical; musical sounds (drums, flutes, notes) leave it off because the code sets
their pitch to play a tune.

Edit this file, then run: python3 tools/sounds/build_sounds.py
"""

SPREAD = (0.94, 1.0, 1.06)

# CONST: (event path, subtitle, [(source, pitch, volume, weight)], options)
EVENTS = {
    # ---- music (streamed; Sky's own tracks, not rendered by synth.py) -------------------------------------
    "MENU_MUSIC": ("music.menu", "Music plays", [("primordia:music/menu", 1, 1, 1)], {"stream": True}),
    "JOURNAL_MUSIC": ("music.journal", "Music plays", [("primordia:music/journal", 1, 1, 1)], {"stream": True}),
    "EDITOR_MUSIC": ("music.editor", "Music plays", [("primordia:music/editor", 1, 1, 1)], {"stream": True}),
    "SPACE_MUSIC_1": ("music.space_1", "Music plays", [("primordia:music/space1", 1, 1, 1)], {"stream": True}),
    "SPACE_MUSIC_2": ("music.space_2", "Music plays", [("primordia:music/space2", 1, 1, 1)], {"stream": True}),
    # The tune after an apex is won, in three lengths (tools/sounds/victory.py).
    "VICTORY_MUSIC_1": ("music.victory_1", "Victory music plays", [("primordia:music/victory1", 1, 1, 1)], {"stream": True, "subtitle_key": "music.victory"}),
    "VICTORY_MUSIC_2": ("music.victory_2", "Victory music plays", [("primordia:music/victory2", 1, 1, 1)], {"stream": True, "subtitle_key": "music.victory"}),
    "VICTORY_MUSIC_3": ("music.victory_3", "Victory music plays", [("primordia:music/victory3", 1, 1, 1)], {"stream": True, "subtitle_key": "music.victory"}),
    # The pool's six layers are rendered (tools/sounds/pool.py), and loaded whole so they start and loop together.
    "POOL_MUSIC_1": ("music.pool_1", "Music plays", [("primordia:pool/music1", 1, 1, 1)], {}),
    "POOL_MUSIC_2": ("music.pool_2", "Music plays", [("primordia:pool/music2", 1, 1, 1)], {}),
    "POOL_MUSIC_3": ("music.pool_3", "Music plays", [("primordia:pool/music3", 1, 1, 1)], {}),
    "POOL_MUSIC_4": ("music.pool_4", "Music plays", [("primordia:pool/music4", 1, 1, 1)], {}),
    "POOL_MUSIC_5": ("music.pool_5", "Music plays", [("primordia:pool/music5", 1, 1, 1)], {}),
    "POOL_MUSIC_6": ("music.pool_6", "Music plays", [("primordia:pool/music6", 1, 1, 1)], {}),

    # ---- progress, goals and rewards (the palette: tools/sounds/palette.py) -----------------------------
    "REWARD_CHIME": ("reward.chime", "Reward chimes", [("primordia:reward/chime", 1, 1, 1)], {}),
    "MILESTONE": ("reward.milestone", "Milestone reached", [("primordia:reward/milestone", 1, 1, 1)], {}),
    "GOAL_COMPLETE": ("goal.complete", "Goal completed", [("primordia:reward/goal", 1, 1, 1)], {}),
    "STAGE_ADVANCE": ("stage.advance", "A new stage begins", [("primordia:stage/advance", 1, 1, 1)], {}),
    "STAGE_EMERGE": ("stage.emerge", "Creature crawls ashore", [("primordia:stage/emerge", 1, 1, 1)], {}),
    "STAGE_TOTEM": ("stage.totem", "Totem flares", [("primordia:stage/totem", 1, 1, 1)], {}),
    "INSTINCT_CHIME": ("hint.chime", "Instinct chimes", [("primordia:ui/hint", 1, 1, 1)], {}),
    "SCENT": ("scent.sniff", "Scent picked up", [("entity.fox.sniff", 1, 1, 1)], {"spread": True}),
    "PATH_KINDRED": ("path.kindred", "Kindred instinct awakens", [("entity.allay.ambient_with_item", 1, 1, 1)], {}),
    "PATH_ADAPTIVE": ("path.adaptive", "Adaptive instinct awakens", [("item.goat_horn.sound.0", 1, 1, 1)], {}),
    "PATH_HUNTER": ("path.hunter", "Hunter instinct awakens", [("entity.ravager.roar", 1, 1, 1)], {}),

    # ---- social displays and bonds ---------------------------------------------------------------------
    "DISPLAY_DANCE": ("display.dance", "Creature dances", [("block.note_block.basedrum", 1, 1, 1)], {}),
    "DISPLAY_FLARE": ("display.flare", "Creature flares", [("item.armor.equip_elytra", 1, 1, 1)], {}),
    "DISPLAY_GLOW": ("display.glow", "Creature glows", [("block.amethyst_block.chime", 1, 1, 1)], {}),
    "IMPRESSED": ("social.impressed", "Creature is impressed", [("block.note_block.chime", 1, 1, 1)], {}),
    "HERD_CALL": ("herd.call", "Herd calls", [("entity.goat.ambient", 1, 1, 1)], {"spread": True}),
    "BOND_SHAKE": ("bond.shake", "Companion shakes off", [("entity.wolf.shake", 1, 1, 1)], {}),
    "BOND_PURR": ("bond.purr", "Companion purrs", [("entity.cat.purreow", 1, 1, 1)], {}),
    "GOODS_DROP": ("goods.drop", "Goods handed over", [("item.bundle.drop_contents", 1, 1, 1)], {"spread": True}),
    "EAT": ("creature.eat", "Creature eats", [("entity.generic.eat", 1, 1, 1)], {"spread": True}),

    # ---- eggs and nests -------------------------------------------------------------------------------
    "EGG_HATCH": ("egg.hatch", "Egg hatches", [("entity.turtle.egg_hatch", 1, 1, 1)], {"spread": True}),
    "EGG_HATCH_BIG": ("egg.hatch_big", "Large egg hatches", [("block.sniffer_egg.hatch", 1, 1, 1)], {}),
    "EGG_CRACK": ("egg.crack", "Egg cracks", [("block.sniffer_egg.crack", 1, 1, 1)], {}),
    "EGG_BREAK": ("egg.break", "Egg breaks", [("entity.turtle.egg_break", 1, 1, 1)], {"spread": True}),
    "EGG_LAY": ("egg.lay", "Egg laid", [("block.sniffer_egg.plop", 1, 1, 1)], {"spread": True}),

    # ---- voices made for Primordia (mouths vanilla has nothing close to) -------------------------------------
    "MANDIBLE_CHITTER": ("creature.mandibles.chitter", "Mandibles chitter", [("primordia:voice/mandibles/chitter1", 1, 1, 1), ("primordia:voice/mandibles/chitter2", 1, 1, 1), ("primordia:voice/mandibles/chitter3", 1, 1, 1)], {"spread": True}),
    "MANDIBLE_THREAT": ("creature.mandibles.threat", "Mandibles rattle", [("primordia:voice/mandibles/threat1", 1, 1, 1), ("primordia:voice/mandibles/threat2", 1, 1, 1)], {"spread": True}),
    "PROBOSCIS_CALL": ("creature.proboscis.call", "Creature pipes", [("primordia:voice/proboscis/call1", 1, 1, 1), ("primordia:voice/proboscis/call2", 1, 1, 1), ("primordia:voice/proboscis/call3", 1, 1, 1)], {"spread": True}),
    "PROBOSCIS_DRONE": ("creature.proboscis.drone", "Creature drones", [("primordia:voice/proboscis/drone1", 1, 1, 1), ("primordia:voice/proboscis/drone2", 1, 1, 1)], {"spread": True}),

    # ---- tide pool -------------------------------------------------------------------------------------
    "TIDE_SPLASH": ("tidepool.splash", "Spawnling splashes", [("entity.player.splash", 1, 1, 1)], {"spread": True}),
    "TIDE_MATE": ("tidepool.mate", "Mate calls", [("entity.axolotl.idle_water", 1, 1, 1)], {}),
    "TIDE_BITE": ("tidepool.bite", "Spawnling bites", [("entity.fox.bite", 1, 1, 1)], {"spread": True}),
    "TIDE_PULSE": ("tidepool.pulse", "Your pulse quickens", [("primordia:pool/pulse", 1, 1, 1)], {}),
    "TIDE_GIANT": ("tidepool.giant", "Something huge drifts near", [("primordia:pool/giant1", 1, 1, 1), ("primordia:pool/giant2", 1, 1, 1)], {"attenuation_distance": 32}),
    "TIDE_SURFACE": ("tidepool.surface", "Water breaks into air", [("primordia:pool/surface", 1, 1, 1)], {}),
    "TIDE_BREATH": ("tidepool.breath", "Spawnling takes its first breath", [("primordia:pool/breath", 1, 1, 1)], {}),
    "TIDE_CRUNCH": ("tidepool.crunch", "Plant bit crunches", [("primordia:pool/crunch1", 1, 1, 1), ("primordia:pool/crunch2", 1, 1, 1), ("primordia:pool/crunch3", 1, 1, 1)], {}),
    "TIDE_SNAP": ("tidepool.snap", "Jaws snap", [("primordia:pool/snap1", 1, 1, 1), ("primordia:pool/snap2", 1, 1, 1), ("primordia:pool/snap3", 1, 1, 1)], {}),
    "TIDE_NOTE": ("tidepool.note", "Bites chime", [("primordia:pool/note", 1, 1, 1)], {}),
    "TIDE_POP": ("tidepool.size_up", "Spawnling grows a little", [("primordia:pool/pop", 1, 1, 1)], {}),
    "TIDE_STEP": ("tidepool.step", "Spawnling grows", [("primordia:pool/step", 1, 1, 1)], {}),
    "TIDE_RUSTLE": ("tidepool.rustle", "Weeds shake loose", [("primordia:pool/rustle", 1, 1, 1)], {}),
    "TIDE_DART": ("tidepool.scatter", "Small swimmers scatter", [("primordia:pool/dart", 1, 1, 1)], {}),
    "TIDE_YELP": ("tidepool.yelp", "Hunter yelps", [("primordia:pool/yelp1", 1, 1, 1), ("primordia:pool/yelp2", 1, 1, 1)], {}),
    "TIDE_GLOW": ("tidepool.glow", "Glowing morsel bursts", [("primordia:pool/glow", 1, 1, 1)], {}),
    "TIDE_SPARK": ("tidepool.dna", "DNA collects", [("primordia:pool/spark", 1, 1, 1)], {}),
    "SPINES": ("defence.spines", "Spines prick", [("enchant.thorns.hit", 1, 1, 1)], {"spread": True}),

    # ---- combat and moves ------------------------------------------------------------------------------
    "HIT_HEAVY": ("combat.heavy_hit", "Heavy blow lands", [("primordia:combat/heavy1", 1, 1, 1), ("primordia:combat/heavy2", 1, 1, 1), ("primordia:combat/heavy3", 1, 1, 1)], {"spread": True}),
    "HIT_SWIPE": ("combat.swipe", "Claws swipe", [("primordia:combat/claws1", 1, 1, 1), ("primordia:combat/claws2", 1, 1, 1), ("primordia:combat/claws3", 1, 1, 1)], {"spread": True}),
    "HIT_AMBUSH": ("combat.ambush", "Ambush strike", [("entity.player.attack.crit", 1, 1, 1)], {"spread": True}),
    "SWING": ("combat.swing", "Something swings", [("primordia:combat/swing1", 1, 1, 1), ("primordia:combat/swing2", 1, 1, 1), ("primordia:combat/swing3", 1, 1, 1)], {"spread": True}),
    "HIT_GUARDED": ("combat.guarded", "Blow glances off armour", [("primordia:combat/glance1", 1, 1, 1), ("primordia:combat/glance2", 1, 1, 1), ("primordia:combat/glance3", 1, 1, 1)], {"spread": True}),
    "HIT_SOFT": ("combat.soft_hit", "Blow thuds", [("primordia:combat/soft1", 1, 1, 1), ("primordia:combat/soft2", 1, 1, 1), ("primordia:combat/soft3", 1, 1, 1)], {"spread": True}),
    "HIT_OPEN": ("combat.open_hit", "Blow lands on an open side", [("entity.player.attack.crit", 1, 1, 1)], {"spread": True}),
    "BONE_CRACK": ("combat.bone_crack", "Bone cracks", [("primordia:combat/bone1", 1, 1, 1), ("primordia:combat/bone2", 1, 1, 1), ("primordia:combat/bone3", 1, 1, 1)], {"spread": True}),
    "CRUNCH": ("combat.crunch", "Jaws crunch", [("primordia:bite/crusher1", 1, 1, 1), ("primordia:bite/crusher2", 1, 1, 1), ("primordia:bite/crusher3", 1, 1, 1)], {"spread": True}),
    "TAIL_SLAM": ("combat.tail_slam", "Tail slams", [("primordia:combat/tail1", 1, 1, 1), ("primordia:combat/tail2", 1, 1, 1), ("primordia:combat/tail3", 1, 1, 1)], {"spread": True}),
    "STOMP": ("combat.stomp", "Ground shakes", [("primordia:combat/stomp1", 1, 1, 1), ("primordia:combat/stomp2", 1, 1, 1)], {"spread": True}),
    "CHARGE_PAW": ("combat.charge_paw", "Creature paws the ground", [("entity.ravager.step", 1, 1, 1)], {"spread": True}),
    "CHARGE_HIT": ("combat.charge_hit", "Charge hits", [("primordia:combat/crash1", 1, 1, 1), ("primordia:combat/crash2", 1, 1, 1), ("primordia:combat/crash3", 1, 1, 1)], {"spread": True}),
    "CHARGE_CRASH": ("combat.charge_crash", "Creature crashes", [("entity.zombie.attack_wooden_door", 1, 1, 1)], {}),
    "CLANG": ("combat.clang", "Something clangs", [("block.anvil.land", 1, 1, 1)], {}),
    "GLINT": ("combat.glint", "Creature is about to strike", [("block.amethyst_block.chime", 1.4, 1, 1)], {}),
    "GLINT_RED": ("combat.glint_red", "Creature is about to strike hard", [("block.respawn_anchor.deplete", 1.3, 1, 1)], {}),
    "BRACE": ("combat.brace", "Blow braced", [("primordia:combat/brace1", 1, 1, 1), ("primordia:combat/brace2", 1, 1, 1), ("primordia:combat/brace3", 1, 1, 1)], {"spread": True}),
    "BRACE_BREAK": ("combat.brace_break", "Brace breaks", [("primordia:combat/brace_break1", 1, 1, 1), ("primordia:combat/brace_break2", 1, 1, 1), ("primordia:combat/brace_break3", 1, 1, 1)], {"spread": True}),
    "PARRY": ("combat.parry", "Blow parried", [("primordia:combat/parry1", 1, 1, 1), ("primordia:combat/parry2", 1, 1, 1), ("primordia:combat/parry3", 1, 1, 1)], {"spread": True}),
    "WINDED": ("combat.winded", "Breath runs out", [("entity.player.breath", 0.8, 1, 1)], {}),
    "STAGGER": ("combat.stagger", "Creature staggers", [("entity.ravager.stunned", 1, 1, 1)], {}),
    "BOSS_SPENT": ("combat.spent", "Creature catches its breath", [("entity.ravager.ambient", 0.8, 1, 1)], {}),
    "LEAP": ("move.leap", "Creature leaps", [("primordia:move/leap1", 1, 1, 1), ("primordia:move/leap2", 1, 1, 1), ("primordia:move/leap3", 1, 1, 1)], {"spread": True}),
    "SPIT": ("move.spit", "Creature spits", [("primordia:combat/spit1", 1, 1, 1), ("primordia:combat/spit2", 1, 1, 1), ("primordia:combat/spit3", 1, 1, 1)], {"spread": True}),
    "SHOT_BEAM": ("shot.beam", "Beam fires", [("primordia:shot/beam", 1, 1, 1)], {"spread": True}),
    "SHOT_RAIL": ("shot.rail", "Rail spike fires", [("primordia:shot/rail", 1, 1, 1)], {"spread": True}),
    "SHOT_STUN": ("shot.stun", "Stun bolt fires", [("primordia:shot/stun", 1, 1, 1)], {"spread": True}),
    "SHOT_SPARKS": ("shot.sparks", "Sparks crackle out", [("primordia:shot/sparks", 1, 1, 1)], {"spread": True}),
    "CHARGE_BEAM": ("shot.charge_beam", "Beam charges", [("primordia:shot/charge_beam", 1, 1, 1)], {}),
    "CHARGE_RAIL": ("shot.charge_rail", "Rail spine charges", [("primordia:shot/charge_rail", 1, 1, 1)], {}),
    "CHARGE_STUN": ("shot.charge_stun", "Stun gland charges", [("primordia:shot/charge_stun", 1, 1, 1)], {}),
    "CHARGE_SPARKS": ("shot.charge_sparks", "Shock fan charges", [("primordia:shot/charge_sparks", 1, 1, 1)], {}),
    "SHOT_OVERHEAT": ("shot.overheat", "Organ overheats", [("primordia:shot/overheat", 1, 1, 1)], {}),
    "MARK_HIT": ("shot.mark_hit", "Shot lands", [("primordia:shot/mark_hit", 1, 1, 1)], {}),
    "MARK_OUT": ("shot.mark_out", "Creature knocked out", [("primordia:shot/mark_out", 1, 1, 1)], {}),
    "SPIT_HIT": ("move.spit_hit", "Spit splatters", [("primordia:combat/splat1", 1, 1, 1), ("primordia:combat/splat2", 1, 1, 1), ("primordia:combat/splat3", 1, 1, 1)], {"spread": True}),
    "WING_BEAT": ("move.wing_beat", "Wings beat", [("primordia:move/wing1", 1, 1, 1), ("primordia:move/wing2", 1, 1, 1), ("primordia:move/wing3", 1, 1, 1)], {"spread": True}),
    "AMBUSH_RUSTLE": ("move.ambush", "Leaves rustle", [("block.sweet_berry_bush.break", 1, 1, 1)], {"spread": True}),
    "GIANT_STEP": ("giant.step", "Giant stomps", [("primordia:giant/step1", 1, 1, 1), ("primordia:giant/step2", 1, 1, 1), ("primordia:giant/step3", 1, 1, 1)], {"spread": True, "attenuation_distance": 48}),

    # ---- tribe ----------------------------------------------------------------------------------------
    "TRIBE_DRUM": ("tribe.drum", "Drum beats", [("block.note_block.basedrum", 1, 1, 1)], {}),
    "TRIBE_FLUTE": ("tribe.flute", "Flute plays", [("block.note_block.flute", 1, 1, 1)], {}),
    "TRIBE_CHIME": ("tribe.chime", "Chime rings", [("block.note_block.bell", 1, 1, 1)], {}),
    "TRIBE_HORN": ("tribe.horn", "Horn drones", [("block.note_block.didgeridoo", 1, 1, 1)], {}),
    "HEARTH_LIGHT": ("tribe.hearth", "Hearth fire lit", [("item.flintandsteel.use", 1, 1, 1)], {}),
    "TRIBE_CRAFT": ("tribe.craft", "Tools upgraded", [("block.anvil.use", 1, 1, 1)], {"spread": True}),
    "TRIBE_HARVEST": ("tribe.harvest", "Crops harvested", [("block.crop.break", 1, 1, 1)], {"spread": True}),
    "TRIBE_FISH": ("tribe.fish", "Fishing splash", [("entity.fishing_bobber.splash", 1, 1, 1)], {"spread": True}),
    "TRIBE_GATHER": ("tribe.gather", "Plants gathered", [("block.grass.break", 1, 1, 1)], {"spread": True}),
    "TRIBE_AGREE": ("tribe.agree", "Tribe agrees", [("entity.villager.yes", 1, 1, 1)], {"spread": True}),
    "TRADE_DEAL": ("trade.deal", "Trade agreed", [("entity.villager.trade", 1, 1, 1)], {"spread": True}),
    "ALLIANCE": ("tribe.alliance", "Alliance sealed", [("item.armor.equip_iron", 1, 1, 1)], {}),
    "STAKE": ("build.stake", "Stake driven in", [("block.wood.hit", 1, 1, 1)], {"spread": True}),
    # Vanilla's raid horn files are mixed for volume 64 (0.01 each), so at the volumes raids use they were close
    # to silent. Goat horn calls carry at normal volume and don't read as a vanilla raid.
    "WAR_HORN": ("war.horn", "War horn sounds",
                 [("item.goat_horn.sound.2", 0.8, 0.9, 1), ("item.goat_horn.sound.3", 0.8, 0.9, 1)],
                 {"attenuation_distance": 64}),
    "CALL_HORN": ("item.call_horn", "Call horn blows", [("item.goat_horn.sound.0", 1, 1, 1)], {"attenuation_distance": 64}),

    # ---- building, towns and festivals ---------------------------------------------------------------
    "PLANS_DRAWN": ("build.plans", "Plans drawn", [("entity.villager.work_cartographer", 1, 1, 1)], {"spread": True}),
    "BUILDER_WORK": ("build.work", "Builder works", [("entity.villager.work_mason", 1, 1, 1)], {"spread": True}),
    "TOWN_BELL": ("town.bell", "Town bell rings", [("block.bell.use", 1, 1, 1)], {}),
    "FESTIVAL_BELL": ("festival.bell", "Festival music plays", [("block.note_block.bell", 1, 1, 1)], {"subtitle_key": "festival.music"}),
    "FESTIVAL_CHIME": ("festival.chime", "Festival music plays", [("block.note_block.chime", 1, 1, 1)], {"subtitle_key": "festival.music"}),
    "FESTIVAL_BASS": ("festival.bass", "Festival music plays", [("block.note_block.bass", 1, 1, 1)], {"subtitle_key": "festival.music"}),

    "SIGNAL_RING": ("signal.ring", "Signal post rings", [("block.bell.use", 1, 1, 1)], {}),
    "SIGNAL_LINK": ("signal.link", "Signal posts link", [("block.bell.resonate", 1, 1, 1)], {}),

    # ---- sieges and guards ----------------------------------------------------------------------------
    "SIEGE_ALARM": ("siege.alarm", "Alarm bell rings", [("block.bell.use", 1, 1, 1)], {}),
    "SIEGE_DRUM": ("siege.drum", "War drums pound", [("primordia:siege/war_drum1", 1, 1, 1), ("primordia:siege/war_drum2", 1, 1, 1), ("primordia:siege/war_drum3", 1, 1, 1)], {"spread": True, "attenuation_distance": 64}),
    "SIEGE_GATE": ("siege.gate", "Gate grinds open", [("block.iron_door.open", 1, 1, 1)], {}),
    "GUARD_POST": ("guard.post", "Guard takes post", [("item.armor.equip_generic", 1, 1, 1)], {}),
    "GUARD_SHOOT": ("guard.shoot", "Guard shoots", [("entity.skeleton.shoot", 1, 1, 1)], {"spread": True}),

    # ---- battles between armies ------------------------------------------------------------------------
    "BATTLE_HORN_OURS": ("battle.horn_ours", "Your horn sounds", [("primordia:battle/horn_ours1", 1, 1, 1), ("primordia:battle/horn_ours2", 1, 1, 1), ("primordia:battle/horn_ours3", 1, 1, 1), ("primordia:battle/horn_ours4", 1, 1, 1)], {"attenuation_distance": 160}),
    "BATTLE_HORN_THEIRS": ("battle.horn_theirs", "Enemy horn sounds", [("primordia:battle/horn_theirs1", 1, 1, 1), ("primordia:battle/horn_theirs2", 1, 1, 1), ("primordia:battle/horn_theirs3", 1, 1, 1), ("primordia:battle/horn_theirs4", 1, 1, 1)], {"attenuation_distance": 160}),
    "BATTLE_HORN_BROKEN": ("battle.horn_broken", "Army breaks", [("primordia:battle/horn_broken1", 1, 1, 1), ("primordia:battle/horn_broken2", 1, 1, 1), ("primordia:battle/horn_broken3", 1, 1, 1)], {"attenuation_distance": 160}),
    "BATTLE_CALL_GO": ("battle.call_go", "Captain answers", [("primordia:battle/call_go1", 1, 1, 1), ("primordia:battle/call_go2", 1, 1, 1), ("primordia:battle/call_go3", 1, 1, 1)], {"spread": True, "attenuation_distance": 64}),
    "BATTLE_CALL_HOLD": ("battle.call_hold", "Captain answers", [("primordia:battle/call_hold1", 1, 1, 1), ("primordia:battle/call_hold2", 1, 1, 1), ("primordia:battle/call_hold3", 1, 1, 1)], {"spread": True, "attenuation_distance": 64, "subtitle_key": "battle.call_go"}),
    "BATTLE_CALL_BACK": ("battle.call_back", "Captain answers", [("primordia:battle/call_back1", 1, 1, 1), ("primordia:battle/call_back2", 1, 1, 1), ("primordia:battle/call_back3", 1, 1, 1)], {"spread": True, "attenuation_distance": 64, "subtitle_key": "battle.call_go"}),
    "BATTLE_ROAR": ("battle.roar", "Troops roar", [("primordia:battle/roar1", 1, 1, 1), ("primordia:battle/roar2", 1, 1, 1), ("primordia:battle/roar3", 1, 1, 1), ("primordia:battle/roar4", 1, 1, 1)], {"spread": True, "attenuation_distance": 96}),
    "BATTLE_CHEER": ("battle.cheer", "Troops cheer", [("primordia:battle/cheer1", 1, 1, 1), ("primordia:battle/cheer2", 1, 1, 1), ("primordia:battle/cheer3", 1, 1, 1), ("primordia:battle/cheer4", 1, 1, 1)], {"spread": True, "attenuation_distance": 96}),
    "BATTLE_DIN": ("battle.din", "Armies clash", [("primordia:battle/din1", 1, 1, 1), ("primordia:battle/din2", 1, 1, 1), ("primordia:battle/din3", 1, 1, 1)], {"attenuation_distance": 64}),

    # ---- vehicles -------------------------------------------------------------------------------------
    "WORKSHOP_DESIGN": ("vehicle.design", "Vehicle design saved", [("block.smithing_table.use", 1, 1, 1)], {}),
    "VEHICLE_BUILT": ("vehicle.built", "Vehicle built", [("block.anvil.use", 1, 1, 1)], {}),
    "VEHICLE_REFIT": ("vehicle.refit", "Vehicle being refitted", [("block.smithing_table.use", 1, 1, 1)], {"spread": True}),
    "VEHICLE_WRECK": ("vehicle.wreck", "Vehicle breaks apart", [("entity.zombie.break_wooden_door", 1, 1, 1)], {}),
    "VEHICLE_ROLL": ("vehicle.roll", "Wheels rumble", [("primordia:vehicle/cart_loop", 1, 1, 1)], {"attenuation_distance": 24}),
    "VEHICLE_SAIL": ("vehicle.sail", "Hull cuts through water", [("primordia:vehicle/hull_loop", 1, 1, 1)], {"attenuation_distance": 24}),
    "VEHICLE_RAIL": ("vehicle.rail", "Wheels clack on rails", [("primordia:vehicle/rail_loop", 1, 1, 1)], {"attenuation_distance": 32}),
    "BORE_GRIND": ("vehicle.bore", "Bore head grinds", [("primordia:vehicle/bore1", 1, 1, 1), ("primordia:vehicle/bore2", 1, 1, 1), ("primordia:vehicle/bore3", 1, 1, 1)], {"spread": True, "attenuation_distance": 32}),
    "BORE_FALL": ("vehicle.bore_fall", "Rock comes down", [("primordia:vehicle/bore_fall1", 1, 1, 1), ("primordia:vehicle/bore_fall2", 1, 1, 1)], {"spread": True, "attenuation_distance": 32}),
    "SPICE_CAVE": ("cave.spice", "Spice cave breathes", [("primordia:cave/spice1", 1, 1, 1), ("primordia:cave/spice2", 1, 1, 1)], {"spread": True, "attenuation_distance": 24}),
    "VEHICLE_CREAK": ("vehicle.creak", "Timbers creak", [("primordia:vehicle/creak1", 1, 1, 1), ("primordia:vehicle/creak2", 1, 1, 1), ("primordia:vehicle/creak3", 1, 1, 1)], {"spread": True}),
    "RAM_HIT": ("vehicle.ram", "Ram hits", [("entity.zombie.attack_wooden_door", 1, 1, 1)], {"spread": True}),
    "LAUNCHER_FIRE": ("vehicle.launch", "Launcher fires", [("item.crossbow.shoot", 1, 1, 1)], {"spread": True}),
    "LAUNCHER_HIT": ("vehicle.shot_lands", "Shot lands", [("entity.generic.explode", 1, 1, 1)], {"spread": True}),

    # ---- inside a ship --------------------------------------------------------------------------------
    "SHIP_HUM": ("ship.hum", "Engines hum", [("block.beacon.ambient", 1, 1, 1)], {}),
    "SHIP_WIND": ("ship.wind", "Air rushes past the hull", [("item.elytra.flying", 1, 1, 1)], {}),
    "SHIP_RAIN": ("ship.rain", "Rain on the hull", [("weather.rain.above", 1, 1, 1)], {}),
    "SHIP_THUNDER": ("ship.thunder", "Muffled thunder", [("entity.lightning_bolt.thunder", 1, 1, 1)], {}),
    "SHIP_HIT": ("ship.hit", "Hull is hit", [("entity.zombie.attack_iron_door", 1, 1, 1)], {"spread": True}),
    "AIRLOCK_OUT": ("ship.airlock_shut", "Ship door shuts", [("block.iron_door.close", 1, 1, 1)], {}),
    "AIRLOCK_IN": ("ship.airlock_open", "Ship door opens", [("block.iron_door.open", 1, 1, 1)], {}),
    "SHIP_ENGINE_IDLE": ("ship.engine_idle", "Ship engine idles", [("primordia:ship/engine_idle", 1, 1, 1)], {}),
    "SHIP_ENGINE_THRUST": ("ship.engine_thrust", "Ship engine burns", [("primordia:ship/engine_thrust", 1, 1, 1)], {}),
    "SHIP_ENGINE_BOOST": ("ship.engine_boost", "Ship boosts", [("primordia:ship/engine_boost", 1, 1, 1)], {}),
    "SHIP_DEEP_HUM": ("ship.deep_hum", "Hull hums", [("primordia:ship/deep_hum", 1, 1, 1)], {}),
    "SHIP_SPOOL": ("ship.spool", "Star drive charges", [("primordia:ship/spool", 1, 1, 1)], {}),
    "SHIP_JUMP": ("ship.jump", "Ship jumps", [("primordia:ship/jump", 1, 1, 1)], {}),
    "SHIP_GEAR": ("ship.gear", "Landing gear moves", [("primordia:ship/gear", 1, 1, 1)], {}),

    # ---- interface ------------------------------------------------------------------------------------
    "EDITOR_PLACE": ("editor.place", "Part added", [("primordia:editor/place1", 1, 1, 1), ("primordia:editor/place2", 1, 1, 1), ("primordia:editor/place3", 1, 1, 1)], {"spread": True}),
    "EDITOR_REMOVE": ("editor.remove", "Part removed", [("primordia:editor/remove1", 1, 1, 1), ("primordia:editor/remove2", 1, 1, 1)], {"spread": True}),
    "EDITOR_TICK": ("editor.tick", "Part reshaped", [("primordia:editor/tick", 1, 1, 1)], {}),
    "EDITOR_PAINT": ("editor.paint", "Paint applied", [("primordia:editor/paint1", 1, 1, 1), ("primordia:editor/paint2", 1, 1, 1)], {"spread": True}),
    "PAGE_TURN": ("ui.page_turn", "Page turns", [("primordia:ui/page1", 1, 0.7, 1), ("primordia:ui/page2", 1, 0.7, 1), ("primordia:ui/page3", 1, 0.7, 1)], {}),
    # The palette's button (cohesion step 10): every Tidepool button and journal link.
    "UI_CLICK": ("ui.click", "Button clicks", [("primordia:ui/click1", 1, 0.6, 1), ("primordia:ui/click2", 1, 0.6, 1), ("primordia:ui/click3", 1, 0.6, 1)], {}),
    # ---- added after the first pass (0.22 to 0.23 features) -------------------------------------------------
    "FIN_DODGE": ("tidepool.dodge", "Spawnling darts aside", [("entity.fish.swim", 1, 1, 1)], {"spread": True}),
    "REMAINS_EAT": ("remains.eat", "Remains eaten", [("entity.generic.eat", 1, 1, 1)], {"spread": True}),
    "REMAINS_PICK": ("remains.pick", "Remains picked over", [("entity.armadillo.brush", 1, 1, 1)], {"spread": True}),
    "PROWLER_HOWL": ("prowler.howl", "Night prowlers howl", [("entity.wolf.howl", 1, 1, 1)], {"spread": True, "attenuation_distance": 48}),
    "PROWLER_RAID": ("prowler.raid", "Prowler raids the stores", [("entity.fox.eat", 1, 1, 1)], {"spread": True}),
    "PARTY_SUPPLY": ("party.supply", "Supplies taken", [("block.barrel.open", 1, 1, 1)], {"spread": True}),
    "CHEER": ("town.cheer", "Citizens give thanks", [("block.amethyst_block.chime", 1, 1, 1)], {"spread": True}),
    "JOB_POSTED": ("town.job_posted", "Job posted", [("entity.item_frame.add_item", 1, 1, 1)], {"spread": True}),
    "JOB_TAKEN_DOWN": ("town.job_removed", "Job taken down", [("entity.item_frame.remove_item", 1, 1, 1)], {"spread": True}),
    "SPIRE_BELL": ("spire.bell", "Spire bell tolls", [("block.bell.use", 1, 1, 1)], {"attenuation_distance": 64}),
    "WAYSTATION_LIT": ("travel.waystation", "Waystation lantern lit", [("block.lantern.place", 1, 1, 1)], {"spread": True}),
    "SKYFALL_STREAK": ("skyfall.streak", "Something streaks across the sky", [("entity.firework_rocket.large_blast_far", 1, 1, 1)], {"attenuation_distance": 128}),
    "SKYFALL_IMPACT": ("skyfall.impact", "Skyfall crashes down", [("primordia:combat/stomp1", 0.8, 1, 1), ("primordia:combat/stomp2", 0.8, 1, 1)], {"attenuation_distance": 96}),
    "SKYFALL_GLOW": ("skyfall.glow", "Fallen stone hums", [("block.beacon.activate", 1, 1, 1)], {}),
    "SKYFALL_SHARD": ("skyfall.shard", "Sky shard rings", [("block.amethyst_block.resonate", 1, 1, 1)], {"spread": True}),
    "CITY_AGREES": ("city.agree", "City agrees", [("entity.villager.yes", 1, 1, 1)], {"spread": True}),
    "CREW_ORDER": ("vehicle.crew_order", "Crew takes orders", [("block.note_block.flute", 1, 1, 1)], {}),
    "BLINK": ("nether.blink", "Creature blinks away", [("entity.enderman.teleport", 1, 1, 1)], {"spread": True}),
}

# Synthesised voices for the land mouths (tools/sounds/calls.py): one event per mouth and slot, three variants each.
VOICE_MOUTHS = {"critter": "Small creature", "bird": "Beaked creature", "hunter": "Fanged creature", "brute": "Heavy creature",
                "tusker": "Tusked creature", "grazer": "Grazer", "drifter": "Filter-feeder"}
VOICE_VERBS = {"idle": "murmurs", "call": "calls", "roar": "roars", "growl": "growls", "hurt": "is hurt", "death": "dies", "happy": "is pleased"}
for _mouth, _who in VOICE_MOUTHS.items():
    for _slot, _verb in VOICE_VERBS.items():
        EVENTS[f"VOICE_{_mouth.upper()}_{_slot.upper()}"] = (
            f"creature.{_mouth}.{_slot}", f"{_who} {_verb}",
            [(f"primordia:voice/{_mouth}/{_slot}{n}", 1, 1, 1) for n in (1, 2, 3)], {"spread": True})

# How each mouth bites (tools/sounds/strikes.py).
for _bite in ("nip", "beak", "fangs", "crusher", "gore", "chomp", "slurp"):
    EVENTS[f"BITE_{_bite.upper()}"] = (f"creature.bite.{_bite}", "Creature bites", [(f"primordia:bite/{_bite}{n}", 1, 1, 1) for n in (1, 2, 3)], {"spread": True, "subtitle_key": "creature.bite"})

# The world's own sound (tools/sounds/places.py): beds that loop all round you, and lives heard from far off now and then.
# core/voice/Places.java names them and decides where each belongs.
BEDS = {"meadow_day": "Meadow hums", "meadow_night": "Crickets sing", "forest_day": "Forest stirs", "forest_night": "Night insects sing",
        "jungle": "Jungle teems", "swamp": "Swamp croaks", "desert": "Dry wind blows", "snow": "Cold wind blows", "heights": "High wind blows",
        "coast": "Waves roll", "cave": "Cave echoes", "deep_cave": "Depths rumble", "undersea": "Sea stirs", "town": "Town bustles",
        "thin": "Thin wind blows", "ember": "Ground smoulders", "spores": "Spores drift"}
LIVES = {"day_piper": "Something pipes far off", "day_chatter": "Something chatters far off", "night_hoot": "Something hoots far off",
         "night_cry": "Something cries in the night", "jungle_whoop": "Something whoops far off", "swamp_boom": "Something booms far off",
         "desert_skitter": "Something skitters far off", "ice_crack": "Ice cracks far off", "gust": "Wind gusts", "cave_drip": "Water drips",
         "cave_fall": "Stones fall far off", "cave_groan": "Rock groans", "sea_moan": "Something moans in the deep",
         "sea_clicks": "Something clicks in the deep", "ember_burst": "Embers burst", "spore_bell": "Spores chime"}
for _bed, _text in BEDS.items():
    EVENTS[f"AMBIENT_{_bed.upper()}"] = (f"ambient.bed.{_bed}", _text, [(f"primordia:ambient/bed/{_bed}", 1, 1, 1)], {"stream": True})
for _life, _text in LIVES.items():
    EVENTS[f"LIFE_{_life.upper()}"] = (f"ambient.life.{_life}", _text, [(f"primordia:ambient/life/{_life}{n}", 1, 1, 1) for n in (1, 2, 3)],
                                       {"spread": True, "attenuation_distance": 64})

# A ship's rooms (tools/sounds/rooms.py). core/voyage/ship/RoomNoise.java says what is heard in which.
ROOMS = {"pipes": "Pipes tick", "blips": "Dash blips", "chart": "Star chart chimes", "servo": "Gun desk whirs", "simmer": "Pot simmers", "pulse": "Medic's station beats",
         "glass": "Flask bubbles", "leaves": "Leaves drip", "boards": "Boards creak", "hull": "Hull groans"}
for _room, _text in ROOMS.items():
    EVENTS[f"ROOM_{_room.upper()}"] = (f"room.{_room}", _text, [(f"primordia:room/{_room}{n}", 1, 1, 1) for n in (1, 2, 3)], {"attenuation_distance": 12})

# An apex's move becomes the player's (tools/sounds/grants.py): one piece for each apex, befriended and beaten, laid to core/moment/GrantBeats.java.
for _apex in ("mire", "ravager", "scree", "wreck", "mantis", "hart", "sun", "dune", "colossus", "stalker", "bellow", "elder", "ribwalker"):
    for _way, _text in (("friend", "A gift is given"), ("beaten", "A power is taken")):
        EVENTS[f"GRANT_{_apex.upper()}_{_way.upper()}"] = (f"grant.{_apex}.{_way}", _text, [(f"primordia:grant/{_apex}_{_way}", 1, 1, 1)], {"stream": True})

# A city changes hands (tools/sounds/moments.py): the ring of light that runs out over it, half a second in (core/moment/LightRing.java).
EVENTS["CITY_ANTHEM_BREAKS"] = ("city.anthem_breaks", "A tune breaks off", [("primordia:civ/anthem_breaks", 1, 1, 1)], {})
EVENTS["CITY_SEAL"] = ("city.seal", "A treaty is sealed", [("primordia:civ/seal", 1, 1, 1)], {})
for _way in ("force", "influence", "trade"):
    EVENTS[f"CITY_RING_{_way.upper()}"] = (f"city.ring.{_way}", "Light runs through the streets", [(f"primordia:civ/ring_{_way}", 1, 1, 1)], {})

# A grand act is called (tools/sounds/moments.py). Force has the war horn. core/moment/ActBeats.java has the times.
EVENTS["CITY_CALL_INFLUENCE"] = ("city.call.influence", "Voices rise together", [("primordia:civ/call_influence", 1, 1, 1)], {})
EVENTS["CITY_CALL_TRADE"] = ("city.call.trade", "Bells ring one after another", [("primordia:civ/call_trade", 1, 1, 1)], {})

# A town's square in a riot (tools/sounds/moments.py): its lamps go out, and come back when the people are answered.
EVENTS["CITY_LAMPS_OUT"] = ("city.lamps.out", "Lamps go out", [("primordia:civ/lamps_out", 1, 1, 1)], {})
EVENTS["CITY_LAMPS_BACK"] = ("city.lamps.back", "Lamps come back on", [("primordia:civ/lamps_back", 1, 1, 1)], {})
# A tribe becomes a city (tools/sounds/moments.py): the flame that leaps from the Totem to the Hall.
EVENTS["CITY_FLAME_LEAP"] = ("city.flame_leap", "A flame leaps to the Hall", [("primordia:civ/flame_leap", 1, 1, 1)], {})

# The space stage's big moments (tools/sounds/voyage_moments.py, core/moment/VoyageBeats.java).
for _name, _text in {"touchdown": "A ship touches down", "new_ground": "First steps on new ground", "ring_gold": "Light runs out over the land", "life_front": "A world comes to life",
                     "star_force": "Light runs through a star system", "star_influence": "Light runs through a star system", "star_trade": "Light runs through a star system",
                     "hq_partnership": "Bells ring together", "hq_conquest": "A great door is struck", "hq_union": "Two choirs sing as one",
                     "meet_salute": "An empire salutes", "meet_shields": "An empire raises its shields", "meet_song": "An empire sings", "ring_dark": "Darkness closes in",
                     "raider_pull": "A raider pulls at the light", "raider_falls": "A raider falls", "crossing_fleet": "A fleet gathers", "crossing_alone": "Silence between the stars",
                     "kiln_pillars": "The Kiln's pillars wake", "kiln_column": "The Kiln is lit", "galaxy_light": "Light runs through the galaxy", "fifth_world": "A dark world wakes"}.items():
    EVENTS[f"VOYAGE_{_name.upper()}"] = (f"voyage.moment.{_name}", _text, [(f"primordia:voyage/{_name}", 1, 1, 1)], {})

# The apexes (tools/sounds/apexes.py): each its own voice, warnings and blows. core/voice/ApexVoice.java says when each is heard.
APEXES = {"ravager": "Redcrag Ravager", "stalker": "Vinefang Stalker", "colossus": "Frostmane Colossus", "mire": "Miremother", "hart": "Rootcrown Hart", "mantis": "Goldenreap",
          "sun": "Sunmane Sovereign", "dune": "Dunesting Tyrant", "scree": "Screeback", "wreck": "Wreckback", "bellow": "Nightbellow", "ribwalker": "Ashen Ribwalker",
          "undertow": "Undertow", "elder": "Tidecrown Elder", "highwing": "Highwing", "warden": "Stillwarden", "cinder": "Cinderback", "rime": "Old Rime", "gloam": "Gloamjaw", "keeper": "Keeper"}
APEX_VERBS = {"idle": "stirs", "far": "calls far off", "roar": "roars", "cry": "roars", "light": "is about to strike", "heavy": "gathers itself", "hurt": "is hurt", "death": "dies"}
APEX_BLOWS = {"ravager": {"gore": "'s tusks tear", "whirl": "'s tail lands", "kick": " kicks up dust"}, "stalker": {"drop": " drops", "snare": "'s tail cracks", "rake": " claws"},
              "colossus": {"avalanche": "'s snow thunders down", "hurl": " throws ice", "boulder": "'s ice shatters", "hug": " crushes"}, "mire": {"tongue": "'s tongue lashes", "flop": " lands", "croak": " shakes the ground"},
              "hart": {"toss": " tosses", "roots": "'s roots burst up", "leaves": "'s leaves cut"}, "mantis": {"scythe": "'s scythe rings", "mow": " mows", "leap": " leaps"},
              "sun": {"swat": " swats", "pounce": " pounces", "fire": "'s fire runs"}, "dune": {"sting": " stings", "clamp": "'s jaws clamp", "sand": " bursts through sand", "swim": " moves under the sand"},
              "scree": {"roll": " rolls", "slates": "'s slates fly", "slam": " slams the ground"},
              "wreck": {"door": "'s door slams", "anchor": "'s anchor swings", "barrel": "'s barrels roll", "break": "'s barrel breaks", "claw": "'s claw snaps", "shell": "'s hull shuts"},
              "bellow": {"rake": " claws", "stones": "'s stones land", "dark": " clicks in the dark"}, "ribwalker": {"reap": " reaps", "grasp": "'s hands rise", "shroud": "'s shroud spreads"},
              "undertow": {"wave": "'s wave breaks", "snap": "'s jaws snap"}, "elder": {"surge": "'s wave breaks", "snap": "'s jaws snap", "bubbles": "'s bubbles rise"},
              "highwing": {"gale": "'s wings blow", "feathers": "'s feathers fly", "dive": " dives"}, "warden": {"stilt": "'s leg stabs", "step": " comes down", "lantern": "'s lanterns hum"},
              "cinder": {"spit": " hurls a rock", "rock": "'s rock lands", "burst": " bursts"}, "rime": {"plough": " ploughs", "blast": "'s breath howls", "stomp": " stomps"},
              "gloam": {"lure": "'s light chimes", "spores": "'s spores puff", "hood": "'s hood snaps shut"}, "keeper": {"hammer": "'s hammer falls", "forge": "'s fire runs", "quench": "'s steam bursts"}}
for _body, _name in APEXES.items():
    _said = {**{k: " " + v for k, v in APEX_VERBS.items()}, **APEX_BLOWS[_body]}
    for _slot, _what in _said.items():
        EVENTS[f"APEX_{_body.upper()}_{_slot.upper()}"] = (f"apex.{_body}.{_slot}", _name + _what, [(f"primordia:apex/{_body}/{_slot}{n}", 1, 1, 1) for n in range(1, {"hurt": 3, "death": 1}.get(_slot, 2) + 1)], {})

# The ship opening (tools/sounds/opening.py). The hum and the note loop.
for _name, _text in {"hum": "Something hums in the sky", "note": "Ship drones overhead", "beam": "Beam rises", "door": "Ship door seals", "heartbeat": "Heart beats",
                     "launch": "Ship launches you", "splash": "Water closes over you", "far": "Ship calls far away", "shudder": "Ship shudders"}.items():
    EVENTS[f"OPENING_{_name.upper()}"] = (f"opening_{_name}", _text, [(f"primordia:opening/{_name}", 1, 1, 1)], {})

# The long sleep (tools/sounds/sleep.py).
for _name, _text in {"crickets": "Crickets sing", "hum": "The ground hums", "roots": "Roots creak", "wind": "Winter wind blows", "step": "Something huge steps by",
                     "crack": "Shell cracks", "open": "Shell falls open", "dawn": "Birds greet the morning"}.items():
    EVENTS[f"SLEEP_{_name.upper()}"] = (f"sleep_{_name}", _text, [(f"primordia:sleep/{_name}", 1, 1, 1)], {})

# The creature voice ids in core/voice/Voice.java get an event each, "primordia:voice.<vanilla path>", playing the
# same vanilla files, so subtitles say what the creature is doing instead of naming a vanilla mob.
VOICE_SUBTITLES = {
    "call": "Creature calls", "roar": "Creature roars", "growl": "Creature growls", "idle": "Creature murmurs",
    "hurt": "Creature hurts", "death": "Creature dies", "bite": "Creature bites", "eat": "Creature eats",
    "dance": "Creature dances", "flare": "Creature flares", "glow": "Creature glows", "happy": "Creature is pleased", "sniff": "Creature sniffs",
}

# Call sites moved onto the events above: (file under src/main/java/dev/primordia/neoforge, line, vanilla
# SoundEvents field, event). Used once by build_sounds.py --rewrite; kept as a record of what was moved.
SITES = [
    ("social/ImpressEncounter.java", 178, "NOTE_BLOCK_CHIME", "IMPRESSED"),
    ("goods/GiftBundleItem.java", 109, "BUNDLE_DROP_CONTENTS", "GOODS_DROP"),
    ("goods/GiftBundleItem.java", 143, "BUNDLE_DROP_CONTENTS", "GOODS_DROP"),
    ("goods/FeedingTroughBlockEntity.java", 73, "GENERIC_EAT", "EAT"),
    ("goods/FeastCakeBlock.java", 62, "GENERIC_EAT", "EAT"),
    ("tidepool/DriftFood.java", 160, "PLAYER_LEVELUP", "REWARD_CHIME"),
    ("tidepool/DriftFood.java", 202, "GENERIC_EAT", "EAT"),
    ("tidepool/DriftFood.java", 220, "PLAYER_LEVELUP", "REWARD_CHIME"),
    ("social/Effects.java", 22, "NOTE_BLOCK_BASEDRUM", "DISPLAY_DANCE"),
    ("social/Effects.java", 28, "ARMOR_EQUIP_ELYTRA", "DISPLAY_FLARE"),
    ("social/Effects.java", 32, "AMETHYST_BLOCK_CHIME", "DISPLAY_GLOW"),
    ("tidepool/Mates.java", 126, "AXOLOTL_IDLE_WATER", "TIDE_MATE"),
    ("tidepool/Mates.java", 145, "TURTLE_EGG_HATCH", "EGG_HATCH"),
    ("tidepool/TidePool.java", 210, "TURTLE_EGG_HATCH", "EGG_HATCH"),
    ("tidepool/TidePool.java", 262, "TURTLE_EGG_HATCH", "EGG_HATCH"),
    ("tidepool/TidePool.java", 570, "PLAYER_SPLASH", "TIDE_SPLASH"),
    ("tidepool/TidePool.java", 606, "TURTLE_EGG_HATCH", "EGG_HATCH"),
    ("tidepool/TidePool.java", 634, "TURTLE_EGG_HATCH", "EGG_HATCH"),
    ("tidepool/TidePool.java", 738, "FOX_BITE", "TIDE_BITE"),
    ("goods/BarterStumpBlockEntity.java", 117, "VILLAGER_TRADE", "TRADE_DEAL"),
    ("progress/Progression.java", 108, "PLAYER_LEVELUP", "REWARD_CHIME"),
    ("progress/Progression.java", 116, "PLAYER_LEVELUP", "MILESTONE"),
    ("progress/Progression.java", 141, "PLAYER_LEVELUP", "REWARD_CHIME"),
    ("progress/BoneWhistleItem.java", 77, "NOTE_BLOCK_FLUTE", "TRIBE_FLUTE"),
    ("progress/BoneWhistleItem.java", 89, "NOTE_BLOCK_BELL", "TRIBE_CHIME"),
    ("progress/BoneWhistleItem.java", 132, "NOTE_BLOCK_FLUTE", "TRIBE_FLUTE"),
    ("progress/StudyLadders.java", 54, "UI_TOAST_CHALLENGE_COMPLETE", "GOAL_COMPLETE"),
    ("goods/HideDrumItem.java", 51, "NOTE_BLOCK_BASEDRUM", "TRIBE_DRUM"),
    ("progress/LoopGoals.java", 103, "AMETHYST_BLOCK_CHIME", "INSTINCT_CHIME"),
    ("progress/LoopGoals.java", 151, "UI_TOAST_CHALLENGE_COMPLETE", "GOAL_COMPLETE"),
    ("form/SpitGlob.java", 120, "SLIME_SQUISH_SMALL", "SPIT_HIT"),
    ("form/ActiveAbilities.java", 145, "GOAT_LONG_JUMP", "LEAP"),
    ("form/ActiveAbilities.java", 201, "PLAYER_ATTACK_STRONG", "HIT_HEAVY"),
    ("form/ActiveAbilities.java", 256, "PLAYER_ATTACK_SWEEP", "HIT_SWIPE"),
    ("form/ActiveAbilities.java", 265, "LLAMA_SPIT", "SPIT"),
    ("progress/Goals.java", 96, "UI_TOAST_CHALLENGE_COMPLETE", "GOAL_COMPLETE"),
    ("progress/Goals.java", 239, "UI_TOAST_CHALLENGE_COMPLETE", "GOAL_COMPLETE"),
    ("progress/Goals.java", 286, "ALLAY_AMBIENT_WITH_ITEM", "PATH_KINDRED"),
    ("progress/Goals.java", 296, "GOAT_HORN_SOUND_VARIANTS", "PATH_ADAPTIVE"),
    ("progress/Goals.java", 305, "RAVAGER_ROAR", "PATH_HUNTER"),
    ("progress/DailyInstincts.java", 178, "PLAYER_LEVELUP", "REWARD_CHIME"),
    ("progress/DailyInstincts.java", 211, "UI_TOAST_CHALLENGE_COMPLETE", "GOAL_COMPLETE"),
    ("progress/HerdGrazing.java", 94, "GOAT_AMBIENT", "HERD_CALL"),
    ("breeding/EggBlockEntity.java", 91, "SNIFFER_EGG_CRACK", "EGG_CRACK"),
    ("breeding/EggBlockEntity.java", 114, "SNIFFER_EGG_HATCH", "EGG_HATCH_BIG"),
    ("breeding/Breeding.java", 80, "SNIFFER_EGG_PLOP", "EGG_LAY"),
    ("work/BuildingPlansItem.java", 68, "BOOK_PAGE_TURN", "PAGE_TURN"),
    ("work/Work.java", 100, "VILLAGER_WORK_CARTOGRAPHER", "PLANS_DRAWN"),
    ("work/Building.java", 411, "VILLAGER_WORK_MASON", "BUILDER_WORK"),
    ("tribe/Tribes.java", 258, "NOTE_BLOCK_BASEDRUM", "TRIBE_DRUM"),
    ("tribe/Tribes.java", 431, "TURTLE_EGG_HATCH", "EGG_HATCH"),
    ("breeding/CreatureEggItem.java", 44, "SNIFFER_EGG_PLOP", "EGG_LAY"),
    ("tribe/TribeHuts.java", 453, "VILLAGER_WORK_CARTOGRAPHER", "PLANS_DRAWN"),
    ("tribe/TribeRoles.java", 200, "NOTE_BLOCK_DIDGERIDOO", "TRIBE_HORN"),
    ("tribe/TribeUpgradeData.java", 89, "ANVIL_USE", "TRIBE_CRAFT"),
    ("tribe/TribeUpgradeData.java", 105, "ANVIL_USE", "TRIBE_CRAFT"),
    ("tribe/Alliances.java", 248, "ARMOR_EQUIP_IRON", "ALLIANCE"),
    ("tribe/Alliances.java", 258, "VILLAGER_YES", "TRIBE_AGREE"),
    ("tribe/Alliances.java", 477, "RAID_HORN", "WAR_HORN"),
    ("tribe/TribeLife.java", 187, "FLINTANDSTEEL_USE", "HEARTH_LIGHT"),
    ("tribe/TribeLife.java", 196, "NOTE_BLOCK_BASEDRUM", "TRIBE_DRUM"),
    ("tribe/TribeLife.java", 202, "NOTE_BLOCK_FLUTE", "TRIBE_FLUTE"),
    ("goods/CallHornItem.java", 50, "GOAT_HORN_SOUND_VARIANTS", "CALL_HORN"),
    ("goods/CallHornItem.java", 62, "GOAT_HORN_SOUND_VARIANTS", "CALL_HORN"),
    ("stage/Transitions.java", 91, "PLAYER_SPLASH_HIGH_SPEED", "STAGE_EMERGE"),
    ("stage/Transitions.java", 118, "FIRECHARGE_USE", "STAGE_TOTEM"),
    ("stage/Stages.java", 117, "UI_TOAST_CHALLENGE_COMPLETE", "STAGE_ADVANCE"),
    ("civ/Towns.java", 316, "BELL_BLOCK", "TOWN_BELL"),
    ("civ/Towns.java", 486, "BELL_BLOCK", "TOWN_BELL"),
    ("civ/Towns.java", 487, "PLAYER_LEVELUP", "MILESTONE"),
    ("tidepool/SeaDefence.java", 39, "THORNS_HIT", "SPINES"),
    ("civ/war/TownRaids.java", 279, "RAID_HORN", "WAR_HORN"),
    ("tribe/HutStakeItem.java", 52, "WOOD_HIT", "STAKE"),
    ("tribe/HutStakeItem.java", 67, "WOOD_HIT", "STAKE"),
    ("form/Stealth.java", 104, "FOX_SNIFF", "SCENT"),
    ("form/Stealth.java", 143, "PLAYER_ATTACK_CRIT", "HIT_AMBUSH"),
    ("civ/war/Sieges.java", 425, "BELL_BLOCK", "SIEGE_ALARM"),
    ("civ/war/Sieges.java", 490, "IRON_DOOR_OPEN", "SIEGE_GATE"),
    ("civ/war/Sieges.java", 509, "BELL_BLOCK", "SIEGE_ALARM"),
    ("civ/war/Sieges.java", 650, "BELL_BLOCK", "SIEGE_ALARM"),
    ("civ/rival/TradeDeals.java", 195, "PLAYER_LEVELUP", "MILESTONE"),
    ("tribe/TribeGoals.java", 152, "BUNDLE_DROP_CONTENTS", "GOODS_DROP"),
    ("tribe/TribeGoals.java", 210, "CROP_BREAK", "TRIBE_HARVEST"),
    ("tribe/TribeGoals.java", 319, "FISHING_BOBBER_SPLASH", "TRIBE_FISH"),
    ("tribe/TribeGoals.java", 319, "GRASS_BREAK", "TRIBE_GATHER"),
    ("progress/Giants.java", 159, "RAVAGER_STEP", "GIANT_STEP"),
    ("progress/Giants.java", 252, "UI_TOAST_CHALLENGE_COMPLETE", "GOAL_COMPLETE"),
    ("civ/rival/TradeRoutes.java", 120, "VILLAGER_YES", "TRIBE_AGREE"),
    ("civ/rival/TradeRoutes.java", 175, "VILLAGER_TRADE", "TRADE_DEAL"),
    ("progress/GoalScent.java", 121, "FOX_SNIFF", "SCENT"),
    ("progress/Onboarding.java", 43, "AMETHYST_BLOCK_CHIME", "INSTINCT_CHIME"),
    ("civ/vehicle/Vehicles.java", 229, "SMITHING_TABLE_USE", "WORKSHOP_DESIGN"),
    ("civ/vehicle/Vehicles.java", 294, "ANVIL_USE", "VEHICLE_BUILT"),
    ("civ/vehicle/Vehicles.java", 330, "ZOMBIE_BREAK_WOODEN_DOOR", "VEHICLE_WRECK"),
    ("civ/vehicle/Vehicles.java", 374, "ZOMBIE_ATTACK_WOODEN_DOOR", "RAM_HIT"),
    ("civ/vehicle/Vehicles.java", 392, "CROSSBOW_SHOOT", "LAUNCHER_FIRE"),
    ("civ/vehicle/Vehicles.java", 401, "GENERIC_EXPLODE", "LAUNCHER_HIT"),
    ("civ/ClaimPosts.java", 135, "VILLAGER_WORK_CARTOGRAPHER", "PLANS_DRAWN"),
    ("civ/travel/SignalPosts.java", 262, "BELL_BLOCK", "SIGNAL_RING"),
    ("civ/travel/SignalPosts.java", 297, "BELL_RESONATE", "SIGNAL_LINK"),
    ("civ/war/GuardPosts.java", 240, "ARMOR_EQUIP_GENERIC", "GUARD_POST"),
    ("civ/war/GuardPosts.java", 516, "SKELETON_SHOOT", "GUARD_SHOOT"),
    ("civ/rival/Atlas.java", 152, "VILLAGER_WORK_CARTOGRAPHER", "PLANS_DRAWN"),
    ("civ/influence/Festivals.java", 289, "BELL_BLOCK", "TOWN_BELL"),
    ("civ/influence/Festivals.java", 358, "NOTE_BLOCK_BELL", "FESTIVAL_BELL"),
    ("civ/influence/Festivals.java", 386, "NOTE_BLOCK_CHIME", "FESTIVAL_CHIME"),
    ("civ/influence/Festivals.java", 388, "NOTE_BLOCK_BASS", "FESTIVAL_BASS"),
    ("entity/HitSides.java", 51, "ANVIL_LAND", "HIT_GUARDED"),
    ("entity/HitSides.java", 55, "PLAYER_ATTACK_KNOCKBACK", "HIT_SOFT"),
    ("entity/HitSides.java", 59, "PLAYER_ATTACK_CRIT", "HIT_OPEN"),
    ("entity/HitSides.java", 60, "BONE_BLOCK_BREAK", "BONE_CRACK"),
    ("nest/Migrations.java", 115, "FOX_SNIFF", "SCENT"),
    ("nest/Migrations.java", 206, "PLAYER_LEVELUP", "MILESTONE"),
    ("entity/CreatureEntity.java", 290, "PLAYER_LEVELUP", "MILESTONE"),
    ("entity/CreatureEntity.java", 312, "PLAYER_LEVELUP", "REWARD_CHIME"),
    ("entity/CreatureEntity.java", 793, "RAVAGER_STEP", "CHARGE_PAW"),
    ("entity/CreatureEntity.java", 816, "RAVAGER_ATTACK", "CHARGE_HIT"),
    ("entity/CreatureEntity.java", 826, "ZOMBIE_ATTACK_WOODEN_DOOR", "CHARGE_CRASH"),
    ("entity/CreatureEntity.java", 827, "ANVIL_LAND", "CLANG"),
    ("entity/CreatureEntity.java", 890, "RAVAGER_STUNNED", "STAGGER"),
    ("entity/CreatureEntity.java", 970, "GOAT_LONG_JUMP", "LEAP"),
    ("entity/CreatureEntity.java", 979, "GOAT_LONG_JUMP", "LEAP"),
    ("entity/CreatureEntity.java", 991, "PLAYER_ATTACK_STRONG", "HIT_HEAVY"),
    ("entity/NestBlock.java", 128, "GENERIC_EAT", "EAT"),
    ("entity/NestBlock.java", 257, "TURTLE_EGG_HATCH", "EGG_HATCH"),
    ("entity/CreatureMoves.java", 124, "LLAMA_SPIT", "SPIT"),
    ("entity/CreatureMoves.java", 171, "GOAT_LONG_JUMP", "LEAP"),
    ("entity/CreatureMoves.java", 188, "PLAYER_ATTACK_STRONG", "HIT_HEAVY"),
    ("entity/CreatureMoves.java", 215, "PLAYER_ATTACK_SWEEP", "HIT_SWIPE"),
    ("entity/CreatureMoves.java", 246, "PHANTOM_FLAP", "WING_BEAT"),
    ("entity/CreatureMoves.java", 292, "SWEET_BERRY_BUSH_BREAK", "AMBUSH_RUSTLE"),
    ("tribe/RivalRaids.java", 158, "RAID_HORN", "WAR_HORN"),
    ("wild/HerdNestBlockEntity.java", 115, "TURTLE_EGG_HATCH", "EGG_HATCH"),
    ("wild/HerdNestBlockEntity.java", 170, "TURTLE_EGG_BREAK", "EGG_BREAK"),
    ("entity/PartHooks.java", 47, "PLAYER_ATTACK_SWEEP", "HIT_SWIPE"),
    ("tribe/Rivals.java", 543, "VILLAGER_YES", "TRIBE_AGREE"),
    ("tribe/Rivals.java", 572, "VILLAGER_YES", "TRIBE_AGREE"),
    ("tribe/Rivals.java", 581, "VILLAGER_YES", "TRIBE_AGREE"),
    ("civ/TownBuildings.java", 199, "VILLAGER_WORK_CARTOGRAPHER", "PLANS_DRAWN"),
    ("nest/Raids.java", 165, "RAID_HORN", "WAR_HORN"),
    ("entity/PartMoves.java", 139, "ZOMBIE_ATTACK_WOODEN_DOOR", "CRUNCH"),
    ("entity/PartMoves.java", 140, "PLAYER_ATTACK_SWEEP", "HIT_SWIPE"),
    ("entity/PartMoves.java", 141, "PLAYER_ATTACK_KNOCKBACK", "TAIL_SLAM"),
    ("entity/PartMoves.java", 142, "GENERIC_EXPLODE", "STOMP"),
    ("entity/Bonds.java", 40, "WOLF_SHAKE", "BOND_SHAKE"),
    ("entity/Bonds.java", 46, "CAT_PURREOW", "BOND_PURR"),
    ("entity/Bonds.java", 66, "BUNDLE_DROP_CONTENTS", "GOODS_DROP"),
    ("entity/Bonds.java", 75, "PLAYER_LEVELUP", "REWARD_CHIME"),
    ("entity/Bonds.java", 108, "FOX_SNIFF", "SCENT"),
    ("entity/Bonds.java", 121, "PLAYER_LEVELUP", "REWARD_CHIME"),
    ("entity/Bonds.java", 131, "PLAYER_LEVELUP", "MILESTONE"),
    ("wild/HerdNests.java", 131, "TURTLE_EGG_BREAK", "EGG_BREAK"),
]
