package ua.smokedev1.endlesspaintings.image;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Validates raw image bytes (magic bytes, pre-decode dimension & pixel bomb check),
 * decodes under a dedicated watchdog timeout, applies JPEG EXIF orientation,
 * composites transparency onto warm linen (#E8DFCE), resizes to maxOutputSide,
 * re-encodes to clean metadata-free PNG, generates <= 128px thumbnail, and computes SHA-256.
 */
public final class ImageValidatorAndEncoder {
	public static final Color TRANSPARENCY_CANVAS_BG = new Color(232, 223, 206); // #E8DFCE warm unbleached linen
	public static final int THUMBNAIL_MAX_SIDE = 128;
	public static final int THUMBNAIL_MAX_BYTES = 65_536; // 64 KiB

	static {
		System.setProperty("java.awt.headless", "true");
		ImageIO.setUseCache(false);
	}

	public enum ImageFormat {
		PNG("png"),
		JPEG("jpeg"),
		GIF("gif");

		private final String readerFormat;

		ImageFormat(String readerFormat) {
			this.readerFormat = readerFormat;
		}

		public String readerFormat() {
			return readerFormat;
		}
	}

	public record EncodedImage(
			String sha256,
			byte[] pngBytes,
			byte[] thumbnailPngBytes,
			int width,
			int height,
			boolean wasAnimatedGif
	) {
	}

	public static final class ImageValidationException extends Exception {
		private final String errorKey;

		public ImageValidationException(String errorKey, String message) {
			super(message);
			this.errorKey = errorKey;
		}

		public ImageValidationException(String errorKey, String message, Throwable cause) {
			super(message, cause);
			this.errorKey = errorKey;
		}

		public String errorKey() {
			return errorKey;
		}
	}

	private static final ExecutorService DECODE_WATCHDOG_POOL = new java.util.concurrent.ThreadPoolExecutor(
			0, 4, 30L, TimeUnit.SECONDS,
			new java.util.concurrent.LinkedBlockingQueue<>(32),
			r -> {
				Thread t = new Thread(r, "endless-paintings-decode");
				t.setDaemon(true);
				return t;
			},
			new java.util.concurrent.ThreadPoolExecutor.AbortPolicy()
	);

	private ImageValidatorAndEncoder() {
	}

	public static ImageFormat detectFormat(byte[] data) throws ImageValidationException {
		if (data == null || data.length < 12) {
			throw new ImageValidationException("error.not_an_image", "File too small to be a valid image");
		}
		// PNG: 89 50 4E 47 0D 0A 1A 0A
		if ((data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G'
				&& data[4] == 0x0D && data[5] == 0x0A && data[6] == 0x1A && data[7] == 0x0A) {
			return ImageFormat.PNG;
		}
		// JPEG: FF D8 FF
		if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
			return ImageFormat.JPEG;
		}
		// GIF: GIF87a or GIF89a
		if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8'
				&& (data[4] == '7' || data[4] == '9') && data[5] == 'a') {
			return ImageFormat.GIF;
		}
		// WebP: RIFF....WEBP
		if (data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
				&& data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
			throw new ImageValidationException("error.unsupported_webp", "WebP format is not supported");
		}
		throw new ImageValidationException("error.not_an_image", "Unsupported or non-image file format");
	}

	public static EncodedImage validateAndEncode(
			byte[] rawBytes,
			int maxInputWidth,
			int maxInputHeight,
			long maxInputPixels,
			int maxOutputSide,
			int decodeTimeoutMs
	) throws ImageValidationException {
		ImageFormat format = detectFormat(rawBytes);
		int exifOrientation = format == ImageFormat.JPEG ? readJpegExifOrientation(rawBytes) : 1;

		AtomicReference<ImageReader> activeReader = new AtomicReference<>();
		Future<DecodedFrame> future = DECODE_WATCHDOG_POOL.submit(() ->
				decodeFirstFrame(rawBytes, format, maxInputWidth, maxInputHeight, maxInputPixels, activeReader));

		DecodedFrame decoded;
		try {
			decoded = future.get(decodeTimeoutMs, TimeUnit.MILLISECONDS);
		} catch (TimeoutException e) {
			ImageReader r = activeReader.get();
			if (r != null) {
				try {
					r.abort();
				} catch (Throwable ignored) {
				}
			}
			future.cancel(true);
			throw new ImageValidationException("error.timeout", "Image decoding timed out after " + decodeTimeoutMs + " ms");
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			future.cancel(true);
			throw new ImageValidationException("error.timeout", "Image decoding interrupted", e);
		} catch (ExecutionException e) {
			Throwable cause = e.getCause();
			if (cause instanceof ImageValidationException ive) {
				throw ive;
			}
			throw new ImageValidationException("error.corrupt_image", "Image decode failed: " + (cause != null ? cause.getMessage() : e.getMessage()), cause);
		}

		BufferedImage img = decoded.image();
		if (exifOrientation >= 2 && exifOrientation <= 8) {
			img = applyExifOrientation(img, exifOrientation);
		}

		// Resize proportionally if larger than maxOutputSide, and composite transparency onto warm linen #E8DFCE
		int targetW = img.getWidth();
		int targetH = img.getHeight();
		if (targetW > maxOutputSide || targetH > maxOutputSide) {
			double scale = Math.min((double) maxOutputSide / targetW, (double) maxOutputSide / targetH);
			targetW = Math.max(1, (int) Math.round(targetW * scale));
			targetH = Math.max(1, (int) Math.round(targetH * scale));
		}

		BufferedImage cleanOpaque = renderOpaqueOnCanvas(img, targetW, targetH);
		byte[] pngBytes = encodePng(cleanOpaque);
		byte[] thumbBytes = generateThumbnail(cleanOpaque);
		String sha256 = sha256Hex(pngBytes);

		return new EncodedImage(sha256, pngBytes, thumbBytes, targetW, targetH, decoded.wasAnimatedGif());
	}

	private record DecodedFrame(BufferedImage image, boolean wasAnimatedGif) {
	}

	private static DecodedFrame decodeFirstFrame(
			byte[] rawBytes,
			ImageFormat format,
			int maxInputWidth,
			int maxInputHeight,
			long maxInputPixels,
			AtomicReference<ImageReader> activeReaderRef
	) throws ImageValidationException {
		Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format.readerFormat());
		if (!readers.hasNext()) {
			throw new ImageValidationException("error.corrupt_image", "No ImageReader for format " + format);
		}
		ImageReader reader = readers.next();
		activeReaderRef.set(reader);

		try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(rawBytes))) {
			if (iis == null) {
				throw new ImageValidationException("error.corrupt_image", "Could not open image stream");
			}
			reader.setInput(iis, true, true);

			// Decompression bomb check BEFORE decoding pixels!
			int w = reader.getWidth(0);
			int h = reader.getHeight(0);
			if (w <= 0 || h <= 0) {
				throw new ImageValidationException("error.corrupt_image", "Non-positive image dimensions");
			}
			long pixels = (long) w * (long) h;
			if (w > maxInputWidth || h > maxInputHeight || pixels > maxInputPixels) {
				throw new ImageValidationException("error.dimensions_too_large",
						"Image dimensions " + w + "x" + h + " exceed server limits");
			}

			// Memory safety guard: 4 bytes/pixel must stay well within max JVM heap
			long estimatedDecodeBytes = pixels * 4L;
			long maxHeap = Runtime.getRuntime().maxMemory();
			if (maxHeap != Long.MAX_VALUE && estimatedDecodeBytes > maxHeap / 4L) {
				throw new ImageValidationException("error.dimensions_too_large",
						"Image exceeds safe JVM memory budget");
			}

			BufferedImage image = reader.read(0);
			if (image == null) {
				throw new ImageValidationException("error.corrupt_image", "Decoded image was null");
			}

			boolean animatedGif = format == ImageFormat.GIF && hasMultipleGifFrames(rawBytes);
			return new DecodedFrame(image, animatedGif);
		} catch (ImageValidationException e) {
			throw e;
		} catch (OutOfMemoryError e) {
			throw new ImageValidationException("error.dimensions_too_large", "Image exhausted memory during decode", e);
		} catch (Throwable e) {
			// Handles IIOException, CMMException (CMYK), RasterFormatException, truncated JPEG, etc.
			throw new ImageValidationException("error.corrupt_image", "Corrupt or unsupported image encoding: " + e.getMessage(), e);
		} finally {
			activeReaderRef.set(null);
			try {
				reader.dispose();
			} catch (Throwable ignored) {
			}
		}
	}

	private static BufferedImage renderOpaqueOnCanvas(BufferedImage src, int targetW, int targetH) {
		BufferedImage out = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		try {
			g.setColor(TRANSPARENCY_CANVAS_BG);
			g.fillRect(0, 0, targetW, targetH);
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			g.drawImage(src, 0, 0, targetW, targetH, null);
		} finally {
			g.dispose();
		}
		return out;
	}

	private static byte[] generateThumbnail(BufferedImage cleanOpaque) throws ImageValidationException {
		int maxSide = THUMBNAIL_MAX_SIDE;
		for (int attempt = 0; attempt < 2; attempt++) {
			int w = cleanOpaque.getWidth();
			int h = cleanOpaque.getHeight();
			int tw = w;
			int th = h;
			if (w > maxSide || h > maxSide) {
				double scale = Math.min((double) maxSide / w, (double) maxSide / h);
				tw = Math.max(1, (int) Math.round(w * scale));
				th = Math.max(1, (int) Math.round(h * scale));
			}
			BufferedImage thumb = renderOpaqueOnCanvas(cleanOpaque, tw, th);
			byte[] bytes = encodePng(thumb);
			if (bytes.length <= THUMBNAIL_MAX_BYTES) {
				return bytes;
			}
			maxSide = 80;
		}
		throw new ImageValidationException("error.corrupt_image", "Could not fit thumbnail under 64 KiB");
	}

	private static byte[] encodePng(BufferedImage img) throws ImageValidationException {
		ByteArrayOutputStream baos = new ByteArrayOutputStream(16_384);
		try {
			// Same maximum deflate setting the client uses, so a re-encoded draft is not larger than what was sent
			java.util.Iterator<javax.imageio.ImageWriter> writers = ImageIO.getImageWritersByFormatName("png");
			if (writers.hasNext()) {
				javax.imageio.ImageWriter writer = writers.next();
				try (javax.imageio.stream.MemoryCacheImageOutputStream out = new javax.imageio.stream.MemoryCacheImageOutputStream(baos)) {
					writer.setOutput(out);
					javax.imageio.ImageWriteParam param = writer.getDefaultWriteParam();
					if (param.canWriteCompressed()) {
						param.setCompressionMode(javax.imageio.ImageWriteParam.MODE_EXPLICIT);
						param.setCompressionQuality(0.0f);
					}
					writer.write(null, new javax.imageio.IIOImage(img, null, null), param);
				} finally {
					writer.dispose();
				}
			} else if (!ImageIO.write(img, "png", baos)) {
				throw new ImageValidationException("error.corrupt_image", "PNG writer unavailable");
			}
		} catch (IOException e) {
			throw new ImageValidationException("error.corrupt_image", "Failed to encode clean PNG", e);
		}
		return baos.toByteArray();
	}

	public static String sha256Hex(byte[] bytes) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			byte[] digest = md.digest(bytes);
			StringBuilder sb = new StringBuilder(64);
			for (byte b : digest) {
				sb.append(Character.forDigit((b >> 4) & 0xF, 16));
				sb.append(Character.forDigit(b & 0xF, 16));
			}
			return sb.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 unavailable", e);
		}
	}

	/**
	 * Lightweight pure-Java JPEG EXIF Orientation (tag 0x0112) reader.
	 * Returns 1..8 (1 = normal) without loading any external library.
	 */
	static int readJpegExifOrientation(byte[] jpeg) {
		if (jpeg == null || jpeg.length < 16 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
			return 1;
		}
		int pos = 2;
		while (pos + 4 < jpeg.length) {
			if ((jpeg[pos] & 0xFF) != 0xFF) {
				return 1;
			}
			int marker = jpeg[pos + 1] & 0xFF;
			pos += 2;
			if (marker == 0xDA || marker == 0xD9) {
				break; // SOS or EOI
			}
			if (pos + 2 > jpeg.length) break;
			int segLen = ((jpeg[pos] & 0xFF) << 8) | (jpeg[pos + 1] & 0xFF);
			if (segLen < 2 || pos + segLen > jpeg.length) break;

			if (marker == 0xE1 && segLen >= 16) { // APP1
				int exifStart = pos + 2;
				if (jpeg[exifStart] == 'E' && jpeg[exifStart + 1] == 'x' && jpeg[exifStart + 2] == 'i'
						&& jpeg[exifStart + 3] == 'f' && jpeg[exifStart + 4] == 0 && jpeg[exifStart + 5] == 0) {
					int tiff = exifStart + 6;
					int segEnd = pos + segLen;
					if (tiff + 8 > segEnd) return 1;
					boolean littleEndian;
					if (jpeg[tiff] == 'I' && jpeg[tiff + 1] == 'I') {
						littleEndian = true;
					} else if (jpeg[tiff] == 'M' && jpeg[tiff + 1] == 'M') {
						littleEndian = false;
					} else {
						return 1;
					}
					long ifdOffset = Integer.toUnsignedLong(readUInt32(jpeg, tiff + 4, littleEndian));
					if (ifdOffset < 8L || (long) tiff + ifdOffset + 2L > segEnd) return 1;
					int ifdPos = (int) ((long) tiff + ifdOffset);
					int count = readUInt16(jpeg, ifdPos, littleEndian);
					int entryPos = ifdPos + 2;
					for (int i = 0; i < count && entryPos + 12 <= segEnd; i++, entryPos += 12) {
						int tag = readUInt16(jpeg, entryPos, littleEndian);
						if (tag == 0x0112) {
							int orientation = readUInt16(jpeg, entryPos + 8, littleEndian);
							return (orientation >= 1 && orientation <= 8) ? orientation : 1;
						}
					}
				}
			}
			pos += segLen;
		}
		return 1;
	}

	private static int readUInt16(byte[] b, int off, boolean le) {
		return le ? ((b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8))
				: (((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF));
	}

	private static int readUInt32(byte[] b, int off, boolean le) {
		return le ? ((b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16) | ((b[off + 3] & 0xFF) << 24))
				: (((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16) | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF));
	}

	static BufferedImage applyExifOrientation(BufferedImage src, int orientation) {
		int w = src.getWidth();
		int h = src.getHeight();
		boolean swapDims = orientation >= 5 && orientation <= 8;
		int newW = swapDims ? h : w;
		int newH = swapDims ? w : h;

		AffineTransform tx = new AffineTransform();
		switch (orientation) {
			case 2 -> { // Flip horizontal
				tx.scale(-1.0, 1.0);
				tx.translate(-w, 0);
			}
			case 3 -> { // Rotate 180
				tx.translate(w, h);
				tx.rotate(Math.PI);
			}
			case 4 -> { // Flip vertical
				tx.scale(1.0, -1.0);
				tx.translate(0, -h);
			}
			case 5 -> { // Transpose
				tx.rotate(Math.PI / 2);
				tx.scale(1.0, -1.0);
			}
			case 6 -> { // Rotate 90 CW
				tx.translate(h, 0);
				tx.rotate(Math.PI / 2);
			}
			case 7 -> { // Transverse
				tx.scale(-1.0, 1.0);
				tx.translate(-h, 0);
				tx.translate(0, w);
				tx.rotate(3 * Math.PI / 2);
			}
			case 8 -> { // Rotate 270 CW (90 CCW)
				tx.translate(0, w);
				tx.rotate(3 * Math.PI / 2);
			}
			default -> {
				return src;
			}
		}

		BufferedImage dst = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = dst.createGraphics();
		try {
			g.drawImage(src, tx, null);
		} finally {
			g.dispose();
		}
		return dst;
	}

	/**
	 * Lightweight check for whether a GIF stream has > 1 image descriptor block (animated GIF).
	 */
	private static boolean hasMultipleGifFrames(byte[] gif) {
		if (gif.length < 14) return false;
		int packed = gif[10] & 0xFF;
		int pos = 13;
		if ((packed & 0x80) != 0) {
			int gctSize = 3 * (1 << ((packed & 0x07) + 1));
			pos += gctSize;
		}
		int frames = 0;
		while (pos < gif.length) {
			int blockId = gif[pos++] & 0xFF;
			if (blockId == 0x3B) { // Trailer
				break;
			} else if (blockId == 0x2C) { // Image Descriptor
				frames++;
				if (frames > 1) return true;
				if (pos + 9 > gif.length) break;
				int imgPacked = gif[pos + 8] & 0xFF;
				pos += 9;
				if ((imgPacked & 0x80) != 0) {
					pos += 3 * (1 << ((imgPacked & 0x07) + 1));
				}
				if (pos >= gif.length) break;
				pos++; // LZW min code size
				pos = skipGifSubBlocks(gif, pos);
			} else if (blockId == 0x21) { // Extension
				if (pos >= gif.length) break;
				pos++; // Extension label
				pos = skipGifSubBlocks(gif, pos);
			} else {
				break;
			}
		}
		return false;
	}

	/**
	 * Counts how many pixels in a PNG differ from the blank linen background (#E8DFCE).
	 * Used to compute the exact pixel paint cost of a finished painting for the Copy Table.
	 */
	public static int countPaintedPixels(byte[] pngBytes) {
		if (pngBytes == null || pngBytes.length == 0) {
			return 0;
		}
		try {
			BufferedImage bi = ImageIO.read(new ByteArrayInputStream(pngBytes));
			if (bi == null) {
				return 0;
			}
			int bgRgb = TRANSPARENCY_CANVAS_BG.getRGB() & 0x00FFFFFF;
			int w = bi.getWidth();
			int h = bi.getHeight();
			int painted = 0;
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					if ((bi.getRGB(x, y) & 0x00FFFFFF) != bgRgb) {
						painted++;
					}
				}
			}
			return painted;
		} catch (Exception e) {
			return 0;
		}
	}

	/**
	 * Extracts up to {@code maxColors} used colors from a PNG image for copying a painting's palette.
	 */
	public static java.util.List<Integer> extractPalette(byte[] pngBytes, int maxColors) {
		if (pngBytes == null || pngBytes.length == 0 || maxColors <= 0) {
			return java.util.List.of();
		}
		try {
			BufferedImage bi = ImageIO.read(new ByteArrayInputStream(pngBytes));
			if (bi == null) {
				return java.util.List.of();
			}
			int w = bi.getWidth();
			int h = bi.getHeight();
			int[] argb = new int[w * h];
			bi.getRGB(0, 0, w, h, argb, 0, w);
			return ua.smokedev1.endlesspaintings.util.PixelArtGeometry.extractPalette(argb, maxColors);
		} catch (Exception e) {
			return java.util.List.of();
		}
	}

	private static int skipGifSubBlocks(byte[] gif, int pos) {
		while (pos < gif.length) {
			int len = gif[pos++] & 0xFF;
			if (len == 0) break;
			pos += len;
		}
		return pos;
	}
}
