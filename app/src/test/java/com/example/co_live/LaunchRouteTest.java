package com.example.co_live;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LaunchRouteTest {
    @Test
    public void signedInUsersGoStraightHome() {
        assertEquals(LaunchRoute.HOME, LaunchRoute.pick(true, false));
        assertEquals(LaunchRoute.HOME, LaunchRoute.pick(true, true));
    }

    @Test
    public void firstTimeVisitorsSeeTheWelcome() {
        assertEquals(LaunchRoute.WELCOME, LaunchRoute.pick(false, false));
    }

    @Test
    public void returningVisitorsSkipToSignIn() {
        assertEquals(LaunchRoute.LOGIN, LaunchRoute.pick(false, true));
    }
}
