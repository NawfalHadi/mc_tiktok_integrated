package com.tiktoksimpleinteraction.viewer;

import com.mojang.authlib.GameProfile;
import com.tiktoksimpleinteraction.mixin.ClientboundPlayerInfoUpdatePacketAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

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
 * Tracks active TikTok Live viewers (with rank and points) and syncs them into
 * the Minecraft Tab list using fake player info entries + a custom Tab header/footer.
 */
public final class ViewerTabManager {
	private static final int MAX_TAB_VIEWERS = 60;

	private static final Comparator<ViewerData> RANK_COMPARATOR = Comparator
		.comparingInt(ViewerData::getPoints).reversed()
		.thenComparing(ViewerData::getDisplayName, String.CASE_INSENSITIVE_ORDER)
		.thenComparing(ViewerData::getUniqueId);

	private final Map<String, ViewerData> viewers = new LinkedHashMap<>();
	private final Set<UUID> currentlyShownInTab = new HashSet<>();

	private String connectedStreamer = null;
	private boolean liveConnected = false;
	private int liveViewerCount = 0;

	public ViewerData registerOrAddPoints(MinecraftServer server, String uniqueId, String displayName, int deltaPoints) {
		String key = ViewerData.normalizeKey(uniqueId);
		ViewerData data = viewers.get(key);
		if (data == null) {
			data = new ViewerData(key, displayName, Math.max(0, deltaPoints));
			viewers.put(key, data);
		} else {
			data.setDisplayName(displayName);
			if (deltaPoints != 0) {
				data.addPoints(deltaPoints);
			} else {
				data.touch();
			}
		}
		syncAll(server);
		return data;
	}

	public boolean removeViewer(MinecraftServer server, String uniqueId) {
		String key = ViewerData.normalizeKey(uniqueId);
		ViewerData removed = viewers.remove(key);
		if (removed != null) {
			syncAll(server);
			return true;
		}
		return false;
	}

	public void clearViewers(MinecraftServer server) {
		viewers.clear();
		liveViewerCount = 0;
		syncAll(server);
	}

	public void setStreamState(MinecraftServer server, String streamerUsername, boolean connected) {
		this.connectedStreamer = streamerUsername;
		this.liveConnected = connected;
		if (!connected) {
			this.liveViewerCount = 0;
		}
		syncAll(server);
	}

	public void setLiveViewerCount(MinecraftServer server, int count) {
		int sanitized = Math.max(0, count);
		if (this.liveViewerCount != sanitized) {
			this.liveViewerCount = sanitized;
			syncHeaderFooter(server);
		}
	}

	public int getLiveViewerCount() {
		return liveViewerCount;
	}

	public int getTrackedViewerCount() {
		return viewers.size();
	}

	public List<ViewerData> getRankedViewers() {
		List<ViewerData> sorted = new ArrayList<>(viewers.values());
		sorted.sort(RANK_COMPARATOR);
		return sorted;
	}

	public int getRankOf(String uniqueId) {
		String key = ViewerData.normalizeKey(uniqueId);
		List<ViewerData> ranked = getRankedViewers();
		for (int i = 0; i < ranked.size(); i++) {
			if (ranked.get(i).getUniqueId().equals(key)) {
				return i + 1;
			}
		}
		return -1;
	}

	public ViewerData getViewer(String uniqueId) {
		return viewers.get(ViewerData.normalizeKey(uniqueId));
	}

	/**
	 * Sends full viewer list + header/footer to a single newly joined player.
	 */
	public void syncToPlayer(ServerPlayer player) {
		List<ViewerData> ranked = getRankedViewers();
		List<ClientboundPlayerInfoUpdatePacket.Entry> entries = buildTabEntries(ranked);
		if (!entries.isEmpty()) {
			player.connection.send(createUpdatePacket(entries));
		}
		player.connection.send(createTabHeaderFooterPacket());
	}

	/**
	 * Recomputes rankings and broadcasts Tab list additions, updates, removals, and header/footer.
	 */
	public void syncAll(MinecraftServer server) {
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

		// Remove entries that are no longer in the top visible list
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

	public void syncHeaderFooter(MinecraftServer server) {
		if (server == null) {
			return;
		}
		ClientboundTabListPacket packet = createTabHeaderFooterPacket();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.connection.send(packet);
		}
	}

	public void reset() {
		viewers.clear();
		currentlyShownInTab.clear();
		connectedStreamer = null;
		liveConnected = false;
		liveViewerCount = 0;
	}

	private List<ClientboundPlayerInfoUpdatePacket.Entry> buildTabEntries(List<ViewerData> visibleRanked) {
		List<ClientboundPlayerInfoUpdatePacket.Entry> entries = new ArrayList<>(visibleRanked.size());
		for (int i = 0; i < visibleRanked.size(); i++) {
			int rank = i + 1;
			ViewerData viewer = visibleRanked.get(i);
			GameProfile profile = new GameProfile(viewer.getTabProfileId(), viewer.getProfileName());
			Component displayName = formatViewerTabEntry(rank, viewer);
			// Higher listOrder sorts first in PlayerTabOverlay. Real players default to 0,
			// so using -rank places real players at the top followed by #1, #2, #3, ...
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

		return Component.empty()
			.append(Component.literal("[#" + rank + "] ").withStyle(rankColor, ChatFormatting.BOLD))
			.append(Component.literal(viewer.getDisplayName()).withStyle(ChatFormatting.WHITE))
			.append(Component.literal(" (" + viewer.getPoints() + " pts)").withStyle(ChatFormatting.YELLOW));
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
		Component footer = Component.empty()
			.append(Component.literal("Stream Viewers: ").withStyle(ChatFormatting.GRAY))
			.append(Component.literal(String.valueOf(displayedLiveCount)).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD))
			.append(Component.literal("  |  ").withStyle(ChatFormatting.DARK_GRAY))
			.append(Component.literal("Tracked: ").withStyle(ChatFormatting.GRAY))
			.append(Component.literal(String.valueOf(viewers.size())).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));

		return new ClientboundTabListPacket(header, footer);
	}
}
