package be.cmbsoft.livecontrol.beat;

import be.cmbsoft.livecontrol.settings.BeatSettings;

/**
 * Finds the tempo and the beat in audio, from samples fed to {@link #process(float[], int, int)}.
 * <ol>
 *     <li>Onsets: every {@link #HOP} samples, the spectrum of the last {@link #FFT_SIZE} is compared with the one
 *     before. How much louder it got, summed over the frequency band in the settings (spectral flux on a log scale),
 *     says how much a note or drum starts there. The same for the bass alone, where most music has its beat (kick
 *     drums), rather than in between (hi-hats). Both together make the onset envelope, about 86 values a second, the
 *     bass counting as much more as the bass emphasis in the settings says.</li>
 *     <li>Tempo: a few times a second, the envelope of the last seconds is compared with itself, shifted by every
 *     beat length in the tempo range (autocorrelation). Music with a beat looks much like itself a beat later. A
 *     preference for tempos near the preferred one breaks ties between a tempo and its double or half.</li>
 *     <li>Beat: where the onsets line up best with a grid of beats at that tempo, mostly the recent ones, is where
 *     the beats are.</li>
 * </ol>
 * The tempo found is smoothed, and only switches to a quite different one when that keeps being found for a while.
 * <p>
 * Not thread safe: feed and read it on one thread. {@link #getResult()} can be read from any thread.
 */
public class BeatDetector
{
    public static final  int    FFT_SIZE           = 1024;
    public static final  int    HOP                = FFT_SIZE / 2;
    // Analyse every this many hops: about 10 times a second
    private static final int    ANALYSIS_HOPS      = 8;
    private static final double MAX_WINDOW_SECONDS = 20;
    // Onsets are measured against the average of the envelope this many hops around them (about 0.1 s each side)
    private static final int    DETREND_HOPS       = 8;
    // Compresses the spectrum before comparing, so quiet parts of the music count too
    private static final double LOG_GAIN           = 10;
    // A tempo this far from the current one (in octaves; 0.06 is about 4%) is a different one
    private static final double SAME_TEMPO         = 0.06;
    // How long a different tempo has to keep being found before switching to it
    private static final double SWITCH_SECONDS     = 2;
    // How wide the preference for the preferred tempo is, in octaves
    private static final double PRIOR_WIDTH        = 1;
    // In the beat grid, every beat further back counts this much less
    private static final double BEAT_DECAY         = 0.8;
    private static final int    MAX_GRID_BEATS     = 16;
    private static final double CONFIDENCE_FOLLOW  = 0.25;
    private static final double LEVEL_FOLLOW       = 0.3;
    // The top of the bass band
    private static final double BASS_HZ            = 150;

    private final BeatSettings settings;
    private final double       sampleRate;
    private final double       hopSeconds;
    private final float[]      window   = new float[FFT_SIZE];
    // The last FFT_SIZE samples: the new hop is collected in the second half
    private final float[]      frame    = new float[FFT_SIZE];
    private final double[]     re       = new double[FFT_SIZE];
    private final double[]     im       = new double[FFT_SIZE];
    private final double[]     cosines  = new double[FFT_SIZE / 2];
    private final double[]     sines    = new double[FFT_SIZE / 2];
    private final float[]      previous = new float[FFT_SIZE / 2 + 1];
    // The onsets over the whole band and in the bass, rings of one value per hop
    private final float[]      fullOnsets;
    private final float[]      bassOnsets;
    private       int          hopFill;
    private       double       hopEnergy;
    private       long         hops;
    private       long         samples;
    private       double       level    = -120;

    // Smoothed results
    private double tempo;
    private double confidence;
    private double candidate;
    private int    candidateCount;
    private long   sequence;

    private volatile Result result = Result.NONE;

    public BeatDetector(double sampleRate, BeatSettings settings)
    {
        this.sampleRate = sampleRate;
        this.settings = settings;
        hopSeconds = HOP / sampleRate;
        fullOnsets = new float[(int) Math.ceil(MAX_WINDOW_SECONDS / hopSeconds)];
        bassOnsets = new float[fullOnsets.length];
        for (int i = 0; i < FFT_SIZE; i++)
        {
            window[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / FFT_SIZE));
        }
        for (int i = 0; i < FFT_SIZE / 2; i++)
        {
            cosines[i] = Math.cos(2 * Math.PI * i / FFT_SIZE);
            sines[i] = Math.sin(2 * Math.PI * i / FFT_SIZE);
        }
    }

    /**
     * What brings the values to an average of 1; 0 when there's nothing (silence, or no bass).
     */
    private static double scale(float[] values)
    {
        double sum = 0;
        for (float value : values)
        {
            sum += value;
        }
        return sum > 1e-6 * values.length ? values.length / sum : 0;
    }

    /**
     * How much each value of the envelope stands out above the ones around it: the onsets, without the slow changes.
     */
    private static double[] detrend(float[] values)
    {
        double[] result = new double[values.length];
        double   sum    = 0;
        int      from   = 0;
        int      to     = -1;
        for (int i = 0; i < values.length; i++)
        {
            while (to < Math.min(values.length - 1, i + DETREND_HOPS))
            {
                sum += values[++to];
            }
            while (from < i - DETREND_HOPS)
            {
                sum -= values[from++];
            }
            double average = sum / (to - from + 1);
            result[i] = Math.max(0, values[i] - average);
        }
        return result;
    }

    private static double[] centre(double[] values)
    {
        double mean = 0;
        for (double value : values)
        {
            mean += value;
        }
        mean /= values.length;
        double[] result = new double[values.length];
        for (int i = 0; i < values.length; i++)
        {
            result[i] = values[i] - mean;
        }
        return result;
    }

    /**
     * The correlation of the values with themselves, shifted by lag: 1 when they repeat exactly.
     */
    private static double correlate(double[] values, int lag)
    {
        double product = 0;
        double first   = 0;
        double second  = 0;
        for (int i = 0; i + lag < values.length; i++)
        {
            double a = values[i];
            double b = values[i + lag];
            product += a * b;
            first += a * a;
            second += b * b;
        }
        double norm = Math.sqrt(first * second);
        return norm > 0 ? product / norm : 0;
    }

    private static double interpolate(double[] values, double position)
    {
        int    index    = (int) Math.floor(position);
        double fraction = position - index;
        double next     = index + 1 < values.length ? values[index + 1] : values[index];
        return values[index] * (1 - fraction) + next * fraction;
    }

    /**
     * Where the top of a parabola through three equally spaced values lies, relative to the middle one: -0.5 to 0.5.
     */
    static double parabolicOffset(double before, double middle, double after)
    {
        double curvature = before - 2 * middle + after;
        if (curvature >= 0)
        {
            return 0;
        }
        return clamp(0.5 * (before - after) / curvature, -0.5, 0.5);
    }

    private static double log2(double value)
    {
        return Math.log(value) / Math.log(2);
    }

    private static double clamp(double value, double low, double high)
    {
        return Math.max(low, Math.min(high, value));
    }

    public double getSampleRate()
    {
        return sampleRate;
    }

    /**
     * The seconds one value of the onset envelope stands for.
     */
    public double getHopSeconds()
    {
        return hopSeconds;
    }

    /**
     * The number of samples fed so far.
     */
    public long getSampleCount()
    {
        return samples;
    }

    public Result getResult()
    {
        return result;
    }

    /**
     * Makes the detector take this tempo as the one it found, e.g. one that was tapped, so it doesn't have to find
     * it again before switching (it still has to hear it, or it moves away again).
     */
    public void hintTempo(double bpm)
    {
        if (bpm > 0)
        {
            tempo = bpm;
            candidate = 0;
            candidateCount = 0;
        }
    }

    /**
     * Forgets what was heard: for when the input changes.
     */
    public void reset()
    {
        java.util.Arrays.fill(fullOnsets, 0);
        java.util.Arrays.fill(bassOnsets, 0);
        java.util.Arrays.fill(frame, 0);
        java.util.Arrays.fill(previous, 0);
        hops = 0;
        hopFill = 0;
        hopEnergy = 0;
        tempo = 0;
        confidence = 0;
        candidate = 0;
        candidateCount = 0;
        result = new Result(++sequence, 0, 0, 0, 0, samples, -120, true);
    }

    /**
     * Feeds samples, mono, -1 to 1.
     */
    public void process(float[] input, int offset, int count)
    {
        for (int i = offset; i < offset + count; i++)
        {
            float sample = input[i];
            frame[HOP + hopFill] = sample;
            hopEnergy += sample * sample;
            hopFill++;
            samples++;
            if (hopFill == HOP)
            {
                hop();
                System.arraycopy(frame, HOP, frame, 0, FFT_SIZE - HOP);
                hopFill = 0;
                hopEnergy = 0;
            }
        }
    }

    /**
     * The onset envelope of the last seconds, oldest first, up to count values: the whole band and the bass, each
     * scaled to an average of 1, the bass weighted with the bass emphasis.
     */
    public float[] getEnvelope(int count)
    {
        float[] full      = last(fullOnsets, count);
        float[] bass      = last(bassOnsets, count);
        double  weight    = Math.max(0, settings.getBassEmphasis());
        double  fullScale = scale(full);
        double  bassScale = scale(bass) * weight;
        float[] values    = new float[full.length];
        for (int i = 0; i < values.length; i++)
        {
            values[i] = (float) (full[i] * fullScale + bass[i] * bassScale);
        }
        return values;
    }

    private float[] last(float[] ring, int count)
    {
        int     length = (int) Math.min(Math.min(count, hops), ring.length);
        float[] values = new float[length];
        for (int i = 0; i < length; i++)
        {
            values[i] = ring[(int) ((hops - length + i) % ring.length)];
        }
        return values;
    }

    private void hop()
    {
        double rms   = Math.sqrt(hopEnergy / HOP);
        double hopDb = 20 * Math.log10(rms + 1e-9);
        level += (hopDb - level) * LEVEL_FOLLOW;
        boolean gated = hopDb < settings.getGateDb();

        for (int i = 0; i < FFT_SIZE; i++)
        {
            re[i] = frame[i] * window[i];
            im[i] = 0;
        }
        fft(re, im);
        int   low      = Math.max(1, bin(settings.getLowHz()));
        int   high     = Math.min(FFT_SIZE / 2, Math.max(low, bin(settings.getHighHz())));
        int   bassHigh = Math.min(high, Math.max(low, bin(BASS_HZ)));
        float flux     = 0;
        float bassFlux = 0;
        for (int k = low; k <= high; k++)
        {
            float magnitude = (float) Math.log1p(LOG_GAIN * Math.hypot(re[k], im[k]));
            float rise      = magnitude - previous[k];
            if (rise > 0)
            {
                flux += rise;
                if (k <= bassHigh)
                {
                    bassFlux += rise;
                }
            }
            previous[k] = magnitude;
        }
        int index = (int) (hops % fullOnsets.length);
        fullOnsets[index] = gated ? 0 : flux / (high - low + 1);
        bassOnsets[index] = gated ? 0 : bassFlux / (bassHigh - low + 1);
        hops++;
        if (hops % ANALYSIS_HOPS == 0)
        {
            analyse(gated);
        }
    }

    private int bin(double hertz)
    {
        return (int) Math.round(hertz * FFT_SIZE / sampleRate);
    }

    private void analyse(boolean gated)
    {
        double minBpm = clamp(Math.min(settings.getMinBpm(), settings.getMaxBpm()), 30, 300);
        double maxBpm = clamp(Math.max(settings.getMinBpm(), settings.getMaxBpm()), minBpm + 1, 400);
        int    lagMin = Math.max(2, (int) Math.floor(60 / (maxBpm * hopSeconds)));
        int    lagMax = (int) Math.ceil(60 / (minBpm * hopSeconds));
        int    wanted = (int) Math.round(clamp(settings.getWindowSeconds(), 2, MAX_WINDOW_SECONDS) / hopSeconds);
        int    count  = (int) Math.min(Math.min(hops, fullOnsets.length), wanted);
        // Two beats of the slowest tempo at least, to compare a beat with the next one and the one after
        if (count < 2 * lagMax + 2)
        {
            publish(gated, 0, 0);
            return;
        }

        float[]  raw     = getEnvelope(count);
        double[] onsets  = detrend(raw);
        double[] centred = centre(onsets);

        // Autocorrelation, also at twice the longest lag for the harmonic below
        int      maxLag      = Math.min(2 * lagMax + 1, count - 1);
        double[] correlation = new double[maxLag + 2];
        for (int lag = 1; lag <= maxLag; lag++)
        {
            correlation[lag] = correlate(centred, lag);
        }

        // A beat that's right also lines up two beats later: count that half as much. Then prefer tempos near the
        // preferred one.
        double[] score     = new double[lagMax + 2];
        int      best      = -1;
        double   preferred = clamp(settings.getPreferredBpm(), minBpm, maxBpm);
        for (int lag = lagMin - 1; lag <= lagMax + 1; lag++)
        {
            if (lag < 1 || lag > maxLag)
            {
                continue;
            }
            double value   = correlation[lag] + (2 * lag <= maxLag ? 0.5 * correlation[2 * lag] : 0);
            double octaves = log2(60 / (lag * hopSeconds) / preferred) / PRIOR_WIDTH;
            score[lag] = Math.max(0, value) * Math.exp(-0.5 * octaves * octaves);
            if (lag >= lagMin && lag <= lagMax && (best < 0 || score[lag] > score[best]))
            {
                best = lag;
            }
        }
        if (best < 0 || score[best] <= 0)
        {
            publish(gated, 0, 0);
            return;
        }
        double lag      = best + parabolicOffset(score[best - 1], score[best], score[best + 1]);
        double rawBpm   = clamp(60 / (lag * hopSeconds), minBpm, maxBpm);
        double strength = gated ? 0 : clamp(correlation[best], 0, 1);
        follow(rawBpm, strength);
        publish(gated, rawBpm, strength);
    }

    /**
     * Moves the smoothed tempo towards the one found; a quite different one has to keep being found first.
     */
    private void follow(double bpm, double strength)
    {
        if (strength <= 0)
        {
            return;
        }
        if (tempo <= 0)
        {
            tempo = bpm;
            return;
        }
        double difference = log2(bpm / tempo);
        if (Math.abs(difference) < SAME_TEMPO)
        {
            double keep = clamp(settings.getTempoSmoothing(), 0, 0.99);
            tempo *= Math.pow(2, difference * (1 - keep));
            candidateCount = 0;
            return;
        }
        if (candidate > 0 && Math.abs(log2(bpm / candidate)) < SAME_TEMPO)
        {
            candidateCount++;
            candidate = bpm;
        }
        else
        {
            candidate = bpm;
            candidateCount = 1;
        }
        if (candidateCount * ANALYSIS_HOPS * hopSeconds >= SWITCH_SECONDS)
        {
            tempo = candidate;
            candidateCount = 0;
        }
    }

    private void publish(boolean gated, double rawBpm, double strength)
    {
        confidence += (strength - confidence) * CONFIDENCE_FOLLOW;
        double phase = tempo > 0 ? phase(tempo) : 0;
        result = new Result(++sequence, tempo, rawBpm, confidence, phase, samples, level, gated);
    }

    /**
     * Where the beats are: the offset of a grid of beats, one beat long, that lines up best with the onsets, the
     * recent ones counting most. Returns how far into a beat the audio is at its end, 0 to 1.
     */
    private double phase(double bpm)
    {
        double period = 60 / (bpm * hopSeconds);
        int count = (int) Math.min(Math.min(hops, fullOnsets.length),
            Math.round(clamp(settings.getWindowSeconds(), 2, MAX_WINDOW_SECONDS) / hopSeconds));
        if (count < period + 2)
        {
            return 0;
        }
        double[] onsets = detrend(getEnvelope(count));
        int      steps  = (int) Math.ceil(period);
        double[] fit    = new double[steps];
        int      best   = 0;
        for (int back = 0; back < steps; back++)
        {
            double sum    = 0;
            double weight = 1;
            for (int beat = 0; beat < MAX_GRID_BEATS; beat++)
            {
                double position = count - 1 - back - beat * period;
                if (position < 0)
                {
                    break;
                }
                sum += weight * interpolate(onsets, position);
                weight *= BEAT_DECAY;
            }
            fit[back] = sum;
            if (sum > fit[best])
            {
                best = back;
            }
        }
        double back = best + parabolicOffset(fit[(best - 1 + steps) % steps], fit[best], fit[(best + 1) % steps]);
        // An onset shows up in the hop whose window has it in the middle: half a window, one hop, before its end
        double sinceBeat = back + (FFT_SIZE / 2.0) / HOP;
        double phase     = sinceBeat / period;
        return phase - Math.floor(phase);
    }

    /**
     * In-place radix-2 FFT of FFT_SIZE values.
     */
    private void fft(double[] real, double[] imaginary)
    {
        int n = real.length;
        for (int i = 1, j = 0; i < n; i++)
        {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1)
            {
                j ^= bit;
            }
            j ^= bit;
            if (i < j)
            {
                double t = real[i];
                real[i] = real[j];
                real[j] = t;
                t = imaginary[i];
                imaginary[i] = imaginary[j];
                imaginary[j] = t;
            }
        }
        for (int length = 2; length <= n; length <<= 1)
        {
            int half = length >> 1;
            int step = n / length;
            for (int start = 0; start < n; start += length)
            {
                for (int k = 0; k < half; k++)
                {
                    double cos = cosines[k * step];
                    double sin = -sines[k * step];
                    int    a   = start + k;
                    int    b   = a + half;
                    double tr  = real[b] * cos - imaginary[b] * sin;
                    double ti  = real[b] * sin + imaginary[b] * cos;
                    real[b] = real[a] - tr;
                    imaginary[b] = imaginary[a] - ti;
                    real[a] += tr;
                    imaginary[a] += ti;
                }
            }
        }
    }

    /**
     * What the detector found at the end of an analysis.
     *
     * @param sequence   counts the analyses, 0 before the first
     * @param bpm        the tempo found, smoothed; 0 when none was found yet
     * @param rawBpm     the tempo found in this analysis alone
     * @param confidence how sure it is of the beat, 0 to 1: how much the onsets look like themselves a beat later
     * @param phase      how far into a beat the audio was at endSample, 0 to 1
     * @param endSample  the number of samples fed before this analysis
     * @param levelDb    the level of the input, in dB below full scale
     * @param gated      whether the input is below the gate, so it counts as silence
     */
    public record Result(long sequence, double bpm, double rawBpm, double confidence, double phase, long endSample,
                         double levelDb, boolean gated)
    {
        public static final Result NONE = new Result(0, 0, 0, 0, 0, 0, -120, true);

        public boolean hasBeat()
        {
            return bpm > 0;
        }

    }

}
