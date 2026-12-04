package ua.smokedev1.endlesspaintings.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.entity.NoopRenderer;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.client.config.ClientConfig;
import ua.smokedev1.endlesspaintings.registry.ModEntities;

import java.nio.file.Path;

public final class EndlessPaintingsClient implements ClientModInitializer {
	private static volatile ClientConfig clientConfig = ClientConfig.defaults();

	@Override
	public void onInitializeClient() {
		Path configPath = FabricLoader.getInstance().getConfigDir().resolve(EndlessPaintingsMod.MOD_ID + "-client.json");
		clientConfig = ClientConfig.loadOrCreate(configPath);

		// Phase 2 safe placeholder renderer (full CustomPaintingRenderer & EaselScreen in Phase 5)
		EntityRendererRegistry.register(ModEntities.CUSTOM_PAINTING, NoopRenderer::new);

		EndlessPaintingsMod.LOGGER.info("Endless Paintings client initialized (downloadOnlinePaintings={}, maxTextureMemory={} B)",
				clientConfig.downloadOnlinePaintings(),
				clientConfig.maxTextureMemoryBytes());
	}

	public static ClientConfig getClientConfig() {
		return clientConfig;
	}
}
