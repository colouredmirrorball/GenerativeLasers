package be.cmbsoft.livecontrol.midi;

import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.ShortMessage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiEvent;
import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiHost;
import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiType;

import static be.cmbsoft.livecontrol.LiveControl.error;

/**
 * Gives Oscillabstract (its External signal elements and scripts) the MIDI devices of LiveControl, see
 * {@link MidiHost}: it keeps
 * the last value of every note and controller of every input and the most recent messages, and sends what they send
 * to the open outputs.
 * <p>
 * Devices go by their display name ({@link MidiDevices#displayName}), so "Launchpad Pro" stands for both its input
 * "MIDIIN2 (Launchpad Pro)" and its output "MIDIOUT2 (Launchpad Pro)". Oscillabstract gets everything that comes in,
 * also from controls that are mapped in the MIDI tab. When it lights up a control that a mapping lights up too, the
 * mapping's light wins: the mapper is told to send it again.
 */
public class LiveMidiHost implements MidiHost, MidiReceiver.Listener
{
    private static final int HISTORY  = 512;
    private static final int CHANNELS = 16;
    private static final int NUMBERS  = 128;

    private final MidiDeviceContainer   midi;
    private final MidiMapper            mapper;
    private final Deque<MidiEvent>      history = new ArrayDeque<>();
    // By display name
    private final Map<String, Controls> devices = new HashMap<>();
    private       long                  sequence;

    public LiveMidiHost(MidiDeviceContainer midi, MidiMapper mapper)
    {
        this.midi = midi;
        this.mapper = mapper;
    }

    @Override
    public synchronized void onMidi(String device, MidiInput input)
    {
        sequence++;
        String name = MidiDevices.displayName(device);
        history.addLast(new MidiEvent(sequence, name, input.type(), input.channel(), input.number(), input.value()));
        while (history.size() > HISTORY)
        {
            history.removeFirst();
        }
        Controls controls = devices.computeIfAbsent(name, key -> new Controls());
        int      type     = input.type().ordinal();
        controls.values[type][input.channel()][input.number()] = input.value();
        controls.sequences[type][input.channel()][input.number()] = sequence;
    }

    @Override
    public synchronized int getValue(MidiType type, int number, int channel, @Nullable String device)
    {
        long latest = 0;
        // The middle for pitch bend
        int value = type.restValue();
        for (Map.Entry<String, Controls> entry : devices.entrySet())
        {
            if (!MidiHost.matches(entry.getKey(), device))
            {
                continue;
            }
            Controls controls = entry.getValue();
            int      first    = channel == ANY_CHANNEL ? 0 : channel;
            int      last     = channel == ANY_CHANNEL ? CHANNELS - 1 : channel;
            for (int ch = first; ch <= last; ch++)
            {
                if (controls.sequences[type.ordinal()][ch][number] > latest)
                {
                    latest = controls.sequences[type.ordinal()][ch][number];
                    value = controls.values[type.ordinal()][ch][number];
                }
            }
        }
        return value;
    }

    @Override
    public synchronized long getLatestSequence()
    {
        return sequence;
    }

    @Override
    public synchronized List<MidiEvent> getEventsAfter(long after)
    {
        List<MidiEvent>     result   = new ArrayList<>();
        Iterator<MidiEvent> newFirst = history.descendingIterator();
        while (newFirst.hasNext())
        {
            MidiEvent event = newFirst.next();
            if (event.sequence() <= after)
            {
                break;
            }
            result.add(event);
        }
        return result.reversed();
    }

    @Override
    public List<String> getInputNames()
    {
        return displayNames(midi.getOpenInputNames());
    }

    @Override
    public List<String> getOutputNames()
    {
        return displayNames(midi.getOpenOutputNames());
    }

    /**
     * Called from Oscillabstract, on the draw thread (like the mapper's feedback).
     */
    @Override
    public void send(MidiType type, int number, int value, int channel, @Nullable String device)
    {
        ShortMessage message;
        try
        {
            message = new ShortMessage(type == MidiType.NOTE ? ShortMessage.NOTE_ON : ShortMessage.CONTROL_CHANGE,
                channel, number, value);
        }
        catch (InvalidMidiDataException exception)
        {
            error("Oscillabstract sent an invalid MIDI message", exception);
            return;
        }
        for (String output : midi.getOpenOutputNames())
        {
            if (MidiHost.matches(MidiDevices.displayName(output), device))
            {
                midi.send(output, message);
                mapper.forgetFeedback(output, type, number);
            }
        }
    }

    private static List<String> displayNames(Iterable<String> names)
    {
        Set<String> result = new LinkedHashSet<>();
        names.forEach(name -> result.add(MidiDevices.displayName(name)));
        return new ArrayList<>(result);
    }

    /**
     * The last value and sequence number of every note and controller on every channel of one device.
     */
    private static final class Controls
    {
        final int[][][]  values    = new int[MidiType.values().length][CHANNELS][NUMBERS];
        final long[][][] sequences = new long[MidiType.values().length][CHANNELS][NUMBERS];

    }

}
