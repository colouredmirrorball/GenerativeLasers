package be.cmbsoft.livecontrol.midi;

import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.MidiUnavailableException;
import javax.sound.midi.Receiver;
import javax.sound.midi.Sequencer;
import javax.sound.midi.Synthesizer;
import javax.sound.midi.SysexMessage;
import javax.sound.midi.Transmitter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import be.cmbsoft.livecontrol.settings.Settings;

import static be.cmbsoft.livecontrol.LiveControl.error;
import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * The MIDI devices LiveControl talks to, any number of inputs and outputs, chosen by name in the settings (see
 * {@link Settings#getMidiInputDevices()} and {@link Settings#getMidiOutputDevices()}).
 * <p>
 * Every input drives both the matrix (notes) and the controllers (control changes); every output gets the matrix
 * state (the Launchpad lights). The devices on the system are looked up by {@link #refresh()}, so devices plugged in
 * later show up and selected devices that were missing get opened.
 */
public class MidiDeviceContainer
{
    // Found by the last refresh(), by name, in the order the system lists them
    private final Map<String, MidiDevice.Info> availableInputs  = new LinkedHashMap<>();
    private final Map<String, MidiDevice.Info> availableOutputs = new LinkedHashMap<>();
    // Opened devices, by name. Outputs are used from the MIDI thread too (a pad press lights up the pad).
    private final Map<String, OpenInput>       openInputs       = new ConcurrentHashMap<>();
    private final Map<String, OpenOutput>      openOutputs      = new ConcurrentHashMap<>();

    private Settings                            settings;
    private Supplier<MidiReceiver.NoteListener> controlListenerProvider;
    private Supplier<MidiReceiver.NoteListener> matrixListenerProvider;

    private static byte getLed(int x, int y)
    {
        return (byte) (x + 10 * y);
    }

    public void setupMidi(Settings settings, Supplier<MidiReceiver.NoteListener> controlListenerProvider,
        Supplier<MidiReceiver.NoteListener> matrixListenerProvider)
    {
        this.settings = settings;
        this.controlListenerProvider = controlListenerProvider;
        this.matrixListenerProvider = matrixListenerProvider;
        refresh();
    }

    private static byte[] transform(int x, int y, boolean on)
    {
//        return new byte[]{(byte) (240 & 0xff), 0, 32 & 0xff, 41 & 0xff, 2 & 0xff, 16 & 0xff, 11 & 0xff,
//            (byte) (getLed(x, y) & 0xff),
//            127 & 0xff, 60 & 0xff, 0,
//            (byte) (247 & 0xff)};
        return new byte[]{(byte) (0xf0 & 0xff), 0, 0x20 & 0xff, 0x29 & 0xff, 0x02 & 0xff, 0x10 & 0xff, 0x8 & 0xff,
            (byte) (getLed(x, y) & 0xff),
            127 & 0xff, 60 & 0xff, 0,
            (byte) (247 & 0xff)};
    }

    /**
     * Looks up the MIDI devices on the system again. Opened devices that are gone are closed; selected devices that
     * are there but not open yet (plugged in since, or busy before) are opened.
     */
    public synchronized void refresh()
    {
        availableInputs.clear();
        availableOutputs.clear();
        log("Looking for MIDI devices...");
        for (MidiDevice.Info info : MidiSystem.getMidiDeviceInfo())
        {
            try
            {
                MidiDevice device = MidiSystem.getMidiDevice(info);
                // Java's own software synthesizer and sequencer aren't devices anyone would pick here
                if (device instanceof Sequencer || device instanceof Synthesizer)
                {
                    continue;
                }
                log("[" + info.getName() + "] " + info.getDescription() + " (" + info.getVendor() + " "
                    + info.getVersion() + ")");
                // Inputs send us messages through transmitters, outputs take them through receivers
                if (device.getMaxTransmitters() != 0)
                {
                    availableInputs.putIfAbsent(info.getName(), info);
                }
                if (device.getMaxReceivers() != 0)
                {
                    availableOutputs.putIfAbsent(info.getName(), info);
                }
            }
            catch (MidiUnavailableException | RuntimeException exception)
            {
                error("Could not look at MIDI device " + info.getName(), exception);
            }
        }

        new ArrayList<>(openInputs.keySet()).stream().filter(name -> !availableInputs.containsKey(name))
                                            .forEach(this::closeInput);
        new ArrayList<>(openOutputs.keySet()).stream().filter(name -> !availableOutputs.containsKey(name))
                                             .forEach(this::closeOutput);
        settings.getMidiInputDevices().forEach(this::openInput);
        settings.getMidiOutputDevices().forEach(this::openOutput);
    }

    private void closeInput(String name)
    {
        OpenInput input = openInputs.remove(name);
        if (input != null)
        {
            try
            {
                input.transmitter().close();
            }
            catch (RuntimeException exception)
            {
                error("Could not close MIDI input " + name, exception);
            }
            closeQuietly(input.device());
            log("Closed MIDI input " + name);
        }
    }

    private void closeOutput(String name)
    {
        OpenOutput output = openOutputs.remove(name);
        if (output != null)
        {
            try
            {
                output.receiver().close();
            }
            catch (RuntimeException exception)
            {
                error("Could not close MIDI output " + name, exception);
            }
            closeQuietly(output.device());
            log("Closed MIDI output " + name);
        }
    }

    private void openInput(String name)
    {
        MidiDevice.Info info = availableInputs.get(name);
        if (info == null)
        {
            log("MIDI input " + name + " is not available...");
            return;
        }
        if (openInputs.containsKey(name))
        {
            return;
        }
        MidiDevice device = null;
        try
        {
            device = MidiSystem.getMidiDevice(info);
            device.open();
            Transmitter transmitter = device.getTransmitter();
            transmitter.setReceiver(new MidiReceiver().addNoteListener(matrixListenerProvider.get())
                                                      .addNoteListener(controlListenerProvider.get()));
            openInputs.put(name, new OpenInput(device, transmitter));
            log("Opened MIDI input " + name);
        }
        catch (Exception exception)
        {
            // Continue without this device
            error("Could not open MIDI input " + name, exception);
            closeQuietly(device);
        }
    }

    private void openOutput(String name)
    {
        MidiDevice.Info info = availableOutputs.get(name);
        if (info == null)
        {
            log("MIDI output " + name + " is not available...");
            return;
        }
        if (openOutputs.containsKey(name))
        {
            return;
        }
        MidiDevice device = null;
        try
        {
            device = MidiSystem.getMidiDevice(info);
            device.open();
            openOutputs.put(name, new OpenOutput(device, device.getReceiver()));
            log("Opened MIDI output " + name);
        }
        catch (Exception exception)
        {
            error("Could not open MIDI output " + name, exception);
            closeQuietly(device);
        }
    }

    private static void closeQuietly(MidiDevice device)
    {
        if (device == null)
        {
            return;
        }
        try
        {
            device.close();
        }
        catch (RuntimeException exception)
        {
            error("Could not close MIDI device " + device.getDeviceInfo().getName(), exception);
        }
    }

    /**
     * The inputs to show: the ones on the system, then the selected ones that aren't.
     */
    public synchronized List<String> getInputNames()
    {
        return withMissing(availableInputs, settings.getMidiInputDevices());
    }

    private static List<String> withMissing(Map<String, MidiDevice.Info> available, List<String> selected)
    {
        List<String> names = new ArrayList<>(available.keySet());
        selected.stream().filter(name -> !available.containsKey(name)).forEach(names::add);
        return names;
    }

    /**
     * The outputs to show: the ones on the system, then the selected ones that aren't.
     */
    public synchronized List<String> getOutputNames()
    {
        return withMissing(availableOutputs, settings.getMidiOutputDevices());
    }

    public synchronized boolean isInputSelected(String name)
    {
        return settings.getMidiInputDevices().contains(name);
    }

    public synchronized boolean isOutputSelected(String name)
    {
        return settings.getMidiOutputDevices().contains(name);
    }

    public boolean isInputOpen(String name)
    {
        return openInputs.containsKey(name);
    }

    public boolean isOutputOpen(String name)
    {
        return openOutputs.containsKey(name);
    }

    public synchronized boolean isInputAvailable(String name)
    {
        return availableInputs.containsKey(name);
    }

    public synchronized boolean isOutputAvailable(String name)
    {
        return availableOutputs.containsKey(name);
    }

    /**
     * Selects or deselects an input, opening or closing it right away. Selected devices that aren't there stay
     * selected, so they're opened once they are.
     */
    public synchronized void setInputSelected(String name, boolean selected)
    {
        List<String> devices = settings.getMidiInputDevices();
        if (selected)
        {
            if (!devices.contains(name))
            {
                devices.add(name);
            }
            openInput(name);
        }
        else
        {
            devices.remove(name);
            closeInput(name);
        }
    }

    /**
     * Selects or deselects an output, opening or closing it right away. See {@link #setInputSelected}.
     */
    public synchronized void setOutputSelected(String name, boolean selected)
    {
        List<String> devices = settings.getMidiOutputDevices();
        if (selected)
        {
            if (!devices.contains(name))
            {
                devices.add(name);
            }
            openOutput(name);
        }
        else
        {
            devices.remove(name);
            closeOutput(name);
        }
    }

    public synchronized void close()
    {
        new ArrayList<>(openInputs.keySet()).forEach(this::closeInput);
        new ArrayList<>(openOutputs.keySet()).forEach(this::closeOutput);
    }

    public void output(int x, int y, boolean on)
    {
        if (openOutputs.isEmpty())
        {
            return;
        }
//        MidiMessage message = new ColorMessage(x, y, on);
        SysexMessage message   = new SysexMessage();
        byte[]       transform = transform(x, y, on);
        try
        {
            message.setMessage(transform, transform.length);
        }
        catch (InvalidMidiDataException e)
        {
            throw new RuntimeException(e);
        }
        for (OpenOutput output : openOutputs.values())
        {
            try
            {
                output.receiver().send(message, -1);
            }
            catch (RuntimeException exception)
            {
                // E.g. unplugged since: the other outputs still get it
                error("Could not send to MIDI output " + output.device().getDeviceInfo().getName(), exception);
            }
        }
    }

    private record OpenInput(MidiDevice device, Transmitter transmitter) {}

    private record OpenOutput(MidiDevice device, Receiver receiver) {}

    private static class ColorMessage extends MidiMessage
    {
        public ColorMessage(int x, int y, boolean on)
        {
            super(transform(x, y, on));
        }

        private static byte[] transform(int x, int y, boolean on)
        {
            return new byte[]{(byte) (240 & 0xff), 0, 32 & 0xff, 41 & 0xff, 2 & 0xff, 16 & 0xff, 11 & 0xff,
                (byte) (getLed(x, y) & 0xff),
                127 & 0xff, 60 & 0xff, 0,
                (byte) (247 & 0xff)};
        }


        private static byte getColor(boolean on)
        {
            return (byte) (on ? 0x3 : 0);
        }

        @Override
        public Object clone()
        {
            // ??
            return this;
        }

    }

}
