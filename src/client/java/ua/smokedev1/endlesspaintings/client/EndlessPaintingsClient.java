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
	private static volatile boolean serverRefundPaintOnUndo = true;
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
		ua.smokedev1.endlesspaintings.item.AlbumItem.clientOpener = (hand, stack) ->
				Minecraft.getInstance().setScreen(new ua.smokedev1.endlesspaintings.client.screen.AlbumScreen(hand));
		ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.clientImporter = paletteData -> {
			int idx = ua.smokedev1.endlesspaintings.client.config.ClientPaletteStorage.importPalette(paletteData);
			EaselScreen.selectRememberedPalette(idx);
			var player = Minecraft.getInstance().player;
			if (player != null) {
				player.displayClientMessage(net.minecraft.network.chat.Component.translatable(
						"message.endless_paintings.palette_imported",
						ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.displayPaletteName(paletteData),
						paletteData.colors().size()).withStyle(net.minecraft.ChatFormatting.GREEN), true);
			}
		};
		EntityRendererRegistry.register(ModEntities.CUSTOM_PAINTING, CustomPaintingRenderer::new);
		BlockEntityRenderers.register(ModBlockEntities.EASEL, EaselBlockEntityRenderer::new);
		BlockEntityRenderers.register(ModBlockEntities.DESK_FRAME, DeskFrameBlockEntityRenderer::new);
		BlockEntityRenderers.register(ModBlockEntities.VELVET_STANCHION, ua.smokedev1.endlesspaintings.client.render.VelvetStanchionBlockEntityRenderer::new);
		net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.BLOCK.register(
				(state, view, pos, tintIndex) -> {
					if (tintIndex != 0 || view == null || pos == null) return 0xFFFFFF;
					if (view.getBlockEntity(pos) instanceof ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity be) {
						return ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity.rgbFor(be.getRopeColor());
					}
					return ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity.CRIMSON_RGB;
				},
				ua.smokedev1.endlesspaintings.registry.ModBlocks.VELVET_STANCHION
		);
		net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.ITEM.register(
				(stack, tintIndex) -> {
					if (tintIndex != 0) return 0xFFFFFF;
					var dye = stack.get(net.minecraft.core.component.DataComponents.BASE_COLOR);
					int colorId = dye != null ? dye.getId() : ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity.DEFAULT_COLOR;
					return 0xFF000000 | ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity.rgbFor(colorId);
				},
				ua.smokedev1.endlesspaintings.registry.ModItems.VELVET_STANCHION
		);
		ua.smokedev1.endlesspaintings.client.render.RopeCutEffects.register();
		ua.smokedev1.endlesspaintings.client.render.RopeOutlineRenderer.register();
		ua.smokedev1.endlesspaintings.client.render.EaselOutlineRenderer.register();
		TooltipComponentCallback.EVENT.register(data -> {
			if (data instanceof PaintingTooltipData ptd) return new ClientPaintingTooltip(ptd);
			if (data instanceof ua.smokedev1.endlesspaintings.item.PaletteTooltipData pal)
				return new ua.smokedev1.endlesspaintings.client.screen.ClientPaletteTooltip(pal);
			if (data instanceof ua.smokedev1.endlesspaintings.item.RopeColorTooltipData rope)
				return new ua.smokedev1.endlesspaintings.client.screen.ClientRopeColorTooltip(rope);
			return null;
		});
		ua.smokedev1.endlesspaintings.client.screen.CreativeTabDividerRenderer.register();
		ua.smokedev1.endlesspaintings.client.screen.ItemDescriptionTooltips.register();
		net.minecraft.client.renderer.item.ItemProperties.register(
				ua.smokedev1.endlesspaintings.registry.ModItems.PAINT_BUCKET,
				EndlessPaintingsMod.id("filled"),
				(stack, level, entity, seed) -> (ua.smokedev1.endlesspaintings.item.PaintBucketItem.getPaint(stack) > 0
						|| ua.smokedev1.endlesspaintings.item.PaintBucketItem.isInfinite(stack)) ? 1.0F : 0.0F
		);
		net.minecraft.client.renderer.item.ItemProperties.register(
				ua.smokedev1.endlesspaintings.registry.ModItems.ARTIST_PALETTE,
				EndlessPaintingsMod.id("filled"),
				(stack, level, entity, seed) -> ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.getData(stack).colors().isEmpty() ? 0.0F : 1.0F
		);
		net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.ITEM.register(
				(stack, tintIndex) -> {
					if (tintIndex < 1 || tintIndex > 5) return 0xFFFFFFFF;
					var colors = ua.smokedev1.endlesspaintings.item.ArtistPaletteItem.getData(stack).colors();
					int n = colors.size();
					if (n == 0) return 0xFFFFFFFF;
					int idx = (n >= 5) ? ((tintIndex - 1) * (n - 1)) / 4 : (tintIndex - 1) % n;
					return 0xFF000000 | (colors.get(idx) & 0x00FFFFFF);
				},
				ua.smokedev1.endlesspaintings.registry.ModItems.ARTIST_PALETTE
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

		ClientPlayNetworking.registerGlobalReceiver(ua.smokedev1.endlesspaintings.network.payload.SyncServerConfigPayload.TYPE, (payload, context) ->
				context.client().execute(() -> serverRefundPaintOnUndo = payload.refundPaintOnUndo()));

		ClientPlayNetworking.registerGlobalReceiver(ua.smokedev1.endlesspaintings.network.payload.RopeCutPayload.TYPE, (payload, context) ->
				context.client().execute(() -> {
					var level = context.client().level;
					if (level != null) {
						ua.smokedev1.endlesspaintings.client.render.RopeCutEffects.spawnAtPoint(
								level, payload.posA(), payload.posB(), payload.cutPos(), payload.rgb());
					}
				}));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
				IMAGE_MANAGER.onJoinServer(resolveServerKey(client)));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
				client.execute(() -> {
					serverRefundPaintOnUndo = true;
					IMAGE_MANAGER.onDisconnectOnRenderThread();
					DRAFT_CACHE.clearAllOnRenderThread();
					EaselScreen.clearSessionCache();
				}));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			IMAGE_MANAGER.onClientTickOnRenderThread();
			ua.smokedev1.endlesspaintings.client.screen.AtelierTooltipContext.resetFrame();
		});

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

	public static boolean isRefundPaintOnUndoEnabled() {
		return serverRefundPaintOnUndo;
	}
}
