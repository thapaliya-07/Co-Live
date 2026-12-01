package com.example.co_live.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WaveMathTest {
    @Test
    public void waveStartsOnTheMidlineWithNoPhase() {
        assertEquals(60f, WaveMath.y(0f, 60f, 14f, 200f, 0f), 0.001f);
    }

    @Test
    public void crestIsAQuarterWavelengthIn() {
        assertEquals(74f, WaveMath.y(50f, 60f, 14f, 200f, 0f), 0.001f);
        assertEquals(46f, WaveMath.y(150f, 60f, 14f, 200f, 0f), 0.001f);
    }

    @Test
    public void waveRepeatsEveryWavelength() {
        float phase = 1.3f;
        assertEquals(WaveMath.y(37f, 60f, 14f, 200f, phase), WaveMath.y(237f, 60f, 14f, 200f, phase), 0.001f);
    }

    @Test
    public void pointsCoverTheWholeWidthIncludingTheEdge() {
        float[] points = WaveMath.points(100f, 30f, 50f, 10f, 100f, 0f);
        // x = 0, 30, 60, 90 and the right edge at 100.
        assertEquals(10, points.length);
        assertEquals(0f, points[0], 0.001f);
        assertEquals(90f, points[6], 0.001f);
        assertEquals(100f, points[8], 0.001f);
        assertEquals(WaveMath.y(100f, 50f, 10f, 100f, 0f), points[9], 0.001f);
    }

    @Test
    public void pointsForNothingIsEmpty() {
        assertEquals(0, WaveMath.points(0f, 6f, 50f, 10f, 100f, 0f).length);
        assertEquals(0, WaveMath.points(100f, 0f, 50f, 10f, 100f, 0f).length);
    }

    @Test
    public void phaseLoopsOncePerPeriod() {
        assertEquals(0f, WaveMath.phaseAt(0L, 7000L), 0.0001f);
        assertEquals((float) Math.PI, WaveMath.phaseAt(3500L, 7000L), 0.0001f);
        assertEquals(WaveMath.phaseAt(1000L, 7000L), WaveMath.phaseAt(8000L, 7000L), 0.0001f);
    }
}
