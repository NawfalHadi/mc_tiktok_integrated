package com.tiktoksimpleinteraction.client.hud;

import com.tiktoksimpleinteraction.network.StreamStatusPayload;

/**
 * Client-side mirror of live TikTok stream status for the minimal corner HUD.
 */
public final class ClientStreamStatus {
	private static boolean connected = false;
	private static boolean connecting = false;
	private static String streamerName = "";
	private static int liveViewers = 0;
	private static int totalLikes = 0;
	private static long streamStartEpochMs = 0L;
	private static boolean showHud = true;

	private ClientStreamStatus() {
	}

	public static void applySync(StreamStatusPayload payload) {
		connected = payload.connected();
		connecting = payload.connecting();
		streamerName = payload.streamerName() == null ? "" : payload.streamerName();
		liveViewers = Math.max(0, payload.liveViewers());
		totalLikes = Math.max(0, payload.totalLikes());
		streamStartEpochMs = Math.max(0L, payload.streamStartEpochMs());
		showHud = payload.showHud();
	}

	public static void reset() {
		connected = false;
		connecting = false;
		streamerName = "";
		liveViewers = 0;
		totalLikes = 0;
		streamStartEpochMs = 0L;
		showHud = true;
	}

	public static boolean isConnected() {
		return connected;
	}

	public static boolean isConnecting() {
		return connecting;
	}

	public static String getStreamerName() {
		return streamerName;
	}

	public static int getLiveViewers() {
		return liveViewers;
	}

	public static int getTotalLikes() {
		return totalLikes;
	}

	public static long getStreamStartEpochMs() {
		return streamStartEpochMs;
	}

	public static boolean isShowHud() {
		return showHud;
	}
}
