package com.tiktoksimpleinteraction.client.hud;

import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Renders a subtle, minimal top-left corner status badge when live or testing viewers,
 * showing connection state, streamer handle, viewer count, likes, and stream uptime.
 * Toggleable anytime via /tiktok hud toggle.
 */
public final class LiveStatusHudRenderer {
	private LiveStatusHudRenderer() {
	}

	public static void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getDebugOverlay().showDebugScreen() || !ClientStreamStatus.isShowHud()) {
			return;
		}

		boolean connected = ClientStreamStatus.isConnected();
		boolean connecting = ClientStreamStatus.isConnecting();
		int viewers = ClientStreamStatus.getLiveViewers();
		if (!connected && !connecting && viewers <= 0) {
			return;
		}

		MutableComponent line = Component.empty();
		int dotColor;

		if (connected) {
			dotColor = 0xFF3CE64A;
			line.append(Component.literal("LIVE ").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
			if (!ClientStreamStatus.getStreamerName().isBlank()) {
				line.append(Component.literal("@" + ClientStreamStatus.getStreamerName()).withStyle(ChatFormatting.AQUA));
			}
			line.append(Component.literal(" | ").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal(formatCount(viewers) + " viewers").withStyle(ChatFormatting.WHITE));

			if (ClientStreamStatus.getTotalLikes() > 0) {
				line.append(Component.literal(" | ").withStyle(ChatFormatting.DARK_GRAY))
					.append(Component.literal(formatCount(ClientStreamStatus.getTotalLikes()) + " likes").withStyle(ChatFormatting.LIGHT_PURPLE));
			}

			long startMs = ClientStreamStatus.getStreamStartEpochMs();
			if (startMs > 0L) {
				long elapsedSec = Math.max(0L, (System.currentTimeMillis() - startMs) / 1000L);
				line.append(Component.literal(" | ").withStyle(ChatFormatting.DARK_GRAY))
					.append(Component.literal(formatDuration(elapsedSec)).withStyle(ChatFormatting.GRAY));
			}
		} else if (connecting) {
			dotColor = 0xFFFFD13B;
			line.append(Component.literal("CONNECTING ").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
				.append(Component.literal("@" + ClientStreamStatus.getStreamerName() + "...").withStyle(ChatFormatting.WHITE));
		} else {
			dotColor = 0xFFFFD13B;
			line.append(Component.literal("TEST ").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
				.append(Component.literal("| ").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal(formatCount(viewers) + " viewers").withStyle(ChatFormatting.WHITE));
		}

		Font font = mc.font;
		int textW = font.width(line);
		int x = 6;
		int y = 6;
		int padX = 5;
		int dotArea = 9;
		int boxW = padX + dotArea + textW + padX;
		int boxH = 15;

		// Subtle translucent pill background + crisp dark border
		graphics.fill(x, y, x + boxW, y + boxH, 0x99101218);
		graphics.outline(x, y, boxW, boxH, 0xCC2C3240);

		// Glowing status dot
		graphics.fill(x + padX, y + 5, x + padX + 5, y + 10, dotColor);

		// Status text
		graphics.text(font, line, x + padX + dotArea, y + 4, 0xFFFFFFFF, true);
	}

	private static String formatCount(int n) {
		if (n >= 1_000_000) {
			return String.format("%.1fM", n / 1_000_000.0);
		}
		if (n >= 1_000) {
			return String.format("%.1fk", n / 1_000.0);
		}
		return String.valueOf(n);
	}

	private static String formatDuration(long totalSeconds) {
		long hours = totalSeconds / 3600;
		long minutes = (totalSeconds % 3600) / 60;
		long seconds = totalSeconds % 60;
		if (hours > 0) {
			return String.format("%d:%02d:%02d", hours, minutes, seconds);
		}
		return String.format("%02d:%02d", minutes, seconds);
	}
}
