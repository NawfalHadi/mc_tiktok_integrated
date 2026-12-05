package com.tiktoksimpleinteraction.viewer;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

public final class ViewerData {
	private final String uniqueId;
	private final UUID tabProfileId;
	private final String profileName;
	private String displayName;
	private ViewerRole role;
	private int points;
	private long lastSeenEpochMs;

	public ViewerData(String uniqueId, String displayName, int initialPoints, ViewerRole role) {
		this.uniqueId = normalizeKey(uniqueId);
		this.displayName = (displayName == null || displayName.isBlank()) ? uniqueId : displayName;
		this.tabProfileId = UUID.nameUUIDFromBytes(("tiktok_viewer:" + this.uniqueId).getBytes(StandardCharsets.UTF_8));
		this.profileName = buildProfileName(this.uniqueId);
		this.role = role == null ? ViewerRole.NONE : role;
		this.points = Math.max(0, initialPoints);
		this.lastSeenEpochMs = System.currentTimeMillis();
	}

	public ViewerData(String uniqueId, String displayName, int initialPoints) {
		this(uniqueId, displayName, initialPoints, ViewerRole.NONE);
	}

	public static String normalizeKey(String rawUsername) {
		if (rawUsername == null) {
			return "unknown";
		}
		String trimmed = rawUsername.trim();
		if (trimmed.startsWith("@")) {
			trimmed = trimmed.substring(1);
		}
		return trimmed.toLowerCase(Locale.ROOT);
	}

	private static String buildProfileName(String key) {
		String sanitized = key.replaceAll("[^a-zA-Z0-9_]", "");
		if (sanitized.isEmpty()) {
			sanitized = "viewer";
		}
		String prefixed = "tt_" + sanitized;
		return prefixed.length() <= 16 ? prefixed : prefixed.substring(0, 16);
	}

	public String getUniqueId() {
		return uniqueId;
	}

	public UUID getTabProfileId() {
		return tabProfileId;
	}

	public String getProfileName() {
		return profileName;
	}

	public String getDisplayName() {
		return displayName;
	}

	public void setDisplayName(String displayName) {
		if (displayName != null && !displayName.isBlank()) {
			this.displayName = displayName;
		}
	}

	public ViewerRole getRole() {
		return role == null ? ViewerRole.NONE : role;
	}

	public void mergeRole(ViewerRole incoming) {
		if (incoming != null && incoming.getPriority() > getRole().getPriority()) {
			this.role = incoming;
		}
	}

	public void setRole(ViewerRole role) {
		this.role = role == null ? ViewerRole.NONE : role;
	}

	public int getPoints() {
		return points;
	}

	public void addPoints(int delta) {
		this.points = Math.max(0, this.points + delta);
		touch();
	}

	public void setPoints(int points) {
		this.points = Math.max(0, points);
		touch();
	}

	public long getLastSeenEpochMs() {
		return lastSeenEpochMs;
	}

	public void touch() {
		this.lastSeenEpochMs = System.currentTimeMillis();
	}
}
