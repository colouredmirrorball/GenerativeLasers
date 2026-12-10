package be.cmbsoft.livecontrol.midi;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import be.cmbsoft.ildaviewer.oscillabstract.midi.MidiType;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import static be.cmbsoft.livecontrol.LiveControl.error;
import static be.cmbsoft.livecontrol.LiveControl.log;

/**
 * The presets to choose from: the built-in ones for popular controllers, then the user's own, which are JSON files in
 * the presets folder (saved from the MIDI tab, and can be copied between machines or edited by hand).
 * <p>
 * Grid controllers map their 8x8 pads to the top left 8x8 cells of the matrix, row by row from the top, and light
 * them up while the cell is on. Their side buttons play the recordings and their other buttons undo, redo, toggle
 * flash mode and start/stop recording. Faders are left free: they're for the user to learn, e.g. to a parameter.
 */
public final class MidiPresets
{
    public static final String PRESET_EXTENSION = "json";

    private static final File PRESET_FOLDER = new File("midi-presets");
    private static final int  GRID          = 8;

    // Novation palette colours (Launchpad Pro, and the APC mini mk2 uses the same palette)
    private static final int NOVATION_OFF    = 0;
    private static final int NOVATION_RED    = 5;
    private static final int NOVATION_ORANGE = 9;
    private static final int NOVATION_YELLOW = 13;
    private static final int NOVATION_GREEN  = 21;

    private static final ObjectMapper JSON = new ObjectMapper()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private static final List<MidiPreset> BUILT_IN = List.of(launchpadPro(), launchpadProMk3(), apcMini(),
        apcMiniMk2(), nanoKontrol2());

    private MidiPresets()
    {
    }

    public static File getPresetFolder()
    {
        return PRESET_FOLDER;
    }

    /**
     * The built-in presets, then the ones in the presets folder (read again every call, so new files show up).
     */
    public static List<MidiPreset> all()
    {
        List<MidiPreset> presets = new ArrayList<>(BUILT_IN);
        presets.addAll(loadUserPresets());
        return presets;
    }

    private static List<MidiPreset> loadUserPresets()
    {
        File[] files = PRESET_FOLDER.listFiles(
            (dir, name) -> name.toLowerCase(Locale.ROOT).endsWith("." + PRESET_EXTENSION));
        if (files == null)
        {
            return List.of();
        }
        Arrays.sort(files);
        List<MidiPreset> presets = new ArrayList<>();
        for (File file : files)
        {
            try
            {
                presets.add(load(file));
            }
            catch (IOException exception)
            {
                error("Could not read MIDI preset " + file, exception);
            }
        }
        return presets;
    }

    public static MidiPreset load(File file) throws IOException
    {
        MidiPreset preset = JSON.readValue(file, MidiPreset.class);
        if (preset.getName() == null || preset.getName().isBlank())
        {
            String fileName = file.getName();
            preset.setName(fileName.substring(0, fileName.length() - PRESET_EXTENSION.length() - 1));
        }
        return preset;
    }

    public static List<MidiPreset> builtIn()
    {
        return BUILT_IN;
    }

    /**
     * The preset with that name, built-in ones first; null if there's none.
     */
    public static MidiPreset find(String name, List<MidiPreset> presets)
    {
        if (name == null)
        {
            return null;
        }
        return presets.stream().filter(preset -> name.equals(preset.getName())).findFirst().orElse(null);
    }

    /**
     * The preset that fits a device best by name, see {@link MidiPreset#matchLength(String)}; null if none does.
     */
    public static MidiPreset detect(String deviceName, List<MidiPreset> presets)
    {
        return presets.stream()
                      .filter(preset -> preset.matchLength(deviceName) > 0)
                      .max(Comparator.comparingInt(preset -> preset.matchLength(deviceName)))
                      .orElse(null);
    }

    public static void save(MidiPreset preset, File file) throws IOException
    {
        File folder = file.getAbsoluteFile().getParentFile();
        if (folder != null && !folder.isDirectory() && !folder.mkdirs())
        {
            throw new IOException("Could not create folder " + folder);
        }
        JSON.writeValue(file, preset);
        log("Saved MIDI preset " + preset.getName() + " to " + file);
    }

    /**
     * Novation Launchpad Pro (the first one), in programmer layout: pads 11 (bottom left) to 88 (top right) send
     * notes, the buttons around them control changes with the same numbering (91-98 on top, 10-80 on the left, 19-89
     * on the right). Pads and buttons light up with a note or control change whose value is a colour from the
     * palette.
     */
    private static MidiPreset launchpadPro()
    {
        return novationProGrid(new MidiPreset("Novation Launchpad Pro", "launchpad pro")
            // Select the programmer layout
            .withInitMessage("F0 00 20 29 02 10 2C 03 F7"));
    }

    private static MidiPreset novationProGrid(MidiPreset preset)
    {
        preset.withFeedback(NOVATION_ORANGE, NOVATION_OFF, MidiMapping.SAME_CHANNEL);
        for (int row = 0; row < GRID; row++)
        {
            int rowBase = (GRID - row) * 10; // the top row is 80, the bottom row 10
            for (int column = 0; column < GRID; column++)
            {
                preset.add(new MidiMapping(null, MidiType.NOTE, 0, rowBase + column + 1, MidiTarget.cell(row, column))
                    .withFeedback(NOVATION_ORANGE, NOVATION_OFF, MidiMapping.SAME_CHANNEL));
            }
            // Left column: next frame/file of the row's source. Right column: the recordings.
            preset.add(new MidiMapping(null, MidiType.CC, 0, rowBase, MidiTarget.sourceNext(row)));
            preset.add(new MidiMapping(null, MidiType.CC, 0, rowBase + 9, MidiTarget.recording(row))
                .withFeedback(NOVATION_GREEN, NOVATION_OFF, MidiMapping.SAME_CHANNEL));
        }
        // Top row, from the left
        preset.add(new MidiMapping(null, MidiType.CC, 0, 91, MidiTarget.UNDO));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 92, MidiTarget.REDO));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 93, MidiTarget.FLASH)
            .withFeedback(NOVATION_YELLOW, NOVATION_OFF, MidiMapping.SAME_CHANNEL));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 94, MidiTarget.RECORD)
            .withFeedback(NOVATION_RED, NOVATION_OFF, MidiMapping.SAME_CHANNEL));
        return preset.markBuiltIn();
    }

    /**
     * Novation Launchpad Pro MK3 in programmer mode: same layout as the first Launchpad Pro.
     */
    private static MidiPreset launchpadProMk3()
    {
        return novationProGrid(new MidiPreset("Novation Launchpad Pro MK3", "lppromk3", "launchpad pro mk3")
            // Select programmer mode
            .withInitMessage("F0 00 20 29 02 0E 0E 01 F7"));
    }

    /**
     * Akai APC Mini (the first one): pads send notes 0 (bottom left) to 63 (top right) and light up green, red or
     * yellow with velocity 1, 3 or 5. The scene buttons on the right are notes 82-89 (top to bottom), the track
     * buttons below the pads notes 64-71, with one LED each (velocity 1 for on). The faders are control changes 48-56.
     */
    private static MidiPreset apcMini()
    {
        MidiPreset preset = new MidiPreset("Akai APC Mini", "apc mini").withFeedback(1, 0,
            MidiMapping.SAME_CHANNEL);
        apcGrid(preset, 1, 0);
        for (int row = 0; row < GRID; row++)
        {
            preset.add(new MidiMapping(null, MidiType.NOTE, 0, 82 + row, MidiTarget.recording(row))
                .withFeedback(1, 0, MidiMapping.SAME_CHANNEL));
        }
        apcTrackButtons(preset, 64);
        return preset.markBuiltIn();
    }

    private static void apcGrid(MidiPreset preset, int onColour, int feedbackChannel)
    {
        for (int row = 0; row < GRID; row++)
        {
            int rowBase = (GRID - 1 - row) * GRID; // the top row is 56, the bottom row 0
            for (int column = 0; column < GRID; column++)
            {
                preset.add(new MidiMapping(null, MidiType.NOTE, 0, rowBase + column, MidiTarget.cell(row, column))
                    .withFeedback(onColour, 0, feedbackChannel));
            }
        }
    }

    private static void apcTrackButtons(MidiPreset preset, int first)
    {
        preset.add(new MidiMapping(null, MidiType.NOTE, 0, first, MidiTarget.UNDO));
        preset.add(new MidiMapping(null, MidiType.NOTE, 0, first + 1, MidiTarget.REDO));
        preset.add(new MidiMapping(null, MidiType.NOTE, 0, first + 2, MidiTarget.FLASH)
            .withFeedback(1, 0, MidiMapping.SAME_CHANNEL));
        preset.add(new MidiMapping(null, MidiType.NOTE, 0, first + 3, MidiTarget.RECORD)
            .withFeedback(1, 0, MidiMapping.SAME_CHANNEL));
    }

    /**
     * Akai APC mini mk2: the same notes for the pads, but RGB: the velocity is a colour from the palette and the
     * channel sets the brightness (channel 7, 6 counting from 0, is full brightness). Track buttons are notes 100-107,
     * scene buttons 112-119, with one LED each (velocity 1 on channel 1 for on). Faders are control changes 48-56.
     */
    private static MidiPreset apcMiniMk2()
    {
        // Learned mappings: velocity 1 on the same channel lights both the RGB pads (dimly) and the single LEDs
        MidiPreset preset = new MidiPreset("Akai APC mini mk2", "apc mini mk2").withFeedback(1, 0,
            MidiMapping.SAME_CHANNEL);
        apcGrid(preset, NOVATION_ORANGE, 6);
        for (int row = 0; row < GRID; row++)
        {
            preset.add(new MidiMapping(null, MidiType.NOTE, 0, 112 + row, MidiTarget.recording(row))
                .withFeedback(1, 0, MidiMapping.SAME_CHANNEL));
        }
        apcTrackButtons(preset, 100);
        return preset.markBuiltIn();
    }

    /**
     * Korg nanoKONTROL2 in its default (CC) mode: faders 0-7, knobs 16-23, S/M/R buttons 32-39, 48-55 and 64-71,
     * transport buttons 41-46 and 58-62. Its LEDs only follow the feedback in "external" LED mode, set with the Korg
     * Kontrol Editor.
     */
    private static MidiPreset nanoKontrol2()
    {
        MidiPreset preset = new MidiPreset("Korg nanoKONTROL2", "nanokontrol2").withFeedback(127, 0,
            MidiMapping.SAME_CHANNEL);
        // What LiveControl used to map by default
        preset.add(new MidiMapping(null, MidiType.CC, 0, 0, MidiTarget.param("Playback speed")));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 32, MidiTarget.param("Beam one")));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 48, MidiTarget.param("Beam two")));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 64, MidiTarget.param("Beam three")));
        // Track < and >, cycle, record
        preset.add(new MidiMapping(null, MidiType.CC, 0, 58, MidiTarget.UNDO));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 59, MidiTarget.REDO));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 46, MidiTarget.FLASH)
            .withFeedback(127, 0, MidiMapping.SAME_CHANNEL));
        preset.add(new MidiMapping(null, MidiType.CC, 0, 45, MidiTarget.RECORD)
            .withFeedback(127, 0, MidiMapping.SAME_CHANNEL));
        return preset.markBuiltIn();
    }

}
