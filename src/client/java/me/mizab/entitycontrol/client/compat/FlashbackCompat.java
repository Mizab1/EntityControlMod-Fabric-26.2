package me.mizab.entitycontrol.client.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Reflection bridge for checking Flashback replay playback without requiring Flashback at compile time.
 */
public final class FlashbackCompat {
	private static final MethodHandle IS_IN_REPLAY = resolveIsInReplay();

	private FlashbackCompat() {
	}

	private static MethodHandle resolveIsInReplay() {
		try {
			Class<?> flashbackClass = Class.forName("com.moulberry.flashback.Flashback");
			return MethodHandles.lookup().findStatic(flashbackClass, "isInReplay", MethodType.methodType(boolean.class));
		} catch (Throwable ignored) {
			return null;
		}
	}

	public static boolean isInReplay() {
		if (IS_IN_REPLAY == null) {
			return false;
		}
		try {
			return (boolean) IS_IN_REPLAY.invokeExact();
		} catch (Throwable ignored) {
			return false;
		}
	}
}
