package com.example.pingmod;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PingMod implements ModInitializer {
    public static final String MOD_ID = "pingmod";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        FabricLoader loader = FabricLoader.getInstance();
        LOGGER.info("Ping Mod API environment: Fabric API={}, Cloth Config={}, Fabric Language Kotlin={}",
                apiVersion(loader, "fabric-api"), apiVersion(loader, "cloth-config"),
                apiVersion(loader, "fabric-language-kotlin"));
        LOGGER.info("Ping Mod initialized");
    }

    private static String apiVersion(FabricLoader loader, String id) {
        return loader.getModContainer(id)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
                .orElse("not installed");
    }
}
