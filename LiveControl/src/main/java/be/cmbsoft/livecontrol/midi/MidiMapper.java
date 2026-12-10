package be.cmbsoft.livecontrol.midi;

import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.SysexMessage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiType;
import be.cmbsoft.livecontrol.settings.Settings;

import static be.cmbsoft.livecontrol.LiveControl.error;
import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * Turns incoming MIDI into what LiveControl does, following the mappings in the settings
 * ({@link Settings#getMidiMappings()}), and lights up the controls of mapped targets that are on (feedback).
 * <p>
 * Mappings are made by applying a preset to a device ({@link #applyPreset}) or by learning: after
 * {@link #startLearning(String)}, the next note or control change that comes in is mapped to the target instead of
 * doing anything.
 * <p>
 * Messages come in on the MIDI threads; everything else (learning, editing the mappings, feedback) happens on the draw
 * thread.
 */
public class MidiMapper implements MidiReceiver.Listener
{
    private final    Settings                           settings;
    private final    MidiDeviceContainer                midi;
    private final    Targets                            targets;
    private final    Consumer<Runnable>                 drawThread;
    private final    Runnable                           onChanged;
    private final    AtomicReference<String>            learning     = new AtomicReference<>();
    // Whether the control of a mapping was last down, to find presses and releases of control changes
    private final    Map<MidiMapping, Boolean>          pressed      = new ConcurrentHashMap<>();
    // Feedback sent to every open output, so only changes are sent. Draw thread only.
    private final    Map<String, Map<Address, Integer>> sentFeedback = new HashMap<>();
    private volatile String                             lastMessage;
    private volatile List<MidiPreset>                   presets;
    /**
     * @param drawThread runs work on the draw thread
     * @param onChanged  called when the mappings changed, so they get saved
     */
    public MidiMapper(Settings settings, MidiDeviceContainer midi, Targets targets, Consumer<Runnable> drawThread,
        Runnable onChanged)
    {
        this.settings = settings;
        this.midi = midi;
        this.targets = targets;
        this.drawThread = drawThread;
        this.onChanged = onChanged;
        migrate(settings);
        reloadPresets();
    }

    /**
     * Makes the mappings for settings from before they existed: the control changes of the old MIDI map, for any
     * device, and the built-in preset of every selected input that has one. When none of those is a grid controller,
     * every input plays the matrix with the Launchpad Pro layout, like it did before.
     */
    public static void migrate(Settings settings)
    {
        if (settings.getMidiMappings() != null)
        {
            return;
        }
        List<MidiMapping> mappings = new ArrayList<>();
        settings.getMidiMap().forEach((control, parameter) -> mappings.add(
            new MidiMapping(null, MidiType.CC, control.channel(), control.pitch(), MidiTarget.param(parameter))));
        boolean grid = false;
        for (String input : settings.getMidiInputDevices())
        {
            MidiPreset preset = MidiPresets.detect(input, MidiPresets.builtIn());
            String     key    = MidiDevices.deviceKey(input);
            // Another port of a device that already got its preset
            if (preset == null || settings.getMidiDevicePresets().containsKey(key))
            {
                continue;
            }
            settings.getMidiDevicePresets().put(key, preset.getName());
            for (MidiMapping mapping : preset.getMappings())
            {
                // The old map may already have it, for any device
                boolean known = mappings.stream().anyMatch(existing -> existing.getDevice() == null
                    && existing.getType() == mapping.getType() && existing.getChannel() == mapping.getChannel()
                    && existing.getNumber() == mapping.getNumber()
                    && existing.getTarget().equals(mapping.getTarget()));
                if (!known)
                {
                    mappings.add(mapping.copyForDevice(input));
                }
            }
            grid |= preset.getMappings().stream()
                          .anyMatch(mapping -> MidiTarget.CELL.equals(MidiTarget.kind(mapping.getTarget())));
        }
        if (!grid && !settings.getMidiInputDevices().isEmpty())
        {
            MidiPresets.builtIn().getFirst().getMappings().stream()
                       .filter(mapping -> MidiTarget.CELL.equals(MidiTarget.kind(mapping.getTarget())))
                       .forEach(mapping -> mappings.add(mapping.copyForDevice(null)));
        }
        settings.setMidiMappings(mappings);
        log("Converted the MIDI settings: " + mappings.size() + " mappings");
    }

    public void reloadPresets()
    {
        presets = List.copyOf(MidiPresets.all());
    }

    @Override
    public void onMidi(String device, MidiInput input)
    {
        lastMessage = MidiDevices.displayName(device) + ": " + input;
        // Learn from a press or a moved fader, not from the release of a button
        if (input.type() == MidiType.CC || input.value() > 0)
        {
            String target = learning.getAndSet(null);
            if (target != null)
            {
                drawThread.accept(() -> completeLearning(target, device, input));
                return;
            }
        }
        List<MidiMapping> mappings = settings.getMidiMappings();
        String            key      = MidiDevices.deviceKey(device);
        for (MidiMapping mapping : mappings)
        {
            if (!mapping.matches(key, input))
            {
                continue;
            }
            boolean down     = input.isPressed();
            Boolean previous = pressed.put(mapping, down);
            boolean changed  = input.type() == MidiType.NOTE || previous == null || previous != down;
            try
            {
                targets.control(mapping.getTarget(), input, changed);
            }
            catch (RuntimeException exception)
            {
                error("MIDI mapping " + mapping + " failed", exception);
            }
        }
    }

    /**
     * The control now does the target, and nothing else. A control the target had on the same device is replaced, so
     * learning again moves the target to another control; controls on other devices stay.
     */
    private void completeLearning(String target, String device, MidiInput input)
    {
        MidiMapping mapping = new MidiMapping(device, input.type(), input.channel(), input.number(), target);
        if (targets.getState(target) != null)
        {
            MidiPreset preset = getDevicePreset(device);
            if (preset == null)
            {
                mapping.withFeedback(127, 0, MidiMapping.SAME_CHANNEL);
            }
            else
            {
                mapping.withFeedback(preset.getFeedbackOn(), preset.getFeedbackOff(), preset.getFeedbackChannel());
            }
        }
        List<MidiMapping> mappings = settings.getMidiMappings();
        mappings.removeIf(existing -> existing.sameControl(mapping)
            || (existing.getTarget().equals(target) && existing.sameDevice(device)));
        mappings.add(mapping);
        log("MIDI learn: " + mapping.describeControl() + " -> " + targets.describe(target));
        changed();
    }

    /**
     * The preset that was applied to a device, null if none was (or it doesn't exist anymore).
     */
    public MidiPreset getDevicePreset(String device)
    {
        if (device == null)
        {
            return null;
        }
        return MidiPresets.find(settings.getMidiDevicePresets().get(MidiDevices.deviceKey(device)), presets);
    }

    private void changed()
    {
        pressed.clear();
        onChanged.run();
    }

    /**
     * Maps the next note or control change that comes in to a target. Replaces a target that was being learned.
     */
    public void startLearning(String target)
    {
        learning.set(target);
        log("MIDI learn: waiting for a control for " + targets.describe(target));
    }

    public void cancelLearning()
    {
        if (learning.getAndSet(null) != null)
        {
            log("MIDI learn cancelled");
        }
    }

    /**
     * The target being learned, null when not learning.
     */
    public String getLearningTarget()
    {
        return learning.get();
    }

    /**
     * The last note or control change that came in, with its device, e.g. "APC MINI: Note 56, ch 1, velocity 127";
     * null when nothing came in yet.
     */
    public String getLastMessage()
    {
        return lastMessage;
    }

    /**
     * Replaces the mappings of a device by those of a preset, and makes sure the device has an output selected for
     * the feedback.
     *
     * @param device the input device; null to apply the preset to any device, replacing the mappings for any device
     */
    public void applyPreset(MidiPreset preset, String device)
    {
        List<MidiMapping> mappings = settings.getMidiMappings();
        mappings.removeIf(existing -> existing.sameDevice(device));
        List<MidiMapping> added = new ArrayList<>();
        preset.getMappings().forEach(mapping -> added.add(mapping.copyForDevice(device)));
        mappings.addAll(added);
        if (device != null)
        {
            settings.getMidiDevicePresets().put(MidiDevices.deviceKey(device), preset.getName());
            String output = midi.selectOutputFor(device);
            if (output != null)
            {
                log("Selected MIDI output " + output + " for the feedback of " + device);
            }
        }
        resetFeedback(device);
        log("Applied MIDI preset " + preset.getName() + " to " + (device == null ? "any device" : device));
        changed();
    }

    /**
     * Sends the init messages and all feedback to the outputs of a device again (all outputs for null).
     */
    private void resetFeedback(String device)
    {
        String key = MidiDevices.deviceKey(device);
        sentFeedback.keySet().removeIf(output -> key == null || key.equals(MidiDevices.deviceKey(output)));
    }

    /**
     * Saves the mappings of a device as a preset, without the device, so it can be applied to any device.
     *
     * @param device the device whose mappings to save; null for the mappings for any device
     */
    public void savePreset(String name, String device, File file) throws IOException
    {
        MidiPreset preset = new MidiPreset(name);
        if (device != null)
        {
            preset.getDevicePatterns().add(MidiDevices.deviceKey(device));
        }
        MidiPreset devicePreset = getDevicePreset(device);
        if (devicePreset != null)
        {
            preset.setInitMessages(devicePreset.getInitMessages());
            preset.withFeedback(devicePreset.getFeedbackOn(), devicePreset.getFeedbackOff(),
                devicePreset.getFeedbackChannel());
        }
        settings.getMidiMappings().stream()
                .filter(mapping -> mapping.sameDevice(device))
                .forEach(mapping -> preset.add(mapping.copyForDevice(null)));
        MidiPresets.save(preset, file);
        reloadPresets();
    }

    /**
     * Removes the mappings of a target.
     */
    public void clearTarget(String target)
    {
        if (settings.getMidiMappings().removeIf(mapping -> mapping.getTarget().equals(target)))
        {
            log("Removed the MIDI mappings of " + targets.describe(target));
            changed();
        }
    }

    public void clearAll()
    {
        settings.getMidiMappings().clear();
        settings.getMidiDevicePresets().clear();
        log("Removed all MIDI mappings");
        changed();
    }

    /**
     * The mappings, by target.
     */
    public Map<String, List<MidiMapping>> getMappingsByTarget()
    {
        Map<String, List<MidiMapping>> result = new LinkedHashMap<>();
        settings.getMidiMappings()
                .forEach(mapping -> result.computeIfAbsent(mapping.getTarget(), t -> new ArrayList<>()).add(mapping));
        return result;
    }

    /**
     * The devices that have mappings, null standing for any device. In the order they were mapped.
     */
    public List<String> getMappedDevices()
    {
        Set<String>  keys    = new LinkedHashSet<>();
        List<String> devices = new ArrayList<>();
        for (MidiMapping mapping : settings.getMidiMappings())
        {
            if (keys.add(Objects.toString(MidiDevices.deviceKey(mapping.getDevice()), "")))
            {
                devices.add(mapping.getDevice());
            }
        }
        return devices;
    }

    /**
     * The built-in presets and those in the presets folder, as last read by {@link #reloadPresets()}.
     */
    public List<MidiPreset> getPresets()
    {
        return presets;
    }

    /**
     * Lights up the controls of the targets that are on, and turns off the others, on every open output. Outputs get
     * the feedback of the mappings for their device (by {@link MidiDevices#deviceKey(String)}) and of those for any
     * device. Only changes are sent; an output that was just opened first gets the init messages of its device's
     * preset, then everything. Call it every frame, on the draw thread.
     */
    public void updateFeedback()
    {
        Set<String> open = midi.getOpenOutputNames();
        sentFeedback.keySet().retainAll(open);
        if (open.isEmpty())
        {
            return;
        }
        List<MidiMapping>              mappings = settings.getMidiMappings();
        Map<String, Optional<Boolean>> states   = new HashMap<>();
        for (String output : open)
        {
            String                key  = MidiDevices.deviceKey(output);
            Map<Address, Integer> sent = sentFeedback.get(output);
            if (sent == null)
            {
                sent = new HashMap<>();
                sentFeedback.put(output, sent);
                sendInitMessages(output);
            }
            // One value per control; when several mappings share a control, the one that's on wins
            Map<Address, Integer> desired = new LinkedHashMap<>();
            Set<Address>          on      = new HashSet<>();
            for (MidiMapping mapping : mappings)
            {
                if (!mapping.hasFeedback()
                    || (mapping.getDevice() != null && !key.equals(MidiDevices.deviceKey(mapping.getDevice()))))
                {
                    continue;
                }
                Boolean state = states.computeIfAbsent(mapping.getTarget(),
                    target -> Optional.ofNullable(targets.getState(target))).orElse(null);
                if (state == null)
                {
                    continue;
                }
                Address address = new Address(mapping.getType(), mapping.getEffectiveFeedbackChannel(),
                    mapping.getNumber());
                if (state || !on.contains(address))
                {
                    desired.put(address, state ? mapping.getFeedbackOn() : mapping.getFeedbackOff());
                }
                if (state)
                {
                    on.add(address);
                }
            }
            for (Map.Entry<Address, Integer> entry : desired.entrySet())
            {
                if (!entry.getValue().equals(sent.get(entry.getKey())))
                {
                    sendFeedback(output, entry.getKey(), entry.getValue());
                    sent.put(entry.getKey(), entry.getValue());
                }
            }
            // Controls that aren't mapped anymore go dark
            for (Address address : new ArrayList<>(sent.keySet()))
            {
                if (!desired.containsKey(address))
                {
                    sendFeedback(output, address, 0);
                    sent.remove(address);
                }
            }
        }
    }

    private void sendInitMessages(String output)
    {
        MidiPreset preset = getDevicePreset(output);
        if (preset == null)
        {
            return;
        }
        for (byte[] bytes : preset.getInitBytes())
        {
            try
            {
                midi.send(output, new SysexMessage(bytes, bytes.length));
            }
            catch (InvalidMidiDataException exception)
            {
                error("Invalid init message in MIDI preset " + preset.getName(), exception);
            }
        }
        log("Sent the init messages of " + preset.getName() + " to " + output);
    }

    private void sendFeedback(String output, Address address, int value)
    {
        try
        {
            int command = address.type() == MidiType.NOTE ? ShortMessage.NOTE_ON : ShortMessage.CONTROL_CHANGE;
            MidiMessage message = new ShortMessage(command, address.channel() & 0xF, address.number() & 0x7F,
                Math.max(0, Math.min(127, value)));
            midi.send(output, message);
        }
        catch (InvalidMidiDataException exception)
        {
            error("Could not make a feedback message for " + address, exception);
        }
    }

    /**
     * Something else (a script) sent a note or control change to an output: the feedback of a mapping for that control
     * is sent again in the next {@link #updateFeedback()}, so the mapping's light wins. Draw thread only.
     */
    public void forgetFeedback(String output, MidiType type, int number)
    {
        Map<Address, Integer> sent = sentFeedback.get(output);
        if (sent != null)
        {
            // Any channel: some devices take the feedback on another channel than the one they send on
            sent.keySet().removeIf(address -> address.type() == type && address.number() == number);
        }
    }

    /**
     * What the targets of the mappings do, see {@link MidiTarget}.
     */
    public interface Targets
    {
        /**
         * A mapped control moved or was pressed or released. Called on the MIDI thread.
         *
         * @param changed false when a control change stays on the same side of the middle, so buttons can act on
         *                presses only. Always true for notes.
         */
        void control(String target, MidiInput input, boolean changed);

        /**
         * Whether the target is on, for feedback; null for targets that aren't on or off (parameters, undo, ...).
         * Called on the draw thread.
         */
        Boolean getState(String target);

        /**
         * A name for the target to show to the user.
         */
        String describe(String target);

    }

    private record Address(MidiType type, int channel, int number) {}

}
