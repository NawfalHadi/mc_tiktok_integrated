package com.tiktoksimpleinteraction.interaction;

import com.tiktoksimpleinteraction.chat.TikTokChatRelay;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import com.tiktoksimpleinteraction.gift.WanderingGiftManager;
import com.tiktoksimpleinteraction.item.TikTokGiftItem;
import com.tiktoksimpleinteraction.vault.GiftVaultManager;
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
	private final GiftVaultManager giftVaultManager;

	public InteractionHandler(
		ViewerTabManager viewerTabManager,
		WanderingGiftManager wanderingGiftManager,
		GiftVaultManager giftVaultManager
	) {
		this.viewerTabManager = viewerTabManager;
		this.wanderingGiftManager = wanderingGiftManager;
		this.giftVaultManager = giftVaultManager;
	}

	public ViewerTabManager getViewerTabManager() {
		return viewerTabManager;
	}

	public WanderingGiftManager getWanderingGiftManager() {
		return wanderingGiftManager;
	}

	public GiftVaultManager getGiftVaultManager() {
		return giftVaultManager;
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
	 * Feature 3 + Custom Gift Item & Vault:
	 * 1. Caches the gift image locally by giftId (reuses local storage if already cached).
	 * 2. Awards viewer points in Tab.
	 * 3. Spawns a Wandering Trader holding the custom "@username gifts" item -> drops it -> jumps high -> despawns.
	 * 4. When picked up, ItemEntityPickupMixin routes coins into the Coin Jar and piles the gift into the 4x4 Vault panel.
	 */
	public void handleGift(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String uniqueId,
		String displayName,
		String rawGiftId,
		String giftName,
		int count,
		int coinValueEach,
		@Nullable String imageUrl,
		@Nullable ItemStack overrideItem
	) {
		if (server == null) {
			return;
		}

		int safeCount = Math.max(1, count);
		int safeCoins = Math.max(1, coinValueEach);
		String safeGiftId = GiftLocalStorage.sanitizeGiftId(rawGiftId, giftName);
		int earnedPoints = Math.max(GIFT_BASE_POINTS, safeCoins * GIFT_BASE_POINTS) * safeCount;
		ViewerData viewer = viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, earnedPoints);

		// Cache gift image in local storage by giftId (no-op if already cached!)
		GiftLocalStorage.ensureCachedAsync(safeGiftId, giftName, safeCoins, imageUrl);

		ItemStack giftStack = (overrideItem != null && !overrideItem.isEmpty())
			? overrideItem.copy()
			: TikTokGiftItem.createStack(safeGiftId, giftName, viewer.getUniqueId(), safeCount, safeCoins, imageUrl);

		Component announcement = Component.empty()
			.append(Component.literal("[TT Gift] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
			.append(Component.literal("@" + viewer.getUniqueId()).withStyle(ChatFormatting.AQUA))
			.append(Component.literal(" sent ").withStyle(ChatFormatting.WHITE))
			.append(Component.literal(safeCount + "x " + giftName).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal(" (+" + (safeCoins * safeCount) + " coins)").withStyle(ChatFormatting.GOLD));
		server.getPlayerList().broadcastSystemMessage(announcement, false);

		if (explicitTarget != null) {
			wanderingGiftManager.spawnGiftTrader(explicitTarget, "@" + viewer.getUniqueId(), giftName, giftStack);
			return;
		}

		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		for (ServerPlayer player : players) {
			wanderingGiftManager.spawnGiftTrader(player, "@" + viewer.getUniqueId(), giftName, giftStack);
		}
	}
}
