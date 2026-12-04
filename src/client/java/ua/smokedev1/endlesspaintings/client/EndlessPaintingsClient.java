package ua.smokedev1.endlesspaintings.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.client.config.ClientConfig;

import java.nio.file.Path;

public final class EndlessPaintingsClient implements ClientModInitializer {
	private static volatile ClientConfig clientConfig = ClientConfig.defaults();

	@Override
	public void onInitializeClient() {
		Path configPath = FabricLoader.getInstance().getConfigDir().resolve(EndlessPaintingsMod.MOD_ID + "-client.json");
		clientConfig = ClientConfig.loadOrCreate(configPath);
		EndlessPaintingsMod.LOGGER.info("Endless Paintings client initialized (downloadOnlinePaintings={}, maxTextureMemory={} B)",
				clientConfig.downloadOnlinePaintings(),
				clientConfig.maxTextureMemoryBytes());
	}

	public static ClientConfig getClientConfig() {
		return clientConfig;
	}
}
