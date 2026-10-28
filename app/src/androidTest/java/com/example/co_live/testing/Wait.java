package com.example.co_live.testing;

import android.os.SystemClock;

/**
 * Espresso waits for the main thread, not for Firebase. Screens update when the emulator answers,
 * so UI checks are retried until they pass or time runs out.
 */
public final class Wait {
    private static final long TIMEOUT_MS = 20_000;
    private static final long STEP_MS = 250;

    private Wait() {}

    public interface Check {
        void run() throws Exception;
    }

    public static void until(Check check) throws Exception {
        long deadline = SystemClock.uptimeMillis() + TIMEOUT_MS;
        while (true) {
            try {
                check.run();
                return;
            } catch (Exception | AssertionError e) {
                if (SystemClock.uptimeMillis() > deadline) throw e;
                SystemClock.sleep(STEP_MS);
            }
        }
    }
}
