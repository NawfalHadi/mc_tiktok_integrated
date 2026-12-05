package com.tiktoksimpleinteraction.interaction;

import com.tiktoksimpleinteraction.chat.TikTokChatRelay;
import com.tiktoksimpleinteraction.gift.GiftItemMapper;
import com.tiktoksimpleinteraction.gift.WanderingGiftManager;
import com.tiktoksimpleinteraction.viewer.ViewerData;
import com.tiktoksimpleinteraction.viewer.ViewerTabManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Shared coordinator for all TikTok interactions.
 * Both live TikTokLiveJava events and offline /tiktok trigger commands route through here
 * so offline testing behaves identically to live streams.
 */
public final class InteractionHandler {
	private static final int JOIN_POINTS = 1;
	private static final int LIKE_POINTS_PER_LIKE = 1;
	private static final int GIFT_BASE_POINTS = 10;

	private final ViewerTabManager viewerTabManager;
	private final WanderingGiftManager wanderingGiftManager;

	public InteractionHandler(ViewerTabManager viewerTabManager, WanderingGiftManager wanderingGiftManager) {
		this.viewerTabManager = viewerTabManager;
		this.wanderingGiftManager = wanderingGiftManager;
	}

	public ViewerTabManager getViewerTabManager() {
		return viewerTabManager;
	}

	public WanderingGiftManager getWanderingGiftManager() {
		return wanderingGiftManager;
	}

	/**
	 * Feature 1: Relay TikTok chat into Minecraft chat like players + award points in Tab.
	 */
	public void handleChat(MinecraftServer server, String uniqueId, String displayName, String message) {
		TikTokChatRelay.relayChatMessage(server, viewerTabManager, uniqueId, displayName, message);
	}

	/**
	 * Feature 2: Register viewer joining the stream and display them in Tab.
	 */
	public ViewerData handleViewerJoin(MinecraftServer server, String uniqueId, String displayName, int initialPoints) {
		int pointsToAdd = Math.max(0, initialPoints);
		return viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, pointsToAdd);
	}

	public ViewerData handleViewerJoin(MinecraftServer server, String uniqueId, String displayName) {
		return handleViewerJoin(server, uniqueId, displayName, JOIN_POINTS);
	}

	public ViewerData handleViewerLike(MinecraftServer server, String uniqueId, String displayName, int likeCount) {
		int delta = Math.max(1, likeCount) * LIKE_POINTS_PER_LIKE;
		return viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, delta);
	}

	public ViewerData handleViewerPoints(MinecraftServer server, String uniqueId, String displayName, int deltaPoints) {
		return viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, deltaPoints);
	}

	public boolean handleViewerLeave(MinecraftServer server, String uniqueId) {
		return viewerTabManager.removeViewer(server, uniqueId);
	}

	public void handleLiveViewerCount(MinecraftServer server, int count) {
		viewerTabManager.setLiveViewerCount(server, count);
	}

	/**
	 * Feature 3: Handle a TikTok gift by awarding viewer points, announcing in chat,
	 * and spawning a Wandering Trader holding the gift item that drops it, jumps high up, and despawns.
	 */
	public void handleGift(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String uniqueId,
		String displayName,
		String giftName,
		int count,
		int diamondCost,
		@Nullable ItemStack overrideItem
	) {
		if (server == null) {
			return;
		}

		int safeCount = Math.max(1, count);
		int earnedPoints = Math.max(GIFT_BASE_POINTS, diamondCost * GIFT_BASE_POINTS) * safeCount;
		ViewerData viewer = viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, earnedPoints);

		ItemStack giftStack = (overrideItem != null && !overrideItem.isEmpty())
			? overrideItem.copy()
			: GiftItemMapper.resolveItemForGift(giftName, safeCount);

		Component announcement = Component.empty()
			.append(Component.literal("[TT Gift] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
			.append(Component.literal(viewer.getDisplayName()).withStyle(ChatFormatting.AQUA))
			.append(Component.literal(" sent ").withStyle(ChatFormatting.WHITE))
			.append(Component.literal(safeCount + "x " + giftName).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal(" (+" + earnedPoints + " pts)").withStyle(ChatFormatting.YELLOW));
		server.getPlayerList().broadcastSystemMessage(announcement, false);

		if (explicitTarget != null) {
			wanderingGiftManager.spawnGiftTrader(explicitTarget, viewer.getDisplayName(), giftName, giftStack);
			return;
		}

		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		for (ServerPlayer player : players) {
			wanderingGiftManager.spawnGiftTrader(player, viewer.getDisplayName(), giftName, giftStack);
		}
	}
}
