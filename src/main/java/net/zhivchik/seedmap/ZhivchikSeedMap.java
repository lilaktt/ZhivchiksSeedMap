package net.zhivchik.seedmap;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.zhivchik.seedmap.compat.XaeroWaypoints;
import net.zhivchik.seedmap.engine.SeedMapLog;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.gui.SeedMapScreen;
import net.zhivchik.seedmap.map.MapState;
import net.zhivchik.seedmap.nav.IntegrityChecker;
import net.zhivchik.seedmap.nav.LootAlerts;
import net.zhivchik.seedmap.nav.Navigator;
import net.zhivchik.seedmap.nav.RealmDetector;
import net.zhivchik.seedmap.nav.SharedVisited;
//#if FABRIC
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;
//#else
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
//#endif

//#if FABRIC
public class ZhivchikSeedMap implements ClientModInitializer {
//#else
@Mod(value = "zhivchiks_seedmap", dist = Dist.CLIENT)
public class ZhivchikSeedMap {
//#endif
    public static SeedMapConfig config;

//#if MC >= 1.21.9 && FABRIC
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.parse("zhivchiks_seedmap:main"));
//#elseif MC >= 1.21.9
    public static final KeyMapping.Category CATEGORY = new KeyMapping.Category(Identifier.parse("zhivchiks_seedmap:main"));
//#else
    public static final String CATEGORY = "key.category.zhivchiks_seedmap.main";
//#endif
    public static KeyMapping openMapKey;
    public static KeyMapping nextTargetKey;
    public static KeyMapping toggleHudKey;

    private static void init() {
        config = SeedMapConfig.load();
        openMapKey = new KeyMapping("key.zhivchiks_seedmap.open", Keys.KEYBOARD, Keys.M, CATEGORY);
        nextTargetKey = new KeyMapping("key.zhivchiks_seedmap.next", Keys.KEYBOARD, Keys.N, CATEGORY);
        toggleHudKey = new KeyMapping("key.zhivchiks_seedmap.hud", Keys.KEYBOARD, Keys.UNKNOWN, CATEGORY);
    }

    public static void tick(Minecraft client) {
        RealmDetector.tick(client);
        WorldManager.tick(client);
        if (client.player == null || client.level == null) return;
        while (openMapKey.consumeClick()) {
            Mc.setScreen(new SeedMapScreen());
        }
        while (nextTargetKey.consumeClick()) {
            Navigator.next(client, false);
        }
        while (toggleHudKey.consumeClick()) {
            config.hudEnabled = !config.hudEnabled;
            config.save();
        }
        Navigator.tick(client);
        XaeroWaypoints.tick(client);
        SeedMapCommands.tick(client);
    }

    public static void onDisconnect() {
        Navigator.clear();
        XaeroWaypoints.forget();
        IntegrityChecker.reset();
        LootAlerts.reset();
        RealmDetector.reset();
        SharedVisited.reset();
        WorldManager.reset();
        MapState.syncWorld();
    }

//#if FABRIC
    @Override
    public void onInitializeClient() {
        init();
        KeyMappingHelper.registerKeyMapping(openMapKey);
        KeyMappingHelper.registerKeyMapping(nextTargetKey);
        KeyMappingHelper.registerKeyMapping(toggleHudKey);

        ClientTickEvents.END_CLIENT_TICK.register(ZhivchikSeedMap::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(SeedMapCommands.<FabricClientCommandSource>tree()));
        ClientPlayerBlockBreakEvents.AFTER.register((level, player, pos, state) -> IntegrityChecker.onBlockBroken(pos, state));
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide()) IntegrityChecker.onUseBlock(level, hit.getBlockPos());
            return InteractionResult.PASS;
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide()) IntegrityChecker.onAttackEntity(entity);
            return InteractionResult.PASS;
        });
        ClientSendMessageEvents.COMMAND.register(RealmDetector::onCommand);
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) RealmDetector.onGameMessage(message);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(ZhivchikSeedMap::onDisconnect));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> WorldManager.reset());

        SeedMapLog.info("Zhivchik's SeedMap loaded");
    }
//#else
    public ZhivchikSeedMap(IEventBus modBus) {
        init();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> {
//#if MC >= 1.21.9
            e.registerCategory(CATEGORY);
//#endif
            e.register(openMapKey);
            e.register(nextTargetKey);
            e.register(toggleHudKey);
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class,
                e -> e.getDispatcher().register(SeedMapCommands.<CommandSourceStack>tree()));
        NeoForge.EVENT_BUS.addListener(ClientChatReceivedEvent.System.class, e -> {
            if (!e.isOverlay()) RealmDetector.onGameMessage(e.getMessage());
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                e -> Minecraft.getInstance().execute(ZhivchikSeedMap::onDisconnect));
        NeoForge.EVENT_BUS.addListener(GameShuttingDownEvent.class, e -> WorldManager.reset());

        SeedMapLog.info("Zhivchik's SeedMap loaded");
    }
//#endif
}
