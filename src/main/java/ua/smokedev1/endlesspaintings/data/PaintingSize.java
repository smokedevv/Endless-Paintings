package ua.smokedev1.endlesspaintings.data;

import java.util.Optional;

public enum PaintingSize {
	S1X1(1, 1, "1x1"),
	S2X1(2, 1, "2x1"),
	S1X2(1, 2, "1x2"),
	S2X2(2, 2, "2x2"),
	S3X2(3, 2, "3x2"),
	S4X3(4, 3, "4x3"),
	S3X3(3, 3, "3x3"),
	S4X4(4, 4, "4x4"),
	S4X2(4, 2, "4x2"),
	S2X3(2, 3, "2x3"),
	S2X4(2, 4, "2x4"),
	S3X1(3, 1, "3x1"),
	S1X3(1, 3, "1x3"),
	S1X4(1, 4, "1x4"),
	S3X4(3, 4, "3x4"),
	S4X1(4, 1, "4x1");

	private final int width;
	private final int height;
	private final String label;

	PaintingSize(int width, int height, String label) {
		this.width = width;
		this.height = height;
		this.label = label;
	}

	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	public String label() {
		return label;
	}

	public static Optional<PaintingSize> fromDimensions(int width, int height) {
		for (PaintingSize s : values()) {
			if (s.width == width && s.height == height) {
				return Optional.of(s);
			}
		}
		return Optional.empty();
	}

	public static PaintingSize byIndexSafe(int index) {
		PaintingSize[] all = values();
		if (index < 0 || index >= all.length) {
			return S1X1;
		}
		return all[index];
	}
}
