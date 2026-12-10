package be.cmbsoft.livecontrol.midi;

import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.MidiUnavailableException;
import javax.sound.midi.Receiver;
import javax.sound.midi.Sequencer;
import javax.sound.midi.Synthesizer;
import javax.sound.midi.Transmitter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import be.cmbsoft.livecontrol.settings.Settings;

import static be.cmbsoft.livecontrol.LiveControl.error;
import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * The MIDI devices LiveControl talks to, any number of inputs and outputs, chosen by name in the settings (see
 * {@link Settings#getMidiInputDevices()} and {@link Settings#getMidiOutputDevices()}).
 * <p>
 * Every input passes its messages to the listener given to {@link #setupMidi} (the {@link MidiMapper}, which decides
 * what they do); outputs get what the mapper sends them (LED feedback, see {@link #send}). The devices on the system
 * are looked up by {@link #refresh()}, so devices plugged in later show up and selected devices that were missing get
 * opened.
 */
public class MidiDeviceContainer
{
    // Found by the last refresh(), by name, in the order the system lists them
    private final Map<String, MidiDevice.Info> availableInputs  = new LinkedHashMap<>();
    private final Map<String, MidiDevice.Info> availableOutputs = new LinkedHashMap<>();
    // Opened devices, by name. Outputs are used from the MIDI thread too (a pad press lights up the pad).
    private final Map<String, OpenInput>       openInputs       = new ConcurrentHashMap<>();
    private final Map<String, OpenOutput>      openOutputs      = new ConcurrentHashMap<>();

    private Settings              settings;
    private MidiReceiver.Listener listener;

    public void setupMidi(Settings settings, MidiReceiver.Listener listener)
    {
        this.settings = settings;
        this.listener = listener;
        refresh();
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
            transmitter.setReceiver(new MidiReceiver(name, listener));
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

    /**
     * The names of the inputs that are open right now.
     */
    public List<String> getOpenInputNames()
    {
        return List.copyOf(openInputs.keySet());
    }

    /**
     * The names of the outputs that are open right now.
     */
    public Set<String> getOpenOutputNames()
    {
        return Set.copyOf(openOutputs.keySet());
    }

    /**
     * Sends a message to an open output. Does nothing when it isn't open (anymore).
     *
     * @return whether it was sent
     */
    public boolean send(String outputName, MidiMessage message)
    {
        OpenOutput output = openOutputs.get(outputName);
        if (output == null)
        {
            return false;
        }
        try
        {
            output.receiver().send(message, -1);
            return true;
        }
        catch (RuntimeException exception)
        {
            // E.g. unplugged since
            error("Could not send to MIDI output " + outputName, exception);
            return false;
        }
    }

    /**
     * Makes sure an output of the same device as an input is selected, so it can get LED feedback. Nothing changes
     * when one already is, or when the device has no output. Prefers the output on the same port as the input
     * ("MIDIOUT2 (Launchpad Pro)" for "MIDIIN2 (Launchpad Pro)", or the same name).
     *
     * @return the output that was selected, null if none was
     */
    public synchronized String selectOutputFor(String inputName)
    {
        String key = MidiDevices.deviceKey(inputName);
        if (key == null || settings.getMidiOutputDevices().stream()
                                   .anyMatch(name -> key.equals(MidiDevices.deviceKey(name))))
        {
            return null;
        }
        String samePort = inputName.replaceFirst("(?i)^MIDIIN", "MIDIOUT");
        String choice = availableOutputs.containsKey(samePort) ? samePort
            : availableOutputs.keySet().stream().filter(name -> key.equals(MidiDevices.deviceKey(name))).findFirst()
                              .orElse(null);
        if (choice != null)
        {
            setOutputSelected(choice, true);
        }
        return choice;
    }

    private record OpenInput(MidiDevice device, Transmitter transmitter) {}

    private record OpenOutput(MidiDevice device, Receiver receiver) {}

}
