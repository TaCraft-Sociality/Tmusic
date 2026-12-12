package com.tcs.tmusic.core;

import com.tcs.tmusic.core.bridge.CoreBridge;
import com.tcs.tmusic.core.bridge.Logger;

public class Concerto {

    public static final String MOD_ID = "tmusic";

    private static CoreBridge CORE_BRIDGE;
    private static Logger LOGGER;
    private static Logger.Factory LOGGER_FACTORY;

    public static void registerCoreBridge(CoreBridge mc, Logger.Factory loggerFactory) {
        CORE_BRIDGE = mc;
        LOGGER_FACTORY = loggerFactory;
        LOGGER = loggerFactory.getLogger(MOD_ID);
    }

    public static CoreBridge getCoreBridge() {
        if (CORE_BRIDGE == null)
            throw new NullPointerException("CoreBridge was not initialized");
        return CORE_BRIDGE;
    }

    public static Logger.Factory getLoggerFactory() {
        if (LOGGER_FACTORY == null)
            throw new NullPointerException("LoggerFactory was not initialized");
        return LOGGER_FACTORY;
    }

    public static Logger getLogger() {
        if (LOGGER == null)
            throw new NullPointerException("Logger was not initialized");
        return LOGGER;
    }
}
