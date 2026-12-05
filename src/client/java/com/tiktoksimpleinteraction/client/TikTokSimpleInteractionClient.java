package com.tiktoksimpleinteraction.client;

import com.tiktoksimpleinteraction.client.vault.ClientVaultState;
import com.tiktoksimpleinteraction.network.VaultSyncPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class TikTokSimpleInteractionClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(VaultSyncPayload.TYPE, (payload, context) ->
			context.client().execute(() -> ClientVaultState.applySync(payload))
		);

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
			ClientVaultState.reset()
		);
	}
}
