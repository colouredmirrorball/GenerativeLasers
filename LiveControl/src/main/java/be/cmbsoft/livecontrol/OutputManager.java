package be.cmbsoft.livecontrol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import be.cmbsoft.ilda.IldaPoint;
import be.cmbsoft.ilda.OptimisationSettings;
import be.cmbsoft.laseroutput.Bounds;
import be.cmbsoft.laseroutput.EtherdreamOutput;
import be.cmbsoft.laseroutput.LaserOutput;
import be.cmbsoft.laseroutput.LsxOscOutput;
import be.cmbsoft.laseroutput.OutputOption;
import be.cmbsoft.laseroutput.etherdream.Etherdream;
import be.cmbsoft.laseroutput.etherdream.EtherdreamDiscoverer;
import be.cmbsoft.livecontrol.settings.Settings;
import processing.core.PVector;

import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * Keeps track of the laser outputs and which matrix output column ("slot") each of them is in.
 * <p>
 * Outputs are known by an id. Configured outputs are the ones in the settings; detected outputs are Etherdreams found
 * on the network. A detected output that isn't configured yet gets configured when it's put in a slot. The slots are
 * stored in the settings, so an output stays in its slot when it's no longer detected (it just isn't connected).
 */
public class OutputManager
{
    // Etherdreams that are put in a slot for the first time start out dimmed, like the default output
    public static final  float  DEFAULT_ETHERDREAM_INTENSITY = 0.2f;
    private static final String ETHERDREAM_PREFIX            = "etherdream:";
    private static final String LSX_PREFIX                   = "lsx:";
    /**
     * The id of the scene: not a laser, but an output for projection mapping. What's sent to it is spread over the
     * outputs that are mapped into the scene, see {@link be.cmbsoft.livecontrol.mapping.ProjectionMapper}.
     */
    public static final String             SCENE_ID    = "scene";
    private final Settings                             settings;
    // Configured outputs by id, in the order of the settings
    private final Map<String, LaserOutputWrapper>      outputs        = new LinkedHashMap<>();
    // The settings of every configured output, by id, to store changes made in the UI in
    private final Map<String, Settings.OutputSettings> outputSettings = new LinkedHashMap<>();
    // Placeholders for slots without a laser behind them. One per slot: they hold the frame they were last sent for
    // their preview, so a shared one would show whatever the last slot sent.
    private final LaserOutputWrapper[]                 unassigned     = createUnassignedOutputs();
    // The id of the output in every slot, null for an empty slot
    private final String[]                             slots          = new String[Matrix.MAX_OUTPUTS];
    private final Map<String, Etherdream>              detectedEtherdreams;
    // Holds what was last sent to the scene, for its preview in the matrix; it sends nowhere itself
    private final       LaserOutputWrapper sceneOutput = new LaserOutputWrapper(new LaserOutput()
    {
        @Override
        public void projectImpl(List<IldaPoint> points)
        {
            // The projection mapper sends the scene to the mapped outputs
        }

        @Override
        public boolean isConnected()
        {
            return true;
        }
    });

    public OutputManager(Settings settings)
    {
        this.settings = settings;
        EtherdreamDiscoverer.startIfYouWerent();
        detectedEtherdreams = EtherdreamDiscoverer.getDevices();
    }

    private static LaserOutputWrapper[] createUnassignedOutputs()
    {
        LaserOutputWrapper[] placeholders = new LaserOutputWrapper[Matrix.MAX_OUTPUTS];
        for (int i = 0; i < placeholders.length; i++)
        {
            placeholders[i] = new LaserOutputWrapper(new LaserOutput()
            {
                @Override
                public void projectImpl(List<IldaPoint> points)
                {
                    // Nothing to send to
                }

                @Override
                public boolean isConnected()
                {
                    return false;
                }
            });
        }
        return placeholders;
    }

    /**
     * Creates the configured outputs and puts them in their slots. Call once, at startup.
     */
    public void loadFromSettings()
    {
        for (Settings.EtherdreamOutputSettings output : settings.getEtherdreamOutputs())
        {
            LaserOutputWrapper laser = createOutput(output);
            setBounds(output.getBounds(), laser.getWrappedOutput());
            String id = etherdreamId(output.getAlias());
            outputs.putIfAbsent(id, laser);
            outputSettings.putIfAbsent(id, output);
        }
        for (Settings.LsxOutputSettings output : settings.getLsxOutputs())
        {
            String id = lsxId(output);
            if (!outputs.containsKey(id))
            {
                outputs.put(id, createOutput(output));
                outputSettings.put(id, output);
            }
        }

        List<String> saved = settings.getOutputSlots();
        if (saved == null)
        {
            // Settings from before slots existed: the outputs used to fill the matrix columns in order
            List<String> ids = new ArrayList<>(outputs.keySet());
            for (int i = 0; i < Math.min(ids.size(), slots.length); i++)
            {
                slots[i] = ids.get(i);
            }
        }
        else
        {
            for (int i = 0; i < Math.min(saved.size(), slots.length); i++)
            {
                String id = saved.get(i);
                // Only outputs that are still configured, and each one only once
                if (id != null && isSlottable(id) && !Arrays.asList(slots).contains(id))
                {
                    slots[i] = id;
                }
            }
        }
        storeSlots();
    }

    private LaserOutputWrapper createOutput(Settings.OutputSettings output)
    {
        LaserOutput laser;
        if (output instanceof Settings.LsxOutputSettings lsxOutput)
        {
            laser = new LsxOscOutput(lsxOutput.getTimeline(), lsxOutput.getFrameNumber(), lsxOutput.getHost(),
                lsxOutput.getPort());
            laser.setIntensity(lsxOutput.getIntensity());
        }
        else if (output instanceof Settings.EtherdreamOutputSettings etherdreamSettings)
        {
            laser = new EtherdreamOutput().setAlias(etherdreamSettings.getAlias());
            laser.setIntensity(etherdreamSettings.getIntensity());
            laser.setPps(etherdreamSettings.getPps());
        }
        else
        {
            throw new IllegalStateException("Unknown output type");
        }
        laser.setOption(OutputOption.INVERT_X, output.isInvertX());
        laser.setOption(OutputOption.INVERT_Y, output.isInvertY());
        laser.setOption(OutputOption.BLANK_STATIC_DOTS, output.isBlankStaticDots());
        // Size first: the offset is limited to the room the size leaves
        laser.setSize(output.getSizeX(), output.getSizeY());
        laser.setOffset(output.getOffsetX(), output.getOffsetY());
        return new LaserOutputWrapper(laser, loadOptimisationSettings(output));
    }

    private static OptimisationSettings loadOptimisationSettings(Settings.OutputSettings output)
    {
        OptimisationSettings optimisation = LaserOutputWrapper.defaultOptimisationSettings();
        if (output.getOptimisation() != null)
        {
            try
            {
                optimisation.fromJSON(output.getOptimisation());
            }
            catch (RuntimeException e)
            {
                log("Could not read the optimisation settings of an output, using the defaults: " + e.getMessage());
                optimisation = LaserOutputWrapper.defaultOptimisationSettings();
            }
        }
        return optimisation;
    }

    /**
     * The optimisation settings of a configured output, or null for an unknown id. They're live: changes apply from
     * the next frame on. Call {@link #storeOptimisationSettings(String)} afterwards to keep them in the settings.
     */
    public OptimisationSettings getOptimisationSettings(String id)
    {
        LaserOutputWrapper output = outputs.get(id);
        return output == null ? null : output.getOptimisationSettings();
    }

    /**
     * Stores the current optimisation settings of a configured output in the settings.
     */
    public void storeOptimisationSettings(String id)
    {
        LaserOutputWrapper      output = outputs.get(id);
        Settings.OutputSettings stored = outputSettings.get(id);
        if (output != null && stored != null)
        {
            stored.setOptimisation(output.getOptimisationSettings().toJSON());
        }
    }

    /**
     * One part of the placement of a configured output's image inside its bounds: offsets go from -1 to 1, sizes
     * from 0 to 1.
     */
    public float getPlacement(String id, Placement placement)
    {
        LaserOutputWrapper output = outputs.get(id);
        if (output == null)
        {
            return placement == Placement.SIZE_X || placement == Placement.SIZE_Y ? 1 : 0;
        }
        LaserOutput laser = output.getWrappedOutput();
        return switch (placement)
        {
            case OFFSET_X -> laser.getOffsetX();
            case OFFSET_Y -> laser.getOffsetY();
            case SIZE_X -> laser.getSizeX();
            case SIZE_Y -> laser.getSizeY();
        };
    }

    /**
     * Changes one part of the placement of a configured output's image right away, and stores it in the settings.
     */
    public void setPlacement(String id, Placement placement, float value)
    {
        LaserOutputWrapper output = outputs.get(id);
        if (output == null)
        {
            return;
        }
        LaserOutput laser = output.getWrappedOutput();
        switch (placement)
        {
            case OFFSET_X -> laser.setOffset(value, laser.getOffsetY());
            case OFFSET_Y -> laser.setOffset(laser.getOffsetX(), value);
            case SIZE_X -> laser.setSize(value, laser.getSizeY());
            case SIZE_Y -> laser.setSize(laser.getSizeX(), value);
        }
        storePlacement(id, laser);
    }

    /**
     * Whether the X and Y size of a configured output are linked, so they scale uniformly.
     */
    public boolean areSizesLinked(String id)
    {
        Settings.OutputSettings stored = outputSettings.get(id);
        return stored != null && stored.isSizesLinked();
    }

    /**
     * Links or unlinks the X and Y size of a configured output, and stores that in the settings. Linking makes the
     * Y size equal to the X size.
     */
    public void setSizesLinked(String id, boolean linked)
    {
        Settings.OutputSettings stored = outputSettings.get(id);
        if (stored == null)
        {
            return;
        }
        stored.setSizesLinked(linked);
        if (linked)
        {
            float sizeX = getPlacement(id, Placement.SIZE_X);
            setSize(id, sizeX, sizeX);
        }
    }

    private void storePlacement(String id, LaserOutput laser)
    {
        Settings.OutputSettings stored = outputSettings.get(id);
        if (stored != null)
        {
            stored.setOffsetX(laser.getOffsetX());
            stored.setOffsetY(laser.getOffsetY());
            stored.setSizeX(laser.getSizeX());
            stored.setSizeY(laser.getSizeY());
        }
    }

    /**
     * Changes both sizes of a configured output's image at once (the offsets may shrink to keep it inside the
     * bounds), and stores them in the settings.
     */
    public void setSize(String id, float sizeX, float sizeY)
    {
        LaserOutputWrapper output = outputs.get(id);
        if (output == null)
        {
            return;
        }
        output.getWrappedOutput().setSize(sizeX, sizeY);
        storePlacement(id, output.getWrappedOutput());
    }

    /**
     * The parts of the placement of a configured output's image inside its bounds.
     */
    public enum Placement
    {
        OFFSET_X, OFFSET_Y, SIZE_X, SIZE_Y
    }

    /**
     * Whether an option (e.g. inverting X) is on for a configured output.
     */
    public boolean hasOption(String id, OutputOption option)
    {
        LaserOutputWrapper output = outputs.get(id);
        return output != null && output.getWrappedOutput().hasOption(option);
    }

    /**
     * Switches an option of a configured output on or off right away, and stores it in the settings.
     */
    public void setOption(String id, OutputOption option, boolean enabled)
    {
        LaserOutputWrapper output = outputs.get(id);
        if (output == null)
        {
            return;
        }
        output.getWrappedOutput().setOption(option, enabled);
        Settings.OutputSettings stored = outputSettings.get(id);
        if (stored != null)
        {
            switch (option)
            {
                case INVERT_X -> stored.setInvertX(enabled);
                case INVERT_Y -> stored.setInvertY(enabled);
                case BLANK_STATIC_DOTS -> stored.setBlankStaticDots(enabled);
            }
        }
    }

    /**
     * How many points the static dot protection of a configured output blanked in the frame it sent last.
     */
    public int getBlankedDotPointCount(String id)
    {
        LaserOutputWrapper output = outputs.get(id);
        return output == null ? 0 : output.getWrappedOutput().getBlankedDotPointCount();
    }

    /**
     * Whether the output applies intensity, options and geometric correction. LSX outputs send the points as they are.
     */
    public boolean appliesCorrections(String id)
    {
        LaserOutputWrapper output = outputs.get(id);
        return output != null && !(output.getWrappedOutput() instanceof LsxOscOutput);
    }

    private void setBounds(Bounds bounds, LaserOutput laser)
    {
        Bounds existingBounds = laser.getBounds();
        if (bounds != null)
        {
            existingBounds.setLowerLeft(bounds.getLowerLeft());
            existingBounds.setLowerRight(bounds.getLowerRight());
            existingBounds.setUpperRight(bounds.getUpperRight());
            existingBounds.setUpperLeft(bounds.getUpperLeft());
        }
        else
        {
            existingBounds.setLowerLeft(new PVector(-1, 1));
            existingBounds.setLowerRight(new PVector(1, 1));
            existingBounds.setUpperRight(new PVector(1, -1));
            existingBounds.setUpperLeft(new PVector(-1, -1));
        }
        persistBounds(laser, existingBounds);
    }

    /**
     * Puts the corners of a configured output's bounds back in the corners of the frame, and stores that.
     */
    public void resetBounds(String id)
    {
        LaserOutputWrapper output = outputs.get(id);
        if (output != null)
        {
            setBounds(null, output.getWrappedOutput());
        }
    }

    private static String etherdreamId(String alias)
    {
        return ETHERDREAM_PREFIX + (alias == null ? "any" : alias);
    }

    private static String lsxId(Settings.LsxOutputSettings output)
    {
        return LSX_PREFIX + output.getHost() + ":" + output.getPort() + "/" + output.getTimeline() + "/"
            + output.getFrameNumber();
    }

    private void storeSlots()
    {
        settings.setOutputSlots(getSlots());
    }

    /**
     * Stores the bounds of an output in the settings (only Etherdream settings have bounds).
     */
    public void persistBounds(LaserOutput laser, Bounds bounds)
    {
        if (laser instanceof EtherdreamOutput etherdream)
        {
            settings.getEtherdreamOutputs().stream()
                    .filter(output -> Objects.equals(output.getAlias(), etherdream.getAlias()))
                    .forEach(output -> output.setBounds(bounds));
        }
    }

    /**
     * A copy of the ids in all slots, null for empty ones. See {@link #setSlots(List)}.
     */
    public List<String> getSlots()
    {
        return new ArrayList<>(Arrays.asList(slots));
    }

    /**
     * Whether an id can go in a slot as it is: a configured output, or the scene.
     */
    private boolean isSlottable(String id)
    {
        return outputs.containsKey(id) || SCENE_ID.equals(id);
    }

    /**
     * A configured output, or null when there's no configured output with that id (e.g. one that's only detected).
     */
    public LaserOutputWrapper getOutput(String id)
    {
        return id == null ? null : outputs.get(id);
    }

    /**
     * The intensity of a configured output, as a fraction: 0 is off, 1 is full power.
     */
    public float getIntensity(String id)
    {
        LaserOutputWrapper output = outputs.get(id);
        return output == null ? 0 : output.getWrappedOutput().getIntensity();
    }

    /**
     * Changes the intensity of a configured output right away, and stores it in the settings.
     */
    public void setIntensity(String id, float intensity)
    {
        LaserOutputWrapper output = outputs.get(id);
        if (output == null)
        {
            return;
        }
        output.getWrappedOutput().setIntensity(intensity);
        float clamped = output.getWrappedOutput().getIntensity();
        switch (outputSettings.get(id))
        {
            case Settings.EtherdreamOutputSettings etherdream -> etherdream.setIntensity(clamped);
            case Settings.LsxOutputSettings lsx -> lsx.setIntensity(clamped);
            case null, default ->
            {
                // Nothing to store
            }
        }
    }

    /**
     * Whether a configured output is an Etherdream: only those have a scan rate and latency to set here.
     */
    public boolean isEtherdream(String id)
    {
        LaserOutputWrapper output = outputs.get(id);
        return output != null && output.getWrappedOutput() instanceof EtherdreamOutput;
    }

    /**
     * The scan rate of a configured output, in points per second.
     */
    public int getPps(String id)
    {
        LaserOutputWrapper output = outputs.get(id);
        return output == null ? 0 : output.getWrappedOutput().getPps();
    }

    /**
     * Changes the scan rate of a configured Etherdream right away, and stores it in the settings.
     */
    public void setPps(String id, int pps)
    {
        LaserOutputWrapper output = outputs.get(id);
        if (output == null || !(outputSettings.get(id) instanceof Settings.EtherdreamOutputSettings stored))
        {
            return;
        }
        output.getWrappedOutput().setPps(pps);
        stored.setPps(pps);
    }

    /**
     * How far ahead of the laser the stream to a configured Etherdream runs, in milliseconds, or -1 when it isn't
     * playing. It adjusts itself to the network and this machine.
     */
    public int getLatency(String id)
    {
        LaserOutputWrapper output = outputs.get(id);
        return output != null && output.getWrappedOutput() instanceof EtherdreamOutput etherdream
            ? etherdream.getLatency() : -1;
    }

    public boolean isConfigured(String id)
    {
        return outputs.containsKey(id);
    }

    /**
     * The slot an output is in, or -1 when it isn't in one.
     */
    public int getSlotOf(String id)
    {
        return Arrays.asList(slots).indexOf(id);
    }

    /**
     * The id of the output in a slot, or null when it's empty.
     */
    public String getSlot(int slot)
    {
        return slots[slot];
    }

    /**
     * Puts an output in a slot. When it was in another slot, that one becomes empty; the output that was in the
     * slot, if any, becomes unassigned. A detected output that isn't configured yet is configured first.
     *
     * @return whether the output could be assigned (false for an unknown id)
     */
    public boolean assign(String id, int slot)
    {
        if (!isSlottable(id) && !configureDetected(id))
        {
            return false;
        }
        List<String> next = getSlots();
        next.replaceAll(existing -> id.equals(existing) ? null : existing);
        next.set(slot, id);
        setSlots(next);
        log("Output " + getLabel(id) + " assigned to slot " + (slot + 1));
        return true;
    }

    private boolean configureDetected(String id)
    {
        if (!id.startsWith(ETHERDREAM_PREFIX) || !getDetectedIds().contains(id))
        {
            return false;
        }
        Settings.EtherdreamOutputSettings output = new Settings.EtherdreamOutputSettings();
        output.setAlias(id.substring(ETHERDREAM_PREFIX.length()));
        output.setIntensity(DEFAULT_ETHERDREAM_INTENSITY);
        settings.getEtherdreamOutputs().add(output);
        LaserOutputWrapper laser = createOutput(output);
        setBounds(null, laser.getWrappedOutput());
        outputs.put(id, laser);
        outputSettings.put(id, output);
        log("Configured new output " + getLabel(id));
        return true;
    }

    /**
     * Puts the given outputs in the slots, e.g. to undo a change. Outputs that are no longer in a slot are blanked.
     */
    public void setSlots(List<String> newSlots)
    {
        Set<String> before = new LinkedHashSet<>(Arrays.asList(slots));
        Arrays.fill(slots, null);
        for (int i = 0; i < Math.min(newSlots.size(), slots.length); i++)
        {
            String id = newSlots.get(i);
            slots[i] = id != null && isSlottable(id) ? id : null;
        }
        before.removeAll(Arrays.asList(slots));
        before.stream().filter(Objects::nonNull).map(outputs::get).filter(Objects::nonNull).forEach(this::blank);
        storeSlots();
    }

    private Set<String> getDetectedIds()
    {
        Set<String> ids = new LinkedHashSet<>();
        synchronized (detectedEtherdreams)
        {
            detectedEtherdreams.keySet().forEach(mac -> ids.add(etherdreamId(mac)));
        }
        return ids;
    }

    private void blank(LaserOutputWrapper output)
    {
        output.project(List.of());
    }

    /**
     * Blanks the outputs in the slots from the given one on, e.g. when the matrix gets fewer output columns: they
     * aren't sent new frames any more, and would keep projecting their last one.
     */
    public void blankSlotsFrom(int firstSlot)
    {
        for (int slot = firstSlot; slot < slots.length; slot++)
        {
            blank(getSlotOutput(slot));
        }
    }

    public String getLabel(String id)
    {
        if (SCENE_ID.equals(id))
        {
            return "Scene (mapping)";
        }
        if (id.startsWith(ETHERDREAM_PREFIX))
        {
            return "Etherdream " + id.substring(ETHERDREAM_PREFIX.length());
        }
        if (id.startsWith(LSX_PREFIX))
        {
            return "LSX " + id.substring(LSX_PREFIX.length());
        }
        return id;
    }

    /**
     * The output in a slot, or a placeholder that sends nowhere when the slot is empty.
     */
    public LaserOutputWrapper getSlotOutput(int slot)
    {
        String             id     = slots[slot];
        if (SCENE_ID.equals(id))
        {
            return sceneOutput;
        }
        LaserOutputWrapper output = id == null ? null : outputs.get(id);
        return output == null ? unassigned[slot] : output;
    }

    /**
     * The configured and detected outputs that aren't in a slot, sorted by label.
     */
    public List<String> getUnassigned()
    {
        Set<String> ids = new LinkedHashSet<>(outputs.keySet());
        ids.addAll(getDetectedIds());
        ids.add(SCENE_ID);
        Arrays.asList(slots).forEach(ids::remove);
        List<String> sorted = new ArrayList<>(ids);
        // The scene first: it's not a laser
        sorted.sort(Comparator.comparing((String id) -> !SCENE_ID.equals(id)).thenComparing(this::getLabel));
        return sorted;
    }

    /**
     * Stops and forgets a configured output (it stays in the settings).
     */
    public void removeOutput(String id)
    {
        LaserOutputWrapper output = outputs.remove(id);
        if (output != null)
        {
            output.halt();
            unassign(id);
        }
    }

    /**
     * Takes an output out of its slot.
     */
    public void unassign(String id)
    {
        List<String> next = getSlots();
        next.replaceAll(existing -> id.equals(existing) ? null : existing);
        setSlots(next);
    }

    public void haltAll()
    {
        outputs.values().forEach(LaserOutputWrapper::halt);
    }

    /**
     * Whether the output can be reached: a configured output that's connected, or a detected one that was heard
     * from recently.
     */
    public boolean isConnected(String id)
    {
        if (SCENE_ID.equals(id))
        {
            return true;
        }
        LaserOutputWrapper output = outputs.get(id);
        if (output != null)
        {
            return output.getWrappedOutput().isConnected();
        }
        if (id.startsWith(ETHERDREAM_PREFIX))
        {
            synchronized (detectedEtherdreams)
            {
                Etherdream device = detectedEtherdreams.get(id.substring(ETHERDREAM_PREFIX.length()));
                return device != null && !device.stale();
            }
        }
        return false;
    }

    /**
     * The configured outputs, then the ones that are only detected, so far: everything that could be mapped into the
     * scene.
     */
    public List<String> getMappableIds()
    {
        List<String> ids = getConfiguredIds();
        getDetectedIds().stream().filter(id -> !outputs.containsKey(id)).sorted().forEach(ids::add);
        return ids;
    }

    /**
     * The ids of the configured outputs, in the order of the settings.
     */
    public List<String> getConfiguredIds()
    {
        return new ArrayList<>(outputs.keySet());
    }

    /**
     * Makes sure an output is configured: a detected output that isn't yet, is.
     *
     * @return whether it's configured now (false for an unknown id)
     */
    public boolean ensureConfigured(String id)
    {
        return id != null && (outputs.containsKey(id) || configureDetected(id));
    }

    /**
     * Whether the scene is in one of the first slots, the ones the matrix has output columns for.
     */
    public boolean isSceneInSlot(int slotCount)
    {
        int slot = getSlotOf(SCENE_ID);
        return slot >= 0 && slot < slotCount;
    }

    /**
     * Holds what was last sent to the scene, for its preview.
     */
    public LaserOutputWrapper getSceneOutput()
    {
        return sceneOutput;
    }

}
