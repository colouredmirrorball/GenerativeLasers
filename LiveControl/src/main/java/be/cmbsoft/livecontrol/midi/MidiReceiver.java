package be.cmbsoft.livecontrol.midi;

import javax.sound.midi.MidiMessage;
import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;

import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiType;

import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * Receives the messages of one MIDI input and passes its notes, control changes, pitch bend and aftertouch on, with
 * the name of the device.
 * Runs on the MIDI thread of the device.
 */
public class MidiReceiver implements Receiver
{
    private final String   device;
    private final Listener listener;

    public MidiReceiver(String device, Listener listener)
    {
        this.device = device;
        this.listener = listener;
    }

    @Override
    public void send(MidiMessage message, long timeStamp)
    {
        if (!(message instanceof ShortMessage shortMessage))
        {
            return;
        }
        int command = shortMessage.getCommand();
        int channel = shortMessage.getChannel();
        int data1   = shortMessage.getData1();
        int data2   = shortMessage.getData2();
        MidiInput input = switch (command)
        {
            case ShortMessage.NOTE_ON -> new MidiInput(MidiType.NOTE, channel, data1, data2);
            // The release velocity doesn't matter: a note off is a value of 0
            case ShortMessage.NOTE_OFF -> new MidiInput(MidiType.NOTE, channel, data1, 0);
            case ShortMessage.CONTROL_CHANGE -> new MidiInput(MidiType.CC, channel, data1, data2);
            // 14 bits: the least significant 7 first
            case ShortMessage.PITCH_BEND -> new MidiInput(MidiType.PITCH_BEND, channel, 0, data1 | data2 << 7);
            case ShortMessage.CHANNEL_PRESSURE -> new MidiInput(MidiType.CHANNEL_PRESSURE, channel, 0, data1);
            case ShortMessage.POLY_PRESSURE -> new MidiInput(MidiType.POLY_PRESSURE, channel, data1, data2);
            default -> null;
        };
        if (input != null)
        {
            // Pitch bend and aftertouch come in floods: not in the log
            if (input.type() == MidiType.NOTE || input.type() == MidiType.CC)
            {
                log("[" + device + "] " + input);
            }
            listener.onMidi(device, input);
        }
    }

    @Override
    public void close()
    {
    }

    public interface Listener
    {
        /**
         * Called on the MIDI thread of the device.
         */
        void onMidi(String device, MidiInput input);
    }

}
