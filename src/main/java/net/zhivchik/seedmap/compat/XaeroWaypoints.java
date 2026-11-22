package net.zhivchik.seedmap.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.zhivchik.seedmap.ZhivchikSeedMap;
import net.zhivchik.seedmap.engine.SeedMapLog;
import net.zhivchik.seedmap.nav.Navigator;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Objects;

public final class XaeroWaypoints {
    private static final int[] COLORS = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    private static Boolean present;
    private static boolean broken;
    private static boolean resolved;
    private static Field minimapModule;
    private static Method getCurrentSession, getWorldManager, getCurrentWorld, getCurrentWaypointSet, setAdd, setRemove, setTemporary;
    private static Constructor<?> waypointCtor;

    private static Object placed;
    private static Object placedSet;
    private static String placedSig;
    private static int ticks;

    private XaeroWaypoints() {}

    public static boolean available() {
        if (present == null) {
            FabricLoader l = FabricLoader.getInstance();
            present = l.isModLoaded("xaerominimap") || l.isModLoaded("xaerobetterpvp");
        }
        return present && !broken;
    }

    public static void tick(Minecraft mc) {
        if (++ticks % 10 != 0 || !available()) return;
        try {
            resolve();
            Navigator.Target t = Navigator.target();
            boolean want = ZhivchikSeedMap.config.xaeroWaypoint && t != null && mc.level != null && mc.player != null
                    && t.dim().equals(mc.level.dimension());
            Object set = want ? currentSet() : null;
            String sig = want ? t.x() + "," + t.y() + "," + t.z() + "|" + t.title() : null;
            if (Objects.equals(sig, placedSig) && set == placedSet) return;
            remove();
            if (!want || set == null) return;
            String name = "SeedMap: " + t.title();
            String symbol = t.category() != null ? t.category().name().substring(0, 1).toUpperCase() : "S";
            int color = t.category() != null ? nearestColor(t.category().color) : 11;
            Object wp = waypointCtor.newInstance(t.x(), t.y(), t.z(), name, symbol, color);
            setTemporary.invoke(wp, true);
            setAdd.invoke(set, wp);
            placed = wp;
            placedSet = set;
            placedSig = sig;
        } catch (Throwable e) {
            broken = true;
            SeedMapLog.error("Xaero's Minimap integration disabled: incompatible version", e);
        }
    }

    private static void resolve() throws ReflectiveOperationException {
        if (resolved) return;
        Class<?> modules = Class.forName("xaero.hud.minimap.BuiltInHudModules");
        minimapModule = modules.getField("MINIMAP");
        getCurrentSession = Class.forName("xaero.hud.module.HudModule").getMethod("getCurrentSession");
        Class<?> session = Class.forName("xaero.hud.minimap.module.MinimapSession");
        getWorldManager = session.getMethod("getWorldManager");
        getCurrentWorld = Class.forName("xaero.hud.minimap.world.MinimapWorldManager").getMethod("getCurrentWorld");
        getCurrentWaypointSet = Class.forName("xaero.hud.minimap.world.MinimapWorld").getMethod("getCurrentWaypointSet");
        Class<?> waypoint = Class.forName("xaero.common.minimap.waypoints.Waypoint");
        Class<?> waypointSet = Class.forName("xaero.hud.minimap.waypoint.set.WaypointSet");
        setAdd = waypointSet.getMethod("add", waypoint);
        setRemove = waypointSet.getMethod("remove", waypoint);
        setTemporary = waypoint.getMethod("setTemporary", boolean.class);
        waypointCtor = waypoint.getConstructor(int.class, int.class, int.class, String.class, String.class, int.class);
        resolved = true;
    }

    private static Object currentSet() throws ReflectiveOperationException {
        Object session = getCurrentSession.invoke(minimapModule.get(null));
        if (session == null) return null;
        Object manager = getWorldManager.invoke(session);
        Object world = manager == null ? null : getCurrentWorld.invoke(manager);
        return world == null ? null : getCurrentWaypointSet.invoke(world);
    }

    private static void remove() throws ReflectiveOperationException {
        if (placed != null && placedSet != null) setRemove.invoke(placedSet, placed);
        placed = null;
        placedSet = null;
        placedSig = null;
    }

    public static void forget() {
        placed = null;
        placedSet = null;
        placedSig = null;
    }

    public static boolean hasWaypoint() {
        return placed != null;
    }

    private static int nearestColor(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        int best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 1; i < COLORS.length; i++) {
            int c = COLORS[i];
            long dr = r - ((c >> 16) & 0xFF), dg = g - ((c >> 8) & 0xFF), db = b - (c & 0xFF);
            long d = dr * dr * 3 + dg * dg * 4 + db * db * 2;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }
}
