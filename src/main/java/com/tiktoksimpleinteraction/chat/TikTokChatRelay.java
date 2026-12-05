package com.tiktoksimpleinteraction.chat;

import com.tiktoksimpleinteraction.viewer.ViewerData;
import com.tiktoksimpleinteraction.viewer.ViewerTabManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;

/**
 * Formats and broadcasts TikTok chat messages into Minecraft chat so they look
 * just like in-game player messages while still clearly identifying TikTok viewers.
 */
public final class TikTokChatRelay {
	private static final int CHAT_POINTS = 5;

	private TikTokChatRelay() {
	}

	public static void relayChatMessage(
		MinecraftServer server,
		ViewerTabManager tabManager,
		String uniqueId,
		String displayName,
		String message
	) {
		if (server == null || message == null || message.isBlank()) {
			return;
		}

		ViewerData viewer = tabManager.registerOrAddPoints(server, uniqueId, displayName, CHAT_POINTS);
		int rank = tabManager.getRankOf(viewer.getUniqueId());

		Component hoverText = Component.empty()
			.append(Component.literal("TikTok Viewer\n").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal("@" + viewer.getUniqueId() + "\n").withStyle(ChatFormatting.AQUA))
			.append(Component.literal("Rank: #" + rank + " | Points: " + viewer.getPoints()).withStyle(ChatFormatting.YELLOW));

		MutableComponent badge = Component.literal("[TT] ")
			.withStyle(style -> style
				.withColor(ChatFormatting.AQUA)
				.withBold(true)
				.withHoverEvent(new HoverEvent.ShowText(hoverText))
			);

		Component chatLine = Component.empty()
			.append(Component.literal("<").withStyle(ChatFormatting.WHITE))
			.append(badge)
			.append(Component.literal(viewer.getDisplayName()).withStyle(ChatFormatting.WHITE))
			.append(Component.literal("> ").withStyle(ChatFormatting.WHITE))
			.append(Component.literal(message).withStyle(ChatFormatting.WHITE));

		server.getPlayerList().broadcastSystemMessage(chatLine, false);
	}
}
