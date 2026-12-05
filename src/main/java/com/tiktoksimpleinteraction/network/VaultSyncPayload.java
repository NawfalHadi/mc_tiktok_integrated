package com.tiktoksimpleinteraction.network;

import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.vault.GiftVaultEntry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C payload synchronizing the Coin Jar state and 4x4 Gift Vault slots to clients.
 */
public record VaultSyncPayload(
	long totalCoins,
	long coinGoal,
	List<GiftVaultEntry> entries
) implements CustomPacketPayload {

	public static final CustomPacketPayload.Type<VaultSyncPayload> TYPE =
		new CustomPacketPayload.Type<>(TikTokSimpleInteraction.id("vault_sync"));

	public static final StreamCodec<RegistryFriendlyByteBuf, VaultSyncPayload> STREAM_CODEC =
		StreamCodec.ofMember(VaultSyncPayload::write, VaultSyncPayload::read);

	private void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarLong(totalCoins);
		buf.writeVarLong(coinGoal);
		buf.writeVarInt(entries.size());
		for (GiftVaultEntry entry : entries) {
			entry.writeToBuf(buf);
		}
	}

	private static VaultSyncPayload read(RegistryFriendlyByteBuf buf) {
		long totalCoins = buf.readVarLong();
		long coinGoal = buf.readVarLong();
		int size = buf.readVarInt();
		List<GiftVaultEntry> entries = new ArrayList<>(Math.max(0, size));
		for (int i = 0; i < size; i++) {
			entries.add(GiftVaultEntry.readFromBuf(buf));
		}
		return new VaultSyncPayload(totalCoins, coinGoal, entries);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
