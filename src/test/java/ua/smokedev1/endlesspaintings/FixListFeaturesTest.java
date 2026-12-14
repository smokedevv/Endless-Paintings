package ua.smokedev1.endlesspaintings;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.smokedev1.endlesspaintings.block.VelvetRopeSpanBlock;
import ua.smokedev1.endlesspaintings.block.VelvetStanchionBlockEntity;
import ua.smokedev1.endlesspaintings.config.ServerConfig;
import ua.smokedev1.endlesspaintings.data.EaselPaintData;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.data.PaintBucketData;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.data.PaletteData;
import ua.smokedev1.endlesspaintings.entity.PaintingNbtSanitizer;
import ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder;
import ua.smokedev1.endlesspaintings.network.payload.SyncPaletteItemPayload;
import ua.smokedev1.endlesspaintings.network.payload.SyncServerConfigPayload;
import ua.smokedev1.endlesspaintings.util.PixelArtGeometry;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class FixListFeaturesTest {

	@Test
	void paintBucketAndEaselPaintDataUseMaxAmountAndClamp() {
		var buf = Unpooled.buffer();
		PaintBucketData bucket = new PaintBucketData(1500, 8192, false);
		PaintBucketData.STREAM_CODEC.encode(buf, bucket);
		PaintBucketData decodedBucket = PaintBucketData.STREAM_CODEC.decode(buf);
		assertEquals(1500, decodedBucket.amount());
		assertEquals(8192, decodedBucket.maxAmount());
		assertFalse(decodedBucket.infinite());

		// Over-capacity amount clamps safely to maxAmount
		PaintBucketData clamped = PaintBucketData.sanitized(99999, 2048, false);
		assertEquals(2048, clamped.amount());
		assertEquals(2048, clamped.maxAmount());

		// Infinite bucket does not drain on withAdded
		PaintBucketData inf = new PaintBucketData(0, 4096, true);
		assertEquals(inf, inf.withAdded(-500));

		// EaselPaintData maxAmount round-trip
		var buf2 = Unpooled.buffer();
		EaselPaintData paint = new EaselPaintData(2048);
		EaselPaintData.STREAM_CODEC.encode(buf2, paint);
		assertEquals(2048, EaselPaintData.STREAM_CODEC.decode(buf2).maxAmount());
	}

	@Test
	void serverConfigRefundPaintOnUndoPersistsAndSyncs(@TempDir Path tempDir) throws Exception {
		assertTrue(ServerConfig.defaults().refundPaintOnUndo());

		Path cfgPath = tempDir.resolve("server.json");
		Files.writeString(cfgPath, """
				{
				  "refundPaintOnUndo": false
				}
				""");
		ServerConfig loaded = ServerConfig.loadOrCreate(cfgPath);
		assertFalse(loaded.refundPaintOnUndo());

		var buf = Unpooled.buffer();
		SyncServerConfigPayload.STREAM_CODEC.encode(buf, new SyncServerConfigPayload(false));
		SyncServerConfigPayload decoded = SyncServerConfigPayload.STREAM_CODEC.decode(buf);
		assertFalse(decoded.refundPaintOnUndo());
	}

	@Test
	void customPixelResolutionAndPaintedPixelsPreserveAcrossNbtAndCopy() {
		String hash = "b".repeat(64);
		PaintingData data = PaintingData.sanitized(
				hash, 2, 2, FitMode.STRETCH, "Tiny Art", UUID.randomUUID(), "Artist",
				0f, 0f, 1f, 1f, FrameStyle.OAK, 1733356800L, false,
				10, 10, 42
		);
		assertEquals(2, data.widthBlocks());
		assertEquals(2, data.heightBlocks());
		assertEquals(10, data.effectivePixelWidth());
		assertEquals(10, data.effectivePixelHeight());
		assertEquals(42, data.paintedPixels());

		PaintingData copy = data.asCopy();
		assertTrue(copy.copy());
		assertEquals(10, copy.effectivePixelWidth());
		assertEquals(10, copy.effectivePixelHeight());
		assertEquals(42, copy.paintedPixels());

		for (int w = 1; w <= 4; w++) {
			for (int h = 1; h <= 4; h++) {
				assertTrue(PaintingSize.fromDimensions(w, h).isPresent(), "Missing block size " + w + "x" + h);
			}
		}

		CompoundTag tag = new CompoundTag();
		tag.putByte("facing", (byte) Direction.NORTH.get2DDataValue());
		tag.putString("PaintingHash", hash);
		tag.putByte("PaintingWidth", (byte) 2);
		tag.putByte("PaintingHeight", (byte) 2);
		tag.putByte("FitMode", (byte) FitMode.STRETCH.ordinal());
		tag.putInt("PixelWidth", 10);
		tag.putInt("PixelHeight", 10);
		tag.putInt("PaintedPixels", 42);

		var parsed = PaintingNbtSanitizer.validateAndSanitize(tag);
		assertFalse(parsed.hadCorruption());
		assertEquals(10, parsed.data().effectivePixelWidth());
		assertEquals(10, parsed.data().effectivePixelHeight());
		assertEquals(42, parsed.data().paintedPixels());
	}

	@Test
	void countPaintedPixelsAndExtractPaletteWorkCleanly() throws Exception {
		BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
		int linen = ImageValidatorAndEncoder.TRANSPARENCY_CANVAS_BG.getRGB() & 0x00FFFFFF;
		for (int y = 0; y < 10; y++) {
			for (int x = 0; x < 10; x++) {
				img.setRGB(x, y, linen);
			}
		}
		img.setRGB(0, 0, 0xCC2222);
		img.setRGB(1, 0, 0xCC2222);
		img.setRGB(2, 0, 0x22AA44);
		img.setRGB(3, 0, 0x2244CC);
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageIO.write(img, "png", baos);
		byte[] png = baos.toByteArray();

		assertEquals(4, ImageValidatorAndEncoder.countPaintedPixels(png));
		List<Integer> extracted = ImageValidatorAndEncoder.extractPalette(png, PaletteData.MAX_COLORS);
		assertEquals(List.of(0xFFCC2222, 0xFF22AA44, 0xFF2244CC), extracted);
	}

	@Test
	void paletteDataAndSyncPayloadRoundTrip() {
		PaletteData pal = PaletteData.sanitized("Sunset Vibes", List.of(0xFFAA3311, 0xFF224488, 0xFFEED07A));
		var buf = Unpooled.buffer();
		SyncPaletteItemPayload.STREAM_CODEC.encode(buf, new SyncPaletteItemPayload(pal));
		SyncPaletteItemPayload decoded = SyncPaletteItemPayload.STREAM_CODEC.decode(buf);
		assertEquals("Sunset Vibes", decoded.palette().name());
		assertEquals(3, decoded.palette().colors().size());
		assertEquals(0xFFAA3311, decoded.palette().colors().get(0));
	}

	@Test
	void allWoodFramesAndFestiveBellAnimationExist() {
		for (String wood : List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "bamboo", "warped")) {
			assertTrue(FrameStyle.tryByName(wood).isPresent(), "Missing wood FrameStyle: " + wood);
		}
		assertEquals(4, FrameStyle.FESTIVE_GARLAND.animationFrameCount());
		for (int f = 0; f < 4; f++) {
			assertNotNull(FrameStyle.FESTIVE_GARLAND.sheetTexture(f));
			assertNotNull(FrameStyle.FESTIVE_GARLAND.glowTexture(f));
		}
	}

	@Test
	void diagonalAndSlopedRopeSpansHaveCollisionCells() {
		// Diagonal 3x3 span has intermediate cells
		List<BlockPos> diag = VelvetStanchionBlockEntity.computeSpanCells(new BlockPos(0, 64, 0), new BlockPos(3, 64, 3));
		assertFalse(diag.isEmpty());
		assertTrue(diag.contains(new BlockPos(1, 64, 1)));
		assertTrue(diag.contains(new BlockPos(2, 64, 2)));
		assertEquals(VelvetRopeSpanBlock.SpanShape.DIAG_POS,
				VelvetStanchionBlockEntity.shapeForEndpoints(new BlockPos(0, 64, 0), new BlockPos(3, 64, 3)));

		// Sloped (stairs) span has intermediate cells
		List<BlockPos> sloped = VelvetStanchionBlockEntity.computeSpanCells(new BlockPos(0, 64, 0), new BlockPos(3, 65, 0));
		assertFalse(sloped.isEmpty());
		assertEquals(VelvetRopeSpanBlock.SpanShape.X,
				VelvetStanchionBlockEntity.shapeForEndpoints(new BlockPos(0, 64, 0), new BlockPos(3, 65, 0)));
	}

	@Test
	void circleMasks1Through8MatchExactReferenceShapes() {
		int[] expectedCounts = {1, 4, 5, 12, 21, 24, 37, 52};
		for (int d = 1; d <= 8; d++) {
			int count = 0;
			for (int y = 0; y < d; y++) {
				for (int x = 0; x < d; x++) {
					boolean hit = PixelArtGeometry.isCircleMaskPixel(d, x, y);
					assertEquals(hit, PixelArtGeometry.isCircleMaskPixel(d, d - 1 - x, y), "H symmetry d=" + d);
					assertEquals(hit, PixelArtGeometry.isCircleMaskPixel(d, x, d - 1 - y), "V symmetry d=" + d);
					if (hit) count++;
				}
			}
			assertEquals(expectedCounts[d - 1], count, "Pixel count mismatch for diameter " + d);
		}
	}

	@Test
	void circleBoundsSupportCtrlCenterAndShiftSquare() {
		assertArrayEquals(new int[]{10, 20, 18, 24},
				PixelArtGeometry.computeShapeBounds(10, 20, 18, 24, false, false));

		int[] sq = PixelArtGeometry.computeShapeBounds(10, 20, 18, 24, false, true);
		assertEquals(sq[2] - sq[0], sq[3] - sq[1]);
		assertArrayEquals(new int[]{10, 20, 18, 28}, sq);

		assertArrayEquals(new int[]{2, 16, 18, 24},
				PixelArtGeometry.computeShapeBounds(10, 20, 18, 24, true, false));

		assertArrayEquals(new int[]{2, 12, 18, 28},
				PixelArtGeometry.computeShapeBounds(10, 20, 18, 24, true, true));
	}

	@Test
	void lineAndResizePreserveArtCleanly() {
		Set<Long> pts = new HashSet<>();
		PixelArtGeometry.forEachLinePixel(0, 0, 5, 0, 3, (x, y) -> pts.add((((long) x) << 32) ^ (y & 0xFFFFFFFFL)));
		assertTrue(pts.size() >= 18);

		int[] src = new int[10 * 10];
		java.util.Arrays.fill(src, 0xFF112233);
		int[] scaled = PixelArtGeometry.resizeLayer(src, 10, 10, 20, 20, 0xFFE8DFCE, true);
		assertEquals(20 * 20, scaled.length);
		for (int c : scaled) {
			assertEquals(0xFF112233, c);
		}
	}

	@Test
	void dynamicRopeCollisionHugsExactCatenaryWithoutProtruding() {
		// Non-45° 3:2 diagonal rope: (0,64,0) -> (3,64,2)
		BlockPos a = new BlockPos(0, 64, 0);
		BlockPos b = new BlockPos(3, 64, 2);
		List<BlockPos> cells = ua.smokedev1.endlesspaintings.block.RopeCollisionHelper.computeSpanCells(a, b);
		assertFalse(cells.isEmpty());
		assertTrue(cells.contains(new BlockPos(1, 64, 0)));
		assertTrue(cells.contains(new BlockPos(1, 64, 1)));

		// In cell (1,64,0), the 3:2 rope only crosses near z ~ 0.8..1.0 and x ~ 0.0..0.35, never near (0.8, 0.1)
		var shape = ua.smokedev1.endlesspaintings.block.RopeCollisionHelper.buildRopeShapeInBlock(
				new BlockPos(1, 64, 0), java.util.Collections.singletonList(new BlockPos[]{a, b}), true);
		assertFalse(shape.isEmpty());
		for (var box : shape.toAabbs()) {
			assertTrue(box.minZ > 0.55, "Collision box should not protrude into empty low-Z half: " + box);
			assertTrue(box.maxX < 0.65, "Collision box should not protrude into empty high-X half: " + box);
		}
	}

	@Test
	void ropeCutProjectionFindsExactInteractionFraction() {
		BlockPos a = new BlockPos(0, 64, 0);
		BlockPos b = new BlockPos(4, 64, 0);
		var nearA = ua.smokedev1.endlesspaintings.block.RopeCollisionHelper.projectPointOntoRope(
				a, b, new net.minecraft.world.phys.Vec3(1.1, 64.6, 0.5));
		var nearB = ua.smokedev1.endlesspaintings.block.RopeCollisionHelper.projectPointOntoRope(
				a, b, new net.minecraft.world.phys.Vec3(3.9, 64.6, 0.5));
		var mid = ua.smokedev1.endlesspaintings.block.RopeCollisionHelper.projectPointOntoRope(
				a, b, new net.minecraft.world.phys.Vec3(2.5, 64.4, 0.5));

		assertTrue(nearA.t() < 0.25, "Cut near post A should project near t=0, got " + nearA.t());
		assertTrue(nearB.t() > 0.75, "Cut near post B should project near t=1, got " + nearB.t());
		assertEquals(0.5, mid.t(), 0.08, "Cut at center should project near t=0.5");
	}

	@Test
	void paintingDataClampsExtremeTimestampsWithoutDateTimeCrash() {
		PaintingData d = PaintingData.sanitized(
				"0".repeat(64), 1, 1, FitMode.CONTAIN, "Test", null, "Author",
				0F, 0F, 1F, 1F, FrameStyle.OAK, Long.MAX_VALUE, false);
		assertDoesNotThrow(() -> java.time.Instant.ofEpochSecond(d.createdAtEpochSec()));
		assertTrue(d.createdAtEpochSec() <= 253_402_300_799L);
	}

	@Test
	void malformedJpegExifOffsetOverflowDoesNotThrowArrayIndexOutOfBounds() {
		// Crafted JPEG SOI + APP1 Exif header with 32-bit signed-overflow IFD offset 0x7FFFFFF5
		byte[] crafted = new byte[]{
				(byte) 0xFF, (byte) 0xD8,
				(byte) 0xFF, (byte) 0xE1, 0x00, 0x18,
				'E', 'x', 'i', 'f', 0x00, 0x00,
				'M', 'M', 0x00, 0x2A,
				0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xF5,
				0x00, 0x00, 0x00, 0x00, 0x00, 0x00
		};
		assertThrows(ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder.ImageValidationException.class,
				() -> ua.smokedev1.endlesspaintings.image.ImageValidatorAndEncoder.validateAndEncode(
						crafted, 128, 128, 16_384L, 128, 1000));
	}

	@Test
	void imageTransferManagerRejectsZeroProgressAckPinningAndCapsPerPlayerQueue() {
		long[] clock = {1_000L};
		byte[] bigImg = new byte[ua.smokedev1.endlesspaintings.network.ImageTransferManager.CHUNK_SIZE * 10];
		var mgr = new ua.smokedev1.endlesspaintings.network.ImageTransferManager(
				h -> false,
				h -> true,
				h -> java.util.Optional.of(bigImg),
				(u, c) -> {},
				(u, m) -> {},
				() -> clock[0]
		);
		java.util.UUID p1 = java.util.UUID.randomUUID();
		String h0 = "a".repeat(64);
		mgr.onRequestImage(p1, h0);
		assertEquals(1, mgr.activeTransferCount());
		mgr.tick();
		mgr.onChunkAck(p1, h0, 0);
		// Repeated zero-progress ACK=0 must NOT refresh lastActivityMs past SILENT_CLIENT_TIMEOUT_MS
		clock[0] += ua.smokedev1.endlesspaintings.network.ImageTransferManager.SILENT_CLIENT_TIMEOUT_MS + 500L;
		mgr.onChunkAck(p1, h0, 0);
		mgr.tick();
		assertEquals(0, mgr.activeTransferCount(), "Zero-progress ACK must not pin transfer indefinitely");

		// Per-player queue cap prevents 1 player from exhausting global queue
		for (int i = 0; i < 20; i++) {
			clock[0] += 150L; // stay under 10 req/sec
			String hx = String.format("%064x", i + 1);
			mgr.onRequestImage(p1, hx);
		}
		assertTrue(mgr.queuedTransferCount() <= ua.smokedev1.endlesspaintings.network.ImageTransferManager.MAX_QUEUE_PER_PLAYER,
				"Single player queued " + mgr.queuedTransferCount() + " > MAX_QUEUE_PER_PLAYER");
	}
}
