package ua.smokedev1.endlesspaintings.command;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import ua.smokedev1.endlesspaintings.EndlessPaintingsMod;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.entity.CustomPaintingEntity;
import ua.smokedev1.endlesspaintings.image.WorldImageStorage;
import ua.smokedev1.endlesspaintings.registry.ModBlocks;
import ua.smokedev1.endlesspaintings.registry.ModItems;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Step 7 Verification Showcase Builder (/ep_showcase) and auto-setup for the "FramesShowcase" world.
 * Builds a floating Creative Gallery Pavilion with:
 * - All 8 material styles x SMALL (1x1), MEDIUM (2x2), LARGE (4x4) on 4 test paintings (light/dark/green/busy)
 * - Frameless 2x2 edge-to-edge seamless mural + 90-degree corner wall + double-sided wall + torches
 * - Bare vanilla Painting for direct comparison
 * - Placed Easel + Blank Canvases + Paint Bucket right in front of the player
 */
public final class FrameShowcaseCommand {
	private static final BlockPos MARKER_POS = new BlockPos(0, 99, 0);

	private FrameShowcaseCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("ep_showcase")
				.requires(src -> src.hasPermission(EndlessPaintingsMod.getServerConfig().adminPermissionLevel()))
				.executes(ctx -> {
					ServerPlayer player = ctx.getSource().getPlayerOrException();
					buildGallery(player.serverLevel(), player);
					ctx.getSource().sendSuccess(() -> Component.literal("Built Endless Paintings Frames Showcase Gallery!"), false);
					return 1;
				}));
	}

	public static void registerAutoJoinHook() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			String levelName = server.getWorldData().getLevelName();
			if (!"FramesShowcase".equalsIgnoreCase(levelName)) {
				return;
			}
			ServerPlayer player = handler.getPlayer();
			server.execute(() -> {
				ServerLevel level = player.serverLevel();
				if (!level.getBlockState(MARKER_POS).is(Blocks.GOLD_BLOCK)) {
					buildGallery(level, player);
				} else {
					player.setGameMode(GameType.CREATIVE);
					player.teleportTo(level, 18.5, 101.0, 2.5, 180.0F, 0.0F);
				}
			});
		});
	}

	private static void buildGallery(ServerLevel level, ServerPlayer player) {
		WorldImageStorage storage = EndlessPaintingsMod.getWorldStorage();
		if (storage == null) return;

		String[] hashes = new String[]{
				storeTestImage(storage, "light", player),
				storeTestImage(storage, "dark", player),
				storeTestImage(storage, "green", player),
				storeTestImage(storage, "busy", player)
		};

		// 1. Floating clean gallery floor (x: -4..84, z: -10..12, y: 100) + marker at (0, 99, 0)
		level.setBlock(MARKER_POS, Blocks.GOLD_BLOCK.defaultBlockState(), 3);
		for (int x = -4; x <= 84; x++) {
			for (int z = -10; z <= 12; z++) {
				level.setBlock(new BlockPos(x, 100, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
				for (int y = 101; y <= 112; y++) {
					level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
				}
			}
		}

		// 2. Main Gallery Wall at z = -8 (facing SOUTH), height y = 101..110, x = -2..82 (fits all 16 material styles!)
		for (int x = -2; x <= 82; x++) {
			for (int y = 101; y <= 110; y++) {
				level.setBlock(new BlockPos(x, y, -8), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), 3);
			}
		}
		// 90-degree East Corner Wall at x = 82, z = -8..10 (facing WEST)
		for (int z = -8; z <= 10; z++) {
			for (int y = 101; y <= 108; y++) {
				level.setBlock(new BlockPos(82, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
			}
		}
		// Velvet Rope Stanchions along the museum walkway (z = -5): posts every 3 blocks with stretched ropes,
		// leaving an open entrance between x = 15 and x = 24
		java.util.List<BlockPos> posts = new java.util.ArrayList<>();
		for (int x = 0; x <= 78; x += 3) {
			if (x > 15 && x < 24) continue;
			BlockPos p = new BlockPos(x, 101, -5);
			level.setBlock(p, ModBlocks.VELVET_STANCHION.defaultBlockState(), 3);
			posts.add(p);
		}
		for (int i = 0; i + 1 < posts.size(); i++) {
			ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity.connectPair(level, posts.get(i), posts.get(i + 1));
		}
		// Double-sided partition wall at x = 14..22, z = 6 (paintings on NORTH and SOUTH faces!)
		for (int x = 14; x <= 22; x++) {
			for (int y = 101; y <= 105; y++) {
				level.setBlock(new BlockPos(x, y, 6), Blocks.OAK_PLANKS.defaultBlockState(), 3);
			}
		}
		// Warm torches along gallery for day/night/torch lighting test
		for (int x = 0; x <= 80; x += 7) {
			level.setBlock(new BlockPos(x, 109, -7), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.SOUTH), 3);
		}

		// 3. Place ALL 16 material styles on Main Wall: 4x4 LARGE (top), 2x2 MEDIUM (mid-left), 1x1 SMALL (low-right)
		var materials = FrameStyle.materialStyles();
		for (int i = 0; i < materials.size(); i++) {
			FrameStyle style = materials.get(i);
			int bx = i * 5;
			String h4 = hashes[i % 4];
			String h2 = hashes[(i + 1) % 4];
			String h1 = hashes[(i + 2) % 4];

			// 4x4 LARGE tier (y = 105..108, anchor at bottom-left-ish center)
			spawnPainting(level, new BlockPos(bx + 1, 105, -7), Direction.SOUTH, 4, 4, style, h4, player);
			// 2x2 MEDIUM tier (y = 102..103)
			spawnPainting(level, new BlockPos(bx, 102, -7), Direction.SOUTH, 2, 2, style, h2, player);
			// 1x1 SMALL tier (y = 102)
			spawnPainting(level, new BlockPos(bx + 3, 102, -7), Direction.SOUTH, 1, 1, style, h1, player);
		}

		// 4. East 90-degree Corner Wall: FRAMELESS 2x2 seamless edge-to-edge mural (four 1x1 panels touching!)
		spawnPainting(level, new BlockPos(81, 103, -4), Direction.WEST, 1, 1, FrameStyle.FRAMELESS, hashes[0], player);
		spawnPainting(level, new BlockPos(81, 103, -3), Direction.WEST, 1, 1, FrameStyle.FRAMELESS, hashes[0], player);
		spawnPainting(level, new BlockPos(81, 102, -4), Direction.WEST, 1, 1, FrameStyle.FRAMELESS, hashes[0], player);
		spawnPainting(level, new BlockPos(81, 102, -3), Direction.WEST, 1, 1, FrameStyle.FRAMELESS, hashes[0], player);
		// Plus 3x2 Gold & 4x3 Copper on East Wall
		spawnPainting(level, new BlockPos(81, 102, 1), Direction.WEST, 3, 2, FrameStyle.GOLD, hashes[1], player);
		spawnPainting(level, new BlockPos(81, 102, 6), Direction.WEST, 4, 3, FrameStyle.COPPER, hashes[3], player);
		// Bare vanilla painting for direct comparison
		Painting.create(level, new BlockPos(81, 105, -1), Direction.WEST).ifPresent(level::addFreshEntity);

		// 5. Both sides of partition wall (NORTH and SOUTH faces)
		spawnPainting(level, new BlockPos(17, 102, 5), Direction.NORTH, 2, 2, FrameStyle.FESTIVE_GARLAND, hashes[1], player);
		spawnPainting(level, new BlockPos(17, 102, 7), Direction.SOUTH, 2, 2, FrameStyle.FROST_ICE, hashes[1], player);

		// 6. Easel Atelier station + hotbar items
		level.setBlock(new BlockPos(18, 101, 0), ModBlocks.EASEL.defaultBlockState(), 3);
		player.setGameMode(GameType.CREATIVE);
		player.getInventory().setItem(0, new ItemStack(ModItems.BLANK_CANVAS, 16));
		player.getInventory().setItem(1, new ItemStack(ModItems.EASEL_PAINT, 1));
		player.getInventory().setItem(2, new ItemStack(ModItems.ARTIST_ALBUM, 1));
		player.getInventory().setItem(3, new ItemStack(ModItems.VELVET_STANCHION, 16));
		player.getInventory().setItem(4, new ItemStack(ModItems.FESTIVE_GARLAND_FRAME, 1));
		player.getInventory().setItem(5, new ItemStack(ModItems.FROST_ICE_FRAME, 1));
		player.getInventory().setItem(6, new ItemStack(ModItems.END_CHORUS_FRAME, 1));
		player.getInventory().setItem(7, new ItemStack(ModItems.SCULK_FRAME, 1));
		player.getInventory().setItem(8, new ItemStack(Items.SHEARS, 1));

		// Teleport player directly facing the Main Gallery Wall
		player.teleportTo(level, 18.5, 101.0, 2.5, 180.0F, 0.0F);
		level.setDayTime(6000L);
	}

	private static void spawnPainting(ServerLevel level, BlockPos pos, Direction dir, int w, int h, FrameStyle style, String hash, ServerPlayer player) {
		PaintingData data = PaintingData.sanitized(
				hash, w, h, FitMode.STRETCH, style.getSerializedName() + " " + w + "x" + h,
				player.getUUID(), player.getGameProfile().getName(),
				0.0F, 0.0F, 1.0F, 1.0F, style, Instant.now().getEpochSecond(), false
		);
		CustomPaintingEntity entity = CustomPaintingEntity.create(level, pos, dir, data);
		level.addFreshEntity(entity);
	}

	private static String storeTestImage(WorldImageStorage storage, String kind, ServerPlayer player) {
		try {
			BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = img.createGraphics();
			if ("light".equals(kind)) {
				g.setColor(new Color(236, 242, 248));
				g.fillRect(0, 0, 64, 64);
				g.setColor(new Color(205, 218, 232));
				g.fillPolygon(new int[]{0, 26, 54}, new int[]{64, 24, 64}, 3);
				g.setColor(new Color(252, 236, 152));
				g.fillOval(42, 10, 12, 12);
			} else if ("dark".equals(kind)) {
				g.setColor(new Color(20, 24, 42));
				g.fillRect(0, 0, 64, 64);
				g.setColor(new Color(238, 230, 182));
				g.fillOval(26, 14, 14, 14);
				g.setColor(new Color(42, 48, 76));
				g.fillRect(0, 44, 64, 20);
			} else if ("green".equals(kind)) {
				g.setColor(new Color(52, 122, 62));
				g.fillRect(0, 0, 64, 64);
				g.setColor(new Color(88, 164, 78));
				g.fillOval(12, 12, 40, 40);
			} else {
				Color[] cols = {
						new Color(210, 68, 58), new Color(242, 186, 54), new Color(56, 134, 212),
						new Color(62, 168, 96), new Color(235, 224, 202), new Color(52, 42, 68)
				};
				for (int y = 0; y < 64; y += 8) {
					for (int x = 0; x < 64; x += 8) {
						g.setColor(cols[((x / 8) * 3 + (y / 8) * 5) % cols.length]);
						g.fillRect(x, y, 8, 8);
					}
				}
			}
			g.dispose();
			ByteArrayOutputStream baos = new ByteArrayOutputStream();
			ImageIO.write(img, "PNG", baos);
			byte[] bytes = baos.toByteArray();
			String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
			storage.storeIfAbsent(hash, bytes, 64, 64, player.getUUID(), player.getGameProfile().getName(),
					EndlessPaintingsMod.getServerConfig().diskQuotaBytes());
			return hash;
		} catch (Exception e) {
			EndlessPaintingsMod.LOGGER.warn("Failed to generate showcase test image '{}': {}", kind, e.getMessage());
			return "";
		}
	}
}
