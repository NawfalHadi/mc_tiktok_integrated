package com.tiktoksimpleinteraction.tiktok;

import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.interaction.InteractionHandler;
import io.github.jwdeveloper.tiktok.api.live.LiveClient;
import io.github.jwdeveloper.tiktok.client.TikTokLive;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;

/**
 * Manages the live TikTok connection using TikTokLiveJava (jwdeveloper / Isaac Kogan ecosystem).
 * All callbacks marshal back onto the Minecraft server thread via server.execute(...).
 */
public final class TikTokService {
	private final InteractionHandler interactionHandler;
	private final AtomicReference<LiveClient> activeClient = new AtomicReference<>();

	private volatile @Nullable String targetUsername = null;
	private volatile @Nullable String apiKey = null;
	private volatile boolean connected = false;
	private volatile boolean connecting = false;

	public TikTokService(InteractionHandler interactionHandler) {
		this.interactionHandler = interactionHandler;
	}

	public void setApiKey(@Nullable String apiKey) {
		this.apiKey = (apiKey == null || apiKey.isBlank()) ? null : apiKey.trim();
	}

	public boolean hasApiKey() {
		return apiKey != null && !apiKey.isBlank();
	}

	public @Nullable String getTargetUsername() {
		return targetUsername;
	}

	public boolean isConnected() {
		return connected;
	}

	public boolean isConnecting() {
		return connecting;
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

		this.targetUsername = cleanUsername;
		this.connecting = true;
		this.connected = false;

		broadcastNotice(server, ChatFormatting.YELLOW, "Connecting to TikTok Live @" + cleanUsername + "...");

		try {
			var builder = TikTokLive.newClient(cleanUsername)
				.configure(settings -> {
					settings.setPrintToConsole(false);
					settings.setLogLevel(Level.WARNING);
					settings.setRetryOnConnectionFailure(false);
					if (this.apiKey != null && !this.apiKey.isBlank()) {
						settings.setApiKey(this.apiKey);
					}
				})
				.onConnected((liveClient, event) -> server.execute(() -> {
					if (activeClient.get() != liveClient) {
						return;
					}
					this.connecting = false;
					this.connected = true;
					interactionHandler.getViewerTabManager().setStreamState(server, cleanUsername, true);
					broadcastNotice(server, ChatFormatting.GREEN, "Connected to TikTok Live @" + cleanUsername + "!");
					TikTokSimpleInteraction.LOGGER.info("Connected to TikTok Live @{}", cleanUsername);
				}))
				.onDisconnected((liveClient, event) -> server.execute(() -> {
					if (activeClient.get() != liveClient) {
						return;
					}
					this.connecting = false;
					this.connected = false;
					interactionHandler.getViewerTabManager().setStreamState(server, cleanUsername, false);
					broadcastNotice(server, ChatFormatting.GRAY, "Disconnected from TikTok Live @" + cleanUsername + ".");
					TikTokSimpleInteraction.LOGGER.info("Disconnected from TikTok Live @{}", cleanUsername);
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
						}
						broadcastNotice(server, ChatFormatting.RED, "TikTok error: " + msg);
					});
				})
				.onComment((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					String text = event.getText();
					server.execute(() -> interactionHandler.handleChat(server, uniqueId, displayName, text));
				})
				.onJoin((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					server.execute(() -> interactionHandler.handleViewerJoin(server, uniqueId, displayName));
				})
				.onLike((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					int likes = event.getLikes();
					server.execute(() -> interactionHandler.handleViewerLike(server, uniqueId, displayName, likes));
				})
				.onRoomInfo((liveClient, event) -> {
					int viewerCount = event.getRoomInfo().getViewersCount();
					server.execute(() -> interactionHandler.handleLiveViewerCount(server, viewerCount));
				})
				.onGift((liveClient, event) -> {
					String uniqueId = event.getUser().getName();
					String displayName = event.getUser().getProfileName();
					String giftId = String.valueOf(event.getGift().getId());
					String giftName = event.getGift().getName();
					int combo = Math.max(1, event.getCombo());
					int diamondCost = Math.max(1, event.getGift().getDiamondCost());
					String imageUrl = (event.getGift().getPicture() != null && event.getGift().getPicture().getLink() != null)
						? event.getGift().getPicture().getLink()
						: "";
					server.execute(() -> interactionHandler.handleGift(
						server,
						null,
						uniqueId,
						displayName,
						giftId,
						giftName,
						combo,
						diamondCost,
						imageUrl,
						null
					));
				});

			LiveClient client = builder.build();
			activeClient.set(client);
			client.connectAsync();
		} catch (Exception e) {
			this.connecting = false;
			this.connected = false;
			TikTokSimpleInteraction.LOGGER.error("Failed to start TikTok client for @{}", cleanUsername, e);
			broadcastNotice(server, ChatFormatting.RED, "Failed to connect to @" + cleanUsername + ": " + e.getMessage());
		}
	}

	public boolean disconnect(@Nullable MinecraftServer server) {
		return disconnectInternal(server, true);
	}

	private boolean disconnectInternal(@Nullable MinecraftServer server, boolean announce) {
		LiveClient previous = activeClient.getAndSet(null);
		boolean hadSession = previous != null || connected || connecting;
		this.connected = false;
		this.connecting = false;

		if (previous != null) {
			try {
				previous.disconnect();
			} catch (Exception e) {
				TikTokSimpleInteraction.LOGGER.warn("Error disconnecting previous TikTok client", e);
			}
		}

		if (server != null) {
			interactionHandler.getViewerTabManager().setStreamState(server, null, false);
			if (announce && hadSession) {
				broadcastNotice(server, ChatFormatting.YELLOW, "Disconnected from TikTok Live.");
			}
		}
		this.targetUsername = null;
		return hadSession;
	}

	private static void broadcastNotice(MinecraftServer server, ChatFormatting color, String text) {
		Component msg = Component.empty()
			.append(Component.literal("[TikTok] ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
			.append(Component.literal(text).withStyle(color));
		server.getPlayerList().broadcastSystemMessage(msg, false);
	}
}
