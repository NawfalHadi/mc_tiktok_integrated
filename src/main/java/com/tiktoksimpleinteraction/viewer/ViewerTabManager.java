package com.tiktoksimpleinteraction.viewer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.authlib.GameProfile;
import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import com.tiktoksimpleinteraction.mixin.ClientboundPlayerInfoUpdatePacketAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks active TikTok Live viewers (with rank, role badge, and points),
 * persists them to config/tiktok_simple_interaction/viewers.json,
 * and syncs them into the Minecraft TAB list + header/footer.
 */
public final class ViewerTabManager {
	private static final int MAX_TAB_VIEWERS = 60;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Type VIEWER_LIST_TYPE = new TypeToken<List<PersistedViewer>>() {}.getType();

	private static final Comparator<ViewerData> RANK_COMPARATOR = Comparator
		.comparingInt(ViewerData::getPoints).reversed()
		.thenComparing(ViewerData::getDisplayName, String.CASE_INSENSITIVE_ORDER)
		.thenComparing(ViewerData::getUniqueId);

	private final Path saveFile;
	private final Map<String, ViewerData> viewers = new LinkedHashMap<>();
	private final Set<UUID> currentlyShownInTab = new HashSet<>();

	private String connectedStreamer = null;
	private boolean liveConnected = false;
	private int liveViewerCount = 0;
	private int liveLikesCount = 0;

	public ViewerTabManager() {
		GiftLocalStorage.init();
		this.saveFile = GiftLocalStorage.getRootDir().resolve("viewers.json");
		load();
	}

	public ViewerData registerOrAddPoints(MinecraftServer server, String uniqueId, String displayName, int deltaPoints) {
		return registerOrAddPoints(server, uniqueId, displayName, deltaPoints, ViewerRole.NONE);
	}

	public synchronized ViewerData registerOrAddPoints(
		MinecraftServer server,
		String uniqueId,
		String displayName,
		int deltaPoints,
		ViewerRole role
	) {
		String key = ViewerData.normalizeKey(uniqueId);
		ViewerData data = viewers.get(key);
		if (data == null) {
			data = new ViewerData(key, displayName, Math.max(0, deltaPoints), role);
			viewers.put(key, data);
		} else {
			data.setDisplayName(displayName);
			data.mergeRole(role);
			if (deltaPoints != 0) {
				data.addPoints(deltaPoints);
			} else {
				data.touch();
			}
		}
		save();
		syncAll(server);
		return data;
	}

	public synchronized ViewerData setViewerRole(MinecraftServer server, String uniqueId, String displayName, ViewerRole role) {
		String key = ViewerData.normalizeKey(uniqueId);
		ViewerData data = viewers.get(key);
		if (data == null) {
			data = new ViewerData(key, displayName, 0, role);
			viewers.put(key, data);
		} else {
			data.setDisplayName(displayName);
			data.setRole(role);
			data.touch();
		}
		save();
		syncAll(server);
		return data;
	}

	public synchronized boolean removeViewer(MinecraftServer server, String uniqueId) {
		String key = ViewerData.normalizeKey(uniqueId);
		ViewerData removed = viewers.remove(key);
		if (removed != null) {
			save();
			syncAll(server);
			return true;
		}
		return false;
	}

	public synchronized void clearViewers(MinecraftServer server) {
		viewers.clear();
		liveViewerCount = 0;
		liveLikesCount = 0;
		save();
		syncAll(server);
	}

	public synchronized void setStreamState(MinecraftServer server, String streamerUsername, boolean connected) {
		this.connectedStreamer = streamerUsername;
		this.liveConnected = connected;
		if (!connected) {
			this.liveViewerCount = 0;
			this.liveLikesCount = 0;
		}
		syncAll(server);
	}

	public synchronized void setLiveRoomStats(MinecraftServer server, int viewerCount, int likesCount) {
		int sanitizedViewers = Math.max(0, viewerCount);
		int sanitizedLikes = Math.max(0, likesCount);
		if (this.liveViewerCount != sanitizedViewers || this.liveLikesCount != sanitizedLikes) {
			this.liveViewerCount = sanitizedViewers;
			this.liveLikesCount = sanitizedLikes;
			syncHeaderFooter(server);
		}
	}

	public synchronized void setLiveViewerCount(MinecraftServer server, int count) {
		setLiveRoomStats(server, count, this.liveLikesCount);
	}

	public synchronized int getLiveViewerCount() {
		return liveViewerCount;
	}

	public synchronized int getLiveLikesCount() {
		return liveLikesCount;
	}

	public synchronized int getTrackedViewerCount() {
		return viewers.size();
	}

	public synchronized List<ViewerData> getRankedViewers() {
		List<ViewerData> sorted = new ArrayList<>(viewers.values());
		sorted.sort(RANK_COMPARATOR);
		return sorted;
	}

	public synchronized int getRankOf(String uniqueId) {
		String key = ViewerData.normalizeKey(uniqueId);
		List<ViewerData> ranked = getRankedViewers();
		for (int i = 0; i < ranked.size(); i++) {
			if (ranked.get(i).getUniqueId().equals(key)) {
				return i + 1;
			}
		}
		return -1;
	}

	public synchronized ViewerData getViewer(String uniqueId) {
		return viewers.get(ViewerData.normalizeKey(uniqueId));
	}

	public synchronized void syncToPlayer(ServerPlayer player) {
		List<ViewerData> ranked = getRankedViewers();
		int limit = Math.min(ranked.size(), MAX_TAB_VIEWERS);
		List<ViewerData> visible = ranked.subList(0, limit);
		List<ClientboundPlayerInfoUpdatePacket.Entry> entries = buildTabEntries(visible);
		for (ViewerData viewer : visible) {
			currentlyShownInTab.add(viewer.getTabProfileId());
		}
		if (!entries.isEmpty()) {
			player.connection.send(createUpdatePacket(entries));
		}
		player.connection.send(createTabHeaderFooterPacket());
	}

	public synchronized void syncAll(MinecraftServer server) {
		if (server == null) {
			return;
		}
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		if (players.isEmpty()) {
			return;
		}

		List<ViewerData> ranked = getRankedViewers();
		int limit = Math.min(ranked.size(), MAX_TAB_VIEWERS);
		List<ViewerData> visible = ranked.subList(0, limit);

		Set<UUID> nextIds = new HashSet<>(limit);
		for (ViewerData viewer : visible) {
			nextIds.add(viewer.getTabProfileId());
		}

		List<UUID> toRemove = new ArrayList<>();
		for (UUID oldId : currentlyShownInTab) {
			if (!nextIds.contains(oldId)) {
				toRemove.add(oldId);
			}
		}

		if (!toRemove.isEmpty()) {
			ClientboundPlayerInfoRemovePacket removePacket = new ClientboundPlayerInfoRemovePacket(toRemove);
			for (ServerPlayer player : players) {
				player.connection.send(removePacket);
			}
		}

		currentlyShownInTab.clear();
		currentlyShownInTab.addAll(nextIds);

		List<ClientboundPlayerInfoUpdatePacket.Entry> entries = buildTabEntries(visible);
		if (!entries.isEmpty()) {
			ClientboundPlayerInfoUpdatePacket updatePacket = createUpdatePacket(entries);
			for (ServerPlayer player : players) {
				player.connection.send(updatePacket);
			}
		}

		syncHeaderFooter(server);
	}

	public synchronized void syncHeaderFooter(MinecraftServer server) {
		if (server == null) {
			return;
		}
		ClientboundTabListPacket packet = createTabHeaderFooterPacket();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.connection.send(packet);
		}
	}

	/**
	 * Clears transient session state on server stop while keeping persisted viewers.json intact.
	 */
	public synchronized void onServerStopping() {
		save();
		currentlyShownInTab.clear();
		connectedStreamer = null;
		liveConnected = false;
		liveViewerCount = 0;
		liveLikesCount = 0;
	}

	private List<ClientboundPlayerInfoUpdatePacket.Entry> buildTabEntries(List<ViewerData> visibleRanked) {
		List<ClientboundPlayerInfoUpdatePacket.Entry> entries = new ArrayList<>(visibleRanked.size());
		for (int i = 0; i < visibleRanked.size(); i++) {
			int rank = i + 1;
			ViewerData viewer = visibleRanked.get(i);
			GameProfile profile = new GameProfile(viewer.getTabProfileId(), viewer.getProfileName());
			Component displayName = formatViewerTabEntry(rank, viewer);
			int listOrder = -rank;
			entries.add(new ClientboundPlayerInfoUpdatePacket.Entry(
				viewer.getTabProfileId(),
				profile,
				true,
				0,
				GameType.SURVIVAL,
				displayName,
				false,
				listOrder,
				null
			));
		}
		return entries;
	}

	private static Component formatViewerTabEntry(int rank, ViewerData viewer) {
		ChatFormatting rankColor = switch (rank) {
			case 1 -> ChatFormatting.GOLD;
			case 2 -> ChatFormatting.AQUA;
			case 3 -> ChatFormatting.LIGHT_PURPLE;
			default -> ChatFormatting.GRAY;
		};

		MutableComponent line = Component.empty()
			.append(Component.literal("[#" + rank + "] ").withStyle(rankColor, ChatFormatting.BOLD));
		if (viewer.getRole().hasBadge()) {
			line.append(viewer.getRole().toBadgeComponent());
		}
		line.append(Component.literal(viewer.getDisplayName()).withStyle(ChatFormatting.WHITE))
			.append(Component.literal(" (" + viewer.getPoints() + " pts)").withStyle(ChatFormatting.YELLOW));
		return line;
	}

	private static ClientboundPlayerInfoUpdatePacket createUpdatePacket(List<ClientboundPlayerInfoUpdatePacket.Entry> entries) {
		EnumSet<ClientboundPlayerInfoUpdatePacket.Action> actions = EnumSet.of(
			ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER,
			ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE,
			ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED,
			ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
			ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME,
			ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LIST_ORDER
		);
		ClientboundPlayerInfoUpdatePacket packet = new ClientboundPlayerInfoUpdatePacket(actions, Collections.emptyList());
		((ClientboundPlayerInfoUpdatePacketAccessor) packet).tiktok_setEntries(entries);
		return packet;
	}

	private ClientboundTabListPacket createTabHeaderFooterPacket() {
		if (!liveConnected && viewers.isEmpty() && liveViewerCount == 0) {
			return new ClientboundTabListPacket(Component.empty(), Component.empty());
		}

		Component header;
		if (liveConnected && connectedStreamer != null) {
			header = Component.empty()
				.append(Component.literal("TikTok Live ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
				.append(Component.literal("@" + connectedStreamer).withStyle(ChatFormatting.AQUA))
				.append(Component.literal(" [LIVE]").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
		} else {
			header = Component.empty()
				.append(Component.literal("TikTok Live ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD))
				.append(Component.literal("[OFFLINE TEST]").withStyle(ChatFormatting.YELLOW));
		}

		int displayedLiveCount = Math.max(liveViewerCount, viewers.size());
		MutableComponent footer = Component.empty()
			.append(Component.literal("Stream Viewers: ").withStyle(ChatFormatting.GRAY))
			.append(Component.literal(String.valueOf(displayedLiveCount)).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD))
			.append(Component.literal("  |  ").withStyle(ChatFormatting.DARK_GRAY))
			.append(Component.literal("Tracked: ").withStyle(ChatFormatting.GRAY))
			.append(Component.literal(String.valueOf(viewers.size())).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));

		if (liveLikesCount > 0) {
			footer.append(Component.literal("  |  ").withStyle(ChatFormatting.DARK_GRAY))
				.append(Component.literal("Likes: ").withStyle(ChatFormatting.GRAY))
				.append(Component.literal(String.valueOf(liveLikesCount)).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
		}

		return new ClientboundTabListPacket(header, footer);
	}

	private void load() {
		if (!Files.isRegularFile(saveFile)) {
			return;
		}
		try {
			String json = Files.readString(saveFile, StandardCharsets.UTF_8);
			List<PersistedViewer> loaded = GSON.fromJson(json, VIEWER_LIST_TYPE);
			if (loaded != null) {
				viewers.clear();
				for (PersistedViewer pv : loaded) {
					if (pv != null && pv.uniqueId != null && !pv.uniqueId.isBlank()) {
						ViewerRole role = ViewerRole.fromString(pv.role);
						ViewerData data = new ViewerData(pv.uniqueId, pv.displayName, pv.points, role);
						viewers.put(data.getUniqueId(), data);
					}
				}
			}
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to load viewers.json from {}", saveFile, e);
		}
	}

	private void save() {
		try {
			Files.createDirectories(saveFile.getParent());
			List<PersistedViewer> list = new ArrayList<>(viewers.size());
			for (ViewerData v : viewers.values()) {
				list.add(new PersistedViewer(v.getUniqueId(), v.getDisplayName(), v.getPoints(), v.getRole().name()));
			}
			Files.writeString(saveFile, GSON.toJson(list), StandardCharsets.UTF_8);
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to save viewers.json to {}", saveFile, e);
		}
	}

	private record PersistedViewer(String uniqueId, String displayName, int points, String role) {
	}
}
