package net.zhivchik.seedmap;

import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.zhivchik.seedmap.gui.SeedMapScreen;
import net.zhivchik.seedmap.engine.SeedMapLog;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.map.MapState;
import net.zhivchik.seedmap.compat.XaeroWaypoints;
import net.zhivchik.seedmap.nav.IntegrityChecker;
import net.zhivchik.seedmap.nav.LootAlerts;
import net.zhivchik.seedmap.nav.Navigator;
import net.zhivchik.seedmap.nav.RealmDetector;
import net.zhivchik.seedmap.nav.SharedVisited;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;

public class ZhivchikSeedMap implements ClientModInitializer {
    public static SeedMapConfig config;

//#if MC >= 1.21.9
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.parse("zhivchiks_seedmap:main"));
//#else
    public static final String CATEGORY = "key.category.zhivchiks_seedmap.main";
//#endif
    public static KeyMapping openMapKey;
    public static KeyMapping nextTargetKey;
    public static KeyMapping toggleHudKey;

    @Override
    public void onInitializeClient() {
        config = SeedMapConfig.load();

        openMapKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.zhivchiks_seedmap.open", Keys.KEYBOARD, Keys.M, CATEGORY));
        nextTargetKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.zhivchiks_seedmap.next", Keys.KEYBOARD, Keys.N, CATEGORY));
        toggleHudKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.zhivchiks_seedmap.hud", Keys.KEYBOARD, Keys.UNKNOWN, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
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
        });

        SeedMapCommands.register();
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

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            Navigator.clear();
            XaeroWaypoints.forget();
            IntegrityChecker.reset();
            LootAlerts.reset();
            RealmDetector.reset();
            SharedVisited.reset();
            WorldManager.reset();
            MapState.syncWorld();
        }));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> WorldManager.reset());

        SeedMapLog.info("Zhivchik's SeedMap loaded");
    }
}
