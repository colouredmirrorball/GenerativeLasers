package be.cmbsoft.livecontrol.beat;

import org.junit.jupiter.api.Test;

import be.cmbsoft.livecontrol.settings.BeatSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeatClockTest
{
    private static final long SECOND = 1_000_000_000L;

    private final BeatSettings settings = new BeatSettings();
    private       long         now      = 10 * SECOND;
    private final BeatClock    clock    = new BeatClock(settings, () -> now);

    @Test
    void runsAtTheTempoOfTheSettings()
    {
        double start = clock.getPosition();
        now += SECOND;
        assertEquals(2, clock.getPosition() - start, 1e-9);
        assertEquals(120, clock.getBpm());
    }

    @Test
    void tappingStartsABarAndSetsTheTempo()
    {
        now += 1_300_000_000L;
        clock.tap(now);
        // The first tap is beat 1
        assertEquals(1, clock.getState().beatInBar());
        assertEquals(0, clock.getState().phase(), 1e-9);
        // 125 BPM: 0.48 s apart, a little sloppy
        long[] jitter = {5, -8, 3, 0, -4, 6, -2};
        long   first  = now;
        for (int i = 1; i <= jitter.length; i++)
        {
            now = first + i * 480_000_000L + jitter[i - 1] * 1_000_000L;
            clock.tap(now);
        }
        assertEquals(125, clock.getBpm(), 1);
        assertEquals(125, settings.getBpm(), 1);
        // Eight taps: on beat 4 of the second bar, half a beat later, give or take the sloppiness
        now = first + 7 * 480_000_000L + 240_000_000L;
        assertEquals(4, clock.getState().beatInBar());
        assertEquals(0.5, clock.getState().phase(), 0.05);
    }

    @Test
    void aPauseStartsANewSeries()
    {
        clock.tap(now);
        now += 400_000_000L;
        clock.tap(now);
        assertEquals(150, clock.getBpm(), 1e-6);
        now += 3 * SECOND;
        clock.tap(now);
        // Still 150: one tap only starts a bar
        assertEquals(150, clock.getBpm(), 1e-6);
        assertEquals(1, clock.getState().beatInBar());
    }

    @Test
    void halvingAndDoublingKeepTheBeat()
    {
        now += 250_000_000L;
        double before = clock.getPosition();
        clock.doubleTempo();
        assertEquals(240, clock.getBpm());
        assertEquals(before, clock.getPosition(), 1e-9);
        clock.halve();
        clock.halve();
        assertEquals(60, clock.getBpm());
        clock.setBpm(1000);
        assertEquals(BeatClock.MAX_BPM, clock.getBpm());
    }

    @Test
    void timeSignature()
    {
        clock.setTimeSignature(3, 4);
        now += 3 * SECOND;
        // 6 beats at 120 BPM: two bars of three
        assertEquals(1, clock.getState().beatInBar());
        assertEquals(2, clock.getState().bar());
    }

    @Test
    void autoModeFollowsTheDetectedBeat()
    {
        settings.setAuto(true);
        clock.setAuto(true);
        // Heard: 126 BPM, the last beat a fifth of a beat before the end of the audio, which came in just now
        BeatDetector.Result heard = new BeatDetector.Result(1, 126, 126, 0.6, 0.2, 0, -20, false);
        long                beat  = Math.round(60e9 / 126);
        for (int frame = 0; frame < 200; frame++)
        {
            long end = now;
            // The same beat grid, a new analysis every 6 frames
            double phase = ((now - 10 * SECOND) / (double) beat + 0.2) % 1;
            heard = new BeatDetector.Result(1 + frame / 6, 126, 126, 0.6, phase, 0, -20, false);
            clock.follow(heard, end);
            clock.advance(now);
            now += 16_666_667L;
        }
        assertTrue(clock.isLocked());
        assertEquals(126, clock.getBpm(), 1e-6);
        // On the grid: a fifth of a beat after a detected beat when 10 s had gone by
        double sinceGrid = ((now - 10 * SECOND) / (double) beat + 0.2) % 1;
        double error     = clock.getState().phase() - sinceGrid;
        assertEquals(0, error - Math.round(error), 0.02);

        // Halving follows half the detected tempo from then on
        clock.halve();
        heard = new BeatDetector.Result(1000, 126, 126, 0.6, 0, 0, -20, false);
        clock.follow(heard, now);
        assertEquals(63, clock.getBpm(), 1e-6);
    }

    @Test
    void autoModeKeepsGoingWhenUnsure()
    {
        settings.setAuto(true);
        clock.setAuto(true);
        clock.follow(new BeatDetector.Result(1, 90, 90, 0.05, 0, 0, -60, false), now);
        assertEquals(120, clock.getBpm());
        assertFalse(clock.isLocked());
    }

}
