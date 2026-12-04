package ua.smokedev1.endlesspaintings;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.smokedev1.endlesspaintings.config.ServerConfig;

import java.nio.file.Path;

public final class EndlessPaintingsMod implements ModInitializer {
	public static final String MOD_ID = "endless_paintings";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static volatile ServerConfig serverConfig = ServerConfig.defaults();

	@Override
	public void onInitialize() {
		System.setProperty("java.awt.headless", "true");
		Path configPath = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + "-server.json");
		serverConfig = ServerConfig.loadOrCreate(configPath);
		LOGGER.info("Endless Paintings initialized (maxDownload={} B, maxOutputSide={} px, createPermission={})",
				serverConfig.maxDownloadBytes(),
				serverConfig.maxOutputSide(),
				serverConfig.createPermission());
	}

	public static ServerConfig getServerConfig() {
		return serverConfig;
	}

	public static void setServerConfig(ServerConfig config) {
		serverConfig = config;
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
