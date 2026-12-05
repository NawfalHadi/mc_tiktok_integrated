package com.tiktoksimpleinteraction.tiktok;

import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.config.ModConfig;
import com.tiktoksimpleinteraction.interaction.InteractionHandler;
import com.tiktoksimpleinteraction.network.StreamStatusPayload;
import com.tiktoksimpleinteraction.viewer.ViewerRole;
import io.github.jwdeveloper.tiktok.api.data.events.envelop.TikTokChestEvent;
import io.github.jwdeveloper.tiktok.api.data.events.room.TikTokRoomPinEvent;
import io.github.jwdeveloper.tiktok.api.data.models.gifts.GiftComboStateType;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.client.TikTokLive;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;

/**
 * Manages the live TikTok connection using TikTokLiveJava (jwdeveloper / Isaac Kogan ecosystem),
 * backed by persistent ModConfig (saved API key, last username, auto-reconnect) and
 * syncing live stream status to clients for the corner HUD.
 */
public final class TikTokService {
	private final ModConfig config;
	private final InteractionHandler interactionHandler;
	private final AtomicReference<LiveClient> activeClient = new AtomicReference<>();

	private volatile @Nullable String targetUsername = null;
	private volatile boolean connected = false;
	private volatile boolean connecting = false;
	private volatile long streamStartEpochMs = 0L;

	public TikTokService(ModConfig config, InteractionHandler interactionHandler) {
		this.config = config;
		this.interactionHandler = interactionHandler;
	}

	public void setApiKey(@Nullable String apiKey) {
		config.setApiKey(apiKey);
	}

	public boolean hasApiKey() {
		return config.getApiKey() != null;
	}

	public @Nullable String getTargetUsername() {
		return targetUsername;
	}

	public @Nullable String getLastSavedUsername() {
		return config.getLastUsername();
	}

	public boolean isConnected() {
		return connected;
	}

	public boolean isConnecting() {
		return connecting;
	}

	public boolean reconnect(MinecraftServer server) {
		String last = config.getLastUsername();
		if (last == null || last.isBlank()) {
			return false;
		}
		connect(server, last);
		return true;
	}

	public void connect(MinecraftServer server, String rawUsername) {
		String trimmed = rawUsername.trim();
		final String cleanUsername = trimmed.startsWith("@") ? trimmed.substring(1) : trimmed;
		if (cleanUsername.isEmpty()) {
			broadcastNotice(server, ChatFormatting.RED, "Invalid TikTok username.");
			return;
		}

		// Close any existing session before starting a new one
		disconnectInternal(server, false);

		config.setLastUsername(cleanUsername);
		this.targetUsername = cleanUsername;
		this.connecting = true;
		this.connected = false;
		this.streamStartEpochMs = 0L;
		syncStatusToAll(server);

		broadcastNotice(server, ChatFormatting.YELLOW, "Connecting to TikTok Live @" + cleanUsername + "...");

		final String savedApiKey = config.getApiKey();
		final boolean autoReconnect = config.isAutoReconnect();

		try {
			var builder = TikTokLive.newClient(cleanUsername)
				.configure(settings -> {
					settings.setPrintToConsole(false);
					settings.setLogLevel(Level.WARNING);
					settings.setRetryOnConnectionFailure(autoReconnect);
					if (savedApiKey != null && !savedApiKey.isBlank()) {
						settings.setApiKey(savedApiKey);
					}
				})
				.onConnected((liveClient, event) -> server.execute(() -> {
					if (activeClient.get() != liveClient) {
						return;
					}
					this.connecting = false;
					this.connected = true;
					long startTimeSec = liveClient.getRoomInfo() != null ? liveClient.getRoomInfo().getStartTime() : 0L;
					this.streamStartEpochMs = startTimeSec > 0L
						? (startTimeSec > 10_000_000_000L ? startTimeSec : startTimeSec * 1000L)
						: System.currentTimeMillis();
					interactionHandler.getViewerTabManager().setStreamState(server, cleanUsername, true);
					syncStatusToAll(server);
					broadcastNotice(server, ChatFormatting.GREEN, "Connected to TikTok Live @" + cleanUsername + "!");
					TikTokSimpleInteraction.LOGGER.info("Connected to TikTok Live @{}", cleanUsername);
				}))
				.onDisconnected((liveClient, event) -> server.execute(() -> {
					if (activeClient.get() != liveClient) {
						return;
					}
					this.connecting = false;
					this.connected = false;
					this.streamStartEpochMs = 0L;
					interactionHandler.getViewerTabManager().setStreamState(server, cleanUsername, false);
					syncStatusToAll(server);
					broadcastNotice(server, ChatFormatting.GRAY, "Disconnected from TikTok Live @" + cleanUsername + ".");
					TikTokSimpleInteraction.LOGGER.info("Disconnected from TikTok Live @{}", cleanUsername);
				}))
				.onLiveEnded((liveClient, event) -> server.execute(() -> {
					if (activeClient.get() != liveClient) {
						return;
					}
					this.connecting = false;
					this.connected = false;
					this.streamStartEpochMs = 0L;
					interactionHandler.getViewerTabManager().setStreamState(server, cleanUsername, false);
					syncStatusToAll(server);
					if (!interactionHandler.getGiftVaultManager().getEntriesSnapshot().isEmpty()) {
						interactionHandler.giveSignedGiftBook(server, null, cleanUsername, true);
					} else {
						broadcastNotice(server, ChatFormatting.YELLOW, "TikTok Live @" + cleanUsername + " has ended.");
					}
				}))
				.onError((liveClient, event) -> {
					Throwable ex = event.getException();
					String msg = (ex != null && ex.getMessage() != null) ? ex.getMessage() : "Unknown connection error";
					TikTokSimpleInteraction.LOGGER.warn("TikTokLiveJava error for @{}: {}", cleanUsername, msg, ex);
					server.execute(() -> {
						if (activeClient.get() != liveClient) {
							return;
						}
						if (this.connecting && !this.connected) {
							this.connecting = false;
							interactionHandler.getViewerTabManager().setStreamState(server, cleanUsername, false);
							syncStatusToAll(server);
						}
						broadcastNotice(server, ChatFormatting.RED, "TikTok error: " + msg);
					});
				})
				.onComment((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getUser());
					String text = event.getText();
					server.execute(() -> interactionHandler.handleChat(server, uniqueId, displayName, text, role));
				})
				.onShare((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getUser());
					int totalShares = event.getTotalShares();
					server.execute(() -> interactionHandler.handleShare(server, uniqueId, displayName, totalShares, role));
				})
				.onFollow((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getUser());
					server.execute(() -> interactionHandler.handleFollow(server, uniqueId, displayName, role));
				})
				.onJoin((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getUser());
					server.execute(() -> interactionHandler.handleViewerJoin(server, uniqueId, displayName, role));
				})
				.onLike((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getUser());
					int likes = event.getLikes();
					server.execute(() -> interactionHandler.handleViewerLike(server, uniqueId, displayName, likes, role));
				})
				.onRoomInfo((liveClient, event) -> {
					int viewerCount = event.getRoomInfo().getViewersCount();
					int likesCount = event.getRoomInfo().getLikesCount();
					server.execute(() -> {
						interactionHandler.handleLiveRoomStats(server, viewerCount, likesCount);
						syncStatusToAll(server);
					});
				})
				.onGiftCombo((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getUser());
					String giftId = String.valueOf(event.getGift().getId());
					String giftName = event.getGift().getName();
					int combo = Math.max(1, event.getCombo());
					int diamondCost = Math.max(1, event.getGift().getDiamondCost());
					String imageUrl = (event.getGift().getPicture() != null && event.getGift().getPicture().getLink() != null)
						? event.getGift().getPicture().getLink()
						: "";

					if (event.getComboState() == GiftComboStateType.Finished) {
						server.execute(() -> interactionHandler.handleGift(
							server,
							null,
							uniqueId,
							displayName,
							role,
							giftId,
							giftName,
							combo,
							diamondCost,
							imageUrl,
							null
						));
					} else {
						server.execute(() -> interactionHandler.handleGiftComboProgress(
							server,
							uniqueId,
							displayName,
							giftName,
							combo
						));
					}
				})
				.onQuestion((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getUser());
					String text = event.getText();
					server.execute(() -> interactionHandler.handleQuestion(server, null, uniqueId, displayName, text, role));
				})
				.onEvent(TikTokRoomPinEvent.class, (liveClient, event) -> {
					if (event.getPinnedMessage() == null) {
						return;
					}
					String uniqueId = event.getPinnedMessage().getUser().getName();
					String displayName = event.getPinnedMessage().getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getPinnedMessage().getUser());
					String text = event.getPinnedMessage().getText();
					server.execute(() -> interactionHandler.handleRoomPin(server, null, uniqueId, displayName, text, role));
				})
				.onEvent(TikTokChestEvent.class, (liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					ViewerRole role = ViewerRole.fromTikTokUser(event.getUser());
					int coins = event.getChest() != null ? event.getChest().getTotalDiamonds() : 0;
					server.execute(() -> interactionHandler.handleChest(server, null, uniqueId, displayName, coins, role));
				});

			LiveClient client = builder.build();
			activeClient.set(client);
			client.connectAsync();
		} catch (Exception e) {
			this.connecting = false;
			this.connected = false;
			syncStatusToAll(server);
			TikTokSimpleInteraction.LOGGER.error("Failed to start TikTok client for @{}", cleanUsername, e);
			broadcastNotice(server, ChatFormatting.RED, "Failed to connect to @" + cleanUsername + ": " + e.getMessage());
		}
	}

	public boolean disconnect(@Nullable MinecraftServer server) {
		return disconnectInternal(server, true);
	}

	public void syncStatusToPlayer(ServerPlayer player) {
		if (player != null && ServerPlayNetworking.canSend(player, StreamStatusPayload.TYPE)) {
			ServerPlayNetworking.send(player, buildStatusPayload());
		}
	}

	public void syncStatusToAll(@Nullable MinecraftServer server) {
		if (server == null) {
			return;
		}
		StreamStatusPayload payload = buildStatusPayload();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, StreamStatusPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	private StreamStatusPayload buildStatusPayload() {
		return new StreamStatusPayload(
			connected,
			connecting,
			targetUsername == null ? "" : targetUsername,
			interactionHandler.getViewerTabManager().getLiveViewerCount(),
			interactionHandler.getViewerTabManager().getLiveLikesCount(),
			streamStartEpochMs,
			config.isShowLiveHud()
		);
	}

	private boolean disconnectInternal(@Nullable MinecraftServer server, boolean announce) {
		LiveClient previous = activeClient.getAndSet(null);
		boolean hadSession = previous != null || connected || connecting;
		this.connected = false;
		this.connecting = false;
		this.streamStartEpochMs = 0L;

		if (previous != null) {
			try {
				previous.disconnect();
			} catch (Exception e) {
				TikTokSimpleInteraction.LOGGER.warn("Error disconnecting previous TikTok client", e);
			}
		}

		this.targetUsername = null;
		if (server != null) {
			interactionHandler.getViewerTabManager().setStreamState(server, null, false);
			syncStatusToAll(server);
			if (announce && hadSession) {
				broadcastNotice(server, ChatFormatting.YELLOW, "Disconnected from TikTok Live.");
			}
		}
		return hadSession;
	}

	private static void broadcastNotice(MinecraftServer server, ChatFormatting color, String text) {
		Component msg = Component.empty()
			.append(Component.literal("[TikTok] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal(text).withStyle(color));
		server.getPlayerList().broadcastSystemMessage(msg, false);
	}
}
