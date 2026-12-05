package com.tiktoksimpleinteraction.vault;

import net.minecraft.network.FriendlyByteBuf;

import java.util.Locale;

/**
 * Represents one piled-up gift stack inside the custom Inventory Gift Vault panel.
 * Keyed by (senderHandle + ":" + giftId) so gifts from the same viewer of the same
 * gift type pile up automatically ("@username gifts" x amount).
 */
public final class GiftVaultEntry {
	private final String key;
	private final String giftId;
	private final String giftName;
	private final String senderHandle;
	private String imageUrl;
	private int coinsEach;
	private int amount;
	private long totalCoins;

	public GiftVaultEntry(
		String key,
		String giftId,
		String giftName,
		String senderHandle,
		String imageUrl,
		int coinsEach,
		int amount,
		long totalCoins
	) {
		this.key = key;
		this.giftId = giftId;
		this.giftName = giftName;
		this.senderHandle = senderHandle;
		this.imageUrl = imageUrl == null ? "" : imageUrl;
		this.coinsEach = Math.max(1, coinsEach);
		this.amount = Math.max(1, amount);
		this.totalCoins = Math.max(0L, totalCoins);
	}

	public static String makeKey(String senderHandle, String giftId) {
		String s = (senderHandle == null ? "viewer" : senderHandle.trim().toLowerCase(Locale.ROOT));
		if (s.startsWith("@")) {
			s = s.substring(1);
		}
		String g = (giftId == null ? "default_gift" : giftId.trim().toLowerCase(Locale.ROOT));
		return s + ":" + g;
	}

	public void addPile(int addAmount, int coinValueEach, String latestImageUrl) {
		int safeAdd = Math.max(1, addAmount);
		int safeCoins = Math.max(1, coinValueEach);
		this.amount += safeAdd;
		this.coinsEach = safeCoins;
		this.totalCoins += (long) safeAdd * safeCoins;
		if ((this.imageUrl == null || this.imageUrl.isBlank()) && latestImageUrl != null && !latestImageUrl.isBlank()) {
			this.imageUrl = latestImageUrl;
		}
	}

	public String getKey() {
		return key;
	}

	public String getGiftId() {
		return giftId;
	}

	public String getGiftName() {
		return giftName;
	}

	public String getSenderHandle() {
		return senderHandle;
	}

	public String getDisplayItemName() {
		return "@" + senderHandle + " gifts";
	}

	public String getImageUrl() {
		return imageUrl;
	}

	public int getCoinsEach() {
		return coinsEach;
	}

	public int getAmount() {
		return amount;
	}

	public long getTotalCoins() {
		return totalCoins;
	}

	public void writeToBuf(FriendlyByteBuf buf) {
		buf.writeUtf(key);
		buf.writeUtf(giftId);
		buf.writeUtf(giftName);
		buf.writeUtf(senderHandle);
		buf.writeUtf(imageUrl == null ? "" : imageUrl);
		buf.writeVarInt(coinsEach);
		buf.writeVarInt(amount);
		buf.writeVarLong(totalCoins);
	}

	public static GiftVaultEntry readFromBuf(FriendlyByteBuf buf) {
		String key = buf.readUtf();
		String giftId = buf.readUtf();
		String giftName = buf.readUtf();
		String senderHandle = buf.readUtf();
		String imageUrl = buf.readUtf();
		int coinsEach = buf.readVarInt();
		int amount = buf.readVarInt();
		long totalCoins = buf.readVarLong();
		return new GiftVaultEntry(key, giftId, giftName, senderHandle, imageUrl, coinsEach, amount, totalCoins);
	}
}
