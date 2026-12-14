package ua.smokedev1.endlesspaintings;

import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import ua.smokedev1.endlesspaintings.config.ServerConfig;
import ua.smokedev1.endlesspaintings.data.FitMode;
import ua.smokedev1.endlesspaintings.data.FrameStyle;
import ua.smokedev1.endlesspaintings.data.PaintingData;
import ua.smokedev1.endlesspaintings.data.PaintingSize;
import ua.smokedev1.endlesspaintings.entity.PaintingNbtSanitizer;
import ua.smokedev1.endlesspaintings.network.payload.FinishPaintingPayload;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Step 2 Prototype & Data Integrity Tests:
 * - FrameStyle registry order (8 materials + FRAMELESS last) & stable IDs
 * - Graceful fallback to OAK on missing/unknown/corrupt IDs (Codec, StreamCodec, T-18 NBT)
 * - ServerConfig allowedFrameStyles validation (rejects spoofed/disallowed IDs)
 * - FinishPaintingPayload round-trip with frameStyleId
 */
class FrameSystemPrototypeTest {

	@Test
	void registryOrderHasTwentyFourMaterialsAndFramelessLast() {
		FrameStyle[] all = FrameStyle.values();
		assertEquals(25, all.length);
		assertEquals(FrameStyle.OAK, all[0]);
		assertEquals(FrameStyle.FRAMELESS, all[all.length - 1]);
		assertEquals(24, FrameStyle.materialStyles().size());
		assertNotNull(FrameStyle.SOUL_FIRE.glowTexture());
		assertNotNull(FrameStyle.END_CHORUS.glowTexture());
		assertNotNull(FrameStyle.END_CRYSTAL.glowTexture());
		assertNotNull(FrameStyle.PRISMARINE.glowTexture());
		assertNotNull(FrameStyle.SCULK.glowTexture());
		assertNotNull(FrameStyle.FESTIVE_GARLAND.glowTexture());
		assertNotNull(FrameStyle.FROST_ICE.glowTexture());
		assertNull(FrameStyle.FRAMELESS.sheetTexture(), "FRAMELESS must have 0 texture budget");
		for (FrameStyle s : FrameStyle.materialStyles()) {
			assertNotNull(s.sheetTexture(), s + " must have a sheet texture");
			assertEquals(s, FrameStyle.tryByName(s.getSerializedName()).orElseThrow());
		}
	}

	@Test
	void albumDataEnforcesCapSigningImmutabilityAndAntiDupe() {
		String hash = "c".repeat(64);
		PaintingData p = PaintingData.sanitized(hash, 2, 2, FitMode.STRETCH, "Art", UUID.randomUUID(), "Artist",
				0f, 0f, 1f, 1f, FrameStyle.GOLD, 10L, false);
		assertTrue(p.asCopy().copy());

		var album = ua.smokedev1.endlesspaintings.data.AlbumData.empty();
		for (int i = 0; i < 20; i++) {
			album = album.withAdded(p);
		}
		assertEquals(16, album.paintings().size(), "Album capped at 16 paintings");
		album = album.withRemoved(0);
		assertEquals(15, album.paintings().size());

		var signed = album.withSigned("My Gallery", UUID.randomUUID(), "Curator");
		assertTrue(signed.signed());
		assertEquals("My Gallery", signed.title());
		// Signed album is immutable (cannot add or remove paintings!)
		assertEquals(15, signed.withAdded(p).paintings().size());
		assertEquals(15, signed.withRemoved(0).paintings().size());
	}

	@Test
	void albumActionPayloadRoundTrips() {
		var albOrig = new ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload((byte) 0, (byte) 1, -1, "Catalog");
		FriendlyByteBuf b2 = new FriendlyByteBuf(Unpooled.buffer());
		ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload.STREAM_CODEC.encode(b2, albOrig);
		assertEquals(albOrig, ua.smokedev1.endlesspaintings.network.payload.AlbumActionPayload.STREAM_CODEC.decode(b2));
	}

	@Test
	void unknownOrDeletedFrameStyleFallsBackToOakWithoutCrashing() {
		// Codec decode of unknown/deleted style (e.g. old "emerald" or garbage)
		var decoded = FrameStyle.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonPrimitive("deleted_style_xyz"));
		assertTrue(decoded.result().isPresent(), "Unknown style must not fail Codec decode");
		assertEquals(FrameStyle.OAK, decoded.result().get(), "Fallback must be OAK, never FRAMELESS");

		// StreamCodec round-trip of unknown ID
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		buf.writeUtf("nonexistent_frame");
		FrameStyle streamDecoded = FrameStyle.STREAM_CODEC.decode(buf);
		assertEquals(FrameStyle.OAK, streamDecoded);

		// T-18 NBT Sanitizer handles missing, unknown, and wrong-type FrameStyle tags
		CompoundTag missingTag = new CompoundTag();
		missingTag.putByte("facing", (byte) 0);
		missingTag.putByte("PaintingWidth", (byte) 2);
		missingTag.putByte("PaintingHeight", (byte) 2);
		var rMissing = PaintingNbtSanitizer.validateAndSanitize(missingTag);
		assertEquals(FrameStyle.OAK, rMissing.data().frameStyle());

		CompoundTag unknownTag = missingTag.copy();
		unknownTag.putString("FrameStyle", "ancient_deleted_frame");
		var rUnknown = PaintingNbtSanitizer.validateAndSanitize(unknownTag);
		assertEquals(FrameStyle.OAK, rUnknown.data().frameStyle());
		assertTrue(rUnknown.hadCorruption(), "Unknown FrameStyle must emit a T-18 warning");

		CompoundTag wrongTypeTag = missingTag.copy();
		wrongTypeTag.putInt("FrameStyle", 12345);
		var rWrongType = PaintingNbtSanitizer.validateAndSanitize(wrongTypeTag);
		assertEquals(FrameStyle.OAK, rWrongType.data().frameStyle());
		assertTrue(rWrongType.hadCorruption());
	}

	@Test
	void nbtPreservesValidFrameStyleIncludingFrameless() {
		for (FrameStyle style : FrameStyle.values()) {
			CompoundTag tag = new CompoundTag();
			tag.putByte("facing", (byte) 1);
			tag.putByte("PaintingWidth", (byte) 3);
			tag.putByte("PaintingHeight", (byte) 2);
			tag.putString("FrameStyle", style.getSerializedName());
			var parsed = PaintingNbtSanitizer.validateAndSanitize(tag);
			assertFalse(parsed.hadCorruption(), "Valid style " + style + " should have no warnings");
			assertEquals(style, parsed.data().frameStyle());
		}
	}

	@Test
	void serverConfigAllowedFrameStylesRejectsSpoofedAndDisallowedIds() throws Exception {
		ServerConfig restricted = new ServerConfig(
				536_870_912L,
				ServerConfig.CreatePermission.ALL,
				2,
				List.of("oak", "iron", "gold")
		);
		assertEquals(Optional.of(FrameStyle.OAK), restricted.validateRequestedFrameStyle("oak"));
		assertEquals(Optional.of(FrameStyle.GOLD), restricted.validateRequestedFrameStyle("gold"));
		// Disallowed by config
		assertTrue(restricted.validateRequestedFrameStyle("netherite").isEmpty());
		assertTrue(restricted.validateRequestedFrameStyle("frameless").isEmpty());
		// Spoofed / nonexistent
		assertTrue(restricted.validateRequestedFrameStyle("hacked_diamond").isEmpty());
		assertTrue(restricted.validateRequestedFrameStyle("").isEmpty());
		assertTrue(restricted.validateRequestedFrameStyle(null).isEmpty());

		// Persistence round-trip
		Path tmp = Files.createTempFile("ep-server-cfg-", ".json");
		try {
			ServerConfig.save(tmp, restricted);
			ServerConfig reloaded = ServerConfig.loadStrict(tmp);
			assertEquals(List.of("oak", "iron", "gold"), reloaded.allowedFrameStyles());
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	@Test
	void finishPaintingPayloadRoundTripsFrameStyle() {
		byte[] png = new byte[]{1, 2, 3, 4};
		FinishPaintingPayload orig = new FinishPaintingPayload(7, (byte) 3, "Gallery", "gold", png);
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
		FinishPaintingPayload.STREAM_CODEC.encode(buf, orig);
		FinishPaintingPayload decoded = FinishPaintingPayload.STREAM_CODEC.decode(buf);
		assertEquals(7, decoded.containerId());
		assertEquals((byte) 3, decoded.sizeIndex());
		assertEquals("Gallery", decoded.title());
		assertEquals("gold", decoded.frameStyleId());
		assertArrayEquals(png, decoded.pngBytes());
	}

	@Test
	void paintingDataWithFrameAndEraseResetWorkCorrectly() {
		String hash = "b".repeat(64);
		PaintingData framed = PaintingData.sanitized(
				hash, 2, 2, FitMode.STRETCH, "Test", UUID.randomUUID(), "Artist",
				0f, 0f, 1f, 1f, FrameStyle.GOLD, 100L, false
		);
		assertEquals(FrameStyle.GOLD, framed.frameStyle());
		assertEquals(FrameStyle.FRAMELESS, framed.withFrame(FrameStyle.FRAMELESS).frameStyle());
		assertEquals(FrameStyle.FRAMELESS, PaintingData.empty().frameStyle(), "Newly created/empty painting starts FRAMELESS");
		assertEquals(FrameStyle.FRAMELESS, framed.asCopy().frameStyle(), "Copied painting starts FRAMELESS");
		assertTrue(PaintingSize.values().length >= 8, "All 8+ painting sizes must remain intact");
		for (int[] dim : new int[][]{{1,1},{2,1},{1,2},{2,2},{3,2},{4,3},{3,3},{4,4}}) {
			assertTrue(PaintingSize.fromDimensions(dim[0], dim[1]).isPresent(), "Missing required size " + dim[0] + "x" + dim[1]);
		}
	}
}
