package be.cmbsoft.livecontrol.beat;

import java.util.Random;

import org.junit.jupiter.api.Test;

import be.cmbsoft.livecontrol.settings.BeatSettings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeatDetectorTest
{
    private static final int SAMPLE_RATE = 44100;

    @Test
    void findsTheTempoAndBeatOfAKickDrum()
    {
        for (double bpm : new double[]{92, 120, 128, 140, 174})
        {
            BeatDetector detector = new BeatDetector(SAMPLE_RATE, new BeatSettings());
            Song         song     = new Song(bpm, 0.13, 7);
            feed(detector, song, 10);
            BeatDetector.Result result = detector.getResult();
            assertEquals(bpm, result.bpm(), bpm * 0.01, "tempo of " + bpm);
            assertTrue(result.confidence() > 0.3, "confidence " + result.confidence() + " at " + bpm);
            assertEquals(0, phaseError(song, result), 0.06, "phase at " + bpm);
        }
    }

    private static void feed(BeatDetector detector, Song song, double seconds)
    {
        float[] block = new float[441];
        int     total = (int) (seconds * SAMPLE_RATE);
        for (int done = 0; done < total; done += block.length)
        {
            for (int i = 0; i < block.length; i++)
            {
                block[i] = song.next();
            }
            detector.process(block, 0, block.length);
        }
    }

    /**
     * How far (in beats, -0.5 to 0.5) the beat the detector found is from the beat of the song.
     */
    private static double phaseError(Song song, BeatDetector.Result result)
    {
        double songPhase = song.phaseAt(result.endSample());
        double error     = result.phase() - songPhase;
        return error - Math.round(error);
    }

    @Test
    void findsTheBeatOfAFullerPattern()
    {
        // Kicks on the beats, hi-hats on the offbeats, a snare on 2 and 4, in some noise
        BeatDetector detector = new BeatDetector(SAMPLE_RATE, new BeatSettings());
        Song         song     = new Song(124, 0.37, 11).withHats().withSnare();
        feed(detector, song, 12);
        BeatDetector.Result result = detector.getResult();
        assertEquals(124, result.bpm(), 1.5);
        assertEquals(0, phaseError(song, result), 0.08);
    }

    @Test
    void followsATempoChange()
    {
        BeatDetector detector = new BeatDetector(SAMPLE_RATE, new BeatSettings());
        feed(detector, new Song(120, 0, 3), 8);
        assertEquals(120, detector.getResult().bpm(), 1.5);
        Song faster = new Song(135, 0.2, 5);
        feed(detector, faster, 12);
        assertEquals(135, detector.getResult().bpm(), 1.5);
        assertEquals(0, phaseError(faster, detector.getResult()), 0.08);
    }

    @Test
    void silenceAndNoiseHaveNoConfidence()
    {
        BeatDetector detector = new BeatDetector(SAMPLE_RATE, new BeatSettings());
        feed(detector, new Song(0, 0, 1).withoutBeat(0), 8);
        assertFalse(detector.getResult().hasBeat());
        assertEquals(0, detector.getResult().confidence(), 0.01);
        assertTrue(detector.getResult().gated());

        BeatDetector noisy = new BeatDetector(SAMPLE_RATE, new BeatSettings());
        feed(noisy, new Song(0, 0, 1).withoutBeat(0.2f), 8);
        assertTrue(noisy.getResult().confidence() < 0.15, "confidence " + noisy.getResult().confidence());
    }

    @Test
    void parabolaTop()
    {
        assertEquals(0, BeatDetector.parabolicOffset(1, 2, 1), 1e-9);
        assertEquals(0.5, BeatDetector.parabolicOffset(0, 1, 1), 1e-9);
        assertEquals(0, BeatDetector.parabolicOffset(1, 0, 1), 1e-9);
    }

    /**
     * Synthetic drums: a kick (a falling sine with a click) on every beat, optionally more, and noise.
     */
    private static final class Song
    {
        private final double  bpm;
        private final double  offset;
        private final Random  random;
        private       long    sample;
        private       boolean hats;
        private       boolean snare;
        private       boolean beat  = true;
        private       float   noise = 0.02f;

        /**
         * @param offset where the first beat falls, in beats
         */
        Song(double bpm, double offset, long seed)
        {
            this.bpm = bpm;
            this.offset = offset;
            random = new Random(seed);
        }

        Song withHats()
        {
            hats = true;
            return this;
        }

        Song withSnare()
        {
            snare = true;
            return this;
        }

        Song withoutBeat(float noise)
        {
            beat = false;
            this.noise = noise;
            return this;
        }

        /**
         * How far into a beat the song is just before this sample.
         */
        double phaseAt(long at)
        {
            double beats = (at / (double) SAMPLE_RATE) * bpm / 60 - offset;
            return beats - Math.floor(beats);
        }

        float next()
        {
            double value = noise * (random.nextFloat() * 2 - 1);
            if (beat)
            {
                double beatLength = 60 / bpm;
                double beats      = (sample / (double) SAMPLE_RATE) / beatLength - offset;
                double phase      = beats - Math.floor(beats);
                double sinceBeat  = phase * beatLength;
                value += kick(sinceBeat);
                long count = (long) Math.floor(beats);
                if (hats)
                {
                    double sinceHat = ((phase + 0.5) % 1) * beatLength;
                    value += 0.15 * (random.nextFloat() * 2 - 1) * Math.exp(-sinceHat * 60);
                }
                if (snare && Math.floorMod(count, 2) == 1)
                {
                    value += 0.3 * (random.nextFloat() * 2 - 1) * Math.exp(-sinceBeat * 18);
                }
            }
            sample++;
            return (float) Math.max(-1, Math.min(1, value));
        }

        private static double kick(double time)
        {
            double frequency = 50 + 100 * Math.exp(-time * 30);
            return 0.7 * Math.sin(2 * Math.PI * frequency * time) * Math.exp(-time * 9);
        }

    }

}
