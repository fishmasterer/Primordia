package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Development only: with {@code -Dprimordia.shots=true} the client makes a flat creative world, sets up a few
 * scenes (the starter beside a cow, wolf and camel; playing as the starter; the status screen), saves
 * screenshots to run/screenshots and quits. Lets a build machine take real in-game screenshots unattended:
 * {@code xvfb-run -s "-screen 0 854x480x24" ./gradlew runClient -Pshots}. Does nothing otherwise.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DevShots {
    private DevShots() {}

    static final boolean HERD = "herd".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=crawl}: a sea start, crawling ashore and {@code /primordia skip ready_tribe}, with the HUD showing. */
    static final boolean CRAWL = "crawl".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=pool}: the Tide Pool at three sizes, a swimmer not yet met and met, and crawling out ({@link PoolShots}); also a part of the release ones. */
    static final boolean POOL = "pool".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=huts}: a tribe's huts in its colours, repainted, the Hut Stake's spots, a site and the Huts tab. */
    static final boolean HUTS = "huts".equals(System.getProperty("primordia.shots"));
    static final boolean GOODS = "goods".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=title}: the main menu at the window's GUI scale, then at GUI scale 1, and quits. */
    static final boolean TITLE = "title".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=menus}: Options and Video outside a world, the pause menu and Options in one, then Select World. */
    static final boolean MENUS = "menus".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=ship}: the Shipyard from the title screen: a ship being built, the mirror, a failing flight check, Fix it, a starter and paint. */
    static final boolean SHIP = "ship".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=paint}: the Shipyard's paint: the whole ship in three colours, a section of its own, the palettes and Test. */
    static final boolean PAINT = "paint".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=galaxy}: the galaxy map from the title screen, with a made-up team's stars: near, far and in flight. */
    static final boolean GALAXY = "galaxy".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=star}: the card for a star, each way and at both sizes ({@link StarShots}). */
    static final boolean STAR = "star".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=colony}: Hush from the same spot at each level, then every tab of a colony's screen there; also a part of the release ones. */
    static final boolean COLONY = "colony".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=deeds}: the journal's Deeds tab, the philosophy's recap card and the map's line, from the title screen. */
    static final boolean DEEDS = "deeds".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=catalogue}: a card of each kind on the journal's Catalogue tab, from the title screen. */
    static final boolean CATALOGUE = "catalogue".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=deep}: flying in the Deep, drawn from the title screen: beside home, coming to a planet, a warp and a black hole. */
    static final boolean DEEP = "deep".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=nest}: a Nest's five looks, a working Nest and its ground's edge, and its tabs as the server sends them. */
    static final boolean NEST = "nest".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=town_sheet}: a town's sheet and what it leads to ({@link TownSheetShots}). */
    static final boolean TOWN_SHEET = "town_sheet".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=town_plan}: the planner over a town that stands ({@link TownPlanShots}). */
    static final boolean TOWN_PLAN = "town_plan".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=people}: a town's people ({@link PeopleShots}). */
    static final boolean PEOPLE = "people".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=rooms}: the room inside a ship, furnished, from the door and from the far wall. */
    static final boolean ROOMS = "rooms".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=packs}: ships, space and planets' skies with a shader pack and without ({@link PackShots}). */
    static final boolean PACKS = "packs".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=parts}: the creature editor's part list: just opened, scrolled, and while the body changes. */
    static final boolean PARTS = "parts".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=drag}: parts in the creature editor dragged and resized with the game's own mouse, on two bodies; the log says what each did. */
    /** {@code -Pshots=editor}: the creature editor in every mode, country, light and screen size, then all of {@code drag} ({@link EditorShots}). */
    /** {@code -Pshots=bodies}: the bodies for a tribe's jobs in the editor ({@link JobBodyShots}). */
    static final boolean BODIES = "bodies".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=song}: the song match between two players ({@link SongShots}). */
    static final boolean SONG = "song".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=shape}: the Shape view ({@link ShapeShots}). */
    static final boolean SHAPE = "shape".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=skills}: the skill page at each stage, a hero's, and tracks on the ground ({@link SkillShots}). */
    static final boolean SKILLS = "skills".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=scenes}: a creature in the wide country, the Nest and the beach ({@link SceneShots}). */
    static final boolean SCENES = "scenes".equals(System.getProperty("primordia.shots"));
    static final boolean EDITOR = "editor".equals(System.getProperty("primordia.shots"));
    static final boolean DRAG = "drag".equals(System.getProperty("primordia.shots"));
    static final boolean FIRST = "first".equals(System.getProperty("primordia.shots"));
    static final boolean DECK = "deck".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=walk}: Walk mode on a Dart on its pad: the dark yard, the ghost where a module goes, the plan in blue and red, the list. */
    static final boolean WALK = "walk".equals(System.getProperty("primordia.shots"));
    static final boolean FLY = java.util.Set.of("fly", "smooth", "hull").contains(System.getProperty("primordia.shots", ""));
    /** {@code -Pshots=release}: each release's one look at the real client: all of {@code galaxy}, the Test menu's pages, travel between Nests, ranged parts, planet creatures, talks with empires, then all of {@code fly} and {@code rooms}. */
    static final boolean RELEASE = "release".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=civ}: the Civilization stage in a world from the last release ({@link CivShots}). */
    static final boolean CIV = "civ".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=plants}: a generated planet's plant colours, on every leaf and on moss, then the same blocks at home. */
    static final boolean PLANTS = "plants".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=sky}: planets' skies ({@link HeavenShots}). */
    static final boolean SKY = "sky".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=atlas}: the Atlas of a new town in natural land ({@link AtlasShots}). */
    static final boolean ATLAS = "atlas".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=screens}: the town sheet, the Party screen and the Atlas, one after another in one world of natural land. */
    static final boolean SCREENS = "screens".equals(System.getProperty("primordia.shots"));
    private static int screen, screenFrom = 200;
    /** {@code -Pshots=planner}: the town planner over a made-up town, from the title screen ({@link PlannerShots}). */
    static final boolean PLANNER = "planner".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=lords}: lords and rulers in their cloaks, and what those cost ({@link LordShots}). */
    static final boolean LORDS = "lords".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=crowd}: a full rival city and its citizens ({@link CrowdShots}). */
    static final boolean CROWD = "crowd".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=try}: the Test menu and every setup on its first page, on natural land ({@link TryShots}). */
    static final boolean TRY = "try".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=market}: a city's Market screen ({@link MarketShots}). */
    static final boolean MARKET = "market".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=won}: the field after a won battle ({@link WonShots}). */
    static final boolean WON = "won".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=workshop}: a market keeper's pages about workshops ({@link WorkshopShots}). */
    static final boolean WORKSHOP = "workshop".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=bargain}: the bargaining table with a chief ({@link BargainShots}). */
    static final boolean BARGAIN = "bargain".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=battle}: two armies on a battlefield ({@link BattleShots}). */
    static final boolean BATTLE = "battle".equals(System.getProperty("primordia.shots")) || BattleShots.ORDERS;
    /** {@code -Pshots=seats}: bodies on the seats of new and old vehicles, and the Workshop's list of them ({@link VehicleShots}). */
    static final boolean SEATS = "seats".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=pad}: a Vehicle Workshop's pad: marked out, blocked, a vehicle going up on it, and its screen ({@link VehicleShots}). */
    static final boolean PAD = "pad".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=moments}: the staged moments of the Creature stage ({@link MomentShots}). */
    static final boolean MOMENTS = "moments".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=opening}: the ship that takes a player to the sea, a shot of each part of it ({@link OpeningShots}). */
    static final boolean OPENING = System.getProperty("primordia.shots", "").startsWith("opening");
    /** {@code -Pshots=glide}: a glide on one's own wings, a picture of every tick ({@link GlideShots}). */
    static final boolean GLIDE = "glide".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=bones}: a player's old bones, the way back to them and the digging ({@link BonesShots}). */
    static final boolean BONES = "bones".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=sleep}: the long sleep of a player who begins on land, the same way ({@link SleepShots}). */
    static final boolean SLEEP = "sleep".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=party}: the Party and Recruits screens ({@link PartyShots}). */
    static final boolean PARTY = "party".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=tribe}: the Tribe stage as it plays, in real country ({@link TribeShots}). */
    static final boolean TRIBE = "tribe".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=journal}: every word of the Journal, some with a group open, at three sizes, then poked at random ({@link JournalShots}). */
    static final boolean JOURNAL = "journal".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=hud}: the Creature stage's displays and the look-at label, at four sizes ({@link HudShots}). */
    static final boolean HUD = "hud".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=siege}: the siege screen ({@link SiegeShots}). */
    static final boolean SIEGE = "siege".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=bossbars}: every apex's own health bar ({@link BossBarShots}). */
    static final boolean BOSS_BARS = "bossbars".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=gate}: the screen before an apex's arena ({@link GateShots}). */
    static final boolean GATE = "gate".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=creatures}: the pack column and the Creatures screen ({@link CreaturesShots}). */
    static final boolean CREATURES = "creatures".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=looks}: how creatures look ({@link LookShots}); also a part of the release ones. */
    static final boolean LOOKS = "looks".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=powers}: each of the mobs' powers, used once ({@link PowerShots}); also a part of the release ones. */
    static final boolean POWERS = "powers".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=apexes}: fights in the apexes' own arenas ({@link ApexShots}); also a part of the release ones. */
    static final boolean APEXES = "apexes".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=dress}: the rooms of a plain ship, as each is dressed by what it is for ({@link DressShots}). */
    static final boolean DRESS = "dress".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=mates}: creatures that crew a ship, and their screen ({@link MatesShots}). */
    static final boolean MATES = "mates".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=lived}: a lived-in ship: its screens, tables, bench and lockers ({@link LivedShots}). */
    static final boolean LIVED = "lived".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=ground}: creatures on each kind of ground, with and without what ties them to it ({@link GroundShots}). */
    static final boolean GROUND = "ground".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=air}: the air of the home world by land and hour ({@link AirShots}). */
    static final boolean AIR = "air".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=elements}: water, dry land, the dark and the sun on a player's own body ({@link ElementsShots}). */
    static final boolean ELEMENTS = "elements".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=befriend}: a wild creature from first sight to the touch of heads ({@link BefriendShots}). */
    static final boolean BEFRIEND = "befriend".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=new}: what 0.41.0 added, on flat land ({@link NewShots}). */
    static final boolean NEW = "new".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=valley}: a new world's first moments, as whoever made it sees them ({@link NewShots}). */
    static final boolean VALLEY = "valley".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=firstday}: a new player's day as a human, from the ledge to the ship's light ({@link FirstDayShots}). */
    static final boolean FIRST_DAY = "firstday".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=below}: finds, giants and bosses of the sea and the caves, in an ordinary world ({@link BelowShots}). */
    static final boolean BELOW = "below".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=space}: a town's first steps in space, from the pad to its first sale ({@link FirstSpaceShots}); also a part of the release ones. */
    static final boolean SPACE = "space".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=home}: an empire's headquarters, and the scene of each way to win it ({@link HomeShots}); also a part of the release ones. */
    static final boolean HOME = "home".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=meetings}: ships met in space, an empire's fleet and harbour, and a boarding ({@link MeetingShots}); also a part of the release ones. */
    static final boolean MEETINGS = "meetings".equals(System.getProperty("primordia.shots"));
    /** {@code -Pshots=touch}: a phone's fingers in the world and on the screens, over the phone's own line ({@link TouchShots}). */
    static final boolean TOUCH = "touch".equals(System.getProperty("primordia.shots"));
    /** Whether the game was started for any of them. Not a list of the names: every new one would have to change the same line. */
    static final boolean ENABLED = System.getProperty("primordia.shots") != null;
    static boolean worldRequested;
    static int tick = -1;

    /** Levels a field round the player for the town that the town sheet looks down on: no hill or tree stands before the view. */
    private static void field(net.minecraft.server.level.ServerPlayer p) {
        var level = p.serverLevel();
        int x = p.getBlockX(), z = p.getBlockZ(), y = Math.max(level.getSeaLevel() + 1, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, x, z)), r = 40;
        for (net.minecraft.core.BlockPos b : net.minecraft.core.BlockPos.betweenClosed(x - r, y - 3, z - r, x + r, y + 40, z + r)) {
            var want = b.getY() < y - 1 ? net.minecraft.world.level.block.Blocks.DIRT : b.getY() == y - 1 ? net.minecraft.world.level.block.Blocks.GRASS_BLOCK : net.minecraft.world.level.block.Blocks.AIR;
            if (!level.getBlockState(b).is(want)) level.setBlock(b, want.defaultBlockState(), 2 | 16);
        }
        p.teleportTo(x + 0.5, y, z + 0.5);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (!ENABLED || dev.primordia.neoforge.client.moment.FilmShots.ON || GrantShots.ON || LiveShots.ON) return;
        Minecraft mc = Minecraft.getInstance();
        if (TITLE) {
            title(mc);
            return;
        }
        if (CIV) {
            CivShots.tick(mc);
            return;
        }
        if (MENUS) {
            menus(mc);
            return;
        }
        if (SHIP) {
            ship(mc);
            return;
        }
        if (PAINT) {
            paint(mc);
            return;
        }
        if (GALAXY || RELEASE && !galaxyDone) {
            galaxy(mc);
            return;
        }
        if (DEEP) {
            deep(mc);
            return;
        }
        if (PLANNER) {
            if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
            else if ((tick >= 0 || mc.screen instanceof TitleScreen) && PlannerShots.run(mc, ++tick)) mc.stop();
            return;
        }
        if (CATALOGUE) {
            if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
            else if (tick >= 0 || mc.screen instanceof TitleScreen) {
                if (CatalogueShots.run(mc, ++tick)) mc.stop();
            }
            return;
        }
        if (DEEDS) {
            deeds(mc);
            return;
        }
        if (BATTLE && BattleShots.tick(mc)) return;
        if (!worldRequested && mc.screen instanceof TitleScreen) {
            worldRequested = true;
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            // What an earlier run left there would be in the way.
            if (mc.getLevelSource().levelExists("primordia-shots")) {
                try (var old = mc.getLevelSource().createAccess("primordia-shots")) {
                    old.deleteLevel();
                } catch (java.io.IOException stuck) {
                    com.mojang.logging.LogUtils.getLogger().warn("The last run's world is still there", stuck);
                }
            }
            mc.createWorldOpenFlows().createFreshLevel("primordia-shots",
                    new LevelSettings("primordia-shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(20261215L, false, false),
                    ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(ATLAS || SCREENS || GLIDE || ROOMS || FLY || RELEASE || TRY || AIR || VALLEY || FIRST_DAY || TRIBE || BELOW || GATE || SPACE ? WorldPresets.NORMAL : WorldPresets.FLAT).value().createWorldDimensions(),
                    null);
            return;
        }
        if (!worldRequested && mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (ATLAS) {
            if (mc.player != null && mc.level != null && AtlasShots.run(mc, ++tick)) mc.stop();
            return;
        }
        // Once the scenes start, keep counting while our own screens are open.
        if (mc.player == null || mc.level == null || tick < 0 && mc.screen != null) return;
        tick++;
        var c = mc.player.connection;
        if (SCREENS) {
            int t = tick - screenFrom;
            if (tick == 20) mc.getSingleplayerServer().execute(() -> field(mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID())));
            boolean over = false;
            try {
                over = switch (screen) { case 0 -> TownSheetShots.run(mc, t); case 1 -> PartyShots.run(mc, t); default -> AtlasShots.run(mc, t); };
            } catch (RuntimeException broken) { // the rest is still worth seeing
                LOG.error("Shots: part {} failed at tick {}", screen + 1, t, broken);
            }
            if (over || t > 4000) {
                LOG.info("Shots: part {} of 3 is over", screen + 1);
                if (++screen == 3) mc.stop();
                else {
                    mc.setScreen(null);
                    screenFrom = tick + 1;
                }
            }
            return;
        }
        if (PACKS) {
            PackShots.tick(mc, tick);
            return;
        }
        if (AIR) {
            AirShots.tick(mc, tick);
            return;
        }
        if (DRESS) {
            DressShots.tick(mc, tick);
            return;
        }
        if (MATES) {
            MatesShots.tick(mc, tick);
            return;
        }
        if (LIVED) {
            LivedShots.tick(mc, tick);
            return;
        }
        if (ELEMENTS) {
            ElementsShots.tick(mc, tick);
            return;
        }
        if (BEFRIEND) {
            BefriendShots.tick(mc, tick);
            return;
        }
        if (WORKSHOP) {
            WorkshopShots.tick(mc, tick);
            return;
        }
        if (BARGAIN) {
            BargainShots.tick(mc, tick);
            return;
        }
        if (NEW) {
            NewShots.tick(mc, tick);
            return;
        }
        if (SPACE) {
            if (FirstSpaceShots.run(mc)) mc.stop();
            return;
        }
        if (HOME) {
            if (HomeShots.run(mc)) mc.stop();
            return;
        }
        if (MEETINGS) {
            if (MeetingShots.run(mc)) mc.stop();
            return;
        }
        if (BELOW) {
            BelowShots.tick(mc, tick);
            return;
        }
        if (FIRST_DAY) {
            FirstDayShots.tick(mc, tick);
            return;
        }
        if (VALLEY) {
            NewShots.valley(mc, tick);
            return;
        }
        if (WON) {
            WonShots.tick(mc, tick);
            return;
        }
        if (TOUCH) {
            TouchShots.tick(mc, tick);
            return;
        }
        if (MARKET) {
            MarketShots.tick(mc, tick);
            return;
        }
        if (GROUND) {
            GroundShots.tick(mc, tick);
            return;
        }
        if (TRY) {
            TryShots.tick(mc, tick);
            return;
        }
        if (LORDS) {
            LordShots.tick(mc, tick);
            return;
        }
        if (CROWD) {
            CrowdShots.tick(mc, tick);
            return;
        }
        if (JoyShots.ON) {
            JoyShots.tick(mc, tick);
            return;
        }
        if (APEXES) {
            if (ApexShots.run(mc, tick)) mc.stop();
            return;
        }
        if (POWERS) {
            if (PowerShots.run(mc, tick)) mc.stop();
            return;
        }
        if (LOOKS) {
            if (LookShots.run(mc, tick)) mc.stop();
            return;
        }
        if (CREATURES) {
            if (CreaturesShots.run(mc, tick)) mc.stop();
            return;
        }
        if (BOSS_BARS) {
            if (BossBarShots.run(mc, tick)) mc.stop();
            return;
        }
        if (GATE) {
            if (GateShots.run(mc, tick)) mc.stop();
            return;
        }
        if (PARTY || SIEGE) {
            if (SIEGE ? SiegeShots.run(mc, tick) : PartyShots.run(mc, tick)) mc.stop();
            return;
        }
        if (TourShots.ON) {
            if (TourShots.run(mc, tick)) mc.stop();
            return;
        }
        if (HUD) {
            if (HudShots.run(mc, tick)) mc.stop();
            return;
        }
        if (TRIBE) {
            if (TribeShots.run(mc, tick)) mc.stop();
            return;
        }
        if (SEATS) {
            if (VehicleShots.seats(mc)) mc.stop();
            return;
        }
        if (PAD) {
            if (VehicleShots.pad(mc)) mc.stop();
            return;
        }
        if (PLANTS) {
            plants(mc, c);
            return;
        }
        if (HERD) {
            herd(mc, c);
            return;
        }
        if (MOMENTS) {
            if (MomentShots.run(mc, tick)) mc.stop();
            return;
        }
        if (GLIDE) {
            if (GlideShots.run(mc, tick)) mc.stop();
            return;
        }
        if (BONES) {
            if (BonesShots.run(mc, tick)) mc.stop();
            return;
        }
        if (OPENING || SLEEP) {
            if (SLEEP ? SleepShots.run(mc, tick) : OpeningShots.run(mc, tick)) mc.stop();
            return;
        }
        if (POOL) {
            if (PoolShots.run(mc, tick)) mc.stop();
            return;
        }
        if (CRAWL) {
            crawl(mc, c);
            return;
        }
        if (TOWN_SHEET) {
            if (TownSheetShots.run(mc, tick)) mc.stop();
            return;
        }
        if (TOWN_PLAN) {
            if (TownPlanShots.run(mc, tick)) mc.stop();
            return;
        }
        if (PEOPLE) {
            if (PeopleShots.run(mc, tick)) mc.stop();
            return;
        }
        if (NEST) {
            nest(mc, c);
            return;
        }
        if (RELEASE) {
            switch (RELEASE_ORDER[Math.min(releasePart, RELEASE_ORDER.length - 1)]) {
                case 0 -> release(mc, c);
                case 1 -> releaseTalks(mc, c);
                case 2 -> fly(mc);
                case 3 -> releaseAboard(mc, c);
                case 4 -> parts(mc);
                case 5 -> first(mc);
                case 6 -> { if (ReleaseShots.screens(mc, c, tick)) releaseNext(mc); }
                case 7 -> { if (ReleaseShots.fights(mc, c, tick)) releaseNext(mc); }
                case 9 -> { if (CatalogueShots.run(mc, tick)) releaseNext(mc); }
                case 10 -> { if (ReleaseShots.panels(mc, c, tick)) releaseNext(mc); }
                case 12 -> { if (VehicleShots.vehicles(mc)) releaseNext(mc); }
                case 17 -> { if (VehicleShots.pad(mc)) releaseNext(mc); }
                case 13 -> { if (VehicleShots.city(mc)) releaseNext(mc); }
                case 15 -> { if (ShapeShots.run(mc, tick)) releaseNext(mc); }
                case 16 -> { if (JournalShots.run(mc, tick)) releaseNext(mc); }
                case 14 -> { if (PoolShots.run(mc, tick)) releaseNext(mc); }
                case 18 -> { if (FirstSpaceShots.run(mc)) releaseNext(mc); }
                case 19 -> colony(mc, c);
                case 20 -> { if (HomeShots.run(mc)) releaseNext(mc); }
                case 21 -> { if (MeetingShots.run(mc)) releaseNext(mc); }
                case 22 -> { if (LookShots.run(mc, tick)) releaseNext(mc); }
                case 23 -> { if (PowerShots.run(mc, tick)) releaseNext(mc); }
                case 24 -> { if (ApexShots.run(mc, tick)) releaseNext(mc); }
                case 11 -> {
                    if (!ReleaseShots.shooting(mc, c, tick)) break;
                    if (System.getenv("SHOT_NEW") != null) mc.stop(); // SHOT_NEW=1: what is new, and nothing else
                    else releaseNext(mc);
                }
                default -> rooms(mc, c);
            }
            return;
        }
        if (SKY) {
            if (HeavenShots.run(mc, c, tick)) mc.stop();
            return;
        }
        if (HUTS) {
            huts(mc, c);
            return;
        }
        if (SHAPE) {
            if (!ShapeShots.done && ShapeShots.run(mc, tick)) mc.stop();
            return;
        }
        if (STAR) {
            if (StarShots.run(mc)) mc.stop();
            return;
        }
        if (SCENES) {
            if (SceneShots.run(mc, tick)) mc.stop();
            return;
        }
        if (SKILLS) {
            if (SkillShots.run(mc, tick)) mc.stop();
            return;
        }
        if (JOURNAL) {
            if (JournalShots.run(mc, tick)) mc.stop();
            return;
        }
        if (SONG) {
            if (SongShots.done || SongShots.run(mc, tick)) mc.stop();
            return;
        }
        if (BODIES) {
            if (JobBodyShots.done || JobBodyShots.run(mc, tick)) mc.stop();
            return;
        }
        if (NoClipFilm.ON) {
            if (tick > 60) NoClipFilm.ready = true;
            return;
        }
        if (EDITOR && !EditorShots.done) {
            if (EditorShots.run(mc, tick)) tick = 0;
            return;
        }
        if (DRAG || EDITOR) {
            drag(mc);
            return;
        }
        if (PARTS) {
            parts(mc);
            return;
        }
        if (FIRST) {
            first(mc);
            return;
        }
        if (DECK) {
            deck(mc);
            return;
        }
        if (WALK) {
            walk(mc);
            return;
        }
        if (FLY) {
            fly(mc);
            return;
        }
        if (ROOMS && System.getenv("SHOT_ABOARD") != null) {
            goAboard(mc, c);
            return;
        }
        if (ROOMS) {
            rooms(mc, c);
            return;
        }
        if (COLONY) {
            colony(mc, c);
            return;
        }
        if (GOODS) {
            goods(mc, c);
            return;
        }
        switch (tick) {
            case 40 -> {
                mc.options.hideGui = true;
                c.sendCommand("time set 6000");
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("kill @e[type=!player]");
            }
            case 60 -> {
                c.sendCommand("primordia spawn starter");
                c.sendCommand("summon cow -2.5 -60 0.5 {NoAI:1b,Rotation:[150f,0f]}");
                c.sendCommand("summon wolf 2.5 -60 0.5 {NoAI:1b,Rotation:[150f,0f]}");
                c.sendCommand("summon camel 5.5 -60 1.5 {NoAI:1b,Rotation:[150f,0f]}");
            }
            case 70 -> {
                c.sendCommand("data merge entity @e[type=primordia:creature,limit=1] {NoAI:1b}");
                c.sendCommand("tp @e[type=primordia:creature,limit=1] 0 -60 0 150 0");
                c.sendCommand("tp @s 0.5 -59.2 -4.2 facing 0.5 -59.6 0.3");
            }
            case 140 -> shot(mc, "after-1-starter-with-cow-wolf-camel");
            case 150 -> c.sendCommand("tp @s 2.6 -59.5 -1.6 facing 0 -59.55 0.2");
            case 200 -> shot(mc, "after-2-starter-close");
            case 210 -> c.sendCommand("tp @s -2.4 -59.3 1.6 facing 0 -59.6 0");
            case 260 -> shot(mc, "after-3-starter-side");
            case 270 -> {
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("primordia hatch");
                c.sendCommand("primordia dna add 115");
                c.sendCommand("tp @s 0 -60 4 180 10");
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
            case 340 -> shot(mc, "after-4-you-as-your-creature");
            case 350 -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                mc.setScreen(new StatusScreen());
            }
            case 400 -> shot(mc, "after-5-status-screen");
            case 410 -> {
                mc.setScreen(null);
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("primordia spawn starter");
                c.sendCommand("primordia spawn starter");
            }
            case 430 -> {
                c.sendCommand("tp @e[type=primordia:creature,limit=2,sort=nearest] 1.5 -60 -2");
                c.sendCommand("primordia spawn starter");
            }
            case 440 -> {
                var server = mc.getSingleplayerServer();
                var uuid = mc.player.getUUID();
                if (server != null) server.execute(() -> {
                    var sp = server.getPlayerList().getPlayer(uuid);
                    if (sp == null) return;
                    var list = sp.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, sp.getBoundingBox().inflate(16));
                    list.sort(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(sp)));
                    for (int i = 0; i < list.size(); i++) {
                        var cr = list.get(i);
                        cr.setNoAi(true);
                        if (i < 2) { cr.tame(sp); cr.setCustomName(net.minecraft.network.chat.Component.literal(i == 0 ? "Pebble" : "Moss")); }
                        else {
                            cr.moveTo(0, -60, -3, 0, 0);
                            cr.setImpressDisplay(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SWEET_BERRIES), 60);
                        }
                        if (i == 1) cr.setHealth(cr.getMaxHealth() * 0.4f);
                    }
                    if (list.size() > 1) list.get(0).moveTo(2, -60, -1, 0, 0);
                    if (list.size() > 1) list.get(1).moveTo(-2, -60, -1, 0, 0);
                });
                c.sendCommand("tp @s 0 -60 1 180 15");
            }
            case 492 -> shot(mc, "after-6-hud");
            case 495 -> ClientState.socialStance = true;
            case 520 -> shot(mc, "after-7-hud-social-stance");
            case 525 -> mc.setScreen(new NestScreen(new dev.primordia.neoforge.network.OpenNestPayload(
                    net.minecraft.core.BlockPos.ZERO, mc.player.getGameProfile().getName(), 120, 200, 14, 2, 3, 2, 3, "", 2, 24, true, true, "nest.level.items", 100,
                    java.util.List.of("8 minecraft:bone_block 8", "16 minecraft:hay_block 9"), 3, 140, sampleRows(1, "Bramble", "Pip"), false, java.util.List.of("14 food", "12 minecraft:oak_log", "3 minecraft:leather"),
                    new dev.primordia.neoforge.network.OpenNestPayload.Home(new dev.primordia.core.nest.NestNeeds.Look(2, 2, 120, 1, 3, 3), false,
                            java.util.List.of("settle 2 3", "food_days 10 2", "beds 1 3"), dev.primordia.neoforge.nest.NestYard.HELD, "FOSSIL|90|50|12|"))));
            case 560 -> shot(mc, "after-8-nest-screen");
            case 562 -> {
                java.util.List<dev.primordia.neoforge.network.OpenCreaturesPayload.Row> rows = new java.util.ArrayList<>();
                rows.addAll(sampleRows(0, "Mossy", "Thorn"));
                rows.addAll(sampleRows(1, "Bramble", "Pip"));
                rows.addAll(sampleRows(2, "Fen", "Quill", "Ash", "Burr", "Sedge", "Wisp", "Rook", "Loam", "Dusk", "Brindle", "Reed", "Cob", "Shale", "Nettle"));
                mc.setScreen(new CreaturesScreen(new dev.primordia.neoforge.network.OpenCreaturesPayload(net.minecraft.core.BlockPos.ZERO,
                        new dev.primordia.neoforge.network.OpenCreaturesPayload.Shell(true, mc.player.getGameProfile().getName(), true, 2, 3,
                                java.util.List.of(java.util.UUID.nameUUIDFromBytes("Bramble".getBytes()))), 3, 3, 300, rows)));
            }
            case 598 -> shot(mc, "after-8b-creatures-tab");
            case 599 -> {
                java.util.List<dev.primordia.neoforge.network.OpenCreaturesPayload.Row> rows = new java.util.ArrayList<>();
                rows.add(sampleRows(1, "Bramble").get(0).role("gatherer"));
                rows.add(sampleRows(1, "Pip").get(0).role("guard"));
                rows.addAll(sampleRows(2, "Loam", "Fen", "Quill"));
                var workers = java.util.List.of(
                        new dev.primordia.neoforge.network.OpenWorkPayload.Worker(rows.get(0).id(), "gatherer", true, "harvest", ""),
                        new dev.primordia.neoforge.network.OpenWorkPayload.Worker(rows.get(1).id(), "guard", false, "patrol", ""));
                mc.setScreen(new NestWorkScreen(new dev.primordia.neoforge.network.OpenWorkPayload(net.minecraft.core.BlockPos.ZERO,
                        new dev.primordia.neoforge.network.OpenCreaturesPayload.Shell(true, mc.player.getGameProfile().getName(), true, 2, 0, java.util.List.of()),
                        new dev.primordia.neoforge.network.OpenWorkPayload.Ground(true, 24, java.util.Map.of("guard", java.util.List.of(),
                                "gatherer", java.util.List.of("minecraft:wheat", "minecraft:sweet_berries"))), workers, rows)));
            }
            case 612 -> shot(mc, "after-8c-work-tab");
            case 614 -> mc.setScreen(new TeamScreen());
            case 620 -> TeamScreen.accept(new dev.primordia.neoforge.network.TeamInfoPayload("Pebble Pack", java.util.List.of(
                    new dev.primordia.neoforge.network.TeamInfoPayload.Member(mc.player.getUUID(), mc.player.getGameProfile().getName(), 1, "You", false, true, true),
                    new dev.primordia.neoforge.network.TeamInfoPayload.Member(java.util.UUID.nameUUIDFromBytes("mate".getBytes()), "Teammate", 1, "53 blocks SE", false, false, false)),
                    8, false, true)); // as its leader, whose name box sits above the list
            case 635 -> shot(mc, "after-9-team-screen");
            case 640 -> ClientForms.self().ifPresent(f -> mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, f.genome)));
            case 685 -> shot(mc, "after-10-editor");
            case 687 -> mc.setScreen(new CampScreen(new dev.primordia.neoforge.network.OpenTotemPayload(net.minecraft.core.BlockPos.ZERO, true,
                    "Bramble Tribe", "", "Social", "Rally", 140, 0, 0, 0, 6, 12, 80, 200, false, 0, 1L, true, 20,
                    java.util.List.of(new dev.primordia.neoforge.network.OpenTotemPayload.Member("Bramble", true, 20, 20)),
                    dev.primordia.neoforge.network.OpenTotemPayload.Card.NONE, 95, 0, false,
                    new dev.primordia.neoforge.network.TribeHudPayload.Powers("seas_bounty", true, "wild_kin", false)), dev.primordia.core.tribe.CampShots.Page.CAMP));
            case 705 -> shot(mc, "after-11-totem-tabs");
            case 707 -> {
                mc.setScreen(null);
                c.sendCommand("time set 6000");
                c.sendCommand("setblock 6 -60 6 primordia:nest[camp=true]");
                c.sendCommand("setblock 6 -59 6 primordia:totem[half=lower,carved=true]");
                c.sendCommand("setblock 6 -58 6 primordia:totem[half=upper,carved=true]");
                c.sendCommand("setblock 8 -60 6 primordia:sleeping_nest[facing=east]");
                c.sendCommand("setblock 6 -60 8 primordia:sleeping_nest[facing=south]");
                c.sendCommand("tp @s 10.5 -58.6 11.5 facing 6.5 -58.8 6.5");
            }
            case 740 -> shot(mc, "after-12-camp-totem");
            case 745 -> mc.setScreen(new HatchChoiceScreen(new dev.primordia.neoforge.network.OpenHatchChoicePayload(
                    net.minecraft.core.BlockPos.ZERO, false, "hatch.sea.water_at|188|north-west", "swimmer")));
            case 765 -> shot(mc, "after-13-hatch-choice");
            case 770 -> mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, wearing("mammoth_tusks", "mammoth_pelt", "mammoth_pillars")));
            case 800 -> shot(mc, "after-14-mammoth-parts");
            case 805 -> mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, wearing("abyssal_jaws", "abyssal_hide", "abyssal_paddles")));
            case 835 -> shot(mc, "after-15-abyssal-parts");
            case 840 -> mc.stop();
            default -> { }
        }
    }

    /** A plain body in one part family: its mouth, its body cover and its legs. */
    static dev.primordia.core.genome.Genome wearing(String mouth, String cover, String leg) {
        var zero = dev.primordia.core.anim.Vec3.ZERO;
        return new dev.primordia.core.genome.Genome(dev.primordia.core.genome.Genome.CURRENT_FORMAT, java.util.UUID.nameUUIDFromBytes(cover.getBytes()), "Sample",
                java.util.UUID.nameUUIDFromBytes("shots".getBytes()), java.util.List.of(new dev.primordia.core.genome.SpineSegment(0, 0.15, 0),
                        new dev.primordia.core.genome.SpineSegment(0.5, 0.4, -5), new dev.primordia.core.genome.SpineSegment(1, 0.28, 10)), 1.7, java.util.List.of(
                new dev.primordia.core.genome.PartPlacement("primordia:" + leg, 0.25, 90, zero, 1, true),
                new dev.primordia.core.genome.PartPlacement("primordia:" + leg, 0.7, 90, zero, 1, true),
                new dev.primordia.core.genome.PartPlacement("primordia:" + mouth, 1, 0, zero, 1, false),
                new dev.primordia.core.genome.PartPlacement("primordia:eyes_basic", 0.95, 30, zero, 1, true),
                new dev.primordia.core.genome.PartPlacement("primordia:" + cover, 0.5, 0, zero, 1, false)),
                dev.primordia.core.genome.Paint.DEFAULT, 1, 0);
    }

    /** Sample creatures for the Nest screens' shots, all in the player's own body. */
    private static java.util.List<dev.primordia.neoforge.network.OpenCreaturesPayload.Row> sampleRows(int place, String... names) {
        java.util.List<dev.primordia.neoforge.network.OpenCreaturesPayload.Row> out = new java.util.ArrayList<>();
        var genome = ClientForms.self().map(f -> f.genome);
        for (int i = 0; i < names.length; i++)
            out.add(new dev.primordia.neoforge.network.OpenCreaturesPayload.Row(place, java.util.UUID.nameUUIDFromBytes(names[i].getBytes()), names[i], genome,
                    place == 2 ? -1 : 1 - 0.3f * i, true));
        return out;
    }

    /**
     * {@code -Pshots=herd}: 24 wild creatures of one design in a line from 3 to 80 blocks away, so every level of
     * detail is on screen; logs how many designs the client received and cached, then quits.
     */
    static void herd(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        switch (tick) {
            case 40 -> {
                mc.options.hideGui = true;
                c.sendCommand("time set 6000");
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("kill @e[type=!player]");
            }
            case 60 -> {
                var server = mc.getSingleplayerServer();
                if (server == null) return;
                server.execute(() -> {
                    var level = server.overworld();
                    var design = dev.primordia.neoforge.entity.Presets.ALL.get("hexapod").apply(new java.util.UUID(0, 0));
                    for (int i = 0; i < 24; i++) {
                        var e = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                        if (e == null) continue;
                        double z = -3 - 77.0 * i / 23;
                        e.moveTo(((i % 3) - 1) * 2.5, -60, z, 0, 0);
                        e.setNoAi(true);
                        e.setGenome(design);
                        level.addFreshEntity(e);
                    }
                });
                c.sendCommand("tp @s 0.5 -57.5 3 180 12");
            }
            case 160 -> {
                shot(mc, "herd-1-line");
                int creatures = 0, resolved = 0;
                java.util.Set<Object> rigs = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                for (var e : mc.level.entitiesForRendering()) {
                    if (e instanceof dev.primordia.neoforge.entity.CreatureEntity ce) {
                        creatures++;
                        if (ce.genome().isPresent()) {
                            resolved++;
                            rigs.add(ce.rig());
                        }
                    }
                }
                org.slf4j.LoggerFactory.getLogger("primordia").info(
                        "HERD: {} creatures, {} with a body, {} designs received, {} mesh caches, {} distinct rigs",
                        creatures, resolved, dev.primordia.neoforge.species.ClientGenomes.size(), CreatureMeshes.size(), rigs.size());
            }
            case 170 -> c.sendCommand("tp @s 0.5 -59 -40 180 5");
            case 230 -> shot(mc, "herd-2-middle");
            case 240 -> mc.stop();
            default -> { }
        }
    }

    static void crawl(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        java.util.function.Consumer<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> onServer = job -> {
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayer(uuid);
                if (sp != null) job.accept(sp);
            });
        };
        switch (tick) {
            case 40 -> {
                c.sendCommand("time set 6000");
                c.sendCommand("gamemode survival");
                c.sendCommand("fill -6 -63 -6 6 -61 6 water");
                c.sendCommand("setblock 8 -60 0 primordia:nest");
                c.sendCommand("tp @s 0 -61 0 180 20");
            }
            case 60 -> onServer.accept(sp -> dev.primordia.neoforge.tidepool.TidePool.startInSea(sp, new net.minecraft.core.BlockPos(8, -60, 0)));
            case 160 -> shot(mc, "crawl-1-spawnling-hud");
            case 170 -> onServer.accept(sp -> {
                dev.primordia.neoforge.tidepool.TidePool.set(sp, dev.primordia.neoforge.tidepool.TidePool.data(sp)
                        .withGrowth(dev.primordia.core.tidepool.TidePoolRules.fullGrowth()));
                sp.teleportTo(10.5, -60, 3.5);
                dev.primordia.neoforge.tidepool.TidePool.crawlAshore(sp);
            });
            case 300 -> shot(mc, "crawl-2-land-hud-after-crawling-ashore");
            case 310 -> c.sendCommand("primordia skip ready_tribe");
            case 360 -> shot(mc, "crawl-3-after-skip-tribe");
            case 370 -> mc.stop();
            default -> { }
        }
    }

    private static final net.minecraft.core.BlockPos SHOT_NEST = new net.minecraft.core.BlockPos(200, -60, 0);

    static void nest(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        java.util.function.Consumer<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> onServer = job -> {
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayer(uuid);
                if (sp != null) job.accept(sp);
            });
        };
        java.util.function.IntConsumer tab = action -> onServer.accept(sp -> dev.primordia.neoforge.entity.NestBlock.action(sp, SHOT_NEST, action));
        java.util.function.LongConsumer dawn = day -> onServer.accept(sp -> {
            sp.serverLevel().setDayTime(day * 24000 + 1000);
            dev.primordia.neoforge.nest.NestDawnPay.pass(server);
        });
        switch (tick) {
            case 40 -> {
                mc.options.hideGui = true;
                c.sendCommand("time set 1000");
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("tp @s 0.5 -56.5 7 180 30");
            }
            case 50 -> onServer.accept(sp -> {
                for (int l = 1; l <= 5; l++)
                    sp.serverLevel().setBlock(new net.minecraft.core.BlockPos(-9 + 3 * l, -60, 0), dev.primordia.neoforge.Primordia.NEST.get().defaultBlockState()
                            .setValue(dev.primordia.neoforge.entity.NestBlock.LEVEL, l), 3);
                for (int l = 1; l <= 5; l++)
                    if (sp.serverLevel().getBlockEntity(new net.minecraft.core.BlockPos(-9 + 3 * l, -60, 0)) instanceof dev.primordia.neoforge.entity.NestBlockEntity n) n.setNestLevel(l);
            });
            case 120 -> shot(mc, "nest-1-five-looks");
            case 125 -> c.sendCommand("tp @s 200.5 -60 5.5 180 15");
            case 160 -> onServer.accept(sp -> {
                var level = sp.serverLevel();
                dev.primordia.neoforge.entity.NestBlock.hatch(sp);
                level.setBlock(SHOT_NEST, dev.primordia.neoforge.Primordia.NEST.get().defaultBlockState(), 3);
                if (!(level.getBlockEntity(SHOT_NEST) instanceof dev.primordia.neoforge.entity.NestBlockEntity nest)) return;
                nest.claim(sp);
                dev.primordia.neoforge.entity.Nests.setHome(sp, nest);
                nest.setNestLevel(3);
                nest.setFood(60);
                for (int x = 0; x < 6; x++) for (int z = 0; z < 5; z++) {
                    var at = SHOT_NEST.offset(6 + x, 0, -6 + z);
                    level.setBlock(at.below(), net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState(), 3);
                    level.setBlock(at, net.minecraft.world.level.block.Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 7), 3);
                }
                for (int i = 0; i < 2; i++) level.setBlock(SHOT_NEST.offset(-3 - 2 * i, 0, -3), dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get().defaultBlockState(), 3);
                level.setBlock(SHOT_NEST.offset(3, 0, 2), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
                level.setBlock(SHOT_NEST.offset(-4, 0, 1), net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState(), 3);
                for (int y = 0; y < 5; y++) level.setBlock(SHOT_NEST.offset(-9, y, -8), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState(), 3);
                var bodies = java.util.List.copyOf(dev.primordia.neoforge.entity.Presets.ALL.values());
                String[] names = {"Bramble", "Pip", "Gnarl", "Fen", "Quill", "Ash", "Burr", "Moss"};
                for (int i = 0; i < names.length; i++) {
                    var k = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                    k.setGenome(bodies.get(i % bodies.size()).apply(java.util.UUID.randomUUID()));
                    k.moveTo(SHOT_NEST.getX() - 3 + i, -60, 3, 180, 0);
                    k.tame(sp);
                    k.setGivenName(names[i]);
                    level.addFreshEntity(k);
                    if (i < 3) dev.primordia.neoforge.entity.NestKeeping.settle(nest, k);
                    else if (i > 4) dev.primordia.neoforge.nest.CreatureStorage.store(sp, k, true);
                }
                dev.primordia.neoforge.nest.NestJobs.tick(level, nest);
            });
            case 200, 260 -> dawn.accept(tick == 200 ? 1 : 2);
            case 265 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.BACK);
            case 300 -> shot(mc, "nest-2-nest-tab");
            case 302 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.WORK);
            case 330 -> shot(mc, "nest-3-work-tab");
            case 332 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.CREATURES);
            case 360 -> shot(mc, "nest-4-creatures-tab");
            case 362 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.STORES);
            case 390 -> shot(mc, "nest-5-stores-tab");
            case 392 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.NESTS);
            case 420 -> shot(mc, "nest-6-nests-tab");
            case 422 -> {
                mc.setScreen(null);
                mc.options.hideGui = false;
                c.sendCommand("item replace entity @s weapon.mainhand with primordia:bone_whistle");
                mc.player.getAbilities().flying = true;
                mc.player.onUpdateAbilities();
                c.sendCommand("tp @s 200.5 -48 26 180 35");
            }
            case 440 -> shot(mc, "nest-7-at-work-and-the-edge");
            // Level 5, one short of beds, a Scout with a fossil to tell of and a Seasoned creature.
            case 522 -> onServer.accept(sp -> {
                sp.teleportTo(sp.serverLevel(), 200.5, -60, 5.5, java.util.Set.of(), 180, 15);
                sp.serverLevel().setBlock(SHOT_NEST.offset(40, 0, 20), dev.primordia.neoforge.Primordia.FOSSIL.get().defaultBlockState(), 3);
                if (!(sp.serverLevel().getBlockEntity(SHOT_NEST) instanceof dev.primordia.neoforge.entity.NestBlockEntity nest)) return;
                nest.setNestLevel(4);
                nest.setFood(150);
                var first = java.util.List.copyOf(nest.residents().keySet());
                dev.primordia.neoforge.nest.NestJobs.pin(nest, first.get(0), dev.primordia.core.job.JobCatalogue.SCOUT);
                nest.serve(first.get(1), java.util.Map.of(nest.residents().get(first.get(1)).working(), dev.primordia.core.nest.NestService.DAYS));
                for (int i = 2; i < 4; i++) sp.serverLevel().setBlock(SHOT_NEST.offset(-3 - 2 * i, 0, -3), dev.primordia.neoforge.tribe.TribePaint.STRAW_BED.get().defaultBlockState(), 3);
                dev.primordia.neoforge.nest.NestJobs.tick(sp.serverLevel(), nest);
            });
            case 540 -> dawn.accept(3);
            case 548 -> shot(mc, "nest-8-dawn-line");
            case 550 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.BACK);
            case 580 -> shot(mc, "nest-9-nest-tab-with-a-lead");
            case 582 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.WORK);
            case 610 -> shot(mc, "nest-10-work-tab-level-4");
            // Two far Nests to look at: one in a forest with everybody from here, one deep in a warm ocean with nobody.
            case 612 -> onServer.accept(sp -> {
                if (!(sp.serverLevel().getBlockEntity(SHOT_NEST) instanceof dev.primordia.neoforge.entity.NestBlockEntity nest)) return;
                var who = java.util.List.copyOf(nest.residents().values());
                dev.primordia.neoforge.nest.NestLedger.enter(server, net.minecraft.core.GlobalPos.of(sp.serverLevel().dimension(), new net.minecraft.core.BlockPos(900, 70, 300)),
                        new dev.primordia.neoforge.nest.NestLedger.Entry(sp.getUUID(), 90, 2, "", who, 5, "minecraft:forest"));
                dev.primordia.neoforge.nest.NestLedger.enter(server, net.minecraft.core.GlobalPos.of(sp.serverLevel().dimension(), new net.minecraft.core.BlockPos(-600, 40, 0)),
                        new dev.primordia.neoforge.nest.NestLedger.Entry(sp.getUUID(), 0, 1, "", java.util.List.of(), 2, "minecraft:warm_ocean"));
            });
            case 616 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.NESTS);
            case 640, 660 -> {
                if (mc.screen instanceof NestsScreen n) n.step(1);
            }
            case 655 -> shot(mc, "nest-11-another-nest");
            case 675 -> shot(mc, "nest-12-a-third-nest");
            // The same pages in the smallest window there is.
            case 680 -> {
                mc.options.guiScale().set(0);
                mc.getWindow().setWindowed(640, 480);
            }
            case 690 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.BACK);
            case 715 -> shot(mc, "nest-13-small-nest");
            case 717 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.WORK);
            case 740 -> shot(mc, "nest-14-small-work");
            case 742 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.STORES);
            case 765 -> shot(mc, "nest-15-small-stores");
            case 767 -> tab.accept(dev.primordia.neoforge.network.NestActionPayload.NESTS);
            case 790 -> shot(mc, "nest-16-small-nests");
            case 800 -> mc.stop();
            default -> { }
        }
    }

    private static int releasePart;
    /** The release scene's parts in the order they run: how creatures look, the Tide Pool, the Journal, the vehicles, ranged parts, the working rooms, the boss fights and the chief raid first, as the most wanted. */
    private static final int[] RELEASE_ORDER = System.getenv("SHOT_PARTS") != null // SHOT_PARTS=22,7,8: only those, then the game stops
            ? java.util.Arrays.stream(System.getenv("SHOT_PARTS").split(",")).mapToInt(Integer::parseInt).toArray()
            : new int[]{22, 23, 24, 14, 16, 12, 17, 11, 10, 7, 0, 1, 18, 19, 20, 21, 2, 3, 4, 5, 6, 13, 9, 15, 8};

    /** The end of a scene that is also a part of the release one. */
    private static void done(Minecraft mc) {
        if (RELEASE) releaseNext(mc);
        else mc.stop();
    }

    /** On to the next part of the release scene, with the keys, the camera and the screen as at the start. */
    private static void releaseNext(Minecraft mc) {
        dev.primordia.neoforge.client.moment.MomentPlayer.stop();
        mc.setScreen(null);
        mc.options.keyUp.setDown(false);
        mc.options.hideGui = false;
        mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        mc.options.guiScale().set(0);
        mc.resizeDisplay();
        releasePart++;
        tick = 0;
        if (releasePart == RELEASE_ORDER.length) mc.stop();
    }

    /** A real hail through the server, then a speaker in each mood with made-up numbers, and the topics. */
    private static void releaseTalks(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        mc.getToasts().clear(); // they lie over the speech
        String[][] moods = {{"envoy", "pleased", "62"}, {"warden", "cold", "-12"}, {"warlike", "hostile", "-70"}, {"minstrel", "afraid", "-20"}};
        // Long enough for the speech to be written out.
        int at = tick - 200, n = Math.floorDiv(at, 60);
        if (at >= 0 && n < moods.length) {
            if (at % 60 == 0) mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen(moods[n][0], moods[n][1], Integer.parseInt(moods[n][2])), null));
            if (at % 60 == 55) shot(mc, "release-talk-" + moods[n][1]);
            return;
        }
        int topic = Math.floorDiv(at - 240, 20);
        if (topic >= 0 && topic < 5) {
            if (at == 240) mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("scholar", "warm", 40), null));
            if (at % 20 == 0 && mc.screen instanceof HailScreen s) s.devTab(topic);
            if (at % 20 == 15) shot(mc, "release-topic-" + (topic + 1));
            return;
        }
        switch (tick) {
            case 10 -> c.sendCommand("primordia space ready");
            case 80 -> server.execute(() -> {
                var id = dev.primordia.neoforge.voyage.SpaceTests.empires(server).keySet().stream().filter(e -> !e.endsWith("gloam")).findFirst().orElseThrow(); // the Gloam has no home to hail
                mc.execute(() -> c.sendCommand("primordia space empire hail \"" + id + "\""));
            });
            case 110 -> shot(mc, "release-hail");
            case 180 -> {
                shot(mc, "release-hail-said");
                if (!(mc.screen instanceof HailScreen)) com.mojang.logging.LogUtils.getLogger().warn("Shots: no hail is open but {}", mc.screen);
            }
            case 540 -> releaseNext(mc);
            default -> { }
        }
    }

    /** Up from the helm into the ship, by the key. */
    private static void releaseAboard(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        switch (tick) {
            case 5 -> net.minecraft.client.KeyMapping.click(ShipPowerClient.INSIDE.getKey());
            case 80 -> {
                shot(mc, "release-up-from-the-helm");
                com.mojang.logging.LogUtils.getLogger().info("Shots: after the inside key the player is at {} in {}, riding {}", mc.player.position(), mc.level.dimension().location(), mc.player.getVehicle());
            }
            case 85 -> { // and out again: the parts after this one want the open world
                c.sendCommand("execute in minecraft:overworld run tp @s 0.5 -60 0.5");
                releaseNext(mc);
            }
            default -> { }
        }
    }

    static void release(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        var uuid = mc.player.getUUID();
        // Two meadows in the sky, far enough apart for a Nest each.
        String[] meadow = {"fill -20 150 -20 20 150 20 minecraft:grass_block", "fill 180 150 -20 220 150 20 minecraft:grass_block"};
        // The Test menu at two tests and its seven tools: the top of each, then its end if it scrolls.
        if (tick == 1) mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        if (tick >= 100 && tick < 253) {
            if (mc.screen instanceof TestMenuScreen s) switch ((tick - 100) % 17) {
                case 0 -> s.choose(java.util.List.of("fighting", "siege", "Jump to a stage", "Bosses and raids", "Go somewhere", "Change your town", "Give me things", "Time and weather", "Numbers on screen").get((tick - 100) / 17));
                case 8 -> shot(mc, "test-menu-" + ((tick - 100) / 17 + 1));
                case 9 -> {
                    for (int i = 0; i < 40; i++) s.mouseScrolled(mc.getWindow().getGuiScaledWidth() - 80, 100, 0, -1);
                }
                case 14 -> shot(mc, "test-menu-" + ((tick - 100) / 17 + 1) + "-end");
                default -> { }
            }
            else tick--; // the server may still be making the ground, so wait for its answer
            return;
        }
        switch (tick) {
            case 20 -> {
                c.sendCommand("time set noon");
                c.sendCommand("forceload add -24 -24 24 24");
                c.sendCommand("forceload add 176 -24 224 24");
                c.sendCommand("tp @s 0.5 152 5.5 180 15");
            }
            case 50 -> {
                c.sendCommand(meadow[0]);
                c.sendCommand(meadow[1]);
                c.sendCommand("tp @s 0.5 151 5.5 180 15");
            }
            case 80 -> TestMenuScreen.key();
            case 262 -> mc.setScreen(null);
            case 265 -> c.sendCommand("primordia test nest 3");
            case 300 -> shot(mc, "release-nest-ready");
            case 305 -> {
                mc.setScreen(null);
                c.sendCommand("tp @s 200.5 151 3.5 200 15");
            }
            case 340 -> c.sendCommand("primordia test nest 3");
            // The level the menu gave started a migration, and nobody travels during one.
            case 365 -> server.execute(() -> {
                var p = server.getPlayerList().getPlayer(uuid);
                dev.primordia.neoforge.nest.NestFeatures.set(p, dev.primordia.neoforge.nest.NestFeatures.get(p).endMigration());
            });
            case 370 -> server.execute(() -> dev.primordia.neoforge.entity.NestBlock.action(server.getPlayerList().getPlayer(uuid),
                    new net.minecraft.core.BlockPos(203, 151, 3), dev.primordia.neoforge.network.NestActionPayload.NESTS));
            case 400 -> {
                shot(mc, "release-nests-tab");
                if (mc.screen instanceof NestsScreen s) s.step(1); // on from the Nest you are at to the other
                if (mc.screen instanceof NestsScreen s) s.children().stream()
                        .filter(w -> w instanceof net.minecraft.client.gui.components.AbstractButton b && b.visible && b.active && b.getMessage().getString().equals("Travel"))
                        .findFirst().ifPresentOrElse(w -> ((net.minecraft.client.gui.components.AbstractButton) w).onPress(),
                                () -> com.mojang.logging.LogUtils.getLogger().warn("Shots: no Travel button that can be pressed"));
                else com.mojang.logging.LogUtils.getLogger().warn("Shots: the Nests tab isn't open but {}", mc.screen);
            }
            case 430 -> shot(mc, "release-travel-curled-up");
            case 510 -> {
                shot(mc, "release-travel-arrived");
                com.mojang.logging.LogUtils.getLogger().info("Shots: after travelling from 200 the player is at {}", mc.player.position());
            }
            // Quills and an acid sac on a starter body.
            case 515 -> server.execute(() -> {
                var level = server.overworld();
                String[] parts = {"quill_back", "acid_sac"};
                for (int i = 0; i < parts.length; i++) {
                    var g = dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(java.util.UUID.randomUUID());
                    var worn = new java.util.ArrayList<>(g.parts());
                    worn.add(new dev.primordia.core.genome.PartPlacement("primordia:" + parts[i], 0.55, 0, dev.primordia.core.anim.Vec3.ZERO, 1, false));
                    var k = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                    k.setGenome(new dev.primordia.core.genome.Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), worn, g.paint(), 1, 0));
                    k.setNoAi(true);
                    k.moveTo(-13 + i * 3, 151, -14, 60, 0);
                    k.setYBodyRot(60);
                    k.setYHeadRot(60);
                    level.addFreshEntity(k);
                }
                server.getPlayerList().getPlayer(uuid).teleportTo(level, -11.5, 151, -10, java.util.Set.of(), 180, 20);
            });
            case 520 -> mc.setScreen(null);
            case 555 -> shot(mc, "release-ranged-parts");
            // A few species of other stars, sculpted bodies and all.
            case 560 -> server.execute(() -> {
                var level = server.overworld();
                var seen = new java.util.HashSet<String>();
                level.getEntitiesOfClass(dev.primordia.neoforge.entity.CreatureEntity.class, new net.minecraft.world.phys.AABB(-20, 150, -20, 0, 160, 0)).forEach(net.minecraft.world.entity.Entity::discard);
                search:
                for (var star : dev.primordia.neoforge.voyage.Galaxies.galaxy(server).stars())
                    for (var planet : dev.primordia.core.galaxy.StarPlanets.roll(star))
                        for (var who : dev.primordia.core.wild.PlanetNatives.of(planet)) {
                            if (seen.size() >= 8) break search; // rolling every star's planets takes many seconds
                            if (!seen.add(who.plan())) continue;
                            int i = seen.size() - 1;
                            var k = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                            k.setGenome(dev.primordia.neoforge.progress.WildSpawns.designForNative(planet, who));
                            k.setNoAi(true);
                            k.moveTo(-17 + i % 4 * 3.7, 151, -13 - i / 4 * 5, 40, 0);
                            k.setYBodyRot(40);
                            k.setYHeadRot(40);
                            level.addFreshEntity(k);
                        }
                server.getPlayerList().getPlayer(uuid).teleportTo(level, -11.5, 151, -5, java.util.Set.of(), 180, 14);
            });
            case 600 -> shot(mc, "release-planet-creatures");
            // Each hazard's row and edge, most of the way gone, with made-up numbers.
            case 605 -> c.sendCommand("gamemode survival");
            case 610, 630, 650, 670, 690 -> HazardHud.devShow(dev.primordia.core.voyage.Hazard.values()[(tick - 610) / 20], 0.68, 0.7);
            case 628, 648, 668, 688, 708 -> shot(mc, "release-hazard-" + dev.primordia.core.voyage.Hazard.values()[(tick - 628) / 20].id);
            case 710 -> {
                HazardHud.exposure(new dev.primordia.neoforge.voyage.VoyagePayloads.Exposure(0, ""));
                c.sendCommand("gamemode creative");
            }
            case 715 -> releaseNext(mc);
            default -> { }
        }
    }

    static java.util.UUID hutTribe;

    static dev.primordia.core.genome.Genome painted(dev.primordia.core.genome.Genome g, int base, int accent) {
        return new dev.primordia.core.genome.Genome(g.format(), g.id(), g.name(), g.author(), g.segments(), g.spineLength(), g.parts(),
                new dev.primordia.core.genome.Paint(base, accent, g.paint().detail(), g.paint().pattern()), g.generation(), g.dnaSpent());
    }

    static void huts(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        java.util.function.Consumer<java.util.function.Consumer<net.minecraft.server.level.ServerPlayer>> onServer = job -> {
            if (server != null) server.execute(() -> {
                var sp = server.getPlayerList().getPlayer(uuid);
                if (sp != null) job.accept(sp);
            });
        };
        switch (tick) {
            case 40 -> {
                mc.options.hideGui = true;
                c.sendCommand("time set 6000");
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("tp @s 0 -56 16 180 18");
            }
            case 60 -> onServer.accept(sp -> {
                var level = sp.serverLevel();
                var totem = new net.minecraft.core.BlockPos(0, -60, 0);
                var block = dev.primordia.neoforge.Primordia.TOTEM.get();
                level.setBlock(totem, block.defaultBlockState().setValue(dev.primordia.neoforge.tribe.TotemBlock.HALF,
                        net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER), 3);
                level.setBlock(totem.above(), block.defaultBlockState().setValue(dev.primordia.neoforge.tribe.TotemBlock.HALF,
                        net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 3);
                var body = painted(dev.primordia.neoforge.entity.Presets.ALL.get("starter").apply(sp.getUUID()), 0xD9682B, 0x2BB3A6);
                hutTribe = java.util.UUID.randomUUID();
                var t = new dev.primordia.core.tribe.Tribe(hutTribe, sp.getUUID(), "Shots Tribe",
                        new dev.primordia.core.tribe.Tribe.Totem(level.dimension().location().toString(), 0, -60, 0),
                        new dev.primordia.core.tribe.ChiefCopy(body, dev.primordia.core.progress.Diet.OMNIVORE, java.util.Set.of(),
                                dev.primordia.core.progress.StageGoals.Style.KINDRED),
                        500, java.util.List.of(), 0, 0, 0, dev.primordia.core.tribe.TribeRules.FREE_KIN, Long.MAX_VALUE, 0, 0, 0);
                dev.primordia.neoforge.tribe.TribeSavedData.get(server).put(t);
                var land = new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, hutTribe);
                for (var ch : dev.primordia.core.tribe.TribeRules.claimChunks(t.totem().dim(), 0, 0, 1))
                    dev.primordia.neoforge.claim.Claims.claim(server, ch, land, 0, sp.getUUID());
                if (level.getBlockEntity(totem) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity be) be.setTribe(hutTribe);
                // Finished huts in three styles, and a fourth being built.
                put(level, "primordia:den_camp", -8, -1, 1);
                put(level, "primordia:den_lodge", 8, -1, 3 | dev.primordia.core.work.Blueprint.MIRROR);
                put(level, "primordia:watch_post_camp", 8, -10, 0);
                var stake = new dev.primordia.neoforge.tribe.TribeHuts.Stake("larder", hutTribe, 0, 1);
                dev.primordia.neoforge.tribe.TribeHuts.stake(sp, stake, new net.minecraft.core.BlockPos(-8, -60, -10)).ifPresent(o -> {
                    var bp = dev.primordia.neoforge.work.Blueprints.get(o.blueprint()).orElseThrow();
                    var steps = dev.primordia.neoforge.work.Building.steps(bp, o.turns());
                    for (int i = 0; i < steps.size() * 2 / 5; i++)
                        dev.primordia.neoforge.work.Building.step(level, o, i, steps.get(i), dev.primordia.core.work.MaterialStore.FREE, sp);
                    o.waitFor("minecraft:oak_planks");
                });
                var builder = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
                if (builder != null) {
                    builder.setGenome(body);
                    builder.moveTo(-4.5, -60, -6.5, 210, 0);
                    builder.setNoAi(true);
                    level.addFreshEntity(builder);
                    builder.setWaitingFor("minecraft:oak_planks");
                }
            });
            case 200 -> shot(mc, "huts-1-village-in-species-colours");
            case 210 -> onServer.accept(sp -> dev.primordia.neoforge.tribe.TribeSavedData.get(server).get(hutTribe).ifPresent(t ->
                    dev.primordia.neoforge.tribe.TribeSavedData.get(server).put(t.withCopy(t.copy().withBody(
                            painted(t.copy().body(), 0x6A3FB5, 0xF2D13A), t.copy().diet(), t.copy().abilityTags())))));
            case 300 -> shot(mc, "huts-2-repainted-at-the-nest");
            case 310 -> onServer.accept(sp -> {
                var item = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.tribe.TribeHuts.HUT_STAKE.get());
                item.set(dev.primordia.neoforge.tribe.TribeHuts.STAKE.get(), new dev.primordia.neoforge.tribe.TribeHuts.Stake("den", hutTribe, 0, 2));
                sp.getInventory().setItem(sp.getInventory().selected, item);
                sp.teleportTo(sp.serverLevel(), 0.5, -46, 18, java.util.Set.of(), 180, 40);
            });
            case 400 -> shot(mc, "huts-3-stake-with-suggested-spots");
            // The Totem's pages: pointing at the ground and at kin.
            case 410 -> onServer.accept(sp -> {
                dev.primordia.neoforge.tribe.TribeHuts.progress(server, hutTribe).ifPresent(h -> dev.primordia.neoforge.tribe.TribeHuts.cancel(sp, hutTribe, h.order()));
                sp.getInventory().clearContent();
                dev.primordia.neoforge.stage.SkipToTribe.prepare(sp);
                dev.primordia.neoforge.data.Evolution.set(sp, dev.primordia.neoforge.data.Evolution.get(sp).addDna(2000));
                sp.teleportTo(sp.serverLevel(), 0.5, -60, 5.5, java.util.Set.of(), 180, 10);
                for (int i = 0; i < 6; i++) {
                    dev.primordia.neoforge.tribe.Tribes.storeFood(server, hutTribe, 300);
                    dev.primordia.neoforge.tribe.Tribes.hatchPaid(sp, hutTribe);
                }
                for (var e : sp.serverLevel().getAllEntities()) if (e instanceof dev.primordia.neoforge.entity.CreatureEntity k) k.setAge(0);
            });
            case 500 -> {
                mc.getWindow().setWindowed(1280, 720);
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
            }
            case 520 -> onServer.accept(sp -> {
                if (sp.serverLevel().getBlockEntity(new net.minecraft.core.BlockPos(0, -60, 0)) instanceof dev.primordia.neoforge.tribe.TotemBlockEntity be)
                    dev.primordia.neoforge.tribe.Tribes.openScreen(sp, be);
            });
            case 540 -> {
                mc.options.hideGui = false;
                PlaceScreen.pointer = new double[]{0.5, 0.75};
                if (mc.screen instanceof CampScreen camp) camp.show(dev.primordia.core.tribe.CampShots.Page.HUTS);
            }
            case 990 -> shot(mc, "huts-9-one-kin");
            case 1000 -> {
                PlaceScreen.pointer = null;
                mc.stop();
            }
            default -> { if (tick > 580 && mc.screen instanceof PlaceScreen) pointing(mc); }
        }
    }

    /** The mouse over the Huts page, then over kin at work and by the fire. A frame every other tick, with where the mouse is in the log. */
    private static void pointing(Minecraft mc) {
        var kin = new java.util.ArrayList<dev.primordia.neoforge.entity.CreatureEntity>();
        for (var e : mc.level.entitiesForRendering()) if (e instanceof dev.primordia.neoforge.entity.CreatureEntity k) kin.add(k);
        kin.sort(java.util.Comparator.comparingInt(net.minecraft.world.entity.Entity::getId));
        var free = new net.minecraft.world.phys.Vec3(3.5, -60, 7.5);
        var camp = mc.screen instanceof CampScreen c ? c : null;
        double[] to = tick < 640 ? CampView.on(free) : tick < 690 ? CampView.on(new net.minecraft.world.phys.Vec3(-7.5, -59, -0.5)) : tick < 770 ? CampView.on(free)
                : tick < 860 && !kin.isEmpty() ? CampView.on(CampView.where(kin.get(kin.size() - 1), 1).add(0, 0.5, 0)) : tick < 930 && camp != null && camp.standing.size() > 2 ? CampView.on(camp.standing.get(2).feet().add(0, 0.5, 0)) : null;
        if (to != null && PlaceScreen.pointer != null) for (int i = 0; i < 2; i++) PlaceScreen.pointer[i] += (to[i] - PlaceScreen.pointer[i]) * 0.2;
        double[] at = PlaceScreen.pointer;
        switch (tick) {
            case 635 -> shot(mc, "huts-4-place-that-fits");
            case 685 -> shot(mc, "huts-5-a-den-in-the-way");
            case 735 -> mc.screen.mouseScrolled(at[0] * mc.screen.width, at[1] * mc.screen.height, 0, 1);
            case 750 -> {
                mc.screen.mouseClicked(at[0] * mc.screen.width, at[1] * mc.screen.height, 0);
                mc.screen.mouseReleased(at[0] * mc.screen.width, at[1] * mc.screen.height, 0);
            }
            case 768 -> shot(mc, "huts-6-being-built");
            case 770 -> { if (camp != null) camp.show(dev.primordia.core.tribe.CampShots.Page.WORK); }
            case 840 -> shot(mc, "huts-7-a-kin-at-work-pointed-at");
            case 860 -> { if (camp != null) camp.show(dev.primordia.core.tribe.CampShots.Page.KIN); }
            case 925 -> shot(mc, "huts-8-a-kin-by-the-fire-pointed-at");
            case 930 -> { if (camp != null) camp.meetFirst(); }
            default -> { }
        }
        if (tick % 2 == 0 && tick < 930) {
            com.mojang.logging.LogUtils.getLogger().info("Pointing: frame {} at {} {}", tick, at[0], at[1]);
            shot(mc, "pointing-" + tick);
        }
    }

    static void put(net.minecraft.server.level.ServerLevel level, String blueprint, int x, int z, int turns) {
        dev.primordia.neoforge.work.Blueprints.get(blueprint).ifPresent(bp ->
                dev.primordia.neoforge.work.Building.placeAll(level, bp, new net.minecraft.core.BlockPos(x, -60, z), turns));
    }

    static void title(Minecraft mc) {
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (!(mc.screen instanceof TitleScreen)) return;
        switch (++tick) {
            case 80 -> shot(mc, "title-auto-scale");
            case 90 -> {
                mc.options.guiScale().set(1);
                mc.resizeDisplay();
            }
            case 110 -> shot(mc, "title-gui-scale-1");
            case 130 -> mc.stop();
            default -> {}
        }
    }

    static void paint(Minecraft mc) {
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (tick < 0 && !(mc.screen instanceof TitleScreen)) return;
        var dart = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).withName("Wayfarer");
        var built = dart;
        for (String[] m : new String[][]{{"ember_engine", "2", "2", "1"}, {"cabin", "2", "2", "2"}, {"tank", "2", "2", "3"}, {"landing_gear", "1", "0", "1"}, {"landing_gear", "3", "0", "1"}})
            built = built.place(new dev.primordia.core.voyage.ship.ShipLayout.Placed(m[0], Integer.parseInt(m[1]), Integer.parseInt(m[2]), Integer.parseInt(m[3])));
        var three = built.withPaint(0x2E3440, 0xD8A23A, 0x40C8FF);
        var engines = three.of(dev.primordia.core.voyage.ship.ModuleKind.ENGINE);
        var coats = new java.util.ArrayList<dev.primordia.core.voyage.ship.ShipLayout.Coat>();
        for (var p : engines) coats.add(new dev.primordia.core.voyage.ship.ShipLayout.Coat(p.x(), p.y(), p.z(), 0xB03A2E, 0x1A1A1A, 0xFF8A2A));
        var sections = three.withCoats(coats);
        var yard = devYard();
        var learn = new net.minecraft.nbt.CompoundTag();
        var pals = new net.minecraft.nbt.ListTag();
        for (String s : new String[]{"2e3440,d8a23a,40c8ff", "b03a2e,1a1a1a,ff8a2a", "e8e4da,35b8a6,-", "", "5a6c84,-,-", "", "", ""}) pals.add(net.minecraft.nbt.StringTag.valueOf(s));
        learn.put("Palettes", pals);
        learn.putBoolean("Off", true);
        yard.put("Learn", learn);
        switch (++tick) {
            case 20 -> {
                mc.getWindow().setWindowed(1280, 720);
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
            }
            case 40 -> mc.setScreen(new ShipBuilderScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(
                    net.minecraft.core.BlockPos.ZERO, dart.encode(), java.util.List.of("outpost", "ring2"), 3,
                    new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(1, 4, 0), yard)));
            case 45 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPaint(three, 2, java.util.List.of(), 0); }
            case 75 -> shot(mc, "paint-1-whole-ship-glow");
            case 77 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPaint(sections, 0, engines, 0); }
            case 105 -> shot(mc, "paint-2-section");
            case 107 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPaint(sections, 0, java.util.List.of(), 1500); }
            case 135 -> shot(mc, "paint-3-test-gear-up");
            case 137 -> {
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                if (mc.screen instanceof ShipBuilderScreen s) s.devPaint(sections, 1, java.util.List.of(), 0);
            }
            case 165 -> shot(mc, "paint-4-scale-2");
            case 170 -> mc.stop();
            default -> {}
        }
    }

    static void ship(Minecraft mc) {
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (tick < 0 && !(mc.screen instanceof TitleScreen)) return;
        // A Dart grown into a ship of its own: a second storey, longer wings and a tool on each mount.
        var dart = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).withName("Wayfarer");
        var built = dart.with(dev.primordia.core.voyage.ShipPart.PULSE_CANNON).with(dev.primordia.core.voyage.ShipPart.LIFT_BEAM).with(dev.primordia.core.voyage.ShipPart.SURVEY_SCANNER);
        for (String[] m : new String[][]{{"ember_engine", "2", "2", "1"}, {"cabin", "2", "2", "2"}, {"tank", "2", "2", "3"}, {"landing_gear", "1", "0", "1"}, {"landing_gear", "3", "0", "1"}})
            built = built.place(new dev.primordia.core.voyage.ship.ShipLayout.Placed(m[0], Integer.parseInt(m[1]), Integer.parseInt(m[2]), Integer.parseInt(m[3])));
        // One that won't fly: its reactor is off, and a wing hangs by nothing.
        var broken = built.remove(built.at(2, 1, 2).orElseThrow()).place(new dev.primordia.core.voyage.ship.ShipLayout.Placed("plate", 4, 2, 5));
        var ark = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.ARK).withName("Long walk");
        switch (++tick) {
            case 20 -> {
                mc.getWindow().setWindowed(1280, 720);
                mc.options.guiScale().set(3); // 427 by 240, the smallest a screen has to fit
                mc.resizeDisplay();
            }
            case 40 -> mc.setScreen(new ShipBuilderScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(
                    net.minecraft.core.BlockPos.ZERO, dart.encode(), java.util.List.of("outpost", "ring2"), 3,
                    new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(1, 4, 0), devYard())));
            case 45 -> { if (mc.screen instanceof ShipBuilderScreen s) { s.devShow(built, "ENGINES", null, 0, 0, 0); } }
            case 75 -> shot(mc, "shipyard-1-build");
            case 80 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devShow(built, "ENGINES", "ember_engine", 4, 1, 1); }
            case 110 -> shot(mc, "shipyard-2-mirror");
            case 115 -> { if (mc.screen instanceof ShipBuilderScreen s) { s.devShow(broken, "REACTORS", null, 0, 0, 0); s.devProblem(0); } }
            case 140 -> shot(mc, "shipyard-3-flight-check");
            case 142 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devShow(built.place(new dev.primordia.core.voyage.ship.ShipLayout.Placed("plate", 4, 2, 5)), "HULL", null, 0, 0, 0); }
            case 144 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPick(0); }
            case 170 -> shot(mc, "shipyard-4-fix-it");
            case 172 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devShow(ark, "SHIPS", null, 0, 0, 0); }
            case 195 -> shot(mc, "shipyard-5-ark");
            case 197 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPaint(ark.withPaint(0x2E3440, 0xD8A23A), 1, java.util.List.of(), 0); }
            case 210 -> shot(mc, "shipyard-6-paint");
            case 212 -> {
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                if (mc.screen instanceof ShipBuilderScreen s) {
                    s.devShow(built, "TOOLS", null, 0, 0, 0);
                }
            }
            case 224 -> shot(mc, "shipyard-7-scale-2");
            case 516 -> {
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
                mc.setScreen(new ShipBuilderScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(
                        net.minecraft.core.BlockPos.ZERO, dart.encode(), java.util.List.of("outpost", "ring2", "corsair", "rank3", "rank4", "rank7"), 3,
                        new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(1, 4, 0), devYard())));
                if (mc.screen instanceof ShipBuilderScreen s) {
                    s.devShow(GUNSHIP, "REACTORS", null, 0, 0, 0);
                    s.devLook("TOP", -1, java.util.List.of(), 0);
                }
            }
            case 540 -> shot(mc, "shipyard-17-top");
            case 541 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devLook("SIDE", -1, java.util.List.of(), 0); }
            case 565 -> shot(mc, "shipyard-18-side");
            case 566 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devLook("FRONT", -1, java.util.List.of(), 0); }
            case 590 -> shot(mc, "shipyard-19-front");
            case 591 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devLook("FREE", 1, java.util.List.of(), 0); }
            case 615 -> shot(mc, "shipyard-20-deck");
            case 616 -> {
                if (mc.screen instanceof ShipBuilderScreen s) {
                    s.devShow(built, "ROOMS", null, 0, 0, 0);
                    s.devLook("FREE", -1, built.modules().stream().filter(p -> p.y() == 2).toList(), 1);
                }
            }
            case 640 -> shot(mc, "shipyard-21-group");
            case 641 -> {
                mc.getWindow().setWindowed(760, 720); // half of a split screen
                mc.resizeDisplay();
                if (mc.screen instanceof ShipBuilderScreen s) s.devShow(broken, "REACTORS", null, 0, 0, 0);
            }
            case 665 -> shot(mc, "shipyard-22-narrow");
            case 666 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devOpen("", "eng"); }
            case 680 -> shot(mc, "shipyard-23-narrow-list");
            case 681 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devProblem(1); }
            case 695 -> shot(mc, "shipyard-24-narrow-check");
            case 696 -> {
                mc.getWindow().setWindowed(1280, 720);
                mc.resizeDisplay();
                if (mc.screen instanceof ShipBuilderScreen s) {
                    s.devShow(built, "ENGINES", null, 0, 0, 0);
                    s.devLook("SIDE", -1, java.util.List.of(), 0);
                }
            }
            case 720 -> point(mc, 0.62, 0.86); // a tip over the belt and the numbers
            case 730 -> shot(mc, "shipyard-25-tip");
            case 731 -> point(mc, 0.88, 0.4); // a part on the list
            case 750 -> shot(mc, "shipyard-26-list");
            case 751 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPlace(""); }
            case 775 -> shot(mc, "shipyard-27-home");
            case 776 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPlace("PARTS"); }
            case 800 -> shot(mc, "shipyard-28-parts");
            case 801 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPlace("SHIP"); }
            case 825 -> shot(mc, "shipyard-29-ship");
            case 826 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devPlace("BUILD"); }
            case 850 -> shot(mc, "shipyard-30-build");
            case 851 -> { if (mc.screen instanceof ShipBuilderScreen s) { s.devPlace(""); s.devOpen("KEYS", ""); } }
            case 865 -> shot(mc, "shipyard-31-keys");
            case 866 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devOpen("VIEW", ""); }
            case 880 -> shot(mc, "shipyard-32-view");
            case 885 -> mc.stop();
            case 225 -> mc.setScreen(new BeltShot());
            case 250 -> shot(mc, "ship-belt-hud");
            case 255 -> mc.setScreen(new SpecimenScreen(devSpecimens()));
            case 280 -> shot(mc, "ship-specimens");
            case 285 -> {
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
                mc.setScreen(new ShipBuilderScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(
                        net.minecraft.core.BlockPos.ZERO, dart.encode(), java.util.List.of("outpost", "ring2", "corsair", "rank3", "rank4", "rank7"), 3,
                        new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(1, 4, 0), devYard())));
                if (mc.screen instanceof ShipBuilderScreen s) s.devShow(HAVEN, "REACTORS", null, 0, 0, 0);
            }
            case 310 -> shot(mc, "shipyard-8-class-c");
            case 312 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devShow(GUNSHIP, "ENGINES", "ember_engine", 2, 1, -1); }
            case 335 -> shot(mc, "shipyard-9-class-b");
            case 337 -> mc.setScreen(new FlightShot());
            case 360 -> shot(mc, "ship-power-hud");
            case 365 -> {
                mc.setScreen(new DockScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(
                        net.minecraft.core.BlockPos.ZERO, dart.encode(), java.util.List.of("outpost", "ring2", "corsair", "rank3", "rank4", "rank7"), 3,
                        new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(0, 0, 0), devYard())));
            }
            case 385 -> shot(mc, "shipyard-10-hangar");
            case 387 -> mc.setScreen(new ShipCrewScreen(null, m -> {}, new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(
                    net.minecraft.core.BlockPos.ZERO, dart.encode(), java.util.List.of(), 3, new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(0, 0, 0), devYard())));
            case 400 -> shot(mc, "shipyard-11-crew");
            case 402 -> mc.setScreen(new DockScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.Dock(net.minecraft.core.BlockPos.ZERO, java.util.UUID.randomUUID(),
                    GUNSHIP.encode(), 14, 31, java.util.Map.of("minecraft:iron_ingot", 12, "minecraft:copper_ingot", 4), true)));
            case 415 -> shot(mc, "shipyard-12-dry-dock");
            case 417 -> mc.setScreen(new BuildShot());
            case 440 -> shot(mc, "shipyard-13-half-built");
            case 442 -> mc.setScreen(new LineShot());
            case 470 -> shot(mc, "shipyard-14-lines");
            case 472 -> mc.setScreen(new HulkScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.Hulk(0, dev.primordia.core.voyage.ship.Yards.gloam(new java.util.Random(3)).encode(), true, "gloam_reactor", 272, "", 0)));
            case 485 -> shot(mc, "shipyard-15-hulk");
            case 487 -> {
                dev.primordia.neoforge.voyage.Galaxies.devContent();
                mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("trader"), null));
                if (mc.screen instanceof HailScreen s) s.devTab(3);
            }
            case 510 -> shot(mc, "shipyard-16-empire-yard");

            default -> {}
        }
    }

    /** One ship of each maker's line side by side, on a plain sky. No world is open here. */
    private static final class LineShot extends net.minecraft.client.gui.screens.Screen {
        LineShot() {
            super(net.minecraft.network.chat.Component.empty());
        }

        @Override
        public void render(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.fillGradient(0, 0, width, height, 0xFF24344E, 0xFF6E8CAE);
            int[] colours = {0xE0A030, 0xC2402E, 0x7FE8FF, 0x58B070};
            var makers = dev.primordia.core.voyage.ship.Makers.BUNDLED;
            for (int i = 0; i < makers.size(); i++) {
                String m = makers.get(i);
                var l = i == 4 ? dev.primordia.core.voyage.ship.Yards.gloam(new java.util.Random(3)) : dev.primordia.core.voyage.ship.Yards.offers(5, "x", m, colours[i]).get(2);
                int x = (int) (width * (i < 3 ? 0.18 + 0.32 * i : 0.33 + 0.36 * (i - 3))), y = (int) (height * (i < 3 ? 0.38 : 0.86));
                var pose = g.pose();
                pose.pushPose();
                pose.translate(x, y, 300);
                pose.scale(7, -7, 7);
                pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(22));
                pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(35));
                com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
                ShipClient.ShipRenderer.draw(l, pose, g.bufferSource(), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 0xFFFFFF);
                g.flush();
                com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
                pose.popPose();
                g.drawCenteredString(font, dev.primordia.core.voyage.ship.Makers.get(m).orElseThrow().name() + ": " + l.name(), x, y + 14, 0xFFFFFFFF);
            }
        }
    }

    /** A Gunship half built under the dry dock's arm, and a Ship Plan of it, on a plain sky. No world is open here. */
    private static final class BuildShot extends net.minecraft.client.gui.screens.Screen {
        BuildShot() {
            super(net.minecraft.network.chat.Component.empty());
        }

        @Override
        public void render(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.fillGradient(0, 0, width, height, 0xFF86B4DE, 0xFFD6E6F2);
            var job = new dev.primordia.core.voyage.ship.ShipJob(dev.primordia.core.voyage.ship.ShipJob.Kind.NEW, dev.primordia.core.voyage.ship.ShipLayout.empty("Gunship"), GUNSHIP, 14,
                    java.util.Map.of(), java.util.UUID.randomUUID());
            var pose = g.pose();
            pose.pushPose();
            pose.translate(width * 0.36f, height * 0.78f, 200);
            pose.scale(15, -15, 15);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(18));
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(35));
            com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
            DryDockArm.draw(this, job, job.shown(), GUNSHIP, 1, pose, g.bufferSource(), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,
                    net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 0x368CA0);
            g.flush();
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
            pose.popPose();
            var plan = new net.minecraft.world.item.ItemStack(dev.primordia.neoforge.voyage.ShipPlans.PLAN.get());
            plan.set(dev.primordia.neoforge.voyage.ShipPlans.ON_PAPER.get(), new dev.primordia.neoforge.voyage.ShipPlans.Plan(GUNSHIP.encode(), "Sky"));
            int x = (int) (width * 0.7), y = height / 3;
            g.renderItem(plan, x, y);
            var lines = new java.util.ArrayList<net.minecraft.network.chat.Component>();
            lines.add(plan.getHoverName());
            plan.getItem().appendHoverText(plan, net.minecraft.world.item.Item.TooltipContext.EMPTY, lines, net.minecraft.world.item.TooltipFlag.NORMAL);
            g.renderComponentTooltip(font, lines, x - 10, y + 34);
        }
    }

    /** Your own ship on the pad, two more in the hangar. */
    static net.minecraft.nbt.CompoundTag devYard() {
        var yard = new net.minecraft.nbt.CompoundTag();
        yard.putUUID("Owner", java.util.UUID.randomUUID());
        yard.putBoolean("Mine", true);
        yard.putInt("Slots", 4);
        var hangar = new net.minecraft.nbt.ListTag();
        for (var l : java.util.List.of(GUNSHIP, dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.HAULER).withName("Old mule"))) {
            var row = new net.minecraft.nbt.CompoundTag();
            row.putString("Design", l.encode());
            row.putInt("Stacks", l == GUNSHIP ? 0 : 12);
            hangar.add(row);
        }
        yard.put("Hangar", hangar);
        var crew = new net.minecraft.nbt.CompoundTag();
        crew.putString("Fly", "named");
        crew.putString("Rebuild", "me");
        var named = new net.minecraft.nbt.ListTag();
        for (String name : java.util.List.of("Ariel", "Rowan")) {
            var n = new net.minecraft.nbt.CompoundTag();
            n.putUUID("Id", java.util.UUID.randomUUID());
            n.putString("Name", name);
            named.add(n);
        }
        crew.put("Named", named);
        yard.put("Crew", crew);
        return yard;
    }

    private static final dev.primordia.core.voyage.ship.ShipLayout GUNSHIP = dev.primordia.core.voyage.ship.ShipLayout.decode("m1|Gunship|-,-|ward_shield,pulse_cannon,seeker,lift_beam|heavy_gear=201,205;"
            + "tool_mount=203;far_drive=210;gale_engine=111,311,221;twin_reactor=211;truss=112,312,113,213;tank=212;wing=0134,413;hold=313;cabin=114,214,215;bay_door=314;hardpoint=115,315;cockpit=216;"
            + "ward_shield=223;engine_station=224;fin=231;docking_collar=0144").orElseThrow();
    private static final dev.primordia.core.voyage.ship.ShipLayout HAVEN = dev.primordia.core.voyage.ship.ShipLayout.decode("m1|Haven|-,-|ward_shield,pulse_cannon,seeker,lift_beam|heavy_gear=101,301,206;tool_mount=204;"
            + "nova_engine=110,310,120,320;far_drive=210;truss=111,311,012,412,121,321,222;great_reactor=211;wing=9124,512;great_hold=112,312;cabin=212,213,214,215,216;pen=114;bay_door=314;hardpoint=116,316;"
            + "bridge=217;long_tank=221;plating=223;engine_station=224;fin=232;ward_shield=234;docking_collar=0144").orElseThrow();

    /** What the pilot of a Gunship sees of it, on a plain sky: the ship from behind with its gear and ramp up, its belt and its power. No world is open here. */
    private static final class FlightShot extends net.minecraft.client.gui.screens.Screen {
        FlightShot() {
            super(net.minecraft.network.chat.Component.empty());
        }

        @Override
        public void render(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.fillGradient(0, 0, width, height, 0xFF05070E, 0xFF101A30);
            for (int i = 0; i < 2; i++) {
                var l = i == 0 ? GUNSHIP : HAVEN;
                var pose = g.pose();
                pose.pushPose();
                pose.translate(width * (i == 0 ? 0.24f : 0.62f), height * 0.62f, 200);
                pose.scale(8, -8, 8);
                pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(18));
                pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(150));
                com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
                ShipClient.ShipRenderer.draw(l, pose, g.bufferSource(), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,
                        0x368CA0, i == 0 ? 1 : 0, i == 0 ? 1 : 0);
                g.flush();
                com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
                pose.popPose();
            }
            BeltClient.draw(g, GUNSHIP, 1, java.util.Map.of(), 245, 300, true, 6, 9, 0x368CA0);
            var wants = dev.primordia.core.voyage.ship.PowerRules.wants(GUNSHIP);
            ShipPowerClient.draw(g, "Helm", new dev.primordia.core.voyage.ship.PowerRules.Sharing(7, 1, 4, 1, 1), wants, 16, 2, dev.primordia.neoforge.client.ui.Tidepool.tr("voyage.power.keys", "Left", "Right", "Up", "Down"));
        }
    }

    private static dev.primordia.core.voyage.FoodWeb.Count life(String name, int n) {
        return new dev.primordia.core.voyage.FoodWeb.Count(name, name, n);
    }

    /** Which loading screens a trip in and out of the rooms shows, in the log: none of the game's own. */
    @SubscribeEvent
    public static void opening(net.neoforged.neoforge.client.event.ScreenEvent.Opening e) {
        if (ROOMS && e.getNewScreen() instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen s)
            com.mojang.logging.LogUtils.getLogger().info("Shots: loading screen {} at tick {}", s.getClass().getName(), tick);
    }

    static void rooms(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        // The class B starter's bigger sister: a door, a hold, a reactor, three cabins, an engine station above and a cockpit.
        var ship = dev.primordia.core.voyage.ship.ShipLayout.decode("m1|Long Table|-,-|ward_shield|landing_gear=201,205;far_drive=210;gale_engine=111,311,221;twin_reactor=211;truss=112,312,113,213;tank=212;"
                + "wing=0134,413;hold=313;cabin=114,214,215;bay_door=314;hardpoint=115,315;cockpit=216;ward_shield=223;engine_station=224;fin=231;docking_collar=0144").orElseThrow();
        var k = dev.primordia.core.voyage.ship.Rooms.corner(1);
        String in = "execute in primordia:aboard run ";
        // A cell's corner in the world.
        java.util.function.Function<int[], int[]> cell = a -> new int[]{k.x() + (a[0] + 1) * 5, k.y() + a[1] * 4, k.z() + (a[2] + 1) * 5};
        java.util.function.BiConsumer<int[], double[]> look = (at, to) -> {
            int[] o = cell.apply(at);
            c.sendCommand(in + "tp @s " + (o[0] + to[0]) + " " + (o[1] + to[1]) + " " + (o[2] + to[2]) + " " + to[3] + " " + to[4]);
        };
        // With SHOT_VIEWS=land only the views whose name begins so are taken, and none of the rooms.
        if (ONLY != null && tick == 60) {
            tick = 355;
            server.execute(() -> dev.primordia.neoforge.voyage.Interiors.forTestsRoom(server.getPlayerList().getPlayer(mc.player.getUUID()), 1, ship));
        }
        if (tick > 355) {
            views(mc, server, c, ship, look);
            return;
        }
        switch (tick) {
            case 20 -> {
                mc.options.hideGui = true;
                server.execute(() -> dev.primordia.neoforge.voyage.Interiors.forTestsRoom(server.getPlayerList().getPlayer(mc.player.getUUID()), 1, ship));
            }
            case 40 -> {
                int[] o = cell.apply(new int[]{1, 1, 4});
                String[][] put = {{"1 1 1", "red_bed[facing=north,part=foot]"}, {"1 1 2", "red_bed[facing=south,part=foot]"}, {"1 1 3", "red_bed[facing=south,part=head]"}, {"1 1 4", "chest[facing=east]"},
                        {"4 1 4", "oak_stairs[facing=south]"}, {"6 1 4", "oak_stairs[facing=south]"}, {"2 1 4", "barrel[facing=up]"}, {"2 2 4", "lantern"}, {"3 1 4", "furnace[facing=north]"}, {"3 2 4", "potted_fern"},
                        {"1 1 1", "bookshelf"}, {"1 2 1", "bookshelf"}, {"2 1 2", "red_carpet"}, {"3 1 2", "red_carpet"}, {"2 1 3", "red_carpet"}, {"3 1 3", "red_carpet"}};
                for (String[] p : put) {
                    String[] d = p[0].split(" ");
                    if (!p[1].contains("facing=north,part")) c.sendCommand(in + "setblock " + (o[0] + Integer.parseInt(d[0])) + " " + (o[1] + Integer.parseInt(d[1])) + " " + (o[2] + Integer.parseInt(d[2])) + " minecraft:" + p[1]);
                }
                look.accept(new int[]{2, 1, 4}, new double[]{4.3, 1, 1.4, 62, 12});
            }
            case 100 -> shot(mc, "room-1-cabin");
            case 105 -> look.accept(new int[]{2, 1, 6}, new double[]{4.2, 1, 1.5, 28, 14});
            case 135 -> shot(mc, "room-2-cockpit");
            case 140 -> look.accept(new int[]{3, 1, 4}, new double[]{1.5, 1, 1.5, -58, 6});
            case 170 -> shot(mc, "room-3-bay-door");
            case 175 -> look.accept(new int[]{2, 1, 4}, new double[]{1.6, 1, 1.5, -42, -12});
            case 205 -> shot(mc, "room-4-ladder");
            case 206 -> RideClient.devDoor(3); // half way dark, as a door is on the way through
            case 207 -> shot(mc, "room-7-door");
            case 208 -> RideClient.airlock(false);
            case 210 -> look.accept(new int[]{2, 2, 4}, new double[]{4.2, 1, 4.2, 140, 14});
            case 240 -> shot(mc, "room-5-engine-station");
            // Two ships docked over the ground, stopped in time.
            case 250 -> {
                c.sendCommand("tick freeze");
                c.sendCommand("time set noon");
                c.sendCommand("execute in minecraft:overworld run tp @s 10 209 -13 0 24");
            }
            case 300 -> server.execute(() -> {
                var p = server.getPlayerList().getPlayer(mc.player.getUUID());
                var dart = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART);
                var left = dart.withPaint(0xE8E4DA, 0xD8942E);
                var a = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, server.overworld(), new net.minecraft.core.BlockPos(18, 200, 0), left);
                var b = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, server.overworld(), new net.minecraft.core.BlockPos(2, 200, 3), left.withPaint(0x5A6C84, 0x35B8A6));
                b.setYRot(180);
                b.yRotO = 180;
                dev.primordia.neoforge.voyage.Docking.forTestsShow(a, b);
            });
            case 345 -> shot(mc, "room-6-docked");
            case 355 -> {
                c.sendCommand("tick unfreeze");
                server.execute(() -> dev.primordia.neoforge.voyage.Interiors.forTestsRoom(server.getPlayerList().getPlayer(mc.player.getUUID()), 1, ship));
            }
            default -> {}
        }
    }

    /** What the windows of a ship show, by name: from the cockpit or a cabin, over a planet at a time of day or in the Deep, and the ship's heading. */
    private record View(String name, boolean cabin, boolean deep, long time, float yaw, double warp, float rain, int up, int others) {
        View(String name, boolean cabin, boolean deep, long time, float yaw, double warp, float rain) {
            this(name, cabin, deep, time, yaw, warp, rain, 0, 0);
        }
    }

    private static final String ONLY = System.getenv("SHOT_VIEWS");
    private static final java.util.List<View> VIEWS = java.util.List.of(
            new View("dash", false, false, 3000, 30, 0, 0, 30, 1), new View("deep", false, true, 0, 0, 0, 0), new View("deep-turned", false, true, 0, 60, 0, 0), new View("deep-cabin", true, true, 0, 0, 0, 0), new View("warp", false, true, 0, 0, 0.8, 0),
            new View("day", false, false, 100, -90, 0, 0), new View("day-turned", false, false, 100, -30, 0, 0), new View("day-cabin", true, false, 1500, 180, 0, 0),
            new View("land", false, false, 3000, 0, 0, 0, 30, 0), new View("land-turned", false, false, 3000, 120, 0, 0, 30, 0), new View("land-banking", false, false, 3000, 20, 0, 0, 60, 0), new View("land-high", true, false, 9000, 60, 0, 0, 170, 0),
            new View("land-evening", false, false, 13200, 90, 0, 0, 45, 0), new View("landed", false, false, 6000, 0, 0, 0, 0, 1), new View("docked", true, true, 0, 0, 0, 0, 0, 2),
            new View("rain", false, false, 6000, 0, 0, 1), new View("paint", false, false, 3000, 0, 0, 0, 30, 0), new View("night", false, false, 17000, -90, 0, 0), new View("night-turned", false, false, 17000, 0, 0, 0));
    /** Where the ship is over land in these pictures: by a coast with hills, on the ground. */
    private static volatile net.minecraft.world.phys.Vec3 landAt = new net.minecraft.world.phys.Vec3(0, 70, 0);
    private static volatile java.util.List<dev.primordia.neoforge.voyage.VoyagePayloads.LandSeen> landSeen = java.util.List.of();

    /** Looks for a coast with hills near the middle of the world, and reads the land round it. */
    private static void findLand(net.minecraft.server.MinecraftServer server) {
        var in = server.overworld();
        var gen = in.getChunkSource().getGenerator();
        var random = in.getChunkSource().randomState();
        int n = 40, best = -1;
        int[] high = new int[n * n];
        for (int i = 0; i < n * n; i++) high[i] = gen.getBaseHeight((i % n - n / 2) * 64, (i / n - n / 2) * 64, net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, in, random);
        for (int x = 4; x < n - 4; x++) for (int z = 4; z < n - 4; z++) {
            int here = high[z * n + x], wet = 0, top = 0;
            if (here <= 64 || here > 80) continue;
            for (int a = -4; a <= 4; a++) for (int b = -4; b <= 4; b++) {
                int h = high[(z + b) * n + x + a];
                if (h <= 63) wet++;
                top = Math.max(top, h);
            }
            int worth = Math.min(wet, 25) * 3 + Math.min(top, 130);
            if (worth > best) {
                best = worth;
                landAt = new net.minecraft.world.phys.Vec3((x - n / 2) * 64, here, (z - n / 2) * 64);
            }
        }
        long t = System.nanoTime();
        landSeen = dev.primordia.neoforge.voyage.Outlook.forTestsLand(in, landAt.x, landAt.z);
        com.mojang.logging.LogUtils.getLogger().info("Shots: land at {}, {} tiles, {} bytes, {} ms", landAt, landSeen.size(), landSeen.stream().mapToInt(l -> l.tile().length).sum(), (System.nanoTime() - t) / 1_000_000);
    }

    /** Where the ship is in the Deep in these pictures: before a planet. */
    private static volatile net.minecraft.world.phys.Vec3 shotAt = net.minecraft.world.phys.Vec3.ZERO;

    private static void views(Minecraft mc, net.minecraft.server.MinecraftServer server, net.minecraft.client.multiplayer.ClientPacketListener c,
                              dev.primordia.core.voyage.ship.ShipLayout ship, java.util.function.BiConsumer<int[], double[]> look) {
        int t = tick - 400, n = Math.floorDiv(t, 30);
        if (t == -20) new Thread(() -> findLand(server), "Shots: land").start();
        if (t == -11 && landSeen.isEmpty()) {
            tick--;
            return;
        }
        if (t == -10) server.execute(() -> {
            var home = dev.primordia.neoforge.voyage.Galaxies.galaxy(server).home();
            var bodies = dev.primordia.neoforge.voyage.space.Deep.bodies(server, home);
            var b = bodies.stream().filter(x -> x.planet()).findFirst().orElseThrow();
            shotAt = new net.minecraft.world.phys.Vec3(b.x() - b.radius(), b.y() - b.radius() * 0.3, b.z() - b.radius() * 4);
            dev.primordia.neoforge.voyage.space.Deep.show(server.getPlayerList().getPlayer(mc.player.getUUID()), home);
        });
        if (t < 0) return;
        if (n >= VIEWS.size()) {
            mc.stop();
            return;
        }
        View v = VIEWS.get(n);
        if (ONLY != null && !v.name.startsWith(ONLY)) {
            tick += 29 - t % 30;
            return;
        }
        var hatched = ship;
        boolean overLand = v.name.startsWith("land") || v.name.equals("paint") || v.name.equals("dash");
        var at = v.deep ? shotAt : overLand ? landAt.add(0, v.up, 0) : new net.minecraft.world.phys.Vec3(0, 150, 0);
        RideClient.ride(new dev.primordia.neoforge.voyage.VoyagePayloads.Ride(net.minecraft.world.level.Level.OVERWORLD.location(), at.x, at.y, at.z, v.yaw, 1,
                (v.deep ? dev.primordia.neoforge.voyage.VoyagePayloads.Ride.SPACE : 0) | dev.primordia.neoforge.voyage.VoyagePayloads.Ride.PILOT, 0, 0, 0, 0.72f, 0.45f, v.deep ? "Tau Mirel" : "", v.rain, 0, v.time,
                net.minecraft.world.level.dimension.BuiltinDimensionTypes.OVERWORLD_EFFECTS, 0x78A7FF, 0xC0D8FF));
        java.util.function.BiFunction<double[], dev.primordia.core.voyage.ship.Places.Kind, dev.primordia.core.voyage.ship.Places.Poi> poi =
                (d, k) -> new dev.primordia.core.voyage.ship.Places.Poi(k, k == dev.primordia.core.voyage.ship.Places.Kind.CITY ? "Brackwater" : "", at.x + d[0], 64, at.z + d[1]);
        RideClient.charted(new dev.primordia.neoforge.voyage.VoyagePayloads.Charted(net.minecraft.world.level.Level.OVERWORLD.location(), java.util.List.of(poi.apply(new double[]{40, 90}, dev.primordia.core.voyage.ship.Places.Kind.PAD),
                poi.apply(new double[]{-300, 20}, dev.primordia.core.voyage.ship.Places.Kind.NEST), poi.apply(new double[]{100, 900}, dev.primordia.core.voyage.ship.Places.Kind.CITY))));
        RideClient.devLean(v.name.endsWith("banking") ? dev.primordia.core.voyage.ship.RideRules.lean(6, 0.3, 0.8) : null, 0.9);
        DeepClient.devWarp(v.warp > 0 ? new double[]{0, 0, 1} : null, v.warp, "");
        if (t % 30 == 0) {
            RideOutside.hull(new dev.primordia.neoforge.voyage.VoyagePayloads.HullSeen(1, (v.others == 2 ? hatched : v.name.equals("paint") ? ship.withPaint(0xB04A2E, 0xE0B040) : ship).encode(), 0x368CA0));
            var seen = new java.util.ArrayList<dev.primordia.neoforge.voyage.VoyagePayloads.ShipSeen>();
            if (v.others == 2) {
                // Its collar six blocks from ours, over the cabin's side.
                var other = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART);
                double[] a = dev.primordia.core.voyage.ShipMesh.collar(hatched).orElseThrow()[0], b = dev.primordia.core.voyage.ShipMesh.collar(other).orElseThrow()[0];
                RideOutside.hull(new dev.primordia.neoforge.voyage.VoyagePayloads.HullSeen(4, other.encode(), 0xD8942E));
                seen.add(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipSeen(4, at.x + a[0] - 6 - b[0], at.y + a[1] - b[1], at.z + a[2] - b[2], 0, false));
            }
            if (v.others == 1) {
                RideOutside.hull(new dev.primordia.neoforge.voyage.VoyagePayloads.HullSeen(2, ship.encode(), 0xB02A22));
                RideOutside.hull(new dev.primordia.neoforge.voyage.VoyagePayloads.HullSeen(3, dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).encode(), 0x60A040));
                seen.add(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipSeen(2, at.x + 3, at.y, at.z + 30, 130, true));
                seen.add(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipSeen(3, at.x - 14, at.y + 12, at.z + 45, 80, false));
            }
            RideOutside.ships(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipsSeen(1, v.others == 2 ? 4 : 0, seen));
            if (overLand) landSeen.forEach(RideOutside::land);
            look.accept(v.name.equals("dash") ? new int[]{2, 1, 6} : v.cabin ? new int[]{1, 1, 4} : new int[]{2, 1, 6}, v.name.equals("paint") ? new double[]{3, 1, 2.6, 0, 5} : v.name.equals("dash") ? new double[]{3, 1.3, 2.75, 0, 40} : v.cabin ? new double[]{4.4, 1, 3.4, 78, 2} : new double[]{4.3, 1, 1.3, 16, v.deep || overLand ? 6 : -9});
            var posts = dev.primordia.core.voyage.ship.Rooms.of(ship).posts();
            var k = dev.primordia.core.voyage.ship.Rooms.corner(1);
            var p = posts.helm();
            if (v.name.equals("dash")) RideCrew.clear();
            else RideCrew.seen(new dev.primordia.neoforge.voyage.VoyagePayloads.Crew(java.util.List.of(new dev.primordia.neoforge.voyage.VoyagePayloads.Mate(java.util.UUID.nameUUIDFromBytes("mate".getBytes()), "Friend",
                    k.x() + p.x(), k.y() + p.y(), k.z() + p.z(), p.yaw(), 0.8f, java.util.Optional.of(wearing("mammoth_tusks", "mammoth_pelt", "mammoth_pillars"))))));
        }
        if (t % 30 == 25) shot(mc, "view-" + (n + 1) + "-" + v.name);
    }

    private static boolean aboard;

    /** At the helm: from the cockpit and from behind, straight on and in a turn, in a small ship and a long one. */
    private static void parts(Minecraft mc) {
        int t = tick - 40;
        if (t < 0) return;
        if (t == 0) {
            var server = mc.getSingleplayerServer();
            var p = server.getPlayerList().getPlayer(mc.player.getUUID());
            server.execute(() -> {
                dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(wearing("mouth_beak", "body_fur", "leg_fast")));
                dev.primordia.neoforge.data.PartDataLoader.INSTANCE.all().keySet().forEach(id -> dev.primordia.neoforge.progress.Progression.unlockPart(p, id));
                if (System.getenv("SHOT_SPACE") != null) dev.primordia.neoforge.stage.Stages.enter(p, dev.primordia.core.stage.Stage.VOYAGE);
            });
        }
        if (t == 40) mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, wearing("mouth_beak", "body_fur", "leg_fast")));
        if (!(mc.screen instanceof dev.primordia.neoforge.client.editor.EditorScreen s)) return;
        if (t == 119) shot(mc, "parts-1");
        if (t > 120 && t < 180) s.mouseScrolled(100, s.height - 30, 0, -1);
        if (t == 179) shot(mc, "parts-2-scrolled");
        if (t > 180 && t < 240) s.forTestsBody(0.3 + t % 20 * 0.01);
        if (t == 239) shot(mc, "parts-3-body");
        if (t == 241) s.forTestsBodies();
        if (t == 245) mouse(mc, 80, s.height - 30); // over a mammal: the creature tries it on
        if (t == 260) shot(mc, "parts-4-bodies");
        if (t == 261) { mouse(mc, 2, 2); s.forTestsList(dev.primordia.core.part.PartCategories.Category.ALL); }
        if (t == 262) s.forTestsLook(dev.primordia.core.genome.SpineEdits.Shape.CHEST, null);
        if (t == 290) shot(mc, "parts-5-heavy-chest");
        if (t == 292) s.forTestsLook(null, dev.primordia.core.genome.HideIdeas.IDEAS.get(1).paint());
        if (t == 320) shot(mc, "parts-6-hide-ideas");
        if (t == 322) s.forTestsLook(dev.primordia.core.genome.SpineEdits.Shape.HIPS, dev.primordia.core.genome.HideIdeas.surprise(new java.util.Random(5)));
        if (t == 350) shot(mc, "parts-7-surprise");
        if (t == 352) { s.forTestsLook(dev.primordia.core.genome.SpineEdits.Shape.CHEST, null); s.forTestsSilhouette(true); }
        if (t == 380) shot(mc, "parts-8-outline");
        if (t == 382) { s.forTestsSilhouette(false); s.forTestsWear("primordia:kit_home_woolly"); }
        if (t == 410) shot(mc, "parts-9-home-body-woolly");
        if (t == 412) s.forTestsWear("primordia:kit_home_runner");
        if (t == 440) shot(mc, "parts-10-home-body-runner");
        // Each pointed at: only it lights up, and only one of a pair.
        for (int i = 0; i < POINTED.length; i++) {
            int at = 442 + i * 24;
            if (t == at) {
                var g = wearing("mouth_basic", "spikes_back", "leg_stout");
                for (String more : new String[]{"detail_frill", "wing_feather", "fin_side", "ears_long"})
                    g = dev.primordia.core.genome.GenomeEdits.addPart(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:" + more).orElseThrow());
                mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, g));
                ((dev.primordia.neoforge.client.editor.EditorScreen) mc.screen).forTestsBodies();
                return;
            }
            if (t == at + 4 || t == at + 12) {
                double[] p = s.forTestsAt("primordia:" + POINTED[i], false);
                if (p == null) LOG.info("POINT {}: not in sight", POINTED[i]);
                else mouse(mc, p[0], p[1]);
            }
            if (t == at + 20) shot(mc, "parts-point-" + POINTED[i]);
        }
        if (t == 442 + POINTED.length * 24) done(mc);
    }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private static final String[] POINTED = {"wing_feather", "detail_frill", "leg_stout", "ears_long"};
    private static final String[] DRAGGED = {"eyes_basic", "mouth_basic", "detail_horns", "spikes_back", "wing_feather", "arm_claw", "leg_stout"};
    private static dev.primordia.core.genome.PartPlacement dragBefore;
    private static double[] dragAt;

    /** Each part taken hold of and dragged, then its resize handle pulled: 30 ticks a part, on the plain body and then a sculpted one. */
    private static void drag(Minecraft mc) {
        int t = tick - 40;
        if (t == 0) {
            var p = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            mc.getSingleplayerServer().execute(() -> dev.primordia.neoforge.data.PartDataLoader.INSTANCE.all().keySet().forEach(id -> dev.primordia.neoforge.progress.Progression.unlockPart(p, id)));
        }
        if (t < 40) return;
        int n = (t - 40) / 30, step = (t - 40) % 30, body = n / DRAGGED.length;
        if (body == 2) { done(mc); return; }
        String id = "primordia:" + DRAGGED[n % DRAGGED.length], on = body == 0 ? "plain" : "woolly";
        if (step == 0) { // a fresh body for each part, so one drag can't hide the next part
            var g = wearing("mouth_basic", "spikes_back", "leg_stout");
            for (String more : new String[]{"detail_horns", "wing_feather", "arm_claw"})
                g = dev.primordia.core.genome.GenomeEdits.addPart(g, dev.primordia.neoforge.data.PartDataLoader.INSTANCE.get("primordia:" + more).orElseThrow());
            mc.setScreen(new dev.primordia.neoforge.client.editor.EditorScreen(mc.player, g));
            ((dev.primordia.neoforge.client.editor.EditorScreen) mc.screen).forTestsWear(body == 0 ? null : "primordia:kit_home_woolly");
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getToasts().clear();
        }
        if (!(mc.screen instanceof dev.primordia.neoforge.client.editor.EditorScreen s)) return;
        if (step == 4 || step == 5 || step == 16 || step == 17) { // pointed at, then pointed at again once the body holds still for it
            dragBefore = s.forTestsPart(id);
            dragAt = s.forTestsAt(id, step > 15);
            if (dragAt == null) { LOG.info("DRAG {} {}: not in sight", on, id); return; }
            mouse(mc, dragAt[0], dragAt[1]);
        }
        if (dragAt == null) return;
        boolean size = step > 15;
        int at = size ? step - 16 : step - 4;
        if (at == 2) press(mc, true);
        if (at >= 3 && at <= 6) mouse(mc, dragAt[0] + (size ? 3 : -3) * (at - 2), dragAt[1] - (size ? 3 : 1) * (at - 2));
        if (at == 7) shot(mc, "drag-" + on + "-" + DRAGGED[n % DRAGGED.length] + (size ? "-size" : ""));
        if (at == 8) {
            press(mc, false);
            LOG.info("DRAG {} {} {}: {} -> {}", on, id, size ? "resized" : "moved", dragBefore, s.forTestsPart(id));
        }
    }

    /** The mouse moved to a spot on the screen, as the window reports it. */
    static void mouse(Minecraft mc, double x, double y) {
        input(mc, "onMove", new Class<?>[]{long.class, double.class, double.class}, mc.getWindow().getWindow(),
                x * mc.getWindow().getScreenWidth() / mc.getWindow().getGuiScaledWidth(), y * mc.getWindow().getScreenHeight() / mc.getWindow().getGuiScaledHeight());
    }

    static void press(Minecraft mc, boolean down) {
        input(mc, "onPress", new Class<?>[]{long.class, int.class, int.class, int.class}, mc.getWindow().getWindow(), 0, down ? 1 : 0, 0);
    }

    private static void input(Minecraft mc, String method, Class<?>[] types, Object... args) {
        try {
            var m = net.minecraft.client.MouseHandler.class.getDeclaredMethod(method, types);
            m.setAccessible(true);
            m.invoke(mc.mouseHandler, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code -Pshots=first}: the First ship guide played step by step, then each goal's list on a Dart. */
    static void first(Minecraft mc) {
        mc.getToasts().clear();
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        var dart = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).withName("Wayfarer");
        if (tick == 5) {
            var server = mc.getSingleplayerServer();
            var me = mc.player.getUUID();
            server.execute(() -> {
                var p = server.getPlayerList().getPlayer(me);
                dev.primordia.neoforge.entity.NestBlock.hatch(p);
                dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(wearing("mammoth_tusks", "mammoth_pelt", "mammoth_pillars")));
            });
        }
        if (tick == 20) {
            // The new body may have just come out of the part before's editor: its scene holds the controls, and keeps the mod's screens shut.
            dev.primordia.neoforge.client.moment.MomentPlayer.stop();
            mc.options.guiScale().set(3);
            mc.resizeDisplay();
            var yard = devYard();
            var learn = new net.minecraft.nbt.CompoundTag();
            var fresh = new net.minecraft.nbt.ListTag();
            fresh.add(net.minecraft.nbt.StringTag.valueOf("gale_engine"));
            learn.put("New", fresh);
            learn.putBoolean("Off", false);
            yard.put("Learn", learn);
            var deck = new net.minecraft.nbt.CompoundTag();
            deck.putIntArray("A", new int[]{3, 0, 0});
            deck.putInt("Plates", 48);
            yard.put("Deck", deck);
            mc.setScreen(new ShipBuilderScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(new net.minecraft.core.BlockPos(0, -60, 0), dart.encode(), java.util.List.of("outpost", "ring2", "corsair", "rank3", "rank4", "rank7"), 3,
                    new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(0, 0, 0), yard)));
            if (mc.screen instanceof ShipBuilderScreen s) s.devShow(dart, "SHIPS", null, 0, 0, 0);
            return;
        }
        if (tick < 40) return;
        if (!(mc.screen instanceof ShipBuilderScreen s)) { // never wait for a screen that will not come
            com.mojang.logging.LogUtils.getLogger().warn("Shots: the ship builder is not open but {}, so its pictures are left out", mc.screen);
            done(mc);
            return;
        }
        int n = (tick - 40) / 16, t = (tick - 40) % 16;
        if (n < 11) {
            if (t == 10) shot(mc, "first-" + (n + 1) + "-step");
            if (t == 12) {
                String step = s.devTeach();
                com.mojang.logging.LogUtils.getLogger().info("Shots: first {} did {}", n + 1, step);
                if (step.equals("deck")) { // no server here to lay it
                    var ready = new net.minecraft.nbt.CompoundTag();
                    s.deck(ready);
                }
            }
        } else if (n < 17) {
            if (t == 0) {
                if (n == 11) s.devShow(dart, "ENGINES", null, 0, 0, 0);
                s.devGoal(n - 11);
            }
            if (t == 10) shot(mc, "first-" + (n + 1) + "-goal");
        } else done(mc);
    }

    /** {@code -Pshots=deck}: a landing deck with a ship on it, one with plates missing and a tree in the way, and what the Shipyard says of it. */
    static void walk(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        var me = mc.player.getUUID();
        var pad = new net.minecraft.core.BlockPos(0, -60, 40);
        var ship = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).withName("Wayfarer").withPaint(0x2E3440, 0xD8A23A);
        java.util.function.BiConsumer<double[], float[]> look = (at, to) -> server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            p.getAbilities().mayfly = p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.teleportTo(p.serverLevel(), pad.getX() + at[0], pad.getY() + at[1], pad.getZ() + at[2], to[0], to[1]);
        });
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        switch (tick) {
            case 20 -> {
                mc.getWindow().setWindowed(1280, 720);
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
                server.execute(() -> {
                    server.overworld().setDayTime(6000);
                    server.overworld().setBlockAndUpdate(pad, dev.primordia.neoforge.voyage.Voyage.LAUNCH_PAD.get().defaultBlockState());
                    dev.primordia.neoforge.voyage.Decks.forTestsLay(server.overworld(), pad, dev.primordia.core.voyage.ship.ShipClass.A);
                    for (int i = 0; i < 6; i++) server.overworld().setBlockAndUpdate(pad.offset(-9, i, 3), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
                    dev.primordia.neoforge.voyage.ShipTools.forTestsShip(server.getPlayerList().getPlayer(me), server.overworld(), pad.above(), ship);
                });
                look.accept(new double[]{7.5, 4, 8.5}, new float[]{140, 22});
            }
            case 60 -> {
                var s = mc.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.ShipEntity.class, new net.minecraft.world.phys.AABB(pad).inflate(12)).stream().findFirst().orElse(null);
                if (s == null) return;
                walkDark().set(true);
                java.util.List<String> found = java.util.List.of("outpost", "ring2");
                WalkClient.state(new dev.primordia.neoforge.voyage.Walks.State(true, me, s.getId(), pad, s.design().encode(), found));
                // A plan with a second storey on it, and a landing leg taken off.
                var plan = s.design().place(new dev.primordia.core.voyage.ship.ShipLayout.Placed("cabin", 2, 2, 2)).place(new dev.primordia.core.voyage.ship.ShipLayout.Placed("ember_engine", 2, 2, 1));
                var gear = plan.of(dev.primordia.core.voyage.ship.ModuleKind.GEAR);
                if (!gear.isEmpty()) plan = plan.remove(gear.get(0));
                WalkClient.plan(new dev.primordia.neoforge.voyage.Walks.Plan(s.getId(), plan.encode(), 2, 0, false));
            }
            case 100 -> shot(mc, "walk-1-dark-yard");
            case 102 -> look.accept(new double[]{4.5, 5.5, 5.5}, new float[]{150, 40});
            case 130 -> shot(mc, "walk-2-ghost");
            case 132 -> mc.setScreen(new WalkListScreen());
            case 150 -> shot(mc, "walk-3-list");
            case 152 -> {
                mc.setScreen(null);
                walkDark().set(false);
                look.accept(new double[]{7.5, 4, 8.5}, new float[]{140, 22});
            }
            case 185 -> shot(mc, "walk-4-dark-yard-off");
            case 187 -> {
                walkDark().set(true);
                server.execute(() -> server.overworld().setDayTime(18000));
            }
            case 220 -> shot(mc, "walk-5-night");
            case 230 -> mc.stop();
            default -> {}
        }
    }

    private static net.neoforged.neoforge.common.ModConfigSpec.BooleanValue walkDark() {
        return dev.primordia.neoforge.PrimordiaClientConfig.WALK_DARK;
    }

    static void deck(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        var me = mc.player.getUUID();
        var a = dev.primordia.core.voyage.ship.ShipClass.A;
        var b = dev.primordia.core.voyage.ship.ShipClass.B;
        var pad = new net.minecraft.core.BlockPos(0, -60, 40);
        var ship = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART).withName("Wayfarer");
        java.util.function.BiConsumer<double[], float[]> look = (at, to) -> server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            p.getAbilities().mayfly = p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.teleportTo(p.serverLevel(), pad.getX() + at[0], pad.getY() + at[1], pad.getZ() + at[2], to[0], to[1]);
        });
        mc.options.hideGui = tick < 230;
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        switch (tick) {
            case 20 -> {
                server.execute(() -> {
                    server.overworld().setDayTime(3000);
                    server.overworld().setBlockAndUpdate(pad, dev.primordia.neoforge.voyage.Voyage.LAUNCH_PAD.get().defaultBlockState());
                    dev.primordia.neoforge.voyage.Decks.forTestsLay(server.overworld(), pad, a);
                });
                look.accept(new double[]{6.5, 5, 9.5}, new float[]{145, 32});
            }
            case 80 -> shot(mc, "deck-1-empty");
            case 82 -> server.execute(() -> dev.primordia.neoforge.voyage.ShipTools.forTestsShip(server.getPlayerList().getPlayer(me), server.overworld(), pad.above(), ship));
            case 120 -> shot(mc, "deck-2-ship");
            case 122 -> server.execute(() -> server.overworld().setDayTime(18000));
            case 150 -> shot(mc, "deck-3-night");
            case 152 -> {
                server.execute(() -> {
                    var level = server.overworld();
                    level.setDayTime(3000);
                    for (var at : new int[][]{{2, 3}, {3, 3}, {1, 3}}) level.removeBlock(pad.offset(at[0], 0, at[1]), false);
                    for (int i = 0; i < 4; i++) level.setBlockAndUpdate(pad.offset(-5, i, 2), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
                });
                look.accept(new double[]{8.5, 7, 11.5}, new float[]{145, 34});
            }
            case 180 -> {
                java.util.List<net.minecraft.core.BlockPos> missing = new java.util.ArrayList<>(), wrong = new java.util.ArrayList<>();
                for (var at : net.minecraft.core.BlockPos.betweenClosed(pad.offset(-5, 0, -5), pad.offset(5, 0, 5)))
                    if (mc.level.getBlockState(at).isAir()) missing.add(at.immutable());
                for (int i = 0; i < 4; i++) wrong.add(pad.offset(-5, i, 2));
                DeckPreview.show(new dev.primordia.neoforge.voyage.VoyagePayloads.DeckView(pad, missing, wrong));
            }
            case 200 -> shot(mc, "deck-4-ghosts");
            case 202 -> {
                server.execute(() -> dev.primordia.neoforge.voyage.Decks.forTestsLay(server.overworld(), pad, dev.primordia.core.voyage.ship.ShipClass.C));
                look.accept(new double[]{10.5, 10, 14.5}, new float[]{145, 36});
            }
            case 228 -> shot(mc, "deck-5-class-c");
            case 230 -> {
                mc.options.guiScale().set(3);
                mc.resizeDisplay();
                var yard = devYard();
                var deck = new net.minecraft.nbt.CompoundTag();
                deck.putIntArray("A", new int[]{3, 0, 0});
                deck.putIntArray("B", new int[]{72, 4, 0});
                deck.putInt("Plates", 48);
                yard.put("Deck", deck);
                mc.setScreen(new ShipBuilderScreen(new dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor(pad, ship.encode(), java.util.List.of("outpost", "ring2", "corsair", "rank3", "rank4", "rank7"), 3,
                        new dev.primordia.neoforge.voyage.VoyagePayloads.Aboard(0, 0, 0), yard)));
                if (mc.screen instanceof ShipBuilderScreen s) s.devShow(ship, "ENGINES", null, 0, 0, 0);
            }
            case 260 -> shot(mc, "deck-6-lay");
            case 262 -> { if (mc.screen instanceof ShipBuilderScreen s) s.devShow(GUNSHIP, "ENGINES", null, 0, 0, 0); }
            case 285 -> shot(mc, "deck-7-show");
            case 290 -> mc.stop();
            default -> { }
        }
    }

    /** Every picture of a flight as time, partial tick, how far the view is from where the hand has turned it, the ship's heading, and where it is: {@code -Pshots=smooth} writes them down. */
    private static final java.util.List<double[]> FRAMES = new java.util.ArrayList<>();
    private static double lastFrame, hand;

    @SubscribeEvent
    public static void smooth(net.neoforged.neoforge.client.event.ViewportEvent.ComputeCameraAngles e) {
        if (!"smooth".equals(System.getProperty("primordia.shots"))) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        // The game's own clock, so that a slow computer's late pictures don't count as uneven ones.
        double now = (mc.player.tickCount + e.getPartialTick()) / 20, dt = Math.max(0, Math.min(0.2, now - lastFrame));
        lastFrame = now;
        if (mc.player == null || !(mc.player.getVehicle() instanceof dev.primordia.neoforge.voyage.ShipEntity s) || !mc.options.keyUp.isDown()) return;
        float partial = (float) e.getPartialTick();
        var at = s.getPosition(partial);
        FRAMES.add(new double[]{now, partial, e.getYaw() - hand, s.yRotO + (s.getYRot() - s.yRotO) * partial, at.x, at.y, at.z});
        // The hand moves on at an even 40 degrees a second; it counts from the next picture.
        mc.player.turn(40 * dt / 0.15, 0);
        hand += 40 * dt;
    }

    /** How even the pictures of {@link #smooth} were: the share by which the turn and the way between two of them stray from an even one. */
    private static void told() {
        double[] yaw = new double[3], ship = new double[3], way = new double[3];
        for (int i = 40; i + 1 < FRAMES.size(); i++) {
            double[] a = FRAMES.get(i), b = FRAMES.get(i + 1);
            double dt = b[0] - a[0];
            if (dt < 1e-3) continue;
            for (Object[] x : new Object[][]{{yaw, 40 * dt + b[2] - a[2]}, {ship, b[3] - a[3]}, {way, Math.sqrt(Math.pow(b[4] - a[4], 2) + Math.pow(b[5] - a[5], 2) + Math.pow(b[6] - a[6], 2))}}) {
                double rate = (Double) x[1] / dt;
                ((double[]) x[0])[0]++;
                ((double[]) x[0])[1] += rate;
                ((double[]) x[0])[2] += rate * rate;
            }
        }
        StringBuilder out = new StringBuilder();
        String[] names = {"view turn", "ship turn", "ship way"};
        double[][] all = {yaw, ship, way};
        for (int i = 0; i < 3; i++) {
            double mean = all[i][1] / all[i][0], off = Math.sqrt(Math.max(0, all[i][2] / all[i][0] - mean * mean));
            out.append(String.format(java.util.Locale.ROOT, "; %s %.2f a second, uneven by %.0f%%", names[i], mean, 100 * off / Math.abs(mean)));
        }
        com.mojang.logging.LogUtils.getLogger().info("Smooth: {} pictures in {} s{}", FRAMES.size(), String.format("%.1f", FRAMES.isEmpty() ? 0 : FRAMES.getLast()[0] - FRAMES.getFirst()[0]), out);
        try {
            java.nio.file.Files.write(mc().gameDirectory.toPath().resolve("smooth.csv"), FRAMES.stream().map(f -> java.util.Arrays.stream(f).mapToObj(Double::toString).collect(java.util.stream.Collectors.joining(","))).toList());
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    /** {@code -Pshots=hull}: on foot on a ship that climbs, turns and flies, walking and jumping there; how far they slid goes in the log. */
    private static void hull(Minecraft mc, net.minecraft.server.MinecraftServer server) {
        int t = tick - 60;
        if (t < 0) return;
        var me = mc.player.getUUID();
        if (t == 0) server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            p.stopRiding();
            dev.primordia.neoforge.entity.NestBlock.hatch(p);
            dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(wearing("mouth_beak", "body_fur", "leg_fast")));
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            server.overworld().setDayTime(2000);
            var at = p.serverLevel().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, p.blockPosition()).above(30);
            var s = dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, server.overworld(), at, dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.ARK));
            p.teleportTo(at.getX() + 0.5, at.getY() + s.model().frame().high() + 1.5, at.getZ() + 0.5);
        });
        // It flies itself: up, then ahead, then ahead in a turn.
        if (t > 40) server.execute(() -> {
            for (var s : server.overworld().getEntitiesOfClass(dev.primordia.neoforge.voyage.ShipEntity.class, server.getPlayerList().getPlayer(me).getBoundingBox().inflate(40))) {
                if (t > 120) s.setYRot(s.getYRot() + 3);
                var ahead = new net.minecraft.world.phys.Vec3(0, t < 70 ? 0.2 : 0, t < 70 ? 0 : 0.6).yRot(-s.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
                s.setPos(s.position().add(ahead));
            }
        });
        mc.options.hideGui = true;
        mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        mc.options.keyUp.setDown(t > 160 && t < 166);
        mc.options.keyJump.setDown(t == 180 || t == 181);
        if (t == 0) mc.player.setXRot(25);
        if (t >= 30 && (t % 10 == 0 || t > 180 && t < 196)) {
            var near = mc.level.getEntitiesOfClass(dev.primordia.neoforge.voyage.ShipEntity.class, mc.player.getBoundingBox().inflate(40));
            if (!near.isEmpty()) {
                var s = near.get(0);
                var at = mc.player.position().subtract(s.position()).yRot(s.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD);
                var sp = server.getPlayerList().getPlayer(me);
                com.mojang.logging.LogUtils.getLogger().info("Hull {}: on it at {} {} {}, stands {}, top {}, server {} off, health {}", t, String.format("%.2f", at.x), String.format("%.2f", at.y), String.format("%.2f", at.z), mc.player.onGround(),
                        String.format("%.2f", s.model().frame().high()), String.format("%.2f", sp.position().distanceTo(mc.player.position())), sp.getHealth());
            }
        }
        if (t == 39 || t == 65 || t == 110 || t == 155 || t == 184) shot(mc, "hull-" + t);
        if (t == 220) done(mc);
    }

    static void fly(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        if ("hull".equals(System.getProperty("primordia.shots"))) {
            hull(mc, server);
            return;
        }
        var me = mc.player.getUUID();
        var dart = dev.primordia.core.voyage.ship.ShipLayout.starter(dev.primordia.core.voyage.Hull.DART);
        var table = dev.primordia.core.voyage.ship.ShipLayout.decode("m1|Long Table|-,-|ward_shield|landing_gear=201,205;far_drive=210;gale_engine=111,311,221;twin_reactor=211;truss=112,312,113,213;tank=212;"
                + "wing=0134,413;hold=313;cabin=114,214,215;bay_door=314;hardpoint=115,315;cockpit=216;ward_shield=223;engine_station=224;fin=231;docking_collar=0144").orElseThrow();
        int part = tick < 300 ? 0 : 1, t = (tick - 60) % 240;
        if (tick < 60) return;
        if (t == 0) server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            p.stopRiding();
            server.overworld().setDayTime(2000);
            if (part == 0) {
                dev.primordia.neoforge.entity.NestBlock.hatch(p);
                dev.primordia.neoforge.form.Forms.set(p, java.util.Optional.of(wearing("mammoth_tusks", "mammoth_pelt", "mammoth_pillars")));
                dev.primordia.neoforge.stage.Stages.markCompleted(p, dev.primordia.core.stage.Stage.CIVILIZATION);
            }
            var at = p.serverLevel().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, p.blockPosition()).above(40);
            p.teleportTo(at.getX(), at.getY(), at.getZ());
            p.startRiding(dev.primordia.neoforge.voyage.ShipTools.forTestsShip(p, server.overworld(), at, part == 0 ? dart : table), true);
            // Someone in the seat behind, who must not be all the pilot sees.
            var mate = net.minecraft.world.entity.EntityType.VINDICATOR.create(p.serverLevel());
            mate.moveTo(at.getX(), at.getY(), at.getZ());
            mate.setNoAi(true);
            p.serverLevel().addFreshEntity(mate);
            com.mojang.logging.LogUtils.getLogger().info("Shots: a mate aboard {}", mate.startRiding(p.getVehicle(), true));
        });
        mc.options.hideGui = mc.options.getCameraType() != net.minecraft.client.CameraType.THIRD_PERSON_BACK;
        aboard = mc.player.getVehicle() instanceof dev.primordia.neoforge.voyage.ShipEntity;
        mc.options.keyUp.setDown(aboard && t > 30);
        if (t == 30) {
            com.mojang.logging.LogUtils.getLogger().info("Shots: aboard {} helm {}", aboard, aboard && ((dev.primordia.neoforge.voyage.ShipEntity) mc.player.getVehicle()).getControllingPassenger() == mc.player);
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            mc.player.setXRot(8);
        }
        if ("smooth".equals(System.getProperty("primordia.shots"))) {
            if (t == 200) {
                told();
                mc.stop();
            }
            return;
        }
        // Places to show, which a fresh world has none of.
        var me0 = mc.player.position();
        java.util.function.BiFunction<double[], dev.primordia.core.voyage.ship.Places.Kind, dev.primordia.core.voyage.ship.Places.Poi> poi =
                (d, k) -> new dev.primordia.core.voyage.ship.Places.Poi(k, k == dev.primordia.core.voyage.ship.Places.Kind.CITY ? "Brackwater" : "", me0.x + d[0], 64, me0.z + d[1]);
        RideClient.charted(new dev.primordia.neoforge.voyage.VoyagePayloads.Charted(mc.level.dimension().location(), java.util.List.of(poi.apply(new double[]{40, 90}, dev.primordia.core.voyage.ship.Places.Kind.PAD),
                poi.apply(new double[]{-300, 20}, dev.primordia.core.voyage.ship.Places.Kind.NEST), poi.apply(new double[]{100, 900}, dev.primordia.core.voyage.ship.Places.Kind.CITY), poi.apply(new double[]{1500, -900}, dev.primordia.core.voyage.ship.Places.Kind.CAMP))));
        boolean turns = t > 70 && t < 101 || t > 150 && t < 181;
        if (turns) mc.player.turn(4 / 0.15, 0);
        String to = part == 0 ? "small" : "long";
        if (t == 69) shot(mc, "fly-" + (part * 6 + 1) + "-cockpit-" + to);
        if (t == 95) shot(mc, "fly-" + (part * 6 + 2) + "-cockpit-turn-" + to);
        if (t == 102) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        // A Corsair ahead, hit twice, for the panel that says how it is doing: its shield up on the first ship, down on the second.
        if (t == 138 || t == 147) server.execute(() -> {
            var p = server.getPlayerList().getPlayer(me);
            if (!(p.getVehicle() instanceof dev.primordia.neoforge.voyage.ShipEntity s)) return;
            var near = p.serverLevel().getEntitiesOfClass(dev.primordia.neoforge.voyage.Voids.CorsairEntity.class, s.getBoundingBox().inflate(90));
            var foe = near.isEmpty() ? dev.primordia.neoforge.voyage.Voids.forTestsCorsair(p.serverLevel(), net.minecraft.core.BlockPos.containing(s.position().add(p.getLookAngle().scale(34)))) : near.get(0);
            foe.invulnerableTime = 0;
            dev.primordia.neoforge.voyage.Strikes.forTestsHit(p, s, foe, part == 0 ? 8 : 60);
        });
        if (t == 149) shot(mc, "fly-" + (part * 6 + 3) + "-behind-" + to);
        if (t == 175) shot(mc, "fly-" + (part * 6 + 4) + "-behind-turn-" + to);
        if (t == 178) server.execute(() -> server.overworld().getEntitiesOfClass(dev.primordia.neoforge.voyage.Voids.CorsairEntity.class, server.getPlayerList().getPlayer(me).getBoundingBox().inflate(200)).forEach(net.minecraft.world.entity.Entity::discard));
        if (t == 182) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        if (t == 200) shot(mc, "fly-" + (part * 6 + 5) + "-front-" + to);
        if (t == 202) mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        if (t > 202 && t < 220) mc.player.turn(-7 / 0.15, 0);
        if (t == 206) mc.player.setXRot(35);
        if (t == 212) shot(mc, "fly-" + (part * 6 + 6) + "-dash-" + to);
        // The last ship is beaten: crippled, smoking, with the line that says so.
        if (part == 1 && t == 213) server.execute(() -> server.getPlayerList().getPlayer(me).getVehicle().kill());
        if (part == 1 && t > 213) {
            mc.options.hideGui = false;
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        }
        if (part == 1 && t == 237) shot(mc, "fly-13-crippled");
        if (part == 1 && t == 239) done(mc);
    }

    /** The way a player does it: the command, a click on the ship, the keys. What each step comes to goes in the log. */
    static void goAboard(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var log = com.mojang.logging.LogUtils.getLogger();
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
        Runnable say = () -> log.info("ABOARD {} client: stage {} vehicle {} pilot {} at {} in {} screen {} | server: stage {} vehicle {} pilot {} at {}", tick,
                dev.primordia.neoforge.form.Forms.get(mc.player).stage(), mc.player.getVehicle(), mc.player.getVehicle() != null && mc.player.getVehicle().getControllingPassenger() == mc.player, mc.player.position(), mc.level.dimension().location(), mc.screen,
                dev.primordia.neoforge.form.Forms.get(sp).stage(), sp.getVehicle(), sp.getVehicle() != null && sp.getVehicle().getControllingPassenger() == sp, sp.position());
        switch (tick) {
            case 40 -> c.sendCommand("primordia space ready");
            case 140 -> {
                say.run();
                var pad = net.minecraft.core.BlockPos.betweenClosedStream(mc.player.blockPosition().offset(-12, -4, -12), mc.player.blockPosition().offset(12, 6, 12)).filter(b -> mc.level.getBlockState(b).is(dev.primordia.neoforge.voyage.Voyage.LAUNCH_PAD.get())).findFirst().orElseThrow().immutable();
                net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.Board(pad));
            }
            case 160 -> say.run();
            case 161 -> mc.options.keyJump.setDown(true);
            case 200 -> { say.run(); mc.options.keyJump.setDown(false); }
            case 201, 420 -> net.minecraft.client.KeyMapping.click(dev.primordia.neoforge.client.ShipPowerClient.INSIDE.getKey());
            case 260 -> { say.run(); shot(mc, "aboard-1"); }
            case 270 -> { if (mc.level.dimension().location().getPath().equals("aboard")) mc.stop(); }
            // Not in: leave the world's ideas behind, as a player who joins again does.
            case 280 -> server.execute(() -> dev.primordia.neoforge.form.Forms.sync(sp));
            case 300 -> mc.options.keyJump.setDown(true);
            case 400 -> { say.run(); mc.options.keyJump.setDown(false); c.sendCommand("primordia space chart"); }
            case 410 -> { say.run(); mc.setScreen(null); }
            case 480 -> { say.run(); shot(mc, "aboard-2"); }
            case 490 -> mc.stop();
            default -> {}
        }
    }

    /** How far the player saw before the colony pictures. */
    private static int colonyFar;

    static void colony(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        final String hush = "primordia:hush";
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        // A colony of a made-up town, with every building on its plots and two rows of life in its land.
        java.util.UUID town = new java.util.UUID(7, 7);
        for (int l = 0; l < 4; l++) {
            int level = l;
            if (tick == 200 + l * 160) server.execute(() -> dev.primordia.neoforge.voyage.Climates.forTestsLevel(server, hush, level));
            if (tick == 350 + l * 160) shot(mc, "colony-t" + l);
        }
        switch (tick) {
            case 20 -> {
                mc.options.hideGui = true;
                colonyFar = mc.options.renderDistance().get();
                mc.options.renderDistance().set(8);
                c.sendCommand("gamemode spectator");
                c.sendCommand("execute in primordia:hush run time set 6000");
                server.execute(() -> {
                    var level = server.getLevel(net.minecraft.resources.ResourceKey.create(Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(hush)));
                    var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
                    if (level == null || sp == null) return;
                    level.getChunk(3, 3);
                    int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 56, 56);
                    sp.teleportTo(level, 56, y + 14, 56, 135, 18);
                });
            }
            case 860 -> server.execute(() -> {
                var B = dev.primordia.core.civ.TownBuilding.HOUSE;
                var plots = dev.primordia.core.civ.CityPlan.plots(dev.primordia.core.voyage.ColonyRules.RINGS);
                var kinds = java.util.List.of(B, dev.primordia.core.civ.TownBuilding.WORKSHOP, dev.primordia.core.civ.TownBuilding.TEMPLE, B,
                        dev.primordia.core.civ.TownBuilding.WATCHTOWER, dev.primordia.core.civ.TownBuilding.MARKET, dev.primordia.core.civ.TownBuilding.GRANARY);
                java.util.List<dev.primordia.core.civ.TownBuilding.Placed> built = new java.util.ArrayList<>();
                for (int i = 0; i < kinds.size(); i++) built.add(new dev.primordia.core.civ.TownBuilding.Placed(kinds.get(i), plots.get(i), new java.util.UUID(1, i), i < 6));
                int[] vent = dev.primordia.neoforge.voyage.Climates.vents(server, hush).get(0);
                var o = dev.primordia.core.voyage.Outpost.found(town, hush, hush, vent[0] + 14, 80, vent[1], 0).withBuildings(built).worked(5, 0).withSells("primordia:selke");
                dev.primordia.neoforge.voyage.Voyage.Data.get(server).putOutpost(o);
                java.util.Map<dev.primordia.core.voyage.FoodWeb.Size, java.util.List<dev.primordia.core.voyage.FoodWeb.Count>> plants = new java.util.EnumMap<>(dev.primordia.core.voyage.FoodWeb.Size.class);
                plants.put(dev.primordia.core.voyage.FoodWeb.Size.SMALL, java.util.List.of(life("Poppy", 9), life("Cornflower", 12)));
                plants.put(dev.primordia.core.voyage.FoodWeb.Size.BUSH, java.util.List.of(life("Azalea", 8), life("Rose Bush", 8)));
                plants.put(dev.primordia.core.voyage.FoodWeb.Size.TREE, java.util.List.of(life("Oak", 10), life("Birch", 8)));
                dev.primordia.neoforge.voyage.Climates.forTestsForget(server, hush);
                dev.primordia.neoforge.voyage.Climates.forTestsCensus(server, o, new dev.primordia.core.voyage.FoodWeb.Census(plants,
                        java.util.List.of(life("Cow", 5), life("Sheep", 4), life("Longneck", 6)), java.util.List.of(life("Wolf", 4)), 1, 0));
                for (var d : new dev.primordia.core.voyage.Climate.Device[]{dev.primordia.core.voyage.Climate.Device.AIR_PUMP, dev.primordia.core.voyage.Climate.Device.AIR_PUMP,
                        dev.primordia.core.voyage.Climate.Device.HEATER}) dev.primordia.neoforge.voyage.Climates.forTestsDevice(server, hush, d);
                dev.primordia.neoforge.voyage.Climates.forTestsSet(server, hush, 34, 46, 0);
                dev.primordia.neoforge.voyage.Empires.stored(server, town, hush);
                dev.primordia.neoforge.voyage.Empires.forTestsAgeStore(server, town, hush, 3);
                var tag = dev.primordia.neoforge.voyage.ColonyDesk.screen(server, o);
                var kept = new net.minecraft.nbt.CompoundTag(); // a sanctuary's board, to see the last tab
                kept.putBoolean("Here", true);
                kept.putBoolean("Lead", true);
                kept.putInt("Pays", 400);
                kept.putInt("Counted", 10);
                var board = new net.minecraft.nbt.ListTag();
                for (String kind : new String[]{"Pig", "Longneck", "Sheep", "Marsh Strider", "Rabbit", "Ember Runner", "Ocelot", "Hush Drifter", "Frog", "Chicken", "Cow", "Verdant Grazer"}) {
                    var e = new net.minecraft.nbt.CompoundTag();
                    e.putString("Name", kind);
                    e.putInt("Of", 5);
                    e.putInt("N", 1 + kind.length() % 4);
                    board.add(e);
                }
                kept.put("Kinds", board);
                tag.put("Sanctuary", kept);
                mc.execute(() -> mc.setScreen(new ColonySceneScreen(tag)));
            });
            case 900 -> shot(mc, "colony-screen-colony");
            case 905 -> { if (mc.screen instanceof ColonySceneScreen s) s.show("spice"); }
            case 915 -> shot(mc, "colony-screen-spice");
            case 920 -> { if (mc.screen instanceof ColonySceneScreen s) mc.setScreen(new ColonyScreen(s.data, ColonyScreen.PLANET)); }
            case 930 -> shot(mc, "colony-screen-planet");
            case 935 -> { if (mc.screen instanceof ColonyScreen s) s.showSanctuary(); }
            case 960 -> shot(mc, "colony-screen-sanctuary");
            case 965 -> { if (mc.screen instanceof ColonyScreen s) s.showCargo(); }
            case 990 -> shot(mc, "colony-screen-cargo");
            // Its two line-ups, on the ground under the camera. In spectator nobody but the line-up is there.
            case 995 -> ColonySoldiersScreen.open(posted(mc));
            case 1055 -> shot(mc, "colony-soldiers");
            case 1060 -> ColonyVehiclesScreen.open(posted(mc));
            case 1120 -> shot(mc, "colony-vehicles");
            case 1130 -> { // all as it was, and home: the release parts after this one want the open world
                mc.setScreen(null);
                mc.options.renderDistance().set(colonyFar);
                server.execute(() -> {
                    dev.primordia.neoforge.voyage.Outposts.forTestsForget(server, town);
                    dev.primordia.neoforge.voyage.Climates.forTestsForget(server, hush);
                });
                c.sendCommand("execute in minecraft:overworld run tp @s 0.5 -60 0.5");
                c.sendCommand("gamemode creative");
            }
            case 1230 -> done(mc);
            default -> {}
        }
    }

    /** Made-up data for a colony with three kinds of soldiers and three designs, its Outpost under the player. */
    private static net.minecraft.nbt.CompoundTag posted(Minecraft mc) {
        var t = new net.minecraft.nbt.CompoundTag();
        t.putLong("Pos", CampView.ground().asLong());
        t.putString("Planet", "Hush");
        t.putInt("Defence", 2);
        t.putInt("Turret", 1);
        var men = new net.minecraft.nbt.CompoundTag();
        var here = new net.minecraft.nbt.ListTag();
        var home = new net.minecraft.nbt.ListTag();
        var troops = dev.primordia.core.civ.war.Troop.all();
        for (int i = 0; i < 4; i++) for (boolean at : new boolean[]{true, false}) {
            if (at && i == 3) continue;
            var troop = troops.get(i * troops.size() / 4);
            var row = new net.minecraft.nbt.CompoundTag();
            row.putUUID("Id", new java.util.UUID(at ? 3 : 4, i));
            row.putString("Troop", troop.id());
            row.putInt("Tier", troop.tier());
            row.putInt("N", at ? 4 - i : 6);
            row.putInt("Hurt", at && i == 1 ? 1 : 0);
            (at ? here : home).add(row);
        }
        men.put("Here", here);
        men.put("Garrison", home);
        men.putInt("Colour", 0x3F6FD8);
        men.putInt("Food", 40);
        men.putInt("Room", 64);
        men.putInt("Eats", 27);
        men.putInt("Grows", 12);
        men.putBoolean("May", true);
        t.put("Soldiers", men);
        var cars = new net.minecraft.nbt.CompoundTag();
        cars.putBoolean("Works", true);
        cars.putBoolean("May", true);
        cars.putInt("Money", 900);
        var designs = new net.minecraft.nbt.ListTag();
        for (var kind : dev.primordia.core.civ.rival.RoadParties.Kind.values()) {
            var d = dev.primordia.core.civ.rival.RoadParties.design(kind);
            var row = new net.minecraft.nbt.CompoundTag();
            row.putUUID("Id", new java.util.UUID(5, kind.ordinal()));
            row.putString("Name", d.name());
            row.putString("Design", d.encode());
            row.putBoolean("Armed", dev.primordia.core.civ.vehicle.VehicleRules.armed(d));
            row.putInt("Brings", 2);
            row.putInt("Price", 120);
            var iron = new net.minecraft.nbt.CompoundTag();
            iron.putString("Item", "iron ingot");
            iron.putInt("N", 24);
            iron.putInt("Have", 72);
            var cost = new net.minecraft.nbt.ListTag();
            cost.add(iron);
            row.put("Cost", cost);
            designs.add(row);
        }
        cars.put("Designs", designs);
        cars.put("Here", new net.minecraft.nbt.ListTag());
        t.put("Vehicles", cars);
        return t;
    }

    /** The belt as a Dart's, a Hauler's and an Ark's crew see it, one above the other on a plain sky: no world is open here. */
    private static final class BeltShot extends net.minecraft.client.gui.screens.Screen {
        BeltShot() {
            super(net.minecraft.network.chat.Component.empty());
        }

        @Override
        public void render(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.fillGradient(0, 0, width, height, 0xFF20304C, 0xFF6A88A0);
            var P = dev.primordia.core.voyage.ShipPart.of(dev.primordia.core.voyage.ShipPart.Slot.BELT);
            var hulls = dev.primordia.core.voyage.Hull.values();
            for (int i = 0; i < hulls.length; i++) {
                var d = dev.primordia.core.voyage.ship.ShipLayout.starter(hulls[i]);
                int slots = dev.primordia.core.voyage.ship.ShipStats.of(d).belt();
                for (int k = 0; k < P.size() && d.belt().size() < slots; k++) d = d.with(P.get(k));
                g.pose().pushPose();
                g.pose().translate(0, -i * 40, 0);
                BeltClient.draw(g, d, i, java.util.Map.of(d.belt().get(2), 0.6f), i == 2 ? 80 : 245, 300, i != 1, i * 6, 27, 0x368CA0);
                g.pose().popPose();
            }
        }
    }

    private static net.minecraft.nbt.CompoundTag devSpecimens() {
        var t = new net.minecraft.nbt.CompoundTag();
        var aboard = new net.minecraft.nbt.ListTag();
        var stored = new net.minecraft.nbt.ListTag();
        for (String[] s : new String[][]{{"Pig", "3", ""}, {"Mossback", "6", "mine"}}) {
            var c = new net.minecraft.nbt.CompoundTag();
            c.putUUID("Id", java.util.UUID.randomUUID());
            c.putString("Name", s[0]);
            c.putInt("Slots", Integer.parseInt(s[1]));
            c.putBoolean("Mine", !s[2].isEmpty());
            aboard.add(c);
        }
        for (String n : new String[]{"Thistle", "Burr", "Old Long-tooth"}) {
            var c = new net.minecraft.nbt.CompoundTag();
            c.putUUID("Id", java.util.UUID.randomUUID());
            c.putString("Name", n);
            stored.add(c);
        }
        t.put("Aboard", aboard);
        t.put("Stored", stored);
        t.putInt("Used", 12);
        t.putInt("Slots", 27);
        return t;
    }

    /** The steps of {@link #galaxy} that are pictures of the map and not of something under way. */
    private static final java.util.Set<Integer> GALAXY_SHOTS = java.util.Set.of(100, 125, 150, 270, 300, 325, 430, 465, 490);
    private static int galaxyWaited;
    /** The release's look begins with the map, at the title screen, and then opens its world. */
    /** {@code SHOT_PARTS} leaves the galaxy map out. */
    private static boolean galaxyDone = System.getenv("SHOT_PARTS") != null;
    private static int guiScaleBefore;

    static void galaxy(Minecraft mc) {
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (tick < 0 && !(mc.screen instanceof TitleScreen)) return;
        if (tick == 39) {
            guiScaleBefore = mc.options.guiScale().get();
            mc.getWindow().setWindowed(1708, 960);
        }
        // A picture waits until all that is in it has been painted.
        if (mc.screen instanceof GalaxyMapScreen s && !s.devReady() && GALAXY_SHOTS.contains(tick + 1) && galaxyWaited++ < 1200) return;
        switch (++tick) {
            case 40 -> {
                mc.options.guiScale().set(4);
                mc.resizeDisplay();
                dev.primordia.neoforge.voyage.Galaxies.devContent();
                mc.setScreen(new GalaxyMapScreen(dev.primordia.neoforge.voyage.Galaxies.devChart(false)));
            }
            case 100 -> shot(mc, "galaxy-1-home-system");
            case 105 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devShow(false, 2, 70); }
            case 125 -> shot(mc, "galaxy-2-stars");
            case 130 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devShow(false, 0, 1e9); }
            case 150 -> shot(mc, "galaxy-3-whole");
            // A hop, as the server answers one: the ship flies to the new star.
            case 155 -> { if (mc.screen instanceof GalaxyMapScreen s) s.refresh(dev.primordia.neoforge.voyage.Galaxies.devChart(true)); }
            case 180 -> shot(mc, "galaxy-4-in-flight");
            case 270 -> shot(mc, "galaxy-5-in-orbit");
            case 275 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devShow(true, 3, 0); }
            case 280 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devTurn(0.6, 1); }
            case 300 -> shot(mc, "galaxy-6-second-neighbour");
            case 305 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devShow(true, 0, 0); }
            case 325 -> shot(mc, "galaxy-7-kiln");
            case 330 -> mc.setScreen(new GalaxyMapScreen(dev.primordia.neoforge.voyage.Galaxies.devChart(false)));
            case 370 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devDive(); }
            case 381 -> shot(mc, "galaxy-8-dive");
            // Whose space is whose, and who is out there.
            case 385 -> mc.setScreen(new GalaxyMapScreen(dev.primordia.neoforge.voyage.Galaxies.devChart(true)));
            case 388 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devShow(false, dev.primordia.neoforge.voyage.Galaxies.devLast(), 60); }
            case 430 -> shot(mc, "empires-0-hail-button");
            case 431 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devShow(false, 0, 1e9); }
            case 465 -> shot(mc, "empires-1-territory");
            case 466 -> { if (mc.screen instanceof GalaxyMapScreen s) { s.devShow(false, 2, 70); s.devEmpires(3); } }
            case 490 -> shot(mc, "empires-2-list");
            case 491 -> { if (mc.screen instanceof GalaxyMapScreen s) s.devCrossing(); }
            case 494 -> shot(mc, "galaxy-9-crossing");
            case 495 -> mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("scholar"), null));
            case 510 -> shot(mc, "empires-3-hail-trade");

            case 520 -> shot(mc, "empires-4-hail-jobs");
            case 522 -> { if (mc.screen instanceof HailScreen s) s.devTab(2); }
            case 530 -> shot(mc, "empires-5-hail-relations");
            case 532 -> mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("warlike"), null));
            case 545 -> shot(mc, "empires-6-hail-warlike");
            case 550 -> mc.setScreen(new MoneyScreen(MoneyScreen.devScreen(), null, false));
            case 560 -> shot(mc, "money-1-purse");
            case 562 -> mc.setScreen(new MoneyScreen(MoneyScreen.devScreen(), null, true));
            case 572 -> shot(mc, "money-2-town-fund");
            // The speaker in each mood, and a question answered.
            case 576 -> mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("envoy", "pleased", 62), null));
            case 582 -> shot(mc, "empires-7-talk-pleased");
            case 583 -> mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("warden", "cold", -12), null));
            case 589 -> shot(mc, "empires-8-talk-cold");
            case 590 -> mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("warlike", "hostile", -70), null));
            case 596 -> shot(mc, "empires-9-talk-hostile");
            case 597 -> mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("minstrel", "afraid", -20), null));
            case 603 -> shot(mc, "empires-10-talk-afraid");
            case 604 -> {
                mc.setScreen(new HailScreen(dev.primordia.neoforge.voyage.EmpireHails.devScreen("scholar", "warm", 40), null));
                if (mc.screen instanceof HailScreen s) s.devTab(4);
            }
            case 610 -> shot(mc, "empires-11-talk-ask");
            case 615 -> { if (!StarShots.run(mc)) tick--; } // the card for a star, all of it
            // War or peace with the Gloam, in a wide window and in the smallest.
            case 616 -> {
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                mc.setScreen(new WarPeaceScreen(dev.primordia.neoforge.voyage.GloamPeace.devScreen(false), null, null));
            }
            case 625 -> shot(mc, "peace-1-war-wide");
            case 626 -> mc.setScreen(new WarPeaceScreen(dev.primordia.neoforge.voyage.GloamPeace.devScreen(true), null, null));
            case 632 -> shot(mc, "peace-2-peace-wide");
            case 633 -> {
                mc.options.guiScale().set(4);
                mc.resizeDisplay();
                mc.setScreen(new WarPeaceScreen(dev.primordia.neoforge.voyage.GloamPeace.devScreen(false), null, null));
            }
            case 640 -> shot(mc, "peace-3-war-small");
            case 641 -> mc.setScreen(new WarPeaceScreen(dev.primordia.neoforge.voyage.GloamPeace.devScreen(true), null, null));
            case 647 -> shot(mc, "peace-4-peace-small");
            case 650 -> mc.setScreen(new TitleScreen());
            case 665 -> {
                if (!RELEASE) {
                    mc.stop();
                    return;
                }
                mc.options.guiScale().set(guiScaleBefore);
                mc.getWindow().setWindowed(854, 480);
                mc.resizeDisplay();
                galaxyDone = true;
                tick = -1;
            }
            default -> {}
        }
    }

    static void deeds(Minecraft mc) {
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (tick < 0 && !(mc.screen instanceof TitleScreen)) return;
        switch (++tick) {
            case 40 -> {
                dev.primordia.neoforge.voyage.Galaxies.devContent();
                var path = dev.primordia.core.lineage.Path.MIDDLE;
                var counts = new java.util.ArrayList<>(java.util.Collections.nCopies(dev.primordia.core.voyage.Badges.ALL.size(), 0));
                int[] some = {31, 4, 6, 1, 12, 1, 2, 1, 0, 0, 2, 3, 0, 44, 3, 0, 5, 0, 1, 0, 2, 0, 7, 13};
                for (int i = 0; i < some.length; i++) counts.set(i, some[i]);
                ShipClient.deedPage(new dev.primordia.core.journal.DeedPage("scholar",
                        java.util.List.of(path, dev.primordia.core.lineage.Path.PEACEFUL, path, path), true, 24, counts, java.util.List.of()));
                var snap = dev.primordia.core.journal.JournalPages.snapshot(dev.primordia.core.journal.Journal.EMPTY, 900, java.util.Map.of(), java.util.List.of(), java.util.Set.of())
                        .withStage(dev.primordia.core.stage.Stage.VOYAGE, dev.primordia.core.journal.JournalPages.YouCard.NONE);
                mc.setScreen(new JournalScreen(snap));
                if (mc.screen instanceof JournalScreen s) s.devShow(0);
            }
            case 70 -> shot(mc, "deeds-1-philosophy");
            case 75 -> { if (mc.screen instanceof JournalScreen s) s.devShow(1); }
            case 95 -> shot(mc, "deeds-2-badge");
            case 100 -> mc.setScreen(new GalaxyMapScreen(dev.primordia.neoforge.voyage.Galaxies.devChart(false)));
            case 160 -> shot(mc, "deeds-3-map");
            case 170 -> mc.stop();
            default -> {}
        }
    }

    /** How long each view of the Deep is up: its planets and its backdrop are made on other threads first. */
    private static final int DEEP_TICKS = 70;

    static void deep(Minecraft mc) {
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (tick < 0 && !(mc.screen instanceof TitleScreen)) return;
        ++tick;
        if (tick == 40) dev.primordia.neoforge.voyage.Galaxies.devContent();
        if (tick < 60) return;
        int n = (tick - 60) / DEEP_TICKS;
        if (n < DeepShot.NAMES.size()) {
            if ((tick - 60) % DEEP_TICKS == 0) mc.setScreen(new DeepShot(n));
            if ((tick - 60) % DEEP_TICKS == DEEP_TICKS - 8) shot(mc, "deep-" + (n + 1) + "-" + DeepShot.NAMES.get(n));
            return;
        }
        switch (tick - 60 - DEEP_TICKS * n + 1000 * (n - DeepShot.NAMES.size())) {
            case 0 -> mc.setScreen(new GalaxyMapScreen(dev.primordia.neoforge.voyage.Galaxies.devChart(false)));
            case 1020 -> shot(mc, "deep-" + (n) + "-map");
            case 1025 -> mc.setScreen(new TitleScreen());
            case 2010 -> mc.stop();
            default -> {}
        }
    }

    static int menuStep = -1;

    static void menus(Minecraft mc) {
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.setScreen(new TitleScreen());
            return;
        }
        if (menuStep < 0 && !(mc.screen instanceof TitleScreen)) return;
        menuStep++;
        var title = new TitleScreen();
        switch (menuStep) {
            case 20 -> mc.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(title, mc.options));
            case 50 -> shot(mc, "menu-options");
            case 55 -> mc.setScreen(new net.minecraft.client.gui.screens.options.VideoSettingsScreen(title, mc, mc.options));
            case 85 -> shot(mc, "menu-video");
            case 90 -> {
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("primordia-menus",
                        new LevelSettings("Primordia Menus", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(20261217L, false, false),
                        ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                        null);
            }
            default -> {}
        }
        if (menuStep < 91) return;
        if (menuStep < 1000) {
            // In the world: wait for the player, then step from there.
            if (mc.player == null) {
                menuStep = 91;
                return;
            }
            if (menuStep < 200) menuStep = 200;
            switch (menuStep) {
                case 240 -> mc.player.connection.sendCommand("primordia skip ready_tribe");
                case 300 -> mc.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true));
                case 330 -> shot(mc, "menu-pause");
                case 335 -> mc.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(new net.minecraft.client.gui.screens.PauseScreen(true), mc.options));
                case 365 -> shot(mc, "menu-options-ingame");
                case 370 -> {
                    mc.level.disconnect();
                    mc.disconnect();
                    mc.setScreen(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(title));
                    menuStep = 1000;
                }
                default -> {}
            }
            return;
        }
        switch (menuStep) {
            case 1060 -> shot(mc, "menu-worlds");
            case 1065 -> {
                mc.options.guiScale().set(1);
                mc.resizeDisplay();
            }
            case 1090 -> shot(mc, "menu-worlds-gui-scale-1");
            case 1095 -> mc.setScreen(new net.minecraft.client.gui.screens.options.OptionsScreen(title, mc.options));
            case 1120 -> shot(mc, "menu-options-gui-scale-1");
            case 1130 -> mc.stop();
            default -> {}
        }
    }

    /** Puts the mouse at a spot of the window, as shares of its width and height, without a real one. */
    static void point(Minecraft mc, double x, double y) {
        net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(net.minecraft.client.MouseHandler.class, mc.mouseHandler, x * mc.getWindow().getScreenWidth(), "xpos");
        net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(net.minecraft.client.MouseHandler.class, mc.mouseHandler, y * mc.getWindow().getScreenHeight(), "ypos");
    }

    private static void plants(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        String[] looks = {"Glow woods", "Violet steppe", "Painted savanna"};
        for (int i = 0; i < looks.length; i++) {
            int n = i;
            if (tick == 20 + i * 400) server.execute(() -> {
                var rolled = dev.primordia.core.planetgen.PlanetRoller.ofLook(dev.primordia.core.planetgen.PlanetRoller.lookIndex(looks[n]), 5);
                var level = dev.primordia.neoforge.worldgen.RuntimePlanets.make(server, rolled.recipe(new dev.primordia.core.galaxy.PlanetId("plants", n), looks[n], dev.primordia.core.galaxy.PlanetFamily.BARREN));
                var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
                level.getChunk(0, 0); // until it is made its height is the bottom of the world
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
                sp.teleportTo(level, 0.5, y + 4, 0.5, 180, 12);
                plantRow(level, new net.minecraft.core.BlockPos(-8, y, -9));
            });
            if (tick == 60 + i * 400) {
                mc.options.hideGui = true;
                mc.options.renderDistance().set(10);
                c.sendCommand("gamemode spectator");
                c.sendCommand("time set 6000");
            }
            if (tick == 380 + i * 400) shot(mc, "plants-" + (i + 1));
            if (tick == 390 + i * 400) {
                c.sendCommand("tp @s ~ ~8 ~ 0 14");
            }
            if (tick == 410 + i * 400) shot(mc, "plants-" + (i + 1) + "-land");
        }
        if (tick == 1230) server.execute(() -> {
            var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
            sp.teleportTo(server.overworld(), 0.5, -56, 0.5, 180, 12);
            plantRow(server.overworld(), new net.minecraft.core.BlockPos(-8, -60, -9));
        });
        if (tick == 1330) shot(mc, "plants-4-home");
        if (tick == 1350) mc.stop();
    }

    /** Every kind of leaf, then moss, a moss carpet and grass, on a floor of their own. */
    private static void plantRow(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos at) {
        var b = java.util.List.of(net.minecraft.world.level.block.Blocks.OAK_LEAVES, net.minecraft.world.level.block.Blocks.SPRUCE_LEAVES, net.minecraft.world.level.block.Blocks.BIRCH_LEAVES,
                net.minecraft.world.level.block.Blocks.AZALEA_LEAVES, net.minecraft.world.level.block.Blocks.FLOWERING_AZALEA_LEAVES, net.minecraft.world.level.block.Blocks.CHERRY_LEAVES,
                net.minecraft.world.level.block.Blocks.MOSS_BLOCK, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
        for (int i = 0; i < b.size(); i++) for (int x = 0; x < 2; x++) for (int up = 0; up < 2; up++) {
            var state = b.get(i).defaultBlockState();
            if (state.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) state = state.setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
            level.setBlockAndUpdate(at.offset(i * 2 + x, up, 0), state);
            if (up == 0) level.setBlockAndUpdate(at.offset(i * 2 + x, -1, 2), net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState());
            if (up == 0) level.setBlockAndUpdate(at.offset(i * 2 + x, 0, 2), (i % 2 == 0 ? net.minecraft.world.level.block.Blocks.MOSS_CARPET : net.minecraft.world.level.block.Blocks.SHORT_GRASS).defaultBlockState());
        }
    }

    static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> {});
    }

    /**
     * {@code -Pshots=goods}: the 0.17 blocks in a row (Barter Stump with a lot and price on it, Feast Cake with a
     * slice gone, Feeding Trough, Scent Post, Species Banner) and the new items in the hotbar; two shots, then quits.
     */
    static void goods(Minecraft mc, net.minecraft.client.multiplayer.ClientPacketListener c) {
        switch (tick) {
            case 40 -> {
                c.sendCommand("time set 6000");
                c.sendCommand("tp @s 0 -60 0 180 0");
                c.sendCommand("kill @e[type=!player]");
                c.sendCommand("setblock -4 -60 -4 primordia:barter_stump");
                c.sendCommand("setblock -2 -60 -4 primordia:feast_cake[bites=1]");
                c.sendCommand("setblock 0 -60 -4 primordia:feeding_trough");
                c.sendCommand("setblock 2 -60 -4 primordia:scent_post");
                c.sendCommand("setblock 4 -60 -4 primordia:species_banner[facing=south]");
                c.sendCommand("clear @s");
                for (String item : java.util.List.of("gift_bundle", "call_horn", "hide_drum", "barter_stump", "feast_cake",
                        "feeding_trough", "scent_post", "species_banner"))
                    c.sendCommand("give @s primordia:" + item);
            }
            case 60 -> {
                var server = mc.getSingleplayerServer();
                if (server == null) return;
                server.execute(() -> {
                    var level = server.overworld();
                    if (level.getBlockEntity(new net.minecraft.core.BlockPos(-4, -60, -4)) instanceof dev.primordia.neoforge.goods.BarterStumpBlockEntity be) {
                        be.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COOKED_BEEF, 4));
                        be.setItem(1, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT));
                    }
                    if (level.getBlockEntity(new net.minecraft.core.BlockPos(0, -60, -4)) instanceof dev.primordia.neoforge.goods.FeedingTroughBlockEntity be)
                        be.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 8));
                });
                c.sendCommand("tp @s 0.5 -58.6 1.2 facing 0.5 -59.6 -4");
            }
            case 140 -> shot(mc, "goods-1-blocks");
            case 150 -> {
                mc.options.hideGui = true;
                c.sendCommand("tp @s -3.0 -59.2 -2.2 facing -3.5 -59.8 -4");
            }
            case 210 -> shot(mc, "goods-2-stump-and-cake");
            case 220 -> mc.stop();
            default -> { }
        }
    }
}
