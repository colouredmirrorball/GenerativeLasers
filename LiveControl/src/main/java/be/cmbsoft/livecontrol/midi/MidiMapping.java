package be.cmbsoft.livecontrol.midi;

import java.util.Objects;

import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Binds one control on a MIDI device (a note or a control change on a channel) to a target in LiveControl, see
 * {@link MidiTarget} for the targets. Saved in the settings and in presets.
 * <p>
 * A mapping can light the control up again ("feedback"): while its target is on (a matrix cell that's enabled, a
 * recording that plays, ...) the same note or control change is sent back to the device's output with value
 * {@link #getFeedbackOn()}, otherwise with {@link #getFeedbackOff()}. What those values do is up to the device, e.g. a
 * colour from the palette of a Launchpad.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MidiMapping
{
    public static final int NO_FEEDBACK  = -1;
    public static final int SAME_CHANNEL = -1;

    // The input device by name, null for any device. Compared with MidiDevices.deviceKey(), so the different ports of
    // one device ("MIDIIN2 (Launchpad Pro)", "MIDIOUT2 (Launchpad Pro)") count as the same device.
    private String   device;
    private MidiType type            = MidiType.NOTE;
    private int      channel;
    private int      number;
    private String   target;
    private int      feedbackOn      = NO_FEEDBACK;
    private int      feedbackOff     = 0;
    private int      feedbackChannel = SAME_CHANNEL;

    public MidiMapping()
    {
    }

    public MidiMapping(String device, MidiType type, int channel, int number, String target)
    {
        this.device = device;
        this.type = type;
        this.channel = channel;
        this.number = number;
        this.target = target;
    }

    public MidiMapping copyForDevice(String device)
    {
        MidiMapping copy = new MidiMapping(device, type, channel, number, target);
        return copy.withFeedback(feedbackOn, feedbackOff, feedbackChannel);
    }

    public MidiMapping withFeedback(int on, int off, int channel)
    {
        feedbackOn = on;
        feedbackOff = off;
        feedbackChannel = channel;
        return this;
    }

    /**
     * Whether a message from a device is for this mapping.
     */
    public boolean matches(String deviceKey, MidiInput input)
    {
        return input.type() == type && input.channel() == channel && input.number() == number
            && (device == null || MidiDevices.deviceKey(device).equals(deviceKey));
    }

    /**
     * Whether both are about the same control: the same message from the same device (or both from any device).
     */
    public boolean sameControl(MidiMapping other)
    {
        return other.type == type && other.channel == channel && other.number == number && sameDevice(other.device);
    }

    public boolean sameDevice(String otherDevice)
    {
        return Objects.equals(MidiDevices.deviceKey(device), MidiDevices.deviceKey(otherDevice));
    }

    @JsonIgnore
    public boolean hasFeedback()
    {
        return feedbackOn != NO_FEEDBACK;
    }

    @JsonIgnore
    public int getEffectiveFeedbackChannel()
    {
        return feedbackChannel == SAME_CHANNEL ? channel : feedbackChannel;
    }

    public String getDevice()
    {
        return device;
    }

    public void setDevice(String device)
    {
        this.device = device;
    }

    public MidiType getType()
    {
        return type;
    }

    public void setType(MidiType type)
    {
        this.type = type == null ? MidiType.NOTE : type;
    }

    public int getChannel()
    {
        return channel;
    }

    public void setChannel(int channel)
    {
        this.channel = channel;
    }

    public int getNumber()
    {
        return number;
    }

    public void setNumber(int number)
    {
        this.number = number;
    }

    public String getTarget()
    {
        return target;
    }

    public void setTarget(String target)
    {
        this.target = target;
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

    @Override
    public String toString()
    {
        return describeControl() + " -> " + target;
    }

    /**
     * E.g. "Launchpad Pro: Note 81, ch 1".
     */
    public String describeControl()
    {
        return (device == null ? "Any device" : MidiDevices.displayName(device)) + ": "
            + MidiInput.describeControl(type, channel, number);
    }

}
