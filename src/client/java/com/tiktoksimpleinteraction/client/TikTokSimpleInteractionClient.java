package com.tiktoksimpleinteraction.client;

import com.tiktoksimpleinteraction.TikTokSimpleInteraction;
import com.tiktoksimpleinteraction.client.hud.ClientStreamStatus;
import com.tiktoksimpleinteraction.client.hud.LiveStatusHudRenderer;
import com.tiktoksimpleinteraction.client.vault.ClientVaultState;
import com.tiktoksimpleinteraction.network.StreamStatusPayload;
import com.tiktoksimpleinteraction.network.VaultSyncPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

public class TikTokSimpleInteractionClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(VaultSyncPayload.TYPE, (payload, context) ->
			context.client().execute(() -> ClientVaultState.applySync(payload))
		);

		ClientPlayNetworking.registerGlobalReceiver(StreamStatusPayload.TYPE, (payload, context) ->
			context.client().execute(() -> ClientStreamStatus.applySync(payload))
		);

		HudElementRegistry.addLast(
			TikTokSimpleInteraction.id("live_status_hud"),
			LiveStatusHudRenderer::render
		);

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClientVaultState.reset();
			ClientStreamStatus.reset();
		});
	}
}
