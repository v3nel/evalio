package fr.evalio.backend.featureflags;

public enum FeatureFlag {

	BETA_PROMOTION_COMPARISON("beta-promotion-comparison", false, true),
	GRADES_EXPORT("grades-export", false, false);

	private final String key;
	private final boolean defaultValue;
	private final boolean exposedToUi;

	FeatureFlag(String key, boolean defaultValue, boolean exposedToUi) {
		this.key = key;
		this.defaultValue = defaultValue;
		this.exposedToUi = exposedToUi;
	}

	public String key() {
		return key;
	}

	public boolean defaultValue() {
		return defaultValue;
	}

	public boolean exposedToUi() {
		return exposedToUi;
	}

}
