package com.example.co_live.auth;

/**
 * The Community Guidelines everyone agrees to. Raise CURRENT_VERSION when the text in
 * strings.xml changes meaningfully: everyone is then asked to agree again on their next log in.
 */
public final class Guidelines {
    public static final int CURRENT_VERSION = 1;

    private Guidelines() {
    }

    public static boolean isAccepted(Long acceptedVersion) {
        return acceptedVersion != null && acceptedVersion >= CURRENT_VERSION;
    }

    /** Accounts made before birth dates and guidelines existed are asked for them once. */
    public static boolean profileNeedsCompletion(String dateOfBirth, Long acceptedVersion) {
        return BirthDate.parse(dateOfBirth) == null || !isAccepted(acceptedVersion);
    }
}
