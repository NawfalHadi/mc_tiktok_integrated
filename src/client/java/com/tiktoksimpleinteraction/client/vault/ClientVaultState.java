package com.tiktoksimpleinteraction.client.vault;

import com.tiktoksimpleinteraction.client.gift.GiftTextureCache;
import com.tiktoksimpleinteraction.client.ui.GiftVaultPanelRenderer;
import com.tiktoksimpleinteraction.network.VaultSyncPayload;
import com.tiktoksimpleinteraction.vault.GiftVaultEntry;

import java.util.Collections;
import java.util.List;

/**
 * Client-side mirror of the server's Coin Jar and 4x4 Gift Vault slots.
 */
public final class ClientVaultState {
	private static long totalCoins = 0L;
	private static long coinGoal = 1000L;
	private static List<GiftVaultEntry> entries = Collections.emptyList();

	private ClientVaultState() {
	}

	public static void applySync(VaultSyncPayload payload) {
		totalCoins = Math.max(0L, payload.totalCoins());
		coinGoal = Math.max(1L, payload.coinGoal());
		entries = List.copyOf(payload.entries());
		if (entries.isEmpty()) {
			GiftVaultPanelRenderer.resetScroll();
		}

		// Proactively ensure every gift icon in the vault is loaded/cached locally
		for (GiftVaultEntry entry : entries) {
			GiftTextureCache.prefetch(entry.getGiftId(), entry.getGiftName(), entry.getCoinsEach(), entry.getImageUrl());
		}
	}

	public static void reset() {
		totalCoins = 0L;
		coinGoal = 1000L;
		entries = Collections.emptyList();
		GiftVaultPanelRenderer.resetScroll();
	}

	public static long getTotalCoins() {
		return totalCoins;
	}

	public static long getCoinGoal() {
		return coinGoal;
	}

	public static double getFillRatio() {
		if (coinGoal <= 0) {
			return 0.0;
		}
		return Math.max(0.0, Math.min(1.0, (double) totalCoins / (double) coinGoal));
	}

	public static List<GiftVaultEntry> getEntries() {
		return entries;
	}
}
