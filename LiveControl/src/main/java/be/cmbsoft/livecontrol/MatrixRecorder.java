package be.cmbsoft.livecontrol;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import be.cmbsoft.livecontrol.settings.MatrixRecording;
import be.cmbsoft.livecontrol.settings.MatrixRecording.Step;

/**
 * Records changes to the matrix and plays them back.
 * <p>
 * While recording, every change to the matrix made by the user (from the screen or the Launchpad) adds a step: that
 * one cell switching on or off. Only the order is recorded, not the timing. Changes made by playback aren't recorded,
 * so other recordings can keep playing meanwhile. Stopping the recording stores it and starts playing it back right
 * away.
 * <p>
 * Any number of recordings can play at once, each on its own. Playback applies a recording's steps one by one, a step
 * every {@link #STEP_DURATION} ms, and starts over after the last one. Stopping it switches off the cells it left on,
 * except those another playing recording has on as well.
 * <p>
 * Recordings are referred to by their index in the list, which shifts when one is deleted.
 * <p>
 * Matrix changes can arrive on the MIDI thread, everything else happens on the draw thread, hence the locking.
 */
public class MatrixRecorder implements Matrix.MatrixListener
{
    // Fixed for now
    public static final int STEP_DURATION = 1000;

    private static final String  NAME_PREFIX  = "Recording ";
    private static final Pattern NAME_PATTERN = Pattern.compile(Pattern.quote(NAME_PREFIX) + "(\\d+)");

    private final Matrix                         matrix;
    private final List<MatrixRecording>          recordings;
    private final Runnable                       onRecordingsChanged;
    private final List<Step>                     steps     = new ArrayList<>();
    // The recordings that are playing. By identity, so they're still found after an earlier one was deleted.
    private final Map<MatrixRecording, Playback> playbacks = new IdentityHashMap<>();
    private       boolean                        recording = false;
    // True while playback changes the matrix, so those changes aren't recorded
    private       boolean                        applying  = false;

    /**
     * @param recordings          where recordings are kept (and loaded from), e.g. the list in the settings
     * @param onRecordingsChanged called after a recording was added to or deleted from that list
     */
    public MatrixRecorder(Matrix matrix, List<MatrixRecording> recordings, Runnable onRecordingsChanged)
    {
        this.matrix = matrix;
        this.recordings = recordings;
        this.onRecordingsChanged = onRecordingsChanged;
        matrix.addListener(this);
    }

    @Override
    public synchronized void onUpdate(int i, int j, boolean enabled)
    {
        if (recording && !applying)
        {
            steps.add(new Step(i, j, enabled));
        }
    }

    public synchronized void startRecording()
    {
        steps.clear();
        recording = true;
    }

    /**
     * Stores the recording and plays it back. A recording without changes is dropped.
     *
     * @param now the current time in ms
     * @return the index of the stored recording, -1 when nothing was stored
     */
    public synchronized int stopRecording(long now)
    {
        if (!recording)
        {
            return -1;
        }
        recording = false;
        if (steps.isEmpty())
        {
            return -1;
        }
        recordings.add(new MatrixRecording(nextName(), steps));
        steps.clear();
        onRecordingsChanged.run();
        int index = recordings.size() - 1;
        play(index, now);
        return index;
    }

    /**
     * "Recording n", one higher than the highest n so far, so names stay unique after deleting.
     */
    private String nextName()
    {
        int highest = 0;
        for (MatrixRecording existing : recordings)
        {
            Matcher matcher = NAME_PATTERN.matcher(String.valueOf(existing.getName()));
            if (matcher.matches())
            {
                highest = Math.max(highest, Integer.parseInt(matcher.group(1)));
            }
        }
        return NAME_PREFIX + (highest + 1);
    }

    /**
     * Plays a recording back from its first step, alongside the ones already playing. Starts it over if it was
     * already playing.
     *
     * @param now the current time in ms
     */
    public synchronized void play(int index, long now)
    {
        if (index < 0 || index >= recordings.size() || recordings.get(index).getSteps().isEmpty())
        {
            return;
        }
        MatrixRecording recording = recordings.get(index);
        stop(recording);
        Playback playback = new Playback(now);
        playbacks.put(recording, playback);
        apply(recording.getSteps().get(0), playback);
    }

    /**
     * Stops playing a recording back and switches off the cells it left on, except those another playing recording
     * has on.
     */
    private void stop(MatrixRecording recording)
    {
        Playback playback = playbacks.remove(recording);
        if (playback == null)
        {
            return;
        }
        applying = true;
        try
        {
            for (Cell cell : playback.litCells)
            {
                if (playbacks.values().stream().noneMatch(other -> other.litCells.contains(cell)))
                {
                    matrix.disable(cell.row(), cell.column());
                }
            }
        }
        finally
        {
            applying = false;
        }
    }

    private void apply(Step step, Playback playback)
    {
        Cell cell = new Cell(step.getRow(), step.getColumn());
        applying = true;
        try
        {
            if (step.isEnabled())
            {
                playback.litCells.add(cell);
                matrix.enable(cell.row(), cell.column());
            }
            else
            {
                playback.litCells.remove(cell);
                matrix.disable(cell.row(), cell.column());
            }
        }
        finally
        {
            applying = false;
        }
    }

    /**
     * Stops recording without storing anything. The changes made to the matrix meanwhile stay.
     */
    public synchronized void cancelRecording()
    {
        recording = false;
        steps.clear();
    }

    public synchronized boolean isRecording()
    {
        return recording;
    }

    /**
     * Stops a recording if it plays and removes it from the list.
     *
     * @return the removed recording, so it can be put back with {@link #restore(int, MatrixRecording)}; null when
     * there's no recording at that index
     */
    public synchronized MatrixRecording delete(int index)
    {
        if (index < 0 || index >= recordings.size())
        {
            return null;
        }
        stop(index);
        MatrixRecording removed = recordings.remove(index);
        onRecordingsChanged.run();
        return removed;
    }

    /**
     * Stops playing a recording back, see {@link #stop(MatrixRecording)}.
     */
    public synchronized void stop(int index)
    {
        if (index >= 0 && index < recordings.size())
        {
            stop(recordings.get(index));
        }
    }

    /**
     * Puts a deleted recording back at its index (or at the end, when the list got shorter since). It doesn't play.
     */
    public synchronized void restore(int index, MatrixRecording recording)
    {
        recordings.add(Math.max(0, Math.min(index, recordings.size())), recording);
        onRecordingsChanged.run();
    }

    public synchronized boolean isPlaying(int index)
    {
        return index >= 0 && index < recordings.size() && playbacks.containsKey(recordings.get(index));
    }

    public synchronized int getRecordingCount()
    {
        return recordings.size();
    }

    public synchronized String getRecordingName(int index)
    {
        return recordings.get(index).getName();
    }

    /**
     * Advances every playing recording whose step is up. Call it every frame.
     *
     * @param now the current time in ms
     */
    public synchronized void update(long now)
    {
        playbacks.forEach((recording, playback) ->
        {
            if (now - playback.stepStart >= STEP_DURATION)
            {
                List<Step> playingSteps = recording.getSteps();
                playback.step = (playback.step + 1) % playingSteps.size();
                playback.stepStart = now;
                apply(playingSteps.get(playback.step), playback);
            }
        });
    }

    private record Cell(int row, int column)
    {
    }

    private static class Playback
    {
        // The cells this playback switched on and hasn't switched off since
        private final Set<Cell> litCells = new HashSet<>();
        private       int       step     = 0;
        private       long      stepStart;

        private Playback(long now)
        {
            stepStart = now;
        }

    }

}
