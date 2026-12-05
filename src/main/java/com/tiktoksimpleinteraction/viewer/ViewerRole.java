package com.tiktoksimpleinteraction.viewer;

import io.github.jwdeveloper.tiktok.api.data.models.users.User;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * TikTok viewer role badge priority: HOST > MOD > SUB > NONE.
 */
public enum ViewerRole {
	NONE("", ChatFormatting.GRAY, 0),
	SUB("[SUB] ", ChatFormatting.GOLD, 1),
	MOD("[MOD] ", ChatFormatting.GREEN, 2),
	HOST("[HOST] ", ChatFormatting.RED, 3);

	private final String badgeText;
	private final ChatFormatting color;
	private final int priority;

	ViewerRole(String badgeText, ChatFormatting color, int priority) {
		this.badgeText = badgeText;
		this.color = color;
		this.priority = priority;
	}

	public boolean hasBadge() {
		return this != NONE;
	}

	public int getPriority() {
		return priority;
	}

	public Component toBadgeComponent() {
		if (!hasBadge()) {
			return Component.empty();
		}
		return Component.literal(badgeText).withStyle(color, ChatFormatting.BOLD);
	}

	public static ViewerRole fromTikTokUser(@Nullable User user) {
		if (user == null) {
			return NONE;
		}
		if (user.isLiveHost()) {
			return HOST;
		}
		if (user.isModerator() || user.isAdmin()) {
			return MOD;
		}
		if (user.isSubscriber()) {
			return SUB;
		}
		return NONE;
	}

	public static ViewerRole fromString(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return NONE;
		}
		return switch (raw.trim().toLowerCase(Locale.ROOT)) {
			case "host" -> HOST;
			case "mod", "moderator", "admin" -> MOD;
			case "sub", "subscriber" -> SUB;
			default -> NONE;
		};
	}
}
