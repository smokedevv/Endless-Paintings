package ua.smokedev1.endlesspaintings.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.client.config.ClientConfig;
import ua.smokedev1.endlesspaintings.client.render.CustomPaintingRenderer;
import ua.smokedev1.endlesspaintings.client.render.EaselBlockEntityRenderer;
import ua.smokedev1.endlesspaintings.client.screen.EaselScreen;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageMissingPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload;
import ua.smokedev1.endlesspaintings.network.payload.PreviewResultPayload;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;
import ua.smokedev1.endlesspaintings.registry.ModEntities;
import ua.smokedev1.endlesspaintings.registry.ModMenus;

import java.nio.file.Path;

public final class EndlessPaintingsClient implements ClientModInitializer {
	private static volatile ClientConfig clientConfig = ClientConfig.defaults();
	private static final ClientImageManager IMAGE_MANAGER = new ClientImageManager();

	@Override
	public void onInitializeClient() {
		Path configPath = FabricLoader.getInstance().getConfigDir().resolve(EndlessPaintingsMod.MOD_ID + "-client.json");
		clientConfig = ClientConfig.loadOrCreate(configPath);

		MenuScreens.register(ModMenus.EASEL, EaselScreen::new);
		EntityRendererRegistry.register(ModEntities.CUSTOM_PAINTING, CustomPaintingRenderer::new);
		BlockEntityRenderers.register(ModBlockEntities.EASEL, EaselBlockEntityRenderer::new);

		// S2C packet receivers
		ClientPlayNetworking.registerGlobalReceiver(PreviewResultPayload.TYPE, (payload, context) ->
				context.client().execute(() -> {
					if (context.client().screen instanceof EaselScreen screen) {
						screen.onPreviewResult(payload);
					}
				}));

		ClientPlayNetworking.registerGlobalReceiver(ImageChunkPayload.TYPE, (payload, context) ->
				context.client().execute(() -> IMAGE_MANAGER.onImageChunk(payload)));

		ClientPlayNetworking.registerGlobalReceiver(ImageMissingPayload.TYPE, (payload, context) ->
				context.client().execute(() -> IMAGE_MANAGER.onImageMissing(payload)));

		ClientPlayNetworking.registerGlobalReceiver(ImageStatusUpdatePayload.TYPE, (payload, context) ->
				context.client().execute(() -> IMAGE_MANAGER.onImageStatusUpdate(payload)));

		// Lifecycle: join / disconnect / render-thread tick
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			String serverKey = resolveServerKey(client);
			IMAGE_MANAGER.onJoinServer(serverKey);
		});

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
				client.execute(IMAGE_MANAGER::onDisconnectOnRenderThread));

		ClientTickEvents.END_CLIENT_TICK.register(client ->
				IMAGE_MANAGER.onClientTickOnRenderThread());

		EndlessPaintingsMod.LOGGER.info("Endless Paintings client initialized (downloadOnlinePaintings={}, maxTextureMemory={} B)",
				clientConfig.downloadOnlinePaintings(),
				clientConfig.maxTextureMemoryBytes());
	}

	private static String resolveServerKey(Minecraft client) {
		ServerData data = client.getCurrentServer();
		if (data != null && data.ip != null && !data.ip.isBlank()) {
			return "mp:" + data.ip;
		}
		if (client.getSingleplayerServer() != null) {
			return "sp:" + client.getSingleplayerServer().getWorldData().getLevelName();
		}
		return "local";
	}

	public static ClientConfig getClientConfig() {
		return clientConfig;
	}

	public static ClientImageManager getImageManager() {
		return IMAGE_MANAGER;
	}
}
