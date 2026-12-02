package be.cmbsoft.livecontrol.ui;

import java.util.ArrayList;
import java.util.List;

import be.cmbsoft.ilda.OptimisationSettings;
import be.cmbsoft.ildaviewer.ProgramState;
import be.cmbsoft.ildaviewer.modal.Modal;
import be.cmbsoft.livecontrol.LaserOutputWrapper;
import be.cmbsoft.livecontrol.LiveControl;
import be.cmbsoft.livecontrol.OutputManager;
import processing.core.PConstants;
import processing.core.PGraphics;

/**
 * The optimisation settings of one output: how its frames are prepared for its scanners (ordering, point
 * reduction, interpolation, corner and end dwell points, and colour shift). Changes apply right away and are stored
 * in the settings.
 * Clipping isn't here: outputs always clip to the whole frame, see LaserOutputWrapper.
 */
public class OptimisationModal extends Modal
{
    private static final int   LABEL_WIDTH      = 210;
    private static final int   TOGGLE_X         = LABEL_WIDTH;
    private static final int   SLIDER_X         = TOGGLE_X + TOGGLE_WIDTH + 20;
    private static final int   VALUE_X          = SLIDER_X + SLIDER_WIDTH + 20;
    private static final int   TOGGLE_WIDTH     = 80;
    private static final int   SLIDER_WIDTH     = 400;
    private static final int   ROW_HEIGHT       = 28;
    private static final int   ROW_STEP         = ROW_HEIGHT + 6;
    private static final int   SECTION_GAP      = 14;
    private static final int   TOOLTIP_WIDTH    = 440;
    private static final int   TOOLTIP_PADDING  = 12;
    private static final int   BUTTON_WIDTH     = 140;
    private static final int   BUTTON_HEIGHT    = 44;
    private static final int   MAX_DWELL        = 40;
    // Interpolation step limits, in frame units (the frame goes from -1 to 1, so it's 2 wide). Logarithmic sliders.
    private static final float MIN_STEP         = 0.002f;
    private static final float MAX_LIT_STEP     = 0.5f;
    private static final float MAX_BLANK_STEP   = 2f;
    private static final float MAX_REDUCE_ANGLE = 10;
    // Colour shift goes from minus this to plus this
    private static final int   MAX_COLOUR_SHIFT = 20;
    // Range of the turn from which a point counts as a corner, in degrees
    private static final float MIN_CORNER_ANGLE = 5;
    private static final float MAX_CORNER_ANGLE = 120;
    private final LiveControl   parent;
    private final OutputManager outputManager;
    private final String        outputId;
    // The slider that's being dragged, null when none
    private       SliderId      dragged;
    // The explanation of the setting under the mouse, null when none
    private       String        hoveredHelp;
    public OptimisationModal(LiveControl parent, OutputManager outputManager, String outputId)
    {
        this.parent = parent;
        this.outputManager = outputManager;
        this.outputId = outputId;
    }

    /**
     * Splits a text into lines that fit a width, in the current font.
     */
    private static List<String> wrap(PGraphics g, String text, float width)
    {
        List<String>  lines = new ArrayList<>();
        StringBuilder line  = new StringBuilder();
        for (String word : text.split(" "))
        {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && g.textWidth(candidate) > width)
            {
                lines.add(line.toString());
                line = new StringBuilder(word);
            }
            else
            {
                line = new StringBuilder(candidate);
            }
        }
        if (!line.isEmpty())
        {
            lines.add(line.toString());
        }
        return lines;
    }

    private static float clamp(float value, float low, float high)
    {
        return Math.max(low, Math.min(high, value));
    }

    @Override
    protected void setup()
    {
        setSize(VALUE_X + 110 + 2 * PADDING, 620);
    }

    @Override
    protected void draw(PGraphics g, ProgramState state)
    {
        OptimisationSettings settings = outputManager.getOptimisationSettings(outputId);
        if (settings == null)
        {
            // The output is gone
            close();
            return;
        }
        if (!isMousePressed())
        {
            dragged = null;
        }
        // In the order the optimiser applies them. Every setting explains itself when the mouse is over its rows.
        hoveredHelp = null;
        int y   = 0;
        int top = y;
        if (toggle(g, state, settings.isOrderParts(), y))
        {
            settings.setOrderParts(!settings.isOrderParts());
            changed();
        }
        label(g, state, "Order parts", y);
        y += ROW_STEP;
        y = help("Draws the lit parts of every frame in the order, and direction, with the shortest blanked jumps "
            + "between them: fewer points for jumps, so a higher frame rate, and jumps that show less.", top, y);

        top = y;
        y = reduceRow(g, state, settings, y);
        y = help("Removes points in the middle of straight lines of one colour, where the direction changes by less "
            + "than this. Interpolation then spreads points evenly along them again. Without lit interpolation, lines "
            + "get fewer points and are drawn faster, so they get dimmer.", top, y);

        top = y;
        y = stepRow(g, state, settings, true, y);
        y = help("Adds points along lit lines that are longer than this (in percent of the frame width), so the "
            + "scanners follow them evenly and curves and corners keep their shape. Smaller: more accurate, but more "
            + "points per frame.", top, y);
        top = y;
        y = stepRow(g, state, settings, false, y);
        y = help("The same for blanked jumps: smaller steps make the scanners travel more gently between parts of the "
            + "image, so less of the jump shows and the next part starts in the right place.", top, y);

        top = y;
        y = cornerDwellRows(g, state, settings, y);
        y = help("Lit points at corners, so the scanners don't round them off: up to this many where the line turns "
            + "right back, fewer for gentler corners. Points that turn less than the corner angle are part of a curve "
            + "and get none.", top, y);

        top = y;
        y = dwellRow(g, state, settings, y);
        y = litDwellRow(g, state, settings, y);
        y = help("Where the beam turns on: blanked points, so the scanners get there before the laser lights up. "
            + "Where it turns off: first lit points, so the scanners reach the end of the line before the laser goes "
            + "off (too few and shapes don't close), then blanked points, so they settle before jumping away.", top, y);

        top = y;
        y = colourShiftRow(g, state, settings, y);
        help("Delays the colours by this many points, because the scanners lag behind the laser: lines start and end "
            + "where they should, without extra points. Keep at least as many blank dwell points, or the start of "
            + "jumps lights up. The previews show the shifted colours.", top, y);

        drawFooter(g, state);
        // Last, so it's on top of everything
        drawTooltip(g, state);
    }

    @Override
    protected String getTitle()
    {
        return "Optimisation: " + outputManager.getLabel(outputId);
    }

    /**
     * Interpolation of lit lines or blanked jumps: on or off, and the longest step between two points.
     */
    private int stepRow(PGraphics g, ProgramState state, OptimisationSettings settings, boolean lit, int y)
    {
        boolean enabled = lit ? settings.isInterpolateLit() : settings.isInterpolateBlanked();
        if (toggle(g, state, enabled, y))
        {
            enabled = !enabled;
            if (lit)
            {
                settings.setInterpolateLit(enabled);
            }
            else
            {
                settings.setInterpolateBlanked(enabled);
            }
            changed();
        }
        label(g, state, lit ? "Interpolate lit" : "Interpolate blanked", y);
        float max      = lit ? MAX_LIT_STEP : MAX_BLANK_STEP;
        float current  = lit ? settings.getMaxDistLit() : settings.getMaxDistBlank();
        float position = (float) (Math.log(clamp(current, MIN_STEP, max) / MIN_STEP) / Math.log(max / MIN_STEP));
        float moved    = slider(g, lit ? SliderId.LIT_STEP : SliderId.BLANK_STEP, enabled, position, y);
        if (moved != position)
        {
            float step = (float) (MIN_STEP * Math.pow(max / MIN_STEP, moved));
            if (lit)
            {
                settings.setMaxDistLit(step);
            }
            else
            {
                settings.setMaxDistBlank(step);
            }
            current = step;
            changed();
        }
        // In percent of the frame width
        float percent = current / 2 * 100;
        value(g, state, String.format(percent < 1 ? "%.2f %%" : "%.1f %%", percent), y);
        return y + ROW_STEP;
    }

    /**
     * Data reduction: on or off, and the largest change of direction at a point it may remove.
     */
    private int reduceRow(PGraphics g, ProgramState state, OptimisationSettings settings, int y)
    {
        if (toggle(g, state, settings.isReduceData(), y))
        {
            settings.setReduceData(!settings.isReduceData());
            changed();
        }
        label(g, state, "Reduce points", y);
        float position = settings.getReduceDataAngle() / MAX_REDUCE_ANGLE;
        float moved    = slider(g, SliderId.REDUCE_ANGLE, settings.isReduceData(), position, y);
        if (moved != position)
        {
            // In steps of a tenth of a degree
            settings.setReduceDataAngle(Math.round(moved * MAX_REDUCE_ANGLE * 10) / 10f);
            changed();
        }
        value(g, state, String.format("%.1f\u00B0", settings.getReduceDataAngle()), y);
        return y + ROW_STEP;
    }

    /**
     * Corner dwell: the most points at a corner (none switches it off), and the turn from which a point is a corner.
     */
    private int cornerDwellRows(PGraphics g, ProgramState state, OptimisationSettings settings, int y)
    {
        label(g, state, "Corner dwell", y);
        float position = settings.getCornerDwellAmount() / (float) MAX_DWELL;
        float moved    = slider(g, SliderId.CORNER_DWELL, true, position, y);
        if (moved != position)
        {
            settings.setCornerDwellAmount(Math.round(moved * MAX_DWELL));
            changed();
        }
        int amount = settings.getCornerDwellAmount();
        value(g, state, amount == 0 ? "off" : "up to " + amount, y);
        y += ROW_STEP;

        label(g, state, "Corner angle", y);
        float angle         = settings.getCornerDwellAngle();
        float anglePosition = (angle - MIN_CORNER_ANGLE) / (MAX_CORNER_ANGLE - MIN_CORNER_ANGLE);
        float angleMoved    = slider(g, SliderId.CORNER_ANGLE, amount > 0, anglePosition, y);
        if (angleMoved != anglePosition)
        {
            settings.setCornerDwellAngle(
                Math.round(MIN_CORNER_ANGLE + angleMoved * (MAX_CORNER_ANGLE - MIN_CORNER_ANGLE)));
            changed();
        }
        value(g, state, String.format("%.0f\u00B0", settings.getCornerDwellAngle()), y);
        return y + ROW_STEP;
    }

    /**
     * By how many points the colours are delayed (or brought forward, when negative); 0 switches it off.
     */
    private int colourShiftRow(PGraphics g, ProgramState state, OptimisationSettings settings, int y)
    {
        label(g, state, "Colour shift", y);
        float position = (settings.getColourShift() + MAX_COLOUR_SHIFT) / (2f * MAX_COLOUR_SHIFT);
        float moved    = slider(g, SliderId.COLOUR_SHIFT, true, position, y);
        if (moved != position)
        {
            settings.setColourShift(Math.round(moved * 2 * MAX_COLOUR_SHIFT) - MAX_COLOUR_SHIFT);
            changed();
        }
        int shift = settings.getColourShift();
        value(g, state, shift == 0 ? "off" : (shift > 0 ? "+" : "") + shift + " points", y);
        return y + ROW_STEP;
    }

    /**
     * Lit dwell at the end of every lit part: how many points, none to switch it off.
     */
    private int litDwellRow(PGraphics g, ProgramState state, OptimisationSettings settings, int y)
    {
        label(g, state, "Lit end dwell", y);
        float position = settings.getLitDwellAmount() / (float) MAX_DWELL;
        float moved    = slider(g, SliderId.LIT_DWELL, true, position, y);
        if (moved != position)
        {
            settings.setLitDwellAmount(Math.round(moved * MAX_DWELL));
            changed();
        }
        int amount = settings.getLitDwellAmount();
        value(g, state, amount == 0 ? "off" : amount + " points", y);
        return y + ROW_STEP;
    }

    /**
     * Blanking dwell: on or off, and how many points.
     */
    private int dwellRow(PGraphics g, ProgramState state, OptimisationSettings settings, int y)
    {
        if (toggle(g, state, settings.isBlankDwell(), y))
        {
            settings.setBlankDwell(!settings.isBlankDwell());
            changed();
        }
        label(g, state, "Blank dwell", y);
        float position = settings.getBlankDwellAmount() / (float) MAX_DWELL;
        float moved    = slider(g, SliderId.DWELL, settings.isBlankDwell(), position, y);
        if (moved != position)
        {
            settings.setBlankDwellAmount(Math.round(moved * MAX_DWELL));
            changed();
        }
        value(g, state, settings.getBlankDwellAmount() + " points", y);
        return y + ROW_STEP;
    }

    /**
     * What the settings cost: the points in the frame the output sent last, and the frame rate that leaves at the
     * scan rate. Then the buttons.
     */
    private void drawFooter(PGraphics g, ProgramState state)
    {
        float              buttonY = getContentHeight() - BUTTON_HEIGHT;
        LaserOutputWrapper output  = outputManager.getOutput(outputId);
        if (output != null)
        {
            int    points = output.getWrappedOutput().getCurrentFramePointCount();
            String text   = "Points in the last frame: " + points;
            if (outputManager.isEtherdream(outputId) && points > 0)
            {
                int pps = outputManager.getPps(outputId);
                text += String.format("  (%.0f frames per second at %.1f kpps)", pps / (float) points, pps / 1000f);
            }
            g.fill(fontColour);
            g.textFont(state.getFont(18));
            g.textAlign(PConstants.LEFT, PConstants.CENTER);
            g.text(text, 0, buttonY + BUTTON_HEIGHT / 2f - 2);
        }
        g.fill(fontColour, 150);
        g.textFont(state.getFont(14));
        g.textAlign(PConstants.LEFT, PConstants.BOTTOM);
        g.text("Hover over a setting for an explanation.", 0, buttonY - 10);
        int width = getContentWidth();
        if (button(g, state, "Defaults", width - 2 * BUTTON_WIDTH - 16, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT, true))
        {
            OptimisationSettings defaults = LaserOutputWrapper.defaultOptimisationSettings();
            outputManager.getOptimisationSettings(outputId).fromJSON(defaults.toJSON());
            changed();
        }
        if (button(g, state, "Done", width - BUTTON_WIDTH, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT, true))
        {
            close();
        }
    }

    private void changed()
    {
        outputManager.storeOptimisationSettings(outputId);
        parent.markSettingsChanged();
    }

    private void label(PGraphics g, ProgramState state, String text, int y)
    {
        g.fill(fontColour);
        g.textFont(state.getFont(20));
        g.textAlign(PConstants.LEFT, PConstants.CENTER);
        g.text(text, 0, y + ROW_HEIGHT / 2f - 2);
    }

    private void value(PGraphics g, ProgramState state, String text, int y)
    {
        g.fill(fontColour);
        g.textFont(state.getFont(18));
        g.textAlign(PConstants.LEFT, PConstants.CENTER);
        g.text(text, VALUE_X, y + ROW_HEIGHT / 2f - 2);
    }

    /**
     * Makes the explanation of a setting the tooltip when the mouse is over its rows, from top to y. Returns where
     * the next setting goes.
     */
    private int help(String text, int top, int y)
    {
        if (isMouseOver(0, top, getContentWidth(), y - top))
        {
            hoveredHelp = text;
        }
        return y + SECTION_GAP;
    }

    /**
     * The explanation of the setting under the mouse, in a box next to the mouse. Not while a slider is dragged:
     * the box would cover what's being changed.
     */
    private void drawTooltip(PGraphics g, ProgramState state)
    {
        if (hoveredHelp == null || dragged != null)
        {
            return;
        }
        g.textFont(state.getFont(16));
        List<String> lines      = wrap(g, hoveredHelp, TOOLTIP_WIDTH - 2 * TOOLTIP_PADDING);
        float        lineHeight = g.textAscent() + g.textDescent() + 4;
        float        height     = lines.size() * lineHeight + 2 * TOOLTIP_PADDING;
        // Below and right of the mouse, or wherever it still fits in the content area
        float x = Math.min(getMouseX() + 16, getContentWidth() - TOOLTIP_WIDTH);
        float y = getMouseY() + 20;
        if (y + height > getContentHeight())
        {
            y = Math.max(0, getMouseY() - 12 - height);
        }
        g.stroke(borderColour);
        g.strokeWeight(2);
        g.fill(0xF0202028);
        g.rect(x, y, TOOLTIP_WIDTH, height, 6);
        g.fill(fontColour);
        g.textAlign(PConstants.LEFT, PConstants.TOP);
        for (int i = 0; i < lines.size(); i++)
        {
            g.text(lines.get(i), x + TOOLTIP_PADDING, y + TOOLTIP_PADDING + i * lineHeight);
        }
    }

    /**
     * An on/off switch in the toggle column. Returns true in the frame it's clicked.
     */
    private boolean toggle(PGraphics g, ProgramState state, boolean on, int y)
    {
        boolean over = isMouseOver(TOGGLE_X, y, TOGGLE_WIDTH, ROW_HEIGHT);
        g.stroke(borderColour);
        g.strokeWeight(2);
        g.fill(on ? accentColour : over ? mouseOverColour : buttonColour);
        g.rect(TOGGLE_X, y, TOGGLE_WIDTH, ROW_HEIGHT, 6);
        g.fill(on ? 0xFFFFFFFF : fontColour);
        g.textFont(state.getFont(16));
        g.textAlign(PConstants.CENTER, PConstants.CENTER);
        g.text(on ? "On" : "Off", TOGGLE_X + TOGGLE_WIDTH / 2f, y + ROW_HEIGHT / 2f - 2);
        return over && isMouseJustPressed() && getMouseButton() == PConstants.LEFT && dragged == null;
    }

    /**
     * A horizontal slider in the slider column, dimmed when disabled (it still works, so a value can be set before
     * switching the setting on). Returns the position it was given, unless it's being dragged: then where it was
     * dragged to, from 0 to 1.
     */
    private float slider(PGraphics g, SliderId id, boolean enabled, float value, int y)
    {
        float position = value;
        if (isMouseJustPressed() && getMouseButton() == PConstants.LEFT
            && isMouseOver(SLIDER_X, y, SLIDER_WIDTH, ROW_HEIGHT))
        {
            dragged = id;
        }
        if (dragged == id)
        {
            position = clamp((getMouseX() - SLIDER_X) / SLIDER_WIDTH, 0, 1);
        }
        float shown = clamp(position, 0, 1);
        int   alpha = enabled ? 255 : 110;
        g.stroke(borderColour, alpha);
        g.strokeWeight(2);
        g.fill(buttonColour);
        g.rect(SLIDER_X, y, SLIDER_WIDTH, ROW_HEIGHT, 4);
        g.noStroke();
        g.fill(accentColour, alpha);
        g.rect(SLIDER_X + 1, y + 1, (SLIDER_WIDTH - 2) * shown, ROW_HEIGHT - 2, 3);
        if (dragged == id || isMouseOver(SLIDER_X, y, SLIDER_WIDTH, ROW_HEIGHT))
        {
            g.stroke(0xFFFFFFFF);
            g.strokeWeight(2);
            float handleX = SLIDER_X + SLIDER_WIDTH * shown;
            g.line(handleX, y + 2, handleX, y + ROW_HEIGHT - 2);
        }
        return position;
    }

    private enum SliderId
    {
        REDUCE_ANGLE, LIT_STEP, BLANK_STEP, CORNER_DWELL, CORNER_ANGLE, DWELL, LIT_DWELL, COLOUR_SHIFT
    }

}
