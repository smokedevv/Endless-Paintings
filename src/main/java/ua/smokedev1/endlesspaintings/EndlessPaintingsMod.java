package ua.smokedev1.endlesspaintings;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.smokedev1.endlesspaintings.command.EndlessPaintingsCommand;
import ua.smokedev1.endlesspaintings.config.ServerConfig;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;
import ua.smokedev1.endlesspaintings.network.ModNetworking;
import ua.smokedev1.endlesspaintings.registry.ModBlockEntities;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;
import ua.smokedev1.endlesspaintings.registry.ModCreativeTabs;
import ua.smokedev1.endlesspaintings.registry.ModDataComponents;
import ua.smokedev1.endlesspaintings.registry.ModEntities;
import ua.smokedev1.endlesspaintings.registry.ModItems;
import ua.smokedev1.endlesspaintings.registry.ModMenus;

import java.nio.file.Path;

public final class EndlessPaintingsMod implements ModInitializer {
	public static final String MOD_ID = "endless_paintings";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static volatile ServerConfig serverConfig = ServerConfig.defaults();
	private static volatile @Nullable WorldImageStorage worldStorage;

	@Override
	public void onInitialize() {
		System.setProperty("java.awt.headless", "true");
		serverConfig = ServerConfig.loadOrCreate(getServerConfigPath());

		ModDataComponents.init();
		ModBlocks.init();
		ModItems.init();
		ModBlockEntities.init();
		ModEntities.init();
		ModMenus.init();
		ModCreativeTabs.init();
		ModNetworking.init();

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			EndlessPaintingsCommand.register(dispatcher);
			if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
				ua.smokedev1.endlesspaintings.command.FrameShowcaseCommand.register(dispatcher);
			}
		});
		if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
			ua.smokedev1.endlesspaintings.command.FrameShowcaseCommand.registerAutoJoinHook();
		}

		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			Path storageDir = server.getWorldPath(LevelResource.ROOT).resolve(MOD_ID);
			worldStorage = new WorldImageStorage(storageDir);
		});

		// Look up Open Parties and Claims once at start, so the log says whether claim checks are on
		ServerLifecycleEvents.SERVER_STARTED.register(server -> ua.smokedev1.endlesspaintings.compat.ClaimProtection.init());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			worldStorage = null;
			ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity.clearAllPulls();
			ua.smokedev1.endlesspaintings.registry.ModAdvancements.clearSessionState();
		});

		// Velvet ropes: when a post's chunk loads, drop ropes to posts that were broken while it was unloaded
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((be, world) -> {
			if (be instanceof ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity post) {
				world.getServer().execute(post::validateConnections);
			}
		});

		// Drop any velvet rope a player was holding when they leave the server
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity.cancelActivePull(server, handler.getPlayer().getUUID(), false));

		LOGGER.info("Endless Paintings initialized (diskQuota={} MiB, createPermission={})",
				serverConfig.diskQuotaBytes() / (1024L * 1024L),
				serverConfig.createPermission());
	}

	public static Path getServerConfigPath() {
		return FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + "-server.json");
	}

	public static ServerConfig getServerConfig() {
		return serverConfig;
	}

	public static void setServerConfig(ServerConfig config) {
		serverConfig = config;
	}

	public static @Nullable WorldImageStorage getWorldStorage() {
		return worldStorage;
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
