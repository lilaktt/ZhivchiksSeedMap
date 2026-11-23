//#if MC < 1.21.4
package net.zhivchik.seedmap.test;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.zhivchik.seedmap.Mc;
import net.zhivchik.seedmap.engine.SeedWorld;
import net.zhivchik.seedmap.engine.WorldManager;
import net.zhivchik.seedmap.gui.SeedMapScreen;
import net.zhivchik.seedmap.gui.SyncGuideScreen;
import net.zhivchik.seedmap.gui.SyncScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;

public final class OwnSeedMapTest implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("SeedMapTest");
    private static final long SEED = 1946031722L;
    private static final AtomicLong TICKS = new AtomicLong();
    private static boolean started;
    private static volatile boolean createWorld;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(OwnSeedMapTest::onTick);
    }

    private static void onTick(Minecraft mc) {
        synchronized (TICKS) {
            TICKS.incrementAndGet();
            TICKS.notifyAll();
        }
        if (!started) mc.options.pauseOnLostFocus = false;
        if (!started && mc.options.onboardAccessibility) {
            mc.options.onboardAccessibility = false;
            mc.options.save();
            Mc.setScreen(new TitleScreen());
        }
        if (createWorld && mc.getOverlay() == null) {
            createWorld = false;
            LevelSettings settings = new LevelSettings("seedmap_test", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                    new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("seedmap_test_" + System.currentTimeMillis(), settings,
                    new WorldOptions(SEED, true, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(),
                    null);
        }
        if (!started && Mc.screen() instanceof TitleScreen && mc.getOverlay() == null) {
            started = true;
            Thread t = new Thread(() -> new OwnSeedMapTest().run(mc), "SeedMap test");
            t.setDaemon(true);
            t.start();
        }
    }

    private final List<String> failures = new ArrayList<>();

    private void run(Minecraft mc) {
        try {
            onClient(mc, m -> {
                m.getWindow().setWindowed(1600, 900);
                m.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0);
                return null;
            });
            waitTicks(20);
            createWorld = true;
            if (!waitFor(mc, m -> m.level != null && m.player != null && m.getSingleplayerServer() != null, 3600)) {
                throw new IllegalStateException("the test world did not open");
            }
            waitTicks(100);
            if (!waitFor(mc, m -> {
                if (WorldManager.status() == WorldManager.Status.ERROR) throw new AssertionError("generator error: " + WorldManager.error());
                return WorldManager.status() == WorldManager.Status.READY;
            }, 1200)) {
                throw new IllegalStateException("the generator did not become ready");
            }
            SeedWorld spWorld = onClient(mc, m -> WorldManager.get());
            check(spWorld != null && spWorld.singleplayer, "SP generator must be ready");
            long t0 = System.currentTimeMillis();
            SeedWorld mpWorld = SeedWorld.vanilla("test|mp", spWorld.seed, "normal");
            LOG.info("Vanilla (multiplayer path) generator built in {} ms", System.currentTimeMillis() - t0);
            WorldChecks checks = new WorldChecks(failures);
            checks.compareBiomes(spWorld, mpWorld);
            MinecraftServer server = onClient(mc, Minecraft::getSingleplayerServer);
            server.submit(() -> checks.verifyStructures(server, spWorld, mpWorld)).join();
            server.submit(() -> checks.verifyEndCityShips(server, spWorld, mpWorld)).join();
            mpWorld.close();

            onClient(mc, m -> {
                Mc.setScreen(new SeedMapScreen());
                return null;
            });
            waitTicks(120);
            screenshot(mc, "seedmap_map_default");
            onClient(mc, m -> {
                Mc.setScreen(new SyncScreen(null));
                return null;
            });
            waitTicks(20);
            screenshot(mc, "seedmap_sync_screen");
            onClient(mc, m -> {
                Mc.setScreen(new SyncGuideScreen(null));
                return null;
            });
            waitTicks(20);
            screenshot(mc, "seedmap_sync_guide");
            onClient(mc, m -> {
                Mc.setScreen(null);
                return null;
            });
            if (failures.isEmpty()) LOG.info("ALL SEEDMAP CHECKS PASSED");
            else LOG.error("SeedMap test failures:\n - " + String.join("\n - ", failures));
        } catch (Throwable t) {
            LOG.error("test run failed", t);
        } finally {
            Thread watchdog = new Thread(() -> {
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException e) {
                    return;
                }
                Runtime.getRuntime().halt(0);
            }, "SeedMap test watchdog");
            watchdog.setDaemon(true);
            watchdog.start();
            onClient(mc, m -> {
                if (m.level != null) m.level.disconnect();
                m.disconnect();
                return null;
            });
            waitFor(mc, m -> m.getSingleplayerServer() == null, 600);
            onClient(mc, m -> {
                m.stop();
                return null;
            });
        }
    }

    private void check(boolean ok, String msg) {
        if (!ok) {
            failures.add(msg);
            LOG.error("FAIL: {}", msg);
        }
    }

    private static void screenshot(Minecraft mc, String name) {
        waitTicks(2);
        onClient(mc, m -> {
            Screenshot.grab(m.gameDirectory, name + ".png", m.getMainRenderTarget(), message -> { });
            return null;
        });
        waitTicks(2);
    }

    private static void waitTicks(int ticks) {
        long until = TICKS.get() + ticks;
        synchronized (TICKS) {
            while (TICKS.get() < until) {
                try {
                    TICKS.wait(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    private static boolean waitFor(Minecraft mc, Predicate<Minecraft> condition, int maxTicks) {
        for (int i = 0; i <= maxTicks; i++) {
            if (onClient(mc, condition::test)) return true;
            waitTicks(1);
        }
        return false;
    }

    private static <T> T onClient(Minecraft mc, Function<Minecraft, T> action) {
        return mc.submit(() -> action.apply(mc)).join();
    }
}
//#endif
