package net.zhivchik.seedmap.engine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SeedMapLog {
    public static final Logger LOGGER = LoggerFactory.getLogger("Zhivchik SeedMap");

    private SeedMapLog() {}

    public static void info(String msg, Object... args) {
        LOGGER.info(msg, args);
    }

    public static void error(String msg, Throwable t) {
        LOGGER.error(msg, t);
    }
}
