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
import org.jspecify.annotations.Nullable;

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
 * When totalCoins reaches coinGoal, snapshots the cycle, resets the Jar and clears all slots,
 * and triggers the registered JarFullListener (Villager Parade + Signed Gift Book).
 */
public final class GiftVaultManager {
	@FunctionalInterface
	public interface JarFullListener {
		void onJarFull(
			MinecraftServer server,
			@Nullable ServerPlayer triggerPlayer,
			List<GiftVaultEntry> snapshotEntries,
			long snapshotCoins
		);
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final long DEFAULT_COIN_GOAL = 1000L;

	private final Path saveFile;
	private final Map<String, GiftVaultEntry> entries = new LinkedHashMap<>();
	private long totalCoins = 0L;
	private long coinGoal = DEFAULT_COIN_GOAL;
	private @Nullable JarFullListener jarFullListener = null;

	public GiftVaultManager() {
		GiftLocalStorage.init();
		this.saveFile = GiftLocalStorage.getRootDir().resolve("vault.json");
		load();
	}

	public void setJarFullListener(@Nullable JarFullListener listener) {
		this.jarFullListener = listener;
	}

	public GiftVaultEntry recordCollectedGift(
		MinecraftServer server,
		@Nullable ServerPlayer collector,
		String rawGiftId,
		String giftName,
		String senderName,
		String imageUrl,
		int amount,
		int coinValueEach
	) {
		GiftVaultEntry entry;
		List<GiftVaultEntry> fullSnapshot = null;
		long fullCoins = 0L;

		synchronized (this) {
			String safeId = GiftLocalStorage.sanitizeGiftId(rawGiftId, giftName);
			String handle = TikTokGiftItem.normalizeHandle(senderName);
			String key = GiftVaultEntry.makeKey(handle, safeId);
			int safeAmount = Math.max(1, amount);
			int safeCoins = Math.max(1, coinValueEach);

			// Reuse local storage if already cached; only fetch if missing
			GiftLocalStorage.ensureCachedAsync(safeId, giftName, safeCoins, imageUrl);

			this.totalCoins += (long) safeAmount * safeCoins;

			entry = entries.get(key);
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

			if (this.totalCoins >= this.coinGoal) {
				fullSnapshot = new ArrayList<>(entries.values());
				fullCoins = this.totalCoins;
				this.entries.clear();
				this.totalCoins = 0L;
			}

			save();
			syncAll(server);
		}

		if (fullSnapshot != null && jarFullListener != null) {
			jarFullListener.onJarFull(server, collector, fullSnapshot, fullCoins);
		}
		return entry;
	}

	public void addCoinsOnly(MinecraftServer server, @Nullable ServerPlayer triggerPlayer, long deltaCoins) {
		List<GiftVaultEntry> fullSnapshot = null;
		long fullCoins = 0L;

		synchronized (this) {
			this.totalCoins = Math.max(0L, this.totalCoins + deltaCoins);
			if (this.totalCoins >= this.coinGoal) {
				fullSnapshot = new ArrayList<>(entries.values());
				fullCoins = this.totalCoins;
				this.entries.clear();
				this.totalCoins = 0L;
			}
			save();
			syncAll(server);
		}

		if (fullSnapshot != null && jarFullListener != null) {
			jarFullListener.onJarFull(server, triggerPlayer, fullSnapshot, fullCoins);
		}
	}

	/**
	 * Immediately snapshots and resets the Jar + 4x4 slots and fires the Jar-Full celebration.
	 * Useful for offline testing via /tiktok trigger jar_full.
	 */
	public void triggerJarFullReset(
		MinecraftServer server,
		@Nullable ServerPlayer triggerPlayer,
		List<GiftVaultEntry> fallbackDemoEntries,
		long fallbackCoins
	) {
		List<GiftVaultEntry> snapshot;
		long snapshotCoins;

		synchronized (this) {
			if (entries.isEmpty()) {
				snapshot = new ArrayList<>(fallbackDemoEntries);
				snapshotCoins = Math.max(this.totalCoins, fallbackCoins);
			} else {
				snapshot = new ArrayList<>(entries.values());
				snapshotCoins = Math.max(this.totalCoins, this.coinGoal);
			}
			this.entries.clear();
			this.totalCoins = 0L;
			save();
			syncAll(server);
		}

		if (jarFullListener != null) {
			jarFullListener.onJarFull(server, triggerPlayer, snapshot, snapshotCoins);
		}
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
