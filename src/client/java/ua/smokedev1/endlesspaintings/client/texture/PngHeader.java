package ua.smokedev1.endlesspaintings.client.texture;

/** Reads a PNG's size from its IHDR header so oversized images are rejected before they are decoded. */
public final class PngHeader {
	private static final byte[] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

	private PngHeader() {
	}

	/** True if {@code bytes} is a PNG whose width and height are both between 1 and {@code maxSide}. */
	public static boolean fitsWithin(byte[] bytes, int maxSide) {
		if (bytes == null || bytes.length < 24) return false;
		for (int i = 0; i < SIGNATURE.length; i++) {
			if (bytes[i] != SIGNATURE[i]) return false;
		}
		if (bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R') return false;
		long w = readUInt(bytes, 16);
		long h = readUInt(bytes, 20);
		return w >= 1 && h >= 1 && w <= maxSide && h <= maxSide;
	}

	private static long readUInt(byte[] b, int off) {
		return ((long) (b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16) | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
	}
}
