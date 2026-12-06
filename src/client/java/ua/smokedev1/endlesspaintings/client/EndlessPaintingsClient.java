package ua.smokedev1.endlesspaintings.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.TooltipComponentCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.client.config.ClientConfig;
import ua.smokedev1.endlesspaintings.client.render.CustomPaintingRenderer;
import ua.smokedev1.endlesspaintings.client.render.DeskFrameBlockEntityRenderer;
import ua.smokedev1.endlesspaintings.client.render.EaselBlockEntityRenderer;
import ua.smokedev1.endlesspaintings.client.screen.AdminGalleryScreen;
import ua.smokedev1.endlesspaintings.client.screen.ClientPaintingTooltip;
import ua.smokedev1.endlesspaintings.client.screen.CopyTableScreen;
import ua.smokedev1.endlesspaintings.client.screen.EaselScreen;
import ua.smokedev1.endlesspaintings.item.PaintingTooltipData;
import ua.smokedev1.endlesspaintings.client.texture.ClientEaselDraftCache;
import ua.smokedev1.endlesspaintings.client.texture.ClientImageManager;
import ua.smokedev1.endlesspaintings.network.payload.EaselDraftSyncPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageChunkPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageMissingPayload;
import ua.smokedev1.endlesspaintings.network.payload.ImageStatusUpdatePayload;
import ua.smokedev1.endlesspaintings.network.payload.OpenAdminGalleryPayload;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;
import ua.smokedev1.endlesspaintings.registry.ModEntities;
import ua.smokedev1.endlesspaintings.registry.ModMenus;

import java.nio.file.Path;

public final class EndlessPaintingsClient implements ClientModInitializer {
	private static volatile ClientConfig clientConfig = ClientConfig.defaults();
	private static volatile Path clientConfigPath = null;
	private static final ClientImageManager IMAGE_MANAGER = new ClientImageManager();
	private static final ClientEaselDraftCache DRAFT_CACHE = new ClientEaselDraftCache();

	@Override
	public void onInitializeClient() {
		clientConfigPath = FabricLoader.getInstance().getConfigDir().resolve(EndlessPaintingsMod.MOD_ID + "-client.json");
		clientConfig = ClientConfig.loadOrCreate(clientConfigPath);

		net.fabricmc.fabric.api.resource.ResourceManagerHelper.get(net.minecraft.server.packs.PackType.CLIENT_RESOURCES)
				.registerReloadListener(new net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener() {
					@Override
					public net.minecraft.resources.ResourceLocation getFabricId() {
						return EndlessPaintingsMod.id("frame_textures");
					}

					@Override
					public void onResourceManagerReload(net.minecraft.server.packs.resources.ResourceManager manager) {
						ua.smokedev1.endlesspaintings.client.render.FrameTextureRegistry.reload(manager);
					}
				});

		net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("ep_overlap")
						.then(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("full").executes(ctx -> {
							setOrnamentOverlap(ClientConfig.OrnamentOverlapMode.FULL);
							ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.translatable(ClientConfig.OrnamentOverlapMode.FULL.translationKey()));
							return 1;
						}))
						.then(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("border_only").executes(ctx -> {
							setOrnamentOverlap(ClientConfig.OrnamentOverlapMode.BORDER_ONLY);
							ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.translatable(ClientConfig.OrnamentOverlapMode.BORDER_ONLY.translationKey()));
							return 1;
						}))
						.then(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("off").executes(ctx -> {
							setOrnamentOverlap(ClientConfig.OrnamentOverlapMode.OFF);
							ctx.getSource().sendFeedback(net.minecraft.network.chat.Component.translatable(ClientConfig.OrnamentOverlapMode.OFF.translationKey()));
							return 1;
						}))
				));

		MenuScreens.register(ModMenus.EASEL, EaselScreen::new);
		MenuScreens.register(ModMenus.COPY_TABLE, CopyTableScreen::new);
		EntityRendererRegistry.register(ModEntities.CUSTOM_PAINTING, CustomPaintingRenderer::new);
		BlockEntityRenderers.register(ModBlockEntities.EASEL, EaselBlockEntityRenderer::new);
		BlockEntityRenderers.register(ModBlockEntities.DESK_FRAME, DeskFrameBlockEntityRenderer::new);
		TooltipComponentCallback.EVENT.register(data ->
				data instanceof PaintingTooltipData ptd ? new ClientPaintingTooltip(ptd) : null);
		ua.smokedev1.endlesspaintings.client.screen.CreativeTabDividerRenderer.register();
		ua.smokedev1.endlesspaintings.client.screen.ItemDescriptionTooltips.register();
		net.minecraft.client.renderer.item.ItemProperties.register(
				ua.smokedev1.endlesspaintings.registry.ModItems.PAINT_BUCKET,
				EndlessPaintingsMod.id("filled"),
				(stack, level, entity, seed) -> ua.smokedev1.endlesspaintings.item.PaintBucketItem.getPaint(stack) > 0 ? 1.0F : 0.0F
		);

		// S2C packet receivers
		ClientPlayNetworking.registerGlobalReceiver(EaselDraftSyncPayload.TYPE, (payload, context) ->
				context.client().execute(() -> {
					DRAFT_CACHE.onSyncOnRenderThread(payload);
					if (context.client().screen instanceof EaselScreen screen) {
						screen.onDraftSynced(payload);
					}
				}));

		ClientPlayNetworking.registerGlobalReceiver(OpenAdminGalleryPayload.TYPE, (payload, context) ->
				context.client().execute(() -> {
					if (context.client().screen instanceof AdminGalleryScreen screen) {
						screen.updateData(payload);
					} else {
						context.client().setScreen(new AdminGalleryScreen(payload));
					}
				}));

		ClientPlayNetworking.registerGlobalReceiver(ImageChunkPayload.TYPE, (payload, context) ->
				context.client().execute(() -> IMAGE_MANAGER.onImageChunk(payload)));

		ClientPlayNetworking.registerGlobalReceiver(ImageMissingPayload.TYPE, (payload, context) ->
				context.client().execute(() -> IMAGE_MANAGER.onImageMissing(payload)));

		ClientPlayNetworking.registerGlobalReceiver(ImageStatusUpdatePayload.TYPE, (payload, context) ->
				context.client().execute(() -> IMAGE_MANAGER.onImageStatusUpdate(payload)));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
				IMAGE_MANAGER.onJoinServer(resolveServerKey(client)));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
				client.execute(() -> {
					IMAGE_MANAGER.onDisconnectOnRenderThread();
					DRAFT_CACHE.clearAllOnRenderThread();
					EaselScreen.clearSessionCache();
				}));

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

	public static void setOrnamentOverlap(ClientConfig.OrnamentOverlapMode mode) {
		clientConfig = clientConfig.withOrnamentOverlap(mode);
		if (clientConfigPath != null) {
			ClientConfig.save(clientConfigPath, clientConfig);
		}
	}

	public static ClientImageManager getImageManager() {
		return IMAGE_MANAGER;
	}

	public static ClientEaselDraftCache getDraftCache() {
		return DRAFT_CACHE;
	}
}
