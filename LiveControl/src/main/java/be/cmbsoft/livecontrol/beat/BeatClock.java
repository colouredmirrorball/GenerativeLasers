package be.cmbsoft.livecontrol.beat;

import java.util.function.LongSupplier;

import be.cmbsoft.ildaviewer.oscillabstract.beat.BeatHost;
import be.cmbsoft.ildaviewer.oscillabstract.beat.BeatState;
import be.cmbsoft.livecontrol.settings.BeatSettings;
import be.cmbsoft.livecontrol.sources.audio.SampleTap;

/**
 * The tempo clock of LiveControl: what the BPM panel shows and Oscillabstract gets (see {@link BeatHost}).
 * <p>
 * In manual mode it runs at the tempo that was tapped or set. Tapping starts a bar: the first tap of a series is
 * beat 1,
 * the next ones set the tempo (a straight line through the taps, so a single sloppy tap doesn't throw it off).
 * <p>
 * In auto mode it follows the beat the {@link BeatDetector} hears, when it's sure enough of it: it takes over the
 * tempo, and is nudged (sped up or slowed down a little, never set back) until its beats fall on the detected ones.
 * Halving or doubling then sets the clock to half or twice the detected tempo. Tapping still starts a bar, and from
 * three taps on, tells the detector the tempo it should look for.
 * <p>
 * Used on the draw thread; {@link #getPosition()} and the other {@link BeatHost} methods can be read from any thread.
 */
public class BeatClock implements BeatHost
{
    public static final  double MIN_BPM            = 20;
    public static final  double MAX_BPM            = 400;
    // A tap this long after the previous one starts a new series
    private static final long   TAP_TIMEOUT        = 2_000_000_000L;
    private static final int    MAX_TAPS           = 16;
    // Taps that set the tempo in auto mode: fewer can't be trusted
    private static final int    AUTO_HINT_TAPS     = 3;
    // A phase correction is spread over this long
    private static final double CORRECTION_SECONDS = 0.3;
    // While correcting, the clock runs at most this much faster or slower
    private static final double MAX_NUDGE          = 0.2;
    private static final double MIN_MULTIPLIER     = 0.25;
    private static final double MAX_MULTIPLIER     = 4;
    // Tempos this close (in octaves) are the same
    private static final double SAME_TEMPO         = 0.03;
    private static final int    READ_SIZE          = 4096;

    private final    BeatSettings settings;
    private final    LongSupplier time;
    private final    long[]       taps       = new long[MAX_TAPS];
    private final    float[]      buffer     = new float[READ_SIZE];
    private volatile Anchor       anchor;
    // In auto mode: the clock's tempo over the detected one
    private volatile double       multiplier = 1;
    private          int          tapCount;
    // The position of the first tap kept in taps
    private          double       tapStart;
    private volatile long         lastTap;
    // Beats still to catch up (positive) or to lose (negative) to be in sync
    private          double       pendingCorrection;
    private          BeatDetector detector;
    // Samples read from the input before the detector started
    private          long         detectorStart;
    private          long         lastAnalysis;
    private volatile boolean      locked;

    public BeatClock(BeatSettings settings)
    {
        this(settings, System::nanoTime);
    }

    BeatClock(BeatSettings settings, LongSupplier time)
    {
        this.settings = settings;
        this.time = time;
        anchor = new Anchor(time.getAsLong(), 0, clampBpm(settings.getBpm()), 0);
    }

    private static double clampBpm(double bpm)
    {
        return Double.isFinite(bpm) ? Math.max(MIN_BPM, Math.min(MAX_BPM, bpm)) : BeatSettings.DEFAULT_BPM;
    }

    public BeatState getState()
    {
        return BeatHost.state(this);
    }

    /**
     * In auto mode, whether the clock follows the detected beat now; false while the detection isn't sure of it (the
     * clock then keeps going at the last tempo).
     */
    public boolean isLocked()
    {
        return isAuto() && locked;
    }    @Override
    public double getBpm()
    {
        return anchor.bpm();
    }

    /**
     * When the last tap was, in {@link System#nanoTime()}; 0 before the first.
     */
    public long getLastTap()
    {
        return lastTap;
    }    @Override
    public double getPosition()
    {
        return anchor.positionAt(time.getAsLong());
    }

    /**
     * The detection, null until there's audio.
     */
    public BeatDetector getDetector()
    {
        return detector;
    }    @Override
    public int getBeatsPerBar()
    {
        return Math.max(1, settings.getBeatsPerBar());
    }

    public void halve()
    {
        scale(0.5);
    }    @Override
    public int getBeatUnit()
    {
        return settings.getBeatUnit();
    }

    private void scale(double factor)
    {
        if (isAuto())
        {
            multiplier = Math.max(MIN_MULTIPLIER, Math.min(MAX_MULTIPLIER, multiplier * factor));
        }
        setBpm(getBpm() * factor);
    }    @Override
    public float getConfidence()
    {
        BeatDetector current = detector;
        return current == null ? 0 : (float) current.getResult().confidence();
    }

    public void doubleTempo()
    {
        scale(2);
    }    @Override
    public boolean isAuto()
    {
        return settings.isAuto();
    }

    public void setTimeSignature(int beatsPerBar, int beatUnit)
    {
        settings.setBeatsPerBar(Math.max(1, beatsPerBar));
        settings.setBeatUnit(beatUnit);
    }

    /**
     * A tap, at the given time (in {@link System#nanoTime()}: take it when the key or pad was hit, not when it's
     * handled).
     */
    public void tap(long at)
    {
        lastTap = at;
        boolean newSeries = tapCount == 0 || at - taps[tapCount - 1] > TAP_TIMEOUT || at <= taps[tapCount - 1];
        if (newSeries)
        {
            // The tap is beat 1 of the next bar: forward, so the beat and bar pulse right away
            int    perBar = getBeatsPerBar();
            double bar    = Math.floor(anchor.positionAt(at) / perBar) + 1;
            tapStart = bar * perBar;
            taps[0] = at;
            tapCount = 1;
            anchor = new Anchor(at, tapStart, anchor.bpm(), 0);
            pendingCorrection = 0;
            return;
        }
        if (tapCount == MAX_TAPS)
        {
            System.arraycopy(taps, 1, taps, 0, MAX_TAPS - 1);
            tapCount--;
            tapStart++;
        }
        taps[tapCount++] = at;

        // A straight line through the taps: time = first + interval * tap
        double meanIndex = (tapCount - 1) / 2.0;
        double meanTime  = 0;
        for (int i = 0; i < tapCount; i++)
        {
            meanTime += taps[i] - taps[0];
        }
        meanTime /= tapCount;
        double covariance = 0;
        double variance   = 0;
        for (int i = 0; i < tapCount; i++)
        {
            covariance += (i - meanIndex) * (taps[i] - taps[0] - meanTime);
            variance += (i - meanIndex) * (i - meanIndex);
        }
        double interval = covariance / variance;
        if (interval <= 0)
        {
            return;
        }
        double tapped   = clampBpm(60e9 / interval);
        long   lastBeat = taps[0] + Math.round(meanTime + interval * (tapCount - 1 - meanIndex));
        anchor = new Anchor(lastBeat, tapStart + tapCount - 1, tapped, 0);
        pendingCorrection = 0;
        settings.setBpm(tapped);
        if (isAuto() && tapCount >= AUTO_HINT_TAPS)
        {
            hintDetector(tapped);
        }
    }

    /**
     * Makes the detection look for the tapped tempo: the clock follows the detected tempo times a power of two, the
     * one closest to what was tapped; when that's still off, the detection is told the tapped tempo.
     */
    private void hintDetector(double tapped)
    {
        double detected = detector == null ? 0 : detector.getResult().bpm();
        if (detected <= 0)
        {
            multiplier = 1;
        }
        else
        {
            double octaves = Math.round(Math.log(tapped / detected) / Math.log(2));
            multiplier = Math.max(MIN_MULTIPLIER, Math.min(MAX_MULTIPLIER, Math.pow(2, octaves)));
        }
        if (detector != null && (detected <= 0
            || Math.abs(Math.log(tapped / (detected * multiplier)) / Math.log(2)) > SAME_TEMPO))
        {
            detector.hintTempo(tapped / multiplier);
        }
    }

    /**
     * Listens to the audio that came in since the last frame, and moves the clock on. Call it every frame.
     *
     * @param tap the audio input, null when there's none
     */
    public void update(SampleTap tap)
    {
        if (tap != null)
        {
            listen(tap);
        }
        BeatDetector current = detector;
        if (current != null && tap != null)
        {
            BeatDetector.Result result = current.getResult();
            follow(result, tap.timeOf(detectorStart + result.endSample()));
        }
        advance(time.getAsLong());
    }

    private void listen(SampleTap tap)
    {
        int rate = tap.getSampleRate();
        if (rate <= 0)
        {
            return;
        }
        if (detector == null || detector.getSampleRate() != rate)
        {
            // Start with what comes in from now on
            while (tap.read(buffer) == buffer.length)
            {
                // Skip
            }
            detector = new BeatDetector(rate, settings);
            detectorStart = tap.getReadCount();
            lastAnalysis = 0;
        }
        int count;
        do
        {
            count = tap.read(buffer);
            detector.process(buffer, 0, count);
        }
        while (count == buffer.length);
    }    public void setAuto(boolean auto)
    {
        settings.setAuto(auto);
        multiplier = 1;
        pendingCorrection = 0;
        if (!auto)
        {
            locked = false;
            settings.setBpm(getBpm());
        }
    }

    /**
     * In auto mode, takes over the tempo of a new analysis and sets up a phase correction, when the detection is sure
     * enough.
     *
     * @param endTime when the last sample of the analysis came in
     */
    void follow(BeatDetector.Result result, long endTime)
    {
        if (result.sequence() == lastAnalysis)
        {
            return;
        }
        lastAnalysis = result.sequence();
        locked = result.hasBeat() && result.confidence() >= settings.getMinConfidence();
        if (!isAuto() || !locked)
        {
            return;
        }
        double bpm = clampBpm(result.bpm() * multiplier);
        long   now = time.getAsLong();
        anchor = new Anchor(now, anchor.positionAt(now), bpm, anchor.nudge());

        // The last beat the detector heard, moved by the offset (positive: the clock runs ahead)
        double beatNanos = 60e9 / result.bpm();
        long beatTime = endTime - Math.round(result.phase() * beatNanos)
            - Math.round(settings.getOffsetMs() * 1e6);
        double position = anchor.positionAt(beatTime);
        // Detected beats fall on whole beats of the clock when it's as fast or faster (at twice the tempo: on every
        // other beat), on half beats when it's half as fast

        double grid  = Math.min(1, multiplier);
        double error = position - grid * Math.round(position / grid);
        pendingCorrection = -error * Math.max(0, Math.min(1, settings.getPhaseCorrection()));
    }    /**
     * Sets the tempo, keeping the beat where it is. In auto mode the detection takes over again when it's sure.
     */
    public void setBpm(double bpm)
    {
        long   now   = time.getAsLong();
        double tempo = clampBpm(bpm);
        anchor = new Anchor(now, anchor.positionAt(now), tempo, 0);
        pendingCorrection = 0;
        settings.setBpm(tempo);
    }

    /**
     * Moves the anchor to now and sets the nudge that catches up the pending correction.
     */
    void advance(long now)
    {
        Anchor current = anchor;
        double elapsed = (now - current.time()) / 1e9;
        pendingCorrection -= current.nudge() * elapsed;
        if (Math.signum(pendingCorrection) != Math.signum(current.nudge()) && current.nudge() != 0)
        {
            // Caught up
            pendingCorrection = 0;
        }
        double base  = current.bpm() / 60;
        double nudge = pendingCorrection / CORRECTION_SECONDS;
        nudge = Math.max(-MAX_NUDGE * base, Math.min(MAX_NUDGE * base, nudge));
        if (Math.abs(pendingCorrection) < 1e-4)
        {
            nudge = 0;
        }
        anchor = new Anchor(now, current.positionAt(now), current.bpm(), nudge);
    }

    /**
     * The clock at one moment: its position then, and how fast it goes.
     *
     * @param time     when, in {@link System#nanoTime()}
     * @param position beats counted then
     * @param bpm      the tempo
     * @param nudge    beats per second on top of the tempo, while correcting the phase
     */
    private record Anchor(long time, double position, double bpm, double nudge)
    {
        double positionAt(long at)
        {
            return position + (at - time) / 1e9 * (bpm / 60 + nudge);
        }

    }

















}
