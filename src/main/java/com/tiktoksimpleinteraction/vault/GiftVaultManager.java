package com.tiktoksimpleinteraction.vault;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.gift.GiftLocalStorage;
import com.tiktoksimpleinteraction.item.TikTokGiftItem;
import com.tiktoksimpleinteraction.network.VaultSyncPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-side manager for the Coin Jar and piled-up Gift Vault slots.
 * Persists state to config/tiktok_simple_interaction/vault.json and syncs to clients.
 */
public final class GiftVaultManager {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final long DEFAULT_COIN_GOAL = 1000L;

	private final Path saveFile;
	private final Map<String, GiftVaultEntry> entries = new LinkedHashMap<>();
	private long totalCoins = 0L;
	private long coinGoal = DEFAULT_COIN_GOAL;

	public GiftVaultManager() {
		GiftLocalStorage.init();
		this.saveFile = GiftLocalStorage.getRootDir().resolve("vault.json");
		load();
	}

	public synchronized GiftVaultEntry recordCollectedGift(
		MinecraftServer server,
		String rawGiftId,
		String giftName,
		String senderName,
		String imageUrl,
		int amount,
		int coinValueEach
	) {
		String safeId = GiftLocalStorage.sanitizeGiftId(rawGiftId, giftName);
		String handle = TikTokGiftItem.normalizeHandle(senderName);
		String key = GiftVaultEntry.makeKey(handle, safeId);
		int safeAmount = Math.max(1, amount);
		int safeCoins = Math.max(1, coinValueEach);

		// Make sure the gift image is cached locally (reuses local storage if already present)
		GiftLocalStorage.ensureCachedAsync(safeId, giftName, safeCoins, imageUrl);

		this.totalCoins += (long) safeAmount * safeCoins;

		GiftVaultEntry entry = entries.get(key);
		if (entry == null) {
			entry = new GiftVaultEntry(
				key,
				safeId,
				(giftName == null || giftName.isBlank()) ? safeId : giftName,
				handle,
				imageUrl,
				safeCoins,
				safeAmount,
				(long) safeAmount * safeCoins
			);
			entries.put(key, entry);
		} else {
			entry.addPile(safeAmount, safeCoins, imageUrl);
		}

		save();
		syncAll(server);
		return entry;
	}

	public synchronized void addCoinsOnly(MinecraftServer server, long deltaCoins) {
		this.totalCoins = Math.max(0L, this.totalCoins + deltaCoins);
		save();
		syncAll(server);
	}

	public synchronized void setCoinGoal(MinecraftServer server, long newGoal) {
		this.coinGoal = Math.max(1L, newGoal);
		save();
		syncAll(server);
	}

	public synchronized void clear(MinecraftServer server) {
		this.entries.clear();
		this.totalCoins = 0L;
		save();
		syncAll(server);
	}

	public synchronized long getTotalCoins() {
		return totalCoins;
	}

	public synchronized long getCoinGoal() {
		return coinGoal;
	}

	public synchronized List<GiftVaultEntry> getEntriesSnapshot() {
		return new ArrayList<>(entries.values());
	}

	public synchronized void syncToPlayer(ServerPlayer player) {
		if (player != null && ServerPlayNetworking.canSend(player, VaultSyncPayload.TYPE)) {
			ServerPlayNetworking.send(player, new VaultSyncPayload(totalCoins, coinGoal, getEntriesSnapshot()));
		}
	}

	public synchronized void syncAll(MinecraftServer server) {
		if (server == null) {
			return;
		}
		VaultSyncPayload payload = new VaultSyncPayload(totalCoins, coinGoal, getEntriesSnapshot());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, VaultSyncPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	private void load() {
		if (!Files.isRegularFile(saveFile)) {
			return;
		}
		try {
			String json = Files.readString(saveFile, StandardCharsets.UTF_8);
			PersistedVault data = GSON.fromJson(json, PersistedVault.class);
			if (data != null) {
				this.totalCoins = Math.max(0L, data.totalCoins);
				this.coinGoal = Math.max(1L, data.coinGoal > 0 ? data.coinGoal : DEFAULT_COIN_GOAL);
				this.entries.clear();
				if (data.entries != null) {
					for (GiftVaultEntry e : data.entries) {
						if (e != null && e.getKey() != null) {
							this.entries.put(e.getKey(), e);
						}
					}
				}
			}
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to load Gift Vault state from {}", saveFile, e);
		}
	}

	private void save() {
		try {
			Files.createDirectories(saveFile.getParent());
			PersistedVault data = new PersistedVault(totalCoins, coinGoal, new ArrayList<>(entries.values()));
			Files.writeString(saveFile, GSON.toJson(data), StandardCharsets.UTF_8);
		} catch (Exception e) {
			TikTokSimpleInteraction.LOGGER.warn("Failed to save Gift Vault state to {}", saveFile, e);
		}
	}

	private record PersistedVault(long totalCoins, long coinGoal, List<GiftVaultEntry> entries) {
	}
}
