package ua.smokedev1.endlesspaintings.image;

import org.junit.jupiter.api.Test;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 3 Security & Behavioral Tests for ImageValidatorAndEncoder.
 */
class ImageValidatorAndEncoderTest {

	private static byte[] makeImage(int w, int h, int type, String fmt, Color fill) throws Exception {
		BufferedImage img = new BufferedImage(w, h, type);
		Graphics2D g = img.createGraphics();
		g.setColor(fill);
		g.fillRect(0, 0, w, h);
		g.dispose();
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		assertTrue(ImageIO.write(img, fmt, baos));
		return baos.toByteArray();
	}

	@Test
	void validPngJpegGifEncodedWithThumbnailAndResize() throws Exception {
		byte[] png = makeImage(300, 150, BufferedImage.TYPE_INT_RGB, "png", Color.BLUE);
		byte[] jpg = makeImage(120, 80, BufferedImage.TYPE_INT_RGB, "jpg", Color.RED);
		byte[] gif = makeImage(64, 64, BufferedImage.TYPE_INT_RGB, "gif", Color.GREEN);

		ImageValidatorAndEncoder.EncodedImage resPng = ImageValidatorAndEncoder.validateAndEncode(png, 4096, 4096, 16_000_000L, 128, 5000);
		assertEquals(128, resPng.width());
		assertEquals(64, resPng.height());
		assertEquals(64, resPng.sha256().length());
		assertTrue(resPng.thumbnailPngBytes().length > 0 && resPng.thumbnailPngBytes().length <= 65_536);
		assertFalse(resPng.wasAnimatedGif());

		ImageValidatorAndEncoder.EncodedImage resJpg = ImageValidatorAndEncoder.validateAndEncode(jpg, 4096, 4096, 16_000_000L, 1024, 5000);
		assertEquals(120, resJpg.width());
		assertEquals(80, resJpg.height());

		ImageValidatorAndEncoder.EncodedImage resGif = ImageValidatorAndEncoder.validateAndEncode(gif, 4096, 4096, 16_000_000L, 1024, 5000);
		assertEquals(64, resGif.width());
		assertFalse(resGif.wasAnimatedGif());
	}

	@Test
	void rejectsWebpFakeExtensionAndCorruptTruncatedJpeg() throws Exception {
		byte[] fakeWebp = "RIFF\u0024\u0000\u0000\u0000WEBPVP8 12345678".getBytes(StandardCharsets.ISO_8859_1);
		assertEquals("error.unsupported_webp", assertThrows(ImageValidatorAndEncoder.ImageValidationException.class,
				() -> ImageValidatorAndEncoder.validateAndEncode(fakeWebp, 4096, 4096, 16_000_000L, 1024, 5000)).errorKey());

		byte[] htmlAsPng = "<html><body>not a png</body></html>".getBytes(StandardCharsets.UTF_8);
		assertEquals("error.not_an_image", assertThrows(ImageValidatorAndEncoder.ImageValidationException.class,
				() -> ImageValidatorAndEncoder.validateAndEncode(htmlAsPng, 4096, 4096, 16_000_000L, 1024, 5000)).errorKey());

		byte[] validJpg = makeImage(64, 64, BufferedImage.TYPE_INT_RGB, "jpg", Color.ORANGE);
		byte[] truncatedJpg = Arrays.copyOf(validJpg, validJpg.length / 4);
		assertEquals("error.corrupt_image", assertThrows(ImageValidatorAndEncoder.ImageValidationException.class,
				() -> ImageValidatorAndEncoder.validateAndEncode(truncatedJpg, 4096, 4096, 16_000_000L, 1024, 5000)).errorKey());
	}

	@Test
	void rejectsPngDecompressionBombBeforeDecoding() {
		// Craft a minimal valid PNG header claiming 65000 x 65000 (4.2 billion pixels = ~16 GB raw!)
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		png.writeBytes(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
		ByteBuffer ihdr = ByteBuffer.allocate(13);
		ihdr.putInt(65000);
		ihdr.putInt(65000);
		ihdr.put((byte) 8); // bit depth
		ihdr.put((byte) 2); // RGB
		ihdr.put((byte) 0);
		ihdr.put((byte) 0);
		ihdr.put((byte) 0);
		writePngChunk(png, "IHDR", ihdr.array());
		writePngChunk(png, "IEND", new byte[0]);

		ImageValidatorAndEncoder.ImageValidationException ex = assertThrows(
				ImageValidatorAndEncoder.ImageValidationException.class,
				() -> ImageValidatorAndEncoder.validateAndEncode(png.toByteArray(), 4096, 4096, 16_777_216L, 1024, 5000)
		);
		assertEquals("error.dimensions_too_large", ex.errorKey());
	}

	@Test
	void transparencyCompositedOntoWarmLinenCanvasInBothFullAndThumbnail() throws Exception {
		BufferedImage transparent = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		// Leave (0,0) fully transparent (alpha=0), paint (16,16) solid red
		transparent.setRGB(16, 16, 0xFFFF0000);
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageIO.write(transparent, "png", baos);

		ImageValidatorAndEncoder.EncodedImage res = ImageValidatorAndEncoder.validateAndEncode(
				baos.toByteArray(), 4096, 4096, 16_000_000L, 1024, 5000);

		BufferedImage full = ImageIO.read(new ByteArrayInputStream(res.pngBytes()));
		BufferedImage thumb = ImageIO.read(new ByteArrayInputStream(res.thumbnailPngBytes()));
		int expectedBg = ImageValidatorAndEncoder.TRANSPARENCY_CANVAS_BG.getRGB();
		assertEquals(expectedBg, full.getRGB(0, 0), "Full PNG transparent pixel must composite to #E8DFCE");
		assertEquals(expectedBg, thumb.getRGB(0, 0), "Thumbnail transparent pixel must match full PNG #E8DFCE");
	}

	@Test
	void exifOrientationAppliedBeforeStrippingMetadata() throws Exception {
		// Create a 40x20 JPEG with a bright green top-left pixel, then inject APP1 EXIF Orientation = 6 (90 deg CW)
		BufferedImage img = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setColor(Color.BLACK);
		g.fillRect(0, 0, 40, 20);
		g.setColor(Color.GREEN);
		g.fillRect(0, 0, 10, 10); // top-left corner
		g.dispose();

		ByteArrayOutputStream rawJpg = new ByteArrayOutputStream();
		ImageIO.write(img, "jpg", rawJpg);
		byte[] withExif = injectExifOrientation(rawJpg.toByteArray(), 6);

		assertEquals(6, ImageValidatorAndEncoder.readJpegExifOrientation(withExif));

		ImageValidatorAndEncoder.EncodedImage res = ImageValidatorAndEncoder.validateAndEncode(
				withExif, 4096, 4096, 16_000_000L, 1024, 5000);
		// 40x20 rotated 90 deg CW -> 20x40!
		assertEquals(20, res.width());
		assertEquals(40, res.height());

		// Top-left (0,0) rotated 90 CW moves to top-right (19,0)
		BufferedImage out = ImageIO.read(new ByteArrayInputStream(res.pngBytes()));
		Color topRight = new Color(out.getRGB(17, 2));
		assertTrue(topRight.getGreen() > 150 && topRight.getRed() < 80, "Green corner should rotate to top-right, got " + topRight);
	}

	@Test
	void animatedGifTakesFirstFrameOnly() throws Exception {
		// Build a real 2-frame animated GIF (frame 0 = red, frame 1 = blue)
		BufferedImage frame0 = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
		Graphics2D g0 = frame0.createGraphics();
		g0.setColor(Color.RED);
		g0.fillRect(0, 0, 16, 16);
		g0.dispose();

		BufferedImage frame1 = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
		Graphics2D g1 = frame1.createGraphics();
		g1.setColor(Color.BLUE);
		g1.fillRect(0, 0, 16, 16);
		g1.dispose();

		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
		try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
			writer.setOutput(ios);
			writer.prepareWriteSequence(null);
			IIOMetadata meta = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromBufferedImageType(BufferedImage.TYPE_INT_RGB), null);
			writer.writeToSequence(new IIOImage(frame0, null, meta), null);
			writer.writeToSequence(new IIOImage(frame1, null, meta), null);
			writer.endWriteSequence();
		} finally {
			writer.dispose();
		}

		ImageValidatorAndEncoder.EncodedImage res = ImageValidatorAndEncoder.validateAndEncode(
				baos.toByteArray(), 4096, 4096, 16_000_000L, 1024, 5000);
		assertTrue(res.wasAnimatedGif());
		BufferedImage out = ImageIO.read(new ByteArrayInputStream(res.pngBytes()));
		Color c = new Color(out.getRGB(8, 8));
		assertTrue(c.getRed() > 200 && c.getBlue() < 50, "Must decode frame 0 (red), got " + c);
	}

	@Test
	void indexedPaletteAnd16BitPngHandledCleanlyAndMetadataStripped() throws Exception {
		// Indexed / palette PNG
		byte[] r = {(byte) 255, 0};
		byte[] g = {0, (byte) 255};
		byte[] b = {0, 0};
		IndexColorModel cm = new IndexColorModel(1, 2, r, g, b);
		BufferedImage indexed = new BufferedImage(16, 16, BufferedImage.TYPE_BYTE_BINARY, cm);
		ByteArrayOutputStream indexedOut = new ByteArrayOutputStream();
		ImageIO.write(indexed, "png", indexedOut);

		ImageValidatorAndEncoder.EncodedImage resIdx = ImageValidatorAndEncoder.validateAndEncode(
				indexedOut.toByteArray(), 4096, 4096, 16_000_000L, 1024, 5000);
		assertEquals(16, resIdx.width());

		// 16-bit grayscale PNG (TYPE_USHORT_GRAY)
		BufferedImage png16 = new BufferedImage(16, 16, BufferedImage.TYPE_USHORT_GRAY);
		ByteArrayOutputStream png16Out = new ByteArrayOutputStream();
		ImageIO.write(png16, "png", png16Out);
		ImageValidatorAndEncoder.EncodedImage res16 = ImageValidatorAndEncoder.validateAndEncode(
				png16Out.toByteArray(), 4096, 4096, 16_000_000L, 1024, 5000);
		assertEquals(16, res16.width());

		// PNG with secret tEXt metadata payload -> must be stripped in re-encoded PNG
		byte[] basePng = makeImage(16, 16, BufferedImage.TYPE_INT_RGB, "png", Color.GRAY);
		ByteArrayOutputStream withText = new ByteArrayOutputStream();
		withText.write(basePng, 0, basePng.length - 12); // before IEND
		writePngChunk(withText, "tEXt", "Comment\0SECRET_PAYLOAD_12345".getBytes(StandardCharsets.ISO_8859_1));
		withText.write(basePng, basePng.length - 12, 12); // IEND

		ImageValidatorAndEncoder.EncodedImage cleaned = ImageValidatorAndEncoder.validateAndEncode(
				withText.toByteArray(), 4096, 4096, 16_000_000L, 1024, 5000);
		String cleanedStr = new String(cleaned.pngBytes(), StandardCharsets.ISO_8859_1);
		assertFalse(cleanedStr.contains("SECRET_PAYLOAD_12345"), "Re-encoded PNG must strip tEXt metadata");
	}

	private static void writePngChunk(ByteArrayOutputStream out, String type, byte[] data) {
		ByteBuffer len = ByteBuffer.allocate(4).putInt(data.length);
		out.writeBytes(len.array());
		byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
		out.writeBytes(typeBytes);
		out.writeBytes(data);
		CRC32 crc = new CRC32();
		crc.update(typeBytes);
		crc.update(data);
		out.writeBytes(ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
	}

	private static byte[] injectExifOrientation(byte[] jpeg, int orientation) {
		// Minimal APP1 Exif segment (big-endian TIFF, 1 IFD0 entry: tag 0x0112, type SHORT=3, count=1, value=orientation)
		ByteArrayOutputStream app1 = new ByteArrayOutputStream();
		app1.write(0xFF);
		app1.write(0xE1);
		byte[] tiffPayload = new byte[]{
				'E', 'x', 'i', 'f', 0, 0,
				'M', 'M', 0, 42, 0, 0, 0, 8,          // TIFF header (big-endian, IFD0 at offset 8)
				0, 1,                                  // 1 entry
				0x01, 0x12,                            // Tag: Orientation
				0, 3,                                  // Type: SHORT
				0, 0, 0, 1,                            // Count: 1
				0, (byte) orientation, 0, 0,           // Value (left-aligned in 4 bytes for big-endian SHORT)
				0, 0, 0, 0                             // Next IFD = 0
		};
		int segLen = tiffPayload.length + 2;
		app1.write((segLen >> 8) & 0xFF);
		app1.write(segLen & 0xFF);
		app1.writeBytes(tiffPayload);

		ByteArrayOutputStream out = new ByteArrayOutputStream(jpeg.length + app1.size());
		out.write(jpeg, 0, 2); // SOI (FF D8)
		out.writeBytes(app1.toByteArray());
		out.write(jpeg, 2, jpeg.length - 2);
		return out.toByteArray();
	}
}
