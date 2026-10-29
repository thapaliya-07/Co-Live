package com.example.co_live;

/** Where the app opens: home when signed in, a short welcome the first time, otherwise sign in. */
public enum LaunchRoute {
    HOME, WELCOME, LOGIN;

    public static LaunchRoute pick(boolean signedIn, boolean seenWelcome) {
        if (signedIn) return HOME;
        return seenWelcome ? LOGIN : WELCOME;
    }
}
