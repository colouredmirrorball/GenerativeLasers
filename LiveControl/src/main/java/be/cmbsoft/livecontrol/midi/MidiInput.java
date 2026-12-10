package be.cmbsoft.livecontrol.midi;

import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiType;

/**
 * One incoming note or control change. A note off (or a note on with velocity 0) has value 0.
 *
 * @param channel 0 to 15
 * @param number  the note or controller number, 0 to 127
 * @param value   the velocity or controller value, 0 to 127
 */
public record MidiInput(MidiType type, int channel, int number, int value)
{
    /**
     * Whether this counts as a button being down: any note on, or a control change in the upper half.
     */
    public boolean isPressed()
    {
        return type == MidiType.NOTE ? value > 0 : value >= 64;
    }

    @Override
    public String toString()
    {
        return describeControl() + (type == MidiType.NOTE ? ", velocity " : ", value ") + value;
    }

    /**
     * E.g. "Note 81, ch 1": channels are shown counting from 1, like on most devices.
     */
    public String describeControl()
    {
        return describeControl(type, channel, number);
    }

    public static String describeControl(MidiType type, int channel, int number)
    {
        return type.getLabel() + " " + number + ", ch " + (channel + 1);
    }

}
