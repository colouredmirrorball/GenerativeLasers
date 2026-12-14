package be.cmbsoft.livecontrol.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

import be.cmbsoft.ildaviewer.ProgramState;
import be.cmbsoft.ildaviewer.modal.Modal;
import be.cmbsoft.livecontrol.beat.BeatClock;
import be.cmbsoft.livecontrol.beat.BeatDetector;
import be.cmbsoft.livecontrol.settings.BeatSettings;
import processing.core.PConstants;
import processing.core.PGraphics;

/**
 * The settings of the beat detection (see {@link BeatDetector}) and the BPM panel, with what the detection hears: the
 * onsets of the last seconds with the beats it found in them, the tempo, how sure it is, and the input level. Changes
 * apply right away and are stored in the settings.
 */
public class BeatDetectionModal extends Modal
{
    private static final int    LABEL_WIDTH     = 230;
    private static final int    SLIDER_X        = LABEL_WIDTH;
    private static final int    VALUE_X         = SLIDER_X + SLIDER_WIDTH + 20;
    private static final int    SLIDER_WIDTH    = 420;
    private static final int    VALUE_WIDTH     = 110;
    private static final int    ROW_HEIGHT      = 26;
    private static final int    ROW_STEP        = ROW_HEIGHT + 8;
    private static final int    GRAPH_HEIGHT    = 130;
    private static final int    STATUS_HEIGHT   = 34;
    private static final int    BUTTON_WIDTH    = 140;
    private static final int    BUTTON_HEIGHT   = 44;
    private static final int    TOOLTIP_WIDTH   = 440;
    private static final int    TOOLTIP_PADDING = 12;
    private static final double GRAPH_SECONDS   = 6;
    private static final int    WARNING         = 0xFFDC7850;
    private static final int    DOWNBEAT        = 0xFFFFA028;

    private final BeatClock    clock;
    private final BeatSettings settings;
    private final Runnable     onChange;
    private final List<Row>    rows    = new ArrayList<>();
    // The slider being dragged, -1 when none
    private       int          dragged = -1;
    private       String       hoveredHelp;
    private       boolean      waitingForKey;

    /**
     * @param onChange called after every change, to store the settings
     */
    public BeatDetectionModal(BeatClock clock, BeatSettings settings, Runnable onChange)
    {
        this.clock = clock;
        this.settings = settings;
        this.onChange = onChange;
        rows.add(new Row("Slowest tempo", 40, 200, false, "%.0f BPM", settings::getMinBpm,
            value -> settings.setMinBpm(Math.round(Math.min(value, settings.getMaxBpm() - 10))),
            "The detection only looks for tempos in this range. Narrow it to the music: a range that spans less "
                + "than twice its slowest tempo can't mistake a tempo for its double or half."));
        rows.add(new Row("Fastest tempo", 60, 300, false, "%.0f BPM", settings::getMaxBpm,
            value -> settings.setMaxBpm(Math.round(Math.max(value, settings.getMinBpm() + 10))),
            "The detection only looks for tempos in this range. Narrow it to the music: a range that spans less "
                + "than twice its slowest tempo can't mistake a tempo for its double or half."));
        rows.add(new Row("Preferred tempo", 60, 200, false, "%.0f BPM", settings::getPreferredBpm,
            value -> settings.setPreferredBpm(Math.round(value)),
            "When the music fits several tempos (one and its double, say), the one closest to this wins."));
        rows.add(new Row("Lowest frequency", 20, 1000, true, "%.0f Hz", settings::getLowHz,
            value -> settings.setLowHz(Math.round(Math.min(value, settings.getHighHz() / 2))),
            "Onsets are looked for between these frequencies. Raise the lowest one to ignore rumble, lower the "
                + "highest one to ignore cymbals and hiss."));
        rows.add(new Row("Highest frequency", 500, 16000, true, "%.0f Hz", settings::getHighHz,
            value -> settings.setHighHz(Math.round(Math.max(value, settings.getLowHz() * 2))),
            "Onsets are looked for between these frequencies. Raise the lowest one to ignore rumble, lower the "
                + "highest one to ignore cymbals and hiss."));
        rows.add(new Row("Bass emphasis", 0, 4, false, "%.1f", settings::getBassEmphasis,
            settings::setBassEmphasis,
            "How much more onsets in the bass (below 150 Hz) count. Most music has its beat in the kick drum: this "
                + "keeps hi-hats between the beats from pulling the beat off by half a beat. 0 for music without "
                + "drums."));
        rows.add(new Row("Listening window", 2, 16, false, "%.1f s", settings::getWindowSeconds,
            settings::setWindowSeconds,
            "How much of the last audio the tempo is found in. Longer: steadier, but slower to follow a new tempo."));
        rows.add(new Row("Input gate", -90, -20, false, "%.0f dB", settings::getGateDb, settings::setGateDb,
            "Below this level the input counts as silence, so noise isn't taken for a beat. The meter above shows "
                + "the level, the line the gate."));
        rows.add(new Row("Tempo smoothing", 0, 0.98, false, "%.2f", settings::getTempoSmoothing,
            settings::setTempoSmoothing,
            "How slowly the tempo follows what's heard. A quite different tempo is only taken over when it keeps "
                + "being heard for 2 seconds."));
        rows.add(new Row("Phase correction", 0.02, 1, false, "%.2f", settings::getPhaseCorrection,
            settings::setPhaseCorrection,
            "In auto mode, how strongly the clock is pulled onto the detected beats. Higher: quicker in sync, "
                + "but more wobbly."));
        rows.add(new Row("Minimum confidence", 0, 0.8, false, "%.2f", settings::getMinConfidence,
            settings::setMinConfidence,
            "In auto mode, the clock only follows the detection when it's at least this sure (the bar above). Below "
                + "it, the clock keeps going at the last tempo."));
        rows.add(new Row("Offset", -250, 250, false, "%+.0f ms", settings::getOffsetMs,
            value -> settings.setOffsetMs(Math.round(value)),
            "In auto mode, moves the beat earlier (positive) or later (negative), to make up for the delay of the "
                + "audio input and of the lasers."));
    }

    @Override
    protected void setup()
    {
        int content = GRAPH_HEIGHT + STATUS_HEIGHT + 16 + (rows.size() + 1) * ROW_STEP + 30 + BUTTON_HEIGHT;
        setSize(VALUE_X + VALUE_WIDTH + 2 * PADDING, TITLE_HEIGHT + 2 * PADDING + content);
    }

    @Override
    protected void draw(PGraphics g, ProgramState state)
    {
        if (!isMousePressed())
        {
            dragged = -1;
        }
        hoveredHelp = null;
        int width = getContentWidth();
        drawGraph(g, state, width);
        int y = GRAPH_HEIGHT + 8;
        drawStatus(g, state, y, width);
        y += STATUS_HEIGHT + 8;

        for (int i = 0; i < rows.size(); i++)
        {
            Row row = rows.get(i);
            label(g, state, row.label(), y);
            double position = slider(g, i, row.position(), y);
            if (position != row.position())
            {
                row.set().accept(row.valueAt(position));
                onChange.run();
            }
            value(g, state, String.format(row.format(), row.get().getAsDouble()), y);
            if (isMouseOver(0, y, width, ROW_HEIGHT))
            {
                hoveredHelp = row.help();
            }
            y += ROW_STEP;
        }

        label(g, state, "Tap key", y);
        String key = settings.getTapKey();
        String shown = waitingForKey ? "Press a key..." : key == null || key.isEmpty() ? "None"
            : key.equals(" ") ? "Space" : key;
        if (button(g, state, shown, SLIDER_X, y - 4, 180, ROW_HEIGHT + 8, true))
        {
            waitingForKey = !waitingForKey;
        }
        if (button(g, state, "None", SLIDER_X + 196, y - 4, 100, ROW_HEIGHT + 8, key != null && !key.isEmpty()))
        {
            settings.setTapKey("");
            waitingForKey = false;
            onChange.run();
        }
        if (isMouseOver(0, y, width, ROW_HEIGHT))
        {
            hoveredHelp = "The key that taps the tempo, as on the TAP button. Not while typing in Oscillabstract "
                + "or while a dialog is open. Click, then press the key.";
        }

        float buttonY = getContentHeight() - BUTTON_HEIGHT;
        g.fill(fontColour, 150);
        g.textFont(state.getFont(14));
        g.textAlign(PConstants.LEFT, PConstants.BOTTOM);
        g.text("Hover over a setting for an explanation.", 0, buttonY - 6);
        if (button(g, state, "Defaults", width - 2 * BUTTON_WIDTH - 16, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT, true))
        {
            settings.resetDetection();
            onChange.run();
        }
        if (button(g, state, "Done", width - BUTTON_WIDTH, buttonY, BUTTON_WIDTH, BUTTON_HEIGHT, true))
        {
            waitingForKey = false;
            close();
        }
        drawTooltip(g, state);
    }

    @Override
    protected String getTitle()
    {
        return "Beat detection";
    }

    /**
     * The onsets of the last seconds, newest on the right, with lines where the detection puts the beats.
     */
    private void drawGraph(PGraphics g, ProgramState state, int width)
    {
        g.stroke(borderColour);
        g.strokeWeight(1);
        g.fill(0xFF0C0C10);
        g.rect(0, 0, width, GRAPH_HEIGHT, 4);
        BeatDetector detector = clock.getDetector();
        if (detector == null)
        {
            g.fill(fontColour, 150);
            g.textFont(state.getFont(16));
            g.textAlign(PConstants.CENTER, PConstants.CENTER);
            g.text("No audio input", width / 2f, GRAPH_HEIGHT / 2f);
            return;
        }
        int     shown  = (int) Math.round(GRAPH_SECONDS / detector.getHopSeconds());
        float[] values = detector.getEnvelope(shown);
        float   peak   = 1e-6f;
        for (float value : values)
        {
            peak = Math.max(peak, value);
        }
        float step = (float) width / shown;
        float left = width - values.length * step;

        // The beats found: lines one beat apart, back from the newest value
        BeatDetector.Result result = detector.getResult();
        if (result.hasBeat())
        {
            double period = 60 / (result.bpm() * detector.getHopSeconds());
            // See BeatDetector.phase(): the newest value is one hop before the end of the audio
            double back   = result.phase() * period - 1;
            int    number = 0;
            for (double at = values.length - 1 - back; at >= 0; at -= period)
            {
                float x = left + (float) at * step;
                g.stroke(number % Math.max(1, clock.getBeatsPerBar()) == 0 ? DOWNBEAT : accentColour, 160);
                g.strokeWeight(1);
                g.line(x, 4, x, GRAPH_HEIGHT - 4);
                number++;
            }
        }
        g.noFill();
        g.stroke(fontColour);
        g.strokeWeight(1.5f);
        g.beginShape();
        for (int i = 0; i < values.length; i++)
        {
            g.vertex(left + i * step, GRAPH_HEIGHT - 6 - (GRAPH_HEIGHT - 12) * values[i] / peak);
        }
        g.endShape();
        g.fill(fontColour, 150);
        g.textFont(state.getFont(13));
        g.textAlign(PConstants.LEFT, PConstants.TOP);
        g.text("Onsets, last " + (int) GRAPH_SECONDS + " s, with the beats found", 8, 6);
    }

    /**
     * The tempo found, how sure the detection is and the input level.
     */
    private void drawStatus(PGraphics g, ProgramState state, int y, int width)
    {
        BeatDetector        detector = clock.getDetector();
        BeatDetector.Result result   = detector == null ? BeatDetector.Result.NONE : detector.getResult();
        g.fill(fontColour);
        g.textFont(state.getFont(18));
        g.textAlign(PConstants.LEFT, PConstants.CENTER);
        float  middle = y + STATUS_HEIGHT / 2f;
        String tempo  = result.hasBeat() ? String.format("Heard: %.1f BPM", result.bpm()) : "Heard: no beat yet";
        g.text(tempo, 0, middle);

        // Confidence, with the minimum
        float barX = 230;
        float barW = 200;
        g.text("Sure:", barX - 50, middle);
        meter(g, barX, middle, barW, (float) result.confidence(), (float) (settings.getMinConfidence()),
            result.confidence() >= settings.getMinConfidence() ? accentColour : WARNING);

        // Level, from -90 to 0 dB, with the gate
        float levelX = barX + barW + 80;
        float levelW = width - levelX;
        g.fill(fontColour);
        g.text("Level:", levelX - 60, middle);
        float level = (float) ((result.levelDb() + 90) / 90);
        float gate  = (float) ((settings.getGateDb() + 90) / 90);
        meter(g, levelX, middle, levelW, level, gate, result.gated() ? WARNING : accentColour);
    }

    private void label(PGraphics g, ProgramState state, String text, int y)
    {
        g.fill(fontColour);
        g.textFont(state.getFont(18));
        g.textAlign(PConstants.LEFT, PConstants.CENTER);
        g.text(text, 0, y + ROW_HEIGHT / 2f - 2);
    }

    /**
     * A horizontal slider. Returns the position it was given, unless it's being dragged: then where it was dragged
     * to, from 0 to 1.
     */
    private double slider(PGraphics g, int id, double value, int y)
    {
        double position = value;
        if (isMouseJustPressed() && getMouseButton() == PConstants.LEFT
            && isMouseOver(SLIDER_X, y, SLIDER_WIDTH, ROW_HEIGHT))
        {
            dragged = id;
        }
        if (dragged == id)
        {
            position = Math.max(0, Math.min(1, (getMouseX() - SLIDER_X) / SLIDER_WIDTH));
        }
        float shown = (float) Math.max(0, Math.min(1, position));
        g.stroke(borderColour);
        g.strokeWeight(2);
        g.fill(buttonColour);
        g.rect(SLIDER_X, y, SLIDER_WIDTH, ROW_HEIGHT, 4);
        g.noStroke();
        g.fill(accentColour);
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

    private void value(PGraphics g, ProgramState state, String text, int y)
    {
        g.fill(fontColour);
        g.textFont(state.getFont(17));
        g.textAlign(PConstants.LEFT, PConstants.CENTER);
        g.text(text, VALUE_X, y + ROW_HEIGHT / 2f - 2);
    }

    /**
     * The explanation of the setting under the mouse, next to the mouse. Not while a slider is dragged.
     */
    private void drawTooltip(PGraphics g, ProgramState state)
    {
        if (hoveredHelp == null || dragged >= 0)
        {
            return;
        }
        g.textFont(state.getFont(16));
        List<String> lines      = wrap(g, hoveredHelp, TOOLTIP_WIDTH - 2 * TOOLTIP_PADDING);
        float        lineHeight = g.textAscent() + g.textDescent() + 4;
        float        height     = lines.size() * lineHeight + 2 * TOOLTIP_PADDING;
        float        x          = Math.min(getMouseX() + 16, getContentWidth() - TOOLTIP_WIDTH);
        float        y          = getMouseY() + 20;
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

    private void meter(PGraphics g, float x, float middle, float w, float value, float mark, int colour)
    {
        float h = 12;
        g.noStroke();
        g.fill(buttonColour);
        g.rect(x, middle - h / 2, w, h, 3);
        g.fill(colour);
        g.rect(x, middle - h / 2, w * Math.max(0, Math.min(1, value)), h, 3);
        g.stroke(0xFFFFFFFF);
        g.strokeWeight(2);
        float markX = x + w * Math.max(0, Math.min(1, mark));
        g.line(markX, middle - h, markX, middle + h);
    }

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

    /**
     * Whether the tap key button waits for a key: then {@link #keyTyped(char)} takes the next one.
     */
    public boolean isWaitingForKey()
    {
        return waitingForKey;
    }

    /**
     * Makes a key the tap key, while waiting for one.
     */
    public void keyTyped(char key)
    {
        if (!waitingForKey || key == PConstants.CODED || Character.isISOControl(key))
        {
            return;
        }
        settings.setTapKey(String.valueOf(Character.toUpperCase(key)));
        waitingForKey = false;
        onChange.run();
    }

    /**
     * A setting with a slider.
     *
     * @param logarithmic whether the slider goes in equal ratios (for frequencies)
     * @param format      how the value is shown, for String.format
     */
    private record Row(String label, double min, double max, boolean logarithmic, String format, DoubleSupplier get,
                       DoubleConsumer set, String help)
    {
        double position()
        {
            double value = Math.max(min, Math.min(max, get.getAsDouble()));
            return logarithmic ? Math.log(value / min) / Math.log(max / min) : (value - min) / (max - min);
        }

        double valueAt(double position)
        {
            return logarithmic ? min * Math.pow(max / min, position) : min + (max - min) * position;
        }

    }

}
