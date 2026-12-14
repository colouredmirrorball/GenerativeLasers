package be.cmbsoft.livecontrol.ui;

import java.util.function.BiConsumer;

import be.cmbsoft.ildaviewer.ProgramState;
import be.cmbsoft.ildaviewer.modal.Modal;
import processing.core.PConstants;
import processing.core.PGraphics;

/**
 * Sets the time signature of the BPM panel: beats per bar and the note value of a beat. Common ones are a click away.
 * Changes apply right away. The clock counts beats, so the note value is only shown.
 */
public class TimeSignatureModal extends Modal
{
    private static final int[][] PRESETS       = {{2, 4}, {3, 4}, {4, 4}, {5, 4}, {6, 8}, {7, 8}, {12, 8}};
    private static final int[]   UNITS         = {1, 2, 4, 8, 16};
    private static final int     MAX_BEATS     = 16;
    private static final int     PRESET_WIDTH  = 72;
    private static final int     ROW_HEIGHT    = 48;
    private static final int     GAP           = 10;
    private static final int     LABEL_WIDTH   = 200;
    private static final int     STEP_SIZE     = 48;
    private static final int     VALUE_WIDTH   = 70;
    private static final int     BUTTON_WIDTH  = 140;
    private static final int     BUTTON_HEIGHT = 44;

    private final BiConsumer<Integer, Integer> onChange;
    private       int                          beats;
    private       int                          unit;

    /**
     * @param onChange gets beats per bar and the note value, every time they change
     */
    public TimeSignatureModal(int beats, int unit, BiConsumer<Integer, Integer> onChange)
    {
        this.beats = beats;
        this.unit = unit;
        this.onChange = onChange;
    }

    @Override
    protected void setup()
    {
        int width = PRESETS.length * (PRESET_WIDTH + GAP) - GAP;
        setSize(width + 2 * PADDING, TITLE_HEIGHT + 2 * PADDING + 3 * (ROW_HEIGHT + 2 * GAP) + BUTTON_HEIGHT + 40);
    }

    @Override
    protected void draw(PGraphics g, ProgramState state)
    {
        int y = 0;
        for (int i = 0; i < PRESETS.length; i++)
        {
            int[]   preset   = PRESETS[i];
            float   x        = i * (PRESET_WIDTH + GAP);
            boolean selected = preset[0] == beats && preset[1] == unit;
            if (selected)
            {
                g.stroke(accentColour);
                g.strokeWeight(3);
                g.noFill();
                g.rect(x - 3, y - 3, PRESET_WIDTH + 6, ROW_HEIGHT + 6, 8);
            }
            if (button(g, state, preset[0] + "/" + preset[1], x, y, PRESET_WIDTH, ROW_HEIGHT, true))
            {
                set(preset[0], preset[1]);
            }
        }
        y += ROW_HEIGHT + 3 * GAP;

        int beatStep = stepper(g, state, "Beats per bar", String.valueOf(beats), y);
        if (beatStep != 0)
        {
            set(Math.max(1, Math.min(MAX_BEATS, beats + beatStep)), unit);
        }
        y += ROW_HEIGHT + GAP;
        int unitStep = stepper(g, state, "Beat note", "1/" + unit, y);
        if (unitStep != 0)
        {
            set(beats, UNITS[Math.max(0, Math.min(UNITS.length - 1, unitIndex() + unitStep))]);
        }

        if (button(g, state, "Done", getContentWidth() - BUTTON_WIDTH, getContentHeight() - BUTTON_HEIGHT,
            BUTTON_WIDTH, BUTTON_HEIGHT, true))
        {
            close();
        }
    }

    @Override
    protected String getTitle()
    {
        return "Time signature";
    }

    private void set(int newBeats, int newUnit)
    {
        if (newBeats != beats || newUnit != unit)
        {
            beats = newBeats;
            unit = newUnit;
            onChange.accept(beats, unit);
        }
    }

    /**
     * A label, a minus button, the value and a plus button. Returns -1 or 1 when one of the buttons is clicked.
     */
    private int stepper(PGraphics g, ProgramState state, String label, String value, int y)
    {
        g.fill(fontColour);
        g.textFont(state.getFont(22));
        g.textAlign(PConstants.LEFT, PConstants.CENTER);
        g.text(label, 0, y + ROW_HEIGHT / 2f - 2);
        float minusX = LABEL_WIDTH;
        float plusX  = minusX + STEP_SIZE + VALUE_WIDTH;
        int   result = 0;
        if (button(g, state, "-", minusX, y, STEP_SIZE, ROW_HEIGHT, true))
        {
            result = -1;
        }
        g.fill(fontColour);
        g.textFont(state.getFont(26));
        g.textAlign(PConstants.CENTER, PConstants.CENTER);
        g.text(value, minusX + STEP_SIZE + VALUE_WIDTH / 2f, y + ROW_HEIGHT / 2f - 3);
        if (button(g, state, "+", plusX, y, STEP_SIZE, ROW_HEIGHT, true))
        {
            result = 1;
        }
        return result;
    }

    private int unitIndex()
    {
        for (int i = 0; i < UNITS.length; i++)
        {
            if (UNITS[i] == unit)
            {
                return i;
            }
        }
        return 2;
    }

}
