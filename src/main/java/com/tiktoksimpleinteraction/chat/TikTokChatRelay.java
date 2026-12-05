package com.tiktoksimpleinteraction.chat;

import com.tiktoksimpleinteraction.viewer.ViewerData;
import com.tiktoksimpleinteraction.viewer.ViewerRole;
import com.tiktoksimpleinteraction.viewer.ViewerTabManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;

/**
 * Formats and broadcasts TikTok chat comments and stream share notices into Minecraft chat
 * with optional [HOST] / [MOD] / [SUB] viewer role badges.
 */
public final class TikTokChatRelay {
	private TikTokChatRelay() {
	}

	public static void relayChatMessage(
		MinecraftServer server,
		ViewerTabManager tabManager,
		String uniqueId,
		String displayName,
		String message,
		int pointsAwarded,
		ViewerRole role
	) {
		if (server == null || message == null || message.isBlank()) {
			return;
		}

		ViewerData viewer = tabManager.registerOrAddPoints(server, uniqueId, displayName, pointsAwarded, role);
		int rank = tabManager.getRankOf(viewer.getUniqueId());

		MutableComponent hoverText = Component.empty()
			.append(Component.literal("TikTok Viewer\n").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal("@" + viewer.getUniqueId() + "\n").withStyle(ChatFormatting.AQUA));
		if (viewer.getRole().hasBadge()) {
			hoverText.append(Component.literal("Role: ").withStyle(ChatFormatting.GRAY))
				.append(viewer.getRole().toBadgeComponent())
				.append(Component.literal("\n"));
		}
		hoverText.append(Component.literal("Rank: #" + rank + " | Points: " + viewer.getPoints()).withStyle(ChatFormatting.YELLOW));

		MutableComponent badge = Component.literal("[TT] ")
			.withStyle(style -> style
				.withColor(ChatFormatting.AQUA)
				.withBold(true)
				.withHoverEvent(new HoverEvent.ShowText(hoverText))
			);

		MutableComponent chatLine = Component.empty()
			.append(Component.literal("<").withStyle(ChatFormatting.WHITE))
			.append(badge);
		if (viewer.getRole().hasBadge()) {
			chatLine.append(viewer.getRole().toBadgeComponent());
		}
		chatLine.append(Component.literal(viewer.getDisplayName()).withStyle(ChatFormatting.WHITE))
			.append(Component.literal("> ").withStyle(ChatFormatting.WHITE))
			.append(Component.literal(message).withStyle(ChatFormatting.WHITE));

		server.getPlayerList().broadcastSystemMessage(chatLine, false);
	}

	public static void relayShareMessage(
		MinecraftServer server,
		ViewerTabManager tabManager,
		String uniqueId,
		String displayName,
		int totalShares,
		int pointsAwarded,
		ViewerRole role
	) {
		if (server == null) {
			return;
		}

		ViewerData viewer = tabManager.registerOrAddPoints(server, uniqueId, displayName, pointsAwarded, role);
		int rank = tabManager.getRankOf(viewer.getUniqueId());

		Component hoverText = Component.empty()
			.append(Component.literal("TikTok Stream Share\n").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD))
			.append(Component.literal("@" + viewer.getUniqueId() + "\n").withStyle(ChatFormatting.AQUA))
			.append(Component.literal("Rank: #" + rank + " | Points: " + viewer.getPoints()).withStyle(ChatFormatting.YELLOW));

		MutableComponent badge = Component.literal("[TT Share] ")
			.withStyle(style -> style
				.withColor(ChatFormatting.GREEN)
				.withBold(true)
				.withHoverEvent(new HoverEvent.ShowText(hoverText))
			);

		String shareSuffix = totalShares > 1 ? " (Total shares: " + totalShares + ")" : "";
		MutableComponent chatLine = Component.empty()
			.append(Component.literal("<").withStyle(ChatFormatting.WHITE))
			.append(badge);
		if (viewer.getRole().hasBadge()) {
			chatLine.append(viewer.getRole().toBadgeComponent());
		}
		chatLine.append(Component.literal(viewer.getDisplayName()).withStyle(ChatFormatting.AQUA))
			.append(Component.literal("> ").withStyle(ChatFormatting.WHITE))
			.append(Component.literal("shared the stream!" + shareSuffix).withStyle(ChatFormatting.GREEN));

		server.getPlayerList().broadcastSystemMessage(chatLine, false);
	}
}
