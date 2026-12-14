package be.cmbsoft.livecontrol.settings;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * The tempo clock and beat detection, see {@link be.cmbsoft.livecontrol.beat.BeatClock} and
 * {@link be.cmbsoft.livecontrol.beat.BeatDetector}. Settings files from before these existed get the defaults.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class BeatSettings
{
    public static final double DEFAULT_BPM              = 120;
    public static final String DEFAULT_TAP_KEY          = "T";
    public static final double DEFAULT_MIN_BPM          = 70;
    public static final double DEFAULT_MAX_BPM          = 180;
    public static final double DEFAULT_PREFERRED_BPM    = 120;
    public static final double DEFAULT_LOW_HZ           = 30;
    public static final double DEFAULT_HIGH_HZ          = 8000;
    public static final double DEFAULT_WINDOW_SECONDS   = 6;
    public static final double DEFAULT_GATE_DB          = -55;
    public static final double DEFAULT_TEMPO_SMOOTHING  = 0.8;
    public static final double DEFAULT_PHASE_CORRECTION = 0.3;
    public static final double DEFAULT_MIN_CONFIDENCE   = 0.15;
    public static final double DEFAULT_OFFSET_MS        = 0;
    public static final double DEFAULT_BASS_EMPHASIS    = 1.5;

    private double  bpm         = DEFAULT_BPM;
    private int     beatsPerBar = 4;
    private int     beatUnit    = 4;
    private boolean auto;
    // The key that taps the tempo, as the character it types
    private String  tapKey      = DEFAULT_TAP_KEY;

    // Beat detection
    private double minBpm          = DEFAULT_MIN_BPM;
    private double maxBpm          = DEFAULT_MAX_BPM;
    private double preferredBpm    = DEFAULT_PREFERRED_BPM;
    private double lowHz           = DEFAULT_LOW_HZ;
    private double highHz          = DEFAULT_HIGH_HZ;
    private double windowSeconds   = DEFAULT_WINDOW_SECONDS;
    private double gateDb          = DEFAULT_GATE_DB;
    private double tempoSmoothing  = DEFAULT_TEMPO_SMOOTHING;
    private double phaseCorrection = DEFAULT_PHASE_CORRECTION;
    private double minConfidence   = DEFAULT_MIN_CONFIDENCE;
    private double offsetMs        = DEFAULT_OFFSET_MS;
    private double bassEmphasis    = DEFAULT_BASS_EMPHASIS;

    /**
     * Puts the beat detection settings back to their defaults; the tempo, time signature, mode and tap key stay.
     */
    public void resetDetection()
    {
        minBpm = DEFAULT_MIN_BPM;
        maxBpm = DEFAULT_MAX_BPM;
        preferredBpm = DEFAULT_PREFERRED_BPM;
        lowHz = DEFAULT_LOW_HZ;
        highHz = DEFAULT_HIGH_HZ;
        windowSeconds = DEFAULT_WINDOW_SECONDS;
        gateDb = DEFAULT_GATE_DB;
        tempoSmoothing = DEFAULT_TEMPO_SMOOTHING;
        phaseCorrection = DEFAULT_PHASE_CORRECTION;
        minConfidence = DEFAULT_MIN_CONFIDENCE;
        offsetMs = DEFAULT_OFFSET_MS;
        bassEmphasis = DEFAULT_BASS_EMPHASIS;
    }

    public double getBpm()
    {
        return bpm;
    }

    public void setBpm(double bpm)
    {
        this.bpm = bpm;
    }

    public int getBeatsPerBar()
    {
        return beatsPerBar;
    }

    public void setBeatsPerBar(int beatsPerBar)
    {
        this.beatsPerBar = beatsPerBar;
    }

    public int getBeatUnit()
    {
        return beatUnit;
    }

    public void setBeatUnit(int beatUnit)
    {
        this.beatUnit = beatUnit;
    }

    public boolean isAuto()
    {
        return auto;
    }

    public void setAuto(boolean auto)
    {
        this.auto = auto;
    }

    public String getTapKey()
    {
        return tapKey;
    }

    public void setTapKey(String tapKey)
    {
        this.tapKey = tapKey;
    }

    public double getMinBpm()
    {
        return minBpm;
    }

    public void setMinBpm(double minBpm)
    {
        this.minBpm = minBpm;
    }

    public double getMaxBpm()
    {
        return maxBpm;
    }

    public void setMaxBpm(double maxBpm)
    {
        this.maxBpm = maxBpm;
    }

    public double getPreferredBpm()
    {
        return preferredBpm;
    }

    public void setPreferredBpm(double preferredBpm)
    {
        this.preferredBpm = preferredBpm;
    }

    public double getLowHz()
    {
        return lowHz;
    }

    public void setLowHz(double lowHz)
    {
        this.lowHz = lowHz;
    }

    public double getHighHz()
    {
        return highHz;
    }

    public void setHighHz(double highHz)
    {
        this.highHz = highHz;
    }

    public double getWindowSeconds()
    {
        return windowSeconds;
    }

    public void setWindowSeconds(double windowSeconds)
    {
        this.windowSeconds = windowSeconds;
    }

    public double getGateDb()
    {
        return gateDb;
    }

    public void setGateDb(double gateDb)
    {
        this.gateDb = gateDb;
    }

    public double getTempoSmoothing()
    {
        return tempoSmoothing;
    }

    public void setTempoSmoothing(double tempoSmoothing)
    {
        this.tempoSmoothing = tempoSmoothing;
    }

    public double getPhaseCorrection()
    {
        return phaseCorrection;
    }

    public void setPhaseCorrection(double phaseCorrection)
    {
        this.phaseCorrection = phaseCorrection;
    }

    public double getMinConfidence()
    {
        return minConfidence;
    }

    public void setMinConfidence(double minConfidence)
    {
        this.minConfidence = minConfidence;
    }

    public double getOffsetMs()
    {
        return offsetMs;
    }

    public void setOffsetMs(double offsetMs)
    {
        this.offsetMs = offsetMs;
    }

    public double getBassEmphasis()
    {
        return bassEmphasis;
    }

    public void setBassEmphasis(double bassEmphasis)
    {
        this.bassEmphasis = bassEmphasis;
    }

}
