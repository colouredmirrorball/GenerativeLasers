package be.cmbsoft.livecontrol.midi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonIgnore;

import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * A set of mappings for one kind of controller, applied to a device with {@link MidiMapper#applyPreset}. The built-in
 * ones are in {@link MidiPresets}; the user's own are JSON files in the presets folder, see
 * {@link MidiPresets#getPresetFolder()}.
 * <p>
 * Besides the mappings, a preset says how to talk to the device: messages to send when its output is opened (e.g. to
 * put a Launchpad in programmer mode) and the feedback values for mappings that are learned on it later.
 */
public class MidiPreset
{
    private String            name;
    // Lower case parts of device names that this preset is for, see matchLength()
    private List<String>      devicePatterns  = new ArrayList<>();
    // System exclusive messages to send when the device's output is opened, as hexadecimal bytes ("F0 00 ... F7")
    private List<String>      initMessages    = new ArrayList<>();
    // Feedback for mappings learned on a device with this preset; feedbackOn NO_FEEDBACK for none
    private int               feedbackOn      = 127;
    private int               feedbackOff     = 0;
    private int               feedbackChannel = MidiMapping.SAME_CHANNEL;
    // Device-independent: the device is filled in when the preset is applied
    private List<MidiMapping> mappings        = new ArrayList<>();
    private boolean           builtIn;

    public MidiPreset()
    {
    }

    public MidiPreset(String name, String... devicePatterns)
    {
        this.name = name;
        this.devicePatterns = new ArrayList<>(List.of(devicePatterns));
    }

    /**
     * How well this preset fits a device: the length of the longest pattern its name contains, 0 if none. Longer is a
     * better fit, so "APC mini mk2" picks the mk2 preset over the "APC mini" one.
     */
    public int matchLength(String deviceName)
    {
        String key = MidiDevices.deviceKey(deviceName);
        if (key == null)
        {
            return 0;
        }
        int best = 0;
        for (String pattern : devicePatterns)
        {
            String lower = pattern.toLowerCase(Locale.ROOT);
            if (key.contains(lower))
            {
                best = Math.max(best, lower.length());
            }
        }
        return best;
    }

    public MidiPreset add(MidiMapping mapping)
    {
        mappings.add(mapping);
        return this;
    }

    public MidiPreset withFeedback(int on, int off, int channel)
    {
        feedbackOn = on;
        feedbackOff = off;
        feedbackChannel = channel;
        return this;
    }

    public MidiPreset withInitMessage(String hexBytes)
    {
        initMessages.add(hexBytes);
        return this;
    }

    /**
     * The init messages as bytes. Malformed ones are skipped.
     */
    @JsonIgnore
    public List<byte[]> getInitBytes()
    {
        List<byte[]> result = new ArrayList<>();
        for (String message : initMessages)
        {
            try
            {
                String[] parts = message.trim().split("[\\s,]+");
                byte[]   bytes = new byte[parts.length];
                for (int i = 0; i < parts.length; i++)
                {
                    bytes[i] = (byte) Integer.parseInt(parts[i], 16);
                }
                result.add(bytes);
            }
            catch (NumberFormatException exception)
            {
                log("Skipping malformed init message of preset " + name + ": "
                    + message);
            }
        }
        return result;
    }

    public String getName()
    {
        return name;
    }

    public void setName(String name)
    {
        this.name = name;
    }

    public List<String> getDevicePatterns()
    {
        return devicePatterns;
    }

    public void setDevicePatterns(List<String> devicePatterns)
    {
        this.devicePatterns = devicePatterns == null ? new ArrayList<>() : new ArrayList<>(devicePatterns);
    }

    public List<String> getInitMessages()
    {
        return initMessages;
    }

    public void setInitMessages(List<String> initMessages)
    {
        this.initMessages = initMessages == null ? new ArrayList<>() : new ArrayList<>(initMessages);
    }

    public int getFeedbackOn()
    {
        return feedbackOn;
    }

    public void setFeedbackOn(int feedbackOn)
    {
        this.feedbackOn = feedbackOn;
    }

    public int getFeedbackOff()
    {
        return feedbackOff;
    }

    public void setFeedbackOff(int feedbackOff)
    {
        this.feedbackOff = feedbackOff;
    }

    public int getFeedbackChannel()
    {
        return feedbackChannel;
    }

    public void setFeedbackChannel(int feedbackChannel)
    {
        this.feedbackChannel = feedbackChannel;
    }

    public List<MidiMapping> getMappings()
    {
        return mappings;
    }

    public void setMappings(List<MidiMapping> mappings)
    {
        this.mappings = mappings == null ? new ArrayList<>() : new ArrayList<>(mappings);
    }

    @JsonIgnore
    public boolean isBuiltIn()
    {
        return builtIn;
    }

    MidiPreset markBuiltIn()
    {
        builtIn = true;
        return this;
    }

}
