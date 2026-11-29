package net.zhivchik.seedmap;

import java.nio.file.Path;
//#if FABRIC
import net.fabricmc.loader.api.FabricLoader;
//#else
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
//#endif

public final class Platform {
    private Platform() {}

    public static Path configDir() {
//#if FABRIC
        return FabricLoader.getInstance().getConfigDir();
//#else
        return FMLPaths.CONFIGDIR.get();
//#endif
    }

    public static Path gameDir() {
//#if FABRIC
        return FabricLoader.getInstance().getGameDir();
//#else
        return FMLPaths.GAMEDIR.get();
//#endif
    }

    public static boolean isModLoaded(String id) {
//#if FABRIC
        return FabricLoader.getInstance().isModLoaded(id);
//#else
        return ModList.get() != null && ModList.get().isLoaded(id);
//#endif
    }
}
