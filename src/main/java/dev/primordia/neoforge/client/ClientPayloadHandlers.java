package dev.primordia.neoforge.client;

import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.client.editor.EditorScreen;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.OpenEditorPayload;
import dev.primordia.neoforge.network.SyncEvolutionPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashSet;

/**
 * Client-side handlers for server → client payloads. Only ever called on the client: the common
 * registration wraps each call in a lambda, so a dedicated server never loads this class.
 */
public final class ClientPayloadHandlers {
    private ClientPayloadHandlers() {}

    public static void syncContent(dev.primordia.neoforge.network.SyncContentPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            // In single-player the integrated server already filled the shared registries; skip the copy.
            if (Minecraft.getInstance().hasSingleplayerServer()) return;
            dev.primordia.neoforge.content.ContentPipeline.INSTANCE.acceptSync(msg);
        });
    }

    /** A creature design arrived: store it and show any creatures that were waiting for it. */
    public static void stance(dev.primordia.neoforge.network.StanceSyncPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.socialStance = msg.on());
    }

    /** The open Town Chest's page changed: the screen draws the new one from the next frame. */
    public static void townChestPanel(dev.primordia.neoforge.network.TownChestPanelPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player != null && player.containerMenu instanceof dev.primordia.neoforge.civ.TownChestMenu m) m.panel = msg.panel();
        });
    }

    /** A Primordia toast (util.Notify.toast): something earned or unlocked. */
    public static void toast(dev.primordia.neoforge.network.NotifyToastPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> dev.primordia.neoforge.client.ui.Toasts.handle(msg));
    }

    /** A list or status readout (util.Notify.Readout), on its own card instead of in chat. */
    public static void readout(dev.primordia.neoforge.network.ReadoutPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ReadoutScreen.open(msg));
    }

    /** A rival city's chief or market keeper talks, on its own screen with the speaker drawn. */
    public static void cityTalk(dev.primordia.neoforge.network.CityTalkPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> Turns.talk("talk", dev.primordia.neoforge.client.ui.Tidepool.tr("waits.talk", msg.title().getString()), CityTalkScreen.with(msg.entity()), () -> CityTalkScreen.open(msg)));
    }

    /** A line for the Journal's News page (util.Notify.news), on the action bar too when asked. */
    public static void news(dev.primordia.neoforge.network.NotifyNewsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ClientNews.add(msg.text(), net.minecraft.network.chat.Component.empty(), false);
            if (msg.bar()) net.minecraft.client.Minecraft.getInstance().gui.setOverlayMessage(msg.text(), false);
        });
    }

    public static void instinctPrompt(dev.primordia.neoforge.network.InstinctPromptPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> Hud.prompt(msg.id(), msg.text()));
    }

    public static void genomeDef(dev.primordia.neoforge.network.GenomeDefPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            dev.primordia.neoforge.species.ClientGenomes.put(msg.key(), msg.genome());
            var level = Minecraft.getInstance().level;
            if (level == null) return;
            for (var e : level.entitiesForRendering()) {
                if (e instanceof CreatureEntity c && c.genomeKey() == msg.key()) c.resolveClientGenome();
            }
        });
    }

    public static void farHerds(dev.primordia.neoforge.network.FarHerdsPayload msg) { dev.primordia.neoforge.client.ground.FarHerdsClient.accept(msg); }

    public static void battleBodies(dev.primordia.neoforge.network.BattleBodiesPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> BattleBodiesClient.accept(msg));
    }

    public static void blow(dev.primordia.neoforge.network.BlowPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            BlowsClient.accept(msg);
            MeleeDin.heard(msg);
        });
    }

    public static void teamInfo(dev.primordia.neoforge.network.TeamInfoPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> TeamScreen.accept(msg));
    }

    public static void syncEvolution(SyncEvolutionPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ClientState.complexityCap = msg.complexityCap();
            ClientState.set(msg.dna(), new HashSet<>(msg.unlocked()), msg.lifetimeDna(), msg.style(), msg.stage());
        });
    }

    public static void colosseum(dev.primordia.neoforge.network.ColosseumPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ColosseumScreen.open(msg));
    }

    public static void contest(dev.primordia.neoforge.network.ContestPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientContest.set(msg));
    }

    public static void tracks(dev.primordia.neoforge.network.TracksPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> TracksClient.set(msg));
    }

    public static void skills(dev.primordia.neoforge.network.SkillsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientSkills.set(msg.sheet()));
    }

    public static void weaponBook(dev.primordia.neoforge.network.WeaponBookPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientWeapons.set(msg));
    }

    public static void syncForm(dev.primordia.neoforge.network.SyncFormPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            ClientForms.set(msg.entityId(), msg.genome(), msg.downed(), msg.weapon(), msg.bearing());
            var self = Minecraft.getInstance().player;
            if (self != null && self.getId() == msg.entityId()) dev.primordia.neoforge.form.Forms.localDowned = msg.downed();
            // Keep the client's copy of the body too: hitbox, eye height and gliding are simulated here as well.
            var level = Minecraft.getInstance().level;
            if (level != null && level.getEntity(msg.entityId()) instanceof net.minecraft.world.entity.player.Player p) {
                p.setData(dev.primordia.neoforge.Primordia.FORM, p.getData(dev.primordia.neoforge.Primordia.FORM).withBody(msg.genome()).withStage(msg.stage())
                        .bornTo(dev.primordia.core.dwell.Dwelling.byId(msg.born())));
                // Spawnlings size their hitbox from their growth step; the client only needs the step.
                p.setData(dev.primordia.neoforge.Primordia.TIDE_POOL, dev.primordia.neoforge.tidepool.SpawnlingData.NONE
                        .withGrowth(dev.primordia.core.tidepool.TidePoolRules.growthFor(msg.tideStep())));
                p.refreshDimensions();
            }
        });
    }

    public static void openEditor(OpenEditorPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && msg.entityId() == mc.player.getId()) {
                if (mc.screen instanceof EditorScreen before) before.giveWay();
                ClientForms.self().ifPresent(f -> mc.setScreen(msg.chief() ? EditorScreen.forChief(mc.player, f.genome, msg.draft().orElse(f.genome))
                        : new EditorScreen(mc.player, f.genome, msg.draft().orElse(f.genome))));
                return;
            }
            if (mc.level != null && msg.draft().isPresent() && mc.level.getEntity(msg.entityId()) instanceof dev.primordia.neoforge.voyage.ShipEntity ship) {
                mc.setScreen(new EditorScreen(ship, msg.draft().get()));
                return;
            }
            if (mc.level != null && mc.level.getEntity(msg.entityId()) instanceof CreatureEntity creature
                    && creature.genome().isPresent()) {
                mc.setScreen(new EditorScreen(creature));
            }
        });
    }

    public static void openJobBody(dev.primordia.neoforge.network.JobBodyPayload.Open msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return;
            dev.primordia.core.tribe.JobBodies.Plan.byId(msg.plan()).ifPresent(plan -> {
                if (mc.screen instanceof EditorScreen before) before.giveWay();
                mc.setScreen(EditorScreen.forJob(mc.player, plan, msg.body(), msg.you()));
            });
        });
    }

    public static void syncSpawnling(dev.primordia.neoforge.network.SyncSpawnlingPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.spawnling = msg);
    }

    public static void spawnlingJoy(dev.primordia.neoforge.network.SpawnlingJoyPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> PoolJoys.on(msg));
    }

    public static void openHatchChoice(dev.primordia.neoforge.network.OpenHatchChoicePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> HatchChoiceScreen.open(msg));
    }

    public static void tribeHud(dev.primordia.neoforge.network.TribeHudPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.tribe = msg);
    }

    public static void tribeView(dev.primordia.neoforge.network.TribeViewPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientTribes.update(msg));
    }

    public static void heroPick(dev.primordia.neoforge.network.HeroPickPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> HeroPickScreen.got(msg));
    }

    public static void actRow(dev.primordia.neoforge.network.ActRowPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ActRowScreen.open(msg));
    }

    public static void kinPage(dev.primordia.neoforge.network.KinPagePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> KinScreen.got(msg));
    }

    public static void skillPage(dev.primordia.neoforge.network.SkillPagePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> SkillScreen.got(msg));
    }

    public static void hero(dev.primordia.neoforge.network.HeroPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> HeroScreen.got(msg));
    }

    public static void townPeople(dev.primordia.neoforge.network.TownPeoplePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.townPeople = msg);
    }

    public static void afterBattle(dev.primordia.neoforge.network.AfterBattlePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> WonField.open(msg));
    }

    public static void party(dev.primordia.neoforge.network.PartyPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> PartyScreen.got(msg));
    }

    public static void partyGoods(dev.primordia.neoforge.network.PartyGoodsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> PartyGoodsScreen.got(msg));
    }

    public static void cityTaken(dev.primordia.neoforge.network.CityTakenPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> Turns.talk("city", dev.primordia.neoforge.client.ui.Tidepool.tr("waits.city", msg.name()), false, () -> CityTakenScreen.open(msg)));
    }

    public static void recruits(dev.primordia.neoforge.network.RecruitsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> RecruitsScreen.got(msg));
    }

    public static void townCrews(dev.primordia.neoforge.network.TownCrewsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> TownLifeScreen.town = msg);
    }

    public static void campScene(dev.primordia.neoforge.network.CampScenePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> CampScreen.scene = msg);
    }

    public static void totemTabs(dev.primordia.neoforge.network.TotemTabsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> TotemScreen.tabs = msg);
    }

    public static void openTotem(dev.primordia.neoforge.network.OpenTotemPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> TotemScreen.open(msg));
    }

    public static void openTownHall(dev.primordia.neoforge.network.OpenTownHallPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> TownHallScreen.open(msg));
    }

    public static void openOffers(dev.primordia.neoforge.network.OpenOffersPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> OffersScreen.open(msg));
    }

    public static void openTowns(dev.primordia.neoforge.network.OpenTownsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> TownsScreen.open(msg));
    }

    public static void openAtlas(dev.primordia.neoforge.network.OpenAtlasPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> AtlasScreen.open(msg));
    }

    public static void growPart(dev.primordia.neoforge.network.GrowPartPayload.Offer msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> GrowPartScreen.open(msg));
    }

    public static void whoRests(dev.primordia.neoforge.network.WhoRestsPayload.Ask msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> Befriending.asked(msg));
    }

    public static void openCreatures(dev.primordia.neoforge.network.OpenCreaturesPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> CreaturesScreen.open(msg));
    }

    public static void bodyTalk(dev.primordia.neoforge.network.BodyTalkPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientForms.talk(msg.player(), dev.primordia.core.anim.BodyTalk.of(msg.talk()), msg.ticks()));
    }

    public static void befriend(dev.primordia.neoforge.network.BefriendPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> Befriending.took(msg));
    }

    public static void curlUp(dev.primordia.neoforge.network.CurlUpPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientForms.curl(msg.player(), msg.ticks()));
    }

    public static void openNests(dev.primordia.neoforge.network.OpenNestsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> NestsScreen.open(msg));
    }

    public static void openWork(dev.primordia.neoforge.network.OpenWorkPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> NestWorkScreen.open(msg));
    }

    public static void openNest(dev.primordia.neoforge.network.OpenNestPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> NestScreen.open(msg));
    }

    public static void hudState(dev.primordia.neoforge.network.HudStatePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.hud = msg);
    }

    public static void downedAllies(dev.primordia.neoforge.network.DownedAlliesPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.downed = msg);
    }

    public static void rivalMoods(dev.primordia.neoforge.network.RivalMoodsPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.rivalMoods = msg);
    }

    public static void teammates(dev.primordia.neoforge.network.TeammatesPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.teammates = msg);
    }

    public static void packFight(dev.primordia.neoforge.network.PackFightPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ClientState.packFight = msg);
    }

    public static void rhythmCall(dev.primordia.neoforge.network.RhythmCallPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> RhythmClient.call(msg));
    }

    public static void rhythmEnd(dev.primordia.neoforge.network.RhythmEndPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> RhythmClient.end(msg.outcome()));
    }

    public static void evadeState(dev.primordia.neoforge.network.EvadeStatePayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> EvadeClient.state = msg);
    }

    public static void strain(dev.primordia.neoforge.network.StrainPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ShotClient.strain = msg.strain());
    }

    public static void shotFeedback(dev.primordia.neoforge.network.ShotFeedbackPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ShotClient.feedback(msg));
    }

    public static void combatFeedback(dev.primordia.neoforge.network.CombatFeedbackPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (msg.shake() > 0) CameraShake.start(msg.shake());
            if (msg.slot() >= 0) PlayerFormClient.syncCooldown(msg.slot(), msg.cooldownLeft());
        });
    }

    public static void heavyOnBlock(dev.primordia.neoforge.network.HeavyOnBlockPayload msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> Moves.onBlock = msg.kind());
    }

    public static void fieldGroups(dev.primordia.neoforge.network.FieldGroupsPayload msg) {
        BattleOrdersClient.accept(msg);
        BattleHud.accept(msg);
    }

    public static void fieldSides(dev.primordia.neoforge.network.FieldSidesPayload msg) { BattleHud.accept(msg); }

    public static void fieldBlow(dev.primordia.neoforge.network.FieldBlowPayload msg) { BattleHud.accept(msg); }

    public static void fieldNews(dev.primordia.neoforge.network.FieldNewsPayload msg) { BattleHud.accept(msg); }

    public static void fieldFeed(dev.primordia.neoforge.network.FieldFeedPayload msg) { BattleHud.accept(msg); }

    public static void partyHud(dev.primordia.neoforge.network.PartyHudPayload msg) { ClientState.party = msg; }

    public static void fieldTally(dev.primordia.neoforge.network.FieldTallyPayload msg) { BattleHud.accept(msg); }

    public static void fieldDefences(dev.primordia.neoforge.network.FieldDefencesPayload msg) { BattleDefences.accept(msg); }

    public static void fieldFall() { BattleView.fell(); }

    public static void fieldMap(dev.primordia.neoforge.network.FieldMapPayload msg) { FieldMapView.accept(msg); }
}
