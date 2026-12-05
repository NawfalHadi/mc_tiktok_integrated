package com.tiktoksimpleinteraction.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persistent streamer settings stored at config/tiktok_simple_interaction/config.json.
 * Saves EulerStream API key, last connected TikTok username, auto-reconnect preference,
 * corner Live HUD toggle, and point values across Minecraft restarts.
 */
public final class ModConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path configFile;
	private ConfigData data = new ConfigData();

	public ModConfig() {
		GiftLocalStorage.init();
		this.configFile = GiftLocalStorage.getRootDir().resolve("config.json");
		load();
	}

	public synchronized @Nullable String getApiKey() {
		return (data.apiKey == null || data.apiKey.isBlank()) ? null : data.apiKey;
	}

	public synchronized void setApiKey(@Nullable String apiKey) {
		data.apiKey = (apiKey == null || apiKey.isBlank()) ? "" : apiKey.trim();
		save();
	}

	public synchronized @Nullable String getLastUsername() {
		return (data.lastUsername == null || data.lastUsername.isBlank()) ? null : data.lastUsername;
	}

	public synchronized void setLastUsername(@Nullable String username) {
		data.lastUsername = (username == null || username.isBlank()) ? "" : username.trim();
		save();
	}

	public synchronized boolean isAutoReconnect() {
		return data.autoReconnect;
	}

	public synchronized void setAutoReconnect(boolean autoReconnect) {
		data.autoReconnect = autoReconnect;
		save();
	}

	public synchronized boolean isShowLiveHud() {
		return data.showLiveHud;
	}

	public synchronized void setShowLiveHud(boolean showLiveHud) {
		data.showLiveHud = showLiveHud;
		save();
	}

	public synchronized int getPointsPerChat() {
		return Math.max(0, data.pointsPerChat);
	}

	public synchronized int getPointsPerShare() {
		return Math.max(0, data.pointsPerShare);
	}

	public synchronized int getPointsPerFollow() {
		return Math.max(0, data.pointsPerFollow);
	}

	public synchronized int getPointsPerLike() {
		return Math.max(0, data.pointsPerLike);
	}

	public synchronized int getPointsPerJoin() {
		return Math.max(0, data.pointsPerJoin);
	}

	public synchronized void load() {
		if (!Files.isRegularFile(configFile)) {
			save();
			return;
		}
		try {
			String json = Files.readString(configFile, StandardCharsets.UTF_8);
			ConfigData loaded = GSON.fromJson(json, ConfigData.class);
			if (loaded != null) {
				this.data = loaded;
			}
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to load config.json from {}", configFile, e);
		}
	}

	public synchronized void save() {
		try {
			Files.createDirectories(configFile.getParent());
			Files.writeString(configFile, GSON.toJson(data), StandardCharsets.UTF_8);
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to save config.json to {}", configFile, e);
		}
	}

	private static final class ConfigData {
		String apiKey = "";
		String lastUsername = "";
		boolean autoReconnect = true;
		boolean showLiveHud = true;
		int pointsPerChat = 5;
		int pointsPerShare = 10;
		int pointsPerFollow = 15;
		int pointsPerLike = 1;
		int pointsPerJoin = 1;
	}
}
