package net.zhivchik.seedmap;

import net.minecraft.client.resources.language.I18n;

public final class L {
    private L() {}

    public static String t(String key, Object... args) {
        return I18n.get(key, args);
    }

    public static String opt(String key) {
        return I18n.exists(key) ? I18n.get(key) : "";
    }
}
