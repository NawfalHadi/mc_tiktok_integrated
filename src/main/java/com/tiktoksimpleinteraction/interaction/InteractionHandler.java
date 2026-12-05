package com.tiktoksimpleinteraction.interaction;

import com.tiktoksimpleinteraction.chat.TikTokChatRelay;
import com.tiktoksimpleinteraction.config.ModConfig;
import com.tiktoksimpleinteraction.gift.ChestEventManager;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import com.tiktoksimpleinteraction.gift.LibrarianBookManager;
import com.tiktoksimpleinteraction.gift.StreamGiftBookBuilder;
import com.tiktoksimpleinteraction.gift.WanderingGiftManager;
import com.tiktoksimpleinteraction.item.TikTokGiftItem;
import com.tiktoksimpleinteraction.vault.GiftVaultEntry;
import com.tiktoksimpleinteraction.vault.GiftVaultManager;
import com.tiktoksimpleinteraction.viewer.ViewerData;
import com.tiktoksimpleinteraction.viewer.ViewerRole;
import com.tiktoksimpleinteraction.viewer.ViewerTabManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Shared coordinator for all TikTok interactions.
 * Both live TikTokLiveJava events and offline /tiktok trigger commands route through here.
 */
public final class InteractionHandler {
	private static final int GIFT_BASE_POINTS = 10;

	private final ModConfig config;
	private final ViewerTabManager viewerTabManager;
	private final WanderingGiftManager wanderingGiftManager;
	private final GiftVaultManager giftVaultManager;
	private final LibrarianBookManager librarianBookManager;
	private final ChestEventManager chestEventManager;
	private final FollowTitleQueue followTitleQueue = new FollowTitleQueue();
	private final List<SimulatedGiftCombo> simulatedCombos = new ArrayList<>();

	public InteractionHandler(
		ModConfig config,
		ViewerTabManager viewerTabManager,
		WanderingGiftManager wanderingGiftManager,
		GiftVaultManager giftVaultManager,
		LibrarianBookManager librarianBookManager,
		ChestEventManager chestEventManager
	) {
		this.config = config;
		this.viewerTabManager = viewerTabManager;
		this.wanderingGiftManager = wanderingGiftManager;
		this.giftVaultManager = giftVaultManager;
		this.librarianBookManager = librarianBookManager;
		this.chestEventManager = chestEventManager;
	}

	public ModConfig getConfig() {
		return config;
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

	public LibrarianBookManager getLibrarianBookManager() {
		return librarianBookManager;
	}

	public ChestEventManager getChestEventManager() {
		return chestEventManager;
	}

	public void tick(MinecraftServer server) {
		followTitleQueue.tick(server);
		tickSimulatedCombos(server);
	}

	public void clearTransientQueues() {
		followTitleQueue.clear();
		simulatedCombos.clear();
	}

	public void handleChat(MinecraftServer server, String uniqueId, String displayName, String message) {
		handleChat(server, uniqueId, displayName, message, ViewerRole.NONE);
	}

	public void handleChat(MinecraftServer server, String uniqueId, String displayName, String message, ViewerRole role) {
		TikTokChatRelay.relayChatMessage(server, viewerTabManager, uniqueId, displayName, message, config.getPointsPerChat(), role);
	}

	public void handleShare(MinecraftServer server, String uniqueId, String displayName, int totalShares) {
		handleShare(server, uniqueId, displayName, totalShares, ViewerRole.NONE);
	}

	public void handleShare(MinecraftServer server, String uniqueId, String displayName, int totalShares, ViewerRole role) {
		TikTokChatRelay.relayShareMessage(server, viewerTabManager, uniqueId, displayName, totalShares, config.getPointsPerShare(), role);
	}

	public void handleFollow(MinecraftServer server, String uniqueId, String displayName) {
		handleFollow(server, uniqueId, displayName, ViewerRole.NONE);
	}

	public void handleFollow(MinecraftServer server, String uniqueId, String displayName, ViewerRole role) {
		if (server == null) {
			return;
		}
		ViewerData viewer = viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, config.getPointsPerFollow(), role);
		followTitleQueue.enqueue(viewer.getUniqueId());
	}

	public ViewerData handleViewerJoin(MinecraftServer server, String uniqueId, String displayName, int initialPoints) {
		return handleViewerJoin(server, uniqueId, displayName, initialPoints, ViewerRole.NONE);
	}

	public ViewerData handleViewerJoin(MinecraftServer server, String uniqueId, String displayName, int initialPoints, ViewerRole role) {
		return viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, Math.max(0, initialPoints), role);
	}

	public ViewerData handleViewerJoin(MinecraftServer server, String uniqueId, String displayName, ViewerRole role) {
		return handleViewerJoin(server, uniqueId, displayName, config.getPointsPerJoin(), role);
	}

	public ViewerData handleViewerJoin(MinecraftServer server, String uniqueId, String displayName) {
		return handleViewerJoin(server, uniqueId, displayName, config.getPointsPerJoin(), ViewerRole.NONE);
	}

	public ViewerData handleViewerLike(MinecraftServer server, String uniqueId, String displayName, int likeCount, ViewerRole role) {
		int delta = Math.max(1, likeCount) * Math.max(1, config.getPointsPerLike());
		return viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, delta, role);
	}

	public ViewerData handleViewerPoints(MinecraftServer server, String uniqueId, String displayName, int deltaPoints) {
		return viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, deltaPoints, ViewerRole.NONE);
	}

	public boolean handleViewerLeave(MinecraftServer server, String uniqueId) {
		return viewerTabManager.removeViewer(server, uniqueId);
	}

	public void handleLiveViewerCount(MinecraftServer server, int count) {
		viewerTabManager.setLiveViewerCount(server, count);
	}

	public void handleLiveRoomStats(MinecraftServer server, int viewerCount, int likesCount) {
		viewerTabManager.setLiveRoomStats(server, viewerCount, likesCount);
	}

	public void handleGiftComboProgress(
		MinecraftServer server,
		String uniqueId,
		String displayName,
		String giftName,
		int currentCombo
	) {
		if (server == null) {
			return;
		}
		String handle = TikTokGiftItem.normalizeHandle(uniqueId);
		Component progress = Component.empty()
			.append(Component.literal("[Combo] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal("@" + handle).withStyle(ChatFormatting.AQUA))
			.append(Component.literal(" sending " + giftName + " x" + currentCombo + "...").withStyle(ChatFormatting.YELLOW));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.sendSystemMessage(progress, true);
		}
	}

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
		handleGift(server, explicitTarget, uniqueId, displayName, ViewerRole.NONE, rawGiftId, giftName, count, coinValueEach, imageUrl, overrideItem);
	}

	public void handleGift(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String uniqueId,
		String displayName,
		ViewerRole role,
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
		ViewerData viewer = viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, earnedPoints, role);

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

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			wanderingGiftManager.spawnGiftTrader(player, "@" + viewer.getUniqueId(), giftName, giftStack);
		}
	}

	public void startSimulatedGiftCombo(
		@Nullable ServerPlayer explicitTarget,
		String uniqueId,
		String giftId,
		String giftName,
		int targetCombo,
		int coinValueEach,
		@Nullable String imageUrl
	) {
		int clamped = Math.max(1, Math.min(targetCombo, 64));
		UUID targetId = explicitTarget != null ? explicitTarget.getUUID() : null;
		simulatedCombos.add(new SimulatedGiftCombo(targetId, uniqueId, giftId, giftName, clamped, coinValueEach, imageUrl));
	}

	private void tickSimulatedCombos(MinecraftServer server) {
		if (simulatedCombos.isEmpty()) {
			return;
		}
		Iterator<SimulatedGiftCombo> it = simulatedCombos.iterator();
		while (it.hasNext()) {
			SimulatedGiftCombo combo = it.next();
			if (combo.tick(server, this)) {
				it.remove();
			}
		}
	}

	public void handleRoomPin(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String uniqueId,
		String displayName,
		String pinnedText,
		ViewerRole role
	) {
		if (server == null) {
			return;
		}
		ViewerData viewer = viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, 0, role);
		librarianBookManager.deliverPinnedBook(server, explicitTarget, viewer.getUniqueId(), pinnedText);
	}

	public void handleQuestion(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String uniqueId,
		String displayName,
		String questionText,
		ViewerRole role
	) {
		if (server == null) {
			return;
		}
		ViewerData viewer = viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, 0, role);
		librarianBookManager.deliverQuestionBook(server, explicitTarget, viewer.getUniqueId(), questionText);
	}

	public void handleChest(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		String uniqueId,
		String displayName,
		int coinAmount,
		ViewerRole role
	) {
		if (server == null) {
			return;
		}
		ViewerData viewer = viewerTabManager.registerOrAddPoints(server, uniqueId, displayName, Math.max(10, coinAmount), role);
		chestEventManager.triggerChestEvent(server, explicitTarget, viewer.getUniqueId(), coinAmount);
	}

	/**
	 * Gives the player an auto-signed Stream Gift Book of the current Coin Jar cycle anytime
	 * (via /tiktok book or automatically on .onLiveEnded).
	 */
	public void giveSignedGiftBook(
		MinecraftServer server,
		@Nullable ServerPlayer explicitTarget,
		@Nullable String streamerName,
		boolean fromLiveEnded
	) {
		if (server == null) {
			return;
		}
		List<GiftVaultEntry> entries = giftVaultManager.getEntriesSnapshot();
		long coins = giftVaultManager.getTotalCoins();
		ItemStack book = StreamGiftBookBuilder.createSignedStreamBook(entries, coins, streamerName);

		List<ServerPlayer> recipients = explicitTarget != null
			? List.of(explicitTarget)
			: server.getPlayerList().getPlayers();

		for (ServerPlayer player : recipients) {
			if (player == null || !player.isAlive() || player.isDeadOrDying()) {
				continue;
			}
			ItemStack copy = book.copy();
			boolean added = player.getInventory().add(copy);
			if (!added && !copy.isEmpty()) {
				ItemEntity drop = new ItemEntity(player.level(), player.getX(), player.getY() + 0.5, player.getZ(), copy);
				drop.setNoPickUpDelay();
				player.level().addFreshEntity(drop);
			}
			player.level().playSound(
				null,
				player.getX(), player.getY(), player.getZ(),
				SoundEvents.BOOK_PAGE_TURN,
				SoundSource.PLAYERS,
				1.0F,
				1.05F
			);
		}

		Component msg = Component.empty()
			.append(Component.literal("[TikTok] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal(fromLiveEnded
				? "Stream ended! Auto-signed Stream Gift Book delivered (" + entries.size() + " gift stacks, " + coins + " coins)."
				: "Printed auto-signed Stream Gift Book (" + entries.size() + " gift stacks, " + coins + " coins).")
				.withStyle(ChatFormatting.GOLD));
		server.getPlayerList().broadcastSystemMessage(msg, false);
	}

	private static final class SimulatedGiftCombo {
		private static final int TICKS_PER_STEP = 6;

		private final @Nullable UUID targetPlayerId;
		private final String username;
		private final String giftId;
		private final String giftName;
		private final int targetCombo;
		private final int coinValueEach;
		private final @Nullable String imageUrl;

		private int currentStep = 0;
		private int tickCooldown = 0;

		private SimulatedGiftCombo(
			@Nullable UUID targetPlayerId,
			String username,
			String giftId,
			String giftName,
			int targetCombo,
			int coinValueEach,
			@Nullable String imageUrl
		) {
			this.targetPlayerId = targetPlayerId;
			this.username = username;
			this.giftId = giftId;
			this.giftName = giftName;
			this.targetCombo = targetCombo;
			this.coinValueEach = coinValueEach;
			this.imageUrl = imageUrl;
		}

		private boolean tick(MinecraftServer server, InteractionHandler handler) {
			if (tickCooldown > 0) {
				tickCooldown--;
				return false;
			}
			currentStep++;
			if (currentStep < targetCombo) {
				handler.handleGiftComboProgress(server, username, username, giftName, currentStep);
				tickCooldown = TICKS_PER_STEP;
				return false;
			}
			ServerPlayer explicit = targetPlayerId != null ? server.getPlayerList().getPlayer(targetPlayerId) : null;
			handler.handleGift(server, explicit, username, username, ViewerRole.NONE, giftId, giftName, targetCombo, coinValueEach, imageUrl, null);
			return true;
		}
	}
}
