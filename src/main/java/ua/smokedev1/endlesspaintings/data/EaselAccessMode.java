package ua.smokedev1.endlesspaintings.data;

public enum EaselAccessMode {
	PRIVATE("private"),
	TRUSTED("trusted"),
	PUBLIC("public");

	private final String id;

	EaselAccessMode(String id) {
		this.id = id;
	}

	public String id() {
		return id;
	}

	public String translationKey() {
		return "access_mode.endless_paintings." + id;
	}

	public static EaselAccessMode byOrdinalSafe(int ordinal) {
		EaselAccessMode[] all = values();
		if (ordinal < 0 || ordinal >= all.length) {
			return PRIVATE;
		}
		return all[ordinal];
	}
}
