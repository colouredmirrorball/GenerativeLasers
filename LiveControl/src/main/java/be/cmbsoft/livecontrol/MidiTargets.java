package be.cmbsoft.livecontrol;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntConsumer;

import be.cmbsoft.livecontrol.fx.Parameter;
import be.cmbsoft.livecontrol.midi.MidiInput;
import be.cmbsoft.livecontrol.midi.MidiMapper;
import be.cmbsoft.livecontrol.midi.MidiTarget;

/**
 * What the MIDI targets (see {@link MidiTarget}) do in LiveControl, and which ones there are to map.
 * <p>
 * Matrix cells and parameters react right away on the MIDI thread, like before (the matrix and parameters are made for
 * that). Everything else is handed to the draw thread.
 */
public class MidiTargets implements MidiMapper.Targets
{
    private static final int MIN_RECORDING_TARGETS = 8;

    private final LiveControl parent;

    public MidiTargets(LiveControl parent)
    {
        this.parent = parent;
    }

    @Override
    public void control(String target, MidiInput input, boolean changed)
    {
        Matrix matrix = parent.getLaserMatrix();
        switch (MidiTarget.kind(target))
        {
            case MidiTarget.CELL ->
            {
                int[] cell = MidiTarget.numbers(target, 2);
                if (cell == null || !changed)
                {
                    return;
                }
                if (input.isPressed())
                {
                    if (matrix.isFlashMode())
                    {
                        matrix.enable(cell[0], cell[1]);
                    }
                    else
                    {
                        matrix.toggle(cell[0], cell[1]);
                    }
                }
                else if (matrix.isFlashMode())
                {
                    matrix.disable(cell[0], cell[1]);
                }
            }
            case MidiTarget.PARAM ->
            {
                Parameter parameter = parent.getParameter(MidiTarget.argument(target));
                if (parameter != null)
                {
                    parameter.setValue(input.value());
                }
            }
            case MidiTarget.INTENSITY ->
            {
                int[] slot = MidiTarget.numbers(target, 1);
                if (slot != null)
                {
                    parent.runOnDrawThread(() -> parent.setSlotIntensity(slot[0], input.value() / 127f));
                }
            }
            case MidiTarget.BPM_TAP ->
            {
                // The time it came in, not when the draw thread gets to it
                long time = System.nanoTime();
                if (changed && input.isPressed())
                {
                    parent.runOnDrawThread(() -> parent.tapTempo(time));
                }
            }
            default ->
            {
                // Buttons: act on the press
                if (changed && input.isPressed())
                {
                    parent.runOnDrawThread(() -> trigger(target));
                }
            }
        }
    }

    private void trigger(String target)
    {
        Matrix matrix = parent.getLaserMatrix();
        switch (MidiTarget.kind(target))
        {
            case MidiTarget.FLASH -> parent.toggleFlashMode();
            case MidiTarget.RECORD -> parent.toggleRecording();
            case MidiTarget.UNDO -> parent.undo();
            case MidiTarget.REDO -> parent.redo();
            case MidiTarget.HALT -> parent.haltAll();
            case MidiTarget.BPM_HALVE -> parent.halveTempo();
            case MidiTarget.BPM_DOUBLE -> parent.doubleTempo();
            case MidiTarget.BPM_AUTO -> parent.toggleBeatMode();
            case MidiTarget.SOURCE_NEXT -> withRow(target, matrix::nextSource);
            case MidiTarget.SOURCE_PREVIOUS -> withRow(target, matrix::previousSource);
            case MidiTarget.RECORDING ->
            {
                int[] index = MidiTarget.numbers(target, 1);
                if (index != null)
                {
                    parent.toggleRecordingPlayback(index[0]);
                }
            }
            default -> LiveControl.log("Unknown MIDI target " + target);
        }
    }

    private void withRow(String target, IntConsumer action)
    {
        int[] row = MidiTarget.numbers(target, 1);
        if (row != null && row[0] >= 0 && row[0] < parent.getLaserMatrix().getRows())
        {
            action.accept(row[0]);
        }
    }

    @Override
    public Boolean getState(String target)
    {
        Matrix matrix = parent.getLaserMatrix();
        return switch (MidiTarget.kind(target))
        {
            case MidiTarget.CELL ->
            {
                int[] cell = MidiTarget.numbers(target, 2);
                yield cell != null && matrix.isEnabled(cell[0], cell[1]);
            }
            case MidiTarget.FLASH -> matrix.isFlashMode();
            case MidiTarget.RECORD -> parent.getMatrixRecorder().isRecording();
            case MidiTarget.BPM_AUTO -> parent.getBeatClock().isAuto();
            // Blinks along with the beat
            case MidiTarget.BPM_TAP -> parent.getBeatClock().getState().phase() < 0.25;
            case MidiTarget.RECORDING ->
            {
                int[] index = MidiTarget.numbers(target, 1);
                yield index != null && parent.getMatrixRecorder().isPlaying(index[0]);
            }
            default -> null;
        };
    }

    @Override
    public String describe(String target)
    {
        String argument = MidiTarget.argument(target);
        return switch (MidiTarget.kind(target))
        {
            case MidiTarget.FLASH -> "Toggle flash mode";
            case MidiTarget.RECORD -> "Start/stop recording";
            case MidiTarget.UNDO -> "Undo";
            case MidiTarget.REDO -> "Redo";
            case MidiTarget.HALT -> "Halt all outputs";
            case MidiTarget.BPM_TAP -> "Tap tempo";
            case MidiTarget.BPM_HALVE -> "Halve tempo";
            case MidiTarget.BPM_DOUBLE -> "Double tempo";
            case MidiTarget.BPM_AUTO -> "Switch manual/auto tempo";
            case MidiTarget.CELL ->
            {
                int[] cell = MidiTarget.numbers(target, 2);
                yield cell == null ? target : "Row " + (cell[0] + 1) + ", " + columnName(cell[1]);
            }
            case MidiTarget.PARAM -> argument;
            case MidiTarget.INTENSITY ->
            {
                int[] slot = MidiTarget.numbers(target, 1);
                yield slot == null ? target : "Output " + (slot[0] + 1) + " intensity" + outputLabel(slot[0]);
            }
            case MidiTarget.SOURCE_NEXT -> "Row " + plusOne(argument) + ": next frame";
            case MidiTarget.SOURCE_PREVIOUS -> "Row " + plusOne(argument) + ": previous frame";
            case MidiTarget.RECORDING ->
            {
                int[] index = MidiTarget.numbers(target, 1);
                yield index == null ? target : "Play/stop " + recordingName(index[0]);
            }
            default -> target;
        };
    }

    private String columnName(int column)
    {
        int effects = parent.getLaserMatrix().getEffects();
        return column < effects ? "Effect " + (column + 1) : "Output " + (column - effects + 1);
    }

    private String outputLabel(int slot)
    {
        OutputManager outputs = parent.getOutputManager();
        String        id      = slot < outputs.getSlots().size() ? outputs.getSlot(slot) : null;
        return id == null ? "" : " (" + outputs.getLabel(id) + ")";
    }

    private static String plusOne(String number)
    {
        try
        {
            return String.valueOf(Integer.parseInt(number) + 1);
        }
        catch (NumberFormatException exception)
        {
            return number;
        }
    }

    private String recordingName(int index)
    {
        MatrixRecorder recorder = parent.getMatrixRecorder();
        return index < recorder.getRecordingCount() ? recorder.getRecordingName(index) : "recording " + (index + 1);
    }

    /**
     * Everything that can be mapped right now, in groups, followed by an "Unavailable" group with mapped targets that
     * aren't there now (e.g. cells of rows that were removed), so they can still be cleared.
     *
     * @param mapped the targets that have mappings
     */
    public List<Group> listTargets(Set<String> mapped)
    {
        Matrix      matrix = parent.getLaserMatrix();
        List<Group> groups = new ArrayList<>();
        groups.add(new Group("Actions", List.of(MidiTarget.FLASH, MidiTarget.RECORD, MidiTarget.UNDO, MidiTarget.REDO,
            MidiTarget.HALT)));
        groups.add(new Group("Tempo", List.of(MidiTarget.BPM_TAP, MidiTarget.BPM_HALVE, MidiTarget.BPM_DOUBLE,
            MidiTarget.BPM_AUTO)));

        List<String> cells = new ArrayList<>();
        for (int row = 0; row < matrix.getRows(); row++)
        {
            for (int column = 0; column < matrix.getEffects() + matrix.getOutputs(); column++)
            {
                cells.add(MidiTarget.cell(row, column));
            }
        }
        groups.add(new Group("Matrix", cells));

        List<String> sources = new ArrayList<>();
        for (int row = 0; row < matrix.getRows(); row++)
        {
            sources.add(MidiTarget.sourceNext(row));
            sources.add(MidiTarget.sourcePrevious(row));
        }
        groups.add(new Group("Sources", sources));

        List<String> recordings = new ArrayList<>();
        int          count      = Math.max(MIN_RECORDING_TARGETS, parent.getMatrixRecorder().getRecordingCount());
        for (int index = 0; index < count; index++)
        {
            recordings.add(MidiTarget.recording(index));
        }
        groups.add(new Group("Recordings", recordings));

        List<String> intensities = new ArrayList<>();
        for (int slot = 0; slot < matrix.getOutputs(); slot++)
        {
            intensities.add(MidiTarget.intensity(slot));
        }
        groups.add(new Group("Output intensity", intensities));

        Set<String> parameters = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        parent.getParameterNames().forEach(name -> parameters.add(MidiTarget.param(name)));
        mapped.stream().filter(target -> MidiTarget.PARAM.equals(MidiTarget.kind(target))).forEach(parameters::add);
        groups.add(new Group("Parameters", new ArrayList<>(parameters)));

        Set<String> listed = new LinkedHashSet<>();
        groups.forEach(group -> listed.addAll(group.targets()));
        List<String> unavailable = mapped.stream().filter(target -> !listed.contains(target)).toList();
        if (!unavailable.isEmpty())
        {
            groups.add(new Group("Unavailable", unavailable));
        }
        return groups;
    }

    public record Group(String title, List<String> targets) {}

}
